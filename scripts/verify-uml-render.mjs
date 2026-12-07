/**
 * Headless-Chromium assertion client for scripts/verify-uml-render.sh
 *
 * Asserts that the STATIC UML branch of `d3-integration.mjs` draws what the payload says: one box per
 * node, one path per connector, an arrow marker on every generalization, the legend, and the payload's
 * own canvas as the SVG viewBox.  The *geometry* is asserted over the real model by
 * `UmlLayoutIntegrityTest`; this is about the client not dropping any of it.
 *
 * It does the same for the FORCE branch (the assembled model's seed grid) and for the PACKAGE flavour of
 * it (`"packages":true`, the sub-domain overview) — there each node is drawn as a UML package symbol
 * instead of a class box, with the sub-domain's outward classes in the body — each of those a link to the
 * class it stands for, so a line the payload tied to no row must stay plain text that opens nothing.
 *
 * Usage:  node scripts/verify-uml-render.mjs <cdp-port>
 * Exit:   0 = all assertions hold, 1 = at least one failed, 2 = usage/connection error.
 */
const port = process.argv[2];
if (!port) {
    console.error('usage: node scripts/verify-uml-render.mjs <cdp-port>');
    process.exit(2);
}

// ---- CDP plumbing -----------------------------------------------------------

const sleep = ms => new Promise(r => setTimeout(r, ms));

async function firstPageTarget() {
    for (let i = 0; i < 40; i++) {
        try {
            const res = await fetch(`http://127.0.0.1:${port}/json`);
            const page = (await res.json()).find(t => t.type === 'page' && t.webSocketDebuggerUrl);
            if (page) return page;
        } catch { /* not up yet */ }
        await sleep(250);
    }
    throw new Error(`no CDP page target on port ${port}`);
}

const target = await firstPageTarget();
const ws = new WebSocket(target.webSocketDebuggerUrl);
let seq = 0;
const pending = new Map();
const send = (method, params) => new Promise(resolve => {
    const id = ++seq;
    pending.set(id, resolve);
    ws.send(JSON.stringify({ id, method, params }));
});
ws.addEventListener('message', ev => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg.result); pending.delete(msg.id); }
});
await new Promise(r => ws.addEventListener('open', r));
await send('Runtime.enable', {});

// The static renderer runs synchronously inside init(); wait a beat regardless.
await sleep(400);

// ---- measurement ------------------------------------------------------------

const MEASURE = `(() => {
  const svg = document.querySelector('#d3CanvasFixture svg');
  if (!svg) return JSON.stringify({ error: 'the renderer produced no svg' });
  const layer = svg.querySelector('g.uml-layer');
  const paths = layer ? Array.from(layer.querySelectorAll('path')) : [];
  const legend = svg.querySelector('g.uml-legend');
  return JSON.stringify({
    viewBox: svg.getAttribute('viewBox'),
    boxes: layer ? layer.querySelectorAll('g.uml-class').length : 0,
    boxNames: layer ? Array.from(layer.querySelectorAll('g.uml-class text')).map(t => t.textContent) : [],
    paths: paths.length,
    arrowed: paths.filter(p => p.getAttribute('marker-end')).length,
    strokes: paths.map(p => p.getAttribute('stroke')),
    labels: layer ? Array.from(layer.querySelectorAll('g.uml-class')).map(g => {
        const t = g.querySelector('text'), r = g.querySelector('rect');
        return { name: t.textContent, text: t.getComputedTextLength(),
                 box: parseFloat(r.getAttribute('width')), font: parseFloat(getComputedStyle(t).fontSize) };
    }) : [],
    linkLabels: layer ? Array.from(layer.querySelectorAll('text'))
        .filter(t => t.textContent === 'rel')
        .map(t => ({ x: parseFloat(t.getAttribute('x')), y: parseFloat(t.getAttribute('y')),
                     anchor: t.getAttribute('text-anchor'), stroke: t.getAttribute('stroke'),
                     paintOrder: t.getAttribute('paint-order') })) : [],
    legend: !!legend,
    legendRows: legend ? legend.querySelectorAll('text').length : 0,
    // A legend row prints its label only; the explanation the payload carries for it is the row's tooltip.
    legendTexts: legend ? Array.from(legend.querySelectorAll('text')).map(t => t.textContent) : [],
    legendTitles: legend ? Array.from(legend.querySelectorAll('title')).map(t => t.textContent) : []
  });
})()`;

const out = await send('Runtime.evaluate', { expression: MEASURE, returnByValue: true });
const m = JSON.parse(out.result.value);

// ---- measurement: the force branch ------------------------------------------

