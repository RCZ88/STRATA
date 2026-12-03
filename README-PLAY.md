# STRATA — PLAYABLE BUILD (v5.4, G7 playtest batch)

Full voxel game. Every defect group from the lockdown plus the G7 playtest
batch is fixed and gated by the automated test suite: **1119/1119 checks
green**, plus real-OpenGL boot gates (`GL debug errors: 0`) and a live run
with EXIT=0.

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
It finds Java, checks the version, sets the Windows **high-performance GPU
preference** for `java.exe` (hybrid Intel+NVIDIA laptops then run on the
NVIDIA card, not the Intel iGPU), launches the game and keeps the window open
with the error if anything goes wrong.

**Linux / macOS:** run `./play-linux-mac.sh` in a terminal
(`chmod +x play-linux-mac.sh` once if needed).

You can also start it by hand from this folder:

```
Windows:  gradlew.bat classes processResources
          java -Xmx3G -cp "build\classes\java\main;build\resources\main;src\main\resources;lib\*" bf.Main
Linux:    ./gradlew classes processResources
          java -Xmx3G -cp "build/classes/java/main:build/resources/main:src/main/resources:lib/*" bf.Main
```

The launchers run that build step for you. Do **not** launch from the old
`build/classes` tree — it is a stale manual-javac output and silently runs
old code without the current UI, bosses, terrain or render fixes.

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
| Toggle fly (Creative) | `F` or double-tap `Space` |
| Creative fly sprint | `Shift` + `W` while flying |
| Creative fast-down | `C` while flying (or `Shift` with no `W`) |
| Free mouse pointer | `Alt` (press again, or click, to recapture) |
| Chisel form (cycle) | `V` or `G` |
| Rotate shape orientation | `R` |
| Block height offset | `Y` / `T` (while shaping) / `Alt+Wheel` |
| Exit build mode (reset to cube) | `X` or `Esc` |
| Step assist | `O` |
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
- **Group 5 — live-playtest**: settings persist + apply the same frame,
  `/gamemode` `/time set 1740` `/tp stratum 1-4` `/canvas` commands, every
  entity has a spawn egg, the four anchor bosses render + animate at
  monumental scale with a tether-shield fight, a validity-colored 3D build
  ghost + visual shape strip, stair corner stitching, top-down deterministic
  water, regional Strata surfaces/flora with zero float, and the 55-piece
  armor import (right-click to equip).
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
- **Runs on the wrong GPU** → run the game through `PLAY_WINDOWS.bat` (it sets
  the Windows `GpuPreference=2` high-performance preference for java.exe), or
  use in-game `Settings → GRAPHICS → PREFERRED GPU + APPLY` and restart. The
  `ACTIVE GPU` row at the top of the Graphics tab always shows what OpenGL is
  actually using.
- **Settings do not respond / clicks land next to buttons** → fixed in v5.4
  (mouse coordinates were in window units while the UI hit-tests ran in
  framebuffer pixels — on Windows 125/150% display scaling every click missed).
  Slider thumbs also DRAG now (they were click-to-set only before).
- **Quality silently dropped** → fixed in v5.4: once you pick a preset in
  `Settings → GRAPHICS → QUALITY PRESET` it is respected for the whole session
  (no more silent auto-downgrades); fresh installs on a discrete GPU start at
  HIGH.

## What is new in v5.4 (the G7 playtest batch)

- **Settings actually work**: HiDPI click fix, live slider dragging, persisted
  render scale, resolution reset through one choke point.
- **Resolution + aspect ratio**: the window opens at your monitor's native
  resolution (Full HD or better when available) and `Settings → GRAPHICS` now
  has WINDOW ASPECT (monitor / 16:9 / 16:10 / 21:9 / 4:3) + RESOLUTION rows
  that apply immediately and persist.
- **Machines**: the `machines=0` worldgen race is fixed (stamped machines are
  discovered now), every machine got its own size (`visualScale`), and
  RIGHT-CLICK opens a real MACHINE PANEL with live power status, input/output
  buffers, recipe progress and the machine's own operating instructions.
- **Bosses**: `worldgen/bosses.json` is the data catalog for every boss (stats
  tuned as data), and a missing rig can never render invisible anymore — a
  placeholder animated rig takes over. Boxmodel bosses flash white when hit.
- **Console**: UP/DOWN always walk history with wrap-around, TAB cycles the
  autocomplete popup (which now scrolls with the selection), the mouse wheel
  and PgUp/PgDn scroll the log, and keys auto-repeat.
- **Inventory**: ESC is the only key that closes it (E types into search), and
  the hotbar row inside the inventory shows the same hover stat card.
- **Lighting**: torch-tier lights went from level 7 to 10, the block-light
  curve is far brighter, gloom darkening is softer, and the relight queue
  drains adaptively (the 39k backlog is gone).
- **Shadows**: the sun interpolates per frame and the night flip is now a
  continuous sweep — no more 20 Hz shadow stepping or the dusk 180° jump.
- **Teleport**: `/tp stratum 1..5` resolves points that truly classify as the
  requested stratum (S3 trench wedge included) with autocomplete.
- **Combat**: trauma-based screenshake, data-driven projectile pipeline
  (`projectiles.json`: swept collision, ricochets, pierce, sticky pins,
  implosion AoE), and the 10 STRATA region weapons (`weapons.json`) with the
  MK I → IV lathe reforge ladder (press G at the Arc Calibration Lathe).
- **Water**: an always-active hydrodynamics velocity field (swell orbits +
  Stokes drift + river gradient + ambient drift floor) with quadratic
  relative-velocity drag, and procedural Minnaert bubble audio (no WAV loops).

## For developers

- Source: `src/main/java/bf/**`, assets: `src/main/resources`.
- Rebuild: `./gradlew classes processResources` (Java 21). The launchers do this
  automatically; the old `javac -d build/classes` path is stale and unsupported.
- Test gate: `bf.debug.HeadlessTest` (1119 checks).
- Fix history: `GROUP1_REPORT.md` … `GROUP4_REPORT.md`, `GROUP6_REPORT.md`,
  `GROUP7_REPORT.md`.
