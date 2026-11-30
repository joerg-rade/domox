# Analysis-Pattern Review of the `DomainModels` UML Diagrams

> **Kind:** live review / findings document (not a plan, not an archive).
> **Method:** Fowler *Analysis Patterns* (via the `analysis-patterns` skill) applied to the UML class
> diagrams assembled by `domox-domain/src/main/java/domox/dom/crc/service/DomainModels.java`.
> **Evidence:** the live `domox` schema (database `postgres`) plus the offline payloads in
> `domox-domain/target/uml-payloads/`.
> **Status:** findings only — **no code or model was changed** by this review.
> **2026-11-27:** §8 added (the `ResponsibilityParameter` axis) plus priorities **P8/P9** in §6.
> **2026-11-30:** **P1–P7 are implemented** — the pattern-normalised model was chosen (Wave 0) and
> built as a pipeline phase, `ModelSynthesis` (Phase 2d of `CorpusIngestion`). See
> `PATTERN_NORMALISATION_PLAN.md` for the design, the measured before/after and the residual
> (`Pet`/`Service` state subtypes, which are **not** mechanical). This document stays the findings
> record; the plan is where the decisions live.
> **2026-11-30 (reconciled):** **P8 and P9 are implemented too** — P8 in `CandidateFactory`, P9 in
> `ResponsibilityCdd.toPlantUmlString()`; see §8.6 and `DECISIONS.md` §2.3. The residual state subtypes
> are now `TODO.md` TODO-32 (P10) and TODO-33 (P11).

## 1. Core objective

Assess the three UML class diagrams produced by `DomainModels` — **whole model**, **per sub-domain**,
**sub-domain overview** — against Fowler's Analysis Patterns, and list:

- where a pattern **applies**,
- where it is **missing** and what its absence costs,
- where the diagram exhibits a **known anti-pattern**.

## 2. What was examined (evidence base)

| Source | Fact |
|---|---|
| `ClassDiagram.kt` → `graph` / `graphForSubDomain` / `graphOverview` | Three diagram kinds; nodes = classes, edges = **material** collaborations only |
| `ModelContent.includedClasses` / `rejectEmptyClasses` | Diagrams are **review-aware** — only APPROVED candidates render |
| Live `domox` schema (db `postgres`, schema `domox`) | **970** class candidates, **253** collaborations, **88** attributes, **193** responsibilities, **10** sub-domains |
| Review state | 610 APPROVED / 895 REJECTED → the whole-model diagram draws **425 classes**, **91 edges** (both ends approved) |
| Edge mix — full model | 30 ASSOCIATION (12 %) · **171 GENERALIZATION (68 %)** · 52 SYNONYM (20 %) |
| Edge mix — approved subset (what the diagram shows) | 15 ASSOCIATION (16 %) · **52 GENERALIZATION (57 %)** · 24 SYNONYM (26 %) |

Reproduce with:

```shell
docker exec domox-db psql -U postgres -d postgres -c \
  "SELECT type, count(*) FROM domox.collaboratorcdd GROUP BY type ORDER BY type;"
```

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 3 (component) — extracted diagram constructs mapped to Fowler patterns
flowchart TD
    classDef ok fill:#E9F7EC,stroke:#3FA65A,stroke-width:2px,color:#3D3630
    classDef gap fill:#FDEAEC,stroke:#D9536B,stroke-width:2px,color:#3D3630
    classDef bad fill:#F0EBFB,stroke:#7C5CD1,stroke-width:2px,color:#3D3630

    subgraph DIAG["what the diagram shows"]
        D1["XxxPet --|> Pet<br/>XxxOwner --|> Owner"]:::bad
        D2["Customer == Owner<br/>Fund == Card<br/>Shop == Store"]:::bad
        D3["Health · Age · Sign<br/>Fee · Cost · Size"]:::gap
        D4["RuleX · RequirementX<br/>Pre/Post-condition"]:::gap
    end
    subgraph FOW["Fowler pattern it needs"]
        F1["Party + Party Role<br/>(subtype explosion fix)"]:::ok
        F2["Accountability + Time Period"]:::ok
        F3["Observation + Quantity/Unit<br/>+ Time Period"]:::ok
        F4["Knowledge-level<br/>Posting/Phenomenon Rules"]:::ok
    end
    D1 -->|"refactor into"| F1
    D2 -->|"delete / re-derive"| F1
    D3 -->|"refactor into"| F3
    D3 -.->|"timestamped by"| F2
    D4 -->|"lift to knowledge level"| F4
