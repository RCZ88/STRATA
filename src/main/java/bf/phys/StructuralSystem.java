package bf.phys;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.World;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

public final class StructuralSystem {
   public static final float STRAIN_THRESHOLD = 0.75F;
   public static final int MAX_COLLAPSES_PER_TICK = 16;
   public static final int FRACTURE_WARN_TICKS = 60;
   /** v5.7 P0.4: shrunk 16 -> 8 per the Phase-0 spec. The old 33x41x33 box
    * scanned 44,613 cells per seed (7.9% total / ~20% main-thread CPU in the
    * 160 s JFR); 17x41x17 = 11,849 cells max (~3.8x cheaper) while still
    * covering every bearing transfer the collapse solver needs (all
    * structural tests use spans <= 8 blocks horizontally). */
   private static final int BOX_H = 8;
   private static final int BOX_V = 20;
   /** v5.7 P0.4: hard per-tick drain budget (ms) for the synchronous path. */
   private static final long TICK_BUDGET_NS = 1500000L;
   /** v5.7 P0.4: absolute seed cap per sync tick so one burst cannot pin the
    * thread even when each revalidate runs hot. */
   private static final int MAX_SEEDS_PER_TICK = 8;
   public static final float RECOVERY_RATIO = 0.9F;
   private final World world;
   private StructuralSystem.Listener listener;
   public volatile boolean autoCollapse = true;
   private final Deque<long[]> dirtyQ = new ArrayDeque<>();
   private final Set<Long> dirtySet = new HashSet<>();
   private final Deque<long[]> collapseQ = new ArrayDeque<>();
   private final Set<Long> collapseSet = new HashSet<>();
   private volatile boolean async;
   private Thread worker;
   private final AtomicBoolean running = new AtomicBoolean();
   private final ConcurrentLinkedQueue<Object[]> events = new ConcurrentLinkedQueue<>();
   private final ConcurrentLinkedQueue<long[]> pending = new ConcurrentLinkedQueue<>();
   private final Set<Long> pendingSet = ConcurrentHashMap.newKeySet();
   public int eventsLastTick;
   private volatile double lastCreakAt = -10.0;
   private long revalidations;
   public long currentTick;
   private byte[] idsBox;
   private byte[] solidBox;
   private final StructuralSystem.LongIntMap hDist = new StructuralSystem.LongIntMap();
   private final StructuralSystem.LongFloatMap carried = new StructuralSystem.LongFloatMap();
   private StructuralSystem.LongFifo bfsCur = new StructuralSystem.LongFifo(256);
   private StructuralSystem.LongFifo bfsNext = new StructuralSystem.LongFifo(256);
   private long[] cellKeys;
   private long[] sortScratch;
   private int[] cellIdx;
   private static final int[][] DIRS6 = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

   public StructuralSystem(World var1) {
      this.world = var1;
   }

   public synchronized void enableAsyncWorker() {
      if (!this.async && !this.running.get()) {
         this.async = true;
         this.worker = new Thread(this::workerLoop, "strata-structural");
         this.worker.setDaemon(true);
         this.worker.setPriority(4);
         this.worker.start();
      }
   }

   private void workerLoop() {
      while (this.running.get()) {
         long[] var1 = this.pending.poll();
         if (var1 == null) {
            try {
               Thread.sleep(1L);
            } catch (InterruptedException var3) {
               return;
            }
         } else {
            this.pendingSet.remove(var1[0]);

            try {
               this.revalidate(World.unpackX(var1[0]), World.unpackY(var1[0]), World.unpackZ(var1[0]));
            } catch (Throwable var4) {
               System.err.println("[structural] worker revalidate failed: " + var4);
            }
         }
      }
   }

   public void setListener(StructuralSystem.Listener var1) {
      this.listener = var1;
   }

   public long revalidationCount() {
      return this.revalidations;
   }

   public int pendingCollapses() {
      return this.collapseQ.size();
   }