const MEASURE_FORCE = `(() => {
  const svg = document.querySelector('#d3CanvasForce svg');
  if (!svg) return JSON.stringify({ error: 'the force renderer produced no svg' });
  const layer = svg.querySelector('g.uml-layer');
  if (!layer) return JSON.stringify({ error: 'the force renderer produced no uml-layer' });
  const boxes = Array.from(layer.querySelectorAll('g.uml-class'));
  const world = g => {
    const t = /translate\\(([-\\d.]+),([-\\d.]+)\\)/.exec(g.getAttribute('transform') || '');
    const r = g.querySelector('rect.uml-box');
    const w = parseFloat(r.getAttribute('width')), h = parseFloat(r.getAttribute('height'));
    return { cx: parseFloat(t[1]), cy: parseFloat(t[2]), w: w, h: h };
  };
  // How far the deepest pair of boxes still overlaps after the simulation settled.  A rectangular
  // collision force is what keeps this at zero; a circular one would leave the corners interpenetrating.
  let worst = 0;
  for (let i = 0; i < boxes.length; i++) {
    for (let j = i + 1; j < boxes.length; j++) {
      const a = world(boxes[i]), b = world(boxes[j]);
      const ox = (a.w + b.w) / 2 - Math.abs(b.cx - a.cx);
      const oy = (a.h + b.h) / 2 - Math.abs(b.cy - a.cy);
      if (ox > 0 && oy > 0) worst = Math.max(worst, Math.min(ox, oy));
    }
  }
  // How far the simulation moved each box from the seed the payload gave it.  The seed is a *layout*,
  // not a suggestion: the server has already placed every box (hierarchy stacked top-down, sub-domains in
  // bands, each band packed so collaborators sit together), so the anchors are strong and the links weak
  // and the simulation may only relax it.  A retune that lets the boxes float dissolves the seed and a
  // whole-model diagram collapses into one cloud — which is exactly how a super-class and its sub-classes
  // once ended up far apart with the connector crossing the boxes between them.  The seed is read from
  // the fixture's payload (a top-level var in a classic script, so it is a page global); the DOM only
  // holds the settled position, and the boxes are appended in node order, which boxNames pins.
  const seedNodes = (window.FORCE_PAYLOAD || {}).nodes || [];
  const drifts = boxes.map((g, i) => {
    const n = seedNodes[i];
    if (!n) return null;
    // The payload's x/y is the box's top-left; the anchors hold the box's *centre* (seedX = n.x + w/2,
    // with the box's own measured w/h), so the seed centre is read the same way.
    const b = world(g);
    const dx = Math.abs(b.cx - (n.x + b.w / 2)), dy = Math.abs(b.cy - (n.y + b.h / 2));
    return { name: n.id, dx: dx, dy: dy };
  });
  const worstDrift = drifts.reduce((m, d) => d ? Math.max(m, Math.max(d.dx, d.dy)) : m, 0);
  const texts = [];
  boxes.forEach(g => {
    const r = g.querySelector('rect.uml-box');
    const box = parseFloat(r.getAttribute('width'));
    g.querySelectorAll('text').forEach(t => texts.push({
      name: t.textContent, box: box,
      text: t.getComputedTextLength(),
      font: parseFloat(getComputedStyle(t).fontSize)
    }));
  });
  const lines = Array.from(layer.querySelectorAll('line.uml-link'));
  const legend = svg.querySelector('g.uml-legend');
  const rel = Array.from(layer.querySelectorAll('text.uml-link-label'))
      .find(t => t.textContent === 'rel');
  // The click-through: a box the payload ties to a domain row must open that row's page, and a box with
  // no row behind it must do nothing.  window.open is stubbed for the duration of the probe, so the
  // fixture needs no second page — and the URL is read back exactly as the client built it.
  const byName = n => boxes.find(g => { const t = g.querySelector('text.uml-name'); return t && t.textContent === n; });
  // What makes the name read as a link.  Chromium computes text-decoration-line from the
  // text-decoration attribute the renderer sets; the shorthand is the fallback for a build that
  // reports only that.  The check is a regex test on the string, so either spelling answers.
  const decorationOf = el => {
    const s = getComputedStyle(el);
    return s.textDecorationLine || s.textDecoration || '';
  };
  const realOpen = window.open;
  let opened = null;
  window.open = function (url) { opened = url; return null; };
  const clickable = byName('Alpha'), inert = byName('Beta');
  if (clickable) clickable.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
  const clickableUrl = opened;
  opened = null;
  if (inert) inert.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
  const inertUrl = opened;
  // The pieces of a method line: a method name and each argument type are their own link — the underline
  // *appears on hover* (unlike the class name's permanent underline), and a click opens that row's page.
  // Box b's first method line is approve(till: Till), split into pieces by the payload, and its second
  // close() is a single piece; the pieces of every box are read back with the text each draws, its
  // cursor, the decoration before/while-hovered/after-leaving, and the URL a click opens.
  const methodPieces = Array.from(layer.querySelectorAll('text.uml-member tspan')).map(function (t) {
    opened = null;
    const before = decorationOf(t);
    t.dispatchEvent(new MouseEvent('mouseenter', { bubbles: false }));
    const hovered = decorationOf(t);
    t.dispatchEvent(new MouseEvent('mouseleave', { bubbles: false }));
    const afterLeave = decorationOf(t);
    t.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
    return { text: t.textContent, cursor: getComputedStyle(t).cursor,
             before: before, hovered: hovered, afterLeave: afterLeave, url: opened };
  });
  window.open = realOpen;
  return JSON.stringify({
    settled: svg.getAttribute('data-uml-settled'),
    viewBox: svg.getAttribute('viewBox'),
    svgHeight: parseFloat(svg.getAttribute('height')),
    containerWidth: document.querySelector('#d3CanvasForce').clientWidth,
    expectedTall: Math.round((window.innerHeight || 0) * 0.75),
    boxes: boxes.length,
    boxNames: boxes.map(g => { const t = g.querySelector('text.uml-name'); return t ? t.textContent : null; }),
    nameStyles: boxes.map(g => { const t = g.querySelector('text.uml-name'); return t ? getComputedStyle(t).fontStyle : null; }),
    // The DDD stereotype, drawn above the name as <<...>> where the payload classified the box.  Its y is
    // read back so a check can prove it sits *above* the name, not merely that it exists.
    stereotypes: boxes.map(g => {
      const s = g.querySelector('text.uml-stereotype');
      return s ? { text: s.textContent, y: parseFloat(s.getAttribute('y')),
                   font: parseFloat(getComputedStyle(s).fontSize) } : null;
    }),
    nameYs: boxes.map(g => { const t = g.querySelector('text.uml-name'); return t ? parseFloat(t.getAttribute('y')) : null; }),
    // The reviewer's semantic icon, drawn in the name compartment where the payload carries one.  Both
    // halves are read back — the glyph as the character the client actually built, its tooltip, the font
    // it needs (the codepoint only renders under the bundled webjar's family at the solid weight), and
    // how the name shares the compartment with it (the name is shifted right and shrunk by the reserve).
    icons: boxes.map(g => {
      const glyph = g.querySelector('text.uml-icon-glyph');
      if (!glyph) return null;
      const t = g.querySelector('text.uml-name');
      const s = getComputedStyle(glyph);
      const title = g.querySelector('g.uml-icon title');
      return {
        glyph: glyph.textContent,
        codePoint: glyph.textContent.codePointAt(0),
        title: title ? title.textContent : null,
        fontFamily: s.fontFamily,
        fontWeight: s.fontWeight,
        fontSize: parseFloat(s.fontSize),
        x: parseFloat(glyph.getAttribute('x')),
        nameX: t ? parseFloat(t.getAttribute('x')) : null,
        nameText: t ? t.getComputedTextLength() : null,
        boxWidth: parseFloat(g.querySelector('rect.uml-box').getAttribute('width'))
      };
    }),
    fills: boxes.map(g => g.querySelector('rect.uml-box').getAttribute('fill')),
    connectors: lines.length,
    routedPaths: layer.querySelectorAll('path').length,
    arrowed: lines.filter(l => l.getAttribute('marker-end')).length,
    strokes: lines.map(l => l.getAttribute('stroke')),
    // How each connector is drawn, read off the element the client built rather than off the payload: the
    // dash of a dependency and the diamond an aggregation or a composition opens with (at the *source*,
    // which is the whole).  The class attribute carries the kind, so a check can name the one it means.
    notations: lines.map(l => ({
      kind: (l.getAttribute('class') || '').replace('uml-link uml-link-', ''),
      dash: l.getAttribute('stroke-dasharray'),
      start: l.getAttribute('marker-start'),
      end: l.getAttribute('marker-end')
    })),
    // The two diamonds themselves: their id and the fill of the path inside, which is the whole
    // difference between an aggregation (hollow) and a composition (filled).
    diamonds: Array.from(svg.querySelectorAll('defs marker')).map(m => ({
      id: m.getAttribute('id'),
      fill: m.querySelector('path') ? m.querySelector('path').getAttribute('fill') : null
    })),
    // The weight of each connector, in payload order.  On a *class* diagram every edge keeps the plain
    // weight: the label is the verb of the relation ("owns", "is a"), so it is not a count to draw.
    linkWidths: lines.map(l => parseFloat(l.getAttribute('stroke-width'))),
    memberLines: Array.from(layer.querySelectorAll('text.uml-member')).map(t => t.textContent),
    methodPieces: methodPieces,
    separators: layer.querySelectorAll('line.uml-separator').length,
    texts: texts,
    worstOverlap: worst,
    worstDrift: worstDrift,
    drifts: drifts,
    linkLabel: rel ? { x: parseFloat(rel.getAttribute('x')), y: parseFloat(rel.getAttribute('y')),
                       stroke: rel.getAttribute('stroke'), paintOrder: rel.getAttribute('paint-order') } : null,
    cursors: boxes.map(g => { const t = g.querySelector('text.uml-name');
                              return { name: t ? t.textContent : null, cursor: getComputedStyle(g).cursor,
                                       decoration: t ? decorationOf(t) : null }; }),
    clickableUrl: clickableUrl,
    inertUrl: inertUrl,
    legend: !!legend,
    legendRows: legend ? legend.querySelectorAll('text').length : 0,
    // A legend row prints its label only; the explanation the payload carries for it is the row's tooltip.
    legendTexts: legend ? Array.from(legend.querySelectorAll('text')).map(t => t.textContent) : [],
    legendTitles: legend ? Array.from(legend.querySelectorAll('title')).map(t => t.textContent) : [],
    // The swatch drawn for each row, in the same order as the labels — so a row's own label indexes its
    // symbol.  A swatch is a line (dashed or not) and, for a generalization or a whole/part relation, a
    // path whose fill is the difference between a hollow and a filled diamond.
    legendSwatches: legend ? Array.from(legend.querySelectorAll('g')).map(g => {
      const line = g.querySelector('line');
      const path = g.querySelector('path');
      return { dash: line ? line.getAttribute('stroke-dasharray') : null,
               fill: path ? path.getAttribute('fill') : null };
    }) : []
  });
})()`;

