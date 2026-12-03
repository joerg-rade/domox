#!/usr/bin/env python3
"""
FontAwesome codepoint lookup + guardrail for DoMoX.

Why this exists:
  `ClassIcon` stores each icon's glyph as a **literal codepoint** (`'\\uf508'`), read by hand out of
  the bundled `font-awesome` webjar's `fontawesome.css` (the `.fa-<name> { --fa: "\\fXXXX"; }` rules).
  Nothing links the two, and nothing else in the repo can see the link:

    * a typo'd or stale codepoint compiles, and `ClassIconTest` stays green — it only checks that the
      codepoints are *unique*, inside the Private Use Area, and paired with a non-blank meaning; and
    * the failure mode is silent: a codepoint the shipped font does not define renders as a **tofu
      box** in the diagram, with `check.sh` reporting ALL CHECKS PASSED.

  Re-deriving the map by hand is also the single most expensive thing a session that touches
  `ClassIcon` does — unzip the jar, grep the CSS, hand-copy 40+ codepoints (verified 2026-12: 13
  `dependency:tree`, 39 `unzip`, 30 curls and 3 throwaway `/tmp` parsers in one session).

  So the mapping lives in ONE command here, and the guardrail is the same command with `--verify`.

What it does:
  Reads `META-INF/resources/webjars/font-awesome/<v>/css/fontawesome.css` **straight out of the
  webjar** in `~/.m2` — no unpacking to disk, no network — and offers three modes:

    (no args)     list the font-awesome versions found in `~/.m2`, marking the one used
    <name>...     print `name<TAB>codepoint` for each name (the map, for copy-paste into Java)
    --verify      diff every `ClassIcon` constant against the CSS map and FAIL on any mismatch

Which version:
  The version is READ, never guessed, because `~/.m2` can hold several font-awesome versions at once
  (7.2.0 from causeway 3.6.0, 7.3.0 from 4.0.0-SNAPSHOT — both with jars) and "newest with a jar" is
  then the wrong answer for one of them.  Causeway declares it as a LITERAL in
  `causeway-viewer-commons-model` (it is in no BOM, so there is no property to align with), coupled to
  Causeway's own `WebJars.java` / `IconDecorator.java` and `wkt-tree-theme.css` — so that pom, for the
  causeway version OUR root pom pins, is the authority.  Do NOT pin font-awesome in our own pom: a
  version we declare wins over the transitive one and would freeze the resolved font, which both
  breaks Causeway's expectations on its next bump AND mutes `--verify` (the check compares `ClassIcon`
  against the version that SHIPS).

Usage:  python3 scripts/fa-icons.py [--version V] [name ...]
        python3 scripts/fa-icons.py --verify
Exit:   0 ok · 1 mismatch / unknown name · 2 nothing to check (no webjar in ~/.m2)
"""
from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
ROOT_POM = REPO / 'pom.xml'
CLASS_ICON = REPO / 'domox-domain/src/main/java/domox/dom/crc/model/ClassIcon.java'
M2_FA = Path.home() / '.m2/repository/org/webjars/font-awesome'
# Causeway declares font-awesome (as a literal) in THIS module, not in causeway-bom.
M2_CAUSEWAY_MODEL = Path.home() / '.m2/repository/org/apache/causeway/viewer/causeway-viewer-commons-model'

# `.fa-user {\n  --fa: "\f007";\n}` — the CSS value is a literal backslash followed by 4+ hex digits.
RULE = re.compile(r'\.fa-([a-z0-9-]+)\s*\{\s*--fa:\s*"\\([0-9a-fA-F]{4,6})"')
# `USER("user", '\uf007', "…")` — the enum constant's FontAwesome name and its codepoint.
CONST = re.compile(r'\(\s*"([a-z0-9-]+)"\s*,\s*\'\\u([0-9a-fA-F]{4})\'')
# `Font Awesome Free 7.3.0 by @fontawesome` — the version the CSS itself declares.
DECLARED = re.compile(r'Font Awesome Free (\d+\.\d+\.\d+)')


def _semver(version: str) -> tuple:
    """Sort key for a version string: `7.10.0` must beat `7.3.0` (a plain string sort would not)."""
    return tuple(int(x) for x in re.findall(r'\d+', version)) or (0,)


def versions() -> list:
    """Every font-awesome version present in ~/.m2 (its jar alongside its pom), newest last."""
    if not M2_FA.is_dir():
        return []
    found = [
        d.name for d in M2_FA.iterdir()
        if d.is_dir() and (d / f'font-awesome-{d.name}.jar').is_file()
    ]
    return sorted(found, key=_semver)


