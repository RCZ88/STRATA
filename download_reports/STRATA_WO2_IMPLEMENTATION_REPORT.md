# STRATA — WO2 IMPLEMENTATION REPORT (GAMEPLAY & FEEL: the G-C1 bridge, the pins, the feedback stack, the head-mapped assets)

**Agent:** STRATA-ENGINE (`src/main/java/bf/**` + `src/main/resources/**`). Host: Linux sandbox, JDK 21.0.13, Xvfb + llvmpipe (LLVM 19.1.7).
**Rule of proof:** every fix ships with a measured capture or a pinned battery check. A claim without evidence is not a fix.
**Also delivered this session — the missing W2 artifact:** `STRATA_W2_LATEST_STATE.zip` (36.5 MB, 1500 files, sha256 `09fbe6d2…`, 15-chunk round-trip byte-identical, all parts git-committed so the recycle can never prune them again) + this wave's release below.

---

## 0. Executive summary

The WORK ORDER's iron law was honored: **§2 measured before anything was tuned**. The baseline capture re-confirmed every §0 evidence item with rows, not adjectives. Then, in §13 order: the SEAM-W contract was ACK'd (ledger message 0003), the **canon heads entered the melee FSM** (the biggest gameplay gap — a held cutter_blade now plays a real 450 ms startup/active/recovery swing through the state machine instead of an instant raycast), the **i-frame drift was pinned to the canon ms-exact window**, the **player-action camera channel went from measured-zero to measured-live**, and the **designed SFX bank** replaced generic aliases — all with before/after captures and 21 new battery pins.

Full battery: **1973/1, 1974/0, 1974/0** (the single fail is the known G1.3 host straddle — R9 PERF FINDING, budget never touched; the W2 series straddled identically at 1944/1, 1945/0).

## 1. The shared ledger (step 0 — installed, not improvised)

`ledger/` now exists exactly as ordered: `ledger.json` (gates + rulings), `contracts/SEAM-A.json` (FROZEN, implemented), `contracts/SEAM-W.json` (FROZEN, both sides ACK'd in one body — the SEAM-5 precedent; DESIGNBRIDGE's head-mapped delivery is taken as the counterparty ACK), `contracts/CLIP-ALIAS.json` (FROZEN), `messages/0001..0007` (EVIDENCE, DONE, ACK, BLOCKED, LEASE_RELEASE, DONE, DONE — append-only), `evidence/STRATA-ENGINE/<gate>/` (GATE_REPORTs + raw observe.json captures). Standing rulings R1-R10 enforced throughout; no third dispatcher was created (mob lane `BoxmodelMob.fireClipCosmeticEvents` untouched, player lane `AnimRuntime.Player` untouched, gameplay listener still NULL — damage authority stays with InputController/MobManager/DangerVolume).

## 2. §2 baseline — measured before any feel constant moved

`evidence/STRATA-ENGINE/WO2-S2-baseline/baseline_metrics.txt` (E1..E10): the ease ingestion report (`in_out=204, out=64, in=6, in_back=19, out_back=8`, **0 latched-unknown** — the §13-1 linear fallback is closed by measurement), 0 canon-head families in attacks.json, the i-frame rows `5,3,1,0` (front-loaded, tail ~350 ms), `cameraTrauma 0.0 × 62 frames` on dodge, the 57.8× kit-buffer finding (BLOCKED — message 0004), the honest sway/drop zeros, the parser-measured head-rig blade geometry (with the recorded correction: the raw-JSON estimate missed bone-pivot composition; the parser is authoritative — rim 0.1125 m / pinner 0.275 m / clamp 0.469 m forward), and the var20 straddle (R9).

## 3. G-C1 — the canon-head ↔ FSM bridge (SEAM-W, both sides)

