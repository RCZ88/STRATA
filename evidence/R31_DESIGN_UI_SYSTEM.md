# R31 UI SYSTEM DESIGN — how the STRATA interface is built, bound and driven

    Round:      R31 (UI redesign + inventory/database/performance engineering)
    Status:     DESIGN DOCUMENT (pre-implementation, per the R31 directive:
                "design the UI first, separately")
    Applies to: src/main/java/bf/ui/**, src/main/resources/rmlui_prod/**
    Hard laws:  (1) NO lag may be introduced. (2) NO texture may go blurry.

---

## 0. WHY THIS DOCUMENT EXISTS

The operator demanded the UI be designed on paper BEFORE more code is
touched. This is that design: what the system is, how a screen becomes
pixels, where every byte of state lives, and the laws that keep it fast and
sharp. It is the contract the R31 implementation is judged against.

---

## 1. THE FOUR LAYERS (architecture)

```
[ Main frame loop ]                        bf.Main
        |
        +-- Ui.host() -> RmlUi             bf.ui.rml.RmlUi  (the ONLY prod host)
                |
                1. bindFrame(screen)       bf.ui.prod.Screens / MachineScreens
                |      Java-side model refresh; change-gated by signatures
                2. pushModel()             RmlUi.pushModel (rev-gated diff push)
                |      only CHANGED slots cross JNI -> native
                3. updateHeldGhost()       cursor-held stack ghost
                4. nUpdate(dt)             native RmlUi context tick + render
                |
        +-- native bridge                  native/rmlui_bridge.cpp
                |      JNI: nSet / nSetNum / nSetRows / nUpdate / nShow ...
                |      prebuilt artifact: lib/native/libstrata_rml.so
                v
        RmlUi C++ core (RCSS layout, document tree, input, render geometry)
```

Layer responsibilities (one fact, one owner):

| Layer | Owns | Never does |
|---|---|---|
| Screens.java (view-models) | reads game state, builds row lists, publishes `inv.*`, `craft.*`, `set.*` paths into KitDocument.MODEL | layout, pixels, timing |
| KitDocument.MODEL (the model) | a flat path->value map + a `revision` counter; the single source of truth both hosts read | game mutation (binds are read-only; mutations happen only in action handlers) |
| RmlUi.pushModel | diff push: revision-gated; per-path change-detected; rows packed to 6 control-char-delimited strings | string building (Screens builds rows) |
| RML documents | structure + data bindings + action names (`data-action`, `data-for`, `{{path}}`) | per-frame logic |
| strata.rcss | ALL styling: the LIVING GRID tokens, components, states | per-element inline styles (kept minimal, only layout geometry) |
| native core | layout, rasterization, input hit-testing | game logic (it only emits events back) |

## 2. SCREEN LIFE CYCLE

1. `Ui.show(name)` -> RmlUi loads `rmlui_prod/<name>.rml` into a native
   document, pushes it on a screen STACK (nested screens supported: armor's
   fitting picker, confirm dialogs).
2. Every frame `RmlUi.update(dt)` calls `Screens.bindFrame(current)` for the
   TOP screen only. Settings-family screens bind the ACTIVE TAB.
3. ESC pops the top screen (`escape()`); nested modals close first.
4. `Ui.active()` gates the game: cursor capture, live input, world hints.

Screen set (all real, all bound): main_menu, pause, inventory, armor,
character, crafting, codex, machine, settings family (graphics/display/
audio/sim/camera/controls), confirm, boot, toasts, ghost, tooltip.

## 3. THE BINDING CONTRACT (anti-lag law #1)

A bind pass may run 60x/second. It therefore MUST be idempotent + cheap:

1. **Signature gate.** Every list rebuild is guarded by a signature string
   (`invSignature(inv) + '|' + q + '|' + invSelected + '|' + invCat` —
   Screens.java:336). Identical state -> ZERO list work, zero relayout.
2. **setIfChanged.** Every scalar publish goes through `setIfChanged`
   (Screens.java:41) which writes the model only on change; the model bumps
   its revision counter only when a value actually changed.
3. **Revision gate.** `pushModel` (RmlUi.java:794) iterates the model only
   when `model.revision() != lastModelRevision`; unchanged frames cost ~0.
4. **Per-path diff.** `pushText`/`pushNum` (RmlUi.java:837-849) compare
   against the last pushed value; only changed slots cross JNI.
5. **Proximity caches.** World scans are NEVER per-frame: the lathe
   proximity check caches 400ms (Screens.java:441-451).

LAW: no bind pass may allocate a row list, scan a chunk, or sort a list
unless the signature changed. Violating this is a lag regression.

## 4. DENSITY + GEOMETRY LAW

- The stage is 960dp wide, centered; all production panels are dp-sized.
- `uiScale` maps dp->px under a CAP law (R30): scale is clamped so fixed
  900px panels can never overflow the window (measured densities: 1.0 at
  720p default, 1.0875 at 720p with 200% fixture, 1.65 at 1080p, 1.0417 at
  768p — all proven by the R30 GLGate battery).
- Mouse events carry `uiScaleX/Y` (framebuffer->logical correction,
  InputController.updateUiScale:351-359) so clicks land on the element the
  player sees at any window size / DPI.
- R29 fixed the RmlUi `data-for` law: the data-for element is cloned as
  siblings, so the repeated child must carry the item template and the
  PARENT carries the flex layout (inventory.rml:66-81 documents it).

## 5. INPUT ROUTING

```
GLFW window callback -> InputController
  ui open?  -> Ui.key -> workspaceHotkey (F1-F5 tabs, Q drop,
               R31: number keys 1-9 place the held stack, see
               R31_DESIGN_INVENTORY_UI.md) -> RmlUi key path
  mouse     -> RmlUi nMouseMove/Button (scaled by uiScaleX/Y)
               native hit-test -> event -> onUiEvent -> Screens action
  world     -> frozen while uiOpen() (modal law)
```

- Button identity: GLFW 0 = LMB, 1 = RMB (the R28-verify F1 migration: the
  old `button == 2` test could never fire; clickInvSlot now reads 1 = right,
  Screens.java:687-699).
- Cursor ownership is a state machine (CAPTURED / ALT_PEEK / FREED /
  UI_MODAL, Main + InputController) — opening a screen FREED the cursor
  wrongly for years; the law is `grab(!active())` at every site.

## 6. STATE STYLING (the five interaction states)

Every interactive element styles all five states in RCSS, from one token
ladder (LIVING GRID, docs/DESIGN.md):
`default -> hover -> active/pressed -> selected -> disabled(ghost)`.
Availability booleans are published by the engine (`inv.canCalibrate`,
`inv.canSalvage`), and buttons take the ghost class through
`data-class-st-btn--ghost` when the action is unavailable — a disabled
action never looks clickable, and the REASON is always spelled in the
panel's action-note slot (`inv.actionNote`).

## 7. TOOLTIP SYSTEM (R30)

- One shared native tooltip document driven by the model slots
  `ui_tipTitle/Body/Tier/Spec/X/Y/Visible`.
- Slots are fed by inline `data-event-mouseover` expressions (the r.s*
  fields of the hovered row), so tooltips cost nothing until a hover.
- Coverage today: inventory hotbar/pack/catalog, character strip, crafting
  recipes. R31 adds: codex topic rail (entry counts). Machine rows and
  codex paragraphs deliberately show their full text inline (a tooltip
  repeating visible text adds noise, not information).

## 8. HONEST LIMITS (unchanged from R30, restated)

1. Keyboard TAB/arrow focus is wired in RCSS + parse-proven by the
   battery, but a live injected-keypress proof needs a hardware-GPU input
   harness the software-GL gate does not have. Status: wired, pending
   live-input proof.
2. The codex search is intentionally absent (no backing data model).

## 9. TEXTURE SHARPNESS LAW (no blur)

- World/UI atlases sample NEAREST (Renderer.java:609-610 sets
  GL_TEXTURE_2D_ARRAY min/mag = 9728 = GL_NEAREST). This is the crisp-voxel
  contract. No UI change may touch sampler state.
- UI panels use `dp` geometry + the density law; icon bitmaps are never
  scaled by fractional CSS pixel values (slot icons sit on integer dp
  grids), so no resample blur is introduced by layout.

## 10. WHAT R31 CHANGES IN THIS SYSTEM

| Change | File | Why |
|---|---|---|
| Inventory: SORT/CONSOLIDATE + 1-9 hotbar keys | PlayerInventory, Screens, inventory.rml, InputController | see R31_DESIGN_INVENTORY_UI.md |
| Codex topic rail tooltips (entry counts) | codex.rml, GuideData/Screens | closes the R30 honest gap with real info |
| Version stamps | Screens.bindPause | pause.version -> STRATA R31 |
| Atomic settings write | Settings.java, SettingsRegistry.java | see R31_DESIGN_DATABASE.md section 8 |

Nothing in this design adds per-frame cost: all additions are event-driven
(button clicks, key presses) and change-gated publishes.
