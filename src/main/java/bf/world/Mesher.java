package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.water.WaterEligibility;

public final class Mesher {
   public static final int[][] FACE_N = new int[][]{{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
   public static final float[][] FACE_V = new float[][]{
      {0.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F},
      {0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F},
      {1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F},
      {0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F},
      {0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F},
      {1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F}
   };
   public static final float[][] FACE_UV = new float[][]{
      {0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F},
      {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
      {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
      {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
      {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
      {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F}
   };

   // v6 GC pass: per-quad/liquid/corner lookup tables hoisted to constants
   // (all verified read-only at every call site).
   private static final float[][] QUAD_UV = new float[][]{{0.0F, 0.0F}, {1.0F, 0.0F}, {1.0F, 1.0F}, {0.0F, 1.0F}};
   private static final float[][] FLAT_QUAD_POS = new float[][]{{0.05F, 0.08F, 0.05F}, {0.95F, 0.08F, 0.05F}, {0.95F, 0.08F, 0.95F}, {0.05F, 0.08F, 0.95F}};
   private static final int[][] LIQUID_DIRS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
   private static final ThreadLocal<float[][]> CROSS_SCRATCH = ThreadLocal.withInitial(() -> new float[2][12]);
   private static final ThreadLocal<int[][]> CORNER_SCRATCH = ThreadLocal.withInitial(() -> new int[4][2]);

   private static int layerOf(BlockRegistry.Def var0, int var1) {
      if (var1 == 0) {
         return var0.layerTop >= 0 ? var0.layerTop : var0.layerSide;
      } else if (var1 == 1) {
         return var0.layerBottom >= 0 ? var0.layerBottom : var0.layerSide;
      } else {
         return var0.layerSide >= 0 ? var0.layerSide : var0.layerTop;
      }
   }

   public static Mesher.Buf[] buildBlock(BlockView var0, Chunk var1) {
      // v6 GC pass: Buf leases come from a per-thread ring; the consumer
      // releases them via releaseBufs() once the mesh data has been uploaded
      // (ChunkManager does this). Unreleased results simply stay leased and
      // later calls fall back to fresh Bufs, so behavior is unchanged for
      // callers that hold results (tests).
      Mesher.Buf[] var2 = Mesher.leaseBufs();

      try {
         Mesher.Buf var3 = var2[0];
         Mesher.Buf var4 = var2[1];
         Mesher.Buf var5 = var2[2];
         Mesher.Buf var6 = var2[3];
         int var7 = var1.cx * 16;
         int var8 = var1.cz * 16;

         for (int var9 = 0; var9 < 256; var9++) {
            for (int var10 = 0; var10 < 16; var10++) {
               for (int var11 = 0; var11 < 16; var11++) {
                  int var12 = var1.getBlock(var11, var9, var10);
                  if (var12 != 0) {
                     int var13 = var7 + var11;
                     int var14 = var8 + var10;
                     BlockRegistry.Def var15 = BlockRegistry.get().def(var12);
                     if (var15.liquid) {
                        liquidCells(var0, var6, var13, var9, var14, var12);
                     } else if (var15.renderType == 1) {
                        cross(var0, var4, var13, var9, var14, var15);
                     } else if (var15.renderType == 2) {
                        flatQuad(var0, var4, var13, var9, var14, var15);
                     } else if (var15.renderType != 3) {
                        int var16 = var0.shapeAt(var13, var9, var14);
                        if (var16 != 0 && var15.solid) {
                           ShapeMesher.emitShape(var0, var3, var13, var9, var14, var15, var16);
                        } else if (var15.translucent && !var15.cutout) {
                           cube(var0, var5, var13, var9, var14, var15);
                        } else if (var15.cutout && var15.renderType == 0) {
                           cube(var0, var4, var13, var9, var14, var15);
                        } else {
                           cube(var0, var3, var13, var9, var14, var15);
                        }
                     }
                  }
               }
            }
         }

         // v6 GC pass: hand back the leased array itself (zero steady-state
         // allocation). Callers either consume+releaseBufs (ChunkManager) or
         // never release, so each live result keeps a distinct set.
         return var2;
      } catch (Throwable var17) {
         Mesher.releaseBufs(var2);
         throw var17;
      }
   }

   private static void cube(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5) {
      int var6 = var5.solid && var5.renderType == 0 && Blocks.isNatural(var5.id) ? var0.fracStepsAt(var2, var3, var4) : 8;
      float var7 = (float)var6 / 8.0F;
      // ROUND 10 FIX (partial-height gaps): a full cube resting on a PARTIAL
      // natural column (frac 1..7) used to start at its own grid Y, leaving
      // an open horizontal band (frac/8 .. 8/8 of the column's cell) visible
      // from every side - under structure floors, wall bases, any
      // worldgen-stamped block over fractional terrain (the terrain law
      // forbids pinning at gen; player placements pin via World.promoteBelow).
      // Mirroring the v5.8 ShapeMesher fusion, the cube's sides extend DOWN
      // to the supporting column's top and the bottom face lands on it; the
      // band closes with the block's own texture (array-texture REPEAT wraps
      // the tile, so V below the cell shows the tile's bottom band exactly
      // like stacked slabs). r10y0 == var3 (no-op) unless the support is a
      // partial natural column.
      float r10y0 = (float)var3;
      int r10belowFrac = 8;
      if (var3 > 0 && var6 == 8) {
         int r10below = var0.getBlock(var2, var3 - 1, var4);
         if (r10below > 0 && Blocks.occluder(r10below) && Blocks.isNatural(r10below) && var0.shapeAt(var2, var3 - 1, var4) == 0) {
            int r10f = var0.fracStepsAt(var2, var3 - 1, var4);
            if (r10f > 0 && r10f < 8) {
               r10belowFrac = r10f;
               r10y0 = (float)(var3 - 1) + (float)r10f / 8.0F;
            }
         }
      }

      for (int var8 = 0; var8 < 6; var8++) {
         int[] var9 = FACE_N[var8];
         if (var9[1] > 0) {
            if (var6 != 8 || !coveredByNeighbor(var0, var2, var3 + 1, var4, var5)) {
               emitCubeFace(var0, var1, var2, var3, var4, var5, 0, (float)var3 + var7, (float)var3 + var7);
            }
         } else if (var9[1] < 0) {
            if (var0.fracStepsAt(var2, var3 - 1, var4) != 8 || !coveredByNeighbor(var0, var2, var3 - 1, var4, var5)) {
               emitCubeFace(var0, var1, var2, var3, var4, var5, 1, r10y0, r10y0);
            }
         } else {
            int var10 = sideCover(var0, var2 + var9[0], var3, var4 + var9[2], var5);
            if (var10 < var6 || r10belowFrac != 8) {
               float r10lo = (float)var3 + (float)var10 / 8.0F;
               if (r10belowFrac != 8) {
                  r10lo = Math.min(r10lo, r10y0);
               }

               emitCubeFace(var0, var1, var2, var3, var4, var5, var8, r10lo, (float)var3 + var7);
            }
         }
      }
   }

   private static boolean coveredByNeighbor(BlockView var0, int var1, int var2, int var3, BlockRegistry.Def var4) {
      int var5 = var0.getBlock(var1, var2, var3);
      if (var5 == -1) {
         return true;
      } else {
         boolean var6 = var4.cutout && var4.renderType == 0;
         return Blocks.occluder(var5) && var0.shapeAt(var1, var2, var3) == 0 ? true : var5 == var4.id && !var6 && var0.shapeAt(var1, var2, var3) == 0;
      }
   }

   private static int sideCover(BlockView var0, int var1, int var2, int var3, BlockRegistry.Def var4) {
      int var5 = var0.getBlock(var1, var2, var3);
      if (var5 == -1) {
         return 8;
      } else if (var0.shapeAt(var1, var2, var3) != 0) {
         return 0;
      } else {
         boolean var6 = var4.cutout && var4.renderType == 0;
         return !Blocks.occluder(var5) && (var5 != var4.id || var6) ? 0 : var0.fracStepsAt(var1, var2, var3);
      }
   }

   private static void emitCubeFace(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5, int var6, float var7, float var8) {
      int[] var9 = FACE_N[var6];
      int var10 = layerOf(var5, var6);
      int var11 = var2 + var9[0];
      int var12 = var3 + var9[1];
      int var13 = var4 + var9[2];
      int var14 = var0.getSky(var11, var12, var13);
      int var15 = var0.getBlk(var11, var12, var13);
      float var16 = var5.emissive ? 1.0F : 0.0F;
      int var17 = var1.vn / var1.vertFloats;
      float[] var18 = FACE_V[var6];
      float[] var19 = FACE_UV[var6];
      boolean var20 = var9[1] == 0;
      // ROUND 10 (texture randomness): per-cell 90-degree tile rotation on
      // TOP and BOTTOM faces, chosen by a position hash - the classic
      // per-block variety the engine never had (every cell of a block showed
      // the identical atlas tile; blocks.json paint seeds only vary the TILE,
      // never per position). Side faces stay unrotated so partial-height V
      // cropping and the R10 skirts are untouched. Rotating all four corners
      // by the same cyclic offset preserves the quad's UV winding.
      int r10rot = var6 < 2 ? (int)(hash(var2 * 31 + var6 * 7, var4 * 131 + var3) * 4.0F) & 3 : 0;
      int[] var21 = var1.aoScratch;

      for (int var22 = 0; var22 < 4; var22++) {
         float var23 = var18[var22 * 3];
         float var24 = var18[var22 * 3 + 1];
         float var25 = var18[var22 * 3 + 2];
         float var26 = var24 == 0.0F ? var7 : var8;
         float var27 = vertexAO(var0, var2, var3, var4, var6, var22, var21);
         // R28 (texture-glitch RC#1 — the "transparent/glitching wood" root
         // cause): the foliage sway marker used to go to EVERY cutout block
         // with renderType 0, including SOLID structural trunk/root blocks
         // (iron_pine_trunk, buttress_cedar_root) and industrial grates —
         // their cubes wobbled ±2.75 cm per-vertex-phase while the shapes
         // of the SAME block stayed rigid, opening shearing see-through
         // slits along every trunk. Sway is now a real predicate: NON-SOLID
         // plants + genuine leaf canopies only; solid cutout blocks keep
         // their real AO and stay rigid.
         // R37 (the "grass textures glitching AGAIN" root cause): the sway
         // predicate was still one band. LEAF canopies are large continuous
         // multi-block surfaces — their shared corners NEED the smooth
         // per-vertex phase (marker 2.0, unchanged). But SINGLE-CELL plants
         // (tall_grass, fern, seagrass, flowers, wheat, kelp, mushrooms...)
         // got the same per-vertex phase: the 24 corners of one plant CUBE
         // each wobbled on their own curve, so every grass cube DEFORMED and
         // tore open see-through slits along its own edges ~2x/second - the
         // glitch the operator reported. The rigid band below (marker
         // 2.5..3.0, hash per block cell) makes each plant sway as ONE rigid
         // body: all corners share the phase baked into the marker. Fixtures
         // (torch, wall_sconce) never sway at all.
         boolean r37Fixture = var5.key != null
            && (var5.key.equals("torch") || var5.key.equals("wall_sconce"));
         boolean r28Sways = var5.cutout && var5.renderType == 0
            && !r37Fixture
            && (!var5.solid
               || var5.key != null && (var5.key.endsWith("_leaves") || var5.key.equals("leaves")));
         float var28;
         if (r28Sways && !var5.solid) {
            // R37 rigid plant band: per-cell hash decorrelates neighbours.
            var28 = 2.5F + hash(var2 * 17 + var3 * 3, var4 * 29 + var3) * 0.5F;
         } else {
            var28 = r28Sways ? 2.0F : encodeAO(var27, Math.max(var0.stressAt(var2, var3, var4), var0.powerAt(var2, var3, var4)));
         }
         int r10c = ((var22 - r10rot) & 3) * 2;
         float var29 = var19[r10c];
         float var30 = var20 ? var26 - (float)var3 : var19[r10c + 1];
         var1.vert(
            (float)var2 + var23,
            var26,
            (float)var4 + var25,
            var29,
            var30,
            (float)var10,
            (float)var9[0],
            (float)var9[1],
            (float)var9[2],
            (float)var14 / 15.0F,
            (float)var15 / 15.0F,
            var28,
            var16
         );
      }

      var1.quad(var17, var17 + 1, var17 + 2, var17 + 3);
   }

   private static float vertexAO(BlockView var0, int var1, int var2, int var3, int var4, int var5, int[] var6) {
      int[] var7 = FACE_N[var4];
      int var8 = var1 + var7[0];
      int var9 = var2 + var7[1];
      int var10 = var3 + var7[2];
      byte var11;
      byte var12;
      byte var13;
      byte var14;
      byte var15;
      byte var16;
      if (var7[1] != 0) {
         var11 = 1;
         var12 = 0;
         var13 = 0;
         var14 = 0;
         var15 = 0;
         var16 = 1;
      } else if (var7[0] != 0) {
         var11 = 0;
         var12 = 1;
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

      float[] var17 = FACE_V[var4];
      float var18 = var17[var5 * 3];
      float var19 = var17[var5 * 3 + 1];
      float var20 = var17[var5 * 3 + 2];
      int var21 = dot(var18, var19, var20, var11, var12, var13) > 0.5F ? 1 : -1;
      int var22 = dot(var18, var19, var20, var14, var15, var16) > 0.5F ? 1 : -1;
      boolean var23 = ShapeMesher.fullOccluderAt(var0, var8 + var11 * var21, var9 + var12 * var21, var10 + var13 * var21);
      boolean var24 = ShapeMesher.fullOccluderAt(var0, var8 + var14 * var22, var9 + var15 * var22, var10 + var16 * var22);
      boolean var25 = ShapeMesher.fullOccluderAt(
         var0, var8 + var11 * var21 + var14 * var22, var9 + var12 * var21 + var15 * var22, var10 + var13 * var21 + var16 * var22
      );
      var6[0] = var23 ? 1 : 0;
      if (var23 && var24) {
         return 0.45F;
      } else {
         int var26 = (var23 ? 1 : 0) + (var24 ? 1 : 0) + (var25 ? 1 : 0);
         return 1.0F - 0.17F * (float)var26;
      }
   }

   private static float dot(float var0, float var1, float var2, int var3, int var4, int var5) {
      return var0 * (float)var3 + var1 * (float)var4 + var2 * (float)var5;
   }

   static void cross(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5) {
      int var6 = var5.layerSide >= 0 ? var5.layerSide : var5.layerTop;
      float var7 = (hash(var2, var4) - 0.5F) * 0.24F;
      float var8 = (hash(var2 * 7 + 3, var4 * 5 + 1) - 0.5F) * 0.24F;
      int var10 = var3 + 1;
      int var12 = var0.getSky(var2, var10, var4);
      int var13 = var0.getBlk(var2, var10, var4);
      float var14 = var5.emissive ? 1.0F : 0.0F;
      float var15 = var5.renderType == 1 ? 1.0F : 1.0F;
      float var16 = groundDrop(var0, var2, var3, var4);
      float var17 = 0.15F + var7;
      float var18 = 0.85F + var7;
      float var19 = 0.15F + var8;
      float var20 = 0.85F + var8;
      float[][] var21 = CROSS_SCRATCH.get();
      float[] var22 = var21[0];
      var22[0] = var17;
      var22[1] = 0.0F;
      var22[2] = var19;
      var22[3] = var18;
      var22[4] = 0.0F;
      var22[5] = var20;
      var22[6] = var18;
      var22[7] = var15;
      var22[8] = var20;
      var22[9] = var17;
      var22[10] = var15;
      var22[11] = var19;
      float[] var23 = var21[1];
      var23[0] = var17;
      var23[1] = 0.0F;
      var23[2] = var20;
      var23[3] = var18;
      var23[4] = 0.0F;
      var23[5] = var19;
      var23[6] = var18;
      var23[7] = var15;
      var23[8] = var19;
      var23[9] = var17;
      var23[10] = var15;
      var23[11] = var20;

      for (float[] var25 : var21) {
         int var26 = var1.vn / var1.vertFloats;
         float[][] var27 = QUAD_UV;
         // R37: the cross-quad sway marker moves from a flat 3.0 for ALL
         // FOUR corners to a per-tuft rigid marker on the TOP pair and a
         // hard pin (1.0 = no sway) on the GROUND pair - the old flat marker
         // translated the whole tuft horizontally, sliding its base against
         // the terrain face and shearing the two crossed quads apart at
         // their intersection line.
         float r37Marker = 2.5F + hash(var2, var4) * 0.5F;

         for (int var28 = 0; var28 < 4; var28++) {
            float r37ao = var25[var28 * 3 + 1] >= var15 ? r37Marker : 1.0F;
            var1.vert(
               (float)var2 + var25[var28 * 3],
               (float)var3 + var25[var28 * 3 + 1] + var16,
               (float)var4 + var25[var28 * 3 + 2],
               var27[var28][0],
               var27[var28][1],
               (float)var6,
               0.0F,
               1.0F,
               0.0F,
               (float)var12 / 15.0F,
               (float)var13 / 15.0F,
               r37ao,
               var14
            );
         }

         var1.quad(var26, var26 + 1, var26 + 2, var26 + 3);
      }
   }

   static float groundDrop(BlockView var0, int var1, int var2, int var3) {
      if (var2 <= 0) {
         return 0.0F;
      } else {
         int var4 = var0.getBlock(var1, var2 - 1, var3);
         if (var4 > 0 && Blocks.solid(var4) && !Blocks.liquid(var4)) {
            int var5 = var0.fracStepsAt(var1, var2 - 1, var3);
            return var5 >= 8 ? 0.0F : -(1.0F - (float)var5 / 8.0F);
         } else {
            return 0.0F;
         }
      }
   }

   static void flatQuad(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, BlockRegistry.Def var5) {
      int var6 = var5.layerTop >= 0 ? var5.layerTop : var5.layerSide;
      int var7 = var0.getSky(var2, var3, var4);
      int var8 = var0.getBlk(var2, var3, var4);
      int var9 = var1.vn / var1.vertFloats;
      float[][] var10 = FLAT_QUAD_POS;
      float var11 = groundDrop(var0, var2, var3, var4);
      float[][] var12 = QUAD_UV;

      for (int var13 = 0; var13 < 4; var13++) {
         var1.vert(
            (float)var2 + var10[var13][0],
            (float)var3 + var10[var13][1] + var11,
            (float)var4 + var10[var13][2],
            var12[var13][0],
            var12[var13][1],
            (float)var6,
            0.0F,
            1.0F,
            0.0F,
            (float)var7 / 15.0F,
            (float)var8 / 15.0F,
            1.0F,
            0.0F
         );
      }

      var1.quad(var9, var9 + 1, var9 + 2, var9 + 3);
   }

   private static float hash(int var0, int var1) {
      long var2 = (long)var0 * -7046029254386353131L ^ (long)var1 * -4417276706812531889L;
      var2 ^= var2 >>> 33;
      var2 *= -49064778989728563L;
      var2 ^= var2 >>> 33;
      return (float)(var2 >>> 40 & 16777215L) / 1.6777215E7F;
   }

   private static float heightOf(int var0) {
      return var0 >= 8 ? 0.94F : 0.12F + 0.82F * (float)(var0 - 1) / 7.0F;
   }

   static void liquidCells(BlockView var0, Mesher.Buf var1, int var2, int var3, int var4, int var5) {
      int var6 = var0.getFlowAt(var2, var3, var4);
      if (var6 <= 0) {
         var6 = 8;
      }

      float var7 = (float)var6 / 8.0F;
      float var8 = heightOf(var6);
      float var9 = var5 == 75 ? 1.0F : 0.0F;
      int var10 = var0.getSky(var2, var3 + 1, var4);
      int var11 = var0.getBlk(var2, var3 + 1, var4);
      if (var10 == 0 && var0.getBlock(var2, var3 + 1, var4) != 0) {
         var10 = var0.getSky(var2, var3, var4);
         var11 = var0.getBlk(var2, var3, var4);
      }

      float var12 = (float)var3;
      int var13 = var0.getBlock(var2, var3 - 1, var4);
      if (var13 > 0 && Blocks.solid(var13) && !Blocks.liquid(var13)) {
         int var14 = var0.fracStepsAt(var2, var3 - 1, var4);
         if (var14 < 8) {
            var12 = (float)var3 - (1.0F - (float)var14 / 8.0F);
         }
      }

      float var36 = neighborLevel(var0, var2 - 1, var3, var4, var5, var6) - neighborLevel(var0, var2 + 1, var3, var4, var5, var6);
      float var37 = neighborLevel(var0, var2, var3, var4 - 1, var5, var6) - neighborLevel(var0, var2, var3, var4 + 1, var5, var6);
      float var15 = (float)Math.sqrt((double)(var36 * var36 + var37 * var37));
      if (var15 > 1.0F) {
         var36 /= var15;
         var37 /= var15;
      }

      int var16 = var0.getBlock(var2, var3 + 1, var4);
      boolean var17 = var16 != var5 && !Blocks.occluder(var16);
      boolean var18 = var16 == var5;
      if (var17) {
         float var19 = cornerH(var0, var2, var3, var4, 0, 0, var5, var8);
         float var20 = cornerH(var0, var2, var3, var4, 1, 0, var5, var8);
         float var21 = cornerH(var0, var2, var3, var4, 1, 1, var5, var8);
         float var22 = cornerH(var0, var2, var3, var4, 0, 1, var5, var8);
         // R32 (water-body eligibility): the per-corner geometric weight +
         // the 5-state body classification, so the surface displaces ONLY
         // where the connected body is fetch-eligible (the "one ocean"
         // regression fix; see bf.water.WaterEligibility). The corner rule
         // averages the 4 touching cells and forces 0 at any solid, so
         // shorelines weld to the bank and shared chunk-border vertices
         // carry identical weights on both sides (the R21 crack law).
         float wGeo00 = WaterEligibility.cornerGeo(var0, var2, var3, var4, var5);
         float wGeo01 = WaterEligibility.cornerGeo(var0, var2, var3, var4 + 1, var5);
         float wGeo11 = WaterEligibility.cornerGeo(var0, var2 + 1, var3, var4 + 1, var5);
         float wGeo10 = WaterEligibility.cornerGeo(var0, var2 + 1, var3, var4, var5);
         float wSt00 = WaterEligibility.cornerState(var0, var2, var3, var4, var5);
         float wSt01 = WaterEligibility.cornerState(var0, var2, var3, var4 + 1, var5);
         float wSt11 = WaterEligibility.cornerState(var0, var2 + 1, var3, var4 + 1, var5);
         float wSt10 = WaterEligibility.cornerState(var0, var2 + 1, var3, var4, var5);
         int var23 = var1.vn / var1.vertFloats;
         var1.vert((float)var2, (float)var3 + var19, (float)var4, (float)var10 / 15.0F, (float)var11 / 15.0F, var9, var7, var36, var37, wGeo00, wSt00);
         var1.vert((float)var2, (float)var3 + var22, (float)(var4 + 1), (float)var10 / 15.0F, (float)var11 / 15.0F, var9, var7, var36, var37, wGeo01, wSt01);
         var1.vert((float)(var2 + 1), (float)var3 + var21, (float)(var4 + 1), (float)var10 / 15.0F, (float)var11 / 15.0F, var9, var7, var36, var37, wGeo11, wSt11);
         var1.vert((float)(var2 + 1), (float)var3 + var20, (float)var4, (float)var10 / 15.0F, (float)var11 / 15.0F, var9, var7, var36, var37, wGeo10, wSt10);
         var1.quad(var23, var23 + 1, var23 + 2, var23 + 3);
      }

      int[][] var38 = LIQUID_DIRS;

      for (int[] var45 : var38) {
         int var24 = var2 + var45[0];
         int var25 = var4 + var45[1];
         int var26 = var0.getBlock(var24, var3, var25);
         if (var26 != -1 && (!Blocks.translucent(var26) || Blocks.cross(var26) || var26 == 0 || Blocks.liquid(var26))) {
            float var27;
            float var28;
            if (var45[0] == 1) {
               var27 = cornerH(var0, var2, var3, var4, 1, 0, var5, var8);
               var28 = cornerH(var0, var2, var3, var4, 1, 1, var5, var8);
            } else if (var45[0] == -1) {
               var27 = cornerH(var0, var2, var3, var4, 0, 1, var5, var8);
               var28 = cornerH(var0, var2, var3, var4, 0, 0, var5, var8);
            } else if (var45[1] == 1) {
               var27 = cornerH(var0, var2, var3, var4, 0, 1, var5, var8);
               var28 = cornerH(var0, var2, var3, var4, 1, 1, var5, var8);
            } else {
               var27 = cornerH(var0, var2, var3, var4, 1, 0, var5, var8);
               var28 = cornerH(var0, var2, var3, var4, 0, 0, var5, var8);
            }

            float var29;
            if (var18) {
               var29 = 1.0F;
               var27 = 1.0F;
               var28 = 1.0F;
            } else {
               var29 = Math.max(var27, var28);
            }

            if (var26 == var5) {
               if (var0.getBlock(var24, var3 + 1, var25) != var5) {
                  int var30 = var0.getFlowAt(var24, var3, var25);
                  if (var30 <= 0) {
                     var30 = 8;
                  }

                  float var31 = heightOf(var30);
                  if (!(var31 >= var29 - 1.0E-4F)) {
                     int var32 = var0.getSky(var24, var3 + 1, var25);
                     int var33 = var0.getBlk(var24, var3 + 1, var25);
                     if (var32 == 0) {
                        var32 = var10;
                        var33 = var11;
                     }

                     float var34 = Math.max(var12, bedTopAt(var0, var24, var3, var25)) - (float)var3;
                     float var35 = Math.min(Math.max(var31, var34), var29);
                     if (var35 < var29 - 1.0E-4F) {
                        // R32: curtain bands are geo=0/state=FLOWING (see liquidSideBand)
                        liquidSideBand(var1, var2, var3, var4, var45, (float)var3 + var35, var27, var28, var32, var33, var9, var7, var36, var37, 0.0F, 2.0F);
                     }
                  }
               }
            } else {
               float var47 = 0.0F;
               if (Blocks.occluder(var26) && var0.shapeAt(var24, var3, var25) == 0) {
                  var47 = (float)var0.fracStepsAt(var24, var3, var25) / 8.0F;
               }

               float var48 = bedTopAt(var0, var24, var3, var25);
               int var49 = var0.getSky(var24, var3, var25);
               int var50 = var0.getBlk(var24, var3, var25);
               if (var49 == 0 && Blocks.occluder(var0.getBlock(var24, var3, var25))) {
                  var49 = var10;
                  var50 = var11;
               }

               float var51 = Math.max(var12, var48);
               if (var51 < (float)var3 - 1.0E-4F) {
                  liquidSideBand(var1, var2, var3, var4, var45, var51, 0.0F, 0.0F, var49, var50, var9, var7, var36, var37, 0.0F, 2.0F);
               }

               if (var47 < var29 - 1.0E-4F) {
                  liquidSideBand(var1, var2, var3, var4, var45, (float)var3 + var47, var27, var28, var49, var50, var9, var7, var36, var37, 0.0F, 2.0F);
               }
            }
         }
      }

      int var40 = var0.getBlock(var2, var3 - 1, var4);
      if (var40 != var5 && !Blocks.occluder(var40) && var40 != -1) {
         int var42 = var0.getSky(var2, var3 - 1, var4);
         int var44 = var0.getBlk(var2, var3 - 1, var4);
         int var46 = var1.vn / var1.vertFloats;
         // R32: the bed face is FLAT by definition - it must never displace
         // (it would tear away from the terrain floor below it).
         var1.vert((float)var2, var12, (float)var4, (float)var42 / 15.0F, (float)var44 / 15.0F, var9, var7, var36, var37, 0.0F, 0.0F);
         var1.vert((float)(var2 + 1), var12, (float)var4, (float)var42 / 15.0F, (float)var44 / 15.0F, var9, var7, var36, var37, 0.0F, 0.0F);
         var1.vert((float)(var2 + 1), var12, (float)(var4 + 1), (float)var42 / 15.0F, (float)var44 / 15.0F, var9, var7, var36, var37, 0.0F, 0.0F);
         var1.vert((float)var2, var12, (float)(var4 + 1), (float)var42 / 15.0F, (float)var44 / 15.0F, var9, var7, var36, var37, 0.0F, 0.0F);
         var1.quad(var46, var46 + 1, var46 + 2, var46 + 3);
      }
   }

   private static float bedTopAt(BlockView var0, int var1, int var2, int var3) {
      if (var2 <= 0) {
         return (float)var2 - 1.0F;
      } else {
         int var4 = var0.getBlock(var1, var2 - 1, var3);
         return var4 != -1 && Blocks.occluder(var4) && var0.shapeAt(var1, var2 - 1, var3) == 0
            ? (float)var2 - 1.0F + (float)var0.fracStepsAt(var1, var2 - 1, var3) / 8.0F
            : (float)var2 - 1.0F;
      }
   }

   private static void liquidSideBand(
      Mesher.Buf var0,
      int var1,
      int var2,
      int var3,
      int[] var4,
      float var5,
      float var6,
      float var7,
      int var8,
      int var9,
      float var10,
      float var11,
      float var12,
      float var13,
      float var23,
      float var24
   ) {
      // R32 (water-body eligibility): vertical curtain bands carry
      // geo=0 + state=FLOWING - a fall face animates with the flow lane
      // (the frag's flow-aligned normal scroll + aeration foam), NEVER the
      // horizontal ocean wave function.
      float var14 = var4[0] == 1 ? (float)(var1 + 1) : (float)var1;
      float var15 = var4[1] == 1 ? (float)(var3 + 1) : (float)var3;
      int var16 = var0.vn / var0.vertFloats;
      if (var4[0] != 0) {
         boolean var17 = var4[0] == 1;
         float var18 = var17 ? (float)var3 : (float)(var3 + 1);
         float var19 = var17 ? (float)(var3 + 1) : (float)var3;
         var0.vert(var14, var5, var18, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var14, var5, var19, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var14, (float)var2 + var7, var19, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var14, (float)var2 + var6, var18, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
      } else {
         boolean var20 = var4[1] == 1;
         float var21 = var20 ? (float)var1 : (float)(var1 + 1);
         float var22 = var20 ? (float)(var1 + 1) : (float)var1;
         var0.vert(var21, var5, var15, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var22, var5, var15, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var22, (float)var2 + var7, var15, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
         var0.vert(var21, (float)var2 + var6, var15, (float)var8 / 15.0F, (float)var9 / 15.0F, var10, var11, var12, var13, var23, var24);
      }

      var0.quad(var16, var16 + 1, var16 + 2, var16 + 3);
   }

   private static float neighborLevel(BlockView var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = var0.getBlock(var1, var2, var3);
      if (var6 == var4) {
         int var7 = var0.getFlowAt(var1, var2, var3);
         return var7 <= 0 ? 8.0F : (float)var7;
      } else {
         return var6 != 0 && (!Blocks.replaceable(var6) || Blocks.liquid(var6)) ? (float)var5 : 0.0F;
      }
   }

   private static float cornerH(BlockView var0, int var1, int var2, int var3, int var4, int var5, int var6, float var7) {
      int var8 = var1 + var4;
      int var9 = var3 + var5;
      float var10 = 0.0F;
      int var11 = 0;
      int[][] var12 = CORNER_SCRATCH.get();
      var12[0][0] = var8;
      var12[0][1] = var9;
      var12[1][0] = var8 - 1;
      var12[1][1] = var9;
      var12[2][0] = var8;
      var12[2][1] = var9 - 1;
      var12[3][0] = var8 - 1;
      var12[3][1] = var9 - 1;

      for (int[] var16 : var12) {
         int var17 = var0.getBlock(var16[0], var2, var16[1]);
         if (var17 == var6) {
            if (var0.getBlock(var16[0], var2 + 1, var16[1]) == var6) {
               var10 += 0.94F;
            } else {
               var10 += heightOf(Math.max(1, var0.getFlowAt(var16[0], var2, var16[1])));
            }

            var11++;
         }
      }

      return var11 == 0 ? var7 : Math.min(0.94F, var10 / (float)var11);
   }

   public static float encodeAO(float var0, float var1) {
      int var2 = Math.round(var1 * 15.0F);
      return var2 <= 0 ? var0 : 8.0F + (float)Math.min(15, var2);
   }

   public static boolean densitySolid(BlockView var0, int var1, int var2, int var3) {
      return DensityField.densitySolid(var0, var1, var2, var3);
   }

   public static final class Buf {
      public float[] v = new float[4096];
      public int vn = 0;
      public int[] i = new int[2048];
      public int in = 0;
      public final int vertFloats;
      public int base;
      // v6 GC pass: per-build AO scratch (written by vertexAO, never read back)
      // and the BufSet back-pointer used by releaseBufs().
      final int[] aoScratch = new int[3];
      Mesher.BufSet owner;

      void ensureV(int var1) {
         if (this.vn + var1 > this.v.length) {
            float[] var2 = new float[Math.max(this.v.length * 2, this.vn + var1)];
            System.arraycopy(this.v, 0, var2, 0, this.vn);
            this.v = var2;
         }
      }

      void ensureI(int var1) {
         if (this.in + var1 > this.i.length) {
            int[] var2 = new int[Math.max(this.i.length * 2, this.in + var1)];
            System.arraycopy(this.i, 0, var2, 0, this.in);
            this.i = var2;
         }
      }

      public void quad(int var1, int var2, int var3, int var4) {
         this.ensureI(6);
         this.i[this.in++] = var1;
         this.i[this.in++] = var2;
         this.i[this.in++] = var3;
         this.i[this.in++] = var1;
         this.i[this.in++] = var3;
         this.i[this.in++] = var4;
      }

      // v6 GC pass: fixed-arity vert overloads. Call-site audit: every internal
      // call (Mesher cube/cross/flatQuad = 13 args, liquidCells/liquidSideBand =
      // 11 args since R32 added the per-corner eligibility pair) and every external caller (ShapeMesher x2, SurfaceNets x2, both
      // 13 args) binds to one of these; the old varargs vert(float...) had zero
      // remaining callers and was removed so no float[13] is allocated per vertex.
      public int vert(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10, float var11, float var12, float var13) {
         int var14 = this.vn / this.vertFloats;
         this.ensureV(13);
         this.v[this.vn++] = var1;
         this.v[this.vn++] = var2;
         this.v[this.vn++] = var3;
         this.v[this.vn++] = var4;
         this.v[this.vn++] = var5;
         this.v[this.vn++] = var6;
         this.v[this.vn++] = var7;
         this.v[this.vn++] = var8;
         this.v[this.vn++] = var9;
         this.v[this.vn++] = var10;
         this.v[this.vn++] = var11;
         this.v[this.vn++] = var12;
         this.v[this.vn++] = var13;
         return var14;
      }

      public int vert(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10, float var11) {
         int var12 = this.vn / this.vertFloats;
         this.ensureV(11);
         this.v[this.vn++] = var1;
         this.v[this.vn++] = var2;
         this.v[this.vn++] = var3;
         this.v[this.vn++] = var4;
         this.v[this.vn++] = var5;
         this.v[this.vn++] = var6;
         this.v[this.vn++] = var7;
         this.v[this.vn++] = var8;
         this.v[this.vn++] = var9;
         this.v[this.vn++] = var10;
         this.v[this.vn++] = var11;
         return var12;
      }

      public Buf(int var1) {
         this.vertFloats = var1;
      }

      public void clear() {
         this.vn = 0;
         this.in = 0;
      }
   }

   // v6 GC pass: per-thread Buf ring. A leased set is only reused after the
   // consumer called releaseBufs() (AtomicBoolean fence orders the handoff),
   // so a pending upload can never be clobbered by the next mesh job. If every
   // set is in flight the lease falls back to fresh (unpooled) Bufs.
   static final class BufSet {
      final Mesher.Buf[] bufs = new Mesher.Buf[]{new Mesher.Buf(13), new Mesher.Buf(13), new Mesher.Buf(13), new Mesher.Buf(11)};
      final java.util.concurrent.atomic.AtomicBoolean inUse = new java.util.concurrent.atomic.AtomicBoolean();

      BufSet() {
         for (Mesher.Buf var2 : this.bufs) {
            var2.owner = this;
         }
      }
   }

   private static final int BUF_RING = 8;
   private static final ThreadLocal<Mesher.BufSet[]> BUF_RING_TL = ThreadLocal.withInitial(() -> new Mesher.BufSet[BUF_RING]);
   private static final ThreadLocal<int[]> BUF_ROT = ThreadLocal.withInitial(() -> new int[1]);

   private static Mesher.Buf[] leaseBufs() {
      Mesher.BufSet[] var0 = BUF_RING_TL.get();
      int var1 = BUF_ROT.get()[0];

      for (int var2 = 0; var2 < BUF_RING; var2++) {
         int var3 = var1 + var2 & BUF_RING - 1;
         Mesher.BufSet var4 = var0[var3];
         if (var4 == null) {
            var4 = new Mesher.BufSet();
            var0[var3] = var4;
         }

         if (!var4.inUse.get()) {
            var4.inUse.set(true);
            BUF_ROT.get()[0] = var3 + 1 & BUF_RING - 1;
            for (Mesher.Buf var5 : var4.bufs) {
               var5.clear();
            }

            return var4.bufs;
         }
      }

      return new Mesher.Buf[]{new Mesher.Buf(13), new Mesher.Buf(13), new Mesher.Buf(13), new Mesher.Buf(11)};
   }

   /** Frees a leased Buf set for reuse. Call once the mesh data has been fully consumed. */
   public static void releaseBufs(Mesher.Buf[] var0) {
      if (var0 != null && var0.length == 4 && var0[0].owner != null) {
         var0[0].owner.inUse.set(false);
      }
   }
}
