# STRATA UI Rendering & Layout Diagnostic Report (Phase 1)

Date: 2026-12-17

Scope: production UiKit path (`bf.ui.kit.KitApp`, `KitDocument`, `KitLayout`, `KitStyle`, `KitDraw`, `bf.ui.prod.Screens`, `bf.gfx.PaperDollRenderer`, `bf.gfx.ItemIcons`, `bf.gfx.Ui2D`, HUD integration in `bf.Main` / `bf.gfx.Hud`, and `src/main/resources/ui_documents/prod/*.json` + `ui_kit_styles.json` + `ui_theme.json`).

Status: Diagnostic only. No source files were edited in this pass.

---

## 1. Executive summary

| # | Defect | Root cause | Primary code / data |
|---|---|---|---|
| 1 | Magenta `#FF00FF` on Pause buttons (`CONTINUE`, `SETTINGS`, `CONTROLS`, `CODEX`, `SAVE WORLD`) and crafting filter pills (`[ ALL ]`..`[ SPECIAL ]`) | `menu-btn` and `chip` use CSS keyword `"transparent"` for `bg`. `KitStyle.rgba("transparent")` does not recognize it and falls through to the magenta fallback `{1,0,1,1}`. `KitApp`'s `button` painter calls `rgba(bg)` and draws the fill unconditionally. `btn-primary` (`#FFB454`) and `btn` (`#1A27318C`) have explicit hex backgrounds, so `SAVE AND QUIT` and `MAIN MENU` are unaffected. | `KitStyle.java:213-234`, `KitApp.java:528-550`, `ui_kit_styles.json:91-112,113-134,135-142,150-171` |
| 2 | `FIELD DRAWER RECIPES` cards collapse to ~9.9 px pitch instead of card height + gap; panel content does not scroll | `KitLayout.placeChildren` applies its shrink phase to all children, including children of a `scroll-area`. With 35 recipe rows in a 347.8 px viewport, every row's default `shrink=1` compresses 54.8 px cards to 9.9 px. Row child heights are then clamped to 0 by the row content box. `computeScroll` sees content ≈ viewport, so `scrollMax=0`. Separately, `KitApp.paintOffset` only handles the outer scroll-area's offset/clip and recursively paints nested `scroll-area` descendants without applying their own `scrollY` or pushing their own clip. `glScissor` Y-flip itself is correct; nested clipping is missing and clip rects are not intersected. | `KitLayout.java:14-15,50-69,302-322,358-359`, `KitApp.java:465-506`, `KitDraw.java:341-383`, `crafting.json:242-369` |
| 3 | `PERFORMANCE DIAGNOSTICS` / `MAIN MENU` pause buttons are much narrower than siblings; workspace tab closing `]` wraps to line 2 and rightmost tab reaches/clips panel edge | Pause: those two buttons carry inline `style.w/h` (260x30 and 300x34) plus class `btn`, overriding `menu-btn`'s 340x44 geometry. Tabs: the 6 F-key tabs' intrinsic width (~1028 px including gaps at 1280x720) exceeds the 957 px row, so default `shrink=1` shrinks them; `KitLayout.reflow` then calls `wrapText` on every text-bearing leaf including `tab`, wrapping at spaces and pushing `]` to line 2. If shrink is disabled, the row overflows the panel content box by ~71 px. | `pause.json:113-123,141-151`, `ui_kit_styles.json:106-107,133,295-314`, `crafting.json:82-140`, `KitLayout.java:99-106,142-179,260-322` |
| 4 | 3D paperdoll (`VANGUARD RECLAMATION RIG - LIVE FITTING`) is scrambled, fragmented, and sideways | There is no GL 3D sub-viewport path at all. `KitApp.paintPaperDoll` drives `Ui2D` (2D quads; depth and cull disabled). `PaperDollRenderer.render` draws the base rig and every armor model independently at the same `x,y,scale`, ignoring `Attach.anchorBone`. `ItemIcons.loadModel` flattens cubes from all bones without bone pivots/parent transforms, and `projectModelInto` normalizes each model to its own bounding box, so head/chest/legs/boots each fill the whole doll rect and overlap at center. Painter sorting uses only each cube's first corner, emits 3 faces per cube with no backface/depth test, and base + armor are separate cached lists. `yaw=0` and Y negation in `quad()` plus no `16 vox = 1 m` conversion produce the sideways/inverted look. | `KitApp.java:846-869`, `Main.java:2645-2651`, `PaperDollRenderer.java:51-88`, `ItemIcons.java:127-165,301-366,372-458,460-462`, `Ui2D.java:91-109,115-141,397-403` |
| 5 | Placeholder text present; `POISE` shows `0%`; pause overlay lets `THE BRAMBLE SENTINEL` boss bar bleed through | Placeholder literal is in `armor.json:1159` (and generator `make_prod_docs.py:252`). `armor.poise` is formatted with `"%.0f%%"` in `Screens.java:834`, producing `0%` when unequipped. HUD is rendered before the KitApp veil; only F3 debug and the save-status chip are gated by `KitApp.active()`. The boss bar in `Hud.java:796-844` has no such gate, and `KitApp.renderVeil` is only 62% alpha, so the bright boss bar remains visible under the pause panel. `UINavigationStack` documents L0 `HUD_SCREEN` vs L3 `SYSTEM_OVERLAY`, but the render loop does not enforce those layers. | `armor.json:806-820,1150-1167`, `Screens.java:816-845,940-954`, `Main.java:2041-2135`, `Hud.java:796-844,1186-1188`, `KitApp.java:441-452` |

