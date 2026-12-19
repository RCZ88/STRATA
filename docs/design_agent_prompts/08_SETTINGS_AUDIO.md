# 08 — SETTINGS: AUDIO TAB (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and `05_SETTINGS_SHELL_AND_ROWS.md`. Reuse the shared shell, rows, footer, modals and toasts.
> **Output folder:** `design/rmlui/07_settings_audio/`

---

## 1. Assignment

Design the **Audio** tab: four volume faders (Master, SFX, Ambient, UI) plus UI ticks, with live level readouts, an audio test, and a mute-all action. Make it feel like a **field mixing console / radio room** belonging to STRATA — warm analog-meter precision against the glass-and-brass system, not four generic horizontal sliders.

---

## 2. Real settings & live data (authoritative)

### Settings rows

| Setting ID | Label | Type | Default | Range | Help |
|---|---|---|---|---|---|
| `audio.masterGain` | Master volume | NUMBER % | 50 | 0–100 | The AudioBus master fader, applied live. |
| `audio.sfxGain` | SFX volume | NUMBER % | 100 | 0–100 | Block, combat and world event fader, applied live. |
| `audio.ambientGain` | Ambient volume | NUMBER % | 80 | 0–100 | Weather loop and ambient channels, applied live. |
| `audio.uiGain` | UI volume | NUMBER % | 70 | 0–100 | Menu clicks and UI ticks, applied live. |
| `audio.uiTicks` | UI ticks | BOOL | ON (true) | — | Soft relay click on every menu action. |

### Live readouts & bindings

- `audio.masterLive` — live master value/percentage readout.
- `audio.sfxLive` — live SFX readout.
- `audio.ambientLive` — live ambient readout.
- `audio.uiLive` — live UI readout.
- `audio.lastDispatch` — telemetry line showing the last audio dispatch/fired sound event (e.g. `LAST DISPATCH: ui_valve_click @ 70% UI` — use a realistic representative value and keep the binding; real runtime fills it from AudioBus).
- `set.search`, `set.dirty`.
- Existing doc id `audio.note` — short descriptive copy for the tab (e.g. `LIVE FADERS:` / helper text). Keep useful explanatory text, refine wording if needed while preserving accuracy.

### Actions

- `audio.test` — **AUDIO TEST**: fires a test sound through the current bus configuration so the player can verify output.
- `audio.mute` — **MUTE ALL**: mutes all channels (design toggle/active state; check actual implementation semantics — if it zeroes/sets master to 0 or toggles mute; reflect truthfully in NOTES; prototype can show muted state).
- `set.apply`, `set.revert`, `set.reset`, `nav.*`, `nav.pause` (shared shell).

---

## 3. Visual concept & layout

**Identity:** a compact **field audio mixer** mounted in the settings console:
- **Hero Fader Bank** module (above or beside rows): four channel strips visually arranged like a mixing desk — `MASTER`, `SFX`, `AMBIENT`, `UI` — each with:
  - a vertical or large horizontal fader with machined brass/steel thumb, graduated tick scale (0/25/50/75/100), filled energy track (amber for master, teal for SFX? Use semantic channel accents consistently — document them: e.g. Master amber, SFX green/amber, Ambient teal, UI blue; never color-only, channel labels always present).
  - large tabular mono live value (`audio.*Live`) with `%` unit, crisp at a glance.
  - a small **level meter** (segmented LED ladder, 8–12 segments) that animates with a representative signal in the prototype (clearly labeled demo/level preview; in real runtime it reflects live output if available, otherwise stays a static scale — do NOT present fake live telemetry in production; note in NOTES that meters must be driven by real bus levels or rendered as decorative scale with `aria-hidden` and no moving fake data). Prefer **realistically animated prototype meters labeled sample** and specify an implementation fallback: if AudioBus exposes no live metering, render static calibration scale instead of fake animation.
  - a clickable/draggable fader behavior in prototype (adjusting updates both staged row value and preview readout).
  - a small `LIVE` status LED per channel or `FADER LIVE` indicator to communicate live-applied semantics.
- **Action controls:** `AUDIO TEST` button (with speaker/waveform icon) and `MUTE ALL` button/toggle (with muted-speaker icon + label + active state). Place them as a hardware transport strip with `LAST DISPATCH` mono readout (`audio.lastDispatch`) — like a radio console log line.
- **Settings list below/aside:** the shared setting rows for `Master volume`, `SFX volume`, `Ambient volume`, `UI volume` sliders and the `UI ticks` toggle, each with labels, help text, default ticks, dirty states. The fader bank and rows must stay synchronized conceptually: changing either updates staged values; clearly design the relationship (e.g. hero bank is the theatrical control + rows give the accessible, documented, default-aware controls; both control the same values). Avoid duplicating controls in a confusing way: you may present the hero bank as the primary control and keep rows compact, or combine them gracefully — document the chosen model. Every setting row must still exist in the content with its label/help.
- **Note strip:** `audio.note` helper text explaining that faders apply live but staged through Apply or whatever the real behavior is (align with shell semantics; if audio is applied live immediately on change while shell still has Apply, explain truthfully — verify `Screens.java`/registry; flag discrepancy in NOTES if found).

---

## 4. Required states

