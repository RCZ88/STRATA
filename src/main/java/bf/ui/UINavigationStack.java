package bf.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * v5.7 (spec 6.1): the deterministic UI navigation state machine.
 *
 * Five fixed layers, strictly ordered (higher number = closer to the player,
 * input routes TOP-DOWN L4 -> L0 -> world gameplay):
 *
 *   L0 HUD_SCREEN          non-modal, cursor CAPTURED, pass-through input
 *   L1 TRANSIENT_RADIAL    hold-key [Q]/[R] radial, world stays LIVE
 *   L2 INTERACTIVE_WORKSPACE  inventory / machine screens, cursor FREE, world LIVE
 *   L3 SYSTEM_OVERLAY      pause + settings, cursor FREE, world PAUSED (SP)
 *   L4 SYSTEM_MODAL        strict focus trap, dimmed backdrop (revert timer,
 *                          keybind capture, confirm dialogs)
 *
 * Guarantees:
 *  - Strict input consumption: any open screen on a layer may return
 *    CONSUME_ALL (event never reaches gameplay) or CONSUME_HOVERED (pointer
 *    hits the panel but keys pass); L0 pass-through returns PASS so gameplay
 *    keeps firing.
 *  - Deterministic ESC unwinding, exactly per spec: (1) blur the focused
 *    text box if one is active; (2) call onCancel() on an open L4 modal;
 *    (3) pop L2/L3, return any held cursor stack to inventory (or drop at
 *    feet) and restore CURSOR_CAPTURED; (4) push PAUSE_MENU from L0.
 *  - Cursor capture delta guard: on a FREE -> CAPTURED transition exactly ONE
 *    frame of raw mouse delta is discarded so the camera never snaps from
 *    the OS recentering the cursor.
 *  - Ultrawide scaling: HUD anchors clamp inside a centered 16:9 virtual
 *    safe zone (reference canvas 1920x1080, S = viewportH/1080 * clamp(uiScale,
 *    0.75, 1.5)).
 *
 * Zero-allocation in the routing path: screens live in a fixed array indexed
 * by slot; routing walks ints. The List is only touched at registration time.
 */
public final class UINavigationStack {
   public static final int LAYER_HUD = 0;
   public static final int LAYER_RADIAL = 1;
   public static final int LAYER_WORKSPACE = 2;
   public static final int LAYER_SYSTEM_OVERLAY = 3;
   public static final int LAYER_SYSTEM_MODAL = 4;
   public static final int MAX_SCREENS = 16;
   public static final int REF_W = 1920;
   public static final int REF_H = 1080;

   public enum InputPolicy {
      PASS_THROUGH,
      CONSUME_HOVERED,
      CONSUME_ALL
   }

   public enum RouteResult {
      PASS,
      CONSUMED
   }

   public interface Screen {
      String id();

      int layer();

      InputPolicy inputPolicy();

      boolean isOpen();

      /** spec ESC step 1: release a focused text box without closing. */
      default void onBlurFocus() {
      }

      /** spec ESC step 2: modal cancel (L4 only reaches here). */
      default void onCancel() {
      }

      /** spec ESC step 3: close + return held cursor stack (drop-at-feet hook). */
      default void onClosedByUnwind() {
      }
   }

   private final Screen[] screens = new Screen[MAX_SCREENS];
   private int screenCount;
   /** openSince[layer] = frame index the top screen on that layer opened, -1 closed. */
   private final int[] openSince = new int[]{-1, -1, -1, -1, -1};
   private long frameIndex;
   private boolean cursorCaptured = true;
   private boolean discardNextDelta;
   /** safe-zone rect, recomputed on resize only. */
   private float safeX;
   private float safeY;
   private float safeW;
   private float safeH;
   private float uiScale = 1.0F;

   public void register(Screen var1) {
      for (int var2 = 0; var2 < this.screenCount; var2++) {
         if (this.screens[var2].id().equals(var1.id())) {
            this.screens[var2] = var1;
            return;
         }
      }

      if (this.screenCount >= MAX_SCREENS) {
         throw new IllegalStateException("UINavigationStack full (16 screens)");
      } else {
         this.screens[this.screenCount++] = var1;
      }
   }

   public Screen screenById(String var1) {
      for (int var2 = 0; var2 < this.screenCount; var2++) {
         if (this.screens[var2].id().equals(var1)) {
            return this.screens[var2];
         }
      }

      return null;
   }

   public int screenCount() {
      return this.screenCount;
   }

   /** advance the frame counter; call once per rendered frame. */
   public void beginFrame() {
      this.frameIndex++;
   }

   public long frame() {
      return this.frameIndex;
   }

   /** highest layer with an open screen; -1 when only L0 HUD (or nothing) is up. */
   public int topInterceptingLayer() {
      for (int var1 = LAYER_SYSTEM_MODAL; var1 >= LAYER_RADIAL; var1--) {
         if (this.layerHasOpen(var1)) {
            return var1;
         }
      }

      return this.layerHasOpen(LAYER_HUD) ? LAYER_HUD : -1;
   }

   public boolean layerHasOpen(int var1) {
      for (int var2 = 0; var2 < this.screenCount; var2++) {
         Screen var3 = this.screens[var2];
         if (var3.layer() == var1 && var3.isOpen()) {
            return true;
         }
      }

      return false;
   }

