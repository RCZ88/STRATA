package bf.game;

import java.util.function.DoubleSupplier;
import org.lwjgl.glfw.GLFW;

public final class CombatFx {
   public float damage;
   public float damageAngle;
   public float stun;
   public float blind;
   public float gloom;
   public float recoilPitch;
   public float swayYaw;
   public float swayPitch;
   public float trauma;
   public float shakeYaw;
   public float shakePitch;
   private double damageHitAt = -10.0;
   private double stunHitAt = -10.0;
   private double blindAt = -10.0;
   private DoubleSupplier clock = () -> GLFW.glfwGetTime();

   public void addTrauma(float var1) {
      this.trauma = Math.min(1.0F, this.trauma + var1);
   }

   public void setClock(DoubleSupplier var1) {
      this.clock = var1;
   }

   public void onDamaged(double var1, double var3, double var5, double var7) {
      float var9 = Math.min(0.9F, this.damage + 0.42F);
      this.damage = var9;
      this.damageAngle = (float)Math.atan2(var1 - var5, -(var3 - var7));
      this.recoilPitch = this.recoilPitch + 0.035F + 0.02F * this.damage;
      if (this.recoilPitch > 0.09F) {
         this.recoilPitch = 0.09F;
      }

      this.damageHitAt = this.clock.getAsDouble();
   }

   public void applyStun(float var1) {
      this.stun = Math.min(1.0F, this.stun + var1);
      this.stunHitAt = this.clock.getAsDouble();
   }

   public void applyBlind(float var1) {
      this.blind = Math.min(1.0F, this.blind + var1);
      this.blindAt = this.clock.getAsDouble();
   }

   public void update(float var1) {
      float var2 = (float)Math.exp((double)(-var1 / 0.45F));
      this.damage *= var2;
      this.stun = this.stun * (float)Math.exp((double)(-var1 / 1.1F));
      this.blind = this.blind * (float)Math.exp((double)(-var1 / 0.8F));
      this.recoilPitch = this.recoilPitch + (0.0F - this.recoilPitch) * Math.min(1.0F, var1 * 9.0F);
      double var3 = this.clock.getAsDouble();
      float var5 = this.stun * (float)Math.exp(-Math.max(0.0, var3 - this.stunHitAt) * 2.2);
      this.swayYaw = (float)Math.sin(var3 * 14.0) * 0.012F * var5;
      this.swayPitch = (float)Math.cos(var3 * 11.0) * 0.01F * var5;
      this.trauma = Math.max(0.0F, this.trauma - var1 * 1.35F);
      float var6 = this.trauma * this.trauma;
      float var7 = (float)var3;
      this.shakeYaw = (float)(Math.sin((double)var7 * 31.7) * 0.6 + Math.sin((double)var7 * 57.3 + 1.7) * 0.4) * 0.028F * var6;
      this.shakePitch = (float)(Math.sin((double)var7 * 43.1 + 0.9) * 0.55 + Math.sin((double)var7 * 71.9 + 2.6) * 0.45) * 0.024F * var6;
      if (this.trauma < 0.003F) {
         this.trauma = 0.0F;
      }

      if (this.damage < 0.003F) {
         this.damage = 0.0F;
      }

      if (this.stun < 0.003F) {
         this.stun = 0.0F;
      }

      if (this.blind < 0.003F) {
         this.blind = 0.0F;
      }
   }

   public float aberrPulse() {
      double var1 = this.clock.getAsDouble() - this.damageHitAt;
      return !(var1 < 0.0) && !(var1 > 0.12) ? this.damage * (1.0F - (float)(var1 / 0.12)) : 0.0F;
   }

   public double blindAge() {
      return this.clock.getAsDouble() - this.blindAt;
   }
}