**Side 1 — heads into the FSM.** Three new families in `attacks.json` with the canon W2.2 windows: CUTTER_HEAD 0-171-270-450 ms (cancel 315, SPHERE arc), PIKE_HEAD 0-209-330-550 (cancel 385, CAPSULE thrust), MAUL_HEAD 0-285-450-750 (cancel 525, BOX arc, **poiseScale 2.0**), each with a CHARGED companion (maul charged carries the CIRCLE ground splash and rides the v6 `smash` clip). `sweepFromHeldRig: true` on every head def: at each active-window open, the runtime **measures the exported held-rig document** (`DesignBridge.bladeExtentInto` — the parsed cuboids, never a replica) and latches one loud report per (weapon, rig): measured blade vs authored family reach. The **code contains no reach constant**; `referenceReach` anchors to the item stats (pinned p10 arc_pike 4.2 m untouched) so `reachScale` pins 1.0 and the canon geometry lands exactly.

**Side 2 — FSM weapons get held-rig draw.** `WeaponLoadout.familyWeaponModel`: all 7 family roster weapons × mk1..3 map their on-disk boxmodel documents; `renderThirdPersonBody` draws them through the same `boneMatrixInto` lane as canon heads — never a floating cube. The mk is pinned to 1 for BOTH heads and family weapons this wave (the TP lane has no inventory sightline — recorded in the contract, not papered over).

**Both sides — the TP clip.** `tpClipFor` now prefers the live def's `anim.clip`, so a cutter swing plays `attack_cutter_light`, a pike `attack_pike_thrust`, a maul `attack_maul_heavy` — each head has its own swing on the body.

