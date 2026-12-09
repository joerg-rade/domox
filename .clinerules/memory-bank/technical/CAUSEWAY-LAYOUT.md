# Causeway layout XML & view models — verified facts

Loaded on demand. Everything here was **verified against Causeway 4.0.0-SNAPSHOT in this repo**,
mostly by reading the sources jars (recipes at the bottom) — not copied from docs. Consult this before
touching a `*.layout.xml`, a `@D3Graph` member, or a view model; re-deriving it costs a dozen tool
calls.

## 1. How a `*.layout.xml` is found — and silently ignored

- The file sits **next to the domain class** and is resolved from the classpath as
  `<SimpleName>.layout.xml` (also `<SimpleName>-<layoutPrefix>.layout.xml` and
  `<SimpleName>.layout.fallback.xml`).
  `domox-domain/pom.xml` declares `src/main/java` as a resource root (excluding `**/*.java`), so the
  XML is copied to `target/classes`. **`mvn clean` wipes it** — the next build re-copies it.
- **A grid that breaks a structural rule is DISCARDED, not reported.** Causeway logs one line at
  metamodel init and then uses its bundled fallback grid:

  ```
  ERROR … GridServiceDefault : Grid metadata errors in domox.dom.requirements.OntologyDiagram:
  <?xml …> … <bs:metadataError>No column and also no tabgroup found with the
  'unreferencedCollections' attribute set</bs:metadataError></bs:grid>
  ```

  After any layout change, grep the boot log for `Grid metadata errors` — a green build and a booting
  app prove nothing.
- **The bundled fallback is narrow**: `FallbackGridProvider` / `GridFallbackLayout.xml` put
  **properties in a `<bs:col span="4">`** (tabs Identity / Other / Metadata) and collections in
  `span="8"`. A diagram that "should" be full width renders in a third of the page, which is how a
  span-4 D3 panel was mistaken for a rendering bug.

## 2. Structural rules of a layout XML

| Rule | Detail |
|---|---|
| `unreferencedCollections="true"` **required** | on some `bs:col` **or** `bs:tabGroup` — even when the type has no collections. Omit it and the whole grid is discarded. |
| Properties live in a `cpt:fieldSet` | `BSCol` exposes `fieldSets` / `collections` / `actions` / `rows` / `tabGroups` / `domainObject` — **no `properties`**. A `<cpt:property>` directly in a `bs:col` is invalid. |
| `cpt:fieldSet` holds properties + actions only | **no collections** (they go directly in a `bs:col`). |
| Marker placement | `unreferencedProperties` on a **`cpt:fieldSet`**; `unreferencedCollections` / `unreferencedActions` on a **`bs:col`** (or `bs:tabGroup`). |
| Guards | `scripts/check-layout-xml.sh` (in `check.sh` step 2, `check.sh --quick`, and CI). |

**Comment trap:** a layout's own explanatory comment tends to *name* the markers
("Causeway requires … `unreferencedCollections="true"`"), so a naive `grep` on the raw file passes a
layout that would in fact be discarded. The check strips comments first — found by negative-testing it,
which is why the check must be negative-tested after any edit.


## 3. `@D3Graph` — a property/type facet, never an action

