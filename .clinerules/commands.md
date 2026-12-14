# Environment Setup Rules

Whenever executing terminal commands that require Java, Maven, or SDKMAN binaries:
1. Always source SDKMAN before running Maven or Java commands.
2. Prefer this shell-execution scaffold that works whether or not `.sdkmanrc` exists:
   ```shell
   source "$HOME/.sdkman/bin/sdkman-init.sh" && sdk env || true && mvn <command>
   ```
   The `|| true` prevents failure when the repo does not have a `.sdkmanrc` file.
   Note: there is NO `.sdkmanrc` in this repo, so `sdk env` always falls back to the SDKMAN
   default JDK — do not assume a pinned version.

# Repo Map (navigation)

Before searching the codebase, jump straight to the right steer/doc for common tasks.

**Rule-file partitioning:** `.clinerules/*.md` (top level) = always-active DoMoX steering — kept
small, because every line here is paid for on **every** turn;
`.clinerules/memory-bank/technical/` = DoMoX-specific tech references (loaded on demand);
`.clinerules/memory-bank/workflows/` = task-type runbooks (loaded on demand);
`.clinerules/skills/` = skills; `~/.clinerules/` = generic cross-project tech references
(causeway, maven) — user-global Cline rules directory, loaded for every project.

**The forbidden-command list is the top level's other always-active file** — `.clinerules/00-forbidden.md`,
split out of this file and named `00-` so it sorts first: an irreversible command is the one rule a
session must read *before* it acts, not after it has read a map this long. (This sentence used to carry a
literal line count, which was stale the moment the map grew — a number nobody notices going wrong.)

**Where a doc belongs** — a runbook that fires for one task type (the candidate-review pass, the
sub-domain pass) is branch material, so it lives in `memory-bank/workflows/`, not at the top
level; the top level keeps only the pointer that says when to open it. Adding a workflow = two
edits: the file under `memory-bank/workflows/`, and one line here.

- **A word in these docs you are not sure of** (`slug`, `no-op`, `normalization`, `prose`, `guardrail`,
  `fixture`, `drift`, …) → `.clinerules/memory-bank/technical/GLOSSARY.md` — one table row per term
  (A–Z), plus how to read this file's conventions (`→`, `§N`, a claim in the bullet's first bold words).
- **A retro's numbers, or this session's own tool economy** → `python3 scripts/retro-tool-economy.py`
  (`--list` for the sessions on disk, `--session <id>`, `--top N`, `--json`). It measures the stored
  transcript — whole-vs-ranged reads per file, the tool-call mix, queries run 3+ times, cap-hits, shell
  idioms — so a finding's figures are **reproducible** instead of derived by hand in a throwaway `/tmp`
  script and thrown away.

- **Causeway annotations & conventions** (e.g. `@DomainObject(editing = Editing.ENABLED)`) →
  `~/.clinerules/causeway.md` (user-global reference; full reference:
  `docs/causeway/causeway-annotations.md`; DoMoX metamodel guardrail: `CODING_STANDARDS.md` §1)
- **Module layout / build** → `.clinerules/memory-bank/technical/MAVEN.md` (DoMoX build facts;
  full reference: `docs/maven/maven-best-practices.md`); generic Maven caveats (build-cache key
  trap) → `~/.clinerules/maven.md`
- **Persistence / schema / JPA field migration** (TABLE_PER_CLASS trap, `create-tables.sql`,
  drift check) → `.clinerules/memory-bank/technical/SCHEMA.md`
- **Candidate review → sub-domain partition → class icons → model assembly, and ontology grounding
  over MCP** (approve/reject candidates, assign & classify sub-domains, set each class's semantic
  icon, ground a term against the Fuseki vocabularies, re-measure the UML model) → the
  `review-and-assemble-model` skill (`.clinerules/skills/review-and-assemble-model.md`) — it is the
  entry point and the map; open it *before* touching the review tools, not mid-run. Its wiring detail:
  `.clinerules/memory-bank/workflows/mcp-review-pipeline.md` (pass 1 — session driver, decisions
  pre-flight, the `/mcp` 404 fix, per-pass verification SQL),
  `.clinerules/memory-bank/workflows/mcp-subdomain-pass.md` (pass 2 — the evidence chain, the eight
  `SubDomainMcpTools`; generic method → the `identify-subdomains` skill) and
  `.clinerules/memory-bank/workflows/mcp-icon-pass.md` (pass 3 — the `ClassIcon` vocabulary, the
  filtered-model scope and SQL). The **open Review-pipeline
  TODOs (TODO-01, 03–08) joined to the full per-pass method, policies, driver, SQL and source map** →
  `docs/scratch_pad/REVIEW_PLAYBOOK.md` — the consolidated one-file entry point; it is *derived*, so its
  §8 source map names what owns each fact.
