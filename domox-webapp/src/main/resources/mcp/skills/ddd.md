## name: Eric Evans Domain-Driven Design Guide
description: Strategic and tactical software modeling principles, Ubiquitous Language, Bounded Contexts, and domain building blocks based on Eric Evans's "Domain-Driven Design: Tackling Complexity in the Heart of Software."

# Software Modeling Skill: Domain-Driven Design (DDD)

This skill provides a structured methodology for aligning complex software systems directly with business domains. Apply these principles when designing system boundaries, modeling business logic, structuring microservices/modules, or resolving ambiguity between technical and domain experts.

## 1. Core Philosophy & Principles

1. **Focus on the Core Domain:** Not all parts of a software system are equally important. Pour your best talent and deepest modeling effort into the **Core Domain** (the unique business differentiator) while using off-the-shelf solutions or simpler designs for Supporting and Generic subdomains.
2. **Ubiquitous Language:** Build a rigorous, shared language between domain experts and developers. Use this exact terminology everywhere—in conversations, diagrams, documentation, class names, method signatures, and database schemas. If the code cannot express the domain language cleanly, the model is flawed.
3. **Model-Driven Design:** The domain model and the code implementation must be tightly bound together. A diagram that cannot be faithfully implemented in code—or code that obscures the business model—breaks the feedback loop required for continuous refinement.
4. **Knowledge Crunching & Deep Models:** Continuous collaboration between technical and domain experts distills messy domain rules into crisp, insightful abstractions ("deep models") that make complex business scenarios simple to express.
5. **Isolate the Domain Layer:** Keep domain logic strictly separated from user interface, application orchestration, and infrastructure concerns (databases, messaging, external APIs).

## 2. Strategic Design (Macro-Architecture)

Strategic design preserves model integrity across large systems and multiple teams.

### Bounded Contexts
* **Definition:** An explicit boundary (linguistic, logical, and organizational) within which a specific domain model and its Ubiquitous Language apply consistently.
* **Why It Matters:** Words mean different things in different parts of an organization (e.g., a "Product" in Sales vs. Inventory vs. Shipping). Trying to force a single unified enterprise model creates bloated, brittle classes. Instead, define separate Bounded Contexts with clean translations between them.

### Subdomain Classification
* **Core Domain:** The heart of the business; provides competitive advantage. Must be custom-built with high design rigor.
* **Supporting Subdomain:** Custom functionality necessary for the business to operate, but not a key differentiator. Keep clean, but avoid over-engineering.
* **Generic Subdomain:** Solved problems common across industries (e.g., authentication, billing, notifications). Buy, adopt open-source, or outsource.

### Context Mapping Patterns (Relationships Between Bounded Contexts)

| Pattern | Relationship Dynamics | When to Use |
| :--- | :--- | :--- |
| **Partnership** | Two teams succeed or fail together; they coordinate planning and evolve interfaces jointly. | Closely coupled contexts with aligned goals and strong cross-team communication. |
| **Shared Kernel** | Two contexts explicitly share a small, controlled subset of the domain model/codebase. | When sharing a tiny core reduces duplication, provided strict change coordination is enforced. |
| **Customer / Supplier** | Upstream team (Supplier) prioritizes features and stability needed by the Downstream team (Customer). | When teams have clear dependency direction and organizational alignment. |
| **Conformist** | Downstream team blindly adopts the Upstream team's model without translation because Upstream won't accommodate them. | Integrating with rigid external platforms or dominant internal systems where translation cost exceeds benefit. |
| **Anticorruption Layer (ACL)** | Downstream team builds an isolating translation layer (adapters/facades) to convert Upstream concepts into its own clean Ubiquitous Language. | Integrating with messy legacy systems or external APIs without letting their poor models pollute your Core Domain. |
| **Open Host Service (OHS)** | Upstream defines a well-documented, standardized protocol/API for many downstream consumers. | Providing a public API or internal platform service consumed by multiple teams. |
| **Published Language** | A standardized, well-documented interchange format (e.g., industry XML/JSON schema, Event schema) used alongside OHS. | Decoupling producers and consumers via a shared, neutral data contract. |
| **Separate Ways** | Two contexts have zero integration; duplicate functionality rather than coupling them. | When integration overhead outweighs the value of sharing data or behavior. |

## 3. Tactical Design (Building Blocks)

Tactical patterns structure the internals of a single Bounded Context so business rules are explicit and protected.

