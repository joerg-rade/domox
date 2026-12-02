#!/usr/bin/env python3
"""
Port-wiring guardrail for DoMoX.

Why this exists:
  The hexagonal split declares each port interface in `domox-domain` and implements it in
  `domox-adapter`.  A port and its adapter are two edits in two modules, and the *second* one — the
  domain side that calls the port — is the one with no signal: a bean nobody injects boots fine, the
  adapter's own test passes, and `HexagonalPortWiringIntegTest` only proves the bean *resolves* (it
  autowires the port and asserts `isInstanceOf`).  No compiler flags an unused `@Component`.

  That is exactly how the sfdp `LayoutPort` shipped complete, well-tested and **injected nowhere**
  while every one of `scripts/check.sh`'s checks stayed green — the failure the retro recorded as
  *"The SFDP adapter is complete and well-written.  It's just not wired in."*

  This is the missing signal, and it is deterministic and offline, mirroring `check-java-imports.py`.

What it checks (every `*Port.java` under `domox-domain/src/main/java/domox/port/`):
  FAIL  a port whose simple name appears in no production `src/main` file of `domox-domain` or
        `domox-webapp` (the declaring file itself does not count, and neither does any test)

  The test is deliberately **conservative**, like `check-java-imports.py`: the whole file is searched
  for the simple name as a whole word, so a mention in a comment or an `import` counts as a use.  A
  violation is therefore never a false positive — only a false negative, which is the right direction
  for a guardrail that fails a build.

Deliberately NOT checked:
  * **Kotlin** — the rule is about the *domain* calling the port, and the domain is Java; kotlinc
    reports its own unused imports.
  * **The adapter side** — an adapter *implementing* a port is not a *use* of it (that is the whole
    point), so `domox.adapter` is excluded from the search on purpose.
  * **A port named only by another port** — it would count as used here; rare enough not to complicate
    the check.

Self-test (both directions, no committed fixture):
  A deliberately-unwired port cannot live in the repo — that is exactly what this check fails the
  build on.  To prove the negative path, copy this script into a throwaway tree holding one used and
  one unused port and run it there (expect exit 1 naming the unused one); the positive path is proven
  on every run against the real tree (expect exit 0):
    T=/tmp/portwiring-neg
    mkdir -p "$T/scripts" "$T/domox-domain/src/main/java/domox/port" "$T/domox-domain/src/main/java/domox/svc" "$T/domox-webapp/src/main/java/domox/webapp"
    cp scripts/check-port-wiring.py "$T/scripts/"
    printf 'package domox.port;\\npublic interface LayoutPort {}\\n'      > "$T/domox-domain/src/main/java/domox/port/LayoutPort.java"
    printf 'package domox.port;\\npublic interface NeverWiredPort {}\\n' > "$T/domox-domain/src/main/java/domox/port/NeverWiredPort.java"
    printf 'package domox.svc;\\nimport domox.port.LayoutPort;\\npublic class Uses { LayoutPort p; }\\n' > "$T/domox-domain/src/main/java/domox/svc/Uses.java"
    python3 "$T/scripts/check-port-wiring.py"   # -> exit 1, FAIL: domox.port.NeverWiredPort …

Usage:  python3 scripts/check-port-wiring.py
Exit:   0 every port is used · 1 an unused port · 2 no port found
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# Where the ports are declared, and where a *use* of one may live.  `domox-adapter` is absent from the
# second tuple on purpose: implementing a port is not using it.
PORT_DIR = "domox-domain/src/main/java/domox/port"
PRODUCTION_ROOTS = ("domox-domain/src/main", "domox-webapp/src/main")


def port_files():
    """Every `*Port.java` interface in the port package."""
    root = ROOT / PORT_DIR
    if not root.is_dir():
        return []
    return sorted(p for p in root.glob("*Port.java") if p.is_file())


def java_sources(roots):
    """Every .java file under the given production roots, build output and VCS metadata excluded."""
    for raw in roots:
        root = ROOT / raw
        for path in sorted(root.rglob("*.java")):
            if any(part in ("target", "build", ".git") for part in path.parts):
                continue
            yield path


def main():
    ports = port_files()
    if not ports:
        print("SKIP: no *Port.java under %s" % PORT_DIR)
        return 2

    sources = list(java_sources(PRODUCTION_ROOTS))
    unused = []
    for port in ports:
        name = port.stem                                       # `LayoutPort`
        pattern = re.compile(r"\b%s\b" % re.escape(name))
        used = any(pattern.search(path.read_text(errors="replace"))
                   for path in sources if path != port)
        if not used:
            unused.append(name)

    if unused:
        for name in unused:
            print("FAIL: domox.port.%s is referenced by no production class outside domox.adapter "
                  "— wired but never used" % name)
        print("\n%d of %d port(s) are wired but unused — the domain never calls them."
              % (len(unused), len(ports)))
        return 1
    print("%d port(s): every one is referenced outside domox.adapter" % len(ports))
    return 0


if __name__ == "__main__":
    sys.exit(main())
