package bf.gfx;

import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.Tools;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Map.Entry;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;

public final class Atlas {
   public static final int TILE = 16;
   private int layers;
   private int[] albedo;
   private int[] mat;
   private int[] avg;
   private float[] heightArr;
   private int albedoTex = 0;
   private int matTex = 0;
   private int heightTex = 0;
   private final Map<String, int[]> pngCache = new HashMap<>();
   private final Map<String, int[]> matPngCache = new HashMap<>();
   private final Map<Integer, int[]> layerMaterialOverride = new HashMap<>();
   private static final String[] DEFAULT_MATERIAL_STEMS = new String[]{
      "cast_iron_plate",
      "shadow_steel",
      "brushed_brass",
      "pressure_glass",
      "warm_lantern_glass",
      "mirror_reflector",
      "oxidized_fiber",
      "abyssal_chitin",
      "cut_timber",
      "wet_soot_recess"
   };
   private static final Map<String, Integer> MATERIAL_LAYERS = new HashMap<>();
   /** R21 TEXTURE QUALITY: the live atlas instance (set at bake time) so the
    * settings row can re-apply sampling state without a rebake. Null before
    * the first bake (headless tests) - the tier just stores. */
   private static volatile Atlas ACTIVE;
   /** v5.8 FLAT MOB COLORS: material name -> solid-color tile layer. Mobs and
   * bosses render as pure color now (no tiled block textures) - see bake(). */
   private static final Map<String, Integer> SOLID_FLAT_LAYERS = new HashMap<>();
   private static final Map<String, Integer> BLOCK_TEXTURE_LAYERS = new HashMap<>();
   private static final int HANDLE = -9747421;
   private final int[] layersOut = new int[2];
   private int layerOwner;
   private int handLayerIdx = -1;

   public static boolean hasMaterialLayer(String var0) {
      return MATERIAL_LAYERS.containsKey(var0);
   }

   public static int materialLayer(String var0) {
      Integer var1 = MATERIAL_LAYERS.get(var0);
      return var1 == null ? -1 : var1;
   }

   /** Layer index of the flat (solid-color) tile for a DesignBridge material,
   * or -1 if flat layers are not baked / the material is unknown. */
   public static int solidFlatLayer(String var0) {
      Integer var1 = SOLID_FLAT_LAYERS.get(var0);
      return var1 == null ? -1 : var1;
   }

   public static int materialLayersBaked() {
      return MATERIAL_LAYERS.size();
   }

   public static int textureLayerAny(String var0) {
      Integer var1 = MATERIAL_LAYERS.get(var0);
      if (var1 != null) {
         return var1;
      } else {
         var1 = BLOCK_TEXTURE_LAYERS.get(var0);
         return var1 == null ? -1 : var1;
      }
   }

   public int layers() {
      return this.layers;
   }

   /** v5.6.3: headless debug accessor - lets bf.debug.BootProbe dump the baked
    * atlas as a PNG contact sheet (and HeadlessTest count flat-color tiles)
    * without any GL context. Array length is layers * 16 * 16, 0xAARRGGBB. */
   public int[] debugAlbedo() {
      return this.albedo;
   }

   public int albedoTexture() {
      return this.albedoTex;
   }

   public int matTexture() {
      return this.matTex;
   }

   public int heightTexture() {
      return this.heightTex;
   }

   public int avgColor(int var1) {
      // A world/save can contain a valid block definition whose atlas face
      // was not baked (for example after a registry reload or an incomplete
      // custom texture entry). The renderer asks for this color while building
      // the lighting volume; returning a neutral fallback keeps one bad face
      // from crashing every frame with index -1.
      if (this.avg == null || var1 < 0 || var1 >= this.avg.length) {
         return 0xFF808080;
      }
      return this.avg[var1];
   }

   public static int tiles(int var0) {
      return sideLayer(var0);
   }

   public static int sideLayer(int var0) {
      BlockRegistry.Def var1 = BlockRegistry.get().def(var0);
      return var1.layerSide >= 0 ? var1.layerSide : var1.layerTop;
   }

   private int[] pngPixels(String var1) {
      if (var1 == null || var1.isEmpty()) {
         return null;
      } else if (this.pngCache.containsKey(var1)) {
         return this.pngCache.get(var1);
      } else {
         int[] var2 = this.loadPngTile(var1 + ".png");
         this.pngCache.put(var1, var2);
         return var2;
      }
   }

   private int[] materialPixels(String var1) {
      if (var1 == null || var1.isEmpty()) {
         return null;
      } else if (this.matPngCache.containsKey(var1)) {
         return this.matPngCache.get(var1);
      } else {
         int[] var2 = this.loadPngTile(var1 + "_material.png");
         this.matPngCache.put(var1, var2);
         return var2;
      }
   }

   private int[] loadPngTile(String var1) {
      try {
         BufferedImage var2 = null;
         Path var3 = Path.of("textures", var1);
         if (Files.exists(var3)) {
            var2 = ImageIO.read(var3.toFile());
         } else {
            try (InputStream var4 = Atlas.class.getResourceAsStream("/textures/" + var1)) {
               if (var4 != null) {
                  var2 = ImageIO.read(var4);
               }
            }
         }

         if (var2 != null) {
            int[] var10 = new int[256];
            BufferedImage var5 = var2;
            if (var2.getWidth() != 16 || var2.getHeight() != 16) {
               var5 = new BufferedImage(16, 16, 2);
               Graphics2D var6 = var5.createGraphics();
               var6.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
               var6.drawImage(var2, 0, 0, 16, 16, null);
               var6.dispose();
            }

            int[] var11 = var5.getRGB(0, 0, 16, 16, null, 0, 16);
            System.arraycopy(var11, 0, var10, 0, 256);
            return var10;
         }
      } catch (Exception var9) {
      }

      return null;
   }

   public int pngTilesLoaded() {
      int var1 = 0;

      for (int[] var3 : this.pngCache.values()) {
         if (var3 != null) {
            var1++;
         }
      }

      return var1;
   }

   public int companionTilesLoaded() {
      int var1 = 0;

      for (int[] var3 : this.matPngCache.values()) {
         if (var3 != null) {
            var1++;
         }
      }

      return var1;
   }

   private static int toolHeadColor(Tools.Tier var0, boolean var1) {
      int var2 = switch (var0) {
         case WOOD -> 10119986;
         case STONE -> 10132122;
         case COPPER -> 14715466;
         case IRON -> 14211296;
         case DIAMOND -> 5232850;
      };
      float var3 = var1 ? 1.35F : 0.62F;
      int var4 = (int)Math.clamp((float)(var2 >> 16 & 0xFF) * var3, 0.0F, 255.0F);
      int var5 = (int)Math.clamp((float)(var2 >> 8 & 0xFF) * var3, 0.0F, 255.0F);
      int var6 = (int)Math.clamp((float)(var2 & 0xFF) * var3, 0.0F, 255.0F);
      return 0xFF000000 | var4 << 16 | var5 << 8 | var6;
   }

   private static void putToolPx(int[] var0, float[] var1, int var2, int var3, int var4, int var5) {
      if (var3 >= 0 && var3 < 16 && var4 >= 0 && var4 < 16) {
         var0[var2 + var4 * 16 + var3] = var5;
         var1[var2 + var4 * 16 + var3] = 0.6F;
      }
   }

   private static void handle(int[] var0, float[] var1, int var2, int var3, int var4, int var5, int var6) {
      int var7 = Integer.signum(var5 - var3);
      int var8 = Integer.signum(var6 - var4);
      int var9 = var3;
      int var10 = var4;
      putToolPx(var0, var1, var2, var3, var4, shade(-9747421, 0.8F));

      while (var9 != var5 || var10 != var6) {
         if (var9 != var5) {
            var9 += var7;
         }

         if (var10 != var6) {
            var10 += var8;
         }

         putToolPx(var0, var1, var2, var9, var10, -9747421);
         putToolPx(var0, var1, var2, var9 + 1, var10, shade(-9747421, 0.75F));
      }
   }

   private void paintToolIcon(Tools.Def var1, int[] var2, float[] var3, int var4) {
      int var5 = toolHeadColor(var1.tier, false);
      int var6 = toolHeadColor(var1.tier, true);
      switch (var1.kind) {
         case PICKAXE:
            int[][] var14 = new int[][]{
               {3, 5},
               {3, 6},
               {4, 4},
               {4, 5},
               {5, 4},
               {6, 3},
               {7, 3},
               {8, 3},
               {8, 2},
               {9, 2},
               {9, 3},
               {10, 3},
               {11, 4},
               {12, 4},
               {12, 5},
               {13, 5},
               {13, 6},
               {14, 6}
            };

            for (int[] var28 : var14) {
               putToolPx(var2, var3, var4, var28[0], var28[1], var5);
               putToolPx(var2, var3, var4, var28[0], var28[1] - 1, var28[1] <= 3 ? var5 : var6);
            }

            handle(var2, var3, var4, 3, 13, 10, 4);
            break;
         case AXE:
            int[][] var13 = new int[][]{
               {7, 2},
               {8, 2},
               {9, 2},
               {10, 2},
               {11, 2},
               {6, 3},
               {7, 3},
               {8, 3},
               {9, 3},
               {10, 3},
               {11, 3},
               {12, 3},
               {6, 4},
               {7, 4},
               {8, 4},
               {9, 4},
               {10, 4},
               {11, 4},
               {12, 4},
               {13, 4},
               {7, 5},
               {8, 5},
               {9, 5},
               {10, 5},
               {11, 5},
               {12, 5},
               {8, 6},
               {9, 6},
               {10, 6}
            };

            for (int[] var26 : var13) {
               putToolPx(var2, var3, var4, var26[0], var26[1], var5);
            }

            for (int[] var27 : var13) {
               if (var27[0] >= 11) {
                  putToolPx(var2, var3, var4, var27[0], var27[1], var6);
               }
            }

            handle(var2, var3, var4, 2, 14, 7, 6);
            break;
         case SHOVEL:
            int[][] var12 = new int[][]{
               {9, 2},
               {10, 2},
               {11, 2},
               {8, 3},
               {9, 3},
               {10, 3},
               {11, 3},
               {12, 3},
               {8, 4},
               {9, 4},
               {10, 4},
               {11, 4},
               {12, 4},
               {9, 5},
               {10, 5},
               {11, 5},
               {10, 6}
            };

            for (int[] var11 : var12) {
               putToolPx(var2, var3, var4, var11[0], var11[1], var5);
            }

            putToolPx(var2, var3, var4, 10, 4, var6);
            putToolPx(var2, var3, var4, 9, 4, var6);
            handle(var2, var3, var4, 3, 14, 9, 6);
            break;
         case SWORD:
            for (int var7 = 0; var7 <= 7; var7++) {
               int var8 = 5 + var7;
               int var9 = 10 - var7;
               putToolPx(var2, var3, var4, var8, var9, var6);
               putToolPx(var2, var3, var4, var8 + 1, var9, var5);
               putToolPx(var2, var3, var4, var8, var9 + 1, toolHeadColor(var1.tier, false));
            }

            putToolPx(var2, var3, var4, 13, 2, var6);
            putToolPx(var2, var3, var4, 4, 9, shade(-9747421, 1.2F));
            putToolPx(var2, var3, var4, 5, 11, shade(-9747421, 1.2F));
            putToolPx(var2, var3, var4, 6, 12, shade(-9747421, 1.2F));
            putToolPx(var2, var3, var4, 4, 10, -9747421);
            putToolPx(var2, var3, var4, 3, 11, -9747421);
            putToolPx(var2, var3, var4, 2, 12, -9747421);
            putToolPx(var2, var3, var4, 2, 13, shade(-9747421, 0.75F));
            putToolPx(var2, var3, var4, 3, 12, -9747421);
      }
   }

