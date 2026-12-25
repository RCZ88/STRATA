# W4 — ANIM / VFX / SFX CHAIN AUDIT (keyframe -> pixels)
Agent: A5 ANIM-FX. Campaign: R28 "OPERATION VERIFY & COMPLETE". Date: 2026-12-23.
Method: STATIC ONLY — read-only walk of src/main/java + src/main/resources on the
baseline.lock tree (HEAD 03d5a93 + 659 uncommitted). No game runs, no battery
runs, no file writes outside this report. Prior live-boot evidence is cross-cited
from the R27 four-gate audit (evidence/audit/F_anim_fx_sfx.txt, 2026-12-21, runs
on llvmpipe) — marked [F-audit] where used. Line numbers are current-tree.

Corpus snapshot (python3 JSON walk, 268 boxmodel docs, 0 parse failures):
4057 keys / 61 ease-bearing clips / 551 ease keys / 483 events in 165 evented
clips (fx 141, sfx 137, camera 55, telegraph 36, footstep 35, hit 32, message 23,
window 22, projectile 2). NOTE: this repo has NO `_cues.json` — clip schedules
are EMBEDDED in each boxmodel JSON under `animations.<clip>.events`.

--------------------------------------------------------------------------------
## CHAIN 1 — ANIMATION: clip keyframe -> pixels (PLAYER third-person lane)
Verdict: **INTACT** (every hop cited; caveats are stale-doc + validator-flagged
dropped tracks, none in the dispatch path).

