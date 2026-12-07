# Reviewer Guide — the human half of the model-review pipeline

**Audience.** A person who reviews the extracted domain model — either in the DoMoX web UI
(the Causeway pages) or, equivalently, through the MCP tools. You are the accountable reviewer:
the machine extracts candidates and narrows the field, but **every step ends in a decision a human
makes and records with a reason**.

**Companion documents.** This guide is the *human-facing* counterpart of the agent-facing method in
`.clinerules/skills/review-and-assemble-model.md` and its runbooks
(`mcp-review-pipeline.md`, `mcp-subdomain-pass.md`, `mcp-icon-pass.md`). Those describe *how an agent
drives the pipeline*; this describes *what a reviewer is deciding, why a human must decide it, and
where the evidence is*. The code and those runbooks are the source of truth — where this guide and
they disagree, they win, and this guide is the thing to fix.

---

## 1. What you are deciding — a gate, not a vote

DoMoX has **no voting and no consensus**. Each candidate is settled by **one recorded decision** —
approve or reject — that carries a **reason** and is attributed to a **reviewer** (the signed-in user
in the UI; `agent` through the MCP tools). A candidate counts as *approved* when it has at least one
`APPROVED` review, and that single predicate (`Candidate#isApproved()`) is what every later pass, every
diagram and the UML export read. There is no tally to swing and no second opinion to collect — there
is a decision to make and a reason to leave behind.

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 2 (container) — one decision, two surfaces.
flowchart TD
    classDef ui fill:#E8F1FD,stroke:#3B82C4,stroke-width:2px,color:#3D3630
    classDef mcp fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    classDef gate fill:#FDEAEC,stroke:#D9536B,stroke-width:2px,color:#3D3630

    U["Causeway UI<br/>approve / reject + reason"]:::ui
    M["MCP tools<br/>approveCandidate / rejectCandidate"]:::mcp
    G["one recorded decision<br/>per candidate<br/>(reason + reviewer)"]:::gate

    U --> G
    M --> G
```

**A reason is required on every write, and a blank one is refused** — not defaulted, not stored as an
empty string. The reason is the evidence you relied on, written so the next reader (or the next
session) can see *why* without re-deriving it. It is stored on the candidate (`Candidate.rationale`)
so the decision can be read back together with its justification.

---

## 2. Two surfaces, one decision

The **Causeway UI** is the human path; the **MCP tools** are the programmatic path an agent drives.
They write the same review rows and the same reason field, so a decision is identical whichever way it
is made. Use the UI when a person is deciding; the MCP tools exist so a pass can be scripted, and a
reviewer should recognise them as the same gate.

| Decision | In the Causeway UI | Over MCP |
|---|---|---|
| Find what to review next | the candidate lists under the **Candidates** menu | `nextCandidateForReview` |
| Approve | `approveAndGoToNext()` on the candidate page | `approveCandidate(candidateId, reason)` |
| Reject | `rejectAndGoToNext(rationale)` on the candidate page | `rejectCandidate(candidateId, rationale, reason)` |
| Read the evidence | the candidate page: **Rule Matches**, **Sentences**, **Lexical Graph**, **Ontology Graph** | `subDomainEvidenceForCandidate`, `ontologyEvidenceForCandidate` |
| Create / list sub-domains | the **SubDomains** menu (`listAll`, `create`) | `listSubDomains`, `createSubDomain` |
| Assign classes to a sub-domain | the `SubDomain` page and each class's sub-domain property | `assignCandidatesToSubDomain`, `clearCandidateSubDomain` |
| Tag a class with an icon | the class's `icon` property | `listClassIcons`, `assignIconToClass` |
| Read the assembled model | `DomainModels#showUmlDiagrams` (one tab per sub-domain) and `downloadPlantUml` | the diagram payloads / `downloadPlantUml` |

Two UI-only conveniences worth knowing: the approve/reject actions **move you to the next unprocessed
candidate of the same type**, and reaching the end of a type's queue tells you so
(*"All candidates of this type have been reviewed"*). The **Candidates** menu is one top-level menu
grouping `listAllClasses`, `listAllResponsibilities`, `listAllAttributes`, `listAllCollaborators` and
`listAllSynonyms`.

---

## 3. The ordered passes

