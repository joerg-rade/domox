#!/usr/bin/env bash
#
# Fixture-vs-panel guardrail for the sidebar render check.
#
# Why: scripts/verify-sidebar-render.sh cannot render the real page — there is no running app, no
# session, and every menu bar is built in Java (`DomoxHeaderPanel#addServiceActionMenuBars`) — so the
# fixture it drives carries a HAND COPY of DomoxHeaderPanel.html's `<aside>`.  Nothing compared the
# two, and they drifted inside one session: the fixture's two menu `<ul>`s carried `primary` /
# `secondary` classes the panel never emits, so the render check was asserting the geometry of markup
# the app does not render — passing, and proving less than it looked like.  A markup change therefore
# needed a SILENT parallel edit to the fixture, or the render check would keep passing on a stale
# copy of a page that no longer exists.
#
# What it checks: the sequence of `domox-*` class tokens inside the fixture's `<aside>` equals the
# panel's, in order.  Only project-namespaced (`domox-*`) tokens are compared, so the fixture is free
# to carry the extra NON-project markup it needs to be renderable (the hand-written menu items:
# `nav-item`, `dropdown-menu`, `navbar-brand`, …) — but it may not invent, rename, drop or reorder a
# `domox-*` class without this failing.  That is the deliberate boundary: the tokens the guard ignores
# are the ones the app's own CSS never selects on.
#
# It ALSO compares the MENU SLUGS, which is a second, independent way the fixture can lie.  The fixture
# carries one primary-menu row per entry, each tagged with the `top-menu-<Slug>` class the app emits (on
# the row's sub-menu `<ul>`), and rule 5 of `domox.css` gives each slug a Font Awesome icon.  Those two
# sets must be EQUAL, because a rule keyed on a slug no row carries is a DEAD RULE: it matches nothing,
# styles nothing, and looks perfectly correct in the file.  That is exactly the bug this half exists for —
# `top-menu-Other` (a slug Causeway emits only for an action left unassigned to a menu, which DoMoX never
# produces) sat in the stylesheet where `top-menu-Prototyping` should have been, so the Prototyping row
# had no icon.  Neither existing check could see it: `fa-icons.py --verify` proves a codepoint exists in
# the shipped font (it did — nothing asked for it), and the render check only measures the rows the
# fixture carries, so a rule whose slug NO row carries is never exercised at all.
# `domox.css` is the rule side; the fixture's `<aside>` is the row side.
#
# A THIRD comparison guards the FOOTER.  Rule 2d of `domox.css` keys on the footer `<nav>`'s `navbar` /
# `fixed-bottom` classes, and the fixture carries a HAND COPY of Causeway's `FooterPanel.html` — which
# nothing compared to the framework's own copy.  A framework change that renamed or dropped
# `fixed-bottom` would leave the fixture asserting rule 2d's geometry against markup the app no longer
# renders: passing, and proving nothing.  This half compares the fixture's footer `<nav>` class tokens to
# Causeway's `FooterPanel.html`; it SKIPS (never fails) when that checkout is absent, since it is a
# local-only dependency (set `DOMOX_CAUSEWAY` to relocate it).
#
# Both sides are read the same way, and the `<aside>` open tag is anchored on `class="domox-sidebar"`
# — a bash comment above the fixture (and the panel's own javadoc) says "<aside>" in PROSE, and
# matching a bare `<aside>` would start the region at that line and sweep in everything after it.
# The anchor, not a comment stripper, is what makes this safe: `sed '/<!--/,/-->/d'` does NOT do it,
# because GNU sed never tests a range's end pattern on the line that matched its start — so a
# ONE-LINE comment (`<!-- 1. the brand / logo -->`, which this file has) opens a range that only
# closes at the next `-->`, i.e. never, deleting the rest of the document.  That is a real bug this
# check had on its first run: it silently lost the brand and one nav wrapper from the panel's token
# list and reported drift that was not there.
#
# Instant, Maven-free, no browser: it reads four files (the fourth, Causeway's `FooterPanel.html`, is
# optional — the footer half SKIPS without it).  Part of `check.sh --quick` (so the pre-commit hook gets
# it) and of the CI mirror.
#
# Usage:  bash scripts/check-sidebar-fixture.sh
# Exit:   0 the fixture matches the panel and the slugs agree, 1 drifted (or the markup moved), 2 usage error.
set -uo pipefail
cd "$(dirname "$0")/.."

PANEL=domox-webapp/src/main/java/domox/webapp/config/DomoxHeaderPanel.html
FIXTURE=scripts/verify-sidebar-render.sh
CSS=domox-webapp/src/main/resources/static/css/domox.css

for arg in "$@"; do
  case "$arg" in
    # Print the header, whatever length it has grown to: the boundary is the first non-comment line.
    -h|--help) sed -n "2,$(( $(grep -n '^set -uo pipefail' "$0" | cut -d: -f1) - 1 ))p" "$0" \
                 | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "unknown option: $arg (try --help)" >&2; exit 2 ;;
  esac
