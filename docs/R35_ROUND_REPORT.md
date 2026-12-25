# STRATA ROUND 35 REPORT — THE MAIN CHARACTER SYSTEM
**Round:** R35 · **Date:** 2026-12-25 · **Gate:** HeadlessTest **2568 passed / 0 failed** (baseline before this round: 2537/0 — this round adds 31 checks, all passing) · **Deliverables:** exactly TWO ZIPs in the artifact area, nothing else.

---

## 0. THE ARTIFACT-AREA FAILURE — ROOT CAUSE AND THE NEW CONTRACT

**Why the last round's ZIP never reached you.** `download/*.zip` is matched by `.gitignore`, and the chat sandbox is RECYCLED between messages: every untracked file in `download/` is pruned at the recycle. This is not a guess — it is the empirically proven failure mode recorded in the R14B commit (03d5a93): *"all 87 git-tracked download files survived the recycles while every untracked zip vanished."* The ZIP was built; it died between messages.

**The fix this round (the proven survival law):** both final ZIPs are force-added past `.gitignore` (`git add -f`) and COMMITTED. Git-tracked files are restored with the working tree at every recycle. The ZIPs physically exist in the artifact area at the moment you read this, and they persist.

**The artifact contract, per your order:**
- exactly **TWO ZIPs** — `STRATA_R35_DOCS.zip` (every previous round report + this report + the design doc + the battery evidence log) and `STRATA_R35_PROJECT.zip` (the complete playable project).
- **NOTHING ELSE** in the artifact area — the 344 loose report files that used to clutter it are folded INTO the docs ZIP (previous_reports/), the old chunk/part/bin leftovers are removed from the area (they remain in git history).
- **NO SHA256SUMS file.** You never asked for one; it was my own addition and it is dropped. (Integrity is still verifiable — the ZIPs are git-tracked, so a recycle-preserved byte stream IS the integrity guarantee — but no separate hash artifact is shipped.)

---

## 1. WHAT WAS DELIVERED IN THE BUNDLE (FACTS)

`27-assets_head_native_20261225-154734.zip` — DesignBridge Studio bulk export, format: native, versions: head. Written 10, skipped 17 (MANIFEST.txt inside the bundle):

| Asset | Kind | What arrived |
|---|---|---|
| `vanguard_base_rig_v15` | model | OBJ, 19 bone groups, 1080 tris = 90 boxes, bbox −8.2..8.2 × 0..34 × −4.9..6.0 |
| `vanguard_base_rig_copy_f302` | model | the same geometry + the 5-slot materials.json (shell/mech/core/plate/brass) |
| `vein_walker` (v5) | model | OBJ, 13 bone groups (body, core_furnace, belt_rig, head, hood, boiler_pack, arm_r_lance, lance_piston, drill_teeth, arm_l_claw, claw_digits, leg_l, leg_r), 2400 tris = 200 boxes + 6-slot materials.json |
| `runeblade_vanguard` (v3) | model | OBJ, 7 bone groups (body, head, arm_l, arm_r, sword, leg_l, leg_r), 480 tris = 40 boxes + 5-slot materials.json |
| `vanguard_shell/plate/brass/visor/core/mech` | textures | 6 PNG 16×16 tiles — all six byte-identical to the tiles already shipped in `textures/` (import diffed byte-for-byte; check G2 pins it) |

### 1.1 THE 17 SKIPPED ASSETS — THE COMPLETE, DETAILED REASON REPORT

You ordered: any SFX/VFX contradiction gets a full detailed reason report. Here it is. The MANIFEST lists 17 skips, and they fall into exactly two classes:

**Class 1 — the two model skips ("does not compile"):**
- `vanguard_base_rig` v15 — the studio's compile gate rejected this revision at export time. The bundle carries the SAME geometry under two other keys (`vanguard_base_rig_v15` v1 and `vanguard_base_rig_copy_f302` v15), which both compiled and both arrived. The engine's live animated rig `vanguard_base_rig.json` was never touched (check A4 proves clips/sockets/fx intact). NET EFFECT ON THE GAME: **zero** — the delivered geometry was imported from the keys that did compile.
- `vanguard_crimson_cloth` v2 — rejected by the studio compile gate; no compiled revision exists to export. Not imported (nothing to import); no engine system referenced it.

**Class 2 — the fifteen fx/sfx bank skips, every one dying on the same line:**
```
'BankDocV2' object has no attribute 'parts'
```
`cutter_trail v3, pike_spark v3, maul_dust v3, muzzle_flash v3, parry_flash v3, dodge_puff v3, swing_slash v3, thrust_whoosh v3, maul_thud v3, parry_clang v3, shot_crack v3, dodge_whoosh v3, death_thud v3, player_vanguard_fx v4, player_vanguard_bank v2`

