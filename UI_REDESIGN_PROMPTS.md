# STRATA UI Redesign Prompts

This file contains two prompts:

1. A prompt for a design AI that has no access to the codebase.
2. A prompt for revising the designer AI's prototype and specification.
3. A prompt for the coding agent that will implement the generated design.

## Prompt 1: UI design AI

```text
You are a senior game UI/UX designer and design-systems architect.

You do not have access to the game codebase. The following is a repository-context handoff. Treat it as authoritative context about the existing game and UI. Create a complete, implementation-ready UI/UX direction for this actual system, not for a generic voxel game.

## Repository-context handoff

The coding project is a Java/LWJGL voxel game. The production UI is built around RmlUi declarative documents and RCSS styles, with Java view-model and action-dispatch code behind them.

The important production areas are:

- `src/main/resources/rmlui_prod/*.rml`: production screen documents
- `src/main/resources/rmlui_prod/src/strata.src.rcss`: source component stylesheet
- `src/main/resources/rmlui_prod/strata.rcss`: generated/flattened stylesheet used by RmlUi
- `src/main/java/bf/ui/prod/Screens.java`: screen view-model binding and gameplay action routing
- `src/main/java/bf/ui/rml/RmlUi.java`: RmlUi host, model diffing, row packing, icon resolution, density, and native bridge calls
- `src/main/java/bf/ui/Ui.java`: UI facade, screen lifecycle, host selection, and legacy fallback
- `src/main/java/bf/ui/kit/`: older Kit UI host and shared model infrastructure
- `src/main/java/bf/ui/Menu.java`: older immediate-mode/legacy menu path
- `src/main/resources/rmlui_prod/tex/items/`: staged item icon assets

The project currently has a production RmlUi host, an older Kit host available as a fallback, prototype/harness paths, and legacy menu code. The redesign must assume that the coding agent will need to consolidate or isolate these paths. Do not design a system that requires another parallel UI architecture.

### Existing screen lifecycle

Screens are opened through a screen stack. The active top screen is bound every frame by Java code, then the model is diffed and pushed into the native RmlUi context. ESC should unwind the topmost layer first. Nested layers include armor fitting pickers and confirmation dialogs.

The production screen names are:

- `main_menu`
- `pause`
- `inventory`
- `armor`
- `character`
- `crafting`
- `codex`
- `machine`
- `graphics`
- `display`
- `audio`
- `camera`
- `sim`
- `controls`
- `confirm`
- `boot`
- `tooltip`
- `toasts`
- `ghost`

Settings are a family of screens sharing one shell. The current settings categories are graphics, display, audio, camera, simulation, and controls.

### Existing data and interaction contracts

The UI is not a static mockup. It already has real gameplay contracts that must be preserved:

- Inventory has a hotbar and a 6x6 pack grid.
- Inventory supports left-click move, right-click split/place-one, shift-click quick-move, Q drop, number-key hotbar placement, search, categories, and pack sorting.
- Inventory details include selected item name, tier/type, facts, action notes, equip, calibrate, salvage, and drop actions.
- Armor has four fitting slots: helmet/visor, chest/rig harness, legs/exoskeleton, and boots/mag-boots.
- Armor displays hull/health, defense, damage reduction, poise, armor-set information, set pieces, grid load, and hazard resistances for gloom, pressure, thermal, and thin air.
- Armor slot selection opens a fitting picker with equip, unequip, compare, and close behavior.
- Crafting has searchable/filterable recipes, recipe selection, ingredient requirements, station requirements, era/lock states, and a real craft action.
- Codex content comes from guide data and can contain topic navigation, paragraphs, keybind cards, item cards, machine cards, enemy/mob cards, and long text.
- Settings are registry-driven and typed as booleans, numbers, options, and actions. They use staged values with APPLY, REVERT, and RESET behavior.
- Display settings can require a real 12-second keep/revert confirmation transaction.
- Audio settings include live values, an audio test action, and mute behavior.
- Graphics, camera, display, audio, and simulation settings are connected to real runtime consumers and persistence.
- Machine screens expose real machine inputs, outputs, processing state, power/fluid state, recipes, and actions.
- Tooltips, toast notifications, a held-item ghost, and modal overlays are shared UI features.
- Mouse, keyboard, and gamepad navigation are intended to work through the same production UI.

The design must specify how these existing actions are represented visually. It must not replace them with invented controls or fake data.

### Existing markup and model constraints

RmlUi documents use declarative bindings such as `data-model`, `data-if`, `data-for`, `data-action`, `data-class-*`, and `{{model.path}}` expressions. Java publishes scalar values and row collections into a shared model. Some row collections are currently packed into generic positional fields such as `s0`, `s1`, `f0`, and `i0` before crossing the native bridge.

The design should therefore provide a clear component/data contract for every repeated component. For each component, name the data it needs and identify which values are:

- Display-only
- Selection state
- Availability state
- Disabled state
- Action identity
- Tooltip content
- Keyboard/gamepad hint

Do not require JavaScript, browser-only APIs, CSS features unavailable to RmlUi, or a web-only layout model.

### Existing visual implementation

The current production style is called “FIELD SURVEY / LIVING GRID.” It uses dark slate/black surfaces, amber accents, teal status values, chamfered/nine-patch panels, mono micro-labels, wide tracking, transparent glass panels, and a world-visible backdrop.

The current screens visually resemble an industrial telemetry/debug interface:

- Inventory: hotbar and pack grid on the left, item analysis on the right, category chips and a search bar above, action buttons and keyboard hints below.
- Armor: paper doll and four armor rows on the left, protection telemetry and hazard cards on the right, actions in the footer.
- Settings: a left navigation rail, a scrolling content area made of setting rows, and a pinned APPLY/REVERT/RESET/CLOSE footer.
- Codex: a topic rail on the left and a long article/card stream on the right.
- Pause/main menu: a menu column with status information and navigation actions.
- Machine: a machine-specific panel with operational state, inputs/outputs, and action controls.

The redesign may replace this visual language. It should not assume that amber borders, all-caps labels, or visible world backgrounds must remain.

### Existing visual evidence

The current repository contains captures that should be treated as evidence of the real problems:

- `evidence/captures_rmlui_battery/r31_inventory_sort_1280x720.png`
- `evidence/captures_rmlui_battery/r30_settings_ui200_1280x720.png`
- `evidence/captures_rmlui_battery/r22_armor_1280x720.png`
- `evidence/captures_rmlui_battery/r22_codex_1280x720.png`

If these images are supplied to you, inspect them. They show the world bleeding through panels, overly dense text, weak action hierarchy, excessive telemetry styling, and blank-looking item slots.

### Non-negotiable design constraints

- The UI must be readable when the world behind it is bright, dark, busy, or high contrast.
- The UI must not rely on the player deciphering tiny all-caps labels.
- Primary actions must be visually obvious.
- Disabled actions must look disabled and explain why.
- Empty states must teach the player what to do next.
- Important values must not be buried in decorative telemetry.
- The design must work with real item icons, but must also define a graceful missing-icon fallback.
- The design must support keyboard and gamepad navigation, not just mouse clicks.
- The design must not require every screen to be a fixed 960dp desktop panel.
- The coding agent must be able to implement the design incrementally without rewriting gameplay systems.

## Game context

The game is a first-person voxel survival, exploration, building, crafting, and combat game called STRATA.

Core activities include:

- Exploring a dangerous voxel world
- Mining and collecting resources
- Building structures and machines
- Crafting items
- Managing inventory and hotbar items
- Equipping armor and comparing equipment
- Reading a codex/guide
- Configuring graphics, audio, controls, camera, and simulation settings
- Operating machines
- Fighting enemies and bosses

The game contains these UI areas:

- Main menu
- Pause menu
- Inventory
- Armor/equipment
- Character
- Crafting
- Codex/guide
- Machine interfaces
- Settings
- Controls/keybinds
- Confirmation dialogs
- Tooltips
- HUD and hotbar

## Current UI problems

The existing UI feels ugly, difficult to use, and difficult to improve consistently.

Known problems:

- Too much all-caps text and excessive letter spacing
- Too many tiny mono/telemetry labels
- Excessive amber borders and dark transparent panels
- The 3D world shows through almost every screen and competes with the UI
- Inventory and armor icons can appear as blank white squares
- Settings are presented as a dense flat list
- Inventory actions are unclear and visually weak
- Armor stats have poor hierarchy
- Codex content is difficult to read
- Screens look like debug dashboards rather than a polished game
- Layouts feel fixed and cramped at different resolutions
- Different screens do not feel like parts of one coherent product
- Buttons, selection states, disabled states, focus states, and empty states are inconsistent
- The UI must support mouse, keyboard, and gamepad navigation
- The interface must remain readable over a visually rich voxel world

## Design goal

Create a polished, functional, ergonomic UI system that feels like a real shipped game.

The visual direction should be:

- Atmospheric
- Industrial/scientific
- Slightly rugged
- Readable
- Calm during planning
- Clear during combat and resource management
- Distinctive without becoming noisy
- More like a high-quality game interface than a developer dashboard

Do not blindly preserve the current “FIELD SURVEY / LIVING GRID” style. Evolve, simplify, or replace it where necessary.

## Design requirements

### 1. Global design system

Define:

- Color palette
- Background and scrim behavior
- Typography hierarchy
- Font roles
- Spacing scale
- Corner/radius rules
- Border and divider rules
- Panel elevation
- Icon style
- Status colors
- Interactive states
- Disabled states
- Focus states
- Selected states
- Error, warning, and success states
- Animation and transition principles
- Accessibility requirements
- Minimum hit targets
- Gamepad navigation rules

### 2. Global UI shell

Design:

- Full-screen modal behavior
- Screen title/header
- Navigation structure
- Back/close behavior
- Footer/action bar
- Breadcrumbs or contextual navigation if useful
- How much of the world should remain visible
- Behavior at 1280x720, 1920x1080, ultrawide, and small windows
- Responsive behavior rather than simply scaling a fixed layout

### 3. Inventory

Design a complete inventory experience including:

- Hotbar
- Main item grid
- Search
- Categories or filters
- Sort/consolidate
- Selected item details
- Item icon treatment
- Stack counts
- Durability
- Drag and drop
- Split stack
- Quick move
- Drop
- Equip
- Salvage
- Calibrate/enhance
- Empty states
- Invalid-action feedback
- Keyboard controls
- Gamepad controls
- Held-item/cursor ghost

Explain the information hierarchy and intended primary action.

### 4. Armor/equipment

Design:

- Character paper doll
- Armor slots
- Equipment comparison
- Defense and hazard protection
- Set bonuses
- Durability
- Weight/grid load
- Equip/unequip flow
- Replacement confirmation
- Empty slots
- Item comparison states
- Clear primary and secondary actions

### 5. Settings

Design:

- Settings navigation
- Category hierarchy
- Search
- Setting-row anatomy
- Toggle controls
- Sliders
- Dropdown/segmented choices
- Restart-required settings
- Apply/revert/reset behavior
- Unsaved changes state
- Display-mode confirmation
- Graphics presets
- Audio test controls
- Accessibility settings

Avoid presenting every option as an equally important flat row.

### 6. Codex/guide

Design:

- Topic navigation
- Search or filtering
- Readable article layout
- Headings
- Paragraphs
- Item cards
- Enemy cards
- Machine cards
- Keybind cards
- Progress/discovery state
- Related topics
- Scrolling behavior
- Presentation of long-form information without overwhelming the player

### 7. Machine interfaces

Design a reusable machine UI pattern supporting:

- Inputs
- Outputs
- Processing state
- Power/fluid status
- Progress
- Recipe selection
- Requirements
- Errors
- Start/stop
- Machine-specific detail panels

### 8. HUD and interaction feedback

Design:

- Hotbar
- Crosshair feedback
- Health
- Stamina
- Armor
- Status effects
- Tool durability
- Interaction prompts
- Toast notifications
- Objective/quest hints
- Damage and danger feedback
- Combat readability

## Required output

Produce an implementation-ready design package containing:

### A. Design principles

### B. Design tokens

Use a table containing:

- Token name
- Value
- Usage
- Notes

### C. Component library

For every component, define:

- Purpose
- Anatomy
- Variants
- States
- Content rules
- Responsive behavior
- Accessibility behavior

### D. Screen specifications

For every screen, provide:

- Screen goal
- Primary user task
- Layout structure
- Information hierarchy
- Main actions
- Secondary actions
- Empty states
- Error states
- Keyboard behavior
- Gamepad behavior
- Responsive behavior

### E. Wireframes

Provide text wireframes or diagrams for at least:

- Inventory
- Armor
- Settings
- Codex
- Machine screen
- Pause menu

### F. Before/after reasoning

Explain exactly how this design solves the current problems.

### G. Implementation handoff

Provide:

- Suggested component names
- Suggested CSS/RML class names
- Suggested data fields required by each component
- Required interaction states
- Required icon assets
- Required animations
- Migration order
- Visual QA checklist

Do not provide vague inspiration. Make concrete decisions.

Do not assume the implementation uses web HTML/CSS. Keep the design implementable in a game UI system with declarative markup, stylesheets, data binding, and Java-side action handlers.
```

## Prompt 2: revise the designer AI's existing prototype and spec

Use this prompt after the design AI has already produced a prototype and design document.

```text
Your first design pass produced:

- `strata-ui-prototype.html`
- `STRATA_UI_DESIGN.md`

The direction is currently called “Lineman case”: solid slate panels, teal as the main action color, and a side rail representing the five strata like a core sample.

That direction is promising, but the first pass is not ready for implementation yet because:

- It was not tested against the real game UI contracts.
- Some items and numbers are invented.
- Some buttons do nothing.
- The three looks differ mainly by color instead of layout and interaction behavior.
- Main menu, crafting, and dialogs do not have mockups.
- Component specifications are too short for reliable implementation.
- The design does not yet prove how the real inventory, armor, settings, codex, machine, and HUD behavior maps into the new design.

Revise the prototype and specification using the complete STRATA repository-context handoff from the earlier prompt.

## Required revision rules

1. Do not invent gameplay values where the handoff already describes real data.
2. Do not show buttons that have no real action contract. If an action is represented, label the required coding-agent action/data contract.
3. Treat the current RmlUi production screens as the migration target:
   - inventory
   - armor
   - character
   - crafting
   - codex
   - machine
   - settings family
   - pause/main menu
   - confirmation dialogs
   - HUD/hotbar
4. Preserve all real inventory interactions:
   - left-click move
   - right-click split/place-one
   - shift-click quick-move
   - Q drop
   - number-key hotbar placement
   - search
   - categories
   - sorting
   - equip
   - salvage
   - calibrate/enhance
5. Show how the armor picker, compare state, equip, unequip, set information, hazard resistance, and grid load are represented.
6. Show how staged settings, APPLY, REVERT, RESET, restart-required settings, and display keep/revert confirmation are represented.
7. Show how codex topic navigation, long article content, item cards, machine cards, enemy cards, and keybind cards are represented.
8. Show a machine screen with real-looking input, output, power/fluid, processing, recipe, requirement, error, and start/stop states.
9. Show the HUD and hotbar in both calm exploration and combat/danger states.
10. Define real empty, loading, unavailable, disabled, focused, selected, hover, pressed, error, warning, success, and confirmation states.
11. Define keyboard and gamepad navigation for every major screen.
12. Define responsive layouts for 1280x720, 1920x1080, ultrawide, small windows, and high UI scale.
13. Do not let the world fight the UI again. Define the scrim, opacity, contrast, and backdrop rules explicitly.
14. Keep “Lineman case” as the leading direction only if it remains readable and useful. Do not merely recolor the old UI.

## Required deliverables

### Prototype

Update `strata-ui-prototype.html` so it includes clickable, representative flows for:

- Inventory with an item selected
- Inventory with nothing selected
- Inventory with an unavailable action
- Armor with equipped armor
- Armor slot picker and comparison
- Settings with staged changes
- Settings with display confirmation
- Codex topic navigation and long content
- Machine idle state
- Machine processing state
- Machine error state
- Pause menu
- Main menu
- Crafting with a selected recipe
- Crafting with missing materials
- Confirmation dialog
- HUD exploration state
- HUD danger/combat state

The prototype may use mocked data, but every mocked value must be clearly marked as prototype data and must correspond to a real data field described in the handoff.

### Specification

Update `STRATA_UI_DESIGN.md` with:

- Full design tokens
- Full component anatomy
- Component states
- Screen-by-screen layout rules
- Named data contracts
- Action contracts
- Keyboard contracts
- Gamepad contracts
- Responsive behavior
- Accessibility behavior
- Icon fallback behavior
- Animation rules
- Migration order
- Visual QA checklist

For every prototype button, document:

- Button label
- Screen
- Intended action name
- Required data
- Enabled condition
- Disabled reason
- Resulting state change

## Final response

At the end, summarize:

- What was revised
- Which real STRATA systems are now represented
- Which parts remain mocked
- Which design decisions the coding agent must treat as authoritative
- Any remaining uncertainty that requires repository inspection
```

## Prompt 3: coding-agent implementation

```text
You are a senior game UI engineer. Implement a major UI improvement in the existing STRATA/MinecraftClone repository using the attached UI design package as the source of truth.

The design package was created by another AI and is included below or attached after this prompt.

Your job is to translate the design into the existing codebase safely, incrementally, and completely.

## Working rules

1. Inspect the repository before editing anything.
2. Identify the actual production UI path and use it consistently.
3. Verify every file, class, screen name, action, model path, and rendering assumption from the design package.
4. Preserve existing gameplay behavior.
5. Do not make cosmetic mockups disconnected from real state.
6. Do not add fake buttons or fake values.
7. Do not edit generated build output, screenshots, evidence captures, save files, or unrelated systems unless required.
8. Preserve unrelated user changes in the working tree.
9. Use the existing UI technology and conventions unless there is a clear reason to change them.
10. Avoid adding a second UI architecture. Consolidate toward one production path.

## Design package

[PASTE OR ATTACH THE DESIGN AI’S OUTPUT HERE]

## Existing repository context

The UI currently includes:

- RmlUi production documents under `src/main/resources/rmlui_prod/`
- Production UI styles under `src/main/resources/rmlui_prod/src/strata.src.rcss` and `src/main/resources/rmlui_prod/strata.rcss`
- Java screen/view-model logic under `src/main/java/bf/ui/prod/Screens.java`
- RmlUi host/model/native bridge logic under `src/main/java/bf/ui/rml/RmlUi.java`
- UI facade and host selection under `src/main/java/bf/ui/Ui.java`
- Legacy Kit UI and older menu/prototype code

## Known problems to fix

- Multiple UI host/fallback paths make changes difficult to reason about.
- The visual style is too dense, too uppercase, and too telemetry-like.
- The world shows through screens too strongly.
- Inventory and armor item icons can appear as blank white squares.
- Settings are a dense flat list.
- Inventory actions are not clearly prioritized.
- Armor information lacks hierarchy.
- Codex text is difficult to read.
- Screens contain too much one-off inline geometry.
- Responsive behavior is mostly fixed-size scaling.
- Empty, disabled, selected, focused, hover, and error states are inconsistent.

## Required implementation phases

### Phase 1 — Audit

Before changing code:

- Map the production screen lifecycle.
- Identify how screens are opened, closed, stacked, and escaped.
- Identify how models are published.
- Identify how actions are dispatched.
- Identify how mouse, keyboard, and gamepad input reach the UI.
- Identify the actual icon asset resolution path.
- Identify which UI host is active during a normal game run.
- Identify legacy/prototype paths that can be safely isolated.
- Record conflicts between the design package and the repository.

Provide a short audit report before implementation.

### Phase 2 — Foundation

Implement the shared design system first:

- Color tokens
- Typography hierarchy
- Spacing tokens
- Panel styles
- Button variants
- Tabs/navigation
- Setting rows
- Inventory slots
- Stat cards
- Empty states
- Tooltips
- Modal scrim
- Focus, selection, and disabled states
- Responsive shell behavior

Reduce one-off inline styles where practical.

### Phase 3 — Production shell

Implement:

- Consistent screen shell
- Readable scrim/background treatment
- Consistent header
- Consistent content area
- Consistent action/footer area
- Predictable close/back behavior
- Mouse, keyboard, and gamepad focus behavior
- Responsive layouts for 1280x720, 1920x1080, and small-window cases

### Phase 4 — Inventory gold standard

Fully redesign inventory first and use it as the quality benchmark.

It must include real functionality for:

- Hotbar
- Pack grid
- Search
- Categories
- Sort/consolidate
- Selection
- Item details
- Stack count
- Durability if available
- Drag/move
- Split/place-one
- Quick move
- Drop
- Equip
- Salvage
- Calibrate/enhance
- Held-item ghost
- Empty state
- Unavailable-action explanation
- Keyboard controls
- Gamepad controls

Fix the icon pipeline rather than hiding it:

- Resolve every valid item/block icon.
- Add a deliberate fallback icon for unresolved assets.
- Never render a blank white rectangle as the missing-icon state.
- Validate icon paths at boot or through a diagnostic check.

### Phase 5 — Other screens

Apply the same system to:

- Armor
- Character
- Settings
- Codex
- Crafting
- Machine screens
- Pause menu
- Main menu
- Confirmation dialogs
- Tooltips and toasts

Do not merely recolor the old layouts. Improve hierarchy, task flow, spacing, and action priority.

### Phase 6 — Architecture cleanup

Where safe:

- Remove or isolate obsolete visual paths.
- Ensure production screens do not depend on prototype-only state.
- Reduce duplicated screen markup.
- Replace brittle positional fields with named or clearly documented fields where practical.
- Do not break existing model/action contracts without updating all consumers.
- Keep game logic out of markup.
- Keep rendering/layout out of gameplay systems.

### Phase 7 — Validation

Run the relevant build and UI tests.

Verify:

- The project compiles.
- The game boots.
- Every screen opens.
- ESC closes the correct layer.
- Modals trap focus correctly.
- Inventory operations preserve item identity and counts.
- Armor equip/unequip works.
- Settings apply/revert/reset work.
- Display confirmation works.
- Codex content renders and scrolls.
- Machine actions remain functional.
- Icons render correctly.
- No text is clipped.
- No controls overlap.
- No important action looks like a disabled action.
- Keyboard navigation works.
- Gamepad navigation works if supported.
- The UI remains usable at different resolutions and UI scales.

Inspect or capture screenshots at:

- 1280x720
- 1920x1080
- Small-window mode
- High UI scale
- Inventory with items
- Inventory with nothing selected
- Armor with equipped items
- Settings with unsaved changes
- Codex with long content
- A machine screen with active processing

## Quality bar

The result should feel like one coherent shipped game UI.

Prioritize:

- Readability
- Clear task hierarchy
- Strong primary actions
- Consistent interaction states
- Comfortable spacing
- Reliable feedback
- Real data
- Responsive behavior
- Maintainability

Do not stop after creating a prettier stylesheet. Implement the actual interaction and state behavior required by the design.

At the end, report:

1. What was changed.
2. Which screens were completed.
3. Which architecture problems were reduced.
4. Which tests/checks were run.
5. Any remaining limitations.
6. The files changed.
```
