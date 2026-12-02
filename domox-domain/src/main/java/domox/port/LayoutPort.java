package domox.port;

import domox.dom.rdf.geometry.Pt;

import java.util.List;
import java.util.Map;

/**
 * Port for a <b>graph layout engine</b>: given the boxes and the relations between them, return where
 * each box's centre goes.
 *
 * <p>Defined in the domain so that a domain service depends only on this interface, not on a concrete
 * engine.  The domain hands over the <em>measurements</em> it has already made — a box's width and
 * height, which it needs anyway to draw the compartments inside it — and gets back nothing but
 * positions, so the engine never has to know what a UML class is and the picture keeps one authority
 * for its geometry.</p>
 *
 * <p><b>Units and origin.</b>  Both the request's sizes and the response's positions are in the
 * diagram's own model units, in the same coordinate system {@link Pt} uses everywhere else: <b>x grows
 * right and y grows down</b>, as SVG draws.  An adapter whose engine uses y-up (Graphviz does) flips
 * the sign itself; a caller that has only sizes never has to think about it.</p>
 *
 * <p><b>Total, never throwing.</b>  A layout is a decoration, not a requirement: an engine that is
 * missing, that fails, or that places only some of the boxes returns an empty map, and the caller
 * falls back to its own layout.  A port method that threw would turn a missing binary into a broken
 * page.</p>
 */
public interface LayoutPort {

    /**
     * One box to place: its identity and the rectangle the caller measured for it.
     *
     * @param id     the view id the position is keyed by
     * @param width  the box's width, in model units
     * @param height the box's height, in model units
     */
    record Node(String id, double width, double height) {
    }

    /**
     * One relation between two boxes.  It carries no kind: an engine is told only that these two boxes
     * are connected, because what the relation <em>means</em> is the picture's business.
     *
     * @param source the id of one end, as a {@link Node#id()}
     * @param target the id of the other end
     */
    record Edge(String source, String target) {
    }

    /**
     * The graph to lay out: the boxes and the relations between them.
     *
     * <p>An edge whose two ends are not both in {@link #nodes()} is ignored by the engine, exactly as
     * the picture would ignore it — a connector into empty space is not drawn.</p>
     */
    record Graph(List<Node> nodes, List<Edge> edges) {

        /** A copy of both lists, so the caller cannot mutate the graph under the engine. */
        public Graph {
            nodes = nodes == null ? List.of() : List.copyOf(nodes);
            edges = edges == null ? List.of() : List.copyOf(edges);
        }
    }

    /**
     * Places every box of {@code graph}.
     *
     * @return each node's <b>centre</b>, keyed by {@link Node#id()}; empty when the engine is
     * unavailable, failed, or placed fewer than all of the boxes — the caller then lays the diagram
     * out itself
     */
    Map<String, Pt> layout(Graph graph);
}