---

## 2. Layout engine answer

`KitApp` / `KitLayout` do **not** use Yoga (`org.lwjgl.util.yoga`). The production UiKit layout is manual pure-Java flexbox pixel math:

- `KitLayout.java:3-17` documents the deterministic pure-Java flexbox pass (`measure`, `placeChildren`, `reflow`, `computeScroll`).
- `KitApp` constructs it at boot: `layout = new KitLayout(font, uiScale)` (`KitApp.java:242`), and calls `layout.layout(d.root, fbW, fbH)` (`KitApp.java:358-364`).
- The Yoga backend exists only in the legacy layout stack:
  - `bf/ui/layout/YogaBackend.java:6-7` imports `org.lwjgl.util.yoga.Yoga` / `YGSize` (the only Yoga imports in `src/main/java`).
  - `bf/ui/layout/FlexLayout.java:10-15` calls `YogaBackend.layout` and falls back to `layoutPure`.
  - `bf/ui/Menu.java:12,256,917,950...` uses `FlexLayout` / `FlexLayout.lineHeight`.
  - `bf/debug/HeadlessTest.java:84-86,9400-9665` tests the legacy Flex/Yoga stack.

Consequence: every layout bug above is in `KitLayout`'s manual pixel math or in the JSON documents/styles consumed by it, not in Yoga nodes.

---

## 3. Evidence and probe measurements

A headless Java probe (no source edits; compiled against current `build/classes` + `src/main/resources`) exercised `KitDocument` → `KitLayout` at `1280x720` with `uiScale = 1.054`:

- Pause scroll-area: `w=484.8`, children `menu-btn` `w=358.4,h=46.4`; `PERFORMANCE DIAGNOSTICS` `w=274.0,h=31.6`; `MAIN MENU` `w=316.2,h=35.8`; `SAVE AND QUIT` `w=358.4,h=46.4`.
- Crafting recipe list: 35 rows, `scroll-area h=347.8`, every row `h=9.9`, row pitch ~9.9 px (row y `274.0, 284.0, 293.9, ...`), `slot h=0`, child columns/text `h=0`, `scrollMax=0.0`.
- Crafting tabs: row `x=161.5 w=957.0`; final assigned tab widths `133.1, 165.6, 231.0, 149.2, 167.6, 100.5`; every F-key tab has 2 wrapped lines; rightmost `[ CHARACTER ]` ends at `x=1118.6`, essentially the panel content right edge `1118.5`.
- Scratch probe with recipe row `shrink=0`: rows restore to `h=54.8`, `scrollMax=1570.5`; with adding `gap=6` to the inner scroll-area, pitch becomes `61.1`, `scrollMax=1785.5`. However slot/columns still clamp to `h=25.3` because `row-panel` vertical padding is 14 px top + 14 px bottom around a 52 px (54.8 scaled) row with a 40 px slot — see Bug 2 secondary observation.
- Scratch probe with tab `letterSpacing=0`: all six tabs stay single-line; last tab right edge `1060.3` vs row right `1118.5` (about 58 px slack).
- Paperdoll boxmodel bboxes (voxel units, read from `src/main/resources/boxmodels/`):
  - `char_lineman`: 78 cubes, bbox `[-6.5, 0, -4.2]..[6.2, 28, 6.8]`
  - `armor_kiln_breaker_mk3_head`: 17 cubes, y `22..32`
  - `armor_kiln_breaker_mk3_chest`: 48 cubes, y `12..29`
  - `armor_kiln_breaker_mk3_legs`: 14 cubes, y `5..14`
  - `armor_kiln_breaker_mk3_boots`: 22 cubes, y `0..10`
  These pieces are authored in the same body voxel space; independent normalization is therefore wrong.

---

## 4. Detailed findings

### Bug 1 — Magenta buttons and filter pills

Why `#FF00FF` appears:

1. `KitStyle.rgba(String spec)` (`src/main/java/bf/ui/kit/KitStyle.java:213-234`) supports only:
   - `"token:<name>"` → delegates to `bf.ui.UiTheme.rgba(...)` (lines 216-223)
   - `"#RRGGBB"` (lines 228-232)
   - `"#RRGGBBAA"` (lines 224-227, 228-232)
   - Anything else, including the literal `"transparent"`, falls through to line 233:
     ```java
     return new float[]{ 1, 0, 1, 1 };
     ```
     which is opaque `#FF00FF`.
2. `menu-btn` (`src/main/resources/ui_kit_styles.json:91-112`) sets `"bg": "transparent"` at line 92. `chip` (`ui_kit_styles.json:150-171`) sets `"bg": "transparent"` at line 151.
3. `KitApp.paintElement`'s `"button"` case (`src/main/java/bf/ui/kit/KitApp.java:528-550`) computes:
   ```java
   String bg = el.pressed && s.activeBg != null ? s.activeBg
       : el.hovered && s.hoverBg != null ? s.hoverBg : s.bg;
   ...
   float[] bgc = rgba(bg);                                      // line 535
   draw.chamferRect(x, y, w, h, cham, bgc[0], bgc[1], bgc[2], bgc[3]); // line 536
   ```
   There is no `transparent` guard. By contrast, `paintContainer` checks `!"transparent".equals(s.bg)` at `KitApp.java:751`, and the `"text"` case checks it at `KitApp.java:513-520`.
