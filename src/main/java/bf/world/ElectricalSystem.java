package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.world.save.SaveManager;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class ElectricalSystem {
   private final Map<String, ElectricalSystem.MachineDef> machineDefs = new HashMap<>();
   // R33B Ticket 3 (boxing purge): machineDef(int) probes from electrical
   // ticks boxed an Integer per lookup (audit: electrical ticks = a named
   // Long.valueOf/boxing site). Primitive map, int keys widen to long.
   private final bf.util.LongObjMap<ElectricalSystem.MachineDef> machineById = new bf.util.LongObjMap<>(64);
   private final Set<Integer> gridBlocks = new HashSet<>();
   private final Set<Integer> gridLampIds = new HashSet<>();
   private int turbineId = -1;
   private int pylonId = -1;
   public int campTransformerId = -1;
   public int campSentryTurretId = -1;
   public float campTransformerWatts = 150.0F;
   private final Set<Integer> sourceIds = new HashSet<>();
   public float wattsPerHead = 45.0F;
   public float lossPerHop = 0.03F;
   public int maxHops = 24;
   private final Set<String> o_alwaysDraw = Set.of("floodlight_tower", "arc_brazier", "oscilloscope_field_console", "mach_floodlight_pylon");
   private static final Set<String> ESSENTIAL = Set.of("floodlight_tower", "arc_brazier", "oscilloscope_field_console", "mach_floodlight_pylon");
   private ElectricalSystem.GridListener gridListener;
   int gridLampOn;
   int gridLampOff;
   public int lampSwapsThisTick;
   public final Map<Long, ElectricalSystem.MachineState> machineState = new HashMap<>();
   /** v5.9.1 PHASE 1: per-position canonical machine BlockEntities (tier/ports/
    * hw/overload/temp - the cold path; MachineState stays the 0-alloc hot path). */
   public final Map<Long, MachineEntity> machineEntities = new HashMap<>();
   /** v5.9.1 PHASE 1: grid power saturation = min(1, delivered/demand). */
   public float powerSat = 1.0F;
   public final Map<Long, int[]> knownCells = new HashMap<>();
   private final Set<Long> scannedChunks = new HashSet<>();
   private final World world;
   private final Set<Long> pendingSeeds = new HashSet<>();
   public float totalSupply;
   public float totalDemand;
   public float totalDelivered;
   public boolean brownout;
   private double lastBrownoutToast = -10.0;
   public static final float BREAKER_RATIO = 0.6F;
   public static final int BREAKER_TICKS = 40;
   public boolean breakerTripped;
   public int brownoutStreak;
   private float shedDemandBefore;
   public float surgeDemand;
   public int surgeTicks;
   public static final int SURGE_HOLD_TICKS = 60;
   private final Set<Long> solvedNetworks = new HashSet<>();
   private static final int[][] NEIGHBORS = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
   public static volatile boolean debugGrid;
   private float netRatio = 1.0F;

   public static long key(int var0, int var1, int var2) {
      return (long)(var0 & 67108863) << 38 ^ (long)(var2 & 67108863) << 12 ^ (long)(var1 & 4095);
   }

   public Map<String, ElectricalSystem.MachineDef> machineDefs() {
      return this.machineDefs;
   }

   public ElectricalSystem.MachineDef machineDef(int var1) {
      return this.machineById.get(var1);
   }

   public boolean isGridBlock(int var1) {
      return var1 > 0 && this.gridBlocks.contains(var1);
   }

   public boolean isGridLamp(int var1) {
      return var1 > 0 && this.gridLampIds.contains(var1);
   }

   public boolean isCellEnergized(int var1, int var2, int var3) {
      return this.powerAt(var1, var2, var3) > 0.01F;
   }

   public int turbineId() {
      return this.turbineId;
   }

   public int pylonId() {
      return this.pylonId;
   }

   public boolean isSource(int var1) {
      return var1 > 0 && this.sourceIds.contains(var1);
   }

   public void setGridListener(ElectricalSystem.GridListener var1) {
      this.gridListener = var1;
   }

   public void loadDefs() throws Exception {
      Path var2 = Path.of("machines.json");
      String var1;
      if (Files.exists(var2)) {
         var1 = Files.readString(var2);
      } else {
         try (InputStream var3 = ElectricalSystem.class.getResourceAsStream("/machines.json")) {
            if (var3 == null) {
               throw new IllegalStateException("machines.json not found");
            }

            var1 = new String(var3.readAllBytes(), StandardCharsets.UTF_8);
         }
      }

      JsonObject var16 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
      this.machineDefs.clear();
      this.machineById.clear();
      this.gridBlocks.clear();
      JsonObject var4 = var16.has("grid") ? var16.getAsJsonObject("grid") : new JsonObject();
      this.wattsPerHead = var4.has("wattsPerHead") ? var4.get("wattsPerHead").getAsFloat() : 45.0F;
      this.lossPerHop = var4.has("lossPerHop") ? var4.get("lossPerHop").getAsFloat() : 0.03F;
      this.maxHops = var4.has("maxHops") ? var4.get("maxHops").getAsInt() : 24;

      for (JsonElement var7 : var16.has("machines") ? var16.getAsJsonArray("machines") : new JsonArray()) {
         JsonObject var8 = var7.getAsJsonObject();
         String var9 = var8.get("key").getAsString();
         ElectricalSystem.MachineDef var10 = new ElectricalSystem.MachineDef(var9);
         if (var8.has("power")) {
            var10.watts = var8.get("power").getAsInt();
         }

         if (var8.has("visualScale")) {
            var10.visualScale = var8.get("visualScale").getAsFloat();
         }

         if (var8.has("hint")) {
            var10.hint = var8.get("hint").getAsString();
         }

         if (var8.has("recipes")) {
            for (JsonElement var12 : var8.getAsJsonArray("recipes")) {
               JsonObject var13 = var12.getAsJsonObject();
               var10.recipes
                  .add(
                     new ElectricalSystem.Recipe(
                        var13.get("in").getAsString(),
                        var13.has("count") ? var13.get("count").getAsInt() : 1,
                        var13.get("out").getAsString(),
                        var13.has("outCount") ? var13.get("outCount").getAsInt() : 1,
                        var13.has("ticks") ? var13.get("ticks").getAsInt() : 60
                     )
                  );
            }
         }

         this.machineDefs.put(var9, var10);
      }

      this.gridLampIds.clear();

      for (String var19 : this.machineDefs.keySet()) {
         ElectricalSystem.MachineDef var21 = this.machineDefs.get(var19);
         var21.blockId = BlockRegistry.get().id(var19);
         if (this.o_alwaysDraw.contains(var19)) {
            var21.alwaysDraw = true;
         }

         if (var21.blockId > 0) {
            this.machineById.put(var21.blockId, var21);
            this.gridBlocks.add(var21.blockId);
            int var23 = Blocks.light(var21.blockId);
            if (var23 >= 12 && var23 <= 15) {
               this.gridLampIds.add(var21.blockId);
            }
         }
      }

      this.turbineId = BlockRegistry.get().id("hydro_turbine");
      this.pylonId = BlockRegistry.get().id("relay_pylon");
      if (this.turbineId > 0) {
         this.gridBlocks.add(this.turbineId);
      }

      if (this.pylonId > 0) {
         this.gridBlocks.add(this.pylonId);
      }

      this.sourceIds.clear();
      if (this.turbineId > 0) {
         this.sourceIds.add(this.turbineId);
      }

      int var18 = BlockRegistry.get().id("waterwheel_gen");
      if (var18 > 0) {
         this.sourceIds.add(var18);
         this.gridBlocks.add(var18);
      }

      int var20 = BlockRegistry.get().id("waterwheel_generator");
      if (var20 > 0) {
         this.sourceIds.add(var20);
         this.gridBlocks.add(var20);
      }

      this.campTransformerId = BlockRegistry.get().id("camp_transformer_box");
      if (this.campTransformerId > 0) {
         this.sourceIds.add(this.campTransformerId);
         this.gridBlocks.add(this.campTransformerId);
      }

      // V5.9 CANON: the consolidated hydro source mach_waterwheel_gen (block 200)
      // replaces the three legacy hydro machines in the machine TABLE. The legacy
      // blocks (hydro_turbine 118 / waterwheel_gen 137 / waterwheel_generator 150)
      // stay conductive sources above so existing structures, macro prefabs and
      // saves keep their grids alive.
      int var22m = BlockRegistry.get().id("mach_waterwheel_gen");
      if (var22m > 0) {
         this.sourceIds.add(var22m);
         this.gridBlocks.add(var22m);
      }

      this.campSentryTurretId = BlockRegistry.get().id("camp_sentry_turret");

      for (String var26 : new String[]{"grid_lamp", "grid_lamp_off", "charter_lamp", "buried_conduit", "mag_rail_plate"}) {
         int var27 = BlockRegistry.get().id(var26);
         if (var27 > 0) {
            this.gridBlocks.add(var27);
            if (var26.equals("grid_lamp")) {
               this.gridLampIds.add(var27);
            }
         }
      }

      this.gridLampOn = BlockRegistry.get().id("grid_lamp");
      this.gridLampOff = BlockRegistry.get().id("grid_lamp_off");
   }

   public boolean lampPair(int var1, int var2) {
      return this.gridLampOn == var1 && this.gridLampOff == var2;
   }

   private void tickLampStates() {
      this.lampSwapsThisTick = 0;
      if (this.gridLampOn > 0 && this.gridLampOff > 0) {
         for (int[] var2 : this.knownCells.values()) {
            if (this.lampSwapsThisTick >= 4) {
               return;
            }

            int var3 = var2[0];
            int var4 = var2[1];
            int var5 = var2[2];
            int var6 = this.world.getBlock(var3, var4, var5);
            if (var6 == this.gridLampOn || var6 == this.gridLampOff) {
               float var7 = this.powerAt(var3, var4, var5);
               if (var6 == this.gridLampOn && var7 < 0.05F) {
                  this.world.setBlock(var3, var4, var5, this.gridLampOff, true);
                  this.lampSwapsThisTick++;
                  System.out.println("[grid] lamp at " + var3 + "," + var4 + "," + var5 + " went DARK (no power)");
               } else if (var6 == this.gridLampOff && var7 >= 0.05F) {
                  this.world.setBlock(var3, var4, var5, this.gridLampOn, true);
                  this.lampSwapsThisTick++;
                  System.out.println("[grid] lamp at " + var3 + "," + var4 + "," + var5 + " RELIT (grid power restored)");
               }
            }
         }
      }
   }

   public ElectricalSystem(World var1) {
      this.world = var1;
   }

   public List<int[]> visibleMachines(double var1, double var3, double var5) {
      ArrayList var7 = new ArrayList();
      this.visibleMachinesInto(var1, var3, var5, var7);
      return var7;
   }

   /** STRATA 1.0 perf: fill-into overload - reuses the provided list (cleared
    * first) so the per-frame/per-tick machine queries allocate nothing; the
    * cells are the live knownCells int[]s (read-only, exactly like before). */
   public void visibleMachinesInto(double var1, double var3, double var5, List<int[]> var7) {
      var7.clear();

      for (int[] var9 : this.knownCells.values()) {
         double var12 = (double)var9[0] + 0.5 - var1;
         double var10;
         if (var12 * var12 + (var10 = (double)var9[2] + 0.5 - var3) * var10 <= var5 * var5) {
            var7.add(var9);
         }
      }
   }

   public void rescanAll() {
      this.scannedChunks.clear();
      this.solvedNetworks.clear();
   }

   public int scannedChunkCount() {
      return this.scannedChunks.size();
   }

   public int pendingSeedCount() {
      return this.pendingSeeds.size();
   }

   public boolean isGridCellPublic(int var1, int var2, int var3) {
      return this.isGridCell(var1, var2, var3);
   }

   public static int[] unpackPublic(long var0) {
      return unpack(var0);
   }

   /** v5.6: a chunk going away must forget its scan state so its machines re-register on reload. */
   public void onChunkUnloaded(int var1, int var2) {
      this.scannedChunks.remove(Chunk.key(var1, var2));
   }

   /** v5.6 (/fix all): reseed every machine that ever had state so it re-registers in the grid. */
   public int revalidateAllMachineStates() {
      int var1 = 0;

      for (Long var3 : this.machineState.keySet()) {
         int[] var5 = unpack(var3);
         this.enqueueSeed(var5[0], var5[1], var5[2]);
         var1++;
      }

      return var1;
   }

   public void enqueueSeed(int var1, int var2, int var3) {
      if (this.machineState.size() + this.pendingSeeds.size() <= 4096) {
         this.pendingSeeds.add(key(var1, var2, var3));
      }
   }

   public void resetBreaker() {
      if (!this.breakerTripped) {
         this.brownoutStreak = 0;
      } else {
         this.breakerTripped = false;
         this.brownoutStreak = 0;

         for (int[] var2 : this.knownCells.values()) {
            this.enqueueSeed(var2[0], var2[1], var2[2]);
         }

         if (this.gridListener != null) {
            this.gridListener.onBreakerReset();
         }
      }
   }

   public float gridSupply() {
      return this.totalSupply;
   }

   public boolean requestSurge(float var1) {
      if (this.totalSupply < var1) {
         if (!this.breakerTripped) {
            this.tripBreaker();
         }

         return false;
      } else {
         this.surgeDemand = var1;
         this.surgeTicks = 60;
         return true;
      }
   }

   private void tripBreaker() {
      this.breakerTripped = true;
      this.shedDemandBefore = this.totalDemand;

      for (int[] var2 : this.knownCells.values()) {
         ElectricalSystem.MachineDef var3 = this.machineById.get(this.world.getBlock(var2[0], var2[1], var2[2]));
         if (var3 != null && !ESSENTIAL.contains(var3.key)) {
            this.zeroPowerAt(var2[0], var2[1], var2[2]);
         }
      }

      if (this.gridListener != null) {
         this.gridListener.onBreakerTripped(this.totalSupply, this.totalDemand);
      }
   }

   public boolean isEssential(ElectricalSystem.MachineDef var1) {
      return var1 != null && ESSENTIAL.contains(var1.key);
   }

   public void tick() {
      this.solvedNetworks.clear();
      int var3 = 0;

      for (Chunk var5 : this.world.map.values()) {
         if (var3 >= 4) {
            break;
         }

         long var1 = Chunk.key(var5.cx, var5.cz);
         if (!this.scannedChunks.contains(var1) && var5.stage != Chunk.Stage.EMPTY && var5.stage != Chunk.Stage.TERRAIN) {
            this.scannedChunks.add(var1);
            var3++;
            boolean var6 = false;

            for (int var7 = 0; var7 < 65536; var7++) {
               int var8 = var5.blocks[var7] & 255;
               if (this.gridBlocks.contains(var8)) {
                  int var9 = var7 & 15;
                  int var10 = var7 >> 4 & 15;
                  int var11 = var7 >> 8;
                  this.pendingSeeds.add(key(var5.cx * 16 + var9, var11, var5.cz * 16 + var10));
                  var6 = true;
               }
            }

            if (var6) {
               System.out.println("[grid] machines found in chunk " + var5.cx + "," + var5.cz);
            }
         }
      }

      if (!this.pendingSeeds.isEmpty()) {
         int var13 = 32;
         Iterator var15 = this.pendingSeeds.iterator();

         while (var15.hasNext() && var13-- > 0) {
            long var12 = (Long)var15.next();
            var15.remove();
            int[] var17 = unpack(var12);
            this.revalidateNetworkAt(var17[0], var17[1], var17[2]);
         }
      }

      Iterator var14 = this.knownCells.entrySet().iterator();

      while (var14.hasNext()) {
         int[] var16 = (int[])((Entry)var14.next()).getValue();
         if (!this.isGridCell(var16[0], var16[1], var16[2])) {
            var14.remove();
            this.zeroPowerAt(var16[0], var16[1], var16[2]);
         }
      }

      this.advanceMachines();
      this.tickLampStates();
      if (this.surgeTicks > 0 && --this.surgeTicks == 0) {
         this.surgeDemand = 0.0F;
      }

      this.computeTelemetry();
   }

   private void computeTelemetry() {
      this.totalSupply = 0.0F;
      this.totalDemand = this.surgeDemand;

      for (int[] var3 : this.knownCells.values()) {
         int var4 = this.world.getBlock(var3[0], var3[1], var3[2]);
         if (this.sourceIds.contains(var4)) {
            if (var4 == this.campTransformerId) {
               this.totalSupply = this.totalSupply + this.campTransformerWatts;
            } else {
               float var7 = (float)this.world.fluid.getHeadPressure(var3[0], var3[1] + 1, var3[2]);
               if (var7 > 0.0F) {
                  this.totalSupply = this.totalSupply + var7 * this.wattsPerHead;
               }
            }
         } else {
            ElectricalSystem.MachineDef var5 = this.machineById.get(var4);
            if (var5 != null && (!this.breakerTripped || ESSENTIAL.contains(var5.key))) {
               ElectricalSystem.MachineState var6 = this.machineState.get(key(var3[0], var3[1], var3[2]));
               if (var6 == null || var6.active == null && var6.inKey.isEmpty()) {
                  if (var5.alwaysDraw) {
                     this.totalDemand = this.totalDemand + (float)var5.watts;
                  }
               } else {
                  this.totalDemand = this.totalDemand + (float)var5.watts;
               }
            }
         }
      }

      this.brownout = this.totalSupply > 0.001F && this.totalDemand > 0.001F && this.totalSupply < this.totalDemand && !this.breakerTripped;
      this.totalDelivered = this.totalSupply > 0.001F && this.totalDemand > 0.001F ? Math.min(this.totalSupply, this.totalDemand) : 0.0F;
      float var1 = this.totalDemand > 0.001F ? this.totalSupply / this.totalDemand : 1.0F;
      // v5.9.1 PHASE 1: power saturation = min(1, delivered/demand) - the
      // per-network brownout figure machines and the HUD read.
      this.powerSat = this.totalDemand > 0.001F ? Math.min(1.0F, this.totalDelivered / this.totalDemand) : 1.0F;
      if (!this.breakerTripped && this.totalDemand > 0.001F && var1 < 0.6F) {
         if (++this.brownoutStreak >= 40) {
            this.tripBreaker();
         }
      } else {
         this.brownoutStreak = 0;
      }
   }

   private static int[] unpack(long var0) {
      // v5.6 FIX: sign-extend x/z so machines at NEGATIVE coordinates register in the grid.
      // The old `& 67108863` mask turned x=-7 into 67108857, so every machine placed at
      // negative x/z (half the world, including the starter worksite) never registered
      // (the machines=0 bug). Mirrors World.unpackX/unpackZ arithmetic-shift decoding.
      int var2 = (int)(var0 >> 38);
      int var3 = (int)(var0 << 26 >> 38);
      int var4 = (int)var0 & 4095;
      return new int[]{var2, var4, var3};
   }

   private void revalidateNetworkAt(int var1, int var2, int var3) {
      ArrayList<int[]> var4 = new ArrayList();
      HashSet var5 = new HashSet();
      ArrayDeque var6 = new ArrayDeque();
      if (this.isGridCell(var1, var2, var3)) {
         var6.add(new int[]{var1, var2, var3});
      } else {
         for (int[] var10 : NEIGHBORS) {
            if (this.isGridCell(var1 + var10[0], var2 + var10[1], var3 + var10[2])) {
               var6.add(new int[]{var1 + var10[0], var2 + var10[1], var3 + var10[2]});
            }
         }
      }

      if (var6.isEmpty()) {
         if (debugGrid) {
            System.out.println("[grid-dbg] seed " + var1 + "," + var2 + "," + var3 + " -> NOT a grid cell (block=" + this.world.getBlock(var1, var2, var3) + ")");
         }
         this.zeroPowerAt(var1, var2, var3);

         for (int[] var26 : NEIGHBORS) {
            int var27 = var1 + var26[0];
            int var28 = var2 + var26[1];
            int var29 = var3 + var26[2];
            if (this.isGridCell(var27, var28, var29)) {
               this.revalidateNetworkAt(var27, var28, var29);
            }
         }
      } else {
         while (!var6.isEmpty() && var4.size() < 512) {
            int[] var17 = (int[])var6.poll();
            long var20 = key(var17[0], var17[1], var17[2]);
            if (var5.add(var20)) {
               var4.add(var17);

               for (int[] var13 : NEIGHBORS) {
                  int var14 = var17[0] + var13[0];
                  int var15 = var17[1] + var13[1];
                  int var16 = var17[2] + var13[2];
                  if (this.isGridCell(var14, var15, var16) && !var5.contains(key(var14, var15, var16))) {
                     var6.add(new int[]{var14, var15, var16});
                  }
               }
            }
         }

         long var18 = 0L;

         for (int[] var25 : var4) {
            var18 ^= key(var25[0], var25[1], var25[2]) * -7046029254386353131L;
         }

         if (this.solvedNetworks.add(var18)) {
            if (debugGrid) {
               System.out.println("[grid-dbg] seed " + var1 + "," + var2 + "," + var3 + " -> network of " + var4.size() + " cell(s) -> solve");
            }
            this.solveNetwork(var4);
         } else if (debugGrid) {
            System.out.println("[grid-dbg] seed " + var1 + "," + var2 + "," + var3 + " -> already solved this tick (" + var4.size() + " cells)");
         }
      }
   }

   private boolean isGridCell(int var1, int var2, int var3) {
      int var4 = this.world.getBlock(var1, var2, var3);
      return var4 > 0 && this.gridBlocks.contains(var4);
   }

   private void solveNetwork(List<int[]> var1) {
      HashSet var2 = new HashSet(var1.size() * 2);

      for (int[] var4 : var1) {
         var2.add(key(var4[0], var4[1], var4[2]));
      }

      HashMap var18 = new HashMap();
      ArrayDeque var19 = new ArrayDeque();
      float var5 = 0.0F;

      for (int[] var7 : var1) {
         int var8 = this.world.getBlock(var7[0], var7[1], var7[2]);
         if (this.sourceIds.contains(var8)) {
            if (var8 == this.campTransformerId) {
               var5 += this.campTransformerWatts;
               var18.put(key(var7[0], var7[1], var7[2]), 0);
               var19.add(var7);
            } else {
               float var9 = (float)this.world.fluid.getHeadPressure(var7[0], var7[1] + 1, var7[2]);
               if (var9 > 0.0F) {
                  var5 += var9 * this.wattsPerHead;
                  var18.put(key(var7[0], var7[1], var7[2]), 0);
                  var19.add(var7);
               }
            }
         }
      }

      while (!var19.isEmpty()) {
         int[] var20 = (int[])var19.poll();
         int var22 = (Integer)var18.get(key(var20[0], var20[1], var20[2]));

         for (int[] var11 : NEIGHBORS) {
            int var12 = var20[0] + var11[0];
            int var13 = var20[1] + var11[1];
            int var14 = var20[2] + var11[2];
            long var15 = key(var12, var13, var14);
            if (!var18.containsKey(var15) && var2.contains(var15)) {
               var18.put(var15, var22 + 1);
               var19.add(new int[]{var12, var13, var14});
            }
         }
      }

      float var21 = 0.0F;
      HashMap var23 = new HashMap();

      for (int[] var28 : var1) {
         int var30 = this.world.getBlock(var28[0], var28[1], var28[2]);
         ElectricalSystem.MachineDef var32 = this.machineById.get(var30);
         if (var32 != null) {
            ElectricalSystem.MachineState var34 = this.machineState
               .computeIfAbsent(key(var28[0], var28[1], var28[2]), var0 -> new ElectricalSystem.MachineState());
            if (var34.active != null || !var34.inKey.isEmpty() || var32.alwaysDraw) {
               Integer var36 = (Integer)var18.get(key(var28[0], var28[1], var28[2]));
               float var38 = var36 != null ? (float)var32.watts * (float)Math.pow((double)(1.0F - this.lossPerHop), (double)var36.intValue()) : 0.0F;
               var23.put(key(var28[0], var28[1], var28[2]), var38);
               var21 += (float)var32.watts;
            }
         }
      }

      float var26 = var21 > 0.001F ? Math.min(1.0F, var5 / var21) : (var5 > 0.0F ? 1.0F : 0.0F);
      boolean var29 = var5 > 0.001F;
      this.brownout = var29 && var26 < 0.999F;

      for (int[] var33 : var1) {
         int var37 = var33[0];
         int var39 = var33[1];
         int var40 = var33[2];
         this.knownCells.put(key(var37, var39, var40), new int[]{var37, var39, var40, this.world.getBlock(var37, var39, var40)});
         int var16 = this.world.getBlock(var37, var39, var40);
         Integer var35;
         int var17 = this.sourceIds.contains(var16)
            ? (var29 ? 15 : 0)
            : (
               var16 == this.pylonId
                  ? (
                     (var35 = (Integer)var18.get(key(var37, var39, var40))) == null
                        ? 0
                        : (
                           var21 > 0.001F
                              ? Math.round(15.0F * Math.min(1.0F, var26))
                              : Math.round(15.0F * (float)Math.pow((double)(1.0F - this.lossPerHop), (double)var35.intValue()))
                        )
                  )
                  : ((Integer)var18.get(key(var37, var39, var40)) != null && var29 ? Math.max(1, Math.round(15.0F * Math.min(1.0F, var26))) : 0)
            );
         this.setCellPower(var37, var39, var40, var17);
      }

      this.totalSupply += var5;
      this.totalDemand += var21;
      this.netRatio = Math.min(this.netRatio, var26);
   }

   private void setCellPower(int var1, int var2, int var3, int var4) {
      Chunk var5 = this.world.chunkAt(var1, var3);
      if (var5 != null) {
         int var6 = var1 - var5.cx * 16;
         int var7 = var3 - var5.cz * 16;
         int var8 = var5.powerLevel(var6, var2, var7);
         if (var8 != var4) {
            var5.setPowerLevel(var6, var2, var7, var4);
            var5.markDirty();
            if (var8 == 0 != (var4 == 0) && this.isGridLamp(this.world.getBlock(var1, var2, var3))) {
               this.world.enqueueRelight(var1, var2, var3);
            }
         } else {
            var5.setPowerLevel(var6, var2, var7, var4);
         }
      }
   }

   private void zeroPowerAt(int var1, int var2, int var3) {
      this.setCellPower(var1, var2, var3, 0);
   }

   public float powerAt(int var1, int var2, int var3) {
      Chunk var4 = this.world.chunkAt(var1, var3);
      return var4 == null ? 0.0F : (float)var4.powerLevel(var1 - var4.cx * 16, var2, var3 - var4.cz * 16) / 15.0F;
   }

   private void advanceMachines() {
      Iterator var1 = this.machineState.entrySet().iterator();

      while (var1.hasNext()) {
         Entry var4 = (Entry)var1.next();
         ElectricalSystem.MachineState var5 = (ElectricalSystem.MachineState)var4.getValue();
         int[] var6 = unpack((Long)var4.getKey());
         int var7 = this.world.getBlock(var6[0], var6[1], var6[2]);
         ElectricalSystem.MachineDef var8 = this.machineById.get(var7);
         if (var8 == null) {
            var1.remove();
            this.setCellPower(var6[0], var6[1], var6[2], 0);
         } else {
            if (var5.active == null && !var5.inKey.isEmpty()) {
               for (ElectricalSystem.Recipe var10 : var8.recipes) {
                  if (var10.inKey.equals(var5.inKey) && var5.inCount >= var10.inCount) {
                     var5.active = var10;
                     var5.progress = 0;
                     break;
                  }
               }
            }

            Chunk var11 = this.world.chunkAt(var6[0], var6[2]);
            int var2;
            if (var5.active != null && (var2 = var11 != null ? var11.powerLevel(var6[0] - var11.cx * 16, var6[1], var6[2] - var11.cz * 16) : 0) > 0) {
               // v5.9.1 PHASE 1: the recipe step runs through ProcessRunner
               // (tier/overclock scaling, crusher 2x dust, furnace 20..1400 C
               // overheat, arc 60-tick overload) on the canonical BlockEntity.
               MachineEntity var12 = this.machineEntityAt(var6[0], var6[1], var6[2]);
               var12.blockId = var7;
               var12.powerOn = true;
               ProcessRunner.advance(var12, var5, var2);
            }
         }
      }
   }

   /** v5.9.1 PHASE 1: get-or-create the canonical machine BlockEntity at a
    * position (called from the cold paths: upgrader, UI, advanceMachines). */
   public MachineEntity machineEntityAt(int var1, int var2, int var3) {
      long var4 = key(var1, var2, var3);
      MachineEntity var6 = this.machineEntities.get(var4);
      if (var6 == null) {
         int var7 = this.world.getBlock(var1, var2, var3);
         ElectricalSystem.MachineDef var8 = this.machineById.get(var7);
         var6 = new MachineEntity(var1, var2, var3, var7, var8 != null ? var8.key : "machine");
         this.machineEntities.put(var4, var6);
      }

      return var6;
   }

   /** v5.9.1 PHASE 1 (cable law): buried_conduit (189) is chew-immune - mobs
    * can never sever the buried backbone. Surface grid cables and wire
    * conduits are severable. */
   public static boolean chewImmune(int var0) {
      return var0 == bf.game.Blocks.BURIED_CONDUIT;
   }

   public List<SaveManager.MachineRow> machineRows() {
      ArrayList var1 = new ArrayList(this.machineState.size());

      for (Entry var3 : this.machineState.entrySet()) {
         int[] var4 = unpack((Long)var3.getKey());
         ElectricalSystem.MachineState var5 = (ElectricalSystem.MachineState)var3.getValue();
         var1.add(new SaveManager.MachineRow(var4[0], var4[1], var4[2], var5.inKey, var5.inCount, var5.outKey, var5.outCount, var5.progress));
      }

      return var1;
   }

   public void restoreMachines(List<SaveManager.MachineRow> var1) {
      if (var1 != null) {
         for (SaveManager.MachineRow var3 : var1) {
            ElectricalSystem.MachineState var4 = this.machineState.computeIfAbsent(key(var3.x, var3.y, var3.z), var0 -> new ElectricalSystem.MachineState());
            var4.inKey = var3.inKey;
            var4.inCount = var3.inCount;
            var4.outKey = var3.outKey;
            var4.outCount = var3.outCount;
            if (var3.progress > 0 && !var4.inKey.isEmpty()) {
               var4.progress = var3.progress;
            }

            this.enqueueSeed(var3.x, var3.y, var3.z);
         }

         if (!var1.isEmpty()) {
            System.out.println("[grid] restored " + var1.size() + " machine buffer(s) from save");
         }
      }
   }

   public boolean tryInsert(int var1, int var2, int var3, int var4, int var5) {
      int var6 = this.world.getBlock(var1, var2, var3);
      ElectricalSystem.MachineDef var7 = this.machineById.get(var6);
      if (var7 != null && var4 > 0 && var5 > 0) {
         String var8 = ItemRegistry.get().key(var4);
         if (var8 != null && !var8.isEmpty()) {
            for (ElectricalSystem.Recipe var10 : var7.recipes) {
               if (var10.inKey.equals(var8)) {
                  ElectricalSystem.MachineState var11 = this.machineState.computeIfAbsent(key(var1, var2, var3), var0 -> new ElectricalSystem.MachineState());
                  if (!var11.inKey.isEmpty() && !var11.inKey.equals(var8)) {
                     return false;
                  }

                  var11.inKey = var8;
                  var11.inCount += var5;
                  this.enqueueSeed(var1, var2, var3);
                  return true;
               }
            }

            return false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public ItemStack tryExtract(int var1, int var2, int var3) {
      int var5 = this.world.getBlock(var1, var2, var3);
      ElectricalSystem.MachineDef var6 = this.machineById.get(var5);
      if (var6 == null) {
         return null;
      } else {
         ElectricalSystem.MachineState var7 = this.machineState.get(key(var1, var2, var3));
         if (var7 != null && !var7.outKey.isEmpty() && var7.outCount > 0) {
            String var8 = var7.outKey;
            int var9 = Math.min(var7.outCount, ItemRegistry.maxStack(ItemRegistry.get().resolve(var8)));
            var7.outCount -= var9;
            if (var7.outCount <= 0) {
               var7.outKey = "";
            }

            int var4;
            return (var4 = ItemRegistry.get().resolve(var8)) > 0 ? new ItemStack(var4, var9) : null;
         } else {
            return null;
         }
      }
   }

   public String status(int var1, int var2, int var3) {
      ElectricalSystem.MachineState var4 = this.machineState.get(key(var1, var2, var3));
      if (var4 == null) {
         return "idle";
      } else {
         StringBuilder var5 = new StringBuilder();
         if (var4.active != null) {
            var5.append("WORKING ").append(var4.progress).append('/').append(var4.active.ticks);
         } else if (!var4.inKey.isEmpty()) {
            var5.append("LOADED ").append(var4.inKey).append(' ').append(var4.inCount);
         } else {
            var5.append("idle");
         }

         if (!var4.outKey.isEmpty() && var4.outCount > 0) {
            var5.append("  OUT ").append(var4.outKey).append(' ').append(var4.outCount);
         }

         return var5.toString();
      }
   }

   public String telemetry() {
      if (this.totalSupply <= 0.0F && this.totalDemand <= 0.0F) {
         return "grid dead";
      } else {
         return this.breakerTripped
            ? String.format(
               "supply %.0fW  demand %.0fW (shed from %.0fW)  BREAKER TRIPPED - /breaker reset", this.totalSupply, this.totalDemand, this.shedDemandBefore
            )
            : String.format(
               "supply %.0fW  demand %.0fW  delivered %.0fW  %s  ratio %.2f",
               this.totalSupply,
               this.totalDemand,
               this.totalDelivered,
               this.brownout ? "BROWNOUT (" + this.brownoutStreak + ")" : "nominal",
               this.totalDemand > 0.001F ? this.totalSupply / this.totalDemand : 1.0F
            );
      }
   }

   public interface GridListener {
      default void onBreakerTripped(float var1, float var2) {
      }

      default void onBreakerReset() {
      }
   }

   public static final class MachineDef {
      public final String key;
      public int blockId;
      public int watts;
      public boolean alwaysDraw;
      public float visualScale = 1.0F;
      public String hint = "";
      public final List<ElectricalSystem.Recipe> recipes = new ArrayList<>();

      MachineDef(String var1) {
         this.key = var1;
         this.blockId = -1;
         this.watts = 0;
      }
   }

   public static final class MachineState {
      public String inKey = "";
      public int inCount;
      public String outKey = "";
      public int outCount;
      public int progress;
      public ElectricalSystem.Recipe active;
      public int powerLevel;
   }

   public static final class Recipe {
      public final String inKey;
      public final String outKey;
      public final int inCount;
      public final int outCount;
      public final int ticks;

      Recipe(String var1, int var2, String var3, int var4, int var5) {
         this.inKey = var1;
         this.outKey = var3;
         this.inCount = var2;
         this.outCount = var4;
         this.ticks = var5;
      }
   }
}
