#!/usr/bin/env python3
"""Report — and optionally fail on — the geometry invariants of the reconstructed UML diagrams.

Why: every defect found in the UML rendering so far was invisible to the unit tests and only showed
up as "the picture looks wrong" — bends stated out of order (a zig-zag that seems to stop in
mid-air), paths built from `(0,0)` sentinels, points leaked from another connector, and arrow tips
buried under the box drawn on top of them.  This turns that inspection into one command, instead of
a fresh throwaway script per question.

Usage:
  scripts/uml-diagram-report.py                      # the richest diagram, from the running instance
  scripts/uml-diagram-report.py --diagram 'UFO Skeleton' --diagram 'UFO-S Lite'   # specific ones
  scripts/uml-diagram-report.py --payload payload.json   # analyse a payload file (no instance)
  scripts/uml-diagram-report.py --payload target/uml-payloads   # a whole dumped directory
  scripts/uml-diagram-report.py --check              # exit 1 when any invariant is violated
  scripts/uml-diagram-report.py --metrics --payload domox-adapter/target/uml-payloads \\
                                             --payload domox-domain/target/uml-payloads
                                                     # connector length / crossings / box overlaps
                                                     # (the numbers a layout is judged by; the same
                                                     # payloads, so still no running instance)

The payloads come from two offline dumps, so a measurement run needs **no running instance**:
`mvn -o -pl domox-adapter test -Dtest=UmlLayoutIntegrityTest` writes every *static* diagram to
`domox-adapter/target/uml-payloads/`, and `ClassDiagramTest` writes the assembled sub-domain
*overview* (`"packages":true`) to `domox-domain/target/uml-payloads/` — this reads both back
(`scripts/check.sh` passes the two directories).  That is the fast path; the live instance path is
for checking what the app actually serves.

Besides the geometry invariants, a `"packages":true` payload is checked for package pairing: every
line in a package body must state the class row it stands for (`objectType` + `candidateId`), or a
click on it would open nothing.  A line with no pair still draws, as inert text, so the count is
printed per diagram and an unpaired line fails `--check`.

Env: DOMOX_URL (default http://localhost:8080), DOMOX_USER / DOMOX_PASS (default sven / pass).
Mirrors `UmlLayoutDiagrams`'s constants, so the thresholds mean the same thing as in the domain.
"""
import argparse
import base64
import json
import math
import os
import sys
import urllib.request

BASE = os.environ.get("DOMOX_URL", "http://localhost:8080").rstrip("/")
USER = os.environ.get("DOMOX_USER", "sven")
PASS = os.environ.get("DOMOX_PASS", "pass")

# Mirrors UmlLayoutDiagrams.ROUTE_SLACK — slack added to a route's box-to-box distance.
SLACK = 60.0
# "On the box edge" tolerance, in model units.
ON_EDGE = 1.5
# A tip this far outside its box is floating in empty space rather than merely nudged off the edge.
# Mirrors UmlLayoutDiagrams.END_SLACK.
FLOATING = 30.0
# A segment this close to an axis counts as orthogonal (mirrors UmlLayoutDiagrams.ORTHO_TOL).
ORTHO_TOL = 1.0
# An inheritance trunk shorter than this reads as a sideways entry, not a merged trunk.
TRUNK_MIN = 8.0


def _headers():
    return {
        "Authorization": "Basic " + base64.b64encode(f"{USER}:{PASS}".encode()).decode(),
        "Accept": "application/json",
    }


def _get(path):
    req = urllib.request.Request(BASE + path, headers=_headers())
    with urllib.request.urlopen(req, timeout=120) as response:
        return json.loads(response.read().decode())


def _invoke(action, parameters):
    """Invokes a service action.  RestfulObjects states each parameter as `{"value": …}` — a bare
    string is rejected (and Causeway's failure handler then dies with a misleading "does not
    represent map", which is how this was found)."""
    headers = dict(_headers())
    headers["Content-Type"] = "application/json"
    body = {name: {"value": value} for name, value in parameters.items()}
    req = urllib.request.Request(f"{BASE}/restful/services/domox.Corpora/actions/{action}/invoke",
                                 data=json.dumps(body).encode(), headers=headers)
    with urllib.request.urlopen(req, timeout=120) as response:
        return json.loads(response.read().decode())