THE REASON IN FULL: in the studio's bulk exporter, the "native" export format was resolved per asset kind. Before the fix documented in `designbridge/studio/storage/exports.py` (the "2026.12.22" comment), every NON-texture asset defaulted to the MESH exporter path — including BANK assets (vfx/sfx banks), which are not geometry at all. The mesh exporter calls `doc.parts`; a `BankDocV2` has no `parts` attribute; the export throws and the bulk writer records the skip. The export session that produced this bundle predates that fix (your studio instance still ran the old resolution). This is an EXPORTER defect, not an asset-content defect: the banks exist in the studio; they simply cannot leave it through the mesh door.

**Why the game is NOT missing anything:** all fifteen names are ALREADY implemented engine-side, and this round PROVES each one live (not by claim — by executable checks):
- The seven combat SFX (`swing_slash, thrust_whoosh, maul_thud, shot_crack, dodge_whoosh, parry_clang, death_thud`) are authored in the WO2 sfx bank (`Synth`/`SfxV2`, the `strata.sfx.v2` recipes) — **check F1 renders all seven non-silent** (7/7 cues peak > 500 in the PCM render).
- The eight fx recipes (`cutter_trail, pike_spark, maul_dust, muzzle_flash, parry_flash, dodge_puff` + `swap_arc, land_dust, smash_ring, smash_debris, jump_puff, core_flare, guard_spark, swim_wake` — 14 total) are the authored fx bank inside `boxmodels/vanguard_base_rig.json` — **check C4 pins all of them present on the vanguard rig AND copied verbatim onto both new rigs**; **check F2 pins that the attack clips on every modern rig carry the `fx: cutter_trail` and `sfx: swing_slash` events** that fire them.
- What the failed export WOULD have added over the engine state: studio-authored alternative takes of the same cues (different waveforms/timings) and the `player_vanguard_fx`/`player_vanguard_bank` compiled bundles. Nothing gameplay-visible is absent; the engine's versions are the live ones the combat system fires every fight.

**The one honest limitation that remains:** the trail/beam RIBBON geometry (a strip mesh for `cutter_trail`) is still the documented R28 W4 deferral — `AnimRuntime.spawnResolvedFx` emits a dense near-still particle cluster for `kind: trail` instead of a ribbon mesh. Every other fx kind (flash/aura/ring/smoke/spark/debris) renders its authored recipe.

---

## 2. HOW THE UI IS IMPLEMENTED (THE COMPLETE ANATOMY)

The operative-select screen is a production MONOLITH-shell RmlUi document, wired through the same laws every shipped screen obeys (the ones that make the bindings survive restyles):

**The screen document — `rmlui_prod/character_select.rml`:**
- the v6 shell: 960dp column, the six-tab `v6-header` ribbon (cross-nav routes the real `nav.*` actions), the R33 `st-rail` five-diamond signature, `st-topbar` with a live `RIG {{charsel_selectedIndex}}` readout, `v6-footer`;
- LEFT column: the registry cards — `data-for="r : charsel_models"` clones one `st-row` card per selectable operative; each card shows `{{r.s0}}` name, `{{r.s1}}` role chip, `{{r.s2}}` origin, `{{r.s3}}` live part count, `{{r.s4}}` frame, `{{r.s5}}` clip/fx count; the live selection is the `data-class-st-row--sel="r.i1 == 1"` class flag; a click routes `data-action="charsel_pick"` with `data-attr-data-index="it_index"` (the row position);
- RIGHT column: the detail card — `st-panel st-panel--glass` with `{{charsel_name/role/origin/mode/frame/parts/clips/textures/description/note}}`, a `st-btn--primary` DEPLOY button routing `charsel_confirm`, and the C-key debug hint;
- the accessibility law: `data-class-reduced-motion="ui_reducedMotion == 1"` on the body, like every production document.

**The binding law (Stage-3A — why nothing binds dead):** the RmlUi boot schema must REGISTER every data slot before any document loads, or the data-for/data-view attach dies permanently. Registered this round: `charsel.models` (ROW_PATHS), the ten `charsel.*` text paths (TEXT_PATHS), `charsel.selectedIndex` (NUM_PATHS), and the document name `character_select` in `RmlUi.DOCS`.