```

## 3. Applicability map (pattern → verdict)

| # | Fowler pattern | Applies? | Diagram evidence | Verdict |
|---|---|---|---|---|
| 1 | **Party** (Person \| Organization) | ✅ **Strongly** | ~25 `XxxCustomer`/`XxxOwner`/`XxxStaff` classes; `Person`, `Customer`, `Owner`, `Staff`, `Veterinarian`, `Adopter`, `Partner` all siblings | **Missing** — no `Party` supertype, **no `Organization` at all** |
| 2 | **Accountability / Party Role** | ✅ **Strongly** | `Customer->Care/Service/Class/Event/Store`, `Owner->Event/Cost/Environment`, `StaffAdvisor`, `CustomerVeterinarian`, `CustomerTrainer` | **Missing** — role-holding flattened into associations and compound names |
| 3 | **Observation + Measurement** | ✅ **Strongly** | `Health`, `Age`, `Sign`, `Symptom`, `Illness`, `MedicalHistory`, `VaccinationHealth`, `HealthMonitoring`, `Temperament`, `Stress` | **Missing / mis-modelled** as plain classes |
| 4 | **Quantity / Unit / Money** | ✅ **Strongly** | `Fee`, `Cost`, `Charge`, `Size`, `Age`, `Ratio`, `Total`; a bare `Quantity` class exists but wraps nothing | **Missing** — no value objects; money modelled as classes |
| 5 | **Time Point / Time Period** | ⚠️ **Partly** | `Time`, `Date`, `Day`, `Period`, `Timeslot`, `LeadTime`, `ValidityPeriod`, `TrialPeriod`, `PolicyTerm` | **Fragmented** — durations modelled as subtype classes |
| 6 | **Knowledge vs Operational level** | ✅ **Strongly** | `RuleAdopter…RuleRule` (9), `RequirementAdopter…` (8), `Pre-conditionX` (4), `Post-conditionX` (5), `Policy`, `Standard`, `AdmissionRule` | **Conflated** — one class per (rule × context) pair |
| 7 | **Accounting / Transaction (zero-sum)** | ✅ **Applies** | `Payment`, `Account`, `Transaction`, `Charge`, `Fee`, `Refund`, `Credit`, `Tax`, `Fund`, `Deduction`, `TieredPricing` | **Missing** — no Account/Entry/Posting-Rule structure |
| 8 | **Identification Scheme** | ⚠️ **Weak** | `IDCustomer`, `IDCase`, `PaymentField`, `MetadataField`, `OverviewField` | **Missing** — identifiers are ad-hoc classes |
| 9 | **Document / Contract** | ⚠️ **Weak** | `Contract`, `AdoptionContract`, `Agreement`, `Paperwork`, `ApplicationRecord`, `PolicyDocument` | **Missing** — parties/terms/obligations not modelled |
| 10 | **Plan vs Action** (Proposed / Implemented) | ⚠️ **Partly** | `Booking`/`Appointment`/`Schedule`/`RecurPlan` vs `PriorBooking`/`AlternativeDate`/`AlternativeMethod` | **Ad-hoc** — no plan/actual distinction |

## 4. Detailed findings

### ✅ Finding 1 — The **Party** pattern is the single biggest gap

The diagram is riddled with *role-as-subclass*:

- `ActorCustomer`, `ActorOwner`, `ActorStaff`;
- `BoardingCustomer`, `DaycareCustomer`, `FashionCustomer`, `FlowCustomer`, `InsuranceCustomer`,
  `MerchandiseCustomer`, `PetCustomer`, `PhotographyCustomer`, `ServicesCustomer`,
  `SocializationCustomer`, `StoreCustomer`, `ThemedCustomer`, `TrainingCustomer`, `TriggerCustomer`,
  `UCCustomer`, `WellnessCustomer`, `WorkshopsCustomer`, `IDCustomer`, `NameCustomer`
  — **20+ role classes for one concept**;
- `PrimaryCustomer`, `PotentialOwner`, `ProspectiveOwner`, `ConnectOwner`, `HelpOwner`;
- **no `Organization`** anywhere, and **no `Party`** supertype.

**Fowler fix:** `Party` (Person | Organization) + `Party Role` subtypes, and let the *context*
(`Boarding`, `Fashion`, `Wellness`) be a **Party Role Type** rather than a class-name prefix. This
collapses ~25 boxes and their generalizations into one hierarchy.

### ❌ Finding 2 — **Subtype explosion** is the diagram's dominant structure

**171 of 253** edges (68 %) are generalizations; **52 of 91** in the approved diagram (57 %). The
pattern repeats on every base concept:

| Base class | Subtype count in diagram | Examples |
|---|---|---|
| `Pet` | 8 | `AdoptablePet`, `AggressivePet`, `AlternativePet`, `CurrentPet`, `IneligiblePet`, `SimilarPet`, `SuitablePet`, `UnwellPet` |
| `Owner` | 7 | `PotentialOwner`, `ProspectiveOwner`, `ConnectOwner`, `HelpOwner`, `PetOwner`, … |
| `Service` | 8 | `AnxiousService`, `AdditionalService`, `GroomService`, `IncompleteService`, `ProfessionalService`, `RelatedService`, `UnavailableService` |
| `Product` | 6 | `AppropriateProduct`, `OnlyProduct`, `RelatedProduct`, `SuitableProduct`, `SupplementaryProduct` |
| `Fee` / `Cost` | 5 / 3 | `ApplicableFee`, `DailyFee`, `ExtraFee`, `ProratedFee`, `VeterinaryCost`, `TotalCost` |
| `Time` | 4 | `LeadTime`, `NearTime`, `LimitedTime`, `RealTime` |

These are **qualifiers of a relationship or an attribute** (*an Unwell Pet*, *a Suitable Product*),
not subtypes. Fowler's remedy: a **type/classification attribute** (`Pet.suitability`,
`Pet.healthState`) or a **Phenomenon Type** — not a subclass.


### ❌ Finding 3 — **52 SYNONYM edges corrupt the diagram's semantics**

The diagram *asserts semantic equivalence* between unrelated concepts. In the **approved** subset
alone:

```text
Customer == Owner        Fund == Card           Shop == Store
Schedule == Store        Profile == Photo       Customer == Attendee
```

In the full model: `Age == Health`, `Age == Environment`, `Age == Reference`, `Category == Collar`,
`Category == Food`, `Item == Payment`, `Item == Medication`, `Item == Shipping`, `Item == Tax`,
`Type == Size`, `Type == Age`, `Photo == History`, `Up == Referral`.

⚠️ **None of these is an analysis pattern** — they are NLP extraction errors (a fund is not a card; a
shop is not a store *type*; a customer is not an owner). They survive review and render as real
diagram edges, so they are the **highest-value, lowest-cost fix**: each one removed clarifies the
picture.

### ⚠️ Finding 4 — Health/measurement data should be **Observation + Quantity + Time Period**

`Health`, `Age`, `Sign`, `Symptom`, `Illness`, `MedicalHistory`, `VaccinationHealth`,
`HealthMonitoring`, `Temperament`, `Stress`, `ProfessionalDiagnosis` are all **observations of a pet
over time**, but the diagram models them as peers and then wires them incoherently:

```text
Age --|> Health      Age --|> Environment     Age --|> Reference
Type --|> Age        Coverage == Age         VaccinationAge
```

`Age` is simultaneously a *measurement*, a *classifier* (supertype of `Type`), and a *synonym* of
`Health`/`Environment`/`Reference`. **Fowler fix:** `Observation` (timestamped, with provenance) of a
**Phenomenon Type**, whose value is a **Quantity** (amount + Unit). That removes `Age`, `Sign`,
`Symptom` as classes and makes the vaccination/health records a proper time series.

### ⚠️ Finding 5 — Time is fragmented; durations are modelled as subtypes

`Time` has four subtype classes (`LeadTime`, `NearTime`, `LimitedTime`, `RealTime`), and durations
appear as `Period`, `LongTerm --|> Term`, `ValidityPeriod`, `TrialPeriod`, `PolicyTerm`,
`SessionLength`, `Timeslot`, `Day`, `Date`. **Fowler's Time Period / Time Point** value objects
collapse these into two reusable types and let every temporal class (`Booking`, `Policy`, `Trial`,
`Stay`) carry a period instead of a bespoke duration class.

### ⚠️ Finding 6 — **Knowledge level conflated with operational level**

The diagram contains whole families that are *rules about* the domain, modelled as ordinary classes
**siblings to the instances they govern**:

- `RuleAdopter`, `RuleBoarding`, `RuleCare`, `RuleGrooming`, `RuleMerchandise`, `RuleOrder`,
  `RuleParticipation`, `RuleProduct`, `RuleRule`;
- `RequirementAdopter`, `RequirementBoarding`, `RequirementGrooming`, `RequirementMerchandise`,
  `RequirementOrder`, `RequirementParticipation`, `RequirementProduct`, `RequirementRule`;
- `Pre-conditionCatalog/Shop/Stock/Store`, `Post-conditionCustomer/Enrollment/Order/Purchase/Transaction`;
- `Policy`, `PolicyTerm`, `PolicyDocument`, `AdmissionRule`, `EventPolicy`, `InterruptionPolicy`,
  `RefundPolicy`, `SafetyPolicy`, `TicketPolicy`, `Standard`, `ApplicableStandard`, `ProtectionRule`.

This is textbook **"one class per (rule × context) pair"**. Fowler's Knowledge-level **Posting Rule /
Phenomenon Type / Accountability Type** replaces the 30+ classes with a handful of rule objects keyed
by type — and the `Pre-condition*`/`Post-condition*` families become the rule's guard/effect, not
classes.


### ⚠️ Finding 7 — Money has no **Quantity**, and the accounting structure is absent

`Fee`, `Cost`, `Charge`, `TotalCost`, `VeterinaryCost`, `DailyFee`, `ExtraFee`, `ApplicableFee`,
`ProratedFee`, `Surcharge`, `Refund`, `PartialRefund`, `Credit`, `Tax`, `Deduction` are **all plain
classes**, and there is **no `Money`/`Amount`/`Unit`** value object. Worse, the accounting chain is
semantically broken by approved synonym edges (`Fund == Card`, `Item == Payment`). Fowler's **Account
+ Entry + Transaction** (zero-sum, with Posting Rules) fits `Payment`/`Refund`/`Credit`/`Deduction`/
`PackageDeduction` and would make `TieredPricing`/`ProratedFee` a **Posting Rule**.

### ❌ Finding 8 — Non-concepts and process artefacts rendered as classes

The diagram draws boxes for **verbs and stop-words**: `disclose`, `enroll`, `exceed`, `meet`,
`update`, `Up` (→ `Up == Referral`), `Off`, `Pos`, `Second`, `Rest`, `Set`, `Share`, `Use`, `Print`,
`Return`, `Page`, `Other`, `Part`, `Out`. And for **system artefacts** that are not domain concepts:
`SystemAction`, `SystemUpdate`, `SystemBook`, `SystemIssue`, `SystemRoute`, `CustomerSystem`,
`ShopSystem`, `PetSystem`, `IDCase`, `UCCase`, `ValueCase`, `ACase`, `CaseCase`, `WorkshopsCase`.
Also **mutable state as a class**: `Status`, `Update`, `InventoryUpdate`, `GroomerUpdate`, `Progress`,
`CompletionRecord`.

**Fowler fix:** verbs → responsibilities on the noun that owns them; system artefacts → out of the
domain model; mutable state → an `Observation`/state history.

## 5. Sub-domain overview findings (the third diagram)

The overview aggregates every **cross-sub-domain** collaboration into one weighted package edge. Two
structural problems are visible in it:

- **`Unassigned` and `Shared` dominate the coupling.** Of the 40 cross-sub-domain edges, **68
  collaborations involve a class with *no* sub-domain** (`(none)`) and **26 involve `Shared`** — more
  than any business sub-domain. The overview therefore reads as *10 areas wired through an
  unpartitioned middle*, not a core with supporting areas.
- **No `CORE` sub-domain exists.** 9 of 10 sub-domains are `UNCLASSIFIED`; only `Shared` is
  `GENERIC`. The pattern-derived abstractions (`Party`, `Accountability`, `Observation`, `Time
  Period`, `Money`) have **no home** — they belong in a `CORE` or `Shared` kernel, and both are
  effectively empty of them.

💡 This is the most actionable overview finding: **the absence of a core is why the sub-domains are so
heavily cross-wired** — each sub-domain re-invents `Customer`, `Pet`, `Fee`, `Time` locally (hence
`FashionCustomer`, `WellnessCustomer`, `DaycareCustomer`, …).

## 6. Priority recommendations

```text
P1  Delete the 52 SYNONYM edges          → highest clarity gain, no design risk
    (Customer==Owner, Fund==Card, …)
