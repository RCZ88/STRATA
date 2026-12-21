# STAGE-2 AUDIT — Texture Inventory & Block Binding Report

**Round:** Stage 2 (Engineering Hygiene + Texture Inventory), 2026-12-20
**Scope:** READ-ONLY audit. No changes to WorldGen, StrataLayout, RegionFlora,
shaders, or blocks.json were made by this report.
**Method:** `scripts/stage2_texture_audit.py` (shipped in the repo) reads
`src/main/resources/blocks.json` and `src/main/resources/textures/` and diffs
every binding against the on-disk inventory. Fuzzy candidates are
difflib-sequence-similarity token matches of the block key vs the PNG stem
(1.00 = exact key match).

---

## 1. Full PNG inventory — `src/main/resources/textures/`

**112 PNG files. ALL are 16x16 — zero non-standard resolutions.**
(The directory also contains `materials.txt`, a text manifest, not a texture.)

```
abyssal_chitin.png           | abyssal_kelp_surface.png     | abyssal_seabed.png           
arc_conduit_core.png         | ash_soil.png                 | barred_vent_screen.png       
bramble_vine_surface.png     | brushed_brass.png            | brutalist_cast_concrete.png  
bulkhead_cage_lamp.png       | buttress_cedar_log.png       | buttress_cedar_log_side.png  
buttress_cedar_log_top.png   | cast_concrete_brut.png       | cast_iron_plate.png          
cedar_canopy_plate_surface.png| charred_scrub_bark.png       | cinder_glass.png             
cloud_moss_surface.png       | conduit_trim.png             | cooled_ingot_side.png        
cooled_ingot_top.png         | corridor_sconce_block.png    | corrugated_iron_plate.png    
cushioned_bulkhead.png       | cut_timber.png               | cut_timber_deck.png          
dressed_basalt_masonry.png   | forge_hearth_grate.png       | foundry_riveted_steel.png    
frozen_titanium.png          | gloom_tendril.png            | gloom_vein_stone.png         
hazard_enamel_trim.png       | hazard_guide_trim.png        | hex_bench_basalt.png         
hex_bench_basalt_side.png    | hex_bench_basalt_top.png     | highbay_sodium_panel.png     
industrial_floor_grate.png   | loom_optic_socket.png        | lush_moss_turf.png           
mirror_panel.png             | mirror_reflector.png         | monolith_plating.png         
mossed_concrete.png          | mossy_vine_foliage.png       | overgrown_canopy_leaves.png  
oxidized_copper_plate.png    | oxidized_fiber.png           | oxidized_roof_slate.png      
patina_copper_sheet.png      | pine_needle_leaves.png       | poured_concrete_rebar.png    
pressure_glass.png           | river_cobble.png             | riveted_hull_plate.png       
rubble.png                   | rusted_pipes.png             | salvaged_oak_planks.png      
shadow_steel.png             | shelf_loam.png               | shelf_moss_turf_3a4d.png     
slag_crust.png               | slag_crust_vent.png          | smolder_slag_vent.png        
soot_basalt_masonry.png      | spillway_water_horizontal.png| spillway_water_surface.png   
spillway_water_vertical.png  | spire_ceramic.png            | spire_ceramic_tile.png       
tilted_slab_concrete.png     | transformer_coil_face.png    | trench_silt.png              
untitled_7d59.png            | untitled_7d59_material.png   | untitled_model_7d59.png      
vanguard_brass.png           | vanguard_core.png            | vanguard_mech.png            
vanguard_plate.png           | vanguard_shell.png           | vanguard_visor.png           
vent_basalt.png              | voltage_strip_panel.png      | warm_lantern_glass.png       
weathered_cobblestone.png    | weathered_iron_cladding.png  | weathered_timber_bark.png    
wet_soot_recess.png          | worn_timber_beam.png         | wpn_brass.png                
wpn_brass_aged.png           | wpn_ceramic.png              | wpn_copper_ox.png            
wpn_glow_amber.png           | wpn_glow_cyan.png            | wpn_glow_hotcore.png         
wpn_glow_optic.png           | wpn_glow_teal.png            | wpn_glow_thermal.png         
wpn_grip_cedar.png           | wpn_gunmetal.png             | wpn_gunmetal_blue.png        
wpn_gunmetal_deep.png        | wpn_gunmetal_teal.png        | wpn_iron.png                 
wpn_iron_dark.png            | wpn_lens_glass.png           | wpn_paint_rust.png           
wpn_titanium_frost.png       
```
*(`materials.txt` in the same directory is a text manifest, not a texture.
Every `wpn_*`, `vanguard_*`, `spillway_*` and `wet_soot_recess` file IS
referenced — by boxmodel material sidecars, weapons.json materials, and the
water shader — just not by blocks.json.)*

