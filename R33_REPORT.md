# STRATA R33 ROUND REPORT — THE UI SYSTEM v2 "LAMPWORK"

    Round:  R33 (the operator-ordered UI system implementation + the
            R32 continuation work)
    Order:  "IMPLEMENT THIS AS THE UI SYSTEM FOR THE GAME. MAKE SURE TO
            USE SUPER THINKING ... THE DESIGN SHOULD BE WAY BETTER THAN
            THIS. THINK HARD AND CONTINUE UR TASKS TOO" + "SWARM IT"
    Inputs: upload/strata-ui-v3.html (the interactive prototype),
            upload/strata-paused-world.html (the paused-world mockup),
            the R32 continuation plan, the live RmlUi production stack.
    Laws:   NO LAG. NO BLUR. No binding weakened. One complete overlay ZIP.

---

## 0. THE MANDATE, PARSED

The operator supplied two UI mockups of the same game and ordered them
implemented AS the UI system — with a design "way better than this" —
while ALSO continuing the standing task queue (the R32 continuation
plan's performance work). Both halves shipped this round.

## 1. THE DESIGN DECISION (design-first, per the standing order)

Two mockups = one game in two visual generations. Both were fully
extracted first (every color, font size, absolute coordinate, component
metric, interaction timing — the complete design contract lives in
`docs/R33_DESIGN_UI_V2.md`), then the CRITIQUE was written before any
code: the mockups' fixed 1600x900 letterbox stage, absolute-px panels
with zero reflow, whole-screen innerHTML re-renders that destroy
focus/scroll, mouse-first interaction with no keyboard/gamepad story,
magic-numbered motion with half-covered reduced-motion, and two
divergent token generations.

**Verdict: adopt the mockups' ART DIRECTION; keep the production stack's
ENGINEERING** (dp shell + density cap, data-bound in-place updates,
revision-gated pushes, bounded scroll viewports, tab-index/nav:auto
focus laws, the tooltip contract, the GLGate proof battery). The result
is the mockups' identity — warmer, lamp-lit, physical — on a chassis
that already solves every engineering complaint the critique found.

## 2. WHAT R33 DELIVERS (the v2 "LAMPWORK" language)

| # | Change | Where |
|---|---|---|
| 1 | **The v2 palette** — bone ink `#dcd8cc`, lamp gold `#f2d59a`, brass `#c79a4b`, cyan live-current `#66f0ff` (power only), danger `#e0685a`, warm-neutral surfaces `#0b0d10/#10141a/#151a21`; the disabled ink lifted to `#8a877e` (>= 4.5:1 contrast fix) | `design/rmlui_design/00_design_system/tokens.css` (recreated token source) -> `gen_design.py` flatten -> `strata.rcss` |
| 2 | **Marcellus** — the mockups' display serif — ships bundled (OFL), registers, and speaks every display moment at the 400-only weight law; controls move to Barlow SemiBold (the v3 button voice) | `fonts/Marcellus-Regular.ttf`, `fonts/MANIFEST.txt`, `RmlUi.FONTS`, `strata.src.rcss` |
| 3 | **The v2 texture atlas** — notched-corner panels with baked 2px brass corner rivets (the paused-world "mounted instrument" framing), bone-hairline slot cells, the baked radial lamp wash inside the selected-slot sprite, cyan live-current toggle pill, brass-edged keycap slab — painted from the SAME tokens, into the FROZEN sprite coordinate map (zero RCSS coordinate churn) | `scripts/r22/gen_design.py` (the R22 band-paste ordering bug also fixed) |
| 4 | **The v3 selection glow** — the slot-sel ninepatch gains the baked radial wash AND a live `box-shadow: 0 0 26dp rgba(242,213,154,0.2)` glow (RmlUi 6 GeometryBoxShadow, verified in the vendored source) | `.st-slot--sel`, `.st-slot:focus` |
| 5 | **The lamp hover law** — the v3 directional wash `linear-gradient(90deg, #f2d59a2b, transparent)` on buttons, menu rows and list rows | `.st-btn:hover`, `.st-menu-btn:hover`, `.st-row:hover` |
| 6 | **The signature motifs** — the Marcellus wordmark with the lamp "A" + "AURELIA-IX" subtitle on the main menu; the v3 left-heavy scrim (`#07090c` 97->78%) behind the main menu + pause; the **strata rail** (five sector diamonds, Shelf lamp-lit) inside the left margin of every workspace document | `.st-wordmark`, `.st-sub`, `.st-scrim--left`, `.st-rail*` + the 5 documents |
| 7 | **The segmeter** (the v3 3dp 10-segment meter) + the `strata-current` keyframes flow pulse (GPU-side opacity animation, zero CPU cost) | `.st-segmeter*`, `@keyframes strata-current`, `.st-flow` |
| 8 | **The HUD repaint** — the v3 gameplay palette: Health `#a5392f`, Stamina `#77906a`, Armor `#a8a397`, boss band `#8e2f28`, bone track/bone ink, warning laws preserved (low-health RED, exhausted RED) | `bf/gfx/Hud.java` |
| 9 | **The motion accessibility row** — "Reduce interface motion" (BOOL, default OFF): every one of the 15 document bodies carries `data-class-reduced-motion="ui_reducedMotion == 1"`; the row flips the class the same frame and the `.reduced-motion *` law (transition:none, animation:none) takes over. Live consumer: the edge-gated `ui.reducedMotion` model push (a raw per-frame set would bump the revision counter — the R25 zero-churn law) | `SettingsRegistry`, `RmlUi.java`, all 15 `.rml` bodies |
| 10 | **Version stamp** — STRATA R33 in pause + main menu | `Screens.bindPause` |

## 3. THE CONTINUATION WORK (kept moving, as ordered)

| Ticket | Change | Evidence |
|---|---|---|
| 4 — relight coalescing | The relight ring was pure dedup-free work: the BFS re-enqueues the same cell many times per edit wave and each entry is only a "revisit" hint (relightCell recomputes from live chunk state). A primitive `LongOpenHashSet` membership beside the ring drops duplicates at enqueue (one queued revisit per cell), releases at poll, releases at shed. The `relight_dropped` metric goes live (was an honest unwired zero since R32): the World counts every job the overflow guard sheds; 0 is the normal-session law | battery `r33 perf P1`: 5 duplicate enqueues queue ONE job, a distinct cell still queues, a full drain releases membership for a fresh re-enqueue, shed=0 |
| — | `BenchMode`'s `relight_dropped` column wired to the World counter | battery `r33 perf P2` |
| — | The 300 s stress bench with the R32 instrumentation (`--bench-frames-out` CSV) run for the round's evidence set | `evidence/r33/bench_*_r33.csv` |

**The bench's honest finding (recorded, not hidden):** the 300 s stress
scenario (409 meshed chunks, 660 world chunks, structures + machinery +
boss arenas) FLOODS the relight queue during world setup — depth peak
493,756, and the v5.6 overflow guard shed a cumulative 1,500,000 jobs
(the designed loud last-resort, NOT a silent drop). The coalescing
removed the DUPLICATE class of work (proven by P1); the remaining flood
is worldgen volume, and the documented fix path is the continuation
plan's Ticket 4 remainder (near/far priority + chunk-level dirty
fallback). Normal-session law: the battery world records shed=0.
gc_pause_ms total 0.0 across all 254 measured frames — the NO LAG
guardrail holds under the stress scenario.

