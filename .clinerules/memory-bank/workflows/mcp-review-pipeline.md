# DoMoX Candidate-Review Pipeline — Agent Runbook

Speed-run playbook for the task type: **"review all N candidates (approve/reject) via the
MCP `ReviewMcpTools` pipeline, with LLM judgment."** Read this top-to-bottom once on first
use; future runs can jump straight to the phase you need. All facts below were verified
against the running system on 2026-09-25.

> **Pass 1 of three.**  The umbrella view — pass 1 *review* → pass 2 *partition* → pass 3 *assemble
> & ground* — is the `review-and-assemble-model` skill
> (`.clinerules/skills/review-and-assemble-model.md`).  This file is the wiring for pass 1 only.

---

## 1. When to use this runbook

The task signature includes any of:
- "review the N candidates / approve / reject"
- "run the candidate review pipeline / Phase 1..4"
- "fix /mcp / MCP 404 / tools not registered"
- anything about `approveCandidate`, `rejectCandidate`, `nextCandidateForReview`, `ReviewMcpTools`
- anything about grounding a decision in the reference ontologies (`ontologySearch`,
  `ontologyEvidenceForCandidate`, `suggestReview`, `OntologyReviewMcpTools`) — see §5.2

---

## 2. Environment facts (verified)

| Item | Value |
|---|---|
| Repo root | `/home/jrade/projects/domox` |
| MCP server | Spring AI 1.1.8, streamable HTTP, endpoint `POST http://localhost:8080/mcp` (SSE responses) |
| MCP tools class | `domox-webapp/src/main/java/domox/webapp/mcp/ReviewMcpTools.java` |
| MCP config | `domox-webapp/src/main/resources/application.yml` → `spring.ai.mcp.server.*` |
| Tools exposed | `nextCandidateForReview`, `approveCandidate(candidateId, reason)`, `rejectCandidate(candidateId, rationale, reason)` |
| Reason on every write | both write tools **require** `reason` — the free text *behind* the decision, stored on the candidate (`Candidate.rationale`, `varchar(2000)`) by `Reviews.approveAsAgent`/`rejectAsAgent`. A blank reason is refused (`domox-webapp/.../mcp/McpReason.java`), so a pass cannot record a decision without saying why. The sub-domain write tools require one too — see `mcp-subdomain-pass.md` §3 |
| Ontology-assisted tools | `ontologySearch(term)`, `ontologyEvidenceForCandidate(candidateId)`, `suggestReview(candidateId)` — `domox-webapp/.../mcp/OntologyReviewMcpTools.java` |
| Ontology source | the local Fuseki image (`domox.rdf.endpoint-url` + `domox.rdf.default-graphs` = Schema.org / BFO / gist / BBO / sBPMN); a blank endpoint falls back to the bundled `ontology.ttl` |
| DB | docker container `domox-db`, user=`postgres`, db=`postgres`, app schema=`domox` |
| Reviewer | every decision recorded as `username='agent'` (`Reviews.AGENT_USER`) via `findOrCreateReviewForAgent` — **idempotent** |
| `ReviewStatus` | `APPROVED`, `REJECTED` |
| `ReviewRationale` | `DUPLICATE`, `WRONG_CANDIDATE_TYPE`, `NOT_RELEVANT`, `INSUFFICIENT_INFORMATION`, `OTHER` |
| Corpus in this run | PetShop e-commerce use-case corpus (89 Class + 13 Property + 34 Action + 12 Association = 148) |

### 2.1 Candidate storage — IMPORTANT (TABLE_PER_CLASS)
`Candidate` uses **TABLE_PER_CLASS** inheritance. Real candidate rows live in the **per-type
tables**, NOT the base table:
- `domox.classcdd` (classtype int), `domox.attributecdd`, `domox.responsibilitycdd`, `domox.collaboratorcdd`,
  plus `responsibilityparameter` (usually empty in this corpus). `packagecdd` is **gone** — the orphaned
  table was dropped on 2026-11-19, so do not query it.
