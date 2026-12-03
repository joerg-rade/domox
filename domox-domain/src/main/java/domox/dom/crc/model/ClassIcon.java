package domox.dom.crc.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A reviewer-assigned <b>semantic icon</b> for a {@link ClassCdd}, drawn in the name compartment of
 * the class box in a D3 UML diagram.
 *
 * <p>The vocabulary is deliberately small and meaning-based: a reviewer picks the one icon that says
 * what the class <em>is</em> (a person, a document, money, a place, …), not what it is called.  Each
 * constant carries three things:</p>
 * <ul>
 *   <li>{@link #faName} — the <b>FontAwesome name</b> (e.g. {@code "user-tie"}), which is the
 *       vocabulary token a reviewer (or an MCP client) assigns and the token this enum is looked up
 *       by ({@link #of(String)}).  It is also what a legend or a tooltip spells.</li>
 *   <li>{@link #glyph} — the single glyph <b>codepoint</b> FontAwesome 7 draws for that name.  The
 *       codepoints were read out of the bundled webjar's {@code fontawesome.css} (the
 *       {@code .fa-<name> { --fa: "\fXXXX"; }} rules), so every one of them is present in the exact
 *       font version this application ships.</li>
 *   <li>{@link #meaning} — a one-line statement of what the icon means, for a tooltip or the
 *       assignment dropdown.</li>
 * </ul>
 *
 * <p>The {@link #glyph} is rendered by the browser with {@code font-family:"Font Awesome 7 Free"}
 * and {@code font-weight:900} (the solid weight); the diagram payload carries the glyph as a hex
 * codepoint string ({@link #glyphHex()}) so the JSON stays ASCII-clean.</p>
 *
 * <p>Persisted on {@link ClassCdd#icon} with {@code @Enumerated(EnumType.STRING)}: the constant
 * <em>name</em> is the stored value, so the column stays readable and reordering the constants can
 * never silently re-map a row — the same policy {@link SubDomain#classification} follows.</p>
 */
public enum ClassIcon {

    // region people & roles
    /** A single person the domain is about. */
    USER("user", '\uf007', "A single person the domain is about"),
    /** A person acting in a role — a customer, an employee, a supplier contact. */
    USER_TIE("user-tie", '\uf508', "A person acting in a role (customer, employee, contact)"),
    /** An account holder or administrator. */
    USER_SHIELD("user-shield", '\uf505', "An account holder or administrator"),
    /** Identity or membership of a person. */
    ID_CARD("id-card", '\uf2c2', "Identity or membership of a person"),
    /** A directory of people or organisations. */
    ADDRESS_BOOK("address-book", '\uf2b9', "A directory of people or organisations"),
    // endregion people & roles

    // region things & containers
    /** A single thing — an aggregate or a distinct item. */
    CUBE("cube", '\uf1b2', "A single thing — an aggregate or a distinct item"),
    /** A collection of things. */
    CUBES("cubes", '\uf1b3', "A collection of things"),
    /** A container or value holder. */
    BOX("box", '\uf466', "A container or value holder"),
    /** Storage or inventory. */
    WAREHOUSE("warehouse", '\uf494', "Storage or inventory"),
    /** Persistent data storage. */
    DATABASE("database", '\uf1c0', "Persistent data storage"),
    // endregion things & containers

    // region structure & process
    /** A process or piece of machinery. */
    GEARS("gears", '\uf085', "A process or piece of machinery"),
    /** A single setting or mechanism. */
    GEAR("gear", '\uf013', "A single setting or mechanism"),
    /** An action, event or source of power. */
    BOLT("bolt", '\uf0e7', "An action, event or source of power"),
    /** A hierarchy or organisational structure. */
    SITEMAP("sitemap", '\uf0e8', "A hierarchy or organisational structure"),
    /** A plan or model. */
    DIAGRAM_PROJECT("diagram-project", '\uf542', "A plan or model"),
    /** A graph or network of things. */
    CIRCLE_NODES("circle-nodes", '\ue4e2', "A graph or network of things"),
    /** A nested file or category tree. */
    FOLDER_TREE("folder-tree", '\uf802', "A nested file or category tree"),
    // endregion structure & process

    // region commerce & money
    /** Money or a monetary amount. */
    MONEY_BILL("money-bill", '\uf0d6', "Money or a monetary amount"),
    /** Money, cost or currency. */
    COINS("coins", '\uf51e', "Money, cost or currency"),
    /** A payment instrument. */
    CREDIT_CARD("credit-card", '\uf09d', "A payment instrument"),
    /** A basket, order or cart. */
    CART_SHOPPING("cart-shopping", '\uf07a', "A basket, order or cart"),
    /** Shipping or delivery. */
    TRUCK("truck", '\uf0d1', "Shipping or delivery"),
    /** A transaction record. */
    RECEIPT("receipt", '\uf543', "A transaction record"),
    // endregion commerce & money

    // region documents & records
    /** A document. */
    FILE("file", '\uf15b', "A document"),
    /** A document with content. */
    FILE_LINES("file-lines", '\uf15c', "A document with content"),
    /** An invoice or bill. */
    FILE_INVOICE("file-invoice", '\uf570', "An invoice or bill"),
    /** An ordered checklist of steps. */
    LIST_CHECK("list-check", '\uf0ae', "An ordered checklist of steps"),
    /** Reference or master data. */
    BOOK("book", '\uf02d', "Reference or master data"),
    /** A saved reference. */
    BOOKMARK("bookmark", '\uf02e', "A saved reference"),
    /** A label or category. */
    TAG("tag", '\uf02b', "A label or category"),
    /** An identifier or credential. */
    KEY("key", '\uf084', "An identifier or credential"),
    // endregion documents & records

    // region time & place
    /** A date or period. */
    CALENDAR_DAYS("calendar-days", '\uf073', "A date or period"),
    /** A time or duration. */
    CLOCK("clock", '\uf017', "A time or duration"),
    /** A place or address. */
    MAP_LOCATION_DOT("map-location-dot", '\uf5a0', "A place or address"),
    /** A region or worldwide scope. */
    GLOBE("globe", '\uf0ac', "A region or worldwide scope"),
    // endregion time & place

    // region organisation & communication
    /** An organisation or site. */
    BUILDING("building", '\uf1ad', "An organisation or site"),
    /** An agreement or contract. */
    HANDSHAKE("handshake", '\uf2b5', "An agreement or contract"),
    /** A message or notification. */
    ENVELOPE("envelope", '\uf0e0', "A message or notification"),
    // endregion organisation & communication

    // region rules, security & misc
    /** Security or protection. */
    SHIELD("shield", '\uf132', "Security or protection"),
    /** A secured resource. */
    LOCK("lock", '\uf023', "A secured resource"),
    /** Rules, fairness or accounting. */
    SCALE_BALANCED("scale-balanced", '\uf24e', "Rules, fairness or accounting"),
    /** An experiment or test. */
    FLASK("flask", '\uf0c3', "An experiment or test"),
    /** A locale or translation. */
    LANGUAGE("language", '\uf1ab', "A locale or translation"),
    /** An exchange or transfer. */
    ARROW_RIGHT_ARROW_LEFT("arrow-right-arrow-left", '\uf0ec', "An exchange or transfer");
    // endregion rules, security & misc

    /**
     * The FontAwesome name — the vocabulary token a reviewer assigns and the key {@link #of(String)}
     * looks up by, e.g. {@code "user-tie"}.
     */
    public final String faName;

    /**
     * The glyph codepoint FontAwesome 7 draws for {@link #faName}.  Every value lies in the Unicode
     * Private Use Area (U+E000–U+F8FF), which is where FontAwesome keeps its icons, so the glyph is
     * meaningless outside the FontAwesome font — the reason it is only ever drawn by a renderer that
     * loads that font.
     */
    public final char glyph;

    /** One-line statement of what the icon means, for a tooltip or the assignment dropdown. */
    public final String meaning;

    ClassIcon(final String faName, final char glyph, final String meaning) {
        this.faName = faName;
        this.glyph = glyph;
        this.meaning = meaning;
    }

    /** Every icon, in declaration order — the vocabulary the assignment dropdown offers. */
    public static List<ClassIcon> choices() {
        return List.of(values());
    }

    /**
     * The icon whose {@link #faName} equals {@code faName}, case-insensitively and tolerating the
     * leading {@code "fa-"} FontAwesome's CSS classes carry; {@code null} for a blank or unknown name
     * (so a caller can treat "no icon" and "unrecognised icon" alike).
     */
    public static ClassIcon of(final String faName) {
        return faName == null ? null : BY_NAME.get(normalise(faName));
    }

    private static String normalise(final String faName) {
        final String trimmed = faName.trim().toLowerCase(Locale.ROOT);
        return trimmed.startsWith("fa-") ? trimmed.substring(3) : trimmed;
    }

    /** The glyph as a 4-digit lowercase hex codepoint (e.g. {@code "f508"}) — the diagram payload's form. */
    public String glyphHex() {
        return String.format("%04x", (int) glyph);
    }

    /** The lookup behind {@link #of(String)} — {@code faName} (normalised) to constant. */
    private static final Map<String, ClassIcon> BY_NAME =
            Arrays.stream(values()).collect(Collectors.toMap(
                    icon -> normalise(icon.faName),
                    Function.identity(),
                    (a, b) -> a,
                    java.util.LinkedHashMap::new));
}