The work is a sequence of **passes**. A pass is *one kind of decision, verified before the next
pass starts* — every later pass reads the earlier one's approved set, so an unverified pass propagates
silently.

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 2 (container) — the passes, deliberately one column.
flowchart TD
    classDef c0 fill:#FFF4E5,stroke:#E8A33D,stroke-width:2px,color:#3D3630
    classDef c1 fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    classDef c2 fill:#E8F1FD,stroke:#3B82C4,stroke-width:2px,color:#3D3630
    classDef c3 fill:#F0EBFB,stroke:#7C5CD1,stroke-width:2px,color:#3D3630

    C["corpus · use-case documents"]:::c0
    P1["pass 1 · review<br/>approve or reject each candidate"]:::c1
    P2["pass 2 · partition<br/>approved classes to sub-domains"]:::c2
    D["decorate<br/>one semantic icon per class"]:::c2
    P3["pass 3 · assemble + ground<br/>re-measure the UML model"]:::c3

    C --> P1 --> P2 --> D --> P3
```

The candidate types are reviewed **classes first, then attributes, then responsibilities, then
collaborators** — a later type's evidence is the earlier types' approved set. The collaborator pass is
where **generalization (is-a) edges** are decided, before the partition; that ordering matters, and
§6.2 shows how to honour it.

---

## 4. Step by step — what you decide, why a human decides it

Each step below names the decision, the evidence to read, and why it cannot be automated away.

### Step 1 — Candidate review (pass 1)

**Decision.** For each class, attribute, responsibility and collaborator candidate: is this a real
element of the model, and is it in the right slot?

**Evidence.** The candidate page's **Rule Matches** (which rule fired), its **Sentences** collection
(the corpus sentences its name occurs in — matched on the parser's *lemmas*, so `pet` does not match
`petrol`), and its **Lexical Graph** (the dependency neighbourhood). Over MCP, the rule-match chain is
read through `UseCases#provenanceFor` — *which use cases the rules actually fired on* — which is a
different question from "where does the word appear".

**Why a human.** A rule match is a pattern hit, not a judgement. The same surface form can be a class
in one context and a role in another, and only a reader of the sentences can tell. Examples:

- **A synonym, not a second class.** `Veterinarian` and `Vet` both match; they are one concept. Reject
  the second as `DUPLICATE` and name the survivor it duplicates.
- **A role, not a class.** `Pet` in "a Pet is a kind of Animal" is a subtype to keep; `Owner` used as
  "the owner of the pet" is a *role* played by a `Party`, and belongs as a relationship, not a root
  class — that is a `WRONG_CANDIDATE_TYPE` decision, not a `NOT_RELEVANT` one.

**The reason.** Approve with the evidence you relied on; reject with a **category** and the evidence
for it. The categories are fixed (`ReviewRationale`): `DUPLICATE`, `WRONG_CANDIDATE_TYPE`,
`NOT_RELEVANT`, `INSUFFICIENT_INFORMATION`, `OTHER`.

### Step 2 — Collaborators (the generalization edges)

**Decision.** For each collaborator candidate (an edge between two classes): keep the relationship, and
if it is an **is-a** edge, confirm the parent really is the more general concept.

**Evidence.** The collaborator's rule match and the sentences that produced it; the two classes it
links, now both reviewed (this is why collaborators run after classes).

**Why a human.** An is-a edge asserts a **bounded context**: "a `Pet` is an `Animal`" is only true
inside the context where the corpus uses both words the same way. A machine can spot the sentence, but
only a reviewer can say whether the two ends share that context — and getting it wrong re-parents a
whole subtree. See §6.2 for the two-step procedure when the context is not obvious.

### Step 3 — Sub-domain partition (pass 2)

**Decision.** Which business area does each **approved** class belong to, and how does that area
contribute (CORE / SUPPORTING / GENERIC)?

**Evidence.** The use cases a class's evidence comes from (`subDomainEvidenceForCandidate`), the
existing sub-domains (`listSubDomains`), and a proposed clustering (`suggestSubDomains` — advisory,
writes nothing).

**Why a human.** Two things here are strategic, not derivable:

- **The name.** A sub-domain's name is its identity (the look-up is case-insensitive), and the name is
  the words the *business* uses — a machine's cluster label ("cluster_3") is not. Naming an area
  "Checkout" is a claim about the business.
- **The classification.** The corpus records **what** the business does, never **why it matters**, so
  core-vs-supporting is not in the data. Leave `UNCLASSIFIED` and name the business input that would
  settle it, rather than let a plausible cluster name imply a classification it has not earned.

### Step 4 — Decorate (class icons)

**Decision.** Which semantic icon each class carries, so a reader can tell a person from a document
from an amount at a glance.

**Evidence.** The fixed vocabulary (`listClassIcons`) — each icon's FontAwesome token and its meaning.

**Why a human.** The vocabulary is fixed *by meaning*, so the decision is "what does this class *mean*",
not "what looks nice". `Invoice` takes `file-invoice` (a document), not `coins` (an amount) — the icon
states the class's role in the model, and a wrong one mislabels the diagram. This changes no membership
and no count; it decorates boxes the model already draws.

### Step 5 — Assemble and ground (pass 3)

**Decision.** Read the assembled model back and check its terms against the reference ontologies.

**Evidence.** `DomainModels#showUmlDiagrams` (one tab per sub-domain) and the `.puml` download for the
picture and the counts; `ontologySearch` / `ontologyEvidenceForCandidate` for grounding.

**Why a human.** Grounding is **one input, not the decision**. The vocabularies are generic, so most
domain nouns will not appear in them — **a miss is `UNCERTAIN`, never a rejection** — and a hit can be a
false friend. `ontologySearch("Animal")` returning nothing is not evidence against `Animal`; and
Schema.org's `PET` is a kind of `Animal` as a *product category*, which is not the corpus's meaning.
A human reads the definition, not just the match.

---

## 5. Writing a good reason

The `reason` is the free text *behind* the decision — the evidence, not a restatement of the category.
`rationale` is the **category** on a rejection; a **blank reason is refused** on every write.

- **Approve** with the rule and the sentence you relied on: *"TDR07 fired on UC02 'a Pet is a kind of
  Animal' — a real class."*
- **Reject** with a category **and** why it applies: *"DUPLICATE of candidate 12 (`Veterinarian`) — both
  come from the same sentence."*

**The `WRONG_CANDIDATE_TYPE` / `NOT_RELEVANT` boundary is fixed** and must be applied identically in
every pass: **wrong slot → `WRONG_CANDIDATE_TYPE`; not a domain concept at all → `NOT_RELEVANT`.** A
concept that is real but the extraction produced nothing for is `INSUFFICIENT_INFORMATION` — never
`NOT_RELEVANT`, because the concept may well be real.

---

## 6. Two standing rules

### 6.1 The ontologies are generic — absence is not evidence

The reference vocabularies (Schema.org, BFO, gist, BPMN …) are deliberately general. Most nouns of a
use-case corpus will **not** appear in them, so a miss yields `UNCERTAIN`, never a rejection. Treat a
lookup as one input beside the rule-match evidence, never as the decision. The graphs are served as
named graphs, so a query must be scoped to the configured graph list — an unscoped query returns
nothing and is indistinguishable from "no match".

### 6.2 The bounded-context rule, and the `Offering` two-step

A **generalization edge must not cross a bounded context**: both ends of an is-a edge belong to the
same sub-domain. Because the pass order decides collaborators (Step 2) *before* the partition (Step 3),
an is-a edge whose ends might land in different areas is decided in **two steps** rather than by
reordering the pipeline:

1. **Decide the edge now, and name the assumption.** Approve the generalization with a reason that
   states the bounded context you are assuming — e.g. *"`Offering` is a kind of `Service` within the
   Catalog area; both ends are catalog concepts."*
2. **Verify the assumption in the partition pass.** In Step 3, check that both ends landed in the
   **same** sub-domain. If they did not, the edge is wrong for one of the contexts: **re-open it** —
   reject the generalization (or re-parent it) and record why, then re-partition.

Worked case — `Product` and `Service` share a superclass, and `Offering` sits between them:

- `Offering` is-a `Service`, and `Product` is-a `Offering`? That chains three concepts into one
  context. Step 1 approves the edges with the assumed context stated; Step 3 checks that `Product`,
  `Offering` and `Service` all sit in the **Catalog** sub-domain. If `Offering` lands in a *sales*
  area and the others in *catalog*, the is-a edge is the thing that is wrong — fix it in the collaborator
  pass, not by moving a class to paper over it.