P2  Introduce Party + Party Role         → collapses ~25 classes + 20 generalizations
    (Person | Organization; role types)
P3  Introduce Quantity/Unit + Money      → Fee/Cost/Charge stop being classes
P4  Introduce Observation + Time Period  → Health/Age/Sign/Vaccination become readings
P5  Lift Rule*/Requirement*/Pre/Post-*   → knowledge level, keyed by type
    to Posting/Phenomenon Rules
P6  Split Shared into a real CORE        → gives the P2–P5 abstractions a home and
    + Shared kernel                         cuts the (none)/Shared cross-wiring
P7  Remove verb & system-artefact boxes  → disclose/enroll/Up/SystemAction/IDCase
P8  Fix the parameter extraction          → scope to the match's own sentence and stop
    (see §8)                                merging across matches; dedupe case-insensitively
P9  Decide the parameter review's fate    → either gate the render on parameter approval,
    (see §8.6)                              or drop ResponsibilityParameter from the queue
```

> **P8/P9 added 2026-11-27** by the `ResponsibilityParameter` pass — see §8. They are *code*
> decisions, not curation decisions, and they are the reason that pass produced no review rows.

## 7. Caveats

- **Figures are the raw model** (970 classes / 253 edges); the rendered diagram shows the **approved
  subset** (425 classes / 91 edges). Each anti-pattern cited above (the synonym edges, the
  `Pet`/`Owner` subtype explosion) was verified to **survive into the approved diagram**, so the
  findings apply to what a reader actually sees.
- The PlantUML text is now only a **download** (`DomainModels#downloadPlantUml`); the picture is
  client-side D3 (`UmlDiagramLayout`). The structural findings are about the **assembled content**
  (`ClassDiagram`), so they hold for both the picture and the `.puml` export.
