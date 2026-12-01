# STRATA — Design Bridge Briefs · Mobs (Batch 1 · Top 5)

**For:** Design Bridge Studio (3D asset authoring) · **From:** STRATA engine team
**Source material:** `STRATA_Architecture_Plans.zip` — 15 new-unit enemy spec cards + the
4-Tier ecosystem doc. This document converts the five highest-priority units into
self-contained **Visual & Technical Briefs**.
**Rule of engagement (unchanged):** the studio authors every rig (`designbridge.boxmodel.v1`
`.json` + `materials.json` sidecar). The engine team registers + wires them (spawn logic,
Light Law, eggs, tests). The engine team never hand-writes rig JSON.

---

## 0 · Shared contract — read before authoring anything

### 0.1 Where these five sit in the pyramid

| Tier | Role | Spawn scale | Stats | Function |
| --- | --- | --- | --- | --- |
| 1 Swarm | The Outriders | packs of 4–8 | 35–75 HP, poise 5–15 | maintenance pests + Gloom scavengers that punish unguarded cable and dark corners |
| 2 Vanguard | Squad Elites | squads of 1–3 | 150–320 HP, poise 30–140 | patrol units that enforce the core verbs (Light Law, Wet+Arc, Mag-Boot flanking, parry) |
| 3 Lieutenants | The Black Order | solo + 2–4 escorts | 650–1,200 HP, 2 phases | named enforcers guarding Mid-Tier Landmarks; preview their Act Boss's verb |
| 4 Apex | Act Finales | 1 per Act | 1,400–5,000 HP, 3 phases | world-shaping Shelving protocols anchored to each Stratum's Hero monument |

**Core lore rule (never violated):** every enemy is a Shelving safeguard, a Charter/Conclave
automaton, or a Gloom-corrupted infrastructure unit **still obeying its last order**. No
soldiers, no villains. Every unit ships a **fight answer** (combat counterplay) and a **build
answer** (grid/light/turret/terrain prep) — and the rig must *visibly telegraph* both.

### 0.2 The rig format (as bound by the live engine)

`designbridge.boxmodel.v1`, file stem = registry key:

```json
{
  "format": "designbridge.boxmodel.v1",
  "name": "silt_mite",
  "bones": [
    { "name": "body", "parent": null, "pivot": [0,3,0],
      "cubes": [ { "origin": [-6,0,-9], "size": [12,6,18], "color": "#3A3F45" } ] },
    { "name": "weakpoint_basket", "parent": "body", "pivot": [0,4,2], "cubes": [ … ] }
  ],
  "animations": { "walk": { "loop": true, "keys": [ { "t": 0.0, "bone": "leg_fl", "rot": [0,0,20], "pos": [0,0,0] } ] } }
}
```

- **Units: 16 voxels = 1 block.** ENTITY-anchored: local origin = the feet anchor (no
  centering shift), yaws around local (0,0) — the same contract as the Valkor boss rig.
- **Bones:** ordered, `parent` chain, `pivot` in voxel units. Keyframe clips: `rot` in degrees
  around the pivot, `pos` in voxel units. Loop clips wrap, non-loop clips clamp + hold.
- **Empty-bone sockets** (`"cubes": []`) become world-space queryable sockets after the
  full bone-chain transform + entity yaw (`socketWorld`) — use them for FX anchors,
  weakpoint markers, tether nodes, weapon tips.
- **Hex → PBR palette (nearest-RGB mapped, case-insensitive):**

| Hex | Material | Hex | Material |
| --- | --- | --- | --- |
| `#8C8982` | poured_concrete | `#3A3F45` | weathered_iron |
| `#6B5436` | cut_timber | `#4E7D70` | oxidized_copper |
| `#C79A4B` | brushed_brass | `#22252A` | soot_basalt_steel |
| `#1A1A1C` | wet_soot | `#E8A020` | hazard_enamel |
| `#EAE6DF` | spire_ceramic | | |

