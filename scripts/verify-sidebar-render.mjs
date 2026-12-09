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
 *   * a Bootstrap dropdown clipped by the very `overflow-y` the sidebar needs — so the sub-menu is
 *     forced OUT of the sidebar with `position: fixed`, a readable popup over the page, in BOTH
 *     sidebar states (wide or collapsed), never an in-place list squeezed into the sidebar's width.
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

// The menu icons below are glyphs from the bundled Font Awesome webjar, so the font has to be IN the
// document before its presence can be checked.  Ask for it explicitly and let it settle: a `::before`
// whose family never loaded still COMPUTES to the right content/family, so `document.fonts.check`
// below is the only thing here that can tell "the glyph is drawn" from "a tofu box is drawn".
await evaluate(`document.fonts.load('900 16px "Font Awesome 7 Free"')`);
await sleep(500);

// ---- measurement ------------------------------------------------------------

// One expression, one round trip: everything the assertions below need.  Note the structural facts
// (is the sidebar a body child, and does it PRECEDE #container) — they are what the
// `.domox-sidebar ~ #container` offset rule rests on, and they are invisible to any CSS-only review.
const MEASURE = `(() => {
  const aside = document.querySelector('.domox-sidebar');
  const container = document.querySelector('#container');
  const menu = document.querySelector('.domox-sidebar-nav .dropdown-menu');
  const rootPx = parseFloat(getComputedStyle(document.documentElement).fontSize);
  const box = el => { const b = el.getBoundingClientRect();
    return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width),
             h: Math.round(b.height), right: Math.round(b.right),
             bottom: Math.round(b.bottom) }; };
  const precedes = (a, b) => !!(a && b &&
    (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING));
  // the aside's own children are the four stacked blocks, in the order the panel emits them
  const blocks = aside ? [...aside.children] : [];
  const at = i => blocks[i] ? Object.assign(box(blocks[i]), { cls: blocks[i].className }) : null;
  return JSON.stringify({
    rootPx, innerWidth: window.innerWidth, innerHeight: window.innerHeight,
    docScrollWidth: document.documentElement.scrollWidth,
    // a TOP navbar — the thing the sidebar replaced.  The :not(.fixed-bottom) is load-bearing: the
    // page FOOTER is also a navbar navbar-expand-md, so without it the footer added below would read
    // as a top navbar left behind and fail the assertion that the sidebar is the page's only chrome.
    navbarCount: document.querySelectorAll('.domox-topbar, .navbar-expand-md:not(.fixed-bottom)').length,
    // the collapse / expand toggle in the brand row, and the two computed facts the collapsed rail
    // is asserted through: whether the brand link and the label spans are hidden, and which glyph the
    // toggle's <i> currently draws (it flips between fa-angles-left and fa-angles-right, rule 6).
    toggle: (() => {
      const t = aside && aside.querySelector('.domox-sidebar-toggle');
      const i = t && t.querySelector('i');
      const row = aside && aside.querySelector('.domox-sidebar-brand');
      const brandLink = aside && aside.querySelector('.domox-sidebar-brand .navbar-brand');
      const label = aside && aside.querySelector('.domox-sidebar-nav .nav-link span');
      return {
        box: t ? box(t) : null,
        rowLeft: row ? Math.round(row.getBoundingClientRect().left) : null,
        rowRight: row ? Math.round(row.getBoundingClientRect().right) : null,
        brandLinkHidden: brandLink ? getComputedStyle(brandLink).display === 'none' : null,
        labelHidden: label ? getComputedStyle(label).display === 'none' : null,
        glyph: i ? getComputedStyle(i, '::before').content : null
      };
    })(),
    sidebar: aside ? Object.assign(box(aside), {
        position: getComputedStyle(aside).position,
        overflowY: getComputedStyle(aside).overflowY,
        flexDirection: getComputedStyle(aside).flexDirection,
        blockCount: blocks.length,
        brand: at(0), primary: at(1), secondary: at(2), user: at(3) }) : null,
    container: container ? Object.assign(box(container), {
        marginLeft: getComputedStyle(container).marginLeft }) : null,
    // the page FOOTER — Causeway's FooterPanel, a navbar fixed-bottom INSIDE #container.  fixed
    // positions it against the viewport, so #container's own offset never moved it: rule 2d restates
    // the offset as left.  Both the measured edge (x) and the computed left are read, so a rule
    // that sets the property without moving the box cannot pass.
    footer: (() => { const f = container && container.querySelector('.navbar.fixed-bottom');
      return f ? Object.assign(box(f), { position: getComputedStyle(f).position,
        left: getComputedStyle(f).left, zIndex: getComputedStyle(f).zIndex }) : null; })(),
    menu: menu ? Object.assign(box(menu), {
        position: getComputedStyle(menu).position,
        display: getComputedStyle(menu).display,
        transform: getComputedStyle(menu).transform,
        inlinePosition: menu.style.position || '',
        // the first item's box: an item TALLER than one line-height has WRAPPED, which is the
        // unreadable column the collapsed popup exists to remove (compared against the same item in
        // the expanded sidebar, where it is known to be on one line)
        item: (() => { const it = menu.querySelector('.dropdown-item');
            if (!it) return null;
            return Object.assign(box(it), { lineHeight: getComputedStyle(it).lineHeight }); })(),
        // A 'position: fixed' box is anchored to the viewport — and therefore escapes the sidebar's
        // overflow — only while no ancestor between it and the viewport carries a transform/filter/
        // contain, any of which would make that ancestor the containing block instead (re-anchoring
        // AND re-clipping the popup).  The popup rule rests on this being empty, so it is asserted.
        fixedBlockers: (() => { const out = [];
            for (let e = menu.parentElement; e && e !== document.documentElement; e = e.parentElement) {
                const s = getComputedStyle(e);
                if (s.transform !== 'none' || s.filter !== 'none' || s.perspective !== 'none'
                    || /transform/.test(s.willChange)
                    || /(^|\s)(layout|paint|strict|content)/.test(s.contain))
                    out.push(e.tagName.toLowerCase() + '.' + e.className
                        + ' [transform=' + s.transform + ' filter=' + s.filter
                        + ' will-change=' + s.willChange + ' contain=' + s.contain + ']');
            }
            return out; })()
    }) : null,
    // the row the first sub-menu hangs off: the popup's own STATIC position comes from this box, so
    // the popup has to track it (in BOTH sidebar states it hangs off the row's bottom edge)
    firstRow: (() => { const li = document.querySelector('.domox-sidebar-nav > li');
        const a = li && li.querySelector(':scope > .nav-link');
        return a ? box(a) : null; })(),
    // the USER menu — the one row pinned to the sidebar's foot (rule 2b), and so the one whose popup
    // rule 4a re-anchors to the viewport's bottom instead of hanging off the row's own edge.  userRow
    // is the row itself, so the check can assert the popup's bottom edge lands ON it (the kept-in-step
    // pair), and lastItem is the popup's last line — the thing the old behaviour pushed off screen.
    userRow: (() => { const a = document.querySelector('.domox-sidebar-user .dropdown-toggle');
        return a ? box(a) : null; })(),
    userMenu: (() => { const m = document.querySelector('.domox-sidebar-user .dropdown-menu');
        if (!m) return null;
        const items = m.querySelectorAll('.dropdown-item');
        return Object.assign(box(m), {
            position: getComputedStyle(m).position,
            display: getComputedStyle(m).display,
            items: items.length,
            lastItem: items.length ? box(items[items.length - 1]) : null }); })(),
    // the USER menu's icon — the other half of what "icon-only rail" means, and the half that regressed.
    // The row's icon is the avatar when the user has one, but with no avatar configured the panel's
    // addUserName renders the <i class="fa fa-fw fa-user"> INSIDE a <span>, and the fixture is that case
    // (no avatar): so this span is the row's ONLY icon, and rule 6's label rule used to hide it with the
    // labels, leaving a blank row in the rail.  Measured, not assumed: the wrapper's own display + box,
    // and the glyph its <i> actually draws.  (No backticks in this block — it is a template literal.)
    userIcon: (() => {
      const row = document.querySelector('.domox-sidebar-user .dropdown-toggle');
      if (!row) return null;
      const wrap = [...row.querySelectorAll(':scope > span')].find(s => s.querySelector('i'));
      const i = wrap && wrap.querySelector('i');
      const avatar = row.querySelector(':scope > .avatar');
      return {
        wrapDisplay: wrap ? getComputedStyle(wrap).display : null,
        wrapBox: wrap ? box(wrap) : null,
        avatarDisplay: avatar ? getComputedStyle(avatar).display : null,
        glyph: i ? getComputedStyle(i, '::before').content : null,
        family: i ? getComputedStyle(i, '::before').fontFamily : null };
    })(),
    // the PROTOTYPING menu — the LAST dropdown row of the primary menu, and so the second row whose popup
    // rule re-anchors it (rule 4b: upward, by its own height, since its distance from the viewport's foot
    // is not a constant CSS can read).  protoRow is the row, so the check can assert the popup's bottom
    // edge lands ON it; lastItem is the popup's last line, the thing an off-the-fold popup hides.
    protoRow: (() => { const li = [...document.querySelectorAll('.domox-sidebar-nav > li')]
        .find(li => li.querySelector(':scope > ul.top-menu-Prototyping'));
        const a = li && li.querySelector(':scope > .nav-link');
        return a ? box(a) : null; })(),
    protoMenu: (() => { const m = document.querySelector('.domox-sidebar-nav .dropdown-menu.top-menu-Prototyping');
        if (!m) return null;
        const items = m.querySelectorAll('.dropdown-item');
        return Object.assign(box(m), {
            position: getComputedStyle(m).position,
            display: getComputedStyle(m).display,
            transform: getComputedStyle(m).transform,
            items: items.length,
            lastItem: items.length ? box(items[items.length - 1]) : null }); })(),
    sidebarIsBodyChild: !!aside && aside.parentElement === document.body,
    containerIsBodyChild: !!container && container.parentElement === document.body,
    sidebarPrecedesContainer: precedes(aside, container),
    // one entry per primary-menu row, carrying what its ::before COMPUTED to — including the rows
    // the icon rule does NOT match, because "no glyph is invented for an untagged row" is half of what
    // this check asserts (the fixture keeps untagged rows as that control).  slug = the top-menu-<Slug>
    // class of the row's sub-menu, '' when it has none; iconAndGap = how far the label is pushed right
    // of the link's own left edge, i.e. the link's padding PLUS the glyph's width and margin when there
    // is one — measured rather than assumed, so a rule that sets a width but draws nothing still shows.
    menuIcons: [...document.querySelectorAll('.domox-sidebar-nav > li')].map(li => {
      const a = li.querySelector(':scope > .nav-link');
      if (!a) return null;
      const sub = li.querySelector(':scope > ul');
      const label = a.querySelector('span');
      const before = getComputedStyle(a, '::before');
      return {
        slug: sub ? [...sub.classList].filter(c => c.indexOf('top-menu-') === 0).join(' ') : '',
        content: before.content, family: before.fontFamily, weight: before.fontWeight,
        iconAndGap: label ? Math.round(label.getBoundingClientRect().left
                                       - a.getBoundingClientRect().left) : null
      };
    }).filter(Boolean),
    faLinked: !!document.querySelector('link[href="fa/css/all.min.css"]'),
    fontLoaded: document.fonts.check('900 16px "Font Awesome 7 Free"')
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
console.log('  container: ' + JSON.stringify(page.container));

if (!page.sidebar || !page.container) {
    console.error('\nSIDEBAR RENDER CHECK FAILED: the fixture did not render the sidebar/#container.');
    process.exit(1);
}

const remPx = Math.round(15 * page.rootPx);   // 15rem, resolved against the fixture's own root font


// --- 1. the structure the offset rule rests on -------------------------------
check('the header is ONE root — a body child that PRECEDES #container',
    page.sidebarIsBodyChild && page.containerIsBodyChild && page.sidebarPrecedesContainer,
    `sidebarIsBodyChild=${page.sidebarIsBodyChild}`
    + ` containerIsBodyChild=${page.containerIsBodyChild}`
    + ` sidebarBeforeContainer=${page.sidebarPrecedesContainer}`);
check('there is no top navbar left',
    page.navbarCount === 0, `${page.navbarCount} navbar element(s) in the fixture`);

// --- 2. the sidebar itself ---------------------------------------------------
check('the sidebar is fixed, flush with the top-left corner',
    page.sidebar.position === 'fixed' && page.sidebar.x === 0 && page.sidebar.y === 0,
    `${page.sidebar.position} at ${page.sidebar.x},${page.sidebar.y}`);
check('the sidebar spans the viewport height',
    page.sidebar.h === page.innerHeight, `${page.sidebar.h}px vs viewport ${page.innerHeight}px`);
check('the sidebar is 15rem wide and scrolls its own overflow',
    page.sidebar.w === remPx && page.sidebar.overflowY === 'auto',
    `${page.sidebar.w}px vs 15rem=${remPx}px, overflow-y=${page.sidebar.overflowY}`);
check('the sidebar is a flex COLUMN, so the blocks stack and the user menu can be pinned to the foot',
    page.sidebar.flexDirection === 'column', `flex-direction=${page.sidebar.flexDirection}`);

// --- 3. the whole header, stacked inside it ----------------------------------
// The brand and the three menus used to be split across two roots (the aside held the primary menu
// and the brand sat in a top navbar).  They are all inside the aside now, and this is the assertion
// that notices if one of them is left behind somewhere else.
const S = page.sidebar;
check('the brand and all three menus are the sidebar\'s own children, in order',
    S.blockCount === 4
      && /domox-sidebar-brand/.test(S.brand.cls)
      && /domox-sidebar-nav-wrap/.test(S.primary.cls)
      && /domox-sidebar-nav-wrap/.test(S.secondary.cls)
      && /domox-sidebar-user/.test(S.user.cls),
    `blocks=${S.blockCount} [${S.brand.cls}] [${S.primary.cls}] [${S.secondary.cls}] [${S.user.cls}]`);
check('the four blocks are stacked, not side by side',
    S.primary.y >= S.brand.bottom - 1 && S.secondary.y >= S.primary.bottom - 1
      && S.user.y >= S.secondary.bottom - 1,
    `y: brand=${S.brand.y} primary=${S.primary.y} secondary=${S.secondary.y} user=${S.user.y}`);
check('the brand is at the sidebar\'s top and the user menu is pinned to its foot',
    S.brand.y === S.y && Math.abs(S.user.bottom - S.bottom) <= 1,
    `brand y=${S.brand.y} vs sidebar y=${S.y};`
    + ` user bottom=${S.user.bottom} vs sidebar bottom=${S.bottom}`);

// --- 4. the page it offsets --------------------------------------------------
check('#container is offset by exactly the sidebar width',
    page.container.x === remPx && page.container.marginLeft === remPx + 'px',
    `x=${page.container.x} margin-left=${page.container.marginLeft} vs ${remPx}px`);
// the `width: auto` guardrail: .container-fluid is `width: 100%`, and 100% PLUS a left margin runs
// past the body's right edge (the viewer hides that overflow with `body { overflow-x: hidden }`, so
// the symptom is clipped content rather than a scrollbar)
check('#container does not overflow the viewport',
    page.container.right <= page.innerWidth + 1 && page.docScrollWidth <= page.innerWidth + 1,
    `right=${page.container.right} scrollWidth=${page.docScrollWidth} viewport=${page.innerWidth}`);

// --- 4a. the page FOOTER tracks the sidebar too, so the two never overlap ----------
// Causeway's FooterPanel is a `navbar fixed-bottom` INSIDE #container (PageAbstract.html).  `fixed`
// positions it against the VIEWPORT, so #container's own margin-left never moved it: it spanned the
// whole viewport and — sitting above the sidebar — painted over the user menu pinned to the sidebar's
// foot (rule 2b).  Rule 2d restates the offset as `left`, the one thing a fixed box cannot inherit
// from its container.  Asserted on the MEASURED edge against the sidebar's, because that is the overlap
// the user sees; the computed `left` is printed for diagnosis.
check('the fixed page footer is present (Causeway\'s FooterPanel)',
    !!page.footer && page.footer.position === 'fixed',
    page.footer ? `position=${page.footer.position} left=${page.footer.left} x=${page.footer.x}`
                : 'no .navbar.fixed-bottom inside #container');
check('the footer starts at the sidebar\'s right edge',
    !!page.footer && Math.abs(page.footer.x - page.sidebar.right) <= 1,
    page.footer ? `footer x=${page.footer.x} vs sidebar right=${page.sidebar.right}` : 'no footer');
check('and the footer box does NOT intersect the sidebar box (no overlap)',
    !!page.footer && page.footer.x >= page.sidebar.right,
    page.footer ? `footer left=${page.footer.x} sidebar right=${page.sidebar.right}` : 'no footer');

// --- 5. the sub-menu POPS OUT over the page (full-width sidebar) -------------
// The menu is forced out of the sidebar with `position: fixed` (rule 4) in BOTH sidebar states: an
// in-place list inside this `overflow-y: auto` sidebar is clipped and squeezed into the sidebar's own
// width, so a long sub-menu would be unreadable.  Opened through the REAL Bootstrap bundle, so the
// inline styles Popper writes are on the element exactly as they are on the page — a stylesheet rule
// cannot beat those without !important.
await evaluate(`document.querySelector('.domox-sidebar-nav .dropdown-toggle').click()`);
await sleep(400);
const opened = await measure();
console.log('  submenu  : ' + JSON.stringify(opened.menu));
check('the sub-menu opens',
    !!opened.menu && opened.menu.h > 0,
    opened.menu ? `display=${opened.menu.display} h=${opened.menu.h}px` : 'not in the DOM');
if (opened.menu) {
    check('the full-width sidebar\'s sub-menu POPS OUT too — a fixed popup, not an in-place list',
        opened.menu.position === 'fixed' && opened.menu.transform === 'none',
        `position=${opened.menu.position} transform=${opened.menu.transform}`
        + ` inline-position=${opened.menu.inlinePosition}`);
    check('the popup starts at the sidebar\'s edge and grows over the page beside it',
        Math.abs(opened.menu.x - opened.sidebar.right) <= 1
          && opened.menu.right > opened.sidebar.right,
        `popup ${opened.menu.x}..${opened.menu.right} vs sidebar right edge ${opened.sidebar.right}`);
    check('the popup is wide enough to be readable',
        opened.menu.w >= Math.round(12 * page.rootPx),
        `${opened.menu.w}px wide vs min-width 12rem=${Math.round(12 * page.rootPx)}px`);
    check('nothing between the popup and the viewport re-anchors a fixed box',
        opened.menu.fixedBlockers.length === 0,
        opened.menu.fixedBlockers.length ? opened.menu.fixedBlockers.join('; ')
                                         : 'no transform/filter/contain on any ancestor');
    check('the popup hangs off its own row and stays inside the viewport',
        !!opened.firstRow && Math.abs(opened.menu.y - opened.firstRow.bottom) <= 1
          && opened.menu.right <= opened.innerWidth + 1
          && opened.menu.bottom <= opened.innerHeight + 1,
        `popup y=${opened.menu.y} vs row bottom=${opened.firstRow && opened.firstRow.bottom};`
          + ` right=${opened.menu.right} bottom=${opened.menu.bottom}`
          + ` vs viewport ${opened.innerWidth}x${opened.innerHeight}`);
}

// --- 5a. the USER menu's popup opens UPWARDS, not off the bottom of the screen ----------------
// The user menu is pinned to the sidebar's foot (rule 2b), so rule 4's `top: auto` — which hangs a
// popup off its own row's bottom edge — opens its menu DOWNWARD, past the viewport's foot, and the last
// lines are then unreachable.  Rule 4a re-anchors THIS popup to the viewport's bottom instead, so it
// grows upward and its bottom edge lands on the row's own bottom edge.  Both halves are asserted: the
// popup's LAST ITEM must be inside the viewport (that is the reported bug), and the bottom edge must be
// flush with the row (that is what keeps it reading as a flyout belonging to the row it opened from).
await evaluate(`document.querySelector('.domox-sidebar-user .dropdown-toggle').click()`);
await sleep(400);
const userPopup = await measure();
console.log('  user menu: ' + JSON.stringify(userPopup.userMenu));
console.log('  user row : ' + JSON.stringify(userPopup.userRow));
check('the user menu\'s sub-menu opens',
    !!userPopup.userMenu && userPopup.userMenu.h > 0,
    userPopup.userMenu ? `display=${userPopup.userMenu.display} h=${userPopup.userMenu.h}px`
                       : 'not in the DOM');
if (userPopup.userMenu) {
    check('the user menu is still the SAME fixed popup — rule 4a re-anchors it, it does not opt out',
        userPopup.userMenu.position === 'fixed',
        `position=${userPopup.userMenu.position}`);
    check('the user menu opens UPWARDS — its LAST line is inside the viewport, not below the fold',
        !!userPopup.userMenu.lastItem
          && userPopup.userMenu.lastItem.bottom <= userPopup.innerHeight
          && userPopup.userMenu.bottom <= userPopup.innerHeight,
        userPopup.userMenu.lastItem
          ? `last item bottom=${userPopup.userMenu.lastItem.bottom}`
            + ` (menu bottom=${userPopup.userMenu.bottom}) vs viewport height ${userPopup.innerHeight}`
          : 'no .dropdown-item in the user menu');
    check('and its bottom edge sits ON the row\'s bottom edge — it still belongs to its own row',
        !!userPopup.userRow
          && Math.abs(userPopup.userMenu.bottom - userPopup.userRow.bottom) <= 1
          && userPopup.userMenu.y < userPopup.userRow.bottom,
        `menu bottom=${userPopup.userMenu.bottom} vs row bottom=${userPopup.userRow.bottom}`
          + ` (menu top=${userPopup.userMenu.y}, row top=${userPopup.userRow.y})`);
}
// close it again, so the sections below see the state they expect
await evaluate(`document.querySelector('.domox-sidebar-user .dropdown-toggle').click()`);
await sleep(300);

// --- 5b. the PROTOTYPING menu's popup opens UPWARDS too -----------------------
// Prototyping is the LAST dropdown row of the primary menu — the sidebar's tallest block — so rule 4's
// `top: auto` (which hangs a popup off its own row's bottom edge) grows its menu down from a row that
// already sits well down the page, and the lower lines can land below the viewport's foot with no
// scrollbar to reach them (a menu whose content fits rule 4's `max-height` does not scroll).  Rule 4b
// shifts the popup up by its OWN height instead of naming an edge — this row's distance from the foot is
// not a constant the stylesheet can know, unlike the user row's — which lands its bottom edge ON the
// row's bottom edge: the same alignment rule 4a gives the user menu.
// The fixture cannot reproduce the off-the-fold symptom itself (its viewport is 1200px tall so the user
// block can sit above the fold — see the .sh header — and this row's popup fits below it either way).
// What is asserted is the GEOMETRY that fixes it, which is viewport-independent and is exactly what rule
// 4a is asserted through: the popup's bottom edge flush with its row's, and its last line on screen.
const protoToggle = `[...document.querySelectorAll('.domox-sidebar-nav > li')]`
    + `.find(li => li.querySelector(':scope > ul.top-menu-Prototyping')).querySelector(':scope > .nav-link')`;
await evaluate(`${protoToggle}.click()`);
await sleep(400);
const proto = await measure();
console.log('  proto menu: ' + JSON.stringify(proto.protoMenu));
console.log('  proto row : ' + JSON.stringify(proto.protoRow));
check('the Prototyping sub-menu opens',
    !!proto.protoMenu && proto.protoMenu.h > 0,
    proto.protoMenu ? `display=${proto.protoMenu.display} h=${proto.protoMenu.h}px`
                    : 'not in the DOM');
if (proto.protoMenu) {
    check('it is still the SAME fixed popup — rule 4b re-anchors it, it does not opt out',
        proto.protoMenu.position === 'fixed' && proto.protoMenu.transform !== 'none',
        `position=${proto.protoMenu.position} transform=${proto.protoMenu.transform}`);
    check('the Prototyping menu opens UPWARDS — its bottom edge sits ON its row\'s bottom edge',
        !!proto.protoRow
          && Math.abs(proto.protoMenu.bottom - proto.protoRow.bottom) <= 1
          && proto.protoMenu.y < proto.protoRow.bottom,
        `menu bottom=${proto.protoMenu.bottom} vs row bottom=${proto.protoRow.bottom}`
          + ` (menu top=${proto.protoMenu.y}, row top=${proto.protoRow.y})`);
    check('and its LAST line is inside the viewport, not below the fold',
        !!proto.protoMenu.lastItem && proto.protoMenu.lastItem.bottom <= proto.innerHeight
          && proto.protoMenu.bottom <= proto.innerHeight,
        proto.protoMenu.lastItem
          ? `last item bottom=${proto.protoMenu.lastItem.bottom}`
            + ` (menu bottom=${proto.protoMenu.bottom}) vs viewport height ${proto.innerHeight}`
          : 'no .dropdown-item in the Prototyping menu');
}
// close it again, so the sections below see the state they expect
await evaluate(`${protoToggle}.click()`);
await sleep(300);

// --- 5c. a Font Awesome icon on each tagged menu row -------------------------
// The icon is a `::before` on the row's own <a>, keyed on the `top-menu-<Slug>` class Wicket puts on
// the row's SUB-MENU <ul> (see rule 5 of domox.css).  Nothing in the Java can express it — the viewer
// ignores the menu model's cssClassFa — so this fixture is the only place the assembled result is
// measured, and the only place a rule that COMPUTES correctly but draws a tofu box can be caught.
const icons = page.menuIcons || [];
// a `::before` with a glyph computes to the string `"<char>"` — three characters, quoted.  Read the
// code point back out and range-check it rather than comparing serializations: a Private-Use-Area
// code point is what a FontAwesome glyph IS, and one outside the PUA is a literal the font lacks.
// FontAwesome 7 draws its glyphs through a `--fa` custom property and a shared
// `:is(.fa,…):before { content: var(--fa)/"" }` rule, and Chrome serializes THAT with the alternative
// text still attached — `"\uf100" / ""` — so the extractor reads the first quoted character rather
// than assuming the whole string is three characters.  (A rule of our own that sets `content: "\f101"`
// computes to the bare three-character form; both must read the same, or the two states of the same
// toggle would be measured by two different rules.)
const glyphOf = c => {
    if (typeof c !== 'string') return '';
    const m = /^"([\s\S])"/.exec(c);
    return m ? m[1].charCodeAt(0).toString(16) : '';
};
const isPua = c => { const n = parseInt(glyphOf(c), 16); return n >= 0xe000 && n <= 0xf8ff; };
const tagged = icons.filter(r => r.slug);
const plain = icons.filter(r => !r.slug && r.iconAndGap !== null);
console.log('  menu icons: ' + JSON.stringify(icons));

check('every menu row carrying a `top-menu-<Slug>` sub-menu draws a Font Awesome glyph',
    tagged.length >= 2 && tagged.every(r => isPua(r.content)
        && /Font Awesome 7 Free/.test(r.family) && r.weight === '900'),
    tagged.map(r => `${r.slug}=${r.content} / ${r.family} / ${r.weight}`).join(' | '));
check('a menu row with no `top-menu-<Slug>` sub-menu draws NO glyph (nothing is invented for it)',
    plain.length >= 1 && plain.every(r => !isPua(r.content)),
    plain.map(r => `"${r.content}"`).join(' '));
// The three slugs the fixture carries, against the codepoints rule 5 assigns them.  This is the
// END-TO-END sample; `scripts/fa-icons.py --verify` owns the full 13-row map and re-reads every
// codepoint out of the webjar, so a stale one is caught there — and a change to these three is caught
// here, in the rendered page, rather than only in the stylesheet.  Prototyping is the row whose rule
// the stylesheet was missing (it had `top-menu-Other`, a slug DoMoX never emits), so it is asserted
// here as well as in the stylesheet: this is what proves the new rule matches a real row.
check('the three sample slugs draw their own, DIFFERENT codepoints',
    tagged.some(r => r.slug === 'top-menu-Corpora' && glyphOf(r.content) === 'f02d')
      && tagged.some(r => r.slug === 'top-menu-Ontology-Diagrams' && glyphOf(r.content) === 'f542')
      && tagged.some(r => r.slug === 'top-menu-Prototyping' && glyphOf(r.content) === 'f7d9'),
    tagged.map(r => `${r.slug}=${glyphOf(r.content)}`).join(' '));
// The glyph occupies real space and pushes the label right — by the same amount on every tagged row,
// and by none on an untagged one.  The expected delta is the rule's own `width: 1.25em` +
// `margin-right: .5rem`, i.e. 1.75rem: `em` resolves against the link's font size and `rem` against
// the root, both 16px here, so the two agree.
const untaggedGap = plain.length ? plain[0].iconAndGap : null;
const wantGap = Math.round(1.75 * page.rootPx);
check('the glyph pushes the label right by its own width plus its gap, and only where it is drawn',
    untaggedGap !== null && tagged.length > 0
      && tagged.every(r => r.iconAndGap - untaggedGap === wantGap),
    `tagged=[${tagged.map(r => r.iconAndGap).join(',')}] untagged=${untaggedGap} want +${wantGap}px`);
if (page.faLinked) {
    check('the Font Awesome font the icons are drawn with actually loaded (a missing one is a tofu box)',
        page.fontLoaded, `document.fonts.check = ${page.fontLoaded}`);
} else {
    console.log('  [SKIP] no font-awesome webjar in the local repository — glyph SHAPE left unchecked');
}

// --- 5d. the collapse / expand toggle, and the icon-only rail it switches to -----------------
// The state is pure markup + CSS: the toggle is a <label> wrapping a checkbox, and rule 6 keys the
// collapsed rail on `:has(input:checked)`.  So this drives it the way a user does — tick the checkbox —
// and re-measures.  That is the only way to know the rail really narrows AND the page really follows
// it: the sidebar's width and the `~ #container` offset are two separate rules and can drift apart,
// which is exactly the failure that would leave the page overlapping the rail.
const expandedToggle = page.toggle || {};
check('the brand row carries the collapse / expand toggle, at its far right',
    !!expandedToggle.box && expandedToggle.box.right <= expandedToggle.rowRight + 1
      && expandedToggle.box.x >= expandedToggle.rowLeft,
    expandedToggle.box
      ? `toggle ${expandedToggle.box.x}..${expandedToggle.box.right}`
        + ` in brand row ${expandedToggle.rowLeft}..${expandedToggle.rowRight}`
      : 'no .domox-sidebar-toggle in the DOM');
