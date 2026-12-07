package domox.dom.rdf;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import domox.dom.rdf.geometry.Box;
import domox.dom.rdf.geometry.Bounds;
import domox.dom.rdf.geometry.Pt;

/**
 * <b>Serialises a UML diagram to the D3 payload</b> the client draws.
 *
 * <p>Two shapes, one client.  The <b>static</b> flavour carries the geometry the client needs and no
 * layout engine (see {@link UmlLayoutDiagrams}):</p>
 * <pre>
 *   { "layout":"uml", "title":"…", "canvas":{"width":…,"height":…},
 *     "nodes":[{"id","name","kind","x","y","w","h"}],
 *     "links":[{"source","target","kind","label","points":[[x,y],…]}],
 *     "legend":[{"color","label","description"}] }
 * </pre>
 *
 * <p>The <b>force</b> flavour ({@code "force":true}) carries a <em>seed</em> rectangle per box and no
 * routes, and the client runs a {@code d3-force} simulation over it:</p>
 * <pre>
 *   { "layout":"uml", "force":true, "title":"…", "canvas":{"width":…,"height":…},
 *     "nodes":[{"id","name","kind","x","y","w","h","attributes":[…],"methods":[…],
 *               "archetype","color","dddArchetype","superclass","objectType","candidateId","contents":[…]}],
 *     "links":[{"source","target","kind","label","arrow"}],
 *     "legend":[{"kind","color","label","description"}] }
 * </pre>
 *
 * <p>A connector whose label is a <em>count</em> also carries {@code members}: the collaborations the count
 * stands for, one line each.  Only the sub-domain overview has any — everywhere else a connector is one
 * relation and its label is that relation's verb — so the key is written only when the list is non-empty
 * and a reader of the JSON never has to tell "none" from "not applicable".</p>
 *
 * <p>{@code objectType} / {@code candidateId} appear on a box that stands for a domain row, and are the
 * client's click-through target ({@code /wicket/object/<objectType>:<id>}); a box with no row behind it
 * omits both.</p>
 *
 * <p>{@code "packages":true} is added to the force flavour when the boxes are <b>sub-domains</b> rather
 * than classes — the sub-domain overview.  The geometry is unchanged; only the {@code kind} of each node
 * ({@code "Package"} instead of {@code "Class"}) and the legend's node row differ, so the client draws a
 * package symbol and reads each node's {@code attributes} as that package's outward classes.  Each of
 * those lines is also listed in {@code contents} with the class row it stands for
 * ({@code {"name","objectType","candidateId"}}), because a package is a <em>list</em> of rows: the reader
 * who clicks a name in the body means that class, not the sub-domain it sits in.</p>
 *
 * <p>The export's coordinates are absolute within a much larger sheet, so every coordinate is translated
 * to start at {@link #PADDING} and the canvas is the drawing's bounding box plus that margin.</p>
 *
 * <p>Extracted from {@code UmlLayoutDiagrams}; it is handed the boxes, the links and the bounds that
 * class computed, and does nothing but turn them into JSON.</p>
 */
final class DiagramJsonWriter {

    /** Margin drawn around the reconstructed picture, in model units. */
    private static final int PADDING = 24;

    /** The model element kinds the reconstructed nodes carry. */
    private static final String NODE_KIND = "Class";

    /** The kind a <b>sub-domain overview</b> node carries — the client draws it as a package symbol. */
    private static final String PACKAGE_KIND = "Package";

    private DiagramJsonWriter() {
    }

