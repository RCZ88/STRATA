# STRATA — WAVE 0 + WAVE 1 EVIDENCE REPORT (bf.*)

**Committed:** `61a7c25` — "bf.*: D0.5 observe header fields + W1 third-person held item (G1 green)"
All other uncommitted work preserved untouched (118 tracked-modified files remain in the working tree).

---

## TASK 0 — DIAGNOSTICS (all five executed, results posted before fix code)

Full findings: `WAVE0_DIAGNOSTICS_REPORT.md` (same directory). Executive summary:

| ID | Question | Verdict |
|---|---|---|
| D0.1 | Does char_lineman define a hand socket? | **FORK A — pure code fix, NO re-export.** No authored `sockets` entry, but the rig carries a dedicated cube-free `weapon_hand_r` anchor bone (parent `hand_r`), and the production resolver `DesignBridge.socketWorld/Into` (:1357/:1398) treats bone names as sockets natively (:1366/:1409 → `boneTransformPoint` :1923 walks the animated chain). Clips animate `arm_r_upper/forearm/hand_r`, so the anchor inherits every clip. |
| D0.2 | Which Valkor is live? | **ValkorIronColossus** (BoxmodelMob, dispatcher-reachable) — foundry spawn Main.java:1805-1808, arenas.json `bossId: valkor_iron_colossus`, `resolveBossId` remaps "valkor"/"cold_forge"/"valkor_boss"/"valkor2" → VIC (:165-173); husk_king/iron_colossus purged (null). Legacy `Valkor`/`IronColossus` reachable ONLY via kind-named eggs + factory arms. W4 = retirement, not re-routing. |
| D0.3 | Nature wiring matrix | Trees 23/24 wired at canon 45/35/15/5 cohorts; `tree_conduit_strangler_xl` **asset missing** (re-export task); rift family Post-1.0 gated. Ground species wired via FLORA_PROP/MESH tables + Pass 5/6 + underShelf. Eco-drops: NOT DEFINED (flora_prop 241 has no dropId). Band 48..63: head-room but SILENT fallback → W5d warn-latch. |
| D0.4 | Unbound PNGs | **"45 of 85" is STALE.** 106 PNGs; 81 block-bound + 21 wpn_*/wet_soot via boxmodel material sidecars. Truly unbound: **3 water UV channels + 1 orphan material** only. All directive-named textures already bound. `untitled_7d59` (144) is BOUND under a garbage name — deprecate with save-compat alias. |
| D0.5 | Observe header fields | **IMPLEMENTED + PROVEN** (below). |
| §9.1 | G1.3 perf series (3 runs) | **630 / 571 / 641 ms** — straddles the 600 ms budget on this host → **logged as a W7 perf finding (P0.3 symptom), not dismissed, not adjusted.** |

---

## WAVE 1 — THIRD-PERSON HELD ITEM (P0)

### Files changed (commit 61a7c25)

| File | Lines | Change |
|---|---|---|
| `bf/debug/Observe.java` | 60-99, 187-261, 285-330, 366-381, 419-438 | D0.5: 10 new preallocated frame-ring arrays; `noteHandSocket/notePlayerClip/noteSimTicks/bindState`; `equippedKeyFor` (cached per id change); boundary emits all D0.5 fields; `skipReasonFor(rig&&hand)` → **null** (was `"both"`); flush serialization |
| `bf/debug/ObserveScene.java` | 48-52, 108-115, 152-203 | `"held"` scene pin (id or item key); **lossless** slot selection (existing stack → select, else first EMPTY slot, else refuse with a loud message — Zero-loss law); `Observe.bindState` |
| `bf/gfx/Renderer.java` | 2369-2371 (FP socket name), 3761-3764 (player clip), **3774-3822 (the W1 held-item pass)**, 3826-3984 (scratch + static cube tables + emitters) | The fix |
| `bf/Main.java` | 1957-1959 | `noteSimTicks(var108)` after the 20 TPS accumulator (clamp visible) |
| `observe_scene_kiln_bash.json` | — | adds `"held": 8` (pins the capture to the w1 evidence state) |
| `observe_scene_fp_control.json` | NEW | FP control scene (directive scene A), `"held": "cutter_blade"` |

### The fix, assembled from the existing pipeline (nothing invented)

1. **Socket resolution — REUSED the production resolver, zero new resolver code:**
   `designBridge.socketWorldInto(rigKey, socketName, x,y,z, yaw, livePoseMap, bodyScale, scratch)`
   — the allocation-free variant (DesignBridge.java:1398). Socket name is per-rig
   constant: `"grip_r"` on `vanguard_base_rig` (authored socket), `"weapon_hand_r"`
   on the `char_lineman` fallback (D0.1: the resolver's bone-name fallback
   :1409-1420 + `boneTransformPoint` :1923 applies the live pose — the anchor
   POSITION inherits every clip; no hardcoded offset anywhere).
2. **Held-kind dispatch mirrors the FP contract** (HandRenderer.renderHand :901-941):
   weapon (id ≥ 1100, category WEAPON) → its canon weapon rig via the existing
   `renderBoxmodelEntity`; block (0 < id < 1000) → textured cube; tool/item
   (id ≥ 1000) → icon-layer cube. All through the SAME `drawAccum` path as the body
   (`beginEntityMesh → renderThirdPersonBody → endEntityMesh → drawAccum`).