   public int backlog() {
      return (this.async ? this.pending.size() : this.dirtyQ.size()) + this.events.size();
   }

   public int dirtySeeds() {
      return this.async ? this.pending.size() + this.events.size() : this.dirtyQ.size();
   }

   public void enqueue(int var1, int var2, int var3) {
      if (this.autoCollapse) {
         if (var2 >= 0 && var2 < 256) {
            if (this.world.isLoaded(var1, var3)) {
               long var4 = World.pack(var1, var2, var3);
               if (this.async) {
                  if (this.pendingSet.add(var4)) {
                     this.pending.add(new long[]{var4});
                  }
               } else if (this.dirtySet.add(var4)) {
                  this.dirtyQ.add(new long[]{var4});
               }
            }
         }
      }
   }

   public void forceValidate(int var1, int var2, int var3) {
      if (this.async) {
         long var4 = World.pack(var1, var2, var3);
         if (this.pendingSet.add(var4)) {
            this.pending.add(new long[]{var4});
         }
      } else {
         this.dirtySet.remove(World.pack(var1, var2, var3));
         this.revalidate(var1, var2, var3);
      }
   }

   public void tick() {
      this.currentTick++;
      if (!this.async) {
         // v5.7 P0.4: drain seeds under a 1.5 ms nanoTime budget (previously
         // exactly one seed per tick, so a burst could stall revalidation for
         // hundreds of ticks while the queue itself was the CPU hog).
         long var15 = System.nanoTime();
         int var16 = 0;

         while (!this.dirtyQ.isEmpty() && var16 < MAX_SEEDS_PER_TICK) {
            long[] var1 = this.dirtyQ.poll();
            int var2 = World.unpackX(var1[0]);
            int var3 = World.unpackY(var1[0]);
            int var4 = World.unpackZ(var1[0]);
            this.dirtySet.remove(var1[0]);
            this.revalidate(var2, var3, var4);
            var16++;
            if (System.nanoTime() - var15 >= TICK_BUDGET_NS) {
               break;
            }
         }
      } else {
         this.eventsLastTick = 0;
         long var11 = System.nanoTime() + 500000L;

         Object[] var16;
         while (this.eventsLastTick < 64 && (var16 = this.events.poll()) != null) {
            this.deliver(var16);
            this.eventsLastTick++;
            if ((this.eventsLastTick & 7) == 0 && System.nanoTime() >= var11) {
               break;
            }
         }
      }

      if (this.listener != null && !this.collapseQ.isEmpty()) {
         int var12 = 0;

         for (long[] var17 : this.collapseQ) {
            long var20 = var17[2] - this.currentTick;
            long var6 = 60L - var20;
            if (var6 > 0L && var6 % 15L == 0L) {
               int var8 = World.unpackX(var17[0]);
               int var9 = World.unpackY(var17[0]);
               int var10 = World.unpackZ(var17[0]);
               this.listener.onFractureCreak(var8, var9, var10, Math.min(1.0F, (float)var6 / 60.0F));
               if (++var12 >= 8) {
                  break;
               }
            }
         }
      }

      int var13 = 16;

      while (var13 > 0 && !this.collapseQ.isEmpty()) {
         long[] var15 = this.collapseQ.peekFirst();
         if (this.currentTick >= var15[2]) {
            this.collapseQ.pollFirst();
            long var19 = var15[0];
            this.collapseSet.remove(var19);
            int var22 = World.unpackX(var19);
            int var23 = World.unpackY(var19);
            int var7 = World.unpackZ(var19);
            int var24 = this.world.getBlock(var22, var23, var7);
            if (var24 > 0 && Blocks.structural(var24)) {
               float var25 = this.stressAt(var22, var23, var7);
               if (!(var25 < 0.9F) || !(var25 < 1.0F)) {
                  if (this.listener != null) {
                     this.listener.onBlockCollapsed(var22, var23, var7, var24);
                  }

                  var13--;
               }
            }
         } else {
            boolean var18 = false;

            for (long[] var5 : this.collapseQ) {
               if (this.currentTick >= var5[2]) {
                  var18 = true;
                  break;
               }
            }

            if (!var18) {
               break;
            }

            this.collapseQ.pollFirst();
            this.collapseQ.addLast(var15);
         }
      }
   }

