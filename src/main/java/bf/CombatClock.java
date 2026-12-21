package bf;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * v5.7 (spec 4.3): fractional-tick CombatClock. Integrated VERBATIM from the
 * STRATA v8.0 Part 2 reference implementation, then wired into the 20 TPS
 * simulation so frame inputs are timestamped against the tick alpha.
 *
 * Windows: 150 ms parry, 150 ms input buffer, 80 ms coyote, 400 ms dodge with
 * 100-300 ms i-frames. Hitstop freezes resolution without stalling the queue
 * trim.
 */
public final class CombatClock {
   public static final double TICK_MS = 50.0; // 20 TPS canonical
   public static final double PARRY_WINDOW_MS = 150.0;
   public static final double INPUT_BUFFER_MS = 150.0;
   public static final double COYOTE_MS = 80.0;
   public static final double DODGE_DURATION_MS = 400.0;
   public static final double DODGE_IFRAME_START_MS = 100.0;
   public static final double DODGE_IFRAME_END_MS = 300.0;
   // R2/T3 (A4, ruling R2-d): the Q-hold ROLL - its OWN 500 ms executor with
   // the ms-exact [120,360) i-frame window (distinct from the dash's
   // 400 ms / [100,300) canon above).
   public static final double ROLL_DURATION_MS = 500.0;
   public static final double ROLL_IFRAME_START_MS = 120.0;
   public static final double ROLL_IFRAME_END_MS = 360.0;

   // v5.9.1 PHASE 2: tick-domain converters - the live 20 TPS loops read the
   // canon millisecond windows through THESE so the sim and the spec can never
   // drift apart.
   public static int ticksOf(double var0) {
      return Math.max(1, (int)Math.round(var0 / TICK_MS));
   }

   public static int parryTicks() {
      return ticksOf(PARRY_WINDOW_MS);
   }

   public static int dodgeTicks() {
      return ticksOf(DODGE_DURATION_MS);
   }

   /** R2/T3: the roll's own 500 ms window in ticks (10 at 20 TPS). */
   public static int rollTicks() {
      return ticksOf(ROLL_DURATION_MS);
   }

   public static int dodgeIframeTicks() {
      return ticksOf(DODGE_IFRAME_END_MS - DODGE_IFRAME_START_MS);
   }

   public static int bufferTicks() {
      return ticksOf(INPUT_BUFFER_MS);
   }

   public static int coyoteTicks() {
      return ticksOf(COYOTE_MS);
   }

   public enum Action {
      LIGHT_ATTACK,
      HEAVY_ATTACK,
      PARRY,
      DODGE,
      HEAL,
      PLANT_TETHER
   }

   public static final class TimestampedInput {
      public final Action action;
      public final double eventTimeMs;
      public boolean consumed;

      public TimestampedInput(Action var1, double var2) {
         this.action = var1;
         this.eventTimeMs = var2;
      }
   }

   private long currentTick = 0L;
   private double hitstopRemainingMs = 0.0;
   private final ArrayDeque<TimestampedInput> inputQueue = new ArrayDeque<>(16);
   /** R2/T3 (G-A4.3): the monotonic BUFFER CONSUMPTION COUNTER - every
    * consumeBuffered() hit increments it so the battery can prove a
    * buffered input actually fed an action (counter > 0). */
   private long consumedCount = 0L;

   public void recordInput(Action var1, double var2) {
      double var3 = Math.max(0.0, Math.min(0.999999, var2));
      this.inputQueue.addLast(new TimestampedInput(var1, (this.currentTick + var3) * TICK_MS));
   }

   public void stepTick() {
      if (this.hitstopRemainingMs > 0.0) {
         this.hitstopRemainingMs = Math.max(0.0, this.hitstopRemainingMs - TICK_MS);
      }

      this.currentTick++;
      double var1 = this.currentTick * TICK_MS - INPUT_BUFFER_MS;

      while (!this.inputQueue.isEmpty() && this.inputQueue.peekFirst().eventTimeMs < var1) {
         this.inputQueue.removeFirst();
      }
   }

   public void triggerHitstop(double var1) {
      this.hitstopRemainingMs = Math.max(this.hitstopRemainingMs, var1);
      // R23 W6 (A6 feel probe, BUILD ONLY): hitstop arm site.
      if (bf.debug.FeelProbe.ENABLED) {
         bf.debug.FeelProbe.noteHitstop(System.nanoTime(), (float) var1);
      }
   }

   public boolean isInHitstop() {
      return this.hitstopRemainingMs > 0.0;
   }

   public static boolean isParryActiveAt(double var0, double var2) {
      double var4 = var2 - var0;
      return var4 >= 0.0 && var4 <= PARRY_WINDOW_MS;
   }

   public static boolean isDodgeInvulnerableAt(double var0, double var2) {
      double var4 = var2 - var0;
      return var4 >= DODGE_IFRAME_START_MS && var4 < DODGE_IFRAME_END_MS;
   }

   /** R2/T3: the roll's ms-exact i-frame gate (the [120,360) window). */
   public static boolean isRollInvulnerableAt(double var0, double var2) {
      double var4 = var2 - var0;
      return var4 >= ROLL_IFRAME_START_MS && var4 < ROLL_IFRAME_END_MS;
   }

   public static boolean isCoyoteEligible(double var0, double var2) {
      double var4 = var2 - var0;
      return var4 >= 0.0 && var4 <= COYOTE_MS;
   }

   public TimestampedInput consumeBuffered(Action var1, double var2) {
      Iterator<TimestampedInput> var3 = this.inputQueue.iterator();

      while (var3.hasNext()) {
         TimestampedInput var4 = var3.next();
         if (!var4.consumed && var4.action == var1) {
            double var5 = var2 - var4.eventTimeMs;
            if (var5 >= 0.0 && var5 <= INPUT_BUFFER_MS) {
               var4.consumed = true;
               this.consumedCount++;
               return var4;
            }
         }
      }

      return null;
   }

   /** R2/T3 (G-A4.3): how many buffered inputs have fed actions. */
   public long consumedCount() {
      return this.consumedCount;
   }

   public double tickEndMs() {
      return this.currentTick * TICK_MS;
   }

   public long currentTick() {
      return this.currentTick;
   }

   public int queuedInputs() {
      return this.inputQueue.size();
   }

   /** test hook: full reset. */
   public void resetForTest() {
      this.currentTick = 0L;
      this.hitstopRemainingMs = 0.0;
      this.consumedCount = 0L;
      this.inputQueue.clear();
   }
}
