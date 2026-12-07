package domox.dom.crc.service;

import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DddArchetype;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.Review;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.ReviewStatus;
import domox.dom.crc.model.SubDomain;
import domox.dom.rules.NlpProperties;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Guardrail for {@link SkillNormalisation} — the skill-normalisation pass (Phase 2e, P11).
 *
 * <p><b>The catalogue is real, not mocked.</b>  The pass reads {@link PatternCatalogue}, and mocking
 * it would let the test pass with a catalogue the application does not ship.  The shipped resource is
 * loaded, so this pins the rule the pass runs <em>and</em> the catalogue it runs it from, together.</p>
 *
 * <p><b>The collaborators are faked rather than mocked flat</b>, for the same reason
 * {@code ModelSynthesisTest} fakes them: the pass is judged on <em>idempotence</em>, and idempotence is
 * a property of what a second run sees.  The mocks are wired to small in-memory stores keyed exactly
 * as the real repositories are (name for a class, name for an edge), so a second run sees the first
 * run's writes.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SkillNormalisationTest {

    @Mock ClassCandidates classCandidates;
    @Mock CollaboratorCandidates collaboratorCandidates;
    @Mock Reviews reviews;
    @Mock SubDomains subDomains;

    /** The shipped catalogue — the pass reads the real patterns, so the two cannot drift in the test. */
    private final PatternCatalogue catalogue = new PatternCatalogue();

    /** A real classifier — its {@code suggestDddArchetype} reads only the Coad archetype and shape. */
    private final ClassArchetypeClassifier archetypeClassifier =
            new ClassArchetypeClassifier(new NlpProperties());

    private SkillNormalisation classUnderTest;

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
        classUnderTest = new SkillNormalisation(
                catalogue, classCandidates, collaboratorCandidates, reviews, subDomains, archetypeClassifier);

        when(classCandidates.findOrCreate(anyString(), any())).thenAnswer(invocation -> {
            final DomainModel model = invocation.getArgument(1);
            return classes.computeIfAbsent(invocation.getArgument(0), name -> {
                final ClassCdd clazz = new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
                model.classList.add(clazz);
                return clazz;
            });
        });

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

    /** Registers a generalization the way ingestion does — on the model, keyed by name. */
    private CollaboratorCdd collaboration(final DomainModel model, final String name,
                                          final ClassCdd source, final ClassCdd target) {
        final CollaboratorCdd edge = new CollaboratorCdd(name, source, target);
        edge.setType(AssociationType.GENERALIZATION);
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
    // P11 — declare the root and re-parent the members
    // ------------------------------------------------------------------

    @Test
    void normalise_declaresServiceTypeAsADescriptionAndApprovesIt() {
        // given
        final DomainModel model = modelWith("AnxiousService");

        // when
        final SkillNormalisation.SkillReport report = classUnderTest.normalise(model);

        // then
        final ClassCdd root = clazz("ServiceType");
        assertThat(root).isNotNull();
        assertThat(root.classType).isEqualTo(ClassType.DESCRIPTION);
        // the DDD distinction is set alongside the Coad archetype: a DESCRIPTION root is a Value Object
        assertThat(root.dddArchetype).isEqualTo(DddArchetype.VALUE_OBJECT);
        assertThat(root.isApproved()).isTrue();
        // P12 declares ProductType alongside P11's ServiceType — both are mechanical roots
        assertThat(report.rootsDeclared()).isEqualTo(2);
    }

    @Test
    void normalise_reparentsAServiceKindOntoServiceType() {
        // given
        final DomainModel model = modelWith("AnxiousService", "BoardingService");

        // when
        classUnderTest.normalise(model);

        // then
        final CollaboratorCdd edge = edges.get("AnxiousService_ServiceType");
        assertThat(edge).isNotNull();
        assertThat(edge.getType()).isEqualTo(AssociationType.GENERALIZATION);
        assertThat(edge.getSource().getCandidateName()).isEqualTo("AnxiousService");
        assertThat(edge.getTarget().getCandidateName()).isEqualTo("ServiceType");
        assertThat(edge.isApproved()).isTrue();
        assertThat(edges).containsKey("BoardingService_ServiceType");
    }

    @Test
    void normalise_leavesTheBaseConceptUnReparented() {
        // given — "Service" is the concept the kinds are descriptions of, not a kind itself
        final DomainModel model = modelWith("AnxiousService", "Service");

        // when
        classUnderTest.normalise(model);

        // then
        assertThat(edges).doesNotContainKey("Service_ServiceType");
        assertThat(clazz("Service").getSubDomain()).isNull();
    }

    @Test
    void normalise_doesNotApplyTheJudgementPattern() {
        // given — P10 (PetState) is mechanical=false, so the pass must leave it to the agent
        final DomainModel model = modelWith("AggressivePet", "Pet");

        // when
        classUnderTest.normalise(model);

        // then
        assertThat(classes).doesNotContainKey("PetState");
        assertThat(edges).doesNotContainKey("AggressivePet_PetState");
        // P13 (ProductState) is a judgement too — the pass must not declare its root either
        assertThat(classes).doesNotContainKey("ProductState");
    }

    // ------------------------------------------------------------------
    // P12 — declare the root and re-parent the members
    // ------------------------------------------------------------------

    @Test
    void normalise_reparentsAProductKindOntoProductType() {
        // given — P12: a *Product compound is a *kind* of product, a Description
        final DomainModel model = modelWith("WellnessProduct", "Product");

        // when
        classUnderTest.normalise(model);

        // then
        final CollaboratorCdd edge = edges.get("WellnessProduct_ProductType");
        assertThat(edge).isNotNull();
        assertThat(edge.getType()).isEqualTo(AssociationType.GENERALIZATION);
        assertThat(edge.getSource().getCandidateName()).isEqualTo("WellnessProduct");
        assertThat(edge.getTarget().getCandidateName()).isEqualTo("ProductType");
        assertThat(edge.isApproved()).isTrue();
        assertThat(clazz("ProductType").classType).isEqualTo(ClassType.DESCRIPTION);
        // the base concept "Product" is left un-re-parented, exactly as "Service" is
        assertThat(edges).doesNotContainKey("Product_ProductType");
    }

    // ------------------------------------------------------------------
    // P11 — flatten the family's own edges
    // ------------------------------------------------------------------

    @Test
    void normalise_flattensAKindToKindGeneralization() {
        // given — the live shape: AnxiousService --|> Service
        final DomainModel model = modelWith("AnxiousService", "Service");
        final CollaboratorCdd inheritance = collaboration(
                model, "AnxiousService_Service", clazz("AnxiousService"), clazz("Service"));

        // when
        final SkillNormalisation.SkillReport report = classUnderTest.normalise(model);

        // then
        assertThat(report.generalizationsFlattened()).isEqualTo(1);
        assertThat(inheritance.isRejected()).isTrue();
    }

    @Test
    void normalise_keepsTheEdgeOntoTheRoot() {
        // given — the edge the pass itself creates: a plain "both ends match" test would reject it
        final DomainModel model = modelWith("AnxiousService", "ServiceType");
        final CollaboratorCdd inheritance = collaboration(
                model, "AnxiousService_ServiceType", clazz("AnxiousService"), clazz("ServiceType"));
        review(inheritance, ReviewStatus.APPROVED, null);

        // when
        final SkillNormalisation.SkillReport report = classUnderTest.normalise(model);

        // then
        assertThat(report.generalizationsFlattened()).isZero();
        assertThat(inheritance.isRejected()).isFalse();
        assertThat(inheritance.isApproved()).isTrue();
    }

    // ------------------------------------------------------------------
    // P6 — the root's home
    // ------------------------------------------------------------------

    @Test
    void normalise_homesTheRootInTheCoreSubDomain() {
        // given
        final DomainModel model = modelWith("AnxiousService");

        // when
        final SkillNormalisation.SkillReport report = classUnderTest.normalise(model);

        // then
        assertThat(report.coreAssignments()).isEqualTo(2);
        assertThat(subDomainsByName).containsKey(ModelSynthesis.CORE_SUB_DOMAIN);
        assertThat(clazz("ServiceType").getSubDomain().getName())
                .isEqualTo(ModelSynthesis.CORE_SUB_DOMAIN);
    }

    // ------------------------------------------------------------------
    // idempotence — the acceptance criterion
    // ------------------------------------------------------------------

    @Test
    void normalise_isIdempotent() {
        // given
        final DomainModel model = modelWith("AnxiousService", "Service");
        collaboration(model, "AnxiousService_Service", clazz("AnxiousService"), clazz("Service"));

        // when — the pass writes decisions of its own, so a second run must change nothing
        final SkillNormalisation.SkillReport first = classUnderTest.normalise(model);
        final SkillNormalisation.SkillReport second = classUnderTest.normalise(model);

        // then
        assertThat(first.changed()).isTrue();
        assertThat(second.changed()).isFalse();
        assertThat(second.rootsDeclared()).isZero();
        assertThat(second.generalizationsFlattened()).isZero();
        assertThat(second.membersReparented()).isZero();
        assertThat(second.coreAssignments()).isZero();
    }

    @Test
    void normalise_nullModel_isANoOp() {
        // given — a model with no class list is the other "nothing to do" shape
        final DomainModel noClasses = new DomainModel();
        noClasses.classList = null;

        // when / then
        assertThat(classUnderTest.normalise(null).changed()).isFalse();
        assertThat(classUnderTest.normalise(noClasses).changed()).isFalse();
    }
}
