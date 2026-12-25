# STRATA — UI context snapshot

Collected from the repo **without modifying game code**. This is the single
markdown file for the package; screenshots and assets sit beside it:

- `screenshots/` — 30 PNG captures, all **1920x1080** at native 1:1 framebuffer
- `items/` — copy of `src/main/resources/rmlui_prod/tex/items/` (includes
  `manifest.json` and item PNGs)
- `fonts/` — copy of `src/main/resources/fonts/` (TTFs, licences, `MANIFEST.txt`)
- `README.md` — this file

## What is and is not here

Included: all 15 main UI screens rendered through the production RmlUi host
(`pause`, `graphics`, `display`, `audio`, `camera`, `sim`, `controls`, `codex`,
`main_menu`, `confirm`, `inventory`, `crafting`, `armor`, `character`,
`machine`), an inventory tooltip state, UI-scale/settings/state variants, and
world views at 1920x1080 for the boot/bright world and S1/S2/S3/S4 strata.

**Explicitly missing:** combat screenshots (`combat` GLGate mode was not
completed in this pass), and separate captures of the overlay-only documents
`boot`, `ghost`, and `toasts` (their contracts are documented below from the
RML/model source). No game asset outside `items/` and `fonts/` was copied.

## Screenshots

| Group | Files (in `screenshots/`) |
|---|---|
| Screens | `screen_pause_1920x1080.png`, `screen_graphics_1920x1080.png`, `screen_display_1920x1080.png`, `screen_audio_1920x1080.png`, `screen_camera_1920x1080.png`, `screen_sim_1920x1080.png`, `screen_controls_1920x1080.png`, `screen_codex_1920x1080.png`, `screen_main_menu_1920x1080.png`, `screen_confirm_1920x1080.png`, `screen_inventory_1920x1080.png`, `screen_crafting_1920x1080.png`, `screen_armor_1920x1080.png`, `screen_character_1920x1080.png`, `screen_machine_1920x1080.png`, `screen_inventory_tooltip_1920x1080.png` |
| UI states | `state_pause_ui100_1920x1080.png`, `state_pause_ui200_1920x1080.png`, `state_settings_ui200_1920x1080.png`, `state_settings_scrolled_1920x1080.png`, `state_settings_search_1920x1080.png`, `state_inventory_sorted_1920x1080.png`, `state_inventory_ui200_1920x1080.png`, `state_camera_exposure_07_1920x1080.png` |
| World | `world_boot_1920x1080.png`, `world_S1_overgrown_shelf_1920x1080.png` (bright), `world_S2_ashen_foundry_1920x1080.png` (dark/ash), `world_S3_trench_air_1920x1080.png`, `world_S3_trench_dive_1920x1080.png` (dark/underwater), `world_S4_fractured_spire_1920x1080.png` (high bright spire) |

Capture source command: production `STRATA_GLGATE_MODE=rmlui
STRATA_GLGATE_PIN=1920x1080`, launched with `--win 1920x1080`; 65 GLGate checks
passed, 0 failed, 0 GL errors. World S1–S4 views come from the same run's
stage-3a stratum vantage captures.

---

# Palette

## UI palette (`src/main/resources/ui_theme.json`)

The token names are law: the theme comment says **token names never change**
(code and gate proofs reference them); changes only re-value/add tokens. The
`strata` table below is the v2 “Survey Instrument / Frontier Atlas” port.
8-digit values are CSS `#RRGGBBAA` (alpha last).

| Token | Value | Token | Value |
|---|---|---|---|
| void | `#06090C` | deep | `#0A0F14` |
| base | `#0E151B` | surf | `#131D25` |
| raise | `#1A2731` | brass | `#8A6A35` |
| brass-hi | `#C9A35A` | verdigris | `#3F7D6F` |
| amber | `#FFB454` | amber-deep | `#D9832A` |
| teal | `#39D3C5` | teal-deep | `#12857C` |
| blue | `#5AA9FF` | green | `#9FE063` |
| red | `#FF5F52` | magenta | `#E06BD8` |
| ink | `#ECE4D3` | ink-dim | `#93A6B0` |
| ink-faint | `#5B6F7C` | ghost | `#33454F` |
| hair | `#C9A35A29` | hair2 | `#C9A35A61` |
| hairT | `#39D3C533` | glass | `#0A0F14D1` |
| glass2 | `#0E151BB8` | rar0 | `#8FA3AD` |
| rar1 | `#39D3C5` | rar2 | `#5AA9FF` |
| rar3 | `#E06BD8` | rar4 | `#FFB454` |

**Locked checks** (`src/main/java/bf/debug/R16Checks.java`): the amber + teal
accent pair is locked at `#FFB454` / `#39D3C5`; the `strata` table must contain
void `#06090C`, brass `#8A6A35`, ink `#ECE4D3`, ghost `#33454F`, hair
`#C9A35A29`, rar0 `#8FA3AD`, rar4 `#FFB454`.

