package bf.world;

import bf.game.Blocks;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** STRATA 1.0 Phase 6: the arena lock. When a boss engages at a registered
 * arena, a resonance-locked barrier ring (unbreakable plating) seals the
 * perimeter; the ring reopens when the boss dies or the player does (full
 * reset - the boss re-engages on the next approach until beaten). Only air
 * cells are stamped, so the arena itself is never scarred. */
public final class BossArenaController {
   private static volatile Map<String, ArenaDef> ARENAS;
   private final List<long[]> stamped = new ArrayList<>();
   private final List<Integer> prevBlocks = new ArrayList<>();
   private String lockedBossId;
   private int cx;
   private int cy;
   private int cz;

   public static final class ArenaDef {
      public final String bossId;
      public final int radius;
      public final String toast;

      ArenaDef(String bossId, int radius, String toast) {
         this.bossId = bossId;
         this.radius = radius;
         this.toast = toast;
      }
   }

   public boolean isLocked() {
      return this.lockedBossId != null;
   }

   public String lockedBoss() {
      return this.lockedBossId;
   }

   public int stampedCount() {
      return this.stamped.size();
   }

   public static Map<String, ArenaDef> arenas() {
      Map<String, ArenaDef> var0 = ARENAS;
      if (var0 == null) {
         var0 = load();
         ARENAS = var0;
      }

      return var0;
   }

   private static Map<String, ArenaDef> load() {
      Map<String, ArenaDef> var0 = new HashMap<>();

      try {
         java.io.Reader var1 = null;
         Path var2 = Path.of("worldgen", "arenas.json");
         if (Files.exists(var2)) {
            var1 = Files.newBufferedReader(var2, StandardCharsets.UTF_8);
         } else {
            var2 = Path.of("src", "main", "resources", "worldgen", "arenas.json");
            if (Files.exists(var2)) {
               var1 = Files.newBufferedReader(var2, StandardCharsets.UTF_8);
            }
         }

         if (var1 == null) {
            InputStream var3 = BossArenaController.class.getResourceAsStream("/worldgen/arenas.json");
            if (var3 != null) {
               var1 = new InputStreamReader(var3, StandardCharsets.UTF_8);
            }
         }

         if (var1 != null) {
            JsonObject var4 = JsonParser.parseReader(var1).getAsJsonObject();
            var1.close();

            for (JsonElement var5 : var4.getAsJsonArray("arenas")) {
               JsonObject var6 = var5.getAsJsonObject();
               String var7 = var6.get("bossId").getAsString();
               var0.put(var7, new ArenaDef(var7, var6.has("radius") ? var6.get("radius").getAsInt() : 13, var6.has("toast") ? var6.get("toast").getAsString() : null));
            }
         }
      } catch (Exception var8) {
         System.err.println("[arena] failed to load arenas.json: " + var8);
      }

      return var0;
   }

   /** inverse of ElectricalSystem.key (private there): x<<38 ^ z<<12 ^ y with
    * the same 26/26/12-bit masks. */
   private static int[] unpackKey(long var0) {
      int var2 = (int)(var0 >> 38 & 67108863L);
      int var3 = (int)(var0 >> 12 & 67108863L);
      int var4 = (int)(var0 & 4095L);
      return new int[]{sign26(var2), var4, sign26(var3)};
   }

   private static int sign26(int var0) {
      return var0 >= 33554432 ? var0 - 67108864 : var0;
   }

   /** seal the arena perimeter with the barrier ring */
   public boolean lock(World var1, String var2, int var3, int var4, int var5) {
      if (this.lockedBossId != null) {
         return false;
      } else {
         ArenaDef var6 = arenas().get(var2);
         if (var6 == null) {
            return false;
         } else {
            this.lockedBossId = var2;
            this.cx = var3;
            this.cy = var4;
            this.cz = var5;
            int var7 = var6.radius;
            int var8 = 3;

            for (int var9 = 0; var9 < 64; var9++) {
               double var10 = Math.PI * 2.0 * (double)var9 / 64.0;
               int var12 = var3 + (int)Math.round(Math.cos(var10) * (double)var7);
               int var13 = var5 + (int)Math.round(Math.sin(var10) * (double)var7);

               for (int var14 = 0; var14 < var8; var14++) {
                  int var15 = var4 + var14;
                  int var16 = var1.getBlock(var12, var15, var13);
                  if (var16 == 0) {
                     var1.setBlock(var12, var15, var13, 109, true);
                     this.stamped.add(new long[]{ElectricalSystem.key(var12, var15, var13)});
                     this.prevBlocks.add(var16);
                  }
               }
            }

            return true;
         }
      }
   }

   /** reopen: restore every stamped cell to air (only air was taken) */
   public boolean unlock(World var1) {
      if (this.lockedBossId == null) {
         return false;
      } else {
         for (int var2 = 0; var2 < this.stamped.size(); var2++) {
            long var3 = this.stamped.get(var2)[0];
            int[] var5 = unpackKey(var3);
            if (var1.getBlock(var5[0], var5[1], var5[2]) == 109) {
               var1.setBlock(var5[0], var5[1], var5[2], 0, true);
            }
         }

         this.stamped.clear();
         this.prevBlocks.clear();
         this.lockedBossId = null;
         return true;
      }
   }
}
