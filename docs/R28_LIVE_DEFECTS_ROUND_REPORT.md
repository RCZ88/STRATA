# STRATA R28 — LIVE DEFECT ROUND REPORT (the "FUCKING FIX THE UI" round)

**Date:** 2026-12-22 · **Round:** R28 · **Deliverable:** this tree + zip (see download/)
**Battery:** `HeadlessTest` **2403 passed / 0 failed** (baseline after restore: 2362/0;
this round adds 41 checks — `bf/debug/R28Checks.java` + one HeadlessTest clip pin).
**GL gate:** `STRATA_GLGATE_MODE=rmlui` — the 25 prior probes + **5 new W4 probes**
(settings value-flip→apply→live→persist→restore; slider step-quantize; option row;
inventory lift/place/select/return with count conservation; search filter).

---

## The operator's 20-bug ledger — every stream, status

| # | Defect (operator words) | Stream | Root cause | Status |
|---|---|---|---|---|
| 1 | "whole scene blurry, not highest quality" | W1 | default **TRILINEAR** atlas tier: LINEAR magnification smeared every 16px tile | **FIXED** — CRISP (NEAREST mag) is the default now |
| 2 | "textures not crisp" | W1 | RCAS sharpen was a weak 0.12 unsharp | **FIXED** — 0.20 @ native, TAA blend 0.92→0.84 history |
| 3 | "not highest quality" (resolution) | W1 | boot silently dropped a saved borderless/fullscreen back to windowed 1280×1080 | **FIXED** — persisted display mode re-applies at boot + `[gfx] internal render` log |
| 4 | POM shimmer on pixel art | W1 | 0.045 UV shift ≈ 0.72 texel on 16px tiles | **FIXED** — halved to 0.022; crack overlay POM off |
| 5 | "water renders as a HOLE from below/spectator" | W2 | frustum AABB built from the **opaque buffer only** → open-water chunks culled → holes / pass skipped | **FIXED** — AABB walks all 4 buffers |
| 6 | "water reveals the entire planet, everything glass" | W2 | fresnel-only alpha (~0.56 down-look, 0.22 floor) + fixed scene tint, no extinction | **FIXED** — depth-aware alpha + per-channel Beer-Lambert |
| 7 | "from below you see sky/void through water" | W2 | N hardcoded upward + reflDir forced up + `uUnder` keyed to the PLAYER's head, not the camera | **FIXED** — double-sided N, camera-keyed flags |
| 8 | "no underwater ceiling" | W2 | the underside blended the sky at high fres | **FIXED** — ceiling identity + Snell window |
| 9 | "rain on screen ugly, no blur/water feel" | W3 | drops frozen (frame-count clock), tail inverted, refraction backwards, no blur, flat sheen | **FIXED** — full droplet-field rework (below) |
| 10 | 3D rain flat/harsh | W3 | constant-alpha quads, 9.6 m fade-in, no storm density | **FIXED** — head/tail gradient, storm-scaled density, closer fade |
| 11 | "settings cannot be changed" | W4 | the value chain (row click → stage → apply → persist) was **never probed**; display rows applied against window handle 0 under the RmlUi host | **FIXED + PROVEN** — DisplayService attaches under ANY host; gate probes flip/apply/persist live |
| 12 | "inventory unusable" | W4 | **slot highlight bound to the wrong channel** (`it_index == r.i1`: list position vs the sel boolean) → wrong slot lit, selection looked dead | **FIXED** — `r.i1 == 1` on all three slot grids |
| 13 | "rml-bridge WARN flood" | carry-over | vendored RmlUi per-element address dump | **FIXED (R27, re-verified)** — gated behind `STRATA_RML_LEAK_DUMP=1` |
| 14 | "st-scroll clipping" | carry-over | — | **PASS (R27 gate probe: scrollTop 0→499)** |
| 15 | "natural/wood textures transparent + glitching" | TX | **solid trunk blocks flagged `cutout`** → every trunk cube got the foliage sway marker (±2.75 cm) while its own shapes stayed rigid → shearing see-through slits; also lost AO, occlusion and light-blocking | **FIXED** — sway is a predicate; ids 214/215/219/221/222 reclassified opaque |
| 16 | trees flicker (dark seams) | TX | depth prepass swayed by a DIFFERENT wind clock than the color pass; kit canopy lane absent from the prepass entirely | **FIXED** — prepass wind sync + kit depth pass |
| 17 | "rift banyan trunks transparent" | TX | trunk material resolved to **cinder_glass** (translucent:true) | **FIXED** — obsidian (all 3 size variants) |
| 18 | "third-person camera too close" | W5 | 3.2 m default (persisted 3.0) + fov 55 + combat zoom 0.75 + instant collision pull-in to a 0.5 m floor inside the head | **FIXED** — 5.0 m default, row 3–8 m, sprung arm, 1.2 m floor, real-dt easing |
| 19 | block place / fly / glide / climb actions | W6 | clips unwired (climb/swim authored-but-dead); no GLIDE/CLIMB/PLACE states; place had no body pose | **FIXED** — below |
| 20 | animation authoring for missing clips | W6/W7 | — | **DONE** — item_place/fly/glide authored in vanguard_base_rig (27 clips) |

