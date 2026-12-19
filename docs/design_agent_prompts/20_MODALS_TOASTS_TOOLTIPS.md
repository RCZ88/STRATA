# 20 — MODALS, TOASTS, TOOLTIPS & CONTEXT MENUS (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the relevant shells from `05_SETTINGS_SHELL_AND_ROWS.md`, `07_SETTINGS_DISPLAY.md`, `11_CONTROLS_KEYBINDS.md`, `12_INVENTORY.md`, `13_CRAFTING.md`, and `14_ARMOR_CHARACTER_EQUIPMENT.md`. Use their panels, buttons, key glyph chips and focus rings — this prompt defines the **shared overlay layer** those screens invoke.
> **Output folder:** `design/rmlui/17_modals/`

---

## 1. Scope & mission

Design the **global overlay system** used on top of every screen and over the live game:

1. **Confirm modal family** — timed display-mode confirm, generic destructive confirm, and shared variants for settings reset/discard (with proposed wiring clearly flagged).
2. **Toasts / notifications** — the two real feeds in the codebase (centered HUD toast line + production bottom-right notification stack), unified into a coherent, severity-aware system with explicit dedupe/priority rules.
3. **Tooltips** — hover and keyboard-focus tooltips for icons, disabled controls, key conflicts, and rich item/armor/weapon tooltips with wrapped body + facts.
4. **Item inspection / analysis card** — the shared "selected item" readout used by Inventory / Rig, reconciled with the tooltip and drag/drop cursor ghost.
5. **Context menus** — a **proposed** secondary-click menu component (the legacy build has no context-menu system), designed only around real actions and clearly marked as proposed wiring.

This is the layer that either makes the whole UI feel machined and trustworthy or exposes it as a pile of screens. It must feel like **instrument glass and service hatches over the world**: calm, impossible to misread, deliberate about danger, and never blocking without a clear way out.

---

## 2. Real repo content, bindings & actions (authoritative)

Inspect carefully:
- `src/main/resources/ui_documents/prod/confirm.json` — the shipped confirm document.
- `src/main/java/bf/ui/prod/Screens.java` — `bindConfirm()`, `onAction()` confirm cases, every `s.toast(...)` and `KitApp.notify(...)` call.
- `src/main/java/bf/ui/kit/KitApp.java` — notification stack, tooltip renderer, hover delay, drag ghost, `escape()`, `finishDisplayConfirm()`, `update()` countdown expiry.
- `src/main/java/bf/ui/kit/DisplayService.java` — 12-second candidate/confirm/restore state machine and `candidateLabel()`.
- `src/main/java/bf/ui/kit/KitElement.java` — `Tooltip` structure (`title`, `body`, `facts[][]`).
- `src/main/resources/ui_documents/prod/{inventory,armor,character,controls}.json` — real tooltip content.
- `src/main/resources/ui_theme.json` + `01_DESIGN_SYSTEM` — overlay/elevated surfaces, danger/success/warning colors, text tokens.

### 2.1 Confirm modal — shipped structure (`confirm.json`)

- Centered column, class `panel-elevated`, width **480 px**, padding `26/34/30/34` (top/right/bottom/left), root `justify: center`.
- Title `h1` bound to `confirm.title`; centered body bound to `confirm.body`.
- **Display branch** `visible: confirm.isDisplay`: row with two growing buttons — `KEEP` (`.btn-primary`, action `confirm.keep`) and `REVERT` (`.btn-danger`, action `confirm.revert`).
- **Generic branch** `visible: confirm.isGeneric`: row centered with `CONFIRM` (`.btn-primary`, 150×34, action `confirm.yes`) and `CANCEL` (`.btn`, 120×34, action `confirm.no`).

**Real flows:**

