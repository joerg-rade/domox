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

  `--verify` covers the SIDEBAR MENU icons too.  `static/css/domox.css` rule 5 gives each primary-menu
  row a `::before` glyph keyed on the `top-menu-<Slug>` class Wicket emits, and every one of those
  rules names the FontAwesome icon its codepoint was read from in a trailing `/* fa-name */` comment —
  so the same check re-reads those codepoints out of the shipped font as well.  They are the other half
  of the same tofu-box risk and no Java constant holds them, so without this they would be checked
  nowhere.

  A codepoint is only half the risk, so `--verify` checks the STYLE too, for both homes.  Both the
  diagram boxes and the sidebar draw at **weight 900**, i.e. the font's SOLID face; a name FontAwesome
  ships only in the regular or brands style has the right codepoint in `fontawesome.css` (which carries
  every style's map in one list) and still renders as a tofu box.  So each name is looked up in the
  webjar's own `svgs/<style>/<name>.svg` tree — the per-style ground truth the CSS cannot give — and
  the shared sidebar block's `font-family`/`font-weight` is compared against the `@font-face` whose
  `src` is the solid webfont in the webjar's `css/all.min.css` (the family and weight are string
  literals in our CSS, and the *regular* face is the same family at weight 400, so the pair alone would
  not catch a block that names the wrong face).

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

Usage:  python3 scripts/fa-icons.py [--version V] [--css PATH] [name ...]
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
# The other place a FontAwesome codepoint is written down: the sidebar's per-menu-row icon rules.
DOMOX_CSS = REPO / 'domox-webapp/src/main/resources/static/css/domox.css'
M2_FA = Path.home() / '.m2/repository/org/webjars/font-awesome'
# Causeway declares font-awesome (as a literal) in THIS module, not in causeway-bom.
M2_CAUSEWAY_MODEL = Path.home() / '.m2/repository/org/apache/causeway/viewer/causeway-viewer-commons-model'

# `.fa-user {\n  --fa: "\f007";\n}` — the CSS value is a literal backslash followed by 4+ hex digits.
RULE = re.compile(r'\.fa-([a-z0-9-]+)\s*\{\s*--fa:\s*"\\([0-9a-fA-F]{4,6})"')
# `USER("user", '\uf007', "…")` — the enum constant's FontAwesome name and its codepoint.
CONST = re.compile(r'\(\s*"([a-z0-9-]+)"\s*,\s*\'\\u([0-9a-fA-F]{4})\'')
# `Font Awesome Free 7.3.0 by @fontawesome` — the version the CSS itself declares.
DECLARED = re.compile(r'Font Awesome Free (\d+\.\d+\.\d+)')

# --- the sidebar's menu icons (domox.css rule 5) ------------------------------------------------
# `.domox-sidebar-nav li:has(> ul.top-menu-Ontology-Diagrams) > .nav-link::before { content: "\f542"; }  /* fa-diagram-project */`
# One line carries all three facts, and the trailing comment is REQUIRED: it is the FontAwesome name
# the codepoint was read from, and it is what lets this check re-read it out of the shipped font.
MENU_SLUG = re.compile(r'\.domox-sidebar-nav\s+li:has\(>\s*ul\.top-menu-([A-Za-z0-9-]+)\)')
MENU_CODE = re.compile(r'content:\s*"\\([0-9a-fA-F]{4,6})"')
# The trailing `/* fa-name */` — the `fa-` prefix is stripped because the webjar's own `.fa-<name>`
# rules (and ClassIcon's constants) key the codepoint by the bare name, so the two must agree on one key.
MENU_NAME = re.compile(r'/\*\s*(?:fa-)?([a-z0-9-]+)\s*\*/')
# The one shared declaration block every per-row rule above draws through (family, weight, width…).
MENU_BASE = re.compile(
    r'\.domox-sidebar-nav\s+li:has\(>\s*ul\[class\*="top-menu-"\]\)\s*>\s*\.nav-link::before\s*\{([^}]*)\}')
# `@font-face{font-family:"Font Awesome 7 Free";font-style:normal;font-weight:900;src:url(…woff2)}`
FACE = re.compile(r'@font-face\s*\{([^}]*)\}')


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


def css_of(version: str, name: str = 'fontawesome.css') -> str:
    """The text of `css/<name>` inside the named webjar — read from the jar, never unpacked."""
    jar = M2_FA / version / f'font-awesome-{version}.jar'
    member = f'META-INF/resources/webjars/font-awesome/{version}/css/{name}'
    with zipfile.ZipFile(jar) as zf:
        return zf.read(member).decode('utf-8', errors='replace')


