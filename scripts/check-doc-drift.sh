#!/usr/bin/env bash
#
# Doc-drift guardrail: a symbol this change RETIRED from a file, still described by the steering docs.
#
# Why: `.clinerules/*.md` (top level) is loaded on EVERY turn, so a line describing deleted code is worse
# than a missing line — it steers the next session towards code that is not there.  Verified: commit
# 5b19a2e deleted `DiagramPort#buildPlantUmlDiagram`, `DiagramBuilder#buildPlantUmlDiagram`,
# `UmlClassDiagram#getPlantUml` and its `@PdfJsViewer Blob` property, and updated
# `.clinerules/memory-bank/technical/D3-DIAGRAM.md` — but left `.clinerules/commands.md` describing "the `plantUml` member …
# and the Kroki-rendered PDF".  The stale line survived a whole commit and was found only by luck, when
# the next session happened to read that region of the file.
#
# The heuristic, and why each step is there:
#   1. the diff under test — default `git diff -U0 HEAD` (working tree + index: what a pre-commit hook
#      sees); `--range A..B` for a commit or a range;
#   2. keep the removed lines that look like a DECLARATION (`private`/`class`/`fun`/`val`/…).  A javadoc
#      continuation line has no keyword, and that is what keeps this quiet: on 5b19a2e the removed javadoc
#      contributed `PdfJsConfig.initialScale`, `PdfJsViewerPanel.css`, `.pdfPanel`, `multiLine` — five
#      false positives and no true positive.  (`-U0` carries no context lines, so "this line is inside a
#      comment block" cannot be detected any other way.)
#   3. keep the identifiers of >= 6 characters that have an uppercase letter after position 0 —
#      `plantUml` and `buildPlantUmlDiagram` qualify; prose (`diagram`, `responsible`) and single-word
#      class names (`Diagram`) cannot;
#   4. report a name only where a doc line names it AND the file it was removed from — the class it
#      belonged to (`UmlClassDiagram.java` → `UmlClassDiagram`).  That co-occurrence is the signal, and
#      it is what makes the check usable: without it, every name a diff happens to remove from one file
#      is reported wherever any doc mentions it (`AssociationType` removed from a test file is reported
#      against 20 doc lines that are all still true).  A global "absent from src/" test is the other
#      extreme and too strong — `plantUml` survived as a local variable in another file, so the real
#      case slipped through it (verified: with that test the historical commit reported nothing).
#   5. …and not where the line says the thing is gone (`gone`, `removed`, `deleted`, `retired`,
#      `no longer`, `any more`, `used to`, …) — which is how a doc that names a retired symbol ON
#      PURPOSE passes.  Verified: .clinerules/memory-bank/technical/D3-DIAGRAM.md's "`DiagramPort#buildPlantUmlDiagram` … are all gone"
#      is not reported, while commands.md's stale "`plantUml` member … Kroki-rendered PDF" is.
#   6. a SECOND candidate shape, for the drift the symbol path above is structurally blind to: a
#      KEBAB-CASE token (`[a-z][a-z0-9]*(-[a-z0-9]+)+`, >= 6 characters) removed from an HTML `class=`/
#      `id=` attribute or a CSS selector — `'*.html'` and `'*.css'` are in the diff globs for it.
#      Steps 2-4 cannot see it: a kebab token has no uppercase letter and no declaration keyword, and it
#      is removed from markup, not from a `.java`/`.kt` file.  Verified: commit 6e57aa1 retired
#      `<nav class="domox-topbar …">`, and the five CAUSEWAY-LAYOUT.md lines describing the old "two
#      roots" were found BY HAND — this check ran over exactly that commit and reported clean, because
#      `domox-topbar` never entered the candidate set.  This shape DELIBERATELY drops step 4's same-line
#      owner test: the stale lines sat in a paragraph naming `DomoxHeaderPanel` two paragraphs earlier,
#      so requiring co-occurrence would have hidden precisely the case it exists for.
#      It adds ONE requirement the general shape does not have: the token must carry this project's CSS
#      namespace, `domox-`.  Without it the shape reports a FALSE POSITIVE on that very commit —
#      `container-fluid`, a Bootstrap class, was genuinely removed from `DomoxHeaderPanel.html` (a real
#      `<div class="container-fluid">` wrapper), while the two doc lines naming it describe Causeway's own
#      `<div id="container" class="page container-fluid">` in `PageAbstract.html` — an element this repo
#      does not own and cannot retire.  A framework's class is not this project's contract, so the shape
#      is scoped to the tokens the project mints; every custom class and id here is `domox-`-prefixed
#      (`.domox-sidebar`, `.domox-sidebar-nav`, `#domoxSidebar`), which is what makes the prefix a
#      faithful filter rather than a guess.
#
# Limits, on purpose: a retired name shorter than 6 characters, or with no internal capital (`diagram`,
# `PDF`), is not checked — grepping for those drowns the check.  A doc that describes a retired member
# WITHOUT naming its class is not reported; nor is a symbol moved between files.  The kebab shape is
# narrower still: a token is reported only from a line where it sits in a `class=`/`id=` attribute or a
# CSS selector, only when the file it was removed from no longer carries it at all, and only when the
# token carries the `domox-` namespace — so a retired class from a framework the docs merely describe
# (`container-fluid`, `navbar-brand`) is out of scope.  All of these
# are why this is a hint to look, not a proof of correctness.
#
# It is a LOCAL guardrail (pre-commit hook, `check.sh`), not a CI one: it needs history to diff against,
# and CI checks out shallow — there the diff is empty and the check skips, like the schema-drift check.
#
# Usage:  bash scripts/check-doc-drift.sh [--range A..B]
# Exit:   0 clean (or nothing to check), 1 drift found, 2 usage error.
set -uo pipefail
cd "$(dirname "$0")/.."

