#!/usr/bin/env bash
#
# DoMoX fast-check bundle (local guardrail).
#
# Usage:
#   bash scripts/check.sh            # all 18 steps: schema drift + archetype consistency + layout XML + script syntax + Java imports + port wiring + dep alignment + mermaid styling + class-icon glyphs + doc drift + sidebar fixture + step-count agreement + enforcer rules + unit tests + five headless-browser renders (UI/sidebar/UML/ontology/standalone-value) + PlantUML diagram renders + webjar + metamodel guardrail
#   bash scripts/check.sh --units    # steps 1–14: everything except the five headless-browser renders, the PlantUML render (needs the Kroki container), the webjar probe (needs a running app) and the Testcontainers boot — the iteration gate
#   bash scripts/check.sh --quick    # the twelve instant, Maven-free steps: schema drift + archetype consistency + layout XML + script syntax + Java imports + port wiring + dep alignment + mermaid styling + class-icon glyphs + doc drift + sidebar fixture + step-count agreement (what the pre-commit hook runs)
#
# This mirrors what CI runs (.github/workflows/ci.yml) but exploits the local dev DB where the
# schema-drift guardrail applies. Steps that cannot run right now (e.g. the domox-db container
# is not up) are skipped with a warning, not failed. Run from anywhere; the script cd's to the
# repo root so mvn reactor paths and the DDL file resolve exactly as documented.
#
# Three steps are LOCAL only, by design: the schema-drift check (it diffs against the live dev DB), the
# doc-drift check (it needs the diff, and CI checks out shallow), and the step-count agreement check (it
# reads .clinerules/commands.md, which CI never sees).  All skip cleanly instead of failing.
set -uo pipefail

# Absolute path to THIS script, captured before the cd below: the step total is derived from the
# script's own `step "…"` call sites (see the step() helper), and a relative $0 would no longer
# resolve once the working directory has moved to the repo root.
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"

cd "$(dirname "$0")/.."   # repo root

FAILED=0
STEP=0
# The total is counted from the script itself, so ADDING A STEP IS ONE EDIT — insert a `step "…"`
# line and nothing else.  Every label used to carry a literal "N/11" (eleven edits to add one step,
# plus the prose in .clinerules/commands.md), which is why the count in the usage block above is the
# only remaining place to update by hand.  (`|| true` because `grep -c` exits 1 on zero matches.)
TOTAL=$(grep -c '^step "' "$SELF" || true)
step() { STEP=$((STEP + 1)); printf '\n===> %d/%d %s\n' "$STEP" "$TOTAL" "$1"; }
ok()   { printf '    [OK]   %s\n' "$1"; }
skip() { printf '    [SKIP] %s\n' "$1"; }
bad()  { printf '    [FAIL] %s\n' "$1"; FAILED=1; }

# --- Java/Maven environment (no .sdkmanrc in this repo; falls back to SDKMAN default JDK) --
# set -u must be lifted while sourcing sdkman-init.sh: it reads env vars that are unbound in a
# bare shell (e.g. SDKMAN_CANDIDATES_API) and would otherwise abort the whole script.
if [ -f "$HOME/.sdkman/bin/sdkman-init.sh" ]; then
  set +u
  # shellcheck disable=SC1091
  . "$HOME/.sdkman/bin/sdkman-init.sh"
  sdk env >/dev/null 2>&1 || true
  set -u
fi

# --- Schema drift (dev-DB guardrail) ------------------------------------------------
step "Schema drift (DDL vs live domox-db)"
if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx domox-db; then
  if bash scripts/check-schema-drift.sh; then ok "no drift"; else bad "drift detected"; fi
else
  skip "container 'domox-db' not running (docker start domox-db) — drift check can't run"
fi

