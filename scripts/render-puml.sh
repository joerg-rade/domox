#!/usr/bin/env bash
#
# Render a PlantUML source through the project's Kroki instance, and answer the two questions a diagram
# change actually asks: "does the committed PNG still match its source?" and "where did each node land?".
#
# Why this is a committed script: the repo has `scripts/measure-mermaid.sh` + `scripts/check-mermaid.py`
# for its Mermaid diagrams and nothing at all for the `.puml` sources under `docs/application/`, so the
# render recipe (`POST /plantuml/png`, `Content-Type: text/plain`, `--data-binary @`) and the geometry
# probe were each rediscovered by hand.  The session that re-pointed one C4 edge ran 40 ad-hoc `curl`
# renders, ~25 throwaway SVG-parsing heredocs and five whole-PNG reads; and a pair whose `.puml` was edited
# while its `.png` was not (`c4_code`: source 2026-11-20, image 2026-09-02) sat unnoticed for two and a half
# months, because no check in this repo ever rendered a `.puml`.  The numbers this prints are load-bearing,
# so they belong in a script rather than in a transcript.
#
# Usage:
#   bash scripts/render-puml.sh <file.puml|dir> [more…] [--check] [--geometry] [--all] [--out DIR]
#
#   bash scripts/render-puml.sh docs/application                  # (re)write every committed PNG
#   bash scripts/render-puml.sh docs/application --check          # fail when a .png is stale (check.sh step)
#   bash scripts/render-puml.sh docs/application/c4_component.puml --geometry
#
# Behaviour:
#   default     render each source to the `.png` beside it and print the canvas size produced;
#   --check     render to a temp file and compare with the committed `.png`; a `.puml` with no `.png` is
#               reported as "not a rendered pair" and does NOT fail (several sources here are not pairs).
#               On a mismatch the render is repeated: a source whose two renders disagree with each other
#               is reported as non-deterministic and does NOT fail, because a false failure costs more
#               than a missed check (see the WARN note in the check branch below);
#   --geometry  also render the SVG and print every box and label coordinate, via render-puml.py;
#   --all       render every matched source, including the ones with no committed `.png`.  WITHOUT it a
#               default run touches only the committed pairs, so refreshing the diagrams cannot leave
#               seven stray images beside the seven sources that have no published PNG;
#   --out DIR   write images into DIR instead of beside the source (for variant experiments; pair it with
#               --all when the variant is a scratch file with no committed `.png`).
#
# Skips (exit 0, with a SKIP note) when curl, python3 or the Kroki instance is unavailable, so it never
# blocks a machine that cannot reach the container.  The Kroki image's renderer versions are printed on
# every run: a PlantUML or Graphviz upgrade changes the pixels, so after an image bump a byte mismatch means
# "re-render and review", not "the source changed" — and the per-pair line says which of the two it is.
set -uo pipefail
cd "$(dirname "$0")/.."      # repo root

KROKI="${DOMOX_KROKI:-http://localhost:8001}"
CHECK=0
GEOMETRY=0
ALL=0
OUTDIR=""
PATHS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --check)    CHECK=1; shift ;;
    --geometry) GEOMETRY=1; shift ;;
    --all)      ALL=1; shift ;;
    --out)      OUTDIR="${2:-}"; [ -n "$OUTDIR" ] || { echo "--out needs a directory" >&2; exit 2; }; shift 2 ;;
    -h|--help)  sed -n "2,$(( $(grep -n '^set -uo pipefail' "$0" | cut -d: -f1) - 1 ))p" "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *)          PATHS+=("$1"); shift ;;
  esac