Other theme groups:

- **Surfaces:** layer0Base `#06090CF0`, layer1Panel `#0E151BF2`, layer2Elevated
  `#131D25FF`, layer3Slot `#0A0F14FF`, borderSubtle `#C9A35A29`, borderStrong
  `#C9A35A61`, chamfer 6 px @ 45°, rivetBrass `#C9A35A`, rivetDark `#5C4A28`,
  oxidizedBrass `#B89B5E`, bevelHi `#1A2731`, bevelLo `#06090C`, scanline
  `#FFFFFF`, slotHatch `#06090C`, slotHatchLine `#131D25`.
- **Light law / power accents:** `powerArc #FFB454`, `lumenCurrent #FFD9A0`,
  `thermalHeat #FF6A1A`, `abyssalCryo #39D3C5`, `gloomViolet #6A249E`,
  `verdigris #3F7D6F`.
- **Status:** kineticArmor `#8FA3AD`, poiseBrass `#C9A35A`, runningOk `#9FE063`,
  warnFull `#FFB454`, critJammed `#FF5F52`, textPrimary `#ECE4D3`,
  textSecondary `#93A6B0`, textMuted `#5B6F7C`. Status is always paired with
  icon + text, never colour alone.
- **Kit chrome:** focusRing `#FFB454`, toggleOn `#39D3C5`, toggleOff `#33454F`,
  optionSelectedBg `#FFB45414`, optionBg `#06090C`, optionSelectedText
  `#FFB454`, inputFocusBg `#0A0F14`, toastBg `#0E151BF0`, tooltipBg
  `#0E151BF5`, scrollTrack `#06090CCC`, scrollThumb `#C9A35A66`, veilTint
  `#06090C`, pressShade `#05070ACC`.
- **Colour-blind overrides** (protanopia/deuteranopia/tritanopia): okReplace
  `#38BDF8`, warnReplace `#FB923C`.
- **Type scale:** display 30, displaySmall 20, body 14, tabularMonoLarge 18,
  mono 13, monoSmall 11, slot 56, tank 44x168, title 24, header 18, logo 44,
  monoMicro 11, monoMicroSmall 10 (px). Metrics: scanline alpha 14 px/step
  3 px, rivet 3 px, bevel 1 px. Motion: 80–110 ms; UI ticks
  `ui_tick_soft` / `ui_valve_click`.

The production RmlUi RCSS (`rmlui_prod/strata.rcss`) uses the same palette
directly: body ink `#ECE4D3`, teal/amber micro labels, brass hairlines, and
accent gradient stops `#39D3C5 → #FFB454 → #FF5F52`.

## World palette

Fog/atmosphere from `Renderer.BIOME_FOG_PALETTE` and the surrounding source
comment (`src/main/java/bf/gfx/Renderer.java`):

| Region | Fog colour | Density multiplier |
|---|---|---|
| S1 Overgrown Shelf | `#A9C2B8` (mossy shelf haze) | 1.0 |
| S2 Ashen Foundry | `#2E2421` (ash + slag murk) | 1.6 |
| S3 Abyssal Trench air | `#46525C` (drained/above-water slate) | 2.2 |
| S3 flooded underwater | `#061626` @ region mult 2.2 | preserved branch |
| S4 Fractured Spire | `#D8E2EE` (thin high-spire air) | 0.6 |
| S5 Rift Strata | neutral (post-1.0 stock look) | 1.0 |
| Under-Shelf (`Y < 55`) | `#2A343C` damp subterranean tint; blends Y 55→47 | 1.5 |

Warm block-light tint in `shaders/chunk.frag`: `vec3(1.0, 0.70, 0.40)`,
block light scale `pow(vBlk, 1.2) * 6.0`.

## Power effects and combat effects

- **12-LUT PBR material palette** (`DesignBridge.HEX_PALETTE`), columns
  `hex / LUT material / emissive channel / anchor block`:

| Hex | Material | Emissive | Anchor |
|---|---|---|---|
| `#22252a` | soot_basalt_steel | — | soot_basalt_steel |
| `#2f3338` | titanium_silver | — | mag_rail_plate |
| `#c79a4b` | brushed_brass | — | brushed_brass |
| `#3f602f` | overgrown_moss | — | moss_block |
| `#32e6ff` | abyssal_teal | — | optic_cyan |
| `#4e7d70` | oxidized_copper | — | oxidized_copper |
| `#8c8982` | cast_concrete_brut | — | cast_concrete_brut |
| `#6b5436` | cedar_heartwood | — | buttress_cedar_log |
| `#ffb830` | hv_arc_amber | voltage | relay_pylon |
| `#ff6a1a` | thermal_slag_orange | thermal | thermal_smelter |
| `#eae6df` | lumen_white | optic | spire_ceramic |
| `#301e40` | gloom_violet | gloom | gloom_vein_stone |

