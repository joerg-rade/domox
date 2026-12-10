# DoMoX brand assets — the sign-in backdrop, the logo, and how each is regenerated

Loaded on demand. It answers "where did `domox_image.jpg` come from, and how do I change it?" — the one
thing the CSS rule that uses it (`domox.css` §7) does not say. Every fact below was re-verified on
2026-12-10; the creation recipe reproduces the file **byte for byte** (`md5 a31ddb3c…`), which is how it
was recovered rather than remembered.

## The files

| File | What it is |
|---|---|
| `domox-webapp/src/main/resources/static/images/domox_image.jpg` | the 802×453 sign-in backdrop — **derived**, see below |
| `…/static/images/domox_logo.svg` | the brand logo, `viewBox="0 0 138.26169 67"` — black artwork on transparency |
| `…/static/images/domox_logo_48.svg` | the same artwork at a smaller `viewBox="0 0 74.289857 36"` — the variant the brand slots point at |
| `…/static/images/favicon.png` / `.ico` | favicon |
| `images/saint_peter_ording_…-1055081.jpg` | **the backdrop's source photo** (802×453, St. Peter-Ording, North Sea coast) — kept in the repo root's `images/` |
| `images/saint_peter_ording_…_monochrome_004182_inverted.jpg` | the derived backdrop as first produced — **byte-identical** to the shipped `domox_image.jpg` before the 2026-12-10 edit |

## How the backdrop was created — one ImageMagick command

Run in the repo root, from the source photo to the shipped file:

```shell
magick images/saint_peter_ording_germany_north_sea_water_coast_mood-1055081.jpg \
    -colorspace Gray +level-colors '#ffffff','#004182' \
    domox-webapp/src/main/resources/static/images/domox_image.jpg
```

That command reproduces the file's **original** bytes exactly (`md5 a31ddb3ce12c2b86cba48d85b8487dd9`),
so it *is* the recipe and not a close approximation of it. The derived file's own name spells out its
steps — `…_monochrome_004182_inverted`: grayscale, a duotone through the sidebar's blueprint blue
`#004182`, then inverted.

```mermaid
%%{init: {'theme':'base','themeVariables':{'fontSize':'18px','primaryColor':'#FFF4E5','primaryTextColor':'#3D3630','primaryBorderColor':'#E8A33D','lineColor':'#7A6A5A','secondaryColor':'#E8F1FD','tertiaryColor':'#F0EBFB','clusterBkg':'#FBF7F1','clusterBorder':'#E0D3C0','background':'#FFFFFF'}}}%%
%% C4 level 3 (component) — the backdrop's provenance: one derived file, then one edit
flowchart TD
    classDef src fill:#E8F1FD,stroke:#3B82C4,stroke-width:2px,color:#3D3630
    classDef xf fill:#FFF4E5,stroke:#E8A33D,stroke-width:2px,color:#3D3630
    classDef out fill:#E6F6F4,stroke:#2FA79B,stroke-width:2px,color:#3D3630
    S["source photo<br/>802×453"]:::src
    G["-colorspace Gray"]:::xf
    D["+level-colors<br/>#ffffff → #004182"]:::xf
    O["domox_image.jpg"]:::out
    E["2026-12-10 edit<br/>logo over 'Toiletten'"]:::xf
    S --> G --> D --> O --> E
```

Three facts that make the command what it is:

- **`+level-colors '#ffffff','#004182'`, not `-level-colors`.** It maps the **black** point to white and
  the **white** point to `#004182`, so a *dark* source pixel becomes light and a *bright* one becomes
  dark blue — that is the "inverted" in the name. The pair the other way round
  (`'#004182','#ffffff'`) is a visibly different image (RMSE 0.34) with blue shadows instead of white.
- **The result is a pure function of the source's luminance.** Bucketing the source into 32-luma bands
  leaves a residual of only 6–10 of 255 (JPEG noise), so the transform really is a two-colour duotone
  and not a per-channel effect.
- **The endpoints are exactly `#ffffff` and `#004182`** — which is where the file name's `004182` comes
  from, and why the backdrop reads as the same blueprint blue as the sidebar (rule 1 of `domox.css`).

## The 2026-12-10 edit — the "Toiletten" sign replaced by the logo

The backdrop's long side wall carried the German word **"Toiletten"**; it was replaced with an inverted
(white) rendering of the brand logo, and written back at 802×453 (`md5 b6305c6e65983755f5bccbbf78794259`,
149 064 B).

### Rasterising the logo white — Inkscape, then set the colour channels