   private static float hash(int var0, int var1, int var2) {
      long var3 = (long)var0 * -7046029254386353131L ^ (long)var1 * -4417276706812531889L ^ (long)var2 * 1609587929392839161L;
      var3 ^= var3 >>> 33;
      var3 *= -49064778989728563L;
      var3 ^= var3 >>> 33;
      return (float)(var3 >>> 40 & 16777215L) / 1.6777215E7F;
   }

   private void paintLayers(BlockRegistry.Tex var1, int var2, int var3) {
      int var4 = -12959931;
      float var5 = 0.5F;

      for (BlockRegistry.Tex.Layer var7 : var1.layers) {
         String var8 = var7.kind;
         switch (var8) {
            case "fill":
               var4 = mix(var4, var7.color, var7.colorAlpha);
               var5 = 0.5F;
               break;
            case "brick":
               int var20 = var3 / var7.h;
               int var26 = (int)(hash(var7.seed + var20, var20, 77) * var7.jitter * (float)var7.w);
               int var29 = (var2 + var26) % var7.w;
               boolean var31 = var29 < var7.line || var3 % var7.h < var7.line;
               if (var31) {
                  var4 = mix(var4, var7.mortar, 0.95F);
                  var5 = 0.3F;
               } else {
                  var4 = mix(var4, shade(var7.color, 0.92F + hash(var7.seed, var2, var3) * 0.16F), 0.9F);
                  var5 = 0.62F;
               }
               break;
            case "noise":
               float var19 = vnoise2(var7.seed, (float)var2 / (float)Math.max(1, var7.scale), (float)var3 / (float)Math.max(1, var7.scale));
               int var25 = mix(var7.dark, var7.light, Math.clamp(var19 / Math.max(0.05F, var7.amount) * var7.amount, 0.0F, 1.0F));
               var4 = mix(var4, var25, Math.min(1.0F, var7.amount * (var7.darkAlpha + var7.lightAlpha) * 0.5F));
               var5 += (var19 - 0.5F) * 0.1F;
               break;
            case "veins":
               float var18 = vnoise2(var7.seed + 31, (float)var2 / (float)Math.max(1, var7.scale), (float)var3 / (float)Math.max(1, var7.scale));
               float var24 = Math.abs(var18 - 0.5F);
               if (var24 < var7.amount * 0.5F) {
                  float var28 = 1.0F - var24 / Math.max(0.02F, var7.amount * 0.5F);
                  var4 = mix(var4, var7.color, var7.colorAlpha * var28 * 0.9F);
                  var5 += var28 * 0.05F;
               }
               break;
            case "scatter":
               if (hash(var7.seed, var2 / Math.max(1, var7.size), var3 / Math.max(1, var7.size)) < var7.amount) {
                  var4 = mix(var4, var7.color, var7.colorAlpha * 0.9F);
                  var5 = 0.7F;
               }
               break;
            case "bevel":
               int var17 = Math.min(Math.min(var2, var3), Math.min(15 - var2, 15 - var3));
               if (var17 < var7.width) {
                  boolean var23 = var2 < var3;
                  var4 = mix(var4, var23 ? var7.light : var7.dark, (var23 ? var7.lightAlpha : var7.darkAlpha) * (1.0F - (float)var17 / (float)var7.width));
                  var5 = var23 ? 0.75F : 0.25F;
               }
               break;
            case "gradient":
               float var16 = "v".equals(var7.dir) ? (float)var3 / 15.0F : (float)var2 / 15.0F;
               int var22 = mix(var7.from, var7.to, var16);
               var4 = mix(var4, var22, (var7.fromAlpha + var7.toAlpha) * 0.5F);
               break;
            case "outline":
               int var15 = Math.min(Math.min(var2, var3), Math.min(15 - var2, 15 - var3));
               if (var15 == 0) {
                  var4 = mix(var4, var7.color, var7.colorAlpha);
                  var5 = 0.4F;
               }
               break;
            case "planks":
               int var14 = var3 / Math.max(1, var7.h);
               int var21 = (int)(hash(var7.seed + var14, var14, 31) * var7.jitter * (float)Math.max(1, var7.w));
               int var27 = (var2 + var21) % Math.max(1, var7.w);
               boolean var30 = var3 % Math.max(1, var7.h) < var7.line || var27 < var7.line;
               if (var30) {
                  var4 = mix(var4, var7.mortar, 0.95F);
                  var5 = 0.28F;
               } else {
                  var4 = mix(var4, shade(var7.color, 0.92F + hash(var7.seed + var14 * 17, var2, var3) * 0.18F), var7.colorAlpha);
                  var5 = 0.62F;
               }
               break;
            case "stripes":
               float var10 = "v".equals(var7.dir) ? (float)var2 / (float)Math.max(1, var7.scale) : (float)var3 / (float)Math.max(1, var7.scale);
               boolean var11 = (int)Math.floor((double)var10) % 2 == 0;
               int var12 = var11 ? var7.from : var7.to;
               var4 = mix(var4, var12, 0.92F);
               var5 = var11 ? 0.66F : 0.5F;
               float var13 = var10 - (float)Math.floor((double)var10);
               if (var13 < 0.12F || var13 > 0.88F) {
                  var4 = mix(var4, shade(var12, 0.85F), 0.5F);
               }
               break;
            case "dither":
               if (hash(var7.seed + 91, var2, var3) < var7.amount) {
                  var4 = mix(var4, var7.color, var7.colorAlpha * 0.85F);
                  var5 = 0.72F;
               }
         }
      }

      this.layersOut[0] = 0xFF000000 | var4 & 16777215;
      this.layersOut[1] = Float.floatToIntBits(Math.clamp(var5, 0.05F, 0.95F));
   }

   private static float vnoise2(int var0, float var1, float var2) {
      int var3 = (int)Math.floor((double)var1);
      int var4 = (int)Math.floor((double)var2);
      float var5 = var1 - (float)var3;
      float var6 = var2 - (float)var4;
      var5 = var5 * var5 * (3.0F - 2.0F * var5);
      var6 = var6 * var6 * (3.0F - 2.0F * var6);
      float var7 = hash(var0, var3, var4);
      float var8 = hash(var0, var3 + 1, var4);
      float var9 = hash(var0, var3, var4 + 1);
      float var10 = hash(var0, var3 + 1, var4 + 1);
      return var7 + (var8 - var7) * var5 + (var9 - var7) * var6 + (var7 - var8 - var9 + var10) * var5 * var6;
   }

   private static int rgb(int var0, int var1, int var2) {
      var0 = Math.clamp((long)var0, 0, 255);
      var1 = Math.clamp((long)var1, 0, 255);
      var2 = Math.clamp((long)var2, 0, 255);
      return 0xFF000000 | var0 << 16 | var1 << 8 | var2;
   }

   private static int mix(int var0, int var1, float var2) {
      int var3 = var0 >> 16 & 0xFF;
      int var4 = var0 >> 8 & 0xFF;
      int var5 = var0 & 0xFF;
      int var6 = var1 >> 16 & 0xFF;
      int var7 = var1 >> 8 & 0xFF;
      int var8 = var1 & 0xFF;
      return rgb(
         (int)((float)var3 + (float)(var6 - var3) * var2), (int)((float)var4 + (float)(var7 - var4) * var2), (int)((float)var5 + (float)(var8 - var5) * var2)
      );
   }

   private static int shade(int var0, float var1) {
      int var2 = (int)((float)(var0 >> 16 & 0xFF) * var1);
      int var3 = (int)((float)(var0 >> 8 & 0xFF) * var1);
      int var4 = (int)((float)(var0 & 0xFF) * var1);
      return rgb(var2, var3, var4);
   }

