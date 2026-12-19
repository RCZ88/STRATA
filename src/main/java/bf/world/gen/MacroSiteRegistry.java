package bf.world.gen;

import bf.util.Rng;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class MacroSiteRegistry {
   private final long seed;
   private final List<MacroSiteRegistry.ReservedSite> sites = new ArrayList<>();
   private final List<MacroSiteRegistry.ReservedSite> sumps = new ArrayList<>();
   private final List<MacroSiteRegistry.CampSocket> campSockets = new ArrayList<>();

   private MacroSiteRegistry(long var1) {
      this.seed = var1;
   }

   public static MacroSiteRegistry load(long var0) {
      MacroSiteRegistry var2 = new MacroSiteRegistry(var0);

      try (InputStream var3 = MacroSiteRegistry.class.getResourceAsStream("/worldgen/macro_sites.json")) {
         if (var3 == null) {
            throw new IllegalStateException("macro_sites.json missing from classpath");
         }

         JsonObject var4 = (JsonObject)new Gson().fromJson(new String(var3.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

         for (JsonElement var6 : var4.getAsJsonArray("sites")) {
            var2.sites.add(parseSite(var6.getAsJsonObject()));
         }

         for (JsonElement var17 : var4.getAsJsonArray("sumps")) {
            MacroSiteRegistry.ReservedSite var7 = parseSite(var17.getAsJsonObject());
            var7.type = "sump";
            var7.profile = "sump_cylinder";
            var2.sumps.add(var7);
         }

         for (JsonElement var18 : var4.getAsJsonArray("campSockets")) {
            var2.addCampSockets(var18.getAsJsonObject());
         }
      } catch (Exception var11) {
         System.err.println("[macro-sites] registry JSON failed: " + var11);
      }

      for (MacroSiteRegistry.ReservedSite var13 : allOf(var2)) {
         double var16 = var13.cx;
         double var19 = Math.toRadians(var13.cz);
         var13.cx = Math.cos(var19) * var16;
         var13.cz = Math.sin(var19) * var16;
      }

      return var2;
   }

   private static List<MacroSiteRegistry.ReservedSite> allOf(MacroSiteRegistry var0) {
      ArrayList var1 = new ArrayList<>(var0.sites);
      var1.addAll(var0.sumps);
      return var1;
   }

   private static MacroSiteRegistry.ReservedSite parseSite(JsonObject var0) {
      MacroSiteRegistry.ReservedSite var1 = new MacroSiteRegistry.ReservedSite();
      var1.id = var0.has("id") ? var0.get("id").getAsString() : "site";
      var1.type = var0.has("type") ? var0.get("type").getAsString() : "macro_landmark";
      var1.stratum = var0.has("stratum") ? var0.get("stratum").getAsInt() : 1;
      JsonArray var2 = var0.has("polar") ? var0.getAsJsonArray("polar") : null;
      if (var2 != null && var2.size() == 2) {
         var1.cx = var2.get(0).getAsDouble();
         var1.cz = var2.get(1).getAsDouble();
      } else {
         var1.cx = 0.0;
         var1.cz = 0.0;
      }

      var1.radius = var0.has("radius") ? var0.get("radius").getAsDouble() : 64.0;
      var1.padY = var0.has("padY") ? var0.get("padY").getAsInt() : 64;
      var1.profile = var0.has("profile") ? var0.get("profile").getAsString() : "flat_pad";
      var1.skirt = var0.has("skirt") ? var0.get("skirt").getAsDouble() : 32.0;
      var1.campaign = var0.has("campaign") ? var0.get("campaign").getAsString() : "";
      var1.floorY = var0.has("floorY") ? var0.get("floorY").getAsDouble() : 20.0;
      var1.ledgeStep = var0.has("ledgeStep") ? var0.get("ledgeStep").getAsDouble() : 18.0;
      if (var0.has("anchorSockets")) {
         for (JsonElement var4 : var0.getAsJsonArray("anchorSockets")) {
            var1.anchorSockets.add(var4.getAsString());
         }
      }

      return var1;
   }

   private void addCampSockets(JsonObject var1) {
      int var2 = var1.get("stratum").getAsInt();
      int var3 = var1.get("count").getAsInt();
      double var4 = var1.get("radiusMin").getAsDouble();
      double var6 = var1.get("radiusMax").getAsDouble();
      ArrayList var8 = new ArrayList();

      for (JsonElement var10 : var1.getAsJsonArray("structures")) {
         var8.add(var10.getAsString());
      }

      for (int var16 = 0; var16 < var3; var16++) {
         Rng var17 = Rng.seed2(this.seed, 20859, var2 * 1000 + var16, 0);
         double var11 = var17.nextDouble() * Math.PI * 2.0;
         double var13 = var4 + var17.nextDouble() * (var6 - var4);
         MacroSiteRegistry.CampSocket var15 = new MacroSiteRegistry.CampSocket();
         var15.stratum = var2;
         var15.cx = Math.cos(var11) * var13;
         var15.cz = Math.sin(var11) * var13;
         var15.radius = 20.0 + var17.nextDouble() * 8.0;
         var15.structure = var8.isEmpty() ? "raider_camp_outpost" : (String)var8.get(Math.floorMod(var17.nextInt(), var8.size()));
         this.campSockets.add(var15);
      }
   }

   public List<MacroSiteRegistry.ReservedSite> sites() {
      return this.sites;
   }

   public List<MacroSiteRegistry.ReservedSite> sumps() {
      return this.sumps;
   }

   public List<MacroSiteRegistry.CampSocket> campSockets() {
      return this.campSockets;
   }

   public List<MacroSiteRegistry.CampSocket> campSockets(int var1) {
      ArrayList var2 = new ArrayList();

      for (MacroSiteRegistry.CampSocket var4 : this.campSockets) {
         if (var4.stratum == var1) {
            var2.add(var4);
         }
      }

      return var2;
   }

   public MacroSiteRegistry.ReservedSite site(String var1) {
      for (MacroSiteRegistry.ReservedSite var3 : this.sites) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      for (MacroSiteRegistry.ReservedSite var5 : this.sumps) {
         if (var5.id.equals(var1)) {
            return var5;
         }
      }

      return null;
   }

   public int count() {
      return this.sites.size() + this.sumps.size();
   }

   /** v5.9.1 TERRAIN LAW: this used to blend terrain toward fixed pad heights
    * under every macro site ("the ground changing for the buildings"). It is
    * now a hard IDENTITY - terrain is pure nature, and the prefabs anchor to
    * the natural surface instead (MacroPrefabStamper.anchorY). Kept only so
    * old call sites and the HeadlessTest terrain-law pins stay linked. */
   public double carve(int var1, int var2, double var3) {
      return var3;
   }

   private double padTarget(MacroSiteRegistry.ReservedSite var1, double var2) {
      String var4 = var1.profile;
      byte var5 = -1;
      switch (var4.hashCode()) {
         case -551537840:
            if (var4.equals("sump_cylinder")) {
               var5 = 0;
            }
         default:
            switch (var5) {
               case 0:
                  int var6 = (int)Math.min(var1.radius, var2 / var1.ledgeStep);
                  return Math.clamp(var1.floorY + (double)var6 * 3.0, 8.0, 190.0);
               default:
                  return (double)Math.clamp((long)var1.padY, 8, 190);
            }
      }
   }

   public boolean reservedNear(int var1, int var2, int var3) {
      for (MacroSiteRegistry.ReservedSite var6 : allOf(this)) {
         double var7 = var6.radius + var6.skirt + (double)var3 * 0.5;
         if (Math.hypot((double)var1 - var6.cx, (double)var2 - var6.cz) < var7) {
            return true;
         }
      }

      return false;
   }

   public double[] nearestSiteCenter(int var1, int var2) {
      MacroSiteRegistry.ReservedSite var3 = null;
      double var4 = Double.MAX_VALUE;

      for (MacroSiteRegistry.ReservedSite var8 : allOf(this)) {
         double var9 = Math.hypot((double)var1 - var8.cx, (double)var2 - var8.cz);
         if (var9 < var4) {
            var4 = var9;
            var3 = var8;
         }
      }

      return var3 == null ? new double[]{0.0, 0.0} : new double[]{var3.cx, var3.cz};
   }

   private static double ss(double var0, double var2, double var4) {
      double var6 = Math.clamp((var4 - var0) / (var2 - var0), 0.0, 1.0);
      return var6 * var6 * (3.0 - 2.0 * var6);
   }

   private static double lerp(double var0, double var2, double var4) {
      return var0 + (var2 - var0) * var4;
   }

   public static final class CampSocket {
      public int stratum;
      public double cx;
      public double cz;
      public double radius;
      public String structure;
   }

   public static final class ReservedSite {
      public String id = "";
      public String type = "macro_landmark";
      public String profile = "flat_pad";
      public String campaign = "";
      public int stratum = 1;
      public int padY = 64;
      public double cx;
      public double cz;
      public double radius = 64.0;
      public double skirt = 32.0;
      public double floorY = 20.0;
      public double ledgeStep = 18.0;
      public List<String> anchorSockets = new ArrayList<>();
   }
}