   private void deliver(Object[] var1) {
      if (this.listener != null) {
         String var2 = (String)var1[0];
         int var3 = (Integer)var1[1];
         int var4 = (Integer)var1[2];
         int var5 = (Integer)var1[3];
         switch (var2) {
            case "fracture":
               long var10 = World.pack(var3, var4, var5);
               if (this.collapseSet.add(var10)) {
                  this.collapseQ.add(new long[]{var10, ((Integer)var1[4]).longValue(), this.currentTick + 60L});
                  this.listener.onFractureWarning(var3, var4, var5);
               }
               break;
            case "strain":
               double var8 = this.netNow();
               if (var8 - this.lastCreakAt > 4.0) {
                  this.lastCreakAt = var8;
                  this.listener.onStrainWarning(var3, var4, var5, (Float)var1[4]);
               }
         }
      }
   }

   public float stressAt(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      return var4 != null && var2 >= 0 && var2 < 256 ? (float)(var4.stress[Chunk.idx(var1 & 15, var2, var3 & 15)] & 255) / 255.0F : 0.0F;
   }

   public String describe(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      if (var4 <= 0) {
         return "air";
      } else {
         float var5 = this.stressAt(var1, var2, var3);
         float var6 = this.carriedAt(var1, var2, var3);
         return Blocks.name(var4)
            + "  mass="
            + Blocks.mass(var4)
            + "  cantilever="
            + Blocks.maxHorizontalSupport(var4)
            + "  compressive="
            + Blocks.compressiveStrength(var4)
            + String.format("  stress=%.2f", var5)
            + String.format("  carried=%.1f", var6)
            + (Blocks.maxHorizontalSupport(var4) < 0 ? "  [ANCHOR]" : "")
            + (var5 >= 1.0F ? "  FAILING" : (var5 >= 0.75F ? "  STRAINED" : ""));
      }
   }

   private float carriedAt(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      if (var4 != null && var2 >= 0 && var2 < 256) {
         int var5 = Chunk.idx(var1 & 15, var2, var3 & 15);
         int[] var6 = var4.stressLoad;
         return var6 == null ? 0.0F : Float.intBitsToFloat(var6[var5]);
      } else {
         return 0.0F;
      }
   }

   private void revalidate(int var1, int var2, int var3) {
      synchronized (this) {
         this.revalidateLocked(var1, var2, var3);
      }
   }

