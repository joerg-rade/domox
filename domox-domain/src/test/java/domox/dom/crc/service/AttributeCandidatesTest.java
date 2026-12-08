package domox.dom.crc.service;

import domox.dom.crc.model.AttributeCdd;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.repository.AttributeCddRepository;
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
 * Unit guardrail for {@link AttributeCandidates} — the scoped lookup, the owner-resolving
 * {@code create}, and the idempotent {@code findOrCreate} (which updates the attribute's type when a
 * later match states a different one).
 */
@ExtendWith(MockitoExtension.class)
class AttributeCandidatesTest {

    @Mock private RepositoryService repositoryService;
    @Mock private FactoryService factoryService;
    @Mock private AttributeCddRepository attributeCddRepository;
    @Mock private ClassCandidates classCandidates;

    private AttributeCandidates classUnderTest;

    @BeforeEach
    void setUp() {
        classUnderTest = new AttributeCandidates(
                repositoryService, factoryService, attributeCddRepository, classCandidates);
    }

    @Test
    void listAllDelegatesToTheRepository() {
        final AttributeCdd name = new AttributeCdd("name", "String");
        when(repositoryService.allInstances(AttributeCdd.class)).thenReturn(List.of(name));
        assertThat(classUnderTest.listAll()).containsExactly(name);
    }

    @Test
    void findByClassAndNameReturnsNullWhenTheOwningClassIsMissing() {
        when(classCandidates.findByCandidateName("Pet", null)).thenReturn(null);
        assertThat(classUnderTest.findByClassAndName("Pet", "name", null)).isNull();
    }

    @Test
    void findByClassAndNameReturnsThePropertyOfTheOwningClass() {
        final ClassCdd pet = new ClassCdd();
        final AttributeCdd name = new AttributeCdd("name", "String");
        when(classCandidates.findByCandidateName("Pet", null)).thenReturn(pet);
        when(attributeCddRepository.findByClassCddAndCandidateName(pet, "name")).thenReturn(name);

        assertThat(classUnderTest.findByClassAndName("Pet", "name", null)).isSameAs(name);
    }

    @Test
    void createResolvesTheOwningClassAndPersistsTheProperty() {
        final ClassCdd pet = new ClassCdd();
        when(factoryService.detachedEntity(AttributeCdd.class)).thenAnswer(invocation -> new AttributeCdd());
        when(classCandidates.findOrCreate("Pet", null)).thenReturn(pet);

        final AttributeCdd name = classUnderTest.create("Pet", "name", "String");

        assertThat(name.getCandidateName()).isEqualTo("name");
        assertThat(name.getCandidateType()).isEqualTo("AttributeCdd");
        assertThat(name.type).isEqualTo("String");
        assertThat(name.classCdd).isSameAs(pet);
        assertThat(pet.attributeList).containsExactly(name);
        verify(repositoryService).persist(name);
    }

    @Test
    void createAlsoRegistersThePropertyOnTheModel() {
        final DomainModel model = new DomainModel();
        final ClassCdd pet = new ClassCdd();
        when(factoryService.detachedEntity(AttributeCdd.class)).thenAnswer(invocation -> new AttributeCdd());
        when(classCandidates.findOrCreate("Pet", model)).thenReturn(pet);

        final AttributeCdd name = classUnderTest.create("Pet", "name", "String", model);

        assertThat(model.attributeList).containsExactly(name);
        assertThat(name.domainModel).isSameAs(model);
    }

    @Test
    void createReturnsNullWhenTheOwningClassIsBlocked() {
        when(factoryService.detachedEntity(AttributeCdd.class)).thenAnswer(invocation -> new AttributeCdd());
        when(classCandidates.findOrCreate("Actor", null)).thenReturn(null);

        assertThat(classUnderTest.create("Actor", "name", "String")).isNull();
        verify(repositoryService, never()).persist(any(AttributeCdd.class));
    }

    @Test
    void findOrCreateCreatesWhenAbsent() {
        final ClassCdd pet = new ClassCdd();
        when(classCandidates.findByCandidateName("Pet", null)).thenReturn(null);
        when(factoryService.detachedEntity(AttributeCdd.class)).thenAnswer(invocation -> new AttributeCdd());
        when(classCandidates.findOrCreate("Pet", null)).thenReturn(pet);

        assertThat(classUnderTest.findOrCreate("Pet", "name", "String").type).isEqualTo("String");
    }

    @Test
    void findOrCreateKeepsTheTypeWhenItIsUnchanged() {
        final ClassCdd pet = new ClassCdd();
        final AttributeCdd existing = new AttributeCdd("name", "String");
        when(classCandidates.findByCandidateName("Pet", null)).thenReturn(pet);
        when(attributeCddRepository.findByClassCddAndCandidateName(pet, "name")).thenReturn(existing);

        assertThat(classUnderTest.findOrCreate("Pet", "name", "String")).isSameAs(existing);
        verify(repositoryService, never()).persist(existing);
    }

    @Test
    void findOrCreateUpdatesTheTypeWhenItChanges() {
        final ClassCdd pet = new ClassCdd();
        final AttributeCdd existing = new AttributeCdd("age", "String");
        when(classCandidates.findByCandidateName("Pet", null)).thenReturn(pet);
        when(attributeCddRepository.findByClassCddAndCandidateName(pet, "age")).thenReturn(existing);

        assertThat(classUnderTest.findOrCreate("Pet", "age", "int")).isSameAs(existing);
        assertThat(existing.type).isEqualTo("int");
        verify(repositoryService).persist(existing);
    }
}
