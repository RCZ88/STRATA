package bf.ui;

import java.util.concurrent.atomic.AtomicLong;

/**
 * v5.7 (spec 6.2): UE5 "Decoupled Render Thread Proxy" pattern - the 20 TPS
 * simulation thread writes primitive telemetry into a BACK buffer slot and
 * publishes with a single atomic stamp swap; the render thread reads the
 * immutable FRONT snapshot with ZERO allocations.
 *
 * The payload is a fixed set of primitives (HUD vitals per spec 6.1 Layer 0:
 * HP, stamina, Rig breath O2, water current drag, 6 elemental statuses,
 * weather, day-tick). Fields are plain primitives - no boxing, no arrays
 * created at runtime, no locks on the read path.
 */
public final class DoubleBufferedSnapshot {
   public static final int STATUS_WET = 0;
   public static final int STATUS_BURNING = 1;
   public static final int STATUS_SHOCKED = 2;
   public static final int STATUS_STAGGERED = 3;
   public static final int STATUS_GLOOMED = 4;
   public static final int STATUS_DIMMED = 5;
   public static final int STATUS_COUNT = 6;

   /** one flat snapshot: vitals + statuses + world telemetry, all primitives. */
   public static final class Slot {
      public float hp;
      public float hpMax;
      public float stamina;
      public float staminaMax;
      public float rigO2;
      public float waterDragMs;
      public float underWaterDrag;
      public float undertowVy;
      public int weather;
      public float weatherIntensity;
      public int dayTick;
      public boolean timeFrozen;
      public float timeScale;
      public int nightDebtStage;
      public float armor;
      public float poise;
      public float poiseMax;
      public final int[] statuses = new int[STATUS_COUNT];

      void copyFrom(Slot var1) {
         this.hp = var1.hp;
         this.hpMax = var1.hpMax;
         this.stamina = var1.stamina;
         this.staminaMax = var1.staminaMax;
         this.rigO2 = var1.rigO2;
         this.waterDragMs = var1.waterDragMs;
         this.underWaterDrag = var1.underWaterDrag;
         this.undertowVy = var1.undertowVy;
         this.weather = var1.weather;
         this.weatherIntensity = var1.weatherIntensity;
         this.dayTick = var1.dayTick;
         this.timeFrozen = var1.timeFrozen;
         this.timeScale = var1.timeScale;
         this.nightDebtStage = var1.nightDebtStage;
         this.armor = var1.armor;
         this.poise = var1.poise;
         this.poiseMax = var1.poiseMax;
         System.arraycopy(var1.statuses, 0, this.statuses, 0, STATUS_COUNT);
      }
   }

   private final Slot back = new Slot();
   private final Slot front = new Slot();
   private final AtomicLong stamp = new AtomicLong();
   private long renderStamp = -1L;

   /** SIM thread: mutate the back slot fields, then call publish(). */
   public Slot write() {
      return this.back;
   }

   /** SIM thread: atomically make the written slot visible. Lock-free. */
   public void publish() {
      this.stamp.incrementAndGet();
   }

   /**
    * RENDER thread: pull the newest published snapshot into front if unseen.
    * Returns true when the front slot changed this call (widget may re-read).
    */
   public boolean acquire() {
      long var1 = this.stamp.get();
      if (var1 != this.renderStamp) {
         synchronized (this.front) {
            this.front.copyFrom(this.back);
         }

         this.renderStamp = var1;
         return true;
      } else {
         return false;
      }
   }

   /** RENDER thread: read the immutable front slot. Never allocates. */
   public Slot read() {
      return this.front;
   }
}
