package domox.dom.crc.service;

import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.repository.CollaboratorCddRepository;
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
 * Unit guardrail for {@link CollaboratorCandidates} — the global and model-scoped lookups, the
 * {@code create} overloads (with their association-type defaulting) and the idempotent
 * {@code findOrCreate}.
 */
@ExtendWith(MockitoExtension.class)
class CollaboratorCandidatesTest {

    @Mock private RepositoryService repositoryService;
    @Mock private FactoryService factoryService;
    @Mock private CollaboratorCddRepository collaboratorCddRepository;

    private CollaboratorCandidates classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new CollaboratorCandidates(repositoryService, factoryService, collaboratorCddRepository);
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final CollaboratorCdd owns = new CollaboratorCdd();
        when(repositoryService.allInstances(CollaboratorCdd.class)).thenReturn(List.of(owns));
        assertThat(classUnderTest.listAll()).containsExactly(owns);
    }

    @Test
    void findByCandidateNameFallsBackToTheGlobalLookupWhenNoModelIsGiven() {
        final CollaboratorCdd owns = new CollaboratorCdd();
        when(collaboratorCddRepository.findByCandidateName("owns")).thenReturn(owns);
        assertThat(classUnderTest.findByCandidateName("owns", null)).isSameAs(owns);
    }

    @Test
    void findByCandidateNameScopesToTheModelWhenOneIsGiven() {
        final DomainModel model = new DomainModel();
        final CollaboratorCdd owns = new CollaboratorCdd();
        when(collaboratorCddRepository.findByCandidateNameAndDomainModel("owns", model)).thenReturn(owns);
        assertThat(classUnderTest.findByCandidateName("owns", model)).isSameAs(owns);
    }

    @Test
    void createDefaultsToAPlainAssociation() {
        when(factoryService.detachedEntity(CollaboratorCdd.class)).thenAnswer(invocation -> new CollaboratorCdd());
        final ClassCdd pet = new ClassCdd();
        final ClassCdd owner = new ClassCdd();

        final CollaboratorCdd owns = classUnderTest.create("Pet owns Owner", pet, owner);

        assertThat(owns.getCandidateName()).isEqualTo("Pet owns Owner");
        assertThat(owns.getCandidateType()).isEqualTo("CollaboratorCdd");
        assertThat(owns.getSource()).isSameAs(pet);
        assertThat(owns.getTarget()).isSameAs(owner);
        assertThat(owns.getType()).isEqualTo(AssociationType.ASSOCIATION);
        assertThat(pet.collaboratorList).containsExactly(owns);
        verify(repositoryService).persist(owns);
    }

    @Test
    void createKeepsTheExplicitAssociationTypeAndRegistersItOnTheModel() {
        when(factoryService.detachedEntity(CollaboratorCdd.class)).thenAnswer(invocation -> new CollaboratorCdd());
        final ClassCdd child = new ClassCdd();
        final ClassCdd parent = new ClassCdd();
        final DomainModel model = new DomainModel();

        final CollaboratorCdd isA = classUnderTest.create(
                "Child is a Parent", child, parent, model, AssociationType.GENERALIZATION);

        assertThat(isA.getType()).isEqualTo(AssociationType.GENERALIZATION);
        assertThat(model.collaboratorList).containsExactly(isA);
    }

    @Test
    void createWithANullTypeFallsBackToAPlainAssociation() {
        when(factoryService.detachedEntity(CollaboratorCdd.class)).thenAnswer(invocation -> new CollaboratorCdd());
        final ClassCdd pet = new ClassCdd();
        final ClassCdd owner = new ClassCdd();

        final CollaboratorCdd owns = classUnderTest.create("owns", pet, owner, null, null);

        assertThat(owns.getType()).isEqualTo(AssociationType.ASSOCIATION);
    }

    @Test
    void findOrCreateReturnsTheExistingAssociation() {
        final CollaboratorCdd existing = new CollaboratorCdd();
        when(collaboratorCddRepository.findByCandidateName("owns")).thenReturn(existing);

        assertThat(classUnderTest.findOrCreate("owns", new ClassCdd(), new ClassCdd(), null)).isSameAs(existing);
        verify(factoryService, never()).detachedEntity(any());
    }

    @Test
    void findOrCreateCreatesWhenAbsent() {
        when(collaboratorCddRepository.findByCandidateName("owns")).thenReturn(null);
        when(factoryService.detachedEntity(CollaboratorCdd.class)).thenAnswer(invocation -> new CollaboratorCdd());

        final CollaboratorCdd owns = classUnderTest.findOrCreate(
                "owns", new ClassCdd(), new ClassCdd(), null, AssociationType.COMPOSITION);

        assertThat(owns.getType()).isEqualTo(AssociationType.COMPOSITION);
    }
}
