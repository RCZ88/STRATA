package bf.game;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class WeaponMk {
   private static final List<WeaponMk.Def> DEFS = new ArrayList<>();
   private static final Map<String, WeaponMk.Def> BY_KEY = new HashMap<>();
   private static boolean loaded;
   public static final String[] MK_LABELS = new String[]{
      "MK I - SALVAGED CORE", "MK II - MECHANICAL RIG", "MK III - STRATUM OVERDRIVE", "MK IV - LATHE REFORGE SPLIT"
   };
   public static final float[] MK_MULT = new float[]{1.0F, 1.15F, 1.3F, 1.5F};

   public static synchronized void ensureLoaded() {
      if (!loaded) {
         loaded = true;

         try {
            try (InputStream var0 = WeaponMk.class.getResourceAsStream("/weapons.json")) {
               if (var0 != null) {
                  JsonObject var1 = (JsonObject)new Gson().fromJson(new String(var0.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

                  for (JsonElement var3 : var1.getAsJsonArray("weapons")) {
                     JsonObject var4 = var3.getAsJsonObject();
                     WeaponMk.Def var5 = new WeaponMk.Def();
                     var5.key = var4.get("key").getAsString();
                     var5.name = var4.has("name") ? var4.get("name").getAsString() : var5.key;
                     var5.stratum = var4.has("stratum") ? var4.get("stratum").getAsString() : "";
                     var5.verb = var4.has("verb") ? var4.get("verb").getAsString() : "";
                     var5.projectile = var4.has("projectile") ? var4.get("projectile").getAsString() : "";
                     var5.maxDurability = var4.has("maxDurability") ? var4.get("maxDurability").getAsInt() : 300;
                     var5.paintBase = var4.has("paintBase") ? var4.get("paintBase").getAsString() : var5.paintBase;
                     var5.paintAccent = var4.has("paintAccent") ? var4.get("paintAccent").getAsString() : var5.paintAccent;
                     if (var4.has("weapon")) {
                        JsonObject var6 = var4.getAsJsonObject("weapon");
                        var5.damage = var6.get("damage").getAsFloat();
                        var5.poiseDamage = var6.get("poiseDamage").getAsFloat();
                        var5.staminaCost = var6.has("staminaCost") ? var6.get("staminaCost").getAsFloat() : 10.0F;
                        var5.reach = var6.has("reach") ? var6.get("reach").getAsFloat() : 3.4F;
                        var5.critRate = var6.has("critRate") ? var6.get("critRate").getAsFloat() : 0.05F;
                        var5.critDmg = var6.has("critDmg") ? var6.get("critDmg").getAsFloat() : 0.5F;
                     }

                     if (var4.has("mk2")) {
                        JsonObject var10 = var4.getAsJsonObject("mk2");
                        var5.mk2Socket = var10.has("socket") ? var10.get("socket").getAsString() : "";
                        var5.mk2Unlock = var10.has("unlock") ? var10.get("unlock").getAsString() : "";
                     }

                     if (var4.has("mk3")) {
                        JsonObject var11 = var4.getAsJsonObject("mk3");
                        var5.mk3Socket = var11.has("socket") ? var11.get("socket").getAsString() : "";
                        var5.mk3Unlock = var11.has("unlock") ? var11.get("unlock").getAsString() : "";
                     }

                     if (var4.has("mk4")) {
                        JsonObject var12 = var4.getAsJsonObject("mk4");
                        var5.mk4A = var12.has("branchA") ? var12.get("branchA").getAsString() : "";
                        var5.mk4B = var12.has("branchB") ? var12.get("branchB").getAsString() : "";
                     }

                     // v5.9.1 PHASE 2: release gating - only the 3 canon head
                     // families ship in 1.0; the rest (and every mk4 branch)
                     // are post-1.0.
                     var5.release = var4.has("release") ? var4.get("release").getAsString() : "1.0";
                     var5.release10 = "1.0".equals(var5.release);

                     DEFS.add(var5);
                     BY_KEY.put(var5.key, var5);
                  }

                  System.out.println("[weapons] STRATA catalog loaded: " + DEFS.size() + " weapons (weapons.json)");
                  return;
               }
            }
         } catch (Exception var9) {
            System.err.println("[weapons] catalog unavailable (items.json weapons stand): " + var9);
         }
      }
   }

   public static List<WeaponMk.Def> all() {
      ensureLoaded();
      return DEFS;
   }

   /** v5.9.1: only the 3 canon 1.0 head families (CUTTER/PIKE/MAUL at MK I-III). */
   public static List<WeaponMk.Def> released10() {
      ensureLoaded();
        ArrayList<WeaponMk.Def> var0 = new ArrayList<>();
        for (WeaponMk.Def var1 : DEFS) {
            if (var1.release10) {
                var0.add(var1);
            }
        }
        return var0;
   }

   public static WeaponMk.Def forKey(String var0) {
      ensureLoaded();
      return BY_KEY.get(var0.toLowerCase());
   }

   public static int count() {
      ensureLoaded();
      return DEFS.size();
   }

   public static WeaponMk.Def forItem(int var0) {
      ensureLoaded();
      if (var0 > 0 && !BY_KEY.isEmpty()) {
         String var1 = ItemRegistry.get().key(var0);
         return var1 != null && !var1.isEmpty() ? BY_KEY.get(var1) : null;
      } else {
         return null;
      }
   }

   public static float mkMult(int var0) {
      return MK_MULT[Math.clamp((long)var0, 0, 3)];
   }

   public static String nextUnlock(WeaponMk.Def var0, int var1) {
      if (var0 == null) {
         return null;
      } else {
         return switch (var1) {
            case 1 -> var0.mk2Unlock.isEmpty() ? null : var0.mk2Unlock;
            case 2 -> var0.mk3Unlock.isEmpty() ? null : var0.mk3Unlock;
            case 3 -> var0.mk4A.isEmpty() && var0.mk4B.isEmpty() ? null : var0.mk4A + " / " + var0.mk4B;
            default -> null;
         };
      }
   }

   public static final class Def {
      public String key = "";
      public String name = "";
      public String stratum = "";
      public String verb = "";
      public String projectile = "";
      public int maxDurability = 300;
      public float damage;
      public float poiseDamage;
      public float staminaCost = 10.0F;
      public float reach = 3.4F;
      public float critRate = 0.05F;
      public float critDmg = 0.5F;
      public String paintBase = "#8a8a8a";
      public String paintAccent = "#5a5a5a";
      public String mk2Socket = "";
      public String mk2Unlock = "";
      public String mk3Socket = "";
      public String mk3Unlock = "";
      public String mk4A = "";
      public String mk4B = "";
      public int itemId = -1;
      /** v5.9.1: "1.0" or "post1.0" (weapons.json release tag). */
      public String release = "1.0";
      public boolean release10 = true;
   }
}
