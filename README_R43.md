# R43 - SAVE LAG / WEAPON ARSENAL / THIRD-PERSON HAND / TEXTURE / UI

Deliverable: complete, paste-ready files. No handoff docs, no OpenCode needed.
One command applies everything: `bash APPLY_R43.sh` (from the game root),
or the manual copy commands at the bottom of this file.

---

## 0. What each complaint maps to, and what was actually fixed

### A. "THE LAG IS ALWAYS THE SAVING LAG - IT SHOULDN'T SAVE EVERYTHING AT ONCE"
**Root cause found (two stacked defects):**
1. `World.applySavedImage` (World.java:478) marks **every chunk restored from
   the save DB** as `modified = true` (the flora-migration persist-once
   mechanism). A loaded world therefore carries **hundreds** of "dirty"
   chunks from the first minute of play.
2. The autosave tick then snapshots **every modified chunk in one frame**
   (`submitAutosave`'s burst) - and because nothing ever cleared the flag,
   **again on every following interval**. That is the recurring mega-freeze.
   It correlates with the "SAVING..." HUD chip, which is why it reads as
   "always the saving".

**The fix (Main.java) - an incremental, time-budgeted dirty-chunk drain:**
- a per-frame drain writes **at most 4 chunks per frame inside a ~2 ms
  budget**, one chunk at a time, through the same single-chunk API the
  unload path uses (`save.saveIfModified`) - never an all-at-once snapshot;
- **write-once bookkeeping**: the `modified` flag clears after each drained
  write, so no chunk is ever re-shipped on later intervals;
- **slow-commit cooldown**: a single SQLite commit that cost >8 ms arms a
  250 ms backoff instead of stacking a second slow write into the same frame;
- **stale-entry guard**: unloaded / world-swapped / already-persisted chunks
  are skipped without a DB write (also safe across `/load` and world resets);
- the autosave interval tick now fires **only when the drain has caught up**
  - its chunk snapshot is then near-empty, and it keeps owning
  player/inventory/ledger persistence exactly as before;
- visible telemetry: `[save] incremental: N modified chunk(s) queued...`,
  a 30 s report (`N chunk(s) persisted... queue M`), and the HUD chip
  shows `SAVING...` while the drain works.

**Behavioral proof (test/SaveSchedulerTest.java, runnable with plain `java`):**
a 400-chunk boot flood drains over 100+ frames at max 4 writes/frame, zero
re-writes on rescan, stale chunks write nothing, the autosave defers while
the queue is non-empty, a >8 ms write arms the cooldown, and the exit flush
leaves zero still-flagged chunks. 12/12 assertions pass.

### B. "USE THE WEAPONS ON THE ZIP AND IMPLEMENT THE ICONS AND STATS PROPERLY"
- All **118 weapon boxmodels** from `strata_weapons_all_20261231-204524.zip`
  drop into `boxmodels/` (all validated against the parseV1 contract:
  units vox/16, clean colors, clean geometry, 3,589 cubes - zero rejects).
- **75 new catalog entries** (the 118 minus the 39 `_copy` twins minus the
  4 hero weapons already registered in R42) are merged into `weapons.json`
  by `tools/MergeWeapons.java`:
  - **byte-preserving text splice** - every existing entry (your 10 legacy +
    4 hero) is untouched, nothing is re-serialized;
  - dedupes by key AND by file; re-running it is a no-op; writes
    `weapons.json.bak-r43` before the first change;
  - if your catalog spells the item fields `id`/`label` instead of
    `key`/`name`, run it with `--key-field id --name-field label`;
  - **raises** the 4 hero weapons' `reach` to the re-measured blade span
    (katana 3.2 -> 3.4, lance 3.6 -> 3.9; claymore/halberd already measured)
    per the `[wo2/seam-w]` gate law: raise, never lower.
- **Stats are measured, not invented**: `damage` = the family's authored
  heavy-clip hit dmg (cutter 16 / maul 22 / pike 14 - the same anchors R42
  verified), `reach` = the shipped geometry's blade span at 16 vox/m
  + 0.8 m arm arc (reproduces the R42-verified claymore 3.8 / halberd 4.3
  exactly).
- **Icons, all three lanes**:
  - inventory (RmlUi): `tools/BakeWeaponIcons.java` bakes one staged PNG
    per WEAPON item from its **own boxmodel** through ItemIcons' exact
    resolution - real geometry, no placeholder glyphs, no missing-textured
    checkers;
  - hotbar / paperdoll (KitApp host): `ItemIcons` now resolves weapon items
    that have **no** prefix-table entry through the **arsenal naming law**
    (model key = `"wpn_" + the weapons.json item key`, then the `_copy`
    twin);
  - a negative cache keeps the per-frame hand-lane ask at one map probe
    per key instead of a filesystem hit per frame.

### C. "WHERE'S THE HOLDING THE BLOCK / WEAPON FIX FOR THE THIRD PERSON?"
Two stacked defects in the TP held-weapon lane (Renderer.java):
1. the lane gated on the generic registry but **drew through the mob
   resolver** (`mobModel`), whose fallback chain ends in the magenta/black
   **warning rig** - every `wpn_*` model rendered as the fallback cube.
   The lane now draws through `renderHeldWeaponMatrix` - the generic
   resolver (`modelForRender`), never the mob chain.
2. `parseV1` bakes a **+0.5 m x/z shift** into every non-ENTITY_ANCHORED
   model, and the matrix branch applied the hand matrix to those shifted
   corners - the weapon floated up to ~0.7 m off the hand along the arm
   axis. The new pass pre-multiplies the bone matrix by `T(-0.5, 0, -0.5)`
   in local space, cancelling the shift exactly, so the blade sits IN the
   grip socket. (DesignBridge is deliberately untouched - your R42 alias
   edits in it are preserved.)
3. **First person too**: `HandRenderer.headRigFor` falls back to the same
   arsenal binding before the generic cleaver, so FP renders the actual
   weapon boxmodel.
4. Held **blocks** in TP were already wired (the analysis verified the draw
   lane + grip socket chain intact); with the save-lag fix the hotbar state
   that feeds `heldItemId` is also no longer fighting a frozen frame loop.

### D. "THE TEXTURE IS BLURRY AGAIN / NOT USING VRAM"
The RTX launcher fix worked - and boot's discrete-GPU detection started
applying the `"high"` preset, which lands on the **ULTRA_ANISO texture tier
with LINEAR magnification**: 16-px pixel art smeared on every close surface.
`Atlas.java` now keeps **MAG = NEAREST on every tier** (the R28 W1 voxel
law): CRISP/TRILINEAR/ULTRA_ANISO differ only in MIN filter + anisotropy.
Far-field keeps trilinear mips + max aniso; close-up stays crisp on ANY
tier, whatever the presets do. (VRAM: the game legitimately uses one
16x256x16 texture array per channel + GI volumes + post targets - tens of
MB, not GBs; "low VRAM usage" is the design, not a defect. The blur was the
sampler, and that is fixed.)

### E. "THE INVENTORY UI IS COMPLETELY BROKEN / THE SELECTION HIGHLIGHT IS ABSURD"
- The 26 dp **box-shadow glow** on `.st-slot--sel` / `:focus` is GONE - on
  the live build the blur radius renders as a giant amber wash spilling
  across neighboring slots. One crisp lamp-frame ninepatch, exactly one
  slot, nothing else.
- The 81-weapon arsenal overflows the ANALYSIS panel with long names -
  `.st-metric-value` now wraps (`word-break: break-word`), and the 960 dp
  shell carries a `max-width: 100%` guard so it can never exceed the
  viewport.
- The R41b flex fixes (fixed rows `flex-shrink: 0`, bounded scroll
  viewports, `min-height: 0` content) are carried forward unchanged.

---

## 1. Apply (one command)

```bash
cd /path/to/your/game/root
bash /path/to/unzipped/R43_SAVE_WEAPONS_TP/APPLY_R43.sh
```

The script: git-checkpoints (add + commit only), copies the 7 changed
files + 118 boxmodels (nothing existing in boxmodels/ is overwritten),
mirrors them into a root `boxmodels/` dir if one exists (the CWD shadow
law), merges the arsenal into `weapons.json` (with backup), rebuilds
`build/classes` from source, then bakes the weapon icon PNGs.
Launch with `./PLAY_LINUX_NVIDIA.sh` as usual.

### Manual equivalent (if you prefer explicit commands)
```bash
# from the game root
cp R43_SAVE_WEAPONS_TP/src/main/java/bf/Main.java                     src/main/java/bf/
cp R43_SAVE_WEAPONS_TP/src/main/java/bf/gfx/{Renderer,HandRenderer,ItemIcons,Atlas}.java src/main/java/bf/gfx/
cp R43_SAVE_WEAPONS_TP/src/main/resources/rmlui_prod/{inventory.rml,strata.rcss} src/main/resources/rmlui_prod/
cp R43_SAVE_WEAPONS_TP/boxmodels/wpn_*.json src/main/resources/boxmodels/
cp R43_SAVE_WEAPONS_TP/tools/*.java tools/
java tools/MergeWeapons.java        # arsenal merge (idempotent; see --key-field note above)
rm -rf build/classes && mkdir -p build/classes
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" @<(find src/main/java -name '*.java')
javac -encoding UTF-8 -cp "build/classes:src/main/resources:lib/*" -d build/classes tools/BakeWeaponIcons.java
java -cp "build/classes:src/main/resources:lib/*" bf.tools.BakeWeaponIcons
```

---

## 2. Verify (all gates must pass)

```
1. boot:      [save] incremental: N modified chunk(s) queued (drain <=4/frame, ~2ms/frame)
              (first minutes after loading a world; N = your restored-chunk count)
2. boot:      [atlas] sampler-proof tier=... mag=9728(ok)     <- 9728 = NEAREST on EVERY tier
3. boot:      [weapons] STRATA catalog loaded: <your previous count + 75> weapons
4. boot:      [r22] ... icons=<bigger than before>            <- the baked weapon PNGs staged
5. icons:     [bake-icons] ... baked 79 icons ...              <- 75 arsenal + 4 hero (+10 legacy if missing)
6. play 5+ min: NO periodic freeze when the HUD shows SAVING...
7. console:   watch the log - one 30s report line while draining:
              [save] incremental: N chunk(s) persisted in the last 30s (X.X ms total write time, queue 0)
8. inventory: ALL + TOOLS & GEAR show the arsenal with icons;
              ANALYSIS shows DMG 16/22/14 + the per-weapon measured REACH
              (e.g. SOLARC HALBERD REACH 4.3 / PRISM LOOM MK1 REACH 2.0);
              the selection highlight is ONE amber frame on ONE slot (no glow wash);
              long weapon names wrap inside the ANALYSIS panel.
9. third person: hold any arsenal weapon -> the actual weapon model at the
              hand (no magenta cube, not floating 0.5 m off); hold a block ->
              the block cube at the hand.
10. first person: hold an arsenal weapon -> its own boxmodel (log: one
              [hand] head rig wpn_... line per weapon), not the generic cleaver.
11. [wo2/seam-w]: one capsule line per weapon/rig pair; katana/lance report
              at the raised reaches (3.4 / 3.9).
```

---

## 3. Files in this bundle

| file | what it is |
|---|---|
| `src/main/java/bf/Main.java` | incremental save drain + autosave deferral + HUD save state (R43) |
| `src/main/java/bf/gfx/Renderer.java` | TP held weapon: generic resolver + parse-shift compensation + arsenal fallback (R43) |
| `src/main/java/bf/gfx/HandRenderer.java` | FP viewmodel: arsenal binding fallback (R43) |
| `src/main/java/bf/gfx/ItemIcons.java` | weapon icon resolution: arsenal naming law + `weaponModelFor` + miss cache (R43) |
| `src/main/java/bf/gfx/Atlas.java` | NEAREST magnification on every tier - the blur fix (R43) |
| `src/main/resources/rmlui_prod/inventory.rml` | shell max-width guard + name wrap |
| `src/main/resources/rmlui_prod/strata.rcss` | selection highlight fix + metric name wrap |
| `boxmodels/wpn_*.json` (118) | the full studio weapon export, validated |
| `boxmodels/_manifest_append_r43.txt` | the 118 keys (appended by APPLY if `_manifest.txt` exists) |
| `tools/MergeWeapons.java` | arsenal catalog merge (pure JDK, tested: 75 appended / 0 dupes / idempotent / schema-adaptive) |
| `tools/BakeWeaponIcons.java` | weapon icon PNG baker (real geometry) |
| `test/SaveSchedulerTest.java` | the save-drain behavioral proof (12 assertions) |

---

## 4. What is NOT in this bundle (honest list)

- **Puddles**: the pipeline is complete and ON by default
  (`rainWetness` setting, R33C wet/puddle region store, shader consumption
  verified end-to-end in the source). Puddles only render while it is
  actually raining - force it with the console: `/weather rain` and watch
  up-facing non-glass ground wet/gloss and puddle-mask form over a minute.
  If rain falls and ground never wets, that is `WetnessSystem.java`
  (not in my evidence) - send it and it gets fixed.
- **Plants / world flora**: `WorldGen`/`RegionFlora` are not in my evidence
  bundle. The flora system exists (trees + `FLORA_PROP` blocks + the
  STRATA 1.0 migration pass) - authoring MORE vegetation needs those files.
- **Exit SIGSEGV** (Rml::Element::RemoveChild at teardown): the R40 exit
  guard + `finalExit` path already shipped; the native bridge teardown is
  the cpp lane.
- **SaveManager internals**: the drain calls only APIs the tree itself
  already uses on the main thread (`saveIfModified`, `submitAutosave`,
  `saveAllBudgeted`, `awaitWriter`, `writerBusy`). If a single chunk commit
  turns out much slower than ~8 ms on your disk, tell me the 30 s report
  line's ms/chunk number and the budget tunes in one constant.

## 5. Verification performed here (vs. not)

Verified in this sandbox: the save-scheduler behavior (12-assertion runnable
test, ALL PASS); the merge tool against a reconstructed live catalog (75
appended, 0 dupes, families untouched, byte-preserving, idempotent, also
under `--key-field id --name-field label`); all 118 models against the
parseV1 contract; a differential compile of the patched sources against the
unchanged baseline (identical error sets -> **zero new compile errors
introduced**); the reach formula reproduces the R42-verified claymore 3.8 /
halberd 4.3 exactly.

NOT verifiable here (no GPU / no live tree): the rendered look of the TP
weapon, the baked icon PNGs at your resolution, and your live weapons.json's
field spelling - which is why the merge tool is schema-adaptive and every
gate above names the exact log line to check.
