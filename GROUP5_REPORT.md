# GROUP 5 REPORT — Live-Playtest Fixes, Animated Custom Models, Finite Water, Build Ghost UX & 4-Strata Worldgen

Dec 2, 2026. The final playability group, executed after Groups 1-4 + 6's
verified gates. **Gate: 1088/1088 HeadlessTest checks green (63 new G5 checks);
GLBootTest (real OpenGL 4.5 / llvmpipe) `GL debug errors: 0, lum gate failures:
0` with the lava basin gate now testing the REAL lava; ~110 s combined live
run with 0 exceptions and live frame profiling (a Husk even killed the
player — full gameplay loop alive).**

---

## G5.1 — Settings backend/UI sync, /gamemode + /time, first-person hand, spawn eggs

1. **The settings choke point (`bf.game.GameSettings.setAndApply`)**: every
   settings widget click, every `/gamemode` and the boot restore now flow
   through ONE method that (a) mutates the live object graph, (b) persists the
   typed value into `settings.json`, (c) recomputes the panel label the same
   frame. Before G5.1 FOV / exposure / sensitivity / master volume / view
   distance / game mode / time / autosave / invert-Y / step-assist were
   SESSION-ONLY — a restart threw every "applied" setting away.
   `Settings.java` gained typed numeric persistence; `Menu` rows + `Main`
   boot-wiring route through the choke point.
   *Tests: real GAME MODE / AUTOSAVE row clicks (via the actual panel lambdas)
   flip the Host AND persist; FOV clamps; unknown keys are rejected.*
2. **`/gamemode <survival|creative|s|c|0|1>`** now ALSO persists through the
   same choke point the Settings UI uses; **`/time set|add`** accepts named
   presets AND raw ticks `0..24000` (`/time set 1740`), wakes the sky-light
   sweep under `lightLock`, and the sun/sky uniforms recompute the same frame.
   *Tests: `/gm s` resets `flying=false` exactly like the UI; tick math pinned.*
3. **First-person hand**: the depth-cleared overlay pass + dedicated
   viewmodel projection (68° / near 0.06 / far 8) was verified intact
   (`Renderer.java` viewmodel pass) — GL gate still proves `hand viewmodel
   draws: 2 in 2 frames`.
4. **Spawn eggs**: every MOB kind (16/16) + every BOSS id incl. aliases
   (10/10) carries an egg; the right-click spawn point is `hitPos + normal*0.5`
   facing the player, and the entity registers into the live MobManager.

## G5.2 — Animated custom models + scaled anchor bosses

1. **THE "frozen custom models" ROOT CAUSE WAS FOUND AND FIXED**: the three
   apex anchor bosses (Valkor Iron Colossus, Ophir, Solis Zero) had **NO
   render branch at all** — they were invisible. `MobRenderer` now carries a
   generic `BoxmodelMob` branch: every rigged entity renders with its live
   bone pose every frame, scaled by `renderScale × worldScale`.
2. **EntityAnimator upgrades** (`BoxmodelMob`):
   * PROCEDURAL STRIDE FALLBACK — models without authored walk tracks swing
     their legs + bob the body while moving (deterministic, clip-aware: an
     authored leg track always wins).
   * CLAMPED HEAD LOOK-AT — heads aim at the last-seen player position, yaw
     clamped to ±55° and pitch to ±30° relative to the body heading,
     exponentially smoothed (`MobManager` feeds the player position each tick).
   * The pose pipeline was rebuilt as `clipLive + offsets` (per-frame offsets,
     never accumulating) — the naive additive version drifted unboundedly.
   *Tests: clipless critter head turns + clamps; KilnWarden WALK leg bones
   advance across frames.*
3. **Anchor-boss worldScale** (spec targets, AABB + hitbox + render + boss-HUD
   gate all scale): Valkor Iron Colossus ~14 m, Ophir ~24 m, Solis Zero ~6.5 m.
4. **BrambleSentinel (new S1 anchor boss)**: the moss_stalker rig at the
   hydro_substation arena (~9 m), spawning SHIELDED while any of the four
   stamped BOSS TETHER pylons stands — destroy the pylons to drop the
   invulnerability. *Tests: 4 pylons → shielded + zero damage; all broken →
   shield drops + damage lands.*