4. Affected controls:
   - Pause `CONTINUE`, `SETTINGS`, `CONTROLS`, `CODEX`, `SAVE WORLD`: class `menu-btn` (`pause.json:89-111,125-139`).
   - Crafting filter pills `[ ALL ]`..`[ SPECIAL ]`: class `chip` (`crafting.json:149-205`).
   - Note: at idle, `bg` is `"transparent"` → magenta. On hover/press, `menu-btn`/`chip` define explicit `hoverBg`/`activeBg` hex values (`ui_kit_styles.json:101,104,165,168`), so those states would paint a hex fill instead — the magenta is the idle state.
5. Why the two "correct" buttons are not magenta:
   - `SAVE AND QUIT` (`pause.json:152-159`) has classes `["menu-btn", "btn-primary"]`. Classes are applied in order (`KitStyle.java:103-117`), so `btn-primary` overrides `menu-btn`'s bg with `#FFB454` (`ui_kit_styles.json:135-142`).
   - `MAIN MENU` (`pause.json:141-151`) uses class `btn`, whose bg is `#1A27318C` (`ui_kit_styles.json:113-134`), so it paints slate, not magenta.
   - The `tab` class also has `"bg": "transparent"` (`ui_kit_styles.json:295-314`), but `KitApp`'s `"tab"` painter (`KitApp.java:659-674`) uses `tok(...)` colors directly and never calls `rgba(s.bg)`, so tabs are not magenta (they are affected by Bug 3 instead).

Related latent magenta hazard: `UiTheme.rgba(String)` also returns `{1,0,1,1}` for an unknown token (`src/main/java/bf/ui/UiTheme.java:125-132`). `armor.json` references `"color": "oxidizedBrass"` at lines 397 and 590, but `oxidizedBrass` is not defined in `ui_theme.json` (only those two references exist). That is a separate missing-token sentinel case, not the cause of the reported button/pill magenta, but should be audited during Phase 2.

Recommended minimal Phase 2 change (zero-allocation):

- In `KitStyle`, add a static final zero-alpha constant (e.g. `private static final float[] CLEAR = {0F, 0F, 0F, 0F};`) and return it for `"transparent"` (and optionally `"none"`) before the hex fallback, or handle it directly in `KitApp`'s button painter.
- In `KitApp.paintElement`'s `"button"` case, mirror `paintContainer`: only resolve/draw the chamfer fill when `bg` is not `"transparent"`/`"none"`. Border/bevel/text remain. This introduces no per-frame heap allocation and preserves the magenta sentinel for genuinely invalid color specs.
- Optionally add the missing `oxidizedBrass` theme token or map it to an existing brass token in `ui_theme.json`.

---

### Bug 2 — Recipe cards collapse / overflow and nested scroll clipping

Document structure (`src/main/resources/ui_documents/prod/crafting.json`):

- Outer scroll-area: lines 241-247 (`grow:1`, `shrink:1`).
- Inside it: row (lines 248-253) → left column (`w:540`, lines 255-260) → `FIELD DRAWER RECIPES` text (262-268) → inner scroll-area (lines 269-275: `w:540`, `h:330`, `grow:1`, list binding `craft.recipes`).
- Recipe template row: lines 279-290: class `row-panel`, `w:516`, `h:52`, `alignCross:"center"`, `gap:10`.
- `row-panel` style (`ui_kit_styles.json:64-76`): `pad: [9,14]`, `gap:10`, `alignCross:"center"`.

Root cause chain:

1. `KitLayout.java:14-15` states the intended contract: "`scroll-area` children lay out at FULL content height; the host clips and offsets by scrollY (clamped to scrollMax = content - viewport)."
2. `KitLayout.placeChildren` (`KitLayout.java:260-406`) assigns child main sizes, then if `slack < 0` runs the shrink phase at lines 302-322. It applies to **every** container parent, including a parent whose type is `"scroll-area"`.
3. Recipe rows inherit default `shrink = 1` (`KitStyle.java:62`); `crafting.json:285-290` does not set `shrink:0`.
4. At 1280x720 (`uiScale=1.054`), inner scroll-area viewport height is `330 * 1.054 ≈ 347.8 px`. Each row's fixed measured height is `52 * 1.054 ≈ 54.8 px`; 35 rows produce huge negative slack. Shrink distributes the deficit proportionally, reducing every row to ≈ `347.8 / 35 ≈ 9.9 px`.
5. `KitLayout.placeChildren` row cross-axis placement clamps each child's height to the row content box (`KitLayout.java:358-359`). With row height 9.9 px and `row-panel` vertical padding 14 px × 2 (scaled ≈ 29.5 px), content height clamps to 0; the slot, columns, and text all become `h=0` in the probe. The columns' own shrink phase likewise crushes text leaves.
6. `KitLayout.computeScroll` / `contentHeight` (`KitLayout.java:50-69`) runs after placement and computes `scrollMax = max(0, contentHeight - el.h)`. Since rows were compressed to fit the viewport, content ≈ viewport and `scrollMax=0`; scrolling is impossible and rows visually stack at ~9.9 px pitch.
7. Nested scroll clip/offset defect:
   - `KitApp.paintTree` (`KitApp.java:465-483`) pushes a clip only when it is called on a `scroll-area` element, then calls `paintOffset(c, el.scrollY)` for children.
   - `KitApp.paintOffset` (`KitApp.java:486-492`) only temporarily subtracts `offY` from `el.y`, paints `el`, and recurses into all children. It never detects a descendant whose type is `"scroll-area"`, so for the crafting document it never applies the inner recipe scroll-area's own `scrollY`, never pushes the inner clip, and never paints the inner scrollbar (`paintScrollbar` only called from `paintTree`).
   - `KitDraw.pushClip` / `popClip` / `applyClip` (`KitDraw.java:341-383`) maintain a scissor stack and convert screen top-down coordinates to OpenGL bottom-left with `GL11.glScissor(x, resH - (y + h), w, h)` at line 381. That Y-flip formula is correct (`KitDraw.begin` sets `resW/resH` at lines 86-88 and passes `fbW/fbH` from `KitApp.render`). The problem is not the flip math; it is that nested scroll clips are never pushed, and `pushClip` overwrites the top scissor rect without intersecting the parent clip. If nested clipping is added, intersections must be computed so a child scroll-area cannot draw outside its parent scroll viewport.

