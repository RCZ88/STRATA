package bf.world;

import bf.entity.BoxmodelMob;
import bf.util.Rng;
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

/** STRATA 1.0 Phase 5: stamps the 23 shipped-but-never-placed narrative props
 * (clock_1740, kaelen_beacon, relay_console, loom_mark_plaque, evac_tram_car,
 * conclave_lamp_post, ...) at fixed story anchors. Anchors come from
 * worldgen/macro_sites.json (fixed polar coordinates - seed-independent); each
 * prop materializes when its chunk generates, then renders as a static
 * boxmodel entity with materialBlockKey-resolved art. Swapping any prop's
 * boxmodel later needs zero code change. */
public final class PropPlacer {
   private static volatile Map<String, double[]> SITE_ANCHORS;
   private final List<PropDef> defs = new ArrayList<>();
   private final List<PropEntity> props = new ArrayList<>();
   private World world;
   private double hubX;
   private double hubZ;
   private int ensureCd;
   public boolean loaded;

   public static final class PropDef {
      public final String model;
      public final String site;
      public final int[] offset;
      public final int yaw;
      public final String note;

      PropDef(String model, String site, int[] offset, int yaw, String note) {
         this.model = model;
         this.site = site;
         this.offset = offset;
         this.yaw = yaw;
         this.note = note;
      }
   }

   /** static narrative prop entity - no AI, never moves, never dies */
   public static final class PropEntity extends BoxmodelMob {
      public final String propModel;
      public final String note;
      private final float propYaw;

      public PropEntity(String model, String note, double x, double y, double z, int yawDeg, Rng rng) {
         super(bf.entity.Mob.Kind.NPC, x, y, z, rng);
         this.propModel = model;
         this.note = note;
         this.propYaw = (float)Math.toRadians(yawDeg);
         this.yaw = this.propYaw;
         this.pyaw = this.propYaw;
      }

      @Override
      public String modelKey() {
         return this.propModel;
      }

      @Override
      public float renderScale() {
         return 1.0F;
      }

      @Override
      public void mobTick(bf.world.World var1, double var2, double var4, double var6, boolean var8) {
         this.snapshotPose();
         this.age++;
         this.alive = !this.dead;
      }

      @Override
      public void hurt(double var1, double var3, double var5) {
      }

      @Override
      public void hurt(double var1, double var3, double var5, double var7) {
      }

      @Override
      protected String primaryClip() {
         return "";
      }
   }

   public PropPlacer() {
      try {
         java.io.Reader var1 = open("/story/props.json");
         if (var1 != null) {
            JsonObject var2 = JsonParser.parseReader(var1).getAsJsonObject();
            var1.close();
            JsonArray var3 = var2.getAsJsonArray("props");

            for (int var4 = 0; var4 < var3.size(); var4++) {
               JsonObject var5 = var3.get(var4).getAsJsonObject();
               JsonArray var6 = var5.getAsJsonArray("offset");
               this.defs.add(
                  new PropDef(
                     var5.get("model").getAsString(),
                     var5.get("site").getAsString(),
                     new int[]{var6.get(0).getAsInt(), var6.get(1).getAsInt()},
                     var5.has("yaw") ? var5.get("yaw").getAsInt() : 0,
                     var5.has("note") ? var5.get("note").getAsString() : ""
                  )
               );
            }

            this.loaded = true;
         }
      } catch (Exception var7) {
         System.err.println("[props] failed to load story/props.json: " + var7);
      }
   }

   private static java.io.Reader open(String var0) throws Exception {
      Path var1 = Path.of("src", "main", "resources", var0.substring(1));
      if (Files.exists(var1)) {
         return Files.newBufferedReader(var1, StandardCharsets.UTF_8);
      } else {
         var1 = Path.of("resources", var0.substring(1));
         if (Files.exists(var1)) {
            return Files.newBufferedReader(var1, StandardCharsets.UTF_8);
         }
      }

      InputStream var2 = PropPlacer.class.getResourceAsStream(var0);
      return var2 == null ? null : new InputStreamReader(var2, StandardCharsets.UTF_8);
   }

   /** macro-site anchor from macro_sites.json (fixed polar [radius, theta-deg]) */
   public static double[] siteAnchor(String var0) {
      Map<String, double[]> var1 = SITE_ANCHORS;
      if (var1 == null) {
         var1 = loadAnchors();
         SITE_ANCHORS = var1;
      }

      return var1.get(var0);
   }

   private static Map<String, double[]> loadAnchors() {
      Map<String, double[]> var0 = new HashMap<>();

      try {
         java.io.Reader var1 = null;

         try {
            Path var2 = Path.of("src", "main", "resources", "worldgen", "macro_sites.json");
            if (Files.exists(var2)) {
               var1 = Files.newBufferedReader(var2, StandardCharsets.UTF_8);
            }
         } catch (Exception var6) {
         }

         if (var1 == null) {
            InputStream var3 = PropPlacer.class.getResourceAsStream("/worldgen/macro_sites.json");
            if (var3 != null) {
               var1 = new InputStreamReader(var3, StandardCharsets.UTF_8);
            }
         }

         if (var1 != null) {
            JsonObject var4 = JsonParser.parseReader(var1).getAsJsonObject();
            var1.close();

            for (JsonElement var5 : var4.getAsJsonArray("sites")) {
               JsonObject var6x = var5.getAsJsonObject();
               JsonArray var7 = var6x.getAsJsonArray("polar");
               double var8 = var7.get(0).getAsDouble();
               double var10 = Math.toRadians(var7.get(1).getAsDouble());
               var0.put(var6x.get("id").getAsString(), new double[]{var8 * Math.cos(var10), var8 * Math.sin(var10)});
            }
         }
      } catch (Exception var12) {
         System.err.println("[props] macro site anchors unavailable: " + var12);
      }

      return var0;
   }

   public void attach(World world, double hubX, double hubZ) {
      this.world = world;
      this.hubX = hubX;
      this.hubZ = hubZ;
      this.props.clear();
   }

   public List<PropEntity> props() {
      return this.props;
   }

   public List<PropDef> defs() {
      return this.defs;
   }

   /** lazy materialization: a prop appears once its chunk has generated */
   public void ensurePlaced() {
      if (this.world == null) {
         return;
      }

      for (PropDef var1 : this.defs) {
         if (this.find(var1.model) != null) {
            continue;
         }

         double[] var2 = "hub".equals(var1.site) ? new double[]{this.hubX, this.hubZ} : siteAnchor(var1.site);
         if (var2 == null) {
            continue;
         }

         double var3 = var2[0] + var1.offset[0];
         double var5 = var2[1] + var1.offset[1];
         if (this.world.chunkAt((int)Math.floor(var3), (int)Math.floor(var5)) == null) {
            continue;
         }

         double var7 = -1.0;
         int var9 = (int)Math.floor(var3);
         int var10 = (int)Math.floor(var5);

         for (int var11 = 200; var11 > 4 && var7 < 0.0; var11--) {
            if (this.world.getBlock(var9, var11, var10) != 0) {
               var7 = var11;
            }
         }

         if (var7 < 0.0) {
            continue;
         }

         this.props.add(new PropEntity(var1.model, var1.note, var3 + 0.5, var7 + 1.0, var5 + 0.5, var1.yaw, new Rng(1L)));
      }
   }

   public void tick() {
      if (--this.ensureCd <= 0) {
         this.ensureCd = 20;
         this.ensurePlaced();
      }
   }

   public PropEntity find(String var1) {
      for (PropEntity var3 : this.props) {
         if (var3.propModel.equals(var1)) {
            return var3;
         }
      }

      return null;
   }
}