- This document assesses pattern **applicability**, not a refactoring plan. Turning P1–P4 into a
  concrete re-extraction/curation task list for the review pipeline is the natural next step.

## 8. The `ResponsibilityParameter` axis (added 2026-11-27)

**Why this section exists.** The review pipeline's queue (`Reviews#nextUnprocessed`) walks
`Candidate.SUBCLASSES`, which includes `ResponsibilityParameter` — so once FIX-3 populated the
`responsibilityparameter` table, the MCP queue began handing back **509 unreviewed parameters** and
would not reach "0 unprocessed" without deciding them. This section is the verdict of examining
them through the `analysis-patterns` lens. **It ends in a code recommendation, not in 509 review
rows** — §8.1 and §8.3 are why.

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 3 (component) — how a ResponsibilityParameter is produced, and the dead end it reaches.
%% Vertical and short-labelled so it renders at the full font size (see readability-guide.md).
flowchart TD
    classDef work fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    classDef broken fill:#FDEAEC,stroke:#D9536B,stroke-width:2px,color:#3D3630

    subgraph EXTRACT["extraction · one call per rule match"]
        M1["RuleMatch 1<br/>Groomer · offer"]:::work
        M2["RuleMatch 2…24<br/>Groomer · offer"]:::work
        E["objectNounsOf(match)<br/>that match's sentence objects"]:::work
    end
    subgraph MERGE["merge target · ONE operation"]
        OP["ResponsibilityCdd<br/>Groomer.offer()"]:::work
        PARAMS["20 ResponsibilityParameter<br/>union of all 24 matches"]:::broken
    end
    subgraph RENDER["render · the only reader"]
        PUM["toPlantUmlString()<br/>iterates inputTypeList raw"]:::broken
    end
    REV["a parameter's review<br/>509 unreviewed"]:::broken

    M1 --> E
    M2 --> E
    E -->|"addParameter() appends"| OP
    OP --> PARAMS
    PARAMS -->|"unfiltered"| PUM
    REV -.->|"read by nothing"| PARAMS
