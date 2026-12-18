# UI INTEGRATION DISCOVERY REPORT — STRATA UI PROTOTYPE -> Java UiKit

Scope: discovery mandated by the UI INTEGRATION HANDOFF section 1, executed before any
implementation. Everything below was verified by reading the current tree; if a named
class did not exist, the real equivalent is listed. Repo root: `blockforge/`.

## Git state at discovery time

- branch: `main`; HEAD: `03d5a93` ("R14B DOWNLOAD FIX ...").
- **236 tracked files modified + a set of untracked sources (R15Checks/R16Checks/R17Checks,
  BossPhases, EnemyBrain, DangerVolume, docs).** All prior-round work (R13-R17) is
  uncommitted in the working tree. Preservation plan: baseline commit FIRST, then one
  commit per wave. No stash, no reset, no destructive git action.

## 0. Hard-constraint audit (handoff §0)

| Constraint | Status in tree |
|---|---|
| Production UI = Java UiKit (KitApp/KitDocument/KitFont/KitDraw/KitStyle, ui_documents/*.json, ui_kit_styles.json, ui_theme.json, bf.gfx.SettingsRegistry) | SATISFIED. `bf.ui.kit.KitApp` is the production host (`KitApp.java:14-37` javadoc "R14 UiKit PRODUCTION HOST"); docs load from `/ui_documents/prod/<name>.json` (`KitApp.SCREENS` `KitApp.java:85-88`, boot load `:157-163`). Default UI mode `UiProto.Mode.PRODUCTION` (`bf/ui/prototype/UiProto.java:54`). |
| No second UI framework | RmlUi is a harness ONLY: `bf/ui/prototype/RmlHost.java` reached solely via `--ui-prototype=rml`; `resources/rmlui/*.rml` + `lib/native/libstrata_rml.so` are not touched by production. Legacy `resources/ui_documents/` (10 files) load only in the `--ui-prototype=kit` harness (`KitHost`). |
| Cursor/pointer-lock state machine preserved | `bf/game/InputController.java:675-681` documents CAPTURED_GAMEPLAY / ALT_PEEK / FREED / UI_MODAL; `grab()` `:165-179` (GLFW_CURSOR_DISABLED/NORMAL + raw motion); ESC/E/console/focus transitions `:345-472`, per-frame watchdogs `:898-940` (kitHadCursor `:927-930`). |
| UI never owns gameplay state | `KitApp.Services` interface (`KitApp.java:40-78`) implemented anonymously in `Main.java:1428-1551`; binds flow through `KitDocument.MODEL`; per-screen binders in `bf/ui/prod/Screens.java:95-119`. |
| Every visible setting resolves to registry entry -> consumer -> apply -> persist | `bf.gfx.SettingsRegistry` SCHEMA_VERSION r13.2 (`SettingsRegistry.java:30`), 31 rows incl. `camera.fov` (real consumer `Renderer.rtx.fov` re-read per frame at `Renderer.java:1423/1447`), `display.gpuMode` (`GpuPrefs` restart env), audio bus faders (`SettingsRegistry.attachAudioBus` `Main.java:1427`). |

## 1. Core UI kit (exact paths)

- `src/main/java/bf/ui/kit/KitApp.java` (1631 lines) — production host, document stack, input, toasts, drag-held stack, display-confirm dialog, gamepad bridge, test hooks.
- `src/main/java/bf/ui/kit/KitDocument.java` (335) — `strata.ui.doc.v1` loader + reactive `MODEL`; dynamic `bind.list`/`template` repeaters.
- `src/main/java/bf/ui/kit/KitDraw.java` (408) — batched quads on the hud shader; rect/tri/chamferRect/border/bevelPanel/rivets/brackets/scanlines/caret, text via `KitFont`, atlas tiles (`tile`), raw quads (`quadRaw`), scissor stack.
- `src/main/java/bf/ui/kit/KitStyle.java` (249) — cascade: type defaults -> `/ui_kit_styles.json` classes -> inline style -> state modifiers; colors `#RRGGBB[AA]` or `token:<name>` via `bf.ui.UiTheme`.
- `src/main/java/bf/ui/kit/KitFont.java` (322) — 3 pages (REGULAR/BOLD/CJK): DejaVuSans, DejaVuSans-Bold, NotoSansSC-Regular (optional); headless-safe AWT rasterization, on-demand CJK.
- `src/main/java/bf/ui/kit/KitLayout.java` (395) — pure-Java flexbox (measure/place/wrap/place/scroll extents), px units x uiScale, slotgrid `cols`.
- `src/main/java/bf/ui/kit/KitElement.java` (137) + `KitText.java` (230) — retained nodes, string actions dispatched by KitApp (no Java callbacks in the tree), full text-editing model.
- `src/main/java/bf/ui/kit/DisplayService.java` (293) — display transactions: `candidate/applyCandidate/confirm/restore/tickConfirm`, 12 s window, `safeFallback()` windowed 1280x720, monitor/resolution/refresh discovery.
- `src/main/java/bf/ui/kit/GamepadNav.java` (159) — GLFW gamepad -> focus/activate/tab/scroll.
- Theme loader: `src/main/java/bf/ui/UiTheme.java` -> `src/main/resources/ui_theme.json` (`strata.ui.theme.v1`); styles: `src/main/resources/ui_kit_styles.json` (`strata.ui.style.v1`, 32 classes).
- Strings: `src/main/resources/ui_strings.json` (`strata.ui.strings.v1`, locale `en`, 33 keys).

## 2. Screen router and documents

- Router = `KitApp` string stack (`show/push/pop/close/escape`, `KitApp.java:265-345`); `bf/ui/prod/Screens.java` (1610+ lines) is the controller: `bindFrame()` per screen + `onAction()` dispatch `:1315-1610`; settings rows generated from the registry (`syncSettingsRows` `:1140-1170`, `buildSettingRow` `:1173+`).
- Production documents (14, exactly KitApp.SCREENS) in `src/main/resources/ui_documents/prod/`:
  `main_menu`(16) `pause`(17) `inventory`(64, tabs+cargo+preview) `armor`(107, paperdoll+picker+compare) `character`(47) `crafting`(57, calibration/lathe) `codex`(28, topics+reading pane) `controls`(22, rebind) `graphics`(20) `display`(32) `camera`(20) `audio`(34) `sim`(20) `confirm`(9).
- Prototype screens map 1:1 onto existing docs: cargo->inventory, rig->armor, calibration->crafting, codex->codex, settings->graphics/display/camera/audio/sim, dialogs->confirm, toasts->KitApp notifications, tooltip->KitElement.Tooltip. `main_menu` exists but is currently UNREACHABLE from navigation (orphan; `nav.*` never routes to it) — finding F-4.
- Machine screens: `src/main/resources/ui_screens/machine_*.ui.json` (32 files, `strata.machine.ui.v1`) rendered by `Hud.drawMachinePanel` via `bf/ui/MachineScreenLayout.java`. FINDING F-1: their `include_template` references `templates/player_inventory_pane.ui.json` which does NOT exist in resources (parsed-but-absent include).

## 3. Gameplay services UI must bind to

- Inventory: `bf/game/PlayerInventory.java` (270) — 45 slots, hotbar 0-8; `add/consume/countOf/swap/splitHalf/placeOne/quickMove/snapshot/restore/sanitize`.
- Stack model: `bf/game/ItemStack.java` — `itemId,count,durability,maxDurability,enhLevel,subKind[4],subVal[4],pins,pity,mk`.
- Equipment: `bf/item/Equipment.java` (294) — 4 armor slots HEAD/CHEST/LEGS/FEET; `equip/unequip/equipFromPack`(transactional swap-back)/`drTotal`(cap .75)/`poiseResist`(set bonus x1.25)/`hazardResist`/`setImmunity`; encode/decode.
- Armor data: `bf/game/ArmorRegistry.java` — pieces discovered from `boxmodels/armor_*.json`, stats from `resources/armor.json` (60 pieces, 5 broken keys).
- Weapon loadout: `bf/item/WeaponLoadout.java` — VERSION 1, 3 sockets HEAD/CAPACITOR/RELIC; heads cutter_blade/arc_pike/breaker_maul; `WeaponMk.java` catalog (10 families, release "1.0" | "post1.0").
- Crafting: `bf/game/Crafting.java` — recipes.json (55), stations DRAWER/WORKBENCH, era gating, atomic `craft()` with snapshot rollback. Calibration = Arc Calibration Lathe: `bf/game/Enhancement.java` (tiers by grid watts, catalysts, reforge pity 9, forge surge 60 kW via `ElectricalSystem.requestSurge`).
- Registries: `bf/game/ItemRegistry.java` (items.json + tools + blocks + armor 3000+ + weapons 5000+), `bf/game/Blocks.java`, `bf/game/EggRegistry.java`.
- Save: `bf/world/save/SaveManager.java` (1096, SQLite WAL) — meta/chunks/machines/ledger, `savePlayer`, `readInventory`, `readEquipment` (meta "equipped"), `submitAutosave` async writer, `dropSeed(seed)`. `bf/world/save/WorldStateLedger.java` — world state kv. FINDING F-5: **no world-slot service** (one DB, seeds coexist; no enumerate/export/import).
- Autosave: `Main.java:2249-2267` via `SimSettings.autosaveSec` (registry row `sim.autosaveSec`).
- Perf: `bf/gfx/FrameStats.java` (240-frame ring: avg/p99/1%low/worst), `bf/gfx/GcMonitor.java` (GC pause windows, heap/direct), `bf/gfx/ProfilerOverlay.java` (5 pages; F4 STATS reachable by key AND from pause "PERFORMANCE DIAGNOSTICS").
- HUD: `bf/gfx/Hud.java` (2024) — hotbar measured width + 96%-clamp (W4 fix `:486-505`), vitals, boss bar, toasts (GameState.toast), lathe overlay, machine panel, F3 readout `:912-1070`, F4 stats `:1071-1166`, save chip.
- Icons: `bf/gfx/ItemIcons.java` (724) — resolve(int) -> CUBE (atlas layers) / MODEL (boxmodel -> cached projected quads, zero-alloc rotated previews) / GLYPH. Same boxmodels the world renders — one source of truth already.
- Paper doll: `bf/gfx/PaperDollRenderer.java` (char_lineman base rig + armor anchors) via `KitApp.DesignBridgeHandle.renderPaperDoll` -> `Main.renderPaperDoll`.
- Boxmodels: `bf/gfx/DesignBridge.java` (2255) — `designbridge.boxmodel.v1` (bones/cubes/materials/sockets/clips); examples `boxmodels/thermal_smelter.json`, `boxmodels/wpn_rim_caster_mk1.json`; color->material/emissive LUT (`hexMaterial`).
- Input: `bf/game/InputController.java` (2366) + `bf/game/Keybinds.java` (49 actions, controls.json, `conflicts()` conflict detection, remap + capture flow).
- Camera: `bf/gfx/Renderer.java` — projection rebuilt every frame; `rtx.fov` consumed at `:1423`, `perspective()` at `:1447` (FOV slider is live by construction).

## 4. Boot / settings / GPU

- Entry `bf/Main.java` (3353): boot order incl. GL strings logged at `:319-328` (GL_VENDOR/RENDERER/VERSION via constants 7936/7937/7938), integrated-adapter banner `GpuPrefs.looksIntegrated` `:327-334`, saved-vs-actual GPU verify note `:340-351`, `KitApp.boot` at `:1553`, game loop `:1617+`, autosave `:2249-2267`, exit epilogue saves `:2345-2374`, `saveSession()` `:2385-2393`.
- `bf/debug/BootProbe.java` — `integrity` (constant-pool reference resolution across all classes — catches the exact World$LightScratch mixed-install), `lwjgl`/`lwjglfix` (single version family; offenders to lib/stale/), `stamp`, `atlas`, `verify manifest`, `selftest`.
- `bf/debug/GLGate.java` (2720) — in-engine visual gate run under Xvfb (`scripts/run_glgate.sh`); modes bossdoc/uiprod/trees/combat/f3/uiproto.
- `bf/debug/HeadlessTest.java` (15,505) — 1800+ checks incl. R14Checks (uiKit/productionUi/autosave), R15Checks (combat), R16Checks (v6: alloc guard, sim rows, prod docs parse, theme accent lock), R17Checks (uiRecovery: r13.2 tiers, fov keys, equip contract, encode/decode, LWJGL jar-name parsing).
- `bf/gfx/GpuPrefs.java` (369) — Linux: `/sys/class/drm/card*/device/{vendor,product}` enumeration; env `DRI_PRIME=1` or `__NV_PRIME_RENDER_OFFLOAD=1`+`__GLX_VENDOR_LIBRARY_NAME=nvidia`; relaunch via ProcessBuilder(current java exe, inheritIO) AFTER `save.awaitWriter+saveSession` (`Main.java:975-996` legacy menu, `:1488-1504` KitApp service). Windows: HKCU UserGpuPreferences `reg add`. Persistence `gpu_prefs.json` (2 lines). FINDING F-2: **no nvidia-smi precondition check** anywhere; UI must say "NVIDIA driver not available" when the driver is missing rather than offering a broken apply (handoff §3).
- `bf/gfx/Settings.java` (388) — flat settings.json write-through; preset table + `detectPreset()` truthful CUSTOM. FINDING F-3: corruption quarantine `SettingsRegistry.recoverCorruptFile` (`:740-760`) exists but has NO caller.

## 5. Build / launch / packaging

- No Gradle/Maven: raw `javac` (JDK 21 at `tools/jdk-21.0.13.1+2`, mirrored in `/home/z/my-project/tools/`), `scripts/compile_only.sh`, release script `scripts/build_strata10.sh`.
- Launchers: `play-linux-mac.sh` (self-healing: stamp check -> BootProbe integrity -> full recompile on mismatch -> BootProbe lwjgl gate; LWJGL jar guardian quarantines foreign versions into `lib/stale/`) and `PLAY_WINDOWS.bat` (same + GpuPreference registry write).
- FINDING F-6: this working copy's `blockforge/lib/` holds ONLY `native/libstrata_rml.so` — the 14 LWJGL 3.3.3 jars are not present (release zip `backup_r14/STRATA_R14_PART1_LIBS_AND_LAUNCHERS.zip` contains them). WAVE 0 must restore `lib/` from the verified part zip before any build.
- FINDING F-7: `packaging/manifest-sha256.txt` referenced by launcher `--verify` does not exist (release-time artifact); not a runtime risk.

## 6. Design-token delta (prototype -> theme)

`ui_theme.json` currently uses the R16 design law (powerArc #FFB830, abyssalCryo #1CE8FF,
steel-family surfaces #10151C..#252E3A, focusRing #3BBDF5). The prototype spec uses
amber #ffb454 / amber-deep #e08b1d, teal #39d3c5 / teal-deep #158f86, brass #8a6a35 /
brass-hi #c9a35a, ink #e9dfc8 text family, steel-950..steel-500 surfaces, rarity 0-4
#9fb2bc/teal/blue/magenta/amber. WAVE 1 ports the exact prototype values and updates the
R16 accent-lock test to the new canon (deliberate design-law change authorized by the
handoff; documented in the wave commit).

## 7. Findings list (gaps to close)

- F-1 machine screens include a missing template include (`templates/player_inventory_pane.ui.json`).
- F-2 no nvidia-smi driver-precondition gate for the NVIDIA offload choice.
- F-3 settings.json corruption quarantine implemented but never invoked.
- F-4 main_menu document unreachable from navigation.
- F-5 no world-slot enumeration/export/import service (single strata.db, seeds coexist; `dropSeed` exists).
- F-6 lib/ jars absent in working copy (restore from verified release part zip).
- F-7 release manifest absent (packaging/), launcher --verify inert outside release builds.
- F-8 inventory persistence encodes only itemId,count,durability,maxDurability (gear
  enhLevel/substats/pity/mk are session-local). Save-format law forbids schema changes;
  any fix must be additive (new meta key) — recorded, NOT silently changed.
- F-9 fonts: prototype typography (Chakra Petch / IBM Plex Mono / Barlow) must be bundled
  TTFs, not hotlinked; KitFont is 3-page (REGULAR/BOLD/CJK) and needs a MONO page.

## 8. Launch context

- Sandbox: Debian 13, OpenJDK 21.0.13 (JRE) + bundled JDK `tools/jdk-21.0.13.1+2`,
  Xvfb + Mesa (llvmpipe) available; real-hardware checks (Arc iGPU / RTX 4050 / Wayland)
  remain operator-side per acceptance §7.
- Launcher log strings reproduced: `[GL] vendor=... | renderer=... | version=...`,
  `[!] INTEGRATED ADAPTER DETECTED`, window size from settings winW/winH (operator log
  showed 1280x1080 — matches settings.json).