- **Emissive channels (binding, Art Direction v4):** `thermal` `#FF6A1A` (cost — cycles
  with charge), `voltage` `#FFB830` (player-grid amber — irregular, tracks load),
  `optic` `#1CE8FF` (Loom-Keeper — standing-wave, synchronized, geometric), `gloom` `#4A1C6B`
  (parasite — creeps and breathes). **No albedo ever reads brighter than the dimmest
  emissive.** A machine unit's panels stay *lit*, not luminous; its glow belongs to the
  channel that justifies it.
- **Damage states:** every rig ≥ Tier 2 carries a damage variant (or a damage-swappable
  bone set) for the phase transition named in its card.

### 0.3 Engine-side registration (already live — the studio can rely on it)

- `MobManager.spawnMobById("<id>", world, x, y, z)` — structured diagnostics per spawn; the
  id, its alias, egg key and rig binding all follow the file stem automatically once the
  card is registered.
- `/spawn mob <id> <count>` and `/spawn boss <id>` (Brigadier command tree, live context
  suggestions), `/give egg mob|boss <id>` — spawn eggs are already item-registered for every
  live mob/boss; a newly-wired mob gets its egg (`egg_mob_<id>`) through `EggRegistry` for free.
- Boss compass + locator HUD math is live (`Bearing.relative` — dead ahead 0°, behind ±180°).
- Light Law (Gloom shroud strips at powered light ≥ 12; Arc Overload on machines) is live and
  reads the rig's emissive category — declare `thermal`/`voltage` for machine units,
  `gloom` for Gloom-corrupted ones.

### 0.4 Batch 1 selection rationale

One Tier-1 swarm baseline (cheapest, most-seen — the ambient-pressure carrier), two Tier-2
Vanguards (the foundry + the trench, covering the two headline STRATA verbs), one Tier-3
Lieutenant (the S4 optics commander — the Solis-Zero miniature), and the secret Tier-4 Apex
(the marquee new pitch). Between them they cover all four Strata + the underground, all four
tiers, and three of the four emissive channels.

---

## 1 · Silt-Mite — `silt_mite` (T1 · S1)

| | |
| --- | --- |
| **Tier / role** | Swarm — the drain-cleaner pack |
| **Stratum / region** | S1 Spillway Shelf · water margins, culverts, the dam gallery |
| **HP / poise / pack** | 42 · 8 · packs of 4–8 |
| **Size** | 12 × 6 × 18 vox (0.75 × 0.38 × 1.12 m) · aspect W:H:D 2.0 : 1 : 3.0 — **wide-and-low** |
| **Last Order** | "Keep the drains clear." Spillway maintenance roach-drones still scraping silt from culverts that no longer flow. |
| **Sockets** | `spillway_culvert_arch` + dam-gallery drain sockets; respawn 90 s |

### 1.1 Visual brief

A **flat paddle-tailed wedge** — a low wide crawler that scatters and reconverges. Six short
legs under a one-piece carapace; a wire **silt-basket** rack on the back (the collection
compartment, half-full of grey silt). Head end: two tiny sensor nubs, no face, no eyes. The
read at 20 blocks: "a metal roach carrying a sieving tray."

**Material mix:** `weathered_iron` `#3A3F45` 55% (carapace + basket), `oxidized_copper`
`#4E7D70` 30% (leg joints + sensor nubs), a silt dusting 15% (flat `wet_soot` `#1A1A1C`
washed grey — carried color, not paint). **Zero emissive** — a Tier-1 maintenance pest has
no light story; it must read as *dirty mass* in lantern light.

**Animation set (4 clips):** `walk` (6-leg scuttle, body flat, 0.4 s loop), `startle`
(one-pulse hop + scatter turn, 0.2 s), `drag` (hauling the stolen drop — basket tilts,
gait slows), `death` (flip onto back, legs contract, 0.3 s, non-loop).

