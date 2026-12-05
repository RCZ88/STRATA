# STRATA v5.6.3 - PLAYER CHECKLIST (2 minutes)

## After installing the patch

- [ ] Game boots straight into the world (first boot after the patch may spend
      ~20-40 s doing a ONE-TIME class rebuild - the launcher says so; that is
      the self-healing repair, not a freeze).
- [ ] The world is FULLY TEXTURED - grass, stone, wood, ores all different.
      (If you ever see one flat red/magenta color again: run
      `./play-linux-mac.sh --atlas atlas.png` and check the printed audit -
      it should say "0 debug tiles" - then send me the output.)
- [ ] Sprint: hold **LEFT CTRL** while running - speed boost, also while flying.
- [ ] Fly (F, creative): **SPACE** climbs, **LEFT SHIFT** descends, no drift
      when neither is held.
- [ ] F3 shows the perf line incl. `WEATHER ... TIME ...`.
- [ ] `/weather storm 3` -> rain + lightning within seconds.
- [ ] `/boss husk_king` (or any of the 8) -> spawns and renders.
- [ ] Machines animate while powered (floodlight sweep, conveyor...).
- [ ] `/fix all` still runs clean.

## If boot fails

1. `./play-linux-mac.sh --rebuild` (needs a JDK - Adoptium 21).
2. `./play-linux-mac.sh --verify` -> if files are MISSING, re-extract the FULL
   v5.6.2 zip over the folder first, then re-apply this patch.
3. Still stuck: send `crash.log` + the terminal output.

## For AI-assisted engine work

Upload `docs/STRATA_ENGINE_STACK.md` and
`docs/STRATA_120FPS_OPTIMIZATION_REPORT.md` into the AI session FIRST - they
contain the verified stack map, the canon-vs-reality deltas, and the prioritized
optimization backlog.