| Flow | `confirm.title` | `confirm.body` | Visible branch | Actions / outcomes |
|---|---|---|---|---|
| Display mode candidate (12 s) | `KEEP THIS DISPLAY MODE?` | `<candidateLabel>  -  REVERTING IN <n>S` (e.g. `FULLSCREEN 2560x1440@144  -  REVERTING IN 8S`) | `isDisplay=true` | `confirm.keep` → `DisplayService.confirm()`, notify `DISPLAY` / `MODE KEPT: <label>`; `confirm.revert` → `restore()`, notify `DISPLAY` / `PREVIOUS MODE RESTORED`; auto-timeout → restore + notify `DISPLAY` / `UNCHANGED - PREVIOUS MODE RESTORED`; `Esc` → restore + close (currently silent; consider surfacing `PREVIOUS MODE RESTORED` or a quiet status, mark proposed) |
| New world (destructive) | `START A NEW WORLD?` | `THE CURRENT WORLD IS SAVED FIRST, THEN A FRESH SEED IS GENERATED. THE OLD SEED KEEPS ITS SAVE IN THE DATABASE - NOTHING IS OVERWRITTEN SILENTLY.` | `isGeneric=true` | `confirm.yes` → save first, close dialog, regenerate, toast `WORLD SAVED (N CHUNKS) - GENERATING NEW SEED`, notify `NEW WORLD` / `OLD SEED ARCHIVED IN THE SAVE DATABASE`; `confirm.no` → close, no change |
| Candidate rejected before modal | — | — | — | `DisplayService.applyCandidate()` false → notify `DISPLAY` / `MODE REJECTED: <lastError>` |

**Implementation truths to design around / flag:**
- `confirm.json` lets each row show independently from two booleans; both can render at once if state is stale, and neither shows if both are false. **Design requires mutual exclusion** (`isDisplay = !isGeneric`, both seeded false) and a visible body fallback; note this as a required data/contract fix (proposed change), not an invented feature.
- `Esc` while the display modal is visible restores the previous mode (same as REVERT) and pops the dialog. `Esc` on a generic confirm should be equivalent to `confirm.no` and must reset `pendingConfirm` — current `escape()` only pops, so flag the handler fix in NOTES.
- `confirm.json` has no busy/disabled/error/timed-out state; design them and mark required state fields (`confirm.busy`, `confirm.mode`, `confirm.countdown`/`confirm.progress01`, `confirm.tone`) as proposed bindings if the implementation wants to drive richer visuals from RML rather than screen code.
- Display candidate must remain readable **after the display mode has already changed** (new resolution/monitor); design contrast/scale independent of the window size, and note the candidate label is produced as `MODE WxH@Hz` (e.g. `FULLSCREEN 2560x1440@144`).

### 2.2 Notifications — production `KitApp.notify(title, body)` (real pairs)

Current behavior: bottom-right stack, max **5** entries (oldest dropped), each **4.0 s** TTL, 300×46 px at 100% scale, title bold + body, 3 px left accent, fade-out tied to TTL. There is no severity field, no icon, no pause-on-hover, no progress timer.

Real pairs found in `Screens.java` / `KitApp.java` (use exactly; add more from the repo if needed):

| Title | Body | Natural tone |
|---|---|---|
| `LATHE` | `CALIBRATED +<n>` | success |
| `SALVAGE` | `x<count> <itemName>` | success |
| `SAVE` | `<n> CHUNKS STORED` / `SAVED` / `UNAVAILABLE` | success / error |
| `CRAFTED` | `<itemName>` | success |
| `CRAFT` | `<locked reason>` / `INVENTORY FULL` | warning / error |
| `SETTINGS` | `APPLIED` / `FAILED: <reason>` | success / error |
| `GPU` | `RESTART FAILED` | error |
| `AUDIO TEST` | `UI + SFX + AMBIENT DISPATCHED` | info |
| `DISPLAY` | `MODE KEPT: <label>` / `PREVIOUS MODE RESTORED` / `MODE REJECTED: <err>` / `UNCHANGED - PREVIOUS MODE RESTORED` | success / warning / error / warning |
| `CONTROLLER` | `<name> CONNECTED` | info |
| `NEW WORLD` | `OLD SEED ARCHIVED IN THE SAVE DATABASE` | info |

Design a **severity variant** (info / success / warning / error) derived from a proposed explicit `tone` field or mapped from message content as a fallback. Severity must be **icon + label/shape + color**, never color alone. Include an explanatory icon set (check, warning triangle/hatch, error octagon, radio/controller, save disk, etc. drawn consistently with `01_DESIGN_SYSTEM`).

### 2.3 Toasts — legacy HUD line `state.toast` (real strings)

