package domox.dom.crc.service;

import domox.DomainModule;
import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.PatternVocabulary;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.extern.slf4j.Slf4j;
import org.apache.causeway.applib.annotation.DomainService;
import org.apache.causeway.applib.annotation.PriorityPrecedence;
import org.apache.causeway.applib.annotation.Programmatic;

import java.util.List;

/**
 * The <b>skill-normalisation pass</b> — Phase 2e of the analysis pipeline, and the second half of the
 * pattern-normalisation story.  Where {@link ModelSynthesis} (Phase 2d) applies the Fowler
 * abstractions P1–P7 from {@link PatternVocabulary}, this pass applies the patterns that have no
 * closed vocabulary in code and are instead described in the {@link PatternCatalogue} — the
 * <em>mechanical</em> ones.  Today that is P11 ({@code ServiceType}) and P12 ({@code ProductType}).
 *
 * <p><b>Mechanical here, judgement over MCP.</b>  A pattern is mechanical when its members are
 * recognised by a head noun ({@code *Service}), and a judgement when the discriminator is open-ended
 * (the adjectives behind {@code *Pet}).  This pass runs only the mechanical ones — {@code ServiceType}
 * — because a rule can decide them.  The judgement ones (P10, {@code PetState}) are the agent's, over
 * {@code ModelAuthoringMcpTools}, guided by the same catalogue.</p>
 *
 * <p><b>Why this is code and not curation.</b>  {@code scripts/wipe-derived-model.sql} deletes every
 * candidate row and {@code CorpusIngestion#reanalyzeAll()} re-derives them from the persisted
 * sentences; carry-over replays <em>decisions</em>, not <em>rows</em>.  Only a pipeline phase
 * survives a re-run, which is why P11 lives here.</p>
 *
 * <p><b>It writes its own approvals.</b>  Like {@link ModelSynthesis}, the pass is constructing the
 * model of record, so the root it declares and the edges it creates are approved by it (as
 * {@code agent}).</p>
 *
 * <p><b>Idempotent, and that is the acceptance criterion.</b>  Every write is guarded: a class already
 * approved is not re-approved, an edge already approved is left alone, an already-rejected
 * generalization is not re-rejected, and a class already in {@code Core} is not re-assigned.  A second
 * run over a normalised model therefore reports <b>zero</b> changes — the property a re-derivable
 * model cannot do without.</p>
 *
 * <p><b>No schema change.</b>  It reuses {@code ClassCdd}, {@code CollaboratorCdd} and
 * {@code SubDomain} exactly as they are — a pattern root is an ordinary class candidate whose role is
 * stated by the catalogue, not by a new column.</p>
 *
 * <p><b>Order is load-bearing.</b>  It runs <em>after</em> {@link ModelSynthesis} so the Fowler
 * abstractions are already declared (the root's home is the same {@code Core} sub-domain), and it
 * flattens a pattern family's own edges before re-parenting its members, exactly as Phase 2d does.</p>
 */
@DomainService
@Named(DomainModule.NAMESPACE + ".SkillNormalisation")
@Priority(PriorityPrecedence.EARLY)
@Slf4j
public class SkillNormalisation {

    private static final String FLATTEN_REASON =
            "P11: both ends are the same pattern family; each member is re-parented onto the pattern's "
                    + "description instead.";
    private static final String REPARENT_REASON =
            "P11: re-parented onto its analysis-pattern description (the normalised model takes precedence).";
    private static final String CORE_REASON =
            "P11: the pattern description is a shared concept — the core kernel of the model.";

    private final PatternCatalogue catalogue;
    private final ClassCandidates classCandidates;
    private final CollaboratorCandidates collaboratorCandidates;
    private final Reviews reviews;
    private final SubDomains subDomains;
    private final ClassArchetypeClassifier archetypeClassifier;

    @Inject
    public SkillNormalisation(
            final PatternCatalogue catalogue,
            final ClassCandidates classCandidates,
            final CollaboratorCandidates collaboratorCandidates,
            final Reviews reviews,
            final SubDomains subDomains,
            final ClassArchetypeClassifier archetypeClassifier) {
        this.catalogue = catalogue;
        this.classCandidates = classCandidates;
        this.collaboratorCandidates = collaboratorCandidates;
        this.reviews = reviews;
        this.subDomains = subDomains;
        this.archetypeClassifier = archetypeClassifier;
    }

    // ==================================================================
    // the pass
    // ==================================================================

    /**
     * Applies every <em>mechanical</em> pattern in the catalogue to one model, in place: declares the
     * pattern's root, flattens the family's own generalizations, re-parents every member onto the root
     * and homes the root in the {@code Core} sub-domain.
     *
     * @param model the model to normalise; {@code null} — or one with no class list — is a no-op
     * @return what the pass changed, so a caller can tell a first run from a repeat
     */
    @Programmatic
    public SkillReport normalise(final DomainModel model) {
        if (model == null || model.classList == null) {
            return SkillReport.NOTHING;
        }
        final List<String> patterns = catalogue.mechanicalPatterns();
        int rootsDeclared = 0;
        int flattened = 0;
        int reparented = 0;
        int coreAssignments = 0;
        for (final String pattern : patterns) {
            final String root = catalogue.root(pattern);
            final ClassCdd rootClass = classCandidates.findOrCreate(root, model);
            if (rootClass == null) {
                log.warn("Pattern '{}' root '{}' is a blocked use-case noun and was not declared.",
                        pattern, root);
                continue;
            }
            rootClass.setClassType(catalogue.archetype(pattern));
            // The DDD identity distinction is derived from the Coad archetype, so it must be
            // suggested *after* setClassType — exactly as CorpusIngestion does (Phase 2b).
            rootClass.setDddArchetype(archetypeClassifier.suggestDddArchetype(rootClass));
            if (!rootClass.isApproved()) {
                reviews.approveAsAgent(rootClass, catalogue.reason(pattern));
                rootsDeclared++;
            }
            flattened += flattenFamily(model, pattern, root);
            reparented += reparentMembers(model, pattern, rootClass);
            if (assignToCore(rootClass)) {
                coreAssignments++;
            }
        }
        return new SkillReport(patterns.size(), rootsDeclared, flattened, reparented, coreAssignments);
    }

