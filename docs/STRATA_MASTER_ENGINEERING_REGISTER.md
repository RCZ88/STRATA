# STRATA MASTER ENGINEERING REGISTER

The complete, reconciled issue register for the STRATA project, R5 through R14B.
Machine-readable: `STRATA_MASTER_ENGINEERING_REGISTER.json` / `.csv` (same rows).
Statuses: FIXED_VERIFIED / IMPLEMENTED_NOT_VISUALLY_VERIFIED / PARTIALLY_FIXED /
NOT_IMPLEMENTED / BLOCKED / INTENTIONALLY_DESIGNED / REGRESSION / UNKNOWN.

## FIXED_VERIFIED (70)

### machine-alias-invisible-models
- **First seen:** R4 (register A2)
- **Request:** Machine block aliases can resolve to invisible models: the render path used exact models.get(key) lookup and did not follow MODEL_ALIASES, so machine block keys produced zero vertices while asset-name keys produced vertices.
- **Status/evidence:** R4 commit 6455e05 (R4-FIX1) added exact-key-first, alias-fallback-second plus warn-once diagnostics; Fix1Battery 20/0 (pylon 696 verts, transformer 1224 verts); HeadlessTest 1397/0. Preserved and re-verified in R7B section 0 and in R8-R12 gates (3 ROUND 4 FIX markers; Fix1Battery 20/0 on the final R12 build). Open note from the reports: Re-run the alias path with the exact official Fixture B once fixture-b-official-parity-verification is unblocked (register A2 remaining check).

### sidecar-manifest-shadowing
- **First seen:** R4 (register A3)
- **Request:** Custom material sidecars shadow built-in manifests: a CWD sidecar directory replaced the classpath sidecar list and a custom textures/materials.txt replaced the built-in stem list.
- **Status/evidence:** R4 commit 18285f0 (R4-FIX2) merges classpath manifests with CWD overrides by key and appends missing built-in stems; Fix2Battery 13/0 vs 8/5 baseline; 15 shipped + 1 custom manifest loaded. Re-proven with a synthetic sidecar in R7B section 1; batteries green through R12 (13/0; fixture resynthesized post-recycle with semantics preserved, R10 section 9). Open note from the reports: Validate with official Fixture B after A1 unblocked.

### per-face-full-tile-uv
- **First seen:** R3 (register A5)
- **Request:** UV projection differs between DesignBridge and the game: the game maps the entire 0..1 tile to every face, stretching rather than tiling according to face dimensions; the contract requires pivot-relative planar projection at 16 voxels per tile.
- **Status/evidence:** R8 COMMIT 1 (c919108): one shared planarFaceUVs ported from the Studio reference (07-slot-textures.js); UVProjectionCheck 43/0; Java vs verbatim JS maxAbsDiff 0.0; real rig density 23.27-731.43 -> exactly 16.0 texels/m on all 198 faces; HeadlessTest 1397/0. Preserved via the r8 checks through R12 (1526/0).

### kit-fractional-grounding
- **First seen:** R3 (register A7/B2)
- **Request:** Fractional terrain grounding is missing for kit models: kit models are placed at integer cell bases without the fractional sink (B-prime measured a 0.375-block gap on a 5/8-height column); trees/roots float on uneven terrain; structures must adapt to the ground, never the reverse.
- **Status/evidence:** 1.0 delivery: floor-exact anchors + idempotent flora pass on restored chunks (13 props -> 24 accepted). R8 COMMIT 2: trunk-column anchor + root/contact-aware footing (flat/step/5-8/slope scenarios: components 3->1, floaters 15->0, contact error 0; partial-height surfaces count as solid). R9 Fixture F + authored contact columns. R10 COMMIT C closed the remaining open bands (skirt quad fixture at x=9; unclosed slab face at x=10 eliminated). Zero floaters in every scenario.

### tree-root-generation-dead
- **First seen:** R7B
- **Request:** Buttress roots never generate: WorldGen.rootDown returns at the first solid block and setGen only writes into air/leaves, so block 214 (BUTTRESS_CEDAR_ROOT) count was 0 everywhere (17 slope-edge cells across a 13x13-chunk legacy area, none at grade).
- **Status/evidence:** R8 COMMIT 2: corner roots now start at trunk grade (first air cell) and grow down each corner column through empty cells to solid terrain; legacy-214 scenario 17 -> 403 root blocks at grade (30 cedars); same-seed reload determinism identical (fingerprints dbd4fa3a on both runs); R9 re-run confirmed 403.

### designbridge-glb-child-pivots
- **First seen:** R4 (register A9)
- **Request:** DesignBridge GLB child-pivot inconsistency: studio-download GLB used parent-relative child translations while CLI/cache GLB used absolute child pivots.
- **Status/evidence:** R4 DesignBridge revision c8b4eaa: correction moved into the single export_glb producer, download-door patcher removed from the active path; CLI/cache/download bytes identical; canonical Fixture B GLB SHA-256 adbd4804...; nested-pivot harness C17 + legacy round-trip C18, 45/45 checks in both in-process and HTTP modes.

### ease-display-compile-report
- **First seen:** R4 (register G row)
- **Request:** DesignBridge compile-report ease display did not match playback (start-key ease).
- **Status/evidence:** R5C register section G: 'Compile-report ease display - Start-key ease now matches playback; harness C19 - Resolved in DesignBridge Round 4'.

### vegetation-mechanical-fragmented
- **First seen:** pre-R5 spec (register B1)
- **Request:** Vegetation looks mechanical and fragmented: narrow slabs, disconnected pieces, repeated rectangular masses, abrupt joins, weak trunk-to-branch transitions, insufficient canopy volume and limited material variation.
- **Status/evidence:** R7B split verdict: boxmodel-flora fragmentation CONTRADICTED (conversion lossless, max coordinate error 0.0, worst bone-attach gap 1.0 voxel); block-tree fragmentation CONFIRMED -> fixed R8 COMMIT 2 (authored islands bridged with 16 cells across 7 structure files; placement floaters eliminated; VLM-verified before/after shots); roots fixed (403 at grade); R11 added 4 organic mesh flora species rendered in-game (GLGate flora phase PASS, plant-region diff 5.21%, VLM-verified); R12 added 5 variant specimens for species variation.

### terrain-flat-geology
- **First seen:** pre-R5 spec (register B4)
- **Request:** Terrain is too flat or lacks coherent geological structure: needs multi-scale deterministic forms (macro landforms, meso ridges/terraces/gullies, restrained micro variation), 1/8-grid quantization, no spikes/gaps; user later: 'The land should NOT be flat - utilize the shape variety and shape height sizes; texture and shape randomness'.
- **Status/evidence:** R10 COMMIT D: surface shape accents (98 cells on the 3x3 spawn chunks; forms {1,2,13,19}), S1 rolling floor 63.0..64.8 (stddev 3.38 m, 1014 distinct dry heights over 3969 samples), S2 benches 6->3 m, S4 quantStep 7->4, micro-crag x3.6, gentler river banks, smooth ocean shelf blend, per-cell 90-degree top-tile rotation (4 distinct UV windings); HeadlessTest r10 terrain checks PASS; TerrainContinuityProbe 0 jumps; POST-R10 re-verified. Open note from the reports: Applies to NEW chunks only (saved chunks keep their terrain byte-exact by design); forms 14/16/17/18 deliberately excluded from generation.

### boss-entity-meshes-invisible
- **First seen:** R3 synthesis (register B6)
- **Request:** Boss/entity meshes can be effectively invisible (reported by GLGate; root cause not established at the time); required confirmation of renderer, bounds, draw submission and visible output.
- **Status/evidence:** R12: entity-anchor misclassification fixed for all 80 entity keys (rigs no longer render 0.5 m off-entity with corner yaw); GLGate bossdoc mode 10/10 PASS, GL errors 0; POST-R10 section 6: 'every boss renders (pixel diffs 7.06-74.52% vs baselines)'; R12 definition-of-done requires an in-engine capture behind every claim.