`GameState.toast(msg)` stores one string for **2.6 s**; the legacy HUD draws it centered at the top of the screen (`Hud.render`). Many flows call **both** `s.toast(...)` and `KitApp.notify(...)` for the same event, so designs must specify a **unification rule** (single queue, or production notifications take precedence while HUD toast is reserved for world/combat one-liners) and document the proposed implementation change.

Real toast strings (use these verbatim as samples, grouped by tone):

- **Success / informational:** `SETTINGS APPLIED`, `STAGED CHANGES DISCARDED`, `CATEGORY RESET TO DEFAULTS - APPLY TO KEEP`, `KEYBINDS RESET TO DEFAULTS`, `AUDIO TEST: 3 KNOWN EVENTS DISPATCHED`, `MUTED (SLIDER SHOWS 0)`, `UNMUTED (MASTER RESTORED)`, `WORLD SAVED (N CHUNKS)`, `WORLD SAVED (N CHUNKS) - GENERATING NEW SEED`, `ARMOR EQUIPPED`, `EQUIPPED: <item>`, `UNEQUIPPED TO PACK`, `CRAFTED <item> xN`, `SALVAGED xN -> <components>`, `REBOUND <action> -> <key>`, `CALIBRATED +<n> ...`, `WINDOW: <W>X<H>`.
- **Errors / refusals:** `SAVE UNAVAILABLE`, `APPLY FAILED: <reason> (ROLLED BACK)`, `RESTART FAILED - CLOSE AND RELAUNCH MANUALLY`, `INVENTORY FULL`, `INVENTORY FULL - CLEAR SPACE TO CRAFT`, `INSUFFICIENT ROOM - CLEAR PACK SPACE`, `PACK FULL OR EMPTY SLOT`, `CARGO PACK FULL - CLEAR A SLOT TO SWAP`, `CARGO PACK FULL - SWAP REVERTED`, `CANNOT EQUIP (NOT A VALID PIECE, BROKEN, OR ALREADY WORN)`, `NOT AN EQUIPPABLE PIECE`, `SELECT A WEAPON OR TOOL TO CALIBRATE`, `ONLY WEAPONS AND TOOLS CALIBRATE`, `NO CALIBRATION LATHE WITHIN 4 BLOCKS`, `NO WORLD CONTEXT`, `NOTHING SELECTED`, `NO KNOWN SCHEMATIC BREAKDOWN`, `BREAKDOWN YIELDS NOTHING RECOVERABLE`, `SELECT OR HOLD AN ARMOR PIECE TO EQUIP`, `HOLD A PIECE, OR CLICK A RIG SLOT TO FIT FROM THE PACK`, `RESOLUTION TOO SMALL`.
- **World / combat / radio one-liners:** `GRID BREAKER TRIPPED - NON-ESSENTIAL LOAD SHED (<n>W) - /breaker reset`, `STRUCTURAL STRAIN DETECTED - <block> CREAKS`, `FRACTURE WARNING - <block> HOLDS FOR 3 SECONDS`, `PARRY!`, `ARC DISCHARGE - THE POOL LIGHTS UP`, `THE FIRST GRID LIGHT HOLDS - THE SHRINE ANSWERS  (ERA 1 RECIPES UNLOCKED)`, `A THOUSAND WATTS ON THE LINE - THE EXCAVATOR WOULD TURN AGAIN  (ERA 2 RECIPES UNLOCKED)`, `IME OWNS CTRL+SPACE: SPRINT-JUMP WITH RIGHT-SHIFT+SPACE, OR FREE THE HOTKEY (IBUS-SETUP / FCITX5-CONFIGTOOL)`, `LOW FPS - QUALITY UNCHANGED (auto-downgrade removed)`, `GPU PREFERENCE SAVED - <label> (RESTART TO APPLY)`.

Copy exact strings from source when rendering samples (do not silently alter them; list any suggested copy/typo fixes separately in NOTES). Note some world toasts are long enough to wrap at 1280×720 — design multi-line behavior.

### 2.4 Tooltips — shipped behavior + real content

