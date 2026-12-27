# STRATA R39 — OpenCode Diagnostic Evidence Report (Round 1 packet)

Prepared by: OpenCode (local execution agent)
Date: 2026-12-26 (Asia/Jakarta)
Repository: `/home/clementzhao/IdeaProjects/MinecraftClone`
Git HEAD: `16f8380` ("Backup current local work before R38 repair") — working tree also contains uncommitted R38 edits in 17 tracked source files, untracked `src/main/java/bf/debug/R38Checks.java`, modified `user_settings.json`, and the R39 prompt docs. None of the user's uncommitted work was discarded.

This document is evidence/diagnosis only. No source fix has been claimed or applied yet. Every visual item below remains **UNVERIFIED on the live GPU** until the blocking crash listed in §1 is fixed and live screenshots are captured.

---

## 0. Runtime truth collected so far

- Full-source rebuild was performed (did not trust stale `build/classes`): 296 Java sources listed in `/tmp/opencode/srcs.txt`, compiled with `javac` (JDK 21) into `build/classes`, exit 0.
- Live launch command used:
  ```bash
  cd /home/clementzhao/IdeaProjects/MinecraftClone
  env -u WAYLAND_DISPLAY DISPLAY=:0 java -Xmx3G -ea \
    -cp "build/classes:src/main/resources:lib/*" bf.Main --win 1280x720 --rd 8 --seed 1337
  ```
- Display/GL path actually used: X11 `:0` is KWin Wayland XWayland; `glxinfo -B` reports:
  - `OpenGL vendor string: Intel`
  - `OpenGL renderer string: Mesa Intel(R) Arc(tm) Graphics (MTL)`
  - OpenGL 4.6 (Core Profile) Mesa 26.2.6
- NVIDIA RTX 4050 exists on the machine (`nvidia-smi`) but is **not** active for this Java process. Boot logs:
  - `[gpu] VERIFY FAILED: NVIDIA offload was saved but this process runs vendor=Intel (Mesa Intel(R) Arc(tm) Graphics (MTL)) - the restart did not engage the NVIDIA driver`
- Window/resolution mismatch: launched with `--win 1280x720`, but saved `user_settings.json` (`winW=1280`, `winH=1080`, `uiScale=1.5`, `renderDistance=18`, `preset=ultra`, `playerRigIdx=4`, `textureQualityIdx=2`, `taa=true`) caused `[window] 1280x1080`. A later log line shows `[gfx] internal render 2048x1280 (scale 100%) -> window 2048x1280 [native 1:1]` during the gate run. Which of `settings.json` vs `user_settings.json` is authoritative is **not yet proven**.
- Save: `[save] database ready: .../saves/strata.db`; player restored at `-1686.6, 112.6, 920.2 (CREATIVE)`; `2903 edited chunk(s) queued for restore`.
- UI host booted: `[r22] RmlUi production host booted (init=0.0ms docs=17 icons=383)`. **Gap:** runtime does not yet print active UI mode, staged RML resource directory, or loaded document hashes; this must be added before a UI fix can be trusted.
- Character boot line seen: `[r38] TP rig switched -> key=horizon_vane model=horizon_vane clips=27 bones=14 scale=0.8333334 gripSocket=grip_r`.
- Structures boot lines: `[structures] authored placement metadata: 33/34 - the rest use the documented legacy fallback`; `[structures] 34 landmarks loaded: [...]`.
- Live run (saved world): perf settled around `[perf14] fpsAvg=42.1 fps1Low=67.6 frameAvgMs=23.76 gpuMs=12.997 draws=34 tris=174026 chunksVisible=50 chunksMeshed=270 machines=3370 fluidQ=252` on the Intel iGPU at 1280x1080. A separate earlier `logs/latest_perf.log` (23:41) shows 150–500 ms hitches/freezes during `World.processRelights` (`LongOpenHashSet.find/add`), `World.bfsSpread/initLight` in `ChunkManager.ensureSpawn`, and a render-submit stall in `Renderer.resize` (`glTexImage2D`, 421 ms).

---

## 1. BLOCKING stability defect (must be fixed before ANY live visual verification)

