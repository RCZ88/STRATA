package bf.world;

import bf.game.Blocks;

/**
 * v5.9.1 PHASE 1 - the canonical per-position MACHINE BLOCK ENTITY.
 *
 * machines.json's law: "Mk.I-IV tiers, facing and power states live in
 * BlockEntity + ShapeMesher - never in duplicate block IDs." This is that
 * BlockEntity. The 16 canon machines (blocks 193-208) and every legacy
 * machine upgraded onto a canon ID carry one of these; the hot per-tick
 * recipe loop still runs on the allocation-free ElectricalSystem.MachineState
 * buffers - this class is the cold path (tiers, ports, hardware, overload,
 * temperature) consulted by the UI, the upgrader and ProcessRunner.
 */
public final class MachineEntity {
   public static final byte PORT_CLOSED = 0;
   public static final byte PORT_ITEM_IN = 1;
   public static final byte PORT_ITEM_OUT = 2;
   public static final byte PORT_POWER = 3;
   public static final int HW_SLOTS = 3;

   public final long pos;
   public final int x;
   public final int y;
   public final int z;
   /** Canon machine BLOCK id (193-208, or the legacy block until upgraded). */
   public int blockId;
   /** machines.json def key. */
   public final String key;
   /** Mk I..IV. Mk IV is post-1.0 - the lathe refuses to forge it in 1.0. */
   public byte tier = 1;
   public boolean powerOn;
   /** 25..200 percent. Scales recipe progress; >100 heats the furnace faster.
    * (int, not byte: 200 overflows a signed byte.) */
   public int overclockPct = 100;
   /** Six faces (D,U,N,S,W,E in BlockFace order): PORT_* mode each. */
   public final byte[] portModes = new byte[6];
   /** Hardware module slots (rig cell, breaker module, throughput governor...). */
   public final String[] hwSlots = new String[HW_SLOTS];
   /** Arc overload shutdown ticks remaining (60-tick canon shutdown). */
   public short overloadTicks;
   /** Blast furnace operating temperature, 20..1400 C. */
   public double tempC = 20.0;
   /** Overheat shutdown ticks remaining (furnace >1400 C). */
   public int overheatTicks;

   public MachineEntity(int var1, int var2, int var3, int var4, String var5) {
      this.x = var1;
      this.y = var2;
      this.z = var3;
      this.pos = ElectricalSystem.key(var1, var2, var3);
      this.blockId = var4;
      this.key = var5;
      this.portModes[0] = PORT_ITEM_IN;
      this.portModes[1] = PORT_ITEM_OUT;
   }

   public static int clampOverclock(int var0) {
      return Math.max(25, Math.min(200, var0));
   }

   public void setOverclock(int var1) {
      this.overclockPct = clampOverclock(var1);
   }

   public boolean overclockValid() {
      return this.overclockPct >= 25 && this.overclockPct <= 200;
   }

   public int tierMul() {
      return switch (this.tier) {
         case 2 -> 2;
         case 3 -> 3;
         case 4 -> 4;
         default -> 1;
      };
   }

   /** Progress rate multiplier: overclock x tier (0 when shut down). */
   public float rateMul() {
      if (this.overloadTicks > 0 || this.overheatTicks > 0 || !this.powerOn) {
         return 0.0F;
      } else {
         return (float)this.overclockPct / 100.0F * (float)this.tierMul();
      }
   }

   public void tickCold() {
      if (this.overloadTicks > 0) {
         this.overloadTicks--;
      }

      if (this.overheatTicks > 0) {
         this.overheatTicks--;
         this.tempC = Math.max(20.0, this.tempC - 6.0);
      }
   }

   public boolean isCanon() {
      return this.blockId >= bf.game.Blocks.MACH_ROTARY_DRILL && this.blockId <= bf.game.Blocks.MACH_RESEARCH_TERMINAL;
   }

   public String telemetryLine() {
      return this.key.toUpperCase()
         + " MK"
         + this.tier
         + (this.powerOn ? " ON" : " OFF")
         + " OC"
         + this.overclockPct
         + "% T"
         + (int)this.tempC
         + "C"
         + (this.overloadTicks > 0 ? " ARC-SHUTDOWN" : "")
         + (this.overheatTicks > 0 ? " OVERHEAT" : "");
   }
}
