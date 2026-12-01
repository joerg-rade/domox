package domox.dom.crc.model;

/**
 * The DDD identity distinction for a {@link ClassCdd}, held <b>alongside</b> the Coad
 * {@link ClassType} archetype rather than replacing it.
 *
 * <p>The two answer different questions and are deliberately separate fields:</p>
 * <ul>
 *   <li>{@link ClassType} is Coad's <em>four-archetype</em> model (moment-interval, role,
 *       description, party/place/thing) — a colour-coded analysis vocabulary.</li>
 *   <li>{@code DddArchetype} is the tactical-design question <em>"is this thing
 *       distinguished by identity or by its values?"</em> — the test that separates a DDD
 *       <b>Entity</b> from a <b>Value Object</b> (and, where it applies, a stateless
 *       <b>Service</b>).</li>
 * </ul>
 *
 * <p>The identity test, in one line each:</p>
 * <ul>
 *   <li><b>Entity</b> — a thing with a distinct identity that runs through time, whose
 *       attributes may change while it stays the same thing.</li>
 *   <li><b>Value Object</b> — a thing with no identity of its own; two of them with equal
 *       attribute values are interchangeable (DDD's value equality).</li>
 *   <li><b>Service</b> — a stateless operation that belongs to no single entity or value
 *       object.</li>
 * </ul>
 *
 * <p><b>Do not reorder the constants.</b> EclipseLink persists the enum by
 * {@linkplain Enum#ordinal() ordinal}, exactly as it does for {@link ClassType}, so the
 * declared order is a storage contract.</p>
 */
public enum DddArchetype {

    /**
     * A thing distinguished by <em>identity</em>, not by its attribute values — it has a
     * lifecycle and is looked up by who it is, not by what it currently holds.
     */
    ENTITY("Entity",
            "Distinguished by identity, not attribute values; has a lifecycle."),

    /**
     * A thing distinguished by its <em>values</em> — it has no identity of its own and two
     * instances with equal attributes are interchangeable.
     */
    VALUE_OBJECT("Value Object",
            "No identity of its own; interchangeable when its attribute values match."),

    /**
     * A stateless operation that belongs to no single entity or value object.
     */
    SERVICE("Service",
            "A stateless operation that belongs to no single entity or value object.");

    /**
     * The archetype's name as a legend or page spells it — {@code Value Object}, not
     * {@code VALUE_OBJECT}.
     */
    public final String label;

    /**
     * One-line statement of the identity rule this archetype stands for, for a tooltip or a
     * legend row.
     */
    public final String description;

    DddArchetype(String label, String description) {
        this.label = label;
        this.description = description;
    }
}
