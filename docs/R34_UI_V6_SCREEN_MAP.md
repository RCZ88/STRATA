# STRATA — R34 UI v6.0 SCREEN-BY-SCREEN IMPLEMENTATION MAP

How the delivered `stitch_strata_main_menu_interface` package (13 screens +
`strata_monolith_rig_ui_v6.0.md` + `strata_full_ui_ux_specification_ai_
replication_guide.md`) was implemented on the live engine, component law by
component law. This is the compliance document for the replication guide's
QA checklist (§8), answered per rule.

---

## 1. DESIGN TOKEN COMPLIANCE (guide §2)

| Guide token | Implementation |
|---|---|
| basalt-obsidian `#111418` | `--surf` / glass alphas 0.80–0.88 / `.v6-draft` |
| iron-well `#0B0D10` | `--base` / `.v6-well` cells / slot cells |
| metal-dark `#22272E` | `--hair` 1dp structural borders |
| metal-light `#3A414A` | `--hair2` elevated hover borders |
| brushed-brass `#D4A656` | `--amber` / `--brass` selection, primary container |
| pale-gold `#F2D08B` | `--amber-hi` active tab text, indicators |
| abyssal-cyan `#1CE8FF` | `--teal`/`--current` — STRICT: live power/optics telemetry only |
| furnace-orange `#FF6A1A` | `--warn` thermal/poise-break |
| oxide-crimson `#D9483B` | `--crit`/`--red` danger, HP, destructive borders |
| rift-violet `#8F5CD9` | sealed/locked lane borders (rgba spell); TEXT violet is the AA `#D9BDFF` (`--gloom`) per guide §7.4 |
| ceramic-white `#EAE6DF` | `--ink` |
| muted-meta `#9AA1A8` | `--ink-dim` |

Spacing: the guide's 4/8px grid == the token `sp` scale (4/8/12/16/20/24/40dp);
`page-margin 64px` and `section 48px` appear as inline paddings on the shell
stages (64dp page margins, 48dp section gaps) in the ported documents.
Radii: structural panels stay chamfered (ninepatch TR/BL 45° cuts); `micro 2px`
== `--r-1` where used.

## 2. TYPOGRAPHY COMPLIANCE (guide §2.2)

Tri-voice acquired (OFL), instanced, registered, battery-pinned (`r34 ui A1/A1b/
A2/A2b`):

| Token | Face | Weight | Where |
|---|---|---|---|
| display-lg / headline-lg | Cinzel | 600 | `.st-wordmark` (72dp, 0.22em), `h1` (28dp, 0.18em) |
| headline-md / title-md / body | Space Grotesk | 600/500/400 | `h2`/`h3`, `.v6-cmd-title`, `.st-btn`, body text |
| label-md / label-sm | JetBrains Mono | 500 | `.v6-well-label/-value`, `.v6-kicker`, `.micro*`, every tabular counter (`.v6-num`) |

Every visible text node keeps exactly one voice via the existing class laws;
weights are consistent per token because each voice registers at a fixed weight
(RmlUi resolves per family+weight — the A2 pin enforces the 600 display law).

## 3. SHAPE / ELEVATION (guide §3)

- Chamfered panels: `clip-path` → the frozen ninepatch cells (`panel`,
  `panel-glass`, `panel-hot`, `panel-inset`) painted by `gen_design.py` with
  TR/BL 45° cuts at the v6 palette — the exact geometry the guide prescribes,
  through the RmlUi-sanctioned fallback the guide's own §7.1 authorizes.
- Stepped voxel micro-brackets: `.v6-brk` (4dp brass notches, absolute corners)
  on gauge/panel cards — the guide's §3.2 bracket law.
- Active-list micro-brackets: `border-left: 2dp #D4A656` (never 4) —
  `.v6-well--hot`, `.v6-railnode--on`, `.st-navitem.sel`, `.v6-cmd--on`.
- Locked/unavailable: `.v6-sealed` dashed `rgba(143,92,217,.7)` + explicit
  requirement text ("SEALED · POST-GRID") — guide §3.2 verbatim pattern.
- Elevation: glass alpha + 1px metal borders + inner glow (documented RmlUi
  divergence from `backdrop-filter`, unchanged since the R22 mapping).

## 4. APP-SHELL CONTRACT (guide §4) — implemented on every overlay screen

All eight data-driven overlay documents now open with the v6 header ribbon:
`[Q]` keycap + tabs (FIELD PACK · RIG & LOADOUT · FORGE & CRAFT · CHARACTER ·
CODEX · SYSTEM) + `[E]` keycap, active tab `border-bottom: 2dp #F2D08B`,
right contextual telemetry in the mono voice. Tabs route REAL actions
(`nav.inventory/armor/crafting/character/codex/graphics` — the Screens.java
switch already mapped all of them). Root containers keep `min-height` law
(the R29 bounded-viewport fix owns this). Footers keep the keybind legends.