RANGE="HEAD"
while [ $# -gt 0 ]; do
  case "$1" in
    --range) RANGE="$2"; shift 2 ;;
    # Print the header, whatever length it has grown to: the boundary is the first non-comment line, so
    # this cannot itself become a cached number that drifts (it was `sed -n '2,51p'` once).
    -h|--help) sed -n "2,$(( $(grep -n '^set -uo pipefail' "$0" | cut -d: -f1) - 1 ))p" "$0" \
                 | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "unknown option: $1 (try --help)" >&2; exit 2 ;;
  esac
done

if ! git rev-parse --git-dir >/dev/null 2>&1; then
  echo "    [SKIP] not a git work tree — nothing to diff"
  exit 0
fi

# `*.html` and `*.css` are diffed for the KEBAB-CASE shape (step 6): a retired HTML class/id or CSS
# selector is a UI contract the steering docs describe, and neither lives in a `.java`/`.kt` file.
DIFF="$(git diff -U0 "$RANGE" -- '*.java' '*.kt' '*.xml' '*.properties' '*.mjs' '*.html' '*.css' 2>/dev/null)" || {
  echo "    [SKIP] cannot diff '$RANGE' (unknown revision?)"
  exit 0
}
if [ -z "$DIFF" ]; then
  echo "    [SKIP] no code change in '$RANGE'"
  exit 0
fi

# "file<TAB>removed line", one pair per removed line, with NO shape filter yet — both candidate shapes
# below read this same set, so a new shape is a filter, not another pass over the diff.  A deleted file
# has `+++ /dev/null`, so its path is taken from the `--- a/…` line that precedes it — otherwise its
# removed lines would be attributed to the previous file, and the owner name in the report would be wrong.
ALLREMOVED="$(printf '%s\n' "$DIFF" | awk '
    /^--- a\//         { old = substr($0, 7); next }
    /^\+\+\+ b\//      { f = substr($0, 7); next }
    /^\+\+\+ \/dev\/null/ { f = old; next }
    /^-/               { if (f != "") print f "\t" substr($0, 2) }')"
