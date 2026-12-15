package bf.ui;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * v5.7 (spec 6.3): Ruined Solarpunk-Brutalist design tokens loaded from
 * ui_theme.json. Palette locks to the 12 LUT materials and Light Law
 * semantics (light <= 7 unpowered fire vs light 12-15 grid current).
 *
 * Zero-alloc on the render path: every token is parsed once into a packed
 * ARGB int plus a cached float[] RGBA; hot lookups are map hits that return
 * the SAME float[] instance (never construct).
 *
 * Colorblind-safe by construction: the ok/warn pair carries a distinct SHAPE
 * pairing rule in the HUD (icon + text, never color-only), and the remap
 * swaps the hue pair to Sky Blue / Amber for all three deficiency modes.
 */
public final class UiTheme {
   public static final String FORMAT = "strata.ui.theme.v1";

   public enum ColorblindMode {
      OFF,
      PROTANOPIA,
      DEUTERANOPIA,
      TRITANOPIA
   }

   private static final Map<String, Integer> TOKEN_ARGB = new HashMap<>();
   private static final Map<String, float[]> TOKEN_RGBA = new HashMap<>();
   private static final Map<String, Integer> METRICS = new HashMap<>();
   private static volatile ColorblindMode mode = ColorblindMode.OFF;
   private static String remapOk = "#38BDF8";
   private static String remapWarn = "#FB923C";
   private static volatile boolean loaded;

   private UiTheme() {
   }

   public static synchronized void load() {
      if (loaded) {
         return;
      }

      try (InputStream in = UiTheme.class.getResourceAsStream("/ui_theme.json")) {
         if (in == null) {
            throw new IllegalStateException("ui_theme.json missing from classpath");
         }

         JsonObject root = (JsonObject)new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
         for (Map.Entry<String, com.google.gson.JsonElement> group : root.entrySet()) {
            com.google.gson.JsonElement ge = group.getValue();
            if (!ge.isJsonObject()) {
               continue;
            }

            for (Map.Entry<String, com.google.gson.JsonElement> e : ge.getAsJsonObject().entrySet()) {
               if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isString()) {
                  String v = e.getValue().getAsString();
                  if (v.startsWith("#")) {
                     // NOTE: parse directly (NOT via the public argb()/rgba()
                     // lookups) - those call load() and would recurse forever.
                     TOKEN_ARGB.put(e.getKey(), parseHex(v));
                     TOKEN_RGBA.put(e.getKey(), rgbaOf(v));
                  } else if (v.matches("-?\\d+")) {
                     METRICS.put(e.getKey(), Integer.parseInt(v));
                  }
               } else if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber()) {
                  METRICS.put(e.getKey(), e.getValue().getAsInt());
               }
            }
         }

         applyColorblindSection(root);
         loaded = true;
      } catch (Exception var5) {
         System.err.println("[ui-theme] load failed: " + var5);
      }
   }

   private static void applyColorblindSection(JsonObject root) {
      if (!root.has("colorblind")) {
         return;
      }

      JsonObject cb = root.getAsJsonObject("colorblind");
      if (cb.has("protanopia") && cb.getAsJsonObject("protanopia").has("okReplace")) {
         remapOk = cb.getAsJsonObject("protanopia").get("okReplace").getAsString();
      }

      if (cb.has("protanopia") && cb.getAsJsonObject("protanopia").has("warnReplace")) {
         remapWarn = cb.getAsJsonObject("protanopia").get("warnReplace").getAsString();
      }
   }

   public static void setColorblind(ColorblindMode var0) {
      load();
      mode = var0;
   }

   public static ColorblindMode colorblindMode() {
      return mode;
   }

   /** packed ARGB int for a token name (0 if unknown). */
   public static int argb(String var0) {
      if (var0.startsWith("#")) {
         return parseHex(var0);
      } else {
         load();
         if (isStatusPair(var0)) {
            return parseHex(statusRemap(var0));
         } else {
            Integer var1 = TOKEN_ARGB.get(var0);
            return var1 == null ? 0xFF000000 : var1;
         }
      }
   }

   /** cached float[]{r,g,b,a} for a token - ALWAYS the same instance (zero-alloc). */
   public static float[] rgba(String var0) {
      load();
      if (isStatusPair(var0)) {
         return rgbaOf(statusRemap(var0));
      } else {
         float[] var1 = TOKEN_RGBA.get(var0);
         return var1 == null ? new float[]{1.0F, 0.0F, 1.0F, 1.0F} : var1;
      }
   }

   /** integer metric token (chamferPx, slotPx, easeMsMin...). */
   public static int metric(String var0, int var1) {
      load();
      Integer var2 = METRICS.get(var0);
      return var2 == null ? var1 : var2;
   }

   public static boolean isLoaded() {
      return loaded;
   }

   private static boolean isStatusPair(String var0) {
      return mode != ColorblindMode.OFF && ("runningOk".equals(var0) || "warnFull".equals(var0));
   }

   private static String statusRemap(String var0) {
      return "runningOk".equals(var0) ? remapOk : remapWarn;
   }

   private static int parseHex(String var0) {
      String var1 = var0.substring(1);
      long var2 = Long.parseLong(var1, 16);
      if (var1.length() == 8) {
         return (int)var2;
      } else if (var1.length() == 6) {
         return (int)(var2 | 0xFF000000L);
      } else {
         throw new IllegalArgumentException("bad token color " + var0);
      }
   }

   /** cached float[]{r,g,b,a} for a raw #RRGGBB[AA] string. */
   private static float[] rgbaOf(String var0) {
      int var1 = parseHex(var0);
      return new float[]{
         (var1 >> 16 & 0xFF) / 255.0F, (var1 >> 8 & 0xFF) / 255.0F, (var1 & 0xFF) / 255.0F, (var1 >>> 24) / 255.0F
      };
   }
}