done

for f in "$PANEL" "$FIXTURE" "$CSS"; do
  [ -f "$f" ] || { echo "    [SKIP] $f not found — nothing to compare"; exit 0; }
done

# The panel's <aside> … </aside>, as the ordered list of domox-* class tokens it carries.
# The token class includes UPPERCASE and `_` on purpose: a kebab-only class (`[a-z0-9-]+`) reads the
# fixture's `domox-sidebar-userX` back as `domox-sidebar-user` — the prefix is all it matches — so a
# suffixed rename would compare equal to the panel's token and the guard would pass on drifted markup.
# Verified by negative test 2026-12: with the narrow class the rename went unnoticed; with this one it fails.
aside_tokens() {
  sed -n '/<aside[^>]*class="domox-sidebar"/,/<\/aside>/p' "$1" \
    | grep -oE 'domox-[A-Za-z0-9_-]+' || true
}

# The stylesheet's menu-slug rules, as the set of slugs they key on.  The `nav-link::before { content:`
# filter is what keeps the extractor on the RULE lines: the comment block above rule 5 names slugs in
# prose (`ul.top-menu-<Slug>`, `top-menu-Ontology-Diagrams`), and a looser pattern reads `<Slug>` back as
# a slug that no row carries — a false FAIL on a healthy tree.
css_menu_slugs() {
  grep -E 'nav-link::before *\{ *content:' "$1" \
    | grep -oE 'ul\.top-menu-[A-Za-z0-9-]+' | sed 's/^ul\.top-menu-//' | sort -u
}

# The slugs the fixture's rows carry, as a set.  Matched through `dropdown-menu top-menu-<Slug>` — the
# shape the app emits — rather than a bare `top-menu-`, for the same reason: the fixture's own comment
# block names `top-menu-<Slug>` and `top-menu-Other` in prose.
fixture_menu_slugs() {
  grep -oE 'dropdown-menu top-menu-[A-Za-z0-9-]+' "$1" | sed 's/.*top-menu-//' | sort -u
}

# The class tokens on the footer's <nav> (the element carrying `fixed-bottom`), from a hand copy or from
# Causeway's source alike.  Anchored on `class="…fixed-bottom…"` rather than a bare `fixed-bottom`, so the
# prose in a comment above the fixture (`the navbar is `fixed-bottom``) is not read as markup — the same
# anchor-not-comment-stripper discipline as the <aside> extractor.
footer_nav_classes() {
  grep -oE 'class="[^"]*fixed-bottom[^"]*"' "$1" | head -1 \
    | sed 's/class="//; s/"$//' | tr ' ' '\n' | grep -v '^$' | sort
}

PANEL_TOKENS=$(aside_tokens "$PANEL")
FIXTURE_TOKENS=$(aside_tokens "$FIXTURE")

if [ -z "$PANEL_TOKENS" ]; then
  echo "    [FAIL] no <aside class=\"domox-sidebar\"> with domox-* classes found in $PANEL —"
  echo "           did the panel's markup change shape?  Fix this check's extractor to match."
  exit 1
fi
if [ -z "$FIXTURE_TOKENS" ]; then
  echo "    [FAIL] no <aside class=\"domox-sidebar\"> with domox-* classes found in $FIXTURE —"
  echo "           the fixture is what renders the sidebar; without it the render check is empty."
  exit 1
fi

STATUS=0

# --- 1. the fixture's <aside> must be a copy of the panel's ------------------------------------------
if [ "$PANEL_TOKENS" = "$FIXTURE_TOKENS" ]; then
  echo "    [OK]   the fixture's <aside> carries the panel's $(printf '%s\n' "$PANEL_TOKENS" | wc -l | tr -d ' ') domox-* class token(s), in order"
else
  echo "    [FAIL] the sidebar render fixture has drifted from the panel markup — its <aside> must be a"
  echo "           copy of the panel's, because it is what the geometry assertions are measured against."
  echo
  echo "      $PANEL  (the source of truth):"
  printf '%s\n' "$PANEL_TOKENS" | sed 's/^/        /'
  echo
  echo "      $FIXTURE  (the fixture's hand copy):"
  printf '%s\n' "$FIXTURE_TOKENS" | sed 's/^/        /'
  echo
  echo "    Edit the fixture's <aside> in $FIXTURE to match.  It may keep its own NON-project"
  echo "    tokens (nav-item, dropdown-menu, …) — those are ignored — but a domox-* class may not be"
  echo "    invented, renamed, dropped or reordered: a stale copy asserts the geometry of a page the app"
  echo "    never renders, which is the failure this check exists to catch."
  STATUS=1
fi

