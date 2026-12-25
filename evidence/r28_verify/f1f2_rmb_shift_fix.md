# F1/F2 FIX — inventory RMB split/place-one + shift-click quick-move (VERIFY & COMPLETE round)

## ROOT CAUSE (three layers, all verified)
The inventory footer advertises `RMB SPLIT / PLACE ONE · SHIFT-CLICK QUICK-MOVE`
(inventory.rml:99) but in the production RmlUi host BOTH interactions were
unreachable — an advertised contract no input could ever trigger:

1. **Vendored RmlUi core**: `Context::ProcessMouseButtonUp` generates `Click`
   only for button 0 (upstream semantics) — a right click could never produce
   a click event (deps/RmlUi-6.0/Source/Core/Context.cpp:728-739 pre-fix).
2. **InputController**: forwarded `mouseUp` to the UI hosts for button 0 ONLY
   (InputController.java:948-957 pre-fix) — even the release never reached the
   host for the right button.
3. **Bridge**: dropped ALL modifier state — `nMouseButtonDown(button)` passed
   `ProcessMouseButtonDown(button, 0)` and the forwarder JNI'd a 7-arg
   `onUiEvent(...)` with no mods slot (rmlui_bridge.cpp pre-fix).
4. **clickInvSlot convention bug**: the RMB branches tested `button == 2` —
   a value NO real input path could ever produce (GLFW right = 1; the RmlUi
   world passes the GLFW index through verbatim). The `2` convention came from
   the LEGACY in-world overlay (InputController.java:970 pre-fix:
   `var5 == 1 ? 2 : 0` translates GLFW right to the legacy overlay's own 1-based
   convention) — it never applied to the prod UI hosts. The branch was
   HEADLESS-ONLY code: only battery checks ever reached it.

## THE FIX (smallest change at each layer)
- `deps/RmlUi-6.0/Source/Core/Context.cpp` — in the non-primary branch of
  `ProcessMouseButtonUp`, button 1 (right) now also dispatches `Mouseup` +
  `Click` on the hovered element; the event's `button` parameter carries the
  true index; active-chain/drag capture stays primary-only (a right click
  never starts a drag).
- `native/rmlui_bridge.cpp` — ProdForwardListener now packs the event's
  `shift_key/ctrl_key/alt_key/meta_key` booleans into GLFW-bit `mods`
  (SHIFT=1 CONTROL=2 ALT=4 SUPER=8 — same bits RmlUi's key_modifier_state
  uses) and the JNI forward signature gained the mods slot:
  `(String,String,String,String,int,int,int,int)V`. New export
  `Java_bf_ui_rml_RmlUi_nMouseButtonDownMods(button, mods)` feeds the real
  modifier state into the core. Middle-click filter unchanged.
- `bf/ui/rml/RmlUi.java` — `onUiEvent`/`handleUiEvent` take + route `mods`
  to every `Screens.onAction` call; `mouseDown` forwards mods via the new
  native call.
- `bf/ui/prod/Screens.java` — clickInvSlot RMB branches `button == 2` ->
  `button == 1` (GLFW/RmlUi right). PIN MIGRATION documented in-code.
- `bf/game/InputController.java` — right-button RELEASE forwarded to the
  active UI host (world-side RMB place/orbit untouched: the branch only runs
  while a UI host is active).
- `bf/debug/R14Checks.java` — the RMB pin's driven value migrated 2 -> 1
  (label + semantics unchanged; old value was unreachable-by-any-input).
  Old->new recorded per the ratchet rule (§3.2): NOT a falsified gate — the
  pin's semantic contract ("RMB places exactly one item") is identical.
- `bf/debug/GLGate.java` — all 11 probe call sites moved to the 8-arg
  forward; NEW live probes r28b: RMB split-half (held 4 / slot keeps 4),
  RMB place-one (slot2=1, held 3), shift-click quick-move (hotbar emptied to
  pack, count conserved) + `r28b_inventory_rmb_shift_1280x720.png` capture.

## VERIFICATION
- compile: `scripts/r23/compile_only.sh` -> 270 files, 0 errors, 0 warnings
- battery: HeadlessTest **2416 passed / 0 failed** (was 2403 at round start;
  +8 fx pins, +3 keybind pins, +2 sidecar pins earlier this round; the
  migrated R14 RMB pin PASSES against the new contract)
- native: libstrata_rml.so rebuilt from the vendored tree
  (2,576,728 bytes, 56 Java_bf exports — +1 nMouseButtonDownMods);
  static librmlui.a rebuilt from identical sources (verified byte-identical to
  the pre-recycle tree by `diff -rq` before the patch).
- live-GL proof (r28b probes + a real right-click round-trip): the final
  full GLGate run (see evidence/r28_verify/glgate_final/) — llvmpipe.

## STATUS
F1 FIXED (code+battery; live gate pending final run) · F2 FIXED (same).
The legacy Kit host inherits the same semantics for free: its
`activate(el, button)` passes the GLFW index and `pressMods` — with the
clickInvSlot migration, Kit RMB clicks now also split/place-one correctly.