def resolved_version() -> tuple:
    """`(version, source)` — the font-awesome version the app actually RESOLVES, or `(None, why not)`.

    Read from the pom of `causeway-viewer-commons-model` (where Causeway declares it as a literal),
    for the causeway version our root pom pins.  This is the version Maven will put on the classpath:
    `causeway-bom` does not manage font-awesome, so the module's literal is what wins.
    """
    try:
        root = ROOT_POM.read_text()
    except OSError as exc:
        return None, f'{ROOT_POM.name} unreadable ({exc.strerror})'
    found = re.search(r'<causeway\.version>\s*([^<\s]+)\s*</causeway\.version>', root)
    if not found:
        return None, f'no <causeway.version> in {ROOT_POM.name}'
    causeway = found.group(1)

    pom = M2_CAUSEWAY_MODEL / causeway / f'causeway-viewer-commons-model-{causeway}.pom'
    try:
        text = pom.read_text()
    except OSError:
        return None, f'causeway-viewer-commons-model-{causeway}.pom is not in ~/.m2 (build once)'
    found = re.search(r'<groupId>org\.webjars</groupId>\s*<artifactId>font-awesome</artifactId>'
                      r'\s*<version>\s*([^<\s]+)\s*</version>', text)
    if not found:
        return None, f'no font-awesome declaration in causeway-viewer-commons-model-{causeway}.pom'
    return found.group(1), f'declared by causeway {causeway}'


def css_of(version: str) -> str:
    """The text of `css/fontawesome.css` inside the named webjar — read from the jar, never unpacked."""
    jar = M2_FA / version / f'font-awesome-{version}.jar'
    member = f'META-INF/resources/webjars/font-awesome/{version}/css/fontawesome.css'
    with zipfile.ZipFile(jar) as zf:
        return zf.read(member).decode('utf-8', errors='replace')


def name_map(css: str) -> dict:
    """`{faName: 'f007'}` for every `.fa-<name> { --fa: "\\fXXXX"; }` rule in the stylesheet."""
    return {name: hexcode.lower() for name, hexcode in RULE.findall(css)}


def class_icon_constants() -> list:
    """`[(faName, 'f007'), …]` in declaration order, read from ClassIcon.java (the source of truth)."""
    return [(name, code.lower()) for name, code in CONST.findall(CLASS_ICON.read_text())]


def verify(version: str, declared: str, mapping: dict) -> int:
    """FAIL on any ClassIcon constant whose codepoint the shipped font does not define (or differs)."""
    constants = class_icon_constants()
    if not constants:
        print(f'ERROR: no ClassIcon constants found in {CLASS_ICON}')
        return 1

    problems = []
    for name, code in constants:
        actual = mapping.get(name)
        if actual is None:
            problems.append(f'{name}: not a FontAwesome {version} name (→ tofu box)')
        elif actual != code:
            problems.append(f'{name}: ClassIcon says \\u{code}, font-awesome {version} says \\u{actual}')

    for p in problems:
        print(f'    [FAIL] {p}')

    if problems:
        print(f'FAIL: {len(problems)} of {len(constants)} ClassIcon codepoints do not match '
              f'font-awesome {version} (css declares {declared}) — a wrong codepoint renders as a '
              f'tofu box with every other check green.')
        return 1

    print(f'OK: all {len(constants)} ClassIcon codepoints match font-awesome {version} '
          f'(css declares {declared}).')
    return 0


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description='FontAwesome codepoint lookup and guardrail.')
    ap.add_argument('--version', help='font-awesome version to use (default: newest in ~/.m2)')
    ap.add_argument('--verify', action='store_true',
                    help='diff every ClassIcon constant against the CSS map')
    ap.add_argument('names', nargs='*', help='FontAwesome names to look up (e.g. user-tie)')
    args = ap.parse_args(argv)

    available = versions()
    if not available:
        print(f'SKIP: no font-awesome webjar under {M2_FA} — build the webapp once (mvn install) '
              f'to populate it')
        return 2

    resolved, source = resolved_version()
    version = args.version or resolved or available[-1]
    if version not in available:
        if resolved and not args.version:
            print(f'SKIP: the app resolves font-awesome {version} ({source}), but that webjar is not '
                  f'in ~/.m2 (have: {", ".join(available)}) — build the webapp once.  Verifying '
                  f'against a different version would be a false green.')
            return 2
        print(f'ERROR: font-awesome {version} not in ~/.m2 (have: {", ".join(available)})')
        return 1
    if not args.version and not resolved:
        print(f'WARN: cannot tell which font-awesome version the app resolves ({source}); '
              f'falling back to the newest in ~/.m2: {version}')

    css = css_of(version)
    mapping = name_map(css)
    declared = DECLARED.search(css)
    declared = declared.group(1) if declared else '?'

    if args.verify:
        return verify(version, declared, mapping)

    if not args.names:
        for v in available:
            mark = '  <- used' if v == version else ''
            print(f'{v}{mark}')
        print(f'({len(mapping)} icon names in font-awesome {version}, css declares {declared}'
              f'{"; " + source if resolved else ""})')
        return 0

    missing = []
    for name in args.names:
        code = mapping.get(name.lower())
        if code is None:
            missing.append(name)
            continue
        print(f'{name}\t{code}')
    if missing:
        print(f'ERROR: not in font-awesome {version}: {", ".join(missing)}', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
