  #!/usr/bin/env python3
"""
Java import guardrail for DoMoX.

Why this exists:
  This repo has **no Java linter at all** — no checkstyle, spotbugs, pmd or error-prone in any pom,
  in `.github/workflows/ci.yml` or in `scripts/check.sh` — and `javac` never reports an unused
  import.  So an edit that stops using a type leaves the import behind, silently and permanently:
  the file still compiles, every test still passes, and the next reader has to work out whether the
  import matters.  That happened while shipping the MCP analysis-patterns skill (an import left
  over after the body was rewritten), and nothing in the pipeline could see it.

  The obvious fix — maven-checkstyle-plugin with a narrow ruleset — was rejected: the plugin is in
  no pom and **not in the local `~/.m2`**, and this repo builds offline, so it would need a network
  fetch before the first check could run.  Every other step in `--quick` is dependency-free
  (`check-mermaid.py`, `check-layout-xml.sh`, `check-doc-drift.sh`), and a guardrail that needs a
  download is one that gets skipped.  This is the same class of cheap, self-contained check.

What it checks (every `*.java` under the three modules' `src/`, build output excluded):
  FAIL  an `import` whose simple name never appears anywhere else in the file

  The test is deliberately **conservative**: the whole file (comments and string literals included)
  is searched for the simple name as a whole word.  A name mentioned only in a comment therefore
  counts as *used*, so a violation is never a false positive — only a false negative.  That is the
  right direction for a guardrail that fails a build.

  Deliberately NOT checked:
    * **Kotlin** (`*.kt`, e.g. `UmlLayoutIntegrityTest.kt`) — kotlinc reports unused imports itself,
      and its import grammar differs.
    * **Wildcard imports** (`import java.util.*;`) — nothing to test against.
    * **Two imports of the same simple name** — javac already rejects the ambiguous case, and
      reporting it here would be noise.
    * **Duplicated methods, dead locals, etc.** — javac rejects a same-signature duplicate
      (`method x() is already defined`), so there is no gap to fill.

Usage:  python3 scripts/check-java-imports.py [path …]      (default: the three modules' src/)
Exit:   0 clean · 1 violation · 2 nothing scanned
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

DEFAULT_ROOTS = ("domox-domain/src", "domox-adapter/src", "domox-webapp/src")

# `import a.b.C;` / `import static a.b.C.member;`
IMPORT = re.compile(r'^\s*import\s+(?:static\s+)?([\w.]+)\s*;', re.MULTILINE)


def sources(paths):
    """Every .java file under the given roots, skipping build output and VCS metadata."""
    for raw in paths:
        root = ROOT / raw if not Path(raw).is_absolute() else Path(raw)
        if root.is_file():
            if root.suffix == '.java':
                yield root
            continue
        for path in sorted(root.rglob('*.java')):
            if any(part in ('target', 'build', '.git') for part in path.parts):
                continue
            yield path


def unused(path: Path):
    """[(line_number, fqn)] for every import whose simple name is used nowhere else in the file."""
    text = path.read_text(errors='replace')
    imports = list(IMPORT.finditer(text))
    if not imports:
        return []

    # The import lines themselves must not count as a use of the name they introduce.
    body = IMPORT.sub('', text)
    # A simple name imported twice (two different packages, or a duplicate line) is skipped: the
    # first would not compile and the second is javac's business, not this script's.
    names = [fqn.rsplit('.', 1)[-1] for fqn in (m.group(1) for m in imports)]
    ambiguous = {name for name in names if names.count(name) > 1}

    found = []
    for match in imports:
        fqn = match.group(1)
        simple = fqn.rsplit('.', 1)[-1]
        if simple == '*' or simple in ambiguous:
            continue
        if not re.search(r'\b%s\b' % re.escape(simple), body):
            found.append((text[:match.start()].count('\n') + 1, fqn))
    return found


def main(argv):
    paths = argv[1:] or list(DEFAULT_ROOTS)
    files = list(sources(paths))
    if not files:
        print('SKIP: no .java file under %s' % ', '.join(paths))
        return 2

    violations = 0
    for path in files:
        for line, fqn in unused(path):
            violations += 1
            print('FAIL: %s:%d: unused import %s' % (path.relative_to(ROOT), line, fqn))
    if violations:
        print('\n%d unused import(s) in %d file(s) — remove them (javac never reports this).'
              % (violations, len(files)))
        return 1
    print('%d .java file(s): every import is used' % len(files))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
