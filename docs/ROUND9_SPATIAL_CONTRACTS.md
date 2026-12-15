# ROUND 9 — SPATIAL CONTRACTS (normative)

**Status:** established 2026-12-09 (ROUND 9). The runtime adapters in
`StructureLoader.java`, `DesignBridge.java`, `RegionFlora.java`, `WorldGen.java`
and `HandRenderer.java` are bound to THIS document; deviations are defects.
**Baseline:** verified Round 8 tree (content == R8 HEAD `42834c8`).

Pipeline under contract:
`authoring data → exported JSON → JSON parser → local geometry → spatial
transforms → world placement → rendered/occupied world geometry`.

---

## 1. `strata.structure.v1` — discrete block/structure placement geometry

**Authoring source:** DesignBridge Studio `structurebridge.py` (`export_json`,
`format: "strata.structure.v1"`). Game-side adapter: `StructureLoader.parse`.

### Coordinate system
- Axes: **X** east, **Y** up, **Z** south (world-aligned at stamp time; the
  format has NO structure-level rotation — a stamped structure is always
  axis-aligned, and per-cell `orient` encodes *shape* orientation only).
- Units: **discrete block cells** (integers). One cell = 1 × 1 × 1 world
  block. There are no fractional coordinates in this format; fractional
  sub-block geometry is expressed with the Core 12 *forms* (slab_half,
  plate_quarter, sub_cube_eighth, ...) carried in the `packed` bits.
- Handedness: right-handed, +Y up, matching world space directly:
  `worldCell = placementOrigin + localCell` component-wise.

### Dimensions
- `size: [w, h, d]` = the declared bounding volume in cells. **Exclusive
  maximum**: valid cells satisfy `0 ≤ x < w`, `0 ≤ y < h`, `0 ≤ z < d`.
- The declared size is a BOUNDING BOX, not the occupied space. The occupied
  space is exactly the set of `cells[]`. (Measured on the 32 shipped
  structures: the bounding box is only **4.81 % – 43.06 %** occupied —
  trees are sparse volumes and the empty space MUST remain empty.)

### Origin and pivot
- Local `(0, 0, 0)` is the **minimum corner** of the declared volume.
- For flora-authored structures (the florabridge/structurebridge authoring
  law) local `y = 0` is the **authored ground plane**: every non-floating
  connected component reaches `y ≤ 0`, so the ground-contact layer is the
  structure's own `y = 0` band. This is authored information, not an
  inference the runtime may re-derive.
- `placement` extension (`strata.placement.v1`, ROUND 9) makes the anchor
  explicit; see §4.

### Transforms
- Structure-level: none (identity). No rotation, no scale, no shear.
- Parent transforms: none (flat cell list).

### Fields
- **Read:** `name`, `format`, `size`, `materials[id]` (`id`, `alias`,
  `texture`), `cells[]` (`at:[x,y,z]`, `packed`).
  `packed` (little-endian bit layout, locked with the studio compiler):
  `mat = packed & 0xFFFF`, `form = (packed >> 16) & 63`,
  `orient = (packed >> 22) & 255`, `damage = (packed >> 48) & 255`.
- **Ignored (documented):** `seed` (authoring determinism only), `forms[]`
  metadata table (support/fluid/seal/mass — used by the studio compiler;
  the engine applies the packed form bits directly), `color` on materials
  (authoring preview).
- **Inferred by the runtime (must be reported as fallback, see §4):**
  the placement origin (trunk column / footprint centre) and the
  ground-contact band when `placement` metadata is absent.

### Occupied space and bounds
- Occupied bounds are computed from the actual cells (`occMin*`/`occMax*`),
  never assumed equal to the declared size.
- A cell outside the declared `size` is a CONTRACT VIOLATION → the
  structure is rejected with a diagnostic (ROUND 9; previously accepted
  silently).

---

## 2. `designbridge.boxmodel.v1` — cuboids, bones, pivots, hierarchy

**Authoring source:** DesignBridge Studio (`designbridge.py` / boxmodel
export; JSON_FORMATS.md §2, §8). Game-side adapter: `DesignBridge.parseV1`.

