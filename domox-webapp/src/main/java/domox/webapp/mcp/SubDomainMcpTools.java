package domox.webapp.mcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.inject.Inject;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassIcon;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import domox.dom.crc.service.Candidates;
import domox.dom.crc.service.Reviews;
import domox.dom.crc.service.SubDomainAdvisor;
import domox.dom.crc.service.SubDomains;
import domox.dom.requirements.UseCases;
import domox.dom.requirements.Document;
import domox.dom.requirements.Documents;
import domox.dom.requirements.UseCaseProvenance;

/**
 * Exposes the sub-domain pass to LLM clients over MCP (Model Context Protocol).
 *
 * <p><b>What it does.</b>  It turns the corpus into sub-domains: the use cases a candidate's
 * rule-match evidence comes from ({@link UseCases}) are the cohesion evidence, the advisor
 * ({@link SubDomainAdvisor}) proposes a partition over them, and {@link SubDomains} writes the
 * result — creating the sub-domain reference rows and setting {@code ClassCdd.subDomain}.</p>
 *
 * <p><b>Evidence first, then the write.</b>  The read tools ({@code listUseCases},
 * {@code listUnassignedClassCandidates}, {@code subDomainEvidenceForCandidate},
 * {@code suggestSubDomains}) come first and are safe to call at will; only
 * {@code createSubDomain}, {@code assignCandidatesToSubDomain} and {@code clearCandidateSubDomain}
 * change anything.  {@code suggestSubDomains} is <em>advisory</em> — it decides nothing, and its
 * classification is deliberately left {@code UNCLASSIFIED} except where the corpus itself shows an
 * area is broad.</p>
 *
 * <p><b>Every write carries a reason.</b>  All three write tools require the client to state
 * <em>why</em> in a {@code reason} argument, recorded on the object that changes: the sub-domain for
 * {@code createSubDomain} ({@link SubDomain#setRationale(String)}), every assigned candidate for
 * {@code assignCandidatesToSubDomain}, and the candidate for {@code clearCandidateSubDomain}
 * ({@link Candidate#setRationale(String)}).  A blank reason is refused rather than defaulted —
 * see {@link McpReason}.</p>
 *
 * <p><b>Idempotence.</b>  Every write is repeatable: a sub-domain is matched case-insensitively and
 * only created when missing, and assigning a candidate that already has that sub-domain is a no-op.
 * Re-running the pass after adjusting the clustering is therefore safe.</p>
 *
 * <p><b>The semantic-icon pass rides alongside.</b>  {@code listClassIcons} publishes the fixed,
 * meaning-based vocabulary and {@code assignIconToClass} tags one or more class candidates with an
 * icon (or clears it), drawn in the class box's name compartment by the D3 UML diagram.  It is a
 * separate axis from the sub-domain partition — a class has both — and it writes
 * {@link ClassCdd#setIcon(ClassIcon)} under the same reason discipline.</p>
 *
 * <p><b>Transaction discipline.</b>  The MCP annotation scanner invokes the annotated methods
 * reflectively on the raw bean (bypassing the AOP proxy), so a transaction is opened explicitly with
 * a {@link TransactionTemplate} instead of {@code @Transactional} — the same convention
 * {@link ReviewMcpTools} follows.</p>
 */
@Component
public class SubDomainMcpTools {

    private final Candidates candidates;
    private final UseCases useCases;
    private final SubDomains subDomains;
    private final SubDomainAdvisor subDomainAdvisor;
    private final Reviews reviews;
    private final Documents documents;
    private final TransactionTemplate transactionTemplate;

