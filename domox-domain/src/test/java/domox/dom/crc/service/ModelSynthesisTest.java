package domox.dom.crc.service;

import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DddArchetype;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ModelConsistency;
import domox.dom.crc.model.PatternAbstraction;
import domox.dom.crc.model.Review;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.ReviewStatus;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import domox.dom.rules.NlpProperties;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Guardrail for {@link ModelSynthesis} — the pattern-normalisation pass (P1–P7).
 *
 * <p><b>Why the collaborators are faked rather than mocked flat.</b>  The pass is judged on
 * <em>idempotence</em>, and idempotence is a property of what a second run sees: an abstraction that
 * is already approved, an edge that already exists, a class already in {@code Core}.  A plain mock
 * returning a fresh instance on every call would make every run look like a first run and the central
 * test would pass vacuously.  So the mocks are wired to small in-memory stores keyed exactly as the
 * real repositories are (name for a class, name for an edge) — the same shape
 * {@code ClassCandidates#findOrCreate} has.</p>
 *
 * <p>The second thing pinned here is the <b>flatten carve-out</b>
 * ({@link #synthesize_keepsTheEdgeOntoTheMembersOwnAbstraction()}): a naive "both ends are pattern
 * members" rule would reject {@code PostingRule --|> Rule}, which the pass itself creates, on every
 * subsequent run.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ModelSynthesisTest {

    @Mock ClassCandidates classCandidates;
    @Mock CollaboratorCandidates collaboratorCandidates;
    @Mock Reviews reviews;
    @Mock SubDomains subDomains;
    @Mock RepositoryService repositoryService;

    /** A real classifier — its {@code suggestDddArchetype} reads only the Coad archetype and shape. */
    private final ClassArchetypeClassifier archetypeClassifier =
            new ClassArchetypeClassifier(new NlpProperties());

    private ModelSynthesis classUnderTest;

    /** What the faked {@code ClassCandidates} has — keyed by candidate name, as the repository is. */
    private final Map<String, ClassCdd> classes = new LinkedHashMap<>();

    /** What the faked {@code CollaboratorCandidates} has — keyed by candidate name. */
    private final Map<String, CollaboratorCdd> edges = new LinkedHashMap<>();

    /** What the faked {@code SubDomains} has — keyed by name. */
    private final Map<String, SubDomain> subDomainsByName = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        classes.clear();
        edges.clear();
        subDomainsByName.clear();
        classUnderTest = new ModelSynthesis(
                classCandidates, collaboratorCandidates, reviews, subDomains, repositoryService,
                archetypeClassifier);

        when(classCandidates.findOrCreate(anyString(), any())).thenAnswer(invocation -> {
            final DomainModel model = invocation.getArgument(1);
            return classes.computeIfAbsent(invocation.getArgument(0), name -> {
                final ClassCdd clazz = new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
                model.classList.add(clazz);
                return clazz;
            });
        });
        when(classCandidates.findByCandidateName(anyString(), any()))
                .thenAnswer(invocation -> classes.get(invocation.getArgument(0)));

        when(collaboratorCandidates.findOrCreate(anyString(), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    final DomainModel model = invocation.getArgument(3);
                    return edges.computeIfAbsent(invocation.getArgument(0), name -> {
                        final CollaboratorCdd edge =
                                new CollaboratorCdd(name, invocation.getArgument(1), invocation.getArgument(2));
                        edge.setType(invocation.getArgument(4));
                        model.collaboratorList.add(edge);
                        return edge;
                    });
                });

        when(reviews.approveAsAgent(any(), anyString()))
                .thenAnswer(invocation -> review(invocation.getArgument(0), ReviewStatus.APPROVED, null));
        when(reviews.rejectAsAgent(any(), any(), anyString()))
                .thenAnswer(invocation -> review(invocation.getArgument(0), ReviewStatus.REJECTED,
                        invocation.getArgument(1)));

        when(subDomains.findOrCreate(anyString(), any(), anyString())).thenAnswer(invocation -> {
            final String name = invocation.getArgument(0);
            return subDomainsByName.computeIfAbsent(name, created -> {
                final SubDomain subDomain = new SubDomain();
                subDomain.setName(created);
                subDomain.setClassification(invocation.getArgument(1));
                return subDomain;
            });
        });
        when(subDomains.assign(any(), any())).thenAnswer(invocation -> {
            final ClassCdd clazz = invocation.getArgument(0);
            clazz.setSubDomain(invocation.getArgument(1));
            return clazz;
        });
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /** A model containing the named classes, registered as the corpus ingestion would leave them. */
    private DomainModel modelWith(final String... classNames) {
        final DomainModel model = new DomainModel();
        for (final String name : classNames) {
            final ClassCdd clazz = new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            classes.put(name, clazz);
            model.classList.add(clazz);
        }
        return model;
    }

    /** Registers a collaboration the way ingestion does — on the model, keyed by name. */
    private CollaboratorCdd collaboration(final DomainModel model, final String name,
                                          final ClassCdd source, final ClassCdd target,
                                          final AssociationType type) {
        final CollaboratorCdd edge = new CollaboratorCdd(name, source, target);
        edge.setType(type);
        model.collaboratorList.add(edge);
        edges.put(name, edge);
        return edge;
    }

    /** The class with this candidate name, or {@code null}. */
    private ClassCdd clazz(final String name) {
        return classes.get(name);
    }

    /** Attaches a decided review to a candidate — what the faked {@code Reviews} does. */
    private static Review review(final Candidate candidate, final ReviewStatus status,
                                 final ReviewRationale rationale) {
        final Review review = new Review();
        review.setCandidate(candidate);
        review.setStatus(status);
        review.setRationale(rationale);
        review.setUser("agent");
        review.setCreatedAt(Timestamp.from(Instant.now()));
        candidate.getReviews().add(review);
        return review;
    }

    // ------------------------------------------------------------------
    // P1 — the synonym edges
    // ------------------------------------------------------------------

    @Test
    void synthesize_rejectsTheSynonymEdgesAndLeavesRealAssociationsAlone() {
        // given — a synonym between two classes and an ordinary association between two others
        final DomainModel model = modelWith("Customer", "Owner", "Pet");
        final CollaboratorCdd synonym = collaboration(
                model, "Customer_Owner", clazz("Customer"), clazz("Owner"), AssociationType.SYNONYM);
        final CollaboratorCdd association = collaboration(
                model, "Customer_Pet", clazz("Customer"), clazz("Pet"), AssociationType.ASSOCIATION);

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        assertThat(report.synonymsRejected()).isEqualTo(1);
        assertThat(synonym.isRejected()).isTrue();
        assertThat(synonym.isApproved()).isFalse();
        assertThat(association.isRejected()).isFalse();
    }

    @Test
    void synthesize_doesNotRejectASynonymTwice() {
        // given — the pass writes a decision of its own, so a second run must not write a second one
        final DomainModel model = modelWith("Customer", "Owner");
        final CollaboratorCdd synonym = collaboration(
                model, "Customer_Owner", clazz("Customer"), clazz("Owner"), AssociationType.SYNONYM);
        review(synonym, ReviewStatus.REJECTED, ReviewRationale.NOT_RELEVANT);

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then — one review row, not two
        assertThat(report.synonymsRejected()).isZero();
        assertThat(synonym.getReviews()).hasSize(1);
    }

    // ------------------------------------------------------------------
    // P7 — the non-concepts
    // ------------------------------------------------------------------

    @Test
    void synthesize_rejectsTheNonConceptsOnly() {
        // given
        final DomainModel model = modelWith("Enroll", "Customer", "SystemAction");

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        assertThat(report.nonConceptsRejected()).isEqualTo(2);
        assertThat(clazz("Enroll").isRejected()).isTrue();
        assertThat(clazz("SystemAction").isRejected()).isTrue();
        assertThat(clazz("Customer").isRejected()).isFalse();
    }

    // ------------------------------------------------------------------
    // P2–P5 — flatten, declare, re-parent
    // ------------------------------------------------------------------

    @Test
    void synthesize_flattensAMemberToMemberGeneralization() {
        // given — the review's own example: a role compounded with its context, inheriting the role
        final DomainModel model = modelWith("FashionCustomer", "Customer");
        final CollaboratorCdd inheritance = collaboration(
                model, "FashionCustomer_Customer", clazz("FashionCustomer"), clazz("Customer"),
                AssociationType.GENERALIZATION);

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        assertThat(report.generalizationsFlattened()).isEqualTo(1);
        assertThat(inheritance.isRejected()).isTrue();
    }

    @Test
    void synthesize_keepsTheEdgeOntoTheMembersOwnAbstraction() {
        // given — the edge the pass itself creates: both ends are members of RULE, and a plain
        //         "both ends are members" test would reject it on every run, forever
        final DomainModel model = modelWith("PostingRule", "BusinessRule");
        final CollaboratorCdd inheritance = collaboration(
                model, "PostingRule_BusinessRule", clazz("PostingRule"), clazz("BusinessRule"),
                AssociationType.GENERALIZATION);
        review(inheritance, ReviewStatus.APPROVED, null);

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        assertThat(report.generalizationsFlattened()).isZero();
        assertThat(inheritance.isRejected()).isFalse();
        assertThat(inheritance.isApproved()).isTrue();
    }

    @Test
    void synthesize_reparentsAMemberOntoItsAbstraction() {
        // given
        final DomainModel model = modelWith("FashionCustomer");

        // when
        classUnderTest.synthesize(model);

        // then — the review's "collapses ~25 classes into one hierarchy"
        final CollaboratorCdd inheritance = edges.get("FashionCustomer_PartyRole");
        assertThat(inheritance).isNotNull();
        assertThat(inheritance.getType()).isEqualTo(AssociationType.GENERALIZATION);
        assertThat(inheritance.getSource().getCandidateName()).isEqualTo("FashionCustomer");
        assertThat(inheritance.getTarget().getCandidateName()).isEqualTo("PartyRole");
        assertThat(inheritance.isApproved()).isTrue();
    }

    @Test
    void synthesize_declaresEveryAbstractionAndTheSupportClasses() {
        // given
        final DomainModel model = modelWith("Customer");

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        assertThat(classes.keySet()).contains(
                "Party", "PartyRole", "Money", "Quantity", "Observation", "TimePeriod", "BusinessRule",
                "Person", "Organization", "PostingRule");
        assertThat(report.abstractionsPresent()).isEqualTo(PatternAbstraction.values().length);
        assertThat(clazz("PartyRole").classType).isEqualTo(ClassType.ROLE);
        assertThat(clazz("PartyRole").isApproved()).isTrue();
        // the DDD distinction is set alongside the Coad archetype, from the declared archetype
        assertThat(clazz("Money").dddArchetype).isEqualTo(DddArchetype.VALUE_OBJECT);
        assertThat(clazz("Party").dddArchetype).isEqualTo(DddArchetype.ENTITY);
        assertThat(clazz("Observation").dddArchetype).isEqualTo(DddArchetype.ENTITY);
        // the review's Finding 1: the model had no Organization at all
        assertThat(clazz("Organization").isApproved()).isTrue();
    }

    @Test
    void synthesize_doesNotReparentAnAbstractionRootOntoItself() {
        // given — "Quantity" is a member of QUANTITY and is that pattern's own root
        final DomainModel model = modelWith("Quantity");

        // when
        classUnderTest.synthesize(model);

        // then
        assertThat(model.collaboratorList)
                .extracting(CollaboratorCdd::getCandidateName)
                .doesNotContain("Quantity_Quantity");
    }

    // ------------------------------------------------------------------
    // P6 — the Core sub-domain
    // ------------------------------------------------------------------

    @Test
    void synthesize_assignsTheAbstractionsToTheCoreSubDomain() {
        // given
        final DomainModel model = modelWith("Customer");

        // when
        final ModelSynthesis.SynthesisReport report = classUnderTest.synthesize(model);

        // then
        final SubDomain core = subDomainsByName.get(ModelSynthesis.CORE_SUB_DOMAIN);
        assertThat(core).isNotNull();
        assertThat(core.getClassification()).isEqualTo(SubDomainClassification.CORE);
        assertThat(report.coreAssignments()).isEqualTo(10);
        assertThat(clazz("Party").getSubDomain().getName()).isEqualTo(ModelSynthesis.CORE_SUB_DOMAIN);
    }

    @Test
    void synthesize_leavesAMemberInItsOwnSubDomain() {
        // given — a role belongs to the area it serves, not to the core kernel
        final DomainModel model = modelWith("FashionCustomer");
        final SubDomain retail = new SubDomain();
        retail.setName("Retail");
        clazz("FashionCustomer").setSubDomain(retail);

        // when
        classUnderTest.synthesize(model);

        // then
        assertThat(clazz("FashionCustomer").getSubDomain().getName()).isEqualTo("Retail");
    }

    // ------------------------------------------------------------------
    // the acceptance criterion — idempotence
    // ------------------------------------------------------------------

    @Test
    void synthesize_isIdempotent() {
        // given — a model carrying three of the four things the pass acts on
        final DomainModel model = modelWith("FashionCustomer", "Customer", "Fee", "Enroll");
        collaboration(model, "FashionCustomer_Customer", clazz("FashionCustomer"), clazz("Customer"),
                AssociationType.GENERALIZATION);
        collaboration(model, "Customer_Fee", clazz("Customer"), clazz("Fee"), AssociationType.SYNONYM);

        // when
        final ModelSynthesis.SynthesisReport first = classUnderTest.synthesize(model);
        final ModelSynthesis.SynthesisReport second = classUnderTest.synthesize(model);

        // then
        assertThat(first.changed()).isTrue();
        assertThat(second.changed())
                .as("a second run over a normalised model must change nothing")
                .isFalse();
        assertThat(second.abstractionsPresent()).isEqualTo(PatternAbstraction.values().length);
    }

    @Test
    void synthesize_isANoOpForAnAbsentModel() {
        assertThat(classUnderTest.synthesize(null)).isEqualTo(ModelSynthesis.SynthesisReport.NOTHING);

        final DomainModel bare = new DomainModel();
        bare.classList = null;
        assertThat(classUnderTest.synthesize(bare)).isEqualTo(ModelSynthesis.SynthesisReport.NOTHING);
    }

    @Test
    void synthesizeAll_normalisesEveryModel() {
        // given
        final DomainModel model = modelWith("Enroll");
        when(repositoryService.allInstances(DomainModel.class)).thenReturn(List.of(model));

        // when
        final String summary = classUnderTest.synthesizeAll();

        // then
        assertThat(summary).contains("non-concept(s) rejected");
        assertThat(clazz("Enroll").isRejected()).isTrue();
    }

    @Test
    void synthesizeAll_reconcilesAMembersColourWithTheRoleItWasReparentedOnto() {
        // given — a role member the pass re-parents onto the ROLE abstraction, classified from its own
        //         shape alone as a party/place/thing (the model's default), which is the real defect:
        //         the abstract ROLE "PartyRole" would gain a party/place/thing-coloured subclass
        final DomainModel model = modelWith("FashionCustomer");
        when(repositoryService.allInstances(DomainModel.class)).thenReturn(List.of(model));

        // when
        classUnderTest.synthesizeAll();

        // then — the re-parent gave it a super-class, and its colour now follows that super-class
        assertThat(clazz("FashionCustomer").classType).isEqualTo(ClassType.ROLE);
        assertThat(ModelConsistency.crossColorGeneralizations(model)).isEmpty();
    }
}
