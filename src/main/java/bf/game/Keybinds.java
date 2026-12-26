package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import org.lwjgl.glfw.GLFW;

public final class Keybinds {
   private static final Map<String, String> LEGACY_ALIASES = Map.of(
      "jump",
      "JUMP",
      "sneak",
      "SNEAK",
      "sprint",
      "SPRINT",
      "sprintAlt",
      "SPRINT_ALT",
      "dodge",
      "DODGE",
      "lantern",
      "LANTERN",
      "rotate",
      "ROTATE",
      "shape",
      "SHAPE",
      "stepAssist",
      "STEP_ASSIST"
   );
   private static final LinkedHashMap<String, Integer> GLFW_CODES = new LinkedHashMap<>();
   private static final Map<String, Integer> BINDS;
   private static final Path FILE;
   /** R37: the pre-R37 live file - read as the fallback when user_controls.json
    * does not exist yet (an update import overwrites controls.json but never
    * the user file, so live binds survive every import). */
   private static final Path LIVE_LEGACY_FILE;
   private static final Path LEGACY_FILE;

   private static void put(String var0, int var1) {
      GLFW_CODES.put(var0, Integer.valueOf(var1));
   }

   private static void setDefault(Keybinds.InputAction var0) {
      int var1 = glfwKeyCode(var0.defaultKeyName);
      BINDS.putIfAbsent(var0.name(), var1 != -1 ? var1 : -1);
   }

   public static int key(Keybinds.InputAction var0) {
      return BINDS.getOrDefault(var0.name(), -1);
   }

   public static int key(String var0) {
      String var1 = LEGACY_ALIASES.getOrDefault(var0.toLowerCase(), var0.toUpperCase());
      return BINDS.getOrDefault(var1, -1);
   }

   public static boolean held(long var0, Keybinds.InputAction var2) {
      int var3 = key(var2);
      if (var3 == -1) {
         return false;
      } else {
         return var3 != 0 && var3 != 1 && var3 != 2 ? GLFW.glfwGetKey(var0, var3) == 1 : GLFW.glfwGetMouseButton(var0, var3) == 1;
      }
   }

   public static boolean is(Keybinds.InputAction var0, int var1) {
      return key(var0) == var1;
   }

   public static boolean sprintHeld(long var0) {
      return held(var0, Keybinds.InputAction.SPRINT) || held(var0, Keybinds.InputAction.SPRINT_ALT);
   }

   public static boolean jumpHeld(long var0) {
      return held(var0, Keybinds.InputAction.JUMP);
   }

   public static boolean sneakHeld(long var0) {
      return held(var0, Keybinds.InputAction.SNEAK);
   }

   public static boolean remap(String var0, String var1) {
      String var2 = LEGACY_ALIASES.getOrDefault(var0.toLowerCase(), var0.toUpperCase());
      if (!BINDS.containsKey(var2)) {
         return false;
      } else {
         int var3 = glfwKeyCode(var1);
         if (var3 == -1) {
            return false;
         } else {
            BINDS.put(var2, var3);
            save();
            return true;
         }
      }
   }

   public static boolean remap(Keybinds.InputAction var0, int var1) {
      BINDS.put(var0.name(), var1);
      save();
      return true;
   }

   public static void resetDefaults() {
      BINDS.clear();

      for (Keybinds.InputAction var3 : Keybinds.InputAction.values()) {
         BINDS.put(var3.name(), glfwKeyCode(var3.defaultKeyName));
      }

      save();
   }

   public static Map<String, Integer> all() {
      return BINDS;
   }

   public static List<Keybinds.InputAction> conflicts() {
      ArrayList<Keybinds.InputAction> var0 = new ArrayList<>();
      HashMap<Integer, Integer> var1 = new HashMap<>();

      for (Keybinds.InputAction var5 : Keybinds.InputAction.values()) {
         int var6 = key(var5);
         if (var6 != -1) {
            var1.merge(var6, 1, Integer::sum);
         }
      }

      for (Keybinds.InputAction var10 : Keybinds.InputAction.values()) {
         int var11 = key(var10);
         if (var11 != -1 && var1.getOrDefault(var11, 0) > 1) {
            var0.add(var10);
         }
      }

      return var0;
   }

