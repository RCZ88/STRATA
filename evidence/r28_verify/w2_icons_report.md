# W2 ICON PIPELINE AUDIT — R28 VERIFY & COMPLETE (agent A3 ICONS)

Date: 2025-12-22 · Mode: RESEARCH + REPORT ONLY (no files modified except this report + `w2_icon_manifest.csv`)
Scope: enumerate every registry key the UI can display, resolve each to its renderable, verify the
staged-file/resolver-key chain has zero mismatches. Working tree: `/home/z/my-project/blockforge` (Java 21, `bf.*`).

---

## 1. Key list source + total count — 436 keys

Authoritative enumeration (every key the UI can display, per the code that feeds the screens):

| Registry | Source | Keys | Kinds |
|---|---|---|---|
| BlockRegistry | `src/main/resources/blocks.json` (242 defs, ids 0–241, no gaps, no dup keys; max id 241 < Law-L2 ceiling 255 **OK**) | 241 walked (id ≥ 1; id 0 `air` excluded by resolver walk) | 206 `block` + 35 `machine` (incl. the 16 `mach_*` ids 193–208) |
| ItemRegistry (items.json) | `src/main/resources/items.json` → `bf/game/ItemRegistry.parse()` (ids ≥ 1100, or tool id via `Tools.idOfKey`) | 60 entries | 51 `item` + 9 `tool` (ids 1000–1020: 5 swords + copper_pickaxe/axe/shovel + reshape_chisel) |
| Tools | `bf/game/Tools.java:86-108` static block — 21 hardcoded defs (ids 1000–1020) | 12 additional tools not present in items.json | 12 `tool` |
| ArmorRegistry | scans `boxmodels/armor_*.json` (72 files) → regex `^armor_(.+)_mk[123]_(head|chest|legs|boots)$` minus `armor.json` `broken[]` (`ArmorRegistry.java:154-237`) | 60 registered pieces (ids 3000+; 12 files excluded: 10 `*_copy`, `armor_charter_shift_mk3`, `armor_kiln_breaker_bulwark*` — all fail regex and/or broken list) | 60 `armor` |
| EggRegistry | `EggRegistry.java:38-54`: `egg_mob_` × Mob.Kind (31, HUSK_KING excluded) + `egg_boss_` × `MobManager.bossIds()` (9) + `egg_structure_` × 9 LANDMARK_KEYS + 4 builtin `/templates/*.json` (ids 2000+) | 53 | 31 `egg_mob` + 9 `egg_boss` + 13 `egg_structure` |
| Weapons | `src/main/resources/weapons.json` → `ItemRegistry.registerStrataWeapons()` (ids 5000–5009; no key overlap with items.json) | 10 | 10 `weapon` |

**TOTAL: 436 distinct keys.** (UI consumers verified: inventory rows `Screens.java:526`, crafting rows
`758`, ingredient rows `800`, codex cards `1125`/mob cards `1152`, `craft.detailIcon` `785`, held ghost
`RmlUi.java:1240` — all push NUMERIC item ids through `iconPath(id)`; the id→key side is the registries above.)

## 2. Resolver key function (the W2.5 contract) — quoted

`bf/ui/rml/RmlUi.java:488-498` — **the icon file MUST be named exactly `<registry key>.png`** under `rmlui_prod/tex/items/`:

```java
/** R25 (W-A): one registry key -> staged icon path ("" when unstaged).
 *  Pure classpath truth - the same file the native <img> will load after
 *  staging. Egg keys also try the alias spellings (egg_X <-> egg_mob_X). */
public static String iconPathForKey(String key) {
    if (key == null || key.isEmpty()) return "";
    if (iconResourceExists(key)) return "tex/items/" + key + ".png";
    if (key.startsWith("egg_")) {
        String alt = key.startsWith("egg_mob_")
            ? "egg_" + key.substring(8)
            : "egg_mob_" + key.substring(4);
        if (iconResourceExists(alt)) return "tex/items/" + alt + ".png";
    }
    return "";
}
```

`RmlUi.java:500-507` `iconResourceExists(key)` = classpath lookup of `/rmlui_prod/tex/items/<key>.png`.
Index construction `buildIconIndex()` `RmlUi.java:447-483`: walks `ItemRegistry.get().def(id)` for id 0..59999
(**183 defs**: 60 items + 53 eggs + 60 armor + 10 weapons), then the R25 block branch walks
`BlockRegistry` ids 1..count-1 (241). Each hit is staged to disk by `stageIfNeeded("rmlui_prod/" + p)`
(`RmlUi.java:361-366`) so the native `<img data-attr-src>` loads the same bytes.
Secondary renderer (in-game hotbar/Hud, codex native tiles): `bf/gfx/ItemIcons.java:205-259 resolve()` —
id ≥ 1000 → tool GLYPH / `egg_*` → egg glyph / WEAPON → `WEAPON_MODEL_PREFIX` boxmodel / armor ≥ 3000 → piece
boxmodel / else glyph; id < 1000 → machine-key boxmodel if present else CUBE (block face composite).

Staged-file generation scripts (naming is by registry key by construction):
`/home/z/my-project/scripts/capture_item_atlas.py` (R22 G4 real-model capture; writes atlas + per-key PNGs),
`/home/z/my-project/scripts/r25_paint_eco_icons.py` (28 ECO_HARVEST PNGs → `tex/items/<key>.png`),
`blockforge/scripts/r22/slice_item_atlas.py`, `slice`+`gen_design.py`.

## 3. Chain verdict — 436 keys: 361 MATCH / 75 MISMATCH

