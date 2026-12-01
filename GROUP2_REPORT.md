# GROUP 2 REPORT — player/ (Inventory, Controls, Hand, Creative)

Nov 30, 2026. Playability Lockdown, executed strictly after Group 1's verified
gate. **Gate: 901 inherited checks still green + 30 new G2 checks → 931 green
at group close (968 total after G3/G4). GLBootTest boot gate PASSED under real
OpenGL 4.5 (`GL debug errors: 0, lum gate failures: 0`) with the new real-GL
hand-draw gate.**

---

## G2.1 — Inventory hitboxes + real slot-state mutation tests (REAL BUGS FOUND + FIXED)

**Bugs the new tests caught in the live click paths:**

1. **`PlayerInventory.setHotbar` silently redirected backpack writes into the
   hotbar.** `Math.floorMod(slot, HOTBAR)` meant every creative-catalog click
   on a backpack row (slots 9..35) wrote the item into hotbar slot `slot % 9`.
   Fixed: the setter now addresses the whole 36-slot inventory; hotbar writes
   are unchanged. Pinned by test.
2. **The creative catalog's hotbar row clicked at a DIFFERENT geometry than it
   drew.** The renderer draws 9 cells at `gy + col*(CELL+2)`, `py+PANEL_H-90`
   (40 px pitch), while the click handler read `survivalSlotAt` (32 px pitch,
   another Y entirely) — clicking the visible hotbar row did nothing, and
   clicks at invisible coordinates mutated phantom slots. Fixed: a dedicated
   `creativeHotbarAt` hit-test on the EXACT drawn rectangles, plus pick-up /
   place / merge / swap semantics on that row. `creativeHotbarSlotCenter` is
   the public render==hit parity seam.

**New automated coverage (all headless, no mocks — real click dispatch through
`Inventory.click` / `mouseMove` / `hoverKey`):**
```
PASS  g2.1: slot centers are distinct screen points
PASS  g2.1 PICK UP / PUT DOWN / SWAP / SPLIT HALF / PLACE ONE / MERGE / RETURN
PASS  g2.1 QUICK MOVE (shift-click to first open hotbar slot)
PASS  g2.1 HOVER SWAP (hover + key 3 swaps with hotbar slot 2)
PASS  g2.1 CATALOG: cell click lifts a full stack; the stack places into the DRAWN hotbar row
PASS  g2.2 hotbar sync: heldId(state.slot) follows the selected slot
```

## G2.3 — First-person hand renderer proven under real OpenGL

- Empty slot → the jointed forearm+fist (144 verts), held block → 3D mini
  cube (36), held STAIR → its true multi-box ShapeMesher geometry (72),
  equipped weapon → the modular cleaver rig, lantern → the off-hand rig,
  swing arc animates. All asserted headlessly through the new geometry-only
  seam (`HandRenderer(null)` + `testBridge` + `testVerts`).
- **Real-GL gate (GLBootTest, llvmpipe 4.5):** `[g2.3] hand viewmodel draws: 2
  in 2 frames` via the new `Renderer.dynamicDraws` counter — non-zero draw
  calls through the actual chunk-shader path, zero GL errors.

## G2.4 — Creative flight + Creative immunity

- **Shift descends in flight:** the flying branch now targets
  `vy = -0.42` while the sprint key (Shift) or sneak is held —
  `g2.4 flight: holding SHIFT while flying DESCENDS (vy=-0.414)`, release
  levels off (vy → 0).
- **Hostile AI never targets Creative:** `MobManager.update` publishes
  `playerVulnerable = !player.isCreative()` into every mob; the base
  chase/attack, `tryAttack`, and ALL subclass state machines (GloomStalker,
  GloomLurker, SlagHound, MossStalker, FeralAutomaton, KilnWarden,
  IronColossus, Valkor lifecycle, ValkorIronColossus, Ophir, SolisZero) gate
  on it; `MobManager.playerHit` additionally refuses any damage to a creative
  player. Proven with a husk adjacent for 80 ticks: creative → zero damage,
  no lock-on (the husk keeps wandering); the same husk in survival bites.

## G2.5 — Input overlap cleanup

- `SPRINT_ALT` moved off LEFT_ALT (it collided with the ALT pointer-toggle) →
  **RIGHT_SHIFT**; legacy `controls.json` carrying the old value is scrubbed.
- ALT (342/346) is now bound to NO gameplay action; the tap-alt pointer toggle
  owns it exclusively.
- **V = cycle shape form** (SHAPE_ALT), **VISOR moved V → K**; legacy V-visor
  binds scrub. Defaults carry zero duplicate-key conflicts (asserted).

## Live-run finding (fixed in this group's scope)

The 45 s live run surfaced **frame-crash NPE spam**:
`World.processRelights → ArrayDeque.poll() == null`. Root cause: Group 1's
async gen workers call `World.enqueueRelight` (unsynchronized add/clear on the
relight deque) while the render thread drains it under `lightLock` — the
circular buffer corrupts and `poll()` hands back null mid-iteration. Fixed:
`enqueueRelight` + `relightQueueSize` now synchronize on `lightLock`, and
`processRelights` never unboxes a drained slot. Re-run: **0 frame-crashes**,
clean exit, session saved.
