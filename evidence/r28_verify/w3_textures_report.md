# W3 — Texture-Channel Binding Audit (R28 VERIFY & COMPLETE)
Agent: A4a TEXTURES · Mode: RESEARCH + REPORT ONLY (no repo files touched except this report)
Scope: `src/main/resources` (no `assets/` dir exists; `design/` is outside resources and not bound at runtime)

---

## 1. Texture census

### 1.1 File inventory (PNGs in `src/main/resources`)

| Location | Count | Role |
|---|---|---|
| `textures/` | **112** | world/kit texture bank (+ `materials.txt`) |
| `rmlui_prod/tex/` (top level) | 8 | RmlUi UI chrome (decorator images) |
| `rmlui_prod/tex/items/` | 362 | captured UI item icons |
| **Total** | **482** | |

(Out-of-scope: `design/rmlui_prod_assets/strata_ui_atlas_sheet.png` — a compiled design-side atlas source, not a runtime binding.)

### 1.2 Channel sizes and overlap

* **(a) blocks.json `paint:"png"`** — 242 block defs; **87 png face bindings on 79 blocks, 81 distinct stems**. Paint-kind census: png 87, metal 49, speckle 41, machine_glow 12, layers 11, log_top 8, … (27 procedural recipes total).
* **(b) boxmodel material sidecars** — `boxmodels/materials/*.json`: **75 manifests** (`DesignBridge.MANIFEST_STEMS`, DesignBridge.java:211-296, = 15 kit-block + 10 round-11 flora + 49 weapon + 1 vanguard), **381 color slots**, referencing **41 distinct stems**. 268 boxmodel files parsed with cuboids; **6705 cuboids** audited.
* **(c) materials.txt → atlas bake** — **40 stems** (textures/materials.txt:1-40; `HeadlessTest` pins `materialLayersBaked()==40`, HeadlessTest.java:10534-10538). Bake: Atlas.java:1359-1383.

Overlap of stems across channels (112 files in `textures/`):

| Set | Count | Stems |
|---|---|---|
| (a) ∩ (c) | 10 | abyssal_chitin, brushed_brass, cast_iron_plate, cut_timber, cut_timber_deck, mirror_reflector, oxidized_fiber, pressure_glass, shadow_steel, warm_lantern_glass |
| (a) only | 61 | (block art: soot_basalt_masonry, cedar_canopy_plate_surface, gloom_tendril, … ) |
| (c) only | 7 | spillway_water_surface/vertical/horizontal, vanguard_core, vanguard_mech, vanguard_plate, vanguard_shell |
| (b) ⊂ (a)∪(c) | — | all 41 sidecar stems resolve: 10 via (a) (uniform-png `BLOCK_TEXTURE_LAYERS`), 23 via (c), 8 via both |
| Union (a)∪(b)∪(c) | 111 | of 112 files |
| bound by the implicit `_material.png` companion convention | 1 | untitled_7d59_material.png (see §2) |

Additional binding consumers measured in code:
* `spillway_water_*` — bound by the **water-pass shader binding** (Renderer.java:3235-3261, “baked into the atlas (MATERIAL_LAYERS) but referenced by NO document … This is a SHADER binding”).
* `vanguard_*` (4 of 6) — baked and self-test-asserted but **no draw-path consumer** (see §6-D4).
* rmlui icons: all **362** `tex/items/*.png` bind by the key-convention channel (RmlUi.java:488-507 `iconPathForKey`/`iconResourceExists`; blocks branch RmlUi.java:463-481). Of the 8 chrome PNGs, 6 are referenced by `.rml` documents (grain, grid, hairline, hazard, kit, strata-band); **div-amber.png and div-teal.png are referenced by none** (§2).

---

## 2. Genuinely unbound files

**World/kit texture bank (`textures/`): 0 unbound.** Every one of the 112 PNGs is referenced by at least one channel. The single file no data document names explicitly — `untitled_7d59_material.png` — is bound by the **companion-PBR convention**: `Atlas.captureMaterialCompanion` loads `textures/<stem>_material.png` for every `paint:"png"` face and overrides that layer's material tile (Atlas.java:143-153 `materialPixels` → `<stem>_material.png`; Atlas.java:1453-1462; consumed at Atlas.java:1405-1412). The base stem `untitled_7d59` is block id 144's png (blocks.json), so the companion loads for its layer.

**UI texture channel: 2 unbound files** (strictest reading — shipped, staged and listed in `rmlui_prod/MANIFEST.txt:18-19`, referenced by zero `.rml`/`.rcss` documents and zero Java code; they are leftovers of `scripts/r22/gen_design.py:217` whose current theme no longer uses them):
1. `src/main/resources/rmlui_prod/tex/div-amber.png`
2. `src/main/resources/rmlui_prod/tex/div-teal.png`

