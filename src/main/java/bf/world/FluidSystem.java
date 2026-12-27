package bf.world;

import bf.game.Blocks;
import java.util.PriorityQueue;

public final class FluidSystem {
   private final World world;
   private final PriorityQueue<long[]> fluidQ = new PriorityQueue<>((var0, var1x) -> {
      int var2 = Long.compare(var0[0], var1x[0]);
      if (var2 != 0) {
         return var2;
      } else {
         int var3 = World.unpackY(var0[1]);
         int var4 = World.unpackY(var1x[1]);
         return var3 != var4 ? Integer.compare(var4, var3) : Long.compare(var0[1], var1x[1]);
      }
   });
   /** R28-verify L7 (JFR finding): the scheduled-cell membership set was a
    * boxed HashSet<Long>, so every scheduled check, every schedule and every
    * per-tick dequeue allocated a Long.valueOf - the fluid tick runs every
    * simulation tick with a live fluid queue (the gate log holds 1,648
    * queued cells), making this a genuine per-tick hot-path allocation.
    * Swapped for the project's primitive open-addressed set (bf.util), same
    * membership semantics, zero boxing. The PriorityQueue<long[]> enqueue
    * allocation stays: it is event-driven (one array per scheduled cell at
    * edit time), not per-tick. */
   private final bf.util.LongOpenHashSet fluidScheduled = new bf.util.LongOpenHashSet();
   private long fluidTick;
   public long movedMass;
   // R38 BATCHED PRODUCERS (the R38 perf log's [HITCH] stack
   // FluidSystem.setFluid -> World.enqueueRelight: every fluid cell change
   // took the relight lock AND boxed a voxelDirty Long - up to 1024 times per
   // tick). The tick now collects touched cells + chunk keys lock-free
   // (single-threaded main-tick owner) and flushes ONCE per tick.
   private final bf.util.LongRing relightBatch = new bf.util.LongRing();
   private final bf.util.LongOpenHashSet relightBatchSeen = new bf.util.LongOpenHashSet();
   private final bf.util.LongOpenHashSet voxelBatch = new bf.util.LongOpenHashSet();
   private static final int[][] DIAG4 = new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
   private static final int[][] H4 = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
   private static final int[][] DIRS6 = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

   FluidSystem(World var1) {
      this.world = var1;
   }

   public void reset() {
      this.fluidQ.clear();
      this.fluidScheduled.clear();
      this.relightBatch.clear();
      this.relightBatchSeen.clear();
      this.voxelBatch.clear();
      this.fluidTick = 0L;
   }

   public int queueSize() {
      return this.fluidQ.size();
   }

   public void wake(int var1, int var2, int var3) {
      this.scheduleFluid(var1, var2, var3, 1);

      for (int[] var7 : DIRS6) {
         this.scheduleFluid(var1 + var7[0], var2 + var7[1], var3 + var7[2], 1);
      }

      for (int[] var11 : DIAG4) {
         this.scheduleFluid(var1 + var11[0], var2, var3 + var11[1], 2);
      }

      this.scheduleFluid(var1, var2 - 1, var3, 1);
   }

   public int getHeadPressure(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      if (var4 > 0 && Blocks.liquid(var4)) {
         int var5 = 0;

         for (int var6 = var2; var6 < 256 && var5 < 32; var6++) {
            int var7 = this.world.getBlock(var1, var6, var3);
            if (var7 != var4) {
               break;
            }

            var5++;
         }

         return Math.max(1, var5);
      } else {
         return 0;
      }
   }

   public void scheduleFluid(int var1, int var2, int var3, int var4) {
      if (var2 < 0 || this.world.drawdown == null || !this.world.drawdown.caSuppressed(var1, var3)) {
         if (var2 >= 0 && var2 < 256 && this.world.isLoaded(var1, var3)) {
            long var5 = World.pack(var1, var2, var3);
            if (!this.fluidScheduled.contains(var5)) {
               this.fluidScheduled.add(var5);
               this.fluidQ.add(new long[]{this.fluidTick + (long)var4, var5});
            }
         }
      }
   }