```

### 8.1 ❌ Finding 9 — Parameter review is **inert**: nothing reads a parameter's approval

Enumerating **every** reader of `ResponsibilityCdd#inputTypeList` in `src/main` gives three hits,
and none of them filters:

| Reader | What it does |
|---|---|
| `ResponsibilityCandidates#addParameter` | the **writer** (extraction) |
| `ResponsibilityCdd#toPlantUmlString` (line 124; the loop at 128) | the **only renderer** — `for (ResponsibilityParameter p : inputTypeList)` |
| `Candidate.layout.xml` (line 37) | a comment |

`ResponsibilityCdd` contains **no** reference to `isApproved()` at all, and
`ClassCdd#hasOwnModelledContent()` reads only `approvedAttributes()` + `approvedResponsibilities()`.
So approving or rejecting a parameter changes **no diagram, no `.puml` download and no
class-inclusion decision** — a rejected parameter still renders in the signature of an approved
operation. The pipeline is asking for a judgement it never reads.

Reproduce (the writer + renderer are the only callers):

```shell
grep -rn 'inputTypeList' domox-domain/src/main domox-adapter/src/main domox-webapp/src/main
```

### 8.2 ⚠️ Finding 10 — The review plan's scope **excludes** parameters

`MODEL_REVIEW_PLAN.md` §1 defines the review as **1 508 candidates** across `ClassCdd`,
`AttributeCdd`, `ResponsibilityCdd` and `CollaboratorCdd`, and §9's verification SQL unions exactly
those four tables. `ResponsibilityParameter` is in **neither** — the type entered the queue
implicitly, via `Candidate.SUBCLASSES`, and the plan's "unprocessed must reach 0" criterion was
never meant to cover it.

