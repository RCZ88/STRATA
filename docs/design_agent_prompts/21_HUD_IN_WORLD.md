# 21 — HUD & IN-WORLD INSTRUMENTS (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, `03_MAIN_MENU` / `04_PAUSE` for world-backdrop treatment, and `20_MODALS_TOASTS_TOOLTIPS.md` for shared toast/tooltip rules. Use the in-game world as the real backdrop.
> **Output folder:** `design/rmlui/18_hud/`

---

## 1. Scope & mission

Redesign the **Layer-0 (L0) in-game HUD** that overlays live voxel gameplay: hotbar, vitals, status instrumentation, light-law badge, compass, quest tracker, save indicator, interaction prompts, boss HUD, shape-form strip, radio subtitles, water/O2 cluster, directional damage, alerts/banners and accessibility modes.

This is the player's cockpit for an entire survival-engineering campaign. It must be **legible in motion over a noisy voxel world**, feel like a field-survey instrument panel strapped to a ruined solarpunk rig, keep every numeric read honest, and remain **non-interactive L0**: zero focus stealing, zero input consumption, zero per-frame heap allocation (the existing A7 ring/dirty-mask architecture). It must look like a shipped game HUD, not debug text with a background.

---

## 2. Real repo sources & authoritative HUD inventory

Inspect carefully before designing:
- `src/main/java/bf/gfx/Hud.java` — legacy HUD layout, hotbar law, vitals, compass, prompts, boss bar, banners, shape strip, radio subtitles, rewind bar, hotbar icons/counts/durability/enhancement, legacy panels.
- `src/main/java/bf/Main.java` — how every field is populated (`state.toast`, `saveStatusLine()`, `machineAimName`, `machineStatus`, `aimEntityName`, `aimModelName`, `hudA7` snapshot publish, boss gate).
- `src/main/java/bf/ui/a7/HudA7Controller.java` — L0 water/law/status/damage geometry and colors.
- `src/main/java/bf/ui/a7/HudStatusGlyphs.java`, `HudAccessibility.java`, `HudImmersionState.java`, `HudSnapshot.java`, `HudCommandRing.java` — exact status shapes, accessibility flags, immersion timings, snapshot fields, ring primitives/layers.
- `src/main/java/bf/ui/FieldNotifySnapshot.java`, `DoubleBufferedSnapshot.java`, `ActionGlyphRegistry.java` — HUD dirty fields, snapshot fields, KBM/gamepad glyph registry.
- `src/main/resources/barks.json` (24 real radio barks, e.g. `KAELEN VOSS`), `src/main/resources/guide.json` light-law/night-debt rules, `src/main/resources/ui_theme.json`, `src/main/resources/fonts/` (mono/tabular face for fixed-advance digits).
- Reference prompts `20` (toasts/tooltips) and `15` (Codex/copy tone).

### 2.1 L0 contract & visibility rules (hard constraints)

- Layer stack is L0 HUD / L1 radial / L2 workspace / L3 overlay / L4 modal. `HudA7Controller.wantsFocus()` is always **false**, `consumesInput(activeTopLayer)` is always **false**, input resolves to the active top layer unchanged. Nothing in this design may add clickable/focusable HUD controls or consume keys/clicks (no mouse-over hotbar editing, no clickable quest tracker).
- **Zero per-frame allocation** in the command-ring path; 64-bit dirty masks skip redraw when nothing changed; tabular digits emitted via fixed-advance cells (no `String.format` in the draw path). Any RML-based implementation must preserve this budget: update bindings in place, avoid DOM rebuilds/relayout per frame, keep gauge geometry in GL/custom decorators or prebuilt elements.
- **Overlay occlusion:** the boss banner and save-status chip explicitly hide while a production `KitApp` screen is active (`!KitApp.active()`); the production UI draws its own dim veil over remaining HUD. F3/F4 profiler states own the top-right/top-left corner and suppress the save chip / collide-avoid as in legacy. State the complete visibility matrix in NOTES.
- The legacy `GameState.toast` single-line top-center message is 2.6 s; production `KitApp.notify` bottom-right stack is 4 s (see prompt 20). Coordinate the top-center orchestration stack below.

### 2.2 Element inventory (what actually exists in code)

