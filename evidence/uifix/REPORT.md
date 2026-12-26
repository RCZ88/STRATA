# STRATA R30 — UI SCALE, TOOLTIPS, KEYBOARD FOCUS, RESPONSIVE SHELLS + PERSISTENCE ISOLATION

Mission (this round): continue the R29 UI end-to-end workstream: apply the
newest repo state to the delivered ZIP, then fix the R29 report's remaining
§7 failures with production evidence — display.uiScale must finally rescale
the shells (7.1), the machine workspace must fit small windows (7.2), slot
tooltips must actually show (7.3), keyboard focus must reach slots/toggles
(7.4) and the player profile must be seed-isolated (7.8) — WITHOUT regressing
performance (no lag) or texture quality (no blur). Plus: complete the failed
designbridge-audit session's spec-status deliverable.

Worktree law held: nothing reset, cleaned or checked out; every change is a
focused edit on top of the R29 state (baseline re-proven first: HeadlessTest
2449/0, GLGate 52/0, see §0).

---

## 0. ZIP SYNC + BASELINE (the first directive)

1. `python3 scripts/r30/../sync_r29_zip.py` (session script): every repo-mapped
   entry of the delivered `STRATA_R29_UI_PERSISTENCE_RESULT.zip` was
   SHA256-compared against the worktree: **19/19 mapped source files
   byte-identical, 0 stale** (the ZIP was built from this exact tree); the 100
   evidence-only entries have no repo counterpart and stay as-is.
   `unzip -t` → OK. The ZIP is consistent with the repo.
2. Environment restore after the sandbox recycle: JDK 21.0.13.1+2 re-extracted
   to the PERSISTENT path `/home/z/my-project/tools/jdk-21.0.13.1+2` (compile_only.sh's
   own resolution — future recycles can no longer lose it); the 14 dependency
   jars re-staged from the git-tracked `STRATA_R14_PART1_LIBS_AND_LAUNCHERS.zip`
   into `lib/` (the recycle pruned the untracked jars; only
   `lib/native/libstrata_rml.so` is git-tracked and survived).
3. Baseline re-proof in the restored environment:
   - `bash scripts/compile_only.sh` → `COMPILE OK`
   - `java -cp "build/classes:lib/*" bf.debug.HeadlessTest` →
     `=== HEADLESS TEST: 2449 passed, 0 failed ===`
   - `STRATA_GLGATE_MODE=rmlui bash scripts/run_gl.sh` →
     `=== GLGATE: 52 passed, 0 failed, GL errors 0 ===`
     (log: evidence/glgate_baseline_1280.log)

## 1. THE R30 ISSUE TABLE (every row = root-caused, fixed, gate-proven this round)

