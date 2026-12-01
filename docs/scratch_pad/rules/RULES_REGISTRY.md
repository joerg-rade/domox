# TypedDependency Rules (TDR1-TDR45) - Complete Registry

## Overview
The TypedDependency Rules (TDR) system is a rule-based framework for extracting domain models from natural language requirements using Stanford CoreNLP dependency parse trees. All 45 rules are implemented using the RuleBook framework with Spring integration (@RuleBean annotation).

## Rule Registration & Autowiring

### Spring Configuration
All rules are automatically registered as Spring beans through the `@RuleBean` annotation. The framework scans the `domox.dom.rules` package **tree** at application startup (`RuleBookRunner` matches every sub-package with `startsWith("domox.dom.rules")`), and the 45 rules themselves live in `domox.dom.rules.tdr`.

**Key Details:**
- **Framework**: RuleBook (Delivered Technologies)
- **Integration**: Spring with @RuleBean annotation
- **Package**: `domox.dom.rules.tdr` (the rules); the package tree root is `domox.dom.rules`
- **Rule Execution**: Sequential by order number (TDR1.order=1 through TDR45.order=45)

### Automatic Bean Discovery
Rules are discovered through Spring's component scanning:
```java
RuleBookRunner ruleBookRunner = new RuleBookRunner("domox.dom.rules");  // scans the whole tree, incl. .tdr
```

## Rule Categories

### Group 1: Entity & Attribute Extraction (TDR1-TDR13)
Extract domain entities (classes) and attributes (properties) from dependency parse trees.

| Rule | Dependency Types | Purpose | Conditions |
|------|------------------|---------|-----------|
| TDR1 | nsubj, nsubjpass | Extract subject entities | A=VB, B=NN, B≠Basic_Attrib |
| TDR2 | nsubj, nsubjpass | Extract subject attributes | A=VB, B=NN, B=Basic_Attrib |
| TDR3 | dobj, iobj, pobj | Extract object entities | A=VB, B=NN, B≠Basic_Attrib, no amod/advmod, not blocked verb |
| TDR4 | dobj, iobj, pobj | Extract object attributes | A=VB, B=NN, (B=Basic_Attrib OR blocked verb) |
| TDR5 | dobj, iobj, pobj | Extract mod+attribute | A=VB, B=NN, prev=amod/advmod, B=JJ |
| TDR6 | nmod:of | Possessive relationships | A,B=NN, branching on basic-attrib combinations |
| TDR7 | nmod:in | Noun-in-noun relationships | A,B=NN |
| TDR8 | nmod:to/for/from/as | Prepositional noun relationships | B=NN |
| TDR9 | nmod:by/agent/with | Agent noun relationships | B=NN, branch on basic-attrib |
| TDR10 | nmod:poss | Possessive pronoun relationships | A,B condition branching (NN, PREP, PRP$) |
| TDR11 | amod | Adjective modifier relationships | A=NN, B=JJ/VBG, branch on basic-attrib & possession |
| TDR12 | compound | Compound word entities/attributes | A,B=NN, next≠nsubj/dobj, 4-way branching |
| TDR13 | nmod:and/or | Conjunction relationships | A,B=NN, branch on basic-attrib |

**Blocked Verbs** (TDR3-TDR5): entered, inputted, saved, added, has

**Scope guard (TDR10/TDR11) — added 2026-11.** A possessive (`nmod:poss`) or adjectival (`amod`)
branch creates an `AttributeCdd` only when its governor `A` is an **attribute noun** (the
`domox.nlp.basic-attributes` lexicon). This is a scope narrowing, **not** a spec change: the spec
(`docs/application/RULES.txt` §TDR10/TDR11) still reads `nmod:poss(A,B) → Attributes.add(A)`; the
guard only restricts which `A` counts as an attribute. Before it, `their cart` became the attribute
`cart` of `Customer`, `their pet` the attribute `pet`, and `beloved pets` the attribute `beloved pets`
of `Owners` (TDR11) — 26 + 18 of the PetShop model's 109 attribute candidates
(`UML_GAP_FIX_PLAN.md` §13.6). `cart`/`pet`/`pets` name *classes*, and a reference to another class
is an association, not an attribute (decision 3: only built-in types are attributes). The attribute
lexicon is the one FIX-6b/6c extends from the Pass-2 review, so a missing-but-legitimate attribute is
added there rather than by re-widening the guard. TDR11's non-attribute branch now falls through to
`Entity.add(A)`, so a possessed class noun stays an entity — which *supersedes* the original spec's
closing comment ("If A is possessed … `Attributes.add(B + A)` on the possessor"). The rule lines
themselves are untouched, and `RULES.txt` is kept as the historical specification of record, exactly
as for the TDR25/TDR26 guard above.