### 1a. `ConcurrentModificationException` in `Renderer.updateRegion` (confirmed in live run and `--r36gate`)

`crash.log` and `/tmp/opencode/r36gate.log` (twice) contain:

```
[frame-crash] java.util.ConcurrentModificationException
    at java.base/java.util.HashMap$HashIterator.remove(HashMap.java:1619)
    at bf.gfx.Renderer.updateRegion(Renderer.java:1689)
    at bf.gfx.Renderer.render(Renderer.java:2775)
    at bf.Main.main(Main.java:2398)
```

Root cause (source-confirmed):

- `Renderer.java:326` declares `private final Set<Long> regionDirty = new HashSet<>();`.
- `Renderer.updateRegion()` iterates `regionDirty` and calls `var18.remove()` at line 1689.
- R38 added calls to `renderer.markRegionDirty(...)` from asynchronous chunk generation/light workers: `ChunkManager.java:199` (inside `genPool.submit(...)`), `ChunkManager.java:237` (light pool), plus `ChunkManager.java:401` and `702`.
- `Renderer.markRegionDirty()` at line 1706 does `this.regionDirty.add(var1);` with no synchronization and no staging onto the main thread.
- Result: worker thread mutates the `HashSet` modCount during main-thread iteration → CME.
- Consequence: `Main.java:2779` catches the Throwable and **aborts the rest of that frame**, so everything after `renderer.render()` (line 2398) is skipped for that frame, including:
  - `Ui.update()` / console show (`Main.java:2507–2562`);
  - `GLGate.onFrame(...)` and `R36Gate.onFrame(...)` (`Main.java:2704–2705`);
  - `glfwSwapBuffers()`.
  This explains why the live `--r36gate` run logged only `[r36gate] LIVE RUN armed` and produced **zero** PNG captures even though it ran until timeout.

Minimal proposed patch (not yet applied at time of writing):

```java
// Renderer.java:326
private final Set<Long> regionDirty = java.util.concurrent.ConcurrentHashMap.newKeySet();
```

(or a `ConcurrentLinkedQueue<Long>` inbox drained on the main thread if ordering/iteration semantics need stricter control). Must be rebuilt and validated with a live run that no `[frame-crash]` occurs during chunk streaming and that `--r36gate` reaches captures.

### 1b. Native teardown SIGSEGV

When the live run was killed and when `--r36gate` was stopped by `timeout 90`, the JVM aborted (exit 134). Crash logs:

- `hs_err_pid483149.log`: SIGSEGV at null in `libstrata_rml.so ... Rml::Element::RemoveChild(Rml::Element*)+0x18d`, current thread `VM Thread`.
- `hs_err_pid488850.log`: SIGSEGV in `libc __memcpy_avx_unaligned_erms` called from `libgallium-26.2.6.so` during shutdown (main thread).

These occur at teardown, not during normal rendering, but they prevent clean scripted gate exit and must be diagnosed separately (likely RmlUi shutdown ordering / double teardown or GL context teardown interacting with the shutdown path). `Main.java:2826` calls `bf.ui.Ui.shutdown()` before `renderer.shutdown()`, GLFW destroy/terminate; `rmlui_bridge.cpp` has `rml_bridge_full_shutdown()` / `nShutdown` guards.

---

## 2. ISSUE 0 — Invisible slash-command menu (highest priority UI blocker)

### Status: PARTIAL / CONFIRMED contributing defects, live visual proof BLOCKED by §1a

### Code path inspected

- `src/main/java/bf/game/InputController.java`: `/` (GLFW key 47) opens console; key/char routing, `uiOpenedAt` 50 ms guard, ESC/ENTER/TAB/arrow handling; F2 `screenshot()` writes `screenshots/strata_*.png`.
- `src/main/java/bf/Main.java`:
  - `renderer.render(...)` at line 2398 (before UI render; an exception here skips UI).
  - `Ui.update(...)` at line 2507.
  - `if (var16.open)` at line 2544 → `Ui.showConsoleToProd()`; when production host live and no modal open, directly calls `Ui.render()` at line 2558 (R37 fix), else `Ui.hideConsoleInProd()`.
  - `R36Gate.onFrame(...)` at line 2705 (never reached on CME frames).