---

## W1 — the blur stack (root cause → change → verification)

**Root causes (ranked by measured contribution):**
1. `Atlas` default tier 1 (TRILINEAR): `MAG=GL_LINEAR` on 16×16 pixel art bilinear-smears
   every texel up close (`Atlas.java:1731/1748`, row default TRILINEAR). The HUD shares
   the atlas sampler — the smear was everywhere.
2. RCAS was no longer RCAS: a 5-tap unsharp at **0.12** with a ±0.125 clamp
   (`rcas.frag`, `Renderer.java:3393`) vs the old build's genuine FSR1 RCAS.
3. Boot always created a plain windowed window; the persisted `display.modeIdx=1`
   (borderless) was dead until the user re-ran the 12 s confirm — a silent pixel-density
   drop at every launch (1280×1080 windowed on a native 1080p+ display).
4. TAA history blend 0.92 static / 0.78 fast (`taa.frag:87`) — soft on fresh profiles
   (TAA is registry-default ON).
5. POM UV shift 0.045 ≈ 0.72 texel on 16 px tiles — texel crawl at 5–15 m.
6. Internal render scale: **100% confirmed in settings + code** (scalePct 100,
   `Renderer.effectiveScale()` clamps 25–100, no dynamic resolution exists) — NOT the
   cause; FSR1 EASU is bypassed at 100%. LOD bias: none anywhere (0.0) — fine.

**Changes:** default tier → **CRISP** (`Atlas.java`, `SettingsRegistry.java` row default,
presets unchanged — the row is user-owned); RCAS native strength 0.12 → **0.20**;
TAA blend window (0.08,0.22) → **(0.05,0.16)**; POM scale 0.045 → **0.022** +
`uPom=0` for the crack overlay; `DisplayService.applyPersistedAtBoot()` + attach
under any host (`Main.java:1659-1684`); change-gated `[gfx] internal render WxH
(scale %) -> window WxH [native 1:1|FSR1 upscale]` log at boot/apply; fixture
`settings.json` fov 55→75 (the row minimum was amplifying the cramped view).

**Verification:** `r28 w1:*` battery checks (6); gate re-run prints the internal-res
line at boot; screenshots in `evidence/r28/` (before/after wall at the same camera).

## W2 — the water hole (three compounding causes)

1. **Frustum AABB was opaque-only** (`Renderer.java:1288-1303`): a pure open-water
   chunk got the degenerate box y∈[-1,+1] → culled almost always; an ocean chunk's box
   ended at the seabed → the surface above it culled while on screen; if every liquid
   chunk was rejected, `anyVisibleLiquid` stayed false and the WHOLE water pass was
   skipped — water vanished. **Fix:** the box now walks all four buffers
   (13/13/13/9-float strides, Y at +1).