# --- Archetype consistency (DDD model-consistency guardrail, live dev DB) -------------
# A class's DDD archetype is derived from its own shape and an edge's kind from the edge alone, so
# nothing cross-checks them — the model drew a <<Value Object>> as a kind of <<Entity>> and every
# other guardrail stayed green.  The rule lives in ModelConsistency (offline: ModelConsistencyTest);
# this step runs the SAME rule as SQL over the live model.  A dev-DB guardrail like schema drift, so
# it needs no Maven and belongs in --quick; it skips (never fails) when the container is down.
step "Archetype consistency (no material generalization crosses two DDD archetypes)"
ACOUT=$(bash scripts/check-archetype-consistency.sh 2>&1); AC_RC=$?
if [ $AC_RC -eq 0 ]; then
  printf '%s\n' "$ACOUT" | sed 's/^/    /'
  ok "no material generalization crosses two DDD archetypes"
elif [ $AC_RC -eq 2 ]; then
  printf '%s\n' "$ACOUT" | sed 's/^/    /'
  skip "live model not reachable (domox-db not running) — consistency not checked"
else
  printf '%s\n' "$ACOUT" | sed 's/^/    /'
  bad "a material generalization crosses two DDD archetypes (see above)"
fi

# --- Layout-XML structure (instant, Maven-free) --------------------------------------
# Causeway SILENTLY DISCARDS a *.layout.xml that breaks its structural rules and falls back to the
# span-4 default grid — the build stays green and only a buried boot-log ERROR hints at it.  Cheap
# enough to run in --quick too, so a layout mistake is caught at commit time.
step "Layout XML (unreferencedCollections marker, properties inside fieldSets)"
if LO=$(bash scripts/check-layout-xml.sh 2>&1); then
  printf '%s\n' "$LO" | sed 's/^/    /'
  ok "layout XML structure valid"
else
  printf '%s\n' "$LO" | sed 's/^/    /'
  bad "layout XML would be discarded by Causeway (see FAIL lines above)"
fi

# --- Script syntax check (hand-edited .mjs files, and scripts/*.py) ------------------
step "Script syntax check (JS + Python)"
JSOK=0
# Source only: a scratch .mjs under target/ (or in venv/) is build output, not something we maintain.
for f in $(find . \( -name node_modules -o -name target -o -name venv -o -name .git \) -prune -o -name '*.mjs' -print 2>/dev/null); do
  if node --check "$f" 2>/dev/null; then JSOK=$((JSOK+1)); else bad "syntax error in $f"; fi
