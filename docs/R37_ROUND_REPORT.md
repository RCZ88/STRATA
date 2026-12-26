# R37 ROUND REPORT — THE LIVE DEFECT LEDGER + THE HERO KITS
**Date:** 2026-12-26 · **Build:** STRATA R37 · **Battery:** `HeadlessTest 2652 passed, 0 failed` (was 2621/0 at R36; +31 R37 pins)

---

## 0. BASELINE (the recycle repair, done first)

The tree arrived rolled back again: 442 files missing vs the delivered
`STRATA_R36_PROJECT.zip` (every `lib/*.jar`, `SfxV2.java`, `WeaponInstance.java`,
`ElementLUT.java`, 20+ debug probes, the R36 `Console.java`, the whole R22
`CameraFeedback.java` lane…) and 20+ sources restored to months-old snapshots
(`FloraMesh.java` Dec-10, `CombatFx.java` Dec-03, `Shader.java` Dec-03). Per the
handoff law: restored wholesale from the R36 zip (`rsync -a`), clean recompile
(290 sources, 0 errors), battery re-established at **2621/0** BEFORE any R37 work.

## 1. DEFECT MATRIX (root cause → fix → proof)

| # | Operator report | Root cause (file:line) | Fix | Proof |
|---|---|---|---|---|
| 1 | "NOTHING IS CURRENTLY SHOWING when I click the '/' shortcut" | `RmlUi.render()` bailed on `stack.isEmpty()` — in GAMEPLAY the stack IS empty, so the console document never painted; Main only called `Ui.render()` behind `Ui.active()` (a modal). The console opened, accepted blind typing, EXECUTED commands — and was invisible | render gate `stack.isEmpty() && !consoleShown`; Main drives `Ui.render()` directly when the console is open over gameplay (never twice a frame) | R37Checks a1-a2; live GL boot renders the world + console path |
| 2 | "+ clicks did weird things while typing / lost keystrokes" | (a) the 250 ms post-open char swallow ate the 2nd/3rd keystroke of fast typists; (b) a click while the console was open fell through to the `!grabbed && LMB` branch → re-captured the cursor mid-type → the next click ATTACKED | swallow window 250→50 ms (still eats the '/' opener char); console-open mouse events return early | R37Checks a3-a4 |
| 3 | "some of the grass textures and shit are GLITCHING AGAIN" | ONE sway band for everything: every SINGLE-CELL plant cube (tall_grass, fern, seagrass, flowers, wheat, kelp, mushrooms — 22 blocks) swayed with a PER-VERTEX phase — the cube's 24 corners each wobbled on their own curve, tearing see-through slits along the plant's own edges ~2x/s; cross tufts translated WHOLE (base slid against the terrain, the X-quads sheared apart) | TWO-BAND LAW: leaf canopies (<2.5) keep the smooth per-vertex phase (shared corners stay continuous); plants ≥2.5 sway as ONE RIGID body — phase baked per block into the AO marker (all corners share it); cross tufts: top pair sways, base pair PINNED (AO 1.0); torch/wall_sconce never sway. Mirrored byte-for-byte in chunk.vert + prepass.vert + shadow.vert (the depth/GTAO/shadow passes read the same geometry) | R37Checks b1-b8 (live mesh: grass top 2.725 rigid + base 1.0 pinned, leaves 2.0, torch real-AO, hash deterministic) |
| 4 | "MAKE SURE THE SETTINGS IS SAVED PROPERLY AND DOESN'T CHANGE EVERY TIME I IMPORT YOUR PROJECT" | The project ZIP ships `settings.json` / `controls.json` / `gpu_prefs.json` at the install root and the game WROTE those same names — every update unzip overwrote the operator's tuned state with shipped defaults | The game now WRITES `user_settings.json` / `user_controls.json` / `user_gpu_prefs.json` (names no ZIP carries); the shipped names stay READ-ONLY fallbacks (a pre-R37 install's tuned settings load on first boot, then live in the user file); the R37 release ZIP **excludes** the three root state files so an import can never clobber them | R37Checks c1-c4; the release script's EXCLUDE law |
| 5 | "THE SHAKING PROBLEM IS STILL THERE" | R36 added the 4→16 m distance falloff to mob-clip camera events — but full weight remained inside 4 m (exactly melee range) and the corpus authors strength-0.3 "camera" events on LOOPING patrol/chase clips (one per FOOTSTEP): any walking mob near the player = continuous shake | Camera trauma is a ONE-SHOT impact channel: `fireClipCosmeticEvents` drops camera events on looping clips at the source (slams/staggers/deaths/weakpoints keep theirs; sfx/fx still fire on loops) | R37Checks d1-d2 (corpus law: crusher Move_Patrol loop+cameras dead, boss slam one-shot kept) |
| 6 | "THE WET SYSTEM MAKES EVERYTHING TRANSPARENT like see-through the entire world like spectator mode" | TWO defects: (a) the CPU tie-law puddled EVERY flat column at FULL depth (grass fields included — flat natural ground never pools, it infiltrates); (b) the puddle mirror used a fake fresnel `0.55+0.4(1-NdotV)²` = **55% sky replacement when looking straight down** — every wet up-facing surface rendered as sky | The researched model (docs/R37_WETNESS_RESEARCH.md): strict-minimum basins pool (any material); impermeable ties (concrete/brick/metal, terrainClass R) sheet at HALF depth; natural ground INFILTRATES (zero); unloaded-neighbor columns disqualified (no frontier puddle rings); darkening saturates sublinearly (`1-(1-wet)^2.2`), gloss keeps a per-material floor (`max(0.09, 0.25·rough)`); the mirror is the REAL water Fresnel term (Schlick F0=0.06, exp 5 — 6% at nadir, up to 85% at grazing; a puddle seen from above is nearly transparent, only grazing angles mirror) | R33CChecks W2 (live: sunken pools, rigid flat sheets at half, NATURAL FLAT = 0, raised = 0) + W4 (Fresnel + law pins) + R37Checks e1-e3; the lens droplets audited (R28 W3 model kept — it matches its references) |
| 7 | "THE WAVE IS ALSO NON-EXISTENT AND NOT REALISTIC AT ALL" | (a) the pre-R37 shipped settings.json carried `waterWaves:false` and re-shipped with every import — the operator's ON choice was reset each time; (b) the 8-wave Gerstner spectrum spread directions UNIFORMLY around the full circle — every wave had an opposing partner, interference = confused multi-directional mush, no coherent swell | (a) one-time wave-ON migration (a pre-R37 file flips to the registry default TRUE once, `wavesMigrated` marker; a deliberate later OFF persists forever); (b) DIRECTIONAL SPREADING: all 8 trains ride a seeded wind cone ±55° (Longuet-Higgins spreading; the longest swell aligns closest to the bearing, the short chop scatters widest) — same-seed determinism kept | R37Checks f1-f3 (migration round-trip + worst pairwise angle 52.4° ≤ 111; was ~180°) |