| # | Symptom (R29 §7) | Root cause (file:line) | Fix | Proof |
|---|---|---|---|---|
| 1 | display.uiScale was a provable no-op: the density knob (`RmlUi.cappedDensity` → `nSetDensity` → bridge `SetDensityIndependentPixelRatio`, RmlUi.java:1380-1386/1569) multiplies ONLY `dp` units, and the entire production kit was authored in `px` — measured 0 dp units in rmlui_prod | the kit's units, not the law: the R25 cap law was complete end-to-end and simply had nothing to scale | `scripts/r30/px_to_dp.py`: 672 layout units converted px→dp across `strata.rcss` (+source form) and all 14 `.rml` style attributes; the `@spritesheet` block (texture atlas coordinates — texture px, NOT layout units) deliberately NOT converted; at density 1.0, 1dp == 1px so the default render is pixel-identical (regression-free by construction) | GLGate `r30 uiscale` checks: 100% → density exactly 1.0000; 200% request → capped 1.0875 at 720p (the window cap law held); btn-continue 380px → 413px (x1.087); no overflow; fixture restored byte-for-byte |
| 2 | Machine workspace shell clipped ~88px per side at 1024-class windows (machine.rml fixed 1200px while every other shell is 960px and the cap law assumes SHELL_W=960) | machine.rml:22 | Shell 1200dp → **960dp** (the single-shell law) + right drawer 280dp→240dp so the canvas keeps usable width | GLGate machine checks green; the 1024x768 battery runs the workspace inside a 1024px window at density 1.04 (shell 1000px < 1024 — fits, 12px margins) |
| 3 | Per-slot tooltip data (desc/tier/spec — already packed in every slot row: Screens.slotMap :536-541 → native row s0/s2/s4/s5) was never shown; the bridge forwards Click/Change/Textinput/Submit only | No hover path existed at all | Zero native changes: RmlUi 6.0's own `data-event-mouseover/mouseout` controllers (Factory-registered "event", Factory.cpp:294) + `data-style-*` views write the shared tooltip model straight from each row's bound fields. NEW `tooltip.rml` overlay doc (pointer-events:none, positioned at the hover point, `.st-tooltip` chrome) + 5 new model slots (`ui.tipTitle/tipBody/tipTier/tipSpec` text, `ui.tipVisible/tipX/tipY` nums) + hover handlers on inventory hotbar/pack/catalog slots, character strip, crafting recipes | GLGate `r30 tooltip` checks: hover through the REAL native mouse path (`nMouseMoved → ProcessMouseMove → mouseover`) lit the slot tooltip (probe read `"Hewn Rod|RAW MATERIAL / CARGO|MATERIAL|1"`); mouseout hid it; capture taken with the tooltip lit |
| 4 | Stale tooltip across screen switches: a row hovered on one screen stays lit over the next screen — the exclusive `nShow(doc, 0b11)` HIDES the hovered doc without firing its mouseout, so the tooltip state survives the transition | proven live: the v2 battery's probe carried a lit "Field Bench" crafting tooltip through four unrelated screens | `RmlUi.openScreen` now pushes `ui.tipVisible=0` on every screen open (RmlUi.java:604-610) + re-asserts the tooltip overlay doc (`nShow("tooltip", 0b00)`, :600-603) | v3 battery green (all screens + ui-scale captures carry no stale tooltip); the mouseout check reads the probe clean |
| 5 | Keyboard/gamepad focus could never land on slots/toggles (RmlUi focuses form controls; the slot divs had no focus affordance) | RmlUi 6.0 ships a full focus system (`tab-index`, `nav-up/right/down/left` spatial navigation with a geometry heuristic, ENTER-emulates-click — ElementDocument.cpp:625-690, StyleSheetSpecification.cpp:394-401) that the kit never opted into | RCSS only: `tab-index: auto; nav: auto;` on `.st-slot/.st-toggle/.st-btn/.st-chip/.st-seg` + `button, input { tab-index: auto; }` + `.st-seg > button { nav: auto; }` (both RCSS forms). TAB reaches any slot, ARROWS spatially navigate the grid, ENTER fires the slot's REAL click through the same ProdForwardListener path; the `:focus` visuals were already authored (.st-slot:focus → slot-sel decorator) | RCSS parse-clean (battery green at 3 resolutions; a parse failure would break every screen); mechanism cited to RmlUi source lines; behavioral proof at the slots requires a hardware-GPU keypress harness (listed in §6) |
| 6 | Player profile crossed worlds: meta is a global k/v table, so booting a seed that differs from the last-saved world restored the OTHER world's position/inventory/rig (R29 §7.8) | SaveManager.savePlayer/writeBatch wrote player keys globally only (SaveManager.java:313+/916+); the boot applied the global map unconditionally (Main.java:1416+) | Additive dual-write: every player key now also lands seed-scoped as `p<seed>.<key>` (sync path :366-401, async batch :966-975); `readPlayerMeta(seed)` serves the world being booted (legacy globals only when meta.seed matches); seed-aware `readInventory/readSelectedSlot/readEquipment(seed)`; boot + /load use them. BONUS parity fix: the sync path never persisted the worn rig (only the async path did) — `equipped` now saved in both | PersistenceProbe: **145/145** (R29's 140 + 5 new: seed1 keeps position/health/inventory, seed2 keeps its own, per-world selected slots, legacy no-arg law intact, NEVER-saved seed boots EMPTY) |
| 7 | Battery step 26 initially swept a closed UI (my own first cut — the stack was closed before the sweep, so no slot hover could fire; the stale probe content exposed it) | GLGate step-253 closed the stack instead of showing the inventory | Step 253 now leaves the inventory shown; step 26 sweeps it; the battery closes at the end | v3 battery 60/60 |

## 2. FILES CHANGED (R30 workstream)