Secondary observation from the scratch probe: disabling shrink for the recipe rows restores row height to 54.8 px and `scrollMax=1570.5`, but `slot` and child columns still clamp to 25.3 px because `row-panel` has `pad[1]=14` vertical padding on both sides of a 52 px card while the slot requests 40 px height. Also the inner `scroll-area` JSON has no `gap` property (lines 270-275), so even with full-height rows the card pitch is only row height (54.8 px); adding an inter-card gap (e.g. `gap: 6` in the inner scroll-area style, or equivalent margin) is needed to get card height + gap. Review `row-panel` padding/card sizing if the 40 px slot must render at full size.

Recommended minimal Phase 2 change (zero-allocation):

- In `KitLayout.placeChildren`'s shrink phase (lines 302-322), skip shrink for children of a `"scroll-area"` parent (or treat `"scroll-area".equals(el.type)` as non-shrinking children). Alternatively set `shrink:0` on the recipe template row, but the general layout contract says scroll-area children should always keep full content height; fixing the layout engine is safer. This is pure arithmetic, no allocations.
- In `crafting.json`, add an explicit inner scroll-area gap (e.g. `"gap": 6`) if card height + gap is required; verify `row-panel` vertical padding/card height vs 40 px slot (see secondary observation).
- In `KitApp.paintTree`/`paintOffset`, unify scroll rendering into one recursive path that, for every scroll-area at any depth, pushes that scroll-area's clip at its painted position, offsets descendants by its `scrollY` (accumulated with outer offsets), paints its scrollbar, and pops the clip. Avoid creating temporaries; pass accumulated offset as a float parameter or adjust/restore `y` as today.
- In `KitDraw.pushClip`, compute the intersection of the new rect with the current top-of-stack rect before storing it (keeping the existing preallocated `scissor[]` array); keep the existing `resH - (y + h)` conversion. Verify `resW/resH` match `fbW/fbH` at all call sites.

---

### Bug 3 — Pause button width mismatch and tab wrapping/clipping

#### 3a. Pause buttons

`src/main/resources/ui_documents/prod/pause.json`:

- `menu-btn` geometry class (`ui_kit_styles.json:91-112`): `w:340`, `h:44`, `pad:[0,0]`. At scale 1.054 this is 358.4 × 46.4 px.
- `PERFORMANCE DIAGNOSTICS` (`pause.json:113-123`) uses class `btn` plus inline `style: {"w":260,"h":30}` → probe `274.0 × 31.6` (76% of sibling width, 68% height).
- `MAIN MENU` (`pause.json:141-151`) uses class `btn` plus inline `style: {"w":300,"h":34}` → probe `316.2 × 35.8` (88% width, 77% height).
- Other Pause buttons use `menu-btn` without inline width/height and measure `358.4 × 46.4`.
- `btn` also pins `"h": 32` at `ui_kit_styles.json:133`, which reinforces the height mismatch even if inline `h` were removed.

Recommended minimal Phase 2 change: remove the per-button inline `w`/`h` overrides and give both buttons the same geometry as the `menu-btn` stack (e.g. `"w":340,"h":44` in their inline style, or a shared class/size token). Keep `btn` background if the slate appearance is intentional; do not swap their class in a way that makes them transparent/magenta. No per-frame allocation involved.

#### 3b. Workspace tab strip

Affected documents: F-key tab strip in `crafting.json:82-140`, and the same strip in `inventory.json` (~82-138), `armor.json` (~70-122), `character.json` (~70-118). Settings-family tabs in `graphics/display/audio/controls` use shorter labels (`CONTROLS`, `GRAPHICS`, ...) and fit on one line.

Cause:

1. `tab` class (`ui_kit_styles.json:295-314`) has no fixed width; `KitStyle` default for `tab` is `w=-1, h=32` (`KitStyle.java:128`). Each tab's measured width is its text width + `pad:[4,0]` horizontal padding = 4 px each side, plus `letterSpacing:1` (line 303).
2. At 1280x720 (scale 1.054), the row (`crafting.json:84-88`: `gap:2`, `dir:"row"`, `shrink:0`) is stretched to `w=957.0`. The six unshrunk tabs total about 1028.4 px including gaps — a deficit of ~71.4 px.
3. `KitLayout.placeChildren` shrink phase (`KitLayout.java:302-322`) compresses all six tabs because they default to `shrink=1` (`KitStyle.java:62`). The row's `"shrink":0` protects the row itself, not its children.
4. `KitLayout.reflow` (`KitLayout.java:74-108`) treats every text-bearing leaf except `textinput` as wrappable (lines 99-106), calling `wrapText` (`KitLayout.java:142-179`) using the tab's final shrunken width. Greedy word wrapping moves the closing `]` to a second line for every F-key tab; `F3` also wraps at `&` (`[ F3: CALIBRATION &` / `SCHEMATICS ]`).
5. Probe layout: tab lines are `[[ F1: CARGO PACK,  ]]` (Java list rendering of `["[ F1: CARGO PACK", " ]"]`), etc.; final tab widths are `133.1, 165.6, 231.0, 149.2, 167.6, 100.5`; last tab `[ CHARACTER ]` ends at `1118.6` against content right edge `1118.5` (~0.1 px overflow). If shrink is disabled to keep labels single-line, the scratch probe shows the rightmost tab ends at `1189.9`, overflowing the row/content right edge (`1118.5`) by ~71 px and the outer panel edge (~`1135.4`) by ~55 px — the clipping/edge condition. At other scales/DPI the overflow can run past the visible panel/screen.