check('expanded, the sidebar shows its labels and the glyph points at the collapse',
    expandedToggle.brandLinkHidden === false && expandedToggle.labelHidden === false
      && glyphOf(expandedToggle.glyph) === 'f100',   // fa-angles-left
    `brandLinkHidden=${expandedToggle.brandLinkHidden} labelHidden=${expandedToggle.labelHidden}`
      + ` glyph=${glyphOf(expandedToggle.glyph)}`);

await evaluate(`document.querySelector('.domox-sidebar-toggle-input').click()`);
await sleep(400);
const rail = await measure();
console.log('  collapsed: ' + JSON.stringify(rail.sidebar));
const railPx = Math.round(4 * page.rootPx);   // 4rem, the rail's width in rule 6

check('ticking the toggle collapses the sidebar to an icon-only rail',
    rail.sidebar.w === railPx, `${rail.sidebar.w}px vs 4rem=${railPx}px`);
check('and the page follows it — #container is offset by the COLLAPSED width, not the full one',
    rail.container.x === railPx && rail.container.marginLeft === railPx + 'px',
    `x=${rail.container.x} margin-left=${rail.container.marginLeft} vs ${railPx}px`);
check('the collapsed rail hides the labels (the brand name and every menu row)',
    rail.toggle.brandLinkHidden === true && rail.toggle.labelHidden === true,
    `brandLinkHidden=${rail.toggle.brandLinkHidden} labelHidden=${rail.toggle.labelHidden}`);
