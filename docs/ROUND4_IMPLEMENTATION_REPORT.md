# ROUND4_IMPLEMENTATION_REPORT.md

**Round:** 4 (implementation, no broad rewrite — two revertible fixes only).
**Date:** 2026-12-07. **Author:** MinecraftClone agent.

**Scope guard honored:** no vertex-stride, shader-layout, lighting, culling-default, graphics-setting or broad mesh-construction change. Stride re-measured 13.0 floats/vertex on every battery run; GL debug errors 0 in every GLGate run; machine mesh volume within ±0.05% across all runs. Nothing was cleaned, reset, deleted or overwritten; the pre-round engine tree is preserved byte-exact (backup hashes below).

---

## 0. Repository verification (instruction: FIRST)

| Item | Value | Evidence |
| --- | --- | --- |
| Repository root | `/home/z/my-project` | `git rev-parse --show-toplevel` |
| HEAD at round start | `16d53599ed31410c6f1f7aa291bd0984bdab7582` "Initial commit" 2026-12-07 11:42:13 +0000 — the environment **recycled the sandbox again** at 11:42 and re-snapshotted the tree (round-1 `de0a1a17…`, round-2 `a18c8a85…`, round-3 `967402d2…` commit objects no longer exist; `git reflog` shows one fresh init) | `git log -1`, reflog |
| Git status at round start | **52 untracked paths, 0 modified tracked files** (all `??`); HEAD's initial commit tracks only 18 system files (`.env`, `.gitignore`, `download`, `upload`) — the engine tree was untracked-but-intact | `git status --porcelain` |
| Engine tree integrity | `blockforge/` byte-identical to the post-round-3 state: `diff -rq` against the `/tmp/my-project` full mirror (dated 2026-12-07 06:48, right after round 3 closed) is **clean** for the whole engine tree | `diff -rq blockforge /tmp/my-project/blockforge` → no output |
| Full external backup | **Confirmed, two independent copies:** (a) `/tmp/my-project` — complete byte-identical mirror of the entire tree incl. `blockforge/` (06:48); (b) `work/backup_round4/blockforge_pre_round4.zip` (26,342,434 B, SHA-256 `e2ea91943d60ff4b…`, created this round before any edit) + `work/backup_round4/engine_sources_pre.sha256` (584 source files) | zip listing + manifest |
| Known-good graphics output | Round 3's GLGate baseline (17 passed / 0 failed / GL errors 0) was produced on this exact tree; this round's control run reproduces it (§4.3) | `work/round4/glgate_control.log` |

**Round-4 commits (all revertible):**

| Commit | Content | Size |
| --- | --- | --- |
| `8a3f43f` | ROUND4 BASELINE — engine source tree snapshot, unmodified post-round-3 state (tracking only `blockforge/src` so each fix is individually revertible; the rest of the tree stays untracked as it was) | 667 files |
| `6455e05` | **R4-FIX1** — exact model-key lookup, then MODEL_ALIASES fallback at the shared machine/kit render resolution path + warn-once for unresolved keys | 2 files, +47/−2 |
| `18285f0` | **R4-FIX2** — merge CWD material sidecars over classpath sidecars by key; custom `textures/materials.txt` preserves all built-in stems | 2 files, +42/−2 |

---

## 1. The three reports (instruction: read first)

| Report | Status |
| --- | --- |
| `MINECRAFTCLONE_IMPORT_CONTRACT.md` | **Read** (round-1 contract; §2 discovery rules, §7 material binding, §12 repro commands are the basis of both fixes). |
| `ROUND3_FIXTURE_B_LOADER_REPORT.md` | **Read** (§5 machine-render-by-exact-key discovery = FIX1; §4-Q2 sidecar shadowing = FIX2; §6 patch plan R3-P1/P2/P3 = exactly what Round 4 implements). |
| `STRATA_Round3_Report_Synthesis_and_Round4_Plan.md` | **ABSENT** — no file of this name exists anywhere in this sandbox (exhaustive name search over `/home/z` and `/tmp`: zero hits for `*Round3*`, `*Round4*`, `*Synthesis*`). Same transfer failure as round 3's original Fixture B bytes. **Any requirement that existed only in that report could not be read; the two fixes implemented are exactly the two the Round-4 instruction itself specifies.** |

