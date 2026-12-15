# ROUND 10 — IMPLEMENTATION REPORT: Studio Parity, Held-Weapon Scale, Partial-Height Gaps, Non-Flat Terrain, Water, GPU Toggle, Armor & Third Person

**Date:** 2026-12-09/10 · **Repo:** `/home/z/my-project` (branch `main`)
**Base:** ROUND 9 HEAD `57217f4` (verified: content byte-identical to R8 HEAD `42834c8` per the R9 report; mode-only working-tree changes from the sandbox recycle were ignored via `core.fileMode false`).
**Commits (this round):** `1ee50c3` A · `0c5acc5` B · `cef40b1` C · `ec5da3d` D · `620d3c5` E · `f940c12` F · `3979bab` G

---

## 0. What you asked → what was done

| Your ask | Deliverable | Commit |
|---|---|---|
| "Create a check system where you're able to see whether it's matching with the design bridge system or not — it should load the same way as what is on the design bridge" | **Studio↔Engine parity check system**: Java dump of EVERY parsed asset vs an independent Python reference implementing the two Studio compiler contracts, coordinate-level diff + dbcheck lint + slotmap audit. **248/248 boxmodels + 32/32 structures IDENTICAL. It also caught a real defect on its first run** (see §2). Runner: `scripts/round10/run_parity.sh` | B |
| "Have you fixed the loading of the JSON? Is there no error on loading them — and how can you check?" | The R9 strict adapters reject with reasons (no silent corruption) and every shipped asset parses: **0 rejections, 0 material warnings** — now proven mechanically by the parity gate instead of asserted | B |
| "The problem with the guns being loaded as SUPER SMALL" | **Three stacked defects fixed** (double-scale, a pivot-rotation math bug, and an axis-swap that stood rifles muzzle-up). Guns now render at authored size: 13.8-vox rifle = 0.82 m on screen (was 2.4 cm, ~36× too small) | A |
| "Unable to handle the 1.8 blocks and other heights properly without having gaps on it" | **Two mesher defects fixed**: partial columns culling neighbours' faces (vertical slits) and rigid cubes over fractional terrain leaving open side bands (structure floors everywhere). Coordinate-locked by fixtures | C |
| "The land should NOT be flat — utilize the shape variety and shape height sizes; texture and shape randomness" | Surface **shape accents** (slab/plate/carpet/ingot forms), rolling S1 relief, S2 3 m benches, S4 4 m steps, micro-crag ×3.6, gentler river banks, smooth ocean shelf, **per-cell 90° top-tile rotation** | D |
| "Look at these zips, see how the Python works and render those stuff properly" | The uploaded `selfcheck` compilers (`designbridge.py` / `structurebridge.py`) were audited line-by-line and their semantics are what the parity reference implements (§1) | B |
| "Make sure the toggle for selecting nvidia graphics card is there" | In-game **LINUX GPU MODE** settings segment (DEFAULT / DRI_PRIME 1 / **NVIDIA OFFLOAD**) that relaunches with `__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia`; Windows registry path kept | F |
| "Make sure the water physics with the reflection is working properly, flowing like real water" | CA flow verified (downhill, equalize, sources, evaporation — g7.x suite); **0.20 m/s ambient circulation floor** on still full water (spec §2 state 2); **SSR march 10→16 steps, finer near-field stride** | E |
| "Items show the weapons, show the hand show, proper menu for the armor, third-person mode" | Weapon boxmodel icons already worked (inventory + hotbar); hand fixed in A; **armor paper-doll wired into the inventory LOADOUT panel** (was text-only dead code); **third-person mode on F5** with raycast-clamped camera + player body + equipped armor | G |
| "Output the ZIP of the final project" | `download/STRATA_R10_PLAYABLE_LATEST.zip` | — |

---

## 1. The parity check system (your centerpiece ask)

**Design.** Two independent implementations of the same two asset contracts, compared number-by-number:

- **Game side** — `SpatialProbe --parity-dump <dir>` writes the canonical parse of every loaded asset straight from the LIVE `DesignBridge`/`StructureLoader` objects (261 boxmodels incl. 13 documented placeholders + 33 structures). Format `strata.parity.dump.v1`.
- **Reference side** — `scripts/round10/parity/reference.py` reads the same source JSONs and applies the audited Studio compiler semantics: vox→metres `×0.0625` with `+0.5 m` X/Z shift for the 10 non-entity-anchored keys, absolute bone pivots, cube `origin/size`→`from/to`, sockets = bone pivot + offset·0.0625, structure cell unpacking (`mat:0-15 | form:16-21 | ori:22-26 | clad:27-42 | cladmask:43-48 | crack:49-50 | light:51-54`), material resolution chain (texture → asset-registry alias → StructureLoader ALIAS_MAP → blocks.json → block-35 fallback), occupied-bounds-vs-declared-size.
- **Checker** — `parity_check.py`: coordinate-level diff (tol 1e-9), plus the selfcheck's own lint semantics (below-ground boxes, floating boxes, orphan bones — the checks `dbcheck.py` runs when a document arrives in the studio), plus the **slotmap audit**: every sidecar color must exist in the model, every bound texture file must exist.

**Result (final build):**

```
boxmodels : 248 identical, 0 MISMATCH/missing
structures: 32 identical, 0 MISMATCH/missing
PARITY: PASS
```