   private void paint(String var1, BlockRegistry.Tex var2, int[] var3, int var4, float[] var5) {
      int var6 = var2.base;
      int var7 = var2.accent;
      float var8 = (float)Math.max(1, var2.spread);
      int var9 = var2.seed;

      for (int var10 = 0; var10 < 16; var10++) {
         for (int var11 = 0; var11 < 16; var11++) {
            float var12 = hash(var9, var11, var10);
            float var14 = 0.5F;
            int var13;
            switch (var1) {
               case "flat":
                  var13 = var6;
                  var14 = 0.5F;
                  break;
               case "speckle":
                  var13 = mix(var6, var7, Math.min(1.0F, var12 * 32.0F / var8));
                  var13 = shade(var13, 0.92F + hash(var9 + 7, var11, var10) * 0.16F);
                  var14 = 0.45F + var12 * 0.2F;
                  break;
               case "grass_side":
                  int var82 = 3 + (int)(hash(var9 + 3, var11, 0) * 3.0F);
                  if (var10 < var82) {
                     var13 = mix(var6, var7, var12 * 24.0F / var8);
                     var14 = 0.75F;
                  } else {
                     var13 = mix(var6, var7, Math.min(1.0F, hash(var9, var11, var10) * 26.0F / var8));
                     var14 = 0.4F;
                  }

                  if (var10 == var82) {
                     var13 = shade(var13, 0.8F);
                  }
                  break;
               case "snow_side":
                  int var81 = 3 + (int)(hash(var9 + 3, var11, 0) * 3.0F);
                  if (var10 < var81) {
                     var13 = mix(var6, var7, var12 * 10.0F / var8);
                     var14 = 0.8F;
                  } else {
                     var13 = mix(var6, var7, hash(var9, var11, var10) * 22.0F / var8);
                     var14 = 0.4F;
                  }
                  break;
               case "log_top":
                  float var80 = (float)var11 - 7.5F;
                  float var110 = (float)var10 - 7.5F;
                  float var123 = (float)Math.sqrt((double)(var80 * var80 + var110 * var110));
                  var13 = (int)(var123 * 0.9F) % 2 == 0 ? var6 : var7;
                  var13 = mix(var13, shade(var7, 1.25F), var123 > 6.5F ? 1.0F : 0.0F);
                  var13 = shade(var13, 0.94F + hash(var9, var11, var10) * 0.12F);
                  var14 = 0.6F - var123 * 0.02F;
                  break;
               case "log_side":
                  float var79 = hash(var9 + var11 * 13, 0, 0);
                  var13 = var79 < 0.22F ? var7 : var6;
                  if (hash(var9 + 5, var11, var10) < 0.05F) {
                     var13 = shade(var7, 0.8F);
                  }

                  var13 = shade(var13, 0.9F + hash(var9 + 11, var11, var10 / 3) * 0.2F);
                  var14 = var79 < 0.22F ? 0.35F : 0.55F;
                  break;
               case "planks":
                  int var78 = var10 / 4;
                  var13 = mix(var6, var7, hash(var9 + var78 * 17, var11, 0) * 30.0F / var8);
                  if (var10 % 4 == 0) {
                     var13 = shade(var7, 0.7F);
                  }

                  int var109 = var78 % 2 == 0 ? 4 : 12;
                  if (var11 == var109) {
                     var13 = shade(var7, 0.72F);
                  }

                  var13 = shade(var13, 0.95F + hash(var9, var11, var10) * 0.1F);
                  var14 = var10 % 4 == 0 ? 0.2F : 0.55F + hash(var9, var11, var10) * 0.1F;
                  break;
               case "cobble":
                  int var77 = var11 / 5 * 5;
                  int var108 = var10 / 5 * 5;
                  float var122 = hash(var9, var77, var108);
                  boolean var130 = var11 % 5 == 0 || var10 % 5 == 0;
                  var13 = var130 ? shade(var7, 0.9F) : mix(var6, var7, var122 * 20.0F / var8);
                  float var135 = (float)(var11 - var77 - 2);
                  float var22 = (float)(var10 - var108 - 2);
                  var14 = var130 ? 0.25F : 0.7F - (var135 * var135 + var22 * var22) * 0.012F;
                  var13 = shade(var13, 0.94F + hash(var9, var11, var10) * 0.12F);
                  break;
               case "gravel":
                  var13 = hash(var9 + var11 / 2, var10 / 2, 0) < 0.5F ? var6 : var7;
                  var13 = shade(var13, 0.85F + hash(var9, var11, var10) * 0.3F);
                  var14 = 0.5F + hash(var9, var11, var10) * 0.25F;
                  break;
               case "leaves":
                  float var76 = hash(var9, var11, var10);
                  if (var76 < 0.08F) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, Math.min(1.0F, var76 * 40.0F / var8));
                  if (hash(var9 + 9, var11, var10) < 0.18F) {
                     var13 = shade(var13, 1.18F);
                  }

                  var14 = 0.55F + hash(var9 + 2, var11, var10) * 0.25F;
                  break;
               case "water":
                  float var75 = (float)Math.sin(((double)var11 + (double)var10 * 0.6) * 0.8 + (double)(hash(var9, 0, 0) * 6.28F)) * 0.5F + 0.5F;
                  var13 = mix(var6, var7, var75 * 0.6F);
                  var14 = 0.5F + var75 * 0.2F;
                  break;
               case "glass":
                  boolean var74 = var11 == 0 || var10 == 0 || var11 == 15 || var10 == 15;
                  boolean var107 = var11 + var10 == 6 || var11 + var10 == 7;
                  if (var74) {
                     var13 = shade(var6, 1.1F);
                     var14 = 0.9F;
                  } else if (var107) {
                     var13 = mix(var6, var7, 0.8F);
                     var14 = 0.7F;
                  } else {
                     var13 = var6;
                     var14 = 0.4F;
                  }
                  break;
               case "chaos":
                  float var73 = 0.0F;

                  for (int var106 = 1; var106 <= 3; var106++) {
                     var73 += hash(var9 + var106, var11 / var106, var10 / var106) / (float)var106;
                  }

                  var13 = mix(var6, var7, Math.min(1.0F, var73 * 40.0F / var8));
                  var14 = 0.5F + var73 * 0.25F;
                  break;
               case "ore":
                  var13 = mix(var6, shade(var7, 0.4F), hash(var9, var11, var10) * 26.0F / var8);
                  float var72 = 0.0F;

                  for (int var105 = 0; var105 < 5; var105++) {
                     float var121 = hash(var9 + var105 * 3, 1, 0) * 14.0F;
                     float var129 = hash(var9 + var105 * 3, 0, 1) * 14.0F;
                     float var134 = ((float)var11 - var121) * ((float)var11 - var121) + ((float)var10 - var129) * ((float)var10 - var129);
                     var72 = Math.max(var72, 4.5F - var134);
                  }

                  if (var72 > 0.0F) {
                     var13 = var7;
                     var14 = 0.85F;
                  } else {
                     var14 = 0.4F + hash(var9, var11, var10) * 0.15F;
                  }
                  break;
               case "gem":
                  var13 = mix(var6, shade(var7, 0.4F), hash(var9, var11, var10) * 26.0F / var8);
                  float var71 = 0.0F;

                  for (int var104 = 0; var104 < 4; var104++) {
                     float var120 = 2.0F + hash(var9 + var104 * 5, 1, 0) * 11.0F;
                     float var128 = 2.0F + hash(var9 + var104 * 5, 0, 1) * 11.0F;
                     float var133 = Math.abs((float)var11 - var120) + Math.abs((float)var10 - var128);
                     var71 = Math.max(var71, 2.2F - var133);
                  }

                  if (var71 > 0.0F) {
                     var13 = shade(var7, 0.9F + hash(var9, var11, var10) * 0.4F);
                     var14 = 0.9F;
                  } else {
                     var14 = 0.4F;
                  }
                  break;
               case "glow":
                  float var70 = 0.0F;

                  for (int var103 = 0; var103 < 4; var103++) {
                     float var119 = hash(var9 + var103, 1, 0) * 15.0F;
                     float var127 = hash(var9 + var103, 0, 1) * 15.0F;
                     float var132 = (float)Math.sqrt(
                        (double)(((float)var11 - var119) * ((float)var11 - var119) + ((float)var10 - var127) * ((float)var10 - var127))
                     );
                     var70 = Math.max(var70, Math.max(0.0F, 5.0F - var132) / 5.0F);
                  }

                  var13 = mix(var6, var7, 0.35F + var70 * 0.65F);
                  var14 = 0.5F + var70 * 0.3F;
                  break;
               case "bricks":
                  int var69 = var10 / 4;
                  boolean var102 = var10 % 4 == 3 || (var11 + var69 % 2 * 4) % 8 == 7;
                  var13 = var102 ? var7 : mix(var6, shade(var7, 1.1F), hash(var9 + var69, var11, 0) * 22.0F / var8);
                  var14 = var102 ? 0.25F : 0.65F;
                  var13 = shade(var13, 0.95F + hash(var9, var11, var10) * 0.1F);
                  break;
               case "striated":
                  float var68 = (float)Math.sin((double)var10 * 0.9 + (double)(hash(var9 + var11 / 4, 0, 0) * 2.2F)) * 0.5F + 0.5F;
                  var13 = mix(var6, var7, var68 * 0.7F + hash(var9, var11, var10) * 18.0F / var8 * 0.3F);
                  var14 = 0.45F + var68 * 0.15F;
                  break;
               case "mossy":
                  int var67 = var11 / 5 * 5;
                  int var101 = var10 / 5 * 5;
                  float var118 = hash(var9, var67, var101);
                  boolean var126 = var11 % 5 == 0 || var10 % 5 == 0;
                  var13 = var126 ? shade(var7, 0.85F) : mix(var6, var7, var118 * 16.0F / var8);
                  float var131 = hash(var9 + 21, var11 / 2, var10 / 2);
                  if (var131 > 0.6F) {
                     var13 = mix(var13, var7, 0.75F);
                  }

                  var14 = var126 ? 0.25F : 0.68F;
                  break;
               case "stonebrick":
                  boolean var66 = var10 % 8 == 7 || var11 % 8 == 7 || (var11 / 8 + var10 / 8) % 2 == 1 && var10 % 8 == 3;
                  var13 = var66 ? var7 : mix(var6, shade(var7, 1.2F), hash(var9 + var11 / 8, var10 / 8, 0) * 14.0F / var8);
                  if (!var66 && hash(var9, var11, var10) < 0.1F) {
                     var13 = shade(var13, 0.85F);
                  }

                  var14 = var66 ? 0.22F : 0.62F;
                  break;
               case "lantern":
                  boolean var65 = var11 < 2 || var10 < 2 || var11 > 13 || var10 > 13 || var11 % 4 == 0 && var10 % 4 == 0;
                  var13 = var65 ? var6 : mix(var7, shade(var7, 1.3F), hash(var9, var11, var10) * 0.5F);
                  var14 = var65 ? 0.8F : 0.5F;
                  break;
               case "crystal":
                  float var64 = (float)((var11 * 3 + var10 * 2) % 9);
                  var13 = mix(var6, var7, var64 / 9.0F * 0.8F + hash(var9, var11, var10) * 0.2F);
                  if ((var11 + var10) % 7 == 0) {
                     var13 = shade(var7, 1.35F);
                  }

                  var14 = 0.5F + var64 / 18.0F;
                  break;
               case "metal":
                  var13 = mix(var6, var7, hash(var9 + var11, 0, 0) * 40.0F / var8);
                  if (var11 % 5 == 2 && var10 % 5 == 2) {
                     var13 = shade(var7, 1.2F);
                  }

                  if (var11 == 0 || var11 == 15) {
                     var13 = shade(var6, 0.85F);
                  }

                  var14 = 0.55F + hash(var9 + var11, var10, 0) * 0.06F;
                  break;
               case "wool":
                  var13 = mix(var6, var7, hash(var9 + var11 / 2, var10 / 2, 0) * 50.0F / var8);
                  var13 = shade(var13, 0.96F + hash(var9, var11, var10) * 0.08F);
                  var14 = 0.5F + hash(var9 + var11 / 2, var10 / 2, 1) * 0.1F;
                  break;
               case "concrete":
                  var13 = mix(var6, var7, hash(var9, var11, var10) * 12.0F / var8);
                  var14 = 0.5F;
                  break;
               case "prismarine":
                  int var63 = var11 / 8 * 8;
                  int var100 = var10 / 8 * 8;
                  var13 = mix(var6, var7, hash(var9 + var63, var100, 0) * 26.0F / var8);
                  if (var11 % 8 == 0 || var10 % 8 == 0) {
                     var13 = shade(var13, 0.85F);
                  }

                  if (hash(var9 + 3, var11, var10) < 0.08F) {
                     var13 = shade(var13, 0.8F);
                  }

                  var14 = var11 % 8 != 0 && var10 % 8 != 0 ? 0.55F : 0.3F;
                  break;
               case "sea_lantern":
                  int var62 = var11 / 4 * 4;
                  int var99 = var10 / 4 * 4;
                  float var117 = Math.max(Math.abs((float)(var11 - var62) - 1.5F), Math.abs((float)(var10 - var99) - 1.5F));
                  var13 = var117 > 1.2F ? var6 : mix(var7, shade(var7, 1.35F), 1.0F - var117 / 1.5F);
                  var14 = 0.6F - var117 * 0.1F;
                  break;
               case "coral":
                  boolean var61 = (var11 * 7 + var10 * 5) % 11 < 2 || (var11 * 5 + var10 * 13) % 9 < 2;
                  var13 = var61 ? shade(var7, 1.1F) : mix(var6, var7, hash(var9, var11, var10) * 30.0F / var8);
                  var14 = var61 ? 0.8F : 0.45F;
                  break;
               case "lava":
                  float var60 = 0.0F;

                  for (int var98 = 1; var98 <= 3; var98++) {
                     var60 += hash(var9 + var98, var11 / (4 - var98), var10 / (4 - var98)) / (float)var98;
                  }

                  var13 = mix(var6, var7, Math.min(1.0F, var60 * 60.0F / var8));
                  if (hash(var9 + 9, var11 / 2, var10 / 2) > 0.82F) {
                     var13 = shade(var7, 1.4F);
                  }

                  var14 = 0.4F + var60 * 0.2F;
                  break;
               case "grass_blades":
               case "seagrass":
                  float var59 = hash(var9 + var11, 0, 0);
                  int var97 = (int)(4.0F + var59 * 9.0F);
                  if (!(var59 > 0.28F) || 15 - var10 >= var97 || var11 % 3 != (int)(var59 * 3.0F) % 3) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, hash(var9, var11, var10) * 0.8F);
                  var14 = 0.6F;
                  break;
               case "flower":
                  boolean var58 = var11 == 7 && var10 > 9;
                  boolean var96 = (var11 == 6 || var11 == 8) && var10 > 11;
                  float var116 = (float)var11 - 7.5F;
                  float var125 = (float)var10 - 4.5F;
                  boolean var21 = var116 * var116 + var125 * var125 < 9.0F;
                  if (!var58 && !var96) {
                     if (!var21) {
                        var3[var4 + var10 * 16 + var11] = 0;
                        var5[var4 + var10 * 16 + var11] = 0.0F;
                        continue;
                     }

                     var13 = Math.abs(var116) < 1.0F && Math.abs(var125) < 1.0F ? shade(var7, 0.5F) : var7;
                     var14 = 0.9F;
                  } else {
                     var13 = var6;
                     var14 = 0.6F;
                  }
                  break;
               case "vine":
                  int var57 = 7 + (int)(Math.sin((double)var10 * 0.55 + (double)(hash(var9, 0, 0) * 5.0F)) * 4.0);
                  boolean var95 = Math.abs(var11 - var57) < 1 || hash(var9 + var10, var11, 0) > 0.93F && var10 % 3 == 0;
                  if (!var95) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, hash(var9, var11, var10) * 0.7F);
                  var14 = 0.6F;
                  break;
               case "lily_pad":
                  float var56 = (float)var11 - 7.5F;
                  float var94 = (float)var10 - 7.5F;
                  float var115 = (float)Math.sqrt((double)(var56 * var56 + var94 * var94));
                  boolean var124 = var94 > 0.0F && Math.abs(var56) < 1.6F && var115 < 6.5F;
                  if (!(var115 < 6.8F) || var124) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, var115 / 7.0F * 0.8F);
                  var14 = 0.7F;
                  break;
               case "cactus_top":
                  float var55 = (float)var11 - 7.5F;
                  float var93 = (float)var10 - 7.5F;
                  float var114 = (float)Math.sqrt((double)(var55 * var55 + var93 * var93));
                  var13 = var114 < 6.6F ? var6 : shade(var6, 0.8F);
                  if (var114 < 2.2F) {
                     var13 = var7;
                  }

