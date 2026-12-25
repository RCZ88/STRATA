package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;

public final class SurfaceNets {
   private final BlockView w;
   // R33B Ticket 3 (boxing purge): the meshing worker's per-cell vertex
   // memo. Every get/put on this map is per-SURFACE-CELL hot path - the old
   // HashMap<Long,int[]> boxed a Long per probe (audit: meshing/decoration
   // were the top Long.valueOf sources). Primitive open-addressing map,
   // identical semantics (miss = null), zero allocation per probe.
   private final bf.util.LongObjMap<int[]> cellVerts = new bf.util.LongObjMap<>(1024);
   private final Mesher.Buf opaque;
   private final Mesher.Buf cutout;
   private final int cx;
   private final int cz;

   private SurfaceNets(BlockView var1, Chunk var2, Mesher.Buf var3, Mesher.Buf var4) {
      this.w = var1;
      this.opaque = var3;
      this.cutout = var4;
      this.cx = var2.cx;
      this.cz = var2.cz;
   }

   public static Mesher.Buf[] build(BlockView var0, Chunk var1) {
      Mesher.Buf var2 = new Mesher.Buf(13);
      Mesher.Buf var3 = new Mesher.Buf(13);
      Mesher.Buf var4 = new Mesher.Buf(13);
      Mesher.Buf var5 = new Mesher.Buf(11);
      SurfaceNets var6 = new SurfaceNets(var0, var1, var2, var3);
      var6.emit(var2);
      SurfaceNets.MesherExtras.addCutoutCubesAndLiquids(var0, var1, var2, var3, var4, var5);
      return new Mesher.Buf[]{var2, var3, var4, var5};
   }

   private static boolean solid(BlockView var0, int var1, int var2, int var3) {
      int var4 = var0.getBlock(var1, var2, var3);
      if (var4 > 0 && BlockRegistry.get().def(var4).renderType == 3) {
         return false;
      } else {
         return var4 > 0 && var0.shapeAt(var1, var2, var3) != 0 ? false : Mesher.densitySolid(var0, var1, var2, var3);
      }
   }

   private void emit(Mesher.Buf var1) {
      int var2 = this.cx * 16;
      int var3 = this.cz * 16;

      for (int var4 = 0; var4 < 16; var4++) {
         for (int var5 = 0; var5 < 256; var5++) {
            for (int var6 = 0; var6 < 16; var6++) {
               int var7 = var2 + var4;
               int var9 = var3 + var6;
               boolean var10 = solid(this.w, var7, var5, var9);
               boolean var11 = solid(this.w, var7 + 1, var5, var9);
               if (var10 != var11) {
                  this.quadForEdge(var1, var7, var5, var9, var7 + 1, var5, var9, var10, var11, 0);
               }
            }
         }
      }

      for (int var12 = 0; var12 < 16; var12++) {
         for (int var14 = 0; var14 < 255; var14++) {
            for (int var16 = 0; var16 < 16; var16++) {
               int var18 = var2 + var12;
               int var20 = var3 + var16;
               boolean var22 = solid(this.w, var18, var14, var20);
               boolean var24 = solid(this.w, var18, var14 + 1, var20);
               if (var22 != var24) {
                  this.quadForEdge(var1, var18, var14, var20, var18, var14 + 1, var20, var22, var24, 1);
               }
            }
         }
      }

      for (int var13 = 0; var13 < 16; var13++) {
         for (int var15 = 0; var15 < 256; var15++) {
            for (int var17 = 0; var17 < 16; var17++) {
               int var19 = var2 + var13;
               int var21 = var3 + var17;
               boolean var23 = solid(this.w, var19, var15, var21);
               boolean var25 = solid(this.w, var19, var15, var21 + 1);
               if (var23 != var25) {
                  this.quadForEdge(var1, var19, var15, var21, var19, var15, var21 + 1, var23, var25, 2);
               }
            }
         }
      }
   }