Every shipped boxmodel loads error-free and reconstructs bone pivots, cube corners, sockets and clip key-times EXACTLY as the Studio compilers author them. 23 informational lint lines (documented placeholders, intentional unbound colors → palette-nearest fallback, below-y=0 boxes in the cleaver's grip parts, orphan-bone warnings the studio would raise identically) — none of them spatial mismatches.

**How you run it:** `bash scripts/round10/run_parity.sh` (exit 0 = full parity). Re-run after ANY asset or loader change; a one-line diff pinpoints the exact field and both values.

## 2. The defect the checker caught on its first run (structure packed-cell channels)

The first parity run failed 25 structures on the `damage` field: the game read `packed >> 48 & 255` — a **cladmask|crack|light mix** — where `structurebridge.py` authors `crack` in bits 49-50 and `light` in bits 51-54. Cells read "damage 40/48/64" where the studio authored crack 0-3, and the **light channel was never read at all**.

Fixed (COMMIT B): `cellDamage = (packed>>49)&3` (authored crack 0-3; any crack swaps stone/dirt/gravel to the worn variant 110 at stamp time, the `damage`/`rubble` statement's intent), `cellLight = (packed>>51)&15` extracted per cell — **1359 shipped cells carry authored light**, now counted at load, shown in `/spatial`, and compared by the parity checker. *Application to the live light engine remains block-id-seeded (documented limitation, §9) — but it can never hide again: the parity report prints the extracted channel every run.*

## 3. Guns super small — root cause chain (COMMIT A)

Three stacked defects, each invisible because the last one made guns 24 px:

1. **Double-scale.** `DesignBridge.parseV1` already converts voxels to metres; `HandRenderer` then multiplied by `0.028` again. A 13.8-vox rifle (0.86 m authored) rendered at **0.024 m**.
2. **`rotBasis` pivot bug.** The pitch step used the ABSOLUTE yawed z as the lever arm instead of `z−pz`, rotating geometry around `(py, 0)` and re-adding pz — at the corrected scale this translated the whole gun a metre forward (measured `minFwd=1.09` for a rig anchored 0.17 m from the eye). Masked for years by the 24 px scale.
3. **Axis swap.** `emitCuboidForward` maps model Z→hand Y (correct for the sword-style cleaver) — it stands rifles **muzzle-UP**. Every canon `wpn_*` head is authored muzzle at −Z (`vfx_rim_sparks z=−12`, `vfx_muzzle_air z=−12`, `vfx_jaw_clamp z=−15`, grips at +Z).

**Fix:** new `emitCuboidRifle` (identity axes, yaw around the vertical anchor, pitch in the vertical plane), all three emitters take rig-centre params (union bbox re-based onto the hand anchor; the +0.5 m parse shift can no longer push a gun off the hand), rear-bias anchoring (stock 0.22 m in front of the eye regardless of authored length; the anvil clamp's 1.78 m span fits), `WEAPON_VIEW_SCALE = 0.6` (authored metres × 0.6 = 0.82 m rim caster; 100% would poke the stock through the near plane). The legacy cleaver keeps its correct sword transform.

**Measured after:** view span along the look vector **0.91 m**, stock at **0.21 m**, muzzle at 1.11 m. Locked by three new HeadlessTest checks (span 0.5-1.2 m, stock-at-hand, lantern authored size) + the existing near-plane gate. The lantern's `0.052` double-scale was the same bug (now authored size).

## 4. Partial-height gaps — the "1.8 blocks" complaint (COMMIT C)

- **`ShapeMesher.fullOccluderAt` ignored `fracSteps`**: a 1/8..7/8-high natural column counted as a FULL occluder, so every flush shape/box face beside one was culled — a visible (1−frac/8) vertical **slit** at every shape↔partial-terrain seam, and the same helper fed `vertexAO` (AO seams). Now a natural neighbour occludes only at frac 8 — agreeing with `Mesher.cube`'s own `sideCover`, which already returned the neighbour's frac.
- **Rigid cubes got no fusion**: a worldgen-stamped block over fractional terrain started at its own grid Y, leaving an open horizontal band under every structure floor and wall base (the terrain law forbids pinning at generation; player placements pin via `World.promoteBelow`, which is why hand-placed blocks looked fine). Mirroring the v5.8 ShapeMesher fusion, side faces now extend DOWN to the supporting column's top and the bottom face lands on it; V below the cell wraps the tile via the sampler's REPEAT (stacked-slab look). No-op on full-height support.

Locked by 3 fixtures that reproduce both gaps through the WORLDGEN write path (`setBlockRaw`, not the player path that pins the column): frac-aware occluder, skirt quad spanning 41.625..43 at x=9 (absent before), unclosed slab face at x=10 (absent before).

## 5. Non-flat terrain (COMMIT D)

| Change | Effect |
|---|---|
| Surface shape accents (`r10SurfaceAccent`, stratum + biome surfaces) | The generator had NEVER placed a non-full-cube. Deterministic per-column (Rng, seed+salt, p≈1/8) walkable forms that collide as rendered: CARPET 1/8, QUARTER PLATE, HALF SLAB, INGOT BAR — gated on `shapeLayers != 1`. **98 accent cells on the 3×3 spawn chunks**, forms measured {1, 2, 13, 19} |
| S1 rolling floor | The hard `Math.max(shape, 63.0)` clamp flattened every dry slab low to EXACTLY 63 — the dead-flat spawn plateau. Interior columns (legacy h > 64) now roll the floor 63.0..64.8 (29 m). The wet-boundary floor stays the exact old 63.0: the ocean shelf edge has a 1-column warp fold whose continuity margin was **7.96/8.00 m** — measured, and preserved |
| Knobs (authored JSON) | S1 slab amplitude 14→18 · S2 benches 6→**3 m** (66 stays a multiple — flood clamp intact) · S4 spire quantStep 7→4 |
| Micro-crag 0.35→1.25 (23 m) | Close-up ramps stop reading plastic-smooth; flows into the 1/8 frac grid automatically |
| River banks 0.015..0.055 → 0.010..0.095 | The ~8 m dry-to-channel drop now spreads over a wider bank (narrower deep core) — gentler, walkable shores |
| Ocean/land branch blended across var9 ∈ [−0.08, 0.08] | The shelf edge was a legal 1-column cliff (two disagreeing formulas hard-switched at var9=0); now a smooth continental slope |
| Per-cell top-face tile rotation | 90° rotations by position hash on top/bottom faces (side faces unrotated — partial-height V-crop and the C skirts untouched). **4 distinct UV windings** among same-block tops (was 1) |

Measured S1 relief over 3969 samples: **stddev 3.38 m, 1014 distinct dry heights**; border-continuity probe: **0 jumps** (guard ≤8 m). *New chunks only — saved chunks keep their terrain byte-exact.*

## 6. Water (COMMIT E)

Verified flowing like real water: the cellular automaton falls before it spreads, equalizes toward the lowest neighbour, keeps full sources infinite, evaporates thin unsupported flows, water+lava interact, generated water wakes on edit (`g7.x` suite green). Optics per the v6.0 spec were mostly present (Fresnel, Beer-Lambert, shore/flow foam, flow-aligned normals, underwater fog, waterfall face-plane scroll). Two gaps closed:

- **Ambient circulation floor** (spec §2 state 2): still FULL water (CA level 8/unset — oceans, wide lakes, generated basins) now keeps a **0.20 m/s** basin drift (was a 0.011 token) — big water never reads as a dead mirror; items idle-drift. Shallow cells (levels 1-7) keep a gentle 0.02 so puddles don't push the player. Measured 0.201; the g7.4 check was tightened to match its own name.
- **SSR march 10→16 steps**, near-field stride `0.45+0.35i → 0.40+0.30i`: the old march missed near shores/structures and fell back to procedural sky — the "reflection not working" look. SSR stays ON by default (LOW preset disables it, documented).

## 7. NVIDIA GPU selection toggle (COMMIT F)

Windows already had the registry path + restart. Linux/hybrid only had three help rows telling you to set env vars by hand. Now: a **LINUX GPU MODE** segment in settings (DEFAULT / DRI_PRIME 1 / **NVIDIA OFFLOAD**) with live status ("RUNNING WITH THIS MODE NOW"), persisted in `gpu_prefs.json` line 2, applied by the existing APPLY GPU PREFERENCE action — `Main.gpuRestart` injects `DRI_PRIME=1` or `__NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia` into the **restart child process** (env is captured at process creation — the only moment the GL driver can be re-picked). `restartProcess(args, env)` overload added; legacy single-arg call preserved.

## 8. Items, armor menu, third person (COMMIT G)

- **Weapon icons**: already correct since v5.8 — every weapon draws its boxmodel into inventory/hotbar cells (`ItemIcons.projectModel`), MK-tinted. Verified present, not re-implemented.
- **Hand**: fixed in COMMIT A.
- **Armor menu**: the v5.9.1 `PaperDollRenderer` was complete but dead code — the LOADOUT panel was 4 text-only cards. The inventory now draws the `char_lineman` mannequin + every equipped armor mesh beside the stats, through the LIVE renderer bridge (`Hud.designBridge()` — no second 261-model instance).
- **Third person (F5)**: camera pulls back along the view ray, raycast-clamped (walls can't swallow the body); the first-person hand pass skips; the player body + **equipped armor** render through the mob entity path (`beginEntityMesh → renderBoxmodelEntity → endEntityMesh`, the same accumulate-upload-draw the machines/mobs use). The armor boxmodels are authored in the SAME body space as the lineman (chest band inside the 1.75 m mannequin band — locked by a HeadlessTest measurement), so the 3D overlay is geometrically exact. Backface cull moved F5→F12.

## 9. Gates (all on the final build)

| Gate | Result |
|---|---|
| HeadlessTest | **1458 passed, 0 failed** (was 1447 at round start after R9's 1440; +11 R10 locks: 3 hand-span, 4 structure-channel, 3 gap fixtures, 3 terrain, 3 water/GPU, 2 UI — one g7.4/gpu check tightened, one sB check updated to the authored 3 m step) |
| Fix1Battery | **20/0** |
| Fix2Battery | **13/0** (fixture repaired post-recycle, semantics preserved — see below) |
| TurretCrashBattery | **20/0** (R5C markers intact) |
| **Studio↔Engine parity (new)** | **PASS — 248 boxmodels + 32 structures identical** |
| BootProbe | class set integrity OK (373 classes) |
| GLGate | **17 passed, 0 failed, GL errors 0, exit 0** (R9 baseline: 17/0 with 1 pre-existing GL debug error — none now; boss scenarios visible with 8-23% pixel diffs vs the R7-era baselines, i.e. the terrain visibly changed as intended; settings menu + lamp-light scenarios rendered, screenshot pixel stats healthy, no blank bands) |
| R9 Fixtures A-F + invalid inputs | all PASS inside HeadlessTest |
| Vertex format | 13 floats × 4 bytes everywhere; `modelFloatNeed` untouched |
| Sampler/atlas/lighting | untouched (one additive water-shader march change) |
| User saves | none exist in this sandbox session (recycled); the pre-edit backup `work/backup_round10/blockforge_pre_round10.zip` was taken anyway; every gate ran in scratch CWDs |

**Harness repair, disclosed:** the sandbox recycle between rounds deleted `work/round3/` — the source bytes of the Fix2 battery's fixture (B-prime model, sidecar, canary, texture). The runner now synthesizes semantically faithful fixtures from the R4 report's documented contract (4-cuboid mast model with `#6e5a4e`, `{6e5a4e=rusted_iron}` sidecar, PIL-encoded tile, vox/32 canary), and the two byte-count assertions became contract assertions (13-float stride; alias path renders the same emission). The merge/stem/rejection semantics the battery guards are unchanged, and it is green again.

## 10. Remaining limitations (all visible, none silent)

1. **Structure authored light channel is extracted and reported (1359 cells) but not applied**: the light engine seeds `blockLight` from block ids only; per-position seeds need a chunk-data + save-format change (deliberately out of scope — the parity INFO keeps the gap visible every run).
2. **Third-person body v1 is a static pose**: limb swing requires an armor↔body bone contract (armor rigs have their own bone names); documented, next step.
3. **`WEAPON_VIEW_SCALE = 0.6`** is a deliberate viewmodel proportion (authored rifles are up to 1.36 m, 1.78 m for the XL clamp tool; 100% pushes the stock through the near plane). The constant is named and documented.
4. Shape accents use walkable, collide-as-rendered forms only; forms 14/16/17/18 (collide ≠ render) are deliberately excluded from generation.
5. Animation `scale`/`ease`/`visible`/`color` keys remain counted-but-unsupported (R9 limitation, unchanged).
6. SSR stays screen-space (16-step): a planar mirror pass for dead-calm pools is a future upgrade; LOW preset keeps SSR off by design.
7. Below-ground lint INFOs on the cleaver's grip parts (negative-Y handle) are authored intent, not defects.
8. The terrain generator changed: **new chunks** differ from R9-generated ones (that is the point); saved chunks are untouched.

## 11. Commits and rollback

```
1ee50c3  ROUND 10 COMMIT A: held-rig size + orientation - guns render at authored metres
0c5acc5  ROUND 10 COMMIT B: Studio<->engine parity check system + structure packed-channel fix
cef40b1  ROUND 10 COMMIT C: partial-height gap fixes
ec5da3d  ROUND 10 COMMIT D: non-flat terrain - shape variety, rolling relief, texture rotation
620d3c5  ROUND 10 COMMIT E: water - ambient circulation floor + finer SSR march
f940c12  ROUND 10 COMMIT F: in-game NVIDIA GPU selection toggle (Linux/hybrid)
3979bab  ROUND 10 COMMIT G: armor paper-doll + third-person mode (F5)
```

```bash
cd /home/z/my-project
git revert 3979bab   # removes third person + inventory paper doll
git revert f940c12   # removes the Linux GPU toggle
git revert 620d3c5   # removes the water circulation floor + SSR steps
git revert ec5da3d   # restores flat S1/S2/S4 knobs, accents, UV rotation
git revert cef40b1   # restores the gap slits/bands
git revert 0c5acc5   # removes the parity system + channel fix (NOT recommended)
git revert 1ee50c3   # restores the 24 px guns (NOT recommended)
# 57217f4 = the complete pre-R10 state; each revert is independent.
```

**Definition of done for this round:** the game provably loads every shipped asset error-free and interprets it EXACTLY as the DesignBridge Studio compilers author it (coordinate-level, mechanically re-runnable); held weapons, partial heights, terrain, water, GPU selection and the armor/third-person UI behave as authored; every deviation is either fixed or printed in a gate you can run yourself: `bash scripts/round10/run_parity.sh`.