   public void tick() {
      this.fluidTick++;
      int var1 = 1024;

      while (var1-- > 0 && !this.fluidQ.isEmpty() && ((long[])this.fluidQ.peek())[0] <= this.fluidTick) {
         long[] var2 = this.fluidQ.poll();
         this.fluidScheduled.remove(var2[1]);
         int var3 = World.unpackX(var2[1]);
         int var4 = World.unpackY(var2[1]);
         int var5 = World.unpackZ(var2[1]);
         this.updateFluid(var3, var4, var5);
      }

      // R38: ONE flushed batch per tick - one relight lock section and one
      // deduped voxelDirty transfer instead of up to 1024 of each. Same
      // membership-coalescing semantics as the per-cell enqueue (the World
      // batch path shares relightAddLocked).
      if (!this.relightBatch.isEmpty()) {
         this.world.enqueueRelightBatch(this.relightBatch);
         this.relightBatch.clear();
         this.relightBatchSeen.clear();
      }

      if (!this.voxelBatch.isEmpty()) {
         this.world.addAllVoxelDirty(this.voxelBatch);
      }
   }

   /** R38: per-tick collector for the relight batch (lock-free; the fluid
    * tick is single-threaded on the main tick). */
   private void queueRelight(int var1, int var2, int var3) {
      long var4 = World.pack(var1, var2, var3);
      if (this.relightBatchSeen.add(var4)) {
         this.relightBatch.add(var4);
      }
   }

   void setFluid(int var1, int var2, int var3, int var4, int var5) {
      Chunk var6 = this.world.chunkAt(var1, var3);
      if (var6 != null) {
         int var7 = var1 & 15;
         int var8 = var3 & 15;
         int var9 = var6.getBlock(var7, var2, var8);
         if (var9 == 0 || Blocks.replaceable(var9) || Blocks.liquid(var9) && var9 == var4) {
            if (!Blocks.liquid(var9) || var9 == var4) {
               var6.setBlockRaw(var7, var2, var8, var4);
               var6.setFlow(var7, var2, var8, var5);
               var6.markDirty();
               this.voxelBatch.add(Chunk.key(var6.cx, var6.cz));
               this.queueRelight(var1, var2, var3);
               if (this.world.electrical.isGridBlock(this.world.getBlock(var1, var2 + 1, var3))
                  || this.world.electrical.isGridBlock(this.world.getBlock(var1, var2 - 1, var3))) {
                  this.world.electrical.enqueueSeed(var1, var2, var3);
               }
            }
         }
      }
   }

   void removeFluid(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      if (var4 != null) {
         int var5 = var1 & 15;
         int var6 = var3 & 15;
         if (Blocks.liquid(var4.getBlock(var5, var2, var6))) {
            var4.setBlockRaw(var5, var2, var6, 0);
            var4.setFlow(var5, var2, var6, 0);
            var4.markDirty();
            this.voxelBatch.add(Chunk.key(var4.cx, var4.cz));
            this.queueRelight(var1, var2, var3);
            if (this.world.electrical.isGridBlock(this.world.getBlock(var1, var2 + 1, var3))
               || this.world.electrical.isGridBlock(this.world.getBlock(var1, var2 - 1, var3))) {
               this.world.electrical.enqueueSeed(var1, var2, var3);
            }

            this.scheduleFluid(var1, var2 - 1, var3, 1);
            this.scheduleFluid(var1 + 1, var2, var3, 1);
            this.scheduleFluid(var1 - 1, var2, var3, 1);
            this.scheduleFluid(var1, var2, var3 + 1, 1);
            this.scheduleFluid(var1, var2, var3 - 1, 1);
         }
      }
   }

   public float getFlowSpeed(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      if (var4 > 0 && Blocks.liquid(var4)) {
         int var5 = this.world.getFlowAt(var1, var2, var3);
         if (var5 <= 0) {
            var5 = 8;
         }

         float var6 = 0.0F;
         int var7 = this.world.getBlock(var1, var2 - 1, var3);
         if (var7 == 0 || Blocks.replaceable(var7) && !Blocks.liquid(var7)) {
            var6 = (float)var5;
         }

         for (int[] var11 : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int var12 = this.world.getBlock(var1 + var11[0], var2, var3 + var11[1]);
            if (var12 == var4) {
               int var13 = this.world.getFlowAt(var1 + var11[0], var2, var3 + var11[1]);
               if (var13 <= 0) {
                  var13 = 8;
               }

               var6 = Math.max(var6, (float)(var5 - var13));
            } else if (var12 == 0 || Blocks.replaceable(var12) && !Blocks.liquid(var12)) {
               var6 = Math.max(var6, (float)var5 * 0.5F);
            }
         }

         return var6;
      } else {
         return 0.0F;
      }
   }