- **Grid/power block glow** (`shaders/chunk.frag`): `#1E3A6E` idle →
  `#D4A33D` loaded → `#FFF2D6` saturated/overload. UI power accent is
  `powerArc #FFB454`; lumen accent `#FFD9A0`.
- **Combat element LUT** (`combat/ElementLUT.java`): telegraph (pre-hit) and
  hit colours:

| Element | Telegraph | On-hit |
|---|---|---|
| thermal | `#FF6A1A` | `#FFD34D` |
| arc | `#1CE8FF` | `#FFB03A` |
| kinetic | `#FFF6E0` | `#C9D4DE` |
| wet | `#66F0FF` | `#1ED4B8` |
| lumen | `#F4F8FF` | `#FFE9B8` |
| rift | `#9D6BFF` | `#F4F8FF` |

---

# UI contracts

Source of truth: `bf.ui.prod.Screens.java` (model writes + action router),
`bf.ui.prod.MachineScreens.java` (`machine.*`), `bf.ui.rml.RmlUi.java` (model
schema + row packing + event bridge). RML documents live in
`src/main/resources/rmlui_prod/`.

**Conventions**

- Java model paths are dotted; the native bridge/RML spell them with
  underscores (`inv.selName` → `{{inv_selName}}`; `set.graphics.rows` →
  `set_graphics_rows`).
- Row lists are packed as `ProdRow`: `s0..s5` strings, `f0..f3` doubles,
  `i0..i1` ints, plus `opts[].label` (option rows). Slots carry
  display/icon/selection data in those fields.
- RML `data-action` raw values use an underscore for the first namespace
  separator (`inv_hotbarSlot`, `pause_new`, `set_apply`,
  `set_row.toggle`, `ui_search`). `RmlUi.normalizeAction` converts the first
  `_` **before any dot** to `.`; already-dotted `nav.*` pass through
  unchanged. Native `RmlUi` intercepts `set.row.*`, `ui.search`, and
  `confirm.keep/revert` before calling `Screens.onAction`.
- `nav.*` router actions: `nav.close`, `nav.pause`, `nav.continue`,
  `nav.inventory`, `nav.crafting`, `nav.armor`, `nav.character`,
  `nav.controls`, `nav.codex`, `nav.graphics`, `nav.display`, `nav.camera`,
  `nav.audio`, `nav.sim`, `nav.mainMenu` (saves, then shows main menu; leaving
  `machine` closes the engine workspace flag).

**Per-screen model and actions**

