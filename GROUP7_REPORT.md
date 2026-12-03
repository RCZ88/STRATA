# GROUP 7 REPORT — The Playtest Lockout Batch

Dec 2, 2026. Every defect reported in the G7 playtest feedback round, fixed at
the root cause and gated. **Gate: 1119/1119 HeadlessTest checks green (31 new
G7 checks), GLBootTest (OpenGL 4.5 / llvmpipe under Xvfb) `GL debug errors: 0,
lum gate failures: 0`, BOOT GATE PASSED.**

---

## G7.1 — The save NPE (silent data loss)

The chunk-unload async save path called `writeBatch(..., meta = null, ...)` —
every unload-save of a modified chunk died on
`NullPointerException: Cannot invoke "Map.entrySet()" because "meta" is null`
and the chunk silently never persisted. `writeBatch` now guards the optional
player-meta batch. *Tests: the unload path writes cleanly with zero failure
lines on stderr; the batch path stays intact.*

## G7.2 — Settings/UI input (the "nothing is clickable" cluster)

1. **HiDPI CLICK OFFSET — THE ROOT CAUSE**: GLFW mouse coords arrive in WINDOW
   units while the UI layout + hit-tests ran in FRAMEBUFFER pixels. On Windows
   125/150% display scaling every click landed next to its widget — settings
   buttons, inventory, everything. `InputController` now converts window-unit
   mouse coords into framebuffer pixels for every UI path (`updateUiScale`).
2. **SLIDER DRAG WAS DEAD**: the cursor-move path always passed `leftDown=false`
   (the 4-arg `mouseMove` overload), so every cursor move cleared the drag
   state — FOV/exposure/volume/sensitivity sliders were click-to-set only, and
   mouse RELEASES were ignored entirely. The button state is now tracked and
   the 5-arg overload keeps thumb + slider drags alive.
3. **QUALITY AUTO-DOWNGRADES**: the perf guard silently stepped presets down.
   A manual preset choice (menu or `/preset`) is now FINAL for the session
   (`Settings.markUserPreset`), fresh installs on a DISCRETE adapter boot at
   HIGH, and the render-scale row persists through `Settings.setScalePct`
   (it used to be overwritten by the stale `scalePct` on every poll).
4. **RESOLUTION + ASPECT RATIO**: the window opens at the MONITOR's native
   resolution (>= Full HD when the screen allows) or the persisted choice; the
   Graphics tab gains WINDOW ASPECT (MONITOR/16:9/16:10/21:9/4:3) +
   RESOLUTION segment rows that apply live via `host.applyWindowMode` and
   persist to settings.json. The F11 windowed-restore no longer hardcodes
   1280x720. *Tests: 5 aspect options, the 16:9 list carries 1920X1080,
   manual-preset flag, scale clamp.*

## G7.3 — Machines (size, discovery, UI, instructions)

1. **machines=0 ROOT CAUSE**: chunks enter the map at TERRAIN stage while
   worldgen stamps machines during DECORATE; the grid scanner permanently
   remembered TERRAIN-stage chunks as scanned, so every stamped machine stayed
   invisible to the grid forever. Only DECORATED+ chunks are recorded now.
2. **MACHINE SIZE VARIETY**: machines.json gains `visualScale` per def
   (waterwheel 2.2 vs brazier 0.85...); `DesignBridge.applyInstanceScale`
   scales the compiled model (cuboids + rot/bone pivots around the floor
   anchor) exactly once per model — collision stays the 1-cell block.
3. **THE MACHINE PANEL**: right-clicking any grid machine opens a real panel:
   name, LIVE grid status (ONLINE / DARK, load, draw watts), input + output
   buffers, recipe progress meter, the per-machine `hint` from machines.json
   ("HOW TO OPERATE"), and keys 1 (load held item) / 2 (extract output) /
   E-ESC (close). The old insert/extract toast loop is gone. The Help codex
   (MACHINES + POWER page) teaches the panel.
   *Tests: the decorate-stage scan discovery contract is pinned by the
   existing grid gates; panel state routes through GameState.machineOpen.*

