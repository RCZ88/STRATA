# STRATA — RmlUi 6 UI Design Handoff

> **This is the single entry point for the implementation agent.**
> Design phase: COMPLETE. Prototypes = source of truth. Implementation prompt: `docs/RMLUI_REBUILD_PROMPT.md`.

---

## 1. How to use this package

- **Prototypes:** open any `design/rmlui/<screen>/index.html` in Chromium. QA states via `?state=<id>` (list per NOTES.md); machine screens via `?machine=<id>`; settings tabs via `?tab=<id>`.
- **Screenshots:** every `screenshots/` folder holds 1920×1080 state shots + 1280×720 / 2560×1440 / 3440×1440 / scale-80 / scale-140.
- **Read order:** this file → `00_design_system/` (tokens + components + NOTES) → `qc/` audits → per-screen NOTES.md.
- **Design language:** `FIELD SURVEY // LIVING GRID` — ruined solarpunk industrial field instrumentation. Glass-and-ink panels over the live world, brass hairlines, machined chamfers, survey brackets, strata bands, tabular telemetry.

## 2. Art direction & laws

**Signatures (repeat everywhere):** strata-bands motif (brand divider) · hairline brass frames + corner survey brackets · chamfered TL+BR corners (10px 45°) · engraved mono micro-labels with hairline rules · segmented instrument bars (no plain progress bars) · status = LED + icon + label, never color alone · warm ink text on deep blue-black glass.

**Game-UI laws enforced:** one primary action per screen (amber); full state coverage (default/hover/focus-visible/pressed/disabled/selected/loading/empty/error); keyboard+gamepad parity (Tab/arrows/Enter/Esc; A/B/shoulders); tooltips on hover AND focus; ≥44px hit targets; honest data (never fake status); destructive actions confirm; reduced-motion variants; WCAG AA contrast.

**RmlUi reality:** designed within RCSS-implementable features; every effect beyond native RCSS is listed with its fallback (§9).

## 3. Design system quick reference

- **Tokens:** `00_design_system/tokens.css`. Surface ladder void→raise; glass ladder 0.82/0.72/0.60 alpha; amber #FFB454 primary; teal #39D3C5 secondary; thermalHeat #FF6A1A; gloomViolet #6A249E; rarity g0 #8FA3AD → g4 #FFB454; ink #ECE4D3 / dim #93A6B0 / faint #5B6F7C.
- **Type:** Chakra Petch (display, 400/600/700) · Barlow (body 400/500/600) · IBM Plex Mono (telemetry 400/500/600, tabular). Ramp: display-xl 56 → h1 28 → h2 20 → h3 16 → body-l 16 → body 14 → label 13 → micro 11 (0.22em tracked caps) → mono-readout 18.
- **Spacing:** 4px base (2/4/8/12/16/20/24/32/40/48/64). Radii: 2/4/6 soft + 10px chamfer. Max radius 12. **No 16px+ bubbles.**
- **Elevation:** border brightness + glass layers + inset top bevel; occlusion shadow only (`0 8px 28px rgba(3,5,7,.55)`). **No decorative box-shadow elevation.**
- **Motion:** 90ms hover/press · 150ms tabs/selection · 220ms panels/screens · 2.4s ambient loops · ease-out cubic-bezier(0.16,1,0.3,1). Reduced-motion zeroes ambient.
- **Icons:** 90 UI icons + 36 item icons, 24px grid, 2px strokes, tintable currentColor (`assets/icons/icons.svg`, `items.svg`). Z-scale: world 0 → scrim 10 → panel 20 → sticky 30 → dropdown 40 → modal 50 → toast 60 → tooltip 70 → cursor 80.

## 4. Component library index

All in `00_design_system/strata.css` + `index.html` (live gallery with every state). Families: **panels** (6), **buttons** (8 incl. menu-list with brass rail), **navigation** (rail/segmented/chips/F-keys), **forms** (toggle/slider/dropdown/input), **rows** (settings/keybind/keycaps), **data instruments** (metric/pill/progress/heat/tank/radial/durability), **feedback** (tooltip/toasts/HUD toast/modal/scrim/empty/skeleton/scrollbar), **item slots** (rarity frames/count/durability/enhancement/drag states), **machine controls** (editable title/status/ports/hardware), **chrome** (topbar/footer/brackets/version).

