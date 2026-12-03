package domox.dom.crc.service;
import domox.DomainModule;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ModelContent;
import domox.dom.crc.model.ReviewRationale;
import domox.dom.requirements.CorpusRepository;
import domox.port.DomainConstants;
import domox.port.LayoutPort;
import generate.ClassDiagram;
import generate.JavaCode;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.apache.causeway.applib.annotation.Action;
import org.apache.causeway.applib.annotation.ActionLayout;
import org.apache.causeway.applib.annotation.DomainService;
import org.apache.causeway.applib.annotation.MemberSupport;
import org.apache.causeway.applib.annotation.Optionality;
import org.apache.causeway.applib.annotation.Parameter;
import org.apache.causeway.applib.annotation.ParameterLayout;
import org.apache.causeway.applib.annotation.PriorityPrecedence;
import org.apache.causeway.applib.annotation.Programmatic;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.value.Blob;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The assembled domain model: listing, creating and deleting a {@link DomainModel}, rendering it as a
 * class diagram, and exporting that diagram's PlantUML source.
 *
 * <p><b>Every diagram is review-aware.</b>  The export renders only candidates the review approved,
 * and only classes that carry approved content — see {@link ClassDiagram} and
 * {@link #rejectEmptyClasses(DomainModel, String)}.</p>
 *
 * <p><b>A diagram is a picture, and the picture is the browser's.</b>  Each diagram action returns a
 * {@link UmlClassDiagram} view model whose diagram is the D3 panel's — the boxes and connectors the
 * domain assembles, laid out by {@code UmlDiagramLayout}.  Nothing is sent to an external renderer, so
 * the page has no third-party dependency and no failure mode that replaces the diagram with a message.</p>
 *
 * <p><b>The PlantUML is a download.</b>  {@link #downloadPlantUml(DomainModel, String, String)} serves the
 * same three diagrams as text: it is the artifact the assembly pass measures (class/attribute/operation/edge
 * counts) and what a reviewer pastes into PlantUML tooling, and a file is the right shape for it — a page
 * is for the picture.</p>
 *
 * <p><b>One page, plus one diagram worth reaching directly.</b>  {@link #showUmlDiagrams(DomainModel)}
 * is the page a reader of the model wants: every diagram at once, one tab per sub-domain
 * ({@link UmlDiagramSet}).  The three <em>generic</em> single-diagram actions that used to sit beside it in
 * the menu (whole model, one sub-domain, sub-domain overview) have been removed: each showed one diagram,
 * which is exactly what a tab does, and {@link #downloadPlantUml(DomainModel, String, String)} still serves
 * any one of them as text.  The one exception is {@link #showFilteredModel(DomainModel)}: the filtered
 * model is the view a reviewer reads most, so it is offered as a menu action of its own rather than only as
 * a tab.  What the menu offers is the model list, the create action, the one-page diagram set, the filtered
 * model, the download, and — for a stray row — {@link #deleteModel(DomainModel)}.</p>
 */
@DomainService
@Named(DomainModule.NAMESPACE + ".DomainModels")
@Priority(PriorityPrecedence.EARLY)
public class DomainModels {

    private final RepositoryService repositoryService;
    private final Reviews reviews;
    private final CorpusRepository corpusRepository;

    /**
     * The graph-layout engine the assembled diagrams are <em>seeded</em> with, or {@code null} where none
     * is wired in (a unit test, an offline guardrail) — {@link UmlDiagramLayout} then falls back to its own
     * grid.  Held here rather than in {@link UmlClassDiagram} because this service is what builds a
     * diagram, and a view model handed over eagerly by {@link #showUmlDiagrams(DomainModel)} never goes
     * through the framework's own injection.
     */
    private final LayoutPort layoutPort;

    @Inject
    public DomainModels(RepositoryService repositoryService, Reviews reviews,
                        CorpusRepository corpusRepository, LayoutPort layoutPort) {
        this.repositoryService = repositoryService;
        this.reviews = reviews;
        this.corpusRepository = corpusRepository;
        this.layoutPort = layoutPort;
    }

    @ActionLayout(sequence = "1")
    public List<DomainModel> listAll() {
        return repositoryService.allInstances(DomainModel.class);
    }

    @ActionLayout(sequence = "2")
    public DomainModel create() {
        final DomainModel obj = new DomainModel();
        repositoryService.persist(obj);
        return obj;
    }

    /**
     * Every diagram of the model at once — one page, one tab per sub-domain.
     *
     * <p>Before this action there were three single-diagram actions, each showing one diagram, so reading
     * a ten-sub-domain model meant opening ten pages; this returns the same content as <em>one</em> page
     * whose tabs are the sub-domains ({@link UmlDiagramSet#tabNames()}).  Each tab is assembled when it is
     * shown rather than when the page is — assembling one diagram reads the whole model (~2 s for the
     * 970-class model) — so the page opens on the sub-domain overview, the map of what the other tabs
     * hold.</p>
     */
    @ActionLayout(
            sequence = "3",
            describedAs = "Every diagram at once: one tab per sub-domain, plus the overview and the whole model",
            cssClassFa = "diagram-project")
    public UmlDiagramSet showUmlDiagrams(DomainModel domainModel) {
        return UmlDiagramSet.of(domainModel, this);
    }

    /**
     * The models a diagram can be drawn for — the choices for {@link #showUmlDiagrams}'s model.
     *
     * <p>A model with no candidate at all ({@link DomainModel#hasNoCandidates()}) has nothing to draw:
     * every tab would be an empty canvas.  Such a row exists — one is created whenever
     * {@link #create()} is used and never filled, and one was left behind by an interrupted analysis
     * ({@code #14667}) — and offering it here is what made <em>Show UML Diagrams</em> open on an empty
     * diagram.  The row stays visible in {@link #listAll()} (titled
     * {@code "Unattached domain model #14667 (empty)"}), so it can still be recognised and removed;
     * it is simply not offered as the subject of a diagram.</p>
     *
     * <p>Deliberately argument-less: the action's only parameter <em>is</em> the model, so there is no
     * prefix to take.  Causeway matches a supporting method's arguments as a prefix of the action's own,
     * and an empty prefix matches.</p>
     */
    @MemberSupport
    public List<DomainModel> choices0ShowUmlDiagrams() {
        return diagrammableModels();
    }

    /**
     * Pre-selects the only diagrammable model, so a single-model install needs no choice — the common case
     * when the tool is driven for one corpus.  With none or several there is no "the" model, so nothing is
     * defaulted and the reader picks (see {@link #singleDiagrammableModel()}).
     */
    @MemberSupport
    public DomainModel default0ShowUmlDiagrams() {
        return singleDiagrammableModel();
    }

    /**
     * The filtered model — the whole model with the classes that carry nothing a reader can see removed
     * ({@link domox.dom.crc.model.ModelContent#filteredClasses}) — as a page of its own.
     *
     * <p>The same diagram as the {@code "Filtered model"} tab of {@link #showUmlDiagrams(DomainModel)},
     * offered directly: the filtered view is the one a reviewer reads, so reaching it should not mean
     * opening the whole diagram set and switching tabs.  It is a single-diagram action — the one exception
     * to the rule that the menu carries none (see the class javadoc) — and it returns a
     * {@link UmlClassDiagram}, exactly as the tab does, so the picture on the page and the picture on the
     * tab cannot disagree.</p>
     */
    @ActionLayout(
            sequence = "4",
            describedAs = "The whole model filtered to the classes a reader can see",
            cssClassFa = "filter")
    public UmlClassDiagram showFilteredModel(DomainModel domainModel) {
        return umlClassDiagram(domainModel, UmlClassDiagram.KIND_FILTERED_MODEL, null);
    }

    /** The models a filtered diagram can be drawn for — the same list every diagram action offers. */
    @MemberSupport
    public List<DomainModel> choices0ShowFilteredModel() {
        return diagrammableModels();
    }

    /** Pre-selects the only diagrammable model, as {@link #default0ShowUmlDiagrams()} does. */
    @MemberSupport
    public DomainModel default0ShowFilteredModel() {
        return singleDiagrammableModel();
    }

    /**
     * The PlantUML source of one of the three diagrams, as a file — the text export.
     *
     * <p><b>Why a download rather than a page member.</b>  The diagram page used to carry this text on a
     * tab of its own (a 20-line textarea holding a whole model's source — 472 lines for the 970-class
     * model — which is why it was a tab and not a row).  The page now shows the picture only: a page is
     * for the picture, and a file is the right shape for a source.  The artifact itself still matters —
     * it is what the assembly pass measures (class/attribute/operation/edge counts) and what a reviewer
     * pastes into PlantUML tooling — so it is served rather than dropped.</p>
     *
     * <p>Review-aware like the pictures: {@link ClassDiagram} assembles it from the same class list and
     * the same collaboration list, so the text and the diagram cannot disagree about what the model
     * contains.</p>
     *
     * @param kind          one of the {@code UmlClassDiagram.KIND_*} constants; blank reads as the whole
     *                      model, so the common case needs no parameter
     * @param subDomainName the sub-domain, for {@code KIND_SUB_DOMAIN} only; ignored otherwise
     */
    @ActionLayout(
            sequence = "5",
            describedAs = "Download the PlantUML source of one of the diagrams (the whole model by default)")
    public Blob downloadPlantUml(
            final DomainModel domainModel,
            @Parameter(optionality = Optionality.OPTIONAL)
            @ParameterLayout(
                    named = "Diagram",
                    describedAs = "Which diagram: model (the default), sub-domain, or sub-domain-overview")
            final String kind,
            @Parameter(optionality = Optionality.OPTIONAL)
            @ParameterLayout(
                    named = "Sub-Domain",
                    describedAs = "The sub-domain, for the sub-domain diagram only; leave blank otherwise")
            final String subDomainName) {
        final DiagramKind which = DiagramKind.of(kind);
        final String source = which.plantUml(domainModel, subDomainName);
        return new Blob(which.fileName(subDomainName), DomainConstants.PLANT_UML_MIME_TYPE,
                source.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The diagram kinds {@link #downloadPlantUml} can export — the choices for its {@code kind} parameter.
     *
     * <p>Deliberately argument-less, unlike most {@code choicesN} methods: the choices are the enum's
     * constants and nothing about the model narrows them, so the {@code domainModel} the action carries
     * would be a parameter the method never reads.  Causeway matches a supporting method's arguments as a
     * <em>prefix</em> of the action's own (and a prefix may be empty), so dropping it changes nothing but
     * the signature.</p>
     */
    @MemberSupport
    public List<String> choices1DownloadPlantUml() {
        return DiagramKind.keys();
    }

    /**
     * The models a diagram can be exported for — the choices for {@link #downloadPlantUml}'s model.
     *
     * <p>The same rule as {@link #choices0ShowUmlDiagrams()}, and for the same reason: a model with no
     * candidate at all has no source to export, so exporting it would produce a file whose only content
     * is an empty {@code @startuml}/{@code @enduml} pair.  Both diagram actions offer the same list, so
     * a model that can be seen cannot be un-exportable, or the reverse.</p>
     */
    @MemberSupport
    public List<DomainModel> choices0DownloadPlantUml() {
        return diagrammableModels();
    }

    /** Pre-selects the only diagrammable model, as {@link #default0ShowUmlDiagrams()} does. */
    @MemberSupport
    public DomainModel default0DownloadPlantUml() {
        return singleDiagrammableModel();
    }

    /**
     * The models that hold at least one candidate — what both diagram actions offer.
     *
     * <p>One method rather than the filter twice: the two actions must agree about which models they
     * offer, and an empty model is the case they agree to leave out.</p>
     */
    private List<DomainModel> diagrammableModels() {
        return listAll().stream()
                .filter(model -> !model.hasNoCandidates())
                .toList();
    }

    /**
     * The single diagrammable model, when there is exactly one — what the {@code default0} methods of the
     * diagram actions return, so the common single-model install needs no choice.
     *
     * <p>Nothing is defaulted when there is none or more than one: an empty default would be a guess, and
     * with several models there is no "the" model to pick.  {@code null} is the framework's "no default".</p>
     */
    private DomainModel singleDiagrammableModel() {
        final List<DomainModel> models = diagrammableModels();
        return models.size() == 1 ? models.get(0) : null;
    }

    /**
     * Deletes a domain model that <b>no corpus owns</b> — a stray row — together with every candidate it
     * holds.
     *
     * <p><b>Why a corpus-owned model is refused rather than deleted.</b>  A model's lifecycle belongs to
     * the corpus that owns it: {@code Corpus#domainModel} is the owning side of the association
     * ({@code domain_model_id}), and {@link domox.dom.requirements.CorpusDeletion} unwinds the model
     * together with the corpus' documents.  A model is also how a document finds its candidates
     * ({@code Document#domainModel}), and a document takes that model from its corpus, so removing a
     * corpus-owned model on its own would leave the corpus and its documents pointing at a row that no
     * longer exists.  The refusal names the owning corpus, so the caller can go and delete that instead.</p>
     *
     * <p><b>What is left, and why removing it loses nothing.</b>  With no corpus owning it, nothing
     * reaches the model's candidates except the model itself, so a delete takes away nothing that is
     * reachable from anywhere else.  Two ways such a row appears: {@link #create()} makes one that is
     * never filled, and {@code ClassCandidates#create(String)} makes one on the fly for a hand-created
     * class.  The row left behind by an interrupted analysis is the case in {@code #14667}: it is kept
     * visible in {@link #listAll()} — titled {@code "Unattached domain model #14667 (empty)"} — precisely
     * so that it can be recognised and removed, which is what this action is for.</p>
     *
     * <p><b>Child-first, deliberately.</b>  The four candidate collections are unwound before the model
     * — associations, then responsibilities, then attributes, then classes — rather than left to the
     * model's {@code cascade = ALL}.  EclipseLink may issue the {@code DELETE} on the model before the
     * still-referencing children are gone, tripping the DB foreign keys
     * ({@code FK_ResponsibilityCdd_DOMAINMODEL_ID}); registering each candidate explicitly, in
     * child-before-parent order, is what makes those constraints unable to fire.  The same order, for the
     * same reason, as {@link domox.dom.requirements.CorpusDeletion}.  Rule matches need no attention:
     * a {@code RuleMatch} names its candidate by string, not by foreign key.</p>
     *
     * @param domainModel the stray model to remove; a model a corpus owns is refused
     * @throws IllegalArgumentException when no model is given, or the model is owned by a corpus
     */
    @Action()
    @ActionLayout(
            sequence = "6",
            cssClassFa = "trash",
            describedAs = "Delete a stray domain model (one no corpus owns) and every candidate it holds")
    public void deleteModel(
            @ParameterLayout(named = "Domain Model") final DomainModel domainModel) {
        if (domainModel == null) {
            throw new IllegalArgumentException("No domain model selected");
        }
        final List<String> owners = corpusRepository.findByDomainModel(domainModel).stream()
                .map(corpus -> String.valueOf(corpus.getTitle()))
                .toList();
        if (!owners.isEmpty()) {
            throw new IllegalArgumentException(
                    "Domain model '" + domainModel.title() + "' is owned by corpus " + owners
                    + " — delete the corpus instead (Corpora > Delete Corpus): a corpus owns its model's"
                    + " lifecycle, and removing the model alone would leave the corpus and its documents"
                    + " pointing at nothing.");
        }
        removeCandidates(domainModel.collaboratorList);
        removeCandidates(domainModel.responsibilityList);
        removeCandidates(domainModel.attributeList);
        removeCandidates(domainModel.classList);
        repositoryService.remove(domainModel);
    }

    /**
     * The stray models {@link #deleteModel(DomainModel)} offers — the ones no corpus owns.
     *
     * <p>The same predicate the action itself enforces, so a model that can be offered can be deleted and
     * one that cannot is never shown.  A corpus-owned model is left out rather than offered and then
     * refused: {@link domox.dom.requirements.CorpusDeletion} is the action for that one, and it lives
     * under <em>Corpora</em>.</p>
     */
    @MemberSupport
    public List<DomainModel> choices0DeleteModel() {
        return unattachedModels();
    }

    /** The models no corpus owns — what {@link #deleteModel(DomainModel)} may remove. */
    private List<DomainModel> unattachedModels() {
        return listAll().stream()
                .filter(model -> corpusRepository.findByDomainModel(model).isEmpty())
                .toList();
    }

    /**
     * Registers every element of {@code candidates} for removal with the {@link RepositoryService},
     * snapshotting the list first so the iteration is unaffected by EclipseLink clearing managed
     * collections during the delete.
     */
    private void removeCandidates(final List<? extends Candidate> candidates) {
        for (final Candidate candidate : new ArrayList<>(candidates)) {
            repositoryService.remove(candidate);
        }
    }

    /**
     * Builds one class diagram's view model — the diagram entry point shared by
     * {@link UmlDiagramSet} and the PlantUML export.
     *
     * <p>This is also the re-derivation entry point for a view model rebuilt from its memento (see
     * {@link UmlClassDiagram}), so the diagram survives a page reload.</p>
     *
     * @param kind          one of the {@code UmlClassDiagram.KIND_*} constants
     * @param subDomainName the sub-domain, for {@code KIND_SUB_DOMAIN} only; ignored otherwise
     */
    @Programmatic
    public UmlClassDiagram umlClassDiagram(
            final DomainModel domainModel,
            final String kind,
            final String subDomainName) {
        return UmlClassDiagram.of(domainModel, kind, subDomainName, layoutPort)
                .withGraph(DiagramKind.of(kind).graph(domainModel, subDomainName));
    }

    /**
     * Rejects every approved class of the model that the assembled model does not contain — no
     * approved attribute and no approved responsibility of its own, and no material relation touching
     * it on either end ({@link ModelContent#emptyClasses(DomainModel)}).
     *
     * <p><b>Why reject rather than merely omit.</b>  The export already leaves such a class out of
     * every diagram ({@link ModelContent#emptyClasses(DomainModel)}), but leaving the review saying
     * {@code APPROVED} would make the review and the model disagree: the pipeline would report a
     * class the model does not contain, and the next re-measure would count it.  Rejecting it keeps
     * "approved" and "in the model" the same statement.</p>
     *
     * <p>The rationale is fixed at {@link ReviewRationale#INSUFFICIENT_INFORMATION}: the class itself
     * may well be a real concept of the business, but the extraction produced nothing to model it
     * with, which is exactly what that category means.  (It is <em>not</em> {@code NOT_RELEVANT} —
     * that would claim the concept is irrelevant.)</p>
     *
     * <p>Idempotent: a class already rejected is not approved, so a re-run finds nothing to do.
     * Blank {@code reason}s are the caller's problem — the MCP boundary refuses them.</p>
     *
     * @param reason why the sweep is being run, stored on every candidate it rejects
     * @return the classes that were rejected, in model order
     */
    @Programmatic
    public List<ClassCdd> rejectEmptyClasses(DomainModel domainModel, String reason) {
        final List<ClassCdd> rejected = new ArrayList<>();
        for (final ClassCdd clazz : ModelContent.emptyClasses(domainModel)) {
            reviews.rejectAsAgent(clazz, ReviewRationale.INSUFFICIENT_INFORMATION, reason);
            rejected.add(clazz);
        }
        return rejected;
    }

    /**
     * {@link #rejectEmptyClasses(DomainModel, String)} over <em>every</em> model — what the assembly
     * pass runs, because the pass is driven from the MCP tool surface, which addresses candidates by
     * id and has no convenient way to name a model.
     *
     * @return every class rejected across all models, in model order
     */
    @Programmatic
    public List<ClassCdd> rejectEmptyClassesInAllModels(String reason) {
        final List<ClassCdd> rejected = new ArrayList<>();
        for (final DomainModel model : listAll()) {
            rejected.addAll(rejectEmptyClasses(model, reason));
        }
        return rejected;
    }

    public String generateJavaCode(ClassCdd clazz) {
        return new JavaCode(clazz).getCode();
    }

}