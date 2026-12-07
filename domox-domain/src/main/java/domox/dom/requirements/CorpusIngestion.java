package domox.dom.requirements;

import domox.DomainModule;
import domox.dom.UcResources;
import domox.dom.crc.model.Candidate;
import domox.dom.crc.model.ClassCdd;
import domox.dom.crc.model.ClassType;
import domox.dom.crc.model.DddArchetype;
import domox.dom.crc.model.DomainModel;
import domox.dom.crc.model.ModelConsistency;
import domox.dom.crc.service.ClassArchetypeClassifier;
import domox.dom.crc.service.DomainModels;
import domox.dom.crc.service.ModelSynthesis;
import domox.dom.crc.service.SkillNormalisation;
import domox.dom.nlp.Sentence;
import domox.dom.rules.CandidateResolver;
import domox.dom.rules.RuleMatches;
import domox.dom.rules.tdr.TypedDependencyRule;
import domox.port.DocumentTO;
import domox.port.NlpPort;
import domox.util.FileUtil;
import domox.util.TextFilter;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.extern.slf4j.Slf4j;
import org.apache.causeway.applib.annotation.*;
import org.apache.causeway.applib.services.repository.RepositoryService;
import org.apache.causeway.applib.value.Clob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * The <b>requirements-ingestion</b> service: loads a {@code UC*.md} use-case document and runs the
 * full analysis pipeline over it — NLP parse → TDR rule matching → candidate creation → archetype
 * classification → late-binding resolution.
 *
 * <p><b>Why it is its own service.</b>  This is the pipeline axis: it changes when a phase changes
 * (a new rule, a new classifier, a different de-duplication guard) and for no other reason.  It used
 * to live on {@code Corpora} together with corpus lifecycle and the ontology diagram; splitting it
 * leaves each service with one reason to change.</p>
 *
 * <p>It depends on {@link Corpora} for the one thing that <em>is</em> corpus lifecycle: finding or
 * creating the single "Pet Shop Use Cases" corpus that owns every loaded document.</p>
 */
@Named(DomainModule.NAMESPACE + ".CorpusIngestion")
@DomainService
@Priority(PriorityPrecedence.EARLY)
@Slf4j
public class CorpusIngestion {

    /**
     * Title of the single Corpus that groups all UC* use-case documents.
     */
    private static final String CORPUS_TITLE = "Pet Shop Use Cases";

    private final RepositoryService repositoryService;
    private final Corpora corpora;
    private final Documents documents;
    private final List<TypedDependencyRule> rules;
    private final DomainModels domainModels;
    private final ClassArchetypeClassifier archetypeClassifier;
    private final CandidateResolver candidateResolver;
    private final NlpPort nlpPort;
    private final RuleMatches ruleMatches;
    private final ModelSynthesis modelSynthesis;
    private final SkillNormalisation skillNormalisation;

    @Inject
    public CorpusIngestion(
            final RepositoryService repositoryService,
            final Corpora corpora,
            final Documents documents,
            final List<TypedDependencyRule> rules,
            final DomainModels domainModels,
            final ClassArchetypeClassifier archetypeClassifier,
            final CandidateResolver candidateResolver,
            final NlpPort nlpPort,
            final RuleMatches ruleMatches,
            final ModelSynthesis modelSynthesis,
            final SkillNormalisation skillNormalisation) {
        this.repositoryService = repositoryService;
        this.corpora = corpora;
        this.documents = documents;
        this.rules = rules;
        this.domainModels = domainModels;
        this.archetypeClassifier = archetypeClassifier;
        this.candidateResolver = candidateResolver;
        this.nlpPort = nlpPort;
        this.ruleMatches = ruleMatches;
        this.modelSynthesis = modelSynthesis;
        this.skillNormalisation = skillNormalisation;
    }

    /**
     * Loads every UC* sample document into the "Pet Shop Use Cases" corpus, running the
     * full analysis pipeline (match → candidate creation → archetype classification →
     * late-binding resolution) unless the content has already been analysed (duplicate
     * guard). This is the programmatic entry point shared by the {@code Documents} menu
     * action and the {@code LoadSampleFileFixture} fixture script.
     *
     * @return the number of new documents actually loaded ({@code 0} when all were duplicates)
     */
    @Programmatic
    public int loadSampleFiles() {
        final Corpus corpus = corpus();
        log.info("Loading sample into corpus '{}' (id {}).", CORPUS_TITLE, corpus.getId());

        int loaded = 0;
        for (final String filename : UcResources.listUcFilenames()) {
            if (loadIntoCorpus(filename, corpus)) {
                loaded++;
            }
        }

        log.info("Loaded {} new UC* documents into corpus '{}'.", loaded, CORPUS_TITLE);
        return loaded;
    }

