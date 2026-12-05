# STRATA v5.6.3 - FULL GAME PLAYABLE

## What is new in v5.6.3 (read this first)

1. **SELF-HEALING LAUNCHER - the NoClassDefFoundError boot crash is structurally
   impossible now.** A partially-copied install is detected before boot (every
   class is load-checked; `./play-linux-mac.sh --verify` checks every file
   against the shipped SHA-256 manifest) and automatically repaired by
   rebuilding from the shipped source. See PATCH_NOTES.md.
2. **"EVERYTHING THE SAME RED TEXTURE" FIXED AT THE ROOT.** The red/magenta flat
   world was the emergency debug tile that appeared when an old trimmed
   `blocks.json` (written by a pre-v5.6.2 registry-save bug) shadowed the
   packaged art. Such a file is now moved aside automatically and the real,
   verified art loads: 461 atlas layers, 12,475 distinct colors, 0 debug tiles.
   `./play-linux-mac.sh --atlas atlas.png` prints the audit and a contact sheet.
   Mobs/machines stay colored-cuboid rigs by design (no PNG skins) - surface
   detail is shader-generated.
3. **CANON CONTROLS (Track 1).** LEFT CTRL = sprint (+flight boost), LEFT SHIFT =
   crouch / descend while flying, SPACE = jump / ascend while flying. Old
   controls files migrate automatically; custom binds are preserved.
4. **`docs/` AI handoff pack.** `STRATA_ENGINE_STACK.md` (verified stack map)
   and `STRATA_120FPS_OPTIMIZATION_REPORT.md` (bottlenecks + frame budgets +
   prioritized 120 FPS backlog) - upload these into any AI session before
   planning engine work.

## What is new in v5.6.2

1. **BOOT CRASH FIXED** (trimmed blocks.json round-trip + packaged texture
   recovery + atlas bake guard; 8-digit #RRGGBBAA color parse fix).
2. **WEATHER SYSTEM**: clear/rain/storm auto-cycle, GPU rain streaks, lightning
   + thunder, weather persists in the save.
3. **WEATHER + TIME COMMANDS**: `/weather clear|rain|storm [min]|cycle|next|status`,
   `/time freeze|unfreeze|speed|set|add|day|noon|night|status`, TAB-completed.
   F3 shows the WEATHER/TIME telemetry line.

## What is new in v5.6.1

1. Boot guard for corrupt local blocks.json. 2. UI mouse fixes (machine/lathe
panels free the cursor). 3. Boss distance-despawn + night visibility fixed.
4. Machine animations when powered. 5. Invisible-chunk-on-break fixed
(build-then-swap uploads). 6. `/time /gamemode /difficulty /rd /brightness`.
7. Graphics presets decoupled from resolution; bloom LOW/HIGH; default preset
MEDIUM. 8. Worldgen: more land, anchored trees, domain-warp terrain. 9. Settings
scroll direction fixed.

## What is new in v5.6

1. machines=0 fixed (negative-coordinate packing). 2. Per-machine visualScale.
3. Brighter light blocks. 4. Budgeted relight drain (383k -> 0 in ~25 s).
5. All 8 bosses verified rendering (automated pixel-diff). 6. Machine UI with
[E] prompts; settings rows verified via the real click path. 7. NVIDIA GPU
selection (PLAY_WINDOWS.bat + `/gpu verify`). 8. `/fix all`; async save writer.

## Requirements

| | |
|---|---|
| **Java** | 21 or newer (free: <https://adoptium.net/temurin/releases/?version=21>) - a JDK also enables auto-repair |
| **OS** | Windows 10/11 or Linux (natives for BOTH bundled in `lib/`) |
| **GPU** | Anything with OpenGL 4.5 (integrated OK; `/gpu verify` reports yours) |
| **Disk** | ~100 MB |

## How to start

**Windows:** double-click `PLAY_WINDOWS.bat`.
**Linux / macOS:** `./play-linux-mac.sh` in a terminal.

```bash
./play-linux-mac.sh --rebuild     # force a clean rebuild from source (needs JDK)
./play-linux-mac.sh --verify      # check every file against the shipped manifest
./play-linux-mac.sh --atlas a.png # dump all block textures + a color audit
```

By hand: `java -Xmx3G -cp "build/classes:src/main/resources:lib/*" bf.Main`
(Windows uses `;` between classpath entries).

Rebuild manually:

```
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" \
      $(find src/main/java -name "*.java")
```

## Controls (canon law)

| Input | Ground | Flying |
|---|---|---|
| **LEFT CTRL** | sprint | sprint (speed boost) |
| **LEFT SHIFT** | crouch | descend (-Y) |
| **SPACE** | jump | ascend (+Y) |
| W A S D | move | move |
| F | toggle fly (creative) | toggle fly |
| E / T / G | inventory / console / guide | |
| F3 / F2 / F9 | perf overlay / screenshot / perf dump | |

## Console commands worth knowing

- `/weather storm 5`, `/weather status`, `/weather next`, `/time freeze`, `/time speed 5`
- `/gpu verify`, `/fix all`, `/regions`, `/tp region|landmark|stratum|x y z`
- `/boss <id>`, `/spawn boss ophir`, `/fov 55..110`, `/preset low..ultra`,
  `/rd 2..32`, `/bloom`, `/brightness`, `/keybind list`
- F3 perf overlay (WEATHER/TIME line included), F2 screenshot

## What is still open (honest audit)

See `SPEC-AUDIT.md` and `docs/STRATA_120FPS_OPTIMIZATION_REPORT.md`.
Headlines: render interpolation between 20 TPS ticks is not built yet (motion
steps at 20 Hz on high-FPS displays); fpsLimit/adaptive vsync/FramePacer not
built; the v6.0 geomorphology spec (2-stage curl warping, asymmetric
multifractal, 3-state hydrodynamics tuning) is not built; the idealized
"entity_lut 12-LUT shader / Yoga .ui.json / ui_uber.frag" canon stack is a
target design, not current code (see the CANON DELTA notes in the stack doc).

## Saves

Worlds persist in `saves/strata.db` (SQLite). Updates never touch your saves.
