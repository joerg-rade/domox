# FontAwesome in DoMoX — the icon vocabulary, and how to read the font

**Owner of the fact:** the icon *vocabulary* is `domox.dom.crc.model.ClassIcon` (one enum constant per
icon: `faName`, `glyph`, `meaning`). This document owns the *codepoints* — where they come from and how
to get a new one without hand-copying.

**One command, not thirteen.** `scripts/fa-icons.py` reads the name→codepoint map straight out of the
bundled webjar. Reach for it instead of `dependency:tree` + `unzip` + `grep` (verified 2026-12: one
session spent 13 `dependency:tree`, 39 `unzip`, 30 curls and 3 throwaway `/tmp` parsers re-deriving
this map by hand).

```shell
python3 scripts/fa-icons.py                     # versions in ~/.m2, marking the one used
python3 scripts/fa-icons.py user-tie cube       # the map: `name<TAB>codepoint`
python3 scripts/fa-icons.py --verify            # guardrail: every ClassIcon codepoint vs the font
```

| Fact | Value (verified 2026-12) |
|---|---|
| Webjar | `org.webjars:font-awesome` — **in no pom of this repo**; transitive, declared as a **literal version** in Causeway's `causeway-viewer-commons-model` (in no BOM either, so there is no property to align with) |
| Version used | **7.3.0** — read from that Causeway pom, for the `causeway.version` this repo pins (`4.0.0-SNAPSHOT`) |
| Versions in `~/.m2` | `7.2.0` (causeway `3.6.0`), `7.3.0` (causeway `4.0.0-SNAPSHOT`); a `7.0.1` directory exists with a **pom only** — no jar, so not usable |
| Stylesheet | `META-INF/resources/webjars/font-awesome/<v>/css/fontawesome.css` |
| Rule shape | `.fa-<name> {` newline `  --fa: "\fXXXX";` newline `}` — the value is a **literal backslash + hex** |
| Icon count | **1950** `.fa-*` rules in 7.3.0 |
| Font family / weight | `"Font Awesome 7 Free"`, weight `900` (solid) |
| PUA range | every `ClassIcon.glyph` is U+E000–U+F8FF |

## Where the sidebar's `top-menu-<Slug>` comes from

Rule 5 of `domox.css` is keyed on a class **Causeway** puts on the row, not on anything DoMoX declares, so
the chain is worth having in one place — it cost a session ~90 reads of the Causeway checkout to rebuild:

1. `DomoxHeaderPanel#addServiceActionMenuBars` builds the menu model (which `@DomainService` class belongs
   to which menu bar).
2. Causeway's `ServiceActionsPanel` renders each top-level item
   (`viewers/wicket/ui/…/actionlinks/serviceactions/ServiceActionsPanel.java:53-54`) as
   `Wkt.cssAppend(topMenu, "top-menu-" + Wkt.cssNormalize(menuItem.getName()))` — so the class lands on the
   row's **sub-menu `<ul>`**, a following *sibling* of the row's `<a>`.
3. `Wkt.cssNormalize` (`…/util/Wkt.java:628-633`) strips punctuation, turns whitespace runs into `-` and
   **preserves case**: `Ontology Diagrams` → `Ontology-Diagrams`.
4. Hence the selector shape `li:has(> ul.top-menu-<Slug>) > .nav-link::before` — `:has()`, because a
   sibling cannot be selected forwards in CSS.

The slug **set** is asserted against the stylesheet by `scripts/check-sidebar-fixture.sh` (a rule keyed on
a slug no row carries is a *dead rule* — that is how `top-menu-Other` hid), and each row's rendered glyph
by `scripts/verify-sidebar-render.sh`. See the `slug` row in `GLOSSARY.md`.

## Why `--verify` exists

`ClassIcon` stores the glyph as a **literal** (`'\uf508'`), and nothing links it to the font:

- **`ClassIconTest` only checks shape** — unique `faName` (case-insensitively, tolerating the `fa-`
  prefix), every `glyph` in the PUA, a non-blank `meaning`. It cannot see the font.
- **The failure mode is silent.** A typo'd or stale codepoint compiles, every test passes, and the
  diagram draws a **tofu box** (the font has no glyph there) — with `check.sh` reporting
  `ALL CHECKS PASSED`.

So `--verify` parses `ClassIcon.java` and diffs it against the CSS map, failing on a codepoint that
differs **or** on a name the shipped font does not define. It runs as a `check.sh --quick` step and as
a CI step, so a wrong codepoint is caught at commit time rather than on a rendered page.

```text
$ python3 scripts/fa-icons.py --verify
OK: all 44 ClassIcon codepoints match font-awesome 7.3.0 (css declares 7.3.0).
```

A drift is reported per constant, and the exit code is 1:

```text
    [FAIL] user: ClassIcon says \uf007, font-awesome 7.3.0 says \uf000
FAIL: 1 of 44 ClassIcon codepoints do not match font-awesome 7.3.0 …
```

## Recipes

**Add an icon.** Look the name up, paste the codepoint as a Java char literal, then verify:

```shell
python3 scripts/fa-icons.py diagram-project     # -> diagram-project   f542
```

```java
/** A project or a directed graph of tasks. */
DIAGRAM_PROJECT("diagram-project", '\uf542', "A project or a directed graph of tasks"),
```

Then `python3 scripts/fa-icons.py --verify` (and `bash scripts/check.sh --quick`).

**Which font version ships?** `python3 scripts/fa-icons.py` prints the versions in `~/.m2` and marks the
one used, with where that came from; the CSS header also declares it (`Font Awesome Free 7.3.0`).
`--verify` names both, so a webjar bump that changes a codepoint is visible rather than silent.

**The version is read, not guessed.** `~/.m2` can hold several font-awesome versions at once (`7.2.0`
from causeway `3.6.0`, `7.3.0` from `4.0.0-SNAPSHOT` — both with jars), so "newest with a jar" is the
wrong answer for one of them. The script instead reads Causeway's own declaration, for the
`<causeway.version>` in this repo's root pom:

```shell
grep -A3 'causeway.version>' pom.xml                                    # -> 4.0.0-SNAPSHOT
grep -A3 'font-awesome' \
  ~/.m2/repository/org/apache/causeway/viewer/causeway-viewer-commons-model/4.0.0-SNAPSHOT/\
causeway-viewer-commons-model-4.0.0-SNAPSHOT.pom                        # -> 7.3.0
```

**Read the map by hand (only if the script can't run).** The stylesheet lives inside the jar — read it
without unpacking to disk:

```shell
unzip -p ~/.m2/repository/org/webjars/font-awesome/7.3.0/font-awesome-7.3.0.jar \
  'META-INF/resources/webjars/font-awesome/7.3.0/css/fontawesome.css' | grep -A1 '^\.fa-user {'
```

**The codepoint is not a character you can paste.** `ClassIcon#glyphHex()` writes it as a lowercase hex
string (`"f508"`) for the diagram payload, and the client draws it with
`String.fromCodePoint(parseInt(hex, 16))` — a literal Private-Use-Area character survives JSON but not a
shell or editor round trip, which is why the payload is ASCII-clean (see `D3-DIAGRAM.md`).

## Traps

- **`font-awesome` is in no pom of this repo.** A `grep font-awesome **/pom.xml` finds nothing; the
  webjar arrives transitively via `causeway-viewer-commons-model`, which declares it as a **literal
  version** (`7.3.0`) — it is in no BOM, so there is no property to align with. Read it from `~/.m2`,
  not from a declared dependency.
- **The `.fa-<name>` rule carries no `content` — only `--fa` — and that bites a render probe** (verified
  2026-12, in `verify-sidebar-render.mjs`). 7.3.0 declares
  `.fa-angles-left{--fa:"\f100"}` and resolves every glyph in **one** shared rule,
  `:is(.fas,.far,.fab,.fa-solid,.fa-regular,.fa-brands,.fa-classic,.fa):before{content:var(--fa)/""}`.
  Two consequences: (a) a stylesheet that wants to *change* a glyph can override `content` on its own
  selector **or** set `--fa` on the element (custom properties inherit into the pseudo-element) — but
  overriding `content` is the one that does not depend on load order; and (b) reading a glyph back with
  `getComputedStyle(el, '::before').content` returns the substituted codepoint **with the alternative
  text still attached** — the string is `"\uf100" / ""`, **not** three characters — so a probe that
  assumes `c.length === 3` reads `''` and reports a *missing* glyph that is plainly on screen. Match the
  first quoted character (`/^"([\s\S])"/`) instead of counting characters.
- **Do NOT pin `font-awesome` in our own pom — it makes things worse, not better.** It is possible (and
  there is precedent: the root pom pins the transitive webjar `d3-hierarchy`), but a version *we*
  declare wins over Causeway's transitive one, which (a) freezes the resolved font while Causeway's own
  `WebJars.java` / `IconDecorator.java` / `wkt-tree-theme.css` move on — their pom comments say the
  version "must work together with" them — and (b) **mutes `--verify`**, which compares `ClassIcon`
  against the version that actually ships. The coupling is the signal; a pin hides it.
  `check-dependency-alignment.sh` would not catch it either (it only inspects `spring-*`).
- **The webjar version is not pinned by this repo**, so a `ClassIcon` codepoint can become wrong
  **without any change in this repo** — exactly what `--verify` catches.
- **`--verify` skips (exit 2, printed as `SKIP:`) when no font-awesome jar is in `~/.m2`** — and also
  when Causeway's declared version has no jar locally (it will *not* fall back to another version,
  because that would be a false green). The same convention the browser-based checks follow. Build the
  webapp once (`mvn install`) to populate it. When the version cannot be resolved at all it prints a
  `WARN:` and falls back to the newest jar, so CI still runs.
- **A version directory with a pom but no jar is not a version.** `7.0.1` is such a leftover; the
  script only lists a version whose `font-awesome-<v>.jar` is present.
