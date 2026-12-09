# TODO — the open work, in suggested order

**Purpose.** The single place where the *open* work is seen, ranked and picked up. It is a **derived
index**, not a source of truth: every item names the document that owns it, and **that document wins if
the two disagree**.

**Compiled / reconciled.** 2026-12-06 (previous revision 2026-11-30, which **removed the closed
history** that used to fill this file — the nine "Closed …" sweeps, TODO-01…24, 28, 29, 30 and 31).
That history is preserved in git and summarised in `DECISIONS.md`; **do not re-open a closed item** —
if it needs to come back, it comes back as a new decision in `DECISIONS.md`, not as a resurrected row
here.

**Sources swept.** `docs/scratch_pad/ANALYSIS_PATTERNS_REVIEW.md`, `PATTERN_NORMALISATION_PLAN.md`,
`MODEL_REVIEW_PLAN.md`, `MODEL_UML_READINESS_REVIEW.md`, `UML_GAP_FIX_PLAN.md`, `REVIEW_PLAYBOOK.md`,
`rules/RULES_REGISTRY.md`, `events/EVENTS.md`, `scratch_pad.md`, `docs/domain-modeling/pattern-repositories.md`,
`docs/association-type-categorization.md`, the four `retro-*.md`, `CODING_STANDARDS.md`.

**Companion.** `DECISIONS.md` is the *settled* half of this consolidation; this file is the *open* half.
An open question that is really a decision-to-make is listed in `DECISIONS.md` §3 **and** here.

---

## 1. Scales

| Pri | Meaning |
|---|---|
| **P0** | blocks the rest |
| **P1** | do next — small, self-contained, high leverage |
| **P2** | needs a decision, a measurement or a re-run first |
| **P3** | backlog — hygiene or a proposal; do it when touching the same area |

| Effort | Rough size |
|---|---|
| **XS** | a line or two; under 15 min |
| **S** | one file, one focused change; under an hour |
| **M** | several files / a new collaborator + tests; half a day |
| **L** | a rule-set change or a bulk pass; a day or more |
| **XL** | a new subsystem; multi-session |

**Risk** is the cost of doing it *wrong or not at all* (the failure it lets through), not the difficulty
of the change.

---

## 2. Every open item

| ID | Area | Issue (one line) | Pri | Effort | Risk |
|---|---|---|---|---|---|
| **TODO-34** | Model | Review the 240 classes Phase 2f reclassified — confirm each generalization is a true IS-A, not described-by (Option C) | P2 | M | Low |
| **TODO-27** | Capability | Event-detection rules (`EVENTS.md`) not implemented — scope decision first | P3 | L | Low |
| **TODO-25** | Capability | Pattern catalogue (Phase 2) + completion tools (Phase 3) not implemented; gist grounding *is* done | P3 | L | Low |
| **TODO-26** | Capability | "Suggest missing model elements" — DoMoX only reviews what it extracted | P3 | XL | Low |

**Count.** 4 open items — **TODO-34** (P2, a review) and three P3 capabilities. No open *defect*: the
DDD archetype contradiction was reconciled on 2026-12-07 (Phase 2f, `DECISIONS.md` §2.4) and is now
guarded by `scripts/check-archetype-consistency.sh`.

**Closed since the last revision (2026-12-06).** TODO-33 (P11 `ServiceType`) and TODO-32 (P10
`PetState`) are **done** — implemented as the catalogue-driven hybrid described in
`PATTERN_NORMALISATION_PLAN.md` §6.1 and recorded in `DECISIONS.md` §2.4. Do not re-open them; the
catalogue (`domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md`) is now the place a
further pattern is added.

---

## 3. Details

Each entry names the document that owns it, what is open, the failure it lets through, the concrete
improvement, and the condition that closes it.

#### TODO-34 — Confirm the Phase 2f reclassifications are true IS-A edges · P2 · M · Risk Low

- **Source:** `.clinerules/memory-bank/technical/D3-DIAGRAM.md` (the `<<stereotype>>` / reconciliation bullet); `DECISIONS.md`
  §2.4 (2026-12-07).
- **Open:** Phase 2f reconciled the model by making every class take the archetype of the super-class it
  inherits from (**inheritance beats shape**, `ENTITY` dominates). On the real model this reclassified
  **240** classes — chiefly the pattern-member families (`*Service --|> ServiceType`,
  `*Product --|> ProductType`, `Provider/Owner/Store --|> PartyRole/Party`) — which is mechanically
  consistent but assumes each such edge is a genuine **IS-A**. Some may be a *described-by* / type-instance
  relation the model rendered as inheritance; those should be re-modelled (a plain `ASSOCIATION`, or a
  shared `IMPLEMENTATION` interface) rather than papered over by the archetype.