Recommended minimal Phase 2 change:

- Remove the fit deficit in `ui_kit_styles.json`'s `tab` class, e.g. set `"letterSpacing": 0` (measured: all six tabs fit on one line with last right edge `1060.3` vs row right `1118.5`, ~58 px slack). Preserve the exact label strings `[ F1: CARGO PACK ]` etc. because `R16Checks.java:203-206` asserts `F1: CARGO PACK` / `F5: SYSTEM SETTINGS`.
- In `KitLayout.reflow`, skip wrapping for single-line control types (`tab`, `button`, and similarly `chip` if applicable) or introduce a `nowrap` style flag; control labels should not word-wrap their closing punctuation. This is a type check, no allocation. Combined with the fit fix, tabs stay single-line without shrinking below their text width. Keep an eye on localization/long labels: if a future label exceeds available width, prefer an explicit fit/scroll policy over silent word-wrap.
- Verify all workspace docs (`crafting`, `inventory`, `armor`, `character`) at all six viewport/scale fixtures and check both viewport bounds and panel content bounds (existing responsive check only rejects outside-viewport elements and exempts scroll-area descendants).

---

### Bug 4 — Paperdoll scrambled / fragmented / sideways

The requested checks for a GL 3D sub-viewport:

- **`glViewport`**: not set anywhere in the paperdoll path. `KitApp.paintPaperDoll` (`KitApp.java:846-869`) flushes `KitDraw`, calls `shared2d.begin(fbW, fbH)`, invokes `sv.designBridge().renderPaperDoll(...)`, calls `shared2d.end()`, then `draw.resumeAfterExternalDraw()`. There is no `glViewport` sub-rectangle for the `armor.dollArea` element.
- **Depth test / clear**: `Ui2D.begin` (`Ui2D.java:91-109`) explicitly disables depth test (`glDisable(2929)`) and cull face (`glDisable(2884)`), enables blend, and never clears depth or color. `Ui2D.end` (`Ui2D.java:397-403`) re-enables depth/cull for the caller. There is no depth buffer use or depth clear for the doll.
- **Matrices / projection**: no model/view/projection matrix or GL camera exists in this path. `ItemIcons.projectModelInto` (`ItemIcons.java:401-458`) performs a CPU-side axonometric projection directly to 2D quad coordinates; `Ui2D.quadRaw` (`Ui2D.java:115-141`) emits 2D screen-space vertices. `Ui2D.quad` / `ItemIcons.quad` negates Y at `ItemIcons.java:460-462`.
- **+Z forward / `16 vox = 1 m`**: no shared world/body transform or `16 vox = 1 m` scale is applied. `projectModel` calls `projectModelInto(modelKey, 0.0F, out)` (`ItemIcons.java:372-375`), i.e. `yaw=0`, and normalizes raw voxel extents into the unit doll rect. The boxmodel data is authored at 16 voxels per metre in shared body coordinates (e.g. `char_lineman` torso/leg extents and armor bboxes above, y 0..28 vox ≈ 0..1.75 m).
- **`DesignBridge.Model`**: `PaperDollRenderer.java:17-18` claims the GL path reuses the `MobRenderer` model pipeline, but `PaperDollRenderer.render` actually calls `ItemIcons.drawModelFlat` for each model. `DesignBridge.Model` (`DesignBridge.java:2149-2162`) carries `cuboids`, `bones`, `boneOrder`, sockets, clips; this path does not use that rig data. `ItemIcons.loadModel` (`ItemIcons.java:301-366`) reads `boxmodels/<key>.json` or resource directly and flattens all `bones[].cubes[]` (lines 330-353), ignoring bone `parent`/`pivot` transforms and rotations, and `loadModel` works on its own `Cube` list rather than the `DesignBridge.Model` rig.

Actual defects causing the visual result:

1. **Armor is drawn at the same transform as the base rig, ignoring anchors.** `PaperDollRenderer.render` (`PaperDollRenderer.java:73-88`) draws `BASE_RIG` (`char_lineman`) at `(x,y,scale)`, then loops over `attachmentsFor(eq).values()` and calls `ItemIcons.drawModelFlat(Ui2D, x, y, scale, model)` with the exact same rectangle for every piece. `Attach.anchorBone` (`PaperDollRenderer.java:41-49,52-68`) is never read. `head`/`chest`/`legs`/`boots` all share the full doll rect.
2. **Per-model bounding-box normalization destroys shared body alignment.** `projectModelInto` (`ItemIcons.java:406-421`) computes min/max over only the current model's cubes and normalizes `norm = 1 / max(projW, projH)`, centering each model at its own center (`cx, cy, cz`). Thus the head model (y 22..32) and boots model (y 0..10) are each scaled/centered to fill the whole doll rect and paint on top of each other in the middle. This is the primary "scrambled / fragmented" cause.
3. **Bone hierarchy and rig transforms are discarded.** Flattening cubes from all bones without applying parent pivots/rotations (`loadModel` lines 330-353) cannot represent articulated rig bones (e.g. `char_lineman` 26 bones; armor head `crucible_cowl` parented to `head_anchor`, chest `torso_anchor`, legs `pelvis_anchor`, boots `feet_anchor`). The correct path is to draw the `DesignBridge.Model` bones/cuboids with the shared rig transform.
4. **Broken painter ordering and overdraw.** `projectModelInto` sorts cubes by `sortKey = (dx*cos - dz*sin) + (dx*sin + dz*cos) + c.y0` using the cube's first corner `(x0,z0,y0)` (`ItemIcons.java:429-435`), not the rotated cube center/depth. Each cube emits top, left, and right faces unconditionally (`lines 454-456`) with no backface culling and no depth test. Even worse, `modelGeometry` (`ItemIcons.java:156-164`) caches each model's list separately keyed by `"M:"+key`; `PaperDollRenderer.render` draws the whole base model list then each armor list separately, so depth ordering across base + armor is fixed by draw order, not depth. This produces fragmented faces and wrong overlap.
5. **Projection/axis problems.** `projectModel` always uses `yawDeg = 0.0F` (`ItemIcons.java:372-375`), the projection uses raw x/z with the fixed isometric formula, and `quad()` negates screen Y (`-var0[1]+0.5F`, line 461). Combined with per-model centering/draw order, the silhouette reads sideways/inverted; no +Z-forward convention or 16 vox = 1 m scale is applied.
6. **No depth test/clear** (as above), so faces cannot occlude correctly even if ordering were improved.

Recommended Phase 2 direction:

- **Primary (matches the paperdoll contract): implement a real 3D sub-viewport render path.** In `KitApp.paintPaperDoll` (after `draw.flush()`):
  - compute the element rect in framebuffer pixels and call `glViewport` for the doll sub-rect (with `glScissor` to the same rect/clamped element bounds);
  - enable depth test, clear depth (`glClear(GL_DEPTH_BUFFER_BIT)`) inside the scissored viewport, enable/disable cull deliberately;
  - render `char_lineman` + equipped armor via the real `DesignBridge` rig/model renderer with a shared model/view/projection matrix using **+Z forward** and **16 vox = 1 m**, honoring bone parent/pivot transforms and `SLOT_ANCHORS` (`attachmentsFor`), with depth testing so base and armor occlude correctly;
  - restore viewport, scissor, blend/depth/cull state, VAO, active texture and program; keep `KitDraw.resumeAfterExternalDraw()` for 2D UI batch restoration. `KitDraw` already flushes around the external pass (`KitApp.java:854-861`).
  - Avoid per-frame heap allocations: `PaperDollRenderer.render` currently calls `attachmentsFor(eq)`, which allocates a `HashMap` + `Attach` objects every frame (`PaperDollRenderer.java:52-68,80`). Replace with cached attachment state updated on equipment change or iterate the 4 equipment slots directly with no temporary collections; reuse scratch matrices/vectors and model buffers.
- **Minimal stopgap if 3D rendering cannot be done in Phase 2:** render all parts in one combined pass using shared body voxel space: combine base + attached armor cuboids (using `DesignBridge.Model` or applying bone pivots), compute one global bbox/center/normalization (or use 16 vox = 1 m), apply anchors/rig transforms, use one consistent projection/camera orientation (+Z forward), depth-sort by cube center or cull/draw only front-facing faces, and draw the combined list in one pass (cache combined geometry keyed by equipped set so warm frames allocate nothing). This will fix alignment/overlap but still does not satisfy the "real 3D sub-viewport" contract as well as the GL path.

Existing test coverage note: `HeadlessTest.java:14084-14113` only verifies model resolution/attachment count and rig bounding extents (`char_lineman` vs armor chest band), not the rendered paperdoll. `R16Checks.java:198-199` only checks that `armor.json` contains the `paperdoll` element and `armor.dollArea` id.

---

### Bug 5 — Placeholder text, POISE format, pause overlay HUD bleed

#### 5a. Placeholder text

- `src/main/resources/ui_documents/prod/armor.json:1157-1167` contains the text node:
  ```json
  "text": "MODULAR VS MK-LADDER RULING PENDING - DISPLAY ONLY",
  "classes": ["small"],
  "style": { "fontSize": 9, "align": "center" }
  ```
  It sits after a divider (`armor.json:1150-1155`) at the end of the SUIT column.
- Generator source: `scripts/r14/make_prod_docs.py:252-253` emits the same literal (inside `armor` generation around lines 215-257).
- Related leftover to decide separately: `armor.json:1107` has the socket tooltip `"WEAPON LOADOUT SOCKET - CANON DECISION PENDING (TRACK F)"`, generated at `scripts/r14/make_prod_docs.py:210`; `Screens.java:865-866` also has a comment about the open modular-vs-Mk canon ruling. `docs/DESIGN.md` §13 lists exposed placeholder text as a shipping error.
- Fix: remove the text node from `armor.json` (and optionally the now-unneeded trailing divider if no content follows) and update `scripts/r14/make_prod_docs.py` so regeneration does not reintroduce it. If the socket tooltip is considered the same kind of placeholder, remove/reword it as part of the same cleanup; the user explicitly requested the `"MODULAR VS MK-LADDER RULING PENDING - DISPLAY ONLY"` line.

