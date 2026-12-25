# STRATA — R34 INSTALL README

## What you received

- **`STRATA_R34_FULL_GAME.zip`** — the complete game tree. One file. No parts.
- **`R34_ROUND_REPORTS.zip`** — the sectioned report set (round report,
  SFX/VFX status, install README, SHA256SUMS).

## Requirements

- JDK/JRE 21 (Temurin 21.0.13 tested). On Windows, Oracle/OpenJDK 21 works.
- The bundled `lib/` jars (LWJGL 3.3.3, JOML, gson, sqlite, brigadier) —
  nothing else to install. Linux/macOS need an X11/Wayland session (GLFW)
  and OpenAL (bundled natives cover linux; macOS/Windows users use the
  platform LWJGL natives swap described below).

## Build (verbatim operator procedure — run on the shipped zip before delivery)

```bash
unzip STRATA_R34_FULL_GAME.zip -d MinecraftClone
cd MinecraftClone
mkdir -p build
find src/main/java -name '*.java' > build/.sources.txt
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt
# 0 errors expected
```

Windows (PowerShell):

```powershell
Expand-Archive STRATA_R34_FULL_GAME.zip -DestinationPath MinecraftClone
cd MinecraftClone
md build
dir /s /b src\main\java\*.java > build\.sources.txt
javac -encoding UTF-8 -d build\classes -cp "src\main\resources;lib\*" @build\.sources.txt
```

## Run

Linux/macOS:

```bash
sh play-linux-mac.sh
```

Windows: double-click `PLAY_WINDOWS.bat`.

Manual:

```bash
java -cp "build/classes:src/main/resources:lib/*" bf.Main
```

## The headless verification battery (no GPU needed)

```bash
# from the repo root's PARENT (any dir), or use the shipped runner:
sh scripts/run_headless.sh
# expected final line: === HEADLESS TEST: 2537 passed, 0 failed ===
```

The runner executes in a guarded scratch dir so your real save in `saves/`
is never touched.

## What's new in R34

1. **Monolith Rig UI v6.0** — the full design-system port (Cinzel / Space
   Grotesk / JetBrains Mono tri-voice, basalt glass + brushed brass + pale
   gold + strictly-reserved abyssal cyan, chamfered panels, iron wells,
   stratigraphic gauge, command rails, tab-ribbon app shell on every overlay,
   v6 combat HUD palette).
2. **The native-head asset bundle imported** — 84 weapon/rig models (exact
   box recovery), 8 material tiles, held-art refresh for all 9 wired mk rigs,
   the R24 "pending-asset" ladder lane RESOLVED.
3. **One-zip delivery** — the R33 overlay-manifest compile failure is
   structurally impossible now (full tree, extraction-tested).

## Notes

- First boot compiles nothing; classes are prebuilt only if you also shipped
  `build/classes` — this zip does NOT (build it with the 4 commands above).
- `saves/` is created on first run. Delete it for a factory reset.
- Settings live in `settings.json`; rebinding in-game (Controls screen).
- If the native UI bridge (`lib/native/libstrata_rml.so`) is missing on your
  platform, rebuild from `native/rmlui_bridge.cpp` (see
  `native/` and `MINECRAFTCLONE_IMPORT_CONTRACT.md`), or run with the UI
  disabled — the engine falls back to its immediate-mode HUD.