| Screen / RML | Model fields (dotted) | Actions (normalized; RML raw is first-underscore→dot) |
|---|---|---|
| **pause** (`pause.rml`) | Text: `pause.mode`, `pause.gamepad`, `pause.version`, `pause.saveStatus` | `nav.continue`, `nav.codex`, `nav.controls`, `nav.graphics`, `nav.mainMenu`, `pause.new`, `pause.save`, `pause.quit`, `pause.diagnostics`; router also accepts every `nav.*` target above. Raw: `pause_new`, `pause_save`, `pause_quit`, `pause_diagnostics`; dotted `nav.*` unchanged. |
| **main_menu** (`main_menu.rml`) | Same bind as pause: `pause.mode`, `pause.gamepad`, `pause.version`, `pause.saveStatus` | `nav.continue`, `nav.codex`, `nav.controls`, `nav.graphics`, `pause.new`, `pause.savequit` (raw `pause_new`, `pause_savequit`) |
| **inventory** (`inventory.rml`) | Text: `inv.actionNote`, `inv.selFacts`, `inv.selTierType`, `inv.selName`, `inv.matchCount`, `inv.held`, `inv.selCat`. Num: `inv.creative`, `inv.selIcon`, `inv.selIsArmor`, `inv.canCalibrate`, `inv.canSalvage`, `inv.catEmpty`, `inv.catIs{All,Resources,Tools,Circuitry,Schematics}`, `inv.catNot{All,Resources,Tools,Circuitry,Schematics}`. Rows: `inv.hotbar` (9), `inv.pack` (36 filtered), `inv.catalog` (creative, ≤90). Search input id `search-inv` via `ui.search` → internal `invSearch`. | `inv.hotbarSlot`, `inv.packSlot` (index is filtered row index; button/mods carried), `inv.cat.all`, `inv.cat.resources`, `inv.cat.tools`, `inv.cat.circuitry`, `inv.cat.schematics`, `inv.slotCatalog`, `inv.equipHeld`, `inv.dropHeld`, `inv.calibrate`, `inv.salvage`, `inv.sort`, `inv.hk.1`…`inv.hk.9`, `inv.search` (no-op case; text path is `ui.search`), `ui.search` (raw `ui_search`). Raw underscore forms: `inv_hotbarSlot`, `inv_packSlot`, `inv_cat.*`, `inv_slotCatalog`, `inv_equipHeld`, `inv_dropHeld`, `inv_calibrate`, `inv_salvage`, `inv_sort`. |
| **crafting** (`crafting.rml`) | Text: `craft.bench`, `craft.era`, `craft.detailName`, `craft.detailDesc`, `craft.detailEra`, `craft.detailStation`, `craft.detailState`. Num: `craft.canCraft`, `craft.detailIcon`. Derived text: `craft.detailIconPath`. Rows: `craft.recipes`, `craft.ingredients`. Search id `search-craft` → `ui.search`. | `craft.select`, `craft.make`, `craft.tag.all`, `craft.tag.basics`, `craft.tag.tools`, `craft.tag.light`, `craft.tag.grid`, `craft.tag.machines`, `craft.tag.special`, `ui.search` (raw `craft_select`, `craft_make`, `craft_tag.*`, `ui_search`) |
| **armor** (`armor.rml`) | Text: `armor.held`, `armor.hp`, `armor.defense`, `armor.dr`, `armor.poise`, `armor.set`, `armor.setPieces`, `armor.hazGloom`, `armor.hazThermal`, `armor.hazPressure`, `armor.hazThinAir`, `armor.gridLoad`, `armor.cmpName`, `armor.cmpSet`, `armor.cmpMk`, `armor.cmpDef`, `armor.cmpDr`, `armor.cmpPoise`, `armor.cmpHazGloom`, `armor.cmpHazPressure`, `armor.cmpHazThermal`, `armor.cmpHazThinAir`, `armor.cmpCur`, `armor.pickerTitle`, `armor.pickerEmpty`. Num: `armor.pickerOpen`, `armor.pickerClosed`. Rows: `armor.slots`, `armor.picker` (schema also declares `armor.sockets`). | `armor.slotClick` (index 0–3), `armor.pickSelect`, `armor.equipSelected`, `armor.unequipSlot`, `armor.pickerClose`, `armor.unequip`, `armor.equipHeld`, `nav.character`, `nav.close` (raw `armor_slotClick`, `armor_pickSelect`, `armor_equipSelected`, `armor_unequipSlot`, `armor_pickerClose`, `armor_unequip`, `armor_equipHeld`) |
| **character** (`character.rml`) | Text: `char.hp`, `char.stamina`, `char.poise`, `char.dr`, `char.defense`, `char.set`, `char.mode`, `char.describe`, `char.heldName`. Rows: `char.hotbar`. | `nav.armor`, `nav.close` |
| **controls** (`controls.rml`) | Text: `kb.rebindHint`, `kb.conflicts`, `kb.gamepad`, `kb.imeGuard`. Rows: `kb.rows` (row `s0`/`s1` label/binding, `action` field read by router). | `kb.rebind`, `kb.reset`, `kb.imefix`, `nav.close` (raw `kb_rebind`, `kb_reset`, `kb_imefix`) |
| **codex** (`codex.rml`) | Text: `codex.title`. Rows: `codex.topics`, `codex.entries` (kind in `i0`: 0–5 = h/p/keys/card/mob/gap; selection `i1`). | `codex.topic` (row index), `nav.close` (raw `codex_topic`) |
| **settings tabs** — `graphics`, `display`, `audio`, `camera`, `sim` all use `settings.rml` | Text: `settings.tab`, `set.dirty`, `set.search`, `set.graphics.note`, `set.display.note`, `set.audio.note`, `set.camera.note`, `set.sim.note`; display readouts `disp.current`, `disp.phase`, `disp.gpuActive`, `disp.gpuDetected`, `disp.gpuDriver`, `disp.gpuSaved`, `disp.monitors`; audio readouts `audio.masterLive`, `audio.sfxLive`, `audio.ambientLive`, `audio.uiLive`, `audio.lastDispatch`. Num: `disp.gpuRestartPending`. Rows: `set.graphics.rows`, `set.display.rows`, `set.audio.rows`, `set.camera.rows`, `set.sim.rows`; row fields `s0..s5`, `f0..f3`, `i0/i1`, `opts[].label`; RML checks `r.s3 == BOOL/NUMBER/OPTION`, labels `r.s1/r.s2/r.s4`, option label `o.label`. Search id `search-set` → `set.search`. | `set.row.toggle`, `set.row.option`, `set.row.slider` (raw `set_row.toggle`, `set_row.option`, `set_row.slider`), `set.apply`, `set.applyDisplay`, `set.revert`, `set.reset` (raw `set_apply`, `set_applyDisplay`, `set_revert`, `set_reset`), `audio.test`, `audio.mute`, `gpu.restartNow`, `ui.search`, tab nav `nav.graphics`, `nav.display`, `nav.audio`, `nav.camera`, `nav.sim`, `nav.close` (raw `audio_test`, `audio_mute`, `gpu_restartNow`, `ui_search`) |
| **confirm** (`confirm.rml`) | Text: `confirm.title`, `confirm.body`. Num: `confirm.isGeneric`, `confirm.isDisplay`. | `confirm.keep`, `confirm.revert`, `confirm.yes`, `confirm.no` (raw `confirm_keep`, `confirm_revert`, `confirm_yes`, `confirm_no`); `confirm.keep/revert` are handled by `RmlUi` for the display-mode confirmation flow, otherwise routed to `Screens`. |
| **machine** (`machine.rml`; binds from `MachineScreens.java`) | Text: `machine.title`, `machine.key`, `machine.statusLabel`, `machine.wattsLabel`, `machine.nightDebtLabel`, `machine.recipe`, `machine.notes`, `machine.slotIn`, `machine.slotOut`, `machine.tempLabel`. Num: `machine.readOnly` (always 1 in this port), `machine.hasPower`, `machine.progress01`, `machine.gridRatio`, `machine.heat01`. Rows: `machine.metrics` (`s0` label, `s1` value). Status strings are real engine states: `UNREGISTERED`, `OVERHEAT`, `ARC OVERLOAD`, `STANDBY`, `NO POWER`, `BROWNOUT`, `RUNNING`, `IDLE`. | `nav.close` only (other cross-nav clears the workspace). |
| **boot** overlay (`boot.rml`) | Num: `boot.progress01`. Text: `boot.stage`. | *(none)* |
| **ghost** held-item overlay (`ghost.rml`) | Num: `ui.heldVisible`. Text: `ui.heldIcon`, `ui.heldName`, `ui.heldCount`. | *(none)* |
| **toasts** overlay (`toasts.rml`) | Rows: `ui.toasts` (`s0`, `s1`). | *(none)* |
| **tooltip** overlay (`tooltip.rml`) | Text: `ui.tipTitle`, `ui.tipBody`, `ui.tipTier`, `ui.tipSpec`. Num: `ui.tipVisible`, `ui.tipX`, `ui.tipY`. Written by hover expressions in the slot markup. | *(none — never intercepts input)* |

