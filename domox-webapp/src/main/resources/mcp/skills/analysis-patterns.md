## name: Martin Fowler Analysis Patterns Guide

description: Conceptual domain modeling abstractions, accountability, observations, measurements, accounting patterns, and support architectures based on Martin Fowler's "Analysis Patterns: Reusable Object Models."

# Domain Modeling Skill: Martin Fowler's Analysis Patterns

This skill provides reusable conceptual object models for complex business domains. Unlike design patterns (which solve software implementation problems), **Analysis Patterns** capture recurring structures in business processes—such as organizational hierarchies, measurements, observations, financial accounting, and temporal history. Apply these patterns when designing domain models, database schemas, or enterprise business logic.

## 1. Core Modeling Philosophy

1. **Conceptual vs. Specification vs. Implementation Perspectives:**

   * **Conceptual Perspective:** Models the concepts in the domain itself, independent of software classes or database tables.

   * **Specification Perspective:** Models interfaces and responsibilities of software components.

   * **Implementation Perspective:** Models the actual code structure. Keep conceptual domain models clean before translating them into implementation details.

2. **Operational Level vs. Knowledge Level:**

   * **Operational Level:** Records the actual day-to-day events and instances (e.g., *John Doe had a blood pressure reading of 120/80 on Nov 26*).

   * **Knowledge Level:** Defines the rules, types, and policies that govern what is allowed at the operational level (e.g., *Blood Pressure is a Phenomenon Type measured in mmHg*). Separating these two levels eliminates rigid class hierarchies and hard-coded business rules.

3. **Separate Time and History Explicitly:** Domain facts rarely stay static. Model temporal validity (when a fact was true in the real world vs. when it was recorded in the system) rather than destructively overwriting records.

## 2. Accountability Patterns (People, Organizations & Roles)

Use these patterns to model complex, shifting organizational structures, employment relationships, and permissions without rigid inheritance trees (`Manager`, `Employee`, `Customer` subclasses).

| Pattern | Problem Solved | Structural Solution | 
| ----- | ----- | ----- | 
| **Party** | Both individuals (`Person`) and groups (`Organization`) can enter into contracts, own accounts, or hold responsibilities. | Create an abstract superclass `Party` with `Person` and `Organization` as subtypes so relationships can target either uniformly. | 
| **Organization Hierarchy** | Fixed tiers (`Division -> Department -> Team`) break whenever a company reorganizes. | Model organizations as recursive trees (`Organization` contains parent/child `Organization` links) governed by an `Organization Structure Type` (Knowledge Level). | 
| **Accountability** | A person or organization holds a specific responsibility, role, or reporting relationship toward another party that changes over time. | Reify the relationship into an `Accountability` object linking **Commissioner** (`Party`), **Responsible** (`Party`), `Accountability Type`, and a `Time Period`. | 
| **Party Type / Role** | An individual can simultaneously be an employee, a customer, and a supplier. | Never subclass `Person` for roles. Attach `Party Role` or `Accountability` instances to a single `Person` record. | 
| **Operating Scope** | A party's authority or accountability only applies to specific contexts (e.g., a regional sales manager or specific product line). | Attach `Operating Scope` constraints (geography, product category, financial limit) directly to the `Accountability` relationship. | 

## 3. Observations & Measurements (Quantitative & Qualitative Facts)

Originally derived from healthcare and scientific domains, these patterns apply to any system recording metrics, telemetry, inspections, or attributes (e.g., IoT sensors, HR evaluations, product specs).

* **Quantity:** Never represent physical or financial amounts as bare numbers (`double` or `int`). Always combine an `amount` with a `Unit` (`10 kg`, `50 USD`) into an immutable `Quantity` Value Object capable of safe unit conversion and arithmetic.

* **Measurement:** Records a quantitative observation about a subject (`Party` or `Object`) at a specific point in time. Links `Subject`, `Phenomenon Type` (e.g., *Height*, *CPU Temperature*), `Quantity`, and `Timepoint`.

* **Observation:** Generalizes `Measurement` to include **qualitative** (categorical) facts (e.g., *Eye Color = Blue*, *Status = Critical*). Uses a `Phenomenon` (category) alongside `Phenomenon Type`.

* **Protocol & Hypothesis:**

  * **Protocol:** Captures *how* an observation was made (e.g., resting vs. active heart rate, sensor calibration method).

  * **Hypothesis:** Distinguishes tentative diagnoses, estimates, or unverified claims from confirmed facts (`Evidence`).

* **Associated Observation:** Links cause-and-effect or supporting observations together (e.g., a `Diagnosis` observation supported by multiple `Symptom` observations).

## 4. Inventory & Accounting Patterns (Resource Tracking)

Whenever a domain tracks money, stock, loyalty points, time balances, or resource allocations, avoid mutating a single `balance` column directly. Use double-entry accounting primitives.

