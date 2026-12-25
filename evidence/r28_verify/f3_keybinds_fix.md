# F3 — KEYBIND REMAPS ARE DISPLAY-ONLY (12 ACTIONS) — FIXED

**Agent:** A2b (KEYBIND FIX) · **Round:** R28 VERIFY & COMPLETE · **Files owned:** `src/main/java/bf/game/InputController.java`, `src/main/java/bf/debug/R28Checks.java` (pins only). Nothing else touched; no git commit.

## Root cause (file:line, pre-fix)

The controls screen writes remaps through `bf.game.Keybinds` (map: `controls.json`,
names `ATTACK:0, USE:1, PICK:2, SLOT_1..9:49..57, REWIND:90`), and most actions
already poll via `Keybinds.held(window, action)` / `Keybinds.is(action, code)`.
But 12 actions polled **hardcoded** inputs instead, so a saved remap changed the
label but not the gameplay:

| Action(s) | Hardcoded poll (pre-fix line numbers) | Site |
|---|---|---|
| ATTACK | `glfwGetMouseButton(window, 0)` | `InputController.java:1182` (held poll, `interact()`) |
| ATTACK | `var5 == 0` → `buffer.press(ATTACK)` | `InputController.java:871-873` (mouse-callback edge) |
| USE | `glfwGetMouseButton(window, 1)` | `InputController.java:1183` (held poll, `interact()`) |
| PICK | `var5 == 2` → `setHotbar(hit)` | `InputController.java:875-878` (mouse-callback edge) |
| SLOT_1..9 | `var3 >= 49 && var3 <= 57` → `state.slot = var3 - 49` | `InputController.java:670-672` (key-callback, live play) |
| SLOT_1..9 (UI mirror) | `var3 >= 49 && var3 <= 57` → `inv.hoverKey(var3 - 49 + 1)` | `InputController.java:424-426` (key-callback, inventory open) |
| REWIND | `glfwGetKey(window, 90)` | `InputController.java:1011` (held poll, `frameUpdate()`) |

Intentionally NOT changed (out of the 12, verified behavior of other rounds):
raw LMB click-to-recapture when ungrabbed, raw Alt polls (342/346 — Alt is a
modifier affordance, not a remappable action), the R27 third-person camera
orbit hold on physical RMB, machine/lathe panel 1/2 hotkeys, workspace F1-F5.

## The fix