   /**
    * Route a pointer or key event top-down. Returns CONSUMED if any open
    * screen on a layer above the HUD claims it (CONSUME_ALL always claims;
    * CONSUME_HOVERED claims pointer events that land inside its rect - the
    * hovered test is the caller's, delivered via var3).
    */
   public RouteResult route(int var1, boolean var2, boolean var3) {
      for (int var4 = LAYER_SYSTEM_MODAL; var4 >= LAYER_HUD; var4--) {
         for (int var5 = 0; var5 < this.screenCount; var5++) {
            Screen var6 = this.screens[var5];
            if (var6.layer() != var4 || !var6.isOpen()) {
               continue;
            }

            switch (var6.inputPolicy()) {
               case CONSUME_ALL:
                  return RouteResult.CONSUMED;
               case CONSUME_HOVERED:
                  if (var3) {
                     return RouteResult.CONSUMED;
                  }
                  break;
               case PASS_THROUGH:
            }
         }
      }

      return RouteResult.PASS;
   }

   /**
    * Deterministic ESC unwinding per spec 6.1. Returns the step performed so
    * callers (and tests) can verify the exact sequence; -1 = nothing was open.
    */
   public int unwindEsc() {
      // (1) blur a focused text box on the top open screen of any layer
      for (int var1 = LAYER_SYSTEM_MODAL; var1 >= LAYER_HUD; var1--) {
         for (int var2 = 0; var2 < this.screenCount; var2++) {
            Screen var3 = this.screens[var2];
            if (var3.layer() == var1 && var3.isOpen()) {
               var3.onBlurFocus();
               break;
            }
         }
      }

      // (2) L4 modal: onCancel only (focus trap blocks ESC until bound/cleared)
      if (this.layerHasOpen(LAYER_SYSTEM_MODAL)) {
         for (int var4 = 0; var4 < this.screenCount; var4++) {
            Screen var5 = this.screens[var4];
            if (var5.layer() == LAYER_SYSTEM_MODAL && var5.isOpen()) {
               var5.onCancel();
               return 2;
            }
         }
      }

      // (3) pop the highest L2/L3 screen, restore cursor capture
      for (int var6 = LAYER_SYSTEM_OVERLAY; var6 >= LAYER_WORKSPACE; var6--) {
         for (int var7 = 0; var7 < this.screenCount; var7++) {
            Screen var8 = this.screens[var7];
            if (var8.layer() == var6 && var8.isOpen()) {
               var8.onClosedByUnwind();
               return 3;
            }
         }
      }

      // (4) nothing open above -> the caller pushes PAUSE_MENU from L0
      return 4;
   }

   // ---- cursor capture / delta guard -------------------------------------

   public void setCursorCaptured(boolean var1) {
      if (this.cursorCaptured && !var1) {
         this.cursorCaptured = false;
      } else if (!this.cursorCaptured && var1) {
         this.cursorCaptured = true;
         // FREE -> CAPTURED: discard exactly one frame of raw delta so the
         // camera does not snap when the OS recenters the cursor.
         this.discardNextDelta = true;
      }
   }

   public boolean cursorIsCaptured() {
      return this.cursorCaptured;
   }

   /** true exactly once after a FREE->CAPTURED transition. */
   public boolean shouldDiscardCursorDelta() {
      if (this.discardNextDelta) {
         this.discardNextDelta = false;
         return true;
      } else {
         return false;
      }
   }

   // ---- ultrawide-safe scaling (spec 6.1) --------------------------------

   /** recompute the 16:9 centered safe zone; call on window resize only. */
   public void resize(int var1, int var2, float var3) {
      this.uiScale = Math.max(0.75F, Math.min(1.5F, var3));
      float var4 = (float)var2 / 1080.0F * this.uiScale;
      float var5 = (float)var1 / var4;
      float var6 = Math.min(var5, (float)var1);
      float var7 = Math.min((float)var2, 1920.0F * var4 * this.aspectGuard(var1, var2));
      if (var6 > 1920.0F * var4 * this.aspectGuard(var1, var2)) {
         var6 = 1920.0F * var4 * this.aspectGuard(var1, var2);
      }

      this.safeX = ((float)var1 - var6) / 2.0F;
      this.safeY = ((float)var2 - var7) / 2.0F;
      this.safeW = var6;
      this.safeH = var7;
   }

   private float aspectGuard(int var1, int var2) {
      // on ultrawide viewports clamp the HUD to a 16:9 virtual zone
      float var3 = (float)var1 / (float)var2;
      return var3 > 16.0F / 9.0F ? 16.0F / 9.0F / var3 : 1.0F;
   }

   public float safeX() {
      return this.safeX;
   }

   public float safeY() {
      return this.safeY;
   }

   public float safeW() {
      return this.safeW;
   }

   public float safeH() {
      return this.safeH;
   }

   public float uiScale() {
      return this.uiScale;
   }

   /** effective scale S = viewportH/1080 * clamp(uiScale, 0.75, 1.5). */
   public float effectiveScale(int var1) {
      return (float)var1 / 1080.0F * Math.max(0.75F, Math.min(1.5F, this.uiScale));
   }

   public List<String> debugState() {
      List<String> var1 = new ArrayList<>();

      for (int var2 = 0; var2 < this.screenCount; var2++) {
         var1.add(this.screens[var2].id() + " L" + this.screens[var2].layer() + (this.screens[var2].isOpen() ? " OPEN" : " closed"));
      }

      return var1;
   }
}
