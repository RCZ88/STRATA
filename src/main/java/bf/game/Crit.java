package bf.game;

import java.util.random.RandomGenerator;

public final class Crit {
   public static final float BASE_RATE = 0.05F;
   public static final float BASE_CRIT_DMG = 0.5F;
   public static final float WEAKPOINT_BONUS = 0.35F;
   public static final float OVERCRIT_COEFF = 1.75F;
   public static final float LEGACY_CRIT_FLOOR = 0.75F;

   public static float critRate(ItemRegistry.Weapon var0, ItemStack var1) {
      float var2 = var0 != null ? var0.critRate : 0.05F;
      if (var1 != null) {
         var2 += Enhancement.substatValue(var1, Enhancement.Stat.CRIT_RATE);
      }

      return var2;
   }

   public static float critDmg(ItemRegistry.Weapon var0, ItemStack var1) {
      float var2 = var0 != null ? var0.critDmg : 0.5F;
      if (var1 != null) {
         var2 += Enhancement.substatValue(var1, Enhancement.Stat.CRIT_DMG);
      }

      return var2;
   }

   public static Crit.Result roll(float var0, float var1, float var2, RandomGenerator var3) {
      if (!(var0 <= 0.0F) && var3 != null) {
         boolean var4 = false;
         boolean var5 = false;
         if (var0 > 1.0F) {
            var5 = true;
            var4 = var3.nextDouble() < (double)(var0 - 1.0F);
         } else {
            var5 = var3.nextDouble() < (double)var0;
         }

         if (!var5) {
            return new Crit.Result(Crit.Tier.NONE, 1.0F, var0, var1);
         } else if (var4) {
            return new Crit.Result(Crit.Tier.OVERCRIT, 1.0F + 1.75F * var1, var0, var1);
         } else {
            float var6 = Math.max(var1, var2);
            return new Crit.Result(Crit.Tier.CRIT, 1.0F + var6, var0, var1);
         }
      } else {
         return new Crit.Result(Crit.Tier.NONE, 1.0F, var0, var1);
      }
   }

   public static double damage(double var0, double var2, Crit.Result var4, double var5, double var7, double var9) {
      double var11 = 100.0 / (100.0 + var5 * (1.0 - clamp(var7, 0.0, 0.75)));
      return var0 * var2 * (double)var4.multiplier * var11 * (1.0 + var9);
   }

   public static double clamp(double var0, double var2, double var4) {
      return Math.max(var2, Math.min(var4, var0));
   }

   private Crit() {
   }

   public static final class Result {
      public final Crit.Tier tier;
      public final float multiplier;
      public final float rate;
      public final float critDmg;

      public Result(Crit.Tier var1, float var2, float var3, float var4) {
         this.tier = var1;
         this.multiplier = var2;
         this.rate = var3;
         this.critDmg = var4;
      }

      public boolean crit() {
         return this.tier != Crit.Tier.NONE;
      }

      public boolean over() {
         return this.tier == Crit.Tier.OVERCRIT;
      }
   }

   public static enum Tier {
      NONE,
      CRIT,
      OVERCRIT;
   }
}
