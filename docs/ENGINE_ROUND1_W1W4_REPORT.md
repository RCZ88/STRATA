# STRATA ENGINE ROUND 1 (session strata-engine-comms-2026-12) - W1-W4 WORK ORDER REPORT

Head edited: 03d5a93 (2026-12-15 08:40:08 +0000) + the preserved uncommitted
working set (334 entries, none reverted). Commit 61a7c25 is NOT a valid object
in this tree - reported to the orchestrator, not assumed.

Gates (all commands run on the final tree, CWD=blockforge):

    javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt
    java -cp "build/classes:src/main/resources:lib/*" bf.debug.HeadlessTest
    java -cp "build/classes:src/main/resources:lib/*" bf.debug.KitBudgetProbe 1337 8
    java -cp "build/classes:src/main/resources:lib/*" bf.ui.a7.HudA7ContractTest

## HeadlessTest delta

    BEFORE (untouched tree):  2157 passed, 0 failed
    AFTER  (W1+W3+W4 edits): 2168 passed, 0 failed   (+11 pins)
    determinism three-run series on the final tree:
        run1 2168/0, run2 2168/0, run3 2168/0 - byte-identical counts.

## W1 EASE CONTRACT - DONE

AnimEases.java (bf/gfx/AnimEases.java:122-194):
- BEFORE: ALIASES = Map.of("in",IN_CUBIC,"out",OUT_CUBIC,"in_out",IN_OUT_CUBIC)
  (3 aliases); no ease_*/back_*/elastic_* canonical tokens; of() allocated
  (values() + name().toLowerCase) on every eval call.
- AFTER: 16-entry deterministic alias map: canonical ease_in/ease_out/
  ease_in_out/back_in/back_out/back_in_out/elastic_in/elastic_out plus legacy
  in/out/in_out/in_back/out_back/in_out_back/in_elastic/out_elastic (each
  alias resolves to the IDENTICAL curve as its canonical - pinned). New SMOOTH
  enum constant = smoothstep 3t^2-2t^3 (zero shipped-corpus use; zero behavior
  change). of() is now a single map lookup, allocation-free on the hot eval
  path (L7). Zero asset byte changes.

DesignBridge.java clip ingestion (bf/gfx/DesignBridge.java:1206-1237):
- BEFORE: the unknown-ease latch keyed (clip:token) - line 1222
  `this.easeWarnLatch.add(var29 + ":" + r15ease)`.
- AFTER: the bone name is hoisted ABOVE the ease check and the latch keys
  (clip:bone:token); the warn line names all three:
  `clip 'Open' bone 'lid_top': unknown ease token 'wobble' - linear fallback
  LATCHED`. Ingestion report label updated to "(clip:bone:token)".

R15Checks.java (bf/debug/R15Checks.java:448-507):
- BEFORE line 451: `check("r15: eases: unknown names fall back to linear",
  AnimEases.of("wobble") == null && ...)` - asserted the SILENT fallback.
- AFTER: that assertion is REPLACED by 7 checks: the 12 canonical tokens all
  resolve; the 8 legacy aliases == their canonical curves; smooth == 3t^2-2t^3
  (exact at 0/0.25/0.5/1); the latch FIRES with the exact clip:bone:token key
  (charter_crate.json corrupted IN MEMORY ONLY - zero asset byte changes);
  the latch fires ONCE per (clip,bone,token) across a reparse; the hot path
  still evals linear for unknown tokens (of==null).