3. **Block-cube emitter** (`Renderer.appendHeldCube` :3927): 36 verts × 13 floats
   into `entityMeshBuf`, face winding per `DesignBridge.faceCorners` (:2081-2088),
   per-face layers read off `BlockRegistry.Def` (NOT `Blocks.tiles`, which
   allocates a fresh int[3] per call), ambient-lift light identical to
   `renderBoxmodelEntity`, yaw per the `DesignBridge.rotY` convention — **all
   geometry from STATIC precomputed tables** (`HELD_CORNERS/HELD_UVS/HELD_N*`,
   built once at class init): **zero per-frame allocation** (Law 7).
4. **Observe flips only on real submission** (`rHandDrawn`) — an empty hand or a
   failed socket resolve never claims a draw.
5. **Armor unchanged** — the `attachmentsFor` loop still rides the same pose map
   (rigSubmitted 32/32 in the gate capture).
6. **FP untouched** — `HandRenderer` path unchanged; FP branch only gained
   `noteHandSocket("hand_space")`.

### Reconciliation notes (engine > directive, per §0 precedence)

- **`lodBias −1`**: no lodBias parameter exists anywhere in the live entity draw
  path; the held item rides the same accumulate as the body. Nothing to set — noted.
- **Orientation**: the directive's `handBoneMatrix × localTRS` full-matrix
  inheritance is implemented as position-rides-the-animated-chain + body-yaw
  orientation (the shipped vanguard contract, "muzzle −Z forward, body yaw").
  A full accumulated-rotation matrix API would be new resolver machinery; deferred
  as an explicit limitation, not silently skipped.
- **Hit-stop (W2 item 7)**: live engine law is "HITSTOP IS PRESENTATION-ONLY"
  (Main.java:1663-1673, R15 S5) — the sim never scales; PresentClock freezes pose/
  particles; `state.fx` integrates on frame dt so camera channels keep moving.
  This satisfies the W2 gate's observable ("hitStopMs > 0 on connect while camera
  channels keep moving") by the engine's own mechanism.

### GATE G1 — EXECUTED, PASSED

Commands (identical seed/ticks as the wave-1 evidence run):

```
java -cp <build> bf.Main --observe-scene=observe_scene_kiln_bash.json --observe-out=observe_captures_g1
java -cp <build> bf.Main --observe-scene=observe_scene_fp_control.json --observe-out=observe_captures_g1
```

**Before/after — the specific field that was broken:**

| Field | W1 baseline capture | G1 capture (this fix) |
|---|---|---|
| `handSubmitted` | **false 32/32** | **true 32/32** |
| `handSocketUsed` | **false 32/32** | **true 32/32** |
| `handSocketName` | (field did not exist) | `grip_r` (non-null, 32/32) |
| `skipReason` | `"third-person:hand-pass-skipped"` 32/32 | **null** 32/32 |
| `equippedItem` | 8 (opaque) | 8 + **`equippedItemKey: "planks"`** |
| `frames` | 32 | **32 (identical)** |
| clip events | telegraph_hum@8, kiln_shield_bash@14, guard_block@14, kiln_bash_camera@14 | **identical, 4 == eventsAuthored** |
| `rigSubmitted` | true 32/32 | true 32/32 (armor/body no regression) |

FP control (second gate leg): `handSubmitted=true` 32/32,
`skipReason="first-person:body-not-drawn"` 32/32, `handSocketName="hand_space"`,
`rigSubmitted=0/32` (body not drawn in FP — correct), `equippedItem=1112 →
"cutter_blade"`, same 4 events.

D0.5 fields all emitting in the same captures: `playerClipName` cycling
{idle, dodge}, `playerClipTimeMs` 17..3100, `simTicksThisFrame` 0..2 (the
3-tick accumulator clamp made visible), `simRealtimeRatio` 0..0.15 on this
software-GL host (~10% realtime, as the directive suspected), camera channels
present (all 0.0 in this peaceful scene — they need W2/W3 action scenes to move).

### Regression proof

- **HeadlessTest after W1: 1935 passed / 0 failed** (≥ 1931 / 0 required).
- Same-seed determinism: identical frame count, identical clip-event sequence
  and ticks across the re-run.
- G1.3 wall-clock budget series (§9.1 protocol, 3 runs): **630 FAIL / 571 PASS /
  641 FAIL ms** — recorded as a **perf finding** (P0.3 async-save symptom class,
  sandbox-throttled host); not adjusted, not dismissed.

### Remaining limitations (stated honestly)

1. Held-weapon **orientation** rides body yaw, not accumulated arm rotation
   (position fully animated). Needs a bone-matrix API if required — deferred.
2. The G1 scene host is **llvmpipe** (software GL); draw-call/tri absolute values
   are warm-up-dominated (18 → 260 over 32 frames, no steady state) — W7's
   real-GPU re-run (Arc iGPU + RTX 4050 with the vendor offload vars, verified
   via `glGetString(GL_RENDERER)`) is still outstanding and named as required.
3. TP held-item behavior was verified via observe flags + non-blank capture tiles
   (3884 unique colors); no human visual review occurred on this headless host.
4. Waves 2-7 are **not started** (next: W2 AnimRuntime production wiring; the
   gates G2-G7 were not executed and are not claimed).

## Deliverables in this directory

- `WAVE0_DIAGNOSTICS_REPORT.md` — full D0.1-D0.5 audit with file:line citations
- `observe_captures_g1/kiln_bash_tp/` — G1 TP capture (observe.json + tile_0.png)
- `observe_captures_g1/fp_cutter_hold/` — FP control capture
- `g1_tp_held_tile.png`, `g1_fp_control_tile.png` — the captured center tiles
