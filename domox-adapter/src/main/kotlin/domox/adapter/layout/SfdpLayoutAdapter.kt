package domox.adapter.layout

import domox.dom.rdf.geometry.Pt
import domox.port.LayoutPort
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Adapter implementation of [LayoutPort] that lays a graph out with the local Graphviz **`sfdp`**
 * engine.
 *
 * <p><b>Why a process and not a service.</b>  The assembled diagrams are the one place in the
 * application that needs a *graph* layout rather than a *picture*: the model has no stored geometry,
 * so the boxes have to be positioned somewhere, and the client's `d3-force` simulation used to be the
 * only thing that did it.  `sfdp` (a multilevel force-directed engine) computes the same kind of
 * layout offline, deterministically, in one pass, which is what lets the diagram arrive with its
 * geometry already settled — no simulation to run, no settling to wait for, and the same picture on
 * every render.  It is the engine Graphviz itself recommends for large graphs, and it is the local
 * binary rather than the Kroki service the PDF path uses, so laying a diagram out needs no network
 * round trip and no container.</p>
 *
 * <p><b>It measures, it does not decide.</b>  The caller hands over the rectangles it has already
 * measured ({@code fixedsize} makes the engine lay the diagram out for the boxes that will actually
 * be drawn, not for point-like nodes) and gets back only the centres — the caller's own geometry
 * stays authoritative, and the two cannot drift.</p>
 *
 * <p><b>Falls back rather than fails.</b>  Every failure — a missing binary, a non-zero exit, a
 * timeout, output that does not name every box — returns an empty map, and the caller lays the diagram
 * out with its own grid.  That is why the log lines here are warnings and not exceptions: a host
 * without Graphviz gets a plainer diagram, not a broken page.</p>
 */
@Component
class SfdpLayoutAdapter(private val properties: SfdpProperties) : LayoutPort {

    override fun layout(graph: LayoutPort.Graph): Map<String, Pt> {
        if (graph.nodes.isEmpty()) {
            return emptyMap()
        }
        val plain = run(dotOf(graph)) ?: return emptyMap()
        val positions = parse(plain)

        // All or nothing: a box the engine did not place would be left at the caller's seed position,
        // and a diagram half-placed by the engine and half by the grid reads as a mistake rather than
        // as a fallback.
        val placedEveryBox = graph.nodes.all { positions.containsKey(it.id) }
        if (!placedEveryBox) {
            LOG.warn(
                "Layout engine '{}' placed fewer than the {} boxes it was given; falling back to the caller's layout",
                properties.binary, graph.nodes.size
            )
            return emptyMap()
        }
        return positions
    }

    /**
     * The graph as Graphviz DOT.
     *
     * <p>Sizes are written in <b>inches</b> — Graphviz's own unit, whatever the caller's model units
     * are — and an edge whose two ends are not both boxes is dropped, because Graphviz would otherwise
     * <em>create</em> the missing end as a node of its own and place the diagram around a box nobody
     * draws.</p>
     */
    private fun dotOf(graph: LayoutPort.Graph): String {
        val ids = graph.nodes.mapTo(HashSet()) { it.id }
        val dot = StringBuilder()
        dot.append("graph G {\n")
        // `overlap=prism` is what keeps the fixed-size boxes off one another: without it the engine is
        // free to leave them overlapping, which is exactly what a reader cannot use.
        dot.append("  graph [overlap=prism];\n")
        dot.append("  node [shape=box, fixedsize=true];\n")
        graph.nodes.forEach { node ->
            dot.append("  \"").append(escape(node.id)).append("\" [width=")
                .append(inches(node.width)).append(", height=").append(inches(node.height)).append("];\n")
        }
        graph.edges.forEach { edge ->
            if (ids.contains(edge.source) && ids.contains(edge.target)) {
                dot.append("  \"").append(escape(edge.source)).append("\" -- \"")
                    .append(escape(edge.target)).append("\";\n")
            }
        }
        dot.append("}\n")
        return dot.toString()
    }

