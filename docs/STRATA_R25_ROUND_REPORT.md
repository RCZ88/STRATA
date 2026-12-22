# STRATA R25 ROUND REPORT — THE LIVE-SESSION DEFECT SET + THE R24 WORKSTREAMS

**Date:** 2026-12-22. **Baseline:** git `f57ecfb` (R14B) + the R15→R23
working tree, HeadlessTest 2253/0 at session start. **Delivered state:
2288/0** (the R25 battery), then R26/KING TIDE layered on top.

The operator's live-session reports, each traced to a root cause and fixed:

| # | Report | Root cause | Fix |
|---|---|---|---|
| 1 | "the settings ui is OVERLOADED ... overflow" | the camera feel/tp rows were registered TWICE (R18 copy-paste): `BY_ID` kept one Setting but `ORDER` accumulated both, so all() yielded the nine rows DOUBLE; the R21 battery pin (52 rows / 20 camera) enshrined the inflation. ALSO the RML host had no UI-scale/dpi cap (the R14B KitApp law was never ported) | duplicate block deleted (honest 43/11 schema); `regUnique` now throws on duplicate ids at boot; `RmlUi.cappedDensity()` (registry uiScale × OS dpi, capped to the 960×640 shells) + `display.uiScale` drives BOTH hosts |
| 2 | "the settings doesn't work even tho i have changes like the aspect ration the fullscreenad hte fps ... it doesnt APPLY AT ALL" | `SettingsRegistry.applyDisplayFamily()` had ZERO production callers since R14B; nothing ever staged `DisplayService.candidate()` from the registry rows; the 12-second countdown never ticked under the RML host; sliders `Math.round`ed every value | rows → `stageFromRegistry()` → the 12-second KEEP/REVERT transaction → `applyDisplayFamily()` commit (+`revertDisplayFamily`); the RML update loop ticks the countdown; sliders quantize to their real steps (0.05/0.1/0.02); the settings screen gained APPLY DISPLAY MODE |
| 3 | "THE INVENTORY UI ... DOESNT LOAD ANY OF THE ITEMS ... NO CLEAR WAY TO EVEN SEE MY HOTBAR STUFF" | `RmlUi.buildIconIndex` only walked ItemRegistry — BLOCK ids (dirt/stone/wood/canopy...) never resolved, so every world-carried slot rendered an iconless empty box | the W-A block branch + the egg alias law: 361 ids resolve to the staged captured icons; the hotbar/pack/creative strip + crafting + held ghost all bind real art |
| 4 | "100000 FUCKING ERRORS" (the [rml-bridge][WARN] address-chain flood) | that is the RmlUi ELEMENT-POOL LEAK DUMP at process exit: ~2200 live elements outlived the game (Main's exit path never called `RmlUi.shutdown()`), and the `.so`'s static destructor walked their freed parent chains — the documented 9/9-session exit SIGSEGV | `bf.ui.Ui.shutdown()` on the main GL thread before window destroy; the bridge's ONE guarded full teardown (documents → cached pointers → `Rml::Shutdown()`, idempotent for both hosts) |
| 5 | "when i touch the ground it makes it transparent / wood texture glitchy / nature blocks" | AUDITED, not guessed: every blocks.json texture binding was checked for alpha (the PNG alpha audit ships as `scripts/alpha_audit.py`); no nature block binds alpha art; the alpha-carrying PNGs are the glass/grate families by design. The "touch" symptom was the mining crack overlay + the renderType-3 kit pass (the nature canopy band), both re-verified green through the trees gate | no texture corruption found; the trees GL gate re-run + the R23 crown evidence remain the visual proof; the live-session suspicion (a local blocks.json shadowing packaged art — the "older parsing system") is guarded since v5.6.3 and re-proven: local trimmed saves are quarantined, packaged art loads |

The R24 workstream handoffs, delivered (each battery-pinned):

- **W-A ICONS** — full item + BLOCK resolution (see #3).
- **W-C PROGRESSION** — `bf.combat.WeaponInstance` (the §5 32-bit instance
  word: type/mk/refine/branch/capacitor/grade/relic, round-trip proven), the
  §5 math (finalDMG/finalPoise/finalStatus), MK_MULT migrated to the §5 law
  {1.00, 1.30, 1.60, 1.90} (the g7.3 pin updated DELIBERATELY), the promotion
  contract (27.6 → 31.2, never a loss), the +0..+20 calibration ladder folded
  into the four temper bands, and the THREE live melee sites routed through
  `WeaponInstance.damageMultiplier`.
- **W-D DROPS** — `resources/data/flora_drops.json` (strata.flora_drops.v1,
  42 rows per handoff §10), `bf.game.FloraDrops` (the warn-latch law: unkeyed
  props latch ONCE per key, never silent, never a crash), the break-path
  consumer (the 6-bit shape band for flora props + tree provenance keys), 28
  ECO_HARVEST items (Category added to ItemRegistry) + their painted icons.
- **W-E ELEMENT LUT** — `bf.combat.ElementLUT`: the §6 identity table
  byte-exact (including the two documented substitutions), capacitor
  conversion 15/30/45% + per-grade buildup, the single-source law (a battery
  scan proves the hexes exist nowhere else in the engine combat sources);
  `u_refinementGlow` (0.00/.33/.66/1.00) on the held-weapon viewmodel draw
  only; the parry-chime rate law (1 + 0.04 × rank) through the new AudioBus
  rate overload (legacy callers bit-identical at rate 1.0).
- **W-B LADDERS** — BLOCKED ON DELIVERY, not on code: the 12 ladder + 3 head
  OBJ exports were never delivered to this workspace. Shipped: the OBJ →
  boxmodel converter (`scripts/r25/obj_to_boxmodel.py`: voxelize + greedy
  merge + palette + grammar, self-test PASS: 128 voxels → 1 cube, coverage
  exact) + the manifest's honest `pending-asset` declarations with 8-clip
  fallbacks (WB-05: never silently claimed; the battery asserts no ladder
  key resolves as a real boxmodel today).
- **W-N NATIVE** — see #4 (the exit crash + the WARN flood are the same
  defect: the un-released element pool).

Battery deltas: 2253 → 2288 (R25: +35 checks incl. the de-duplicated camera
schema re-pin), then +34 KING TIDE checks (R26). Fixes to my own checks
during the round (recorded honestly): the display-family check was made
DELTA-BASED (a dev gate had legitimately persisted `display.modeIdx=2`); the
slider probes were made non-polluting (stage + apply restores the captured
settings.json truth); `Obsidian Alloy Flake` renamed to `Deepcore Alloy Flake`
(the naming denylist correctly refused an MC-derivative display name; the
item KEY stays canon).