    /**
     * Loads a single {@code UC*.md} classpath document into the corpus and runs the full
     * analysis pipeline. Idempotent: returns {@code false} when the content was already
     * analysed.
     *
     * @param filename a {@code UC*.md} filename present in the classpath resources
     * @return {@code true} when a new document was loaded; {@code false} when skipped as a duplicate
     */
    @Programmatic
    public boolean loadUcDocument(final String filename) {
        final Corpus corpus = corpus();
        return loadIntoCorpus(filename, corpus);
    }

    /**
     * The single Corpus that groups all UC* use-case documents.
     */
    private Corpus corpus() {
        return corpora.findByTitle(CORPUS_TITLE).stream()
                .findFirst()
                .orElseGet(() -> corpora.create(CORPUS_TITLE));
    }

    // ======================================================================
    // The analysis pipeline
    // ======================================================================

    private void analyzeDocument(final Document document) {
        log.info("Starting analysis phase for document: {}", document.getTitle());

        // Every document of a corpus shares a single DomainModel, so candidate
        // names de-duplicate across the whole use-case suite instead of being
        // re-created once per document (which previously duplicated the entire
        // candidate set N times for N documents).
        final Corpus corpus = document.getCorpus();
        DomainModel domainModel = corpus != null ? corpus.getDomainModel() : null;
        if (domainModel == null) {
            domainModel = domainModels.create();
            if (corpus != null) {
                corpus.setDomainModel(domainModel);
            }
        }
        document.setDomainModel(domainModel);

        // Apply each TypedDependencyRule to each sentence
        for (Sentence sentence : document.getSentences()) {
            for (TypedDependencyRule rule : rules) {   // inject all TDR beans
                rule.analyzeAndMatch(sentence);
            }
        }

        // Phase 2: Create Candidate objects from THIS document's RuleMatches only.
        // Scoping to the current document (instead of listAll() over the whole
        // corpus) keeps each analysis pass proportional to the document's own
        // matches/candidates; previously every pass re-scanned the accumulated
        // set, so total load time grew quadratically with the document count.
        final List<Candidate> candidates = ruleMatches.createCandidatesFrom(
                ruleMatches.listAllForDocument(document), domainModel);
        log.info("Created {} candidates from rule matches for '{}'", candidates.size(), document.getTitle());

        // Phase 2b: Archetype classification (Coad et al. 1999) + the DDD identity
        // distinction held alongside it.  The DDD suggestion reads the Coad archetype,
        // so it must run after setClassType.
        for (Candidate candidate : candidates) {
            if (candidate instanceof ClassCdd classCdd) {
                ClassType suggested = archetypeClassifier.suggestArchetype(classCdd);
                classCdd.setClassType(suggested);
                DddArchetype suggestedDdd = archetypeClassifier.suggestDddArchetype(classCdd);
                classCdd.setDddArchetype(suggestedDdd);
                log.debug("Archetype classifier: {} → Coad {}, DDD {}",
                        classCdd.getCandidateName(), suggested, suggestedDdd);
            }
        }

        // Phase 2c: Late-binding resolution (Option C) — for ambiguous nouns
        // that appear as entities but have attribute-like dependency evidence,
        // create additional AttributeCdd candidates so the user can review both.
        // Resolution is scoped to the candidates touched by this document.
        candidateResolver.resolve(domainModel, candidates);

        // Phase 2f: reconcile the DDD archetypes with the inheritance the model now draws — a class
        // that inherits from an entity *is* an entity, whatever its own shape suggested.  Idempotent,
        // so running it per document is safe; it is what keeps the model from drawing an is-a edge
        // across two differing archetypes (see ModelConsistency).
        reconcileDddArchetypes(domainModel);

        // Phase 2f (Coad colours): the same reconciliation in Coad's vocabulary — a subclass carries
        // its super-class's colour, so the model stops drawing an is-a edge across two colours (the
        // abstract ROLE PartyRole had subclasses of all four colours).  Runs after the DDD pass and
        // stays consistent with it (see ModelConsistency#reconcileClassTypes).
        reconcileClassTypes(domainModel);
    }

    /**
     * Phase 2f — reconciles the model's DDD archetypes with its generalizations
     * ({@link ModelConsistency#reconcileDddArchetypes}) and logs what changed.
     */
    private void reconcileDddArchetypes(final DomainModel model) {
        final int corrections = ModelConsistency.reconcileDddArchetypes(model);
        if (corrections > 0) {
            log.info("Phase 2f — reconciled {} class archetype(s) with their inheritance (model #{})",
                    corrections, model.getId());
        }
    }