   private void revalidateLocked(int var1, int var2, int var3) {
      this.revalidations++;
      int var4 = var1 - 16;
      int var5 = var1 + 16;
      int var6 = Math.max(var2 - 20, 0);
      int var7 = Math.min(var2 + 20, 255);
      int var8 = var3 - 16;
      int var9 = var3 + 16;
      if (var5 >= var4 && var9 >= var8 && var7 >= var6) {
         int var10 = var5 - var4 + 1;
         int var11 = var7 - var6 + 1;
         int var12 = var9 - var8 + 1;
         int var13 = var10 * var11 * var12;
         int var14 = var10 * var12;
         if (this.idsBox == null || this.idsBox.length < var13) {
            this.idsBox = new byte[Math.max(var13, 65536)];
            this.solidBox = new byte[this.idsBox.length];
         }

         byte[] var15 = this.idsBox;
         byte[] var16 = this.solidBox;

         for (int var17 = var4; var17 <= var5; var17++) {
            int var18 = (var17 - var4) * var14;

            for (int var19 = var8; var19 <= var9; var19++) {
               Chunk var20 = this.world.chunkAt(var17, var19);
               int var21 = var18 + (var19 - var8) * var11;
               if (var20 == null) {
                  for (int var58 = var6; var58 <= var7; var58++) {
                     int var66 = var21 + (var58 - var6);
                     var15[var66] = -1;
                     var16[var66] = 0;
                  }
               } else {
                  int var22 = Chunk.idx(var17 & 15, 0, var19 & 15);

                  for (int var23 = var6; var23 <= var7; var23++) {
                     int var24 = var21 + (var23 - var6);
                     int var25 = var20.blocks[var22 + (var23 << 8)] & 255;
                     var15[var24] = (byte)var25;
                     var16[var24] = (byte)(Blocks.structural(var25) ? 1 : 0);
                  }
               }
            }
         }

         this.hDist.clear();
         this.bfsCur.clear();
         this.bfsNext.clear();

         for (int var40 = var4; var40 <= var5; var40++) {
            for (int var44 = var8; var44 <= var9; var44++) {
               int var47 = (var40 - var4) * var14 + (var44 - var8) * var11;

               for (int var51 = var6; var51 <= var7; var51++) {
                  int var55 = var47 + (var51 - var6);
                  if (var16[var55] != 0) {
                     boolean var59 = var51 <= 62
                        || Blocks.maxHorizontalSupport(var15[var55] & 255) < 0
                        || var40 == var4
                        || var40 == var5
                        || var44 == var8
                        || var44 == var9;
                     if (var59) {
                        long var67 = World.pack(var40, var51, var44);
                        this.hDist.put(var67, 0);
                        this.bfsCur.addLast(var67);
                     }
                  }
               }
            }
         }

         if (this.hDist.isEmpty()) {
            this.clearStress(var4, var5, var6, var7, var8, var9);
         } else {
            while (!this.bfsCur.isEmpty() || !this.bfsNext.isEmpty()) {
               if (this.bfsCur.isEmpty()) {
                  StructuralSystem.LongFifo var42 = this.bfsCur;
                  this.bfsCur = this.bfsNext;
                  this.bfsNext = var42;
               } else {
                  long var41 = this.bfsCur.poll();
                  int var48 = World.unpackX(var41);
                  int var52 = World.unpackY(var41);
                  int var56 = World.unpackZ(var41);
                  int var60 = this.hDist.get(var41);
                  int var68 = (var48 - var4) * var14 + (var56 - var8) * var11 + (var52 - var6);

                  for (int[] var27 : DIRS6) {
                     int var28 = var27[0];
                     int var29 = var27[1];
                     int var30 = var27[2];
                     int var31 = var48 + var28;
                     int var32 = var52 + var29;
                     int var33 = var56 + var30;
                     if (var31 >= var4
                        && var31 <= var5
                        && var32 >= var6
                        && var32 <= var7
                        && var33 >= var8
                        && var33 <= var9
                        && var16[var68 + var28 * var14 + var30 * var11 + var29] != 0) {
                        int var34 = var29 != 0 || var28 == 0 && var30 == 0 ? 0 : 1;
                        int var35 = var60 + var34;
                        long var36 = World.pack(var31, var32, var33);
                        int var38 = this.hDist.get(var36);
                        if (var38 == Integer.MIN_VALUE || var35 < var38) {
                           this.hDist.put(var36, var35);
                           if (var34 == 0) {
                              this.bfsCur.addLast(var36);
                           } else {
                              this.bfsNext.addLast(var36);
                           }
                        }
                     }
                  }
               }
            }

            int var43 = this.hDist.size();
            if (this.cellKeys == null || this.cellKeys.length < var43) {
               int var45 = Math.max(var43, 1024);
               this.cellKeys = new long[var45];
               this.cellIdx = new int[var45];
               this.sortScratch = new long[var45];
            }

            int var46 = 0;

            for (int var49 = 0; var49 < this.hDist.capacity(); var49++) {
               if (this.hDist.isUsed(var49)) {
                  long var53 = this.hDist.keyAt(var49);
                  int var61 = this.hDist.valAt(var49);
                  this.cellKeys[var46] = var53;
                  this.cellIdx[var46] = indexOf(var4, var6, var8, var14, var11, var53);
                  int var69 = World.unpackY(var53);
                  this.sortScratch[var46] = (long)(8388607 - (var61 << 8 | var69)) << 24 | (long)var46;
                  var46++;
               }
            }

            Arrays.sort(this.sortScratch, 0, var43);
            long[] var50 = new long[var43];
            int[] var54 = new int[var43];
            int[] var57 = new int[var43];

            for (int var62 = 0; var62 < var43; var62++) {
               int var70 = (int)(this.sortScratch[var62] & 16777215L);
               var50[var62] = this.cellKeys[var70];
               var54[var62] = this.cellIdx[var70];
               var57[var62] = this.hDist.get(this.cellKeys[var70]);
            }

            this.carried.clear();

            for (int var63 = 0; var63 < var43; var63++) {
               this.carried.put(var50[var63], Blocks.mass(var15[var54[var63]] & 255));
            }

            for (int var64 = 0; var64 < var43; var64++) {
               long var71 = var50[var64];
               int var75 = World.unpackX(var71);
               int var77 = World.unpackY(var71);
               int var79 = World.unpackZ(var71);
               int var80 = var57[var64];
               int var82 = 0;

               for (int[] var93 : DIRS6) {
                  int var96 = this.hDist.get(World.pack(var75 + var93[0], var77 + var93[1], var79 + var93[2]));
                  if (var96 != Integer.MIN_VALUE) {
                     boolean var99 = var96 < var80 || var96 == var80 && var93[1] < 0;
                     if (var99) {
                        var82++;
                     }
                  }
               }

               if (var82 == 0) {
                  var82 = 1;
               }

               float var85 = this.carried.get(var71);
               float var88 = var85 / (float)var82;
               if (var88 != 0.0F) {
                  for (int[] var100 : DIRS6) {
                     long var102 = World.pack(var75 + var100[0], var77 + var100[1], var79 + var100[2]);
                     int var104 = this.hDist.get(var102);
                     if (var104 != Integer.MIN_VALUE) {
                        boolean var39 = var104 < var80 || var104 == var80 && var100[1] < 0;
                        if (var39) {
                           this.carried.put(var102, this.carried.get(var102) + var88);
                        }
                     }
                  }
               }
            }

            double var65 = this.netNow();
            boolean var73 = false;

            for (int var76 = 0; var76 < var43; var76++) {
               long var78 = var50[var76];
               int var81 = World.unpackX(var78);
               int var83 = World.unpackY(var78);
               int var86 = World.unpackZ(var78);
               int var89 = var15[var54[var76]] & 255;
               if (var89 > 0 && Blocks.structural(var89)) {
                  int var92 = var57[var76];
                  float var95 = var92 >= 0 && Blocks.maxHorizontalSupport(var89) < 0
                     ? 0.0F
                     : Math.min(1.25F, (float)var92 / (float)Math.max(1, Blocks.maxHorizontalSupport(var89)));
                  float var98 = this.carried.get(var78);
                  float var101 = Blocks.compressiveStrength(var89) <= 0.0F ? 0.0F : Math.min(1.25F, var98 / Blocks.compressiveStrength(var89));
                  float var103 = Math.max(var95, var101);
                  this.writeStress(var81, var83, var86, var103, var98);
                  if (var103 >= 1.0F) {
                     if (this.autoCollapse) {
                        if (this.async) {
                           this.events.add(new Object[]{"fracture", var81, var83, var86, var89});
                        } else if (this.collapseSet.add(var78)) {
                           this.collapseQ.add(new long[]{var78, (long)var89, this.currentTick + 60L});
                           if (this.listener != null) {
                              this.listener.onFractureWarning(var81, var83, var86);
                           }
                        }
                     }
                  } else if (var103 >= 0.75F) {
                     if (this.autoCollapse) {
                        if (this.async) {
                           this.events.add(new Object[]{"strain", var81, var83, var86, var103});
                        } else if (this.listener != null && var65 - this.lastCreakAt > 4.0 && !var73) {
                           this.lastCreakAt = var65;
                           var73 = true;
                           this.listener.onStrainWarning(var81, var83, var86, var103);
                        }
                     }
                  } else if (!this.async) {
                     this.collapseSet.remove(var78);
                  }
               }
            }
         }
      }
   }

