# W3 SIDECAR SLOT FIX — kit-vs-mesher mispaint pair (R28 VERIFY & COMPLETE)

Agent: **A4b (SIDECAR SLOT FIX)** · Scope owned: the two `strata.materials.v1` manifests below + pin checks in `src/main/java/bf/debug/R28Checks.java`. Nothing else touched. No commit made.

Fixes the two kit-vs-mesher paint defects found by the W3 textures audit
(`evidence/r28_verify/w3_textures_report.md` §4 rows 131-132 / §6 **D1, D2**).

---

## 1. Root cause

The kit lane (renderType-3 props drawn through `DesignBridge.appendModel`) never goes
through the chunk mesher, so a boxmodel cuboid resolves its atlas layer via
`DesignBridge.resolveModelMaterials` (DesignBridge.java:1935-1963):

```
1. SIDECAR  materialManifests[model.key][cuboid.hexColor] -> Atlas.textureLayerAny(stem)   WINS
2. else     materialBlockKey(hexMaterial(color)) -> HEX_PALETTE anchor block -> def layers
3. else     block 3
```

Both models shipped a cuboid face colour with **no sidecar slot**, so resolution fell
through to the `HEX_PALETTE` LUT anchor block (DesignBridge.java:68-81) while the chunk
mesher draws the blocks.json `paint:"png"` contract for the same block id — a visible
mispaint (and a palette fall-through, exactly the "wrong texture" class the audit flagged):

| Model | Cuboid colour | Sidecar had slot? | Step-2 fall-through (before) | blocks.json contract for the block id (mesher draws) |
|---|---|---|---|---|
| `mirror_panel_upright` (block id **232**) | `#eae6df` — the 12x12x2 pane (mirror_panel_upright.json cube 5) | **no** (only `#C79A4B -> brushed_brass`) | `lumen_white -> spire_ceramic` (block 125 png tile) — **white ceramic pane** | `mirror_reflector` (blocks.json:7738) |
| `grid_lamp` (block id **190**) | `#ffb830` — the 8x8x2 lit head (grid_lamp.json cube 6) | **no** (only `#22252A`/`#3A3F45` frames) | `hv_arc_amber -> relay_pylon` (block 119 procedural machine_glow tile) — **relay-pylon head** | `warm_lantern_glass` (blocks.json:6454) |

Both intended stems exist in the atlas materials.txt bank (`mirror_reflector` line 6,
`warm_lantern_glass` line 5 — channel (c)), so a sidecar slot naming them resolves through
`Atlas.textureLayerAny` and the kit path now binds the SAME texture the mesher binds for
the underlying block id. Corroborating pattern: `mirror_panel_floor`'s sidecar already binds
`#EAE6DF -> mirror_reflector`, and `charter_lamp`'s sidecar binds its lit glass
`#E8A020 -> warm_lantern_glass` — the two added slots follow those exact precedents.

## 2. Exact JSON diff added

`src/main/resources/boxmodels/materials/mirror_panel_upright.json` (+1 slot, schema/key
order identical to the neighbouring `mirror_panel_floor.json` manifest):

```diff
   "slots": [
     {
       "color": "#C79A4B",
       "texture": "brushed_brass",
       "textureAsset": "brushed_brass",
       "target": "block"
-    }
+    },
+    {
+      "color": "#EAE6DF",
+      "texture": "mirror_reflector",
+      "textureAsset": "mirror_reflector",
+      "target": "block"
+    }
   ]
```

`src/main/resources/boxmodels/materials/grid_lamp.json` (+1 slot, appended after the two
frame slots):

```diff
     {
       "color": "#3A3F45",
       "texture": "foundry_riveted_steel",
       "textureAsset": "foundry_riveted_steel",
       "target": "block"
-    }
+    },
+    {
+      "color": "#FFB830",
+      "texture": "warm_lantern_glass",
+      "textureAsset": "warm_lantern_glass",
+      "target": "block"
+    }
   ]
```

