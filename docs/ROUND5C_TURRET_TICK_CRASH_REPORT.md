# ROUND5C_TURRET_TICK_CRASH_REPORT.md

**Round:** 5C — recurring `turretTick` NullPointerException (Master Issue Register C6)
**Date:** 2026-12-08. **Agent:** MinecraftClone coding agent.
**Status: ROOT CAUSE FOUND, FIXED, AND VERIFIED** — deterministic regression battery fails on the old code (11/9) and passes on the fixed code (20/0); HeadlessTest 1397/0; 5-minute real-game sustained run with zero frame-crash lines. Interactive GPU gameplay remains user-side pending (sandbox is Xvfb/llvmpipe headless only).

---

## 1. Checkout identity and working-tree status

| Item | Before editing | After the round |
| --- | --- | --- |
| Repository root | `/home/z/my-project` | same |
| Branch | `main` | `main` |
| HEAD | `0670bc6ce02efd868d2a725e8a9f0d9a3ae6ed59` "Initial commit" (2026-12-08 06:52:33 UTC — the sandbox recycled again after Round 5B; all prior round commit objects are gone) | `38d6874` (R5C-FIX) on top of `5c58703` (ROUND5C BASELINE) |
| Tracked changes | 0 modified / 0 staged | 0 modified / 0 staged (clean) |
| Untracked paths | 3,569 | 3,569 + this round's outputs (see §9) |

Round 4 fixes preserved (source-verified, history-less check per the prompt): `modelForRender` exact-key→`MODEL_ALIASES` fallback + warn-once in `DesignBridge.java`/`Renderer.java`; CWD/classpath material-manifest merge in `DesignBridge.java`/`Atlas.java`. Nothing was reset, cleaned, restored or overwritten.

External backups confirmed before editing: `work/backup_round4/blockforge_pre_round4.zip` (SHA-256 `e2ea91943d60ff4b…`), `work/backup_round4/engine_sources_pre.sha256` (584 files), `/tmp/my-project` mirror. New this round: `work/backup_round5c/Main.java.pre_round5c` (SHA-256 `bbd31f2a600601c1f02bbf0d817a4acc2f1e803aab5f66f069db4b716bca21fa`, byte-identical to the R4-backup copy — Main.java was untouched by every round since).

Line-number note: the user's stack trace cites `Main.java:2080`; in this tree `turretTick` is at 2163 (source grew ~83 lines after `main`'s line 1467, which still matches). Located by symbol as instructed.

## 2. Precise collection, element type, and predicate

- **Collection:** `private static final Map<Long, Mob> turretTarget = new HashMap<>()` (`Main.java:133`) — runtime-only state, never serialized (repository-wide grep: only 5 references, all inside `turretTick` + the declaration).
- **Key:** `ElectricalSystem.key(x, y, z)` of the turret block cell (block id 227).
- **Value:** the currently locked hostile `Mob` (`null` = no lock).
- **Crashing predicate:** `turretTarget.values().removeIf(var0 -> var0.dead)` — the `lambda$turretTick$20` in the user's trace, called from `Collection.removeIf` at the top of every `turretTick` invocation (every frame, via `stageATick` ← main loop).

## 3. Root cause (proven, with the code path that inserted null)

`turretTick` (`Main.java:2163` pre-fix), per frame:

1. **Line 2164:** `turretTarget.values().removeIf(var0 -> var0.dead)` — dead-target cleanup. Assumes every value is a non-null `Mob`.
2. **Lines 2181–2195:** target acquisition — `Mob var9 = null;` then scan `mobs.mobs` for the nearest **alive, hostile** mob within 12 blocks (squared radius 144). If none qualifies, `var9` stays `null`.
3. **Lines 2197–2198 (the null producer):** `if (var9 != turretTarget.get(var6)) { turretTarget.put(var6, var9); … }` — when the turret holds a lock on a previous target and **no hostile is now in range**, `null != previousMob` evaluates true and the branch executes **`turretTarget.put(key, null)`**.
4. **Next frame, line 2164:** the cleanup predicate dereferences the stored null → `NullPointerException: Cannot read field "dead" because "var0" is null` at `lambda$turretTick$20` inside `Collection.removeIf` — exactly the user's stack trace.
5. The main loop catches `Throwable` (`Main.java:1881`), logs `[frame-crash] …`, and continues. Because the null entry can never be removed (the removal itself crashes), **the same exception repeats every frame** — matching the user's log. `turretTick` aborts at its first statement, so all turret logic stops, and `stageATick`'s later `tetherAuraTick()`/`magBootsTick()` are skipped every frame too.

**Concrete null-entry triggers (code-evidenced, both leave the previous target alive in the map with no hostile in range):**
- **Walk-away:** the locked hostile moves beyond the 12-block lock radius. Player-distance despawn (`Mob.java:776–781`) only fires at 72 m and sets `dead=true` first (that path is cleaned by the removeIf and does NOT produce null) — so a walk-away leaves the mob alive in the world but untargetable → `put(key, null)`.
- **Alive removal from `mobs.mobs`:** the peaceful-difficulty purge (`MobManager.java:627–634`) removes non-boss hostiles via iterator **without setting `dead`** → next tick `var9 == null`, `get` returns the still-live removed mob → `put(key, null)`.

