# DoMoX Icon Pass — Agent Runbook

Speed-run playbook for the task type: **"give every class in the assembled model a semantic icon, so a
reader can tell a person from a document from an amount at a glance."** It is the third runbook of the
pipeline: `mcp-review-pipeline.md` decides *which candidates are real*, `mcp-subdomain-pass.md` decides
*which business area each real class belongs to*, and this one decides *how each class reads at a glance*.

> **The decorate step of pass 3 (assemble).**  The umbrella view — pass 1 *review* → pass 2 *partition*
> → pass 3 *assemble & ground* — is the `review-and-assemble-model` skill
> (`.clinerules/skills/review-and-assemble-model.md`).  This file is the wiring for the **decorate**
> step of pass 3 only.  The icons are drawn on the assembled diagram, so they are set **after** the
> sub-domain pass and the empty-class sweep, and **before** the diagram is rendered and measured.

---

## 1. When to use this runbook

The task signature includes any of:

- "set / assign the class icons", "an icon per class", "decorate the diagram"
- "give the classes a semantic icon", "which icon fits X"
- anything about `ClassIcon`, `assignIconToClass`, `listClassIcons`, `ClassCdd.icon`

**Prerequisites:** pass 1 (review) and pass 2 (sub-domain) have run, and the empty-class sweep
(`rejectEmptyClasses`) has run — icons are set on the **filtered model** (§2), which is defined over
approved classes and their sub-domains, so the input must exist first.

---

## 2. The scope — the "Filtered model"

The set to decorate is `ModelContent#filteredClasses` — the boxes of the **Filtered model** diagram.
An **approved** class is kept when **any** of these holds:

1. it carries approved content of its own (an approved attribute **or** responsibility), **or**
2. it is the type of an **approved operation's approved parameter** ("used as an argument type"), **or**
3. it sits in an **always-kept sub-domain** — one named `Core` or `Shared` (matched on the sub-domain
   *name*, case-insensitively; `Shared` is a sub-domain of this model, not one of the four
   classifications).

Every other approved class is a box that would be drawn empty and joined to nothing. Note the filtered
view is **not a subset of the whole model**: rules 2 and 3 can name a class the whole model omits, and
the filtered view still draws it (`ModelContent` javadoc).

---

## 3. The tools (all on `POST /mcp`)

MCP endpoint, session handling and the **`spring.ai.mcp.server.protocol` 404 trap** are in
`mcp-review-pipeline.md` §3 and §7 — reuse that driver verbatim.

| Tool | Kind | Returns |
|---|---|---|
| `listClassIcons()` | 📖 read | the **fixed** vocabulary: each entry's FontAwesome token (`faName`), glyph codepoint (`glyphHex`) and `meaning` |
| `assignIconToClass(candidateIds[], icon, reason)` | ✍️ write | assign (or clear) one icon on one or more class candidates |

- **The vocabulary is fixed, not free choice** (`domox.dom.crc.model.ClassIcon`): every `faName` is
  unique, every glyph lies in the Private-Use Area, and every entry states a `meaning` — so the same
  idea always gets the same icon across the model. Read `listClassIcons()` **before** assigning.
- **One icon maps to many classes by design.** Group the classes by the *meaning they share* and assign
  the same token in one call — e.g. persons-in-a-role → `user-tie`, generic actors → `user`,
  organisations/sites → `building`, processes → `gears`, events → `bolt`, documents → `file` /
  `file-lines`, amounts → `money-bill` / `coins`, rules → `scale-balanced`.
- **The name is matched case-insensitively**, and a leading `fa-` is tolerated. A blank icon (or
  `none`) **clears** it.
- ⚠️ **A `reason` is required** — why the icon fits, recorded on every tagged candidate
  (`Candidate.rationale`, `varchar(2000)`; blank refused by `domox-webapp/.../mcp/McpReason.java`). Same
  discipline as the review and sub-domain writes.
- **Idempotent.** Re-applying the same icon is a no-op (*"already had that icon"*); a non-class candidate
  is skipped with a message; unknown ids come back in `notFound`. So the pass can be re-run safely.
- **Where it lands:** `ClassCdd.icon` → `classcdd.ICON VARCHAR(255)`, storing the enum token
  (e.g. `USER_TIE`); the glyph hex is mapped at render time by the D3 UML diagram, which draws the icon
  in the class box's **name compartment**. A class with no icon draws none. The icon is a **separate
  axis from the sub-domain** — a class has both.

---

## 4. The pass, in order

- **Phase 0 — Pre-flight.** Confirm the endpoint answers `200` and the prerequisites have run (§1).
- **Phase 1 — Read the vocabulary.** `listClassIcons()` — the tokens you may use, with their meanings.
- **Phase 2 — Enumerate the scope.** The filtered model (§2). There is no single "filtered classes" MCP
  tool, so read it from the database (§5) — **it is the same set the diagram will draw**.
