# STRATA CONTEXT HANDOFF — R15 COMBAT ENGINEERING (read this first in a fresh chat)

You are continuing the STRATA project (repo `/home/z/my-project`, git root = `/home/z/my-project`,
working dir for the game = `/home/z/my-project/blockforge`, Java 21 + LWJGL, DesignBridge asset
system). This handoff carries everything the next chats need. Verify with `git log --oneline -12`.

## WHERE THE PROJECT STANDS

R15 (STRATA COMBAT ENGINEERING PROGRAM: action system, animation runtime, physics, boss AI) is
**implemented, tested and released**. Battery **1759/0** (1625 baseline + 134 new R15 checks).
Commits: `0cf12d2` (S3 attacks + S9 danger volumes + S1 FSM) → `8307a54` (S5 animation runtime)
→ `45f8012` (S6 reactions + S7 enemy brain) → `82faf92` (S8 boss data + S10 progression) →
`eb8a6eb` (S11 battery green) → release commit (zip 2556 entries, sha256 17a5d5d9, chunk set
rebuild sha 3955f098) → handoff. The full directive's §0–§12 is in the chat log; the
implementation report is `blockforge/docs/ROUND15_COMBAT_IMPLEMENTATION_REPORT.md`.

## THE ONE HARD RULE ABOUT SOURCES

The **STRATA_COMBAT_DESIGN package was never delivered** (not in the repo, not in `upload/`).
Everything R15 built is therefore either (a) derived from the directive's explicit numbers, or
(b) derived from the in-repo canon, or (c) a schema/data SLOT that package drops into. Do not
invent canon numbers or bespoke moves. When the user pastes/attaches the package, wire it
through: `attacks.json` (mob actors + family overrides), `enemy_ai.json`, `BossPhases` phase
pools, `progression.json` mastery tiers.

**REGISTERED CONFLICT (open):** the directive text says Valkor 600 poise / Solis-Zero 800 poise;
`worldgen/bosses.json` (the D2-canon file the game actually runs, verified live by the battery)
says 160 / 140. In-repo canon stays authoritative until the package owner rules — see register
row `r15-boss-poise-conflict`.

## SYSTEM INVENTORY (what exists now, where)

- **Attacks**: `bf/game/AttackDefs.java` + `blockforge/src/main/resources/attacks.json`
  (strata.attacks.v1, 22 attacks). Families: CUTTER (crucible_vacuum_forge,
  hydraulic_anvil_clamp), PIKE (heliostat_prism_loom, harmonic_gyro_vane), MAUL
  (ballast_winch_pendulum, fold_axis_singularity, induction_arc_bola); ranged primaries
  (rim_caster, seam_pinner, implosion_bell) stay legacy. Per-weapon hitbox scale =
  weapon.reach / referenceReach. Parity law: telegraph shape+dims MUST equal hitbox (validated).
- **FSM**: `bf/entity/PlayerActions.java` (20 states; owns attack windows, mirrors legacy
  dodge/parry/stagger/guard; neutral dodge = BACKSTEP). Field `player.actions`, ticked in
  `Player.tick()`.
- **Danger volumes**: `bf/entity/DangerVolume.java` + `MobManager.stepDangerVolumes`
  (canonical playerHit application; `damageAuthority=false` = decal-only, used by boss slams).
  Manager: `mobs.dangerVolumes` (renderer decal pass = OPEN TASK).
- **Animation**: `bf/gfx/AnimRuntime.java` (exactly-once two-lane dispatch, PoseBlender,
  rootMotion), `AnimEases.java` (14 studio eases), `PresentClock.java` (hitstop = presentation
  only), DesignBridge parses events/ease/scale/visible/color/shake/spin/fps + the fx bank.
  Valkor's `slam_telegraph` clip carries live events (proof artifact).
- **Reactions**: `bf/entity/HitReactions.java` (12 classes, wired into `applyMeleeHit`).
- **Enemy AI**: `bf/entity/EnemyBrain.java` + `enemy_ai.json` (HUSK/STALKER/WELD_HOUND/
  SLAG_HOUND; kinds without data keep the legacy chase). Volume spawner wired in MobManager's
  instance init. `forceNoRandom` for deterministic replays.
- **Bosses**: `bf/entity/BossPhases.java` over `worldgen/bosses.json` (canon; spawn-time
  overrides ALREADY apply health+poise). Boss slam telegraph decals: `MobManager.bossSlamDecal`
  (Valkor + KilnWarden, decal-only).
- **Progression**: `bf/game/Progression.java` + `progression.json`; save meta key `unlocks`;
  old saves re-derive; baseline abilities never gated.