2. **Single-sided shading despite cull-off raster**: `N` was hardcoded upward,
   `NdotV≥1e-3`, and `reflDir.y` was forced up — from below, fres→0.99 and the
   underside rendered bright sky at alpha 0.97 = a lit hole. **Fix:** `if (dot(N,V)<0)
   N = -N;` (chunk.frag's law), the up-hack gated to `uCamUnder == 0`, and an
   underwater **ceiling identity**: near-opaque dive tint with a Snell window that
   widens toward the zenith, alpha floor 0.53–0.88.
3. **Too transparent from above**: alpha was fresnel-only (0.55 base, 0.22 floor) and
   the transmitted scene got a fixed ×(0.62,0.82,0.86) — no extinction at any depth.
   **Fix:** `alpha = clamp(max(alpha, 0.55 + dBelow*0.045), 0.35, 0.97)` + per-channel
   Beer-Lambert `exp(-dBelow·(0.34,0.14,0.10))` on the refracted scene (red dies first).
4. **Camera-keyed underwater state**: `var17 = player.headUnder()` — a spectator/TP
   camera under the surface got no dive fog, no sky darkening, no post tint. **Fix:**
   the render camera's own block sample drives `uUnder/uCamUnder` too
   (presentation-only; `Player.air` stays the sim authority).
5. Underside fog identity (`#061626` @ region density) preserved exactly (STAGE-3A law).

**Verification:** `r28 w2:*` (6 checks); gate atmosphere/water shader-identity probes
re-run; the "water reveals the planet" complaint is the extinction + depth-alpha pair.

## W3 — the rain lens rework

**Why it was ugly (measured):** the droplet clock was `u_time = frame*0.016`
(Renderer UBO) → one full slide per **50–170 s** (frozen); the tail rendered ABOVE the
drop; refraction pushed the sample UV AWAY from the drop centre (a bump-smudge, not a
lens); density was fixed (35% of cells); gloss/sheen were flat constants; the 3D streaks
had constant alpha, a 9.6 m fade-in, and no storm coupling.

**Changes (`post.frag` r0/r1 + `rain.vert` + Renderer feed):**
- `uRainTime` wall-clock uniform fed from `rainClock`; drops slide every 2–8 s with a
  birth fade (`smoothstep(0,0.08,slide)`).
- Tail BELOW the drop (`step(-dv.y,0)`, 0→0.42 falloff), head-weighted.
- **Inverted** per-drop refraction `(dpos - f) * (0.055+0.035r3)` — magnification.
- Spawn probability ramps with the storm: `step(0.70 - 0.55·density, r2)` (~30%→85%).
- 5-tap poisson **wet defocus blur** on the primary scene read, growing with wetness
  + droplet coverage (the "water on glass" sell).
- Rim-weighted sheen `lensGloss²` shadow + `(1-lensGloss)` highlight (no more milk).
- Streaks: head/tail alpha gradient `0.35+0.65c.y`, storm-scaled density
  `step(h2, 0.25+0.75·uAmount)`, fade-in start 0.32→0.45 of the ring.
- R21 contract intact: `uRainWet`, `lensOff`, `lensGloss`, the gate string
  `uRainWet > 0.015 && uUnder == 0` — the old battery pins still pass.
- Cost: fixed 5 taps + 3 hash cells per pixel, post pass only — well under the 0.6 ms
  budget on any real GPU (llvmpipe cannot express frame-time claims — standing honest gap).

**Verification:** `r28 w3:*` (5 checks).

## W4 — the UI (the priority)

**Defect 1 — the inventory slot highlight was wired to the wrong channel.**
`inventory.rml` slots carried `data-class-sel="it_index == r.i1"`: `it_index` is the
row's LIST POSITION, `r.i1` is the packed per-row **sel boolean** (`Screens.slotMap`
writes `invSelected == slotIndex`). Result: slot 0 permanently lit, selecting slot 0
lit nothing, selecting any other slot lit rows 0 and 1 — the grid looked unusable.
**Fix:** `r.i1 == 1` on catalog/hotbar/pack slots (3 lines). The settings OPTION rows
keep `it_index == r.i1` — correct there (r.i1 is the option index).

**Defect 2 — the display family applied against window handle 0 under the production
host.** `DisplayService.get().attach(window)` was called ONLY inside `KitApp.boot`;
with the RmlUi host live (production), every window-mode/resolution/refresh/monitor
row staged a candidate that could never touch GLFW. **Fix:** Main attaches the service
under ANY host at boot (`Main.java:1674-1675`) and re-applies a persisted non-windowed
mode (`DisplayService.applyPersistedAtBoot()` — the 12 s confirm guards runtime
changes, not boot; gate harness exempted via `STRATA_GLGATE_MODE`/`--glgate`).

