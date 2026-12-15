# STRATA ROUND 14B IMPLEMENTATION REPORT
## UI Recovery, Design System, Natural World and Lighting Pipeline

**Round:** R14B (follow-up to R14; baseline = R14 HEAD `320f300` + R14 recovery/distribution commits)
**Battery:** HeadlessTest **1625 passed / 0 failed** (default seed; 12 new checks over R14's 1608)
**GLGate uiprod:** **39 PASS / 0 FAIL / RESULT PASS** (updated proofs for the new craft + scale flows)
**GLGate trees:** first capture set complete (3 cedars, far/mid/near, all GROUNDED, materials verified)
**Registers:** Master Engineering Register rebuilt — **160 issues** (147 + 13 R14B; 2 reopened-and-closed)

---

## §0 Baseline performed

- Repository/HEAD/working-tree verified; the 2026-12-14 sandbox recycle had wiped the
  release ZIPs, `tools/` JDK, lib jars and `build/classes` — restored via the pinned
  `restore_libs_retry.sh` (14 jars, sha256-verified) + Temurin 21.0.13.1+2 + recompile.
- `STRATA_Nature_Tree_Design_and_World_Systems_Plan.md` is **absent from the project
  tree** — per the directive, the supplied §4 requirements were used as the canonical
  art direction and this dependency is recorded here and in the register.

---

## P0 — the six user-reported defects (all FIXED_VERIFIED, root causes traced)

| # | Defect | Root cause (traced, not guessed) | Fix | Evidence |
|---|---|---|---|---|
| P0.1 | Giant central perf text | `drawR14Stats` received `s = 8 * (height/720)` — the 8px margin folded into the FONT scale → 40px glyphs, 2976px panel; `GameState.debug` defaulted ON; the F3 panel's fixed 348px background let scaled text overflow it | scale = the graphs' plain 720p baseline; debug defaults OFF; F3 = compact 6-line corner readout (content-measured width); full 18-line diagnostics → new F4 STATS page (frame graph + E1 metrics); expanded profiler suspends under production screens | uiprod gate 39/0; default boot unobstructed |
| P0.2 | Cursor unusable (click/Alt needed) | grab polarity INVERTED at all three KitApp sites (opening pause/inventory CAPTURED; closing them FREED mid-gameplay); `uiOpen()` didn't know KitApp screens | `grab(!active())` everywhere + explicit CAPTURED/ALT_PEEK/FREED/UI_MODAL state machine; hold-Alt = temporary peek; Alt+Tab leaves it freed; stale-alt corrections preserved; button-closed screens recapture via `frameUpdate`; focus loss clears state | code paths + gate interactions |
| P0.3 | Sticky gold hover | `push/pop/close` nulled the hover REFERENCE but never reset the element's `hovered` FIELD → the clicked button repainted gold forever | `clearHoverState()` resets field + latched press + tooltips at every transition; focus loss clears; keyboard focus keeps its own cyan ring | gate 39/0 |
| P0.4 | Wrong pause destinations | pause menu hosted INVENTORY/LOADOUT/CRAFTING/CHARACTER + QUIT WITHOUT SAVING | pause = CONTINUE/SETTINGS/CONTROLS/CODEX/SAVE WORLD/SAVE AND QUIT; E opens the workspace with INVENTORY/EQUIPMENT/CHARACTER tabs (all three docs); settings tabs now visibly selected; dev `/quit` remains the protected destructive path | gate workspace proofs |
| P0.5 | Crafting overlap + placeholders | fixed ~900px panels × 150-200% UI scale > window → header/search/tabs/status overlapped; no details panel | effective uiScale capped (100% honored; 200% honestly capped at 1.6 on 1080p); crafting rebuilt: list + SELECTED details panel (ingredient icons/names/have-vs-need/short counts, station + era lines, precise `lockedReason`, honest CRAFT enable); row click = SELECT | gate: select → details binding → CRAFT consumes through the authoritative crafter |
| P0.6 | Autosave invisible/unproven | the async writer + WAL + shutdown flush existed; nothing showed state, no reload proof | HUD save chip + pause row (SAVING / AUTOSAVE 60s / SAVED Ns AGO / NOT SAVED YET); new headless battery: submitAutosave → drain → close → REOPEN → chunk image + player meta read back | HeadlessTest 1625/0 |

**GPU selector (real, not fake):** `display.gpuMode` registry setting (Linux: auto /
integrated via DRI_PRIME / NVIDIA via PRIME offload; Windows: system default / power
saving / high performance via the UserGpuPreferences registry), DETECTED ADAPTERS
(/sys/class/drm or wmic), ACTIVE NOW (the real GL renderer + vendor) shown separately
from SAVED, SAVE+RESTART only when the saved mode isn't the booted one (saves the
world, relaunches with env injected), boot verifies saved mode vs real vendor and
toasts an honest mismatch. Status: IMPLEMENTED_NOT_VISUALLY_VERIFIED — llvmpipe proves
the logic chain; the native hybrid-laptop runbook execution is the remaining evidence.

---

## P1 — the STRATA design system

**`docs/DESIGN.md` — "THE LIVING GRID"** published as the canonical design language:
identity rationale (equipment, not decoration), the semantic color law tied to the
Light Law + 12-LUT materials (brass = interaction, cyan = live, green = verified-good;
colorblind replacement pairs), the type scale, the 4px grid, the four-layer surface
ladder, component class contracts, the five interaction states (the P0.3 law), motion
limits, screen wireframes (pause / E-workspace / crafting / settings / HUD chip),
accessibility/DPI/localization rules, correct-vs-incorrect usage, and change control
through `ui_theme.json` / `ui_kit_styles.json` — never Java pixels.

