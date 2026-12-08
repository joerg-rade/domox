package domox.dom.requirements;

import domox.dom.nlp.Sentence;
import domox.dom.nlp.Sentences;
import domox.dom.rules.RuleMatches;
import domox.port.DocumentTO;
import domox.port.SentenceTO;
import org.apache.causeway.applib.services.message.MessageService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.value.Clob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentsTest {

    @Mock
    RepositoryService mockRepositoryService;
    @Mock
    Sentences sentences;
    @Mock
    MessageService mockMessageService;
    @Mock
    RuleMatches ruleMatches;
    @Mock
    CorpusIngestion corpusIngestion;

    // ClassUnderTest
    Documents documents;
    @BeforeEach
    public void setUp() {
        documents = new Documents(mockRepositoryService, sentences, mockMessageService, ruleMatches);
        // field-injected @Lazy collaborator: it breaks the Documents <-> CorpusIngestion cycle
        ReflectionTestUtils.setField(documents, "corpusIngestion", corpusIngestion);
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final Document document = new Document();
        when(mockRepositoryService.allInstances(Document.class)).thenReturn(List.of(document));

        assertThat(documents.listAll()).containsExactly(document);
    }

    @Test
    void createSetsEveryFieldAndPersistsTheDocument() {
        final Document created = documents.create(
                "Title", "http://example.org", new Clob("", "text/plain", "the body"), List.of());

        assertThat(created.getTitle()).isEqualTo("Title");
        assertThat(created.getUrl()).isEqualTo("http://example.org");
        assertThat(created.getContent()).isEqualTo("the body");
        assertThat(created.authors).isEmpty();
        assertThat(created.getCreatedAt()).isNotNull();
        assertThat(created.getDocVersion()).isEqualTo("1.0.0");
        verify(mockRepositoryService).persistAndFlush(created);
    }

    @Test
    void findByFileNameReturnsOnlyTheDocumentsWithAMatchingFileName() {
        final Document match = documentNamed("UC01.md");
        final Document other = documentNamed("UC02.md");
        when(mockRepositoryService.allInstances(Document.class)).thenReturn(List.of(match, other));

        assertThat(documents.findByFileName("UC01.md")).containsExactly(match);
    }

    @Test
    void findByFileNameReturnsNothingForANullOrUnknownName() {
        when(mockRepositoryService.allInstances(Document.class))
                .thenReturn(List.of(documentNamed("UC01.md")));

        assertThat(documents.findByFileName(null)).isEmpty();
        assertThat(documents.findByFileName("missing.md")).isEmpty();
    }

    @Test
    void theFileNameParameterIsPreSelectedAndOffersEveryUseCaseFile() {
        final List<String> choices = documents.choices0FindByFileName();

        assertThat(choices).isNotEmpty();
        assertThat(documents.default0FindByFileName()).isEqualTo(choices.getFirst());
    }

    @Test
    void theUcDocumentParameterIsPreSelectedAndOffersEveryUseCaseFile() {
        final List<String> choices = documents.choices0LoadUcDocument();

        assertThat(choices).isNotEmpty();
        assertThat(documents.default0LoadUcDocument()).isEqualTo(choices.getFirst());
    }

    @Test
    void loadUcDocumentReturnsTheMatchesWhenTheDocumentIsAnalysed() {
        when(corpusIngestion.loadUcDocument("UC01_SellingPetProducts.md")).thenReturn(true);
        when(ruleMatches.listAll()).thenReturn(List.of());

        assertThat(documents.loadUcDocument("UC01_SellingPetProducts.md")).isEmpty();
        verify(mockMessageService, never()).informUser(anyString());
    }

    @Test
    void loadUcDocumentInformsTheUserWhenTheDocumentWasAlreadyAnalysed() {
        when(corpusIngestion.loadUcDocument("UC01_SellingPetProducts.md")).thenReturn(false);
        when(ruleMatches.listAll()).thenReturn(List.of());

        documents.loadUcDocument("UC01_SellingPetProducts.md");

        verify(mockMessageService).informUser(contains("already been analysed"));
    }

    @Test
    void createSentencesAttachesTheDocumentAndSkipsSentencesTheBuilderRejects() {
        final Document document = new Document();
        final SentenceTO first = sentenceTO(1L);
        final SentenceTO second = sentenceTO(2L);
        final Sentence built = new Sentence();
        when(sentences.build(first)).thenReturn(built);
        when(sentences.build(second)).thenReturn(null);

        final List<Sentence> result =
                documents.createSentences(document, new DocumentTO(List.of(first, second)));

        assertThat(result).containsExactly(built);
        assertThat(built.getDocument()).isSameAs(document);
    }

    @Test
    void deleteAllRemovesEveryDocument() {
        final Document first = documentNamed("UC01.md");
        final Document second = documentNamed("UC02.md");
        when(mockRepositoryService.allInstances(Document.class)).thenReturn(List.of(first, second));

        documents.deleteAll();

        verify(mockRepositoryService).remove(first);
        verify(mockRepositoryService).remove(second);
    }

    // ---------------------------------------------------------------- helpers

    private static Document documentNamed(final String fileName) {
        final Document document = new Document();
        document.setFileName(fileName);
        return document;
    }

    private static SentenceTO sentenceTO(final long index) {
        return new SentenceTO(index, "", List.of(), List.of(), List.of(), "", "", List.of(), "", null, List.of());
    }

    @Test
    void existsByContent_detectsDocumentsWithMatchingContent() {
        // given — an already-analysed document
        final String text = "A pet shop can offer a wide range of pet products.";
        final Document existing = new Document();
        existing.setContent(text);
        when(mockRepositoryService.allInstances(Document.class)).thenReturn(List.of(existing));

        // expect — exact content match is detected, other/null content is not
        assertThat(documents.existsByContent(text)).isTrue();
        assertThat(documents.existsByContent("Some unrelated requirements text.")).isFalse();
        assertThat(documents.existsByContent(null)).isFalse();
    }
}
