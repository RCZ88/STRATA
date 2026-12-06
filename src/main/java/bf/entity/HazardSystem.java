package bf.entity;

import bf.game.Blocks;
import bf.world.Chunk;
import bf.world.World;

/**
 * v5.9.1 PHASE 3 - ENVIRONMENTAL HAZARDS + TETHER STAKES.
 *
 * Canon hazards:
 *  - S4 thin air (Y 150..190): oxygen drain 0.5..2.0 / s scaling with altitude,
 *    resisted by thin_air armor.
 *  - Undertow (submerged in flowing water): breath drain 2.0 / s.
 *  - Pressure (below Y 40 in S3) and furnace heat (S2 near heat sources)
 *    accumulate against pressure/thermal armor.
 *  - GLOOMED is stripped after standing in light >= 12 for 2.0 s (40 ticks).
 *
 * TETHER STAKES (block 224): a placed stake projects a light-14, 8 m aura that
 * refills heal charges, strips Gloomed and holds the dark at bay. Canon caps:
 * max 6 stakes placed, each stake burns for 45 s, then needs a 90 s grace
 * period before it can be relit.
 */
public final class HazardSystem {
   public static final int THIN_AIR_MIN_Y = 150;
   public static final int THIN_AIR_MAX_Y = 190;
   public static final float THIN_AIR_DRAIN_MIN = 0.5F;
   public static final float THIN_AIR_DRAIN_MAX = 2.0F;
   public static final float UNDERTOW_DRAIN_PER_S = 2.0F;
   public static final int PRESSURE_MAX_Y = 40;
   public static final int GLOOM_STRIP_LIGHT = 12;
   public static final int GLOOM_STRIP_TICKS = 40;
   public static final int TETHER_STAKE_BLOCK = 224;
   public static final float TETHER_AURA_M = 8.0F;
   public static final int TETHER_MAX_PLACED = 6;
   public static final int TETHER_ACTIVE_TICKS = 900;
   public static final int TETHER_GRACE_TICKS = 1800;

   /** Thin-air oxygen drain per second at a given Y (0 outside the band). */
   public static float thinAirDrainPerS(int var0) {
      if (var0 < THIN_AIR_MIN_Y) {
         return 0.0F;
      } else {
         float var1 = Math.min(1.0F, (float)(var0 - THIN_AIR_MIN_Y) / (float)(THIN_AIR_MAX_Y - THIN_AIR_MIN_Y));
         return THIN_AIR_DRAIN_MIN + (THIN_AIR_DRAIN_MAX - THIN_AIR_DRAIN_MIN) * var1;
      }
   }

   /** Undertow breath drain per second when submerged in moving water. */
   public static float undertowDrainPerS(World var0, Player var1) {
      if (!var1.headUnder()) {
         return 0.0F;
      } else {
         int var2 = (int)Math.floor(var1.x);
         int var3 = (int)Math.floor(var1.y + 1.5);
         int var4 = (int)Math.floor(var1.z);
         Chunk chk = var0.chunkAt(var2, var4);
         return chk != null && chk.getFlow(var2 - chk.cx * 16, var3, var4 - chk.cz * 16) > 0 ? UNDERTOW_DRAIN_PER_S : 0.0F;
      }
   }

   /** One hazard tick for the player: air drains, gloom strips. Static,
    * allocation-free on the steady path. */
   public static void tick(World var0, Player var1, bf.item.Equipment var2) {
      // thin air (S4 altitudes)
      float var3 = thinAirDrainPerS((int)Math.floor(var1.y));
      if (var3 > 0.0F) {
         float var4 = var2 != null ? var2.hazardResist("thin_air") : 0.0F;
         if (var2 == null || !var2.setImmunity("thin_air")) {
            var1.air = Math.max(0, (int)((float)var1.air - var3 / 20.0F * (1.0F - var4)));
         }
      }

      // undertow
      float var5 = undertowDrainPerS(var0, var1);
      if (var5 > 0.0F) {
         float var6 = var2 != null ? var2.hazardResist("pressure") : 0.0F;
         var1.air = Math.max(0, (int)((float)var1.air - var5 / 20.0F * (1.0F - var6)));
      }

      // Gloomed strip: 2.0 s in light >= 12
      if (var1.dimmedTicks > 0 || var1.gloomStrippedCheck()) {
         int var7 = Math.max(var0.getSky((int)Math.floor(var1.x), (int)Math.floor(var1.y + 1.0), (int)Math.floor(var1.z)), var0.getBlk((int)Math.floor(var1.x), (int)Math.floor(var1.y + 1.0), (int)Math.floor(var1.z)));
         if (var7 >= GLOOM_STRIP_LIGHT) {
            var1.gloomLightTicks++;
            if (var1.gloomLightTicks >= GLOOM_STRIP_TICKS) {
               var1.dimmedTicks = 0;
               var1.gloomLightTicks = 0;
            }
         } else {
            var1.gloomLightTicks = 0;
         }
      }
   }

   // ------------------------------------------------------------------
   // TETHER STAKES
   // ------------------------------------------------------------------
   private final java.util.ArrayList<long[]> stakes = new java.util.ArrayList<>();

   /** Registers a newly placed stake (called from the place path). Returns
    * false when the 6-stake cap is hit. */
   public boolean stakePlaced(World var0, int var1, int var2, int var3) {
      pruneStakes(var0);
      if (this.countPlaced(var0) >= TETHER_MAX_PLACED) {
         return false;
      } else {
         this.stakes.add(new long[]{var1, var2, var3, 0L});
         return true;
      }
   }

   private void pruneStakes(World var0) {
      this.stakes.removeIf(var1 -> var0.getBlock((int)var1[0], (int)var1[1], (int)var1[2]) != TETHER_STAKE_BLOCK);
   }

   /** How many stakes are currently standing in the world. */
   public int countPlaced(World var0) {
      pruneStakes(var0);
      return this.stakes.size();
   }

   /** True while the stake is inside its 45 s active window (relights after
    * the 90 s grace). */
   public boolean stakeActive(World var0, int var1, int var2, int var3) {
      if (var0.getBlock(var1, var2, var3) != TETHER_STAKE_BLOCK) {
         return false;
      } else {
         for (long[] var7 : this.stakes) {
            if ((int)var7[0] == var1 && (int)var7[1] == var2 && (int)var7[2] == var3) {
               long var8 = var7[3] % (long)(TETHER_ACTIVE_TICKS + TETHER_GRACE_TICKS);
               return var8 < (long)TETHER_ACTIVE_TICKS;
            }
         }

         return true;
      }
   }

   /** Advances stake timers; refills heal charges and holds a safe-zone aura
    * (8 m) around every ACTIVE stake. Returns true when the player is inside
    * any aura this tick. */
   public boolean tickStakes(World var0, Player var1) {
      boolean var2 = false;

      for (long[] var6 : this.stakes) {
         var6[3]++;
         int var7 = (int)var6[0];
         int var8 = (int)var6[1];
         int var9 = (int)var6[2];
         if (this.stakeActive(var0, var7, var8, var9)) {
            double var10 = (double)var1.x - (double)var7;
            double var12 = (double)var1.y - (double)var8;
            double var14 = (double)var1.z - (double)var9;
            if (var10 * var10 + var12 * var12 + var14 * var14 <= (double)(TETHER_AURA_M * TETHER_AURA_M)) {
               var2 = true;
               var1.healCharges = Math.min(3, var1.healCharges + 1);
               var1.gloomLightTicks = Math.max(var1.gloomLightTicks, GLOOM_STRIP_TICKS);
            }
         }
      }

      return var2;
   }

   public HazardSystem() {
   }
}
