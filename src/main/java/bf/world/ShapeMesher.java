package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.phys.Aabb;
import java.util.ArrayList;
import java.util.List;

public final class ShapeMesher {
   private static final int[][] FACE_N = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
   private static final ShapeMesher.FormDef[] FORM_DEFS = buildFormDefs();
   public static final int FORMS = 20;

   private static ShapeMesher.Box e(int var0, int var1, int var2, int var3, int var4, int var5) {
      return new ShapeMesher.Box((double)var0 / 8.0, (double)var1 / 8.0, (double)var2 / 8.0, (double)var3 / 8.0, (double)var4 / 8.0, (double)var5 / 8.0);
   }

   private static ShapeMesher.FormDef[] buildFormDefs() {
      ArrayList<ShapeMesher.FormDef> var0 = new ArrayList<>(20);
      var0.add(null);
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.25, 1.0)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.25, 1.0)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), new ShapeMesher.Box(0.0, 0.5, 0.5, 1.0, 1.0, 1.0)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), new ShapeMesher.Box(0.0, 0.5, 0.5, 1.0, 1.0, 1.0)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.25, 0.25),
               new ShapeMesher.Box(0.0, 0.0, 0.25, 1.0, 0.5, 0.5),
               new ShapeMesher.Box(0.0, 0.0, 0.5, 1.0, 0.75, 0.75),
               new ShapeMesher.Box(0.0, 0.0, 0.75, 1.0, 1.0, 1.0)
            },
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.25, 0.25),
               new ShapeMesher.Box(0.0, 0.0, 0.25, 1.0, 0.5, 0.5),
               new ShapeMesher.Box(0.0, 0.0, 0.5, 1.0, 0.75, 0.75),
               new ShapeMesher.Box(0.0, 0.0, 0.75, 1.0, 1.0, 1.0)
            },
            true
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 0.5, 0.25, 0.5),
               new ShapeMesher.Box(0.25, 0.0, 0.25, 0.75, 0.5, 0.75),
               new ShapeMesher.Box(0.5, 0.0, 0.5, 1.0, 0.75, 1.0),
               new ShapeMesher.Box(0.5, 0.0, 0.5, 1.0, 1.0, 1.0),
               new ShapeMesher.Box(0.0, 0.0, 0.5, 0.5, 0.5, 1.0),
               new ShapeMesher.Box(0.5, 0.0, 0.0, 1.0, 0.5, 0.5)
            },
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 0.5, 0.25, 0.5),
               new ShapeMesher.Box(0.25, 0.0, 0.25, 0.75, 0.5, 0.75),
               new ShapeMesher.Box(0.5, 0.0, 0.5, 1.0, 0.75, 1.0),
               new ShapeMesher.Box(0.5, 0.0, 0.5, 1.0, 1.0, 1.0),
               new ShapeMesher.Box(0.0, 0.0, 0.5, 0.5, 0.5, 1.0),
               new ShapeMesher.Box(0.5, 0.0, 0.0, 1.0, 0.5, 0.5)
            },
            true
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.75, 1.0), new ShapeMesher.Box(0.0, 0.75, 0.0, 1.0, 1.0, 0.5)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.75, 1.0), new ShapeMesher.Box(0.0, 0.75, 0.0, 1.0, 1.0, 0.5)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.25, 0.0, 0.25, 0.75, 1.0, 0.75)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.25, 0.0, 0.25, 0.75, 1.0, 0.75)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.375, 0.375, 1.0, 0.625, 0.625)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.375, 0.375, 1.0, 0.625, 0.625)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0),
               new ShapeMesher.Box(0.0, 0.25, 0.0, 0.25, 0.5, 1.0),
               new ShapeMesher.Box(0.75, 0.25, 0.0, 1.0, 0.5, 1.0)
            },
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0),
               new ShapeMesher.Box(0.0, 0.25, 0.0, 0.25, 0.5, 1.0),
               new ShapeMesher.Box(0.75, 0.25, 0.0, 1.0, 0.5, 1.0)
            },
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 0.25),
               new ShapeMesher.Box(0.0, 0.0, 0.75, 1.0, 0.5, 1.0),
               new ShapeMesher.Box(0.0, 0.0, 0.25, 0.25, 0.5, 0.75),
               new ShapeMesher.Box(0.75, 0.0, 0.25, 1.0, 0.5, 0.75)
            },
            new ShapeMesher.Box[]{
               new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.5, 0.25),
               new ShapeMesher.Box(0.0, 0.0, 0.75, 1.0, 0.5, 1.0),
               new ShapeMesher.Box(0.0, 0.0, 0.25, 0.25, 0.5, 0.75),
               new ShapeMesher.Box(0.75, 0.0, 0.25, 1.0, 0.5, 0.75)
            },
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.125, 1.0), new ShapeMesher.Box(0.0, 0.0, 0.0, 0.125, 0.5, 1.0)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 0.125, 1.0), new ShapeMesher.Box(0.0, 0.0, 0.0, 0.125, 0.5, 1.0)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(0, 1, 1, 8, 4, 3), e(0, 1, 5, 8, 4, 7), e(0, 0, 0, 1, 5, 8), e(7, 0, 0, 8, 5, 8), e(3, 4, 3, 5, 6, 5)},
            new ShapeMesher.Box[]{e(0, 0, 0, 8, 5, 8)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(1, 0, 0, 7, 4, 8), e(2, 4, 1, 6, 6, 7)}, new ShapeMesher.Box[]{e(1, 0, 0, 7, 4, 8), e(2, 4, 1, 6, 6, 7)}, false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(0, 0, 1, 8, 8, 7), e(0, 0, 0, 1, 8, 8), e(3, 0, 0, 5, 8, 8), e(7, 0, 0, 8, 8, 8)},
            new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(1, 0, 1, 7, 2, 7), e(2, 2, 2, 6, 3, 6)}, new ShapeMesher.Box[]{e(1, 0, 1, 7, 2, 7), e(2, 2, 2, 6, 3, 6)}, false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(2, 0, 2, 6, 2, 6), e(2, 2, 2, 6, 5, 6), e(3, 5, 3, 5, 6, 5)},
            new ShapeMesher.Box[]{e(2, 0, 2, 6, 2, 6), e(2, 2, 2, 6, 5, 6), e(3, 5, 3, 5, 6, 5)},
            false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(0, 0, 1, 8, 8, 8), e(0, 0, 0, 8, 7, 1)}, new ShapeMesher.Box[]{new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)}, false
         )
      );
      var0.add(
         new ShapeMesher.FormDef(
            new ShapeMesher.Box[]{e(0, 0, 0, 8, 8, 1), e(1, 0, 1, 2, 8, 2), e(6, 0, 1, 7, 8, 2)}, new ShapeMesher.Box[]{e(0, 0, 0, 8, 8, 2)}, false
         )
      );
      var0.add(new ShapeMesher.FormDef(new ShapeMesher.Box[]{e(0, 0, 0, 8, 1, 8)}, new ShapeMesher.Box[]{e(0, 0, 0, 8, 1, 8)}, false));
      return var0.toArray(new ShapeMesher.FormDef[0]);
   }

   private static void baseBoxes(int var0, List<ShapeMesher.Box> var1) {
      if (var0 > 0 && var0 < FORM_DEFS.length) {
         for (ShapeMesher.Box var5 : FORM_DEFS[var0].collide) {
            var1.add(var5);
         }
      } else {
         var1.add(new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0));
      }
   }

   private static double[] rotXZ(double var0, double var2, int var4) {
      return switch (var4 & 3) {
         case 1 -> new double[]{var2, 1.0 - var0};
         case 2 -> new double[]{1.0 - var0, 1.0 - var2};
         case 3 -> new double[]{1.0 - var2, var0};
         default -> new double[]{var0, var2};
      };
   }

   private static List<ShapeMesher.Box> applyOrientation(List<ShapeMesher.Box> var0, int var1, int var2) {
      int var3 = var2 & 3;
      boolean var4 = (var2 & 4) != 0;
      boolean var5 = (var2 & 8) != 0;
      if (var1 != 0 && (var3 != 0 || var4 || var5)) {
         ArrayList var6 = new ArrayList(var0.size());

         for (ShapeMesher.Box var8 : var0) {
            double var9 = var8.x0;
            double var11 = var8.x1;
            double var13 = var8.z0;
            double var15 = var8.z1;
            if (var5) {
               double var17 = 1.0 - var9;
               var9 = 1.0 - var11;
               var11 = var17;
            }

            double[] var35 = rotXZ(var9, var13, var3);
            double[] var18 = rotXZ(var11, var13, var3);
            double[] var19 = rotXZ(var11, var15, var3);
            double[] var20 = rotXZ(var9, var15, var3);
            double var21 = Math.min(Math.min(var35[0], var18[0]), Math.min(var19[0], var20[0]));
            double var23 = Math.max(Math.max(var35[0], var18[0]), Math.max(var19[0], var20[0]));
            double var25 = Math.min(Math.min(var35[1], var18[1]), Math.min(var19[1], var20[1]));
            double var27 = Math.max(Math.max(var35[1], var18[1]), Math.max(var19[1], var20[1]));
            double var29 = var8.y0;
            double var31 = var8.y1;
            if (var4 && var1 != 4 && var1 != 5) {
               double var33 = 1.0 - var29;
               var29 = 1.0 - var31;
               var31 = var33;
            }

            var6.add(new ShapeMesher.Box(var21, var29, var25, var23, var31, var27));
         }

         return var6;
      } else {
         return var0;
      }
   }

   public static List<ShapeMesher.Box> boxes(int var0) {
      int var1 = var0 & 63;
      int var2 = var0 >> 6 & 63;
      if ((var0 & 65536) != 0) {
         return exportBoxes(var1, var0 >> 12 & 15);
      }
      return boxes(var1, var2);
   }

   public static List<ShapeMesher.Box> boxes(int var0, int var1) {
      ArrayList var2 = new ArrayList(6);
      baseBoxes(var0, var2);
      return applyOrientation(var2, var0, var1);
   }

   public static List<ShapeMesher.Box> renderBoxes(int var0, int var1) {
      if (var0 > 0 && var0 < FORM_DEFS.length) {
         ArrayList var7 = new ArrayList(FORM_DEFS[var0].render.length);

         for (ShapeMesher.Box var6 : FORM_DEFS[var0].render) {
            var7.add(var6);
         }

         return applyOrientation(var7, var0, var1);
      } else {
         ArrayList var2 = new ArrayList(1);
         var2.add(new ShapeMesher.Box(0.0, 0.0, 0.0, 1.0, 1.0, 1.0));
         return var2;
      }
   }

   /** Geometry from DesignBridge's strata.structure.v1 form table. The
    * structure loader marks these shapes, so the game's older hand-authored
    * rows 12..14 remain backward compatible. Coordinates are the same 1/8
    * block grid used by the exporter; natural_column's optional H is 1/16
    * of a cell and scales its authored stack from the cell floor. */
   private static List<ShapeMesher.Box> exportBoxes(int var0, int var1) {
      ArrayList<ShapeMesher.Box> var2 = new ArrayList<>(4);
      switch (var0) {
         case 12 -> {
            var2.add(e(1, 0, 1, 7, 2, 7));
            var2.add(e(2, 2, 2, 6, 5, 6));
            var2.add(e(3, 5, 3, 5, 7, 5));
            var2.add(e(3, 7, 3, 5, 8, 5));
            double scale = var1 > 0 ? Math.min(1.0, var1 / 16.0) : 1.0;
            for (int i = 0; i < var2.size(); i++) {
               Box b = var2.get(i);
               var2.set(i, new Box(b.x0, b.y0 * scale, b.z0, b.x1, b.y1 * scale, b.z1));
            }
         }
         case 13 -> {
            var2.add(e(0, 0, 0, 8, 2, 8));
            var2.add(e(1, 2, 1, 7, 5, 7));
            var2.add(e(2, 5, 2, 7, 8, 7));
         }
         case 14 -> {
            // The native box mesher cannot represent a clipped half-space;
            // these two overlapping 1/8-grid rails are the conservative
            // collision/render envelope for the exported diagonal brace.
            var2.add(e(0, 0, 0, 3, 8, 3));
            var2.add(e(5, 0, 5, 8, 8, 8));
         }
         default -> {
            var2.addAll(renderBoxes(var0, 0));
         }
      }
      return var2;
   }

   public static boolean isWedge(int var0) {
      return var0 > 0 && var0 < FORM_DEFS.length && FORM_DEFS[var0].wedge;
   }

   public static boolean fullOccluderAt(BlockView var0, int var1, int var2, int var3) {
      int var4 = var0.getBlock(var1, var2, var3);
      if (var4 <= 0) {
         return false;
      } else if (!Blocks.occluder(var4) || var0.shapeAt(var1, var2, var3) != 0) {
         return false;
      } else {
         // ROUND 10 FIX (partial-height gaps): a PARTIAL natural column
         // (frac 1..7) is NOT a full occluder. The old test culled every flush
         // shape/box face next to it, leaving a (1 - frac/8) vertical slit at
         // every shape<->partial-terrain seam, and the same blind spot fed
         // vertexAO (AO seams). Mesher.cube's own sideCover already returned
         // the neighbor's frac; now the culling and AO agree with it.
         return !Blocks.isNatural(var4) || var0.fracStepsAt(var1, var2, var3) == 8;
      }
   }

   public static void emitShape(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5, int var6) {
      int var7 = var6 & 63;
      int var8 = var6 >> 6 & 63;
      List var9 = (var6 & 65536) != 0 ? exportBoxes(var7, var6 >> 12 & 15) : renderBoxes(var7, var8);
      boolean var10 = isWedge(var7);
      int var11 = var5.layerSide >= 0 ? var5.layerSide : var5.layerTop;
      int var12 = var5.layerTop >= 0 ? var5.layerTop : var11;
      int var13 = var5.layerBottom >= 0 ? var5.layerBottom : var11;
      float var14 = var5.emissive ? 1.0F : 0.0F;
      int var15 = var0.getSky(var2, var3 + 1, var4);
      int var16 = var0.getBlk(var2, var3 + 1, var4);
      float var17 = Math.max((float)var15 / 15.0F, (float)var0.getSky(var2, var3, var4) / 15.0F * 0.8F);
      float var18 = Math.max((float)var16 / 15.0F, (float)var0.getBlk(var2, var3, var4) / 15.0F * 0.8F);

      // v5.8 FUSION FIX: a shape block resting on a PARTIAL natural surface
      // (1/8..7/8 high) used to emit its box at its own grid Y, leaving a
      // visible 1-frac/8 gap under every slab/plate ("blocks are floating,
      // handle the fraction properly"). Boxes that sit on the cell floor now
      // stretch their bottoms down to the supporting surface - the same rule
      // Mesher.cube applies to terrain-vs-terrain.
      double var23f = 0.0;
      if (var3 > 0) {
         int var25f = var0.getBlock(var2, var3 - 1, var4);
         if (var25f > 0 && Blocks.solid(var25f) && !Blocks.liquid(var25f) && var0.shapeAt(var2, var3 - 1, var4) == 0) {
            int var27f = var0.fracStepsAt(var2, var3 - 1, var4);
            if (var27f > 0 && var27f < 8) {
               var23f = 1.0 - (double)var27f / 8.0;
            }
         }
      }

      for (int var19 = 0; var19 < var9.size(); var19++) {
         ShapeMesher.Box var20 = (ShapeMesher.Box)var9.get(var19);

         for (int var21 = 0; var21 < 6; var21++) {
            if (faceVisible(var0, var2, var3, var4, var20, var21, var9, var19, var10)) {
               int var22 = var21 == 2 ? var12 : (var21 == 3 ? var13 : var11);
               ShapeMesher.Box var26f = var20;
               if (var23f > 0.0 && var20.y0 <= 1.0E-4) {
                  var26f = new ShapeMesher.Box(var20.x0, var20.y0 - var23f, var20.z0, var20.x1, var20.y1, var20.z1);
               }

               emitBoxFace(var1, var2, var3, var4, var26f, var21, var22, var17, var18, var14);
            }
         }
      }

      if (var10) {
         emitWedgeSurface(var1, var2, var3, var4, var7, var8, var12, var17, var18, var14);
      }
   }

   private static boolean faceVisible(
      BlockView var0, int var1, int var2, int var3, ShapeMesher.Box var4, int var5, List<ShapeMesher.Box> var6, int var7, boolean var8
   ) {
      if (!var4.flush(var5)) {
         return true;
      } else {
         int[] var9 = FACE_N[var5];
         int var10 = var1 + var9[0];
         int var11 = var2 + var9[1];
         int var12 = var3 + var9[2];
         int var13 = var0.getBlock(var10, var11, var12);
         if (var13 == -1) {
            return false;
         } else if (fullOccluderAt(var0, var10, var11, var12)) {
            return false;
         } else {
            for (int var14 = 0; var14 < var6.size(); var14++) {
               if (var14 != var7) {
                  ShapeMesher.Box var15 = (ShapeMesher.Box)var6.get(var14);
                  switch (var5) {
                     case 0:
                        if (var4.x1 >= 1.0 && var15.x0 >= var4.x1 - 1.0E-6 && var15.x1 > var4.x1 && coversY(var15, var4) && coversZ(var15, var4)) {
                           return false;
                        }
                        break;
                     case 1:
                        if (var4.x0 <= 0.0 && var15.x1 <= var4.x0 + 1.0E-6 && var15.x0 < var4.x0 && coversY(var15, var4) && coversZ(var15, var4)) {
                           return false;
                        }
                        break;
                     case 2:
                        if (var4.y1 >= 1.0 && var15.y0 >= var4.y1 - 1.0E-6 && var15.y1 > var4.y1 && coversX(var15, var4) && coversZ(var15, var4)) {
                           return false;
                        }
                        break;
                     case 3:
                        if (var4.y0 <= 0.0 && var15.y1 <= var4.y0 + 1.0E-6 && var15.y0 < var4.y0 && coversX(var15, var4) && coversZ(var15, var4)) {
                           return false;
                        }
                        break;
                     case 4:
                        if (var4.z1 >= 1.0 && var15.z0 >= var4.z1 - 1.0E-6 && var15.z1 > var4.z1 && coversY(var15, var4) && coversX(var15, var4)) {
                           return false;
                        }
                        break;
                     case 5:
                        if (var4.z0 <= 0.0 && var15.z1 <= var4.z0 + 1.0E-6 && var15.z0 < var4.z0 && coversY(var15, var4) && coversX(var15, var4)) {
                           return false;
                        }
                  }
               }
            }

            return true;
         }
      }
   }

   private static boolean coversX(ShapeMesher.Box var0, ShapeMesher.Box var1) {
      return var0.x0 <= var1.x0 + 1.0E-6 && var0.x1 >= var1.x1 - 1.0E-6;
   }

   private static boolean coversY(ShapeMesher.Box var0, ShapeMesher.Box var1) {
      return var0.y0 <= var1.y0 + 1.0E-6 && var0.y1 >= var1.y1 - 1.0E-6;
   }

   private static boolean coversZ(ShapeMesher.Box var0, ShapeMesher.Box var1) {
      return var0.z0 <= var1.z0 + 1.0E-6 && var0.z1 >= var1.z1 - 1.0E-6;
   }

   private static void emitBoxFace(Mesher.Buf var0, int var1, int var2, int var3, ShapeMesher.Box var4, int var5, int var6, float var7, float var8, float var9) {
      double var10 = (double)var1 + var4.x0;
      double var12 = (double)var1 + var4.x1;
      double var14 = (double)var2 + var4.y0;
      double var16 = (double)var2 + var4.y1;
      double var18 = (double)var3 + var4.z0;
      double var20 = (double)var3 + var4.z1;
      double var22 = 0.0;
      double var24 = 0.0;
      double var26 = 0.0;
      double[][] var28;
      switch (var5) {
         case 0:
            var22 = 1.0;
            var28 = new double[][]{{var12, var14, var20}, {var12, var14, var18}, {var12, var16, var18}, {var12, var16, var20}};
            break;
         case 1:
            var22 = -1.0;
            var28 = new double[][]{{var10, var14, var18}, {var10, var14, var20}, {var10, var16, var20}, {var10, var16, var18}};
            break;
         case 2:
            var24 = 1.0;
            var28 = new double[][]{{var10, var16, var20}, {var12, var16, var20}, {var12, var16, var18}, {var10, var16, var18}};
            break;
         case 3:
            var24 = -1.0;
            var28 = new double[][]{{var10, var14, var18}, {var12, var14, var18}, {var12, var14, var20}, {var10, var14, var20}};
            break;
         case 4:
            var26 = 1.0;
            var28 = new double[][]{{var10, var14, var20}, {var12, var14, var20}, {var12, var16, var20}, {var10, var16, var20}};
            break;
         default:
            var26 = -1.0;
            var28 = new double[][]{{var12, var14, var18}, {var10, var14, var18}, {var10, var16, var18}, {var12, var16, var18}};
      }

      int var29 = var0.vn / var0.vertFloats;
      float[] var30 = new float[4];
      float[] var31 = new float[4];

      for (int var32 = 0; var32 < 4; var32++) {
         double var33 = var28[var32][0];
         double var35 = var28[var32][1];
         double var37 = var28[var32][2];
         switch (var5) {
            case 0:
            case 1:
               var30[var32] = (float)(var37 - var18);
               var31[var32] = (float)(var35 - var14);
               break;
            case 2:
            case 3:
               var30[var32] = (float)(var33 - var10);
               var31[var32] = (float)(var37 - var18);
               break;
            default:
               var30[var32] = (float)(var33 - var10);
               var31[var32] = (float)(var35 - var14);
         }
      }

      for (int var39 = 0; var39 < 4; var39++) {
         var0.vert(
            (float)var28[var39][0],
            (float)var28[var39][1],
            (float)var28[var39][2],
            var30[var39],
            var31[var39],
            (float)var6,
            (float)var22,
            (float)var24,
            (float)var26,
            var7,
            var8,
            1.0F,
            var9
         );
      }

      var0.quad(var29, var29 + 1, var29 + 2, var29 + 3);
   }

   private static void emitWedgeSurface(Mesher.Buf var0, int var1, int var2, int var3, int var4, int var5, int var6, float var7, float var8, float var9) {
      int var10 = var5 & 3;
      boolean var11 = (var5 & 4) != 0;
      boolean var12 = (var5 & 8) != 0;
      double[][] var13 = var4 == 4
         ? new double[][]{{0.0, 0.0, 0.0}, {1.0, 0.0, 0.0}, {1.0, 1.0, 1.0}, {0.0, 1.0, 1.0}}
         : new double[][]{{0.0, 0.0, 0.0}, {1.0, 0.0, 0.0}, {1.0, 1.0, 1.0}, {0.0, 0.0, 1.0}};
      double[] var14 = new double[2];
      double[][] var15 = new double[4][3];

      for (int var16 = 0; var16 < 4; var16++) {
         double var17 = var13[var16][0];
         double var19 = var13[var16][1];
         double var21 = var13[var16][2];
         if (var12) {
            var17 = 1.0 - var17;
         }

         if (var11 && var4 == 4) {
            var19 = 1.0 - var19;
         }

         var14 = rotXZ(var17, var21, var10);
         var15[var16][0] = (double)var1 + var14[0];
         var15[var16][1] = (double)var2 + var19;
         var15[var16][2] = (double)var3 + var14[1];
      }

      double var41 = var15[1][0] - var15[0][0];
      double var18 = var15[1][1] - var15[0][1];
      double var20 = var15[1][2] - var15[0][2];
      double var22 = var15[3][0] - var15[0][0];
      double var24 = var15[3][1] - var15[0][1];
      double var26 = var15[3][2] - var15[0][2];
      double var28 = var18 * var26 - var20 * var24;
      double var30 = var20 * var22 - var41 * var26;
      double var32 = var41 * var24 - var18 * var22;
      double var34 = Math.sqrt(var28 * var28 + var30 * var30 + var32 * var32);
      if (!(var34 < 1.0E-9)) {
         if (var30 < 0.0) {
            var28 = -var28;
            var30 = -var30;
            var32 = -var32;
         }

         var28 /= var34;
         var30 /= var34;
         var32 /= var34;
         int var36 = var0.vn / var0.vertFloats;
         float[] var37 = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
         float[] var38 = new float[]{0.0F, 0.0F, 1.0F, 1.0F};

         for (int var39 = 0; var39 < 4; var39++) {
            var0.vert(
               (float)var15[var39][0],
               (float)var15[var39][1],
               (float)var15[var39][2],
               var37[var39],
               var38[var39],
               (float)var6,
               (float)var28,
               (float)var30,
               (float)var32,
               var7,
               var8,
               1.0F,
               var9
            );
         }

         var0.quad(var36, var36 + 1, var36 + 2, var36 + 3);
      }
   }

   public static List<Aabb> worldBoxes(int var0, int var1, int var2, int var3) {
      List<ShapeMesher.Box> var4 = boxes(var3);
      ArrayList var5 = new ArrayList(var4.size());

      for (ShapeMesher.Box var7 : var4) {
         var5.add(
            new Aabb(
               (double)var0 + var7.x0, (double)var1 + var7.y0, (double)var2 + var7.z0, (double)var0 + var7.x1, (double)var1 + var7.y1, (double)var2 + var7.z1
            )
         );
      }

      return var5;
   }

   public static String formName(int var0) {
      return switch (var0) {
         case 1 -> "HALF SLAB";
         case 2 -> "QUARTER PLATE";
         case 3 -> "STAIR";
         case 4 -> "SLOPE 45";
         case 5 -> "SLOPE CORNER";
         case 6 -> "CHAMFER";
         case 7 -> "COLUMN";
         case 8 -> "GIRDER";
         case 9 -> "CORBEL ARCH";
         case 10 -> "CHANNEL TROUGH";
         case 11 -> "TRIM EDGE";
         case 12 -> "TWIN PIPE";
         case 13 -> "INGOT BAR";
         case 14 -> "RIBBED GATE";
         case 15 -> "BULKHEAD LAMP";
         case 16 -> "STEPPED LANTERN";
         case 17 -> "RECESSED TILE";
         case 18 -> "WALL RAIL PLATE";
         case 19 -> "CARPET PLATE";
         default -> "FULL CUBE";
      };
   }

   public static final class Box {
      public final double x0;
      public final double y0;
      public final double z0;
      public final double x1;
      public final double y1;
      public final double z1;

      public Box(double var1, double var3, double var5, double var7, double var9, double var11) {
         this.x0 = var1;
         this.y0 = var3;
         this.z0 = var5;
         this.x1 = var7;
         this.y1 = var9;
         this.z1 = var11;
      }

      public boolean flush(int var1) {
         return switch (var1) {
            case 0 -> this.x1 >= 1.0;
            case 1 -> this.x0 <= 0.0;
            case 2 -> this.y1 >= 1.0;
            case 3 -> this.y0 <= 0.0;
            case 4 -> this.z1 >= 1.0;
            default -> this.z0 <= 0.0;
         };
      }
   }

   private static record FormDef(ShapeMesher.Box[] render, ShapeMesher.Box[] collide, boolean wedge) {
   }
}
