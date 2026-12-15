# ROUND 6A — INTERACTIVE GAMEPLAY READINESS REPORT

**Round:** 6A — prepare STRATA for its first interactive gameplay verification
**Date:** 2026-12-08. **Agent:** MinecraftClone coding agent.
**Status: READY FOR USER-SIDE INTERACTIVE TEST.** All five regression gates pass with exit
0 (HeadlessTest 1397/0, TurretCrashBattery 20/0, Fix1Battery 20/0, Fix2Battery 13/0, GLGate
17/0), the disposable test world is prepared through the game's own systems and boots the
real game without a single frame-crash, and the one-command launcher refuses to run without
a real desktop display. The interactive gameplay itself is **user-side by design** — this
sandbox has no display/GPU, and nothing in this report claims otherwise.

---

## 1. Current state verification (read-only, before any change)

| Item | Value |
| --- | --- |
| Repository root | `/home/z/my-project` |
| Branch / HEAD at start | `main` / `004dd3580caa6271ccf41e00cd800aff6fb0d5f0` |
| History | `0670bc6` Initial → `5c58703` ROUND5C BASELINE → `38d6874` R5C-FIX → `004dd35` (platform snapshot, 2026-12-08 08:17:18, author "Z User <z@container>", subject `b042298a-bd84-4be0-b0ed-88f9b3096737`) |
| Extra commit `004dd35` vs R5C fix | purely additive: 2957 files, 1,382,490 insertions, **0 modified / 0 deleted / 0 renamed**, **0 changes under `blockforge/src`** — a snapshot of previously untracked files; no content was altered |
| Working tree at start | 0 modified / 0 untracked (3644 tracked files) |
| Round 5C fix in `Main.turretTick` | **present, source-verified** — `Main.java:2163`; hunk 1 (defensive cleanup `var0 == null \|\| var0.dead`) at 2170, hunk 2 (drop the entry on target loss instead of storing null) at 2208–2217; called from `stageATick` (Main.java:2158) |
| Round 4 FIX1 | present — `DesignBridge.java` L26 `MODEL_ALIASES`, L493 `modelForRender` (shared machine/kit path), L991 `appendModel` marker |
| Round 4 FIX2 | present — `DesignBridge.java` L158 `MANIFEST_STEMS` + L423 merge-never-replace; `Atlas.java` L1427 `materialStemList`, L1450–1457 merge loop, L1475 `classpathMaterialStems` |
| Backups | `work/backup_round4/blockforge_pre_round4.zip` sha256 `e2ea91943d60ff4b060db5e76cbab4602cfbc24a478d2cfa069d169c659743b3` (byte-exact) + `engine_sources_pre.sha256` (584 files); `work/backup_round5c/Main.java.pre_round5c` sha256 `bbd31f2a600601c1f02bbf0d817a4acc2f1e803aab5f66f069db4b716bca21fa` (byte-exact). Nothing was reset, cleaned or overwritten |
| Compiled build | `build/classes/bf/Main.class` sha256 `597f4a9afc33ad5d35ba2da7c7b355090d4f8e376a08a288f717c4b364e9659b` — identical to the Round 5C "fixed binary"; proven behaviorally by this round's battery (§4) |
| Launch/build scripts inspected | `blockforge/play-linux-mac.sh` (self-healing launcher), `blockforge/PLAY_WINDOWS.bat`, `scripts/build_blockforge.sh`, `scripts/run_headless.sh`, `scripts/run_glgate.sh`, `scripts/round4/run_glgate_r4fix2.sh`, `scripts/round5c/run_turret_battery.sh`, `scripts/round5c/run_sustained_game.sh`, `scripts/compile_only.sh` |
| Startup process | `bf.Main.main` (Main.java:160): registry loads → GLFW window (GL 4.5 required) → `[GL] vendor/renderer/version` logged (Main.java:272–284) → `SaveManager.open()` auto-continues `saves/strata.db` (no menu) → saved chunks/extras/ledger restored → chunks re-energize via `ElectricalSystem.tick()`'s per-chunk scan (`machines found in chunk …`, ElectricalSystem.java:402–432) |

## 2. The safe interactive test (what was prepared)

