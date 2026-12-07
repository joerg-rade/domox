package domox.dom.crc.model;

import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The model-consistency rule for generalizations: a material is-a edge may not cross two differing
 * {@link DddArchetype}s — nor two differing {@link ClassType}s (Coad colours).
 *
 * <p>The case this pins is the one that reached the diagram: a {@code <<Value Object>>} drawn as a
 * kind of {@code <<Entity>>}.  The archetype is derived from the class's own shape and the edge from
 * the edge alone, so nothing but this rule relates them.  The colour half is the same contradiction
 * in Coad's vocabulary: an abstract {@code ROLE} (such as {@code PartyRole}) whose subclasses were
 * classified across all four colours.</p>
 *
 * <p>Entities are hand-built (no database, no container): the facts the rules read — an approved
 * association between approved classes, each class's {@code dddArchetype}, and each class's
 * {@code classType} — are plain state.</p>
 */
class ModelConsistencyTest {

    @Test
    void flagsAGeneralizationFromAValueObjectToAnEntity() {
        // given — "Policy" is a value object inheriting "Rule", an entity (the reported defect)
        final DomainModel model = new DomainModel();
        final ClassCdd rule = approved(entity("Rule"));
        final ClassCdd policy = approved(valueObject("Policy"));
        final CollaboratorCdd edge = approved(generalization(model, policy, rule));

        // when / then
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).containsExactly(edge);
    }

    @Test
    void flagsAGeneralizationFromAnEntityToAValueObject() {
        // given — the reverse direction: an entity inheriting a value object
        final DomainModel model = new DomainModel();
        final ClassCdd money = approved(valueObject("Money"));
        final ClassCdd payment = approved(entity("Payment"));
        final CollaboratorCdd edge = approved(generalization(model, payment, money));

        // when / then — differing archetypes, either direction, is a contradiction
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).containsExactly(edge);
    }

    @Test
    void flagsAGeneralizationBetweenAnEntityAndAService() {
        // given — a service is a third archetype, and an entity is not a kind of it
        final DomainModel model = new DomainModel();
        final ClassCdd booking = approved(service("Booking"));
        final ClassCdd store = approved(entity("Store"));
        final CollaboratorCdd edge = approved(generalization(model, store, booking));

        // when / then
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).containsExactly(edge);
    }

    @Test
    void acceptsAGeneralizationWithinOneArchetype() {
        // given — two entities: an entity may be a kind of another entity
        final DomainModel model = new DomainModel();
        final ClassCdd party = approved(entity("Party"));
        final ClassCdd store = approved(entity("Store"));
        approved(generalization(model, store, party));

        // when / then
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void ignoresANonGeneralizationEvenWhenTheArchetypesDiffer() {
        // given — a plain association between an entity and a value object: a perfectly fine edge
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(entity("Store"));
        final ClassCdd money = approved(valueObject("Money"));
        approved(collaboration(model, "accepts", store, money, AssociationType.ASSOCIATION));

        // when / then — only an is-a edge carries identity, so only it is constrained
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void ignoresAMaterialGeneralizationWhoseAssociationIsUnapproved() {
        // given — a cross-archetype generalization whose own review was not approved
        final DomainModel model = new DomainModel();
        final ClassCdd rule = approved(entity("Rule"));
        final ClassCdd policy = approved(valueObject("Policy"));
        generalization(model, policy, rule);

        // when / then — not material, so it states nothing about the model
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void treatsNullAndEmptyModelsAsHavingNoViolations() {
        assertThat(ModelConsistency.crossArchetypeGeneralizations(null)).isEmpty();
        assertThat(ModelConsistency.crossArchetypeGeneralizations(new DomainModel())).isEmpty();
        assertThat(ModelConsistency.isCrossArchetypeGeneralization(null)).isFalse();
    }

    // --- reconciliation -------------------------------------------------------

    @Test
    void reconcile_makesAValueObjectChildTakeItsEntityParentArchetype() {
        // given — "Store" is a shape-derived value object inheriting the entity "Party"
        final DomainModel model = new DomainModel();
        final ClassCdd party = approved(entity("Party"));
        final ClassCdd store = approved(valueObject("Store"));
        generalization(model, store, party);

        // when
        final int corrections = ModelConsistency.reconcileDddArchetypes(model);

        // then — the contradiction is gone: the child is now an entity
        assertThat(corrections).isEqualTo(1);
        assertThat(store.dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_followsAChainToTheRootArchetype() {
        // given — root(entity) <- mid(vo) <- leaf(vo): the leaf inherits through the mid
        final DomainModel model = new DomainModel();
        final ClassCdd root = approved(entity("Observation"));
        final ClassCdd mid = approved(valueObject("Record"));
        final ClassCdd leaf = approved(valueObject("FeedbackRecord"));
        generalization(model, mid, root);
        generalization(model, leaf, mid);

        // when
        ModelConsistency.reconcileDddArchetypes(model);

        // then — both mid and leaf take the root's entity archetype
        assertThat(mid.dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(leaf.dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_letsAnEntityParentDominateAValueObjectParent() {
        // given — a child of both an entity and a value object (the real model's PartyRole/Provider shape)
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(entity("PartyRole"));
        final ClassCdd provider = approved(valueObject("Provider"));
        final ClassCdd alternative = approved(valueObject("AlternativeProvider"));
        generalization(model, provider, partyRole);     // Provider --|> PartyRole
        generalization(model, alternative, partyRole);  // AlternativeProvider --|> PartyRole
        generalization(model, alternative, provider);   // AlternativeProvider --|> Provider

        // when
        ModelConsistency.reconcileDddArchetypes(model);

        // then — identity dominates: every class becomes an entity, and no edge crosses archetypes
        assertThat(provider.dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(alternative.dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_leavesAStandaloneServiceAlone() {
        // given — a stateless service with no generalization at all
        final DomainModel model = new DomainModel();
        final ClassCdd booking = approved(service("Booking"));

        // when
        final int corrections = ModelConsistency.reconcileDddArchetypes(model);

        // then — nothing inherits, so nothing is reconciled
        assertThat(corrections).isZero();
        assertThat(booking.dddArchetype).isEqualTo(DddArchetype.SERVICE);
    }

    @Test
    void reconcile_isIdempotent() {
        // given — a model with one contradiction
        final DomainModel model = new DomainModel();
        final ClassCdd party = approved(entity("Party"));
        final ClassCdd store = approved(valueObject("Store"));
        generalization(model, store, party);

        // when — reconciled twice
        final int first = ModelConsistency.reconcileDddArchetypes(model);
        final int second = ModelConsistency.reconcileDddArchetypes(model);

        // then — the second run is a no-op
        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
    }

    @Test
    void reconcile_terminatesOnAGeneralizationCycle() {
        // given — a model defect: A --|> B and B --|> A
        final DomainModel model = new DomainModel();
        final ClassCdd a = approved(valueObject("A"));
        final ClassCdd b = approved(entity("B"));
        generalization(model, a, b);
        generalization(model, b, a);

        // when / then — it terminates and leaves no cross-archetype edge (a cycle is made consistent)
        ModelConsistency.reconcileDddArchetypes(model);
        assertThat(ModelConsistency.crossArchetypeGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_treatsANullOrBareModelAsNothingToDo() {
        assertThat(ModelConsistency.reconcileDddArchetypes(null)).isZero();
        assertThat(ModelConsistency.reconcileDddArchetypes(new DomainModel())).isZero();
    }

    // --- Coad colours ---------------------------------------------------------

    @Test
    void flagsAGeneralizationAcrossTwoColours() {
        // given — "PartyRole" is a ROLE, its subclass "Store" was classified a PARTY_PLACE_THING
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(role("PartyRole"));
        final ClassCdd store = approved(partyPlaceThing("Store"));
        final CollaboratorCdd edge = approved(generalization(model, store, partyRole));

        // when / then
        assertThat(ModelConsistency.crossColorGeneralizations(model)).containsExactly(edge);
    }

    @Test
    void acceptsAGeneralizationWithinOneColour() {
        // given — two roles: a role may be a kind of another role
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(role("PartyRole"));
        final ClassCdd customer = approved(role("Customer"));
        approved(generalization(model, customer, partyRole));

        // when / then
        assertThat(ModelConsistency.crossColorGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_makesADescriptionChildTakeItsRoleParentColour() {
        // given — "Store" is a shape-derived DESCRIPTION inheriting the ROLE "PartyRole"
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(role("PartyRole"));
        final ClassCdd store = approved(description("Store"));
        generalization(model, store, partyRole);

        // when
        final int corrections = ModelConsistency.reconcileClassTypes(model);

        // then — the contradiction is gone: the child now carries the parent's colour
        assertThat(corrections).isEqualTo(1);
        assertThat(store.classType).isEqualTo(ClassType.ROLE);
        assertThat(ModelConsistency.crossColorGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_letsAMomentIntervalParentDominateADescriptionParent() {
        // given — a child of both a MOMENT_INTERVAL and a DESCRIPTION
        final DomainModel model = new DomainModel();
        final ClassCdd order = approved(momentInterval("Order"));
        final ClassCdd thing = approved(description("Thing"));
        final ClassCdd line = approved(description("OrderLine"));
        generalization(model, line, order);    // OrderLine --|> Order
        generalization(model, line, thing);    // OrderLine --|> Thing

        // when
        ModelConsistency.reconcileClassTypes(model);

        // then — the more distinctive colour wins, and no edge crosses colours
        assertThat(line.classType).isEqualTo(ClassType.MOMENT_INTERVAL);
        assertThat(ModelConsistency.crossColorGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_keepsCoadAndDddConsistent() {
        // given — the real defect: a ROLE parent whose child was shape-classified a DESCRIPTION,
        // which is the one colour that maps to VALUE_OBJECT — the two rules must not disagree
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(role("PartyRole"));
        final ClassCdd store = approved(description("Store"));
        partyRole.dddArchetype = DddArchetype.ENTITY;
        store.dddArchetype = DddArchetype.VALUE_OBJECT;
        generalization(model, store, partyRole);

        // when — both passes run, as the pipeline runs them
        ModelConsistency.reconcileDddArchetypes(model);
        ModelConsistency.reconcileClassTypes(model);

        // then — colour and archetype tell the same story: the child is a role and an entity
        assertThat(store.classType).isEqualTo(ClassType.ROLE);
        assertThat(store.dddArchetype).isEqualTo(DddArchetype.ENTITY);
    }

    @Test
    void reconcile_isIdempotentForColours() {
        // given — a model with one colour contradiction
        final DomainModel model = new DomainModel();
        final ClassCdd partyRole = approved(role("PartyRole"));
        final ClassCdd store = approved(description("Store"));
        generalization(model, store, partyRole);

        // when — reconciled twice
        final int first = ModelConsistency.reconcileClassTypes(model);
        final int second = ModelConsistency.reconcileClassTypes(model);

        // then — the second run is a no-op
        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
    }

    @Test
    void reconcile_terminatesOnAColourCycle() {
        // given — a model defect: A --|> B and B --|> A across two colours
        final DomainModel model = new DomainModel();
        final ClassCdd a = approved(description("A"));
        final ClassCdd b = approved(role("B"));
        generalization(model, a, b);
        generalization(model, b, a);

        // when / then — it terminates and leaves no cross-colour edge
        ModelConsistency.reconcileClassTypes(model);
        assertThat(ModelConsistency.crossColorGeneralizations(model)).isEmpty();
    }

    @Test
    void reconcile_treatsANullOrBareModelAsNothingToDoForColours() {
        assertThat(ModelConsistency.reconcileClassTypes(null)).isZero();
        assertThat(ModelConsistency.reconcileClassTypes(new DomainModel())).isZero();
        assertThat(ModelConsistency.crossColorGeneralizations(null)).isEmpty();
        assertThat(ModelConsistency.isCrossColorGeneralization(null)).isFalse();
    }

    // --- helpers --------------------------------------------------------------

    /** A class with no members at all, classified ENTITY by default. */
    private static ClassCdd empty(final String name) {
        return new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    }

    private static ClassCdd entity(final String name) {
        final ClassCdd clazz = empty(name);
        clazz.dddArchetype = DddArchetype.ENTITY;
        return clazz;
    }

    private static ClassCdd valueObject(final String name) {
        final ClassCdd clazz = empty(name);
        clazz.dddArchetype = DddArchetype.VALUE_OBJECT;
        return clazz;
    }

    private static ClassCdd service(final String name) {
        final ClassCdd clazz = empty(name);
        clazz.dddArchetype = DddArchetype.SERVICE;
        return clazz;
    }

    /** A class with no members at all, carrying the given Coad colour. */
    private static ClassCdd colored(final String name, final ClassType color) {
        final ClassCdd clazz = empty(name);
        clazz.classType = color;
        return clazz;
    }

    private static ClassCdd momentInterval(final String name) {
        return colored(name, ClassType.MOMENT_INTERVAL);
    }

    private static ClassCdd role(final String name) {
        return colored(name, ClassType.ROLE);
    }

    private static ClassCdd description(final String name) {
        return colored(name, ClassType.DESCRIPTION);
    }

    private static ClassCdd partyPlaceThing(final String name) {
        return colored(name, ClassType.PARTY_PLACE_THING);
    }

    /** A generalization {@code source --|> target} registered the way ingestion does. */
    private static CollaboratorCdd generalization(final DomainModel model, final ClassCdd source,
                                                  final ClassCdd target) {
        return collaboration(model, source.getCandidateName() + "_" + target.getCandidateName(),
                source, target, AssociationType.GENERALIZATION);
    }

    /** Registers a collaboration the way ingestion does — on its source, and on the model. */
    private static CollaboratorCdd collaboration(final DomainModel model, final String name,
                                                 final ClassCdd source, final ClassCdd target,
                                                 final AssociationType type) {
        final CollaboratorCdd collaboration = new CollaboratorCdd(name, source, target);
        collaboration.setType(type);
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