check('the collapsed rail does not overflow the viewport either',
    rail.container.right <= rail.innerWidth + 1 && rail.docScrollWidth <= rail.innerWidth + 1,
    `right=${rail.container.right} scrollWidth=${rail.docScrollWidth} viewport=${rail.innerWidth}`);
// the footer is the third number in this kept-in-step set — the rail's width, the page's offset and the
// footer's `left` — so collapsing must carry it along, or the bar would end up under the rail while the
// page had already moved out of its way (rule 2d, restated for the rail alongside rule 6).
check('the footer follows the RAIL too — its left edge lands on the rail\'s right edge',
    !!rail.footer && Math.abs(rail.footer.x - rail.sidebar.right) <= 1
      && rail.footer.x >= rail.sidebar.right,
    rail.footer ? `footer x=${rail.footer.x} vs rail right=${rail.sidebar.right}` : 'no footer');
check('the toggle now points the other way — back at the expanded sidebar',
    glyphOf(rail.toggle.glyph) === 'f101',   // fa-angles-right
    `glyph=${glyphOf(rail.toggle.glyph)}`);
// the rail is still a usable rail: the labels go, but each menu row's glyph stays (that is what
// "icon-only" means, and a rule that hid the ::before too would leave an empty rail)
const railTagged = (rail.menuIcons || []).filter(r => r.slug);
check('the collapsed rail still draws each menu glyph',
    railTagged.length >= 2 && railTagged.every(r => isPua(r.content)
        && /Font Awesome 7 Free/.test(r.family) && r.weight === '900'),
    railTagged.map(r => `${r.slug}=${r.content}`).join(' | '));