---

## 2. Fixture status — the IMPORTANT FIXTURE RULE, verified

Exhaustive SHA-256 search this round (100,667 files under 20 MB in `/home/z` + `/tmp`, plus every member of all 33 zips):

| Artifact | Claimed SHA-256 | Verdict |
| --- | --- | --- |
| Official Fixture B boxmodel JSON | `1eba41cd…809` | **ABSENT** — no file, no zip member anywhere hashes to this value |
| Official Fixture B materials sidecar | `83dc4ff8…848c` | **ABSENT** |
| `rusted_iron` 16×16 PNG | `67e80585…a101` | **PRESENT, byte-exact** (6 locations, e.g. `work/round3/loader_run/textures/rusted_iron.png`, 304 B) |
| Studio GLB / CLI GLB | `adbd4804…` / `7431540d…` | **ABSENT** |
| `fixture_b_reference_dump.json` | — | **ABSENT** (name search: zero hits) |
| Fixture A (legacy regression) | `3587dccb…4f33` | **PRESENT, byte-exact** (`audit_assets/zip247/floodlight_pylon/floodlight_pylon_v1.boxmodel.json`) |

**Consequence, per the fixture rule:** the official-Fixture-B numeric comparison (`fixture_b_reference_dump.json`) is **BLOCKED — NOT TESTED**. No parity claim is made anywhere in this report. All "Fixture B" runtime statements below are about **Fixture B-prime** (the round-3 reconstruction through the real studio doors, same feature spec, byte-exact texture), explicitly labeled. Fixture A remains a separate legacy regression test (hash re-verified this round, §4.1).

---

## 3. Official-Fixture-B runtime import (read-only) — executed as far as the bytes allow

Fresh disposable scratch `work/round4/loader_run/` (B-prime bytes + sidecar + byte-exact PNG + GLB canary + voxPerMetre=32 canary), boot sequence identical to the game (`BlockRegistry.load` → `Atlas.bake` → `DesignBridge.loadAll`, `Main.java:178/463`), probe `scripts/round3/Round3LoaderProbe.java` → `work/round4/baseline_probe_output.txt`:

```
model    …/loader_run/boxmodels/floodlight_pylon.json           sha256=3dc16c39f6cd1e24f229cad1e0a855887633df2fd3a5b9fee518c6dd88b46c9b  (B-prime, NOT official B)
sidecar  …/loader_run/boxmodels/materials/floodlight_pylon.json sha256=5db85fef410a1c61f2f829e40eb46d273dbe876f08e8b907ee86ad0a4576bfe3  (B-prime)
texture  …/loader_run/textures/rusted_iron.png                  sha256=67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101  (= official B PNG, byte-exact)
```

Full parsed-field dump (bones, cubes, sockets, events, FX, animation tracks, units, material slots, UVs, bounds, warnings) is in `work/round4/baseline_probe_output.txt` — every number reproduces round 3 exactly: 262 models; 4 cuboids / 3 bones / 1 clip; bounds 0.43750 × 1.42188 × 0.43750 blocks; appendModel 120 verts / 1560 floats / **13.0 floats/vertex** / 20 faces; mast cuboid wears the sidecar texture (`#6e5a4e → rusted_iron`, atlas layer 493/506); sockets/events/FX **dropped** (parseV1 never reads them); `voxPerMetre` never read (vpm=32 canary parses identically); 13 pre-existing `MISSING MODEL` placeholder warnings on stderr. **Comparison to `fixture_b_reference_dump.json`: impossible — the file never reached this sandbox (§2).**

---

## 4. FIX 1 — exact key, then MODEL_ALIASES fallback at the shared render path (`6455e05`)

### 4.1 What changed