Current `KitApp.paintTooltip()`: 260 px wide at 100% scale, 12 px text, padding 12 px, shown after **0.30 s** hover delay, positioned at mouse + (16, 18) and clamped 8 px inside all screen edges; renders title (bold), wrapped body, and right-aligned `key` / `value` facts in brass-gold. **No focus-trigger, no icons, no severity, no arrow, no long-content scroll, no wrap-aware max-height.**

Real tooltip content from `ui_documents/prod/*.json`:

| Source | Title | Body | Facts |
|---|---|---|---|
| inventory item | `{name}` | `{desc}` | `TIER` / `{tierLine}`, `TYPE` / `{typeLine}`, `SPECS` / `{specLine}` |
| creative catalog | `{name}` | `CREATIVE CATALOG - CLICK FOR A FULL STACK` | `TYPE` / `{typeLine}` |
| analysis preview | `ROTATING ANALYSIS VIEW` | `SLOW-TURN PROJECTION OF THE SELECTED MANIFEST ENTRY.` | — |
| armor rig slot | `{name}` | `CLICK TO OPEN THE FITTING PICKER` | `SLOT` / `{label}` |
| weapon sockets | `{name}` | `3-SOCKET MODULAR WEAPON LOADOUT (HEAD / CAPACITOR / RELIC)` | `SOCKET` / `{label}` |
| character entry | `{name}` | `{desc}` | `TYPE` / `{typeLine}` |
| controls conflict | `KEY CONFLICT` | `THIS KEY IS BOUND TO MORE THAN ONE ACTION - REBIND IT.` | — |

Design additional **system tooltip variants** using real reasons from `Screens.java`: disabled actions (`NO CALIBRATION LATHE WITHIN 4 BLOCKS`, `NO KNOWN SCHEMATIC BREAKDOWN`, `BREAKDOWN YIELDS NOTHING RECOVERABLE`), machine status (`OUTPUT FULL`, `LOW VOLTAGE`, `FEED EMPTY`, `OVERHEAT`, `CLICK TO OPERATE`), HUD status glyphs (Wet, Burning, Shocked, Staggered, Gloomed, Dimmed), and save chip states. Tooltips are **non-interactive**; they dismiss on move-out/focus-out/`Esc`/scroll; they must flip above/left near edges; on keyboard focus they appear anchored to the focused control (with visible focus ring unaffected).

### 2.5 Item inspection / analysis card — real bindings & actions

From `Screens.bindInventory()`:

- Visual: `inv.selName`, `inv.selTierType`, `inv.selCat`, `inv.selIcon`, `inv.selIsArmor`, `inv.selPreview` (GL-composited rotating projection region — specify clip rect), presentational `inv.selFacts` (pipe-separated `KEY=VALUE` pairs generated from real data).
- Fact keys actually generated: `DURABILITY` (`durability/max`), `COUNT`, `TOOL` (`KIND TIER`, e.g. `PICKAXE COPPER`), `ATTACK`, `SPEED` (`1.0x`), `WEAPON` (`DMG 12 - REACH 2.6`), `ARMOR` (`SET MK<n>`), `SLOT`, `DEFENSE`, `STATE=BROKEN`.
- Empty state: `inv.actionNote = NOTHING SELECTED - LMB A CARGO SLOT`; contextual disabled reasons: `NO CALIBRATION LATHE WITHIN 4 BLOCKS`, `NO KNOWN SCHEMATIC BREAKDOWN`, `BREAKDOWN YIELDS NOTHING RECOVERABLE`.
- Action availability booleans: `inv.canCalibrate`, `inv.canSalvage`, `inv.selIsArmor`; actions `inv.equipHeld` (label `EQUIP TO RIG`), `inv.calibrate` (label `CALIBRATE AT LATHE`), `inv.salvage` (label `SALVAGE FOR SCRAP`), `inv.dropHeld` (label `DROP`). Use real item names (e.g. `Brass-Arc Seam Pick`, `Hewn Rod`, `Foundry Coke`, `Crushed Ferric Ore`, `Ferric Billet`, `Archive Tablet`, `STRATA Core`) and real fact values in samples.

Design the shared item inspection card as the "expanded tooltip" used inside inventory/rig panels, while the floating tooltip is its compact hover/focus sibling. They must share tokens, icon rendering, fact alignment and truncation rules.

### 2.6 Context menus — status and scope