- **MCP server — authoring a tool / prompt / resource** → `.clinerules/memory-bank/technical/MCP.md`
  (verified: the annotations are `org.springaicommunity.mcp.annotation.*`, only `McpTool`/`McpResource`/
  `McpPrompt`/`McpComplete` are scanned, registration is automatic, the `protocol` key, the
  `src/main/resources` packaging rule for bundled skill text, and `scripts/mcp.py` to probe a running
  server). The skills the server serves, each as a prompt *and* a resource: `analysis-patterns`, `ddd`,
  `identify-subdomains` (+ its identification catalogue), `enterprise-domain-modeling`, and
  `domain-modeling-skills` (all of them in one payload). *Using* the review tools is the runbook above,
  not this.
- **Domain-modeling (CRC) extraction rules** → `.clinerules/crc_domain_modeling_guide.md` (full guide: `docs/domain-modeling/crc-guide.md`)
- **Reviewing the model *by hand* (the human half of the review pipeline)** → `docs/domain-modeling/reviewer-guide.md` — what each review step decides, the Causeway-UI ↔ MCP decision table, the required reason and the `WRONG_CANDIDATE_TYPE`/`NOT_RELEVANT` boundary, and the `Offering` bounded-context two-step. The *agent* path is the `review-and-assemble-model` skill above; this is the same gate for a person.
- **Run the app & confirm boot** → use `bash scripts/run-app.sh [--spring.args…]`. It does the three
  things that are easy to get wrong, in order: (1) `install`s `domox-domain`/`domox-adapter` into
  `~/.m2` first, (2) starts `spring-boot:run` with the **REPO ROOT** as the working directory
  (EclipseLink resolves `create-ddl-jdbc-file-name` = `domox-webapp/create-tables.sql` relative to the
  CWD; the wrong CWD dies at startup with EclipseLink-7018 FileNotFound), (3) starts it **detached**
  (`setsid`, so it survives the shell that launched it) and tees to `/tmp/domox-boot.log`. It prints the
  PID and log path and returns immediately — then `tail -f /tmp/domox-boot.log` (expect
  `Validation PASSED` then `Started Application`). Liveness:
  `curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/` (expect 200); MCP endpoint:
  `curl -s -o /dev/null -w '%{http_code}\n' -X POST http://localhost:8080/mcp` (expect 200; 404 = the
  `spring.ai.mcp.server.protocol` key issue, see
  `.clinerules/memory-bank/workflows/mcp-review-pipeline.md`). To read what the endpoint actually
  serves (tools, prompts, resources), use `python3 scripts/mcp.py list` rather than hand-rolling the
  `initialize` + SSE unwrap — see `.clinerules/memory-bank/technical/MCP.md`.
- **Stop the app** → `bash scripts/stop-app.sh [port…]` (default 8080). It resolves the PID by port.
  **Never `pkill -f <pattern>`**: the pattern also matches the shell running the `pkill` — its own
  command line contains it — so it SIGTERMs the caller and the output is lost (happened twice).
