# R28 VERIFY & COMPLETE — W2 ICON STAGING FIX (agent A3b, retry session)

Date: 2025-12-22 · Owner lane: A3b ICONS · Scope: the 22 defect-candidate keys from
`w2_icons_report.md` (D1: 12 tier tools, D2: 10 weapons.json families). 0 failed at every
verify gate. This retry session inherited a partially-complete attempt (painter script +
staged PNGs + items.json bridge + pins already in the tree, report missing); the retry's
work was an independent re-verification of every link in the chain, the provenance proofs
(twin identity, painter determinism, zero-drift analysis), the contact sheet, and this report.

## 1. Pipeline findings (how icons are made + how the UI asks for them)

- **Painter lineage**: `scripts/capture_item_atlas.py` (R22 G4) captures real models/glyphs
  with the exact engine math; `scripts/r25_paint_eco_icons.py` paints registry-palette
  glyphs. The new painter `scripts/r28_verify/paint_w2_icons.py` ports BOTH techniques
  verbatim:
  - **tools** → the `ItemIcons.glyph()` 2D shape law (`ItemIcons.java:494-516`: `handle()`
    + `box()` at the exact authored coordinates) with the engine tier palette
    (`ItemIcons.java:486-490`, tier table `WOOD{0.48,0.35,0.22} STONE{0.42,0.42,0.46}
    COPPER{0.72,0.47,0.29} IRON{0.58,0.58,0.62} DIAMOND{0.62,0.88,1.0}`, accent = base+0.2
    clamped) — the same provenance as the released `copper_pickaxe/axe/shovel.png` glyphs.
  - **weapons** → the `ItemIcons.projectModelInto` port (yaw 0, iso 30°, face shading
    top 1.15+0.03 / left 0.62 / right 0.40, painter sort) capturing each family's **mk1
    boxmodel** via the `WEAPON_MODEL_PREFIX` law (`ItemIcons.java:24-45`) with the
    `resolve()` mk1 spellings (`<prefix>_mk1` then `<prefix>_mk1_copy`) — the same
    provenance as the released `cutter_blade.png`.
- **UI key path (READ-ONLY confirm)**: craft rows put the recipe's NUMERIC output id in
  `m.put("icon", r.outId)` (`Screens.java:769`), details panel `craft.detailIcon`
  (`Screens.java:796`), ingredient rows `im.put("icon", e.getKey())` (`Screens.java:811`),
  inventory rows via `bindInventory` (`Screens.java:310`); the RML document renders them
  through `RmlUi.iconPath(int)` (`RmlUi.java:527`, called at `RmlUi.java:776/832/876`,
  held ghost `1243`) → `iconPathByItemId`, built by `buildIconIndex()`
  (`RmlUi.java:447-483`) walking `ItemRegistry.get().def(id)` for id 0..59999, then the
  block branch; each def resolves through `iconPathForKey(def.key)` → **the PNG must be
  `src/main/resources/rmlui_prod/tex/items/<registry_key>.png`** (`RmlUi.java:488-498`).
- **D1 root cause (why tools were invisible)**: the 12 tier tools lived only in
  `Tools.java`'s static table, so `ItemRegistry.defs` had no entries at ids 1000-1015 →
  `buildIconIndex`'s walk skipped them entirely (double-broken: no PNG either).
- **D2 root cause**: weapons.json ids 5000-5009 WERE walked (defs exist) but no staged PNG
  → `iconPathForKey` returned "" → iconless slot.
- **Fix routing**: `buildIconIndex` lives in `RmlUi.java` = FORBIDDEN lane, so no third
  `Tools.all()` walk was possible. The audit's alternative (its §5-D1 "or items.json
  entries") was taken: **display-only entries in `items.json`** land the 12 tools in
  `ItemRegistry.defs` (because `ItemRegistry.parse()` line 175-176 assigns
  `Tools.idOfKey(key)` when > 0) so the existing defs walk binds ids 1000-1015.

