# STRATA — WAVE 0 DIAGNOSTIC RESULTS (D0.1 – D0.5)

Agent: `bf.*` (owns `src/bf/**` only). Host: Linux sandbox, JDK 21, llvmpipe (software GL).
Baseline at time of audit: HeadlessTest **1934-1935 passed, 0-1 failed** (only G1.3 wall-clock).
All citations from the live tree at `/home/z/my-project/blockforge`.

---

## D0.1 — char_lineman hand socket → **FORK A (pure code fix, NO re-export)**

Directive script found no `resources/**/char_lineman*.json` — the rig lives at
`src/main/resources/boxmodels/char_lineman.json`. Full socket sweep of all 200 boxmodels:

- `char_lineman.json`: `sockets=[]`, `socketBones=null` — **no authored socket**.
- **BUT the rig carries a dedicated, cube-free weapon anchor bone**:
  `weapon_hand_r` (parent `hand_r`, pivot `[-5, 11, -0.5]`, `cubes: []`) — authored
  exactly for weapon attachment, plus `hand_l/hand_r` and `tool_holster_back`
  (also cube-free anchor) and `tool_mount`.
- The **production socket resolver already treats a bone name as a socket**:
  `DesignBridge.socketWorld`/`socketWorldInto` (`DesignBridge.java:1357-1429`) —
  sockets miss → `if (var12.bones.containsKey(var2))` (line 1366/1409) uses the bone's
  pivot as socket position with the bone itself as transform bone, then
  `boneTransformPoint` (`:1923-1947`) walks the parent chain
  (`weapon_hand_r → hand_r → arm_r_forearm → arm_r_upper → torso → pelvis → root`,
  depth cap 8) applying each bone's live rotation+translation from the pose map.
- The clips animate the full right-arm chain: `attack/attack_2` keyframe lists rotate
  `arm_r_upper` (−115°…+55°), `arm_r_forearm`, `hand_r` (+ torso/pelvis) — so a
  `weapon_hand_r`-anchored weapon inherits every clip. 11 clips exist:
  idle, walk, attack, attack_2, hurt, run, jump, roll, backstep, guard, parry.
- Additionally, the uncommitted W1 vanguard batch in the tree already prefers
  `vanguard_base_rig.json` (authored sockets `grip_r/grip_l/muzzle_r/cam_fp/cam_tp`)
  as the TP body rig (`Renderer.tpRigKey`, Renderer.java:3624-3633) and binds the held
  canon weapon head to `grip_r` through `socketWorld` with the live pose map
  (`renderThirdPersonBody`, Renderer.java:3775-3783). char_lineman is the fallback rig.