    /**
     * Runs the engine over {@code dot} and returns its `-Tplain` output, or {@code null} if it could
     * not be run or did not finish in time.
     */
    private fun run(dot: String): String? {
        return try {
            val process = ProcessBuilder(properties.binary, "-Tplain")
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            // Write the graph and close the engine's stdin, or it waits for more input for ever.
            process.outputStream.bufferedWriter().use { it.write(dot) }

            // Drain stdout on another thread, so a large diagram cannot fill the pipe and deadlock the
            // process while this thread is waiting for it.
            val output = CompletableFuture.supplyAsync { process.inputStream.bufferedReader().readText() }

            if (!process.waitFor(properties.timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                LOG.warn(
                    "Layout engine '{}' did not finish within {} s; falling back to the caller's layout",
                    properties.binary, properties.timeoutSeconds
                )
                return null
            }
            if (process.exitValue() != 0) {
                LOG.warn("Layout engine '{}' exited with status {}", properties.binary, process.exitValue())
                return null
            }
            output.get(STREAM_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: IOException) {
            LOG.warn("Layout engine '{}' could not be run: {}", properties.binary, e.message)
            null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LOG.warn("Layout was interrupted while waiting for '{}'", properties.binary)
            null
        } catch (e: Exception) {
            LOG.warn("Layout engine '{}' failed: {}", properties.binary, e.message)
            null
        }
    }

    /**
     * The centres the engine placed, read out of its `-Tplain` output.
     *
     * <p>One line per box, as {@code node <name> <x> <y> <width> <height> <label> …} — the name is
     * quoted when it contains anything but a bare identifier, so the name is taken as everything
     * before the four numbers rather than as the second token.  The sizes on the line are the ones that
     * were asked for and are ignored: the caller's own measurement is the one the picture is drawn
     * from.</p>
     *
     * <p>The y axis is <b>flipped</b>: Graphviz puts its origin at the bottom left and counts y
     * upwards, while {@link Pt} counts it downwards like SVG, so the picture is drawn the way the
     * engine meant it.</p>
     */
    private fun parse(plain: String): Map<String, Pt> {
        val positions = LinkedHashMap<String, Pt>()
        plain.lineSequence().forEach { line ->
            val match = NODE_LINE.find(line) ?: return@forEach
            val x = match.groupValues[2].toDoubleOrNull() ?: return@forEach
            val y = match.groupValues[3].toDoubleOrNull() ?: return@forEach
            positions[unescape(match.groupValues[1])] = Pt(x * POINTS_PER_INCH, -y * POINTS_PER_INCH)
        }
        return positions
    }

    /** A length in model units as the inches Graphviz's `width`/`height` are measured in. */
    private fun inches(points: Double): String =
        String.format(Locale.ROOT, "%.4f", points.coerceAtLeast(1.0) / POINTS_PER_INCH)

    /** A node id as a DOT quoted string. */
    private fun escape(id: String): String = id.replace("\\", "\\\\").replace("\"", "\\\"")

    /** The id back out of the quoted name the plain output writes. */
    private fun unescape(name: String): String = name.removeSurrounding("\"").replace("\\\"", "\"")

    private companion object {
        /** Graphviz's own unit: 72 points to the inch. */
        const val POINTS_PER_INCH = 72.0

        /** How long to wait for a finished process to hand over its output — it is at EOF by then. */
        const val STREAM_READ_TIMEOUT_SECONDS = 5L

        private val LOG = LoggerFactory.getLogger(SfdpLayoutAdapter::class.java)

        /**
         * A `-Tplain` node line, of which only the name and the four numbers matter.  The line is
         * {@code node <name> <x> <y> <width> <height> <label> <style> <shape> <color> <fillcolor>} — the
         * name is quoted when it is not a bare identifier (so {@code "Order Line"} is one name, not two
         * tokens), and the trailing {@code label style shape color fillcolor} are simply not matched.  An
         * earlier version anchored the four numbers to the <em>end</em> of the line, which no real line
         * satisfies: it matched nothing, so every layout came back empty and the caller's grid was used
         * for ever — a silent fallback that looks exactly like "the engine is not installed".
         */
        private val NODE_LINE = Regex(
            """^node\s+("(?:[^"\\]|\\.)*"|\S+)\s+(-?[\d.eE+]+)\s+(-?[\d.eE+]+)\s+(-?[\d.eE+]+)\s+(-?[\d.eE+]+)(?:\s|$)"""
        )
    }
}
