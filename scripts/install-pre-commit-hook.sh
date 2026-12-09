#!/usr/bin/env bash
# Install the pre-commit hook that runs `scripts/check.sh --quick` before each commit.
# Run this once per clone:  bash scripts/install-pre-commit-hook.sh
#
# Scope note — the hook is intentionally CHEAP: every instant, Maven-free step of the bundle — schema
# drift vs the dev DB, archetype consistency, layout-XML structure, the .mjs / scripts/*.py syntax check,
# the unused-Java-import check, the port-wiring check, the pom dependency-alignment check, the mermaid
# styling check, the class-icon glyph check, the doc-drift check (a symbol this change retires but the
# steering docs still describe), the sidebar-fixture check (the render fixture's `domox-*` classes still
# match the header panel's markup) and the step-count agreement check (check.sh's derived total vs the prose
# that caches it).  The full guardrail (unit tests + UI/UML/ontology render + webjar + metamodel veto)
# runs in CI (.github/workflows/ci.yml) and on demand:
#   bash scripts/check.sh            # full check (all 17 steps, ~4 min)
#   bash scripts/check.sh --units    # steps 1–14: the iteration gate — no browser, instance or container
#   bash scripts/check.sh --quick    # the twelve instant steps (what the hook runs)

HOOK_DIR="$(cd "$(dirname "$0")/.." && pwd)/.git/hooks"
HOOK_FILE="$HOOK_DIR/pre-commit"

mkdir -p "$HOOK_DIR"

cat > "$HOOK_FILE" << 'HOOK'
#!/usr/bin/env bash
# Pre-commit hook — cheap guardrails: schema drift + archetype consistency + layout-XML structure +
# .mjs/.py syntax + unused Java imports + port wiring + dependency alignment + mermaid styling +
# class-icon glyphs + doc drift + sidebar fixture + step-count agreement. Installed by
# scripts/install-pre-commit-hook.sh.
# The full check (unit tests + UI render + metamodel veto) runs in CI and on demand via:
#   bash scripts/check.sh            # everything
#   bash scripts/check.sh --units    # everything except the browser/instance/container steps
cd "$(dirname "$0")/../.."   # repo root
exec bash scripts/check.sh --quick
HOOK

chmod +x "$HOOK_FILE"
echo "✅ Pre-commit hook installed at $HOOK_FILE (the twelve instant steps; full check: bash scripts/check.sh)"
