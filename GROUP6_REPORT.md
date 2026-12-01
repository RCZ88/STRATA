# GROUP 6 REPORT — UX & GEAR (Icons, Shape UX, Crit, Reforge)

Dec 1, 2026. User-directed group on top of the Groups 1–4 Playability Lockdown
baseline. **Gate: 1025/1025 HeadlessTest checks green (968 inherited + 57 new
G6 checks, zero regressions); GLBootTest boot gate PASSED under real OpenGL
4.5 / llvmpipe (`GL debug errors: 0, lum gate failures: 0`) with the 16th
machine + its boxmodel bound; 50 s live soak under real GL booted clean with
ZERO exceptions and frames rendering (~253 ms total/frame software-GL parity
with the G2–G4 baseline).**

This group answered the user's direct requests: *the icon plan for machines
in the inventory, the shape/material/tool UX (a reshape tool with
durability), block & tool details, the crit-rate/crit-damage mechanics, and
the reforge/calibration machine.*

---

## G6.1 — THE ICON PLAN, MADE REAL (machines stop being plain blocks)

**The plan (and the answer to "WHERE'S THE PLANNING FOR THE ICONS?"):**

| Item class | Icon source | Why |
| --- | --- | --- |
| Machines (category `machine`) | **miniature isometric projection of their own `.boxmodel.json`** | The icon IS the machine: every bone cube is projected, depth-sorted painter-style, drawn as 3 shaded faces in the model's own colors. Zero art assets, always in sync with the world model. |
| Tools & materials | **authored vector glyphs** (pickaxe / axe / shovel / sword / chisel / billet / rod / cell / core / potion) | Painted from each item's `paintBase`/`paintAccent` + tool-tier palette. |
| Plain build blocks | classic iso cube (unchanged) | Correct there; a stone icon SHOULD look like a stone cube. |

- New `bf.gfx.ItemIcons`: `specOf(id)` resolves `MODEL | GLYPH | CUBE`;
  `geometry(id)` returns the drawable quad list (pure math, headless-testable,
  no GL outside `draw()`).
- **Every draw site routes through it:** Hud hotbar, Inventory creative
  catalog, survival grid `drawStack`, recipe-book outputs — no site draws a
  machine through the generic cube path anymore.
- **Icons double as the gear state display:** calibrated gear carries a
  `+N` voltage pip on every slot draw.
- Real bug caught while wiring: `Blocks.key(id)` was ALREADY out-of-bounds
  for every id appended after the hand-authored KEYS array (ids 170+);
  now falls back to the registry source of truth.

```
PASS  g6.1 icons: 19 machine blocks resolve their own boxmodel icon (0 fixture-only fallbacks)
PASS  g6.1 icons: every model icon key is unique (no two machines share an icon)
PASS  g6.1 icons: the lathe icon IS its own boxmodel (kind MODEL)
PASS  g6.1 icons: the lathe icon projects 57 shaded faces (>= 45)
PASS  g6.1 icons: ore_crusher routes to a MODEL icon, not the plain cube
PASS  g6.1 icons: ore_crusher icon carries 102 quads (a plain cube draws 0 via the legacy path)
PASS  g6.1 icons: machine icons are pairwise visually distinct (5 unique geometries)
PASS  g6.1 icons: all 21 tools have authored glyph icons (21 ok)
PASS  g6.1 icons: the Reshape Chisel has its own glyph (id 1020)
PASS  g6.1 icons: plain build blocks keep the classic iso cube path
```

## G6.2 — Block & tool DETAILS (the stat cards users actually read)

- Inventory hover stat cards now carry the material data builders asked for:
  `SIGMA-C <compressiveStrength> · SPAN <maxHorizontalSupport> BLOCKS`,
  `SHAPES: FULL CORE-12 KIT (NEEDS CHISEL)` vs `SHAPES: CUBE ONLY`,
  and `GRID MACHINE — WIRE TO A GENERATOR` for machines.
- Weapon cards gained the crit readout: `CRIT 5% · CRIT DMG +50%`.

## G6.3 — Shape UX: material eligibility + the Reshape Chisel

- `blocks.json` now declares `shapeLayers` per block (91 full-kit stone/wood/
  built/metal/glass/structure/industrial blocks; 110 cube-only soil/flora/
  ore/liquid/light/machine blocks) parsed into `BlockRegistry.Def` and exposed
  as `Blocks.canShape(id)`.
- **FORM LOCKED contract:** placing with an armed non-cube form on a
  cube-only material lands a plain cube + a muted amber hazard-trim HUD
  warning (`FORM LOCKED: CUBE ONLY FOR <BLOCK>`) — the armed form is never
  silently mutated (G3.2 invariant preserved).