- `src/main/java/bf/ui/Ui.java`: `showConsoleToProd`, `hideConsoleInProd`, host dispatch (RmlUi production host vs legacy).
- `src/main/java/bf/ui/rml/RmlUi.java`: `showConsole`/`hideConsole`, update/render gate (R38 `nUpdate` gating when stack empty and console not shown), staging, native bridge calls.
- `src/main/java/bf/ui/Console.java`: Brigadier suggestions/history/navigation/input model.
- `src/main/java/bf/ui/prod/Screens.java`: `bindConsole`, model pushes `con.*`, `conHintFor`.
- `src/main/resources/rmlui_prod/console.rml`:
  - `<body ... style="position: absolute; top: 0; left: 0; width: 100%; height: 100%; pointer-events: none;">`
  - `.con-shell` contains `.con-log`, `.con-suggest` (header + rows over `con_suggest`), `.con-input`, `.con-footer`.
- `src/main/resources/rmlui_prod/strata.rcss` lines 1540–1640: `.con-shell` etc.
- `native/rmlui_bridge.cpp`: `nShow`/`nHide` (~1503–1519), `attach_prod_listeners` (~796), `nRender` (~1031), data model binding `g_prod_model`, `bind_key_of`.

### Confirmed stylesheet/font failures in the current live build log

From `/tmp/opencode/r36gate.log` (current source resources staged into `/tmp/strata_rml_prod.../rmlui_prod/`):

1. **Invalid RCSS border shorthand (`solid` is not accepted by RmlUi):**
   ```
   [rml-bridge][WARN] Syntax error parsing property declaration 'border-bottom: 2dp solid #D4A656;' in /tmp/strata_rml_prod.../rmlui_prod/strata.rcss: 1550.
   [rml-bridge][WARN] Syntax error parsing property declaration 'border-bottom: 1dp solid #22272E;' in .../strata.rcss: 1578.
   [rml-bridge][WARN] Syntax error parsing property declaration 'border-left: 2dp solid #F2D08B;' in .../strata.rcss: 1600.
   [rml-bridge][WARN] Syntax error parsing property declaration 'border: 1dp solid #2A3038;' in .../strata.rcss: 1619.
   [rml-bridge][WARN] Syntax error parsing property declaration 'border: 1dp solid #7A3B33;' in .../strata.rcss: 1621.
   ```
   Also invalid in the same file: `border-color: rgba(...) !important;` / `color: ... !important` at lines 1425, 1426, 1430, 1431, and `color: var(--ink...)` / `font-size: var(--fs-...)` / `font-size: var(--fs-mono-micro)` declarations (10 + 9 + 6 + 2 + 1 = 28 more syntax errors) — RmlUi does not support CSS `var()` or `!important` the way the CSS-authoring pipeline assumed.

2. **Comma-separated font fallback stacks are treated as a single missing font face:**
   ```
   [rml-bridge][WARN] No font face defined. ... specified font face 'IBMPlexMono ,  DejaVu Sans Mono , monospace' [regular] ... On element span.con-prompt < div.con-input ... < div.con-shell < body
   [rml-bridge][WARN] No font face defined. ... specified font face 'Barlow SemiBold ,  Barlow , sans-serif' [regular] ... On element span.con-kicker / span.con-validity
   [rml-bridge][WARN] No font face defined. ... specified font face 'Barlow , sans-serif' [regular] ... On element span.con-footer / span.con-hint
   [rml-bridge][WARN] No font face defined. ... specified font face 'var(--font-body)' [regular] ... On element span.v6-well-value ... (settings/other docs)
   ```
   284 such warnings occurred in the single gate run. Loaded faces are single names: `IBMPlexMono` (regular), `Barlow` (regular/500/600/bold), `SpaceGrotesk`, `JetBrainsMono`, `ChakraPetch`, `Cinzel`, `Marcellus`. Because `.con-log-line`, `.con-kicker`, `.con-count`, `.con-prompt`, `.con-text`, `.con-caret`, `.con-validity`, `.con-footer`, `.con-token`, `.con-hint` all use comma stacks, **console text/labels cannot resolve a font face**, and the dark 82% shell loses its borders due to the `solid` parse errors — a text-less dark panel is effectively invisible, especially over a dark scene.
   Also noted: `[rml-bridge][INFO] We must either attach a new data model, or detach the old one.` (17 times) and `RMLUI_ASSERT(available_space.x >= 0.f && available_space.y >= 0.f)` (4 times).