const outForce = await send('Runtime.evaluate', { expression: MEASURE_FORCE, returnByValue: true });
const f = JSON.parse(outForce.result.value);

// ---- measurement: the package branch (the sub-domain overview) ---------------

// `"packages":true` is the sub-domain overview: each node is a sub-domain drawn as a UML *package* — a tab
// carrying the name over a body listing the classes of that sub-domain that relate to a class outside it.
// The box the simulation moves is the class box's rectangle, so the geometry is unchanged; what is asserted
// here is that the client draws the symbol and the contents, and that it draws no compartment separators
// (a package has a body, not compartments).
const MEASURE_PACKAGES = `(() => {
  const svg = document.querySelector('#d3CanvasPackages svg');
  if (!svg) return JSON.stringify({ error: 'the package renderer produced no svg' });
  const layer = svg.querySelector('g.uml-layer');
  if (!layer) return JSON.stringify({ error: 'the package renderer produced no uml-layer' });
  const boxes = Array.from(layer.querySelectorAll('g.uml-class'));
  const measured = boxes.map(g => {
    const tab = g.querySelector('path.uml-package-tab');
    const body = g.querySelector('rect.uml-package-body');
    const name = g.querySelector('text.uml-name');
    const box = g.querySelector('rect.uml-box');
    const tb = tab ? tab.getBBox() : null, nb = name ? name.getBBox() : null, bb = body ? body.getBBox() : null;
    return {
      classes: g.getAttribute('class'),
      name: name ? name.textContent : null,
      font: name ? parseFloat(getComputedStyle(name).fontSize) : null,
      tab: tb ? { x: tb.x, y: tb.y, w: tb.width, h: tb.height } : null,
      body: bb ? { x: bb.x, y: bb.y, w: bb.width, h: bb.height } : null,
      boxH: box ? parseFloat(box.getAttribute('height')) : null,
      // The name must sit *in* the tab — horizontally and vertically — which is what makes the tab read as
      // the package's name compartment rather than as a stray rectangle behind the text.
      nameInTab: (tb && nb)
          ? (nb.x >= tb.x - 1 && nb.x + nb.width <= tb.x + tb.width + 1
             && nb.y >= tb.y - 1 && nb.y + nb.height <= tb.y + tb.height + 1)
          : false,
      // A package stands for a *sub-domain*, not a domain row: it is never a click-through, so its name
      // must not carry the underline that marks one.  text-decoration-line is what Chromium computes
      // from the attribute; the shorthand is the fallback.
      underlined: name
          ? /underline/.test(getComputedStyle(name).textDecorationLine
                             || getComputedStyle(name).textDecoration || '')
          : null
    };
  });
  const legend = svg.querySelector('g.uml-legend');
  // A package's *content line* that stands for a class is a link: underlined (the cue that shows before the
  // pointer arrives), a pointer cursor, and a click that opens that class's page.  A line the payload did
  // not tie to a row keeps all three absent.  window.open is stubbed for the duration of the probe, so
  // every line can be clicked in one pass and the URL read back exactly as the client built it.
  const decorationOf = el => {
    const s = getComputedStyle(el);
    return s.textDecorationLine || s.textDecoration || '';
  };
  const realOpen = window.open;
  let opened = null;
  window.open = function (url) { opened = url; return null; };
  const contentLines = Array.from(layer.querySelectorAll('text.uml-member')).map(el => {
    opened = null;
    el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
    return { name: el.textContent, decoration: decorationOf(el),
             cursor: getComputedStyle(el).cursor, url: opened };
  });
  window.open = realOpen;
  return JSON.stringify({
    settled: svg.getAttribute('data-uml-settled'),
    viewBox: svg.getAttribute('viewBox'),
    boxes: boxes.length,
    measured: measured,
    memberLines: Array.from(layer.querySelectorAll('text.uml-member')).map(t => t.textContent),
    contentLines: contentLines,
    separators: layer.querySelectorAll('line.uml-separator').length,
    // The overview's connectors, in payload order, with the label each carries: the count is drawn twice —
    // printed, and as the weight of the line (see umlLinkWeight).
    linkWidths: Array.from(layer.querySelectorAll('line.uml-link'))
        .map(l => parseFloat(l.getAttribute('stroke-width'))),
    linkLabels: Array.from(layer.querySelectorAll('text.uml-link-label')).map(t => t.textContent),
    // The count on an overview connector is explained by *hovering* the line: the payload's 'members' are the
    // collaborations the count stands for, and the client draws them in a box.  A headless probe has no
    // pointer, so the hover is dispatched — and the box is then read back out of the DOM, so a 'members'
    // list that arrives but is never drawn cannot pass.  A connector with no members must have no hit line
    // at all, or a pointer over it would open an empty box.
    linkHits: layer.querySelectorAll('line.uml-link-hit').length,
    linkInfo: (function () {
        var hit = layer.querySelector('line.uml-link-hit');
        if (!hit) return null;
        var hr = hit.getBoundingClientRect();
        hit.dispatchEvent(new MouseEvent('mouseenter', { bubbles: false }));
        var box = layer.querySelector('g.uml-link-info');
        var spans = box ? Array.from(box.querySelectorAll('text tspan')) : [];
        var rect = box ? box.querySelector('rect') : null;
        var out = {
            visible: box ? getComputedStyle(box).visibility === 'visible' : false,
            rows: spans.map(t => t.textContent),
            bold: spans.map(t => t.getAttribute('font-weight')),
            cursor: getComputedStyle(hit).cursor,
            hitWidth: parseFloat(getComputedStyle(hit).strokeWidth),
            rectW: rect ? parseFloat(rect.getAttribute('width')) : null,
            rectH: rect ? parseFloat(rect.getAttribute('height')) : null,
            // The box is lifted clear of the line it explains rather than drawn over it: its bottom edge is
            // above the connector's own midpoint, in screen space (the zoom transform is in these numbers).
            aboveLine: rect
                ? rect.getBoundingClientRect().bottom <= (hr.top + hr.bottom) / 2
                : null
        };
        hit.dispatchEvent(new MouseEvent('mouseleave', { bubbles: false }));
        out.hiddenAfterLeave = box ? getComputedStyle(box).visibility !== 'visible' : false;
        return out;
    })(),
    tabs: layer.querySelectorAll('path.uml-package-tab').length,
    bodies: layer.querySelectorAll('rect.uml-package-body').length,
    legend: !!legend,
    legendRows: legend ? Array.from(legend.querySelectorAll('text')).map(t => t.textContent) : [],
    legendTitles: legend ? Array.from(legend.querySelectorAll('title')).map(t => t.textContent) : [],
    // How much of the legend box stands empty to the right of the widest row, in screen pixels: the box is
    // measured to the label, so this is its padding and nothing more.
    legendGap: legend ? (function () {
        var boxRight = legend.getBoundingClientRect().right;
        var widest = Math.max.apply(null, Array.from(legend.querySelectorAll('text'))
            .map(function (t) { return t.getBoundingClientRect().right; }));
        return Math.round(boxRight - widest);
    })() : null
  });
})()`;