Shared model rule: screens are presentation only; `Screens` writes the shared
`KitDocument.MODEL` and `RmlUi` pushes change-detected text/num/row diffs each
frame. Display mode, resolution, monitor confirm flow has a 12-second
keep/revert window. Sliders quantize to row step; option and toggle changes
live-apply through `SettingsRegistry`; `set.apply` skips display-family rows
because that family uses the confirm transaction.

---

# Content

## Items, tools, weapons, upgrades

`src/main/resources/items.json`: **72 items** in 7 categories. Field shape:
`key, name, category, stack, paintBase, paintAccent` plus optional
`weapon`, `maxDurability`, `potion`, `relic`, `capacitor`.

- **MATERIAL (10):** Hewn Rod, Foundry Coke, Crushed Ferric Ore, Crushed Cupric
  Ore, Ferric Billet, Cupric Billet, Mag-Boots, Thermal Cell, Arc Cell, Lumen
  Cell.
- **ECO_HARVEST (28):** Grove Spore Cap, Ashen Bloom Thorn, Mosslet Shelf Cap,
  Cedar Refinery Resin, Cedar Timber, Resin Sap, Charred Heartwood, Cinder Ash,
  Biolume Fronds, Copper Fiber, Silica Needle, Optical Sap, Copper Core Fiber,
  Aether Resin, Hollow Reed Tube, Dielectric Spore Gel, Static Lichen Dust,
  Biolume Kelp Bulb, Calcified Pipe Lattice, Archive Mineral Shard, Vitrified
  Slag Shard, Abyssal Pearl, Prism Quartz Splinter, Conclave Brass Plumb,
  Acoustic Membrane, Sulfur Silicate, Deepcore Alloy Flake, Condensed Cloud
  Fiber.
- **TOOL (16):** Brass-Arc Seam Pick, Brass-Arc Trench Axe, Brass-Arc Drift
  Spade, Salvaged Seam Pick, Salvaged Trench Axe, Salvaged Drift Spade, Basalt
  Seam Pick, Basalt Trench Axe, Basalt Drift Spade, Riveted Seam Pick, Riveted
  Trench Axe, Riveted Drift Spade, Resonance Seam Pick, Resonance Trench Axe,
  Resonance Drift Spade, Reshape Chisel.
- **WEAPON (8):** Salvaged Cleaver, Forged Basalt Blade, Brass-Arc Cutter,
  Riveted Iron Falchion, Vanguard Resonance Lance, Cutter Blade, Arc Pike,
  Breaker Maul.
- **CORE (6):** STRATA Core, Warden's Lamp, Dynamo Core, Abyssal Lens,
  Resonance Keystone, Aqueduct Blueprint.
- **CONSUMABLE (3):** Lesser Strata Draught, Strata Draught, Enhanced
  Resonance Draught.
- **ARCHIVE (1):** Archive Tablet.

### Tool tiers (`Tools.java`; 21 `Def`s = 4 kinds × 5 tiers + chisel)