3. **Stale/pre-existing gate screenshots:** `glgate/r36/r36_console_root_window_1280x720.png` and `glgate/r36/r36_console_gamemode_suggestions_1280x720.png` tracked in git (dated Dec 26 01:27) show the world without a visibly painted production console. They are prior-round captures, not current proof. Current live `--r36gate` produced no captures because of §1a.

### Competing causes still to check after unblocking live capture

- The CME frame-crash itself skips `Ui.update`/`showConsoleToProd`/`Ui.render` on crash frames.
- R38 RmlUi `nUpdate` gating when `stack.isEmpty() && !consoleShown` could skip binding/model updates on the frame the console opens; verify first-frame visibility.
- Staging path / loaded document hash not logged yet; need to prove current `console.rml` + `strata.rcss` are the ones loaded.
- Native `nShow`/`nHide` and z-order/layer compositing if the document still paints under the world/HUD.

### Proposed minimal patch (for GLM approval, Issue 0 only)

1. `src/main/resources/rmlui_prod/strata.rcss` console block:
   - Replace invalid shorthands with RmlUi-valid declarations, e.g.:
     ```rcss
     border-width: 1dp;
     border-color: #2A3038;
     border-bottom-width: 2dp;
     border-bottom-color: #D4A656;
     ```
     and equivalent for `.con-suggest`, `.con-suggest-head`, `.con-suggest-row--sel`, `.con-input`, `.con-input--bad`. Remove `!important`.
   - Replace comma-separated `font-family` lists with the single loaded family names: `font-family: IBMPlexMono;` or `font-family: Barlow;` (verify exact registered face names in `rmlui_bridge.cpp`/`RmlUi.java` font registration; do not guess unknown family names).
   - Also fix `var(--...)` tokens in other rules that are causing parse errors when console/settings are laid out.
2. Add temporary/permanent runtime evidence logging on console open (to stdout):
   active UI mode/host, staged resource directory, SHA-256 of `console.rml` and `strata.rcss` (or document source hash), `console.rml` visibility, `.con-shell` box from `RmlUi.elementBox("console", "con-shell")`, computed opacity/background/visibility, z-order/DOM order, suggestion count, and command text.
3. Fix §1a prerequisite so the render/UI frame is not aborted.

### Acceptance test required (before declaring Issue 0 fixed)

- Live run: press `/` → visible bottom-anchored production console with text; type `/game` → filtered suggestions including `gamemode`; select/submit `game` → next-argument suggestions including `survival`, `creative`, `s`, `c`, `0`, `1`; test TAB/UP/DOWN/ENTER/ESC and mouse click if supported.
- Capture before/after screenshots from the real framebuffer (`screenshots/strata_*.png` via F2 or gate captures) and log the bounds/visibility/opacity/layer/document hash/command count above.
- Keybind input test from real X11 events (note: xdotool/ydotool injection was not effective against the GLFW window in the earlier session attempt; in-game `--r36gate`/controlled harness or F2 capture may be needed; F2 works only when not in the console key branch).

---

## 3. ISSUE A–F — current status: not yet live-verified (blocked by §1a)

