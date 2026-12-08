package domox.dom.nlp;

import domox.dom.requirements.Document;
import domox.port.BasicDependencyTO;
import domox.port.DiagramPort;
import domox.port.SentenceTO;
import domox.port.TokenTO;
import org.apache.causeway.applib.services.factory.FactoryService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link Sentences} — the sentence lifecycle: {@code build} (token text +
 * dependency projection), the lazy syntax-diagram build ({@code ensureDiagram}) and the read/delete
 * actions.
 */
@ExtendWith(MockitoExtension.class)
class SentencesTest {

    @Mock private RepositoryService repositoryService;
    @Mock private FactoryService factoryService;
    @Mock private SentenceRepository sentenceRepository;
    @Mock private DiagramPort diagramPort;

    private Sentences classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new Sentences(repositoryService, factoryService, sentenceRepository, diagramPort);
    }

    @Test
    void buildSetsTheTextFromTheTokensAndAssignsTheDependencies() {
        when(factoryService.detachedEntity(Sentence.class)).thenAnswer(invocation -> new Sentence());
        when(factoryService.detachedEntity(TypedDependency.class)).thenAnswer(invocation -> new TypedDependency());

        final Sentence sentence = classUnderTest.build(sentenceTO(
                List.of(token(1L, "customer", "NN"), token(2L, "creates", "VBZ"), token(3L, "order", "NN")),
                List.of(new BasicDependencyTO("nsubj", 2L, "creates", 1L, "customer"))));

        assertThat(sentence.getText()).isEqualTo("customer creates order");
        assertThat(sentence.getTypedDependencies()).hasSize(1);
        final TypedDependency td = sentence.getTypedDependencies().getFirst();
        assertThat(td.getType()).isEqualTo(TdType.NSUBJ);
        assertThat(td.getGovernorIndex()).isEqualTo(2);
        assertThat(td.getDependentIndex()).isEqualTo(1);
        assertThat(td.getGovernorPos()).isEqualTo(PartOfSpeechType.VBZ);
        assertThat(td.getDependentPos()).isEqualTo(PartOfSpeechType.NN);
        verify(repositoryService).persist(any(Sentence.class));
        verify(repositoryService).persist(any(TypedDependency.class));
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final Sentence sentence = new Sentence();
        when(repositoryService.allInstances(Sentence.class)).thenReturn(List.of(sentence));
        assertThat(classUnderTest.listAll()).containsExactly(sentence);
    }

    @Test
    void findByDocumentDelegatesToTheRepository() {
        final Document document = new Document();
        final Sentence sentence = new Sentence();
        when(sentenceRepository.findByDocument(document)).thenReturn(List.of(sentence));
        assertThat(classUnderTest.findByDocument(document)).containsExactly(sentence);
    }

    @Test
    void deleteAllRemovesEverySentence() {
        final Sentence first = new Sentence();
        final Sentence second = new Sentence();
        when(repositoryService.allInstances(Sentence.class)).thenReturn(List.of(first, second));

        classUnderTest.deleteAll();

        verify(repositoryService).remove(first);
        verify(repositoryService).remove(second);
    }

    @Test
    void ensureDiagramIgnoresANullOrAlreadyRenderedSentence() {
        classUnderTest.ensureDiagram(null);

        final Sentence rendered = new Sentence();
        rendered.updateImageFromBytes(new byte[] {1, 2, 3}, "already.pdf");
        classUnderTest.ensureDiagram(rendered);

        verify(diagramPort, never()).buildTypedDependencyDiagram(anyList());
    }

    @Test
    void ensureDiagramIgnoresASentenceWithoutDependencies() {
        classUnderTest.ensureDiagram(new Sentence());

        final Sentence emptyDeps = new Sentence();
        emptyDeps.setTypedDependencies(new ArrayList<>());
        classUnderTest.ensureDiagram(emptyDeps);

        verify(diagramPort, never()).buildTypedDependencyDiagram(anyList());
    }

    @Test
    void ensureDiagramRendersTheDiagramFromTheStoredDependencies() {
        final Sentence sentence = new Sentence();
        sentence.addTypedDependency(dependency(TdType.NSUBJ, PartOfSpeechType.VBZ, "create",
                PartOfSpeechType.NN, "customer"));
        when(diagramPort.buildTypedDependencyDiagram(anyList())).thenReturn(new byte[] {7, 7, 7});

        classUnderTest.ensureDiagram(sentence);

        assertThat(sentence.hasDiagram()).isTrue();
        verify(diagramPort).buildTypedDependencyDiagram(anyList());
    }

    @Test
    void ensureDiagramSwallowsARenderFailure() {
        final Sentence sentence = new Sentence();
        sentence.addTypedDependency(dependency(TdType.NSUBJ, PartOfSpeechType.VBZ, "create",
                PartOfSpeechType.NN, "customer"));
        when(diagramPort.buildTypedDependencyDiagram(anyList()))
                .thenThrow(new IllegalStateException("Kroki unavailable"));

        assertThatCode(() -> classUnderTest.ensureDiagram(sentence)).doesNotThrowAnyException();
        assertThat(sentence.hasDiagram()).isFalse();
    }

    // ---------------------------------------------------------------- helpers

    private static TypedDependency dependency(
            final TdType type, final PartOfSpeechType governorPos, final String governorLemma,
            final PartOfSpeechType dependentPos, final String dependentLemma) {
        final TypedDependency td = new TypedDependency();
        td.setType(type);
        td.setGovernorPos(governorPos);
        td.setGovernorLemma(governorLemma);
        td.setGovernorGloss(governorLemma);
        td.setDependentPos(dependentPos);
        td.setDependentLemma(dependentLemma);
        td.setDependentGloss(dependentLemma);
        return td;
    }

    private static TokenTO token(final long index, final String word, final String pos) {
        return new TokenTO(index, word, word, word, 0L, 0L, pos, "", "", "", "", null, null);
    }

    private static SentenceTO sentenceTO(final List<TokenTO> tokens, final List<BasicDependencyTO> deps) {
        return new SentenceTO(0L, "", List.of(), List.of(), deps, "", "", List.of(), "", null, tokens);
    }
}
