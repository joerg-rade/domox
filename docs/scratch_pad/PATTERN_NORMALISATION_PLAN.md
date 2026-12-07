# Pattern-normalisation plan — turning P1–P7 into a durable pipeline phase

> **Kind:** live plan / spec of the work in progress. Read it in full; re-read it as the work
> proceeds. It is the steering document for the *pattern-normalised model* wave.
> **Derived from:** `ANALYSIS_PATTERNS_REVIEW.md` §3–§6 (the findings and priorities P1–P9).
> **Companion:** `UML_GAP_FIX_PLAN.md` (the extraction fixes FIX-1…FIX-8, all landed) — this plan
> takes over where that one stops: FIX-* fixes *what the extractor produces*, this fixes *what the
> model means*.
> **Status:** decided 2026-11-27 — the model is a **Fowler-normalised model**, not a faithful
> extraction. That decision is what justifies the synthesis pass below.

## 0. The Wave-0 decision, and why it is the whole plan

`ANALYSIS_PATTERNS_REVIEW.md` left one question open, and it gates everything else:

| Option | Consequence |
|---|---|
| **A. Faithful extraction** | The diagram shows what the corpus literally says. `FashionCustomer`, `AggregateFee`, `RuleBoarding` are legitimate boxes. P2–P5 are *not* implementable — normalising them would contradict the corpus. |
| **B. Pattern-normalised model** ← **chosen** | The diagram shows the *analysis patterns* the corpus expresses. `FashionCustomer --\|> PartyRole`, `AggregateFee --\|> Money`, `RuleBoarding --\|> Rule`. P1–P7 are implementable. |

**Decision: B, with higher precedence.** The normalised model wins wherever the two disagree; the
raw extraction stays in the database as evidence (the candidates are not deleted, they are
re-parented).

## 1. The one thing that decides *how* this can be built

`scripts/wipe-derived-model.sql` deletes `review`, `subdomain` and **every** candidate row, and
`CorpusIngestion#reanalyzeAll()` re-derives them from the persisted sentences. A decision survives a
re-run only through the §10 **identity key** (`name` / `(owner, name)` / `(type, source, target)` in
`.clinerules/memory-bank/workflows/mcp-review-pipeline.md` §10) — carry-over replays *decisions*, not
*rows*.

Therefore:

> **Hand-created rows do not survive a re-run. Only code does.**
> P2–P5 must be a **pipeline phase**, not a curation pass.

That is the entire reason this plan adds a service rather than a checklist.

## 2. Severity and priority

| Key | Meaning |
|---|---|
| **S1** | the model is wrong about a core concept |
| **S2** | the model is structurally misleading |
| **S3** | the model is noisy |

| Key | Meaning |
|---|---|
| **P0** | blocks the rest |
| **P1** | do next |
| **P2** | do after P1 |
| **P3** | do when convenient |

## 3. Dependency tree and wave ordering

```text
Wave 0  scope decision (pattern-normalised)           — taken
   │
Wave 1  P1 + P7   curation-only, no abstraction        — S2/P1/XS · S3/P1/XS
   │        └─ removes ~24 approved SYNONYM edges and any verb/artefact box
   │
Wave 2  the synthesis pass  (ModelSynthesis, Phase 2d) — S1/P0/L
   │        ├─ declares the abstraction classes
   │        ├─ re-parents every member
   │        ├─ flattens intra-pattern generalizations
   │        └─ creates + populates the CORE sub-domain   (P6)
   │
Wave 3  the abstractions, each: declared → re-parented → re-measured
   ├─ P2  Party / PartyRole        S1 · P1 · M
   ├─ P4  Observation / TimePeriod S2 · P1 · M
   ├─ P3  Money / Quantity         S2 · P2 · M
   └─ P5  Rule / PostingRule       S1 · P2 · L
   │
Wave 4  re-measure, then decide the residual (§6)
```

**Wave 1 needs no code at all** and delivers the largest clarity gain per unit of effort — but it is
*not* durable on its own, so Wave 2 immediately re-implements it in code. Wave 1 is therefore run as
a *verification* of the code, not as a separate deliverable.

## 4. What the synthesis pass does, in order

`ModelSynthesis#synthesize(DomainModel)` — model-wide, idempotent, **no schema change**:

| # | Step | Priority | Effect |
|---|---|---|---|
| 1 | `rejectSynonymEdges` | **P1** | every `AssociationType.SYNONYM` collaboration is rejected — `Customer == Owner`, `Fund == Card`, `Up == Referral` stop being drawn edges |
| 2 | `rejectNonConcepts` | **P7** | every class in the curated non-concept list is rejected — the verb boxes (`Enroll`, `Meet`, `Up`) and system artefacts (`SystemAction`, `IDCase`) |
| 3 | `flattenIntraPatternGeneralizations` | P2–P5 | a generalization whose **both** ends are pattern members is rejected — `FashionCustomer --\|> Customer`, `Age --\|> Health`, `LongTerm --\|> Term` all go; a member keeps only its abstraction edge |
| 4 | `declareAbstractions` | P2–P5 | the abstraction classes are created if absent and **approved by the pass itself** |
| 5 | `reparentMembers` | P2–P5 | every member gets one approved `member --\|> abstraction` generalization |
| 6 | `assignCore` | **P6** | the `Core` sub-domain is created (`SubDomainClassification.CORE`) and every abstraction class is assigned to it |

**Order is load-bearing** for steps 3 → 5: flattening runs *before* re-parenting, and an abstraction
root is deliberately **not** a vocabulary member, so the pass can never reject the edges it just
created.

## 5. The abstractions

| Abstraction | Members (last word of the class name, or a prefix) | Re-parents onto |
|---|---|---|
| **Party** (P2) | `Person`, `Organization`, `Company`, `Clinic`, `Store`, … | `Party` |
| **PartyRole** (P2) | `Customer`, `Owner`, `Staff`, `Veterinarian`, `Adopter`, … and every compound (`FashionCustomer`, `PrimaryCustomer`) | `PartyRole` |
| **Money** (P3) | `Fee`, `Cost`, `Charge`, `Surcharge`, `Refund`, `Tax`, `Deduction`, `Total`, … | `Money` |
| **Quantity** (P3) | `Size`, `Age`, `Ratio`, `Quantity`, `Count`, `Weight`, … | `Quantity` |
| **Observation** (P4) | `Health`, `Sign`, `Symptom`, `Illness`, `VaccinationHealth`, `Temperament`, … | `Observation` |
| **TimePeriod** (P4) | `Period`, `Time`, `Date`, `Day`, `Timeslot`, `Term`, `ValidityPeriod`, … | `TimePeriod` |
| **Rule** (P5) | `Rule*`, `Requirement*`, `Pre-condition*`, `Post-condition*`, `Policy`, `Standard` | `BusinessRule` |

