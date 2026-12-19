# 22 — DESIGN HANDOFF & CROSS-SCREEN QC (Design Agent Prompt)

> **Prerequisites:** All prior prompts (`00`–`21`) have produced their folders under `design/rmlui/`. Run this prompt **after** the page and machine designs exist — do not use it to replace missing page work.
> **Output:** root handoff package under `design/rmlui/` (`HANDOFF.md`, `README.md`, `qc/` audit files & contact sheets). You may fix prototypes/screenshots in place where QC finds failures.

---

## 1. Mission

Act as **design QA lead + design-systems editor**. Audit the complete STRATA UI design package against the game's real code/data, fix cross-screen inconsistencies, prove coverage of every page/state/resolution, consolidate the implementation handoff, and leave a single obvious entry point (`design/rmlui/HANDOFF.md`) that the RmlUi implementation agent can follow without guessing.

No redesigning from scratch here. No "all clear" hand-waves: every claim must point to a file, screenshot, measurement, or source line. Any unfixed defect goes in `qc/OPEN_ISSUES.md` with severity, owner, and acceptance condition.

---

## 2. Inputs & expected artifact inventory

Inspect everything under `design/rmlui/` and reconcile with:
- `docs/design_agent_prompts/00`–`21` (the brief and every page prompt's deliverables/checklist).
- `src/main/resources/ui_documents/prod/*.json`, `src/main/resources/ui_screens/machine_*.ui.json`, `src/main/resources/ui_theme.json`, `src/main/resources/machines.json`, `src/main/resources/items.json`, `recipes.json`, `guide.json`, `barks.json`, `fonts/`, textures/assets.
- `src/main/java/bf/ui/prod/Screens.java`, `src/main/java/bf/ui/kit/*`, `src/main/java/bf/gfx/Hud.java`, `src/main/java/bf/ui/a7/*`, `src/main/java/bf/ui/FieldNotifySnapshot.java`, `ActionGlyphRegistry.java`, `MachineScreenLayout.java`, `bf/Main.java`.

**Required design folders (expected inventory):**

| Folder | Prompt | Must contain |
|---|---|---|
| `00_design_system/` | 01 | `tokens.css`, `components.html`, `design_system.md`, `screenshots/` |
| `01_boot/` | 02 | boot/loading prototype + screenshots + NOTES |
| `02_main_menu/` | 03 | main menu prototype + screenshots + NOTES |
| `03_pause/` | 04 | pause menu prototype + screenshots + NOTES |
| `04_settings_shell/` | 05 | settings shell + row component gallery + NOTES |
| `05_settings_graphics/` … `09_settings_simulation/` | 06–10 | each tab prototype + screenshots + NOTES |
| `10_controls/` | 11 | controls/keybinds prototype + screenshots + NOTES |
| `11_inventory/` | 12 | inventory prototype + screenshots + NOTES |
| `12_crafting/` | 13 | crafting prototype + screenshots + NOTES |
| `13_armor_character/` | 14 | armor/character prototype + screenshots + NOTES |
| `14_codex/` | 15 | codex prototype + screenshots + NOTES |
| `15_machines/_framework/` | 16 | shared framework + exemplar `fluid_pump_refinery` + screenshots + NOTES |
| `15_machines/<machine_id>/` (32) | 17–19 | one folder per machine (13 power/grid, 10 processing/thermal/fluid, 9 logistics/defense/lighting/research/tech) with required state screenshots + NOTES; group galleries `power_grid_gallery.*`, `processing_thermal_fluid_gallery.*`, `logistics_defense_research_gallery.*` and per-group matrix |
| `17_modals/` | 20 | modals/toasts/tooltips/item analysis/context menu prototype + screenshots + NOTES |
| `18_hud/` | 21 | HUD prototype + screenshots + NOTES |

Any missing folder, screenshot, or NOTES file is a **Critical** coverage defect to record (and fix if feasible). Confirm per-machine screenshot matrix includes 1920×1080 running/no-power-or-idle/warning-or-standby/key-interaction/IO-ports/hardware + 1280×720/2560×1440/3440×1440 + scale 80/140 as required by prompts 17–19.

---

## 3. QC phases & required audits

### Phase A — Coverage & completeness
- Build `qc/COVERAGE_MATRIX.md`: row per screen/folder/state/screenshot set, columns for prototype, CSS/JS, NOTES, required states, required resolutions/scales, status (PASS / FIXED / OPEN), evidence paths. Include design system, all pages, all 32 machines (list every id explicitly), group galleries, modals, HUD.
- Confirm every prompt's own acceptance checklist is addressed; copy unresolved items into OPEN_ISSUES.
- Check folder naming/number consistency and remove stray/obsolete duplicates (e.g. confirm machine galleries live under `15_machines/`, modals under `17_modals/`, HUD under `18_hud/` per prompt headers).

### Phase B — Visual consistency & art direction
- Build visual contact sheets (HTML + rendered PNG) at consistent scales: (1) `qc/contact_sheet_core.png` all non-machine screens; (2) `qc/contact_sheet_machines_power.png` 13 machines; (3) `qc/contact_sheet_machines_processing.png` 10; (4) `qc/contact_sheet_machines_logistics.png` 9; (5) `qc/contact_sheet_overlays.png` modals/toasts/tooltips/HUD states. Inspect them with vision as one system.
- Audit against `FIELD SURVEY // LIVING GRID`: cohesive tokens/typography/spacing/depth/icon family, no Inter/Roboto/Arial/system identity, no purple-gradient slop, no generic dark SaaS cards, no flat 1px boxes, no emoji/placeholder/Lorem Ipsum, no unreadable micro-text. Flag drift and fix prototypes where practical.
- Token audit (`qc/TOKEN_AUDIT.md`): map CSS custom properties back to `ui_theme.json` token names/values and design-system additions; ensure token names from `ui_theme.json` were not renamed incompatibly; list new tokens with values, purpose, and RCSS flattening guidance. Verify rarity g0–g4 and light-law colors usage consistency.
- Component reuse audit (`qc/COMPONENT_USAGE_MATRIX.md`): list each component family (buttons, chips, inputs, toggles, sliders, dropdowns, tabs, panels, keycaps, tooltips, modals, toasts, item slots, machine widgets, HUD instruments, empty/error/loading states), where used, variants, and any divergent one-off styling that should be normalized. Confirm icon set consistent and ≥ 40 icons exist with a single manifest.
- Copy audit: verify real copy/strings from repo are used verbatim unless intentionally re-authored for the redesign; note any changed wording alongside original in `qc/COPY_AUDIT.md` (or section in VISUAL_QA) so implementation agent is not surprised. Check terminology consistency (`CARGO MANIFEST`, `CALIBRATION & SCHEMATICS`, `RIG`, `CODEX`, etc.).

### Phase C — Interaction, input, states & accessibility
- `qc/STATES_INPUT_QA.md`: for every interactive screen verify default/hover/focus-visible/pressed/disabled/selected/loading/empty/error states exist (or are documented as N/A), keyboard tab/arrow/Enter/Space/Esc path works in prototype, gamepad focus parity and glyph swap shown, modal focus trap, dropdown/clipping risks, drag/drop cursor stack, scrollbars/fades.
- **Dead-control audit:** inspect every prototype button/control and list any with no real action or clearly marked proposed action. Anything unlabelled is a Critical defect; fix or mark proposed with a wiring note. Cross-check against `Screens.java` action router and `ui_documents/prod/*.json` action IDs.
- Accessibility audit (`qc/ACCESSIBILITY_QA.md`): contrast checks (body ≥ 4.5:1, large ≥ 3:1), focus visibility on dark and light/world backdrops, non-color status cues (icon/shape + text), reduced-motion variants, photosensitivity, text scaling 80/140%, +30% string-expansion test, HUD CVD/greyscale/13 flags, modal live-region notes, minimum hit targets.
- Responsive audit (`qc/RESPONSIVE_QA.md`): verify every screen has screenshots at 1280×720, 1920×1080, 2560×1440, 3440×1440 and scale 80/140%; spot-check clipping/overflow/collision across folders; for HUD verify hotbar law + anchor stack at all four resolutions; record any remaining clipping as OPEN with screenshot path.
- HUD L0 contract check: no focus/input consumption, visibility matrix under KitApp/profiler, zero-alloc/dirty-mask/performance budget documented, A7 anchors/colors/status shapes exact or deviations justified; pressure label/hotbar collision resolved; live-status-mask honesty noted.

### Phase D — Truthfulness & data/action contracts
- Build `qc/BINDINGS_ACTIONS_MATRIX.md`: master table of **real** bindings (`data-bind-*` field paths and list models), **real** actions (from `ui_documents/prod/*.json` + `Screens.java` + framework/machine binds) and **proposed** bindings/actions. Columns: id, screen(s), element/trigger, data source/field, handler/behavior, real vs proposed, notes. Verify no fake action IDs were invented and presented as shipped; verify preserved IDs (`confirm.keep`, `confirm.revert`, `confirm.yes`, `confirm.no`, `inv.*`, `craft.*`, `armor.*`, `kb.*`, `set.*`, `nav.*`, `pause.*`, `audio.*`, `gpu.restartNow`, etc.).
- `qc/TRUTHFULNESS_MATRIX.md`: per-screen & per-machine (32 rows or one consolidated machine matrix) — real behavior/numbers/strings used, pending `TODO(bible)` machines handled honestly (no invented recipes/stash/research mechanics), legacy nonsense/inherited controls removed or flagged (e.g. ore slots on lamps/turret, wrong reused screenIds, generic fluid tanks, missing `player_inventory_pane.ui.json`), sample/demo data disclosed.
- `qc/DATA_CONTRACT_CHANGES.md`: concrete list of required/new/changed bindings, actions, visibility fields, model keys and `.ui.json` changes for implementation, with proposed schema snippets. Include at minimum:
  - confirm modal mutual-exclusion fix (`isDisplay` ⇄ `isGeneric`), Esc cancellation resetting `pendingConfirm`, optional `confirm.progress01`/`confirm.tone`/`confirm.busy`; proposed `set.applyClose`/`set.discardClose` if used in reset/discard variants.
  - notification severity (`tone`/icon), dedupe/routing with legacy `state.toast`, HUD vs KitApp toast ownership.
  - tooltip keyboard-focus trigger, anchor/placement data, long-content handling.
  - proposed context-menu action IDs/gating (inventory real actions only).
  - machine framework binds / missing inventory-pane template / any per-machine proposed bindings/actions.
  - HUD proposed snapshot additions/field wiring (e.g. full 6-status mask, `gloomStripProgress01`, pressure label offset) and top-center/above-hotbar collision offsets.
  - any new `.ui.json` documents or templates to add/rename; confirm document IDs stay stable for harness (`KitApp.elementBox(doc,id)`, `clickAction`, `clickById`).
- Update `00_design_system/design_system.md` (or HANDOFF) with any new tokens/components introduced during page work so there is one source of truth.

### Phase E — RmlUi 6 & performance consolidation
- `qc/RMLUI_MAPPING.md`: consolidated implementability matrix across all screens:
  - Native RML/RCSS: layout/flex, borders/radius/gradients/box-shadow, pseudo-classes, transitions (note verified/uncertain RCSS support), text/fonts (bundled TTF families), scroll areas.
  - Custom decorators / render-interface needs: chamfers/nine-patch panels, noise/grain/hairline textures, conic/arc gauges, special icons/textures, hazard stripes, countdown rings, world modal scrim, GL-composited item/paperdoll/boxmodel preview regions (clip rect contracts), HUD command-ring primitives / vignette shader needs.
  - Unsupported CSS to avoid/fallback: `backdrop-filter` blur, SVG filters/masks, complex blend modes, CSS custom property reliance (provide flattened RCSS values or build-time token generation step), advanced ellipsis, `position: fixed` assumptions, keyframe animation limits (JS-driven or static fallback, reduced-motion).
  - Font loading plan (font family files, weights, tabular digits), icon atlas registration plan/sizes, nine-patch source manifest.
  - Data-binding strategy: RML data models/list repeaters vs static elements; update frequency/relayout budget; dirty masks for HUD; event/focus model; screen stack/z-order for modals/toasts/tooltips/context menus; screen transitions.
  - Performance guardrails/risks: per-frame relayout cost (render list rebuilds), HUD zero-alloc, texture/overdraw limits, animation loops paused when screen inactive/reduced-motion; list high-risk screens (settings shell scroll, inventory 36 slots + analysis preview, machine process canvases, HUD).
- `qc/ASSET_MANIFEST.md`: every font/icon/texture/asset used across designs with path, source (repo file or newly drawn), license/attribution, dimensions/formats, intended RmlUi registration/target path, icon IDs and usage map (ensure ≥ 40, including game item/machine/status/action glyphs). If design assets are embedded data URIs or recreations, specify extraction/export steps into `src/main/resources/` paths.

### Phase F — Fix loop & final gallery
- Classify all findings **Critical / Major / Minor**. Fix Critical and Major issues directly in the prototypes/CSS/NOTES/screenshots (re-render and re-inspect after fixes). Record residual Minor items in `OPEN_ISSUES.md` with id, severity, description, affected files, proposed resolution, acceptance check.
- Regenerate affected event contact sheets after fixes. Optionally create `design/rmlui/final_gallery.html` linking every screen/state.
- Complete final visual pass on the updated contact sheets: hierarchy, legibility, alignment, consistency, distinct machine identities, HUD readability, modal safety.

---

## 4. Required handoff package

```text
design/rmlui/
  HANDOFF.md                      ← the single entry point for the implementation agent
  README.md                       ← short map of design/rmlui/ + how to view prototypes/screenshots
  qc/
    COVERAGE_MATRIX.md
    VISUAL_QA.md                  ← findings + fixes + residual critique
    COPY_AUDIT.md
    TOKEN_AUDIT.md
    COMPONENT_USAGE_MATRIX.md
    STATES_INPUT_QA.md
    ACCESSIBILITY_QA.md
    RESPONSIVE_QA.md
    BINDINGS_ACTIONS_MATRIX.md
    TRUTHFULNESS_MATRIX.md
    DATA_CONTRACT_CHANGES.md
    RMLUI_MAPPING.md
    ASSET_MANIFEST.md
    OPEN_ISSUES.md
    CONTACT_SHEET.html
    contact_sheet_core.png
    contact_sheet_machines_power.png
    contact_sheet_machines_processing.png
    contact_sheet_machines_logistics.png
    contact_sheet_overlays.png
```

### `HANDOFF.md` required sections (in order)

1. **Cover / How to use:** what this package is, design phase vs implementation phase, ordering of files, how to open prototypes/screenshots, note that implementation prompt is `docs/RMLUI_REBUILD_PROMPT.md`.
2. **Art direction & laws:** `FIELD SURVEY // LIVING GRID`, game-UI laws, accessibility & motion laws, RmlUi reality.
3. **Design system quick reference:** token table (name → value → usage), typography scale/families (bundled paths), spacing/radius/elevation/hairlines, motion tokens, iconography rules + atlas manifest reference.
4. **Component library index:** every shared component + variants/states, with links to `00_design_system/components.html` and source prototypes.
5. **Screen-by-screen index & specs:** table linking each folder/prototype/screenshots/NOTES with a concise summary of layout intent, key measurements, primary/secondary actions, real bindings/actions, notable states, proposed changes, RmlUi risk notes. Include all 32 machines (per-machine id → identity concept → key layout/visual → real binds used → proposed binds/actions → legacy quirks resolved) and the shared machine framework.
6. **Global overlays & HUD:** modal/toast/tooltip/context-menu rules + focus/z-order; HUD L0 contract, geometry anchors, slot priority, visibility rules, accessibility.
7. **Master bindings/actions matrix:** link + summary of real vs proposed; highlight required code changes.
8. **Data contract & `.ui.json` changes:** concrete list from DATA_CONTRACT_CHANGES with snippets/IDs.
9. **RmlUi 6 implementation map:** native vs decorators/shaders/GL composites, fonts, icons, binding strategy, performance guardrails, risks.
10. **Asset manifest & export instructions:** where each asset must land in `src/main/resources/`.
11. **Implementation order & checkpoints:** recommended sequence (design system/tokens → Kit/RmlUi base components & overlays → boot/main/pause/settings → controls/inventory/crafting/armor/codex → machine framework + machines → HUD/A7 integration) with acceptance checks per phase and test hooks to preserve.
12. **QA status & open issues:** summary counts, links to QC files, explicit unresolved risks, sign-off checklist mapping every prompt acceptance checklist.

---

## 5. Acceptance checklist

- [ ] Coverage matrix proves all required folders/screens/states/screenshots/NOTES exist (all 32 machines named, plus framework, all 3 galleries; all core pages; modals; HUD; design system).
- [ ] Contact sheets rendered and visually inspected; cross-screen consistency drift fixed or logged; no banned anti-patterns remain.
- [ ] Token, component, icon (≥ 40), copy, and asset audits complete with real source paths.
- [ ] Dead-control audit has zero unlabelled dead controls; every proposed action/binding explicitly marked in NOTES and master matrix.
- [ ] Binding/action matrix distinguishes real vs proposed and verifies preserved IDs; truthfulness matrix covers pending machines and legacy quirks honestly; light/HUD live-mask caveat documented.
- [ ] Accessibility, responsive/scale, +30% string expansion, HUD L0/zero-alloc/perf guardrails verified or logged.
- [ ] RmlUi mapping, asset manifest, data-contract changes, and implementation-order guide complete in HANDOFF + qc files.
- [ ] Critical/Major issues fixed in prototypes with updated screenshots; remaining issues in `OPEN_ISSUES.md` with acceptance conditions.
- [ ] Final response reports: what was audited, what was fixed, what remains open, where the handoff lives.
