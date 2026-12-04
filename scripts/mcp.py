#!/usr/bin/env python3
"""Minimal MCP client for live checks against a running DoMoX instance.

Why: probing the MCP endpoint by hand means re-writing the same urllib boilerplate every time —
`initialize`, scrape the `Mcp-Session-Id` response header, replay it on every later call, then
unwrap the SSE `data:` lines before the JSON-RPC result is even visible.  One session did that three
times.  This is the same service `scripts/ro.py` performs for the RestfulObjects API, for the
`/mcp` endpoint.

Usage:
  scripts/mcp.py list                       # tools + prompts + resources, one line each
  scripts/mcp.py tools|prompts|resources    # just one of the three lists
  scripts/mcp.py call   <tool>  [name=value ...] [--json '{"…":…}'] [--out FILE]
  scripts/mcp.py prompt <name>  [name=value ...] [--out FILE]
  scripts/mcp.py read   <uri>                    [--out FILE]
  scripts/mcp.py raw    <method> ['{json params}'] [--out FILE]

  e.g. scripts/mcp.py call nextCandidateForReview
       scripts/mcp.py call rejectCandidate candidateId=6777 rationale=DUPLICATE reason='dup of 6640'
       scripts/mcp.py prompt ddd --out /tmp/ddd.md          # any skill id: ddd | identify-subdomains
       scripts/mcp.py prompt domain-modeling-skills | wc -l  # all skills, one payload
       scripts/mcp.py read domox://skills | head -20        # domox://skills/analysis-patterns, /ddd, …
       scripts/mcp.py raw prompts/list

Argument values are strings by default; a value that looks like a whole number is sent as a JSON
number, because the tool's schema types it (`candidateId`) and a string is rejected.  `--json`
bypasses name=value entirely and sends the object as written — the way to reach a nested or
non-string argument.  `--out FILE` writes the payload to FILE and prints its size instead of dumping
it, so a 10 kB skill does not land in a transcript.

Env: DOMOX_URL (default http://localhost:8080).
"""
import json
import os
import sys
import urllib.error
import urllib.request

BASE = os.environ.get("DOMOX_URL", "http://localhost:8080").rstrip("/")
ENDPOINT = BASE + "/mcp"
PROTOCOL = "2024-11-05"


class McpError(Exception):
    pass


def post(payload, session=None):
    """POST one JSON-RPC message; return (the envelope, the session id)."""
    req = urllib.request.Request(ENDPOINT, data=json.dumps(payload).encode(), method="POST")
    req.add_header("Content-Type", "application/json")
    # STREAMABLE answers over SSE, so the accept header must offer it or the server replies 406.
    req.add_header("Accept", "application/json, text/event-stream")
    req.add_header("MCP-Protocol-Version", PROTOCOL)
    if session:
        req.add_header("Mcp-Session-Id", session)
    try:
        with urllib.request.urlopen(req) as r:
            body = r.read().decode()
            sid = r.headers.get("Mcp-Session-Id") or session
    except urllib.error.HTTPError as e:
        detail = e.read().decode()[:400]
        if e.code == 404:
            raise McpError("HTTP 404 on %s — the MCP endpoint is not registered. Check that "
                           "spring.ai.mcp.server.protocol=STREAMABLE is in application.yml (it is "
                           "'protocol', not 'transport'). %s" % (ENDPOINT, detail))
        raise McpError("HTTP %d: %s" % (e.code, detail))
    return unwrap(body), sid


def unwrap(body):
    """The JSON-RPC envelope from an SSE body, or from a plain JSON body."""
    try:
        return json.loads(body)
    except ValueError:
        pass
    # SSE: the result rides in `data:` lines; take the last one that parses.
    for line in reversed(body.splitlines()):
        if line.startswith("data:"):
            try:
                return json.loads(line[len("data:"):].strip())
            except ValueError:
                continue
    raise McpError("no JSON-RPC envelope in the response: %s" % body[:400])


class Client:
    """One `initialize` per process; the session id is replayed on every later call."""

    def __init__(self):
        self.session = None
        self.next_id = 1

    def open(self):
        reply, self.session = post({
            "jsonrpc": "2.0", "id": self.next_id, "method": "initialize",
            "params": {"protocolVersion": PROTOCOL, "capabilities": {},
                       "clientInfo": {"name": "mcp.py", "version": "1.0"}}})
        if "error" in reply:
            raise McpError("initialize failed: %s" % reply["error"])
        if not self.session:
            raise McpError("no Mcp-Session-Id in the initialize response")
        return reply["result"]

    def rpc(self, method, params=None):
        self.next_id += 1
        reply, self.session = post({"jsonrpc": "2.0", "id": self.next_id, "method": method,
                                    "params": params if params is not None else {}}, self.session)
        if "error" in reply:
            raise McpError("%s: %s" % (method, reply["error"]))
        return reply.get("result", {})


