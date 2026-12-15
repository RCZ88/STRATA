# ROUND 12 IMPLEMENTATION REPORT - the STRATA model, texture and boss visual quality pass

**Mandate (verbatim from the round brief):** *STRATA's important assets must
not merely load correctly. They must have distinct, coherent, appropriately
scaled models and materials, and their actual in-game appearance must
demonstrate that improvement.* The R8-R11 infrastructure was NOT re-expanded
(no new engine subsystems); every change below corrects a demonstrated
defect found by the round's own inspection. Five commits, all reversible,
all grouped by asset category, on top of the verified ROUND 11 tree:

```
3d72fc9  ROUND 12 COMMIT 1: the complete visual inventory
62f3efd  ROUND 12 (1-fix): inventory manifest 2.5 corrected (wrong-rig first pass)
75484f2  ROUND 12 COMMIT 2: boss visual quality
82ac6bf  ROUND 12 COMMIT 3: dedicated weapon textures
3965b21  ROUND 12 COMMIT 4: texture coverage report + the S3 abyssal seabed
3a6b8e5  ROUND 12 COMMIT 5: genuine model variation
```

---

## 1. The complete visual inventory (COMMIT 1)

`scripts/round12/build_inventory.py` cross-references every production asset
category - 242 blocks, 106 atlas textures, 263 boxmodels, 32 structures,
4 flora meshes, 49 weapon rigs, 29 machines, 60 armor pieces, 8 canon
bosses - against every runtime consumer (DesignBridge tables, entity
modelKey()s, MobManager elite wiring, WeaponLoadout/ItemIcons,
StructureLoader's 3-step material chain, worldgen plans, armor.json keys).
Deliverables: `R12_VISUAL_INVENTORY.csv` (one row per asset: source JSON,
model type, dimensions, materials, texture refs, animation refs, in-game
usage), `R12_VISUAL_INVENTORY_MANIFEST.md` (findings), machine-readable
`inventory.json`.

Findings that drove the round: 5 armor pieces with no model file, 2 elite
bosses on placeholder rigs, 36 geometry-duplicate groups (20 identical
`_2`/`_3` pairs, 9 stale armor `_copy` files, byte-identical mob skins),
the S3 seabed borrowing the ORE texture, 230 boxmodels with off-LUT
colours snapping visibly, valkor weakpoint zones floating 1.9-3.05 m from
any visible geometry (the first-pass audit checked the wrong rig file -
corrected in COMMIT 62f3efd with the live-rig numbers).

## 2. Boss visual quality (COMMIT 2)

**The capture harness.** GLGate grew an additive `--glgate-bossdoc` mode
(the classic gate is untouched): every canon boss spawns through the real
spawn path on a temporary turntable platform at y=150 (blocks recorded and
removed after - world left as generated), pinned with the clock frozen, and
captured in 8 views: front / side / rear / three-quarter at orbit range,
the gameplay-distance framing, two texture close-ups and a mid-clip pose
variant - all through the real renderer, lighting and rigs. Camera framing
uses the visual rig bbox (the collision AABB put the cameras inside the
leviathan's head), with engine-Raycast sight-line guards. 64 boss shots +
9 weapon viewmodel shots per run. After the round's fixes the run reports
10/10 PASS, GL errors 0.

**Three real defects found and fixed (each verified independently by a
vision model on the captures, not by headless pass):**

1. **Entity-anchor misclassification (engine-wide).** Every LIVE
   entity-path rig added after v5.7 - `valkor_boss`, `bramble_sentinel`,
   `weld_hound`, `feral_automaton`, `untitled_45a1`, the artist skins
   `gloom_lurker_299f`/`moss_stalker_d7f2`, `cinder_scavenger`,
   `crusher_juggernaut`, `slag_lobber`, `wildlife_cinder_beetle`, the three
   NPC rigs, `char_lineman` and all 55 armor pieces - parsed as
   BLOCK-anchored: each rendered 0.5 m off its entity and yaw-rotated
   around a corner 0.71 m from the true centre (a turning bramble
   sentinel orbited its anchor; the F5 body and armor sat 0.5 m off the
   camera centre). `ENTITY_ANCHORED` was completed for all 80 entity
   keys (mirrored verbatim into the parity reference), verified by the
   parity gate and the corrected R9 E2E socket expectation.
2. **Emissive signature parts were flat.** The bramble's lamp eyes and
   gate slats, ophir's 6 dorsal capacitors + head + jaw, solis's 12 mirror
   petals + core beam and the furnace lord's belly grate all carried
   off-LUT colours (#71c6d8 is 81 RGB units from the nearest palette row)
   that snapped to flat non-emissive tiles. Re-bound to exact-LUT emissive
   hexes (optic cyan / arc amber). VLM verification: *"cyan lamp eyes
   visible... cyan gate slats... amber glowing core clearly present...
   glow bands on the pipes visible"*, plus a per-view pixel audit.
3. **Valkor's 8 coolant-pipe weakpoints floated in air.** The live rig
   (`valkor_boss.json`, 20 bones) HAS the socket bones, but zones 3-8 sat
   1.9-3.05 m from any visible cube (zone radius 1.0 m). Eight dedicated
   `pipe_coolant_*` bones were authored with visible brass riser geometry
   rooted in the dorsal hardware (copper root brackets, twin thermal glow
   rings readable at 13 m), and bosses.json re-bound the subparts to the
   bone pivots - idle zone positions bit-identical, and unlike the old
   authored-offset scheme the zones now stay glued to their hardware
   during the phase-2/thermal-stun animations. VLM first verdict
   *"floating pipes - FAIL"*; after rooting: *"rooted, the worst offense
   fixed... Strong. The crucible gantry fantasy lands immediately"*.

The two unwired elites (`bathysphere_warden` rides the documented
`pressure_crab`->slag_hound fallback, `twin_relay_wardens` rides
`gloom_lurker_299f`) remain the manifest's documented missing-bespoke-rig
entries - the known-planned-assets list, not silently claimed as done.

## 3. Weapon and model quality (COMMIT 3)

The outstanding art-production task from POST-R10 is closed. **20
dedicated weapon tiles** (brushed brass, aged brass, machined gunmetal,
deep gunmetal, blued steel, teal marine steel, worn iron, dark iron,
chipped painted-rust, oxidized copper, ceramic, lens glass,
frost-titanium, cedar grip, and 7 emissive channel tiles) were authored
AT 16x16 through the real DesignBridge texture compiler (`.tex` sources,
recipes and material maps preserved under `scripts/round12/out/
wpn_textures/`), covering the round's treatment classes: steel with
machined bevels, painted+chipped metal, wood grips, mechanical bolt
detail, emissive channels and wear.

All **49 rigs** carry `strata.materials.v1` sidecars binding every one of
their 39 authored colours to the new tiles; the manifests are registered
for classpath loading. **Live-object verification** (WeaponMaterialProbe,
the POST-R10 S5 chain): all 49 rigs resolve their dedicated tiles - 20
distinct layer triples, one per authored tile, zero block-art fallbacks,
colour binding consistent across every rig (`verify_wpn_textures.py`).
**In-game verification**: 9 first-person viewmodel captures (the three
canon heads x mk I-III through the real render pipeline) plus the
49-rig before/after comparison sheets. The before/after sheets show the
borrowed-block-art state vs the dedicated tiles; the VLM confirmed real
material differentiation ("aged-brass clamp frame over dark gunmetal...
orange painted-steel shrouds + teal lens... ceramic/ivory blade panel
framed in brass").

Honest limits, disclosed: the mk3 frost-titanium tier accents are AUTHORED
small (2-3 cubes, ~4-8 px at viewmodel scale) - the tile resolves live
(probe-proven) but tier identity reads subtly in the viewmodel; the icon
layer carries the tier accent by the shipped mk-system design. Idle
emissive on the viewmodel is mild by design (0.55 shader boost, ramping
to 3.75 mid-swing). Model-level VLM flags on the unreferenced post-1.0
mk4 rigs were traced to the offline preview renderer's depth cues (the
in-hand canon rigs pass the shipped assembly/dimension audits), and one
real identity defect WAS fixed: `weld_hound` rendered byte-identical to
`gloom_stalker` (two mobs, one look) - re-identified onto the foundry
palette with thermal jaw glow (COMMIT 5).

## 4. Texture quality (COMMIT 4)

`R12_TEXTURE_COVERAGE_REPORT.md` measures all 106 tiles: resolution (all
16x16, nothing upscaled), tiling/sharing, contrast, UV density (the
uniform 16-texel/m law, re-verified), the palette-fallback population
(230 models, 0 of them weapons - all bound this round), pixel-identical
duplicates (1 legacy pair, documented) and the assignment map.

Fixed: **block 209 `abyssal_seabed_rock`** now carries its own
`abyssal_seabed` tile (authored through the texture grammar: silt basalt,
cold sediment veins, shell scatter) - it had been borrowing the
`abyssal_chitin` ORE texture, the missing-S3-seabed defect from the brief.
A proposed S4 deck de-duplication was **reverted**: the R8-locked `r8c3`
contract pins block 210 to `spire_ceramic_tile` (an explicit earlier
audit fix outranks de-duplication); the authored-but-unshipped
`spire_ceramic_deck` tile is preserved with its source for a future
contract change. The studio-mapped art on blocks 123/188/189 is the
designed asset_registry translation, not misassignment.

## 5. Genuine model variation (COMMIT 5)

The ten ROUND 11 stage models shipped `_2`==`_3` byte-identical (the
ground-species duplicate convention). Five `_3` **variant specimens** were
authored through the established model grammar (sources under
`scripts/round12/assets/boxmodels/`, checked through the real CLI, all
PASS, compiled exports + GLB/OBJ/preview artifacts preserved):
twin-fork dendrite crown, twin-vent glass chimney, broad-crown lattice
arbor (re-worked after the VLM called its first crown "scattered debris" -
denser crown core + connector bars), snapped-fork tuning spire, Y-branched
conduit column. Same species colour sets (the R11 sidecars bind every
face of every variant), genuinely different silhouettes - locked by the
new `r12 stage models` check (pairs must differ), 133 cuboids total
(was 114, count pin updated with the reason in-source).

The five **broken armor pieces** with no model file (charter_shift mk1
chest, mk2 head, mk2 chest; vanguard_sluice mk1 chest; bathysphere mk3
chest) were re-authored through the model grammar in the sets' own design
language, shipped, un-flagged in armor.json, and registered - 60/60
pieces now register (was 55), verified by the suite. VLM: *"all five read
as complete, enclosed volumes... plausible for a chest rig"*.

The ~15 pre-R11 ground-species pairs and the valkor/valkor_boss legacy
twin remain duplicates **by their own shipped convention** (documented in
the manifest), as do the three armor `_copy` stale files (still flagged
broken/hidden).

## 6. Established systems preserved (the regression battery)

| Gate | Result | vs ROUND 11 |
|---|---|---|
| HeadlessTest | **1526 passed, 0 failed** | 1526/0 (every count-pin change documented in-source) |
| BootProbe | **377 classes, integrity OK** | 377 |
| Fix1Battery / Fix2Battery / TurretCrashBattery | **20/0, 13/0, 20/0** | identical |
| Studio-Engine parity gate | **PASS** | now 263+13 boxmodels, 32+1 structures, all IDENTICAL |
| Worldgen placement A/B | **3/3 seeds IDENTICAL** (SHA-256-equal worlds) | identical |
| R9 cell-exact E2E | **FAILURES=0** | socket expectation updated to the corrected entity-anchor semantics |
| florabridge selftest | **PASS (2860 tris)** | identical |
| GLGate classic (visual) | **see the final run log** | bosses/machines/UI/settings/light/flora phases untouched |
| GLGate bossdoc mode | **10/10, GL errors 0** | new, additive |

R8 UV projection, R9 spatial contracts, R10 parity/terrain/keybinds,
R11 flora pipeline and reference dumps, the production tree structures,
the one-shot-saves discipline (all test worlds are scratch copies), and
the r8c3 locked contract were preserved - one proposed change that
violated the locked contract was reverted within the round.

## 7. Final evidence

- `R12_boss_sheet_{A,B}_{before,after}.png` - all 8 canon bosses, 8 views
  each, captured before and after the fixes through the real renderer.
- `R12_weapon_viewmodels.png` - the 9 in-hand canon viewmodels in-engine.
- `R12_weapon_sheet_{before,after}.png` - all 49 weapon rigs before
  (borrowed block art) vs after (dedicated tiles).
- `R12_variation_sheet.png` - the five variant specimens, the five
  re-shipped armor pieces, and the two hounds side by side.
- `R12_VISUAL_INVENTORY_MANIFEST.md` + `.csv` - the asset-by-asset
  coverage with the genuinely-missing list.
- `R12_TEXTURE_COVERAGE_REPORT.md` - the per-material measurements.
- Sources preserved: `.tex` texture sources + recipes + material maps,
  `.model` variant/armor sources + exports + GLB/OBJ/preview artifacts.
- `STRATA_R12_PLAYABLE_LATEST.zip` + `SHA256SUMS.txt` - the working
  project with this report; the sums quote THIS artifact's own entry
  count (the R11 lesson).

**Definition-of-done check.** The important asset classes now carry
distinct materials (20 dedicated weapon tiles; the S3 seabed; boss
signature glow), coherent identity (weld_hound off its twin; variant
specimens per species; the 5 armor pieces complete), correct anchoring
(80 entity rigs centred and rotating on their axes), readable signature
mechanics (valkor's pipes visible where the weakpoints live) - and every
claim above is backed by an in-engine capture or a live-object dump, not
by a headless pass alone.