   private void quadForEdge(Mesher.Buf var1, int var2, int var3, int var4, int var5, int var6, int var7, boolean var8, boolean var9, int var10) {
      byte var11;
      byte var12;
      byte var13;
      byte var14;
      byte var15;
      byte var16;
      if (var10 == 0) {
         var11 = 0;
         var12 = 1;
         var13 = 0;
         var14 = 0;
         var15 = 0;
         var16 = 1;
      } else if (var10 == 1) {
         var11 = 1;
         var12 = 0;
         var13 = 0;
         var14 = 0;
         var15 = 0;
         var16 = 1;
      } else {
         var11 = 1;
         var12 = 0;
         var13 = 0;
         var14 = 0;
         var15 = 1;
         var16 = 0;
      }

      int[] var17 = this.cellVertex(var2 - var11, var3 - var12, var4 - var13);
      int[] var18 = this.cellVertex(var2 - var14, var3 - var15, var4 - var16);
      int[] var19 = this.cellVertex(var2 - var11 - var14, var3 - var12 - var15, var4 - var13 - var16);
      int[] var20 = this.cellVertex(var2, var3, var4);
      if (var17 != null && var18 != null && var19 != null && var20 != null) {
         int var21 = this.bufIdx(var17);
         int var22 = this.bufIdx(var18);
         int var23 = this.bufIdx(var19);
         int var24 = this.bufIdx(var20);
         if (var21 >= 0 && var22 >= 0 && var23 >= 0 && var24 >= 0) {
            double[] var25 = this.normalAt(var1, var21);
            if (var25 != null) {
               float var26 = this.opaque.v[var21 * 13];
               float var27 = this.opaque.v[var21 * 13 + 1];
               float var28 = this.opaque.v[var21 * 13 + 2];
               float var29 = this.opaque.v[var22 * 13];
               float var30 = this.opaque.v[var22 * 13 + 1];
               float var31 = this.opaque.v[var22 * 13 + 2];
               float var32 = this.opaque.v[var23 * 13];
               float var33 = this.opaque.v[var23 * 13 + 1];
               float var34 = this.opaque.v[var23 * 13 + 2];
               double var35 = (double)(var29 - var26);
               double var37 = (double)(var30 - var27);
               double var39 = (double)(var31 - var28);
               double var41 = (double)(var32 - var26);
               double var43 = (double)(var33 - var27);
               double var45 = (double)(var34 - var28);
               double var47 = var37 * var45 - var39 * var43;
               double var49 = var39 * var41 - var35 * var45;
               double var51 = var35 * var43 - var37 * var41;
               double var53 = var47 * var25[0] + var49 * var25[1] + var51 * var25[2];
               if (var53 > 0.0) {
                  var1.quad(var21, var22, var23, var24);
               } else {
                  var1.quad(var21, var24, var23, var22);
               }
            }
         }
      }
   }

   private int bufIdx(int[] var1) {
      return var1[0];
   }