## 4. VERIFICATION (real commands, this round)

- Recycle repair (TWICE this session): `/tmp` prunes took the JDK,
  `build/classes`, the 14 pinned `lib/` jars AND 7 source files
  (AttackDefs, CueBank, R16/R17/R22Checks, LinuxIme,
  WaterRegionRegistry). All restored (jars from the R29 chunked zip,
  sources from the R29 zip — none were in the R32 changed set), the
  full tree recompiled clean, the shader shadow-copy law re-synced.
- Compile: **COMPILE OK** (286 sources, zero errors).
- HeadlessTest: **2514 passed, 0 failed** (2486 R32 baseline + 28 new
  R33 checks; nothing weakened). Log: `evidence/r33/headless_final_r33.log`.
- GLGate rmlui battery, Xvfb + real window, software GL, all three
  pins (see the gate logs + captures in `evidence/r33/`).
- KitBudgetProbe (ENG-T1 statics budget, seed 1337): **statics
  drawn=ALL(16554), dynamics drawn=8, dropped=0 — PASS**.
- New battery checks (28 total, `bf.debug.R33Checks`): the font
  pipeline (A1-A3), the token pipeline (B1-B3), the R32 overflow-law
  byte-integrity across regeneration (C1), the frozen sprite map
  (D1), the motif set (E1), the 15-document binding census after the
  restyle (F x15), the relight coalescing live-world probe + the
  metric wiring (P1-P2).

## 5. THE REDLINES (unchanged, all re-proven)

- **NO BLUR**: no sampler, mip, icon-scale or atlas filter touched;
  the sampler-proof law still reads `mag=9728(ok)` at boot; the R32
  overlay's no-settings.json rule carries over (this zip ships no
  user-owned file).
- **NO LAG**: the only new per-frame work is ONE edge-gated primitive
  boolean compare (`lastReducedMotion`) — no allocation, no model
  churn; the flow pulse is a GPU-side opacity animation; the relight
  coalescing REMOVES redundant CPU work. KitBudgetProbe green.
- **No binding weakened**: the 15-document census pins every
  gate-clicked id, every data-action/data-for/data-if/data-attr/data-
  class/data-event expression string byte-for-byte; the GLGate
  geometry laws (the 48dp hotbar origin, the settings scroll
  container, `.st-shell` non-scroll) untouched.
- **One complete overlay ZIP**: `STRATA_R33_OVERLAY.zip` — every
  changed + new file (see `MANIFEST_R33.txt` inside), chunked mirror
  + joiners beside it for recycle insurance, SHA256 recorded.

## 6. HONEST LIMITS

1. Software-GL evidence: llvmpipe cannot express real-GPU frame-rate
   or visual-quality claims (standing since R21); the three gate
   resolutions prove layout/binding/action correctness, not beauty.
2. The physical reduced-motion proof (the class actually flipping)
   needs the native host under a live setting toggle — the chain is
   pinned structurally (row + num slot + 15/15 body attributes) and
   the data-class mechanism is the same one the gate already proves
   live (`data-class-sel` on chips/rows).
3. The two mockups' interactive-sector map (the concentric-ring grid
   screen) and the fabricator power-diagram are NOT screen-for-screen
   clones: STRATA's real grid/codex/machine screens keep their
   production data models, now wearing the v2 language. The mockups
   are design sources, not spec documents (their prototype buttons
   were fake — see the design doc critique).
4. The 17 asset-report errors (boss clip bone names) + 13 machine
   placeholder rigs remain (authoring backlog, unchanged).

## 7. THE ARTIFACT

**STRATA_R33_OVERLAY.zip** — the COMPLETE changed+new file set (see
`docs/R33_README_INSTALL.md` inside): 8 changed Java sources, the
regenerated theme + source RCSS, the repainted atlas textures, all 15
restyled documents, the Marcellus font, the recreated token source,
the design doc, this report, the install README, the continuation
plan, the R33Checks battery, the evidence set (gate logs at all three
resolutions + captures + bench CSVs + battery log). Chunked mirror +
joiners beside it. SHA256 in SHA256SUMS_R33.txt.