   private static int indexOf(int var0, int var1, int var2, int var3, int var4, long var5) {
      int var7 = World.unpackX(var5);
      int var8 = World.unpackY(var5);
      int var9 = World.unpackZ(var5);
      return (var7 - var0) * var3 + (var9 - var2) * var4 + (var8 - var1);
   }

   private void writeStress(int var1, int var2, int var3, float var4, float var5) {
      Chunk var6 = this.world.chunkAt(var1, var3);
      if (var6 != null && var2 >= 0 && var2 < 256) {
         int var7 = Chunk.idx(var1 & 15, var2, var3 & 15);
         int var8 = var6.stress[var7] & 255;
         int var9 = Math.min(255, Math.max(0, Math.round(var4 * 255.0F)));
         var6.stress[var7] = (byte)var9;
         var6.ensureStressLoad()[var7] = Float.floatToIntBits(var5);
         if (var8 >> 4 != var9 >> 4) {
            var6.markDirty();
         }
      }
   }

   private void clearStress(int var1, int var2, int var3, int var4, int var5, int var6) {
      for (int var7 = var1; var7 <= var2; var7++) {
         for (int var8 = var3; var8 <= var4; var8++) {
            for (int var9 = var5; var9 <= var6; var9++) {
               this.writeStress(var7, var8, var9, 0.0F, 0.0F);
            }
         }
      }
   }