## 2. The 22 keys staged + provenance

All at `src/main/resources/rmlui_prod/tex/items/<key>.png`, 64x64 PNG-24+alpha
(IHDR verified: 8-bit truecolor, color type 6, ALL 22 OK). Staged set grew 362 → 384 PNGs.

**D1 — 12 tier tools** (ids: wooden 1000-1002, stone 1004-1006, iron 1008-1010,
diamond 1012-1014; swords 1003/1007/1011/1015 were already staged):
`wooden_pickaxe wooden_axe wooden_shovel stone_pickaxe stone_axe stone_shovel
iron_pickaxe iron_axe iron_shovel diamond_pickaxe diamond_axe diamond_shovel`

**D2 — 10 weapons.json families** (ids 5000-5009), each proven to a real mk1 boxmodel:
`kinetic_rim_caster`(wpn_rim_caster_mk1) `seam_pinner`(wpn_seam_pinner_mk1)
`induction_arc_bola`(wpn_arc_bola_mk1_copy) `crucible_vacuum_forge`(wpn_vacuum_forge_mk1)
`hydraulic_anvil_clamp`(wpn_anvil_clamp_mk1_copy) `cavitation_implosion_bell`(wpn_cavitation_bell_mk1_copy)
`ballast_winch_pendulum`(wpn_ballast_pendulum_mk1_copy) `heliostat_prism_loom`(wpn_prism_loom_mk1)
`harmonic_gyro_vane`(wpn_gyro_vane_mk1_copy) `fold_axis_singularity`(wpn_fold_frame_mk1_copy)

**Provenance proofs (run this session)**:
- **Canon-twin identity**: the 3 released families' captures are BYTE-IDENTICAL to the
  released item-key twins — `kinetic_rim_caster` == `cutter_blade`, `seam_pinner` ==
  `arc_pike`, `hydraulic_anvil_clamp` == `breaker_maul` (sha256 equal, 0 differing px).
  The painter reproduces the R22 atlas pipeline bit-for-bit.
- **Determinism**: re-ran `paint_w2_icons.py` end-to-end — all 22 PNGs byte-identical
  before/after (deterministic painter; the staged bytes ARE the script's output).
- **Glyph geometry**: ASCII silhouette dumps show `wooden_pickaxe` == `copper_pickaxe`
  shapes (same `ItemIcons.glyph` box law, tier palette only) — matches the released set.
- **No duplicates**: all 22 files hash-distinct (induction_arc_bola vs
  fold_axis_singularity share coverage % by coincidence, not bytes).
- **Contact sheet**: `evidence/r28_verify/captures/w2_icon_contact_sheet.png`
  (25 cells: the 22 new + the 3 canon twins).

## 3. Per-file pixel stats (64x64 = 4096 px)

| key | solid px | coverage | mean alpha | colours |
|---|---|---|---|---|
| wooden_pickaxe | 859 | 20.97% | 53.5 | 4 |
| wooden_axe | 601 | 14.67% | 37.4 | 4 |
| wooden_shovel | 661 | 16.14% | 41.2 | 4 |
| stone_pickaxe | 859 | 20.97% | 53.5 | 4 |
| stone_axe | 601 | 14.67% | 37.4 | 4 |
| stone_shovel | 661 | 16.14% | 41.2 | 4 |
| iron_pickaxe | 859 | 20.97% | 53.5 | 4 |
| iron_axe | 601 | 14.67% | 37.4 | 4 |
| iron_shovel | 661 | 16.14% | 41.2 | 4 |
| diamond_pickaxe | 859 | 20.97% | 53.5 | 4 |
| diamond_axe | 601 | 14.67% | 37.4 | 4 |
| diamond_shovel | 661 | 16.14% | 41.2 | 4 |
| kinetic_rim_caster | 1377 | 33.62% | 85.7 | 20 |
| seam_pinner | 1125 | 27.47% | 70.0 | 23 |
| induction_arc_bola | 1299 | 31.71% | 80.9 | 24 |
| crucible_vacuum_forge | 1340 | 32.71% | 83.4 | 20 |
| hydraulic_anvil_clamp | 1290 | 31.49% | 80.3 | 16 |
| cavitation_implosion_bell | 1667 | 40.70% | 103.8 | 22 |
| ballast_winch_pendulum | 1041 | 25.42% | 64.8 | 18 |
| heliostat_prism_loom | 1324 | 32.32% | 82.4 | 15 |
| harmonic_gyro_vane | 674 | 16.46% | 42.0 | 16 |
| fold_axis_singularity | 1299 | 31.71% | 80.9 | 18 |

No icon is fully transparent or flat: min coverage 14.67% (>= 3% pin), min colours 4
(>= 3 pin); tool glyphs carry the engine's 4-shade law (base fill + 0.55x bottom edge on
head and handle), weapon captures carry 15-24 shades (3-face lighting). Tier palettes
read correctly per tier (wooden avg RGB ~ (122,93,63), iron ~ (144,144,153), diamond ~
(153,206,224), weapons dark-foundry metal per their boxmodels).