```shell
# the snap build cannot see /tmp (private tmp namespace) — export under $HOME
inkscape --export-type=png --export-area-drawing \
    --export-filename="$HOME/logo.png" domox_logo.svg
magick "$HOME/logo.png" -channel RGB -evaluate set 100% +channel "$HOME/logo_white.png"
```

- **Inkscape is required.** ImageMagick's own SVG rasterisation returns the artwork **without its
  alpha** (`type=Grayscale`, `alpha=Undefined`) — invert that and the "logo" is an opaque white
  rectangle, not a mark. Inkscape's export keeps it (`type=Bilevel`, `alpha=Blend`).
- **Write the export under `$HOME`, not `/tmp`.** Inkscape here is a **snap**, which gets a private
  `/tmp`: an export to `/tmp` reports success (exit 0) and leaves no file. ImageMagick hits the same
  wall when it delegates to Inkscape, and silently falls back to its own renderer — which is how the
  missing alpha shows up as an opaque block.
- **`-channel RGB -evaluate set 100% +channel`** sets only the colour channels, leaving alpha intact
  (measured `mean 0.478` on both sides). `-fill white -colorize 100` is **byte-identical** on this
  artwork (verified: `AE=0`, same md5) — either works; the `-channel` form is the one used because it
  says what it does.

### Erasing the text, and pasting the logo

The text is **erased, not painted over**: a **9-px median filter** over a crop padded by 8 px removes the
thin glyph strokes while the smooth wall survives, and the filtered crop is blended back through a
**Gaussian-feathered** mask (blur 4), so no seam shows. Then the white logo is pasted over the result.

| Parameter | Value |
|---|---|
| old text bbox | x 214–247, y 194–207 (the "Toiletten" on the long side wall) |
| logo width | 76 px → 76×37 (aspect 138.26:67), resized LANCZOS |
| centre | (230.5, 199) — on the text it replaces |
| save | `quality=95, subsampling=0` |

⚠️ **A second "Toiletten" is on the gable end** (≈x 405–440, y 127–140, with a small subtitle) and is
**untouched**. "Remove the Toiletten text" is therefore ambiguous — the two are separate regions, and
replacing the other one is a region+size change to this same procedure.

The edit script was scratch (`/home/jrade/place_logo.py`, never in the repo); this section is the record
of what it did, so the change stays reproducible without it.

## Where the backdrop is used

`domox.css` §7 — `body:has(form[id^="signInForm"])` — lays it over the whole sign-in canvas
(`background-size: cover`, with the solid `#004182` underneath as the fallback) and hides the header's
logo `<img>` on that page: the photo *is* the brand statement there. Read that comment block before
changing the backdrop — it also records why `:has()` and the Wicket-generated `signInForm` id are the
scoping mechanism, and which sibling pages share the same layout.

## The sign-in headline — shadowing the framework's message bundle

The sign-in page's headline is a **framework string**, not ours: Causeway's `WicketSignInPage.html` renders
`<h2><wicket:message key="loginHeader">Login</wicket:message></h2>`, resolved from
`org/apache/causeway/viewer/wicket/ui/pages/login/WicketSignInPage.properties`. To change it, DoMoX ships a
file at **that same classpath path** inside the webapp:

`domox-webapp/src/main/resources/org/apache/causeway/viewer/wicket/ui/pages/login/WicketSignInPage.properties`

— currently `loginHeader=Moin`. Wicket resolves a page's bundle by the **first** classpath match
(`ClassPathResourceFinder` → `clazz.getClassLoader().getResource(path)`), and the webapp's own classes
precede `causeway-viewer-wicket-ui` on the classpath, so the app's copy wins. This is the same "shadow the
framework resource at its own path" technique as the D3 renderer override
(`…/org/apache/causeway/extensions/d3/wkt/integration/res/d3-integration.mjs`).

⚠️ **Keep the whole key set.** `PropertiesFactory` loads a **single** resource per path — it does *not*
merge with the framework's copy — and `CausewaySignInPanel.html` reads `usernameLabel`/`passwordLabel`/… with
**no default text**, so a file carrying only `loginHeader` would blank every other sign-in label. Verified
2026-12-10 on a throwaway boot (`:8082`): `<h2>Moin</h2>`, no `>Login<`, all labels intact.

## Related

- The header takeover, the sidebar, and the other sign-in CSS rules →
  `.clinerules/memory-bank/technical/CAUSEWAY-LAYOUT.md` and `domox.css` §7.
- The brand slots that point at the logo variants (`brand-logo-header`, `brand-logo-signin`,
  `favicon-url`) → `domox-webapp/src/main/resources/application.yml`.
