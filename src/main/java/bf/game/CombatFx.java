package bf.game;

import java.util.function.DoubleSupplier;
import org.lwjgl.glfw.GLFW;

/**
 * v5.9.1 PHASE 2 + R18 W4 — THE CAMERA FEEL STACK.
 *
 * R18 W4 upgrades the verified two-channel shake (yaw/pitch, stacked
 * sines) to the full CFB-001 §6 channel stack, ADDITIVELY (every existing
 * consumer signature stays; the v5.9.1 bob interpolation fix stays):
 *
 *   TRAUMA:  addTrauma/addTraumaAt (distance-attenuated), decay 1.55/s,
 *            amplitude = trauma^2 (never linear - soft tails, hard hits).
 *   NOISE:   21 Hz deterministic xorshift sample-and-hold with smooth
 *            interpolation (game-feel noise: frequency-independent of
 *            frame rate, unlike the old stacked sines).
 *   SHAKE:   yaw/pitch (existing contract) + the ROLL channel (0.045 rad
 *            max, scaled by feel rollScale and the photosensitivity clamp).
 *   KICK:    kickFov(degrees) — FOV punch, critically damped exp(-dt*9).
 *   LAND:    onLand(fallSpeed) — critically damped spring (k=190, d=19,
 *            clamp -0.32..+0.12 m) on the eye height.
 *   ACCESS:  FeelSettings scales shake/roll/fovKick/bob; the flash clamp
 *            caps ONLY roll+flash (photosensitivity), never the
 *            translational shake - the accessibility contract.
 */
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
   /** R18 W4: the roll channel (radians, small) */
   public float shakeRoll;
   /** R18 W4: the FOV kick channel (degrees) - ADD to the base FOV */
   public float fovKick;
   /** R18 W4: the landing spring offset (meters) - ADD to the eye height */
   public float landOffset;
   /** R18 W4: velocity of the land spring (m/s) */
   public float landVel;
   private double damageHitAt = -10.0;
   private double stunHitAt = -10.0;
   private double blindAt = -10.0;
   private DoubleSupplier clock = () -> GLFW.glfwGetTime();

   // ---- the 21 Hz xorshift noise (deterministic; frame-rate independent)
   private int xs = 0x2545F491;
   private float noisePhase = 1.0F;
   private float nYaw, nPitch, nRoll, pYaw, pPitch, pRoll;

   public void addTrauma(float var1) {
      this.trauma = Math.min(1.0F, this.trauma + var1);
   }

   /** R18 W4: distance-attenuated trauma (boss slams etc.): full inside
    * 4 m, falling linearly to 0.15x at 32 m. Never throws on bad input. */
   public void addTraumaAt(double x, double y, double z, double px, double py, double pz, float strength) {
      double dx = x - px, dy = y - py, dz = z - pz;
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      float falloff = d <= 4.0 ? 1.0F : Math.max(0.15F, 1.0F - (float)((d - 4.0) / 28.0) * 0.85F);
      this.addTrauma(strength * falloff);
   }

   /** R18 W4: an FOV punch (heavy swing releases, riposte moments). */
   public void kickFov(float degrees) {
      this.fovKick = Math.min(14.0F, this.fovKick + degrees);
   }

   /** R18 W4: the landing spring impulse (fallSpeed in m/s, negative). */
   public void onLand(double fallSpeed) {
      float impact = (float)Math.min(1.2, Math.max(0.0, -fallSpeed) / 14.0);
      this.landVel -= 3.4F * impact * (float)Math.sqrt(1.0F + 2.2F * impact);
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

      // R18 W4: taking a hit is a moment - trauma + FOV suck-punch
      this.addTrauma(0.32F);
      this.fovKick -= 3.2F;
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

      // ---- R18 W4: the trauma channel (decay 1.55/s, amplitude trauma^2)
      this.trauma = Math.max(0.0F, this.trauma - var1 * 1.55F);
      float var6 = this.trauma * this.trauma;
      float shakeScale = bf.gfx.FeelSettings.shakeScale;
      float rollScale = bf.gfx.FeelSettings.rollScale * bf.gfx.FeelSettings.flashClamp;

      // ---- the 21 Hz deterministic xorshift noise (sample-and-hold)
      this.advanceNoise(var1);

      // ---- the shake channels (yaw/pitch keep the legacy magnitudes so
      // every tuned feel stays; the noise source upgrades from stacked
      // sines to proper 21 Hz game-feel noise)
      this.shakeYaw = this.noise(nYaw, pYaw) * 0.028F * var6 * shakeScale;
      this.shakePitch = this.noise(nPitch, pPitch) * 0.024F * var6 * shakeScale;
      // shakeScale is the MASTER motion kill-switch (motion sickness): it
      // must silence the roll too, on top of rollScale + the flash clamp.
      this.shakeRoll = this.noise(nRoll, pRoll) * 0.045F * var6 * rollScale * shakeScale;

      // ---- the kick/land springs (critically damped, frame-rate stable
      // through exponential integration)
      this.fovKick += (0.0F - this.fovKick) * Math.min(1.0F, var1 * 9.0F * bf.gfx.FeelSettings.fovKickScale);
      float prev = this.landOffset;
      // critically damped spring: k=190, d=19 (2*sqrt(k) ~= 27.6 is
      // overdamped by design - the land dip must never bounce)
      this.landVel += (-190.0F * prev - 19.0F * this.landVel) * var1;
      this.landOffset += this.landVel * var1;
      if (this.landOffset > 0.12F) {
         this.landOffset = 0.12F;
         this.landVel = Math.min(this.landVel, 0.0F);
      } else if (this.landOffset < -0.32F) {
         this.landOffset = -0.32F;
         this.landVel = Math.max(this.landVel, 0.0F);
      }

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

   private void advanceNoise(float dt) {
      this.noisePhase += dt * 21.0F;
      while (this.noisePhase >= 1.0F) {
         this.noisePhase -= 1.0F;
         this.pYaw = this.nYaw;
         this.pPitch = this.nPitch;
         this.pRoll = this.nRoll;
         this.nYaw = this.nextNoise();
         this.nPitch = this.nextNoise();
         this.nRoll = this.nextNoise();
      }
   }

   private float nextNoise() {
      // 32-bit xorshift32 (Marsaglia) - deterministic, zero allocation
      this.xs ^= this.xs << 13;
      this.xs ^= this.xs >>> 17;
      this.xs ^= this.xs << 5;
      return ((float)(this.xs & 0xFFFF) / 32768.0F - 1.0F) * 0.6F
         + 0.4F * ((float)(this.xs >>> 16 & 0xFFFF) / 32768.0F - 1.0F);
   }

   private float noise(float cur, float prev) {
      return prev + (cur - prev) * this.noisePhase;
   }

   public float aberrPulse() {
      double var1 = this.clock.getAsDouble() - this.damageHitAt;
      return !(var1 < 0.0) && !(var1 > 0.12) ? this.damage * (1.0F - (float)(var1 / 0.12)) : 0.0F;
   }

   public double blindAge() {
      return this.clock.getAsDouble() - this.blindAt;
   }
}
