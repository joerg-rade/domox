package domox.adapter.layout

import domox.dom.rdf.UmlDiagramLayout
import org.assertj.core.api.Assertions.assertThat
import org.json.JSONObject
import org.junit.jupiter.api.Test
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Measures what the graph-layout engine is actually <em>for</em>: an assembled UML diagram seeded by
 * [SfdpLayoutAdapter] must have shorter connectors and fewer crossings than the same diagram seeded by
 * `UmlDiagramLayout`'s grid.  A number in a javadoc cannot be re-measured; this can.
 *
 * <p><b>Opt-in, and deliberately so.</b>  The class name does not match surefire's default patterns
 * (`*Test`, `Test*`, `*Tests`, `*TestCase`), so `mvn test` and CI never run it — it needs Graphviz, it
 * takes a couple of seconds, and it is a <em>measurement</em> rather than a correctness guard.  Run it
 * with</p>
 *
 * <pre>mvn -o -pl domox-domain,domox-adapter test -Dtest=LayoutBenchmark -Dsurefire.failIfNoSpecifiedTests=false</pre>
 *
 * <p>and read the `BENCH` lines out of `domox-adapter/target/surefire-unittest-reports/TEST-domox.adapter.layout.LayoutBenchmark.xml`.</p>
 *
 * <p><b>The model is synthetic on purpose.</b>  The real whole model lives in the database and is only
 * reachable from a running instance, so the benchmark builds a model of the same <em>shape</em>: 206
 * boxes in nine <em>contiguous</em> sub-domains (contiguity is what `ClassDiagram#orderByConnectivity`
 * guarantees and what the grid's bands depend on), one intra-sub-domain collaborator per class, plus a
 * handful of cross-sub-domain edges — the long connectors the grid cannot shorten.  The seed is fixed, so
 * the numbers are reproducible.  The assertions are loose bounds rather than the measured values: they
 * exist to catch the wiring going missing (a `null` port is what the grid seed is), not to pin a layout.</p>
 */
class LayoutBenchmark {

    /** An undirected edge, its two ends in a fixed order so the same pair is one edge. */
    private fun pair(a: String, b: String): Pair<String, String> = if (a < b) a to b else b to a

    private fun clusteredModel(nodeCount: Int, clusters: Int, edgesPerNode: Int, seed: Int):
            Pair<List<UmlDiagramLayout.Node>, List<UmlDiagramLayout.Edge>> {
        val random = Random(seed)
        // Contiguous sub-domains, as the real assembler produces (`ClassDiagram#orderByConnectivity` sorts
        // by sub-domain first) — an interleaved order would make every node its own one-row band.
        val perCluster = (nodeCount + clusters - 1) / clusters
        val nodes = (0 until nodeCount).map { at ->
            UmlDiagramLayout.Node("Class%03d".format(at), "Class%03d".format(at),
                "SubDomain${at / perCluster}")
        }
        val byCluster = nodes.groupBy { it.group() }
        val edges = LinkedHashSet<Pair<String, String>>()
        for (node in nodes) {
            val peers = byCluster.getValue(node.group()).filter { it.id() != node.id() }
            repeat(edgesPerNode) {
                val other = peers[random.nextInt(peers.size)]
                edges.add(pair(node.id(), other.id()))
            }
        }
        // a few cross-sub-domain collaborations, the long connectors the grid cannot shorten
        repeat(clusters * 2) {
            val a = nodes[random.nextInt(nodeCount)]
            val b = nodes[random.nextInt(nodeCount)]
            if (a.group() != b.group()) edges.add(pair(a.id(), b.id()))
        }
        return nodes to edges.map { UmlDiagramLayout.Edge(it.first, it.second, "association", "") }
    }

    private data class Placed(val x: Double, val y: Double, val w: Double, val h: Double) {
        val cx get() = x + w / 2
        val cy get() = y + h / 2
    }

    private fun read(json: String): Pair<Map<String, Placed>, List<Pair<String, String>>> {
        val root = JSONObject(json)
        val nodes = HashMap<String, Placed>()
        val array = root.getJSONArray("nodes")
        for (at in 0 until array.length()) {
            val node = array.getJSONObject(at)
            nodes[node.getString("id")] = Placed(node.getDouble("x"), node.getDouble("y"),
                node.getDouble("w"), node.getDouble("h"))
        }
        val links = ArrayList<Pair<String, String>>()
        val linkArray = root.getJSONArray("links")
        for (at in 0 until linkArray.length()) {
            val link = linkArray.getJSONObject(at)
            links.add(link.getString("source") to link.getString("target"))
        }
        return nodes to links
    }

    private fun crosses(a1: Placed, a2: Placed, b1: Placed, b2: Placed): Boolean {
        fun side(px: Double, py: Double, qx: Double, qy: Double, rx: Double, ry: Double) =
            (qx - px) * (ry - py) - (qy - py) * (rx - px)
        val d1 = side(a1.cx, a1.cy, a2.cx, a2.cy, b1.cx, b1.cy)
        val d2 = side(a1.cx, a1.cy, a2.cx, a2.cy, b2.cx, b2.cy)
        val d3 = side(b1.cx, b1.cy, b2.cx, b2.cy, a1.cx, a1.cy)
        val d4 = side(b1.cx, b1.cy, b2.cx, b2.cy, a2.cx, a2.cy)
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) &&
                ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    }

    /** What one seed produced — the numbers the benchmark prints and asserts on. */
    private data class Metrics(
        val boxes: Int, val links: Int, val canvasWidth: Double, val canvasHeight: Double,
        val meanLength: Double, val medianLength: Double, val longConnectors: Int, val crossings: Int,
        val closestCentres: Double, val overlappingBoxes: Int)

    private fun measure(label: String, json: String): Metrics {
        val (nodes, links) = read(json)
        val canvas = JSONObject(json).getJSONObject("canvas")
        // How far apart the closest two boxes are, and how many pairs actually overlap — `sfdp` is asked
        // for `overlap=prism`, so a seed whose boxes sit on top of one another would be a defect.
        var closest = Double.MAX_VALUE
        var overlapping = 0
        var overlapArea = 0.0
        val all = nodes.values.toList()
        for (i in all.indices) {
            for (j in i + 1 until all.size) {
                val a = all[i]
                val b = all[j]
                closest = minOf(closest, hypot(a.cx - b.cx, a.cy - b.cy))
                val ox = minOf(a.x + a.w, b.x + b.w) - maxOf(a.x, b.x)
                val oy = minOf(a.y + a.h, b.y + b.h) - maxOf(a.y, b.y)
                if (ox > 0 && oy > 0) {
                    overlapping++
                    overlapArea += ox * oy
                }
            }
        }
        val lengths = links.mapNotNull { (s, t) ->
            val a = nodes[s] ?: return@mapNotNull null
            val b = nodes[t] ?: return@mapNotNull null
            hypot(a.cx - b.cx, a.cy - b.cy)
        }.sorted()
        var crossings = 0
        for (i in links.indices) {
            for (j in i + 1 until links.size) {
                val (a1, a2) = links[i]
                val (b1, b2) = links[j]
                if (a1 == b1 || a1 == b2 || a2 == b1 || a2 == b2) continue
                val na1 = nodes[a1] ?: continue
                val na2 = nodes[a2] ?: continue
                val nb1 = nodes[b1] ?: continue
                val nb2 = nodes[b2] ?: continue
                if (crosses(na1, na2, nb1, nb2)) crossings++
            }
        }
        println(
            "BENCH %-5s boxes=%d links=%d canvas=%.0fx%.0f mean=%.0f median=%.0f over1000=%d crossings=%d closest=%.1f overlapping=%d overlapArea=%.0f"
                .format(label, nodes.size, links.size, canvas.getDouble("width"), canvas.getDouble("height"),
                    lengths.average(), lengths[lengths.size / 2],
                    lengths.count { it > 1000 }, crossings, closest, overlapping, overlapArea)
        )
        return Metrics(nodes.size, links.size, canvas.getDouble("width"), canvas.getDouble("height"),
            lengths.average(), lengths[lengths.size / 2], lengths.count { it > 1000 }, crossings,
            closest, overlapping)
    }

    @Test
    fun gridVersusEngine() {
        val (nodes, edges) = clusteredModel(nodeCount = 206, clusters = 9, edgesPerNode = 1, seed = 42)
        println("BENCH edges=${edges.size}")
        val grid = measure("grid", UmlDiagramLayout.render("bench", nodes, edges, false, null))
        val engine = measure("sfdp", UmlDiagramLayout.render("bench", nodes, edges, false,
            SfdpLayoutAdapter(SfdpProperties())))

        // then — the engine is a seed at all (a missing one reads exactly like the grid), and it is the
        // better one: shorter connectors and fewer crossings, without putting a box on top of another.
        assertThat(engine.meanLength).isLessThan(grid.meanLength / 2)
        assertThat(engine.crossings).isLessThan(grid.crossings / 2)
        assertThat(engine.overlappingBoxes).isZero()
        assertThat(grid.overlappingBoxes).isZero()
    }
}
