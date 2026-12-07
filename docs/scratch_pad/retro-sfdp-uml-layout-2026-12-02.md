# 🔍 Assembled-UML layout seeded from `sfdp` — Retrospective (2026-12-02)

> Produced with the `retro` skill (`.clinerules/skills/retro.md`) — it looks back over a session and
> proposes improvements to the **environment**, never to the code.
> **Status: all seven candidates implemented (2026-12-02)** — see [Status](#status).
> Session analysed: `~/.cline/data/sessions/1796128974582_ewgz7`
> (3031 messages, 1527 tool calls, 1579 shell commands, 13 checkpoints, 22 MB of log).
> Prompt: *"in the UML diagram 'whole model' — avoid crossing lines — try to minimize edge length"*.

## Session summary

One feature, carried to green: make the assembled ("whole model") UML class diagram get its box
positions from a **real graph-layout engine** (`Graphviz sfdp`) instead of the deterministic grid,
because the grid's alphabetical-within-a-band order scatters connected classes across columns.

| Delivered | Detail |
|---|---|
| Port wiring | `UmlDiagramLayout.render(…, LayoutPort)` + `placeWithEngine()` (engine first, grid on null/throw/partial); `DomainModels` ctor-injects `LayoutPort` → `UmlClassDiagram.of(...)` → `render` |
| Config | `domox.layout.binary: sfdp`, `domox.layout.timeout-seconds: 20` in `application.yml`; `SfdpProperties` (`@ConfigurationProperties(prefix = "domox.layout")`) |
| Bug fixed | `SfdpLayoutAdapter.NODE_LINE` was **end-anchored**, so it matched no real `-Tplain` line → every layout silently fell back to the grid, indistinguishable from "Graphviz not installed" |
| Tests | `UmlDiagramLayoutTest` (8, `FakeEngine`), `SfdpLayoutAdapterTest` (new, 7 — 6 against a **stub `sfdp` script**, 1 `assumeTrue`-guarded real run), `LayoutBenchmark` (new, opt-in) |
| Measured | real 995-class model, 206 boxes / 162 connectors: grid **1520 crossings** / mean 1899 / 111 > 1000; engine **5 crossings** / mean 373 / 0 > 1000 — ~5.1× shorter, 43% smaller canvas, 0 overlaps both |
| Verification | `bash scripts/check.sh` **12/12**; app boots and serves on :8080 |

**It went well.** The change was *measurable*, not asserted: the grid and engine payloads were read
off a live instance over the RO API, replayed offline, and the numbers now sit in
`UmlDiagramLayout`'s javadoc. Two real bugs were caught on the way (the regex; the "all-or-nothing"
fallback decision), and the engine was made a **decoration** — absent, slow or partial, the grid is
used whole, so no page can break because a diagram is ugly.

**What it cost** was environment friction, not code: **450 `read_files` calls returning 11.7 MB**
(the hot file `UmlDiagramLayout.java` was read **162 times**), 484 shell `sed -n 'a,bp'` file reads,
**61 distinct `/tmp` paths** holding the measurement harness and the payload snapshots the shipped
numbers came from, and **8 `ask_question` calls** — at least one of which its own always-loaded
steering already answered.

---

## What the previous retro's fixes did here

Worth recording, because it is evidence the mechanism works: the 2026-11-25 retro
(`retro-overview-package-links-2026-11-25.md`) proposed two fixes, and both held.

| Previous candidate | This session | Verdict |
|---|---|---|
| 🚨 *never a `sleep` poll* → `scripts/wait-for-bg.sh` | `run-bg.sh` **58** uses, `wait-for-bg.sh` **18**, bare `sleep` **1** | ✅ held (the earlier session had 23 sleeps) |
| ⚠️ *keep `search_codebase` patterns selective* | 15 calls, ~461 KB (~31 KB each) — no call sat on the 48 KB cap | ✅ held (the earlier session was 6 calls / ~200 KB, two at the cap) |

---

## Candidates for improvement (in descending priority)

### 🚨 1. The session's headline guardrail is referenced by nothing — it runs nowhere

**The moment.** The one test that pins the bug this session fixed — the verbatim `sfdp -Tplain`
fixture that `SfdpLayoutAdapterTest` carries — is named in **no** script, CI job or document:

```shell
grep -rn 'SfdpLayoutAdapterTest\|LayoutBenchmark' --include=*.sh --include=*.yml --include=*.md .
→ (no hits)
```

Both runners instead hard-code the same two-name list, in two places:

```
scripts/check.sh:213            mvn -B test -pl domox-adapter -Dtest=JenaRdfAdapterTest,UmlLayoutIntegrityTest -am
.github/workflows/ci.yml:85     mvn -B -q test -pl domox-adapter -Dtest=JenaRdfAdapterTest,UmlLayoutIntegrityTest -am …
```

`mvn -pl domox-domain -am test` does not reach `domox-adapter` either (it is *downstream* of the
domain), so the new class is run only if someone types `-Dtest=SfdpLayoutAdapterTest` by hand.

**Why it matters.** The bug was invisible for exactly this reason — a wrong regex and a missing
binary produce the same picture. The fix for it is a test nothing runs, so the bug can come back
with all 12 checks green. And the class is *container-free* (6 of its 7 tests use a stub `sfdp`
script written into a temp dir), so there is no reason to exclude it.

**Proposed fix.** Two edits, one of which already has a precedent in the same file:

- **By pattern, not by name.** `check.sh:204` already does this for the webapp —
  `-Dtest='domox.webapp.unittests.**'`, "named by package rather than by class, so a new webapp unit
  test is picked up without editing this script". Adopt the same for the adapter: move the
  container-free adapter tests under a package (or a `*UnitTest` suffix) and include by pattern, in
  `check.sh` **and** `ci.yml`. The cheap stopgap, if the rename is unwanted, is adding
  `SfdpLayoutAdapterTest` to both hard-coded lists — but the list is the finding.
- **Install the engine on CI.** `SfdpLayoutAdapterTest.kt:145` is
  `assumeTrue(engineIsInstalled(), …)`, and **Graphviz is not on the GitHub runner image** — verified
  against both runner-image manifests (`grep -i graphviz` over the Ubuntu 22.04 and 24.04 READMEs:
  no entry; the only `graph` match is `Microsoft.Graph`). So even once wired in, the one test that
  runs the *real* engine skips there. One step fixes it:
  `sudo apt-get update && sudo apt-get install -y graphviz`.

---

### 🚨 2. `HexagonalPortWiringIntegTest` proves a port *resolves*, never that it is *used*

**The moment.** The class exists for precisely this job — its javadoc says it *"guards the
hexagonal-architecture wiring"* — and it autowires **three** ports (`DiagramPort`, `NlpPort`,
`RdfPort`), each asserted with `isInstanceOf`/`isNotNull`:

```java
// HexagonalPortWiringIntegTest.java:37-44   … three @Autowired ports
//                                   :64-79   … isInstanceOf / isNotNull, nothing else
```

`LayoutPort` is the **fourth** port and is not in it. And the failure this session actually had to
find was not "the bean is missing" but "the bean is never called":

> *"The `LayoutPort` (sfdp) exists but is NOT wired into `UmlDiagramLayout`"* (msg 2712)
> *"The SFDP adapter is complete and well-written. It's just **not wired in**."* (msg 2738)

Every one of the 12 checks passed while a live `@Component` implementation sat injected nowhere.

**Why it matters.** This is the failure mode the hexagonal split makes *easy*: a port and its
adapter are two edits in two modules, and the second one (the domain side calling it) is the one
with no signal. The context-boot assertion cannot see it, because a bean nobody injects is a bean
that boots fine. The test's name and javadoc claim more than it delivers, which is worse than no
test: it reads as covered.

**Proposed fix.** Two halves, and the second is the one that would have caught it:

- Add `LayoutPort` to the autowire list (plus a `SfdpProperties` assertion — `binary == "sfdp"` —
  which also settles the session's open question *"does `domox.layout.*` actually bind at
  runtime?"*).
- A deterministic checker, mirroring `scripts/check-java-imports.py` (a hand-rolled static check run
  by `check.sh` + CI): **every `domox.port.*Port` interface must be referenced by at least one
  production class outside `domox.adapter`.** An implementation is not a use. That single rule
  catches "wired but never called" for every present and future port, and it is offline, fast and
  needs no new dependency.

---

### ⚠️ 3. The measurement loop is rebuilt from scratch every session — it lives in `/tmp`

**The moment.** Everything that produced the numbers now in the shipped javadoc is ephemeral:

| `/tmp` path | Uses | What it was |
|---|---|---|
| `/tmp/uml-force2.mjs` | 27 | the offline force-layout harness (headless Chromium + d3) |
| `/tmp/uml-metric.py`, `/tmp/measure.py` | 3 + 5 | edge-length / crossing / overlap counters |
| `/tmp/whole-model-force.json`, `/tmp/whole-sfdp.json` | 4 + 8 | the two payloads the comparison was made over |

61 distinct `/tmp` paths in all. The parameter sweep that came *before* the engine (1597 → 1179
crossings over six link/charge/anchor settings) was run in the same throwaway harness.

**Why it matters.** The numbers are the deliverable's evidence, and the next person cannot
reproduce them: the payloads are gone, the counters are gone, and the only way back is two boots of
the app plus a hand-written script. A retro is supposed to make the *next* run cheaper; here the
next run would start from zero on the one part that took the most turns.

**Proposed fix.** The repo already has this pattern twice — `scripts/measure-mermaid.sh`/`.mjs`
("the numbers behind …", headless Chromium over CDP) and `scripts/uml-diagram-report.py` (offline
payload invariants, `--check`). Extend the latter with a **metrics** mode:
`--metrics <payload.json|dir>` printing mean/median/p90/max edge length, crossing count,
overlapping pairs + total overlap area and canvas size — over the payload dumps `check.sh` already
writes, so it needs no instance. Then the javadoc's figures are one command, and the
`d3-diagram.md` line that documents `--check` gains `--metrics` beside it.

---

### ⚠️ 4. File re-reading is the dominant cost — 11.7 MB, one file read 162 times

**The moment.** 450 `read_files` calls returned **11.7 MB** (vs 5.0 MB from all 911 shell commands
put together), and the calls concentrate on a handful of files:

| File | whole-file reads | range reads |
|---|---|---|
| `UmlDiagramLayout.java` | 22 | 140 |
| `DiagramJsonWriter.java` | 25 | 65 |
| `ClassDiagram.kt` | 9 | 68 |
| `d3-integration.mjs` | 0 | 73 |
| `UmlClassDiagram.java` | 33 | 20 |
| `LayoutPort.java` | 37 | 0 |
| `DiagramKind.java` | 28 | 0 |

On top of that, the shell was used as a file reader **484 times** (`sed -n 'a,bp' <file>`), plus 159
`cat` and 329 `grep` — and the always-loaded rule *blesses* that reading:

```
.clinerules/commands.md:276
Piping through `grep`, `sed`, `tail`, `head` for output filtering or line-range extraction is included.
```

**Why it matters.** `UmlDiagramLayout.java` is ~1000 lines; a whole-file read is ~40 KB and a range
read is ~5 KB. 22 whole reads of it alone is ~1 MB, and 162 reads of one file is the signature of
re-reading to re-establish content after each compaction (13 checkpoints in this session). The
budget spent on re-reading is the budget not spent on the work.

**Proposed fix.** Three cheap edits, no new tooling:

- **Reword the clause** at `commands.md:276` — `sed`/`grep`/`tail`/`head` are for *filtering the
  output of another command*; to read a file, or a line range of one, use `read_files` with
  `start_line`/`end_line` (it numbers the lines and takes several files in one call). Removing
  "or line-range extraction" removes the invitation.
- **One line beside the *Finding code* pointer**: when re-reading a file you have already read or
  edited, read the **region** you are working in, not the whole file — the hot files of a task
  family are the large ones, and that is where the whole-file default costs most.
- **A note in the same pointer** that a wrong path costs a whole call: 15 of the 37 `LayoutPort.java`
  reads went to `domox-domain/src/main/java/domox/dom/port/LayoutPort.java` (a doubled segment)
  before the real path, `…/java/domox/port/LayoutPort.java`, was used.

---

### 💡 5. Eight `ask_question` calls — one of them answered by an always-loaded rule

**The moment.** Eight questions, in act mode, on a one-line goal:

```
Which approach should I implement for the whole-model UML diagram (fewer crossings + shorter edges)?
Which direction should I take for the DoMoX UML force layout?
sfdp gives a far better picture (4× shorter edges, compact canvas) but drops the sub-domain
    banding — and banding is what creates the hairball. Which …?
Where should the sfdp layout port live / be wired?
```

**Why it matters.** "Where should the port live?" is answered by a file that is in context every
turn — `.clinerules/hexagonal-architecture.md` §3 ("Define port interfaces inside `domox-domain`"),
§4 ("Adapter classes use `domox.adapter.*`") and §6 (DI wiring) — and by a **worked example already
in the repo**: `domox/port/DiagramPort.java` → `domox/adapter/diagram/KrokiDiagramAdapter.kt` →
`domox/adapter/diagram/KrokiProperties.kt` (it used to sit in the bare `domox` package) → the `domox.kroki` block in `application.yml`. That is exactly
the shape `LayoutPort`/`SfdpLayoutAdapter`/`SfdpProperties`/`domox.layout` needed. Each question
ends the turn and waits on a human, so it is the most expensive kind of "I didn't find it".

**Proposed fix.** One line in `hexagonal-architecture.md` §4 (and its conformance checklist):
**a new port is copied from `DiagramPort` → `KrokiDiagramAdapter` → the `@ConfigurationProperties` class beside it** — interface
in `domox-domain/…/port/`, `@Component` adapter under `domox.adapter.<area>`, a
`@ConfigurationProperties` class beside it, and a commented block in `application.yml`. Name the
four files; a template beats a rule.

---

### 💡 6. The settled decision never reached `DECISIONS.md` — so the next session re-derives the history

**The moment.** `DECISIONS.md` §2.5 ("The diagram — rendering, layout and interactivity") carries
dated rows up to 2026-11-25. It has **no row for the layout seed** — no record that the assembled
diagrams are engine-seeded with a grid fallback, or that sub-domain banding stopped being a layout
constraint. The session paid for that gap: it had to reconstruct, from `git log`, what an earlier
commit had already changed —

> *"`b7b20bc` … implemented the RCM ordering + d3 tweaks … That was the 'minimize crossings,
> distances in whole model diagram' commit. It's DONE and committed."* (msg 2728)

— and misread the untracked port/adapter as *"work in progress by the user"* rather than as the
half-finished feature it was.

**Why it matters.** The retro's own rule says `DECISIONS.md` is *"read before proposing a change
that might re-open a settled decision"*. Two sessions in a row worked on the same layout problem,
and the second could not see what the first had settled. That is the exact cost the file exists to
remove, and the fix is two table rows.

**Proposed fix.** Add to §2.5:

- 2026-12-01 — **The assembled diagrams' boxes are seeded by `LayoutPort` (Graphviz `sfdp`), the
  grid is the fallback, and an engine answer that does not name every box is discarded whole** —
  a layout is a decoration, never a page failure. Source: `UmlDiagramLayout` javadoc,
  `retro-sfdp-uml-layout-2026-12-02.md`.
- 2026-12-01 — **Sub-domain banding is no longer a layout constraint** (a force-directed engine
  clusters by connectivity; the sub-domain stays a visual channel, not a seed). Source: as above.

---

### 💡 7. An empty `run_commands` result is a harness flake, not a failure

**The moment.** 6 shell results came back (nearly) empty, and 13 assistant messages reason about it
— including one that names it and compares it to a *previous* session:

> *"Empty output again! The earlier `node -e` worked. … That's the same 'empty output' symptom as
> the previous session."* (msg 239)

The 2026-11-25 retro recorded the same thing from the other side ("one of them returned *nothing*").
The session's reaction was to suspect its own command and rewrite it — `createRequire`, a different
harness, a different invocation — which is turns spent debugging the tool.

**Why it matters.** It is a recurring, environment-level observation that two sessions have now hit
independently. Naming it costs one line and saves the next agent from doubting a command that is
fine.

**Proposed fix.** One line in `.clinerules/commands.md`: a `run_commands` result that comes back
empty — no output *and* no exit code — is a known harness flake; **re-run the same command** rather
than rewriting it, and if it repeats, then suspect the command.

---

## Status

**All seven candidates implemented** (2026-12-02). The `check.sh` bundle grew from 12 to **13 steps**
(port wiring added) and the pre-commit `--quick` tier from seven to **eight** — the counts in the
table above describe the session as it ran.

| # | Candidate | Kind | Where the fix landed | State |
|---|---|---|---|---|
| 1 | The new adapter test runs nowhere; Graphviz is absent on CI | guardrail wiring | `scripts/check.sh` (adapter step now runs by package pattern, so `SfdpLayoutAdapterTest` is picked up), `.github/workflows/ci.yml` (same pattern + an `Install Graphviz` step) | ✅ |
| 2 | `HexagonalPortWiringIntegTest` proves resolution, not use | new check | the test (`LayoutPort` + `SfdpProperties` added), `scripts/check-port-wiring.py` (new), `check.sh` step 5, `ci.yml` | ✅ |
| 3 | The measurement loop lives in `/tmp` | reproducibility | `scripts/uml-diagram-report.py --metrics`, `.clinerules/d3-diagram.md` | ✅ |
| 4 | File re-reading dominates the budget | steering wording | `.clinerules/commands.md` (the `sed -n` clause reworded, a region-read pointer added beside *Finding code*) | ✅ |
| 5 | An ask the always-loaded rules answer | navigation | `.clinerules/hexagonal-architecture.md` §4 + conformance checklist | ✅ |
| 6 | The settled decision is not in `DECISIONS.md` | decision log | `DECISIONS.md` §2.5 (two rows) | ✅ |
| 7 | Empty tool output is a flake | steering wording | `.clinerules/commands.md` (*Tool limits that look like task failures*) | ✅ |

