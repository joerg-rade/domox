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
| MCP members (the annotated classes) | `domox-webapp/src/main/java/domox/webapp/mcp/` — tools `ReviewMcpTools`, `SubDomainMcpTools`, `OntologyReviewMcpTools`; skill servers `AnalysisPatternsMcp`, `DddMcp`, `IdentifySubdomainsMcp`, `EnterpriseDomainModelingMcp`, `DomainModelingSkillsMcp`; plus `McpReason` and the `McpSkills` registry (§5) |
| Server identity + transport | `domox-webapp/src/main/resources/application.yml` → `spring.ai.mcp.server.*` |
| The starter | `domox-webapp/pom.xml` → `org.springframework.ai:spring-ai-starter-mcp-server-webmvc` (version = `spring-ai.version` in the root pom) |
| Skill text served over MCP | `domox-webapp/src/main/resources/mcp/skills/*.md`, one file per skill, the set listed by `McpSkills` (see §5 — it **must** live under `src/main/resources`) |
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

**The skills, and where each is addressed.** One Markdown file per skill, each named once in `McpSkills`
(`ALL`, in reading order), so a per-skill class and the combined endpoint cannot disagree about a path:

| Skill (`id` = prompt name) | Classpath file | Resource URI |
|---|---|---|
| `analysis-patterns` | `mcp/skills/analysis-patterns.md` | `domox://skills/analysis-patterns` |
| `pattern-catalogue` | `domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md` | `domox://skills/pattern-catalogue` |
| `ddd` | `mcp/skills/ddd.md` | `domox://skills/ddd` |
| `identify-subdomains` | `mcp/skills/identify-subdomains.md` | `domox://skills/identify-subdomains` |
| `identify-subdomains/identification-catalogue` | `mcp/skills/identify-subdomains-identification-catalogue.md` | `domox://skills/identify-subdomains/references/identification-catalogue` |
| `enterprise-domain-modeling` | `mcp/skills/enterprise-domain-modeling.md` | `domox://skills/enterprise-domain-modeling` |

**Each skill is served twice, and the two must agree.** A skill class declares an `@McpPrompt` and an
`@McpResource` whose methods both read the *same* file (through `McpSkills#read`), because clients differ
in what they will fetch — a prompt is user-invokable context, a resource is addressable by URI. Two
entries are served as a **resource only**, because each is a *reference* to consult rather than a
prompt to invoke: the identification catalogue (a reference of the identify-subdomains skill — which is
also what makes the relative link inside that skill resolve on the endpoint) and the **pattern
catalogue**. The pattern catalogue is the one skill whose file lives outside
`domox-webapp/src/main/resources`: it ships in `domox-domain` (at
`domox-domain/src/main/resources/domox/patterns/pattern-catalogue.md`) because its reader,
`SkillNormalisation`, is a domain service and a domain module cannot read a webapp resource. A
dependency's classpath resource is on this module's classpath too, so the same `McpSkills#read` serves
it; the path is owned by `PatternCatalogue#RESOURCE` rather than repeated.

**The combined endpoint is the concatenation, not a second copy.** `DomainModelingSkillsMcp` publishes
`domain-modeling-skills` (a prompt, and the `domox://skills` resource): `McpSkills#readAll()`, every file
in `ALL` under a `## Skill: <id>` heading, so a client can split the payload and the order is
deterministic. Adding a skill is therefore one entry in `ALL` plus its own class — the combined payload
follows on its own.

**It must live under `src/main/resources`.** The root pom's resource block copies everything in
`src/main/resources` into `target/classes` (and the jar) unfiltered; a file placed under
`.clinerules/`, `docs/` or `scripts/` is **never packaged**, so the MCP call fails on a running
instance with an `IOException` at call time — not at build time. That is why the analysis-patterns
skill sits at `domox-webapp/src/main/resources/mcp/skills/analysis-patterns.md`.

**The annotation scanner only records the *method*.** It never opens the resource. A renamed or
missing file is therefore invisible to the build, and only the running server's response shows it.
`AnalysisPatternsMcpTest` and `DomainModelingSkillsMcpTest` are the cheap local half: the path on the
classpath, a size floor, the declared `@McpPrompt`/`@McpResource`, and that prompt and resource return
the *same* text. The latter spells every path out instead of reading `McpSkills`, so a registry drift is
**caught** rather than mirrored.

**Two copies drift.** The same text is also a Cline skill outside the repo
(`~/.agents/skills/<id>/SKILL.md`, which the agent reads while reviewing), while MCP
clients read the bundled copy. They are kept byte-identical — **frontmatter included** — and compared by
`AnalysisPatternsMcpTest#matchesTheClineSkill_whenThatCopyIsPresent` (analysis-patterns) and
`DomainModelingSkillsMcpTest#matchesTheClineSkills_whenThoseCopiesArePresent` (the four others, skipped when the
home-directory files are absent, so CI and other checkouts do not fail). The guard is *post-hoc*: it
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
python3 scripts/mcp.py prompt ddd | head -20               # any skill id from §5's table
python3 scripts/mcp.py prompt domain-modeling-skills | wc -l   # all of them, one payload
python3 scripts/mcp.py read domox://skills/analysis-patterns --out /tmp/skill.md
python3 scripts/mcp.py read domox://skills --out /tmp/skills.md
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
- [ ] A skill's prompt and resource must read the **same** file; the combined `domox://skills` is
      `McpSkills#readAll()`, never a second copy of the text.
- [ ] Prove a change by probing the endpoint (`scripts/mcp.py`), never by the Wicket UI.
