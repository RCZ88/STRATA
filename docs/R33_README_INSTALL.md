# STRATA R33 — INSTALL (drop-in overlay)

    WHAT THIS IS: the R33 "LAMPWORK" UI system round — the operator's
    two UI mockups implemented as the game's UI system (with the design
    critique applied: everything the mockups did wrong was fixed, not
    copied), plus the R32 continuation performance work (relight
    coalescing + the live relight_dropped metric).

## INSTALL (the drop-in contract)

1. Extract `STRATA_R33_OVERLAY.zip` OVER your existing STRATA install
   (the R30+ tree: blockforge/ layout). Replace when asked. Every
   changed file and every new file is inside; nothing else is needed.
2. Delete your old `build/` folder OR just run the launcher — the
   self-healing launcher rebuilds (`javac`) if the class integrity
   check fails, and the tree changed this round, so a rebuild WILL
   happen. Use `PLAY_WINDOWS.bat` / `play-linux-mac.sh` as always.
3. Your `settings.json`, `gpu_prefs.json`, `controls.json`, `saves/`,
   and `strata.db` are YOURS — this zip deliberately does not contain
   any of them (the R32 lesson: shipping settings.json would silently
   flip your chosen crisp-texture setup).

## WHAT YOU WILL SEE

- The whole interface speaks the new language: warm bone text, the
  lamp-gold selection glow on inventory slots, notched-corner panels
  with brass corner rivets, Marcellus display serif on titles and the
  main-menu wordmark (STRATA with the lamp A + AURELIA-IX subtitle),
  the left-heavy dark scrim behind the main menu and pause, the five
  strata-sector diamonds rail on the left edge of every workspace
  screen, cyan live-current toggles, and the v3 HUD colors in game
  (health/stamina/armor bars, boss band).
- SETTINGS > GRAPHICS has a new row: "Reduce interface motion" (OFF by
  default) — flips the whole UI to motionless (no flow pulses, no
  hover transitions) the same frame, for motion accessibility.
- Under the hood: relight jobs are coalesced (a cell queued twice is
  processed once — less redundant lighting CPU during edit storms),
  and the bench CSV's relight_dropped column is now a real metric.

## VERIFY IT TOOK (optional)

- The pause + main menu BUILD line reads **STRATA R33**.
- Boot log: `[r22] font load` lines now include Marcellus; the
  `[atlas] sampler-proof tier=CRISP(0) albedo mag=9728(ok)` line still
  prints (the NO BLUR law).
- Settings graphics tab: 16 rows (the new registry schema of 44).

## WHAT'S INSIDE (summary)

Changed: 8 Java sources (Hud palette, SettingsRegistry row, RmlUi
font/model/push, Screens stamp, World relight coalescing, HeadlessTest
+ R14Checks pins, BenchMode metric), the regenerated strata.rcss +
its src token source, the repainted kit.png/strata-band.png atlas, all
15 RmlUi documents (the class law everywhere; rails/scrims/wordmark
where designed), fonts/MANIFEST.txt, gen_design.py.

New: Marcellus-Regular.ttf (OFL), the recreated design token source
(design/rmlui_design/00_design_system/tokens.css), R33Checks.java (28
new battery pins), this doc set, the evidence set (3-resolution gate
logs + captures, bench CSVs, the 2514/0 battery log, KitBudgetProbe).

Full per-file SHA256 list: MANIFEST_R33.txt inside the zip.
