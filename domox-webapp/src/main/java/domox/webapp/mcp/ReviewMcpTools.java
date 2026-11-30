package domox.webapp.mcp;

import java.util.Arrays;

import jakarta.inject.Inject;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import domox.dom.crc.model.Candidate;
import domox.dom.crc.service.DomainModels;
import domox.dom.crc.service.Reviews;
import domox.dom.crc.model.ReviewRationale;

/**
 * Exposes the automated Candidate-review workflow to LLM clients over MCP
 * (Model Context Protocol).
 * <p>
 * These tools let an agent/LLM replace the human-in-the-loop reviewer: it fetches the
 * next un-processed candidate together with its rule-match evidence, then approves or
 * rejects it. Decided reviews are attributed to the {@link Reviews#AGENT_USER} reviewer.
 * <p>
 * Methods annotated with {@link McpTool} are auto-scanned and exposed as tools by the
 * {@code spring-ai-starter-mcp-server-webmvc} server on the {@code /mcp} endpoint
 * (zero registration code - see {@code McpServerAnnotationScannerAutoConfiguration}).
 * <p>
 * <b>Every write carries a reason.</b>  Both deciding tools require the client to state
 * <em>why</em> in a {@code reason} argument, which is stored on the candidate
 * ({@link Candidate#setRationale(String)}); a blank reason is refused rather than defaulted
 * ({@link McpReason}).  So a decision can be read back together with its justification instead
 * of only as a status.
 * <p>
 * The MCP annotation scanner invokes the annotated methods reflectively on the raw bean
 * (bypassing the AOP proxy), so a transaction is opened explicitly with a
 * {@link TransactionTemplate} instead of {@code @Transactional} to keep every tool call
 * transactional (and to join an existing one when invoked from a test/service flow).
 */
@Component
public class ReviewMcpTools {

    private final Reviews reviews;
    private final DomainModels domainModels;
    private final TransactionTemplate transactionTemplate;

    @Inject
    public ReviewMcpTools(Reviews reviews, DomainModels domainModels, PlatformTransactionManager transactionManager) {
        this.reviews = reviews;
        this.domainModels = domainModels;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @McpTool(
            name = "nextCandidateForReview",
            description = """
                    Returns the next class-diagram candidate that still needs to be reviewed,
                    together with its rule-match evidence (including the quoted source sentence text),
                    or a message stating that none remain. Call this first to fetch a candidate,
                    then decide whether to approve or reject it.
                    For the modelling vocabulary behind a decision (Party/Accountability, Observation,
                    Quantity, knowledge vs operational level) read the 'analysis-patterns' prompt first.""")
    public NextCandidateResult nextCandidateForReview() {
        return transactionTemplate.execute(status -> NextCandidateResult.of(reviews.nextUnprocessed()));
    }

    @McpTool(
            name = "approveCandidate",
            description = """
                    Approve the candidate with the given id as a valid class-diagram element.
                    A reason is REQUIRED: state in 'reason' why the candidate is valid — it is stored on
                    the candidate, so the decision can be read back with its justification.
                    The decision is recorded under the 'agent' reviewer. Safe to call repeatedly (idempotent).""")
    public ReviewResult approveCandidate(
            @McpToolParam(description = "The numeric id of the candidate to approve (as returned by nextCandidateForReview).") long candidateId,
            @McpToolParam(description = "Required. Why this candidate is being approved — the evidence that makes it a real class-diagram element (e.g. the rule match / source sentence relied on). Recorded on the candidate.") String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final Candidate candidate = requireCandidate(candidateId);
            return ReviewResult.approved(reviews.approveAsAgent(candidate, required), candidate);
        });
    }

    @McpTool(
            name = "rejectCandidate",
            description = """
                    Reject the candidate with the given id as not valid for inclusion in the class
                    diagram, giving a rationale and a reason. Both are REQUIRED: 'rationale' is the
                    category, 'reason' is why it applies — the reason is stored on the candidate, so the
                    decision can be read back with its justification.
                    The decision is recorded under the 'agent' reviewer. Safe to call repeatedly (idempotent).""")
    public ReviewResult rejectCandidate(
            @McpToolParam(description = "The numeric id of the candidate to reject.") long candidateId,
            @McpToolParam(description = "The category of the rejection. One of: DUPLICATE, WRONG_CANDIDATE_TYPE, NOT_RELEVANT, INSUFFICIENT_INFORMATION, OTHER.") String rationale,
            @McpToolParam(description = "Required. Why that category applies to this candidate — the evidence, not a restatement of the category (e.g. 'duplicate of approved Candidate 12; both come from the same sentence'). Recorded on the candidate.") String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status -> {
            final Candidate candidate = requireCandidate(candidateId);
            final ReviewRationale parsed = parseRationale(rationale);
            return ReviewResult.rejected(reviews.rejectAsAgent(candidate, parsed, required), candidate, parsed);
        });
    }

    @McpTool(
            name = "rejectEmptyClasses",
            description = """
                    Reject every APPROVED class candidate that carries no approved content: no approved
                    attribute, no approved responsibility and no approved relation. Such a class is left
                    out of every diagram, so leaving it approved would make the review disagree with the
                    model it produced. A reason is REQUIRED and is recorded on every candidate rejected.
                    The rationale is fixed at INSUFFICIENT_INFORMATION (the concept may be real — the
                    extraction produced nothing to model it with), never NOT_RELEVANT. Safe to call
                    repeatedly (idempotent).""")
    public EmptyClassPruningResult rejectEmptyClasses(
            @McpToolParam(description = "Required. Why the sweep is being run (e.g. 'no empty boxes in the assembled model: the export omits an approved class with no approved members'). Recorded on every candidate rejected.") String reason) {
        final String required = McpReason.require(reason);
        return transactionTemplate.execute(status ->
                EmptyClassPruningResult.of(domainModels.rejectEmptyClassesInAllModels(required)));
    }

    private Candidate requireCandidate(long candidateId) {
        final Candidate candidate = reviews.findByUniqueId(candidateId);
        if (candidate == null) {
            throw new IllegalArgumentException("No candidate found with id " + candidateId);
        }
        return candidate;
    }

    private static ReviewRationale parseRationale(String rationale) {
        try {
            return ReviewRationale.valueOf(rationale);
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Unknown rationale '" + rationale + "'. Must be one of " + Arrays.toString(ReviewRationale.values()), e);
        }
    }
}