def _self_link(representation):
    for link in representation.get("links", []):
        if link.get("rel") == "self":
            return link["href"]
    raise RuntimeError("the action result carries no self link")


def diagram_payload(name):
    """Invokes `Corpora#openUmlDiagram` and reads the `diagram` property back off the view model."""
    href = _self_link(_invoke("openUmlDiagram", {"diagramName": name}))
    path = href[len(BASE):] if href.startswith(BASE) else href
    value = _get(path + "/properties/diagram")["value"]
    return json.loads(value) if isinstance(value, str) else value


# NOTE: there is no RestfulObjects resource that lists this action's parameter choices (Causeway
# returns "No static resource …/params/0/choices"), so the diagrams cannot be enumerated over the API —
# name them with `--diagram`, or let the blank name select the richest one.


# ---- invariants (the same ones UmlLayoutIntegrityTest asserts) --------------------------------

def _boxes(payload):
    return {n["id"]: (n["x"], n["y"], n["w"], n["h"]) for n in payload.get("nodes", [])}


def _inside(point, box, tol=ON_EDGE):
    x, y, w, h = box
    return x - tol <= point[0] <= x + w + tol and y - tol <= point[1] <= y + h + tol


def _edge_distance(point, box):
    x, y, w, h = box
    dx = max(x - point[0], 0, point[0] - (x + w))
    dy = max(y - point[1], 0, point[1] - (y + h))
    return math.hypot(dx, dy)


def _centre_distance(a, b):
    return math.hypot((a[0] + a[2] / 2) - (b[0] + b[2] / 2), (a[1] + a[3] / 2) - (b[1] + b[3] / 2))


def _backtracks(points):
    """Exact 180-degree reversals — a segment immediately retraced, which no real route does."""
    count = 0
    for i in range(2, len(points)):
        ax, ay = points[i - 1][0] - points[i - 2][0], points[i - 1][1] - points[i - 2][1]
        bx, by = points[i][0] - points[i - 1][0], points[i][1] - points[i - 1][1]
        if ax * bx + ay * by < 0 and abs(ax * by - ay * bx) < 1e-9:
            count += 1
    return count


def _edge_of(box, point):
    """The box edge a point attaches to: 0 top, 1 bottom, 2 left, 3 right (mirrors PortGeometry.edgeOf)."""
    left = abs(point[0] - box[0])
    right = abs(point[0] - (box[0] + box[2]))
    top = abs(point[1] - box[1])
    bottom = abs(point[1] - (box[1] + box[3]))
    nearest = min(left, right, top, bottom)
    if nearest == left:
        return 2
    if nearest == right:
        return 3
    return 0 if nearest == top else 1


def _on_corner(point, box):
    """Whether a point sits where two edges of the box meet."""
    if not _inside(point, box):
        return False
    on_vertical = abs(point[0] - box[0]) <= ON_EDGE or abs(point[0] - (box[0] + box[2])) <= ON_EDGE
    on_horizontal = abs(point[1] - box[1]) <= ON_EDGE or abs(point[1] - (box[1] + box[3])) <= ON_EDGE
    return on_vertical and on_horizontal


