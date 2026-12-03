/**
 * Headless-Chromium assertion client for scripts/verify-ontology-render.sh
 *
 * Asserts that the FORCE-LAYOUT branch of `d3-integration.mjs` draws the multi-line ontology node
 * label — in particular the fourth line, the source reference ontology (gist, Schema.org, …) that the
 * payload carries per node.  The server-side mapping is pinned by `RdfGraphDiagramsTest`; this is
 * about the client actually drawing it.
 *
 * Usage:  node scripts/verify-ontology-render.mjs <cdp-port>
 * Exit:   0 = all assertions hold, 1 = at least one failed, 2 = usage/connection error.
 */
const port = process.argv[2];
if (!port) {
    console.error('usage: node scripts/verify-ontology-render.mjs <cdp-port>');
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

// Unlike the static UML renderer, this path starts a d3-force simulation; give it time to settle.
await sleep(2000);

// ---- measurement ------------------------------------------------------------

const MEASURE = `(() => {
  const svg = document.querySelector('#d3CanvasFixture svg');
  if (!svg) return JSON.stringify({ error: 'the renderer produced no svg' });
  const groups = Array.from(svg.querySelectorAll('g.d3-nodes > g'));
  return JSON.stringify({
    groups: groups.length,
    nodes: groups.map(g => {
      const tspans = Array.from(g.querySelectorAll('tspan'));
      return {
        text: (g.querySelector('text') || {}).textContent || '',
        lines: tspans.map(t => ({
          text: t.textContent,
          y: Math.round(t.getBBox().y),
          italic: getComputedStyle(t).fontStyle === 'italic'
        }))
      };
    }),
    // The legend: a row prints its label; the explanation the payload carries for it is the row's tooltip.
    legendTexts: Array.from(svg.querySelectorAll('g.d3-legend text')).map(t => t.textContent),
    legendTitles: Array.from(svg.querySelectorAll('g.d3-legend title')).map(t => t.textContent),
    // The bird's-eye minimap: a SEPARATE <svg> overlaid on the container (a group inside the main
    // SVG would be panned, zoomed and clipped along with the drawing).
    birdseye: (() => {
      const container = document.getElementById('d3CanvasFixture');
      const mini = container.querySelector('svg.d3-birdseye');
      if (!mini) return { present: false };
      const vp = mini.querySelector('rect.d3-birdseye-viewport');
      const rel = (el) => {
        const r = el.getBoundingClientRect();
        const c = container.getBoundingClientRect();
        return { left: Math.round(r.left - c.left), top: Math.round(r.top - c.top),
                 right: Math.round(r.right - c.left), bottom: Math.round(r.bottom - c.top) };
      };
      const legendG = svg.querySelector('g.d3-legend');
      return {
        present: true,
        sibling: mini.parentElement === container && mini !== svg && !svg.contains(mini),
        marks: mini.querySelectorAll('g.d3-birdseye-marks > rect').length,
        hasWorld: !!mini.querySelector('rect.d3-birdseye-world'),
        viewport: vp ? { w: Math.round(+vp.getAttribute('width')), h: Math.round(+vp.getAttribute('height')) } : null,
        // Where the box and the legend land, relative to the container: the minimap owns the top-left
        // corner and the legend is drawn in the SVG below it, so the two must not overlap.
        box: rel(mini),
        legendBox: legendG ? rel(legendG) : null
      };
    })()
  });
})()`;

const out = await send('Runtime.evaluate', { expression: MEASURE, returnByValue: true });
const m = JSON.parse(out.result.value);

// ---- assertions -------------------------------------------------------------

const failures = [];
const check = (label, ok, detail) => {
    console.log(`  [${ok ? 'OK' : 'FAIL'}] ${label}${detail ? '  — ' + detail : ''}`);
    if (!ok) failures.push(label);
};

if (m.error) {
    console.error(`ONTOLOGY RENDER CHECK FAILED: ${m.error}`);
    process.exit(1);
}

const byName = {};
// The <text> element's textContent concatenates every tspan, so key each node by its FIRST label
// line — the node's name (the fixture sets no subdomain, so the name is the first line).
m.nodes.forEach(n => { if (n.lines.length) byName[n.lines[0].text] = n; });
const lineTexts = n => n ? n.lines.map(l => l.text) : [];

check('one node group per node', m.groups === 3, String(m.groups));

const gist = byName['Agreement'];
check('the gist node is drawn', !!gist);
check('it shows its name, its kind and its source ontology',
    JSON.stringify(lineTexts(gist)) === JSON.stringify(['Agreement', '<<Class>>', 'gist']),
    JSON.stringify(lineTexts(gist)));

const schema = byName['Person'];
check('the Schema.org node shows its source ontology',
    lineTexts(schema).includes('Schema.org'), JSON.stringify(lineTexts(schema)));

const local = byName['LocalThing'];
check('a node with no ontology draws no fourth line',
    !!local && lineTexts(local).length === 2 && lineTexts(local).every(t => t !== 'gist' && t !== 'Schema.org'),
    JSON.stringify(lineTexts(local)));

// The ontology line must sit BELOW the <<POS>> line, and be italic (it is a provenance note, not the
// node's name).
if (gist) {
    const pos = gist.lines.find(l => l.text === '<<Class>>');
    const onto = gist.lines.find(l => l.text === 'gist');
    check('the ontology line sits below the kind line',
        !!pos && !!onto && onto.y > pos.y, pos && onto ? `pos.y=${pos.y} onto.y=${onto.y}` : 'missing line');
    check('the ontology line is italic', !!onto && onto.italic);
}

// The legend of this path (the CRC / ontology force renderer) reads the same way: a row is its label.
// It used to print the payload's explanation after a dash, which made the longest row — and with it the
// whole legend box — as wide as its prose.
check('the legend is drawn with one row per entry, plus its own title',
    JSON.stringify(m.legendTexts) === JSON.stringify(['Node Type Legend', 'Class', 'Individual']),
    JSON.stringify(m.legendTexts));
check('each legend row keeps its explanation, as the row\'s tooltip',
    JSON.stringify(m.legendTitles) === JSON.stringify(['a concept', 'an instance']),
    JSON.stringify(m.legendTitles));

// The bird's-eye minimap.  It is a sibling <svg> on the container (so the drawing's pan/zoom and
// clipping do not touch it), it draws one mark per node, and it has a viewport rectangle that tracks
// the main view.  The main SVG's d3.zoom transform is the single source of truth for both.
check('the minimap is drawn as a sibling svg, not inside the drawing',
    !!m.birdseye && m.birdseye.present && m.birdseye.sibling, JSON.stringify(m.birdseye));
check('the minimap draws one mark per node', !!m.birdseye && m.birdseye.marks === 3,
    m.birdseye ? String(m.birdseye.marks) : 'no minimap');
check('the minimap draws its world frame and a viewport rectangle',
    !!m.birdseye && m.birdseye.hasWorld && !!m.birdseye.viewport,
    m.birdseye ? JSON.stringify(m.birdseye.viewport) : 'no minimap');

// The minimap is FLUSH with the container's top-left corner (no inset, no chrome of its own — a box
// around it read as a second frame nested in the canvas' own), and the legend — which used to have that
// corner to itself — is drawn in the SVG below it and flush with the same left edge.  A regression here
// is invisible in the payload (both are still drawn) but the thumbnail would float inside the canvas'
// frame again, so assert the geometry: the box at the corner, its foot clear of the legend's head, and
// the two lining up down the left edge.
const mb = m.birdseye && m.birdseye.box;
const lb = m.birdseye && m.birdseye.legendBox;
check('the minimap sits flush in the container\'s top-left corner',
    !!mb && mb.left >= 0 && mb.left <= 1 && mb.top >= 0 && mb.top <= 1, JSON.stringify(mb));
check('the legend is drawn below the minimap, clear of it',
    !!mb && !!lb && lb.top >= mb.bottom,
    `minimap bottom=${mb && mb.bottom} legend top=${lb && lb.top}`);
check('the legend and the minimap both hug the canvas\' left edge',
    !!mb && !!lb && mb.left <= 2 && lb.left <= 2,
    `minimap left=${mb && mb.left} legend left=${lb && lb.left}`);

// Zoom the main view and confirm the viewport rectangle shrinks.  Both are driven by the same
// transform, so a wheel on the drawing must move the thumbnail's rectangle — they cannot disagree.
const beforeW = m.birdseye && m.birdseye.viewport ? m.birdseye.viewport.w : -1;
await send('Runtime.evaluate', {
    expression: `(() => {
      const svg = document.querySelector('#d3CanvasFixture svg');
      const r = svg.getBoundingClientRect();
      svg.dispatchEvent(new WheelEvent('wheel', {
        deltaY: -240, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2,
        bubbles: true, cancelable: true
      }));
    })()`
});
await sleep(300);
const after = await send('Runtime.evaluate', {
    expression: `(() => {
      const vp = document.querySelector('#d3CanvasFixture svg.d3-birdseye rect.d3-birdseye-viewport');
      return vp ? Math.round(+vp.getAttribute('width')) : -1;
    })()`, returnByValue: true
});
const zoomedW = after.result.value;
check('zooming the main view shrinks the minimap viewport rectangle (one shared transform)',
    beforeW > 0 && zoomedW > 0 && zoomedW < beforeW, `before=${beforeW} after=${zoomedW}`);

// The minimap is skipped inside a table cell: there the panel is the list-view teaser (clipped to a
// few rem), and the hover popup reuses that same clipped panel.
await send('Runtime.evaluate', {
    expression: `(() => {
      const table = document.createElement('table');
      const cell = table.insertRow().insertCell();
      const div = document.createElement('div');
      div.id = 'tdFixture';
      div.style.width = '700px'; div.style.height = '500px';
      cell.appendChild(div);
      document.body.appendChild(table);
      WicketStuff.D3.init({ canvasId: 'tdFixture', graphData: JSON.stringify(PAYLOAD), enableZoom: true });
    })()`
});
await sleep(1500);
const td = await send('Runtime.evaluate', {
    expression: `(() => {
      const c = document.getElementById('tdFixture');
      return JSON.stringify({ hasSvg: !!c.querySelector('svg'), hasMinimap: !!c.querySelector('svg.d3-birdseye') });
    })()`, returnByValue: true
});
const tdm = JSON.parse(td.result.value);
check('the minimap is skipped inside a table cell (the clipped list teaser)',
    tdm.hasSvg && !tdm.hasMinimap, JSON.stringify(tdm));

if (failures.length) {
    console.error(`\nONTOLOGY RENDER CHECK FAILED (${failures.length}): ${failures.join('; ')}`);
    process.exit(1);
}
console.log('OK: the ontology renderer draws the node label with its source ontology on the fourth line, and the bird\'s-eye minimap sits flush in the top-left corner with the legend hugging the same edge below it, and tracks the view.');
process.exit(0);
