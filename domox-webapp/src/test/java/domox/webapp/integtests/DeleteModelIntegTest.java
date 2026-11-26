package domox.webapp.integtests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;

import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.services.xactn.TransactionService;

import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.AttributeCdd;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ResponsibilityCdd;
import domox.dom.crc.repository.AttributeCddRepository;
import domox.dom.crc.repository.ClassCddRepository;
import domox.dom.crc.repository.CollaboratorCddRepository;
import domox.dom.crc.repository.DomainModelRepository;
import domox.dom.crc.repository.ResponsibilityCddRepository;
import domox.dom.crc.service.DomainModels;
import domox.dom.requirements.Corpus;

/**
 * Regression test for {@code DomainModels#deleteModel(DomainModel)} — the counterpart of
 * {@link DeleteCorpusIntegTest} for a model that <em>no corpus owns</em>.
 *
 * <p><b>Why a real database is needed.</b>  The unit test ({@code DomainModelsTest}) pins the
 * <em>order</em> in which the candidates are registered for removal; only a database can say whether
 * that order is the one the foreign keys require.  All four candidate tables point back at the
 * {@code DomainModel} ({@code FK_..._DOMAINMODEL_ID}), and EclipseLink may issue the {@code DELETE} on
 * the model before the still-referencing children are gone — the failure mode {@code CorpusDeletion}
 * documents.  So this deletes a stray model holding a class, a class-owned action, an orphan action, a
 * property and an association, flushes, and asserts the flush did not trip an FK.</p>
 */
@Transactional
class DeleteModelIntegTest extends ApplicationIntegTestAbstract {

    @Inject private DomainModels domainModels;
    @Inject private RepositoryService repositoryService;
    @Inject private TransactionService transactionService;
    @Inject private DomainModelRepository domainModelRepository;
    @Inject private ClassCddRepository classCddRepository;
    @Inject private ResponsibilityCddRepository responsibilityCddRepository;
    @Inject private AttributeCddRepository attributeCddRepository;
    @Inject private CollaboratorCddRepository collaboratorCddRepository;

    @Test
    void deleteModel_removesTheModel_TogetherWithOrphanAndClassOwnedCandidates() {
        // given: a stray model — no corpus owns it — holding a class, a class-owned action,
        //        an orphan action, a property and an association
        final DomainModel model = domainModels.create();

        final ClassCdd customer = classCdd("Customer", model);
        final ClassCdd store = classCdd("Store", model);

        final AttributeCdd age = new AttributeCdd("age", "int");
        age.setCandidateType("AttributeCdd");
        age.domainModel = model;
        age.classCdd = customer;
        customer.attributeList.add(age);
        model.attributeList.add(age);

        final ResponsibilityCdd purchase = responsibilityCdd("purchase", model);
        purchase.classCdd = customer;
        customer.responsibilityList.add(purchase);
        model.responsibilityList.add(purchase);

        // orphan action — no owning class, reachable only through the model
        model.responsibilityList.add(responsibilityCdd("orphanAction", model));

        final CollaboratorCdd customerStore = new CollaboratorCdd("Customer_Store", customer, store);
        customerStore.setCandidateType("CollaboratorCdd");
        customerStore.setDomainModel(model);
        customerStore.setType(AssociationType.ASSOCIATION);
        customer.addCollaborator(customerStore);
        model.collaboratorList.add(customerStore);

        repositoryService.persistAndFlush(model);
        transactionService.flushTransaction();

        // sanity: everything is present before the deletion
        assertThat(domainModelRepository.findAll()).hasSize(1);
        assertThat(classCddRepository.findAll()).hasSize(2);
        assertThat(responsibilityCddRepository.findAll()).hasSize(2);
        assertThat(attributeCddRepository.findAll()).hasSize(1);
        assertThat(collaboratorCddRepository.findAll()).hasSize(1);

        // when: the stray model is deleted
        wrap(domainModels).deleteModel(model);
        transactionService.flushTransaction();

        // then: the model and every candidate of it is gone (the flush did not trip an FK)
        assertThat(domainModelRepository.findAll()).isEmpty();
        assertThat(classCddRepository.findAll()).isEmpty();
        assertThat(responsibilityCddRepository.findAll()).isEmpty();
        assertThat(attributeCddRepository.findAll()).isEmpty();
        assertThat(collaboratorCddRepository.findAll()).isEmpty();
    }

    @Test
    void deleteModel_refusesAModelACorpusOwns_AndLeavesItIntact() {
        // given: a corpus owning a model that holds one class
        final Corpus corpus = new Corpus();
        corpus.setTitle("Delete Refusal");
        corpus.setAnalyzedAt(new Timestamp(System.currentTimeMillis()));
        final DomainModel model = domainModels.create();
        classCdd("Customer", model);
        corpus.setDomainModel(model);
        repositoryService.persistAndFlush(corpus);
        transactionService.flushTransaction();

        // when / then: refused, naming the owning corpus, and nothing is removed
        assertThatThrownBy(() -> wrap(domainModels).deleteModel(model))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Delete Refusal");
        assertThat(domainModelRepository.findAll()).hasSize(1);
        assertThat(classCddRepository.findAll()).hasSize(1);
    }

    private ClassCdd classCdd(final String name, final DomainModel model) {
        final ClassCdd clazz = new ClassCdd();
        clazz.setCandidateName(name);
        clazz.setCandidateType("ClassCdd");
        clazz.domainModel = model;
        model.classList.add(clazz);
        return clazz;
    }

    private ResponsibilityCdd responsibilityCdd(final String name, final DomainModel model) {
        final ResponsibilityCdd responsibility = new ResponsibilityCdd();
        responsibility.setCandidateName(name);
        responsibility.setCandidateType("ResponsibilityCdd");
        responsibility.setOutputType("void");
        responsibility.domainModel = model;
        return responsibility;
    }
}