def analyse(payload):
    boxes = _boxes(payload)
    report = {
        "title": payload.get("title", "?"),
        "canvas": payload.get("canvas", {}),
        "nodes": len(payload.get("nodes", [])),
        "links": len(payload.get("links", [])),
        "arrows": 0, "dangling": 0, "hiddenTips": 0, "floatingTips": 0,
        "backtracks": 0, "strays": 0, "straight": 0,
        "corners": 0, "shared": 0, "sideways": 0, "shortTrunks": 0, "departed": 0,
    }
    ends = []
    for link in payload.get("links", []):
        source, target = link.get("source"), link.get("target")
        points = link.get("points") or []
        if source not in boxes or target not in boxes:
            report["dangling"] += 1
            continue
        if len(points) < 2:
            report["straight"] += 1
            continue
        arrow = link.get("kind") == "generalization"
        ends.append((target, points[0], arrow))
        ends.append((source, points[-1], arrow))
        if arrow:
            # The arrow lands on `source` — the super-class end of the path.
            report["arrows"] += 1
            tip, box = points[-1], boxes[source]
            if _inside(tip, box):
                if _edge_distance(tip, box) > ON_EDGE:
                    report["hiddenTips"] += 1      # inside the box -> the box paints the arrowhead over
            elif _edge_distance(tip, box) > FLOATING:
                report["floatingTips"] += 1        # well outside -> ends in empty space

            # An inheritance edge leaves the middle of its sub-class's TOP edge...
            sub = boxes[target]
            if (abs(points[0][0] - (sub[0] + sub[2] / 2)) > ON_EDGE
                    or abs(points[0][1] - sub[1]) > ON_EDGE):
                report["departed"] += 1
            # ...and runs into the super-class along its edge's normal, for long enough to read as a
            # merged trunk rather than a line that arrives sideways and turns in the last unit or two.
            edge = _edge_of(box, tip)
            previous = points[-2]
            along = abs(previous[1] - tip[1]) if edge <= 1 else abs(previous[0] - tip[0])
            across = abs(previous[0] - tip[0]) if edge <= 1 else abs(previous[1] - tip[1])
            if across > ORTHO_TOL:
                report["sideways"] += 1
            elif along < TRUNK_MIN:
                report["shortTrunks"] += 1
        report["backtracks"] += _backtracks(points)
        limit = max(SLACK, _centre_distance(boxes[source], boxes[target]))
        report["strays"] += sum(
            1 for p in points
            if _edge_distance(p, boxes[source]) > limit and _edge_distance(p, boxes[target]) > limit)

    # Where connectors attach: never at a corner, and never two of them at the same point of one edge —
    # either way they cannot be told apart at the box.
    for box_id, point, _ in ends:
        if _on_corner(point, boxes[box_id]):
            report["corners"] += 1
    groups = {}
    for box_id, point, arrow in ends:
        groups.setdefault((box_id, _edge_of(boxes[box_id], point)), []).append((point, arrow))
    for group in groups.values():
        for i in range(len(group)):
            for j in range(i + 1, len(group)):
                if group[i][1] and group[j][1]:
                    continue                       # one shared trunk, deliberately
                if (abs(group[i][0][0] - group[j][0][0]) <= 1.0
                        and abs(group[i][0][1] - group[j][0][1]) <= 1.0):
                    report["shared"] += 1

    # A `"packages":true` payload is the sub-domain overview: each package body lists the classes of that
    # sub-domain that take part in a relation *leaving* it, and every one of those lines must state the class
    # row it stands for (`objectType` + `candidateId`) — the pair the client links on.  A line with no pair
    # still draws, as plain inert text, so a regression here is invisible on screen: count it and fail.
    # Counted for every payload (0 lines on a class diagram) so the report says plainly when it has no
    # package sample at all, instead of the invariant merely being absent.
    report["packages"] = bool(payload.get("packages"))
    report["packageLines"] = 0
    report["packageUnpaired"] = 0
    for node in payload.get("nodes", []):
        for line in node.get("contents") or []:
            report["packageLines"] += 1
            if not line.get("objectType") or line.get("candidateId") is None:
                report["packageUnpaired"] += 1

    report["ok"] = not any(report[key] for key in
                           ("dangling", "hiddenTips", "floatingTips", "backtracks", "strays",
                            "corners", "shared", "sideways", "shortTrunks", "departed",
                            "packageUnpaired"))
    return report


