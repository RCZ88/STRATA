# STRATA — NATURE / TREE RENDERING ROOT CAUSE (W5 diagnostic, measured)

**Package ID:** STRATA-NATURE-RC-001
**Agent:** bf.* (owns `src/bf/**`). Host: Linux sandbox, JDK 21, llvmpipe (LLVM 19.1.7).
**Question answered:** why does tree rendering not work, and why doesn't the
nature layer follow the designed assets? **Measured, not asserted.**

---

## GATE: NATURE-KIT-BUDGET · STATE: **FAIL**

```
COMMAND: java -Djava.awt.headless=true -cp "build/classes:src/main/resources:lib/*" \
         bf.debug.KitBudgetProbe <seed> <radius> <machinePrespend>
FILES:   src/main/java/bf/debug/KitBudgetProbe.java (new, 215 lines, no GL)
         raw captures: download/nature_kit_budget_captures.txt (4 runs)
BEFORE:  (diagnostic gate — no code changed)
AFTER:   total float need = 30,322,266 (seed 1337, radius 8)
         buffer capacity = 524,288 floats (Renderer.buildMachineMesh)
DETERMINISM: kit population is a pure function of (seed, radius); probe re-runs identical.
REGRESSION: no engine code touched — HeadlessTest unaffected by the probe itself.
LIMITS: the live-GL saturation number (machineVerts pinned at 40,329) is the one
        item this llvmpipe host has not yet captured; visual confirmation instead
        comes from the shipped GLGate screenshot (see §5).
```

---

## 1. The answer in one paragraph

Trees stamp correctly into the world — trunks, canopy cells, groundcover, all of
it. The defect is **downstream of worldgen, in the draw path**: every canopy
cell, every bramble drape, every groundcover prop and organic mesh flora is a
`renderType 3` "kit" block, and **all of them are drawn through ONE shared
per-frame 2 MB scratch buffer that fits ~2% of the loaded world's kit
population**. The render loop silently `break`s when the buffer fills —
machines first, nature last — so **~98% of canopy cells and ~40% of groundcover
props never get drawn at all**, and *which* cells win the buffer reshuffles with
chunk-map iteration order, so canopies pop in and out as you move. That is the
bald-tree look. On top of that, the few canopy plates that DO draw are painted
with the **wrong texture** (a timber-deck sidecar binding, not the designed cedar
needle PNG), and the kit path **cannot sway at all** — the designed canopy wind
only exists in the chunk shader. Nature is not "not following the design" by a
data error alone; it is being dropped, mispainted, and frozen by three separate
defects in the same render path.

## 2. The chain, link by link (with file:line and capture evidence)

### Link 1 — trees DO generate. (worldgen is NOT the problem)

`KitBudgetProbe` boots the real `BlockRegistry` + `World` + `RegionFlora` +
`StructureLoader` stack and decorates the real ChunkManager loaded set
(radius 8 default → 225 chunks):

- `[structures] 33 landmarks loaded` — all tree templates parse (R6 holds).
- Material resolution is exact (capture §4 of the log): cedar trunks →
  `buttress_cedar_log` (id 168), cedar canopy → `cedar_canopy_plate` (id 169),
  moss drape → `bramble_vine` (id 170), banyan canopy → `cooled_ingot` (176),
  cypress plume → `cloud_moss` (187), mangrove hull/kelp → `coolant_pipe` (177)
  / `abyssal_kelp` (182).
- 16,200 kit cells exist in the loaded radius-8 set at seed 1337 — the trees
  are IN THE WORLD.

### Link 2 — every one of those cells renders through ONE 2 MB buffer.

- `Renderer.collectKitCells` (Renderer.java:746-780) collects every
  `renderType == 3` block (all canopy/moss/kelp/ingot cells, all
  `flora_prop` carriers) into `kitByChunk`.
- `Renderer.buildMachineMesh` (Renderer.java:2740-3053) runs **every frame**:
  it allocates/keeps `machineMeshBuf = ensureBuffer(buf, 524288)` — **524,288
  floats = 2 MB = 40,329 verts**, and nothing ever requests more.
- Machines are appended first (this pass), then
  `appendKit` (Renderer.java:3055-3105) appends nature **into the same
  buffer**. Both loops **`break` at capacity** (Renderer.java:3033-3035 and
  3064-3066) instead of growing or paging. The failure is silent — no warn, no
  counter, nothing in the observe header.

### Link 3 — measured oversubscription: **57.8× the buffer**.