### 1.2 Technical brief

- **Bones:** `body` (pivot at carapace center), `basket` (child — the visible steal target),
  `leg_fl/fr/ml/mr/bl/br` (six children, pivot at hip). **Socket bones:** `grab_point`
  (front sensor cluster — where a stolen drop renders) and `nest_anchor` (underside rear).
- **Collision:** 0.75 × 0.4 × 1.1 m single box, ground-crawler. No vertical attack — the
  pack never initiates at pack < 6; bites for 4.
- **Fight answer** (rig must telegraph it): one hit kills — the carapace must look thin.
  The drag-thief is visible (basket + carried item); the counterplay is cutting it off at
  the culvert mouth.
- **Build answer** (rig must support it): `buried_conduit` is mite-proof; a floodlit
  perimeter keeps packs at the fence line — the carapace should visibly *shy* from
  floodlight cones (steer-away bias already engine-side for light-averse T1).
- **Wire note:** `spillway_dam_drum` + `spillway_culvert_arch` socket entries
  (`mite_nest`) already reference this rig — it is the S1 ambient-pressure carrier.

---

## 2 · Riveter Heavy — `riveter_heavy` (T2 · S2)

| | |
| --- | --- |
| **Tier / role** | Vanguard — the shield-wall bruiser |
| **Stratum / region** | S2 Foundry · crush bays, viaducts |
| **HP / poise / pack** | 320 · 120 · squads of 2 + one slag_hound |
| **Size** | 30 × 40 × 20 vox (1.9 × 2.5 × 1.25 m) · aspect 0.75 : 1 : 0.5 — **wide slab** |
| **Last Order** | "Bolt the seam before the pour." It is still bolting. |
| **Sockets** | S2 crush-bay + viaduct sockets |

### 2.1 Visual brief

A **mobile rivet-plate wall with a pneumatic hammer arm** — walks shield-forward like a
fender. The front-facing half is a solid riveted plate wall (the shield); behind it a
top-heavy power pack. The silhouette must read *cover* at a glance: a walking riot shield
with an arm. Hazard-enamel warning stripes at the shield's edge (worn, flaking). The hammer
arm is a three-jack pneumatic with a flat striking face.

**Material mix:** `weathered_iron` `#3A3F45` 50% (shield plates + hull), `soot_basalt_steel`
`#22252A` 25% (power pack, under-frames), `hazard_enamel` `#E8A020` 8% (worn stripes),
`oxidized_copper` `#4E7D70` 7% (hammer pistons), `wet_soot` `#1A1A1C` 10% (grime). One
`voltage` `#FFB830` pilot lamp on the pack (a small amber work-light, **irregular** —
it dims when the pack browns out; machine-channel, Thermal-lite). No other emissive.

**Animation set (6 clips):** `walk` (plodding, shield constant, 0.8 s), `shield_block`
(stationary brace), `slam_wind` (hammer arm raises, triple-strike tell — arm cock + a
visible pressure needle on the pack), `slam` (the 24-Kinetic blow, ground-shake
recoil), `overheat_vent` (head drops, side vents blow steam — the ×2.5 weakpoint window),
`stagger` (3-s stagger from the forced vent).

### 2.2 Technical brief

- **Bones:** `root` → `hull`, `shield_arm` (the whole front plate — one bone, so it can
  visibly break), `hammer_arm` (pivot at shoulder; child `hammer_tip` empty socket for FX),
  `power_pack`, `vent_L/vent_R` (the weakpoint pieces — separate bones so the damage
  variant can drop them open). **Socket bones:** `weakpoint_hose` (underside of the pack —
  the ×2.5 target), `steam_origin_L/R`.
- **Collision:** 1.9 × 2.5 × 1.25 m; frontal 90° arc blocks ranged projectiles (the shield
  bone drives the block volume).
