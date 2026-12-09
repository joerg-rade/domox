#!/usr/bin/env bash
#
# Step-count drift guardrail: the step total `scripts/check.sh` DERIVES from its own `step "…"` call
# sites, versus the numbers hand-written in prose.
#
# Why: check.sh counts its own steps (`TOTAL=$(grep -c '^step "' "$SELF")`), so adding a step is one
# edit — but the *prose* that states the count is NOT derived.  It is hand-cached in three files:
#   scripts/check.sh                    (the usage block, and the `--units` tier comment)
#   .clinerules/commands.md             (the "Quick checks after a change" paragraph — loaded EVERY turn)
#   scripts/install-pre-commit-hook.sh  (its own usage block, and the hook text it writes)
# Verified when this check was added: install-pre-commit-hook.sh still said "14 steps" / "steps 1-11" /
# "the nine instant steps" while check.sh derived 15 — three stale numbers in one file, and nothing
# noticed, because a wrong count reads exactly like a right one.
#
# What it checks — three SHAPES, in each file, failing on both a stale value and a missing claim:
#   1. `all <N> steps`         N must equal the derived total;
#   2. `steps 1-<N>`           N must equal the last step of the `--units` tier (the count before that
#                              tier's early exit); a hyphen or an en dash both count;
#   3. `the <word> instant`    the word must match the `--quick` tier's last step — "the nine instant
#                              steps" and "the eleven instant, Maven-free steps" both match.
# Matching is CASE-INSENSITIVE and dash-tolerant, because check.sh itself wrote "Steps 1–12": a
# capitalised, en-dashed variant the first version of this check walked straight past.  A claim's SHAPE
# is scanned with `grep -oiE`, so a second copy carrying an old number is caught too — which is the
# point, since the same literal is cached in more than one place.
#
# Out of scope on purpose: (a) the step NAMES in the prose lists — only the numbers drift in a way nobody
# notices; (b) `docs/` — a plan document recording "all 12 steps — pass" states what was true on the day
# it ran, and rewriting history to satisfy a guardrail is worse than leaving it.
#
# Local guardrail (pre-commit hook, `check.sh`), not a CI one — it needs no history, only the three files.
#
# Usage:  bash scripts/check-doc-counts.sh
# Exit:   0 counts agree, 1 drift found, 2 usage error.
set -uo pipefail
cd "$(dirname "$0")/.."

for arg in "$@"; do
  case "$arg" in
    # Print the header, whatever length it has grown to: the boundary is the first non-comment line, so
    # this cannot itself become a cached number that drifts.
    -h|--help) sed -n "2,$(( $(grep -n '^set -uo pipefail' "$0" | cut -d: -f1) - 1 ))p" "$0" \
                 | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "unknown option: $arg (try --help)" >&2; exit 2 ;;
  esac
done

SELF=scripts/check.sh
FILES=(
  scripts/check.sh
  .clinerules/commands.md
  scripts/install-pre-commit-hook.sh
)
for f in "${FILES[@]}"; do
  [ -f "$f" ] || { echo "    [SKIP] $f not found — nothing to compare"; exit 0; }
done

# The derived total, and each tier's last step: the `step "` lines that precede that tier's early exit.
# The early-exit line is found by its own test, so a reordered or re-labelled step cannot shift the
# number silently — if either marker is missing the check skips rather than guessing.
TOTAL=$(grep -c '^step "' "$SELF" || true)
UNITS_AT=$(grep -n '"${1:-}" = "--units"' "$SELF" | head -1 | cut -d: -f1)
QUICK_AT=$(grep -n '"${1:-}" = "--quick"' "$SELF" | head -1 | cut -d: -f1)
[ -n "$UNITS_AT" ] || { echo "    [SKIP] no --units early exit found in $SELF"; exit 0; }
[ -n "$QUICK_AT" ] || { echo "    [SKIP] no --quick early exit found in $SELF"; exit 0; }
UNITS=$(awk -v m="$UNITS_AT" '/^step "/{n++} NR==m{print n; exit}' "$SELF")
QUICK=$(awk -v m="$QUICK_AT" '/^step "/{n++} NR==m{print n; exit}' "$SELF")

# The `--quick` count is written as a WORD in the prose, so map the number to it (the range that a
# step total can plausibly occupy; anything else makes the third check skip instead of false-failing).
case "$QUICK" in
  6)  QUICK_WORD=six ;;      7)  QUICK_WORD=seven ;;   8)  QUICK_WORD=eight ;;
  9)  QUICK_WORD=nine ;;     10) QUICK_WORD=ten ;;     11) QUICK_WORD=eleven ;;
  12) QUICK_WORD=twelve ;;   13) QUICK_WORD=thirteen ;; 14) QUICK_WORD=fourteen ;;
  15) QUICK_WORD=fifteen ;;  16) QUICK_WORD=sixteen ;;
  *)  QUICK_WORD="" ;;
esac

FAILED=0
# $1 shape regex   $2 expected regex   $3 expected display   $4 description
# Case-insensitive throughout: check.sh wrote "Steps 1–12", and a case-sensitive scan reported nothing.
check_shape() {
  local found stale
  found=$(grep -hoiE "$1" "${FILES[@]}" || true)
  if [ -z "$found" ]; then
    echo "    [FAIL] $4: no claim matching /$1/ in any of: ${FILES[*]}"
    FAILED=1; return
  fi
  stale=$(printf '%s\n' "$found" | grep -viE -- "$2" || true)
  if [ -n "$stale" ]; then
    echo "    [FAIL] $4: expected '$3', but the prose still says:"
    printf '%s\n' "$stale" | sort -u | sed 's/^/      /'
    FAILED=1
  else
    echo "    [OK]   $4: $3"
  fi
}

check_shape 'all [0-9]+ steps'   "all $TOTAL steps" \
            "all $TOTAL steps"   "total step count"
check_shape 'steps 1[-–][0-9]+'  "steps 1[-–]$UNITS" \
            "steps 1–$UNITS (--units)"  "--units tier last step"
if [ -n "$QUICK_WORD" ]; then
  check_shape 'the [a-z]+ instant'  "the $QUICK_WORD instant" \
              "the $QUICK_WORD instant (--quick)"  "--quick tier last step"
else
  echo "    [SKIP] --quick ends at step $QUICK — no word mapping for that count"
fi

if [ "$FAILED" -ne 0 ]; then
  echo "    Fix the number in the prose: $SELF derives its total from its own 'step \"…\"' call sites, so"
  echo "    the derived value is the truth.  The sites are $SELF (usage block and the --units comment),"
  echo "    .clinerules/commands.md (the 'Quick checks after a change' paragraph) and"
  echo "    scripts/install-pre-commit-hook.sh (its usage block and the hook text it writes)."
  exit 1
fi

echo "    [OK]   $SELF derives $TOTAL steps; --units ends at $UNITS, --quick at $QUICK"
exit 0