**Verdict: FORK A.** Anchoring on `weapon_hand_r`/`grip_r` is bone-driven and
pose-map-transformed — the same mechanism the machine VFX lane uses — NOT a hardcoded
offset. No rig re-export required. (Reconciliation: the directive's Fork B premise
"no hand socket → blocked" assumed an authored `sockets` entry was required; the
live resolver's bone-name fallback makes a dedicated anchor bone equivalent.)

---

## D0.5 — Observe header fields — **IMPLEMENTED (this wave)**

`bf/debug/Observe.java` + 3 call sites, zero-alloc, String refs, `if (ENABLED)` gates:

| Field | Source | Mechanism |
|---|---|---|
| `handSocketName` | TP: resolved socket name; FP: `"hand_space"` | `noteHandSocket(String)` — constant refs; Renderer.java:2371 (FP), TP binding (W1) |
| `equippedItemKey` | `Blocks.key(id)` (<1000) / `Tools.def`/`ItemRegistry.def` (≥1000) | resolved ONCE per id change, cached (`Observe.equippedKeyFor`) |
| `playerClipName` / `playerClipTimeMs` | `Renderer.tpActiveClip` / `tpClipTime*1000` | `notePlayerClip` after `thirdPersonPose` (Renderer.java:3764) |
| `cameraTrauma` / `cameraFovDeg` / `cameraRollDeg` | `GameState.fx.trauma` / `.fovKick` / `toDegrees(.shakeRoll)` | primitive field reads at the boundary from the stashed state ref (`bindState`, ObserveScene.onBoot) |
| `hitStopMs` | `GameState.hitstopTicks * 50` | same |
| `simTicksThisFrame` | Main accumulator count `var108` (clamp `< 3`) | `noteSimTicks` after the 20 TPS loop (Main.java:1959) |
| `simRealtimeRatio` | `ticks*50 / frameMs` | computed at the boundary, div-by-zero guarded |

Also: `skipReasonFor(rig&&hand)` now returns **null** (was `"both"`) — a skip reason
exists only when something was skipped, per the G1 gate contract. FP control expectation
`"first-person:body-not-drawn"` unchanged.

Law 7 compliance: every new note API is one `if (ENABLED)` branch; the frame ring grows
10 preallocated parallel arrays (4 String[] refs + 6 primitive); key resolution is
registry lookups returning existing Strings, executed once per id change; serialization
still flush-only. Full-tree recompile clean; HeadlessTest after the change: **1934/1**
(the 1 = the G1.3 perf budget, below).

---

## D0.2 — Which Valkor is live → **ValkorIronColossus; legacy Valkor is egg/debug-only**

1. **Act II boss = `ValkorIronColossus` (extends BoxmodelMob — reaches the ONE dispatcher).**
   - `Main.java:1805-1808`: foundry centers spawn `mobs.spawnValkorIronColossus(...)` —
     "V5.9 CANON: 'valkor' is the consolidated crucible-gantry boss (ValkorIronColossus,
     Act II Ring Crucible) - the legacy hand-drawn Valkor quad is retired from spawning."
   - `arenas.json` bossIds: `bramble_sentinel / valkor_iron_colossus / ophir / solis_zero`
     (spawned via `spawnBossById`, Main.java:1850).
   - `bosses.json` (8 defs): no legacy keys. `resolveBossId` (`MobManager.java:160-193`)
     remaps `"valkor"`, `"cold_forge"`, `"valkor_boss"`, `"valkor2"` → `VALKOR_IRON_COLOSSUS`;
     **`husk_king`/`iron_colossus` return null (purged)**.
   - Forge boss = KilnWarden (iron_colossus duplicate purged, Main.java:1826-1834).
2. **Remaining legacy reachability (full inventory):**
   - `Valkor` (extends Mob, bespoke dual-lane pose `Valkor.java:299`, NO event lane):
     only via kind-named mob egg `"valkor"` → `spawnMobById` → `createMob` arm
     (`MobManager.java:298-299`), plus debug/bench paths and the still-wired
     `valkorDeathHook` (Main.java:723, MobManager.java:938-939).
   - `IronColossus`: egg `"iron_colossus"` / alias `"colossus"` (`MobManager.java:152,300-301`).
   - `HUSK_KING`: excluded from mob eggs (`EggRegistry.java:61`); `resolveMobId`
     `"husk_king"/"king"` still maps (`:149-150`); `spawnBossById` HUSK_KING arm
     (`:344`) is dead (resolveBossId never returns it).
   - `HUSK/GRAZER/CINDER/STALKER`: plain-Mob quad kinds — kind-named eggs exist
     (all `Mob.Kind` values except HUSK_KING, `EggRegistry.java:60-63`); **absent from
     all natural spawn tables** (spawns.json + coded specials: gloom_lurker dark-spot
     `MobManager.java:1189`, SlagHound `:1217`, KilnWarden `:1242`, MossStalker `:1159`,
     rusted_scuttler `:1175`). PathFinder.java:345 HUSK is a pathing benchmark, not a spawn.
   - `GLOOM_STALKER`/`FERAL_AUTOMATON`: BoxmodelMobs (modern rigs, dispatcher-reachable);
     egg-only, absent from spawn tables.
   - `critter_45a1`: spawns.json role=wildlife, hostile=false, **release:"deferred"** —
     never spawns (matches "excluded from hostile tables").
   - `weld_hound`: spawns.json S1 base roster, hostile=true, 55 HP pack hound
     ("S1 skin variant of the slag hound", WeldHound.java:8).
     **Reconciliation: the directive's canon calls weld_hound a "tameable ambient"; the
     live engine ships it as a hostile S1 pack-hound skin. Engine wins; kept as-is.**
   - `crusher_juggernaut`: spawns.json 380 HP / 160 poise, release:"deferred"
     (directive claimed 480/200 — engine values win; never spawns today).
