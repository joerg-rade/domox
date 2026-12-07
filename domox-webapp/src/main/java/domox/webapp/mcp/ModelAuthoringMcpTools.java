package domox.webapp.mcp;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import jakarta.inject.Inject;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.service.ClassArchetypeClassifier;
import domox.dom.crc.service.ClassCandidates;
import domox.dom.crc.service.CollaboratorCandidates;
import domox.dom.crc.service.DomainModels;
import domox.dom.crc.service.PatternCatalogue;
import domox.dom.crc.service.Reviews;

/**
 * Exposes <b>model authoring</b> to LLM clients over MCP (Model Context Protocol) — the tools that
 * let an agent write a <em>judgement</em> pattern into the model, where no rule can.
 *
 * <p><b>Why this exists.</b>  The mechanical patterns (P1–P7, P11, P12) are applied by the pipeline —
 * {@code ModelSynthesis} and {@code SkillNormalisation} — because a rule can decide them.  A judgement
 * pattern (P10, {@code PetState}; P13, {@code ProductState}) cannot: its discriminator is an open-ended
 * adjective, so somebody must decide class by class.  That somebody is the agent, and these tools are
 * how it writes the decision down.  They are the write half of the {@link PatternCatalogue}, whose read half is
 * {@link #listPatternCatalogue()}.</p>
 *
 * <p><b>Thin wrappers, not a second model layer.</b>  Each tool delegates to the domain services the
 * UI and the pipeline already use — {@link ClassCandidates}, {@link CollaboratorCandidates},
 * {@link Reviews} — so an agent-created class is an ordinary class candidate and an agent-created edge
 * an ordinary collaboration.  Nothing here introduces a parallel representation.</p>
 *
 * <p><b>Every write carries a reason.</b>  All three write tools require the client to state
 * <em>why</em> in a {@code reason} argument, recorded on the object that changes
 * ({@link Candidate#setRationale(String)}); a blank reason is refused rather than defaulted — see
 * {@link McpReason}.  The write also records an approval under the {@code agent} reviewer, because a
 * class the agent declares as the model's own is part of the model of record.</p>
 *
 * <p><b>Idempotent.</b>  Every write is repeatable: a class is created only if absent
 * ({@code findOrCreate}), and an edge already approved is left alone, so re-running a judgement pass
 * over the same model changes nothing.</p>
 *
 * <p><b>Transaction discipline.</b>  The MCP annotation scanner invokes the annotated methods
 * reflectively on the raw bean (bypassing the AOP proxy), so a transaction is opened explicitly with a
 * {@link TransactionTemplate} instead of {@code @Transactional} — the same convention
 * {@link SubDomainMcpTools} and {@link ReviewMcpTools} follow.</p>
 */
@Component
public class ModelAuthoringMcpTools {

    private final ClassCandidates classCandidates;
    private final CollaboratorCandidates collaboratorCandidates;
    private final Reviews reviews;
    private final DomainModels domainModels;
    private final PatternCatalogue catalogue;
    private final ClassArchetypeClassifier archetypeClassifier;
    private final TransactionTemplate transactionTemplate;