## G5.3 — Build ghost UX, explicit exit, height offset, stair stitching, spacebar

1. **3D BUILD GHOST (Fortnite-style preview)**: the exact `ShapeMesher`
   geometry of the armed form + orientation + height offset renders
   translucent at the aimed cell — cyan = lands clean, crimson = obstructed,
   amber = FORM LOCKED (material can't take the armed form). New
   `chunk.frag` ghost modes carry the validity tints; the 6.0 m placement
   reach per spec.
2. **VISUAL SHAPE STRIP** above the hotbar: CUBE / SLAB / PLATE / STAIR /
   SLOPE / CORNER / CHAM / COL / GIRDER / ARCH / CHAN / TRIM with the active
   form highlighted, plus the live `FORM: … · ORIENT n · HEIGHT +0.25 ·
   V CYCLES · R ROTATES · Y/T HEIGHT · X/ESC EXIT` state line.
3. **EXPLICIT BUILD EXIT**: `X` (new SHAPE_EXIT bind) or `ESC` (no modal open)
   resets form→CUBE, orientation→0, height→0 and hides the ghost;
   step-assist moved to `O` (legacy `controls.json` auto-scrubbed).
4. **BLOCK HEIGHT OFFSET**: `Y`, `T`-while-shaping and `Alt+Wheel` step the
   offset through 0.00/0.25/0.50/0.75; it rides the ghost preview and is
   written into the placed cell's frac word.
5. **AUTO-CONNECTING STAIRS/SLOPES (`bf.world.ShapeStitcher`)**: a
   perpendicular stair/slope neighbor at the same height resolves the new
   cell to the shared CORNER form — the ghost preview and the placement call
   the SAME pure resolver, so the preview shows the exact corner mesh before
   the click. G3.2 preserved: only the new cell's own word ever changes.
   *Tests: perpendicular→corner; parallel stays plain; height mismatch never
   stitches; resolver purity pinned.*
6. **SPACEBAR AUDIT**: double-tap (two rising edges within 260 ms) toggles
   Creative flight — strictly edge-paired so holding space or closing menus
   can never trigger; ground jump stays the buffered edge path.

## G5.4 — Finite-volume water + SFX rate limiting

1. **Deterministic TOP-DOWN processing**: the fluid queue comparator now
   resolves same-due-tick cells highest-Y first, then x/z — gravity always
   wins the tick (previously heap order decided). The CA keeps its
   mass-conserving, gravity-first, Δ≥2-damped semantics (a sealed box
   conserves its total mass exactly; flat basins equalize and sleep).
   *Tests: water above a ledge falls strictly downward; horizontal spread
   conserves volume exactly (8 → 8); the flat basin settles with ZERO level
   oscillation across 40 ticks.*
2. **Water SFX rate limiting (`AudioBus`)**: 8×8×8 m spatial buckets with a
   350 ms per-bucket cooldown + a global max of 3 concurrent water voices.
   *Test: 10 rapid same-bucket splash cues collapse to 1.*

## G5.5 — Asset manifest, 4-Strata worldgen, /tp stratum, /canvas, armor

1. **Unified asset manifest** (`assets/strata_manifest.json` +
   `bf.game.AssetManifest`): boot-time validator fail-fasts with concise
   missing/duplicate/ID-drift diagnostics — every entry must resolve in
   blocks.json, renderType-3 blocks need their boxmodel, png-painted tiles
   must exist. *Tests: 26 entries validate clean.*
2. **Regional block palettes registered** (IDs 201-224, `COUNT=225` within the
   255 ceiling, zero duplicate keys — the two spec collisions `pressure_glass`
   + `arc_calibration_lathe` deduped onto their existing equivalents):
   S1 moss concrete deck / vine curtain / shelf fungus; S2 quarry basalt
   bench / soot steel / brass casing / coolant pipe / vitrified slag;
   S3 abyssal seabed rock / pressure hull bulkhead; S4 spire ceramic slab /
   trim / carbon truss; S5 rift shear rock; regional flora parts (buttress
   cedar root, iron pine trunk/needle, cable kelp stem/glow tip, tuning fork
   vane). Real studio PNG stems reused where shipped (spire_ceramic,
   brushed_brass, abyssal_chitin, soot_basalt_masonry, shadow_steel).
3. **Strata worldgen** (`WorldGen`):
   * S1-S5 interiors paint their canon regional surfaces (with a ~24 m soft
     border ring so strata seams blend instead of hard-switching; LIQUID
     surfaces are never overwritten).
   * The regional FLORA pass stamps AFTER all structures (the spec's Stage
     5 → Stage 6 order): buttress cedars (S1), wind iron pines (S2), cable
     kelp clusters (S3), tuning trees (S4) — every trunk/root column extrudes
     downward until it meets solid ground: **ZERO floating flora** (pinned by
     test), and flora refuses spots inside stamped landmark footprints
     (+6 m margin), foundries, forges, camps and boss arenas.
   * REGIONAL SQUADS: stratum-keyed ambient hostiles (S1 moss stalkers,
     S2 slag hounds, S3 gloom lurkers, S4 gloom stalkers, S5 automatons) +
     grazers now graze the regional surfaces.
   * **THE GL LAVA GATE BUG WAS FOUND**: the old gate camera faced AWAY from
     its lava basin and "passed" off sunlit background sand — the regional
     surface repaint exposed it. The gate now faces the real basin (0.81%
     molten pixels from the actual lava).
4. **`/tp stratum <1|2|3|4>`**: rides the G4.5 `ensureAreaLIT` +
   `safeArrivalDeck` pipeline. *Test: /tp stratum 2 lands the player in the S2
   ring on a verified safe deck.*
5. **`/canvas`** (Creative Builder Canvas): flattens a 49×49 m grounded deck
   under the player (creative mode auto-on), `/canvas palette <1-5>` live-
   switches the regional surface, `/canvas export <name>` saves the patch as
   `templates/<name>.json`. *Tests: deck flattens; palette-4 repaints to S4
   ceramic; export writes the file.*
6. **ARMOR import** (the 2026-12-02 DesignBridge batch): 58 boxmodel files
   grounded into `boxmodels/`, 55 equippable pieces registered across the five
   Strata sets (bathysphere S3, charter_shift/vanguard_sluice S1,
   kiln_breaker S2, solis_loom S4) — right-click EQUIP stacks a flat defense
   reduction into `Player.damage` (mk1/2/3 = 1/2/3). Runtime registries
   (eggs + armor) are now reload-safe. *Tests: piece resolves; worn set shaves
   9 → 6 damage at DEF 3.*

---

## Verification gates (raw outputs)

- **HeadlessTest: `=== HEADLESS TEST: 1088 passed, 0 failed ===`** (968
  inherited → 1025 → 1088; 63 new G5 checks, evidence:
  `download/group5_evidence/headless_g5_summary.txt`).
- **GLBootTest (OpenGL 4.5 / llvmpipe)**: `GL debug errors: 0  lum gate
  failures: 0` + `BOOT GATE PASSED`; hand draws `2 in 2 frames`; boss arrows
  gated; lava basin (the REAL lava, camera fixed) at 0.81% molten pixels
  (evidence: `glboot_g5_full.log`, `lava_basin_g5.png`).
- **Live run (~110 s across two segments)**: 0 exceptions, live frame
  profiling (`ms sky=107 terrain=41 water=21 post=52 total=221`), gameplay
  events firing (a Husk killed the player). Evidence: `live45_g5.log`.

## Known limits / next increments

- The armor pieces render through the DesignBridge rigs but are not yet drawn
  ON the player (first-person game; rigs staged for future third-person).
- `/canvas` sculpting brushes (raise/lower/smooth) are the followup: the
  current canvas ships flatten + palette switching + export.
- `glb` imports and the remaining studio structures (outpost_field_workshop
  v7 etc.) stay on the DesignBridge studio export track — the shipped loader
  set (8 landmarks + hydro_substation procedural) is unchanged.
- Ophir/Solis/Valkor tether-shield rings: the mechanism shipped on the
  BrambleSentinel arena; extending it to the other three arenas' fixtures is
  the next increment.