**Baked-but-unconsumed (bound by bake, no draw-path consumer — not "unbound", but the WO2 §0 silent class):** `vanguard_core.png`, `vanguard_mech.png`, `vanguard_plate.png`, `vanguard_shell.png` — see §6-D4.

No referenced stem is missing from disk (`AssetManifest` validates every blocks.json png stem exists, AssetManifest.java:105/141-146; my cross-check found 0 dangling refs — the R28 fix era left no broken bindings).

---

## 3. Channel precedence — as measured in code

### 3.1 The chunk mesher (world blocks) — **channel (a) only**

* `Mesher.layerOf(def, face)` reads **only** `def.layerTop / layerBottom / layerSide` (Mesher.java:33-41). Same in the shape path (ShapeMesher.java:301-303). These layers are baked by `Atlas.bake` **exclusively from blocks.json `textures`** (Atlas.java:1216-1245; paint:"png" loads `textures/<texture>.png` via `pngPixels` Atlas.java:111-129, 131-141, 155-188).
* Per-vertex layer → shader: `aLayer` (chunk.vert:17) → `vLayer = int(floor(aLayer+0.5))` (chunk.vert:72) → `texture(uAlbedo, vec3(vUV, vLayer))` (chunk.frag:198-204, sampled at chunk.frag:250).
* **The mesher never consults a sidecar or materials.txt.** For world blocks, blocks.json wins by construction.

### 3.2 The kit lane (renderType==3 props/machines, flora_prop carriers 241, loot pods 229) — **sidecar > blocks.json > block 3**

Kit cells are exactly the `renderType==3` blocks (+126-129, 229) (Renderer.java:909-936); geometry is appended through `DesignBridge.appendModel` (Renderer.java:1027-1156 static bake; :4100+ dynamic lane), model key = block key or `BLOCKMODEL_KEYS` alias (Renderer.java:4189-4225, `mirror_panel`→`mirror_panel_floor`, DesignBridge.java:56).

Per-cuboid resolution — `DesignBridge.resolveModelMaterials` (DesignBridge.java:1935-1963), applied to every model at load (DesignBridge.java:606-607, :1926-1930):

```
1. SIDECAR: materialManifests.get(model.key).get(cuboid.hexColor) → stem
   → layer = Atlas.textureLayerAny(stem);   if (layer >= 0) WINS
      (layerTop = layerSide = layerBottom = layer)      // DesignBridge.java:1941-1949
2. else BLOCK BINDING: id(materialBlockKey(cuboid.material)) → def.layerTop/Side/Bottom
      // DesignBridge.java:1950-1956; material = hexMaterial(cube color), DesignBridge.java:370-411,
      // anchor map HEX_PALETTE DesignBridge.java:68-81 → materialBlockKey :86-94
3. else FALLBACK: BlockRegistry.def(3) layers              // DesignBridge.java:1957-1962
```

`Atlas.textureLayerAny` itself has internal precedence — **(c) before (a)** (Atlas.java:85-93):

```java
public static int textureLayerAny(String var0) {
   Integer var1 = MATERIAL_LAYERS.get(var0);          // channel (c): materials.txt bake (Atlas.java:1379)
   if (var1 != null) return var1;
   var1 = BLOCK_TEXTURE_LAYERS.get(var0);            // channel (a): uniform "all" png blocks (Atlas.java:1223-1225)
   return var1 == null ? -1 : var1;
}
```

`BLOCK_TEXTURE_LAYERS` registers a stem **only** for blocks whose three faces are one uniform `"all"` png Tex (Atlas.java:1221-1225) — e.g. `buttress_cedar_log` (block 168: distinct top/side) is NOT in it, so a sidecar naming `buttress_cedar_log` would fail `textureLayerAny` and fall to the block binding.

**Answer to the precedence question:** when blocks.json and a sidecar both name a texture for the same id, **the sidecar wins** — but only on the kit path and only if its stem resolves via `textureLayerAny` (materials.txt first, uniform-png blocks second); otherwise the blocks.json block binding draws; otherwise block 3. The mesher path is immune to sidecars. The codebase documents exactly this asymmetry — the ENG-T2 comment (DesignBridge.java:701-715):

> “kit blocks never go through the chunk mesher, so their blocks.json PNG binding is unreachable; resolveModelMaterials applies the strata.materials.v1 SIDECAR first and boxmodels/materials/cedar_canopy_plate.json binds 6b5436 -> cut_timber_deck, so every drawn canopy plate is a TIMBER DECK while cedar_canopy_plate_surface.png sits baked in the atlas, unused.”