- **Damage/phase variant:** at 50% HP the shield plates crack + hang off one hinge pin;
  the pack vents stick open (visible from 30 blocks — the flank-me tell).
- **Fight answer** (telegraphed by rig): flank or parry the slam (800 ms wind-up,
  triple-strike tell); break the shield arm; **Arc Overload forces the vent** — the vents
  must be *findable* on first sight.
- **Build answer** (telegraphed by rig): a live `coolant_pipe` burst floods its vent sector →
  forced Steam stagger — the rig's underside hose must read "cuttable".

---

## 3 · Depth-Diver Husk — `depth_diver_husk` (T2 · S3)

| | |
| --- | --- |
| **Tier / role** | Vanguard — the floodlight hunter |
| **Stratum / region** | S3 Abyssal Trench · dark bands, `grid_lamp_off` sectors |
| **HP / poise / pack** | 280 · 90 · solo or pair + a pressure_crab |
| **Size** | 20 × 44 × 16 vox (1.25 × 2.75 × 1.0 m) · aspect 0.45 : 1 : 0.36 — **tall dive suit** |
| **Last Order** | "Find Dive Team Four." It is still looking. |
| **Sockets** | S3 `grid_lamp_off` sockets; pairs with pressure_crab |

### 3.1 Visual brief

A **tall, empty armored dive suit** walking the trench floor — helmet a black void behind
reinforced glass, no occupant. One gauntlet holds a **dead lantern lure** (a caving lantern,
glass intact, dark — the silhouette reads "diver, lost"); the other arm ends in a **harpoon
gauntlet** with a reel drum at the wrist. Rubberized canvas suit over riveted collar plates;
boots wide and heavy. Barnacle crusting at the ankles. The posture: head slowly panning —
searching.

**Material mix:** `weathered_iron` `#3A3F45` 40% (collar plates, reel drum, boots),
`wet_soot` `#1A1A1C` 30% (suit rubber — matte, waterlogged), `soot_basalt_steel` `#22252A`
18% (helmet frame, gauntlets), `poured_concrete`-white barnacle crusting 8%, `pressure_glass`
visor 4%. **Emissive: NONE while stalking** — thermal-quiet by design. When it *locks* a
light, the dead lantern flickers ON with a cold `voltage` `#FFB830` lure (a stolen charge,
0.4 Hz flicker) — the lock-on tell. Lantern-off stealth breaks the lock; then it circles blind.

**Animation set (6 clips):** `trudge` (slow panning walk, 1.2 s), `scan` (head sweep),
`harpoon_cast` (arm whip + reel spin — the 18-Kinetic shot), `reel_pull` (winching — the
3 m drag on the player), `lure_flicker` (idle lock-on), `death` (suit collapses empty —
folds at the knees, helmet rolls).

### 3.2 Technical brief

