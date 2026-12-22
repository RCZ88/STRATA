# STRATA R27 — FOUR-GATE FORENSIC AUDIT (AUTHORED → IMPORTED → SHIPPED → VISIBLE)

**Date:** 2026-12-22. **Auditor:** the R27 session (Operation King Tide
continuation). **Method:** read-only inspection of the working tree + the
delivered R26 zip + the headless battery + the windowed GL gates. No product
behaviour was changed during the audit itself; the fixes that FOLLOWED the
audit are listed in the R27 round report.

**Phase 0 baseline lock (before any edit):**
- git HEAD: `03d5a93f1fe0fc37da82bfc36a08118208fde671` (branch `main`,
  repo root `/home/z/my-project`, project dir `blockforge/`)
- dirty entries at lock: **434** (291 untracked + 143 modified)
- log head: `03d5a93 R14B DOWNLOAD FIX …` (the git history ends at the R14B
  era; every later round lives as working-tree state carried by the
  delivered zips — the handoff's documented restore contract)

**THE HEADLINE FINDING — the recycle damage:** the working tree was NOT the
delivered R26 state. `javac` failed with 48 errors on first compile; 11
source/resource files were pruned outright (`bf/debug/ErrorLedger.java`,
`bf/debug/NatureShowcase.java`, `bf/debug/R20NatureChecks.java`,
`bf/debug/TpLandmarkProbe.java`, `bf/audio/SfxV2.java`, `bf/gfx/NatureFx.java`,
4 flora boxmodels, `resources/sfx|vfx|structures/retired`) and 10 more were
rolled back to pre-R20 content (`Synth.java` −410 lines, `FloraMesh.java`
missing `INSTANCE_TRIANGLE_CAP`, `Particles.java`, `CommandDispatcher.java`,
`WorldGen.java` missing the R20.2 water-plane contract,
`RegionFlora.java`, 4 manifests/registries). Restored by joining the 30
delivered R26 chunks (`sha256 d3e5a1df…` verified against SHA256SUMS) and
diffing; after restore `diff -rq` tree-vs-zip on `src/` is clean and the
battery is **2325/0 exactly as documented**. This is the third recorded
recycle incident (Stage-2 §3b, R26 exit, now R27) — the delivered-zip-as-
restore-point contract works but MUST be executed FIRST in every session.

---

## The four gates, per subsystem

Gates: **AUTHORED** = present in the repo as data/spec/code.
**IMPORTED** = actually loaded + validated at boot.
**SHIPPED** = present in the delivered zip (the R26 release,
`STRATA_R26_KING_TIDE_LATEST.zip`, 2215 files, sha256-verified this session).
**VISIBLE** = proven live in a windowed run (GL gate screenshots) or pinned by
the headless battery (2325/0 at audit time; 2328/0 after the R27 additions).

### 1. Combat feel core (hitstop / trauma / dodge / parry / poise)

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | `bf/combat/KingTide.java` (the master sheet: hitstop law authored 40/85/105 ms × weight .85/1.0/1.15/1.30, clamp 25–130; the R1 dodge five-clip table; parry .04–.20/whiff .30/riposte ×3.0; poise pools 100/60/120/180/300), `bf/gfx/CameraFeedback.java` (trauma², finisher tier 0.55), `bf/gfx/FeelSettings.java` (the live `camera.feel*` knobs) |
| IMPORTED | PASS | Main wires the hitstop law through `applyMeleeHit`; `CombatClock` owns the 20 TPS windows; InputController drives the FSM + the 3-tick buffer |
| SHIPPED | PASS | all files verified present in the R26 zip (diff clean) |
| VISIBLE | PASS | battery pins: `kt hitstop` tier table + never-extend secondary + poise refinement; the parry 3.0x agreement; the dodge table playback-invariance; trauma decay + shake-0 accessibility. The live read: cleaver 34 ms / maul 46 ms ordinary, 130 ms clamp-bound finishers |

### 2. Water signature (the WaveField + regions)

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | `bf/water/WaveField.java` (N=8 Gerstner, Σs ≤ .85, deep ω=√(gk), Fenton–McKee k(d), float64 prewrap, shared Taylor trig, Newton inversion), `data/water_regions.json` (the region curl/tier canon) |
| IMPORTED | PASS | Main installs the world-seeded field at boot (`WaveField.install(new WaveField(world.seed))`) — battery-pinned |
| SHIPPED | PASS | in the zip |
| VISIBLE | PARTIAL at audit → **PASS after R27** | The CPU authority was visible only via the F3 overlay row + buoyancy; `water.vert` still rendered the R21 3-octave curl (two wave systems, honestly documented in the R26 handoff). **R27 closed the gap** (the port below): the render path now consumes the SAME uploaded set; three new battery pins (`kt waves R27 …`) hold |

### 3. Trees / flora / nature world-gen

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | `worldgen/region_flora.json` (5 strata × 4-size cohorts + groundcover), 34 landmark structures (`structures/tree_*.json` with authored placement metadata + light channels), 4+ flora boxmodels (restored this session after the recycle prune) |
| IMPORTED | PASS | `StructureLoader` strict-parses every material (alias/texture → canonical block id; unresolved = REJECT, no silent defaults); `RegionFlora` owner-pass anchoring (the R14B phantom-anchor fix) |
| SHIPPED | PASS | the R26 zip carries the full set |
| VISIBLE | PASS | trees gate 36 PASS (3 documented fixed-vantage occlusion artifacts); material resolution probe (this session): cedar needles → id 169 `cedar_canopy_plate`, bark → 168, every tree material resolves to a real baked block |

### 4. Block textures / atlas (the "transparent blocks" report)

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | `blocks.json` (254 defs, per-face paint recipes), 55+ paint recipes + 112 PNG tiles (the Stage-2 inventory) |
| IMPORTED | PASS | `Atlas.bake` paints every def; the alpha forensic (this session, `R27AtlasAlpha`): every ground/wood/natural block's painted tile is FULLY OPAQUE — the sub-cutout set is exactly the intended cutout class (flora cross blocks, leaves 7–9% holes, grate/vent/sconce, glass) |
| SHIPPED | PASS | |
| VISIBLE | PASS | VLM reads of the R26 world + tree captures: terrain/canopy geometry solid, no missing-texture (magenta) blocks. **The operator's "natural blocks turn transparent on touch" maps to the pre-R25 inventory/icon defect** (`buildIconIndex` walked ItemRegistry only → every dirt/stone/wood/canopy SLOT rendered an empty box; fixed in R25 W-A, gate-proven `icon index: 361 ids resolved`) |

### 5. Production UI (RmlUi host: settings / inventory / hotbar / machines)

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | `rmlui_prod/` 14 documents + `strata.src.rcss` (the Living Grid), `RmlUi.java` boot schema (77 text + 27 num + 17 row slots) |
| IMPORTED | PASS | Stage-3A law: `Screens.bindModel()` + `nBindTexts/nBindNums/nBindRows` BEFORE any document loads — the "Could not find variable name" flood is dead |
| SHIPPED | PASS | |
| VISIBLE | PASS (probe added, settled proof) | rmlui gate 27/27 (settled run): settings rows registry-driven, native click navigation, APPLY transaction, hotbar (9) + pack (36) bound, machine screen through the real engine path. **The R27 scroll-clip probe:** scrollTop 0 → 499 (wheeled to the list bottom through the NATIVE wheel path), the styled scrollbar live (thumb 8×295), and the settled capture's pixel forensics prove the clip: row text ends y 658 INSIDE the scroller (edge ≈ 666), 0 bright pixels below the scroller inside the shell, 0 below the shell — **scrolled-away rows do NOT render** |

### 6. Settings pipeline

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | PASS | 43 honest rows (the duplicate-reg guard throws at boot), `display.*` family with the 12-second KEEP/REVERT confirm |
| IMPORTED | PASS | every row has a live consumer (`SettingsRegistry.apply()`; frameCap pacer + vsync in Main's frame loop; `DisplayService.applyCandidate()` → `glfwSetWindowMonitor`; uiScale → both hosts) |
| SHIPPED | PASS | |
| VISIBLE | PASS | battery + gate: display apply fires through the real path; the R25 chain (rows → stage → confirm → apply/revert) wired and pinned |

### 7. The rml-bridge console flood (the ~100k WARN report)

| Gate | State | Evidence |
|---|---|---|
| AUTHORED | N/A | (a defect, not a feature) |
| IMPORTED | N/A | |
| SHIPPED | PARTIAL | R25 W-N shipped the graceful teardown (`bf.ui.Ui.shutdown()` → `rml_bridge_full_shutdown()`); the R26 gate exit printed 0 WARN lines |
| VISIBLE | PARTIAL at audit → **hardened in R27** | the flood source is RmlUi's own static `ElementInstancer` destructor (one `GetAddress()` chain line per leaked element) — it fires on ANY exit path that missed the teardown, including abrupt ones. **R27 killed it at the source** (below) |

---

## Audit verdict

1. **The tree is healthy but fragile to recycles** — always diff against the
   last delivered zip before believing any file (proven again: 48 compile
   errors from pruned/rolled files).
2. **All five operator-reported defect classes have real, battery/gate-pinned
   fixes in the shipped state** (settings overload/overflow, display apply,
   inventory icons/hotbar, the leak flood, and the empty-box "transparent"
   read) — but two had residual hardening gaps this round closed:
   the leak flood (source-gated) and the scroll-clip (probe added).
3. **The one honest VISIBLE gap** (two wave systems) is closed by the R27
   WaveField port — the visible surface, the buoyancy and the F3 overlay are
   now ONE evaluation, battery-pinned.