**Launcher (the one command):** `/home/z/my-project/PLAY_STRATA_R6A.sh` → `scripts/round6a/play_interactive.sh`.
No sudo. It: (1) requires a real display (`DISPLAY`/`WAYLAND_DISPLAY`) and deliberately never
falls back to Xvfb; (2) rebuilds from source whenever the source-manifest stamp changes and
runs the existing `BootProbe integrity` link check, so an old compiled version cannot be
launched; (3) verifies both Round 5C fix hunks are in `Main.java` and records the launched
`Main.class` sha256 in the log; (4) prepares/refreshes the disposable test save; (5) runs the
real game with CWD = the run dir, capturing stdout+stderr into a clearly named log; (6) after
exit prints the `[GL]` vendor/renderer/version line (the runtime's own GPU identification),
warns if the renderer is llvmpipe/softpipe/software ("not a real GPU — rerun from the native
desktop"), and counts `frame-crash` / `Cannot read field "dead"` / `turretTick` lines.
Graphics defaults are never touched and no GPU is forced (no MESA/`DRI_PRIME`/`BF_X11` env).

**Disposable test save:** `work/round6a/test_run/saves/strata.db` — built by
`scripts/round6a/build_test_save.sh` + `R6ATestSaveBuilder` **using only existing game
systems** (`SaveManager.open`, `new World(seed)`, `gen.generateTerrain`,
`world.applySavedImage` (the game's own restore path), `World.setBlock`,
`electrical.loadDefs/enqueueSeed/tick`, `SaveManager.saveChunk`). No save schema was
invented; no table was written by hand. Content: a copy of the user's real save (their
base, grid, ledger, inventory; their chunk-(0,0) edits applied through `applySavedImage`
first) plus the Round 5C battery-proven circuit, verbatim: transformer `camp_transformer_box`
(228) at (8,80,9) → buried conduits (189) at (8,81..82,9) → sentry turret (227) at (8,82,8)
with a smooth-stone pedestal. Builder evidence: **21/21 PASS, exit 0** — power 1.0 at the
turret cell, turret returned by `visibleMachines` from the saved player position, surgical
single-chunk persist, DB round-trip, and a boot-path re-energize from the saved bytes through
the game's own tick scan (power 1.0 again). The delivered save keeps the user's machines
table intact (14332 rows), day_time 0.7516…, and their 134 chunks.

**Hostiles cannot be stored in a save** — the game's save format (v7: `chunks/ledger/
machines/meta`) has no mob table; that IS the existing format and inventing one is out of
scope. The hostile target is therefore created at runtime with the existing console command
(`/spawn mob`, `CommandDispatcher.java:1529–1559`), which is how the scenario was made
testable (§3).

**Headless boot verification of the prepared save** (`verify_boot_headless.sh`, 90 s,
explicitly *not* the interactive test): real `bf.Main` normal boot, `[save] restoring saved
world (seed 1337)`, 134 chunks queued, `[save] player restored at -1.5,81.0,1.5 (SURVIVAL)`,
`[grid] machines found in chunk 0,0` (the turret circuit energizing from saved data),
`[GL] vendor=Mesa | renderer=llvmpipe …` (renderer identified — sandbox has no GPU, as
expected), **frame-crash 0 / `Cannot read field "dead"` 0 / turretTick 0**, exit PASS.

## 3. The crash scenario, testable in the actual game

The scenario from the prompt maps 1:1 to in-game actions on the disposable world
(full instructions in `download/STRATA_R6A_PLAYER_HANDOFF.md`):

| Prompt step | In-game action | Observable result | Code path (fixed) |
| --- | --- | --- | --- |
| 1. powered turret acquires a hostile | walk to the turret (8,82,8); `/spawn mob husk 6 82 6` (T opens console) | toast "SENTRY TURRET: TARGET LOCKED", turret fires | lock branch Main.java:2203–2207 |
| 2. target leaves the 12-block radius alive (or is removed from the mob list) | walk >12 blocks away, husk follows; or `/difficulty peaceful` (alive removal, MobManager.java:619–634) | lock drops, turret idles; game keeps running at full speed | loss branch Main.java:2208–2217 (drop, no null) |
| 3. turret loses the target | — | no repeated NPE, no `turretTick` spam in the log, no freeze | cleanup Main.java:2170 |
| 4. game continues | keep playing ~1 min | normal tick rate, no frame-crash entries | main-loop guard Main.java:1881 |
| 5. turret acquires another valid target | walk back within 12 blocks | a NEW "TARGET LOCKED" toast | re-lock (battery T5) |
| 6. dead-target cleanup | let the turret kill the husk | silent cleanup, no crash | `var0.dead` cleanup Main.java:2170 (battery T6) |

The deterministic half of this scenario is already proven by the Round 5C battery on this
round's exact build (T2 alive-removal stores no null; T3 50 repeated ticks after loss, no
NPE; T5 re-lock; T6 dead cleanup; T7 200 mixed ticks) — see §4.

## 4. Regression gates (exact results and exit codes)

| Gate | Command | Result | Exit code |
| --- | --- | --- | --- |
| HeadlessTest | `bash scripts/run_headless.sh` (hardened, §7) | **1397 passed, 0 failed** (`work/round6a/gate_headless_v2.txt`) | **0** |
| TurretCrashBattery | `bash scripts/round5c/run_turret_battery.sh` | **20 passed, 0 failed**; ran against `build/classes`, `Main.class` sha256 `597f4a9a…` (`gate_turret.txt`) | **0** |
| Fix1Battery | `bash scripts/round4/run_fix1_battery.sh` | **20 passed, 0 failed** (`gate_fix1.txt`) | **0** |
| Fix2Battery | `bash scripts/round4/run_fix2_battery.sh` | **13 passed, 0 failed** (`gate_fix2.txt`) | **0** |
| GLGate | `GLGATE_TIMEOUT=900 bash scripts/round4/run_glgate_r4fix2.sh` | **17 passed, 0 failed, GL errors 0, RESULT: PASS** (`work/round3/glgate_diff/glgate/report.txt`, 09:21:58; all 8 bosses render; `gate_glgate_900.txt`) | **0** |

Notes: (a) GLGate attempt 1 with `GLGATE_TIMEOUT=540` exited 124 (timeout — llvmpipe is
slow); the 900 s attempt is the result of record. (b) The stale `blockforge/glgate/report.txt`
(2026-12-06 15:24, pre-session, unchanged since the snapshot commit) shows old FAILs; it is
not this round's output — the runner's CWD report is. (c) The known GLGate lamp-phase
stale assumption (ID 104 = `packed_ice`) remains a separate test-harness defect (register C5);
**no lighting was modified** to make anything pass. (d) The first HeadlessTest run of this
round (pre-existing runner) also returned 1397/0 — but damaged the real save (§7); the
hardened re-run is the result of record.

## 5. User handoff (simple)

Delivered as `download/STRATA_R6A_PLAYER_HANDOFF.md`. In one line each:

- **Launch:** `./PLAY_STRATA_R6A.sh` from `/home/z/my-project`, in a native Linux desktop session (`--fresh` rebuilds the test world).
- **Test save to open:** none to pick — the launcher auto-loads the disposable world `work/round6a/test_run/saves/strata.db` (your save copy + one powered turret 13 blocks from your spawn at (8,82,8)).
- **Shortest scenario:** `/spawn mob husk 6 82 6` → lock toast → walk >12 blocks away (husk follows; lock drops; no crash) → walk back (re-lock toast) → let the turret kill it (dead-target cleanup). Optional: `/difficulty peaceful` for the alive-removal trigger.
- **Log if anything goes wrong:** `work/round6a/test_run/logs/interactive_<date>.log` (newest) + `work/round6a/test_run/crash.log`.
- **Division of labor:** I verified the fix, the build chain, the test world, and all gates headlessly on the exact build the launcher uses. **You** perform the interactive gameplay on a real GPU/display — if the summary's `[GL]` line says llvmpipe/softpipe/software, rerun from the desktop session. I do not claim interactive testing passed; it has not yet been performed by anyone.

## 6. Scope compliance

No rendering/shader/lighting/culling/vertex-layout/model-importer/terrain/gameplay-balance
changes. No new assets. **Zero engine source changes** (`git status -- blockforge/src` is
clean). Changed/created this round (all reversible, all documented):
`scripts/run_headless.sh` (hardened, §7 — behavior-preserving, 1397/0 re-verified); new
untracked tooling `scripts/round6a/{R6ATestSaveBuilder.java, build_test_save.sh,
verify_boot_headless.sh, play_interactive.sh, inspect_save.py, scan_save_blocks.py,
probe-classes/}`; symlink `PLAY_STRATA_R6A.sh`; run-dir products under
`work/round6a/` (incl. the disposable save); gate outputs in `work/round3/glgate_diff/`
(the GLGate scratch, by design since Round 3); the two reports in `download/`.

## 7. Incident: HeadlessTest damaged the real save (found, repaired, hardened)

While comparing table counts after the gate batch, the real save showed `machines: 0`
(was 14332 at session start). Root cause: the pre-existing `run_headless.sh` ran
HeadlessTest with CWD=`blockforge`, and HeadlessTest's g7.1 group
(HeadlessTest.java:11884–11925) calls `SaveManager.open()` — which resolves
`saves/strata.db` against the **OS CWD** — followed by `saveAll` on a gridless test world
(HeadlessTest.java:11908), whose `saveMachines` does `DELETE FROM machines WHERE seed=…`
then inserts the test world's (empty) rows, and whose `savePlayer` overwrote
`saved_at`/`day_time`. g7.1's `user.dir` redirect only moves Java's view, not the OS CWD.
Earlier rounds never hit this because they invoked HeadlessTest via
`build_blockforge.sh` from CWD=`/home/z/my-project` (no `saves/` there → throwaway db).

- **Damage:** machines 14332→0; `saved_at`/`day_time` overwritten. Player position,
  inventory, chunks and ledger were untouched.
- **Repair:** the save is tracked in git (snapshot commit `004dd35`, 08:17, predating all
  gates); `git restore --source=HEAD -- blockforge/saves/strata.db{,-wal,-shm}` returned
  the committed bytes. Verified: sha256 `a4218c1a54ba13d76c511861465e11c135cab8d865bbdc5231ba544d0c48867f`
  — byte-identical to the value the test-save builder had recorded *before any gate ran*;
  machines 14332; `saved_at` 2026-12-06T19:02:36; day_time 0.7516…; player meta intact;
  chunks 134. Re-verified unchanged after every subsequent run (final state: same sha).
- **Hardening:** `run_headless.sh` now runs the suite in a scratch dir that reproduces
  exactly what the suite expects from CWD=blockforge — a read-through `blockforge` symlink
  for the gfix group's relative source-marker reads, copies of settings/controls, and an
  empty `saves/` so g7.1 creates a throwaway db. Verified: **1397/0, exit 0, real save
  untouched** (an intermediate attempt without the symlink correctly reproduced only the
  gfix group collapsing: 1386/1 — exactly 11 checks, proving nothing else depends on the
  real save). All future gate runs are safe by construction; the launcher's game also runs
  with CWD=the run dir, never against the real save.

## 8. Evidence index

| Evidence | Path |
| --- | --- |
| Section 1 git facts | `git log`/`git show` output in this round's transcript; HEAD `004dd35…` |
| Builder run (delivered save) | `work/round6a/build_test_save_final.txt` (21/0) |
| Headless boot verification | `work/round6a/verify_boot.txt` (VERIFY_BOOT=PASS) |
| Gate logs | `work/round6a/gate_headless_v2.txt` (1397/0), `gate_turret.txt` (20/0), `gate_fix1.txt` (20/0), `gate_fix2.txt` (13/0), `gate_glgate_900.txt` (17/0) |
| GLGate report | `work/round3/glgate_diff/glgate/report.txt` (09:21:58, RESULT: PASS) |
| Original-save integrity | `work/round6a/original_save.sha256` (`a4218c1a…`) + `git status -- blockforge/saves/` clean |
| Launcher refusal (no display) | dry-run in this transcript: exit 1, "must run in a native Linux desktop session" |
| Player handoff | `download/STRATA_R6A_PLAYER_HANDOFF.md` |

## 9. Remaining limitations

1. Interactive gameplay verification is user-side (by design; see §5).
2. Register items still open (not this round's scope): C5 GLGate lamp harness fix, A1
   official Fixture B transfer (still blocked on the Round 5A archive), A4–A8 importer
   gaps, other B/C/D/E backlog items.
3. The g7.1 latent hazard exists for anyone running HeadlessTest with CWD=blockforge
   through other entry points; the hardened `run_headless.sh` covers the standard gate.
