package domox.dom.crc.model;

import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The assembled model: which classes and which collaborations are part of it.
 *
 * <p>The load-bearing test here is
 * {@link #includedClasses_keepsAClassThatIsOnlyTheTargetOfAMaterialCollaboration()} — the case that
 * made this class necessary.  Ingestion attaches a {@link CollaboratorCdd} to its <em>source</em>
 * only, so a class that is merely the target of a relation has an empty {@code collaboratorList} of
 * its own; asking the class "do you have content?" would drop a box that is unmistakably in the
 * diagram, because it is one end of a drawn edge.</p>
 *
 * <p>The {@code filteredClasses*} tests cover the second view: the model's approved classes with the ones
 * that carry nothing a reader can see removed.  They pin the keep-rules — approved content, being used as
 * an approved operation's argument type, or sitting in Core or Shared — the negative (an
 * <em>unapproved</em> parameter names nothing), and the one way the filtered view is not merely a subset
 * of the whole model: a class an approved operation takes as an argument is drawn even when the whole
 * model omits it.</p>
 */
class ModelContentTest {

    @Test
    void materialCollaborations_requiresAnApprovedCollaborationBetweenApprovedClasses() {
        // given — one material collaboration, one never approved, one with an unapproved end
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(empty("Store"));
        final ClassCdd till = approved(empty("Till"));
        final ClassCdd draft = empty("Draft");
        final CollaboratorCdd material = collaboration(model, "has", store, till);
        approved(material);
        collaboration(model, "maybe", store, till);
        approved(collaboration(model, "drafts", store, draft));

        // when / then
        assertThat(ModelContent.materialCollaborations(model)).containsExactly(material);
    }

    @Test
    void includedClasses_requiresTheClassItselfToBeApproved() {
        // given — approved content, but the class itself was never reviewed
        final DomainModel model = new DomainModel();
        final ClassCdd store = empty("Store");
        store.responsibilityList.add(approved(new ResponsibilityCdd("browse", List.of(), "void")));
        model.classList.add(store);

        // when / then
        assertThat(ModelContent.includedClasses(model)).isEmpty();
    }

    @Test
    void includedClasses_keepsAClassThatIsOnlyTheTargetOfAMaterialCollaboration() {
        // given — "Till" has no members and owns no collaboration (ingestion attached the relation to
        //         its source), yet it is one end of a drawn edge
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(empty("Store"));
        store.responsibilityList.add(approved(new ResponsibilityCdd("browse", List.of(), "void")));
        final ClassCdd till = approved(empty("Till"));
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);

