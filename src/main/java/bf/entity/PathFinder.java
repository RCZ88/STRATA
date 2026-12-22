package bf.entity;

import bf.util.Rng;
import bf.world.World;
import java.util.Arrays;

/**
 * v5.9 UNFREEZE (mission B): time-budgeted LOCAL A* over the voxel grid.
 *
 * Region: nodes are packed RELATIVE to the mob's feet cell, bounded to
 * |dx|,|dz| <= 12 and |dy| <= 5 (worst grid 25x11x25). Cost model: octile
 * distance on XZ + 1.5 per block of climb; a cell is walkable when it has
 * 2 blocks of headroom AND a solid floor under it (the same solidity
 * predicates Mob.mobTick's jump-assist uses); step-up/down of 1 block is
 * allowed, diagonals may not cut wall corners.
 *
 * ZERO ALLOCATION AFTER WARMUP: the node store is preallocated parallel
 * arrays indexed by the packed node key, the open list is a preallocated
 * binary min-heap (int keys + float f-scores) that grows x2 once if ever
 * needed, then stays stable. Single-threaded main tick - MobManager owns
 * ONE instance and never shares it.
 *
 * THE BUDGET LAW: tryPlan expands nodes while (expansions < 900 &&
 * nanoTime < deadlineNanos). On budget exhaustion it returns the
 * best-effort PARTIAL path (the generated node with the minimum heuristic,
 * when that made progress toward the target) else PATH_NONE. The tick is
 * NEVER blocked: an unplanned mob keeps the verified legacy direct chase.
 */
public final class PathFinder {
   public static final int PATH_NONE = 0;
   public static final int PATH_FULL = 1;
   public static final int PATH_PARTIAL = 2;
   /** |dx|,|dz| bound around the search origin */
   static final int RXZ = 12;
   /** |dy| bound around the search origin */
   static final int RY = 5;
   /** hard expansion cap per plan (mission: never a full 6875-cell flood) */
   static final int MAX_EXPAND = 900;
   /** packed key space: 5 bits x, 4 bits y, 5 bits z of (rel + center) */
   private static final int KEYS = 1 << 14;

   private final float[] g = new float[KEYS];
   private final int[] parent = new int[KEYS];
   private final byte[] state = new byte[KEYS]; // 0 unseen, 1 open, 2 closed
   private int[] heap = new int[1025];
   private float[] heapF = new float[1025];
   private int heapSize;
   /** parent-chain walk scratch (region paths are far shorter) */
   private final int[] chain = new int[512];
   /** diagnostics for the F3 overlay / bench probes */
   public int lastExpansions;
   public long lastPlanNanos;
   public int plansTotal;

   /** pack a relative cell into its node key */
   private static int key(int var0, int var1, int var2) {
      return (var0 + RXZ << 9) | (var1 + RY << 5) | var2 + RXZ;
   }

   private static int relX(int var0) {
      return (var0 >> 9 & 31) - RXZ;
   }

   private static int relY(int var0) {
      return (var0 >> 5 & 15) - RY;
   }

   private static int relZ(int var0) {
      return (var0 & 31) - RXZ;
   }

   /** octile distance on XZ + 1.5 per block of climb (matches step cost) */
   private static float h(int var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = Math.abs(var0 - var3);
      int var7 = Math.abs(var2 - var5);
      float var8 = (float)Math.max(var6, var7) + 0.41421356F * (float)Math.min(var6, var7);
      return var8 + (float)Math.abs(var1 - var4) * 1.5F;
   }

   /** 2 blocks of headroom + a solid floor (the jump-assist's predicates) */
   private static boolean walkable(World var0, int var1, int var2, int var3) {
      return !var0.isSolidAt(var1, var2, var3) && !var0.isSolidAt(var1, var2 + 1, var3) && var0.isSolidAt(var1, var2 - 1, var3);
   }

   private void heapGrow() {
      int var1 = this.heap.length - 1;
      if (this.heapSize >= var1) {
         int[] var2 = new int[var1 * 2 + 1];
         float[] var3 = new float[var1 * 2 + 1];
         System.arraycopy(this.heap, 0, var2, 0, var1);
         System.arraycopy(this.heapF, 0, var3, 0, var1);
         this.heap = var2;
         this.heapF = var3;
      }
   }

   private void push(int var1, float var2) {
      this.heapGrow();
      int var3 = this.heapSize++;
      this.heap[var3] = var1;
      this.heapF[var3] = var2;

      while (var3 > 0) {
         int var4 = var3 - 1 >> 1;
         if (this.heapF[var4] <= var2) {
            break;
         }

         this.heap[var3] = this.heap[var4];
         this.heapF[var3] = this.heapF[var4];
         this.heap[var4] = var1;
         this.heapF[var4] = var2;
         var3 = var4;
      }
   }

