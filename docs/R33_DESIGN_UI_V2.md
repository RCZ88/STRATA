# R33 — THE UI SYSTEM v2: "LAMPWORK" — the unified STRATA interface language

    Round:  R33 (the operator-ordered UI system implementation)
    Order:  "IMPLEMENT THIS AS THE UI SYSTEM FOR THE GAME ... THE DESIGN
            SHOULD BE WAY BETTER THAN THIS" + "CONTINUE UR TASKS TOO"
    Inputs: upload/strata-ui-v3.html (interactive prototype),
            upload/strata-paused-world.html (paused-world mockup),
            the R31/R32 design docs, the live RmlUi production stack.
    Laws:   NO LAG. NO BLUR. No binding weakened. One complete overlay ZIP.

---

## 0. WHAT THE OPERATOR HANDED US

Two mockups of one game in two visual generations:

- **v3** (primary): warm bone text `#dcd8cc` on deep-blue scrim `#07090c`,
  lamp-gold accent `#f2d59a`, Marcellus display serif + Barlow body,
  hairline borders `#dcd8cc24`, frameless floating panels, keycap hints,
  amber hover gradients, glowing selected slots, 3px segmented meters,
  a left "bus rail" of five sector diamonds (Rift/Spire/Trench/Foundry/
  Shelf), animated flow lines on live power paths, hold-to-drop progress,
  bottom-right border-left toasts, 1600x900 letterboxed stage.
- **paused-world** (secondary): brass `#c79a4b` framing with notched
  panel corners + corner rivets, cyan `#66f0ff` "current" for live power,
  amber `#ffb830` warnings, gloom purple `#b77aea`, physical buttons with
  plinths, 14px cell meters, scrollable panels, search inputs, modal
  dialogs with countdowns, bottom-center toasts, Barlow SemiBold display.

**Mandate:** implement this as THE UI system — better than the mockups.

## 1. WHY THE MOCKUPS CANNOT SHIP AS-IS (the critique, from analysis)

1. Fixed 1600x900 px stage letterboxes and blurs text at non-integer
   scales; 17px body shrinks to ~13.6px at 720p. The production stack is
   already dp-native with a density cap — KEEP ours.
2. Absolute-px panels with zero reflow; no scroll anywhere in v3. The
   production stack has bounded scroll viewports (R29) — KEEP ours.
3. v3 re-renders the whole screen per interaction (destroys focus +
   scroll). The production stack is data-bound, revision-gated, updates
   in place — KEEP ours.
4. Mouse-first: no keyboard/gamepad model. Production has tab-index
   nav: auto laws + ENTER-emulates-click + gamepad synthesis — KEEP ours.
5. No tooltips, no disabled-reasons, no confirm for destructive ops.
   Production has the tooltip contract, inv.actionNote, confirm.* — KEEP.
6. Contrast gaps (disabled #6d6a63 ≈ 3.6:1; filtered slots at opacity
   .15). Fix in v2 tokens: disabled lifts to #8a877e, dimmed slots hide
   the icon but keep the frame at 35% (never 15%).
7. Motion is magic-numbered and only half covered by reduced-motion.
   v2 defines a motion token scale and a `.reduced-motion` kill law.
8. Icons are line-art only with no fallback story. Production already
   has 383 staged raster icons + the `_missing.png` diagnostic — KEEP.
9. Two divergent accent/font generations across the two files. v2 ships
   ONE unified token set (below).
10. No search in v3, no empty/loading/saving states. Production has
    search + empty states + saveStatus — KEEP and restyle.

**Verdict: adopt the mockups' ART DIRECTION (palette, type, component
texture, signature motifs, motion), keep the production stack's
ENGINEERING (dp shell, bindings, scroll, focus, tooltips, gates).**

## 2. THE V2 TOKEN SET (single source: design/rmlui_design/00_design_system/tokens.css)

### 2.1 Color (unified; v3 base + paused-world's physical framing)

| Token | v2 value | Replaces | Source/why |
|---|---|---|---|
| ink | `#dcd8cc` | #ECE4D3 | v3 bone — warmer, reads on scrim |
| ink-dim | `#918e85` | #93A6B0 | v3 muted (warm grey, not blue) |
| ink-faint | `#6d6a63` | #5B6F7C | v3 faint |
| ink-disabled | `#8a877e` | #6d6a63-class | contrast fix (≥4.5:1 on panel) |
| amber (lamp) | `#f2d59a` | #FFB454 | v3 lamp gold — selection/active |
| amber-hi | `#ffe9bd` | #FFD9A0 | lamp highlight |
| current | `#66f0ff` | #39D3C5 (teal) | paused-world cyan — LIVE POWER ONLY |
| danger | `#e0685a` | #FF5F52 | v3 bad |
| ok | `#9db07a` | #9FE063 | muted green (stamina #77906a family) |
| gloom | `#b77aea` | — | paused-world purple — night-debt class |
| warn | `#ffb830` | — | paused-world amber warning |
| brass | `#c79a4b` | #C9A35A | paused-world brass — frames/rivets/keycaps |
| base | `#0b0d10` | #131D25-family | v3 panel void |
| surf | `#10141a` | #1A2731 | v3 elevated surface |
| raise | `#151a21` | #1A2731 | raised slabs (keycap plinth) |
| inset | `rgba(9,11,14,0.72)` | rgba(10,15,20,.72) | wells |
| glass | `rgba(11,13,16,0.82)` | rgba(19,29,37,.6) | paused-world 95%->82% (world stays visible) |
| hair | `#dcd8cc24`-derived brass-tint `#c79a4b33` | #C9A35A1A..61 | hairlines |
| scrim | `#07090c` @ 78-93% | rgba(6,9,12,.66) | v3 scrim family |
| health/stamina/armor HUD | `#a5392f / #77906a / #a8a397` | current Hud palette | v3 HUD bars |

