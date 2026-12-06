package domox.webapp.mcp;

import domox.dom.crc.model.CollaboratorCdd;

/**
 * A serializable view of a {@link CollaboratorCdd} an MCP authoring tool created or adopted.
 *
 * @param id       the candidate id
 * @param name     the collaboration's candidate name
 * @param type     the UML kind ({@code GENERALIZATION}, {@code ASSOCIATION}, …)
 * @param source   the source class's candidate name
 * @param target   the target class's candidate name
 * @param approved whether it carries an approval after the call
 */
public record CollaborationView(
        long id, String name, String type, String source, String target, boolean approved) {

    public static CollaborationView of(final CollaboratorCdd collaboration) {
        return new CollaborationView(
                collaboration.getId(),
                collaboration.getCandidateName(),
                collaboration.getType() != null ? collaboration.getType().name() : null,
                collaboration.getSource() != null ? collaboration.getSource().getCandidateName() : null,
                collaboration.getTarget() != null ? collaboration.getTarget().getCandidateName() : null,
                collaboration.isApproved());
    }
}