No existing slot removed or renamed; the two boxmodel geometry JSONs untouched; both stems
are genuinely in the atlas (no `blocks.json`-stem substitution was needed — the blocks.json
binding for block 232 IS `mirror_reflector` and for block 190 IS `warm_lantern_glass`).

## 3. Expected vs actual texture, before/after

| Face | Expected (mesher/blocks.json) | Actual BEFORE (kit lane) | Actual AFTER (kit lane) |
|---|---|---|---|
| mirror_panel_upright pane `#eae6df` | `mirror_reflector` (atlas layer 517) | `spire_ceramic` (block 125 tile) — step-2 blockBinding | `mirror_reflector`, sidecar layer 517, applied layerTop/Side/Bottom = 517 |
| grid_lamp lit head `#ffb830` | `warm_lantern_glass` (atlas layer 516) | `relay_pylon` block 119 procedural tile (stem `null` — procedural paint) — step-2 blockBinding | `warm_lantern_glass`, sidecar layer 516, applied layerTop/Side/Bottom = 516; equals charter_lamp's glass layer 516 |

## 4. Verification

1. `cd /home/z/my-project/blockforge && JAVA_HOME=/tmp/jdkdl/jdk-21.0.13.1+2 sh scripts/r23/compile_only.sh`
   -> `compile OK (errors in stderr file: 0, warnings: 0)` (both after the JSON fix and after the pin-check code).
2. Headless battery after the sidecar fix, before pins:
   `=== HEADLESS TEST: 2403 passed, 0 failed ===` — baseline 2403/0 stayed green.
   The materials-manifest validation check accepted the new slots:
   `PASS  part1: every strata.materials.v1 color slot binds a texture layer (32/32)` (was 30/30 across the 15 kit manifests; +2 = the two added slots, both resolve).
   `[designbridge] 75 strata.materials.v1 manifests loaded` (unchanged — no new manifest files).
3. Headless battery after adding the 2 pins to R28Checks.java:
   `=== HEADLESS TEST: 2405 passed, 0 failed ===` (2403 + 2 new pins).

Pin check output (bf.debug.HeadlessTest, R28Checks W3S section — drives the live
DesignBridge load + sidecar lookup + `Atlas.textureLayerAny`, i.e. the same resolution
path `resolveModelMaterials` applies at load, via the ENG-T2 `materialPrecedenceReport`
observability API plus the per-cuboid layers actually applied):

```
PASS  r28 w3s: mirror_panel_upright pane #eae6df draws mirror_reflector (block 232's png contract, was the spire_ceramic palette anchor) [won=sidecar layer 517, old binding spire_ceramic]
PASS  r28 w3s: grid_lamp lit head #ffb830 draws warm_lantern_glass (block 190's png contract, was the relay_pylon palette anchor) [won=sidecar layer 516, old binding null, charter_lamp glass layer 516]
```

("old binding null" for the lamp head = the relay_pylon anchor block binds procedural
`machine_glow`/`metal` paints, no png stem — that procedural tile is what used to draw.)

## 5. Pin names (2, in `R28Checks.run()`, "W3S" section)

1. `r28 w3s: mirror_panel_upright pane #eae6df draws mirror_reflector (block 232's png contract, was the spire_ceramic palette anchor)`
2. `r28 w3s: grid_lamp lit head #ffb830 draws warm_lantern_glass (block 190's png contract, was the relay_pylon palette anchor)`

Each pin asserts BOTH (a) the precedence winner is `sidecar` with the intended stem and
layer, and (b) the parsed model's `#eae6df` / `#ffb830` cuboid actually carries that layer
on top/side/bottom after `loadAll()`; pin 2 additionally asserts layer parity with
charter_lamp's sidecar-bound `warm_lantern_glass` glass (the intended-pattern witness).

## 6. Files changed

- `src/main/resources/boxmodels/materials/mirror_panel_upright.json` (+6 lines)
- `src/main/resources/boxmodels/materials/grid_lamp.json` (+6 lines)
- `src/main/java/bf/debug/R28Checks.java` (header doc W3S entry + the 2-pin W3S section)

Nothing else; no commit; no processes started or killed.