## 4. Wiring (D1 registry bridge) — file:line + zero-drift proof

`src/main/resources/items.json:110-205` — 12 new `category:"TOOL"` entries
(e.g. `"key":"wooden_pickaxe","name":"Salvaged Seam Pick","category":"TOOL",
"maxDurability":60,"paintBase":"#7a5938","paintAccent":"#ad8c6b"`). Wiring chain:
`ItemRegistry.parse()` (`ItemRegistry.java:120-188`) line 175-176 assigns
`Tools.idOfKey(key)` → the 12 defs land at ids 1000-1015 → `buildIconIndex`'s
`ItemRegistry.get().def(id)` walk (`RmlUi.java:449-462`) now asks
`iconPathForKey("wooden_pickaxe")` → staged PNG. Recipe rows chain end-to-end: all 12
tools verified craftable outputs in `recipes.json` (12/12) → craft list row icon,
`craft.detailIcon`, ingredient icons, inventory rows, held ghost.

**Zero-drift proof (the bridge must be icon-presence only)**:
- `category`: def → TOOL; pre-fix fallback → Tools.kind != SWORD → TOOL. Same.
- `maxStack`: def (no stack field + TOOL → 1, `ItemRegistry.java:130/262-264`) vs
  fallback 1. Same (pin asserts == 1).
- `maxDurability`: items.json values 60/130/250/800 equal the `toolDurability` block +
  `ItemRegistry.java:270-283` fallback map. Same (pin asserts the tier values).
- `name`: items.json strings byte-equal `Tools.name()` (e.g. "Salvaged Seam Pick" = both).
  Same.
