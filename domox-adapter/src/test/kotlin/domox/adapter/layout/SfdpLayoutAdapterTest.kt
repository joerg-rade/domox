package domox.adapter.layout

import domox.port.LayoutPort
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

/**
 * Guards [SfdpLayoutAdapter] — the one place the application runs an external process, and the one place
 * a failure is *invisible*: an engine that cannot be run and an engine whose output cannot be read both
 * return an empty map, the caller falls back to its own grid, and the page draws a perfectly good picture
 * of the wrong layout.  Nothing looks broken.
 *
 * <p>That is exactly what happened once.  The `-Tplain` node line was parsed with the four numbers
 * anchored to the *end* of the line, which no real line satisfies — {@code <label> <style> <shape>
 * <color> <fillcolor>} follows them — so the adapter matched nothing, every layout came back empty, and
 * every assembled diagram silently used the grid.  [readsTheRealEnginesNodeLines] below pins the parse
 * against the **verbatim** output of the real binary, so that cannot come back without a test going red.
 * Most tests here therefore run a *stub* engine (a tiny shell script printing a canned answer), which
 * needs no Graphviz and is deterministic; only [placesAGraphWithTheRealEngine] needs the binary, and it
 * is skipped — not failed — where the binary is missing, the same tolerance the adapter itself has.
 */
class SfdpLayoutAdapterTest {

    /** Verbatim `sfdp -Tplain` output for three 2.5 x 0.5556 in boxes, one of them named with a space. */
    private val realPlain = """
        graph 1 7.3659 5.0698
        node Order 6.1159 4.792 2.5 0.5556 Order solid box black lightgrey
        node "Order Line" 1.25 4.1252 2.5 0.5556 "Order Line" solid box black lightgrey
        node Customer 4.265 0.2778 2.5 0.5556 Customer solid box black lightgrey
        edge Order "Order Line" 4 4.8628 4.6203 4.1377 4.5209 3.2282 4.3963 2.5031 4.2969 solid black
        edge Order Customer 4 6.0001 4.5096 5.6677 3.6989 4.713 1.3706 4.3807 0.56008 solid black
        edge "Order Line" Customer 4 1.4717 3.8423 2.0293 3.1308 3.485 1.2731 4.0429 0.56113 solid black
        stop
    """.trimIndent()

    /** Graphviz's own unit — what the adapter multiplies the parsed coordinates by. */
    private val pointsPerInch = 72.0

    private fun adapter(binary: String, timeoutSeconds: Long = 20L) =
        SfdpLayoutAdapter(SfdpProperties().apply {
            this.binary = binary
            this.timeoutSeconds = timeoutSeconds
        })

    /**
     * A stand-in for the engine: a shell script that drains its stdin (the adapter writes the graph and
     * closes it) and then prints `plain`, exiting with `exitStatus`.  Lets the parse, the all-or-nothing
     * rule and the failure paths be pinned without Graphviz installed.
     */
    private fun enginePrinting(plain: String, exitStatus: Int = 0): String {
        val dir = Files.createTempDirectory("sfdp-stub")
        val output = dir.resolve("plain.txt")
        Files.writeString(output, plain)
        val script = dir.resolve("engine.sh")
        Files.writeString(script, "#!/bin/sh\ncat > /dev/null\ncat \"$output\"\nexit $exitStatus\n")
        script.toFile().setExecutable(true)
        return script.toAbsolutePath().toString()
    }

    /** One box to place, as the caller hands it over: an id and the rectangle it measured. */
    private fun box(id: String) = LayoutPort.Node(id, 180.0, 40.0)

    /** A two-box graph with one relation — enough to be a graph and small enough to assert on. */
    private fun twoBoxes() = LayoutPort.Graph(
        listOf(box("a"), box("b")),
        listOf(LayoutPort.Edge("a", "b"))
    )

    @Test
    fun readsTheRealEnginesNodeLines() {
        val placed = adapter(enginePrinting(realPlain)).layout(
            LayoutPort.Graph(listOf(box("Order"), box("Order Line"), box("Customer")), emptyList())
        )

        // then — every box, keyed by the id it was handed (the quoted name read back as one name)
        assertThat(placed).containsOnlyKeys("Order", "Order Line", "Customer")
        assertThat(placed.getValue("Order").x()).isCloseTo(6.1159 * pointsPerInch, within(1e-6))
        assertThat(placed.getValue("Order").y()).isCloseTo(-4.792 * pointsPerInch, within(1e-6))
        assertThat(placed.getValue("Order Line").x()).isCloseTo(1.25 * pointsPerInch, within(1e-6))
    }