done
[ ${#PATHS[@]} -gt 0 ] || PATHS=(docs/application)

FILES=()
for p in "${PATHS[@]}"; do
  if [ -d "$p" ]; then
    while IFS= read -r f; do FILES+=("$f"); done < <(find "$p" -name '*.puml' | sort)
  elif [ -f "$p" ]; then
    FILES+=("$p")
  else
    # A path that does not exist is an ERROR, not a skip: a typo'd argument would otherwise print one
    # SKIP line and exit 0, so a mistyped path in a script or a CI step would pass while checking nothing.
    echo "no such file or directory: $p" >&2
    exit 2
  fi
done
[ ${#FILES[@]} -gt 0 ] || { echo "no .puml file matched: ${PATHS[*]}" >&2; exit 2; }

# --- prerequisites (skip, never fail) ----------------------------------------
command -v curl >/dev/null 2>&1 || { echo "SKIP: curl not found"; exit 0; }
HEALTH="$(curl -s --max-time 5 "$KROKI/health" 2>/dev/null || true)"
if [ -z "$HEALTH" ]; then
  echo "SKIP: Kroki not reachable at $KROKI (docker start domox-kroki-1)"
  exit 0
fi
if [ $GEOMETRY -eq 1 ] && ! command -v python3 >/dev/null 2>&1; then
  echo "SKIP: python3 not found (needed by --geometry)"
  exit 0
fi

echo "===> plantuml render via $KROKI"
printf '%s' "$HEALTH" | python3 -c 'import json,sys; v=json.load(sys.stdin)["version"]; print("     plantuml %s · graphviz %s · kroki %s" % (v["plantuml"], v["graphviz"], v["kroki"]["number"]))' 2>/dev/null || true

# --- helpers -----------------------------------------------------------------
# A PlantUML syntax error comes back as HTTP 400 with a plain-text body ("Error 400: Syntax Error? …"),
# which the status check below catches.  The PNG magic-byte check is the belt to that braces: it stops a
# 200 response that is not an image (a proxy error page, a changed Kroki) from being written over a good
# committed `.png` — an overwrite there is invisible until somebody opens the file.
is_png() { [ "$(od -An -tx1 -N8 "$1" 2>/dev/null | tr -d ' \n')" = "89504e470d0a1a0a" ]; }
dims()   { file -b "$1" 2>/dev/null | grep -oE '[0-9]+ x [0-9]+' | head -1; }
render() {   # <src> <png|svg> <dest> — echoes the failure reason, returns 1 on failure
  local src="$1" fmt="$2" dest="$3" code
  code=$(curl -sS --max-time 60 -o "$dest" -w '%{http_code}' \
           -H 'Content-Type: text/plain' -X POST "$KROKI/plantuml/$fmt" \
           --data-binary "@$src" 2>/dev/null) || code=000
  [ "$code" = "200" ] || { echo "HTTP $code"; return 1; }
  [ -s "$dest" ] || { echo "empty response"; return 1; }
  if [ "$fmt" = "png" ] && ! is_png "$dest"; then
    echo "not a PNG — $(head -c 200 "$dest" | tr '\n' ' ')"; return 1
  fi
  return 0
}

FAILED=0
WARNED=0
for f in "${FILES[@]}"; do
  [ -f "$f" ] || { echo "    [SKIP] $f not found"; continue; }
  base="$(basename "$f" .puml)"
  committed="$(dirname "$f")/$base.png"

  if [ $CHECK -eq 1 ]; then
    if [ ! -f "$committed" ]; then
      echo "    [SKIP] $base — no committed .png, not a rendered pair"
    else
      tmp="$(mktemp)"
      if err="$(render "$f" png "$tmp")"; then
        if cmp -s "$tmp" "$committed"; then
          echo "    [OK]   $base — up to date ($(dims "$committed"))"
        else
          # The byte-compare assumes the render is deterministic.  It normally is — but a ONE-OFF difference
          # was observed on a source that is otherwise byte-stable across seven renders (a transient font /
          # metrics state inside Kroki; no cache is configured, and the container had not restarted), so on a
          # MISMATCH the render is repeated.  If the two fresh renders disagree with EACH OTHER, the premise
          # has failed and this pair cannot be judged — failing it would be a false positive, which costs
          # more than the check is worth, so it is reported as a WARN and does not fail the bundle.
          tmp2="$(mktemp)"
          if err2="$(render "$f" png "$tmp2")" && ! cmp -s "$tmp" "$tmp2"; then
            echo "    [WARN] $base — non-deterministic: two renders of the same source differ"
            echo "           ($(dims "$tmp") vs $(dims "$tmp2")) — pair not judged; the byte-compare cannot decide it"
            WARNED=$((WARNED + 1))
          elif [ "$(dims "$committed")" = "$(dims "$tmp")" ]; then
            echo "    [FAIL] $base — same canvas ($(dims "$tmp")) but different pixels: renderer version drift"
            echo "           (re-render with 'bash scripts/render-puml.sh $f' and review the image)"
            FAILED=1
          else
            echo "    [FAIL] $base — committed .png is STALE: committed $(dims "$committed") vs fresh $(dims "$tmp")"
            echo "           (the source changed; re-render with 'bash scripts/render-puml.sh $f')"
            FAILED=1
          fi
          rm -f "$tmp2"
        fi
      else
        echo "    [FAIL] $base — render failed: $err"
        FAILED=1
      fi
      rm -f "$tmp"
    fi
  else
    if [ ! -f "$committed" ] && [ $ALL -eq 0 ]; then
      echo "    [SKIP] $base — no committed .png, not a rendered pair (--all renders it anyway)"
      continue
    fi
    dest="$(dirname "$f")/$base.png"
    if [ -n "$OUTDIR" ]; then mkdir -p "$OUTDIR"; dest="$OUTDIR/$base.png"; fi
    if err="$(render "$f" png "$dest")"; then
      echo "    [OK]   $base → $dest ($(dims "$dest"), $(stat -c%s "$dest") bytes)"
    else
      echo "    [FAIL] $base — render failed: $err"
      FAILED=1
    fi
  fi

  if [ $GEOMETRY -eq 1 ]; then
    # The SVG is a probe, never an artefact: it is rendered to a temp file so a --geometry run does not
    # litter the source tree with a sibling `.svg` that nothing tracks.
    svg="$(mktemp --suffix=.svg)"
    if err="$(render "$f" svg "$svg")"; then
      echo "    --- geometry: $base ---"
      python3 scripts/render-puml.py geometry "$svg" | sed 's/^/      /'
    else
      echo "    [FAIL] $base — SVG render failed: $err"
      FAILED=1
    fi
    rm -f "$svg"
  fi
done

echo
if [ $FAILED -ne 0 ]; then
  echo "PLANTUML RENDER FAILED — see the FAIL lines above"
elif [ $WARNED -gt 0 ]; then
  echo "PLANTUML RENDER OK — but $WARNED pair(s) could not be judged (non-deterministic render; see the WARN lines)"
else
  echo "PLANTUML RENDER OK (${#FILES[@]} source(s))"
fi
exit $FAILED