**Attribute naming — TDR12 (compound), changed 2026-11.** The spec's `Attributes.add(B + A)` /
`Attributes.add(A + B)` records the *whole phrase* as the attribute name, and that leaked the class
name into it: the PetShop model held `pet size`, `pet type`, `item size`, `variant color`,
`product category`. The attribute is now recorded as the **attribute word alone** (`size`, `type`,
`color`, `category`) with the other side carried as the owning class
(`relatedCandidateName`) — the same information, in the shape the UML attribute needs. Two
attribute words ("size color", "description description") name no owning class at all, so the match
records **no** owner and `CandidateFactory` skips it; it used to invent a class called `Unknown` to
own such attributes (12 rows in the model). Rationale: an attribute is a value of a built-in type,
while a reference to another class is an *association* — so an attribute name must be an attribute
noun, never a class name.

**Basic Attributes**: name, number, type, address, level, date, time

### Group 2: Relationship Extraction (TDR14-TDR23)
Extract relationships between entities and their actions.

| Rule | Dependency Pattern | Output |
|------|-------------------|--------|
| TDR14 | nsubj(V,E1) & dobj(V,E2) | E1 (V) E2 |
| TDR15 | nsubjpass(V,E1) & nmod:by/agent(V,E2) | E1 (V) E2 |
| TDR16 | nmod:of(E1,E2) | E1 (has) E2 |
| TDR17 | nsubj(V,E1) & dobj(V,E2) & nmod:of(E2,E3) | E1 (V) E2; E2 (has) E3 |
| TDR18 | nsubj(V,E1) & dobj(V,E2) & nmod:to(V,E3) | E1 (V) E2; E2 (V to) E3; E1 (V to) E3 |
| TDR19 | nsubjpass(V,E1) & nmod:to(V,E2) | E1 (V to) E2 |
| TDR20 | nsubj(V,E1) & nsubjpass(V,E2) & nmod:to(V,E3) | E1 (V) E2; E1 (V to) E3; E2 (V to) E3 |
| TDR21 | nsubj(V,E1) & nmod:in(V,E2) | E1 (V in) E2 |
| TDR22 | nsubj(V,E1) & nmod:for(V,E2) | E1 (V for) E2 |
| TDR23 | nmod:as(V,E1) & dobj(V,E2) | E1 (V) E2 |
| TDR42 | nsubj(V,E1) & nmod:from(V,E2) | E1 (V from) E2 — **`DependencyCdd`** (`DEPENDENCY`) |
| TDR43 | dobj(V,E1) & nmod:to(V,E2), V ∈ {send, forward, route} | E1 (V to) E2 — **`DependencyCdd`** (`DEPENDENCY`) |
| TDR44 | nmod:on(E1,E2) | E1 (on) E2 — **`AggregationCdd`** (`AGGREGATION`) |

**TDR42–TDR44** were added by TODO-28 (the three `(future)` patterns in
`docs/association-type-categorization.md`).  They are the first relationship rules to carry a
non-default `AssociationType`: they record the candidate types `DependencyCdd` / `AggregationCdd`,
which `CandidateFactory` maps to `AssociationType.DEPENDENCY` / `AGGREGATION` (the pattern
`GeneralizationCdd`/`SynonymCdd` already used).  TDR43 overlaps TDR18 on the same `dobj + nmod:to`
pair — see the note in the categorization doc.

### Group 3: Descriptor & Multiplicity Rules (TDR24-TDR26)
Extract entity descriptors (TDR24) and multiplicity constraints (TDR25-TDR26).

The multiplicity value is recorded in **UML notation** (UML 2.5 §7.5.3) — `MultiplicityNotation`
translates the parser's token: `01`→`1`, `one`→`1`, `2..4`→`2..4`, `2+`→`2..*`, `at most 2`→`0..2`,
`a`/`an`→`1`, `some`→`1..*`, `each`/`every`/`all`/`any`/`many`/`multiple`→`*` (i.e. `0..*`), and any
token carrying no usable count → `*`.

| Rule | Dependency | Condition | Output |
|------|------------|-----------|--------|
| TDR24 | amod(E,JJ) | - | descriptor.add(E, JJ) |
| TDR25 | nummod(E,CD) | - | multiplicity.add(E, UML(CD)) |
| TDR26 | det(E,DT) | DT in {Each, All, some, Any, Many, Every, multiple} | multiplicity.add(E, UML(DT)) |
| TDR26 | det(E,DT) | DT in {a, an} | multiplicity.add(E, 1) |

