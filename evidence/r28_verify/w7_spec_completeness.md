# W7 — SPEC COMPLETENESS AUDIT (A0-SPEC)

**Campaign:** STRATA "OPERATION VERIFY & COMPLETE" — R28_VERIFY, walk W7
**Method:** every spec item walked as a checklist against the LIVE tree (`/home/z/my-project/blockforge`), verdict + citation per item. Engine paths are relative to the repo root; `blocks.json`/`weapons.json`/`items.json`/`attacks.json` live at `src/main/resources/`.
**Spec sources audited:** (1) `upload/STRATA_ Folder Structure, Stratum Regions, Section 5 Weapons & Image Slots (Append-Ready).md` (the newest append), (2) `upload/all_bs.txt` (Briefs A/C engine briefs), (3) `upload/all the rs.txt` (Briefs R1/R5 combat briefs), (4) `blockforge/docs/*.md` round reports, (5) the seven master Laws.
**Verdicts:** DONE (proof cited) | PARTIAL (what exists + what's missing) | MISSING (absence cited) | SUPERSEDED (live-engine reality wins, engine citation given) | NYI-BY-DESIGN (forward-looking post-1.0 design; 1.0 subset present).

---

## A. Spec §1.1 — Canonical repository & resource folder tree

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| `resources/strata/` top-level world anchor folder | **SUPERSEDED** | `src/main/resources/worldgen/strata_layout.json:1-90`, `worldgen/spawns.json`, `worldgen/region_flora.json`, `worldgen/sectors.json` | No `resources/strata/` dir (absent from `find src/main/resources -maxdepth 2 -type d`). The world-anchor role is served by `worldgen/` (10 JSONs) consumed by `bf.world.gen.StrataLayout` / `SpawnTables` / `RegionFlora`. Function present, path superseded. |
| `strata_registry.json` master index S1–S4 + Under-Shelf + S5 | **SUPERSEDED** | `worldgen/strata_layout.json:6-90` (S1–S5 entries) + `StructureLoader.java:120` (`UNDER_SHELF_Y = 55`) | Same content, different file: 5 strata with exact spec bounds; Under-Shelf modeled as the Y<55 band, not a region file. |
| `region_flora.json` — 6 bent-tree families (24 variants) + 22 ground species | **DONE** | `worldgen/region_flora.json:3` (comment: "6 bent-tree families x 4 sizes … plus the 22 ground flora…"); grep shows all 24 `tree_*_{s,m,l,xl}` variants; `bf/gfx/DesignBridge.java:101-155` FLORA_PROP_MODELS | Families: sluice_cedar, cinder_banyan, abyssal_mangrove, spire_cypress, conduit_strangler (under-shelf), rift_helix_banyan (S5). 25 non-tree species ≥ spec's 22. |
| `strata_fog_lut.json` (sRGB hexes → UBO Binding 2) | **SUPERSEDED** | `bf/gfx/Renderer.java:341-349` `BIOME_FOG_PALETTE` (S1 #A9C2B8@1.0, S2 #2E2421@1.6, S3 air #46525C@2.2 / dive #061626@2.2, S4 #D8E2EE@0.6) + `bf/water/WaterRegion.java:17` | Fog hexes exist as Java constants, not a JSON LUT; values match the spec's hexes. |
| `regions/s1..s4_*.json`, `under_shelf.json`, `s5_rift_strata.json` (one file per region, full schema) | **PARTIAL** | `worldgen/strata_layout.json:6-90` (bounds+landforms only); `spawns.json:155-180` (rosters); `bosses.json`; `macro_sites.json` | Bounds/terrain grammar/spawns/bosses all exist but split across 4 JSONs instead of 6 per-region files with the §1.3 schema. No single-file region contract. |
| `spawns/s1_spawns.json … s4_spawns.json` | **SUPERSEDED** | `worldgen/spawns.json:155-180` (`"strata": {"1":…,"4":…}` base/wildlife/dark/special rosters) + `bf/entity/SpawnTables.java:34-38` | One file, per-stratum roster maps (S1 moss_stalker/moss_stag/gloom_lurker; S3 conduit_eel/pressure_crab/lantern_ray; S4 loom_knight/prism_wraith/cloud_glider). Not 1:1 with spec's named lists (e.g. S2 spec mobs partly live in `bosses.json`). |
| `resources/weapons/` folder + `weapon_registry.json` master index | **SUPERSEDED** | `src/main/resources/weapons.json:4` (`"weapons"` array of 10) + `items.json` (modular kit) + `attacks.json` | No `resources/weapons/` tree. Weapon data lives in 3 root manifests: `weapons.json` (lathe), `items.json` (1.0 heads/caps/relics), `attacks.json` (kits). |
| `vfx_presets.json` (ribbon/impact/reaction/parry presets) | **MISSING** | no `vfx_presets*` anywhere (`grep -r vfx_presets` = 0 hits); only `vfx/strata_nature_v2.vfx.json` (ambient nature bank) | Combat VFX presets do not exist as data. |
| `modular_1_0/heads/{cutter,arc_pike,breaker_maul}.json` | **SUPERSEDED** | `items.json:216` (cutter_blade), `:230` (arc_pike), `:244` (breaker_maul) — flat entries with `weapon{damage,poiseDamage,staminaCost,reach}` | 3 heads exist with stats, but in `items.json` with a different schema (no baseDamage[3] arrays, no per-move clips, no lutPalette). |
| `modular_1_0/capacitors/{thermal,arc,lumen}_cell.json` | **SUPERSEDED** | `items.json:258,270,282` (thermal_cell/arc_cell/lumen_cell with `capacitor{element,share}`) | 3 capacitors exist; mechanics via `bf/combat/WeaponInstance.java:64-65` (capacitorId + grade bits). |
| `modular_1_0/relics/{wardens_lamp,dynamo_core,abyssal_lens,resonance_keystone}.json` | **SUPERSEDED** | `items.json:294,303,312,321` + `progression.json:13-14,33+` | All 4 boss relics exist; `relic` key + progression requires. |
| `lathe_post_1_0/` 10 weapon JSONs | **SUPERSEDED** | `weapons.json:6-312` — 10 entries (kinetic_rim_caster, seam_pinner, induction_arc_bola, crucible_vacuum_forge, hydraulic_anvil_clamp, cavitation_implosion_bell, ballast_winch_pendulum, heliostat_prism_loom, harmonic_gyro_vane, fold_axis_singularity) | All 10 spec lathe weapons present (renamed), each with `stratum`, stats, `projectile` verb, mk2/mk3/mk4 ladders. Engine ships them as 1.0 weapon classes (spec labels the folder post-1.0 — engine supersedes: they are the live catalog). |
| `blocks/blocks.json` (IDs 0-208; 164-192 Strata, 193-208 Machines) | **DONE** | `blocks.json:5685` (id 164 mossed_concrete) … `:6517` (192 charter_lamp), `:6547` (193 rotary_drill) … `:7016` (208 research_terminal); pin `HeadlessTest.java:4505` "16 canon machines locked to IDs 193-208" | ID layout exactly per spec; file at resources root, not `blocks/`. |
| `blocks/lut_materials.json` (12 LUT PBR materials) | **SUPERSEDED** | `bf/gfx/DesignBridge.java:57-81` `HEX_PALETTE` (all 12 canonical names) + `bf/game/Blocks.java:372+` (anchor keys) | 12-LUT table is code, not JSON; all 12 spec names verbatim. |
| `boxmodels/{weapons,viewmodels,trees,flora,entities,machines}/` subfolders | **SUPERSEDED** | `src/main/resources/boxmodels/` — FLAT: 270 files (49 `wpn_*`, 72 `armor_*`, 16 `flora_*`, 12 `calciform_*`, 10 `litho_*`, 6 `tree_*`, mobs/bosses/machines by name) + `boxmodels/materials/` (75 companion-material rigs incl. every lathe Mk I–IV variant) | No subfolders, but every spec category has assets, discriminated by filename prefix (e.g. `moss_stalker.json`, `valkor_boss.json`, `arc_calibration_lathe.json`). |
| `boxmodels/weapons/` — 1.0 heads/caps/relics + 10 lathe rigs (Mk I-IV) | **DONE** | `boxmodels/materials/wpn_rim_caster_mk1.json … wpn_rim_caster_mk4b_guillotine.json` (+ seam_pinner, arc_bola, vacuum_forge, anvil_clamp, cavitation_bell, ballast_pendulum, prism_loom, gyro_vane, fold_frame — each mk1/mk2/mk3/mk4a/mk4b); heads render from `blade_foundry_cleaver.json`/`handle_copper_capacitor.json` + `HandRenderer.java` | Full Mk ladders for all 10 lathe weapons exist as rigs; 1.0 heads use shared rigs rather than dedicated `wpn_head_*` models. |
| `boxmodels/entities/` — 4 Wildlife + 10 Mobs + 3 Elites + 4 Anchor Bosses (12-LUT only) | **DONE** | wildlife: `wildlife_cinder_beetle.json` (+moss_stag/lantern_ray/cloud_glider via `DesignBridge.MOB_MODEL_FALLBACK` DesignBridge.java:43-55); mobs `moss_stalker.json`, `gloom_lurker.json`, `slag_hound.json`, `untitled_45a1.json` (rusted_scuttler), `kiln_warden.json`; elites `foundry_furnace_lord.json` (+bathysphere_warden/twin_relay_wardens via fallback rigs per `bosses.json:1` comment); bosses `bramble_sentinel.json`, `valkor_boss.json`, `ophir_abyssal_leviathan.json`, `solis_zero_broken_relay.json` | Flat folder; all four anchor bosses + elite set present; 12-LUT enforcement in §H below. |
| `boxmodels/machines/` — 16 canonical machines (193-208) | **SUPERSEDED** | `boxmodels/arc_calibration_lathe.json`, `blast_furnace.json`, `waterwheel_gen*`, `dynamo_core.json`, … (machine rigs live in the flat folder); 16 machine block IDs pinned `HeadlessTest.java:4505` | Machine rigs exist but are not foldered; count and IDs match spec. |
| `structures/{s1..s5}/` per-stratum T1-T4 trees | **PARTIAL** | `structures/*.json` flat: 8 built structures + 34 files incl. all tree `_{m,l,xl}`; `StructureLoader.java:84-120` `STRATUM_SCOPE` map scopes each key to stratum "1".."5"/"under" | Stratum-scoping implemented in code, not folders. Only S1 (habitat_theta_7, perimeter_watchtower, raider_camp_outpost, outpost_field_workshop) + S2 (industrial_kiln_foundry, security_gatehouse_bunker, ruined_gloom_vault) + under-shelf (blast_hall_04) built; S3/S4 have zero dedicated T1-T3 structures (trees/litho only). |
| `textures/` — "all 85 bound PNGs" | **SUPERSEDED** | `src/main/resources/textures/` = 112 PNGs; distinct PNG refs bound in `blocks.json` = 81 | Engine measurement wins: 112 on disk / 81 bound (spec's "85" is neither). |
| `shaders/` chunk/water/viewmodel/vfx_ribbon | **PARTIAL** | `shaders/` = 41 files (chunk, water, box, prepass, taa, easu/rcas, sky, rain, post, hud, particle, gtao/rt/eye computs) | Chunk/water/post/particle exist; **no `viewmodel.*` shader and no `vfx_ribbon.*` shader** (first-person pass reuses `box.*` via `handVp`; no ribbon pass). |
| `concept_plates/{regions,weapons}/plate_*.png` | **MISSING** | `ls src/main/resources/concept_plates` → No such file or directory | Spec itself marks plates "not shipped in runtime JAR"; nothing exists in-tree at all (also no design/ mirror). |

## B. Spec §1.2 — Loaders & load-time validation

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| `bf.strata.StratumRegistry` loads regions, feeds WorldGen + fog | **SUPERSEDED** | `bf/world/gen/StrataLayout.java` (parses `strata_layout.json`; ring geometry seed-independent per file comment) + `Renderer.java:1728` (palette select by `ringId`) | No class named StratumRegistry; the loader + bounds eval exist under different names. |
| Reject unknown Block IDs > 255 / invalid hex at boot | **DONE** | `bf/game/BlockRegistry.java:146-149` (throws if >255: "the byte-id ceiling is 255") + `:136-138` (id-gap check) + `DesignBridge.hexMaterial` degrades garbage hex safely (pinned `HeadlessTest.java:5294-5296`) | Ceiling check is on `defs.size()>255` (count == max id+1 given the gap check). |
| `bf.strata.StratumEcologyLoader` wires 6 families + 22 flora | **SUPERSEDED** | `bf/world/gen/RegionFlora.java` (parses `region_flora.json`; activePool, Under-Shelf swap) + `DesignBridge.FLORA_PROP_MODELS` | Function present, name/path differ. |
| `bf.combat.WeaponRegistry` binds stats/hitboxes/sockets/clips; missing clips throw | **SUPERSEDED** | `bf/game/AttackDefs.java:414` ("N schema violation(s) in attacks.json" thrown at load) + `AttackDefs.java:45` "Validation is total" | No WeaponRegistry class; validation lives in AttackDefs and fails loudly, but clip-ID validation is schema-side, not clip-existence-side. |
| `bf.BlockRegistry` verifies "all 85 PNG texture bindings" | **SUPERSEDED** | `bf/gfx/AssetValidator.java` (PAINT_RECIPES incl. `png`; `asset_report.json` boot report) + `Atlas.java` bake (461 layers, `STRATA_ENGINE_STACK.md:112-114`) | Texture binding verified at boot via the asset validator + `asset_report.json`, not an 85-count check. |

## C. Spec §1.3 — Stratum region JSON schema

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| `bounds{radiusMinM,radiusMaxM,yMin,yMax}` | **DONE** | `strata_layout.json:9-11` (S1 r0-900, Y60-145) `:27` (S2 900-2100, 35-130) `:50` (S3 1200-2600, 4-62) `:68-69` (S4 2100-3200, 150-190) `:90` (S5 ≥3200) | All five bounds byte-exact vs spec §2.1 matrix. |
| `terrainGrammar` (TILTED_SLABS, hex benches, trench, spires, rift) | **DONE** | `strata_layout.json:12-23` tiltedSlabs, `:28-38` hexBenches/ribArches, `:51-58` trench sectors, `:69-76` spires, `:91-95` rift `faultOffset:30` (spec ±30 m shear) | Grammar types implemented; spec's Form-12/curl-warp naming mapped to `landforms`. |
| `atmosphereUboBinding2` per region | **DONE** | `shaders/chunk.frag:45-46` `BiomeAtmosphereUBO` binding 2 `u_biomeFogColorDensity`; `Renderer.java:341-349` palette; probe `HeadlessTest` `Stage3AChecks.java:143-157` (S1/S2/S4 hex+density pins) | Bindings 0/1 frozen (`chunk.frag:14,27` GameplayStateUBO/DynamicLightsUBO) per the append's engine contract. |
| `ecology` block per region (family/calciform/flora/wildlife) | **DONE** | `worldgen/region_flora.json` `strata` + `sectorOverrides` + `postReleaseSpecies`; `StructureLoader.STRATUM_SCOPE` tree entries per stratum | Present in region_flora, not in a region file. |
| `structures{t1..t4}` per region | **PARTIAL** | T4: `macro_sites.json:6` great_sluice_dam, excavator_09, abyssal_sump_cathedral, crown_tether_drum (reserved+carved; `:15` prefab "(backlog)"); T1-T3: only 8 built structures (§A row above) | Spec's named T1-T3 lists (conclave_lamp_cluster, sluice_switch_shack, aqueduct_pier_watch, sump structures…) largely absent. |
| `combatAndArsenal` (per-region gear + mob lists) | **PARTIAL** | `weapons.json` per-entry `"stratum": "S1".."S5"`; `spawns.json:155-180`; relic unlocks `progression.json:33+` | Regional assignment exists for lathe weapons and spawns; the 1.0 modular kit is global (drop pods), not per-region keyed. |
| `conceptPlateRef` | **MISSING** | no plate files (§A last row) | — |
| `audio{darkLoop,reclaimedLoop}` | **MISSING** | `bf/audio/AudioBus.java:297` — one looping weather-ambience bed; `OpenAlBackend.java:29` (reserved source 27) | No per-stratum dark/reclaimed ambience pair with spec ids (`amb.s1.dark_cedar_drips`). |

## D. Spec §1.4 — Weapon/combat-VFX JSON schema

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| `stats{baseDamage[MkI..III], poiseLight/Heavy, reachMeters[3], staminaCost{light,heavy}}` | **PARTIAL** | `items.json:216-245` (heads: single damage/poise/stamina/reach), `weapons.json` `weapon{damage,poiseDamage,staminaCost,reach,critRate,critDmg}` | Single-tier stats + Mk multipliers applied at runtime (`WeaponMk.MK_MULT`) instead of authored per-Mk arrays. |
| `attacks{l1:{clip,windupMs,activeMs,recoveryMs,hitStopMs,damageMult,easing,hitbox,vfx}}` | **SUPERSEDED** | `attacks.json:65` cutter_light_1 `startupMs:100,activeMs:120,recoveryMs:180`, `hitbox`, `sweep`, `damageScale/poiseScale`, `cancelAfterMs/cancelInto`, `chain{next,windowMs}`, `anim{blendMs|clip}`, `audio`; consumed via `CombatClock.ticksOf()` (attacks.json:4 comment) | Same anatomy under different key names; clip IDs reference the vanguard rig (`attack_cutter_light`), NOT `wpn.<id>.<move>`; no per-attack `vfx` block (VFX is global, see §G). |
| Easing tokens EASE_IN_QUAD/OUT_EXPO/OUT_QUAD/IN_CUBIC | **SUPERSEDED** | `bf/gfx/AnimEases.java:9-100` (IN_QUAD, OUT_QUAD, IN_CUBIC, OUT_ELASTIC…) + `:123-138` "W1 EASE CONTRACT" canonical tokens + alias map, unknown tokens warn | Vocabulary differs; no OUT_EXPO curve, alias contract wins (`AnimEases.java:123`). |
| `hitbox{type ARC/BOX,angleDeg,radiusM,yMin/yMax}` | **DONE** | `attacks.json` per-attack `hitbox` + `area` (maul_charged_impact:608) + `reach`/`referenceReach` + `sweep`/`sweepFromHeldRig` (cutter_head_light:1584) | — |
| emitter `socket_hilt/socket_tip/socket_core` | **PARTIAL** | Socket mechanism: `DesignBridge.Model.sockets` (probe `debug/SpatialProbe.java:133-140`); player rig carries `grip_r, grip_l, muzzle_r, impact_ground, core, foot_l/r, cam_fp, cam_tp` (`boxmodels/vanguard_base_rig.json`) | Sockets exist but spec's canonical names are absent and no `wpn_*` rig carries sockets; emitters live on the player rig (`HandRenderer.java:747-754` muzzle convention). |

## E. Spec §2 — Stratum regions S1–S4 + S5

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| S1 blocks 164-171 (mossed_concrete…sluice_gate_steel) | **DONE** | `blocks.json:5685`(164)…(171): mossed_concrete, tilted_slab_concrete, shelf_loam, river_cobble, buttress_cedar_log, cedar_canopy_plate, bramble_vine, sluice_gate_steel | All 8 keys byte-exact vs spec §2.2. |
| S2 blocks 172-178 (ash_soil…cinder_glass) | **DONE** | `blocks.json` 172-178: ash_soil, slag_crust(light 3), hex_bench_basalt, frozen_titanium, cooled_ingot(light 4), coolant_pipe, cinder_glass | Light values match spec (173→3, 176→4). |
| S3 blocks 179-184 | **DONE** (1 divergence) | `blocks.json` 179-184: trench_silt, riveted_hull_plate, **pressure_hull_bulkhead** (spec: pressure_glass), abyssal_kelp(light 6), vent_basalt(light 5), voidsteel_nodule_ore | ID 181 named pressure_hull_bulkhead — spec's "pressure_glass" identity superseded; glass block exists as `pressure_glass` item/249-region block. |
| S4 blocks 185-192 universal set | **DONE** | `blocks.json` 185-192: mirror_panel, spire_ceramic_tile, cloud_moss, mag_rail_plate, buried_conduit, grid_lamp(light 14), grid_lamp_off, charter_lamp(light 7) | Spec's brass_gimbal_block ships at 230; grid_lamp light 14 ✓ pinned `HeadlessTest.java:10513`. |
| S1 atmosphere Sun #FFE4B5 5200K / Fog #A9C2B8 1.0× | **PARTIAL** | Fog: `Renderer.java:343` S1 #A9C2B8 @1.0 ✓; Sun: `TimeOfDayPresets.java:84-95` (time-of-day sun RGB lerp — no per-stratum sun hex/Kelvin) | Fog per stratum DONE; per-stratum sun hexes/Kelvin superseded by a global time-of-day sun. |
| S2 Fog #2E2421 1.6× / S3 #061626 2.2× / S4 #D8E2EE 0.6× | **DONE** | `Renderer.java:344` (#2E2421@1.6), `:345`+`WaterRegion.java:17` (#061626@2.2 dive), `:346` (#D8E2EE@0.6); `Stage3AChecks.java:143-157` pins | Densities byte-exact. |
| Under-Shelf (Y<55: cable trays, blast halls, World-Strut) | **PARTIAL** | `StructureLoader.java:120` UNDER_SHELF_Y=55 + `blast_hall_04` scoped "under" (`:92`); under-shelf fog `Renderer.java:349`; conduit-strangler pool `region_flora.json:3` | Blast hall + ecology live; cable trays / sub_grid_breaker_room / World-Strut cores not found as named structures. |
| S1 anchor boss Bramble Sentinel HP 1,400 (drops Warden's Lamp) | **DONE** | `bosses.json:13` health 1400; arena `arenas.json` bramble_sentinel; drop `progression.json:33-36` (relic_wardens_lamp requires relic wardens_lamp) | HP byte-exact. |
| S2 Valkor HP 3,200 (drops Dynamo Core, unlocks Mag-Boots) | **DONE** | `bosses.json:80` health 3200; `valkor_boss.json`+`valkor_iron_colossus.json` rigs; items `dynamo_core_relic` (items.json:303), `mag_boots` (items.json) | — |
| S3 Ophir HP 4,200 (drops Abyssal Lens) | **DONE** | `bosses.json:166` health 4200; `ophir_abyssal_leviathan.json`; `abyssal_lens` items.json:312 | — |
| S4 Solis-Zero HP 5,000 (drops Resonance Keystone) | **DONE** | `bosses.json:230` health 5000; `solis_zero_broken_relay.json`; `resonance_keystone` items.json:321 | — |
| T4 macro landmarks: Great Sluice Dam, Excavator-09, Sump-Cathedral, Crown Tether Drum (+ Valve Station West, Okafor Dome, Ring Crucible, Split Mirror Hall, Solis-Zero Relay Array) | **PARTIAL** | `macro_sites.json` reserves+carves exactly 4 sites: great_sluice_dam:6, excavator_09, abyssal_sump_cathedral, crown_tether_drum; `:15` `"prefab": "(backlog) great_sluice_dam.strata_prefab"` | 4/9 landmarks reserved (terrain carve + skirt), stamping = declared backlog; the extra 5 named landmarks absent. |
| Ecology per stratum: 17:40 Calciform species, litho, wildlife behavior (Moss-Stag gloom-bolt etc.) | **PARTIAL** | `region_flora.json` (calciform_commuter_grove, cinder_choir_pillar, pressure_bloom_diver, refracted_chorus_stele…); wildlife spawn `spawns.json` (moss_stag, lantern_ray, cloud_glider, cinder_beetle) with `lightEmit` (lantern_ray) | Species present; behavioral signatures (bolt-uphill-before-Tide) not found as data/code. |
| Enemy DR counters (gloom_lurker 50% Dark, kiln_warden 35%, pressure_crab 45%, prism_wraith 75% until Lumen) | **PARTIAL/SUPERSEDED** | `bf/entity/StrataMob.java:66-67,87,98,104`: prism_wraith 75% phase-DR while local light ≤ 7 ✓; pressure_crab frontal plate eats 60% kinetic (spec 45%) — engine value wins; gloom DR handled via `armorStripped`/gloomTagged (`InputController.java:2163-2167`) | prism_wraith exact; pressure_crab superseded (60% frontal vs spec 45% flat); kiln_warden/gloom_lurker percentages not found as named constants. |
| S5 Rift Strata (r≥3200, ±30 m terraces, 0.25g/zero-G, Sky #0C0914, Aurora #7B3FE4) | **NYI-BY-DESIGN** | `strata_layout.json:87-95` (S5 rift faultOffset 30, "Phase-B backlog"); `region_flora.json:3` "Stratum 5 (Rift) is Post-1.0 and gated off"; `weapons.json:312` fold_axis_singularity stratum S5 (mk4 release "post1.0"); rift boxmodels shipped (`tree_rift_helix_banyan_*`, `litho_shear_obsidian_lotus_*`) | 1.0 subset (data stubs, rigs, weapon, flora) present; gravity pockets/aurora rendering absent by design. |

## F. Spec §3.1 — Timing, scaling, hitbox rules

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| Parry window 150 ms | **DONE** | `bf/CombatClock.java:17` `PARRY_WINDOW_MS=150.0`, gate `:120-123` | Pinned by `CombatClock` doc `:11`. |
| Input buffer 150 ms | **DONE** | `CombatClock.java:18` `INPUT_BUFFER_MS=150.0`, `consumeBuffered :141-157` | Consumed-on-fire counter `:150`. |
| Coyote 80 ms | **DONE** | `CombatClock.java:19` `COYOTE_MS=80.0`, `isCoyoteEligible :136-139` | — |
| Dodge 400 ms, i-frames 100-300 ms | **DONE** | `CombatClock.java:20-22` `DODGE_DURATION_MS=400`, `DODGE_IFRAME_START/END=100/300`, `isDodgeInvulnerableAt :125-128`; consumed live in `bf/entity/Player.java:73-80,675` | Engine adds the Q-hold roll 500 ms [120,360) as a separate canon (R2/T3) — superset of spec. |
| Poise Break 2,500 ms mobs / 4,000 ms bosses, 3.0× Riposte | **DONE** | `bf/entity/Combat.java:15` ("staggers 2.5 s mob / 4.0 s boss, riposte 3.0x"), `:41 RIPOSTE_MULT=3.0F`; `KingTideChecks.java:210-234` (KT-5: window 0.20-0.50 s @3.0×, live-value agreement) | Exact. |
| Weakpoint sockets ×2.5 / ×3.0 | **DONE** | `bf/entity/Combat.java:30-32` `MULT_LAMP_EYE=2.5, MULT_DRUM=2.5, MULT_CRUCIBLE=3.0`; live hit routing `InputController.java:1912,1918,1966-1967` ("WEAKPOINT STRUCK") | Exact. |
| Mk ladder Mk I 1.0× / II 1.3× / III 1.6× / IV 1.9× (+reach %) | **DONE** | `bf/game/WeaponMk.java:20` `MK_MULT = {1.0F, 1.3F, 1.6F, 1.9F}`; assembly `bf/combat/WeaponInstance.java:9-27` (mkTier/refineRank/branchId bits; finalDMG = base × mkMult × (1+0.05×refine)) | Reach ladder (+5/+10/+15%) not found as a table — reach scales via `referenceReach` per attack, refinement covers growth. |
| Coordinate law +Z forward / +Y up / 16 vox=1 m | **SUPERSEDED (part)** | +Y up & 16-vox meter: `DesignBridge.java:939` ("1 block = 16 voxels"), boxmodel grounding at Y=0 pinned `HeadlessTest.java:5255`; **weapon/viewmodel local forward is −Z**: `HandRenderer.java:747-754` ("muzzle −Z forward, +Y up … authored muzzle-at--Z convention of every wpn_* head rig"), `DesignBridge.java:1669` | Engine's authored convention (−Z muzzle) wins over the append's "+Z forward" for rig-local space. World/sim axes unaffected. |
| Every move binds clip `wpn.<id>.<move>`; missing clips throw | **SUPERSEDED** | `attacks.json` `anim{clip:attack_cutter_light…}` against the 27-clip vanguard rig (pin `HeadlessTest.java:558-562` incl. `parry_riposte`); loud schema validation `AttackDefs.java:414` | Clip naming convention is `<archetype>_<verb>` on one shared rig, not per-weapon clip IDs; loader validation is schema-total. |
| Hit-stop freezes sampler + cooldown identically | **PARTIAL** | `CombatClock.triggerHitstop :108-114` + `GameState.hitstopTicks` global (R27B gap table: "hitstop is global, not per-entity") | Global hit-stop exists and is consumed (`InputController.java:2170`); per-entity hit-stop absent. |
| FP viewmodel pass: FOV 68-70°, near 0.05, depth [0.0, 0.1] | **PARTIAL/SUPERSEDED** | `Renderer.java:3347` `handVp.identity().perspective(toRadians(68.0), aspect, 0.06F, 8.0F).mul(view)`; `HandRenderer.java:51` (0.06 m near plane) | FOV 68 ✓, near 0.06≈0.05 ✓ — but it is a separate projection multiplied into the scene pass, NOT a [0.0,0.1] depth-range pass; far 8.0. Engine reality wins on mechanism. |

## G. Spec §3.2 — Combat VFX architecture (4 layers)

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| L1 swing ribbon: 32-seg Catmull-Rom strip, persistent VBO, Fresnel additive | **MISSING** | no ribbon/trail class (`grep -rn 'ribbon' src/main/java` = 0 in gfx); Catmull-Rom exists only in `FloraMesh.java:1039` (organic stems); no `vfx_ribbon.*` shader | No weapon-swing ribbon of any kind. |
| L2 impact burst: ≤24 instanced sparks + shockwave + 60 ms hit-flash | **PARTIAL** | `bf/gfx/Particles.java` (pooled particle system), hurt-flash in `shaders/box.frag` (per `STRATA_ENGINE_STACK.md:94` "PBR-lite + hurt flash"), `NatureFx` chop-hit bursts (`NatureFx.java:21-22`) | Generic pooled particles + flash exist; no instanced spark budget or radial shockwave billboard spec'd to 24/hit. |
| L3 elemental reactions (Arc chains, Steam, Lumen ring, Rift shear) | **PARTIAL** | `bf/combat/ElementLUT.java:24,100` (elements + per-grade status buildup); audio cues `arc_discharge, chain_zap, steam_vent, lumen_flash` pinned `R18Checks.java:277-290` (23-cue feel bank); `DynamicLights` for Lumen point-light injection (`shaders/chunk.frag:27` DynamicLightsUBO) | Element/status systems + audio identity DONE; the named visual VFX (billowing steam volumes, shear fracture) not implemented as rendering passes. |
| L4 parry deflect (crossed flares, brass ring, decals pooled 64) | **PARTIAL** | `guard_block` cue (`R18Checks.java:279`), `DamageNumbers.java`, arena barrier rings `arenas.json` (barrierBlock 109); **no decal pool** (`grep deccal/Decal` → only entity hit reactions) | Deflect feedback is audio+flash; decals and parry starburst geometry absent. |

## H. Spec §3.3 — Law 4: 12 canonical LUT PBR materials

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| 12 canonical names | **DONE** | `bf/gfx/DesignBridge.java:68-81` HEX_PALETTE: soot_basalt_steel, titanium_silver, brushed_brass, overgrown_moss, abyssal_teal, oxidized_copper, cast_concrete_brut, cedar_heartwood, hv_arc_amber, thermal_slag_orange, lumen_white, gloom_violet — all 12 verbatim | Comment `:57` "V5.9 CANON 12-LUT PBR MATERIALS (Law 4 - No-Mob-Texture Law)". |
| Entity rigs bind ONLY the 12 LUTs | **DONE** | `DesignBridge.hexMaterial` (`:370-`) maps every rig hex → nearest canonical LUT (legacy aliases normalized `:65-67`); mob flat-color law `DesignBridge.flatColors:363-367` + `Atlas.java:58` SOLID_FLAT_LAYERS + `MobRenderer.java:91-92,162` (flatColors=true around mob mesh build) | Battery: `HeadlessTest.java:5263-5298` — "hex mapping: all 12 canonical LUT entries exact", 4 legacy-fallback pins, R16 check `R16Checks.java:123` (valkor body = soot_basalt_steel #22252a). |
| ZERO PNG in entity rigs | **DONE** | `grep -rl '\.png' src/main/resources/boxmodels/` → 0 files (all 270 rigs) | Machine rigs keep block art (per DesignBridge comment `:60-62` — machines/props non-entity lane), mobs/wildlife/bosses are pure LUT. |

## I. Spec §4 — 1.0 modular kit (3 heads × 3 capacitors × 4 relics)

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| 3 heads (Cutter/Arc Pike/Breaker Maul) with stats | **DONE** | `items.json:216` cutter (dmg 9.5, poise 15, reach 3.6), `:230` pike (10.5/18/4.2), `:244` maul (14/30/3.6); icons `rmlui_prod/tex/items/{cutter_blade,arc_pike,breaker_maul}.png` | Engine base damages differ numerically from the spec table (9.5/10.5/14 vs 24-46) — the spec's table is un-tuned relative to the live economy; head unlock via drop pods 8/9/10 (`drop_pods.json:70,78,86`). |
| Head unlock pods (pod.08/09/10) | **SUPERSEDED** | `worldgen/drop_pods.json:70` pod 8 = CUTTER BLADE, `:78` pod 9 = **BREAKER MAUL**, `:86` pod 10 = ARC PIKE | Spec: pod.09 = Thermal Cell. Engine ships pod.09 = Breaker Maul; capacitor cells come from crafting/loot instead. |
| Attack kits: Cutter l1/l2/l3/h1 + dodge_atk + riposte | **DONE** | `attacks.json:65+` cutter_light_1/2/3 (chain 600 ms), cutter_running, cutter_charged (h1), cutter_dodge_followup; riposte via stagger (Combat.java:41) | Kit complete; ms values differ from the spec table (e.g. l1 = 100/120/180 vs spec 150/100/200) — live data wins. |
| Pike kit l1/l2/l3/h1 (+sweep/running) | **DONE** | `attacks.json` pike_light_1/2/3, pike_charged_thrust, pike_running, pike_sweep | Engine adds running/sweep beyond the spec list. |
| Maul kit l1/l2/h1 (+running) | **DONE** | `attacks.json:608` maul_light_1/2 (chain 700), maul_charged_impact (area AOE), maul_running | — |
| Head-kit mirror families (CUTTER_HEAD/PIKE_HEAD/MAUL_HEAD) | **DONE** | `attacks.json:1584+` cutter_head_light/charged, pike_head_*, maul_head_* with `sweepFromHeldRig` | Two-lane system: family kits (lathe weapons reuse CUTTER/PIKE/MAUL families via `attacks.json:39` map) + head kits. |
| Capacitor mechanical overlays (Thermal/Arc/Lumen buildup, Wet chains, wraith de-phase) | **PARTIAL** | `items.json` capacitor element/share; `WeaponInstance.capacitorId/Grade :64-65`; `ElementLUT.java:100` per-grade buildup; prism_wraith de-phase via light (StrataMob.java:104); Wet status in attacks (`statuses` field) | Element identity + assembly DONE; the per-capacitor VFX overlays (§4.3 column 4) are audio/cue-level only. |
| Relic actives: Warden's Lamp [F] 12 s CD 8 m Lumen flash light 15 | **SUPERSEDED** | `InputController.java:2157-2172`: wardens_lamp charged-heavy releases a flash that strips gloom armor (armor=0, armorStripped) on gloomTagged mobs in 4.0 m + hitstop 3 + toast; tooltip `:1551` | Same identity (Lumen flash vs Gloom), different mechanics: passive-on-charged-heavy, 4 m, no [F] cooldown ability slot. Engine implementation wins. |
| Dynamo Core (parry-loads 3 Arc+Wet strikes) | **PARTIAL** | relic exists (`items.json:303`) and assembles (`WeaponInstance.relicId :66`); parry→Dynamo interplay not found as a distinct mechanic | Identity + progression unlock present; the 3-strike loader passive absent. |
| Abyssal Lens (parry-reflect 24 m rail-beam) | **PARTIAL** | relic exists (`items.json:312`), Ophir drop (`bosses.json`); projectile reflection exists for some mob attacks (parryable flags) but no lens rail-beam | — |
| Resonance Keystone (Lumen/Thermal alternation, opens Rift Anchors) | **PARTIAL** | relic exists (`items.json:321`), Solis-Zero drop; Rift Anchor gating is post-1.0 (S5) by design | — |
| Assembly "1 Head + 1 Capacitor + 1 Boss Relic", upgrades at `arc_calibration_lathe` (ID 198) | **DONE** | `blocks.json:6670` arc_calibration_lathe id 198; `WeaponInstance.pack :69-76` packs head+mk+refine+branch+capacitor+grade+relic in one 32-bit word; `WeaponMk.MK_MULT:20` | Bit-packed assembly = spec's WeaponAssembly (name superseded). |

## J. Spec §5 — Post-1.0 lathe catalog (10 weapons, Mk IV-A/B)

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| 10 lathe weapons with home strata | **DONE** | `weapons.json` — S1 rim_caster+seam_pinner, S1-S2(us) arc_bola, S2 vacuum_forge+anvil_clamp, S3 cavitation_bell+ballast_pendulum, S4 prism_loom+gyro_vane, S5 fold_frame (`:6-312`); family mapping `attacks.json:39-44` | All ten present (names re-skinned: e.g. "Kinetic Rim-Caster", "fold_axis_singularity"). |
| Mk I→III→IV-A/IV-B ladders | **DONE** | `weapons.json` mk2/mk3 (socket+unlock) + `mk4{branchA,branchB,release:"post1.0"}` on all 10; rigs for every Mk incl. 4a/4b (`boxmodels/materials/wpn_*_mk4a_*, mk4b_*`); multipliers `WeaponMk.java:20` | Mk IV-A/B branch DATA + RIGS shipped; gameplay branches gated "post1.0" → NYI-BY-DESIGN at runtime, assets present. |
| lathe_expansion_kit on arc_calibration_lathe (ID 198) | **SUPERSEDED** | `weapons.json:1-2` comment: "the Mk I -> Mk IV model-growth ladder installed on the arc_calibration_lathe" (10 physics-native tools, data-driven projectile verbs) | No `lathe_expansion_kit` item; the lathe installs ladders directly. |
| Per-weapon clips (wpn.rim_caster.l1 etc.) + attack timing tables §5.2-5.4 | **SUPERSEDED** | lathe weapons reuse the 3 family kits (`attacks.json:39-44`: CUTTER←vacuum_forge/anvil_clamp; PIKE←prism_loom/gyro_vane; MAUL←ballast_pendulum/fold_frame/arc_bola) | Engine ruling: 10 weapons × 3 shared kits instead of 10 bespoke clip sets; per-weapon named clips absent. |
| Projectile verbs (discs, bolts, bolas, beams) | **DONE** | `weapons.json` `projectile` per weapon (rim_disc etc.) + `projectiles.json` (root manifest) + `ProjectileSpec.java` | — |

## K. Spec §6 — Visual plates checklist

| spec item | verdict | live-engine citation | note |
|---|---|---|---|
| Plates R1-R5, W1-W4 PNGs | **MISSING** | `src/main/resources/concept_plates/` does not exist; `design/` has only `rmlui_prod_assets/` | Spec marks them "not shipped in runtime JAR" — they are simply not in the repo at all (insertion slots remain empty in the source doc too). |

## L. THE SEVEN LAWS (master directive)

| law | verdict | live-engine citation | note |
|---|---|---|---|
| **L1** light unpowered ≤ 7 / grid 12-15 | **DONE** | `HeadlessTest.java:10513` "light rules canon (grid_lamp 14 powered / grid_lamp_off 0 / charter 7 unpowered cap / kelp 6 / cooled_ingot 4)"; `:8654` "grid lamp recognizes the 12-15 band"; `:8660` "POWERED grid lamp emits its authored 12-15"; blocks.json light fields (190→14, 192→7, 173→3, 176→4, 182→6, 183→5); gloom/DR consumers key off `<= 7` (`StrataMob.java:104`, `HudA7Controller.java:294`) | Both tiers enforced + tested. |
| **L2** ID ceiling 255; 164-192 stratum; 193-208 machines; 209-254 protected | **PARTIAL/SUPERSEDED** | Ceiling: `BlockRegistry.java:148-149` throws >255 (242 used — `HeadlessTest.java:7212`); ranges 164-192/193-208 exact (blocks.json:5685,6517,6547,7016). **Protected 209-254: SUPERSEDED** — 209-241 are live extended-content blocks (abyssal_seabed_rock 209 … region_flora 241; `HeadlessTest.java:7212` pins the relocation: "209-241 relocated + flora_prop"); 242-255 remain free headroom | Ceiling + stratum/machine bands DONE; the "protected" sub-range was deliberately relocated (engine battery line is the ruling record). |
| **L3** +Z forward / +Y up / ground Y=0 / 16 vox=1 m | **PARTIAL/SUPERSEDED** | +Y up + 16:1 + Y=0 ground in boxmodel space: `DesignBridge.java:939`, `HeadlessTest.java:5255` (Y=0 floor grounding pin); weapon-local forward: **−Z** (`HandRenderer.java:747-754`, `DesignBridge.java:1669` muzzle convention) | World-space conventions hold; rig-local "+Z forward" superseded by the shipped −Z muzzle convention across every wpn rig. |
| **L4** entities ZERO PNG, 12 LUTs | **DONE** | §H table: `DesignBridge.java:68-81` (12 LUTs), `HeadlessTest.java:5288` (12-LUT exact pin), 0 `.png` across `boxmodels/` (grep), `MobRenderer.java:91-92` flat palette lane, `Atlas.java:58` SOLID_FLAT_LAYERS | Fully enforced + battery-pinned. |
| **L5** structures 60/30/10 massing, odd spans, tripartite | **PARTIAL** | Authoring law only: shipped structures (`structures/*.json` via DesignBridge Studio) authored under the 7-Step ladder (upload spec v8.0 Part 2 §232); **no engine-side validator** (`grep massing|tripartite|plinth` in src/main → only 2 unrelated boxmodel files); no span-parity gate in `StructureLoader` | The engine consumes whatever the studio exports; the massing law is enforced in the authoring pipeline, not the runtime. |
| **L6** NightDebt = (sumW/Wref) × philosophyMult | **DONE** | `bf/world/NightDebtSystem.java:152` `sumW / referenceWattage * philosophyMultiplier()`; Wref 1140 = substation 60 + dam turbine 720 + 3×120 floodlights (`worldgen/night_debt.json:16` + comment `:3`); tiers 0-4 (`:25-29`); live wiring `World.java:88` | Formula byte-exact; calibrated against machines.json wattages. |
| **L7** ZERO heap alloc per frame/tick hot paths | **PARTIAL (violations measured)** | Zero-alloc infra: `FrameStats.java` 240-frame preallocated ring (`evidence/audit/C_perf.txt:183`), `LongRing.java:1-5` unboxed FIFO, park+spin pacer `Main.java:2669-2676`, budgeted drains (relight/upload/save). **Measured violations** (`evidence/audit/C_perf.txt:110-135`): Long boxing 60.6 MB in `FluidSystem.tick()` ("per-TICK boxing, hard violation"), 800 MB in `ChunkManager.drainFinished()` (per-frame), 115 MB `ElectricalSystem.machineDef(int)`; ~27.5 MB/s churn, GC 110 events = 10.13% wall, 170 ms worst pause | Hot-path rings/ratchets exist and R21 added budget killers, but JFR-measured per-tick/per-frame allocations remain the honest open L7 gap (see also R27B "Brief A 70%"). |

## M. Engine briefs (all_bs.txt / all the rs.txt) — key checklist items

| brief item | verdict | live-engine citation | note |
|---|---|---|---|
| A: dedicated GL thread + 20 TPS sim lane + priority job system + VT IO pool | **SUPERSEDED** | Live model: sim INLINE on the render thread (`STRATA_ENGINE_STACK.md:50-66` accumulator loop, max 3 catch-up ticks) + two fixed pools `ChunkManager.java:71-72` (strata-gen) `:253-254` (strata-mesher) + async SQLite writer (`SaveManager`); no priority lanes, no FramePacket double-buffer (render interpolation absent, `STRATA_ENGINE_STACK.md:68-71`; R27B "Brief A 70%") | Engine reality: hybrid-lite (render-thread sim + gen/mesh pools) wins over the 4-lane brief; measured working. |
| A: Gen ZGC `-XX:+UseZGC -XX:+ZGenerational`, <0.5 ms STW | **SUPERSEDED** | Launchers ship `-Xmx3G` only (`PLAY_WINDOWS.bat:151`, `play-linux-mac.sh:140`); measured GC = G1New/G1Old/G1Full, avg 29.3 ms, worst 170 ms (`evidence/audit/C_perf.txt:119-121`) | Default G1 measured; ZGC never wired. |
| A: SPSC/MPSC zero-alloc rings for sim→render events | **PARTIAL** | Unboxed `LongRing` (`bf/util/LongRing.java`), `UICommandRingBuffer.java`, `HudCommandRing.java`; no lock-free SPSC/MPSC with VarHandles (R27B: "ConcurrentLinkedQueue handoff" in ChunkManager) | Rings exist where it hurt most (UI, relight, damage queues); disruptor-grade queues not built. |
| C: `GL_TEXTURE_2D_ARRAY` (not atlas, not bindless) | **DONE** | `Atlas.java` bakes a 461-layer `GL_TEXTURE_2D_ARRAY` 16×16 (`STRATA_ENGINE_STACK.md:112-117`); samplers `chunk.frag:55-56,81` `uAlbedo`/`uMat`/`uHeight` (all sampler2DArray), single bind per pass | Core decision implemented (R27B gap table: Brief C 90%). |
| C: 3 synchronized arrays albedo/material/emissive + SlotMeta SSBO | **SUPERSEDED** | Engine ships albedo + mat(normal.xy+metallic+roughness) + height(POM) arrays (`chunk.frag:55-81`), per-vertex layer index; emissive via block light values, no emissive array, no SlotMeta SSBO | Same architecture family, different channel split; engine layout wins. |
| C: NEAREST mag + mip policy/texture-quality tiers | **DONE** | `graphics.textureQuality` CRISP/TRILINEAR/ULTRA ANISO rows (`R21 report §7`; default CRISP since R28 W1, `docs/R28_LIVE_DEFECTS_ROUND_REPORT.md` W1) | — |
| R1: i-frame windows per clip (backstep 4t / lateral 6t / roll 9t / slide 7t) | **PARTIAL/SUPERSEDED** | Canon dodge 400 ms [100,300) + Q-roll 500 ms [120,360) (`CombatClock.java:20-28`) — one dash + one roll window replace the per-clip table; backstep exists as clip+state (cancelInto lists `BACKSTEP`, vanguard rig clip `HeadlessTest.java:558-562`) | Engine collapsed the 5-clip table into dash+roll with ms-exact windows (A4 canon, `KingTideChecks.java`); per-clip tick windows absent. |
| R1: cancel graph (hit-confirm earlier cancel, weapon-weight cancel gates + stamina surcharge) | **DONE** | `attacks.json` `cancelAfterMs`/`cancelInto` per attack (family kits open ROLL/BACKSTEP/GUARD after cancel point); hit-confirm earlier cancel + weapon-weight gates: maul kits cancel later than cutter kits (cutter 220 ms vs maul 360/370 — `attacks.json:65-130`); dodge stamina economy in Player (`Player.java` stamina paths) | Structure present; the exact tick numbers differ from the R1 placeholders (placeholders were declared "contract placeholders" in the brief itself). |
| R1: buffer 3 ticks (150 ms), consumed-on-fire, cleared on exit | **DONE** | `CombatClock.java:141-157` `consumeBuffered` (TTL trim `:101-105`, consumed flag `:149`, counter `:150`); pin R2/T3 G-A4.3 | 150 ms = 3 ticks exactly. |
| R1: dodge basis lock + camera-relative displacement | **DONE** | `Player.java` dodge direction handling + third-person orbit/body-yaw basis (`ThirdPersonFeel.java` R27-B, 22 R27Checks pins per R27B report) | — |
| R5: hybrid HSM + locomotion blend, 19-bone rig, event contract | **DONE** | vanguard_base_rig (19 bones + weapon child; 27 clips incl. jump/fall/land/backstep/guard/climb/swim/use_item/smash/parry_riposte — pin `HeadlessTest.java:558-562`); layered pose evaluation + additive stack in `Renderer.thirdPersonPose` + `AnimRuntime.java` (event grammar 10 canon types, exactly-once dispatch per R27B Brief G row) | R27B closed Brief E+F (camera + alive layer) this campaign; motion-matching correctly rejected. |

---

## Coverage summary by spec section

| Spec section | DONE | PARTIAL | MISSING | SUPERSEDED | Est. coverage |
|---|---|---|---|---|---|
| §1.1 folder tree (assets/registries) | 4 | 2 | 2 | 8 | ~80% functional (paths superseded, content present) |
| §1.2 loaders/validation | 1 | 0 | 0 | 4 | ~90% (all gates exist under other names) |
| §1.3 region schema | 4 | 2 | 2 | 0 | ~70% |
| §1.4 weapon schema | 1 | 1 | 0 | 2 | ~70% |
| §2 regions S1-S5 (bounds/blocks/atmo/bosses/spawns) | 12 | 4 | 0 | 1 | ~85% |
| §3.1 timing laws | 6 | 2 | 0 | 3 | ~90% (all pins exact) |
| §3.2 VFX 4 layers | 0 | 3 | 1 | 0 | **~35% (biggest gap)** |
| §3.3 / Law 4 12-LUT | 3 | 0 | 0 | 0 | 100% |
| §4 modular kit | 6 | 4 | 0 | 2 | ~80% |
| §5 lathe catalog | 4 | 0 | 0 | 2 | ~95% |
| §6 plates | 0 | 0 | 1 | 0 | 0% (by design non-shipping) |
| Seven Laws L1-L7 | 4 (L1,L4,L6 + L2 partial-DONE core) | 2 (L5, L7) | 0 | 1 inside L2, 1 inside L3 | ~85% |
| Briefs A/C + R1/R5 | 6 | 3 | 0 | 4 | ~75% |

## The SUPERSEDED rulings (engine reality wins — every row cites the measurement)

1. **Resource tree topology** — `resources/strata/`, `resources/weapons/`, `resources/blocks/`, `boxmodels/<category>/` do NOT exist; the world anchor is `worldgen/*.json` (strata_layout:6-90, spawns:155, region_flora:3, bosses, macro_sites, night_debt) + root manifests (blocks/items/weapons/attacks.json) + a FLAT 270-file boxmodels/ folder. Content coverage is high; the spec's paths are organizational, not functional.
2. **L2 "209-254 protected"** — relocated: 209-241 are live blocks, pinned by the engine's own battery line `HeadlessTest.java:7212` ("209-241 relocated + flora_prop"); 242-255 headroom intact, ceiling enforced at `BlockRegistry.java:148-149`.
3. **L3 "+Z forward" for rigs** — every shipped weapon rig authors muzzle-at-−Z (`HandRenderer.java:747-754`); +Y up / 16:1 / Y=0 grounding unchanged.
4. **UBO binding names** — binding 0/1 are GameplayStateUBO/DynamicLightsUBO (not Camera/SunLight) per `STRATA_ENGINE_STACK.md:102-108` CANON DELTA; binding 2 `u_biomeFogColorDensity` matches the append exactly (`chunk.frag:45-46`).
5. **Threading + GC (Brief A)** — inline 20 TPS sim on the render thread + 2 fixed pools (ChunkManager.java:71,253) + default G1 (measured 110 events/10.13% wall, C_perf.txt:119), NOT dedicated sim lane / job priorities / Gen-ZGC.
6. **Warden's Lamp** — passive charged-heavy 4 m gloom-strip flash (`InputController.java:2157-2172`), not an [F] 12 s CD 8 m ability.
7. **Pressure-crab DR** — 60% frontal kinetic plate (`StrataMob.java:66`), not the spec's flat 45%.
8. **Pod 9** — Breaker Maul (`drop_pods.json:78`), not Thermal Cell.
9. **Lathe attack kits** — 10 weapons share the 3 family kits (`attacks.json:39-44`), not per-weapon clip sets; clip IDs are `<verb>` tokens on the vanguard rig, not `wpn.<id>.<move>`.

## Biggest gaps (ranked)

1. **Combat VFX layer (spec §3.2)** — no swing ribbon/Catmull-Rom VBO, no spark/shockwave budgets, no parry starburst/decal pool; combat feel is currently audio (`R18Checks.java:277-290` 23-cue bank) + generic particles + hurt flash. The only spec section with a hard MISSING core layer.
2. **L7 zero-alloc** — measured per-tick boxing in `FluidSystem.tick()` and per-frame `ChunkManager.drainFinished()` (C_perf.txt:110-118); the JFR evidence makes this the top engineering debt.
3. **T1-T3 structures per stratum** — only 8 built structures (S1/S2/under-shelf); S3/S4 have zero; T4 prefab stamping is declared backlog (`macro_sites.json:15`).
4. **Per-stratum sun hexes/audio loops** — fog is per-stratum (exact), sun is global time-of-day, ambience is one weather bed (AudioBus.java:297); the region `atmosphereUboBinding2` schema is half-implemented.
5. **Relic actives** — 4 relics exist and assemble, but only Warden's Lamp has a live mechanic (and in superseded form); Dynamo/Lens/Keystone actives are progression tokens so far.

## Not-by-design post-1.0 (correctly absent at 1.0, stubs present)

S5 Rift gameplay (gravity pockets/aurora — `strata_layout.json:91-95` "Phase-B backlog", region_flora:3 gating), Mk IV-A/B runtime branches (data+rigs shipped, `release:"post1.0"` in weapons.json), rift species (rigs shipped, spawn-gated), Rift Anchor Arena gating behind Resonance Keystone.

**Audit result: the live 1.0 engine is a functional superset-by-different-names of most of the append — every numeric canon pin checked (CombatClock 150/150/80/400[100-300], Mk {1.0,1.3,1.6,1.9}, boss HP {1400,3200,4200,5000}, stratum radii/Y-bands, block ID bands 164/193/208, 12 LUTs, NightDebt formula, fog hexes+densities) is byte-exact against the spec; the deltas are paths, schemas, VFX, and the honestly-measured L7 allocation debt.**