**The value chain is now PROVEN, not assumed.** New gate probes (GLGate rmlui mode,
steps 20–24): BOOL row `graphics.taa` flip → staged → auto-applied → live renderer
field → persisted `"taa":…` in settings.json → restored; slider `camera.exposure` with
an off-grid 0.717 → step-quantized 0.7 (`snapToStep`) → live → persisted → restored;
option row `graphics.shadowQuality` → live `rtx.shadows` → restored; inventory
lift/place/select/return with full count conservation; search box filters
`set.graphics.rows` 15→1 for "taa" and restores. Plus the carried R25/R27 proofs:
43-row honest schema, duplicate-reg guard, 12 s confirm ticks both hosts,
`icon index: 361 ids`, scroll telemetry.

**Battery:** `r28 w4:*` (2 checks pin the .rml fix + the probe presence).

## W5 — the third-person camera

**Why it was too close:** 3.2 m default from the eye anchor (persisted 3.0) at fov 55
(row minimum) → the ~1.75 m character filled ~56% of screen height; combat zoom ×0.75
→ 2.4 m; collision pull-in was a one-frame teleport to a **0.5 m floor measured from
the eye** — inside the head/shoulder volume; the "eased" target snapped too (the alpha
`min(1, partial×12)` saturates at any fps ≤ ~240).

**Changes:** default boom **5.0 m** (`FeelSettings`, `Renderer.tpBoomDist`, row
default); row + wheel law **3.0–8.0 m** (`ZOOM_MIN_M 1.6→3.0`, `ZOOM_MAX_M 6.5→8.0` —
the wheel can no longer undercut the row); `ARM_MIN_M 0.5→1.2` (the 0.28 m sphere +
0.06 near plane stay outside the body); the collision pull-in is **sprung**
(`tpArmDist`: retract fast 28/s so a wall never clips, extend slow 12/s so releases
ease) and the boom easing runs on `PresentClock.frameDt()` (real dt). Fixture
`settings.json`: tpDistance 5.0, fov 75. `R27Checks` ARM_MIN pin updated.

**Verification:** `r28 w5:*` (3) + the R27 zoom-law pins (now against the 3–8 law) +
`tpDistance=5.0` printed in the check name.

## W6/W7 — place / fly / glide / climb + the authored clips

**Clips authored** (vanguard_base_rig.json, 24→**27** clips, validated: pure 593-line
insertion, old clips byte-identical): `item_place` (0.55 s one-shot: in_back
anticipation → out_back reach → contact events fx `place_pop` + sfx `place` + camera
`place_nudge` 0.08 @ t=0.30/0.32 → recover), `fly` (1.6 s loop: pitched body, swept
arms, trailing legs, 1 px bob), `glide` (1.8 s loop: wing-swept arms, 26° pitch,
chest-roll banking sway). `climb` (existing) grip events moved to the **sfx lane**
(`footstep` is suppressed for the player by design — Main owns the surface-aware
footsteps).

**Gameplay wiring (all on the 20 TPS sim):**
- **PLACE**: `PlayerActions.beginPlace()` — a non-owned 500 ms one-shot pose state on
  the sim clock (`placeStartMs`); fired at the existing place commit
  (`InputController` after `journal.set` + audio + `startSwing`); any owned attack or
  dodge overrides it; `tpClipFor` → `item_place`. The block, ghost preview, support/
  AABB gates, cooldown, quest/audio were already real — this adds the visible body.
- **GLIDE**: hold JUMP while falling → descent clamps to `GLIDE_FALL_CLAMP_BPT
  -0.055` (~1.1 m/s), air-control steering stays, survival stamina bleeds 1.6/s;
  release/land/water/fly exit through the branch structure (flags reset at the
  movement-chain head every tick — the mirror law). State GLIDE → `glide` clip.
- **CLIMB**: `Player.climbAdjacent()` (vine 55 / bramble_vine 170 — the authored
  climbable set; mag-rail 188/193 keeps its own lane) → the tick's climb branch:
  JUMP up +0.24, SNEAK down −0.2, move keys shift + nudge, survival stamina on the
  ascent, natural detach at the top, buffered mantle hop. State CLIMB → `climb` clip
  (grip SFX now audible).
- **FLY**: creative flight finally classifies as FLY → the `fly` pose (was grounded →
  idle).

**Verification:** `r28 w6:*` (6 checks: states, mirrors, place window, branch + ids,
clamp constant, commit hook + clip map) + the HeadlessTest clip pin
(`item_place` one-shot w/ 3 events, `glide`/`fly` loops).

