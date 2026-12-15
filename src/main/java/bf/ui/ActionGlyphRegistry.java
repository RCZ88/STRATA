package bf.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * v5.7 (spec 6.2): UE5 "CommonUI InputAction DataTable" pattern - maps
 * semantic action IDs (ACT_INTERACT, ACT_QUICK_STACK, ACT_VISOR...) to the
 * CURRENT KBM key labels or gamepad atlas icons, updating automatically on
 * rebind or device swap.
 *
 * Lookup returns the interned label instance (no copies): the render path
 * never allocates.
 */
public final class ActionGlyphRegistry {
   public static final String DEV_KBM = "kbm";
   public static final String DEV_GAMEPAD = "gamepad";

   private final Map<String, String> kbmLabels = new HashMap<>();
   private final Map<String, String> gamepadIcons = new HashMap<>();
   private String device = DEV_KBM;
   private String fallback = "[?]";

   public ActionGlyphRegistry() {
      this.rebindDefaults();
   }

   /** canonical first-run KBM bindings (must match Keybinds defaults). */
   public void rebindDefaults() {
      this.kbmLabels.clear();
      this.kbmLabels.put("ACT_INTERACT", "E");
      this.kbmLabels.put("ACT_INTERACT_HOLD", "HOLD E");
      this.kbmLabels.put("ACT_QUICK_STACK", "SHIFT+E");
      this.kbmLabels.put("ACT_VISOR", "V");
      this.kbmLabels.put("ACT_RADIAL_WEAPONS", "HOLD Q");
      this.kbmLabels.put("ACT_RADIAL_CAPACITOR", "HOLD R");
      this.kbmLabels.put("ACT_INVENTORY", "I");
      this.kbmLabels.put("ACT_PAUSE", "ESC");
      this.kbmLabels.put("ACT_SPRINT", "SHIFT");
      this.kbmLabels.put("ACT_JUMP", "SPACE");
      this.kbmLabels.put("ACT_PHOTO_MODE", "F1");
      this.gamepadIcons.clear();
      this.gamepadIcons.put("ACT_INTERACT", "pad:south");
      this.gamepadIcons.put("ACT_INTERACT_HOLD", "pad:south-hold");
      this.gamepadIcons.put("ACT_QUICK_STACK", "pad:south+shoulder-r");
      this.gamepadIcons.put("ACT_VISOR", "pad:dpad-up");
      this.gamepadIcons.put("ACT_RADIAL_WEAPONS", "pad:shoulder-l");
      this.gamepadIcons.put("ACT_RADIAL_CAPACITOR", "pad:shoulder-r");
      this.gamepadIcons.put("ACT_INVENTORY", "pad:west");
      this.gamepadIcons.put("ACT_PAUSE", "pad:menu");
   }

   /** rebind: called by the keybind capture modal on a successful bind. */
   public void rebind(String var1, String var2) {
      this.kbmLabels.put(var1, var2);
   }

   /** device swap: "kbm" | "gamepad" - swaps every glyph at once. */
   public void setDevice(String var1) {
      if (DEV_KBM.equals(var1) || DEV_GAMEPAD.equals(var1)) {
         this.device = var1;
      }
   }

   public String device() {
      return this.device;
   }

   /** zero-alloc lookup: returns the interned label, or the fallback. */
   public String glyph(String var1) {
      String var2 = DEV_GAMEPAD.equals(this.device) ? this.gamepadIcons.get(var1) : this.kbmLabels.get(var1);
      return var2 != null ? var2 : this.fallback;
   }

   /** world-prompt composition without String.format (FastText-friendly). */
   public void promptInto(StringBuilder var1, String var2, String var3) {
      var1.setLength(0);
      var1.append('[').append(this.glyph(var2)).append("] ").append(var3);
   }
}