    @Inject
    public SubDomainMcpTools(
            final Candidates candidates,
            final UseCases useCases,
            final SubDomains subDomains,
            final SubDomainAdvisor subDomainAdvisor,
            final Reviews reviews,
            final Documents documents,
            final PlatformTransactionManager transactionManager) {
        this.candidates = candidates;
        this.useCases = useCases;
        this.subDomains = subDomains;
        this.subDomainAdvisor = subDomainAdvisor;
        this.reviews = reviews;
        this.documents = documents;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @McpTool(
            name = "listUseCases",
            description = """
                    List the use cases of the corpus together with how much of the class model each one
                    evidences: how many class candidates its sentences back, and how many of those it is the
                    strongest evidence for. Call this first to see the business areas the corpus describes -
                    they are the raw material of a sub-domain partition. NOTE: a use case is not a sub-domain;
                    several use cases can belong to one sub-domain, and a concept evidenced by many use cases
                    belongs to none of them in particular.""")
    public List<UseCaseView> listUseCases() {
        return transactionTemplate.execute(status -> {
            final Map<Long, List<UseCaseProvenance>> provenance =
                    useCases.provenanceForAll(candidates.listAllClasses());
            final Map<Long, Long> candidateCountByDocument = new HashMap<>();
            final Map<Long, Long> dominantCountByDocument = new HashMap<>();
            for (final List<UseCaseProvenance> useCases : provenance.values()) {
                if (useCases.isEmpty()) {
                    continue;
                }
                for (final UseCaseProvenance useCase : useCases) {
                    candidateCountByDocument.merge(useCase.documentId(), 1L, Long::sum);
                }
                dominantCountByDocument.merge(useCases.getFirst().documentId(), 1L, Long::sum);
            }
            return documents.listAll().stream()
                    .sorted(Comparator.comparingLong(Document::getId))
                    .map(document -> new UseCaseView(
                            document.getId(),
                            document.getTitle(),
                            document.getFileName(),
                            candidateCountByDocument.getOrDefault(document.getId(), 0L),
                            dominantCountByDocument.getOrDefault(document.getId(), 0L)))
                    .toList();
        });
    }

    @McpTool(
            name = "listSubDomains",
            description = """
                    List the sub-domains that exist, with their classification and how many class candidates
                    each one already owns. Call this to see the current state of the sub-domain table before
                    adding to it, and again afterwards to verify a pass.""")
    public List<SubDomainView> listSubDomains() {
        return transactionTemplate.execute(status -> {
            final Map<Long, Long> countsBySubDomainId = assignedCountsBySubDomainId();
            return subDomains.listAll().stream()
                    .sorted(Comparator.comparingLong(SubDomain::getId))
                    .map(subDomain -> SubDomainView.of(subDomain,
                            countsBySubDomainId.getOrDefault(subDomain.getId(), 0L)))
                    .toList();
        });
    }

    @McpTool(
            name = "listUnassignedClassCandidates",
            description = """
                    List the approved class candidates that have no sub-domain yet - the input to a
                    sub-domain pass. Lean by design: call subDomainEvidenceForCandidate for one candidate's
                    full evidence. NOTE: candidates with no approval are omitted, because a rejected or
                    undecided candidate should not be given a sub-domain.""")
    public List<UnassignedCandidateView> listUnassignedClassCandidates() {
        return transactionTemplate.execute(status -> subDomains.listUnassigned().stream()
                .filter(candidate -> candidate.getApprovalCount() > 0)
                .map(candidate -> new UnassignedCandidateView(
                        candidate.getId(),
                        candidate.getCandidateName(),
                        candidate.getCandidateType(),
                        candidate.getApprovalCount()))
                .toList());
    }

    @McpTool(
            name = "subDomainEvidenceForCandidate",
            description = """
                    The use-case evidence behind one class candidate: which use cases its rule-match evidence
                    comes from and how many sentences of each back it, most-evidenced first, plus whether it is
                    approved and which sub-domain it is already assigned to. Use this to decide a single
                    candidate's sub-domain, or to understand one that suggestSubDomains left out.""")
    public CandidateSubDomainEvidence subDomainEvidenceForCandidate(
            @McpToolParam(description = "The numeric id of the class candidate (as returned by listUnassignedClassCandidates).")
            final long candidateId) {
        return transactionTemplate.execute(status -> {
            final Candidate candidate = requireCandidate(candidateId);
            final List<UseCaseProvenance> provenance = useCases.provenanceFor(candidate);
            final List<String> notes = new ArrayList<>();
            if (provenance.isEmpty()) {
                notes.add("No rule match, so no use case can be attributed to this candidate.");
            } else if (provenance.size() >= SubDomainAdvisor.CROSS_CUTTING_USE_CASE_THRESHOLD) {
                notes.add("Cross-cutting: evidenced by " + provenance.size()
                        + " use cases, so no single area owns it.");
            } else if (provenance.size() > 1) {
                notes.add("Evidenced by " + provenance.size()
                        + " use cases; the first is the strongest.");
            }
            if (candidate.getApprovalCount() == 0) {
                notes.add("Not approved by any review; a sub-domain should normally be assigned to an "
                        + "approved candidate.");
            }
            final SubDomain subDomain = candidate instanceof ClassCdd classCdd ? classCdd.getSubDomain() : null;
            return new CandidateSubDomainEvidence(
                    candidate.getId(),
                    candidate.getCandidateName(),
                    candidate.getCandidateType(),
                    candidate.getApprovalCount() > 0,
                    subDomain != null ? subDomain.getName() : null,
                    provenance,
                    notes);
        });
    }

    @McpTool(
            name = "suggestSubDomains",
            description = """
                    Propose a sub-domain partition over the unassigned, approved class candidates, derived from
                    the use cases their evidence comes from: candidates whose evidence is concentrated in one
                    use case are clustered into the area that owns them, candidates whose evidence spans many
                    use cases are reported as cross-cutting and left out of every cluster, and use cases whose
                    owned candidates overlap heavily are merged. This is ADVISORY - it writes nothing. Rename
                    the clusters to the words the business actually uses and decide core / supporting / generic
                    yourself; the proposed classification is UNCLASSIFIED unless the cluster is demonstrably
                    broad. Then call createSubDomain and assignCandidatesToSubDomain.""")
    public SubDomainPartitionSuggestion suggestSubDomains() {
        return transactionTemplate.execute(status -> {
            final List<ClassCdd> unassigned = subDomains.listUnassigned().stream()
                    .filter(candidate -> candidate.getApprovalCount() > 0)
                    .toList();
            final Map<Long, List<UseCaseProvenance>> provenance = useCases.provenanceForAll(unassigned);
            final List<SubDomainAdvisor.Profile> profiles = unassigned.stream()
                    .map(candidate -> new SubDomainAdvisor.Profile(
                            candidate.getId(),
                            candidate.getCandidateName(),
                            provenance.getOrDefault(candidate.getId(), List.of())))
                    .toList();
            final Map<Long, String> namesById = unassigned.stream()
                    .collect(Collectors.toMap(
                            ClassCdd::getId,
                            candidate -> String.valueOf(candidate.getCandidateName()),
                            (first, second) -> first,
                            LinkedHashMap::new));
            return SubDomainPartitionSuggestion.of(subDomainAdvisor.propose(profiles), namesById);
        });
    }

    @McpTool(
            name = "createSubDomain",
            description = """
                    Create a sub-domain, or update the classification of one that already exists (the name is
                    matched case-insensitively). Use the names suggestSubDomains proposed, renamed to the words
                    the business actually uses. A reason is REQUIRED: state in 'reason' why this area is a
                    sub-domain and why it carries this classification — it is recorded on the sub-domain.
                    Idempotent: calling it twice with the same name does not create a second row.""")
    public SubDomainView createSubDomain(
            @McpToolParam(description = "The sub-domain name, e.g. 'Checkout'.")
            final String name,
            @McpToolParam(description = "CORE, SUPPORTING, GENERIC or UNCLASSIFIED. Blank leaves an existing sub-domain's classification untouched.")
            final String classification,
            @McpToolParam(description = "Required. Why this is a sub-domain of the business and why it carries this classification — name the corpus evidence (the use cases that support it) rather than restating the name. Recorded on the sub-domain.")
            final String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final SubDomain subDomain = subDomains.findOrCreate(name, parseClassification(classification), required);
            if (classification != null && !classification.isBlank()) {
                subDomains.classify(subDomain, parseClassification(classification), required);
            }
            return SubDomainView.of(subDomain, subDomains.listAssignedTo(subDomain).size());
        });
    }

    @McpTool(
            name = "assignCandidatesToSubDomain",
            description = """
                    Assign class candidates to a sub-domain, creating the sub-domain if it does not exist yet.
                    Pass one cluster from suggestSubDomains per call. A reason is REQUIRED: state in 'reason' why
                    these candidates belong together in this area — it is recorded on every candidate assigned.
                    Idempotent: re-assigning a candidate that is already in that sub-domain changes nothing, so a
                    pass can be re-run safely. Candidates that are not class candidates, and ids that match
                    nothing, are reported back instead of failing the whole call.""")
    public AssignmentResult assignCandidatesToSubDomain(
            @McpToolParam(description = "The numeric ids of the class candidates to assign.")
            final List<Long> candidateIds,
            @McpToolParam(description = "The sub-domain name; created when it does not exist yet.")
            final String subDomainName,
            @McpToolParam(description = "CORE, SUPPORTING, GENERIC or UNCLASSIFIED - applied only when this call creates the sub-domain. Blank leaves an existing classification untouched.")
            final String classification,
            @McpToolParam(description = "Required. Why these candidates form this sub-domain — name the shared corpus evidence (the use cases or sentences they have in common), not just the cluster name. Recorded on every candidate assigned.")
            final String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final List<String> messages = new ArrayList<>();
            final SubDomain existing = subDomains.findByNameIgnoreCase(subDomainName);
            final SubDomain subDomain;
            if (existing != null) {
                subDomain = existing;
            } else {
                subDomain = subDomains.findOrCreate(subDomainName, parseClassification(classification), required);
                messages.add("Created sub-domain '" + subDomain.getName() + "' ("
                        + subDomain.getClassification() + ").");
            }

            final List<ClassCdd> toAssign = new ArrayList<>();
            final List<Long> notFound = new ArrayList<>();
            for (final Long candidateId : candidateIds == null ? List.<Long>of() : candidateIds) {
                final Candidate candidate = reviews.findByUniqueId(candidateId);
                if (candidate == null) {
                    notFound.add(candidateId);
                } else if (!(candidate instanceof ClassCdd classCdd)) {
                    messages.add("Candidate " + candidateId + " is a " + candidate.getCandidateType()
                            + ", not a class candidate; skipped.");
                } else if (classCdd.getSubDomain() != null && subDomain.getId() != null
                        && subDomain.getId().equals(classCdd.getSubDomain().getId())) {
                    messages.add("Candidate " + candidateId + " ('" + classCdd.getCandidateName()
                            + "') is already in '" + subDomain.getName() + "'; left as it is.");
                } else {
                    if (classCdd.getApprovalCount() == 0) {
                        messages.add("Candidate " + candidateId + " ('" + classCdd.getCandidateName()
                                + "') is not approved by any review; assigned anyway, but a sub-domain "
                                + "normally follows a decision.");
                    }
                    toAssign.add(classCdd);
                }
            }

            final List<Long> assignedIds = subDomains.assignAll(toAssign, subDomain, required).stream()
                    .map(ClassCdd::getId)
                    .toList();
            return new AssignmentResult(
                    subDomain.getName(),
                    subDomain.getClassification() != null ? subDomain.getClassification().name() : null,
                    assignedIds,
                    notFound,
                    messages);
        });
    }

    @McpTool(
            name = "clearCandidateSubDomain",
            description = """
                    Remove one class candidate's sub-domain assignment, leaving the sub-domain itself in place.
                    Use this to undo a wrong assignment without re-running a whole cluster. A reason is
                    REQUIRED: state in 'reason' why the assignment was wrong — it is recorded on the candidate.""")
    public AssignmentResult clearCandidateSubDomain(
            @McpToolParam(description = "The numeric id of the class candidate whose sub-domain assignment should be removed.")
            final long candidateId,
            @McpToolParam(description = "Required. Why this assignment is being undone — what it was wrongly grouped with. Recorded on the candidate.")
            final String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final Candidate candidate = requireCandidate(candidateId);
            if (!(candidate instanceof ClassCdd classCdd)) {
                throw new IllegalArgumentException("Candidate " + candidateId + " is a "
                        + candidate.getCandidateType() + ", not a class candidate");
            }
            final SubDomain previous = classCdd.getSubDomain();
            subDomains.clearSubDomain(classCdd, required);
            final List<String> messages = new ArrayList<>();
            messages.add(previous != null
                    ? "Removed the assignment to '" + previous.getName() + "'."
                    : "Candidate had no sub-domain; nothing changed.");
            return new AssignmentResult(null, null, List.of(), List.of(), messages);
        });
    }

    @McpTool(
            name = "listClassIcons",
            description = """
                    The vocabulary of semantic icons a class can be given, each with its FontAwesome name (the
                    token to assign), its glyph codepoint and what it means. This is a FIXED, meaning-based
                    vocabulary - not free choice - so that the same idea always gets the same icon across the
                    model: a person, a document, an amount, a container, a process, a place, an agreement, a
                    rule. Read this before calling assignIconToClass.""")
    public List<ClassIconView> listClassIcons() {
        return ClassIcon.choices().stream()
                .map(icon -> new ClassIconView(icon.faName, icon.glyphHex(), icon.meaning))
                .toList();
    }

    @McpTool(
            name = "assignIconToClass",
            description = """
                    Assign one semantic icon (from listClassIcons) to one or more approved class candidates, drawn
                    in the name compartment of each class box in the UML diagram so a reader can tell a person from
                    a document from an amount at a glance. The icon name is matched case-insensitively and a leading
                    'fa-' is tolerated. Pass a blank icon (or 'none') to CLEAR the icon and draw none. A reason is
                    REQUIRED: state in 'reason' why this icon fits — it is recorded on each candidate. Idempotent:
                    re-applying the same icon is a no-op, so the pass can be re-run safely.""")
    public IconAssignmentResult assignIconToClass(
            @McpToolParam(description = "The numeric ids of the class candidates to tag (as returned by listUnassignedClassCandidates or subDomainEvidenceForCandidate).")
            final List<Long> candidateIds,
            @McpToolParam(description = "The FontAwesome icon name from listClassIcons (e.g. 'user-tie', 'file-invoice', 'coins'). Blank or 'none' clears the icon.")
            final String icon,
            @McpToolParam(description = "Required. Why this icon fits these classes — the meaning they share. Recorded on each candidate.")
            final String reason) {
        final String required = McpReason.require(reason);
        final boolean clearing = icon == null || icon.isBlank()
                || "none".equalsIgnoreCase(icon.trim());
        final ClassIcon resolved;
        if (clearing) {
            resolved = null;
        } else {
            resolved = ClassIcon.of(icon);
            if (resolved == null) {
                throw new IllegalArgumentException("'" + icon
                        + "' is not a known icon; call listClassIcons for the vocabulary");
            }
        }
        return transactionTemplate.execute(status -> {
            final List<Long> assignedIds = new ArrayList<>();
            final List<Long> notFound = new ArrayList<>();
            final List<String> messages = new ArrayList<>();
            for (final Long candidateId : candidateIds == null ? List.<Long>of() : candidateIds) {
                if (candidateId == null) {
                    continue;
                }
                final Candidate candidate = reviews.findByUniqueId(candidateId);
                if (candidate == null) {
                    notFound.add(candidateId);
                    continue;
                }
                if (!(candidate instanceof ClassCdd classCdd)) {
                    messages.add("Candidate " + candidateId + " is a " + candidate.getCandidateType()
                            + ", not a class candidate; skipped.");
                    continue;
                }
                if (classCdd.getIcon() == resolved) {
                    messages.add("Candidate " + candidateId + " ('" + classCdd.getCandidateName()
                            + "') already had that icon; unchanged.");
                    assignedIds.add(candidateId);
                    continue;
                }
                classCdd.setIcon(resolved);
                classCdd.setRationale(required);
                assignedIds.add(candidateId);
            }
            if (clearing && !assignedIds.isEmpty()) {
                messages.add("Cleared the icon on " + assignedIds.size() + " candidate(s).");
            }
            return new IconAssignmentResult(
                    resolved != null ? resolved.faName : null,
                    assignedIds,
                    notFound,
                    messages);
        });
    }

    // --- helpers ---

    /** How many class candidates each sub-domain currently owns, keyed by sub-domain id. */
    private Map<Long, Long> assignedCountsBySubDomainId() {
        final Map<Long, Long> counts = new HashMap<>();
        for (final ClassCdd candidate : subDomains.listAllClasses()) {
            final SubDomain subDomain = candidate.getSubDomain();
            if (subDomain != null && subDomain.getId() != null) {
                counts.merge(subDomain.getId(), 1L, Long::sum);
            }
        }
        return counts;
    }

    private Candidate requireCandidate(final long candidateId) {
        final Candidate candidate = reviews.findByUniqueId(candidateId);
        if (candidate == null) {
            throw new IllegalArgumentException("No candidate found with id " + candidateId);
        }
        return candidate;
    }

    private static SubDomainClassification parseClassification(final String classification) {
        if (classification == null || classification.isBlank()) {
            return SubDomains.DEFAULT_CLASSIFICATION;
        }
        try {
            return SubDomainClassification.valueOf(classification.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown classification '" + classification
                    + "'. Must be one of " + Arrays.toString(SubDomainClassification.values()), e);
        }
    }
}