if [ -z "$ALLREMOVED" ]; then
  echo "    [SKIP] no removed line in '$RANGE' — nothing to check"
  exit 0
fi

# --- shape 1: a retired declared member or type ------------------------------------------------------
# The declaration filter keeps only a MEMBER or TYPE declaration: a visibility keyword
# (`public`/`private`/`protected`) or a Kotlin/Java type or property
# (`class`/`interface`/`enum`/`record`/`fun`/`val`/`var`/`def`).  A local statement
# (`final String plantUml = …(domainModel, …)`) is deliberately excluded — its `domainModel` is a
# parameter name that still exists and that the docs legitimately use, and it was the loudest false
# positive of the first version of this check.
DECL='(^|[^A-Za-z0-9_])(class|interface|enum|record|public|protected|private|fun|val|var|def)[^A-Za-z0-9_]'
PAIRS="$(printf '%s\n' "$ALLREMOVED" | grep -E "$DECL" || true)"

TMP="$(mktemp)"
KTMP="$(mktemp)"
trap 'rm -f "$TMP" "$KTMP"' EXIT
: > "$TMP"
while IFS=$'\t' read -r file line; do
  [ -n "$file" ] || continue
  # The name the line DECLARES — not every identifier on it.  Everything from the parameter list, the
  # initialiser, the body or the terminator is cut off, and what remains yields the declared name: after
  # the keyword for a type/Kotlin declaration (`class UmlClassDiagram …`, `fun buildPlantUmlDiagram(`,
  # `val plantUml =`), the last identifier otherwise (`private String plantUml`, `public Blob getDiagram`).
  # This is what keeps a *parameter* out of the candidate set: on `public PumlCode downloadPlantUml(…,
  # String subDomainName)` the declared name is `downloadPlantUml`, which still exists — not
  # `subDomainName`, which is a live parameter the docs rightly name.
  head="${line%%(*}"; head="${head%%;*}"; head="${head%%=*}"; head="${head%%\{*}"
  if printf '%s' "$head" | grep -qE '(^|[^A-Za-z0-9_])(class|interface|enum|record|fun|val|var|def)[[:space:]]'; then
    name="$(printf '%s' "$head" \
      | sed -E 's/.*(^|[^A-Za-z0-9_])(class|interface|enum|record|fun|val|var|def)[[:space:]]+([A-Za-z_][A-Za-z0-9_]*).*/\3/')"
  else
    name="$(printf '%s' "$head" | grep -oE '[A-Za-z_][A-Za-z0-9_]*' | tail -1)"
  fi
  # symbol-shaped: >= 6 characters, and an uppercase letter after position 0
  case "$name" in ??????*) ;; *) continue ;; esac
  printf '%s' "$name" | grep -qE '^.[^A-Z]*[A-Z]' || continue
  # retired = the file it was declared in no longer contains the name at all
  if [ -f "$file" ] && grep -qwF -- "$name" "$file"; then continue; fi
  printf '%s\t%s\n' "$name" "$file" >> "$TMP"
done <<< "$PAIRS"

CANDIDATES="$(sort -u "$TMP")"

# A doc line that names a retired symbol in order to say it is gone is not drift.
GONE='gone|removed|removes|deleted|retired|no longer|any more|used to|not a property|was dropped'
HITS=0
REPORT=""
while IFS=$'\t' read -r name file; do
  [ -n "$name" ] || continue
  # The class the name belonged to: the file's stem, without the extension or a layout suffix.
  OWNER="$(basename "$file" | cut -d. -f1)"
  FOUND="$(grep -rnwF --include='*.md' -e "$name" .clinerules docs 2>/dev/null \
    | grep -Fw -- "$OWNER" | grep -viE "$GONE" || true)"
  if [ -n "$FOUND" ]; then
    HITS=$((HITS + 1))
    REPORT="$REPORT
  '$name' — retired from $file, but these doc lines still name it next to its class '$OWNER':