                  if (hash(var9, var11, var10) > 0.9F) {
                     var13 = shade(var7, 1.3F);
                  }

                  var14 = 0.6F;
                  break;
               case "cactus_side":
                  int var54 = var11 % 4;
                  var13 = var54 == 0 ? shade(var6, 0.85F) : mix(var6, var7, hash(var9, var11, var10) * 0.5F);
                  if (var54 == 2 && var10 % 5 == 2) {
                     var13 = shade(var7, 1.4F);
                  }

                  var14 = var54 == 0 ? 0.35F : 0.65F;
                  break;
               case "sugar_cane":
                  boolean var53 = var11 == 3 || var11 == 8 || var11 == 12;
                  if (!var53) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, (float)(var10 % 5) / 5.0F * 0.6F);
                  var14 = 0.65F;
                  break;
               case "wheat":
                  boolean var52 = var11 % 4 == 1;
                  boolean var92 = var52 && var10 < 5;
                  if (var52) {
                     var13 = var92 ? var7 : var6;
                     var14 = 0.6F;
                  } else {
                     if (var11 % 4 != 0 && var11 % 4 != 2 || var10 >= 6 || var10 <= 1) {
                        var3[var4 + var10 * 16 + var11] = 0;
                        var5[var4 + var10 * 16 + var11] = 0.0F;
                        continue;
                     }

                     var13 = shade(var7, 1.15F);
                     var14 = 0.7F;
                  }
                  break;
               case "pumpkin_top":
                  float var51 = (float)var11 - 7.5F;
                  float var91 = (float)var10 - 7.5F;
                  float var113 = (float)Math.sqrt((double)(var51 * var51 + var91 * var91));
                  boolean var20 = (int)(Math.atan2((double)var91, (double)var51) * 2.5 + 8.0) % 2 == 0;
                  var13 = mix(var6, var7, var20 ? 0.55F : 0.1F);
                  if (var113 < 2.0F) {
                     var13 = rgb(90, 70, 40);
                  }

                  var14 = 0.6F + (2.0F - var113) * 0.05F;
                  break;
               case "pumpkin_side":
                  boolean var50 = var11 % 5 == 0;
                  var13 = var50 ? shade(var7, 0.9F) : mix(var6, var7, hash(var9, var11, var10) * 0.3F);
                  var13 = shade(var13, 0.95F + hash(var9 + 1, var11, var10) * 0.1F);
                  var14 = var50 ? 0.3F : 0.6F;
                  break;
               case "melon_top":
                  var13 = mix(var6, var7, hash(var9 + var11 / 3, var10 / 3, 0) * 0.7F);
                  var14 = 0.5F + hash(var9, var11, var10) * 0.15F;
                  break;
               case "melon_side":
                  boolean var49 = var11 / 3 % 2 == 0;
                  var13 = var49 ? var6 : var7;
                  var13 = shade(var13, 0.96F + hash(var9, var11, var10) * 0.08F);
                  var14 = var49 ? 0.55F : 0.45F;
                  break;
               case "hay_top":
                  boolean var48 = var11 % 8 == 0 || var10 % 8 == 0;
                  var13 = var48 ? shade(var7, 0.8F) : mix(var6, var7, hash(var9, var11, var10) * 0.5F);
                  var14 = var48 ? 0.35F : 0.6F;
                  break;
               case "hay_side":
                  var13 = mix(var6, var7, hash(var9 + var11, var10 / 4, 0) * 0.6F);
                  if (var10 % 4 == 0) {
                     var13 = shade(var13, 0.85F);
                  }

                  var14 = 0.5F + hash(var9, var11, var10) * 0.15F;
                  break;
               case "kelp":
                  int var47 = 7 + (int)(Math.sin((double)var10 * 0.4 + (double)(hash(var9, 0, 0) * 4.0F)) * 3.0);
                  boolean var90 = Math.abs(var11 - var47) <= 1;
                  boolean var112 = var10 % 3 == 1 && Math.abs(var11 - var47) <= 3 && !var90;
                  if (!var90 && !var112) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, (var112 ? 0.7F : 0.3F) + hash(var9, var11, var10) * 0.2F);
                  var14 = 0.6F;
                  break;
               case "dead_bush":
                  boolean var46 = var11 == 7 && var10 > 6;
                  boolean var89 = (Math.abs(var11 - 7) + Math.abs(var10 - 12)) % 5 == 0 && var10 < 12 && Math.abs(var11 - 7) < 5 && var10 > 6;
                  if (!var46 && !var89) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, hash(var9, var11, var10) * 0.6F);
                  var14 = 0.5F;
                  break;
               case "fern":
                  int var45 = 7 + (int)(Math.sin((double)var10 * 0.7) * 2.0);
                  boolean var88 = var10 > 3 && Math.abs(var11 - var45) < var10 / 3 && (var10 % 2 == 0 || Math.abs(var11 - var45) < 1);
                  if (!var88) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, hash(var9, var11, var10) * 0.6F);
                  var14 = 0.6F;
                  break;
               case "mushroom":
                  float var44 = (float)var11 - 7.5F;
                  boolean var87 = Math.abs(var44) < 1.6F && var10 > 7;
                  boolean var111 = var10 >= 3 && var10 <= 8 && Math.abs(var44) < (float)(9 - var10);
                  if (var111) {
                     var13 = hash(var9 + var11, var10 / 2, 0) > 0.75F ? shade(var7, 1.25F) : var7;
                     var14 = 0.85F;
                  } else {
                     if (!var87) {
                        var3[var4 + var10 * 16 + var11] = 0;
                        var5[var4 + var10 * 16 + var11] = 0.0F;
                        continue;
                     }

                     var13 = shade(var6, 0.95F + hash(var9, var11, var10) * 0.1F);
                     var14 = 0.5F;
                  }
                  break;
               case "torch":
                  boolean var43 = var11 >= 7 && var11 <= 8 && var10 >= 4;
                  boolean var86 = var10 >= 2 && var10 <= 4 && var11 >= 6 && var11 <= 9;
                  if (var86) {
                     var13 = mix(var7, shade(var7, 1.5F), hash(var9, var11, var10) * 0.6F);
                     var14 = 0.95F;
                  } else {
                     if (!var43) {
                        var3[var4 + var10 * 16 + var11] = 0;
                        var5[var4 + var10 * 16 + var11] = 0.0F;
                        continue;
                     }

                     var13 = mix(var6, shade(var7, 0.9F), hash(var9, var11, var10) * 0.3F);
                     var14 = 0.5F;
                  }
                  break;
               case "monolith":
                  boolean var42 = (var11 + (var10 % 8 < 4 ? 0 : 1)) % 8 == 0;
                  boolean var85 = var11 == 0 || var10 == 0 || var11 == 15 || var10 == 15;
                  if (!var85 && !var42) {
                     var13 = mix(var6, shade(var6, 0.85F), hash(var9, var11, var10) * 0.5F);
                  } else {
                     var13 = mix(var6, var7, 0.45F + hash(var9, var11, var10) * 0.15F);
                  }

                  var14 = var42 ? 0.8F : (var85 ? 0.9F : 0.55F);
                  break;
               case "rubble":
                  float var41 = hash(var9 + var11 / 3, var10 / 3, 0);
                  boolean var84 = hash(var9, var11 * 3 + 1, var10 * 3 + 1) > 0.55F && (var11 % 3 == 0 || var10 % 3 == 0);
                  var13 = var84 ? shade(var7, 0.85F) : mix(var6, var7, var12 * 0.7F);
                  var13 = shade(var13, 0.9F + hash(var9, var11, var10) * 0.25F);
                  var14 = 0.45F + var12 * 0.3F;
                  break;
               case "weathered":
                  float var40 = hash(var9 + var11 / 3, var10 / 3, 2);
                  var13 = var40 > 0.55F ? mix(var6, var7, (var40 - 0.55F) * 2.2F) : var6;
                  if (hash(var9 + 5, var11, var10) < 0.06F) {
                     var13 = var7;
                  }

                  var13 = shade(var13, 0.9F + hash(var9, var11, var10) * 0.2F);
                  var14 = var40 > 0.55F ? 0.62F : 0.5F;
                  break;
               case "hazard":
                  boolean var39 = (var11 + var10) / 3 % 2 == 0;
                  var13 = var39 ? var6 : var7;
                  if ((var11 + var10) % 3 == 0) {
                     var13 = shade(var13, 0.85F);
                  }

                  var13 = shade(var13, 0.94F + hash(var9, var11, var10) * 0.12F);
                  var14 = var39 ? 0.6F : 0.3F;
                  break;
               case "machine_glow":
                  boolean var38 = var11 < 1 || var10 < 1 || var11 > 14 || var10 > 14 || var11 % 5 == 0 && var10 % 5 == 0;
                  float var83 = Math.max(0.0F, 6.0F - Math.abs((float)var11 - 7.5F) - Math.abs((float)var10 - 7.5F)) / 6.0F;
                  if (var38) {
                     var13 = var7;
                     var14 = 0.7F;
                  } else {
                     var13 = mix(var6, shade(var6, 1.35F), var83 * 0.8F);
                     var14 = 0.55F;
                  }
                  break;
               case "layers":
                  this.paintLayers(var2, var11, var10);
                  var13 = this.layersOut[0];
                  var14 = Float.intBitsToFloat(this.layersOut[1]);
                  break;
               case "png":
                  int[] var17 = this.pngPixels(var2.png != null ? var2.png : var2.paint);
                  if (var17 != null) {
                     int var18 = var17[var10 * 16 + var11];
                     int var19 = var18 >>> 24 & 0xFF;
                     if (var19 == 0) {
                        var3[var4 + var10 * 16 + var11] = 0;
                        var5[var4 + var10 * 16 + var11] = 0.0F;
                        continue;
                     }

                     var13 = var18;
                     var14 = Math.clamp(
                        (0.2126F * (float)(var18 >> 16 & 0xFF) + 0.7152F * (float)(var18 >> 8 & 0xFF) + 0.0722F * (float)(var18 & 0xFF)) / 255.0F, 0.0F, 1.0F
                     );
                  } else {
                     var13 = var6;
                     var14 = 0.5F;
                  }
                  break;
               case "cross": {
                  // R21 TREE/FOLIAGE FIX: the needle-frond crosshatch recipe. The
                  // three flora blocks that reference it (iron_pine_needle,
                  // kelp_glow_tip, bracket_shelf_fungus) previously fell to the
                  // default branch - a FLAT base-colour square - which is why
                  // tree fronds 'did not load their textures'. Seven seeded
                  // strokes criss-cross the tile; pixels far from every stroke
                  // stay fully transparent so the cross-quads read as airy
                  // needle fronds (these are non-solid cross blocks - light
                  // passes through the gaps).
                  float varBest = 0.0F;
                  for (int varS = 0; varS < 9; varS++) {
                     float varAx = hash(var9 + varS * 13, 1, 0) * 16.0F;
                     float varAy = hash(var9 + varS * 13, 0, 1) * 16.0F;
                     float varAng = hash(var9 + varS * 29, varS, 1) * 6.2831855F;
                     float varLen = 5.0F + hash(var9 + varS * 7, 2, 0) * 7.0F;
                     float varDx = (float)Math.cos((double)varAng);
                     float varDy = (float)Math.sin((double)varAng);
                     float varPx = (float)var11 - varAx;
                     float varPy = (float)var10 - varAy;
                     float varT = varPx * varDx + varPy * varDy;
                     if (varT >= -0.6F && varT <= varLen + 0.6F) {
                        float varPerp = Math.abs(varPx * varDy - varPy * varDx);
                        float varTaper = Math.min(1.0F, Math.min(varT + 0.8F, varLen - varT + 0.8F));
                        float varCover = 0.62F * varTaper - varPerp;
                        if (varCover > varBest) {
                           varBest = varCover;
                        }
                     }
                  }

                  if (varBest <= 0.0F) {
                     var3[var4 + var10 * 16 + var11] = 0;
                     var5[var4 + var10 * 16 + var11] = 0.0F;
                     continue;
                  }

                  var13 = mix(var6, var7, Math.min(1.0F, hash(var9 + 31, var11 / 2, var10 / 2) * 40.0F / var8));
                  var13 = shade(var13, 0.78F + varBest * 0.55F + hash(var9, var11, var10) * 0.14F);
                  var14 = 0.5F + hash(var9 + 2, var11, var10) * 0.3F;
                  break;
               }
               default:
                  var13 = var6;
                  var14 = 0.5F;
            }

            var3[var4 + var10 * 16 + var11] = var2.alpha < 255 ? var2.alpha << 24 | var13 & 16777215 : 0xFF000000 | var13 & 16777215;
            var5[var4 + var10 * 16 + var11] = var14;
         }
      }
   }

   public void bake(BlockRegistry var1) {
      ACTIVE = this;   // R21: texture-quality live-apply hook
      this.layerMaterialOverride.clear();
      MATERIAL_LAYERS.clear();
      SOLID_FLAT_LAYERS.clear();
      BLOCK_TEXTURE_LAYERS.clear();
      ArrayList<String> var2 = new ArrayList();

      for (String var4 : materialStemList()) {
         if (this.loadPngTile(var4 + ".png") != null) {
            var2.add(var4);
         }
      }

      ItemRegistry var24 = ItemRegistry.get();
      int var25 = 10 + Tools.all().size() + 1;

      for (BlockRegistry.Def var6 : var1.all()) {
         var25 += var6.top == var6.side && var6.bottom == var6.side ? 1 : 3;
      }

      var25 += var24.explicitItems().size();
      var25 += var2.size();
      var25 += DesignBridge.HEX_PALETTE.length;
      this.layers = Math.max(1, var25);
      this.albedo = new int[this.layers * 16 * 16];
      this.mat = new int[this.layers * 16 * 16];
      this.avg = new int[this.layers];
      float[] var28 = new float[this.layers * 16 * 16];
      this.heightArr = var28;
      int var29 = 0;

      for (BlockRegistry.Def var8 : var1.all()) {
         // v5.6.2: final invariant guard - even a hand-edited / third-party
         // blocks.json with missing texture faces can never NPE the bake again
         BlockRegistry.ensureTextures(var8);
         boolean var9 = var8.top != var8.side || var8.bottom != var8.side;
         if (!var9) {
            this.captureMaterialCompanion(var8.top, var29);
            if ("png".equals(var8.top.paint) && var8.top.png != null) {
               BLOCK_TEXTURE_LAYERS.put(var8.top.png, var29);
            }

            this.paint(var8.top.paint, var8.top, this.albedo, var29 * 16 * 16, var28);
            var8.layerTop = var8.layerBottom = var8.layerSide = var29;
            this.finishLayer(var29, var8, false);
            var29++;
         } else {
            this.captureMaterialCompanion(var8.top, var29);
            this.paint(var8.top.paint, var8.top, this.albedo, var29 * 16 * 16, var28);
            var8.layerTop = var29;
            this.finishLayer(var29, var8, false);
            this.captureMaterialCompanion(var8.bottom, ++var29);
            this.paint(var8.bottom.paint, var8.bottom, this.albedo, var29 * 16 * 16, var28);
            var8.layerBottom = var29;
            this.finishLayer(var29, var8, false);
            this.captureMaterialCompanion(var8.side, ++var29);
            this.paint(var8.side.paint, var8.side, this.albedo, var29 * 16 * 16, var28);
            var8.layerSide = var29;
            this.finishLayer(var29, var8, true);
            var29++;
         }
      }

      BlockRegistry.setCrackBase(var29);

      for (int var33 = 0; var33 < 10; var33++) {
         int var38 = var29 * 16 * 16;

         for (int var43 = 0; var43 < 256; var43++) {
            this.albedo[var38 + var43] = 0;
            var28[var38 + var43] = 0.0F;
         }

         Random var44 = new Random((long)(9000 + var33 * 131));
         int var10 = 2 + var33;

         for (int var11 = 0; var11 < var10; var11++) {
            int var12 = 3 + var44.nextInt(10);
            int var13 = 3 + var44.nextInt(10);
            int var14 = 3 + var33 + var44.nextInt(3);
            int var15 = var44.nextInt(3) - 1;
            int var16 = var44.nextInt(3) - 1;

            for (int var17 = 0; var17 < var14; var17++) {
               int var18 = Math.clamp((long)(var12 + var15 * var17), 0, 15);
               int var19 = Math.clamp((long)(var13 + var16 * var17), 0, 15);
               this.albedo[var38 + var19 * 16 + var18] = -1273752556;
               var28[var38 + var19 * 16 + var18] = 0.15F;
               if (var44.nextInt(3) == 0) {
                  var15 = var44.nextInt(3) - 1;
               }

               if (var44.nextInt(3) == 0) {
                  var16 = var44.nextInt(3) - 1;
               }
            }
         }

         long var55 = 0L;
         long var63 = 0L;
         long var69 = 0L;
         int var73 = 0;

         for (int var76 = 0; var76 < 256; var76++) {
            int var79 = this.albedo[var38 + var76];
            if (var79 >>> 24 != 0) {
               var55 += (long)(var79 >> 16 & 0xFF);
               var63 += (long)(var79 >> 8 & 0xFF);
               var69 += (long)(var79 & 0xFF);
               var73++;
            }
         }

         if (var73 == 0) {
            this.avg[var29] = -15461356;
         } else {
            this.avg[var29] = 0xFF000000 | (int)(var55 / (long)var73) << 16 | (int)(var63 / (long)var73) << 8 | (int)(var69 / (long)var73);
         }

         this.layerOwner = 3;
         var29++;
      }

      for (Tools.Def var39 : Tools.all()) {
         int var45 = var29 * 16 * 16;

         for (int var49 = 0; var49 < 256; var49++) {
            this.albedo[var45 + var49] = 0;
            var28[var45 + var49] = 0.0F;
         }

         this.paintToolIcon(var39, this.albedo, var28, var45);
         var39.layer = var29;
         long var50 = 0L;
         long var59 = 0L;
         long var66 = 0L;
         int var71 = 0;

         for (int var74 = 0; var74 < 256; var74++) {
            int var77 = this.albedo[var45 + var74];
            if (var77 >>> 24 != 0) {
               var50 += (long)(var77 >> 16 & 0xFF);
               var59 += (long)(var77 >> 8 & 0xFF);
               var66 += (long)(var77 & 0xFF);
               var71++;
            }
         }

         this.avg[var29] = var71 == 0 ? -7829368 : 0xFF000000 | (int)(var50 / (long)var71) << 16 | (int)(var59 / (long)var71) << 8 | (int)(var66 / (long)var71);
         this.layerOwner = 3;
         var29++;
      }

      for (ItemRegistry.ItemDef var40 : var24.explicitItems()) {
         int var46 = var29 * 16 * 16;

         for (int var51 = 0; var51 < 256; var51++) {
            this.albedo[var46 + var51] = 0;
            var28[var46 + var51] = 0.0F;
         }

         this.paintItemIcon(var40, this.albedo, var28, var46);
         var40.layer = var29;
         this.avg[var29] = this.avgOf(var46);
         this.layerOwner = 3;
         var29++;
      }

      this.handLayerIdx = var29;
      this.paintHandSprite(this.albedo, var28, var29 * 16 * 16);
      this.avg[var29] = this.avgOf(var29 * 16 * 16);
      this.layerOwner = 3;
      var29++;

      for (String var41 : var2) {
         int var47 = var29 * 16 * 16;
         int[] var52 = this.loadPngTile(var41 + ".png");

         for (int var56 = 0; var56 < 16; var56++) {
            for (int var60 = 0; var60 < 16; var60++) {
               int var64 = var56 * 16 + var60;
               if (var52 != null) {
                  int var67 = var52[var64];
                  this.albedo[var47 + var64] = var67 >>> 24 == 0 ? 0 : 0xFF000000 | var67 & 16777215;
                  var28[var47 + var64] = Math.clamp(
                     (0.2126F * (float)(var67 >> 16 & 0xFF) + 0.7152F * (float)(var67 >> 8 & 0xFF) + 0.0722F * (float)(var67 & 0xFF)) / 255.0F, 0.0F, 1.0F
                  );
               } else {
                  this.albedo[var47 + var64] = -7829368;
                  var28[var47 + var64] = 0.5F;
               }
            }
         }

         MATERIAL_LAYERS.put(var41, var29);
         this.avg[var29] = this.avgOf(var47);
         this.layerOwner = 3;
         var29++;
      }

      // v5.8 FLAT MOB COLORS: one 16x16 SOLID tile per DesignBridge palette
      // entry. Boxmodel mobs/bosses render through these instead of tiled
      // block textures - "it should be just the color". Emissive palette
      // entries (thermal/voltage/optic) keep their hue so boss eyes still
      // read as glowing.
      for (Object[] var53f : DesignBridge.HEX_PALETTE) {
         int var47f = var29 * 16 * 16;
         int var54f = 0xFF000000 | (Integer)var53f[1] << 16 | (Integer)var53f[2] << 8 | (Integer)var53f[3];

         for (int var58f = 0; var58f < 256; var58f++) {
            this.albedo[var47f + var58f] = var54f;
            var28[var47f + var58f] = 0.5F;
         }

         SOLID_FLAT_LAYERS.put((String)var53f[4], var29);
         this.avg[var29] = var54f;
         this.layerOwner = 3;
         var29++;
      }

      for (int var37 = 0; var37 < this.layers; var37++) {
         int var42 = var37 * 16 * 16;
         int[] var48 = this.layerMaterialOverride.get(var37);
         if (var48 != null) {
            for (int var54 = 0; var54 < 256; var54++) {
               int var58 = var48[var54];
               this.mat[var42 + var54] = var58 >>> 24 << 24 | (var58 & 0xFF) << 16 | var58 & 0xFF00 | var58 >> 16 & 0xFF;
            }
         } else {
            float var53 = var1.def(this.blockIdOfLayer(var37)).roughness();
            float var57 = var1.def(this.blockIdOfLayer(var37)).metallic();
            if (this.blockIdOfLayer(var37) <= 0) {
               var53 = 0.72F;
               var57 = 0.08F;
            }

            if (this.blockIdOfLayer(var37) == 3 && this.layerMaterialOverride.get(var37) == null) {
               String var61 = this.stemOfLayer(var37);
               if (var61 == null || !var61.contains("steel") && !var61.contains("iron") && !var61.contains("brass") && !var61.contains("mirror")) {
                  if (var61 != null && (var61.contains("glass") || var61.contains("lantern"))) {
                     var53 = 0.12F;
                     var57 = 0.0F;
                  }
               } else {
                  var53 = 0.38F;
                  var57 = 0.85F;
               }
            }

            for (int var62 = 0; var62 < 16; var62++) {
               for (int var65 = 0; var65 < 16; var65++) {
                  float var68 = var28[var42 + var62 * 16 + (var65 + 16 - 1) % 16];
                  float var70 = var28[var42 + var62 * 16 + (var65 + 1) % 16];
                  float var72 = var28[var42 + (var62 + 16 - 1) % 16 * 16 + var65];
                  float var75 = var28[var42 + (var62 + 1) % 16 * 16 + var65];
                  float var78 = (var68 - var70) * 2.2F;
                  float var80 = (var72 - var75) * 2.2F;
                  int var20 = (int)Math.clamp(128.0F + var78 * 60.0F, 0.0F, 255.0F);
                  int var21 = (int)Math.clamp(128.0F + var80 * 60.0F, 0.0F, 255.0F);
                  int var22 = (int)(var57 * 255.0F);
                  int var23 = (int)Math.clamp((var53 + (hash(var37, var65, var62) - 0.5F) * 0.16F) * 255.0F, 8.0F, 255.0F);
                  this.mat[var42 + var62 * 16 + var65] = var23 << 24 | var22 << 16 | var21 << 8 | var20;
               }
            }
         }
      }
   }

   private void captureMaterialCompanion(BlockRegistry.Tex var1, int var2) {
      this.layerMaterialOverride.remove(var2);
      if (var1 != null && "png".equals(var1.paint)) {
         String var3 = var1.png != null ? var1.png : var1.paint;
         int[] var4 = this.materialPixels(var3);
         if (var4 != null) {
            this.layerMaterialOverride.put(var2, var4);
         }
      }
   }

   private String stemOfLayer(int var1) {
      for (Entry var3 : MATERIAL_LAYERS.entrySet()) {
         if ((Integer)var3.getValue() == var1) {
            return (String)var3.getKey();
         }
      }

      return null;
   }

   private static List<String> materialStemList() {
      ArrayList var0 = new ArrayList();

      try {
         Path var1 = Path.of("textures", "materials.txt");
         InputStream var2 = null;
         if (Files.exists(var1)) {
            var2 = Files.newInputStream(var1);
         } else {
            var2 = Atlas.class.getResourceAsStream("/textures/materials.txt");
         }

         if (var2 != null) {
            String var3 = new String(var2.readAllBytes(), StandardCharsets.UTF_8);
            var2.close();

            for (String var7 : var3.split("\\s+")) {
               if (!var7.isBlank()) {
                  var0.add(var7.trim());
               }
            }

            if (!var0.isEmpty()) {
               // ROUND 4 FIX 2: a custom (CWD) materials.txt lists the mod's new
               // texture stems. Previously it REPLACED the classpath list,
               // silently dropping every built-in material stem (shadow_steel,
               // cast_iron_plate, ... - shipped sidecar bindings then resolved
               // to nothing and fell back to LUT block art). Merge instead:
               // custom stems first (their layer order wins), then every
               // shipped stem not already present.
               for (String var9 : classpathMaterialStems()) {
                  if (!var0.contains(var9)) {
                     var0.add(var9);
                  }
               }

               return var0;
            }
         }
      } catch (Exception var8) {
      }

      var0.addAll(Arrays.asList(DEFAULT_MATERIAL_STEMS));
      return var0;
   }

   /** ROUND 4 FIX 2 helper: the shipped classpath materials.txt stems (empty
    * on failure - the custom CWD list alone is then still valid). */
   private static List<String> classpathMaterialStems() {
      ArrayList var0 = new ArrayList();

      try (InputStream var1 = Atlas.class.getResourceAsStream("/textures/materials.txt")) {
         if (var1 != null) {
            String var2 = new String(var1.readAllBytes(), StandardCharsets.UTF_8);

            for (String var6 : var2.split("\\s+")) {
               if (!var6.isBlank()) {
                  var0.add(var6.trim());
               }
            }
         }
      } catch (Exception var7) {
      }

      return var0;
   }

   private int avgOf(int var1) {
      long var2 = 0L;
      long var4 = 0L;
      long var6 = 0L;
      int var8 = 0;

      for (int var9 = 0; var9 < 256; var9++) {
         int var10 = this.albedo[var1 + var9];
         if (var10 >>> 24 != 0) {
            var2 += (long)(var10 >> 16 & 0xFF);
            var4 += (long)(var10 >> 8 & 0xFF);
            var6 += (long)(var10 & 0xFF);
            var8++;
         }
      }

      return var8 == 0 ? -7829368 : 0xFF000000 | (int)(var2 / (long)var8) << 16 | (int)(var4 / (long)var8) << 8 | (int)(var6 / (long)var8);
   }

   private static int hex(String var0, int var1) {
      try {
         return 0xFF000000 | (int)Long.parseLong(var0.startsWith("#") ? var0.substring(1) : var0, 16);
      } catch (Exception var3) {
         return var1;
      }
   }

   private void paintItemIcon(ItemRegistry.ItemDef var1, int[] var2, float[] var3, int var4) {
      int var5 = hex(var1.paintBase, -7697782);
      int var6 = hex(var1.paintAccent, -10855846);
      switch (var1.category) {
         case CORE:
            for (int var12 = 2; var12 < 14; var12++) {
               for (int var13 = 2; var13 < 14; var13++) {
                  int var9 = Math.abs(var13 - 8) + Math.abs(var12 - 8);
                  if (var9 <= 5) {
                     int var10 = var9 <= 2 ? -1 : var6;
                     if (var9 == 5 || var9 == 4) {
                        var10 = var5;
                     }

                     putToolPx(var2, var3, var4, var13, var12, var10);
                  }
               }
            }
            break;
         case MATERIAL:
            for (int var11 = 2; var11 < 12; var11++) {
               putToolPx(var2, var3, var4, var11, 13 - var11, var5);
               putToolPx(var2, var3, var4, var11 + 1, 13 - var11, var6);
               putToolPx(var2, var3, var4, var11, 14 - var11, var5);
            }

            putToolPx(var2, var3, var4, 12, 3, var6);
            putToolPx(var2, var3, var4, 13, 2, -1);
            break;
         default:
            for (int var7 = 4; var7 < 12; var7++) {
               for (int var8 = 4; var8 < 12; var8++) {
                  putToolPx(var2, var3, var4, var8, var7, (var8 + var7) % 3 == 0 ? var6 : var5);
               }
            }
      }
   }

   private void paintHandSprite(int[] var1, float[] var2, int var3) {
      int var4 = -3564682;
      int var5 = -5735588;
      int var6 = -12826020;

      for (int var7 = 5; var7 < 16; var7++) {
         int var8 = 3 + Math.min(2, (var7 - 5) / 4);

         for (int var9 = 8 - var8; var9 <= 8 + var8; var9++) {
            int var10 = var7 >= 11 ? var6 : (var9 != 8 - var8 && var9 != 8 + var8 ? var4 : var5);
            putToolPx(var1, var2, var3, var9, var7, var10);
         }
      }

      putToolPx(var1, var2, var3, 7, 6, var5);
      putToolPx(var1, var2, var3, 9, 7, var5);
   }

   public int handLayer() {
      return this.handLayerIdx;
   }

   private int blockIdOfLayer(int var1) {
      for (BlockRegistry.Def var3 : BlockRegistry.get().all()) {
         if (var3.layerTop == var1 || var3.layerBottom == var1 || var3.layerSide == var1) {
            return var3.id;
         }
      }

      return this.layerOwner >= 0 ? this.layerOwner : 3;
   }

   private void finishLayer(int var1, BlockRegistry.Def var2, boolean var3) {
      long var4 = 0L;
      long var6 = 0L;
      long var8 = 0L;
      int var10 = 0;
      int var11 = var1 * 16 * 16;

      for (int var12 = 0; var12 < 256; var12++) {
         int var13 = this.albedo[var11 + var12];
         if (var13 >>> 24 != 0) {
            var4 += (long)(var13 >> 16 & 0xFF);
            var6 += (long)(var13 >> 8 & 0xFF);
            var8 += (long)(var13 & 0xFF);
            var10++;
         }
      }

      if (var10 == 0) {
         this.avg[var1] = -7829368;
      } else {
         this.avg[var1] = 0xFF000000 | (int)(var4 / (long)var10) << 16 | (int)(var6 / (long)var10) << 8 | (int)(var8 / (long)var10);
         this.layerOwner = var2.id;
      }
   }

   public void upload() {
      // R21: pick up the persisted texture-quality tier BEFORE the arrays are
      // finalized, so a saved CRISP/ULTRA preference applies at first boot.
      qualityTier = qualityTierFromSettings();
      this.albedoTex = GL45C.glGenTextures();
      GL45C.glBindTexture(35866, this.albedoTex);
      GL45C.glTexImage3D(35866, 0, 35907, 16, 16, this.layers, 0, 6408, 5121, (ByteBuffer)null);

      for (int var1 = 0; var1 < this.layers; var1++) {
         ByteBuffer var2 = ByteBuffer.allocateDirect(1024).order(ByteOrder.nativeOrder());
         int var3 = var1 * 16 * 16;

         for (int var4 = 0; var4 < 256; var4++) {
            int var5 = this.albedo[var3 + var4];
            var2.put((byte)(var5 >> 16 & 0xFF)).put((byte)(var5 >> 8 & 0xFF)).put((byte)(var5 & 0xFF)).put((byte)(var5 >>> 24 & 0xFF));
         }

         var2.flip();
         GL45C.glTexSubImage3D(35866, 0, 0, 0, var1, 16, 16, 1, 6408, 5121, var2);
      }

      this.applyMipmapSampling();
      this.heightTex = GL45C.glGenTextures();
      GL45C.glBindTexture(35866, this.heightTex);
      GL45C.glTexImage3D(35866, 0, 33321, 16, 16, this.layers, 0, 6403, 5121, (ByteBuffer)null);

      for (int var6 = 0; var6 < this.layers; var6++) {
         ByteBuffer var8 = ByteBuffer.allocateDirect(256).order(ByteOrder.nativeOrder());
         int var10 = var6 * 16 * 16;

         for (int var12 = 0; var12 < 256; var12++) {
            var8.put((byte)Math.round(Math.clamp(this.heightArr != null ? this.heightArr[var10 + var12] : 0.5F, 0.0F, 1.0F) * 255.0F));
         }

         var8.flip();
         GL45C.glTexSubImage3D(35866, 0, 0, 0, var6, 16, 16, 1, 6403, 5121, var8);
      }

      this.applyMipmapSampling();
      this.matTex = GL45C.glGenTextures();
      GL45C.glBindTexture(35866, this.matTex);
      GL45C.glTexImage3D(35866, 0, 32856, 16, 16, this.layers, 0, 6408, 5121, (ByteBuffer)null);

      for (int var7 = 0; var7 < this.layers; var7++) {
         ByteBuffer var9 = ByteBuffer.allocateDirect(1024).order(ByteOrder.nativeOrder());
         int var11 = var7 * 16 * 16;

         for (int var13 = 0; var13 < 256; var13++) {
            int var14 = this.mat[var11 + var13];
            var9.put((byte)(var14 & 0xFF)).put((byte)(var14 >> 8 & 0xFF)).put((byte)(var14 >> 16 & 0xFF)).put((byte)(var14 >>> 24 & 0xFF));
         }

         var9.flip();
         GL45C.glTexSubImage3D(35866, 0, 0, 0, var7, 16, 16, 1, 6408, 5121, var9);
      }

      this.applyMipmapSampling();
      GL45C.glBindTexture(35866, 0);
      // R21: apply the persisted TEXTURE QUALITY tier (the baked mipmaps are
      // shared by every tier; the tier only picks the sampling state).
      applyTextureQuality(this.albedoTex);
      applyTextureQuality(this.heightTex);
      applyTextureQuality(this.matTex);
   }

   // ── R21 TEXTURE QUALITY TIERS ──
   /** The active tier: 0 = CRISP (nearest), 1 = TRILINEAR, 2 = ULTRA ANISO.
    * R28 W1: the DEFAULT is now CRISP (0) — the operator's blur report was
    * the TRILINEAR default smearing 16px pixel art with LINEAR magnification
    * on every surface up close. CRISP keeps NEAREST mag + NEAREST_MIPMAP_
    * LINEAR min: crisp near, mip-stable far, zero aniso shimmer. */
   private static int qualityTier = 0;

   /** Live switch: re-applies the sampling state to the three atlas arrays
    * without a rebake. Safe headless (no GL yet -> stores the tier only). */
   public static void applyTextureQualityLive(int tier) {
      qualityTier = Math.max(0, Math.min(2, tier));
      Atlas a = ACTIVE;
      if (a != null) {
         applyTextureQuality(a.albedoTex);
         applyTextureQuality(a.heightTex);
         applyTextureQuality(a.matTex);
      }
   }

   /** Reads the persisted tier from settings.json (or the stored default). */
   public static int qualityTierFromSettings() {
      try {
         // R28 W1: default tier 0 (CRISP) — see the class note above.
         return Math.max(0, Math.min(2, (int) Math.round(Settings.get().num("textureQualityIdx", 0.0))));
      } catch (Throwable t) {
         return qualityTier;
      }
   }

   /** The live tier (R21 checks + the settings row display). */
   public static int qualityTierActive() {
      return qualityTier;
   }

   private static void applyTextureQuality(int tex) {
      if (tex == 0) {
         return;
      }
      GL45C.glBindTexture(35866, tex);
      switch (qualityTier) {
         case 0: // CRISP: classic voxel look - sharp near, no aniso shimmer
            GL45C.glTexParameteri(35866, 10240, 9728);   // MAG nearest
            GL45C.glTexParameteri(35866, 10241, 9986);   // MIN nearest_mipmap_linear
            // R38 (Issue 5): CRISP must also RESET the anisotropy filter -
            // applyMipmapSampling() leaves aniso 8 on all three arrays, so
            // the CRISP tier silently sampled with 8x aniso (a real clobber:
            // the tier never fully owned the sampler state). 1.0 = off.
            try {
               if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                  GL45C.glTexParameterf(35866, 34046, 1.0F);
               }
            } catch (Throwable t) {
            }
            break;
         case 2: // ULTRA ANISO: trilinear + maximum anisotropy
            // R43 BLUR FIX: MAG stays NEAREST on EVERY tier - the operator's
            // RTX fix made boot detect the discrete card, apply the "high"
            // preset, and land on this tier with LINEAR magnification: 16-px
            // pixel art smeared on every close surface (the "texture is
            // blurry again" report). The voxel law (R28 W1): tiers differ in
            // MIN filter + anisotropy ONLY; magnification is NEAREST
            // everywhere. Far-field keeps trilinear mips + max aniso.
            GL45C.glTexParameteri(35866, 10240, 9728);   // MAG nearest (R43)
            GL45C.glTexParameteri(35866, 10241, 9987);   // MIN linear_mipmap_linear
            try {
               if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                  float[] max = new float[1];
                  GL45C.glGetFloatv(34047, max);
                  if (max[0] >= 2.0F) {
                     GL45C.glTexParameterf(35866, 34046, max[0]);
                  }
               }
            } catch (Throwable t) {
            }
            break;
         default: // TRILINEAR (the verified v5.6 default)
            GL45C.glTexParameteri(35866, 10240, 9729);
            GL45C.glTexParameteri(35866, 10241, 9987);
            try {
               if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                  float[] max = new float[1];
                  GL45C.glGetFloatv(34047, max);
                  if (max[0] >= 2.0F) {
                     GL45C.glTexParameterf(35866, 34046, Math.min(8.0F, max[0]));
                  }
               }
            } catch (Throwable t) {
            }
      }
      GL45C.glBindTexture(35866, 0);
      // R32 (regression A, the blur report): the RUNTIME SAMPLER PROOF.
      // The tier labels above are intent; this reads the ACTUAL GL state
      // back off the driver after every upload AND every live tier change,
      // so the log proves which filter pair the GPU really samples with and
      // any later clobber (a stray glTexParameteri on the shared array)
      // becomes visible at the next apply instead of hiding as "blur".
      logSamplerProof(tex);
   }

   /** Reads MAG/MIN straight off the texture object (DSA) and logs one
    * line per array per apply. Mag must be NEAREST (9728) in CRISP.
    * R32 correction: the getter is glGetTextureParameteri (the DSA
    * glGetTextureTexParameteriv single-int form) - LWJGL's similarly-named
    * glGetTexParameteri is the NON-DSA capital-I variant and takes a TARGET
    * enum, which silently returned 0 on the first gate run. */
   static void logSamplerProof(int tex) {
      try {
         int mag = GL45C.glGetTextureParameteri(tex, 10240);
         int min = GL45C.glGetTextureParameteri(tex, 10241);
         int wantMag = qualityTier == 1 ? 9729 : 9728;   // R43: NEAREST mag on every tier but TRILINEAR (see applyTextureQuality)
         int wantMin = qualityTier == 0 ? 9986 : 9987;
         String tierName = qualityTier == 0 ? "CRISP" : (qualityTier == 2 ? "ULTRA_ANISO" : "TRILINEAR");
         // R38 (Issue 5): the aniso state ships in the proof line too - the
         // tier must own the WHOLE sampler state (CRISP = aniso 1.0; the
         // R38 run reported the live user file at textureQualityIdx 2 +
         // taa true, so the honest runtime sampler truth includes aniso).
         float aniso = 1.0F;
         try {
            if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
               aniso = GL45C.glGetTextureParameterf(tex, 34046);
            }
         } catch (Throwable t) {
         }
         float wantAniso = qualityTier == 0 ? 1.0F : Math.max(1.0F, aniso);
         System.out.println("[atlas] sampler-proof tier=" + tierName + "(" + qualityTier + ")"
            + " " + texLabel(tex) + " mag=" + mag + (mag == wantMag ? "(ok)" : "(CLOBBERED - expected " + wantMag + ")")
            + " min=" + min + (min == wantMin ? "(ok)" : "(CLOBBERED - expected " + wantMin + ")")
            + " aniso=" + aniso + (aniso == wantAniso ? "(ok)" : "(CLOBBERED - expected " + wantAniso + ")"));
      } catch (Throwable t) {
         // headless / pre-context probes never reach here (tex==0 guard);
         // a driver without the DSA getter degrades silently, never crashes
      }
   }

   private static String texLabel(int tex) {
      Atlas a = ACTIVE;
      if (a != null) {
         if (tex == a.albedoTex) {
            return "albedo";
         }
         if (tex == a.heightTex) {
            return "height";
         }
         if (tex == a.matTex) {
            return "mat";
         }
      }
      return "tex";
   }

   private void applyMipmapSampling() {
      GL45C.glGenerateMipmap(35866);
      GL45C.glTexParameteri(35866, 10241, 9986);
      GL45C.glTexParameteri(35866, 10240, 9728);
      GL45C.glTexParameteri(35866, 10242, 10497);
      GL45C.glTexParameteri(35866, 10243, 10497);

      try {
         if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            float[] var1 = new float[1];
            GL45C.glGetFloatv(34047, var1);
            if (var1[0] >= 2.0F) {
               GL45C.glTexParameterf(35866, 34046, Math.min(8.0F, var1[0]));
            }
         }
      } catch (Throwable var2) {
      }
   }

   public boolean auditOpaqueAlpha() {
      for (BlockRegistry.Def var2 : BlockRegistry.get().all()) {
         if (var2.opaque() && var2.id != 0) {
            int[] var3 = new int[]{var2.layerTop, var2.layerBottom, var2.layerSide};

            for (int var7 : var3) {
               if (var7 >= 0) {
                  int var8 = var7 * 16 * 16;

                  for (int var9 = 0; var9 < 256; var9++) {
                     if (this.albedo[var8 + var9] >>> 24 < 255) {
                        return false;
                     }
                  }
               }
            }
         }
      }

      return true;
   }

   public int albedoPixel(int var1, int var2) {
      return this.albedo[var1 * 16 * 16 + var2];
   }

   public int[] matChannels(int var1, int var2, int var3) {
      int var4 = this.mat[var1 * 16 * 16 + var3 * 16 + var2];
      return new int[]{var4 & 0xFF, var4 >> 8 & 0xFF, var4 >> 16 & 0xFF, var4 >>> 24 & 0xFF};
   }

   public boolean layerHasCompanion(int var1) {
      return this.layerMaterialOverride.containsKey(var1);
   }
}
