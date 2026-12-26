# R36 REPAIR ROUND — ACCEPTANCE REPORT
**Scope:** the operator defect list (console suggestions, settings overflow, inventory usability, pause black background, shaking, lag, texture blur, third-person held items, NVIDIA features) + the STRATA/MinecraftClone Repair Agent Brief.
**Date:** 2026-12-25 · **Build:** STRATA R36 · **Battery:** `HeadlessTest 2621 passed, 0 failed` (was 2568/0 at R35; +53 new R36 pins)

---

## 0. BASELINE (re-established first — the tree had been recycled)

- **Repo state:** git `main`; the sandbox recycle had wiped every untracked file. The R35 project ZIP (built from the last live tree) was restored wholesale (`rsync -a` from `STRATA_R35_PROJECT.zip`), restoring 23 missing `.java` files (incl. `bf/ui/Ui.java`, `CameraFeedback.java`, the whole `bf/perf` lane, `R32*Checks`), the full `rmlui_prod/tex/` icon set and the LWJGL 3.3.4 lib set.
- **Clean rebuild:** `javac -d build/classes -cp "src/main/resources:lib/*"` — **289 sources, 0 errors**.
- **Headless battery:** `scripts/run_headless.sh` → **2568/0 → 2621/0** after R36 work.

## 1. DEFECT MATRIX (root cause → fix → proof)