| Pattern | Core Concept | Implementation Rules | 
| ----- | ----- | ----- | 
| **Account & Entry** | Instead of overwriting a balance, record every change as an immutable `Entry` attached to an `Account`. | The current balance is derived by summing `Entries` (with periodic `Checkpoints` for performance). Every `Entry` has an `amount` (`Quantity`), `date`, and `Account`. | 
| **Transaction (Double-Entry)** | Resources cannot appear out of thin air or vanish without a trace—every movement has a source and a destination. | Wrap two or more `Entries` inside a `Transaction` whose entries **must sum to zero** (e.g., `-100` from Checking Account, `+100` to Savings Account). | 
| **Posting Rules** | Business events (e.g., *Order Shipped*, *Payroll Run*) automatically generate secondary accounting entries (taxes, fees, commissions). | Define declarative `Posting Rules` at the Knowledge Level that trigger automatically when an `Entry` is posted to an `Account`, generating offsetting entries in tax/fee accounts. | 
| **Summary Account** | Reporting requires rolling up many granular accounts (e.g., regional sub-accounts into a global ledger). | Create composite `Summary Accounts` that dynamically aggregate balances across child `Accounts` without duplicating entries. | 
| **Memo Entry** | Recording informational or pending events (e.g., pending authorizations, projections) that should not affect real balances. | Use dedicated memo accounts excluded from official ledger totals. | 

## 5. Planning & Trading Patterns

* **Proposed vs. Implemented Action:** Separate *plans/schedules* (`Proposed Action`, e.g., a scheduled delivery or medical treatment plan) from *what actually happened* (`Implemented Action`). Link them so you can audit variances between plan and execution.

* **Contract & Portfolio:**

  * **Contract:** Captures formal agreements, obligations, and pricing terms between parties.

  * **Portfolio:** Groups related contracts, assets, or positions together to evaluate aggregate risk, value, or performance.

* **Quote & Scenario:** Model "what-if" pricing or market conditions (`Scenario`) separately from live committed agreements (`Quote` / `Contract`).

## 6. Support Patterns (Time, Identity & Layering)

* **Time Point & Time Period (Range):** Model points in time (`Time Point`) and intervals (`Time Period` with start/end boundaries and intersection/contains logic) as first-class Value Objects.

* **Bitemporal History (Actual Time vs. Transaction Time):**

  * **Valid / Actual Time:** When a fact was true in the real world (e.g., salary raise effective Jan 1).

  * **Transaction / Record Time:** When the system learned about and recorded the fact (e.g., entered into HR software on Jan 15).

  * *Rule:* Never delete or overwrite historical facts; close the previous record's validity interval and insert a new version so past states remain auditable.

* **Identification Scheme:** Real-world entities have multiple external identifiers (SSN, Passport, SKU, ISBN) that change or belong to different issuers. Model identifiers as objects (`Identifier` linked to an `Identification Scheme`) rather than hard-coding columns on the entity.

* **Layered Architecture (Presentation, Application, Domain, Data Source):** Keep conceptual analysis models isolated in the **Domain Layer** so UI changes and database schemas do not distort domain logic.

## 7. Anti-Patterns & Modeling Traps to Avoid

* **Subtype Explosion for Roles:** Creating subclasses like `FullTimeEmployee`, `PartTimeContractor`, `Customer`, and `Vendor` under `Person`. *Fix:* Use `Party` + `Accountability` / `Role`.

* **Hard-Coded Attributes for Domain Facts:** Adding columns like `blood_pressure`, `heart_rate`, `weight` directly to a `Patient` table. *Fix:* Use `Observation` + `Phenomenon Type` when attributes are dynamic, extensible, or require timestamps and provenance.

* **Mutable Balance Fields:** Storing `account.balance += amount` without an immutable ledger of `Entries` and `Transactions`. *Fix:* Use `Account`, `Entry`, and zero-sum `Transaction`.

* **Conflating Knowledge and Operational Levels:** Hard-coding product rules, organizational tiers, or fee schedules inside `if/else` statements instead of modeling configurable rule objects (`Posting Rule`, `Phenomenon Type`, `Accountability Type`).

## 8. Execution Workflow for AI Agents

When designing domain models, schemas, or business logic using this skill:

1. **Separate Knowledge from Operations:** Identify which concepts are dynamic business rules/types (Knowledge Level) versus runtime records/events (Operational Level).

2. **Model Parties & Roles Dynamically:** Replace rigid user/organization inheritance hierarchies with `Party` and time-bounded `Accountability` relationships.

3. **Wrap Primitives in Quantities & Observations:** Convert raw metrics, currencies, and timestamps into `Quantity`, `Time Period`, and `Observation` structures.

4. **Enforce Immutable Audit Trails:** Replace mutable balances with double-entry `Transactions` and apply bitemporal tracking wherever historical accuracy matters.

## 9. The pattern catalogue (this repository's normalisation rules)

A few of the patterns above are applied to *this repository's* model by code, and the machine-readable
list of them is served at `domox://skills/pattern-catalogue` — the same file the normalisation pipeline
reads, so the guidance here and the rule that runs cannot disagree. Read it before authoring a pattern
by hand:

* a pattern marked `mechanical = true` (today P11, `ServiceType`) is **already applied** by
  `SkillNormalisation` — do not re-create it;
* a pattern marked `mechanical = false` (today P10, `PetState`) needs a **judgement** — the
  discriminator is an open-ended adjective, so no rule can decide it. Write it with the
  `createClassCandidate` / `createGeneralization` / `createAssociation` MCP tools, guided by the
  catalogue's `root`, `archetype`, `host` and `association` keys.