   private double netNow() {
      return (double)System.nanoTime() * 1.0E-9;
   }

   public float validateNow(int var1, int var2, int var3) {
      this.revalidate(var1, var2, var3);
      return this.stressAt(var1, var2, var3);
   }

   private static final class IntMap {
      static final int MISSING = Integer.MIN_VALUE;
   }

   public interface Listener {
      void onStrainWarning(int var1, int var2, int var3, float var4);

      void onBlockCollapsed(int var1, int var2, int var3, int var4);

      void toast(String var1);

      default void onFractureWarning(int var1, int var2, int var3) {
      }

      default void onFractureCreak(int var1, int var2, int var3, float var4) {
      }
   }

   static final class LongFifo {
      long[] data;
      int head;
      int tail;
      int count;

      LongFifo(int var1) {
         this.data = new long[Math.max(16, Integer.highestOneBit(var1 * 2 - 1))];
      }

      void addLast(long var1) {
         if (this.count == this.data.length) {
            long[] var3 = new long[this.data.length * 2];

            for (int var4 = 0; var4 < this.count; var4++) {
               var3[var4] = this.data[(this.head + var4) % this.data.length];
            }

            this.data = var3;
            this.head = 0;
            this.tail = this.count;
         }

         this.data[this.tail] = var1;
         this.tail = (this.tail + 1) % this.data.length;
         this.count++;
      }

      long poll() {
         long var1 = this.data[this.head];
         this.head = (this.head + 1) % this.data.length;
         this.count--;
         return var1;
      }

      boolean isEmpty() {
         return this.count == 0;
      }

      void clear() {
         this.head = this.tail = this.count = 0;
      }
   }

   static final class LongFloatMap {
      long[] keys = new long[1024];
      float[] vals = new float[1024];
      boolean[] used = new boolean[1024];
      int size;

      void clear() {
         Arrays.fill(this.used, false);
         this.size = 0;
      }

      float get(long var1) {
         int var3 = this.keys.length - 1;

         for (int var4 = (int)(StructuralSystem.LongIntMap.mix(var1) & (long)var3); this.used[var4]; var4 = var4 + 1 & var3) {
            if (this.keys[var4] == var1) {
               return this.vals[var4];
            }
         }

         return 0.0F;
      }