Per `modelFloatNeed` (Renderer.java:3523-3536: `cuboids × 36 × 13` floats per
boxmodel, `triangles × 39` for flora meshes):

| run (seed, radius) | kit cells loaded | float need | vs buffer | drawn | dropped |
|---|---|---|---|---|---|
| 1337, r=8, machines first | 16,200 | 30,322,266 | **57.8×** | **389 (2.4%)** | **15,868 (98.0%)** |
| 4242, r=8, machines first | 15,083 | 26,770,068 | 51.1× | 125 (0.8%) | 14,968 (99.2%) |
| 90210, r=8, machines first | 18,407 | 35,627,592 | 68.0× | 278 (1.5%) | 18,171 (98.7%) |
| 1337, r=4, machines first | 3,791 | 9,399,858 | 17.9× | 87 (2.3%) | 3,707 (97.8%) |

Dropped at seed 1337 / r8: **15,062 canopy-plate cells**, 506 flora_prop
carriers, 127 organic mesh flora, plus 173 other kit cells — and even the
starter worksite machines lose `hydro_turbine/ore_crusher/thermal_smelter/...`
when they queue after other chunks. There is **no frustum or distance cull** in
`appendKit` — trees behind the camera compete for the same budget, so the
visible situation is *worse* than these numbers.

Breakdown of the demand (seed 1337, r8, floats = cost at `cuboids×36×13`):

| what | cells | floats | ×buffer |
|---|---|---|---|
| cedar_canopy_plate (id 169) | 14,397 | 6,737,796 | 12.85× |
| bramble_vine (id 170, cedar "moss" drape) | 988 | 3,236,688 | 6.17× |
| flora_prop carriers (8 species/variants) | 642 | ~4.3M | ~8.2× |
| flora_grove_duskcap_fern (organic mesh) | 127 | 15,582,138 | **29.7×** |
| mag_rail_plate / relay_pylon / coolant_pipe / starter machines | ~170 | ~1.0M | ~1.9× |

One L-size cedar's own crown+drape ≈ 153,504 floats = **29% of the entire
buffer**. One duskcap fern mesh instance alone = 122,694 floats = **23% of the
entire buffer**. The budget could never hold a forest; it was sized for a
handful of machines.

### Link 4 — the buffer never grows, and nobody measures it.

- `ensureBuffer` (Renderer.java:3570-3575) only grows on request;
  `buildMachineMesh` always requests exactly 524,288 (Renderer.java:2742).
- The append loops `break` instead of requesting more — by design, to honour
  Law 7 (zero per-frame allocation). The persistent-buffer design is right;
  **the sizing was never revisited when v5.8/5.9 moved all of nature onto this
  path.**
- HeadlessTest's tree gates count **worldgen cells** ("trees supported by
  ground, logs=450", g5.5) and kit-**loading** ("kit cells emit no chunk
  geometry"), never per-frame **draw budget** — which is why this shipped with
  1935/0 green. The `--asset-probe` L3 SUBMIT level (W0, A5) is exactly the
  gate class that would have caught it — it does not exist yet.

### Link 5 — why what DOES draw still doesn't match the design

1. **Wrong paint.** `cedar_canopy_plate` binds its designed PNG in blocks.json
   (`textures.all → paint:"png", texture:"cedar_canopy_plate_surface"`,
   blocks.json:5828-5833) — but that binding only feeds the **chunk mesher**,
   and renderType-3 blocks never go through the chunk mesher
   (Mesher.java:73 skips them). The kit path paints via the
   `strata.materials.v1` sidecar instead:
   `boxmodels/materials/cedar_canopy_plate.json` binds face color `#6B5436` →
   **`cut_timber_deck`**. `DesignBridge.resolveModelMaterials`
   (DesignBridge.java:1581-1609) applies the sidecar binding first, so every
   drawn canopy plate is a **wooden deck**, not cedar needles. The designed
   `cedar_canopy_plate_surface.png` is baked into the atlas (D0.4: 81 bound)
   and then never sampled.
2. **No sway possible.** The only wind in the engine is the chunk-shader sway
   (chunk.vert:56-57, AO-slot marker band 1.5..6; written by Mesher.java:203
   for cutout renderType-0 blocks only). Kit instances are appended to the
   machine/box accum and drawn with **no time term at all** — canopy cannot
   bend, ever, under any weather. The designed SEAM-3 `SHADER_WIND` for canopy
   (orchestration W5.3) has no code path to reach the kit draw.
