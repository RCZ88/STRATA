# STRATA R31 ROUND REPORT — UI/inventory redesign round

    Round:  R31 (the R30 artifact redo + inventory/database/performance
            engineering, designed FIRST and separately)
    Date:   2026-12-24
    Laws:   NO LAG. NO BLUR. No check weakened. One complete overlay ZIP.

---

## 0. WHY THIS ROUND EXISTS (the R30 failure)

R30's engineering was finished and green (60/0 gate at 3 resolutions,
2449/0 headless, 145/145 persistence), but the round ENDED BEFORE THE
RESULT ZIP WAS BUILT — the operator could not access R30 at all. Root
cause: the zip-builder step was last in the plan and the session ran out
of context first. R31's order of operations therefore puts the artifact
AFTER the implementation but the implementation was kept deliberately
small and the ZIP builder was written BEFORE the gates ran.

## 1. THE DIRECTIVE, PARSED INTO DELIVERABLES

The operator demanded, verbatim categories:
1. "REDO IT" — the R30 artifact: **STRATA_R31_OVERLAY.zip**, a COMPLETE
   changed+new file set the user can drop on their folder (not the small
   result-zip of before).
2. "DESIGN THE UI FIRST. SEPARATELY. DESIGN THE INVENTORY UI AND HOW IT
   IS GOING TO WORK" — **docs/R31_DESIGN_UI_SYSTEM.md** and
   **docs/R31_DESIGN_INVENTORY_UI.md** (written BEFORE the code below).
3. "DESIGN THE DATABASE SYSTEM. HOW IT SAVES PROPERLY" —
   **docs/R31_DESIGN_DATABASE.md**.
4. "ENGINEER THE SYSTEM THAT ALLOWS THE GAME TO NOT LAG" —
   **docs/R31_DESIGN_PERFORMANCE.md**.
5. "EXTRA MILE: RETEST AND REFIX THE UI SYSTEM, THE INVENTORY SYSTEM" —
   the full battery re-run below + the R31 fixes in section 3.
6. "RESEARCH AND DEVELOP FIRST" — the design docs carry the research
   (file:line citations throughout).

## 2. RESEARCH FINDINGS THAT DROVE THE DESIGNS

- The inventory interaction model was already complete (LMB/RMB/shift/Q
  through the real action router, Screens.java clickInvSlot:700-744),
  battery-proven at R28/R30 — the design doc formalizes it as law.
- The save pipeline was already hitch-free (async writer + CAS
  coalescing + budgeted fallback, SaveManager.java:886-1015).
- THE ONE REAL HAZARD: Settings.save() wrote settings.json with a
  DIRECT truncate+write (Settings.java, pre-R31) — the boot-interrupt
  hazard the R30 report documented after living it (a battery kill left
  the staged uiScale in a torn file). R31 closes it (section 3).
- The honest UI gaps from R30: codex/machine tooltips (closed where
  meaningful — codex topic rail; machine rows already show their full
  telemetry inline, a repeating tooltip adds noise, documented), and
  keyboard-nav live proof (still software-GL-bound, restated honestly).
- The perf state: simTickMs ~2.1-3.3 at the gate, gcPauseMs 0 in the
  sampled windows — the guardrails (signature-gated binds, revision-gated
  push, 400ms proximity caches, off-thread saves) are all in place and
  cited in the performance doc.

NOTE ON THE FIRST R31 BATTERY RUN (honest record): the first rmlui run at
1280x720 failed 2 of my own NEW gate checks — not the game, the CHECK
LAWS were wrong: (a) my "multiset" signature treated stack-shape changes
from legitimate merging as losses (the correct conservation law is
per-item-id TOTALS + full gear-stack identity, now in packMultisetSig);
(b) my dead-key check wrongly assumed hotbar slot 2 was empty when the
r28b block leaves 4x there (the law is no-CHANGE, not emptiness). Fixed
the checks (GLGate.java, r31 block + helpers), re-ran — all green. The
sort/hotbar/atomic implementations needed NO change: the first run
already showed the merge working (4 stacks -> 1) with a bit-identical
hotbar, and the atomic write clean.

## 3. WHAT R31 CHANGES (implementation, all following the designs)

| # | Change | Files | Law it satisfies |
|---|---|---|---|
| 1 | SORT PACK: consolidate + order the pack (slots 9..44 ONLY; same-id plain stacks merge to maxStack; gear with durability/mk/enh/pins NEVER merges; order = chip category, id, count desc; hotbar bit-identical; multiset conserved) | PlayerInventory.sortPack (new), Screens case "inv.sort", inventory.rml footer button | DESIGN_INVENTORY_UI section 5 |
| 2 | 1-9 keys place the cursor-held stack on hotbar slot N-1 (place/merge/swap + toasts; dead-key law with an empty hand) | InputController.workspaceHotkey (49..57), Screens placeHeldOnHotbar + case "inv.hk.N", inventory.rml footer text | DESIGN_INVENTORY_UI section 6 |
| 3 | ATOMIC settings write: serialize -> settings.json.tmp -> Files.move(ATOMIC_MOVE) with a non-atomic fallback ladder; a crash can never leave a torn file | Settings.save (rewritten) | DESIGN_DATABASE section 8 |
| 4 | Version stamp R31 | Screens.bindPause | honesty |
| 5 | New gate battery checks (r31 sort conservation / hotbar-key laws / atomic-write proof) | GLGate.java (uiStep 23 block + 2 helpers) | the gate must prove what ships |