    /**
     * What the force flavour emits for one box beyond its name: its members, the archetype that colours
     * it, the DDD stereotype drawn above its name, whether anything inherits from it, the domain row the
     * box stands for and — for a package — the rows its contents stand for.
     *
     * <p>Empty on the static flavour, which draws none of it — the reconstruction is a picture of where
     * the model's author put things, not of what the classes contain.</p>
     *
     * <p>{@code dddArchetype} is the class's DDD identity ({@code Entity}, {@code Value Object},
     * {@code Service}), which the client draws as a {@code <<stereotype>>} line above the name.  It is
     * independent of {@code archetype}/{@code color} — the Coad colouring — and is written only when the
     * caller stated it, so a box with no classification (a package, an export's own geometry) carries no
     * such key and the client draws no line.</p>
     *
     * <p>{@code superclass} is set on a box the is-a arrows point at, so the client can draw its name in
     * italics — the UML convention for an abstract class, and the one thing that tells a reader which
     * boxes the generalizations below belong to.</p>
     *
     * <p>{@code objectType} / {@code candidateId} name the row behind the box, and the client makes the box
     * a click-through to {@code /wicket/object/<objectType>:<id>} when both are set.  <b>They travel
     * together</b> — a box with no row behind it (a package, an export's own geometry) carries neither, and
     * the client draws it inert rather than linking to half an address.</p>
     *
     * <p>{@code contents} is the package's own list, and is empty on every class box: a package is a
     * <em>list</em> of rows rather than one, so each of its lines carries the pair
     * ({@link ContentLine}) — see {@code UmlDiagramLayout.Node.Content}.</p>
     *
     * <p>{@code iconName} / {@code iconGlyph} are the reviewer's semantic icon — the FontAwesome name (the
     * vocabulary token, drawn as the glyph's tooltip) and the glyph's hex codepoint (what the client
     * draws in the name compartment).  They travel together and are written only when the caller stated
     * them, so a box with no icon carries no such keys and the client draws nothing — the policy
     * {@code dddArchetype} follows.</p>
     *
     * <p>{@code methodSegments} is each operation line split into pieces, so the method name and each
     * argument type can be their own link — see {@code UmlDiagramLayout.MethodLine}.  It is written only
     * when the caller stated one, so a box built from a picture alone carries no such key and the client
     * draws the plain {@code methods} strings as it always did.</p>
     */
    record NodeDetail(List<String> attributes, List<String> methods, String archetype, String color,
                      String dddArchetype, boolean superclass, String objectType, Long candidateId,
                      List<ContentLine> contents,
                      String iconName, String iconGlyph,
                      List<UmlDiagramLayout.MethodLine> methodSegments) {

        /** A box with no members, no archetype, nothing inheriting from it and no row behind it. */
        static final NodeDetail NONE = new NodeDetail(List.of(), List.of(), null, null, null, false, null,
                null, List.of(), null, null, List.of());

        /** The same detail, marked as a box the is-a arrows point at. */
        NodeDetail asSuperclass() {
            return new NodeDetail(attributes, methods, archetype, color, dddArchetype, true, objectType,
                    candidateId, contents, iconName, iconGlyph, methodSegments);
        }
    }

    /**
     * One line of a package's contents: the name the body draws, and the row it stands for — the class box
     * a click on that line opens.
     *
     * <p>Emitted with the pair set or not at all, like a box's own, so one client rule covers both: a line
     * with no row behind it is drawn inert.</p>
     */
    record ContentLine(String name, String objectType, Long candidateId) {

        /** This line as one JSON object, in the order the client reads it. */
        String toJson() {
            final StringBuilder json = new StringBuilder("{\"name\":\"").append(escape(name)).append('"');
            if (objectType != null && candidateId != null) {
                json.append(",\"objectType\":\"").append(escape(objectType)).append('"')
                        .append(",\"candidateId\":").append(candidateId);
            }
            return json.append('}').toString();
        }
    }

    /**
     * The translation every coordinate takes: the drawing's own origin moved to {@link #PADDING}, so the
     * picture starts at the margin rather than wherever the model's author left it.
     */
    private record Origin(double dx, double dy) {

        /** The translation that puts {@code bounds}' top-left corner at {@link #PADDING}. */
        static Origin of(final Bounds bounds) {
            return new Origin(PADDING - bounds.minX(), PADDING - bounds.minY());
        }

        /** A model x, translated. */
        double x(final double value) {
            return value + dx;
        }

        /** A model y, translated. */
        double y(final double value) {
            return value + dy;
        }
    }

    /**
     * One legend row: the swatch the client draws it from ({@code kind} and {@code color}) and the words
     * beside it.
     *
     * <p>{@code kind} is what the client branches on — a box, a line, an arrow — so a row cannot describe
     * something the drawing does not look like.  Holding the four parts of a row together is what keeps the
     * legend's colours and wording out of the JSON-building code below.</p>
     */
    private record LegendEntry(String kind, String color, String label, String description) {

        /** This row as one JSON object, in the order the client reads it. */
        String toJson() {
            return "{\"kind\":\"" + escape(kind) + "\",\"color\":\"" + escape(color) + "\",\"label\":\""
                    + escape(label) + "\",\"description\":\"" + escape(description) + "\"}";
        }
    }

