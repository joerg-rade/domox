package domox.dom.nlp;

import org.apache.causeway.applib.services.factory.FactoryService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link TypedDependencies} — the typed-dependency lifecycle: the read actions
 * (all / by sentence), the sentence-parameter choices and the create/delete actions.
 */
@ExtendWith(MockitoExtension.class)
class TypedDependenciesTest {

    @Mock private RepositoryService repositoryService;
    @Mock private FactoryService factoryService;
    @Mock private TypedDependencyRepository typedDependencyRepository;
    @Mock private SentenceRepository sentenceRepository;

    private TypedDependencies classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new TypedDependencies(
                repositoryService, factoryService, typedDependencyRepository, sentenceRepository);
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final TypedDependency td = new TypedDependency();
        when(repositoryService.allInstances(TypedDependency.class)).thenReturn(List.of(td));

        assertThat(classUnderTest.listAll()).containsExactly(td);
    }

    @Test
    void listBySentenceDelegatesToTheRepository() {
        final Sentence sentence = new Sentence();
        final TypedDependency td = new TypedDependency();
        when(typedDependencyRepository.findBySentence(sentence)).thenReturn(List.of(td));

        assertThat(classUnderTest.listBySentence(sentence)).containsExactly(td);
    }

    @Test
    void theSentenceParameterChoicesComeFromTheRepository() {
        final Sentence sentence = new Sentence();
        when(sentenceRepository.findAll()).thenReturn(List.of(sentence));

        assertThat(classUnderTest.choices0ListBySentence()).containsExactly(sentence);
    }

    @Test
    void createPersistsADetachedInstance() {
        final TypedDependency td = new TypedDependency();
        when(factoryService.detachedEntity(TypedDependency.class)).thenReturn(td);

        assertThat(classUnderTest.create()).isSameAs(td);
        verify(repositoryService).persist(td);
    }

    @Test
    void deleteAllRemovesEveryTypedDependency() {
        final TypedDependency first = new TypedDependency();
        final TypedDependency second = new TypedDependency();
        when(repositoryService.allInstances(TypedDependency.class)).thenReturn(List.of(first, second));

        classUnderTest.deleteAll();

        verify(repositoryService).remove(first);
        verify(repositoryService).remove(second);
    }
}