`blockforge/src/main/java/bf/gfx/DesignBridge.java` (+43):
- New public `modelForRender(String)`: **exact `models.get(key)` first**, then `MODEL_ALIASES.get(key)` fallback, else **one** stderr warning per key per session (`[designbridge] WARNING: no boxmodel for key '<k>' (no exact match and no MODEL_ALIASES entry) - it renders NOTHING on the machine/kit path`) via a static warn-once set.
- `appendModel` (the single choke point both render paths share — machine mesh `Renderer.buildMachineMesh` passes `Blocks.key(blockId)`, kit `appendKit` passes `kitModelKey(...)`) resolves through `modelForRender`.

`blockforge/src/main/java/bf/gfx/Renderer.java` (+6/−2):
- `modelFloatNeed` also resolves through `modelForRender` — the buffer capacity pre-check must account for what `appendModel` will actually write (an aliased model previously passed the check with need=0).

Not touched: `evaluatePose`, `firstLoopingClip`, `applyInstanceScale`, `socketWorld` (animation/pose resolution — excluded by the round-4 instruction's "no animation changes" rule; aliased machines render static until that follow-up patch). Entity path unchanged (`renderBoxmodelEntity` pre-resolves via `mobModel`). Placeholder rigs unchanged (exact keys).

### 4.2 Tests — `scripts/round4/Fix1Battery.java` (real boot sequence, scratch CWD with **Fixture A** deployed exactly as the shipped game has it): **20 passed / 0 failed** (`work/round4/fix1_battery_output.txt`)

- Fixture A legacy regression, byte-hash-verified input `3587dccb…`: 24 cuboids / 6 bones / 3 clips, bounds 2.000×7.000×2.000, **696 verts / 9048 floats / 13.0 per vertex / 116 faces**, sockets still `[]` — every round-2 number exact.
- **`appendModel('mach_floodlight_pylon')` = 696 verts (was 0)** — the shipped block id 206 renders the Fixture A rig via the alias; identical vertex count to the exact-key render.
- **`appendModel('mach_hv_relay_transformer')` = 1224 verts (was 0)** — id 205 renders `untitled_model_f942` (47 cuboids); capacity parity `need 21996 ≥ wrote 15912`.
- Machine-path key form `Blocks.key(206)` = `mach_floodlight_pylon` renders through the alias (696).
- Warning: unresolved key renders 0 verts, prints **exactly one** warning naming the key and "renders NOTHING"; second call silent.
- Regression: model total 261 (this scratch's layout), placeholder rigs still exact-keyed, block ids 206/205 as shipped.
- Baseline contrast (pre-fix classes on the same scratch): the alias tests fail with `verts=0` (demonstrated in the Fix2Battery baseline run, §5.2).

### 4.3 GLGate + screenshot A/B (real game boots, llvmpipe/Xvfb)

| Run | Code | Result |
| --- | --- | --- |
| Post-FIX1 GLGate, pylon world (`work/round4/glgate_fix1.log`) | FIX1 | **16 passed / 1 failed / GL errors 0** — all world/boss/machine/UI/settings phases PASS; machine meshes 40320 verts |
| **Control GLGate** (`work/round4/glgate_control.log`) — **baseline 8a3f43f classes** on a copy of the same save | pre-fix | **17 passed / 0 failed / GL errors 0** |
| Post-FIX2 GLGate (`work/round4/glgate_fix2.log`) | FIX1+FIX2 | **17 passed / 0 failed / GL errors 0** |

**The one FAIL (post-FIX1 "light blocks too dim, blockLight 0") is root-caused to save-state drift + a stale test assumption — not FIX1:**
1. **New finding (test bug):** GLGate's lamp phase places block id 104 believing it an "always-lit lamp (grid-independent)" (`GLGate.java:450-455`), but the current registry says **id 104 = `packed_ice`** (opaque, light 0) — runtime-verified (`Blocks.key(104) = packed_ice`; `blocks.json`). The phase actually measures torch light from the 4 torches (id 103, light 14) it places along the same line.
2. In the post-FIX1 boot, that line's column (`-2,-8`) was a **water pocket**: the placed lamp sits at y=55 with all six neighbors = water (id 9) in the saved chunk — torch light attenuates through water → sampled cells 0.
3. The control run (pre-fix code, one boot later on the same save lineage) found the column risen to y≈61 (mossed_concrete) → torch light propagated in air → **blockLight 9, PASS**. The post-FIX2 boot (same code as FIX1+FIX2, another boot later) also read **9, PASS**.
4. FIX1 touches only model-key resolution (`appendModel`/`modelFloatNeed`); block registry, light propagation and world simulation are untouched. Machine/boss/world phases PASS in all three runs; machine verts 40302–40320 (±0.05%, population drift 106→118 cells).
5. Round 3's only prior completed run on this save lineage never reached the lamp phase (all three attempts timed out, `GLGATE_EXIT=124`), so "this save always passed the lamp test" was never true.

**Pylon visibility A/B (the fix's visual proof; native-resolution region crops of the pylon's screen footprint, `scripts/round4/pylon_region_ab.py` → `work/round4/region_*.png`):**

| Capture | Code / deploy state | Dark px in the 80×180 pylon region | Mast signature (column scan x 530–552) |
| --- | --- | --- | --- |
| `world_nokey_R5.png` (round 3, BEFORE) | pre-fix, pylon block present, no block-key file | **0** | none |
| `world_withkey_R6.png` (round 3, deploy workaround) | pre-fix, `mach_floodlight_pylon.json` deployed | 1728 | full mast (56×148-px footprint incl. head/base) |
| post-FIX1 world capture (AFTER) | FIX1, **no block-key file** | **2255** | **full mast: 9×149-px dark rusty column at x 537–545 / y 277–425** |

- The post-FIX1 capture shows the complete structure where the pre-fix capture (same world layout, same camera) shows **nothing** — independently vision-verified part-for-part ("thin dark rusty-red vertical pole… wide near-black boxy slab capping the mast… small dark slab wider than the mast at the bottom… thin flat wooden plate"), colors consistent with the `rusted_iron` sidecar texture. Preserved as `work/round4/pylon_ab_fix1.png` (side-by-side) and `work/round4/pylon_3way.png` (R5 | control | post-FIX1).
- Whole-frame R5-vs-NEW pixel diff is **not** a clean metric (the two boots are 6 h and several saves apart: sky/water/machine-animation drift changes ~55% of pixels by any amount, ~12% by more than 30/255) — the region-crop and vertex-count evidence above are the load-bearing proof.
- The control run (pre-fix code, current save) shows **no pylon structure** anywhere in frame — with baseline code the machine stays invisible regardless of save state.
- Capture-path note: the post-FIX2 GLGate re-runs from the same scratch dir and overwrites `work/round3/glgate_diff/glgate/*.png`; the post-FIX1 world shot survives as the derived evidence images above, and its pixel measurements are recorded here.

### 4.4 HeadlessTest after FIX1: **1397 passed / 0 failed.**

---

## 5. FIX 2 — sidecar merge by key + built-in stem preservation (`18285f0`)

### 5.1 What changed

`blockforge/src/main/java/bf/gfx/DesignBridge.java` (+10/−2, `loadMaterialManifests`): the classpath `MANIFEST_STEMS` loop is no longer gated on `if (CWD list is empty)` — classpath stems are **merged in for keys absent from the CWD list**; the per-stem read loop still prefers the CWD file, so **CWD wins per key**. Previously any single CWD sidecar shadowed all 15 shipped manifests.

`blockforge/src/main/java/bf/gfx/Atlas.java` (+34, `materialStemList` + new `classpathMaterialStems()`): a non-empty custom CWD `textures/materials.txt` now gets every shipped classpath stem appended that it doesn't already list (custom order first, dedup). Previously the custom list **replaced** the classpath list, dropping every built-in material stem.

### 5.2 Tests — `scripts/round4/Fix2Battery.java`, deploy-trap layout (one CWD sidecar + `materials.txt` naming **only** `rusted_iron`), real boot sequence: **post-fix 13 passed / 0 failed** vs **baseline (pre-fix classes, same scratch) 8 passed / 5 failed** (`work/round4/fix2_battery_output.txt`)

| Check | Baseline (pre-fix) | Post-FIX2 |
| --- | --- | --- |
| CWD sidecar `floodlight_pylon` loaded | PASS | PASS (slots `{6e5a4e=rusted_iron}`) |
| All 15 shipped classpath manifests also loaded | **FAIL — all 15 shadowed** | **PASS (16 manifests)** |
| Merged manifest content (grid_lamp `#22252a → shadow_steel`) | **FAIL (null)** | PASS |
| Custom stem `rusted_iron` resolves | PASS (479) | PASS (479) |
| Built-in stems `shadow_steel` / `cast_iron_plate` / `cut_timber_deck` resolve with the short custom list | partial (block-art accident / **cut_timber_deck −1**) | **PASS (481 / 480 / 493)** |
| Shipped grid_lamp binding chain (slot + atlas layer) | **FAIL** | PASS |
| B-prime mast keeps its sidecar texture | PASS | PASS (self-consistent layer 479) |
| FIX1 alias path intact | **FAIL (mach_floodlight_pylon verts=0)** | PASS (120 verts) |
| Mesh stats / model count unchanged | PASS | PASS (120 verts / 1560 floats / 13.0; 262 models) |

Atlas layer indices shift when a short custom list is present (rusted_iron moves earlier) — indices are internal, resolved by name at bake; visual output unchanged. On the full-list layout (round-3 `loader_run` scratch) the merge is a no-op: `[designbridge] 16 strata.materials.v1 manifests loaded` (was 1), atlas still 506 layers, mast still layer 493, all other numbers identical (`work/round4/fix2_probe_output.txt`).

### 5.3 Post-FIX2 full battery: HeadlessTest **1397 / 0**; Fix1Battery **20 / 0**; Fix2Battery **13 / 0**; B-prime loader probe all-numbers-stable; GLGate pylon world **17 passed / 0 failed / GL errors 0** (§4.3 table).

---

## 6. Remaining gaps (deliberately NOT implemented this round — prepared as separately reviewed patches)

Per the round-4 instruction these are **not** in the two commits; each needs golden tests from the DesignBridge reference dump — which is still absent (§2). The acceptance numbers already captured (from B-prime through the real loader) stand ready as goldens pending the official dump:

| # | Gap | Golden values already captured | Proposed patch size (round-3 §6) |
| --- | --- | --- | --- |
| 1 | Texture/UV: renderer uses per-face full-tile UV, not the studio's planar 16-vox/tile projection | UVs only ever 0.0/1.0 at quad corners; 7-vox face gets one full tile | separate patch (Q4) |
| 2 | Sockets/events/FX dropped by `parseV1` | expected `power_in=(0.28125,0.03125,0.5)+cell`, `light_origin=(0.5,1.375,0.34375)+cell`; 3 events + 1 fx recipe in file, 0 at runtime | round-2 FIX 1–2 |
| 3 | Animation: ease dropped (linear only), scale keys dropped, Euler order X→Y→Z vs studio XYZ | ease divergence (0.6667°, 1.3333°, 0.3333°) at t=0.3; Euler max|Δ| 0.01269 vox on key (−4,7,2) | round-2 FIX 4–5 |
| 4 | Ground-sink: kit models float 0.375 blocks on 5/8 fractional columns | base plane at exactly integer cell Y (64.00000); `Mesher.groundDrop` −0.375 exists but applies to plants only | separate patch |
| 5 | Emissive lens reads dark (relight backlog / kit-path emissive unresolved) | `relightQ` up to 467k with 250k-job shed events in GLGate boots | follow-up probe first |
| 6 | `units`/`voxPerMetre` never validated or applied | vpm=32 canary parses identically to vpm=16 | round-2 FIX 6 |
| 7 | **NEW:** GLGate lamp phase stale id assumption — id 104 is `packed_ice`, not an always-lit lamp; the phase is terrain/water-sensitive | §4.3 root-cause; control + post-FIX2 boots read 9, the water-pocket boot read 0 | test-harness fix (id or placement), separately reviewed |
| 8 | Official Fixture B bytes + `fixture_b_reference_dump.json` still not transferred — **no parity claim possible** | §2 search ready to verify on arrival; the B-prime probe chain is fixture-agnostic | DesignBridge-side delivery |

---

## 7. Rollback commands

```bash
cd /home/z/my-project

# Revert FIX2 only (sidecar/stem merge):
git revert 18285f0

# Revert FIX1 only (alias fallback + warning):
git revert 6455e05

# Revert both, newest first:
git revert 18285f0 6455e05

# Rebuild after any revert (writes blockforge/build/classes):
bash scripts/build_blockforge.sh          # includes HeadlessTest gate
#   (or: cd blockforge && find src/main/java -name '*.java' | xargs javac -d build/classes ...)

# Full-engine restore to the pre-round state (independent of git):
cd /home/z/my-project && rm -rf blockforge && \
  unzip work/backup_round4/blockforge_pre_round4.zip   # SHA-256 e2ea91943d60ff4b…, 584-file source manifest alongside

# Verify tree identity against the round-3 close-out mirror:
diff -rq blockforge /tmp/my-project/blockforge          # empty = byte-identical to pre-round
```

Nothing else in the tree was modified: `git status` untracked set unchanged except the new `work/round4/`, `scripts/round4/` and this report; `git diff HEAD` is empty (worktree clean).

---

## 8. Test and capture index (exact paths)

| Artifact | Path |
| --- | --- |
| Fixture B-prime runtime dump (pre-fix baseline) | `work/round4/baseline_probe_output.txt` (+ `_stderr.txt`) |
| Post-FIX1 / post-FIX2 probe dumps | `work/round4/fix1_probe_output.txt`, `work/round4/fix2_probe_output.txt` |
| FIX1 battery (20/0) | `work/round4/fix1_battery_output.txt`, `scripts/round4/Fix1Battery.java`, runner `scripts/round4/run_fix1_battery.sh` |
| FIX2 battery (13/0 post, 8/5 baseline) | `work/round4/fix2_battery_output.txt`, `scripts/round4/Fix2Battery.java`, runner `scripts/round4/run_fix2_battery.sh` |
| GLGate logs (post-FIX1 16/1, control 17/0, post-FIX2 17/0) | `work/round4/glgate_fix1.log`, `glgate_control.log`, `glgate_fix2.log` |
| GLGate captures (post-FIX2 run, current) | `work/round3/glgate_diff/glgate/*.png` |
| Pylon A/B evidence images | `work/round4/pylon_ab_fix1.png` (R5 vs post-FIX1), `work/round4/pylon_3way.png` (R5 \| control \| post-FIX1), `region_*.png`, `zoom_*.png`, `panel*.png` |
| Round-3 baseline captures (before state) | `work/round3/evidence/world_nokey_R5.png`, `world_withkey_R6.png` |
| Pre-round backup | `work/backup_round4/blockforge_pre_round4.zip`, `engine_sources_pre.sha256`, `/tmp/my-project` mirror |
| Hash-search script + results | `scripts/round4/hunt_official_fixture_b.py` (§2) |

**Test counts, one line each:** HeadlessTest 1397/0 (after FIX1) and 1397/0 (after FIX2); Fix1Battery 20/0 (after FIX1, re-verified 20/0 after FIX2); Fix2Battery 13/0 (after FIX2; 8/5 on pre-fix baseline classes); GLGate 16/1 (post-FIX1, lamp failure root-caused to environment + stale test id), 17/0 (baseline-code control), 17/0 (post-FIX2); Fixture A regression exact at every step; official Fixture B import BLOCKED (bytes absent — B-prime stand-in only, no parity claim).