$(printf '%s\n' "$FOUND" | sed 's/^/    /')"
  fi
done <<< "$CANDIDATES"

# --- shape 2: a retired kebab-case token (an HTML class/id, or a CSS selector) ------------------------
# `domox-topbar` is the verified case: shape 1 cannot see it — no uppercase letter, no declaration
# keyword, and it lived in `DomoxHeaderPanel.html`, which was not diffed at all — so a UI change that
# retires a CSS class can leave the steering docs describing markup that no longer exists.
# THREE filters keep the candidate set honest: the token must carry the project's `domox-` namespace
# (see the header: without it the Bootstrap class `container-fluid` is reported against doc lines that
# describe Causeway's own container), it must sit in a `class=`/`id=` attribute or a CSS
# selector on the line it was removed from (so prose, a Java identifier and a package name are all out),
# and the file it left must no longer carry it at all.  `-` is a word character here, so the boundary
# classes exclude it — otherwise `domox-sidebar` would match inside `domox-sidebar-nav`.
KEBAB='[a-z][a-z0-9]*(-[a-z0-9]+)+'
B='[^A-Za-z0-9_-]'
NS='domox-'
: > "$KTMP"
while IFS=$'\t' read -r file line; do
  [ -n "$file" ] || continue
  for tok in $(printf '%s' "$line" | grep -oE "$KEBAB" || true); do
    case "$tok" in ??????*) ;; *) continue ;; esac
    case "$tok" in "$NS"*) ;; *) continue ;; esac
    if ! printf '%s' "$line" | grep -qE "(class|id)=[^>]*(^|${B})${tok}(${B}|$)" \
       && ! printf '%s' "$line" | grep -qE "(^|${B})[.#]${tok}(${B}|$)"; then
      continue
    fi
    if [ -f "$file" ] && grep -qE "(^|${B})${tok}(${B}|$)" "$file"; then continue; fi
    printf '%s\t%s\n' "$tok" "$file" >> "$KTMP"
  done
done <<< "$ALLREMOVED"
KTOKENS="$(sort -u "$KTMP")"

KHITS=0
KREPORT=""
while IFS=$'\t' read -r tok file; do
  [ -n "$tok" ] || continue
  FOUND="$(grep -rnE --include='*.md' "(^|${B})${tok}(${B}|$)" .clinerules docs 2>/dev/null \
    | grep -viE "$GONE" || true)"
  if [ -n "$FOUND" ]; then
    KHITS=$((KHITS + 1))
    KREPORT="$KREPORT
  '$tok' — retired from $file, but these doc lines still name it:
$(printf '%s\n' "$FOUND" | sed 's/^/    /')"
  fi
done <<< "$KTOKENS"

if [ "$HITS" -gt 0 ]; then
  echo "    [FAIL] $HITS retired symbol(s) still described in .clinerules/ or docs/:"
  printf '%s\n' "$REPORT"
fi
if [ "$KHITS" -gt 0 ]; then
  echo "    [FAIL] $KHITS retired kebab-case token(s) (a CSS class/id) still described in .clinerules/ or docs/:"
  printf '%s\n' "$KREPORT"
fi
if [ "$HITS" -gt 0 ] || [ "$KHITS" -gt 0 ]; then
  echo "    Fix the doc line — or add the word that says the thing is gone.  A steering doc is loaded"
  echo "    on every turn, so a stale line is a wrong instruction, not a cosmetic defect."
  exit 1
fi

echo "    [OK]   $(printf '%s\n' "$CANDIDATES" | grep -c . || true) retired symbol(s) and $(printf '%s\n' "$KTOKENS" | grep -c . || true) retired kebab token(s) — none is still described in the steering docs"
exit 0