// ... and the USER menu's icon is the other half of that promise — the half that regressed.  Its icon is
// wrapped in a `<span>` (the avatar, or the `fa-user` glyph beside it when the user has no avatar), so a
// label rule that hides every `> span` hides the icon TOGETHER with the labels and the rail shows a blank
// user row.  Assert the wrapper is still displayed AND still has a real box, and that the `<i>` inside it
// draws a real glyph — the box is the part that fails when `display: none` is inherited from the rule.
const railIcon = rail.userIcon || {};
check('the collapsed rail still draws the USER menu\'s icon — the label rule must not swallow it',
    !!railIcon.wrapBox && railIcon.wrapDisplay !== 'none'
      && railIcon.wrapBox.w > 0 && railIcon.wrapBox.h > 0
      && isPua(railIcon.glyph),
    `span display=${railIcon.wrapDisplay}`
      + ` box=${railIcon.wrapBox ? railIcon.wrapBox.w + 'x' + railIcon.wrapBox.h : 'none'}`
      + ` glyph=${glyphOf(railIcon.glyph)} family=${railIcon.family}`);

// --- 5e. in the rail, the same popup — its `left` now reads the rail's width -------------------
// The popup is identical in both sidebar states (rule 4); what changes is only its `left` edge, which
// reads the sidebar's CURRENT width (rule 6) — so in the rail it must start flush against the 4rem
// edge.  That pair (rail width, popup `left`) is a kept-in-step pair exactly like rule 6's own width
// and `~ #container` offset, so it is asserted here.  Re-open the sub-menu first — ticking the toggle
// above closed it again through Bootstrap's own outside-click handling, which is what a user's click
// does too — and then measure it as the user sees it.
await evaluate(`document.querySelector('.domox-sidebar-nav .dropdown-toggle').click()`);
await sleep(400);
const popup = await measure();
console.log('  popup    : ' + JSON.stringify(popup.menu));
console.log('  first row: ' + JSON.stringify(popup.firstRow));

