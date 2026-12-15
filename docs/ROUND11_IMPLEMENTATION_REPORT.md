# ROUND 11 IMPLEMENTATION REPORT — the flora authoring and runtime pipeline, complete

**Mandate (verbatim from the round brief):** *An organic flora asset created in
DesignBridge must survive authoring, compilation, preview, export, loading and
final game rendering with its intended geometry, scale, materials and spatial
placement preserved.* The Post-R10 structure and boxmodel pipelines were
already integrated and were NOT redone. Four commits, all reversible, all on
top of the verified POST-R10 tree (0ac3427):

```
8d50040  ROUND 11 COMMIT 1:  the Studio flora integration (preview, payload, export, thumbnails)
5203233  ROUND 11 COMMIT 1b: florabridge honours its own documented hex colour grammar
64d70e1  ROUND 11 COMMIT 2:  the game-side strata.flora.v1 runtime consumer
953168e  ROUND 11 COMMIT 3:  the ten missing flora stage models, authored (not restored)
(+ COMMIT 4: the GLGate flora phase, the report, the release zip)
```

---

## 1. The Studio flora integration — wired, not claimed (COMMIT 1 + 1b)

The four ROUND 7B defects are closed in the AUTHORITATIVE authoring tree
(`designbridge/studio/`, the supplied bundle revision whose compile_bridge
already imports florabridge as `fb_core`), verified by driving the actual
pipeline functions (`scripts/round11/studio_flora_check.py`, **16/16 PASS**):

| Defect (as found) | Fix | Proof |
|---|---|---|
| `payload.py::mesh_payload` returned EMPTY positions for flora | a flora branch that renders the SAME triangles `fb_core.build` produces, grouped per part via each part's `_tri_range` | cedar_refinery_stand: 3528 tris on the wire, 7 groups (trunk/root/branch/branch/canopy/moss/vine) |
| `compile_bridge.py::export_artifacts` fell into the generic prop exporter and died on `p.mesh` | a dedicated flora branch: `strata.flora.v1` JSON + STL + OBJ + preview PNG through florabridge; flora never routes through the prop exporter | export writes all four artifact families; exported JSON is `strata.flora.v1`, px_per_m 16, parts == doc.parts |
| Thumbnail generation same defect | `storage/exports.py::preview_png/thumbnail_bytes` render through florabridge's renderer | thumb_probe.png renders (8432 B) |
| Errors did not name the failing asset/stage | the export refusal names asset, kind and stage: `export of flora 'bad_orphan' refused at stage 'geometry': 22 sample(s) fall outside the 24x32x24 volume…` | geo-error doc: status FAIL / syntax PASS / geometry FAIL with reasons; syntax-error doc refused |

COMMIT 1b fixed a documented-grammar defect the integration exposed: the
flora lexer ate every UNQUOTED `#hex` as a comment, so all three reference
materials silently fell back to the default bark colour. The fix ports
structurebridge's proven attached-`#` rule into `_strip_comment`. After the
fix all authored colours apply (verified per-triangle, §3).

## 2. The game-side representation — decision and implementation (COMMIT 2)

**The evaluation the brief asked for.** Three candidate representations:

1. *Direct mesh loading + a triangle-mesh renderer* — the game consumes
   cells (structures) and 13-float kit boxes (boxmodels); a second, parallel
   triangle-mesh pipeline (own VBOs, shaders, culling, collision) would be a
   new subsystem beside a working kit path, and strata's kit path already
   carries arbitrary triangle soups (weapon rigs append projected triangles).
2. *Deterministic flora-mesh-to-structure voxelization* — the brief's own
   warning applies: voxelizing does NOT preserve the organic appearance
   (swept tubes and fbm lobes at 1-2 m scale become 5-10 ragged cubes), and
   `bbox` occupancy would replace real surface geometry. A voxelizer is a
   new subsystem with no current asset need.
3. *Hybrid: large voxel trees stay structures; organic decoration rides
   meshes* — trees keep the tested structure pipeline (R8/R9 gates, parity,
   A/B identity); small organic species join the boxmodel ground-prop
   carrier path through the engine's EXISTING kit triangle contract.

