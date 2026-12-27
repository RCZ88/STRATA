package bf.game;

import bf.debug.PerfLogger;
import bf.entity.EntityManager;
import bf.entity.KilnWarden;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.entity.ProjectileSpec;
import bf.gfx.Hud;
import bf.gfx.ProfilerOverlay;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.phys.Aabb;
import bf.phys.Raycast;
import bf.ui.Console;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.world.ChunkManager;
import bf.world.ShapeStitcher;
import bf.world.TemplateManager;
import bf.world.World;
import bf.world.WorldGen;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.IntSupplier;
import javax.imageio.ImageIO;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL11;

public final class InputController {
   private final long window;
   private final GameState state;
   private final World world;
   private final Renderer renderer;
   private final ChunkManager manager;
   private final Hud hud;
   public static volatile PerfLogger perfDump;
   private final Inventory inv;
   private final Console console;

   /** R36: the runtime gate reads the live console (prod-doc evidence run). */
   public Console console() {
      return this.console;
   }
   private final MobManager mobs;
   private final Journal journal;
   private final Quests quests;
   private final EntityManager entities;
   public final InputBuffer buffer = new InputBuffer();
   private final InputController.Host host;
   private Player player;
   private Menu menu;
   public boolean grabbed = true;
   public Raycast.Hit hit;
   private boolean hasLast;
   private double lastX;
   private double lastY;
   private double mouseX;
   private double mouseY;
   private float uiScaleX = 1.0F;
   private float uiScaleY = 1.0F;
   private boolean leftDown;
   private final IntSupplier[] fb = new IntSupplier[2];
   private static final float SENS = 0.0024F;
   private static final int BREAK_REPEAT = 5;
   private static final int PLACE_REPEAT = 6;
   private boolean fullscreen = false;
   private String tpArg = null;
   private int tpDone = 0;
   private boolean jumpKeyPrev;
   /** R2/T3 (A4, R2-d): the Q tap-vs-hold lane - the EXISTING 350 ms
    * InputTriggerEvaluator (the E-key grammar) reused for the dodge
    * family: TAP = ground dash / air-dash / water lunge, HOLD = roll. */
   private static final int ACT_DODGE_VERB = 5;
   private final bf.ui.InputTriggerEvaluator verbTriggers = new bf.ui.InputTriggerEvaluator();
   /** R2/T3: the sprint+crouch slide rising-edge latch. */
   private boolean slideEdgePrev;
   private int jumpLatch;
   private double altPressAt = -1.0;
   /** R39 (first-char loss): the codepoint of the key that OPENED the UI at
    * uiOpenedAt (-1 = the opener had no codepoint, e.g. ESC). The 50 ms
    * char-swallow window is scoped to THIS codepoint only. */
   private int uiOpenKeyCp = -1;
   /** v5.9.1: true when the current Alt hold was used for something else
    * (Alt+Wheel block height, or any other key pressed while Alt was held) -
    * releasing Alt after such a combo must NOT free the pointer. */
   private boolean altComboUsed;
   /** R14B FIX (P0.2): HOLDING Alt temporarily exposes the cursor (a peek);
    * this flag says the current freed state was opened by the Alt hold
    * itself, so the release path knows to take it back. */
   private boolean altHoldFreed;
   /** R14B FIX (P0.2): KitApp screens that close through their own buttons
    * (Continue, applied settings, confirm dialogs) never pass through the
    * ESC/E grab logic - frameUpdate() takes the cursor back here. */
   private boolean kitHadCursor;
   private double lastSpaceEdgeAt;

   // ---- F3 KEYBIND FIX (W1 audit: 12 display-only remaps) ------------------
   // The settings UI could remap ATTACK/USE/PICK/SLOT_1..SLOT_9/REWIND, but
   // the gameplay polls stayed hardcoded: mouse buttons 0/1/2 (ATTACK/USE/
   // PICK), raw number keys 49..57 (SLOT_1..9) and raw key 90 = Z (REWIND)
   // - a saved remap was display-only. Every poll for those 12 now resolves
   // through the LIVE Keybinds map (the same map the controls screen writes)
   // into this int cache once per frame / per input event (refreshF3Binds()),
   // and the poll sites compare PLAIN INTS - no map access, no boxing, no
   // strings in the per-frame/per-tick poll path (Law L7). Defaults are
   // byte-identical when no remap was saved (ATTACK=0, USE=1, PICK=2,
   // SLOT_1..9=49..57, REWIND=90) and the OLD hardcoded input stops firing
   // the moment a remap lands (the polls read the resolved code only -
   // there is no parallel hardcoded path left to double-fire).
   public static final int F3_ATTACK = 0;
   public static final int F3_USE = 1;
   public static final int F3_PICK = 2;
   public static final int F3_REWIND = 3;
   public static final int F3_SLOT0 = 4;
   public static final int F3_BIND_COUNT = 13;
   /** resolved live codes; seeded with the hardcoded defaults so the very
    * first polls are correct even before the first refresh. */
   private final int[] f3Binds = {0, 1, 2, 90, 49, 50, 51, 52, 53, 54, 55, 56, 57};

   /** F3: resolve the LIVE codes for the 12 actions into out (length >=
    * F3_BIND_COUNT). Static + GL-free so the R28Checks pins can drive the
    * exact resolution the polls read through a remap, headless. */
   public static void resolveLiveBinds(int[] out) {
      out[F3_ATTACK] = Keybinds.key(Keybinds.InputAction.ATTACK);
      out[F3_USE] = Keybinds.key(Keybinds.InputAction.USE);
      out[F3_PICK] = Keybinds.key(Keybinds.InputAction.PICK);
      out[F3_REWIND] = Keybinds.key(Keybinds.InputAction.REWIND);
      out[F3_SLOT0] = Keybinds.key(Keybinds.InputAction.SLOT_1);
      out[F3_SLOT0 + 1] = Keybinds.key(Keybinds.InputAction.SLOT_2);
      out[F3_SLOT0 + 2] = Keybinds.key(Keybinds.InputAction.SLOT_3);
      out[F3_SLOT0 + 3] = Keybinds.key(Keybinds.InputAction.SLOT_4);
      out[F3_SLOT0 + 4] = Keybinds.key(Keybinds.InputAction.SLOT_5);
      out[F3_SLOT0 + 5] = Keybinds.key(Keybinds.InputAction.SLOT_6);
      out[F3_SLOT0 + 6] = Keybinds.key(Keybinds.InputAction.SLOT_7);
      out[F3_SLOT0 + 7] = Keybinds.key(Keybinds.InputAction.SLOT_8);
      out[F3_SLOT0 + 8] = Keybinds.key(Keybinds.InputAction.SLOT_9);
   }

   /** F3: the hotbar index 0..8 whose resolved slot code matches glfwCode,
    * or -1 when it matches none. Pure int compares over the resolved cache
    * (values() is never called here - Law L7); the key-callback and
    * mouse-callback slot polls both resolve through this. */
   public static int slotIndexFor(int[] binds, int glfwCode) {
      for (int i = 0; i < 9; i++) {
         if (binds[F3_SLOT0 + i] == glfwCode) {
            return i;
         }
      }

      return -1;
   }

   /** F3: pull the live codes into the cache. Called once per frame and once
    * per key/mouse event (13 map reads, zero allocation - the poll sites
    * below never touch the map). */
   private void refreshF3Binds() {
      resolveLiveBinds(this.f3Binds);
   }

   private int slotBindIndex(int glfwCode) {
      return slotIndexFor(this.f3Binds, glfwCode);
   }

   /** F3: poll a RESOLVED bind code - mouse buttons 0..2 through
    * glfwGetMouseButton, anything else through glfwGetKey (the Keybinds.held
    * semantics, minus the per-poll map lookup). */
   private boolean bindHeld(int code) {
      if (code < 0) {
         return false;
      } else {
         return code <= 2 ? GLFW.glfwGetMouseButton(this.window, code) == 1 : GLFW.glfwGetKey(this.window, code) == 1;
      }
   }

   /** v5.9.1: Linux IME (ibus/fcitx) grabs CTRL+SPACE as the input-method
    * hotkey before GLFW ever sees it. Detected once so the game can tell the
    * player exactly why sprint-jump does nothing and how to fix it. */
   public static boolean imeHotkeyRisk() {
      String var0 = System.getProperty("os.name", "").toLowerCase();
      if (!var0.contains("linux")) {
         return false;
      } else {
         // STRATA 1.0: GNOME's ibus runs without XMODIFIERS in Wayland
         // sessions, so the old single-env check silently missed it. Scan all
         // three IME environment variables.
         String var1 = System.getenv("XMODIFIERS");
         String var2 = System.getenv("GTK_IM_MODULE");
         String var3 = System.getenv("QT_IM_MODULE");
         String var4 = ((var1 == null ? "" : var1) + " " + (var2 == null ? "" : var2) + " " + (var3 == null ? "" : var3)).toLowerCase();
         return var4.contains("ibus") || var4.contains("fcitx");
      }
   }

   public InputController(
      long var1,
      GameState var3,
      World var4,
      Renderer var5,
      ChunkManager var6,
      Hud var7,
      Inventory var8,
      Console var9,
      MobManager var10,
      Journal var11,
      Quests var12,
      EntityManager var13,
      InputController.Host var14
   ) {
      this.window = var1;
      this.state = var3;
      this.world = var4;
      this.renderer = var5;
      this.manager = var6;
      this.hud = var7;
      this.inv = var8;
      this.console = var9;
      this.mobs = var10;
      this.journal = var11;
      this.quests = var12;
      this.entities = var13;
      this.host = var14;
      // F3: seed the live-bind cache so the first polls (a key/mouse event
      // can land before the first frameUpdate) read the real saved binds.
      this.refreshF3Binds();
   }

   public void setPlayer(Player var1) {
      this.player = var1;
      // R15 (S1): wire the action FSM's active-window consumer (after this.player exists)
      this.bindR15Actions();
   }

   public void attachMenu(Menu var1) {
      this.menu = var1;
   }

   // v5.6.1: single source of truth for "a UI panel owns the input".
   // machine/lathe panels were missing from every gate before, so the game kept
   // reading WASD/mouse-look and clicks while a panel was open.
   public boolean uiOpen() {
      return this.console.open
         || this.menu.open
         || this.inv.open
         || this.state.machineOpen
         || this.state.latheOpen
         || this.state.rewinding
         // v5.9.1: the H field guide is a real modal now (C/H/ESC close it,
         // gameplay input freezes while it is up)
         || this.hud != null && this.hud.showControls;
   }

   boolean panelWasOpen;
   boolean panelMachine;
   boolean panelLathe;
   boolean panelHadCursor;

   public void grab(boolean var1) {
      this.grabbed = var1;
      this.hasLast = false;
      GLFW.glfwSetInputMode(this.window, 208897, var1 ? 212995 : 212993);
      // v5.9.1: raw (unaccelerated) pointer input where the platform allows
      // it - removes double-application of desktop pointer acceleration on X11.
      if (var1) {
         try {
            if (GLFW.glfwRawMouseMotionSupported()) {
               GLFW.glfwSetInputMode(this.window, 208901, 1);
            }
         } catch (Throwable var3) {
         }
      }
   }

   public boolean fullscreen() {
      return this.fullscreen;
   }

   public void toggleFullscreen() {
      this.fullscreen = !this.fullscreen;
      long var1 = GLFW.glfwGetPrimaryMonitor();
      if (this.fullscreen) {
         GLFWVidMode var3 = GLFW.glfwGetVideoMode(var1);
         if (var3 != null) {
            GLFW.glfwSetWindowMonitor(this.window, var1, 0, 0, var3.width(), var3.height(), var3.refreshRate());
         }
      } else {
         int var5 = (int)Settings.get().num("winW", 0.0);
         int var4 = (int)Settings.get().num("winH", 0.0);
         if (var5 < 800 || var4 < 600) {
            var5 = 1280;
            var4 = 720;
         }

         GLFW.glfwSetWindowMonitor(this.window, 0L, 100, 100, var5, var4, -1);
      }

      // v6 F11 FIX: sync the DisplayService mirror so the settings display
      // screen's CURRENT line always matches the real window state, and an
      // in-flight 12-second mode confirm is cancelled by the manual toggle.
      try {
         bf.ui.kit.DisplayService.get().noteQuickToggle(this.fullscreen);
      } catch (Throwable var7) {
         // display service never attached (headless/harness) - nothing to sync
      }
   }

   /** v6 workspace keys: on every workspace-family screen the physical F1-F5
    * keys switch the five tabs (matching the "[ F1: CARGO PACK ]" labels), and
    * physical Q drops the selected stack on the inventory screen (the DROP
    * STACK (Q) button label). Consumed -> true. */
   private boolean workspaceHotkey(int var1) {
      String var2 = bf.ui.Ui.current();
      if (var2 == null) {
         return false;
      } else {
         switch (var2) {
            case "inventory":
            case "armor":
            case "crafting":
            case "character":
            case "codex":
            case "graphics":
            case "display":
            case "audio":
            case "controls":
               if (var1 >= 290 && var1 <= 294) {
                  String[] var3 = new String[]{"nav.inventory", "nav.armor", "nav.crafting", "nav.codex", "nav.graphics"};
                  fireWorkspaceAction(var2, var3[var1 - 290]);
                  return true;
               }

               if ("inventory".equals(var2) && var1 == 81) {
                  fireWorkspaceAction(var2, "inv.dropHeld");
                  return true;
               }

               // R31 (R31_DESIGN_INVENTORY_UI.md section 6): with a stack
               // on the cursor, keys 1-9 (GLFW 49..57) place/merge/swap it
               // on hotbar slot N-1. With an empty hand the keys stay dead
               // here (hotbar select is frozen while the UI is modal) - the
               // action itself no-ops on an empty hand, so gameplay keeps
               // its keys and the screen gains real ones.
               if ("inventory".equals(var2) && var1 >= 49 && var1 <= 57) {
                  fireWorkspaceAction(var2, "inv.hk." + (var1 - 48));
                  return true;
               }
               return false;
            default:
               return false;
         }
      }
   }

   /** R29 FIX (dead advertised keys): the F1-F5 tab labels and the "DROP
    * STACK (Q)" footer advertised these keys, but the dispatch went to
    * KitApp.clickAction - which is a no-op whenever the production RmlUi
    * host owns the UI (KitApp never booted, so its docs map is empty and
    * crafting was UNREACHABLE by keyboard, F1-F5 dead, Q dead). Route
    * through the LIVE host's real event entry instead: the RmlUi host
    * takes the same onUiEvent path a native click takes, everything else
    * keeps the legacy Kit dispatch. */
   private void fireWorkspaceAction(String currentScreen, String action) {
      if (bf.ui.Ui.rml()) {
         bf.ui.rml.RmlUi.onUiEvent(currentScreen, "", action, "", -1, 0, 0, 0);
      } else {
         bf.ui.kit.KitApp.clickAction(currentScreen, action, -1);
      }
   }

   private void updateUiScale() {
      int var1 = this.fb[0] != null ? this.fb[0].getAsInt() : 1;
      int var2 = this.fb[1] != null ? this.fb[1].getAsInt() : 1;
      int[] var3 = new int[1];
      int[] var4 = new int[1];
      GLFW.glfwGetWindowSize(this.window, var3, var4);
      this.uiScaleX = var3[0] > 0 ? (float)var1 / (float)var3[0] : 1.0F;
      this.uiScaleY = var4[0] > 0 ? (float)var2 / (float)var4[0] : 1.0F;
   }

   private float uiX() {
      return (float)this.mouseX * this.uiScaleX;
   }

   private float uiY() {
      return (float)this.mouseY * this.uiScaleY;
   }

