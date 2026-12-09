#!/usr/bin/env python3
"""retro-tool-economy.py — measure a session's own tool economy.

Why this exists
---------------
A retrospective's findings are claims about *measurements*: "DomoxHeaderPanel.html was read whole 35
times", "410 greps, 31 `sed -n`", "9.8 MB on 403 `read_files` calls". Until this script those numbers were
derived by hand, in throwaway `/tmp` scripts, and thrown away — so nobody could re-run them and no finding
could be checked. That is the anti-pattern this repo already retired for the UML layout, where the numbers
used to come from a throwaway harness and now come from `scripts/uml-diagram-report.py --metrics`.

What it measures, over one stored session transcript
----------------------------------------------------
  * the tool-call mix, per tool name;
  * reads per file: whole-file reads vs ranged reads, and the lines they pulled in — the anti-pattern is a
    *repeat* whole-file read of a file that is already in context;
  * searches: how many queries, which were run 3+ times, and how many hit the output cap;
  * shell: how many `run_commands` calls, how many command strings, and the idiom counts (`grep`, `sed -n`,
    `find`, `mvn`, …) — the counts the steering docs used to narrate;
  * the user's own turns: how many, how many carry a correction marker, and the mode switches.

Usage
-----
  python3 scripts/retro-tool-economy.py                    # the newest session on disk
  python3 scripts/retro-tool-economy.py --list             # the sessions, newest first
  python3 scripts/retro-tool-economy.py --session <id|path>
  python3 scripts/retro-tool-economy.py --top 15 --json

Exit: 0 measured, 2 usage error / no session found.
"""
from __future__ import annotations

import argparse
import collections
import json
import os
import re
import sys
from pathlib import Path

SESSIONS = Path.home() / '.cline' / 'data' / 'sessions'
REPO = Path.cwd()

# A whole-file read is what the anti-pattern is: `read_files` with NEITHER bound set. A ranged read is one
# with either bound; the lines it covered are summed, so "read whole 35×" and "read 200 lines 35×" are
# distinguishable at a glance.
WHOLE = 'whole'
RANGED = 'ranged'

# `grep -c` and friends are counted per *command string*, not per call: one `run_commands` call carrying a
# five-command batch is five commands, which is what a "690 commands" figure means.
IDIOMS = {
    'grep': r'(?<![\w-])grep(?=[\s\'"]|$)',
    'sed -n': r'(?<![\w-])sed\s+-n(?=[\s\'"]|$)',
    'find': r'(?<![\w-])find(?=[\s\'"]|$)',
    'cat': r'(?<![\w-])cat(?=[\s\'"]|$)',
    'tail': r'(?<![\w-])tail(?=[\s\'"]|$)',
    'head': r'(?<![\w-])head(?=[\s\'"]|$)',
    'ls': r'(?<![\w-])ls(?=[\s\'"]|$)',
    'mvn': r'(?<![\w-])mvn(?=[\s\'"]|$)',
    'docker': r'(?<![\w-])docker(?=[\s\'"]|$)',
    'curl': r'(?<![\w-])curl(?=[\s\'"]|$)',
    'python3 -': r'python3\s+-\s*<<',
    'git': r'(?<![\w-])git(?=[\s\'"]|$)',
}

# A user turn that is a CORRECTION rather than a new instruction. Deliberately broad and deliberately
# reported as a *hint*: the count says where to look, the transcript says what happened.
CORRECTION = re.compile(
    r"\b(no[,. ]|nope|wrong|don'?t|doesn'?t|isn'?t|stop|not what|why did|why are|again|"
    r"you (?:did|missed|forgot|broke)|instead|revert|undo|that'?s not)\b", re.I)


def sessions() -> list[Path]:
    """Every session transcript on disk, newest first by mtime."""
    if not SESSIONS.is_dir():
        return []
    return sorted(SESSIONS.glob('*/*.messages.json'), key=lambda p: p.stat().st_mtime, reverse=True)


def resolve(selector: str | None) -> Path | None:
    """`--session` accepts a session id, a session directory, or a path to the messages json."""
    found = sessions()
    if selector is None:
        return found[0] if found else None
    cand = Path(selector)
    if cand.is_file():
        return cand
    if cand.is_dir():
        hit = list(cand.glob('*.messages.json'))
        if hit:
            return hit[0]
    for p in found:
        if p.parent.name == selector or p.stem.split('.')[0] == selector:
            return p
    return None


def rel(path: str) -> str:
    """Repo-relative when the path is inside the repo, so the report reads like the transcript does."""
    try:
        return str(Path(path).resolve().relative_to(REPO))
    except (ValueError, OSError):
        return path


