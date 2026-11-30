# DoMoX MCP server — authoring reference

How a **tool / prompt / resource** is added to this app's MCP endpoint, and the traps that each cost a
cycle. **Verified 2026-11** by reading the jars in `~/.m2` (not from memory or from the Spring AI
docs, which describe a different package) and by live probing of a running instance with
`scripts/mcp.py`.

This file is about *authoring*. The review pipeline's *usage* of these tools is a different document:
`.clinerules/memory-bank/workflows/mcp-review-pipeline.md` (pass 1 — driver, decisions pre-flight,
per-pass SQL) and `mcp-subdomain-pass.md` (pass 2). The umbrella view is the
`review-and-assemble-model` skill.

## 1. Where the code lives

| What | Where |
|---|---|
| MCP members (the annotated classes) | `domox-webapp/src/main/java/domox/webapp/mcp/` — `ReviewMcpTools`, `SubDomainMcpTools`, `OntologyReviewMcpTools`, `AnalysisPatternsMcp`, `McpReason` |
| Server identity + transport | `domox-webapp/src/main/resources/application.yml` → `spring.ai.mcp.server.*` |
| The starter | `domox-webapp/pom.xml` → `org.springframework.ai:spring-ai-starter-mcp-server-webmvc` (version = `spring-ai.version` in the root pom) |
| Skill text served over MCP | `domox-webapp/src/main/resources/mcp/skills/*.md` (see §5 — it **must** live under `src/main/resources`) |
| Probe a running server | `scripts/mcp.py` (§6) |

## 2. The annotations — package, and which four do anything

**They are NOT `org.springframework.*`.** The annotations live in
`org.springaicommunity.mcp.annotation`, in the artifact `org.springaicommunity:mcp-annotations`
(resolved 0.9.0 here). Note the group is `org.springaicommunity`, while the starter is
`org.springframework.ai` — two different groups, which is what makes the wrong import so easy to
write. Importing `org.springframework.ai.mcp.annotation.*` compiles nowhere.

**They are in no pom.** `domox-webapp/pom.xml` declares only
`spring-ai-starter-mcp-server-webmvc`; `mcp-annotations` arrives transitively. So `grep -r McpTool
**/pom.xml` finding nothing is *not* evidence that the annotations are unavailable — pin the artifact
only if the transitive version ever needs overriding.

**Only four are server-scanned.** `McpServerAnnotationScannerAutoConfiguration` registers a bean
post-processor for exactly this set:

```java
private static final Set<Class<? extends Annotation>> SERVER_MCP_ANNOTATIONS =
        Set.of(McpTool.class, McpResource.class, McpPrompt.class, McpComplete.class);
```

Everything else in the package is **client-side**: `McpElicitation`, `McpSampling`, `McpLogging`,
`McpProgress`/`McpProgressToken` (used *inside* a tool to call back to the calling client),
`McpMeta`, `McpArg` (a prompt argument — §4.2), the `Mcp*ListChanged` notification annotations, and
`McpToolParam`. Annotating a method with one of those registers **nothing** and fails silently.

| Annotation | On | Attributes that matter here |
|---|---|---|
| `@McpTool` | a method | `name` (defaults to the method name), `title`, `description`, `generateOutputSchema`, nested `@McpAnnotations` (hints: `readOnlyHint`, `idempotentHint`, …) |
| `@McpToolParam` | a **parameter** of an `@McpTool` method | `description`, `required` (default `true`) |
| `@McpPrompt` | a method | `name`, `title`, `description` |
| `@McpArg` | a **parameter** of an `@McpPrompt` method | `name`, `description`, `required` (default **`false`**) |
| `@McpResource` | a method | `uri`, `name`, `title`, `description`, `mimeType` (default `text/plain`) |
| `@McpComplete` | a method | `prompt` (completes a prompt argument) or `uri` (completes a resource-template URI) |

## 3. Registration is automatic — there is no wiring code