**The action routing (how a click becomes Java):** the native bridge attaches one bubbling listener per document; a click walks up to the nearest `data-action` and forwards `onUiEvent(doc, id, action, value, index, ...)`. `RmlUi.normalizeAction` maps `charsel_pick → charsel.pick`; `Screens.onAction` routes it: `charsel.pick` calls `CharacterRigs.select(itemIndex)` (persists + toasts), `charsel.confirm` pops back to the field, `nav.characterSelect` opens the screen.

**The per-frame binder — `Screens.bindCharacterSelect`:** pushes the four registry rows built from the LIVE `DesignBridge` (real cuboid/bone/clip counts per rig — the screen can never claim a model exists that does not parse; a missing model shows NOT LOADED), the detail card for the selected entry, and the live bound-tile count from `DesignBridge.materialPrecedenceReport` (the same precedence report the asset probe uses), cached per selection so the per-frame pass stays cheap.

**The entry points:** the main menu command rail gains `OPERATIVE SELECT` (between NEW RECLAMATION and FIELD CODEX) and the pause menu gains `OPERATIVE RIG` — both route `nav.characterSelect`, both read the live rig name through the new `char.activeName` binding (pushed by the pause/main-menu binder).

**The debug toggle (your order: switch between the models):** `Keybinds.InputAction CHAR_MODEL` on the **C** key (C was verified unused — every F-key is owned), handled in the InputController debug chain: `CharacterRigs.debugCycle()` walks vanguard → vein_walker → runeblade_vanguard → char_lineman → vanguard, persists to `settings.json` (`playerRigIdx`, the atomic tmp+rename save), and toasts the new rig. It writes the SAME row the UI card click writes, so the two paths can never disagree.

**Headless PROOF the UI works (not a claim):** E6 attaches a stub `KitApp.Services` (the established R28 battery pattern) carrying a REAL `DesignBridge` and DRIVES the production binder: 4 registry cards land in the model with live stats (`rows=4 parts=73 CUBES / 14 BONES`). E7 drives the REAL action router: `Screens.onAction("charsel.pick", null, 1, ...)` persists index 1, toasts `OPERATIVE: VEIN WALKER`, and the re-bound detail card switches to `200 CUBES`. The census check E pins all 25 binding-critical strings in the document so a future restyle cannot silently break the screen.

---

## 3. HOW THE JSON EXPORT RENDERS EVERYTHING (THE FULL PIPELINE)

You asked exactly how the export's JSON is used to render the models, the textures, the VFX, the animations. This is the complete chain, end to end, as wired this round:

**(1) Studio document → native bundle.** The studio authors each operative as a boxmodel document: bones (name, parent, pivot), cubes (origin, size, **hex colour**), animation clips (flat key list: `t`, `bone`, `rot[3]`, `pos[3]`, `ease`), clip events (`type: sfx|fx|hit|camera|footstep`, params), sockets (bone + offset), and an fx bank (recipes). The bulk "native" export flattens that to OBJ (one `o` group per bone, 12 triangles per box) + `materials.json` (the strata.materials.v1 binding table: "every face of this colour uses that texture") + the texture PNGs.

**(2) Bundle → engine assets (the import, `scripts/r35/import_character_bundle.py`).** The importer follows the R33 import law — every step a documented transformation of delivered data:
- **Geometry:** each `o` group is a bone; each 12-triangle run is one axis-aligned box (verified: 1080/2400/480 are exact multiples; the box recovery refuses non-axis-aligned soup).
- **Colours:** the native OBJ strips the vertex-colour channel (every `v` line is x y z only — re-verified). Recovery: the v15 refresh inherits per-bone positional colours (with a cube-count drift guard); the NEW rigs map bone-name roles onto their OWN delivered palette slots (furnace/core → the ember/cyan emissive slots, boiler/drill → the oxidized-copper slot, lance/claw/sword → the dark-steel/iron weapon slots, hull default) — every cube colour comes from the delivered materials.json, none invented.
- **Animations:** the bundle carries NO clips for the new rigs — so the importer copies the authored vanguard clip set (27 clips) VERBATIM plus a DECLARED bone-retarget table that duplicates the vanguard arm tracks under the new rigs' own bone names (vein_walker: `arm_r→arm_r_lance`, `forearm_r→lance_piston`, `arm_l→arm_l_claw`, `forearm_l→claw_digits`, `pauldron_r→belt_rig`; runeblade: `forearm_r→sword`, `hand_r→arm_r`). Tracks naming bones a rig lacks are inert by construction (`evalClip` writes pose rows; the model walk only reads bones it has) — 271 retargeted keys on vein_walker, 68 on runeblade (check C2).
- **Sockets + fx bank:** each new rig authors the vanguard socket set on its retargeted bones (grip/grip_l/muzzle_r/foot_l/foot_r/core/impact_ground) so the held-item lane and every fx/sfx event anchor keep resolving (check C3 — grip_r resolves in world space); the 14-recipe fx bank copies verbatim (check C4).
- **Materials:** per-rig `strata.materials.v1` sidecars bind the delivered palette colours to texture stems; stems the bundle did NOT deliver alias to shipped tiles through the documented R33+R35 alias tables (e.g. `armor_s3_cyan_core → wpn_glow_cyan` — cyan emissive family; `armor_s0_slate_canvas → oxidized_fiber` — canvas/fibre family; one line of reasoning each in the importer). The LIVE vanguard sidecar upgrades 2 → the delivered 5 slots.