## G7.4 — Bosses (never invisible, JSON catalog)

1. **NEVER-INVISIBLE GUARD**: a missing/failed boxmodel rig used to render
   NOTHING (silent skip). `DesignBridge.loadAll` now synthesizes an animated
   placeholder rig (body + visor head + leg bones the stride fallback swings)
   for any missing pack model, logs it loudly, and the entity still renders.
2. **bosses.json**: every boss (husk king, valkor, iron colossus, kiln warden,
   valkor_iron_colossus, ophir, solis_zero, bramble_sentinel) is a DATA entry
   (health/damage/poise/knockbackResist + aliases + stratum); spawnBossById
   applies the catalog after construction. `Mob.damage/knockbackResist` became
   data-overridable. Spawn logs carry `data=bosses.json hp=...`.
3. **BOXMODEL HIT FLASH**: rigged mobs/bosses never whitened on hit (only cube
   mobs did); the hurtFlash now boosts the emissive multiplier of the whole
   boxmodel pass. *Tests: catalog = 8 defs, alias resolution, JSON stats land
   on the spawned boss (bramble hp 200 / poise 100).*

## G7.5 — Console (history, scrollback, autocomplete)

1. UP/DOWN now ALWAYS walk the command history (the old code let a non-empty
   suggestion list hijack the arrows — history was unreachable while typing)
   with wrap-around in both directions; TAB cycles the suggestion selection.
2. SCROLLBACK: the mouse wheel + PgUp/PgDn page the message log (200-line
   buffer, clamped, "+N OLDER" indicator, snap-to-newest on typing).
3. The autocomplete popup SCROLLS with the selection (the old HUD rendered 8
   rows while the selection could move past them — invisible rows) and keys
   auto-repeat for navigation. *Tests: history wrap, scrollback, popup window.*

## G7.6 — Inventory

1. **ESC closes the inventory; E never does** (it types into the search bar).
2. The creative screen's HOTBAR ROW shows the same hover stat card as the
   catalog grid; survival's hotbar row already did.
3. Footer texts updated (E/ESC -> ESC).

## G7.7 — Lighting (the "too dark" overhaul)

1. Emitter levels raised in blocks.json: torch/lantern/sconce/ceiling 7 -> 10,
   corridor sconce 12, brazier 14, charter 13, kelp glow 12, dim ores +1...
   (19 emitters). The grid-lamp power gating (12-15 band) is unchanged.
2. chunk.frag: the block-light curve `pow(v,2.2)*2.6` -> `pow(v,1.7)*3.0` with
   the AO floor 0.45 -> 0.58 and a raised ambient floor — the <=7 band
   rendered at ~5-11% albedo before, which was the entire complaint.
3. Gloom softened: post.frag darkening 0.30+0.42 -> 0.20+0.30, ambient hit
   0.28 -> 0.20. The gloom_lurker spawn dark-cap rides the new canon
   (`GloomLurker.DARK_LIGHT_CAP = 10`) so brighter torches never suppress
   spawns. All pinned light checks updated to the new canon.

## G7.8 — Shadows (smooth, no stutter)

1. The render pass now receives the INTERPOLATED dayTime (the sun used to
   step at the 20 Hz tick rate; high-FPS players saw the shadow crawl in
   steps, and 3-tick catch-up made it jump).
2. The dusk/dawn 180-degree sun flip is gone: the light vector mirrors its
   ELEVATION across the horizon continuously (a direction kink, never a
   teleport), while the day/night look stays owned by the TOD keyframes.

## G7.9 — Relight queue (the 39k backlog)

`processRelights(2)` (1024 cells/tick) was outraced by mass enqueues (setBlock
7-seed fanout, /canvas, worldgen seams). The drain is now adaptive:
12x budget (12k cells/tick) above a 4k backlog, 3x otherwise.

