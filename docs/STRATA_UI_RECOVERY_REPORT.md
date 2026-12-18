# STRATA 1.0.1 — UI RECOVERY REPORT

**Round:** STRATA-1.0.1 (UI recovery + complete player-interface overhaul), on the
STRATA-1.0 tree. **HeadlessTest: 1825 passed, 0 failed.** GLGate uiprod: see
§7 (the gate caught one would-be ship-stopper this round — §7.2).

**Wave commits (this round):**

| Wave | Commit | Content |
| --- | --- | --- |
| W0 boot repair | `c4e044e` | BootProbe reference-resolution integrity + LWJGL jar-set gate + launcher self-healing |
| W1 settings | `9b8a0a2` | Schema r13.2: CAMERA category (FOV!), real quality tiers, presets + CUSTOM, migration |
| W2+W3+W4 | `92371f8` | Equipment picker/compare/equip + save round trip, visual codex, UI-reachable graphs, hotbar clamp |
| R15/R16 baseline | `c50be11` | The previously-never-committed R15/R16 tree (see §9 honesty note) |
| Black-screen fix | `7d9c0c1` | Pre-init shadow-tier guard (caught by the gate, not by logic tests) |

---

## 1. P0 — THE OPERATOR'S FEDORA CRASH, ROOT-CAUSED

The launch log:

```
[crash] thread=main java.lang.NoClassDefFoundError: bf/world/World$LightScratch
    at bf.world.World.<clinit>(World.java:111)
```

Findings:

1. **The shipped zip is NOT missing the class.** `STRATA_1_0_PART2_GAME_CODE_AND_CONTENT.zip`
   contains `build/classes/bf/world/World$LightScratch.class` (504 bytes) and
   every `bf/util` class it depends on. Verified by direct listing.
2. **The operator's install was a mixed unzip-over-install**: a new
   `World.class` (the crash line 111 matches the new source exactly) next to a
   missing nested class from the same compile unit.
3. **The old launcher could not catch it.** `BootProbe.verifyClassesDir` loaded
   every shipped class with `Class.forName(name, false, loader)` — loading a
   class never *resolves* the types it references, so the missing
   `World$LightScratch` passed the integrity gate and the game died at the first
   `World.<clinit>`.

### The fix (three layers)

- **BootProbe strict integrity** now constant-pool-scans every shipped class
  and resolves every referenced type (still without running any static
  initializer). Negative test: deleting `World$LightScratch.class` produces
  `bf.world.World -> bf.world.World$LightScratch (missing)` — the probe now
  catches exactly the state that reached the operator.
- **Launcher self-healing** rebuilds from the shipped sources when the strict
  probe fails (`rm -rf build/classes` + full recompile), and the build stamp
  moved to `STRATA-1.0.1` so every upgrading install takes that one-time clean
  rebuild. The Windows `.bat` stamp (`v5.8`, which forced a rebuild on *every*
  boot) was aligned.
- **A fresh isolated build** (rm -rf + compile + strict probe + LWJGL probe) is
  now part of `scripts/build_strata10.sh`, so a shipped zip can never contain a
  mixed class set.

