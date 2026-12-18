# STRATA Engine Stack Reference (v5.6.3)

> **Purpose.** This file is a self-contained, factual map of the STRATA engine as it
> exists in this repository RIGHT NOW. It is written to be pasted into a fresh AI
> session so that AI can plan work (optimization, refactors, features) against the
> real code instead of against assumptions. Every class name, count, binding and
> path below was verified against the tree on 2026-12-05 (v5.6.3, HeadlessTest
> 1165/1165, GLGate 17/17).
>
> **Read this first if you were also given a "canon" prompt:** several canon/spec
> documents in circulation describe an idealized engine (e.g. "UBO binding 0 =
> CameraUBO, binding 1 = SunLightUBO", "entity_lut.vert 36-byte vertices", "port
> modes 0..6", "YogaLayoutLoader + ui_uber.frag single batch"). The sections marked
> **CANON DELTA** describe exactly where this repository differs from that ideal,
> so you never "fix" working code to match a spec it never implemented.

---

## 1. Runtime & Build Stack

| Component | Version / Detail |
| --- | --- |
| Language | Java 21 (source & target), no preview features, no modules |
| Entry point | `bf.Main.main` (`src/main/java/bf/Main.java`, ~2300 lines) |
| Window/GL | LWJGL **3.3.4** (`glfw`, `opengl` core profile 4.5 via `GL45C`), OpenAL audio, Yoga layout |
| Math | JOML 1.10.5 (`lib/joml-1.10.5.jar`) |
| JSON | Gson 2.11.0 (no records-binding; hand-rolled `Def`/`Tex` constructors) |
| Commands | Brigadier 1.0.18 (`bf.ui.BrigadierCommands`) |
| Persistence | SQLite JDBC 3.46.1.3 (`saves/strata.db`, WAL mode, async writer) |
| Natives | Linux + Windows natives both bundled in `lib/` (macOS runs off the same LWJGL jars if present) |
| JVM launch | `java -Xmx3G -cp "build/classes:src/main/resources:lib/*" bf.Main` (Windows: `;` separators) |
| Build | Plain `javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt` — no Gradle needed to RUN; the IntelliJ project uses Gradle `:bf.Main.main()` |
| Launcher | `play-linux-mac.sh` / `PLAY_WINDOWS.bat` — **self-healing** since v5.6.3 (see §7) |

### Source tree size
- **140** Java files under `src/main/java/bf/`, **293** compiled classes (incl. inner classes).
- **41** GLSL shader files under `src/main/resources/shaders/`.
- **112** `.boxmodel.json` rigs + **15** material manifests under `src/main/resources/boxmodels/`.
- **8** data manifests at resources root: `blocks.json`, `items.json`, `machines.json`,
  `recipes.json`, `weapons.json`, `projectiles.json`, `barks.json`, `relay_logs.json`.
- **8** files under `src/main/resources/worldgen/` (incl. `bosses.json`, structure/prefab data).
- **4** build templates (`src/main/resources/templates/*.json`).

---

## 2. Threading & Tick Model (verified in `bf.Main` main loop)

Single-process, one render thread + worker pools:

```
render loop (while !glfwWindowShouldClose)          [Main.java ~line 1226]
 ├─ glfwPollEvents
 ├─ frameDt = min(now - last, 0.1)                  // clamped, no spiral-of-death
 ├─ accumulator += frameDt
 ├─ while (accumulator >= 0.05 && ticksThisFrame < 3)   // FIXED 20 TPS, max 3 catch-up ticks
 │    ├─ player.tick()            (movement, physics, combat)
 │    ├─ world.tickFluid()        (3-state hydrodynamics queues)
 │    ├─ world.tickGravity()      (falling blocks)
 │    ├─ world.structural.tick()  (cantilever stress → fracture queue)
 │    ├─ world.electrical.tick()  (machine grid: power, recipes, telemetry)
 │    ├─ territory/camps/nightDebt/drawdown tick
 │    ├─ world.processRelights(3 | 8 | 24)  ← BUDGETED drain (backlog-scaled)
 │    └─ audio listener update, weather ambience
 ├─ renderer.renderFrame(...)      (terrain, water, entities, machines, particles, post)
 └─ glfwSwapBuffers
```

**CANON DELTA (interpolation):** there is **no render interpolation (`alpha`) yet** —
entities render at their current tick position, so 20 TPS motion is stepped at high
FPS. Adding `alpha = accumulator / 0.05` + `prev*` fields is the #1 listed task in
`docs/STRATA_120FPS_OPTIMIZATION_REPORT.md`.

### Worker pools (`bf.world.ChunkManager`)
- `strata-gen-N`: chunk **generation** pool, `max(1, min(4, cores/2 - 1))` threads.
- `strata-mesher-N`: chunk **meshing** pool, same sizing (SurfaceNets + ShapeMesher output into pooled buffers).
- Async SQLite writer thread for autosave batches (`bf.world.save.SaveManager`), build-then-swap mesh uploads (a failed GL upload keeps the previous mesh).
- Relight queue drained on a per-tick budget (see loop above) — a 383k-entry backlog clears in ~25 s without frame stalls.

### Timing / perf instrumentation
- `bf.debug.PerfTrace` (frame-phase timers), `bf.debug.PerfLogger` (writes `logs/perf_*.log`:
  `f=<fps> gpu=<ms> heap=… gc=…/…ms q=…/… hitch=true|false`), `bf.gfx.ProfilerOverlay` (F3/F4 HUD),
  `bf.debug.PhaseTimer`, `bf.debug.StallWatchdog` (boot/hitch watchdog — the inner class
  `StallWatchdog$QueueDepths` is why partial copy-paste installs crash with NoClassDefFoundError).

---

## 3. Rendering & Shader Pipeline

### 3.1 Shader inventory (`src/main/resources/shaders/`)
| Pass | Files |
| --- | --- |
| Terrain | `chunk.vert/frag` (+ `prepass.vert/frag` depth prepass for entities) |
| Water | `water.vert/frag` (GLSL underwater optics, refraction wobble via `post.frag`) |
| Entities/machines | `box.vert/frag` (boxmodel cuboids, PBR-lite + hurt flash), `boxprepass.vert/frag` |
| Shadows | `shadow.vert/frag` — CSM, 3 cascades (`bf.gfx.CascadeShadowSystem`, `SPLITS[]`) |
| AO/GI | `gtao.comp`, `gtao_blur.comp`, `rt.comp` (voxel-GI ray march vs 3D texture `uCol`), `rt_denoise.comp` |
| HDR/tonemap | `eye_histogram.comp`, `eye_adapt.comp` (exposure from authored TimeOfDay band), `bright.*` (bloom threshold), `blur.*`, `post.frag` |
| AA/upscale | `taa.vert/frag`, `easu.*` + `rcas.*` (FSR1) |
| Sky/weather | `sky.*`, `rain.vert/frag` (skylight-gated rain streaks) |
| UI/particles | `hud.*`, `particle.*`, `line.*`, `fullscreen.vert` |

All shaders share state through **UBO binding 0 = `GameplayStateUBO`** (std140,
`u_viewProj`, `u_cameraPos`, `u_sunDir`, `u_sunColor`, `u_time`, fog params, …)
and **binding 1 = `DynamicLightsUBO`** (socket-anchored floodlight/brazier lights).
`bf.gfx.ShaderUniformManager` feeds binding 0 once per frame.
**CANON DELTA:** the canon prompt calls these "binding 0 CameraUBO / binding 1
SunLightUBO" — in this repo they are one merged GameplayStateUBO (0) and
DynamicLightsUBO (1). Do NOT renumber; every shader hard-codes them.
Per-program `u_model`/`uVP` etc. remain classic uniforms via `bf.gfx.Shader`.

### 3.2 Block atlas (`bf.gfx.Atlas`) — how "textures" actually work
- Terrain art is **100% procedural or PNG-tile**, baked at boot into a **texture
  ARRAY** (`GL_TEXTURE_2D_ARRAY`, 16×16 per layer). Current bake: **461 layers**,
  **12,475 distinct colors**, 0 debug tiles (verified by HeadlessTest + `BootProbe atlas`).
- `blocks.json` entries carry a **paint recipe** per face: `{"paint":"speckle","base":"#3A3F45","accent":…, "spread":…, "seed":…}`.
  The paint word dispatches to one of ~40 hand-written painters in `Atlas.paint()` (speckle, planks, log_top, cobble, glass, ore, hazard, …) plus:
  - `"paint":"png","texture":"tiles/foo.png"` → 16×16 PNG loaded from resources (42 faces use this);
  - `"paint":"layers"` → stacked procedural layers (12 faces, e.g. stone strata);
  - per-material **companion layers** (`boxmodels/materials/*.json`) that bake
    albedo+metallic+roughness+normal channels for machine surfaces.
- The array uploads as THREE texture arrays: albedo (RGBA8), height (POM), and a
  material channel array (metallic/rough/normal) — see `bindChunkPhase7Textures`.
- **Robustness law (v5.6.2/v5.6.3):** a local `blocks.json` that is corrupt is
  backed up (`blocks.json.broken.bak`) and the packaged registry loads; one that
  parses but has NO texture data (the old trimmed REGISTRY_SAVE output — the root
  cause of the "everything is the same red texture" report) is **moved aside to
  `blocks.json.trimmed.bak`** so the packaged art always wins; a final
  `ensureTextures()` guard recovers any remaining missing face from the packaged
  resource and, as an absolute last resort, substitutes a loud magenta debug tile.
  `Atlas.bake()` can no longer NPE on any data file.

### 3.3 Entities & machines (`.boxmodel.json` pipeline, `bf.gfx.DesignBridge`)
- Rigs are data: `bones` (name/parent/pivot), `cuboids` (from/to, color or material
  word, rot, bone binding), `animations` → clips → tracks (`posX/Y/Z`, `rotX/Y/Z`,
  `scale`) with `t`-sorted keyframes. Units: **16 vox = 1 m**, `+Z` forward, ground Y=0.
- `DesignBridge.appendModel(...)` emits **13 floats/vertex** quads into a reused
  direct `FloatBuffer` (`entityMeshBuf`) — positions are bone-transformed on the CPU,
  faces between touching cuboids are culled (`faceCulled`), then
  `Renderer.uploadAccum(false, ...)` streams them. Machines draw through the same
  path with per-machine `visualScale` from `machines.json`
  (`Renderer.machineWorldHeight()`).
- **Materials are NOT PNG textures (CANON law):** cuboid colors come from a hex
  palette (`DesignBridge.HEX_PALETTE`, 12 named materials like `weathered_iron`,
  `brushed_brass`, `thermal_smelter`…) and `hexMaterial("#RRGGBB")` maps arbitrary
  hexes to the nearest entry. Surface detail is shader-side in `box.frag`
  (PBR-lite + hurt-flash + dynamic lights + fog). Legacy RGB-only rigs keep their
  albedo and inherit the nearest material profile — they are never mapped to terrain
  atlas tiles.
- Machine I/O faces are NOT in models; live port state would come from
  `ElectricalSystem.MachineState` at runtime.
  **CANON DELTA:** there is no `entity_lut.vert` 36-byte `BoxModelVertex`, no
  `strata.slotmap.v2` format field, and no in-shader LUT array yet — the canon
  "12-LUT entity shader" is a *target design*, not current code. Current boxmodel
  vertex format is the 13-float CPU-transformed quad described above.
- Mob rendering dispatch: `bf.gfx.MobRenderer` (per-mob-class branch →
  `Renderer.renderBoxmodelEntity`). Bosses are data-spawned from
  `worldgen/bosses.json` (8 defs) via `bf.entity.MobManager` (`/boss`, `/spawn boss`).
- Machine animations: any machine rig with a looping clip animates while powered
  (floodlight sweep, conveyor belt, …) — data-driven fallback in `Renderer`.

### 3.4 Post-processing chain (order matters)
depth prepass → opaque (chunk/box) with CSM + GTAO → water → (optional RTGI
composite `rt.comp` when preset enables voxel GI) → bloom (bright→blur) → TAA →
FSR1 EASU/RCAS upscale at `scalePct` → eye-adaptation + tonemap (`post.frag`) →
HUD (orthographic `hud.*`).

### 3.5 Quality presets (`bf.gfx.Settings`, `bf.game.GameSettings`)
`low|medium|high|ultra` toggling rtgi/ssr/pom/shadows/bloom/denoise; render scale
(`scalePct` 50–100) is INDEPENDENT of preset (v5.6.1 fix); first-run default
**MEDIUM**; user settings in `settings.json` (defensively parsed — a corrupt file
falls back to defaults, never crashes). `vsync` bool exists (glfwSwapInterval 0/1);
**fpsLimit / adaptive sync do NOT exist yet** (Phase-2 backlog).

---

## 4. Simulation & Game Systems (package map)

| Package | Responsibility / key classes |
| --- | --- |
| `bf.game` | `Blocks` (225 block ids, ceiling 255 — 62 free), `BlockRegistry` (blocks.json load/save/recovery), `ItemRegistry`+`items.json`, `Crafting`+`recipes.json`, `WeaponMk`+`weapons.json`, `ArmorRegistry`, `Tools`, `Combat`/`Crit`, `Quests`, `Journal`, `GameState`, `CampaignStateMachine`, `TerritorySystem`, `RegionSectorState`, `Keybinds` (controls.json, canon scheme v2), `InputController`+`InputBuffer`, `LightLaw`, `EggRegistry`, `Barks` |
| `bf.world` | `World` (16×256×16 chunks, block views, light), `ChunkManager` (async gen/mesh pools), `Chunk`, `SurfaceNets`+`Mesher`+`ShapeMesher`+`ShapeStitcher` (12 non-cube shapes: slabs, stairs, slopes, girders…), `WorldGen`+`gen/*` (strata, ruins, camps, macro sites, prefabs), `FluidSystem` (3-state), `ElectricalSystem` (machines grid + recipes + power), `NightDebtSystem`, `SectorDrawdownSystem`, `WeatherSystem` (clear/rain/storm + lightning), `HydroField`, `TemplateManager`+`BlueprintGhostManager`, `save/*` (SQLite) |
| `bf.entity` | `Entity`, `Player` (physics, flight, stamina, dodge), `Mob`+`MobManager`, boss classes (`Valkor`, `IronColossus`, `KilnWarden`, `OphirAbyssalLeviathan`, `SolisZeroBrokenRelay`, `BrambleSentinel`, `ValkorIronColossus`, `GloomLurker`…), `BoxmodelMob`, `BallisticProjectile`+`ProjectileSpec`, `FallingBlockEntity`, `CampSystem`, `EntityManager` |
| `bf.gfx` | `Renderer` (~3900 lines, all passes), `Atlas`, `Shader`+`ShaderCache` (GL program binary cache in `shader_cache/`), `ShaderUniformManager`, `CascadeShadowSystem`, `DynamicLights`, `Particles`, `MobRenderer`, `HandRenderer`, `ItemIcons` (procedural item icons incl. boxmodel-echo icons), `Hud`, `Ui2D`, `Menu`+`SettingsLayout` (settings UI rows), `TimeOfDayPresets`, `BootOverlay`/`BootProgress`, `GpuPrefs`, `DesignBridge`, `ProfilerOverlay` |
| `bf.ui` | `Console` (chat + log), `CommandDispatcher` (~1700 lines: /weather /time /tp /boss /fix /canvas …), `BrigadierCommands` (TAB completion), `Inventory`, `Menu`, `layout/*` (FlexLayout + YogaBackend — a small flexbox layer over LWJGL Yoga) |
| `bf.phys` | `Aabb`, `Physics` (swept movement), `Raycast`, `StructuralSystem` (cantilever stress → staggered collapse) |
| `bf.audio` | `OpenAlBackend`, `AudioBus`, `Synth` (procedural SFX), `Acoustics` |
| `bf.debug` | `HeadlessTest` (**1165 checks**), `GLGate` (17 visual checks, Xvfb+GL4.5), `BootProbe` (v5.6.3: class-integrity + atlas audit + manifest verify), `StallWatchdog`, `PerfLogger`/`PerfTrace`, probes |
| `bf.util` | `Rng`, `Noise`, `Bearing`, `WinIme` |

**CANON DELTA (UI):** the canon prompt's `bf.ui.YogaLayoutLoader`, `.ui.json`
schemas, `ui_uber.frag` single-batch MSDF/SDF renderer and `UINavigationStack`
5-layer model are TARGET designs. Current UI is immediate-mode (`Hud`, `Ui2D`,
`Menu` with `FlexLayout`/`YogaBackend` used for menu/guide text layout only).

---

## 5. Persistence & Local Files

- `saves/strata.db` — SQLite (WAL): chunk snapshots (regenerable from seed),
  machine/electrical state, world ledger, weather, player state. Async batch writer.
- `settings.json` — graphics/audio/fov/scale/vsync (defensive parse).
- `controls.json` — keybinds; **scheme v2** since v5.6.3 (LEFT CTRL = sprint,
  LEFT SHIFT = crouch/descend, SPACE = jump/ascend; `scheme:2` marker; older files
  auto-migrate once, custom binds preserved). `keybinds.json` (legacy) still read.
- `blocks.json` (working dir) — optional local registry override; see §3.2
  recovery rules. REGISTRY_SAVE (F7) writes a lossless round trip.
- `shader_cache/*.bin` — GL program binaries keyed by SHA-256 of source
  (driver-specific; delete-safe; falls back to source compile on mismatch).
- `logs/`, `crash.log`, `glgate/` — diagnostics.

---

## 6. Verification Infrastructure (use these!)

| Gate | Command | Current state |
| --- | --- | --- |
| Headless suite | `java -cp "build/classes:src/main/resources:lib/*" bf.debug.HeadlessTest` | **1165/1165** (no GPU needed, ~90 s) |
| Visual gate | `bf.Main --glgate` under Xvfb (see `scripts/run_glgate.sh`) | **17/17** (world render, 8 boss pixel-diffs, machine grid/UI, FOV/resize, light law), 0 unexpected GL debug errors |
| Boot integrity | `bf.debug.BootProbe integrity` | loads+links all 293 classes (catches partial installs) |
| Atlas audit | `bf.debug.BootProbe atlas out.png` | headless atlas bake + color audit + PNG contact sheet |
| Manifest verify | `bf.debug.BootProbe verify packaging/manifest-sha256.txt` | per-file SHA-256 of a correct install |
| Live perf | F3 overlay / `logs/perf_*.log` | fps, tick ms, frame ms, queues, GC |

**Working rule used by every change in this repo: a change is not done until
HeadlessTest is green AND (if rendering is touched) GLGate is 17/17.**

---

## 7. Delivery / Install Model (v5.6.3 — READ BEFORE SHIPPING ANYTHING)

The player updates by **unzipping a delivery over an existing game folder**
(copy-paste merge; nothing is deleted). Consequences that already bit us once:

1. A partial/interrupted merge leaves `build/classes` mixed →
   `NoClassDefFoundError: bf/debug/StallWatchdog$QueueDepths` at boot, and
   rendering bugs that exist in NO shipped build. v5.6.3 counters this with the
   **self-healing launcher**: stamp check (`build/classes/.build-stamp` = `v5.6.3`)
   → `BootProbe integrity` → automatic clean `javac` rebuild from the shipped
   sources if either fails (JRE-only installs get an exact diagnosis instead).
2. **Incremental patches ship ONLY new/changed files but MUST preserve the full
   directory layout** (`src/main/java/...`, `build/classes/...` incl. ALL `$`
   inner-class files, `lib/`, docs). Quote `$` in every shell command.
3. `packaging/manifest-sha256.txt` ships with every build so any install can be
   verified file-by-file (`--verify`).
4. Never ship `saves/`, `logs/`, `shader_cache/`, `crash.log` in a zip.

---

## 8. Extension Points (where to add things)

- **New block**: append to `src/main/resources/blocks.json` (id must be
  contiguous after the last; ≤255) + `bf.game.Blocks` constants + paint recipe
  (or PNG tile). `AssetManifest` validation runs at boot.
- **New machine/prop**: `machines.json` (sim params + `visualScale`) + a
  `boxmodels/*.json` rig + `ElectricalSystem` wiring; block id from the 193–254 range.
- **New mob/boss**: `worldgen/bosses.json` or `MobManager` + entity class +
  optional boxmodel rig (bosses render via `MobRenderer` dispatch).
- **New shader pass**: drop files in `shaders/`, load via `bf.gfx.Shader`
  (ShaderCache keying is automatic), respect UBO bindings 0/1.
- **New console command**: `bf.ui.CommandDispatcher` switch (+ Brigadier
  TAB-completion entry) — see existing `/weather`, `/time`, `/fix`, `/canvas`.
- **New keybind**: `bf.game.Keybinds.InputAction` + default + (if movement)
  `InputController` handling; controls.json migration marker `scheme`.

---

*Generated for AI handoff — v5.6.3, 2026-12-05. Companion document:
`docs/STRATA_120FPS_OPTIMIZATION_REPORT.md` (bottleneck audit + frame budgets +
prioritized optimization backlog).*