This keeps the documented pass order *and* the bounded-context rule: the edge is decided when its
evidence is fresh, and verified when the partition can actually falsify it.

---

## 7. Re-runs, idempotency and the log

- **A decision is idempotent.** Approving or rejecting a candidate that is already decided is a no-op,
  so a pass can be re-run safely and a straggler is fixed by re-deciding that one candidate.
- **Identity is the name.** A sub-domain's identity is its name, matched case-insensitively; nothing
  constrains uniqueness, and re-running with a *renamed* sub-domain creates a **second** one. Rename
  deliberately, and check `listSubDomains` first.
- **The sub-domain table is a log.** `SubDomain` records its `name`, `classification` and the `rationale`
  of the last change, so a re-classification can be read back with its justification. Re-classifying
  updates the row; it does not silently discard the prior decision without trace.
- **Verify against the database, not the client output.** The MCP client reports `ok` for calls that
  changed nothing; the pass is done when its verification query returns the expected counts with nothing
  skipped — not when the driver printed `ok`. Candidate rows live in the per-type tables (`classcdd`,
  `propertycdd`, `actioncdd`, `associationcdd`), not a base `candidate` table.

---

## 8. Worked examples

**`Animal` / `Pet` / `Vet`.**

- `Animal` and `Pet`: a genuine is-a edge. Approve `Pet` is-a `Animal` in the collaborator pass with the
  context stated; both land in the same (e.g. *Pet Care*) sub-domain in the partition pass — verified.
- `Veterinarian` vs `Vet`: one concept, two surface forms. Reject the second as `DUPLICATE` of the first.
- `Vet` as a class: it is a kind of `Party` (a person), so it belongs as a class only if it is modelled as
  a role; if it is only ever "the vet who performed the procedure", it is a role relationship, not a root
  class — a `WRONG_CANDIDATE_TYPE` decision.

**`Product` / `Service` / `Offering`.**

- `Product` and `Service` are siblings under one superclass. `Offering` may be that superclass, or an
  intermediate concept. Decide the is-a edges in Step 2 with the assumed context stated; in Step 3 confirm
  all three sit in **one** sub-domain. If they split, re-open the edge (§6.2) — do not move a class to hide
  the contradiction.

---

## 9. When a pass is done

A pass is complete when **its own verification query returns the expected counts with nothing skipped**:

- **Review pass** — every candidate of the type carries a review; none is left unprocessed; the reviews
  are attributed as expected (`agent` for a scripted pass).
- **Sub-domain pass** — no approved class is left unassigned (`listUnassignedClassCandidates` is empty),
  and every sub-domain's classification is either decided or deliberately `UNCLASSIFIED` with the missing
  business input named in its `rationale`.
- **Decorate** — no class the filtered model draws is left without an icon it should have.
- **Assemble** — the re-measured counts (classes, attribute lines, operation lines, edges) are recorded
  against the readiness review's table, so the next pass measures a **delta**, not a fresh opinion.

---

## 10. Where to read more

| Document | Owns |
|---|---|
| `.clinerules/skills/review-and-assemble-model.md` | the umbrella method and the doc map |
| `.clinerules/memory-bank/workflows/mcp-review-pipeline.md` | pass 1 wiring: driver, SQL, the `/mcp` 404 fix |
| `.clinerules/memory-bank/workflows/mcp-subdomain-pass.md` | pass 2 wiring: the eight sub-domain tools, the evidence chain |
| `.clinerules/memory-bank/workflows/mcp-icon-pass.md` | the decorate step: the fixed `ClassIcon` vocabulary, the filtered-model scope |
| `docs/domain-modeling/crc-guide.md` | the CRC extraction heuristics the candidates come from |
| `docs/domain-modeling/pattern-repositories.md` | the reference ontologies and why they are generic |
| `docs/scratch_pad/MODEL_REVIEW_PLAN.md` | the live pass plan: scope, ordering, current counts |

*This guide is a map, not a source of truth. The code and the runbooks above win; if a line here
disagrees with them, fix this guide.*





