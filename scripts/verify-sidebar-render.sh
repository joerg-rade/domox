#!/usr/bin/env bash
#
# Headless-render guardrail for the persistent left navigation sidebar (DomoxHeaderPanel).
#
# Why this exists:
#   The sidebar is the one piece of the UI whose correctness lives ENTIRELY in the assembled page.
#   Nothing in `DomoxHeaderPanel.java` is wrong if the sidebar floats over the content, if the page
#   container overflows the viewport, or if the primary menu's sub-menu is clipped — the markup and
#   the CSS each look right, and the fault is in how they meet.  The unit tests
#   (DomoxHeaderPanelTest / DomoxHeaderPanelFactoryTest) pin the Wicket side; this pins the rest.
#
#   Concretely, three things are asserted and each of them is a real failure mode:
#     1. the header really is ONE root — an <aside> that is a <body> child placed BEFORE #container,
#        with the brand and the three menus stacked inside it — and the container FOLLOWS it: the
#        `~` sibling offset rule rests on that, and a wrapper added "for tidiness" would break it
#        silently;
#     2. the offsets are exact and the page does not overflow (`#container` needs `width: auto`,
#        because `.container-fluid`'s `width: 100%` plus a left margin runs past the body);
#     3. the primary menu's sub-menu renders correctly in BOTH sidebar states — a Bootstrap dropdown
#        left absolutely positioned is clipped by the sidebar's own `overflow-y: auto` and squeezed
#        into the sidebar's width, so it is forced OUT with `position: fixed`: a readable popup over
#        the page, in the wide sidebar AND in the collapsed rail (never an in-place list).  It is
#        opened through the real Bootstrap bundle, so the inline styles Popper writes are on the
#        element exactly as on the page (a stylesheet rule cannot beat those without !important).
#   Plus the counterpart: with the <aside> absent (the error page / `causeway.no.header` path) the
#   offsets must vanish with it — there is no rule of their own to fall out of step.
#
# What it does:
#   Builds a fixture with the REAL page chrome — the DOM shape of PageAbstract.html's header
#   placeholder plus DomoxHeaderPanel.html's single root, the REAL static/css/domox.css, and
#   Bootstrap from the webjar (its CSS *and* its JS bundle) — then drives it in headless Chromium
#   over the DevTools protocol and asserts the measurements (see verify-sidebar-render.mjs).
#
# Usage:
#   bash scripts/verify-sidebar-render.sh
#
#   Configurable via env vars:
#     DOMOX_M2    local Maven repository (default: ~/.m2/repository)
#     DOMOX_CSS   stylesheet under test (default: domox-webapp/.../static/css/domox.css)
#                 — overridable so this check can be NEGATIVE-tested with a deliberately broken copy
#                 (it must then FAIL, not pass).
#
# Skips (exit 0, with a SKIP note) when node, a Chromium/Chrome binary or the Bootstrap webjar is
# missing, so it never blocks a machine that cannot run a browser.  It needs no jars beyond the
# webjar, no running instance and no database.
#
# NOTE (why the fixture lives under target/): the Chromium snap cannot read /tmp (private tmp
# namespace), so the fixture must sit somewhere under the repo.  `mvn clean` removes it.
set -uo pipefail
cd "$(dirname "$0")/.."      # repo root

M2="${DOMOX_M2:-$HOME/.m2/repository}"
CSS="${DOMOX_CSS:-domox-webapp/src/main/resources/static/css/domox.css}"
# Per-run (`$$`): two concurrent runs of this check used to share this dir and clobber each other's
# fixture and chrome-profile.  Still under target/ (the Chromium snap cannot read /tmp) and removed
# by `mvn clean`.
DIR="domox-webapp/target/verify-sidebar.$$"

# --- prerequisites (skip, never fail) ----------------------------------------

NODE="$(command -v node || true)"
[ -n "$NODE" ] || { echo "SKIP: node not found (needed to drive the browser)"; exit 0; }

BROWSER=""
for c in chromium chromium-browser google-chrome google-chrome-stable /snap/bin/chromium; do
  if command -v "$c" >/dev/null 2>&1; then BROWSER="$(command -v "$c")"; break; fi
done
[ -n "$BROWSER" ] || { echo "SKIP: no chromium/chrome binary found"; exit 0; }