   public float[] flowVector(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      if (var4 > 0 && Blocks.liquid(var4)) {
         int var5 = this.world.getFlowAt(var1, var2, var3);
         if (var5 <= 0) {
            var5 = 8;
         }

         float var6 = 0.0F;
         float var7 = 0.0F;
         int var8 = this.world.getBlock(var1, var2 - 1, var3);
         float var9 = 0.0F;
         if (var8 == 0 || Blocks.replaceable(var8) && !Blocks.liquid(var8)) {
            var9 = (float)var5;
         }

         for (int[] var13 : H4) {
            int var14 = var1 + var13[0];
            int var15 = var3 + var13[1];
            int var16 = this.world.getBlock(var14, var2, var15);
            if (var16 == var4) {
               int var17 = this.world.getFlowAt(var14, var2, var15);
               if (var17 <= 0) {
                  var17 = 8;
               }

               if (var5 - var17 > 0) {
                  var6 += (float)(var13[0] * (var5 - var17));
                  var7 += (float)(var13[1] * (var5 - var17));
                  var9 = Math.max(var9, (float)(var5 - var17));
               }
            } else if (var16 == 0 || Blocks.replaceable(var16) && !Blocks.liquid(var16)) {
               var6 += (float)(var13[0] * var5) * 0.5F;
               var7 += (float)(var13[1] * var5) * 0.5F;
               var9 = Math.max(var9, (float)var5 * 0.5F);
            }
         }

         float var18 = (float)Math.sqrt((double)(var6 * var6 + var7 * var7));
         if (var18 > 1.0E-4F) {
            var6 /= var18;
            var7 /= var18;
         }

         return new float[]{var6, 0.0F, var7, var9};
      } else {
         return new float[]{0.0F, 0.0F, 0.0F, 0.0F};
      }
   }

   private int levelAt(int var1, int var2, int var3) {
      int var4 = this.world.getFlowAt(var1, var2, var3);
      if (var4 <= 0) {
         Chunk var5 = this.world.chunkAt(var1, var3);
         if (var5 != null && Blocks.liquid(this.world.getBlock(var1, var2, var3))) {
            var5.setFlow(var1 & 15, var2, var3 & 15, 8);
            var5.markDirty();
            var4 = 8;
         }
      }

      return var4;
   }

   private void setLevel(int var1, int var2, int var3, int var4) {
      Chunk var5 = this.world.chunkAt(var1, var3);
      if (var5 != null) {
         var5.setFlow(var1 & 15, var2, var3 & 15, var4);
         var5.markDirty();
         this.voxelBatch.add(Chunk.key(var5.cx, var5.cz));
      }
   }

   private boolean canEnter(int var1, int var2, int var3, int var4) {
      int var5 = this.world.getBlock(var1, var2, var3);
      if (var5 == 0 || var5 == -1) {
         return var5 == 0;
      } else {
         return Blocks.liquid(var5) ? var5 == var4 : Blocks.replaceable(var5) && !Blocks.liquid(var5);
      }
   }

   private int pour(int var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      if (var7 <= 0) {
         return 0;
      } else {
         int var8 = this.world.getBlock(var1, var2, var3);
         int var9 = this.levelAt(var1, var2, var3);
         boolean var10 = var9 == 8 && !Blocks.liquid(this.world.getBlock(var1, var2 + 1, var3));
         int var11 = var10 ? var7 : Math.min(var7, var9);
         if (var11 <= 0) {
            return 0;
         } else {
            int var12 = this.world.getBlock(var4, var5, var6);
            int var13 = Blocks.liquid(var12) && var12 == var8 ? this.levelAt(var4, var5, var6) : 0;
            int var14 = 7 - var13;
            if (var14 <= 0) {
               return 0;
            } else {
               int var15 = Math.min(var11, var14);
               if (var13 == 0) {
                  this.setFluid(var4, var5, var6, var8, Math.min(7, var15));
               } else {
                  this.setLevel(var4, var5, var6, var13 + var15);
               }

               this.movedMass += (long)var15;
               if (!var10) {
                  int var16 = var9 - var15;
                  if (var16 <= 0) {
                     this.removeFluid(var1, var2, var3);
                  } else {
                     this.setLevel(var1, var2, var3, var16);
                  }
               }

               this.scheduleFluid(var4, var5, var6, 2);
               return var15;
            }
         }
      }
   }

