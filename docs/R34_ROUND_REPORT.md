# STRATA — R34 ROUND REPORT (MONOLITH RIG UI v6.0 + native-head assets)

Round: R34 · Date: 2026-12-25 · Tree: `/home/z/my-project/blockforge` (Java 21 + LWJGL 3.3.3 + RmlUi JNI bridge)

**Deliverables (exactly two ZIPs, no chunks, no parts):**

| File | Contents |
|---|---|
| `STRATA_R34_FULL_GAME.zip` | The COMPLETE game tree — every source file, lib jar, native bridge, resource, font, script, doc. Drop-in replace. |
| `R34_ROUND_REPORTS.zip` | This report set (sectioned, one file per topic) + install README + SHA256SUMS. |

---

## SECTION 1 — R33 DELIVERY FAILURE: ROOT CAUSE AND THE FIX

The R33 overlay ZIP failed to compile on the operator's machine with 16 errors. All
16 were **the same defect class: the overlay manifest was incomplete** — it shipped
`BenchMode.java` / `HeadlessTest.java` referencing classes it did not ship:

1. `package bf.perf does not exist` — the overlay declared `bf/perf/PerfEvents.java`
   usage but the packaging script listed only files changed *that round*; the
   `bf/perf/` directory (PerfEvents) plus `bf/gfx/GlDebugHook.java`,
   `bf/gfx/GlTimerRing.java`, `bf/debug/BenchCsvWriter.java` were absent.
2. `cannot find symbol R32WaterChecks / R32IconChecks` — same cause: those
   `bf/debug/` files existed in the workspace but not in the overlay list.
3. `RmlUi.java:1412` — `Settings.bool(String, boolean)` overload exists in the
   workspace tree; the overlay's partial `RmlUi.java` snapshot didn't match the
   partial `Settings.java` it shipped.

**Fix (structural, not patch):** R34 ships the **entire working tree in ONE zip**.
An overlay can be incomplete; a full tree cannot. Verified by extraction test
(Section 6): the zip is unpacked into a clean directory and compiled with the exact
production javac command — **0 errors** (the same command the operator runs).

## SECTION 2 — NATIVE-HEAD ASSET BUNDLE: IMPORTED AND LIVE

Upload: `114-assets_head_native_20261225-011509.zip` (studio bulk export,
format `native`, versions `head`, **100 written / 14 skipped**).

Delivered and imported: **84 OBJ models** (weapon mk ladders, the 3 canon heads,
family bases, mk4 branches, vanguard base rig v15, 4 studies) + **8 material
tiles** (16×16 RGBA, 16 px = 1 m law).

Reverse-engineered the export format (verified across all 84 files, 2,561 boxes,
zero violations):