   public static String keyName(int var0) {
      if (var0 == 0) {
         return "MOUSE LEFT";
      } else if (var0 == 1) {
         return "MOUSE RIGHT";
      } else if (var0 == 2) {
         return "MOUSE MIDDLE";
      } else {
         for (Entry var2 : GLFW_CODES.entrySet()) {
            if ((Integer)var2.getValue() == var0) {
               String var3 = (String)var2.getKey();
               if (!var3.startsWith("LEFT_") && !var3.startsWith("RIGHT_")) {
                  return var3;
               }

               return var3.replace('_', ' ');
            }
         }

         return "#" + var0;
      }
   }

   public static String nameOf(int var0) {
      return keyName(var0);
   }

   public static int glfwKeyCode(String var0) {
      if (var0 == null) {
         return -1;
      } else {
         // R14 DEFECT FIX: keyName() emits display names with SPACES ("LEFT
         // SHIFT", "MOUSE LEFT"); this parser only understood underscores, so
         // remap(action, keyName(k)) was NOT an inverse for shift/mouse keys -
         // rebinding those silently failed. Normalize spaces to underscores.
         String var1 = var0.trim().toUpperCase().replace(' ', '_');
         if (var1.equals("MOUSE_LEFT") || var1.equals("LMB")) {
            return 0;
         } else if (var1.equals("MOUSE_RIGHT") || var1.equals("RMB")) {
            return 1;
         } else if (!var1.equals("MOUSE_MIDDLE") && !var1.equals("MMB")) {
            Integer var2 = GLFW_CODES.get(var1);
            return var2 != null ? var2 : -1;
         } else {
            return 2;
         }
      }
   }

   static void load() {
      // R37 IMPORT-PROOF CHAIN: user_controls.json (the file save() writes,
      // never shipped in a project ZIP) -> controls.json (the pre-R37 live
      // file an older install may still carry) -> keybinds.json (the
      // pre-scheme legacy with alias mapping). Unzipping an update over an
      // install can no longer reset the player's binds: the user file wins
      // the moment it exists.
      try {
         if (Files.exists(FILE)) {
            readSchemeFile(FILE);
         } else if (Files.exists(LIVE_LEGACY_FILE)) {
            readSchemeFile(LIVE_LEGACY_FILE);
         } else if (Files.exists(LEGACY_FILE)) {
            String var6 = Files.readString(LEGACY_FILE);
            JsonObject var7 = (JsonObject)new Gson().fromJson(var6, JsonObject.class);
            if (var7 != null) {
               for (Entry var9 : var7.entrySet()) {
                  if (((JsonElement)var9.getValue()).isJsonPrimitive() && ((JsonElement)var9.getValue()).getAsJsonPrimitive().isNumber()) {
                     String var4 = LEGACY_ALIASES.getOrDefault(var9.getKey(), ((String)var9.getKey()).toUpperCase());
                     if (BINDS.containsKey(var4)) {
                        BINDS.put(var4, ((JsonElement)var9.getValue()).getAsInt());
                     }
                  }
               }
            }
         }
      } catch (Exception var5) {
      }
   }

   /** R37: the new-scheme reader shared by user_controls.json and the
    * controls.json fallback (identical format). */
   private static void readSchemeFile(Path var0) {
      try {
         String var1 = Files.readString(var0);
         JsonObject var2 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
         if (var2 != null) {
            for (Entry var4 : var2.entrySet()) {
               if (((JsonElement)var4.getValue()).isJsonPrimitive() && ((JsonElement)var4.getValue()).getAsJsonPrimitive().isNumber()) {
                  BINDS.put((String)var4.getKey(), ((JsonElement)var4.getValue()).getAsInt());
               }
            }
         }
      } catch (Exception var6) {
      }
   }

   public static void save() {
      try {
         JsonObject var0 = new JsonObject();

         for (Entry var2 : BINDS.entrySet()) {
            var0.addProperty((String)var2.getKey(), (Number)var2.getValue());
         }

         Files.writeString(FILE, new Gson().toJson(var0));
      } catch (Exception var3) {
      }
   }

   private Keybinds() {
   }