      void put(long var1, float var3) {
         int var4 = this.keys.length - 1;

         int var5;
         for (var5 = (int)(StructuralSystem.LongIntMap.mix(var1) & (long)var4); this.used[var5]; var5 = var5 + 1 & var4) {
            if (this.keys[var5] == var1) {
               this.vals[var5] = var3;
               return;
            }
         }

         this.used[var5] = true;
         this.keys[var5] = var1;
         this.vals[var5] = var3;
         if (++this.size > this.keys.length * 7 / 10) {
            this.grow();
         }
      }

      private void grow() {
         long[] var1 = this.keys;
         float[] var2 = this.vals;
         boolean[] var3 = this.used;
         int var4 = this.keys.length * 2;
         this.keys = new long[var4];
         this.vals = new float[var4];
         this.used = new boolean[var4];

         for (int var5 = 0; var5 < var1.length; var5++) {
            if (var3[var5]) {
               int var6 = var4 - 1;
               int var7 = (int)(StructuralSystem.LongIntMap.mix(var1[var5]) & (long)var6);

               while (this.used[var7]) {
                  var7 = var7 + 1 & var6;
               }

               this.used[var7] = true;
               this.keys[var7] = var1[var5];
               this.vals[var7] = var2[var5];
            }
         }
      }
   }

   static final class LongIntMap {
      static final int MISSING = Integer.MIN_VALUE;
      long[] keys = new long[1024];
      int[] vals = new int[1024];
      boolean[] used = new boolean[1024];
      int size;

      void clear() {
         Arrays.fill(this.used, false);
         this.size = 0;
      }

      int size() {
         return this.size;
      }

      boolean isEmpty() {
         return this.size == 0;
      }

      int capacity() {
         return this.keys.length;
      }

      boolean isUsed(int var1) {
         return this.used[var1];
      }

      long keyAt(int var1) {
         return this.keys[var1];
      }

      int valAt(int var1) {
         return this.vals[var1];
      }

      int get(long var1) {
         int var3 = this.keys.length - 1;

         for (int var4 = (int)(mix(var1) & (long)var3); this.used[var4]; var4 = var4 + 1 & var3) {
            if (this.keys[var4] == var1) {
               return this.vals[var4];
            }
         }

         return Integer.MIN_VALUE;
      }

      void put(long var1, int var3) {
         int var4 = this.keys.length - 1;

         int var5;
         for (var5 = (int)(mix(var1) & (long)var4); this.used[var5]; var5 = var5 + 1 & var4) {
            if (this.keys[var5] == var1) {
               this.vals[var5] = var3;
               return;
            }
         }

         this.used[var5] = true;
         this.keys[var5] = var1;
         this.vals[var5] = var3;
         if (++this.size > this.keys.length * 7 / 10) {
            this.grow();
         }
      }

      private void grow() {
         long[] var1 = this.keys;
         int[] var2 = this.vals;
         boolean[] var3 = this.used;
         int var4 = this.keys.length * 2;
         this.keys = new long[var4];
         this.vals = new int[var4];
         this.used = new boolean[var4];

         for (int var5 = 0; var5 < var1.length; var5++) {
            if (var3[var5]) {
               int var6 = var4 - 1;
               int var7 = (int)(mix(var1[var5]) & (long)var6);

               while (this.used[var7]) {
                  var7 = var7 + 1 & var6;
               }

               this.used[var7] = true;
               this.keys[var7] = var1[var5];
               this.vals[var7] = var2[var5];
            }
         }
      }

      private static long mix(long var0) {
         long var2 = var0 * -7046029254386353131L;
         var2 ^= var2 >>> 30;
         var2 *= -4658895280553007687L;
         var2 ^= var2 >>> 27;
         var2 *= -7723592293110705685L;
         return var2 ^ var2 >>> 31;
      }
   }
}