const outPackages = await send('Runtime.evaluate', { expression: MEASURE_PACKAGES, returnByValue: true });
const p = JSON.parse(outPackages.result.value);

// ---- measurement: the legend's left inset, at two container widths -----------

// The legend is pinned to the container's left edge in *CSS pixels*, not in user units, because the
// renderers fit the model's canvas into the container with `xMidYMid meet`: a fixed `translate(2, …)` in
// user units drifts with the container's width, and jumps once the element is wider than the canvas'
// aspect ratio (the letterbox appears).  The fixture's own width is exactly the one case where that bug
// is invisible — `scale` is `1 / k` there — so a single measurement cannot express the property.  This
// block measures the inset at the container's own width, widens the container so a horizontal letterbox
// appears, waits for the ResizeObserver to re-anchor the legend, and measures again; the assertion is
// that the two agree.  Run against a legend placed in user units, the second reading is ~152px instead
// of ~2px.
const MEASURE_LEGEND_INSET = `(async () => {
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const container = document.getElementById('d3CanvasForce');
  const svg = container ? container.querySelector('svg') : null;
  const legend = svg ? svg.querySelector('g.uml-legend') : null;
  if (!legend) return JSON.stringify({ error: 'the force renderer produced no uml-legend to measure' });
  const insetOf = () => {
    const r = legend.getBoundingClientRect();
    const c = container.getBoundingClientRect();
    return r.left - c.left;
  };
  const first = { width: Math.round(container.getBoundingClientRect().width), inset: insetOf() };
  container.style.width = '1200px';
  // The ResizeObserver callback runs on a later frame than the style change, so give it a beat before
  // reading the re-anchored transform back.
  await sleep(200);
  const second = { width: Math.round(container.getBoundingClientRect().width), inset: insetOf() };
  container.style.width = '';
  return JSON.stringify({ first: first, second: second });
})()`;

const outLegendInset = await send('Runtime.evaluate',
    { expression: MEASURE_LEGEND_INSET, returnByValue: true, awaitPromise: true });
const li = JSON.parse(outLegendInset.result.value);

// ---- assertions -------------------------------------------------------------

const failures = [];
const check = (label, ok, detail) => {
    console.log(`  [${ok ? 'OK' : 'FAIL'}] ${label}${detail ? '  — ' + detail : ''}`);
    if (!ok) failures.push(label);
};

if (m.error) {
    console.error(`UML RENDER CHECK FAILED: ${m.error}`);
    process.exit(1);
}

check('the SVG uses the payload canvas as its viewBox', m.viewBox === '0 0 600 400', m.viewBox);
check('one box per node', m.boxes === 3, String(m.boxes));
check('the boxes carry their names',
    JSON.stringify(m.boxNames) === JSON.stringify(['Alpha', 'Beta', 'ServiceProviderOnNegotiation']),
    JSON.stringify(m.boxNames));
check('one path per connector', m.paths === 3, String(m.paths));
check('only the connector that carries the arrow draws one', m.arrowed === 1, String(m.arrowed));
check('the arrow is black and the association grey',
    m.strokes.includes('#000000') && m.strokes.includes('#7f8c8d'), JSON.stringify(m.strokes));

const overflowing = m.labels.filter(l => l.text > l.box + 0.5);
check('every label fits inside its box (the long one is shrunk to fit)',
    overflowing.length === 0,
    overflowing.map(l => `${l.name}: ${Math.round(l.text)} > ${l.box}`).join('; '));

const tooSmall = m.labels.filter(l => l.font < 8);
check('a shrunk label stays readable (font >= 8px)', tooSmall.length === 0,
    tooSmall.map(l => `${l.name}: ${l.font.toFixed(1)}px`).join('; '));

// The fixture's association runs [[40,70],[40,290]] and carries the label "rel": it must hang on the
// middle of that run (y≈180), not on the end point (y=70 or 290), which is where a naive
// points[floor(n/2)] anchor puts it.
const rel = m.linkLabels[0];
check('the connector label is drawn', !!rel);
check('the connector label sits on the middle of its run, clear of both ends',
    !!rel && Math.abs(rel.y - 180) <= 10 && Math.abs(rel.y - 70) > 50 && Math.abs(rel.y - 290) > 50,
    rel ? `y=${rel.y} anchor=${rel.anchor}` : 'no connector label found');