3. **Conclusion for Wave 4:** the live Act II spawn already points at the BoxmodelMob.
   The remaining W4 work is *retirement*: remove the purged kinds' eggs + factory arms +
   `valkorDeathHook`, delete `Valkor.java`/`IronColossus.java` — NOT bolting an event
   lane onto deprecated code. **Nothing spawns legacy bosses from worldgen/boss/arena tables.**

---

## D0.3 — Nature asset & wiring matrix

### A · Tree matrix (6 families × 4 sizes)

| family | _s (boxmodel) | _m | _l | _xl | wired in region_flora.json |
|---|---|---|---|---|---|
| tree_sluice_cedar | YES | YES | YES | YES | canopy S1 (45/35/15/5) |
| tree_cinder_banyan | YES | YES | YES | YES | canopy S2 |
| tree_abyssal_mangrove | YES | YES | YES | YES | canopy S3 (+special:kelp_cluster 25) |
| tree_spire_cypress | YES | YES | YES | YES | canopy S4 |
| tree_conduit_strangler | YES | YES | YES | **MISSING (no structure asset, not wired)** | underShelf pool (Y<55) s/m/l only |
| tree_rift_helix_banyan | YES | YES | YES | YES | Stratum 5 = postRelease, skipped entirely (RegionFlora.java:35, json flag) |

- Cohort split is **exactly 45/35/15/5** per family in every stratum (canon −3/2).
- Runtime consumer verified: `RegionFlora` loads `worldgen/region_flora.json`
  (`:70-108`), canopy Pass 5 stamps `_m/_l/_xl` structures by authored anchor with
  cliff-reject (`stampOne`, `:632-756`), understory Pass 6 stamps ground species as
  flora_prop carrier blocks with 6-bit shape variant, reservation exclusion =
  T1–T4 footprints + 1-column transition ring (`:637-645`), underShelf Y<55 pool
  (`:561-571`), sector density multipliers, Stratum 5 gated.
- `tree_conduit_strangler_xl`: **needs re-export (asset task — no code can wire a
  structure that does not exist).** Confirmed exactly as the directive states.
- `tree_rift_helix_banyan`: assets exist but Post-1.0, already gated — **defer, do not wire**.

### B · 22-species matrix

- `FLORA_PROP_MODELS` (`DesignBridge.java:101-146`): 44 entries = 6 `_s` saplings +
  38 ground-flora (19 species × `_2`/`_3` variants). `FLORA_MESH_MODELS` (`:154-162`)
  = 4 organic mesh species at variants 44–47. Total ground species = 19 boxmodel +
  4 mesh = 23 wired species across strata groundcover pools (S1: siphon reed, capacitor
  bracket-shelf, commuter grove, duskcap fern; S2: cinder choir pillar, bellows vent
  reed, ashen bloomthorn, cedar refinery stand; S3: cable kelp stalk, pipe coral lattice
  fan, pressure bloom diver; S4: cloud moss bramble, refracted chorus stele, cap shelf
  mosslet; underShelf: conduit mycelium column, substation arc fern, wall graft listener).
- Surface condition: live rule = fractional-exact first-air cell above a solid
  non-air/non-water block, outside reservations + ring (`RegionFlora.java:647-655, 750-756`).
  **Not a per-species authored condition table** — the directive's "canon surface
  condition per species" would be new data schema; currently uniform.
- Density weights: per-stratum `groundcoverDensity` (4.0/3.0/3.0/2.0) + per-species
  weights in the pools — present.
- **Eco-drop: NOT DEFINED.** `flora_prop` (id 241) has no `dropId` in blocks.json and no
  per-variant (shapeAt) drop logic exists anywhere. Genuine W5c gap if canon requires it.
- `anomaly_inverted_memory_spire`: in `postReleaseSpecies`, no asset on disk —
  Post-1.0, defer (matches directive).

### C · Dead band 48..63 — **documented head-room, but the fallback is SILENT**

- 44..47 = mesh band; **48..63 resolve null**. All consumers range-check
  (`Renderer.java:3080`, `Main.java:2746`, `GenProvenance.java:58`) → no AIOOBE.
  HeadlessTest.java:605 pins base==44 / end 47 ≤ 63.
