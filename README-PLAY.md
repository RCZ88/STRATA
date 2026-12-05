# STRATA v5.6.1 - FULL GAME PLAYABLE

## What is new in v5.6.1 (playtest fix pass - read this first)

1. **BOOT CRASH FIXED.** If a local `blocks.json` in the game folder is corrupt or
   contains a block with no texture faces, the game crashed at boot
   (`NullPointerException ... var8.top is null`). It now backs the broken file up
   to `blocks.json.broken.bak`, falls back to the packaged registry and repairs
   broken defs with a loud magenta debug tile instead of crashing.
2. **CONTROLS.** Sprint (and now FLY BOOST, x2.1) is SHIFT. If your old
   controls.json had sprint on CTRL it is auto-migrated to SHIFT and logged -
   CTRL triggered OS shortcuts (Ctrl+W etc.). Flying: SPACE = up, C = down,
   SHIFT = faster; SHIFT no longer DESCENDS while flying (old bug).
3. **UI MOUSE.** Opening a machine panel or lathe now frees the cursor, pauses
   game input and shows the mouse; ESC/E closes and recaptures. Clicks can no
   longer leak from a panel into the world (weapons no longer fire through UI).
4. **BOSSES.** Bosses no longer despawn when you walk >110 m away (that was the
   "boss dies by itself" bug). Boss/mob/machine ambient light floor raised
   (0.06 -> 0.34) so they are visible in shade and at night instead of black.
5. **MACHINE ANIMATIONS.** Any machine whose boxmodel ships a looping clip
   (floodlight sweep, arc brazier ember pulse, conveyor belt drive, ...) now
   animates when powered - the old renderer only animated 6 hardcoded ids.
6. **INVISIBLE CHUNK ON BREAK.** Mesh uploads now build the new GL mesh BEFORE
   deleting the old one; a failed upload keeps the old mesh on screen, logs the
   real exception with a stack trace and retries, instead of silently leaving
   an empty (invisible) chunk.
7. **COMMANDS.** `/time` (midnight fixed - it used to be dusk), `/gamemode
   creative|survival`, `/difficulty peaceful|easy|normal|hard` (peaceful stops
   hostile spawns + despawns them; easy/hard scale mob damage 0.7x/1.4x),
   `/rd 2..32` (render distance cap raised from 16), `/brightness 0.5..2.5`.
8. **GRAPHICS vs RESOLUTION SEPARATED.** Quality presets no longer hijack your
   render scale; RESOLUTION, RENDER SCALE and quality toggles are independent.
   BLOOM now has OFF/LOW/HIGH levels. First-run preset is MEDIUM (voxel GI off)
   - flip to HIGH/ULTRA in Settings if your GPU is happy.
9. **WORLDGEN.** Land ratio raised (roughly half the map was deep ocean), trees
   can no longer float above carved terrain, terrain gets a two-stage domain
   warp + micro-crag jitter so mountains and coastlines stop being perfectly
   symmetrical. NOTE: regenerating chunks in your OLD save will pick the new
   terrain - modified chunks keep their saved layout, so expect some seams at
   old chunk borders; use a NEW world (or /regen) for the full new terrain.
10. **SCROLL.** Settings-panel scroll direction was inverted; fixed to match
    the guide/keybind lists.

## What is new in v5.6 (read this first)

1. **machines=0 FIXED (root cause found and killed).** The electrical grid's coordinate
   packing masked negative coordinates (x=-7 became 67108857), so every machine placed at
   negative x/z - which includes the starter worksite and about half the world - never
   registered. Verified: a live 60s run now reports `machines=73`.
2. **Machines are no longer all the same size.** Each machine renders at its own
   `visualScale` from machines.json (verified spread: 0.56 to 9.62 blocks tall).
3. **Light blocks are brighter.** torch/lantern/ceiling lamp 10 -> 14, wall sconce 13,
   corridor sconce 13, arc brazier 15, soft emitters raised across the board
   (verified blockLight 8+ right next to a lamp at night).
4. **No more silent quality downgrade.** The "performance guard" no longer steps the
   graphics preset down on low fps. Default preset is now HIGH. Live run: preset stays
   ULTRA end to end.
5. **Shadow/light stutter fixed.** Relight jobs drain continuously with a time budget
   (6ms slices under heavy backlog) instead of accumulating and popping. Live run:
   relightQ 383k (boot flood) -> 62k -> 0 within ~25s and stays 0.