    /**
     * Renders the diagram — its canvas, its nodes, its links and the legend — as one JSON object.
     *
     * @param title    the diagram's display name, drawn as the title
     * @param bounds   the drawing's bounding box, before the margin is added
     * @param nodeIds  the boxes to draw, in the order they are emitted
     * @param boxes    the box rectangles, keyed by view id
     * @param nameOf   the class name a view draws, for the node label
     * @param links    the connectors, already routed and clipped on the static flavour
     * @param force    {@code true} for the force flavour: members and archetype per node, no link points
     * @param packages {@code true} when the boxes are sub-domains to be drawn as packages; only meaningful
     *                 with {@code force}, and it only changes each node's {@code kind} and the legend
     * @param detailOf the members and archetype of each box, read only when {@code force} is set; may be
     *                 {@code null} otherwise
     */
    static String write(final String title, final Bounds bounds, final List<String> nodeIds,
                        final Map<String, Box> boxes, final Function<String, String> nameOf,
                        final List<Link> links, final boolean force, final boolean packages,
                        final Function<String, NodeDetail> detailOf) {
        final Origin origin = Origin.of(bounds);
        final StringBuilder json = new StringBuilder(1024);
        appendHeader(json, title, bounds, force, packages);
        appendNodes(json, nodeIds, boxes, nameOf, force, packages, detailOf, origin);
        appendLinks(json, links, force, origin);
        appendLegend(json, nodeIds, detailOf, force, packages);
        json.append('}');
        return json.toString();
    }

    /** The opening of the payload: the flavour, the title, and the canvas the drawing is padded into. */
    private static void appendHeader(final StringBuilder json, final String title, final Bounds bounds,
                                     final boolean force, final boolean packages) {
        json.append("{\"layout\":\"uml\",");
        if (force) {
            json.append("\"force\":true,");
        }
        if (force && packages) {
            json.append("\"packages\":true,");
        }
        json.append("\"title\":\"").append(escape(title)).append("\",")
                .append("\"canvas\":{\"width\":").append(num(bounds.width() + 2 * PADDING))
                .append(",\"height\":").append(num(bounds.height() + 2 * PADDING)).append("},");
    }

    /** Every box, in the order given. */
    private static void appendNodes(final StringBuilder json, final List<String> nodeIds,
                                    final Map<String, Box> boxes, final Function<String, String> nameOf,
                                    final boolean force, final boolean packages,
                                    final Function<String, NodeDetail> detailOf,
                                    final Origin origin) {
        json.append("\"nodes\":[");
        for (int i = 0; i < nodeIds.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendNode(json, nodeIds.get(i), boxes.get(nodeIds.get(i)), nameOf, force, packages,
                    detailOf, origin);
        }
        json.append("],");
    }

    /** One box: where it is, what it is called, and what the force flavour draws inside it. */
    private static void appendNode(final StringBuilder json, final String id, final Box box,
                                   final Function<String, String> nameOf, final boolean force,
                                   final boolean packages,
                                   final Function<String, NodeDetail> detailOf, final Origin origin) {
        json.append("{\"id\":\"").append(escape(id)).append('"')
                .append(",\"name\":\"").append(escape(nameOf.apply(id))).append('"')
                .append(",\"kind\":\"").append(packages ? PACKAGE_KIND : NODE_KIND).append('"')
                .append(",\"x\":").append(num(origin.x(box.x())))
                .append(",\"y\":").append(num(origin.y(box.y())))
                .append(",\"w\":").append(num(box.w()))
                .append(",\"h\":").append(num(box.h()));
        if (force) {
            appendDetail(json, detailOf == null ? NodeDetail.NONE : detailOf.apply(id));
        }
        json.append('}');
    }

    /** Every connector, in the order given. */
    private static void appendLinks(final StringBuilder json, final List<Link> links, final boolean force,
                                    final Origin origin) {
        json.append("\"links\":[");
        for (int i = 0; i < links.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendLink(json, links.get(i), force, origin);
        }
        json.append("],");
    }

    /**
     * One connector: its two ends, its kind, its label and its arrowhead — plus, on the static flavour, the
     * route it was drawn along.
     *
     * <p>{@code members} is written only when the connector has any, so a connector that stands for nothing
     * beyond itself — every one but the sub-domain overview's — keeps the JSON it always had.  When it is
     * there it is what the line's <em>label</em> stands for, one line each: the overview's label is a count,
     * and these are the collaborations it counts.</p>
     */
    private static void appendLink(final StringBuilder json, final Link link, final boolean force,
                                   final Origin origin) {
        json.append("{\"source\":\"").append(escape(link.source())).append('"')
                .append(",\"target\":\"").append(escape(link.target())).append('"')
                .append(",\"kind\":\"").append(link.kind()).append('"')
                .append(",\"label\":\"").append(escape(link.label())).append('"')
                .append(",\"arrow\":").append(link.arrow());
        if (!link.members().isEmpty()) {
            json.append(",\"members\":");
            appendStrings(json, link.members());
        }
        if (!force) {
            json.append(",\"points\":");
            appendPoints(json, link.points(), origin);
        }
        json.append('}');
    }

