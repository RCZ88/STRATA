STRATA - LATEST BUILD WITH ALL FIXES (Round 4 FIX1/FIX2 + Round 5C turretTick)
==============================================================================

WHAT YOU NEED
  - Linux desktop session (real display; the launcher refuses Xvfb/software fallback)
  - Java 21+ on PATH (java, and javac only if you ever use --fresh without the
    bundled JDK). Get it from https://adoptium.net if missing. No sudo needed.

HOW TO RUN (from this folder)
  ./PLAY_STRATA_R6A.sh           play the prepared disposable test world
  ./PLAY_STRATA_R6A.sh --fresh   rebuild that world from your real save first

WHAT IS INSIDE
  blockforge/            full source WITH all fixes (Main.turretTick R5C hunks,
                         DesignBridge ROUND 4 FIX 1 + FIX 2) + fresh compiled
                         classes (launcher verifies freshness before launch)
  work/round6a/test_run/ the DISPOSABLE test world: your save + one powered
                         sentry turret at (8,82,8); your real save is never written
  scripts/round6a/       the verified launcher (play_interactive.sh) and the
                         disposable-save builder (build_test_save.sh)
  docs/                  player handoff, R6A readiness report, R5C crash report,
                         Round 4 implementation report

THE 2-MINUTE TURRET SCENARIO (full steps in docs/STRATA_R6A_PLAYER_HANDOFF.md)
  spawn -> walk to turret (8,82,8) -> /spawn mob husk 6 82 6 -> toast
  TARGET LOCKED -> walk away >12 blocks (lock drops, NO error spam) -> walk
  back (new TARGET LOCKED) -> let the turret kill it (clean dead-target removal)

LOGS (send these if anything breaks)
  work/round6a/test_run/logs/interactive_<date>.log   <- the one to send
  work/round6a/test_run/crash.log                     <- only if it crashed

WHAT WAS ALREADY VERIFIED (headless, on exactly these classes)
  TurretCrashBattery 20/0 (old code fails 11/9) - HeadlessTest 1397/0
  Fix1 20/0 - Fix2 13/0 - 90 s boot of this test world with zero frame-crash lines
NOT verified (needs your GPU): the interactive play itself. That is your part.

PACKAGING NOTES (behaviour-identical adaptations, engine code untouched)
  - PLAY_STRATA_R6A.sh here is a 4-line wrapper that execs the verified
    scripts/round6a/play_interactive.sh (a symlink was used in the authoring
    sandbox; a wrapper survives any unzip tool).
  - scripts/round6a/build_test_save.sh now resolves the repo relative to its own
    location and falls back to system javac; logic is unchanged.