    // ==================================================================
    // the steps
    // ==================================================================

    /**
     * Rejects every generalization within one pattern family — both ends recognised by the pattern's
     * head nouns — except the member's own edge onto the pattern's root.
     *
     * <p>That carve-out is what makes the step idempotent: a root can itself be a family member by its
     * head noun, so a plain "both ends match" test would reject the very edge
     * {@link #reparentMembers} creates, on every subsequent run — reject then re-approve, forever.</p>
     */
    private int flattenFamily(final DomainModel model, final String pattern, final String root) {
        int rejected = 0;
        for (final CollaboratorCdd collaboration : collaborationsOf(model)) {
            if (collaboration.getType() != AssociationType.GENERALIZATION || collaboration.isRejected()) {
                continue;
            }
            if (!matchesFamily(pattern, nameOf(collaboration.getSource()))
                    || !matchesFamily(pattern, nameOf(collaboration.getTarget()))) {
                continue;
            }
            if (root.equals(nameOf(collaboration.getTarget()))) {
                continue;   // the pass's own edge onto the root
            }
            reviews.rejectAsAgent(collaboration, ReviewRationale.WRONG_CANDIDATE_TYPE, FLATTEN_REASON);
            rejected++;
        }
        return rejected;
    }

    /**
     * Gives every member of the pattern one approved generalization onto the root.
     *
     * <p>A member is a class whose head noun the pattern recognises, other than the root itself and the
     * pattern's declared {@code base} — the base concept the members are kinds <em>of</em>
     * ({@code Service}), which must not be re-parented onto its own description.</p>
     */
    private int reparentMembers(final DomainModel model, final String pattern, final ClassCdd rootClass) {
        final String base = catalogue.base(pattern);
        int reparented = 0;
        for (final ClassCdd clazz : classesOf(model)) {
            final String name = clazz.getCandidateName();
            if (!matchesFamily(pattern, name) || clazz == rootClass
                    || name.equals(rootClass.getCandidateName()) || name.equals(base)) {
                continue;
            }
            reparented += ensureGeneralization(clazz, rootClass, model);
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

    /** Homes the root in the {@code Core} sub-domain (P6), unless it is already there; {@code true} when assigned. */
    private boolean assignToCore(final ClassCdd rootClass) {
        final SubDomain core = subDomains.findOrCreate(
                ModelSynthesis.CORE_SUB_DOMAIN, SubDomainClassification.CORE, CORE_REASON);
        if (isAssignedTo(rootClass, core)) {
            return false;
        }
        subDomains.assign(rootClass, core);
        return true;
    }

    // ==================================================================
    // helpers
    // ==================================================================

    /** Whether {@code candidateName}'s head noun is one the pattern recognises — the family test. */
    private boolean matchesFamily(final String pattern, final String candidateName) {
        return candidateName != null
                && catalogue.headNouns(pattern).contains(PatternVocabulary.lastWord(candidateName));
    }

    /** Whether {@code clazz} already sits in the sub-domain named like {@code subDomain}. */
    private static boolean isAssignedTo(final ClassCdd clazz, final SubDomain subDomain) {
        final SubDomain current = clazz.getSubDomain();
        return current != null
                && current.getName() != null
                && current.getName().equalsIgnoreCase(subDomain.getName());
    }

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
     * <p>The four change counts are <b>zero on a second run</b> over the same model — see
     * {@link #changed()}, which is the idempotence the pass is accepted on.  The first,
     * {@code patternsApplied}, is not a change count: it is how many mechanical patterns the catalogue
     * declares, the same number on every run, reported so a log line is self-explaining.</p>
     */
    public record SkillReport(
            int patternsApplied,
            int rootsDeclared,
            int generalizationsFlattened,
            int membersReparented,
            int coreAssignments) {

        /** A run that changed nothing — a null model, or one already normalised. */
        public static final SkillReport NOTHING = new SkillReport(0, 0, 0, 0, 0);

        /**
         * Whether this run changed anything.  A second {@code normalise} over the same model must
         * answer {@code false}; if it answers {@code true} the pass is re-writing decisions it has
         * already written.
         */
        public boolean changed() {
            return rootsDeclared > 0
                    || generalizationsFlattened > 0
                    || membersReparented > 0
                    || coreAssignments > 0;
        }

        /** One line, naming every step, so a log or an action result is self-explaining. */
        public String summary() {
            return "skill normalisation: " + patternsApplied + " mechanical pattern(s), "
                    + rootsDeclared + " root(s) declared, "
                    + generalizationsFlattened + " generalization(s) flattened, "
                    + membersReparented + " member(s) re-parented, "
                    + coreAssignments + " Core assignment(s)";
        }
    }
}