**Selected: the hybrid (3), with the meshes rebuilt deterministically in
engine.** The exported `strata.flora.v1` JSON is the GRAMMAR (parts with
authored params + seed), not a vertex dump — so the game does not parse
geometry, it REBUILDS it: `bf.gfx.FloraMesh` is a function-for-function port
of florabridge's builders (md5-seeded value noise, centripetal catmull,
parallel-transported swept tubes, fbm-displaced blob lobes, per-kind part
dispatch), including the compiler's documented quirks, so parity is exact
rather than approximate. Scale is the locked 16 px = 1 m law; the anchor is
the carrier block centre (the plant stands on the surface); collision and
culling are the carrier block's (identical contract to the 34 boxmodel
species); materials resolve per-triangle (bound texture → atlas layer, else
nearest non-emissive palette flat, else def(3) side — documented fallback).
The carrier band is the REMAINING 6-bit shape-variant space 44..63 of block
241 — purely additive: the boxmodel band 0..43 is bit-identical and
test-locked.

**Load-time quality gates.** A flora document is REFUSED when it is not
`strata.flora.v1`, when its authored verdicts say syntax FAIL or geometry
FAIL, when px_per_m ≠ 16, or when the rebuild's triangle count does not
equal the export's own `triangles` field (deterministic-parity break).

**The bug the parity gate caught (disclosed, not hidden).** The first draft
of the port passed every count-based check — and was wrong:
`rotAround()` re-inverted its `c1 = 1-c` argument, making the parallel-
transport matrix non-orthonormal. Rings accumulated ~2x growth per
transport step; later rings landed up to ~140,000 px outside their declared
volume while triangle COUNTS stayed perfect, so the count-only gate was
blind to it. The new `_reference` vertex-parity check (below) caught it on
its first run; the fix is one line (use the passed c1), and the check now
locks the whole chain. This is exactly why the round's tests compare
vertices and colours, not just counts.

