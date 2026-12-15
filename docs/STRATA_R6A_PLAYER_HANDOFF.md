# STRATA — ROUND 6A: PLAYER HANDOFF (first interactive gameplay test)

You asked for a simple handoff. Here it is — one command, one world, one scenario, one log.

---

## 1. The one command

From the repository root, in a **native Linux desktop session** (real display, real GPU):

```bash
./PLAY_STRATA_R6A.sh
```

Optional: `./PLAY_STRATA_R6A.sh --fresh` rebuilds the test world from your real save first
(use it if you want a pristine retry). No sudo. No settings changed. First boot compiles
shaders (~30 s); later boots are fast.

The script does the rest for you: it verifies/compiles the game from source (it refuses to
launch an old build), confirms the Round 5C crash fix is present, loads the disposable test
world, launches the real game, and captures everything into a log.

## 2. The disposable test world

A throwaway copy of your real save — your base, your position, your grid — plus **one powered
camp sentry turret** placed 13 blocks from where you spawn, at **(8, 82, 8)** (east-southeast
of your spawn point). Your real save files are never opened for writing by the test; play
freely, break things, it stays disposable.

## 3. The 2-minute turret scenario

1. Launch and wait for the world. You spawn at your base (-1, 81, 1). Walk to the turret
   (it is ~13 blocks away, at 8, 82, 8).
2. Press **T** (console) and type:
   `/spawn mob husk 6 82 6`
   then Enter. → Toast: **"SENTRY TURRET: TARGET LOCKED"**, the turret starts firing.
   *(acquire — step 1 done)*
3. Walk away from the turret, past ~12 blocks; the husk follows you. When the husk crosses
   out of the 12-block lock radius the lock drops and the turret goes idle. Keep playing for
   a minute: the game must keep running at full speed with no error spam. *(target lost while
   alive, no crash — steps 2–4 done)*
4. Walk back within 12 blocks of the turret → a **new** "TARGET LOCKED" toast fires.
   *(re-acquire — step 5 done)*
5. Let the turret finish the husk (~2 s per shot); the dead target is cleaned up silently.
   *(dead-target cleanup — step 6 done)*

Optional second route (the other original crash trigger): with a live lock, type
`/difficulty peaceful` — every non-boss hostile quietly leaves the world *while alive*
(removed from the mob list). The lock must drop without any error.

## 4. If anything goes wrong

When you quit, the launcher prints a summary (your GPU/renderer name, frame-error counts).
The log is always at:

- `work/round6a/test_run/logs/interactive_<date>.log` — newest one (this is the one to send)
- `work/round6a/test_run/crash.log` — only exists if something crashed

## 5. What is already verified (by me) vs what you verify

Already verified by me, headless, on the exact build the launcher uses:

- the Round 5C turretTick fix is in the source **and** the compiled classes (crash battery:
  20/0 — old code fails 11/9; HeadlessTest 1397/0; Fix1 20/0; Fix2 13/0)
- the disposable world boots the real game: world restored, player restored, the test
  turret re-energizes from the saved data through the game's own grid scan, 90 s of play
  with **zero frame-crash entries**

**Not** verified by me — my sandbox has no display and no GPU, and I do not claim it:

- the interactive gameplay itself. That is your part: run it on the native desktop. If the
  `[GL]` summary line says `llvmpipe` / `softpipe` / `software`, you are not on the real GPU —
  run it again from the desktop session.

If the scenario passes on your machine (no repeated `turretTick` errors in the log, turrets
keep tracking, dropping and re-acquiring targets), Round 6A is complete and STRATA is ready
for its first real gameplay session.