   private int pop() {
      int var1 = this.heap[0];
      this.heapSize--;
      if (this.heapSize > 0) {
         int var2 = this.heap[this.heapSize];
         float var3 = this.heapF[this.heapSize];
         this.heap[0] = var2;
         this.heapF[0] = var3;
         int var4 = 0;

         while (true) {
            int var5 = 1 + (var4 << 1);
            int var6 = var5 + 1;
            int var7 = var4;
            float var8 = var3;
            if (var5 < this.heapSize && this.heapF[var5] < var8) {
               var7 = var5;
               var8 = this.heapF[var5];
            }

            if (var6 < this.heapSize && this.heapF[var6] < var8) {
               var7 = var6;
               var8 = this.heapF[var6];
            }

            if (var7 == var4) {
               break;
            }

            this.heap[var4] = this.heap[var7];
            this.heapF[var4] = this.heapF[var7];
            this.heap[var7] = var2;
            this.heapF[var7] = var3;
            var4 = var7;
         }
      }

      return var1;
   }

   /**
    * Plan a path from the mob's feet cell toward (tx,ty,tz), writing reusable
    * waypoints into the mob (every 3rd node + the terminal node). Expands
    * while under BOTH the node cap and the caller's nanoTime deadline; a
    * budget abort returns the best-effort partial leg when it made progress.
    * Never allocates after warmup; never blocks past the deadline.
    */
   public int tryPlan(World var1, Mob var2, double var3, double var5, double var7, long var9) {
      long var11 = System.nanoTime();
      this.plansTotal++;
      Arrays.fill(this.state, (byte)0);
      this.heapSize = 0;
      var2.pathEndX = var3;
      var2.pathEndZ = var7;
      int var13 = (int)Math.floor(var2.x);
      int var14 = (int)Math.floor(var2.y);
      int var15 = (int)Math.floor(var2.z);
      int var16 = Math.max(-RXZ, Math.min(RXZ, (int)Math.floor(var3) - var13));
      int var17 = Math.max(-RY, Math.min(RY, (int)Math.floor(var5) - var14));
      int var18 = Math.max(-RXZ, Math.min(RXZ, (int)Math.floor(var7) - var15));
      int varGoal = key(var16, var17, var18);
      int varStart = key(0, 0, 0);
      if (varGoal == varStart) {
         var2.pathLen = var2.pathIdx = 0;
         this.lastPlanNanos = System.nanoTime() - var11;
         return PATH_NONE;
      }

      this.g[varStart] = 0.0F;
      this.parent[varStart] = -1;
      this.state[varStart] = 1;
      float var19 = h(0, 0, 0, var16, var17, var18);
      float var20 = var19;
      int var21 = varStart;
      this.push(varStart, var19);
      int var22 = 0;
      boolean var23 = false;

      while (this.heapSize > 0) {
         if (var22 >= MAX_EXPAND || System.nanoTime() >= var9) {
            break;
         }

         int var24 = this.pop();
         if (this.state[var24] == 2) {
            continue;
         }

         this.state[var24] = 2;
         var22++;
         if (var24 == varGoal) {
            var23 = true;
            var21 = varGoal;
            break;
         }

         int var25 = relX(var24);
         int var26 = relY(var24);
         int var27 = relZ(var24);
         int var28 = var13 + var25;
         int var29 = var14 + var26;
         int var30 = var15 + var27;

         for (int var31 = -1; var31 <= 1; var31++) {
            for (int var32 = -1; var32 <= 1; var32++) {
               if (var31 == 0 && var32 == 0) {
                  continue;
               }

               for (int var33 = -1; var33 <= 1; var33++) {
                  int var34 = var25 + var31;
                  int var35 = var26 + var33;
                  int var36 = var27 + var32;
                  if (var34 < -RXZ || var34 > RXZ || var35 < -RY || var35 > RY || var36 < -RXZ || var36 > RXZ) {
                     continue;
                  }

                  int var37 = var28 + var31;
                  int var38 = var29 + var33;
                  int var39 = var30 + var32;
                  if (!walkable(var1, var37, var38, var39)) {
                     continue;
                  }

                  // no corner cutting: a diagonal needs BOTH orthogonal
                  // side steps open at the target level
                  if (var31 != 0 && var32 != 0
                     && (!walkable(var1, var37, var38, var30 + var32) || !walkable(var1, var28 + var31, var38, var39))) {
                     continue;
                  }

                  int var40 = key(var34, var35, var36);
                  if (this.state[var40] == 2) {
                     continue;
                  }

                  float var41 = (var31 != 0 && var32 != 0 ? 1.4142135F : 1.0F) + (float)Math.abs(var33) * 1.5F;
                  float var42 = this.g[var24] + var41;
                  if (this.state[var40] == 1 && !(var42 < this.g[var40])) {
                     continue;
                  }

                  this.g[var40] = var42;
                  this.parent[var40] = var24;
                  this.state[var40] = 1;
                  float var43 = h(var34, var35, var36, var16, var17, var18);
                  if (var43 < var20) {
                     var20 = var43;
                     var21 = var40;
                  }

                  this.push(var40, var42 + var43);
               }
            }
         }
      }

      this.lastExpansions = var22;
      this.lastPlanNanos = System.nanoTime() - var11;
      if (var23) {
         this.emit(var2, var13, var14, var15, var21);
         return PATH_FULL;
      } else if (var20 < var19 - 0.01F) {
         this.emit(var2, var13, var14, var15, var21);
         return PATH_PARTIAL;
      } else {
         var2.pathLen = var2.pathIdx = 0;
         return PATH_NONE;
      }
   }

