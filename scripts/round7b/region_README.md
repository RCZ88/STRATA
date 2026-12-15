# ROUND 7B-c — Region texture provenance & identity audit (STRATA / blockforge)

Scope: region-specific blocks/surfaces/materials that are supposed to have different
textures — provenance + identity verification. **Everything here is read-only on
`blockforge/`**; all outputs land under `work/round7b/region/`.

## Region system (definitions)

- Strata rings: `blockforge/src/main/resources/worldgen/strata_layout.json` (5 strata;
  ring geometry seed-INDEPENDENT; trench sectors force stratum 3).
- `stratumAt(x,z)`: `blockforge/src/main/java/bf/world/gen/StrataLayout.java` L239-243
  (radius ring via `ringStratum` L180-195 + `trenchMask` L401-432).
- Named sectors per stratum: `blockforge/src/main/resources/worldgen/sectors.json`.
- **Surface block assignment**: `blockforge/src/main/java/bf/world/WorldGen.java`
  `applyStratumSurface` **L553-612** — uniform-stratum gate (±24 in x,z), then
  stratum→(surface, under) block ids: **S1: 233/164, S2: 236/173, S3: 209/24,
  S4: 210/211, S5: 213/24**. Legacy biome surfaces (`applySurface` L415-505) apply
  where the stratum gate fails (river/beach/edges).
- Region flora identity (per-stratum palette intent text): `worldgen/region_flora.json`.
- Asset intent roles: `worldgen/asset_registry.json` (`textures[]`, `texture_aliases`).

## Pipeline (block → stem → PNG → atlas cell)

1. `blocks.json` (`src/main/resources/blocks.json`) `textures.*.texture` with
   `paint:"png"` → parsed by `BlockRegistry.Tex` (`bf/game/BlockRegistry.java` L573-610).
2. Stem → PNG: `Atlas.loadPngTile` (`bf/gfx/Atlas.java` **L151-163**):
   **CWD `textures/<stem>.png` first, else classpath `/textures/<stem>.png`**.
   Production CWD is `blockforge/` (launcher `play-linux-mac.sh` L19) — and
   `blockforge/textures/` does NOT exist → **classpath wins every key** (no sidecar
   layer present; `blocks.json`, `textures/materials.txt`, `boxmodels/materials/` also
   absent from CWD, so the Round 4 FIX2 merges run with empty CWD lists).
3. Atlas cells: `Atlas.bake` (`bf/gfx/Atlas.java` L1138-1356): one cell per distinct
   block face + material stems (`materialStemList` **L1427-1471**, merge loop L1457,
   classpath stems L1475) + flat palette tiles. Cell→pixel content is what the GPU
   samples; the `--atlas` contact-sheet mechanism (`play-linux-mac.sh` L37-40 →
   `bf.debug.BootProbe.dumpAtlas` L268-331) is reused by the probe below.

## Reproduce

```bash
# 1) provenance: worldgen regions -> save sampling -> stem -> PNG -> hash
python3 /home/z/my-project/scripts/round7b/region_provenance_dump.py
#   -> work/round7b/region/provenance.json

# 2) atlas-cell bindings (compiles probe OUTSIDE the game tree, then bakes the
#    real atlas exactly like BootProbe --atlas and dumps per-region cells)
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/javac -encoding UTF-8 \
  -d /home/z/my-project/work/round7b/region/classes \
  -cp "/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:/home/z/my-project/blockforge/lib/*" \
  /home/z/my-project/work/round7b/region/src/RegionAtlasProbe.java
cd /home/z/my-project/work/round7b/region && /home/z/my-project/tools/jdk-21.0.13.1+2/bin/java \
  -cp "classes:/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:/home/z/my-project/blockforge/lib/*" \
  RegionAtlasProbe --cells-dir atlas_cells --sheet atlas_sheet.png \
  > dumps/atlas_probe_stdout.txt 2> dumps/atlas_probe_stderr.txt

# 3) ground truth per shot column (stratum + surface block the engine computes)
/home/z/my-project/tools/jdk-21.0.13.1+2/bin/javac -encoding UTF-8 \
  -d /home/z/my-project/work/round7b/region/classes \
  -cp "/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:/home/z/my-project/blockforge/lib/*" \
  /home/z/my-project/work/round7b/region/src/RegionGroundProbe.java
cd /home/z/my-project/work/round7b/region && /home/z/my-project/tools/jdk-21.0.13.1+2/bin/java \
  -cp "classes:/home/z/my-project/blockforge/build/classes:/home/z/my-project/blockforge/src/main/resources:/home/z/my-project/blockforge/lib/*" \
  RegionGroundProbe > dumps/ground_probe_stdout.txt 2>&1

# 4) identity matrix (file-sha / cell-sha / pixel metrics + diff images)
python3 /home/z/my-project/scripts/round7b/region_identity_check.py
#   -> work/round7b/region/atlas_cells.json, identity_matrix.json, diff_images/

# 5) A/B/C region screenshots under Xvfb (llvmpipe/software, diagnostic only)
bash /home/z/my-project/scripts/round7b/region_ab_shots.sh
#   -> work/round7b/region/shot_s1_overgrown_shelf.png, shot_s2_ashen_foundry.png,
#      shot_s4_fractured_spire.png, diff_s1..._s2....png, ab_shot_stats.json
```

## Key results (short)

- The user's save (seed **1337**) contains 134 chunks, **all Stratum 1** (the five S1
  sectors) within r≈192 of origin. All S1 sectors share one surface block
  (`moss_concrete_deck` → `shelf_moss_turf_3a4d.png`) **by design** — sectors carry no
  surface palette, only flora-density overrides (`region_flora.json` sectorOverrides).
- Stratum surfaces are genuinely different assignments (no file/binding collision):
  S1 `shelf_moss_turf_3a4d` (layer 297) vs S2 procedural `layers` (layer 300) vs S3
  `abyssal_chitin` (layer 273) vs S4 `spire_ceramic` (layer 274) vs S5 procedural
  `speckle` (layer 277).
- Two identity findings:
  1. **S3 surface `abyssal_seabed_rock` binds the `abyssal_chitin` PNG** — pixel/sha
     identical to block 184 `voidsteel_nodule_ore` and to the DesignBridge
     `abyssal_chitin` MATERIAL tile (layer 486). No dedicated seabed-rock texture
     exists anywhere on disk (class = identical-assignment defect at the block→stem
     boundary: `blocks.json` id 209 `textures.all.texture = "abyssal_chitin"`).
  2. **S4 surface `spire_ceramic_slab` shares `spire_ceramic.png`** with block 125
     `spire_ceramic`; a distinct `spire_ceramic_tile.png` exists (bound to block 186)
     and the two differ (mad 15.0/255) — same-family near-identical look.
- In-game A/B/C screenshots (llvmpipe, diagnostic) at S1 spawn / S2 (1200,300) /
  S4 (2400,500) show clearly contrasting terrain (mossy deck vs benched basalt vs
  pale ceramic), HUD-verified XYZ, pairwise frame diffs mad≈33-35/255.

See `work/round7b/region/summary.json` for the full machine-readable report.