def name_map(css: str) -> dict:
    """`{faName: 'f007'}` for every `.fa-<name> { --fa: "\\fXXXX"; }` rule in the stylesheet."""
    return {name: hexcode.lower() for name, hexcode in RULE.findall(css)}


def faces_of(css: str) -> list:
    """`[{'family':…, 'weight':…, 'src':…}, …]` — every `@font-face` the shipped all.min.css declares.

    The sidebar's icon block names its family and weight as CSS literals, so this is the list they are
    checked against: a family the shipped font does not define would silently fall back to the
    browser's default font, which draws every icon as a tofu box.
    """
    faces = []
    for body in FACE.findall(css):
        fam = re.search(r'font-family:\s*"([^"]+)"', body)
        weight = re.search(r'font-weight:\s*(\d+)', body)
        src = re.search(r'src:\s*url\(([^)]*)\)', body)
        if fam and weight:
            faces.append({'family': fam.group(1), 'weight': weight.group(1),
                          'src': src.group(1) if src else ''})
    return faces


def solid_face(faces: list):
    """The `(family, weight)` of the SOLID face — the one whose `src` is the solid webfont.

    The family/weight pair alone is not enough to identify a face: FontAwesome 7 declares the *regular*
    face as the same family at weight 400, so a block that names 400 is a valid `@font-face` and still
    draws a tofu box for every icon that has no regular variant.  Every sidebar icon is a solid glyph
    (checked separately against the jar's `svgs/solid/`), so the block must name this face.
    """
    for face in faces:
        if 'solid' in face['src']:
            return (face['family'], face['weight'])
    return None


def icon_styles(version: str) -> dict:
    """`{name: {'solid', …}}` — the style(s) the webjar draws each name in, read from its `svgs/` tree.

    The CSS cannot answer this: `fontawesome.css` carries every style's codepoint map in one list and
    the face is chosen by a class (`--fa-style`), so the map says nothing about which face has the
    glyph.  `svgs/<style>/<name>.svg` is per style, so it is the ground truth for that question.
    """
    prefix = f'META-INF/resources/webjars/font-awesome/{version}/svgs/'
    styles = {}
    with zipfile.ZipFile(M2_FA / version / f'font-awesome-{version}.jar') as zf:
        for member in zf.namelist():
            if not member.startswith(prefix) or not member.endswith('.svg'):
                continue
            style, _, rest = member[len(prefix):].partition('/')
            if rest:
                styles.setdefault(rest[:-len('.svg')], set()).add(style)
    return styles


def menu_rules(css_path: Path) -> list:
    """`[(slug, 'f542', 'fa-diagram-project'), …]` from the sidebar's per-row icon rules, in file order.

    A rule that is missing its codepoint or its trailing `/* fa-name */` comment is reported as such
    (both `None`) rather than skipped, because a silently-skipped rule is a menu row with no icon.
    """
    rules = []
    for line in css_path.read_text().splitlines():
        slug = MENU_SLUG.search(line)
        if not slug:
            continue
        code = MENU_CODE.search(line)
        name = MENU_NAME.search(line)
        rules.append((slug.group(1),
                      code.group(1).lower() if code else None,
                      name.group(1) if name else None))
    return rules