   /** walk the parent chain back to the origin; emit every 3rd node + the terminal node */
   private void emit(Mob var1, int var2, int var3, int var4, int var5) {
      int var6 = 0;

      for (int var7 = var5; var7 != -1 && var6 < this.chain.length; var7 = this.parent[var7]) {
         this.chain[var6++] = var7;
      }

      var1.ensurePath(var6 / 3 + 2);
      int var8 = 0;

      for (int var9 = var6 - 4; var9 > 0; var9 -= 3) {
         var1.pathX[var8] = (float)(var2 + relX(this.chain[var9])) + 0.5F;
         var1.pathY[var8] = (float)(var3 + relY(this.chain[var9]));
         var1.pathZ[var8] = (float)(var4 + relZ(this.chain[var9])) + 0.5F;
         var8++;
      }

      var1.pathX[var8] = (float)(var2 + relX(var5)) + 0.5F;
      var1.pathY[var8] = (float)(var3 + relY(var5));
      var1.pathZ[var8] = (float)(var4 + relZ(var5)) + 0.5F;
      var8++;
      var1.pathLen = var8;
      var1.pathIdx = 0;
   }

   /** quick synthetic-world bench (debug probes only; never the live tick) */
   public static void main(String[] var0) throws Exception {
      bf.game.BlockRegistry.load();
      bf.world.World var1 = new bf.world.World(1337L);
      bf.world.Chunk var2 = new bf.world.Chunk(0, 0);

      for (int var3 = 0; var3 < 16; var3++) {
         for (int var4 = 0; var4 < 16; var4++) {
            var2.setBlockRaw(var3, 0, var4, 3);
            for (int var5 = 1; var5 <= 40; var5++) {
               var2.setBlockRaw(var3, var5, var4, 0);
            }
         }
      }

      // a full-height wall across z=8 with a single 2-wide gap at x=2..3:
      // the direct line is blocked, plans must detour through the gap
      for (int varWallX = 0; varWallX < 16; varWallX++) {
         if (varWallX != 2 && varWallX != 3) {
            var2.setBlockRaw(varWallX, 1, 8, 3);
            var2.setBlockRaw(varWallX, 2, 8, 3);
         }
      }

      var2.stage = bf.world.Chunk.Stage.TERRAIN;
      var1.map.put(bf.world.Chunk.key(0, 0), var2);
      PathFinder var6 = new PathFinder();
      Rng var7 = new Rng(1L);
      long var8 = 0L;

      for (int var9 = 0; var9 < 200; var9++) {
         Mob var10 = new Mob(Mob.Kind.HUSK, 8.5, 1.02, 14.5, var7);
         long var11 = System.nanoTime() + 2_500_000L;
         int var12 = var6.tryPlan(var1, var10, 6.5, 1.02, 2.5, var11);
         var8 += var6.lastPlanNanos;
         if (var9 < 3 || var9 == 199) {
            System.out
               .println("[pathbench] plan=" + var12 + " len=" + var10.pathLen + " expand=" + var6.lastExpansions + " " + var6.lastPlanNanos / 1000.0 + "us");
         }
      }

      System.out.println("[pathbench] 200 detour plans avg " + var8 / 200L / 1000.0 + "us, plansTotal=" + var6.plansTotal);
   }
}