    /**
     * Phase 2f — reconciles the model's Coad colours ({@link ClassType}) with its generalizations
     * ({@link ModelConsistency#reconcileClassTypes}) and logs what changed.
     */
    private void reconcileClassTypes(final DomainModel model) {
        final int corrections = ModelConsistency.reconcileClassTypes(model);
        if (corrections > 0) {
            log.info("Phase 2f — reconciled {} class colour(s) with their inheritance (model #{})",
                    corrections, model.getId());
        }
    }

    /**
     * Loads a single UC document into the given corpus and runs the analysis
     * pipeline, unless the content has already been analysed (duplicate guard).
     *
     * @param filename classpath resource name of the {@code UC*.md} file
     * @param corpus   the corpus that owns the loaded document
     * @return {@code true} when a new document was loaded; {@code false} when the
     * content was already present and was skipped as a duplicate
     */
    private boolean loadIntoCorpus(final String filename, final Corpus corpus) {
        final String mdContent = new FileUtil().readFileFromResources(filename);
        final String txtContent = new TextFilter().stripMarkdownRegex(mdContent);

        // Guard against re-analysing a document that was already loaded. Running the
        // load actions twice previously created duplicate Documents + DomainModels and
        // re-derived every Candidate (the whole candidate set was duplicated ×2).
        if (documents.existsByContent(txtContent)) {
            log.info("Sample '{}' already analysed (duplicate content detected); skipping.", filename);
            return false;
        }

        final Clob content = new Clob("", "text/xml", txtContent);
        final List<Author> authors = new ArrayList<>();
        authors.add(new Author());
        final Document document = build(filename, filename, content, authors);
        document.setFileName(filename);
        attachToCorpus(corpus, document);
        analyzeDocument(document);
        repositoryService.persistAndFlush(corpus);
        return true;
    }

    /**
     * Associates a document with its corpus (owning side: the document's corpus FK).
     */
    private void attachToCorpus(final Corpus corpus, final Document document) {
        document.setCorpus(corpus);
        corpus.addDocument(document);
    }

    private Document build(String title, String url, Clob content, List<Author> authors) {
        final Document document = documents.create(title, url, content, authors);
        final String rawText = document.getContent();
        final DocumentTO documentTO = nlpPort.parse(rawText);
        repositoryService.persistAndFlush(document);
        List<Sentence> sentences = documents.createSentences(document, documentTO);
        document.setSentences(sentences);
        return document;
    }

    // ======================================================================
    // Re-analysis of an already-loaded corpus (no NLP call, no new Document)
    // ======================================================================

    /**
     * Re-runs the analysis pipeline — Phase 1 (TDR rule matching) → Phase 2 (candidate
     * creation) → Phase 2b (archetype classification) → Phase 2c (late-binding resolution) —
     * over every {@link Document} already stored in the corpus, <em>without</em> re-invoking
     * the NLP service and <em>without</em> creating a second {@link Document}.
     *
     * <p><b>Why this exists.</b> The extraction rules change far more often than the corpus
     * does, and re-parsing 15 documents through CoreNLP just to pick up a rule change is both
     * slow and pointless: the sentences and their typed dependencies are already persisted,
     * and Phase 1 reads them from there.  This is the re-analysis entry point the review plan
     * calls <em>TODO-01</em>, and it is what makes a clean rebuild of the model possible after
     * a rule or factory fix.</p>
     *
     * <p><b>Clear the previous derivation first.</b> {@code RuleMatches#create} de-duplicates
     * by match signature and returns the <em>already-stored</em> row when the signature
     * repeats, and {@code CandidateFactory} resolves candidates with
     * {@code findOrCreate(name, model)}.  So on its own this action re-derives exactly the
     * model that is already there.  To make a rule change take effect the derived state must
     * be gone first — run {@code scripts/wipe-derived-model.sql} before this action.</p>
     *
     * <p>Re-analysis lands in the corpus' <em>existing</em> {@link DomainModel}, so the model
     * row (and everything that hangs off a candidate id) is preserved across a re-run.</p>
     *
     * @return the number of documents re-analysed
     */
    @Action(semantics = SemanticsOf.IDEMPOTENT)
    @ActionLayout(named = "Re-run Analysis (Phase 1+2)")
    public int reanalyzeAll() {
        final List<Document> storedDocuments = documents.listAll();
        log.info("Re-analysing {} stored document(s) from their persisted sentences.", storedDocuments.size());
        for (final Document document : storedDocuments) {
            analyzeDocument(document);
        }
        synthesizeAll(storedDocuments);
        log.info("Re-analysis complete for {} document(s).", storedDocuments.size());
        return storedDocuments.size();
    }

