# STRATA R23 (ENGINE ROUND 3) — THE TREE CROWN REPAIR + FULL ICON COVERAGE

**Date:** 2026-12-21. **Baseline at session start:** git HEAD `03d5a93`
(R14B, 2026-12-15) — the orchestrator-referenced baseline `0154534`
(UI round `f2cef56`) does **not exist in this repository**; the entire
R15→R22 state was present as uncommitted working-tree content (132 modified
+ 290 untracked files). The R22 UI state verified live before any edit:
HeadlessTest 2246/0 ×3 identical. All Round-3 work was layered on that
verified working tree and is now committed per W-item (see §Commits).

**Result:** the operator's tree complaint is measured, fixed and gated —
4,119 floating canopy cells across the 18 shipped tree structures → **0**
(contiguous band crowns, W7b); icons 46 → **334/334 registry keys** with
zero grey codex cards (W1); the weapon-bridge manifest + WB-01..06 gates
(W5); the feel probe built at all eleven sites (W6); per-titan provenance
boot validation (W8); W2/W3/W4 verified green through their existing gates
(no new defects). **HeadlessTest 2253/0 ×3 identical.** TreeStyleGate: the
4 intended smooth-fitan fixture failures only — the KNOWN rift _m
thin-crown finding is FIXED (pin migrated honestly).

---

## 0. State census highlights (full answers in the round reply)

- S2 `CameraFeedback.java` PRESENT (136 lines, spec-faithful); W2's G-A3.1,
  .3, .4, .6, .7 all PASS in the battery (the camera work was wired by the
  prior sessions and re-verified this round).
- S3 bf.ui.a7 fully wired in Main (setColorRemapper :1331, duck poll :1895,
  snapshot beginWrite :1982 / publish :2007, L0 layer :2006;
  recordDamageHit at MobManager:1669).
- S4 `DesignBridge.boneMatrixInto` at :1679.
- S5 traversal verbs present (PlayerActions roll :377 / airDash :402 /
  waterLunge :448 / slide :418-comment, i-frames [120,360) per A4 canon);
  G-A4.1..7 all PASS.
- S7 FeelProbe ABSENT at census → built this round (W6).
- S8 icons 46 staged / 18 grey codex keys → W1 fix (334/334).
- S9 (a) all four canopy sidecars point at their blocks.json-dedicated
  `*_surface` textures — ZERO mismatches (cedar_canopy_plate /
  bramble_vine / cloud_moss / abyssal_kelp); (b) **floating canopy cells:
  4,119 → defect confirmed**; (c) fresh observe capture:
  **floraSwayAmplitude 0.045375** (driver
  `environmental_shear:strata_layout.windDir[s1:ashen_foundry_basin]`,
  structureWindPhase 0.9676) — sway live, W7c does not fire; (d)
  KitBudgetProbe seed 1337 r8: statics drawn **ALL(16554)**, dynamics 8,
  **dropped 0 — PASS**.
- S10 structures are ENGINE STAND-INS (1104/3304/3307/6604 + 2204/4404);
  studio exports (11/21/4711) and float_props/ NOT delivered.
- S11 `flora_drops.json` ABSENT (no harvest handler can consume it) —
  needs orchestrator delivery.
- S12 three identical 2246/0 runs at the starting tree.

## 1. W7b — the tree crown repair (the operator's headline defect)

**Diagnosis.** Every authored tree family stamped its canopy as DISCRETE
PLATES at 4-voxel y-gaps (e.g. S1 cedar discs at y=14/18/22/26 over a
trunk ending at y=21 — the top disc floated with nothing below it). The
retired 19-x cedar original floats too (259 cells): the defect is
systemic to the whole asset lineage, and it is exactly the "floating
platform tree" the operator photographed.

**The fix (W7b band language).** Crowns are now CONTIGUOUS CUBE BANDS:
full Chebyshev-disc layers grown +1 radius per layer from the trunk-top
cell, every canopy cell face-supported by the band below plus a bark
CORBEL RING under each growth rim (the same edge-stepped language the
trunks/buttresses/stilts already speak), slab_half banned from crowns,
the top band's outer ring is plate_quarter, and band-topper decor (moss /
biolum pods / fungus / cyan wisps / metal spouts) sits ON band cells.

