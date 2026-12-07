# 🔍 Clickable method names & argument types in the D3 UML boxes — Retrospective (2026-12-07)

> Produced with the `retro` skill (`.clinerules/skills/retro.md`) — it looks back over a session and
> proposes improvements to the **environment**, never to the code.
> **Status: all five candidates implemented** (2026-12-07, follow-up pass) — see [Status](#status).
> Session analysed: `~/.cline/data/sessions/1796676654380_mee3d`
> (2026-12-07; 1319 messages, 4 checkpoints, one context compaction; 403 `read_files`, 89
> `search_codebase`, 181 `run_commands`, 39 `editor` calls; ~13 MB of tool results; 52.99 M input tokens,
> 106 K output, ~$0.95).
> Prompt: *"in the D3 uml diagrams, make methods act like links and argument types as well"* (a second
> request at msg 1130 extended it).

## Session summary

Two features, both carried to green, on the assembled (force) UML diagram:

| Delivered | Detail |
|---|---|
| Argument-type edges | `ClassDiagram#edgesOf` returns the material collaborations **plus** one `DEPENDENCY` per (class, argument-type) pair an approved operation implies, so a class the model only *uses* is no longer drawn floating; a pair already joined by a collaboration is not doubled (undirected `pairKey`) |
| Clickable method parts | `UmlDiagramLayout.MethodLine` splits each approved operation into `Segment`s (the pieces the picture draws); the payload carries `methodSegments` — `{text, objectType, candidateId}` per piece, written **only** when a piece names a row, so every other box's JSON is byte-for-byte unchanged |
| Client | `appendUmlMethodLine` draws the pieces; the **method name** opens the `ResponsibilityCdd` page, an **argument/return type** opens the `ClassCdd` it names; the underline *appears on hover* (not standing, because a box carries many methods) with a `pointer` cursor as the standing cue |
| Verification | domain suite green, 83/83 targeted, `UmlLayoutIntegrityTest`, `verify-uml-render.sh` (the pieces, the hover-underline, the URLs), `check.sh --quick` |

**It went well.** Both features shipped and are pinned by a real headless-browser assertion and by
`ClassDiagramTest#graph_splitsAMethodLineIntoItsLinkableParts` / `#graph_leavesATypeWithNoClassInTheDiagramAsPlainText`.
The background-job discipline held (`run-bg.sh` 18 uses, `wait-for-bg.sh` 2, one bare `sleep`), and
`mvn test-compile` fell to **1** (from 15 in the 2026-12-03 session) — the compile-with-the-IDE fix worked.

**What it cost** was almost entirely *environment friction*, and it is a **regression on the read-volume
axis** the 2026-12-02 retro already fixed: **9.8 MB on 403 `read_files` calls**, `ClassDiagram.kt` read
**170 times** (77 whole-file) with **no edit until read ~150**, and the context window **compacted
mid-session** (msg ~1100). The root cause is a **tool-layer flake** — see candidate 1.

---

## What the previous retro's fixes did here

| Previous candidate | This session | Verdict |
|---|---|---|
| 🚨 *never a `sleep` poll* → `run-bg.sh` / `wait-for-bg.sh` | `run-bg.sh` **18**, `wait-for-bg.sh` **2**, bare `sleep` **1** | ✅ held |
| ⚠️ *compile/lint with the IDE, not `mvn test-compile`* | `mvn test-compile` **1** (was 15×), `lint_files` 5, `get_file_problems` 1 | ✅ held |
| ⚠️ *keep `search_codebase` patterns selective* | 89 calls, 2.6 MB (~29 KB each), none at the 48 KB cap | ✅ held |
| ⚠️ *re-read the region, not the whole file* | `ClassDiagram.kt` **170** reads (77 whole); `ModelContent.java` 103 (84 whole) | ❌ **regressed** (candidate 2) |

So the two *implementation-discipline* fixes held; the **read-volume** axis regressed — and the fix it
had (a region-read rule) cannot address a flake, because a flake returns *nothing*, so there is no result
to read a region *of*. That is why candidates 1 and 2 are one edit.

---

## Candidates for improvement (in descending priority)

### 🚨 1. The empty-tool-result flake was documented for `run_commands` only — and its advice ("re-run") is what drove the 9.8 MB

**The moment.** The session's tools intermittently returned **empty** results — no output *and* no exit
code — and the model narrated it, then re-read to "fix" it:

- `"Good, reads work now."` (msg 41), `"Reads work."` (47), `"Tool output is working now."` (61, 130, 141, 149).
- `echo MARKER_OK_12345` used **4×** just to probe whether tools were alive at all.

The stored transcript holds every result (avg 24 KB, **none empty**) — so at runtime the model received
nothing, and the body it kept was the *retry's*. `.clinerules/commands.md` had the flake documented, but
scoped to `run_commands` and with the advice *"re-run the same command"* — which for a **read** re-fetches
a whole file. That is 170 reads of an unchanged `ClassDiagram.kt` being the rule *followed*, not broken.

**Why it matters.** 9.8 MB of `read_files` + 2.6 MB of `search_codebase` = ~12.4 MB, and a mid-session
compaction. The rule's *scope* is the bug, and its advice is half a rule — it never says when to **stop**.

**Proposed fix.** Generalise the bullet to *all* tools, name `read_files`/`search_codebase`, and add the
missing half: **retry once, then stop** — after one empty result, read the *region* you need (or `grep` a
line number) rather than re-reading whole; the body you already have is still valid. Applied.

### ⚠️ 2. The region-read rule's diagnosis was wrong, so its fix did not bite

**The moment.** `.clinerules/commands.md:207` was added *by the 2026-12-02 retro* after 450 reads / 11.7 MB,
and it even cites `ClassDiagram.kt (77 reads)`. This session: **403 reads / 9.8 MB**, `ClassDiagram.kt`
**170 reads**. The rule's premise — "the agent prefers whole files" — is not what happened; the **flake**
was. Its proposed remedy (pass `start_line`/`end_line`) does not address a cause that returns *nothing*.

**Why it matters.** A rule that misdiagnoses its cause invites the wrong behaviour: an empty read looks
like "I need the file" when it means "the tool hiccuped".

**Proposed fix.** Re-anchor the rule on the *real* first question — **a file you have already read this
session is already in context; the only reasons to read it again are that you edited it, or a tool result
told you it changed** — and keep region-vs-whole as the *secondary* advice (for when you do re-read).
Applied.

### ⚠️ 3. The IDE symbol tools are still unused — symbols were located by reading whole files

**The moment.** `commands.md` pushes `search_symbol` → `analyze_calls` for symbol-shaped questions, and
`build_project`/`get_file_problems` over `mvn test-compile`. Actual use this session: `search_symbol` **0**,
`analyze_calls` **0**, `build_project` **0**, `get_file_problems` **1** (plus `search_file` 8, `lint_files` 5).
The compile-lint half of that bullet held; the **symbol-location** half did not — 89 `search_codebase`
calls and whole-file reads did the job a `search_symbol` → line number → region read would have done.

**Why it matters.** `search_symbol` returns *locations*, not file bodies, so it is the direct antidote to
the read-volume problem — and it was right there in the bullet the agent was following, but *last* in it.

**Proposed fix.** Lead the *Finding code* bullet with the symbol case (name the type/method → `search_symbol`
→ `analyze_calls`), so it fires from the place the agent reads when it starts hunting, rather than sitting
in a trailing parenthetical. Applied.

### 💡 4. `search_codebase` repetition — 11 identical `approvedArgumentTypes` queries

**The moment.** 205 queries, 172 distinct. The worst offenders: `approvedArgumentTypes` **×11**,
`argument type` ×5, `argumentType` ×5, `filteredClasses` ×4. Some is the flake (candidate 1); the residue
is genuine thrash — re-running a query that was answered the first time.

**Why it matters.** The "keep the pattern selective" rule held (avg 29 KB, under the 48 KB cap) but says
nothing about **not repeating** a query already run.

**Proposed fix.** One clause appended to the *Finding code* bullet: *"a query you have already run is a
query you have already run — 11 identical `approvedArgumentTypes` searches were the flake being answered
with repetition, not a strategy."* Applied.

### 💡 5. One bare `sleep 25` slipped past the "never a `sleep` poll" rule

**The moment.** `run-bg.sh` **18×** and `wait-for-bg.sh` **2×** were used well; a single bare `sleep 25`
is a small leak.

**Why it matters.** Low priority — noted only because the rule is absolute.

**Proposed fix.** None needed; the rule already covers it and the discipline held everywhere else.
**Noted, no edit.**

---

## Status

**All five candidates implemented** (2026-12-07, follow-up pass). Nothing was changed while the analysed
session ran. The change is **one file** — `.clinerules/commands.md` — with three edits:

| # | Candidate | Kind | Where the fix landed | State |
|---|---|---|---|---|
| 1 | The flake was documented for `run_commands` only; "re-run" drove the 9.8 MB | steering wording | `.clinerules/commands.md` — the *Tool limits* bullet now covers **all** tools, names `read_files`/`search_codebase`, and adds the missing half: **retry once, then stop** (read the *region*, don't re-read whole) | ✅ implemented |
| 2 | The region-read rule misdiagnosed the cause | steering wording | `.clinerules/commands.md` — the bullet now opens on *"a file you have already read is already in context"* and carries the 2026-12-07 numbers (170 reads of `ClassDiagram.kt`); region-vs-whole demoted to the secondary advice | ✅ implemented |
| 3 | IDE symbol tools unused (0 `search_symbol` / `analyze_calls`) | navigation | `.clinerules/commands.md` — the *Finding code* bullet now **leads** with the symbol case (`search_symbol` → `analyze_calls`), `search_codebase`/`search_file` follow | ✅ implemented |
| 4 | 11 identical `search_codebase` queries | steering wording | `.clinerules/commands.md` — clause appended to the *Finding code* bullet | ✅ implemented |
| 5 | One bare `sleep 25` | steering wording | none — the rule already covers it | ⏭️ noted, no edit |

**What this pass did *not* do, and why.** The flake itself is a **tool-layer / provider bug** (the model
ran on `deepseek-v4.1-flash` via the `openai-compatible` provider) — no steering fully compensates for a
tool that intermittently returns nothing, so this pass can only blunt its blast radius. It is worth
reporting upstream; the environment-side mitigation is the retry-once-then-stop rule above.

**Verification of the edits** (this pass):

```text
$ grep -c 'not limited to `run_commands`' .clinerules/commands.md
1
$ grep -c 'already in context' .clinerules/commands.md
1
$ grep -c 'for a symbol you can name' .clinerules/commands.md
1
$ grep -c 'query you have already run is a query you have already run' .clinerules/commands.md
1
```

All four new clauses are present, and no other `.clinerules/*.md` file needed a change (the read-volume
and flake facts live in `commands.md` alone).