check('the connector label carries a white halo, so a line behind it cannot hide the text',
    !!rel && rel.stroke === '#ffffff' && rel.paintOrder === 'stroke',
    rel ? `stroke=${rel.stroke} paint-order=${rel.paintOrder}` : 'no connector label found');

check('the legend is drawn', m.legend);
check('the legend explains all three kinds', m.legendRows === 3, String(m.legendRows));
// A row is its label — the explanation the payload carries for it is the row's tooltip, not a sentence
// printed after a dash, which is what used to make every row as wide as its prose.
check('a legend row prints its label and nothing after it',
    JSON.stringify(m.legendTexts) === JSON.stringify(['Class', 'Association', 'Generalization']),
    JSON.stringify(m.legendTexts));
check('the row keeps its explanation, as the row\'s tooltip',
    m.legendTitles.length === 3 && m.legendTitles.every(t => t.length > 0),
    JSON.stringify(m.legendTitles));

// ---- assertions: the force branch -------------------------------------------

if (f.error) {
    console.error(`UML RENDER CHECK FAILED (force branch): ${f.error}`);
    process.exit(1);
}

check('the force renderer settles before it paints (data-uml-settled)',
    f.settled === 'true', String(f.settled));
check('the force SVG uses the payload canvas as its viewBox', f.viewBox === '0 0 600 400', f.viewBox);
// The panel must use the height it has: the SVG's box is the taller of the canvas' own aspect height and
// three quarters of the window, so a wide drawing is centred in a panel that fills the tab rather than
// letterboxed into a strip.  (A list cell is unaffected — its stylesheet pins the SVG's box with
// `!important` — which is why this is asserted here and not in verify-ui-render.sh.)
const expectedSvgHeight = Math.max(320, Math.round((f.containerWidth || 600) * 400 / 600), f.expectedTall);
check('the force SVG fills the tab — its box is the taller of the canvas aspect and three quarters of the window',
    f.svgHeight === expectedSvgHeight, `${f.svgHeight} vs ${expectedSvgHeight}`);
check('one box per node', f.boxes === 3, String(f.boxes));
check('the boxes carry their names',
    JSON.stringify(f.boxNames) === JSON.stringify(['Alpha', 'Beta', 'ServiceProviderOnNegotiation']),
    JSON.stringify(f.boxNames));
check('a super-class name is drawn in italics and a plain class name is not',
    JSON.stringify(f.nameStyles) === JSON.stringify(['italic', 'normal', 'normal']),
    JSON.stringify(f.nameStyles));
// The DDD identity the payload states is drawn as a `<<stereotype>>` line above the class name (UML's
// convention), and only where the payload stated one: `a` and `b` carry no `dddArchetype` and must draw no
// line, while `c`'s is the model's own label wrapped in guillemets.  The line sits *above* the name — its
// y is smaller — which is what makes it read as a stereotype rather than as a member.
check('a box the payload classified draws its DDD archetype as a <<stereotype>> above the name',
    f.stereotypes.length === 3
        && f.stereotypes[0] === null && f.stereotypes[1] === null
        && !!f.stereotypes[2] && f.stereotypes[2].text === '<<Value Object>>'
        && f.stereotypes[2].y < f.nameYs[2],
    JSON.stringify({ stereotypes: f.stereotypes, nameYs: f.nameYs }));
// The reviewer's semantic icon rides *inside* the name compartment, immediately to the left of the class
// name: the FontAwesome name as its tooltip, and the icon-and-name pair centred together.  Only the box
// the payload tagged draws one — `b` and `c` carry neither key and must draw nothing.  The codepoint is
// read back as the character the client built (0xf508 = `user-tie`), which is what proves the hex the
// payload carries is turned into the glyph rather than printed literally.
const iconed = f.icons[0];
check('only the box the payload tagged draws an icon', f.icons.length === 3
    && !!iconed && f.icons[1] === null && f.icons[2] === null,
    JSON.stringify(f.icons.map(i => i && i.glyph)));
check('the icon draws the glyph its hex codepoint names',
    !!iconed && iconed.codePoint === 0xf508,
    iconed ? `U+${iconed.codePoint.toString(16)}` : 'no icon');
check('the glyph is drawn in the bundled FontAwesome family at the solid weight',
    !!iconed && /Font Awesome 7 Free/.test(iconed.fontFamily)
        && iconed.fontWeight === '900' && iconed.fontSize === 13,
    iconed ? `${iconed.fontFamily} ${iconed.fontWeight} ${iconed.fontSize}px` : 'no icon');
check('the icon carries the FontAwesome name as its tooltip',
    !!iconed && iconed.title === 'user-tie',
    iconed ? String(iconed.title) : 'no icon');
// The icon is a 13-unit glyph (UML_ICON_SIZE); its centre is `x`, so its right edge is `x + 6.5`, and the
// name is centred too, so its left edge is `nameX - nameText/2`.  A small positive gap between the two is
// the point: the icon hugs the name rather than being stranded at the compartment's edge.
const iconRight = iconed ? iconed.x + 13 / 2 : null;
const nameLeft = iconed ? iconed.nameX - iconed.nameText / 2 : null;
const iconGap = iconed ? nameLeft - iconRight : null;
check('the icon sits directly left of the class name, not at the compartment edge',
    !!iconed && iconed.x < iconed.nameX && iconGap >= 0 && iconGap <= 8,
    iconed ? `icon x=${iconed.x} name x=${iconed.nameX} gap=${iconGap.toFixed(1)}` : 'no icon');
check('the name is shrunk to the space left of the icon, so the two cannot overlap',
    !!iconed && iconed.nameText <= iconed.boxWidth - 10 - 18 + 0.5,
    iconed ? `name ${Math.round(iconed.nameText)} <= box ${iconed.boxWidth} - 28` : 'no icon');
check('one connector per link', f.connectors === 5, String(f.connectors));
check('no connector is a routed path — a route would be stale after the first tick',
    f.routedPaths === 0, String(f.routedPaths));
check('only the generalization draws the is-a arrowhead — the dependency draws its own, open one',
    f.notations.filter(n => n.end === 'url(#uml-generalization-arrow)').length === 1
        && f.arrowed === 2,
    `${f.arrowed} connectors carry an arrowhead`);
check('the arrow is black and the association grey',
    f.strokes.includes('#000000') && f.strokes.includes('#7f8c8d'), JSON.stringify(f.strokes));