#### 5b. `POISE` display

- `armor.json:806-820`: label `"[ POISE ]"` (line 807) and value text bound to `"armor.poise"` (lines 818-820).
- `src/main/java/bf/ui/prod/Screens.java:834`:
  ```java
  setIfChanged("armor.poise", String.format(Locale.ROOT, "%.0f%%", eq.poiseResist() * 100));
  ```
  With no armor equipped, `eq.poiseResist()` is 0.0 (`Equipment.java:131-147`), so it formats `"0%"`. The stat is labeled `[ POISE ]`, not a percent stat; the `%` is wrong.
- The comparison row `POISE` binds `armor.cmpPoise` (`armor.json:538-568`) and is also formatted with a trailing `%` in `Screens.java:953-954`:
  ```java
  cmpDelta(Math.round((cand != null ? cand.poiseResist : 0) * 100),
      Math.round((worn != null ? worn.poiseResist : 0) * 100), false) + "%"
  ```
- For reference, the Character screen's `char.poise` is already a flat integer with no `%`: `Screens.java:994` uses `String.format(Locale.ROOT, "%.0f", p.poise)` (`armor.json`/`character.json:243` bind `char.poise`), and the codex uses `e.poise` (`Screens.java:1131`).
- Fix: render the armor screen's `armor.poise` as a flat integer with no `%`, e.g. `String.format(Locale.ROOT, "%.0f", eq.poiseResist() * 100)` → `"0"` when unequipped. For visual consistency also drop the `+ "%"` suffix from `armor.cmpPoise` (or format both through a shared helper). This runs in `bindArmor` (update path), not the render loop; formatting change only.

#### 5c. Pause overlay / HUD boss bar bleed

- `Main.java` render order:
  - `if (state.hudOn)` begins at `Main.java:2041`.
  - `hud.render(...)` is called at `Main.java:2083-2103`, passing `state.debug && !bf.ui.kit.KitApp.active()` for the F3 profiler flag (line 2091), but no KitApp-active gate for the rest of the HUD.
  - Later, `KitApp.update(...)` (`Main.java:2111`), the safe-transition GC check (`2112-2119`), then:
    ```java
    if (bf.ui.kit.KitApp.active()) {
        bf.ui.kit.KitApp.renderVeil(); // Main.java:2127
        bf.ui.kit.KitApp.render();     // Main.java:2128
    }
    ```
- `Hud.render` draws the world boss bar at `Hud.java:796-844` whenever `var17 != null && !var17.dead && bossHudGate(var3, var17)`. The `BRAMBLE_SENTINEL` name mapping is at line 809; panel/title/stat bars at lines 815-820. There is no `KitApp.active()` check here.
- `Hud.java` does gate the top-right save status chip with `!bf.ui.kit.KitApp.active()` at lines 1186-1188, and the F3 profiler is gated in `Main.java:2091` and `ProfilerOverlay.java:61`. The boss bar is missing equivalent handling.
- `KitApp.renderVeil` (`KitApp.java:441-452`) draws only:
  ```java
  shared2d.rect(0.0F, 0.0F, fbW, fbH, tint[0], tint[1], tint[2], 0.62F);
  ```
  `veilTint` is `#06090C` (`ui_theme.json` `kitChrome.veilTint`). A 62% dark veil leaves ~38% of the already bright boss bar panel/text (`panelTac(..., 0.72F)` and white title at `Hud.java:815-816`) visible; it reads as the HUD bleeding through the pause modal.
- Layer model: `UINavigationStack.java:6-17,38-43` documents L0 `HUD_SCREEN` (non-modal) and L3 `SYSTEM_OVERLAY` (pause + settings, world paused) / L4 `SYSTEM_MODAL` (strict focus trap, dimmed backdrop), but `Main`, `KitApp`, and `Hud` do not use `UINavigationStack` for render gating. Effectively HUD_SCREEN (L0) and the Pause overlay (L3) both paint, with only a 62% translucent veil between them.

Recommended minimal Phase 2 change (zero-allocation):

- Choose one clear occlusion policy and implement it as a cheap boolean check:
  - **Minimal target fix:** suppress the boss bar while a KitApp overlay is active by adding `&& !bf.ui.kit.KitApp.active()` to the boss-bar condition at `Hud.java:796` (same pattern already used for the save chip at `Hud.java:1188`). This removes the `THE BRAMBLE SENTINEL` bleed with no allocation.
  - **Layer-correct fix:** add a zero-allocation `KitApp.isSystemOverlay()`/`overlayLayer()` check based on `KitApp.current()` (pause/settings/confirm etc. map to L3/L4; workspace L2 may keep its own policy), and in `Main.java` skip or heavily dim `hud.render(...)` when a SYSTEM_OVERLAY/SYSTEM_MODAL screen owns the stage. If the world must remain visible behind pause (R13 "world stays visible" law), keep the world render but suppress HUD_SCREEN/boss bar; alternatively raise the pause veil to an effectively opaque/darker backdrop for L3/L4 rather than 0.62 alpha.
- Ensure the overlay screen itself (KitApp panel) is painted after the veil as it is today; no new per-frame objects or strings should be introduced by the gate.

---

## 5. Proposed Phase 2 patch set (summary)