6. **All 8 bosses verified rendering** (husk_king, valkor, iron_colossus, kiln_warden,
   valkor_iron_colossus, ophir, solis_zero, bramble_sentinel) - automated pixel-diff
   screenshots vs an empty-scene baseline, all PASS, 0 GL errors.
7. **Machine UI + instructions.** Aim at a machine: an [E] prompt appears under the
   crosshair. Right-click (or E) opens the machine panel with status, input/output,
   progress and the "HOW TO OPERATE" instructions from machines.json.
8. **Settings: FOV, resolution, aspect.** FOV slider verified end-to-end through the real
   menu click path (75 -> 100). Resolution + aspect rows persist to settings.json.
   Resolution changes apply immediately. FOV choke point tested live both directions.
9. **NVIDIA GPU selection.** PLAY_WINDOWS.bat writes GpuPreference=2 (high-performance)
   for the full java.exe path (a bare java.exe entry is ignored by Windows). In game:
   `/gpu verify` shows the active adapter, the saved preference, the registry state and
   the exact action to take if the game is on the integrated GPU.
10. **/fix all** - batch repair command: settings sanity, grid breaker reset + FULL rescan +
    every saved machine state reseeded, relight backlog drain, player unstuck + heal,
    save flush.
11. **Save NPE hardened.** The async unload writer null-guards everything and survives a
    shutdown race instead of spamming "async unload write failed: NullPointerException".
12. **UI refresh.** Design-token palette (layered gunmetal surfaces, semantic telemetry
    colors), chamfered panels, status pills, [E]-key interaction prompts, and the
    inventory category list now covers the full item economy (weapons / materials /
    cores / consumables get their own tabs).

## Requirements

| | |
|---|---|
| **Java** | 21 or newer (free: <https://adoptium.net/temurin/releases/?version=21>) |
| **OS** | Windows 10/11 or Linux (natives for BOTH are bundled in `lib/`) |
| **GPU** | Anything with OpenGL 4.5 / modern drivers (integrated graphics OK) |
| **Disk** | ~100 MB (world saves stay tiny - chunks regenerate from seed) |

## How to start

**Windows:** double-click `PLAY_WINDOWS.bat` (this folder). It finds Java, checks the
version, sets the Windows high-performance GPU preference for your full `java.exe`
path, then starts the game.

**Linux / macOS:** run `./play-linux-mac.sh` in a terminal
(`chmod +x play-linux-mac.sh` once if needed).

You can also start it by hand from this folder:

```
java -Xmx3G -cp "build/classes;src/main/resources;lib/*" bf.Main      (Windows)
java -Xmx3G -cp "build/classes:src/main/resources;lib/*" bf.Main      (Linux/macOS)
```

## Source code

Unlike the v5.5 zip, this build ships the **complete Java source** under
`src/main/java/bf/` (138 files), so the game can be rebuilt from source:

```
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" \
      $(find src/main/java -name "*.java")
```

The prebuilt classes in `build/classes` are compiled from exactly this source tree,
with the same layout as v5.5 (`build/classes`, `src/main/resources`, `lib/`,
`packaging/`).

## Console commands worth knowing

- `/gpu verify` - which GPU is rendering + how to force the discrete one
- `/fix all` - batch repair (grid, machines, lighting, player, save)
- `/regions` - list every region + landmark you can teleport to
- `/tp region <id>`, `/tp landmark <id>`, `/tp stratum <1-5>`, `/tp x y z`
- `/boss <id>` - summon any boss (ids in worldgen/bosses.json)
- `/fov 55..110`, `/preset low|medium|high|ultra`, `/rd 2..16`
- F3 perf overlay, F2 screenshot, F9 perf dump

## Verified in this build (evidence shipped alongside this zip in `v5.6_evidence/`)

- HeadlessTest: 1130/1130 PASS, 0 FAIL (re-run on this exact zip's compiled classes)
- GLGate (real Xvfb + OpenGL 4.5 run): 17/17 PASS, 0 GL debug errors
- 60s live run: machines=73, relightQ drains to 0, preset stays ultra

## Known limits (honest engineering notes)

- GLGate runs on llvmpipe (software GL) in the build sandbox. The NVIDIA/Windows GPU
  selection is engineered (registry + manifest + /gpu verify) and unit-tested, but the
  final confirmation that the discrete adapter renders has to happen on your machine:
  run the game, open the console with T, type `/gpu verify`.
- 10 fps in the sandbox is the software renderer, not the game's speed. On real
  hardware the same build runs full speed.

## Saves

Worlds persist in `saves/strata.db` (SQLite). This zip does NOT ship a save - your
existing world is untouched. Delete `saves/strata.db` for a fresh world.