## 5. Screen-by-screen index

| Screen | Folder | Summary | Key binds/actions | Notable states | Risk notes |
|---|---|---|---|---|---|
| Boot | `01_boot/` | Lower-left lockup + lower-right 6-stage rail + ruled progress instrument | `boot.*` (proposed model) | early/mid/near/slow/error/handoff | draw before first GL frame; grain/grid decorators |
| Main menu | `02_main_menu/` | Left command column over world; save card; NEW WORLD seed modal | nav.*, pause.new/savequit; proposed world.begin | no-save/hover/focus/seed-error/quit-confirm | wordmark as @2x texture; modal focus trap |
| Pause | `03_pause/` | Left instrument panel + right status card; 3 grouped action lists | nav.*, pause.* | unsaved/saving/save-error/toast/confirm | exit ≤120ms; no click-through |
| Settings shell | `04_settings_shell/` | Header+search+dirty / 6-tab rail / rows / pinned footer; staged-change model | set.apply/revert/reset, nav.* | dirty/search/empty/reset/discard | dropdown z-order in scroll; custom slider |
| Graphics | `05_settings_graphics/` | Preset hero + pipeline strip + 13 real rows | graphics.* registry IDs | custom/pom-restart/dirty | preset tables from Settings.GRAPHIC_PRESETS |
| Display | `06_settings_display/` | Current-display module + GPU four facts + candidate flow + 12s countdown | set.applyDisplay, confirm.keep/revert, gpu.restartNow | countdown/critical/restart-pending | countdown must survive mode change; segmented-bar fallback |
| Audio | `07_settings_audio/` | Field mixer hero (4 faders + meters + transport) + 5 rows | audio.test/mute, set.* | muted/test | meters: real levels or static scale |
| Camera | `08_settings_camera/` | FOV cone + tone curve diagrams + 11 rows + flash-safety callout | camera.* | fov-wide | diagram = SVG or PNG frames; <0.4ms update |
| Simulation | `09_settings_simulation/` | Chronometer dial + freeze governor + autosave ruler + 3 rows | sim.* | freeze-on/dirty | dial via transform |
| Controls | `10_controls/` | Keyboard map + 4 groups × 49 rows + capture modal + IME/gamepad cards | kb.rebind/reset/imefix | capture/conflict/summary/rebound | input routing: UI consumes all keys during capture; F10 reserved |
| Inventory | `11_inventory/` | Hotbar + 6×6 pack + analysis panel + categories/search + creative catalog | inv.* (full table in NOTES) | drag/split/creative/empty/error | drag ghost layer; tooltips clamp; 45-slot bounded updates |
| Crafting | `12_crafting/` | Recipe browser (30 real recipes) + blueprint workbench + qty + CRAFT | craft.select/make/tag.* | uncraftable/qty/crafted/none | nested scroll hit-testing |
| Rig & equipment | `13_armor_character/` | Paperdoll viewport + rig rack + telemetry + hazards + set panel + picker + character sheet | armor.* (full table in NOTES) | picker/compare/empty/character/pack-full | GL clip-rect contract for paperdoll |
| Codex | `14_codex/` | 14-topic rail + reader with header/para/keys/card/mob/gap renderers (all real content) | codex.topic | bestiary/machines/scrolled/boundary | entry-kind conditional visibility; wrap fallback |
| Machine framework | `15_machines/_framework/` | Split pane: 540px inventory pane + machine frame (header/canvas/drawer) + exemplar refinery | machine.* (full contract in NOTES) | nopower/brownout/idle/ports/hardware/title-edit | per-machine partials; port configurator = 6 buttons |
| 32 machines | `15_machines/<id>/` | Distinct process canvas per machine (26 motif compositions); honest standby states for TODO(bible) | same + per-machine proposed binds (★) | running/nopower/brownout/dropdown | legacy screenId/slot fixes in group NOTES |
| Modals/toasts/tooltips | `17_modals/` | Overlay lab: confirm family, toast stacks, tooltip variants, item analysis, proposed context menu | confirm.*, notify/toast contract | countdown-critical/severity stack/focus tooltips | confirm mutual-exclusion fix required |
| HUD | `18_hud/` | Full L0 zone layout: top-center stack, reticle, vitals+glyphs, hotbar law, right column, water cluster | snapshot fields (F_*, HudSnapshot) | day/combat/underwater/gloom/machine/shape | stays GL/command-ring; zero-alloc laws in NOTES |

