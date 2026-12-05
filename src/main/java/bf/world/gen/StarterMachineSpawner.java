package bf.world.gen;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;

public final class StarterMachineSpawner {
   private final WorldGen gen;
   private final World world;
   private final int cx;
   private final int cz;
   private final int groundY;
   private boolean stampedCenter;

   public StarterMachineSpawner(World var1, WorldGen var2) {
      this.world = var1;
      this.gen = var2;
      Rng var3 = Rng.seed2(var2.seed(), 77117, 0, 0);
      double var4 = var3.nextDouble() * Math.PI * 2.0;
      this.cx = (int)Math.round(Math.cos(var4) * 30.0);
      this.cz = (int)Math.round(Math.sin(var4) * 30.0);
      this.groundY = Math.max(64, var2.heightAt(this.cx, this.cz));
      this.stampedCenter = false;
   }

   public int centerX() {
      return this.cx;
   }

   public int centerZ() {
      return this.cz;
   }

   public int groundLevel() {
      return this.groundY;
   }

   public void stampForChunk(Chunk var1) {
      int var2 = var1.cx * 16;
      int var3 = var1.cz * 16;
      byte var4 = 14;
      if (this.cx + var4 >= var2 && this.cx - var4 <= var2 + 15 && this.cz + var4 >= var3 && this.cz - var4 <= var3 + 15) {
         this.stampWorksite(var1);
      }
   }

   private void stampWorksite(Chunk var1) {
      BlockRegistry var2 = BlockRegistry.get();
      int var3 = var2.id("smooth_stone");
      int var4 = var2.id("concrete_white");
      int var5 = var2.id("stone_bricks");
      int var6 = var2.id("hydro_turbine");
      int var7 = var2.id("relay_pylon");
      int var8 = var2.id("water");
      int var9 = var2.id("ore_crusher");
      int var10 = var2.id("thermal_smelter");
      int var11 = var2.id("arc_brazier");
      int var12 = var2.id("floodlight_tower");
      int var13 = var2.id("capacitor_bank");
      if (var3 > 0 && var6 > 0 && var7 > 0 && var8 > 0 && var9 > 0 && var10 > 0) {
         int var14 = this.groundY;

         for (int var15 = this.cx - 7; var15 <= this.cx + 7; var15++) {
            for (int var16 = this.cz - 6; var16 <= this.cz + 4; var16++) {
               this.noFeature(var1, var15, var16);
               this.put(var1, var15, var14, var16, var3);
               this.foundation(var1, var15, var14, var16, var3);

               for (int var17 = var14 + 1; var17 <= var14 + 15; var17++) {
                  this.put(var1, var15, var17, var16, 0);
               }
            }
         }

         for (byte var21 = -1; var21 <= 1; var21 += 2) {
            int var25 = this.cx + var21 * 5;
            int var28 = this.cz - 4;
            this.put(var1, var25, var14, var28, var6);
            this.foundation(var1, var25, var14, var28, var3);

            for (int var18 = var14 + 1; var18 <= var14 + 12; var18++) {
               for (int var19 = -1; var19 <= 1; var19++) {
                  for (int var20 = -1; var20 <= 1; var20++) {
                     if (var19 != 0 || var20 != 0) {
                        this.put(var1, var25 + var19, var18, var28 + var20, var5);
                     }
                  }
               }

               this.put(var1, var25, var18, var28, var8);
            }

            this.put(var1, var25, var14 + 13, var28, var4);

            for (int var30 = -1; var30 <= 1; var30++) {
               for (int var32 = -1; var32 <= 1; var32++) {
                  this.put(var1, var25 + var30, var14 + 13, var28 + var32, var4);
               }
            }

            this.put(var1, var25, var14, var28 + 1, var7);
            this.foundation(var1, var25, var14, var28 + 1, var3);
         }

         for (int var22 = this.cx - 5; var22 <= this.cx + 5; var22++) {
            this.put(var1, var22, var14, this.cz - 1, var7);
            this.put(var1, var22, var14 + 1, this.cz - 1, var7);
            this.foundation(var1, var22, var14, this.cz - 1, var3);
         }

         for (byte var23 = -1; var23 <= 1; var23 += 2) {
            int var26 = this.cx + var23 * 5;
            this.put(var1, var26, var14, this.cz - 3, var7);
            this.put(var1, var26, var14, this.cz - 2, var7);
            this.foundation(var1, var26, var14, this.cz - 3, var3);
            this.foundation(var1, var26, var14, this.cz - 2, var3);
         }

         this.putMachine(var1, this.cx - 4, var14 + 1, this.cz, var9, var3);
         this.putMachine(var1, this.cx - 2, var14 + 1, this.cz, var11, var3);
         this.putMachine(var1, this.cx, var14 + 1, this.cz, var10, var3);
         this.putMachine(var1, this.cx + 2, var14 + 1, this.cz, var12, var3);
         this.putMachine(var1, this.cx + 4, var14 + 1, this.cz, var13, var3);
         int[][] var24 = new int[][]{{this.cx - 7, this.cz - 6}, {this.cx + 7, this.cz - 6}, {this.cx - 7, this.cz + 4}, {this.cx + 7, this.cz + 4}};

         for (int[] var33 : var24) {
            for (int var34 = var14 + 1; var34 <= var14 + 3; var34++) {
               this.put(var1, var33[0], var34, var33[1], var4);
            }

            this.foundation(var1, var33[0], var14, var33[1], var3);
         }

         if (this.ownsCell(var1, this.cx, this.cz) && !this.stampedCenter) {
            this.stampedCenter = true;
            System.out
               .println(
                  "[machines] starter worksite stamped at "
                     + this.cx
                     + ","
                     + this.groundY
                     + ","
                     + this.cz
                     + " (2x hydro_turbine 12-head sources + crusher/smelter/brazier/floodlight/capacitor from machines.json)"
               );
         }
      }
   }

   private void putMachine(Chunk var1, int var2, int var3, int var4, int var5, int var6) {
      if (var5 > 0) {
         this.put(var1, var2, var3, var4, var5);
         this.foundation(var1, var2, var3 - 1, var4, var6);
      }
   }

   private boolean ownsCell(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      return var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15;
   }

   private void put(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 255) {
         if (var5 != 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
            var1.setFracRaw(var6, var3, var7, (byte)16);
         } else {
            var1.setBlockRaw(var6, var3, var7, 0);
            var1.setFracRaw(var6, var3, var7, (byte)0);
         }
      }
   }

   private void putIfAir(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 255) {
         if (var1.getBlock(var6, var3, var7) == 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
         }
      }
   }

   private void foundation(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15) {
         int var8 = this.gen.heightAt(var2, var4);

         for (int var9 = Math.min(var3 - 1, Math.max(var8, 1)); var9 > 0; var9--) {
            int var10 = var1.getBlock(var6, var9, var7);
            if (var10 != 0 && Blocks.solid(var10) && !Blocks.liquid(var10)) {
               break;
            }

            var1.setBlockRaw(var6, var9, var7, var5);
            var1.setFracRaw(var6, var9, var7, (byte)16);
         }
      }
   }

   private void noFeature(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      if (var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15) {
         var1.markNoFeature(var4, var5);
      }
   }
}