**Scope guard (TDR25/TDR26) — added 2026-11.** A `nummod`/`det` whose governor `E1` is a *use-case
metadata noun* is **not** recorded. This is a scope narrowing, **not** a spec change: the spec
(`docs/application/RULES.txt` §TDR25/TDR26) still reads `nummod(E1, CD) → multiplicity.add(E1, CD)`;
the guard only restricts which `E1` counts as an entity.

Measured on the PetShop corpus before the guard: of TDR25's 44 matches, 15 were `UC` and 15
`sentence` — i.e. `"… Use Case ID UC - 09 …"` and `"A use case elaborated from sentence 10 of …"` —
plus `second` (×2, `"within 2 seconds"`), `off` (×1) and two UC-header artefacts (`Accessories`,
`Partner`). Because both rules name their `ClassCdd` candidate after `E1`, each such match also
fabricated a **class** (`Sentence`, `Second`, `Off`, `UC`, `Day`, `Period`, `Time`).

The nouns live in `domox.nlp.use-case-metadata-nouns` (`application.yml`), deliberately separate
from `domox.nlp.use-case-blocked-nouns`: `day`/`time` may be legitimate classes, they are simply not
multiplicities. The predicate is `UseCaseBlockedNouns#isMetadataNoun` (case-insensitive, with the
same plural fallback as the blocked-noun lookup). Known leftovers: `Off`/`Up`, which are POS
mis-tagging (`one-off`, `sign up`) rather than document metadata, and `Accessories`/`Partner`, which
come from the UC-header sentence rather than from a metadata noun — both need a different fix
(the header sentence is itself a candidate for suppression).

### Group 4: Operation/Action Rules (TDR27-TDR37)
Extract operations, user actions, system actions, and exceptions.

| Rule | Dependency Types | Input Verbs | Output |
|------|------------------|-------------|---------|
| TDR27 | nsubj, dobj, nmod:to, mark | input, enter, fill, click, select, add, record, process, validate | Input_Data |
| TDR28 | nsubj, dobj, nmod:to, mark | display, output, retrieve, show, view, print | Output_Data |
| TDR29 | nsubj, dobj, nmod:to, mark | get, send, prepare | Output_Data (if B=system) / Input_Data |
| TDR30 | nmod:by/agent/with | inputted, entered, filled, clicked, selected, added, recorded, processed, validated | Input_Data |
| TDR31 | nmod:by/agent/with | displayed, outputted, retrieved, showed, viewed, printed | Output_Data |
| TDR32 | nsubj, nmod:by | User: input, enter, fill, click, select, add, submit, choose | User_Action |
| TDR32 | nsubj, nmod:by | System: display, output, retrieve, show, view, print, calculate, process, update, delete, search, modify, edit, remove | System_Actions |
| TDR33 | nsubj, nmod:by | receive, accept, get, obtain, acquire, redeem | User_Action |
| TDR34 | xcomp, amod, neg | error, fail, wrong, invalid, incorrect, not | Exceptions |
| TDR35 | advcl, mark | if condition | System_Actions (conditional) |
| TDR36 | nsubj | validate | System_Actions (validation) |
| TDR37 | nsubj, xcomp | continue, restart, go, repeat | System_Action (control flow) |

## Usage Pattern

### Rule Execution
```java
// 1. Create FactMap with input dependencies
FactMap<String> facts = new FactMap<>();
facts.setValue("currentTd", typedDependency);
facts.setValue("previousTd", previousDependency);  // optional
facts.setValue("nextTd", nextDependency);          // optional

// 2. Run rule book
RuleBookRunner ruleBookRunner = new RuleBookRunner("domox.dom.rules");  // scans the whole tree, incl. .tdr
ruleBookRunner.run(facts);

// 3. Extract result
if (ruleBookRunner.getResult().isPresent()) {
    String result = ruleBookRunner.getResult().get().toString();
    // Process result...
}
```

### Rule Firing Conditions
Each rule implements:
- **@When**: Determines if rule applies (returns true/false)
- **@Then**: Generates result string with extraction output
- **@Result**: Stores the rule's output

## TypedDependency Helper Methods

All rules depend on methods in `TypedDependency` class:

### Dependency Type Checkers
- `nsubj()`, `nsubjpass()`, `dobj()`, `iobj()`, `pobj()`
- `amod()`, `advmod()`, `compound()`
- `nmodOf()`, `nmodIn()`, `nmodTo()`, `nmodFor()`, `nmodFrom()`, `nmodAs()`
- `nmodBy()`, `nmodAgent()`, `nmodWith()`, `nmodPoss()`
- `nmodAnd()`, `nmodOr()`
- `mark()`, `xcomp()`, `advcl()`, `nummod()`, `det()`, `neg()`

### Part-of-Speech Checkers
- `isVerbA()`, `isNounA()`, `isNounB()`, `isAdjectiveB()`
- `isBasicAttributeA()`, `isBasicAttributeB()`

### Element Accessors
- `getA()` - Returns dependency governor (first token)
- `getB()` - Returns dependency dependent (second token)

## File Structure

```
domox-domain/src/main/java/domox/dom/rules/          (the engine, 7 files)
├── RuleMatch.java / RuleMatchRepository.java / RuleMatchSignature.java
├── RuleMatches.java / CandidateFactory.java / CandidateResolver.java
├── NlpProperties.java
├── tdr/          (46)  ← TypedDependencyRule.java + TDR1.java through TDR45.java
├── catalog/      (5)   ← Action/ActionVocabulary/BasicAttribute/Generalization/SynonymCatalog
└── lexicon/      (8)   ← NounType, NounTypeLexicon, UseCaseBlockedNouns, AssociationLabel,
                          MultiplicityEvidence/Notation, ResponsibilityOwner/ParameterExtraction

domox-domain/src/test/java/domox/dom/rules/          (mirrors the packages)
├── RuleMatchesTest.java / CandidateFactoryTest.java / CandidateResolverTest.java
├── RuleMatchSignatureTest.java
├── tdr/          ← TypedDependencyRulesTest.java (integration), TDR2Test.java
└── lexicon/      ← the five unit tests for the lexicon classes
```

## Compilation & Testing

### Build
```bash
mvn clean compile -DskipTests
```

### Run Tests
```bash
mvn test -Dtest=TypedDependencyRulesTest
```

### Verify All Rules
```bash
ls -1 domox-domain/src/main/java/domox/dom/rules/tdr/TDR*.java | wc -l
```

Expected: 41 files

## Notes

- Rules execute in sequential order (1-37)
- Each rule is order-independent except where context (previousTd, nextTd) is used
- Basic attributes classification is fixed (name, number, type, address, level, date, time)
- Blocked verbs prevent certain dependency patterns from being classified as entities
- Multiple conditional branches in single rules handle complex scenarios (3-way or 4-way branching)

## See Also
- `../../application/RULES.txt` - Original rule specifications
- `.clinerules/memory-bank/technical/MAVEN.md` - Maven configuration documentation
- RuleBook Documentation: https://github.com/deliveredtechnologies/rulebook

## Group 6: Generalization / Inheritance Rules — Literature Research

> **Status 2026-11-30.** This header used to read "**not yet implemented** in any TDR rule", which was
> **stale**: the generalization rules below (**TDR38–TDR41**) **are** implemented.  The last remaining
> literature pattern — Arora's `"may be"` / `conj:or` generalization ("X may be A or B") — is now
> implemented as **TDR45** (TODO-29), so **every** Group-6 pattern in the literature review has a rule.

The literature review below is the basis for the implemented rules; it comes from the MODELS'16 Arora et al. paper, which in turn synthesizes the Yue et al. (2011) survey and Abbott (1983).

### Primary Source: Arora et al., "Extracting Domain Models from Natural-Language Requirements" (MODELS'16)

**Table 1 — Rule B5 (Generalization — explicit patterns):**
| Trigger | Source | Example |
|---------|--------|---------|
| `"is a"` | Abbott [1], Chen [8], Coad & Yourdon [19] | `"A car is a vehicle."` → Car --|> Vehicle |
| `"type of"` | Yue et al. survey [31] | `"Premium service is a type of service."` → PremiumService --|> Service |
| `"kind of"` | Yue et al. survey [31] | `"SUV is a kind of car."` → SUV --|> Car |
| `"may be"` | Arora et al. [1] | `"Service may be premium service or normal service."` → PremiumService --|> Service, NormalService --|> Service |