check('the rail\'s sub-menu is the SAME fixed popup — collapsing does not make it in-place again',
    !!popup.menu && popup.menu.h > 0 && popup.menu.position === 'fixed'
      && popup.menu.transform === 'none',
    popup.menu ? `display=${popup.menu.display} position=${popup.menu.position}`
      + ` transform=${popup.menu.transform} inline-position=${popup.menu.inlinePosition}`
      : 'not in the DOM');
if (popup.menu) {
    // the precondition of the whole design: a fixed box escapes the sidebar's `overflow` only while
    // no ancestor between it and the viewport is a containing block for it
    check('nothing between the popup and the viewport re-anchors a fixed box',
        popup.menu.fixedBlockers.length === 0,
        popup.menu.fixedBlockers.length ? popup.menu.fixedBlockers.join('; ')
                                        : 'no transform/filter/contain on any ancestor');
    check('the popup starts at the rail\'s edge and grows over the page beside it',
        Math.abs(popup.menu.x - popup.sidebar.right) <= 1 && popup.menu.right > popup.sidebar.right,
        `popup ${popup.menu.x}..${popup.menu.right} vs rail right edge ${popup.sidebar.right}`);
    check('the popup is wide enough to be readable — the rail\'s 4rem is not',
        popup.menu.w >= Math.round(12 * page.rootPx),
        `${popup.menu.w}px wide vs min-width 12rem=${Math.round(12 * page.rootPx)}px`);
    // readability, measured rather than assumed: the SAME item in the wide sidebar is known to be on
    // one line, so an equal height here means the labels are on one line again.  A wrapped label would
    // be a multiple of the line-height taller.
    check('the popup\'s labels are on ONE line — the same item height as in the wide sidebar',
        !!opened.menu && !!opened.menu.item && !!popup.menu.item
          && popup.menu.item.h === opened.menu.item.h,
        popup.menu.item
          ? `popup item h=${popup.menu.item.h}px (line-height ${popup.menu.item.lineHeight})`
            + ` vs expanded ${opened.menu.item && opened.menu.item.h}px`
          : 'no .dropdown-item in the menu');
    // `top: auto` hangs the popup off its own row's static position, and the bounds keep it on screen
    check('the popup hangs off its own row and stays inside the viewport',
        !!popup.firstRow && Math.abs(popup.menu.y - popup.firstRow.bottom) <= 1
          && popup.menu.right <= popup.innerWidth + 1 && popup.menu.bottom <= popup.innerHeight + 1,
        `popup y=${popup.menu.y} vs row bottom=${popup.firstRow && popup.firstRow.bottom};`
          + ` right=${popup.menu.right} bottom=${popup.menu.bottom}`
          + ` vs viewport ${popup.innerWidth}x${popup.innerHeight}`);
}