**No context-menu component or context action exists in the legacy UI.** `Screens.java` handles secondary-click directly on inventory slots (`clickInvSlot` → split half / place one), and machine port configurators cycle modes on click. Therefore:

- Design a **proposed context menu** component for pointer secondary-click and a keyboard `Menu` key / gamepad `X`-equivalent (flag key proposal), wired only to **existing real actions** where semantics already exist:
  - Inventory/rig item: `EQUIP TO RIG` (`inv.equipHeld`), `CALIBRATE AT LATHE` (`inv.calibrate`), `SALVAGE FOR SCRAP` (`inv.salvage`), `DROP` (`inv.dropHeld`); split-stack/place-one stay direct RMB gestures documented in helper copy until real action IDs exist.
  - Anything without a real action (machine slots, creative catalog, codex, settings) must **not** get a fake menu — show the component only as a design system demo with proposed action IDs explicitly listed in NOTES.
- The context menu must never replace or hide the primary keyboard path; every menu action has a keyboard-accessible route.

---

## 3. Art direction & composition (`FIELD SURVEY // LIVING GRID`)

- **Modal:** centered service-hatch card on a deep scrim (`void`/`deep`, ~62–72% alpha plus subtle vignette and scanline/hairline texture). The card uses `panel-elevated` language: machined chamfered corners, brass hairline top rule, inscribed section marker (e.g. `CONFIRM // DISPLAY` micro-label), generous 26–34 px padding, 480–520 px width. No giant glassmorphism, no purple glow.
  - Display-confirm is a **timed decision**: add an unmistakable **12-second countdown instrument** — a circular ring or horizontal segmented bar with numeric seconds, driven by `secondsLeft()`; last 3 seconds shift to caution amber but never strobe. State the candidate display in a small technical line/badge (monitor/mode/resolution/refresh) and a quiet note that the previous mode returns automatically.
  - Generic confirm is a **consequence card**: title, body, optional consequence list (e.g. "SAVE FIRST · ARCHIVE OLD SEED · GENERATE FRESH SEED"), and clear primary/secondary ordering. Destructive confirm uses danger styling only on the destructive verb, not the whole card.
  - Primary action carries focus by default for keyboard/gamepad; display confirm focuses `KEEP`.
- **Toasts/notifications:** anchored bottom-right stack on production screens (keep near legacy 18 px inset, 300–340 px wide at 100%), entering from the right with a 160–200 ms slide/fade; top-left accent rail + severity icon + bold title/meta row + readable body. HUD toast is a single top-center strip below the Light Law/compass zone, 2.6 s + 200 ms fade, max 2 lines, stack up to 3 with oldest yielding. Define exact collision/priority rules with prompt 21's top-center orchestration and avoid double-rendering identical messages from both feeds.
- **Tooltips:** tool dark-glass card (`tooltipBg`) with 2 px amber top edge, 6–8 px chamfer, 12–13 px body, 1.2–1.4 line-height, max-width ~280–320 px (rich item ~320 px), 8 px screen clamp, small leader/caret optional (must be RCSS/decorator-friendly). Facts aligned in two columns with brass labels and lumen values; long values wrap or use smaller mono. Keyboard-focus tooltips include a subtle `FOCUS`/icon cue only if it adds clarity without noise.
- **Iconography:** design/assign icons for severity (info, success, warning, error), close, timer, save, controller, key conflict, split, drop, salvage, calibrate, equip, context menu indicator. Pair every icon with text where space allows; never use emoji.

---

## 4. Required components & states

### 4.1 Confirm modal family
- **Display confirm:** default (12 s), mid-countdown (6–8 s), critical countdown (≤3 s, amber), expired/auto-restored snapshot, focus `KEEP`, focus `REVERT`, pressed states, candidate long-label wrap (`FULLSCREEN 3840x2160@120`), reduced-motion (no pulse/animation except countdown bar change).
- **Generic confirm:** default (`START A NEW WORLD?`), destructive verb `CONFIRM`, focus `CANCEL`, long-body wrap, busy/disabled while saving (if implementation adds it — mark proposed), error outcome toast.
- **Shared variants (proposed wiring, same component):** settings `RESET DEFAULTS` confirm, unsaved-settings discard confirm (`APPLY & CLOSE` / `DISCARD` / `CANCEL` — mark new actions `set.applyClose` / `set.discardClose` as proposed), GPU restart confirm if added. Show them in a states/matrix shot; clearly label proposed action IDs in NOTES.
- Focus trap inside modal; scrim blocks pointer to background; `Esc` behavior stated per variant; gamepad `A` confirms focused action, `B` cancels.