   static {
      put("SPACE", 32);
      put("APOSTROPHE", 39);
      put("COMMA", 44);
      put("MINUS", 45);
      put("PERIOD", 46);
      put("SLASH", 47);

      for (int var0 = 0; var0 <= 9; var0++) {
         put(var0 + "", 48 + var0);
      }

      for (char var5 = 'A'; var5 <= 'Z'; var5++) {
         put(var5 + "", 'A' + var5 - 65);
      }

      put("LEFT_BRACKET", 91);
      put("BACKSLASH", 92);
      put("RIGHT_BRACKET", 93);
      put("GRAVE_ACCENT", 96);
      put("ESCAPE", 256);
      put("ESC", 256);
      put("ENTER", 257);
      put("TAB", 258);
      put("BACKSPACE", 259);
      put("INSERT", 260);
      put("DELETE", 261);
      put("RIGHT", 262);
      put("LEFT", 263);
      put("DOWN", 264);
      put("UP", 265);
      put("PAGE_UP", 266);
      put("PAGE_DOWN", 267);
      put("HOME", 268);
      put("END", 269);
      put("CAPS_LOCK", 280);
      put("SCROLL_LOCK", 281);
      put("NUM_LOCK", 282);
      put("PRINT_SCREEN", 283);
      put("PAUSE", 284);

      for (int var6 = 1; var6 <= 12; var6++) {
         put("F" + var6, 289 + var6);
      }

      for (int var7 = 0; var7 <= 9; var7++) {
         put("KP_" + var7, 320 + var7);
      }

      put("KP_DECIMAL", 330);
      put("KP_DIVIDE", 331);
      put("KP_MULTIPLY", 332);
      put("KP_SUBTRACT", 333);
      put("KP_ADD", 334);
      put("KP_ENTER", 335);
      put("KP_EQUAL", 336);
      put("LEFT_SHIFT", 340);
      put("LEFT_CONTROL", 341);
      put("LEFT_ALT", 342);
      put("LEFT_SUPER", 343);
      put("RIGHT_SHIFT", 344);
      put("RIGHT_CONTROL", 345);
      put("RIGHT_ALT", 346);
      put("RIGHT_SUPER", 347);
      put("SEMICOLON", 59);
      put("EQUAL", 61);
      put("MOUSE_LEFT", 0);
      put("MOUSE_RIGHT", 1);
      put("MOUSE_MIDDLE", 2);
      BINDS = new TreeMap<>();
      FILE = Path.of("user_controls.json");
      LIVE_LEGACY_FILE = Path.of("controls.json");
      LEGACY_FILE = Path.of("keybinds.json");

      for (Keybinds.InputAction var3 : Keybinds.InputAction.values()) {
         setDefault(var3);
      }

      load();

      for (Entry var11 : BINDS.entrySet()) {
         if ((Integer)var11.getValue() == 27) {
            var11.setValue(256);
         }
      }

      if (BINDS.getOrDefault("SPRINT_ALT", 0) == 342) {
         BINDS.put("SPRINT_ALT", 344);
      }

      if (BINDS.getOrDefault("VISOR", 0) == 86) {
         BINDS.put("VISOR", 75);
      }

      if (BINDS.getOrDefault("STEP_ASSIST", 0) == 88) {
         BINDS.put("STEP_ASSIST", 79);
      }

      if (BINDS.getOrDefault("STEP_ASSIST", 0) == 79 && BINDS.getOrDefault("HEIGHT_STEP", 0) == 79) {
         BINDS.put("HEIGHT_STEP", 89);
      }

      // v5.6.3: CANON CONTROL LAW (Track 1). Left Ctrl = SPRINT (ground + flight
      // boost), Left Shift = CROUCH on ground / DESCEND (-Y) while flying, Space =
      // JUMP on ground / ASCEND (+Y) while flying. LEFT SHIFT MUST NEVER SPRINT.
      // controls.json written by older builds ("scheme" < 2, or no scheme field at
      // all) is migrated ONCE to the canon defaults; every other custom bind the
      // player made is preserved untouched.
      if (BINDS.getOrDefault("scheme", 0) < 2) {
         boolean var16 = false;
         if (BINDS.getOrDefault("SPRINT", 340) == 340) {
            BINDS.put("SPRINT", 341);
            var16 = true;
         }

         if (BINDS.getOrDefault("SNEAK", 67) == 67) {
            BINDS.put("SNEAK", 340);
            var16 = true;
         }

         // anything still sitting on Left Shift can never sprint (canon law)
         if (BINDS.getOrDefault("SPRINT", 341) == 340) {
            BINDS.put("SPRINT", 341);
            var16 = true;
         }

         if (BINDS.getOrDefault("SPRINT_ALT", 344) == 340) {
            BINDS.put("SPRINT_ALT", 344);
            var16 = true;
         }

         BINDS.put("scheme", 2);
         save();
         System.out.println("[keybinds] control scheme v2 (canon): LEFT CTRL = sprint, LEFT SHIFT = crouch/descend"
            + (var16 ? " - your file was migrated from the old Shift-sprint scheme" : ""));
      }

      // ROUND 10: VIEW (third-person camera) owns F5; backface cull moved to
      // F12. Any saved file that still binds CULL to the old F5 default gets
      // CULL moved to F12 once - without this both actions fire on one F5
      // press (and a file GLGate saved mid-migration carries VIEW:294 AND
      // CULL:294, so keying on VIEW's absence is not enough).
      if (BINDS.getOrDefault("CULL", 301) == 294) {
         BINDS.put("CULL", 301);
         save();
         System.out.println("[keybinds] R10 view migration: F5 = third-person camera (VIEW); backface cull moved to F12");
      }

      // UI INTEGRATION HANDOFF section 5: F10 now owns ONLY the RTX voxel-GI
      // hotkey. Any saved file that still binds DEBUG_VIEW to the old F10
      // default gets it moved to the free P key once - without this one F10
      // press fired the GI cycle AND the debug-view cycle.
      if (BINDS.getOrDefault("DEBUG_VIEW", 80) == 299) {
         BINDS.put("DEBUG_VIEW", 80);
         save();
         System.out.println("[keybinds] UI integration migration: F10 = RTX GLOBAL ILLUM hotkey; debug view moved to P");
      }
   }

