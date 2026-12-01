# STRATA — PLAYABLE BUILD (v5.3, Playability Lockdown complete)

Full voxel game. Every defect group from the lockdown is fixed and gated by the
automated test suite: **1025/1025 checks green**, plus real-OpenGL boot gates
(`GL debug errors: 0`) and a live 45 s run with EXIT=0.

---

## Requirements

| | |
|---|---|
| **Java** | 21 or newer (free: <https://adoptium.net/temurin/releases/?version=21>) |
| **OS** | Windows 10/11 or Linux (natives for BOTH are bundled in `lib/`) |
| **GPU** | Anything with OpenGL 4.5 / modern drivers (integrated graphics OK) |
| **Disk** | ~100 MB (world saves stay tiny — chunks regenerate from seed) |

## How to start

**Windows:** double-click `PLAY_WINDOWS.bat` (this folder).
It finds Java, checks the version, launches the game and keeps the window open
with the error if anything goes wrong.

**Linux / macOS:** run `./play-linux-mac.sh` in a terminal
(`chmod +x play-linux-mac.sh` once if needed).

You can also start it by hand from this folder:

```
Windows:  java -Xmx3G -cp "build\classes;src\main\resources;lib\*" bf.Main
Linux:    java -Xmx3G -cp "build/classes:src/main/resources:lib/*" bf.Main
```

First boot compiles shaders — give it ~30 seconds before the title appears.
It never needs the internet and never installs anything; deleting the folder
removes it completely.

## Controls (rebindable — stored in `controls.json`)

| Action | Key |
|---|---|
| Move | `W` `A` `S` `D` |
| Jump | `Space` |
| Sprint | `Shift` (left or right) |
| Sneak | `C` |
| Dodge | `Q` |
| Attack / break | Left mouse |
| Use / place | Right mouse |
| Pick block | Middle mouse |
| Inventory | `E` |
| Hotbar slots | `1` … `9` (plus mouse wheel) |
| Toggle fly (Creative) | `F` |
| Creative fast-down | `Shift` while flying |
| Chisel form (cycle) | `V` or `G` |
| Rotate shape orientation | `R` |
| Block mode | `B` |
| Heal | `N` |
| Lantern | `L` |
| Visor | `K` |
| Rewind | `Z` |
| Step assist | `X` |
| Gamemode toggle | `M` |
| Console / commands | `T` (try `/tp landmark`) |
| Pause | `Esc` |
| HUD hide / screenshot / debug | `F1` / `F2` / `F3` |
| Fullscreen | `F11` |

## What was fixed in this build (the Playability Lockdown)

- **Group 1 — engine/**: world-collapse crash disabled, black-render fix,
  async chunk loading (~85 ms vs ~995 ms stalls), water-curtain rendering,
  OpenAL audio.
- **Group 2 — player/**: inventory click hitboxes match what is drawn
  (pickup / place / merge / swap / return all real), hotbar 1-9 + wheel stays
  in sync, first-person hand draws empty hand / block / tool / weapon with a
  swing animation (real draw-call gate), Creative `Shift` descends, hostile AI
  never targets a Creative player, Alt/Esc conflicts removed.
- **Group 3 — building/**: `V`/`G`/`R` shape switching is explicit and shown
  on the HUD (`FORM: STAIR · ORIENT 2 …`), 40-placement regression proves no
  silent shape drift, structure stamping intact with sockets + interior
  lighting, enemy machine circuits powered through ElectricalSystem.
- **Group 4 — world/**: 4-Strata regions with a live `STRATUM n · NAME` HUD
  badge, ≥32-block seamless transition bands, boss spawns visibly with a 96 m
  health bar and a 3D world-space arrow pointing to it, Codex two-column UI +
  quest tracker, `/tp landmark` stamps the destination fully before you arrive
  on a safe deck.

## Troubleshooting

- **Crash on start** → read `crash.log` in this folder (the .bat keeps the
  window open so you can copy the error).
- **Weird blocks / shaders** → delete the `shader_cache` folder and restart;
  it rebuilds automatically.
- **Broken controls** → delete `controls.json`; defaults come back next boot.
- **Saves** live in `saves/strata.db` (SQLite). Copy that file to keep a world.

## For developers

- Source: `src/main/java/bf/**`, assets: `src/main/resources`.
- Rebuild: `javac -cp "lib/*" -d build/classes @sources.txt` (Java 21).
- Test gate: `bf.debug.HeadlessTest` (1025 checks).
- Fix history: `GROUP1_REPORT.md` … `GROUP4_REPORT.md`, `GROUP6_REPORT.md`.