Three **support classes** are declared alongside, because the pattern needs them to exist even when
the corpus never named one: `Person`, `Organization` (Fowler's `Party = Person | Organization`) and
`PostingRule` (a `Rule` at the knowledge level). Each is re-parented by the ordinary member rule —
`PostingRule`'s last word *is* `Rule`.

Precedence is fixed and documented, because a few words are claimed twice: `Length` is a
`TimePeriod` (a duration) rather than a `Quantity`; `Condition` is an `Observation` unless the name
is `Pre-condition*`/`Post-condition*`; `Status` is a **non-concept** (P7) before it is an
`Observation`.

**One root had to be renamed, and the reason is a guard, not a preference.** The bare noun `rule` is
in `domox.nlp.use-case-blocked-nouns` (it is a use-case template header word), so
`ClassCandidates#findOrCreate("Rule", …)` returns `null` and the RULE abstraction had **no root** —
observed live as 9 Core assignments where 10 were expected, and as the `Rule*` family silently
receiving no re-parent edge. The root is `BusinessRule`, whose head noun *is* `rule`, so it is still a
member of its own pattern and the self-re-parent skip still applies. **This is the kind of failure the
live run exists to catch**: the offline test used a hand-built model where no noun is blocked, so it
passed while the real model could not.

Effort: **XS** ≤ 30 min · **S** ≤ 2 h · **M** ≤ 1 day · **L** > 1 day.


## 6. The residual — what this plan deliberately does **not** fix

The review's Finding 2 names `Pet` (8 subtypes), `Owner` (7) and `Service` (8) as the subtype
explosion. Only the **role** families are mechanical: `Owner`/`Customer`/`Staff` compounds end in a
role noun, so a vocabulary test collapses them. The rest is not:

| Residual | Why it is not mechanical | Recommendation |
|---|---|---|
| `AdoptablePet`, `AggressivePet`, `CurrentPet`, `IneligiblePet`, `SuitablePet`, `UnwellPet`, … | These are **states** of a `Pet`, not subtypes — but the discriminator is an *adjective* (`Aggressive`, `Unwell`) and there is no closed vocabulary for one. Rejecting them would be a curation judgement, not a rule. | **Resolved 2026-12-06 as P10** — `PetState` as an `Observation` (`MOMENT_INTERVAL`) of a `Pet`, applied by the agent over MCP. See §6.1. |
| `AnxiousService`, `BoardingService`, … | Same shape: the compound is a *kind of service*, which is a `Description` (`ServiceType`), not a subclass. | **Resolved 2026-12-06 as P11** — `ServiceType` as a `DESCRIPTION`, applied by `SkillNormalisation` (Phase 2e). See §6.1. |
| `Type --\|> Age` and other one-member edges | Only one end is a pattern member, so flattening leaves them. | Falls out of P10/P11. |
| P8 / P9 (the `ResponsibilityParameter` axis) | Not pattern normalisation at all — extraction scope and review gating. | `ANALYSIS_PATTERNS_REVIEW.md` §8; **both are implemented and reconciled 2026-11-30** — P8 in `CandidateFactory` (a parameter comes from the operation's *own* creating match), P9 in `ResponsibilityCdd.toPlantUmlString()` (only `approvedParameters()` render). See `DECISIONS.md` §2.3. |

Recording the residual is part of the deliverable: a plan that silently stops at P7 would read as if
the subtype explosion were fixed.

### 6.1 P10 and P11 — the residual, resolved (2026-12-06)

The residual above was closed with a **hybrid, catalogue-driven** design: one machine-readable
catalogue, two appliers.

| | P11 — `ServiceType` | P10 — `PetState` |
|---|---|---|
| **Kind** | *mechanical* (a closed head-noun vocabulary) | *judgement* (open-ended adjectives) |
| **Applied by** | `SkillNormalisation` — Phase 2e of `CorpusIngestion#reanalyzeAll` | the agent, over MCP |
| **Root** | `ServiceType`, a `DESCRIPTION` | `PetState`, a `MOMENT_INTERVAL` |
| **Shape** | each `*Service` **compound** re-parented onto `ServiceType`; the old `*Service --\|> Service` edges flattened | `PetState` linked to `Pet` by an association (`Pet has PetState`); the `*Pet` state classes rejected (`WRONG_CANDIDATE_TYPE`) |
| **Home** | `Core` (the pattern descriptions are shared concepts) | — |

**One catalogue, two appliers.** The catalogue is
`domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md` — a Markdown file whose fenced
`properties` block is the machine-readable half, parsed by `PatternCatalogue`. It ships in the
**domain** because its mechanical reader (`SkillNormalisation`) is a domain service and a domain module
cannot read a webapp resource; it is served over MCP as `domox://skills/pattern-catalogue` (mirroring
the identification catalogue), so the guidance an agent is given and the rule the pass runs cannot
drift.

**Why the two halves differ, and why that is not a compromise.** A pattern is *mechanical* exactly when
its members are recognised by a closed vocabulary (a head noun: `*Service`), and a *judgement* exactly
when the discriminator is open-ended (an adjective: `Aggressive`, `Unwell`, `Adoptable`). The first can
be a rule and must be a pipeline phase (only code survives a wipe); the second cannot be a rule at all,
so the decision is written down by the agent — with `ModelAuthoringMcpTools#createClassCandidate` /
`#createGeneralization` / `#createAssociation`, three thin wrappers over the existing domain services.
The durability tension is stated plainly: a mechanical pattern survives a re-derivation because it is
code; an agent-created P10 row is a *decision* and must be re-run (or carried over by identity key)
after a wipe.

**The base concept is deliberately left alone.** P11 re-parents the `*Service` **compounds** onto
`ServiceType`, but not the bare `Service` (the catalogue's `base`): `ServiceType` *describes* services,
so re-parenting the concept onto its own description would invert the relationship.

### 6.2 P12 and P13 — the product family (2026-12-07)

The same hybrid shape was applied to the review's Finding 2 `Product` family, and — like services — it
needed **both** halves, because the family holds two different things:

| | P12 — `ProductType` | P13 — `ProductState` |
|---|---|---|
| **Kind** | *mechanical* (a closed head-noun vocabulary) | *judgement* (open-ended adjectives) |
| **Applied by** | `SkillNormalisation` — Phase 2e | the agent, over MCP |
| **Root** | `ProductType`, a `DESCRIPTION` | `ProductState`, a `MOMENT_INTERVAL` |
| **Shape** | each `*Product` **kind** (`WellnessProduct`, `PetProduct`, …) re-parented onto `ProductType`; the old `*Product --\|> Product` edges flattened | `ProductState` linked to `Product` by an association (`Product has ProductState`); the `*Product` **qualifiers** (`AppropriateProduct`, `SuitableProduct`, …) rejected (`WRONG_CANDIDATE_TYPE`) |
| **Home** | `Core` | — |

The base concept is again left alone: `ProductType` *describes* products, so the bare `Product`
(catalogue's `base`) is not re-parented onto it. The two roots are distinct, because a single catalogue
entry carries a single `mechanical` flag: the *kind* is a rule (`product-type`), the *qualifier* is a
judgement (`product-state`). (The mechanical rule recognises a member by the head noun `product`, so it
matches the whole family; the agent's judgement then decides which of the re-parented members are
really qualifiers and rejects those.)

## 7. Validation harness

No new harness: the pass is measured by the harnesses that already exist.

| Check | What it proves |
|---|---|
| `mvn -o -pl domox-domain test -Dtest='PatternVocabularyTest,ModelSynthesisTest'` | the vocabulary and the pass, offline, on hand-built entities |
| `mvn -o -pl domox-adapter test -Dtest=UmlLayoutIntegrityTest` | every UML geometry invariant still holds over the **real** model |
| `python3 scripts/uml-diagram-report.py --check --payload domox-adapter/target/uml-payloads --payload domox-domain/target/uml-payloads` | the same invariants over the dumps |
| `python3 scripts/ro.py invoke domox.ModelSynthesis synthesizeAll` | the pass, live, idempotent (a second call reports 0 changes) |
| `python3 scripts/ro.py invoke domox.DomainModels downloadPlantUml domainModel=DomainModel:<id> kind=model` | the re-measured model — class/edge counts before vs after |
| `bash scripts/check.sh --units` then full `check.sh` | nothing else regressed |

**Idempotence is the acceptance criterion**, not the counts: the pass must report non-zero work on
the first run against the live model and **zero** on the second. A pass that reports work twice is
creating duplicates.

## 8. Execution status

- [x] Wave 0 — scope decision taken: **pattern-normalised, higher precedence**
- [x] Wave 2 — `PatternAbstraction`, `PatternVocabulary`, `ModelSynthesis` written
- [x] Wave 2 — `Candidate#isRejected()` added (the idempotence guard)
- [x] Wave 2 — wired into `CorpusIngestion#reanalyzeAll()` as Phase 2d
- [x] Wave 3 — P1, P7, P2, P3, P4, P5, P6 all implemented in the pass
- [x] Wave 4 — run live, re-measured, numbers in §9
- [x] Wave 4 — residual decided and recorded in §6
- [x] Housekeeping — the change set is committed (2026-11-30); `git status` is clean.
- [x] Wave 5 — **P11** (`ServiceType`, mechanical): `PatternCatalogue` + the catalogue resource +
      `SkillNormalisation` (Phase 2e of `CorpusIngestion#reanalyzeAll`) + `PatternCatalogueTest` /
      `SkillNormalisationTest`
- [x] Wave 5 — **P10** (`PetState`, judgement): `ModelAuthoringMcpTools` (`listPatternCatalogue` /
      `createClassCandidate` / `createGeneralization` / `createAssociation`) +
      `ModelAuthoringMcpToolsIntegTest`
- [x] Wave 5 — the catalogue served over MCP (`AnalysisPatternsMcp` resource +
      `McpSkills#PATTERN_CATALOGUE`), guarded by `DomainModelingSkillsMcpTest`
- [x] Wave 5 — decisions recorded in `DECISIONS.md` §2.4; see §6.1
- [x] Wave 6 — **P12** (`ProductType`, mechanical) and **P13** (`ProductState`, judgement) added to the
      catalogue (`product-type` / `product-state`), so the `*Product` kinds are re-parented by
      `SkillNormalisation` and the `*Product` qualifiers are the agent's over MCP; see §6.2
- [x] Wave 6 — every `classType` writer (`ModelSynthesis#declare`, `SkillNormalisation`,
      `ModelAuthoringMcpTools#createClassCandidate`) now sets `dddArchetype` too, via
      `ClassArchetypeClassifier#suggestDddArchetype` — the pattern **roots** (`BusinessRule`, `Money`,
      `PostingRule`, `Quantity`, `TimePeriod`, `ServiceType`, `ProductType`) no longer sit at the
      `dddarchetype` default (`ENTITY`)

## 9. Measured effect (live `domox` schema, 2026-11-30)

Applied **without a wipe** — the pass is a post-processing phase, so it ran straight onto the
already-derived model. Backup first: `backups/domox-20261130-105149`.

### What the pass reported

| Run | synonym rejected | non-concept rejected | generalization flattened | member re-parented | Core assigned |
|---|---|---|---|---|---|
| 1st (first boot) | 24 | 2 | 10 | 211 | 9 |
| 1st (after the `BusinessRule` fix) | 0 | 0 | 0 | 43 | 1 |
| **2nd** | **0** | **0** | **0** | **0** | **0** |

The two-step first run is the `Rule`-is-blocked finding of §5, caught only because the run was live.
The **all-zero second run is the acceptance criterion** — the pass is idempotent against the real
database, not just against a hand-built model.

### The model, before and after

| Measure | Before | After | Note |
|---|---|---|---|
| classes | 985 | 992 | +7: the abstractions. **`Quantity`, `Person` and `BusinessRule` already existed** and were adopted rather than duplicated — `findOrCreate` doing its job |
| collaborations (all) | 30 assoc · 171 gen · 52 syn | 30 assoc · **425** gen · 52 syn | the re-parent edges |
| collaborations (approved) | 15 · 52 · **24** | 15 · **296** · **0** | P1 done: **no approved synonym edge remains** |
| approved classes | 435 | 442 | |
| sub-domains | 10 (no `Core`) | **11** — `Core` classified `CORE` with **10** classes | P6 done |
| drawn model (`.puml`, `kind=model`) | 143 classes / 52 edges | **206 classes / 162 edges** | |
| distinct generalization supertypes | 40 | 40 | unchanged — but see below |

**Read the edge mix the right way.** The generalization *share* rose (147 of 162 drawn edges), which
looks like the opposite of what the review asked for — it is not. The review's complaint was that the
generalizations formed a **fragmented** forest: one bespoke supertype per concept (`Customer`,
`Owner`, `Staff`, `Pet`, `Service`, …). Now **7 pattern roots carry 254 of the 296 approved
generalizations (86 %)** — `PartyRole` 85, `BusinessRule` 43, `Observation` 35, `TimePeriod` 29,
`Money` 24, `Quantity` 19, `Party` 19 — and the 33 remaining supertypes carry the other 42 edges. The
distinct-supertype count is unchanged only because 7 new roots replaced 7 old hubs; the *shape* went
from a forest of small trees to seven hub-and-spoke hierarchies.

**The drawn-class count rose (143 → 206) and that is expected.** `ModelContent.includedClasses` keeps
an approved class that has approved content **or** is an end of a material collaboration, so a class
that was previously an empty, unconnected box is now drawn because it has a real generalization onto
its abstraction. The class was always approved and always part of the model; the normalisation gave
it the edge that makes that visible.

### Verified

| Check | Result |
|---|---|
| `ModelSynthesisTest` (13) + `PatternVocabularyTest` (92) | pass |
| `CorpusIngestionTest` (9) — incl. `reanalyzeAllNormalisesTheModelAsItsLastPhase` | pass |
| full `domox-domain` suite (1331) | pass |
| `UmlLayoutIntegrityTest` | pass |
| `scripts/check.sh --quick` | pass |
| `scripts/check.sh --units` (steps 1–9) | pass |
| full `scripts/check.sh` — **all 12 steps** | pass |

