package domox.dom.crc.service;
import domox.dom.crc.model.AttributeCdd;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.CollaboratorCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ResponsibilityCdd;
import domox.dom.crc.model.ResponsibilityParameter;
import domox.dom.crc.model.Review;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.crc.model.ReviewStatus;
import domox.dom.crc.model.SubDomain;
import domox.dom.crc.model.SubDomainClassification;
import domox.dom.requirements.Corpus;
import domox.dom.requirements.CorpusRepository;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.value.Blob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DomainModelsTest {

    private DomainModels classUnderTest;

    @Mock
    RepositoryService mockRepositoryService;

    @Mock
    Reviews mockReviews;

    @Mock
    CorpusRepository mockCorpusRepository;

    @BeforeEach
    public void setUp() {
        classUnderTest = new DomainModels(mockRepositoryService, mockReviews, mockCorpusRepository, null);
    }

    @Test
    void umlClassDiagram_drawsClassesAndAssociations() {
        // given — an approved class with approved members, and a material association to a second class
        final List<AttributeCdd> attributeList = new ArrayList<>();
        attributeList.add(approved(new AttributeCdd("property1", "int")));
        attributeList.add(approved(new AttributeCdd("property2", "Integer")));

        final List<ResponsibilityParameter> inputTypeList = new ArrayList<>();
        inputTypeList.add(approved(new ResponsibilityParameter("venirIci", "String")));
        inputTypeList.add(approved(new ResponsibilityParameter("toutSuit", "Boolean")));
        final String outputType = Integer.class.getSimpleName();
        final List<ResponsibilityCdd> responsibilityList = new ArrayList<>();
        responsibilityList.add(approved(new ResponsibilityCdd("ordre", inputTypeList, outputType)));

        final ClassCdd clazz1 = new ClassCdd("Alice", attributeList, responsibilityList, new ArrayList<>());
        approved(clazz1);
        final ClassCdd clazz2 = new ClassCdd("Bob", new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        clazz2.setClassType(ClassType.ROLE);
        approved(clazz2);

        final DomainModel domainModel = classUnderTest.create();
        final CollaboratorCdd association = approved(collaboration(domainModel, "command", clazz1, clazz2));
        association.setTargetCardinality("2");
        domainModel.classList.add(clazz1);
        domainModel.classList.add(clazz2);

        // when
        final UmlClassDiagram result =
                classUnderTest.umlClassDiagram(domainModel, UmlClassDiagram.KIND_MODEL, null);

        // then — the payload the D3 panel draws: one box per class, the members in their compartments,
        // and the association as a link
        final String payload = result.getD3Graph();
        assertThat(domainModel.classList).hasSize(2);
        assertThat(payload).contains("\"force\":true");
        assertThat(payload).contains("\"id\":\"Alice\"").contains("\"id\":\"Bob\"");
        assertThat(payload).as("the approved attributes are the box's attribute lines")
                .contains("\"attributes\":[\"property1: int\",\"property2: Integer\"]");
        assertThat(payload).as("the approved responsibility is the box's method line")
                .contains("\"methods\":[\"ordre(venirIci: String, toutSuit: Boolean): Integer\"]");
        assertThat(payload).as("the association is drawn").contains("\"kind\":\"association\"");
        assertThat(result.namedD3Graph()).as("and the label says which diagram this is").isEqualTo("Whole model");
    }

    // --- one diagram per sub-domain, and the overview -------------------------

    @Test
    void umlClassDiagram_drawsOnlyThatSubDomain() {
        // given — one class in each of two sub-domains
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(withResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));

        // when
        final UmlClassDiagram result =
                classUnderTest.umlClassDiagram(model, UmlClassDiagram.KIND_SUB_DOMAIN, "Inventory");

        // then — the payload draws one box, and the label names the sub-domain the reader is looking at
        assertThat(result.getD3Graph()).contains("\"id\":\"Store\"").doesNotContain("\"id\":\"Till\"");
        assertThat(result.namedD3Graph()).isEqualTo("Sub-domain: Inventory");
    }

    @Test
    void umlClassDiagram_drawsSubDomainOverviewNodesAndCrossEdges() {
        // given — a relation that crosses from Inventory into Checkout
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE)));
        final ClassCdd till = approved(withResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING)));
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);

        // when
        final UmlClassDiagram result =
                classUnderTest.umlClassDiagram(model, UmlClassDiagram.KIND_SUB_DOMAIN_OVERVIEW, null);

        // then — one node per sub-domain (labelled with its classification), one edge, labelled with the
        // number of collaborations it stands for
        final String payload = result.getD3Graph();
        assertThat(payload).contains("\"id\":\"Inventory (CORE)\"").contains("\"id\":\"Checkout (SUPPORTING)\"");
        assertThat(payload).contains("\"kind\":\"association\"").contains("\"label\":\"1\"");
        assertThat(result.namedD3Graph()).isEqualTo("Sub-domain overview");
    }

    // --- every diagram at once, one tab per sub-domain -------------------------

    @Test
    void showUmlDiagrams_offersTheOverviewOneTabPerSubDomainTheWholeModelAndTheFilteredModel() {
        // given — one class in each of two sub-domains, named out of order
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(withResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));

        // when
        final UmlDiagramSet result = classUnderTest.showUmlDiagrams(model);

        // then — the reader's order: the map first, then the sub-domains in name order, the whole model
        // and the filtered model last
        assertThat(result.tabNames()).containsExactly(
                UmlDiagramSet.TAB_SUB_DOMAIN_OVERVIEW, "Checkout", "Inventory",
                UmlDiagramSet.TAB_WHOLE_MODEL, UmlDiagramSet.TAB_FILTERED_MODEL);
        assertThat(result.title()).contains("UML class diagrams");
    }

    @Test
    void showUmlDiagrams_givesEachTabItsOwnDiagram() {
        // given — one class in each of two sub-domains
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(withResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));
        final UmlDiagramSet result = classUnderTest.showUmlDiagrams(model);

        // when / then — a sub-domain tab draws only its own class, and the overview draws the sub-domains
        assertThat(result.payloadOf("Inventory")).contains("\"id\":\"Store\"").doesNotContain("\"id\":\"Till\"");
        assertThat(result.payloadOf(UmlDiagramSet.TAB_SUB_DOMAIN_OVERVIEW))
                .contains("\"id\":\"Inventory (CORE)\"");

        // the whole model is drawn on its own tab AND on the property that is the fallback for the page
        final String wholeModel = result.payloadOf(UmlDiagramSet.TAB_WHOLE_MODEL);
        assertThat(wholeModel).contains("\"id\":\"Store\"").contains("\"id\":\"Till\"");
        assertThat(result.getWholeModelGraph()).as("the fallback property is the same payload as the whole-model tab")
                .isEqualTo(wholeModel);
    }

    @Test
    void showUmlDiagrams_drawsTheFilteredModelWithoutTheClassThatCarriesNothing() {
        // given — a class with content, and an empty one a relation touches (so the whole model keeps it)
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store", null));
        final ClassCdd till = approved(empty("Till"));
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);
        final UmlDiagramSet result = classUnderTest.showUmlDiagrams(model);

        // when / then — the whole model keeps the empty box, the filtered tab drops it
        final String wholeModel = result.payloadOf(UmlDiagramSet.TAB_WHOLE_MODEL);
        assertThat(wholeModel).contains("\"id\":\"Store\"").contains("\"id\":\"Till\"");
        final String filtered = result.payloadOf(UmlDiagramSet.TAB_FILTERED_MODEL);
        assertThat(filtered).contains("\"id\":\"Store\"").doesNotContain("\"id\":\"Till\"");

        // and the filtered tab is drawn by the *force* renderer, exactly as the whole model is: it is the
        // same assembled diagram, so it is the same `{"layout":"uml","force":true,…}` payload the client
        // branches on (`renderForceUml` — a seed grid plus a `d3-force` simulation the reader can drag).
        // It must not fall into the *static* branch (`"layout":"uml"` without `force`), which redraws the
        // OntoUML export's own stored geometry — an assembled diagram has none to redraw.
        assertThat(filtered).startsWith("{\"layout\":\"uml\",\"force\":true,");
        assertThat(filtered).as("the class flavour, not the sub-domain overview's packages")
                .doesNotContain("\"packages\":true");
    }

    @Test
    void showUmlDiagrams_assemblesEachDiagramOnce() {
        // given — the page asks for a tab's payload from inside the tab, and a tab can be re-rendered
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store", null)));
        final UmlDiagramSet result = classUnderTest.showUmlDiagrams(model);

        // when / then — the second request is the cached payload, not a second assembly
        assertThat(result.payloadOf(UmlDiagramSet.TAB_WHOLE_MODEL))
                .isSameAs(result.payloadOf(UmlDiagramSet.TAB_WHOLE_MODEL));
    }

    @Test
    void aDetachedSet_offersTheThreeTabsItCanDraw() {
        // given — a view model rebuilt from a memento that carries no model
        final UmlDiagramSet result = UmlDiagramSet.of(null, classUnderTest);

        // when / then — no sub-domain to name, and an empty but well-formed payload rather than a failure
        assertThat(result.tabNames())
                .containsExactly(UmlDiagramSet.TAB_SUB_DOMAIN_OVERVIEW, UmlDiagramSet.TAB_WHOLE_MODEL,
                        UmlDiagramSet.TAB_FILTERED_MODEL);
        assertThat(result.payloadOf("Inventory")).isEqualTo(EMPTY_GRAPH_PAYLOAD);
        assertThat(result.title()).contains("Domain model");
    }

    /** The empty payload both view models fall back to — well formed, so the D3 panel renders an empty canvas. */
    private static final String EMPTY_GRAPH_PAYLOAD = "{\"layout\":\"uml\",\"nodes\":[],\"links\":[],\"legend\":[]}";

    // --- the diagram actions offer no empty model ------------------------------

    /**
     * A model with no candidate at all — the stray {@code #14667} — is not offered as the subject of a
     * diagram: every tab of it would be an empty canvas.  It stays in the model list, titled
     * {@code "Unattached domain model #14667 (empty)"}, so it can still be recognised.
     */
    @Test
    void choices0ShowUmlDiagrams_omitAModelWithNothingInIt() {
        // given — a stray model (created by hand, never filled) beside a real one
        final DomainModel stray = new DomainModel();
        final DomainModel analysed = new DomainModel();
        analysed.classList.add(approved(withResponsibility("Store", null)));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(stray, analysed)));

        // when / then — the stray is left out, the analysed model is offered
        assertThat(classUnderTest.choices0ShowUmlDiagrams()).containsExactly(analysed);
    }

    /**
     * The export offers the same list, so a model that can be seen cannot be un-exportable: exporting
     * an empty model would produce a file holding only an empty {@code @startuml}/{@code @enduml} pair.
     */
    @Test
    void choices0DownloadPlantUml_offerTheSameModelsAsTheDiagramPage() {
        final DomainModel stray = new DomainModel();
        final DomainModel analysed = new DomainModel();
        analysed.classList.add(approved(withResponsibility("Store", null)));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(stray, analysed)));

        assertThat(classUnderTest.choices0DownloadPlantUml())
                .isEqualTo(classUnderTest.choices0ShowUmlDiagrams())
                .containsExactly(analysed);
    }

    /** A model is "empty" through any one of its four candidate kinds, not through {@code classList} alone. */
    @Test
    void choices0ShowUmlDiagrams_keepAModelThatHasOnlyResponsibilities() {
        final DomainModel onlyResponsibilities = new DomainModel();
        onlyResponsibilities.responsibilityList.add(new ResponsibilityCdd("browse", List.of(), "void"));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(onlyResponsibilities)));

        assertThat(classUnderTest.choices0ShowUmlDiagrams()).containsExactly(onlyResponsibilities);
    }

    /** Nothing to offer is an empty choice list, not a failure. */
    @Test
    void choices0ShowUmlDiagrams_ofNoModelsAtAllIsEmpty() {
        when(mockRepositoryService.allInstances(DomainModel.class)).thenReturn(new ArrayList<>());

        assertThat(classUnderTest.choices0ShowUmlDiagrams()).isEmpty();
    }

    // --- the filtered model has a menu option of its own -----------------------

    /**
     * The filtered model is reachable directly, not only as a tab of the one-page set: the action returns
     * the same {@link UmlClassDiagram} the {@code "Filtered model"} tab builds, so the two cannot disagree.
     */
    @Test
    void showFilteredModel_returnsTheFilteredDiagram() {
        // given — one approved class with content, so there is a diagram to draw
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store", null)));

        // when
        final UmlClassDiagram diagram = classUnderTest.showFilteredModel(model);

        // then — the filtered view, labelled as such (its kind is FILTERED_MODEL, not MODEL)
        assertThat(diagram.namedD3Graph()).isEqualTo("Filtered model");
        assertThat(diagram.title()).contains("filtered model");
    }

    /** The filtered action offers the same models as the one-page set — one list, so the two agree. */
    @Test
    void choices0ShowFilteredModel_offersTheSameModelsAsTheOnePageSet() {
        final DomainModel stray = new DomainModel();
        final DomainModel analysed = new DomainModel();
        analysed.classList.add(approved(withResponsibility("Store", null)));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(stray, analysed)));

        assertThat(classUnderTest.choices0ShowFilteredModel())
                .isEqualTo(classUnderTest.choices0ShowUmlDiagrams())
                .containsExactly(analysed);
    }

    // --- a single model is selected automatically ------------------------------

    /** With exactly one diagrammable model every diagram action pre-selects it, so the reader need not. */
    @Test
    void default0_actionsSelectTheOnlyDiagrammableModel() {
        final DomainModel only = new DomainModel();
        only.classList.add(approved(withResponsibility("Store", null)));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(only)));

        assertThat(classUnderTest.default0ShowUmlDiagrams()).isSameAs(only);
        assertThat(classUnderTest.default0ShowFilteredModel()).isSameAs(only);
        assertThat(classUnderTest.default0DownloadPlantUml()).isSameAs(only);
    }

    /** Several models means no "the" model, so nothing is pre-selected — the reader picks. */
    @Test
    void default0_isEmptyWhenThereIsMoreThanOneModel() {
        final DomainModel one = new DomainModel();
        one.classList.add(approved(withResponsibility("Store", null)));
        final DomainModel two = new DomainModel();
        two.classList.add(approved(withResponsibility("Till", null)));
        when(mockRepositoryService.allInstances(DomainModel.class))
                .thenReturn(new ArrayList<>(List.of(one, two)));

        assertThat(classUnderTest.default0ShowUmlDiagrams()).isNull();
        assertThat(classUnderTest.default0ShowFilteredModel()).isNull();
        assertThat(classUnderTest.default0DownloadPlantUml()).isNull();
    }

    /** No model at all defaults to nothing — an empty default, not a failure. */
    @Test
    void default0_isEmptyWhenThereIsNoDiagrammableModel() {
        when(mockRepositoryService.allInstances(DomainModel.class)).thenReturn(new ArrayList<>());

        assertThat(classUnderTest.default0ShowUmlDiagrams()).isNull();
        assertThat(classUnderTest.default0ShowFilteredModel()).isNull();
        assertThat(classUnderTest.default0DownloadPlantUml()).isNull();
    }

    // --- the PlantUML export is a download, not a page member ------------------

    @Test
    void downloadPlantUml_servesTheAssembledSourceAsAFile() {
        // given — one approved class, so there is something to export
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store", null)));

        // when — the whole model, which a blank kind means (so the common case needs no parameter)
        final Blob puml = classUnderTest.downloadPlantUml(model, null, null);

        // then — a .puml file carrying the assembled, review-aware source
        assertThat(puml.name()).isEqualTo("domain-model.puml");
        assertThat(puml.mimeType().toString()).contains("text/plain");
        final String source = new String(puml.bytes(), StandardCharsets.UTF_8);
        assertThat(source).startsWith("@startuml").endsWith("@enduml").contains("class \"Store\"");
    }

    @Test
    void downloadPlantUml_servesOneSubDomainWhenAskedForIt() {
        // given — one class in each of two sub-domains
        final DomainModel model = new DomainModel();
        model.classList.add(approved(withResponsibility("Store",
                subDomain("Inventory", SubDomainClassification.CORE))));
        model.classList.add(approved(withResponsibility("Till",
                subDomain("Checkout", SubDomainClassification.SUPPORTING))));

        // when
        final Blob puml = classUnderTest.downloadPlantUml(model, UmlClassDiagram.KIND_SUB_DOMAIN, "Inventory");

        // then — the file is named for the sub-domain, and holds only that sub-domain's classes
        assertThat(puml.name()).isEqualTo("domain-model-Inventory.puml");
        final String source = new String(puml.bytes(), StandardCharsets.UTF_8);
        assertThat(source).contains("class \"Store\"").doesNotContain("Till");
    }

    @Test
    void choices1DownloadPlantUml_listsTheFourDiagramKinds() {
        // when / then — the kinds the diagram set draws, so a caller can ask for any of them
        assertThat(classUnderTest.choices1DownloadPlantUml())
                .containsExactly(UmlClassDiagram.KIND_MODEL, UmlClassDiagram.KIND_FILTERED_MODEL,
                        UmlClassDiagram.KIND_SUB_DOMAIN, UmlClassDiagram.KIND_SUB_DOMAIN_OVERVIEW);
    }

    // --- the "no empty boxes" sweep ------------------------------------------

    @Test
    void rejectEmptyClasses_rejectsApprovedClassesWithNoApprovedContent() {
        // given — an approved class with content beside an approved class with nothing
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store", null));
        final ClassCdd ghost = approved(empty("Ghost"));
        model.classList.add(store);
        model.classList.add(ghost);

        // when
        final List<ClassCdd> rejected = classUnderTest.rejectEmptyClasses(model, "no empty boxes");

        // then — rejected as INSUFFICIENT_INFORMATION, and the class with content is left alone
        assertThat(rejected).containsExactly(ghost);
        verify(mockReviews).rejectAsAgent(ghost, ReviewRationale.INSUFFICIENT_INFORMATION, "no empty boxes");
    }

    @Test
    void rejectEmptyClasses_leavesAClassThatIsOnlyConnected() {
        // given — an empty-bodied class that is one end of a material relation
        final DomainModel model = new DomainModel();
        final ClassCdd store = approved(withResponsibility("Store", null));
        final ClassCdd till = approved(empty("Till"));
        approved(collaboration(model, "has", store, till));
        model.classList.add(store);
        model.classList.add(till);

        // when / then — a relation is content: nothing is rejected
        assertThat(classUnderTest.rejectEmptyClasses(model, "no empty boxes")).isEmpty();
    }

    @Test
    void rejectEmptyClassesInAllModels_walksEveryModel() {
        // given — one model, holding one empty class
        final DomainModel model = new DomainModel();
        final ClassCdd ghost = approved(empty("Ghost"));
        model.classList.add(ghost);
        when(mockRepositoryService.allInstances(DomainModel.class)).thenReturn(List.of(model));

        // when
        final List<ClassCdd> rejected = classUnderTest.rejectEmptyClassesInAllModels("no empty boxes");

        // then
        assertThat(rejected).containsExactly(ghost);
        verify(mockReviews).rejectAsAgent(ghost, ReviewRationale.INSUFFICIENT_INFORMATION, "no empty boxes");
    }

    @Test
    void deleteModel_removesEveryCandidateChildFirstAndThenTheModel() {
        // given — an unattached model holding one candidate of each kind
        final DomainModel model = new DomainModel();
        final ClassCdd clazz = empty("Store");
        final AttributeCdd attribute = new AttributeCdd("name", "String");
        final ResponsibilityCdd responsibility = new ResponsibilityCdd("browse", List.of(), "void");
        final CollaboratorCdd collaboration = new CollaboratorCdd("has", clazz, clazz);
        model.classList.add(clazz);
        model.attributeList.add(attribute);
        model.responsibilityList.add(responsibility);
        model.collaboratorList.add(collaboration);

        // when
        classUnderTest.deleteModel(model);

        // then — children before the parent, associations first: the order the FK constraints require
        final InOrder removals = inOrder(mockRepositoryService);
        removals.verify(mockRepositoryService).remove(collaboration);
        removals.verify(mockRepositoryService).remove(responsibility);
        removals.verify(mockRepositoryService).remove(attribute);
        removals.verify(mockRepositoryService).remove(clazz);
        removals.verify(mockRepositoryService).remove(model);
    }

    @Test
    void deleteModel_refusesAModelACorpusOwnsAndRemovesNothing() {
        // given — a model a corpus owns
        final DomainModel model = new DomainModel();
        final Corpus owner = new Corpus();
        owner.setTitle("Pet Shop Use Cases");
        when(mockCorpusRepository.findByDomainModel(model)).thenReturn(List.of(owner));

        // when / then — refused, naming the corpus to delete instead, and nothing is removed
        assertThatThrownBy(() -> classUnderTest.deleteModel(model))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Pet Shop Use Cases")
                .hasMessageContaining("Delete Corpus");
        verify(mockRepositoryService, never()).remove(any());
    }

    @Test
    void deleteModel_refusesWhenNoModelIsGiven() {
        // when / then
        assertThatThrownBy(() -> classUnderTest.deleteModel(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No domain model selected");
    }

    @Test
    void choices0DeleteModel_offersOnlyModelsNoCorpusOwns() {
        // given — one model a corpus owns, and one stray
        final DomainModel owned = new DomainModel();
        final DomainModel stray = new DomainModel();
        when(mockRepositoryService.allInstances(DomainModel.class)).thenReturn(List.of(owned, stray));
        when(mockCorpusRepository.findByDomainModel(owned)).thenReturn(List.of(new Corpus()));
        when(mockCorpusRepository.findByDomainModel(stray)).thenReturn(List.of());

        // when / then — the same predicate the action enforces, so nothing offered can be refused
        assertThat(classUnderTest.choices0DeleteModel()).containsExactly(stray);
    }

    // --- helpers --------------------------------------------------------------

    /** A class with no members at all. */
    private static ClassCdd empty(final String name) {
        return new ClassCdd(name, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    }

    /** A class whose single responsibility is approved — so the class has content of its own. */
    private static ClassCdd withResponsibility(final String name, final SubDomain subDomain) {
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

    /** Registers a collaboration the way ingestion does — on its source, and on the model. */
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