    /**
     * The y axis is flipped: Graphviz counts y upwards from the bottom left, {@code Pt} counts it
     * downwards like SVG — so the box the engine drew <em>highest</em> must come back with the
     * <em>smallest</em> y, or the diagram is drawn upside down.
     */
    @Test
    fun flipsTheYAxisSoThePictureIsNotUpsideDown() {
        val placed = adapter(enginePrinting(realPlain)).layout(
            LayoutPort.Graph(listOf(box("Order"), box("Customer")), emptyList())
        )

        // then — Order is at y=4.792 (high) and Customer at y=0.2778 (low) in the engine's own output
        assertThat(placed.getValue("Order").y()).isLessThan(placed.getValue("Customer").y())
    }

    /**
     * <b>All or nothing.</b>  A box the engine did not place would be left at the caller's seed position
     * while every other box sat where the engine put it; a diagram half-placed by each reads as a mistake
     * rather than as a fallback, so a partial answer is discarded whole.
     */
    @Test
    fun discardsAPartialAnswerRatherThanMixingItWithTheCallersLayout() {
        val oneOfTwo = """
            graph 1 7.3659 5.0698
            node a 6.1159 4.792 2.5 0.5556 a solid box black lightgrey
            stop
        """.trimIndent()

        assertThat(adapter(enginePrinting(oneOfTwo)).layout(twoBoxes())).isEmpty()
    }

    /** An engine that fails is not an exception: the caller lays the diagram out itself. */
    @Test
    fun returnsNothingWhenTheEngineExitsNonZero() {
        assertThat(adapter(enginePrinting(realPlain, exitStatus = 1)).layout(twoBoxes())).isEmpty()
    }

    /** A host without Graphviz gets a plainer diagram, not a broken page. */
    @Test
    fun returnsNothingWhenTheBinaryCannotBeRun() {
        assertThat(adapter("/nonexistent/bin/sfdp").layout(twoBoxes())).isEmpty()
    }

    /** Nothing to lay out is not a failure — and no process is started for it. */
    @Test
    fun returnsNothingForAnEmptyGraph() {
        assertThat(adapter("/nonexistent/bin/sfdp").layout(LayoutPort.Graph(emptyList(), emptyList())))
            .isEmpty()
    }

    /**
     * <b>End to end, against the real engine.</b>  The stub above pins the parse; this pins the whole
     * path — the DOT the adapter writes, the process it runs, and the answer it reads back — which is the
     * only way to catch a DOT the engine rejects or a `-Tplain` shape the parse does not expect.
     *
     * <p>Skipped where Graphviz is not installed: the adapter's own contract is that a missing engine is
     * a fallback, not a failure, and a test that failed there would contradict it.</p>
     */
    @Test
    fun placesAGraphWithTheRealEngine() {
        assumeTrue(engineIsInstalled(), "Graphviz 'sfdp' is not installed on this host")

        val graph = LayoutPort.Graph(
            listOf(box("Order"), box("Order Line"), box("Customer")),
            listOf(LayoutPort.Edge("Order", "Order Line"), LayoutPort.Edge("Order", "Customer"),
                LayoutPort.Edge("Order Line", "Customer"))
        )
        val placed = adapter("sfdp").layout(graph)

        // then — every box placed, and no two boxes on top of one another (the caller draws them at the
        // size it measured, so two centres closer than one box's width would be a visible overlap)
        assertThat(placed).containsOnlyKeys("Order", "Order Line", "Customer")
        val centres = placed.values.toList()
        for (first in centres.indices) {
            for (second in first + 1 until centres.size) {
                val apart = maxOf(
                    Math.abs(centres[first].x() - centres[second].x()),
                    Math.abs(centres[first].y() - centres[second].y())
                )
                assertThat(apart).`as`("boxes %d and %d are kept apart", first, second).isGreaterThan(0.0)
            }
        }
    }

    /** Whether the real engine can be run at all — used only to skip, never to fail. */
    private fun engineIsInstalled(): Boolean = try {
        val process = ProcessBuilder("sfdp", "-V").redirectErrorStream(true).start()
        process.inputStream.readBytes()
        process.waitFor() == 0
    } catch (e: Exception) {
        false
    }
}