| Tier (UI roman) | Mining speed | Pick atk | Axe atk | Shovel atk | Sword atk | Durability |
|---|---|---|---|---|---|---|
| WOOD (I) | 2.0x | 2 | 3 | 2 | 5 | 60 |
| STONE (II) | 4.0x | 3 | 4 | 2 | 6 | 130 |
| COPPER (III) | 5.0x | 3 | 4 | 2 | 6 | 180 (copper sword 170) |
| IRON (IV) | 6.0x | 4 | 5 | 3 | 7 | 250 |
| DIAMOND (V) | 9.0x | 5 | 6 | 4 | 8 | 800 |

Reshape Chisel: CHISEL, IRON tier, speed 1.0x, attack 2, durability 240.
Swords swing at 1.0x speed; other tools get their tier speed only on matching
block categories (pick→stone/ore, axe→wood, shovel→natural).

### Weapon stats (`items.json` `weapon`) and Mk ladder

| Weapon | Damage | Poise dmg | Stamina | Reach |
|---|---|---|---|---|
| Salvaged Cleaver | 4.5 | 9 | 9 | 3.4 |
| Forged Basalt Blade | 5.5 | 11 | 10 | 3.4 |
| Brass-Arc Cutter | 6.5 | 13 | 10 | 3.5 |
| Riveted Iron Falchion | 7.5 | 15 | 11 | 3.5 |
| Vanguard Resonance Lance | 9.0 | 18 | 12 | 3.6 |
| Cutter Blade | 9.5 | 15 | 10 | 3.6 |
| Arc Pike | 10.5 | 18 | 11 | 4.2 |
| Breaker Maul | 14.0 | 30 | 14 | 3.6 |

`weapons.json` holds 10 physics-native families (one per region), each with a
projectile verb and a Mk ladder. Its header records the Mk growth ladder as:
Mk1 salvaged core → Mk2 mechanical rig (+0.15 stats) → Mk3 stratum overdrive
(+0.30) → Mk4 lathe reforge split (+0.50). Release gating: the three canon 1.0
head families (`kinetic_rim_caster` / Cutter, `seam_pinner` / Pike,
`hydraulic_anvil_clamp` / Maul) at Mk I–III are 1.0; the other seven families
and all Mk4 branches are marked post-1.0. UI `mk` is clamped to 1..3 in 1.0
(`WeaponLoadout`). The 10 family keys are `kinetic_rim_caster`, `seam_pinner`,
`induction_arc_bola`, `crucible_vacuum_forge`, `hydraulic_anvil_clamp`,
`cavitation_implosion_bell`, `ballast_winch_pendulum`, `heliostat_prism_loom`,
`harmonic_gyro_vane`, `fold_axis_singularity`.

### Lathe enhancement (`Enhancement.java`)

| Grid power | Lathe tier | Enhance cap | Pin cap |
|---|---|---|---|
| < 150 W | LOCKED | +0 | 0 |
| 150–<450 W | LOW | +8 | 0 |
| 450–<1200 W | MEDIUM | +12 | 1 |
| ≥1200 W | HIGH | +20 | 2 |

Substat slots unlock at +4, +8, +12, +16. Catalysts by current level:
`coal` <8, `ferric_billet` 8–11, `cupric_billet` 12–15, `strata_core` 16–19.
Surge constants: multiplier 2.5, duration 60 ticks.

## Armor (`armor.json`, `ArmorRegistry.java`)

**60 pieces** = 5 sets × 3 marks (Mk I–III) × 4 slots (HEAD/CHEST/LEGS/BOOTS),
and 12 pieces per set. JSON also lists 5 broken keys (below). Stats are
identical across sets per slot/mark; only the hazard tag differs.

| Set | Region tag | Hazard resist |
|---|---|---|
| vanguard_sluice | S1 Spillway Shelf | kinetic |
| kiln_breaker | S2 Ashen Foundry | thermal |
| bathysphere | S3 Abyssal Trench | pressure |
| solis_loom | S4 Cloud Spire | thin_air |
| charter_shift | General Charter | gloom |

| Slot | DR Mk I | DR Mk II | DR Mk III |
|---|---|---|---|
| HEAD | 0.052 | 0.104 | 0.156 |
| CHEST | 0.091 | 0.182 | 0.273 |
| LEGS | 0.078 | 0.156 | 0.234 |
| BOOTS | 0.039 | 0.078 | 0.117 |

Per-mark stats: Mk I poiseResist 0.05, hazardResist 0.15; Mk II 0.10 / 0.30;
Mk III 0.15 / 0.45. `ArmorRegistry` sets displayed defense = mark number (1/2/3).
**Set bonuses:** 2 pieces → `poiseResist × 1.25`; 4 pieces → `hazardImmune:
true`. `armor.json` `broken` keys: `armor_charter_shift_mk1`,
`armor_charter_shift_mk2`, `armor_charter_shift_mk1_chest_copy`,
`armor_charter_shift_mk2_head_copy`, `armor_charter_shift_mk2_chest_copy`.
Broken DesignBridge exports are hidden from registration/loot/crafting/equip.

## Recipes (`recipes.json`)