An observability API replicates the tree without applying it (`materialPrecedenceReport`, DesignBridge.java:752-803, `MaterialPrecedence` :717-739, `wonChannel ∈ {sidecar, blockBinding, fallbackBlock3}`).

### 3.3 Overrides and adjacent paths

* **Mob/entity path:** `MobRenderer` sets `designBridge.flatColors = true` (MobRenderer.java:91-92); `appendFace` then swaps in the flat-color tile `Atlas.solidFlatLayer(cuboid.material)` when one exists (DesignBridge.java:2231-2236) — mobs/bosses render LUT palette colors, not textures.
* **Flora organic meshes:** per-triangle `textureLayerAny(triTexture)` → nearest non-emissive palette flat tile → block-3 side layer (FloraMesh.java:148-170). The manifest is currently **empty** (`flora/_manifest.txt` is all comment — R20.2 converted the four organic species to boxmodel props), so `FloraMesh.loadAll` loads 0 meshes; the four `flora/*.json` files on disk are retired reference copies.
* **Icons:** kit slot icons and CUBE item icons draw `def.layerTop/layerSide` — channel (a) (KitApp.java:866-868; ItemIcons.java:54-58). RmlUi inventory icons are a separate captured-art channel (`tex/items/<key>.png`, RmlUi.java:488-507).
* **CWD shadowing (merge-fixed):** a local `blocks.json`/`materials.txt`/`boxmodels/materials/` overrides the shipped data but all three now MERGE instead of shadow (BlockRegistry.java:45-103 + trimmed-save quarantine; Atlas.java:1474-1518 “custom stems first … then every shipped stem”; DesignBridge.java:634-699 “CWD manifests keep winning per key … classpath stems are added only for keys absent”).

### 3.4 Measured winner census (6705 boxmodel cuboids)

| Winner | Cuboids | Notes |
|---|---|---|
| sidecar | **1306** | 1198 resolved via channel (c) materials.txt layers, 108 via channel (a) uniform-png layers |
| blockBinding | **5399** | LUT material → anchor block layers |
| fallbackBlock3 | **0** | every material stem resolves — no silent block-3 fallback anywhere |
| dead sidecar slots | **0** | all 381 slots match ≥1 cuboid |

---

## 4. Kit-vs-mesher mismatch table (renderType-3 dual assets)

Blocks that are **both** a world block (blocks.json paint contract → shows in icons/crack/prepass) and a kit-drawn boxmodel. “Designed texture” = the blocks.json png contract (the chunk-mesher/icon channel); “kit draws” = what the kit lane actually paints (sidecar stems, plus `(binding)` = block-binding anchor).

