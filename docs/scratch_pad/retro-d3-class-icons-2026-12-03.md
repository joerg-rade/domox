# 🔍 Reviewer-assigned FontAwesome icon on the D3 UML class box — Retrospective (2026-12-03)

> Produced with the `retro` skill (`.clinerules/skills/retro.md`) — it looks back over a session and
> proposes improvements to the **environment**, never to the code.
> **Status: all five candidates implemented** (2026-12-03, follow-up pass) — see [Status](#status).
> Session analysed: `~/.cline/data/sessions/1796286524076_br7sz`
> (2026-12-03 09:28 → 10:50, ~1.4 h; 592 tool calls, ~503 shell commands, 3.4 MB of tool results,
> 5.0 MB session file, one context compaction).
> Prompt: *"in the D3 uml diagrams, amend the nodes (classes) by a fontawesome icon. amend the
> candidates by a respective String attribute. do the assignment of the icon based on semantics.
> make this assignment part of the (ai based) review process, expose the step via MCP"*.

## Session summary

One feature, carried to green: give each class candidate a **reviewer-assigned semantic icon**,
persist it on `ClassCdd.icon` (`@Enumerated(EnumType.STRING)`), draw it in the name compartment of
the class's box in the D3 UML diagrams, assign it through the AI review, and expose that assignment
over MCP.

| Delivered | Detail |
|---|---|
| Vocabulary | `domox.dom.crc.model.ClassIcon` — a 44-constant enum, each carrying `faName` / `glyph` / `meaning`, with `of(name)` (case-insensitive, tolerating the `fa-` prefix) and `glyphHex()` |
| Persistence | `ClassCdd.icon` + the `ICON` column in `domox-webapp/create-tables.sql`; `check-schema-drift.sh` green |
| Payload | `UmlDiagramLayout.Node#iconName()` / `#iconGlyph()` → `DiagramJsonWriter.NodeDetail` → `appendDetail`, emitted **only when both are present** |
| MCP | `SubDomainMcpTools#listClassIcons` / `#assignIconToClass` (refuses a blank reason and an unknown token), `ClassIconView`, `IconAssignmentResult` |
| Client | `d3-integration.mjs` draws a `<g class="uml-icon">` in `Font Awesome 7 Free` at weight 900, the FontAwesome name as `<title>`, the glyph placed **immediately left of the class name** with the pair centred together as one unit |
| Verification | `check.sh --quick` / `--units`, `verify-uml-render.sh` (six icon assertions, live), `ClassIconTest`, `UmlDiagramLayoutTest`, `ClassDiagramTest` |

**It went well.** The background-job discipline from the 2026-12-02 retro held exactly: `run-bg.sh`
20 uses, `wait-for-bg.sh` 3, **zero** bare `sleep` polls, only 2 "still running" and no lost output.
The region-read discipline held too — the 1 200-line `d3-integration.mjs` was read **40 times, 39 of
them region reads** (1 full), and `UmlDiagramLayout.java` 26 times with **no** full read. And the
client half of the change is pinned by a real headless-browser assertion (icon left of the name, gap
in `[0, 8]`, the name shrunk to the space the icon leaves), not by prose.

**What it cost** was one discovery loop run from scratch: **FontAwesome is re-derived from the raw
webjar every time**. 110 of ~503 shell commands mention `font-awesome`/`fontawesome`; 102 of 592
tool calls touch FontAwesome, a webjar path, or a `/tmp/fa*` extraction dir; 13 `dependency:tree`
runs, 39 `unzip`s, 30 `curl`s against `:8080`, and three hand-written throwaway parsers
(`/tmp/fa/extract.py`, `extract2.py`, `/tmp/check-icons.py`).

---

## What the previous retro's fixes did here

Worth recording, because it is evidence the mechanism works.

| Previous candidate | This session | Verdict |
|---|---|---|
| 🚨 *never a `sleep` poll* → `scripts/run-bg.sh` / `wait-for-bg.sh` | `run-bg.sh` **20**, `wait-for-bg.sh` **3**, bare `sleep` **0** | ✅ held |
| ⚠️ *keep `search_codebase` patterns selective* | 16 calls, 452 KB (~28 KB each) — but **one at 101 KB** | ⚠️ partly held (candidate 5) |
| ⚠️ *re-read the region, not the whole file* | `d3-integration.mjs` 1 full / 39 region; `UmlDiagramLayout.java` 0 full / 26 region | ✅ held |

---

## Candidates for improvement (in descending priority)

### 🚨 1. FontAwesome is rediscovered from the raw jar every session — make it one script and one reference

**The moment.** The session needed exactly three facts, and paid for each of them from first
principles:

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 3 (component) — the three FontAwesome lookups, and where the answer is written down
flowchart TD
    classDef q fill:#FFF4E5,stroke:#E8A33D,stroke-width:2px,color:#3D3630
    classDef a fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    classDef miss fill:#FDEAEC,stroke:#D9536B,stroke-width:2px,color:#3D3630
    Q["3 FA questions<br/>every session"]:::q
    A1["which version?<br/>dependency:tree"]:::a
    A2["which codepoint?<br/>unzip + parse css"]:::a
    A3["is it served?<br/>30 curls"]:::a
    D["written down<br/>nowhere"]:::miss
    Q --> A1 --> A2 --> A3 -.-> D
```

| The question | The answer (now known) | Cost paid this session |
|---|---|---|
| Which version ships? | `org.webjars:font-awesome:jar:7.3.0`, transitively via `causeway-viewer-commons-model` | 13 `dependency:tree` runs — and `ls ~/.m2/repository/org/webjars/font-awesome/` holds **7.0.1, 7.2.0 and 7.3.0**, so the version genuinely cannot be guessed |
| Which codepoint is `user`? | `.fa-user { --fa: "\f007" }` in `META-INF/resources/webjars/font-awesome/7.3.0/css/fontawesome.css` inside the jar | 39 `unzip`s, 4 `python3 - <<PY` heredocs, 3 throwaway parsers in `/tmp` |
| Is the CSS actually served? | **Two** paths: `/webjars/font-awesome/<ver>/css/fontawesome.css` (Spring Boot's `META-INF/resources` handler, reached because `WebjarResourceMapperFix` rewrites the Wicket URL) **and** Causeway's bundled `causeway-supplemental-<ver>.css` Wicket resource | 30 `curl`s against `:8080`, spread over four separate attempts |

**Why it matters.** The page `<head>` carries **neither** a `font-awesome` **nor** a `webjars`
`href` — FontAwesome arrives inside Causeway's own supplemental CSS — so the obvious grep finds
nothing and the probing has no end until the jar is opened. Every one of those facts is stable and
reusable, and every one of them is currently written down nowhere:

```shell
grep -rln 'font-awesome\|FontAwesome' scripts/ .clinerules/ docs/   # → verify-uml-render.mjs only
ls .clinerules/memory-bank/technical/                               # → no FONTAWESOME.md
```

`ClassIcon`'s own javadoc even *asserts* the provenance — *"The codepoints were read out of the
bundled webjar's `fontawesome.css`"* — without naming the version, the path, or a way to re-derive
them. So the next icon, or the next FontAwesome-backed feature, pays the same ~100 calls.

**Proposed fix.** Two files and one pointer:

- **`scripts/fa-icons.py`** — the lookup the session hand-rolled three times. No args → list the
  font-awesome versions present in `~/.m2`. `scripts/fa-icons.py user cube money-bill` → `user f007`
  per line. `--verify` → parse `ClassIcon`'s `NAME("fa-name", '\uXXXX', …)` triples and diff them
  against the CSS map. Verified trivial: the regex over the 7.3.0 `fontawesome.css` yields **1 950
  names**, and all 44 `ClassIcon` codepoints match (`user→f007`, `circle-nodes→e4e2`,
  `arrow-right-arrow-left→f0ec`, …). The **version is read, never guessed** — Causeway declares it as a
  literal in `causeway-viewer-commons-model` (in no BOM), so the script reads that pom for the
  `<causeway.version>` we pin; `~/.m2` holds `7.2.0` and `7.3.0` side by side, so "newest" is the wrong
  answer for one of them. A pin of our own was rejected: it would win over the transitive declaration
  and mute `--verify` (see `DECISIONS.md` §2.6).
- **`.clinerules/memory-bank/technical/FONTAWESOME.md`** — the four stable facts (version, family
  `"Font Awesome 7 Free"` + weight 900, the two served URLs, the `.fa-x { --fa: "\fXXXX" }` shape and
  the ASCII-hex rule), with the script named as the lookup. Deliberately **not** at the top level:
  it is reference, reached on demand.
- **One pointer sentence** in `.clinerules/d3-diagram.md`'s icon clause → the new doc, so the
  pointer's wording ("the codepoints come from the bundled webjar — see `FONTAWESOME.md`") fires on
  the branch that needs it.

---

### ⚠️ 2. Nothing checks `ClassIcon`'s codepoints against the shipped font — a typo draws a tofu box

**The moment.** `ClassIconTest` guards the vocabulary's **shape**: every `faName` unique, every
`glyph` inside the Private Use Area, every `meaning` non-blank. That check passes for *any* PUA
codepoint — `\uf007` and `\uf070` are both legal, both in the PUA, and only one of them is `user`.
The agent knew this, and wrote the missing check by hand:

```
/tmp/check-icons.py → "parsed entries: 44\nproblems: 0\nALL OK"
```

— then let it die with the rest of `/tmp`, exactly the reproducibility loss the 2026-12-02 retro
called out (candidate 3 there: *"the measurement loop lives in `/tmp`"*).

**Why it matters.** A wrong codepoint is *invisible*: the SVG renders a missing-glyph box, the JSON
is well-formed, `ClassIconTest` is green, `verify-uml-render.sh` asserts the codepoint the payload
carries (so it agrees with itself), and `check.sh` stays green. The only thing that can see it is a
comparison against the font that actually ships — which is exactly what was thrown away.

**Proposed fix.** `scripts/fa-icons.py --verify` (candidate 1) as a new `check.sh` step and a CI
step. It needs no Maven and no container — unzip the jar, regex both sides — so it belongs in the
`--quick` tier beside the other instant steps, and the step total grows by one (one edit: insert the
`step "…"` line).

---

### ⚠️ 3. The IDE's own compile check is never used; every edit is validated by a 20-second Maven run

**The moment.** The JetBrains MCP was wired and reachable — `read_file` 21 calls, `search_symbol` 3,
`search_regex` 1 — but `build_project`, `get_file_problems` and `lint_files` were **never called**.
Compilation was instead validated by `mvn … test-compile` **15 times**, one of which failed **three
times** on the same error before it was fixed:

```
[ERROR] domox-domain/src/test/java/generate/ClassDiagramTest.java:[541,14]
        icon has private access in domox.dom.crc.model.ClassCdd
```

(One further JetBrains call did fail and was never retried: `air_set_session_title` →
*"This tool requires a private Air session connection"*.)

**Why it matters.** Verified now, in one call, on a file in this repo:

```
get_file_problems("domox-domain/src/main/java/domox/dom/crc/model/ClassIcon.java")
→ ERROR  "Symbol 'icon' is inaccessible from here"          (javadoc {@link ClassCdd#icon} → private)
→ ERROR  "Symbol 'classification' is inaccessible from here"
```

That is the *same class* of error as the one that cost three Maven round trips, returned in
milliseconds, with no background job and no log to read.

**Proposed fix.** One paragraph in `.clinerules/commands.md`: after editing a `.java`/`.kt` file,
`get_file_problems` (one file) or `build_project` (several) is the cheap compile gate; reserve
`mvn test-compile` and `check.sh --units` for the pre-commit gate. Add the one-line caveat that
`air_set_session_title` is unavailable in this setup, so it is not worth a call.

---

### 💡 4. `sed -n 'a,bp'` range reads: 28 of them, with the rule already in place

**The moment.** The always-loaded `.clinerules/commands.md` already carries the pointer — *"prefer
`read_files` over a shell `sed -n 'a,bp' <file>` for it"* — and the agent honoured it for the hot
files. Yet **28** ranges were read through `sed` instead: `SubDomainMcpTools.java` 140–270,
`d3-integration.mjs` 760–900, `domox.css` 1–60, `check-schema-drift.sh` 1–60, `ClassDiagram.kt`
430–500, …

**Why it matters.** The pattern is legible in the transcript: each `sed -n` sits inside a
`run_commands` batch next to the greps for the same file, where a range read was the convenient
thing to type. So the rule is not being *disagreed with* — it is being **out-competed by
convenience** at the moment of batching.

**Proposed fix.** Fold the range-read pointer into the batching sentence rather than leaving it as a
separate clause: *"a range read is one entry in a `read_files` batch, never a `sed` in a
`run_commands` batch."* One wording change; it is the batching context the current clause does not
mention.

---

### 💡 5. `search_codebase` on an unanchored common word: one 101 KB result

**The moment.** The single largest tool result of the session was a `search_codebase` call for

```json
["class Node|data class Node|Node\\(", "dddArchetype", "appendDetail|NodeDetail|record Node"]
```

→ **101.6 KB**. `Node` is exactly the trap the rule already names (*"a bare punctuation char or a
common word fills the ~48 KB cap and answers nothing"*). The answer the session wanted —
`UmlDiagramLayout.Node` — was one `search_symbol` call away, a tool it had already used
successfully three times in the same session.

**Why it matters.** It is the one place the previous retro's *"keep patterns selective"* verdict
slipped (⚠️ in the table above). The rule names the good form (`\bLegend\b`) but no bad one, so the
cost stays abstract.

**Proposed fix.** Append `Node` / `class` to the rule's own example list, so the trap is concrete:
*"anchor it — `\bLegend\b`, not `Node` or `class`; for a known type name reach for `search_symbol`
first."*

---

## Status

**All five candidates implemented** (2026-12-03, follow-up pass). The counts in the tables above describe
the analysed session as it ran; nothing was changed while it ran. `check.sh` grew from **13 to 14 steps**
(the new one is in the `--quick` tier, so the pre-commit hook gets it too), and the counts in the
surrounding prose (`scripts/check.sh`, `scripts/install-pre-commit-hook.sh`, `.clinerules/commands.md`)
were updated with it.

| # | Candidate | Kind | Where the fix landed | State |
|---|---|---|---|---|
| 1 | FontAwesome re-derived from the jar every session | navigation + information access | `scripts/fa-icons.py` (new — reads the name→codepoint map straight out of the webjar; lists versions, looks names up, `--verify`), `.clinerules/memory-bank/technical/FONTAWESOME.md` (new — font version, rule shape, recipes, traps), one pointer in `.clinerules/d3-diagram.md` (both the reference list at the top and the icon clause) | ✅ implemented |
| 2 | `ClassIcon` codepoints unverified against the shipped font | new check | `scripts/fa-icons.py --verify` (fails on a differing *or* undefined codepoint), `scripts/check.sh` step 8/14 in the `--quick` tier, a CI step in the `integration-test` job (the only job that has built `domox-webapp`, so the webjar is in `~/.m2`) | ✅ implemented |
| 3 | IDE compile tools unused; `mvn test-compile` is the fallback | tool economy | `.clinerules/commands.md` — the *IDE (JetBrains) MCP tools* bullet now names the 15 `mvn test-compile` runs vs 0 `build_project`/`get_file_problems`/`lint_files` and gives the order to reach for them, plus the `air_set_session_title` note | ✅ implemented |
| 4 | `sed -n` range reads (28×) despite the rule | steering wording | `.clinerules/commands.md` — folded into the *Chained patterns* batching sentence: a batch is not an exception, and `read_files` takes several files and ranges in one call | ✅ implemented |
| 5 | `search_codebase` on `Node` → 101 KB | steering wording | `.clinerules/commands.md` — the *Finding code* bullet names the unanchored `Node` (101.6 KB) and `class` as the concrete traps | ✅ implemented |

**Verification of the new step** (live, this pass):

```text
$ python3 scripts/fa-icons.py --verify
OK: all 44 ClassIcon codepoints match font-awesome 7.3.0 (css declares 7.3.0).

$ bash scripts/check.sh --quick
===> 8/14 ClassIcon glyphs (codepoints match the shipped font)
    OK: all 44 ClassIcon codepoints match font-awesome 7.3.0 (css declares 7.3.0).
    [OK]   every ClassIcon codepoint is defined by the shipped font
QUICK CHECK PASSED
```

Negative-tested: a wrong codepoint (`user` → `f000`) and a name the font does not define (`handshake`)
both exit 1 with a per-constant `[FAIL]` line, so the guardrail fails for the right reason and not merely
because it could not run.


---
