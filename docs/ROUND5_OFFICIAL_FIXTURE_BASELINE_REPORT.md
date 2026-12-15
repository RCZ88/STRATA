# ROUND5_OFFICIAL_FIXTURE_BASELINE_REPORT.md

**STATUS: STOPPED AT THE SECTION-2 GATE — THE OFFICIAL FIXTURE ARCHIVE IS NOT ATTACHED AND NOT PRESENT IN THIS SANDBOX. NO BASELINE RUN. NO B-PRIME SUBSTITUTION. NO PARITY CLAIM.**

**Round:** 5B (Official Fixture B read-only MinecraftClone baseline)
**Agent:** MinecraftClone coding agent
**Evidence timestamp:** 2026-12-07 18:20:19 UTC (gate hunt), report finalized 2026-12-08
**New output this round:** `work/round5_official_fixture_baseline/` + this report + `scripts/round5/gate2_hunt.sh`. Nothing else.

---

## 0. Bottom line

The Round 5A transfer archive — the one ZIP that must contain the `fixture_b_transfer/` package with its `manifest.sha256` and the official Fixture B members — **was not attached to the Round 5B message and does not exist anywhere in this sandbox**. The only attachment is the prompt file itself (`upload/STRATA_R5B_MinecraftClone_Official_Fixture_Baseline_Prompt.md`). The Round 5A prompt was sent to this agent by mistake and retracted by the user; the Round 5A ZIP must be produced by the **DesignBridge agent in its own sandbox** and attached here before this round can proceed.

Per the round instruction's explicit stop condition — *"missing archive … Stop at that gate and report the precise blocker. No B-prime substitution and no parity claim."* — this round stops at the Section 2 gate. Sections 3–6 were **not executed**. Nothing was modified, regenerated, renamed or deleted; no commits were created.

Section 1 (checkout verification) was completed in full first, as the instruction requires, and is reported below.

---

## 1. Repository identity and working-tree state (Section 1 — COMPLETE)

### 1.1 Identity