| Block (id) | Designed texture (blocks.json) | Kit lane draws | Which channel won | Mismatch? |
|---|---|---|---|---|
| cedar_canopy_plate (169) | cedar_canopy_plate_surface | cedar_canopy_plate_surface ×1 | sidecar | **NO — aligned** (ENG-T2 repoint, was cut_timber_deck) |
| bramble_vine (170) | bramble_vine_surface | bramble_vine_surface ×7 | sidecar | NO — aligned |
| abyssal_kelp (182) | abyssal_kelp_surface | abyssal_kelp_surface ×2 | sidecar | NO — aligned |
| cloud_moss (187) | cloud_moss_surface | cloud_moss_surface ×1 | sidecar | NO — aligned |
| charter_lamp (192) | warm_lantern_glass | warm_lantern_glass ×2 (glass) + brushed_brass ×2 (frame) | sidecar | partial — glass agrees, frame deliberately brass |
| mirror_panel (185 → mirror_panel_floor) | mirror_panel | mirror_reflector pane + brushed_brass ×4 + shadow_steel | sidecar | **YES** — pane art differs from the block contract (mirror_panel vs mirror_reflector) |
| mirror_panel_upright (232) | mirror_reflector | brushed_brass ×4 + **(binding)spire_ceramic pane** | blockBinding for the pane | **YES — defect candidate D1** |
| grid_lamp (190) | warm_lantern_glass | shadow_steel + foundry_riveted_steel ×4 + **(binding)relay_pylon lamp head** (#ffb830) | blockBinding for the head | **YES — defect candidate D2** |
| grid_lamp_off (191) | loom_optic_socket | shadow_steel + foundry_riveted_steel ×4 + wet_soot_recess lens (#1a1a1c) | sidecar | cosmetic — dark lens intended, but icon/world differ |
| cooled_ingot (176) | cooled_ingot_top / cooled_ingot_side | cast_iron_plate ×6 + shadow_steel ×1 (all cuboids sidecar-bound) | sidecar | **YES** — dedicated ingot art never draws in-world, icons only |
| buried_conduit (189) | cast_concrete_brut | foundry_riveted_steel ×5 + shadow_steel | sidecar | YES — icon vs world differ |
| mag_rail_plate (188) | cast_iron_plate | shadow_steel + foundry_riveted_steel ×2 + (binding)relay_pylon ×3 (#ffb830 rail cells) | sidecar/binding | YES — icon vs world differ |
| sluice_gate_steel (171) | (procedural paint) | shadow_steel ×2 + foundry_riveted_steel ×3 + brushed_brass | sidecar | cosmetic — no png contract to violate |
| coolant_pipe (177) | (procedural paint) | shadow_steel ×4 + brushed_brass + pressure_glass | sidecar | cosmetic |
| brass_gimbal_block (230) | (procedural paint) | brushed_brass ×6 + shadow_steel | sidecar | cosmetic |

Cross-family sidecar rebinds in the wider kit corpus (all resolve; intent vs defect flagged in §6): `cut_timber` over spire_ceramic on the pale lobes of flora_conduit_mycelium_column_2/3 (#eae6df), `abyssal_chitin` on litho_siphon_glass_chimney_2/3, `ash_soil` over cast_iron_plate on litho_slag_dendrite_spire_2/3, `cinder_glass`/`cast_concrete_brut`/`cast_iron_plate`/`brushed_brass` on the litho/anomaly caps and frames. The 49 wpn_* manifests and the vanguard sidecar are intentional dedicated-weapon/vanguard rebinds (1078 + 24 cuboids).

---

## 5. Prior-fix verification (R28 + the ENG-T2 repoint)

| Fix | Evidence (file:line) | Verdict |
|---|---|---|
| **Trunk blocks out of the cutout pass** (ids 214/215/219/221/222 reclassified opaque) | blocks.json: buttress_cedar_root id 214 — `"opaque": true` :7152, `"cutout": false` :7168, id :7170; iron_pine_trunk id 215 — opaque :7176, cutout :7192, id :7194; tuning_fork_vane id 219 — opaque :7281, cutout :7301, id :7302; copper_busbar_outcrop id 221 — opaque :7335, cutout :7355; slag_crystal_spire id 222 — opaque :7363, cutout :7379, id :7382. Pinned live by R28Checks.java:182-185 (`!Blocks.cutout(214..222) && Blocks.occluder(215) && Blocks.opacity(215)==15`), leaves stay cutout :186-187 (ids 7/46/80 are `cutout: true`, opaque false). Sway predicate now real: Mesher.java:212-215 `r28Sways = var5.cutout && renderType==0 && (!solid || key.endsWith("_leaves")…)` | **VERIFIED** |
| **Rift banyan trunk: cinder_glass → obsidian** | structures/tree_rift_helix_banyan_xl.json:13-14, _l.json:165-166, _m.json:165-166 — `"alias":"obsidian","texture":"obsidian"`; zero `cinder_glass` occurrences in any tree_* structure (grep: only litho_siphon_glass_chimney/litho_slag_dendrite_spire/anomaly_prism_lattice_arbor use cinder_glass, as glass caps — legitimate). Resolution path: StructureLoader.java:461-497 (texture→`AssetRegistry.blockKeyForTexture`→`Blocks.idOf`, unresolved = hard REJECT, Rule 19). Target block `obsidian` id 33, paint "chaos", `"opaque": true` blocks.json:1149/1156 — opaque trunk, no translucency. Pinned by R28Checks.java:201-205 (“is OBSIDIAN, not translucent cinder glass”) | **VERIFIED** |
| **POM shift halved (0.045 → 0.022)** | shaders/chunk.frag:247 `pomUV = vUV - dir * (h0 * 2.0 - 1.0) * 0.022 * pomFade;` — git diff HEAD shows `- … 0.045 …` → `+ … 0.022 …` (halved). Pinned by R28Checks.java:75-76 (“POM texel budget halved for 16px pixel art (0.045 -> 0.022)”) | **VERIFIED** |
| (Bonus, same TX round) kit sway softened + mag-rail rigid; prepass wind sync; kit lane depth | Renderer.java:139 `KIT_SWAY_AO_MARKER = 2.4F` (was 3.0), mag-rail rigid Renderer.java:1120 area (R28Checks.java:188-190); prepass.vert wind uniforms (R28Checks.java:191-196); kit lane in prepass (R28Checks.java:197-198); crack overlay POM-off `uPom 0.0` (R28Checks.java:199-200) | VERIFIED |
| (Older, prerequisite) cedar_canopy_plate sidecar repoint (the “foliage renders as planks” original) | boxmodels/materials/cedar_canopy_plate.json:8-9 — `#6B5436 → cedar_canopy_plate_surface` (note names the old `cut_timber_deck` binding) | **VERIFIED** |

---

## 6. Candidate defects

* **D1 (real, kit-path mispaint class):** `mirror_panel_upright` (block 232, png contract `mirror_reflector`, blocks.json id :7382 area) — the pane cuboid `#eae6df` (12×12×2, the mirror face) has **no slot** in `boxmodels/materials/mirror_panel_upright.json` (only `#C79A4B→brushed_brass`), so it falls to blockBinding: lumen_white → `spire_ceramic` (spire_ceramic block 125 tile). The upright mirror pane renders **white ceramic, not mirror reflector** — while the floor variant correctly sidecar-binds `#eae6df→mirror_reflector` (mirror_panel_floor.json). Fix shape: add `{"color":"#EAE6DF","texture":"mirror_reflector"}` to the upright manifest.
* **D2 (real, kit-path mispaint class):** `grid_lamp` (block 190, png contract `warm_lantern_glass`) — the lit lamp-head cuboid is `#ffb830` (exact LUT `hv_arc_amber`), which has **no slot** in `boxmodels/materials/grid_lamp.json` (only the two frame colors), so it draws the **relay_pylon** tile via blockBinding instead of warm_lantern_glass. Inconsistent with `charter_lamp`, whose sidecar correctly binds its glass `#e8a020→warm_lantern_glass`. Fix shape: add a `#FFB830` slot (→ warm_lantern_glass, or arc_conduit_core for the emissive read) to the grid_lamp manifest.
* **D3 (cosmetic, icon-vs-world):** `cooled_ingot` (176): the dedicated `cooled_ingot_top/side` art draws **only in icons/crack paths**; every in-world cuboid is sidecar-bound to cast_iron_plate/shadow_steel. Same class (weaker): buried_conduit, mag_rail_plate, mirror_panel (pane), grid_lamp_off.
* **D4 (dead delivered art):** `vanguard_core/mech/plate/shell` are baked via materials.txt and asserted by HeadlessTest (10534-10538) but consumed by **nothing** — the delivered `vanguard_base_rig.json` manifest binds only `#8C8982→vanguard_visor` and `#C79A4B→vanguard_brass`; the rig's other 49 cuboids draw soot_basalt_masonry (14), cast_iron_plate (30), relay_pylon (2), optic_cyan (3) via blockBinding. The WO2 §0 doctrine names exactly this “delivered stems with no binding” silent class; either extend the manifest or retire the four PNGs.
* **D5 (review):** `flora_conduit_mycelium_column_2/3` bind the pale `#eae6df` lobes to `cut_timber` (raw timber-brown on a white-authored fungal part) and `#b54a26` to `conduit_trim`. Plausible accent art, but it is the closest living relative of the original “foliage renders as planks” bug — worth an art-bible ruling.
* **D6 (minor, UI):** `rmlui_prod/tex/div-amber.png` / `div-teal.png` — shipped, staged, manifested, referenced by no document (see §2).
* **D7 (latent, not live):** `textureLayerAny` returns -1 for any non-uniform png block stem (e.g. `buttress_cedar_log`, `cut_timber_deck`, `hex_bench_basalt`, `spire_ceramic_tile`, multi-face `cooled_ingot_top`) — those stems are invisible to the kit sidecar channel even though they are real art. Any future sidecar naming them silently falls to blockBinding. (All 381 current slots avoid this trap — verified: zero unresolvable stems.)

**Precedence verdict:** one ordering, consistently implemented and now observable: mesher = blocks.json only; kit = sidecar (via materials.txt-then-uniform-png lookup) > blocks.json anchor block > block 3; mobs = flat palette colors override all. No fallbackBlock3 hits, no dead sidecar slots, no dangling texture references; the only true mispaint-class residues are D1/D2 (missing sidecar slots on two kit props) and the dead vanguard quartet D4.

*Cross-validation: independent recomputation matches the prior G-audit evidence (evidence/audit/raw/G_texture_binding.txt, G_texture_channel_stats.txt “ch3 only: 7 […spillway×3, vanguard×4]”, G_sidecar_vs_block.txt 4-agree/10-disagree, G_rt3_sidecar_mismatch.txt 54 rt3 blocks).*
