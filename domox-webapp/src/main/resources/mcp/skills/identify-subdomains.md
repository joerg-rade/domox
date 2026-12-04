---
name: identify-subdomains
description: Identify the subdomains of a business domain — partition it into cohesive subdomains and classify each as core, supporting, or generic. Use when asked to find, name, or split subdomains, to break a domain, product, or monolith into subdomains, to classify areas by strategic value, to cluster domain concepts, entities, or candidates, or to check whether an existing subdomain split is right.
---

# Identify Subdomains

Partition a business domain into subdomains: cohesive groups of concepts and rules that belong together, each classified by strategic value. A subdomain is **discovered** in the business, not designed into the software — you are reading the domain, not the deployment.

Work from evidence, cluster by cohesion, then classify. The result is a subdomain map: each subdomain named, the concepts it owns, its classification, and the boundaries between it and its neighbours.

## Steps

1. **Scope the domain.** Fix what the domain *is* — the business in one line, and what lies outside it. Prefer a source you can quote: requirements text, a glossary, an existing model, a candidate or entity set, or the language the teams actually use. Where the sources disagree, record it: a disagreement is a boundary signal for step 5.

2. **Extract the domain vocabulary.** List the domain's **nouns** (the things and their attributes) and **verbs** (the business activities). Keep the domain's own words — a subdomain is named in the ubiquitous language, never in technical terms. Leave out infrastructure (frameworks, databases, transport) and anything that only describes how the software is built.

   When the domain already exists as a model — a class list, an entity set, a schema, a review backlog — cluster those elements directly instead of re-deriving nouns from prose.

3. **Cluster by cohesion.** Group vocabulary that changes together and is spoken together: concepts joined by one invariant, one lifecycle, or one business capability. See [the cohesion cues](references/identification-catalogue.md#cohesion-cues) and run [the clustering pass](references/identification-catalogue.md#clustering-pass).

4. **Name each cluster as a subdomain.** Give it the shortest business term its own team would use (`Checkout`, `Inventory`, `Billing`). Reach for a name the domain already has; coin one only where the domain has no word for the area.

5. **Test the boundaries.** For each pair of neighbouring subdomains apply [the four boundary tests](references/identification-catalogue.md#boundary-tests): distinct language, distinct invariants, distinct ownership, distinct rate of change. A pair passing none of them is one subdomain split in two — merge it. A cluster that fails the tests internally is two subdomains — split it.

6. **Classify each subdomain.** Label it **core**, **supporting**, or **generic** by its strategic value and uniqueness to this business, using [the classification signals](references/identification-catalogue.md#classification-signals). Core earns the modelling effort and the strongest people; generic is bought or reused.

7. **Produce the subdomain map.** One entry per subdomain: name, classification, the concepts and rules it owns, its neighbours, and a one-line reason per boundary. Report the boundaries you could not resolve and the evidence that would settle them, following [the output template](references/identification-catalogue.md#output-template).

## Reference

Read [references/identification-catalogue.md](references/identification-catalogue.md) for the cohesion cues, the clustering pass, the boundary tests, the classification signals, the output template, and the failure modes to avoid.

## Where the evidence comes from

Step 2 is cheapest when the domain is already recorded as data — an entity set, a candidate list, a
review backlog, a corpus of use cases. Read those directly instead of re-deriving nouns from prose,
and prefer the evidence that links a concept to the part of the business that talks about it: a
concept evidenced by one area is owned by it, a concept evidenced by most areas is shared.

A repository that stores the domain this way usually also ships a **runbook** for the pass — the
tools that read the evidence, the rules they cluster by, and where the result is recorded. Look for a
file named after this task in the repo's steering (`AGENTS.md`, `.clinerules/`, `docs/`) and follow
it: it carries the local tool names and thresholds, which this skill deliberately leaves out.

## Subdomain vs bounded context

A subdomain is discovered in the business; a bounded context is designed in the solution. Keep the two apart: a team boundary, a service boundary, or a repository boundary does not define a subdomain, and the mapping between the two is not one-to-one — several subdomains can share one context, and one subdomain can span several.