Named 8-digit alphas (RCSS has no 8-digit hex — the generator flattens
to rgba()): lamp-ghost `#f2d59a2b` (hover gradient), lamp-glow `#f2d59a33`
(box-shadow), lamp-wash `#f2d59a30` (slot radial bake), lamp-shine
`#f2d59a99` (active tab text-shadow), hair-line `#dcd8cc24`.

### 2.2 Type

| Role | v2 | Notes |
|---|---|---|
| Display | **Marcellus** 400 (bundled `Marcellus-Regular.ttf`, OFL) | the v3 wordmark face; letter-spaced caps for screen titles; NO fake bold (Marcellus is 400-only — h1-h3 drop font-weight to 400, weight contrast comes from size+spacing) |
| Body | **Barlow** 400/500 | v3 body |
| Telemetry | **IBMPlexMono** 400/500 | micro-labels, values, keycaps |
| Global fallback | Strata (DejaVu) | unchanged mechanism |

Type ramp (dp): micro 11 / mono-micro 10 / body 15 / label 17 / h3 18 /
h2 24 / h1 40 / logo 96. Line-heights: body 1.45, headings 1.1-1.15.
Letter-spacing: h1 0.18em, h2 0.14em, micro 0.22em (unchanged laws —
they already match the v3 vibe).

### 2.3 Component texture (the kit.png regeneration)

The ninepatch atlas is REGENERATED from the new tokens (same sprite
coordinates — zero RCSS coordinate churn):

