package bf.ui;

/**
 * v5.7 (spec 6.2): UE5 "Enhanced Input Triggers" pattern - deterministically
 * separates [E] Open Machine (TAP) from [Hold E] Configure Ports (0.35 s
 * HOLD) and exposes holdProgressRatio [0..1] for radial rings, all without
 * allocating.
 *
 * Tracks up to 16 semantic action slots. Press/release/evaluate are pure
 * state transitions on a fixed int/float array pair.
 */
public final class InputTriggerEvaluator {
   public static final int ACT_INTERACT = 0;
   public static final int ACT_RADIAL_WEAPONS = 1;
   public static final int ACT_RADIAL_CAPACITOR = 2;
   public static final int ACT_QUICK_STACK = 3;
   public static final int ACT_VISOR = 4;
   public static final int ACT_SLOT_COUNT = 16;
   public static final float HOLD_THRESHOLD_MS = 350.0F;

   public enum Trigger {
      NONE,
      TAP,
      HOLD_FIRED,
      HOLD_PROGRESS
   }

   private final boolean[] down = new boolean[ACT_SLOT_COUNT];
   private final long[] pressMs = new long[ACT_SLOT_COUNT];
   private final boolean[] holdFired = new boolean[ACT_SLOT_COUNT];
   /** reusable out-param: holdProgressRatio for the last evaluate() call. */
   private final float[] holdRatioOut = new float[ACT_SLOT_COUNT];

   public void onPress(int var1, long var2) {
      if (var1 >= 0 && var1 < ACT_SLOT_COUNT) {
         this.down[var1] = true;
         this.pressMs[var1] = var2;
         this.holdFired[var1] = false;
      }
   }

   public void onRelease(int var1, long var2) {
      if (var1 >= 0 && var1 < ACT_SLOT_COUNT) {
         if (this.down[var1]) {
            this.down[var1] = false;
            if (!this.holdFired[var1] && (float)(var2 - this.pressMs[var1]) < HOLD_THRESHOLD_MS) {
               this.tapQueued = true;
               this.tapAction = var1;
            }
         }
      }
   }

   private boolean tapQueued;
   private int tapAction;

   /**
    * per-frame evaluation. Returns TAP (a queued tap fired), HOLD_FIRED (the
    * threshold just crossed), HOLD_PROGRESS (still held), or NONE. After the
    * call, holdRatio(action) carries the [0..1] progress for radial rings.
    */
   public Trigger evaluate(int var1, long var2) {
      if (var1 < 0 || var1 >= ACT_SLOT_COUNT) {
         return Trigger.NONE;
      } else if (this.tapQueued && this.tapAction == var1) {
         this.tapQueued = false;
         this.holdRatioOut[var1] = 0.0F;
         return Trigger.TAP;
      } else if (!this.down[var1]) {
         this.holdRatioOut[var1] = 0.0F;
         return Trigger.NONE;
      } else {
         float var4 = Math.max(0.0F, Math.min(1.0F, (float)(var2 - this.pressMs[var1]) / HOLD_THRESHOLD_MS));
         this.holdRatioOut[var1] = var4;
         if (var4 >= 1.0F) {
            if (!this.holdFired[var1]) {
               this.holdFired[var1] = true;
               return Trigger.HOLD_FIRED;
            } else {
               return Trigger.HOLD_PROGRESS;
            }
         } else {
            return Trigger.HOLD_PROGRESS;
         }
      }
   }

   /** hold progress ratio [0..1] for an action (valid after evaluate). */
   public float holdRatio(int var1) {
      return var1 >= 0 && var1 < ACT_SLOT_COUNT ? this.holdRatioOut[var1] : 0.0F;
   }

   public boolean isDown(int var1) {
      return var1 >= 0 && var1 < ACT_SLOT_COUNT && this.down[var1];
   }

   public void clearForTest() {
      for (int var1 = 0; var1 < ACT_SLOT_COUNT; var1++) {
         this.down[var1] = false;
         this.holdFired[var1] = false;
         this.holdRatioOut[var1] = 0.0F;
      }

      this.tapQueued = false;
      this.tapAction = -1;
   }
}
