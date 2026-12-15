# STRATA FRACTIONAL GEOMETRY DECISION - D2 TECHNICAL RULING (R14)

**Status: RECOMMENDATION PENDING CANON APPROVAL. Dependent code changes are
BLOCKED until the ruling is approved.**

**Scope.** This document resolves the specification conflict behind register
issue `surface-nets-structural-pass`: the terrain fractional-step precision.
Two different fractions appear in authoritative sources and they disagree.

---

## 1. The conflicting requirements, quoted

### Source A - the v6.0 refined geomorphology + hydrodynamics spec (upload)

> **Hard Engine Constraints (Non-Negotiable):** ... `Form 12 =
> NATURAL_COLUMN` (`short[] shapeData`, **`1/16` steps**) ...

> Apply high-frequency cellular/Worley jitter (**±1 to 3 units of `1/16` m**)
> directly to `Form 12 = NATURAL_COLUMN` heights on natural slopes ...

> `Y_base` reads `BlockView.surfaceTop` so water glides across `Form 12`
> **`1/16`** slopes without stair-step pooling.

### Source B - the shipped engine (what actually runs)

`bf/world/BlockView.java` (the shared geometry reader - Physics, Mesher,
ShapeMesher, MeshSnapshot and Acoustics all consume it):

```java
default int fracStepsAt(int x, int y, int z) { return 8; }
default float surfaceTopAt(int x, int y, int z) {
    return y + fracStepsAt(x, y, z) / 8.0F;      // <-- 1/8
}
```

`bf/world/Chunk.java` (the persisted representation):

```java
int var4 = this.fracHeight[idx(x, y, z)] & 15;   // 4-BIT NIBBLE
return var4 == 0 ? 8 : Math.min(var4, 8);          // values >8 are clamped AWAY
```

`bf/phys/Physics.java` (collision), `obstacleTop`:

```java
if (var19 < 8 && Blocks.isNatural(var15)) {
    var10 = Math.max(var10, y + var19 / 8.0);      // <-- 1/8
} else {
    var10 = Math.max(var10, y + 1);
}
```

The shipped engine law is **1/8-block fractional terrain steps, packed in a
4-bit nibble per block** (values 0..15 stored, 0 = full 8, 9..15 reserved
but unreachable through the reader).

**The R9 spatial contracts locked a different "1/16"** - that one is NOT in
conflict: `designbridge.boxmodel.v1` model scale is `block = voxel x 0.0625`
(vox/16 per metre) for MODEL geometry (weapons, mobs, props). The conflict is
only about the TERRAIN fractional step.

---

## 2. The eight-axis comparison