`McpServerAnnotationScannerAutoConfiguration` (in `spring-ai-autoconfigure-mcp-server-common`, listed
in that jar's `AutoConfiguration.imports`) scans the **Spring context** for beans carrying one of the
four annotations and publishes them on the endpoint. Concretely, for a new member you need:

1. a class annotated `@org.springframework.stereotype.Component` in `domox.webapp.mcp` (component
   scanning already covers that package — see the existing members), and
2. the annotated method.

Nothing else: no `@Bean`, no registry, no config property. The one switch is
`spring.ai.mcp.server.annotation-scanner.enabled` (default `true`) — set it to `false` and **every**
tool, prompt and resource disappears at once.

**Do not accept "the tools show in the Wicket UI" as evidence.** That is Causeway's own UI and is
unrelated to MCP registration; the two share the domain services, not the endpoint. Probe the
endpoint (§6).

## 4. Recipes

### 4.1 A tool

```java
@McpTool(name = "listUnassignedClassCandidates",
         title = "List unassigned class candidates",
         description = "…what it returns, and when to call it…")
public List<CandidateView> listUnassigned(
        @McpToolParam(description = "Maximum rows to return.") int limit) { … }
```

- **`description` is the whole interface.** The model sees the name, the description and the JSON
  schema — never the body. State the *shape* of the result and the *when*, not the implementation.
- **Parameter names survive because of a root-pom property**: `maven.compiler.parameters=true` keeps
  `-parameters` on, so an unannotated parameter still lands in the schema under its declared name.
  Drop that property and every tool argument is called `arg0`.
- **A record return value is serialised as JSON**; `generateOutputSchema = true` adds an output
  schema. The existing members return records/DTOs and let the default apply.
- **`@McpAnnotations(readOnlyHint = …)` is a hint only** — clients may ignore it, and a write tool
  should still validate its inputs (see `McpReason`: a blank `reason` is refused).

### 4.2 A prompt

```java
@McpPrompt(name = "analysis-patterns", title = "Fowler Analysis Patterns",
           description = "…what to read it for…")
public String analysisPatternsPrompt() throws IOException { return skillText(); }
```

A `String` return is the prompt's message content. Prompt **arguments** are declared with `@McpArg`
on parameters (note `required` defaults to **`false`** here, the opposite of `@McpToolParam`), and a
prompt can be given an argument-completion method via `@McpComplete(prompt = "…")`.

### 4.3 A resource

```java
@McpResource(uri = "domox://skills/analysis-patterns",
             name = "analysis-patterns",
             title = "Fowler Analysis Patterns",
             description = "Fowler's analysis patterns for domain-model review (Markdown).",
             mimeType = "text/markdown")
public String analysisPatternsResource() throws IOException { return skillText(); }
```

The `uri` is **this app's own scheme** (`domox://…`) — it is an identifier, not a fetchable URL, and
nothing dereferences it. `mimeType` defaults to `text/plain`; set `text/markdown` for Markdown so a
client renders rather than escapes it.

## 5. Bundled text (a skill the server serves) — two traps

**It must live under `src/main/resources`.** The root pom's resource block copies everything in
`src/main/resources` into `target/classes` (and the jar) unfiltered; a file placed under
`.clinerules/`, `docs/` or `scripts/` is **never packaged**, so the MCP call fails on a running
instance with an `IOException` at call time — not at build time. That is why the analysis-patterns
skill sits at `domox-webapp/src/main/resources/mcp/skills/analysis-patterns.md`.

**The annotation scanner only records the *method*.** It never opens the resource. A renamed or
missing file is therefore invisible to the build, and only the running server's response shows it.
`AnalysisPatternsMcpTest` is the cheap local half: the path on the classpath, a size floor, the
declared `@McpPrompt`/`@McpResource`, and that prompt and resource return the *same* text.

**Two copies drift.** The same text is also a Cline skill outside the repo
(`~/.agents/skills/analysis-patterns/SKILL.md`, which the agent reads while reviewing), while MCP
clients read the bundled copy. They are kept byte-identical — **frontmatter included** — and
`AnalysisPatternsMcpTest#matchesTheClineSkill_whenThatCopyIsPresent` compares them (skipped when the
home-directory file is absent, so CI and other checkouts do not fail). The guard is *post-hoc*: it
fires after an edit, not before. **The structural alternative — make one file a symlink to the other
and delete the guard — was considered and deliberately declined (2026-11):** the global skill is
shared by every project on this machine, and pointing it into this repo would break it the moment the
repo moves or is renamed. Keep the guard; revisit the symlink only if the drift actually bites.

## 6. Probing a running server

Do **not** hand-roll `curl` + SSE-unwrapping again — the recipe is in
`.clinerules/memory-bank/workflows/mcp-review-pipeline.md` §7, and it is packaged as a script:

```shell
bash scripts/verify-boot.sh                     # a throwaway instance on :8082 (waits until serving)
python3 scripts/mcp.py list                     # tools / prompts / resources, one line each
python3 scripts/mcp.py call nextCandidateForReview
python3 scripts/mcp.py prompt analysis-patterns | head -20
python3 scripts/mcp.py read domox://skills/analysis-patterns --out /tmp/skill.md
python3 scripts/mcp.py raw prompts/list         # the unparsed JSON-RPC result
```

Env: `DOMOX_URL` (default `http://localhost:8080`). The script performs one `initialize`, keeps the
`Mcp-Session-Id` for every later call in the same process, and unwraps the SSE `data:` lines.

### The endpoint, in the four facts that matter

| Fact | Value |
|---|---|
| Endpoint | `POST http://localhost:8080/mcp` (STREAMABLE = **SSE** responses) |
| Transport key | `spring.ai.mcp.server.protocol: STREAMABLE` in `application.yml` — **`protocol`**, not `transport` |
| `404` on `/mcp` | that key is missing/wrong → the auto-configuration's `@ConditionalOnProperty` does not match (see `mcp-review-pipeline.md` §3) |
| Session | the `Mcp-Session-Id` **response header** of `initialize`, replayed on every later call |

Headers that work: `Content-Type: application/json`, `Accept: application/json, text/event-stream`,
`MCP-Protocol-Version: 2024-11-05`. Method names: `tools/list`, `tools/call`, `prompts/list`,
`prompts/get`, `resources/list`, `resources/read`. A successful JSON-RPC reply arrives inside SSE
`data:` lines — that unwrapping is the part worth not repeating by hand.

## 7. Gotchas, in one list

- [ ] Annotations are `org.springaicommunity.mcp.annotation.*` — **not** `org.springframework.*`.
- [ ] `mcp-annotations` is in **no pom**; it is transitive via the starter. That is expected.
- [ ] Only `McpTool`, `McpResource`, `McpPrompt`, `McpComplete` are scanned. Everything else in the
      package is client-side and registers nothing.
- [ ] Registration is automatic; the class must be a Spring `@Component` in a scanned package.
- [ ] `spring.ai.mcp.server.annotation-scanner.enabled=false` removes **all** members at once.
- [ ] `spring.ai.mcp.server.protocol` (not `transport`) — the wrong key is a `/mcp` 404.
- [ ] Skill text under `src/main/resources` or it never ships; a missing file fails at call time.
- [ ] Tool parameter names need `maven.compiler.parameters=true` (root pom) — else `arg0`.
- [ ] `@McpArg.required` defaults to `false`; `@McpToolParam.required` defaults to `true`.
- [ ] Prove a change by probing the endpoint (`scripts/mcp.py`), never by the Wicket UI.