### 4.2 Toast / notification system
- Severity variants: info, success, warning, error — each with icon + accent + copy layout; no color-only distinction.
- Widths/heights for 1-line title+body and 2–3 line bodies (long world toasts at 1280×720); timestamp/age or thin TTL progress line (proposed if not in implementation); max visible stack (5 per legacy) with overflow behavior; enter/exit motion; hover/focus pause (proposed); screen-reader live-region note.
- HUD top-toast variants: normal, wrapped 2-line, error/critical, queued behind modal? (state clearly: production screens use bottom-right stack; legacy HUD top toast only in-world).
- **Dedupe rule** illustration: decide and document how duplicate `SETTINGS APPLIED` (toast + notify) is handled — e.g., when `KitApp` is active, route both into the production notification stack once; in-world, use HUD toast only. Mark required code change.

### 4.3 Tooltips
- Default/hover/focus/disabled/error/key-conflict; rich item tooltip (title, tier badge/rarity edge, body wrap, facts two-column, optional durability/state); edge-flip placement (right, left, above, below) and clamping; long body wrapping; `Esc` dismiss; reduced-motion (instant show, no fade) variant.
- Contextual tooltip anchors: pointer offset, focused-control anchor, and HUD glyph target (fixed anchor, no pointer) — show at least two anchor demos.
- Tooltip over modal/scrim (e.g. disabled CONFIRM reason) z-order above modal; tooltip must not capture clicks.

### 4.4 Item inspection / analysis card
- Populated, empty (`NOTHING SELECTED - LMB A CARGO SLOT`), armor selected (extra rig/equip action), weapon/tool selected with calibrate enabled, calibrate disabled with reason tooltip, salvageable vs not (`NO KNOWN SCHEMATIC BREAKDOWN`), long item name + many facts, held-stack ghost note.
- Layout should be reusable as the inventory/rig right column; keep exact visual grammar so prompt 12/14 prototypes can adopt it without divergence.

### 4.5 Context menu (proposed)
- Closed/open, item hovered, disabled item with reason tooltip, keyboard focus, submenu-free layout (avoid nested submenus), 4–6 item max, separators/danger item (`DROP`), viewport clamp/flip, gamepad focus ring, and a tiny "PROPOSED" annotation only in the design gallery (never in the real in-game mock).
- Include the real direct-RMB helper strings from inventory (`LMB MOVE - RMB SPLIT/PLACE ONE - SHIFT CLICK QUICK-MOVE`) in the gallery notes so direct gestures remain canonical until context wiring exists.

---

## 5. Interaction, accessibility & motion contract

- **Keyboard:** `Tab`/`Shift+Tab` cycles only within the modal; `Enter`/`Space` activates focused button; `Esc` cancels/reverts per variant (display: restore immediately); focus ring always visible on scrim and card. Tooltips show on focus and hide on blur; `Esc` closes tooltip/menu first, then modal.
- **Gamepad:** D-pad/left stick focus, `A` activate, `B` cancel/revert; focus ring same component as keyboard; tooltips appear on focused items.
- **Mouse:** hover 0.30 s delay for tooltips (keep legacy), focus/unfocus instant; pointer leaving window clears transient hover/tooltip (exists via `clearTransientPointer()`); context menu opens at pointer, closes on click-away/`Esc`/selection.
- **Screen reader / semantics:** modal `role=alertdialog` with labelled title/body and described buttons; live region for toasts (`polite` for info/success, `assertive` for error/warning maybe `polite` for non-blocking; document); countdown seconds announced at safe intervals (not every frame) in proposed implementation.
- **Contrast:** modal body ≥ 4.5:1 over scrim/world; toast body ≥ 4.5:1; tooltip body ≥ 4.5:1; danger/success accents are supplemental to text/icon. Verify over day and night world backdrops.
- **Motion:** modal enter 160–200 ms opacity + 6–8 px rise; toast enter 160–200 ms slide/fade, exit 160 ms; tooltip appear 80–100 ms fade (zero under reduced motion); countdown ring updates smoothly (no flashing); reduce-motion disables pulses/slide, preserves countdown progress and urgency label.
- **Timing:** display countdown exactly `DisplayService.CONFIRM_SECONDS = 12.0`; notification TTL 4.0 s (legacy); HUD toast 2.6 s (legacy); tooltip delay 0.30 s (legacy).
- **No dead controls:** every button maps to a named action; if a variant is proposed, mark its action ID as proposed and include the wiring table.

