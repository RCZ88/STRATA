# STRATA ASSET & JSON REPORT — what exists, what works, what is broken, and why bosses/textures are hard

*Written for the v5.6.1 playtest fix pass. This is the honest state of the asset
pipeline you asked for: which JSON resources the engine can actually use, what
formats fight back, and why bosses/machine textures and animations behaved the
way they did.*

---

## 1. The one-sentence answer

**The game does not use image textures for anything that moves.** Every mob,
boss and machine is a **cuboid rig** (`boxmodels/*.json`): boxes with pivot
bones and flat RGB colors. When you say "the boss has no texture", what you are
seeing is (a) bosses rendered nearly black in shade/night (ambient light floor
was 0.06 — now 0.34), (b) two bosses that still render placeholder rigs, and
(c) the fact that *no boxmodel pipeline for image textures exists yet* — the
renderer has no UV path for entity cuboids at all.

---

## 2. Inventory of the asset resources (exact numbers)

| Resource | Count | State |
|---|---|---|
| `boxmodels/*.json` (cuboid rigs) | 112 | 62 have `animations`; the rest are static props |
| Boss rigs with authored animated models | 6 of 8 | `valkor`, `valkor_iron_colossus`, `iron_colossus`, `kiln_warden`, `ophir_abyssal_leviathan`, `solis_zero_broken_relay` |
| Bosses on placeholder rigs | 2 | **`bramble_sentinel` reuses the `moss_stalker` rig**; **`husk_king` is hand-coded boxes** in `MobRenderer.drawHuskKing` (no JSON model at all) |
| Machine rigs | 16 machines in `machines.json` | 6 shipped looping clips (`hydro_turbine`, `ore_crusher`, `thermal_smelter`, `arc_brazier`, `floodlight_tower`, `capacitor_bank`, `conveyor_belt`) — the old renderer only animated 6 hardcoded block ids, so floodlight/brazier/conveyor never moved. **Fixed in v5.6.1** with a data-driven fallback that plays a model's authored loop when powered. |
| Block textures | 225 blocks | `blocks.json` does NOT reference image files for most blocks — each face is a **procedural paint recipe** (`speckle`, `metal`, `layers`, `log_side`, `machine_glow`...) baked into a 16x16-per-layer atlas at boot. 42 faces use real PNGs from `textures/` (49 PNGs shipped). |
| Items | 31 items + 10 weapons | Item icons are procedurally drawn (`ItemIcons` box icons), not PNG sprites. |

**So: the assets ARE there and ARE wired.** Blocks 164-192, the boss rigs and
machine rigs all load — GLGate proves all 8 bosses render visible, animated
pixels in a real GL run. What was broken was *presentation* (darkness, frozen
clips, distance-despawn), which is what v5.6.1 fixes.

---

## 3. Why the bosses looked invisible — the actual chain of causes

1. **Ambient floor 0.06.** Entity light = `sky/15 + 0.06`. Night sky light is
   ~4-5/15, caves are 0 → bosses rendered at 6-30% brightness = black shapes.
   v5.6.1 raises the floor to 0.34 (+ a 0.18 floor on block light).
2. **Distance despawn.** `Mob.mobTick` killed ANY mob >110 m from the player —
   including the active boss, silently, mid-fight. This is the "boss dies by
   itself" bug. v5.6.1 exempts bosses.
3. **Spawn placement.** Natural spawns surface-find correctly, but a boss
   summoned deep inside a hill (or on a worldgen seam) is technically rendered
   — inside the terrain. `/boss tp` teleports you to the boss so you can tell.

## 4. Why machines had no animations — and what changed

The machine renderer had a hardcoded `switch (blockId)` with clip evaluation
for ids 118/120/121/134/135/137/150/166/167/168 only. Machines added later
(floodlight_tower 131, arc_brazier 132, conveyor_belt 133, ...) fell through to
a static pose **even though their boxmodels ship authored looping clips**.
v5.6.1 adds a data-driven fallback: after the switch, if no pose was evaluated
and the model has a looping clip, the engine plays that clip (speed scaled by
delivered power; a slow idle loop when unpowered). The hardcoded cases still
win, so turbine rotors etc. behave exactly as before — the fallback only
rescues machines the switch forgot.

## 5. The JSON formats — honest critique and what I recommend

### 5.1 `boxmodels/*.json` (bosses/machines/props) — works, but fights back

What a file looks like internally: `bones` (name, parent, pivot, size), `sockets`,
`cuboids` (from-to boxes, color, material), `animations` → clip → `keys`
(`{"bone": "...", "t": 0.4, "rot": [x,y,z], "pos": [...]}`).

**Real problems, ranked by how much they cost me:**

1. **Silent failures everywhere.** If a clip key references a bone name that
   doesn't exist (`"rotor_wheel"` vs `"rotor"`), `evaluatePose` returns null or
   the track is dropped **without any warning**. The machine animations you
   saw as "not intact" were partly exactly this class of bug. *Recommendation:
   add a boot-time validator that warns on unknown bone/clip references — it
   would have caught these in minutes.*