- `@D3Graph` targets `METHOD`, `FIELD` **and `TYPE`**, but the Wicket extension only honours it on a
  **property** (or on the domain object's type). `D3PanelComponentFactory` registers for
  `UiComponentType.ATTRIBUTE_NAME_AND_VALUE` and keys on the **property's** `D3GraphFacet`.
- **On an action it is a silent no-op** — the action returns its `String` and the viewer renders text.
  The fix is to return a **view model whose property** carries the facet (see `OntologyDiagram`).
- Enforced by `ArchitectureTests.D3Graph_is_only_placed_on_property_getters` (`domox-webapp`): a
  `@D3Graph` method must be named `getX()`/`isX()`.
- Object-level `@D3Graph` resolves its data through `D3GraphAdvisor` (a `ServiceLoader` SPI keyed by
  **class**, so it cannot see per-instance state).
- Panel sizing: the extension's `D3Panel.css` sets `width:100%` + `min-height:400px` on
  `.d3GraphPanel`/`.d3GraphCanvas`; the SVG is `width:100%` of its container. Table-cell specifics
  (teaser, hover popup) are in `.clinerules/memory-bank/technical/D3-DIAGRAM.md`.

## 4. View models (Causeway 4)

- `@DomainObject(nature = Nature.VIEW_MODEL)`. There is **no `@ViewModel`** annotation and **no
  `NatureOfService`** in 4.0.0-SNAPSHOT.
- The **memento is built from the metamodel properties** (getter + setter). A property that is
  `@Programmatic`, or has no getter, does not round-trip; `hidden = Where.EVERYWHERE` **still does**
  (hidden ≠ absent) — which is how `OntologyDiagram` keeps a bookmarkable URL while hiding a redundant
  "Search Term".
- `hideXxx()` is a **no-arg method returning `boolean`** (`HideForContextFacetViaMethod` casts the
  result to `Boolean`) and works for **properties** as well as actions:
  `@MemberSupport public boolean hideMessage() { … }`.
- `Where` constants: `EVERYWHERE, ANYWHERE, OBJECT_FORMS, REFERENCES_PARENT, PARENTED_TABLES,
  STANDALONE_TABLES, ALL_TABLES, ALL_EXCEPT_STANDALONE_TABLES, NOWHERE, NOT_SPECIFIED`.
  `ALL_TABLES` = hidden in tables, still shown on the object page.

## 5. Asserting on the metamodel from an integration test

```java
ManagedObject mo = objectManager.adapt(new OntologyDiagram());          // adapt -> @Inject populated
ObjectMember diagram = mo.objSpec().lookupMember("diagram").orElseThrow();
assertThat(diagram.lookupFacet(D3GraphFacet.class)).isPresent();
assertThat(searchTerm.isVisible(mo, InteractionInitiatedBy.USER, Where.EVERYWHERE).isAllowed()).isFalse();

// proves the view model is renderable as a page (round-trips through its memento)
Bookmark bm = objectManager.bookmark(mo);
OntologyDiagram restored = (OntologyDiagram) objectManager.debookmark(bm).getPojo();
```

`D3GraphFacet` lives in `org.apache.causeway.extensions.d3.metamodel.facet` (jar
`causeway-extensions-d3-metamodel`). `ObjectManager` / `ManagedObject` / `ObjectSpecification` are in
`causeway-core-metamodel`.

## 6. Reading Causeway's own code — the checkout first, the jar only as a fallback

**A full Causeway source checkout is on this machine: `/home/jrade/projects/causeway`** — modules
`core/`, `api/`, `extensions/vw/`, `viewers/`, `commons/`, `persistence/`, `security/`, `starters/`.
It holds the exact files the facts above were derived from, so **read the file** (`read_files` with an
absolute path) rather than extracting a jar:

```
core/metamodel/src/main/java/org/apache/causeway/core/metamodel/services/grid/LayoutResourceLookup.java
core/metamodel/src/main/java/org/apache/causeway/core/metamodel/services/grid/FallbackGridProvider.java
core/metamodel/src/main/java/org/apache/causeway/core/metamodel/services/grid/GridFallbackLayout.xml
core/metamodel/src/main/java/org/apache/causeway/core/metamodel/services/grid/XmlLayoutRespectingFacetInstaller.java
api/applib/src/main/java/org/apache/causeway/applib/layout/grid/bootstrap/BSCol.java
api/applib/src/main/java/org/apache/causeway/applib/layout/component/FieldSet.java
extensions/vw/d3/wicket/ui/…/components/D3Panel.java
extensions/vw/d3/wicket/integration/…/components/D3Panel.css
```

Worth re-reading before a layout change: `LayoutResourceLookup` (resource-name candidates),
`FallbackGridProvider` + `GridFallbackLayout.xml` (the span-4 default), `BSCol`, `FieldSet`,
`XmlLayoutRespectingFacetInstaller`.

**The checkout is OUTSIDE this workspace, so the project-scoped search tools cannot see it.**
`search_codebase` scans the `domox` workspace only — verified: a pattern that exists *solely* in the
checkout (`class XmlLayoutRespectingFacetInstaller`) returns *"No results found … Searched 641 files"* —
and the IDE tools require `projectPath=/home/jrade/projects/domox`. So `grep` is the only way in, and it
must be **scoped to the module you expect**, not run over the whole tree: one session answering a single
question — *"where do our CSS and JS reach the page?"* — spent **59 shell commands `grep`-ing the whole
checkout** (68 of its 204 shell commands touched Causeway at all) before landing in
`viewers/wicket/ui/…/PageAbstract.java`. The module usually names itself in the fact you are chasing:
`viewers/wicket/…` for anything *rendered*, `core/config/…` for a settings property, `core/metamodel/…`
for a layout lookup.

**The jar route is the FALLBACK** — for the exact version this build *resolves*, or when the checkout
is absent. Do not reach for it first: `unzip -p`-per-file over `/tmp` extraction roots was **51% of one
session's reads** (1,959 reads, 103 `unzip` calls) for files the checkout already contained, while no
steering file mentioned it.

```bash
# only when the checkout is missing, or the question is the RESOLVED version
J=$(find ~/.m2/repository/org/apache/causeway -name 'causeway-core-metamodel-*.jar' \
      | grep -vE 'sources|tests' | head -1)
source "$HOME/.sdkman/bin/sdkman-init.sh"   # javap is not on PATH by default
javap -cp "$J" org.apache.causeway.core.metamodel.services.grid.LayoutResourceLookup
unzip -p "${J%.jar}-sources.jar" \
  'org/apache/causeway/core/metamodel/services/grid/FallbackGridProvider.java'
unzip -p "$J" 'org/apache/causeway/core/metamodel/services/grid/GridFallbackLayout.xml'
```

## 7. Related checks

- `scripts/check-layout-xml.sh` — structural rules (§2), negative-tested.
- `ArchitectureTests` (`domox-webapp`) — `@D3Graph` placement, entity/DomainObject conventions.
  Requires **`archunit-junit5-engine`**: with only `archunit-junit5-api` on the classpath surefire
  reports `Tests run: 0` and every rule is silently inert.

## 8. Composition guideline — keep content above the horizon

**Full guideline: `docs/causeway/causeway-ui-layout-guidelines.md`.** The rules that decide the
*shape* of a page, as opposed to the mechanics above:

- **Nothing important below the horizon.** A panel the reader must scroll to discover is a panel
  they do not know exists. The UML class-diagram page stacked PDF + D3 + PlantUML source as three
  full-width rows and the reader reported the page as having one diagram.
- **Several independent panels → `bs:tabGroup`, one `bs:tab` each** — not stacked `bs:col` rows.
  A plain stack stays correct only while the whole page fits on one screen. The shape to copy is in
  `Candidate.layout.xml` (and now `UmlClassDiagram.layout.xml`): `bs:col` → `bs:tabGroup` →
  `bs:tab name="…"` → `bs:row` → `bs:col` → member (`bs:tab` **requires** a `bs:row`, and `bs:row`
  requires a `bs:col`).
- **Tab order is reading order**; the first tab is the default, so the primary artifact goes first.
- **A diagram panel needs the full width** (`span="12"`): the panel fills its container, and the
  container is the only width driver.
- **Tab panels load on demand.** `AjaxBootstrapTabbedPanel` puts **only the selected tab's panel in
  the DOM**; the others are Ajax links (verified live 2026-11: never two panels at once). So a panel
  that measures its container at init never sees a hidden one — but check what it does with a
  zero-width container anyway, since another container can produce one. The D3 `"layout":"uml"`
  payload and the pdf.js viewer both ignore it (payload-driven `viewBox`; `initialScale` defaults to
  the *fixed* `Scale._1_00`, so the container-width auto-scale branch is never taken). A
  **force-layout** D3 panel does not: it lays out in `initialWidth || 800`.

## 9. Wicket in this repo — test bootstrap, taking over a panel, tab names

Loaded on demand. Three things that each cost a test-fix loop to learn; the first now lives in code
(`domox.webapp.unittests.WicketTestSupport`), so a new Wicket unit test starts from a passing render
instead of three failures.

### 9.1 A bare `WicketTester` is not enough for a D3/bootstrap component

`new WicketTester(new WebApplication(){…})` renders a plain panel fine, but a **D3 panel** or an
**`AjaxBootstrapTabbedPanel`** needs three things the real application does at init — and each one fails
differently:

| Missing | Symptom |
|---|---|
| `WicketWebjars.install(app)` | the D3 panel's header references are webjar references; the resource URL cannot be resolved |
| `Bootstrap.install(app)` | `AjaxBootstrapTabbedPanel` has no bootstrap theme or behaviour |
| the package-resource guard's `+*.mjs` / `+*.css` | Wicket's default `SecurePackageResourceGuard` blocks them, so the integration script's URL cannot be generated |

**Extend `domox.webapp.unittests.WicketTestSupport`** — or call
`WicketTestSupport.installD3Prerequisites(app)` on your own application — instead of re-deriving this.
`WicketTestSupport.newTester()` returns a `WicketTester` whose app already does all three, and
`UmlDiagramTabsPanelTest` shows the panel-in-a-synthetic-page idiom
(`tester.startComponentInPage(new XPanel("id", source))`; no markup file of its own is needed).

A test that renders neither a D3 panel nor a bootstrap tab strip does **not** need it:
`StaleComponentRecoveryEndToEndTest` keeps its own plain `WebApplication`.

### 9.2 Taking over a Causeway panel: `ObjectComponentFactoryAbstract`

`ObjectComponentFactoryAbstract` + `appliesExclusivelyIf(…)` is how a *view model* gets a hand-built Wicket
component instead of the generated table — the same mechanism the D3 extension uses. Three traps:

- **A `ComponentFactory` that returns a Wicket `Component` cannot also import
  `org.springframework.stereotype.Component`** (name clash). Write the annotation fully qualified
  (`@org.springframework.stereotype.Component`) — that is why the extension does.
- **Do not hold the view-model pojo in the panel.** A Wicket page is serialized into the session, and the
  pojo holds the model and its entities. Take a small `Serializable` source that reads the object model's
  current pojo on demand (`UmlDiagramTabsPanel.Source` is the pattern).
- Pin the applicability rule as a **pure function of the object's class** — that is what makes
  `UmlDiagramTabsPanelComponentFactoryTest` a guardrail rather than a smoke test.

### 9.3 A tab's label comes from the layout XML — unless the tabs are built in code

A `bs:tab name="…"` label is fixed in the layout XML, and one layout serves every instance of the view
model (`BSTab` exposes `getName`/`setName` only, and `TabGroupPanel.tabsFor` labels each tab from it —
verified against `causeway-applib`). So a tab label **cannot** carry a per-instance value. Two ways out,
both used in this repo:

- a **member-support method** on the view model (`UmlClassDiagram#namedD3Graph()`,
  `MemberNamedFacetViaMethod`) — re-read per instance, which is how the sub-domain name reaches the tab;
- **build the tabs in code** (`UmlDiagramTabsPanel extends AjaxBootstrapTabbedPanel`, one `ITab` per name,
  each payload assembled lazily inside `ITab#getPanel` — the shown tab only).

Only the selected tab's panel is in the DOM, so a panel that measures its container at init never sees a
hidden one (see §8). What the payload then means is in `.clinerules/memory-bank/technical/D3-DIAGRAM.md`.


## 10. Taking over the page HEADER — the persistent left sidebar

`DomoxHeaderPanel` / `DomoxHeaderPanelFactory` (`domox.webapp.config`) put the primary (application)
menu down the left of every page. The facts worth keeping, all verified in this repo:

**Why a component factory and not a layout.** The header is **not part of any layout XML** — the
viewer asks the component registry for a `UiComponentType.HEADER` component and renders whatever comes
back (normally the viewer's own `HeaderPanel`). So the only way to replace it is to register a factory
for that one component type: `ComponentFactoryAbstract` with `super(UiComponentType.HEADER,
DomoxHeaderPanel.class)` and `appliesTo` returning **`APPLIES_EXCLUSIVELY`**. A plugged-in factory is
registered *before* the built-ins, and `APPLIES_EXCLUSIVELY` makes the registry stop looking — without
it, two headers are rendered. Same mechanism as the D3 extension's object-page replacement.

- **`ComponentFactory` + `org.springframework.stereotype.Component` is a NAME CLASH** (Wicket's
  `Component` vs Spring's annotation). Write the annotation fully qualified:
  `@org.springframework.stereotype.Component`. That is why the extension does too.

**The DOM shape is the whole design** (see also the note at the head of the sidebar block in
`domox.css`). `PageAbstract.html` renders `<wicket:container wicket:id="header">` as a **`<body>`
child placed before `<div id="container" class="page container-fluid">`**, and a Wicket panel may have
**several roots**. The panel emits **one** — `<aside class="domox-sidebar">` — which lands as a
body-level sibling of `#container` and holds the **whole** header inside it: the brand, the primary
(application) menu, the secondary menu and the user (tertiary) menu, in that order. There is **no top
navbar any more**; the sidebar is the page's only chrome, on every page. That buys two things at once:

- the sidebar can be `position: fixed` with **no wrapper of our own**;
- the page container is offset by one plain sibling rule in `static/css/domox.css` —
  `.domox-sidebar ~ #container`.

- **ONE top-level element, and the ORDER is load-bearing.** A `~` combinator matches only *following*
  siblings, so the `<aside>` must come **first** for the offset to reach the container. A fixed
  `<aside>` is out of flow, so the order costs nothing visually. Because the offset is a sibling rule
  and the `<aside>` is the header's only root, the offset exists **exactly while the sidebar is on the
  page** — there is no second rule to fall out of step, which is what gives `causeway.no.header` a
  full-width page. A wrapper added "for tidiness", or anything else inserted between the two, breaks
  this silently.
- **The four blocks stack inside the `<aside>`, and that is CSS's job, not the markup's.** The sidebar
  is `display: flex; flex-direction: column`, the brand and the three `<nav class="domox-sidebar-nav-wrap">`
  wrappers are `flex: 0 0 auto`, and the user menu carries `margin-top: auto` so it sits at the
  sidebar's foot whenever there is height to spare (and simply follows the others, with the sidebar
  scrolling, when there is not).
- **`#container` also needs `width: auto`.** `.container-fluid` is `width: 100%`, and 100% *plus* a left
  margin runs past the body's right edge. The viewer hides that with `body { overflow-x: hidden }`, so
  the symptom is **clipped content**, not a scrollbar — which is why the guardrail asserts the
  container's right edge rather than looking for a scrollbar.
- **The page FOOTER is the second thing that has to track the sidebar, and the one the `~ #container`
  offset could NOT reach (rule 2d).** Causeway's `FooterPanel` renders
  `<footer><nav class="navbar navbar-expand-md fixed-bottom …">`, and `PageAbstract.html` places that
  `<footer>` **inside `#container`**. `.fixed-bottom` is `position: fixed; left: 0; right: 0; bottom: 0`
  — a fixed box is positioned against the **viewport**, so `#container`'s own `margin-left` never moved
  it: the bar spanned the whole viewport and, sitting above the sidebar (`z-index` 1030 vs the sidebar's
  1020), painted **over the sidebar's foot**, exactly where the user menu is pinned (rule 2b). So the
  offset is restated as **`left`** on `.domox-sidebar ~ #container .navbar.fixed-bottom` (and, for the
  rail, `:has(input:checked) ~ #container .navbar.fixed-bottom { left: 4rem }`), which puts the footer's
  left edge and the sidebar's right edge on the **same line**. Only `left` is set — the right edge stays
  on the viewport's and the bar keeps reaching the window's bottom. `15rem`/`4rem` are rules 2/6's
  numbers restated for the same reason rule 2 restates rule 1's: a custom property cannot travel
  sideways to a sibling, and here not even to a descendant, because the fixed box's containing block is
  the viewport rather than `#container`. The selector hangs off the same `~` sibling rule as the page
  offset, so with `causeway.no.header` the footer is full width again — one mechanism, no second rule to
  fall out of step.
- **Ids must avoid the viewer's own `#sidebar-wrapper` / `#wrapper`** — those belong to Causeway's
  slide-out action-prompt panel (`ActionPromptSidebar`). The sidebar is `#domoxSidebar`.
- **The brand row carries a collapse / expand toggle, and the collapsed state is pure CSS.** The
  toggle is a `<label class="domox-sidebar-toggle">` wrapping a visually-hidden
  `<input type="checkbox" class="domox-sidebar-toggle-input">` and the FontAwesome glyph
  (`fa-angles-left`, flipped to `fa-angles-right` when collapsed) — inside `.domox-sidebar-brand`, after
  the `applicationName` anchor. **There is no JavaScript**: `domox-webapp` ships no custom JS *wired in*
  (see §11 — Causeway has **both** a `css` and a `js` setting; DoMoX configures only `css`, and the
  `static/scripts/application.js` stub is referenced nowhere), so the state is the checkbox and the
  styling is read by
  `.domox-sidebar:has(input:checked)` in `domox.css` rule 6. The label is what makes the hidden checkbox
  clickable, and keeping it focusable is what makes it keyboard-operable; `.domox-sidebar-brand` is
  `display: flex`, so `margin-left: auto` on the label is what puts it at the row's far end. Two rules
  change together or the page overlaps the rail: the `<aside>`'s own `width: 4rem` and the
  `.domox-sidebar:has(input:checked) ~ #container { margin-left: 4rem }` offset — the same `~` sibling
  rule re-stated, not a second mechanism. **The collapsed state does not survive navigation** (no script
  means no storage): every page load starts expanded. Persisting it would take a session-scoped Wicket
  model, not more CSS. **One trap in the collapsed styling: a row's icon is not always outside the label
  spans the rail hides.** The user row's `fa-user` glyph is wrapped in the `<span>` Causeway's own markup
  puts around it (`<span wicket:id="userIcon">`), and `addUserName` renders that span exactly when the user
  has no avatar — i.e. it is then the row's only icon. So the label rule must exempt a span that holds an
  `<i>` (`> span:not(:has(> i))`), or the rail loses the icon with the labels and shows a blank user row
  (2026-12).
- **`causeway.no.header`** hides the whole panel (`onConfigure`, exactly as the viewer's `HeaderPanel`
  does), so the sidebar *and* its offset disappear together. On the **error page** the panel is still
  rendered but the sidebar container is `setVisible(false)` — that is why the offset rule is scoped
  rather than unconditional.

**The menu bars are Causeway's own, moved not copied.** Each bar is built through the
`UiComponentType.SERVICE_ACTIONS` factory (`ServiceActionsPanel`) with a `ServiceActionsModel(NavbarSection)`
— the same call the viewer's header makes — so icons, interaction vetoes, section labels and sub-menus
all keep working and the panel never has to know how a menu action becomes a link. **All three bars go
into the sidebar container** — primary, secondary, and the tertiary (user dropdown), which is the
markup the panel already carries. One trap: `container.add(bar)` must be given the container **whose
markup is being rendered** for that id, because Wicket resolves a child id against it — the two are not
interchangeable.

**A `position: absolute` dropdown is clipped by the sidebar's own `overflow-y: auto`.** So the sub-menu
is forced **out of the sidebar** with `position: fixed` (`.domox-sidebar-nav .dropdown-menu`) — a
readable popup over the page in **both** sidebar states, wide *or* collapsed, never an in-place list
squeezed into the sidebar's width. The `!important`s are required because Bootstrap's dropdown JS
(Popper) writes `position`/`transform`/`inset` as **inline styles**, which no stylesheet rule can beat.
`fixed` is the only way out of the sidebar: `absolute` is still clipped by the `overflow`, `fixed` is
viewport-anchored — which holds only while no ancestor between the menu and the viewport carries a
`transform`/`filter`/`contain`, the precondition the probe asserts. The popup hangs off its own row via
`top`/`bottom: auto` (its *static position*), and its `left` reads the sidebar's **current** width from
the `--domox-sidebar-w` custom property (`15rem` normally, `4rem` in the rail — rule 6 overrides it), so
the popup's left edge tracks the sidebar's right edge without a second hard-coded number;
`width: max-content` + a `min-width` keeps the labels on one line, bounded by `max-width`/`max-height`.
**Two rows are the exception, and both open *upward* — by two different means (rules 4a and 4b).**
The user menu (rule 4a) is the one row pinned to the sidebar's foot (`margin-top: auto`), so `top: auto`
would grow its popup down past the viewport and put the last lines out of reach. That row's distance from
the viewport's foot *is* knowable — the sidebar is `top: 0; bottom: 0` with no padding, so the only gap
under it is its `<ul>`'s own `padding-bottom` — so that gap is declared once as `--domox-nav-pad-y` and
read in both places, and `.domox-sidebar-user .dropdown-menu { bottom: var(--domox-nav-pad-y) }` lands the
popup's bottom edge on the row's bottom edge; that rule must sit **after** the generic one (equal
specificity, so source order decides).
**Prototyping (rule 4b) is the primary menu's *last* row, and its distance from the foot is NOT
knowable** — it depends on how many rows the app emits and on how far the sidebar is scrolled — so rule 4b
names no edge at all: it shifts the popup by **its own height** (`transform: translateY(-100%)`), which —
rule 4 having already hung it off the row's bottom edge — lands that edge exactly on the row's bottom edge.
Same alignment, no constant, correct for any number of rows. That last row needs it because its popup opens
down from well inside the page, and a menu whose content *fits* rule 4's `max-height` has **no scrollbar**
— so `overflow-y: auto` does not save the lines below the fold, and scrolling the sidebar does not either
(the popup is `fixed`). It carries one class more than rule 4 and must come after it (rule 4's
`transform: none` is `!important`).
Three honest limits, all pinned by the probe rather than hidden: a `fixed` box's static position is
resolved once, so the popup does **not** follow its row when the *sidebar* scrolls (harmless for both
upward rules — the popup stays fully on screen, merely no longer flush with its row); a menu opened from a
row near the viewport's foot grows downward and can reach past it (`max-height` + `overflow-y` keep it
scrollable — *unless* the content fits, which is exactly why the two upward rules exist); and a popup taller
than its row's offset from the viewport's **top** runs off the top edge instead.

**Testing it without a Causeway session.** `DomoxHeaderPanel extends PanelAbstract<String,
Model<String>>` and calls the *virtual* `getHeaderModel()` in `onInitialize()`, so a `WicketTester` test
overrides that method to hand in a hand-built `HeaderUiModel`, plus a plain `WebApplication` implementing
`HasComponentFactoryRegistry` with one stub `SERVICE_ACTIONS` factory (see `DomoxHeaderPanelTest` — the
stub renders the section's `cssClass()`, so the document records *which* section each bar was built
from). Note the registry field must be `transient`: Wicket serializes the session, and a
`ComponentFactoryRegistry` is not serializable.

**Guardrails.** `scripts/verify-sidebar-render.sh` (a `check.sh` step and a CI step) renders the real
DOM shape with the real `domox.css` + Bootstrap (CSS *and* JS bundle) in headless Chromium and asserts
the geometry, that the brand and all three menus are stacked inside the single `<aside>` (and that no
top navbar is left), the container offset, that the sub-menu **pops out as a readable `position: fixed`
popup over the page in BOTH sidebar states — wide and collapsed** (wide enough for one-line labels,
flush to the sidebar's/rail's edge, hanging off its own row, on-screen), **that both upward-opening menus
— the user menu (rule 4a) and the primary menu's last row, Prototyping (rule 4b) — land their bottom edge
on their own row's and keep their last line inside the viewport**, that the fixed page footer's left edge
lands on the sidebar's/rail's right edge and its box does not intersect the sidebar's, and that the
offset
vanishes with the sidebar. It also drives the **collapse toggle** end to end — ticking the checkbox and
re-measuring, which is exactly what a user's click does — asserting the toggle's placement at the brand
row's far right, the expanded state, the rail (4rem, `#container` offset following it, labels hidden, no
overflow, the glyph flipped to `f101`, every menu glyph still drawn — the primary rows' `::before` glyphs
**and the user row's own icon**) and the restore on a second tick.  The user icon is asserted separately
because it is the one icon a row keeps INSIDE a `<span>` — the avatar, or the `fa-user` glyph beside it when
the user has no avatar — so a label rule written as a bare `> span` hides it together with the labels and the
rail draws a **blank user row** (2026-12: seen in the app, and invisible to every check until the fixture
carried that row's real markup, `<span><i class="fa fa-fw fa-user"></i></span>`).
**That probe renders a HAND-COPIED fixture, so a second copy of the markup
exists and can drift** — it did (2026-12: the fixture carried `primary`/`secondary` on two menu `<ul>`s the
panel never emits), and nothing noticed, because the probe only checks geometry. `scripts/check-sidebar-fixture.sh`
(a `check.sh` step and a CI step) closes that: it extracts the ordered `domox-*` class tokens of the panel's
real `<aside class="domox-sidebar">` and of the fixture's and fails on an added, renamed, dropped or reordered
project-namespaced class — deliberately ignoring the non-project markup (`nav-item`, `dropdown-menu`, …) the
fixture needs to be renderable. `DomoxHeaderPanelFactoryTest` pins the `APPLIES_EXCLUSIVELY` rule as a pure
function; `DomoxHeaderPanelTest` pins which menu bar lands where — and that the whole header is one
sidebar, with the brand row carrying the collapse toggle (a `<label>` wrapping the checkbox — the
nesting *is* the mechanism, since it is what makes `:has(input:checked)` reach the `<aside>`). Both are
container-free and run in `check.sh`.

## 11. Where our CSS and JS reach the rendered page

**Both are plain settings under `causeway.viewer.wicket` — and Causeway has a `js` setting as well as a
`css` one** (a previous version of this file claimed otherwise; it was wrong). `PageAbstract.renderHead`
renders each as a bare, **version-less** `<link>` / `<script>`:

```java
// viewers/wicket/ui/…/pages/PageAbstract.java:244-252
getWicketViewerSettings().css().ifPresent(css -> response.render(CssReferenceHeaderItem.forUrl(css)));
getWicketViewerSettings().js() .ifPresent(js  -> response.render(JavaScriptReferenceHeaderItem.forUrl(js)));
```

- the settings are `Optional<String>` fields on `CausewayConfiguration.Viewer.Wicket` — `css` at
  `core/config/…/CausewayConfiguration.java:3058`, `js` at `:3087` (a third, `liveReloadUrl`, is rendered
  as another `<script>` at `:254`);
- the value is used **verbatim**, so a relative path resolves against
  `domox-webapp/src/main/resources/static/`;
- **DoMoX sets only `css: css/domox.css`** (`application.yml:64`) and **no `js` at all** — so
  `getWicketViewerSettings().js()` is empty and no application script is ever emitted.

**Two traps.**

1. **`static/scripts/application.js` is NOT wired.** It exists — an empty `$(document).ready` stub — but
   nothing references it (a repo-wide grep finds zero hits outside `target/`), and it is not even at
   Causeway's conventional path (`js/application.js`, i.e. `static/js/`). Do not assume it runs; it does
   not. To ship a script, set `causeway.viewer.wicket.js` to a path under `static/`.
2. **A version-less `<link>` makes the *file name* the cache key.** That is why the stylesheet is
   `domox.css` and not `application.css`: a same-name edit can be served from cache and look like a no-op
   even after a clean rebuild. The note at `application.yml:58-63` records this, and
   `spring.web.resources.cache.cachecontrol.no-cache` guards future edits.

So `domox.css` is the **only** asset injected through Causeway's own hook; the header takeover (§10) and
the diagram panel carry their own resources through Wicket, and the browser fixtures (`verify-*.sh`) load
the source-tree files directly.