   public void install(IntSupplier var1, IntSupplier var2) {
      this.fb[0] = var1;
      this.fb[1] = var2;
      // R14 C2: the console shares the KitText clipboard bridge (GLFW-backed)
      this.console.attachClipboard(() -> {
         try {
            String s = GLFW.glfwGetClipboardString(this.window);
            return s == null ? "" : s;
         } catch (Throwable t) {
            return "";
         }
      }, (s, mode) -> {
         try {
            GLFW.glfwSetClipboardString(this.window, s);
         } catch (Throwable ignore) {
         }
      });
      GLFW.glfwSetCharCallback(this.window, (var1x, var3) -> {
         // R37 FIX: the 250 ms post-open swallow window ate the 2nd/3rd
         // character of fast typists right after '/' opened the console
         // (autorepeat-free touch typing runs 60-100 ms/char). The window
         // only exists to eat the CHAR event of the very key that OPENED
         // the UI ('/' itself, 'e' for inventory) - GLFW delivers that in
         // the same event batch, microseconds later. 50 ms still covers
         // it and can never eat a human keystroke.
         // R39 FIX (first-char loss): the swallow window is now scoped to the
         // OPENING KEY'S OWN CODEPOINT (uiOpenKeyCp) instead of starving every
         // char for 50 ms after any UI open - a fast typist on a keyboard-opened
         // screen no longer loses exactly the first character. And a printable
         // char is TEXT - it can never be the keybind-rebind capture (that is a
         // KEY event) - cancel any dangling rebind so the first character is
         // not bound away instead of typed.
         if (!(GLFW.glfwGetTime() - this.state.uiOpenedAt < 0.05 && var3 == this.uiOpenKeyCp)) {
            if (this.console.open) {
               this.console.type(var3);
            } else if (bf.ui.Ui.active()) {
               if (bf.ui.prod.Screens.kbIsRebinding()) {
                  bf.ui.prod.Screens.kbCancelRebind(); // R39: chars are text, never binds
               }

               // R14 production UI: a focused textinput owns the char path
               bf.ui.Ui.text(var3);
            } else if (bf.ui.prototype.UiProto.active()) {
               bf.ui.prototype.UiProto.text(var3);
            } else if (this.menu.open) {
               this.menu.type(var3);
            } else if (this.inv.open) {
               this.inv.type(var3);
            }
         }
      });
      GLFW.glfwSetKeyCallback(
         this.window,
         (var1x, var3, var4, var5, var6) -> {
            // F3 KEYBIND FIX: refresh the live bind cache + resolve the
            // hotbar slot for this event before any poll - the gameplay and
            // inventory-hover slot polls below compare plain ints.
            this.refreshF3Binds();
            int f3Slot = this.slotBindIndex(var3);
            if (var3 != 342 && var3 != 346) {
               // v5.9.1: any key pressed while Alt is held turns the hold into
               // a combo (e.g. Alt+Tab) - releasing Alt then never ungrabs.
               if (this.altPressAt >= 0.0 && var5 == 1) {
                  this.altComboUsed = true;
               }

               // R2/T3 (A4): the Q verb family feeds the tap-vs-hold trigger
               // lane (the routing happens in frameUpdate under the gameplay
               // gate; TAP consumes the 150 ms InputBuffer press below).
               if (Keybinds.is(Keybinds.InputAction.DODGE, var3)) {
                  long varQMs = (long)(GLFW.glfwGetTime() * 1000.0);
                  if (var5 == 1) {
                     this.buffer.press(InputBuffer.Action.DODGE);
                     this.verbTriggers.onPress(ACT_DODGE_VERB, varQMs);
                  } else if (var5 == 0) {
                     this.verbTriggers.onRelease(ACT_DODGE_VERB, varQMs);
                  }
               }

               // F3 KEYBIND FIX: the ATTACK press-latch and the PICK pick up
               // KEYBOARD-remapped binds here - GLFW never reports mouse
               // buttons (codes 0..2) on the key path, so this can never
               // double-fire with the mouse-callback poll below.
               if (var5 == 1 && var3 > 2 && this.grabbed && !this.uiOpen()) {
                  if (var3 == this.f3Binds[F3_ATTACK]) {
                     this.buffer.press(InputBuffer.Action.ATTACK);
                  }

                  if (var3 == this.f3Binds[F3_PICK] && this.hit != null) {
                     this.state.inventory.setHotbar(this.state.slot, this.hit.id(), 64);
                     this.state.audio.play(this.world, "inventory", this.player.x, this.player.y + 1.4, this.player.z, 0.7F);
                  }
               }

               if (this.console.open && var5 == 2) {
                  if (var3 == 265) {
                     this.console.up();
                  } else if (var3 == 264) {
                     this.console.down();
                  } else if (var3 == 266) {
                     this.console.page(-1);
                  } else if (var3 == 267) {
                     this.console.page(1);
                  }
               } else if (var5 != 2 || var3 == 259) {
                  if (var5 == 1 || var5 == 2) {
                     if (this.console.open) {
                        if (var3 == 256) {
                           this.console.open = false;
                           this.grab(true);
                        } else if (var3 == 257 || var3 == 335) {
                           if (!this.console.submit()) {
                              // R39: submit() returns true when it COMPLETED a
                              // highlighted prediction ("predict next word"):
                              // complete first, dispatch only when the line is
                              // fully typed - ENTER no longer closes + runs a
                              // half-typed command.
                              this.console.open = false;
                              this.grab(true);
                           }
                        } else if (this.console.key(var3, var6)) {
                           // R14 C2: caret keys + ctrl A/C/V/X/Z/Y consumed by
                           // the editor (gameplay shortcuts stay suppressed)
                        } else if (var3 == 258) {
                           this.console.tab();
                        } else if (var3 == 265) {
                           this.console.up();
                        } else if (var3 == 264) {
                           this.console.down();
                        } else if (var3 == 266) {
                           this.console.page(-1);
                        } else if (var3 == 267) {
                           this.console.page(1);
                        }
                     } else if (bf.ui.Ui.active()) {
                        // R14 production UI owns the modal role; the rebinding
                        // capture runs before any other key handling (C1/C2)
                        if (bf.ui.prod.Screens.kbIsRebinding()) {
                           bf.ui.prod.Screens.kbCaptureKey(var3);
                        } else if (this.workspaceHotkey(var3)) {
                           // v6 workspace keys (F1-F5 tab row labels + Q drop):
                           // consumed before generic KitApp key handling
                           return;
                        } else if (Keybinds.is(Keybinds.InputAction.PAUSE, var3)) {
                           if (bf.ui.Ui.active()) {
                              bf.ui.Ui.escape();
                              // R14B FIX (P0.2): the polarity was inverted - ESC
                              // closing the last screen left the cursor FREED
                              // in live gameplay, and ESC on a nested screen
                              // CAPTURED it inside the UI. Capture exactly
                              // when no screen remains open.
                              this.grab(!bf.ui.Ui.active());
                           } else {
                              bf.ui.Ui.show("pause");
                              this.grab(false);
                              this.state.uiOpenedAt = GLFW.glfwGetTime();
                              this.uiOpenKeyCp = -1; // R39: ESC opener - no codepoint
                           }
                        } else {
                           bf.ui.Ui.key(var3, var6);
                        }
                     } else if (bf.ui.prototype.UiProto.active()) {
                        // R13 UI comparison: the prototype owns the modal role
                        if (Keybinds.is(Keybinds.InputAction.PAUSE, var3)) {
                           bf.ui.prototype.UiProto.close();
                           this.grab(true);
                        } else {
                           bf.ui.prototype.UiProto.key(var3, var6);
                        }
                     } else if (this.menu.open) {
                        if (Keybinds.is(Keybinds.InputAction.PAUSE, var3)) {
                           this.menu.close();
                        } else {
                           if (this.menu.rebindAction != null) {
                              if (var3 != 256) {
                                 String var18 = this.menu.rebindAction;
                                 this.menu.rebindAction = null;
                                 if (Keybinds.remap(var18, Keybinds.keyName(var3))) {
                                    this.state.toast("Rebound " + var18 + " -> " + Keybinds.keyName(var3));
                                 }
                              }

                              return;
                           }

                           this.menu.key(var3);
                        }
                     } else if (this.inv.open) {
                        boolean var17 = this.inv.searchActive();
                        if (Keybinds.is(Keybinds.InputAction.PAUSE, var3)) {
                           this.inv.toggle(this.player);
                           this.grab(true);
                        } else if (var3 == 259) {
                           this.inv.type(8);
                        } else if (!var17 && f3Slot >= 0) {
                           // F3 KEYBIND FIX: the inventory hotbar-hover mirrors
                           // the LIVE SLOT_x binds (was the raw number row).
                           this.inv.hoverKey(f3Slot + 1, this.state);
                        }
                     } else if (this.state.latheOpen) {
                        this.handleLatheKey(var3, var6);
                     } else if (this.state.machineOpen) {
                        if (Keybinds.is(Keybinds.InputAction.PAUSE, var3) || var3 == 69) {
                           this.state.machineOpen = false;
                           this.grab(true); // v5.6.1: recapture cursor when the panel closes
                        } else if (var3 == 49) {
                           this.machinePanelAction(true);
                        } else if (var3 == 50) {
                           this.machinePanelAction(false);
                        }
                     } else if (this.hud != null && this.hud.showControls) {
                        // v5.9.1: the field guide owns the keyboard while open -
                        // C / H / ESC (and the menu PAUSE bind) close it, every
                        // other key is consumed so the guide never leaks into
                        // gameplay (the old "C / ESC - CLOSE" label was a lie:
                        // ESC opened the menu on top of the guide and C did
                        // nothing).
                        if (Keybinds.is(Keybinds.InputAction.PAUSE, var3) || var3 == 67 || var3 == 72) {
                           this.hud.showControls = false;
                        }
                        return;
                     } else if (Keybinds.is(Keybinds.InputAction.CONSOLE, var3) || var3 == 47) {
                        this.state.uiOpenedAt = GLFW.glfwGetTime();
                        this.uiOpenKeyCp = 47;
                        this.console.open = true;
                        // R39: seed a FRESH line ("/") - the old type(47) path
                        // appended '/' to a stale editor (a reopened console
                        // read "/gamemode/"), and a remapped CONSOLE bind left
                        // the line empty so no suggestions ever appeared.
                        this.console.setText("/");

                        this.grab(false);
                     } else if (Keybinds.is(Keybinds.InputAction.PAUSE, var3)) {
                        if (this.state.heldShapeForm != 0) {
                           this.exitShapeMode();
                        }

                        if (bf.ui.Ui.booted()) {
                           // R14 production UI: ESC opens the KitApp pause menu
                           // R14B FIX (P0.2): grab polarity inverted - opening
                           // pause CAPTURED the cursor (menu unusable until a
                           // click or Alt). Opening releases it; ESC-again closes
                           // and recaptures in the same transition.
                           bf.ui.Ui.openPauseOrClose();
                           this.grab(!bf.ui.Ui.active());
                           if (bf.ui.Ui.active()) {
                              this.state.uiOpenedAt = GLFW.glfwGetTime();
                              this.uiOpenKeyCp = -1; // R39: ESC opener - no codepoint
                           }
                        } else if (bf.ui.prototype.UiProto.mode() == bf.ui.prototype.UiProto.Mode.PRODUCTION) {
                           // R13 production UI: ESC opens the UiKit pause menu
                           bf.ui.prototype.UiProto.open();
                           this.grab(false);
                        } else {
                           this.menu.toggle();
                           this.grab(false);
                        }
                     } else if (Keybinds.is(Keybinds.InputAction.INVENTORY, var3)) {
                        if (bf.ui.Ui.booted()) {
                           // R14: the production inventory (UiKit-owned, bound
                           // to PlayerInventory + Equipment + real crafting)
                           if (bf.ui.Ui.active() && "inventory".equals(bf.ui.Ui.current())) {
                              bf.ui.Ui.close();
                           } else {
                              bf.ui.Ui.show("inventory");
                           }
                           // R14B FIX (P0.2): same inverted-polarity defect as
                           // ESC - opening captured the cursor inside the UI.
                           this.grab(!bf.ui.Ui.active());
                           if (bf.ui.Ui.active()) {
                              this.state.uiOpenedAt = GLFW.glfwGetTime();
                              // R39: letter keys open with the lowercase char
                              // codepoint (GLFW A-Z 65..90 -> a-z 97..122)
                              this.uiOpenKeyCp = var3 >= 65 && var3 <= 90 ? var3 + 32 : var3;
                           }
                        } else {
                           this.inv.toggle(this.player);
                           this.grab(!this.inv.open);
                           if (this.inv.open) {
                              this.state.uiOpenedAt = GLFW.glfwGetTime();
                              this.uiOpenKeyCp = var3 >= 65 && var3 <= 90 ? var3 + 32 : var3; // R39
                           }
                        }
                     } else {
                        if (Keybinds.is(Keybinds.InputAction.DODGE, var3)) {
                           // R2/T3: the buffer.press moved up to the raw key
                           // branch so RELEASE events also feed the trigger
                           // evaluator (this fallback keeps the legacy press
                           // semantics for any path that skips it).
                           if (var5 == 1) {
                              this.buffer.press(InputBuffer.Action.DODGE);
                           }
                        }

                        if (Keybinds.is(Keybinds.InputAction.BLOCK, var3)) {
                           this.buffer.press(InputBuffer.Action.BLOCK);
                        }

                        if (Keybinds.is(Keybinds.InputAction.HEAL, var3)) {
                           if (this.player.healCharges <= 0) {
                              this.state.toast("NO HEAL CHARGES - refill at a powered tether stake");
                           } else if (this.player.health >= 20) {
                              this.state.toast("Already at full integrity");
                           } else if (this.player.healChannelTicks <= 0 && this.player.canAct()) {
                              this.player.healChannelTicks = 20;
                              this.state.toast("Field healing - HOLD POSITION");
                           }
                        }

                        if (Keybinds.is(Keybinds.InputAction.LANTERN, var3)) {
                           this.player.lanternOn = !this.player.lanternOn;
                           this.state.toast(this.player.lanternOn ? "Lantern lit" : "Lantern shuttered");
                        }

                        // STRATA 1.0: in-game RTX (voxel GI) hotkey - F10 cycles
                        // OFF -> LOW -> HIGH, persists, and tells the user what
                        // it did (no menu digging needed).
                        if (var3 == GLFW.GLFW_KEY_F10 && var4 == 1) {
                           int varGi = (this.renderer.rtx.gi + 1) % 3;
                           this.renderer.rtx.gi = varGi;
                           bf.gfx.Settings.get().setBool("rtgi", varGi > 0);
                           this.state.toast("RTX GLOBAL ILLUM: " + (varGi == 0 ? "OFF" : (varGi == 1 ? "LOW" : "HIGH")));
                           if (varGi > 0 && this.renderer.softwareGL) {
                              this.state.toast("WARNING: SOFTWARE GL (llvmpipe) DETECTED - RTX WILL RUN VERY SLOWLY");
                           }
                        }

                        if (Keybinds.is(Keybinds.InputAction.DEBUG_OVERLAY, var3)) {
                           this.state.debug = !this.state.debug;
                        } else if (Keybinds.is(Keybinds.InputAction.PROFILER, var3)) {
                           this.hud.profiler.page = (this.hud.profiler.page + 1) % 5;
                           this.state.toast("Profiler: " + ProfilerOverlay.PAGE_NAMES[this.hud.profiler.page]);
                        } else if (Keybinds.is(Keybinds.InputAction.PERF_DUMP, var3)) {
                           if (perfDump != null) {
                              this.state.toast(perfDump.dump());
                           } else {
                              this.state.toast("Perf dump: logger not running");
                           }
                        } else if (Keybinds.is(Keybinds.InputAction.DEBUG_VIEW, var3)) {
                           this.renderer.debugChannel = (this.renderer.debugChannel + 1) % 8;
                           String[] var13 = new String[]{"full lighting", "albedo", "normals", "sky-light", "block-light", "AO", "UV", "atlas layer"};
                           this.state.toast("Debug view: " + var13[this.renderer.debugChannel]);
                        } else if (Keybinds.is(Keybinds.InputAction.CULL, var3)) {
                           this.renderer.cullEnabled = !this.renderer.cullEnabled;
                           this.state.toast("Backface cull " + (this.renderer.cullEnabled ? "ON" : "OFF"));
                        } else if (Keybinds.is(Keybinds.InputAction.CHAR_MODEL, var3)) {
                           // R35: the operative-rig debug cycle - vanguard ->
                           // vein_walker -> runeblade -> lineman, persisted in
                           // settings (playerRigIdx) exactly like the
                           // character-select UI writes it; Main rebinds the
                           // clip-event AnimRuntime the next tick.
                           bf.gfx.CharacterRigs.Entry rEntry = bf.gfx.CharacterRigs.debugCycle();
                           if (rEntry != null) {
                              this.state.toast("OPERATIVE RIG: " + rEntry.name()
                                 + " (" + rEntry.role() + ")");
                           }
                        } else if (Keybinds.is(Keybinds.InputAction.VIEW, var3)) {
                           // ROUND 10: third-person camera (F5, the standard
                           // view key; backface cull moved to F12). The body
                           // + armor render through the mob entity path.
                           this.renderer.thirdPerson = !this.renderer.thirdPerson;
                           // R27 BRIEF E: leaving third person clears the
                           // orbit/zoom state (clean re-entry), entering it
                           // re-anchors the body facing to the live player
                           // yaw (one lazy init in renderThirdPersonBody).
                           if (!this.renderer.thirdPerson) {
                              this.renderer.tpOrbitYaw = 0.0F;
                              this.renderer.tpOrbitPitch = 0.0F;
                              this.renderer.tpOrbitHeld = false;
                              this.renderer.tpZoomDeltaM = 0.0F;
                           } else {
                              this.renderer.tpBodyYawInit = false;
                           }
                           this.state.toast("Camera: " + (this.renderer.thirdPerson ? "THIRD-PERSON (RMB orbit, wheel zoom)" : "FIRST-PERSON"));
                        } else if (Keybinds.is(Keybinds.InputAction.HIDE_HUD, var3)) {
                           this.state.hudOn = !this.state.hudOn;
                        } else if (var3 == 72) {
                           this.hud.showControls = !this.hud.showControls;
                        } else if (var3 == 74) {
                           this.hud.trackerCollapsed = !this.hud.trackerCollapsed;
                           this.state.toast(this.hud.trackerCollapsed ? "Quest tracker collapsed (J expands)" : "Quest tracker expanded");
                        } else if (Keybinds.is(Keybinds.InputAction.TRACE, var3)) {
                           this.player.traceOn = !this.player.traceOn;
                           this.player.traceTicks = 0;
                           System.out.println("=== PHYSICS TRACE " + (this.player.traceOn ? "ON" : "OFF") + " ===");
                        } else if (Keybinds.is(Keybinds.InputAction.SCREENSHOT, var3)) {
                           this.screenshot();
                        } else if (Keybinds.is(Keybinds.InputAction.FULLSCREEN, var3)) {
                           this.toggleFullscreen();
                        } else if (Keybinds.is(Keybinds.InputAction.STEP_ASSIST, var3)) {
                           this.player.stepAssist = !this.player.stepAssist;
                           this.state.toast("Surefooted step-assist " + (this.player.stepAssist ? "ON" : "OFF"));
                        } else if (Keybinds.is(Keybinds.InputAction.SHAPE_EXIT, var3)) {
                           this.exitShapeMode();
                        } else if (!Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, var3) && (var3 != 84 || this.state.heldShapeForm == 0)) {
                           if (Keybinds.is(Keybinds.InputAction.ROTATE, var3)) {
                              TemplateManager var15 = TemplateManager.get();
                              if (var15.selected != null) {
                                 var15.ghostRot = var15.ghostRot + 1 & 3;
                                 this.state.toast("Template rotated 90 (" + var15.ghostRot * 90 + " degrees)");
                              } else {
                                 this.state.heldShapeOrient = this.state.heldShapeOrient + 1 & 63;
                                 if (this.state.heldShapeForm != 0) {
                                    this.state.toast("Shape rotated (orient " + this.state.heldShapeOrient + ")");
                                 }
                              }
                           } else if (Keybinds.is(Keybinds.InputAction.SHAPE, var3) || Keybinds.is(Keybinds.InputAction.SHAPE_ALT, var3)) {
                              // STRATA 1.0 F3+G: with the F3 overlay up, the G
                              // bind (SHAPE) toggles the compact frame/tick
                              // sparkline instead of the chisel, and is consumed
                              // here (V keeps shaping; with F3 off, G/V shape as
                              // before). Reached only with no modal UI open.
                              if (Keybinds.is(Keybinds.InputAction.SHAPE, var3) && this.state.debug) {
                                 this.state.debugGraph = !this.state.debugGraph;
                                 return;
                              }

                              int var16 = this.state.inventory.heldId(this.state.slot);
                              if (var16 > 0 && var16 < Blocks.COUNT && Blocks.solid(var16)) {
                                 this.state.heldShapeForm = (this.state.heldShapeForm + 1) % 13;
                                 if (this.state.heldShapeForm == 0) {
                                    this.state.heldShapeOrient = 0;
                                 }

                                 String[] var8 = new String[]{
                                    "FULL CUBE",
                                    "HALF SLAB",
                                    "QUARTER PLATE",
                                    "STAIR",
                                    "SLOPE 45",
                                    "SLOPE CORNER",
                                    "CHAMFER",
                                    "COLUMN",
                                    "GIRDER",
                                    "CORBEL ARCH",
                                    "CHANNEL",
                                    "TRIM EDGE"
                                 };
                                 this.state
                                    .toast(
                                       "Form: "
                                          + var8[Math.max(0, this.state.heldShapeForm - 1)]
                                          + (this.state.heldShapeForm == 0 ? " (plain block)" : "  R=rotate")
                                          + (!Blocks.canShape(var16) ? "  [MATERIAL LOCKED: CUBE ONLY]" : "")
                                    );
                              } else {
                                 this.state.toast("Hold a building block to chisel shapes (V or G)");
                              }
                           } else if (Keybinds.is(Keybinds.InputAction.REGISTRY_RELOAD, var3)) {
                              try {
                                 BlockRegistry.reload();
                                 this.state.toast("Registry reloaded: " + BlockRegistry.get().count() + " blocks (restart to re-bake textures)");
                              } catch (Exception var12) {
                                 this.state.toast("Reload failed: " + var12.getMessage());
                              }
                           } else if (Keybinds.is(Keybinds.InputAction.REGISTRY_SAVE, var3)) {
                              try {
                                 this.state.toast("blocks.json saved -> " + BlockRegistry.get().save());
                              } catch (Exception var11) {
                                 this.state.toast("Save failed: " + var11.getMessage());
                              }
                           } else if (f3Slot >= 0) {
                              // F3 KEYBIND FIX: hotbar select reads the LIVE
                              // SLOT_x binds (was the raw number row) - a
                              // saved remap moves the key, the old number
                              // stops selecting.
                              this.state.slot = f3Slot;
                              this.state.audio.play(this.world, "hotbar", this.player.x, this.player.y + 1.4, this.player.z, 0.8F);
                           } else if (Keybinds.is(Keybinds.InputAction.FLY, var3)) {
                              if (this.player.isCreative()) {
                                 this.player.flying = !this.player.flying;
                                 this.player.vy = 0.0;
                                 this.state.toast("Fly " + (this.player.flying ? "ON" : "OFF"));
                              } else {
                                 this.state.toast("Flight is CREATIVE-only (press M to switch mode)");
                              }
                           } else if (Keybinds.is(Keybinds.InputAction.GAMEMODE, var3)) {
                              this.player.setMode(this.player.isSurvival() ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL);
                              if (this.player.isCreative()) {
                                 this.state.toast("CREATIVE MODE - no hearts, flight (F), instant break");
                              } else {
                                 this.state.toast("SURVIVAL MODE - hearts, timed mining, no flight");
                              }
                           } else if (Keybinds.is(Keybinds.InputAction.VISOR, var3)) {
                              this.renderer.visorLensMode = this.state.visorMode = (this.state.visorMode + 1) % 3;
                              this.player.visorMode = this.state.visorMode;

                              this.state.toast("VISOR: " + switch (this.state.visorMode) {
                                 case 1 -> "CURRENT";
                                 case 2 -> "STRUCTURAL STRESS";
                                 default -> "NORMAL";
                              });
                           }
                        } else {
                           int var14 = this.state.inventory.heldId(this.state.slot);
                           if (this.state.heldShapeForm != 0 && var14 > 0 && var14 < Blocks.COUNT && Blocks.solid(var14)) {
                              this.stepHeightOffset(var3 == 84 ? 1 : (Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, var3) ? 1 : 1));
                           } else if (!Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, var3) && Keybinds.is(Keybinds.InputAction.CONSOLE, var3)) {
                              this.state.uiOpenedAt = GLFW.glfwGetTime();
                              this.uiOpenKeyCp = var3 >= 65 && var3 <= 90 ? var3 + 32 : var3;
                              this.console.open = true;
                              // R39: same fresh-line seeding as the primary open path.
                              this.console.setText("/");
                              this.grab(false);
                              return;
                           }
                        }
                     }
                  }
               }
            } else {
               // R14B FIX (P0.2): the explicit cursor state machine.
               // States: CAPTURED_GAMEPLAY (grabbed) / ALT_PEEK (this hold
               // temporarily exposes the cursor) / FREED (deliberate free or
               // an Alt+combo the window manager swallowed) / UI_MODAL (the
               // production screens own the cursor). Production screens now
               // count as modal here - the old uiOpen() gap let Alt recapture
               // or free the cursor UNDER an open KitApp screen.
               boolean var7 = this.uiOpen()
                  || bf.ui.Ui.active()
                  || bf.ui.prototype.UiProto.active()
                  || this.player != null && this.player.deathTick >= 0;
               if (var5 == 1) {
                  if (!this.grabbed && !var7) {
                     this.grab(true);
                     this.altPressAt = -1.0;
                     this.altHoldFreed = false;
                     return;
                  }

                  // STRATA 1.0 STALE-ALT FIX: always (re)initialize on press.
                  // After Alt+Tab the release event is never delivered, so the
                  // old `altPressAt < 0` guard left altComboUsed=true latched
                  // and the NEXT Alt tap did nothing ("Alt is dead").
                  this.altPressAt = GLFW.glfwGetTime();
                  this.altComboUsed = false;
                  if (!var7 && this.grabbed) {
                     // R14B: HOLDING Alt exposes the cursor for the duration
                     // of the hold (the old code freed it only on release, so
                     // a plain hold did nothing - "alt doesn't show the mouse").
                     this.grab(false);
                     this.altHoldFreed = true;
                  } else {
                     this.altHoldFreed = false;
                  }
               } else if (var5 == 0) {
                  if (this.altPressAt >= 0.0) {
                     boolean var12 = this.altComboUsed;
                     this.altPressAt = -1.0;
                     this.altComboUsed = false;
                     if (this.altHoldFreed) {
                        this.altHoldFreed = false;
                        if (var12 && !this.grabbed) {
                           // Alt+Tab: the OS owns the pointer now - leave it
                           // freed; clicking back into the window recaptures.
                           this.state.toast("MOUSE FREED - PRESS ALT OR CLICK TO RECAPTURE");
                        } else if (!var12 && !var7 && !this.grabbed) {
                           // a pure peek: restore capture when the hold ends
                           this.grab(true);
                        }
                     } else if (this.grabbed && !var12 && !var7) {
                        // legacy tap path (the hold began while a modal was
                     // open or the pointer was already free): tap = toggle
                        this.grab(false);
                        this.state.toast("MOUSE FREED - PRESS ALT OR CLICK TO RECAPTURE");
                     }
                  } else {
                     this.altPressAt = -1.0;
                     this.altComboUsed = false;
                     this.altHoldFreed = false;
                  }
               }
            }
         }
      );
      GLFW.glfwSetCursorPosCallback(this.window, (var3, var5, var7) -> {
         this.mouseX = var5;
         this.mouseY = var7;
         if (!this.grabbed || this.player == null) {
            int var14 = var1.getAsInt();
            int var10 = var2.getAsInt();
            this.updateUiScale();
            if (bf.ui.Ui.active()) {
               bf.ui.Ui.mouseMove(this.uiX(), this.uiY());
               return;
            }
            if (bf.ui.prototype.UiProto.active()) {
               bf.ui.prototype.UiProto.mouseMove(this.uiX(), this.uiY());
            }

            if (this.menu.open) {
               this.menu.mouseMove((double)this.uiX(), (double)this.uiY(), var14, var10, this.leftDown);
            }

            if (this.inv.open) {
               this.inv.mouseMove((double)this.uiX(), (double)this.uiY(), var14, var10);
            }
         } else if (!this.hasLast) {
            this.lastX = var5;
            this.lastY = var7;
            this.hasLast = true;
         } else {
            double var9 = var5 - this.lastX;
            double var11 = var7 - this.lastY;
            this.lastX = var5;
            this.lastY = var7;
            if (this.state.rewinding) {
               this.state.rewindFrac = Math.clamp(this.state.rewindFrac + var9 / 700.0, 0.0, 1.0);
            } else {
               float var13 = 0.0024F * this.renderer.rtx.sensMult;
               if (this.renderer.thirdPerson && this.renderer.tpOrbitHeld) {
                  // R27 BRIEF E: FREE ORBIT - while RMB is held the mouse
                  // deltas drive the camera's orbit offset INSTEAD of the
                  // player: the view swings around the body, the body keeps
                  // its facing, and the offset re-centers on release. The
                  // orbit pitch rides inside the same +-1.55 band the camera
                  // clamps player.pitch to.
                  this.renderer.tpOrbitYaw += (float)var9 * var13;
                  float r27OrbitPitch = this.renderer.tpOrbitPitch + (float)var11 * var13;
                  this.renderer.tpOrbitPitch = Math.max(-bf.gfx.ThirdPersonFeel.ORBIT_PITCH_CLAMP,
                     Math.min(bf.gfx.ThirdPersonFeel.ORBIT_PITCH_CLAMP, r27OrbitPitch));
               } else {
                  this.player.yaw += (float)var9 * var13;
                  if (this.state.invertY) {
                     var11 = -var11;
                  }

                  this.player.pitch = Math.clamp(this.player.pitch + (float)var11 * var13, -1.55F, 1.55F);
               }
            }
         }
      });
      GLFW.glfwSetMouseButtonCallback(this.window, (var3, var5, var6, var7) -> {
         int var8 = var1.getAsInt();
         int var9 = var2.getAsInt();
         this.updateUiScale();
         // F3 KEYBIND FIX: refresh the live bind cache so the edge polls
         // below read the saved remaps (mouse events can land between frames).
         this.refreshF3Binds();
         if (var5 == 0) {
            boolean var10 = this.leftDown = var6 == 1;
            if (var6 == 0 && bf.ui.Ui.active()) {
               bf.ui.Ui.mouseUp(var5);
            } else if (var6 == 0 && bf.ui.prototype.UiProto.active()) {
               bf.ui.prototype.UiProto.mouseUp(var5);
            } else if (var6 == 0 && this.menu.open) {
               this.menu.mouseMove((double)this.uiX(), (double)this.uiY(), var8, var9, false);
            }
         } else if (var5 == 1 && var6 == 0) {
            // R28-verify F1 (VERIFY & COMPLETE round): forward the RIGHT-button
            // RELEASE to the active UI host. The RmlUi core (patched this
            // round) generates the right-click Click on mouse-up, but only if
            // the release reaches it - before this, hosts saw releases for the
            // primary button only, so the inventory's advertised RMB
            // SPLIT / PLACE ONE could never fire. World-side right-button
            // handling (block place, camera orbit) is untouched: this branch
            // runs only while a UI host is active.
            if (bf.ui.Ui.active()) {
               bf.ui.Ui.mouseUp(var5);
            } else if (bf.ui.prototype.UiProto.active()) {
               bf.ui.prototype.UiProto.mouseUp(var5);
            }
         }

         if (var6 == 1) {
            // R37 FIX: while the command console owns the keyboard the mouse
            // must stay dead too - the old fallthrough hit the
            // !grabbed-&&-LMB branch and RE-CAPTURED the cursor mid-type
            // (the next click then ATTACKED while typing), and every other
            // branch polled gameplay actions. The console documents are
            // pointer-events:none display overlays - clicks belong to
            // nothing. (Scroll stays routed above: it pages the log.)
            if (this.console.open) {
               return;
            }

            if (bf.ui.Ui.active()) {
               bf.ui.Ui.mouseDown(var5, var7);
               this.state.audio.play(this.world, "ui", this.player.x, this.player.y + 1.4, this.player.z, 0.7F);
            } else if (bf.ui.prototype.UiProto.active()) {
               bf.ui.prototype.UiProto.mouseDown(var5);
               this.state.audio.play(this.world, "ui", this.player.x, this.player.y + 1.4, this.player.z, 0.7F);
            } else if (this.menu.open) {
               this.menu.click((double)this.uiX(), (double)this.uiY(), var8, var9);
               this.state.audio.play(this.world, "ui", this.player.x, this.player.y + 1.4, this.player.z, 0.7F);
            } else if (this.inv.open) {
               this.inv.click((double)this.uiX(), (double)this.uiY(), var8, var9, (var7 & 1) != 0, var5 == 1 ? 2 : 0, this.state, this.player);
               this.state.audio.play(this.world, "inventory", this.player.x, this.player.y + 1.4, this.player.z, 0.8F);
            } else if (this.state.machineOpen || this.state.latheOpen) {
               // v5.6.1: panel is up - clicks belong to the panel, never to the world
               // (this was the BUG-06 pointer leak: clicking a panel fired weapons)
            } else if (this.hud != null && this.hud.showControls) {
               // v5.9.1: click anywhere closes the field guide (modal behavior)
               this.hud.showControls = false;
            } else if (!this.grabbed && var5 == 0) {
               this.grab(true);
            } else {
               // F3 KEYBIND FIX: the mouse-poll family reads the LIVE resolved
               // codes - ATTACK press, PICK, and any SLOT bound to a mouse
               // button. A saved remap moves the action; the old hardcoded
               // button stops firing.
               if (this.grabbed && var5 == this.f3Binds[F3_ATTACK]) {
                  this.buffer.press(InputBuffer.Action.ATTACK);
               }

               if (this.grabbed && var5 == this.f3Binds[F3_PICK] && this.hit != null) {
                  this.state.inventory.setHotbar(this.state.slot, this.hit.id(), 64);
                  this.state.audio.play(this.world, "inventory", this.player.x, this.player.y + 1.4, this.player.z, 0.7F);
               }

               int f3SlotMouse = this.slotBindIndex(var5);
               if (this.grabbed && f3SlotMouse >= 0) {
                  this.state.slot = f3SlotMouse;
                  this.state.audio.play(this.world, "hotbar", this.player.x, this.player.y + 1.4, this.player.z, 0.8F);
               }
            }
         }

         // R27 BRIEF E: RMB (button 1) is free in live play - LMB attacks,
         // MMB picks - so it becomes the FREE-ORBIT hold for the third-person
         // camera. The flag is live only while the pointer is grabbed: every
         // UI path releases the grab, which releases the orbit with it, and
         // the release event (var6 == 0) always clears the hold.
         if (var5 == 1) {
            this.renderer.tpOrbitHeld = var6 == 1 && this.grabbed;
         }
      });
      GLFW.glfwSetScrollCallback(this.window, (var1x, var3, var5) -> {
         if (this.console.open) {
            this.console.scroll((int)Math.signum(var5) * 3);
         } else if (bf.ui.Ui.active()) {
            bf.ui.Ui.scroll((int)Math.signum(var5));
         } else if (bf.ui.prototype.UiProto.active()) {
            bf.ui.prototype.UiProto.scroll((int)Math.signum(var5));
         } else if (this.menu.open && this.menu.settingsPanelOpen()) {
            // v5.6.1: was INVERTED (wheel-up scrolled the panel DOWN); sign flipped to match the guide/rebind lists
            this.menu.settingsScroll = Math.max(0, this.menu.settingsScroll - (int)Math.signum(var5) * 6);
         } else if (this.menu.open) {
            this.menu.scroll((int)Math.signum(var5));
         } else if (this.inv.open) {
            this.inv.scroll(var5);
         } else if (this.grabbed) {
            int var7 = this.state.inventory.heldId(this.state.slot);
            if (this.state.heldShapeForm != 0 && var7 > 0 && var7 < Blocks.COUNT && (GLFW.glfwGetKey(this.window, 342) == 1 || GLFW.glfwGetKey(this.window, 346) == 1)) {
               // v5.9.1: Alt+Wheel is the block-height combo - flag it so the
               // following Alt release does NOT free the pointer.
               this.altComboUsed = true;
               this.stepHeightOffset((int)Math.signum(var5));
               return;
            }

            // R27 BRIEF E: in third person the wheel owns the ZOOM (the
            // camera brief's standard: wheel = boom distance). The hotbar
            // keeps its 1..9 keys, and first person keeps the wheel cycling.
            if (this.renderer.thirdPerson) {
               this.renderer.tpZoomDeltaM = bf.gfx.ThirdPersonFeel.zoomDeltaAfter(
                  bf.gfx.FeelSettings.tpDistance, this.renderer.tpZoomDeltaM,
                  (int)Math.signum(var5));
               return;
            }

            int var8 = this.state.slot;
            this.state.slot = Math.floorMod(this.state.slot - (int)Math.signum(var5), 9);
            if (this.state.slot != var8) {
               this.state.audio.play(this.world, "hotbar", this.player.x, this.player.y + 1.4, this.player.z, 0.8F);
            }
         }
      });
      GLFW.glfwSetWindowFocusCallback(this.window, (var1x, var3) -> {
         if (!var3 && this.grabbed) {
            this.grab(false);
         }

         // R14B FIX (P0.3): a pointer that left the window stops delivering
         // cursor-pos events - drop the stale hover/press so no button keeps
         // its outline while the window is unfocused.
         if (!var3) {
            bf.ui.Ui.clearTransientPointer();
            this.altHoldFreed = false;
         }

         if (var3) {
            // STRATA 1.0: focus regained - clear any Alt state the window
            // manager swallowed while we were away (Alt+Tab leaves
            // altComboUsed latched, killing the next Alt tap).
            this.altPressAt = -1.0;
            this.altComboUsed = false;
         }
      });
   }

   private void stepHeightOffset(int var1) {
      this.state.heldHeightSteps = Math.floorMod(this.state.heldHeightSteps + var1, 4);
      this.state.toast(String.format("BLOCK HEIGHT +%.2f  (Y / T / ALT+WHEEL cycles)", (double)this.state.heldHeightSteps * 0.25));
   }

   public void exitShapeMode() {
      boolean var1 = this.state.heldShapeForm != 0 || this.state.heldHeightSteps != 0;
      this.state.heldShapeForm = 0;
      this.state.heldShapeOrient = 0;
      this.state.heldHeightSteps = 0;
      this.state.toast(var1 ? "BUILD MODE OFF - plain cube (X / ESC exits)" : "Build mode already off (plain cube)");
   }

   public boolean frameUpdate(int var1) {
      // F3 KEYBIND FIX: refresh the live bind cache once per frame - every
      // poll this frame (REWIND here, ATTACK/USE in the tick's interact())
      // then compares plain ints (Law L7: no map access in the poll path).
      this.refreshF3Binds();
      // v5.9.1 ALT SAFETY: some Linux window managers (GNOME Alt+drag) eat the
      // Alt release event entirely. If we still think Alt is held but the OS
      // says it is up, resolve the hold exactly as a real release would:
      // R14B P0.2 - a peek-hold takes the cursor back (the player is back in
      // the window); a combo-hold leaves it freed for the OS with the toast.
      if (this.altPressAt >= 0.0 && GLFW.glfwGetTime() - this.altPressAt > 0.3 && GLFW.glfwGetKey(this.window, 342) == 0 && GLFW.glfwGetKey(this.window, 346) == 0) {
         boolean var19 = this.altComboUsed;
         this.altPressAt = -1.0;
         this.altComboUsed = false;
         boolean varKitHere = bf.ui.Ui.active();
         if (this.altHoldFreed) {
            this.altHoldFreed = false;
            if (!var19 && !this.grabbed && !this.uiOpen() && !varKitHere) {
               this.grab(true);
            } else {
               this.state.toast("MOUSE FREED - PRESS ALT OR CLICK TO RECAPTURE");
            }
         } else if (this.grabbed && !this.uiOpen() && !varKitHere && !var19) {
            this.grab(false);
            this.state.toast("MOUSE FREED - PRESS ALT OR CLICK TO RECAPTURE");
         }
      }

      // R14B FIX (P0.2): screens closed by their own buttons (Continue, an
      // applied settings flow, a confirm dialog) never pass through the ESC/E
      // grab logic - if a KitApp screen owned the cursor last frame and no
      // screen is open now, gameplay takes it back. quit()/regenerate paths
      // are unaffected (they tear the window down).
      if (this.kitHadCursor && !bf.ui.Ui.active() && !this.uiOpen()) {
         this.grab(true);
      }
      this.kitHadCursor = bf.ui.Ui.active();

      // v5.6.1: if a machine/lathe panel closed itself (machine broken, lathe
      // close()) while the cursor was freed for it, recapture so the player is
      // never stuck pointer-less in the world
      if (this.panelHadCursor && !this.uiOpen() && (this.panelMachine || this.panelLathe)) {
         this.grab(true);
      }
      this.panelMachine = this.state.machineOpen;
      this.panelLathe = this.state.latheOpen;
      this.panelHadCursor = !this.grabbed && (this.state.machineOpen || this.state.latheOpen);
      // F3 KEYBIND FIX: REWIND polls the LIVE bind (default Z) - a saved
      // remap moves the rewind hold, the old raw key stops firing.
      boolean var3 = this.bindHeld(this.f3Binds[F3_REWIND]);
      if (this.tpArg != null && this.tpDone == 0 && var1 >= 60) {
         this.tpDone = 1;
         String[] var5 = this.tpArg.split(",");
         this.player.setPosition(Double.parseDouble(var5[0]), Double.parseDouble(var5[1]), Double.parseDouble(var5[2]));
         System.out.println("[tp] debug teleport to " + this.tpArg + " pos=" + this.player.x + "," + this.player.y + "," + this.player.z);
      }

      if (var3 && !this.state.rewinding && this.grabbed && !this.inv.open && !this.menu.open) {
         this.state.rewinding = true;
         this.state.rewindFrac = 1.0;
      }

      if (!var3 && this.state.rewinding) {
         this.state.rewinding = false;
         this.state.rewindTarget = this.journal.oldestTick() + (long)((double)(this.journal.tick - this.journal.oldestTick()) * this.state.rewindFrac);
         int var16 = this.journal.rewindTo(this.state.rewindTarget);
         if (var16 > 0) {
            this.state.toast("Chronoshard restored " + var16 + " blocks");
         }
      }

      // v5.6.1: gate ALL live-game input on uiOpen() so machine/lathe panels freeze the game input
      boolean var2 = this.grabbed && !this.uiOpen() && this.player.deathTick < 0;
      if (var2) {
         boolean var8 = Keybinds.jumpHeld(this.window);
         if (var8 && !this.jumpKeyPrev) {
            this.buffer.press(InputBuffer.Action.JUMP);
            double var6 = GLFW.glfwGetTime();
            if (this.lastSpaceEdgeAt > 0.0 && var6 - this.lastSpaceEdgeAt <= 0.26 && this.player.isCreative()) {
               this.player.flying = !this.player.flying;
               this.player.vy = 0.0;
               this.state.toast(this.player.flying ? "FLIGHT ON (double-tap)" : "FLIGHT OFF (double-tap)");
               this.lastSpaceEdgeAt = 0.0;
            } else {
               this.lastSpaceEdgeAt = var6;
            }
         }

         this.jumpKeyPrev = var8;
         if (var8) {
            this.jumpLatch = 4;
         }

         if (this.jumpLatch > 0) {
            this.jumpLatch--;
         }

         this.player.forward = Keybinds.held(this.window, Keybinds.InputAction.FORWARD);
         this.player.back = Keybinds.held(this.window, Keybinds.InputAction.BACK);
         this.player.left = Keybinds.held(this.window, Keybinds.InputAction.LEFT);
         this.player.right = Keybinds.held(this.window, Keybinds.InputAction.RIGHT);
         this.player.jump = var8 || this.jumpLatch > 0;
         this.player.sneak = Keybinds.sneakHeld(this.window);
         boolean var9 = this.player.sprint = Keybinds.sprintHeld(this.window) && !this.player.sprintBlocked();
         // ---- R2/T3 (A4, ruling R2-d): the Q verb family + the slide ----
         // The direction composition stays exactly as the legacy dodge read
         // it (input axes projected on the look yaw).
         double var17 = Math.sin((double)this.player.yaw);
         double var10 = Math.cos((double)this.player.yaw);
         double var12 = 0.0;
         double var14 = 0.0;
         if (this.player.forward) {
            var12 += var17;
            var14 += -var10;
         }

         if (this.player.back) {
            var12 += -var17;
            var14 += var10;
         }

         if (this.player.left) {
            var12 += -var10;
            var14 += -var17;
         }

         if (this.player.right) {
            var12 += var10;
            var14 += var17;
         }

         // (a) sprint+crouch rising edge -> SLIDE (committed glide)
         boolean varSlideEdge = var9 && this.player.sneak && this.player.onGround;
         if (varSlideEdge && !this.slideEdgePrev && this.player.staggerTicks <= 0) {
            this.player.actions.trySlide(this.player);
         }

         this.slideEdgePrev = varSlideEdge;
         // (b) the Q tap-vs-hold evaluator (the E-key grammar reused):
         long varQNowMs = (long)(GLFW.glfwGetTime() * 1000.0);
         bf.ui.InputTriggerEvaluator.Trigger varQTrig = this.verbTriggers.evaluate(ACT_DODGE_VERB, varQNowMs);
         if (varQTrig == bf.ui.InputTriggerEvaluator.Trigger.HOLD_FIRED && this.player.staggerTicks <= 0) {
            // Q held 350 ms: the ROLL (own 500 ms executor, i-frames
            // [120,360)); airborne/water/in-slide holds fall through - the
            // roll is a grounded verb by executor gate.
            if (this.player.actions.tryRoll(this.player, var12, var14)) {
               this.buffer.consume(InputBuffer.Action.DODGE);
            }
         } else if (this.buffer.pending(InputBuffer.Action.DODGE) && this.player.staggerTicks <= 0) {
            // R15 (S1): rolls/backsteps route through the action FSM; the
            // legacy Player.dodge remains the dash executor (cost 22,
            // 400 ms, i-frames [100,300)), the machine adds cancel-gate
            // commitment and the neutral-input BACKSTEP.
            // R19 W3 (§4 C1): in water, a DIVE-CAPABLE rig (bathysphere
            // 4pc / rig O2 cell -> CAP_DIVE_3D_SWIM) promotes Q into the
            // 3D WATER LUNGE first; a bare rig keeps the established
            // dash-stroke dodge — Q's behaviour is preserved, never rebound.
            // R2/T3: the promotion now reads the A1 SUBMERGED TIER (>= 1),
            // and an airborne Q taps the AIR-DASH (1 charge).
            boolean varLunge = this.player.inWater()
               && this.state.water.tier >= bf.water.WaterRegion.TIER_1_SUBMERGED
               && this.player.actions.tryWaterLunge(this.player, var12, var14);
            if (varLunge) {
               this.buffer.consume(InputBuffer.Action.DODGE);
               this.state.audio.play(this.world, "water_stroke", this.player.x, this.player.y + 1.1, this.player.z, 1.0F);
               this.renderer.particles.splash(this.world, this.player.x, this.player.y + 1.0, this.player.z, 3);
            } else if (!this.player.onGround && !this.player.flying && !this.player.inWater()) {
               // Q in air: the air-dash (charge-limited)
               if (this.player.actions.tryAirDash(this.player, var12, var14)) {
                  this.buffer.consume(InputBuffer.Action.DODGE);
               }
            } else if (this.player.actions.tryDodge(this.player, var12, var14)) {
               this.buffer.consume(InputBuffer.Action.DODGE);
               // R18 W5: the DASH-STROKE — a water dodge is a bubble burst
               // + stroke cue (the same CombatClock i-frames as the land
               // dash; only the read differs). Bubbles trail the dash line.
               if (this.player.inWater()) {
                  this.state.audio.play(this.world, "water_stroke", this.player.x, this.player.y + 1.1, this.player.z, 0.95F);
                  this.renderer.particles.splash(this.world, this.player.x, this.player.y + 1.0, this.player.z, 2);
               }
            }
         }
      } else {
         this.player.right = false;
         this.player.left = false;
         this.player.back = false;
         this.player.forward = false;
         this.player.sprint = false;
         this.player.sneak = false;
         this.player.jump = false;
      }

      return var2;
   }

   public boolean gameplayActive() {
      return this.grabbed && !this.inv.open && !this.menu.open && !this.state.rewinding && this.player.deathTick < 0;
   }

   public void interact(boolean var1) {
      if (this.state.breakCd > 0) {
         this.state.breakCd--;
      }

      if (this.state.placeCd > 0) {
         this.state.placeCd--;
      }

      if (this.state.latheOpen) {
         this.player.cancelMining();
      } else if (!var1) {
         this.player.cancelMining();
      } else {
         double var6 = this.player.x;
         double var8 = this.player.y + this.player.eyeH();
         double var10 = this.player.z;
         double var12 = Math.cos((double)this.player.pitch);
         double var14 = Math.sin((double)this.player.yaw) * var12;
         double var16 = -Math.sin((double)this.player.pitch);
         double var18 = -Math.cos((double)this.player.yaw) * var12;
         // F3 KEYBIND FIX: the ATTACK/USE held polls read the LIVE resolved
         // codes (defaults mouse left/right) - a saved remap takes effect on
         // the next tick's poll and the rising edges below key off the SAME
         // resolved state, so the old hardcoded button stops firing (no
         // double-bind).
         boolean var20 = this.bindHeld(this.f3Binds[F3_ATTACK]);
         boolean var21 = this.bindHeld(this.f3Binds[F3_USE]);
         boolean var22 = var21 && !this.state.rmbHeld;
         boolean var23 = var20 && !this.state.lmbHeld;
         this.state.lmbHeld = var20;
         this.state.rmbHeld = var21;
         int var24 = this.state.inventory.heldId(this.state.slot);
         ItemStack var25 = this.state.inventory.held(this.state.slot);
         boolean var26 = this.player.isSurvival();
         boolean var27 = this.player.blocking = Keybinds.held(this.window, Keybinds.InputAction.BLOCK) && this.player.canAct();
         if (this.buffer.consume(InputBuffer.Action.BLOCK) && this.player.canAct()) {
            this.player.parryTicks = bf.CombatClock.parryTicks();
            if (var26) {
               this.player.stamina = Math.max(0.0F, this.player.stamina - 5.0F);
            }
         }

         if (var20) {
            if (this.state.lmbHeldTicks < 40) {
               this.state.lmbHeldTicks++;
            }
         } else if (this.state.lmbHeldTicks >= 20) {
            String varR15key = this.meleeFamilyKey(var24);
            if (varR15key != null && this.hit == null) {
               // R15 (S4): the family CHARGED attack through the FSM - the
               // legacy heavyAttack multiplier curve (2.0 + 0.15 x min(4,
               // held-20)) is preserved exactly by PlayerActions. The
               // legacy heavy path stays for tools and block structural
               // impacts (this.hit != null).
               if (this.player.actions.tryStartCharged(this.player, varR15key, this.state.lmbHeldTicks) != null) {
                  this.player.cancelMining();
                  this.buffer.consume(InputBuffer.Action.ATTACK);
                  // R39-D (L2 FIX): same law as the light attack - a charged
                  // accept must drive the FP viewmodel too.
                  this.player.startSwing();
               }

               this.state.lmbHeldTicks = 0;
            } else {
               this.heavyAttack(var6, var8, var10, var14, var16, var18, var24, var25, var26);
               this.state.lmbHeldTicks = 0;
            }
         } else {
            this.state.lmbHeldTicks = 0;
         }

         double[] var28 = new double[1];
         Mob var29 = this.mobs.raycast(var6, var8, var10, var14, var16, var18, 3.4, var28);
         boolean var5 = var20 && var23 || this.buffer.pending(InputBuffer.Action.ATTACK);
         if (var5 && var23 && var24 >= 1000 && this.fireRangedWeapon(var24, var6, var8, var10, var14, var16, var18)) {
            this.buffer.consume(InputBuffer.Action.ATTACK);
            this.player.startSwing();
            this.player.cancelMining();
            this.state.breakCd = 10;
         } else if (var5 && var24 >= 1000 && this.meleeFamilyKey(var24) != null) {
            // R15 (S1/S3/S4): melee-family weapons attack through the
            // data-driven FSM. var5 keeps firing while the 150 ms buffer
            // holds the press, so a press during a startup window is
            // retried every tick until the data allows the chain (or it
            // expires) - responsiveness without cancel abuse.
            String varR15k = this.meleeFamilyKey(var24);
            this.player.cancelMining();
            // R23 W6 (A6 feel probe, BUILD ONLY): input site - an ACCEPTED
            // attack request leaving the input controller through the FSM.
            if (bf.debug.FeelProbe.ENABLED) {
               bf.debug.FeelProbe.noteInput(System.nanoTime(),
                  bf.debug.FeelProbe.slot(varR15k), 0.0F);
            }
            bf.game.AttackDefs.Def varR15d = this.player.actions.tryStartLight(this.player, varR15k, this.player.sprinting(), this.player.back);
            if (varR15d != null) {
               this.buffer.consume(InputBuffer.Action.ATTACK);
               // R39-D (L2 FIX): the FP viewmodel swing + "swing" cue + the
               // attackSwing camera moment all ride player.swing
               // (HandRenderer:899 / Main.onSwing) - the FSM accept never
               // fired them, so a data-driven melee attack showed no
               // first-person animation at all.
               this.player.startSwing();
            }
         } else if (var5 && var29 != null) {
            this.buffer.consume(InputBuffer.Action.ATTACK);
            this.player.startSwing();
            this.player.cancelMining();
            if (this.state.breakCd == 0) {
               boolean var59 = this.player.vy < -0.25 || this.player.sprinting();
               ItemRegistry.Weapon var41 = ItemRegistry.weapon(var24);
               ItemStack var42 = this.state.inventory.held(this.state.slot);
               float var40 = var42 != null ? bf.combat.WeaponInstance.damageMultiplier(var42) : 1.0F;
               float var44 = (
                     var41 != null ? var41.damage : 2.0F + 0.25F * (float)this.player.level + (var24 >= 1000 ? (float)Tools.attackBonus(var24) * 0.5F : 0.0F)
                  )
                  * var40;
               this.applyMeleeHit(
                  var29, var24, var25, var26, var41, var40, var44, var59,
                  var6 + var14 * var28[0], var8 + var16 * var28[0], var10 + var18 * var28[0],
                  1.0F, 1.0F, true, true
               );
            }
         } else if (var20 && !this.player.actions.inOwnedAttackState()) {
            // R39-D (L1 FIX): this branch was written TWICE with the first
            // body EMPTY - the duplicate swallowed the ENTIRE held-LMB lane
            // (startSwing + the codebase's ONLY advanceMining call), so every
            // ordinary click at terrain/blocks produced no swing, no mining,
            // no FP animation. The duplicate is collapsed; the body below is
            // the original, now actually reachable.
            int var4 = 0;
            int var3 = 0;
            int var31 = 0;
            int var32 = 0;
            boolean var33 = false;
            if (this.hit != null) {
               var4 = this.hit.x();
               var3 = this.hit.y();
               var31 = this.hit.z();
               var32 = this.hit.id();
               var33 = true;
            }

            if (var33) {
               this.player.startSwing();
               if (this.state.breakCd == 0 && this.player.advanceMining(var24, var4, var3, var31, var32, true)) {
                  this.renderer.particles.burst(this.world, var4, var3, var31, var32, 26);
                  // R20.2 (2026.12.19-4): a break on a TREE-material block is a
                  // CHOP - the strata.vfx.v2 chop impact fires (chips + slow
                  // leaves via the attack/tail envelope) and the v2 nature chop
                  // cue plays BESIDE the unchanged v1 break cue (coexistence).
                  if (bf.gfx.NatureFx.isTreeBlock(var32)) {
                     bf.gfx.NatureFx.chopImpact(this.world, this.renderer.particles, var4, var3, var31, var32);
                     this.state.audio.play(this.world, "nature_chop_cedar", (double)var4 + 0.5, (double)var3 + 0.5, (double)var31 + 0.5, 1.0F);
                  }
                  this.journal.set(var4, var3, var31, 0);
                  this.quests.mined++;
                  this.state.breakCd = 5;
                  this.state.audio.play(this.world, "break", (double)var4 + 0.5, (double)var3 + 0.5, (double)var31 + 0.5, 1.0F);
                  if (var26) {
                     // R25 (R24 W-D, handoff §10): the eco-harvest drop lane - a
                     // flora prop carrier or a tree-provenance block drops its
                     // flora_drops table row (deterministic per position)
                     // instead of the raw block. An unkeyed prop WARN-LATCHES
                     // (once per key, never silent, never a crash) and keeps
                     // the legacy raw-block drop.
                     bf.game.FloraDrops.Row varFd =
                         bf.game.FloraDrops.rowFor(this.floraKeyAt(var4, var3, var31, var32));
                     boolean varFdSpawned = false;
                     if (varFd != null && !varFd.gated && this.entities != null) {
                        bf.util.Rng varFr = bf.util.Rng.seed2(this.world.seed, var4, var31, var3);
                        for (bf.game.FloraDrops.Drop varFdi : varFd.drops) {
                           int varFid = bf.game.ItemRegistry.get().resolve(varFdi.itemKey);
                           if (varFid <= 0) {
                              continue; // unresolved item keys latch at load; never fabricated
                           }
                           int varFn = varFdi.min + varFr.nextInt(varFdi.max - varFdi.min + 1);
                           if (varFn > 0) {
                              this.entities.spawnItem((double)var4 + 0.5, (double)var3 + 0.4, (double)var31 + 0.5, new ItemStack(varFid, varFn));
                              varFdSpawned = true;
                           }
                        }
                     }
                     if (!varFdSpawned && this.entities != null) {
                        this.entities.spawnItem((double)var4 + 0.5, (double)var3 + 0.4, (double)var31 + 0.5, new ItemStack(var32, 1));
                     }

                     if (var25.maxDurability > 0 && Tools.def(var24) != null && var25.damageItem(1)) {
                        this.state.inventory.clearSlot(this.state.slot);
                        this.state.toast(ItemRegistry.get().name(var24) + " BROKE");
                     }
                  }
               }
            } else {
               this.player.cancelMining();
            }
         } else if (this.buffer.consume(InputBuffer.Action.ATTACK)) {
            this.player.startSwing();
         } else {
            this.player.cancelMining();
         }

         if (var21) {
            int var60 = 0;
            int var57 = 0;
            int var66 = 0;
            boolean var68 = false;
            EggRegistry.Egg var65;
            if (var22 && this.hit != null && (var65 = EggRegistry.eggFor(this.state.inventory.heldId(this.state.slot))) != null) {
               double var70 = (double)(this.hit.x() + this.hit.nx()) + 0.5;
               double var73 = (double)(this.hit.y() + this.hit.ny());
               double var84 = (double)(this.hit.z() + this.hit.nz()) + 0.5;
               switch (var65.kind) {
                  case MOB:
                     Mob var92 = this.mobs.spawnMobById(var65.target, this.world, var70, var73, var84);
                     if (var92 != null) {
                        var92.pyaw = var92.yaw = (float)Math.atan2(this.player.x - var70, -(this.player.z - var84));
                        this.state.toast(var92.kind + " EGG HATCHED");
                     }
                     break;
                  case BOSS:
                     Mob var91 = this.mobs.spawnBossById(var65.target, this.world, var70, var73, var84);
                     if (var91 != null) {
                        var91.pyaw = var91.yaw = (float)Math.atan2(this.player.x - var70, -(this.player.z - var84));
                        this.state.bossRisen = true;
                        this.state.toast(var65.target.toUpperCase() + " EGG HATCHED");
                     }
                     break;
                  case STRUCTURE:
                     TemplateManager var90 = TemplateManager.get();
                     TemplateManager.Template var95 = var90.templateByKey(var65.target);
                     if (var95 == null) {
                        var95 = TemplateManager.fromLandmark(this.world, var65.target);
                     }

                     if (var95 != null) {
                        var90.selected = var95;
                        var90.ghostRot = 0;
                        this.state.toast(var95.key.toUpperCase() + " BLUEPRINT ARMED - R ROTATES, RMB STAMPS, /UNDO");
                     } else {
                        this.state.toast("BLUEPRINT LOAD FAILED: " + var65.target);
                     }
               }

               this.player.startSwing();
               this.state.placeCd = 6;
               return;
            }

            if (var22) {
               TemplateManager var35 = TemplateManager.get();
               if (var35.selected != null && this.player.isCreative() && this.hit != null) {
                  String var72 = var35.stampAt(this.world, this.hit.x() + 1, this.hit.y() + 1, this.hit.z() + 1);
                  this.state.toast(var72);
                  this.player.startSwing();
                  this.state.placeCd = 6;
                  return;
               }
            }

            int var69 = Integer.MIN_VALUE;
            int var71 = 0;
            int var55 = 0;
            boolean var37 = false;
            if (this.hit != null) {
               var60 = this.hit.x() + this.hit.nx();
               var57 = this.hit.y() + this.hit.ny();
               var66 = this.hit.z() + this.hit.nz();
               var68 = true;
               var69 = this.hit.x();
               var71 = this.hit.y();
               var55 = this.hit.z();
               var37 = true;
            }

            if (var37 && this.world.getBlock(var69, var71, var55) == 229 && var22) {
               this.openLootPod(var69, var71, var55);
               this.player.startSwing();
               this.state.placeCd = 6;
            } else if (var22 && this.tryNpcInteract()) {
               // STRATA 1.0 PHASE 5: story NPC dialogue takes the use press
            } else if (var37 && var22 && this.world.getBlock(var69, var71, var55) == 150) {
               this.repairMacroTurbine(var69, var71, var55);
            } else if (var37 && var22 && this.heldIsChisel() && this.canChiselTarget(var69, var71, var55)) {
               this.cyclePlacedShape(var69, var71, var55);
            } else if (var37 && this.world.electrical.isGridBlock(this.world.getBlock(var69, var71, var55))) {
               if (var22
                  && (this.world.getBlock(var69, var71, var55) == 226 || this.world.getBlock(var69, var71, var55) == 119)
                  && this.world.electrical.isCellEnergized(var69, var71, var55)) {
                  RelayLogs.LogEntry var81 = RelayLogs.nextFor(this.state.ledger);
                  if (var81 != null) {
                     RelayLogs.play(var81, this.state.ledger);
                     this.state.toast("RELAY CONSOLE: " + var81.logId() + " ARCHIVED");
                  }

                  this.player.startSwing();
                  this.state.placeCd = 6;
                  return;
               }

               if (var22 && this.world.getBlock(var69, var71, var55) == 228) {
                  boolean var80 = this.world.electrical.breakerTripped;
                  this.world.electrical.resetBreaker();
                  this.state.audio.play(this.world, "breaker_reset", (double)var69 + 0.5, (double)var71 + 1.0, (double)var55 + 0.5, var80 ? 1.2F : 0.5F);
                  this.state.toast(var80 ? "TRANSFORMER BREAKER RESET - GRID RE-SOLVING" : "TRANSFORMER NOMINAL - " + this.world.electrical.telemetry());
                  this.player.startSwing();
                  this.state.placeCd = 6;
               } else if (var22 && this.world.getBlock(var69, var71, var55) == 198) {
                  this.state.latheOpen = true;
                  this.grab(false); // v5.6.1: show the cursor so the lathe panel is actually usable
                  this.state.latheX = var69;
                  this.state.latheY = var71;
                  this.state.latheZ = var55;
                  this.state.latheBefore = null;
                  this.state.latheSurge = false;
                  this.state.toast("ARC CALIBRATION LATHE - " + this.world.electrical.telemetry());
                  this.state.audio.play(this.world, "ui", (double)var69 + 0.5, (double)var71 + 1.0, (double)var55 + 0.5, 0.7F);
                  this.player.startSwing();
                  this.state.placeCd = 6;
               } else if (var22) {
                  this.state.machineOpen = true;
                  this.state.machineX = var69;
                  this.state.machineY = var71;
                  this.state.machineZ = var55;
                  this.grab(false); // v5.6.1: show the cursor so the panel is actually usable
                  this.state.audio.play(this.world, "ui", (double)var69 + 0.5, (double)var71 + 1.0, (double)var55 + 0.5, 0.7F);
                  this.player.startSwing();
                  this.state.placeCd = 6;
               }
            } else if (var21 && var68) {
               if (var22) {
                  this.state.placeCd = 0;
               }

               if (var22 && this.world.ghosts != null && this.world.ghosts.trySnap(var60, var57, var66, var24)) {
                  this.player.startSwing();
                  this.state.placeCd = 6;
                  if (var26) {
                     var25.count--;
                     if (var25.count <= 0) {
                        this.state.inventory.clearSlot(this.state.slot);
                     }
                  }
               } else if (var24 > 0 && ItemRegistry.get().category(var24) == ItemRegistry.Category.CONSUMABLE) {
                  ItemRegistry.Potion var79;
                  if (var22 && (var79 = ItemRegistry.get().def(var24).potion) != null) {
                     this.player.drinkPotion(var79.heal, var79.stamina, var79.potency, var79.durationTicks);
                     this.state
                        .toast(
                           "DRANK "
                              + ItemRegistry.get().name(var24)
                              + "  +"
                              + var79.heal
                              + " HP  +"
                              + var79.stamina
                              + " STA  potency "
                              + Math.round(var79.potency * 100.0F)
                              + "%"
                        );
                     if (var26) {
                        var25.count--;
                        if (var25.count <= 0) {
                           this.state.inventory.clearSlot(this.state.slot);
                        }
                     }

                     this.player.startSwing();
                  }
               } else if (var22 && var24 > 0 && ArmorRegistry.pieceFor(var24) != null) {
                  ArmorRegistry.Piece var78 = ArmorRegistry.pieceFor(var24);
                  if (var78.broken) {
                     this.state.toast("BROKEN EXPORT - THIS PIECE CANNOT BE EQUIPPED (AWAITING ARTIST RE-SHIP)");
                     this.player.startSwing();
                     this.state.placeCd = 6;
                  } else if (this.player.equipment.equip(var24)) {
                     // v5.9.1 PHASE 3: the canonical 4-slot Equipment panel owns
                     // the piece; the legacy flat-defense list stays in sync.
                     if (!this.state.equippedArmor.contains(var24)) {
                        this.state.equippedArmor.add(var24);
                        this.player.armorDefense = this.player.armorDefense + var78.defense;
                     }
                     this.state
                        .toast(
                           "ARMOR EQUIPPED: "
                              + ArmorRegistry.setTag(var78.set)
                              + " "
                              + var78.slot.toUpperCase()
                              + " MK"
                              + var78.mk
                              + " (DEF "
                              + this.player.armorDefense
                              + ")"
                        );
                  } else {
                     this.state.toast("Already wearing that piece (DEF " + this.player.armorDefense + ")");
                  }

                  this.player.startSwing();
               } else if (var22 && var24 > 0 && ItemRegistry.capacitor(var24) != null) {
                  this.player.capacitorId = var24;
                  ItemRegistry.Capacitor var77 = ItemRegistry.capacitor(var24);
                  this.state.toast("CAPACITOR ARMED: " + var77.element + " (30% of damage, 0.5 rig per hit)");
                  this.player.startSwing();
               } else if (var22 && var24 > 0 && ItemRegistry.relic(var24) != null) {
                  String var76 = ItemRegistry.relic(var24);
                  this.player.relicId = var24;
                  this.player.keystoneEquipped = "resonance_keystone".equals(var76);
                  GameState var103 = this.state;

                  var103.toast(switch (var76) {
                     case "wardens_lamp" -> "WARDEN'S LAMP - charged heavy releases a Lumen flash";
                     case "dynamo_core_relic" -> "DYNAMO CORE - parries charge your next 3 hits with Arc";
                     case "abyssal_lens" -> "ABYSSAL LENS - parries deflect projectiles";
                     case "resonance_keystone" -> "RESONANCE KEYSTONE - light attacks alternate Lumen / Thermal";
                     default -> "RELIC EQUIPPED: " + var76;
                  });
                  this.player.startSwing();
               } else if (var24 <= 0 || ItemRegistry.get().category(var24) != ItemRegistry.Category.ARCHIVE) {
                  boolean var75 = var60 != this.state.lastPx || var57 != this.state.lastPy || var66 != this.state.lastPz;
                  if (this.state.placeCd == 0 && (var22 || var75)) {
                     int var86 = this.world.getBlock(var60, var57, var66);
                     int var89 = var24;
                     int var94 = -1;
                     if (var24 == 185 && this.hit != null && this.hit.ny() == 0) {
                        var89 = 232;
                        var94 = Math.abs(this.hit.nx()) > 0 ? 1 : 3;
                     } else if (var24 == 232) {
                        var94 = Math.floorMod((int)Math.round(Math.toDegrees((double)this.player.yaw)) / 90, 4);
                     }

                     if (var89 > 0) {
                        boolean var96 = !Blocks.solid(var89) || !Aabb.block(var60, var57, var66).intersects(this.player.aabb());
                        boolean var97 = this.placeSupportOk(var60, var57, var66, var89);
                        if (Blocks.replaceable(var86) && var86 != var89 && var96 && var97) {
                           // v5.9.1 PHASE 3: tether stakes are capped at 6 placed
                           if (var89 == bf.entity.HazardSystem.TETHER_STAKE_BLOCK && !this.world.hazards.stakePlaced(this.world, var60, var57, var66)) {
                              this.state.toast("TETHER STAKE CAP REACHED (6) - OLDEST STAKE MUST BURN OUT FIRST");
                              this.player.startSwing();
                              this.state.placeCd = 6;
                              return;
                           }

                           this.journal.set(var60, var57, var66, var89);
                           if (this.world != null && this.state.heldShapeForm != 0 && Blocks.solid(var89)) {
                              int var98 = Tools.idOfKey("reshape_chisel");
                              boolean var99 = Blocks.canShape(var89);
                              boolean var45 = !var26 || var98 > 0 && this.state.inventory.hasItem(var98);
                              if (var99 && var45) {
                                 int var100 = ShapeStitcher.resolveCornerWord(
                                    this.world, var60, var57, var66, this.state.heldShapeForm, this.state.heldShapeOrient, this.state.heldHeightSteps * 2
                                 );
                                 this.world.setShape(var60, var57, var66, var100);
                                 if (this.state.heldHeightSteps > 0) {
                                    this.world.setFrac(var60, var57, var66, this.state.heldHeightSteps * 2, false);
                                 }

                                 if (var26 && var98 > 0 && this.state.inventory.damageOne(var98, 1) >= 0) {
                                    this.state.toast("RESHAPE CHISEL SPENT");
                                 }
                              } else {
                                 this.state.formLockWarn = var99
                                    ? "SHAPING NEEDS A RESHAPE CHISEL - PLACED PLAIN CUBE"
                                    : "FORM LOCKED: CUBE ONLY FOR " + Blocks.name(var89).toUpperCase();
                                 this.state.formLockWarnTicks = 160;
                              }
                           }

                           if (this.world != null && var89 == 232 && var94 >= 0) {
                              this.world.setShape(var60, var57, var66, var94 << 6);
                           }

                           if (this.world.ghosts != null) {
                              this.world.ghosts.notePlayerPlaced(var60, var57, var66);
                           }

                           this.quests.placed++;
                           this.postPlaceStrainPreview(var60, var57, var66);
                           this.state.audio.play(this.world, "place", (double)var60 + 0.5, (double)var57 + 0.5, (double)var66 + 0.5, 0.9F);
                           this.player.startSwing();
                           // R28 W6a: the reach-and-press place pose (the
                           // authored item_place clip) rides the same commit.
                           this.player.actions.beginPlace();
                           this.state.placeCd = 6;
                           this.state.lastPx = var60;
                           this.state.lastPy = var57;
                           this.state.lastPz = var66;
                           if (var26) {
                              var25.count--;
                              if (var25.count <= 0) {
                                 this.state.inventory.clearSlot(this.state.slot);
                              }
                           }
                        }
                     }
                  }
               } else if (var22) {
                  boolean var74 = false;
                  if (this.hit != null) {
                     int var85 = this.hit.x() + this.hit.nx();
                     int var88 = this.hit.y() + this.hit.ny();
                     int var93 = this.hit.z() + this.hit.nz();
                     int var43 = this.world.getBlock(var85, var88, var93);
                     boolean var82 = !Aabb.block(var85, var88, var93).intersects(this.player.aabb());
                     if (Blocks.replaceable(var43) && var43 != var24 && var82) {
                        this.journal.set(var85, var88, var93, 147);
                        if (this.world.ghosts != null) {
                           this.world.ghosts.notePlayerPlaced(var85, var88, var93);
                        }

                        this.quests.placed++;
                        this.player.startSwing();
                        if (var26) {
                           var25.count--;
                           if (var25.count <= 0) {
                              this.state.inventory.clearSlot(this.state.slot);
                           }
                        }

                        this.state.toast("ARCHIVED TABLET SET INTO THE STRATA");
                        var74 = true;
                     }
                  }

                  if (!var74) {
                     String var83 = this.state.lastTabletLore != null
                        ? this.state.lastTabletLore
                        : "...THE LATTICE WENT QUIET. THE STRATA KEPT HUMMING. REBUILD UPWARD.";
                     this.state.toast("ARCHIVE TABLET: '" + var83 + "'");
                  }
               }
            } else {
               this.state.lastPx = Integer.MIN_VALUE;
            }
         } else {
            this.state.lastPx = Integer.MIN_VALUE;
         }

         if (this.journal.tick % 10L == 0L) {
            int var61 = (int)Math.floor(this.player.x);
            int var58 = (int)Math.floor(this.player.z);
            this.quests.explore(WorldGen.name(this.world.gen.biomeAt(var61, var58)), this.player.y);
            this.quests.tick();
            if (this.quests.bossStageActive()) {
               if (!this.state.bossRisen) {
                  this.state.bossRisen = true;
                  Mob var63 = this.mobs.spawnBoss(this.world, this.player);
                  this.state.toast("THE BRAMBLE SENTINEL RISES. FELL IT.");
                  System.out.printf("[boss] Bramble Sentinel spawned at %.1f,%.1f,%.1f%n", var63.x, var63.y, var63.z);
               } else if (this.mobs.boss() == null) {
                  this.state.bossRisen = false;
               }
            }
         }
      }
   }

   // -----------------------------------------------------------------
   // R15 STRATA COMBAT ENGINEERING: data-driven attack integration (S1/S3/S4)

   /** exactly-once bookkeeping: actionId:mobIdentity keys spent per attack instance */
   private final java.util.HashSet<String> r15Applied = new java.util.HashSet<>();
   private long r15AppliedActionId = -1L;
   /** WO2 (SEAM-W): one loud latch per (weapon key, rig) for the measured
    * capsule; the values feed the evidence report. */
   private static final java.util.HashSet<String> r15RigLatch = new java.util.HashSet<>();
   private final double[] r15CapsuleScratch = new double[2];

   /** the weapons.json key of a held MELEE-FAMILY weapon, or null.
    * Ranged weapons (projectile primaries), tools and non-weapons return
    * null and keep their exact legacy paths. */
   private String meleeFamilyKey(int var0) {
      if (!bf.game.AttackDefs.loaded()) {
         return null;
      } else {
         String var1 = ItemRegistry.get().key(var0);
         return var1 != null && bf.game.AttackDefs.familyOf(var1) != null ? var1 : null;
      }
   }

   /** WO2 (SEAM-W): measure the EXPORTED held-rig geometry (the document
    * the TP body actually draws) and validate the def's authored sweep
    * against it. Runs once per active-window open; the loud one-per-pair
    * latch prints the measured blade forward/lateral extents vs the
    * authored family reach (blade + arm arc + lunge compose the attack
    * reach). NEVER a code-side reach constant - see contracts/SEAM-W. */
   private void measureHeldRigCapsule(bf.game.AttackDefs.Def var0, String var1) {
      int var2 = this.state.inventory.heldId(this.state.slot);
      String var3 = ItemRegistry.get().key(var2);
      String var4 = var3 != null
         ? bf.item.WeaponLoadout.headModelFor(ItemRegistry.get().resolve(var3), 1) : null;
      if (var4 == null) {
         var4 = bf.item.WeaponLoadout.familyWeaponModel(var3, 1);
      }
      if (var4 != null
         && this.renderer.designBridge != null
         && this.renderer.designBridge.bladeExtentInto(var4, this.r15CapsuleScratch)
         && r15RigLatch.add(var1 + ":" + var4)) {
         System.out.println("[wo2/seam-w] " + var1 + " sweep capsule from exported rig '" + var4
            + "': blade fwd " + String.format(java.util.Locale.ROOT, "%.2f", this.r15CapsuleScratch[0])
            + " m, lateral " + String.format(java.util.Locale.ROOT, "%.2f", this.r15CapsuleScratch[1])
            + " m; authored family reach " + String.format(java.util.Locale.ROOT, "%.2f", var0.reach)
            + " m (attack reach = blade + arm arc + lunge) - recorded");
      }
   }

   /** bind the FSM consumer once (constructor). The swing visual + audio
    * fire when the ACTIVE window opens; the sweep runs every active tick. */
   private void bindR15Actions() {
      this.player.actions.bindConsumer(new bf.entity.PlayerActions.ActiveSample() {
         @Override
         public void onActiveStart(bf.game.AttackDefs.Def var0, String var1, double var2) {
            if (var0.swingCue != null) {
               InputController.this.state.audio.play(InputController.this.world, var0.swingCue, InputController.this.player.x, InputController.this.player.y + 1.4, InputController.this.player.z, 0.9F);
            }

            // WO2 (SEAM-W): when the def demands it, measure the exported
            // held-rig geometry and VALIDATE the authored sweep against it
            // - once per (weapon, rig), loud, never silent (the sweep capsule
            // is derived from the document the player sees; the code carries
            // no reach constant).
            if (var0.sweepFromHeldRig) {
               InputController.this.measureHeldRigCapsule(var0, var1);
            }

            long var4 = InputController.this.player.actions.actionId();
            if (var4 != InputController.this.r15AppliedActionId) {
               InputController.this.r15Applied.clear();
               InputController.this.r15AppliedActionId = var4;
            }
         }

         @Override
         public void onActiveTick(bf.game.AttackDefs.Def var0, String var1, double var2, double var3, double var5) {
            InputController.this.r15Sweep(var0, var1, var2);
         }
      });
   }

   /** R15 (S3): the data-driven active-window sweep. The authoritative
    * shape (dims scaled by weapon.reach / referenceReach) is tested
    * against every nearby mob's AABB at the live sample - the union of
    * all active-tick samples is the swept trajectory (never one-frame
    * point collision). Exactly-once per attack instance per mob; the
    * HIT ITSELF resolves through the same canonical applyMeleeHit as the
    * legacy raycast, so crits, weakpoints, sub-part routing, element
    * riders, riposte, XP and durability behave identically. */
   private void r15Sweep(bf.game.AttackDefs.Def var0, String var1, double var2) {
      ItemRegistry.Weapon var3 = ItemRegistry.weapon(ItemRegistry.get().resolve(var1));
      ItemStack var4 = this.state.inventory.held(this.state.slot);
      int var5 = this.state.inventory.heldId(this.state.slot);
      boolean var6 = this.player.isSurvival();
      double var7 = bf.game.AttackDefs.reachScale(var0, var1);
      java.util.Map<String, Double> var9 = new java.util.HashMap<>();

      for (java.util.Map.Entry<String, Double> var10 : var0.dims.entrySet()) {
         var9.put(var10.getKey(), var10.getValue() * var7);
      }

      double var11 = this.player.x;
      double var13 = this.player.y + this.player.eyeH() - 1.0;
      double var15 = this.player.z;
      float var17 = this.player.yaw;
      double var19 = var0.reach * var7;
      boolean var21 = this.player.vy < -0.25 || this.player.sprinting();
      double var22 = (var3 != null ? (double)var3.damage : 2.0) * ((double)var0.damageScale + var2)
         * (var0.requiredState.equals("CHARGED_ATTACK") && var21 ? 1.35 : 1.0);
      long var24 = this.player.actions.actionId();

      for (Mob var26 : this.mobs.mobsInRadius(var11, var13, var15, var19 + 2.5)) {
         if (var26.dead) {
            continue;
         }

         String var27 = var24 + ":" + System.identityHashCode(var26);
         if (this.r15Applied.contains(var27)) {
            continue;
         }

         if (!bf.entity.DangerVolume.shapeHitsAabb(var0.shape, var9, var11, var13, var15, var17, var26.aabb())) {
            continue;
         }

         this.r15Applied.add(var27);
         float var28 = var4 != null ? bf.combat.WeaponInstance.damageMultiplier(var4) : 1.0F;
         this.applyMeleeHit(var26, var5, var4, var6, var3, var28, (float)var22, var21, var26.x, var26.y + 1.1, var26.z, 1.0F, var0.poiseScale, false, false, true);
      }

      // the MAUL charged area splash: secondary CIRCLE on the ground ahead
      if (var0.areaShape != null && var0.areaDamageScale > 0.0F) {
         double var29 = Math.sin(Math.toRadians(var17));
         double var31 = -Math.cos(Math.toRadians(var17));
         double var33 = var11 + var29 * (var19 * 0.55);
         double var35 = this.player.y;
         double var37 = var15 + var31 * (var19 * 0.55);
         java.util.Map<String, Double> var39 = new java.util.HashMap<>();

         for (java.util.Map.Entry<String, Double> var40 : var0.areaDims.entrySet()) {
            var39.put(var40.getKey(), var40.getValue() * var7);
         }

         for (Mob var41 : this.mobs.mobsInRadius(var33, var35 + 1.0, var37, var19 + 2.5)) {
            if (var41.dead) {
               continue;
            }

            String var42 = var24 + ":a:" + System.identityHashCode(var41);
            if (this.r15Applied.contains(var42)) {
               continue;
            }

            // direct body hit already applied at full damage - the splash
            // never double-dips a target the primary hit connected with
            if (this.r15Applied.contains(var24 + ":" + System.identityHashCode(var41))) {
               continue;
            }

            if (!bf.entity.DangerVolume.shapeHitsAabb(var0.areaShape, var39, var33, var35, var37, var17, var41.aabb())) {
               continue;
            }

            this.r15Applied.add(var42);
            float var43 = var4 != null ? bf.combat.WeaponInstance.damageMultiplier(var4) : 1.0F;
            double var44 = (var3 != null ? (double)var3.damage : 2.0) * ((double)var0.damageScale + var2) * (double)var0.areaDamageScale;
            this.applyMeleeHit(var41, var5, var4, var6, var3, var43, (float)var44, var21, var41.x, var41.y + 1.1, var41.z, 1.0F, var0.poiseScale * 0.5F, false, false, true);
         }
      }

   }

   /** R15 (S3): the canonical melee hit resolution - extracted VERBATIM
    * from the legacy click path (v5.9.1 -> R14B) so the data-driven sweep
    * and the legacy raycast produce identical hits. Everything downstream
    * of the damage number is here: crits, KilnWarden raycast weakpoints,
    * sub-part routing, element riders, riposte, XP, quest kills,
    * durability, hitstop, particles, audio. */
   private void applyMeleeHit(Mob var29, int var24, ItemStack var25, boolean var26,
                              ItemRegistry.Weapon var41, float var40, float var44, boolean var59,
                              double var6, double var8, double var10, float var47comboMult, float var47poiseMult,
                              boolean updateComboCounter, boolean spendStaminaAndDurability) {
      applyMeleeHit(var29, var24, var25, var26, var41, var40, var44, var59,
         var6, var8, var10, var47comboMult, var47poiseMult,
         updateComboCounter, spendStaminaAndDurability, false);
   }

   /** KING TIDE §1.1 (R26): secondaryHit = a multi-target sweep's non-primary
    *  victim. The primary owns the hit-stop; a secondary NEVER extends it. */
   private void applyMeleeHit(Mob var29, int var24, ItemStack var25, boolean var26,
                              ItemRegistry.Weapon var41, float var40, float var44, boolean var59,
                              double var6, double var8, double var10, float var47comboMult, float var47poiseMult,
                              boolean updateComboCounter, boolean spendStaminaAndDurability, boolean secondaryHit) {
      boolean var56 = var29.staggered();
      boolean var2 = false;
      if (updateComboCounter) {
         this.state.comboHits = this.state.comboTicks > 0 ? this.state.comboHits + 1 : 1;
         this.state.comboTicks = 24;
         var2 = this.state.comboHits >= 3;
         if (var2) {
            this.state.comboHits = 0;
         }
      }

      String var46 = null;
      float var47 = 1.0F;
      double var34;
      double var36;
      KilnWarden var38;
      float var39;
      double var64;
      if (var29 instanceof KilnWarden
         && (
               var39 = (var38 = (KilnWarden)var29)
                  .weakpointMultiplier(
                     this.renderer.designBridge, var36 = var6, var34 = var8, var64 = var10
                  )
            )
            > 1.0F) {
         var47 = var39;
         var46 = "WEAKPOINT STRUCK";
      }

      float var48 = Crit.critRate(var41, var25);
      float var49 = Crit.critDmg(var41, var25);
      if (var59) {
         var48 = Math.max(var48, 1.0F);
      }

      if (var56) {
         var48 = 1.0F;
      }

      if (var47 > 1.0F) {
         var48 += 0.35F;
      }

      Crit.Result var50 = Crit.roll(var48, var49, var59 ? 0.75F : 0.0F, this.state.rng);
      var34 = (double)(var44 * var50.multiplier) * (var56 ? 3.0 : 1.0) * (var2 ? 1.2 : (double)var47comboMult) * (double)var47;
      float var62 = var41 != null ? var41.poiseDamage * var47poiseMult : (float)var34 * 1.2F;
      // KING TIDE §1.6 (R26): +6% poise damage per micro-refinement rank
      // (the R25/W-C axis-2 law, applied on the live hit path).
      var62 *= bf.combat.KingTide.poiseRefinementMultiplier(
          bf.combat.WeaponInstance.refineRankOf(var25));
      if (var47 > 1.0F) {
         var62 *= var47;
      }

      this.state.damageNumbers.add(var29.x, var29.y + 1.1, var29.z, (float)var34, var50.crit());
      // STRATA 1.0 PHASE 6: sub-part routing - a hit that lands on a
      // live vine plate / coolant pipe / dorsal capacitor damages the
      // part, and only its keepThrough fraction reaches the body.
      double var34body = var34;
      boolean varRtWeakpoint = false;
      boolean varRtPartDown = false;
      if (var29 instanceof bf.entity.BoxmodelMob varBm && varBm.subparts != null) {
         bf.entity.BossSubPart.Route varRt = bf.entity.BossSubPart.route(
            this.renderer.designBridge,
            varBm,
            var6,
            var8,
            var10,
            (float)var34
         );
         if (varRt.partHit) {
            var34body = varRt.bodyDamage;
            if (varRt.partDown) {
               this.state.toast("SUB-PART SHATTERED (" + bf.entity.BossSubPart.liveCount(varBm) + " LEFT) - THE GIANT STAGGERS");
            } else if (varRt.weakpoint) {
               var46 = "WEAKPOINT STRUCK";
            }
         }
      }

      var29.hurt(var34body, this.player.x, this.player.z, (double)var62);
      // R2/T1 (A3 connect): the light/heavy connect moments - a crit, a
      // full-combo finisher or a forced-crit (charged) hit lands the HEAVY
      // camera moment (trauma 0.34, 62 ms hit-stop), every ordinary connect
      // lands LIGHT (trauma 0.18, 34 ms). Deterministic in the damage values
      // themselves, so the battery pins it exactly.
      // KING TIDE §1.2 (R26): the finisher connect (3rd chain hit var2 /
      // charged-falling var59) now lands the FINISHER tier - trauma 0.55,
      // 105 ms authored hold (KingTide camera law).
      if (this.state != null) {
         if (var2 || var59) {
            this.state.camera.finisher();
         } else if (var50.crit()) {
            this.state.camera.heavyHit();
         } else {
            this.state.camera.lightHit();
         }
      }
      // R15 (S6): the reaction system classifies and escalates the hit
      // (knockdown lift, wall impact, poise-break trauma, surface audio)
      bf.entity.HitReactions.react(this.world, this.state, var29, (float)var34body, (float)var62, this.player.x, this.player.z,
         varRtWeakpoint, varRtPartDown, false, var56);
      this.state.audio.play(this.world, var50.over() ? "overcrit" : (var50.crit() ? "crit" : "hit"), var29.x, var29.y + 1.0, var29.z, 1.0F);
      Combat.Element var52 = this.resolveElement();
      if (var52 != null && var26) {
         this.player.rig = Math.max(0.0F, this.player.rig - 0.5F);
         double var53arcMul = 1.0;
         if (var52 == Combat.Element.ARC && var29 instanceof bf.entity.BoxmodelMob varBm2) {
            // Ophir's live dorsal capacitors each halve incoming Arc
            var53arcMul = bf.entity.BossSubPart.arcDamageMultiplier(varBm2);
         }

         double var53 = Combat.applyElementalHit(
            this.world, this.mobs, var29, var52, var34 * 0.3 * var53arcMul, (double)var62 * 0.3, (long)GLFW.glfwGetTime() * 20L
         );
         if (var53 > 0.0) {
            this.state.damageNumbers.add(var29.x, var29.y + 1.4, var29.z, (float)var53, true);
         }
      }

      if (var46 != null) {
         this.state.toast(var46 + "  2.5x DAMAGE");
      }

      if (spendStaminaAndDurability && var26) {
         this.player.onMeleeSwing(var41 != null ? var41.staminaCost : 9.0F);
         if (var25.maxDurability > 0 && var25.damageItem(1)) {
            this.state.inventory.clearSlot(this.state.slot);
            this.state.toast(ItemRegistry.get().name(var24) + " BROKE");
         }
      }

      this.renderer
         .particles
         .burst(this.world, (int)Math.floor(var29.x), (int)Math.floor(var29.y + 1.0), (int)Math.floor(var29.z), var24, var50.crit() ? 16 : 8);
      // R27 (KING TIDE §1.3 - the linger beat): directional chips away from
      // the SWING direction (attacker eye -> impact point), so the linger
      // encodes direction + material (the spec's ruling: encode or cut).
      // Heavy-class connects (maul/finisher/crit poise) bounce off the floor
      // - the >=600 ms readable heavy read.
      {
         double r27ix = var6 - this.player.x;
         double r27iy = var8 - (this.player.y + this.player.eyeH());
         double r27iz = var10 - this.player.z;
         double r27il = Math.sqrt(r27ix * r27ix + r27iy * r27iy + r27iz * r27iz) + 1.0E-9;
         boolean r27heavy = (var41 != null && var41.poiseDamage >= 14.0F) || var2 || var50.crit();
         this.renderer.particles.chips(this.world, var6, var8, var10, var24,
            r27ix / r27il, r27iy / r27il, r27iz / r27il,
            var50.crit() ? 14 : 9, r27heavy);
      }
      int var101 = this.state.breakCd = var50.crit() ? 5 : 8;
      if (var56 || var29.staggered()) {
         // staggered/over-crit hits keep the hitstop as-is (legacy)
      } else if (var50.over()) {
         // over-crit keeps its own drama, no extra hitstop (legacy)
      } else if (secondaryHit) {
         // KING TIDE §1.1 (R26): a multi-target sweep's SECONDARY victim
         // NEVER extends the primary's hold - the global presentation clock
         // keeps the primary's freeze; the 0.6x per-victim law is pinned in
         // KingTide.secondaryHitstopTicks for the per-entity clock lane.
      } else {
         // KING TIDE §1.1 (R26): authored x weapon-weight x tier, clamped
         // 25..130 ms, tick-converted ONCE. Ordinary connect = LIGHT 40 ms;
         // crit = HEAVY 85 ms; the finisher (var2 3rd-chain / var59 charged)
         // = FINISHER 105 ms. Weapon weight: cleaver FAST .85, pike STANDARD
         // 1.00, maul HEAVY 1.15 (KingTide.weightOfHeld).
         bf.combat.KingTide.WeaponWeight varKtw = bf.combat.KingTide.weightOfHeld(var25);
         float varKtauthored =
             (var2 || var59) ? bf.combat.KingTide.HITSTOP_FINISHER_MS
             : var50.crit() ? bf.combat.KingTide.HITSTOP_HEAVY_MS
             : bf.combat.KingTide.HITSTOP_LIGHT_MS;
         this.state.hitstopTicks = Math.max(this.state.hitstopTicks,
             bf.combat.KingTide.effectiveHitstopTicks(varKtauthored, varKtw));
      }

      if (var56) {
         if (!var29.boss && !var29.dead) {
            var29.health = 0.0F;
            var29.dead = true;
            var29.alive = false;
         }

         this.state.toast("RIPOSTE!");
      } else if (var50.over()) {
         this.state.toast("ARC-SURGE OVER-CRIT!");
      } else if (var50.crit()) {
         this.state.toast("CRITICAL!");
      }

      if (var29.dead) {
         this.player.grantXp(var29.xpReward);
         this.quests.kills++;
         if (var29.kind == Mob.Kind.HUSK_KING) {
            this.quests.bossSlain++;
            this.state.bossRisen = false;
            this.state.victoryUntil = GLFW.glfwGetTime() + 6.0;
            if (this.entities != null) {
               this.entities.spawnItem(var29.x, var29.y + 1.4, var29.z, new ItemStack(ItemRegistry.get().resolve("strata_core"), 1));
            }

            this.state.toast("THE BRAMBLE SENTINEL FALLS  +" + var29.xpReward + " XP");
         } else {
            this.renderer.particles.burst(this.world, (int)Math.floor(var29.x), (int)Math.floor(var29.y + 1.0), (int)Math.floor(var29.z), var24, 22);
            this.state.toast(var29.kind + " slain  +" + var29.xpReward + " XP");
         }
      }
   }

   private void heavyAttack(double var1, double var3, double var5, double var7, double var9, double var11, int var13, ItemStack var14, boolean var15) {
      if (this.state.breakCd <= 0) {
         this.player.startSwing();
         this.player.cancelMining();
         double[] var18 = new double[1];
         Mob var19 = this.mobs.raycast(var1, var3, var5, var7, var9, var11, 3.4, var18);
         ItemRegistry.Weapon var20 = ItemRegistry.weapon(var13);
         float var21 = var20 != null ? var20.damage : 2.0F + 0.25F * (float)this.player.level;
         float var22 = 2.0F + 0.15F * (float)Math.min(4, this.state.lmbHeldTicks - 20);
         double var23 = (double)(var21 * var22) * (!(this.player.vy < -0.25) && !this.player.sprinting() ? 1.0 : 1.35);
         float var25 = (var20 != null ? var20.poiseDamage : (float)(var23 * 1.2)) * 3.0F;
         Combat.Element var26 = this.resolveElement();
         if (var19 != null) {
            this.state.damageNumbers.add(var19.x, var19.y + 1.1, var19.z, (float)var23, true);
            var19.hurt(var23, this.player.x, this.player.z, (double)var25);
            if (var26 != null && var15) {
               this.player.rig = Math.max(0.0F, this.player.rig - 0.5F);
               double var16 = Combat.applyElementalHit(this.world, this.mobs, var19, var26, var23 * 0.3, (double)var25 * 0.3, 0L);
               if (var16 > 0.0) {
                  this.state.damageNumbers.add(var19.x, var19.y + 1.4, var19.z, (float)var16, true);
               }
            }

            this.renderer.particles.burst(this.world, (int)Math.floor(var19.x), (int)Math.floor(var19.y + 1.0), (int)Math.floor(var19.z), var13, 24);
            this.state.hitstopTicks = 3;
            this.state.breakCd = 9;
            this.state.audio.play(this.world, "slam", var19.x, var19.y + 1.0, var19.z, 1.3F);
            this.state.audio.play(this.world, "swing_heavy", this.player.x, this.player.y + 1.4, this.player.z, 0.9F);
            if (var15) {
               this.player.onMeleeSwing(var20 != null ? var20.staminaCost * 2.0F : 25.0F);
            }

            this.state.toast("HEAVY STRIKE");
         } else if (this.hit != null) {
            int var27 = this.hit.x();
            int var28 = this.hit.y();
            int var29 = this.hit.z();
            boolean var30 = var20 != null && "breaker_maul".equals(ItemRegistry.get().key(var13));
            float var31 = this.world.structural.stressAt(var27, var28, var29);
            if (var30 && var31 >= 0.75F) {
               this.world.structural.enqueue(var27, var28, var29);
               this.state.toast("THE STRUCTURE SHUDDERS UNDER THE MAUL");
            }

            this.renderer.particles.burst(this.world, var27, var28, var29, this.hit.id(), 14);
            this.state.hitstopTicks = 2;
            this.state.breakCd = 9;
            if (var15) {
               this.player.onMeleeSwing(var20 != null ? var20.staminaCost * 2.0F : 25.0F);
            }
         }

         if (var15 && var14.maxDurability > 0 && var14.damageItem(2)) {
            this.state.inventory.clearSlot(this.state.slot);
            this.state.toast(ItemRegistry.get().name(var13) + " BROKE");
         }

         if ("wardens_lamp".equals(ItemRegistry.relic(this.player.relicId))) {
            double var33 = var1;
            double var34 = var5;

            for (Mob var32 : this.mobs.mobsInRadius(var1, var3, var5, 4.0)) {
               if (!var32.dead && var32.gloomTagged) {
                  var32.armor = 0.0F;
                  var32.armorStripped = true;
                  var32.hurt(4.0, var33, var34, 0.0);
               }
            }

            this.state.hitstopTicks = Math.max(this.state.hitstopTicks, 3);
            this.state.toast("WARDEN'S LAMP FLASHES - THE GLOOM PEELS OFF");
         }
      }
   }

   private Combat.Element resolveElement() {
      if (this.player.relicArcCharges > 0) {
         this.player.relicArcCharges--;
         return Combat.Element.ARC;
      } else if (this.player.keystoneEquipped) {
         this.player.keystoneAlt = !this.player.keystoneAlt;
         return this.player.keystoneAlt ? Combat.Element.LUMEN : Combat.Element.THERMAL;
      } else {
         ItemRegistry.Capacitor var1;
         return this.player.capacitorId > 0 && (var1 = ItemRegistry.capacitor(this.player.capacitorId)) != null ? var1.element : null;
      }
   }

   /** STRATA 1.0 PHASE 5: nearest story NPC within arm's reach takes the use
    * press and plays its next dialogue line. */
   private boolean tryNpcInteract() {
      bf.entity.NpcManager var1 = bf.entity.NpcManager.ACTIVE;
      if (var1 == null) {
         return false;
      } else {
         bf.entity.NpcEntity var2 = var1.nearest(this.player, 3.0);
         if (var2 == null) {
            return false;
         } else {
            double var3 = this.player.x - var2.x;
            double var5 = this.player.z - var2.z;
            if (var3 * var3 + var5 * var5 > 9.0) {
               return false;
            } else {
               var1.interact(var2, this.player, this.state);
               this.player.startSwing();
               this.state.placeCd = 6;
               return true;
            }
         }
      }
   }

   /** R25 (R24 W-D, §10): the resolved flora model key at a block position -
    *  the 6-bit shape band for flora_prop carriers (the same resolver
    *  Main.aimedModelName uses), else the tree structure provenance key.
    *  Null when the block is neither (the table is never asked). */
   private String floraKeyAt(int var1, int var2, int var3, int var4) {
      try {
         if (var4 == bf.game.Blocks.FLORA_PROP) {
            int var5 = this.world.shapeAt(var1, var2, var3) >> 6 & 63;
            if (var5 >= 0 && var5 < bf.gfx.DesignBridge.FLORA_PROP_MODELS.length) {
               return bf.gfx.DesignBridge.FLORA_PROP_MODELS[var5];
            }
            return bf.gfx.DesignBridge.floraMeshKeyForVariant(var5);
         }
         if (this.world.gen != null && this.world.gen.regionFlora != null) {
            String var6 = this.world.gen.regionFlora.provenanceAt(var1, var2, var3);
            if (var6 != null && var6.startsWith("tree_")) {
               return var6;
            }
         }
      } catch (Throwable ignore) {
      }
      return null;
   }

   private void repairMacroTurbine(int var1, int var2, int var3) {
      for (int var4 = 0; var4 < this.world.macroTurbines.size(); var4++) {
         int[] var5 = this.world.macroTurbines.get(var4);
         if (var5[0] == var1 && var5[1] == var2 && var5[2] == var3) {
            String var6 = "poi.turbine." + var4;
            if (!this.state.ledger.getBool(var6)) {
               this.state.ledger.setBool(var6, true);
               int var7 = this.state.ledger.increment("poi.turbines_repaired");
               this.state.toast("SLUICE TURBINE REPAIRED (" + var7 + "/3) - HYDRO GRID LIVE");
               this.state.audio.play(this.world, "breaker_reset", (double)var1 + 0.5, (double)var2 + 1.0, (double)var3 + 0.5, 1.0F);
            } else {
               this.state.toast("TURBINE ALREADY REPAIRED");
            }

            this.player.startSwing();
            this.state.placeCd = 6;
            return;
         }
      }
   }

   private void openLootPod(int var1, int var2, int var3) {
      String var4 = "poi.loot." + World.pack(var1, var2, var3);
      if (this.state.ledger.getBool(var4)) {
         this.state.toast("POD ALREADY SCAVENGED");
      } else {
         this.state.ledger.setBool(var4, true);
         bf.world.DropPodBlockEntity var5 = bf.world.DropPodBlockEntity.at(this.world.seed, var1, var2, var3);
         var5.opened = true;
         bf.world.DropPodBlockEntity.PodDef var6 = var5.def();
         if (this.entities != null) {
            for (String[] var7 : var6.drops) {
               int var8 = bf.game.ItemRegistry.get().resolve(var7[0]);
               if (var8 > 0) {
                  this.entities
                     .spawnDrop((double)var1 + 0.5, (double)var2 + 1.0, (double)var3 + 0.5, var8, Integer.parseInt(var7[1]));
               }
            }
         }

         if (var6.rigBattery > 0.0F) {
            this.player.rig = Math.min(this.player.rigMax, this.player.rig + var6.rigBattery);
            this.state.toast("RIG CELL RECOVERED - BATTERY +" + (int)var6.rigBattery + "%");
         }

         this.renderer.particles.burst(this.world, var1, var2, var3, 229, 24);
         this.state.audio.play(this.world, "collapse", (double)var1 + 0.5, (double)var2 + 0.5, (double)var3 + 0.5, 0.7F);
         this.state.toast(var6.name + " (P" + var5.podId + ") OPENED - SUPPLIES SECURED");
      }
   }

   private void postPlaceStrainPreview(int var1, int var2, int var3) {
      if (this.world.structural != null) {
         this.world.structural.forceValidate(var1, var2, var3);
         float var4 = 0.0F;

         for (int var5 = -1; var5 <= 1; var5++) {
            for (int var6 = -1; var6 <= 1; var6++) {
               for (int var7 = -1; var7 <= 1; var7++) {
                  var4 = Math.max(var4, this.world.structural.stressAt(var1 + var5, var2 + var6, var3 + var7));
               }
            }
         }

         if (var4 > 0.75F) {
            this.state.toast("VISOR WARNING: HIGH STRUCTURAL STRAIN (" + String.format("%.0f", var4 * 100.0F) + "%) - EXPECT CREAKS");
         }
      }
   }

   private boolean placeSupportOk(int var1, int var2, int var3, int var4) {
      if (var4 > 0 && !Blocks.solid(var4)) {
         String var5 = BlockRegistry.get().def(var4).support();
         int var6 = this.world.getBlock(var1, var2 - 1, var3);
         switch (var5) {
            case "ground":
               return Blocks.solid(var6) && var6 != 10;
            case "water":
               return var6 == 9 || this.world.getBlock(var1, var2, var3) == 9;
            case "waterSurface":
               return var6 == 9 && this.world.getBlock(var1, var2 + 1, var3) == 0;
            default:
               return true;
         }
      } else {
         return true;
      }
   }

   public void screenshot() {
      int[] var1 = new int[1];
      int[] var2 = new int[1];
      GLFW.glfwGetFramebufferSize(this.window, var1, var2);
      int var3 = Math.max(1, var1[0]);
      int var4 = Math.max(1, var2[0]);
      ByteBuffer var5 = ByteBuffer.allocateDirect(var3 * var4 * 4).order(ByteOrder.nativeOrder());
      GL11.glReadPixels(0, 0, var3, var4, 6408, 5121, var5);
      BufferedImage var6 = new BufferedImage(var3, var4, 1);

      for (int var7 = 0; var7 < var4; var7++) {
         for (int var8 = 0; var8 < var3; var8++) {
            int var9 = ((var4 - 1 - var7) * var3 + var8) * 4;
            int var10 = var5.get(var9) & 255;
            int var11 = var5.get(var9 + 1) & 255;
            int var12 = var5.get(var9 + 2) & 255;
            var6.setRGB(var8, var7, var10 << 16 | var11 << 8 | var12);
         }
      }

      try {
         File var14 = new File("screenshots");
         if (!var14.exists()) {
            var14.mkdirs();
         }

         File var15 = new File(var14, "strata_" + System.currentTimeMillis() + ".png");
         ImageIO.write(var6, "png", var15);
         if ("1".equals(System.getenv("BF_DUMP_SCENE"))) {
            this.renderer.dumpScene(var15.getAbsolutePath().replace(".png", "_scene.png"));
         }

         this.state.toast("Screenshot: " + var15.getName());
      } catch (Exception var13) {
         this.state.toast("Screenshot failed: " + var13.getMessage());
      }
   }

   public void setTeleportArg(String var1) {
      this.tpArg = var1;
   }

   private boolean heldIsChisel() {
      Tools.Def var1 = Tools.def(this.state.inventory.heldId(this.state.slot));
      return var1 != null && var1.kind == Tools.Kind.CHISEL;
   }

   private boolean canChiselTarget(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      return var4 > 0 && Blocks.solid(var4) && Blocks.canShape(var4) && !this.world.electrical.isGridBlock(var4);
   }

   private void cyclePlacedShape(int var1, int var2, int var3) {
      int var4 = this.world.shapeAt(var1, var2, var3);
      int var5 = var4 & 63;
      int var6 = var4 >> 6 & 63;
      int var7 = (var5 + 1) % 13;
      this.world.setShape(var1, var2, var3, var7 | var6 << 6);
      String[] var8 = new String[]{
         "FULL CUBE", "HALF SLAB", "QUARTER PLATE", "STAIR", "SLOPE 45", "SLOPE CORNER", "CHAMFER", "COLUMN", "GIRDER", "CORBEL ARCH", "CHANNEL", "TRIM EDGE"
      };
      this.state.toast("RESHAPED -> " + (var7 == 0 ? "FULL CUBE" : var8[var7 - 1]));
      boolean var9 = this.player.isSurvival();
      int var10 = Tools.idOfKey("reshape_chisel");
      if (var9 && var10 > 0 && this.state.inventory.damageOne(var10, 1) >= 0) {
         this.state.toast("RESHAPE CHISEL SPENT");
      }

      this.state.audio.play(this.world, "place", (double)var1 + 0.5, (double)var2 + 0.5, (double)var3 + 0.5, 0.7F);
      this.player.startSwing();
      this.state.placeCd = 6;
   }

   private Enhancement.LatheTier latheTier() {
      return Enhancement.tierFor(this.world.electrical.gridSupply());
   }

   private ItemStack latheTarget() {
      int var1 = this.state.inventory.heldId(this.state.slot);
      if (var1 < 1000) {
         return null;
      } else {
         ItemStack var2 = this.state.inventory.held(this.state.slot);
         return var2 != null && !var2.isEmpty() ? var2 : null;
      }
   }

   private void machinePanelAction(boolean var1) {
      int var2 = this.state.machineX;
      int var3 = this.state.machineY;
      int var4 = this.state.machineZ;
      if (!this.world.electrical.isGridBlock(this.world.getBlock(var2, var3, var4))) {
         this.state.machineOpen = false;
      } else {
         if (var1) {
            int var5 = this.state.inventory.heldId(this.state.slot);
            ItemStack var6 = this.state.inventory.held(this.state.slot);
            if (var5 > 0 && var6 != null && !var6.isEmpty() && this.world.electrical.tryInsert(var2, var3, var4, var5, var6.count)) {
               if (this.player.isSurvival()) {
                  var6.count = 0;
                  this.state.inventory.clearSlot(this.state.slot);
               }

               this.state.toast("LOADED " + ItemRegistry.get().name(var5) + " -> " + this.world.electrical.status(var2, var3, var4));
            } else {
               this.state.toast("NOTHING TO LOAD - hold a recipe input  |  " + this.world.electrical.status(var2, var3, var4));
            }
         } else {
            ItemStack var7 = this.world.electrical.tryExtract(var2, var3, var4);
            if (var7 != null) {
               this.state.inventory.add(var7.itemId, var7.count);
               this.state.toast("EXTRACTED " + ItemRegistry.get().name(var7.itemId) + " x" + var7.count);
            } else {
               this.state.toast("OUTPUT EMPTY  |  " + this.world.electrical.status(var2, var3, var4));
            }
         }

         this.state.audio.play(this.world, "inventory", (double)var2 + 0.5, (double)var3 + 1.0, (double)var4 + 0.5, 0.7F);
      }
   }

   private boolean fireRangedWeapon(int var1, double var2, double var4, double var6, double var8, double var10, double var12) {
      WeaponMk.Def var14 = WeaponMk.forItem(var1);
      if (var14 == null || var14.projectile == null || var14.projectile.isEmpty()) {
         return false;
      } else if (ProjectileSpec.get(var14.projectile) == null) {
         return false;
      } else {
         this.entities.spawnBallistic(var14.projectile, this.player, var2, var4, var6, var8, var10, var12);
         this.state.audio.play(this.world, "swing", this.player.x, this.player.y + 1.4, this.player.z, 1.1F);
         return true;
      }
   }

   private void handleLatheKey(int var1, int var2) {
      if (!Keybinds.is(Keybinds.InputAction.PAUSE, var1) && var1 != 256 && var1 != 88) {
         ItemStack var3 = this.latheTarget();
         Enhancement.LatheTier var4 = this.latheTier();
         boolean var5 = this.player.isSurvival();
         if (var1 == 69) {
            if (var3 == null) {
               this.state.toast("HOLD A WEAPON/TOOL TO CALIBRATE");
               return;
            }

            String var6 = Enhancement.catalystFor(var3.enhLevel);
            int var7 = ItemRegistry.get().resolve(var6);
            boolean var8 = !var5 || this.state.inventory.hasItem(var7);
            Enhancement.OpResult var9 = Enhancement.enhance(var3, var4, var8, this.state.rng);
            if (var9.ok) {
               if (var5) {
                  this.state.inventory.consume(var7, 1);
               }

               this.state
                  .audio
                  .play(this.world, "enhance", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 1.0F);
               this.state.toast("CALIBRATED +" + var9.level + (var3.enhLevel % 4 == 0 ? "  SUBSTAT SLOT UNLOCKED" : ""));
            } else {
               this.state
                  .audio
                  .play(this.world, "lathe_lock", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 0.8F);
               this.state.toast(var9.reason);
            }
         } else if (var1 == 82) {
            if (var3 == null) {
               this.state.toast("HOLD A WEAPON/TOOL TO CALIBRATE");
               return;
            }

            if (this.state.latheBefore != null) {
               this.state.toast("COMMIT (K) OR REVERT (V) THIS ROLL FIRST");
               return;
            }

            if (Enhancement.slotsAt(var3.enhLevel) == 0) {
               this.state.toast("SUBSTATS UNLOCK AT +4");
               return;
            }

            float var10 = 0.7F;
            if (this.state.latheSurge) {
               boolean var13 = this.world.electrical.requestSurge(600.0F);
               if (!var13) {
                  this.state
                     .audio
                     .play(this.world, "breaker_trip", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 1.3F);
                  this.state.toast("BREAKER TRIPPED - SURGE DEMAND EXCEEDS GRID SUPPLY");
                  this.state.latheSurge = false;
                  return;
               }

               var10 = 0.85F;
            }

            this.state.latheBefore = Enhancement.reforge(var3, var4, null, var10, this.state.rng);
            this.state
               .audio
               .play(this.world, "reforge", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 1.0F);
            this.state.toast("REFORGE ROLLED - KEEP (K) OR REVERT (V)  |  CALIBRATION CHARGE " + var3.pity + "/10");
         } else if (var1 == 75) {
            if (this.state.latheBefore == null) {
               this.state.toast("NO PENDING ROLL TO KEEP");
               return;
            }

            this.state.latheBefore = null;
            this.state.toast("KEPT NEW CALIBRATION");
         } else if (var1 == 86) {
            if (this.state.latheBefore == null) {
               this.state.toast("NO PENDING ROLL TO REVERT");
               return;
            }

            Enhancement.revert(this.latheTarget(), this.state.latheBefore);
            this.state.latheBefore = null;
            this.state.toast("REVERTED TO PRIOR CALIBRATION");
         } else if (var1 == 80) {
            if (var3 == null) {
               this.state.toast("HOLD A WEAPON/TOOL TO CALIBRATE");
               return;
            }

            int var11 = Enhancement.pinCap(var4);
            if (var11 == 0) {
               this.state.toast("MAGNETIC PINS NEED A 450 W GRID");
               return;
            }

            int var14 = Math.min(Enhancement.slotsAt(var3.enhLevel), 4);
            if (var14 == 0) {
               this.state.toast("SUBSTATS UNLOCK AT +4");
               return;
            }

            int var16 = -1;

            for (int var17 = 0; var17 < Math.min(var14, var11); var17++) {
               if (!Enhancement.pinned(var3, var17)) {
                  var3.pins |= 1 << var17;
                  var16 = var17;
                  break;
               }
            }

            if (var16 < 0) {
               var3.pins = 0;
               this.state.toast("MAGNETIC PINS CLEARED");
            } else {
               this.state.toast("PIN LOCKED SUBSTAT SLOT " + (var16 + 1) + " (" + (var11 - Integer.bitCount(var3.pins)) + " LEFT)");
            }
         } else if (var1 == 79) {
            this.state.latheSurge = !this.state.latheSurge;
            this.state.toast(this.state.latheSurge ? "OVERCLOCK SURGE ARMED (2.5x WATTAGE, MIN ROLL 85%)" : "OVERCLOCK SURGE OFF");
         } else if (var1 == 71) {
            if (var3 == null) {
               this.state.toast("HOLD A WEAPON/TOOL TO REFORGE");
               return;
            }

            WeaponMk.Def var12 = WeaponMk.forItem(var3.itemId);
            if (var12 == null) {
               this.state.toast("THIS ITEM HAS NO MK LADDER");
               return;
            }

            if (var3.mk >= 3) {
               this.state.toast("MK IV - THE LATHE REFORGE SPLIT IS THE CEILING");
               return;
            }

            Enhancement.LatheTier var15 = var3.mk == 0 ? Enhancement.LatheTier.LOW : (var3.mk == 1 ? Enhancement.LatheTier.MEDIUM : Enhancement.LatheTier.HIGH);
            if (var4.ordinal() < var15.ordinal()) {
               this.state
                  .toast(
                     "MK "
                        + (var3.mk + 2)
                        + " NEEDS "
                        + (var15 == Enhancement.LatheTier.LOW ? "150" : (var15 == Enhancement.LatheTier.MEDIUM ? "450" : "1200"))
                        + " W AT THE LATHE"
                  );
               this.state
                  .audio
                  .play(this.world, "lathe_lock", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 0.8F);
               return;
            }

            var3.mk++;
            this.state
               .audio
               .play(this.world, "enhance", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 1.1F);
            this.state
               .toast(
                  "REFORGED -> "
                     + WeaponMk.MK_LABELS[var3.mk]
                     + (WeaponMk.nextUnlock(var12, var3.mk) != null ? "  UNLOCK: " + WeaponMk.nextUnlock(var12, var3.mk) : "")
               );
         } else if (var1 == 66) {
            this.world.electrical.resetBreaker();
            this.state
               .audio
               .play(this.world, "breaker_reset", (double)this.state.latheX + 0.5, (double)(this.state.latheY + 1), (double)this.state.latheZ + 0.5, 1.0F);
            this.state.toast(this.world.electrical.telemetry());
         }
      } else {
         this.closeLathe();
      }
   }

   private void closeLathe() {
      this.state.latheBefore = null;
      this.state.latheOpen = false;
      this.state.latheSurge = false;
      this.state.toast("LATHE CLOSED");
   }

   public interface Host {
      void regenerate(long var1);

      void quit();
   }
}
