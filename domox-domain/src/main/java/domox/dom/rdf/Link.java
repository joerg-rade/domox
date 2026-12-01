package domox.dom.rdf;

import java.util.List;

import domox.dom.rdf.geometry.Pt;

/**
 * A connector: the two views it joins, what it means, the polyline it follows, and whether it carries
 * the arrowhead.  Generalizations that share a super-class merge into one trunk there, and only the
 * first of them draws the arrow.
 *
 * <p>{@code members} is what the connector <em>stands for</em>, one line each, and is <b>never null</b>: it
 * is empty for every connector but the sub-domain overview's.  There one edge aggregates many collaborations
 * and its label is only the count of them, so the collaborations themselves travel with it — they are what
 * the reader gets by pointing at the line (see {@code ClassDiagram#overviewOf}).</p>
 *
 * <p>Promoted out of {@code UmlLayoutDiagrams}: it is the value the routing stage shares — the export
 * parsing builds it ({@link UmlLayoutDiagrams#renderLayout}), {@link PortLayout} reads the kind to
 * place its ends, and the JSON assembly writes it back out.</p>
 */
record Link(String source, String target, String kind, String label, List<Pt> points,
            boolean arrow, List<String> members) {

    /** A connector that stands for nothing beyond itself — every one but the sub-domain overview's edges. */
    Link(final String source, final String target, final String kind, final String label,
         final List<Pt> points, final boolean arrow) {
        this(source, target, kind, label, points, arrow, List.of());
    }

    /** {@code members} is optional: a caller with nothing to list says so by passing none. */
    Link {
        members = members == null ? List.of() : members;
    }

    /**
     * The link kinds; the client picks the stroke colour, the dash, the diamond and the arrowhead from
     * these.
     *
     * <p>They are one per <b>UML notation</b> rather than one per {@code AssociationType}: an
     * implementation and a generalization are both is-a edges and draw the same arrow (see
     * {@code ClassDiagram#edgeOf}), while a dependency, an aggregation and a composition each get their
     * own symbol — the dashed line and the two diamonds are the whole point of the distinction, and a
     * reader who cannot tell them apart cannot read the model.</p>
     */
    static final String ASSOCIATION = "association";

    static final String GENERALIZATION = "generalization";

    /** A dashed line: one class uses another without owning it ({@code AssociationType#DEPENDENCY}). */
    static final String DEPENDENCY = "dependency";

    /** A hollow diamond at the <em>source</em>: the part can outlive the whole (PlantUML's {@code *->}). */
    static final String AGGREGATION = "aggregation";

    /** The same, filled: the part cannot outlive the whole ({@code AssociationType#COMPOSITION}). */
    static final String COMPOSITION = "composition";
}