# ---- metrics (connector length / crossings / overlaps — the numbers a layout is judged by) -----
#
# The shipped javadoc quotes figures ("grid 1520 crossings / mean 1899, engine 5 crossings / mean
# 373") that used to come from a throwaway harness in /tmp — 61 distinct temp paths, gone after the
# session.  This is that harness, in the repo: it reads the payload dumps `check.sh` already writes, so
# re-measuring a layout is one command and needs no instance.  It mirrors `LayoutBenchmark`
# (centre-to-centre straight lines, proper crossings only, links sharing an endpoint skipped), so a
# `--metrics` row and a `BENCH` line mean the same thing.

def _segments_cross(a1, a2, b1, b2):
    """Proper (strict) intersection of two segments — the same test as `LayoutBenchmark.crosses`, so a
    crossing count here is comparable with a `BENCH` line.  Endpoint touches do not count."""
    def side(px, py, qx, qy, rx, ry):
        return (qx - px) * (ry - py) - (qy - py) * (rx - px)

    d1 = side(a1[0], a1[1], a2[0], a2[1], b1[0], b1[1])
    d2 = side(a1[0], a1[1], a2[0], a2[1], b2[0], b2[1])
    d3 = side(b1[0], b1[1], b2[0], b2[1], a1[0], a1[1])
    d4 = side(b1[0], b1[1], b2[0], b2[1], a2[0], a2[1])
    return ((d1 > 0 > d2) or (d1 < 0 < d2)) and ((d3 > 0 > d4) or (d3 < 0 < d4))


def _percentile(sorted_values, fraction):
    """Nearest-rank percentile of an already-sorted list (empty list -> 0.0)."""
    if not sorted_values:
        return 0.0
    at = min(len(sorted_values) - 1, int(round(fraction * (len(sorted_values) - 1))))
    return sorted_values[at]


def metrics(payload):
    """Edge length (mean/median/p90/max and how many exceed 1000), crossing count, overlapping box
    pairs with their total overlap area, the closest two box centres, and the canvas size — over one
    payload.  Centre-to-centre straight lines, exactly as `LayoutBenchmark` measures them."""
    boxes = _boxes(payload)
    links = [(link.get("source"), link.get("target")) for link in payload.get("links", [])]
    links = [(s, t) for s, t in links if s in boxes and t in boxes]
    centres = {i: (b[0] + b[2] / 2, b[1] + b[3] / 2) for i, b in boxes.items()}

    lengths = sorted(math.hypot(centres[s][0] - centres[t][0], centres[s][1] - centres[t][1])
                     for s, t in links)

    crossings = 0
    for i in range(len(links)):
        for j in range(i + 1, len(links)):
            s1, t1 = links[i]
            s2, t2 = links[j]
            if len({s1, t1, s2, t2}) < 4:
                continue                      # they share an endpoint; a meeting is not a crossing
            if _segments_cross(centres[s1], centres[t1], centres[s2], centres[t2]):
                crossings += 1

    closest = float("inf")
    overlapping = 0
    overlap_area = 0.0
    ids = list(boxes)
    for i in range(len(ids)):
        for j in range(i + 1, len(ids)):
            ax, ay, aw, ah = boxes[ids[i]]
            bx, by, bw, bh = boxes[ids[j]]
            closest = min(closest, _centre_distance(boxes[ids[i]], boxes[ids[j]]))
            ox = min(ax + aw, bx + bw) - max(ax, bx)
            oy = min(ay + ah, by + bh) - max(ay, by)
            if ox > 0 and oy > 0:
                overlapping += 1
                overlap_area += ox * oy

    canvas = payload.get("canvas", {})
    return {
        "title": payload.get("title", "?"),
        "boxes": len(boxes), "links": len(links),
        "width": canvas.get("width", "?"), "height": canvas.get("height", "?"),
        "mean": (sum(lengths) / len(lengths)) if lengths else 0.0,
        "median": _percentile(lengths, 0.5),
        "p90": _percentile(lengths, 0.9),
        "max": lengths[-1] if lengths else 0.0,
        "over1000": sum(1 for v in lengths if v > 1000),
        "crossings": crossings,
        "closest": 0.0 if closest == float("inf") else closest,
        "overlapping": overlapping,
        "overlapArea": overlap_area,
    }