### Coordinate system
- Axes: **X** right, **Y** up, **Z** depth (editor stage convention; the
  editor's Three.js stage is Y-up, Z-toward-viewer).
- Units: **voxels**, declared per file as `"units": "vox",
  "voxPerMetre": 16` (JSON_FORMATS §2). The runtime converts with
  `block = voxel × 0.0625` (1/16). Shipped pre-convention files (all 248)
  carry no `units` line and are interpreted as vox/16 with an aggregated
  diagnostic; a file declaring any other unit/scale is REJECTED.
- Engine model space = JSON voxel space × 0.0625, plus a baked X/Z centre
  shift: non-entity-anchored models add **+0.5 blocks on X and Z**
  (`entityAnchored = false`); entity-anchored rigs (the 10 entries of
  `ENTITY_ANCHORED`) add nothing. Y is never shifted: JSON `y = 0` is the
  model's ground plane in both cases.

### Dimensions
- A cube is given as `origin:[3]` + `size:[3]` in voxels. The engine
  derives corners `from = origin × 0.0625 (+shift)` and
  `to = (origin + size) × 0.0625 (+shift)`: **`to` is the exclusive
  maximum corner** — the cuboid spans `size` voxels, not `distance(from,to)`
  measured as corner-to-corner of an inclusive lattice (identical to the
  editor's box geometry, where a cube with origin 0 / size 16 spans voxels
  [0, 16)).
- The legacy (non-`v1`) branch keeps `from`/`to` in BLOCK units directly;
  it is a separate adapter with the same axes/handedness, no voxel
  conversion, and optional per-cuboid `rot`/`pivot`.

### Origin and pivot
- JSON voxel `(0,0,0)` maps to engine `(0.5, 0, 0.5)` (non-entity) or
  `(0, 0, 0)` (entity-anchored): the JSON model is centred on X/Z=0
  (negative voxel coordinates are normal) and grounded at Y=0.
- **Bone pivots are absolute model-space points** (after the same unit
  conversion and shift) — NOT relative to the parent. This matches the
  editor, which offsets each bone group by `pivot − parentPivot` inside
  the parent's frame (05-stage-core.js: geometry translated by `−pivot`,
  group positioned at `pivot − parentPivot`).
- A bone without `cubes` is an attachment SOCKET at its pivot.
- A `sockets: {name: {bone, offset:[3]}}` object (v1 schema, JSON_FORMATS
  §8) names a bone plus an offset IN VOXELS: socket position =
  `bonePivot + offset × 0.0625`. (ROUND 9: now parsed; previously the 85
  shipped sockets objects were silently dropped.)

### Transforms
- Per-bone animation keys (`animations.<clip>.keys[]`): `t` (seconds),
  `bone`, `rot:[3]` **degrees**, `pos:[3]` **blocks** (post-conversion;
  the runtime applies `pos` after converting keys — keys are authored in
  voxels for `pos`? NO: clip keys are authored in the same file units, so
  `pos` is voxels and is converted × 0.0625; `rot` is degrees in both).
  `scale`, `ease`, `visible`, `color` are parsed but UNSUPPORTED by the
  runtime rig (counted + reported; see LIMITATIONS).
- **Composition order (locked against the editor):** for a point attached
  to bone B, walk B → root collecting the chain, then apply leaf-first:
  for each bone, rotate the point around that bone's (absolute,
  unposed) pivot by the bone's XYZ-rotation (X, then Y, then Z; each
  axis a rotation of the remaining components about the pivot), then add
  the bone's `pos` translation. Algebraically this equals the editor's
  scene-graph composition `M_root ∘ … ∘ M_leaf ∙ p` with pivots as above;
  verified by Fixture E and by the numeric Java↔editor-FK comparison.
- Cuboid-level `rot` (legacy branch only): degrees, around the cuboid's
  `pivot` (default: the cuboid's centre), same X→Y→Z order, applied
  before any bone transform. Rotated cuboids get exact rotated AABBs
  (`rFrom`/`rTo`) computed from all 8 transformed corners.
- Scaling: the model file carries NO scale of its own (JSON_FORMATS §2).
  The one legitimate runtime scale source is the machine registration
  (`machines.json visualScale`, applied by `applyInstanceScale` around
  the parse-space origin (0.5, 0, 0.5)); the hand view scales the FINISHED
  rig by a display factor (0.028) which is a camera-space choice, not an
  asset interpretation.

### UV / texel convention (ROUND 8, preserved)
- `planarFaceUVs`: dominant-axis planar projection, `uv = voxel / 16`
  from static pivot-relative model-space corners → **16 texels per
  metre** on every face; sampler state untouched.

### Fields
- **Read:** `format`, `name`, `bones[name, parent, pivot, cubes[origin,
  size, color]]`, `animations{loop, keys[t, bone, rot, pos]}`,
  `sockets` (ROUND 9), `units`/`voxPerMetre` (ROUND 9).
- **Ignored (documented):** `fx` (24 files — studio-side VFX bindings, no
  runtime consumer), animation `scale/ease/visible/color` keys
  (104/102/10/25 keys shipped — counted and reported per load).
- **Defaults (documented):** missing bone `pivot` = `(0,0,0)` voxels
  (v1 branch; legacy default `(0.5,0.5,0.5)` blocks); missing cube fields
  = origin `(0,0,0)`, size `(1,1,1)`; missing `format` = legacy branch.

---

## 3. `strata.flora.v1` — organic flora authoring/mesh export

**Authoring source:** florabridge.py (`export_json`). **Runtime consumer:
NONE.** The game renders flora through two other adapters: flora-authored
TREES are `strata.structure.v1` cell structures (StructureLoader), and
ground species/saplings are boxmodel props carried by the `flora_prop`
block (id 241) with a 6-bit variant selecting a DesignBridge boxmodel
(`FLORA_PROP_MODELS`). `strata.flora.v1` is a mesh-export/verdict format
(`size_px`, `size_m`, `px_per_m`, triangles, parts, verdicts) used by the
studio preview/QA pipeline. The engine never parses it; no adapter is
required, and none may be invented without an authoring-side change.

The florabridge AUTHORING LAW that binds tree structures (imported here as
contract, not code): every non-`float` component must reach `y ≤ 0`
(GROUND_TOL) — so for tree structures the ground-contact layer is the
structure's own y=0 band; `float` components are deliberate (canopy
clouds) and must never be forced to the ground by the runtime.