**Searchable settings:** a SEARCH SETTINGS box on graphics/display/audio filters the
typed registry rows by label/help/id with an honest match-count note. Gate 39/0.

---

## P2 — the natural world (reproduce first: the REAL defect found and fixed)

**The user was right — the trees were still broken, and the R8/R9 tests did not cover it.**

Reproduction (new `bf.debug.TreeStampProbe`, headless, seed 4242):
- 39 anchors "accepted" by the placement math → **12 real trees stamped (68% phantom)**,
  **0/5 XL cedars ever spawned**, provenance/NEARBY reporting trees that do not exist.
- The apparent "1-cell fragments" were groundcover props misread as trees.

Root cause: the greedy Chebyshev-14 spacing filter ran **per decorating chunk over its
own 3×3 candidate view**, so the same anchor could win one chunk's pass and lose the
pass of a chunk it must stamp through — it then stamped **nowhere**.

Fix (owner-pass contract): acceptance is judged exactly **once, in the owner chunk's
pass** (the chunk containing the anchor, under its own stratum plan + sector override);
every chunk that stamps a footprint portion derives the identical verdict.
`acceptedAnchorsNear` now returns the union of the 3×3 owner passes — provenance
finally matches reality.

| Seed | Anchors | Stamped | Grounded | Floating | Missing |
|---|---|---|---|---|---|
| 4242 (before) | 39 | 12 | 12 | 0 | 24 (68%) |
| 4242 (after)  | 60 | **60** | **60** | **0** | **0** |
| 1337 (game default, after) | 63 | **63** | **63** | **0** | **0** |

Visual evidence (new GLGate `trees` mode, `scripts/r14/run_trees_gate.sh`): 3 cedars
captured at far/mid/near, all `surfaceGap=0 (GROUNDED)`, provenance exact, pixel
analysis confirms the authored bark/needles/moss palette renders (thousands of
samples per palette in mid/near shots).

Not a regression: the 5 seed-4242 water/strata failures are **pre-existing** (verified
by stashing the R14B changes — identical fails at baseline); recorded as
`r14b-seed4242-water-strata-fails` (UNKNOWN root cause, bisection task defined).
The default battery seed passes 1625/0.

**Honest scoping (the explicit continuation tasks, in the register):**
- `r14b-tree-species-coverage` (PARTIALLY_FIXED): this spawn's 384-block neighborhood
  only reaches the T1 cedar band; extend the gate to teleport to the banyan/cypress/
  mangrove strata and capture SLOPE + UNEVEN profiles.
- `r14b-tree-organic-prototypes` (NOT_IMPLEMENTED): the three organic-hierarchy
  prototypes through `structurebridge reauthor` (root flare → tapered trunk →
  primary/secondary branches → 3+ canopy cluster scales, per-species character),
  keeping `strata.placement.v1` anchors + contact bands intact, then probe + capture
  + DesignBridge-vs-game comparison before mass authoring. The placement, probe and
  capture tooling now exists to judge those prototypes honestly.

---

## P3 — DesignBridge lighting (inventoried; the interaction layer is the continuation)

Existing contracts found and confirmed live (reused, not re-invented): light zones
(at/radius/intensity with gizmo markerSize clamps), named lighting scenarios
(sun + zone sets), the game's own light model in the preview (`propagate_light`,
`light_survey`, LIGHT_MAX 15 / DARK_THRESHOLD 7), structure light channels in the
viewport payload, and scene timelines for multi-asset animated vignettes.
Missing (registered as `r14b-light-authoring-preview`, PARTIALLY_FIXED with a concrete
remaining-work list): viewport picking + click-to-focus, translate handles, range-sphere
+ ground-ring rendering decoupled from intensity, numeric edit panel, per-light
enable/isolate, day/night preset buttons over the scenario rig.

---

## Status of the R14B register deltas (the directive's honesty separation)

- **FIXED_VERIFIED (8):** giant profiler overlay; cursor state machine; sticky hover;
  pause destinations + E workspace; crafting screen; autosave-visible-verified;
  design system + searchable settings; tree phantom anchors.
- **IMPLEMENTED_NOT_VISUALLY_VERIFIED (1):** the GPU selector (llvmpipe proves the
  chain; the native relaunch verification awaits the RTX runbook execution).
- **PARTIALLY_FIXED (3):** tree species coverage (cedar-only capture set); lighting
  authoring/preview (contracts exist, interaction layer missing); *(+ the updated
  historical entries where noted)*.
- **NOT_IMPLEMENTED (1 new):** the three organic tree prototypes — the explicit
  continuation task with its full specification.
- **UNKNOWN (1 new):** the seed-4242 water/strata failures (pre-existing, bisection
  task defined).

Nothing was silently downgraded or removed; all 141 historical issues carry forward
(now 160 rows with the R14 + R14B additions).

## Reproducibility

- All P0–P2 work is committed as separate reversible commits:
  - `9f32194` — R14B P0 (all six defects, root causes in the message)
  - `3a6920a` — R14B P1 part 1 (DESIGN.md + searchable settings)
  - `<this commit>` — R14B P2 + register + report
- Rollback: `git revert <sha>` per commit; `--legacy-ui` remains the full runtime
  UI fallback.
- Gates: `scripts/r14/run_uiprod_gate.sh` (39/0), `scripts/r14/run_trees_gate.sh`
  (capture set), `bf.debug.TreeStampProbe <seed>` (grounding proof),
  HeadlessTest (1625/0).