- Clean-boot unknown-ease latch count on the shipped corpus: 0 (the single
  latch line in the battery log is the test's own in-memory corruption).

## W2 I-FRAME FIX - VERIFIED ALREADY PRESENT (no edit needed)

Player.java (bf/entity/Player.java:227-229, 246-250, 434, 608-614) already
implements the ms-exact fix: dodge sets `dodgeAgeMs=0.0, iframes=0`;
`dodgeIframesActive()` = dodgeTicks>0 && age>=100 && age<300
(CombatClock.java:21-22); the damage consult reads `iframes>0 ||
dodgeIframesActive()`; the tick advances dodgeAgeMs and mirrors iframes to
the canon gate. Pre-existing pins: HeadlessTest:13682-13685 (99.999/100.0/
299.999/300.0 boundaries), 3136, 14415-14438. All PASS - reported as present
with citations, not re-edited (the work order's described "formula adds the
offset to the duration" state no longer exists in this tree).

## W3 COYOTE FIX - DONE (the fractional 80 ms path)

Player.java:
- BEFORE: eligibility read the rounded tick counter granted at three sites
  via `this.coyote = bf.CombatClock.coyoteTicks();` (= round(80/50) = 2 ticks
  = 100 ms - the rounding that yielded 100 ms).
- AFTER: `coyoteAgeMs` (double, advances +TICK_MS per sim tick, mirrors the
  dodge-age grammar) + `coyoteActive()` = age in [0, COYOTE_MS] + grant/
  consume helpers; all four eligibility reads and all three grant sites now
  go through the ms-exact path; `coyote` remains as an observability tick
  mirror only. The legacy dead constant COYOTE=6 removed.
- Pin (HeadlessTest:14446-14495): land a player on the true collision top
  (Physics.topAt - the S4 deck at (8,8) walks at 65.625, not the block top),
  assert ACTIVE at age 0 and +50 ms, EXPIRED at +100 ms. Trace verified by
  probe before landing in the battery (evidence/engine_r1 logs).
- CombatClock.coyoteTicks() itself is UNCHANGED (2) - other callers keep the
  converter; the player no longer derives her window from it.

## W4 LUMEN COMPLETION - DONE (target-side Dimmed + 6/s burn, ONE grammar)

- entity/Combat.java: DIMMED_TICKS=120 (6.0 s at 20 TPS - the "6 Lumen-s" of
  law L1), DIMMED_BURN_PER_S=6.0F, DIMMED_BURN_PER_TICK=0.3F. StatusSet
  UNIFIED: the old timed `gloomedTicks` shadow of the persisted
  `gloomTagged` boolean is REMOVED (it had zero consumers) and the carrier
  now carries `gloomTagged` (boolean) + `dimmedTicks` (int) - the SAME
  grammar the live entities persist. loadStatuses() is the ONE
  field-for-field bridge (live fields -> carrier).
- Mob.java: `public int dimmedTicks` ADDED - additive on the persisted
  state, so 1.0 saves load with zero loss (absent field -> zero default).
- game/Combat.java LUMEN case: a Lumen hit on a Gloomed target now strips
  the shroud AND grants the target-side Dimmed window
  (`var2.dimmedTicks = bf.entity.Combat.DIMMED_TICKS`).
- game/Combat.tickStatuses: while Dimmed the target burns
  DIMMED_BURN_PER_TICK (6 damage/s) with death handling mirroring the
  burning block.
- Pins (HeadlessTest:2893-2921): strip DIMS the target (120), 10 status
  ticks burn exactly 3.0 health and leave dimmedTicks=110, machines
  unaffected (pre-existing pin stays green), loadStatuses maps 1:1.

## S8 KIT BUFFER (Option A) - VERIFIED

KitBudgetProbe seed 1337 r8, final tree:
baked-static cells=21158, dynamic-remainder cells=8,
drawn=21166 (100.0% of population), dropped=0 (0.000%) - PASS
(BEFORE lane for contrast: 555 drawn / 20641 dropped at 2.6%).

## S9 GATES HERE

- HeadlessTest: 2168/0 x3 (deterministic).
- A3 camera gates: BLOCKED - CameraFeedback.java ABSENT (do not invent a
  second trauma owner).
- A4 combat gates: i-frame + coyote fixed and pinned this round; the canon
  resolver (entity/Combat.resolveHit) still has no production caller
  (ref mismatch half stays open at the orchestrator's ruling).
- A6 ease gates: the W1 contract is implemented and pinned (9 ease checks);
  the A6.x baseline measurement harness itself is not defined in this tree.
- A7 HUD gates: G-A7.1/2/3/4/6 PASS standalone (bf.ui.a7.HudA7ContractTest,
  exit 0); G-A7.5 NOT_RUN (needs --jfr-loop). bf.water IS PRESENT in this
  tree (WaterRuntime/WaterRegion/WaterRegionRegistry/WaterPhysics/
  WaterOxygenAndTraversal/WaterA1ContractTest) - the "blocked on bf.water"
  audit line is stale against this tree.

## Standing laws honored

L1 (strip 2.0 s / 6 Lumen-s), L7 (allocation-free hot ease path), zero asset
byte changes, every uncommitted file preserved, llvmpipe honesty: all gates
above are headless wiring/delta proofs only; the real-GPU playtest remains
outstanding.