def verify_menu_icons(css_path: Path, version: str, mapping: dict, faces: list, styles: dict) -> int:
    """FAIL on any sidebar menu icon the shipped font does not draw, or whose face it is not in.

    The Java constants are checked separately; these codepoints live only in the stylesheet, so this is
    the only check that can see them at all.  Both failures are silent on the page: a codepoint the
    font lacks, a name that is not a solid glyph, and a family that does not exist ALL render as a tofu
    box, with the computed style — and therefore the render fixture's content/family assertions —
    perfectly correct.
    """
    rules = menu_rules(css_path)
    problems = []
    if not rules:
        problems.append(f'no `.domox-sidebar-nav li:has(> ul.top-menu-…)` icon rule found in '
                        f'{css_path.name}')

    seen = {}
    for slug, code, name in rules:
        if not code or not name:
            problems.append(f'{slug}: the rule must carry both `content: "\\fXXX"` and the trailing '
                            f'`/* fa-name */` this check reads it back from')
            continue
        actual = mapping.get(name)
        if actual is None:
            problems.append(f'{slug}: `{name}` is not a FontAwesome {version} name (→ tofu box)')
            continue
        if actual != code:
            problems.append(f'{slug}: domox.css says \\u{code}, font-awesome {version} says '
                            f'\\u{actual} (`{name}`)')
        drawn_in = styles.get(name, set())
        if 'solid' not in drawn_in:
            where = '/'.join(sorted(drawn_in)) if drawn_in else 'no'
            problems.append(f'{slug}: `{name}` is a {where} style glyph, but the shared block below '
                            f'draws the solid face (weight 900) — this would be a tofu box')
        if slug in seen:
            problems.append(f'{slug}: declared twice (`{seen[slug]}` and `{name}`) — in one rule the '
                            f'two are indistinguishable')
        seen[slug] = name

    # the shared block: every glyph above draws through it, so it must name the solid face of the font
    base = MENU_BASE.search(css_path.read_text())
    if not base:
        problems.append('no shared `li:has(> ul[class*="top-menu-"]) > .nav-link::before` declaration '
                        'block — the per-row rules would draw in the font they inherit')
    else:
        family = re.search(r'font-family:\s*"([^"]+)"', base.group(1))
        weight = re.search(r'font-weight:\s*(\d+)', base.group(1))
        solid = solid_face(faces)
        if not family or not weight:
            problems.append('the shared icon block must set both `font-family` and `font-weight`')
        elif solid is None:
            problems.append('the shipped all.min.css declares no solid @font-face — cannot tell which '
                            'face the block must name')
        elif (family.group(1), weight.group(1)) != solid:
            have = ', '.join(sorted(face['family'] + '/' + face['weight'] for face in faces)) or 'none'
            problems.append(f'the shared icon block draws in {family.group(1)}/{weight.group(1)}, but '
                            f'the solid face is {solid[0]}/{solid[1]} — the icons are solid glyphs, so '
                            f'any other face renders them as tofu boxes (all faces: {have})')

    for p in problems:
        print(f'    [FAIL] {p}')
    if problems:
        print(f'FAIL: {len(problems)} problem(s) in the {len(rules)} sidebar menu icon rule(s) of '
              f'{css_path.name}.')
        return 1
    listing = ', '.join(slug + '->' + code for slug, code, _ in rules)
    print(f'OK: all {len(rules)} sidebar menu icons match font-awesome {version} ({listing}).')
    return 0


def class_icon_constants() -> list:
    """`[(faName, 'f007'), …]` in declaration order, read from ClassIcon.java (the source of truth)."""
    return [(name, code.lower()) for name, code in CONST.findall(CLASS_ICON.read_text())]


def verify(version: str, declared: str, mapping: dict, styles: dict) -> int:
    """FAIL on any ClassIcon constant the shipped font does not define in the SOLID style (or differs).

    The style matters as much as the codepoint: the D3 renderer draws these at weight 900, so a name
    FontAwesome ships only in the regular or brands style has the right codepoint and still renders as
    a tofu box.
    """
    constants = class_icon_constants()
    if not constants:
        print(f'ERROR: no ClassIcon constants found in {CLASS_ICON}')
        return 1

    problems = []
    for name, code in constants:
        actual = mapping.get(name)
        if actual is None:
            problems.append(f'{name}: not a FontAwesome {version} name (→ tofu box)')
            continue
        if actual != code:
            problems.append(f'{name}: ClassIcon says \\u{code}, font-awesome {version} says \\u{actual}')
        drawn_in = styles.get(name, set())
        if 'solid' not in drawn_in:
            where = '/'.join(sorted(drawn_in)) if drawn_in else 'no'
            problems.append(f'{name}: a {where} style glyph, but the diagram draws the solid face '
                            f'(weight 900) — this would be a tofu box')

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
    ap.add_argument('--css', help='sidebar stylesheet to check (default: domox.css)')
    ap.add_argument('--verify', action='store_true',
                    help='diff every ClassIcon constant and every sidebar menu icon against the CSS map')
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
        # Two sets of codepoints, two homes: ClassIcon.java (the diagram boxes) and domox.css (the
        # sidebar's menu rows).  Both are checked in one run so a single command is the whole guardrail,
        # and neither short-circuits the other — a failure in one must not hide a failure in the other.
        styles = icon_styles(version)
        faces = faces_of(css_of(version, 'all.min.css'))
        rc = verify(version, declared, mapping, styles)
        rc |= verify_menu_icons(Path(args.css) if args.css else DOMOX_CSS, version, mapping, faces,
                                styles)
        return rc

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
