# Analysis-pattern catalogue

The **machine-readable** half of the pattern-normalisation vocabulary — the one place a pattern is
described, so that a pattern cannot be *described* one way and *applied* another.

The prose explains each pattern; the single fenced ` ```properties ` block at the foot is the source
of truth the pipeline reads. Add a pattern by adding its keys there and, if it is mechanical, naming
it in `PatternCatalogue`.

## Who reads it

| Reader | What it does with the catalogue |
|---|---|
| `SkillNormalisation` — Phase 2e of `CorpusIngestion#reanalyzeAll` | applies every pattern whose `mechanical` flag is `true` (declare the root, re-parent the members, flatten the old edges, home the root in `Core`) |
| `ModelAuthoringMcpTools` — over MCP | the agent applies the `mechanical = false` patterns by hand, reading `root` / `archetype` / `host` / `association` from here and writing through `createClassCandidate` / `createGeneralization` / `createAssociation` |

A pattern is **mechanical** when its members are recognised by a closed vocabulary (a head noun).
It is a **judgement** when the discriminator is open-ended (an adjective with no fixed list) — then no
rule can decide it and the agent must, guided by the same keys.

## P11 — `ServiceType` (mechanical)

A compound ending in `Service` (`AnxiousService`, `BoardingService`, `GroomService`, …) is a *kind* of
service, not a subclass of `Service`: it is a `Description` that classifies services, exactly as
`Money` classifies a fee. The pass declares `ServiceType` as a `DESCRIPTION`, re-parents every
`*Service` kind onto it, and flattens the old `*Service --|> Service` edges. The bare `Service`
(`base`) is left as the concept the descriptions classify — re-parenting it onto its own description
would invert the relationship.

## P10 — `PetState` (judgement)

A `*Pet` class whose discriminator is an adjective (`AggressivePet`, `UnwellPet`, `AdoptablePet`, …)
is a *state* of a `Pet`, not a subtype: it is an `Observation` of the pet at a moment in time. There
is no closed vocabulary for the adjectives — `Aggressive`, `Unwell`, `Adoptable` are open-ended — so
this is **not** mechanical. The agent declares `PetState`, links it to `Pet` with an association, and
rejects the state classes (`WRONG_CANDIDATE_TYPE`), guided by the keys below.

## P12 — `ProductType` (mechanical)

A compound ending in `Product` (`PetProduct`, `SecurityProduct`, `WellnessProduct`, …) is a *kind* of
product, not a subclass of `Product`: it is a `Description` that classifies products, exactly as
`ServiceType` classifies services and `Money` classifies a fee. The pass declares `ProductType` as a
`DESCRIPTION`, re-parents every `*Product` kind onto it, and flattens the old `*Product --|> Product`
edges. The bare `Product` (`base`) is left as the concept the descriptions classify — re-parenting it
onto its own description would invert the relationship.

## P13 — `ProductState` (judgement)

A `*Product` class whose discriminator is an adjective (`AppropriateProduct`, `SuitableProduct`,
`RelatedProduct`, …) is a *qualifier* of a product — a state, not a subtype (the review's Finding 2
calls these "qualifiers of a relationship or an attribute", the same shape as the `*Pet` states). The
adjectives are open-ended, so this is **not** mechanical. The agent declares `ProductState`, links it
to `Product` with an association, and rejects the qualifier classes (`WRONG_CANDIDATE_TYPE`), guided by
the keys below.

## The machine-readable block

```properties
# --- P11: ServiceType (mechanical — applied by SkillNormalisation, Phase 2e) ---
service-type.root = ServiceType
service-type.archetype = DESCRIPTION
service-type.mechanical = true
service-type.head-nouns = service
service-type.base = Service
service-type.reason = P11: a kind of service is a Description (ServiceType), not a subclass of Service.

# --- P10: PetState (judgement — applied by the agent over ModelAuthoringMcpTools) ---
pet-state.root = PetState
pet-state.archetype = MOMENT_INTERVAL
pet-state.mechanical = false
pet-state.host = Pet
pet-state.association = Pet has PetState
pet-state.reason = P10: a Pet's state is an Observation of the Pet, not a subtype.

# --- P12: ProductType (mechanical — applied by SkillNormalisation, Phase 2e) ---
product-type.root = ProductType
product-type.archetype = DESCRIPTION
product-type.mechanical = true
product-type.head-nouns = product
product-type.base = Product
product-type.reason = P12: a kind of product is a Description (ProductType), not a subclass of Product.

# --- P13: ProductState (judgement — applied by the agent over ModelAuthoringMcpTools) ---
product-state.root = ProductState
product-state.archetype = MOMENT_INTERVAL
product-state.mechanical = false
product-state.host = Product
product-state.association = Product has ProductState
product-state.reason = P13: a Product's qualifier is an Observation of the Product, not a subtype.
```
