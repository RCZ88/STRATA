# STRATA R33 — INSTALL (one single full ZIP; the chunk era is over)

## What this package IS

ONE complete, drop-in ZIP of the entire STRATA project:

```
STRATA_R33_FULL.zip
├── src/main/java/       all 279 Java sources (compiles with 0 errors)
├── src/main/resources/  shaders, RmlUi production documents, fonts, boxmodels,
│                        flora, machines.json, attacks.json, water regions ...
├── lib/                 the 14 runtime jars (LWJGL 3.3.3, JOML, gson,
│                        brigadier, sqlite-jdbc + natives)
├── native/              the RmlUi JNI bridge build
├── design/              the design system (tokens, kit generator sources)
├── docs/                round designs incl. R33B_ENGINE_ROUND_DESIGN.md
├── scripts/             headless gate, GLGate runners, generators
├── R33_ROUND_REPORT.md  the full round report (every claim cites its check)
├── R33_README_INSTALL.md  this file
└── settings.json / controls.json / play scripts
```

## Install (drop-in)

1. Back up nothing — this ZIP is the WHOLE project. Unzip over a fresh
   directory (or over your copy; there are no partial-file hazards because
   every file ships).
2. JDK 21 required.
3. Compile exactly like the gate does:
   ```
   find src/main/java -name '*.java' > build/.sources.txt
   javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt
   ```
   Expected result: **0 errors** (deprecation/unchecked NOTES are warnings).
4. Run: `sh play-linux-mac.sh` (or `PLAY_WINDOWS.bat`), or headless:
   `sh scripts/run_headless.sh` → **2532 passed, 0 failed**.
5. GLGate (needs Xvfb): `sh scripts/r30/run_glgate_res.sh 1280 720`.

## If a symbol ever "cannot be found" again

It cannot come from this package — every referenced class ships inside it.
If you see it, a stale file survived an overlay: delete the directory and
unzip this ZIP fresh. Report anything else and it gets fixed in-round.

## This round's new toggles

- Settings > Graphics > **Rain wetness & puddles** (live; `BF_WET_OFF=1` kill switch)
- Kill switches added: `BF_GI_FULLUPLOAD=1` (revert to full GI uploads)
- Dodge verbs on the stick: neutral/back = backstep, strafe = side dodge,
  forward = roll, sprint+forward = slide evade, Q-hold = roll.