All Phase 2 edits must preserve zero per-frame heap allocation in render methods (`KitApp.render`, `paintElement`, `paintTree`, `paintOffset`, `PaperDollRenderer.render`, `Hud` gating, `KitDraw` clip methods). Layout (`KitLayout.layout`) runs from `KitApp.update` while a screen is open, so its arithmetic changes should also avoid allocations.

1. **Magenta controls**
   - `src/main/java/bf/ui/kit/KitStyle.java`: add `"transparent"` (and optionally `"none"`) handling in `rgba()`, returning a static shared transparent `float[]` (zero allocations).
   - `src/main/java/bf/ui/kit/KitApp.java`: in `case "button"` (around lines 528-550), guard background fill for `"transparent"`/`"none"` like `paintContainer` (line 751) or `text` (line 516); keep border/bevel/text.
   - Auditing: resolve missing `oxidizedBrass` token references (`armor.json:397,590`) or add token.

2. **Recipe scroll layout + clipping**
   - `src/main/java/bf/ui/kit/KitLayout.java`: skip shrink for children whose parent type is `"scroll-area"` in the shrink loops (lines 302-322). Verify `computeScroll` produces `scrollMax > 0`.
   - `src/main/resources/ui_documents/prod/crafting.json`: add explicit gap on inner recipe scroll-area (and review `row-panel` vertical padding vs 40 px slot/card height).
   - `src/main/java/bf/ui/kit/KitApp.java`: make `paintTree`/`paintOffset` handle nested `scroll-area`s with their own clip, `scrollY`, and scrollbar; keep zero allocations.
   - `src/main/java/bf/ui/kit/KitDraw.java`: intersect new clip rect with current top-of-stack clip in `pushClip`; keep `glScissor(x, resH - (y + h), w, h)` flip.

3. **Pause buttons + tabs**
   - `src/main/resources/ui_documents/prod/pause.json`: normalize inline geometry for `PERFORMANCE DIAGNOSTICS` (lines 113-123) and `MAIN MENU` (lines 141-151) to the `menu-btn` geometry (340x44), preserving `btn` slate fill if desired.
   - `src/main/resources/ui_kit_styles.json`: reduce `tab` fit pressure, e.g. set `"letterSpacing": 0` at line 303 (measured to make all six tabs fit single-line with slack).
   - `src/main/java/bf/ui/kit/KitLayout.java`: skip `wrapText` for `tab`/`button` control leaves (or add a `nowrap` flag) so closing `]` never wraps; verify workspace docs across all viewport fixtures.

4. **Paperdoll**
   - Primary: implement real 3D sub-viewport/depth/matrix path in `KitApp.paintPaperDoll` + `PaperDollRenderer`/`ItemIcons` using `DesignBridge.Model` rig/bones/anchors, +Z forward, 16 vox = 1 m, depth clear/test and state restore; cache attachments/geometry to avoid per-frame allocations (`attachmentsFor` currently allocates per call).
   - Stopgap: combine base + equipped armor in shared body space with single global normalization, correct anchor/bone transforms, center-depth painter sorting/culling, and cached combined geometry.

5. **Placeholder / POISE / HUD overlay**
   - `src/main/resources/ui_documents/prod/armor.json`: remove text node at lines 1157-1167 (and update `scripts/r14/make_prod_docs.py:252-253`); decide on related socket tooltip at line 1107 / script line 210.
   - `src/main/java/bf/ui/prod/Screens.java`: change `armor.poise` formatting at line 834 from `"%.0f%%"` to flat integer `"%.0f"` (and drop `%` on `armor.cmpPoise` lines 953-954 for consistency).
   - `src/main/java/bf/gfx/Hud.java`: gate boss bar (line 796) and/or HUD render with `!bf.ui.kit.KitApp.active()` or layer-aware `KitApp` overlay check; optionally make L3/L4 veil dark/opaque enough to occlude HUD_SCREEN; no allocations.

---

## 6. Verification plan

After Phase 2 edits:

1. Compile changed Java sources into `build/classes` (or run the project's compile task) and ensure `src/main/resources` is ahead of stale `build/resources/main` when running manually.
2. Run the headless battery from the repository root:

   ```bash
   java -cp "build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':')" bf.debug.HeadlessTest
   ```

   Require zero failures (the current harness prints per-check pass/fail and a final total).
3. Re-run the UI layout probe at 1280x720 (and the responsive fixtures) and verify:
   - pause `PERFORMANCE DIAGNOSTICS` and `MAIN MENU` widths equal sibling `menu-btn` widths;
   - all six F-key tabs have one line each and fit within row/panel content bounds;
   - 35 recipe rows keep ~54.8 px height, `scrollMax > 0`, and inner scroll clip/offset applies;
   - `armor.poise` reads `0` (without `%`), and the placeholder literal is gone from `armor.json`;
   - boss bar is absent or fully occluded under the pause overlay.
4. Existing regression coverage worth knowing:
   - `R16Checks.java:189-206` parses all prod docs, checks `armor.json` contains `"paperdoll"`/`"armor.dollArea"`, and checks the exact tab label strings; do not remove those strings.
   - `R16Checks.java:371-439` runs responsive layout fixtures but only flags elements outside the viewport and exempts scroll-area descendants; it does not catch panel-internal overflow or wrapped control labels, so verify those visually/with the probe.
   - `HeadlessTest.java:14084-14113` checks paperdoll model resolution and rig extents, not rendered pixels.