| Issue | Status | Evidence collected so far | Next required live proof |
|---|---|---|---|
| A. Void patches | UNVERIFIED | R38 changed `Renderer.updateRegion` to GI slot sweep + zero slabs + `markRegionDirty` on LIT transitions; CME blocks clean frames. No before/after live GPU capture yet. | Same seed 1337, saved position `-1686.6,112.6,920.2`, captures with normal GI / GI off / `BF_GI_FULLUPLOAD=1` / TAA-off; log camera, region anchor, chunk mesh state, GI slot/upload generation. |
| B. World/camera shake | UNVERIFIED | R38 claims camera-event auto-rearm suppression, TAA/RCAS changes; `World`/`Renderer` build on Intel iGPU with `gpuMs ~12-13 ms` @ ~42 fps. No isolated idle/walk/attack/damage traces yet. | Separate idle/walking/attack/damage/streaming/TAA-off traces logging camera pos/look, trauma, FOV/look-ahead, TAA jitter, region anchor, model position. |
| C. Character/rig/texture | UNVERIFIED | Runtime selects `horizon_vane` (`clips=27 bones=14 scale=0.8333334 gripSocket=grip_r`); 16 runtime model keys unresolved (see §4); R38 claims keyed rig cache/anchor/frameVox. No third-person captures per rig. | DesignBridge identity chain + third-person/first-person/character UI captures for every selectable rig, material/atlas binding proof. |
| D. Attack animation | UNVERIFIED | No input→action→clip→time→pose→draw trace yet. | One click trace through InputController → PlayerActions/Combat → selected rig clip → AnimRuntime pose → draw; verify rig owns clip. |
| E. Population | UNVERIFIED | Runtime loads 34 landmarks (list in boot log) including trees; DesignBridge catalog has 70 `track=structure` assets; 16 model keys unresolved (mobs/NPCs) → warning rigs; `asset_report.json` has 336 errors / 12 missing entities. | Fixed-seed generated/loaded/culled/rendered counts vs DesignBridge catalog; trace missing stage before changing spawn rates. |
| F. Perf/textures | PARTIAL | Intel iGPU active instead of RTX 4050 (`[gpu] VERIFY FAILED...`); saved `user_settings.json` overrides launch resolution (1280x1080/2048x1280); hitches logged in `latest_perf.log`. | GPU/renderer truth line, sampler/mip/aniso proof via GL state, FPS/1% low, same-position captures; prove authoritative settings file & save path. |

Additional observed issues (not yet investigated; keep separate from Issue 0 patch):

- Dual settings files `settings.json` and `user_settings.json`; need save path + write result logging and persistence test.
- `--r36gate` / live process hits native SIGSEGV at teardown (see §1b).
- Runtime `latest_perf.log` (23:41) hitches: `bf.world.World.processRelights` (`LongOpenHashSet.find/add`), `World.bfsSpread/initLight` via `ChunkManager.ensureSpawn`, and `Renderer.resize` `glTexImage2D` 421 ms.
- 296-source rebuild vs stale `build/classes` — always rebuild from source before testing.

---

## 4. DesignBridge inventory collected so far (real server, not invented)

- Running server confirmed: `http://127.0.0.1:8765/` responds; build `2026.12.25-10`. MCP entry `/home/clementzhao/dev/designbridge/mcp_server.py` forwards to Studio HTTP; local workspace has 789 project dirs.
- `GET http://127.0.0.1:8765/api/query?what=assets` (limit 500 ×2):
  - Total **789** assets.
  - By `track`: `model 288`, `auto 259`, `texture 156`, `structure 70`, `sfx 5`, `vfx 5`, `prop 4`, `flora 2`.
  - Folders include STRATA/Weapons, STRATA/Textures, STRATA/Nature/Trees, STRATA/Machines, STRATA/Models, STRATA/Buildings, STRATA/Armor (S0–S4), STRATA/Character/Vanguard, STRATA/BLOCKTYPES.
  - Character/rig-related asset IDs returned by the catalog query: `vanguard_base_rig`, `vanguard_base_rig_v15`, `vanguard_base_rig_copy_f302`, `vein_walker`, `runeblade_vanguard`, `char_lineman`, `core_knight`, `horizon_vane`; armor sets `armor_vanguard_sluice_mk1..mk3_{head,chest,legs,boots}`; Vanguard parts `vanguard_shell`, `vanguard_core`, `vanguard_mech`, `vanguard_plate`, `vanguard_visor`, `vanguard_brass`, `vanguard_crimson_cloth`, `player_vanguard_bank`, `player_vanguard_fx`; also local `boxmodels/vein_walker_v9.json` exists in repo but was not in the queried catalog result.
  - `structure` tracks include e.g. `blast_hall_04`? (not verified from catalog list; runtime log lists landmarks) and authored IDs: `industrial_kiln_foundry`, `outpost_field_workshop`, `perimeter_watchtower`, `raider_camp_outpost`, `ruined_gloom_vault`, `security_gatehouse_bunker`, `abandoned_dive_bell_rig`, `airlock_booster_pod`, `aqueduct_pier_watch`, `ark_tether_anchor_bitts`, `bench_tally_kiosk`, `bulkhead_evac_frame`, `collapsed_strut_alcove`, `coolant_valve_house`, `derailed_slag_hopper`, `dueling_loom_shrine`, `flange_valve_cluster`, `fractured_plinth_sundial`, `gimbal_capacitor_altar`, `mirror_relay_gazebo`, `quenched_ingot_stack`, `ruptured_coolant_manifold`, `silt_pump_junction`, `sluice_switch_shack`, `sub_grid_breaker_room`, `suspended_cable_tray`, tree XL variants, anomaly/calciform structures, etc. (exact list truncated in this report; full catalog JSON can be exported).