| Axis | 1/8 (shipped) | 1/16 (spec) | Verdict |
|---|---|---|---|
| **Precision** | 0.125 m steps; the smallest walkable seam the step-assist (max 1.05) can traverse is 2 units | 0.0625 m steps; sub-texel at 16x16 tile art (1 texel = 0.0625 m) | Tie in practice: 1/16 equals ONE texel of the locked art scale - invisible without zoomed cameras. 1/8 = 2 texels. |
| **Memory** | 4-bit nibble per block, already allocated in `fracHeight[]`; 0 extra cost | Cannot fit: 0..16 needs **5 bits**. Either a second array (+32 KB/chunk) or a repacked 16-bit `shapeData` short array (2x memory of the nibble) | **1/8 wins decisively.** The nibble is paid for and persisted. |
| **Mesh complexity** | Mesher emits one seam vertex per fractional boundary; SurfaceNets quantizes at 1/8 | Doubles fractional boundary count; up to ~2x seam vertices on natural slopes | 1/8 wins (mesh rebuild is the known hot path; vertex format is frozen at 13 floats/vertex by the R9 contract) |
| **Collision stability** | Step-assist SNAP band (1.05), mantle band (0.375) and friction are tuned to 1/8 quantization; the R14 audit locks -0.08/tick gravity, 0.45 friction, step climbs at 1.0 | Halving the step re-opens every tuned constant (mantle 0.375 = 3 steps at 1/8 vs 6 at 1/16); the R14 physics baselines would all need re-derivation | **1/8 wins.** The physics audit baselines (R14Checks) would be invalidated. |
| **Raycast precision** | Ray march quantizes at 1/8; aiming error <= 0.0625 m at grazing angles | Halves the aim error | 1/16 marginally better; not observable at gameplay FOV/distance |
| **Save compatibility** | Nibble format shipped since the fractional terrain landed; every stored world uses it | **BREAKS THE SAVE FORMAT.** Migration would rewrite every chunk's `fracHeight` (values 0..8 must map into 0..16 with a 2x scale; the reserved 9..15 nibbles are NOT enough for 9..16 values) | **1/8 wins decisively.** No migration plan exists and the directive forbids silent format changes. |
| **Worldgen determinism** | The worldgen A/B SHA parity gates are locked to 1/8 output | Any generator change re-opens R10 terrain A/B parity; every structure contact band (authored `contact band minY..minY+3`) is authored against 1/8 | **1/8 wins.** Locked parity + authored contact bands. |
| **Performance** | fracStepsAt is a nibble mask + clamp on the hottest collision/occlusion paths (per Physics.move segment) | 5-bit decode from a repacked short (shift + mask) is equal per read, but the doubled seam count costs more in mesh rebuild + render | 1/8 wins or ties |

**Score: 1/8 wins 6 axes, ties 2, loses 0.**

---

## 3. Recommendation

**RULING RECOMMENDATION: keep 1/8-block fractional terrain steps as the
canonical engine law and amend the v6.0 spec text.** The spec's `1/16`
references belong to the never-shipped v6.0 Form-12 micro-crag perturbation
pass (the `±1..3 units` cellular jitter); the shipped terrain never carried
that pass, so its precision clause should not drive a save-format break.

Consequences:
1. `BlockView.fracStepsAt` (0..8, /8.0F) stays THE shared geometry
   representation - the one every system reads. The register's
   `surface-nets-structural-pass` request for a shared representation is
   **already satisfied by this interface**, and R14 adds a machine-verified
   parity check (R14Checks "collision top == BlockView surface top on N
   sampled fractional columns") so mesh, physics and the reader can never
   silently diverge again.
2. The spec's 1/16 micro-crag desire (motivated: kill "plastic smooth"
   slopes) is achievable WITHOUT a precision break: ±1..3 units of 1/16
   jitter AVERAGED to the 1/8 grid produces visible crag at zero format
   cost. That is the sanctioned continuation path if the canon wants the
   visual.
3. The nibble values 9..15 stay reserved. If a future canon ruling ever
   demands 1/16, the migration must be a versioned chunk rewrite with an
   explicit save-upgrade gate - out of scope for any round that does not
   own the save format.

**BLOCKED on this ruling:** any change that reads or writes fractional
terrain at a precision other than 1/8; the `surface-nets-structural-pass`
mesh rework; the v6.0 micro-crag pass.

---

## 4. Evidence index

- Shipped reader: `bf/world/BlockView.java` (fracStepsAt / surfaceTopAt)
- Persisted format: `bf/world/Chunk.java` `getFracSteps` (nibble & clamp)
- Collision consumer: `bf/phys/Physics.java` `obstacleTop`, `collides`
- Mesh consumers: `bf/world/Mesher.java`, `bf/world/ShapeMesher.java`,
  `bf/world/MeshSnapshot.java` (all via BlockView)
- Spec quotes: `upload/strata_v6_0_refined_geomorphology_hydrodynamics_spec.md`
  (Hard Engine Constraints; Micro-Crag Form 12 row; Shallow-Water Flux row)
- R9-locked model scale (NOT in conflict): `docs/ROUND9_SPATIAL_CONTRACTS.md`
  section 2 (`block = voxel x 0.0625`)
- Parity regression: `bf/debug/R14Checks.java` geometry parity check