1. **Default clean** — Master 50, SFX 100, Ambient 80, UI 70, UI ticks ON; live readouts match; clean footer.
2. **Fader interaction** — dragging SFX or Master fader with thumb focus/drag state, live value updating, row dirty marker, dirty badge, Apply/Revert enabled.
3. **Keyboard focus-visible** on a fader thumb, on toggle, on AUDIO TEST, on MUTE ALL (distinct from hover).
4. **Hover / pressed** on transport buttons.
5. **Muted state** — `MUTE ALL` active, channels show muted styling (icon + label `MUTED`, meters drained), with a clear unmute affordance; if mute affects staged vs live values per implementation, represent consistently and document.
6. **Audio test firing** — test button pressed/busy/pulse state, `audio.lastDispatch` updated line (e.g. `ui_test_chime // UI bus // 70%`), success feedback; design error/ unavailable-audio state too (e.g. `AUDIO DEVICE UNAVAILABLE` with disabled test and reason) if AudioBus supports failure detection; otherwise document as future.
7. **UI ticks OFF** staged state.
8. **Search active** (`volume`, `ticks`) and **no results**.
9. **Reset defaults confirm** in context.
10. **Applied success toast**.
11. **Reduced-motion** (meters become static scale, no pulsing LEDs).

---

## 5. Interactions & rules

- Faders: click/drag track and thumb, keyboard arrows/Home/End/PageUp/Down, fine step 1 or 5 per implementation (document), live numeric readout while dragging, focus ring visible; dragging outside the track clamps to 0–100 without stuck state; release commits staged value.
- Toggle: click/Space/Enter; ON/OFF text + visual state.
- `audio.test`: one activation per press, brief visual/audio confirmation state (don't spam/queue on repeat); keyboard accessible.
- `audio.mute`: toggle/temporary state semantics per real code; ensure label changes appropriately (`MUTE ALL` / `UNMUTE ALL`) if it is a toggle.
- All controls keyboard/gamepad navigable; focus order: nav rail → fader bank channels left-to-right/top-to-bottom → transport buttons → row controls → footer; document actual order.
- Do not let meters flash harshly; cap flicker, respect reduced motion/photosensitivity.
- Contrast: live value text, channel names, help text all AA on glass/panel surfaces.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: fader bank should comfortably fit 4 channels in a row (compact vertical faders) or 2×2; transport strip wraps cleanly; rows remain readable with footer pinned.
- At 140% scale: text/values must not clip; fader channels may horizontally scroll? Prefer wrap/stack, never horizontal scroll.
- Ultrawide: cap mixer module width; align with content column.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table: all 5 rows (ID, label, control variant, default, unit, help), live readout bindings (`audio.*Live`), `audio.lastDispatch` format, `set.search`, `set.dirty`.
- Action table: `audio.test`, `audio.mute`, `set.apply/revert/reset`, `nav.*` with enabled states and feedback behavior.
- Relationship between hero fader bank and setting rows (source of truth/staging), mute semantics, live-vs-staged truth verified from code (flag any discrepancy between registry "applied live" help and shell Apply flow; explain how UI copy stays honest).
- Sample/demo disclosures (meter animation, last dispatch sample, test sound label).

---

## 8. RmlUi 6 mapping notes

- Fader tracks, thumbs, ticks: RCSS/custom decorator; specify approach for draggable slider and meter segment animation.
- LED meter animation: document-driven CSS/class states vs per-frame controller updates; performance note (avoid layout thrash; use transforms/opacity where possible).
- Icons: speaker/volume/mute/test waveform as SVG/PNG assets consistent with icon sheet.
- Styling of toggle, slider rows reuses shell; note overrides for the hero mixer.
- Reduced-motion behavior; focus ring; gamepad adjust semantics.

---

## 9. Deliverables

```text
design/rmlui/07_settings_audio/
  index.html
  styles.css
  app.js
  assets/
  screenshots/
    1920x1080_default.png
    1920x1080_fader_dragging_dirty.png
    1920x1080_hover_focus.png
    1920x1080_muted.png
    1920x1080_audio_test_firing.png
    1920x1080_ui_ticks_off.png
    1920x1080_search_empty.png
    1920x1080_reset_confirm.png
    1920x1080_applied_toast.png
    1280x720_default.png
    2560x1440_default.png
    3440x1440_default.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] All 5 audio settings present with real labels/ranges/defaults/help and live readout bindings.
- [ ] Mixer/fader-bank concept is distinctive, cohesive with STRATA hardware aesthetic, and genuinely usable — not decorative-only.
- [ ] `AUDIO TEST`, `MUTE ALL`, `audio.lastDispatch`, and live level readouts are designed with honest states and feedback.
- [ ] Clean, dirty, dragging, hover/focus, muted, test firing, UI ticks off, search, no-results, reset confirm, applied toast states rendered.
- [ ] No fake telemetry presented as real in production notes; sample/demo values disclosed; meter fallback specified.
- [ ] Keyboard/gamepad operation & focus order documented; focus visible.
- [ ] 1280×720 → 3440×1440 + 80/100/140% verified, zero clipping.
- [ ] At least two critique/fix passes after visual inspection.
- [ ] `NOTES.md` complete with data/action contract, RmlUi mapping, assets, risks.