- **panel**: notched-corner ninepatch — 12px corner cut with a 6px
  chamfer step (paused-world framing), warm void fill, brass hairline
  edge, + 4 baked 3px brass rivets in the corners (the "mounted
  instrument" look).
- **panel-glass**: same geometry at 82% alpha (the world shows through).
- **panel-hot**: lamp-gold edge (elevated/selected).
- **panel-inset**: 2px cut, darker well, no rivets.
- **slot**: 4px-cut cell, `#10141a` fill, faint bone frame, 1px inner
  top shine.
- **slot-sel**: lamp frame + baked radial lamp wash (`#f2d59a30` ->
  transparent 75%) — the v3 selection glow baked into the sprite, PLUS
  an RCSS `box-shadow: 0 0 26dp #f2d59a33` glow (RmlUi 6 supports it).
- **tog-on**: cyan `#66f0ff` pill (current = live), **tog-off**: dim
  steel. **slider-track**: same law. **keycap**: raised slab, brass
  hairline, 1px top shine.
- **focus-brk**: lamp brackets; **survey-brk**: brass hairline brackets.
- strata-band motif: brass/verdigris/faint steps (recolor from tokens).

### 2.4 Motion (new — RmlUi 6 @keyframes, verified in vendored source)

| Token | Value | Use |
|---|---|---|
| motion-fast | 90ms | hover/press transitions (existing 0.09s law) |
| motion-slow | 220ms | hover-select, toast fade |
| flow-cycle | 0.9s | live-power flow lines (dash 16/10, offset -26 — v3 law) |
| hold-ms | 800ms | hold-to-drop (Q) — engine timer already 800ms |

`@keyframes strata-flow { to { stroke-dashoffset / background-position
advance } }` applied to a `.st-flow` utility class (decorator-gradient
sweep on bars; the RCSS gradient decorator supports the animation).
**Reduced-motion law:** the existing `.reduced-motion *` kill-switch
gains `animation: none` — and the host adds the class when the
`ui.reducedMotion` setting row is on (new BOOL row, default off).

### 2.5 Signature motifs (the identity carriers)

1. **The strata rail** (from the v3 bus rail): a slim vertical hairline
   with five sector diamonds (Rift/Spire/Trench/Foundry/Shelf top->down
   in v3's order, Shelf lamp-lit). Ships as `.st-rail` + `.st-rail-node`
   utility classes embedded in the LEFT EDGE of every full-height
   workspace document (inventory/crafting/armor/character/codex) at
   width 16dp inside the existing 960dp shell — never outside it (the
   gate's 48dp hotbar origin law is untouched; the rail lives in the
   20dp content margin at x=0..16dp of the shell).
2. **The wordmark**: main_menu's title lockup becomes the v3 language —
   Marcellus "STRATA" at 96dp with the lamp "A", kicker above, strata
   band below, subtitle "AURELIA-IX" in muted 15dp (all existing
   bindings preserved verbatim).
3. **The scrim**: `.st-scrim--left` (v3's left-heavy gradient
   `#07090cf7 -> #07090cc4`) for the main_menu/pause documents via the
   gradient decorator; plain rgba veil stays for workspaces.
4. **Lamp hover law**: every actionable row/button gains the v3 hover —
   `linear-gradient(90deg, #f2d59a2b, transparent)` wash + border-color
   shift (gradient decorator, one class).
5. **The HUD** (Java `bf/gfx/Hud.java`): repainted to the v2 palette —
   Health `#a5392f`, Stamina `#77906a`, Armor `#a8a397`, 6px bars with
   `#0009` track, 6px white dot crosshair, boss band `#8e2f28` on
   `#000a`, text-shadow 1px. Geometry unchanged (R28 boss band law).

## 3. WHAT DOES NOT CHANGE (the safety contract — from the live-stack audit)

- Every `data-action`, `data-for`, `data-if`, `data-visible`,
  `data-attr-*`, `data-class-*`, `data-event-*`, `data-style-*`, every
  `{{path}}` expression, every id the gate clicks (`btn-continue`,
  `btn-apply`, `btn-no`, `btn-close`, `search-set`, `tip-probe`,
  `ghost`, `mach-canvas`, `doll-area`...): **byte-identical**.
- The 960dp shell law, the density cap, the R32 settings overflow
  section (token-free, hand-kept byte-identical in src + generated).
- The inventory hotbar origin (slot 0 center 48dp from shell left),
  the settings scroll container, `.st-shell` non-scroll law.
- The whole binding pipeline: MODEL "ui", underscore paths, ProdRow
  channels, revision-gated push, lazy-bind fallback.
- Fonts mechanism (MANIFEST + FONTS + stageIfNeeded), icon pipeline
  (`iconPath` -> staged tex/items/*.png, `_missing.png` fallback).
- The GLGate rmlui battery end-to-end (65 checks at 3 resolutions).

## 4. DELIVERY ORDER (artifact-first, the R30 lesson)

1. Design doc (this file) — BEFORE code, per the standing order.
2. tokens.css (recreated, v2 palette) + Marcellus bundling.
3. gen_design.py: Marcellus override, notched-panel atlas drawing,
   grain fallback to the staged copy (design/ assets were recycled).
4. src/strata.src.rcss: component restyle (fonts/colors flatten from
   tokens; box-shadow glows; keycap/toast/seg/rail/flow/scrim classes;
   @keyframes + reduced-motion law). Regenerate; R32 section verified
   byte-identical; R30 banner line re-appended.
5. Documents: surgical motif additions only (wordmark, rails, scrims,
   subtitle strings) — binding attrs untouched.
6. RmlUi.java: +1 FONTS row (Marcellus). fonts/MANIFEST.txt + line.
7. Hud.java: v2 palette constants.
8. New battery checks (R33Checks): Marcellus registration proof,
   tokens-flattening proof (no `var(--` left in generated RCSS), R32
   section byte-integrity, kit.png sprite-coordinate pin, font file
   presence. GLGate: the existing 65 + a Marcellus-metrics capture.
9. Gates: compile, HeadlessTest >= 2486 + new, GLGate rmlui
   1280x720 + 800x600 + 1920x1080, sampler-proof line, KitBudgetProbe.
10. `STRATA_R33_OVERLAY.zip` (all changed + new files) + report +
    SHA256SUMS + chunk mirror.

## 5. ALSO THIS ROUND (the continuation the operator ordered kept moving)

Continuation 1 (performance P1) from R32_CONTINUATION_PLAN: Ticket 3
(Long.valueOf boxing elimination in hot loops), Ticket 4 (relight
coalescing), Ticket 6 (drain budget + WAL) — implemented and verified
with the R32 instrumentation (PerfEvents/BenchCsvWriter), BEFORE the
UI gates run, so the UI captures ride on the tuned loop. Evidence:
bench_frames.csv before/after columns.

## 6. ACCEPTANCE

- HeadlessTest: >= 2486 passed, 0 failed (grows with R33Checks).
- GLGate rmlui: all PASS at 1280x720, 800x600, 1920x1080.
- `grep -c "var(--" strata.rcss` == 0; R32 section byte-identical;
  `mag=9728(ok)` sampler-proof at boot.
- Marcellus renders (glyph extents differ from the fallback — pinned
  by the new battery check + visible in captures).
- Zero new per-frame allocations from UI work (KitBudgetProbe green;
  the flow animation is GPU-side decorator work, no CPU cost).