**Gate (capture `tp_head_fsm_attack`):** `playerAction 'light_attack' at tick 2 -> light(cutter_head_light)`; TP body in `attack_cutter_light` ×5 frames with `heldOrientationSource="bone_matrix"`, `handSubmitted=true`; the held tip traces an **arc** (three sample points in the GATE_REPORT); the latch printed the measured capsule. Regression capture `attack_connect` (family-weapon path): attack frames present, `hitStopMs 100.0` on the connect (non-crit 2-tick engine hitstop; W2's 150 was a crit 3-tick — both engine values, R10), frame-crash 0.

**Data-blocked (recorded, not faked):** the pike's +25% ARC conductivity rider needs an item-stat field the producer has not shipped — a code-side constant would violate the no-hardcode rule. Noted in the contract and message 0007.

## 4. §3 — the i-frame pin (350 ms drift → ms-exact canon)

`Player.dodge` no longer front-loads 6 whole ticks from t=0. The gate is `dodgeIframesActive()`: ms-exact `[100, 300)` on a sim-domain dodge age, mirroring into the legacy `iframes` field so observe captures and the damage gate agree. **Capture before/after (same seed, same dodgeTicks series 7,5,3,1):** `playerIframes 5,3,1,0 → 0,1,1,0` — the 0-100 ms windup is now vulnerable (commitment is real, per canon) and the tail ends at exactly 300 ms. Five battery pins rewritten to the canon gate (the old pins asserted the pre-canon tick behavior — a documented RECONCILE, not a silent test edit).

## 5. §4 — the feedback stack (the channel that was ≈0)

The CombatFx channels existed since R18 W4 but no player ACTION drove them (parry and hurt excepted). Wired at **executor hooks** (Main-bound; Player/PlayerActions never touch GameState):
- **dodge/roll/backstep**: `Player.onDodge(backstep)` fired from `PlayerActions.tryDodge` — +0.10/+0.14 trauma, +7.0° FOV. Capture: `cameraTrauma 0.14, cameraFovDeg 7.0` on the dodge frame, decaying `exp(-dt×9)` — baseline was 0.000 ×62.
- **poise break**: the `onPoiseBreak` hook now lands the full moment (+0.62 trauma, −9.0° FOV suck-punch, 150 ms hitstop) on top of the existing stun channel.
- **jump**: `Player.onJump` → +0.05 trauma.
- **parry / land**: pre-existing R18 W4 wiring cited unchanged (+0.25/+4.0/150 ms deflect moment; land spring + heavy-fall trauma).
RECONCILE (engine-wins): the W3.3 "Kick m" column has no live channel in CombatFx — no channel was invented.

## 6. §5 — the designed SFX bank (DESIGNBRIDGE delivery 20261219)

All six bank recipes (`sfx.json` defs: voice/wave/freq/freq2/dur/gain/attack/decay/noise) authored as **real synth cases** — the engine audio stays procedural (zero sample payload; the delivered WAVs are the verification reference): `swing_slash` (saw 900→300 + noise), `thrust_whoosh` (noise 700→200), `maul_thud` (tri 90→35), `parry_clang` (the designed rising 1800→2400 ring, replaced in place), `shot_crack` (saw 1600→240 exp + crack), `dodge_whoosh` (soft noise 500→150). CueBank repointed — the rig's cue names stay the same, the sound upgrades. Three rig voices that previously fell to the blip class (`clang`, `thud`, `crack` — they never had kinds) now resolve, and the five NEW v6 voices (item_blip, jump_push, land_thump, smash_boom, swim_stroke) are mapped so the **r18/w2 zero-blip parity law holds**.

## 7. The head-mapped character (your upload, ingested whole)

`vanguard_base_rig` v6 replaces v5: **24 clips** (was 14 — adds jump/fall/land/backstep/guard/climb/swim/use_item/smash/parry_riposte), **14 bones** (the `pack`), **9 sockets** (impact_ground/core/foot_l/foot_r — land dust, footstep anchoring), **14 fx recipes**. Superset verified — every W1 clip still present by name, and exact-name-first resolution means the states that previously aliased onto dodge/parry now play their real clips. The materials sidecar shipped with the stem **registered** in `MANIFEST_STEMS` — a sidecar without a stem never binds, the exact silent-mispaint class from §0. All 6 `vanguard_*.png` baked into the atlas (34→40 stems). Honest notes: the delivered sidecar binds only 2 of 6 textures (visor, brass) — the rows for `#22252A #2F3338 #32E6FF #FFB830` are the counterparty's follow-up; the 7 studio-skipped VFX docs recorded in message 0007.

## 8. Blocked / deferred (explicit, with unblock conditions — message 0004)

- **Kit buffer (Order 1 §3, the 57.8× finding)** — needs a dedicated renderer wave (per-chunk static kit meshes); executing it inside this wave would stack two untestable renderer changes. Unblock: a Renderer-lease wave; acceptance = KitBudgetProbe headroom + observable SEAM-3 sway.
- **§7 eco-drops** — BLOCKED on the producer's `flora_drops.json`/`flora_niche.json` (SEAM-4). Rule 3 forbids authoring the counterparty's half.
- **§8/§9/§10/§11** — follow-up wave per the §13 order, now unblocked by the feedback gates.
- **var20** — G1.3 straddles on this host (680/700 ms vs 600); R9: PERF FINDING, budget untouched, routed to P0.3.

## 9. Files changed

Engine: `AttackDefs.java` (+sweepFromHeldRig), `InputController.java` (executor-hook comment, capsule measurement + latch), `Renderer.java` (tpClipFor def-clip rule; family-weapon held draw), `WeaponLoadout.java` (familyWeaponModel), `DesignBridge.java` (bladeExtentInto + MANIFEST_STEMS), `Player.java` (ms-exact i-frames, onJump/onDodge hooks), `PlayerActions.java` (dodge executor hook), `Main.java` (poise-break/jump/dodge channel bindings), `Synth.java` (6 bank cases), `CueBank.java` (repoint + 5 new voices), `HeadlessTest.java` (wo2Checks battery + 7 pin updates), `R15Checks.java` (family-count pins).
Resources: `attacks.json` (3 families + 6 defs), `vanguard_base_rig.json` (v6), `boxmodels/materials/vanguard_base_rig.json`, `textures/vanguard_*.png` ×6, `textures/materials.txt`.
Ledger: `ledger/**` + `evidence/STRATA-ENGINE/**`. Specs: `observe_scene_tp_head_fsm_attack.json` + `observe_captures_wo2/**`.

## 10. How to verify in 60 seconds

1. `java -cp build/classes:src/main/resources:<jars> bf.debug.HeadlessTest` → expect ~1974 passed (G1.3 may straddle on llvpipe).
2. `rg "wo2/" <log>` → the 21 wave pins.
3. `sh scripts/run_gl.sh --observe-scene=observe_scene_tp_head_fsm_attack.json --observe-out=/tmp/x` → the latch line + `light(cutter_head_light)` + the TP attack clip.
4. Hold cutter_blade, press/hold LMB: light swing = the 450 ms canon window (startup commitment, then the hit); the maul's charged smash shakes the camera on the slam.