- `domox.candidate` (base) and the `public`-schema tables (`tables.sql` legacy) are **stale/empty** — never query them for data.
- A candidate's evidence lives in the join table `<type>cdd_rulematch` (`<type>cdd_id`,
  `rulematches_id`) → `domox.rulematch` → `domox.typeddependency` → `domox.sentence`.

---

## 3. CRITICAL — the `/mcp` 404 root cause and fix

**Symptom:** `POST /mcp` returns 404 even on a fresh instance; the tools still show up in the
Wicket UI but MCP never registers.

**Root cause:** Spring AI 1.1.8 chooses the MCP HTTP transport via
**`spring.ai.mcp.server.protocol`** (values `STREAMABLE` | `SSE` | `STATELESS`). The app was
setting the nonexistent key `spring.ai.mcp.server.transport: STREAMABLE`. Spring Boot silently
ignored the unknown key → the streamable router function was never registered → 404.

**Fix (one config edit):** in `application.yml` change `transport:` → `protocol:`. Always:
- Rebuild resources AND restart the instance (auto-config on the same JVM won't pick it up).
- Note: the request/response alternative is `STATELESS`, not any `...HTTP` protocol value.

**Diagnose when unsure** (confirms the exact property name/condition):
```
# run app and read the autoconfig report (the -Dspring-boot.run.workingDirectory is required:
# EclipseLink resolves the CWD-relative DDL path against the repo root — see commands.md):
mvn -pl domox-webapp spring-boot:run -Dspring-boot.run.workingDirectory=/home/jrade/projects/domox -Dspring-boot.run.arguments=--debug
# look in the conditions report for:
#  McpServerStreamableHttpWebMvcAutoConfiguration ...
#    did not match: @ConditionalOnProperty (spring.ai.mcp.server.protocol=STREAMABLE)
#        did not find property 'protocol'
```

**Verify after fix:** run an MCP `initialize` (see §7) → expect HTTP 200, `serverInfo:
domox-review-server 0.1.0`, and `tools/list` returning the 3 tools. Do NOT accept "tools shown
in Wicket UI" as proof — that is unrelated to MCP registration.

---

## 4. Phase checklist (run in order)

- **Phase 0.5 — Sanity.** Docker up (`domox-db`), instance on 8080 returns `/mcp` 200 (if 404 → §3).
- **Phase 1 — Evidence.** Extract candidate ↔ evidence rows to a TSV (SQL in §6) — **one type at a
  time**, because `nextCandidateForReview` is **not** type-scoped: it returns the highest-evidence
  candidate of *any* type (`Reviews.nextUnprocessed()` → `nextUnprocessedOfType(null)`), whereas the
  Wicket UI's `CandidateReviewWorkflow` restricts to the current candidate's own type. Drive a pass
  from the per-type id list (§6.1), as the §7 driver does — never from the fetch loop, or the
  "attribute pass" hands you classes.
- **Phase 2 — Decisions.** Build `/tmp/decisions.tsv` (`id<TAB>APPROVE<TAB><TAB>reason` or `id<TAB>REJECT<TAB>RATIONALE<TAB>reason`) — four columns, because the reason is required, not optional; apply §5 policy.
- **Phase 3 — Write.** Loop `approveCandidate`/`rejectCandidate` via the driver (§7), one row per candidate, the reason carried straight from the TSV.
- **Phase 4 — Verify.** DB counts (§8): reviews == candidate count, no unprocessed, all `agent`.

---

## 5. Phase 2 — Decision policy (heuristics + LLM judgment)

Produce a class diagram; **approve genuine domain elements**, **reject artifacts** with the
mapping below. Be decisive — the whole point is cleaning the candidate set.

| Rationale | Use for |
|---|---|
| `NOT_RELEVANT` | Doc/scaffolding: `#Case`, `Sentence`, `SourceSentence`, `MetadataField`, `OverviewField`, `SystemAction`, `BusinessRule`, `RequirementRule`, `CaseUC`, `UseUC`, `UC`, `**`, `\|`; combined artifacts (`SystemPayment`, `CheckoutPayment`, `SystemUpdate`, `PetSystem`, `ShopSystem`, `InventorySystem`, `CustomerVerification`, `CertainMedication`); generic/abstract (`Information`, `Reason`, `Intent`, `Help`, `Offer`, `Fund`, `assistance`) |
| `WRONG_CANDIDATE_TYPE` | An attribute/unit in the entity slot: `Quantity`, `Cost`, `Availability`, `Age`, `Range`, `Second`, `Time`, `Online`; a verb used as a class: `Update`, `groom`, `have`, `reflect`, `require`, `restrict`; a measure phrase: `WideRange`, `RealTime`, `TotalCost` |
| `DUPLICATE` | Capitalized `User_Action` dup of an accepted lowercase dobj action: `Select`/`select`, `Add`/`add`, `Process`/`process`, `Display`/`display`; a property that duplicates an entity (`cart` vs `Cart`) |
| `INSUFFICIENT_INFORMATION` / `OTHER` | Rarely needed |

**The `NOT_RELEVANT` / `WRONG_CANDIDATE_TYPE` boundary** (decided 2026-11-19 —
`MODEL_REVIEW_PLAN.md` §4, §12.3): the name *is* a domain concept but sits in the **wrong slot** (an
attribute or unit in the entity slot, a bare verb, a measure phrase; for a collaborator, an endpoint
that is not a class) → `WRONG_CANDIDATE_TYPE`; the name is **not a domain concept at all**
(scaffolding, a combined artifact, a generic noun, two merely co-occurring names) →
`NOT_RELEVANT`. Apply it identically in every pass, so the rationale counts stay comparable.

> **Which policy applies.** The table above is the **class** policy (Pass 1). Each later pass has its
> own table in `MODEL_REVIEW_PLAN.md` — attributes §5, responsibilities §6, collaborators §7. The
> attribute table was **ratified 2026-11-20** (§12.2), so Pass 2 (TODO-04) is no longer gated on a
> policy decision — only on the TODO-01 re-run. Two rows there are attribute-specific and belong in the
> pass: an attribute whose name is **itself a class** is `WRONG_CANDIDATE_TYPE` (the possessive rule
> mirrored a noun into the wrong slot — the association FIX-6e expects), and `DUPLICATE` is reserved
> for a **true mirror pair** (`X.y` *and* `y.x`). The `NOT_RELEVANT` / `WRONG_CANDIDATE_TYPE` boundary
> above applies unchanged in every pass.

> **Vocabulary note (CRC rename, 2026-10 · persisted names migrated 2026-11-20).** The Java entity
> classes follow the CRC guide's element names — `ResponsibilityCdd` (was `ActionCdd`),
> `AttributeCdd` (was `PropertyCdd`), `CollaboratorCdd` (was `AssociationCdd`),
> `ResponsibilityParameter` (was `ParameterCdd`); `ClassCdd` is unchanged and `PackageCdd` was
> deleted.  The persisted names were pinned at the time so no DB migration was needed; the deferred
> migration (TODO-15) has since been **applied**, so the table names, the Causeway object types and
> every `candidatetype` value now use the same vocabulary as the classes.  A `candidatetype` value
> of `ActionCdd` / `PropertyCdd` / `AssociationCdd` / `ParameterCdd` in a **backup taken before
> 2026-11-20** is historical; nothing in the live DB carries them any more.

ResponsibilityCdd policy: **approve** a genuine customer/system operation acting on a domain entity
(`browse`, `purchase`, `select`, `add`, `proceed`, `validate`, `Calculate`, `confirm`,
`Receive`, `notify`, `suggest`, `request`, `present`, `process`, `display`, `load`);
**reject** auxiliary/generic verbs (`have`, `use`, `allow`, `arrive`, `inform`, `ask`,
`provide`, `prompt`, `decline`, `create`) and marked-as-missing artifacts.

CollaboratorCdd (**`A --|> B`**) is `APPROVED` **only if both endpoints are approved entities**;
if either side is a rejected artifact, the generalization is spurious → `NOT_RELEVANT`.
(Real approved examples: `PhysicalStore|>Store`, `OnlineStore|>Store`, `OnlineShop|>Shop`,
`Inventory has Product`, `UnavailableItem|>Item`.)

### 5.1 Baseline for PetShop (this corpus) — canonical 54 approve / 94 reject
Approved ids by type (reference for diffing/regression):
- ClassCdd (30): 6640,6643,6644,6645,6646,6647,6652,6655,6659,6664,6666,6668,6670,6672,6676,6678,6680,6682,6684,6687,6688,6692,6694,6699,6728,6735,6739,6756,6764,6768
- AttributeCdd (3): 6686,6696,6754
- ResponsibilityCdd (16): 6669,6675,6698,6700,6704,6707,6708,6715,6719,6723,6724,6732,6734,6736,6745,6767
- CollaboratorCdd (5): 6677,6679,6681,6685,6693

Everything else REJECTED (statuses: NOT_RELEVANT 66, WRONG_CANDIDATE_TYPE 23, DUPLICATE 5).

### 5.2 Ontology-assisted evidence (optional)

`OntologyReviewMcpTools` grounds a decision in the reference vocabularies the Fuseki image serves
(Schema.org, BFO, gist, BBO, sBPMN) — the same graphs the ontology diagram reads. Three extra tools:

| Tool | Returns |
|---|---|
| `ontologySearch(term)` | what the ontologies know about a term: source graph, IRI, label, kind (`CLASS`/`PROPERTY`/`INDIVIDUAL`), super-class, definition, synonyms |
| `ontologyEvidenceForCandidate(candidateId)` | the above for the candidate's name, plus `typeAgreement` (`AGREES`/`MISMATCH`/`UNKNOWN`) and any **already-approved candidates with the same name** |
| `suggestReview(candidateId)` | an **advisory** `suggestion` (`APPROVE`/`REJECT`/`UNCERTAIN`) + `rationale` + `confidence` + `reasons` |

**Blank nodes are dropped.** A restriction-based definition (`gist:Contract` uses
`owl:equivalentClass` → an `owl:Restriction` blank node) is anonymous, so neither `synonyms` nor
`superClass` reports it — otherwise the reviewer would see `_:73fda4a6…` as if it were evidence. Absence
of a super-class therefore does **not** mean the term is a root class.

**Suggested workflow:** `nextCandidateForReview` → `ontologyEvidenceForCandidate(id)` (and/or
`suggestReview(id)`) → decide → `approveCandidate`/`rejectCandidate`.

**The advisor's rules** (`domox-domain/.../crc/service/ReviewAdvisor.java`) — deliberately conservative:

| Signal | Suggestion |
|---|---|
| same-name candidate already **approved** | `REJECT` / `DUPLICATE`, confidence HIGH |
| matches exist but none has the kind the candidate type implies (e.g. `ClassCdd` but only `PROPERTY`) | `REJECT` / `WRONG_CANDIDATE_TYPE`, confidence MEDIUM |
| a match carries the expected kind (`ClassCdd`→CLASS, `AttributeCdd`→PROPERTY) | `APPROVE`, confidence MEDIUM |
| a match, but the candidate type has no ontology counterpart (actions/associations) | `APPROVE`, confidence LOW |
| no match at all | **`UNCERTAIN`**, confidence LOW |
| endpoint unreachable | **`UNCERTAIN`** + the reason |

> ⚠️ **Two traps.**
> 1. **The reference vocabularies are generic.** Most PetShop nouns (`Pet`, `Groomer`, …) are simply
>    not in Schema.org/BFO/BPMN, so *no match is NOT evidence against a candidate* — which is why the
>    advisor returns `UNCERTAIN`, never a rejection, in that case.
> 2. **`suggestReview` is advice, not a decision.** It sees only ontology + duplicate evidence — no
>    sentence evidence, no policy table above. Weigh it against the rule-match evidence and decide
>    yourself; do not rubber-stamp it.
>
> The lookup is a **remote SPARQL call**: it is deliberately made *outside* the review transaction,
> and it degrades to "source unavailable" (never an exception) when Fuseki is down.

---

## 6. Phase 1 & 4 — Exact SQL (run via `docker exec`)

### 6.1 Phase 1 evidence (candidate → rule match → typed dependency → sentence)
Run once per candidate type (swap the `<type>`/`<type>cdd_rulematch` names). Output columns
give you name, type, the matching rule + description, related candidate, and the raw sentence.

```sql
SELECT c.id, c.candidatename, c.candidatetype,
       rm.id AS rm_id, rm.ruleclassname, rm.description,
       rm.relatedcandidatename, rm.relatedcandidatetype,
       tdd.governorlemma, tdd.dependentlemma, tdd.type,
       s.id AS sentence_id, s.text
FROM domox.<typename> c
JOIN domox.<typename>_rulematch cr ON cr.<typename>_id = c.id
JOIN domox.rulematch rm ON rm.id = cr.rulematches_id
LEFT JOIN domox.typeddependency tdd ON tdd.id = rm.typed_dependency_id
LEFT JOIN domox.sentence s ON s.id = tdd.sentence_id
ORDER BY c.id;
```

Shell: pipe the quoted output into `grep`/`awk` to build a clean TSV. Keep the **distinct**
candidate list (id, name, type) separate to drive decisions — the cardinality is
`<type>cdd` rows (e.g. 89+13+34+12 = 148), and each candidate has multiple evidence rows.

### 6.2 Phase 4 verification — counts
```sql
-- total reviews == total candidates, all by agent
SELECT count(*) FROM domox.review;
SELECT status,   count(*) FROM domox.review GROUP BY status;
SELECT username, count(*) FROM domox.review GROUP BY username;
SELECT rationale,count(*) FROM domox.review WHERE status='REJECTED' GROUP BY rationale;
-- unprocessed candidates (per-type ids not covered by a review) MUST be 0
SELECT count(*) FROM (
  SELECT id FROM domox.classcdd UNION ALL
  SELECT id FROM domox.attributecdd UNION ALL
  SELECT id FROM domox.responsibilitycdd UNION ALL
  SELECT id FROM domox.collaboratorcdd
) c WHERE c.id NOT IN (SELECT candidate_id FROM domox.review);
-- type x status breakdown
SELECT t.type, r.status, count(*)
FROM domox.review r
JOIN ( SELECT id,'ClassCdd' t FROM domox.classcdd UNION ALL
       SELECT id,'AttributeCdd' FROM domox.attributecdd UNION ALL
       SELECT id,'ResponsibilityCdd' FROM domox.responsibilitycdd UNION ALL
       SELECT id,'CollaboratorCdd' FROM domox.collaboratorcdd ) t ON t.id=r.candidate_id
GROUP BY t.type, r.status ORDER BY 1,2;
```

---

## 7. Phase 3 — MCP write driver

> **For anything other than the bulk loop below, use `scripts/mcp.py`** — it does the `initialize`, the
> `Mcp-Session-Id` replay and the SSE unwrap for you:
> `python3 scripts/mcp.py list` / `call <tool> k=v …` / `prompt <name>` / `read <uri>`. The driver below
> stays here because it is a *batch*: one session, hundreds of calls, its own result log. Authoring
> facts and the endpoint's four gotchas → `.clinerules/memory-bank/technical/MCP.md`.

Write `/tmp/decisions.tsv`: `id<TAB>APPROVE<TAB>` *or* `id<TAB>REJECT<TAB>RATIONALE`
(trailing tab after APPROVE). **Pre-flight validation before sending anything:**
```bash
# every candidate id has exactly one decision line, no malformed rows:
comm -23 <(cut -f2 /tmp/candidates_distinct.tsv | sort -n) <(cut -f1 /tmp/decisions.tsv | sort -n)
awk -F'\t' 'NF<2 {print "short:",NR} NF==5 {print "dup-merged:",NR}' /tmp/decisions.tsv
# CRITICAL: the file must END with a newline before you append any lines to it
tail -c1 /tmp/decisions.tsv | od -An -tx1   # must print 0a
```

Driver (`bash /tmp/review_driver.sh`):
```bash
#!/usr/bin/env bash
set -uo pipefail
MC=http://localhost:8080/mcp
H1='Content-Type: application/json'
H2='Accept: application/json, text/event-stream'
HP='MCP-Protocol-Version: 2024-11-05'
SID=$(curl -sS -D - -o /dev/null -X POST "$MC" -H "$H1" -H "$H2" -H "$HP" \
  --data-binary '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{},"clientInfo":{"name":"review-driver","version":"1.0"}}}' \
  2>&1 | grep -i 'Mcp-Session-Id' | tr -d '\r' | awk '{print $2}')
[ -n "$SID" ] || { echo NO-SESSION; exit 1; }
echo "SESSION=$SID" >&2
: > /tmp/review_results.log
i=0
# ⚠️ TRAP 1 — do NOT parse the row with `IFS=$'\t' read -r id act rat why`.
# Tab is IFS *whitespace*, so bash COLLAPSES runs of tabs: the APPROVE row `id\tAPPROVE\t\treason`
# (empty rationale column) parses as why="" and EVERY approval is refused with
# "A reason is required" — while every rejection succeeds, which reads as an approve-specific bug.
# `cut -f` keeps empty fields.  (Cost: one full pass re-run.)
while IFS= read -r line; do
  [ -n "$line" ] || continue
  id=$(printf '%s' "$line" | cut -f1)
  act=$(printf '%s' "$line" | cut -f2)
  rat=$(printf '%s' "$line" | cut -f3)
  why=$(printf '%s' "$line" | cut -f4)
  i=$((i+1))
  # ⚠️ TRAP 2 — JSON-escape the free text, and check the HTTP status.
  # A `"` inside a reason (e.g. `the verb "stocks" misread as a noun`) makes the payload malformed;
  # the call fails at the protocol level with an error body that does NOT match the
  # `isError`/`error` fail-pattern below, so the driver logged `ok` for three candidates that were
  # never reviewed.  They were only found by the §8 count check — which is why §8 is mandatory.
  jesc() { printf '%s' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g'; }
  rat_e=$(jesc "$rat"); why_e=$(jesc "$why")
  if [ "$act" = APPROVE ]; then
    payload="{\"jsonrpc\":\"2.0\",\"id\":$((i+100)),\"method\":\"tools/call\",\"params\":{\"name\":\"approveCandidate\",\"arguments\":{\"candidateId\":$id,\"reason\":\"$why_e\"}}}"
  else
    payload="{\"jsonrpc\":\"2.0\",\"id\":$((i+100)),\"method\":\"tools/call\",\"params\":{\"name\":\"rejectCandidate\",\"arguments\":{\"candidateId\":$id,\"rationale\":\"$rat_e\",\"reason\":\"$why_e\"}}}"
  fi
  out=$(curl -sS -w '\nHTTP=%{http_code}' -X POST "$MC" -H "$H1" -H "$H2" -H "$HP" -H "Mcp-Session-Id: $SID" --data-binary "$payload" 2>&1)
  code=$(printf '%s' "$out" | sed -n 's/.*HTTP=\([0-9]*\)$/\1/p')
  if [ "$code" != "200" ] || printf '%s' "$out" | grep -qE '"isError":true|"error"|event:error'; then
    echo "FAIL id=$id act=$act :: $(printf '%s' "$out" | tr '\n' ' ' | head -c 400)" >> /tmp/review_results.log
  else
    echo "ok id=$id act=$act" >> /tmp/review_results.log
  fi
done < /tmp/decisions.tsv
echo "DONE $i processed"
```

Notes:
- Calls are idempotent — safe to re-run (e.g. after fixing one line).
- A single MCP `initialize` gives one session; reuse `Mcp-Session-Id` for all calls.
- STREAMABLE responses are SSE; the JSON result is in `data:` lines; the parsed `text`
  content is itself JSON (`{"candidateId":..., "candidateName":..., "status":...,
  "reviewId":..., "reviewer":"agent"}`).

---

## 8. Phase 4 — do the real check, not the curl output

**Never trust the driver's `ok` lines alone.** In the first full run, 148/148 printed `ok`
but one candidate (id 6777) got zero reviews: its reject used a corrupted rationale
(`NOT_RELEVANT6686`) because an append had **swallowed the newline**, `parseRationale` threw
`IllegalArgumentException`, and that error did NOT match the driver's fail-pattern, so it
silently logged `ok`. **Always cross-check §6.2**: `count(*) == candidate count`,
`NOT IN (SELECT candidate_id FROM review)` returns 0 rows, and reconcile statuses.
Fix a straggler by calling the tool directly for just that id.

---

## 9. Quick pitfalls recap
- **Newline swallowing** when appending lines to a TSV that lacks a trailing newline → two records merge onto one line; validate with `tail -c1 | od`.
- **`IFS=$'\t' read` collapses empty columns** → every APPROVE refused with *"A reason is required"*. Split with `cut -f` (§7 TRAP 1).
- **An unescaped `"` in a `reason`** makes the payload malformed *and* dodges the driver's fail-pattern → candidates silently unreviewed. JSON-escape it and check the HTTP code (§7 TRAP 2); the §8 count check is what catches it.
- **`/mcp` 404** = `protocol:` key missing/misnamed (§3).
- **Data in per-type tables**, not `candidate` / `public` legacy tables (§2.1).
- **driver `ok` ≠ success**; rely on DB verification (§8).
- **Maven/Java/cmds**: source SDKMAN first; use `docker exec domox-db psql -U postgres -d postgres -c "..."` for all DB work (see `commands.md`).

---

## 10. Re-running a pass after an extraction change (the cheap route)

A review pass is hundreds of judgements. When the extraction changes (a rule fix, a new candidate
type) the passes must be re-run — but the **decisions should be carried over, not re-derived**: the
prior answer to *"is this a real domain concept?"* does not change because a different rule fired.
Only genuinely new candidates need a fresh judgement. Measured on the 2026-11-28 clean rebuild:

| Pass | Candidates | Carried over | Fresh (needed judgement) |
|---|---|---|---|
| 1 classes | 985 | 969 by **name** | 16 |
| 2 attributes | 89 | 84 by **(owner, name)** | 5 |
| 3 responsibilities | 193 | 193 by **name** | 0 |
| 4 collaborators | 253 | 253 by **(type, source, target)** | 0 |
| 5 parameters | 242 | 0 — a new type | 242 |

**The identity key is per type, and getting it wrong is the whole problem:**

- **`name`** for a class (the class name *is* its identity) and for a responsibility.
- **(owner, name)** for an attribute — `status`, `date`, `size`, `fee` each appear on several owners,
  so a name-only key would apply one owner's decision to another's.
- **(type, source, target)** for a collaborator — the endpoint pair, not the `A_B` display name.
- **`name` even though the owner moved** for a responsibility: FIX-3d deliberately re-pointed the
  owner at the sentence's actor, so an (owner, name) key finds nothing. Verify the name has no
  conflicting prior decision before using it (`193` of `193` had none).

**Where the old decisions are.** Take the backup *before* wiping — `bash scripts/db-backup.sh`
writes `analysis-reviews.tsv` (every decision, joined to its candidate name and type) plus
`analysis-subdomains.tsv` / `analysis-assignments.tsv`. For the keys that need the old *rows*
(attribute owner, collaborator endpoints) restore the dump into a scratch database and query it:

```bash
docker exec domox-db psql -U postgres -d postgres -q -c 'CREATE DATABASE domox_prewipe;'
docker exec -i domox-db pg_restore -U postgres -d domox_prewipe --no-owner --no-privileges \
    < backups/latest/domox-schema.dump
```

**Reuse the sub-domain partition too** — it is a business judgement already made. The advisor's
`suggestSubDomains()` proposes **one cluster per use case** (15 for this corpus); the runbook's §5
says that is wrong (`UC02`+`UC06`+`UC07`+`UC12` are one area, `UC01`+`UC08`+`UC09`+`UC15` another).
Restore the prior `subdomain` rows and their assignments by name and judge only the new classes.

**Finally, re-measure the model** — and read the number the right way. `DomainModels#downloadPlantUml`
renders `ModelContent.includedClasses()`, i.e. **approved** classes that either carry approved content
of their own or are an end of a material collaboration (the "no empty boxes" rule). So the class count
in the `.puml` is the *drawn* count, not the approved count: 435 approved → **143 drawn**, 292 approved
classes being empty and unconnected.