---

## 6. Responsive & scale

- Baseline 1920×1080; render 1280×720, 2560×1440, 3440×1440; UI scale 80/100/140% at 1920×1080.
- Modal card max-width `min(480–520 px, 90vw)`, wraps body cleanly, buttons remain ≥ 40 px tall; at 1280×720 keep countdown ring readable and buttons side-by-side when possible, stack only when strings expand.
- On ultrawide, modal stays centered; notification stack stays anchored bottom-right with 18–24 px inset and safe margin; tooltips clamp to content and flip.
- Text-expansion test (+30% string lengths for localization) on modal body, buttons, toasts, tooltip facts; no clipped labels or overlap.
- HUD toast placement must avoid prompt 21 top-center stack collisions (document shared zones).

---

## 7. Data bindings, actions & proposed changes (required table in NOTES)

| Area | Real binding / action | Notes |
|---|---|---|
| Confirm | `confirm.title`, `confirm.body`, `confirm.isDisplay`, `confirm.isGeneric`; actions `confirm.keep`, `confirm.revert`, `confirm.yes`, `confirm.no` | preserve exact IDs; design mutual exclusion + labels `KEEP`/`REVERT`/`CONFIRM`/`CANCEL` |
| Display state | `DisplayService.candidateLabel()`, `secondsLeft()`, `Phase`, `lastError`; `confirm.progress01`, `confirm.displayLine` (proposed), `confirm.tone` (proposed) | 12 s countdown; must fit post-mode-change |
| Notifications | `KitApp.notify(title, body)`; proposed `tone`, optional `icon`, `ttlMs`; source flows listed in §2.2 | max 5 stack, 4 s TTL |
| HUD toast | `GameState.toast` / `s.toast(msg)`; `state.toastUntil`; proposed routing/dedupe with KitApp notifications | 2.6 s; one active + queue |
| Tooltips | `Tooltip.title`, `.body`, `.facts[][]`; hover 0.30 s; focus trigger (proposed); positions/clamp | non-interactive; clamp 8 px |
| Item card | `inv.selName`, `inv.selTierType`, `inv.selCat`, `inv.selIcon`, `inv.selIsArmor`, `inv.selFacts`, `inv.actionNote`, `inv.canCalibrate`, `inv.canSalvage`; actions `inv.equipHeld`, `inv.calibrate`, `inv.salvage`, `inv.dropHeld` | facts pipe-separated `KEY=VALUE` |
| Context menu (proposed) | items gated by `inv.canCalibrate`, `inv.canSalvage`, item type; proposed `ctx.openSlot`, `ctx.action`, keyboard/menu key binding; actions delegate to existing `inv.*` IDs | not in legacy — mark all wiring proposed |

List every proposed new binding/action/token in a dedicated section, including lifecycle/owner (Screens vs KitApp), so the implementation agent can wire or reject it consciously.

---

## 8. RmlUi 6 mapping notes (required)