// The notation each connector draws — the point of the whole change: a dependency is dashed and an
// aggregation and a composition open with a diamond at the *whole* (the connector's source), where all
// three used to be drawn as one more identical grey line.
const notationOf = k => (f.notations.find(n => n.kind === k) || {});
check('a dependency is drawn dashed — the only thing that tells it from a plain association',
    !!notationOf('dependency').dash, JSON.stringify(f.notations));
check('a plain association and a generalization are drawn solid',
    !notationOf('association').dash && !notationOf('generalization').dash, JSON.stringify(f.notations));
// A dependency is PlantUML's `.>` — dashed *and* pointed, so the open head has to be there too; an
// association, an aggregation and a composition point nowhere.
check('a dependency points at what it uses, with an open arrowhead',
    notationOf('dependency').end === 'url(#uml-dependency-arrow)',
    String(notationOf('dependency').end));
check('the other three notations carry no arrowhead',
    !notationOf('association').end && !notationOf('aggregation').end && !notationOf('composition').end,
    JSON.stringify(f.notations.map(n => [n.kind, n.end])));
check('an aggregation opens with a diamond at the whole',
    notationOf('aggregation').start === 'url(#uml-aggregation-diamond)',
    String(notationOf('aggregation').start));
check('a composition opens with a diamond at the whole',
    notationOf('composition').start === 'url(#uml-composition-diamond)',
    String(notationOf('composition').start));
check('a diamond is drawn on the two whole/part relations and nowhere else',
    f.notations.filter(n => n.start).length === 2,
    JSON.stringify(f.notations.map(n => [n.kind, n.start])));
const diamondFill = id => (f.diamonds.find(d => d.id === id) || {}).fill;
check('the aggregation diamond is hollow and the composition diamond filled',
    diamondFill('uml-aggregation-diamond') === '#ffffff'
        && diamondFill('uml-composition-diamond') === '#7f8c8d',
    JSON.stringify(f.diamonds));
// The count-as-weight rule reads the label, so it must stay *off* where the label is a verb: a
// class diagram's edge says "owns" or "is a", and drawing that as a number is meaningless.
check('a class-diagram connector keeps the plain weight — its label is a verb, not a count',
    f.linkWidths.length === 5 && f.linkWidths.every(w => w === 1.5),
    JSON.stringify(f.linkWidths));

check('the attribute compartment is drawn',
    f.memberLines.includes('id: Long') && f.memberLines.includes('name: String'),
    JSON.stringify(f.memberLines));
check('the method compartment is drawn', f.memberLines.includes('approve(till: Till)'),
    JSON.stringify(f.memberLines));
check('every box draws both compartment separators — an empty compartment still has one',
    f.separators === f.boxes * 2, String(f.separators));

// A method line is split so a method name and each argument type are their own link.  The affordance is
// the pointer cursor plus an underline that *appears on hover* — deliberately lighter than the class
// name's permanent underline, because a box can carry many methods.  `b`'s first method line
// `approve(till: Till)` is split into five pieces (the name, the punctuation, the parameter's own name,
// the type, and the closing paren), and its second `close()` is one piece; the punctuation and the
// parameter's name link nowhere.  A click opens the row the piece names — the operation for the method
// name, the class for an argument type — and never the class the box itself stands for.
const piece = t => (f.methodPieces.find(p => p.text === t) || {});
check('a method line is drawn from the pieces the payload split it into',
    f.methodPieces.length === 6, JSON.stringify(f.methodPieces.map(p => p.text)));
check('a method name is a link — pointer cursor, an underline that appears on hover, and the operation page',
    piece('approve').cursor === 'pointer' && /underline/.test(piece('approve').hovered)
        && !/underline/.test(piece('approve').before)
        && piece('approve').url === '/wicket/object/domox.ResponsibilityCdd:11',
    JSON.stringify(piece('approve')));
check('an argument type is a link to the class it names, not to the operation',
    piece('Till').cursor === 'pointer' && /underline/.test(piece('Till').hovered)
        && piece('Till').url === '/wicket/object/domox.ClassCdd:7',
    JSON.stringify(piece('Till')));
check('the underline is gone again once the pointer leaves',
    !/underline/.test(piece('approve').afterLeave) && !/underline/.test(piece('Till').afterLeave),
    JSON.stringify([piece('approve').afterLeave, piece('Till').afterLeave]));
check('the punctuation and the parameter name link nowhere — plain text, no pointer, a click opens nothing',
    piece('(').cursor !== 'pointer' && piece('(').url === null
        && piece('till: ').cursor !== 'pointer' && piece('till: ').url === null,
    JSON.stringify([piece('('), piece('till: ')]));
check('a method with no arguments is still a link on its name alone',
    piece('close').cursor === 'pointer'
        && piece('close').url === '/wicket/object/domox.ResponsibilityCdd:12',
    JSON.stringify(piece('close')));
check('the archetype colours its box', f.fills.includes('#ffe0b2'), JSON.stringify(f.fills));
check('a box with no archetype keeps the default fill', f.fills.includes('#eaf3fb'), JSON.stringify(f.fills));

const forceOverflowing = f.texts.filter(t => t.text > t.box + 1);
check('every name and member line fits inside its box (the long ones are shrunk to fit)',
    forceOverflowing.length === 0,
    forceOverflowing.map(t => `${t.name}: ${Math.round(t.text)} > ${t.box}`).join('; '));

const forceTooSmall = f.texts.filter(t => t.font < 8);
check('a shrunk label stays readable (font >= 8px)', forceTooSmall.length === 0,
    forceTooSmall.map(t => `${t.name}: ${t.font.toFixed(1)}px`).join('; '));

check('the rectangular collision force leaves no two boxes overlapping',
    f.worstOverlap <= 0.5, `worst overlap ${f.worstOverlap.toFixed(1)} units`);

// The seed is a layout, not a suggestion: the simulation may relax it, it must not dissolve it.  A
// retune that lets the boxes float (a link stronger than the anchors, an anchor dropped, the collision
// force loosened) collapses a whole-model diagram into one cloud — which is how a super-class and its
// sub-classes once ended up far apart with the connector crossing every box between them.  The bound is
// loose on purpose: it is here to catch an over-aggressive retune, not to pin a settled position.
// Measured on this fixture (3 boxes, a 600x400 canvas): the shipped retune moves the deepest box 23.3
// units, the previous one 9.8, and a dissolving retune — links at strength 1.0 against a 0.02 anchor —
// 52.6, or 99.1 once the link distance is 400 as well.  So 80 leaves the intended retune ample room and
// still fires on a retune that lets the seed go.
check('the simulation relaxes the seed instead of dissolving it (no box drifts more than 80 units)',
    f.worstDrift <= 80,
    `worst drift ${f.worstDrift.toFixed(1)} units (${JSON.stringify(f.drifts)})`);

