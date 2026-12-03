package domox.webapp.mcp;

import java.util.List;

/**
 * Result of a semantic-icon assignment MCP tool call ({@code assignIconToClass}).
 *
 * @param icon                 the icon that was applied, or {@code null} when the call <em>cleared</em>
 *                             the icon (the caller passed a blank / {@code "none"} icon)
 * @param assignedCandidateIds the class candidates whose icon now equals {@code icon}
 * @param notFoundCandidateIds the requested ids that match no class candidate
 * @param messages             anything the caller should know (an unchanged candidate, a non-class
 *                             candidate, a cleared icon, …)
 */
public record IconAssignmentResult(
        String icon,
        List<Long> assignedCandidateIds,
        List<Long> notFoundCandidateIds,
        List<String> messages) {

    public IconAssignmentResult {
        assignedCandidateIds = List.copyOf(assignedCandidateIds == null ? List.of() : assignedCandidateIds);
        notFoundCandidateIds = List.copyOf(notFoundCandidateIds == null ? List.of() : notFoundCandidateIds);
        messages = List.copyOf(messages == null ? List.of() : messages);
    }
}
