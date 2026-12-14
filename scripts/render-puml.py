#!/usr/bin/env python3
#
# Geometry reader for a PlantUML SVG as Kroki emits it — the text half of
# `scripts/render-puml.sh --geometry`.
#
# Why this is a committed script and not a throwaway probe: "where did this node land?" is the question a
# PlantUML layout change is actually about, and before this file the only two ways to answer it were
# (a) read the rendered PNG — a whole image read per iteration, and the session that re-pointed one C4
# edge did that five times — or (b) a `python3 -c "re.findall(r'<text[^>]*x=\"([0-9.]+)\"...')"` heredoc,
# of which that session wrote ~25 and threw away.  The coordinates are load-bearing (they decide whether
# a rank moved or a row collapsed), so they belong in a script that can be re-run and diffed between
# variants — the same argument `scripts/measure-mermaid.sh` makes for its widths.
#
# Usage:  python3 scripts/render-puml.py geometry <file.svg>
#
# Output, one row per element in reading order (sorted by y, then x):
#   CANVAS <W>x<H>                     the diagram's own canvas, from the SVG viewBox
#   BOX    <x>,<y> <W>x<H> <fill>      a <rect>; fill="none" is a boundary, a hex fill is a node
#   LABEL  <x>,<y> <text>              one <text> element — a multi-line label is several of these,
#                                      one per rendered line, so compare rows, not elements
#   COUNT  boxes=<n> labels=<n>        so "a variant silently lost a node" is visible without the PNG
#
# Exit: 0 ok, 2 usage or unreadable file.
import re
import sys
import html

ATTR = re.compile(r'([A-Za-z_][-A-Za-z0-9_.]*)\s*=\s*"([^"]*)"')
TAG = re.compile(r"<[^>]+>")


def attrs(tag: str) -> dict:
    """The attributes of one XML start tag, as a dict (attribute order is not stable in PlantUML's SVG)."""
    return dict(ATTR.findall(tag))


def num(d: dict, key: str) -> float:
    try:
        return float(d.get(key, ""))
    except ValueError:
        return 0.0


def usage() -> int:
    print("usage: python3 scripts/render-puml.py geometry <file.svg>", file=sys.stderr)
    return 2


def main(argv) -> int:
    if len(argv) != 3 or argv[1] != "geometry":
        return usage()
    try:
        with open(argv[2], encoding="utf-8", errors="replace") as fh:
            src = fh.read()
    except OSError as exc:
        print(f"cannot read {argv[2]}: {exc}", file=sys.stderr)
        return 2

    view = re.search(r'viewBox\s*=\s*"0 0 ([\d.]+) ([\d.]+)"', src)
    print(f"CANVAS {view.group(1)}x{view.group(2)}" if view else "CANVAS unknown")

    rows = []
    for match in re.finditer(r"<rect\b[^>]*>", src):
        a = attrs(match.group(0))
        rows.append((num(a, "y"), num(a, "x"),
                     f"BOX    {num(a, 'x'):g},{num(a, 'y'):g} {num(a, 'width'):g}x{num(a, 'height'):g} "
                     f"{a.get('fill', '?')}"))

    labels = 0
    for match in re.finditer(r"<text\b([^>]*)>(.*?)</text>", src, re.S):
        a = attrs(match.group(1))
        # The label text is the element's own content with any nested markup removed; x/y normally sit on
        # the <text>, but PlantUML moves them onto a <tspan> for some multi-line labels.
        inner = match.group(2)
        if "x" not in a or "y" not in a:
            tspans = re.findall(r"<tspan\b[^>]*>", inner)
            if tspans:
                merged = dict(a)
                merged.update(attrs(tspans[0]))
                a = merged
        text = html.unescape(TAG.sub("", inner)).replace("\u00a0", " ").strip()
        if not text:
            continue
        labels += 1
        rows.append((num(a, "y"), num(a, "x"), f"LABEL  {num(a, 'x'):g},{num(a, 'y'):g} {text}"))

    for _, _, row in sorted(rows):
        print(row)

    boxes = sum(1 for r in rows if r[2].startswith("BOX"))
    print(f"COUNT  boxes={boxes} labels={labels}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