2. **Units are ambiguous.** Pivots are in voxels (16 vox = 1 m), cuboid
   `from`/`to` are voxel units, some models carry a `scale` root, the renderer
   applies `visualScale` from machines.json *on top*, and `renderScale()` on
   top of that for mobs. Three overlapping scale sources = machines that are
   "the wrong size" are almost impossible to reason about. *Recommendation: one
   `units: "vox"` declaration per file and explicit `displayScale` only in one
   place (machines.json).*
3. **No schema.** Nothing rejects `animations` with missing `keys`, a clip with
   `t` values out of order, or a bone whose parent doesn't exist (that one
   silently breaks pose inheritance). *Recommendation: a 60-line JSON-schema +
   a `dbcheck.py` lint pass.*
4. **Clip naming is freeform.** `spin_generate`, `crush_cycle`, `idle_hum`,
   `ember_pulse` — no convention, so the renderer can't fall back reliably. I
   added `firstLoopingClip()` as a generic fallback; a convention
   (`idle_*` for unpowered, `run_*` for powered) would let the engine pick
   the right clip with zero hardcoded ids. *Recommendation: adopt `idle_*` /
   `run_*` naming in the next asset batch; the fallback already prefers any
   looping clip, so renaming later is zero-risk.*
5. **No textures.** Cuboids carry flat colors. There is no UV/texture path for
   entity boxes — adding image textures to bosses is a *renderer feature*
   (per-cuboid UV rects into the existing atlas), not a data problem. That is
   why "just add textures" is not a config change. It is scheduled for the
   asset track, not this fix pass.

### 5.2 `machines.json` — too implicit

Recipes/power/hints are clean. What's missing: **no `blockId`, no `model`, no
`animPowered`/`animIdle` fields.** Everything is linked implicitly: machine key
must equal the blocks.json key must equal the boxmodels filename must equal the
bone names in clips. Rename one and three things break silently.
*Recommendation: add optional explicit fields (`"blockId": 131`,
`"model": "floodlight_tower"`, `"animPowered": "sweep_scan"`,
`"animIdle": "idle_off"`) and have the loader prefer them over the implicit
chain.* That single change removes the whole class of "machine renders at wrong
size / wrong clip" bugs.

### 5.3 `blocks.json` — the confusing one

`textures` entries are **paint recipes**, not image paths: `{"paint": "metal",
"base": "#3A3F45", ...}`. There are 40+ recipe kinds (speckle, layers, log_side,
machine_glow, hazard...) and each is a hand-written procedural painter in
`Atlas.java`. Adding a block with a PNG that doesn't exist = fallback tile;
adding a recipe kind that doesn't exist = silent default. This is why "the
assets aren't there" is misleading: they're *generated*, and the generator only
knows its own 40 recipe words. The format is fine for bulk authoring (it IS how
225 blocks ship in 149 KB) but it needs a dictionary — I'd add
`docs/paint-recipes.md` generated from `Atlas.java` so anyone can author
blocks.json without reading the painter source.

### 5.4 Naming drift (your specific complaint: "the names are confusing")

| Thing | Name(s) | Notes |
|---|---|---|
| Boss id (console/JSON) | `ophir` | full name `ophir_abyssal_leviathan`; the mob kind enum is `OPHIR_LEVIATHAN`; the boxmodel file is `ophir_abyssal_leviathan.json` |
| Boss id | `solis_zero` | boxmodel file is `solis_zero_broken_relay.json` |
| Boss id | `bramble_sentinel` | **has NO own model — renders with `moss_stalker`** |
| Boss id | `husk_king` | **has NO JSON model — coded boxes in MobRenderer** |
| Waterwheel | `waterwheel_gen` (id 137) AND `waterwheel_generator` (id 150) | two separate blocks, two models, both animated |
| Grid lamp | `grid_lamp` (190) / `grid_lamp_off` (199) | the renderer swaps 190→199 sideways |

The `/boss` command accepts the canonical ids from `worldgen/bosses.json`
(husk_king, valkor, iron_colossus, kiln_warden, valkor_iron_colossus, ophir,
solis_zero, bramble_sentinel) and resolves aliases, so **you only ever need the
bosses.json names** — everything else is internal.

---

## 6. What I fixed this pass (engine side, no asset edits needed)

- Entity/machine ambient light floor 0.06 → 0.34; block-light floor 0.18.
- Bosses no longer distance-despawn.
- Data-driven machine animation fallback (any authored looping clip plays).
- Boot no longer crashes on a corrupt local `blocks.json` (backs it up, repairs
  incomplete defs to a loud magenta debug tile).

## 7. What is genuinely still missing (asset track, not bug fixes)

1. Image-texture (UV) support on cuboid rigs — the feature that would make
   bosses/machines look "textured" the way you expect.
2. Own rigs for `bramble_sentinel` and `husk_king`.
3. Death/hurt clips per boss (currently hurt = red flash + emissive spike only).
4. Explicit `animPowered`/`animIdle` fields in machines.json (engine is ready
   for them the moment they exist — the fallback will be bypassed).
5. Boot-time asset validator for unknown bone/clip/recipe references.