- **Phase 3 — Decide.** Group the classes by shared meaning; pick one token per group.
- **Phase 4 — Write.** `assignIconToClass(ids, token, reason)` — one call per group, a reason on every
  call. Issue the calls **one at a time** (§6).
- **Phase 5 — Verify.** §5's SQL: `without_icon` must be `0` (or the deliberate leftovers).

All writes are **idempotent** — re-running the pass after adjusting a group creates no change and
duplicates nothing.

---

## 5. Verify against the database

`ModelContent#filteredClasses` reproduced as SQL — the same keep-rules as §2, so the count is the set
the diagram draws. Shell: `docker exec domox-db psql -U postgres -d postgres -c "..."`.

```sql
-- The filtered model and how many of its classes carry an icon.
WITH approved AS (
    SELECT c.id, c.candidatename, c.icon
    FROM domox.classcdd c
    WHERE EXISTS (SELECT 1 FROM domox.review r
                  WHERE r.candidate_id = c.id AND r.status = 'APPROVED')
),
has_content AS (
    SELECT DISTINCT a.classcdd_id AS id
    FROM domox.attributecdd a
    WHERE EXISTS (SELECT 1 FROM domox.review r
                  WHERE r.candidate_id = a.id AND r.status = 'APPROVED')
    UNION
    SELECT DISTINCT rp.classcdd_id
    FROM domox.responsibilitycdd rp
    WHERE rp.classcdd_id IS NOT NULL
      AND EXISTS (SELECT 1 FROM domox.review r
                  WHERE r.candidate_id = rp.id AND r.status = 'APPROVED')
),
arg_types AS (
    SELECT DISTINCT lower(trim(p.type)) AS name
    FROM domox.responsibilityparameter p
    JOIN domox.responsibilitycdd rp ON rp.id = p.responsibilitycdd_id
    WHERE EXISTS (SELECT 1 FROM domox.review r
                  WHERE r.candidate_id = rp.id AND r.status = 'APPROVED')
      AND EXISTS (SELECT 1 FROM domox.review r
                  WHERE r.candidate_id = p.id AND r.status = 'APPROVED')
),
always_kept AS (
    SELECT c.id
    FROM domox.classcdd c
    JOIN domox.subdomain s ON s.id = c.subdomain_id
    WHERE lower(trim(s.name)) IN ('core', 'shared')
),
filtered AS (
    SELECT a.id, a.candidatename, a.icon
    FROM approved a
    WHERE a.id IN (SELECT id FROM has_content)
       OR lower(trim(a.candidatename)) IN (SELECT name FROM arg_types)
       OR a.id IN (SELECT id FROM always_kept)
)
SELECT count(*)               AS filtered_classes,
       count(icon)            AS with_icon,
       count(*) - count(icon) AS without_icon
FROM filtered;
```

`without_icon = 0` is the pass's completion criterion. To see the shape of the assignment, group by the
token:

```sql
-- (reuse the `filtered` CTE above) — how the icons are distributed
SELECT icon, count(*) FROM filtered GROUP BY icon ORDER BY count(*) DESC;
```

**Which icons are on which classes** is `SELECT candidatename, icon FROM domox.classcdd WHERE icon IS
NOT NULL ORDER BY icon, candidatename;` — read it against `listClassIcons()` to spot a class whose icon
disagrees with its meaning.

---

## 6. Pitfalls

- **Set icons on the filtered model, not on every approved class.** An approved class the diagram does
  not draw (an empty box, outside Core/Shared) shows its icon nowhere; tagging it is wasted, and it hides
  the fact that the model has an empty class — clearing those is the sweep's job
  (`REVIEW_PLAYBOOK.md` §4.6), not this pass's.
- **Issue the MCP calls ONE AT A TIME.** Concurrent writes to one candidate race (EclipseLink *"cannot be
  updated because it has changed … since it was last read"*), exactly as in the sub-domain pass.
  Sequentially they converge; re-running the offending call is the whole fix.
- **A wrong token is refused, not ignored** — `assignIconToClass` throws *"'…' is not a known icon; call
  listClassIcons"*. Fix the token from the vocabulary; do not retry blindly.
- **An icon is decoration, not a review.** It changes no diagram *membership* and no count in the
  readiness review — a wrong icon is a cosmetic defect, so the verification is the §5 count and the
  per-icon listing, not the model's numbers.
- **The glyph is never hand-copied.** The codepoint lives in `ClassIcon` and is checked against the
  shipped FontAwesome webjar by `scripts/fa-icons.py --verify` (a `check.sh --quick` and CI step); a
  drifted codepoint renders a tofu box with every other check green. See `.clinerules/memory-bank/technical/D3-DIAGRAM.md`.
- **Do not batch Maven and boot in one shell call**; and long commands must be detached — see
  `commands.md`.
