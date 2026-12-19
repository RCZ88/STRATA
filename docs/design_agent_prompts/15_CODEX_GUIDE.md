# 15 — CODEX / GUIDE (Design Agent Prompt)

> **Prerequisites:** Read `00_MASTER_DESIGN_AGENT_BRIEF.md`, `01_DESIGN_SYSTEM_AND_COMPONENT_KIT.md`, and the frontend-design skill.
> **Output folder:** `design/rmlui/14_codex/`

---

## 1. Assignment

Design the **Codex / Guide**: the in-game field manual covering **14 topics** with rich structured entries (section headers, paragraphs, live keybind chip rows, item/machine cards with real icons, and bestiary/mob cards). It must be a pleasure to read over the live world backdrop: excellent typography, comfortable measure, strong navigation, zero clipping of long content, and a strong "field survey atlas / technical field manual" identity within the STRATA system.

---

## 2. Real content, actions & sources

Inspect:
- `src/main/resources/guide.json` — real content: 14 topics, exact titles and entries. **Do not use lorem ipsum; use real excerpt content.**
- `src/main/java/bf/ui/GuideData.java` — content model and entry kinds: `HEADER` (h), `PARA` (p), `KEYS` (keys: label + actions[] resolved to LIVE current Keybinds), `CARD` (card: icon, title, desc, stats[]), `MOB` (mob: name, tag, desc, hp, dmg, poise), `GAP` (gap). `IconDraw` kinds: CUBE (block atlas tile), WEAPON (ItemIcons boxmodel projection), GLYPH (flat ItemIcons glyph), BADGE (colored initials tile for mobs: boss amber "B", elite red initials, wildlife green initials, dark gloomViolet initials, default lumenCurrent initials).
- `src/main/java/bf/ui/prod/Screens.java` — codex view model (`codex.topics`, `codex.topicCount`, `codex.title`, `codex.entries` item.* flags), topic selection action.
- `src/main/resources/ui_documents/prod/codex.json` — legacy layout/bindings.
- `src/main/resources/fonts/`, `ui_theme.json`, `boxmodels/`, `textures/` for card icons.

### Real topics (14) and entry composition

| ID | Title | Entries | Kinds |
|---|---|---|---|
| `start` | GETTING STARTED | 12 | h×3, p×3, keys×3, card×2, gap×1 |
| `controls` | CONTROLS | 12 | h×3, p×3, keys×6 |
| `region` | CURRENT REGION + STRATA | 2 | h×1, p×1 |
| `strata` | STRATA GUIDE | 8 | h×2, card×4, p×2 |
| `enemies` | ENEMIES + BOSSES | 15 | h×3, mob×12 |
| `weapons` | WEAPONS + ARMOR | 9 | h×3, card×4, p×2 |
| `machines` | MACHINES + POWER | 15 | h×3, card×10, p×2 |
| `shapes` | NON-CUBE SHAPES | 4 | h×1, keys×1, p×2 |
| `light` | LIGHT + DARK | 7 | h×2, p×2, card×3 |
| `gpu` | GPU + RTX HELP (LINUX) | 10 | h×5, p×5 |
| `rtx_linux` | RTX + GPU ON LINUX | 5 | h×1, p×4 |
| `input` | INPUT HELP (LINUX) | 6 | h×3, p×3 |
| `templates` | TEMPLATES | 3 | h×1, p×1, card×1 |
| `commands` | COMMANDS | 3 | h×1, p×2 |

### Authoritative actions & bindings

- Actions: `codex.topic` (select topic by id), `nav.pause` (close/back to pause; verify close action semantics in `Screens.java`; use existing navigation conventions).
- Bindings: `codex.topics` (list; each item has `{title}` and likely active state/id), `codex.topicCount` (e.g. `03 / 14` or count), `codex.title` (current topic title), `codex.entries` (list of entries with item flags/fields: `item.text` + `item.isHeader` / `item.isKeys` / `item.isPara`; `item.isCard`; `item.isGap`; `item.isMob`; template variables `{title}`, `{desc}`, `{text}`, etc. — inspect `codex.json`/Screens.java for exact template field names such as keys label/actions, card icon/title/desc/stats, mob name/tag/desc/hp/dmg/poise and visibility rules).
- **Search:** the legacy model has no search binding/action. Do **not** add a dead search input. If you propose search as an enhancement, mark it clearly as **proposed** in NOTES.md and show it only as an optional design concept clearly labeled; the primary prototype should rely on real topic navigation (and optionally proposed search if you design the accompanying data contract, but it cannot look required for the screen to work). Prev/next topic navigation can reuse `codex.topic` with neighbor topic IDs (document as existing-action reuse or proposed if not in Screens.java).

