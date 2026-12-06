package bf.gfx;

import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.game.Tools;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ItemIcons {
   /** v5.8 WEAPON ICONS: every STRATA weapon (weapons.json) has its own mk1
    * boxmodel in boxmodels/ - these icons replace the generic sword glyph so
    * each weapon is recognizable at a glance in the inventory/hotbar. */
   private static final Map<String, String> WEAPON_MODEL_PREFIX = Map.of(
      "kinetic_rim_caster",
      "wpn_rim_caster",
      "seam_pinner",
      "wpn_seam_pinner",
      "induction_arc_bola",
      "wpn_arc_bola",
      "crucible_vacuum_forge",
      "wpn_vacuum_forge",
      "hydraulic_anvil_clamp",
      "wpn_anvil_clamp",
      "cavitation_implosion_bell",
      "wpn_cavitation_bell",
      "ballast_winch_pendulum",
      "wpn_ballast_pendulum",
      "heliostat_prism_loom",
      "wpn_prism_loom",
      "harmonic_gyro_vane",
      "wpn_gyro_vane",
      "fold_axis_singularity",
      "wpn_fold_frame"
   );
   private static final Map<Integer, IconSpec> SPECS = new HashMap<>();
   private static final Map<String, List<Cube>> MODELS = new HashMap<>();
   private static final Map<String, List<IconQuad>> GEOMETRY = new HashMap<>();

   /** v5.9.1 PHASE 2: MK-II / MK-III head icons - the canon heads (Cutter/
    * Pike/Maul) render their family's mk2/mk3 boxmodels with a tier accent so
    * the lathe result is visible at a glance. mk 1 falls through to the plain
    * icon. Returns the model key actually rendered (null = plain icon). */
   public static String drawMk(Ui2D var0, float var1, float var2, float var3, int var4, int var5) {
      if (var5 <= 1) {
         IconSpec var6 = specOf(var4);
         if (var6.kind == Kind.CUBE) {
            draw(var0, var1, var2, var3, var4, bf.game.BlockRegistry.get().def(var4).layerTop, bf.game.BlockRegistry.get().def(var4).layerSide, -1);
         } else {
            draw(var0, var1, var2, var3, var4, -1, -1, layerOf(var4));
         }

         return null;
      } else {
         String var8 = bf.item.WeaponLoadout.headModelFor(var4, var5);
         if (var8 == null) {
            draw(var0, var1, var2, var3, var4, -1, -1, layerOf(var4));
            return null;
         } else {
            List<IconQuad> var9 = modelGeometry(var8);
            if (var9 != null) {
               float var10 = var5 >= 3 ? 0.55F : 0.35F;

               for (IconQuad var11 : var9) {
                  var0.quadRaw(
                     var1 + var11.xy[0] * var3,
                     var2 + var11.xy[1] * var3,
                     var1 + var11.xy[2] * var3,
                     var2 + var11.xy[3] * var3,
                     var1 + var11.xy[4] * var3,
                     var2 + var11.xy[5] * var3,
                     var1 + var11.xy[6] * var3,
                     var2 + var11.xy[7] * var3,
                     -1,
                     tint(var11.r, var10),
                     tint(var11.g, var10),
                     tint(var11.b, var10),
                     var11.a
                  );
               }

               return var8;
            } else {
               draw(var0, var1, var2, var3, var4, -1, -1, layerOf(var4));
               return null;
            }
         }
      }
   }

   private static int layerOf(int var0) {
      Tools.Def var1 = Tools.def(var0);
      if (var1 != null) {
         return var1.layer;
      } else {
         ItemRegistry.ItemDef var2 = ItemRegistry.get().def(var0);
         return var2 != null ? var2.layer : -1;
      }
   }

   private static float tint(float var0, float var1) {
      return Math.min(1.0F, var0 + var1);
   }

   public static IconSpec specOf(int var0) {
      IconSpec var1 = SPECS.get(var0);
      if (var1 == null) {
         var1 = resolve(var0);
         SPECS.put(var0, var1);
      }

      return var1;
   }

   /** v5.9.1 PHASE 3: flat projection of a whole model for the paper doll -
    * returns the quad count drawn. */
   public static int drawModelFlat(Ui2D var0, float var1, float var2, float var3, DesignBridge.Model var4) {
      List var5 = modelGeometry(var4.key);
      if (var5 == null) {
         return 0;
      } else {
         for (Object var6 : var5) {
            IconQuad var7 = (IconQuad)var6;
            var0.quadRaw(
               var1 + var7.xy[0] * var3,
               var2 + var7.xy[1] * var3,
               var1 + var7.xy[2] * var3,
               var2 + var7.xy[3] * var3,
               var1 + var7.xy[4] * var3,
               var2 + var7.xy[5] * var3,
               var1 + var7.xy[6] * var3,
               var2 + var7.xy[7] * var3,
               -1,
               var7.r,
               var7.g,
               var7.b,
               var7.a
            );
         }

         return var5.size();
      }
   }

   /** v5.9.1: cached projected geometry for an arbitrary boxmodel key. */
   public static List<IconQuad> modelGeometry(String var0) {
      String var1 = "M:" + var0;
      List var2 = GEOMETRY.get(var1);
      if (var2 == null) {
         var2 = projectModel(var0);
         GEOMETRY.put(var1, var2);
      }

      return var2;
   }

   public static List<IconQuad> geometry(int var0) {
      IconSpec var1 = specOf(var0);
      if (var1.kind == Kind.CUBE) {
         return List.of();
      } else {
         String var2 = var1.kind == Kind.MODEL ? "M:" + var1.modelKey : "G:" + var1.glyphKey + ":" + var0;
         List var3 = GEOMETRY.get(var2);
         if (var3 == null) {
            var3 = var1.kind == Kind.MODEL ? projectModel(var1.modelKey) : glyph(var0, var1.glyphKey);
            GEOMETRY.put(var2, var3);
         }

         return var3;
      }
   }

   public static void draw(Ui2D var0, float var1, float var2, float var3, int var4, int var5, int var6, int var7) {
      IconSpec var8 = specOf(var4);
      if (var8.kind == Kind.CUBE) {
         if (var7 >= 0 && var5 < 0 && var6 < 0) {
            var0.iconFlat(var1, var2, var3, var7);
         } else {
            var0.icon(var1, var2, var3, var5, var6);
         }
      } else {
         for (IconQuad var10 : geometry(var4)) {
            float[] var11 = new float[8];

            for (int var12 = 0; var12 < 4; var12++) {
               var11[var12 * 2] = var1 + var10.xy[var12 * 2] * var3;
               var11[var12 * 2 + 1] = var2 + var10.xy[var12 * 2 + 1] * var3;
            }

            var0.quadCorners(var11, new float[]{0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F}, -1, var10.r, var10.g, var10.b, var10.a);
         }
      }
   }

   private static IconSpec resolve(int var0) {
      if (var0 >= 1000) {
         Tools.Def var4 = Tools.def(var0);
         if (var4 != null) {
            return new IconSpec(var0, Kind.GLYPH, null, glyphKeyForTool(var4));
         } else {
            ItemRegistry.ItemDef var5 = ItemRegistry.get().def(var0);
            if (var5 != null && ItemRegistry.get().category(var0) == ItemRegistry.Category.WEAPON) {
               String var6 = WEAPON_MODEL_PREFIX.get(var5.key);
               if (var6 != null) {
                  for (String var7 : new String[]{var6 + "_mk1", var6 + "_mk1_copy"}) {
                     if (loadModel(var7) != null) {
                        return new IconSpec(var0, Kind.MODEL, var7, null);
                     }
                  }
               }
            }

            return var5 != null
               ? new IconSpec(var0, Kind.GLYPH, null, glyphKeyForItem(var5.key, var5.category))
               : new IconSpec(var0, Kind.CUBE, null, null);
         }
      } else {
         String var1 = Blocks.key(var0);
         String var2 = Blocks.category(var0);
         if ("machine".equals(var2)) {
            String var3 = var1 != null && !var1.isEmpty() ? var1 : null;
            if (var3 != null && loadModel(var3) != null) {
               return new IconSpec(var0, Kind.MODEL, var3, null);
            }
         }

         return new IconSpec(var0, Kind.CUBE, null, null);
      }
   }

   private static String glyphKeyForTool(Tools.Def var0) {
      if (var0.kind == Tools.Kind.CHISEL) {
         return "chisel";
      } else if (var0.kind == Tools.Kind.SWORD) {
         return "sword";
      } else if (var0.kind == Tools.Kind.PICKAXE) {
         return "pickaxe";
      } else if (var0.kind == Tools.Kind.AXE) {
         return "axe";
      } else {
         return var0.kind == Tools.Kind.SHOVEL ? "shovel" : "rod";
      }
   }

   private static String glyphKeyForItem(String var0, ItemRegistry.Category var1) {
      if (var0.contains("pickaxe") || var0.contains("pick")) {
         return "pickaxe";
      } else if (var0.contains("sword") || var0.contains("blade") || var0.contains("pike") || var0.contains("maul")) {
         return "sword";
      } else if (var0.contains("chisel")) {
         return "chisel";
      } else if (var0.contains("billet") || var0.contains("ingot")) {
         return "billet";
      } else if (var0.contains("stick") || var0.contains("rod")) {
         return "rod";
      } else if (var0.contains("potion")) {
         return "potion";
      } else if (!var0.contains("cell") && !var0.contains("capacitor") && (!var0.contains("core") || var1 != ItemRegistry.Category.CORE)) {
         if (var1 == ItemRegistry.Category.CORE) {
            return "core";
         } else if (var1 == ItemRegistry.Category.CONSUMABLE) {
            return "potion";
         } else {
            return var1 == ItemRegistry.Category.MATERIAL ? "billet" : "rod";
         }
      } else {
         return "cell";
      }
   }

   private static List<Cube> loadModel(String var0) {
      List var1 = MODELS.get(var0);
      if (var1 != null) {
         return var1;
      } else {
         String var2 = null;

         try {
            Path var3 = Path.of("boxmodels/" + var0 + ".json");
            if (Files.exists(var3)) {
               var2 = Files.readString(var3);
            } else {
               try (InputStream var4 = ItemIcons.class.getResourceAsStream("/boxmodels/" + var0 + ".json")) {
                  if (var4 != null) {
                     var2 = new String(var4.readAllBytes(), StandardCharsets.UTF_8);
                  }
               }
            }
         } catch (Exception var19) {
         }

         if (var2 == null) {
            return null;
         } else {
            ArrayList var20 = new ArrayList();

            try {
               JsonObject var21 = (JsonObject)new Gson().fromJson(var2, JsonObject.class);

               for (JsonElement var7 : var21.has("bones") ? var21.getAsJsonArray("bones") : new JsonArray()) {
                  JsonObject var8 = var7.getAsJsonObject();
                  if (var8.has("cubes")) {
                     for (JsonElement var10 : var8.getAsJsonArray("cubes")) {
                        JsonObject var11 = var10.getAsJsonObject();
                        if (var11.has("origin") && var11.has("size")) {
                           int var12 = 3817285;
                           if (var11.has("color")) {
                              String var13 = var11.get("color").getAsString();
                              if (var13.startsWith("#")) {
                                 var13 = var13.substring(1);
                              }

                              try {
                                 var12 = 0xFF000000 | (int)Long.parseLong(var13, 16);
                              } catch (NumberFormatException var15) {
                              }
                           }

                           var20.add(new Cube(arr(var11.getAsJsonArray("origin")), arr(var11.getAsJsonArray("size")), var12));
                        }
                     }
                  }
               }
            } catch (Exception var17) {
               return null;
            }

            if (var20.isEmpty()) {
               return null;
            } else {
               MODELS.put(var0, var20);
               return var20;
            }
         }
      }
   }

   private static float[] arr(JsonArray var0) {
      return new float[]{var0.get(0).getAsFloat(), var0.get(1).getAsFloat(), var0.get(2).getAsFloat()};
   }

   private static List<IconQuad> projectModel(String var0) {
      List<Cube> var1 = loadModel(var0);
      ArrayList var2 = new ArrayList();
      if (var1 != null && !var1.isEmpty()) {
         float var3 = Float.MAX_VALUE;
         float var4 = Float.MAX_VALUE;
         float var5 = Float.MAX_VALUE;
         float var6 = -Float.MAX_VALUE;
         float var7 = -Float.MAX_VALUE;
         float var8 = -Float.MAX_VALUE;

         for (Cube var10 : var1) {
            var3 = Math.min(var3, var10.x0);
            var4 = Math.min(var4, var10.y0);
            var5 = Math.min(var5, var10.z0);
            var6 = Math.max(var6, var10.x1);
            var7 = Math.max(var7, var10.y1);
            var8 = Math.max(var8, var10.z1);
         }

         float var31 = var6 - var3;
         float var32 = var7 - var4;
         float var11 = var8 - var5;
         float var12 = (var31 + var11) * 0.8660254F;
         float var13 = (var31 + var11) * 0.5F + var32;
         float var14 = 1.0F / Math.max(Math.max(var12, var13), 1.0E-4F);
         ArrayList<Cube> var15 = new ArrayList(var1);
         var15.sort((var0x, var1x) -> Float.compare(var0x.x0 + var0x.z0 + var0x.y0, var1x.x0 + var1x.z0 + var1x.y0));

         for (Cube var17 : var15) {
            float[][] var18 = new float[8][];
            int var19 = 0;

            for (float var23 : new float[]{var17.y0, var17.y1}) {
               for (float[] var27 : new float[][]{{var17.x0, var17.z0}, {var17.x1, var17.z0}, {var17.x1, var17.z1}, {var17.x0, var17.z1}}) {
                  float var28 = var27[0] - (var3 + var6) / 2.0F;
                  float var29 = var27[1] - (var5 + var8) / 2.0F;
                  float var30 = var23 - (var4 + var7) / 2.0F;
                  var18[var19++] = new float[]{
                     (var28 - var29) * 0.8660254F * var14, ((var28 + var29) * 0.5F - var30) * var14, (var28 + var29) * 0.5F + var30 * 0.0F
                  };
               }
            }

            var2.add(
               new IconQuad(
                  quad(var18[4], var18[5], var18[6], var18[7]), var17.r * 1.15F + 0.03F, var17.g * 1.15F + 0.03F, var17.b * 1.15F + 0.03F, 1.0F
               )
            );
            var2.add(new IconQuad(quad(var18[0], var18[4], var18[7], var18[3]), var17.r * 0.62F, var17.g * 0.62F, var17.b * 0.62F, 1.0F));
            var2.add(new IconQuad(quad(var18[1], var18[2], var18[6], var18[5]), var17.r * 0.4F, var17.g * 0.4F, var17.b * 0.4F, 1.0F));
         }

         return var2;
      } else {
         return var2;
      }
   }

   private static float[] quad(float[] var0, float[] var1, float[] var2, float[] var3) {
      return new float[]{var0[0] + 0.5F, -var0[1] + 0.5F, var1[0] + 0.5F, -var1[1] + 0.5F, var2[0] + 0.5F, -var2[1] + 0.5F, var3[0] + 0.5F, -var3[1] + 0.5F};
   }

   private static List<IconQuad> glyph(int var0, String var1) {
      float[] var2 = new float[]{0.55F, 0.55F, 0.58F};
      float[] var3 = new float[]{0.78F, 0.6F, 0.29F};
      int var4 = -1;
      if (var0 >= 1000) {
         Tools.Def var5 = Tools.def(var0);
         if (var5 != null) {
            var4 = var5.tier.ordinal();
         }
      }

      ItemRegistry.ItemDef var11 = var0 >= 1000 ? ItemRegistry.get().def(var0) : null;
      String var6 = var11 != null ? var11.paintBase : null;
      String var7 = var11 != null ? var11.paintAccent : null;
      if (var6 != null) {
         var2 = hex(var6);
      }

      if (var7 != null) {
         var3 = hex(var7);
      }

      if (var4 >= 0 && var6 == null) {
         float[][] var8 = new float[][]{{0.48F, 0.35F, 0.22F}, {0.42F, 0.42F, 0.46F}, {0.72F, 0.47F, 0.29F}, {0.58F, 0.58F, 0.62F}, {0.62F, 0.88F, 1.0F}};
         var2 = var8[Math.min(var4, var8.length - 1)];
         var3 = new float[]{Math.min(1.0F, var2[0] + 0.2F), Math.min(1.0F, var2[1] + 0.2F), Math.min(1.0F, var2[2] + 0.2F)};
      }

      ArrayList var12 = new ArrayList();
      switch (var1) {
         case "pickaxe":
            handle(var12, var3);
            box(var12, 0.1F, 0.16F, 0.8F, 0.13F, var2);
            box(var12, 0.16F, 0.05F, 0.1F, 0.16F, var2);
            box(var12, 0.74F, 0.05F, 0.1F, 0.16F, var2);
            break;
         case "axe":
            handle(var12, var3);
            box(var12, 0.52F, 0.06F, 0.3F, 0.26F, var2);
            box(var12, 0.56F, 0.1F, 0.1F, 0.18F, var3);
            break;
         case "shovel":
            handle(var12, var3);
            box(var12, 0.38F, 0.04F, 0.24F, 0.3F, var2);
            box(var12, 0.42F, 0.34F, 0.16F, 0.06F, var3);
            break;
         case "sword":
            box(var12, 0.42F, 0.04F, 0.16F, 0.62F, var2);
            box(var12, 0.3F, 0.62F, 0.4F, 0.07F, var3);
            box(var12, 0.46F, 0.68F, 0.08F, 0.26F, var3);
            box(var12, 0.44F, 0.02F, 0.12F, 0.06F, var3);
            break;
         case "chisel":
            handle(var12, var3);
            box(var12, 0.52F, 0.1F, 0.18F, 0.3F, var2);
            box(var12, 0.56F, 0.04F, 0.1F, 0.08F, var3);
            box(var12, 0.48F, 0.38F, 0.26F, 0.05F, var2);
            break;
         case "billet":
            ingot(var12, 0.1F, 0.3F, var2, var3);
            ingot(var12, 0.42F, 0.3F, var2, var3);
            ingot(var12, 0.26F, 0.1F, var2, var3);
            break;
         case "rod":
            box(var12, 0.18F, 0.08F, 0.64F, 0.09F, var2);
            box(var12, 0.22F, 0.08F, 0.08F, 0.09F, var3);
            box(var12, 0.7F, 0.08F, 0.12F, 0.09F, var3);
            break;
         case "cell":
            box(var12, 0.22F, 0.1F, 0.56F, 0.52F, var2);
            box(var12, 0.3F, 0.18F, 0.4F, 0.22F, var3);
            box(var12, 0.4F, 0.34F, 0.2F, 0.2F, cyan());
            break;
         case "core":
            diamond(var12, 0.5F, 0.5F, 0.42F, var3);
            diamond(var12, 0.5F, 0.5F, 0.24F, cyan());
            diamond(var12, 0.5F, 0.5F, 0.1F, new float[]{1.0F, 1.0F, 1.0F});
            break;
         case "potion":
            box(var12, 0.36F, 0.1F, 0.28F, 0.46F, var2);
            box(var12, 0.42F, 0.3F, 0.16F, 0.24F, var3);
            box(var12, 0.44F, 0.02F, 0.12F, 0.1F, new float[]{0.8F, 0.8F, 0.85F});
            break;
         default:
            box(var12, 0.2F, 0.2F, 0.6F, 0.6F, var2);
      }

      return var12;
   }

   private static void handle(List<IconQuad> var0, float[] var1) {
      for (int var2 = 0; var2 < 6; var2++) {
         float var3 = (float)var2 / 6.0F;
         float var4 = (float)(var2 + 1) / 6.0F;
         box(var0, 0.14F + var3 * 0.6F, 0.86F - var3 * 0.66F - 0.045F, 0.14F + var4 * 0.6F - (0.14F + var3 * 0.6F) + 0.06F, 0.07F, var1);
      }
   }

   private static void box(List<IconQuad> var0, float var1, float var2, float var3, float var4, float[] var5) {
      var0.add(new IconQuad(new float[]{var1, var2, var1 + var3, var2, var1 + var3, var2 + var4, var1, var2 + var4}, var5[0], var5[1], var5[2], 1.0F));
      var0.add(
         new IconQuad(
            new float[]{var1, var2 + var4 - 0.03F, var1 + var3, var2 + var4 - 0.03F, var1 + var3, var2 + var4, var1, var2 + var4},
            var5[0] * 0.55F,
            var5[1] * 0.55F,
            var5[2] * 0.55F,
            1.0F
         )
      );
   }

   private static void ingot(List<IconQuad> var0, float var1, float var2, float[] var3, float[] var4) {
      var0.add(
         new IconQuad(
            new float[]{var1 + 0.05F, var2 + 0.07F, var1 + 0.25F, var2 + 0.07F, var1 + 0.25F, var2 + 0.18F, var1 + 0.05F, var2 + 0.18F},
            var4[0],
            var4[1],
            var4[2],
            1.0F
         )
      );
      var0.add(
         new IconQuad(
            new float[]{var1 + 0.05F, var2 + 0.07F, var1, var2 + 0.18F, var1 + 0.2F, var2 + 0.3F, var1 + 0.25F, var2 + 0.18F}, var3[0], var3[1], var3[2], 1.0F
         )
      );
      var0.add(
         new IconQuad(
            new float[]{var1 + 0.05F, var2 + 0.18F, var1, var2 + 0.18F, var1, var2 + 0.3F, var1 + 0.05F, var2 + 0.3F},
            var3[0] * 0.6F,
            var3[1] * 0.6F,
            var3[2] * 0.6F,
            1.0F
         )
      );
      var0.add(
         new IconQuad(
            new float[]{var1 + 0.25F, var2 + 0.18F, var1 + 0.2F, var2 + 0.3F, var1 + 0.05F, var2 + 0.3F, var1 + 0.05F, var2 + 0.18F},
            var3[0] * 0.75F,
            var3[1] * 0.75F,
            var3[2] * 0.75F,
            1.0F
         )
      );
   }

   private static void diamond(List<IconQuad> var0, float var1, float var2, float var3, float[] var4) {
      var0.add(new IconQuad(new float[]{var1 - var3, var2, var1, var2 - var3, var1 + var3, var2, var1, var2 + var3}, var4[0], var4[1], var4[2], 1.0F));
   }

   private static float[] cyan() {
      return new float[]{0.2F, 0.9F, 1.0F};
   }

   private static float[] hex(String var0) {
      try {
         String var1 = var0.startsWith("#") ? var0.substring(1) : var0;
         int var2 = (int)Long.parseLong(var1, 16);
         return new float[]{(float)(var2 >> 16 & 0xFF) / 255.0F, (float)(var2 >> 8 & 0xFF) / 255.0F, (float)(var2 & 0xFF) / 255.0F};
      } catch (Exception var3) {
         return new float[]{0.55F, 0.55F, 0.58F};
      }
   }

   private ItemIcons() {
   }

   private static final class Cube {
      final float x0;
      final float y0;
      final float z0;
      final float x1;
      final float y1;
      final float z1;
      final float r;
      final float g;
      final float b;

      Cube(float[] var1, float[] var2, int var3) {
         this.x0 = var1[0];
         this.y0 = var1[1];
         this.z0 = var1[2];
         this.x1 = var1[0] + var2[0];
         this.y1 = var1[1] + var2[1];
         this.z1 = var1[2] + var2[2];
         this.r = (float)(var3 >> 16 & 0xFF) / 255.0F;
         this.g = (float)(var3 >> 8 & 0xFF) / 255.0F;
         this.b = (float)(var3 & 0xFF) / 255.0F;
      }
   }

   public static final class IconQuad {
      public final float[] xy = new float[8];
      public final float r;
      public final float g;
      public final float b;
      public final float a;

      IconQuad(float[] var1, float var2, float var3, float var4, float var5) {
         System.arraycopy(var1, 0, this.xy, 0, 8);
         this.r = var2;
         this.g = var3;
         this.b = var4;
         this.a = var5;
      }
   }

   public static final class IconSpec {
      public final int itemId;
      public final Kind kind;
      public final String modelKey;
      public final String glyphKey;

      IconSpec(int var1, Kind var2, String var3, String var4) {
         this.itemId = var1;
         this.kind = var2;
         this.modelKey = var3;
         this.glyphKey = var4;
      }
   }

   public static enum Kind {
      CUBE,
      MODEL,
      GLYPH;
   }
}