   private void updateFluid(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      if (var4 != -1) {
         if (var4 == 0) {
            int var18 = this.world.getBlock(var1, var2 + 1, var3);
            if (Blocks.liquid(var18)) {
               int var19 = this.levelAt(var1, var2 + 1, var3);
               if (var19 < 8) {
                  this.removeFluid(var1, var2 + 1, var3);
                  this.setFluid(var1, var2, var3, var18, Math.min(7, var19));
                  this.movedMass = this.movedMass + (long)Math.min(7, var19);
                  this.scheduleFluid(var1, var2, var3, 2);
               } else {
                  this.setFluid(var1, var2, var3, var18, 7);
                  this.scheduleFluid(var1, var2, var3, 2);
               }
            }
         } else if (Blocks.liquid(var4)) {
            int var5 = Blocks.flowTicks(var4);
            int var6 = this.levelAt(var1, var2, var3);
            boolean var7 = Blocks.liquid(this.world.getBlock(var1, var2 + 1, var3));
            boolean var8 = var6 == 8 && !var7;
            if (var4 == 75 || var4 == 9) {
               int var9 = var4 == 75 ? 9 : 75;

               for (int[] var13 : DIRS6) {
                  if (this.world.getBlock(var1 + var13[0], var2 + var13[1], var3 + var13[2]) == var9) {
                     if (var4 == 75) {
                        this.world.setBlock(var1, var2, var3, var6 == 8 ? 33 : 3, true);
                        return;
                     }

                     this.world.setBlock(var1 + var13[0], var2 + var13[1], var3 + var13[2], var6 == 8 ? 33 : 4, true);
                  }
               }
            }

            int var20 = this.world.getBlock(var1, var2 - 1, var3);
            if (var20 != 0 && (!Blocks.replaceable(var20) || Blocks.liquid(var20))) {
               if (Blocks.liquid(var20) && var20 == var4) {
                  int var21 = this.pour(var1, var2, var3, var1, var2 - 1, var3, var8 ? 7 : var6);
                  if (!var8 && var21 > 0) {
                     return;
                  }
               }

               if (var6 > 1 || var8 && var6 >= 8) {
                  int var22 = -1;
                  int var24 = Integer.MAX_VALUE;

                  for (int var26 = 0; var26 < 4; var26++) {
                     int[] var29 = H4[var26];
                     int var14 = var1 + var29[0];
                     int var15 = var3 + var29[1];
                     int var16 = this.world.getBlock(var14, var2, var15);
                     int var17;
                     if (var16 == var4) {
                        var17 = this.levelAt(var14, var2, var15);
                     } else {
                        if (!this.canEnter(var14, var2, var15, var4)) {
                           continue;
                        }

                        var17 = 0;
                     }

                     if (var17 < var24) {
                        var24 = var17;
                        var22 = var26;
                     }
                  }

                  if (var22 >= 0 && var24 < var6 - 1) {
                     int var28 = Math.max(1, (var6 - var24) / 2);
                     if (var8) {
                        var28 = Math.min(7, Math.max(var28, 2));
                     }

                     int[] var31 = H4[var22];
                     this.pour(var1, var2, var3, var1 + var31[0], var2, var3 + var31[1], var28);
                     this.scheduleFluid(var1 + 1, var2, var3, var5);
                     this.scheduleFluid(var1 - 1, var2, var3, var5);
                     this.scheduleFluid(var1, var2, var3 + 1, var5);
                     this.scheduleFluid(var1, var2, var3 - 1, var5);
                     return;
                  }
               }

               if (!var8 && var6 <= 1 && !var7 && !Blocks.liquid(var20)) {
                  boolean var23 = false;

                  for (int[] var32 : H4) {
                     int var33 = this.world.getBlock(var1 + var32[0], var2, var3 + var32[1]);
                     if (var33 == var4) {
                        int var34 = this.levelAt(var1 + var32[0], var2, var3 + var32[1]);
                        if (var34 > 1) {
                           var23 = true;
                           break;
                        }
                     }
                  }

                  if (!var23) {
                     this.removeFluid(var1, var2, var3);
                  } else {
                     this.scheduleFluid(var1, var2, var3, 80);
                  }
               } else {
                  if (this.canMoveMass(var1, var2, var3, var4, var6)) {
                     this.scheduleFluid(var1, var2, var3, var5 + 10);
                  }
               }
            } else {
               this.pour(var1, var2, var3, var1, var2 - 1, var3, var8 ? 7 : var6);
            }
         }
      }
   }