[ -f "$CSS" ] || { echo "ERROR: $CSS not found (run from the repo root)"; exit 2; }

# NOTE: the -sources / -tests / -javadoc classifiers must be excluded — `sort -V | tail -1`
# otherwise picks one of those (they sort after the plain jar) and the fixture would silently lose
# Bootstrap, i.e. the very framework rules the sidebar offsets have to coexist with.
BS_JAR="$(ls -1 "$M2"/org/webjars/bootstrap/*/bootstrap-*.jar 2>/dev/null | grep -vE '(-sources|-tests|-javadoc)\.jar$' | sort -V | tail -1)"
if [ -z "$BS_JAR" ]; then
  echo "SKIP: the Bootstrap webjar is not in $M2 (run 'mvn -q validate' once)"
  exit 0
fi

# --- the probe's own syntax, BEFORE a browser is booted ----------------------
# The probe keeps its measurement code in a TEMPLATE LITERAL, so a backtick inside a JS comment
# there terminates the string — and without this the only symptom is Chromium's cryptic
# "SyntaxError: Unexpected token" from the page console, after a browser has already started.  One
# `node --check` names the file and the line first.  (check.sh step 4 runs the same check on every
# .mjs; this puts it where the edit happens, so a bad probe cannot read as a render failure.)
PROBE=scripts/verify-sidebar-render.mjs
[ -f "$PROBE" ] || { echo "ERROR: $PROBE not found (run from the repo root)"; exit 2; }
"$NODE" --check "$PROBE" \
  || { echo "ERROR: $PROBE has a syntax error — a backtick inside the MEASURE template literal is the usual cause"; exit 2; }

# --- fixture -----------------------------------------------------------------

rm -rf "$DIR"; mkdir -p "$DIR"
cp "$CSS" "$DIR/domox.css"
unzip -p "$BS_JAR" 'META-INF/resources/webjars/bootstrap/*/css/bootstrap.css' > "$DIR/bootstrap.css"
unzip -p "$BS_JAR" 'META-INF/resources/webjars/bootstrap/*/js/bootstrap.bundle.min.js' > "$DIR/bootstrap.bundle.min.js"

# The sidebar's menu icons are Font Awesome glyphs, so the fixture has to load the font the viewer
# itself loads (PageAbstract → FontAwesomeCssReferenceWkt → the webjar's css/all.min.css).  Without it
# a `::before` still COMPUTES to the right content/family — the icon rules would pass every
# computed-style assertion while every glyph on the page was a tofu box, which is the exact failure
# this check exists to catch.  Optional: when the webjar is absent the link is not emitted and
# verify-sidebar-render.mjs reports the font as unchecked rather than failing.
FA_CSS=""
FA_JAR="$(ls -1 "$M2"/org/webjars/font-awesome/*/font-awesome-*.jar 2>/dev/null | grep -vE '(-sources|-tests|-javadoc)\.jar$' | sort -V | tail -1)"
if [ -n "$FA_JAR" ]; then
  # all.min.css reaches its fonts as `../webfonts/<file>`, so the two keep that relative layout here
  mkdir -p "$DIR/fa/css" "$DIR/fa/webfonts"
  unzip -p "$FA_JAR" 'META-INF/resources/webjars/font-awesome/*/css/all.min.css' > "$DIR/fa/css/all.min.css"
  unzip -p "$FA_JAR" 'META-INF/resources/webjars/font-awesome/*/webfonts/fa-solid-900.woff2' \
      > "$DIR/fa/webfonts/fa-solid-900.woff2"
  FA_CSS=1
fi