**55 recipes**, fields `out`, `count`, `desc`, `tag`, `station`, `era`, `in`
(map of input key→count). Station: 22 `workbench`, 33 `null`. Era: 16 era 2,
6 era 1, 33 `null`. Tags: `tools` 26, `basics` 8, `grid` 8, `machines` 5,
`light` 4, `special` 4.

Representative chains — basics: planks ×4 (oak/spruce/birch/acacia), sticks ×4,
workbench, glass ×2, coal ×2; light: torch ×4, lantern, floodlight_tower,
arc_brazier; grid: relay_pylon, field_tether_stake, camp_transformer_box,
capacitor_bank, dynamo_core, catenary_power_pylon, camp_sentry_turret,
oscilloscope_field_console; machines: ore_crusher, thermal_smelter,
blast_furnace, waterwheel_generator, conveyor_belt; special: mag_boots,
thermal_cell, arc_cell, lumen_cell; tools: all five tool/weapon tiers plus
Cutter Blade, Arc Pike, Breaker Maul. Crafting shows filtered recipe rows,
ingredients, detail state (`READY`, `ERA LOCKED`, `NO BENCH`), and `craft.make`
rechecks `Crafting.lockedReason`.

## Codex (`guide.json`)

**14 topics** (id, title, entry count):

| # | id | Title | Entries |
|---|---|---|---|
| 0 | start | GETTING STARTED | 12 |
| 1 | controls | CONTROLS | 12 |
| 2 | region | CURRENT REGION + STRATA | 2 |
| 3 | strata | STRATA GUIDE | 8 |
| 4 | enemies | ENEMIES + BOSSES | 15 |
| 5 | weapons | WEAPONS + ARMOR | 9 |
| 6 | machines | MACHINES + POWER | 15 |
| 7 | shapes | NON-CUBE SHAPES | 4 |
| 8 | light | LIGHT + DARK | 7 |
| 9 | gpu | GPU + RTX HELP (LINUX) | 10 |
| 10 | rtx_linux | RTX + GPU ON LINUX | 5 |
| 11 | input | INPUT HELP (LINUX) | 6 |
| 12 | templates | TEMPLATES | 3 |
| 13 | commands | COMMANDS | 3 |

Entries are single-key objects; observed kinds are `h` (heading), `p`
(paragraph), `keys` (`{label, actions}`), `card` (`{icon,title,...}`), `mob`,
and `gap`. RML maps the six kinds to `i0` 0–5.

## World topology: 5 strata and 14 sectors

`worldgen/strata_layout.json`: concentric terraced polar rings around World
Origin (0,0); S1→S5 campaign flow, ring geometry seed-independent, no seed
variation for ring radii; `ringBlend` 60. S3 trench sectors override ring
classification. Y is elevation (blocks/meters); radii in meters.

| Stratum | Name | rInner–rOuter | yMin–yMax | Campaign note |
|---|---|---|---|---|
| S1 | Overgrown Shelf | 0–900 | 60–145 | Act I start; Great Sluice Dam at r~260 θ0 in spawn view |
| S2 | Ashen Foundry Basin | 900–2100 | 35–130 | Act II; 40 m canyon drop from S1 |
| S3 | Abyssal Trench | 1200–2600 | 4–62 | Act III; below water plane Y=62; drainable via Valve-Stations |
| S4 | Fractured Spire | 2100–3200 | 150–190 | Act IV; horizon megastructure, unreachable until Act IV |
| S5 | Rift Strata | 3200–100000 | 8–190 | Act V endgame; sheared terraces/faults (Phase-B backlog) |

`worldgen/sectors.json`: 14 sectors. A position resolves by **(stratum, theta)**;
`thetaDeg` ranges are half-open `[min,max)`, the first sector of a stratum
also covers wraparound. Every sector has `waterLevelDefault: 62`.

| Sector id | Name | Stratum | θ° range | Extra |
|---|---|---|---|---|
| S1_VALLEY_DAM | Dam Valley | 1 | 0–72 | |
| S1_RELAY_NORTH | North Relay Flats | 1 | 72–144 | |
| S1_TERRACE_EAST | East Terraces | 1 | 144–216 | |
| S1_SPILLWAY_SOUTH | South Spillways | 1 | 216–288 | |
| S1_STAIR_WEST | West Stair Country | 1 | 288–360 | |
| S2_FOUNDRY_RING | Foundry Ring | 2 | 0–90 | |
| S2_KILN_BASIN | Kiln Basin | 2 | 90–180 | |
| S2_SLAG_FIELDS | Slag Fields | 2 | 180–270 | |
| S2_GARRISON_PASS | Garrison Pass | 2 | 270–360 | |
| S3_VALVE_WEST | West Valve Trench | 3 | 30–90 | `drainTarget: 28` |
| S3_VALVE_SOUTH | South Sump Trench | 3 | 210–270 | `drainTarget: 28` |
| S4_CROWN_APPROACH | Crown Approach | 4 | 0–180 | |
| S4_MIRROR_EAST | Split Mirror Hall | 4 | 180–360 | |
| S5_RIFT | Rift Strata | 5 | 0–360 | |