- `asset_report.json` (repo root, generated asset validation):
  - `errors: 336`, `warnings: 1`, INFO 5.
  - `entityCoverage: {checked: 36, missing: 12}`, `eggIcons: {checked: 53, missing: 0}`.
  - Error files: `boxmodels/vein_walker_v9.json` 124, `boxmodels/vein_walker.json` 124, `boxmodels/runeblade_vanguard.json` 71, `entities` 12, `boxmodels/valkor_boss.json` 4, `boxmodels/kiln_warden.json` 1.
  - Example: `boxmodels/vein_walker_v9.json` clips `idle`/others animate bones `chest`, `arm_l`, `arm_r` that do not exist in its skeleton (`leg_r, core_furnace, arm_l_claw, body, hood, drill_teeth, head, claw_digits, root, boiler_pack, arm_r_lance, leg_l, belt_rig, lance_piston, ...`) → tracks silently dropped.
- Runtime unresolved model keys (`[gfx] unresolved model key: <key> - falling back to warning rig`), 16 distinct keys:
  `bathysphere_warden`, `cinder`, `critter_45a1`, `furnace_foreman_k9`, `grazer`, `husk`, `husk_king`, `npc`, `npc_kaelen`, `npc_okafor`, `npc_sol_remnant`, `npc_unit_07`, `ophir_leviathan`, `stalker`, `twin_relay_warden`, `twin_relay_wardens`.
- Full per-asset metadata inventory (source model IDs, bones, clips, dimensions, anchors/sockets, material/texture bindings for each rig/mob/structure) is **not yet fully extracted**; this report only includes catalog-level facts (no invented IDs). It must be extracted via DesignBridge HTTP/MCP before GLM approves changes to rigs/population.

---

## 5. Immediate next actions (OpenCode)

1. Apply the minimal `regionDirty` concurrency fix; rebuild from source; run a live streaming session to confirm no `[frame-crash]`; run `--r36gate` to capture live console frames.
2. Add runtime logs for active UI mode, staged resource dir, document hashes, console bounds/visibility/opacity/layer/suggestion count.
3. Fix the invalid RCSS border/font-family declarations in `strata.rcss` (Issue 0 minimal patch) and re-run `/`, `/game`, gamemode suggestion captures + keyboard/mouse/Enter/Escape checks.
4. Produce the Issue 0 implementation result using the required format; only then move to Issue A (void patches) and subsequent issues in order, with the proof matrix from `R39_AGENT_BACK_AND_FORTH_PROTOCOL.md`.
5. Extract full DesignBridge per-asset metadata for rigs/mobs/structures into a companion inventory file.

---

## 6. What GLM should decide from this packet

- Approve the Issue 0 minimal patch scope (`strata.rcss` console rules + single-family font names + runtime UI truth logging) and accept the confirmed RCSS/font failures as primary root cause, or require additional live capture first.
- Confirm whether the prerequisite `regionDirty` thread-safety patch is acceptable to unblock live verification (it is outside Issue 0's visual scope but is required to reach any live capture reliably).
- Specify acceptance evidence for Issue 0 and whether to proceed with Issue A (void patches) classification next.