- **Persistent app log & restart analysis** → the webapp appends to `logs/domox-webapp.log`
  (size+time rolling: 20 MB or daily → `domox-webapp-<date>.<n>.log.gz`, 10 kept, 200 MB cap;
  git-ignored). This exists because the console keeps **no history** — `scripts/run-app.sh`
  truncates `/tmp/domox-boot.log` on every start — so a restart, or a crash-restart loop, used to be
  invisible after the fact. Because the file is appended to, restarts can be counted and dated:
  ```shell
  grep -c 'Starting Application' logs/domox-webapp.log      # how many starts
  grep -nE 'Starting Application|Started Application|Shutting down|Stopping service' \
                                   logs/domox-webapp.log    # the restart timeline
  ```
  A `Starting Application` with **no** `Started Application` before the next `Starting Application`
  is a failed/crashed boot; a short gap between the two is a crash-restart loop. Redirect the
  directory with `-Ddomox.log.dir=/var/log/domox` (default `./logs`, i.e. `<repo>/logs`, because the
  app's CWD is the repo root).
- **Logging backend is Log4j2, and `log4j2-spring.xml` is LIVE config** → verified 2026-11.
  `domox-webapp/src/main/resources/log4j2-spring.xml` is what governs: the webapp declares
  `spring-boot-starter-log4j2` and every path that would drag in `spring-boot-starter-logging`
  (logback) is excluded — `causeway-commons` and `spring-boot-starter-web` in `domox-webapp/pom.xml`,
  plus `spring-boot-starter-test` in the root pom, with `domox-domain`/`domox-adapter` declaring the
  Log4j2 binding at test scope. Check it with
  `mvn -o -pl domox-webapp dependency:tree -Dincludes='ch.qos.logback:*,org.apache.logging.log4j:*'`
  → expect `log4j-core`/`log4j-slf4j2-impl`/`log4j-jul` at `${log4j2.version}` and **no**
  `logback-classic`. Two traps: (a) before the migration there was **no `log4j-core`** on the
  classpath at all (only `log4j-api` + `log4j-to-slf4j`, the API bridged to SLF4J), so Boot's
  `LoggingSystem` chose Logback and the Log4j2 file was dead — *a config file is not evidence that it
  runs*; (b) `domox-domain` also ships a `log4j2-spring.xml` inside its jar, and Log4j2 takes the
  first one on the classpath — the webapp's own `target/classes` wins, which the appended file
  appender confirms.

- **Long `mvn` / `check.sh` / mutation runs → `scripts/run-bg.sh`, never a `sleep` poll** → the shell tool
  caps one call at ~30 s, so `mvn test` (≈50 s), `check.sh` (~4 min) and `check-mutation.sh` (~2 min) die
  mid-run and their output is lost. `bash scripts/run-bg.sh <logfile> [--wait 25] [--tail 40] [--grep PAT]
  -- <cmd…>` starts the command **detached** (own session, so it survives this shell) and then *waits
  inside the same call*: it prints the tail — or the `--grep` matches — plus the exit code when the command
  finished, or "still running" plus the poll hint when it did not (exit code 124, like `timeout`). Either
  way the log path is printed, so the follow-up is a plain `tail` / `grep` / `cat <logfile>.exit`.
  **`-Dtest=OneClass` is *not* the exception** — surefire's startup alone is most of the ~50 s, so a
  single test class is still over the cap and still dies with its output lost (one session ran
  `mvn -o -pl domox-webapp test -Dtest=DomoxHeaderPanelTest` bare, got an empty result, and re-ran the
  same test through `run-bg.sh` much later — the wasted call is the one the cap always wins).
  **A run already going → `bash scripts/wait-for-bg.sh <logfile>`** — one call, capped at 25 s, printing
  the exit code and the tail (or the last `n/11` progress line), or "still running" and exit 124. A bare
  `sleep` over ~20 s is killed *with its output lost*, which reads like the task failed; this is the cheap
  correct move, so reach for it rather than a `sleep 25; grep …` loop (21 of one session's 178 shell
  calls). **And do not run the whole bundle when one step's own script is the instrument**: a change to
  a single render step has a seconds-long script — `verify-sidebar-render.sh`, `verify-ui-render.sh`,
  `verify-uml-render.sh`, `verify-ontology-render.sh`, `verify-standalone-value-render.sh` each run
  standalone — so reach for `check.sh` (~4 min) only when the change crosses steps or the run is the
  final gate. (One session polled a full `check.sh` five times, via `wait-for-bg.sh`, for a change that
  touched only the sidebar fixture, whose own script runs in seconds.) (`run-app.sh` and
  `verify-boot.sh` already wait for their own boot; this is for everything else.)
- **Webapp integration tests need the dev docker services up** → `domox-webapp`'s `*IntegTest` classes
  boot the full Spring context against a throwaway Testcontainers Postgres (self-contained), but some of
  them also reach the dev docker stack. `CorpusCandidateDedupIntegTest` calls the **real Stanford CoreNLP**
  service (`StanfordCoreNlpAdapter` → `localhost:8999`; container `domox-nlp-1`, compose service `nlp`) and
  needs a fresh DB. A stopped/stale `domox-nlp-1` fails it with
  `java.net.ConnectException: Failed to connect to localhost/127.0.0.1:8999` — check
  `docker ps -a --format '{{.Names}} {{.Status}}'`, then `docker start domox-nlp-1` and wait until it
  serves (`curl -s -o /dev/null -w '%{http_code}' http://localhost:8999/` → `200`, ~10 s after start).
  CI **deliberately excludes** this test (`.github/workflows/ci.yml`), so it only ever fails locally.
  Run it detached: `setsid mvn -o -pl domox-webapp test -Dtest=CorpusCandidateDedupIntegTest >/tmp/x.log 2>&1 </dev/null &`.

- **Port / DB ownership caveat** → a dev instance may already own 8080: check
  `curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/` and
  `docker ps --format '{{.Names}} {{.Status}}'`. NEVER boot a second instance against the same
  Postgres: the shared `domox.SEQ_GEN` sequence makes parallel boots fail with
  `seq_gen already exists`. That **same line** also appears as a benign EclipseLink-4002 DDL warning on a
  healthy *single* boot (the sequence already exists) — a boot that reaches `Started Application` is fine,
  so do not investigate it; only a *second concurrent* instance against the same Postgres makes it fatal.
- **Docker services: restart policy, healthchecks, the named DB volume, copying a volume's data** →
  `.clinerules/memory-bank/technical/DOCKER.md` (why all four services carry `restart: unless-stopped`,
  why healthchecks and volume mounts are create-time only, and the stop-copy-verify recipe that seeded
  `domox-db-data` from the old anonymous volume — with the "never start Postgres against an empty volume"
  warning that goes with it).
- **A verification boot, in one call** → `bash scripts/verify-boot.sh` brings up a throwaway Postgres
  (`domox-db-verify`, port 5433) and boots the app on a free port (8082), **waiting until it actually
  serves** and printing the log path. It rebuilds `domox-domain`/`domox-adapter` only when their sources
  are newer than the installed jar, so the common case returns in ~13 s (~24 s cold) — inside the shell
  budget, and with none of the hand-run steps or poll loops this used to take. Re-running is harmless
  (it reports the instance already serving); `--stop` tears down the app **and** the DB.
- **Rebuilding upstream modules before a boot** → `mvn -pl domox-webapp spring-boot:run` resolves
  `domox-domain` / `domox-adapter` from the local repository (`~/.m2`), NOT from the reactor. After
  changing either, run `mvn -pl domox-domain,domox-adapter install -DskipTests` first — otherwise the
  boot dies with `NoClassDefFoundError` / `AbstractMethodError` for a class that compiles fine.
  `scripts/run-app.sh` does this for you. **Do not batch the `install` and the `run` in one shell call**
  — they execute concurrently and the app starts against a half-written jar, which then looks like
  "my change had no effect".
- **Version skew (Boot / Spring / micrometer)** → this pom overrides `spring-boot.version`, which the
  parent chain (`causeway-app-starter-parent` → `causeway-bom`) also pins. Drift mixes releases on the
  classpath and fails at **startup**, not at build time (e.g. `MetricsAutoConfiguration … NoSuchMethodError`).
  `bash scripts/check-dependency-alignment.sh` — part of `scripts/check.sh` — reports it; align the
  properties, then rebuild.
- **Inspecting the running app (RestfulObjects API)** → Wicket pages need a session and the sign-in form
  is an Ajax form curl cannot drive, so read the instance over the RO API with basic auth (users in
  `shiro.ini`, e.g. `sven:pass`) — or better, `scripts/ro.py`: `invoke` (run an action), `property`,
  `layout` (top-level columns with their span — the fastest way to see whether a layout XML was actually
  applied), `members|object`. The four things that cost a cycle to learn — the `@<ref>` syntax for an
  object-reference parameter, the nested `{"<param>":{"value":{"href":H}}}` body for an
  entity-parameter action, why a `GET` on an entity is a 404 while an entity href is fine as a
  parameter, and `--out` for anything you would otherwise paste into a transcript — are in
  `.clinerules/memory-bank/technical/RO-API.md`.
  For rendered HTML/CSS questions, prefer `scripts/verify-ui-render.sh` over reasoning about CSS.
- **D3 / UML diagram payloads and their rules** (the `{nodes,links,legend}` JSON the client renderer draws,
  the force layout, the UML geometry rules, the class-icon pair, the click-through to a class page) →
  `.clinerules/memory-bank/technical/D3-DIAGRAM.md` — a **reference**: open it when a task touches
  `ClassDiagram` / `UmlDiagramLayout` / `DiagramJsonWriter` / `d3-integration.mjs` or a diagram's geometry,
  not before.
- **Causeway layouts / view models / `@D3Graph`** → `.clinerules/memory-bank/technical/CAUSEWAY-LAYOUT.md`
  (verified facts: layout-XML resolution and the silent fallback grid, the `unreferenced*` markers,
  `@D3Graph` being property-only, view-model mementos and `hideXxx()`, plus the jar-inspection recipes).
  **Composing** a page — the shape rules (nothing important below the horizon; several independent
  panels go in a `bs:tabGroup`, not stacked rows; a diagram panel needs `span="12"`; a panel inside a
  tab is built while its tab is hidden) → `docs/causeway/causeway-ui-layout-guidelines.md`, and the
  condensed form in that reference's §8.
- **Causeway's own sources — a full checkout, not a jar** → `/home/jrade/projects/causeway` (modules
  `core/`, `api/`, `extensions/vw/`, `viewers/`, `commons/`, `persistence/`, `security/`, …). It holds
  the exact files `CAUSEWAY-LAYOUT.md` was derived from, so read the file **there** — `read_files`, or
  `search_symbol`/`search_codebase` to locate it — instead of unzipping a jar under `~/.m2`; §6 of that
  reference is the recipe, and it names the file for each fact. (`~/.m2` remains the answer when the
  question is the *resolved* version rather than the code.)