def file_lines(path: str) -> int | None:
    """The file's real length, so a read count can be read as a fraction of the file. None when gone."""
    try:
        with open(path, 'rb') as fh:
            return sum(1 for _ in fh)
    except OSError:
        return None


def read_args(name: str, inp: dict):
    """(path, whole?, lines) for one read tool call, or [] when it reads no file.

    Two tools read files: `read_files` (a list of {path,start_line,end_line}) and the IDE's `read_file`
    (file_path + offset/limit). Anything else returns nothing — a search result is not a read.
    """
    out = []
    if name == 'read_files':
        for f in inp.get('files') or []:
            path = f.get('path')
            if not path:
                continue
            start, end = f.get('start_line'), f.get('end_line')
            whole = start is None and end is None
            lines = None if whole else (end or 0) - (start or 1) + 1
            out.append((path, whole, lines))
    elif name.endswith('read_file'):
        path = inp.get('file_path')
        if path:
            off, lim = inp.get('offset'), inp.get('limit')
            whole = off is None and lim is None
            out.append((path, whole, None if whole else lim))
    return out


def analyse(msgs: list) -> dict:
    """Walk the transcript once, accumulating every figure the report prints."""
    tool_calls = collections.Counter()
    reads = collections.defaultdict(lambda: {WHOLE: 0, RANGED: 0, 'lines': 0})
    queries = collections.Counter()
    idioms = collections.Counter()
    modes = collections.Counter()
    n_search_calls = n_search_bytes = n_capped = 0
    n_shell_calls = n_shell_commands = 0
    n_user_turns = n_corrections = n_assistant = 0

    for m in msgs:
        role = m.get('role')
        blocks = m.get('content') or []
        if role == 'assistant':
            n_assistant += 1
            for c in blocks:
                if not isinstance(c, dict) or c.get('type') != 'tool_use':
                    continue
                name, inp = c.get('name') or '?', c.get('input') or {}
                tool_calls[name] += 1
                for path, whole, lines in read_args(name, inp):
                    bucket = reads[path]
                    bucket[WHOLE if whole else RANGED] += 1
                    if lines:
                        bucket['lines'] += lines
                if name == 'search_codebase':
                    n_search_calls += 1
                    for q in inp.get('queries') or []:
                        queries[str(q)] += 1
                elif name == 'run_commands':
                    n_shell_calls += 1
                    for cmd in inp.get('commands') or []:
                        n_shell_commands += 1
                        for label, pat in IDIOMS.items():
                            if re.search(pat, cmd):
                                idioms[label] += 1
        elif role == 'user':
            for c in blocks:
                if not isinstance(c, dict):
                    continue
                if c.get('type') == 'text':
                    text = c.get('text') or ''
                    n_user_turns += 1
                    found = re.search(r'<user_input mode="([^"]+)"', text)
                    modes[found.group(1) if found else 'unknown'] += 1
                    if CORRECTION.search(text):
                        n_corrections += 1
                elif c.get('type') == 'tool_result' and c.get('name') == 'search_codebase':
                    for item in c.get('content') or []:
                        if not isinstance(item, dict):
                            continue
                        res = item.get('result') or ''
                        n_search_bytes += len(res.encode('utf-8', 'ignore'))
                        if 'truncat' in res.lower():
                            n_capped += 1

    return dict(tool_calls=tool_calls, reads=reads, queries=queries, idioms=idioms, modes=modes,
                n_search_calls=n_search_calls, n_search_bytes=n_search_bytes, n_capped=n_capped,
                n_shell_calls=n_shell_calls, n_shell_commands=n_shell_commands,
                n_user_turns=n_user_turns, n_corrections=n_corrections, n_assistant=n_assistant)


def human(n: float) -> str:
    for unit in ('B', 'KB', 'MB', 'GB'):
        if n < 1024 or unit == 'GB':
            return f'{n:.0f} {unit}' if unit == 'B' else f'{n:.1f} {unit}'
        n /= 1024
    return f'{n:.1f} GB'