Use **real content excerpts from `guide.json`** for prototype topics/entries. For icons in cards, use real/derived game icons (textures, boxmodel renders, real item assets) matching the `IconDraw` kinds; mob badges can be recreated exactly with initials + category color treatment. Disclose any representative icon substitutions in NOTES.

---

## 3. Visual concept & layout

**Identity:** a **field survey atlas / instrument manual** — part technical dossier, part expedition journal, entirely on the dark glass/brass STRATA system. Warm ink typography on deep glass; ruled chapter dividers; engraved section numbers; margin ticks; precise mono metadata; real item/machine plates. Avoid generic web docs / white paper / plain two-column text dump.

**Overall composition (16:9 baseline):**
- Dimmed/vignetted live world backdrop (or atmospheric mock) behind a large framed **Codex reader** console (max content width ~1500–1680px at 1080p; safe margins).
- **Left navigation rail (~260–300px):**
  - Header: `CODEX` title, `codex.topicCount` micro readout (e.g. `03 / 14`), maybe small atlas icon.
  - Topic list (`codex.topics`), scrollable, all 14 topics visible or cleanly scrollable: each row has a small topic glyph/icon (derive from topic semantics: start=compass/flag, controls=key, region=map, strata=layers, enemies=skull/target, weapons=blade/shield, machines=gear/grid, shapes=cube, light=sun/lumen, gpu=chip, rtx_linux=terminal/monitor, input=keyboard, templates=blueprint, commands=prompt), topic title (sentence/uppercase tracked), active selection state (amber rail + raised glass + survey bracket), hover/focus states. Keep fit with 14 items: compact row height ~34–40px; scroll only if needed at 720p/140%.
  - Rail footer: subtle atlas colophon / keyboard hints (`[↑↓] BROWSE  [ENTER] OPEN` etc.) or live keybind legend.
- **Main reader pane (flex 1, scrollable):**
  - **Topic header:** small chapter marker (e.g. `FIELD MANUAL // TOPIC 03`), large topic title (`codex.title` in display typography), hairline rule/strata bands accent, reading progress indicator optional, maybe topic entry count.
  - **Entry rendering** (`codex.entries`) with distinct, beautiful treatments per kind:
    - **Header (`h`):** section heading with index/accent bar or ruled underline, clear hierarchy below topic title; generous space above.
    - **Paragraph (`p`):** comfortable measure (~62–76 characters), body size ~15–16px, line-height ~1.55–1.65, warm ink color, paragraphs separated clearly; long all-caps source text can be styled with appropriate casing/tracking for readability while preserving the authored content (note casing approach). Emphasize inline terms via content-driven markup if available? Source is plain strings; do not invent rich markup—style body text elegantly and let key terms breathe through typography.
    - **Keys (`keys`):** a visually strong **keybind card**: label (e.g. `MOVE + LOOK`) + live key glyph chips per action, reading the current binding (`Keybinds`) so rebinds update; use the same keycap component as Controls page; mouse/gamepad glyphs consistent; group actions inline; wraps gracefully.
    - **Card (`card`):** an **item/machine plate/card**: real rendered icon tile (respect CUBE/WEAPON/GLYPH presentation; framed tile with rarity/type-appropriate frame, no fake bg), title, description, stats list in mono key-value/chips (e.g. `CATEGORY: CORE`, `STACK: 8`). Lay out as a grid of cards where consecutive cards share a section (e.g. 2-column at wide, 1-column narrow) or individual plates; cards must not look like generic web cards — use blueprint/spec plate styling with corner brackets/hairlines. For many cards in a topic (`machines` has 10), flow in a responsive grid so scrolling isn't endless.
    - **Mob (`mob`):** **bestiary card**: colored initials badge per `GuideData.mobIconDraw` rules (BOSS amber `B`, ELITE red initials, WILDLIFE green initials, DARK gloom violet initials, default lumen current initials) + name, tag chip, description, stat readout `HP / DMG / POISE` in mono with icons; clean 1–2 column grid for the 12 enemies; never color-only — tag text + badge initials + label.
    - **Gap (`gap`):** vertical rhythm spacer tuned so content doesn't feel randomly spaced.
  - **Footer navigation within reader:** prev/next topic controls (reuse `codex.topic` with neighbor ids) + return/close (`nav.pause` / `CLOSE` with ESC), maybe topic position `03 / 14`; sticky or end-of-content; ensure reachable when scrolled. Scroll position behavior: when switching topics, scroll reader to top (and optionally preserve per-topic scroll positions — define behavior; simple top-reset is safest, note in NOTES).
  - **Scrollbar:** custom-styled, clearly visible thumb; nested? Only reader scrolls (topic list separately scrolls if needed); both must clip correctly and hit-test wheel on hovered pane.