    /**
     * Reconciles <b>every</b> model's DDD archetypes with the inheritance it draws — Phase 2f on its
     * own, without re-running the analysis pipeline.
     *
     * <p><b>Why it exists.</b>  Phase 2f was added to {@link #analyzeDocument} after the model had
     * already been derived, so an existing model carries the contradictions a fresh derivation would
     * never produce (a {@code <<Value Object>>} inheriting an {@code <<Entity>>}).  This is the
     * one-shot fix for that data — the same pass the pipeline now runs — and it is idempotent: a
     * reconciled model reports {@code 0}.</p>
     *
     * @return the number of classes whose archetype was corrected, across all models
     */
    @Action(semantics = SemanticsOf.IDEMPOTENT)
    @ActionLayout(named = "Reconcile DDD Archetypes")
    public int reconcileAllDddArchetypes() {
        int corrections = 0;
        for (final DomainModel model : repositoryService.allInstances(DomainModel.class)) {
            corrections += ModelConsistency.reconcileDddArchetypes(model);
        }
        log.info("Phase 2f — reconciled {} class archetype(s) across all models.", corrections);
        return corrections;
    }

    /**
     * Reconciles <b>every</b> model's Coad colours ({@link ClassType}) with the inheritance it draws —
     * the colour half of Phase 2f on its own, without re-running the analysis pipeline.
     *
     * <p><b>Why it exists.</b>  The colour reconciliation was added after the model had already been
     * derived, so an existing model carries the contradictions a fresh derivation would never produce
     * (an abstract {@code ROLE} such as {@code PartyRole} with subclasses of all four colours).  This
     * is the one-shot fix for that data — the same pass the pipeline now runs — and it is idempotent: a
     * reconciled model reports {@code 0}.</p>
     *
     * @return the number of classes whose colour was corrected, across all models
     */
    @Action(semantics = SemanticsOf.IDEMPOTENT)
    @ActionLayout(named = "Reconcile Coad Colours")
    public int reconcileAllClassTypes() {
        int corrections = 0;
        for (final DomainModel model : repositoryService.allInstances(DomainModel.class)) {
            corrections += ModelConsistency.reconcileClassTypes(model);
        }
        log.info("Phase 2f — reconciled {} class colour(s) across all models.", corrections);
        return corrections;
    }

    /**
     * Phase 2d+2e — <b>pattern normalisation</b> ({@link ModelSynthesis}) then <b>skill
     * normalisation</b> ({@link SkillNormalisation}).
     *
     * <p>Both run <em>after</em> every document has been analysed, and once per model, for two
     * reasons.  They are model-wide: the flatten steps compare an edge's two ends against a vocabulary
     * and the re-parent steps must see every class before they can decide what is a member, so running
     * them per document would do the same work N times and would normalise a half-built model on the
     * first N−1 passes.  And they are the steps that make P2–P5 and P11 <em>durable</em>: the
     * abstraction classes they declare are ordinary candidate rows, so without them a wipe-and-re-derive
     * would lose the normalised model entirely.</p>
     *
     * <p><b>Order is load-bearing.</b>  The Fowler abstractions (Phase 2d) are declared first, so the
     * {@code Core} sub-domain exists before the skill pass homes its own root there; and within each
     * pass, flattening runs before re-parenting.</p>
     *
     * <p>Models are collected by <b>identity</b>: all the documents of a corpus share one
     * {@link DomainModel}, and a re-analysis pass must not synthesise the same row twice because two
     * detached instances of it compare unequal.</p>
     */
    private void synthesizeAll(final List<Document> storedDocuments) {
        final Set<DomainModel> models = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Document document : storedDocuments) {
            final DomainModel model = document.getDomainModel();
            if (model != null) {
                models.add(model);
            }
        }
        for (final DomainModel model : models) {
            log.info("Phase 2d — {} (model #{})", modelSynthesis.synthesize(model).summary(), model.getId());
            log.info("Phase 2e — {} (model #{})", skillNormalisation.normalise(model).summary(), model.getId());
            // Phase 2f — the synthesis just declared abstractions and re-parented their members, so
            // the archetypes its new generalizations left disagreeing must be reconciled again — in
            // DDD's vocabulary and in Coad's (see ModelConsistency#reconcileClassTypes).
            reconcileDddArchetypes(model);
            reconcileClassTypes(model);
        }
    }

}
