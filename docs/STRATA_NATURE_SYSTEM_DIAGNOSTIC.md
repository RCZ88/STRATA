# STRATA NATURE SYSTEM — DIAGNOSTIC & OPERATOR REPORT (1.0.2, 2026-12-17)

Answers the operator question: "where is the tree-generating / nature-plants
stuff, and is it actually in the game?" Short answer: YES — it shipped in
v5.8/v5.9 and is regression-proven. This report says exactly what exists,
where it lives, and what each check proved.

## 1. What the system is

The nature layer is three cooperating pieces:

1. **RegionFlora** (`bf/world/gen/RegionFlora.java`) — the per-region nature
   plan, driven by `worldgen/region_flora.json`. It decides WHICH species
   spawn in WHICH stratum/sector, at what size cohort, and stamps them into
   chunks during generation.
2. **StructureLoader** (`bf/world/gen/StructureLoader.java`) — loads the
   multi-metre tree/landmark structures (`strata.structure.v1` JSONs in
   `src/main/resources/structures/`, 32 files) and stamps the M/L/XL trees.
3. **DesignBridge flora meshes** (`strata.flora.v1`) — the 8 wind-animated
   plant meshes (ashen_bloomthorn_shrub, cap_shelf_mosslet,
   cedar_refinery_stand, grove_duskcap_fern, conduit_mycelium_column,
   rebar_weeping_cedar, wind_iron_pine, ...) with Studio-verified geometry.

## 2. The tree plan (the "tree generating hashing" the operator asked about)

- **6 canonical tree families**: sluice_cedar, spire_cypress, cinder_banyan,
  abyssal_mangrove, conduit_strangler, rift_helix_banyan.
- **4 bent size cohorts per family with the canon -3/2 self-thinning law**:
  `_s` 45% of spawns (2-4 m boxmodel PROP), `_m` 35% (7-10 m structure),
  `_l` 15% (13-17 m structure), `_xl` 5% (22-32 m structure).
- **22 ground species** (flora / calciform / litho / anomaly families) with
  28 `_2`/`_3` boxmodel variants; ground species stamp the generic
  `flora_prop` carrier block (id 241) and the 6-bit shape variant selects the
  species boxmodel via `DesignBridge.FLORA_PROP_MODELS[variant]`.
- **Under-Shelf band** (Y < 55, any stratum) swaps to its own pool: conduit
  stranglers, wall-graft listeners, mycelium columns, arc ferns.
- **Placement hashing**: species anchors are salted deterministic
  (`FLORA_SALT = 517823`, `GROUND_SALT = 770017`) — same world seed always
  regrows the same nature, with anchors excluded from T1-T4 building
  footprints plus a 1-column transition ring around every reservation.
- **5 stratum plans, 3 sector overrides, 14 sectors resolved**; Stratum 5
  (Rift) is intentionally `postRelease: true` and gated OFF in the 1.0 build
  so no rift species leaks into 1.0 pools (by design, not missing).

## 3. Is it actually in the shipped game? Proof from the 1.0.2 regression run

Live console output of the shipped build (`HeadlessTest`, 1931/0 green):

```
[structures] 33 landmarks loaded: [... tree_sluice_cedar_m/l/xl,
  tree_spire_cypress_m/l/xl, tree_cinder_banyan_m/l/xl,
  tree_abyssal_mangrove_m/l/xl, tree_conduit_strangler_m/l,
  tree_rift_helix_banyan_m/l/xl, flora_conduit_mycelium_column,
  flora_rebar_weeping_cedar, flora_wind_iron_pine, litho_*, anomaly_*]
[region-flora] 5 stratum plans, 3 sector overrides, 14 sectors resolved
PASS  no void holes under trees/terrain
PASS  trees supported by ground (logs=450 forestCandidates=0)
```

Plus the r11 flora mesh battery: every flora mesh loads, rebuilds
**float-exact** against the Studio reference (triangles, colours, per-part
kinds/ids/tri-ranges), reaches the ground band, resolves every triangle to
an atlas layer, and honors the zero-allocation kit contract
(`floatNeed == triangles*39`). The boxmodel band is untouched
(`tree_sluice_cedar_s` still variant 0).

## 4. How to SEE it in-game in 30 seconds

1. Boot a NEW WORLD, walk out of the spawn shelter.
2. Cedar/cypress forests dominate green sectors (S1-S2); look for the
   self-thinning pattern: many small props, a few giants.
3. Dig below Y 55 (Under-Shelf) — the flora swaps to stranglers/ferns.
4. Storm weather makes the wind meshes visibly sway (strata.flora.v1).

## 5. Honest gaps (by design, not defects)

- Stratum 5 (Rift) flora is deliberately post-1.0 and gated off.
- Kelp understory is present in plans; deep-ocean flora expansion continues
  with the S3 ocean work (swim/O2 systems already live — see the combat and
  completion reports).
