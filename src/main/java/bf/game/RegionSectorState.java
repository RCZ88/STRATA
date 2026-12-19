package bf.game;

import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class RegionSectorState {
   private final List<RegionSectorState.Sector> sectors = new ArrayList<>();

   private RegionSectorState() {
   }

   public static RegionSectorState load() {
      RegionSectorState var0 = new RegionSectorState();

      try (InputStream var1 = RegionSectorState.class.getResourceAsStream("/worldgen/sectors.json")) {
         if (var1 == null) {
            throw new IllegalStateException("sectors.json missing from classpath");
         }

         JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

         for (JsonElement var4 : var2.getAsJsonArray("sectors")) {
            JsonObject var5 = var4.getAsJsonObject();
            RegionSectorState.Sector var6 = new RegionSectorState.Sector();
            var6.id = var5.get("id").getAsString();
            var6.name = var5.has("name") ? var5.get("name").getAsString() : var6.id;
            var6.stratum = var5.get("stratum").getAsInt();
            JsonArray var7 = var5.getAsJsonArray("thetaDeg");
            var6.thetaMin = var7.get(0).getAsDouble();
            var6.thetaMax = var7.get(1).getAsDouble();
            if (var5.has("waterLevelDefault")) {
               var6.waterLevelDefault = var5.get("waterLevelDefault").getAsInt();
            }

            if (var5.has("drainTarget")) {
               var6.drainTarget = var5.get("drainTarget").getAsInt();
            }

            var0.sectors.add(var6);
         }
      } catch (Exception var10) {
         System.err.println("[sectors] JSON failed: " + var10);
      }

      return var0;
   }

   public int count() {
      return this.sectors.size();
   }

   public List<RegionSectorState.Sector> all() {
      return this.sectors;
   }

   public RegionSectorState.Sector sector(String var1) {
      for (RegionSectorState.Sector var3 : this.sectors) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public List<RegionSectorState.Sector> sectorsof(int var1) {
      ArrayList var2 = new ArrayList();

      for (RegionSectorState.Sector var4 : this.sectors) {
         if (var4.stratum == var1) {
            var2.add(var4);
         }
      }

      return var2;
   }

   public RegionSectorState.Sector sectorAt(StrataLayout var1, int var2, int var3) {
      int var4 = var1.stratumAt(var2, var3);
      double var5 = Math.toDegrees(Math.atan2((double)var3, (double)var2));
      List<RegionSectorState.Sector> var7 = this.sectorsof(var4);
      if (var7.isEmpty()) {
         return null;
      } else {
         for (RegionSectorState.Sector var9 : var7) {
            if (inWedge(var9, var5)) {
               return var9;
            }
         }

         return (RegionSectorState.Sector)var7.get(0);
      }
   }

   private static boolean inWedge(RegionSectorState.Sector var0, double var1) {
      double var3 = (var1 % 360.0 + 360.0) % 360.0;
      return var0.thetaMin <= var0.thetaMax ? var3 >= var0.thetaMin && var3 < var0.thetaMax : var3 >= var0.thetaMin || var3 < var0.thetaMax;
   }

   public static String key(String var0, String var1) {
      return "sector." + var0 + "." + var1;
   }

   public boolean powered(WorldStateLedger var1, String var2) {
      return var1.getBool(key(var2, "powered"));
   }

   public void setPowered(WorldStateLedger var1, String var2, boolean var3) {
      var1.setBool(key(var2, "powered"), var3);
   }

   public boolean reclaimed(WorldStateLedger var1, String var2) {
      return var1.getBool(key(var2, "reclaimed"));
   }

   public void setReclaimed(WorldStateLedger var1, String var2, boolean var3) {
      var1.setBool(key(var2, "reclaimed"), var3);
   }

   public boolean bossDefeated(WorldStateLedger var1, String var2) {
      return var1.getBool(key(var2, "bossDefeated"));
   }

   public void setBossDefeated(WorldStateLedger var1, String var2, boolean var3) {
      var1.setBool(key(var2, "bossDefeated"), var3);
   }

   public Integer waterLevelOverride(WorldStateLedger var1, String var2) {
      return var1.has(key(var2, "waterLevel")) ? var1.getInt(key(var2, "waterLevel"), 62) : null;
   }

   public void setWaterLevel(WorldStateLedger var1, String var2, int var3) {
      var1.setInt(key(var2, "waterLevel"), var3);
   }

   public int waterLevelAt(StrataLayout var1, WorldStateLedger var2, int var3, int var4) {
      RegionSectorState.Sector var5 = this.sectorAt(var1, var3, var4);
      if (var5 == null) {
         return 62;
      } else {
         Integer var6 = this.waterLevelOverride(var2, var5.id);
         return var6 == null ? var5.waterLevelDefault : var6;
      }
   }

   public static final class Sector {
      public String id;
      public String name;
      public int stratum;
      public double thetaMin;
      public double thetaMax;
      public int waterLevelDefault = 62;
      public int drainTarget = -1;
   }
}