def take_out(args):
    """Split `--out FILE` off the argument list."""
    out = None
    if "--out" in args:
        i = args.index("--out")
        out = args[i + 1] if i + 1 < len(args) else None
        if out is None:
            raise McpError("--out needs a file name")
        args = args[:i] + args[i + 2:]
    return args, out


def emit(text, out):
    if out is None:
        print(text, end="" if text.endswith("\n") else "\n")
    else:
        with open(out, "w", encoding="utf-8") as f:
            f.write(text)
        print("wrote %s (%d bytes)" % (out, len(text)))


def arguments(args):
    """`name=value …` into a JSON object; a whole-number value becomes a JSON number."""
    if "--json" in args:
        i = args.index("--json")
        return json.loads(args[i + 1])
    obj = {}
    for arg in args:
        if "=" not in arg:
            raise McpError("expected name=value, got '%s' (use --json for a non-string argument)" % arg)
        name, value = arg.split("=", 1)
        obj[name] = int(value) if value.lstrip("-").isdigit() else value
    return obj


def cmd_list(client, args, out):
    lines = []
    for method, key, label in (("tools/list", "tools", "tool"),
                               ("prompts/list", "prompts", "prompt"),
                               ("resources/list", "resources", "resource")):
        items = client.rpc(method).get(key) or []
        lines.append("--- %ss (%d) ---" % (label, len(items)))
        for it in items:
            target = it.get("uri") or ""
            desc = (it.get("description") or "").strip().replace("\n", " ")
            lines.append("  %-32s %-34s %s" % (it.get("name"), target, desc[:70]))
    emit("\n".join(lines), out)


def cmd_one(client, method, key, args, out):
    args, out = take_out(args)
    items = client.rpc(method).get(key) or []
    emit("\n".join(json.dumps(it, indent=1) for it in items), out)


def text_of(result):
    """The text of a tools/call or prompts/get result."""
    parts = []
    for item in result.get("content") or []:
        if item.get("type") == "text":
            parts.append(item.get("text", ""))
        else:
            parts.append(json.dumps(item))
    for message in result.get("messages") or []:
        content = message.get("content") or {}
        parts.append(content.get("text", json.dumps(content)))
    return "\n".join(parts)


def cmd_call(client, args, out):
    args, out = take_out(args)
    if not args:
        raise McpError("call needs a tool name")
    result = client.rpc("tools/call", {"name": args[0], "arguments": arguments(args[1:])})
    if result.get("isError"):
        print("tool error: %s" % text_of(result), file=sys.stderr)
        sys.exit(1)
    emit(text_of(result), out)


def cmd_prompt(client, args, out):
    args, out = take_out(args)
    if not args:
        raise McpError("prompt needs a name")
    emit(text_of(client.rpc("prompts/get", {"name": args[0], "arguments": arguments(args[1:])})), out)


def cmd_read(client, args, out):
    args, out = take_out(args)
    if not args:
        raise McpError("read needs a uri")
    contents = client.rpc("resources/read", {"uri": args[0]}).get("contents") or []
    if not contents:
        raise McpError("no contents for %s" % args[0])
    emit("\n".join(c.get("text", json.dumps(c)) for c in contents), out)


def cmd_raw(client, args, out):
    args, out = take_out(args)
    if not args:
        raise McpError("raw needs a method name, e.g. tools/list")
    params = json.loads(args[1]) if len(args) > 1 else None
    emit(json.dumps(client.rpc(args[0], params), indent=1), out)


COMMANDS = {
    "list": cmd_list,
    "tools": lambda c, a, o: cmd_one(c, "tools/list", "tools", a, o),
    "prompts": lambda c, a, o: cmd_one(c, "prompts/list", "prompts", a, o),
    "resources": lambda c, a, o: cmd_one(c, "resources/list", "resources", a, o),
    "call": cmd_call,
    "prompt": cmd_prompt,
    "read": cmd_read,
    "raw": cmd_raw,
}

if len(sys.argv) < 2 or sys.argv[1] not in COMMANDS:
    print(__doc__)
    sys.exit(2)

try:
    client = Client()
    server = client.open()
    info = server.get("serverInfo", {})
    print("server: %s %s  (session %s)" % (info.get("name"), info.get("version"), client.session),
          file=sys.stderr)
    COMMANDS[sys.argv[1]](client, sys.argv[2:], None)
except McpError as e:
    print("mcp.py: %s" % e, file=sys.stderr)
    sys.exit(1)
except urllib.error.URLError as e:
    print("mcp.py: cannot reach %s — %s (is the app running? try scripts/verify-boot.sh)"
          % (ENDPOINT, e.reason), file=sys.stderr)
    sys.exit(1)