cat > "$DIR/fixture.html" <<'HTML'
<!DOCTYPE html><html><head><meta charset="utf-8"><title>sidebar render</title>
<link rel="stylesheet" href="bootstrap.css">
<link rel="stylesheet" href="domox.css">
HTML
# Font Awesome, only when its webjar was unpacked above — it is what the sidebar's menu icons are
# drawn with (the viewer loads the same stylesheet on every page), so its absence would make every
# glyph a tofu box that the computed-style assertions alone cannot see.
[ -z "$FA_CSS" ] || echo '<link rel="stylesheet" href="fa/css/all.min.css">' >> "$DIR/fixture.html"
cat >> "$DIR/fixture.html" <<'HTML'
</head><body>
<!--
  Faithfulness note.  The two things reproduced here are the ones the sidebar's geometry depends on:

  * the DOM SHAPE of PageAbstract.html's header placeholder — a <body> child placed BEFORE
    <div id="container" class="page container-fluid"> — holding DomoxHeaderPanel.html's ONE root: an
    <aside> with the whole header (brand, primary menu, secondary menu, user menu) stacked inside it.
    The <aside> comes FIRST and the container FOLLOWS: the `.domox-sidebar ~ #container` offset rule
    depends on that document order.  There is no top navbar.

  * the REAL static/css/domox.css and the REAL Bootstrap — the CSS *and* the JS bundle, because the
    sub-menu assertion is about the inline styles Bootstrap's dropdown (Popper) writes.

  * the <aside> below is a HAND COPY of DomoxHeaderPanel.html's own root, because the menu bars are
    built in Java and there is no page to fetch.  It must stay a copy: `scripts/check-sidebar-fixture.sh`
    (a `check.sh` and CI step) compares the ordered `domox-*` class tokens of the two <aside> blocks and
    fails on an invented, renamed, dropped or reordered one.  The tokens it ignores are the ones the
    app's CSS never selects on — so the fixture no longer marks the first two menu <ul>s `primary` /
    `secondary`, which the panel never emits; the `tertiary` on the user menu IS kept, because the
    panel's own markup carries it.

  * the `top-menu-<Slug>` classes on the dropdown sub-menus are the slugs the LIVE app emits (read off
    the running viewer), and they are what the sidebar's FontAwesome icon rules key on — see rule 5 of
    domox.css.  They are the fixture's own, not the panel's markup: Wicket builds them in
    ServiceActionsPanel, so the `domox-*` token comparison ignores them — but the SECOND half of
    check-sidebar-fixture.sh compares this list against the stylesheet's `top-menu-<Slug>` rules and fails
    on either a rule with no row (a DEAD RULE — that is what `top-menu-Other` was) or a row with no rule
    (a menu entry with no icon).  So this list must be COMPLETE: one row per primary-menu entry, each
    label spelled as the app's own menu name, whose spaces the app normalises into the slug's hyphens.
    `top-menu-Prototyping` is here because it is the slug the stylesheet used to MISS: it carried a rule
    for `top-menu-Other` instead, a slug the app emits only when an action is left unassigned to a menu —
    dead in DoMoX, where every action is assigned — so the Prototyping row had no icon at all.  The row
    with no sub-menu (the plain "Diagrams" link) is the control that no icon is invented for it.

  * the collapse / expand toggle in the brand row is a <label> + checkbox copy of the panel's, because
    the collapsed (icon-only) rail is asserted by TICKING that checkbox and re-measuring — i.e. by the
    same DOM change a user's click makes.  The state is pure markup + CSS (`:has(input:checked)`, rule 6
    of domox.css), so nothing here needs a script: if it were script-driven, this offline fixture could
    not drive it at all.

  Deliberately NOT included: the viewer's own bootstrap-overrides-all-v2.css (its one relevant rule
  is `#container { padding: 0 }`, which cannot move an x position) and its simple-sidebar.css
  (`body { overflow-x: hidden }` would MASK the overflow this check exists to catch — the container's
  right edge is asserted directly instead).