- **Melee hit canonicalization**: `InputController.applyMeleeHit` — BOTH the legacy raycast and
  the FSM sweep (`r15Sweep`) resolve through it (crits, KilnWarden weakpoints, BossSubPart
  routing, element riders, riposte, XP, durability, hitstop, toasts).
- **Tests**: `bf/debug/R15Checks.combatChecks` wired into `HeadlessTest.main` after
  `R14Checks.autosaveChecks`.

## UNCHANGED CANON THE NEXT CHAT MUST PRESERVE

CombatClock windows (150/400/100–300/150/80 ms) · 20 TPS · the `Combat.resolveHit` pipeline
order · 4 elements · 6 statuses · poise/stagger values · the ten-weapon Mk ladder with all
socket unlocks `"post1.0"` · `WeaponLoadout` frozen display-only (D3) · bosses.json as the boss
canon (D2) · model identities · save schema (additive meta only) · every prior regression fix.

## COMMANDS (JDK at `/home/z/my-project/tools/jdk-21.0.13.1+2` — refetch from
`https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse` if the
recycle wipes `tools/`; jars via `bash scripts/r14/restore_libs_retry.sh`)

```
bash scripts/compile_only.sh                                  # compile (must print COMPILE OK)
cd blockforge && java -cp "build/classes:src/main/resources:$(ls lib/*.jar | tr '\n' ':' | sed 's/:$//')" bf.debug.HeadlessTest 1337   # 1759/0 expected
STRATA_GLGATE_MODE=combat GLGATE_TIMEOUT=900 bash scripts/run_glgate.sh combat   # live captures (needs Xvfb; ~10 fps software GL)
bash scripts/r14/build_r14_zip.sh       # single zip (outputs download/STRATA_R15_PLAYABLE_LATEST.zip)
bash scripts/r14/split_r14_release.sh   # 4 parts + mirror to backup_r14/
python3 scripts/r14/make_chunked_release.py   # 2.45 MB chunks + joiners + README + SHA256SUMS
```

Recycle-proofing law (proven in R14B): **git-tracked files survive the sandbox recycle;
untracked/gitignored files get pruned** — `.gitignore` ignores `download/*.zip`, so every
delivered zip needs `git add -f`. Deliverables live in `download/` (tracked) + `backup_r14/`
(tracked mirrors).

## OPEN TASKS (registered, in priority order)

1. **Renderer decal pass** — draw danger volumes in GL (rings/cones/lines on the ground).
   Volumes expose shape/dims/origin/yaw/vfxName; iterate `mobs.dangerVolumes.live()`.
2. **STRATA_COMBAT_DESIGN package integration** (when delivered): bespoke movesets per weapon
   (replace family templates with per-weapon overrides), boss phase-specific moves into
   BossPhases pools, canon animations via the DesignBridge studio (`animate/apply` grammar —
   the Java runtime parses everything the studio writes), progression content into the
   mastery tiers. Resolve the poise conflict row.
3. **Weapon trails**: fx `trail` recipe consumed at the weapon-tip sockets during attack
   active windows (sockets exist; PartDef sockets + `vfx_*` bones are the anchors).
4. **Ophir 2-2-1 lure verification** — the canonical lure doc is not in this repo; flagged,
   not guessed. Also the reservoir drainage beaching-window check.
5. **Secondary motion** (S5.11): shake/spin extras parsed, no live rig consumes them yet.
6. **Native-GPU verification**: run `scripts/r14/bench.sh` on real hardware (llvmpipe gives
   ~10 fps — validity evidence only); paste the boot GPU-verify lines.
7. Seed-4242 water/strata fails (pre-existing, register row r14b-seed4242-water-strata-fails).

## EVIDENCE MAP

Report: `blockforge/docs/ROUND15_COMBAT_IMPLEMENTATION_REPORT.md` · Register:
`docs/STRATA_MASTER_ENGINEERING_REGISTER.{md,csv,json}` (+11 R15 rows) · Battery: run
HeadlessTest (expect the `=== HEADLESS TEST: 1759 passed, 0 failed ===` line) · Captures:
`blockforge/glgate/combat/*.png` (+ mirrored to `download/r15_evidence/`) · Delivery:
`download/STRATA_R15_PLAYABLE_LATEST.zip` (+4 parts +21 chunks + joiners + `SHA256SUMS.txt`).
G1.3 (async-gen wall-clock check) is environment-load-flaky: it passes on an idle machine and
fails while javac runs in parallel — re-run before judging it a regression.