Death paths do not produce null (dead mobs are removed by the cleanup before the comparison, or `get` returns null and the put is skipped) — consistent with the crash appearing only after a *lock loss*, not after a kill.

## 4. Adjacent-dereference audit (same collection, before/after cleanup)

`turretTarget` has exactly 5 references (`Main.java:133, 2164, 2179, 2197, 2198`): the declaration, the cleanup, the power-loss `remove`, and the get/put pair. `get` results are only compared (`var9 != get(…)`), never dereferenced. No render/HUD/save code reads the map. With the fix, no null value can exist after any `turretTick` boundary, so no other site can dereference one. Adjacent observation (different collection, **not** fixed this round, kept isolated): `MobManager.java:813` adds `SpawnTables.get().create("rusted_scuttler", …)` to `mobs.mobs` and `create()` can return `null` when the def is missing (`SpawnTables.java:277`); a null there would crash the `for (Mob var13 : mobs.mobs)` scan at `Main.java:2184` with a **different stack signature** (no `removeIf` frame) — it is not the user's crash and is recorded here for the backlog.

## 5. The fix (two hunks, `Main.turretTick` only — commit `38d6874`, +17/−2)

**Hunk 1 — root cause (producer invariant):** the target-loss branch no longer stores null; it drops the entry, exactly like the existing power-loss branch (`Main.java:2178–2179` pre-fix):

```java
if (var9 != turretTarget.get(var6)) {
   if (var9 != null) {
      turretTarget.put(var6, var9);
      state.audio.play(world, "turret_lock", …);
      state.toast("SENTRY TURRET: TARGET LOCKED");
   } else {
      // ROUND 5C FIX (root cause): the turret lost its target …
      turretTarget.remove(var6);
   }
}
```

Lock semantics are observably unchanged: `get(key)` returns `null` for "no lock" whether the key is absent or was storing null, so the lock-comparison, the lock sound and the toast behave identically; only the impossible-to-clean null value is gone.

**Hunk 2 — defensive cleanup policy (collection boundary):** `turretTarget.values().removeIf(var0 -> var0 == null || var0.dead)`. A null value means "no lock" — meaningless state — so if one ever exists (legacy/corrupt runtime state from a pre-fix session in the same JVM), the cleanup drops it instead of crashing. Valid `dead` cleanup for real mobs is byte-for-byte the original behavior.

Not done (per scope): no broad `NullPointerException` catching, no `[frame-crash]` suppression, no turret-logic skip, no changes to rendering/shaders/lighting/culling/vertex stride/model import/terrain/AI, no GLGate lamp-test changes, no Fixture B work.

## 6. Regression coverage — `scripts/round5c/TurretCrashBattery.java`

Drives the **real** `Main.turretTick` (reflection; the real static `turretTarget`/`turretFireCd`/`turretHeat` maps, the real `world`/`player`/`mobs`/`state` statics) against a **real powered turret circuit** (the HeadlessTest g3.4 pattern: 3×3 generated chunks, transformer source → 189-conduit chain → turret block 227 at (8,82,8), `enqueueSeed` + `electrical.tick()`, measured power 1.0, cell returned by `visibleMachines`). Fire output suppressed by a huge `turretFireCd` so the unexercised branch (which needs `renderer.particles`) cannot mask the logic under test. Scenarios:

| # | Scenario | Old (pre-fix classes `6ac3adb3…`) | New (fixed classes `597f4a9a…`) |
| --- | --- | --- | --- |
| T1 | lock acquisition + toast | PASS | PASS |
| T2 | **target lost while alive (removed from mob list) stores no null; entry dropped** | **FAIL** (`{key=null}`) | PASS (`{}`) |
| T3 | **50 repeated ticks after target loss throw no NPE** | **FAIL** (`NullPointerException: Cannot read field "dead"` — the user's exact crash) | PASS |
| T4 | **null + dead + live mix cleans up without crashing** (boundary policy) | **FAIL** (NPE) | PASS (null removed, dead removed, live kept) |
| T5 | re-lock of a new hostile after loss | PASS | PASS |
| T6 | dead-target cleanup (death path) | PASS | PASS |
| T7 | 200 mixed lock/loss/death ticks, map stays null-free | **FAIL** (NPE at i=41) | PASS |

**Totals: old 11 passed / 9 failed; new 20 passed / 0 failed** (logs: `work/round5c/battery_OLD_behavior.txt`, `battery_NEW_behavior.txt`; the old classes are snapshotted in `work/round5c/classes_old/` for reproduction). The test fails on the old behavior at exactly the reported crash — it does not merely swallow an exception.

## 7. Verification evidence (exact commands, results, exit codes)

| # | Command | Result |
| --- | --- | --- |
| 1 | `bash scripts/build_blockforge.sh --headless` (compile 667 files + gate) | exit 0 — `compile OK`, **HeadlessTest: 1397 passed, 0 failed** (`work/round5c/build_and_headless.txt`) |
| 2 | `bash scripts/round5c/run_turret_battery.sh` (pre-fix classes, run before the edit) | `TURRET_BATTERY_EXIT=1` — 11/9, NPE reproduced (`work/round5c/battery_OLD_behavior.txt`) |
| 3 | `bash scripts/round5c/run_turret_battery.sh` (fixed classes) | `TURRET_BATTERY_EXIT=0` — **20/0** (`work/round5c/battery_NEW_behavior.txt`) |
| 4 | `bash scripts/round5c/run_sustained_game.sh 300` — real `bf.Main` normal boot, Xvfb :99 1280×720, **disposable copy** of the round-3 scratch save (`work/round5c/game_run/saves/`; original untouched) | `GAME_EXIT=124` (ran the full 5-minute interval) — save restored (seed 1337), 113 machines in range of the ticking machine loop, 296 chunks, steady perf lines until the end; **`frame-crash` lines: 0; `Cannot read field "dead"` lines: 0** across stdout + stderr + crash.log (`work/round5c/sustained_game_run.txt`, raw logs in `work/round5c/game_run/`) |

**Evidence tiers, stated plainly:**
- Unit/headless: battery (deterministic old-fail/new-pass on the real method) + HeadlessTest 1397/0 — **done**.
- Automated real-game run: 5-minute sustained main-loop boot on a disposable save, zero frame-crash — **done** (headless Xvfb/llvmpipe; this is not GPU-performance evidence and the saved world's turret population is unknown, so the run proves stability and the absence of the crash under the fixed code, while the battery proves the scenario itself).
- **Actual interactive gameplay on the user's machine: NOT performed here** — the sandbox has no interactive display or real GPU. User-side verification pending: play the world that produced the spam (turret locking a hostile that then walks away / difficulty switched to peaceful); the repeated `[frame-crash] … turretTick … Cannot read field "dead"` must no longer appear and turrets must keep tracking and dropping dead targets.

## 8. Commits, backup, rollback

| Artifact | Value |
| --- | --- |
| Baseline commit | `5c58703` — ROUND5C BASELINE: engine source snapshot, pre-5c state (667 files; R4 fix content included) |
| Fix commit | `38d6874` — R5C-FIX: `blockforge/src/main/java/bf/Main.java`, +17/−2, `turretTick` only |
| Pre-fix source backup | `work/backup_round5c/Main.java.pre_round5c`, SHA-256 `bbd31f2a600601c1f02bbf0d817a4acc2f1e803aab5f66f069db4b716bca21fa` |
| Pre-fix binary snapshot | `work/round5c/classes_old/` (`Main.class` `6ac3adb3595edc2e88a6af83e246a77125a2a89f6ad925651e081787f68e3fd1` + inner classes) |
| Fixed binary | `blockforge/build/classes/bf/Main.class` SHA-256 `597f4a9afc33ad5d35ba2da7c7b355090d4f8e376a08a288f717c4b364e9659b` |

```bash
cd /home/z/my-project
# Rollback the fix only (narrow, revertible):
git revert 38d6874
#   or, independent of git:
cp work/backup_round5c/Main.java.pre_round5c blockforge/src/main/java/bf/Main.java
# Rebuild either way (includes the HeadlessTest gate):
bash scripts/build_blockforge.sh --headless
```

## 9. Files changed / created this round

**Changed (1, committed):** `blockforge/src/main/java/bf/Main.java` (two hunks in `turretTick`; diff vs pre-round backup in §5 and preserved in the fix commit).
**Created (all untracked evidence/tooling):** `scripts/round5c/{TurretCrashBattery.java, run_turret_battery.sh, run_sustained_game.sh, probe-classes/TurretCrashBattery.class}`; `work/backup_round5c/`; `work/round5c/{battery_OLD_behavior.txt, battery_NEW_behavior.txt, build_and_headless.txt, sustained_game_run.txt, classes_old/, battery_run/, game_run/}`; this report (+ `download/` copy).
No source files, fixture bytes, saves or evidence folders outside these were modified; the sustained run used a disposable copy; the original scratch/save was not touched; no `git clean`/reset/restore/`rm -rf` was run.

## 10. Remaining limitations and adjacent backlog (not addressed here, by design)

1. Interactive user-side gameplay verification pending (see §7).
2. `MobManager.java:813` unguarded `create("rusted_scuttler", …)` null-into-`mobs.mobs` risk (§4) — separate narrow fix if the def can ever be missing; not this round's crash.
3. All other Master Issue Register items (A1 official Fixture B transfer/baseline — still blocked on the Round 5A archive; A4–A8 importer gaps; B/C/D/E backlogs; C5 GLGate lamp harness fix) remain open and are preserved in the updated register copy delivered alongside this report.