**The reference parity contract.** `scripts/round11/gen_flora_assets.py`
compiles each shipped document through the REAL compiler and dumps
`resources/flora/_reference/<key>.json` (triangle count, occupied bounds,
per-part kinds/ids/ranges, the first 32 triangles' vertices and colours).
Every HeadlessTest run re-derives the mesh in Java and compares all of it
tolerance-tight (positions 5e-3). Any future drift between the Studio
compiler and the engine rebuild fails the suite.

**Worldgen wiring.** The four organic species spawn through their stratum
groundcover plans (`region_flora.json`): duskcap fern (S1, w3), ashen
bloomthorn shrub (S2, w3) + cedar refinery stand (S2, w2), cap shelf
mosslet (S4, w3 — its authored header intent). The understory resolver
(`floraCarrierVariant`) covers both carrier bands, so mesh species stamp
the identical way boxmodel species always have.

**A second hygiene fix the round required:** HeadlessTest's keybind remap
tests persist through `Keybinds.save()`, and running from the repo root
the suite had been dropping the `scheme` v2 marker from the real
`controls.json` on EVERY run (observed as a dirty tree at session start).
Both remap sites now snapshot/restore the file (the g5.1 settings pattern);
the working tree stays clean through full builds.

## 3. Real assets, end-to-end (the brief's §3 comparison chain)

Five assets exercised the full chain — no self-test-only claims:

| Asset | Role | Triangles | Chain evidence |
|---|---|---|---|
| `florabridge.py selftest` | the compiler's own canary | 2860 | selftest PASS (syntax/geometry PASS) |
| `flora_cedar_refinery_stand` | the full trunk/root/branch/canopy/moss/vine grammar document | 3528 | Studio check 16/16 (preview + payload + export + thumbnails); reference-parity green; bounds y[-2.87, 30.66] |
| `flora_grove_duskcap_fern` | real production species (S1 groundcover, trunk/root/frond/moss) | 3146 | worldgen-stamps 34 carriers/49 chunks @90210, 29 in the spawn area @1337; **renders in-game** (§6) |
| `flora_ashen_bloomthorn_shrub` | the asymmetric, non-flat specimen (leaning trunk, off-axis lobes, one stunted branch rank, one-sided vine) | 3904 | occupied bounds 18.9×20.3×12.6 px inside a 26×22×26 volume — asymmetry is data, not claim |
| `flora_cap_shelf_mosslet` | the small flora prop (smallest species, 0.94 m) | 1956 | one-sided shelf colony (x[5.12, 8.83] in a 14-px volume); S4 spawn verified |

For every shipped asset the chain is: source geometry (Python `build`) ==
exported JSON (compiler `export_json`) == game rebuild (`FloraMesh`,
verified against `_reference` dumps each run) == atlas-layer material
resolution == worldgen placement == on-screen rendering (§6). The
comparison is mechanical: HeadlessTest `r11 flora:*` (58 checks) covers
registry, triangles/authored/reference counts, occupied bounds, per-part
ranges, sampled vertices, sampled colours, grounded-ness, layer
resolution, float-need accounting, carrier band routing (incl.
`Renderer.kitModelKey` via reflection), the 13-float append contract with
the anchor law and yaw rotation, real S1/S2/S4 stamping (34/9+1/5
carriers), GenProvenance tag decoding, and the five refusal gates.

**Authoring contract discovered and enforced.** The flora compiler resolves
a part's build colour from the material= ON THE PART HEADER LINE at parse
time; an indented `material=` records the param in the export but does NOT
tint the Studio build (supplied-compiler behaviour). The first drafts of
all four documents used indented bindings — the Studio build rendered them
in kind-default colours while the exported JSON carried the binding, and
an engine rebuild from the JSON would have DIVERGED from the Studio build.
The documents now bind on the header line (the contract is documented in
FLORA_PIPELINE.md and each `.flora` source), so Studio build, export and
engine rebuild agree exactly. The shrub's bark was also re-bound to the
REAL `smolder_slag_vent` texture (the first draft named `thermal_slag_orange`,
which does not exist in the atlas and silently fell to the colour-snap
fallback).

## 4. The ten missing stage models — newly authored, provenance explicit (COMMIT 3)

**The source hunt, re-run this round:** a full project filesystem walk plus
repo grep finds NO file naming `litho_slag_dendrite_spire_2/_3`,
`litho_siphon_glass_chimney_2/_3`, `anomaly_prism_lattice_arbor_2/_3`,
`litho_resonant_tuning_spire_2/_3` or `flora_conduit_mycelium_column_2/_3`
outside `DesignBridge.FLORA_PROP_MODELS` and the R7B audit scripts. **No
authoring source ever existed.** Per the brief these are NEWLY AUTHORED
replacements — explicitly NOT restorements of lost originals — created
only through the established asset grammar:

- Authoring sources: `scripts/round11/assets/boxmodels/*.model` (the
  `designbridge.py` model/bone/box DSL), each documented with provenance
  and the base-species identity it derives from (the landmark structures'
  material palettes).
- Compiled through the real CLI: `designbridge.py check` (all PASS,
  0 errors 0 warnings) → `build` (the compiler's own `.boxmodel.json` +
  GLB/OBJ/preview outputs kept in `scripts/round11/out/boxmodels/`).
- Shipped under BOTH `_2`/`_3` keys byte-identical, matching the ground-
  species convention (every existing `_2`/`_3` pair in the project is a
  duplicate — the resolver's pick is per-anchor-column determinism).
  Manifest 248 → 258.
- Each pair carries a `strata.materials.v1` sidecar binding its colours to
  the BASE SPECIES' textures (ash_soil, cinder_glass, arc_conduit_core,
  cast_iron_plate, abyssal_chitin, shadow_steel, brushed_brass,
  cast_concrete_brut, conduit_trim, cut_timber), so a juvenile reads as
  the same lifeform as its landmark. The ten stems are registered in
  `DesignBridge.MANIFEST_STEMS` (classpath loading).
- Sizes sit at ground-prop scale (1.0–1.9 m beside the existing 1.0–4.8 m
  props). The five base species remain landmark-only spawns (litho /
  underShelf structures) — the ten are carrier-addressable exactly like
  every other table entry; no worldgen plan changed for them.

Locked by HeadlessTest `r11 stage models:*` (4 checks: all ten load with
geometry — 114 cuboids; every cuboid resolves atlas layers; pair geometry
shared; the dendrite's basalt renders ash_soil) and the parity gate
(expected inventory 258+13, IDENTICAL).

## 5. Established systems preserved (the brief's §5)

| Gate | Result | Note |
|---|---|---|
| HeadlessTest | **1526 passed, 0 failed** | was 1458/0 at POST-R10; +68 R11 checks, zero regressions |
| Studio↔Engine parity (`round10/run_parity.sh`) | **PASS, exit 0** | expected inventory printed: 258+13 boxmodels, 32+1 structures (procedural hydro IDENTICAL-to-generator); four statuses, no MISSING, no UNEXPECTED |
| Worldgen A/B identity (`round10/run_placement_ab.sh`) | **PASS — 3/3 seeds IDENTICAL** | legacy vs authored placement produce SHA-256-equal worlds (81 chunks, 1.34-1.41 M voxels) |
| R9 cell-exact E2E (`round9/Round9E2E.java`) | **FAILURES=0** | weapon boxmodel fixtures, tree stamping, authored sockets all exact |
| Fix1Battery / Fix2Battery / TurretBattery | **20/0, 13/0, 20/0** | the two count-pinned checks updated 261→271 with the ten authored models (reason documented in-source) |
| florabridge selftest | **PASS (2860 tris)** | |
| BootProbe | **377 classes, integrity OK** | |
| GLGate (visual) | **20 passed, 0 failed, GL errors 0** | incl. the new flora phase (§6) |
| R8 tree placement / R9 spatial contracts / R10 parity / boxmodel loading / texture resolution / weapon UV projection / production saves | **untouched** | R11 touches no structure JSON, no UV code, no save path; the glgate world is left as generated (carrier restored + verified) |

## 6. In-game rendering verification (not "exported but never appears")

GLGate grew an additive flora phase (COMMIT 4) that boots the REAL game,
finds a worldgen-stamped organic carrier near spawn (nothing hand-placed),
freezes the world clock, hovers a raycast-aimed camera 2.6 m from the plant
and proves visibility: the with-plant shot vs the carrier-removed shot must
differ in the plant's screen window, after which the carrier is restored
(verified, world left as generated). Getting that number to MEAN something
took fourteen calibration runs — six real defects in the MEASUREMENT, each
found by diff-mapping and vision-model analysis of the shot pairs:

| # | Defect | Symptom | Fix |
|---|---|---|---|
| 1 | player physics drifted the camera between exposures | 72% of the frame changed; diff measured camera motion | pin the transform every frame |
| 2 | the day cycle advanced between exposures | dusk → day; HUD clock 7385 → 7484; grading shifted over the whole frame | freeze `world.timeScale` (a per-frame dayTime pin cannot hold — the fluid-queue catch-up runs ~100 ticks/frame) |
| 3 | pinning a falling player accumulates fall velocity | the player DIED mid-phase ("Fell from a high place") and the death screen replaced the evidence | hover in flight, pinned per frame (the survival tick cancels flight) |
| 4 | pitch sign law inverted vs intuition | the camera aimed 23° of sky ABOVE the plant; the centre crop was empty blue | positive pitch aims DOWN (view dir Y = -sin(pitch)); aim at the plant's middle |
| 5 | carrier removal forces a kit rebuild that bakes the CURRENT light into every kit item | whole-window "relight bloom" (16% spread) even with nothing moving | pre-rebuild the kit before the with-shot so both exposures share one light state |
| 6 | control-window comparison | which side of the frame is quiet depends on direction (lamps one way, animated water the other — a 25% control vetoed a plainly visible plant) | absolute plant-window criterion |

The full-resolution before/after crops were independently verified with a
vision model (runs 1 and 3, ground-level cameras): *"a small fern… bright
green and darker teal-green tones, with several curved fronds radiating
upward from a short stem — roughly 1 block tall"*, and in the carrier-removed
shot *"the same spot shows only flat grass/terrain voxels; the fern is gone"*.
The final gate numbers:

```
=== GLGATE: 20 passed, 0 failed, GL errors 0 ===
PASS  flora: worldgen-stamped organic carrier at (12,71,48) variant 44 decodes to 'flora_grove_duskcap_fern' (block 241)
PASS  flora: the organic strata.flora.v1 mesh RENDERS in-game (plant-region diff 5.21%, quiet-ambient floor ~0.65%)
PASS  flora: the carrier and its shape variant were restored (world left as generated)
```

Diagnostic images shipped: per-asset Studio previews (6 view angles each,
`scripts/round11/out/<asset>/`, mirrored in the zip's
`docs/flora_previews/`), the in-game pair `glgate_flora_fern.png` /
`glgate_flora_removed.png` (zip: `docs/glgate_shots/`), and the composed
side-by-side `flora_studio_vs_ingame.png` (Studio-authored geometry vs the
final in-game render). One pre-existing cosmetic issue observed at exit: the
perflog shutdown thread can race a ConcurrentModificationException AFTER the
verdict is printed and the process has already decided its exit code — not
an R11 change, noted for completeness.

## 7. The 1,216 vs 1,217 archive-entry discrepancy — reconciled mechanically

Both numbers were committed together in POST-R10 COMMIT 7 (64c137a): the
report §8 said "all 1,216 entries OK", SHA256SUMS.txt said "1217 entries
OK". Reproduction from the commit SHA256SUMS names as the build source
(`0ac3427`, worktree + fresh compile, `scripts/round11/repro_r10_zip.sh`):

- clean rebuild of the 0ac3427 tree → **1,216 files**
- adding exactly one file — `docs/POST_R10_INTEGRATION_VERIFICATION_REPORT.md`
  itself → **1,217 files** (33,157,094 B uncompressed ≈ the recorded
  33,162,983)

The report was written at 08:28 into the working tree (untracked at that
moment); the zip was REBUILT at 08:29 and the builder's `cp docs/*.md`
swept the fresh report file in; the report's §8 count was never refreshed.
So the shipped artifact's true count was **1,217** (SHA256SUMS was right),
and the report's 1,216 was a stale pre-rebuild self-count. The round's own
zip builder now derives its count from the FINAL artifact (`unzip -l` of
the file it just wrote), not from a draft.

## 8. Release

The final deliverable is `download/STRATA_R11_PLAYABLE_LATEST.zip`,
built from the working tree at the ROUND 11 release commit by
`scripts/round11/build_r11_zip.sh` — the playable game (final source +
libs + precompiled classes + launchers), the authoritative DesignBridge
compilers + Studio bundle, every round report, the round tooling (including
the flora gates), the flora previews and the GLGate shots, and
reproduction instructions. No user saves are included or touched
(`saves/` is excluded by construction; the gate harnesses run in scratch
CWDs or restore what they touch).

Facts (from the actual artifact; size and sha256 live in
download/SHA256SUMS.txt beside the archive — an archive cannot contain its
own hash, and the first build attempt did exactly what the R10 report did:
shipped stale numbers inside itself, caught before release):

```
STRATA_R11_PLAYABLE_LATEST.zip
  entries: 1451
  commit:  HEAD at build time = the ROUND 11 release commits (85d8437)
  test:    unzip -t exit 0, all 1451 entries OK
  saves:   none included, none touched (0 saves/ or *.db entries in the archive)
  size + sha256: download/SHA256SUMS.txt (authoritative, written by the
                 build script from the final artifact)
```

## 9. Outstanding (explicit, none silently dropped)

1. **Dedicated weapon textures** (POST-R10 §5 finding, unchanged): all 49
   weapon rigs borrow block textures through the palette. An art-production
   task; deliberately not fabricated this round.
2. **Flora mesh → structure voxelizer**: deliberately unbuilt (§2's
   decision). Trees continue as the tested structure pipeline; if a future
   tree is authored on the flora track, EITHER it joins the carrier band as
   an organic species (tested path) OR a voxelizer becomes a scoped task —
   the choice is documented, not assumed.

*Reproduction: every gate in §5-§6 reruns from the zip (README_POST_R11.txt
lists the exact commands); the flora chain is reproduced by
`scripts/round11/gen_flora_assets.py` (compiler exports + references),
`scripts/round11/studio_flora_check.py` (16/16) and HeadlessTest
`r11 flora:*` / `r11 stage models:*` (1526/0).*