- **Bones:** `root` → `torso`, `helmet` (pivots for scan), `arm_lure` (child empty socket
  `lure_anchor` — the lantern bone the engine's light-lock code reads), `arm_harpoon`
  (child `harpoon_tip` socket), `reel` (wrist drum, spins during cast/pull), `leg_L/R`.
- **Collision:** 1.25 × 2.75 × 1.0 m. Slow turner (the counterplay window after breaking lock).
- **Light Law interplay (the headline rig requirement):** the engine hunts *by light* — the
  brightest light source within 16 m, usually the player's lantern. The lure bone is
  registered as a dynamic light when flickering. Grid-lamp decoys bait it (stationary
  lights). Wet suit + Arc Cell near water punishes it — the suit must read *soaked*
  (dark matte, drip line under the collar).
- **Damage variant:** at 50% the suit splits at a shoulder seam (canvas tear); the helmet
  void shows a faint `gloom` `#4A1C6B` interior mist — it was a Gloom-corrupted husk all
  along.

---

## 4 · Arch-Surveyor Vex — `arch_surveyor_vex` (T3 · S4)

| | |
| --- | --- |
| **Tier / role** | Lieutenant (The Black Order) — the optics commander |
| **Stratum / region** | S4 Cloud Spire · relay arrays + crown observatory ring |
| **HP / poise / pack** | 1,100 · 320 · solo + 2 Shard-Skitterer escort squads |
| **Size** | 56 × 84 × 24 vox (3.5 × 5.25 × 1.5 m) · aspect 0.67 : 1 : 0.29 — **tall rangefinder array** |
| **Last Order** | "Survey the alignment." A Directorate optics commander that measures you, marks you, and deletes you with a mirror. |
| **Drops** | optical relay lens (Split Mirror Hall door logic) + Vex's ledger entry |
| **Sockets** | `heliostat_relay_array` plinths; crown spire observatory ring |

### 4.1 Visual brief

A **tall rangefinder array given a body** — a brass gimbal crown carrying the surveying
optics, twin mirror arms folding at the sides, and a central **laser-lens face**: a single
great ground-glass lens where a face would be. Below the crown, a slender ceramic pedestal
torso (robed silhouette from the front, mechanical from behind); no legs — it *drifts* on a
mag-lev skirt of brass rings. The read at 40 blocks: "a telescope that noticed you."

**Material mix:** `spire_ceramic` `#EAE6DF` 40% (torso, pedestal), `brushed_brass` `#C79A4B`
30% (gimbal crown, rings, arm joints — catches highlights, never glows), `mirror_reflector`
panels 20% (the twin arms' heads), `weathered_iron` `#3A3F45` 10% (skirt frame). **Emissive:**
the lens face carries a cold `optic` `#1CE8FF` standing-wave read-out (Loom-Keeper channel —
synchronized, concentric, geometric; the marking beam charges through the same lens), plus a
tiny `voltage` pilot on the skirt ring. **When the marking beam paints you, a 1 m optic dot
appears where it lands — the marked tell.**

**Animation set (7 clips):** `drift` (slow altitude bob + skirt rotation, 2 s), `survey`
(the lens face's standing wave, idle), `mark` (mirror arms unfold forward, the guide line — a
thin optic filament — extends, 1.4 s wind-up), `mirror_flash` (both arm mirrors snap to face
you + whiteout pulse — the blind window), `redirect` (arms rotate the arena's mirror fields —
arms sweep like a crane operator's), `jam` (crown jams open — the ×2.5 weakpoint, 1.5 s,
hazard-enamel lockout stripes visible inside), `phase2_enter` (one arm shatters; the
ceramic torso cracks open showing the core light).

### 4.2 Technical brief

- **Bones:** `root` → `skirt` (mag-lev rings, yaw), `torso`, `crown` (the big gimbal
  mount — the weakpoint, must visibly jam open), `lens_face` (the marking-beam origin —
  empty socket `beam_origin` inside it), `arm_L/arm_R` (each: `gimbal` → `mirror_head`;
  children sockets `mirror_face_L/R`), `core` (phase-2 reveal). **Socket bones:**
  `mark_dot_anchor` (the 1 m painted dot), `flash_origin`.
- **Collision:** 3.5 × 5.25 × 1.5 m; drifts (no ground friction).
- **Phase 2 contract:** at 55% the crown jams open after each flash (×2.5 window, 1.5 s);
  the arms redirect the environment's `mirror_panel` fields at the player — the arena is
  the weapon. The rig's arm sweep must be readable as *aiming the dishes*, not melee.
- **Fight answer** (telegraphed): break line of sight through the array's own plinth tiers;
  parry the marking beam's guide-line wind-up.
- **Build answer** (telegraphed): pre-rotate/cover the array's mirror dishes, or fight at
  night when ambient beams are weakest — the lens must visibly dim after dusk.

---

## 5 · The Prime Archivist — `prime_archivist` (T4 · Underground, secret Apex)

| | |
| --- | --- |
| **Tier / role** | Apex Safeguard — the secret deep-underground finale (not an Act boss) |
| **Stratum / region** | Under-Shelf · the deepest data-vault plaza, behind the Deep-Bore Warden's chamber |
| **HP / poise / pack** | 3,600 · 800 · solo |
| **Size** | 96 × 128 × 96 vox (6 × 8 × 6 m) · aspect 0.75 : 1 : 0.75 — **cubic monolith-stack** |
| **Last Order** | "Record everything. Never power down." The Shelving's own archive core — it logged the Order at 17:40 and has been replaying that shift ever since. It is not guarding the archive. It IS the archive. |
| **Gating** | reachable only after the three Lieutenant keys (Dam-Cutter + Deep-Bore Warden + Conduit Shepherd) are assembled into the vault credential |

### 5.1 Visual brief

A **tiered data-vault stack of shrinking cubes** — three cubes, each smaller than the one
below, drifting on gimbal rings; **thousands of tiny archive drawers** slide in and out of
the faces as it "files" (the ticking surface — the whole body is in constant small motion,
like a wall of index-card drawers). A **central lens** at the front face replays ghost
footage of the last shift: the fight is lit by its own memories. Not a creature — a
building that fights. The read at 60 blocks: "a filing cabinet cathedral, awake."

**Material mix:** `poured_concrete` `#8C8982` 45% (vault shells), `soot_basalt_steel`
`#22252A` 20% (drawer frames), `brushed_brass` `#C79A4B` 12% (gimbal rings, drawer pulls —
the mechanical luxury of the archive), `spire_ceramic` `#EAE6DF` 8% (lens housing),
`wet_soot` 10%. **Emissive — the signature:** every drawer face carries a thin amber
`voltage` `#FFB830` light-line when OPEN (the ×3 weakpoint windows — literally lit
targets), and the lens face runs a slow `optic` `#1CE8FF` ghost-footage scan (the memories
it replays). **Phase 3: every light in the arena goes archive-amber** — the whole boss's
drawer lines shift from amber flicker to a steady 17:40 amber; the question is asked in
world-space.

**Animation set (8 clips):** `file_cycle` (the constant — drawers open/close in rolling
waves, 3 s), `drift` (slow rotation + altitude), `drawer_portal` (a 2×2 drawer cluster
opens into a lit portal — the terrain-refile gate), `file_terrain` (a wall of the arena
sinks into an open drawer bank; another wall slides out elsewhere), `phase2_enter` (the
second cube detaches + orbits), `shrink_room` (the cube tiers contract — arena shrinks),
`replay_1740` (the lens floods the room with amber), `final_entry` (all drawers open at
once — the ×3 finale window).

### 5.2 Technical brief

- **Bones:** `root` → `cube_base` / `cube_mid` / `cube_crown` (the three shrinking cubes —
  independent, phase 2 detaches `cube_mid` into orbit), each cube carrying 6 face-bones
  (`face_front` …) whose children are **drawer banks** (`bank_L1..L4` — the wave-animated
  drawers; each bank's open state drives the ×3 damage window), `lens` (front face — child
  socket `replay_projection`), `gimbal_ring_L/R`. **Socket bones:** `drawer_portal_L/R`
  (the terrain-refile gates), `weakpoint_banks` (the amber-lit open drawers).
- **Collision:** 6 × 8 × 6 m core stack; orbiting `cube_mid` is non-colliding (phase 2).
- **Arena contract (the FILING verb — the rig is half the level):** drawer-portals re-file
  terrain (walls, floors, light sockets) mid-fight; phase 2 files the room into itself
  (shrinking arena); phase 3 replays 17:40. The rhythm tell: after each file, **1.2 s of
  open amber drawers = ×3 damage**. It accepts pre-placed Tether stakes — but FILES them
  too; the true build answer is re-lighting the vault's own original `grid_lamp` circuit
  (its filing respects the old floor plan — the boss reads lit-circuit state).
- **Damage variants:** phase 1 intact → phase 2 (`cube_mid` detached, orbiting, drawer banks
  visibly half-empty) → phase 3 (amber flood; `cube_crown` open like an observatory).
- **Loot/lore:** holds the Shelving Order's original recording (the endgame payoff) and the
  optional post-victory verb — it files the world's ending state for either Rekindle or
  Harvest (the archive remembers the choice).

---

## 6 · Batch-2 backlog (the remaining 10, priority order)

| # | id | Tier · Stratum | Size vox (m) · aspect | One-line read |
| --- | --- | --- | --- | --- |
| 6 | `dam_cutter` | T3 · S1 | 72×96×40 (4.5×6×2.5) · squat | twin-saw gantry enforcer on the dam crest, spray misting off the blades |
| 7 | `conduit_shepherd` | T3 · UG | 48×84×48 (3×5.25×3) · tall robed | cable-priest in a dead-cable robe, insulator mitre, live catenary-arc staff |
| 8 | `deep_bore_warden` | T3 · UG | 120×90×60 (7.5×5.6×3.75) · wide low | walking bore-head carriage, twin augers, spoil conveyor tail |
| 9 | `sluice_sapper` | T2 · S1 | 22×40×14 (1.4×2.5×0.9) · tall biped | hydro-jet trooper, back pressure tank, mossed apron |
| 10 | `echo_walker` | T2 · UG | 24×36×12 (1.5×2.25×0.75) | blind acoustic surveyor — huge receiver disc, no eyes |
| 11 | `siphon_drone` | T2 · all | 18×14×18 (1.1×0.9×1.1) · hover ring | flying power-thief, copper snout, dangling drain cable |
| 12 | `cinder_spark_drone` | T1 · S2 | 14×10×14 (0.9×0.6×0.9) · squat quad | airborne welder with a dangling electrode sting |
| 13 | `shard_skitterer` | T1 · S4 | 8×8×16 (0.5×0.5×1.0) · tall sliver | ceramic shard on 2 legs, brush-arms, brass pinions |
| 14 | `barnacle_tick` | T1 · S3 | 10×8×10 (0.6×0.5×0.6) · domed disc | hull-crawler with suction legs; jump-grapples the player |
| 15 | `bore_larva` | T1 · UG | 16×10×10 (1.0×0.6×0.6) · flat worm | segment-worm, drill face, faint amber glow |

**Asset-gap overlaps with the Structures batch:** `dam_cutter` guards the Spillway Dam crest;
`conduit_shepherd` + `deep_bore_warden` anchor the Under-Shelf (Structure wildcards);
`shard_skitterer` escorts Vex at the relay arrays. Author the mob and its arena together
wherever both appear.

---

## 7 · Export checklist (every rig, every batch)

1. `designbridge.boxmodel.v1` JSON, registry key = file stem, version suffixes stripped on
   import (`_v1.._v4`, `_2-2`).
2. `materials.json` sidecar per asset (alias / texture / color) — matching the studio's
   BlockTypes/Bosses batch conventions.
3. `MANIFEST.txt` per batch (written / skipped list, exactly like the three existing zips).
4. Emissive discipline check: albedo never brighter than the dimmest emissive; channel
   semantics per §0.2 (machine = voltage/thermal irregular; Loom-Keeper = optic standing
   wave; Gloom = creeping breath).
5. Damage/phase variant bones present for every T2+ rig; socket bones for every FX /
   weakpoint / anchor the card names.
6. Scale check: 16 vox = 1 block; entity-anchored feet origin; aspect ratio within ±5% of
   the card's W:H:D.
7. The engine validates on import: bone parse, hex→PBR nearest-RGB mapping, animation clip
   timeline legality, socket-bone registration — and the headless gate pins every rig's
   bind (a silent fallback renders nothing; a bad export fails loud, never silently).