## 2. THE HERO KITS (the operator's strata_hero_kits_final bundle)

The uploaded studio manifest names the hero roster — 3 operatives + 3 signature
weapons (+ 9 texture revisions). The raw .repo exports are studio-local, so the
kits are AUTHORED into the engine's canon boxmodel grammar (the same pipeline
that built vanguard_base_rig and retargeted the native imports), driven by the
deterministic generator `scripts/r37/make_hero_kits.py`:

| Kit | Identity | Grammar | Signature weapon (integral on the strike arm) |
|---|---|---|---|
| **CORE KNIGHT** | the plate knight — polished light/mid/dark ck-plate ladder, ember core, great helm, crest, tabard; armor overlays ANCHOR (vanguard bone set) | vanguard 14-bone + all 27 clips + all 9 sockets | THE SHATTER CLAYMORE (dark blade + the crystalline shatter line) |
| **HORIZON VANE** | the field surveyor — slate coat, alabaster plate, leather harness, the horizon fin + beacon on the pack, optic monocle; armor overlays ANCHOR | vanguard grammar, 32-vox frame | THE SOLARC HALBERD (alabaster axe head + the solar lens) |
| **VEIN WALKER V9** | the v9 bronze/canvas refit of the v5 deep-seam miner — bronze furnace plating, canvas boiler wrap, bronze bore rings; the proven v5 native grammar (armor skipped) | v5 13-bone + its own retargeted clips | THE VEINBORE LANCE (v9 heat-tip bore) |

