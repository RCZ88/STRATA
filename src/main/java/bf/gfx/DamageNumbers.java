package bf.gfx;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public final class DamageNumbers {
   private final List<DamageNumbers.Num> live = new ArrayList<>();
   private double clock = 0.0;

   public void update(float var1) {
      this.clock += (double)var1;
      double var2 = 1.6;
      this.live.removeIf(var3 -> this.clock - var3.lastHit > var2);
   }

   public void add(double var1, double var3, double var5, float var7, boolean var8) {
      for (DamageNumbers.Num var10 : this.live) {
         if (Math.abs(var10.x - var1) < 2.0 && Math.abs(var10.y - var3) < 3.0 && Math.abs(var10.z - var5) < 2.0) {
            var10.amount += var7;
            var10.hits++;
            var10.crit |= var8;
            var10.lastHit = this.clock;
            return;
         }
      }

      DamageNumbers.Num var11 = new DamageNumbers.Num();
      var11.x = var1;
      var11.y = var3;
      var11.z = var5;
      var11.amount = var7;
      var11.hits = 1;
      var11.crit = var8;
      var11.born = var11.lastHit = this.clock;
      this.live.add(var11);
   }

   public boolean isEmpty() {
      return this.live.isEmpty();
   }

   public void render(Ui2D var1, Matrix4f var2, int var3, int var4, float var5) {
      if (!this.live.isEmpty()) {
         Vector4f var6 = new Vector4f();

         for (DamageNumbers.Num var8 : this.live) {
            double var9 = this.clock - var8.lastHit;
            float var11 = (float)(1.0 - Math.max(0.0, var9 - 0.9) / 0.7);
            if (!(var11 <= 0.05F)) {
               var6.set((float)var8.x, (float)var8.y, (float)var8.z, 1.0F).mul(var2);
               if (!(var6.w <= 0.001F)) {
                  float var12 = (var6.x / var6.w * 0.5F + 0.5F) * (float)var3;
                  float var13 = (float)((this.clock - var8.born) * 26.0);
                  float var14 = (1.0F - (var6.y / var6.w * 0.5F + 0.5F)) * (float)var4 - var13;
                  if (!(var12 < -50.0F) && !(var12 > (float)(var3 + 50)) && !(var14 < -30.0F) && !(var14 > (float)(var4 + 30))) {
                     String var15 = formatAmount(var8.amount);
                     float var16 = var5 * (var8.crit ? 1.35F : 1.0F);
                     float var17 = (float)Math.max(0.0, 1.0 - (this.clock - var8.lastHit) / 0.18);
                     float var18 = var8.crit ? 1.0F : 1.0F;
                     float var19 = var8.crit ? 0.86F : 0.68F;
                     float var20 = var8.crit ? 0.55F : 0.19F;
                     var18 = Math.min(1.0F, var18 + var17 * 0.2F);
                     var19 = Math.min(1.0F, var19 + var17 * 0.3F);
                     var1.textC(var12, var14, var15, var18, var19, var20, var11, var16);
                     if (var8.hits > 1) {
                        var1.textC(var12, var14 + 12.0F * var16, "x" + var8.hits, 0.85F, 0.85F, 0.9F, var11 * 0.8F, var16 * 0.8F);
                     }
                  }
               }
            }
         }
      }
   }

   private static String formatAmount(float var0) {
      if (var0 >= 100.0F) {
         return String.valueOf((int)var0);
      } else {
         return var0 == (float)((int)var0) ? String.valueOf((int)var0) : String.format("%.1f", var0);
      }
   }

   private static final class Num {
      double x;
      double y;
      double z;
      float amount;
      int hits;
      boolean crit;
      double born;
      double lastHit;
   }
}
