package domox.dom.rdf;

import domox.dom.rdf.geometry.Box;
import domox.dom.rdf.geometry.Bounds;
import domox.dom.rdf.geometry.Pt;
import domox.port.LayoutPort;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Lays out a class diagram that has <b>no geometry of its own</b>, and serialises it as the D3 payload
 * {@code d3-integration.mjs} draws — as a <b>force-simulated, draggable</b> graph whose boxes carry
 * their members.
 *
 * <p><b>Why this exists.</b>  {@link UmlLayoutDiagrams} reconstructs a picture from the geometry an
 * OntoUML export <em>stores</em> next to its model — the boxes come back exactly as the model's author
 * drew them.  A diagram <em>assembled</em> from the CRC candidates ({@code generate.ClassDiagram}) has
 * no such geometry: it is a list of class names and a list of relations, so it can only be rendered by
 * a tool that lays it out itself.  PlantUML is one such tool (the PDF path: Kroki → PDF → pdf.js); this
 * is the other.</p>
 *
 * <p><b>Two payload flavours, one client.</b>  The client branches on {@code "force":true}.  The
 * reconstruction's payload carries its own routed polylines and is drawn statically; this one carries a
 * <em>seed</em> rectangle per box and no routes at all, and the client runs a {@code d3-force}
 * simulation over them — so the reader can drag a box and the picture re-settles.  A route computed
 * here would be stale the moment the first tick ran, so the connectors are drawn as straight
 * centre-to-centre lines and the orthogonal router is not used at all: it remains the PDF's layout
 * engine, and its invariants ({@code UmlLayoutIntegrityTest},
 * {@code scripts/uml-diagram-report.py}) still hold over that path.</p>
 *
 * <p><b>What it does.</b>  A deterministic seed grid: the nodes are placed in a
 * {@code ceil(sqrt(n))}-column grid in the order given, and <em>a change of {@link Node#group()}
 * starts a new band</em> — one empty row apart — so a model's sub-domains read as separate blocks
 * rather than as one interleaved soup.  Inside a band a class is seeded <em>above</em> the classes that
 * inherit from it, in rows of inheritance depth, so a hierarchy reads top-down the way the PDF's own
 * layout draws it.  Each box is <b>as wide as the widest line it draws</b> — its class name, or an
 * attribute or a method with its parameters — and each column is as wide as the widest box in it, so
 * nothing has to be shrunk and no box reaches into the column beside it.  A box also draws the three
 * compartments the PDF has always drawn and the D3 picture used to omit — the name, the class's approved
 * attributes and its responsibilities — with a separator under the name and one between the two member
 * compartments, whether or not a compartment holds anything.  Each node also carries its Coad/Lefebvre
 * archetype ({@code ClassType}), which colours the box.</p>
 *
 * <p><b>A grid, or an engine — whichever the caller has.</b>  The grid above is a deterministic
 * <em>seed</em>, and it is the fallback.  Where a {@link LayoutPort} is supplied, the boxes' centres come
 * from a force-directed graph-layout engine instead ({@link #placeWithEngine}): the grid packs
 * collaborators into neighbouring columns but knows nothing about the graph's shape, so a connector that
 * leaves its sub-domain band keeps whatever length the grid gave it and crosses whatever lies between,
 * while the engine places connected boxes near one another and so shortens the connectors and removes the
 * crossings.  The engine is handed the rectangles this class already measured and returns only centres, so
 * the two cannot disagree about how big a box is; and every failure of it — absent, throwing, placing
 * fewer than every box — falls back to the grid rather than to a broken page.</p>
 *
 * <p><b>Measured — on the real model.</b>  The whole-model diagram of the 995-class Pet Shop model
 * (206 drawn boxes, 162 connectors) was read over the RestfulObjects API from a running instance, once
 * with the engine wired in and once with it disabled, and replayed offline: connector length is centre to
 * centre in model units, a crossing is two connectors that properly intersect and share no endpoint, and
 * the canvas is the drawing's bounding box.</p>
 *
 * <pre>
 *   seed   canvas         mean   median  &gt;1000 units  crossings  overlapping boxes
 *   grid   4185 x 4872    1899   1624    111          1520       0
 *   engine 3682 x 3189     373    401      0             5       0
 * </pre>
 *
 * <p>So the engine shortens the average connector about fivefold, removes <b>every</b> connector longer
 * than 1000 units, and takes the crossings from 1520 to 5 — while making the drawing 43% smaller in area.
 * It does that without putting a single box on top of another, because it is asked for
 * {@code overlap=prism} with the sizes it was handed.  The client's {@code d3-force} simulation then
 * relaxes that seed rather than dissolving it, so this is what the reader sees.</p>
 *
 * <p>The same comparison over a synthetic 206-box model of the same shape — nine contiguous sub-domains,
 * one intra-sub-domain collaborator per class plus a handful of cross-sub-domain edges — reproduces the
 * result (grid 1258 mean / 536 crossings, engine 149 / 6), and is reproducible on any host: it is
 * {@code domox-adapter}'s opt-in {@code LayoutBenchmark}, which is how a change to this path should be
 * re-measured.</p>
 *
 * <p><b>Determinism is the caller's job, and that is deliberate.</b>  This class does not sort: the
 * order of {@code nodes} is the reading order of the grid.  The caller therefore sorts, and the
 * <em>seed</em> is reproducible from the model alone — which is what lets an offline guardrail compare
 * a payload with the previous one.  The client's simulation is seeded from it, so the settled picture
 * is reproducible too, up to the drag a reader applies by hand.</p>
 *
 * <p><b>Total, never throwing.</b>  An empty model, a null title, a duplicate node id and an edge whose
 * endpoint is not drawn are all tolerated: the first yields an empty (tiny) canvas, a duplicate id is
 * <em>one</em> box — which is what PlantUML does with two classes of the same name — and an edge to a
 * class that is not in the diagram is dropped rather than drawn into empty space (the same rule
 * {@code ClassDiagram} applies to a sub-domain boundary).  A diagram action must not fail because the
 * model is thin.</p>
 *
 * <p><b>Not a Causeway service.</b>  A pure static function of its arguments, like
 * {@code ModelContent}: it has no injected collaborators, so there is nothing for the metamodel to
 * introspect and nothing for a test to wire up.</p>
 */
public final class UmlDiagramLayout {

    /**
     * Drawn when there is no graph to lay out (a detached view model, or a model with no included class): a
     * well-formed but empty payload, so the panel renders an empty canvas rather than failing on a
     * {@code null}.
     *
     * <p>Flavour-neutral on purpose — it carries neither {@code force} nor a canvas — so every view model
     * that falls back to it shares the one literal rather than repeating it.</p>
     */
    public static final String EMPTY_GRAPH = "{\"layout\":\"uml\",\"nodes\":[],\"links\":[],\"legend\":[]}";

    /** The link kinds the client picks its stroke colour, dash and arrowhead from (see {@link Link}). */
    public static final String ASSOCIATION = Link.ASSOCIATION;

    /** @see #ASSOCIATION */
    public static final String GENERALIZATION = Link.GENERALIZATION;

    /** A dashed line — {@code AssociationType#DEPENDENCY}, drawn apart from a plain association. */
    public static final String DEPENDENCY = Link.DEPENDENCY;

    /** A hollow diamond at the whole — {@code AssociationType#AGGREGATION}. */
    public static final String AGGREGATION = Link.AGGREGATION;

    /** The same diamond filled — {@code AssociationType#COMPOSITION}. */
    public static final String COMPOSITION = Link.COMPOSITION;

    /**
     * A box's <b>minimum</b> width, in model units — wide enough for a ~22-character class name.  A box is
     * built wider than this when one of its lines needs the room: see {@link #widths}.
     */
    private static final double BOX_W = 180;

    /**
     * A box's minimum height, in model units: the client draws the label and the two compartment separators
     * inside it, and a box with members is taller — see {@link #heightOf}.  It is also what a class with no
     * members at all gets, because three empty compartments need less room than this.
     */
    private static final double BOX_H = 40;

    /** The name compartment's height: the client separates it 20 units down, as it always has. */
    private static final double NAME_H = 20;

    /**
     * The extra height a box's <b>DDD stereotype</b> row adds to the name compartment — the
     * {@code <<Entity>>} line the client draws above the class name (see {@link Node#dddArchetype()}).
     * A box with no stereotype keeps the plain {@link #NAME_H}, so a picture of classes the model never
     * classified is exactly the picture it always was.
     */
    private static final double STEREOTYPE_H = 12;

    /** Between a compartment's separator and its first member line, and before each later compartment. */
    private static final double COMPARTMENT_PAD = 8;

    /** One member line, at the member font size the client draws. */
    private static final double MEMBER_LINE_H = 12;

    /** Kept clear between two columns: a visible channel, so two boxes never read as one. */
    private static final double COLUMN_GAP = 72;

    /** Kept clear between two rows, so the seed leaves the client's simulation room to breathe. */
    private static final double ROW_GAP = 80;

    private UmlDiagramLayout() {
    }

    /**
     * One box: the id the links refer to, the label it draws, the band it belongs to, and — for the D3
     * picture, which draws them — the members it carries and the archetype that colours it.
     *
     * <p>{@code attributes} / {@code methods} are the export's own rendering of the approved members
     * ({@code name: type}, {@code name(params): ret}), one line each, and may be empty.  {@code archetype}
     * is the Coad archetype's display name and {@code color} its CSS colour, or both {@code null} for a box
     * with no archetype (the sub-domain overview, which is a picture of the model's shape rather than of
     * its classes).</p>
     *
     * <p><b>{@code dddArchetype} — the stereotype above the name.</b>  The DDD identity the class was
     * classified as ({@code Entity}, {@code Value Object}, {@code Service}) is drawn as a
     * {@code <<stereotype>>} line above the class name, so the reader can tell an entity from a value
     * object at a glance — a distinction the Coad colouring does not carry.  It is {@code null} on a box
     * with no classification (a package, or the reconstruction of an export's own geometry), and the client
     * then draws no such line; a box that carries one is {@link #STEREOTYPE_H} taller, which
     * {@link #heightOf} accounts for.</p>
     *
     * <p><b>A package reuses {@code attributes}.</b>  On the overview each node is a sub-domain, drawn as a
     * package symbol, and its {@code attributes} are the classes of that sub-domain that relate to a class
     * outside it (see {@code ClassDiagram#graphOverview}).  There is no separate field for them: a package's
     * contents occupy the same place in the box the server sizes as a class's members do, so the geometry
     * needs no special case — only the client's drawing differs.  Those same lines are listed again in
     * {@code contents}, each with the class row it stands for — which is what makes a content line a link
     * (see {@link Content}).</p>
     *
     * <p><b>{@code objectType} / {@code candidateId} — the row behind the box.</b>  A box that stands for a
     * domain row states which one, and the client makes the box a click-through to that row's page
     * ({@code /wicket/object/<objectType>:<id>}).  The pair is the vocabulary the CRC diagrams already use
     * ({@code CandidateD3Graph}), so both pictures are handled by one rule on the client; {@code objectType}
     * is the <em>Causeway</em> object type — read back from {@code @Named} by
     * {@code Candidate#getObjectType()}, never derived from the class name, or the URL would name a type
     * the framework does not know.  <b>The two are set together or not at all</b>: a box with no row behind
     * it (the sub-domain overview's packages, the reconstruction of an export's own geometry) leaves both
     * {@code null} and stays inert.</p>
     *
     * <p><b>{@code iconName} / {@code iconGlyph} — the reviewer's semantic icon.</b>  A class a reviewer
     * tagged with a {@code ClassIcon} draws that icon in its name compartment.  The pair travels together,
     * like {@code objectType} / {@code candidateId}: {@code iconName} is the FontAwesome name (the
     * vocabulary token, e.g. {@code "user-tie"}, which the client hangs on the glyph as a tooltip) and
     * {@code iconGlyph} is the glyph's hex codepoint (e.g. {@code "f508"}, what the client actually draws).
     * Both are {@code null} on a box with no icon — every package, and every export reconstruction — and the
     * client then draws nothing.  The icon rides <em>inside</em> the existing name compartment, so it costs
     * no extra height: {@link #heightOf} and {@link #nameHeight} are deliberately unchanged.</p>
     *
     * <p><b>{@code methodSegments} — an operation line, split so its parts can be links.</b>  A method name
     * and each argument type are references to a domain row, so the picture makes each one its own
     * click-through — which a single string could not be.  Every entry is one operation
     * ({@link MethodLine}), in the same order and with the same text as {@link #methods()}, so the geometry
     * (which reads the plain strings) and the drawing (which reads the pieces) cannot disagree: the pieces
     * concatenate to the line the export renders ({@link MethodLine#text()}).  Empty on a box with no
     * operations, and on every box built from a picture alone (the sub-domain overview, an export
     * reconstruction), where the client falls back to drawing {@link #methods()} as plain text.</p>
     */
    public record Node(String id, String name, String group,
                       List<String> attributes, List<String> methods,
                       String archetype, String color, String dddArchetype,
                       Long candidateId, String objectType,
                       List<Content> contents,
                       String iconName, String iconGlyph,
                       List<MethodLine> methodSegments) {

        /**
         * One line of a package's <b>contents</b>: the class name the body draws, and the class row that
         * name stands for.
         *
         * <p>A class box <em>is</em> one row, and states it once with {@code objectType} /
         * {@code candidateId}.  A package is a <em>list</em> of rows, so every line has to state its own:
         * a reader who clicks {@code Order} inside the Inventory package means that class, not the
         * sub-domain it happens to sit in — which is why a package itself carries no pair at all.</p>
         *
         * <p>{@code objectType} / {@code candidateId} are set together or not at all, exactly as on a box:
         * a line whose row is unknown (a package built from a picture alone) leaves both {@code null} and
         * the client draws it inert rather than linking to half an address.</p>
         */
        public record Content(String name, String objectType, Long candidateId) {
        }

        /**
         * <b>No list is ever null.</b>  {@code attributes}, {@code methods} and {@code contents} take a
         * missing list as none, in one place — the same policy {@link Link} applies to {@code members} — so
         * nothing downstream has to guard: the box height, the width it is built to and the JSON writer all
         * read a list, and a caller with nothing to list says so by passing nothing.
         */
        public Node {
            attributes = attributes == null ? List.of() : attributes;
            methods = methods == null ? List.of() : methods;
            contents = contents == null ? List.of() : contents;
            methodSegments = methodSegments == null ? List.of() : methodSegments;
        }

        /** A box with no members, no archetype, no row behind it and no contents — a class drawn empty. */
        public Node(final String id, final String name, final String group) {
            this(id, name, group, List.of(), List.of(), null, null, null, null, null, List.of(),
                    null, null, List.of());
        }

        /** The same, for a box that draws members but stands for no row — a caller with only a picture. */
        public Node(final String id, final String name, final String group,
                    final List<String> attributes, final List<String> methods,
                    final String archetype, final String color) {
            this(id, name, group, attributes, methods, archetype, color, null, null, null, List.of(),
                    null, null, List.of());
        }

        /** The same, for a box that stands for a row but lists no contents — a class box. */
        public Node(final String id, final String name, final String group,
                    final List<String> attributes, final List<String> methods,
                    final String archetype, final String color,
                    final Long candidateId, final String objectType) {
            this(id, name, group, attributes, methods, archetype, color, null, candidateId, objectType,
                    List.of(), null, null, List.of());
        }

        /**
         * A <b>class box</b> of an assembled diagram: its members, its Coad archetype and colour, the DDD
         * stereotype drawn above its name, and the row it stands for — with no reviewer-assigned icon.
         */
        public Node(final String id, final String name, final String group,
                    final List<String> attributes, final List<String> methods,
                    final String archetype, final String color, final String dddArchetype,
                    final Long candidateId, final String objectType) {
            this(id, name, group, attributes, methods, archetype, color, dddArchetype, candidateId,
                    objectType, List.of(), null, null, List.of());
        }

        /**
         * A class box that <em>also</em> carries the reviewer's semantic icon — the name/glyph pair the
         * client draws in the name compartment.  Pass {@code null} for both to draw none.
         */
        public Node(final String id, final String name, final String group,
                    final List<String> attributes, final List<String> methods,
                    final String archetype, final String color, final String dddArchetype,
                    final Long candidateId, final String objectType,
                    final String iconName, final String iconGlyph) {
            this(id, name, group, attributes, methods, archetype, color, dddArchetype, candidateId,
                    objectType, List.of(), iconName, iconGlyph, List.of());
        }

        /**
         * A class box that <em>also</em> splits its operation lines into linkable pieces — the pieces the
         * client draws so a method name and each argument type can be their own click-through.  A box that
         * lists no contents (every class box) is built through this one.
         */
        public Node(final String id, final String name, final String group,
                    final List<String> attributes, final List<String> methods,
                    final String archetype, final String color, final String dddArchetype,
                    final Long candidateId, final String objectType,
                    final String iconName, final String iconGlyph,
                    final List<MethodLine> methodSegments) {
            this(id, name, group, attributes, methods, archetype, color, dddArchetype, candidateId,
                    objectType, List.of(), iconName, iconGlyph, methodSegments);
        }
    }

    /**
     * One operation line of a class box, <b>split into the pieces the picture draws</b> — so a method name
     * and each argument type can be their own link, which a single string could not be.
     *
     * <p>{@link #text()} is the whole line as the export renders it ({@code name(params): ret}), and it is
     * exactly the concatenation of the pieces: the geometry reads the plain string
     * ({@code Node#methods()}), the client draws the pieces, and the two therefore cannot disagree about
     * what a line says.  A caller that has only the string (every box built from a picture alone) passes no
     * {@code MethodLine} at all and the client falls back to drawing {@code Node#methods()} as plain text.</p>
     */
    public record MethodLine(List<Segment> segments) {

        /** No list is ever null — the same policy {@link Node} applies to its own lists. */
        public MethodLine {
            segments = segments == null ? List.of() : segments;
        }

        /** The whole line, as the export renders it — the concatenation of the pieces, in order. */
        public String text() {
            final StringBuilder text = new StringBuilder();
            for (final Segment segment : segments) {
                text.append(segment.text() == null ? "" : segment.text());
            }
            return text.toString();
        }

        /**
         * One piece of an operation line: its own text, and — when it names a domain row the picture can
         * open — that row's Causeway object type and id.
         *
         * <p>A piece with no row behind it (the punctuation, a parameter's own name, an argument type that
         * names no class in the diagram) leaves both {@code null} and the client draws it inert.  The two
         * travel together, exactly as on a box and a package content line: a piece with half an address
         * would link nowhere.</p>
         */
        public record Segment(String text, String objectType, Long candidateId) {

            /** A piece that links nowhere — punctuation, a parameter's own name, an unresolved type. */
            public Segment(final String text) {
                this(text, null, null);
            }
        }
    }

    /**
     * One connector, before it is drawn.
     *
     * <p>{@code source} / {@code target} are read the way {@link Link} reads them: for a
     * {@link #GENERALIZATION} the <em>source is the super-class</em> — the arrow points at it.  A CRC
     * {@code CollaboratorCdd} states the opposite (its source is the sub-class), so the caller swaps the
     * ends when it maps one.</p>
     *
     * <p>{@code members} is what the connector stands for, one line each, and is empty for every edge but
     * the sub-domain overview's: there one edge aggregates many collaborations and its label is only the
     * count of them, so the collaborations themselves are carried along for the reader to open.</p>
     */
    public record Edge(String source, String target, String kind, String label, List<String> members) {

        /**
         * An edge with no separate list of members — every edge but the sub-domain overview's, whose count
         * is explained by the collaborations it stands for.
         */
        public Edge(final String source, final String target, final String kind, final String label) {
            this(source, target, kind, label, List.of());
        }
    }

    /**
     * Lays the diagram out and serialises it as the force-simulated D3 payload.
     *
     * @param title the diagram's display name, drawn as the title; blank is tolerated
     * @param nodes the boxes, in reading order (a change of {@code group} starts a new band)
     * @param edges the connectors, in the order they should be emitted
     * @return the {@code {"layout":"uml","force":true,…}} JSON the client simulates
     */
    public static String render(final String title, final List<Node> nodes, final List<Edge> edges) {
        return render(title, nodes, edges, false, null);
    }

    /**
     * The same, with each node drawn as a UML <b>package</b> rather than as a class box when {@code
     * packages} is set — the sub-domain overview, where a node <em>is</em> a sub-domain and its members are
     * the classes of that sub-domain that relate to a class outside it.
     *
     * <p>Nothing about the geometry changes: the seed grid, the bands and the box sizes are the same, and
     * the client swaps only what it draws inside each rectangle.  That is deliberate — the two flavours
     * must stay one code path, or the overview would drift away from the per-sub-domain diagrams it sits
     * beside.</p>
     *
     * @param packages whether the nodes are sub-domains to be drawn as packages
     */
    public static String render(final String title, final List<Node> nodes, final List<Edge> edges,
                                final boolean packages) {
        return render(title, nodes, edges, packages, null);
    }

    /**
     * The same, with the <b>seed</b> computed by a graph-layout engine when one is supplied — the
     * assembled diagrams' answer to "where do the boxes go", which is the one question the model itself
     * cannot answer (it has no stored geometry; see the class comment).
     *
     * <p><b>Why an engine at all, and why optional.</b>  The grid below is a <em>deterministic</em> seed,
     * not a good one: it packs collaborators into neighbouring columns
     * ({@code ClassDiagram#orderByConnectivity}) and stacks a hierarchy top-down, but it knows nothing
     * about the graph's overall shape, so an edge that leaves its sub-domain band keeps whatever length
     * the grid gave it and crosses whatever sits between.  A force-directed engine (<code>sfdp</code>,
     * behind {@link LayoutPort}) minimises exactly that — edge length first, and crossings follow from it
     * — and it does so in one deterministic pass, offline.</p>
     *
     * <p><b>Total, never throwing.</b>  A layout is a decoration: a {@code null} port, a port that throws,
     * a port that places no box or only some of them all read the same way — the grid is used instead, and
     * the picture is the one this class has always drawn.  That is why the port is a parameter rather than
     * a field: a caller with no engine wired in (a unit test, an offline guardrail) gets the grid by
     * saying nothing.</p>
     *
     * @param packages   whether the nodes are sub-domains to be drawn as packages
     * @param layoutPort the engine to seed the boxes with, or {@code null} to seed them with the grid
     */
    public static String render(final String title, final List<Node> nodes, final List<Edge> edges,
                                final boolean packages, final LayoutPort layoutPort) {
        final Function<String, String> nameOf = nameOf(nodes);
        // Each box is built to fit its content, so nothing has to be widened afterwards — a box widened
        // after it was placed would overhang its neighbours, and the client's collision force sizes itself
        // from the rectangle it is handed.
        final Map<String, Box> boxes = place(nodes, edges, nameOf, layoutPort);
        final List<Link> links = linksOf(edges, boxes.keySet());

        // A box the is-a arrows point at draws its name in italics, so the client has to be told which ones
        // they are.  The picture decides it, not the model: a class nothing inherits from is not a
        // super-class in *this* diagram, however it may be used elsewhere.
        final Set<String> superclasses = superclassesOf(links);
        final Function<String, DiagramJsonWriter.NodeDetail> details = detailOf(nodes);

        return DiagramJsonWriter.write(title == null ? "" : title, Bounds.of(boxes.values()),
                nodeIdsOf(boxes, nameOf), boxes, nameOf, links, true, packages,
                id -> markIfSuperclass(details.apply(id), superclasses.contains(id)));
    }

    /**
     * The connectors to draw: one per edge whose <em>two ends are both drawn here</em>, in the order given.
     *
     * <p>Straight centre-to-centre connectors, so no points at all: the client's simulation moves the boxes,
     * and a route drawn here would be stale the moment the first tick ran.  Every generalization carries its
     * own arrowhead — with no trunk for them to merge into there is nothing to share one between, so
     * {@code arrow} is simply "is this an is-a edge".</p>
     */
    private static List<Link> linksOf(final List<Edge> edges, final Set<String> drawnIds) {
        final List<Link> links = new ArrayList<>();
        for (final Edge edge : edges) {
            // An endpoint the diagram does not draw would leave the connector a line into empty space.
            if (edge == null || !drawnIds.contains(edge.source()) || !drawnIds.contains(edge.target())) {
                continue;
            }
            final String kind = edge.kind() == null ? ASSOCIATION : edge.kind();
            // A missing member list needs no guard here: `Link` takes one as none (see Link#members).
            links.add(new Link(edge.source(), edge.target(), kind,
                    edge.label() == null ? "" : edge.label(), List.of(), GENERALIZATION.equals(kind),
                    edge.members()));
        }
        return links;
    }

    /**
     * The boxes in the order the client draws them — by label, so a box's z-order, and the order a reader
     * scans them in, are independent of the order the model happened to list its classes.
     */
    private static List<String> nodeIdsOf(final Map<String, Box> boxes, final Function<String, String> nameOf) {
        final List<String> nodeIds = new ArrayList<>(boxes.keySet());
        nodeIds.sort(Comparator.comparing(nameOf).thenComparing(id -> id));
        return nodeIds;
    }

    /** A box's members and archetype, marked as a super-class when the is-a arrows point at it. */
    private static DiagramJsonWriter.NodeDetail markIfSuperclass(
            final DiagramJsonWriter.NodeDetail detail, final boolean superclass) {
        return superclass ? detail.asSuperclass() : detail;
    }

    /**
     * The ids the is-a arrows point at — the boxes whose names are drawn in italics.
     *
     * <p>A {@link Link} states a generalization the way its arrow reads: its {@code source} is the
     * super-class, which is also the end the arrowhead is drawn on (see {@link Edge}).  So the set is read
     * off the links, and a diagram with no inheritance in it has an empty one.</p>
     */
    private static Set<String> superclassesOf(final List<Link> links) {
        final Set<String> superclasses = new LinkedHashSet<>();
        for (final Link link : links) {
            if (GENERALIZATION.equals(link.kind())) {
                superclasses.add(link.source());
            }
        }
        return superclasses;
    }

    // -- the grid --------------------------------------------------------------

    /**
     * Places the boxes on a {@code ceil(sqrt(n))}-column grid, in the order given, sizing each column to
     * the widest box that lands in it and <b>starting a new band — one empty row below the previous one —
     * whenever the group changes</b>.
     *
     * <p><b>A column is as wide as the widest box in it</b>, because a box is built to fit its widest line
     * (see {@link #widths}): a responsibility can carry six parameters, so one box may be several times the
     * base width, and a fixed step would either overlap the column beside it or leave every other column
     * mostly empty.</p>
     *
     * <p><b>Inside a band, a class sits above the classes that inherit from it</b> when it can: the band is
     * filled in rows of inheritance depth (see {@link #depthsOf}), so a super-class and its sub-classes read
     * top-down the way the PDF's own layout draws them.  A band with no is-a edge in it — and one whose
     * is-a edges run in a circle, where there is no "above" to draw — is a single row, which is the plain
     * grid this has always been.</p>
     *
     * <p>A square-ish grid is what keeps a large model's picture usable: 970 classes come out 32 columns
     * by 31 rows rather than one 4000-unit-wide strip, so the canvas the client fits into the cell keeps
     * a workable aspect ratio.  The band break is what makes a sub-domain <em>visible</em>: without it a
     * model whose classes are grouped by sub-domain would interleave them row by row.</p>
     *
     * <p>The rectangles are a <b>seed</b>, not a finished picture: the client's simulation moves every box
     * from here.  They still matter — the forces are anchored to them, so a model's sub-domains stay in
     * the places the grid put them — which is why the row height is the tallest box <em>in that row</em>
     * rather than a constant: a box with members is several times the height of one without, and a fixed
     * step would seed them overlapping.</p>
     *
     * <p>One band at a time is filled by {@link Band}, which is where the inheritance layering lives; this
     * method owns the pen that carries {@code y} from one band to the next.</p>
     *
     * <p><b>The engine comes first, the grid is the fallback.</b>  When a {@link LayoutPort} is supplied
     * it is asked for the boxes' centres ({@link #placeWithEngine}) and the grid is not run at all — the
     * engine's own geometry is the seed, and this class only states the size of each box.  A port that is
     * absent, that throws, or that places fewer than every box yields {@code null} and the grid below is
     * used, so the picture degrades rather than disappears.</p>
     */
    private static Map<String, Box> place(final List<Node> nodes, final List<Edge> edges,
                                          final Function<String, String> nameOf,
                                          final LayoutPort layoutPort) {
        final Map<String, Double> widths = widths(nodes, nameOf);
        final Map<String, Box> placedByEngine = placeWithEngine(nodes, edges, widths, layoutPort);
        if (placedByEngine != null) {
            return placedByEngine;
        }
        final int columns = columnsFor(distinctIds(nodes).size());
        final Map<String, Slot> slots = new LinkedHashMap<>();
        double y = 0;
        boolean first = true;
        for (final List<Node> band : bands(nodes)) {
            if (!first) {
                y += BOX_H + ROW_GAP;           // one empty row, so the bands read apart
            }
            first = false;
            y = new Band(band, edges, columns).fill(widths, y, slots);
        }
        final double[] offsets = columnOffsets(slots, columns);
        final Map<String, Box> boxes = new LinkedHashMap<>();
        for (final Map.Entry<String, Slot> entry : slots.entrySet()) {
            final Slot slot = entry.getValue();
            boxes.put(entry.getKey(), new Box(offsets[slot.column()], slot.y(), slot.width(), slot.height()));
        }
        return boxes;
    }

    /**
     * The boxes as a graph-layout engine places them, or {@code null} when there is no engine to ask or
     * its answer cannot be used.
     *
     * <p><b>The caller measures, the engine only places.</b>  The engine is handed each box's id and the
     * rectangle this class already sized for it (see {@link #widths}, {@link #heightOf}) and returns each
     * box's <em>centre</em>, so the picture keeps one authority for its geometry: a box drawn to fit its
     * content is drawn to the same size wherever it lands.</p>
     *
     * <p><b>All or nothing.</b>  A partial answer is discarded rather than mixed with the grid: a diagram
     * half-placed by the engine and half by this class reads as a mistake, not as a fallback.  So is an
     * engine that throws — a layout is a decoration, and a missing binary must not become a broken
     * page (see {@link LayoutPort}'s own contract).</p>
     *
     * <p>The graph is built from the <em>drawn</em> boxes only: a duplicate id is one box, and an edge
     * whose two ends are not both drawn is dropped, exactly as {@link #linksOf} drops it — an engine told
     * about a box nobody draws would lay the diagram out around it.</p>
     */
    private static Map<String, Box> placeWithEngine(final List<Node> nodes, final List<Edge> edges,
                                                    final Map<String, Double> widths,
                                                    final LayoutPort layoutPort) {
        if (layoutPort == null) {
            return null;
        }
        final Map<String, Node> byId = new LinkedHashMap<>();
        for (final Node node : nodes) {
            if (identified(node)) {
                byId.putIfAbsent(node.id(), node);
            }
        }
        if (byId.isEmpty()) {
            return null;
        }

        final List<LayoutPort.Node> engineNodes = new ArrayList<>(byId.size());
        for (final Map.Entry<String, Node> box : byId.entrySet()) {
            engineNodes.add(new LayoutPort.Node(box.getKey(), widths.get(box.getKey()),
                    heightOf(box.getValue())));
        }
        final List<LayoutPort.Edge> engineEdges = new ArrayList<>();
        for (final Edge edge : edges) {
            if (edge != null && !Objects.equals(edge.source(), edge.target())
                    && byId.containsKey(edge.source()) && byId.containsKey(edge.target())) {
                engineEdges.add(new LayoutPort.Edge(edge.source(), edge.target()));
            }
        }

        final Map<String, Pt> centres;
        try {
            centres = layoutPort.layout(new LayoutPort.Graph(engineNodes, engineEdges));
        } catch (final RuntimeException ex) {
            return null;                            // the engine failed: the grid is the answer
        }
        if (centres == null) {
            return null;
        }

        final Map<String, Box> boxes = new LinkedHashMap<>();
        for (final Map.Entry<String, Node> box : byId.entrySet()) {
            final Pt centre = centres.get(box.getKey());
            if (centre == null) {
                return null;                        // fewer than every box: the grid is the answer
            }
            final double width = widths.get(box.getKey());
            final double height = heightOf(box.getValue());
            boxes.put(box.getKey(),
                    new Box(centre.x() - width / 2, centre.y() - height / 2, width, height));
        }
        return boxes;
    }

    /**
     * One box's place on the grid, before the columns are given their widths: the column it landed in, its
     * top edge, and the size {@link #widths} and {@link #heightOf} gave it.
     */
    private record Slot(int column, double y, double width, double height) {
    }

    /**
     * The left edge of every column: as wide as the widest box that lands in it, plus {@link #COLUMN_GAP},
     * so a box built to fit its content never reaches into the column beside it.
     */
    private static double[] columnOffsets(final Map<String, Slot> slots, final int columns) {
        final double[] width = new double[columns];
        for (final Slot slot : slots.values()) {
            width[slot.column()] = Math.max(width[slot.column()], slot.width());
        }
        final double[] offsets = new double[columns];
        for (int column = 1; column < columns; column++) {
            offsets[column] = offsets[column - 1] + width[column - 1] + COLUMN_GAP;
        }
        return offsets;
    }

    /**
     * The bands, in the order given: a maximal run of one group is a band, and an id that has already been
     * seen is dropped — the same id twice is <em>one</em> box, as PlantUML draws two classes of the same
     * name.
     */
    private static List<List<Node>> bands(final List<Node> nodes) {
        final List<List<Node>> bands = new ArrayList<>();
        final Set<String> seen = new LinkedHashSet<>();
        String group = null;
        for (final Node node : nodes) {
            if (!identified(node) || !seen.add(node.id())) {
                continue;
            }
            final String actual = node.group() == null ? "" : node.group();
            if (bands.isEmpty() || !actual.equals(group)) {
                bands.add(new ArrayList<>());
                group = actual;
            }
            bands.getLast().add(node);
        }
        return bands;
    }

    /**
     * One band, as it is laid out: its boxes, their inheritance depths within it, the super-classes among
     * them, and the columns taken so far.
     *
     * <p>Five things decide where a box goes — the depth of the row it belongs to, its super-classes, the
     * column each box has already taken, the columns taken in the row being filled, and how many columns
     * there are — and they travel together through every decision.  One object rather than five arguments
     * threaded through two methods; it is also what remembers a box's column, which is what puts a
     * sub-class directly under its super-class.</p>
     *
     * <p>A band is a sub-domain and is filled on its own: only the is-a edges with <em>both</em> ends in it
     * can order its rows (see {@link #depthsOf}).</p>
     */
    private static final class Band {

        /** The band's boxes, in the order given — the order the grid fills them in. */
        private final List<Node> nodes;

        /** Each box's inheritance depth in this band. */
        private final Map<String, Integer> depth;

        /** Each box's super-classes <em>within this band</em>, keyed by the sub-class. */
        private final Map<String, List<String>> supers;

        /** The column each box was placed in, so a sub-class can follow its super-class. */
        private final Map<String, Integer> columnOf = new LinkedHashMap<>();

        /** The grid's column count — a row holds this many boxes and then wraps. */
        private final int columns;

        Band(final List<Node> nodes, final List<Edge> edges, final int columns) {
            this.nodes = nodes;
            this.depth = depthsOf(nodes, edges);
            this.supers = supersInBand(nodes, edges);
            this.columns = columns;
        }

        /**
         * Fills the band's rows into {@code slots}, starting at {@code y0}, and returns the top edge below
         * the band.
         *
         * <p>Depth 0 is the band's first row — the classes that nothing else in the band is a sub-class of —
         * then the classes one below those, and so on, so a super-class is seeded <em>above</em> the classes
         * that inherit from it.  A row holds {@code columns} boxes and then wraps, and it is closed when the
         * depth's boxes run out, however much the wrap left it half-filled.</p>
         *
         * <p><b>A sub-class takes its super-class's column</b> (see {@link #columnFor}), so a hierarchy reads
         * top-down <em>in one column</em>: the is-a connector between the two boxes is then a short vertical
         * line inside that column, crossing nothing — where filling the row in the band's own order put the
         * sub-class wherever its index happened to fall, often several columns away, and the connector ran
         * diagonally across the boxes between them.</p>
         */
        double fill(final Map<String, Double> widths, final double y0, final Map<String, Slot> slots) {
            double y = y0;
            for (int at = 0; at <= deepest(); at++) {
                final Set<Integer> used = new LinkedHashSet<>();    // the columns taken in the row being filled
                double rowHeight = 0;
                for (final Node node : nodes) {
                    if (depth.get(node.id()) != at) {
                        continue;                   // it belongs to another row
                    }
                    int column = columnFor(node, used, at);
                    if (column < 0) {               // this row is full: wrap and start a fresh one
                        y += rowHeight + ROW_GAP;
                        rowHeight = 0;
                        used.clear();
                        column = columnFor(node, used, at);
                    }
                    final double height = heightOf(node);
                    slots.put(node.id(), new Slot(column, y, widths.get(node.id()), height));
                    columnOf.put(node.id(), column);
                    used.add(column);
                    rowHeight = Math.max(rowHeight, height);
                }
                y += rowHeight + ROW_GAP;           // close the row this depth ends in
            }
            return y;
        }

        /** The band's deepest row, so the caller can fill one row per depth. */
        private int deepest() {
            return depth.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        }

        /**
         * The column a box goes in: the column of a super-class that is <em>already placed in this band</em>
         * and whose column is still free in this row — which is what puts a sub-class directly under its
         * super-class — else the first free column, so the grid stays compact.
         *
         * <p>A super-class is always in a row above (the depth is the longest path from a root), so it is
         * placed before its sub-classes are, and a cycle — where there is no row above — has already been
         * flattened to one row by {@link #depthsOf}, leaving every box with no placed super-class.  The
         * choice is a pure function of the band and the columns taken so far, so the seed stays
         * reproducible.</p>
         *
         * @return the column, or {@code -1} when the row has no free one left, so the caller can wrap
         */
        private int columnFor(final Node node, final Set<Integer> used, final int at) {
            for (final String parent : supers.getOrDefault(node.id(), List.of())) {
                final Integer column = columnOf.get(parent);
                if (column != null && depth.getOrDefault(parent, at) < at && !used.contains(column)) {
                    return column;
                }
            }
            for (int column = 0; column < columns; column++) {
                if (!used.contains(column)) {
                    return column;
                }
            }
            return -1;
        }
    }

    /** Each box's super-classes <em>within its band</em>, keyed by the sub-class — see {@link #depthsOf}. */
    private static Map<String, List<String>> supersInBand(final List<Node> band, final List<Edge> edges) {
        final Set<String> ids = distinctIds(band);
        final Map<String, List<String>> supers = new LinkedHashMap<>();
        for (final Edge edge : isAEdgesIn(ids, edges)) {
            supers.computeIfAbsent(edge.target(), key -> new ArrayList<>()).add(edge.source());
        }
        return supers;
    }

    /** The is-a edges with <em>both</em> ends in this band — the only ones that can order its rows. */
    private static List<Edge> isAEdgesIn(final Set<String> ids, final List<Edge> edges) {
        final List<Edge> isA = new ArrayList<>();
        for (final Edge edge : edges) {
            if (edge != null && GENERALIZATION.equals(edge.kind())
                    && ids.contains(edge.source()) && ids.contains(edge.target())) {
                isA.add(edge);
            }
        }
        return isA;
    }

    /**
     * Each box's <b>inheritance depth</b> in its band: {@code 0} for a class that no other class in the band
     * inherits from, and one more than its deepest super-class otherwise.
     *
     * <p>Only the is-a edges with <em>both</em> ends drawn in this band count.  A band is a sub-domain and
     * is laid out on its own, so an edge that leaves it cannot say what is above what — and a sub-domain
     * diagram drops those edges anyway.</p>
     *
     * <p>The depth is the longest path from a root, found by relaxation: a round pushes every sub-class at
     * least one below each of its super-classes, and the round that moves nothing has the answer.  If a
     * round is <em>still</em> moving after one round per class, the is-a relation runs in a circle — a class
     * that is, transitively, its own super-class — and there is no "above" to draw, so every box in the band
     * goes back onto one row: the plain grid.  That is the "if possible" of the layering, and it is the only
     * thing a circle can sensibly produce.</p>
     */
    private static Map<String, Integer> depthsOf(final List<Node> band, final List<Edge> edges) {
        final Set<String> ids = distinctIds(band);
        final List<Edge> isA = isAEdgesIn(ids, edges);
        final Map<String, Integer> depth = new LinkedHashMap<>();
        for (final String id : ids) {
            depth.put(id, 0);
        }
        for (int round = 0; round < ids.size(); round++) {
            if (!relax(isA, depth)) {
                return depth;                   // settled: the longest path from a root
            }
        }
        for (final String id : ids) {
            depth.put(id, 0);                   // a circle: there is no above, so there is one row
        }
        return depth;
    }

    /**
     * One relaxation round: every sub-class at least one below each of its super-classes.
     *
     * @return whether any depth moved, so the caller can tell "settled" from "still going round in circles"
     */
    private static boolean relax(final List<Edge> isA, final Map<String, Integer> depth) {
        boolean moved = false;
        for (final Edge edge : isA) {
            final int below = depth.get(edge.source()) + 1;
            if (depth.get(edge.target()) < below) {
                depth.put(edge.target(), below);
                moved = true;
            }
        }
        return moved;
    }

    /**
     * How tall a box must be to hold its three compartments: the name, the attributes and the methods.
     *
     * <p>The name compartment is a fixed {@link #NAME_H}, because that is where the client draws its first
     * separator — plus {@link #STEREOTYPE_H} when the box draws a DDD stereotype above its name (see
     * {@link #nameHeight}).  A member compartment costs {@link #COMPARTMENT_PAD} plus {@link #MEMBER_LINE_H}
     * per line <b>whether or not it holds anything</b>: the client draws all three compartments and both
     * separators on every box — the classic UML class box, and what the PDF draws — so an empty compartment
     * still takes its padding.  A class with no members at all keeps the plain {@link #BOX_H} the picture has
     * always drawn, because the minimum is more than three empty compartments need.  Both figures are the
     * client's, and {@code scripts/verify-uml-render.sh} is what keeps them honest.</p>
     */
    private static double heightOf(final Node node) {
        return Math.max(BOX_H, nameHeight(node)
                + compartmentHeight(node.attributes()) + compartmentHeight(node.methods()));
    }

    /**
     * The name compartment's height: the fixed {@link #NAME_H}, plus {@link #STEREOTYPE_H} when the box
     * draws a DDD stereotype above its name (see {@link Node#dddArchetype()}).  The client applies the same
     * rule ({@code umlNameHeight} in d3-integration.mjs), so the two cannot disagree about where the first
     * separator goes.
     */
    private static double nameHeight(final Node node) {
        return NAME_H + (node.dddArchetype() == null ? 0 : STEREOTYPE_H);
    }

    /** A member compartment's height — its padding plus one line per member — see {@link #heightOf}. */
    private static double compartmentHeight(final List<String> lines) {
        return COMPARTMENT_PAD + lines.size() * MEMBER_LINE_H;
    }

    /**
     * The width each box must offer: <b>the widest line it draws</b> — its class name at the label font, or
     * an attribute or a method with its parameters at the member font.
     *
     * <p>This is what the reconstruction does with its widening pass ({@link LabelLayout}) and this path does
     * not need: there a box's width comes from the model and is grown until the name fits, because the
     * picture has to stay where the model's author put it; here the boxes are the layout's own, so they are
     * simply <em>built</em> to fit and nothing has to be shrunk.  A line can still overrun its box — the
     * estimate is a table, not a measurement — and the client shrinks that one line, exactly as it does on
     * the reconstruction.</p>
     */
    private static Map<String, Double> widths(final List<Node> nodes, final Function<String, String> nameOf) {
        final Map<String, Double> widths = new LinkedHashMap<>();
        for (final Node node : nodes) {
            if (identified(node)) {
                widths.putIfAbsent(node.id(), widestLineOf(node, nameOf.apply(node.id())));
            }
        }
        return widths;
    }

    /** The width one box needs for its class name and its members, whichever is the wider. */
    private static double widestLineOf(final Node node, final String name) {
        double widest = Math.max(BOX_W,
                LabelMetrics.estimatedLabelWidth(name) + LabelMetrics.LABEL_PADDING);
        widest = Math.max(widest, widestMemberLine(node.attributes()));
        return Math.max(widest, widestMemberLine(node.methods()));
    }

    /** The widest line of one compartment, with the padding the client keeps inside a box around a line. */
    private static double widestMemberLine(final List<String> lines) {
        double widest = 0;
        for (final String line : lines) {
            widest = Math.max(widest, LabelMetrics.estimatedMemberWidth(line) + LabelMetrics.MEMBER_WIDTH_PADDING);
        }
        return widest;
    }

    /**
     * A square-ish grid — never zero, so the placement loop is total: one box (and an empty diagram) gets a
     * single column, because {@code Math.max} floors it there whatever the count.
     */
    private static int columnsFor(final int nodeCount) {
        return Math.max(1, (int) Math.ceil(Math.sqrt(nodeCount)));
    }

    /**
     * Whether a node is one this class can draw: it exists, and it has an id a link can refer to.  A node
     * without one is dropped rather than drawn — nothing could point at it.
     */
    private static boolean identified(final Node node) {
        return node != null && node.id() != null;
    }

    /**
     * The ids that will actually get a box, in first-appearance order — a duplicate id is <em>one</em> box,
     * as PlantUML draws two classes of the same name.
     */
    private static Set<String> distinctIds(final List<Node> nodes) {
        final Set<String> ids = new LinkedHashSet<>();
        for (final Node node : nodes) {
            if (identified(node)) {
                ids.add(node.id());
            }
        }
        return ids;
    }

    /** The label a box draws, keyed by id — the first name given for an id wins. */
    private static Function<String, String> nameOf(final List<Node> nodes) {
        final Map<String, String> names = new LinkedHashMap<>();
        for (final Node node : nodes) {
            if (identified(node)) {
                names.putIfAbsent(node.id(), node.name() == null ? node.id() : node.name());
            }
        }
        return id -> names.getOrDefault(id, Objects.toString(id, ""));
    }

    /**
     * The members, the contents, the archetypes (Coad and DDD) and the row behind each box, keyed by id —
     * the first node given for an id wins, as in {@link #nameOf}.  A box the caller did not describe (or an
     * id with no node) reads as {@link DiagramJsonWriter.NodeDetail#NONE}, so the writer never has to
     * null-check.
     */
    private static Function<String, DiagramJsonWriter.NodeDetail> detailOf(final List<Node> nodes) {
        final Map<String, DiagramJsonWriter.NodeDetail> details = new LinkedHashMap<>();
        for (final Node node : nodes) {
            if (node != null && node.id() != null) {
                details.putIfAbsent(node.id(), new DiagramJsonWriter.NodeDetail(
                        node.attributes(), node.methods(),
                        node.archetype(), node.color(), node.dddArchetype(), false,
                        node.objectType(), node.candidateId(),
                        contentsOf(node),
                        node.iconName(), node.iconGlyph(),
                        node.methodSegments()));
            }
        }
        return id -> details.getOrDefault(id, DiagramJsonWriter.NodeDetail.NONE);
    }

    /**
     * A box's content lines, in the writer's own record — empty for a box that lists none (every class
     * box), so the writer emits the key only where there is something to say.
     *
     * <p>A line the caller left {@code null}, or one with no name, is dropped — a package body can draw
     * neither.  The list itself is never {@code null} (see {@link Node}), so that is the only guard here.</p>
     */
    private static List<DiagramJsonWriter.ContentLine> contentsOf(final Node node) {
        final List<DiagramJsonWriter.ContentLine> lines = new ArrayList<>();
        for (final Node.Content content : node.contents()) {
            if (content != null && content.name() != null) {
                lines.add(new DiagramJsonWriter.ContentLine(content.name(), content.objectType(),
                        content.candidateId()));
            }
        }
        return lines;
    }
}