- No spawner emits 48..63 (`floraCarrierVariant` returns −1 for unknown keys →
  stampOne skips; the spawner only emits resolvable variants).
- **Verdict: head-room by design, BUT the null resolution falls back to generic
  `flora_prop` / `Blocks.key` silently = invisible plant if ever reached
  (corrupt save / foreign stamp). W5d fix: warn-latch the fallback — never silent,
  never a crash, keep the range checks and the HeadlessTest pins.**

---

## D0.4 — Texture binding audit → **"45 unbound" is STALE; only 4 remain**

Live tree: **106 PNGs** (not 85). Binding channels (3, not 1):

1. `blocks.json` `textures{...}.paint="png"` — **81 PNGs bound** (incl. every
   directive-named one: `oxidized_fiber`→aqueduct_vine_curtain, `smolder_slag_vent`→
   slag_crystal_spire, `shelf_moss_turf_3a4d`→moss_concrete_deck,
   `poured_concrete_rebar`→cast_concrete_brut, `gloom_tendril`→gloom_fracture_bramble,
   `charred_scrub_bark`→iron_pine_trunk).
2. `boxmodels/materials/*.json` sidecars → the 21 `wpn_*` material PNGs +
   `wet_soot_recess` are referenced by dozens of weapon rig material docs (all bound).
3. `textures/materials.txt` stems bake into atlas `MATERIAL_LAYERS`
   (`Atlas.java:39-89`, load `:1428-1465`).

**Genuinely unbound (4 files):**
- `spillway_water_surface` / `spillway_water_horizontal` / `spillway_water_vertical`
  — baked as material layers but referenced by NO document; water renders procedurally
  today. These are the directive's "water UV channels" — the real remaining W5a binding.
- `untitled_7d59_material` — orphaned material-PNG sidecar (no doc references
  `untitled_7d59` as a material).

**`untitled_7d59` (ID 144):** currently BOUND as "Deepstrata Panel"
(`textures.all.texture=untitled_7d59`, solid, opacity 15) — shipped under a garbage
export name. Deprecation = rename key + texture with a save-compat alias
(additive; 1.0 saves must still load — block data is stored by id, but the key is
registry-facing, so an alias entry is required).

---

## G1.3 perf budget — 3-run series (per directive §9.1, do not dismiss as flaky)

| run | result | var20 (main-thread submission, radius-4 fill) |
|---|---|---|
| 1 | 1934 / 1 fail | **630 ms** FAIL |
| 2 | 1935 / 0 fail | **571 ms** PASS |
| 3 | 1934 / 1 fail | **641 ms** FAIL |

Budget `var20 < 600` (HeadlessTest.java:10523). **PERF FINDING (not flaky, not logic):**
main-thread submission straddles 571–641 ms on this throttled software-GL sandbox.
This is precisely the P0.3 async-save symptom class — W7 treats it as a perf finding;
the fix target is P0.3 `STRATA-AsyncSave` (≤16 ms saveAll budget path), not a test
adjustment. The async gen path itself removes ~90% of main-thread work vs the sync
reference (5900 ms → ~600 ms).

---

## FORK CONCLUSIONS (execution order per §12)

- **W1 TP weapon: UNBLOCKED (Fork A).** Rig anchor exists (`weapon_hand_r` / vanguard
  `grip_r`); resolver reuse required; the uncommitted vanguard binding needs the
  held-item generalization (scene player holds block 8 = PLANKS — see W1 note) +
  `noteHandSubmitted`/`noteHandSocket` wiring + skipReason=null pass state.
- **W4: UNBLOCKED.** Act II already spawns the BoxmodelMob; W4 = retire legacy eggs/
  arms/hook + author the four anchors' event lanes (all four extend BoxmodelMob:
  BrambleSentinel.java:6, ValkorIronColossus.java:7, OphirAbyssalLeviathan.java:7,
  SolisZeroBrokenRelay.java:7).
- **W5: LARGELY DONE IN DATA.** Real code work remaining: bind 3 water UV channels,
  warn-latch the 48..63 fallback, eco-drop schema (if canon-required),
  `untitled_7d59` deprecate+alias, structure compiler items (5e). Asset work
  (non-code): `tree_conduit_strangler_xl` re-export.
- **D0.5: DONE** — all Wave gates can now emit their evidence fields.