| Item | Value | Evidence |
| --- | --- | --- |
| Repository root | `/home/z/my-project` | `git rev-parse --show-toplevel` |
| Branch | `main` | `git branch --show-current` |
| HEAD | `9427642879db70a295c838e2b5fe029db16f13c1` "Initial commit", 2026-12-07 18:16:05 +0000 | `git log -1 --format` |
| History | Single commit. **The sandbox recycled again after Round 4 closed** (round-1 `de0a1a17…`, round-2 `a18c8a85…`, round-3-start `967402d2…`, round-4-start `16d53599…`, now `9427642…`; `git reflog` shows one fresh init). The Round 4 commit objects `8a3f43f` / `6455e05` / `18285f0` no longer exist as objects — exactly the situation this round's instruction anticipates ("inspect the actual source instead") | `git log --all`, `git reflog` |
| Tracked changes | **0 modified, 0 staged** — `git status --short --untracked-files=no` is empty | command output preserved in §1.4 |
| Untracked paths | **3565** (as of report time, twice-verified stable; includes this round's 3 new evidence/script entries). The engine tree `blockforge/` (667 `src` files, 374 `build` files), `work/`, `scripts/`, `audit_assets/` etc. are untracked-but-intact, as in every prior round | full listing: `work/round5_official_fixture_baseline/section1_git_status_full.txt` |

Sanity cross-check: the untracked set contains exactly **667 `blockforge/src` entries**, matching the Round 4 baseline commit `8a3f43f`'s tracked file count — the engine source tree survived the recycle intact.

### 1.2 Round 4 fixes verified present in source (history-less verification)

The expected commits `6455e05` (R4-FIX1) and `18285f0` (R4-FIX2) are **not in this repository's history** (fresh single-commit init). Direct source inspection confirms both fixes are present and intact in the working tree:

**FIX1 — exact model-key lookup, then MODEL_ALIASES fallback:**

| Location | What is there |
| --- | --- |
| `blockforge/src/main/java/bf/gfx/DesignBridge.java:26` | `public static final Map<String, String> MODEL_ALIASES` |
| `DesignBridge.java:503` | `modelForRender(String)` — exact `models.get(key)` first, then `MODEL_ALIASES.get(key)` fallback |
| `DesignBridge.java:524-526` | warn-once message: `[designbridge] WARNING: no boxmodel for key '<k>' (no exact match and no MODEL_ALIASES entry) - it renders NOTHING on the machine/kit path` |
| `DesignBridge.java:991-994` | `appendModel` (shared machine/kit choke point) resolves through `modelForRender` — `// ROUND 4 FIX 1` comment present |
| `blockforge/src/main/java/bf/gfx/Renderer.java:3115-3120` | `modelFloatNeed` resolves through `modelForRender` (buffer capacity pre-check parity) |

**FIX2 — CWD material sidecar merge by key + built-in stem preservation:**

| Location | What is there |
| --- | --- |
| `DesignBridge.java:423-429` | `// ROUND 4 FIX 2: merge, never replace` — classpath `MANIFEST_STEMS` merged in for keys absent from the CWD list; CWD wins per key |
| `blockforge/src/main/java/bf/gfx/Atlas.java:1427` | `materialStemList()` |
| `Atlas.java:1457` | merge loop appending every shipped classpath stem not already in the custom CWD `textures/materials.txt` |
| `Atlas.java:1475` | `classpathMaterialStems()` |

Both fixes therefore remain in effect in this sandbox regardless of the recycled git history. No history was rewritten and no commits were recreated, per the instruction.

### 1.3 Round 4 external backup and source manifest — intact, NOT restored

| Artifact | Status |
| --- | --- |
| `work/backup_round4/blockforge_pre_round4.zip` | Present, 26,342,434 bytes, SHA-256 `e2ea91943d60ff4b060db5e76cbab4602cfbc24a478d2cfa069d169c659743b3` — matches `ROUND4_IMPLEMENTATION_REPORT.md` §0 exactly |
| `work/backup_round4/engine_sources_pre.sha256` | Present, 584-line source manifest |
| `/tmp/my-project` full mirror (round-3 close-out state) | Still present (root listing verified) |
| Fixture A (legacy regression fixture) | **Preserved byte-exact**: `audit_assets/zip247/floodlight_pylon/floodlight_pylon_v1.boxmodel.json` = `3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33` — unchanged, not replaced, not overwritten |

### 1.4 Recorded Round 4 reference baseline (per instruction §1.4 — reference values, not re-run this round)

HeadlessTest **1397/0** · Fix1Battery **20/0** · Fix2Battery **13/0** · GLGate post-FIX2 **17 passed / 0 failed / 0 GL errors** (baseline-code control 17/0; post-FIX1 16/1 with the documented lamp-phase anomaly). Source: `download/ROUND4_IMPLEMENTATION_REPORT.md` §4.3–§5.3.

The GLGate lamp-phase defect diagnosis is preserved unchanged: GLGate's lamp phase (`GLGate.java:450-455`) places block id **104 believing it an always-lit lamp, but the registry says id 104 = `packed_ice`** (opaque, light 0); the phase actually measures torch light and is terrain/water-sensitive. **No lighting code and no harness edits were made this round.** No GPU-performance claims (all prior results are headless/Xvfb/llvmpipe).

---

## 2. THE GATE — official fixture archive verification (Section 2 — **FAILED: MISSING ARCHIVE**)

**Precise blocker:** *No Round 5A ZIP archive is attached to the Round 5B message.* The message's only attachment is the prompt file `STRATA_R5B_MinecraftClone_Official_Fixture_Baseline_Prompt.md` (7,850 bytes, 2026-12-07 18:15). The user retracted the mis-sent Round 5A prompt ("you're not supposed to work on the design bridge") — the Round 5A packaging task belongs to the **DesignBridge agent's separate sandbox**, and its output ZIP has never reached this sandbox.

Read-only verification of that claim (full evidence: `work/round5_official_fixture_baseline/section2_gate_hunt_output.txt`, generated by `scripts/round5/gate2_hunt.sh`):

1. **Name hunt** over every file in `/home/z` and `/tmp` (including all zip members by name): **zero** hits for `manifest.sha256`, `fixture_b_transfer`, `fixture_b_reference_dump`, `sfx_bank.zip`, `vfx_bank.zip`, `source.db`, or any `fixture_b_round5`/round-5 transfer archive name.
2. **Upload directory**: nothing new since Round 4 closed except the two prompt `.md` files (R5A 18:14, R5B 18:15).
3. **Hash check of every fixture-B-adjacent candidate in the tree** against the ten required official member hashes:

| Required member (per instruction §2.3) | Required SHA-256 | Verdict |
| --- | --- | --- |
| `fixture_b/source.db` | `b2faa47e77ff6d30739d89a61bc43e18abec19d065f7b3222982dcb3b32f7f18` | **ABSENT** |
| `fixture_b/floodlight_pylon_v1.boxmodel.json` | `1eba41cd3a88dfdadcdef45d6e63b54ccdddd5d94770da2bb57034c608a2d809` | **ABSENT** — every candidate is Fixture A (`3587dccb…`) or B-prime (`3dc16c39…`) |
| `fixture_b/materials.json` | `83dc4ff8f2b1607b425a4a24dacafe3f1bce9443200e95d93e462ab7253e848c` | **ABSENT** — B-prime sidecar is `5db85fef…` |
| `fixture_b/rusted_iron_v1.png` | `67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101` | **PRESENT, byte-exact** (e.g. `work/round3/loader_run/textures/rusted_iron.png`, `work/round4/fix2_battery/textures/rusted_iron.png`) — the single official byte that ever reached this sandbox, same as Round 4 reported |
| `fixture_b/fixture_b_reference_dump.json` | `9dfebdf70dc7671ecb6c0047b41963e65bf23e14e7f123d48fb7502b33e21638` | **ABSENT** (zero name hits anywhere) |
| `fixture_b/floodlight_pylon_v1.glb` (canonical) | `adbd4804cf8409d33fcc47d83558dcea38f65f7fa78ab66f46f6922599ab32b7` | **ABSENT** — B-prime studio-door GLB is `2db7fdea…` |
| `fixture_b/floodlight_pylon_v1.legacy_cli.glb` | `7431540d4b7b0b786cc1138899c3d8aef5f091e44dc9a9d0a0a00511d257e00f` | **ABSENT** — B-prime cli-door GLB is `8ebcd850…` |
| `fixture_b/floodlight_pylon_v1_cues.json` | `615020395928476a8f36deec9597662cc2d703f8db1a17661c8c0722baa17d3d` | **ABSENT** |
| `fixture_b/sfx_bank.zip` | `5757350181db11cb3daf470d0411a07d52507bcae140d6b3d5a40ac573594da0` | **ABSENT** — the only bank present is the round-3 B-prime `studio_sfx_bank.zip` (`300d1eb2…`) |
| `fixture_b/vfx_bank.zip` | `016db6c508972106ae90d30d92f9c8f63084a6ad2d55688fc19db22d1c339d5c` | **ABSENT** |

4. **B-prime explicitly NOT substituted.** Everything resembling Fixture B in this sandbox is the round-3 B-prime reconstruction (studio commit `c1012a6`, not the official `c2476a2` / tag `v1`): boxmodel `3dc16c39…`, sidecar `5db85fef…`, `fixture_b_prime.db` `9ebdaaf1…`, studio/cli-door GLBs `2db7fdea…` / `8ebcd850…`, `studio_sfx_bank.zip` `300d1eb2…` — all hash-mismatched against every official value above, and `download/round3_fixture_b_bundle.zip` is a B-prime evidence bundle, not the official package.

Per the instruction: *"If any member is absent or its hash differs, stop and report it. Never regenerate the official fixture in the game repository."* **Stopped. Nothing was regenerated.**

---

## 3. Sections 3–6 — NOT EXECUTED (blocked at the Section 2 gate)

| Instruction section | Status | Note |
| --- | --- | --- |
| §3 Official Fixture B loader baseline | **NOT RUN** | No official bytes exist here to load. No loader paths to record. No block-key-named workaround file was deployed (the alias fallback from FIX1 is the intended resolution path and remains in source). No comparison against `fixture_b_reference_dump.json` was possible — therefore **no parity claim of any kind is made**, for the third consecutive round |
| §4 Round 4 regression runs (HeadlessTest, Fix1Battery, Fix2Battery, GLGate) | **NOT RE-RUN this round** | The round stopped at the gate, upstream of §4. The Round 4 recorded results (§1.4 above) stand as the last verified reference on this engine tree. All four runner scripts remain available and unmodified: `scripts/round4/run_fix1_battery.sh`, `run_fix2_battery.sh`, `run_glgate_r4fix2.sh`, `scripts/run_headless.sh` |
| §5 Strict no-edit rule | **HONORED** | Zero Java/source edits; zero shader/lighting/culling/vertex/atlas/material/importer/placement changes; zero regenerated or rewritten fixtures; zero commits; zero cleanup of existing scratch/evidence folders. All new output lives under `work/round5_official_fixture_baseline/`, `scripts/round5/`, and this report |
| §6 This report | Delivered | Status: stopped-at-gate blocker report, exactly as the stop condition requires |

---

## 4. Precise blocker and how to unblock

**BLOCKER (single dependency):** the Round 5A ZIP produced by the DesignBridge agent — one archive containing the complete existing `fixture_b_transfer/` package: `manifest.sha256`, `MANIFEST.md`, package README, and all listed members including `fixture_b/source.db`, the official boxmodel JSON (`1eba41cd…`), materials sidecar (`83dc4ff8…`), `rusted_iron_v1.png` (`67e80585…`), `fixture_b_reference_dump.json` (`9dfebdf7…`), canonical GLB (`adbd4804…`), obsolete legacy CLI GLB (`7431540d…`), cues (`61502039…`), `sfx_bank.zip` (`57573501…`), `vfx_bank.zip` (`016db6c5…`).

**To unblock:** attach that ZIP to the next message to this agent. On arrival this sandbox is ready — the verification chain is fixture-agnostic and already scripted:

1. Extract to a disposable scratch directory outside tracked source paths; do not modify the archive or any member.
2. `sha256sum -c manifest.sha256` from the package root — every member must pass.
3. Independent per-member SHA-256 check against `MANIFEST.md` and the ten expected values above.
4. Then proceed with §3 (read-only loader baseline through the real boot sequence `BlockRegistry.load` → `Atlas.bake` → `DesignBridge.loadAll`, dumping every parsed field for the field-by-field comparison — model identity/units, bones/pivots/transforms, cubes/slots/bounds, sockets, animation clips/tracks/keys/easing/sampled poses, events, FX recipes, sidecar bindings, UV projection inputs, warnings/dropped fields) and §4 (the four regression suites, unchanged).

**No fixture member will be regenerated, reconstructed or substituted in this repository under any circumstance.**

---

## 5. Proposed next patch order (PROPOSAL ONLY — not implemented, per instruction §6.10)

Unchanged from Round 4 §6 and still gated on the official reference dump for golden values; each patch is to be separately reviewed with golden tests derived from `fixture_b_reference_dump.json` once it arrives:

1. **Sockets / events / FX parsing** — `parseV1` currently drops them (expected runtime values already captured from B-prime: `power_in=(0.28125,0.03125,0.5)+cell`, `light_origin=(0.5,1.375,0.34375)+cell`; 3 events + 1 FX recipe in file, 0 at runtime).
2. **`units` / `voxPerMetre` validation and application** — currently never read (vpm=32 canary parses identically to vpm=16).
3. **Animation fidelity** — ease curves (currently linear-only), scale keys, Euler order X→Y→Z vs studio XYZ.
4. **Texture/UV: studio planar 16-vox/tile dominant-axis projection** — currently per-face full-tile UVs (0.0/1.0 at quad corners); must respect the v1 contract (no alpha-inferred blend modes, no v2 per-face proposal, 13-float/52-byte vertex layout untouched).
5. **Ground-sink** — kit models float 0.375 blocks on 5/8 fractional columns (base plane at integer cell Y).
6. **Emissive lens** — reads dark; relight backlog probe first.

GLGate harness fix (lamp phase id 104 = `packed_ice`) remains a separately reviewed test-harness change.

---

## 6. No-change statement (exact)

**No source files, pinned fixtures, fixture bytes, tracked files, existing commits or evidence folders were changed, regenerated, renamed, replaced or deleted in this round. No commits were created. No `git clean`, reset, restore, checkout or `rm -rf` was run. Nothing was restored from backup.** `git status --short --untracked-files=no` is empty (0 modified tracked files); the untracked set changed only by this round's new outputs: `scripts/round5/gate2_hunt.sh`, `work/round5_official_fixture_baseline/section2_gate_hunt_output.txt`, `work/round5_official_fixture_baseline/section1_git_status_full.txt`, this report, and its `download/` copy. There is nothing to roll back.

---

## 7. Evidence index (exact paths)

| Artifact | Path |
| --- | --- |
| Section-2 gate hunt output (name hunt + all hashes + verdict table) | `work/round5_official_fixture_baseline/section2_gate_hunt_output.txt` |
| Gate hunt script (reproducible, read-only) | `scripts/round5/gate2_hunt.sh` |
| Full `git status --short --untracked-files=all` listing (3565 paths) | `work/round5_official_fixture_baseline/section1_git_status_full.txt` |
| Round 4 implementation report (baseline reference) | `download/ROUND4_IMPLEMENTATION_REPORT.md` |
| Round 4 pre-fix engine backup (intact, not restored) | `work/backup_round4/blockforge_pre_round4.zip` + `engine_sources_pre.sha256` |
| Round 3 loader report (B-prime basis) | `download/ROUND3_FIXTURE_B_LOADER_REPORT.md` |
| Round 1 import contract | `MINECRAFTCLONE_IMPORT_CONTRACT.md` (root and `download/` copies) |
| Round 3 B-prime evidence bundle (NOT the official package — kept for provenance only) | `download/round3_fixture_b_bundle.zip` |
