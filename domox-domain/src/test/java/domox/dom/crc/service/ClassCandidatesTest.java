package domox.dom.crc.service;

import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.repository.ClassCddRepository;
import domox.dom.rules.NlpProperties;
import org.apache.causeway.applib.services.factory.FactoryService;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit guardrail for {@link ClassCandidates} — the global and model-scoped lookups, the two
 * {@code create} forms, and the blocked-use-case-noun choke point that guards every creation path.
 */
@ExtendWith(MockitoExtension.class)
class ClassCandidatesTest {

    @Mock private RepositoryService repositoryService;
    @Mock private FactoryService factoryService;
    @Mock private ClassCddRepository classCddRepository;
    @Mock private NlpProperties nlpProperties;

    private ClassCandidates classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new ClassCandidates(repositoryService, factoryService, classCddRepository, nlpProperties);
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final ClassCdd pet = new ClassCdd();
        when(repositoryService.allInstances(ClassCdd.class)).thenReturn(List.of(pet));
        assertThat(classUnderTest.listAll()).containsExactly(pet);
    }

    @Test
    void findByCandidateNameFallsBackToTheGlobalLookupWhenNoModelIsGiven() {
        final ClassCdd pet = new ClassCdd();
        when(classCddRepository.findByCandidateName("Pet")).thenReturn(pet);
        assertThat(classUnderTest.findByCandidateName("Pet", null)).isSameAs(pet);
    }

    @Test
    void findByCandidateNameScopesToTheModelWhenOneIsGiven() {
        final DomainModel model = new DomainModel();
        final ClassCdd pet = new ClassCdd();
        when(classCddRepository.findByCandidateNameAndDomainModel("Pet", model)).thenReturn(pet);
        assertThat(classUnderTest.findByCandidateName("Pet", model)).isSameAs(pet);
    }

    @Test
    void createWithoutAModelMintsItsOwnModel() {
        when(factoryService.detachedEntity(ClassCdd.class)).thenAnswer(invocation -> new ClassCdd());

        final ClassCdd pet = classUnderTest.create("Pet");

        assertThat(pet.getCandidateName()).isEqualTo("Pet");
        assertThat(pet.getCandidateType()).isEqualTo("ClassCdd");
        assertThat(pet.domainModel).isNotNull();
        verify(repositoryService).persist(any(DomainModel.class));
        verify(repositoryService).persist(pet);
    }

    @Test
    void createAddsTheClassToTheGivenModel() {
        when(factoryService.detachedEntity(ClassCdd.class)).thenAnswer(invocation -> new ClassCdd());
        final DomainModel model = new DomainModel();

        final ClassCdd pet = classUnderTest.create("Pet", model);

        assertThat(model.classList).containsExactly(pet);
        assertThat(pet.domainModel).isSameAs(model);
        verify(repositoryService).persist(pet);
    }

    @Test
    void findOrCreateReturnsTheExistingClass() {
        final ClassCdd existing = new ClassCdd();
        when(classCddRepository.findByCandidateName("Pet")).thenReturn(existing);

        assertThat(classUnderTest.findOrCreate("Pet", null)).isSameAs(existing);
        verify(factoryService, never()).detachedEntity(any());
    }

    @Test
    void findOrCreateReturnsNullForABlockedUseCaseNoun() {
        when(nlpProperties.getUseCaseBlockedNouns()).thenReturn(List.of("actor"));

        assertThat(classUnderTest.findOrCreate("Actor", null)).isNull();
        verify(factoryService, never()).detachedEntity(any());
    }

    @Test
    void findOrCreateCreatesWithItsOwnModelWhenNoneIsGiven() {
        when(classCddRepository.findByCandidateName("Pet")).thenReturn(null);
        when(factoryService.detachedEntity(ClassCdd.class)).thenAnswer(invocation -> new ClassCdd());

        final ClassCdd created = classUnderTest.findOrCreate("Pet", null);

        assertThat(created.getCandidateName()).isEqualTo("Pet");
        assertThat(created.domainModel).isNotNull();
    }

    @Test
    void findOrCreateCreatesInsideTheGivenModel() {
        final DomainModel model = new DomainModel();
        when(classCddRepository.findByCandidateNameAndDomainModel("Pet", model)).thenReturn(null);
        when(factoryService.detachedEntity(ClassCdd.class)).thenAnswer(invocation -> new ClassCdd());

        final ClassCdd created = classUnderTest.findOrCreate("Pet", model);

        assertThat(model.classList).containsExactly(created);
    }

    @Test
    void blockedNounCheckCoversItsBranches() {
        assertThat(classUnderTest.isBlockedUseCaseNoun(null)).isFalse();

        when(nlpProperties.getUseCaseBlockedNouns()).thenReturn(null);
        assertThat(classUnderTest.isBlockedUseCaseNoun("Actor")).isFalse();

        when(nlpProperties.getUseCaseBlockedNouns()).thenReturn(List.of("condition"));
        assertThat(classUnderTest.isBlockedUseCaseNoun("condition")).isTrue();
        assertThat(classUnderTest.isBlockedUseCaseNoun("Conditions")).isTrue();
        assertThat(classUnderTest.isBlockedUseCaseNoun("glass")).isFalse();
    }
}