- **Top bar / chrome:** title `CODEX`, `codex.topicCount`, close; integrate F-key strip pattern? Legacy codex closes via `nav.pause`; keep a clear back/close affordance with `ESC` glyph. Avoid inventing extra tabs that aren't real.

---

## 4. Required states (render all)

1. **Default topic** — e.g. `GETTING STARTED` (or visually rich mix) with headers, paragraphs, keys card, item cards; active topic in rail; comfortable reading view.
2. **Topic with keybind cards** — `CONTROLS` showing multiple keys blocks with live key glyph chips (varied: WASD, MOUSE_LEFT/RIGHT, SPACE, SHIFT, etc.).
3. **Topic with many item/machine cards** — `MACHINES + POWER` (10 cards) or `STRATA GUIDE` (4 cards) demonstrating card grid rhythm, long topic scrolling, icon quality.
4. **Bestiary topic** — `ENEMIES + BOSSES` (12 mob cards across tag categories: boss/elite/wildlife/dark/default) showing badge variants + stats.
5. **Long text topic scrolled** — e.g. `GPU + RTX HELP (LINUX)` mid-scroll showing paragraph measure, header rhythm and scrollbar; bottom-of-content state with prev/next controls visible.
6. **Topic hover + keyboard focus-visible** on rail item; **pressed** state.
7. **Reader scrolled / scrollbar thumb** active state; **hovering reader scroll vs rail scroll** demonstrates correct area.
8. **Narrow/long content stress** — long topic title or long mob/card description wrapping without clipping (use real longest content; if none long enough, test with real content at 80% width/140% scale).
9. **Prev/next boundary states** (first topic: prev disabled/hidden; last: next disabled/hidden).
10. **Close/back focus state** on close button and Esc hint.
11. **Optional proposed search** (clearly labeled concept) if you choose to include; otherwise skip and note why.
12. **Reduced-motion variant**.

---

## 5. Interaction & rules