   public static enum InputAction {
      FORWARD("W"),
      BACK("S"),
      LEFT("A"),
      RIGHT("D"),
      JUMP("SPACE"),
      SNEAK("LEFT_SHIFT"),
      SPRINT("LEFT_CONTROL"),
      SPRINT_ALT("RIGHT_SHIFT"),
      DODGE("Q"),
      STEP_ASSIST("O"),
      ATTACK("MOUSE_LEFT"),
      USE("MOUSE_RIGHT"),
      PICK("MOUSE_MIDDLE"),
      INVENTORY("E"),
      CONSOLE("T"),
      PAUSE("ESC"),
      BLOCK("B"),
      HEAL("N"),
      LANTERN("L"),
      ROTATE("R"),
      SHAPE("G"),
      SHAPE_ALT("V"),
      FLY("F"),
      GAMEMODE("M"),
      VISOR("K"),
      REWIND("Z"),
      SHAPE_EXIT("X"),
      HEIGHT_STEP("Y"),
      // R35: the operative-rig debug cycle (C-key): vanguard -> vein_walker
      // -> runeblade -> lineman. C was unused (every F-key is owned; audited
      // against this enum + the raw-key branches in InputController).
      CHAR_MODEL("C"),
      SLOT_1("1"),
      SLOT_2("2"),
      SLOT_3("3"),
      SLOT_4("4"),
      SLOT_5("5"),
      SLOT_6("6"),
      SLOT_7("7"),
      SLOT_8("8"),
      SLOT_9("9"),
      DEBUG_OVERLAY("F3"),
      PROFILER("F4"),
      PERF_DUMP("F9"),
      // UI INTEGRATION HANDOFF section 5: F10 is the RTX voxel-GI hotkey and
      // must stay it (InputController fires the GI cycle on the raw key
      // BEFORE the binding chain). DEBUG_VIEW therefore leaves F10 for the
      // free P key - without this one F10 press fired BOTH the GI cycle and
      // the debug-view cycle (conflict audited 2026-12-16).
      DEBUG_VIEW("P"),
      CULL("F12"),
      VIEW("F5"),
      HIDE_HUD("F1"),
      SCREENSHOT("F2"),
      FULLSCREEN("F11"),
      TRACE("F8"),
      REGISTRY_RELOAD("F6"),
      REGISTRY_SAVE("F7");

      public final String display = this.name().replace('_', ' ');
      public final String defaultKeyName;

      private InputAction(String nullxx) {
         this.defaultKeyName = nullxx;
      }
   }
}