        // when / then
        assertThat(ModelContent.includedClasses(model)).containsExactly(store, till);
    }

    @Test
    void emptyClasses_isTheComplementOfIncludedClasses() {
        // given — one class with content, one only connected, one with neither, one not approved
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(empty("Store"));
        store.responsibilityList.add(approved(new ResponsibilityCdd("browse", List.of(), "void")));
        final ClassCdd till = approved(empty("Till"));
        final ClassCdd ghost = approved(empty("Ghost"));
        final ClassCdd draft = empty("Draft");
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);
        model.classList.add(ghost);
        model.classList.add(draft);

        // when / then — the unapproved class is in neither list
        assertThat(ModelContent.includedClasses(model)).containsExactly(store, till);
        assertThat(ModelContent.emptyClasses(model)).containsExactly(ghost);
    }

    @Test
    void aNullModelOrListYieldsNothingInsteadOfThrowing() {
        assertThat(ModelContent.includedClasses(null)).isEmpty();
        assertThat(ModelContent.filteredClasses(null)).isEmpty();
        assertThat(ModelContent.emptyClasses(null)).isEmpty();
        assertThat(ModelContent.materialCollaborations(null)).isEmpty();

        final DomainModel bare = new DomainModel();
        bare.classList = null;
        bare.collaboratorList = null;
        bare.responsibilityList = null;
        assertThat(ModelContent.includedClasses(bare)).isEmpty();
        assertThat(ModelContent.filteredClasses(bare)).isEmpty();
        assertThat(ModelContent.emptyClasses(bare)).isEmpty();
        assertThat(ModelContent.materialCollaborations(bare)).isEmpty();
    }

    @Test
    void aNullEntryInTheListsIsIgnored() {
        // given — a half-built list
        final DomainModel model = new DomainModel();
        model.classList.add(null);
        model.collaboratorList.add(null);
        model.responsibilityList.add(null);

        // when / then — no list reports the null, and none throws
        assertThat(ModelContent.includedClasses(model)).isEmpty();
        assertThat(ModelContent.filteredClasses(model)).isEmpty();
        assertThat(ModelContent.emptyClasses(model)).isEmpty();
        assertThat(ModelContent.materialCollaborations(model)).isEmpty();
    }

    // --- the filtered view -----------------------------------------------------

    @Test
    void filteredClasses_dropsAClassThatOnlyARelationTouches() {
        // given — "Till" has no members and owns no collaboration; only a relation makes it included
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store"));
        final ClassCdd till = approved(empty("Till"));
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);

        // when / then — the model keeps both, the filtered view keeps only the one with content
        assertThat(ModelContent.includedClasses(model)).containsExactly(store, till);
        assertThat(ModelContent.filteredClasses(model)).containsExactly(store);
    }

    @Test
    void filteredClasses_keepsAClassUsedAsAnApprovedArgumentType() {
        // given — "Payment" has nothing of its own, but an approved operation takes it as a parameter
        final DomainModel model = new DomainModel();
        final ClassCdd customer = approved(empty("Customer"));
        final ClassCdd payment = approved(empty("Payment"));
        final ResponsibilityCdd pay = approved(operation("pay", parameter("amount", "Payment")));
        customer.responsibilityList.add(pay);
        model.responsibilityList.add(pay);
        approved(collaboration(model, "pays", customer, payment));
        model.classList.add(customer);
        model.classList.add(payment);

        // when / then — the class named as an argument type is kept
        assertThat(ModelContent.filteredClasses(model)).containsExactly(customer, payment);
    }

    @Test
    void filteredClasses_ignoresTheTypeOfAnUnapprovedParameter() {
        // given — the only mention of "Payment" is a parameter that was never approved
        final DomainModel model = new DomainModel();
        final ClassCdd customer = approved(withResponsibility("Customer"));
        final ClassCdd payment = approved(empty("Payment"));
        final ResponsibilityCdd pay = operation("pay", new ResponsibilityParameter("amount", "Payment"));
        customer.responsibilityList.add(pay);
        model.responsibilityList.add(pay);
        approved(collaboration(model, "pays", customer, payment));
        model.classList.add(customer);
        model.classList.add(payment);

        // when / then — an unreviewed parameter does not render, so the class it names is not "used"
        assertThat(ModelContent.includedClasses(model)).containsExactly(customer, payment);
        assertThat(ModelContent.filteredClasses(model)).containsExactly(customer);
    }

    @Test
    void filteredClasses_keepsAnEmptyClassInCoreOrShared() {
        // given — three empty classes, one relation each, in Core, in Shared (classified GENERIC) and
        //         in another sub-domain
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store"));
        final ClassCdd core = approved(inSubDomain("CoreThing", "Core", SubDomainClassification.CORE));
        final ClassCdd shared = approved(inSubDomain("SharedThing", "Shared", SubDomainClassification.GENERIC));
        final ClassCdd other = approved(inSubDomain("Other", "Retail", SubDomainClassification.SUPPORTING));
        approved(collaboration(model, "usesCore", store, core));
        approved(collaboration(model, "usesShared", store, shared));
        approved(collaboration(model, "usesOther", store, other));
        model.classList.add(store);
        model.classList.add(core);
        model.classList.add(shared);
        model.classList.add(other);

        // when / then — Core and Shared are matched on the *name*, not the classification: Shared is GENERIC
        assertThat(ModelContent.includedClasses(model)).containsExactly(store, core, shared, other);
        assertThat(ModelContent.filteredClasses(model)).containsExactly(store, core, shared);
    }

    @Test
    void filteredClasses_keepsAClassUsedAsAnArgumentTypeEvenWhenTheWholeModelOmitsIt() {
        // given — "Payment" has no content and no relation, so the whole model does not contain it; an
        //         approved operation still takes it as a parameter
        final DomainModel model = new DomainModel();
        final ClassCdd customer = approved(withResponsibility("Customer"));
        final ClassCdd payment = approved(empty("Payment"));
        final ResponsibilityCdd pay = approved(operation("pay", parameter("amount", "Payment")));
        customer.responsibilityList.add(pay);
        model.responsibilityList.add(pay);
        model.classList.add(customer);
        model.classList.add(payment);

        // when / then — the whole model omits Payment, the filtered view draws it
        assertThat(ModelContent.includedClasses(model)).containsExactly(customer);
        assertThat(ModelContent.filteredClasses(model)).containsExactly(customer, payment);
    }

    @Test
    void filteredClasses_neverContainsAnUnapprovedClass() {
        // given — a class with content, an approved-but-empty one, and an unapproved one
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store"));
        final ClassCdd ghost = approved(empty("Ghost"));
        final ClassCdd draft = empty("Draft");
        model.classList.add(store);
        model.classList.add(ghost);
        model.classList.add(draft);

        // when / then — the filtered view is drawn from the model's approved classes, and nothing else
        assertThat(ModelContent.filteredClasses(model)).containsExactly(store);
    }

    // --- helpers --------------------------------------------------------------

    /** A class with no members at all. */
    private static ClassCdd empty(final String name) {
        return new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    }

    /** A class with a single approved responsibility — so it carries approved content of its own. */
    private static ClassCdd withResponsibility(final String name) {
        final ClassCdd clazz = empty(name);
        clazz.responsibilityList.add(approved(new ResponsibilityCdd("browse", List.of(), "void")));
        return clazz;
    }

    /** An empty class assigned to a named sub-domain. */
    private static ClassCdd inSubDomain(final String name, final String subDomainName,
                                        final SubDomainClassification classification) {
        final SubDomain subDomain = new SubDomain();
        subDomain.setName(subDomainName);
        subDomain.setClassification(classification);
        final ClassCdd clazz = empty(name);
        clazz.setSubDomain(subDomain);
        return clazz;
    }

    /** An operation carrying the given parameters. */
    private static ResponsibilityCdd operation(final String name, final ResponsibilityParameter... parameters) {
        return new ResponsibilityCdd(name, List.of(parameters), "void");
    }

    /** An approved parameter of the given type — the model's "argument type". */
    private static ResponsibilityParameter parameter(final String name, final String type) {
        return approved(new ResponsibilityParameter(name, type));
    }

    /** Registers a collaboration the way ingestion does — on its source, and on the model. */
    private static CollaboratorCdd collaboration(final DomainModel model, final String name,
                                                 final ClassCdd source, final ClassCdd target) {
        final CollaboratorCdd collaboration = new CollaboratorCdd(name, source, target);
        source.addCollaborator(collaboration);
        model.collaboratorList.add(collaboration);
        return collaboration;
    }

    /** Approves a candidate by attaching an {@code APPROVED} review to it. */
    private static <T extends Candidate> T approved(final T candidate) {
        final Review review = new Review();
        review.setCandidate(candidate);
        review.setStatus(ReviewStatus.APPROVED);
        review.setUser("agent");
        review.setCreatedAt(Timestamp.from(Instant.now()));
        candidate.getReviews().add(review);
        return candidate;
    }
}