| File | Why |
|---|---|
| src/main/resources/rmlui_prod/strata.rcss + src/strata.src.rcss | 194+98 px→dp conversions (spritesheet untouched) + tab-index/nav focus rules + R30 provenance note |
| src/main/resources/rmlui_prod/*.rml (14 docs) | 388 px→dp style conversions; machine shell 1200→960dp + drawer 240dp; hover handlers on inventory/character/crafting rows |
| src/main/resources/rmlui_prod/tooltip.rml | NEW — the tooltip overlay (content law: renders the shared ui.tip* model only) |
| src/main/resources/rmlui_prod/MANIFEST.txt | + tooltip.rml (packaged staging) |
| src/main/java/bf/ui/rml/RmlUi.java | DOCS+tooltip (loaded last → paints on top); ui.tip* boot schema; tooltip overlay shown at boot + re-asserted per screen; ui.tipVisible cleared per screen open; `effectiveDensity()` accessor; paperdoll transform correction now density-scaled (:1247-1251) |
| src/main/java/bf/debug/GLGate.java | R30 battery steps 25/251/252/253/26: the uiScale-law proof (density==cappedDensity at 100/200%, box scaling, no-overflow, fixture restore) + the tooltip chain proof (sweep → probe read → mouseout → capture); window-size reads via MemoryStack (the heap-IntBuffer variant crashed the JVM inside glfwGetWindowSize — root-caused and replaced) |
| src/main/java/bf/world/save/SaveManager.java | seed-scoped player meta (dual-write + readPlayerMeta + seed-aware readers + sync-path `equipped` parity) |
| src/main/java/bf/Main.java | boot + /load restore the seed-scoped player profile |
| src/main/java/bf/debug/PersistenceProbe.java | 5 new player-profile isolation checks (145 total) |
| scripts/r30/px_to_dp.py, persistence_probe.sh, run_glgate_res.sh, make_result_zip.py | NEW — the converter, the probe runner, the resolution runner, the packaging script |
| evidence/uifix/DESIGNBRIDGE_SPEC_STATUS_R30.md | NEW — the failed designbridge-audit session's spec-status deliverable (animations/VFX/weapons/bosses/regions vs the spec corpus, file:line evidence) |

## 3. BUILD / TEST / CAPTURE COMMANDS + OUTPUTS

(All java = 21.0.13.1+2 at /home/z/my-project/tools/jdk-21.0.13.1+2.)

1. `bash scripts/compile_only.sh` → `COMPILE OK` (after every batch; 0 errors)
2. `java -cp "build/classes:lib/*" bf.debug.HeadlessTest` →
   `=== HEADLESS TEST: 2449 passed, 0 failed ===` (mid-round ratchet, after the
   UI changes; re-run again at the end — §3.6)
3. `bash scripts/r30/persistence_probe.sh` →
   `settings_roundtrip 104/104`, `corrupt_quarantine 9/9`,
   `world_roundtrip 20/20 + 5 R30 checks`, `writer_drain 7/7` →
   **failing modes = 0** (145 checks; log: evidence/persistence_probe.log)
4. `java -cp "build/classes:lib/*" bf.debug.KitBudgetProbe 1337 8` →
   the ENG-T1 kit gate: baked statics 16,554 cells (100%), dynamic remainder 8,
   **dropped=0 — PASS** (the R15-era overflow is fixed in-tree; my UI changes
   add no per-frame cost — density is resize-time only, tooltips are
   event-driven) (output: evidence/kitbudget_r30.txt)
5. Resolution matrix (production host, full battery at every size):
   - 1280x720: `STRATA_GLGATE_MODE=rmlui bash scripts/run_glgate.sh` →
     **`=== GLGATE: 60 passed, 0 failed, GL errors 0 ===`**
     (log: evidence/glgate_r30_1280.log; the 52 R29 checks + 8 new R30 checks)
   - 1920x1080: `STRATA_GLGATE_PIN=1920x1080 bash scripts/r30/run_glgate_res.sh
     1920 1080` → **60 passed, 0 failed, GL errors 0**
   - 1024x768 (small window, fixture uiScale 1.5 → density capped at 1.0417):
     `STRATA_GLGATE_PIN=1024x768 bash scripts/r30/run_glgate_res.sh 1024 768` →
     **`=== GLGATE: 60 passed, 0 failed, GL errors 0 ===`**
     — density capped at 1.0417, btn-continue 380→396px, no overflow at 1024x768,
     fixture 150% restored, tooltip lit/hidden/captured at the small size. The
     multi-density paperdoll proof landed in this run: `[r29] doll-area raw
     box=512.0,80.0 271.0x219.5 -> corrected x=12.0` — exactly the
     density-scaled correction (512 − 960×1.0417/2 = 12; the doll box itself
     scaled 260x200 → 271x219.5 = ×1.0417).
   - 1280x720 (final, fixture uiScale 1.5 → density 1.0875):
     **`=== GLGATE: 60 passed, 0 failed, GL errors 0 ===`** — fixture 150%
     restored by the gate; the multi-density paperdoll measured in this run:
     `[r29] doll-area raw box=640.0,75.0 283.0x172.95 -> corrected x=118.0`
     (= 640 − 960×1.0875/2; the box scaled 260x200 → 283x173 = ×1.0875)
6. Final ratchet (after ALL R30 changes incl. the persistence work):
   `java -cp "build/classes:lib/*" bf.debug.HeadlessTest` →
   **`=== HEADLESS TEST: 2449 passed, 0 failed ===`** — byte-for-byte the R29
   baseline count. ZERO regressions.
   (log: evidence/headless_final_r30.log)

## 4. CAPTURES

- evidence/captures_1280x720/ — 34 PNGs: the FULL battery set at 1280x720
  (final run, fixture uiScale 1.5 → density 1.0875) + the R30 proof shots
  (uiScale 100% vs 200%, settings + inventory at 200%, the lit-slot tooltip)
- evidence/captures_1920x1080/ — 33 PNGs, every battery capture at 1920x1080
  (genuine pixel sizes in the file names — the legacy shot names carry a
  hardcoded `_1280x720` suffix; archived per R29 practice)
- evidence/captures_1024x768/ — 33 PNGs, the small-window battery at density
  1.0417 (the machine shell fits 1024px with 12px margins — the R29 §7.2
  defect closed on camera)
- Key visual fact, VLM-verified: the tooltip capture shows a rendered dark
  tooltip box with an amber border hanging off the hotbar slot, reading
  "HEWN ROD / STACK MATERIAL x12 / RAW MATERIAL / CARGO" — exactly the
  content the gate's probe read from the live native model.

## 5. ROUND-TRIP RESULTS (temp DB paths only — the real saves/strata.db untouched)

- Settings: 104/104 through a REAL fresh-JVM re-read (R29 law, unchanged).
- World: 20/20 + 5 new R30 checks (seed-scoped player profiles; see §1 row 6).
- uiScale now round-trips AND scales: staged 100% → density 1.0000 measured;
  staged 200% → density 1.0875 measured at 720p (cap law), 1.65 at 1080p,
  1.0417 at 768p — always inside the window.
- Player profile isolation: two seeds in ONE db keep independent
  position/health/inventory/selected-slot; a never-saved seed boots EMPTY
  (fresh spawn) instead of a foreign profile.

## 6. REMAINING FAILURES / LIMITATIONS (honest list)

1. Keyboard focus (#5 in §1): the tab-index/nav/ENTER mechanism is in the RCSS
   and the parse is battery-proven, but a live TAB/arrow/ENTER keypress proof
   needs a hardware-GPU key-injection harness the software-GL gate does not
   have. Mechanism cited to RmlUi source; treat as "wired, pending live-input
   proof".
2. Tooltips are on the high-value rows (inventory hotbar/pack/catalog,
   character strip, crafting recipes). Settings rows show their help text
   inline already (deliberate no-duplication); armor rows show name+label
   inline. Codex/machine rows have no tooltips yet.
3. The paperdoll transform correction is density-parameterized and
   regression-identical at density 1.0 (x=160, byte-equal to R29's measured
   line); the >1.0-density doll captures are DONE: the 1024x768 run measured
   corrected x=12.0 at density 1.0417 with the doll box scaled ×1.0417, and
   the final 1280x720 run measures it at density 1.0875 — the R29-era fixed
   formula would have been off by 960×(dens−1)/2 px at each.
4. Boot-interrupt hazard found and documented: a battery killed mid-uiScale-step
   leaves settings.json at the staged value (my own v1 run crashed exactly
   there — an LWJGL heap-buffer mistake of mine, fixed; the worktree fixture
   was restored to its pre-crash uiScale 1.5 afterwards). The gate's
   fixture-restore law covers graceful exits only.
5. KitBudgetProbe relight-queue warnings during world setup remain (untouched
   this round — renderer workstream, measured PASS on its own gate).
6. The spec-status audit (DESIGNBRIDGE_SPEC_STATUS_R30.md) lists the signed-but-
   unbuilt items honestly — largest: the 56-variable difficulty table (3 presets
   in-tree), combat-VFX 4th-gate proof on hardware GPU, cavitation-bell models.

## 7. VERDICT

The full matrix is GREEN (every run the complete 60-check battery — the R29
52 plus the 8 new R30 checks, none weakened):

| Gate | Result |
|---|---|
| GLGate 1280x720 (density 1.0, v3 run) | **60 passed, 0 failed, GL errors 0** |
| GLGate 1280x720 (fixture 1.5 → density 1.0875, final run) | **60 passed, 0 failed, GL errors 0** |
| GLGate 1920x1080 | **60 passed, 0 failed, GL errors 0** |
| GLGate 1024x768 (fixture 1.5 → density 1.0417) | **60 passed, 0 failed, GL errors 0** |
| HeadlessTest (final, after ALL changes) | **2449 passed, 0 failed** (== R29 baseline) |
| PersistenceProbe | **145/145** (R29's 140 + 5 new isolation checks) |
| KitBudgetProbe 1337/8 | dropped=0 — PASS (statics baked per chunk) |

No check was weakened; all battery additions are additive; no world-texture
or renderer path was touched (no blur risk), and no per-frame cost was added
(no lag risk). The performance guard held: the same software-GL frame pacing
as the baseline runs (fps≈10 llvmpipe, simTickMs≈2.1) and the ENG-T1 kit gate
stays PASS.