### perf-frustum-culling-front-to-back
- **First seen:** 120FPS report (B5/backlog #6)
- **Request:** No frustum-plane extraction or front-to-back sorting of chunk sections: visibility uses distance/fog culling only (visible=41 vs meshed=161 in the F3 line); extract 6 planes from u_viewProj once per frame and sort visible opaque sections by distance for Early-Z.
- **Status/evidence:** R14 Track E3 smallest effective change: near-first opaque chunk ordering (hardware early-Z) measured FREE on llvmpipe across the eight bench scenarios; the water pass keeps far-first semantics; remaining E3 items stay individually tracked (persistent-mapped buffers, MDI, upload budget+fences, entity instancing, render interpolation)

### perf-f3-observability
- **First seen:** 120FPS report (backlog #9)
- **Request:** F3 upgrade: report 1% low FPS, P99 frame ms, sim ms, interp alpha, upload-queue depth and GC pause total with zero-alloc formatting (rule: a subsystem that busts its budget >1% of frames must post its P99 before it is considered done).
- **Status/evidence:** R14 Track E1: FrameStats ring (avg FPS, 1% low, p99/worst frame time), GcMonitor (real GC pause accumulation + heap/direct/non-heap), the machine-readable [perf14] line, and the F3 stats panel (suspends while a modal owns the screen); GPU frame time from the renderer's own section-query ring (terrain+water+post) after the concurrent-query INVALID_OPERATION was caught by the gate's GL-debug check

### turret-tick-npe
- **First seen:** R5C
- **Request:** Repeated frame-level NullPointerException ('Cannot read field dead because var0 is null') at bf.Main.lambda$turretTick$20, called by Collection.removeIf then turretTick/stageATick, repeating every frame and skipping tetherAuraTick/magBootsTick; register priority: High, address before broader gameplay/content testing.
- **Status/evidence:** R5C commit 38d6874 (+17/-2): target-loss branch now removes the entry instead of storing null; cleanup null-tolerant; root cause proven (a powered turret losing lock stored null, next frame's removeIf dereferenced it). TurretCrashBattery 20/0 (old classes 11/9 with the exact NPE reproduced); HeadlessTest 1397/0; 5-minute real-game boot: 0 frame-crash lines. Preserved: TurretCrashBattery 20/0 on the R8, R9, R10, R11 and R12 final builds. Open note from the reports: Interactive gameplay verification on the user's machine still pending (sandbox is headless Xvfb/llvmpipe only).

### command-text-entry-controls
- **First seen:** pre-R5 spec (register D2)
- **Request:** Command/text-entry controls deferred: Tab/Shift+Tab focus, arrow/caret navigation, Ctrl+A/C/V/X, Ctrl+Z/Y where supported, Home/End, Shift+Arrow selection, correct copy/paste, and suppression of gameplay shortcuts while text input is focused.
- **Status/evidence:** R14 Track C: full text input in production (KitText caret/selection/clipboard, Ctrl+A/C/V/X/Z/Y, Home/End, caret-anchored horizontal scroll, game typing suppression while a field owns focus); gate: search field typed+committed through the char path

### s3-seabed-ore-texture
- **First seen:** R7B
- **Request:** S3 regional ground (block 209 abyssal_seabed_rock) reuses the abyssal_chitin ORE texture shared with voidsteel_nodule_ore (184) and a mob material - the abyssal seabed has no dedicated texture (the missing-S3-seabed asset of the round brief).
- **Status/evidence:** R12 COMMIT 4 (3965b21): block 209 now carries its own abyssal_seabed tile (silt basalt, cold sediment veins, shell scatter) authored through the DesignBridge texture grammar; source + recipe + material map preserved. R8 had recorded it as a documented dependency needing a DesignBridge export (no substitute wired).

### s4-spire-slab-texture
- **First seen:** R7B
- **Request:** S4 surface spire_ceramic_slab (block 210) reuses spire_ceramic.png (pixel-identical to block 125's cell) while a distinct spire_ceramic_tile.png exists unused (low severity).
- **Status/evidence:** R8 COMMIT 3 (42834c8): one-line blocks.json change 210 -> spire_ceramic_tile; chain verified end-to-end (RegionAtlasProbe: layer 274 cellsha changed to the distinct tile); HeadlessTest r8c3 checks lock the binding (210 cell == block 186 cell, != block 125; 1401/0). R12's proposed S4 deck de-duplication was REVERTED to honour the locked contract, and the authored-but-unshipped spire_ceramic_deck tile is preserved with its source for a future contract change.

### held-weapon-scale-orientation
- **First seen:** R10 (user complaint)
- **Request:** The problem with the guns being loaded as SUPER SMALL - three stacked defects: double-scale (parseV1 already converts voxels to metres, HandRenderer multiplied by 0.028 again; a 13.8-vox rifle rendered at 2.4 cm, ~36x too small), a rotBasis pivot bug that translated the whole gun a metre forward, and an axis swap that stood rifles muzzle-up.
- **Status/evidence:** R10 COMMIT A (1ee50c3): view span 0.91 m, stock 0.21 m, muzzle 1.11 m; 3 new HeadlessTest hand-span checks + the near-plane gate; POST-R10 per-rig dimension audit: all 49 rigs metre-scale, no double-scale signature, muzzle -Z / grip +Z matching the emitters; HandGunProbe live re-measure 0.907 m; the lantern at authored size. Open note from the reports: WEAPON_VIEW_SCALE = 0.6 is a deliberate documented viewmodel proportion (100% would push stocks through the near plane).

### partial-height-gaps
- **First seen:** R10 (user complaint)
- **Request:** Unable to handle the 1.8 blocks and other heights properly without having gaps on it - ShapeMesher.fullOccluderAt ignored fracSteps (a 1/8..7/8-high column counted as a full occluder, leaving vertical slits at every shape/partial-terrain seam plus AO seams), and rigid cubes over fractional terrain left open horizontal bands under structure floors and wall bases.
- **Status/evidence:** R10 COMMIT C (cef40b1): frac-aware occluder (a natural neighbour occludes only at frac 8, agreeing with Mesher.cube sideCover) + rigid-cube fusion (side faces extend down to the supporting column top, bottom face lands on it); locked by 3 fixtures through the WORLDGEN write path (skirt quad spanning 41.625..43 at x=9; unclosed slab face at x=10 - both absent after); HeadlessTest r10 gaps checks PASS in 1458/0.

### studio-engine-parity-check-system
- **First seen:** R10 (user ask)
- **Request:** Create a check system to see whether the game matches the DesignBridge system - it should load the same way as what is on the design bridge; also: have you fixed the loading of the JSON, is there no error on loading them, and how can you check?
- **Status/evidence:** R10 COMMIT B: 248/248 boxmodels + 32/32 structures IDENTICAL, PARITY PASS (mechanically re-runnable, one-line diff pinpoints fields); POST-R10 extended it to an explicit expected inventory (261/33 incl. 13 placeholders + the procedural landmark mirror) and full placement comparison; it caught real defects on its first runs (structure packed-cell channels; hydro occMaxY hardcode); re-run PASS in R11 (258+13) and R12 (263+13, 32+1).

### structure-packed-cell-channels
- **First seen:** R10
- **Request:** The game read the structure cell damage field from the wrong bits (packed >> 48 & 255 - a cladmask/crack/light mix) where structurebridge.py authors crack in bits 49-50 and light in bits 51-54; cells read damage 40/48/64 where the studio authored crack 0-3, and the light channel was never read at all.
- **Status/evidence:** R10 COMMIT B (0c5acc5): cellDamage = (packed>>49)&3 (any crack swaps stone/dirt/gravel to the worn variant 110 at stamp time) and cellLight = (packed>>51)&15 extracted per cell - 1359 shipped cells carry authored light, now counted at load, shown in /spatial and compared by the parity checker; 4 HeadlessTest structure-channel checks (1458/0). Open note from the reports: Live light-engine application is a separate open entry (structure-light-channel-not-applied).

### armor-paper-doll-loadout
- **First seen:** R10 (user ask)
- **Request:** Proper menu for the armor: the v5.9.1 PaperDollRenderer was complete but dead code - the inventory LOADOUT panel was 4 text-only cards.
- **Status/evidence:** R10 COMMIT G: mannequin + every equipped armor mesh drawn beside the stats through the LIVE renderer bridge (no second 261-model instance); HeadlessTest p3 doll checks ('the paper doll is char_lineman + 4 attached armor meshes', 'all 4 equipped meshes resolve to boxmodels on disk') PASS in 1458/0; POST-R10 re-verified.

### third-person-mode
- **First seen:** R10 (user ask)
- **Request:** Third-person mode requested: implemented on F5 with a raycast-clamped camera (walls cannot swallow the body), the first-person hand pass skipped, and the player body + equipped armor rendered through the mob entity path.
- **Status/evidence:** R10 COMMIT G + FIXUP b808af9 (keybind migration: CULL never collides with VIEW on F5); HeadlessTest 'third-person body + armor share body space (body h=1.75 m, chest band inside)' PASS; POST-R10: KbProbe VIEW=294 (F5), CULL=301 (F12); equipped armor renders through Renderer.renderBoxmodelEntity. Open note from the reports: Static-pose limitation tracked separately (third-person-static-pose).

### held-weapon-textures-dedicated
- **First seen:** R7B
- **Request:** No weapon-dedicated texture exists: all 49 wpn_* rigs borrow block textures through the 12-entry HEX_PALETTE nearest-RGB LUT (sidecar_rigs = 0); dedicated weapon art was the explicit outstanding asset-production task from POST-R10.
- **Status/evidence:** R12 COMMIT 3 (82ac6bf): 20 dedicated 16x16 tiles authored through the real DesignBridge texture compiler (.tex sources/recipes/material maps preserved); all 49 rigs carry sidecars binding all 39 authored colours; live-object verification: 20 distinct layer triples, zero block-art fallbacks; 9 first-person in-engine viewmodel captures (3 canon heads x mk I-III) + 49-rig before/after sheets with VLM-confirmed material differentiation. Open note from the reports: R8's studio-side 'MAP TEXTURES slot bindings' non-goal is not explicitly re-claimed as closed; mk4-rig VLM flags were traced to the offline preview renderer (the in-hand canon rigs pass the shipped audits).

### missing-flora-stage-models
- **First seen:** R7B
- **Request:** 10 flora _2/_3 stage boxmodels (litho_slag_dendrite_spire, litho_siphon_glass_chimney, anomaly_prism_lattice_arbor, litho_resonant_tuning_spire, flora_conduit_mycelium_column - each _2/_3) are FLORA_PROP_MODELS table entries with no JSON in any layer; no authoring source ever existed.
- **Status/evidence:** R11 COMMIT 3 (953168e): ten models NEWLY AUTHORED (explicitly not restorations) through the designbridge.py model grammar, compiled via the real CLI (check PASS, 0 errors 0 warnings), shipped under both keys with sidecars binding base-species textures; HeadlessTest r11 stage models checks (all ten load, 114 cuboids, pair geometry shared, atlas layers resolve) + parity 258+13 IDENTICAL; R12 then replaced the 5 duplicate _3 stages with genuine variants.

### entity-anchor-misclassification
- **First seen:** R12
- **Request:** Every LIVE entity-path rig added after v5.7 (80 keys: valkor_boss, bramble_sentinel, weld_hound, feral_automaton, artist skins, NPC rigs, char_lineman and all 55 armor pieces) parsed as BLOCK-anchored: each rendered 0.5 m off its entity and yaw-rotated around a corner 0.71 m from the true centre (a turning bramble sentinel orbited its anchor; the F5 body and armor sat 0.5 m off the camera centre).
- **Status/evidence:** R12 COMMIT 2: ENTITY_ANCHORED completed for all 80 entity keys, mirrored verbatim into the parity reference; verified by the parity gate and the corrected R9 E2E socket expectation; bossdoc captures 10/10 with VLM verification.

### boss-emissive-flat
- **First seen:** R12
- **Request:** Emissive signature parts were flat: the bramble's lamp eyes and gate slats, ophir's 6 dorsal capacitors + head + jaw, solis's 12 mirror petals + core beam and the furnace lord's belly grate carried off-LUT colours (#71c6d8 is 81 RGB units from the nearest palette row) that snapped to flat non-emissive tiles.
- **Status/evidence:** R12 COMMIT 2: re-bound to exact-LUT emissive hexes (optic cyan / arc amber); VLM verification ('cyan lamp eyes visible... amber glowing core clearly present... glow bands on the pipes visible') plus a per-view pixel audit on the turntable captures (R12_boss_sheet_*_after.png).

### valkor-weakpoint-pipes-floating
- **First seen:** R12
- **Request:** Valkor's 8 coolant-pipe weakpoints floated in air: zones 3-8 sat 1.9-3.05 m from any visible cube (zone radius 1.0 m) on the live valkor_boss rig (the inventory's first pass audited the wrong file, valkor_iron_colossus.json; corrected in COMMIT 62f3efd with live-rig numbers).
- **Status/evidence:** R12 COMMIT 2: eight dedicated pipe_coolant bones authored with visible brass riser geometry rooted in the dorsal hardware (copper root brackets, twin thermal glow rings readable at 13 m); zones re-bound to the bone pivots - idle positions bit-identical and the zones stay glued to their hardware during the phase-2/thermal-stun animations; VLM first verdict 'floating pipes - FAIL' -> after: 'rooted, the worst offense fixed... Strong. The crucible gantry fantasy lands immediately'.

### broken-armor-pieces
- **First seen:** 1.0 delivery / R12 manifest 2.1
- **Request:** 5 armor pieces have no model file (armor_vanguard_sluice_mk1_chest, armor_bathysphere_mk3_chest, armor_charter_shift_mk1_chest, armor_charter_shift_mk2_head, armor_charter_shift_mk2_chest) - the armor.json broken list, hidden from loot/crafting; armor.json documents that dropping in fixed armor_*.json files needs zero code changes. The 1.0 report earlier noted 10 broken DesignBridge armor exports kept broken:true and hidden by design until re-exported.
- **Status/evidence:** R12 COMMIT 5: all five re-authored through the model grammar in the sets' own design language, shipped, un-flagged in armor.json and registered - 60/60 pieces now register (was 55), verified by the suite; VLM: 'all five read as complete, enclosed volumes... plausible for a chest rig'. Open note from the reports: Three armor _copy stale files remain flagged broken/hidden (separate entry armor-copy-stale-files).

### settings-dead-gi-ssr-blurry
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** Graphics unusable: everything blurry/pixelated, settings do nothing - render scale was 50% in every logged session; on llvmpipe software GL Settings.apply silently forced GI/SSR back OFF every apply (the two headline toggles were provably dead); fog/vignette/darkOut never persisted; view distance never restored at boot; the missing bloomHigh key defaulted to HIGH; /scale did not persist.
- **Status/evidence:** 1.0 section 2: GI/SSR now honor the user's choice on every driver (software GL only warns); fog/vignette/darkOut persist; radius restores at boot; bloomHigh defaults LOW; /scale persists; settings.json ships 1920x1080 @ 100% scale; camera/partial-tick audited end-to-end (interpolation correct, no quantization anywhere in the view path).

### alt-mouse-release
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** Alt doesn't show the mouse: after Alt+Tab the release is never delivered, altComboUsed latched true, and the next Alt tap hit the dead guard and did nothing.
- **Status/evidence:** 1.0 section 2: Alt press always re-initializes state; the focus-regained callback clears stale Alt state.

### trees-not-spawning
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** Trees/natural generation don't spawn: (1) pre-v5.9 builds loaded zero tree landmarks; (2) restored save chunks are marked DECORATED forever, freezing the user's 152-chunk world treeless; (3) heightAt rounds fractional terrain, rejecting ~5/8 of all ground-species anchors (probe: 13 props -> 24 after fix).
- **Status/evidence:** 1.0 section 2: applySavedImage now runs a fully idempotent flora pass on any restored chunk carrying no log/leaf/flora_prop (double-stamp impossible); RegionFlora anchors are floor-exact against the fractional surface. | R14B REOPENED + CLOSED the real defect: the greedy Chebyshev-14 spacing filter ran per DECORATING chunk over its own 3x3 candidate view, so the same anchor won one chunk's pass and lost the pass of a chunk it must stamp through - it stamped NOWHERE (measured: 39 'accepted' vs 12 real trees on seed 4242, 0/5 XL cedars; provenance reported phantom trees). R14B fix: acceptance is judged once in the OWNER chunk's pass; every stamping chunk derives the identical verdict. Probe: 60/60 stamped, 60/60 grounded, 0 floating (seed 4242); 63/63 (seed 1337); GLGate trees mode: 3 cedars captured far/mid/near, surfaceGap=0, materials verified

### entity-name-tags
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** JSON-model spawns need name tags for debugging: no name-tag rendering existed.
- **Status/evidence:** 1.0 section 2: NPCs + narrative props always labeled; with the F3 debug overlay every boxmodel mob, NPC and prop in range is tagged (spawn id + rig key).

### held-items-behind-camera
- **First seen:** 1.0 delivery (fixed at v5.9.1)
- **Request:** Hand/held items don't render - no hand yet: the held-rig forward basis was negated, so items rendered 0.4-0.8 m BEHIND the camera and got clipped.
- **Status/evidence:** 1.0 section 2: verified already fixed at v5.9.1; held weapons load their per-Mk head rigs (mk1-3), held shaped blocks render chiseled forms, plain blocks render as cubes, the empty slot renders the arm.

### guide-ui-revamp
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** Guide UI is a wall of text with no images (text-only renderer); later spec feedback C-18: user said 'guide is only text' though the build had a two-column guide, and M-5: no spec ever defines what the guide SHOULD contain.
- **Status/evidence:** 1.0 section 2: full revamp - two-column topic index with colored accents, icon tiles on every card (block cubes via the atlas, weapons/machines via boxmodel projection, mob badges), header bars, page indicator + PGUP/PGDN, 26 icon-bearing entries, 14 topics incl. the RTX/Linux one. Open note from the reports: M-5: the intended guide content list (topics, images, interactivity) is still not written in any spec (spec feedback C-18/M-5).

### boss-hp-spec-game-mismatch
- **First seen:** pre-R7 spec feedback (C-1)
- **Request:** Game boss HP is 5-13x lower than spec (Bramble 200 vs 1400): the spec JSONs (valkor_iron_colossus.json etc.) were never loaded into the game; bosses.json (the file the game reads) holds the legacy numbers. Which is canon - the spec numbers or the game's?
- **Status/evidence:** R14 Track F D2: worldgen/bosses.json (the file the game reads) carries the SPEC numbers (bramble 1400, valkor 3200, ophir 4200, solis 5000) and MobManager.spawnBossById overrides class defaults with BossDef.health at spawn - verified live

### npc-cast-implementation
- **First seen:** pre-R7 spec feedback (C-10)
- **Request:** Four mutually exclusive NPC casts (spec UNIT-07/Dr. Okafor/Sol-Remnant + 3 specialists vs the game's 3 different NPC models npc_sluice_keeper/npc_relay_surveyor/npc_unit_1740 vs campaign-scheduled Kaelen with a beacon prop but no model): which one is the game?
- **Status/evidence:** R14 Track F D8 evidence added: story/npcs.json ships ALL SEVEN ids (the casts were merged, not exclusive); npc_kaelen's model authoring stays queued in Track G
- **Remaining:** npc_kaelen boxmodel authoring (Track G queue)

### ui-spec-implementation-gaps
- **First seen:** pre-R7 spec feedback (C-17)
- **Request:** UI spec vs shipped: machine_fluid_pump_refinery.ui.json exists for a machine that doesn't exist and 12 spec machines have no UI json; the spec's Layer-1 weapon radial ([Q] weapons) is in the nav spec but the shipped Inventory has no weapon equip slot - confirm the hotbar gets a dedicated weapon slot + radial quick-swap as spec'd.
- **Status/evidence:** R14 Track A: the 14-screen migration is complete - production KitApp documents with real view-models (GuideData codex 14 topics/12 entries, Keybinds rebind capture round-trip, Equipment canonical slots, live player vitals); the uiprod gate walks every screen with machine proofs + captures at 960x540/1280x720/1920x1080

### asset-integration-table
- **First seen:** pre-R7 spec feedback (C-21)
- **Request:** The v8.0 asset-integration table (section 8.3) is still the empty template ('[Paste remaining repo models here]'); the spec asks the repo to populate it and the repo never did.
- **Status/evidence:** The spec feedback itself designates STRATA_ASSET_AUDIT_UNMAPPED_AND_UNUSED.md as the filled 8.3 deliverable; R12 COMMIT 1 (3d72fc9, corrected in 62f3efd) built the complete cross-referenced visual inventory (242 blocks, 106 atlas textures, 263 boxmodels, 32 structures, 4 flora meshes, 49 weapon rigs, 29 machines, 60 armor pieces, 8 canon bosses) verified against every runtime consumer.

### studio-flora-pipeline-integration
- **First seen:** R7B/POST-R10 (outstanding) -> R11 (fix)
- **Request:** Four Studio flora defects: payload.py::mesh_payload returned EMPTY positions for flora; compile_bridge.py::export_artifacts fell into the generic prop exporter and died on p.mesh; thumbnail generation had the same defect; errors did not name the failing asset/stage. Plus the flora lexer ate every UNQUOTED #hex as a comment, so all three reference materials silently fell back to the default bark colour.
- **Status/evidence:** R11 COMMIT 1 + 1b (8d50040, 5203233): dedicated flora branches render the SAME triangles fb_core.build produces, grouped per part; export writes strata.flora.v1 JSON + STL + OBJ + preview PNG through florabridge (flora never routes through the prop exporter); export refusals name asset, kind and stage; the attached-# lexer rule ported from structurebridge; studio_flora_check.py 16/16 PASS (cedar_refinery_stand: 3528 tris on the wire, 7 groups; thumb_probe.png renders, 8432 B).

### flora-runtime-consumer
- **First seen:** R9 (limitation) -> R11 (implementation)
- **Request:** strata.flora.v1 had NO runtime consumer (verified by exhaustive grep; the voxel engine consumes cells and boxmodels); the R11 brief required an organic flora asset to survive authoring, compilation, preview, export, loading and final game rendering with its intended geometry, scale, materials and spatial placement preserved.
- **Status/evidence:** R11 COMMIT 2 (64d70e1): FloraMesh is a function-for-function port of florabridge's builders (md5-seeded value noise, centripetal catmull, parallel-transported swept tubes, fbm-displaced lobes) incl. compiler quirks; the _reference vertex-parity check caught the rotAround non-orthonormal bug on its first run (one-line fix); 5 load-time refusal gates (format, verdicts, px_per_m=16, deterministic triangle parity); worldgen wiring through region_flora.json (duskcap fern S1, bloomthorn + cedar refinery stand S2, mosslet S4); GLGate flora phase: the organic mesh RENDERS in-game (plant-region diff 5.21%, quiet-ambient floor ~0.65%), VLM-verified, carrier restored.

### flora-material-header-binding
- **First seen:** R11
- **Request:** The flora compiler resolves a part's build colour from the material= ON THE PART HEADER LINE at parse time; an indented material= records the param in the export but does NOT tint the Studio build - the first drafts of all four documents used indented bindings (Studio build vs export would have diverged), and the shrub's bark named thermal_slag_orange, a texture that does not exist in the atlas (silent colour-snap fallback).
- **Status/evidence:** R11 section 3: documents re-bound on the header line (contract documented in FLORA_PIPELINE.md and each .flora source) so Studio build, export and engine rebuild agree exactly; the shrub's bark re-bound to the real smolder_slag_vent texture.

### designbridge-authoring-integration
- **First seen:** R9 (limitation 9.7) -> POST-R10 (fix)
- **Request:** R9's placement-emitting exporter lived as a vendored patch disconnected from the real Studio bundle; .sb authoring documents for the 32 shipped structures were never retained (the shipped JSONs ARE the compiler's own export format), so the placement metadata had to be emitted by the authoritative compiler itself.
- **Status/evidence:** POST-R10 COMMITS 1-2 (65c2292, 244be62): authoritative compilers shipped with export_json emitting strata.placement.v1 (anchor = densest column with tie-break locked to StructureLoader.trunkColumn(), groundPlaneY=0 authoring law, contact = every column whose lowest cell sits in the band) + a reauthor mode validating format/cells/materials/channels; all 32 production structures re-authored through the real compiler (only change = +placement; cells/materials/forms/size/name/seed byte-identical; in-place --check 32/32); worldgen A/B gate: SHA-256 IDENTICAL worlds on 3 seeds (1.34M/1.41M/1.36M voxels); load summary 'authored placement metadata: 32/33'.

### structure-parse-strict-validation
- **First seen:** R9 (D1-D6, D13)
- **Request:** strata.structure.v1 was never validated at parse: the format field was never checked (any JSON parsed); Gson getAsInt silently corrupted numbers (3.7 -> 3, NaN -> 0); cells outside the declared size were accepted and stamped; material ids > 31 silently became block 35 at stamp time; unresolved textures fell back silently to block 35; occupied space was never computed (bbox assumed - shipped structures fill 4.81-43.06% of their bbox).
- **Status/evidence:** R9 COMMIT A (afca02b): strict adapter - format checked, finite+integral strictInt, cells-inside-size and 0..31 material ids rejected with quoted reasons, occupied bounds computed from actual cells, unresolved-texture fallback kept but WARNs with key/alias/stem, malformed arrays rejected with exact field paths; parse sweep: 33/33 shipped structures parse, 0 rejections, 0 material fallback warnings; HeadlessTest spatial conformance (Fixtures A-F + 12 invalid inputs) 1440/0; parity IDENTICAL through R12.

### structure-placement-anchor-offset
- **First seen:** R9 (D7/D8)
- **Request:** Placement origin was inferred, never authored: buildings used median-of-5 heightAt samples + 1, flora used the footprint centre (R8: trunk column), with even-size truncation bias; measured across 17 shipped trees the trunk sat up to 10 blocks off its anchor cell (max Manhattan 15); the contact band was inferred (global minY..+3) and contact columns were not authored.
- **Status/evidence:** R9 COMMIT C (6699ea5): origin = anchorCell - authored anchor (-> trunk column -> centre fallback), ay = floor(exactHeightAt(anchor column)) + 1 - authored groundPlaneY, authored contact band/columns drive the footing; production tree stamped cell-exact (0 wrong/0 missing/0 extra, floatingContacts=0). POST-R10: all 32 structures re-authored with strata.placement.v1 through the real compiler; A/B worlds SHA-256-identical on 3 seeds; parity compares placement field-by-field (32/33 authored). | R14B NOTE: the R9 authored-anchor contract held for every anchor that stamps; the R14B phantom-anchor defect was the ACCEPTANCE rule, not the anchor math (probe: 60/60 stamps exactly at the authored anchor column)

### procedural-landmark-parity
- **First seen:** POST-R10
- **Request:** Parity coverage: 33 structures dumped vs 32 compared - the 33rd (hydro_substation) is an in-code landmark silently skipped with an INFO line, and a silent skip is what the round was asked to eliminate; the first mirror comparison also caught a real defect: the procedural landmark's occupied bounds were hardcoded (occMaxY=6) while its perimeter walls reach y=8, violating the R9 occupied-from-cells contract.
- **Status/evidence:** POST-R10 COMMIT 3 (a4f1b04): explicit expected inventory (32 structure JSONs + 1 procedural landmark), statuses IDENTICAL/INCOMPATIBLE/MISSING/UNSUPPORTED-source/UNEXPECTED; ref_hydro_substation is a statement-by-statement Python mirror of buildHydroSubstation compared coordinate-level; the occMaxY hardcode fixed (bounds derived from the cells; the mirror agrees); parity PASS exit 0, re-verified in R11 (procedural: 1 IDENTICAL-to-generator) and R12.

### report-count-lineage-discrepancies
- **First seen:** POST-R10 (R11 for the zip count)
- **Request:** Reporting discrepancies requiring reconciliation: 33 vs 32 structures compared; 1440 vs 1447 HeadlessTest start count; 11 vs 18 new R10 checks; the R10 report's parenthetical 'byte-identical to R8 HEAD 42834c8' conflated the R9 baseline commit; GLGate 0 errors (R10) vs 1 (R9); 'authored placement 0/33' (R9) vs 32/33; the R10 zip claimed in download/ did not exist after the recycle; the POST-R10 zip report said 1216 entries vs SHA256SUMS' 1217.
- **Status/evidence:** POST-R10 section 7 reconciles each discrepancy with mechanical proof (a git worktree at 57217f4 re-run -> 1440/0; 18 = 1458-1440; GLGate re-measured on BOTH trees -> 17/0/0, the R9 single debug error does not reproduce - a transient of that session's llvmpipe stack, not a code defect); section 8 rebuilt the R10 zip from the final source with all gates green; R11 section 7 proved 1217 was the true shipped count (the report file itself was swept into the rebuild) and the round's zip builder now derives counts from the FINAL artifact.

### sandbox-recycle-loss-class
- **First seen:** R8 (first disclosed incident)
- **Request:** Recurring sandbox-recycle damage: the 2026-12-09 recycle deleted 171 resource files (incl. recipes.json, many boxmodels, shaders, worldgen JSONs) plus the bundled JDK and lib/ jars; a recycle reset git history to a single upload-only init commit and deleted root docs/ + README_FIRST.txt; a recycle removed work/round3 (the Fix2 battery fixture bytes); a recycle removed the R10 deliverable zip from download/.
- **Status/evidence:** R8 section 0: all 171 files restored byte-exact from the hash-verified STRATA_R6A_PLAYABLE_LATEST.zip (0 content differences) plus the identical JDK 21 (sha256-verified); the HeadlessTest crash was proven recycle damage (1397/0 after restoration on pre-fix source). R9 section 0: baseline 857653e verified against the hash-verified R8 deliverable (blockforge/src and lib/ byte-identical); original shas disclosed unreachable. R10 section 9: Fix2 fixture synthesized from the documented contract (semantics preserved, green 13/0). POST-R10 section 8: zip rebuilt from the final source, all gates re-run green. Open note from the reports: Standing environmental risk: keep hash-verified deliverable zips + work/backup_round* archives as the restore path.

### test-harness-production-save-writes
- **First seen:** R7B (event) / R9 (incident) / R11 (incident)
- **Request:** Test harnesses have repeatedly touched real user-side files: a diagnostic GLGate boot autosaved into the real sandbox save strata.db (SHA moved a4218c1a->d7106f5a, 59 edited chunks; no restore performed that round); running HeadlessTest with CWD = blockforge made its g7.1 save check wipe the machines table (14,196 rows) of the real save; HeadlessTest keybind-remap tests dropped the scheme v2 marker from the real controls.json on every run.
- **Status/evidence:** R9 section 0: the machines table restored byte-exact from the pre-round backup (hash re-verified) and the harness law established ('HeadlessTest must run from the repo ROOT'; every later gate run hash-guarded before/after). R11 section 2: both keybind remap sites snapshot/restore the file (the g5.1 settings pattern), working tree stays clean. R12 section 6: 'the one-shot-saves discipline (all test worlds are scratch copies)' preserved. The R7B event itself was measured harmless (gen-vs-save: 0 block ids changed) and the user's delivered ZIP was unaffected. Open note from the reports: Keep the harness law enforced (repo-root runs, disposable CWDs, hash-guarded saves); no pre-event snapshot exists on the sandbox side for the R7B event.

### partial-install-class-crash
- **First seen:** v5.6.3 engine stack (pre-R7)
- **Request:** A partial/interrupted delivery merge leaves build/classes mixed, causing NoClassDefFoundError: bf/debug/StallWatchdog$QueueDepths at boot and rendering bugs that exist in NO shipped build; incremental patches must preserve the full directory layout (incl. all $ inner-class files).
- **Status/evidence:** v5.6.3 self-healing launcher: stamp check -> BootProbe integrity -> automatic clean javac rebuild from the shipped sources if either fails (JRE-only installs get an exact diagnosis); manifest-sha256 ships for file-by-file verification; rule 'never ship saves/logs/shader_cache/crash.log in a zip'; BootProbe integrity OK (373 classes R10, 377 R11/R12) in every round gate since.

### trimmed-registry-red-texture
- **First seen:** v5.6.2/v5.6.3 (pre-R7)
- **Request:** The 'everything is the same red texture' report: a local blocks.json that parsed but had NO texture data (the old trimmed REGISTRY_SAVE output) silently replaced the packaged art.
- **Status/evidence:** Engine stack section 3.2 robustness law: a corrupt blocks.json is backed up and the packaged registry loads; a texture-less file is moved aside to blocks.json.trimmed.bak so the packaged art always wins; a final ensureTextures() guard recovers any remaining missing face and a loud magenta debug tile is the absolute last resort; 'Atlas.bake() can no longer NPE on any data file.'

### r13-ui-architecture
- **First seen:** R13
- **Request:** Replace the hand-coded UI approach with a modern, customizable, modular player-facing UI architecture; build and MEASURE prototypes of the leading technologies first.
- **Status/evidence:** docs/STRATA_UI_TECHNOLOGY_COMPARISON.md; GLGate uiproto mode: both candidates 19 PASS/0 FAIL; production mode default-on with --legacy-ui rollback; VLM-verified captures

### r13-settings-registry
- **First seen:** R13
- **Request:** Settings menu must correspond to real engine behavior: typed registry, live apply, rollback, persistence, migration, no orphan settings.
- **Status/evidence:** R14 Track B: registry grew to 23 settings; display family with the 12-second confirm/restore state machine (DisplayService), UI-scale consumer at 100-200%, AudioBus category faders live from the sliders + the audio test; all gate-proven

### r13-font-system
- **First seen:** R13
- **Request:** The UI must be localization-ready with professional typography (the shipped 5x7 uppercase bitmap font cannot express lowercase or accents).
- **Status/evidence:** R14 Track C completed the R13 remaining work: KitText caret/selection/clipboard editing, on-demand CJK atlas growth, ui_strings.json per-document strings tables

### r13-physics-audit
- **First seen:** R13
- **Request:** Review player/environment/combat/entity physics: locate authoritative implementations, identify defects, deterministic regression scenarios, fix, verify.
- **Status/evidence:** R14 Track D measured-first audit (R14Checks, headless): jump impulse 0.42, airborne gravity -0.08/tick, ground friction 0.45/tick, air drag 0.915/tick, step assist on 1-block ledges (and blocking without it), water entry/buoyancy clamp/swim-up/exit, 120-tick slope traversal with zero clips, projectile drag-damped parabola (expected 0.3294 vs measured 0.3294), armor DR cap 0.75 - all laws PASS, no confirmed defect to fix (D1/D3/D4); D2 = the fractional ruling + the 240-column geometry parity regression

### r13-benchmarks
- **First seen:** R13
- **Request:** Reproducible benchmark scenarios + budgets (avg FPS, 1% low, CPU/GPU frame time, draw calls...), GPU timer queries, 60 FPS target at 1080p High on the reference laptop.
- **Status/evidence:** R14 Track E2: BenchMode builds the eight directive scenarios through the real systems (TemplateManager, machines.json, FluidSystem, spawnBossById, spawnMobById) with a deterministic orbiting camera; scripts/r14/bench.sh + the llvmpipe-is-directional warning + the RTX 4050 native runbook; eight scenario rows recorded (llvmpipe directional: water heaviest GPU sections 624 ms, structure max tris 122K)
- **Remaining:** native-GPU execution is tracked separately as perf-real-hardware-profiling

### r13-controller-navigation
- **First seen:** R13
- **Request:** Gamepad support: focus navigation, gamepad prompts, controller keybinding interaction.
- **Status/evidence:** R14 Track C: GamepadNav drives the production screens (poll path gate-proven); TAB focus navigation verified in production; CJK on-demand font subsetting (NotoSansSC shipped) + ui_strings.json localization indirection

### r13-inventory-uikit-migration
- **First seen:** R13
- **Request:** The production UI architecture must own every player-facing screen (inventory, armor/loadout, crafting).
- **Status/evidence:** R14 Track A: KitApp owns every major player-facing screen (SCREENS: pause, inventory, armor, crafting, character, controls, codex, graphics, display, audio, confirm, main_menu); GLGate uiprod 38/0 PASS - inventory bound to PlayerInventory with exact-count pick/place/split, crafting bound to the authoritative recipe list with a real craft.make consumption, --legacy-ui remains the rollback

### r14-uikit-clip-boundary-batch
- **First seen:** R14
- **Request:** Crafting screen tag buttons (and CLOSE + the status row) rendered borders but NO text once the recipe repeater populated - GLGate uiprod caught it as 0 glyph pixels.
- **Status/evidence:** root cause: the DEFERRED batch + scissor state at flush time - the batch emitted above the scroll-area was flushed only when a font page switched inside the scroll content, i.e. INSIDE its scissor, and was silently clipped away; fix: flush() at every clip transition (the same rule as the font-page switch); gate now 38/0 with the tag probe at 356 glyph pixels + full-image pixel verification of the crafting capture

### r14-handrenderer-byte-counters
- **First seen:** R14
- **Request:** Persistent GL debug error 'GL_INVALID_VALUE in glDrawArrays' from the 3D pass: falling blocks stopped rendering past the 3rd block and item drops past the 21st.
- **Status/evidence:** decompiler-typed BYTE vertex counters wrapped negative (36 verts/block, 6/drop); the negative count reached glDrawArrays; fixed to int; the gate's GL debug error count went 1 -> 0 across a full run (the KHR_debug stack capture named the exact call site)

### r14-perf-instrumentation
- **First seen:** R14
- **Request:** R14 Track E1: machine the F3/profiler overlay - avg FPS, 1% low, p99 frame time, sim/render split, draw calls, chunk/tri counts, mesh rebuilds, GC pauses, heap/direct/non-heap memory; zero allocation in the hot path.
- **Status/evidence:** FrameStats ring + GcMonitor (GC notification listeners) wired into the frame loop, the [perf14] machine line (parsed by bench.sh) and the F3 panel; GPU time via the renderer's section-query ring; HeadlessTest exercises the ring math
- **Remaining:** native-GPU numbers to be pasted from the runbook execution

### r14-benchmark-harness
- **First seen:** R14
- **Request:** R14 Track E2: reproducible benchmarks for the eight directive scenarios (empty terrain / dense forest / heavy machinery / large structure / water / boss / many entities / compound stress) with warmup/measure phases and CSV output.
- **Status/evidence:** scenarios built through the REAL systems (TemplateManager stamping, machines.json blocks, FluidSystem water, spawnBossById, spawnMobById), deterministic orbiting flying camera, warmup/measure phases, CSV per scenario; eight llvmpipe rows recorded (directional); the script embeds the hardware-honesty warning + the RTX 4050 native runbook
- **Remaining:** the native run itself (perf-real-hardware-profiling)

### r14-toolchain-pinning
- **First seen:** R14
- **Request:** The sandbox recycle wiped the gitignored lib/ jars and the untracked JDK; the build toolchain must be one command away after any wipe, with exact versions pinned.
- **Status/evidence:** restore_libs.sh pins the EXACT jar set (LWJGL 3.3.3 - the only 3.3.x whose yoga module has YGNodeStyleSetGap/measure-func surface YogaBackend compiles against; gson 2.10.1; joml 1.10.5; brigadier 1.0.18 from the Mojang host; sqlite-jdbc 3.42.0.0 pre-slf4j) with per-jar sha256 verification and a Maven Central -> Aliyun fallback for 429s; idempotent re-run verified 14/14 OK

### r14b-p0-giant-profiler-overlay
- **First seen:** R14B
- **Request:** User-reported: huge central performance text covered most of the world in normal play. F3 must be a compact corner overlay; the expanded profiler needs its own toggle.
- **Status/evidence:** root cause: drawR14Stats received s = 8 * (height/720) - the 8px margin folded into the FONT scale, so glyphs were 40px wide and the panel 2976px wide; GameState.debug also defaulted ON. Fixed the scale to the graphs' 720p baseline, debug defaults OFF, F3 = compact 6-line corner readout with content-measured panel width (the old fixed 348px background let scaled text overflow it), the full 18-line diagnostics moved to the new F4 STATS page (frame graph + E1 metrics + diagnostics), the whole expanded profiler suspends under production screens; default boot verified unobstructed in the uiprod gate (39/0)

### r14b-p0-cursor-state-machine
- **First seen:** R14B
- **Request:** User-reported: ESC did not release the cursor (menus unusable until a click or Alt), and closing menus left it freed in gameplay. Alt hold/Alt+Tab must work without stuck states.
- **Status/evidence:** grab polarity was INVERTED at all three KitApp sites (opening captured, closing freed); uiOpen() did not know KitApp screens so Alt stole the cursor under them. Now grab(!active()) everywhere, an explicit CAPTURED/ALT_PEEK/FREED/UI_MODAL state machine (holding Alt temporarily exposes the cursor; release restores capture unless a modal owns it; Alt+Tab leaves it freed for the OS), the v5.9.1 stale-alt + STRATA 1.0 corrections preserved, screens closed by their own buttons recapture via frameUpdate, window focus loss clears Alt/hover state

### r14b-p0-sticky-hover
- **First seen:** R14B
- **Request:** User-reported: the gold Crafting outline stayed after the pointer left; a click must not permanently convert a button into a selected state.
- **Status/evidence:** push/pop/close nulled the hover REFERENCE without resetting the element's hovered FIELD, so the clicked button repainted its gold border when you returned. clearHoverState() resets the field + any latched press + tooltips at every screen transition; focus loss clears transient pointer state; keyboard focus keeps its own cyan ring

### r14b-p0-pause-destinations
- **First seen:** R14B
- **Request:** Inventory/Loadout/Character/Crafting must not be pause-menu destinations; E opens the unified workspace with Inventory/Equipment/Character tabs; QUIT WITHOUT SAVING removed from player navigation.
- **Status/evidence:** pause menu = CONTINUE/SETTINGS/CONTROLS/CODEX/SAVE WORLD/SAVE AND QUIT + the E-workspace hint + live save status; workspace tab strip (INVENTORY/EQUIPMENT/CHARACTER) on all three screens with the owning tab marked selected (settings tabs got the same fix - the tab-selected class existed but no document ever set it); dev /quit remains the protected path; uiprod gate 39/0 including the inventory workspace proofs

### r14b-p0-crafting-screen
- **First seen:** R14B
- **Request:** User-reported: overlapping header/search/tabs/status/recipe list and exposed placeholder text on the crafting screen; want a selected-recipe details panel with real ingredient data and an honestly enabled CRAFT action.
- **Status/evidence:** overlap root cause: fixed ~900px panels multiplied by 150-200% UI-scale exceed the window - the effective scale is now capped so the widest production screen always fits (the 100% -> capped-200% consumer is gate-proven at 1920x1080); crafting rebuilt as recipe list + SELECTED details panel (icon/name/station/desc, per-ingredient icon+name+have/need+short count, era line, precise lockedReason, honest CRAFT enable); clicking a row SELECTS (gate drives select -> details binding -> CRAFT and verifies consumption through the authoritative crafter); search + tags filter real recipes

### r14b-p0-autosave-visible-verified
- **First seen:** R14B
- **Request:** Autosave must be safe (never lose/duplicate world data), visible (status + last-save time), flushed at shutdown, and PROVEN by a restart/reload cycle - not claimed.
- **Status/evidence:** the async writer + 60s timer + WAL + shutdown flush existed; R14B added the missing verification and visibility: a new headless battery drives submitAutosave -> awaitWriter -> close -> REOPEN -> reads back the chunk image AND player meta (HeadlessTest 1625/0), a HUD save-status chip (SAVING / AUTOSAVE 60s - SAVED Ns AGO / NOT SAVED YET) and a pause row; Save & Quit kept, QUIT WITHOUT SAVING gone from player navigation

### r14b-design-system
- **First seen:** R14B
- **Request:** Create docs/DESIGN.md: the STRATA visual identity, tokens, typography, grid, surfaces, components, states, motion, wireframes, accessibility - and make settings searchable.
- **Status/evidence:** THE LIVING GRID published as the canonical design document on the real token/style assets (semantic color law tied to the Light Law + 12-LUT materials, 4px grid, four-layer surface ladder, the five interaction states, motion limits, screen wireframes for pause/E-workspace/crafting/settings/HUD, correct-vs-incorrect usage, change control through the JSON assets); searchable settings filter the typed registry by label/help/id with an honest match-count note (gate 39/0)

### r14b-tree-phantom-anchors
- **First seen:** R14B
- **Request:** User-reported: trees still visibly corrupted/missing/unnatural despite R8/R9 passes. Reproduce in the actual game, find the real defect, fix it.
- **Status/evidence:** reproduced headlessly (new TreeStampProbe): 68% of plan-accepted anchors stamped NOTHING (39 accepted vs 12 real, 0/5 XL, provenance lying); root cause: the per-decorating-chunk greedy spacing pass; fix: one verdict per tree in the owner chunk's pass; after: 60/60 stamped + grounded (4242), 63/63 (1337), 0 floating; GLGate trees mode captures far/mid/near with surfaceGap=0 and material-palette verification (bark/needles/moss present in pixel analysis)


## IMPLEMENTED_NOT_VISUALLY_VERIFIED (3)

### linux-gpu-selection
- **First seen:** pre-R5 spec (register C3)
- **Request:** Linux GPU selection and launch behavior: GPU settings should enumerate real adapters; a Windows-only high-performance option must not be presented as controlling Linux; support Auto/integrated/NVIDIA and display the actual active renderer; play-linux-mac.sh previously returned Permission denied. Later asks: 'Make sure the toggle for selecting nvidia graphics card is there' and 'RTX on Fedora - needs in-game switch and instructions'.
- **Status/evidence:** R10 COMMIT F: LINUX GPU MODE (DEFAULT / DRI_PRIME 1 / NVIDIA OFFLOAD) persisted in gpu_prefs.json and applied via restart env injection (__NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia); POST-R10 section 6 code-verified end-to-end + HeadlessTest gpu checks PASS; 1.0 added the F10 RTX GI hotkey + 'RTX + GPU ON LINUX' guide topic. POST-R10: 'there is NO NVIDIA GPU here... the saved preference is NOT treated as proof'.
- **Remaining:** Native hardware verification on the hybrid laptop (select NVIDIA OFFLOAD, relaunch, confirm vendor=NVIDIA in the F3/boot log); the launcher Permission denied fix and real-adapter enumeration are not explicitly documented as done.

### water-reflection-ssr
- **First seen:** R10 (user ask)
- **Request:** Make sure the water physics with the reflection is working properly, flowing like real water - still full water read as a dead mirror (0.011 m/s token drift) and the SSR march missed near shores/structures, falling back to procedural sky (the 'reflection not working' look).
- **Status/evidence:** R10 COMMIT E: CA behaviour verified (downhill flow, equalize, sources, evaporation, water+lava interaction, generated water wakes on edit - g7.x suite green); 0.20 m/s ambient circulation floor on still full water (measured 0.201; g7.4 tightened); SSR march 10->16 steps with finer near-field stride. POST-R10 section 6: 'Visual reflection quality: NOT verifiable in this sandbox - llvmpipe disables SSR'; native procedure documented (real GPU, SSR on MEDIUM/ULTRA: still ocean must reflect shoreline/structures; LOW = SSR off by design).
- **Remaining:** Native GPU verification of the SSR reflections pending; a planar mirror pass for dead-calm pools remains a future upgrade.

### r14b-p0-gpu-selector
- **First seen:** R14B
- **Request:** Real GPU selection: Auto/Intel-integrated/NVIDIA-discrete with adapter enumeration, active renderer/vendor shown separately from the saved preference, NVIDIA mode relaunching with the correct env and the new process's real GL vendor verified.
- **Status/evidence:** display.gpuMode registry setting (Auto/integrated/NVIDIA on Linux hybrid via DRI_PRIME/PRIME-offload env injection; system default/power saving/high performance on Windows via the UserGpuPreferences registry), DETECTED ADAPTERS via /sys/class/drm or wmic, ACTIVE NOW reports the real GL renderer+vendor separately from the SAVED preference, SAVE+RESTART button only when the saved mode is not the one this process booted with, boot compares the saved mode against the real GL vendor and toasts an honest mismatch; llvmpipe verifies the full logic chain
- **Remaining:** native hybrid-laptop verification: run the RTX 4050 runbook (scripts/r14/bench.sh notes) and paste the two boot verify lines


## PARTIALLY_FIXED (14)

### off-lut-authored-color-snap
- **First seen:** R3 (register A4)
- **Request:** Unbound authored colours are changed by the game: unbound colours are quantized to the nearest 12-LUT entry and replaced with anchor-block PNG art, while the DesignBridge contract says unbound colours remain the exact authored vertex colour. R12 measured 230 of 258 boxmodels carrying colours more than 60 RGB units off the nearest LUT row with no sidecar binding.
- **Status/evidence:** R12_TEXTURE_COVERAGE_REPORT section 5: Weapons 0 (all 49 rigs now carry strata.materials.v1 sidecars); Bosses: signature parts fixed (exact-LUT emissive re-bind); remaining drift lives in prop/machine rigs rendering deliberately flat (Law 4).
- **Remaining:** 230 prop/machine boxmodels still visibly snap off-LUT hues to the nearest flat palette tile (documented per-model in inventory.json); the original contract request (preserve exact authored vertex colours when unbound) remains unimplemented.

### boxmodel-v1-import-field-fidelity
- **First seen:** R3 (register A6)
- **Request:** The game importer silently discards valid boxmodel v1 fields: sockets, animation events, top-level fx recipes, animation-key ease/scale, and units/voxPerMetre, plus a different Euler composition from DesignBridge's three.js XYZ convention.
- **Status/evidence:** R9 COMMIT B/C: sockets parsed (149 authored sockets now load, was 0); units/voxPerMetre validated (vox/32 canary now loudly rejected in Fix2Battery); Euler order aligned to the editor (Fixture E: runtime == editor to 0.0); malformed arrays rejected with exact field paths; unsupported anim keys counted and reported in one aggregated line. R10 parity: 248/248 boxmodels IDENTICAL.
- **Remaining:** Animation keys scale/ease/visible/color remain unsupported (separate entry); fx objects have no runtime consumer (separate entry); event cues have no SFX runtime (separate entry); no report documents animation events being parsed per se.

### underwater-region-deferred
- **First seen:** pre-R5 spec (register D1)
- **Request:** Underwater region workstream deferred until material/import parity is stable: underwater attenuation/fog/readability, transparency/particles, lights, transitions, player movement/buoyancy, visibility equipment and progression balance.
- **Status/evidence:** R10 COMMIT E lists underwater fog among the mostly-present v6.0 water optics and verified the CA behaviour (g7.x suite green); but R7B's S3 in-game frame remains NOT TESTED (lies below the Y=62 water plane, needs the drain mechanic) and no round documents buoyancy/visibility-equipment/progression work.
- **Remaining:** Player movement/buoyancy, visibility equipment, progression balance and the S3 underwater in-game visual verification remain unstarted/undocumented.

### ground-species-duplicate-pairs
- **First seen:** R11/R12 (manifest section 2.2)
- **Request:** 36 geometry-duplicate groups found by the R12 inventory, including 20 byte-identical ground-species _2/_3 pairs (the shipped duplicate convention); R12 replaced the ten R11 stage models with 5 genuine _3 variant specimens, but the ~15 pre-R11 pairs remain duplicates by their own shipped convention.
- **Status/evidence:** R12 COMMIT 5: five _3 variant specimens authored through the model grammar (twin-fork dendrite crown, twin-vent glass chimney, broad-crown lattice arbor re-worked after the VLM called its first crown scattered debris, snapped-fork tuning spire, Y-branched conduit column; 133 cuboids total, was 114; pairs-must-differ check added). R12 section 5: 'The ~15 pre-R11 ground-species pairs... remain duplicates by their own shipped convention (documented in the manifest)'.
- **Remaining:** Author genuine _3 variants for the remaining ~15 pre-R11 ground-species pairs (currently duplicates by convention).

### weld-hound-identical-skin
- **First seen:** R12 (manifest 2.2)
- **Request:** Mob skins with zero variation: weld_hound is geometry- AND colour-identical to gloom_stalker (two different mobs, one look); gloom_lurker_299f == gloom_lurker; moss_stalker_d7f2 == moss_stalker - the 'artist variants' carry no variation at all.
- **Status/evidence:** R12 COMMIT 5: weld_hound re-identified onto the foundry palette with thermal jaw glow (definition-of-done: 'weld_hound off its twin'); the 299f/d7f2 artist skins remain identical to their base rigs.
- **Remaining:** gloom_lurker_299f and moss_stalker_d7f2 still duplicate their base skins (no variation authored).

### boss-arena-mechanics
- **First seen:** pre-R7 spec feedback (C-5)
- **Request:** Which anchor-boss arena mechanics from the spec are 1.0-must-haves? (Valkor: 8 coolant pipes + overhead crane + ingot cover; Ophir: 12 m -> 1 m drain valve + 6 dorsal capacitors + 2-2-1 lure; Solis: 3 rim mirrors + eclipse + 12 petals.) None existed in the game at spec-feedback time.
- **Status/evidence:** 1.0 Phase 6: BossSubPart tables auto-bound to rig bones (Bramble 5x vine_plate 80HP/80%DR + gated lamp-eye 2.5x; Valkor 8x coolant_pipe drum 2.5x + stagger-on-break; Ophir 6x dorsal_capacitor 150HP with 0.5^live Arc halving; Solis 12x melee-immune mirror_petals shattered only by her own beam reflected off mirror panels 185/232, each alignment advancing poi.mirrors_aligned); EliteMob stats + arenas.json + BossArenaController (resonance barrier ring seals on engage, reopens on kill or player death - full reset). R12 fixed weakpoint readability (pipes rooted).
- **Remaining:** Valkor overhead crane + ingot cover, Ophir drain valve + 2-2-1 lure and the Solis eclipse are not documented as implemented in any round; the C-5 ruling was never recorded.

### dead-png-textures-unbound
- **First seen:** pre-R7 spec feedback (C-9b)
- **Request:** 45 of the 85 exported PNGs are bound to nothing: every stratum-surface and tree block (ash_soil, slag_crust, vent_basalt, trench_silt, buttress_cedar_log, cedar_canopy_plate, cloud_moss, abyssal_kelp, bramble_vine, mirror_panel...) renders with procedural paint instead of the designed PNGs - the root cause of 'textures are all wrong' / 'trees' textures are wrong'. The fix is mechanical (rebind in blocks.json).
- **Status/evidence:** R7B verified the audited tree/region chains resolve to real export PNGs (13 tree textures SHA-identical to zip83 and bound via stems; S1/S2 dedicated stems); R8 fixed block 210 and R12 fixed block 209; R12 reports all 32 structures resolving every material to a real block (zero block-35 fallbacks) with S2/S5 documented as procedural paints by design - but no single report confirms all 45 originally-dead PNGs are now bound.
- **Remaining:** Audit the full set of originally-unbound PNGs against current blocks.json bindings (per-asset confirmation missing).

### per-mob-data-files
- **First seen:** pre-R7 spec feedback (M-2)
- **Request:** The per-mob JSON files the spec promises (assets/data/mobs/*.json: frame data windup/active/recovery, parry windows, loot conditions like not_killed_by_thermal) were never provided as files - only two examples exist inside the spec text; the game has no loader; the spec's tables leave out aggro leashing, spawn caps per sector, XP/economy values (no XP system specified at all) and tameable/neutral behavior tiers.
- **Status/evidence:** 1.0 Phase 4 made per-mob stats data-driven (spawns.json + StrataMob per-kind behaviors); the file-based frame-data/parry/loot-condition format and its loader were never built, and XP/economy remains unspecified.
- **Remaining:** Mob JSON format + loader, aggro leashing, spawn caps, XP/economy and tameable/neutral tiers outstanding.

### armor-spec-missing
- **First seen:** pre-R7 spec feedback (C-23)
- **Request:** Armor system has no spec at all: 5 armor sets x Mk1-3 x 4 pieces were exported (67 models compiled, 10 failed) but no document defines which sets belong to which stratum, defense values, slot bonuses, set bonuses, Mk progression, crafting recipes or drop sources; the game registers all pieces as generic MATERIAL items with tint-square icons; an armor spec table is needed before wiring equipment slots and player rendering.
- **Status/evidence:** Equipment rendering shipped (1.0 phases 1-3 'armor/hazards' done at baseline; R10 paper-doll + third-person equipped armor, HeadlessTest-verified); R12 re-authored the 5 broken pieces and registers 60/60 - but records no stat/set-bonus/drop/progression spec, and pieces still register as generic material items per the spec feedback.
- **Remaining:** The armor spec table (stratum/tier/drops/set bonuses/Mk progression) was never written; gameplay values unevidenced.

### no-interactive-gpu-verification
- **First seen:** R7B (standing limitation in every round)
- **Request:** All in-sandbox renders are llvmpipe/Xvfb software GL, diagnostic only; no interactive GPU testing is claimed. NOT TESTED specifically: a GPU-rendered frame with the weapon equipped (GLGate exposes no weapon-equip phase), the S3 in-game frame (trench surface below the Y=62 water plane, needs the drain mechanic), the S5 in-game frame (postRelease-gated), and sustained interactive gameplay on the user's actual RTX 4050/Intel setup.
- **Status/evidence:** R14: every production screen is machine-verified under the real renderer (GLGate uiprod 38/0 PASS, GL debug errors 0) and captured at three resolutions; still llvmpipe-only - the RTX 4050 verification remains the standing gap
- **Remaining:** one native run of --glgate + bench.sh on the reference laptop

### r13-off-lut-remaining-count
- **First seen:** R12 (measured) / R13 (register)
- **Request:** Determine precisely how many of the 230 off-LUT boxmodels remain affected after R12, and correct each.
- **Status/evidence:** R12: all 49 weapon rigs bound (0 weapons remaining in the population); the non-weapon remainder of the 230 was measured but not individually re-authored
- **Remaining:** re-run the R12 coverage script with a per-model off-LUT delta report; author dedicated tiles for the highest-visibility models; do NOT nearest-snap unusual colors blindly

### r14-canon-decision-document
- **First seen:** R14
- **Request:** R14 Track F: produce evidence-backed proposed rulings for the 12 never-adjudicated design conflicts (machine IDs, boss HP, weapon scope, boss size, legacy bosses, hydro triplication, mob roster, NPC cast, Night Debt, Light Law, fractional precision, version canon + gate-suite authority).
- **Status/evidence:** both documents complete: every ruling quotes the conflicting sources, shows the shipped implementation, names the save-migration consequence, lists affected systems, and marks dependent code BLOCKED; the fractional ruling adds the 8-axis comparison + the 240-column geometry parity regression
- **Remaining:** canon-owner approval of the 12 rulings; Annex A (spec ID table swap) is mechanical on approval of D1

### r14b-tree-species-coverage
- **First seen:** R14B
- **Request:** Audit ALL production species (sluice cedar, abyssal mangrove, cinder banyan, spire cypress) at far/mid/near on flat, slope and uneven terrain.
- **Status/evidence:** the trees gate spirals 24 rings for each species and captures far/mid/near with terrain classification + grounding checks; this spawn's 384-block neighborhood only reaches the T1 cedar band: 3 cedars captured (all FLAT terrain, all GROUNDED)
- **Remaining:** extend the gate to teleport to each stratum band (cinder banyan / spire cypress / abyssal mangrove) and capture SLOPE + UNEVEN profiles - the species exist and stamp (probe proves per-seed), only the capture set is cedar-only

### r14b-light-authoring-preview
- **First seen:** R14B
- **Request:** DesignBridge lighting must be authorable and previewable: light gizmos (emissive marker, range sphere, ground ring), viewport picking + click-to-focus, numeric property editing, enable/disable + isolation, day/night scenario presets, snapshots reviewing lights + assets + animation together.
- **Status/evidence:** existing contracts inventoried and reused: light zones (at/radius/intensity, gizmo markerSize clamps), named lighting scenarios (sun + zone sets), the game's own light model in the preview (propagate_light/light_survey/LIGHT_MAX 15/DARK_THRESHOLD 7), structure light channels in the viewport payload, scene timelines for multi-asset animated vignettes
- **Remaining:** the viewport interaction layer: picking a zone gizmo, click-to-focus camera, translate handles, range-sphere + ground-ring rendering decoupled from intensity, numeric edit panel, per-light enable/isolate, day/night preset buttons over the scenario rig


## NOT_IMPLEMENTED (37)

### alpha-blend-semantics
- **First seen:** pre-R5 spec (register G row)
- **Request:** Alpha semantics were measured and documented (ALPHA_AND_PER_FACE_UV_CONTRACT.md) but no blend mode was committed; a v2 proposal exists only; implementation intentionally unchanged.
- **Status/evidence:** R5C register section G: 'Alpha semantics: v1 measured and documented; no blend mode committed; v2 proposal only - Contract documented; implementation unchanged by design'. The per-face UV half of the contract was later resolved by R8 COMMIT 1.
- **Remaining:** Alpha blend-mode v2 remains a proposal; no round implements it.

### machine-placeholder-rigs
- **First seen:** R3 synthesis (register B7)
- **Request:** Machine model coverage has animated placeholders: 13 machine keys resolved to animated placeholder rigs; audit missing/placeholder assets and replace them with intended assets through the correct asset pipeline.
- **Status/evidence:** POST-R10 section 2: '13 documented placeholder rigs (engine fallback, no source by design)' = the UNSUPPORTED-source class in the parity gate; R11/R12 parity runs still report 258+13 / 263+13 boxmodels with the 13 placeholders unchanged.
- **Remaining:** The intended bespoke machine rigs were never authored; placeholders remain the documented fallback (asset-production task).

### perf-real-hardware-profiling
- **First seen:** pre-R5 spec (register C4)
- **Request:** Performance optimization must not reduce visual quality blindly: measure CPU/GPU frame times, main/render thread time, draw calls, visible chunks, triangles/vertices, mesh rebuilds, memory/allocation/GC, texture decode/upload and shader stalls, profiled on actual Intel and NVIDIA hardware (llvmpipe/Xvfb is not evidence of RTX 4050 performance).
- **Status/evidence:** R14: the native runbook is ready (scripts/r14/bench.sh native, 8 scenarios, preset pinning, [bench] REPORT + CSV output) - the sandbox's llvmpipe numbers (10 FPS cap) are directional only and are NOT GPU evidence
- **Remaining:** execute the runbook on the Ultra 9 185H / RTX 4050 at 1080p HIGH (and ULTRA separately), paste the [bench] blocks into the register

### perf-no-render-interpolation
- **First seen:** v5.6.3 engine stack / 120FPS report
- **Request:** No render interpolation between 20 TPS ticks: the render loop draws the CURRENT tick state every frame, so at >60 FPS motion visibly steps at 20 Hz; the fix is alpha lerp with prev* fields on entities/player/bones (the #1 listed task).
- **Status/evidence:** Engine stack CANON DELTA: 'there is no render interpolation (alpha) yet'; 120FPS report B1/backlog #1 (P0); the 1.0 delivery only audited camera/partial-tick ('interpolation is correct' for the camera); no round reports adding entity/bone alpha.
- **Remaining:** Implement alpha interpolation (prevX/Y/Z/yaw/pitch + prevRot on bones/rotors) with the specified HeadlessTest checks; P0 item untouched.

### perf-no-fps-cap-frame-pacer
- **First seen:** v5.6.3 engine stack / 120FPS report
- **Request:** vsync is a bool with no fps cap and no frame pacer: glfwSwapInterval(0/1) only; no 120/144/240 target, no adaptive-sync support, no CPU-side pacing, so frame time jitters on high-Hz panels.
- **Status/evidence:** 120FPS report B2/backlog #2 (P0): settings.json gains fpsLimit (60|120|144|240|0) and vsync OFF|ON|ADAPTIVE with a parkNanos+spin pacer; engine stack section 3.5: 'fpsLimit / adaptive sync do NOT exist yet (Phase-2 backlog)'; no later round reports implementing them.
- **Remaining:** Implement fpsLimit/vsync modes + FramePacer per the backlog.

### perf-upload-budget-fence-ring
- **First seen:** 120FPS report (P1 backlog #3/#4)
- **Request:** Worst-frame mesh/upload spikes: wrap mesh/material uploads in a 1.5 ms per-frame GPU upload budget (defer ready meshes to the next frame) and add a 1-frame GLsync fence ring so the CPU never runs more than one frame ahead.
- **Status/evidence:** 120FPS report backlog #3 (MAX_UPLOAD_NS budget) and #4 (fence ring) are listed as P1; no round report implements either.
- **Remaining:** Implement the upload budget and fence ring per the backlog.

### perf-persistent-mapped-buffers
- **First seen:** 120FPS report (B3/backlog #5)
- **Request:** 5x full glBufferData re-allocations per frame (entity, machine, particle, HUD-ish streams at Renderer lines ~2215/2716/3402/3505/3557): orphaning works, but persistent mapped buffers (GL45C.glBufferStorage + GL_MAP_PERSISTENT_BIT ring) would cut driver overhead.
- **Status/evidence:** 120FPS report B3/backlog #5 (P1); R9-R12 reports repeatedly confirm '13 floats x 4 bytes everywhere; modelFloatNeed untouched' but never report the buffer-strategy change.
- **Remaining:** Replace the 5 orphan sites with a persistent-mapped ring per the backlog.

### perf-mdi-terrain-draw-calls
- **First seen:** 120FPS report (B4/backlog #7)
- **Request:** ~27 draw-call sites, zero multi-draw: every chunk section is its own glDrawArrays (plus water, shadows, per-machine batches); at renderDistance 16 this is hundreds of draws - the CPU-side GL call count, not the GPU, is the first wall at 240 FPS. MDI terrain is the fix.
- **Status/evidence:** 120FPS report B4/backlog #7 (P2); no round reports MDI.
- **Remaining:** Implement MDI terrain + per-frame indirect command buffer per the backlog.

### perf-entity-instancing
- **First seen:** 120FPS report (backlog #8)
- **Request:** Entity instancing: repeated machines (same rig, many placements) re-append cuboids per entity; per-model-type instance buffers would batch them.
- **Status/evidence:** 120FPS report backlog #8 (P2); no round reports instancing; R9-R12 keep the CPU-transformed 13-float quad path by design.
- **Remaining:** Implement per-model-type instance buffers per the backlog.

### perf-zero-allocation-enforcement
- **First seen:** 120FPS report (B7/backlog #10)
- **Request:** GC remains from HUD string formatting and occasional String.format in hot paths (Main perf line, ProfilerOverlay); -Xmx3G with no G1 tuning flags; zero-allocation is NOT enforced or measured (a HeadlessTest ThreadMXBean regression check is specified).
- **Status/evidence:** 120FPS report B7/backlog #10 (P3); no round reports the allocation regression check or hot-path cleanup.
- **Remaining:** Add the zero-allocation regression check and remove hot-path allocations.

### perf-shader-cache-seeding
- **First seen:** 120FPS report (B8)
- **Request:** Shader cache is per-machine, not seeded: first boot on a new machine compiles all programs (~30 s on slow disks); ship a pre-seeded cache per driver-class or accept the one-time cost (documented behavior).
- **Status/evidence:** 120FPS report B8; no round reports seeding the cache; behavior remains documented-as-is.
- **Remaining:** Decide/ship a pre-seeded cache per driver class.

### perf-gi-fullscreen-remarch
- **First seen:** 120FPS report (B9)
- **Request:** The rt.comp GI pass re-marches the full screen when enabled (ULTRA): at 120+ FPS targets GI must be half-res plus temporally amortized (denoise exists; rate control needed).
- **Status/evidence:** 120FPS report B9; no round reports the half-res/amortized GI pass.
- **Remaining:** Implement half-res + temporally amortized GI per the backlog.

### perf-legacy-uniform-uploads
- **First seen:** 120FPS report (B6)
- **Request:** UBO + uniform uploads are centralized (binding 0 once per frame) but per-program legacy uniforms (uVP, uLightVP[3], etc.) are re-set per pass; minor - fold into GameplayStateUBO over time.
- **Status/evidence:** 120FPS report B6 ('minor, fold into GameplayStateUBO over time'); no round reports the fold-in.
- **Remaining:** Fold legacy per-program uniforms into the UBO over time.

### spawn-table-null-risk
- **First seen:** R5C
- **Request:** Adjacent risk recorded, deliberately not fixed in R5C: MobManager.java:813 adds SpawnTables.create('rusted_scuttler', ...) unguarded and create can return null - a different collection and different stack signature; separate narrow fix if ever confirmed.
- **Status/evidence:** R5C C6 'Still pending' note (deliberately not fixed in that round); no later round mentions it.
- **Remaining:** Guard the SpawnTables.create null return at MobManager:813 if confirmed.

### building-interiors-loot
- **First seen:** pre-R5 spec (register D3)
- **Request:** Building interiors and loot systems: separate workstream, not part of importer fixes.
- **Status/evidence:** Register D3 defers the workstream; no round claims interiors or loot systems work.
- **Remaining:** Entire workstream outstanding.

### sfx-vfx-runtime-integration
- **First seen:** R3 (register A6 SFX gap / D4)
- **Request:** SFX/VFX gameplay integration: define and verify runtime bank/recipe contracts before wiring consumers; separately, the game has no reader for the exported SFX bank ZIP (sfx.json and WAV files) - parsing an event cue name alone does not make sound playback work.
- **Status/evidence:** Register A6/D4 record the gap; R9 D15 and section 9 keep fx objects consumer-less; no round implements an SFX bank reader or runtime recipe contracts.
- **Remaining:** Define the deployment/runtime registry contract and implement the SFX bank reader + fx consumers.

### fx-objects-no-runtime-consumer
- **First seen:** R9 (D15)
- **Request:** fx objects (24 boxmodel files) are read by the exporter but ignored by the runtime - studio-side VFX bindings with no in-game effect.
- **Status/evidence:** R9 section 9: 'fx objects (24 files) still have no runtime consumer (studio-side VFX bindings)'; unchanged in POST-R10, R11 and R12.
- **Remaining:** Wire fx recipes to runtime VFX (depends on the SFX/VFX contract entry sfx-vfx-runtime-integration).

### unsupported-animation-keys
- **First seen:** R3/R9 (register A6, R9 D11)
- **Request:** Animation keys scale/ease/visible/color are silently dropped by the runtime (104/102/10/25 shipped keys): rigs do not squash/stretch or ease; implementing bone scale changes the float[6] pose contract across MobRenderer/BossSubPart; broader animation work is a deferred later phase.
- **Status/evidence:** R9 section 9.1: 'counted and reported at load, but rigs still do not squash/stretch or ease... deliberately not attempted this round'; R10 section 10.5 and POST-R10 item 10 unchanged; R12 makes no change.
- **Remaining:** Implement scale/ease/visible/color key support (pose-contract change) or record a permanent unsupported-by-design decision; the broader animation phase remains deferred.

### studio-ui-ux-audit
- **First seen:** pre-R5 spec (register E)
- **Request:** Studio/DesignBridge workflow and UI areas require a real audit: CAD/Build workflow, AUTO/AI round trip, SCENE/WORLD surfaces, settings at global/project/folder/asset/session scopes, asset library windows, prompt/role tools, window tabs/floating windows, animation timeline, import/export/history/undo; every visible control needs one owner, a working handler, correct scope and visible feedback; avoid duplicate panels/workflows; preserve local-first architecture, strata.plan.v2/report.v2 compatibility and multi-round sessions; stylesheet changes must run tools/patch_tailwind_fallback.py --check.
- **Status/evidence:** Register E lists the audit areas as requiring inspection ('not all confirmed defects'); no round reports performing this Studio UI/UX audit (R11 fixed specific studio flora pipeline functions only).
- **Remaining:** The full Studio UI/UX audit has never been reported.

### structure-light-channel-not-applied
- **First seen:** R10
- **Request:** The structure authored light channel (1359 cells) is extracted and reported but not applied to the live light engine: blockLight seeds from block ids only, and per-position seeds need a chunk-data + save-format change (deliberately out of scope).
- **Status/evidence:** R10 section 10.1: 'deliberately out of scope - the parity INFO keeps the gap visible every run'; POST-R10 'What genuinely remains unfinished' item 5 unchanged ('printed by the parity gate every run').
- **Remaining:** Apply per-cell authored light in the live light engine (requires the chunk-data + save-format change; no round has attempted it).

### third-person-static-pose
- **First seen:** R10
- **Request:** Third-person body v1 is a static pose: limb swing requires an armor-to-body bone contract (armor rigs have their own bone names); documented as the next step.
- **Status/evidence:** R10 section 10.2: 'Third-person body v1 is a static pose... documented, next step'; POST-R10 'What genuinely remains unfinished' item 6 unchanged.
- **Remaining:** Design the armor-to-body bone contract and add limb swing/animation to the third-person body.

### elite-bosses-fallback-rigs
- **First seen:** pre-R7 spec feedback (boss roster) / R12 manifest 2.1
- **Request:** 2 elite bosses have no bespoke rig (documented 'never block on art' placeholders): bathysphere_warden rides the pressure_crab -> slag_hound fallback at 1.25 scale and twin_relay_wardens rides gloom_lurker_299f at 1.25 scale.
- **Status/evidence:** R12 section 2: 'The two unwired elites... remain the manifest's documented missing-bespoke-rig entries - the known-planned-assets list, not silently claimed as done.' (1.0 Phase 6 gave them EliteMob stats: Bathysphere Warden 450 HP @1.25x; Twin Relay Wardens a linked pair 2x380 HP with the 10-s survivor enrage; furnace_foreman_k9 DOES ship its bespoke foundry_furnace_lord rig - not missing.)
- **Remaining:** Author bespoke rigs for bathysphere_warden and twin_relay_wardens (known-planned assets).

### armor-copy-stale-files
- **First seen:** R12 (manifest 2.2/2.6)
- **Request:** 9 stale armor_*_copy files duplicate shipped pieces and are referenced by nothing (three of them are also in the broken list).
- **Status/evidence:** R12 section 5: 'the three armor _copy stale files (still flagged broken/hidden)'; manifest 2.6 lists all 9 as stale/duplicate junk nothing references; no cleanup performed.
- **Remaining:** Remove or repurpose the 9 stale _copy files (3 still flagged broken/hidden).

### junk-legacy-duplicate-models
- **First seen:** R12 (manifest 2.2/2.6)
- **Request:** Junk/legacy duplicates: untitled_model_be07 and hydro_turbine_hydro_turbine duplicate hydro_turbine; untitled_model_2ce3 duplicates iron_colossus; untitled_model_69b4 duplicates waterwheel_generator; untitled_model_4769 and thermal_smelter_f09a are unreferenced - nothing references them, their live twins are.
- **Status/evidence:** R12 manifest 2.6 records them as 'Stale/duplicate junk... nothing references them; their live twins are' - listed for the record, no removal performed.
- **Remaining:** A cleanup pass to delete the junk-named unreferenced models was never done.

### untitled-texture-pair-duplicate
- **First seen:** R12 (manifest 2.2 / texture report 6)
- **Request:** untitled_7d59.png == untitled_model_7d59.png (pixel-identical); blocks 144/145 both bind variants of the junk-named art.
- **Status/evidence:** R12 texture report section 6: 'Renaming/retiring shipped block art would change block identities mid-stream; recorded as legacy naming debt... left for a content-naming round.'
- **Remaining:** Legacy naming debt left for a content-naming round.

### deferred-mob-catalog-entries
- **First seen:** 1.0 delivery (Phase 4)
- **Request:** Deferred release gates: critter_45a1, slag_lobber, cinder_scavenger and crusher_juggernaut shipped catalog-only until the bible assets land (models exist, no entity wiring); crusher_juggernaut's classification is unknown.
- **Status/evidence:** 1.0 section 4: 'Deferred (catalog-only until the bible assets land)'; R12 manifest: crusher_juggernaut 'NO entity - unknown classification'.
- **Remaining:** Wire the four deferred mobs (or rule on their classification).

### guide-content-spec-missing
- **First seen:** pre-R7 spec feedback (C-18/M-5)
- **Request:** Spec feedback M-5: the spec itself never defines what the guide SHOULD contain (no wireframe for a Guide/Journal/Codex screen exists in either UI doc); the intended guide content list (topics, images, interactivity) is not written anywhere.
- **Status/evidence:** Spec feedback M-5: 'I need the intended guide content list (topics, images, interactivity) - it is not written anywhere.' 1.0 revamped the guide UI (two-column, icons, 14 topics) but no round writes the content specification.
- **Remaining:** Write the intended guide content list (topics, images, interactivity) so future guide work has a target.

### msaa-missing
- **First seen:** 1.0 delivery (known limits)
- **Request:** MSAA does not exist (AA is TAA + RCAS sharpen); the scene FBO would need a multisample variant - documented for a future pass.
- **Status/evidence:** 1.0 section 6: 'documented for a future pass'; no later round implements MSAA.
- **Remaining:** Multisample scene-FBO variant if MSAA is wanted.

### item-catalog-missing
- **First seen:** pre-R7 spec feedback (M-1)
- **Request:** The spec's machines reference ~40 intermediate items (raw_titanium, voidsteel_nodule, aetherium_ore, silicon_quartz, cryo_coolant, heavy_water_cell, static_lichen_dust, ferro_filings, vitrified_slag_shard, copper_core_fiber, logic_circuit_board, industrial_motor, battery_cell, archive_tablet_s1..s4...); the game's items.json has 31 items total and only one generic archive_tablet. The full item catalog with icons/recipes does not exist anywhere; the spec's own offer to generate the complete machines.json / npcs.json / mob JSONs verbatim never happened.
- **Status/evidence:** Spec feedback M-1: 'The full item catalog with icons/recipes does not exist anywhere'; no round report generates it (blocked on the C-6 machine ruling).
- **Remaining:** Generate the complete item/recipe catalog.

### npc-advanced-ui
- **First seen:** pre-R7 spec feedback (M-3)
- **Request:** NPC state machines in the spec reference UI that doesn't exist: dialogue UI, hologram lessons, Resonance Compass pinning, shift-report barks; no dialogue/quest UI spec was ever given beyond one machine-screen JSON example.
- **Status/evidence:** Spec feedback M-3; 1.0 implemented radio dialogue + name tags only; no round builds the dialogue/quest UI, hologram lessons or compass pinning.
- **Remaining:** Dialogue/quest UI, hologram lessons, compass pinning and barks all outstanding (also needs a UI spec).

### sector-camp-mapping
- **First seen:** pre-R7 spec feedback (C-11)
- **Request:** 'Troops': the spec's sector camps are named corrupted_relay_outpost, smelter_garrison, ruined_gloom_vault, siphon_node, prism_bastion; the game's sectors are 14 differently-named tactical sectors with raider camps - no mapping between the two naming systems exists.
- **Status/evidence:** Spec feedback C-11: 'No mapping between the two naming systems exists'; R7B documents the 14 shipped sectors (S1_VALLEY_DAM etc.); no round builds the mapping.
- **Remaining:** Camp naming/mapping ruling + wiring outstanding.

### gi-shadow-acceptance-visuals
- **First seen:** pre-R7 spec feedback (M-4)
- **Request:** The 3D GI / dynamic shadow / sun-coupled shadow pipeline (Stage O-1..O-3, mesh shaders, LOD rings) has no acceptance visuals - no reference screenshots or target images were ever provided; 'make it look next-gen' is not implementable without pinned targets.
- **Status/evidence:** Spec feedback M-4; the engine ships CSM (3 cascades) + optional voxel-GI (rt.comp, preset-gated) + GTAO; no round provides acceptance visuals or implements the O-stages.
- **Remaining:** Pinned target screenshots/reference needed before any O-1..O-3 upgrade.

### structures-props-cards-missing
- **First seen:** pre-R7 spec feedback (M-6)
- **Request:** The spec repeatedly references 'Structures and Props.md' (T1-T4 structure & prop cards) as an existing document; it was never uploaded. The 24 unused camp/interior props (bunks, canteen, shift boards, tram car...) are exactly what those cards would place - without them, placement rules are guesses.
- **Status/evidence:** Spec feedback M-6 'It was never uploaded'; 1.0 Phase 5 stamped all 23 shipped-but-never-placed narrative props at hub + 4 macro-site anchors via PropPlacer - the camp/interior prop placement per the T1-T4 cards remains ungoverned.
- **Remaining:** Obtain/write the T1-T4 prop cards and place the 24 camp/interior props accordingly.

### save-migration-spec-missing
- **First seen:** pre-R7 spec feedback (M-7)
- **Request:** Save-format compatibility for every breaking change above (block ID remap, machine replacement, boss stat replacement) has no migration spec; the SQLite v5 schema has no versioned-migration contract written down.
- **Status/evidence:** Spec feedback M-7; no round writes a migration contract - R9-R12 preserve save byte-compatibility instead (user saves hash-guarded) and defer breaking changes; R10's light-channel application explicitly waits on 'a chunk-data + save-format change'.
- **Remaining:** Versioned save-migration contract outstanding (blocks the machine ID migration and the structure light channel).

### perflog-shutdown-race
- **First seen:** R11
- **Request:** One pre-existing cosmetic issue observed at exit: the perflog shutdown thread can race a ConcurrentModificationException AFTER the verdict is printed and the process has already decided its exit code - not an R11 change, noted for completeness.
- **Status/evidence:** R11 section 6 notes it 'for completeness'; no round reports fixing it.
- **Remaining:** Guard the perflog shutdown iteration (cosmetic; occurs after the exit code is decided).

### r13-elite-bosses-bespoke-rigs
- **First seen:** R12 (disclosed), R13 (re-confirmed)
- **Request:** Build bespoke models for Bathysphere Warden and Twin Relay Wardens; they must not inherit another boss's appearance.
- **Status/evidence:** R12 report section 2: the two elites remain the manifest's documented missing-bespoke-rig entries (fallback rigs), NOT claimed done
- **Remaining:** author the two rigs through the R12 model grammar (scripts/round12/assets/boxmodels toolchain), re-point bosses.json entity keys, add GLGate bossdoc expectations, VLM-verify the silhouettes at gameplay distance

### r14b-tree-organic-prototypes
- **First seen:** R14B
- **Request:** FIRST VALIDATION SET: three genuinely different production-quality tree prototypes (roots -> tapered trunk -> primary -> secondary branches -> volumetric canopy at 3+ cluster scales, per-species character, deterministic variation) in the real authoring grammar, DesignBridge vs in-game compared before mass authoring.
- **Status/evidence:** placement corruption fixed first (the prerequisite - 68% of trees never stamped, so no prototype comparison was meaningful); the placement + probe + capture tooling now exists to judge prototypes honestly
- **Remaining:** THE EXPLICIT CONTINUATION TASK: author tree_sluice_cedar_m, tree_spire_cypress_m, tree_cinder_banyan_m upgrades through structurebridge (reauthor path) with the organic hierarchy (root flare at the contact band, tapered trunk cells, stepped primary/secondary branch arms, 3+ canopy cluster scales with authored openings), keep strata.placement.v1 anchors + contact bands intact, rebuild, probe (60/60 grounding must hold), capture far/mid/near, and compare DesignBridge preview vs in-game before authoring the remaining sizes


## BLOCKED (10)

### fixture-b-official-parity-verification
- **First seen:** R4/R5 (register A1)
- **Request:** Exact official Fixture B has not yet been tested in the game. The game sandbox runtime tests used B-prime (B'), not official B. Required: produce one portable archive from the DesignBridge transfer folder, transfer it into the game environment, verify every member against manifest.sha256, run the real game loader read-only and compare numerically against fixture_b_reference_dump.json. No B' substitution.
- **Status/evidence:** R7B section 4: BLOCKED BY MISSING FILE - no Round 7A fixture package has been supplied (checked upload/); R5B stopped at the official Fixture B archive gate. R7B instead SHA-cross-checked every audited runtime file against the 2026-12-05 export heads (PNGs byte-identical to batch 83, boxmodels byte- or semantically-identical to batch 247, structures byte-identical).
- **Remaining:** Transfer the official archive, verify member hashes, run the real loader read-only and produce the official-B golden comparison (still not done in any round).

### legacy-boss-canon-conflict
- **First seen:** pre-R7 spec feedback (C-2/C-3)
- **Request:** Are legacy husk_king, valkor and iron_colossus (as separate mini-bosses) still canon, or should they be deleted in favor of the 4 anchors + 3 elites? Right now VALKOR exists as two different bosses; husk_king is hand-coded shapes (drawHuskKing) with no model; kiln_warden is a spec base mob but a game boss (90 HP).
- **Status/evidence:** R14 Track F D5: canon cast = 4 anchors + kiln_warden (260 HP in bosses.json) + 3 elites; legacy husk_king/valkor/iron_colossus become DEPRECATED spawn kinds (kept for save compat, removed from catalogs in a content pass)
- **Remaining:** the catalog/quest-text content pass once the ruling is approved

### boss-size-ruling
- **First seen:** pre-R7 spec feedback (C-4)
- **Request:** You previously said the bosses are too big and must shrink - but the spec explicitly sizes Valkor at 14 m / 160x224x128 vox and Ophir at ~24 m; what size do you actually want? Spec size and much-smaller cannot both be true unless the current implementation overshoots even the spec (the worldScale factors are in code).
- **Status/evidence:** R14 Track F D4: size follows the SPEC vox numbers (Valkor 14 m, Ophir ~24 m); the 'too big' feedback referred to the pre-R12 orbit/anchor overshoot (fixed in R12); any further change needs an approved per-boss target table
- **Remaining:** an approved numeric target table if any further size change is wanted

### machine-set-id-mismatch
- **First seen:** pre-R7 spec feedback (C-6)
- **Request:** The spec locks 16 machines to block IDs 193-208; the game has 16 machines - but a DIFFERENT 16, on different IDs (mag_rail_plate on 193, buried_conduit on 194, grid_lamp on 195...), and spec field blocks are displaced everywhere (cooled_ingot should be 176, game 184; coolant_pipe 177 vs 185; vent_basalt 183 vs 179; mirror_panel 185 vs 190; mag_rail_plate 188 vs 193). Ruling needed: migrate to the spec set/IDs (breaking change, needs a save-migration pass) or re-bless the game's set as canon. The game's set is playable but missing the entire Refine pillar doubling logic, MNA voltage tiers (24V/480V/10kV), Mk.I-IV in-place upgrades, 3 hardware module slots, thermal/brownout behavior and the Night-Debt-accurate power model.
- **Status/evidence:** R14 Track F D1 (docs/STRATA_CANON_DECISIONS_R14.md): shipped block allocation re-blessed as the save-locked canon (spec 193-208 table predates the shipped set); renumbering rewrites every stored world - BLOCKED until the canon owner approves; Annex A spec-table swap is mechanical on approval
- **Remaining:** canon-owner approval; then amend the spec table from BlockRegistry's boot emission

### hydro-machine-triplication
- **First seen:** pre-R7 spec feedback (C-7)
- **Request:** Three hydro machines coexist (hydro_turbine, waterwheel_gen, waterwheel_generator); the spec has one. Which survive?
- **Status/evidence:** R14 Track F D6: mach_waterwheel_gen is the pillar machine (manifest parity); waterwheel_gen deprecated via recipe alias only after the recipe-reference trace completes (Track G no-destructive-cleanup rule)
- **Remaining:** recipe-reference trace; then the deprecation alias

### mob-roster-spawn-tables
- **First seen:** pre-R7 spec feedback (C-8)
- **Request:** Six legacy mobs (husk, grazzer, cinder, stalker, gloom_stalker, feral_automaton) + critter_45a1 fill the spawn tables but appear in no spec - the direct cause of 'the mobs for that region aren't there'; S3 spawns GLOOM_LURKER (wrong region per spec) and S4 spawns GLOOM_STALKER (legacy). Delete, or bless as canon fauna?
- **Status/evidence:** R14 Track F D7: shipped roster blessed as canon fauna except the two region violations (S3 spawns spec fauna, S4 keeps gloom_stalker only if named); deletion is OFF the table (live rendered named content)
- **Remaining:** confirmation of the S3/S4 spec rows, then the spawn-table fix

### surface-nets-structural-pass
- **First seen:** pre-R7 spec feedback (C-13)
- **Request:** The floating-wood / gaps-under-trees bugs are the exact failure mode the T-Plan predicts (mesh, physics, raycast and mob collision disagreeing on the surface); the fix is the T-Plan's interval meshing + shared-Form-12 AABB as one structural pass (touching Mesher, Physics, Raycast, Mob, WorldGen and the save format's shapeData), not more per-patch band-aids - needs the user's OK.
- **Status/evidence:** R14 Track F D11: the structural-pass mesh rework and any precision change are BLOCKED with the fractional ruling - they would break the save-locked 1/8 grid
- **Remaining:** canon-owner approval of the fractional ruling first

### night-debt-formula-conflict
- **First seen:** pre-R7 spec feedback (C-15)
- **Request:** Two different Night Debt physics: spec says Night Debt = sum(W_delivered) / 1000 kW (great_sluice_dam full output) x philosophyMult, with tide warnings at 0.5/1.0/2.0/4.0; the game (night_debt.json) uses referenceWattage = 1140 W (substation 60 + dam turbine 720 + 4 floodlights x 90), tiers at 1.0/2.0/3.5/5.5, philosophy multipliers matching (0.6/1.5). Ruling needed before wiring the tide warning system (the whole 'wildlife flees 10 s pre-tide' feature keys off it).
- **Status/evidence:** R14 Track F D9: the GAME's 1140 W / tiers 1.0/2.0/3.5/5.5 are canon (live system, v5.2-blessed tunables); the spec's 1000 kW scale superseded; tide pre-warnings as tier FRACTIONS blocked until approved
- **Remaining:** approval, then the wildlife-flee pre-warning wiring

### light-law-torch-brightness
- **First seen:** pre-R7 spec feedback (C-16)
- **Request:** Light Law: the spec says player-craftable fire torches must clamp at light <= 7 (only GRID light reaches 12-15 and burns Gloomed); the user also reported 'light blocks too dark' - the same rule biting: unpowered light is intentionally weak. Brighter early-game light is a spec change (e.g. fire light <= 9), not a bug fix - say the number.
- **Status/evidence:** R14 Track F D10: the Law stands as designed (fire <= 7, grid 12-15, BURN at 12); the reported darkness is intentional tension; the sanctioned relief knob is a NEW grid-tethered lamp, never raising the fire clamp
- **Remaining:** approval; then field_tether_stake aura authoring if playtest still demands relief

### weapon-system-scope-conflict
- **First seen:** pre-R7 spec feedback (C-22)
- **Request:** Weapon system scope conflict (blocking): the spec's 1.0 scope is a 3-slot modular weapon kit - 1 Head (Cutter Blade 450 ms 2.2 m / Arc Pike 550 ms 3.2 m 25% Arc / Breaker Maul) + 1 Capacitor (Thermal/Arc/Lumen) + 1 Boss Relic, upgraded Mk I->III on the arc_calibration_lathe, with the 10-weapon 4-socket system explicitly post-1.0. The game ships all 10 weapons with a Mk1->Mk4 A/B-branch ladder (Mk2 +0.15, Mk3 +0.30, Mk4 +0.50). These two systems are incompatible - which one is 1.0?
- **Status/evidence:** R14 Track F D3: 1.0 = the shipped 10-weapon Mk ladder (weapons.json itself marks the socket/branch entries post1.0); WeaponLoadout stays frozen data - socket mutation UI + head/capacitor/relic recipes BLOCKED until the ruling is approved
- **Remaining:** canon-owner approval of the 3-slot modular kit as the post-1.0 successor


## INTENTIONALLY_DESIGNED (16)

### region-texture-sameness
- **First seen:** R7B
- **Request:** Regions look identical when they should differ: in the user's explored area (all five S1 sectors) every surface shares one texture chain; cross-strata sameness was also suspected.
- **Status/evidence:** R7B section 2.3: S1 identity 'CONFIRMED as shipped intent - identity by design, no per-sector surface palettes exist' (region_flora.json carries density-only overrides); cross-strata sameness 'CONTRADICTED as a texture-assignment bug' (pixel mean-abs-diff 29.0-136.7/255 between strata; in-game frames differ). The genuine S3/S4 assignment defects were separate entries (fixed R12/R8).
- **Remaining:** If within-stratum sector variety is wanted, worldgen needs per-sector surface palettes (a design change, not a bug fix).

### save-corrupts-trees-refuted
- **First seen:** R7B
- **Request:** Suspicion that save/load corrupts trees.
- **Status/evidence:** R7B section 2.1: 'Save/load corrupts trees? CONTRADICTED - gen-vs-save cell comparison: 544 identical cells, 0 block ids changed' (26 gen-only canopy-top cells; 6,500 save-only legacy vine voxels explained as v5.8-era groundcover). No defect found.

### texture-resize-sampler-refuted
- **First seen:** R7B
- **Request:** Suspected causes of the weapon visual defects: texture resize degradation and a weapon-specific sampler.
- **Status/evidence:** R7B finding 11: 'CONTRADICTED (resize dormant - the 16x16->16x16 resample branch is dormant for this content... latent risk for future hi-res art; sampler shared and sane: MIN LINEAR_MIPMAP_LINEAR, MAG NEAREST, WRAP REPEAT, aniso <= 8)'.
- **Remaining:** Latent risk only: future hi-res art would exercise the dormant NEAREST resize branch.

### mk3-tier-accent-subtle
- **First seen:** R12
- **Request:** The mk3 frost-titanium tier accents are AUTHORED small (2-3 cubes, ~4-8 px at viewmodel scale): the tile resolves live (probe-proven) but tier identity reads subtly in the viewmodel; the icon layer carries the tier accent by the shipped mk-system design.
- **Status/evidence:** R12 COMMIT 3 'Honest limits, disclosed' paragraph - documented as the shipped mk-system design, with idle viewmodel emissive mild by design (0.55 shader boost ramping to 3.75 mid-swing).
- **Remaining:** Stronger in-hand tier identity would need accent re-authoring (art decision).

### valkor-rig-duplicate
- **First seen:** R12 (spec confusion C-2 pre-R7)
- **Request:** valkor_boss duplicates valkor (both exact files exist beside valkor_iron_colossus, so the MODEL_ALIASES fallback can never fire - the direct hit wins); spec feedback C-2 separately flags that VALKOR exists as two different boss entities.
- **Status/evidence:** R12 section 5: 'the valkor/valkor_boss legacy twin remain[s] duplicates by their own shipped convention (documented in the manifest)'.
- **Remaining:** De-duplication (or deletion of the legacy mini-boss per the C-2 canon ruling, still unrecorded) outstanding.

### block-art-studio-translation
- **First seen:** R12 (manifest 2.3)
- **Request:** brushed_brass (123) renders transformer_coil_face; mag_rail_plate (188) renders cast_iron_plate (HEX_PALETTE's titanium_silver anchor points here, so every #2f3338 cuboid in every kit/machine borrows the same cast-iron art); buried_conduit (189) renders cast_concrete_brut; grid_lamp (190) and charter_lamp (192) share warm_lantern_glass.
- **Status/evidence:** R12 texture report section 7: 'studio-mapped art... is the DESIGNED v5.9 studio->engine translation (asset_registry texture_aliases), not misassignment'; grid_lamp_off (191) alone carries the distinct loom_optic_socket dead-state art - consistent lamp-family design.
- **Remaining:** Distinct art for 123/188/189 would be an asset-registry + DesignBridge export change (design decision).

### reserved-mk4-content-unwired
- **First seen:** R12 (manifest 2.6)
- **Request:** 37 wpn_* mk2/mk3/mk4 rigs beyond the three canon head families are authored but intentionally unwired: weapons.json marks mk4 branches post1.0 and the mk system only wires canon heads in 1.0.
- **Status/evidence:** R12 manifest 2.6: 'Reserved upgrade content (authored, intentionally unwired)... Not defects; listed for the record.'
- **Remaining:** Wiring awaits the post-1.0/mk4 release decision.

### ctrl-space-ime-conflict
- **First seen:** 1.0 delivery (emergency bug list)
- **Request:** Ctrl+Space broken: the OS IME (ibus/fcitx) owns Ctrl+Space before GLFW can see it - undetectable from userspace on the game side.
- **Status/evidence:** 1.0 sections 2/6: detection widened to catch GNOME's ibus; the boot toast now states the working combo RIGHT-SHIFT+SPACE sprint-jumps plus how to free the hotkey (ibus-setup / fcitx5-configtool); 'the game cannot intercept it' - a documented workaround, not a game-side fix.
- **Remaining:** None possible game-side; documented workaround only.

### fractional-grid-1-16-vs-1-8
- **First seen:** pre-R7 spec feedback (C-12)
- **Request:** Stage T-Plan (v8.0 section 4) mandates Form 12 NATURAL_COLUMN fractional columns at 1/16-block steps, then DELETE SurfaceNets.java, DensityField, raycastSmooth and collidesSmooth; the game still contains SurfaceNets.java AND DensityField.java, and the user keeps describing fractional blocks as 1/8 block. Confirm 1/16.
- **Status/evidence:** R14 Track F D11 technical ruling (docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md): keep the shipped 1/8 terrain step (8-axis comparison vs 1/16: precision, memory, mesh complexity, collision stability, raycast, save format, worldgen determinism, performance); amend the spec; geometry parity regression guards the shared representation (collision top == BlockView surface top, 240 sampled columns)

### verification-gate-suite-authority
- **First seen:** pre-R7 spec feedback (C-14)
- **Request:** The v6.0 geomorphology spec's verification gates (HeadlessTest sT checks, GLBootTest seamGate) were never written; which gate suite is authoritative now - the handoff's 1088 checks or the spec's 608+Phase0+sT set? They are not the same list.
- **Status/evidence:** R14 Track F D12: the authoritative gate suite = the SHIPPED battery (HeadlessTest 1617 + GLGate modes incl. uiprod 38/0 + DesignBridge parity + round scripts); the spec's 608+Phase0+sT list is superseded; wanted checks must be ported in first

### spec-version-canon-conflicts
- **First seen:** pre-R7 spec feedback (C-20)
- **Request:** Version canon: the sync header says v7.0 Part 1 + v8.0 Part 2 are canon and everything older is archived - but the working repo also consults docs/STRATA_V5_2_CONTRACT.md (referenced by night_debt.json and campaign_milestones.json comments), the v6.0 geomorphology spec and a handoff doc describing a different feature set. At least 3 live sources of truth disagree (boss HP, machine set, night debt formula, NPC cast). Recommend one DECISIONS.md listing the winning rule per conflict.
- **Status/evidence:** R14 Track F D12: source-of-truth ladder ruled - (1) running game + shipped JSONs, (2) the R14 canon-decision document, (3) the v5.2 contract for its blessed tunables only, (4) v6/v7/v8 text specs as aspirational design

### flora-voxelizer-unbuilt
- **First seen:** POST-R10 (item 4) / R11 (sections 2, 9.2)
- **Request:** Flora mesh -> structure voxelizer deliberately unbuilt: voxelizing does NOT preserve the organic appearance (swept tubes and fbm lobes at 1-2 m scale become 5-10 ragged cubes) and bbox occupancy would replace real surface geometry; until a voxelizer exists, flora-track authored trees cannot enter the game as structure assets.
- **Status/evidence:** R11 section 2 selected the hybrid (large voxel trees stay structures; organic decoration rides meshes through the existing kit triangle contract) and section 9.2: 'deliberately unbuilt... EITHER it joins the carrier band as an organic species (tested path) OR a voxelizer becomes a scoped task - the choice is documented, not assumed.'
- **Remaining:** If a future tree is authored on the flora track, pick carrier-band inclusion or a scoped voxelizer task.

### analytic-anchor-height-tradeoff
- **First seen:** R9 (D16)
- **Request:** Placement anchors sample the ANALYTIC terrain height (exactHeightAt), not the voxelized surface - required for chunk-order-independent deterministic stamping of multi-chunk assets; the analytic/voxel deviation (detail noise, caves) is absorbed by the flora footing (extends authored cells <= 12 to real solids; measured 0 floating contacts in every scenario); the accepted trade-off is that a base can bury into the hillside on the uphill side.
- **Status/evidence:** R9 section 9.4: 'REQUIRED for chunk-order-independent deterministic stamping... measured 0 floaters in all scenarios... the accepted trade-off is that a base can bury into the hillside on the uphill side (R8 behaviour, unchanged).'
- **Remaining:** None - documented trade-off; revisit only if uphill burial is reported as a visual problem.

### spatial-overlay-not-gl
- **First seen:** R9
- **Request:** The requested spatial overlay was delivered as the text/JSON report + /spatial command + GenProvenance hover tags, not a new GL overlay (the sandbox has no GPU display; every render would be llvmpipe-diagnostic).
- **Status/evidence:** R9 section 9.6: 'the coordinate reports are exact where an overlay would be approximate'.
- **Remaining:** A GL overlay could be added on real GPU hardware if wanted.

### canon-delta-designs
- **First seen:** v5.6.3 engine stack (pre-R7)
- **Request:** Canon/spec documents describe an idealized engine this repo never implemented: 'UBO binding 0 = CameraUBO, binding 1 = SunLightUBO' (repo: one merged GameplayStateUBO at 0 + DynamicLightsUBO at 1); 'entity_lut.vert 36-byte BoxModelVertex' / strata.slotmap.v2 / in-shader 12-LUT (repo: 13-float CPU-transformed quads); YogaLayoutLoader + ui_uber.frag single-batch MSDF/SDF + UINavigationStack 5-layer model (repo: immediate-mode UI with FlexLayout/YogaBackend for menu text only). Do NOT renumber the UBOs or 'fix' working code to match the spec.
- **Status/evidence:** Engine stack CANON DELTA sections 3.1/3.3/4: written 'so you never fix working code to match a spec it never implemented'; R9-R12 preserved the 13-float vertex format and UBO bindings in every gate.
- **Remaining:** The target designs (entity LUT shader, UI 5-layer model) remain future options - explicitly not bugs.

### project-constraints-preservation
- **First seen:** R5C register section F (maintained through R12)
- **Request:** Project-wide constraints to preserve during all repairs: verify repo root/branch/commit and the working tree before editing; confirm external backups incl. engine assets and saves; no destructive cleanup/reset/restore without authorization; preserve the known-good graphics baseline; one reviewable reversible commit per independent fix; never combine importer/renderer/shader/GPU/water/terrain/asset changes in one patch; preserve the 13-float/52-byte vertex format, lighting, culling and graphics defaults; exact asset names, exact fixture bytes and SHA-256 manifests (no B-prime substitution); never silently discard unsupported fields; do not claim completion without the specified tests; keep DesignBridge exporter / MinecraftClone importer / format-contract responsibilities separate; model-track geometry is cuboids only; preserve the Round 4 fixes (6455e05, 18285f0), the Round 5C fix (38d6874) and DesignBridge revision c8b4eaa; never run the rm -rf blockforge example without authorization.
- **Status/evidence:** Standing constraints verified in every round: R8 section 0 (vertex format preserved, 3 separate reversible commits, backups taken, user save hashes unchanged); R9 section 0 (R4/R5C/R8 markers verified present); R10 section 9 (13 floats x 4 bytes everywhere; modelFloatNeed untouched); R12 section 6 (all prior systems preserved; a proposed change violating the locked r8c3 contract was reverted within the round).
- **Remaining:** None - standing process constraints, verified each round.


## REGRESSION (0)


## UNKNOWN (10)

### emissive-lens-dark
- **First seen:** R3 (register A8)
- **Request:** Emissive lens appears dark: a B-prime capture showed a dark emissive-looking lens, but the report could not distinguish a dropped emissive term from an inadequately controlled lighting setup; a controlled emissive probe (fixed lighting, known colour, pixel/attribute capture) was required before any shader change.
- **Status/evidence:** R5C register section G: 'Dark capture; controlled cause-isolation probe not yet completed'. No later round reports the probe or a fix for this specific lens (R12 fixed boss emissive signature parts, a different asset set).
- **Remaining:** Run the controlled emissive probe and either fix a dropped emissive term or close as a lighting-setup artifact; never reported done.

### prop-placement-canopy-anchor
- **First seen:** R3 synthesis (register B3)
- **Request:** Prop placement can anchor to a canopy instead of the terrain: PropPlacer.ensurePlaced can scan to the topmost non-air block and place a prop on a canopy rather than the terrain surface; must be tested and fixed separately from kit fractional sinking.
- **Status/evidence:** R5C register B3: 'Reported / reproduce'. 1.0 shipped PropPlacer for the 23 narrative props, but no round R8-R12 reports testing or fixing the canopy-anchor behavior.
- **Remaining:** Test PropPlacer.ensurePlaced against canopy-covered columns and fix independently; never reported.

### geometry-disappears-camera-edges
- **First seen:** pre-R5 spec (register B5)
- **Request:** Geometry disappears during camera movement or near screen edges; required diagnosis covers near/far distances, screen edges, bounds, culling, clipping, LOD, chunk visibility, winding and submitted vertex/index counts; do not disable all culling as a workaround.
- **Status/evidence:** R5C register B5: 'Reported / reproduce'; no round R7B-R12 reports reproducing, diagnosing or fixing this symptom.
- **Remaining:** The full camera-movement/screen-edge diagnosis was never performed; status remains unverified.

### studio-blender-preview-performance
- **First seen:** pre-R5 spec (register C1)
- **Request:** Blender / asset-preview performance is poor despite an RTX 4050: identify the exact application and operation, measure CPU/GPU frame times, renderer/API, resolution, viewport mode, GPU utilization and the actual selected adapter; do not assume NVIDIA is active.
- **Status/evidence:** R5C register C1: 'User-reported; GPU selection and bottleneck unverified'; no later round measures Studio/Blender preview performance.
- **Remaining:** The measurement/diagnosis was never done.

### studio-null-file-error
- **First seen:** pre-R5 spec (register C2)
- **Request:** File parameter null error / preview freeze: reported error 'cannot read file field because parameter 1 is null' (wording may need verification); capture the full traceback, reproduce with one known file, guard the invalid value at its source.
- **Status/evidence:** R5C register C2: 'User-reported; exact wording and origin require verification'; never followed up in any round report.
- **Remaining:** Reproduce, capture the traceback and guard the null path; never reported.

### glgate-lamp-stale-block-id
- **First seen:** R4 (register C5)
- **Request:** GLGate lamp phase uses a stale block-ID assumption: it labels block ID 104 as an always-lit lamp, but the registry maps 104 to packed_ice (no light), and the sample sits in a terrain/water-sensitive location; repair the test independently (use a verified light-emitting block, assert identity before measuring; do not change lighting code to satisfy the stale test).
- **Status/evidence:** R5C register section G: 'Test-harness defect confirmed; correction outstanding'. R10-R12 GLGate runs report light/lamp scenarios passing (R10 section 9: 'settings menu + lamp-light scenarios rendered... healthy'; POST-R10: 'light checks pass'), but no round documents the specific stale-ID repair.
- **Remaining:** Confirm the lamp phase was corrected per the register contract (verified light block + deterministic fixture); the correction itself is undocumented in any round.

### model-scale-outliers
- **First seen:** R12 (manifest 2.7)
- **Request:** 4 scale outliers reviewed: ophir_abyssal_leviathan at 24.0 m model space (canon 12 m form-1 plus tail sweep - verify against the SUMP CATHEDRAL arena rather than assume); wpn_anvil_clamp_mk1_copy (1.87 m), wpn_gyro_vane_mk1_copy (1.99 m) and wpn_prism_loom_mk1 (1.62 m) already normalised by the Post-R10 per-rig viewmodel audit.
- **Status/evidence:** R12 manifest 2.7: 'recorded, no action unless section 3 captures disagree'; the ophir-vs-arena size verification is not documented in R12's captures.
- **Remaining:** Verify ophir's 24 m model against the SUMP CATHEDRAL arena (open verification item).

### mob-flat-lut-look-confirm
- **First seen:** pre-R7 spec feedback (C-9)
- **Request:** Mob visuals: the spec gives each mob a 12-LUT flat palette; user instruction 'YOU SHOULDN'T HAVE ANY TEXTURES FOR THE MOBS'; the game renders mobs as pure flat color (v5.8). Confirm flat LUT-palette color per bone is the target look (no PNG textures ever on mobs/bosses) - needs user sign-off.
- **Status/evidence:** Spec feedback C-9 requests sign-off ('then I need your sign-off that the current flat-color pass is the right direction'); no round records it; R12's Law 4 (deliberate flat rendering) assumes the direction without a recorded ruling.
- **Remaining:** User sign-off on the flat-color mob look never recorded.

### structurebridge-six-root-flaws
- **First seen:** pre-R7 spec feedback (C-19)
- **Request:** 'Doesn't follow the scheme': the v8.0 spec itself audits structurebridge.py as having 6 root flaws (section 5.1: rotation-sorting bug flipping stairs/columns, door-carving floors, window spacing destroying piers...); the compiler bugs in the spec were never fixed in the repo's copy, so even correctly-authored structures would stamp wrong. Fixing structurebridge.py per 5.1 is a prerequisite to any buildings-follow-the-scheme work.
- **Status/evidence:** Spec feedback C-19; POST-R10 shipped the authoritative structurebridge.py (2026-12-04 revision) with a reauthor mode and re-authored all 32 structures (+placement only, cells byte-identical) - but no round reports fixing the six 5.1 flaws, and R7B found the shipped structures byte-identical to the 2026-12-05 DesignBridge exports (authored before any such fix).
- **Remaining:** Fix structurebridge.py per spec 5.1 (rotation sorting, door carving, window spacing) and re-stamp camps/buildings; the 24 interior props depend on it.

### r14b-seed4242-water-strata-fails
- **First seen:** R14B
- **Request:** DISCOVERED (pre-existing, not a regression): on seed 4242 HeadlessTest fails 5 checks - p8 water mass gain in a sealed box (3045 -> 3439), impermeable pressure escape, settled pool never sleeps (queue 279 > 64), sB non-trench ring below water (h=60.0), rift shear faults discontinuous (32.3 delta).
- **Status/evidence:** verified PRE-EXISTING by stashing the R14B changes (identical 5 fails at baseline); the default battery seed (1337) passes 1625/0, so the defect is seed-conditioned
- **Remaining:** bisect the seed-conditioned strata/water interaction: run the p8 + sB batteries across a seed sweep, then trace the mass-gain path (suspect: fractional-height cells interacting with the CA pressure rule on specific strata shapes)




## R15 STRATA COMBAT ENGINEERING PROGRAM (this round)

Full evidence in `blockforge/docs/ROUND15_COMBAT_IMPLEMENTATION_REPORT.md`; the rows below mirror the CSV/JSON.

| id | round | system | status | directive (abridged) |
|---|---|---|---|---|
| r15-action-state-machine | R15 | combat | fixed_verified | S1: an explicit player action state machine with entry conditions, costs, startup/active/recovery, cancel windows, inter... |
| r15-attack-definitions | R15 | combat | fixed_verified | S3: the authoritative data-driven attack system with unique ids, actors, windows, damage/element/statuses, reach, hitbox... |
| r15-weapon-movesets | R15 | combat | implemented_not_visually_verified | S4: attack state + combo handling for the shipped roster - Cutter responsive chains, Pike thrusts with tip collision, Ma... |
| r15-animation-runtime | R15 | animation | fixed_verified | S5: parse+validate events (9 canon types), event timing on CombatClock or a defined timeline, easing, scale/visibility/c... |
| r15-hit-reactions-sfx-vfx | R15 | combat | fixed_verified | S6: the reaction system (light flinch..death, 12 classes) with direction/strength/mass/region intensity; presentation hi... |
| r15-enemy-brain | R15 | combat | fixed_verified | S7: a data-driven enemy combat controller with explicit states (idle/patrol, detect, approach, position, telegraph, atta... |
| r15-danger-volumes | R15 | combat | fixed_verified | S9: the common danger-volume architecture (circles, cones, lines, sweeps, rings, sectors, tracking, projectiles, persist... |
| r15-boss-encounter-runtime | R15 | bosses | fixed_verified | S8: the framework for the four anchors + three elites + Kiln Warden with phases, attack selection by fight state, weakpo... |
| r15-boss-poise-conflict | R15 | bosses | open_conflict | DISCOVERED: the S8 directive text states Valkor 600 poise and Solis-Zero 800 poise; worldgen/bosses.json (the D2-canon f... |
| r15-progression-unlocks | R15 | progression | fixed_verified | S10: connect relics + campaign milestones to new capabilities; preserve the five canon relics; unlock infrastructure for... |
| r15-combat-battery-captures | R15 | testing | fixed_verified | S11+S12: deterministic tests for the twenty listed combat areas + a GLGate combat scenario with visible player, weapon, ... |

Statuses: fixed_verified = implemented + proven by the R15 battery (1759/0) and/or live GLGate captures. The boss-poise conflict (r15-boss-poise-conflict) is deliberately open: in-repo bosses.json canon (Valkor 160 / Solis-Zero 140) stays authoritative per the D2 ruling until the STRATA_COMBAT_DESIGN package owner rules; the directive's 600/800 text is preserved verbatim in the row. Gaps registered as continuation: the renderer decal pass, weapon trails on the tip sockets, secondary-motion consumption, root_motion live use, and the Ophir 2-2-1 lure verification (the canonical lure document is not in this repo - flagged, not guessed).