Measured against the live DB (2026-11-27): **509** parameters, **0** reviewed, **0** rule matches
(`responsibilityparameter_rulematch` is empty for all of them). Every parameter's *owner* is
decided — 261 sit on an APPROVED operation, 248 on a REJECTED one — so the owner test the plan uses
for the other passes is already satisfied and yields no further signal.

### 8.3 ❌ Finding 11 — Root cause: parameters **accumulate across rule matches**

`CandidateFactory#addParameters` is called **once per rule match**, and each call appends the object
nouns of *that match's sentence* to the shared operation (`addParameter` dedupes by name, so the list
only grows). An operation is a merge target for every match whose `(class, verb)` it is, so its
parameter list is the **union of every object the verb ever governed in the corpus** — not a
signature.

| Operation | rule matches | parameters |
|---|---|---|
| `Groomer.offer` | 24 | 20 |
| `Customer.provide` | 18 | 19 |
| `Customer.receive` | 17 | 18 |
| `Customer.select` | 14 | 14 |
| `Transaction.confirm` | 9 | 11 |

179 operations carry all 509 parameters (mean 2.8, max 20). `Groomer.offer` reads
`offer(service, class, resource, session, refund, pet, date, facility, daycare, substitute, accessory, item, alternative, notification, credit, transfer, update, plan, product, order)`
— the corpus' whole offering vocabulary glued onto one operation.