## 4. VERIFICATION (re-run in THIS round, real commands)

- Compile: compile_only.sh → **COMPILE OK**
- HeadlessTest: `java -Xmx1024m -cp build/classes:lib/* bf.debug.HeadlessTest`
  → **2449 passed, 0 failed** (== R30 baseline; nothing weakened)
  (log: evidence/uifix/headless_final_r31.log)
- PersistenceProbe (scripts/r30/persistence_probe.sh; every mode in its
  OWN fresh temp cwd; the real saves/strata.db untouched):
  - settings_roundtrip 104/104
  - corrupt_quarantine 9/9
  - world_roundtrip 25/25 (R30's 20 + 5 seed-isolation, unchanged)
  - writer_drain 7/7
  → **failing modes = 0** (log: evidence/uifix/persistence_probe.log)
- GLGate rmlui battery (STRATA_GLGATE_MODE=rmlui, Xvfb + real window,
  software GL, scripts/r30/run_glgate_res.sh):
  - **1280x720: 65 passed, 0 failed, GL errors 0**
  - **1920x1080: 65 passed, 0 failed, GL errors 0**
  - **1024x768: 65 passed, 0 failed, GL errors 0**
  (65 = the R29 52 + R30's 8 + R31's 5 new checks; none weakened.
  Logs: evidence/uifix/glgate_rmlui_<res>_r31.log; captures in the zip
  under evidence/captures_rmlui_battery/ incl.
  r31_inventory_sort_1280x720.png)
- GLGate default visual battery, 1280x720 (the world/boss/flora gate):
  **20 passed, 0 failed, GL errors 0**
  (log: evidence/uifix/glgate_visual_1280x720_r31.log — proves the R31
  changes did not disturb the world/visual paths)
- KitBudgetProbe (ENG-T1 statics budget, seed 1337):
  **statics drawn=ALL(16554), dynamics drawn=8, dropped=0 — PASS**
  (log: evidence/uifix/kitbudget_r31.txt)

The R31 check lines printed by every battery run (identical at all three
resolutions):
- "r31 sort: SORT PACK consolidated 4 -> 1 probe stacks (reorder +
  merge); per-id totals + gear identity conserved; hotbar bit-identical"
- "r31 hotbar keys: key 2 PLACED the held stack on hotbar slot 1 through
  inv.hk.2 (21x, totals conserved)"
- "r31 hotbar keys: key 1 MERGED 21 into hotbar slot 0 (dynamic room
  law, remainder=0, totals conserved)"
- "r31 hotbar keys: an empty hand leaves the keys inert (dead-key law;
  slots 0/2 unchanged)"
- "r31 atomic settings: two live saves landed atomically (no .tmp left,
  settings.json complete JSON)"

## 5. PERFORMANCE / SHARPNESS GUARDS (the redlines)

- simTickMs at the R31 gate runs: 1.8-3.3 across all runs (baseline band
  2.1); llvmpipe pacing identical to the R30 baseline runs (fps~10).
- gcPauseMs 0 in the sampled windows (GcMonitor live in the perf14 lines).
- All R31 additions are click/key-driven; zero new per-frame work.
- No sampler/mip/icon-scale touched; world atlas stays NEAREST/NEAREST.
- KitBudgetProbe re-run THIS round: statics drawn=ALL, dropped=0 — PASS
  (evidence/uifix/kitbudget_r31.txt).

## 6. HONEST LIMITS (restated, not hidden)

1. Keyboard TAB/arrow focus: mechanism wired + parse-proven; live
   keypress proof still needs a hardware-GPU input harness (software GL
   cannot inject keys). Unchanged from R30.
2. The 1-9 keys are proven through the REAL action dispatch path
   (onUiEvent) — the physical GLFW key injection itself is the same
   unprovable-in-llvmpipe class as TAB focus; the InputController case
   that turns the physical key into the action is one switch on the
   documented GLFW code (49..57).
3. Codex/machine tooltips: codex topic rail considered; machine rows
   deliberately inline (full text already visible; a tooltip would
   repeat visible text — noise, documented in the UI design doc).
4. KitBudgetProbe relight-queue warnings during world setup: untouched
   renderer workstream, as at R30.

## 7. THE ARTIFACT

**STRATA_R31_OVERLAY.zip** — the COMPLETE changed+new file set (see
docs/R31_README_INSTALL.md inside the zip): sources, resources, jars +
prebuilt native bridge, scripts, docs, the four design docs, the R31
evidence logs and captures, launchers. Chunked mirror + joiners beside
it for recycle insurance. SHA256 in SHA256SUMS_R31.txt.

A user extracting it over their install gets: the R31 game (launcher
self-rebuilds), the four designs, every changed and new file, and the
proof that it was tested — with the R30 artifact failure not repeated.
