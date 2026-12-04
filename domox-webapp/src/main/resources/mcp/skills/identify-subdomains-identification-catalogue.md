# Subdomain identification catalogue

Disclosed reference for the `identify-subdomains` skill. Read the section the step you are on points to.

## Cohesion cues

Two concepts belong in the same subdomain when they share any of these cues. Each cue is a reason to **merge**; a pair sharing none is a reason to **split**.

| Cue | The question that reveals it |
|---|---|
| **Invariant** | Must the two change in one transaction to stay consistent? |
| **Lifecycle** | Do they move through the same states together? |
| **Ownership** | Does one team or one business role own both? |
| **Change rate** | Do they change for the same reasons, at the same tempo? |
| **Language** | Does the domain use one word for the pair, or two? |
| **Capability** | Do they serve one business capability end to end? |

Weight the cues in that order. A shared **invariant** binds harder than a shared **capability**, which binds harder than shared **language** — two areas can be described in the same words and still hold different rules.

## Clustering pass

Turn the vocabulary into clusters in one deterministic pass:

1. Write every concept on one line.
2. Draw a link between two concepts for every cue they share, labelling the link with the cue.
3. Cut the weakest links first: a link resting on shared language alone goes before a link resting on a shared invariant.
4. The connected components that remain are the candidate subdomains.
5. A component too large to name in one business word holds an unresolved boundary. Split it at its weakest surviving link and name each half; if a half still resists a name, split again.

Stop cutting when every component answers to a single word its own team would recognise.

## Boundary tests

Apply these to each neighbouring pair. They are the merge/split decision, and they are also the reason to write down beside each boundary in the map.

| Test | The pair passes (they are separate) when … |
|---|---|
| **Language** | each side has a term the other side does not use |
| **Invariant** | no business rule spans the two sides |
| **Ownership** | different teams or business roles own them |
| **Change rate** | they change on different triggers |

A pair passing **none** of the four is one subdomain split in two — merge it. A pair passing **two or more** is genuinely separate — keep the boundary and cite the tests it passed.

## Classification signals

Classify by strategic value to **this** business, not by size, budget, or org chart. The same area is core for one company and generic for another.

| Classification | Signals | Consequence |
|---|---|---|
| **Core** | unique to this business; the reason customers choose it; a source of advantage; hard to buy; worth the best people and the most careful modelling | model it deeply; build it; staff it strongest |
| **Supporting** | specific to this business but not a differentiator; needed to run the core; custom-built yet ordinary | build it, but keep the model light |
| **Generic** | solved the same way everywhere; the domain has no special rules for it; mature products exist | buy, adopt, or reuse it |

Ask of each subdomain: *would a competitor's version of this look different?* A visible difference signals **core**; sameness signals **generic**; the middle ground is **supporting**.

## Output template

```text
Domain: <the business in one line>

Subdomains
├── <Name> — <core | supporting | generic>
│   ├── owns:      <concepts, rules, and activities it holds>
│   ├── neighbours: <names of adjacent subdomains>
│   └── boundary:  <one line — the tests this boundary passed, or why it exists>
└── <Name> — ...

Open boundaries
- <the pair you could not resolve> — evidence that would settle it: <what to go and check>
```

When the domain is modelled in a tool that stores subdomains as data — a modelling database, a review backlog, a glossary — record each entry there as well. The map is the analysis; the records are where the team works.

## Failure modes

- **Technical split.** Grouping by layer, service, repository, or the org chart instead of the business. A subdomain named after a component is a component.
- **God subdomain.** One cluster swallowing most of the vocabulary; the boundary inside it is still unresolved, so go back to the clustering pass.
- **Noun-only clustering.** Grouping by shared nouns without checking invariants or lifecycle, which produces clusters that only look cohesive.
- **Classification by size.** A large or busy area is not automatically core; a small one is not automatically generic.
- **Topology as truth.** Reading the deployment, the repositories, or the teams as the subdomain map, rather than deriving the map and then comparing.
