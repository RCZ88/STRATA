# STRATA — W2 IMPLEMENTATION REPORT (asset probe, SEAM-5 wiring, held-item orientation, flora latch, water binding)

**Agent:** bf.* (owns `src/bf/**` only). Host: Linux sandbox, JDK 21, Xvfb + llvmpipe (LLVM 19.1.7).
**Rule of proof:** every fix in this report ships with a measured capture. A claim without a capture is not a fix.

## Scope decision (per the owner's instruction)

"do whats applicable to ur game or like ur repository. ur stuff, ignore the design bridge one."
Executed: **A5** (bf.debug), **SEAM-5** (contract ACK'd, both sides in one body), **A2** (bf.gfx), **A3** (bf.world/bf.gfx) — all land in `src/main/java/bf/**` + `src/main/resources/**`, my repo. **Skipped: A4's dispatch** (tools/designbridge, H9 byte decisions, the export backlog) per the explicit instruction. H9 consequence noted below.

---

## 0. The tree/nature question — the answer stands, and the alarm now exists

The root cause of "nature stuff not following the designed assets" is already measured and unchanged by this wave (it was never a worldgen problem):

1. Trees stamp correctly; **every canopy/drape/groundcover cell is a renderType-3 "kit" block drawn through ONE 524,288-float per-frame buffer** that a real forest oversubscribes **57.8x** — the loops `break` at capacity, silently, machines first, nature last (~98% of canopy cells dropped, popping by chunk-iteration order).
2. The few plates that draw are painted by the `strata.materials.v1` **sidecar** (cedar canopy → `cut_timber_deck` timber), not the designed PNG (D0.4).
3. The kit path has **no time term at all** — designed canopy wind cannot reach it.

Full chain with file:line and 4 probe runs: `STRATA_NATURE_RENDER_ROOT_CAUSE.md` (download/). **What W2 adds:** the missing alarm. The `--asset-probe` now emits per-asset four-level verdicts (a silent `RESOLVED_NOT_DRAWN` can never ship silently again — the probe's whole purpose), the W5d latch-3 makes the band-48..63 fallback loud in the draw path, and the new observe fields (`floraSwayAmplitude=0.0 / floraSwayDriver="none" / structureWindPhase=0.0`) record the missing nature↔animation coupling in every capture — the acceptance gate for SEAM-3. The buffer fix itself (root-cause option A, per-chunk static kit meshes) was NOT in my dispatches and remains open.

---

## 1. A5 — `--asset-probe` + the observe field wave

### 1.1 The probe (HIGHEST PRIORITY — built, run, evidence in `w2_evidence/w2_asset_probe/probe.json`)

`bf.debug.AssetProbe` (new, ~770 lines), runner `bf.Main --asset-probe=<spec.json> --observe-out=<dir> --rd 2`. Four levels per asset, reported separately; verdict ∈ APPLIED | LOADED_ONLY | UNRESOLVED | RESOLVED_NOT_DRAWN | DRAWN_NOT_ANIMATED | MISSING.

- **L1 LOAD** — parses (DesignBridge / StructureLoader / atlas bake).
- **L2 RESOLVE** — the runtime consumer returns non-null, measured through the REAL `Renderer.kitModelKey` by reflection (never a replica).
- **L3 SUBMIT** — the asset is staged INTO THE LIVE WORLD and the machine+kit accumulate that `drawAccum` uploads is measured frame-to-frame (`Renderer.machineVerts` delta, `Observe.countDraw` live in the same frames). Replacement-aware: the probe also verifies the staged cell is in the world, so a 0-delta is attributed honestly.
- **L4 ANIMATE** — pose delta between two times through the same `evalClip` the render lane calls.

**Measured verdict table (seed 1337, radius 2):** applied=11, nonApplied=4.

| asset | L3 verts | verdict |
|---|---|---|
| flora variant 10 (boxmodel band) | +540 | APPLIED |
| flora variant 44 (mesh band) | +9,438 | APPLIED |
| **flora variant 50 / 63 (dead band 48..63)** | **0** | **RESOLVED_NOT_DRAWN — the invisible-plant class, silent no more** |
| cedar_canopy_plate (169) | +36 | APPLIED |
| tree_sluice_cedar_l (stamped) | +6,204..+11,046 | APPLIED |
| **tree_conduit_strangler_xl** | — | **MISSING (no asset on disk — the A4 export backlog, measured game-side)** |
| kiln_warden / char_lineman / vanguard_base_rig | appendModel 1494/1842/1194 verts; clips pose-delta 96.5/240.7/127.8; sockets resolve | APPLIED |
| spillway_water_surface / _horizontal / _vertical | water pass binds atlas layers 494/496/495, uWaterTex=1 | APPLIED |
| **untitled_7d59_material** | baked nowhere, referenced by nothing | **MISSING** |
| mach_rotary_drill (193) | +408 | APPLIED — **honest correction**: the registered machine DOES draw a fallback rig game-side; the A4 backlog item is about the DESIGNED rig, not visibility |

The dispatch's warning is satisfied: two+ non-APPLIED verdicts exist (four), and the probe did NOT return all-APPLIED on its first run — it caught real failures (below).

**Probe-method findings (all measured, all fixed in the probe, all documented in-code):**
- The kit buffer is saturated by the world's own forest at ANY legal radius (`--rd` clamps to ≥2) — staged deltas read 0 even when an asset draws. The probe clears the ambient kit cells of its disposable world for measurement headroom (autosave zeroed at its re-arm SOURCE — `SimSettings.autosaveSec`, which re-arms `state.autosaveSec` every tick).
- The spawn terrace hides an active water channel: a staged flora carrier placed in a flow cell was **reclaimed by the fluid sim** within the wait window (fluid enters replaceable cells). The probe picks dry staging columns.
- Assets must not share columns and must stay inside the always-remeshing neighborhood (edge chunks never remesh inside the wait window — a cedar + structure read 0 at x=36, +36/+7,722 near spawn).
- A fresh world DB decorates for longer than a fixed sleep — staging waits on chunk readiness, not a timer.

### 1.2 The observe field wave (A5/T2+T3)

All in `Observe.java` + call sites, Law 7 shape unchanged (preallocated parallel arrays, String refs, one branch per hook, flush-only serialization): **fpClipName / fpClipTimeMs** (the FP blind-spot close — noted from the HandRenderer swing state, `"fp_swing"`/`"fp_idle"`, instrumentation only, FP rendering untouched), **heldOrientationSource** (`"body_yaw"|"bone_matrix"`), **heldTip** (the socket-forward ray at 0.45 m), **playerIframes / playerDodgeTicks**, **floraSwayAmplitude / floraSwayDriver / structureWindPhase** (honest zeros until SEAM-3 — the gate fields), and **hitStopObservedMs** (noted at the PresentClock publish site because a 100 ms freeze can start and burn entirely inside one frame's tick batch — the boundary sampler alone cannot see it; measured in the attack_connect capture: boundary 150.0 ms + observed tail 100 ms on the next frame).

### 1.3 The six mandated captures (+2)

All via `scripts/run_gl.sh --observe-scene=<spec> --observe-out=...` (the wrapper owns a throwaway Xvfb). Scene specs in `w2_evidence/`. Evidence: `EVIDENCE_SUMMARY.txt` + per-capture observe.json/tiles.

- **tp_attack_orient** — see §3 (the A2 gate). Held=cutter_blade, forced player clip `attack` (→`attack_cutter_light` via TP_CLIP_ALIASES), kiln_warden shield_bash keeps its 4-event schedule.
- **tp_player_dash / fp_player_dash** — see §2 (the SEAM-5 gate). `playerAction: "dodge"` fires the REAL `Player.dodge()` (CombatClock 400 ms) at tick 2.
- **attack_connect** (added) — the FSM attack really connects; hitstop + the Particles crash evidence.
- **tp_bramble_gate** — bramble_sentinel forced onto its floodgate slam: all 5 authored events fire. **Reconciliation (engine wins):** the dispatch's `gate_slam` does not exist on the live rig; the authored clip is `sluice_slam` (+ `telegraph_floodgate_slam`).
- **tp_valkor_pour** — **Reconciliation (engine wins):** the LIVE Valkor is the v5.7 `valkor_boss` 20-bone rig (modelKey `valkor_boss`); it authors NO `ladle_pour` (that clip lives on the superseded `valkor_iron_colossus.json`). First capture honestly recorded the unresolvable-clip state (eventsAuthored=-1, 0 mob events); the shipped capture re-anchors on the live rig's `crucible_sweep` (4 events, all fire).
- **tp_idle_steady** — 600 ticks, first 200 frames discarded: **median 323 draws / 126,962-128,310 tris** (llvmpipe, radius 8, 297 chunks). The first real cost number.
- **water_stage ×2** — see §5.

### 1.4 HeadlessTest (A5/T5)

10 new W2 checks (all PASS every run): matrix-vs-FK agreement (translation == socketWorldInto verbatim; rotation == the chain-point affine difference; orthonormal), the vanguard dodge events fire exactly once across both clocks + restart() re-fires without duplicates, band-48..63 routing pins (semantics unchanged by the latch). Series on the final tree: **1944/1, 1945/0, 1944/1 — var20 = 635/530/604 ms** vs the 600 ms budget. Same P0.3 async-save class as W0 (630/571/641). **Budget untouched** per directive; the finding stands.

---

## 2. SEAM-5 — AnimRuntime.Player production wiring (contract ACK'd, one body)

CONTRACT_ACK recorded both sides (A2 producer + A1 consumer are the same repo here):
- **Construction/lifetime:** `Main.playerAnim = new AnimRuntime.Player(renderer.playerRigKey(), renderer.designBridge)` at boot, owned by Main for the process lifetime; the owner key is the ACTIVE TP rig (vanguard preferred, char_lineman fallback) so the event lane reads the same document the body renders.
- **Sink:** `DefaultSink(state, world, player, renderer.particles, suppressFootstepAudio=true)` bound to the LIVE consumers — `state.audio.play`, `state.fx.addTrauma` (CombatFx.java:57), `particles.burst`. Gameplay listener stays **NULL**: hit/window/telegraph/projectile are not consumed by the cosmetic lane; MobManager/DangerVolume/PlayerActions keep damage authority (BoxmodelMob.java:19-23 untouched and correct).
- **Clocks:** `advanceSim(50.0)` inside the 20 TPS tick loop; `advancePres(PresentClock.poseDt())` once per frame before `renderer.render` (frozen during hitstop — R1 law).
- **ONE dispatcher per channel, no third:** mobs = `BoxmodelMob.fireClipCosmeticEvents` (untouched); player = `AnimRuntime.Player` (its two firing loops now record into the observe ring with entityId 0 — the player lane's record, not a dispatcher).
- **Clip data:** the vanguard rig already authors the contract's events (dodge: whoosh sfx + puff fx + iframes window; attacks: slash sfx + trail fx + hit window; walk/run: footstep_l/r; parry: clang + window + riposte hit). The A1 "clips carrying" deliverable was already shipped in the W1 vanguard batch — the missing piece was 100% runtime, now wired.

**Gates, measured:**
- *clip events firing:* tp_player_dash + fp_player_dash both record whoosh/puff/iframes on the player lane (camera-independent — FP fires too, which thirdPersonPose alone never could).
- *i-frames ONLY 100-300 ms of the 400 ms dodge:* frames 1-3 of 62 show iframes 5→3→1→0 (dodgeTicks 7→1); zero for the remaining 58 frames.
- *hitStopMs>0 on connect:* attack_connect frame 1 boundary = **150.0 ms** (a crit connect: 3 ticks), observed tail 100 ms; frame-crash count **0**. While frozen, draws continue and the fx channels keep integrating (bramble capture: trauma 0.320→0.665, fovKick −3.20, roll 0.13 through the impacts).

**Reconciliations (engine wins, noted in code):**
1. *Footsteps:* Main's stepAccum lane already owns the player's surface-aware footsteps. The player's sink therefore SUPPRESSES clip-footstep audio (mobs keep the clip route). The events still author, record and gate — only the duplicate AUDIO is suppressed.
2. *Cutter blade vs FSM:* the live engine's melee FSM requires a family weapon (`crucible_vacuum_forge` etc.); `cutter_blade` is a canon HEAD that attacks through the legacy raycast path (no family in attacks.json). The dash captures hold cutter_blade as specced; the connect capture fires the FSM with the family weapon while holding the head. **Real gap worth flagging to the campaign:** holding a canon HEAD, the TP body never enters an attack clip on a live swing (the legacy path animates only `player.swing` in FP) — and the FSM weapons have no held-rig draw (headFamily covers only the 3 canon heads). Two sides of the same bridge, post-1.0 material.
3. *Player-lane record semantics:* the observe ring records every cursor crossing on BOTH clocks (sim + pres), so one event can appear twice in the record (once per clock, distinct tick values) while DISPATCHING exactly once — pinned by the HeadlessTest exactly-once checks.

---

## 3. A2 — the held-weapon orientation fix

- **`DesignBridge.boneMatrixInto`** (new, beside `socketWorldInto`, additive): same chain walk (child-first, depth cap 8), composing ROTATION as well — one Euler grammar (`rotXyz` order Z→Y→X, the editor-matching convention), same yaw convention (`rotY`), and the translation written into out[12..14] IS the `socketWorldInto` position (called directly — the two can never diverge; `socketWorldInto` unchanged). Output: 16 column-major floats, caller-owned buffer. The -Z-forward muzzle convention is preserved end-to-end, no conversion.
- **`appendModelMatrix` + the one `appendFace` seam:** m16 != null replaces yaw+translate in the face emitter (normals rotated by the 3x3); the legacy overloads pass null and are untouched.
- **Renderer:** `renderThirdPersonBody` computes the matrix from the live pose and swaps orientation: weapon-rig path → `renderBoxmodelEntityMatrix` (same mobModel fallback chain, light sampling, ensureBuffer); held block/item cubes → matrix overloads keeping the SAME `HELD_CORNERS/HELD_UVS/HELD_N*` static tables and `BlockRegistry.Def` face layers (no `Blocks.tiles` in any hot path). `rMat == null` degrades to the exact legacy body-yaw path.

**Gate (tp_attack_orient):** `heldOrientationSource="bone_matrix"` **62/62** frames; the held tip at t≈0/171/270/450 ms traces a **2.354 m path with a 0.110 m straight-line span** — an arc, not a slide; handSubmitted 62/62, rigSubmitted 62/62, skipReason null 62/62; the kiln's 4 events unchanged; FP untouched (fp_player_dash: `first-person:body-not-drawn` 62/62, hand_space socket).

---

## 4. A3/T1 — the dead flora band 48..63 latch

- `Renderer.appendKit`: a flora_prop carrier resolving the generic `flora_prop` fallback now emits a **latch-3 WARN** naming variant + carrier position + resolved fallback key. Resolution semantics UNCHANGED (HeadlessTest r11 pins hold; new W2 routing pins pass).
- `GenProvenance.floraPropTag`: same latch on the hover/proximity path.
- **Evidence:** the probe run fired the WARN exactly 3× (variant 63 carrier), then quiet; variants 50/63 read RESOLVED_NOT_DRAWN with the staged cell verified in-world and full buffer headroom.

## 5. A3/T2 — the water UV shader binding

- `Renderer` water pass binds the three spillway layers (atlas 494/496/495) to a new sampler slot + `uWaterTex` (kill-switch `BF_WATER_TEX_OFF` for the same-build before/after); `water.frag` samples the layer keyed off the live fluid state — **STATIC_POOL** (full source, no outflow) → `_surface`; **SPREADING_SHEET / ADVECTIVE_CURRENT** (level<1 or strong flow; the scroll already follows the flow azimuth) → `_horizontal`; **DRAINING_FALL** (vertical curtain faces) → `_vertical` — using the SAME face-plane scrolled basis as the wave noise, one 16×16 tile per metre. The layer TINTS the body; **Fresnel and Beer-Lambert composites untouched**. Flow ticks still mark `meshDirty` only (never giDirty, never StructuralSystem.revalidate — verified in the FluidSystem/Chunk paths).
- **Gate:** same build, same scene, same seed — uWaterTex=1 vs forced 0: **6,796/65,536 tile pixels changed (10.4%), channel-sum RMS 39.91**. A `blocks.json` entry would have done nothing (D0.4 was right: this is a shader binding).

---

## 6. New findings shipped from this wave (measured)

1. **FSM-sweep connect crash (FIXED):** `applyMeleeHit → Particles.burst → tileColor` indexed the 242-entry block registry with the held ITEM id (≥1000) → `IndexOutOfBoundsException` at every FSM hit with a held item, aborting the hit path after damage (hit-stop, crit audio, combo toast, durability skipped; only a frame-crash line logged). Dormant in 1.0 (no release weapon carries a melee family). Fix: item ids route through their icon layer (the HandRenderer resolution). Evidence: the pre-fix `[frame-crash]` stack (log preserved in the run history) → post-fix capture with hitstop measured and crash count 0.
2. **Capture hermeticity (FIXED):** all runners shared one world DB; a previous run's combat saved the player mid-air (a re-run booted falling y=78→53). Runners now pin every boot to the canonical spawn and zero autosave at its re-arm source (`SimSettings.autosaveSec`); the polluted DB was purged (created by this session's runs, not user data).
3. **mach_rotary_drill (193) draws** (+408 verts) — the A4 backlog item is about the designed rig, not invisibility. Reported as a correction, probe verdict APPLIED.
4. **The live Valkor rig** is `valkor_boss` (v5.7, 20 bones) and has no `ladle_pour`; anchors re-based on `crucible_sweep`.

## 7. Remaining limits

- The **kit buffer oversubscription** (the tree-rendering root cause) is NOT fixed — the probe now measures it loudly; root-cause option A (per-chunk static kit meshes) remains the recommendation.
- **floraSwayAmplitude=0 / structureWindPhase=0** — honest zeros; SEAM-3 (sway binding) unstarted by design (blocked on the buffer fix for visible effect).
- G1.3 var20 straddles the budget on this host (635/530/604) — the P0.3 async-save finding, budget untouched.
- H9/D-verify (whole-stamp rotation) was A4's to execute per the ruling; nothing in my tree changed exported bytes. The A4 asset backlog (strangler_xl, re-exports, npc exports) unchanged — the probe now measures its game-side state (MISSING / APPLIED-with-fallback-rig).

## 8. Files changed (all under src/main/java/bf/** + resources + specs)

Engine: `Observe.java` (field wave), `ObserveScene.java` (playerAction/playerClip/staging/spawn-pin/hermeticity), `AssetProbe.java` (NEW), `Renderer.java` (matrix held-item paths, FP clip note, kit latch, water uniforms, probe accessors, forced-clip probe hook), `DesignBridge.java` (boneMatrixInto + eulerZyxMatrix + appendModelMatrix + the appendFace seam), `AnimRuntime.java` (player-lane record + footstep suppression flag), `Main.java` (SEAM-5 wiring + probe arg + hitstop note), `Particles.java` (item-id tileColor fix), `GenProvenance.java` (tag latch), `HeadlessTest.java` (w2Checks battery).
Resources: `shaders/water.frag` (spillway sampling). Specs: `asset_probe_w2.json`, `observe_scene_{tp_attack_orient,tp_player_dash,fp_player_dash,tp_bramble_gate,tp_valkor_pour,tp_idle_steady,water_stage,attack_connect}.json`.
Tooling: `scripts/run_gl.sh` (Xvfb wrapper), `scripts/analyze_capture.py`.
