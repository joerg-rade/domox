package generate;

import domox.dom.AbstractEntity;
import domox.dom.crc.model.AttributeCdd;
import domox.dom.crc.model.AssociationType;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassIcon;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DddArchetype;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ResponsibilityCdd;
import domox.dom.crc.model.ResponsibilityParameter;
import domox.dom.crc.model.Review;
import domox.dom.crc.model.ReviewStatus;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import domox.dom.rdf.UmlDiagramLayout;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The review-aware export: what {@link ClassDiagram} draws, and what it refuses to draw.
 *
 * <p>Three rules are asserted here, because each one used to be missing from the export:</p>
 * <ul>
 *   <li>a class the review did not approve is not drawn;</li>
 *   <li>an approved class with no approved member is not drawn either — the "no empty boxes" rule
 *       ({@code ClassCdd#hasModelledContent()});</li>
 *   <li>a member, or an edge whose other end is unapproved, is not drawn.</li>
 * </ul>
 *
 * <p>The entities are built by hand (no database, no Causeway container): the predicates the exporter
 * relies on are plain state — a review with status {@code APPROVED}, a sub-domain reference — so a
 * unit test can establish them directly and assert on the rendered PlantUML text.</p>
 */
class ClassDiagramTest {

    private final ClassDiagram classUnderTest = new ClassDiagram();

    // --- the whole-model diagram ---------------------------------------------

    @Test
    void build_omitsClassesTheReviewDidNotApprove() {
        // given — one approved class and one with no review at all
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withApprovedResponsibility("Store")));
        model.classList.add(withApprovedResponsibility("Draft"));

        // when
        final String plantUml = classUnderTest.build(model);

        // then
        assertThat(plantUml).contains("class \"Store\"");
        assertThat(plantUml).doesNotContain("Draft");
    }

    @Test
    void build_omitsApprovedClassesWithNoApprovedContent() {
        // given — approved, but nothing approved inside it: an empty rectangle, so not drawn
        final DomainModel model = new DomainModel();
        model.classList.add(approved(empty("Ghost")));

        // when
        final String plantUml = classUnderTest.build(model);

        // then — a well-formed but empty diagram
        assertThat(plantUml).isEqualTo("@startuml\n@enduml");
    }

    @Test
    void build_omitsMembersTheReviewDidNotApprove() {
        // given — one approved and one unapproved member of each kind
        final ClassCdd store = empty("Store");
        store.attributeList.add(approved(new AttributeCdd("openingHours", "String")));
        store.attributeList.add(new AttributeCdd("draftAttribute", "String"));
        store.responsibilityList.add(approved(new ResponsibilityCdd("browse", List.of(), "void")));
        store.responsibilityList.add(new ResponsibilityCdd("draftOperation", List.of(), "void"));
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));

        // when
        final String plantUml = classUnderTest.build(model);

        // then
        assertThat(plantUml).contains("openingHours: String").contains("browse()");
        assertThat(plantUml).doesNotContain("draftAttribute").doesNotContain("draftOperation");
    }

    @Test
    void build_drawsAnEdgeOnlyBetweenTwoIncludedClasses() {
        // given — a material edge to Customer, and one to a class that was rejected
        final ClassCdd store = withApprovedResponsibility("Store");
        final ClassCdd customer = withApprovedResponsibility("Customer");
        final ClassCdd rejected = withApprovedResponsibility("Rejected");
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, customer));
        approved(collaboration(model, "ignores", store, rejected));
        model.classList.add(approved(store));
        model.classList.add(approved(customer));
        model.classList.add(rejected);

        // when
        final String plantUml = classUnderTest.build(model);

        // then
        assertThat(plantUml).contains("Store -> Customer: has");
        assertThat(plantUml).doesNotContain("Rejected");
    }

    @Test
    void build_omitsAnEdgeWhoseCollaboratorWasNotApproved() {
        // given — both ends approved, but the association itself rejected
        final ClassCdd store = withApprovedResponsibility("Store");
        final ClassCdd customer = withApprovedResponsibility("Customer");
        final DomainModel model = new DomainModel();
        collaboration(model, "has", store, customer);
        model.classList.add(approved(store));
        model.classList.add(approved(customer));

        // when
        final String plantUml = classUnderTest.build(model);

        // then — both boxes, no edge
        assertThat(plantUml).contains("class \"Store\"").contains("class \"Customer\"");
        assertThat(plantUml).doesNotContain("->");
    }

    @Test
    void build_includesAClassWhoseOnlyContentIsARelation() {
        // given — an empty body, but a material edge: the class is part of the model
        final ClassCdd store = withApprovedResponsibility("Store");
        final ClassCdd till = empty("Till");
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "uses", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final String plantUml = classUnderTest.build(model);

        // then
        assertThat(plantUml).contains("class \"Till\"").contains("Store -> Till: uses");
    }

    // --- the filtered model ---------------------------------------------------

    @Test
    void buildFiltered_dropsTheEmptyClassTheWholeModelKeeps() {
        // given — Store has content; Till is empty and only reached by a relation; CoreThing is empty but
        //         sits in the Core sub-domain, so the filter keeps it whatever it holds
        final ClassCdd store = withApprovedResponsibility("Store");
        final ClassCdd till = empty("Till");
        final ClassCdd coreThing = empty("CoreThing");
        coreThing.setSubDomain(subDomain("Core", SubDomainClassification.CORE));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "uses", store, till));
        approved(collaboration(model, "keeps", store, coreThing));
        model.classList.add(approved(store));
        model.classList.add(approved(till));
        model.classList.add(approved(coreThing));

        // when
        final String wholeModel = classUnderTest.build(model);
        final String filtered = classUnderTest.buildFiltered(model);

        // then — the whole model draws all three boxes; the filtered one drops the empty, non-Core box and
        // the connector that led to it
        assertThat(wholeModel).contains("class \"Till\"").contains("class \"CoreThing\"");
        assertThat(filtered).contains("class \"Store\"").contains("class \"CoreThing\"");
        assertThat(filtered).doesNotContain("Till").doesNotContain("uses");
    }

    @Test
    void graphFiltered_keepsTheBoxesTheWholeModelKeepsAndDropsTheEmptyOnes() {
        // given — a class with content, an empty connected one, and an empty one in Core
        final ClassCdd store = withApprovedResponsibility("Store");
        final ClassCdd till = empty("Till");
        final ClassCdd coreThing = empty("CoreThing");
        coreThing.setSubDomain(subDomain("Core", SubDomainClassification.CORE));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "uses", store, till));
        approved(collaboration(model, "keeps", store, coreThing));
        model.classList.add(approved(store));
        model.classList.add(approved(till));
        model.classList.add(approved(coreThing));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphFiltered(model);

        // then
        assertThat(graph.getTitle()).contains("filtered model");
        assertThat(graph.getNodes()).extracting(UmlDiagramLayout.Node::id)
                .containsExactlyInAnyOrder("Store", "CoreThing");
        assertThat(graph.getEdges()).as("the edge to the dropped box is dropped").hasSize(1);
    }

    /**
     * The export never butts an arrow against a class name — PlantUML would read the name's first
     * letter as a direction specifier and draw a phantom class instead.
     *
     * <p>This is the defect the two diagram tabs disagreed about: {@code Address==Recipient} lost the
     * {@code R} to PlantUML's <em>right</em> direction and rendered {@code ecipient} — a class the D3
     * view does not have, with the association aimed at it.  {@link CollaboratorCdd#toPlantUmlString()}
     * pads the arrow for all seven symbols (its own unit test covers that); this one pins the text the
     * whole diagram is assembled from, which is what PlantUML is handed.</p>
     */
    @Test
    void build_neverButtsAnArrowAgainstAClassName() {
        // given — a headless SYNONYM aimed at a name that begins with PlantUML's "right" letter
        final ClassCdd address = withApprovedResponsibility("Address");
        final ClassCdd recipient = withApprovedResponsibility("Recipient");
        final DomainModel model = new DomainModel();
        final CollaboratorCdd synonym = approved(collaboration(model, "sameAs", address, recipient));
        synonym.setType(AssociationType.SYNONYM);
        model.classList.add(approved(address));
        model.classList.add(approved(recipient));

        // when
        final String plantUml = classUnderTest.build(model);

        // then — both classes are drawn, and the arrow stands alone between two spaces
        assertThat(plantUml).contains("class \"Address\"").contains("class \"Recipient\"");
        assertThat(plantUml).contains("Address == Recipient: sameAs");
        assertThat(plantUml).doesNotContain("==Recipient");
    }

    // --- one diagram per sub-domain -------------------------------------------

    @Test
    void buildForSubDomain_drawsOnlyThatSubDomainsClasses() {
        // given — one class in each of two sub-domains
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));

        // when
        final String plantUml = classUnderTest.buildForSubDomain(model, "Inventory");

        // then
        assertThat(plantUml).contains("class \"Store\"");
        assertThat(plantUml).doesNotContain("Till");
    }

    @Test
    void buildForSubDomain_matchesTheNameCaseInsensitivelyAndTrimmed() {
        // given
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));

        // when / then — the name as a reviewer would type it, not as it is stored
        assertThat(classUnderTest.buildForSubDomain(model, "  inventory "))
                .contains("class \"Store\"");
    }

    @Test
    void buildForSubDomain_dropsEdgesThatLeaveTheSubDomain() {
        // given — one edge inside Inventory and one that crosses into Checkout
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd customer = withApprovedResponsibility("Customer",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        approved(collaboration(model, "serves", store, customer));
        model.classList.add(approved(store));
        model.classList.add(approved(till));
        model.classList.add(approved(customer));

        // when
        final String plantUml = classUnderTest.buildForSubDomain(model, "Inventory");

        // then — the inside edge is drawn; the crossing one belongs to the overview
        assertThat(plantUml).contains("Store -> Till: has");
        assertThat(plantUml).doesNotContain("Customer").doesNotContain("serves");
    }

    @Test
    void buildForSubDomain_withABlankName_drawsNothing() {
        // given — a blank name must select nothing, not everything
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));

        // when / then
        assertThat(classUnderTest.buildForSubDomain(model, "  ")).isEqualTo("@startuml\n@enduml");
        assertThat(classUnderTest.buildForSubDomain(model, null)).isEqualTo("@startuml\n@enduml");
    }

    @Test
    void subDomainNames_listsTheSubDomainsOfIncludedClasses_sortedAndDistinct() {
        // given — two classes in Checkout, one in Inventory, one approved-but-empty (no sub-domain)
        //         and one whose sub-domain belongs to a class that was not approved
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));
        model.classList.add(approved(withApprovedResponsibility("Receipt",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));
        model.classList.add(approved(withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(empty("Ghost")));
        model.classList.add(withApprovedResponsibility("Draft",
                subDomain("Draft Area", SubDomainClassification.UNCLASSIFIED)));

        // when / then — only the sub-domains that actually produce a diagram, in name order
        assertThat(classUnderTest.subDomainNames(model)).containsExactly("Checkout", "Inventory");
    }

    // --- the sub-domain overview ----------------------------------------------

    @Test
    void buildSubDomainOverview_aggregatesCrossSubDomainRelations() {
        // given — two collaborations Inventory -> Checkout and one the other way
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        approved(collaboration(model, "serves", store, till));
        approved(collaboration(model, "reportsTo", till, store));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final String plantUml = classUnderTest.buildSubDomainOverview(model);

        // then — one node per sub-domain, and one undirected edge carrying the count
        assertThat(plantUml).contains("class \"Inventory (CORE)\" as SD0");
        assertThat(plantUml).contains("class \"Checkout (SUPPORTING)\" as SD1");
        assertThat(plantUml).contains("SD0 --> SD1 : 3");
        assertThat(plantUml).doesNotContain("SD1 --> SD0");
    }

    @Test
    void buildSubDomainOverview_omitsRelationsInsideOneSubDomain() {
        // given — an edge between two classes of the same sub-domain
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd shelf = withApprovedResponsibility("Shelf",
                subDomain("Inventory", SubDomainClassification.CORE));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, shelf));
        model.classList.add(approved(store));
        model.classList.add(approved(shelf));

        // when
        final String plantUml = classUnderTest.buildSubDomainOverview(model);

        // then — one node, no edge: that relation belongs to the Inventory diagram
        assertThat(plantUml).contains("class \"Inventory (CORE)\" as SD0");
        assertThat(plantUml).doesNotContain("-->");
    }

    @Test
    void buildSubDomainOverview_showsClassesWithoutASubDomainAsUnassigned() {
        // given — one partitioned class and one the sub-domain pass has not reached
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd pet = withApprovedResponsibility("Pet");
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "caresFor", store, pet));
        model.classList.add(approved(store));
        model.classList.add(approved(pet));

        // when
        final String plantUml = classUnderTest.buildSubDomainOverview(model);

        // then — the gap is visible rather than silent
        assertThat(plantUml).contains("class \"Unassigned\" as SD1");
        assertThat(plantUml).contains("SD0 --> SD1 : 1");
    }

    // --- the D3 graph ---------------------------------------------------------

    /**
     * The D3 picture reads an {@code implements} the way it reads an {@code extends}: both are is-a edges,
     * so the implementing class is seeded <em>below</em> the interface it implements and carries the
     * arrowhead.  The PDF keeps PlantUML's dashed realization — it renders from {@code toPlantUmlString()},
     * not from this mapping.
     */
    @Test
    void graph_readsAnImplementationAsAnIsAEdge() {
        // given — an interface, and a class that implements it
        final ClassCdd identifiable = withApprovedResponsibility("Identifiable");
        final ClassCdd store = withApprovedResponsibility("Store");
        final DomainModel model = new DomainModel();
        final CollaboratorCdd implementsIt = approved(collaboration(model, "implements", store, identifiable));
        implementsIt.setType(AssociationType.IMPLEMENTATION);
        model.classList.add(approved(store));
        model.classList.add(approved(identifiable));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then — the edge reads from the interface, as a generalization
        assertThat(graph.getEdges()).containsExactly(
                new UmlDiagramLayout.Edge("Identifiable", "Store", UmlDiagramLayout.GENERALIZATION, "implements"));
    }

    /**
     * The picture draws the distinction the model records: a dependency keeps its own kind (the client
     * dashes the line) and an aggregation its own (the client opens the line with a diamond at the whole).
     * Both used to be collapsed into a plain association, so a reviewer read the word on the entity page
     * and then saw two identical grey lines in the diagram — which is the defect this mapping fixes.
     *
     * <p>The model's own direction is kept for both: the diamond belongs at the <em>source</em>, which is
     * the whole, and a dependency points from what uses at what is used.</p>
     */
    @Test
    void graph_keepsTheNotationOfADependencyAndAnAggregation() {
        // given — the same two classes related twice, once each way
        final ClassCdd report = withApprovedResponsibility("Report");
        final ClassCdd user = withApprovedResponsibility("User");
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "uses", report, user)).setType(AssociationType.DEPENDENCY);
        approved(collaboration(model, "owns", report, user)).setType(AssociationType.AGGREGATION);
        model.classList.add(approved(report));
        model.classList.add(approved(user));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then — each its own kind, both in the model's direction
        assertThat(graph.getEdges()).containsExactly(
                new UmlDiagramLayout.Edge("Report", "User", UmlDiagramLayout.DEPENDENCY, "uses"),
                new UmlDiagramLayout.Edge("Report", "User", UmlDiagramLayout.AGGREGATION, "owns"));
    }

    /**
     * A class the model only <em>uses</em> as an operation's argument type is kept by the filtered view
     * (its box is drawn) but is not an end of any collaboration, so nothing joined it to the class that
     * uses it — it was drawn and floating.  The export now joins the two with a <b>dependency</b>, labelled
     * with the operation's own name, reading the same "used as an argument type" the filter reads
     * ({@code model.responsibilityList} → {@code approvedParameters()}).
     */
    @Test
    void graphFiltered_joinsAClassUsedOnlyAsAnArgumentTypeToTheClassThatUsesIt() {
        // given — Store.sell(till: Till), and Till has no content of its own
        final ClassCdd store = empty("Store");
        final ClassCdd till = empty("Till");
        final DomainModel model = new DomainModel();
        final ResponsibilityCdd sell = approved(new ResponsibilityCdd(
                "sell", List.of(approved(new ResponsibilityParameter("till", "Till"))), "void"));
        sell.classCdd = store;
        store.responsibilityList.add(sell);
        model.responsibilityList.add(sell);
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphFiltered(model);

        // then — Till is drawn (kept as an argument type) and joined to Store by the operation's name
        assertThat(graph.getNodes()).anyMatch(node -> node.id().equals("Till"));
        assertThat(graph.getEdges()).containsExactly(
                new UmlDiagramLayout.Edge("Store", "Till", UmlDiagramLayout.DEPENDENCY, "sell"));
    }

    /**
     * The dependency is added only where a line is missing: a class already joined to the user by a
     * collaboration does not gain a second line because an operation also takes it as an argument type.
     */
    @Test
    void graphFiltered_doesNotAddAnArgumentTypeEdgeWhenACollaborationAlreadyJoinsThePair() {
        // given — Store owns Till, and Store.sell also takes till: Till
        final ClassCdd store = empty("Store");
        final ClassCdd till = empty("Till");
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "owns", store, till));
        final ResponsibilityCdd sell = approved(new ResponsibilityCdd(
                "sell", List.of(approved(new ResponsibilityParameter("till", "Till"))), "void"));
        sell.classCdd = store;
        store.responsibilityList.add(sell);
        model.responsibilityList.add(sell);
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphFiltered(model);

        // then — only the collaboration's own line, no duplicate dependency
        assertThat(graph.getEdges()).containsExactly(
                new UmlDiagramLayout.Edge("Store", "Till", UmlDiagramLayout.ASSOCIATION, "owns"));
    }
    /**
     * Classes that collaborate are laid out next to one another, not wherever their names happen to fall.
     *
     * <p>The layout engine fills its grid row by row <em>in the node order</em>, so the distance between
     * two boxes in the picture is the distance between their positions in this list.  Alphabetical order
     * ignores collaboration entirely: a class and its collaborator whose names begin with different
     * letters landed in different columns, so the connector between them ran across every box in between
     * — and crossed every connector that did the same.  This is the defect the connectivity ordering
     * fixes, and the assertion is the property itself: two collaborators' positions differ by one.</p>
     *
     * <p>Only the order <em>inside</em> a band may change.  The sub-domain bands stay contiguous and in
     * their own order, so the picture is still one visible block per sub-domain — asserted here too,
     * because packing collaborators together must not be allowed to interleave two sub-domains.</p>
     */
    @Test
    void graph_putsCollaboratingClassesNextToEachOtherInsideTheirBand() {
        // given — five Inventory classes whose two collaborators are alphabetically the furthest apart
        // (Alpha and Epsilon), plus a Checkout class so the band boundary is exercised as well
        final ClassCdd alpha = withApprovedResponsibility("Alpha", subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd beta = withApprovedResponsibility("Beta", subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd gamma = withApprovedResponsibility("Gamma", subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd delta = withApprovedResponsibility("Delta", subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd epsilon = withApprovedResponsibility("Epsilon", subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till", subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", alpha, epsilon));   // inside the band: shortenable
        approved(collaboration(model, "has", alpha, till));      // leaves the band: not shortenable
        for (final ClassCdd clazz : List.of(alpha, beta, gamma, delta, epsilon, till)) {
            model.classList.add(approved(clazz));
        }

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then — alphabetical order would put Alpha first and Epsilon last, four boxes apart
        final List<String> order = graph.getNodes().stream().map(UmlDiagramLayout.Node::id).toList();
        assertThat(Math.abs(order.indexOf("Alpha") - order.indexOf("Epsilon")))
                .as("Alpha and Epsilon collaborate, so nothing may sit between them: %s", order)
                .isEqualTo(1);
        // ...and the bands are untouched: Checkout's single class, then Inventory's five contiguous ones
        assertThat(order.getFirst()).isEqualTo("Till");
        assertThat(order.subList(1, order.size()))
                .containsExactlyInAnyOrder("Alpha", "Beta", "Gamma", "Delta", "Epsilon");
    }

    /**
     * A class box states the row it stands for — its id, and its <b>Causeway</b> object type — so the
     * picture can make the class name a click-through to that class's own page.  The object type is read
     * from {@link Candidate#getObjectType()} (the {@code @Named} value the framework knows), never from the
     * Java class name: a click-through URL that names the wrong type fails on the server, and it fails
     * silently — the box simply does not open.
     */
    @Test
    void graph_tiesEachClassBoxToTheRowItStandsFor() {
        // given — an approved class with an id, as the database would give it
        final ClassCdd store = withApprovedResponsibility("Store");
        setId(store, 42L);
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then
        final UmlDiagramLayout.Node box = nodeNamed(graph, "Store");
        assertThat(box.candidateId()).isEqualTo(42L);
        assertThat(box.objectType()).isEqualTo("domox.ClassCdd");
    }

    /**
     * A method line is <b>split so its parts can be links</b>: the method name opens the operation's own
     * row, an argument type opens the class it names, and the punctuation and the parameter's own name link
     * nowhere.  The pieces concatenate back to the line the export renders, so the box the server sized for
     * that line still fits what the client draws.
     */
    @Test
    void graph_splitsAMethodLineIntoItsLinkableParts() {
        // given — Store.notify(message: Till), with Till a class of the same diagram, all with ids
        final ClassCdd store = empty("Store");
        final ClassCdd till = withApprovedResponsibility("Till");
        setId(store, 42L);
        setId(till, 7L);
        // the parameter is approved too — an unreviewed parameter does not render (P9)
        final ResponsibilityParameter message =
                approved(new ResponsibilityParameter("message", "Till"));
        final ResponsibilityCdd notify = new ResponsibilityCdd("notify", List.of(message), "void");
        setId(notify, 11L);
        store.responsibilityList.add(approved(notify));
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then — the plain line is the export's own, and the pieces are its parts
        final UmlDiagramLayout.Node box = nodeNamed(graph, "Store");
        assertThat(box.methods()).containsExactly("notify(message: Till)");
        final UmlDiagramLayout.MethodLine line = box.methodSegments().getFirst();
        assertThat(line.text())
                .as("the pieces concatenate back to the line the export renders")
                .isEqualTo("notify(message: Till)");
        assertThat(line.segments()).extracting(UmlDiagramLayout.MethodLine.Segment::text)
                .containsExactly("notify", "(", "message: ", "Till", ")");
        // the method name opens the operation's own row — not the class the box stands for
        final UmlDiagramLayout.MethodLine.Segment name = line.segments().getFirst();
        assertThat(name.objectType()).isEqualTo("domox.ResponsibilityCdd");
        assertThat(name.candidateId()).isEqualTo(11L);
        // the argument type opens the class it names
        final UmlDiagramLayout.MethodLine.Segment type = line.segments().get(3);
        assertThat(type.objectType()).isEqualTo("domox.ClassCdd");
        assertThat(type.candidateId()).isEqualTo(7L);
        // and the punctuation and the parameter's own name link nowhere
        assertThat(line.segments().get(1).objectType()).isNull();
        assertThat(line.segments().get(2).objectType()).isNull();
    }

    /**
     * A type that names no class of the diagram — a primitive, {@code void}, or a class the review left
     * out — is drawn as plain text, so the picture never links to a page that is not in the drawing.
     */
    @Test
    void graph_leavesATypeWithNoClassInTheDiagramAsPlainText() {
        // given — Store.notify(count: int): void, with no class called "int"
        final ClassCdd store = empty("Store");
        setId(store, 42L);
        final ResponsibilityParameter count =
                approved(new ResponsibilityParameter("count", "int"));
        final ResponsibilityCdd notify = new ResponsibilityCdd("notify", List.of(count), "void");
        setId(notify, 11L);
        store.responsibilityList.add(approved(notify));
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then — only the method name links; the primitive type and the punctuation do not
        final UmlDiagramLayout.MethodLine line = nodeNamed(graph, "Store").methodSegments().getFirst();
        assertThat(line.text()).isEqualTo("notify(count: int)");
        assertThat(line.segments()).filteredOn(segment -> segment.objectType() != null)
                .extracting(UmlDiagramLayout.MethodLine.Segment::text)
                .containsExactly("notify");
    }

    /**
     * A class box states the DDD identity the class was classified as — the {@code <<stereotype>>} the
     * picture draws above the name.  It is read off the row's own {@code dddArchetype} (suggested during
     * ingestion), so the picture and the classifier cannot disagree, and the label is the enum's own
     * ({@code Value Object}, not {@code VALUE_OBJECT}) — the string the client wraps in guillemets.
     */
    @Test
    void graph_tiesEachClassBoxToItsDddArchetype() {
        // given — an approved class the classifier called a value object
        final ClassCdd store = withApprovedResponsibility("Store");
        store.dddArchetype = DddArchetype.VALUE_OBJECT;
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then
        assertThat(nodeNamed(graph, "Store").dddArchetype()).isEqualTo("Value Object");
    }

    /**
     * A class box carries the <b>semantic icon</b> a reviewer assigned to it — the FontAwesome name (the
     * tooltip) and the glyph's hex codepoint (what the picture draws in the name compartment).  It is read
     * off the row's own {@code icon}, so the picture and the assignment cannot disagree, and a class with
     * no icon carries neither, so the client draws none.
     */
    @Test
    void graph_tiesEachClassBoxToItsReviewerAssignedIcon() {
        // given — an approved class a reviewer tagged as a person in a role, and one left untagged
        final ClassCdd store = withApprovedResponsibility("Store");
        store.setIcon(ClassIcon.USER_TIE);
        final ClassCdd shelf = withApprovedResponsibility("Shelf");
        final DomainModel model = new DomainModel();
        model.classList.add(approved(store));
        model.classList.add(approved(shelf));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graph(model);

        // then
        final UmlDiagramLayout.Node tagged = nodeNamed(graph, "Store");
        assertThat(tagged.iconName()).isEqualTo("user-tie");
        assertThat(tagged.iconGlyph())
                .as("the glyph travels as its lowercase hex codepoint, not as a literal character")
                .isEqualTo("f508");
        final UmlDiagramLayout.Node untagged = nodeNamed(graph, "Shelf");
        assertThat(untagged.iconName()).isNull();
        assertThat(untagged.iconGlyph()).isNull();
    }

    // --- the sub-domain overview's D3 graph -----------------------------------

    /**
     * The overview's graph is marked as <b>packages</b>, so the client draws each node as a UML package
     * symbol rather than as a class box — the one thing that tells this picture apart from the other two,
     * which share every other field with it.  It is carried on the graph, not inferred from the title.
     */
    @Test
    void graphOverview_marksTheGraphAsPackages() {
        // given — two sub-domains with one relation between them
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then
        assertThat(graph.getPackages()).isTrue();
        assertThat(graph.getTitle()).endsWith("sub-domain overview");
        assertThat(graph.getNodes()).extracting(UmlDiagramLayout.Node::id)
                .containsExactly("Inventory (CORE)", "Checkout (SUPPORTING)");
    }

    /**
     * A package lists the classes of its sub-domain that take part in a relation <em>leaving</em> it — the
     * classes the connectors between packages actually belong to, so a reader can see what an edge stands
     * for without opening the sub-domain's own diagram.  A class that relates only to its own neighbours
     * says nothing about how the packages fit together, so it is left out.
     */
    @Test
    void graphOverview_listsOnlyTheOutwardClassesOfEachPackage() {
        // given — Inventory: Store and Shelf, where only Store reaches out; Checkout: Till
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd shelf = withApprovedResponsibility("Shelf",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, shelf));      // inside Inventory: not package content
        approved(collaboration(model, "has", store, till));       // leaves Inventory
        approved(collaboration(model, "reportsTo", till, store)); // leaves Checkout
        model.classList.add(approved(store));
        model.classList.add(approved(shelf));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then — each package carries its outward classes in the attributes slot, sorted; no methods, and
        // the aggregated edge is unchanged by any of it
        final UmlDiagramLayout.Node inventory = nodeNamed(graph, "Inventory (CORE)");
        assertThat(inventory.attributes()).as("Shelf relates only inside its own sub-domain")
                .containsExactly("Store");
        assertThat(inventory.methods()).isEmpty();
        assertThat(nodeNamed(graph, "Checkout (SUPPORTING)").attributes()).containsExactly("Till");
        assertThat(graph.getEdges()).containsExactly(new UmlDiagramLayout.Edge(
                "Inventory (CORE)", "Checkout (SUPPORTING)", UmlDiagramLayout.ASSOCIATION, "2",
                // The count travels with what it counts: the two collaborations it stands for, one line
                // each, sorted so the list does not follow the model's own collaboration order.
                List.of("Store has Till", "Till reportsTo Store")));
    }

    /**
     * An overview connector carries the collaborations its count stands for — the list the client shows in
     * the connector's infobox.  Without it the reader sees "2" and cannot tell which two relations it
     * means, which is the question a count raises and cannot answer.
     *
     * <p>Each line is built from the collaboration's <em>own</em> rows, not from the two packages, and the
     * two are produced in the same pass, so the number and its explanation cannot disagree.</p>
     */
    @Test
    void graphOverview_tiesEachConnectorToTheCollaborationsItsCountStandsFor() {
        // given — two relations leaving Inventory for Checkout, in the opposite order to their labels
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final ClassCdd receipt = withApprovedResponsibility("Receipt",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "reportsTo", till, store));
        approved(collaboration(model, "has", store, receipt));
        model.classList.add(approved(store));
        model.classList.add(approved(till));
        model.classList.add(approved(receipt));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then — the count and its explanation, in the same place and in the same order
        final UmlDiagramLayout.Edge edge = graph.getEdges().getFirst();
        assertThat(edge.label()).isEqualTo("2");
        assertThat(edge.members()).containsExactly("Store has Receipt", "Till reportsTo Store");
    }

    /**
     * A connector that stands for exactly one collaboration says so too — the overview's edges are the
     * count's <em>only</em> home, so an edge with a member list of one is not the same case as an edge with
     * none, and the client's hover box is drawn from the list rather than from the count.
     */
    @Test
    void graphOverview_givesASingleCollaborationConnectorItsOneLine() {
        // given
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then
        final UmlDiagramLayout.Edge edge = graph.getEdges().getFirst();
        assertThat(edge.label()).isEqualTo("1");
        assertThat(edge.members()).containsExactly("Store has Till");
    }

    /**
     * A connector that is not the overview's — one line per collaboration — carries no member list at all,
     * so the client draws no hover box over it: the label already <em>is</em> the relation.
     */
    @Test
    void graphOfAClassDiagram_givesItsConnectorsNoMemberList() {
        // given
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Inventory", SubDomainClassification.CORE));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphForSubDomain(model, "Inventory");

        // then
        assertThat(graph.getEdges()).isNotEmpty()
                .allSatisfy(edge -> assertThat(edge.members()).isEmpty());
    }

    /**
     * The overview's packages are <em>sub-domains</em>, not rows: they carry no click-through target, so
     * the client draws them inert.  A package that linked somewhere would have to pick an arbitrary class
     * of the sub-domain to link to, which is not what the reader clicked.
     */
    @Test
    void graphOverview_leavesItsPackagesWithoutAClickThroughTarget() {
        // given — two sub-domains with one relation between them
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then
        assertThat(graph.getNodes()).isNotEmpty().allSatisfy(node -> {
            assertThat(node.candidateId()).isNull();
            assertThat(node.objectType()).isNull();
        });
    }

    /**
     * The overview's packages are sub-domains, not classes, so they carry no DDD identity either: a
     * sub-domain is not an entity or a value object, and a {@code <<stereotype>>} on the package would name
     * something that is not a class at all.  Only a class box states one (see
     * {@code graph_tiesEachClassBoxToItsDddArchetype}).
     */
    @Test
    void graphOverview_leavesItsPackagesWithoutADddArchetype() {
        // given — two sub-domains with one relation between them
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then
        assertThat(graph.getNodes()).isNotEmpty()
                .allSatisfy(node -> assertThat(node.dddArchetype()).isNull());
    }

    /**
     * Every line a package lists states the class row it stands for — the pair the picture links on — so a
     * click on a name in the package body opens that class's own page.  The <em>package</em> still carries
     * none: it is a sub-domain, and a click on it could mean no single row.  The object type is the
     * <b>Causeway</b> one, read back from {@code @Named}, or the URL would name a type the framework does
     * not know.
     */
    @Test
    void graphOverview_tiesEachContentLineToTheClassItStandsFor() {
        // given — Inventory reaches out to Checkout through Store, with ids as the database would give them
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        setId(store, 42L);
        setId(till, 43L);
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);

        // then
        final UmlDiagramLayout.Node inventory = nodeNamed(graph, "Inventory (CORE)");
        assertThat(inventory.contents()).hasSize(1);
        assertThat(inventory.contents().getFirst().name()).isEqualTo("Store");
        assertThat(inventory.contents().getFirst().objectType()).isEqualTo("domox.ClassCdd");
        assertThat(inventory.contents().getFirst().candidateId()).isEqualTo(42L);
        final UmlDiagramLayout.Node checkout = nodeNamed(graph, "Checkout (SUPPORTING)");
        assertThat(checkout.contents()).hasSize(1);
        assertThat(checkout.contents().getFirst().name()).isEqualTo("Till");
        assertThat(checkout.contents().getFirst().candidateId()).isEqualTo(43L);
        assertThat(inventory.candidateId()).as("a package is a sub-domain, not a row").isNull();
        assertThat(inventory.objectType()).isNull();
    }

    // --- the offline dump the report consumes ---------------------------------

    /**
     * Writes the assembled <b>overview</b> payload where {@code scripts/uml-diagram-report.py --check} can
     * read it, so the one flavour the report otherwise had no sample of — {@code "packages":true}, whose
     * package bodies must each state the class row they stand for — is measured offline beside the static
     * diagrams.  The report fails on an unpaired content line; this test only guarantees the sample exists.
     */
    @Test
    void dumpsTheAssembledOverviewPayloadForOfflineAnalysis() throws Exception {
        // given — Inventory reaches out to Checkout through Store, with ids as the database would give them
        final ClassCdd store = withApprovedResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE));
        final ClassCdd till = withApprovedResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING));
        setId(store, 42L);
        setId(till, 43L);
        final DomainModel model = new DomainModel();
        approved(collaboration(model, "has", store, till));
        model.classList.add(approved(store));
        model.classList.add(approved(till));

        // when — the same payload the panel ships to the browser
        final ClassDiagram.Graph graph = classUnderTest.graphOverview(model);
        final String payload = UmlDiagramLayout.render(
                graph.getTitle(), graph.getNodes(), graph.getEdges(), graph.getPackages());

        // then — the dump is written (surefire's working directory is the module root)
        final Path dumpDir = Path.of("target", "uml-payloads");
        Files.createDirectories(dumpDir);
        final Path dump = dumpDir.resolve("sub-domain-overview.json");
        Files.writeString(dump, payload);
        assertThat(dump).exists();
        assertThat(Files.readString(dump)).contains("\"packages\":true").contains("\"contents\"");
    }

    // --- helpers --------------------------------------------------------------

    /** Gives a hand-built entity the id the database would have given it. */
    private static void setId(final AbstractEntity entity, final long id) {
        try {
            final java.lang.reflect.Field field = AbstractEntity.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, id);
        } catch (final Exception e) {
            throw new RuntimeException("failed to set id on " + entity, e);
        }
    }

    /** The graph's node with the given id — the overview labels each package with its sub-domain. */
    private static UmlDiagramLayout.Node nodeNamed(final ClassDiagram.Graph graph, final String id) {
        return graph.getNodes().stream().filter(node -> node.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no node " + id + " in " + graph.getTitle()));
    }

    /** A class with no members at all. */
    private static ClassCdd empty(final String name) {
        return new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    }

    /** A class whose single responsibility is approved — so the class has modelled content. */
    private static ClassCdd withApprovedResponsibility(final String name) {
        return withApprovedResponsibility(name, null);
    }

    /** As above, assigned to {@code subDomain} (which may be {@code null}). */
    private static ClassCdd withApprovedResponsibility(final String name, final SubDomain subDomain) {
        final ClassCdd clazz = empty(name);
        clazz.setSubDomain(subDomain);
        clazz.responsibilityList.add(approved(new ResponsibilityCdd("run", List.of(), "void")));
        return clazz;
    }

    /** A sub-domain reference; {@code classification} may be {@code null} on a detached instance. */
    private static SubDomain subDomain(final String name, final SubDomainClassification classification) {
        final SubDomain subDomain = new SubDomain();
        subDomain.setName(name);
        subDomain.setClassification(classification);
        return subDomain;
    }

    /**
     * Registers a collaboration the way ingestion does — on its <em>source</em> and on the
     * <em>model</em> — so the test model mirrors the real one ({@code CollaboratorCandidates}).  The
     * model's list is what {@code ModelContent} reads: it is the only place both ends are visible.
     */
    private static CollaboratorCdd collaboration(final DomainModel model, final String name,
                                                 final ClassCdd source, final ClassCdd target) {
        final CollaboratorCdd collaboration = new CollaboratorCdd(name, source, target);
        source.addCollaborator(collaboration);
        model.collaboratorList.add(collaboration);
        return collaboration;
    }

    /** Approves a candidate by attaching an {@code APPROVED} review to it. */
    private static <T extends Candidate> T approved(final T candidate) {
        final Review review = new Review();
        review.setCandidate(candidate);
        review.setStatus(ReviewStatus.APPROVED);
        review.setUser("agent");
        review.setCreatedAt(Timestamp.from(Instant.now()));
        candidate.getReviews().add(review);
        return candidate;
    }
}
