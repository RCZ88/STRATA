package bf.world;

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
import java.util.concurrent.ConcurrentHashMap;

/** STRATA 1.0 orbital loot pods (block 229). The pod id (1..10) is
 * deterministic from the world seed + position, so nothing about a pod ever
 * needs saving; the one-shot open state rides the existing poi.loot.* ledger
 * key. Pods 1-5 are standard resupply drops; pods 6-10 are the crashed
 * orbital_loot_pod_a125 variants (rig cell, charter lamp and the three canon
 * 1.0 weapon heads). */
public final class DropPodBlockEntity {
   public static final int BLOCK_ID = 229;
   public static final int POD_COUNT = 10;
   public final long pos;
   public final int x;
   public final int y;
   public final int z;
   public final int podId;
   public boolean opened;

   private static final Map<Long, DropPodBlockEntity> LIVE = new ConcurrentHashMap<>();
   private static volatile List<PodDef> POD_DEFS;
   private static volatile long cachedSeed = Long.MIN_VALUE;

   public static final class PodDef {
      public final int id;
      public final String name;
      public final String model;
      public final float rigBattery;
      public final List<String[]> drops;

      PodDef(int id, String name, String model, float rigBattery, List<String[]> drops) {
         this.id = id;
         this.name = name;
         this.model = model;
         this.rigBattery = rigBattery;
         this.drops = drops;
      }
   }

   private DropPodBlockEntity(long pos, int x, int y, int z, int podId) {
      this.pos = pos;
      this.x = x;
      this.y = y;
      this.z = z;
      this.podId = podId;
   }

   /** deterministic pod id for a world position: 1..10, stable across saves */
   public static int podIdFor(long worldSeed, int x, int y, int z) {
      long var5 = worldSeed ^ (long)x * 73856093L ^ (long)y * 19349663L ^ (long)z * 83492791L;
      var5 ^= var5 >>> 29;
      var5 *= 2654435761L;
      var5 ^= var5 >>> 32;
      return (int)Math.floorMod(var5, 10L) + 1;
   }

   /** get-or-create the pod entity at a position (BlockEntity pattern). */
   public static DropPodBlockEntity at(long worldSeed, int x, int y, int z) {
      long var5 = ElectricalSystem.key(x, y, z);
      DropPodBlockEntity var7 = LIVE.get(var5);
      if (var7 == null) {
         var7 = new DropPodBlockEntity(var5, x, y, z, podIdFor(worldSeed, x, y, z));
         DropPodBlockEntity var8 = LIVE.putIfAbsent(var5, var7);
         if (var8 != null) {
            var7 = var8;
         }
      }

      return var7;
   }

   /** headless/test hook: clear the live cache between worlds */
   public static void resetCache() {
      LIVE.clear();
   }

   public static int liveCount() {
      return LIVE.size();
   }

   public PodDef def() {
      return def(this.podId);
   }

   public static PodDef def(int podId) {
      for (PodDef var4 : defs()) {
         if (var4.id == podId) {
            return var4;
         }
      }

      return null;
   }

   public static List<PodDef> defs() {
      List<PodDef> var0 = POD_DEFS;
      if (var0 == null) {
         synchronized (DropPodBlockEntity.class) {
            var0 = POD_DEFS;
            if (var0 == null) {
               var0 = load();
               POD_DEFS = var0;
            }
         }
      }

      return var0;
   }

   private static List<PodDef> load() {
      ArrayList<PodDef> var0 = new ArrayList<>();

      try {
         java.io.Reader var1 = open();
         if (var1 != null) {
            JsonObject var2 = JsonParser.parseReader(var1).getAsJsonObject();
            var1.close();
            if (var2.has("pods")) {
               JsonArray var3 = var2.getAsJsonArray("pods");

               for (int var4 = 0; var4 < var3.size(); var4++) {
                  JsonObject var5 = var3.get(var4).getAsJsonObject();
                  List<String[]> var6 = new ArrayList<>();
                  if (var5.has("drops")) {
                     for (JsonElement var7 : var5.getAsJsonArray("drops")) {
                        JsonObject var8 = var7.getAsJsonObject();
                        var6.add(new String[]{var8.get("item").getAsString(), var8.get("count").getAsString()});
                     }
                  }

                  var0.add(
                     new PodDef(
                        var5.get("id").getAsInt(),
                        var5.has("name") ? var5.get("name").getAsString() : "ORBITAL POD",
                        var5.has("model") ? var5.get("model").getAsString() : "orbital_loot_pod",
                        var5.has("rigBattery") ? var5.get("rigBattery").getAsFloat() : 0.0F,
                        var6
                     )
                  );
               }
            }
         }
      } catch (Exception var9) {
         System.err.println("[droppods] failed to load drop_pods.json: " + var9);
      }

      if (var0.isEmpty()) {
         ArrayList<String[]> var10 = new ArrayList<>();
         var10.add(new String[]{"strata_core", "1"});
         var0.add(new PodDef(1, "SALVAGE POD", "orbital_loot_pod", 0.0F, var10));
      }

      return var0;
   }

   private static java.io.Reader open() throws Exception {
      Path var0 = Path.of("worldgen", "drop_pods.json");
      if (Files.exists(var0)) {
         return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
      } else {
         var0 = Path.of("src", "main", "resources", "worldgen", "drop_pods.json");
         if (Files.exists(var0)) {
            return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
         } else {
            var0 = Path.of("resources", "worldgen", "drop_pods.json");
            if (Files.exists(var0)) {
               return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
            }
         }
      }

      InputStream var1 = DropPodBlockEntity.class.getResourceAsStream("/worldgen/drop_pods.json");
      return var1 == null ? null : new InputStreamReader(var1, StandardCharsets.UTF_8);
   }

   /** boxmodel for a pod id (pods 6-10 are the crashed a125 hull) */
   public static String modelFor(int podId) {
      PodDef var1 = def(podId);
      return var1 != null ? var1.model : "orbital_loot_pod";
   }

   /** kit-cell variant stamp for a pod id (used as the 6-bit orient) */
   public static int variantFor(int podId) {
      return Math.max(1, Math.min(10, podId));
   }
}