```sql
-- operation → its rule-match count vs its parameter count (the accumulation, in one query)
SELECT c.candidatename, rc.candidatename,
       (SELECT count(*) FROM domox.responsibilitycdd_rulematch m WHERE m.responsibilitycdd_id=rc.id) AS matches,
       (SELECT count(*) FROM domox.responsibilityparameter p WHERE p.responsibilitycdd_id=rc.id) AS params
FROM domox.responsibilitycdd rc LEFT JOIN domox.classcdd c ON c.id=rc.classcdd_id
ORDER BY 3 DESC LIMIT 10;
```

**This is the decisive point for the review:** the defect is the *aggregation*, so it is not
expressible as 509 independent approve/reject judgements. Even if the review *were* gating (§8.1),
rejecting 19 of `Groomer.offer`'s 20 parameters one at a time would treat a symptom.

### 8.4 ⚠️ Finding 12 — Case-variant duplicate parameters

`addParameter` dedupes on the raw, case-sensitive name (`name.equals(parameter.getCandidateName())`),
while the parser's lemmas are lower-case and only the *type* is capitalised. So `Trainer.cancel`
carries both `shop: Shop` and `Shop: Shop`, and both `step: String` and `Step: String`. The 509 rows
carry only **256 distinct names**, and 13 operations carry a `step`/`Step` pair.


### 8.5 The lens's verdict on the parameter vocabulary

The `analysis-patterns` lens is about *types*, so this is what the 509 types are:

| Type bucket | All 509 | Of the 261 on APPROVED operations (what renders) |
|---|---|---|
| a type that is an **APPROVED** class | 308 | 177 |
| a type that is a **REJECTED** class | 160 | **66** |
| **primitive / non-class** (`String`, `int`, `double`, `LocalDateTime`, `Date`, `Time`, `Second`, `Day`, `Hour`) | 41 | **18** |

So **84 of the 261 rendering parameters** point at something the model has already discarded, or at a
raw primitive. The lens's mapping is the one §4 already records for attributes — the same three gaps,
in miniature:

| Parameter evidence | Fowler pattern it wants | §4 finding |
|---|---|---|
| `Transaction.confirm(…, date: LocalDateTime, time: Time, second: Second, …)` — three time values on one operation, plus a self-referential `transaction: Transaction` | **Time Period** + **Observation** | Finding 4 / 5 |
| `age: Age`, `health: Health`, `size: Size`, `ratio: Ratio`, `quantity: Quantity` | **Quantity + Unit** | Finding 4 |
| `fee: Fee`, `cost: Cost`, `charge: Charge`, `surcharge: Surcharge`, `premium: Premium`, `total: Total` | **Money** | Finding 7 |
| `arrive(intent: String)`, `add(Step: String)`, `process(register: String, second: Second)`, `Display(message: int)`, `decline(group: String, step: String)` | *extraction noise — no pattern applies* | Finding 8 |