// …and a sidebar scroll does NOT drag it.  This is the documented trade-off of rule 4, not a bug:
// the fixed box's static position is resolved once, at layout, so the row moves and the popup stays
// put over the page.  Asserting it pins the behaviour so a future change cannot quietly invert it
// (and so the limitation is recorded where the geometry is measured, not only in a comment).  The
// fixture's sidebar fits the viewport, so give it something to scroll — the same overflow a shorter
// window produces — and re-measure.
await evaluate(`(() => { const s = document.querySelector('.domox-sidebar');
    s.style.paddingBottom = '2000px'; s.scrollTop = 120; return s.scrollTop; })()`);
await sleep(250);
const scrolled = await measure();
check('a sidebar scroll moves the row but NOT the viewport-anchored popup (documented trade-off)',
    !!scrolled.menu && !!scrolled.firstRow && !!popup.firstRow
      && Math.abs(scrolled.firstRow.bottom - popup.firstRow.bottom) > 50     // the row really moved…
      && scrolled.menu.y === popup.menu.y                                    // …and the popup did not
      && scrolled.menu.bottom <= scrolled.innerHeight + 1
      && scrolled.menu.right <= scrolled.innerWidth + 1,
    `row bottom ${popup.firstRow && popup.firstRow.bottom} ->`
      + ` ${scrolled.firstRow && scrolled.firstRow.bottom},`
      + ` popup y ${popup.menu && popup.menu.y} -> ${scrolled.menu && scrolled.menu.y}`
      + ` (stays within viewport ${scrolled.innerWidth}x${scrolled.innerHeight})`);