   private int[] cellVertex(int var1, int var2, int var3) {
      long var4 = (long)(var1 & 65535) << 48 ^ (long)(var3 & 65535) << 16 ^ (long)var2;
      int[] var6 = this.cellVerts.get(var4);
      if (var6 != null) {
         return var6;
      } else {
         boolean[] var7 = new boolean[8];
         int var8 = 0;

         for (int var9 = 0; var9 < 8; var9++) {
            var7[var9] = solid(this.w, var1 + (var9 & 1), var2 + (var9 >> 1 & 1), var3 + (var9 >> 2 & 1));
            if (var7[var9]) {
               var8++;
            }
         }

         if (var8 != 0 && var8 != 8) {
            double var37 = 0.0;
            double var11 = 0.0;
            double var13 = 0.0;
            int var15 = 0;
            int[][] var16 = new int[][]{{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

            for (int[] var20 : var16) {
               boolean var21 = var7[var20[0]];
               boolean var22 = var7[var20[1]];
               if (var21 != var22) {
                  int var23 = var1 + (var20[0] & 1);
                  int var24 = var2 + (var20[0] >> 1 & 1);
                  int var25 = var3 + (var20[0] >> 2 & 1);
                  int var26 = var1 + (var20[1] & 1);
                  int var27 = var2 + (var20[1] >> 1 & 1);
                  int var28 = var3 + (var20[1] >> 2 & 1);
                  double var29 = 0.5;
                  var37 += (double)var23 + (double)(var26 - var23) * var29;
                  var11 += (double)var24 + (double)(var27 - var24) * var29;
                  var13 += (double)var25 + (double)(var28 - var25) * var29;
                  var15++;
               }
            }

            if (var15 == 0) {
               int[] var39 = new int[]{-1, -1};
               this.cellVerts.put(var4, var39);
               return var39;
            } else {
               double var38 = var37 / (double)var15;
               double var40 = var11 / (double)var15;
               double var41 = var13 / (double)var15;
               double[] var42 = World.DensityField.grad(this.w, var38, var40, var41);
               float var43 = (float)(1.0 - Math.min(0.45, Math.abs(World.DensityField.density(this.w, var38, var40, var41)) * 0.5));
               int[] var44 = new int[]{
                  (int)Math.floor(var38 + var42[0] * 0.7), (int)Math.floor(var40 + var42[1] * 0.7), (int)Math.floor(var41 + var42[2] * 0.7)
               };
               int var45 = this.w.getBlock(var44[0], var44[1], var44[2]);
               if (var45 <= 0 || !Blocks.solid(var45)) {
                  var45 = this.w.getBlock((int)Math.floor(var38), (int)Math.floor(var40), (int)Math.floor(var41));
                  if (var45 <= 0) {
                     var45 = 3;
                  }
               }

               float var46 = Mesher.encodeAO(var43, this.w.stressAt(var44[0], var44[1], var44[2]));
               BlockRegistry.Def var47 = BlockRegistry.get().def(var45);
               int var48 = var47.layerTop >= 0 ? var47.layerTop : (var47.layerSide >= 0 ? var47.layerSide : 0);
               int[] var30 = new int[]{
                  (int)Math.floor(var38 - var42[0] * 0.7), (int)Math.floor(var40 - var42[1] * 0.7), (int)Math.floor(var41 - var42[2] * 0.7)
               };
               int var31 = this.w.getSky(var30[0], var30[1], var30[2]);
               int var32 = this.w.getBlk(var30[0], var30[1], var30[2]);
               float var33 = var47.emissive ? 1.0F : 0.0F;
               int var34 = this.opaque
                  .vert(
                     (float)var38,
                     (float)var40,
                     (float)var41,
                     0.0F,
                     0.0F,
                     (float)var48,
                     (float)var42[0],
                     (float)var42[1],
                     (float)var42[2],
                     (float)var31 / 15.0F,
                     (float)var32 / 15.0F,
                     var46,
                     var33
                  );
               int[] var35 = new int[]{var34, 0};
               this.cellVerts.put(var4, var35);
               return var35;
            }
         } else {
            int[] var36 = new int[]{-1, -1};
            this.cellVerts.put(var4, var36);
            return var36;
         }
      }
   }

   private double[] normalAt(Mesher.Buf var1, int var2) {
      int var3 = var2 * 13;
      if (var3 + 8 >= this.opaque.vn) {
         return null;
      } else {
         float var4 = this.opaque.v[var3 + 6];
         float var5 = this.opaque.v[var3 + 7];
         float var6 = this.opaque.v[var3 + 8];
         double var7 = Math.sqrt((double)(var4 * var4 + var5 * var5 + var6 * var6));
         return var7 < 1.0E-6 ? null : new double[]{(double)var4 / var7, (double)var5 / var7, (double)var6 / var7};
      }
   }

   static final class MesherExtras {
      static void addCutoutCubesAndLiquids(BlockView var0, Chunk var1, Mesher.Buf var2, Mesher.Buf var3, Mesher.Buf var4, Mesher.Buf var5) {
         int var6 = var1.cx * 16;
         int var7 = var1.cz * 16;

         for (int var8 = 0; var8 < 256; var8++) {
            for (int var9 = 0; var9 < 16; var9++) {
               for (int var10 = 0; var10 < 16; var10++) {
                  int var11 = var1.getBlock(var10, var8, var9);
                  if (var11 != 0) {
                     BlockRegistry.Def var12 = BlockRegistry.get().def(var11);
                     int var13 = var6 + var10;
                     int var15 = var7 + var9;
                     if (var12.liquid) {
                        Mesher.liquidCells(var0, var5, var13, var8, var15, var11);
                     } else if (var12.renderType == 1) {
                        Mesher.cross(var0, var3, var13, var8, var15, var12);
                     } else if (var12.renderType == 2) {
                        Mesher.flatQuad(var0, var3, var13, var8, var15, var12);
                     } else if (var0.shapeAt(var13, var8, var15) != 0 && var12.solid) {
                        ShapeMesher.emitShape(var0, var2, var13, var8, var15, var12, var0.shapeAt(var13, var8, var15));
                     } else if (var12.cutout && var12.solid) {
                        cubeNoCullSame(var0, var3, var13, var8, var15, var12);
                     } else if (var12.translucent && !var12.cutout && var12.solid) {
                        cubeNoCullSame(var0, var4, var13, var8, var15, var12);
                     }
                  }
               }
            }
         }
      }

      private static void cubeNoCullSame(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5) {
         for (int var6 = 0; var6 < 6; var6++) {
            int[] var7 = Mesher.FACE_N[var6];
            int var8 = var0.getBlock(var2 + var7[0], var3 + var7[1], var4 + var7[2]);
            if (var8 != -1 && var8 != var5.id && (!Blocks.opaque(var8) || Blocks.cutout(var8))) {
               int var9 = var5.layerTop >= 0 && var6 == 0 ? var5.layerTop : (var5.layerSide >= 0 ? var5.layerSide : var5.layerTop);
               int var10 = var0.getSky(var2 + var7[0], var3 + var7[1], var4 + var7[2]);
               int var11 = var0.getBlk(var2 + var7[0], var3 + var7[1], var4 + var7[2]);
               float var12 = var5.emissive ? 1.0F : 0.0F;
               int var13 = var1.vn / var1.vertFloats;
               float[] var14 = Mesher.FACE_V[var6];
               float[] var15 = Mesher.FACE_UV[var6];

               for (int var16 = 0; var16 < 4; var16++) {
                  var1.vert(
                     (float)var2 + var14[var16 * 3],
                     (float)var3 + var14[var16 * 3 + 1],
                     (float)var4 + var14[var16 * 3 + 2],
                     var15[var16 * 2],
                     var15[var16 * 2 + 1],
                     (float)var9,
                     (float)var7[0],
                     (float)var7[1],
                     (float)var7[2],
                     (float)var10 / 15.0F,
                     (float)var11 / 15.0F,
                     var5.cutout ? 2.0F : 1.0F,
                     var12
                  );
               }

               var1.quad(var13, var13 + 1, var13 + 2, var13 + 3);
            }
         }
      }
   }

   private static final class MesherHeight {
      static float heightOf(int var0) {
         return var0 >= 8 ? 0.875F : 0.12F + 0.72F * (float)(var0 - 1) / 7.0F;
      }
   }
}