1. CLIP SOURCE. boxmodels/*.json, e.g. `vanguard_base_rig.json`
   `animations.attack_cutter_light` (keys w/ `t`,`rot`,`pos`,`ease`;
   3 events: sfx slash t=.14, hit cut_light t=.16, fx trail t=.16).
   Loader: DesignBridge.java:423-427 (dir `boxmodels/`), :531-536 (classpath
   `/boxmodels/<key>.json`), :557-577 (`_manifest.txt`, 268 keys).
2. PARSE + EASE VALIDATION. DesignBridge.java:1193-1200 (animations object),
   :1216-1236 — per-key `ease` string hoisted, `AnimEases.of(token)==null` =>
   LOUD LATCH (not silent):
   ```java
   if (this.easeWarnLatch.add(var29 + ":" + var41 + ":" + r15ease)) {
      System.err.println("[designbridge] clip '" + var29 + "' bone '" + var41
         + "': unknown ease token '" + r15ease + "' - linear fallback LATCHED ...");
   ```
   :1264-1275 (rot/pos/t), :1278-1318 (Track arrays incl. `String[] ease`
   per-key — DesignBridge.java:2577 "applies to the segment AFTER this key"),
   :1325-1357 (events parsed, canon-validated :1329-1332, sorted by t :1357).
3. SELECTION. Renderer.java:5458-5462 `playerClipFor` -> :4739-4756
   `tpResolveClip` (exact -> `TP_CLIP_ALIASES` :4710-4720 ->
   null + ONE-TIME warn :4750-4753); state->clip map `tpClipFor` :4771-4824
   (LIGHT_ATTACK etc. return the FSM def's `animClip` :4782-4785).
   Camera-independent (fires in FP too — AnimRuntime lane runs both modes).
4. SIM-LANE ADVANCE (20 TPS, ms). Main.java:2210-2218 inside the fixed tick:
   `playerAnim.play(varAnimClip, varAnimRate); playerAnim.advanceSim(50.0);`
   AnimRuntime.java:132-159 — gameplay-lane cursor sweep:
   ```java
   while (this.simCursor < var2.events.size() && var2.events.get(this.simCursor).t * 1000.0 <= this.simTimeMs) {
      DesignBridge.ClipEvent var4 = var2.events.get(this.simCursor++);
   ```
   (:143-144 — fires and advances in one expression; loop re-crosses at any
   fps still fire each event exactly once, in order.)
5. PRESENTATION ADVANCE (per frame). Main.java:2349-2351
   `playerAnim.advancePres(bf.gfx.PresentClock.poseDt());`
   AnimRuntime.java:163-195: `presTimeSec += dt * rate` :168; cosmetic sweep
   `while (this.presCursor < ...events.get(this.presCursor).t <= this.presTimeSec)` :180;
   FeelProbe pose site :171-174 (build-only).
6. SAMPLING / EASE EVAL. AnimRuntime.Player.pose() :202-210 ->
   DesignBridge.evalClip :1447-1490: segment lookup :1461-1463, alpha
   :1473-1476, PER-SEGMENT EASE :1478-1479:
   ```java
   String r15e = var5.ease != null && var8 < var5.ease.length ? var5.ease[var8] : null;
   float var11e = r15e != null ? AnimEases.apply(r15e, var11) : var11;
   ```
   then rot lerp + pos lerp x0.0625 :1481-1484; loop `positiveMod` :1448,
   one-shot clamp. TP body mirrors this in Renderer.thirdPersonPose
   :4829-4952 (clipTime reset on change :4836-4839; dt = PresentClock.poseDt()
   :4843; evalClip :4850-4852; exp(-dt*12) per-bone smoothing :4854-4870;
   procedural feel layer folded as clip+proc sums :4872-4940).
   MOB lane: BoxmodelMob.pose :169-235 (evalClip :200, same exp smoothing
   :206-217, livePose sums :222-232); Valkor has its own pose()
   (Valkor.java:299-346, + additive phase2_overdrive overlay :328-346).
7. BONE TRANSFORM ACCUMULATION (FK, per corner — there is NO bone-matrix
   SSBO; transforms are CPU-composed per vertex). DesignBridge.java:2327-2351
   `boneTransformPoint`: chain walk child->parent (depth cap 8) :2331-2337,
   per-bone `rotXyz` around pivot + pos add :2339-2347; normals via
   `boneNormal` :2353-2371. Full-chain matrix variant for held items:
   `boneMatrixInto` :1679+ (DesignBridge.java:1652-1662 contract: rotation =
   the same chain walk, translation = socketWorldInto, verbatim).
8. GEOMETRY ASSEMBLY. Renderer.renderBoxmodelEntity :5374-5417 ->
   DesignBridge.appendModel :2052-2090 -> appendFace :2204-2312:
   per-corner `boneTransform` :2265-2267, yaw `rotYAroundPivot` :2275-2277,
   matrix mode (held) :2244-2252/:2269-2273, 13-float vertex writes
   :2304-2309 (pos3/uv2+layer/norm3/sky/blk/wear/emissive).
9. SUBMIT TO VBO. Mob batch: MobRenderer.buildEntityMeshes :77-163
   (`beginEntityMesh` :78; per-mob `pose(bf.gfx.PresentClock.poseDt())`
   :102,:106,:110,...,:153; `endEntityMesh` :161). Player TP batch:
   Renderer.java:3141-3149 (begin -> renderThirdPersonBody -> end -> draw).
   Upload: Renderer.endEntityMesh :5541-5545 -> uploadAccum(false,...)
   :4250-4279 — entityVao/entityVbo gen :4263-4267, `VertexFormat.
   applyChunkLayout()` :4274, `GL45C.glBufferData(34962, var2, 35040)` :4275.
10. DRAW CALL -> PIXELS. Renderer.drawAccum :5576-5615: chunkShader bind
    :5578, atlas textures :5579-5582, `uVP` :5589, `glDrawArrays(4, 0, var2)`
    :5608. Main render invocation: Main.java:2355-2371. FP viewmodel submits
    through HandRenderer.flush :1124-1132 -> `renderer.drawDynamicChunkMesh`.
11. HELD WEAPON (TP). Renderer.java:5017-5106: `socketWorldInto` (grip_r)
    :5022-5023, `boneMatrixInto` :5035-5036 (FULL accumulated arm-chain
    transform), `renderBoxmodelEntityMatrix` :5430-5450 ->
    `appendModelMatrix` (DesignBridge.java:2097-2122); orientation telemetry
    `noteHeldOrientation("bone_matrix"|"body_yaw")` :5085; transformed-tip
    ray `noteHeldTip` :5090-5101.

MOB-lane chain (parallel): BoxmodelMob.pose is called from
MobRenderer.buildEntityMeshes with `PresentClock.poseDt()` (MobRenderer.java:102
et al.) -> same appendModel/upload/draw path. [F-audit F4 live capture]:
heldOrientationSource="bone_matrix" every frame, heldTip traced a >1.2-block arc.

--------------------------------------------------------------------------------
## CHAIN 2 — FX: clip "fx" event -> particle draw
Verdict: **BROKEN HOP x2** (event dispatch is fine; the SINK degrades on the
player lane and is DEAD on the mob lane; spawn->draw downstream is intact).

1. AUTHORED. e.g. vanguard `attack_cutter_light` fx event
   `{t:.16, type:fx, name:trail, bone:hand_r, socket:grip_r, params:{fx:cutter_trail}}`;
   model fx bank `vanguard_base_rig.json.fx.cutter_trail =
   {kind:"trail", color:"#eae6df", color2:"#32e6ff", count:5, life:0.22}`.
   141 fx events across 28 models (25 on the player rig, 116 on mob/NPC rigs).
2. PARSED. Events: DesignBridge.java:1325-1357. Model fx recipe bank:
   :1391-1409 into `Model.fx` (field :2565-2566) — "the CONSUMERS live in
   AnimRuntime/particles" per the comment. **GREP RESULT: no consumer exists**
   (`\.fx\.get\(` over src/main/java => 0 hits).
3. DISPATCH (player). AnimRuntime.advancePres :180-193 ->
   DefaultSink.onClipEvent case "fx" :456-462:
   ```java
   String var13 = var0.paramS("fx", var0.name);   // :457 — fetched...
   ... this.particles.burst(this.world, ..., 39,
        Math.max(4, (int)var0.paramD("count", 10.0)));  // :459 — var13 UNUSED
   ```
   **BROKEN HOP (player lane): AnimRuntime.java:457-459** — the recipe name
   (`cutter_trail`), the event's `bone`, and its `socket` anchor are ALL
   discarded; every fx event degrades to a generic burst of block-39-colored
   particles at the entity center +1.0 m. The authored trail/spark/ring/flash/
   smoke/muzzle recipes (14 on vanguard) never render.
4. DISPATCH (mob). **BROKEN HOP (mob lane): BoxmodelMob.java:160-165** —
   `fireClipCosmeticEvents` advances the cursor over ALL events (exactly-once
   bookkeeping holds) but only acts on two types:
   ```java
   if ("sfx".equals(e.type)) { this.queueCue(...); }
   else if ("camera".equals(e.type)) { ... this.pendingTrauma = ...; }
   ```
   There is no `"fx"` branch: 116/141 corpus fx events spawn NOTHING.
5. DISPATCH (Valkor). Valkor extends Mob (not BoxmodelMob) and its pose()
   (Valkor.java:299-346) never reads `clip.events` at all — its authored
   fx `impact_dust` / sfx `slam_impact` / telegraph events are inert
   (slam FX come from bespoke code: Main.java:2309-2313 shockwave trigger).
6. SPAWN. Particles.burst :72-92 (color via tileColor :42-70; live list cap
   2048 :75; v2 lane `spawnNature` :253-270 — NatureFx emitters use it).
7. UPDATE (real dt, continues through hitstop). Main.java:2256:
   `renderer.particles.update(world, (float)var104);` (+ comment :2257-2262
   "particles run on REAL time through the presentation-only hitstop ... only
   POSE holds"). NatureFx.tick real dt :2273.
8. DRAW. Renderer.java:3154-3160 (particleShader bind, uVP/uRes/uCamPos) ->
   Particles.render :217-243: fill buf :222-227, `glBufferSubData` :232,
   `glDrawArrays(0, 0, this.count)` :236 (GL_POINTS) + countDraw :237.
   [F-audit F6: 28 emitters live at showcase boot; chop impact wired to input.]

--------------------------------------------------------------------------------
## CHAIN 3 — SFX: clip "sfx" event -> audio voice
Verdict: **INTACT** for player + BoxmodelMob lanes (Valkor's clip-sfx events are
inert — boss audio is bespoke; noted as the one exception).

1. AUTHORED. e.g. vanguard `dodge` sfx `{t:.02, name:whoosh, params:{sfx:dodge_whoosh}}`;
   137 sfx events corpus-wide, 29 distinct cue names.
2. DISPATCH (player). AnimRuntime.advancePres :180-193 -> DefaultSink case
   "sfx" :442-448: `this.state.audio.play(this.world, var11, var5, var7, var9, 1.0F);`
   (:445; cue = `paramS("sfx", name)` :443; anchor = entity pos +1.0).
3. DISPATCH (mob). BoxmodelMob.java:160-161 `queueCue(e.paramS("sfx", e.name), 1.0F)`
   -> Mob.pendingCue mailbox (Mob.java:67-75) -> **drained on the 20 TPS sim
   tick** by MobManager.java:624-638: `var4.audio.play(var1, cue, var7.x,
   var7.y + 1.5, var7.z, var7.pendingCueGain);` (:631) — bounded latency, no
   render-thread audio calls. Camera trauma drained :634-638.
4. BUS. AudioBus.play :137-177: cue-kind variant resolution through the
   registered table :145-154 (`CueBank.registerAll(state.audio)` — Main.java:724),
   occlusion probe :156, pitch/gain :158-167, voice-window telemetry :174
   (r20CountVoice :111-125 -> SfxV2 counters), `this.backend.play(...)` :175.
5. BACKEND. Main.java:725-728 `audioOut = new OpenAlBackend(); if
   (audioOut.init()) state.audio.setBackend(audioOut);`
   OpenAlBackend.play :144-192: `bufferFor` :160 -> **Synth.render(cue)**
   :115-142 (`short[] var3 = Synth.render(var1);` :123 -> alBufferData 22050 Hz
   :129, cached per name), round-robin one-shot source :172-173,
   distance attenuation :180-185, `AL10.alSourcePlay` :186.
6. SYNTH. Synth.render :32-63 — v2 recipe table FIRST (:60-63,
   `SfxV2.ensureLoaded(); SfxV2.Recipe r20r = SfxV2.recipe(var0);` — bank
   loaded from classpath `/sfx/strata_nature_sfx_v2.sfx.json`, SfxV2.java:99),
   else the v1 case switch (~150 cases incl. the 25 rig cues :364, the six
   designed WO2 voices, and "slam_impact" :358).
7. CUE RESOLUTION (offline-safe). CueBank.java:36-158: every playable name ->
   real synth case, aliases overwrite-registered (WO2 block :127-157);
   R18 parity battery enforces ZERO blip fallbacks (R18Checks.java:225-243
   scans all rig cues against the table; [F-audit F7: 29/29 corpus cue names
   PRESENT]).
8. PRE-RENDER AT BOOT. Main.java:730-737 warms 9 cues through Synth.render.

--------------------------------------------------------------------------------
## SUB-AUDIT 4 — EASING
Token -> function map: **AnimEases.java** — enum curves :9-118 (LINEAR..
BOUNCE + W1 SMOOTH smoothstep :94-100); canonical aliases :138-157
(`ease_in->IN_CUBIC`, `ease_out->OUT_CUBIC`, `ease_in_out->IN_OUT_CUBIC`,
`back_in/out/in_out`, `elastic_in/out`) + legacy SHORT forms
(`in`,`out`,`in_out`,`in_back`,`out_back`,`in_out_back`,`in_elastic`,
`out_elastic` -> identical constants :148-156); ONE resolution table built at
class init :162-171 (RESOLVED = enum names lowercased + aliases; zero hot-path
alloc); case-insensitive ASCII fallback :187-193.

Unknown token behavior: **NOT silent — linear fallback with a LATCHED warn**.
Hot path: AnimEases.apply :173-176 `AnimEases var2 = of(var0); return
var2 == null ? var1 : var2.apply(var1);` (safe linear). Parser:
DesignBridge.java:1216-1236 — one loud warn per (clip, bone, token)
(:1226-1231), token nulled, counted in the boot-time INGESTION REPORT
(:604-605 `"WO2 ease ingestion (strata.ease/1): resolved keys per token {...};
latched-unknown (clip:bone:token) count N"`).

Static audit of ALL clip sources (268 boxmodel docs; templates/test_fixtures/
design/probe carry no clips):

| token        | keys | resolves to      | status  |
|--------------|------|------------------|---------|
| in_out       | 360  | IN_OUT_CUBIC     | OK      |
| out          | 134  | OUT_CUBIC        | OK      |
| in           | 22   | IN_CUBIC         | OK      |
| in_back      | 19   | IN_BACK          | OK      |
| out_back     | 14   | OUT_BACK         | OK      |
| smooth       | 2    | SMOOTH (3t^2-2t^3) | OK    |
| **TOTAL**    | **551** |                |         |
| **UNKNOWN**  | **0** | (linear + latch) | **0 lines on clean boot** |

Mixed-case tokens: 0. Legacy-alias drift: none. [F-audit F2 live-boot proof,
prior tree]: boot line read `resolved keys per token {in_out=351, out=134,
in=22, out_back=13, in_back=18}; latched-unknown count 0` and
`grep -c "unknown ease"` over the 226-line clean-boot log => 0. The corpus has
since grown +13 keys (R28 clips; smooth x2 new) — still zero unknowns.
STALE DOC (no behavior impact): AnimEases.java:128-129 still cites the old
"538 measured keys: in_out 351 / in_back 18 / out_back 13".
Battery pins: R15Checks.java:451-509 (12 canonical tokens resolve; alias ==
canonical; latch fires ONCE with the exact clip:bone:token triple :503-504;
no re-latch on reparse :506-507; hot path linear :508-509); HeadlessTest.java
:709-719 ("w2: ease 'in'/'out'/'in_out' resolve to real curves").

**UNKNOWN-EASE COUNT (static, current tree): 0 / 551. Target met.**

--------------------------------------------------------------------------------
## SUB-AUDIT 5 — EXACTLY-ONCE EVENT CONTRACT
Mechanism (AnimRuntime.Player): **deterministic action id + two monotonic
cursors over a t-sorted schedule (half-open sweep: fire-and-advance in one
expression)**.
- Arm: AnimRuntime.java:108-117 — `this.seq++; this.actionId =
  (long)this.ownerKey.hashCode() * 1000003L + this.seq;` cursors reset to 0,
  clocks to 0. Every restart/blend re-arm mints a fresh id => no cross-action
  double fires.
- Idempotent play: :88-100 — same clip keeps cursors; a FINISHED non-loop clip
  re-arms (`play()` re-arms :93-95).
- Sweeps: sim `...events.get(this.simCursor).t * 1000.0 <= this.simTimeMs`
  :143-144; pres `...events.get(this.presCursor).t <= this.presTimeSec`
  :180-181. Both lanes record Observe (:150-152/:186-188) but DISPATCH only
  their half (gameplay :154-156, cosmetic :190-192; `isGameplayEvent` :47-49).
- Cancelled clip drop: `stop()` :119-124 sets both cursors to
  `Integer.MAX_VALUE` — "the remaining events of this action instance NEVER
  fire". FSM cancels route through `endOwnedAttack("dodge-cancel"/"roll-cancel"/
  "air-dash-cancel"/"water-lunge-cancel"/"guard-cancel")` (PlayerActions.java
  :352,:364,:392,:415,:461,:478) — the next `play()` mints a new id; the old
  action's tail events die with it.
- Loop wrap re-arm: **mob lane yes** — BoxmodelMob.java:142-149:
  ```java
  tEff = this.clipTime % clip.duration;
  if (tEff < this.eventLastLoopT) { this.eventCursor = 0; }
  ```
  **player lane no** — the pres cursor is monotonic per action instance, so a
  LOOPING player clip fires its events on the first pass only (per-loop re-arm
  absent). Invisible live: the player's clip-footstep audio is suppressed
  (DefaultSink `suppressFootstepAudio=true` from Main.java:1767-1768; Main's
  stepAccum owns footsteps procedurally), but any looping player clip that
  authors sfx/fx goes silent after one pass — defect candidate #3.
- WINDOW_CLOSE: no such canon type exists — `CANON_EVENT_TYPES` =
  {hit, window, telegraph, fx, sfx, camera, footstep, projectile, message}
  (AnimRuntime.java:44-45); the 22 corpus `window` events author i-frame opens
  with a `dur` param (e.g. dodge `window/iframes dur:.2`), consumed by nobody on
  the player lane (DefaultSink.gameplay is deliberately NULL — Main.java:1762-1766).

Battery pins (names as they appear in the log):
- R15Checks.java:425 "r15: EXACTLY-ONCE dispatch at 144 fps + 20 TPS (5/5)";
  :427 "no duplicate events under blending"; :439 "refire after restart fires
  each event exactly once (15 fps)"; :450 "stop mid-clip kills the remaining
  events" (= the early-cancel pin).
- HeadlessTest.java:675 "w2: the player dodge events fire exactly once (sim:
  window, pres: whoosh+puff)"; :690 "restart() re-fires every event exactly
  once (no duplicates under blending)".
- Playback multipliers: R16Checks.java:168 "v6 sim: timeScale clamps to the
  0.5..2.0 window" (the 0.5x/1.0x/2.0x sim-speed slider) and KingTideChecks.java
  :160-171 KT-3 "the live engine canon is ms-absolute (dash [100,300), roll
  [120,360)) - a playback multiplier cannot stretch them (they are functions of
  the state clock, not the presentation clock)".
- Hitstop interplay: HeadlessTest.java:13793-13797 (CombatClock hitstop burns
  off after 3 ticks without losing the input queue) + :526-530 (wo2/feedback
  presentation-only 0.06 camera timeScale).

**VERDICT: EXACTLY-ONCE HOLDS** (cursor+id law sound; battery-pinned at 144fps/
15fps, restart, early cancel, hitstop, 0.5..2.0x sim speed). One semantic gap:
no per-loop re-arm on the PLAYER lane (defect candidate #3, currently masked).

--------------------------------------------------------------------------------
## SUB-AUDIT 6 — HIT-STOP IS PRESENTATION-ONLY
- The freeze: Main.java:1845-1862 — hitstop ticks decay inside the sim loop
  (`state.hitstopTicks = Math.max(0, ceil(ticks*FeelSettings.hitstopScale)-1)`
  :1853-1854) and `bf.gfx.PresentClock.publish((float)var104,
  state.hitstopTicks > 0 || ...)` :1860/:1862; the sim body RUNS on every tick
  (R19 B3 fix, :1864-1874 "The sim body below now runs on EVERY tick —
  including hitstop ticks — ... Only the PRESENTATION clock freezes").
- The clock: PresentClock.java:41-47 `poseDt()` = real frame dt, **0.0** while
  hitstop (or `frameDt*cameraTimeScale` during a CameraFeedback window —
  :19-22/:34-36, presentation-only).
- POSE freezes on BOTH bodies: mobs — `pose(bf.gfx.PresentClock.poseDt())`
  (MobRenderer.java:102,:106,:110,:114,:118,:122,:126,:130,:134,:153); player —
  Renderer.java:4843 (`float var4 = PresentClock.poseDt();` in thirdPersonPose)
  and Main.java:2350 (`playerAnim.advancePres(PresentClock.poseDt())`).
  The gameplay lane keeps firing (advanceSim inside the tick, Main.java:2215).
- PARTICLES continue on REAL dt: Main.java:2256 `renderer.particles.update(world,
  (float)var104)` (var104 = real frame dt, Main.java:1803). AUDIO continues:
  the mob cue mailbox drains inside the 20 TPS tick (MobManager.java:627-631)
  and `state.audio.updateListener` runs per tick (Main.java:1949) — no hitstop
  coupling anywhere in bf/audio. CAMERA continues: `state.fx.update((float)
  Math.min(var104, 0.1))` Main.java:1831 (real dt). UI/DamageNumbers real dt
  (Main.java:2301). NATURE FX real dt (Main.java:2273).
- NO GLOBAL timeScale: `world.timeScale` only scales the day cycle
  (Main.java:1881-1886); hitstop never touches it; the only other scale is the
  presentation-only cameraTimeScale (PresentClock.java:22).
- Battery pins: KingTideChecks.java:89-98 "kt hitstop: particles + ambient FX
  tick on REAL time through the presentation hold (only POSE freezes)" (source-
  scan: requires `particles.update(world, (float)var104)` and FORBIDS the old
  `state.hitstopTicks > 0 ? 0.0F : ...` form); R15Checks.java:524-526 (poseDt
  freeze); EngineR2Checks.java:333-345 (G-A3.7 freeze==0, 0.06 slow-mo scale,
  no-hitstop full dt); HeadlessTest.java:526-530 (wo2/feedback: 150 ms *
  hitStopScale presentation-only + the 0.06 published timeScale).

**VERDICT: LAW HOLDS** — pose frozen on both bodies; particles/audio/camera/UI
continue on real dt; no global time scale; pinned by 4 battery sites.

--------------------------------------------------------------------------------
## SUB-AUDIT 7 — WEAPON PRESENTATION
- Visible in BOTH views: FP — Renderer.java:3340-3369
  (`if (var16 != null && !this.thirdPerson) { ... var16.renderHand(...) }`);
  TP — Renderer.java:3141-3149 (body batch) + :5017-5106 (held item pass);
  [F-audit F4 paired captures: handSubmitted=true every frame in BOTH modes].
- Attached via FULL accumulated bone transform (TP): `boneMatrixInto` composes
  weapon_hand_r -> hand_r -> arm_r_forearm -> arm_r_upper -> torso -> pelvis ->
  root (depth cap 8, same Euler grammar), translation = socketWorldInto
  (Renderer.java:5022-5036; DesignBridge.java:1652-1662); proven by HeadlessTest
  w2 checks :610-647 (matrix translation == socket position; matrix rotation ==
  FK chain-point math; orthonormal) and the live heldOrientationSource=
  "bone_matrix" capture. FP is swing/bob driven by contract (no rig matrix —
  Renderer.java:3377-3384 states it honestly).
- Attack pose starts at ACTION START, not contact: `tpClipFor` reads
  `var0.actions.state()` (Renderer.java:4771-4824) and thirdPersonPose resets
  `tpClipTime=0` the moment the clip changes (Renderer.java:4836-4839) — the
  body wind-up begins the instant the FSM enters LIGHT_ATTACK (ageMs 0), NOT at
  startupMs/contact. PlayerActions.tick :657-672 independently opens the
  ACTIVE window at `ageMs >= startupMs` — that is where the swing VISUAL+AUDIO
  fire, which is the correct authored split (pose from action start, swing
  feedback from active open).
- Swing audio: PlayerActions.java:665-668 `if (!this.swingFired) { ...
  var0.startSwing(); }` (Player.swing=1.0, Player.java:651-656; decays 0.12/tick
  :975) and InputController.java:1751-1754 `onActiveStart` ->
  `state.audio.play(..., var0.swingCue, ...)` — fires whether or not anything
  is in range.
- Trail follows transformed tip: **NOT IMPLEMENTED as a trail**. The authored
  trail is the fx event `params.fx=cutter_trail` (recipe kind:"trail", colors,
  count 5, life 0.22) anchored at `socket:grip_r` — the runtime drops the name
  AND the socket (AnimRuntime.java:457-459, Chain-2 broken hop), so no trail
  effect exists. What DOES follow the transform: (a) the weapon itself arcs
  through the bone matrix (live heldTip arc capture, [F-audit F4]); (b) the FP
  viewmodel bends through the swing phase (HandRenderer.java:899-903
  `var10 = sin((1-swing)*PI)`; renderWeaponRig :652-693 uses it for pitch/yaw);
  (c) the transformed tip is sampled per frame at Renderer.java:5090-5101.
- MISS PATH (whiff): there is no explicit melee whiff branch — a miss is the
  ABSENCE of the hit branch. `r15Sweep` (InputController.java:1787-1826) tests
  the data shape against every nearby mob AABB (:1819 `if
  (!bf.entity.DangerVolume.shapeHitsAabb(...)) continue;`); if nothing
  intersects, `applyMeleeHit` never runs — and ALL impact feedback lives inside
  it: hit audio :1994, camera tiers :1981-1988, particle burst :2024-2026,
  directional chips :2038-2040, hitstop :2063-2064. So a miss = swing arc +
  swing cue (active-open, unconditional) + FP/TP weapon motion, and ZERO impact
  feedback. The only "whiff" constant in the codebase is the parry whiff
  recovery (KingTide PARRY_WHIFF_RECOVERY_SEC, KingTideChecks.java:212-220) —
  a different mechanic.

**VERDICT: PASS on visibility/attach/pose-start/miss-cleanliness; FAIL on the
authored trail** (cutter_trail recipe dead — see defect #2).

--------------------------------------------------------------------------------
## SUB-AUDIT 8 — OFFLINE BUNDLE (W4.6): are event-bank refs RESOLVED+EMBEDDED?
- There is NO `_cues.json` / separate exported event-bank artifact anywhere in
  the repo (repo-wide search: 0 hits for `_cues`, `eventBank`, `exportClip`).
- CLIP EVENT BANK: EMBEDDED per model — each boxmodel JSON carries its own
  `animations.<clip>.events`, parsed at load (DesignBridge.java:1325-1357) from
  the same document that ships in the bundle (loader: dir + classpath +
  `_manifest.txt`, :413-580). No external ref => nothing dangling.
- SFX REFS: RESOLVED at runtime — clip sfx events carry only cue NAMES;
  CueBank.TABLE (compiled-in aliases, CueBank.java:36-158) resolves them to
  native Synth cases (Synth.java:32-63) which synthesize PCM at boot
  (OpenAlBackend.bufferFor -> Synth.render, OpenAlBackend.java:115-142;
  Main.java:730-737 pre-renders 9). The v2 banks ship INSIDE the bundle as
  classpath resources (/sfx/strata_nature_sfx_v2.sfx.json — SfxV2.java:99;
  /vfx/strata_nature_v2.vfx.json — NatureFx.java:157; [F-audit F6/F7:
  byte-identical in the release zip]). A bundle with the model docs runs
  offline with zero source-bank lookups.
- THE ONE UNRESOLVED REF CLASS: the model-level FX recipe bank (25 models)
  parses into `Model.fx` (DesignBridge.java:1391-1409) and has ZERO consumers;
  clip fx events reference recipe names (`cutter_trail`, `dodge_puff`, ...)
  that the runtime fetches and discards (AnimRuntime.java:457-459). So:
  clips+sfx = RESOLVED+EMBEDDED (yes); NAMED FX RECIPES = parsed-but-dead (no).

**VERDICT: MOSTLY YES** — events embedded per model, sfx fully resolved
in-bundle; the fx recipe lane is the exception (parsed, unconsumed — the
bundle "works" only because the runtime ignores the refs).

--------------------------------------------------------------------------------
## CANDIDATE DEFECTS
1. [HIGH] MOB FX EVENTS DEAD: BoxmodelMob.fireClipCosmeticEvents has no "fx"
   branch (BoxmodelMob.java:160-165) — 116/141 corpus fx events (mob/NPC rigs:
   foundry_furnace_lord 19, cinder_scavenger 13, slag_lobber 12,
   crusher_juggernaut 11, npc_* 23, ...) advance the cursor but spawn nothing.
   Valkor (extends Mob) never reads clip events at all (Valkor.java:299-346) —
   its telegraph/camera/hit/sfx/fx set on slam_telegraph is inert (slam FX are
   bespoke: Main.java:2309-2313).
2. [HIGH] FX NAME/SOCKET DROPPED ON THE PLAYER LANE + RECIPE BANK UNCONSUMED:
   AnimRuntime.java:457-459 fetches `paramS("fx", name)` into var13 and never
   uses it; burst hardcodes material 39 at the entity center+1, ignoring
   `bone`/`socket`. `Model.fx` banks (25 models; vanguard: 14 recipes incl.
   kind:trail cutter_trail) have no consumer (grep `.fx.get(` => 0). This kills
   the authored weapon TRAIL and socket-anchored fx. (Matches the still-open
   master-register gap "fx objects have no runtime consumer"; [F-audit F8a].)
3. [MED] NO PER-LOOP RE-ARM ON THE PLAYER EVENT LANE: cursors are monotonic per
   action (AnimRuntime.java:180-193) vs the mob lane's wrap re-arm
   (BoxmodelMob.java:142-149) — a LOOPING player clip fires its sfx/fx once,
   then silent for the rest of the action. Currently masked (player footsteps
   suppressed, Main.java:1767-1768; walk/idle clips author no sfx).
4. [LOW] STALE DOC: AnimEases.java:128-129 cites 538 keys / in_out 351 /
   in_back 18 / out_back 13; current corpus is 551 (in_out 360 / in_back 19 /
   out_back 14 / smooth 2). Comment drift only.
5. [LOW] DEAD CONTENT (unchanged from prior audit): "message" events (23) are
   a no-op (AnimRuntime.java:469-470); SfxV2 recipes nature_chop_canopy /
   nature_rustle / nature_stilt_drip and NatureFx effect rustle_burst load but
   never trigger; 3 of 4 v2 sfx recipes have no call site.
6. [INFO, BY DESIGN] Gameplay-lane clip events (hit 32 / window 22 / telegraph
   36 / projectile 2) dispatch into DefaultSink.gameplay which Main leaves
   NULL (Main.java:1762-1766) — R15 separation; clip-authored hit sockets/dmg
   (e.g. cut_light socket grip_r dmg 9.0 radius 2.2) are decorative telemetry.
   AttackDefs event schedules in attacks.json are parsed+validated
   (AttackDefs.java:512-520) and never dispatched.

## PER-CHAIN VERDICTS
- CHAIN 1 animation keyframe->pixels: **INTACT** (loader->parse->select->
  advance(2 clocks)->evalClip+ease->FK chain->appendFace->uploadAccum->
  drawAccum->pixels; every hop cited).
- CHAIN 2 fx event->particle draw: **BROKEN HOP: AnimRuntime.java:457-459**
  (player lane: name/bone/socket discarded, generic 39-burst) and
  **BROKEN HOP: BoxmodelMob.java:160-165** (mob lane: no fx consumer at all).
  Spawn->update(real dt)->GL_POINTS draw intact downstream of the sink.
- CHAIN 3 sfx event->audio voice: **INTACT** (advancePres/fireClipCosmetic
  Events -> AudioBus.play -> CueBank -> Synth.render -> OpenAL one-shot source;
  Valkor clip-sfx inert = the one exception).
