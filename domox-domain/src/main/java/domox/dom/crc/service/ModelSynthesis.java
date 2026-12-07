package domox.dom.crc.service;

import domox.DomainModule;
import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ModelConsistency;
import domox.dom.crc.model.PatternAbstraction;
import domox.dom.crc.model.PatternVocabulary;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.extern.slf4j.Slf4j;
import org.apache.causeway.applib.annotation.Action;
import org.apache.causeway.applib.annotation.ActionLayout;
import org.apache.causeway.applib.annotation.DomainService;
import org.apache.causeway.applib.annotation.PriorityPrecedence;
import org.apache.causeway.applib.annotation.Programmatic;
import org.apache.causeway.applib.services.repository.RepositoryService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The <b>pattern-normalisation pass</b> (Phase 2d of the analysis pipeline): it turns the candidates
 * the extractor produced into the <em>analysis-pattern model</em> the diagrams are supposed to show —
 * the implementation of P1–P7 of {@code ANALYSIS_PATTERNS_REVIEW.md}, specified in
 * {@code PATTERN_NORMALISATION_PLAN.md}.
 *
 * <p><b>Why this is code and not curation.</b>  {@code scripts/wipe-derived-model.sql} deletes every
 * candidate row, and {@code CorpusIngestion#reanalyzeAll()} re-derives them from the persisted
 * sentences.  A hand-created {@code Party} class would be gone on the next re-run — carry-over
 * replays <em>decisions</em> (by identity key), not <em>rows</em>.  Only a pipeline phase survives,
 * which is why P2–P5 live here rather than in a checklist.</p>
 *
 * <p><b>It writes its own approvals.</b>  The pass is not a proposal: it is constructing the model of
 * record, so the abstraction classes and the edges it creates are approved by it (as {@code agent},
 * the automated reviewer of {@code Reviews}).  That is what removes the curation burden — there is no
 * queue of "should {@code FashionCustomer} inherit {@code PartyRole}?" decisions to work through.</p>
 *
 * <p><b>Idempotent, and that is the acceptance criterion.</b>  Every write is guarded: a candidate
 * already rejected is left alone ({@link Candidate#isRejected()}), an abstraction is created only if
 * absent ({@code findOrCreate}), an edge is approved only if it is not already approved, and a
 * sub-domain assignment is skipped when it is already the one being made.  A second run over a
 * normalised model therefore reports <b>zero</b> changes; a run that reports work twice is creating
 * duplicates.  The pass is safe to re-run against a live database <em>without</em> a wipe, which is
 * how it is applied to an already-derived model.</p>
 *
 * <p><b>No schema change.</b>  It reuses {@code ClassCdd}, {@code CollaboratorCdd} and
 * {@code SubDomain} exactly as they are — a pattern abstraction is an ordinary class candidate whose
 * role is stated by the vocabulary, not by a new column.</p>
 *
 * <p><b>Order is load-bearing.</b>  Flattening (step 3) runs before re-parenting (step 5), and an
 * abstraction root is deliberately not a vocabulary member, so the pass can never reject the edges it
 * has just created.  See {@code PATTERN_NORMALISATION_PLAN.md} §4.</p>
 */
@DomainService
@Named(DomainModule.NAMESPACE + ".ModelSynthesis")
@Priority(PriorityPrecedence.EARLY)
@Slf4j
public class ModelSynthesis {

    /** The sub-domain the pattern abstractions live in (P6) — Fowler's core kernel. */
    public static final String CORE_SUB_DOMAIN = "Core";

    private static final String SYNONYM_REASON =
            "P1: a synonym (==) is a lexicon relation, not a UML association — it is not drawn.";
    private static final String NON_CONCEPT_REASON =
            "P7: not a domain concept — a verb, a system artefact, or mutable state rendered as a class.";
    private static final String FLATTEN_REASON =
            "P2–P5: both ends are analysis-pattern members; each is re-parented onto its abstraction instead.";
    private static final String DECLARE_REASON =
            "P2–P5: analysis-pattern abstraction declared by the pattern-normalisation pass.";
    private static final String REPARENT_REASON =
            "P2–P5: re-parented onto its analysis-pattern abstraction (the normalised model takes precedence).";
    private static final String CORE_REASON =
            "P6: the pattern abstractions' home — the core kernel of the model.";

    private final ClassCandidates classCandidates;
    private final CollaboratorCandidates collaboratorCandidates;
    private final Reviews reviews;
    private final SubDomains subDomains;
    private final RepositoryService repositoryService;
    private final ClassArchetypeClassifier archetypeClassifier;

    @Inject
    public ModelSynthesis(
            final ClassCandidates classCandidates,
            final CollaboratorCandidates collaboratorCandidates,
            final Reviews reviews,
            final SubDomains subDomains,
            final RepositoryService repositoryService,
            final ClassArchetypeClassifier archetypeClassifier) {
        this.classCandidates = classCandidates;
        this.collaboratorCandidates = collaboratorCandidates;
        this.reviews = reviews;
        this.subDomains = subDomains;
        this.repositoryService = repositoryService;
        this.archetypeClassifier = archetypeClassifier;
    }

    // ==================================================================
    // the pass
    // ==================================================================

    /**
     * Normalises one model in place: rejects the synonym edges (P1) and the non-concepts (P7),
     * flattens the intra-pattern generalizations, declares the abstractions, re-parents every member
     * and assigns the abstractions to the {@code Core} sub-domain (P6).
     *
     * @param model the model to normalise; {@code null} — or one with no class list — is a no-op
     * @return what the pass changed, so a caller can tell a first run from a repeat
     */
    @Programmatic
    public SynthesisReport synthesize(final DomainModel model) {
        if (model == null || model.classList == null) {
            return SynthesisReport.NOTHING;
        }
        final int synonyms = rejectSynonymEdges(model);
        final int nonConcepts = rejectNonConcepts(model);
        final int flattened = flattenIntraPatternGeneralizations(model);
        final Map<PatternAbstraction, ClassCdd> roots = declareAbstractions(model);
        final int reparented = reparentMembers(model, roots);
        final int core = assignCore(model, roots);
        return new SynthesisReport(synonyms, nonConcepts, flattened, reparented, core, roots.size());
    }

    /**
     * Normalises <b>every</b> model — the entry point the MCP/RO surface invokes
     * ({@code domox.ModelSynthesis synthesizeAll}), because an action has no convenient way to name a
     * model and a corpus has exactly one.
     *
     * @return a one-line-per-model summary, so the caller can read what changed
     */
    @Action
    @ActionLayout(
            named = "Normalise to Analysis Patterns (P1–P7)",
            describedAs = "Rejects synonym edges and non-concepts, declares the Fowler pattern "
                    + "abstractions, re-parents their members and populates the Core sub-domain")
    public String synthesizeAll() {
        final StringBuilder summary = new StringBuilder();
        for (final DomainModel model : repositoryService.allInstances(DomainModel.class)) {
            final SynthesisReport report = synthesize(model);
            log.info("Pattern normalisation of model #{}: {}", model.getId(), report.summary());
            summary.append(report.summary()).append('\n');
            // The synthesis re-parents members onto the abstractions it declares, so reconcile the
            // DDD archetypes its new generalizations left disagreeing (Phase 2f, as in CorpusIngestion).
            final int corrections = ModelConsistency.reconcileDddArchetypes(model);
            if (corrections > 0) {
                log.info("Reconciled {} class archetype(s) with their inheritance (model #{})",
                        corrections, model.getId());
            }
            // The same re-parent changes what a member inherits in Coad's colours too: a member moved
            // onto a ROLE abstraction must *become* that role, or the new edge is a cross-colour
            // generalization.  Same Phase 2f, right after the archetype pass, as in CorpusIngestion.
            final int recoloured = ModelConsistency.reconcileClassTypes(model);
            if (recoloured > 0) {
                log.info("Reconciled {} class colour(s) with their inheritance (model #{})",
                        recoloured, model.getId());
            }
        }
        return summary.toString();
    }

    // ==================================================================
    // P1 — the synonym edges
    // ==================================================================

    /**
     * Rejects every {@code SYNONYM} collaboration.
     *
     * <p>A synonym is a statement about the <em>lexicon</em> — {@code Customer == Owner} says two
     * words were used for one thing — and drawing it as a UML edge asserts an equivalence the model
     * does not mean.  The review's P1 calls this the highest clarity gain with no design risk: it
     * removes a quarter of the drawn edges without changing a single class.</p>
     */
    private int rejectSynonymEdges(final DomainModel model) {
        int rejected = 0;
        for (final CollaboratorCdd collaboration : collaborationsOf(model)) {
            if (collaboration.getType() != AssociationType.SYNONYM || collaboration.isRejected()) {
                continue;
            }
            reviews.rejectAsAgent(collaboration, ReviewRationale.NOT_RELEVANT, SYNONYM_REASON);
            rejected++;
        }
        return rejected;
    }

    // ==================================================================
    // P7 — the non-concepts
    // ==================================================================

    /**
     * Rejects every class whose name is a verb, a system artefact or mutable state — see
     * {@link PatternVocabulary#isNonConcept(String)}.
     */
    private int rejectNonConcepts(final DomainModel model) {
        int rejected = 0;
        for (final ClassCdd clazz : classesOf(model)) {
            if (!PatternVocabulary.isNonConcept(clazz.getCandidateName()) || clazz.isRejected()) {
                continue;
            }
            reviews.rejectAsAgent(clazz, ReviewRationale.NOT_RELEVANT, NON_CONCEPT_REASON);
            rejected++;
        }
        return rejected;
    }

    // ==================================================================
    // P2–P5 — flatten, declare, re-parent
    // ==================================================================

    /**
     * Rejects every generalization that the normalised model supersedes: one whose <b>both</b> ends
     * are pattern members and which is <em>not</em> the member's own edge onto its abstraction.
     *
     * <p>That carve-out is what makes the step idempotent, and it is not an optimisation.  The
     * abstraction roots are themselves vocabulary members — {@code Rule}'s head noun <em>is</em>
     * {@code rule} — so a plain "both ends are members" test would reject {@code PostingRule --|>
     * Rule}, the very edge {@link #reparentMembers} creates, on every subsequent run: reject then
     * re-approve, forever, and the pass could never report zero.  Asking instead "is this the edge
     * onto the source's own abstraction?" keeps {@code PostingRule --|> Rule} and
     * {@code Person --|> Party} while still removing {@code FashionCustomer --|> Customer} and
     * {@code Age --|> Health}.</p>
     */
    private int flattenIntraPatternGeneralizations(final DomainModel model) {
        int rejected = 0;
        for (final CollaboratorCdd collaboration : collaborationsOf(model)) {
            if (collaboration.getType() != AssociationType.GENERALIZATION || collaboration.isRejected()) {
                continue;
            }
            if (!isSupersededGeneralization(
                    nameOf(collaboration.getSource()), nameOf(collaboration.getTarget()))) {
                continue;
            }
            reviews.rejectAsAgent(collaboration, ReviewRationale.NOT_RELEVANT, FLATTEN_REASON);
            rejected++;
        }
        return rejected;
    }

    /** Whether a generalization is superseded by the normalisation — see {@link #flattenIntraPatternGeneralizations}. */
    private static boolean isSupersededGeneralization(final String source, final String target) {
        if (!PatternVocabulary.areBothPatternMembers(source, target)) {
            return false;
        }
        final PatternAbstraction abstraction = PatternVocabulary.abstractionOf(source);
        return abstraction == null || !abstraction.root.equals(target);
    }

    /**
     * Creates (or re-uses) every abstraction class and the pattern's declared support classes, and
     * approves them.
     *
     * <p>{@code findOrCreate} is what makes the declaration safe: {@code Quantity} already exists in
     * the corpus's own model, so the pass adopts it as the {@code Quantity} abstraction rather than
     * creating a second box beside it.</p>
     *
     * @return the abstraction roots by pattern, for the re-parent step
     */
    private Map<PatternAbstraction, ClassCdd> declareAbstractions(final DomainModel model) {
        final Map<PatternAbstraction, ClassCdd> roots = new EnumMap<>(PatternAbstraction.class);
        for (final PatternAbstraction abstraction : PatternAbstraction.values()) {
            roots.put(abstraction, declare(abstraction.root, abstraction.archetype, model));
        }
        for (final PatternVocabulary.DeclaredClass declared : PatternVocabulary.declaredClasses()) {
            declare(declared.name(), declared.archetype(), model);
        }
        return roots;
    }

    /** Creates-or-adopts one abstraction class, classifies it and approves it. */
    private ClassCdd declare(final String name, final ClassType archetype, final DomainModel model) {
        final ClassCdd clazz = classCandidates.findOrCreate(name, model);
        if (clazz == null) {
            log.warn("Analysis-pattern class '{}' is a blocked use-case noun and was not declared.", name);
            return null;
        }
        clazz.setClassType(archetype);
        // The DDD identity distinction is derived from the Coad archetype, so it must be
        // suggested *after* setClassType — exactly as CorpusIngestion does (Phase 2b).
        clazz.setDddArchetype(archetypeClassifier.suggestDddArchetype(clazz));
        if (!clazz.isApproved()) {
            reviews.approveAsAgent(clazz, DECLARE_REASON);
        }
        return clazz;
    }

    /**
     * Gives every pattern member one approved generalization onto its abstraction.
     *
     * <p>A member keeps everything else it has — its attributes, its responsibilities, its
     * associations, and its own sub-domain.  Only its <em>inheritance</em> is normalised: it is the
     * flatten step that removed the member-to-member edges, and this step is what replaces them.</p>
     */
    private int reparentMembers(final DomainModel model, final Map<PatternAbstraction, ClassCdd> roots) {
        int reparented = 0;
        for (final ClassCdd clazz : classesOf(model)) {
            final PatternAbstraction abstraction = PatternVocabulary.abstractionOf(clazz.getCandidateName());
            if (abstraction == null) {
                continue;
            }
            final ClassCdd root = roots.get(abstraction);
            if (root == null || root == clazz) {
                continue;   // an abstraction root is its own member — never re-parent it onto itself
            }
            reparented += ensureGeneralization(clazz, root, model);
        }
        return reparented;
    }

    /** Creates-or-reuses the {@code child --|> parent} generalization and approves it; 1 when newly approved. */
    private int ensureGeneralization(final ClassCdd child, final ClassCdd parent, final DomainModel model) {
        final CollaboratorCdd edge = collaboratorCandidates.findOrCreate(
                child.getCandidateName() + "_" + parent.getCandidateName(),
                child, parent, model, AssociationType.GENERALIZATION);
        if (edge == null || edge.isApproved()) {
            return 0;
        }
        reviews.approveAsAgent(edge, REPARENT_REASON);
        return 1;
    }

    // ==================================================================
    // P6 — the Core sub-domain
    // ==================================================================

    /**
     * Creates the {@code Core} sub-domain (P6) and assigns every pattern abstraction and declared
     * support class to it.
     *
     * <p><b>Only the abstractions move.</b>  A member keeps its own sub-domain —
     * {@code FashionCustomer} still belongs to Retail — because the point of the core kernel is that
     * <em>the shared concepts</em> have one home, not that everything touching them does.  That is
     * also what stops the sub-domain overview from reading as "ten areas wired through an
     * unpartitioned middle" ({@code ANALYSIS_PATTERNS_REVIEW.md} §5).</p>
     *
     * <p>The comparison is by <b>name</b>, not by entity equality: a detached or half-loaded instance
     * has no reliable {@code equals}, and the pass must not re-assign (and so re-count) a class that
     * is already in {@code Core}.</p>
     */
    private int assignCore(final DomainModel model, final Map<PatternAbstraction, ClassCdd> roots) {
        final SubDomain core = subDomains.findOrCreate(CORE_SUB_DOMAIN, SubDomainClassification.CORE, CORE_REASON);
        final List<ClassCdd> abstractions = new ArrayList<>(roots.values());
        for (final PatternVocabulary.DeclaredClass declared : PatternVocabulary.declaredClasses()) {
            abstractions.add(classCandidates.findByCandidateName(declared.name(), model));
        }
        int assigned = 0;
        for (final ClassCdd clazz : abstractions) {
            if (clazz == null || isAssignedTo(clazz, core)) {
                continue;
            }
            subDomains.assign(clazz, core);
            assigned++;
        }
        return assigned;
    }

    /** Whether {@code clazz} already sits in the sub-domain named like {@code subDomain}. */
    private static boolean isAssignedTo(final ClassCdd clazz, final SubDomain subDomain) {
        final SubDomain current = clazz.getSubDomain();
        return current != null
                && current.getName() != null
                && current.getName().equalsIgnoreCase(subDomain.getName());
    }

    // ==================================================================
    // helpers
    // ==================================================================

    /** The model's classes, nulls dropped — a half-built list must not throw. */
    private static List<ClassCdd> classesOf(final DomainModel model) {
        return model.classList.stream().filter(clazz -> clazz != null).toList();
    }

    /** The model's collaborations, nulls dropped; an absent list counts as none. */
    private static List<CollaboratorCdd> collaborationsOf(final DomainModel model) {
        if (model.collaboratorList == null) {
            return List.of();
        }
        return model.collaboratorList.stream().filter(collaboration -> collaboration != null).toList();
    }

    /** A class's candidate name, or {@code null} for an absent end. */
    private static String nameOf(final ClassCdd clazz) {
        return clazz != null ? clazz.getCandidateName() : null;
    }

    // ==================================================================
    // the report
    // ==================================================================

    /**
     * What one normalisation changed, in the pass's own step order.
     *
     * <p>The five change counts are <b>zero on a second run</b> over the same model — see
     * {@link #changed()}, which is the idempotence the pass is accepted on.  The sixth,
     * {@link #abstractionsPresent()}, is not a change count: it is how many abstraction classes the
     * model has, which is the same number on every run and is reported so a log line can be read
     * without querying the database.</p>
     */
    public record SynthesisReport(
            int synonymsRejected,
            int nonConceptsRejected,
            int generalizationsFlattened,
            int membersReparented,
            int coreAssignments,
            int abstractionsPresent) {

        /** A run that changed nothing — a null model, or one already normalised. */
        public static final SynthesisReport NOTHING = new SynthesisReport(0, 0, 0, 0, 0, 0);

        /**
         * Whether this run changed anything.  A second {@code synthesize} over the same model must
         * answer {@code false}; if it answers {@code true} the pass is re-writing decisions it has
         * already written, which is the one failure mode a re-derivable model cannot tolerate.
         */
        public boolean changed() {
            return synonymsRejected > 0
                    || nonConceptsRejected > 0
                    || generalizationsFlattened > 0
                    || membersReparented > 0
                    || coreAssignments > 0;
        }

        /** One line, naming every step, so a log or an action result is self-explaining. */
        public String summary() {
            return "pattern normalisation: " + synonymsRejected + " synonym edge(s) rejected, "
                    + nonConceptsRejected + " non-concept(s) rejected, "
                    + generalizationsFlattened + " generalization(s) flattened, "
                    + membersReparented + " member(s) re-parented, "
                    + coreAssignments + " Core assignment(s), "
                    + abstractionsPresent + " abstraction(s) present";
        }
    }
}