-->
<aside class="domox-sidebar" id="domoxSidebar">
  <div class="domox-sidebar-brand">
    <a class="navbar-brand" href="#">DoMoX</a>
    <label class="domox-sidebar-toggle" title="Collapse or expand the sidebar">
      <input type="checkbox" class="domox-sidebar-toggle-input"
        aria-label="Collapse or expand the sidebar" />
      <i class="fa fa-fw fa-angles-left" aria-hidden="true"></i>
    </label>
  </div>

  <nav class="domox-sidebar-nav-wrap" role="navigation">
    <ul class="domox-sidebar-nav">
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-corpora"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Corpora</span></a>
        <ul class="dropdown-menu top-menu-Corpora" role="menu" aria-labelledby="menu-corpora">
          <li><a class="dropdown-item" href="#">Corpus</a></li>
          <li><a class="dropdown-item" href="#">Candidates</a></li>
          <li><a class="dropdown-item" href="#">Domain models</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-ontology-diagrams"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Ontology Diagrams</span></a>
        <ul class="dropdown-menu top-menu-Ontology-Diagrams" role="menu" aria-labelledby="menu-ontology-diagrams">
          <li><a class="dropdown-item" href="#">Open UML diagram</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-sub-domains"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Sub Domains</span></a>
        <ul class="dropdown-menu top-menu-Sub-Domains" role="menu" aria-labelledby="menu-sub-domains">
          <li><a class="dropdown-item" href="#">Sub-domains</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-documents"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Documents</span></a>
        <ul class="dropdown-menu top-menu-Documents" role="menu" aria-labelledby="menu-documents">
          <li><a class="dropdown-item" href="#">Documents</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-rule-matches"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Rule Matches</span></a>
        <ul class="dropdown-menu top-menu-Rule-Matches" role="menu" aria-labelledby="menu-rule-matches">
          <li><a class="dropdown-item" href="#">Rule matches</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-corpus-ingestion"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Corpus Ingestion</span></a>
        <ul class="dropdown-menu top-menu-Corpus-Ingestion" role="menu" aria-labelledby="menu-corpus-ingestion">
          <li><a class="dropdown-item" href="#">Corpus Ingestion</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-model-synthesis"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Model Synthesis</span></a>
        <ul class="dropdown-menu top-menu-Model-Synthesis" role="menu" aria-labelledby="menu-model-synthesis">
          <li><a class="dropdown-item" href="#">Model Synthesis</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-sentences"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Sentences</span></a>
        <ul class="dropdown-menu top-menu-Sentences" role="menu" aria-labelledby="menu-sentences">
          <li><a class="dropdown-item" href="#">Sentences</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-domain-models"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Domain Models</span></a>
        <ul class="dropdown-menu top-menu-Domain-Models" role="menu" aria-labelledby="menu-domain-models">
          <li><a class="dropdown-item" href="#">Domain Models</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-reviews"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Reviews</span></a>
        <ul class="dropdown-menu top-menu-Reviews" role="menu" aria-labelledby="menu-reviews">
          <li><a class="dropdown-item" href="#">Reviews</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-typed-dependencies"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Typed Dependencies</span></a>
        <ul class="dropdown-menu top-menu-Typed-Dependencies" role="menu" aria-labelledby="menu-typed-dependencies">
          <li><a class="dropdown-item" href="#">Typed Dependencies</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-candidates"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Candidates</span></a>
        <ul class="dropdown-menu top-menu-Candidates" role="menu" aria-labelledby="menu-candidates">
          <li><a class="dropdown-item" href="#">Candidates</a></li>
        </ul>
      </li>
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="menu-prototyping"
           role="button" data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span>Prototyping</span></a>
        <ul class="dropdown-menu top-menu-Prototyping" role="menu" aria-labelledby="menu-prototyping">
          <li><a class="dropdown-item" href="#">Fixture Scripts</a></li>
        </ul>
      </li>
      <li class="list-separator"></li>
      <li class="list-section-label"><span class="sectionLabel">Analysis</span></li>
      <li class="nav-item"><a class="nav-link" href="#"><span>Diagrams</span></a></li>
    </ul>
  </nav>

  <nav class="domox-sidebar-nav-wrap" role="navigation">
    <ul class="domox-sidebar-nav">
      <li class="nav-item"><a class="nav-link" href="#"><span>About</span></a></li>
    </ul>
  </nav>

  <nav class="domox-sidebar-nav-wrap domox-sidebar-user" role="navigation">
    <ul class="domox-sidebar-nav tertiary">
      <!-- The panel renders this row's icon INSIDE a <span> (DomoxHeaderPanel.html:
           <span wicket:id="userIcon"><i class="fa fa-fw fa-user"></i></span>), and `addUserName` shows that
           span only when the user has NO avatar — so with no avatar configured this span IS the row's only
           icon, and it is the shape rule 6's label-hiding must not swallow.  Copied here in that form (no
           avatar), because that is the case a bare `> span` broke: the rail drew a blank user row. -->
      <li class="nav-item dropdown">
        <a href="#" class="nav-link dropdown-toggle" id="tertiaryDropdownMenuLink" role="button"
           data-bs-toggle="dropdown" aria-haspopup="true" aria-expanded="false"><span><i
             class="fa fa-fw fa-user"></i></span><span class="userName">sven</span><span
             class="caret"></span></a>
        <ul class="dropdown-menu" role="menu" aria-labelledby="tertiaryDropdownMenuLink">
          <li><a class="dropdown-item" href="#">About</a></li>
          <li><a class="dropdown-item" href="#">Switch theme</a></li>
          <li><a class="dropdown-item" href="#">Sign out</a></li>
        </ul>
      </li>
    </ul>
  </nav>