check('the connector label is drawn on the settled route', !!f.linkLabel);
check('the connector label carries a white halo, so a line behind it cannot hide the text',
    !!f.linkLabel && f.linkLabel.stroke === '#ffffff' && f.linkLabel.paintOrder === 'stroke',
    f.linkLabel ? `stroke=${f.linkLabel.stroke} paint-order=${f.linkLabel.paintOrder}` : 'no label');

check('the legend is drawn', f.legend);
check('the legend explains the archetype as well as the node and every link kind',
    f.legendRows === 7, String(f.legendRows));
// The archetype row's label is the model's own (the fixture's is "Party"), so the check pins the shape:
// seven labels, none of them carrying an explanation after a dash.  The dash is built by code point so
// that the check cannot be defeated by an escaping slip.
const EM_DASH = String.fromCharCode(0x2014);
check('no legend row carries an explanation after a dash — the tooltip does',
    f.legendTexts.length === 7 && f.legendTexts.every(t => t.indexOf(EM_DASH) === -1)
        && f.legendTexts.slice(0, 3).join('|') === 'Class|Association|Generalization',
    JSON.stringify(f.legendTexts));
check('every legend row keeps its explanation as a tooltip',
    f.legendTitles.length === 7 && f.legendTitles.every(t => t.length > 0),
    JSON.stringify(f.legendTitles));
// The legend's own swatch has to look like the line it explains — otherwise the key misleads.  The
// swatches are in the same order as the labels, so a label indexes its own symbol.
const swatchOf = label => f.legendSwatches[f.legendTexts.indexOf(label)] || {};
check('the Association legend row draws a plain solid line',
    !swatchOf('Association').dash && !swatchOf('Association').fill,
    JSON.stringify(swatchOf('Association')));
check('the Dependency legend row draws the dashed line it describes, pointed with an open arrow',
    !!swatchOf('Dependency').dash && swatchOf('Dependency').fill === 'none',
    JSON.stringify(swatchOf('Dependency')));
check('the Aggregation legend row draws a hollow diamond and the Composition row a filled one',
    swatchOf('Aggregation').fill === '#ffffff' && swatchOf('Composition').fill === '#7f8c8d',
    JSON.stringify([swatchOf('Aggregation'), swatchOf('Composition')]));

// A class box tied to a domain row is a click-through to that row's own page — the class name in an
// assembled diagram opens the ClassCdd the review works with.  A box with no row behind it stays inert.
// The affordance is threefold and has to be consistent: the name is underlined (the cue that is visible
// before the pointer arrives), the cursor is a pointer, and a click opens the page.
const cursorOf = n => (f.cursors.find(c => c.name === n) || {}).cursor;
const decorationOfName = n => (f.cursors.find(c => c.name === n) || {}).decoration;
check('a clickable class name is underlined — the cue shows before the pointer arrives',
    /underline/.test(decorationOfName('Alpha')), JSON.stringify(f.cursors.map(c => [c.name, c.decoration])));
check('a name with no row behind it is not underlined',
    !/underline/.test(decorationOfName('Beta'))
        && !/underline/.test(decorationOfName('ServiceProviderOnNegotiation')),
    JSON.stringify(f.cursors.map(c => [c.name, c.decoration])));
check('a box tied to a domain row is a click-through (pointer cursor)',
    cursorOf('Alpha') === 'pointer', JSON.stringify(f.cursors));
check('a click on that box opens its own page in a new tab',
    f.clickableUrl === '/wicket/object/domox.ClassCdd:42', String(f.clickableUrl));
check('a box with no row behind it is inert — no pointer cursor, and a click opens nothing',
    cursorOf('Beta') === 'default' && cursorOf('ServiceProviderOnNegotiation') === 'default'
        && f.inertUrl === null,
    JSON.stringify(f.cursors) + ' inertUrl=' + String(f.inertUrl));

// ---- assertions: the package branch (the sub-domain overview) ----------------

if (p.error) {
    console.error(`UML RENDER CHECK FAILED (package branch): ${p.error}`);
    process.exit(1);
}

check('the package renderer settles before it paints (data-uml-settled)',
    p.settled === 'true', String(p.settled));
check('the package SVG uses the payload canvas as its viewBox', p.viewBox === '0 0 600 400', p.viewBox);
check('one package per sub-domain', p.boxes === 3, String(p.boxes));
check('every box is marked as a package, not a class box',
    p.measured.length === 3 && p.measured.every(b => (b.classes || '').includes('uml-package')),
    JSON.stringify(p.measured.map(b => b.classes)));
check('each package draws a tab and a body', p.tabs === 3 && p.bodies === 3,
    `tabs=${p.tabs} bodies=${p.bodies}`);
check('the package name sits inside its tab, not in the body',
    p.measured.every(b => b.nameInTab),
    JSON.stringify(p.measured.map(b => ({ name: b.name, tab: b.tab, inTab: b.nameInTab }))));
check('the tab is the name compartment\'s height and the body fills the rest of the rectangle',
    p.measured.every(b => Math.abs(b.tab.h - 20) < 0.5 && Math.abs(b.tab.h + b.body.h - b.boxH) < 0.5),
    JSON.stringify(p.measured.map(b => ({ tabH: b.tab.h, bodyH: b.body.h, boxH: b.boxH }))));
check('a package has a body, not compartments — no separator is drawn',
    p.separators === 0, String(p.separators));
check('a package lists the classes that relate outside its sub-domain',
    JSON.stringify(p.memberLines.slice().sort()) === JSON.stringify(['Order', 'OrderLine', 'Till']),
    JSON.stringify(p.memberLines));
check('a package name is not underlined — a package is not a click-through',
    p.measured.every(b => b.underlined === false),
    JSON.stringify(p.measured.map(b => [b.name, b.underlined])));
check('a long package name is shrunk into the tab it can have, and stays readable',
    p.measured.some(b => b.name === 'CheckoutAndPaymentProcessing' && b.font < 12 && b.font >= 8),
    JSON.stringify(p.measured.map(b => ({ name: b.name, font: b.font }))));

// A name in a package's body is a link to the class it stands for, and the *line* carries all three cues —
// so a reader can neither see an underline on a name that does nothing nor miss one that does.  A line the
// payload tied to no row (`Till`) must keep all three absent.
const content = n => (p.contentLines.find(c => c.name === n) || {});
check('a content line tied to a class is underlined — the cue shows before the pointer arrives',
    /underline/.test(content('Order').decoration) && /underline/.test(content('OrderLine').decoration),
    JSON.stringify(p.contentLines));
check('a content line tied to a class is a click-through (pointer cursor)',
    content('Order').cursor === 'pointer' && content('OrderLine').cursor === 'pointer',
    JSON.stringify(p.contentLines.map(c => [c.name, c.cursor])));