## 6. Global overlays & HUD

Z-order (decided): screen < scrim < modal < toast < tooltip < context menu. Toast dedupe: KitApp active → both feeds route once into the bottom-right stack; in-world → HUD line only. Tooltips: 0.30s hover delay + keyboard focus trigger (proposed), clamp 8px, edge flip. HUD L0 contract: no focus, no input consumption, dirty-mask/zero-alloc, visibility matrix under profiler/menus.

## 7. Master bindings/actions matrix

`qc/BINDINGS_ACTIONS_MATRIX.md` (real vs proposed, every ID). Real IDs preserved verbatim: `nav.*`, `pause.*`, `set.*`, `audio.*`, `kb.*`, `inv.*`, `craft.*`, `armor.*`, `confirm.*`, `codex.topic`, `machine.*`, `gpu.restartNow`. Proposed IDs (marked ★): `world.begin`, `set.applyClose/discardClose`, `ctx.*`, machine extras — wire or reject consciously.

## 8. Data contract & .ui.json changes

`qc/DATA_CONTRACT_CHANGES.md`: confirm mutual exclusion + Esc reset; notification tone/icon/ttl + toast routing; tooltip focus trigger; settings row dirty/restart/disabledReason exposure; machine wattsLabel + inherited-slot fixes; HUD 6-status mask + gloomStripProgress01 + pressure label move; ADD `templates/player_inventory_pane.ui.json`; font bundle; icon atlas export.

## 9. RmlUi 6 implementation map

`qc/RMLUI_MAPPING.md`: native RCSS list · custom decorators (chamfer ninepatch, grain/grid/hazard tiles, strata-bands, arc gauges with segmented-bar fallback) · fonts · binding strategy (shared partials, list repeaters, class toggles, width/transform-only gauge updates) · performance guardrails. **CSS custom properties are build-time flattened** into RCSS constants from tokens.css.

## 10. Asset manifest & export

`qc/ASSET_MANIFEST.md`. Fonts: bundle the 11 TTFs (OFL). Icons: export sprites to atlas PNG @1x/@2x at 16/24/32/48 → `src/main/resources/textures/ui_atlas/`. Item icons: real `ItemIcons`/atlas at build (prototype SVGs are stand-ins with identical grammar). Backdrops: dev-only mocks; the live world renders behind.

## 11. Implementation order & checkpoints

1. **Tokens + base kit** — flatten tokens.css → RCSS; build panels/buttons/forms/rows/feedback from strata.css. *Check:* style guide renders in RmlUi.
2. **Overlay layer** — confirm/toasts/tooltips (prompt 20 docs) + focus/Esc/z-order plumbing. *Check:* countdown modal works over a live screen.
3. **Boot → main → pause.** *Check:* no first-frame flash; menu focus/keys; save-first confirms.
4. **Settings shell + 6 tabs** (registry-driven rows; display confirm flow). *Check:* staged model + apply/revert/reset parity with Screens.java.
5. **Controls** (49 rows, capture, conflicts, IME). *Check:* capture consumes keys; F10 stays free.
6. **Workspace screens** (inventory → crafting → armor → codex). *Check:* F-key strip, held stack, nested scroll hit-tests.
7. **Machine framework + exemplar refinery**, then the 32 machines (group NOTES matrices). *Check:* exemplar parity; legacy screenId fixes; pending machines honest.
8. **HUD/A7 integration** (stays GL-drawn; anchors/geometry tables in HUD NOTES). *Check:* zero-alloc profile; visibility matrix; CVD/greyscale.

## 12. QA status

13 QC documents in `qc/` (coverage, visual QA iterations, copy/token/component/state/accessibility/responsive audits, bindings matrix, truthfulness, data contract, RmlUi map, asset manifest, open issues). **8 minor issues open, 0 critical/major** (`qc/OPEN_ISSUES.md`). Every prompt acceptance checklist addressed per screen NOTES.md; all 32 machine IDs rendered with required state sets.