3. **Popping by construction.** `kitByChunk` is a `HashMap<Long, …>` iterated
   whole every frame (Renderer.java:3061); insertion/removal rehashes change the
   iteration order, so the subset of cells that fit the 2 MB floats across
   different chunk orders. Walk ten metres and the same tree's crown appears,
   vanishes, or changes shape — matching the "floating debris" fragments in
   the shipped screenshot.

## 3. Reconciliations (Rule 6: engine measurement > document claims)

- `STRATA_NATURE_SYSTEM_DIAGNOSTIC.md` and `FLORA_PIPELINE.md` claim nature is
  "TESTED END-TO-END". Those gates prove **authoring → load → worldgen → mesh
  parity**, and they hold. None of them measures the **per-frame draw budget**,
  and that is where the pipeline dies. **Engine measurement wins**; the docs'
  "you can see it in 30 seconds" walk fails on a real forest load.
- Canon W5.3 designs three sway mechanisms; live canopy is on a path that can
  implement **none** of them. Not a conflict to paper over — a prerequisite:
  visibility first, then sway.

## 4. Fix options (sized, NOT implemented — per standing instruction, output first)

| option | change | cost | verdict |
|---|---|---|---|
| **A. Per-chunk static kit meshes** | bake each chunk's kit geometry ONCE at chunk-mesh rebuild (same 13-float format, own VAO per chunk, drawn with the existing accum shader); the per-frame accum keeps only ANIMATED machines | Renderer.java seam (A2 lease) + ChunkManager upload path; ~540 KB/chunk average VBO at r8 (121 MB VRAM at r=8, scales with radius, frustum-culled like chunk meshes) | **recommended** — removes the budget war AND the per-frame re-append CPU cost AND makes sway possible on a static path |
| B. Grow/paged accum | request the full 30 M floats each frame | 121 MB rewritten per frame on the CPU | rejected — Law 7 spirit, and it starves frame time (P0.3's own symptom class) |
| C. Canopy → chunk geometry (renderType 0 cutout) | change ids 169/170/176/182/187 semantics | breaks kit pins (HeadlessTest renderType-3 contracts), changes save-visible look, big blast radius | defer; revisit only if A's VRAM cost ever matters |
| D. Distance+frustum priority in appendKit | cheap ordering fix | small | not a fix alone (still drops the far half of a real forest); valid as A's companion |

**Data-side companions (A4's domain, independent of A):**
1. `boxmodels/materials/cedar_canopy_plate.json` sidecar texture →
   `cedar_canopy_plate_surface` (and equivalent for `bramble_vine`,
   `cloud_moss`, `abyssal_kelp`, `cooled_ingot` canopy drapes) so kit-drawn
   plates stop looking like timber deck / machine parts.
2. `flora_grove_duskcap_fern` geometry needs an LOD budget — one instance =
   23% of the entire old buffer; under option A it is ~0.5 MB of static VBO per
   plant, which must be validated against the r8 VRAM budget.

**Determinism note:** none of these options touches worldgen, seeds, tick
order or the clip-event sequence — same seed ⇒ same world, same events; only
the draw path changes.

## 5. Evidence inventory

- `download/nature_kit_budget_captures.txt` — 4 probe runs (3 seeds × r8, plus
  r4), full per-id cost tables, tree material resolution dumps.
- `bf/debug/KitBudgetProbe.java` — the probe (replicates collectKitCells /
  kitModelKey / modelFloatNeed / the 524,288-float spend exactly, headless).
- Shipped visual confirmation: `blockforge/docs/STRATA_UI_VISUAL_EVIDENCE/
  glgate_00_world.png` — independent vision-model read of that screenshot:
  "trees appear mostly bare/stripped… tall trunk columns with no leafy canopy
  on top… scattered floating fragments… NEARBY: TREE_SLUIE_CEDAR_L" (the
  provenance HUD naming a canopy-less cedar L). The evidence for this defect
  has been sitting in the repo's own gate screenshots.
- Code sites: Renderer.java:746 (collectKitCells), :2740-2742 (buffer sizing),
  :3033/:3064 (silent breaks), :3055-3105 (appendKit, no cull), :3116-3139
  (kitModelKey), :3523-3536 (modelFloatNeed), DesignBridge.java:1581-1609
  (sidecar paint), blocks.json:5808-5837 (id 168/169 defs), Mesher.java:73/203
  (chunk-path skip/sway marker), chunk.vert:56-57 (sway band), materials.txt,
  boxmodels/materials/cedar_canopy_plate.json.