**Verdict: the parameter axis is a minor re-statement of the diagram findings, not a new pattern
gap.** Each time/quantity/money type appears in 1–5 rows, against the 425-class diagram's
`Health`/`Age`/`Sign`/`Fee`/`Cost` boxes. Fixing §4's Findings 4/5/7 fixes the parameter axis with
it — which is why P3/P4 already cover the *pattern* content, and P8 covers the only genuinely
parameter-specific defect (the accumulation).

### 8.6 Recommendation — do not mass-review; fix the extraction, then decide the gate

The 509 parameters encode **two code decisions** and no curation decision:

- **P8 — scope the extraction.** A parameter should be the object the operation's *own* match
  governs, not the union over every match that merged into the operation; and the dedupe should be
  case-insensitive. That turns `Groomer.offer(20 params)` into `Groomer.offer(service: Service)` and
  removes the 41 primitives' noise in the same step. This is a change to
  `CandidateFactory#addParameters` / `ResponsibilityCandidates#addParameter`, with the pure
  collaborator `ResponsibilityParameterExtraction` the natural home for the scoping rule — its
  javadoc already states the contract (*the object nouns the verb governs in the sentence of
  `actionDependency`*); it is the **caller** that widens the scope, by looping over matches.
- **P9 — decide whether a parameter's review means anything.** Either
  - **(a) gate the render** — `toPlantUmlString()` filters `inputTypeList` by `isApproved()`, which
    makes parameter review real and consistent with `approvedAttributes()` /
    `approvedResponsibilities()`. The 509 then *are* worth deciding, and the policy becomes "reject a
    parameter whose type is a rejected class or a raw primitive" (the §8.5 table is that policy's
    target list); **or**
  - **(b) drop the type from the queue** — exclude `ResponsibilityParameter` from the review pipeline
    so the plan's "unprocessed must reach 0" criterion keeps meaning something for the four
    model-bearing types.

**No review rows were written by this pass.** Writing 509 decisions that provably change nothing
would inflate the pipeline's decision count without moving the model. The queue therefore still
reports **509 unprocessed `ResponsibilityParameter` candidates — deliberately — until P9 is decided.**

> **Reconciled 2026-11-30 — P9 was decided as option (a).** `ResponsibilityCdd.toPlantUmlString()` now
> renders only `approvedParameters()`, so parameter review **does** gate the export and the queue is a
> real review backlog rather than a deliberately-ignored one. **P8 is implemented too** (a parameter
> comes from the operation's *own* creating match). The 509 / 242 figures above are the **pre-fix**
> baseline; the decision is recorded in `DECISIONS.md` §2.3.

**Reproduce the §8.2 / §8.5 counts:**

```sql
SELECT count(*) AS params, count(r.id) AS reviewed
FROM domox.responsibilityparameter p LEFT JOIN domox.review r ON r.candidate_id = p.id;
```

```sql
SELECT r.status AS owner_op_status,
       CASE WHEN EXISTS (SELECT 1 FROM domox.classcdd c JOIN domox.review rr ON rr.candidate_id = c.id
                         WHERE c.candidatename = p.type AND rr.status = 'APPROVED') THEN 'APPROVED class'
            WHEN EXISTS (SELECT 1 FROM domox.classcdd c WHERE c.candidatename = p.type) THEN 'REJECTED class'
            ELSE 'primitive / non-class' END AS type_bucket,
       count(*)
FROM domox.responsibilityparameter p
JOIN domox.responsibilitycdd rc ON rc.id = p.responsibilitycdd_id
JOIN domox.review r ON r.candidate_id = rc.id
GROUP BY 1, 2 ORDER BY 1, 2;
```