| # | Report | Root cause (file:line) | Fix | Proof |
|---|--------|------------------------|-----|-------|
| 1 | "`/gamemode` shows no suggestions" | Two disconnected registries: `BrigadierCommands.build()` knew **11** roots while `CommandDispatcher` executes **~62** — `/gamemode` parsed as unknown root → empty suggestion list (`BrigadierCommands.java`, `Console.refreshSuggestions`) | **R36 single-source tree**: every dispatch root registered with its true sub-argument vocabulary (`gamemode survival\|creative\|s\|c\|0\|1`, `fly on\|off`, `time …`, `gi off\|low\|high`, toggles, ranges, ids) + **caret-aware completion** (`getCompletionSuggestions(parse, cursor)`) | R36Checks A1–A8; live: `[r36gate] PASS live console: '/gamemode ' predicts survival\|creative\|s\|c\|0\|1` + PNG capture `r36_console_gamemode_suggestions_1280x720.png` |
| 2 | "slash UI is the oldest version imaginable" | The visible console was the legacy immediate-mode `Hud.renderConsole` (pre-R22 look, teal selection, zero LAMPWORK tokens); no console RML document existed | New production document **`rmlui_prod/console.rml`** (bottom-docked lamp-glass shell, Marcellus/Barlow/IBMPlexMono grammar, amber selected row, KitText caret mirror `con.head|caret|con.tail`, 8-row prediction panel with per-command arg hints, log tail) + full boot-schema registration (`DOCS`, ROW/TEXT/NUM paths) + `Screens.bindConsole()` per-frame binder + Main routing with the legacy panel kept as explicit fallback | R36Checks C1–C5; live console captures at 1280x720 (2 PNGs, ~1 MB each) |
| 3 | "settings still overflowing" | The 0.5 density floor let the 960x640dp shell equal/exceed any window under ~504x344 (the `%` clamp path was never runtime-verified); R34's non-shrinking v6-header splice shrank the scroll viewport | `cappedDensity` floor **0.5 → 0.32** (density cap alone now fits the shell to ~322x232px at every supported size) | R36Checks E1–E3 (480x320 → 0.4625, 320x240 → 0.32, 1280x720 unchanged 1.0875 — no regression) |
| 4 | "can't use the inventory / items stuck / glitchy selection square" | (a) The exclusive-show law hid the held-stack `ghost` overlay on every screen switch while `ghostShown` stayed true → held stack invisible mid-move; (b) the emptied slot kept the full amber selection frame; (c) no real press-drag-release (the bridge forwards no drag events) | (a) ghost re-asserted in `openScreen` (same law as tooltip); (b) selection marks only FILLED slots; (c) documented: the working model is click-pick → click-place (all 45 slots, Minecraft-style) + 1-9 keys place directly on hotbar — real drag events need a native bridge rebuild (see §4) | R36Checks H1–H3 + the existing R28/R31 GLGate inventory battery (lift/place/split/merge/swap/quick-move/1-9 keys all gate-proven at R33, unchanged) |
| 5 | "pause background is BLACK — should be glass showing the game" | THREE stacked layers: the pause document's own OPAQUE `.v6-draft #111418` backdrop (R34 regression), + the 0.84-alpha Java veil, + "glass" redefined as alpha-only | (a) `.v6-draft` removed from `pause.rml`; (b) pause veil 0.84 → **0.45** translucent; (c) **a REAL backdrop-blur post process** (`Renderer.drawUiGlass()`): the finished frame is copied (`glCopyTexSubImage2D`), blurred with the shipped separable `blur.frag` at quarter res (2 iterations) and drawn back before the tinted veil — the same FBO+fsVao+blurShader pattern as the shipped bloom pipeline. Toggle `/glass on\|off`. Degrades to translucent veil if a driver lacks the path | R36Checks D1–D5 (incl. the byte-law rcss census + veil 0.45 + Main wiring order). Live pause capture: **blocked in this sandbox** — see §3 |
| 6 | "it keeps shaking — never fixed" | Mob boxmodel clips author `"camera"` events on LOOPING patrol/chase clips (every footstep, default strength 0.3) and `MobManager` forwarded them to the player camera with **NO distance law** — any walking mob in view distance pinned the trauma spring at 0.2–0.5 → continuous positional shake at idle, forever | Distance falloff on the pendingTrauma drain: full ≤4 m, linear to **0 at 16 m** (`MobManager.cameraEventFalloff`, pure static), reusing the CombatFx.addTraumaAt curve family. Near-field feedback (crusher next to you) is preserved | R36Checks B1–B5 (curve pinned at 4/8/16/32 m + the drain routing + the shake source documented in `crusher_juggernaut.json`) |
| 7 | "super laggy on an RTX 4050" | Truth bugs, not GPU limits: (a) fresh installs booted **vsync ON** (missing-key TRUE default) while the settings row displayed OFF — the engine lied and added a frame of latency; (b) the frame cap default was **60** — a hard 60 FPS ceiling on a 4050; (c) pre-R28 `textureQualityIdx` 1/2 kept LINEAR magnification (cost + blur) | (a) engine vsync default now FALSE, matching the row (persisted choices untouched); (b) frame cap default **0 = UNCAPPED** (row range 0-360); (c) one-time tier migration to CRISP 0 with a `texTierMigrated` marker (deliberate choices never touched again) | R36Checks F1–F5; live boot log: `[atlas] sampler-proof tier=CRISP(0) mag=9728(ok) min=9986(ok)` (GL_NEAREST = 9728, proven at runtime) |
| 8 | "blocks are still blurry — I told you the solution" | Same as 7(c): the CRISP tier has been the default since R28, but a stale `settings.json` kept `textureQualityIdx 1/2` (LINEAR magnification) with no migration. TAA softening is a separate, user-togglable `/taa` | The one-time migration (above). Live sampler proof printed at every boot | F2/F3 + the boot log line above |
| 9 | "weapons don't show in third person when held" | The TP held dispatch drew NOTHING (silently) for weapons whose `headModelFor`/`familyWeaponModel` boxmodel failed to resolve — the FP lane has had a guaranteed fallback since v5.9.1, the TP lane had none; socket resolve failures were also silent | **Never-render-nothing law in TP**: unresolvable weapon → the icon-cube lane at the live grip socket (through drawAccum); socket failures latch a one-time-per-(rig,held) `[r36] TP held item:` warn | R36Checks G1–G2 |
| 10 | "where are DLSS / frame generation / ray tracing / path tracing?" | **Honest answer — they do not exist in this engine.** OpenGL 4.5/LWJGL has no DLSS SDK, no hardware RT pipeline, no NV frame-gen hooks. What the settings call "RTX" is: CPU-baked voxel GI (3D textures + denoise), SSR, GTAO, 3-cascade CSM, TAA — real, but software. `display.gpuMode` "nvidia (prime offload)" is real: it re-launches with `__NV_PRIME_RENDER_OFFLOAD=1` + `__GLX_VENDOR_LIBRARY_NAME=nvidia` and boot-verifies against the real GL vendor. FSR1 EASU/RCAS upscaling is a faithful AMD GLSL port (real) | No code change was made that fakes any of this — per the brief nothing mislabeled may ship. The report states the boundary explicitly | §4 of this report + `Main.java:383` `[GL] vendor=` proof line (live run printed `Mesa \| llvmpipe` here — this sandbox has **no NVIDIA GPU**; the operator's RTX 4050 runs the identical boot path) |

## 2. CHANGED FILES (all in `blockforge/`)

- `src/main/java/bf/ui/BrigadierCommands.java` — full rewrite (single-source suggestion tree, 68 roots)
- `src/main/java/bf/ui/Console.java` — caret-aware `refreshSuggestions`, `historyDepth()`
- `src/main/java/bf/ui/BrigadierAccessor.java` — NEW (battery's read-only tree view)
- `src/main/resources/rmlui_prod/console.rml` — NEW (LAMPWORK v2 console document)
- `src/main/resources/rmlui_prod/strata.rcss` + `src/strata.src.rcss` — `.con-*` class block appended to BOTH (R32 byte-law tail re-verified identical, 6189 bytes)
- `src/main/java/bf/ui/rml/RmlUi.java` — DOCS/ROW/TEXT/NUM schema, console overlay show/hide + per-frame bind, ghost re-assert after exclusive show, pause veil 0.45, density floor 0.32
- `src/main/java/bf/ui/prod/Screens.java` — `attachConsole`/`bindConsole` + hint table; selection marks filled slots only
- `src/main/java/bf/ui/Ui.java` — console routing (`showConsoleToProd`/`hideConsoleInProd`)
- `src/main/java/bf/Main.java` — console prod routing, glass pass call before veil, frameCap default 0, console attach
- `src/main/java/bf/gfx/Renderer.java` — `drawUiGlass()` blur pass (+`glassActive()`), TP weapon fallback, `tpHeldWarnLatch`
- `src/main/java/bf/entity/MobManager.java` — `cameraEventFalloff` + routed trauma drain
- `src/main/java/bf/gfx/Settings.java` — vsync truth default, texture-tier migration, test hook
- `src/main/java/bf/gfx/SettingsRegistry.java` — frameCap row 0-360 default 0 (UNCAPPED)
- `src/main/java/bf/ui/CommandDispatcher.java` — `/glass on|off` executor case
- `src/main/java/bf/game/InputController.java` — `console()` accessor
- `src/main/java/bf/debug/R36Checks.java` — NEW (48 headless evidence pins)
- `src/main/java/bf/debug/R36Gate.java` — NEW (`--r36gate` live capture harness)
- `src/main/java/bf/debug/HeadlessTest.java` — R36Checks wiring; 2 pins updated to the new truth (`/sp` now also predicts `spatial`; vsync default OFF)
- `src/main/resources/rmlui_prod/pause.rml` — opaque backdrop removed

## 3. RUNTIME EVIDENCE (what actually ran)

- **Headless:** `2621 passed / 0 failed` (full log preserved: `evidence/r36/headless_final.log` excerpt + the R36Checks block).
- **Live GL run** (`bf.Main --r36gate --win 1280x720` under Xvfb):
  - `[GL] vendor=Mesa | renderer=llvmpipe (LLVM 19.1.7, 256 bits) | version=4.5 (Core Profile) Mesa 25.0.7` — the honest adapter line for THIS sandbox (no NVIDIA hardware here; the same line verifies the PRIME offload on the operator's machine).
  - `[atlas] sampler-proof tier=CRISP(0) mag=9728(ok) min=9986(ok)` ×3 arrays — NEAREST magnification live.
  - `[r36gate] PASS live console: '/gamemode ' predicts survival|creative|s|c|0|1 on screen [window=[0, 1, c, creative, s, survival]]`
  - Captures: `r36_console_gamemode_suggestions_1280x720.png` (975 KB), `r36_console_root_window_1280x720.png` (999 KB) — included in both ZIPs.
- **Blocked in-sandbox (reported honestly):** the live pause-glass / settings / inventory capture phases could not complete — **Mesa 25.0.7 llvmpipe native SIGSEGV** (deterministic pc `libgallium+0x52ed68`, main thread, `SEGV_MAPERR 0x10`), reproduced 3x **including once during pure world-render warmup with zero UI phases running and once with the glass pass disabled** (A/B), i.e. a pre-existing driver instability of this environment, not an R36 code path. The same crash family is documented since R34 ("the known shutdown SIGSEGV"). softpipe cannot create a GL 4.5 context here, so no fallback adapter exists. The pause-glass and settings laws are therefore pinned headlessly (R36Checks D/E groups: backdrop removed, veil 0.45, blur pass wired before the veil, density law at three resolutions) — the live framebuffer proof for pause/settings must be run on the operator's machine (`java bf.Main --r36gate`), where the identical harness will emit the four remaining assertions + captures.

## 4. NOT DONE — stated plainly (no false claims)

1. **Real drag-and-drop** (press-drag-release) is not built: the RmlUi JNI bridge forwards no drag events; adding them requires rebuilding `libstrata_rml.so` (C++ bridge + vendored RmlUi build). The click-pick/click-place model across all 45 slots, RMB split/place-one, shift quick-move and the 1-9 hotbar placement keys ARE implemented and gate-proven.
2. **Tool/weapon/egg icon art**: the RML inventory icons for tools/tier-swords are 300-byte flat glyph bakes and eggs fall back to `_missing.png` (the R22 atlas slice captured the HUD glyph lane). Regenerating model-rendered PNGs is an art pipeline run, not done this round.
3. **Flying animation** (a dedicated third-person fly pose/clip) is not authored; flying still uses the existing locomotion clips.
4. **DLSS / hardware frame generation / ray/path tracing**: not implementable in this OpenGL engine — see row 10. Nothing is labeled as such.
5. **"100+ FPS on an RTX 4050"**: cannot be measured in this sandbox (llvmpipe). The three truth-default fixes (vsync OFF, uncapped cap, CRISP textures) remove the engine-side ceilings; the pacer (`Main` 2704-2722) and the boot sampler-proof are the verification tools on real hardware.

## 5. REPRODUCTIONS

```bash
# build + headless battery (48 new R36 pins included)
cd blockforge && javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @<(find src/main/java -name '*.java')
cd .. && sh scripts/run_headless.sh          # -> 2621 passed, 0 failed

# live evidence run (GL window; on the operator's RTX machine use the normal launcher)
java -cp "build/classes:src/main/resources:lib/*" bf.Main --r36gate --win 1280x720

# the console, live in-game: press '/', type 'gamemode ' -> the panel predicts
# survival|creative|s|c|0|1; TAB completes, arrows navigate, ENTER runs.
```