**Binding coverage:** 81 of 112 PNGs are referenced by blocks.json. The
non-block consumers (boxmodels/materials, weapons, shaders) cover all of the
rest **except one genuine orphan: `untitled_7d59_material.png`** — no
reference anywhere in resources or Java. Leftover of the untitled_7d59 asset
import (blocks 144/145 family); safe to delete or wire up in Stage 3.

---

## 2. Binding table — requested ID ranges

Legend: `png <stem>` = bound to a disk texture (paint:"png", texture:"stem");
`proc <recipe>` = painted procedurally in `Atlas` (no disk art).

### Range 144–145 (Deepstrata batch — the "untitled" imports)

| ID | Name | Binding | Matching/similar PNG on disk |
|----|------|---------|------------------------------|
| 144 | Deepstrata Panel (`untitled_7d59`) | png `untitled_7d59` | **untitled_7d59.png** (exact stem); also untitled_model_7d59, untitled_7d59_material |
| 145 | Relic Conduit Tile (`untitled_a874`) | png `untitled_model_7d59` | NO exact stem for its own key; reuses **untitled_model_7d59.png** (untitled_7d59_material.png sits unreferenced) |

### Range 164–192 (Stratum 3–4 + machinery band)

| ID | Name | Binding | Matching/similar PNG on disk |
|----|------|---------|------------------------------|
| 164 | Mossed Concrete | png `mossed_concrete` | mossed_concrete.png (exact) |
| 165 | Tilted Slab Concrete | png `tilted_slab_concrete` | tilted_slab_concrete.png (exact) |
| 166 | Shelf Loam | png `shelf_loam` | shelf_loam.png (exact) |
| 167 | River Cobble | png `river_cobble` | river_cobble.png (exact) |
| 168 | Buttress Cedar Log | png side/bottom/top = `buttress_cedar_log_side`/`_top` | all three PNGs exist (exact) |
| 169 | Cedar Canopy Plate | png `cedar_canopy_plate_surface` | cedar_canopy_plate_surface.png (exact; a plain `cedar_canopy_plate.png` does NOT exist — binding already points at the `..._surface` file) |
| 170 | Bramble Vine | png `bramble_vine_surface` | bramble_vine_surface.png (exact; no plain `bramble_vine.png`) |
| 171 | Sluice Gate Steel | **proc `metal`** (#3A3F45 / #C79A4B) | none dedicated; nearest: foundry_riveted_steel (0.58), shadow_steel (0.55) |
| 172 | Ash Soil | png `ash_soil` | ash_soil.png (exact) |
| 173 | Slag Crust | png `slag_crust` | slag_crust.png (exact); slag_crust_vent also on disk |
| 174 | Hex Bench Basalt | png top/bottom/side = `hex_bench_basalt_top`/`hex_bench_basalt`/`hex_bench_basalt_side` | all three PNGs exist (exact) |
| 175 | Frozen Titanium | png `frozen_titanium` | frozen_titanium.png (exact) |
| 176 | Cooled Ingot | png top/side = `cooled_ingot_top`/`cooled_ingot_side` | both PNGs exist (exact) |
| 177 | Coolant Pipe | **proc `metal`** (#4E7D70 teal / #3A3F45) | none dedicated; thematic nearest: cooled_ingot_side (0.62), cooled_ingot_top (0.57), rusted_pipes (0.50) |
| 178 | Cinder Glass | png `cinder_glass` | cinder_glass.png (exact) |
| 179 | Trench Silt | png `trench_silt` | trench_silt.png (exact) |
| 180 | Riveted Hull Plate | png `riveted_hull_plate` | riveted_hull_plate.png (exact) |
| 181 | Pressure Hull Bulkhead | png **`corrugated_iron_plate` (reuse)** | **pressure_glass.png EXISTS** (bound today by block 114 `pressure_glass`); also cushioned_bulkhead.png (0.50) exists unused-by-this-block |
| 182 | Abyssal Kelp | png `abyssal_kelp_surface` | abyssal_kelp_surface.png (exact; no plain `abyssal_kelp.png` — note `boxmodels/materials/abyssal_kelp.json` is a model material, not a block tile) |
| 183 | Vent Basalt | png `vent_basalt` | vent_basalt.png (exact) |
| 184 | Voidsteel Nodule Ore | png **`abyssal_chitin` (reuse)** | NONE dedicated, and no close thematic match (best fuzzy 0.48 — nothing usable). Needs new art for Stage 3 |
| 185 | Mirror Panel | png `mirror_panel` | mirror_panel.png (exact) |
| 186 | Spire Ceramic Tile | png `spire_ceramic_tile` | spire_ceramic_tile.png (exact) |
| 187 | Cloud Moss | png `cloud_moss_surface` | cloud_moss_surface.png (exact; no plain `cloud_moss.png`) |
| 188 | Mag-Rail Plate | png `cast_iron_plate` (semantic reuse) | no mag_rail art; cast_iron_plate.png exists (bound also here) |
| 189 | Buried Conduit | png `cast_concrete_brut` (semantic reuse) | arc_conduit_core.png (0.60) + conduit_trim.png (0.54) exist as candidates |
| 190 | Grid Lamp | png `warm_lantern_glass` (semantic reuse) | no grid_lamp art; warm_lantern_glass.png exists |
| 191 | Grid Lamp (Dark) | png `loom_optic_socket` (semantic reuse) | no grid_lamp_off art; loom_optic_socket.png exists |
| 192 | Charter Lamp | png `warm_lantern_glass` (semantic reuse) | no charter_lamp art; warm_lantern_glass.png exists |

### Range 209–219 (Rift/flora band + spire set)

| ID | Name | Binding | Matching/similar PNG on disk |
|----|------|---------|------------------------------|
| 209 | Abyssal Seabed Rock | png `abyssal_seabed` (documented reuse — see HeadlessTest R8 note: needs a dedicated DesignBridge export, do NOT substitute silently) | abyssal_seabed.png (0.85, near-exact stem) |
| 210 | Spire Ceramic Slab | png `spire_ceramic_tile` | spire_ceramic_tile.png (exact; pinned by r8c3 checks) |
| 211 | Spire Ceramic Trim | **proc `speckle`** (#cfc6b8 / #b0a494) | none dedicated; spire_ceramic_tile.png (0.89) and spire_ceramic.png (0.84) exist as strong derivations |
| 212 | Spire Carbon Truss | png `shadow_steel` (semantic reuse) | no truss art; spire_ceramic* are the nearest stems (0.52–0.56, weak) |
| 213 | Rift Shear Rock | **proc `speckle`** | none (corridor_sconce_block 0.50 is noise) — needs new art |
| 214 | Buttress Cedar Root | png `buttress_cedar_log` (family reuse) | buttress_cedar_log.png exists (0.86) — legit family reuse |
| 215 | Iron Pine Trunk | png `charred_scrub_bark` (semantic reuse) | no iron_pine_trunk art; pine_needle_leaves.png is the FROND art (used by 216's recipe instead) |
| 216 | Iron Pine Needle Frond | proc `cross` (needle-stroke recipe, R21) | pine_needle_leaves.png EXISTS (0.65) but is not bound — the R21 'cross' recipe paints the fronds procedurally by design |
| 217 | Cable Kelp Stem | **proc `speckle`** | none dedicated; abyssal_kelp_surface.png (0.63) is the nearest |
| 218 | Kelp Glow Tip | proc `cross` | none dedicated; wpn_glow_optic.png (0.67) nearest (glow-family, likely too weapon-specific) |
| 219 | Tuning Fork Vane | **proc `metal`** | none (mirror_panel 0.50 is noise) — needs new art |

### Range 233–241 (Aqueduct/moss band + flora carrier)

| ID | Name | Binding | Matching/similar PNG on disk |
|----|------|---------|------------------------------|
| 233 | Moss Concrete Deck | png `shelf_moss_turf_3a4d` (semantic reuse) | mossed_concrete.png (0.79) is a strong unused-here candidate |
| 234 | Aqueduct Vine Curtain | png `oxidized_fiber` (semantic reuse) | bramble_vine_surface.png (0.54) nearest |
| 235 | Bracket Shelf Fungus | proc `cross` | none — needs new art (or a dedicated cross recipe variant) |
| 236 | Quarry Basalt Bench | **proc `layers`** (#4a4a4e / #3a3a40) | none dedicated; basalt family (dressed_basalt_masonry 0.49, vent_basalt 0.47, soot_basalt_masonry 0.47) exists but none is a bench — needs new art or a deliberate family rebind |
| 237 | Soot Steel Plate | png `soot_basalt_masonry` (semantic reuse) | no soot_steel art; cast_iron_plate (0.58) / shadow_steel (0.57) are alternates |
| 238 | Brushed Brass Casing | png `brushed_brass` (near-exact stem reuse) | brushed_brass.png (0.79) exists |
| 239 | Pressurized Coolant Pipe | **proc `metal`** | none dedicated; pressure_glass.png (0.58) / rusted_pipes.png exist as thematic candidates |
| 240 | Vitrified Slag Block | **proc `speckle`** | none dedicated; slag_crust.png family (slag_crust 0.48 via key tokens) is the nearest — needs new art |
| 241 | Region Flora (carrier) | **proc `speckle`** (#264c38 / #5a6f66) | NONE — no PNG, no close stem. Context: RegionFlora stamps ground species onto this generic carrier (the species itself renders via its boxmodel), so the flat speckle is a carrier underpaint; a dedicated tile is still the Stage-3 plan |

---

## 3. The 7 problem blocks — explicit confirmation

| # | ID / key | Claimed state | Confirmed in blocks.json | Dedicated PNG on disk (any close name)? |
|---|----------|---------------|--------------------------|------------------------------------------|
| 1 | **171 `sluice_gate_steel`** | procedural "metal" | YES — `all: paint=metal base=#3A3F45 accent=#C79A4B` | **NO.** No `sluice_gate_steel` or variant. Nearest thematic: `foundry_riveted_steel.png` (0.58), `shadow_steel.png` (0.55) |
| 2 | **177 `coolant_pipe`** | procedural "metal" | YES — `all: paint=metal base=#4E7D70 accent=#3A3F45` | **NO.** No `coolant_pipe`/variant. Thematic candidates: `cooled_ingot_side.png` (0.62), `rusted_pipes.png` (0.50) |
| 3 | **181 `pressure_hull_bulkhead`** | reuses corrugated_iron_plate.png; canon says pressure_glass | YES — `all: paint=png texture=corrugated_iron_plate` | **`pressure_glass.png` EXISTS** (16x16, currently bound by block 114 `pressure_glass`). Also `cushioned_bulkhead.png` exists (unused by any block). Stage 3 can rebind without new art |
| 4 | **184 `voidsteel_nodule_ore`** | reuses abyssal_chitin.png | YES — `all: paint=png texture=abyssal_chitin` | **NO.** No dedicated or meaningfully similar art (best fuzzy 0.48 = noise). Needs a NEW texture in Stage 3 |
| 5 | **211 `spire_ceramic_trim`** | procedural "speckle" | YES — `all: paint=speckle base=#cfc6b8 accent=#b0a494` | **NO dedicated**, but the spire set is on disk: `spire_ceramic_tile.png` (0.89), `spire_ceramic.png` (0.84). A trim variant would derive from these; alternatively rebind |
| 6 | **236 `quarry_basalt_bench`** | procedural "layers" | YES — `all: paint=layers base=#4a4a4e accent=#3a3a40` | **NO.** No bench art; the basalt family (dressed_basalt_masonry, vent_basalt, soot_basalt_masonry, hex_bench_basalt*) exists but none matches "bench" — needs new art or a deliberate rebind |
| 7 | **241 `flora_prop`** | procedural "speckle" | YES — `all: paint=speckle base=#264c38 accent=#5a6f66` | **NO.** Nothing on disk matches (it is the generic RegionFlora carrier underpaint; species art lives in flora/boxmodels, not textures/) |

### Extra hygiene findings (no action taken — read-only round)

1. **Orphaned PNG:** `untitled_7d59_material.png` is referenced by nothing.
2. **Naming debt:** blocks 144/145 carry importer names (`untitled_7d59`,
   `untitled_a874`) with friendly display names only.
3. **181's canon neighbor:** `cushioned_bulkhead.png` also sits unused by any
   block — relevant when the pressure-hull family gets its Stage-3 pass.
4. **209** is the previously documented debt (HeadlessTest R8 comment): keep
   the documented dependency; do not silently substitute.
5. **216 vs `pine_needle_leaves.png`:** the frond is painted by the R21
   'cross' needle recipe by design; the PNG remains unbound — decide in
   Stage 3 whether to keep the procedural recipe (it passes its checks) or
   bind the PNG.

*End of audit. Generated by `scripts/stage2_texture_audit.py`; zero files in
WorldGen, StrataLayout, RegionFlora, shaders, or blocks.json were modified.*
