# ROUND 12 TEXTURE COVERAGE REPORT - every atlas material, measured

Scope: **106 shipped PNG tiles** under `resources/textures/`
(85 game textures + 20 dedicated ROUND 12 weapon tiles + the new
`abyssal_seabed` S3 trench-floor tile + 4 atlas bookkeeping files).
Companion data: `R12_VISUAL_INVENTORY.csv` (per-texture rows),
`scripts/round12/out/inventory.json`.

## 1. Resolution and format

- All 106 tiles are **16x16 RGBA** - the locked engine law
  (`blocks.json tileSize: 16`, `tileVoxels: 16` on every materials
  manifest). All conform.
- No texture was upscaled this round: the 21 new tiles are authored AT
  16x16 through the DesignBridge texture grammar (`.tex` sources,
  recipes and material maps preserved under
  `scripts/round12/out/wpn_textures/`); the pixel-art/voxel aesthetic is
  unchanged.

## 2. Repetition and tiling

- 0 block textures are referenced by 4+ blocks (shared art
  families). Largest shares:
  - `soot_basalt_masonry`: 2 blocks (soot_basalt_steel, soot_steel_plate)
  - `spire_ceramic_tile`: 2 blocks (spire_ceramic_tile, spire_ceramic_slab)
  - `warm_lantern_glass`: 2 blocks (grid_lamp, charter_lamp)
  - `weathered_cobblestone`: 1 blocks (cobblestone)
  - `weathered_timber_bark`: 1 blocks (log)
  - `overgrown_canopy_leaves`: 1 blocks (leaves)
- Regional stratum surfaces: S1 `moss_concrete_deck` (dedicated),
  S1 under `mossed_concrete` (dedicated), S2 `quarry_basalt_bench` (procedural
  `layers` paint), S2 under `slag_crust` (dedicated), **S3
  `abyssal_seabed_rock` now carries its own `abyssal_seabed` tile** (was
  borrowing the `abyssal_chitin` ORE texture - the missing-S3-seabed
  defect), S4 `spire_ceramic_slab` shares `spire_ceramic_tile` with block
  186 **by the ROUND 8 locked contract** (`r8c3` test: 210 stem is
  spire_ceramic_tile; the R8 audit established that binding deliberately -
  a proposed S4 deck de-duplication was reverted this round to honour the
  locked fix), S5 `rift_shear_rock` (procedural speckle).
- Per-face UV law: one full tile per block face via the shared R8 planar
  projection (uv = voxel/16); per-block texture ROTATION and shape accents
  (ROUND 10) already break the repetition grid on regional surfaces.

## 3. Contrast and material differentiation

- Tile luma contrast (std dev): measured per texture in the CSV rows.
  - Lowest (near-flat, intentional emissive/glass fills): `wpn_glow_optic` (0.9), `slag_crust_vent` (3.2), `industrial_floor_grate` (3.8), `wpn_grip_cedar` (4.3)
  - Highest (organic/stone detail): `voltage_strip_panel` (75.3), `untitled_7d59` (73.6), `untitled_model_7d59` (73.6), `loom_optic_socket` (73.0)
- Material families now visually distinct at the weapon tier: brass
  (warm #c79a4b-base tile) vs gunmetal (cool #3a3f45 bolt-dot tile) vs
  blued steel vs painted rust vs cedar grip vs 7 emissive channel tiles -
  replacing the previous single borrowed block tile per 12-LUT row.

## 4. UV density

- The engine law is uniform: 16 texels per metre on every face of every
  block, kit cuboid, structure cell and weapon face (tileVoxels: 16 in
  every shipped materials manifest; the R10 weapon-texel audit verified
  integral texel spans on all 49 rigs - unchanged this round, re-verified
  by the 1526/0 suite).

## 5. Unintended palette fallback

- Population: 230 of 258 boxmodels carry cube colours >60 RGB
  units off the nearest 12-LUT row with no materials sidecar (the flat-
  colour snap population - mostly props whose authored hue sits between
  LUT rows).
- **Weapons: 0** - all 49 rigs now carry strata.materials.v1 sidecars
  binding every one of their 39 authored colours to a dedicated tile
  (live-object proof: WeaponMaterialProbe dump, 20 distinct layer triples,
  zero block-art fallbacks).
- **Bosses: signature parts fixed** - the off-LUT #71c6d8/#fff0a6/#ffd9a0
  glow cubes on bramble/ophir/solis/furnace-lord re-bound to exact-LUT
  emissive hexes (ROUND 12 COMMIT 2).
- Remaining drift lives in prop/machine rigs rendering deliberately flat
  (Law 4) - listed per-model in `inventory.json` (`pal_dist_max`).

## 6. Duplicate / pixel-identical textures

- 1 duplicate group(s):
  - untitled_7d59 == untitled_model_7d59
- `untitled_7d59.png` == `untitled_model_7d59.png`: the junk-named pair
  blocks 144/145 both bind. Renaming/retiring shipped block art would
  change block identities mid-stream; recorded as legacy naming debt
  (blocks 144/145 are themselves `untitled_*` named), left for a
  content-naming round.

## 7. Texture assignment map (blocks -> tile), changes this round

- **block 209 `abyssal_seabed_rock` -> `abyssal_seabed`** (was
  `abyssal_chitin`, shared with the voidsteel ORE block 184): the S3
  regional floor now has seabed art - the missing S3 abyssal seabed
  texture from the round brief. Authored through the DesignBridge texture
  compiler; source + recipe + material map preserved.
- block 210 `spire_ceramic_slab`: proposed de-duplication REVERTED - the
  R8-locked contract (`r8c3`) pins it to `spire_ceramic_tile`.
- `brushed_brass`(123)/`mag_rail_plate`(188)/`buried_conduit`(189)
  studio-mapped art (`transformer_coil_face`/`cast_iron_plate`/
  `cast_concrete_brut`) is the DESIGNED v5.9 studio->engine translation
  (asset_registry texture_aliases), not misassignment.
- `grid_lamp`(190)/`charter_lamp`(192) share `warm_lantern_glass` (on-
  state glass); `grid_lamp_off`(191) alone carries the distinct
  `loom_optic_socket` dead-state art - consistent lamp-family design.

## 8. Flora material quality

- All 34 boxmodel flora-carrier species bind strata.materials.v1 sidecars
  (verified by the R11 stage-model checks; the 10 ROUND 11 stage models
  bind their base-species textures); the 4 organic mesh species bind
  per-triangle authored textures with the documented header-line law
  (R11). Structure materials resolve 100% to real blocks through the
  3-step chain (zero block-35 fallbacks). No unbound flora materials
  were found this round.

## 9. Boss material differentiation

- Anchor-boss signature parts now render as LUT-exact emissive channels
  (optic cyan lamp eyes/slots, cyan dorsal capacitors, cyan mirror
  petals + amber core, amber furnace belly) - ROUND 12 COMMIT 2,
  VLM-verified on the turntable captures (`R12_boss_sheet_*_after.png`).

## 10. Regional surface texture quality

- The two texture-backed regional floors that read as 'one repeated
  tile' were addressed where contracts allowed: S3 received a dedicated
  seabed tile (deep silt veins + shell scatter); S4's shared binding is
  the R8 contract; S1's are dedicated; S2/S5 are procedural paints by
  design. Per-block rotation + R10 shape accents remain the primary
  repetition breakers.