def report(path: Path, data: dict, top: int) -> dict:
    """Print the economy table and return the same figures as a dict (for --json)."""
    msgs = data['messages']
    a = analyse(msgs)
    reads, queries = a['reads'], a['queries']

    # The anti-pattern list: a file read WHOLE more than once, worst first. A first whole read is normal;
    # the second is the one that should have been a range.
    repeat_whole = sorted(((p, b) for p, b in reads.items() if b[WHOLE] >= 2),
                          key=lambda kv: kv[1][WHOLE], reverse=True)
    by_lines = sorted(reads.items(), key=lambda kv: kv[1]['lines'], reverse=True)
    repeated_q = sorted(((q, n) for q, n in queries.items() if n >= 3), key=lambda kv: kv[1], reverse=True)

    print(f"session    : {path.parent.name}")
    print(f"transcript : {human(path.stat().st_size)}, {len(msgs)} messages "
          f"({a['n_assistant']} assistant, {len(msgs) - a['n_assistant']} user)")
    print(f"user turns : {a['n_user_turns']} — {a['n_corrections']} carry a correction marker; "
          f"modes: {', '.join(f'{k}={v}' for k, v in a['modes'].most_common())}")
    print(f"tool calls : {sum(a['tool_calls'].values())} — "
          + ' | '.join(f'{k} {v}' for k, v in a['tool_calls'].most_common(8)))

    n_read_calls = sum(v for k, v in a['tool_calls'].items() if k == 'read_files' or k.endswith('read_file'))
    total_lines = sum(b['lines'] for b in reads.values())
    whole_total = sum(b[WHOLE] for b in reads.values())
    print(f"\nREADS  {n_read_calls} call(s), {len(reads)} distinct file(s) — {whole_total} whole-file "
          f"read(s), {total_lines} lines pulled in by ranged reads (~{human(total_lines * 45)})")
    print("  whole-file reads of a file read whole 2+ times — the region-read anti-pattern:")
    for p, b in repeat_whole[:top]:
        n = file_lines(p)
        size = f'{n} lines' if n is not None else 'gone'
        print(f"    whole {b[WHOLE]:>3}  ranged {b[RANGED]:>3}  {rel(p):<58} ({size})")
    if not repeat_whole:
        print("    (none — every file was read whole at most once)")
    print("  most lines pulled in:")
    for p, b in by_lines[:top]:
        print(f"    {b['lines']:>7} lines  whole {b[WHOLE]:>3}  ranged {b[RANGED]:>3}  {rel(p)}")

    print(f"\nSEARCHES  {a['n_search_calls']} call(s), {sum(queries.values())} quer(ies), "
          f"{human(a['n_search_bytes'])} of results, {a['n_capped']} cap-hit(s)")
    if repeated_q:
        print("  run 3+ times (a query already run is already run):")
        for q, n in repeated_q[:top]:
            print(f"    {n:>3}×  {q[:90]}")
    else:
        print("  (no query repeated 3+ times)")

    print(f"\nSHELL  {a['n_shell_calls']} call(s), {a['n_shell_commands']} command(s) "
          f"({a['n_shell_commands'] / max(a['n_shell_calls'], 1):.1f} per call)")
    print("  " + ' · '.join(f'{k} {v}' for k, v in a['idioms'].most_common()))

    return dict(session=path.parent.name, messages=len(msgs), user_turns=a['n_user_turns'],
                corrections=a['n_corrections'], modes=dict(a['modes']), tool_calls=dict(a['tool_calls']),
                reads={rel(p): b for p, b in reads.items()}, repeated_queries=dict(repeated_q),
                search_calls=a['n_search_calls'], search_bytes=a['n_search_bytes'], cap_hits=a['n_capped'],
                shell_calls=a['n_shell_calls'], shell_commands=a['n_shell_commands'],
                idioms=dict(a['idioms']))


def main(argv: list) -> int:
    ap = argparse.ArgumentParser(description="Measure a stored session transcript's tool economy.")
    ap.add_argument('--session', help='session id, session directory, or path to *.messages.json')
    ap.add_argument('--list', action='store_true', help='list the sessions on disk, newest first, and exit')
    ap.add_argument('--top', type=int, default=10, help='rows per section (default 10)')
    ap.add_argument('--json', action='store_true', help='emit the figures as JSON instead of a table')
    args = ap.parse_args(argv)

    if args.list:
        found = sessions()
        if not found:
            print(f'no session transcript under {SESSIONS}', file=sys.stderr)
            return 2
        for p in found:
            print(f'{p.parent.name}\t{human(p.stat().st_size)}\t{p}')
        return 0

    path = resolve(args.session)
    if path is None:
        print(f'no session transcript found (looked under {SESSIONS})', file=sys.stderr)
        return 2
    with open(path, encoding='utf-8') as fh:
        data = json.load(fh)
    if args.json:
        json.dump(report(path, data, args.top), sys.stdout, indent=2)
        print()
    else:
        report(path, data, args.top)
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