- `weapon`: no weapon field → null; pre-fix tools never had weapon stats. Same.
- **In-game hotbar glyph colors**: `ItemIcons.glyph()` (`ItemIcons.java:475-490`) reads
  def paintBase/paintAccent WHEN PRESENT else the tier fallback — the bridge hexes ARE
  the tier fallback values, quantized identically (WOOD 0.48/0.35/0.22 → #7a5938,
  STONE → #6b6b75, IRON → #93939e, DIAMOND → #9ee0ff; accents = base+0.2 → #ad8c6b /
  #9e9ea8 / #c6c6d1 / #d1ffff), so the immediate-mode hotbar renders the SAME colors
  before and after. The only behavior change is the icon-index walk finding the defs —
  exactly the intended fix.

## 5. Battery pins added (R28Checks.java:297-428, all named `r28 w2ic`)

1. `r28 w2ic (D1): the 12 tier tools stage PNG icons named by their exact registry keys` —
   `R28Checks.java:351-352` (iconPathForKey(key) == "tex/items/<key>.png", 12/12)
2. `r28 w2ic (D1): tool ids 1000-1015 live in ItemRegistry.defs via the items.json bridge
   so buildIconIndex walks them` — `R28Checks.java:353-354` (def(id) found, key match,
   resolver non-empty — the exact walk rule of `RmlUi.java:449-461`)
3. `r28 w2ic (D1): the tool bridge is icon-presence only` — `R28Checks.java:355-356`
   (TOOL cat / stack 1 / tier durability / Tools.name / no weapon stats / tier paint)
4. `r28 w2ic (D2): the 10 weapons.json family keys stage PNG icons at the resolver path`
   — `R28Checks.java:377-378`
5. `r28 w2ic (D2): the 10 weapon family ids (5000+) chain icon paths through the
   ItemRegistry defs walk` — `R28Checks.java:379-380` (resolve(key) ≥ 5000, def key match)
6. `r28 w2ic: the headless icon-index build now covers the fix (>= 383)` —
   `R28Checks.java:384-386` (`RmlUi.headlessResolvedIconCount()` mirror of the boot
   `buildIconIndex`; measured **383** = 361 + 12 tools + 10 weapons)
7. `r28 w2ic: all 22 new PNGs are real 64x64 icons (coverage >= 3%, >= 3 shaded colours)`
   — `R28Checks.java:418-419` (ImageIO headless decode of the classpath bytes, bad=0)
8. `r28 w2ic: all 22 new PNGs are listed in rmlui_prod/MANIFEST.txt` —
   `R28Checks.java:427-428` (packaged-build staging parity, 22/22 — the manifest lines
   were appended, e.g. `rmlui_prod/tex/items/wooden_pickaxe.png` at MANIFEST.txt:400,
   `kinetic_rim_caster.png` at :251)

## 6. Battery before / after

| gate | result |
|---|---|
| compile (270 files, `scripts/r23/compile_only.sh`) | 0 errors, 0 warnings |
| battery BEFORE this retry (task brief baseline) | 2444 passed / 0 failed |
| battery AFTER (this session, final of 3 runs) | **2444 passed / 0 failed** |
| w2ic pins | **8/8 PASS** |
| headless icon-index count | 361 → **383** (boot log will print 383 in windowed mode) |
| chain re-audit of the audit's own 436-key CSV (`w2_icon_manifest.csv`) | unresolvable keys now = exactly the **53 accepted-by-design eggs**; non-egg unresolvable = 0 |

## 7. Files touched (owned lane only)

- `src/main/resources/rmlui_prod/tex/items/` — 22 new PNGs (+22 manifest lines in
  `rmlui_prod/MANIFEST.txt`)
- `scripts/r28_verify/paint_w2_icons.py` — the painter (owned path, was left by the
  interrupted attempt; re-run this session, byte-stable)
- `src/main/resources/items.json` — 12 display-only TOOL entries (lines 110-205)
- `src/main/java/bf/debug/R28Checks.java` — the 8 `r28 w2ic` pins (lines 297-428)
- `evidence/r28_verify/w2_icon_fix.md` (this report) +
  `evidence/r28_verify/captures/w2_icon_contact_sheet.png`

## 8. BLOCKED / out of scope

- **buildIconIndex itself** (`RmlUi.java:447-483`) is a FORBIDDEN file for this lane —
  the audit's preferred "third walk `for Tools.Def t : Tools.all()`" was NOT possible;
  routed through the items.json bridge instead (the audit's own alternate fix; the defs
  walk now covers the tools with zero RmlUi changes).
- `RmlUi.java`, `Screens.java`, `GLGate.java`, `InputController.java`, `AnimRuntime.java`,
  `BoxmodelMob.java`, `.cpp` files — untouched (verified by git status; no commits made).
- **53 egg keys** remain unstaged — D3 accepted-by-design (bestiary badge fallback law,
  `R25Checks.java:190-195`); zero egg art exists and the alias law cannot rescue by
  design. Flagged, not fixed (campaign law).
- Orphan `air.png` (D4 trivia) left as-is — unreachable (block id 0 skipped), harmless.
- No windowed/graphics run, no process kills, no git commit — per lane orders.
