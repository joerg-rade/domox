# Application diagrams (`docs/application/`)

PlantUML sources for the diagrams that describe the application — the C4 model, the RAD→MDD narrative, the
NLP pipeline, the milestones row.  The ones the top-level `README.md` and the scratch pad link to have a
rendered **`.png` committed beside them**; those are the *pairs* the guardrail below checks.

## One command: render, measure, check

Every diagram is rendered by the project's **Kroki** instance (the `kroki` service in `docker-compose.yml`,
`:8001`) — the same renderer the running app reaches through `DiagramPort`, so what you preview here is
what the app draws.

```shell
bash scripts/render-puml.sh docs/application                     # (re)write every committed PNG
bash scripts/render-puml.sh docs/application --check             # fail when a .png is stale
bash scripts/render-puml.sh docs/application --all               # include sources with no committed .png
bash scripts/render-puml.sh docs/application/c4_component.puml --geometry
```

- **`--check`** renders each pair to a temp file and byte-compares it with the committed `.png`.  Kroki's
  PlantUML render is **deterministic** (two renders of one source are byte-identical), so the comparison is
  sound.  It is a `check.sh` step, so a source edit with no re-render fails the bundle instead of sitting
  unnoticed — which is what happened to `c4_code.png` (source 2026-11-20, image 2026-09-02) and to
  `c4_component.png`, left stale by the very edit that produced it.  On a mismatch the render is repeated:
  a source whose two renders disagree with each other is reported as `[WARN]` and **not** failed.  One
  transient difference *was* observed once, on a source otherwise byte-stable across seven renders, and a
  guardrail that cries wolf is worth less than one that says "I cannot judge this pair".
- **`--geometry`** prints every box and label coordinate (`CANVAS` / `BOX` / `LABEL` / `COUNT`), via
  `scripts/render-puml.py`.  Reach for this instead of reading the PNG: "the third rank moved 40px left" is
  a different fact from "it looks the same", and the output diffs between variants.
- `--out DIR` writes elsewhere — variant experiments; pair it with `--all` for a scratch file.

A `--check` failure says which of the two causes it is: a changed **canvas** means the source changed
(re-render and commit), the same canvas with different **pixels** means the renderer moved (re-render, then
look at the image before committing it — a Kroki image upgrade *is* a diagram change).  The renderer versions
are printed on every run, read from Kroki's `/health`.

## The `!include` is pinned to a tag — never `master`

```plantuml
!include https://raw.githubusercontent.com/plantuml-stdlib/C4-PlantUML/v2.14.0/C4_Container.puml
```

An unpinned remote include makes the committed `.png` **non-reproducible**: an upstream change re-lays-out a
diagram whose own source did not change.  Verified on `c4_container.puml`, untouched since 2026-08-10 — it
rendered **1004×638** in August and **1102×576** in December from byte-identical source.  To move the pin,
edit the tag in the three C4 sources, re-render, and review each image.

The `<logos/…>`, `<tupadr3/…>` and `<material/…>` includes are **Kroki's bundled stdlib**, which has no URL
to pin — it moves with the Kroki image — so a diagram using one is reproducible only at a given Kroki
version, and `--check` is what tells you when that version moves.

## The C4 chain, and the pairs

The C4 diagrams zoom: `c4_context` → `c4_container` → `c4_component` → `c4_code`.

| Source | Image | What it shows |
|---|---|---|
| `c4_container.puml` | ✅ `c4_container.png` | C4 level 2 — the DoMoX system's containers (webapp, database, Stanford CoreNLP, Kroki) with the Domain Designer and Git. Linked from the top-level `README.md`. |
| `c4_component.puml` | ✅ `c4_component.png` | C4 level 3 — zooms into the *SpringBoot Web Application* container, grouped by hexagonal layer (webapp / domain / adapter); each adapter carries its `«…Port»` stereotype and every call is an edge labelled with the port name. |
| `c4_code.puml` | ✅ `c4_code.png` | The C4 "code" level — the `req` package's classes (`Author`, `Document`, …). |
| `FromRADtoMDD.puml` | ✅ `FromRADtoMDD.png` | The RAD→MDD narrative: requirements text → NLP → domain model → code. |
| `milestones.puml` | ✅ `milestones.png` | The pipeline's milestones as a row of icon boxes. |
| `nlp_pipeline.puml` | ✅ `nlp_pipeline.png` | The NLP pipeline sketch (Tokenizer → …). |
| `c4_context.puml`, `Docker.puml`, `domox_domain_packages.puml`, `GateClassDiagram.puml`, `network.puml`, `nginx_cors.puml`, `SentenceAnalysis.puml` | — | Source only, no committed image. |

A default run renders only the six pairs; `--all` covers the rest.  A source with no `.png` is never a
`--check` failure, so adding a diagram costs nothing until you commit its image.

## Layout notes — what actually moves a node (verified against Kroki 0.32.0 / PlantUML 1.2026.6)

Layout is governed by the **declaration order** and the relation graph.  Three idioms that look like they
should steer it did **not**, in the configurations tested here — the rendered geometry was byte-identical
with and without each of them:

- `Rel_D(a, b, …)` vs `Rel(a, b, …)` — identical (both 85×201, same label coordinates);
- `$tags="[hidden]"` on a relation — identical to the plain form;
- `together { … }` around two nodes — identical.

So: to move a node, reorder the declarations, and **measure rather than assume** — `--geometry` before and
after is one command, and it answers the question the PNG only hints at.  Two things that *are* relied on
in `c4_component.puml`: its edge labels are broken one word per line (`\n`) so a long label costs height
rather than width (that is what lets the columns sit close together), and `splines=ortho` routes every
relation with right-angle segments instead of a diagonal.

## Adding a diagram

1. Write `docs/application/<name>.puml` — pin any GitHub `!include` to a tag.
2. `bash scripts/render-puml.sh docs/application/<name>.puml --all` → writes `<name>.png`.
3. Look at the PNG, then commit both.  From then on `--check` (and `check.sh`) keeps them in step.