- **The app's own chrome — the persistent left navigation sidebar, and taking over a `UiComponentType`**
  → `.clinerules/memory-bank/technical/CAUSEWAY-LAYOUT.md` §10 (why the header is a **component-factory
  takeover** rather than a layout — the header is not part of any layout XML; why the whole header is
  **one `<aside>` root** that must be a body-level sibling placed **before** `#container`; and what the
  `~` offset rests on). Guardrail:
  `scripts/verify-sidebar-render.sh` — an offline headless-Chromium fixture (a `check.sh` and CI step), so
  for "is the sidebar/offset right?" prefer it over reasoning about the CSS. Its fixture is a hand copy of
  the panel's `<aside>`, so `scripts/check-sidebar-fixture.sh` compares the two (`domox-*` class tokens,
  **and** the menu slugs the fixture carries against the `top-menu-<Slug>` rules in `domox.css` — a rule
  keyed on a slug the app never emits is a dead rule that styles nothing; see the `slug` row in
  `memory-bank/technical/GLOSSARY.md`).
- **The brand assets — the sign-in backdrop, the logo, and how each is regenerated** →
  `.clinerules/memory-bank/technical/BRANDING.md`. The backdrop is *derived*, not a stock file: one
  ImageMagick command from a source photo in the repo root's `images/`, verified **byte-for-byte**; the
  logo must be rasterised with **Inkscape** (ImageMagick's own renderer drops the alpha), and that snap
  build cannot write `/tmp`; and it records the 2026-12-10 edit that put the logo over the side wall's
  "Toiletten" — with the gable-end one still untouched.

- **Overriding a config value for a verification boot** → a **non-empty** `--key=value` works; an
  **empty** one does NOT (`--domox.rdf.endpoint-url=` leaves the `application.yml` value in place —
  verified for CLI args; a `@SpringBootTest(properties = "…=")` inlined empty value DOES override, which is how the webapp integration tests pin local mode). Set blank values in the YAML.
  Related trap: `spring-boot:run` reads `target/classes/application.yml`, so after editing
  `src/main/resources/application.yml` **without rebuilding**, the app silently uses the OLD value —
  which can look like a config override working when it never did.
- **`git` after a package move** → the new path is UNTRACKED, so `git diff <new path>` prints nothing
  while the old path shows as deleted. Use `git status --short`, or `git add -N <path>` to diff it.
- **A Wicket unit test, a `WicketTester`, or taking over a Causeway panel** → extend
  `domox.webapp.unittests.WicketTestSupport` (it installs the three things a bare Wicket app needs for a
  D3 panel or a bootstrap tab strip — `WicketWebjars`, `Bootstrap`, and the `.mjs`/`.css` guard patterns —
  which is three differently-worded test failures if you miss one). The takeover pattern
  (`ObjectComponentFactoryAbstract` + `appliesExclusivelyIf`, the `Component` name clash, never holding
  the pojo in the panel), tab labels coming from the layout XML, and when the bootstrap is *not* needed →
  `.clinerules/memory-bank/technical/CAUSEWAY-LAYOUT.md` §9.
- **Finding code** → **for a symbol you can name** (`class ClassCdd`, a method, a field) start with
  `search_symbol` — it returns *locations* (file and line), not file bodies — then `analyze_calls` for
  who-calls-what (the IDE's call hierarchy, not text search); that is the cheap path to the line you
  actually want, and the 2026-12-07 session used both **zero** times while reading whole files to find
  the same symbols. For a **regex/text hunt** use `search_codebase`; for a **file by name** use the IDE's
  `search_file` (glob, returns project-relative paths — cheaper than `find`, and it will not mistake a
  Kotlin `.kt` for a Java `.java`).
  `grep -rn` + `find` still work, but they are the expensive path: `scripts/retro-tool-economy.py` measures
  the mix over any stored session, and every retro so far finds far more greps and finds than
  `search_codebase` calls. Keep the pattern
  **selective**: a bare punctuation char, a common word, or any **model-vocabulary noun** fills the ~48 KB
  cap and answers nothing. The **class** is the trap, not the named instances: a word that is at once a JPA
  column, a Java field *and* a SQL literal (`classType`, `dddArchetype`, `Node`, `class`) lives in code,
  docs and SQL alike, so a bare or case-variant query (`classType` **and** `ClassType`, or
  `dArchetype|CoadArchetype|coadArchetype`) is one branch written three times — the 2026-12-07 session spent
  ~250 KB on six such queries, four hitting the 100-result cap (`classType` bare, 41 KB, **twice**;
  `dArchetype` variants, 48 KB, truncated). Anchor it (`\bclassType\b`, or two alternatives). The same
  trap fires on **UI vocabulary**: `login`, `Prototyping`, `logo` and `brand` each live in the CSS, the
  Wicket markup *and* prose, so a bare one fills the cap as fast as a bare `classType` — anchor it too
  (`PrototypingMenu`, `\.login\b`). And **a
  query you have already run is a query you have already run** — 11 identical `approvedArgumentTypes`
  searches in the 2026-12-07 session were the flake above being answered with repetition, not a strategy.
- **A file you have already read this session is *already in context* — the only reasons to read it
  again are that you edited it, or a tool result told you it changed.** Everything else is the flake
  above masquerading as a need: in the 2026-12-07 session `ClassDiagram.kt` was read **170 times** (77
  whole-file) with **no edit until read ~150**, and `ModelContent.java` (199 lines) 103 times, 84 of them
  whole — **9.8 MB** on 403 `read_files` calls, and the window compacted mid-session. When you *do*
  re-read, read the **region** you are working in, not the whole file: the hot files of a task family are
  the large ones — `UmlDiagramLayout.java` (162 reads), `DiagramJsonWriter.java` (90), `d3-integration.mjs`
  (73) in the 2026-12-02 session. Pass `start_line`/`end_line` — a range read is ~5 KB where a whole-file
  read of the same file is ~40 KB — and prefer `read_files` over a shell `sed -n 'a,bp' <file>` for it (it
  numbers the lines and takes several files in one call; a `sed` read gives neither, and the rule stands
  as written rather than being pruned — the *one* legitimate `sed -n` is the `cat -A` whitespace probe in
  the editor bullet below). **And get the path right the first time**: a
  wrong path costs a whole call — 15 of that session's 37 `LayoutPort.java` reads went to
  `…/java/domox/dom/LayoutPort.java` (a doubled `dom/` segment) before the real
  `…/java/domox/port/LayoutPort.java` was used, so confirm the path from a search hit rather than
  assembling it from memory. **The model-consistency hot set is the worst offender for this task family**:
  `ModelConsistency.java`, `ClassType.java`, `ClassArchetypeClassifier.java` and
  `scripts/check-archetype-consistency.sh` were each read whole 4–6 times in the 2026-12-07 session
  (`ClassType.java`, a small enum, six times) — read the method you are editing, not the file.
- **IDE (JetBrains) MCP tools** → always pass `projectPath=/home/jrade/projects/domox`, otherwise they
  fail with "Unable to determine the target project".
  **Compile and lint with the IDE, not Maven.** `mvn test-compile` was run **15×** in the 2026-12-03
  session — one error failed three times before it was understood — while `build_project`,
  `get_file_problems` and `lint_files` were called **zero** times. A live check confirmed
  `get_file_problems` returns the *same* error class in **one** call, for a fraction of the cost.
  Reach for them in this order: `lint_files` (several files at once, after an edit),
  `get_file_problems` (one file), `build_project` (only when the whole reactor is the question). Keep
  `mvn` for when a *build* fact is the point (a missing dependency, an install/reactor problem) — not
  for "did my edit compile".
  **`air_set_session_title` always fails here** (there is no Air session) — one attempt, then move on.
- **Coding standards (review)** → `CODING_STANDARDS.md` (repo root), esp. the
  no-`@Data`-on-entities rule and injected-service accessor suppression.
- **What is open, and what was decided** → `TODO.md` (the **open** work, ranked, with a suggested order)
  and `DECISIONS.md` (the **settled** design-decision log, dated). Both are *derived indexes*: each row
  names the document that owns the fact, and that document wins. Read `TODO.md` before starting work,
  `DECISIONS.md` before proposing a change that might re-open a settled decision.
- **Reference / archive docs** — `docs/scratch_pad/` holds three kinds of document and they are read
  differently, so read the *name* first:
  - **the live plan / spec of the work in progress** (`*_PLAN.md`, `*_READINESS_REVIEW.md`,
    `D3_DIAGRAM.md`, `UML_LAYOUT_GEOMETRY.md`, `MODEL_*`) — read it **in full** and re-read it as the
    work proceeds: it is the session's steering document, and the one file whose staleness makes the
    rest of the work drift. (A retro's #1 finding was that the rules said *never a full read* about
    the whole directory, so the plan was skimmed and the session argued with a spec it had not read.)
    A plan whose milestone is done carries a dated **EXECUTED** banner and is read as the *record*.
  - **retrospectives** (`retro-*.md`) — read the header and the candidate list before a session of
    the same type; they are where the environment improvements are proposed.
  - **archive** → `docs/scratch_pad/archive/` (completed-milestone how-tos, implementation summaries,
    superseded analyses and old reference tables) — on-demand only; skim with `head` first, never a
    full read. Its `README.md` says why each file is there and what superseded it.

- **PlantUML / C4 diagrams (`docs/application/*.puml` → `.png`)** → `docs/application/README.md` — the
  Kroki endpoint, the tag-pinned `!include` and why `master` is not reproducible, the C4 level chain
  (`c4_context` → `c4_container` → `c4_component` → `c4_code`), and the one command for render / measure /
  check (`bash scripts/render-puml.sh … --check|--geometry`), which is also a `check.sh` step.
- **Mutation testing (pitest)** → **one command**: `bash scripts/check-mutation.sh` (opt-in, ~2 min,
  deliberately *not* in `mvn verify` or `check.sh`; run it through `scripts/run-bg.sh`). **Reading** the
  report (`pitest-floors.py --table` / `--detail <Class>`), the exit codes, the plugin/heap traps, what a
  `NO_COVERAGE` mutant means versus a `SURVIVED` one, why the profile is the *last* thing you run, and the
  baseline numbers → `.clinerules/memory-bank/workflows/mutation-testing.md`.


Quick checks after a change: run `bash scripts/check.sh` — all 18 steps (schema drift, archetype consistency,
layout XML, script syntax, unused Java imports, port wiring, dependency alignment, mermaid styling, class-icon
glyphs, doc drift, sidebar fixture, step-count agreement, enforcer rules by
execution id (`@enforce-constraints` — a bare `mvn enforcer:enforce` checks nothing), unit tests, five
headless-browser renders, PlantUML diagram renders, a webjar probe against the running app, and the metamodel
guardrail). The five
renders are ONE step (they share a requirement — node plus a Chromium binary — and fail the same way). That
is what
CI runs in `.github/workflows/ci.yml` plus three local-only steps (schema drift, archetype consistency, doc
drift). Two cheaper tiers:
`bash scripts/check.sh --units` — steps 1–14, the iteration gate: no browser, no running instance, no
container, ~1 min; and `bash scripts/check.sh --quick` — the twelve instant, Maven-free steps (drift, archetype
consistency, layout
XML, .mjs/.py syntax, Java imports, port wiring, dependency alignment, mermaid styling, class-icon glyphs, doc drift, sidebar fixture, step-count agreement), which is
what the pre-commit hook runs. The step total is derived from the script's own `step "…"` calls, so adding a
step is one edit — this sentence's count is the only prose to update. Only **one** step talks to a running
app (the webjar probe on :8080), and **one** needs the Kroki container (the PlantUML render — see
`docs/application/README.md`); the five browser renders are **offline fixtures** — they load `domox.css`, the
renderer `.mjs` and the webjars straight out of the source tree — so a stale *build* cannot pass them, but a
stale **jar** in `~/.m2` can (the D3 extension's `D3Panel.css` is unpacked from it), so run `mvn -q validate`
once after a dependency change. And skip `--units` if a full run is coming anyway — it repeats steps 1–14.

# Shell Execution Formatting Rules

When preparing terminal execution requests:
1. NEVER chain multiple long commands on a single line using `&&`.
2. Format chained commands using multiline line-continuations (`\`) with each sub-command on its own indented line.
3. Keep shell commands concise and visually structured for easy review.

## Tool limits that look like task failures

Hard limits of the *tools*, not of the repo — each one cost a session real time, and each one fails in a
way that reads like something else went wrong. (The count is deliberately not written down: it was
"three", and then a fourth arrived — a cached number here is one more thing that drifts.)

- **A tool result that comes back empty — no output *and* no exit code — is a known harness flake, and
  it is not limited to `run_commands`.** It struck `read_files` and `search_codebase` in the 2026-12-07
  session (the model narrated *"reads work now"* five times and probed with `echo MARKER_OK` four), and it
  is what drove that session's 9.8 MB of re-reads. **Retry the same call once; do not rewrite it.** Two
  sessions had already hit it in `run_commands` (the 2026-12-02 retro counted 6 near-empty shell results
  and 13 assistant messages reasoning about them, one rewriting the command three ways — `createRequire`, a
  different harness, a different invocation — before suspecting the tool). **The retry is the whole remedy
  — and for a *read* it is the whole danger:** a retry re-fetches the file, so after **one** empty result
  stop and read the *region* you need (or `grep` a line number first) rather than re-reading whole; the
  body you already have is still valid. Only if the *same* call comes back empty **twice** is the call the
  thing to suspect.
- **The editor tool caps `new_text` at 6 000 characters — a HARD limit, not a target.** A larger single
  call is rejected, and the failure arrives *after* the whole block was composed, so it looks like the
  edit was refused (3 of one session's 15 failed `editor` calls were exactly this). Split anything
  longer into several calls (the plan doc for the UML gap-fix session went in as three). Same applies
  to a large `old_text`. **To insert, anchor on `old_text`** — replace a small unique snippet with that
  snippet plus the new text — rather than counting lines for `insert_line`: the count is off-by-one the
  moment the file changed under you, and getting that boundary right cost one session 3 failed
  `insert_line` calls plus 38 `wc -l` calls measuring for them.
  **A replace that fails on text you can plainly see is a whitespace mismatch, not a missing string** —
  `DomoxHeaderPanel.html` is **tab**-indented while the `domox.css` / `verify-sidebar-render.mjs` beside it
  are space-indented, and three `editor` replaces in one session failed with *"text not found"* on text
  that was visibly there. One command names the difference — `cat -A <file> | sed -n 'a,bp'` (a tab shows
  as `^I`, a line end as `$`) — and this is the **only** legitimate `sed -n` read: `read_files` numbers the
  lines but does not reveal the characters, so it cannot answer "is that a tab?". Reach for it on the
  *first* such failure, not the third.
- **`grep -c` exits 1 when the count is 0** — so `grep -c … && …` silently does nothing exactly when
  the answer is "none", and inside a `set -e` script it aborts. Use `grep -c … || true`, or
  `[ "$(grep -c …)" = 0 ]`. (Same for `grep -q` on an empty input, and `find | grep -c` in a pipeline:
  the pipeline's status is `grep`'s.)
- **A `run_commands` batch is not a licence to run *dependent* commands together — a batch executes
  concurrently, and that race fails silently as a *false observation*, not as an error.** The tool's own
  guidance is "independent complete shell commands … safe to run concurrently"; when they are not
  independent, nothing errors and the wrong answer reads like a fact. Verified 2026-12-09: one command in
  a batch ran `git status --short | grep -c zz-negtest` while another `mv`'d that very temp file out of the
  tree — the status won the race and reported the file still present, which read as "my cleanup failed"
  (the file *was* gone; the next call's `ls` showed it). Same shape as the `mvn … install` +
  `spring-boot:run` batch above, where the app boots against a half-written jar and the symptom is "my
  change had no effect". **So a command that *reads* a state and a command that *changes* that state belong
  in different calls** — read first, then act on what came back. Independent *reads* are still the thing to
  batch; that is why this file tells you to read several files in one `read_files` call.

Example preference (use line continuations for long command chains):
source "$HOME/.sdkman/bin/sdkman-init.sh" \
  && sdk env || true \
  && mvn clean install

# Terminal Command Guidelines

## Allowed Commands
You are pre-approved to run the following commands automatically when needed. **Anything not listed here
is not pre-approved**, and the forbidden set — `git commit`/`git push`/`rm` and the rest — is in
`.clinerules/00-forbidden.md`, which governs when the two ever appear to disagree:

### Exact commands (first-token match):
- 'source'
- 'cd'
- 'mvn'
- 'java'
- 'docker'
- 'sed'
- 'sdk'
- 'which', 'find', 'ls', 'pwd', 'cat', 'echo', 'grep', 'tail', 'head', 'less', 'more', 'cp', 'mv', 'mkdir', 'rmdir'

### Chained patterns:
Any command whose first whitespace-delimited token is one of the exact commands above is pre-approved, whether standalone or chained with `&&`, `||`, `;`, `|`, and/or `2>&1`. Piping through `grep`, `sed`, `tail`, `head` for **filtering the output of another command** is included. To read a file, or a line range of one, use `read_files` with `start_line`/`end_line` — not `sed -n 'a,bp' <file>` (see the region-read pointer under *Finding code*). Additional arguments and flags may follow. **A batch is not an exception**: `run_commands` takes many commands at once, so a `sed -n 'a,bp' <file>` looks "free" beside the commands you were already sending — but **28** of them appeared in the 2026-12-03 session *with* the rule above already in place, and `read_files` takes several files *and* several ranges in a single call, so it is not the slower path.

### Examples of pre-approved commands (all variants):
- source "$HOME/.sdkman/bin/sdkman-init.sh" && mvn compile -pl domox-domain -q 2>&1
- source "$HOME/.sdkman/bin/sdkman-init.sh" && mvn compile -pl domox-domain 2>&1 | tail -15
- source "$HOME/.sdkman/bin/sdkman-init.sh" && mvn test -pl domox-domain 2>&1 | tail -60
- grep -n "ResponsibilityCdd" /home/jrade/projects/domox/domox-domain/src/main/java/domox/dom/crc/model/ResponsibilityCdd.java
- mvn -o -pl domox-domain test 2>&1 | sed -n '/BUILD/,/Tests run/p'   # filter a command's output…
- docker ps -a --format '{{.Names}} {{.Status}}' 2>&1 | grep -i exited    # …never to read a file
- docker exec domox-db psql -U postgres -d postgres -c "SELECT ... FROM domox.<table>"   # every table is in schema domox; public is empty
- docker ps --format '{{.Names}} {{.Image}} {{.Status}}' 2>/dev/null | head -5
- sdk current java 2>&1 | head -5

The shell tool **already starts in the repo root** (`/home/jrade/projects/domox`), so a `cd
/home/jrade/projects/domox && …` prefix is a no-op — `cd` only when you changed directory earlier in the
same call. (`run-app.sh` relies on the repo root as the CWD, so a wrong assumption about it does break
things.)

## Strictly Forbidden / Require Manual Confirmation

→ **`.clinerules/00-forbidden.md`** — the list, and the one rule that makes it work: approval is only
ever the user's own words, never the assistant's. It was split out of this file so it sorts first and is
read before anything here.