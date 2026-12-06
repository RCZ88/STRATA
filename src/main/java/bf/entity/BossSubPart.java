package bf.entity;

import bf.gfx.DesignBridge;
import bf.world.World;
import bf.world.save.WorldStateLedger;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** STRATA 1.0 Phase 6: boss sub-parts. Every anchor boss carries a table of
 * destructible parts defined in bosses.json - auto-bound to the rig's named
 * bones (vine_1..5, cap_1..6, petal_u1..6...) with optional local offsets for
 * parts the rig doesn't name. Parts are separate HP pools: hits that land on a
 * live part damage the part, and only its keepThrough fraction reaches the
 * body (the vine plates' 80% DR). Destroyed parts unlock stagger windows,
 * expose weakpoints (lamp eye 2.5x, drum 2.5x) and strip the Leviathan's arc
 * halving. Solis-Zero's petals are melee-immune - only her own beam,
 * reflected off mirror panels, shatters them. */
public final class BossSubPart {
   public static final float STAGGER_ON_PART_BREAK = 80.0F;
   private static final Map<String, List<PartDef>> DEFS = new HashMap<>();
   private static volatile boolean loaded;

   public static final class PartDef {
      public final String name;
      public final String socket;
      public final float hp;
      public final float keepThrough;
      public final float radius;
      public final String weakpoint;
      public final float[] offset;
      public final boolean meleeImmune;
      public final boolean requiresAllDown;

      PartDef(String name, String socket, float hp, float keepThrough, float radius, String weakpoint, float[] offset,
              boolean meleeImmune, boolean requiresAllDown) {
         this.name = name;
         this.socket = socket;
         this.hp = hp;
         this.keepThrough = keepThrough;
         this.radius = radius;
         this.weakpoint = weakpoint;
         this.offset = offset;
         this.meleeImmune = meleeImmune;
         this.requiresAllDown = requiresAllDown;
      }
   }

   /** live per-boss state for one part */
   public static final class PartState {
      public final PartDef def;
      public float hp;
      public boolean down;

      PartState(PartDef def) {
         this.def = def;
         this.hp = def.hp;
      }
   }

   private BossSubPart() {
   }

   public static boolean hasParts(String bossId) {
      ensureLoaded();
      return DEFS.containsKey(bossId);
   }

   public static List<PartDef> defs(String bossId) {
      ensureLoaded();
      return DEFS.get(bossId);
   }

   /** attach the part table to a boss (idempotent per instance) */
   public static PartState[] attach(BoxmodelMob mob, String bossId) {
      ensureLoaded();
      List<PartDef> var2 = DEFS.get(bossId);
      if (var2 == null || var2.isEmpty()) {
         return null;
      } else {
         if (mob.subparts == null || mob.subparts.length != var2.size()) {
            PartState[] var3 = new PartState[var2.size()];

            for (int var4 = 0; var4 < var3.length; var4++) {
               var3[var4] = new PartState(var2.get(var4));
            }

            mob.subparts = var3;
         }

         return mob.subparts;
      }
   }

   public static int liveCount(BoxmodelMob var0) {
      if (var0.subparts == null) {
         return 0;
      } else {
         int var1 = 0;

         for (PartState var3 : var0.subparts) {
            if (!var3.down) {
               var1++;
            }
         }

         return var1;
      }
   }

   public static int partCount(BoxmodelMob var0) {
      return var0.subparts == null ? 0 : var0.subparts.length;
   }

   public static boolean gatesOpen(BoxmodelMob var0) {
      // parts with requiresAllDown only become hittable once every OTHER part is down
      if (var0.subparts == null) {
         return true;
      } else {
         for (PartState var2 : var0.subparts) {
            if (!var2.down && !var2.def.requiresAllDown) {
               return false;
            }
         }

         return true;
      }
   }

   /** Ophir: each live dorsal capacitor halves incoming ARC damage (0.5^live). */
   public static float arcDamageMultiplier(BoxmodelMob var0) {
      if (var0 instanceof OphirAbyssalLeviathan && var0.subparts != null) {
         int var1 = liveCount(var0);
         float var2 = 1.0F;

         for (int var3 = 0; var3 < var1; var3++) {
            var2 *= 0.5F;
         }

         return var2;
      } else {
         return 1.0F;
      }
   }

   /** world-space center of a part (bone socket, or bone + local offset). */
   public static double[] partWorld(DesignBridge var0, BoxmodelMob var1, PartState var2) {
      float var3 = var1.renderScale();
      double[] var4 = null;
      if (var0 != null) {
         var4 = var0.socketWorld(var1.modelKey(), var2.def.socket, var1.x, var1.y, var1.z, (float)Math.toDegrees(-var1.yaw), var1.livePose, var3);
      }

      if (var4 == null) {
         var4 = new double[]{var1.x, var1.y + 1.4, var1.z};
      }

      if (var2.def.offset != null && var2.def.offset.length == 3) {
         float var6 = (float)Math.toRadians(-var1.yaw);
         float var7 = (float)Math.cos(var6) * var2.def.offset[0] + (float)Math.sin(var6) * var2.def.offset[2];
         float var8 = (float)(-(float)Math.sin(var6)) * var2.def.offset[0] + (float)Math.cos(var6) * var2.def.offset[2];
         return new double[]{var4[0] + (double)var7 * var3, var4[1] + (double)var2.def.offset[1] * var3, var4[2] + (double)var8 * var3};
      } else {
         return var4;
      }
   }

   /** the part a melee hit landed on (nearest live part within its radius), or null */
   public static PartState partAt(DesignBridge var0, BoxmodelMob var1, double var2, double var4, double var6) {
      if (var1.subparts == null) {
         return null;
      } else {
         PartState var8 = null;
         double var9 = Double.MAX_VALUE;
         boolean var11 = gatesOpen(var1);

         for (PartState var13 : var1.subparts) {
            if (var13.down || var13.def.meleeImmune) {
               continue;
            }

            if (var13.def.requiresAllDown && !var11) {
               continue;
            }

            double[] var14 = partWorld(var0, var1, var13);
            double var16 = var14[0] - var2;
            double var18 = var14[1] - var4;
            double var20 = var14[2] - var6;
            double var22 = var16 * var16 + var18 * var18 + var20 * var20;
            if (var22 < (double)(var13.def.radius * var13.def.radius) && var22 < var9) {
               var9 = var22;
               var8 = var13;
            }
         }

         return var8;
      }
   }

   /** result carrier for a routed hit */
   public static final class Route {
      public boolean partHit;
      public boolean partDown;
      public boolean weakpoint;
      public float bodyDamage;
   }

   /** Route a melee hit through the sub-part table. Returns the fraction of
    * damage that should reach the boss BODY (part DR applied) and flags. */
   public static Route route(DesignBridge var0, BoxmodelMob var1, double var2, double var4, double var6, float var8) {
      Route var9 = new Route();
      var9.bodyDamage = var8;
      PartState var10 = partAt(var0, var1, var2, var4, var6);
      if (var10 == null) {
         return var9;
      } else {
         var9.partHit = true;
         float var11 = var10.def.weakpoint != null ? Combat.weakpointMult(var10.def.weakpoint) : 1.0F;
         var9.weakpoint = var11 > 1.0F;
         var10.hp -= var8 * var11;
         // body damage: the part's DR (keepThrough), then the weakpoint bonus
         // (drum 2.5x, lamp eye 2.5x) when the part carries one
         var9.bodyDamage = var8 * var10.def.keepThrough * var11;
         if (var10.hp <= 0.0F && !var10.down) {
            var10.down = true;
            var9.partDown = true;
            var1.staggerTicks = Math.max(var1.staggerTicks, var1.boss ? 80 : 50);
         }

         return var9;
      }
   }

   /** Solis-Zero's split beam, reflected by a mirror panel (185/232), shatters
    * her next live petal. Also advances poi.mirrors_aligned (campaign M10). */
   public static boolean reflectMirrorBeam(World var0, BoxmodelMob var1, double var2, double var4, double var6, WorldStateLedger var8) {
      // var2/var4/var6 = player x/y/z; the beam runs boss -> player in xz
      double var10 = var2 - var1.x;
      double var12 = var6 - var1.z;
      double var14 = Math.sqrt(var10 * var10 + var12 * var12);
      if (var14 < 1.0) {
         return false;
      } else {
         int var16 = (int)Math.ceil(var14);

         for (int var17 = 1; var17 < var16; var17++) {
            double var18 = var1.x + var10 * (double)var17 / (double)var16;
            double var20 = var1.z + var12 * (double)var17 / (double)var16;
            int var22 = (int)Math.floor(var18);
            int var23 = (int)Math.floor(var1.y + 1.5);
            int var24 = (int)Math.floor(var20);

            for (int var25 = -1; var25 <= 1; var25++) {
               for (int var26 = -1; var26 <= 1; var26++) {
                  // STRATA 1.0: a 3-layer window - an upright mirror stands
                  // taller than the beam's center line
                  for (int var28 = -1; var28 <= 1; var28++) {
                     int var27 = var0.getBlock(var22 + var25, var23 + var28, var24 + var26);
                     if (var27 == 185 || var27 == 232) {
                        return shatterNextPetal(var1, var8);
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static boolean shatterNextPetal(BoxmodelMob var0, WorldStateLedger var1) {
      if (var0.subparts == null) {
         return false;
      } else {
         for (PartState var2 : var0.subparts) {
            if (!var2.down) {
               var2.down = true;
               var0.staggerTicks = Math.max(var0.staggerTicks, 40);
               if (var1 != null) {
                  var1.increment("poi.mirrors_aligned");
               }

               return true;
            }
         }

         return false;
      }
   }

   private static void ensureLoaded() {
      if (!loaded) {
         synchronized (BossSubPart.class) {
            if (!loaded) {
               try {
                  InputStream var1 = BossSubPart.class.getResourceAsStream("/worldgen/bosses.json");
                  java.io.Reader var2;
                  if (var1 == null) {
                     var2 = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("worldgen", "bosses.json"));
                  } else {
                     var2 = new InputStreamReader(var1, java.nio.charset.StandardCharsets.UTF_8);
                  }

                  JsonObject var3 = JsonParser.parseReader(var2).getAsJsonObject();
                  var2.close();

                  for (JsonElement var4 : var3.getAsJsonArray("bosses")) {
                     JsonObject var5 = var4.getAsJsonObject();
                     if (!var5.has("subparts")) {
                        continue;
                     }

                     JsonArray var6 = var5.getAsJsonArray("subparts");
                     List<PartDef> var7 = new ArrayList<>();

                     for (int var8 = 0; var8 < var6.size(); var8++) {
                        JsonObject var9 = var6.get(var8).getAsJsonObject();
                        float[] var10 = null;
                        if (var9.has("offset")) {
                           JsonArray var11 = var9.getAsJsonArray("offset");
                           var10 = new float[]{var11.get(0).getAsFloat(), var11.get(1).getAsFloat(), var11.get(2).getAsFloat()};
                        }

                        var7.add(
                           new PartDef(
                              var9.get("name").getAsString(),
                              var9.has("socket") ? var9.get("socket").getAsString() : "",
                              var9.has("hp") ? var9.get("hp").getAsFloat() : 1.0F,
                              var9.has("keepThrough") ? var9.get("keepThrough").getAsFloat() : 1.0F,
                              var9.has("radius") ? var9.get("radius").getAsFloat() : 1.0F,
                              var9.has("weakpoint") ? var9.get("weakpoint").getAsString() : null,
                              var10,
                              var9.has("meleeImmune") && var9.get("meleeImmune").getAsBoolean(),
                              var9.has("requiresAllDown") && var9.get("requiresAllDown").getAsBoolean()
                           )
                        );
                     }

                     DEFS.put(var5.get("id").getAsString(), var7);
                  }
               } catch (Exception var12) {
                  System.err.println("[bosssubpart] failed to load bosses.json subparts: " + var12);
               }

               loaded = true;
            }
         }
      }
   }
}