check('a click on a content line opens that class\'s own page in a new tab',
    content('Order').url === '/wicket/object/domox.ClassCdd:7'
    && content('OrderLine').url === '/wicket/object/domox.ClassCdd:8',
    JSON.stringify(p.contentLines.map(c => [c.name, c.url])));
check('a content line with no row behind it is inert — plain text, no pointer, and a click opens nothing',
    content('Till').name === 'Till' && !/underline/.test(content('Till').decoration)
    && content('Till').cursor !== 'pointer' && content('Till').url === null,
    JSON.stringify(content('Till')));

// The overview's edges are the one place a label is a *count*: `ClassDiagram#overviewOf` aggregates every
// cross-sub-domain collaboration into one edge and labels it with how many it stands for.  The line is
// drawn that thick, so the two fixture edges (2 and 7 collaborations) must differ, and differ by the
// pinned step — 1.5 for a single collaboration, +0.6 for each further one — so that a silent retune of the
// scale cannot pass.
check('an overview connector is thicker the more relations it stands for',
    p.linkWidths.length === 2 && p.linkWidths[1] > p.linkWidths[0],
    JSON.stringify({ widths: p.linkWidths, labels: p.linkLabels }));
check('the connector weight is the count it carries (1.5 for one collaboration, +0.6 each further one)',
    p.linkWidths.length === 2 && Math.abs(p.linkWidths[0] - 2.1) < 0.01
        && Math.abs(p.linkWidths[1] - 5.1) < 0.01,
    JSON.stringify({ widths: p.linkWidths, labels: p.linkLabels }));

// A count says how many, not which — so the collaborations it stands for must be reachable from the line.
// Only the connector that *has* them gets a hit line (a wider transparent one, because 2.1 units cannot be
// aimed at), and hovering it opens a box listing them; the connector with no members opens nothing.
check('only the connector that carries collaborations can be hovered',
    p.linkHits === 1, `hits ${p.linkHits}`);
check('a hoverable connector is caught by a wide transparent line, not by the drawn one',
    p.linkInfo !== null && p.linkInfo.hitWidth >= 10 && p.linkInfo.cursor === 'help'
        && Math.abs(p.linkWidths[0] - 2.1) < 0.01,
    JSON.stringify(p.linkInfo && { hitWidth: p.linkInfo.hitWidth, cursor: p.linkInfo.cursor }));
check('hovering a connector opens a box listing the collaborations its count stands for',
    !!p.linkInfo && p.linkInfo.visible && p.linkInfo.rectW > 0 && p.linkInfo.rectH > 0,
    JSON.stringify(p.linkInfo && { visible: p.linkInfo.visible, w: p.linkInfo.rectW, h: p.linkInfo.rectH }));
check('the box names the two sub-domains it joins, then one line per collaboration',
    !!p.linkInfo && p.linkInfo.rows.length === 3
        && p.linkInfo.rows[0].indexOf('Inventory') !== -1 && p.linkInfo.rows[0].indexOf('Checkout') !== -1
        && p.linkInfo.rows[1] === 'Order has OrderLine'
        && p.linkInfo.rows[2] === 'Till settles Order',
    JSON.stringify(p.linkInfo && p.linkInfo.rows));
check('the box\u2019s header stands out from the collaborations it introduces',
    !!p.linkInfo && p.linkInfo.bold[0] === 'bold'
        && p.linkInfo.bold.slice(1).every(w => w === 'normal'),
    JSON.stringify(p.linkInfo && p.linkInfo.bold));
check('the box is lifted clear of the connector rather than drawn over it',
    !!p.linkInfo && p.linkInfo.aboveLine === true, String(p.linkInfo && p.linkInfo.aboveLine));
check('the box closes when the pointer leaves the connector',
    !!p.linkInfo && p.linkInfo.hiddenAfterLeave === true,
    String(p.linkInfo && p.linkInfo.hiddenAfterLeave));

check('the legend names the package symbol, not a class box',
    p.legendRows.length > 0 && p.legendRows[0] === 'Package'
        && !p.legendRows.some(r => r.startsWith('Class')),
    JSON.stringify(p.legendRows));
check('the overview\'s legend explains the package and the association it draws — and no archetype',
    p.legendRows.length === 2 && p.legendRows[1] === 'Association',
    JSON.stringify(p.legendRows));
// The overview's package row is the one whose explanation used to run longest, so it is the row that
// proves the shortening: the label is the word, the explanation is a tooltip, and the box is measured to
// the label instead of standing at a fixed width over empty space.
check('the overview\'s rows carry their explanations as tooltips',
    p.legendTitles.length === 2 && p.legendTitles.some(t => t.indexOf('sub-domain') !== -1),
    JSON.stringify(p.legendTitles));
check('the legend box is measured to its widest row, not fixed wide',
    p.legendGap !== null && p.legendGap >= 0 && p.legendGap <= 40, `gap ${p.legendGap}px`);

// ---- assertions: the legend's left inset is width-invariant ------------------

if (li.error) {
    console.error(`UML RENDER CHECK FAILED (legend inset): ${li.error}`);
    process.exit(1);
}
// The legend is pinned to the container's left edge in *CSS pixels*, not in user units.  The renderers
// fit the model's canvas into the container with `xMidYMid meet`, so a fixed `translate(2, …)` in user
// units drifts with the container's width — and jumps once the element is wider than the canvas' aspect
// ratio, because the letterbox appears — which is what made the inset sit at a different offset on every
// screen size.  `umlLegendTransform` cancels both the canvas fit and the legend's own `k`, so the inset
// lands at a constant 2px; `onContainerResize` re-anchors it when the container's width changes.  The
// fixture's own width is the one case where a user-unit legend looks right, so the check has to resize.
check('the legend hugs the container\'s left edge (2px) at its own width',
    Math.abs(li.first.inset - 2) <= 1.5,
    `inset ${li.first.inset.toFixed(1)}px at ${li.first.width}px wide`);
check('the container actually changed width — the resize the invariance check needs',
    li.second.width > li.first.width, `${li.first.width}px -> ${li.second.width}px`);
check('the legend keeps the same left inset after the container widens (width-invariant, not user units)',
    Math.abs(li.second.inset - 2) <= 1.5 && Math.abs(li.second.inset - li.first.inset) <= 1,
    `inset ${li.first.inset.toFixed(1)}px at ${li.first.width}px -> `
        + `${li.second.inset.toFixed(1)}px at ${li.second.width}px`);

if (failures.length) {
    console.error(`\nUML RENDER CHECK FAILED (${failures.length}): ${failures.join('; ')}`);
    process.exit(1);
}
console.log('OK: the UML renderers draw boxes, packages, connectors, arrows and the legend.');
process.exit(0);
