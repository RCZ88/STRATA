package bf.gfx;

/**
 * R15 (S5): the presentation clock. Main publishes the real frame dt and
 * the hitstop flag here each rendered frame; every presentation consumer
 * (mob pose advance, AnimRuntime cosmetic lanes, particle motion) reads
 * poseDt() so:
 *
 *  - clips run at the CORRECT rate at any frame rate (the old hard-coded
 *    1/60 dt made clips play 2.4x too fast at 144 fps and half speed at
 *    30 fps);
 *  - hitstop freezes PRESENTATION ONLY - the authoritative 20 TPS world
 *    simulation keeps running (directive S5; the old code skipped whole
 *    world ticks during hitstop, which corrupted sim timing).
 */
public final class PresentClock {
   private static volatile float frameDtSec = 0.016666668F;
   private static volatile boolean hitstop;

   private PresentClock() {
   }

   public static void publish(float var0, boolean var1) {
      frameDtSec = Math.max(0.0F, Math.min(0.1F, var0));
      hitstop = var1;
   }

   /** the dt presentation consumers should advance by: REAL frame time,
    * zero while hitstop freezes the world visually. */
   public static float poseDt() {
      return hitstop ? 0.0F : frameDtSec;
   }

   public static boolean hitstopActive() {
      return hitstop;
   }

   public static float frameDt() {
      return frameDtSec;
   }

   public static void resetForTest() {
      frameDtSec = 0.016666668F;
      hitstop = false;
   }
}