| Building Block | Definition & Characteristics | Design Rules |
| :--- | :--- | :--- |
| **Entity** | An object defined primarily by its **continuity and identity** rather than its attributes (e.g., `User`, `Order`, `Account`). | Must have a unique, immutable identifier; equality is based on ID, not attribute values. |
| **Value Object** | An immutable object defined solely by its **attributes**, with no conceptual identity (e.g., `Money`, `Address`, `DateRange`). | Always **immutable**; replace rather than mutate; encapsulate validation and domain operations (e.g., `money.add(other)`). Favor Value Objects over Entities whenever possible. |
| **Aggregate** | A cluster of associated Entities and Value Objects treated as a **single unit for data changes and transactional consistency**. | One Entity acts as the **Aggregate Root**. External objects may *only* hold references to the Root and must traverse through it. Enforce all business invariants inside the Aggregate boundary. |
| **Domain Event** | An immutable record of something significant that happened in the domain (named in past tense, e.g., `OrderShipped`). | Captures business intent and timestamp; decouples side effects across Aggregates or Bounded Contexts. |
| **Domain Service** | A stateless operation that expresses a domain concept or business rule that doesn't naturally belong to a single Entity or Value Object. | Named using Ubiquitous Language; operates strictly on domain objects; contains no infrastructure or application plumbing. |
| **Repository** | An abstraction providing the illusion of an in-memory collection for retrieving and persisting **Aggregate Roots**. | Create Repositories *only* for Aggregate Roots, never for internal child entities. Keep persistence queries in domain terms. |
| **Factory** | Encapsulates complex creation logic for Entities or Aggregates, ensuring all invariants are valid upon instantiation. | Use when constructor logic becomes convoluted or requires assembling multiple internal objects cleanly. |
| **Module (Package)** | Cohesive grouping of closely related domain concepts that tell a coherent story about the domain. | Organize by **domain concept** (e.g., `billing`, `fulfillment`), never by technical layer (`entities`, `services`, `repositories`). |

## 4. Aggregate Design Rules (Vernon / Evans Heuristics)

1. **Protect True Invariants in Consistency Boundaries:** An Aggregate boundary exists specifically to guarantee business rules that must be immediately consistent within a single transaction.
2. **Design Small Aggregates:** Large aggregates suffer from concurrency conflicts, memory overhead, and poor performance. Most aggregates should consist of just a Root Entity and a few Value Objects.
3. **Reference Other Aggregates by Identity Only:** Do not hold direct object references to other Aggregate Roots—store their IDs (`CustomerId` instead of `Customer`). This prevents accidental cross-aggregate modifications and clarifies transaction boundaries.
4. **Update Other Aggregates via Eventual Consistency:** Modify only **one Aggregate per transaction**. If a change in Aggregate A requires an update in Aggregate B, publish a `Domain Event` and handle it asynchronously.

## 5. Common DDD Anti-Patterns to Avoid

* **Anemic Domain Model:** Entities are reduced to bags of getters and setters while all business logic is dumped into procedural "Manager" or "Service" classes. *Fix:* Move behavior and validation rules directly onto the Entities and Value Objects that own the data.
* **Smart UI / Leaky Infrastructure:** Business rules live inside UI controllers, database triggers, or ORM annotations. *Fix:* Extract business rules into pure domain objects free of framework dependencies.
* **God Aggregate:** A single massive Aggregate (e.g., `Company` containing all `Employees`, `Projects`, and `Invoices`) causing constant database lock contention. *Fix:* Split into small, independent Aggregates linked by ID.
* **CRUD-Driven Design:** Modeling everything as `Create/Update/Delete` operations instead of expressive domain behaviors (e.g., `order.updateStatus("CANCELLED")` instead of `order.cancel(reason)`).

## 6. Execution Workflow for AI Agents

When modeling or refactoring domain logic using this skill:

1. **Establish Ubiquitous Language:** Identify core domain nouns and verbs; rename generic technical terms (`processData`, `status`) to explicit domain actions (`underwritePolicy`, `approveClaim`).
2. **Define Bounded Contexts:** Separate distinct business capabilities and protect boundaries with Anticorruption Layers where external or legacy models intrude.
3. **Classify Entities vs. Value Objects:** Convert primitive obsession (strings/numbers representing domain concepts like currency, email, or coordinates) into immutable Value Objects.
4. **Carve Small Aggregates:** Group state strictly around transactional invariants, ensuring external callers interact solely through the Aggregate Root.
5. **Enrich the Domain Model:** Eliminate anemic getters/setters by encapsulating state transitions and business rules inside intention-revealing domain methods.