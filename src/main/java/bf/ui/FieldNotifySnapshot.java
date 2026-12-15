package bf.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * v5.7 (spec 6.2): UE5 "UMG ViewModel FieldNotify" pattern - a 64-bit
 * dirtyMask per snapshot; widgets skip text formatting and FBO invalidation
 * unless their subscribed bit is dirty.
 *
 * Bits 0..31 are canonically assigned to the Layer-0 HUD vitals (spec 6.1);
 * bits 32..63 are free for machine GUI binds (fluid levels, cycle progress,
 * thermal state...). Registration is a map touch (setup-time only); the
 * per-frame paths are pure bit math - zero allocation.
 */
public final class FieldNotifySnapshot {
   // ---- canonical Layer-0 HUD bits --------------------------------------
   public static final int F_HP = 0;
   public static final int F_STAMINA = 1;
   public static final int F_O2 = 2;
   public static final int F_WATER_DRAG = 3;
   public static final int F_STATUSES = 4;
   public static final int F_WEATHER = 5;
   public static final int F_DAY_TICK = 6;
   public static final int F_NIGHT_DEBT = 7;
   public static final int F_ARMOR = 8;
   public static final int F_POISE = 9;
   public static final int F_HOTBAR = 10;
   public static final int F_CROSSHAIR = 11;
   public static final int F_WORLD_PROMPT = 12;
   public static final int F_ENEMY_PLATES = 13;
   public static final int F_F3_DEBUG = 14;
   // ---- machine GUI bits -------------------------------------------------
   public static final int F_M_POWER = 32;
   public static final int F_M_STATUS = 33;
   public static final int F_M_RECIPE = 34;
   public static final int F_M_PROGRESS = 35;
   public static final int F_M_FLUID = 36;
   public static final int F_M_THERMAL = 37;
   public static final int F_M_PORTS = 38;
   public static final int F_M_NAME = 39;
   public static final int F_M_OVERCLOCK = 40;
   public static final int F_M_DEBT = 41;

   private long dirtyMask;
   private long frameStamp;
   private final Map<Integer, Long> widgetSubscriptions = new HashMap<>();

   /** sim/GUI thread: mark a field bit dirty this frame. */
   public void mark(int var1) {
      this.dirtyMask |= 1L << var1;
   }

   /** true iff any of the given bits changed since the widget last asked. */
   public boolean isDirty(long var1) {
      return (this.dirtyMask & var1) != 0L;
   }

   public boolean isDirty(int var1) {
      return (this.dirtyMask & 1L << var1) != 0L;
   }

   /** widgets register once (setup); returns the subscription handle. */
   public long subscribe(int... var1) {
      long var2 = 0L;

      for (int var4 : var1) {
         var2 |= 1L << var4;
      }

      this.widgetSubscriptions.put(this.widgetSubscriptions.size(), var2);
      return var2;
   }

   /** end of frame: widgets that re-rendered clear their bits. */
   public void clearFor(long var1) {
      this.dirtyMask &= ~var1;
   }

   /** advance the frame stamp; returns the stamp widgets compare against. */
   public long nextFrame() {
      return ++this.frameStamp;
   }

   public long frameStamp() {
      return this.frameStamp;
   }

   public long dirtyMask() {
      return this.dirtyMask;
   }

   /** test hook: reset everything. */
   public void resetForTest() {
      this.dirtyMask = 0L;
      this.frameStamp = 0L;
      this.widgetSubscriptions.clear();
   }
}