**Discipline kept.**
- The four R20.2 titan pins hit EXACTLY: 772 / 1074 / 1571 / 2179
  (HeadlessTest engt3 unchanged; deterministic `fit_crown` + topper
  padding; `scripts/r20/generate_titans.py` regen is idempotent —
  byte-identical reruns).
- The other 14 files keep their original totals (8 exact; deltas +3 / −3 /
  +9 / +10 / −1 / +29 documented in the transform's provenance table).
- Non-canopy authoring untouched; the S2 waterline, S3 hollow court and
  light channels all survive (engt3 green).
- Every emitted material id exists in its file's table and every cell is
  box-clamped (a first-pass gap that REJECTED 5 templates was found by
  TreeStyleGate and closed before the battery).

**Gates.** Counter (scripts/r23/count_floating_crowns.py):
18/18 files, FLOAT=0, slabH=0 (before/after JSON in evidence). TreeStyleGate:
zero rejections, 4 intended fixture failures, rift _m FIXED
(HeadlessTest engt3 pin migrated 2→0, honest note in the check). Trees
visual gate (Xvfb + llvmpipe, fixed far/mid/near/swayA/swayB cameras):
36 PASS — every captured tree GROUNDED (surfaceGap=0), framing rays hit
tree blocks first; 3 pre-existing fixed-vantage occlusion fails (stone
bricks in front of two camera angles; byte-identical failure set in both
runs — a capture artifact, not a tree defect; captures shipped in the
zip). Sway: fresh observe capture above.

## 2. W1 — full-registry icon coverage (additive only)

46 staged icons → **334** (242 blocks incl. every `mach_*` the codex
references, 60 armor pieces, 32 items); the 18 unresolved guide.json codex
icon keys → **0 missing**; zero grey placeholder cards. 82 icons are real
3D-model captures (engine-exact `ItemIcons` projection math); blocks use
the engine-exact `Ui2D.icon` + `Atlas.paint` compositing; the rest are the
engine's own glyph shapes with real palettes. `capture_item_atlas.py`
extended to the full registry (atlas 1024→2048), slicer matched, contact
sheet evidence in the zip.

## 3. W5 — weapon bridge phases 1-3 (WB-01..06)

`resources/data/weapon_bridge_manifest.json` enumerates the seven melee +
three ranged families with per-mk model keys EXACTLY as the live
resolvers resolve them, release tags mirroring weapons.json, authored
clips + DECLARED fallback aliases, and the never-silent fallback law:
`cavitation_implosion_bell` carries no boxmodel yet and is REPORTED
(`fallback-declared`), never silently claimed. Gates WB-01..06 in
EngineR2Checks — all green (see the battery).

## 4. W6/W8 — probe + provenance

FeelProbe (bf.debug.FeelProbe): fixed-capacity zero-alloc recorder at the
eleven feel sites, OFF by default, one predictable branch per site,
serialize-on-flush; BUILD ONLY (baseline table is Round 4). W8:
StructureLoader now captures each structure's authored seed at parse and
boots a per-titan provenance report (seed + cells + STAND-IN vs STUDIO
EXPORT), with a `w8` battery check pinning the six stand-in seeds.

## 5. W2/W3/W4 — verified, no new work needed

G-A3.1/.3/.4/.6/.7 (camera), G-A4.1..7 (verbs), the A7 wiring
(`HudA7ContractTest` G-A7.1..4/.6 + G-A7.5 `--jfr-loop`: 18000 frames,
allocation samples ONLY in one-time constructors — no hot-path samples,
Law 7 holds) — all green this round.

## 6. Honest notes

- All proofs are llvmpipe/Xvfb (wiring, layout, events, bindings). A
  real-GPU play session remains the only unexercised path (host honesty,
  unchanged).
- The engt3 style pin migration (canopyFails 2→0) and the w8/WB check
  additions move the battery count 2246 → 2253; three identical runs
  recorded.
- `flora_drops.json` (S11) and the studio structure exports remain the
  outstanding deliveries.
- Prior-session uncommitted files not touched by Round-3 W-items remain
  uncommitted and preserved, per §3.