---

## 4. Placement contract (`worldPosition = placementOrigin + transformedLocalPosition`)

- **Block structures:** `worldCell(x,y,z) = (ax + lx, ay + ly, az + lz)`.
  The placement origin `(ax, ay, az)` is:
  1. **Authored metadata** (`placement` object) when present:
     the structure's `anchor` local point is placed ON the species anchor
     cell, and `groundPlaneY` is placed on the sampled terrain surface of
     the anchor column (first air cell above the surface);
     `contact` columns override the contact band for footing.
  2. **Legacy fallback (documented, reported):** trunk-column heuristic
     (R8): `origin = anchorCell − trunkColumn`, `ay = floor(exactHeightAt
     (anchor cell)) + 1`; the contact band is the structure's global
     `minY .. minY + 3`. Empty/unresolved structures fall back to the
     footprint centre `(w/2, d/2)` with a diagnostic.
  - Terrain sampling for placement is the analytic height field
    (`exactHeightAt`, deterministic and chunk-order-independent — REQUIRED
    because a structure spanning several chunks must stamp identically
    from each chunk). The analytic surface can deviate from the voxelized
    surface (detail noise, caves); the flora footing adapts the structure
    DOWN to the real voxels (contact band → first solid, ≤ 12), so
    analytic/voxel deviation can bury the base (accepted) but never floats
    it (measured; see report §E2E). Terrain is never modified, stretched,
    or re-levelled for a placement; solids are never overwritten by
    footing; the whole asset is never moved per-cell to hide a transform
    error.
- **Cuboid models:** machines/kits/mobs render at caller translation
  `(x, y, z)` + engine model space (§2 coordinate conversion); yaw
  rotations around the model's X/Z origin ((0.5, 0.5) non-entity, (0, 0)
  entity); the hand view composes display-space pitch/yaw on top. The
  editor and the engine interpret the SAME cuboid coordinates identically
  (Fixture A/E; numeric comparison).

### Empty space
- Occupied space = the parsed cells/cuboids only. The runtime MUST NOT
  fill, clear, or bound-box-stamp anything beyond the authored geometry
  (flora footing extends authored cells down — it never adds foreign
  material; building foundations extend the structure's own bottom-column
  material — legacy v5.9.1 behaviour, unchanged).

### Versioning and migration
- `strata.structure.v1` gains an OPTIONAL `placement` object:
  `{"schema": "strata.placement.v1", "anchor": [x,y,z], "groundPlaneY": n,
  "contact": [[x,z], ...]}`. Absent `placement` = legacy interpretation
  (above) with a fallback diagnostic; present-but-invalid `placement` =
  REJECTED (no silent partial reads). Older assets need no migration —
  v1 semantics are unchanged.
- `designbridge.boxmodel.v1` gains OPTIONAL `units`/`voxPerMetre` and
  now reads the schema's `sockets` object. No field changed meaning; no
  v1 file is invalidated by the extension (all shipped files parse
  identically before/after — proven by the before/after parse dump).

---

## 5. Rejection and diagnostics rules (ROUND 9)

- Unknown/missing `format` on a structure → reject with the file key and
  the offending value.
- Cell outside declared size, material id ≥ 32, non-finite/malformed
  coordinate arrays, missing `size`/`cells` → reject with a per-defect
  message (first 3 defects quoted; a counter for the rest).
- Unknown material texture → keep the block-35 fallback (robustness for
  user templates) but WARN with the structure key, alias and texture stem.
- Boxmodel: undeclared `units` → aggregated count line; declared ≠ vox/16
  → reject; socket naming an unknown bone → warn + drop that socket (lint
  rule R2); malformed coordinate arrays → reject with the field path.
- No plausible-looking silent substitution anywhere: every default,
  fallback, or rejection is observable in stderr and in the
  `SpatialProbe` report (§7 of the task).