Runtime state lives in `WorldStateLedger` under `sector.<ID>.<field>`:
`powered`, `reclaimed`, `waterLevelOverride`, `bossDefeated`, persisted in the
same SQLite transaction as chunks.

---

# RmlUi

## Version and integration

- **RmlUi 6.0**, vendored in `native/deps/RmlUi-6.0/` (`CMakeLists.txt`
  `VERSION "6.0"`), loaded through `native/rmlui_bridge.cpp` and Java host
  `src/main/java/bf/ui/rml/RmlUi.java`.
- Documents in `src/main/resources/rmlui_prod/`: `pause`, `main_menu`,
  `settings`, `controls`, `inventory`, `crafting`, `armor`, `character`,
  `codex`, `confirm`, `machine`, `toasts`, `ghost`, `boot`, `tooltip`; shared
  kit `strata.rcss` (generated from `strata.src.rcss`, tokens flattened,
  `px→dp` converted so density scales layout).
- Native bridge uses premultiplied-alpha blending, compiled VAO/VBO/IBO
  geometry, font glyph atlas textures, scissor clipping, and a transform-stack
  shader. Its `BridgeRenderInterface` overrides: `CompileGeometry`,
  `RenderGeometry`, `ReleaseGeometry`, `SetTransform`, texture load/release,
  `EnableScissorRegion`, `SetScissorRegion` only.

## Feature support: core vs this project's bridge

RmlUi 6.0 core gained advanced effects (changelog “RmlUi 6.0”): filters with
blur, box-shadow, advanced gradients, shaders, masks, rounded-border clipping.
However, this repo's host does **not** implement the renderer hooks those
effects require. Base `Rml::RenderInterface` methods for layers, clip masks,
filters, and shaders are no-ops returning null/empty, and
`BridgeRenderInterface` does not override them.

| Feature | RmlUi 6.0 core | Production bridge in this repo |
|---|---|---|
| **box-shadow** | Parsed (`PropertyParserBoxShadow`), list of shadows with offset/blur/spread/inset; not interpolatable/animatable; rendered through layer/texture callbacks, with blur via `CompileFilter("blur")`. | Not implemented by `BridgeRenderInterface`: no `PushLayer`/`PopLayer`, `SaveLayerAsTexture`/`SaveLayerAsMaskImage`, or `CompileFilter`; base methods return empty/null. Do not rely on `box-shadow` in RmlUi documents. `strata.rcss` contains no `box-shadow` declaration (only a comment explaining it is reserved for occlusion shadow). |
| **Gradients** (linear/radial/conic + repeating, angle/direction/color stops, paint-area `border-box` etc.) | Decorator parsers registered for `<linear-gradient>`, `<repeating-linear-gradient>`, `<radial-gradient>`, `<repeating-radial-gradient>`, `<conic-gradient>`, `<repeating-conic-gradient>`; compiled as shaders via `RenderManager::CompileShader` / `RenderShader`. | No `CompileShader`/`RenderShader` override → shader compilation returns empty; gradient decorators fail to initialize and render nothing. `strata.rcss` has one `decorator: linear-gradient(90deg, #39D3C5 0%, #FFB454 55%, #FF5F52 100%)` rule (and uses ninepatch/image spritesheet decorators for panels/chamfers instead). |
| **filter** | Supported properties include `hue-rotate`, `brightness`, `contrast`, `grayscale`, `invert`, `opacity`, `saturate`, `sepia`, `blur`, `drop-shadow` (factory registrations in `Factory.cpp`). | No `CompileFilter` / layer compositing override → filters are not rendered. `strata.rcss` uses none. |
| **backdrop-filter** | Registered property (`PropertyParserFilter`, applied over content below element); requires backend layer/filter support. | Not implemented by bridge; not used in `strata.rcss`. |
| **clip-path / custom properties** | RCSS has no CSS custom properties; `var(--x)` is flattened during `strata.rcss` generation. Delivered CSS clip-path has no RCSS equivalent; converted to ninepatch sprite decorators per the design mapping. | Flattened tokens + ninepatch image spritesheet work with the bridge's texture path. RCSS uses `dp` units throughout. |
| **Other**: z-index, transform, opacity, text-transform, letter-spacing | Supported in RCSS; docs use them. | Works through bridge geometry/transform shader. RmlUi ships no user-agent stylesheet, so `strata.rcss` explicitly declares `div,p { display:block }` and base styles. |

**Practical rule for future UI:** in this snapshot the RmlUi host reliably
renders geometry, textures/spritesheets, ninepatch/image decorators, scissor
clipping, text, transforms, and opacity. Do **not** assume `box-shadow`,
native gradient decorators, CSS filters, `backdrop-filter`, or clip masks
render unless `native/rmlui_bridge.cpp` is extended to implement the matching
`Rml::RenderInterface` hooks.
