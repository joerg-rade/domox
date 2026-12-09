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
# Instant, Maven-free, no browser: it reads two files.  Part of `check.sh --quick` (so the pre-commit
# hook gets it) and of the CI mirror.
#
# Usage:  bash scripts/check-sidebar-fixture.sh
# Exit:   0 the fixture matches the panel, 1 drifted (or the markup moved), 2 usage error.
set -uo pipefail
cd "$(dirname "$0")/.."

PANEL=domox-webapp/src/main/java/domox/webapp/config/DomoxHeaderPanel.html
FIXTURE=scripts/verify-sidebar-render.sh

for arg in "$@"; do
  case "$arg" in
    # Print the header, whatever length it has grown to: the boundary is the first non-comment line.
    -h|--help) sed -n "2,$(( $(grep -n '^set -uo pipefail' "$0" | cut -d: -f1) - 1 ))p" "$0" \
                 | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "unknown option: $arg (try --help)" >&2; exit 2 ;;
  esac
done

for f in "$PANEL" "$FIXTURE"; do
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

if [ "$PANEL_TOKENS" = "$FIXTURE_TOKENS" ]; then
  echo "    [OK]   the fixture's <aside> carries the panel's $(printf '%s\n' "$PANEL_TOKENS" | wc -l | tr -d ' ') domox-* class token(s), in order"
  exit 0
fi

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
exit 1