Every poll for the 12 now resolves through the **live** `Keybinds` map into an
`int[13]` cache (`f3Binds`), refreshed once per frame and once per key/mouse
event (`refreshF3Binds()` → static pure `resolveLiveBinds(int[] out)`); the poll
sites compare **plain ints** — no map access, no boxing, no strings in the
per-frame/per-tick path (Law L7). `bindHeld(int code)` mirrors `Keybinds.held()`
semantics (codes 0..2 → `glfwGetMouseButton`, else `glfwGetKey`) so a bind moved
to either side of the mouse/keyboard split works. The cache is seeded with the
hardcoded defaults `{0,1,2,90,49..57}` so behavior is byte-identical when no
remap was saved, and the constructor seeds it before any event can fire.
Because the polls read **only** the resolved code, the old hardcoded input stops
firing the moment a remap lands (no parallel hardcoded path left → no
double-binding). Keyboard-remapped ATTACK/PICK are picked up on the key-callback
path (mouse codes 0..2 never reach the key callback, so the two paths cannot
double-fire); mouse-remapped slots are picked up on the mouse-callback path.
Polls stay exactly where they were (`frameUpdate()` per frame on the render
thread, `interact()` per 20 TPS tick from Main's tick loop) — the sim contract
is untouched.

Diff-style excerpt (InputController.java; the new F3 resolver block + the 5 poll
sites):

```diff
+ // ---- F3 KEYBIND FIX (W1 audit: 12 display-only remaps) ------------------
+ public static final int F3_ATTACK = 0; ... F3_REWIND = 3; F3_SLOT0 = 4; F3_BIND_COUNT = 13;
+ private final int[] f3Binds = {0, 1, 2, 90, 49, 50, 51, 52, 53, 54, 55, 56, 57};
+ public static void resolveLiveBinds(int[] out) {   // static + GL-free (pin target)
+    out[F3_ATTACK] = Keybinds.key(Keybinds.InputAction.ATTACK);   // ... USE/PICK/REWIND/SLOT_1..9
+ }
+ public static int slotIndexFor(int[] binds, int glfwCode) { ... return i or -1; }  // pure int compare
+ private void refreshF3Binds() { resolveLiveBinds(this.f3Binds); }
+ private boolean bindHeld(int code) {  // Keybinds.held semantics on a resolved int
+    return code <= 2 ? GLFW.glfwGetMouseButton(this.window, code) == 1
+                     : GLFW.glfwGetKey(this.window, code) == 1; }

-       boolean var20 = GLFW.glfwGetMouseButton(this.window, 0) == 1;   // interact(), ATTACK held
-       boolean var21 = GLFW.glfwGetMouseButton(this.window, 1) == 1;   // interact(), USE held
+       boolean var20 = this.bindHeld(this.f3Binds[F3_ATTACK]);
+       boolean var21 = this.bindHeld(this.f3Binds[F3_USE]);

-       boolean var3 = GLFW.glfwGetKey(this.window, 90) == 1;           // frameUpdate(), REWIND
+       boolean var3 = this.bindHeld(this.f3Binds[F3_REWIND]);

-       if (this.grabbed && var5 == 0) { this.buffer.press(InputBuffer.Action.ATTACK); }   // mouse cb
-       if (this.grabbed && var5 == 2 && this.hit != null) { ...setHotbar... }              // mouse cb
+       if (this.grabbed && var5 == this.f3Binds[F3_ATTACK]) { this.buffer.press(InputBuffer.Action.ATTACK); }
+       if (this.grabbed && var5 == this.f3Binds[F3_PICK] && this.hit != null) { ...setHotbar... }
+       int f3SlotMouse = this.slotBindIndex(var5);                  // mouse-remapped SLOT support
+       if (this.grabbed && f3SlotMouse >= 0) { this.state.slot = f3SlotMouse; ...hotbar cue... }

-       } else if (var3 >= 49 && var3 <= 57) { this.state.slot = var3 - 49; ... }           // key cb, live play
+       } else if (f3Slot >= 0) { this.state.slot = f3Slot; ... }     // f3Slot resolved per key event
-       } else if (!var17 && var3 >= 49 && var3 <= 57) { this.inv.hoverKey(var3 - 49 + 1, ...); }  // inv open
+       } else if (!var17 && f3Slot >= 0) { this.inv.hoverKey(f3Slot + 1, ...); }

+ // key cb: keyboard-remapped ATTACK/PICK (codes 0..2 never arrive here - no double-fire)
+ if (var5 == 1 && var3 > 2 && this.grabbed && !this.uiOpen()) {
+    if (var3 == this.f3Binds[F3_ATTACK]) { this.buffer.press(InputBuffer.Action.ATTACK); }
+    if (var3 == this.f3Binds[F3_PICK] && this.hit != null) { ...setHotbar... }
+ }
+ this.refreshF3Binds();   // top of frameUpdate(), key callback, mouse callback
```

## Verification

1. Compile (expect 270 files, 0 errors):
   `cd /home/z/my-project/blockforge && JAVA_HOME=/tmp/jdkdl/jdk-21.0.13.1+2 sh scripts/r23/compile_only.sh`
   → `compiling 270 source files...` / `compile OK (errors in stderr file: 0, warnings: 0)`

2. Headless battery (MUST stay 0 failed):
   `cd /home/z/my-project/blockforge && /tmp/jdkdl/jdk-21.0.13.1+2/bin/java -Xmx2g -Djava.awt.headless=true -cp "build/classes:src/main/resources:lib/*" bf.debug.HeadlessTest`
   - before my edit (same command, this session): `=== HEADLESS TEST: 2405 passed, 0 failed ===`
   - after my edit: `=== HEADLESS TEST: 2408 passed, 0 failed ===` (+3 = the new F3 pins; zero regressions)
   - pin output:
     - `PASS  r28 f3: the raw hardcoded polls are gone (mouse 0/1, key 90, number row) and the 12 polls read the resolved live codes`
     - `PASS  r28 f3: with no remap saved the poll resolution is the byte-identical defaults (ATTACK=0 USE=1 PICK=2 REWIND=90 SLOTS=49..57)`
     - `PASS  r28 f3: remapped ATTACK + SLOT_3 are honored by the poll resolver and the old default codes stop firing`
   - `controls.json` (CWD file the battery's Keybinds uses) verified byte-identical after the run (pin snapshots + restores it, HeadlessTest ROUND 11 pattern).

## New pins (bf/debug/R28Checks.java, "F3" section)

- `r28 f3: the raw hardcoded polls are gone (mouse 0/1, key 90, number row) and the 12 polls read the resolved live codes` — source-scan lock: old raw polls absent, new resolved-int polls present at every site.
- `r28 f3: with no remap saved the poll resolution is the byte-identical defaults (ATTACK=0 USE=1 PICK=2 REWIND=90 SLOTS=49..57)` — drives `InputController.resolveLiveBinds`/`slotIndexFor` headless.
- `r28 f3: remapped ATTACK + SLOT_3 are honored by the poll resolver and the old default codes stop firing` — live `Keybinds.remap` (ATTACK→'P', SLOT_3→'Q'), proves (a) remap honored, (b) old default code dead, (c) slot remap honored + untouched slots intact; restores map + file in `finally`.

`InputController` is GL-bound (constructor takes a GLFW window; HeadlessTest never
instantiates it), so per the campaign instruction the poll was extracted into the
testable pure method pair `resolveLiveBinds(int[])` + `slotIndexFor(int[], int)`
— the exact resolution the gameplay polls read (refreshF3Binds feeds the same
`f3Binds` cache the poll sites compare against) — and THAT is pinned.