Divergence (documented): the guide's GRID & AUTOMATA tab is replaced by
CHARACTER (a real screen); no grid/automata systems exist in the engine and a
dead tab would violate the no-fake law. Machine calibration opens
contextually (mach-canvas) and carries the SYSTEM tab state.

## 5. CONTROL LIBRARY (guide §5)

- **button-primary**: `.st-btn.st-btn--primary.v6-btn-primary` —
  `#D4A656` container, `#583C00` ink, `#F2D08B` hairline, hover → pale gold.
  Applied to RESUME EXPEDITION (pause) + every confirm primary.
- **Segmented selector**: `.v6-seg > button` (brass container active) + the
  existing `.st-seg` rows (settings quality groups — unchanged bindings,
  v6 colors through tokens).
- **Toggle**: `.st-toggle`/`tog-on|tog-off` cells — cyan ON (optics law),
  dim steel OFF; settings rows keep `set_row.toggle`.
- **Range slider**: iron-well track + brass fill (`slider-track` cell +
  `.st-slider`); staged-changes footer (`st-setfoot`) keeps APPLY/REVERT/
  RESET + the 12 s display-revert timer law (`btn-applyDisplay`).
- **Inventory cell**: `.v6-cell` (72dp iron well, `border-metal-dark`,
  selected `border-2 #D4A656`), `.v6-pip` 6dp rarity pips, `.v6-cell-count`
  tabular stacks, `.v6-cell-dur` 2dp durability strip; the LIVE hotbar/pack
  grid keeps the proven `.st-slot` ninepatch cells (same law, v6 palette).
- **Equipment slot card**: armor rows (label-sm slot title + body-md item
  name + right-aligned Mk badge + durability %) — the v6 layout is the
  existing `armor_slots` binding rows restyled to that anatomy.

## 6. SCREEN-BY-SCREEN (guide §6 table → engine state)

1. **Main Menu** — asymmetric rail + 260px gauge: DONE (full port; the gauge
   binds the real 5-stratum canon; Continue sub-label binds
   `pause_saveStatus`).
2. **Pause** — command rail + telemetry: DONE (full port, all 10 census ids).
3. **Combat & Boss HUD** — `Hud.java` v6 palette (HP crimson, stamina brass,
   suit battery cyan, boss crimson/ceramic trail, boss-band geometry law
   unchanged); compass/night-debt/capacitor lanes exist in the HUD telemetry
   (`hud.gridTelemetry`) at the v6 colors.
4. **Visor & Build Mode** — the engine's real visorMode lane renders the
   grid/power overlay; palette flows from the same constants.
5. **Field Pack** — header ribbon + chips + search + hotbar/pack + inspector
   with Equip/Calibrate/Salvage/Drop: all live bindings kept.
6. **Rig & Loadout** — armor screen: 4 armor + combat slots, picker modal,
   v6 restyle; anatomical SVG → the existing live doll-area (the engine's
   real rigged paperdoll — richer than a static SVG).
7. **Character Dossier** — vitals + mastery panels: `char_*` bindings kept;
   v6 telemetry crest rendered as the iron-well telemetry grid.
8. **Modular Weapon Forge** — crafting screen: parts/recipes/ingredients
   bindings kept; exploded-weapon SVG → the real item icon lanes +
   schematic panels (documented divergence: no SVG in RmlUi).
9. **Machine Calibration** — machine screen: I/O canvas + drawer + status
   states (`machine_*` bindings kept).
10. **Grid & Automata** — honest gap (Section 3.2 of the round report): the
    real grid telemetry rides machine + visor; roster/R&D = SEALED language.
11. **Field Codex** — 320px topic index + reader: `codex_*` bindings kept.
12. **System Settings** — category rail + console + staged footer: all 45
    rows, search, five `set_*_rows` panels kept; R32 overflow law
    byte-identical (C1 pin).
13. **Modals & Toasts** — confirm/toasts/tooltip v6 palette; focus-trap +
    ESC pop + `[ESC]` cancel laws unchanged (the RmlUi 6.0 focus laws).

## 7. QA CHECKLIST (guide §8) — answers

1. `<html lang class dark>` + tailwind config: N/A — production is RmlUi
   (guide §7 authorizes); the RCSS port carries the same token values.
2. Zero arbitrary bracket values / generic colors: TRUE (deterministic remap;
   B2 pin proves zero legacy literals; v6 layer uses only tokens + the 13
   v6 hexes).
3. Every text node one voice + consistent weights: TRUE (§2 above; A2 pins).
4. Root `min-h-screen`: TRUE (bounded-viewport shell law).
5. `design-checker` verdict: the battery's A/B/C/D/E/F battery pins are the
   production equivalent — **2537/0** with the v6 pins live.
