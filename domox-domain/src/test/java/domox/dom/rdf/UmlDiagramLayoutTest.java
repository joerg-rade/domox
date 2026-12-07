package domox.dom.rdf;

import domox.dom.rdf.geometry.Pt;
import domox.port.LayoutPort;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit-level guardrail for {@link UmlDiagramLayout} — the <b>force-simulated</b> D3 payload an
 * <em>assembled</em> diagram is drawn from.
 * <p>
 * This is the sibling of {@code UmlLayoutDiagramsTest}: that one pins the reconstruction, which reads
 * geometry an OntoUML export <em>stores</em>, while this one pins the diagram that has no geometry to
 * read — a list of class names and a list of relations, seeded onto a grid and handed to the client's
 * {@code d3-force} simulation.  The three things a caller can get wrong are all here: <em>where</em> the
 * seed puts a box (grid, bands, member-height), <em>what</em> a box carries (members, archetype) and what
 * a connector carries (no route at all, an arrowhead only on an is-a edge).
 * <p>
 * Assertions read the JSON through {@link #nodeValue} rather than by whole-string equality, so a test
 * names the one fact it pins.  The <em>exact</em> widened width belongs to {@code LabelLayoutTest} and
 * {@code LabelMetricsTest}; here it is enough that a long label widens its box and a short one does not.
 */
@DisplayName("UmlDiagramLayout — the force-simulated D3 payload")
class UmlDiagramLayoutTest {

    /** The fixed box width of {@code UmlDiagramLayout} — stated as data, so a change is a visible edit. */
    private static final int BOX_W = 180;

    /** The box height with no members. */
    private static final int BOX_H = 40;

    /** One node of the payload, as the tests build them. */
    private static UmlDiagramLayout.Node node(final String id, final String name, final String group) {
        return new UmlDiagramLayout.Node(id, name, group);
    }

    /** One node carrying members, with no archetype. */
    private static UmlDiagramLayout.Node node(final String id, final String name, final String group,
                                              final List<String> attributes, final List<String> methods) {
        return new UmlDiagramLayout.Node(id, name, group, attributes, methods, null, null);
    }

    /**
     * The JSON object of the node whose id is {@code id}, read out of the payload.
     * <p>
     * The body is found by <b>counting braces</b>, not by taking the first {@code }}: a package node now
     * carries nested objects ({@code contents}, one per line), so the first closing brace is a content
     * line's own, not the node's.  A brace inside a string value would still confuse it, and no node name
     * or member line contains one.
     */
    private static String nodeBody(final String json, final String id) {
        final int start = json.indexOf("{\"id\":\"" + id + "\"");
        assertThat(start).as("the payload has a node with id %s", id).isNotNegative();
        int depth = 0;
        for (int at = start; at < json.length(); at++) {
            final char c = json.charAt(at);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return json.substring(start, at + 1);
            }
        }
        throw new AssertionError("the node " + id + " is never closed");
    }

    /**
     * The {@code key} value of the node whose id is {@code id}, read out of the payload — an array or a
     * scalar, whichever {@code key} is.
     */
    private static String nodeValue(final String json, final String id, final String key) {
        final Matcher value = Pattern.compile("\"" + key + "\":(\\[[^\\]]*]|[^,}]*)")
                .matcher(nodeBody(json, id));
        assertThat(value.find()).as("node %s carries %s", id, key).isTrue();
        return value.group(1);
    }

    /** How many times {@code needle} occurs in the payload. */
    private static int count(final String json, final String needle) {
        int seen = 0;
        for (int at = json.indexOf(needle); at >= 0; at = json.indexOf(needle, at + needle.length())) {
            seen++;
        }
        return seen;
    }

    /** The {@code key} value of a node as a number — a box is not always a whole number of units wide. */
    private static double number(final String json, final String id, final String key) {
        return Double.parseDouble(nodeValue(json, id, key));
    }

    /**
     * The payload is the force flavour, and it carries a <em>seed</em>: a rectangle per box and
     * <b>no route</b>.  A route computed here would be stale the moment the client's first tick ran.
     */
    @Test
    void rendersTheForceFlavourWithASeedAndNoRoutes() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.GENERALIZATION, "is a")));

        assertThat(json).startsWith("{\"layout\":\"uml\",\"force\":true,");
        assertThat(json).contains("\"title\":\"Demo\"");
        assertThat(json).as("the connectors carry no points at all — only the box seed has geometry")
                .doesNotContain("\"points\"");
        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");
        assertThat(nodeValue(json, "a", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "a", "w")).isEqualTo("180");
        assertThat(nodeValue(json, "a", "h")).isEqualTo("40");
        assertThat(nodeValue(json, "a", "kind")).isEqualTo("\"Class\"");
    }

    /**
     * The seed grid: {@code ceil(sqrt(n))} columns {@code 252} units apart (box + gap), and <b>a change of
     * group starts a new band</b> one empty row below — which is what makes a model's sub-domains read as
     * separate blocks rather than as one interleaved soup.
     */
    @Test
    void seedsTheBoxesOnAGridAndStartsANewBandWhenTheGroupChanges() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one"), node("c", "Gamma", "two")),
                List.of());

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");              // first column, first band
        assertThat(nodeValue(json, "a", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).isEqualTo("276");             // second column: 0 + 252
        assertThat(nodeValue(json, "b", "y")).isEqualTo("24");              // same row
        assertThat(nodeValue(json, "c", "x")).isEqualTo("24");              // a new band restarts the column
        assertThat(nodeValue(json, "c", "y")).as("one empty 40-unit row below the band's tallest box, +80")
                .isEqualTo("264");
        // 2 columns of 180 with a 252 step = 432 wide, 40 + 80 + 40 + 80 tall, plus the padding either side.
        assertThat(json).contains("\"canvas\":{\"width\":480,\"height\":328}");
    }

    /**
     * A box is made tall enough for its <b>three compartments</b> — the name, the attributes and the
     * methods — and every compartment is counted, <b>empty or not</b>, because the client draws a separator
     * between the two member compartments on every box.  A class with no members at all still gets the
     * plain 40-unit box: three empty compartments need less than the minimum.
     */
    @Test
    void growsABoxToHoldItsThreeCompartments() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"),
                        node("b", "Beta", "g", List.of("id: Long", "name: String"), List.of()),
                        node("c", "Gamma", "g", List.of(), List.of("approve()")),
                        node("d", "Delta", "g", List.of("id: Long"), List.of("approve()"))),
                List.of());

        assertThat(nodeValue(json, "a", "h")).as("no members: the 40-unit minimum still applies")
                .isEqualTo("40");
        assertThat(nodeValue(json, "b", "h")).as("20 + (8 + 2x12) + the empty methods compartment's 8")
                .isEqualTo("60");
        assertThat(nodeValue(json, "c", "h")).as("20 + the empty attributes compartment's 8 + (8 + 12)")
                .isEqualTo("48");
        assertThat(nodeValue(json, "d", "h")).as("both compartments: 20 + 20 + 20").isEqualTo("60");
        assertThat(nodeValue(json, "b", "attributes")).isEqualTo("[\"id: Long\",\"name: String\"]");
        assertThat(nodeValue(json, "b", "methods")).isEqualTo("[]");
        assertThat(nodeValue(json, "c", "attributes")).isEqualTo("[]");
        assertThat(nodeValue(json, "c", "methods")).isEqualTo("[\"approve()\"]");
    }

    /**
     * A box the caller classified with a DDD archetype carries it as its own key, and is <b>taller</b> by
     * the {@code <<stereotype>>} row the client draws above the name — while a box with no classification
     * keeps the plain name compartment, so a picture of unclassified classes is unchanged.
     */
    @Test
    void carriesADddArchetypeAndGrowsTheBoxToHoldItsStereotypeRow() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"),
                        new UmlDiagramLayout.Node("b", "Beta", "g", List.of(), List.of(),
                                "Party", "#ffe0b2", "Value Object", null, null)),
                List.of());

        assertThat(nodeValue(json, "b", "dddArchetype")).isEqualTo("\"Value Object\"");
        assertThat(nodeBody(json, "a")).as("a box with no classification carries no stereotype")
                .doesNotContain("dddArchetype");
        assertThat(nodeValue(json, "a", "h")).as("no members and no stereotype: the 40-unit minimum")
                .isEqualTo("40");
        assertThat(nodeValue(json, "b", "h")).as("the stereotype row is counted in the box height")
                .isEqualTo("48");
    }

    /**
     * A class a reviewer tagged carries its semantic icon into the payload: the <b>FontAwesome name</b>
     * (the vocabulary token the client spells as the glyph's tooltip) and the <b>hex codepoint</b> of the
     * glyph it draws in the name compartment.  The pair travels together and is written only when the
     * caller stated both, so a box with no icon carries neither key and an untagged picture is unchanged
     * — the policy {@code dddArchetype} and {@code objectType} follow.
     */
    @Test
    void carriesAReviewerAssignedIconAndNothingWhenThereIsNone() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(new UmlDiagramLayout.Node("a", "Alpha", "g", List.of(), List.of(),
                                null, null, null, 7L, "domox.ClassCdd", "user-tie", "f508"),
                        node("b", "Beta", "g")),
                List.of());

        assertThat(nodeValue(json, "a", "iconName")).isEqualTo("\"user-tie\"");
        assertThat(nodeValue(json, "a", "iconGlyph"))
                .as("the glyph travels as its lowercase hex codepoint, not as a literal character")
                .isEqualTo("\"f508\"");
        assertThat(nodeBody(json, "b")).as("a box with no reviewer icon carries no icon keys")
                .doesNotContain("iconName").doesNotContain("iconGlyph");
    }

    /** A class name too wide for the fixed box widens it — to the right when there is room. */
    @Test
    void widensABoxToFitItsLabel() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "ServiceProviderNegotiationStrategy", "g")), List.of());

        assertThat(nodeValue(json, "a", "x")).as("there is room to the right, so the box does not move")
                .isEqualTo("24");
        assertThat(Double.parseDouble(nodeValue(json, "a", "w")))
                .as("the box grew past its fixed width to fit the label").isGreaterThan(BOX_W);
    }

    /** A short name leaves the box at its fixed width — widening is the exception, not the rule. */
    @Test
    void leavesAShortLabelledBoxAtItsFixedWidth() {
        final String json = UmlDiagramLayout.render("Demo", List.of(node("a", "A", "g")), List.of());

        assertThat(nodeValue(json, "a", "w")).isEqualTo(String.valueOf(BOX_W));
        assertThat(nodeValue(json, "a", "h")).isEqualTo(String.valueOf(BOX_H));
    }

    /**
     * A box is as wide as <b>the widest line it draws</b> — and a method's parameter list is usually the
     * longest thing in a class box, so the class name is only one of the lines the box has to fit.
     */
    @Test
    void widensABoxToFitItsWidestMethodLine() {
        final String line = "offer(service: Service, resource: Resource, provider: ServiceProvider)";
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Groomer", "g", List.of(), List.of(line))), List.of());

        assertThat(number(json, "a", "w")).as("the box fits the method line, not only the class name")
                .isCloseTo(LabelMetrics.estimatedMemberWidth(line) + 12, within(1e-6));
        assertThat(number(json, "a", "w")).isGreaterThan(BOX_W);
    }

    /** An attribute can be the widest line just as a method can. */
    @Test
    void widensABoxToFitItsWidestAttributeLine() {
        final String line = "serviceProviderNegotiationStrategy: ServiceProviderNegotiationStrategy";
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Party", "g", List.of(line), List.of())), List.of());

        assertThat(number(json, "a", "w"))
                .isCloseTo(LabelMetrics.estimatedMemberWidth(line) + 12, within(1e-6));
    }

    /** The class name still counts: a long name in a box with short members is what sets the width. */
    @Test
    void keepsTheBoxAsWideAsItsClassWhenTheMembersAreNarrower() {
        final String name = "ServiceProviderNegotiationStrategy";
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", name, "g", List.of("id: Long"), List.of())), List.of());

        assertThat(number(json, "a", "w")).as("the name is the wider line, so the box fits the name")
                .isCloseTo(LabelMetrics.estimatedLabelWidth(name) + LabelMetrics.LABEL_PADDING, within(1e-6));
    }

    /**
     * A column is as wide as the widest box in it — a box built to fit a long member line would otherwise
     * reach into the column beside it, which is what the fixed grid step used to prevent.
     */
    @Test
    void sizesAColumnToTheWidestBoxInIt() {
        final String line = "offer(service: Service, resource: Resource, provider: ServiceProvider)";
        final double wide = LabelMetrics.estimatedMemberWidth(line) + 12;
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Groomer", "g", List.of(), List.of(line)), node("b", "Beta", "g")),
                List.of());

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");
        assertThat(number(json, "b", "x")).as("the next column starts past the widest box, +72 clear")
                .isCloseTo(24 + wide + 72, within(1e-6));
        assertThat(nodeValue(json, "b", "w")).as("a narrow box keeps the base width").isEqualTo("180");
    }

    /**
     * A connector is an is-a edge or it is not: every generalization carries its own arrowhead (there is
     * no trunk for several to merge into, because there is no route), and an association carries none.
     * A missing kind reads as an association and a missing label as an empty string, so the client never
     * sees a {@code null}.
     */
    @Test
    void marksOnlyGeneralizationsWithAnArrowhead() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")),
                Arrays.asList(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.GENERALIZATION, "is a"),
                        new UmlDiagramLayout.Edge("a", "b", null, null),
                        null));

        assertThat(json).contains("\"links\":["
                + "{\"source\":\"a\",\"target\":\"b\",\"kind\":\"generalization\",\"label\":\"is a\","
                + "\"arrow\":true},"
                + "{\"source\":\"a\",\"target\":\"b\",\"kind\":\"association\",\"label\":\"\","
                + "\"arrow\":false}]");
    }

    /**
     * A connector's kind <em>is</em> the UML notation, and the client draws a different symbol for each:
     * an association is a plain line, a dependency a dashed one, and an aggregation and a composition a
     * line opening with a diamond.  The writer states the kind it is handed, so what this pins is that a
     * kind travels through untouched and that none of the new ones borrows the is-a arrowhead.
     */
    @Test
    void carriesEachLinkKindThroughToThePayload() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.DEPENDENCY, "uses"),
                        new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.AGGREGATION, "owns"),
                        new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.COMPOSITION, "is part of")));

        assertThat(json).contains(
                "{\"source\":\"a\",\"target\":\"b\",\"kind\":\"dependency\",\"label\":\"uses\",\"arrow\":false}");
        assertThat(json).contains("\"kind\":\"aggregation\",\"label\":\"owns\",\"arrow\":false}");
        assertThat(json).contains("\"kind\":\"composition\",\"label\":\"is part of\",\"arrow\":false}");
        assertThat(json).as("only an is-a edge carries the arrowhead").doesNotContain("\"arrow\":true");
    }

    /**
     * The legend carries a row for <b>every</b> line kind — the five UML notations — whether or not the
     * diagram draws that kind: the <b>client</b> drops the rows no connector uses, so a diagram can never
     * explain a line that is not on screen and the writer does not have to scan the links to be honest.
     * This is the same policy the overview's unused Generalization row has always followed.
     */
    @Test
    void explainsEveryLineKindInTheLegend() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.ASSOCIATION, "has")));

        assertThat(json).contains("{\"kind\":\"dependency\",\"color\":\"#7f8c8d\",\"label\":\"Dependency\",");
        assertThat(json).contains("\"label\":\"Aggregation\"");
        assertThat(json).contains("\"label\":\"Composition\"");
        assertThat(count(json, "\"kind\":\"dependency\"")).as("the legend row alone — no connector is one")
                .isEqualTo(1);
    }

    /** An edge to a class the diagram does not draw is dropped, not drawn into empty space. */
    @Test
    void dropsAnEdgeWhoseEndpointIsNotDrawn() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "ghost", UmlDiagramLayout.ASSOCIATION, "x")));

        assertThat(json).contains("\"links\":[]");
        assertThat(json).doesNotContain("ghost");
    }

    /**
     * A row holds {@code ceil(sqrt(n))} boxes and then wraps — the wrap is what keeps a large model's
     * canvas square-ish instead of one very long strip, so it is pinned rather than left to the arithmetic.
     */
    @Test
    void wrapsToANewRowWhenARowIsFull() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g"), node("c", "Gamma", "g")), List.of());

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");               // first column
        assertThat(nodeValue(json, "b", "x")).isEqualTo("276");              // second column
        assertThat(nodeValue(json, "c", "x")).as("ceil(sqrt(3)) = 2 columns, so the third box wraps")
                .isEqualTo("24");
        assertThat(nodeValue(json, "c", "y")).as("one 40-unit row below the first, +80 clear")
                .isEqualTo("144");
    }

    /**
     * A band that ends <b>mid-row</b> closes its half-filled row before the empty row that separates the
     * bands — otherwise the next band would be seeded on top of the previous band's last boxes.
     */
    @Test
    void closesAHalfFilledRowWhenABandEndsMidRow() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "two")), List.of());

        assertThat(nodeValue(json, "b", "x")).as("a new band restarts at the first column").isEqualTo("24");
        assertThat(nodeValue(json, "b", "y")).as("the half-filled row (40+80), then a whole one (40+80)")
                .isEqualTo("264");
    }

    /**
     * A super-class is seeded <b>above</b> the class that inherits from it — the order the model lists them
     * in has nothing to do with it, which is why the sub-class is given first here.
     */
    @Test
    void seedsASuperClassAboveItsSubClass() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("sub", "GroomAppointment", "g"), node("super", "Appointment", "g")),
                List.of(new UmlDiagramLayout.Edge("super", "sub", UmlDiagramLayout.GENERALIZATION, "is a")));

        assertThat(nodeValue(json, "super", "y")).as("the super-class takes the first row").isEqualTo("24");
        assertThat(nodeValue(json, "sub", "y")).as("its sub-class one row below it, +80 clear")
                .isEqualTo("144");
        assertThat(nodeValue(json, "sub", "x")).as("and back at the first column").isEqualTo("24");
    }

    /** Two sub-classes of one super-class share the row below it. */
    @Test
    void putsTwoSubClassesOnOneRowBelowTheirSuperClass() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("sub1", "GroomAppointment", "g"), node("sub2", "VetAppointment", "g"),
                        node("super", "Appointment", "g")),
                List.of(new UmlDiagramLayout.Edge("super", "sub1", UmlDiagramLayout.GENERALIZATION, null),
                        new UmlDiagramLayout.Edge("super", "sub2", UmlDiagramLayout.GENERALIZATION, null)));

        assertThat(nodeValue(json, "super", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "sub1", "y")).isEqualTo("144");
        assertThat(nodeValue(json, "sub1", "x")).isEqualTo("24");
        assertThat(nodeValue(json, "sub2", "y")).isEqualTo("144");
        assertThat(nodeValue(json, "sub2", "x")).as("the second column of the same row").isEqualTo("276");
    }

    /**
     * A sub-class is seeded <b>in its super-class's column</b>, even when the band's own order would put it
     * elsewhere — which is what keeps the two boxes close and makes the is-a connector a short vertical line
     * inside one column instead of a diagonal across the boxes between them.
     */
    @Test
    void seedsASubClassInItsSuperClassColumn() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("alpha", "Alpha", "g"), node("beta", "Beta", "g"),
                        node("sub", "BetaSpecial", "g")),
                List.of(new UmlDiagramLayout.Edge("beta", "sub", UmlDiagramLayout.GENERALIZATION, null)));

        assertThat(nodeValue(json, "beta", "x")).as("the second column of the first row").isEqualTo("276");
        assertThat(nodeValue(json, "sub", "x")).as("the sub-class takes its super-class's column")
                .isEqualTo("276");
        assertThat(nodeValue(json, "sub", "y")).as("and the row below it").isEqualTo("144");
    }

    /**
     * The box an is-a arrow points at is marked, so the client can draw its name in italics — the UML
     * convention for an abstract class, and the one thing that tells a reader which boxes the generalizations
     * below belong to.  Only the <em>source</em> of a generalization is marked: an association says nothing
     * about hierarchy, so neither of its ends is.
     */
    @Test
    void marksASuperClassSoItsNameIsDrawnInItalics() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("super", "Appointment", "g"), node("sub", "GroomAppointment", "g"),
                        node("other", "Invoice", "g")),
                List.of(new UmlDiagramLayout.Edge("super", "sub", UmlDiagramLayout.GENERALIZATION, "is a"),
                        new UmlDiagramLayout.Edge("super", "other", UmlDiagramLayout.ASSOCIATION, "owns")));

        assertThat(nodeValue(json, "super", "superclass")).isEqualTo("true");
        assertThat(nodeBody(json, "sub")).as("the sub-class is not a super-class")
                .doesNotContain("\"superclass\"");
        assertThat(nodeBody(json, "other")).as("an association marks neither end")
                .doesNotContain("\"superclass\"");
    }

    /** A chain of three is three rows, each one below the one before it. */
    @Test
    void putsAChainOfInheritanceOnConsecutiveRows() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("c", "GroomAppointment", "g"), node("b", "Appointment", "g"),
                        node("a", "Event", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.GENERALIZATION, null),
                        new UmlDiagramLayout.Edge("b", "c", UmlDiagramLayout.GENERALIZATION, null)));

        assertThat(nodeValue(json, "a", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "y")).isEqualTo("144");
        assertThat(nodeValue(json, "c", "y")).isEqualTo("264");
    }

    /**
     * Inheritance that runs in a circle has no "above" to draw, so the band falls back to one row — the
     * plain grid.  This is the "if possible" of the layering.
     */
    @Test
    void fallsBackToOneRowWhenTheInheritanceRunsInACircle() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.GENERALIZATION, null),
                        new UmlDiagramLayout.Edge("b", "a", UmlDiagramLayout.GENERALIZATION, null)));

        assertThat(nodeValue(json, "a", "y")).as("both on the first row").isEqualTo("24");
        assertThat(nodeValue(json, "b", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).as("side by side, as the plain grid would have them")
                .isEqualTo("276");
    }

    /**
     * An is-a edge that leaves the band cannot say what is above what inside it: a band is a sub-domain and
     * is laid out on its own, so a neighbour's classes do not push its own down.
     */
    @Test
    void ignoresAnIsAEdgeThatLeavesTheBand() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("super", "Appointment", "one"), node("sub", "GroomAppointment", "two")),
                List.of(new UmlDiagramLayout.Edge("super", "sub", UmlDiagramLayout.GENERALIZATION, null)));

        assertThat(nodeValue(json, "super", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "sub", "y")).as("the second band, one empty row below the first")
                .isEqualTo("264");
    }

    /** Only an is-a edge layers: an association says nothing about hierarchy, so the grid is unchanged. */
    @Test
    void doesNotLayerOnAnAssociation() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.ASSOCIATION, "owns")));

        assertThat(nodeValue(json, "a", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "y")).as("the same row").isEqualTo("24");
    }

    /**
     * The boxes are emitted in label order, whatever order they were placed in — so a box's z-order (and
     * the order a reader scans them in) does not depend on how the model happened to list its classes.
     */
    @Test
    void emitsTheBoxesInLabelOrder() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("z", "Zulu", "g"), node("a", "Alpha", "g")), List.of());

        assertThat(json.indexOf("\"id\":\"a\"")).isLessThan(json.indexOf("\"id\":\"z\""));
    }

    /**
     * Two classes can share a display label, so the order has to be <em>total</em>: equal labels are broken
     * by id, which is what makes the emitted order reproducible rather than dependent on the sort being
     * stable.
     */
    @Test
    void breaksATieBetweenEqualLabelsByTheirId() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("b", "Same", "g"), node("a", "Same", "g")), List.of());

        assertThat(json.indexOf("\"id\":\"a\"")).as("same label, so the id decides").isLessThan(
                json.indexOf("\"id\":\"b\""));
    }

    /**
     * The legend explains the box and the two line kinds, and then <b>one row per archetype the diagram
     * actually draws</b> — so it can neither name an archetype no box uses nor omit one that is on screen,
     * and the swatch is the very fill the box carries.
     */
    @Test
    void addsOneLegendRowPerArchetypeActuallyDrawn() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(new UmlDiagramLayout.Node("a", "Alpha", "g", List.of(), List.of(), "Place", "#c8e6c9"),
                        node("b", "Beta", "g"),
                        new UmlDiagramLayout.Node("c", "Gamma", "g", List.of(), List.of(), "Party", "#ffe0b2"),
                        new UmlDiagramLayout.Node("d", "Delta", "g", List.of(), List.of(), "Party", "#ffe0b2")),
                List.of());

        assertThat(json).contains("\"legend\":[{\"kind\":\"node\",");
        assertThat(count(json, "\"kind\":\"archetype\"")).as("Party is drawn twice but explained once")
                .isEqualTo(2);
        assertThat(json).contains("{\"kind\":\"archetype\",\"color\":\"#c8e6c9\",\"label\":\"Place\","
                + "\"description\":\"a Coad/Lefebvre archetype, which colours the box\"}");
        assertThat(json).contains("{\"kind\":\"archetype\",\"color\":\"#ffe0b2\",\"label\":\"Party\","
                + "\"description\":\"a Coad/Lefebvre archetype, which colours the box\"}");
        assertThat(json.indexOf("\"label\":\"Place\"")).as("in the order the boxes are emitted")
                .isLessThan(json.indexOf("\"label\":\"Party\""));
    }

    /**
     * The sub-domain overview draws each node as a UML <b>package</b>: the payload says so once, with
     * {@code "packages":true} in the header, and again on every node with {@code "kind":"Package"} — so the
     * client can branch on either without matching on the title.  The box itself is unchanged: a package
     * occupies exactly the rectangle a class box would.
     */
    @Test
    void marksTheSubDomainOverviewAsPackages() {
        final String json = UmlDiagramLayout.render("Sub-domain overview",
                List.of(node("a", "Inventory", "g", List.of("Order", "OrderLine"), List.of()),
                        node("b", "Billing", "g", List.of("Invoice"), List.of())),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.ASSOCIATION, "2")),
                true);

        assertThat(json).startsWith("{\"layout\":\"uml\",\"force\":true,\"packages\":true,");
        assertThat(nodeValue(json, "a", "kind")).isEqualTo("\"Package\"");
        assertThat(nodeValue(json, "b", "kind")).isEqualTo("\"Package\"");
        // The package's contents ride in the attributes slot — the classes that relate outside the
        // sub-domain — and no package carries methods, because a sub-domain has none.
        assertThat(nodeValue(json, "a", "attributes")).isEqualTo("[\"Order\",\"OrderLine\"]");
        assertThat(nodeValue(json, "a", "methods")).isEqualTo("[]");
        assertThat(nodeValue(json, "a", "w")).as("a package is drawn in the same rectangle a class box is")
                .isEqualTo("180");
    }

    /**
     * A package's content lines each carry the class row they stand for, so the client can make a name in
     * the package body a click-through to that class's own page.  A package is a <em>list</em> of rows
     * rather than one, which is why the pair belongs on the line and not on the package — and a line with
     * no row behind it is written as its name alone and drawn inert.
     */
    @Test
    void tiesEachPackageContentLineToTheRowItStandsFor() {
        final String json = UmlDiagramLayout.render("Sub-domain overview",
                List.of(new UmlDiagramLayout.Node("a", "Inventory", "g",
                                List.of("Order", "OrderLine"), List.of(), null, null, null, null, null,
                                List.of(new UmlDiagramLayout.Node.Content("Order", "domox.ClassCdd", 7L),
                                        new UmlDiagramLayout.Node.Content("OrderLine", null, null)),
                                null, null, List.of()),
                        new UmlDiagramLayout.Node("b", "Billing", "g")),
                List.of(), true);

        assertThat(nodeValue(json, "a", "contents")).isEqualTo(
                "[{\"name\":\"Order\",\"objectType\":\"domox.ClassCdd\",\"candidateId\":7},"
                        + "{\"name\":\"OrderLine\"}]");
        // The attributes slot keeps the plain names — the geometry and the drawing order read it — so the
        // two cannot disagree about what the body shows.
        assertThat(nodeValue(json, "a", "attributes")).isEqualTo("[\"Order\",\"OrderLine\"]");
        // A box that lists no contents is not given the key at all: a class box's JSON is untouched by it.
        assertThat(nodeBody(json, "b")).doesNotContain("contents");
    }

    /**
     * The overview's legend describes a <b>package</b>, not a class, and carries no archetype row: its boxes
     * are sub-domains, which have no Coad/Lefebvre archetype, so an archetype row would explain a colour no
     * box is painted in.
     */
    @Test
    void givesThePackageLegendOnTheOverview() {
        final String json = UmlDiagramLayout.render("Sub-domain overview",
                List.of(new UmlDiagramLayout.Node("a", "Inventory", "g", List.of("Order"), List.of(),
                                "Place", "#c8e6c9"),
                        new UmlDiagramLayout.Node("b", "Billing", "g", List.of(), List.of(),
                                "Party", "#ffe0b2")),
                List.of(), true);

        assertThat(json).contains("{\"kind\":\"node\",\"color\":\"#3498DB\",\"label\":\"Package\","
                + "\"description\":\"a sub-domain, listing the classes that relate to another sub-domain\"}");
        assertThat(json).doesNotContain("\"label\":\"Class\"");
        assertThat(count(json, "\"kind\":\"archetype\"")).as("a sub-domain has no archetype to explain")
                .isZero();
        assertThat(json).as("the two line rows still read the same").contains("\"label\":\"Association\"")
                .contains("\"label\":\"Generalization\"");
    }

    /**
     * The three-argument overload is a class diagram, and says nothing about packages at all — not even
     * {@code "packages":false}.  The key's presence is the mode, so a payload that carries it as {@code false}
     * would be a second way to state the same thing.
     */
    @Test
    void leavesTheClassFlavourUnmarkedAsPackages() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g")), List.of());

        assertThat(json).startsWith("{\"layout\":\"uml\",\"force\":true,\"title\":\"Demo\",");
        assertThat(json).doesNotContain("packages");
        assertThat(nodeValue(json, "a", "kind")).isEqualTo("\"Class\"");
        assertThat(json).contains("{\"kind\":\"node\",\"color\":\"#3498DB\",\"label\":\"Class\","
                + "\"description\":\"a class box, where the model puts it\"}");
    }
    // --- the row behind a box -------------------------------------------------

    /**
     * A box that stands for a domain row carries the pair the client clicks through on: the <b>Causeway</b>
     * {@code objectType} and the row's id.  The pair is the vocabulary the CRC diagrams already use
     * ({@code CandidateD3Graph}), so one client rule covers both pictures — and the object type is stated
     * by the caller rather than derived from the class name, because the URL
     * ({@code /wicket/object/<objectType>:<id>}) must name the type the framework knows.
     */
    @Test
    void marksABoxWithTheRowItStandsFor() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(new UmlDiagramLayout.Node("Store", "Store", "Inventory",
                        List.of("name: String"), List.of("browse(): void"),
                        "Party", "#ffe0b2", 42L, "domox.ClassCdd")),
                List.of());

        assertThat(nodeValue(json, "Store", "objectType")).isEqualTo("\"domox.ClassCdd\"");
        assertThat(nodeValue(json, "Store", "candidateId")).isEqualTo("42");
    }

    /**
     * A box with no row behind it — a package, or a diagram assembled from something other than the model's
     * own rows — carries <b>neither</b> key, so the client draws it inert rather than linking to half an
     * address.
     */
    @Test
    void leavesABoxWithNoRowBehindItInert() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("b", "Beta", "g", List.of(), List.of())),
                List.of());

        assertThat(nodeBody(json, "a")).doesNotContain("objectType").doesNotContain("candidateId");
        assertThat(nodeBody(json, "b")).doesNotContain("objectType").doesNotContain("candidateId");
        assertThat(count(json, "\"candidateId\"")).as("not on any node, and not in the legend").isZero();
    }

    /**
     * Half a target is no target: an id with no object type, or a type with no id, emits neither key.  A
     * URL built from half a pair would name a page that cannot exist, so the box is drawn inert instead.
     */
    @Test
    void ignoresHalfAStatedRow() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(new UmlDiagramLayout.Node("a", "Alpha", "g", List.of(), List.of(), null, null,
                                7L, null),
                        new UmlDiagramLayout.Node("b", "Beta", "g", List.of(), List.of(), null, null,
                                null, "domox.ClassCdd")),
                List.of());

        assertThat(count(json, "\"candidateId\"")).isZero();
        assertThat(count(json, "\"objectType\"")).isZero();
    }



    /**
     * The two archetype keys are independent — the writer states what the caller gave it — but a
     * <b>legend row needs both</b>, because the client's swatch is the box's own fill: an archetype with no
     * colour would name a swatch no box carries, and a colour with no archetype would draw an unlabelled
     * one.  ({@code ClassType} always supplies the pair together, so this is the writer's total behaviour
     * on a half-stated detail rather than a state the model produces.)
     */
    @Test
    void givesALegendRowOnlyToAnArchetypeThatIsDrawable() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"),
                        new UmlDiagramLayout.Node("b", "Beta", "g", List.of(), List.of(), "Party", null),
                        new UmlDiagramLayout.Node("c", "Gamma", "g", List.of(), List.of(), null, "#ffe0b2")),
                List.of());

        assertThat(nodeBody(json, "a")).doesNotContain("archetype").doesNotContain("color");
        assertThat(nodeValue(json, "b", "archetype")).as("the caller stated it, so it is serialised")
                .isEqualTo("\"Party\"");
        assertThat(nodeBody(json, "b")).as("but it has no colour to draw with").doesNotContain("color");
        assertThat(nodeValue(json, "c", "color")).isEqualTo("\"#ffe0b2\"");
        assertThat(nodeBody(json, "c")).as("and it has no archetype to name").doesNotContain("archetype");
        assertThat(count(json, "\"kind\":\"archetype\"")).as("neither is a legend row")
                .isZero();
    }

    /** The same id twice is <em>one</em> box — what PlantUML does with two classes of the same name. */
    @Test
    void drawsOneBoxForADuplicateId() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "g"), node("a", "Other", "g")), List.of());

        assertThat(count(json, "\"id\":\"a\"")).isEqualTo(1);
        assertThat(nodeValue(json, "a", "name")).as("the first name given for an id wins")
                .isEqualTo("\"Alpha\"");
    }

    /** A thin model must not make a diagram action fail: an empty diagram is an empty, tiny canvas. */
    @Test
    void toleratesAnEmptyDiagram() {
        final String json = UmlDiagramLayout.render("Empty", List.of(), List.of());

        assertThat(json).contains("\"canvas\":{\"width\":48,\"height\":48}");
        assertThat(json).contains("\"nodes\":[],\"links\":[]");
        assertThat(count(json, "\"kind\":\"archetype\"")).isZero();
    }

    /** A null title and a null node are tolerated — the title is drawn blank and the node is skipped. */
    @Test
    void toleratesANullTitleAndANullNode() {
        final String json = UmlDiagramLayout.render(null, Arrays.asList(null, node("a", "Alpha", "g")), List.of());

        assertThat(json).contains("\"title\":\"\"");
        assertThat(count(json, "\"id\":\"")).isEqualTo(1);
        assertThat(nodeValue(json, "a", "name")).isEqualTo("\"Alpha\"");
    }

    /**
     * A node whose member lists are {@code null} — a hand-built one — draws the plain box with two empty
     * compartments rather than failing: the layout is total, like everything else here.
     */
    /**
     * A node whose member lists are {@code null} — a hand-built one — draws the plain box with two empty
     * compartments rather than failing: the layout is total, like everything else here.
     */
    @Test
    void toleratesANodeWithNoMemberLists() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(new UmlDiagramLayout.Node("a", "Alpha", "g", null, null, null, null)), List.of());

        assertThat(nodeValue(json, "a", "w")).isEqualTo("180");
        assertThat(nodeValue(json, "a", "h")).isEqualTo("40");
        assertThat(nodeValue(json, "a", "attributes")).isEqualTo("[]");
        assertThat(nodeValue(json, "a", "methods")).isEqualTo("[]");
    }

    // -- the graph-layout engine (LayoutPort) ----------------------------------

    /**
     * A {@link LayoutPort} that answers with whatever the test tells it to and <b>records the graph it was
     * asked about</b>, so a test can pin both halves of the contract: what the engine is handed, and what
     * the picture does with what it returns.
     */
    private static final class FakeEngine implements LayoutPort {

        private final Function<Graph, Map<String, Pt>> answer;

        private Graph asked;

        FakeEngine(final Function<Graph, Map<String, Pt>> answer) {
            this.answer = answer;
        }

        @Override
        public Map<String, Pt> layout(final Graph graph) {
            this.asked = graph;
            return answer.apply(graph);
        }

        /** The graph this engine was asked to lay out, or {@code null} when it was never asked. */
        Graph asked() {
            return asked;
        }
    }

    /** An engine that places every box of the graph 1000 units apart on the diagonal, in graph order. */
    private static FakeEngine engineOnADiagonal() {
        return new FakeEngine(graph -> {
            final Map<String, Pt> centres = new LinkedHashMap<>();
            int at = 0;
            for (final LayoutPort.Node node : graph.nodes()) {
                centres.put(node.id(), new Pt(1000 + at * 1000, 2000 + at * 1000));
                at++;
            }
            return centres;
        });
    }

    /**
     * <b>The engine's geometry is the seed.</b>  When a port is supplied the boxes are centred on the
     * points it returns and the grid is not consulted at all — which is the whole point of the port: a
     * force-directed engine places connected boxes near one another, so the connectors are short and cross
     * little, where the grid only knows the order it was given.
     *
     * <p>The payload's coordinates are relative to the drawing's bounding box (the writer moves the origin
     * to its {@code PADDING}), so the assertion is on the <em>displacement</em> the engine chose: 1000
     * units apart on both axes.</p>
     */
    @Test
    void seedsTheBoxesWhereTheEnginePlacesThem() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.ASSOCIATION, "")),
                false, engineOnADiagonal());

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");               // the origin box
        assertThat(nodeValue(json, "a", "y")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).isEqualTo("1024");             // 1000 units right of it
        assertThat(nodeValue(json, "b", "y")).isEqualTo("1024");             // and 1000 below
        // 1180 x 1040 of boxes (two 180x40 boxes 1000 apart) plus the writer's 24-unit margin each side —
        // a canvas the grid would never have produced (two 180x40 boxes in one row is 480 x 128).
        assertThat(json).contains("\"canvas\":{\"width\":1228,\"height\":1088}");
    }

    /**
     * <b>The caller measures, the engine only places.</b>  The engine is handed each box's id and the
     * rectangle {@code UmlDiagramLayout} already sized for it, and nothing else — so the picture cannot end
     * up with a box drawn to one size and placed for another.  An edge is handed over only when both its
     * ends are drawn, because an engine told about a box nobody draws would lay the diagram out around it.
     */
    @Test
    void givesTheEngineEachBoxsMeasuredRectangleAndOnlyDrawableEdges() {
        final FakeEngine engine = engineOnADiagonal();
        UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one", List.of("id: Long"), List.of()),
                        node("b", "Beta", "one")),
                List.of(new UmlDiagramLayout.Edge("a", "b", UmlDiagramLayout.ASSOCIATION, ""),
                        new UmlDiagramLayout.Edge("a", "ghost", UmlDiagramLayout.ASSOCIATION, ""),
                        new UmlDiagramLayout.Edge("b", "b", UmlDiagramLayout.ASSOCIATION, "")),
                false, engine);

        assertThat(engine.asked()).as("the engine was asked").isNotNull();
        assertThat(engine.asked().nodes()).as("the box is handed over with its measured size")
                .containsExactly(new LayoutPort.Node("a", 180.0, 48.0), new LayoutPort.Node("b", 180.0, 40.0));
        assertThat(engine.asked().edges())
                .as("the edge to a box nobody draws, and the edge a box has to itself, are not")
                .containsExactly(new LayoutPort.Edge("a", "b"));
    }

    /** No engine wired in (a unit test, an offline guardrail) — the deterministic grid seed is used. */
    @Test
    void fallsBackToTheGridWhenThereIsNoEngine() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one")), List.of(),
                false, null);

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).isEqualTo("276");
    }

    /**
     * <b>All or nothing.</b>  A box the engine did not place would be left at the grid's position while
     * every other box sat where the engine put it, and a diagram half-placed by each reads as a mistake
     * rather than as a fallback — so a partial answer is discarded and the grid is used whole.
     */
    @Test
    void fallsBackToTheGridWhenTheEnginePlacesFewerThanEveryBox() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one")), List.of(),
                false, new FakeEngine(graph -> Map.of("a", new Pt(1000, 2000))));

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).as("the grid's second column, not the engine's canvas")
                .isEqualTo("276");
    }

    /**
     * <b>A layout is a decoration, not a requirement.</b>  A port that throws — a missing binary, a
     * timed-out process — must not turn a missing engine into a broken page, so the grid is used and the
     * picture is the one this class has always drawn.
     */
    @Test
    void fallsBackToTheGridWhenTheEngineFails() {
        final String json = UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "one")), List.of(),
                false, new FakeEngine(graph -> {
                    throw new IllegalStateException("no sfdp on this host");
                }));

        assertThat(nodeValue(json, "a", "x")).isEqualTo("24");
        assertThat(nodeValue(json, "b", "x")).isEqualTo("276");
    }

    /** An empty diagram asks no engine anything, and is still the empty canvas it always was. */
    @Test
    void doesNotAskTheEngineAboutAnEmptyDiagram() {
        final FakeEngine engine = engineOnADiagonal();
        final String json = UmlDiagramLayout.render("Empty", List.of(), List.of(), false, engine);

        assertThat(json).contains("\"canvas\":{\"width\":48,\"height\":48}");
        assertThat(engine.asked()).as("nothing to lay out, so nothing was asked").isNull();
    }

    /**
     * The engine lays the <b>whole</b> diagram out — the bands and the inheritance layering are the grid's
     * reading aids, not the engine's input.  A caller that wants them passes no port.
     */
    @Test
    void givesTheEngineOneGraphForTheWholeDiagramNotOnePerBand() {
        final FakeEngine engine = engineOnADiagonal();
        UmlDiagramLayout.render("Demo",
                List.of(node("a", "Alpha", "one"), node("b", "Beta", "two"), node("c", "Gamma", "two")),
                List.of(), false, engine);

        assertThat(engine.asked().nodes()).as("all three boxes, bands and all")
                .containsExactly(new LayoutPort.Node("a", 180.0, 40.0),
                        new LayoutPort.Node("b", 180.0, 40.0),
                        new LayoutPort.Node("c", 180.0, 40.0));
    }
}