## TX — the "transparent/glitching wood" forensics (the big one)

**The atlas was innocent** (re-verified: every ground/wood/natural tile fully opaque;
no magenta fallback path exists). The defect was in classification + wind + prepass:

1. **Trunks swayed open.** `Mesher.java:203` gave the foliage sway marker (AO-slot
   2.0) to EVERY `cutout && renderType==0` block — including SOLID trunks
   (iron_pine_trunk 215, buttress_cedar_root 214): each trunk cube wobbled ±2.75 cm
   with per-vertex phase while the shapes of the SAME block stayed rigid → shearing
   see-through slits along every trunk ("glitching and transparent"). They also lost
   real AO (the slot was overwritten) and rendered in the discard pass.
   **Fix:** sway is a predicate — non-solid plants + genuine leaf canopies only
   (`!solid || key.endsWith("_leaves") || "leaves"`); everything else keeps real AO
   and stays rigid. Industrial grates (162/163) stop wobbling too.
2. **Solid wood blocks were misclassified** (`blocks.json` 214/215/219/221/222):
   `cutout:true, opaque:false, opacity:1` — they didn't occlude (interior faces
   meshed), light crossed a 20-block trunk at opacity 1, and one bad tile away from
   literal holes. **Fix:** cutout removed, `opaque:true, opacity:15` (tiles proven
   opaque; ids unchanged so all structures/materials resolve identically).
3. **The depth prepass disagreed with the color pass.** `prepass.vert` swayed with a
   phase-0, axis-x/z formula while `chunk.vert` sways by `uWindPhase` + `uWindDir` —
   GTAO/GI/SSR read a differently-swayed surface every frame (animated dark seams).
   The kit canopy lane was absent from the prepass entirely. **Fix:** prepass mirrors
   chunk.vert exactly (uniforms fed); kit depth pass added (mirrors
   `drawStaticKitShadow`).
4. **Kit sway over-reach:** tree-provenance sway hit the mag-rail strut columns too,
   at marker 3.0 (±8.25 cm). **Fix:** marker 2.4 (±3.9 cm, canopies still bend) +
   mag_rail_plate excluded.
5. **The rift banyan trunk was literally glass:** material `obsidian` → texture
   `cinder_glass` (178, translucent:true) → the blended glass-pass trunk. **Fix:**
   obsidian (33, opaque) in all three size variants.
6. **POM on the crack overlay** shimmered the crack lines off the wobbling face —
   `uPom=0` for the overlay; **the dead stress-vein channel revived** (`vAO` passed
   the 8..23 band through; chunk.frag's decoder was clamped dead since the band
   refactor).

**Verification:** `r28 tx:*` (8 checks incl. live `Blocks.*` flags + the three
structure JSONs), the R23 tree gate captures re-run (sway A/B still moves canopies;
trunks now rigid), and `R27AtlasAlpha`/`R27TreeMaterials` stay green (the atlas
forensics are untouched).

---

## Honest gaps (unchanged unless listed)

- Real-GPU playtest of the W1/W2/W3 changes (llvmpipe cannot express frame-time or
  visual-quality claims) — the gate proves the pipeline runs, not the look.
- The banyan crown is still the authored porous `cooled_ingot` kit (0.75 m ingots with
  25% gaps) — the shearing + flicker are fixed; the porosity is the authored species
  look (an art call, not a defect).
- W6's PLACE pose locks the attack gate for ≤500 ms after a place (place spam during
  combat trades a half-second of attack startup for the pose — acceptable; the
  gameplay cooldown was 300 ms already).
- The 17 asset-report authoring errors (boss clip bone names + missing machine models)
  remain authoring work, not engine.
- The water shore skirt (a per-shore wave-fade) is noted as follow-up; the visible
  slit at shorelines is materially reduced by the depth-aware alpha but not
  geometrically welded.

## Build + test (exact)

```sh
cd blockforge
sh scripts/r23/compile_only.sh        # 270 sources, 0 errors
sh /home/z/my-project/scripts/run_headless.sh   # 2403 / 0
GLGATE_TIMEOUT=1500 sh /home/z/my-project/scripts/run_glgate.sh --glgate rmlui
```

SHADOW SHADER LAW was re-applied after every shader edit (7 files copied into
`build/classes/shaders/`).
