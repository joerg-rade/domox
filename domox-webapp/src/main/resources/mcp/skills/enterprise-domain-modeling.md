## name: Conceptual Enterprise Domain Modeling Guide (Hay & Silverston)
description: Universal conceptual domain abstractions, business ontology patterns, and domain modeling heuristics synthesized from David C. Hay ("Data Model Patterns") and Len Silverston ("The Data Model Resource Book"), focused purely on conceptual business meaning rather than physical database schemas.

# Conceptual Domain Modeling Skill: Enterprise Archetypes (Hay & Silverston)

This skill distills the shared conceptual wisdom of **David C. Hay** and **Len Silverston** for **Domain-Driven Design (DDD), Event Storming, and Conceptual Domain Modeling**. Instead of treating their patterns as relational database schemas, use them as a **universal business ontology** to uncover hidden domain concepts, clarify Ubiquitous Language, and avoid rigid object hierarchies.

## 1. Core Conceptual Principles

1. **Model Domain Truths, Not Storage Mechanics:** Strip away primary keys, foreign keys, join tables, and normalization flags. Model pure business concepts, responsibilities, and rules in plain domain language.
2. **Validate Every Relationship in Natural Language (Hay's Sentence Rule):** Every relationship between two domain concepts must read cleanly as a bidirectional business rule:
   * *"Each **Order** must be placed by one and only one **Party** acting as a **Customer**."*
   * *"Each **Party** may act as a **Customer** on zero, one, or many **Orders**."*
3. **Separate Who You Are from What You Do (Identity vs. Role):** Never bake transient business roles (`Customer`, `Vendor`, `Employee`, `Insurer`) into an entity's core identity. A `Person` or `Organization` exists independently; roles and relationships are contextual and time-bounded.
4. **Separate Definitions (Knowledge) from Occurrences (Operations):** Always distinguish between:
   * **Catalog / Template / Rule:** What is offered, planned, or defined (`Product Specification`, `Procedure`, `Chart of Accounts`, `Role Type`).
   * **Instance / Execution / Event:** What actually exists or happened in the real world (`Serialized Asset`, `Executed Activity`, `Ledger Entry`, `Shipment`).
5. **Treat Time as a First-Class Domain Concept:** Business facts evolve—prices expire, assignments end, and statuses transition. Model **Validity Intervals** (`effectiveFrom` – `effectiveUntil`) and immutable **Status Transitions** explicitly as domain concepts rather than silently overwriting state.
6. **Respect Bounded Contexts (Prevent Over-Generalization):** While Hay and Silverston provide enterprise-wide universal archetypes, do not force a single monolithic model across every Bounded Context. Adapt these archetypes to the specific invariants and Ubiquitous Language of each context (e.g., Sales vs. Warehouse vs. Billing).

## 2. Universal Conceptual Domain Archetypes

Use these seven conceptual building blocks as a diagnostic checklist during domain discovery to ensure critical domain concepts aren't overlooked.

### A. Actors, Roles & Organizations (The Party Archetype)
* **Party (`Person` or `Organization`):** Any autonomous individual or legal/organizational group capable of holding rights, entering commitments, or bearing accountability.
* **Party Role:** A capacity in which a `Party` participates in the domain (`Buyer`, `Seller`, `Employee`, `Carrier`, `Beneficiary`). One `Party` can simultaneously hold multiple roles.
* **Party Relationship:** A meaningful, time-bounded association between two `Parties` in specific roles (e.g., *Employment*, *Organizational Reporting*, *Household Membership*, *Account Management*).
* **Position vs. Assignment (Hay):** Distinguish an organizational **Position** (a budgeted role/seat that exists even when vacant) from an **Assignment** (a specific `Person` filling that position over a time period).
* **Contact Mechanism:** Decouple *how* to reach a party (`Postal Address`, `Email`, `Phone`) and *why* (`Billing`, `Shipping`, `Emergency`) from the `Party` itself.

### B. Locations & Physical Presence (Hay)
* **Geographic Location:** An identifiable place or region on Earth arranged in containment hierarchies (`Country` $\rightarrow$ `Region` $\rightarrow$ `City` $\rightarrow$ `Site`).
* **Facility / Structure:** A physical building, warehouse, plant, or store situated *at* a `Geographic Location`. Separating the site from the structure preserves historical location context even if facilities are rebuilt or relocated.

### C. Offerings, Catalogs & Tangible Assets
* **Product / Offering (`Good` or `Service`):** The conceptual definition of something the business markets, sells, or delivers.
* **Product Structure (Bill of Materials / Bundles):** Recursive composition showing how offerings are assembled from components, substitutes, or optional add-ons.
* **Product Feature / Configuration:** Intrinsic attributes or selectable options (`Color`, `Size`, `Tier`, `Capacity`) that define variants without multiplying core product concepts.
* **Physical Asset vs. Inventory Lot:**
  * **Physical Asset:** A specific, uniquely identifiable physical item (`Serial #12345`) that has its own lifecycle, location, and maintenance history.
  * **Inventory Lot / Pool:** An undifferentiated quantity of fungible goods tracked by batch/lot and location.
* **Price / Rate:** A time-bounded monetary valuation governed by context (`List Price`, `Contract Rate`, `Promotional Price`, `Currency`).

### D. Commitments & Agreements
* **Agreement / Contract:** A standing framework of mutual obligations, terms, and pricing rules between `Parties` over a validity period.
* **Order:** A specific commitment to exchange `Offerings` under agreed terms.
* **Commitment Role:** Identifies who plays which part on a specific `Agreement` or `Order` (`Placing Customer`, `Bill-To Party`, `Ship-To Party`, `Fulfilling Vendor`).
* **Line Item:** An individual commitment within an `Agreement` or `Order` specifying the `Offering`, quantity, and agreed terms.

### E. Fulfillment & Movement (Silverston)
* **Shipment / Delivery:** The physical or digital transfer of goods from a source `Facility` to a destination `Contact Mechanism` / `Location`.
* **Fulfillment Allocation:** Explicitly links `Order Line Items` to `Shipment Items` (or `Service Deliveries`), capturing the domain reality of partial shipments, backorders, and consolidated deliveries.

### F. Work, Procedures & Execution
* **Procedure / Workflow Template (Knowledge Level):** A standardized recipe, methodology, or sequence of prerequisite steps (`Standard Onboarding`, `Manufacturing Routing`).
* **Work Effort / Activity (Operational Level):** An actual or scheduled endeavor—such as a `Project`, `Task`, `Production Run`, or `Service Appointment`—with planned vs. actual timeframes.
* **Resource Allocation & Time Entry:** Tracks which `Parties` (skills/labor) and `Physical Assets` (equipment) are assigned to—or consumed by—a `Work Effort`.

### G. Value Exchange & Accounting
* **Invoice / Billing Statement:** A formal request for payment arising from fulfilled `Order Items`, `Shipments`, or `Time Entries`.
* **Payment & Settlement Application:** Separates the transfer of funds (`Payment`) from how those funds are allocated across one or more `Invoices` (supporting partial payments and credit memos).
* **Account & Double-Entry Transaction:** Tracks value balances via immutable, balanced `Ledger Entries` (debits and credits summing to zero) categorized under a hierarchical `Chart of Accounts`.

## 3. Conceptual Modeling Smells & Fixes

| Conceptual Smell | Why It Distorts the Domain | Conceptual Pattern Fix |
| :--- | :--- | :--- |
| **Role-Based Inheritance** (`Customer`, `Employee`, `Supplier` as separate root entities) | Fragments a single real-world person or company across silos; breaks when a customer becomes a vendor or employee. | Model **`Party`** (`Person` / `Organization`) and attach contextual **`Party Roles`** and **`Relationships`**. |
| **Conflating Catalog Spec with Physical Item** | Confuses what you *sell* (marketing specs, BOM) with what you *own or ship* (a dented unit in Warehouse B). | Separate **`Product / Offering`** (definition) from **`Physical Asset`** or **`Inventory Lot`** (occurrence). |
| **Hard-Coded Organizational or Product Levels** (`Division` $\rightarrow$ `Dept` $\rightarrow$ `Team`) | Breaks whenever the business reorganizes or introduces nested product bundles. | Model a recursive **`Composition / Hierarchy`** governed by a **`Structure Type`**. |
| **1:1 Assumptions Between Order, Shipment, and Invoice** | Forces ugly workarounds when orders ship in multiple boxes, backorder, or get billed in milestones. | Model **`Order`**, **`Shipment`**, and **`Invoice`** as distinct lifecycle concepts linked by explicit allocation concepts. |
| **Overwriting State & Prices in Place** | Erases business history, prevents auditing, and makes historical recalculations impossible. | Model **`Validity Periods`** (`effectiveFrom`–`effectiveUntil`) and append-only **`Status / Ledger Events`**. |
| **Technical Entity Names** (`PartyContactMechAssoc`, `OrderItemBillingLink`) | Pollutes the Ubiquitous Language with database jargon that domain experts do not speak. | Rename associative concepts using genuine domain terms (e.g., **`Contact Purpose`**, **`Billed Item`**, **`Assignment`**). |

## 4. Translating Conceptual Archetypes into DDD Tactical Models

When moving from conceptual exploration to Domain-Driven Design code:

1. **Carve Small Aggregates Around Invariants:** Do not turn an entire conceptual diagram into one giant object graph. Group concepts strictly by transactional consistency (e.g., `Order` + `OrderLines` form one Aggregate; `Shipment` is a separate Aggregate referencing `OrderId`).
2. **Turn Descriptive Archetypes into Value Objects:** Concepts like `Quantity`, `Money`, `TimePeriod`, `ContactMechanism` (Address/Email), and `ProductFeature` should be immutable **Value Objects** with domain behavior.
3. **Replace Generic Types with Explicit Domain Methods:** Instead of exposing raw `status_type_id` setters, expose intention-revealing behaviors (`order.approve()`, `shipment.dispatch()`, `invoice.applyPayment(payment)`).

## 5. Execution Workflow for AI Agents

When analyzing a business domain or designing a conceptual model using this skill:

1. **Extract Core Domain Concepts:** Map the business narrative onto the seven universal archetypes (`Party`, `Location`, `Offering/Asset`, `Agreement/Order`, `Fulfillment`, `Work Effort`, `Accounting`).
2. **Separate Definitions from Occurrences:** Split templates/catalogs/rules from runtime instances, assets, and events.
3. **Verify with Bidirectional Sentences:** Write out plain-English relationship rules (`must be` / `may be`) for every association to confirm cardinality and optionality.
4. **Eliminate Database Jargon:** Ensure every entity and relationship is named in crisp Ubiquitous Language understandable by non-technical domain experts.
5. **Define Aggregate Boundaries:** Partition the conceptual model into small, cohesive DDD Aggregates connected by identity and domain events.