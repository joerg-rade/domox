package domox.webapp.mcp;

import domox.dom.crc.model.ClassType;

/**
 * A serializable view of one pattern in the {@code PatternCatalogue} for an LLM client.
 *
 * @param pattern     the pattern's key, e.g. {@code pet-state}
 * @param root        the candidate name of the class the pattern declares, e.g. {@code PetState}
 * @param archetype   the Coad archetype the root is classified as
 * @param mechanical  whether the pipeline applies it itself ({@code true}) or the agent must
 * @param host        the class a judgement pattern's root is linked to, or {@code null}
 * @param association the label of the association linking the root to its host, or {@code null}
 * @param reason      why the pattern exists — the reason to record on what it changes
 */
public record PatternView(
        String pattern,
        String root,
        ClassType archetype,
        boolean mechanical,
        String host,
        String association,
        String reason) {
}