## G7.10 — Teleport

`/tp stratum 3` used to land in S2: the fixed sample (radius*0.9,
radius*0.44) sat at ~26 deg — inside the S3 trench wedge blend ramp. Samples
now come from the layout contract: trench wedges [30,90]/[210,270] (center
60 deg, r=1800) for S3; open-land angle 140 deg for S1/S2/S4/S5 rings —
S5 (r=3600) is reachable now too, with Brigadier autocomplete.

## G7.11 — GPU selection (Intel iGPU -> NVIDIA)

PLAY_WINDOWS.bat now writes the Windows high-performance GPU preference for
java.exe (`HKCU\...\UserGpuPreferences` `GpuPreference=2;`) before launching —
hybrid-graphics laptops stop handing the game the Intel adapter. The boot log
prints an actionable line when an integrated adapter is detected, and
README-PLAY.md documents both paths (launcher + in-game PREFERRED GPU).

## G7.12 — The combat spec batch (projectiles / feedback / water / audio / weapons)

1. **Data-driven projectiles** (`projectiles.json` + `ProjectileSpec` +
   `BallisticProjectile`): kinematics (speed/gravity/drag), payload
   (damage/poise/knockback — negative knockback PULLS inward), terminal
   behavior (ricochet+restitution, pierce with per-target hit_list dedup,
   stickToSurface rungs, AoE implosion), element tags. Swept sub-stepping
   (no tunneling), per-bounce depenetration + rolling contact (resting
   contact never drains the ricochet budget), a pooled instance lifecycle,
   and the `MoveResult.y`-is-bottom center fix (projectiles teleported down
   their own radius every tick before). Specs: turret_bolt, rim_disc
   (3 ricochets, RPM-scaled damage), seam_pin (sticky rung), cavitation_pulse
   (implosion + AoE).
2. **Feedback bus**: trauma-based screenshake (squared falloff, smooth summed
   sines, VISUAL-only camera offset) + the boxmodel hit flash.
3. **Hydrodynamics** (`HydroField`): the fluid CA gradient + two orbital swell
   components (linear wave theory, depth attenuation) + Stokes drift + the
   0.22 m/s ambient drift floor (NO dead water), quadratic relative-velocity
   drag wired into the player swim model + turbulence readout.
4. **Minnaert bubble audio**: `bubblePop` damped-sine generator (f0 = 3.0 m/s
   / radius with an upward pressure chirp) — bubble_pop_small/med/deep +
   water_stroke; swim strokes, surfacing drips and turbulence-scaled pops are
   wired through the AudioBus (still zero WAV files).
5. **The 10 STRATA weapons** (`weapons.json` + `WeaponMk`): one physics-native
   tool per region with data-driven melee stats, projectile verbs (Rim-Caster
   disc, Seam-Pinner pin, Cavitation pulse fire from the attack path), and the
   MK I -> IV arc_calibration_lathe ladder (G key at the lathe; watts-tiered
   MK II/III/IV, stat multipliers 1.00/1.15/1.30/1.50, unlock text per socket,
   MK readout in the calibration overlay).

---

## Verification gates (raw outputs)

- **HeadlessTest: `=== HEADLESS TEST: 1119 passed, 0 failed ===`** (1088
  inherited + 31 new G7 checks; light-canon checks re-pinned to the brightened
  values).
- **GLBootTest (OpenGL 4.5 / llvmpipe under Xvfb)**: `[boot] GL debug errors:
  0  lum gate failures: 0` + `BOOT GATE PASSED` (OpenAL reports no device in
  the sandbox and the bus degrades silently, as designed).
- Deliverable: `download/strata_v5.4_FULL_GAME_PLAYABLE.zip` (fresh build
  classes, both native sets, the GPU-pref launcher, README-PLAY v5.4).
