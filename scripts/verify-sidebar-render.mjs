/**
 * Headless-Chromium measurement client for scripts/verify-sidebar-render.sh
 *
 * Asserts the USER-VISIBLE properties of the persistent left navigation sidebar and the page it
 * offsets.  This is the class of bug a CSS review cannot catch, because every rule is correct in
 * isolation and wrong only in the assembled page:
 *
 *   * a `~` sibling selector that is not actually a sibling (the header placeholder must be a
 *     <body> child placed BEFORE #container — see PageAbstract.html);
 *   * `.container-fluid { width: 100% }` overflowing the body once a left margin appears;
 *   * a Bootstrap dropdown clipped by the very `overflow-y` the sidebar needs.
 *
 * All three are measured here rather than reasoned about.  `overflow-x: hidden` on `body` (from the
 * viewer's simple-sidebar.css) would HIDE the second one, so the container's right edge is asserted
 * directly instead of relying on a scrollbar appearing.
 *
 * Usage:  node scripts/verify-sidebar-render.mjs <cdp-port>
 * Exit:   0 = all assertions hold, 1 = at least one failed, 2 = usage/connection error.
 */
const port = process.argv[2];
if (!port) {
    console.error('usage: node scripts/verify-sidebar-render.mjs <cdp-port>');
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

const evaluate = async expression => {
    const out = await send('Runtime.evaluate', { expression, returnByValue: true });
    return out.result && out.result.value;
};

// the fixture is a local file, so this resolves almost immediately — but measure nothing until the
// sidebar exists, or every box below would be a 0x0 rectangle at 0,0 and pass for the wrong reason
for (let i = 0; i < 40; i++) {
    if (await evaluate(
        `document.readyState === 'complete' && !!document.querySelector('.domox-sidebar')`)) break;
    await sleep(250);
}


// ---- measurement ------------------------------------------------------------

// One expression, one round trip: everything the assertions below need.  Note the two structural
// facts (is the sidebar a body child, and does it PRECEDE #container) — they are what the
// `.domox-sidebar ~ …` offset rules rest on, and they are invisible to any CSS-only review.
const MEASURE = `(() => {
  const aside = document.querySelector('.domox-sidebar');
  const topbar = document.querySelector('.domox-topbar');
  const container = document.querySelector('#container');
  const menu = document.querySelector('.domox-sidebar-nav .dropdown-menu');
  const rootPx = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const box = el => { const b = el.getBoundingClientRect();
    return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width),
             h: Math.round(b.height), right: Math.round(b.right) }; };
  const precedes = (a, b) => !!(a && b &&
    (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING));
  return JSON.stringify({
    rootPx, innerWidth: window.innerWidth, innerHeight: window.innerHeight,
    docScrollWidth: document.documentElement.scrollWidth,
    sidebar: aside ? Object.assign(box(aside), {
        position: getComputedStyle(aside).position,
        overflowY: getComputedStyle(aside).overflowY }) : null,
    topbar: topbar ? Object.assign(box(topbar), {
        position: getComputedStyle(topbar).position,
        marginLeft: getComputedStyle(topbar).marginLeft }) : null,
    container: container ? Object.assign(box(container), {
        marginLeft: getComputedStyle(container).marginLeft }) : null,
    menu: menu ? Object.assign(box(menu), {
        position: getComputedStyle(menu).position,
        display: getComputedStyle(menu).display,
        transform: getComputedStyle(menu).transform,
        inlinePosition: menu.style.position || '' }) : null,
    allBodyChildren: !!aside && !!topbar && !!container
        && aside.parentElement === document.body
        && topbar.parentElement === document.body
        && container.parentElement === document.body,
    sidebarPrecedesTopbar: precedes(aside, topbar),
    sidebarPrecedesContainer: precedes(aside, container)
  });
})()`;

const measure = async () => JSON.parse(await evaluate(MEASURE));

// ---- assertions -------------------------------------------------------------

const failures = [];
const check = (label, ok, detail) => {
    console.log(`  [${ok ? 'OK' : 'FAIL'}] ${label}${detail ? '  — ' + detail : ''}`);
    if (!ok) failures.push(label);
};

const page = await measure();
console.log('  sidebar  : ' + JSON.stringify(page.sidebar));
console.log('  topbar   : ' + JSON.stringify(page.topbar));
console.log('  container: ' + JSON.stringify(page.container));

if (!page.sidebar || !page.topbar || !page.container) {
    console.error('\nSIDEBAR RENDER CHECK FAILED: the fixture did not render the sidebar/topbar/#container.');
    process.exit(1);
}

const remPx = Math.round(15 * page.rootPx);   // 15rem, resolved against the fixture's own root font


// --- 1. the structure the offset rules rest on -------------------------------
check('the header renders two roots at body level, before #container',
    page.allBodyChildren && page.sidebarPrecedesTopbar && page.sidebarPrecedesContainer,
    `bodyChildren=${page.allBodyChildren} asideBeforeNav=${page.sidebarPrecedesTopbar}`
    + ` asideBeforeContainer=${page.sidebarPrecedesContainer}`);

// --- 2. the sidebar itself ---------------------------------------------------
check('the sidebar is fixed, flush with the top-left corner',
    page.sidebar.position === 'fixed' && page.sidebar.x === 0 && page.sidebar.y === 0,
    `${page.sidebar.position} at ${page.sidebar.x},${page.sidebar.y}`);
check('the sidebar spans the viewport height',
    page.sidebar.h === page.innerHeight, `${page.sidebar.h}px vs viewport ${page.innerHeight}px`);
check('the sidebar is 15rem wide and scrolls its own overflow',
    page.sidebar.w === remPx && page.sidebar.overflowY === 'auto',
    `${page.sidebar.w}px vs 15rem=${remPx}px, overflow-y=${page.sidebar.overflowY}`);

// --- 3. the page it offsets --------------------------------------------------
check('#container is offset by exactly the sidebar width',
    page.container.x === remPx && page.container.marginLeft === remPx + 'px',
    `x=${page.container.x} margin-left=${page.container.marginLeft} vs ${remPx}px`);
// the `width: auto` guardrail: .container-fluid is `width: 100%`, and 100% PLUS a left margin runs
// past the body's right edge (the viewer hides that overflow with `body { overflow-x: hidden }`, so
// the symptom is clipped content rather than a scrollbar)
check('#container does not overflow the viewport',
    page.container.right <= page.innerWidth + 1 && page.docScrollWidth <= page.innerWidth + 1,
    `right=${page.container.right} scrollWidth=${page.docScrollWidth} viewport=${page.innerWidth}`);

// --- 4. the top navbar -------------------------------------------------------
check('the top navbar starts where the sidebar ends',
    page.topbar.x === remPx, `x=${page.topbar.x} vs ${remPx}px`);
check('the top navbar is sticky (which is why it must stay a body child)',
    page.topbar.position === 'sticky', `position=${page.topbar.position}`);

// --- 5. the sub-menu expands in place ----------------------------------------
// opened through the REAL Bootstrap bundle, so the inline styles Popper writes are on the element
// exactly as they are on the page — a stylesheet rule cannot beat those without !important
await evaluate(`document.querySelector('.domox-sidebar-nav .dropdown-toggle').click()`);
await sleep(400);
const opened = await measure();
console.log('  submenu  : ' + JSON.stringify(opened.menu));
check('the sub-menu opens',
    !!opened.menu && opened.menu.h > 0,
    opened.menu ? `display=${opened.menu.display} h=${opened.menu.h}px` : 'not in the DOM');
if (opened.menu) {
    check('the sub-menu expands in place rather than floating',
        opened.menu.position === 'static' && opened.menu.transform === 'none',
        `position=${opened.menu.position} transform=${opened.menu.transform}`
        + ` inline-position=${opened.menu.inlinePosition}`);
    check('the sub-menu stays inside the sidebar (a floating one would be clipped)',
        opened.menu.x >= opened.sidebar.x && opened.menu.right <= opened.sidebar.right,
        `menu ${opened.menu.x}..${opened.menu.right} vs sidebar`
        + ` ${opened.sidebar.x}..${opened.sidebar.right}`);
}

// --- 6. and with no sidebar, nothing is offset -------------------------------
// the `causeway.no.header` / error-page path: the <aside> is not rendered, so no `~` rule matches
// and both offsets must disappear together — there is no rule of their own to fall out of step
await evaluate(`document.querySelector('.domox-sidebar').remove()`);
await sleep(100);
const bare = await measure();
check('with no sidebar the page and the top navbar are not offset',
    bare.container.x === 0 && bare.topbar.x === 0,
    `container x=${bare.container.x} topbar x=${bare.topbar.x}`);

if (failures.length) {
    console.error(`\nSIDEBAR RENDER CHECK FAILED (${failures.length}): ${failures.join('; ')}`);
    process.exit(1);
}
console.log('OK: the sidebar and the page offset behave as expected.');
process.exit(0);