   private boolean canMoveMass(int var1, int var2, int var3, int var4, int var5) {
      int var6 = this.world.getBlock(var1, var2 - 1, var3);
      if (var6 != 0 && (!Blocks.replaceable(var6) || Blocks.liquid(var6))) {
         for (int[] var10 : H4) {
            int var11 = this.world.getBlock(var1 + var10[0], var2, var3 + var10[1]);
            if (var11 == 0 || Blocks.replaceable(var11) && !Blocks.liquid(var11)) {
               return true;
            }

            if (var11 == var4) {
               int var12 = this.world.getFlowAt(var1 + var10[0], var2, var3 + var10[1]);
               if (var12 < var5 - 1) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return true;
      }
   }

   public void wakeGeneratedWater(Chunk var1, boolean var2) {
      if (var1 != null && var1.stage != Chunk.Stage.EMPTY) {
         this.scanGeneratedWater(var1, 0, 16, 0, 16);
         if (var2) {
            int[][] var3 = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

            for (int[] var7 : var3) {
               Chunk var8 = this.world.chunk(var1.cx + var7[0], var1.cz + var7[1]);
               if (var8 != null && var8.stage != Chunk.Stage.EMPTY) {
                  if (var7[0] == 1) {
                     this.scanGeneratedWater(var8, 0, 1, 0, 16);
                  } else if (var7[0] == -1) {
                     this.scanGeneratedWater(var8, 15, 16, 0, 16);
                  } else if (var7[1] == 1) {
                     this.scanGeneratedWater(var8, 0, 16, 0, 1);
                  } else {
                     this.scanGeneratedWater(var8, 0, 16, 15, 16);
                  }
               }
            }
         }
      }
   }

   private void scanGeneratedWater(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var1.cx * 16;
      int var7 = var1.cz * 16;

      for (int var8 = var2; var8 < var3; var8++) {
         for (int var9 = var4; var9 < var5; var9++) {
            for (int var10 = 0; var10 < 256; var10++) {
               int var11 = var1.blocks[Chunk.idx(var8, var10, var9)] & 255;
               if (var11 != 0 && Blocks.liquid(var11)) {
                  int var12 = var6 + var8;
                  int var13 = var7 + var9;
                  if (this.borderActiveLiquid(var12, var10, var13, var11)) {
                     this.scheduleFluid(var12, var10, var13, 5 + (int)(Math.abs(World.hash2(var12, var13)) * 20.0));
                  }
               }
            }
         }
      }
   }

   private boolean borderActiveLiquid(int var1, int var2, int var3, int var4) {
      int var5 = this.world.getFlowAt(var1, var2, var3);
      int[][] var6 = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

      for (int[] var10 : var6) {
         int var11 = this.world.getBlock(var1 + var10[0], var2 + var10[1], var3 + var10[2]);
         if (var11 == 0) {
            return true;
         }

         if (var11 != -1 && Blocks.liquid(var11) && var11 == var4) {
            int var12 = this.world.getFlowAt(var1 + var10[0], var2 + var10[1], var3 + var10[2]);
            if (var12 < var5) {
               return true;
            }
         }
      }

      return false;
   }

   public boolean isLiquid(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      return var4 > 0 && Blocks.liquid(var4);
   }
}