**Operator quick-fix without re-downloading:** run `./play-linux-mac.sh --rebuild`
once in the existing install (needs a JDK; the operator's Fedora has one). That
recompiles every class from the shipped sources — the `World$LightScratch`
error disappears.

## 2. P0 — THE LWJGL VERSION-MISMATCH WARNING

```
[LWJGL] [ERROR] Incompatible Java and native library versions detected.
```

The shipped release carries one consistent LWJGL 3.3.3 family. The error means
the operator's `lib/` held **stale jars from an older install next to the new
ones** (unzip-over-install), and `lib/*` puts every jar on the classpath.

Fixes:

- `play-linux-mac.sh` now runs a **pure-POSIX lib guardian before anything
  needs the classes**: every `lwjgl*.jar` whose version differs from the newest
  core `lwjgl-<v>.jar` is moved to `lib/stale/` (kept, never deleted).
- `PLAY_WINDOWS.bat` runs the same rule through the new `BootProbe lwjglfix`
  mode; `BootProbe lwjgl` is a check-only mode the launchers use as a hard gate
  (inconsistent set -> boot refuses with exact instructions).
- `libdecor-gtk.so`: the other log line is the distro's Wayland decoration
  plugin; GLFW falls back to its own decorations and the game continues. It is
  harmless distro noise, documented, not fixable from inside the game.

## 3. P1 — SETTINGS SYSTEM

### 3.1 The "11 registered settings" screenshot explained

The screenshot showed the GRAPHICS tab only: 11 `graphics.*` rows were all that
category ever had under schema r13.1. The registry actually held 27 rows across
four categories — but they were **never reachable from the graphics screen**, a
hard-coded `27 total` test kept the count frozen, and FOV did not exist at all.
The reconciliation: schema **r13.2**, 31 settings, counted **per category** and
asserted per category (`R14Checks`), with the full
UI-control→registry→consumer→persistence→validation→test mapping in
`STRATA_UI_SETTINGS_CONSUMER_MATRIX.json`.

### 3.2 The operator's three demands, answered with real consumers

- **"WHERES THE FIELD OF VIEW SETTINGS"** — new **CAMERA** tab:
  `camera.fov` 55–110° (default 85; the same `fov` persistence key the engine
  has round-tripped since v5.x) with a live slider — the value writes
  `Renderer.rtx.fov`, which the real camera projection consumes every frame
  (verified live by the GLGate FOV choke-point check), plus `camera.exposure`
  to the tone-map EV. Live, no restart, persisted.
- **"GRAPHICS LOW MEDIUM HIGH [ULTRA] FOR THE BLOOM — WHY IS IT ONLY APPLIED
  FOR ONE SETTING"** — the master preset now coexists with **per-effect
  quality rows, each of which changes measured rendering behavior**:
  - `graphics.shadowQuality` OFF / LOW 1024 / HIGH 2048 (default) / ULTRA 4096 —
    `Renderer.setShadowSize` really reallocates the 3-layer CSM texture array
    (llvmpipe capped at 1024).
  - `graphics.voxelGiQuality` OFF / STANDARD / HIGH — writes the shader's
    existing `rtx.gi` 0/1/2 tier.
  - `graphics.bloomQuality` OFF / STANDARD / HIGH — the engine's real
    bloom/bloomHigh pass tiers.
  - `graphics.bloomIntensity` and `graphics.sharpenStrength` 0–200% sliders
    scaling the real `uBloomAmt` / RCAS `uSharpness` uniforms.
  - AO/SSR/POM/fog/vignette stay honest on/off rows — the passes have no real
    quality tiers, and none were invented.
- **A preset that lies about its contents is worse than none** — one
  `GRAPHIC_PRESETS` table in `Settings` is the single authority for
  `applyPreset`, `stagePreset`, `detectPreset` and `detectStagedPreset`.
  Picking LOW/MEDIUM/HIGH/ULTRA stages every owned row so they flip visibly;
  hand-editing any row flips the profile row to **CUSTOM** — in the UI *and* in
  the persisted file. Old settings.json files migrate once (verified: old
  booleans map to the equivalent tiers, `rtgi=true` on an ultra-preset file maps
  to HIGH not STANDARD).

### 3.3 Display / GPU (verified intact from R14B, plus gates)

Window mode / resolution / refresh / monitor still flow through the
DisplayService **12-second confirmation transaction** (KEEP reverts-on-timeout
verified by the gate); GPU preference is Linux
auto/integrated/nvidia-offload vs Windows GPU preference with saved-preference,
detected-adapter and active-renderer reported as three distinct facts and a
SAVE+RESTART path (an initialized GL context is never claimed to switch
adapters in place).

## 4. P2 — INVENTORY & EQUIPMENT WORKFLOW

The paper doll rendered but "cannot reliably discover and equip owned armor":
the only equip path was holding an item on the cursor. Fixed with the real
workflow, all through the **same authoritative PlayerInventory + Equipment**:

1. **Click a doll slot** → the **FITTING PICKER**: owned, compatible pieces from
   the real pack (deduped, mk-descending, count chips) — never a UI-only
   inventory.
2. **Select a candidate** → the **COMPARE readout** against the currently worn
   piece: DEF / DR% / POISE deltas with `^/v` arrows, the four canon hazard
   resists (GLOOM/THERMAL/PRESSURE/THIN AIR), MK grade, set name, owned count.
   No fabricated fields (weight/condition do not exist in armor canon and were
   not invented).
3. **EQUIP** runs the authoritative contract, now in `Equipment.equipFromPack`
   (testable headless): piece must exist and be intact → pack must OWN one →
   consume exactly one → previous occupant swaps back into the pack →
   pack-full reverts everything and reports honestly. Main layers the legacy
   `equippedArmor`/`armorDefense` mirrors on top; the paper doll re-renders from
   the same state.
4. **UNEQUIP SLOT** is an explicit picker action (row-click no longer
   instantly unequips), **CLOSE** cancels.
5. **The save round trip** — `capturePlayerMeta` never persisted the worn rig
   (worn pieces are not in `inv_N`), so **every restart silently stripped the
   player's armor**. `SaveManager` now writes meta `equipped` through
   `Equipment.encoded()` and the boot restores it through the same equip path
   (unknown/broken ids dropped honestly). The codec (including garbage
   refusal) is verified by the R17 battery.

The three weapon sockets remain display-only (modular-vs-Mk ruling still
pending, unchanged scope), and the FEET slot naming stays `BOOTS // MAG-BOOTS`
per the established slot-label contract.

## 5. P3 — CODEX & PERFORMANCE NAVIGATION

- **Codex visuals**: `GuideData.iconId` / `mobIconDraw` existed and were tested
  but had **no production consumer** — every entry rendered text-only. Cards
  now render their resolved block-atlas cube / item glyph / boxmodel
  projection, and mob rows resolve their canon **spawn-egg icon** (the R16 egg
  glyphs) with the tested bestiary badge initials as fallback.
- **F4 graphs**: the keybinding audit holds — F3 = compact corner overlay
  (full mission layout, R16), F4 = the expanded ProfilerOverlay pages
  (GPU/SYSTEM/ALL/STATS with the frame/tick graphs), both rebindable through
  the CONTROLS screen, no collision with F10 (RTX GI view) or F11
  (fullscreen). **New:** the pause menu gained PERFORMANCE DIAGNOSTICS, which
  opens the F4 STATS page through the UI — the graph view no longer requires
  knowing the shortcut.
- No GPU-timing fabrication: the graphs read the existing FrameStats /
  GcMonitor / renderer timing rings.

## 6. P4 — HOTBAR & RESPONSIVE LAYOUT

The HUD hotbar's slot size scaled with window **height only**, so narrow
(portrait / split-screen) windows pushed it past the screen edges. The slot
size now also clamps so the bar fits **96% of window width** (16px floor).
Inventory/pause were re-verified by the gate at 960x540, 1280x720 and
1920x1080 (the responsive-scale checks passed both before and after this
round).

## 7. TESTING — AND WHAT THE VISUAL GATE CAUGHT

### 7.1 Automated

- **HeadlessTest: 1825 passed, 0 failed** (includes the new R17Checks battery:
  tier wiring, migration, preset/CUSTOM truth, the full equip contract,
  codec round trip, BootProbe jar parsing).
- **BootProbe strict integrity:** 490 classes, all references resolved; the
  mixed-install negative test fails exactly as designed; `lwjgl` gate green.
- **GLGate uiprod (Xvfb + llvmpipe):** 39 interaction checks PASS
  (inventory move/split/place, crafting consume, armor/character/controls
  bindings, registry staging + apply/revert, AudioBus faders, the 12-second
  display confirm + timeout, TAB focus, responsive inventory at three
  resolutions, settings rows = 31 from the registry schema, FOV choke point
  live).
- **Hardware honesty:** everything above is llvmpipe/Xvfb. No claim is made
  about the operator's Intel Arc / NVIDIA hardware other than the
  §10 verification procedure.

### 7.2 The regression the gate caught (and logic tests could not)

The first full-gate run of this round: **39 logic checks green, but every
capture was 100% black** — including the pre-UI world frame. The A/B bisect
(`scripts/r17/ab_world_capture.sh`: the *shipped* 1.0 classes vs the *current*
tree under the identical harness) pinned it: shipped = 59,741 distinct colors,
current = black. Root cause: the new `Settings.apply → setShadowSize` ran at
boot *before* `renderer.init()`, when `shadowFbo` is still 0 — it bound the
**default framebuffer** and set `glDrawBuffer(GL_NONE)` on it, so every final
post pass drew into the void. Fixed with a pre-init guard (the tier is recorded
and `initPhase7` materializes it); after the fix the same capture reads 59,820
distinct colors. This is precisely why the acceptance law requires captures,
not passing tests.

## 8. DELIVERABLES

- `STRATA_UI_RECOVERY_REPORT.md` (this file)
- `STRATA_UI_SETTINGS_CONSUMER_MATRIX.json` — all 31 settings mapped
- `STRATA_UI_INTERACTION_ACCEPTANCE.md` — per-feature acceptance + the
  user-side Linux verification procedure
- `STRATA_UI_VISUAL_EVIDENCE/` — the final gate captures (world + every
  production screen at the gate resolutions)
- Wave commits: `c4e044e`, `9b8a0a2`, `92371f8`, `c50be11`, `7d9c0c1`
  (tag `strata-1.0.1-knowngood` at the release commit)

## 9. HONEST NOTES

- **The R15/R16 baseline was never committed.** The previous session reported
  wave commits (`3822f85`, `aafbf5d`, `3eb03d7`, `1e3e723`) that do not exist
  in this repository's history — every file from those rounds sat uncommitted
  in the working tree since R14B (`03d5a93`). `c50be11` lands that found tree
  whole. Intermediate wave commits (W0–W2) therefore contain only their own
  file groups; a checkout of those intermediate commits alone would not build
  because the baseline files ride in `c50be11`. The complete, building,
  1825/0-green tree is the release commit + tag.
- One gate check ("crafting tag buttons have text pixels") failed only as a
  symptom of the black-screen regression and passes on the fixed tree (§7).
- Equipment wear/condition/weight do not exist in armor canon; the compare
  panel shows the real fields only.

## 10. REMAINING HARDWARE-DEPENDENT, UNVERIFIED ITEMS

Verified on llvmpipe/Xvfb only — needs the operator's real hardware:

1. F11 exclusive-fullscreen switch on the Intel Arc + XWayland/Wayland
   (borderless + windowed verified in harness).
2. Resolution/refresh enumeration on the actual monitor (the harness uses
   Xvfb's fixed mode list; the code path is the real `glfwGetVideoModes`).
3. The discrete-GPU restart path (DRI_PRIME/PRIME offload env) on real hybrid
   drivers.
4. ULTRA shadow (4096) tier performance/behavior on real hardware (llvmpipe is
   clamped to 1024 by design).
5. The operator's `1280x1080` window geometry (unusual aspect; the hotbar
   clamp now guarantees fit, but eyeballing it on real silicon is prudent).

**User-side Linux verification procedure** (short form — the full list lives in
`STRATA_UI_INTERACTION_ACCEPTANCE.md`): install → `./play-linux-mac.sh`
(boot clean, no LWJGL warning) → SETTINGS > GRAPHICS: pick ULTRA (rows flip),
touch Bloom quality (profile reads CUSTOM), APPLY, restart (state kept) →
CAMERA: slide FOV 55↔110 (projection widens live) → DISPLAY: switch mode
(confirm dialog appears, revert on timeout) → RIG & EQUIPMENT: click CHEST
slot → picker lists owned pieces → select → compare arrows → EQUIP (doll
updates) → save & quit → relaunch (piece still worn) → F3 / F4 graphs →
F11 fullscreen round-trip.