</aside>

<div id="container" class="page container-fluid">
  <div id="body"><div id="wrapper" class="toggled">
    <div id="page-content-wrapper"><div class="container-fluid"><div class="row"><div class="col-lg-12">
      <h1>Pet</h1><p>A page body, so the container has real content to be laid out around.</p>
    </div></div></div></div>
  </div></div>

  <!--
    Causeway's FooterPanel — copied from FooterPanel.html, and placed where PageAbstract.html puts it:
    INSIDE #container (its `footer` placeholder is a child of the `#container` div, not a body-level
    sibling).  This is the element the sidebar's `~ #container` offset could NOT reach: the navbar is
    `fixed-bottom`, i.e. `position: fixed`, so it is positioned against the VIEWPORT and #container's
    own margin-left never moved it.  It therefore spanned the whole viewport and — sitting above the
    sidebar — painted over the user menu pinned to the sidebar's foot.  Rule 2d of domox.css restates
    the offset as `left` on this box; the render check asserts the bar's left edge lands on the
    sidebar's right edge in BOTH states and that the two boxes do not intersect.  Only the classes
    the CSS keys on (`navbar`, `fixed-bottom`) matter here; the inner chrome is Causeway's.
  -->
  <footer>
    <nav class="navbar navbar-expand-md fixed-bottom navbar-light bg-light" role="navigation">
      <div class="container-fluid">
        <div class="navbar-footer">
          <button class="navbar-toggler" type="button" data-bs-toggle="collapse"
            data-bs-target="#navbar-collapse-footer" aria-expanded="false" aria-label="Toggle navigation">
            <span class="navbar-toggler-icon"></span>
          </button>
        </div>
        <div class="collapse navbar-collapse navbar-wrap" id="navbar-collapse-footer">
          <form class="navbar-nav form-inline"><span></span></form>
          <ul class="navbar-nav mr-auto"></ul>
          <span class="navbar-text"><span class="powered-by">Credits:</span></span>
          <ul class="navbar-nav">
            <li class="nav-item"><a class="nav-link" tabindex="-1" href="#"><span class="creditName">Causeway</span></a></li>
            <li class="nav-item"><a id="aboutLink" class="nav-link" tabindex="-1" href="#"><span class="aboutMessage">About</span></a></li>
          </ul>
        </div>
      </div>
    </nav>
  </footer>
</div>

<script src="bootstrap.bundle.min.js"></script>
</body></html>
HTML

# --- run ---------------------------------------------------------------------

# A VIEWPORT TALL ENOUGH FOR THE MENU.  The fixture carries all 13 primary-menu rows the app emits — some
# 780px of sidebar — and the sidebar is `overflow-y: auto` with the user menu pinned to its foot
# (`margin-top: auto`).  On a short viewport the user block legitimately sits below the fold, so the
# "pinned to its foot" assertion would fail for a reason that is not a layout bug.  1200px is a desktop
# height, and the assertion then tests what it claims.
UDD="$PWD/$DIR/chrome-profile"
"$BROWSER" --headless=new --no-sandbox --disable-gpu --window-size=1400,1200 \
  --remote-debugging-port=0 \
  --user-data-dir="$UDD" "file://$PWD/$DIR/fixture.html" > "$DIR/browser.log" 2>&1 &
BROWSER_PID=$!
trap 'kill $BROWSER_PID 2>/dev/null' EXIT

PORT=""
for _ in $(seq 1 40); do
  if [ -s "$UDD/DevToolsActivePort" ]; then PORT="$(head -1 "$UDD/DevToolsActivePort")"; break; fi
  sleep 0.25
done
if [ -z "$PORT" ]; then
  echo "SKIP: headless browser did not expose a debugging port (see $DIR/browser.log)"
  exit 0
fi

echo "===> sidebar render check (headless $(basename "$BROWSER"), CDP port $PORT)"
"$NODE" scripts/verify-sidebar-render.mjs "$PORT"
STATUS=$?
kill $BROWSER_PID 2>/dev/null
exit $STATUS