- Clicking a topic row dispatches `codex.topic` with topic id; selected topic loads instantly, rail active state moves, reader resets scroll to top (per chosen rule), title/count update, focus remains sensible (row stays focused; reader content updated).
- Keyboard: Up/Down moves focus/selection in topic rail; Enter/Space opens; PageUp/PageDown/Home/End scroll reader when focused (or global scroll if reader isn't focusable — define and document; ensure keyboard users can scroll content); Tab moves between rail, reader (focusable for scroll), prev/next, close; arrow keys within reader scroll if appropriate; Esc closes.
- Gamepad: D-pad navigates topics/prev-next, B closes, shoulder buttons jump prev/next topic if implemented (mark proposed/existing), A selects, right stick/trigger scrolls reader — document mapping.
- Wheel scroll routed to hovered pane (rail or reader); no bleed to world; no click-through; cursor free, world input suppressed while open.
- Long content must never clip/overflow horizontally; text wraps; card grids reflow; no images stretched; no content hidden behind pinned footer; ensure bottom padding so last entry isn't obscured.
- Live keybind chips must reflect current Keybinds (in prototype use defaults; document dynamic binding requirement).
- Card icons resolved via `GuideData.iconDraw` semantics; missing icon keys should have safe fallback (not crash / not show broken image) — mention.
- Motion: topic switch content cross-fade/slide 6–8px ≤160ms + title update; rail selection 100–140ms; cards appear with subtle stagger only on first render or topic change (≤200ms total; no endless animation); reduced motion disables transforms. Avoid flashy motion while reading.

---

## 6. Responsive & scale

- Render at 1920×1080, 1280×720, 2560×1440, 3440×1440 and 80/100/140% scale.
- At 1280×720: keep rail + reader readable; rail may narrow (~220px) with compact row height and internal scroll; card grids collapse 2→1 column as needed; reader scrolls; prev/next accessible; no horizontal overflow.
- At 140% scale: verify rail still usable (scroll), reader measure caps (don't stretch lines across wide pane? at 1080p 140% effective width shrinks), cards reflow, long words/URLs/commands wrap sensibly (e.g. `overflow-wrap`/break behavior; note RCSS support and fallback), prev/next don't clip.
- On ultrawide: cap Codex console max width (e.g. ~1680–1760px) and allow backdrop around it; within reader cap paragraph measure while cards can use available grid width (e.g. 2–3 columns gracefully if real layout allows).
- At 2560/3440, typography should scale via UI scaling tokens, not become a tiny column in a huge panel; ensure composition intentional.

---

## 7. Data, bindings & actions contract (for NOTES.md)

- Table of 14 topics with id, title, icon proposal, entry counts/kinds, and the reader entry template mapping (`item.isHeader`, `item.isKeys`, `item.isPara`, `item.isCard`, `item.isMob`, `item.isGap`, fields: text/label/actions/icon/title/desc/stats/name/tag/hp/dmg/poise).
- Binding table: `codex.topics`, `codex.topicCount`, `codex.title`, `codex.entries` + item fields; formats and example values.
- Actions: `codex.topic`, `nav.pause`; close/back behavior; prev/next topic action mapping (existing action reuse documented; any new action marked proposed).
- Entry icon resolution rules from `GuideData` (CUBE/WEAPON/GLYPH/BADGE) and fallback behavior; live keybind chip source (`Keybinds` current keys).
- Sample content choices (which real topics/excerpts/entries used in prototype) and any representative icons.
- Scroll behavior (topic switch reset vs preserved), keyboard scroll model, focus management.
- Proposed enhancements (search, per-topic scroll memory) clearly separated.

---

## 8. RmlUi 6 mapping notes

- Content is data-driven via `codex.entries` list; each entry kind needs conditional visibility (legacy bindings use `item.isX` flags on template children or separate item templates). Recommend element structure/classes per kind; document how conditional blocks should be expressed in RML/RCSS or controller-driven class swaps.
- Rich typography: define font faces/weights/sizes/line-heights; RCSS wrapping behavior and any missing features (e.g. hyphenation/overflow-wrap) — specify fallbacks.
- Card grids: flex-wrap layout (safer than CSS grid if unsupported); equal-height cards or masonry-like alignment rules; icon tile texture registration.
- Key glyph chips component reuse from Controls page; mouse/gamepad glyphs.
- Scroll panes: clipping, custom scrollbar, wheel routing/hit-testing (legacy scroll offset bug called out).
- Motion: topic transition + reduced-motion; avoid heavy per-frame layout.
- Toast/none needed; live region for topic change announcements; accessibility semantics (headings, lists, reading order).

---

## 9. Deliverables

```text
design/rmlui/14_codex/
  index.html
  styles.css
  app.js
  assets/                    ← real/derived card icons, topic glyphs, badges, textures, fonts
  screenshots/
    1920x1080_start_default.png
    1920x1080_controls_keys_cards.png
    1920x1080_machines_cards_scrolled.png
    1920x1080_enemies_bestiary.png
    1920x1080_long_text_scrolled_bottom.png
    1920x1080_hover_focus_topic.png
    1920x1080_prev_next_boundary.png
    1280x720_start.png
    1280x720_enemies.png
    2560x1440_start.png
    3440x1440_start.png
    scale-080.png
    scale-140.png
    state_gallery.png
  NOTES.md
```

---

## 10. Acceptance checklist

- [ ] Feels like a premium in-world field manual / survey atlas, not generic web docs; cohesive with STRATA.
- [ ] All 14 real topics listed with correct titles/counts; real guide content used (no lorem ipsum).
- [ ] Every entry kind (header, paragraph, keys, card, mob, gap) has a distinct, polished, consistent treatment; cards and bestiary use real/derived icons and correct badge rules.
- [ ] Live keybind chips modeled; card icon kinds/fallback documented.
- [ ] Long content scrolls smoothly inside reader; no clipping/overflow; prev/next + close reachable at bottom; rail active/hover/focus states clear.
- [ ] Topic switching interactive in prototype with reset scroll behavior; keyboard/gamepad navigation + focus order documented.
- [ ] No dead search input (unless clearly marked proposed with data contract); no invented actions.
- [ ] 1280×720 → 3440×1440 and 80/100/140% verified; measure/typography remain excellent at every size.
- [ ] At least two critique/fix passes after screenshot inspection (typography/hierarchy/spacing specifically critiqued).
- [ ] `NOTES.md` complete with topic/entry/binding/action contracts, RmlUi mapping, assets, sample disclosures, proposals, risks.