- **Documents:** confirm is already a real RML document (`confirm.json`); plan exact RML/RCSS classes for `.modal-scrim`, `.modal-card`, `.confirm-timer`, `.confirm-candidate`, `.modal-actions`. Notifications/toasts/tooltips/context menus are currently drawn directly by `KitApp` Java draw calls — decide and document whether they move to RML overlay docs or stay draw-call overlays, and how focus/z-order data flows. Provide recommended structure either way.
- **Native RCSS:** flex layout, borders, border-radius, gradients, box-shadow, text wrapping, transitions on transform/opacity (verify RCSS support), pseudo-classes `:hover/:focus/:active/:disabled`. Star/ring countdown: use RCSS conic gradient only if supported via custom decorator, otherwise use an SVG/atlas ring texture with mask/clipping or a segmented bar of N blocks driven by width; recommend the lower-risk segmented bar/RCSS width approach and mark ring as decorator-dependent.
- **Custom decorators / shaders:** scrim noise/hazard texture, chamfered corners, special icon glyphs, countdown ring, backdrop vignette, tooltip top-edge glow if any. List each with fallback for RmlUi-only rendering. Avoid backdrop blur assumptions (world behind modal is paused/dimmed by the game/renderer).
- **Focus & input:** modal focus trap and scrim hit-testing; `Esc` priority (tooltip → context menu → modal → screen); ensure overlays do not trap pointer when hidden. Tooltip must render above modal/RML layers; z-index order: screen < modal scrim < modal < toast < tooltip < context menu? (pick a definite order and document; e.g. context menu > tooltip > toast > modal).
- **Data binding:** list `data-bind-*` fields and list/repeater needs for toast stack and context menu; note class toggles for tone/severity; any dynamic countdown number updates must avoid per-frame relayout cost (update bound text; keep ring progress driven by cheap class/width transform, not full relayout).
- **Icons/assets:** nominate icon atlas entries and sizes (e.g. 16/24 px), countdown ring asset fallback, any nine-patch panel source.

---

## 9. Deliverables

```text
design/rmlui/17_modals/
  index.html                     ← live interactive overlay gallery: switch modal/toast/tooltip/context-menu variants, trigger display countdown, stack toasts, hover/focus demos
  styles.css
  app.js                         ← state switching, countdown demo, toast queue, tooltip placement demo, focus trap demo
  assets/
  screenshots/
    1920x1080_confirm_display.png
    1920x1080_confirm_display_critical.png
    1920x1080_confirm_generic_new_world.png
    1920x1080_confirm_variants_states.png
    1920x1080_toast_stack_mixed.png
    1920x1080_toast_hud_top.png
    1920x1080_toast_long_wrap.png
    1920x1080_tooltip_item_rich.png
    1920x1080_tooltip_focus_disabled.png
    1920x1080_tooltip_key_conflict.png
    1920x1080_item_analysis_states.png
    1920x1080_context_menu_proposed.png
    1920x1080_overlay_state_gallery.png
    1280x720_confirm_display.png
    1280x720_toast_tooltip.png
    2560x1440_confirm_display.png
    3440x1440_confirm_display.png
    scale-080.png
    scale-140.png
  NOTES.md
```

`NOTES.md` must include: component anatomy & measurements, all states, motion/timing table, z-order & focus rules, exact strings used, bindings/actions + proposed changes table, dedupe/routing contract for toasts, RmlUi/RCSS mapping + decorators/assets, responsive behavior, open questions, self-critique iterations.

---

## 10. Acceptance checklist

- [ ] Display confirm matches real `confirm.json` bindings/actions/labels and real 12 s countdown; KEEP/REVERT hierarchy is unmistakable; candidate label and seconds read at 1280×720 and ultrawide.
- [ ] Generic confirm matches `START A NEW WORLD?` copy and `confirm.yes`/`confirm.no`; destructive consequence is clear; Esc/Cancel behavior safe; proposed variants clearly flagged.
- [ ] Both toast feeds designed, severity variants use icon+text (not color-only), real messages used verbatim, long wrapping and stack limits solved, dedupe rule documented.
- [ ] Tooltip system covers hover + keyboard focus, rich item facts, disabled/key-conflict variants, edge flipping/clamping, 0.30 s delay and reduced-motion behavior.
- [ ] Item inspection/analysis card covers populated, empty, armor, calibrate/salvage disabled + reasons, real bindings/actions, and matches inventory/rig visual language.
- [ ] Context menu component designed and clearly marked proposed, with only real actions and keyboard path documented.
- [ ] Focus trap, scrim, Esc layering, gamepad parity, accessibility live-region/contrast rules specified.
- [ ] All required screenshots rendered (1920×1080 states, 1280×720, 2560×1440, 3440×1440, scale 80/140) and visually inspected; at least two critique/fix passes completed.
- [ ] `NOTES.md` complete, including bindings/actions/proposed changes, RmlUi/RCSS mapping, assets and open questions.