- **Risk if skipped:** none functional — the model is consistent and the guardrail is green. The residual
  risk is that an edge that is *not* an IS-A carries a `<<stereotype>>` it should not.
- **Area of improvement:** review the reclassified edges (the families are the place to look), and for each
  that is not a true IS-A, re-model it — **Option C** of the archetype fix. The mechanical half (this
  session) is done; this is the domain judgement half.
- **Done when:** every cross-archetype-prone family has been reviewed and each non-IS-A edge re-modelled or
  confirmed as a true IS-A.

#### TODO-27 — Event-detection rules not implemented · P3 · L · Risk Low

- **Source:** `docs/scratch_pad/events/EVENTS.md`.
- **Open:** the document designs event detection from `nsubj`/`dobj`/`advcl`/`xcomp`/`neg`/`obl` and
  gives example rules, but no TDR rule implements any of it.
- **Risk if skipped:** none — events are outside the current CRC element set (class / attribute /
  responsibility / collaborator).
- **Area of improvement:** if events are wanted, add them as a candidate type with their own rules and
  registry entries — a design decision first, code second.
- **Done when:** a scoped decision is recorded (implement, or explicitly out of scope).

#### TODO-25 — MCP-exposed pattern repositories · P3 · L · Risk Low

- **Source:** `docs/domain-modeling/pattern-repositories.md` (Phase 1 implemented; Phases 2–4 open).
- **Open:** **Phase 1 is done and verified (2026-11-20)** — gist is loaded as the named graph
  `<https://w3id.org/semanticarts/ontology/gistCore>` and resolves through `ontologySearch`. What
  remains is the *pattern* half: **Phase 2** (a curated analysis-pattern catalogue behind a
  `PatternCataloguePort`, consulted by `ReviewAdvisor`) and **Phase 3** (`suggestMissingElements` /
  `validateModel`). No `PatternCataloguePort`, `suggestMissingElements` or `validateModel` exists.
- **Partially addressed 2026-12-06:** a curated pattern catalogue *now exists* — `PatternCatalogue`
  over `domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md`, served over MCP as
  `domox://skills/pattern-catalogue` — and is consulted by `SkillNormalisation` (the mechanical half)
  and by `ModelAuthoringMcpTools` (the judgement half). It is a **domain service**, not a
  `PatternCataloguePort`, and `ReviewAdvisor` does not consult it, so the item stays open: what remains
  is the *port* shape and the completion tools.
- **Risk if skipped:** none functional — the grounding half landed with no Java change. The cost is
  that DoMoX still cannot *suggest* an element the corpus implies but the rules missed (TODO-26).
- **Area of improvement:** mirror the existing `OntologyTerms` / `OntologyReviewMcpTools` shape
  (domain port + domain service + a thin `*McpTools` façade) rather than building a new subsystem;
  keep the advisory-not-decision discipline.
- **Done when:** the pattern catalogue is consulted by `ReviewAdvisor` and a completion tool proposes
  an element for a corpus known to lack one.

#### TODO-26 — "Suggest missing model elements" · P3 · XL · Risk Low

- **Source:** `docs/domain-modeling/pattern-repositories.md` §"Key insight".
- **Open:** DoMoX can only *review* elements it already extracted; it has no capability to suggest an
  element the corpus implies but the rules missed.
- **Risk if skipped:** none — an enhancement, not a defect. Model completeness stays a function of the
  rule set.
- **Area of improvement:** a new advisory service (MCP tool) that proposes additions from the ontology
  + the use-case corpus, kept strictly advisory like `suggestReview`.
- **Done when:** a proposal for a missing class is produced for a corpus known to lack one.

---

## 4. Suggested order

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 2 (container) — the ordering of the remaining backlog, deliberately ONE column.
%% A wide diagram is shrunk to unreadable in a narrow viewer, and every node carries an explicit
%% classDef (an UNSTYLED box renders dark-on-dark in the IntelliJ Cline plugin).  See
%% docs/formatting/readability-guide.md.
flowchart TD
    classDef mid fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    classDef big fill:#F0EBFB,stroke:#7C5CD1,stroke-width:2px,color:#3D3630

    A["1 · TODO-27 — decide whether<br/>events are in scope"]:::mid
    B["2 · TODO-25 — pattern catalogue<br/>port + completion tools"]:::big
    C["3 · TODO-26 — suggest missing<br/>model elements (needs TODO-25)"]:::big

    A --> B --> C
```

**Read it as one column.** The order is *cheapest-and-most-contained first*: TODO-27 is a scope
decision; TODO-25/26 are the only genuinely new subsystem, and TODO-26 depends on TODO-25.

**Nothing here blocks anything else** — all three are P3 backlog, so any one can be picked up
independently, and the whole file can be deferred without a defect surviving.