# --- 2. every `top-menu-<Slug>` rule must name a row the fixture carries ------------------------------
# Set equality, both directions, because the two failures are different bugs: a rule with no row is a
# DEAD RULE (the Prototyping bug — `top-menu-Other` matched nothing), and a row with no rule is a menu
# entry that silently has NO icon.  The fixture is the row side because it is the only offline copy of
# what the live viewer emits; the render check then proves each of those rows really draws its glyph.
CSS_SLUGS=$(css_menu_slugs "$CSS")
FIXTURE_SLUGS=$(fixture_menu_slugs "$FIXTURE")
DEAD=$(comm -23 <(printf '%s\n' "$CSS_SLUGS") <(printf '%s\n' "$FIXTURE_SLUGS"))
ICONLESS=$(comm -13 <(printf '%s\n' "$CSS_SLUGS") <(printf '%s\n' "$FIXTURE_SLUGS"))

if [ -z "$CSS_SLUGS" ]; then
  echo "    [FAIL] no `.domox-sidebar-nav li:has(> ul.top-menu-…) > .nav-link::before { content: … }` rule"
  echo "           found in $CSS — did rule 5's shape change?  Fix this check's extractor to match."
  STATUS=1
elif [ -z "$FIXTURE_SLUGS" ]; then
  echo "    [FAIL] no `dropdown-menu top-menu-<Slug>` row found in $FIXTURE — the fixture is the row side"
  echo "           of this comparison; without it every rule reads as dead."
  STATUS=1
elif [ -z "$DEAD" ] && [ -z "$ICONLESS" ]; then
  echo "    [OK]   $CSS's $(printf '%s\n' "$CSS_SLUGS" | wc -l | tr -d ' ') menu-slug rule(s) name exactly the rows the fixture carries"
else
  echo "    [FAIL] the stylesheet's menu-slug rules and the fixture's rows disagree — one side is stale:"
  [ -z "$DEAD" ] || { echo
    echo "      in $CSS but on no fixture row (a DEAD RULE — nothing asks for it, so it styles nothing):"
    printf '%s\n' "$DEAD" | sed 's/^/        top-menu-/'; }
  [ -z "$ICONLESS" ] || { echo
    echo "      a fixture row with no rule (the row would have NO icon):"
    printf '%s\n' "$ICONLESS" | sed 's/^/        top-menu-/'; }
  echo
  echo "    A rule keyed on a slug the app never emits is invisible to every other check: the codepoint"
  echo "    exists in the font, and no row asks for it.  Fix the slug in $CSS, or add the row to the"
  echo "    fixture's <aside> in $FIXTURE if the app really does emit it (check the running viewer)."
  STATUS=1
fi

# --- 3. the fixture's FOOTER <nav> must be a copy of Causeway's FooterPanel ---------------------------
# Rule 2d of domox.css keys on the footer's `navbar` / `fixed-bottom` classes.  The fixture carries a hand
# copy of Causeway's FooterPanel.html; a framework change that renamed or dropped `fixed-bottom` would
# leave the fixture asserting rule 2d's geometry against markup the app no longer renders.  Causeway is a
# local-only checkout, so this half SKIPS (never fails) when it is absent.
CAUSEWAY="${DOMOX_CAUSEWAY:-/home/jrade/projects/causeway}"
FOOTER_PANEL="$CAUSEWAY/viewers/wicket/ui/src/main/java/org/apache/causeway/viewer/wicket/ui/components/footer/FooterPanel.html"

if [ ! -f "$FOOTER_PANEL" ]; then
  echo "    [SKIP] Causeway's FooterPanel.html not found at $FOOTER_PANEL —"
  echo "           set DOMOX_CAUSEWAY to the Causeway checkout to compare the fixture's footer markup."
else
  FOOTER_SRC=$(footer_nav_classes "$FOOTER_PANEL")
  FOOTER_FIX=$(footer_nav_classes "$FIXTURE")
  if [ -z "$FOOTER_SRC" ]; then
    echo "    [FAIL] no 'class=\"…fixed-bottom…\"' found in $FOOTER_PANEL — did Causeway's FooterPanel"
    echo "           change shape?  Fix this check's extractor to match."
    STATUS=1
  elif [ -z "$FOOTER_FIX" ]; then
    echo "    [FAIL] no 'class=\"…fixed-bottom…\"' found in $FIXTURE — the fixture must carry the footer"
    echo "           the render check measures; without it rule 2d's geometry is asserted against nothing."
    STATUS=1
  elif [ "$FOOTER_SRC" = "$FOOTER_FIX" ]; then
    echo "    [OK]   the fixture's footer <nav> carries Causeway's $(printf '%s\n' "$FOOTER_SRC" | wc -l | tr -d ' ') class token(s)"
  else
    echo "    [FAIL] the fixture's footer <nav> has drifted from Causeway's FooterPanel.html — rule 2d of"
    echo "           domox.css keys on these classes, so a stale copy asserts the geometry of markup the"
    echo "           app no longer renders."
    echo
    echo "      $FOOTER_PANEL  (the source of truth):"
    printf '%s\n' "$FOOTER_SRC" | sed 's/^/        /'
    echo
    echo "      $FIXTURE  (the fixture's hand copy):"
    printf '%s\n' "$FOOTER_FIX" | sed 's/^/        /'
    STATUS=1
  fi
fi

exit $STATUS