Standalone weapon models `wpn_shatter_claymore_v3` / `wpn_solarc_halberd_v4` /
`wpn_veinbore_lance_v3` also ship (the TP held-item lane can resolve them).

**The integration law — everything derives from ONE registry:**
- `CharacterRigs` ENTRIES grew 4 → **7**; the character-select screen rows
  (`charsel.models`), the detail card and the C-key cycle all read the registry,
  so the hero cards listed themselves with zero UI changes;
- **the keybind**: `CHAR_MODEL` (default **C**) is a registered `InputAction` —
  listed in the CONTROLS screen as a rebindable row, consumed through
  `Keybinds.is()` (remaps work live), persisted through `user_controls.json`;
- **selection persists** through `Settings` `playerRigIdx` → written to
  `user_settings.json` — the import-proof user file (fix #4): switching to
  CORE KNIGHT survives every future project import;
- the workspace autosave row + the DB-backed save round-trip stay green (the
  g7.1 battery; the autosave default 60 s).

**Proof:** R37Checks g1-g7 — all three hero rigs parse with the 27-clip
vocabulary + sockets + cubes (56/44/210 cubes); all three weapon models parse;
the 7-rig roster + frame laws (28/34, 28/32, 28/36) + armor-anchor truth;
CHAR_MODEL remap-to-H round-trip; `playerRigIdx:3` read back off the DISK
user file; the charsel routing + autosave row pins. R35Checks D1/D6/E6 updated
to the new roster truth.

## 3. RUNTIME EVIDENCE

- **Headless:** `2652 passed / 0 failed` (the full battery, incl. the 31 new
  R37 pins and the updated R33C/R35 truths).
- **Live GL boot** (Xvfb + Mesa llvmpipe 25.0.7, 1280x720, seed 4242): the
  game ran the full 150-second smoke window at ~10 fps — 560 chunks loaded /
  214 meshed, the fluid queue live, the R37 shader set compiled fresh
  ("shader binary cache: 19 restored, 3 missed" — the 3 re-edited programs,
  no GLSL compile error anywhere in the log). The SIGSEGV in the log tail is
  the documented llvmpipe shutdown crash (libgallium, the R34-R36 family),
  triggered by the test's own SIGTERM — the operator's RTX 4050 does not run
  this driver.
- **GLSL structural check:** braces/parens balanced on all four edited
  shaders + the R37 band law present in all three vertex shaders
  byte-for-byte.

## 4. DELIVERY

- `STRATA_R37_PROJECT.zip` — the whole project (290 sources compiled + the
  hero kits + the R37 shaders), **excluding** the root
  settings/controls/gpu_prefs files (the import-proof law) and ephemera
  (saves/, logs/, shader caches).
- `STRATA_R37_DOCS.zip` — docs/ incl. `R37_WETNESS_RESEARCH.md` and this
  report.
- `SHA256SUMS_R37.txt` — both artifact hashes.

## 5. REPRODUCTIONS

```bash
cd blockforge
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @<(find src/main/java -name '*.java')
cd .. && sh scripts/run_headless.sh          # -> 2652 passed, 0 failed

# the hero kits: pause -> CHARACTER -> the 7-card roster (the 3 hero kits
# listed with LIVE cube/clip counts); click a card -> DEPLOY; the C key
# cycles all 7 live; the choice persists in user_settings.json.
# the console: press '/' in gameplay -> the LAMPWORK v2 console PAINTS now,
# with the prediction panel, caret + history.
# the wet system: '/weather storm' -> concrete sheets at half depth + grazing
# mirrors; a grass field darkens + glosses but never mirrors.
```