await evaluate(`document.querySelector('.domox-sidebar-toggle-input').click()`);
await sleep(300);
const restored = await measure();
check('ticking it again restores the expanded sidebar and its offset',
    restored.sidebar.w === remPx && restored.container.x === remPx
      && restored.toggle.labelHidden === false,
    `${restored.sidebar.w}px vs ${remPx}px, container x=${restored.container.x},`
      + ` labelHidden=${restored.toggle.labelHidden}`);

// --- 6. and with no sidebar, nothing is offset -------------------------------
// the `causeway.no.header` / error-page path: the <aside> is not rendered, so the `~` rule does not
// match and the offset must disappear with it — there is no second rule to fall out of step
await evaluate(`document.querySelector('.domox-sidebar').remove()`);
await sleep(100);
const bare = await measure();
check('with no sidebar the page is not offset',
    bare.container.x === 0, `container x=${bare.container.x}`);
// the footer's offset is scoped to the sidebar's own sibling rule, so it must vanish with the sidebar —
// there is no second mechanism to fall out of step, which is what gives `causeway.no.header` a full page
check('and the footer is full width again — its offset vanished with the sidebar',
    !!bare.footer && bare.footer.x === 0,
    bare.footer ? `footer x=${bare.footer.x}` : 'no footer');

if (failures.length) {
    console.error(`\nSIDEBAR RENDER CHECK FAILED (${failures.length}): ${failures.join('; ')}`);
    process.exit(1);
}
console.log('OK: the sidebar and the page offset behave as expected.');
process.exit(0);