Staged set: `src/main/resources/rmlui_prod/tex/items/` = **362 PNGs** (all lowercase, all `.png`, plus
`manifest.json` atlas-cell index). Chain check per key (key | staged exists? | resolver returns it?):
full manifest in `w2_icon_manifest.csv` (436 rows).

- **361 keys fully chained** — staged file named exactly by key AND `iconPathForKey(key)` returns it.
  Breakdown: 241 blocks/machines + 51 items + 60 armor + 9 tools (the items.json tool ids). Zero name
  mismatches (no display-name drift; resolver path is a pure key→filename function). This reconciles and
  corrects the prior claim "walks ItemRegistry AND blocks = 361 ids": buildIconIndex **walks 424 ids**
  (183 item defs + 241 block defs) and **resolves 361** — the R28 boot log confirms `icon index: 361 ids
  resolved to captured icons` (also pinned by `R25Checks.java:177` `resolved >= 333`, and `RmlUi.headlessResolvedIconCount()`).
- **75 keys unresolvable** — no staged PNG, resolver returns "" (no texture request → iconless slot):

| Group | Count | Keys |
|---|---|---|
| Tier tools NOT in items.json | 12 | wooden/stone/iron/diamond × pickaxe/axe/shovel (tool ids 1000–1015) |
| Physics weapons (weapons.json) | 10 | kinetic_rim_caster, seam_pinner, induction_arc_bola, crucible_vacuum_forge, hydraulic_anvil_clamp, cavitation_implosion_bell, ballast_winch_pendulum, heliostat_prism_loom, harmonic_gyro_vane, fold_axis_singularity (ids 5000–5009) |
| Spawn/structure eggs | 53 | all `egg_mob_*` (31), `egg_boss_*` (9), `egg_structure_*` (13) — **accepted-by-design** gap (see §5-D3) |

Egg alias law traced: `egg_mob_X ↔ egg_X` swap is correct but rescues nothing (zero egg PNGs staged) —
verified harmless (e.g. `egg_mob_husk` → tries `egg_husk`, absent → ""). Orphan staged file: `air.png`
(1 file) — unreachable (block id 0 skipped); no other orphans (362 = 361 matched + air).

## 4. Shipped-artifact vs repo icon diff — IDENTICAL

`/tmp/r28x/STRATA_R28_LIVE_DEFECTS/` (extracted R28 release zip) vs repo:
- `diff -rq …/rmlui_prod/tex/items` → **identical** (362 PNGs each side; names + bytes).
- `diff -rq …/src/main/resources` (whole resources tree: rmlui_prod incl. boxmodels, items/blocks/armor/
  weapons/guide/recipes jsons) → **zero differences**.
- `diff -rq repo/src zip/src` → clean. **No file present in repo is missing from the zip.**

## 5. Candidate defects

- **D1 (real, user-visible) — 12 craftable tier tools are double-broken in the icon index.**
  wooden/stone/iron/diamond × pickaxe/axe/shovel have (a) NO staged PNG and (b) their tool ids are
  **absent from `ItemRegistry.defs`** (only items.json keys land there), so `buildIconIndex`'s two passes
  (ItemRegistry defs, then blocks) never even ask for them. All 12 ARE craftable recipe outputs
  (`recipes.json`: 12 distinct outputs) → crafting list rows + detail panel + ingredient rows, inventory
  rows and the RML held ghost render iconless empty slots (grey-placeholder risk). The in-game Java
  hotbar still renders them (ItemIcons tool glyph), so the gap is confined to the RmlUi document slots.
  Fix: stage 12 PNGs named by tool key AND add a third walk (`for Tools.Def t : Tools.all()`) or items.json
  entries so `iconPathByItemId` binds tool ids 1000–1015.
- **D2 (moderate) — 10 physics weapons staged nowhere.** Walked by buildIconIndex (ids 5000–5009) but no
  `tex/items/<family>.png` exists → iconless in RML slots when held/rowed. 3 canon families are 1.0-release
  content (kinetic_rim_caster/seam_pinner/hydraulic_anvil_clamp = CUTTER BLADE/ARC PIKE/BREAKER MAUL —
  note the *item-key* twins `cutter_blade`/`arc_pike`/`breaker_maul` DO have staged PNGs, but the weapon
  registry keys are the family names, and the resolver asks for the family key). Java Hud renders their
  mk1 boxmodels fine. Fix: stage 10 PNGs named by the weapons.json keys.
- **D3 (accepted-by-design, note only) — 53 eggs iconless in RML.** `R25Checks.java:190-195` explicitly
  asserts `egg_mob_husk` resolves EMPTY and calls the bestiary badge fallback "honest". Held egg items in
  RML inventory rows are iconless; the alias law can never rescue (zero egg art staged). Not a defect per
  project law, flagged for completeness.
- **D4 (trivia) — orphan `air.png`** staged but unreachable (block id 0 never walked). Harmless.
- **Positive verifications:** machines fully chained — all 35 machine-category blocks (incl. 16 `mach_*`
  ids 193–208) have staged PNGs resolving via the block branch (the 16 `mach_*` have no boxmodels/*.json,
  so the immediate-mode path uses the CUBE face fallback by design — not a chain defect). guide.json: all
  26 icon fields resolve to live registry keys AND all have staged PNGs. Zip = repo for every icon file.
  Law L2: max block id 241 ≤ 255 OK. Egg ids re-drift on registry reload (`nextId` not reset — registry
  hygiene, not icon chain).

**Headline: 436 keys / 361 chain matches / 75 mismatches (53 accepted egg gap → 22 defect-candidate keys: 12 tools + 10 weapons).**