**Rule D3 (Adjectival modifier — repurposed from attribute to generalization):**
- *Original*: `amod(NP, ADJ)` → attribute (e.g., "the size is large" → attribute `size`)
- *Repurposed by Arora*: Remove the leading adjective from an NP; the remaining noun becomes the parent concept, the full NP becomes the subclass.
- *Example*: `"Linked Device"` → `amod(Device, Linked)` → Parent: `Device` (from NP minus adjective), Subclass: `Linked Device` (full NP)
- *Caveat*: Attribute inference from adjectives is impractical without user intervention; generalization via D3 requires user to decide when an attribute is more suitable.

**Key finding from Arora evaluation:**
> "Generalizations are typically left tacit in NL requirements and are thus hard to identify automatically. The main rule targeted at generalizations is B5… This rule has limited usefulness when no conscious attempt has been made by the requirements authors to use the patterns in the rule."

### Implemented Generalization Rules (Group 6)

| Rule | TDR | Dependency Pattern | Literature | Conditions | Output |
|------|-----|-------------------|------------|------------|--------|
| Copula generalization | **TDR38** | `nsubj(ParentHead, ChildNoun)` + `cop(ParentHead, is/are)` + `det(ParentHead, a/an)` | Arora B5 | A=NN, B=NN; skip "kind"/"type"/"sort" (see TDR39) | `Child --|> Parent` |
| Kind-of/Type-of generalization | **TDR39** | `nmod:of(TypeKindNoun, ParentNoun)` where TypeKindNoun contains "kind"/"type"/"sort" | Arora B5, Yue survey | B=NN; scan sentence for `nsubj(TypeKindNoun, ChildNoun)` | `Child --|> Parent` |
| Adjectival classifier generalization | **TDR40** | `amod(Noun, Adjective)` where adjective is a classifier | Arora D3 | A=NN, B=JJ/VBG; exclude evaluative adjectives and copula nouns | `Adj+Noun --|> Noun` |
| "may be" alternation | **TDR45** | `nsubj(Y, X)` + modal `aux(Y, may)`/`cop(Y, be)` + `conj:or(Y, A)` | Arora B5 | A=NN, B=NN; subject = parent, head + alternatives = children | `Y --|> X`, `A --|> X` |

### Implementation Details

#### TDR38 — Copula-based generalization
- **when()**: Accepts `nsubj(Governor, Dependent)` where both are nouns and the sentence contains both a `cop(Governor, beVerb)` and `det(Governor, a|an)`. Excludes governors that are "kind"/"type"/"sort" (reserved for TDR39).
- **then()**: Creates a `GeneralizationCdd` RuleMatch with `candidateName=child` and `relatedCandidateName=parent`.

#### TDR39 — Kind-of/Type-of generalization
- **when()**: Accepts `nmod:of(Governor, Dependent)` where the governor lemma contains "kind"/"type"/"sort" and the dependent is a noun.
- **then()**: Scans the sentence for `nsubj(Governor, ChildNoun)` to identify the subclass. Creates a `GeneralizationCdd` RuleMatch.

#### TDR40 — Adjectival classifier generalization
- **when()**: Accepts `amod(Noun, Adjective)` where the adjective is a classifier (not in a stop list and not evaluative), the noun is not in a copula relation (to avoid TDR38/39 overlap), and both POS types are valid.
- **then()**: Creates a `GeneralizationCdd` RuleMatch with `candidateName=Adjective+Noun` (e.g. "LinkedDevice") and `relatedCandidateName=Noun` (e.g. "Device").

#### TDR45 — "may be" / conj:or generalization
- **when()**: Accepts `nsubj(Y, X)` where both are nouns, the sentence contains a modal (`aux(Y, may|might|can|could|must|shall|should|will|would)` or a `cop(Y, be)`), and at least one `conj:or(Y, A)` with a noun dependent.
- **then()**: The **subject X is the parent** (the general category named before "may be"); the predicate-nominal head Y and every `conj:or` alternative A are its children.  Each child is named from its `amod` modifiers plus its noun (e.g. "premium service" → `PremiumService`), and a child that reduces to the parent's own name is skipped.
- **Note:** this is the opposite role assignment from TDR38 (where the subject is the *child*) — hence the modal is required as the distinguishing trigger.  Uses the existing `CONJ_OR` type / `nmodOr()` predicate, previously unused.
- **then()** (cont.): creates one `GeneralizationCdd` RuleMatch per child (`candidateName=child`, `relatedCandidateName=parent`).