def report_metrics(payloads):
    print(f"  {'diagram':<38} {'boxes':>5} {'links':>5} {'mean':>6} {'med':>6} {'p90':>6}"
          f" {'max':>7} {'>1000':>5} {'cross':>5} {'closest':>7} {'ovlp':>4} {'ovlpArea':>9}  canvas")
    for payload in payloads:
        m = metrics(payload)
        print(f"  {m['title']:<38} {m['boxes']:>5} {m['links']:>5}"
              f" {m['mean']:>6.0f} {m['median']:>6.0f} {m['p90']:>6.0f} {m['max']:>7.0f}"
              f" {m['over1000']:>5} {m['crossings']:>5} {m['closest']:>7.1f}"
              f" {m['overlapping']:>4} {m['overlapArea']:>9.0f}  {m['width']}x{m['height']}")


# ---- entry point ------------------------------------------------------------------------------

def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--diagram", action="append", default=[],
                        help="diagram name to report; repeatable (default: every diagram)")
    parser.add_argument("--payload", action="append",
                        help="analyse a payload JSON file, or a directory of them, instead of a live "
                             "instance; repeatable (the dump from UmlLayoutIntegrityTest lives in "
                             "domox-adapter/target/uml-payloads)")
    parser.add_argument("--check", action="store_true",
                        help="exit 1 when any diagram violates an invariant")
    parser.add_argument("--metrics", action="store_true",
                        help="report connector length / crossings / box overlaps per diagram "
                             "instead of the geometry invariants (mirrors LayoutBenchmark's numbers; "
                             "reads the same payloads, so no instance is needed)")
    args = parser.parse_args()

    payloads = []
    for path in args.payload or []:
        if os.path.isdir(path):
            for name in sorted(os.listdir(path)):
                if name.endswith(".json"):
                    with open(os.path.join(path, name)) as handle:
                        payloads.append(json.load(handle))
        else:
            with open(path) as handle:
                payloads.append(json.load(handle))
    if not args.payload:
        for name in args.diagram or [""]:
            try:
                payloads.append(diagram_payload(name))
            except Exception as exc:                                   # noqa: BLE001 - reported
                print(f"  [FAIL] {name or '(richest)'}: {exc}")
                if args.check:
                    sys.exit(1)

    if args.metrics:
        report_metrics(payloads)
        sys.exit(0)

    print(f"  {'diagram':<38} {'nodes':>5} {'links':>5} {'hidden':>6} {'float':>5}"
          f" {'back':>4} {'stray':>5} {'corn':>4} {'shar':>4} {'side':>4} {'shrt':>4} {'dept':>4}"
          f" {'plines':>6} {'unpair':>6}  canvas")
    failed = 0
    for payload in payloads:
        r = analyse(payload)
        failed += 0 if r["ok"] else 1
        canvas = r["canvas"]
        print(f"  {r['title']:<38} {r['nodes']:>5} {r['links']:>5}"
              f" {r['hiddenTips']:>6} {r['floatingTips']:>5} {r['backtracks']:>4} {r['strays']:>5}"
              f" {r['corners']:>4} {r['shared']:>4} {r['sideways']:>4} {r['shortTrunks']:>4}"
              f" {r['departed']:>4} {r['packageLines']:>6} {r['packageUnpaired']:>6}"
              f"  {canvas.get('width', '?')}x{canvas.get('height', '?')}")

    if failed:
        print(f"\n{failed} of {len(payloads)} diagram(s) violate the geometry invariants"
              " (hidden tips / floating tips / backtracks / strays / dangling links / corner"
              " attachments / shared attachment points / sideways or short trunks / departures"
              " off the top middle / unpaired package content lines).")
        sys.exit(1 if args.check else 0)
    print(f"\nOK: {len(payloads)} diagram(s), no geometry violations.")
    sys.exit(0)


if __name__ == "__main__":
    main()
