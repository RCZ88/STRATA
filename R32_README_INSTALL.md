# R32 — Install / Overlay Readme

## What this is

The R32 round fixes the four reported regressions and adds the performance
instrumentation backbone. This overlay contains **every changed file and every
new file** — extract it over your game folder and let it replace (drop-in).
Your own `settings.json`, `gpu_prefs.json` and world saves are NOT in this
overlay and will not be touched.

## The four regressions (short version)

1. **Texture blur** — the CRISP tier code was already correct; what was missing
   was proof. The game now logs the *actual* GL sampler state after every
   texture upload and every live settings change:
   `[atlas] sampler-proof tier=CRISP(0) albedo mag=9728(ok) min=9986(ok)`.
   If you ever see `CLOBBERED` there, that line IS the bug report. Also: the
   POM missing-key default now matches the settings row (OFF), so fresh
   installs no longer run parallax while the UI shows it disabled.
   **If textures look blurry on your machine**: open Settings → GRAPHICS →
   Texture quality and set it to CRISP (old overlay-era settings files may
   carry a persisted TRILINEAR choice from before CRISP was the default).
   The log line proves what the GPU really samples with.
2. **Settings UI overflow** — the panel shell is now viewport-bounded
   (`max-width/max-height: 100%`), rows and the footer wrap instead of pushing
   the screen wider, only the middle content scrolls, header/footer stay
   pinned. Verified at 1280x720 / 1920x1080 / 800x600 with the full action
   battery (Apply/Revert/Reset/Close/sliders/toggles/options/GPU restart all
   still dispatch).
3. **White inventory icons** — empty slots now show the intentional empty-slot
   presentation (no img quad at all), and real-but-artless items (spawn eggs
   etc.) show a visible magenta/black checkerboard diagnostic instead of a
   misleading white texture. One stderr line reports each broken asset once:
   `[rml-icon] MISSING ASSET: id=2000 key=egg_mob_husk src="" -> fallback=tex/items/_missing.png`.
4. **Water: everything wavy** — water now classifies each connected body:
   puddles are dead flat, ponds get normal-map ripple only (no heave), rivers
   flow along their channel (no cross-channel ocean swell), lakes/oceans get
   the Gerstner swell scaled by fetch/shoreline/depth, and foam appears only
   where physics says it should (shoaling shorelines, moving water, steep
   crests). The `waterWaves` toggle still turns the whole wave system on/off;
   within it, each body decides for itself.

## Extra in this overlay (performance instrumentation, PERFORMANCE doc §7)

- `bf/perf/PerfEvents.java` — JFR custom events (FramePhase / GiUpload /
  RelightTick / SaveCapture). Visible in JFR recordings as `strata.*`.
- `bf/gfx/GlTimerRing.java` — non-blocking 4-slot GL_TIME_ELAPSED ring for 8
  named passes (never calls GL_QUERY_RESULT on the issuing frame).
- `bf/gfx/GlDebugHook.java` — opt-in GL debug callback (`--gl-debug` /
  `BF_GL_DEBUG=1`): performance warnings + errors, severity MEDIUM+.
- `bf/debug/BenchCsvWriter.java` — per-frame CSV with the exact column set
  from the performance doc (frame_cpu_ms, frame_gpu_ms, gi_upload_bytes, ...).
- `bf/debug/BenchMode.java` — wires the above into the existing bench harness
  (`--bench-frames-out=<path>`, default `bench_frames.csv`).

## Files in this overlay

Changed: `src/main/java/bf/gfx/{Atlas,Renderer,Settings,VertexFormat}.java`,
`src/main/java/bf/world/{Mesher,SurfaceNets}.java`,
`src/main/java/bf/water/{WaterEligibility,WaveField}.java`,
`src/main/java/bf/ui/rml/RmlUi.java`,
`src/main/java/bf/debug/{HeadlessTest,R28Checks,BenchMode}.java`,
`src/main/resources/shaders/water.{vert,frag}`,
`src/main/resources/rmlui_prod/{settings,inventory,character,crafting,armor,codex,ghost}.rml`,
`src/main/resources/rmlui_prod/strata.rcss`, `src/strata.src.rcss`,
`src/main/resources/rmlui_prod/MANIFEST.txt`.

New: `src/main/java/bf/water/WaterEligibility.java`,
`src/main/java/bf/debug/{R32WaterChecks,R32IconChecks,BenchCsvWriter}.java`,
`src/main/java/bf/perf/PerfEvents.java`,
`src/main/java/bf/gfx/{GlTimerRing,GlDebugHook}.java`,
`src/main/resources/rmlui_prod/tex/items/_missing.png`,
`docs/R32_ROOT_CAUSE_TABLE.md`, this file.

NOT in the overlay (yours to keep): `settings.json`, `gpu_prefs.json`,
`controls.json`, saves, `strata.db`.

## Verification status

- Compile: 278 source files, 0 errors.
- HeadlessTest: **2486 passed, 0 failed** (baseline 2449 + 37 new R32 checks,
  zero regressions).
- GLGate (windowed, Xvfb): 1280x720 battery 20/20, exit 0 — water shaders
  compile + render in a live GL context, RmlUi settings/inventory actions
  all dispatch. 1920x1080 + 800x600 runs in the evidence directory.
- The full battery includes the contract pins from every previous round
  (KingTide R27 wave field, R21 shader contracts, Stage3A region curl,
  R25/R28 icon + blur batteries — all green).