    /** A connector's route, as a JSON array of {@code [x,y]} pairs — the static flavour's own geometry. */
    private static void appendPoints(final StringBuilder json, final List<Pt> points, final Origin origin) {
        json.append('[');
        for (int i = 0; i < points.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            final Pt point = points.get(i);
            json.append('[').append(num(origin.x(point.x()))).append(',').append(num(origin.y(point.y())))
                    .append(']');
        }
        json.append(']');
    }

    /** One node's member compartments and archetype, appended inside its JSON object. */
    private static void appendDetail(final StringBuilder json, final NodeDetail detail) {
        json.append(",\"attributes\":");
        appendStrings(json, detail.attributes());
        json.append(",\"methods\":");
        appendStrings(json, detail.methods());
        if (detail.archetype() != null) {
            json.append(",\"archetype\":\"").append(escape(detail.archetype())).append('"');
        }
        if (detail.color() != null) {
            json.append(",\"color\":\"").append(escape(detail.color())).append('"');
        }
        // The DDD identity the class was classified as — the client draws it as a `<<stereotype>>` line
        // above the name.  Written only when the caller stated one, so a box with no classification (a
        // package, an export's own geometry) carries no such key and the client draws no line.
        if (detail.dddArchetype() != null) {
            json.append(",\"dddArchetype\":\"").append(escape(detail.dddArchetype())).append('"');
        }
        // The reviewer's semantic icon — the FontAwesome name (the client's tooltip) and the glyph's hex
        // codepoint (what it draws in the name compartment).  Written only when the caller stated both, so
        // a box with no icon carries no such keys and the client draws nothing.
        if (detail.iconName() != null && detail.iconGlyph() != null) {
            json.append(",\"iconName\":\"").append(escape(detail.iconName())).append('"')
                    .append(",\"iconGlyph\":\"").append(escape(detail.iconGlyph())).append('"');
        }
        if (detail.superclass()) {
            json.append(",\"superclass\":true");
        }
        // The row behind the box, when there is one — the client's click-through target.  Emitted as a
        // pair, the vocabulary the CRC diagrams already use, so one client rule covers both pictures.
        if (detail.candidateId() != null && detail.objectType() != null) {
            json.append(",\"objectType\":\"").append(escape(detail.objectType())).append('"')
                    .append(",\"candidateId\":").append(detail.candidateId());
        }
        // A package's contents, each line with the row it stands for — emitted only where there is one, so
        // a class box's JSON is untouched by it.  A line with no row behind it is written as its name
        // alone, and the client draws it inert.
        if (detail.contents() != null && !detail.contents().isEmpty()) {
            json.append(",\"contents\":[");
            boolean first = true;
            for (final ContentLine line : detail.contents()) {
                if (!first) {
                    json.append(',');
                }
                first = false;
                json.append(line.toJson());
            }
            json.append(']');
        }
        // Each operation line split into the pieces the client draws, so a method name and each argument
        // type can be their own link — emitted only where the caller split a line, so a box built from a
        // picture alone keeps its JSON (and the client draws `methods` as plain text).  The plain `methods`
        // strings are still written above, and are the concatenation of the pieces: the geometry and the
        // drawing read the same line.
        if (detail.methodSegments() != null && !detail.methodSegments().isEmpty()) {
            json.append(",\"methodSegments\":[");
            boolean firstLine = true;
            for (final UmlDiagramLayout.MethodLine line : detail.methodSegments()) {
                if (!firstLine) {
                    json.append(',');
                }
                firstLine = false;
                json.append('[');
                boolean firstPiece = true;
                for (final UmlDiagramLayout.MethodLine.Segment piece : line.segments()) {
                    if (!firstPiece) {
                        json.append(',');
                    }
                    firstPiece = false;
                    json.append("{\"text\":\"").append(escape(piece.text())).append('"');
                    if (piece.objectType() != null && piece.candidateId() != null) {
                        json.append(",\"objectType\":\"").append(escape(piece.objectType())).append('"')
                                .append(",\"candidateId\":").append(piece.candidateId());
                    }
                    json.append('}');
                }
                json.append(']');
            }
            json.append(']');
        }
    }

