package bf.world;

import java.util.Random;

/**
 * v5.6.2: gameplay weather. Three states (CLEAR / RAIN / STORM) with a seeded
 * auto-cycle, an intensity ramp for fade-in/out, thunder scheduling for storms
 * and small query helpers the renderer/audio/HUD consume. The world SIMULATION
 * stays 100% deterministic: weather only modulates PRESENTATION (sky tint, fog,
 * rain streaks, ambience) - it never mutates blocks, light or physics.
 *
 * Lifecycle: Main's 20 TPS loop calls tick() once per simulation tick. Manual
 * overrides from the /weather command pin the state for N minutes (or forever);
 * /weather cycle on re-enables the auto cycle.
 */
public final class WeatherSystem {
   public static final int CLEAR = 0;
   public static final int RAIN = 1;
   public static final int STORM = 2;
   public static final String[] NAMES = new String[]{"clear", "rain", "storm"};
   /** ticks (20/s). auto durations: clear 12-30 min, rain 4-10 min, storm 2-6 min */
   private static final int[][] AUTO_DURATION_TICKS = new int[][]{{14400, 36000}, {4800, 12000}, {2400, 7200}};

   public int weather = CLEAR;
   /** 0..1 fade toward the current state's target; read by renderer + audio */
   public float intensity;
   public int ticksInState;
   /** -1 = roll an auto duration; >= 0 = manual pin remaining ticks */
   public int ticksLeft = -1;
   public boolean autoCycle = true;
   /** lightning countdown in ticks; >0 means screen flash active (read by renderer) */
   public int flashTicks;
   private int nextThunderIn;
   /** set for exactly one tick when thunder should play; Main drains it */
   private String thunderEvent;
   /** set for exactly one tick when the state changes; Main drains it for the toast */
   private String announceEvent;
   private final Random rng;
   private final World world;

   public WeatherSystem(World var1) {
      this.world = var1;
      this.rng = new Random(var1.seed ^ 0x77656174686572L);
      this.nextThunderIn = 200 + this.rng.nextInt(600);
   }

   public void tick() {
      this.ticksInState++;
      float var1 = this.weather == CLEAR ? 0.0F : 1.0F;
      // ~4 s to traverse 63% of the ramp at 20 TPS
      this.intensity += (var1 - this.intensity) * 0.012F;
      if (this.intensity < 0.001F && var1 == 0.0F) {
         this.intensity = 0.0F;
      }

      if (this.ticksLeft < 0 && this.autoCycle) {
         int[] var2 = AUTO_DURATION_TICKS[this.weather];
         this.ticksLeft = var2[0] + this.rng.nextInt(Math.max(1, var2[1] - var2[0]));
      }

      if (this.ticksLeft > 0) {
         this.ticksLeft--;
         if (this.ticksLeft == 0 && this.autoCycle) {
            this.transitionAuto();
         }
      }

      if (this.weather == STORM && this.intensity > 0.45F) {
         if (this.nextThunderIn-- <= 0) {
            this.flashTicks = 5;
            this.thunderEvent = this.rng.nextInt(3) == 0 ? "thunder_close" : "thunder_far";
            this.nextThunderIn = 160 + this.rng.nextInt(640);
         }
      } else {
         this.nextThunderIn = Math.max(this.nextThunderIn, 120);
      }

      if (this.flashTicks > 0) {
         this.flashTicks--;
      }
   }

   private void transitionAuto() {
      // never ping-pong straight back: clear -> (rain|storm), rain -> (clear|storm), storm -> (rain|clear)
      int var1 = switch (this.weather) {
         case CLEAR -> this.rng.nextInt(4) == 0 ? STORM : RAIN;
         case RAIN -> this.rng.nextInt(3) == 0 ? CLEAR : STORM;
         default -> this.rng.nextInt(3) == 0 ? STORM : this.rng.nextBoolean() ? CLEAR : RAIN;
      };
      this.apply(var1, -1, true);
   }

   public void apply(int var1, int var2, boolean var3) {
      if (var1 != this.weather) {
         this.announceEvent = var1 == STORM ? "storm" : (var1 == RAIN ? "rain" : "clear");
      }

      this.weather = Math.max(CLEAR, Math.min(STORM, var1));
      this.ticksInState = 0;
      this.ticksLeft = var2;
      this.autoCycle = var3;
      if (this.weather != STORM) {
         this.flashTicks = 0;
      }

      this.nextThunderIn = 100 + this.rng.nextInt(400);
   }

   /** /weather next - force the auto cycle to roll a different state now */
   public void skip() {
      int var1;
      do {
         var1 = this.rng.nextInt(3);
      } while (var1 == this.weather);

      this.apply(var1, -1, this.autoCycle);
   }

   /** 0..~0.55 screen-darkening factor the renderer applies to sun/sky/bounce */
   public float darken() {
      float var1 = this.weather == RAIN ? 0.30F : (this.weather == STORM ? 0.52F : 0.0F);
      return var1 * this.intensity;
   }

   /** extra fog multiplier factor (rain +, storm ++) */
   public float fogBoost() {
      float var1 = this.weather == RAIN ? 0.8F : (this.weather == STORM ? 2.2F : 0.0F);
      return var1 * this.intensity;
   }

   /** 0..1 lightning flash strength for the current frame */
   public float flash() {
      return this.flashTicks > 0 ? (float)this.flashTicks / 5.0F : 0.0F;
   }

   /** rain streak alpha 0..1 (0 when clear) */
   public float rainAmount() {
      return this.weather == CLEAR ? 0.0F : this.intensity;
   }

   public String name() {
      return NAMES[this.weather];
   }

   /** minutes until the current pinned/auto state ends (-1 = held forever) */
   public double minutesLeft() {
      return this.ticksLeft < 0 ? -1.0 : (double)this.ticksLeft / 1200.0;
   }

   /** consume a pending thunder sound id (null if none this tick) */
   public String consumeThunder() {
      String var1 = this.thunderEvent;
      this.thunderEvent = null;
      return var1;
   }

   /** consume a pending weather-change announcement (null if none) */
   public String consumeAnnouncement() {
      String var1 = this.announceEvent;
      this.announceEvent = null;
      return var1;
   }

   public void restore(String var1, float var2, boolean var3) {
      for (int var4 = 0; var4 < NAMES.length; var4++) {
         if (NAMES[var4].equals(var1)) {
            this.weather = var4;
            break;
         }
      }

      this.intensity = Math.max(0.0F, Math.min(1.0F, var2));
      this.autoCycle = var3;
      this.ticksInState = 0;
      this.ticksLeft = -1;
   }
}