done
[ $JSOK -gt 0 ] && ok "$JSOK .mjs files pass syntax check" || skip "no .mjs files found"
# scripts/*.py is run by this bundle (pitest-floors.py, uml-diagram-report.py) and by hand (ro.py),
# but no other guardrail ever compiles them — so a syntax error there only surfaced when the script
# was finally invoked, which is exactly when it is least convenient.  py_compile is instant, and
# __pycache__/ is already gitignored.
PYOK=0
for f in scripts/*.py; do
  [ -e "$f" ] || continue
  if python3 -m py_compile "$f" 2>/dev/null; then PYOK=$((PYOK+1)); else bad "syntax error in $f"; fi
done
[ $PYOK -gt 0 ] && ok "$PYOK scripts/*.py files compile" || skip "no scripts/*.py files found"

# --- Java imports (unused imports; instant, Maven-free) --------------------------------
# javac never reports an unused import, and this repo has no Java linter at all, so an edit that
# stops using a type leaves the import behind silently — the file still compiles and every test
# still passes.  That happened while shipping the MCP analysis-patterns skill.  A narrow
# maven-checkstyle-plugin was rejected: it is in no pom and not in the local ~/.m2, and this repo
# builds offline, so the check would need a network fetch before it could run once.  This script is
# dependency-free and deliberately conservative (a name mentioned anywhere else in the file counts
# as used), so it can never fail a build on a false positive.  See scripts/check-java-imports.py.
step "Java imports (no unused import left behind)"
if command -v python3 >/dev/null 2>&1; then
  if IMPOUT=$(python3 scripts/check-java-imports.py 2>&1); then
    printf '%s\n' "$IMPOUT" | sed 's/^/    /'
    ok "every .java import is used"
  else
    printf '%s\n' "$IMPOUT" | sed 's/^/    /'
    bad "unused Java import(s) — see the FAIL lines above"
  fi
else
  skip "python3 not available — the Java import check can't run"
fi

# --- Port wiring (a domain-declared port the domain never calls; instant, Maven-free) -------------
# The hexagonal split makes "wired but unused" easy: a port and its adapter are two edits in two
# modules, and the second one (the domain side calling the port) is the one with no signal — a bean
# nobody injects boots fine, and every other check stays green.  That is how the sfdp LayoutPort
# shipped complete, well-tested and injected nowhere.  Fails when a *Port interface is referenced by
# no production class outside domox.adapter (an implementation is not a use).  See check-port-wiring.py.
step "Port wiring (every domox.port.*Port is used outside the adapter)"
if command -v python3 >/dev/null 2>&1; then
  if PORTOUT=$(python3 scripts/check-port-wiring.py 2>&1); then
    printf '%s\n' "$PORTOUT" | sed 's/^/    /'
    ok "every port is referenced by the domain"
  else
    printf '%s\n' "$PORTOUT" | sed 's/^/    /'
    bad "a port is wired but unused — see the FAIL lines above"
  fi
else
  skip "python3 not available — the port-wiring check can't run"
fi

# --- Dependency alignment (pom vs the Causeway parent chain) -------------------------
step "Dependency alignment (pom vs Causeway parent BOM)"
# The parent chain (causeway-app-starter-parent -> causeway-bom) pins spring-boot.version;
# this pom overrides it, so the two must be kept in step by hand.  Drift mixes releases on the
# classpath and fails at startup, not at build time — see the script header.
if bash scripts/check-dependency-alignment.sh; then
  ok "spring-* / spring-boot versions aligned with the parent chain"
else
  bad "version skew — see the FAIL lines above"
fi

# --- Mermaid guardrail (diagram text legibility; instant, Maven-free) -----------------
# A mermaid node with no `:::class` is drawn with the *renderer's* own fill while the diagram's text
# colour still applies.  In the IntelliJ Cline plugin — whose canvas is the chat's own background,
# transparent SVG over it — that is black text on a black box: the label is invisible and the diagram
# reads as a row of empty rectangles.  Nothing else catches it: the source looks right, and a
# light-themed preview looks right.  Verified 2026-11: theme line alone is NOT enough, the per-node
# `classDef` is what carries the contrast.  See scripts/check-mermaid.py.
step "Mermaid diagrams (theme pin + every node styled)"
if command -v python3 >/dev/null 2>&1; then
  if MERMAIDOUT=$(python3 scripts/check-mermaid.py 2>&1); then
    printf '%s\n' "$MERMAIDOUT" | sed 's/^/    /'
    ok "mermaid blocks carry a theme pin and style every node"
  else
    printf '%s\n' "$MERMAIDOUT" | sed 's/^/    /'
    bad "a mermaid diagram would render with invisible labels (see FAIL lines above)"
  fi
else
  skip "python3 not available — the mermaid guardrail can't run"
fi

# --- ClassIcon glyphs vs the shipped font (instant, Maven-free) ---------------------
# `ClassIcon` stores each icon as a LITERAL codepoint ('\uf508'), hand-read out of the webjar's
# `fontawesome.css`.  Nothing links the two, so a typo'd or stale codepoint compiles, `ClassIconTest`
# (which only checks shape — unique name, PUA range, non-blank meaning) stays green, and the diagram
# draws a TOFU BOX with every other check passing.  `scripts/fa-icons.py` reads the name->codepoint
# map straight out of the bundled webjar and diffs `ClassIcon` against it.  See
# .clinerules/memory-bank/technical/FONTAWESOME.md.
step "ClassIcon glyphs (codepoints match the shipped font)"
if command -v python3 >/dev/null 2>&1; then
  if FAOUT=$(python3 scripts/fa-icons.py --verify 2>&1); then
    printf '%s\n' "$FAOUT" | sed 's/^/    /'
    ok "every ClassIcon codepoint is defined by the shipped font"
  elif [ $? -eq 2 ]; then
    printf '%s\n' "$FAOUT" | sed 's/^/    /'
    skip "no font-awesome webjar in ~/.m2 (build the webapp once) — codepoints not checked"
  else
    printf '%s\n' "$FAOUT" | sed 's/^/    /'
    bad "a ClassIcon codepoint would render as a tofu box (see FAIL lines above)"
  fi
else
  skip "python3 not available — the class-icon guardrail can't run"
fi



# --- Doc drift (a symbol this change retired, still described in the steering docs) ----------------
# `.clinerules/*.md` (top level) is loaded on EVERY turn, so a line describing deleted code is worse than
# a missing line — it steers the next session towards code that is not there.  This happened: commit
# 5b19a2e deleted `DiagramPort#buildPlantUmlDiagram` and `UmlClassDiagram#getPlantUml`, updated
# `.clinerules/memory-bank/technical/D3-DIAGRAM.md`, and left `.clinerules/commands.md` describing them; the stale line
# survived a whole commit and was only found by luck.  Instant and Maven-free, but it needs the diff, so
# it belongs here (and in the pre-commit hook) rather than in CI, whose shallow checkout has no diff to
# inspect.  See the script header for the heuristic and its deliberate limits.
step "Doc drift (a retired symbol still described in .clinerules/ or docs/)"
if DOCOUT=$(bash scripts/check-doc-drift.sh 2>&1); then
  printf '%s\n' "$DOCOUT" | sed 's/^/    /'
  if printf '%s' "$DOCOUT" | grep -q 'SKIP:'; then
    skip "nothing to check in this diff (see above)"
  else
    ok "no retired symbol is still described in the steering docs"
  fi
else
  printf '%s\n' "$DOCOUT" | sed 's/^/    /'
  bad "a retired symbol is still described in the steering docs (see above)"
fi

# --- Sidebar fixture vs the panel it renders (instant, Maven-free) ---------------------------
# `scripts/verify-sidebar-render.sh` loads `DomoxHeaderPanel.html`'s <aside> markup into a headless
# browser from a HAND-COPIED fixture — and a fixture is a second copy, so it drifts.  Nothing
# compared the two: the render probe stayed green while the fixture's classes diverged from the
# panel's (found 2026-12: the fixture carried `primary`/`secondary` on two menu <ul>s the panel never
# emits), which is the worst kind of guardrail failure — the assertion passes, the artefact it is
# about does not.  `scripts/check-sidebar-fixture.sh` extracts the ordered `domox-*` class tokens of
# the panel's real <aside class="domox-sidebar"> and of the fixture's, and fails on an added,
# renamed, dropped or reordered project-namespaced class.  It deliberately compares ONLY `domox-*`
# tokens: the fixture may carry the extra non-project markup it needs to be renderable
# (`nav-item`, `dropdown-menu`, …), but may not invent or rename a project class.  It ALSO compares the
# stylesheet's `top-menu-<Slug>` icon rules against the slugs the fixture's rows carry: a rule keyed on a
# slug NO row carries is a DEAD RULE — that is how `top-menu-Other` hid, because `fa-icons.py --verify`
# proved its codepoint existed in the shipped font while the render check never exercised a row that asked
# for it — and a row with no rule is a menu entry with no icon.  See CAUSEWAY-LAYOUT.md §10 and the `slug`
# entry in memory-bank/technical/GLOSSARY.md.
step "Sidebar fixture (the render fixture's domox-* classes AND menu slugs match the app)"
if SIDEOUT=$(bash scripts/check-sidebar-fixture.sh 2>&1); then
  printf '%s\n' "$SIDEOUT" | sed 's/^/    /'
  if printf '%s' "$SIDEOUT" | grep -q 'SKIP:'; then
    skip "nothing to compare (see above)"
  else
    ok "the render fixture matches the panel's markup, and the stylesheet's menu slugs match its rows"
  fi
else
  printf '%s\n' "$SIDEOUT" | sed 's/^/    /'
  bad "the sidebar render fixture (or the stylesheet's menu-slug rules) has drifted (see above)"
fi

# --- Step-count agreement (the prose that caches check.sh's derived step total) ---------------
# check.sh derives its own total from its `step "…"` call sites, so adding a step is one edit — but the
# prose that STATES the count is hand-cached in seven places (this usage block and the "Quick checks
# after a change" paragraph of .clinerules/commands.md).  A doc that says 15 while the script runs 16 is
# the drift this repo treats as a defect: .clinerules/commands.md is loaded on EVERY turn, so a wrong
# count is a wrong instruction, and nothing else notices.  Instant and Maven-free.  See the script header.
step "Step-count agreement (check.sh's derived total vs the prose)"
if COUNTOUT=$(bash scripts/check-doc-counts.sh 2>&1); then
  printf '%s\n' "$COUNTOUT" | sed 's/^/    /'
  ok "the prose step counts match check.sh's derived total"
else
  printf '%s\n' "$COUNTOUT" | sed 's/^/    /'
  bad "a prose step count is stale (see above)"
fi

# --- Quick mode: every step above is instant and Maven-free, so the pre-commit hook can afford
# them all.  The Maven steps below are what --quick exists to skip.
if [ "${1:-}" = "--quick" ]; then
  echo
  [ $FAILED -eq 0 ] && echo "QUICK CHECK PASSED" || echo "QUICK CHECK FAILED"
  exit $FAILED
fi

# --- Enforcer rules (Maven/JDK version, dependency convergence, banned JUnit 5.x) -----
# Invoked by EXECUTION ID (`@enforce-constraints`), never as a bare `mvn enforcer:enforce`: a bare
# goal invocation ignores the <execution>'s <configuration> and would therefore run with NO rules —
# a guardrail that reports "passed" while checking nothing.  The rules live in the root pom's
# pluginManagement (`enforce-constraints`): requireMavenVersion, requireJavaVersion,
# dependencyConvergence, and the bannedDependencies rule that fails a re-pin of junit-jupiter to
# the 5.x line (a mixed JUnit version once failed at TEST RUNTIME with NoSuchMethodError, and a
# build-cache-restored test entry hid it — see retro-boot4-upgrade-2026-10-14.md candidate 1).
# ~2 s, and it runs BEFORE the unit tests so a version violation is reported as itself rather than
# as a wall of test failures.  Maven-based, so it is outside `--quick` (which stays Maven-free).
step "Enforcer rules (version consistency, convergence, banned JUnit 5.x)"
LOG=/tmp/domox-check-enforcer.log
if mvn -B enforcer:enforce@enforce-constraints >"$LOG" 2>&1; then
  ok "enforcer rules passed"
else
  bad "enforcer violation (log: $LOG — $(grep -m1 'Rule .* failed' "$LOG" | tr -s ' '))"
fi

# --- Unit tests (domox-domain + domox-adapter + domox-webapp unit tests) ------------
step "Unit tests (domain + adapter + webapp unit)"
LOG=/tmp/domox-check-unit.log
# -Dmaven.build.cache.enabled=false: the maven-build-cache extension (.mvn/) restores cached
# surefire executions and skips re-running them; a guardrail script's job is to actually run
# the tests, so the cache must be explicitly disabled here.
if mvn -B -pl domox-domain -am test -Dmaven.build.cache.enabled=false >"$LOG" 2>&1; then
  ok "unit tests passed"
else
  bad "unit tests failed (log: $LOG — last lines: $(tail -5 "$LOG" | tr '\n' ' '))"
fi
# The webapp module's unit tests (domox.webapp.unittests.**) are container-free, so they can run
# in this bundle.  Named by package rather than by class, so a new webapp unit test is picked up
# without editing this script.  (The *integ* tests need Docker and stay out of this bundle.)
LOG=/tmp/domox-check-unit-webapp.log
if mvn -B test -pl domox-webapp -Dtest='domox.webapp.unittests.**' -am \
  -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.build.cache.enabled=false >"$LOG" 2>&1; then
  ok "webapp unit tests passed"
else
  bad "webapp unit tests failed (log: $LOG — last lines: $(tail -5 "$LOG" | tr '\n' ' '))"
fi
# The adapter module's OTHER tests spin up containers (Kroki, CoreNLP), so run the container-free
# packages by PATTERN rather than by class name: `domox.adapter.rdf.**` (the Jena adapter + the UML
# geometry invariants) and `domox.adapter.layout.**` (SfdpLayoutAdapterTest — the one test pinning the
# `-Tplain` parse, which is exactly the bug that made a wrong regex look like a missing binary).
# A pattern picks up a new container-free adapter test without editing this script — the same reason
# the webapp step above names `domox.webapp.unittests.**` rather than its classes.  (LayoutBenchmark
# stays out on purpose: its name does not match surefire's `*Test` default, so it remains opt-in.)
LOG=/tmp/domox-check-unit-rdf.log
if mvn -B test -pl domox-adapter -Dtest='domox.adapter.rdf.**,domox.adapter.layout.**' -am \
  -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.build.cache.enabled=false >"$LOG" 2>&1; then
  ok "RDF + layout adapter tests passed"
else
  bad "RDF + layout adapter tests failed (log: $LOG — last lines: $(tail -5 "$LOG" | tr '\n' ' '))"
fi

# UmlLayoutIntegrityTest dumps every *static* diagram's payload to domox-adapter/target/uml-payloads, and
# ClassDiagramTest dumps the assembled sub-domain *overview* ("packages":true) to
# domox-domain/target/uml-payloads — the one flavour the report otherwise had no sample of.  The Python
# report asserts the SAME geometry (and package-pairing) invariants over both dumps.  Running it here keeps
# the two implementations from drifting apart, and is the offline half of the measurement loop — no instance,
# no database, no endpoint (see .clinerules/memory-bank/technical/D3-DIAGRAM.md).
PAYLOAD_ARG=""
for d in domox-adapter/target/uml-payloads domox-domain/target/uml-payloads; do
  [ -d "$d" ] && PAYLOAD_ARG="$PAYLOAD_ARG --payload $d"
done
if ! command -v python3 >/dev/null 2>&1; then
  skip "python3 not available — the offline payload report can't run"
elif [ -z "$PAYLOAD_ARG" ]; then
  skip "no uml-payloads dump written (the tests above did not run)"
elif python3 scripts/uml-diagram-report.py --check $PAYLOAD_ARG >/tmp/domox-check-uml.log 2>&1; then
  ok "uml-diagram-report.py agrees on the dumped payloads"
else
  bad "uml-diagram-report.py disagrees (log: /tmp/domox-check-uml.log)"
fi

# --- `--units`: the iteration gate — everything except the browser/instance/container steps ----------
# Steps 1–14 (drift, archetype consistency, layout XML, script syntax, Java imports, port wiring,
# dependency alignment, mermaid, class-icon glyphs, doc drift, sidebar fixture, step-count agreement,
# enforcer, unit tests
# + the offline UML payload report) are what a change to the domain or a view model
# needs, and they need no browser, no running instance and no container.  Before this tier existed the only
# cheap option was `--quick` (which skips the tests) and the only thorough one was the full run — five
# headless Chromium renders, a probe against a running app and a Testcontainers boot, ~4 min in all.
if [ "${1:-}" = "--units" ]; then
  echo
  [ $FAILED -eq 0 ] && echo "UNIT CHECK PASSED" || echo "UNIT CHECK FAILED"
  exit $FAILED
fi

# --- Render checks (headless browser) -------------------------------------------------
# ONE step, five renders.  They share a step because they share a requirement (node + a Chromium
# binary) and fail the same way; the derived step total is unchanged by adding another render.
step "Render checks (headless browser)"
# Asserts the user-visible behaviour of the D3 graph column (content actually on screen, popup
# only over the graph column, row height stable) — the class of bug no other check can see.
# Skips (exit 0 + "SKIP:") when node / a Chromium binary / the fixture jars are unavailable.
if UIOUT=$(bash scripts/verify-ui-render.sh 2>&1); then
  printf '%s\n' "$UIOUT" | sed 's/^/    /'
  if printf '%s' "$UIOUT" | grep -q 'SKIP:'; then
    skip "not runnable here (node/chromium/jars missing — see above)"
  else
    ok "table-cell graph rendering as expected"
  fi
else
  printf '%s\n' "$UIOUT" | sed 's/^/    /'
  bad "UI render check failed"
fi

# The persistent left sidebar is the one piece of chrome whose correctness lives entirely in the
# ASSEMBLED page: nothing is wrong with the markup, and nothing is wrong with the CSS, if the page
# container overflows, the container keeps an offset with no sidebar to its left, or the primary
# menu's sub-menu is clipped by the sidebar's own `overflow-y`.  Asserts the geometry, and that the
# offsets vanish with the sidebar.  Same skip behaviour.
if SBAROUT=$(bash scripts/verify-sidebar-render.sh 2>&1); then
  printf '%s\n' "$SBAROUT" | sed 's/^/    /'
  if printf '%s' "$SBAROUT" | grep -q 'SKIP:'; then
    skip "not runnable here (node/chromium/bootstrap webjar missing — see above)"
  else
    ok "sidebar geometry and page offset as expected"
  fi
else
  printf '%s\n' "$SBAROUT" | sed 's/^/    /'
  bad "sidebar render check failed"
fi

# The static UML payload has its own renderer branch in d3-integration.mjs, so it needs its own
# assertion that the boxes, the arrow markers and the legend are actually drawn.  Same skip behaviour.
if UMLOUT=$(bash scripts/verify-uml-render.sh 2>&1); then
  printf '%s\n' "$UMLOUT" | sed 's/^/    /'
  if printf '%s' "$UMLOUT" | grep -q 'SKIP:'; then
    skip "not runnable here (node/chromium/d3 webjar missing — see above)"
  else
    ok "static UML rendering as expected"
  fi
else
  printf '%s\n' "$UMLOUT" | sed 's/^/    /'
  bad "UML render check failed"
fi

# The force-layout ontology diagram is the other renderer branch: its node label carries the source
# reference ontology on a fourth line, which no other check can see being drawn.  Same skip behaviour.
if ONTOUT=$(bash scripts/verify-ontology-render.sh 2>&1); then
  printf '%s\n' "$ONTOUT" | sed 's/^/    /'
  if printf '%s' "$ONTOUT" | grep -q 'SKIP:'; then
    skip "not runnable here (node/chromium/d3 webjar missing — see above)"
  else
    ok "ontology node labels render as expected"
  fi
else
  printf '%s\n' "$ONTOUT" | sed 's/^/    /'
  bad "ontology render check failed"
fi

# A multi-line String ACTION RESULT (the Java source `generateJavaCode` returns) is shown through the
# COMPACT label fragment, where the browser's default `white-space: normal` collapses every newline —
# the value was verified correct on the wire and still displayed as one line.  Asserts the rendered
# line boxes.
if SVOUT=$(bash scripts/verify-standalone-value-render.sh 2>&1); then
  printf '%s\n' "$SVOUT" | sed 's/^/    /'
  if printf '%s' "$SVOUT" | grep -q 'SKIP:'; then
    skip "not runnable here (node/chromium missing — see above)"
  else
    ok "multi-line action results keep their line breaks"
  fi
else
  printf '%s\n' "$SVOUT" | sed 's/^/    /'
  bad "standalone value render check failed"
fi

# --- PlantUML diagrams (a committed .png that no longer matches its source) -------------------------
# The `.puml` sources under docs/application/ are rendered to PNG by hand, so a source edit with no
# re-render is invisible: git shows the .puml changed and the .png unchanged, and nothing fails — c4_code.png
# sat about two and a half months behind its source that way, and the C4 component diagram was left stale
# by the very edit that produced it.  Renders every committed pair through the project's Kroki and
# byte-compares; Kroki's PlantUML render is deterministic (verified: two renders of one source are
# byte-identical), so the failure names the pair and says which of the two causes it is — the canvas moved
# (the source changed) or only the pixels did (a Kroki image upgrade, where the remedy is to re-render and
# review the image).  Skips cleanly when the Kroki container is not up, like the browser step above.
step "PlantUML diagrams (every committed .png matches its .puml)"
if PUMLOUT=$(bash scripts/render-puml.sh docs/application --check 2>&1); then
  printf '%s\n' "$PUMLOUT" | sed 's/^/    /'
  if printf '%s' "$PUMLOUT" | grep -q 'SKIP:'; then
    skip "not runnable here (Kroki not reachable — see above)"
  elif printf '%s' "$PUMLOUT" | grep -q '\[WARN\]'; then
    skip "a pair could not be judged (non-deterministic render — see the WARN above)"
  else
    ok "every committed .puml/.png pair is up to date"
  fi
else
  printf '%s\n' "$PUMLOUT" | sed 's/^/    /'
  bad "a committed diagram .png is stale (re-render: bash scripts/render-puml.sh docs/application)"
fi

# --- Webjar resource check (dev-instance guardrail) ---------------------------------
step "Webjar resources served correctly (not through Wicket)"
if curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/webjars/pdfjs-dist/5.4.624/build/pdf.min.mjs 2>/dev/null | grep -q 200; then
  ok "webjar resource accessible at /webjars/... (not /wicket/wicket/...)"
else
  bad "webjar resource not accessible — double-wicket URL regression? (app must be running on :8080)"
fi

# --- Metamodel guardrail (boot-time DomainModelValidator veto) ----------------------
step "Metamodel guardrail (ValidateDomainModelIntegTest)"
# This test boots a Spring context, but NOT against the dev instance or the dev database: it is a
# @SpringBootTest with the default MOCK web environment and gets its own throwaway Testcontainers
# Postgres (see ApplicationIntegTestAbstract).  So a dev instance owning :8080 does NOT contend with
# it — this step used to skip on that port check and therefore never actually ran on a workstation
# (verified 2026-11: it passes in ~10 s with a dev instance serving :8080).  The only real
# requirement is a working Docker daemon, for Testcontainers.
if docker info >/dev/null 2>&1; then
  LOG=/tmp/domox-check-meta.log
  # Cache disabled for the same reason as the layout-XML step: -Dtest values are NOT part of the build-cache
  # key, so a cached entry from a different -Dtest run would restore and silently skip the
  # metamodel veto entirely.
  if mvn -B test -pl domox-webapp -Dtest=ValidateDomainModelIntegTest -am \
    -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.build.cache.enabled=false >"$LOG" 2>&1; then
    ok "metamodel guardrail passed"
  else
    bad "metamodel guardrail failed (log: $LOG)"
  fi
else
  skip "docker daemon unavailable — Testcontainers can't start the test database"
fi

echo
[ $FAILED -eq 0 ] && echo "ALL CHECKS PASSED" || echo "FAILURES DETECTED — see logs above"
exit $FAILED