    @Inject
    public ModelAuthoringMcpTools(
            final ClassCandidates classCandidates,
            final CollaboratorCandidates collaboratorCandidates,
            final Reviews reviews,
            final DomainModels domainModels,
            final PatternCatalogue catalogue,
            final ClassArchetypeClassifier archetypeClassifier,
            final PlatformTransactionManager transactionManager) {
        this.classCandidates = classCandidates;
        this.collaboratorCandidates = collaboratorCandidates;
        this.reviews = reviews;
        this.domainModels = domainModels;
        this.catalogue = catalogue;
        this.archetypeClassifier = archetypeClassifier;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @McpTool(
            name = "listPatternCatalogue",
            description = """
                    The analysis-pattern catalogue: every normalisation pattern with its root class name, the
                    Coad archetype that root is classified as, whether the pipeline applies it mechanically
                    (mechanical=true) or a judgement is required (mechanical=false), and - for a judgement
                    pattern - the host class its root links to and the association's label. Read this before
                    authoring a judgement pattern: it is the same catalogue the pipeline reads, so the model you
                    write cannot disagree with the rule that runs. A mechanical pattern is already applied by
                    the pipeline; do NOT re-create it by hand.""")
    public List<PatternView> listPatternCatalogue() {
        return catalogue.patterns().stream()
                .sorted()
                .map(pattern -> new PatternView(
                        pattern,
                        catalogue.root(pattern),
                        catalogue.archetype(pattern),
                        catalogue.isMechanical(pattern),
                        catalogue.host(pattern),
                        catalogue.association(pattern),
                        catalogue.reason(pattern)))
                .toList();
    }

    @McpTool(
            name = "createClassCandidate",
            description = """
                    Create a class candidate that the corpus never named, or adopt an existing one, classify it
                    as a Coad archetype, and approve it as the agent. Use this for a class a JUDGEMENT pattern
                    needs (e.g. PetState as a MOMENT_INTERVAL), not for a class the extractor already found. A
                    reason is REQUIRED: state in 'reason' why this class is part of the model - it is recorded on
                    the candidate. Idempotent: calling it again with the same name re-uses the row.""")
    public ClassCandidateView createClassCandidate(
            @McpToolParam(description = "The class candidate's name, e.g. 'PetState'.")
            final String name,
            @McpToolParam(description = "The Coad archetype: MOMENT_INTERVAL, ROLE, DESCRIPTION or PARTY_PLACE_THING.")
            final String classType,
            @McpToolParam(description = "Required. Why this class is part of the model — name the pattern it completes and the corpus evidence. Recorded on the candidate.")
            final String reason) {
        final String required = McpReason.require(reason);
        final ClassType parsed = parseClassType(classType);
        return transactionTemplate.execute(status -> {
            final ClassCdd clazz = classCandidates.findOrCreate(name, requireModel());
            if (clazz == null) {
                throw new IllegalArgumentException("'" + name
                        + "' is a blocked use-case noun and cannot be a class candidate");
            }
            clazz.setClassType(parsed);
            // The DDD identity distinction is derived from the Coad archetype, so it must be
            // suggested *after* setClassType — exactly as CorpusIngestion does (Phase 2b).
            clazz.setDddArchetype(archetypeClassifier.suggestDddArchetype(clazz));
            if (!clazz.isApproved()) {
                reviews.approveAsAgent(clazz, required);
            }
            return ClassCandidateView.of(clazz);
        });
    }

    @McpTool(
            name = "createGeneralization",
            description = """
                    Create an is-a (inheritance) edge between two class candidates, or adopt an existing one, and
                    approve it as the agent. The child inherits the parent: the edge is drawn as a UML
                    generalization (child --|> parent). Use this to re-parent a member onto a judgement pattern's
                    root (e.g. a *Pet kind onto PetState). A reason is REQUIRED: state in 'reason' why the child
                    is a kind of the parent - it is recorded on the edge. Idempotent: an edge already approved is
                    left alone.""")
    public CollaborationView createGeneralization(
            @McpToolParam(description = "The numeric id of the child class candidate (the one that inherits).")
            final long childId,
            @McpToolParam(description = "The numeric id of the parent class candidate (the one inherited from).")
            final long parentId,
            @McpToolParam(description = "Required. Why the child is a kind of the parent — name the pattern it realises. Recorded on the edge.")
            final String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final ClassCdd child = requireClass(childId);
            final ClassCdd parent = requireClass(parentId);
            return authorEdge(
                    child.getCandidateName() + "_" + parent.getCandidateName(),
                    child, parent, AssociationType.GENERALIZATION, required);
        });
    }

    @McpTool(
            name = "createAssociation",
            description = """
                    Create a plain association between two class candidates, or adopt an existing one, and approve
                    it as the agent. Use this to link a judgement pattern's root to its host (e.g. 'Pet has
                    PetState'). The name is the association's label - the verb the business uses ('has', 'owns',
                    'is'). A reason is REQUIRED: state in 'reason' why the two are related - it is recorded on the
                    edge. Idempotent: an edge already approved is left alone.""")
    public CollaborationView createAssociation(
            @McpToolParam(description = "The association's label, e.g. 'Pet has PetState'.")
            final String name,
            @McpToolParam(description = "The numeric id of the source class candidate.")
            final long sourceId,
            @McpToolParam(description = "The numeric id of the target class candidate.")
            final long targetId,
            @McpToolParam(description = "Required. Why the two classes are related — name the pattern it completes. Recorded on the edge.")
            final String reason) {
        final String required = McpReason.require(reason);
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("An association name is required (e.g. 'Pet has PetState').");
        }
        return transactionTemplate.execute(status -> {
            final ClassCdd source = requireClass(sourceId);
            final ClassCdd target = requireClass(targetId);
            return authorEdge(name.trim(), source, target, AssociationType.ASSOCIATION, required);
        });
    }

    // --- helpers ---

    /** Creates-or-reuses one edge and approves it under the agent; the reason is recorded on the edge. */
    private CollaborationView authorEdge(
            final String name, final ClassCdd source, final ClassCdd target,
            final AssociationType type, final String reason) {
        final CollaboratorCdd edge = collaboratorCandidates.findOrCreate(
                name, source, target, modelOf(source), type);
        if (!edge.isApproved()) {
            reviews.approveAsAgent(edge, reason);
        }
        return CollaborationView.of(edge);
    }

    /** Loads a candidate and insists it is a class — an edge's ends must be classes. */
    private ClassCdd requireClass(final long candidateId) {
        final Candidate candidate = reviews.findByUniqueId(candidateId);
        if (candidate == null) {
            throw new IllegalArgumentException("No candidate found with id " + candidateId);
        }
        if (!(candidate instanceof ClassCdd clazz)) {
            throw new IllegalArgumentException("Candidate " + candidateId + " is a "
                    + candidate.getCandidateType() + ", not a class candidate");
        }
        return clazz;
    }

    /** The model an edge's ends belong to, falling back to the corpus model. */
    private DomainModel modelOf(final ClassCdd clazz) {
        return clazz.domainModel != null ? clazz.domainModel : requireModel();
    }

    /**
     * The model to author into: the one with the most classes.  A corpus has exactly one such model,
     * and any stray model is empty, so this picks the corpus model without needing an id.
     */
    private DomainModel requireModel() {
        return domainModels.listAll().stream()
                .max(Comparator.comparingInt(ModelAuthoringMcpTools::classCount))
                .orElseThrow(() -> new IllegalArgumentException(
                        "No domain model exists yet — load and analyse a corpus first."));
    }

    private static int classCount(final DomainModel model) {
        return model.classList != null ? model.classList.size() : 0;
    }

    private static ClassType parseClassType(final String classType) {
        if (classType == null || classType.isBlank()) {
            throw new IllegalArgumentException(
                    "A class type is required. Must be one of " + Arrays.toString(ClassType.values()));
        }
        try {
            return ClassType.valueOf(classType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown class type '" + classType
                    + "'. Must be one of " + Arrays.toString(ClassType.values()), e);
        }
    }
}