**(3) Engine load → render.** `DesignBridge.loadAll()` parses every boxmodel (bones+cubes+clips+sockets+fx) and `loadMaterialManifests()` registers every sidecar in `MANIFEST_STEMS` (the two new stems added — without a stem, a shipped sidecar NEVER binds; that silent-mispaint class is documented and now closed). At parse, `resolveModelMaterials` applies the sidecar FIRST (colour → texture stem → `Atlas.materialLayer` → the cube's `layerTop/Bottom/Side`). `Atlas` bakes every stem's 16×16 PNG into the GL texture array (the same array the terrain uses). At draw time `appendModel` walks the model's cuboids and `appendFace` emits the engine's 13-float chunk vertex (position, UV, layer, normal, sky, block, AO, emissive) — so **the player body draws through the exact chunk shader + texture array as the terrain**, with the sidecar textures, per-face layers and the live light of the world around it. The player pass runs with `flatColors=false` (MobRenderer saves/restores the flag around the mob pass), so the sidecar textures — not the flat LUT — are what you see on the third-person body. **Check G1 proves the lane headlessly**: `appendModel` emits 2352 verts (vanguard), 5976 (vein_walker), 1134 (runeblade), 1842 (lineman) into a real FloatBuffer.

**(4) Animations at runtime.** `Renderer.tpClipFor` maps the authoritative `PlayerActions` state to the rig's clip; `thirdPersonPose` evaluates it (`DesignBridge.evalClip` — per-bone key interpolation with the authored per-segment eases) plus the procedural layers (breath, head-look, lean, weapon-sway). The new rigs are ENTITY-ANCHORED (the V5.9 classification — added this round, check G4) so they stand on the entity origin and yaw around its centre instead of orbiting 0.71 m off it. Per-rig scale follows the 28/frame-vox law (vein_walker 28/36, the others 28/34, lineman 1.0) so every body keeps the authored 1.75 m silhouette (check D4). When the selection changes at runtime — C-key or UI — `Main` rebinds the clip-event runtime (`AnimRuntime.Player`) the same tick through the new `ownerKey()` check, so the events always fire from the ACTIVE rig.

**(5) SFX from the same JSON.** The copied clips carry their event schedules verbatim. Each sim tick, `AnimRuntime.Player.advanceSim` fires the events whose time passed: `type:"sfx"` → the sink plays the cue through `AudioBus` (variant cycling, occlusion probe, reverb slot, pitch jitter, underwater voice, category faders) → `Synth` renders the WO2 recipe to PCM on demand (no sample payload exists anywhere in the game — every sound is synthesized). Check F1 renders all seven combat cues non-silent.

**(6) VFX from the same JSON.** `type:"fx"` events resolve their recipe from the rig's fx bank (`AnimRuntime.resolveFx` — socket/bone world anchor via the same `socketWorldInto` lane), then `spawnResolvedFx` drives the engine particle system per authored kind (flash/aura/muzzle linger, ring pulse, smoke, spark radial+up, debris bounce) with the recipe's colour/count/life/speed. Melee impacts ALSO fire the code-driven burst + directional chips lane. Check F2 pins the attack clips carry their `fx: cutter_trail` + `sfx: swing_slash` events on every modern rig.

**(7) The weapon.** The runeblade arrived as a rig with an INTEGRAL sword bone — it retargets the strike-arm tracks so the blade swings with the attack clips. Every held weapon (the canon families' mk1–mk3 head rigs) draws at the live `grip` socket of the ACTIVE body through `boneMatrixInto` (the full arm-chain orientation), which is why the socket tables were authored on the imports — the held-weapon lane keeps working on every selectable body (check C3 pins grip_r + muzzle_r resolving in world space).

---

## 4. THE CHARACTER REGISTRY (bf/gfx/CharacterRigs.java)

One authoritative table; nothing else in the engine hardcodes a rig choice:

| key | display | role | origin | frame | scale | armor | grip |
|---|---|---|---|---|---|---|---|
| `vanguard_base_rig` | VANGUARD SHELL | RECLAMATION STANDARD | authored live rig | 34 vox | 28/34 | anchored | grip_r |
| `vein_walker` | VEIN WALKER | DEEP SEAM MINER | native import v5 | 36 vox | 28/36 | skipped | grip_r |
| `runeblade_vanguard` | RUNEBLADE VANGUARD | ARC LANCE DUELIST | native import v3 | 34 vox | 28/34 | skipped | grip_r |
| `char_lineman` | CHARTER LINEMAN | LEGACY SURVEY RIG | authored live rig | 28 vox | 1.0 | anchored | weapon_hand_r |

`Renderer.tpRigKey()` resolves THROUGH the registry (selected → vanguard → lineman fallback, one-time loud warn, never a silent swap). Armor overlays anchor only on rigs carrying the vanguard anchor bones — the imports skip the overlays rather than floating them (their frames differ; armor is authored for the vanguard silhouette) — an explicit, checked decision (D5), not a silent omission.

## 5. VERIFICATION — THE EVIDENCE (NOT CLAIMS)

Full battery: **2568 passed, 0 failed** (log in this ZIP: `evidence/headless_final_r35.log`). The 31 new R35 checks:

- **A1–A4 import:** vein_walker 200 cuboids/13 miner bones; runeblade 40 cuboids + sword bone; v15 refreshed with positional colours (mech=54 shell=29 on 90 cubes); the authored vanguard rig untouched (27 clips + grip_r + 14 fx).
- **B1–B3 materials:** both sidecars load (manifests=92); every bound colour resolves to a baked atlas layer (200 vein cuboids ride the sidecar channel); the live vanguard sidecar carries the delivered 5 slots, all five stems bake.
- **C1–C4 retarget:** the 27-clip set lands on both rigs; the retarget bones carry walk/strike keys; grip + muzzle sockets resolve in world space; the 14-recipe fx bank rides both rigs.
- **D1–D6 selection:** 4-entry registry; Settings round-trip; the clamp + fallback chain; the per-rig scale law (0.7778/0.8235/0.8235/1.0); the armor truth table; the cycle order.
- **E-census + E1–E7 UI:** 25/25 binding-critical strings; shell anatomy; boot-schema registrations; action routing; menu + pause entries; the C-key wiring; the headless binder drive (4 live-stat cards) and the real pick-action drive (persists + toasts + rebinds to 200 CUBES).
- **F1–F2 SFX/VFX:** all seven WO2 cues render non-silent; every modern rig fires cutter_trail + swing_slash from its attack clips; the legacy lineman keeps its own 10-clip vocabulary.
- **G1–G4 render:** all four rigs emit real geometry through appendModel; the six delivered tiles are byte-identical to the shipped ones; both new rigs are in the load manifest; both are entity-anchored.

Also updated this round: the WO2 pin that asserted the OLD 2-slot sidecar now pins the delivered 5-slot truth.

## 6. THE TWO ZIPS (WHAT IS IN EACH)

**`STRATA_R35_DOCS.zip`:** this report; the R35 design document; the full battery evidence log; and `previous_reports/` — the complete reports library from every earlier round that lived loose in the artifact area (the R33/R34 reports, the King Tide reports, the R12 visual inventories, the round reports 3–14, the root-cause and contract documents, the evidence sheets).

**`STRATA_R35_PROJECT.zip`:** the complete playable project — source (`src/`), resources (boxmodels incl. the imported rigs + sidecars, textures incl. the six vanguard tiles, the RmlUi kit + the new screen, shaders, audio/SFX/VFX banks), `lib/` jars (consistent LWJGL 3.3.4 set — the launcher's LIB GUARDIAN self-heals mixed installs), the compiled `build/classes`, both launchers (`PLAY_WINDOWS.bat` with the boot-probe self-repair, `play-linux-mac.sh`), the engine docs, and `README_R35.txt` (install + run + what's new). Excluded by release law: `saves/`, `logs/`, `shader_cache/`, git internals, build detritus.

**Install:** unzip, `java -cp "build/classes:src/main/resources:lib/*" bf.Main` (Java 21+), or just run the launcher for your platform — it verifies integrity, self-heals a mixed lib/ and rebuilds when needed. In the field: F5 for third person, **C to cycle the operative bodies**, ESC → OPERATIVE RIG (or the main menu's OPERATIVE SELECT) for the selection screen.