    /**
     * A JSON array of strings — the lists are never {@code null} ({@code Link#members} and
     * {@code UmlDiagramLayout.Node} both canonicalise theirs), so there is nothing to guard here.
     */
    private static void appendStrings(final StringBuilder json, final List<String> values) {
        json.append('[');
        boolean first = true;
        for (final String value : values) {
            if (!first) {
                json.append(',');
            }
            first = false;
            json.append('"').append(escape(value)).append('"');
        }
        json.append(']');
    }

    /**
     * The legend: the box and the two line kinds, then — on the force flavour — one row per archetype the
     * diagram actually draws.
     *
     * <p>On the overview the node row says <em>package</em> rather than <em>class</em>, and carries the
     * package symbol's blue: the row has to describe what is on screen, and a reader of the overview is
     * looking at sub-domains, not at classes.</p>
     */
    private static void appendLegend(final StringBuilder json, final List<String> nodeIds,
                                     final Function<String, NodeDetail> detailOf, final boolean force,
                                     final boolean packages) {
        final List<LegendEntry> entries = new ArrayList<>();
        entries.addAll(packages ? List.of(PACKAGE_LEGEND) : CLASS_LEGEND);
        entries.addAll(LINE_LEGEND);
        if (force && !packages) {
            entries.addAll(archetypesDrawn(nodeIds, detailOf));
        }
        json.append("\"legend\":[");
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(entries.get(i).toJson());
        }
        json.append(']');
    }

    /**
     * The legend row that opens a diagram's legend: the box itself, described as what the boxes actually
     * are — a class on every diagram but the overview, where they are sub-domains.
     *
     * <p>Each row carries the {@code kind} the client draws its swatch from, so the legend cannot drift
     * from what the drawing actually looks like; keeping the colours and the wording here, rather than in
     * the JSON-building code, is what makes that checkable at a glance.</p>
     */
    private static final List<LegendEntry> CLASS_LEGEND = List.of(
            new LegendEntry("node", "#3498DB", "Class", "a class box, where the model puts it"));

    /** The same row for the sub-domain overview, whose boxes are packages rather than classes. */
    private static final LegendEntry PACKAGE_LEGEND = new LegendEntry("node", "#3498DB", "Package",
            "a sub-domain, listing the classes that relate to another sub-domain");

    /**
     * The line kinds, which read the same in every UML diagram.
     *
     * <p>Every row is emitted whether or not the diagram draws that kind — the <b>client</b> drops the
     * ones no connector uses (see {@code appendUmlLegend}), which is what keeps the legend honest without
     * the writer having to scan the links, and it is why the static flavour's legend is not narrowed by
     * the fact that the export can only ever produce two of these.</p>
     */
    private static final List<LegendEntry> LINE_LEGEND = List.of(
            new LegendEntry("association", "#7f8c8d", "Association", "a plain line between two classes"),
            new LegendEntry("generalization", "#000000", "Generalization",
                    "the arrow points at the super-class (is-a)"),
            new LegendEntry("dependency", "#7f8c8d", "Dependency",
                    "a dashed line, pointed: one class uses another without owning it"),
            new LegendEntry("aggregation", "#7f8c8d", "Aggregation",
                    "a hollow diamond at the whole: the part can outlive it"),
            new LegendEntry("composition", "#7f8c8d", "Composition",
                    "a filled diamond at the whole: the part cannot outlive it"));

    /** The description every archetype row carries — the archetypes themselves are the model's own. */
    private static final String ARCHETYPE_DESCRIPTION = "a Coad/Lefebvre archetype, which colours the box";

    /**
     * One legend row per archetype the diagram actually draws, in first-appearance order — so the legend
     * can neither name an archetype no box uses nor omit one that is on screen, and its swatch colour is
     * the fill the boxes carry.
     */
    private static List<LegendEntry> archetypesDrawn(final List<String> nodeIds,
                                                     final Function<String, NodeDetail> detailOf) {
        final List<LegendEntry> entries = new ArrayList<>();
        if (detailOf == null) {
            return entries;
        }
        final Set<String> drawn = new LinkedHashSet<>();
        for (final String id : nodeIds) {
            final NodeDetail detail = detailOf.apply(id);
            if (detail != null && detail.archetype() != null && detail.color() != null
                    && drawn.add(detail.archetype())) {
                entries.add(new LegendEntry("archetype", detail.color(), detail.archetype(),
                        ARCHETYPE_DESCRIPTION));
            }
        }
        return entries;
    }

    /** Integral values print without a {@code .0} — the JSON is read by humans as well as by D3. */
    private static String num(final double value) {
        return value == Math.rint(value) && !Double.isInfinite(value)
                ? Long.toString((long) value)
                : Double.toString(value);
    }

    private static String escape(final String value) {
        return RdfJson.escape(value);
    }
}