- every `o <name>` group is a **bone** (26 bones in wpn_rim_caster_mk1 == the live
  rig's 26 bones, exact name match);
- every box is **12 consecutive axis-aligned triangles** (6 quads × 2);
- coordinates are **already boxmodel units** (bbox ratio 1.000 vs the live rigs).

Conversion is **exact box recovery** (`scripts/r34` + `blockforge/scripts/r33/
import_head_native_assets.py`) — no voxelization, no invented geometry.

- **49 refreshed** rigs: the artist's fixed geometry; colours inherited
  positionally per bone (verified 49/49 identical per-bone cube counts — the
  pairing is provably exact).
- **34 new** assets: role-mapped palette colours (grip→cedar, capacitor→brass,
  core→glow slot, blades→steel; per ROLE_TABLE in the importer) + generated
  `boxmodels/materials/*.json` sidecars with a documented alias table to shipped
  texture stems.
- **vanguard_base_rig v15** lands under its own key; the live animated rig
  (14 bones, 73 cuboids, grip_r socket, 36 clips) is **untouched**.

**Held-art law (the "weapon renders properly" demand):** the held viewmodels are
the family rigs authored **muzzle-at-−Z** (the HandRenderer `emitCuboidRifle`
rear-bias law). The delivered ladder exports (`wpn_cutter_mk1..4`, `wpn_head_*`)
are **standing Y-up display art** (35–51 vox tall, floor y=0) — they are imported
and live for the lathe-showcase/icon lanes but are deliberately NOT wired as held
viewmodels: a Y-up model in the hand is the held-flagpole bug the ROUND 10 fix
documents. `WeaponLoadout.headModelFor` keeps serving the refreshed family rigs.

Evidence: battery checks `r25 ladders (W-B)` (imported/resolved, 15/15 real
non-degenerate models), `r33 assets H1–H5` (held rigs, display lane, 318 total
models, 8/8 tiles baked, live vanguard rig intact) — all PASS.
The R24 W-B lane that was "pending-asset" for two rounds is now **resolved**.

## SECTION 3 — MONOLITH RIG UI v6.0: IMPLEMENTED

Upload: `stitch_strata_main_menu_interface.zip` — 13 screen mockups + the two
spec documents (`strata_monolith_rig_ui_v6.0.md`,
`strata_full_ui_ux_specification_ai_replication_guide.md`).

### 3.1 Foundation (single source of truth)

- `design/rmlui_design/00_design_system/tokens.css` rewritten to the v6 palette
  (basalt `#111418`, iron well `#0B0D10`, metal `#22272E`/`#3A414A`, brushed brass
  `#D4A656`, pale gold `#F2D08B`, abyssal cyan `#1CE8FF` **strictly** live-power/
  optics, furnace `#FF6A1A`, crimson `#D9483B`, rift violet `#8F5CD9` with the
  AA-lifted text form `#D9BDFF`, ceramic `#EAE6DF`, muted `#9AA1A8`).
  Token NAMES unchanged → the whole existing UI re-skins with zero binding risk.
- **Fonts**: the spec's tri-voice acquired and registered (OFL): **Cinzel 600**
  (monumental display — `display-lg`/`headline-lg` weight-600 law),
  **Space Grotesk** 400/500/600 (title/body), **JetBrains Mono** 400/500
  (label/telemetry, tabular figures). Variable fonts instanced to static TTFs
  with `fonttools`; registered in `RmlUi.FONTS` ahead of the legacy faces
  (which stay for back-compat). `h1–h3`/`.st-wordmark` moved to weight 600.
- `strata.src.rcss` remapped by a **deterministic 1:1 colour map**
  (`scripts/r34/remap_v6.py`) + a **v6 component layer**
  (`scripts/r34/v6_layer.rcss`): app-shell header ribbon + tab states, keycaps,
  iron wells + metric cells, tapered hairlines, 4 stratigraphic core bars,
  brass command rail, 260 px gauge, sealed (dashed violet) lane, slot cells with
  rarity pips + durability bars, filter chips, segmented controls, tier badges,
  category rail nodes, brass primary button (`#D4A656` container + `#F2D08B`
  hairline, hover → pale gold), crimson quit action, 48 px drafting grid
  backdrop + brass/violet vignette.
- **Frozen laws preserved**: the 15 `@spritesheet` cell rects (D1), the R32
  settings-overflow section byte-identical through regeneration (C1), zero live
  `var(--x)` after flatten (B1), the legacy R22/R30 palette fully purged (B2 —
  including the rgba forms), the reduced-motion chain in 15/15 docs (A3).

### 3.2 The 13 screens → engine screens (mapping + divergences)

| Mockup | Engine doc | Status |
|---|---|---|
| strata_main_menu | `main_menu.rml` | **Full v6 port**: emblem + Cinzel wordmark + hairline, 6-item brass-indicator command rail (every real `nav.*`/`pause.*` action), 260 px Stratigraphic Core Gauge (the real S1–S5 canon: Shelf current, Foundry/Trench/Spire discovered, **Rift Strata SEALED·POST-GRID** — matches the engine's post-1.0 gate), build + relay footer. |
| strata_pause_menu | `pause.rml` | **Full v6 port**: status strip, RESUME primary + quick-jump rail + MANUAL SAVE + SAVE&QUIT/QUIT crimson, session-telemetry card (iron-well metrics, all `pause.*` bindings), keybind footer. |
| strata_field_pack_inventory | `inventory.rml` | v6 shell header (tab ribbon `[Q]…[E]`) + right telemetry; grid/inspector/chips/search keep every `inv.*` binding. |
| strata_rig_loadout | `armor.rml` | v6 shell header; slots/picker keep every `armor_*` binding. |
| strata_character_dossier | `character.rml` | v6 shell header; vitals/masteries keep `char_*` bindings. |
| strata_modular_weapon_forge | `crafting.rml` | v6 shell header; recipes/ingredients keep `craft_*` bindings. |
| strata_machine_calibration | `machine.rml` | v6 shell header; I/O canvas + drawer keep `machine_*` bindings. |
| strata_field_codex | `codex.rml` | v6 shell header; topic index + reader keep `codex_*` bindings. |
| strata_system_settings | `settings.rml` | v6 shell header; the 45 registry rows, staged footer, search, 12-row `data-for` panels untouched (all `set_row.*` bindings). |
| strata_modals_dialogs_toasts | `confirm.rml` + `toasts.rml` + `tooltip.rml` | v6 palette via theme; every `confirm_*`/toast/tooltip binding intact. |
| strata_combat_boss_hud | `Hud.java` (immediate-mode GL) | **v6 palette**: HP crimson `D9483B`, stamina brushed brass, suit/poise cyan, boss crimson + ceramic trail, basalt panel. (Layout is the proven R21 boss-band law.) |
| strata_x_ray_visor_build_mode | live HUD visor telemetry | The engine's real `GameState.visorMode` lane (`renderer.visorLensMode`, `hud.gridTelemetry`) already renders the grid-balance overlay; palette flows from the same v6 constants. |
| strata_grid_automata | — | **Honest gap**: no automata-roster/R&D-tree systems exist in the engine; inventing them would violate the no-fake-canon law. The grid telemetry that IS real rides the machine screen + visor HUD; the roster/R&D lanes are represented by the v6 `SEALED` visual language, never faked. |

Documented mockup divergences (the spec's own *RmlUi & Production Porting Rules*
authorize all of these): `clip-path` chamfers → the ninepatch panel cells (TR/BL
45° cuts — same geometry); `backdrop-filter` → glass alpha; no SVG → stepped
micro-brackets + drafting grid; MULTIPLAYER RELAY button omitted (no such feature
— no dead buttons shipped); Material Symbols omitted (no icon font in RmlUi;
text keycaps/labels are the honest form).

### 3.3 Verification (real, not asserted)

- **Headless battery: 2537 passed, 0 failed** (up from 2511/2 at round start —
  the two R33 failures fixed, the R25 W-B lane + asset checks + v6 UI checks
  all green). Log: `evidence/r34/headless_final_r34.log`.
- **New pins**: `r34 ui A1/A1b/A2/A2b` (fonts), `B3` (13 v6 palette anchors),
  `E1` (33 v6 motif/component classes), plus the carried `A3/B1/B2/C1/D1/F`
  census laws (every binding string verified present in 15/15 docs).
- **Live render proof** (GLGate under Xvfb/llvmpipe, `evidence/r34/`): the
  rmlui-mode captures carry the v6 palette in their pixels — main menu:
  brass 1,147 px + pale-gold 1,236 px + ceramic wordmark 6,713 px; pause:
  brass 2.16% of frame; world frame renders (7.6% basalt = real scene).
- Compile: **0 errors** on the workspace tree AND on the clean-tree extraction
  of the delivered ZIP (Section 6).

## SECTION 4 — WHAT SHIPS IN THE ZIP

Complete tree: `src/main/java` (285+ classes), `src/main/resources` (fonts incl.
the 6 new v6 faces + OFL notices, rmlui_prod theme + 15 documents, 319 boxmodels
incl. the 84 imported, materials sidecars, textures incl. the 8 new tiles,
weapons/items/blocks/progression data, shaders, structures), `lib/` (14 jars,
LWJGL 3.3.3), `lib/native/libstrata_rml.so` + `native/rmlui_bridge.cpp`,
`scripts/` (r22 design pipeline, r25/r33/r34 importers, gates), `docs/`,
`design/`, launchers (`PLAY_WINDOWS.bat`, `play-linux-mac.sh`), `settings.json`,
`controls.json`.

Excluded: `.git`, `build/`, `saves/`, `logs/`, `glgate/` captures (regenerable).

## SECTION 5 — KNOWN ISSUES (honest ledger)

1. **Native shutdown SIGSEGV** in `libstrata_rml.so` (`Rml::Context::Release`)
   at process exit — the long-documented R13 crash class (R24 plan W-N); it
   occurs AFTER the run/teardown and does not affect gameplay or the gates.
2. GLGate's full scripted visual pass needs >300 s under llvmpipe software GL;
   the captures in evidence are the first 11 screens of the sequence.
3. The `_copy` duplicate assets import without their own materials.json
   (twin-palette fallback, documented in the importer).

## SECTION 6 — OPERATOR VERIFICATION PROCEDURE

```bash
unzip STRATA_R34_FULL_GAME.zip -d MinecraftClone && cd MinecraftClone
find src/main/java -name '*.java' > build/.sources.txt   # mkdir -p build first
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @build/.sources.txt
# expected: 0 errors (this exact procedure was run on this zip before shipping)
```

Then `java -cp "build/classes:src/main/resources:lib/*" bf.Main` (see
`R34_README_INSTALL.md`). Battery: run HeadlessTest from a scratch CWD
(`scripts/run_headless.sh` reproduces the guarded scratch) → 2537/0.
