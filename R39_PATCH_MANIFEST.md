# STRATA R39 PATCH MANIFEST — final product zip

Every file in this zip is a drop-in replacement at its repo-relative path.
14 Java sources changed, 4 UI resources changed, 3 boxmodels repaired,
7 boxmodels + 12 shaders + native bridge included unchanged for completeness.

**Verification status:** full-source `javac` (JDK 21) compile-verified against
the real LWJGL 3.3.4 / JOML 1.10.5 / gson 2.10.1 / Brigadier 1.0.18 jars with
auto-generated stubs for the non-bundled classes: **0 new errors vs the
untouched baseline** (identical error profiles; all residuals are stub-side
noise). No GPU/display exists in the build sandbox — every visual claim is
`UNVERIFIED-LIVE` until OpenCode runs the acceptance protocol in
`R40_OPENCODE_PROMPT.md`.

## Changed files (14 Java + 4 UI + 3 boxmodels)

| # | File | Fixes |
|---|------|-------|
| 1 | `src/main/java/bf/gfx/Renderer.java` | CME kill (regionDirty → ConcurrentHashMap key set); GI sweep CENTER-OUT + 16-slab burst after anchor move (void F2); resize coalesce + glTexStorage2D (421 ms stall); RT early-out invalidation; MachineAnim light cache + 48 m distance cull (150 ms hitch); TAA history reset on rotation/FOV/TP cuts; RCAS 0.20→0.12; render-velocity from interpolated eye anchor (shake #1); renderHeldWeaponMatrix via the GENERIC registry (held-weapon magenta-cube); full GL teardown (expoMap unmap + tex/FBO/SSBO/query frees) |
| 2 | `src/main/java/bf/Main.java` | `--win` CLI-over-saved precedence + monitor clamp + ≥640×480 restore threshold (the 1280×1080 bug); settings boot+exit truth lines; freshInstall catch logging; console show/hide edge moved BEFORE Ui.update (first-frame paint); frame-crash catch: VirtualMachineError rethrow + rate-limited APPEND crash.log; exception-guarded teardown (manager→renderer→Ui→save→window, kills the exit SIGSEGV path); PLAYER_LOADOUT singleton (disconnected Kit screens); GPU VERIFY-FAILED actionable manual command; drag-resize persistence (0.5 s settle) |
| 3 | `src/main/java/bf/game/InputController.java` | **L1**: duplicated empty `else if` collapsed — the entire held-LMB lane (startSwing + the ONLY advanceMining call) was dead code; **L2**: FSM light/charged accepts now call startSwing (FP viewmodel swing); first-char loss: 50 ms guard scoped to the opening key's codepoint + dangling keybind-rebind cancel on char input; console open seeds a fresh "/" line (both paths); ENTER completes a highlighted prediction without dispatching |
| 4 | `src/main/java/bf/ui/Console.java` | applySuggestion preserves the leading `/` (the "no next-word prediction" root cause), replaces the token under the caret, syncs the KitText editor; submit() returns completed-vs-dispatched and clears the editor |
| 5 | `src/main/java/bf/ui/Ui.java` | consoleShownInProd() accessor |
| 6 | `src/main/java/bf/ui/rml/RmlUi.java` | showConsole runs one nUpdate(0) (first-frame layout) + the one-time `[r39-console-truth]` log (host, stage dir, sha256 of console.rml + strata.rcss, .con-shell box, load index, suggestion count, command) |
| 7 | `src/main/java/bf/ui/prod/Screens.java` | con.valid pushed (the permanent `--bad` input styling); kbCancelRebind + cancel-on-open (first-char loss); consoleSuggestionCount/consoleCommandText helpers for the truth log |
| 8 | `src/main/java/bf/world/World.java` | relightChannel marks voxelDirty at every light change (void F1: post-LIT border relights never re-shipped GI slabs); relight drain capped at 4096 cells (23 k pre-poll overshot the 2-6 ms slice into 150-170 ms hitches); budget check every 16 cells |
| 9 | `src/main/java/bf/world/ChunkManager.java` | ensureSpawn/ensureAreaLIT now markRegionDirty (void F3: LIT-after-sweep slots kept stale bytes forever); spiral Euclidean disk → Chebyshev square (void F4: permanently unmeshed diagonal notches) |
| 10 | `src/main/java/bf/gfx/HandRenderer.java` | headRigFor falls back to ItemIcons.weaponModelFor (L4: catalog weapons rendered the generic cleaver) |
| 11 | `src/main/java/bf/gfx/ItemIcons.java` | weaponModelFor accessor (the STRATA catalog binding, now the hand lanes' too) |
| 12 | `src/main/java/bf/gfx/DesignBridge.java` | appendFace matrix branch subtracts the +0.5 m parse shift (L5: weapons floated off the hand) |
| 13 | `src/main/java/bf/ui/CommandDispatcher.java` | /rd + /autosave now persist; /csm + /fov honest "(session only)" notes |
| 14 | `src/main/java/bf/entity/MobManager.java` | findSpot sky gate 10→7 at both sites (tree canopy reopened — the mechanical "so many trees, so few mobs") |
| 15 | `src/main/resources/rmlui_prod/strata.rcss` | 7 illegal `border … solid` shorthands, 6 `!important`, 9 comma font stacks (284 font-face warnings), linear-gradient/background-size, .v6-draft pause backdrop → rgba glass, console shell hardening, negative-space guards |
| 16 | `src/main/resources/rmlui_prod/settings.rml` | topbar wrap + search-input max-width |
| 17 | `src/main/resources/rmlui_prod/inventory.rml` | 960 dp shells clamped max-width 100% |
| 18 | `src/main/resources/rmlui_prod/character_select.rml` | shell clamp |
| 19 | `src/main/resources/boxmodels/vein_walker_v9.json` | 124 dead-bone clip tracks → 0 (mech-bone twins / remaps / merges; numbers verbatim) |
| 20 | `src/main/resources/boxmodels/vein_walker.json` | same — 124 → 0 |
| 21 | `src/main/resources/boxmodels/runeblade_vanguard.json` | 71 → 0 |

## Unchanged-but-included (drop-in identical, for a complete set)

- `src/main/java/bf/gfx/` — AnimRuntime, Atlas, CameraFeedback, CharacterRigs, FeelSettings, PlayerFeel, ThirdPersonFeel (R38 fixes verified present, untouched)
- `src/main/java/bf/entity/` — Player, BoxmodelMob
- `src/main/java/bf/game/` — CombatFx
- `src/main/java/bf/world/` — FluidSystem, Mesher
- `src/main/java/bf/ui/` — BrigadierCommands
- `src/main/resources/rmlui_prod/console.rml` (audited byte-identical — bindings verified against Screens/Console)
- `src/main/resources/boxmodels/` — the other 7 boxmodels
- `src/main/resources/shaders/` — all 12 shaders
- `native/rmlui_bridge.cpp` — reference copy (native-side specs in `R39_NON_BUNDLED_SPECS.md`)

## New files

- `PLAY_LINUX_NVIDIA.sh` — the NVIDIA PRIME offload launcher (`__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia`)
- `APPLY_R39.sh` — checkpoint (git add + commit ONLY) + drop-in + rebuild + battery
- `R39_PATCH_MANIFEST.md` — this file
- `R39_NON_BUNDLED_SPECS.md` — symbol-exact patches OpenCode must apply in files that were not in the handoff bundle (Settings.java, GpuPrefs.java, SettingsRegistry.java, pause.rml, ghost.rml, SaveManager.java hardening)

## Deliberately NOT changed

- `Player.eyeH()` 1.62/1.5 — the two analysis agents conflict (authored `cam_fp` sockets are ~8 cm BELOW the hardcode; the eye law says 1.62 is correct). Changing it could make the "camera too low" complaint WORSE. Decision needs a live A/B (see report §FP-CAM).
- The operator's `user_settings.json` values (textureQualityIdx=2/ULTRA_ANISO + TAA soften by DESIGN) — the honest fix is the documented CRISP recommendation + truthful sampler-proof lines, not a silent settings overwrite.
- `native/rmlui_bridge.cpp` — rebuild requires OpenCode's native toolchain; all needed changes are spec'd instead (event `value` parameter over the stale attribute; the attach-warning log dedup; the prod-loader pre-layout trick).
- Mouse-click selection of console suggestions — needs a native `pick()` API (spec'd); keyboard TAB/arrows/ENTER/ESC is complete.