- **Reshape Chisel** (new tool, 240 durability): REQUIRED in survival to
  place shaped forms (1 wear per shaped placement) and to reshape PLACED
  blocks in place (right-click cycles a solid block's Core-12 form).
  Creative never wears it.

```
PASS  g6.3 shapes: stone/timber/metal builds admit the full Core-12 kit
PASS  g6.3 shapes: soil/flora/ore/liquid/material fixtures are CUBE ONLY
PASS  g6.3 shapes: machines are CUBE ONLY (you do not slab a crusher)
PASS  g6.3 chisel: registered as a real tool (CHISEL kind)
PASS  g6.3 chisel: carries 240 durability from items.json
PASS  g6.3 chisel: one reshape wears the chisel by 1 (durability 1)
PASS  g6.3 chisel: the spent chisel BREAKS and clears its slot
```

## G6.4 — The tiered crit system (real math in the real melee path)

- New `bf.game.Crit`: baseline 5% rate / +50% damage; layered rate =
  weapon base + substats + weakpoint (+35%) + riposte (guaranteed) +
  sprint/fall (guaranteed); **rate > 1.0 rolls an OVER-CRIT at
  `1 + 1.75·C_d`** with probability `rate − 1`.
- Wired into the REAL melee path in `InputController` (replacing the flat
  boolean): weakpoint resolution moved before the damage math so the +35%
  stacks; legacy sprint/fall floor keeps the canon 1.75× exactly;
  damage numbers, particles, break-cd, hitstop (35/50/70 ms tiers), and the
  SFX stack (`hit` → `crit` ping → `overcrit` arc chord) all key off the tier.
- 5 new Synth recipes + registered AudioBus events.

```
PASS  g6.4 crit: 5% base rate lands in binomial bounds (0.049)
PASS  g6.4 crit: the crit multiplier is exactly 1 + C_d (1.500)
PASS  g6.4 crit: a guaranteed crit (riposte) always crits at 1.50x
PASS  g6.4 crit: the legacy sprint/fall floor keeps 1.75x (1.750)
PASS  g6.4 overcrit: rate 1.35 overcrits ~35% (0.351)
PASS  g6.4 weakpoint: +35% rate lands ~40% (0.397)
PASS  g6.4 pipeline: 100 base x 1.8 heavy x 1.5 crit x 50% mitigation = 135.0
PASS  g6.4 weapon: the Riveted Iron Falchion carries CRIT 5% / +50%
PASS  g6.4 substats: weapon 5% + substat max roll 8.9% (expect 8.9%)
```

## G6.5 — The Arc Calibration Lathe (the reforge machine, grid-coupled)

- **The machine is real:** block id 200 `arc_calibration_lathe`
  (renderType 3), a 17-cube boxmodel (bolted pedestal / brass clamps cradle /
  gantry with #FFB830 arc head / oscilloscope console), registered in
  `machines.json` as a 240 W grid machine — 16 machine defs, 53 boxmodels.
- **Right-click opens the 3-column calibration overlay** (Hud): weapon
  telemetry + pity meter | substat matrix with quality-tier bars (70% slate /
  80% cyan / 90% amber / 100% gold) + PIN markers | controls.
  Keys: E enhance · R reforge · K keep · V revert · P pin · O overclock ·
  B breaker-reset · X close.
- `bf.game.Enhancement`: enhancement +0..+20 gated by REAL grid wattage
  (0 W locked / 150 W ≤ +8 / 450 W ≤ +12 / 1200 W ≤ +20), substat slots at
  +4/+8/+12/+16, catalyst ladder (coal → ferric → cupric → strata_core),
  4-tier quality rolls, magnetic pins (0/1/2 by tier), keep-or-discard
  snapshot with exact revert, deterministic 10/10 resonance pity forcing
  MAX rolls, zero-destruction by construction.
- **Overclock Surge:** 2.5× wattage spike for 3 s via the REAL
  `ElectricalSystem.requestSurge` — insufficient headroom trips the physical
  auto-breaker immediately (with the `breaker_trip` thunk).
- Real bug fixed en route: `computeTelemetry` never counted the camp
  transformer's fixed 150 W into `totalSupply` (solveNetwork did) — grid
  telemetry and the lathe tiers now agree.

```
PASS  g6.5 grid: the transformer feeds the lathe a real 150 W supply (150.0)
PASS  g6.5 grid: 150 W unlocks the LOW tier (+0..+8)
PASS  g6.5 grid: a 600 W surge demand on a 150 W grid TRIPS the real breaker
PASS  g6.5 gate: a dead grid refuses calibration (NO GRID CURRENT - WIRE TO GENERATOR)
PASS  g6.5 gate: a 150 W grid calibrates exactly to +8 (level 8)
PASS  g6.5 forge: +20 cap with zero destruction (level 20, item alive)
PASS  g6.5 reforge: REVERT restores the exact prior roll
PASS  g6.5 pins: a magnetic pin holds its substat across 5 reforges
PASS  g6.5 pity: the 10th reforge rolls MAX-TIER on every unlocked substat
PASS  g6.5 surge: a 500 W grid REFUSES the 600 W spike and TRIPS the breaker
```

## Final combined evidence

- HeadlessTest: **1025 passed, 0 failed** (968 inherited + 57 new G6 checks).
- GLBootTest (real GL 4.5, llvmpipe, Xvfb): **BOOT GATE PASSED —
  `GL debug errors: 0, lum gate failures: 0`**, 53 boxmodels + 16 machine
  defs (lathe included), machine/persistence round-trips green, EXIT=0.
- Live soak (50 s, real llvmpipe, restored save): clean boot, 201 blocks /
  82 items / 16 machines / 53 boxmodels, frames rendering at the software-GL
  baseline (253 ms total), **zero exceptions, zero frame-crashes**; process
  terminated externally at the 50 s mark (no window-close automation in this
  sandbox — the GL boot gate itself exits 0).
- Evidence bundle: `download/group6_evidence/`
  (`headless_g6_full.log`, `glboot_g6_full.log`, `live45_g6.log`).

## Queued next

**Group 5 `ecosystem/` (Living Landmarks, NPC pods, stratum-filtered squads,
Spillway Warden + BOSS_TETHER pylons)** per the Group 5 execution doc —
socket schema, NpcEntity/NpcManager, S1 vertical slice, boss arena binding,
each sub-group behind its own green gate.
