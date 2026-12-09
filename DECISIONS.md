# DECISIONS — the consolidated design-decision log

**Purpose.** One chronological record of every **design decision** taken on DoMoX, with the date it was
taken and the document that owns it. It is a **derived index**, not a new source of truth: each row
names the document that owns the decision, and **that document wins if the two disagree**. It exists
because the decisions were scattered across plans, reviews and retros that have since been executed or
archived — so "what did we decide, and when?" was answerable only by reading a dozen files.

**Compiled.** 2026-11-30. Re-derive it by reading the sources, not by trusting this file's rows.

**Companion.** `TODO.md` is the *open-work* half of the same consolidation; this file is the *settled*
half. A decision that leaves work behind appears here (as decided) **and** in `TODO.md` (as open).

**Status values.** `settled` — decided and implemented; `settled (doc-only)` — a policy/convention, no
code; `open` — decided *to be decided*; `superseded` — replaced by a later decision (kept for context).

---

## 1. How to read a row

| Column | Meaning |
|---|---|
| **Date** | When the decision was taken (the source doc's own date). Where a timestamp exists (a backup id, a run) it is quoted. |
| **Decision** | The choice, in one line — the *what*, not the reasoning. |
| **Source** | The document that owns it (the one to update if it changes). |
| **Status** | See above. |

---

## 2. The decision log

### 2.1 Foundation — the rule engine and its extraction fixes

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-05-16 | Domain-model extraction is **rule-based over Stanford CoreNLP dependency parses** — TDR1–TDR37, Spring `@RuleBean` + RuleBook. No AI. | `COMPLETION_CHECKLIST.md` *(archived)* | settled |
| 2026-05-16 | The rule tests are **JUnit 5**, and `TypedDependency` implements `NameValueReferable` so RuleBook's `FactMap` accepts it. | `JUNIT5_CONVERSION.md`, `NAMEVALUEREFERABLE_IMPLEMENTATION.md` *(archived)* | settled |
| 2026-11-18 | UML-completeness work is scoped as **FIX-1…FIX-8** over four waves, on the severity scale **S1/S2/S3** and the priority scale **P0…P3**. | `UML_GAP_FIX_PLAN.md` §1–§3 | settled |
| 2026-11-18 | **FIX-7 = option A:** the association *verb* is **derived at export** from the association's own rule match — no `label` column, no schema change. Revisit only if the UI must edit it. | `UML_GAP_FIX_PLAN.md` §10 | settled |
| 2026-11-19 | **Verb → return type (§13.2):** a receive verb yields the received class; an output/notify verb yields `String`; otherwise no return type. | `UML_GAP_FIX_PLAN.md` §13.2 | settled |
| 2026-11-19 | **Possessive scope (§13.6):** TDR10/TDR11 create an `AttributeCdd` **only when the possessed noun is an attribute noun** (`basic-attributes` lexicon) — an entity name reaching Pass 2 is a *lexicon gap*, not a rule defect. | `UML_GAP_FIX_PLAN.md` §13.6 | settled |
| 2026-11-19 | **De-duplication (§13.7):** only a **pure class match** is de-duplicated — an association is no longer swallowed by its source class. | `UML_GAP_FIX_PLAN.md` §13.7 | settled |
| 2026-11-19 | **Operation owner (§13.8):** the owner is the sentence's **`nsubj` actor**; the object noun is only the fallback owner (no usable actor) and the receive-verb return type. Measured first: 149/149 owned operations were owned by their object, 0 by the actor. | `UML_GAP_FIX_PLAN.md` §13.8 | settled |
| 2026-11-20 | **`domox.dom.rules` is split** into `rules.tdr` (the rules), `rules.catalog` (vocabularies) and `rules.lexicon` (linguistic knowledge); `rules` keeps the **7 engine** classes. | `CRC_VOCABULARY_RENAME_SUMMARY.md` item 5 *(archived)* | settled |
| 2026-11-30 | **TODO-28 — the three `(future)` association patterns are implemented as TDR42–TDR44** (`nmod:from`; transfer-verb `dobj + nmod:to`, VB ∈ {send, forward, route}; `nmod:on`). Each records a **new candidate type** — `DependencyCdd` / `AggregationCdd` — that `CandidateFactory` maps to `AssociationType.DEPENDENCY` / `AGGREGATION`, the same mechanism `GeneralizationCdd`/`SynonymCdd` already used. TDR43 overlaps TDR18 on the same `dobj + nmod:to` pair (first type to reach `findOrCreate` wins); the Phase-1 retrofit of TDR18–TDR20 would remove it. | `docs/association-type-categorization.md` §3–§4 | settled |
| 2026-11-30 | **TODO-29 — Arora's `"may be"` / `conj:or` generalization is *implemented* (TDR45), not marked out of scope.** The **subject is the parent** and the predicate-nominal head + every `conj:or` alternative are the children — the reverse of TDR38's role assignment — so the **modal (`may`/`might`/`can`/…) is required** as the distinguishing trigger. Uses the previously-unused `CONJ_OR` type. | `docs/scratch_pad/rules/RULES_REGISTRY.md` §Group 6; `docs/scratch_pad/scratch_pad.md` | settled |

### 2.2 The metamodel — CRC vocabulary and persistence

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-10-29 | The metamodel uses the **CRC-guide vocabulary**: `ResponsibilityCdd` (was `ActionCdd`), `CollaboratorCdd` (was `AssociationCdd`), `AttributeCdd` (was `PropertyCdd`), `ResponsibilityParameter` (was `ParameterCdd`); `PackageCdd` is **deleted** (superseded by `SubDomain`); `ClassCdd` unchanged. | `CRC_VOCABULARY_RENAME_SUMMARY.md` *(archived)* | settled |
| 2026-10-29 | *(temporary, since reversed)* the **persisted names stayed historical** (`@Table`/`@Named`/`candidateType`) while the classes were renamed. | `CRC_VOCABULARY_RENAME_SUMMARY.md` | **superseded** 2026-11-20 |
| 2026-11-20 | **Persisted-name migration applied:** eight tables + their `_rulematch` joins renamed, derived columns and constraints moved, `candidateType` values rewritten — so class name, `@Named` and table now agree. One-shot script `scripts/migrate-crc-persisted-names.sql`, after a backup. | `SCHEMA.md` → "Persisted-name migration" | settled |
| 2026-11-19/20 | **A `Corpus` owns exactly one shared `DomainModel`**; a `Document` points at it `@ManyToOne` (so deleting a document does *not* cascade-delete candidates); `CorpusDeletion.deleteCorpus()` performs the full reset. One candidate per name across the whole corpus. | `ORPHAN_CASCADE_DELETION.md` *(archived)* | settled |
| 2026-11-19 | **Dropped:** the orphan `domox.packagecdd` tables (0 rows) and the dead `AttributeCdd.cardinality` + `Cardinality.java` + the orphan `CARDINALITY` column (FIX-8). | `UML_GAP_FIX_PLAN.md` §11 | settled |

### 2.3 Review, ontology grounding and the review policy

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-11-19 | **`WRONG_CANDIDATE_TYPE` vs `NOT_RELEVANT`:** an element that *is* a domain concept but sits in the wrong slot (an attribute in the entity slot, a bare verb, a measure phrase) is `WRONG_CANDIDATE_TYPE`; a name that is not a domain concept at all is `NOT_RELEVANT`. All four passes follow it. | `MODEL_REVIEW_PLAN.md` §4, §12.3 | settled (doc-only) |
| 2026-11-19 | **Ontology grounding (TODO-09):** `suggestReview` is **advisory** — a miss, a kind mismatch, or a **name collision** is *not* evidence against a candidate (e.g. `Pet` vs `schema.org/PET`, an individual). The grounding *confirmed* the approved core set; no decision followed. | `MODEL_UML_READINESS_REVIEW.md` §3.6.1 | settled (doc-only) |
| 2026-11-20 | **Attribute policy ratified:** an attribute whose name **is itself a class** is `WRONG_CANDIDATE_TYPE` (not `DUPLICATE`); `DUPLICATE` is reserved for a **true mirror pair** (`X.y` *and* `y.x`); a bare **verb** in the attribute slot is `WRONG_CANDIDATE_TYPE`. | `MODEL_REVIEW_PLAN.md` §5, §12.2 | settled (doc-only) |
| 2026-11-21 | **Attribute vocabulary (F6b/F6c):** the corpus' approved attributes are recorded per owner; the only lexicon word missing from `basic-attributes` is **`duration`**. The `breed`/`weight`/`price`/`fee` names never produced an approved candidate, so adding them now would be guessing. | `UML_GAP_FIX_PLAN.md` §9.1 | settled |
| 2026-11-23 | **The exporter is review-aware:** `ClassDiagram` renders **only approved** candidates, and only classes with approved content or a material collaboration ("no empty boxes"). | `MODEL_UML_READINESS_REVIEW.md` §2 | settled |
| 2026-11-28 | **The review pipeline ran** — and the 1 762 judgements were **not** re-derived: 1 499 were carried over by **identity key** and only 263 needed fresh judgement. This is the standing method for any future re-run. | `MODEL_REVIEW_PLAN.md` status block; `mcp-review-pipeline.md` §10 | settled |
| 2026-11-28 | **The sub-domain partition is the 10-area one** restored from the previous pass (not the advisor's one-cluster-per-use-case proposal); all approved classes assigned, 0 orphans. | `MODEL_REVIEW_PLAN.md` status block | settled |
| 2026-11-30 | **P9 = option (a): parameter review gates the render.** `ResponsibilityCdd.toPlantUmlString()` emits only `approvedParameters()`, making parameter review real and consistent with `approvedAttributes()` / `approvedResponsibilities()`. An **unreviewed** parameter therefore does not render. *(Reconciled 2026-11-30 against the code; the javadoc cites `ANALYSIS_PATTERNS_REVIEW.md` §8.1.)* | `ANALYSIS_PATTERNS_REVIEW.md` §8.6; `ResponsibilityCdd.toPlantUmlString()` | settled |
| 2026-11-30 | **P8 = scope the extraction** (implemented): a parameter is the object the operation's *own* creating match governs, not the union over every match that merged into the operation. | `ANALYSIS_PATTERNS_REVIEW.md` §8.6 | settled |

### 2.4 The model's meaning — pattern normalisation

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-11-27 | **Wave-0: the model is a *Fowler-normalised* model, not a faithful extraction** (option **B**, higher precedence). `FashionCustomer --|> PartyRole`, `AggregateFee --|> Money`, `RuleBoarding --|> Rule`; the raw extraction stays in the DB as evidence (candidates are re-parented, not deleted). This decision is what justifies the synthesis pass. | `PATTERN_NORMALISATION_PLAN.md` §0 | settled |
| 2026-11-27 | **The normalisation must be a *pipeline phase*, not a curation pass** — hand-created rows do not survive a re-run; only code does. | `PATTERN_NORMALISATION_PLAN.md` §1 | settled |
| 2026-11-27 | **Priorities P1–P9** (analysis-pattern gaps): P1 reject synonym edges · P2 Party/PartyRole · P3 Money/Quantity · P4 Observation/TimePeriod · P5 Rule/PostingRule · P6 the `Core` sub-domain · P7 reject non-concepts · P8 parameter scope · P9 parameter review gating. | `ANALYSIS_PATTERNS_REVIEW.md` §6 | settled |
| 2026-11-30 | **`ModelSynthesis` (Phase 2d of `CorpusIngestion`)** implements P1–P7 model-wide, idempotent, **no schema change**: reject synonym edges → reject non-concepts → flatten intra-pattern generalizations → declare abstractions → re-parent members → create `Core`. Order is load-bearing (flatten before re-parent). | `PATTERN_NORMALISATION_PLAN.md` §4 | settled |
| 2026-11-30 | **The RULE abstraction root is `BusinessRule`, not `Rule`** — the bare noun `rule` is a blocked use-case-template word, so `findOrCreate("Rule")` returns `null` and the abstraction had no root (caught live: 9 Core assignments where 10 were expected). | `PATTERN_NORMALISATION_PLAN.md` §5 | settled |
| 2026-11-30 | **Precedence for doubly-claimed words is fixed:** `Length` is a `TimePeriod` (a duration) not a `Quantity`; `Condition` is an `Observation` unless named `Pre-/Post-condition*`; `Status` is a **non-concept** (P7) before it is an `Observation`. | `PATTERN_NORMALISATION_PLAN.md` §5 | settled |
| 2026-11-30 | **Acceptance = idempotence:** the all-zero second run against the real DB is the criterion, not a hand-built-model pass. Measured: 143 → 206 drawn classes, 52 → 162 edges, 7 roots carry 254 of 296 approved generalizations (86 %). | `PATTERN_NORMALISATION_PLAN.md` §9 | settled |
| 2026-11-30 | **The residual is recorded, not silently dropped** — `Pet`/`Service` state subtypes are **not** mechanical and become future P10/P11 (see §3). | `PATTERN_NORMALISATION_PLAN.md` §6 | settled |
| 2026-12-06 | **P11 is *mechanical*, P10 is a *judgement* — and both read one catalogue.** A pattern is mechanical when its members are recognised by a closed head-noun vocabulary, and a judgement when the discriminator is open-ended. `ServiceType` (P11) is mechanical: `SkillNormalisation` (Phase 2e of `CorpusIngestion#reanalyzeAll`, after `ModelSynthesis`) declares it as a `DESCRIPTION`, re-parents every `*Service` **compound** onto it and flattens the old `*Service --|> Service` edges. `PetState` (P10) is a judgement — the adjectives (`Aggressive`, `Unwell`) have no closed vocabulary — so the agent writes it over MCP. | `PATTERN_NORMALISATION_PLAN.md` §6; `pattern-catalogue.md` | settled |
| 2026-12-06 | **One machine-readable catalogue is the single source of truth** — `domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md`, a Markdown file whose fenced `properties` block `PatternCatalogue` parses. It ships in the domain (its reader, `SkillNormalisation`, is a domain service) and is served over MCP as `domox://skills/pattern-catalogue`, so the guidance an agent is given and the rule the pass runs cannot drift. | `pattern-catalogue.md`; `MCP.md` §5 | settled |
| 2026-12-06 | **P11 keeps the base concept un-re-parented** — `Service` (the pattern's `base`) is *not* re-parented onto `ServiceType`; only the `*Service` compounds are, so the description classifies kinds rather than the concept it describes. | `pattern-catalogue.md` | settled |
| 2026-12-06 | **A judgement pattern is written with three thin MCP tools** — `ModelAuthoringMcpTools#createClassCandidate` / `#createGeneralization` / `#createAssociation`, each delegating to the existing domain services (`ClassCandidates`/`CollaboratorCandidates`/`Reviews`), each requiring a `reason`, each idempotent. No parallel model layer. | `ModelAuthoringMcpTools` | settled |
| 2026-12-07 | **The `Product` family needs both halves** — P12 `ProductType` is *mechanical* (`SkillNormalisation` re-parents each `*Product` **kind** onto `ProductType`, a `DESCRIPTION`, and flattens the old `*Product --|> Product` edges; the base `Product` is left un-re-parented) and P13 `ProductState` is a *judgement* (the agent links `ProductState`, a `MOMENT_INTERVAL`, to `Product` and rejects the `*Product` **qualifiers** such as `AppropriateProduct`/`SuitableProduct`). Two catalogue entries, because one entry carries one `mechanical` flag. | `PATTERN_NORMALISATION_PLAN.md` §6.2; `pattern-catalogue.md` | settled |
| 2026-12-07 | **Every `classType` writer also sets `dddArchetype`** — `ModelSynthesis#declare`, `SkillNormalisation` and `ModelAuthoringMcpTools#createClassCandidate` derive it from the Coad archetype via `ClassArchetypeClassifier#suggestDddArchetype` (after `setClassType`, exactly as `CorpusIngestion` Phase 2b), so a declared pattern root is no longer left at the `dddarchetype` default (`ENTITY`). | `PATTERN_NORMALISATION_PLAN.md` §6.2 | settled |
| 2026-12-07 | **A class's `dddArchetype` follows its inheritance — reconciled by Phase 2f.** The archetype is suggested from a class's own shape and an edge's kind from the edge alone, so nothing cross-checked them and the diagram drew a `<<Value Object>>` as a kind of `<<Entity>>`. `ModelConsistency#reconcileDddArchetypes` (Phase 2f — last in `CorpusIngestion#analyzeDocument` and in `synthesizeAll`, and in `ModelSynthesis#synthesizeAll`) makes a class take the archetype of the super-class(es) it inherits from: **inheritance beats shape**, and **`ENTITY` dominates** a conflicting value-object parent (identity cannot be shed); idempotent, cycle-safe, no schema change. The same rule is readable (`#crossArchetypeGeneralizations`) and enforced on the live model by `scripts/check-archetype-consistency.sh` (`check.sh --quick` step 2); a model derived before Phase 2f is fixed by the `domox.CorpusIngestion` action `reconcileAllDddArchetypes` (240 classes corrected on the real model, 2026-12-07). | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-12-07 | **A class's Coad colour (`classType`) follows its inheritance too — the archetype rule's colour twin.** The colour is suggested from a class's own shape, so the model drew the same contradiction in Coad's vocabulary that it drew in stereotype: the abstract `ROLE` `PartyRole` had subclasses spanning all four colours. `ModelConsistency#reconcileClassTypes` (Phase 2f — right after `#reconcileDddArchetypes` in `CorpusIngestion#analyzeDocument` and in `synthesizeAll`) makes a class take the super-class's colour: **inheritance beats shape**, precedence `MOMENT_INTERVAL > ROLE > PARTY_PLACE_THING > DESCRIPTION` (`DESCRIPTION` ranks last because it is the only colour that maps to `VALUE_OBJECT`, so the colour and archetype passes always agree); idempotent, cycle-safe, no schema change. Readable via `#crossColorGeneralizations`, enforced on the live model by `scripts/check-archetype-consistency.sh` (`check.sh --quick` step 2, which now reports both contradictions); a model derived before this pass is fixed by the `domox.CorpusIngestion` action `reconcileAllClassTypes` (319 classes corrected on the real model, 2026-12-07). | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |


### 2.5 The diagram — rendering, layout and interactivity

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-10-29 | **A D3 graph in a list cell must be sized to the cell** — the canvas stays 700px for a correct layout, but the SVG's own `width` is pinned to the visible cell (pin only the height and the graph is clipped away). `@PropertyLayout(cssClass=…)` is a **no-op** on a `@D3Graph` property; hook the generated cell class instead. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-10-31 | **UI changes are verified by *rendering*, not by reading** — `scripts/verify-ui-render.sh` renders a fixture in headless Chromium and asserts computed styles; it is a step of `check.sh`. | `retro-d3-hover-reveal-2026-10-31.md` | settled |
| 2026-11-18 | **Every UML connector is routed orthogonally** by `OrthogonalRouter` (Hanan-grid A*, shortest connector first) — the export's own bends are discarded, because they are where the crossings come from. | `UML_LAYOUT_GEOMETRY.md`, `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-11-18 | **Ports are the middle of an edge, never a corner;** several connectors on one edge are **spread** along it; a generalization **leaves the sub-class's top middle** and all generalizations into one super-class **merge into one trunk** entering along the edge's inward normal. | `UML_LAYOUT_GEOMETRY.md` | settled |
| 2026-11-18 | **A connector label hangs on the middle of the route's longest straight run** (not the route midpoint, which is a corner) and carries a **white halo**. | `UML_LAYOUT_GEOMETRY.md` §Labels | settled |
| 2026-11-18 | **A box is widened to fit its class name** (right, else left, capped by the neighbour) so the diagram keeps **one font size**; a box with no room either way has its one label shrunk client-side. | `UML_LAYOUT_GEOMETRY.md` §Box widening | settled |
| 2026-11-25 | **The sub-domain overview draws each node as a UML *package*** (`"packages":true` in the payload, `"kind":"Package"` per node — the key's *presence* is the mode, there is no `false` spelling); the geometry is untouched, the classes ride in the `attributes` slot. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md`; `retro-overview-package-links-2026-11-25.md` | settled |
| 2026-11-25 | **Every class name in a package body is a link** — one `isClickable(node)` predicate drives the underline, the `pointer` cursor and the click (opens `/wicket/object/<objectType>:<id>` in a new tab); an unpaired line stays inert. The wire change is **additive** (`contents` emitted only when non-empty). | `retro-overview-package-links-2026-11-25.md` | settled |
| 2026-11-25 | **A legend row is its label; the explanation is the row's tooltip** (an SVG `<title>` on the swatch, never inside the `<text>`). The box is measured to its widest label. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-11-25 | **The overview connector's weight is the count it stands for** (`umlLinkWeight`), read only in the package flavour; the collaborations themselves are carried in `"members"` and shown in a hover infobox. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-12-01 | **A connector's kind *is* the UML notation, and each notation is drawn differently.** `ClassDiagram#edgeOf` maps `AssociationType` to a link kind — `GENERALIZATION`/`IMPLEMENTATION` → `generalization`, `DEPENDENCY`/`AGGREGATION`/`COMPOSITION` → their own kind, everything else → `association` — and the client draws a dependency as a dashed line *pointed with an open arrowhead* (PlantUML's `.>`) and an aggregation/composition opening with a diamond at the whole (hollow/filled, `marker-start`). Before this, every non-is-a edge was collapsed to `association`, so TDR42–44's distinction was recorded and exported but invisible in the picture. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-12-01 | **The assembled diagrams' boxes are seeded by `LayoutPort` (Graphviz `sfdp`), the grid is the fallback, and an engine answer that does not name every box is discarded whole** — a layout is a *decoration*, never a page failure (absent, slow or partial engine → the grid, used whole). | `UmlDiagramLayout` javadoc; `retro-sfdp-uml-layout-2026-12-02.md` | settled |
| 2026-12-01 | **Sub-domain banding is no longer a layout constraint** — a force-directed engine clusters by connectivity, so the sub-domain stays a visual channel (the overview's packages, the force flavour's bands) rather than a seed. | `retro-sfdp-uml-layout-2026-12-02.md` | settled |
| 2026-12-03 | **A reviewer assigns a class a semantic FontAwesome icon.** It is persisted on `ClassCdd.icon` as a `ClassIcon` enum (`@Enumerated(STRING)`; unique `faName`, a Private-Use-Area `glyph`, a `meaning`), carried into the diagram payload as the **pair** `iconName`/`iconGlyph` — the glyph as an **ASCII-clean lowercase hex codepoint** (`ClassIcon#glyphHex()`), written **only when both are present** — and drawn by the client immediately left of the class name (the icon-and-name pair centred together in the name compartment), with the name shrunk to the space left of it. An untagged box carries neither key and is unchanged; the overview's packages carry no icon. Listed/assigned over MCP (`listClassIcons` / `assignIconToClass`). | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-12-07 | **A class the model only *uses* as an operation's argument type is joined by a `DEPENDENCY` edge, so it is not drawn floating.** `ClassDiagram#edgesOf` emits the material collaborations **plus** one dependency per (class, argument-type) pair an approved operation implies, labelled with the operation's name, read from the same list the filtered view reads (`model.responsibilityList` → `ResponsibilityCdd#approvedParameters()`). The filtered view keeps such a class (`ModelContent#filteredClasses`), so its box is drawn — but a parameter is not a collaboration, so nothing had joined it. A pair already joined by a collaboration is not doubled (undirected `pairKey`); `graphOverview` uses `overviewOf`, so the overview is unaffected. | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |
| 2026-12-07 | **A method line's parts are their own links — the method name to its `ResponsibilityCdd`, an argument or return type to the `ClassCdd` it names.** `ClassDiagram#nodesOf` splits each approved operation into the pieces the picture draws (`UmlDiagramLayout.MethodLine`; the pieces concatenate to `ResponsibilityCdd#toPlantUmlString()`, so the geometry and the drawing cannot disagree), carried in the payload as `methodSegments` — **additive** (emitted only for a box the assembler split, and only when a piece names a row), so every other box's JSON is unchanged and the client draws `methods` as plain text. The affordance is the same `isClickable(piece)` predicate the box and the package content line use, with a **hover-only** underline (lighter than a class name's standing one, because a box can carry many methods). | `.clinerules/memory-bank/technical/D3-DIAGRAM.md` | settled |

### 2.6 Build, CI and the environment

| Date | Decision | Source | Status |
|---|---|---|---|
| 2026-10-14 | **Spring Boot 4.2.0-M1** (matching Causeway 4.0.0-SNAPSHOT's compiled target); **JUnit is the Boot BOM's 6.x** and sub-6.0 artifacts are **banned by an enforcer rule** so version skew fails the *build*, not the test run. | `retro-boot4-upgrade-2026-10-14.md` | settled |
| 2026-11-20 | **`check.sh` runs the enforcer by execution id** (`@enforce-constraints`) — a bare `mvn enforcer:enforce` checks nothing. `check-mermaid.py` is a CI step, and `ConfigPlaceholderSmokeTest` resolves every no-default `causeway.*` placeholder against `application.yml`. | `retro-boot4-upgrade-2026-10-14.md` | settled |
| 2026-11-20 | **The root pom re-declares the four unreachable snapshot repositories with `<releases>`/`<snapshots>` disabled** — the metadata probe list drops 7 → 3 repositories and downloads from them 30 → 0. | `retro-boot4-upgrade-2026-10-14.md` | settled |
| 2026-11-20 | **A cheap `@SpringBootTest` guardrail covers config placeholders** — `@ConfigurationProperties` defaults are invisible to `@Value`, so a missing property used to surface only at boot. | `retro-boot4-upgrade-2026-10-14.md` | settled |
| 2026-11-20 | **gist is loaded into Fuseki as a named graph** and listed in `domox.rdf.default-graphs` — better ontology grounding with **no Java change**. MCP exposure of any pattern repository must **mirror `OntologyTerms`/`OntologyReviewMcpTools`**, not become a new subsystem. | `pattern-repositories.md` | settled (Phase 1) |
| 2026-12-03 | **The shipped FontAwesome version is READ, never guessed, and `font-awesome` is NOT pinned in any DoMoX pom.** Causeway declares it as a **literal version** in `causeway-viewer-commons-model` (in no BOM), so `scripts/fa-icons.py` reads that pom for the `<causeway.version>` our root pom pins. A pin of our own would win over the transitive declaration and so *freeze* the resolved font while Causeway's `WebJars.java`/`IconDecorator.java`/`wkt-tree-theme.css` move on — and would **mute `--verify`**, which compares `ClassIcon` against the version that actually ships. Re-open only with a drift check comparing our pin to Causeway's declaration. | `.clinerules/memory-bank/technical/FONTAWESOME.md` | settled (doc-only) |

| 2026-12-09 | **A `run_commands` batch holds only *independent* commands — the tool runs them concurrently, so a reader and a mutator in one batch can race, and the wrong answer then looks like a fact.** The tool's own guidance is "independent complete shell commands … safe to run concurrently"; the failure mode is a *false observation*, not an error (verified: a batch's `git status \| grep -c zz-negtest` beat the `mv` that removed that very temp file, so the file read as still present, which looks like a failed cleanup). Same shape as the `mvn … install` + `spring-boot:run` batch, where the app boots against a half-written jar and the symptom is "my change had no effect". **Read first, then act on what came back** — independent *reads* remain the thing to batch. | `.clinerules/commands.md` | settled (doc-only) |


---

## 3. Decisions that are still *open* (decide, then move to §2)

| Ref | Question | Recommendation on record | Source |
|---|---|---|---|
| **Events** | Are events in scope? `EVENTS.md` designs detection from `nsubj`/`dobj`/`advcl`/`xcomp`/`neg`/`obl` but no TDR rule implements any of it; events are outside the current CRC element set. | Decide implement (as a candidate type with its own rules) **or** explicitly out of scope. | `events/EVENTS.md`; `TODO.md` TODO-27 |
| **Pattern catalogue** | Whether to add `PatternCataloguePort` (Phase 2) and the `suggestMissingElements`/`validateModel` completion tools (Phase 3). | Mirror the existing ontology-tool shape; keep strictly advisory. | `pattern-repositories.md`; `TODO.md` TODO-25/26 |

---

## 4. Superseded decisions (kept so they are not re-litigated)

| Date taken | Decision | Superseded by | Source |
|---|---|---|---|
| 2026-10-29 | Keep the **persisted** names historical while renaming the Java classes. | 2026-11-20 persisted-name migration. | `CRC_VOCABULARY_RENAME_SUMMARY.md` *(archived)* |
| 2026-11-19 | *(interim)* bind candidates to their analysis run before moving ownership to the `Corpus`. | 2026-11-20 the one-shared-`DomainModel`-per-`Corpus` decision. | `ORPHAN_CASCADE_DELETION.md` *(archived)* |
| 2026-11-18 | **FIX-3b** left open (return-type mapping deferred). | 2026-11-19 the verb→return-type decision (§13.2). | `UML_GAP_FIX_PLAN.md` §14 |

---

## 5. Source map — what owns what

| Decision area | Owning document |
|---|---|
| Extraction rules (TDR1–TDR45) and the FIX-1…FIX-8 waves | `docs/scratch_pad/UML_GAP_FIX_PLAN.md` |
| The review plan, per-pass policy and the executed run | `docs/scratch_pad/MODEL_REVIEW_PLAN.md` |
| The review *method* (one-file entry point) | `docs/scratch_pad/REVIEW_PLAYBOOK.md` |
| What the reviews are *for*; the UML verdicts | `docs/scratch_pad/MODEL_UML_READINESS_REVIEW.md` |
| Analysis-pattern findings and priorities P1–P11 | `docs/scratch_pad/ANALYSIS_PATTERNS_REVIEW.md` |
| The pattern-normalisation plan and its measurements | `docs/scratch_pad/PATTERN_NORMALISATION_PLAN.md` |
| The metamodel / CRC vocabulary / persistence | `.clinerules/memory-bank/technical/SCHEMA.md` |
| Diagram geometry and its measurements | `docs/scratch_pad/UML_LAYOUT_GEOMETRY.md`, `.clinerules/memory-bank/technical/D3-DIAGRAM.md` |
| External pattern repositories | `docs/domain-modeling/pattern-repositories.md` |
| Build, CI and environment decisions | `docs/scratch_pad/retro-*.md` |
| Completed-milestone how-tos and the old analyses | `docs/scratch_pad/archive/` |

