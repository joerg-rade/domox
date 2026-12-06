package domox.webapp.mcp;

import domox.dom.crc.model.ClassCdd;

/**
 * A serializable view of a {@link ClassCdd} an MCP authoring tool created or adopted.
 *
 * @param id        the candidate id
 * @param name      the candidate name
 * @param classType the Coad archetype it was classified as
 * @param approved  whether it carries an approval after the call
 */
public record ClassCandidateView(long id, String name, String classType, boolean approved) {

    public static ClassCandidateView of(final ClassCdd clazz) {
        return new ClassCandidateView(
                clazz.getId(),
                clazz.getCandidateName(),
                clazz.classType != null ? clazz.classType.name() : null,
                clazz.isApproved());
    }
}
