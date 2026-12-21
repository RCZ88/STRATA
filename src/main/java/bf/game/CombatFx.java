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
 * R2-a/T1 (A3 camera, engine round 2): the TRAUMA/SHAKE/KICK/LAND/ROLL
 * channels MOVED to bf.gfx.CameraFeedback - ONE accumulator, ONE owner of
 * the channel math. What REMAINS here are the channels no camera math
 * owns: the damage vignette (damage/damageAngle/recoilPitch), stun/blind
 * + the stun sway, and the aberration pulse. addTrauma/addTraumaAt are
 * retained as FORWARDING seams so every existing call site keeps
 * compiling and keeps ONE semantic owner: they delegate to the bound
 * CameraFeedback (Main binds it at boot via bindCamera(state.camera);
 * headless tests bind a scratch instance). The old kickFov/onLand entry
 * points are GONE (not shimmed): their four production call sites now
 * fire the named camera events at the same places - the event names are
 * the contract, a raw float adder is not.
 *
 *   TRAUMA:  forwarded (CameraFeedback owns decay 1.55/s, amp trauma^2).
 *   NOISE:   CameraFeedback (21 Hz xorshift, sample-and-hold).
 *   SHAKE:   CameraFeedback out[O_SHAKE_X/Y] (metres, positional).
 *   KICK:    CameraFeedback out[O_KICK] + out[O_FOV].
 *   LAND:    CameraFeedback land spring (k=190, d=19) in out[O_SHAKE_Y].
 *   ACCESS:  FeelSettings scales every channel (incl. the six clamps +
 *            masterIntensity); the flash clamp caps ONLY roll+flash
 *            (photosensitivity), never the translational shake.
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
   /** R2 observability mirror: the LAST trauma value forwarded into the
    * camera (written by addTrauma; never accumulated or decayed here).
    * The live value is GameState.camera.trauma(). */
   public float trauma;
   private double damageHitAt = -10.0;
   private double stunHitAt = -10.0;
   private double blindAt = -10.0;
   private DoubleSupplier clock = () -> GLFW.glfwGetTime();
   /** R2-a: the single camera channel owner this class forwards into. */
   private bf.gfx.CameraFeedback camera;

   /** R2-a: Main binds the GameState.camera instance ONCE at boot. */
   public void bindCamera(bf.gfx.CameraFeedback var0) {
      this.camera = var0;
   }

   /** R2-a: the bound camera channel owner (Renderer reads it to consume
    * out[9]; null when no camera is bound, e.g. a bare headless CombatFx). */
   public bf.gfx.CameraFeedback camera() {
      return this.camera;
   }

   /** R2-a: the forwarding seam - GameState.fx stays the trauma authority
    * (every caller keeps hitting fx.addTrauma); the ACCUMULATION lives in
    * the bound CameraFeedback. Master-intensity scaling is applied by the
    * camera (its own tunable), never twice. */
   public void addTrauma(float var1) {
      if (this.camera != null) {
         this.camera.addTrauma(var1);
         this.trauma = this.camera.trauma();
         // R23 W6 (A6 feel probe, BUILD ONLY): camera site - the single
         // trauma authority's add (pre-integrate).
         if (bf.debug.FeelProbe.ENABLED) {
            bf.debug.FeelProbe.noteCamera(System.nanoTime(), var1,
               this.trauma, this.camera.fovKick());
         }
      }
   }

   /** R18 W4: distance-attenuated trauma (boss slams etc.): full inside
    * 4 m, falling linearly to 0.15x at 32 m. Never throws on bad input.
    * (R2/T1: forwards - the camera owns the accumulation.) */
   public void addTraumaAt(double x, double y, double z, double px, double py, double pz, float strength) {
      double dx = x - px, dy = y - py, dz = z - pz;
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      float falloff = d <= 4.0 ? 1.0F : Math.max(0.15F, 1.0F - (float)((d - 4.0) / 28.0) * 0.85F);
      this.addTrauma(strength * falloff);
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

      // R2/T1: the camera hurt impulse now fires ONCE at the central
      // post-success player-damage hook (MobManager.playerHit) - this
      // vignette/lane keeps ONLY the directional-vignette fields. The old
      // in-place addTrauma(0.32) double-counted the same hit once the hook
      // landed, so it moved out with the ownership.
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

      // R2/T1: the trauma channel, the 21 Hz noise and the shake/roll/kick/
      // land springs are OWNED and advanced by CameraFeedback.integrate on
      // the render clock (Renderer calls it once per frame). Nothing here
      // decays or scales them - one owner, one decay.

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

   /** R2/T1: dead with the noise channel - CameraFeedback owns the noise. */

   public float aberrPulse() {
      double var1 = this.clock.getAsDouble() - this.damageHitAt;
      return !(var1 < 0.0) && !(var1 > 0.12) ? this.damage * (1.0F - (float)(var1 / 0.12)) : 0.0F;
   }

   public double blindAge() {
      return this.clock.getAsDouble() - this.blindAt;
   }
}