| Zone | Element | Real source / data | Notes / known collisions to resolve |
|---|---|---|---|
| Center | Crosshair (legacy minimal; redesign as instrument reticle) | gameplay aim | Keep subtle; never obscure target; precision mode optional if real state exists |
| Center | Interaction prompt | `machineAimName` → `[E] OPEN <machine>  -  RIGHT-CLICK TO OPERATE` (via `ui.keyPrompt`); `aimModelName` boxmodel/flora key below; `aimEntityName` overrides machine prompt (`NPC displayName`, `PROP - note`, or `<KIND> - <modelKey>  HP n/m` e.g. `KILN WARDEN - ...  HP 260/260`) | `keyPromptY = H/2 + 30*max(1,H/720)`; entity outranks block prompt; target model name offset +14*scale; gamepad glyph swap from `ActionGlyphRegistry` (`ACT_INTERACT`: `E` / `pad:south`, etc.) |
| Center / crosshair-side | Machine status code icon + label at H/2 − 13*scale to the right (x=W/2+26*scale) | `machineStatus`: `CLOG`→`OUTPUT FULL` (square-in-frame), `BROWNOUT`→`LOW VOLTAGE` (2-peak waveform), `MISSING_INPUT`→`FEED EMPTY` (4 corner brackets), `OVERHEAT`→`OVERHEAT` (8-ray red sunburst), `OK`→`CLICK TO OPERATE` (amber cross/square), empty = hidden | labels beyond prompt summary verified in `Hud.java:1272–1318`; pair icon + text always |
| Bottom center | Hotbar (9 slots) | `Hud.hotbarLayout(W,H)`: `slot = 30*max(1,H/540)`; `slotMax = (W*0.96 − 28)/9`; if `slot > slotMax` then `slot = max(16, slotMax)`; `barW = slot*9+16`; `x = W/2 − barW/2`; `y = H − slot − 8`. At 1920×1080: slot 60, bar 556, x 682, y 1012. | 9 slots, selection highlight, item icon (block/tool/armor via `ItemIcons`), enhancement `+N` top-right, stack count bottom-right, durability bar bottom (red/orange fill based ratio), 2 px gap; above bar: selected item name fades in/out over ~1.6 s (`EMPTY HAND` or item name) at `y − 14*scale` |
| Bottom left | Vitals panel | `VITALS` HP (`n/20`, trailing white damage lag + red low-HP under 6), `STAMINA`, `POISE` (+ `STAGGERED` label when staggered), conditional `O2 BREATH` (shown when `headUnder() || air < 200`, red < 30%, `DROWNING` at 0), `RIG CHARGE` (+ `HEALING` while channeling), 3 heal-charge pips, `DIMMED`, `GUARD`, capacitor element name (colored by element), `ARC xN`, `SUIT LUX / GLOOM` bar at bottom | Legacy geometry: width `168*scale`, height `106*scale`, x=10, y=`H − hotbarSlot − 18 − height`, dims stamina/poise/rig labels to 0.3 alpha after 4 s at full; compass not here; DESIGN MUST RESOLVE OVERLAP with A7 status glyphs anchored at (0.055, 0.88) |
| Bottom left (A7) | Status glyph strip | 6 canon statuses (bitmask): WET teardrop, BURNING 3-tongue flame, SHOCKED Z-bolt, STAGGERED split-bracket fracture, GLOOMED barred visor frame, DIMMED half-filled sun ring + 4 rays | anchors `STATUS_START_X=0.055`, `STATUS_Y=0.88`, `STATUS_SIZE=0.026`, `STATUS_STEP_X=0.036`; shape-first, colors passed through CVD/greyscale remapper; note `Main.java` currently populates only `STATUS_DIMMED` on the live player — design all 6 canon shapes but **flag in NOTES that the live mask only emits DIMMED today** and full mask is future wiring via `HudSnapshot.statusMask` |
| Top center | Compass tape | `drawCompass`: width `300*max(1,H/620)`, height 18, y=8; heading from player yaw; ticks every 15°, cardinal labels N/E/S/W at 0/90/180/270, center amber tick; marker for boss (`BOSS` when difficulty < 2 and not stealthy-boss) or nearest undefeated arena (`FORGE` / `HALL`); label `<LABEL> <n>M <^|v|->` below tape; marker clamps at ±60° with double-dot cue when outside view | A7 Light Law badge at (0.50, 0.055) sits just below; legacy top notice at y=20 overlaps legacy compass → redesign into a disciplined **top-center stack** (see §3) |
| Top center | A7 Light Law badge | `LIGHT_BADGE_CX=0.50`, `LIGHT_BADGE_CY=0.055`: `lightLevel >= 12` luminous diamond + `LIT>=12` (lumen white), `<= 7` shrouded square + ring + `GLOOM<=7` (gloom violet + titanium rim), mid ring + `LUX`; when Gloomed and `gloomStripProgress01 > 0`, 2.0 s strip progress arc (radius 0.020, stroke 0.003) around badge | Real rule from `guide.json`: stand in light 12+ for 2 s to strip Gloomed; `HudSystem` snapshot has `lightLevel`, `gloomStripProgress01` |
| Top center | HUD toast (`state.toast`) | `GameState.toast` string shown 2.6 s at y=20, centered | Legacy notice collides with compass/light badge/tide banner; design unified top-center regulator in §3 |
| Top center | Night-debt gloom tide banner | When `nightDebt.tidePhase > 0`: hazard stripe strip 440*scale wide ×10*scale at y=40*scale; telegraph text `NIGHT DEBT TIER <n> - A GLOOM TIDE GATHERS (<n> S) - LIGHT YOUR GRID`; active text `GLOOM TIDE - TIER <n> (<n> S) - STAND IN LIGHT 12+`; hazard amber, pulse `0.75+0.25*sin(6t)` | Persistent during telegraph/tide; must not collide with Light Law badge or toasts; design priority stack |
| Top center / upper | Boss victory banner | When `victoryUntil > now`: `BOSS NEUTRALIZED` + `STRATA CORE ACQUIRED`, 480*scale ×46 panel at y=78, 1.2 s fade | Event overlay; hide/queue sensibly with tide banner/boss bar |
| Lower center | Boss HUD | Appears when boss alive, `bossHudGate` (distance ≤ 96 m × `worldScale()`), and `!KitApp.active()`. Name map: `VALKOR`→`VALKOR, THE COLD FORGE`, `IRON_COLOSSUS`→`IRON COLOSSUS`, `KILN_WARDEN`→`THE KILN WARDEN`, `VALKOR_IRON_COLOSSUS`→`VALKOR, THE IRON COLOSSUS`, `OPHIR_LEVIATHAN`→`OPHIR, THE ABYSSAL LEVIATHAN`, `SOLIS_ZERO`→`SOLIS ZERO, THE BROKEN RELAY`, `BRAMBLE_SENTINEL`→`THE BRAMBLE SENTINEL`, `FURNACE_FOREMAN_K9`→`FURNACE FOREMAN K9`, `BATHYSPHERE_WARDEN`→`THE BATHYSPHERE WARDEN`, `TWIN_RELAY_WARDEN`→`THE TWIN RELAY WARDENS`. Main HP bar (46% viewW, height 7), poise bar (height 4, steel), locator pill 128*scale ×26 below with pulsing amber bearing triangle + `BOSS <n>M <^|v|->  [BEHIND YOU]`; elevation `^` if dy>2, `v` if dy<−2, `-`; `BEHIND YOU` when |relative bearing|>100° | Positioned at `hotbarY − 30*max(1,H/620)`; must clear hotbar, shape strips, radio barks; pulse 0.72+0.28*sin(4.2t) |
| Bottom center above hotbar | Shape-form strip | Shown when `heldShapeForm != 0`. 12 forms in code labels `CUBE / SLAB / PLATE / STAIR / SLOPE / CORNER / CHAM / COL / GIRDER / ARCH / CHAN / TRIM` (full names: CUBE, HALF SLAB, QUARTER PLATE, STAIR, SLOPE 45, SLOPE CORNER, CHAMFER, COLUMN, GIRDER, CORBEL ARCH, CHANNEL, TRIM EDGE). Panel 15 px tall at `hotbarY − 34*max(1,H/540)`, selected item teal; legend above at −16*scale: `FORM: <name>  ·  ORIENT <n>  ·  HEIGHT +<0.25 steps>  ·  V CYCLES · R ROTATES · Y/T HEIGHT · X/ESC EXIT`; lock warning hazard stripe + `formLockWarn` near bottom for `formLockWarnTicks` | Uses live key names? currently literal V/R/Y/T/X/ESC — consider showing real glyphs from `Keybinds` where available, mark if proposed; don't overlap radio subtitles (legacy places barks above hotbar too — design explicit queue/stack) |
| Bottom center | Radio / barks subtitles | `Barks.poll(now)` → line shown 2.2 + 0.22 s per word; format `[RADIO] <SPEAKER>: <text>` (speaker in amber first line; wraps at 62% screen width; panel 64% width × dynamic height at `hotbarY − 34*scale − panelH`); real lines from `barks.json`, e.g. `KAELEN VOSS: Up, Vanguard. Rig's alive. Ship isn't. Find me power.` | 24 barks; radio flag currently always true for `Barks.Line`. Speaker styling should make subtitles scannable over bright sky/snow |
| Bottom center | Chronoshard rewind bar | While `rewinding`: 40% viewW ×6 bar at `hotbarY − 30*scale`, orange fill × `rewindFrac`, label `CHRONOSHARD REWIND` above | Event-driven; queue/position with boss/shape strips |
| Bottom center edge | A7 pressure label (collision) | `HudCommandRing.LABEL_BARO` = `PRESS>20m`, currently emitted at normalized (0.50, 0.945) | This sits on the hotbar at 16:9. Design resolution required: keep pressure vignette + corner ticks, move/label pressure status so it never overlaps hotbar/selected-item label (recommend integrate with water depth/O2 cluster or above hotbar; document any controller coordinate change) |
| Top right | Save-status chip | `saveStatusLine()`: `SAVING...`, `AUTOSAVE <n>s - JUST SAVED`, `AUTOSAVE <n>s - SAVED <n>s AGO`, `AUTOSAVE OFF - NOT SAVED YET`, `AUTOSAVE OFF - SAVED <n>s AGO`; empty when save unavailable | Quiet top-right text at y=8; hidden while F3/F4 profiler active or `KitApp.active()`; must not collide with stratum badge (legacy stratum badge at y=22) |
| Top right | Stratum badge | `world.gen.stratumBadgeAt(x,z)` string (e.g. stratum name) | Legacy panel top-right at y=22; design right-side column with save chip + stratum + quest tracker + visor strip |
| Top right | Quest tracker | `Quests`: collapsed (`J`) `QUEST (J): <title>` one line; expanded `QUEST: <title>` + goal + progress; panel width measured from content +20, height 18 collapsed / 40 expanded at x = W − width − 10, y=40 | `J` toggles collapse (real keybind); quest text real from game; must reflow at 1280×720 |
| Top right below | Visor status | `visorMode == 1`: `VISOR: CURRENT` amber (pulse 0.75+0.25*sin(4.6t)) + `gridTelemetry` lines below (electrical + night debt + territory telemetry); `visorMode == 2`: `VISOR: STRUCTURAL STRESS` green (pulse 4.0t); visor corner brackets in all visor modes | Anchored right at y=88; right-side stack must absorb these without colliding with quest tracker or boss HUD |
| Bottom right / water | A7 Water Instrument Cluster (visible when submerged or helmet equipped) | O2 270° dial: center (0.87,0.82), radius 0.072, track steel 0.70α, sweep −135°→+135°, bands: >50% nominal teal stroke 0.0060, 25–50% caution amber 0.0075, 10–25% critical orange 0.0090, ≤10% urgent red 0.0110 (exact `o2BandColor`/`o2BandStroke` thresholds: ≤0.10 red, ≤0.25 orange, ≤0.50 amber, else teal); ticks at 50/25/10%; `O2` label at cy−0.026; tabular `N.Ns` right-aligned at cx+0.036, cy−0.002 (cellW 0.011, cellH 0.022); Depth at right edge 0.905, cy 0.835, label above (`DEPTH`), value below (`N.Nm`, tabular), amber when > 20 m; Current compass at (0.76,0.84) radius 0.032, `CURR` label, needle+arrowhead from camera-relative `waterVx/Vz`, center dot when still | plus pressure vignette >20 m: cool steel/violet bezel + corner ticks + `PRESS>20m` (see collision note) |
| Whole screen | A7 Immersion & damage overlays | Directional damage arcs (max 16, 400 ms linear decay, ring radius 0.24 around center, arc sweep 0.62 rad, stroke 0.008+0.008·intensity, urgent red × intensity, camera-basis forward/right), surface ripple (450 ms, center ring from r 0.08→0.52), lens droplets (exactly 600 ms after surfacing, 10 deterministic positions/radii, alpha ×0.85), breath fog vignette (active when submerged+draining+O2≤50%, cadence tied to drain 0.5–4×, wave alpha 0.18–0.60 urgency), exhalation bubbles (max 16, 3-bubble burst deterministic), low-HP heartbeat vignette (≤30% HP, 72–160 BPM lub-dub, urgent red alpha) | Safety: NO flashing >3 Hz; pressure is cool steel/violet, not red; directional damage never suppressed by reduceMotion (only optional toggle flag) |
| Bottom center | Legacy in-world panels (coordinate, don't duplicate) | `latheOpen` arc-calibration lathe overlay, `machineOpen` legacy machine panel, `renderControls` Field Guide panel, rewind bar | Production RmlUi screens supersede lathe/machine panels and codex guide (prompts 13/15/16–19). Keep HUD clear of them and document the transition; don't design duplicate skins for superseded panels |
| Debug (out of scope / hide rules) | F3 compact readout, F4 profiler, damage numbers / name tags (GL world-space) | debug | Do not redesign F3/F4, but document HUD corner manager when they are visible (save chip/stratum collision avoidance) |

### 2.3 Accessibility flags (from `HudAccessibility`, exactly 13)

`FLAG_WATER_O2_ARC`, `FLAG_WATER_DEPTH`, `FLAG_WATER_CURRENT_COMPASS`, `FLAG_WATER_PRESSURE_VIGNETTE`, `FLAG_DIRECTIONAL_DAMAGE`, `FLAG_SURFACE_RIPPLE`, `FLAG_SURFACE_AUDIO_DUCK`, `FLAG_BREATH_FOG`, `FLAG_EXHALATION_BUBBLES`, `FLAG_LENS_DROPLETS`, `FLAG_HEARTBEAT_VIGNETTE`, `FLAG_STATUS_GLYPHS`, `FLAG_LIGHT_LAW_INDICATOR`. `reduceMotion` zeroes ALL ambient/immersion motion while preserving directional damage; CVD modes `NONE / PROTAN / DEUTAN / TRITAN` remap colors via engine hook; `greyscalePreview` collapses luminance; colors remapped before draw. Design states/labels for each and verify shape distinction under greyscale.

### 2.4 Real snapshot fields to bind/document

- `FieldNotifySnapshot` layer-0 fields: `F_HP`, `F_STAMINA`, `F_O2`, `F_WATER_DRAG`, `F_STATUSES`, `F_WEATHER`, `F_DAY_TICK`, `F_NIGHT_DEBT`, `F_ARMOR`, `F_POISE`, `F_HOTBAR`, `F_CROSSHAIR`, `F_WORLD_PROMPT`, `F_ENEMY_PLATES`, `F_F3_DEBUG`.
- `DoubleBufferedSnapshot`: HP/max, stamina/max, rigO2, water drag, underwater drag, undertow, weather/intensity, dayTick, timeFrozen, timeScale, nightDebtStage, armor, poise/max, 6 statuses.
- A7 `HudSnapshot`: head/feet submerged, helmet equipped, water tier, traversal caps mask, O2 units/max/seconds/drain, depth, current vector/speed, helmet stress cue, FP/TP camera basis, player world position, HP/max, statusMask, lightLevel, gloomStripProgress01, activeTopLayer, frameDtMs.
- `ActionGlyphRegistry` glyphs: `ACT_INTERACT E` / `pad:south`, `ACT_INTERACT_HOLD HOLD E` / `pad:south-hold`, `ACT_QUICK_STACK SHIFT+E` / `pad:south+shoulder-r`, `ACT_VISOR V` / `pad:dpad-up`, `ACT_RADIAL_WEAPONS HOLD Q` / `pad:shoulder-l`, `ACT_RADIAL_CAPACITOR HOLD R` / `pad:shoulder-r`, `ACT_INVENTORY I` / `pad:west`, `ACT_PAUSE ESC` / `pad:menu`, `ACT_SPRINT SHIFT`, `ACT_JUMP SPACE`, `ACT_PHOTO_MODE F1`.
- Colors (A7 LUT): nominal teal `#66F0FF`, caution amber `#FFB830`, critical orange `#FF6A1A`, urgent red `#E63946`, steel `#3A3F45`, titanium `#C9D1D9`, brass `#C79A4B`, lumen white `#FFD9A0`, gloom violet `#6A249E`, pressure bezel `#2B3440`, breath fog `#D9E6EE`, droplet `#9EE8F5`.

---

## 3. Design direction: the cockpit as a living survey instrument

Think **field survey rig bolted over a ruined world**: hairline brass frames and dark glass plates at the edges, data in crisp tabular mono, icons that read as physical instrument markings. The world remains 85–90% of the screen; HUD plates are compact, anchor to edges/corners, use restrained translucency plus dark scrim so they survive bright sky and snow, and never float huge panels over the center.

**Composition rules**
1. **Central sight line stays clean.** Crosshair center and the cone around it (target prompt, machine status, world labels) obey a strict safe corridor; no persistent panels inside the central 46% width × 60% height except transient prompts/banners.
2. **Top-center regulator:** the pixel budget at the top center is contested by compass, Light Law badge, HUD toasts, tide banner, victory banner and (below) boss bar on the lower half. Define a single **top-center stack** with explicit vertical slots and priority: persistent Light Law badge at (0.50, 0.055) with compass tape integrated into the top rail or directly above it; transient tide banner in its own reserved band below the badge (with hazard stripes as a feature, not noise); HUD toast below that with max 2 lines; victory/boss events never overlapping. Document exact y-offsets at 1080p and scaling rules; if legacy constants must shift slightly to avoid collisions, record the new offsets and required changes in NOTES. Do not let legacy y=20 notice collide with the compass.
3. **Bottom HUD choreography:** hotbar center; selected item name / shape strip / form legend / channel bars / radio subtitles / boss locator each need a slot above the hotbar, priority-ordered. Define the stack order and nudging rules (e.g., boss bar occupies the lowest slot just above hotbar when active; radio subtitles lift above shape strip; shape strip lifts above boss bar when both would collide; one active radio line at a time). Illustrate in a layout diagram screenshot/annotation.
4. **Left-bottom vitals & status:** redesign vitals as a compact instrument plate; place status glyph strip so it does not collide with vitals despite both being bottom-left. Keep the A7 status anchors meaningful (or document a deliberate coordinated shift for both legacy vitals and A7 status row — recommend redesigning vitals to sit above `STATUS_Y` with its baseline above the glyph row and hotbar clearance). Vital bars must be distinguishable under stress (HP white/red trail, stamina/poise/rig/O2/lux distinct icon+label pairs, never color-only).
5. **Right column:** save chip (resolution-quiet, ink-muted, top-most, hides under profiler/menus), stratum badge, quest tracker (collapsed/expanded), visor status + telemetry stack cleanly with defined gaps; content-heavy telemetry wraps/ellipsizes without colliding with boss HUD; on ultrawide it stays pinned to a safe right margin rather than stretching.
6. **Water cluster:** O2 dial is the primary instrument at bottom-right (largest arc, tabular seconds, threshold ticks, increasing stroke/urgency color bands); depth is secondary tabular below/right; current compass is compact; pressure bezel is an edge frame, not a flash. Preserve A7 anchor coordinates unless a documented collision fix is needed (e.g. pressure label). Helmet/submerged states should feel like a diving instrument suite, not a generic radial widget.
7. **World-integrated honesty:** every value must come from the real fields listed above. Render sample states clearly labeled in NOTES (e.g. `HP 14/20`, `STAMINA 72`, `POISE 88`, `RIG CHARGE 6/8`, `O2 8.4s`, `DEPTH 23.6m`, boss `THE KILN WARDEN HP 184/260 POISE 42/100`, `BOSS 37M ^`, `AUTOSAVE 120s - SAVED 43s AGO`). No invented cooldowns or fake gauges.

---

## 4. Required states & screenshots

At minimum produce real rendered states for:
- **Default exploration (day):** world backdrop, crosshair, hotbar populated (`Brass-Arc Seam Pick` selected `+2`, `Hewn Rod x12`, `Foundry Coke x8`, `Crushed Ferric Ore x16`, `Archive Tablet`, maybe `Hearth Tonic x2` with durability/count examples), vitals full, status none, quest tracker expanded, stratum badge, save chip `AUTOSAVE 120s - JUST SAVED`, Light Law badge `LIT>=12`, compass heading e.g. `E` with arena marker `FORGE 84M ^`, selected-item name fading.
- **Combat / boss:** boss HUD (e.g. `THE KILN WARDEN`, HP + poise, locator `BOSS 37M ^`), low HP (`6/20`), heartbeat vignette, damage arc(s) in 2 directions, status glyphs active (showcase all 6 in a gallery; in-scene show `BURNING` + `SHOCKED` or realistic subset per canon; disclose live-mask note), `GUARD`, `STAGGERED`, radio bark subtitle (`[RADIO] KAELEN VOSS: ...`), quest tracker expanded.
- **Underwater / diving:** submerged tinted world, O2 dial at e.g. 8.4 s (critical orange band) and a variant at ≤10% (urgent red with thicker stroke), depth `23.6m` amber, current compass needle, pressure bezel + corner ticks, breath fog, bubbles, lens-droplet surfacing state, hotbar/vitals still legible, status glyph `WET`.
- **Gloom tide / night:** dark night world with local light, Light Law badge `GLOOM<=7` and mid `LUX` variant, tide telegraph banner (`NIGHT DEBT TIER 2 - A GLOOM TIDE GATHERS (38 S) - LIGHT YOUR GRID`) and active tide banner (`GLOOM TIDE - TIER 2 (24 S) - STAND IN LIGHT 12+`), `GLOOMED` status + strip progress arc on `LIT>=12` badge, HUD toast (`STRUCTURAL STRAIN DETECTED - ...`), status glyphs.
- **Machine interaction:** aiming at machine `FLUID PUMP REFINERY` with `[E] OPEN FLUID PUMP REFINERY - RIGHT-CLICK TO OPERATE`, and a gallery showing all five machine status codes/labels (`OUTPUT FULL`, `LOW VOLTAGE`, `FEED EMPTY`, `OVERHEAT`, `CLICK TO OPERATE`); aimed entity label state (e.g. `KILN WARDEN - ...  HP 260/260`) and model key.
- **Shape form strip:** active form e.g. `HALF SLAB`, `ORIENT 90`, `HEIGHT +0.50`, all 12 labels visible, selected highlight, legend line, plus form-lock warning hazard variant.
- **Rewind / channel / drowning:** `CHRONOSHARD REWIND` bar; `RIG CHARGE` + `HEALING` and heal pips; `O2 BREATH` + `DROWNING`; `SUIT LUX / GLOOM` low lux.
- **Boss victory:** `BOSS NEUTRALIZED` / `STRATA CORE ACQUIRED` banner fading.
- **Accessibility variants:** reduce-motion (no ripple/breath bubbles/heartbeat pulse; directional damage still shown), greyscale status glyph readability, CVD protan/deutan/tritan comparison (remapped colors preserve shape contrast), each of 13 flags off examples (or a compact matrix), high-contrast day/snow backdrop stress test.
- **Visibility matrix shots/diagram:** HUD under production screen overlay (boss banner + save chip hidden), F3 active (save chip suppressed), collapsed quest tracker (`QUEST (J): ...`), save states (`SAVING...`, `AUTOSAVE OFF - NOT SAVED YET`, `JUST SAVED`).

**Required screenshot files:**

```text
screenshots/
  1920x1080_default_day.png
  1920x1080_combat_boss.png
  1920x1080_underwater_critical.png
  1920x1080_underwater_surfacing.png
  1920x1080_gloom_tide_telegraph.png
  1920x1080_gloom_tide_active.png
  1920x1080_machine_interaction.png
  1920x1080_shape_form_strip.png
  1920x1080_radio_subtitle.png
  1920x1080_boss_victory.png
  1920x1080_rewind_channel.png
  1920x1080_reduce_motion.png
  1920x1080_cvd_greyscale_gallery.png
  1920x1080_status_light_machine_gallery.png
  1920x1080_layout_annotated.png
  1920x1080_visibility_matrix.png
  1280x720_default_day.png
  1280x720_underwater_critical.png
  2560x1440_default_day.png
  3440x1440_default_day.png
  scale-080.png
  scale-140.png
```

---

## 5. Interaction & motion spec (must be exact)

- **No direct input.** HUD never takes focus or consumes keys/clicks; quest collapse toggling is a gameplay key (`J`) handled by game input, not HUD UI. Document how HUD reacts (collapsed state binding) without an input handler.
- **Motion durations (authoritative):** damage arcs 400 ms linear; lens droplets 600 ms; surface ripple 450 ms; audio duck 500 ms × 0.55 (single-owner handoff A2 default/A7 fallback); heartbeat 72–160 BPM lub-dub only ≤30% HP; breath fog cadence `0.33 Hz × clamp(drain/2, 0.5, 4)`; bubbles interval `clamp(1800/drainScale, 300, 2400)` ms, burst 3, max 16; O2 dial transitions live with band color/stroke change (no flash); Light Law strip arc fills over 2.0 s; tide banner pulse 0.75+0.25·sin(6t); visor chip pulse sin(4.0t / 4.6t); boss locator pulse 0.72+0.28·sin(4.2t); selected-item label visible ~1.6 s; HUD toast 2.6 s; production notifications 4 s (prompt 20); boss victory fade 1.2 s.
- **Reduced motion:** zero ambient/immersion motion outputs (ripple, fog, bubbles, droplets, heartbeat, pulses default to static/disabled), directional damage arcs remain. HUD toast/tooltip transitions become instant.
- **Photosensitivity:** no strobing; all pulses ≤ ~1 Hz or low-contrast; hazard stripes static/animated slowly only if safe (recommend static stripes with pulse ≤0.9 Hz).
- **Scale & safe areas:** hotbar law above; outer 24 px safe margin on 16:9; 21:9 pins side clusters to safe insets (left 28–40 px, right 28–40 px) rather than 0.5% corners; no element clipped at 1280×720 → 3440×1440; at 80% scale maintain minimum readable size (≥11 px effective for body/labels, numbers ≥12 px); at 140% scale verify hotbar width rule and top/bottom stack offsets do not collide.
- **Gamepad:** all interaction prompts swap to gamepad icon glyphs via `ActionGlyphRegistry` (`[pad:south] OPEN ...` style or icon chip) and the same swap applies to shape legend where key names come from keybinds (mark which are live-bound vs legacy literals). Design both KBM and gamepad prompt states.
- **Screen reader/accessibility:** HUD is non-interactive; design for scale/contrast/CVD/greyscale/reduce-motion; statuses have distinct shapes; toasts use accessible live region in RmlUi path; numeric tabular alignment.

---

## 6. Data bindings, geometry tokens & RmlUi 6 mapping (required in NOTES)

- Produce a **HUD geometry & anchor table**: normalized anchors for every A7 element (O2 dial, depth, current, light badge, status row, damage ring), pixel geometry at 1920×1080, 1280×720, 2560×1440, 3440×1440, and scale 80/100/140%; include the hotbar formula results at each resolution.
- Publish a **top-center and above-hotbar slot table** showing y-offsets and collision priority for every transient element; highlight any departure from legacy coordinates (e.g. moved `PRESS>20m` label, adjusted boss/radio/shape offsets) and the corresponding implementation change.
- Map each element to its data source: snapshot fields / bindings / draw calls. Use real names: `F_HP`, `F_STAMINA`, `F_O2`, `F_WATER_DRAG`, `F_STATUSES`, `F_NIGHT_DEBT`, `F_ARMOR`, `F_POISE`, `F_HOTBAR`, `F_CROSSHAIR`, `F_WORLD_PROMPT`, etc.; note which are already wired in `Main`/`Hud` vs which need wiring (e.g. full 6-status mask, `gloomStripProgress01` computed by gameplay).
- **RmlUi 6 reality:** the HUD is currently GL immediate/command-ring drawn with custom primitives (`Ui2D`, `HudCommandRing`), while RmlUi documents handle production screens. Decide and document the hybrid architecture: (a) GL/command-ring for gauges, arcs, immersion vignettes, water cluster, damage ring, droplets, bubbles, subtle textures; (b) optional RmlUi overlay docs for structural panels (hotbar, vitals plate, compass, quest tracker, subtitles, prompts) only if frame budget/zero-alloc law is preserved. Specify required custom decorators/shaders (arc gauges with round caps, vignette frames, hazard stripes, noise/grain, blur-free glass), and warn against CSS backdrop-filter/per-element animations that would allocate/relayout. Include RML element/class sketches, bindings or command opcodes, z-order/layer mapping, font faces + tabular digit approach, and gamepad glyph atlas entries.
- Provide an **icon/asset manifest**: crosshair, 6 status shapes (exact geometry descriptions from `HudStatusGlyphs`), light-law badge shapes (safe diamond, mid ring, gloom shroud), 5 machine-status icons, compass cardinal ticks, hotbar selection frame, vitals element glyphs (heart, stamina, poise, O2, rig, heal, lux), boss bearing arrow, warning/hazard pattern, gamepad glyphs.
- **Performance guardrails:** zero per-frame allocation; dirty-mask update on changed fields only; no relayout per frame; tabular digits scratch buffer; max draw primitive counts; reduced-motion path returns early after damage; collision manager O(1). Quantify target budget (e.g. ≤ 0.2–0.4 ms HUD CPU during movement, no GC alloc) and how the proposed visuals keep it.

---

## 7. Deliverables

```text
design/rmlui/18_hud/
  index.html                     ← interactive HUD prototype over a believable live voxel-world backdrop (real textures/assets where available; day/underwater/night toggles, HUD state switcher)
  styles.css
  app.js                         ← state presets (day/combat/underwater/gloom/shape/radio/accessibility), toggles for flags/reduce-motion/CVD/greyscale, device KBM/gamepad
  assets/
  screenshots/                   ← all files listed in §4
  NOTES.md                       ← anchors/geometry tables, slot priority, states, motion timings, bindings/snapshot fields, RmlUi/GL hybrid mapping, icon manifest, accessibility matrix, visibility matrix, proposed changes, perf budget, self-critique
```

---

## 8. Acceptance checklist

- [ ] Looks like a cohesive, premium in-game HUD designed for this world — clear hierarchy, readable over bright/dark/voxel backgrounds, zero generic dark-SaaS panels or debug-text vibe.
- [ ] Every real element in §2.2 is designed or explicitly superseded/documented (hotbar, selected name, vitals, status glyphs, Light Law badge + 2 s strip, compass + waypoint/boss marker, top toast, tide banner, boss bar/locator/victory, shape strip + legend + lock warning, radio subtitles, rewind bar, quest tracker, stratum badge, save chip, visor status/telemetry, machine prompt + 5 status codes, aimed entity/model labels, water O2/depth/current/pressure, immersion/damage overlays).
- [ ] Zero collisions across every state and resolution/scale; top-center and above-hotbar slot priority documented; A7 anchor deviations justified and listed.
- [ ] Real data/strings/constants used throughout (no lorem ipsum, no fabricated live values); sample-data disclosure and live-mask honesty (only DIMMED currently populated) in NOTES.
- [ ] L0 contract respected: no focus stealing, no input consumption, zero-allocation/dirty-mask plan, visibility rules under KitApp/profiler.
- [ ] Accessibility: 6 status shapes distinguishable in greyscale/CVD; reduce-motion zeros ambient while keeping directional damage; all 13 flags addressed; contrast verified; no >3 Hz flashing.
- [ ] Water cluster follows real A7 anchors/colors/bands/seconds format; pressure uses cool steel/violet (not red) and label collision resolved.
- [ ] Gamepad vs KBM prompt glyph states shown; 1280×720 → 3440×1440 + 80/100/140% verified with screenshots; at least two critique/fix passes after visual inspection.
- [ ] `NOTES.md` contains complete geometry, bindings/snapshot fields, RmlUi/GL mapping, assets, performance guardrails, open questions and proposed changes.