#### Phase 2 Integration
- `RuleMatches.createCandidateFromMatch()` handles `"GeneralizationCdd"` candidateType by creating both `ClassCdd` entities (child and parent) and an `CollaboratorCdd` with `AssociationType.GENERALIZATION`.
- `"DependencyCdd"` → `AssociationType.DEPENDENCY` and `"AggregationCdd"` → `AssociationType.AGGREGATION` (TDR42–TDR44) go through the shared `CandidateFactory#createAssociation` helper.
- `AssociationCandidates.create()` and `findOrCreate()` now accept an optional `AssociationType` parameter.

#### New Predicates Added
The following predicates were added to `TypedDependencyPredicates`:
- `cop(TypedDependency)` — checks for `TdType.COP`
- `isBeVerbDependent(TypedDependency)` — checks if dependent is a form of "be"
- `isIndefiniteArticleDependent(TypedDependency)` — checks if dependent is "a" or "an"
- `isKindTypeOrSortDependent(TypedDependency)` — checks if dependent contains "kind"/"type"/"sort"
- `isKindTypeOrSortGovernor(TypedDependency)` — checks if governor contains "kind"/"type"/"sort"

### Implemented Synonym Rules (Group 7)

| Rule | TDR | Dependency Pattern | Literature | Conditions | Output |
|------|-----|-------------------|------------|------------|--------|
| Appositive synonym | **TDR41** | `appos(Head, Alias)` | SYNONYMS.md §1 (Hearst lexico-syntactic) + §2 (POS-Matching) | A=NN, B=NN; lemmas differ | `Head == Alias` |
| "known as" synonym | **TDR41** | `acl:relcl(Head, MarkerVerb)` where MarkerVerb ∈ synonym-markers; partner = noun object of MarkerVerb | SYNONYMS.md §1 ("X, also known as Y") | A=NN; marker verb configured | `Head == Y` |

### Implementation Details

#### TDR41 — Synonym identification
- **then()**: Creates a `SynonymCdd` RuleMatch with `candidateName=head` and `relatedCandidateName=alias` (related type `SynonymPartner`).
- Two triggers in the same rule:
  1. **Apposition** — `appos(Head, Alias)` where both governor and dependent are nouns (POS-Matching rule) and the lemmas differ. This is the dependency-grammar counterpart of parenthetical / appositive name-equivalence.
  2. **Defining relative clause** — `acl:relcl(Head, Marker)` / `acl(Head, Marker)` where the marker lemma is a configured synonym-marker verb (`known`, `termed`, `called`, `referred`, `named`, …). The partner Y is the noun object of the marker verb found elsewhere in the sentence (excluding the clause subject and the head itself).
- **Vocabulary**: `domox.nlp.synonym-markers`, loaded into `TypedDependencyPredicates` by `SynonymCatalog` (`registerSynonymMarkers` / `isSynonymMarker`).
- **New predicates added**: `appos(...)`, `acl(...)`, `aclRelcl(...)`, `isSynonymMarker(...)`.

#### Phase 2 Integration
- `RuleMatches.createCandidateFromMatch()` handles `"SynonymCdd"` candidateType by creating both `ClassCdd` entities (head and partner) and an `CollaboratorCdd` with `AssociationType.SYNONYM`.
- `AssociationType.SYNONYM("==")` was added to represent semantic equivalence (distinct from `GENERALIZATION`, whose PlantUML arrow is `--|>` since 2026-11-23 — it used to be `|>-`, which PlantUML rejects).
- Blocked use-case nouns are filtered for synonym participants, matching the generalization guard.

### Next Steps
1. ✅ Implement TDR38 (copula-based generalization)
2. ✅ Implement TDR39 (kind-of/type-of generalization)
3. ✅ Implement TDR40 (adjectival generalization)
4. ✅ Update `ruleMatches.createCandidatesFrom()` to create generalization links
5. ✅ Add integration tests for TDR38-TDR40 in TypedDependencyRulesTest
6. ✅ Update RULES_EXAMPLES.md with before/after examples for the new rules
7. ✅ Implement TDR41 (synonym identification — apposition & defining constructions)
8. ✅ Add Phase-2 mapping for `SynonymCdd` → `CollaboratorCdd(SYNONYM)` + `AssociationType.SYNONYM`
9. ✅ Add integration tests for TDR41 in TypedDependencyRulesTest and RuleMatchesTest
10. ✅ Update RULES_EXAMPLES.md with before/after examples for the synonym rules
11. ✅ Implement TDR42–TDR44 (the three `(future)` association patterns — TODO-28) with tests
12. ✅ Add `DependencyCdd`/`AggregationCdd` candidate-type mapping to `CandidateFactory`
13. ✅ Implement TDR45 (Arora's `"may be"` / `conj:or` generalization — TODO-29) with tests
