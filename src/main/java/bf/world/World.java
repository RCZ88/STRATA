package bf.world;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.phys.StructuralSystem;
import bf.util.LongOpenHashSet;
import bf.util.LongRing;
import bf.world.gen.CampSpawner;
import bf.world.gen.MacroPrefabStamper;
import bf.world.gen.RuinGenerator;
import bf.world.gen.StarterMachineSpawner;
import bf.world.gen.StructureLoader;
import bf.world.save.SaveManager;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class World implements BlockView {
   public final Map<Long, Chunk> map = new ConcurrentHashMap<>();

   // v5.7 P0.5: 1-entry per-thread chunk memo, PER WORLD INSTANCE. The JFR
   // showed boxed-Long ConcurrentHashMap.get in chunkAt/chunk was 43.5% of ALL
   // allocations and ~50% of CPU samples; consecutive block/light/shape
   // queries almost always hit the same chunk (>95% hit rate). The memo is
   // guarded by the chunk's volatile `unloaded` flag so a stale entry can
   // never be served after the ChunkManager evicts that chunk. Per-world (not
   // static) so a test or /load creating a second World never reads the
   // previous world's chunks.
   private final ThreadLocal<ChunkMemo> chunkMemo = ThreadLocal.withInitial(ChunkMemo::new);

   static final class ChunkMemo {
      long key = Long.MIN_VALUE;
      Chunk chunk;
   }
   public long seed;
   public WorldGen gen;
   /** v5.8 FALLING ANIMATION: crumbleLog() hands its trunk segment to this
    * spawner (wired by Main to EntityManager.spawnFalling) so chopped logs
    * visibly tumble down instead of popping out of existence. */
   public interface FallingSpawner {
      void spawn(int var1, int var2, int var3, int var4);
   }

   public FallingSpawner fallingSpawner;
   public double dayTime = 0.25;
   // v5.6.2: /time freeze + /time speed <mult> session controls (1.0 = vanilla
   // 20-minute day at 20 TPS; frozen stops the sun/moon but not the simulation)
   public boolean timeFrozen;
   public float timeScale = 1.0F;
   // v5.6.2: gameplay weather (rain/storm cycle) - presentation only
   public final WeatherSystem weather = new WeatherSystem(this);

   // v5.6.1: difficulty now lives in GameState (CALM/STANDARD/HARSH) and also
   // drives hostile spawns + damage. Bridge kept here for engine-side checks.
   public float hostileDamageMult() {
      return switch (bf.game.GameState.difficulty) {
         case 0 -> 0.7F;
         case 2 -> 1.4F;
         default -> 1.0F;
      };
   }
   public final Set<Long> voxelDirty = ConcurrentHashMap.newKeySet();

   /** R38: deduped bulk mark for the GI dirty set (FluidSystem collects the
    *  touched chunk keys per tick - one boxed ConcurrentHashMap add per
    * distinct chunk instead of one per fluid cell, up to 1024/tick). */
   public void addAllVoxelDirty(LongOpenHashSet var0) {
      if (var0 == null || var0.isEmpty()) {
         return;
      }

      for (long var1 : var0.toArray()) {
         this.voxelDirty.add(var1);
      }

      var0.clear();
   }
   // v6 GC pass: relightQ is an unboxed ring (was ArrayDeque<Long> - one boxed
   // Long per enqueue at 7 per setBlock, polled thousands of times per tick).
   private final LongRing relightQ = new LongRing();
   // R33 (R32 continuation Ticket 4): relight COALESCING. The BFS re-enqueues
   // the same cell many times per edit wave (a neighbour change re-schedules
   // every cell it touched); each ring entry is only a "revisit this cell"
   // hint because relightCell recomputes from live chunk state, so the
   // duplicates are pure redundant work. A primitive membership set beside
   // the ring drops them: one queued revisit per cell, poll-side removal,
   // shed-side removal (a shed cell may legitimately be re-enqueued later).
   private final LongOpenHashSet relightQueued = new LongOpenHashSet();
   // R38: lock-free size mirror for relightQueueSize() (read EVERY tick by
   // Main's budget chooser) - maintained inside the lightLock sections on
   // add/drain/shed. The getter no longer touches the lock, so the tick
   // thread can never stall behind a worker's batch flush (the R38 log's
   // [HITCH] at World.relightQueueSize was exactly that wait).
   private volatile int relightCount;
   private long relightShedLogAt = -1L;
   // R33: the honest relight_dropped metric (the BenchMode column was an
   // honest zero until the World counter existed). Counts EVERY job the
   // overflow guard shed since world load - the acceptance law is 0 in a
   // normal session; anything above zero names a real storm.
   private long relightShedTotal;
   public final FluidSystem fluid = new FluidSystem(this);
   public final StructuralSystem structural = new StructuralSystem(this);
   public final ElectricalSystem electrical = new ElectricalSystem(this);
   public BlueprintGhostManager ghosts = new BlueprintGhostManager(this);
   public final List<long[]> pendingLoot = new CopyOnWriteArrayList<>();
   public final List<int[]> foundryCenters = new CopyOnWriteArrayList<>();
   public final List<int[]> forgeCenters = new CopyOnWriteArrayList<>();
   public final Map<String, String> pendingLootLore = new ConcurrentHashMap<>();
   public final List<int[]> macroTurbines = new CopyOnWriteArrayList<>();
   public final List<int[]> campCenters = new CopyOnWriteArrayList<>();
   public final List<int[]> campTurrets = new CopyOnWriteArrayList<>();
   public final List<int[]> bossArenas = new CopyOnWriteArrayList<>();
   public final List<int[]> landmarkBoxes = new CopyOnWriteArrayList<>();
   public final Map<Integer, String> bossArenaIds = new ConcurrentHashMap<>();
   public final Set<Long> defeatedArenas = ConcurrentHashMap.newKeySet();
   public final SectorDrawdownSystem drawdown = new SectorDrawdownSystem(this);
   public final NightDebtSystem nightDebt = new NightDebtSystem(this);
   /** v5.9.1 PHASE 3: environmental hazards + tether stake tracker. */
   public final bf.entity.HazardSystem hazards = new bf.entity.HazardSystem();
   public final Object genLock = new Object();
   // R38 LOCK SPLIT: lightLock guards ONLY the relight QUEUE structures
   // (relightQ/relightQueued + the count mirror) - every critical section on
   // it is now O(batch), never a whole-chunk bake. The old meaning ("holds
   // through initLight AND through the whole processRelights work slice")
   // moved to initLightLock below; under streaming the R38 perf log caught
   // the main thread BLOCKED on lightLock for 150-480 ms while 4 gen workers
   // ping-ponged it 4096 times per chunk inside enqueueRelight
   // (logs/perf_20261226_190658.log: [lock] main waits on lightLock held by
   // strata-gen-4 inside LongOpenHashSet.add <- World.enqueueRelight <-
   // initLight) and the tick thread doing the same from relightQueueSize.
   public final Object lightLock = new Object();
   // R38: the initLight <-> relightCell mutual-exclusion monitor (ChunkManager
   // wraps each worker initLight with it; processRelights wraps its cell work
   // with it). Same exclusion law the old lightLock provided for chunk light
   // arrays, minus the queue contention.
   public final Object initLightLock = new Object();
   public final Object fluidLock = new Object();
   public Map<Long, byte[]> savedChunks;
   public Map<Long, SaveManager.ChunkExtras> savedExtras;
   private static final Aabb[] EMPTY_BOXES = new Aabb[0];
   private static final int[][] DIRS6 = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
   // v6 GC pass: static copy of setBlock's electrical-neighbor literal (order
   // preserved exactly - the scan breaks on the first grid block found).
   private static final int[][] EDIRS = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};
   public final ArrayDeque<int[]> events = new ArrayDeque<>();
   private final PriorityQueue<long[]> gravQ = new PriorityQueue<>((var0, var1x) -> Long.compare(var0[0], var1x[0]));
   // v6 GC pass: unboxed scheduled set + recycled long[2] slots (was HashSet<Long>
   // + a fresh long[2] per scheduled gravity check).
   private final LongOpenHashSet gravScheduled = new LongOpenHashSet();
   private final ArrayDeque<long[]> gravSlots = new ArrayDeque<>();
   private long gravTick;
   // v6 GC pass: light BFS scratch, one per thread (initLight runs on gen
   // threads, relightChannel on the tick thread). Rings retain their capacity
   // so steady-state light propagation allocates nothing.
   private static final ThreadLocal<LightScratch> LIGHT_SCRATCH = ThreadLocal.withInitial(LightScratch::new);

   static final class LightScratch {
      final LongRing seeds = new LongRing();
      final LongRing unPos = new LongRing();
      final LongRing unLvl = new LongRing();
      final LongRing spread = new LongRing();
      // R38: the batched border-revisit collector (initLight) + the drained
      // work batch (processRelights) - both per-thread, capacity retained.
      final LongRing borderRelights = new LongRing();
      final LongRing drainRelights = new LongRing();
   }

   public List<int[]> getFoundryCenters() {
      return this.foundryCenters;
   }

   public List<int[]> getForgeCenters() {
      return this.forgeCenters;
   }

   public World(long var1) {
      this.seed = var1;
      this.gen = new WorldGen(var1);
      this.rewireGen();
   }

   public void rewireGen() {
      this.gen.ruins = new RuinGenerator(this, this.gen);
      this.gen.landmarks = new StructureLoader(this, this.gen);
      this.gen.regionFlora = new bf.world.gen.RegionFlora(this.gen, this.gen.landmarks);
      this.gen.macroPrefabs = new MacroPrefabStamper(this, this.gen);
      this.gen.campSpawner = new CampSpawner(this, this.gen);
      this.gen.starterMachines = new StarterMachineSpawner(this, this.gen);
   }

   public Chunk chunk(int var1, int var2) {
      long var3 = Chunk.key(var1, var2);
      ChunkMemo var5 = this.chunkMemo.get();
      Chunk var6 = var5.chunk;
      if (var6 != null && var5.key == var3 && !var6.unloaded) {
         return var6;
      } else {
         Chunk var7 = this.map.get(var3);
         if (var7 != null) {
            var5.key = var3;
            var5.chunk = var7;
         } else {
            var5.chunk = null;
         }

         return var7;
      }
   }

   public Chunk chunkAt(int var1, int var2) {
      return this.chunk(Math.floorDiv(var1, 16), Math.floorDiv(var2, 16));
   }

   @Override
   public int getBlock(int var1, int var2, int var3) {
      if (var2 < 0) {
         return 11;
      } else if (var2 >= 256) {
         return 0;
      } else {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 != null && var4.stage != Chunk.Stage.EMPTY ? var4.getBlock(var1 & 15, var2, var3 & 15) : -1;
      }
   }

   @Override
   public boolean isSolidAt(int var1, int var2, int var3) {
      if (var2 < 0) {
         return true;
      } else if (var2 >= 256) {
         return false;
      } else {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 != null && var4.stage != Chunk.Stage.EMPTY ? Blocks.solid(var4.getBlock(var1 & 15, var2, var3 & 15)) : true;
      }
   }

   @Override
   public int getSky(int var1, int var2, int var3) {
      if (var2 < 0) {
         return 0;
      } else if (var2 >= 256) {
         return 15;
      } else {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 15 : var4.getSky(var1 & 15, var2, var3 & 15);
      }
   }

   @Override
   public int getBlk(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 0 : var4.getBlk(var1 & 15, var2, var3 & 15);
      } else {
         return 0;
      }
   }

   @Override
   public float stressAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 0.0F : (float)(var4.stress[Chunk.idx(var1 & 15, var2, var3 & 15)] & 255) / 255.0F;
      } else {
         return 0.0F;
      }
   }

   @Override
   public float powerAt(int var1, int var2, int var3) {
      return this.electrical.powerAt(var1, var2, var3);
   }

   public boolean isLoaded(int var1, int var2) {
      Chunk var3 = this.chunkAt(var1, var2);
      return var3 != null && var3.stage != Chunk.Stage.EMPTY;
   }

   public void setBlock(int var1, int var2, int var3, int var4, boolean var5) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var6 = this.chunkAt(var1, var3);
         if (var6 != null) {
            int var7 = var1 & 15;
            int var8 = var3 & 15;
            int var9 = var6.getBlock(var7, var2, var8);
            if (var9 != var4) {
               var6.setBlockRaw(var7, var2, var8, var4);
               if (Blocks.liquid(var4)) {
                  var6.setFlow(var7, var2, var8, 8);
               }

               if (var4 == 0 || var6.shapeData != null) {
                  var6.setShape(var7, var2, var8, 0);
               }

               if (var4 == 0) {
                  var6.setShape(var7, var2, var8, 0);
                  var6.setFracRaw(var7, var2, var8, (byte)0);
               } else if (Blocks.solid(var4) && Blocks.isRigid(var4)) {
                  var6.setFracRaw(var7, var2, var8, (byte)0);
                  if (var2 > 0) {
                     this.promoteBelow(var6, var1, var2, var3, var7, var8, var5);
                  }
               }

               int var10 = var8 << 4 | var7;
               if (var4 != 0 && var2 + 1 > var6.height[var10]) {
                  var6.height[var10] = var2 + 1;
               } else if (var4 == 0 && var6.height[var10] == var2 + 1) {
                  var6.computeHeight(var7, var8);
               }

               var6.markDirty();
               if (var5) {
                  this.voxelDirty.add(Chunk.key(var6.cx, var6.cz));
               }

               for (int var11 = -1; var11 <= 1; var11++) {
                  for (int var12 = -1; var12 <= 1; var12++) {
                     if (var11 != 0 || var12 != 0) {
                        boolean var13 = var7 <= 1 && var11 == -1 || var7 >= 14 && var11 == 1 || var8 <= 1 && var12 == -1 || var8 >= 14 && var12 == 1;
                        if (var13) {
                           Chunk var14 = this.chunk(var6.cx + var11, var6.cz + var12);
                           if (var14 != null) {
                              var14.markDirty();
                              if (var5) {
                                 this.voxelDirty.add(Chunk.key(var6.cx + var11, var6.cz + var12));
                              }
                           }
                        }
                     }
                  }
               }

               this.enqueueRelight(var1, var2, var3);
               this.enqueueRelight(var1 + 1, var2, var3);
               this.enqueueRelight(var1 - 1, var2, var3);
               this.enqueueRelight(var1, var2 + 1, var3);
               this.enqueueRelight(var1, var2 - 1, var3);
               this.enqueueRelight(var1, var2, var3 + 1);
               this.enqueueRelight(var1, var2, var3 - 1);
               this.fluid.wake(var1, var2, var3);
               // v5.7 P0.4: enqueue structural seeds STRICTLY on solid/load-bearing
               // changes. Fluid mass moves (water<->air, water<->water) never touch
               // bearing state, so they no longer flood the revalidate queue - this
               // was one of the JFR's top CPU items (9 seeds per flow step).
               if (Blocks.structural(var9) || Blocks.structural(var4)) {
                  this.enqueueStructural(var1, var2, var3);
                  this.enqueueStructural(var1 + 1, var2, var3);
                  this.enqueueStructural(var1 - 1, var2, var3);
                  this.enqueueStructural(var1, var2 + 1, var3);
                  this.enqueueStructural(var1, var2 - 1, var3);
                  this.enqueueStructural(var1, var2, var3 + 1);
                  this.enqueueStructural(var1, var2, var3 - 1);
                  this.enqueueStructural(var1, var2 + 2, var3);
               }
               if (!this.electrical.isGridBlock(var4) && !this.electrical.isGridBlock(var9)) {
                  for (int[] var21 : EDIRS) {
                     if (this.electrical.isGridBlock(this.getBlock(var1 + var21[0], var2 + var21[1], var3 + var21[2]))) {
                        this.electrical.enqueueSeed(var1 + var21[0], var2 + var21[1], var3 + var21[2]);
                        break;
                     }
                  }
               } else {
                  this.electrical.enqueueSeed(var1, var2, var3);
                  this.electrical.enqueueSeed(var1, var2 + 1, var3);
               }

               this.scheduleSupportCheck(var1, var2 + 1, var3, 2);
               this.scheduleSupportCheck(var1, var2 - 1, var3, 2);
               this.scheduleSupportCheck(var1 + 1, var2, var3, 2);
               this.scheduleSupportCheck(var1 - 1, var2, var3, 2);
               this.scheduleSupportCheck(var1, var2, var3 + 1, 3);
               this.scheduleSupportCheck(var1, var2, var3 - 1, 3);

               for (byte var16 = -2; var16 <= 2; var16 = (byte)(var16 + 2)) {
                  for (int var18 = -1; var18 <= 2; var18++) {
                     for (byte var20 = -2; var20 <= 2; var20 = (byte)(var20 + 2)) {
                        if ((var16 != 0 || var18 != 0 || var20 != 0) && isLeaf(this.getBlock(var1 + var16, var2 + var18, var3 + var20))) {
                           this.scheduleSupportCheck(var1 + var16, var2 + var18, var3 + var20, 25 + (int)(Math.abs(hash2(var1 + var16, var3 + var20)) * 40.0));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private boolean promoteBelow(Chunk var1, int var2, int var3, int var4, int var5, int var6, boolean var7) {
      if (var3 <= 0) {
         return false;
      } else {
         int var8 = var1.getBlock(var5, var3 - 1, var6);
         // v5.8 FUSION FIX: also fuse onto placed/structural solids - a plate
         // stacked on another partial block used to leave a visible gap.
         if (var8 > 0 && (Blocks.isNatural(var8) || Blocks.solid(var8) && !Blocks.liquid(var8) && var1.getFracSteps(var5, var3 - 1, var6) < 8)) {
            if (var1.getFracSteps(var5, var3 - 1, var6) >= 8) {
               return false;
            } else {
               var1.setFracSteps(var5, var3 - 1, var6, 8, true);
               var1.markDirty();
               if (var7) {
                  this.voxelDirty.add(Chunk.key(var1.cx, var1.cz));
               }

               for (int var9 = -1; var9 <= 1; var9++) {
                  for (int var10 = -1; var10 <= 1; var10++) {
                     if (var9 != 0 || var10 != 0) {
                        boolean var11 = var5 <= 1 && var9 == -1 || var5 >= 14 && var9 == 1 || var6 <= 1 && var10 == -1 || var6 >= 14 && var10 == 1;
                        if (var11) {
                           Chunk var12 = this.chunk(var1.cx + var9, var1.cz + var10);
                           if (var12 != null) {
                              var12.markDirty();
                              if (var7) {
                                 this.voxelDirty.add(Chunk.key(var1.cx + var9, var1.cz + var10));
                              }
                           }
                        }
                     }
                  }
               }

               return true;
            }
         } else {
            return false;
         }
      }
   }

   public void regenerate(long var1) {
      this.map.clear();
      this.seed = var1;
      this.gen = new WorldGen(var1);
      this.rewireGen();
      this.relightQ.clear();
      this.relightQueued.clear();
      this.relightShedTotal = 0L;
      this.fluid.reset();
      this.voxelDirty.clear();
      this.gravQ.clear();
      this.gravScheduled.clear();
      this.events.clear();
      this.foundryCenters.clear();
      this.forgeCenters.clear();
      this.macroTurbines.clear();
      this.campCenters.clear();
      this.campTurrets.clear();
      this.pendingLoot.clear();
      this.pendingLootLore.clear();
      this.savedChunks = null;
      this.savedExtras = null;
   }

   public void applySavedImage(Chunk var1, byte[] var2) {
      if (var2 != null && var2.length == 131328) {
         int var3 = 65536;
         System.arraycopy(var2, 0, var1.blocks, 0, var3);
         System.arraycopy(var2, var3, var1.flow, 0, var3);
         System.arraycopy(var2, var3 * 2, var1.biome, 0, 256);
         var1.fracHeight = null;

         for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 < 16; var5++) {
               var1.computeHeight(var4, var5);
            }
         }

         var1.stage = Chunk.Stage.DECORATED;
         var1.modified = true;
         this.wakeGeneratedWater(var1, true);
         // STRATA 1.0 TREE MIGRATION: chunks saved by pre-flora builds restore
         // as already-decorated and stay treeless forever. Per-chunk, fully
         // idempotent: a restored image with no log/leaf/flora_prop block gets
         // the deterministic flora pass it never had; chunks that already
         // carry flora are never touched (no double-stamp is possible).
         if (this.gen != null && this.gen.regionFlora != null) {
            boolean var6 = false;

            for (int var7 = 0; var7 < 65536 && !var6; var7++) {
               int var8 = var1.blocks[var7] & 255;
               if (var8 != 0 && (World.isLog(var8) || World.isLeaf(var8) || var8 == Blocks.FLORA_PROP)) {
                  var6 = true;
               }
            }

            if (!var6) {
               this.gen.regionFlora.decorate(var1);
            }
         }
      }
   }

   public void enqueueRelight(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256 && this.isLoaded(var1, var3)) {
         long var7 = pack(var1, var2, var3);
         synchronized (this.lightLock) {
            // R33 coalescing: add() returns false when the cell is already
            // queued - the revisit hint is redundant by definition.
            this.relightAddLocked(var7);
         }
      }
   }

   /** R38: the single short lightLock critical section every enqueue path
       * shares (single cell, initLight border batch, fluid tick batch):
       * membership-coalesced add + the BOUNDED overflow guard. */
   private void relightAddLocked(long var7) {
      if (!this.relightQueued.add(var7)) {
         return;
      }
      this.relightQ.add(var7);
      this.relightCount++;
      if (this.relightQ.size() > 500000) {
         // v5.6: never silently drop lighting updates - shed the oldest jobs.
         // R38 BOUND: the old guard dumped 250 000 entries in ONE lock hold
         // (a 100-400 ms stop-the-world stall that itself produced the
         // enqueueRelight hitches at overflow); the shed now advances at most
         // 4096 entries per critical section and the log line is rate-limited
         // to 1/s so a sustained storm cannot stall AND spam.
         int var8 = Math.min(4096, this.relightQ.size() / 2);
         for (int var9 = 0; var9 < var8; var9++) {
            this.relightQueued.remove(this.relightQ.pollLong());
            this.relightCount--;
            this.relightShedTotal++;
         }

         long var10 = System.nanoTime();
         if (this.relightShedLogAt < 0L || var10 - this.relightShedLogAt > 1000000000L) {
            this.relightShedLogAt = var10;
            System.err.println("[light] relight queue overflow guard: shed " + var8
               + " oldest jobs (bounded 4096/section, continuing next section; shedTotal="
               + this.relightShedTotal + ")");
         }
      }
   }

   /** R38: coalesced bulk enqueue for producers that touch many cells at
    * once - initLight's border pass (up to 4096 cells/chunk from a gen
    * worker) and FluidSystem's tick (up to 1024 cells). ONE lightLock
    * acquisition per producer instead of one per cell; duplicate cells drop
    * through the same membership set, so the R33 coalescing semantics are
    * identical to per-cell enqueueRelight (pinned by R38Checks a-group). */
   public void enqueueRelightBatch(LongRing var0) {
      if (var0 == null || var0.isEmpty()) {
         return;
      }

      synchronized (this.lightLock) {
         while (!var0.isEmpty()) {
            this.relightAddLocked(var0.pollLong());
         }
      }
   }

   /** R33: total relight jobs shed by the overflow guard since world load
    * (the honest relight_dropped metric; 0 in a normal session). */
   public long relightShedTotal() {
      synchronized (this.lightLock) {
         return this.relightShedTotal;
      }
   }

   public int emission(int var1, int var2, int var3, int var4) {
      int var5 = Blocks.light(var1);
      if (var5 >= 12 && this.electrical.isGridLamp(var1)) {
         return this.electrical.isCellEnergized(var2, var3, var4) ? var5 : 0;
      } else {
         return var5;
      }
   }

   private void enqueueRelightIfLit(int var1, int var2, int var3, Chunk var4, int var5, int var6, int var7, LongRing var8) {
      // R38: pure LOCK-FREE collector for the batched border pass (was: a
      // synchronized enqueueRelight per candidate cell - up to 4096 lightLock
      // acquisitions per chunk from inside the worker's initLight).
      if (var2 >= 0 && var2 < 256) {
         int var9 = Chunk.idx(var5, var7, var6);
         int var10 = var4.skyLight[var9] & 255;
         int var11 = var4.blockLight[var9] & 255;
         if (var10 < 15 || var11 > 0) {
            var8.add(pack(var1, var2, var3));
         } else if (var10 == 15 && var2 % 4 == 0) {
            var8.add(pack(var1, var2, var3));
         }
      }
   }

   public static long pack(int var0, int var1, int var2) {
      return (long)(var0 & 67108863) << 38 | (long)(var2 & 67108863) << 12 | (long)(var1 & 4095);
   }

   public static int unpackX(long var0) {
      return (int)(var0 >> 38);
   }

   public static int unpackY(long var0) {
      return (int)(var0 & 4095L);
   }

   public static int unpackZ(long var0) {
      return (int)(var0 << 26 >> 38);
   }

   public void initLight(Chunk var1) {
      for (int var2 = 0; var2 < 16; var2++) {
         for (int var3 = 0; var3 < 16; var3++) {
            int var4 = 15;

            for (int var5 = 255; var5 >= 0; var5--) {
               int var6 = var1.getBlock(var2, var5, var3);
               int var7 = Blocks.opacity(var6);
               int var8 = var4;
               if (var7 >= 15) {
                  var4 = 0;
               } else if (var4 != 15 || var7 != 0) {
                  var4 = Math.max(0, var4 - Math.max(1, var7));
               }

               boolean var9 = var6 > 0 && Blocks.isNatural(var6) && var1.getFracSteps(var2, var5, var3) < 8;
               var1.setSky(var2, var5, var3, var9 && var8 == 15 ? 15 : var4);
               if (var4 == 0 && Blocks.opaque(var6)) {
               }
            }
         }
      }

      // v6 GC pass: seed lists are unboxed rings drained in place by bfsSpread.
      LightScratch var10s = LIGHT_SCRATCH.get();
      LongRing var10 = var10s.seeds;
      var10.clear();

      for (int var11 = 0; var11 < 16; var11++) {
         for (int var13 = 0; var13 < 16; var13++) {
            for (int var16 = 0; var16 < 256; var16++) {
               int var19 = Chunk.idx(var11, var16, var13);
               int var22 = this.emission(var1.blocks[var19] & 255, var1.cx * 16 + var11, var16, var1.cz * 16 + var13);
               if (var22 > 0) {
                  var1.setBlk(var11, var16, var13, var22);
               }

               if (var1.skyLight[var19] != 0) {
                  var10.add(pack(var1.cx * 16 + var11, var16, var1.cz * 16 + var13));
               }
            }
         }
      }

      this.bfsSpread(var1, true, var10);
      LongRing var12 = var10;

      for (int var14 = 0; var14 < 16; var14++) {
         for (int var17 = 0; var17 < 16; var17++) {
            for (int var20 = 0; var20 < 256; var20++) {
               if ((var1.blockLight[Chunk.idx(var14, var20, var17)] & 255) > 0) {
                  var12.add(pack(var1.cx * 16 + var14, var20, var1.cz * 16 + var17));
               }
            }
         }
      }

      this.bfsSpread(var1, false, var12);
      int var15 = var1.cx * 16;
      int var18 = var1.cz * 16;
      // R38 BATCHED BORDER PASS: the border revisit hints collect into the
      // per-thread scratch ring and ship as ONE lightLock section. The old
      // per-cell enqueueRelight acquired the lock up to 4096 times per chunk
      // from inside the worker - with main's drain on the same lock that was
      // the R38 log's dominant main-thread BLOCKED stall. Under queue pressure
      // (> 65536 deep) the sky==15 %4 REVISIT HINTS are skipped entirely:
      // they are redundant recompute hints, not correctness jobs (relightCell
      // recomputes from live state; a skipped hint costs at most a later
      // neighbor edit re-enqueue), and feeding them into an overflowing queue
      // only deepens the storm.
      boolean var19skip = this.relightCount > 65536;
      LongRing var10b = LIGHT_SCRATCH.get().borderRelights;
      var10b.clear();

      for (int var21 = 0; var21 < 16; var21++) {
         for (int var23 = 0; var23 < 256; var23 += 2) {
            this.enqueueRelightIfLit(var15, var23, var18 + var21, var1, 0, var21, var23, var10b);
            this.enqueueRelightIfLit(var15 + 15, var23, var18 + var21, var1, 15, var21, var23, var10b);
            this.enqueueRelightIfLit(var15 + var21, var23, var18, var1, var21, 0, var23, var10b);
            this.enqueueRelightIfLit(var15 + var21, var23, var18 + 15, var1, var21, 15, var23, var10b);
         }
      }

      if (!var10b.isEmpty() && !var19skip) {
         this.enqueueRelightBatch(var10b);
      }

      var10b.clear();

      var1.lightDirty = false;
      var1.stage = Chunk.Stage.LIT;
      var1.markDirty();
   }

   private void bfsSpread(Chunk var1, boolean var2, LongRing var3) {
      // v6 GC pass: the seed ring doubles as the BFS work queue (FIFO order and
      // values are identical to the old ArrayDeque copy).
      while (!var3.isEmpty()) {
         long var5 = var3.pollLong();
         int var6 = unpackX(var5);
         int var7 = unpackY(var5);
         int var8 = unpackZ(var5);
         int var9 = var6 - var1.cx * 16;
         int var10 = var8 - var1.cz * 16;
         if (var9 >= 0 && var9 <= 15 && var10 >= 0 && var10 <= 15) {
            int var11 = var2 ? var1.getSky(var9, var7, var10) : var1.getBlk(var9, var7, var10);
            if (var11 > 0) {
               for (int var12 = 0; var12 < 6; var12++) {
                  int var13 = var9 + (var12 == 0 ? 1 : (var12 == 1 ? -1 : 0));
                  int var14 = var7 + (var12 == 2 ? 1 : (var12 == 3 ? -1 : 0));
                  int var15 = var10 + (var12 == 4 ? 1 : (var12 == 5 ? -1 : 0));
                  if (var13 >= 0 && var13 <= 15 && var15 >= 0 && var15 <= 15 && var14 >= 0 && var14 < 256) {
                     int var16 = var1.blocks[Chunk.idx(var13, var14, var15)] & 255;
                     if (!Blocks.opaque(var16)) {
                        int var17 = Math.max(1, Blocks.opacity(var16));
                        boolean var18 = var2 && var12 == 3 && var11 == 15 && var17 == 1;
                        int var19 = var18 ? 15 : var11 - var17;
                        int var20 = var2 ? var1.getSky(var13, var14, var15) : var1.getBlk(var13, var14, var15);
                        if (var19 > var20) {
                           if (var2) {
                              var1.setSky(var13, var14, var15, var19);
                           } else {
                              var1.setBlk(var13, var14, var15, var19);
                           }

                           var3.add(pack(var1.cx * 16 + var13, var14, var1.cz * 16 + var15));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public int relightQueueSize() {
      // R38: lock-free (volatile mirror maintained inside the lightLock
      // sections). Main reads this EVERY tick to pick the drain budget - the
      // old synchronized read meant the tick thread could block for a whole
      // worker initLight just to learn a number.
      return this.relightCount;
   }

   public void processRelights(int var1) {
      LightScratch var2s = LIGHT_SCRATCH.get();
      LongRing var2d = var2s.drainRelights;
      var2d.clear();
      int var3;
      synchronized (this.lightLock) {
         var3 = this.relightQ.size();
         if (var3 != 0) {
            // v5.6 budgeted relight: bigger backlog gets a bigger (but still
            // capped) time slice so lighting drains continuously instead of
            // waiting and popping in batches.
            // R39 PERF: the old var3/3 pre-polled up to ~23k cells into the
            // work ring regardless of the time budget below - each cell can
            // run a multi-chunk unlight+spread BFS, so the 2-6 ms slice
            // overshot into the 150-170 ms simTick hitches. Cap the drain.
            int var4 = Math.min(Math.max(var1 * 512, var3 / 3), 4096);

            for (int var7 = 0; var7 < var4 && !this.relightQ.isEmpty(); var7++) {
               long var9 = this.relightQ.pollLong();
               this.relightQueued.remove(var9);
               this.relightCount--;
               var2d.add(var9);
            }
         }
      }

      if (var3 == 0 || var2d.isEmpty()) {
         return;
      }

      // R38: the CELL WORK runs OUTSIDE lightLock (inside initLightLock, so
      // the initLight <-> relightCell exclusion law is unchanged). The old
      // loop held lightLock for the whole 2-6 ms work slice, so every worker
      // enqueueRelight BLOCKED behind the main thread's own relight work -
      // the R38 log's simTick FREEZes with main BLOCKED in enqueueRelight.
      // If the time budget trips mid-batch, the unprocessed tail returns to
      // the queue (tail order is benign: relightCell is an idempotent
      // recompute from live state, and the membership set deduplicates the
      // re-injection against any concurrent enqueue).
      long var5 = System.nanoTime() + (long)(var3 > 8000 ? 6000000L : (var3 > 2000 ? 4000000L : 2000000L));
      synchronized (this.initLightLock) {
         int var7done = 0;

         while (!var2d.isEmpty()) {
            long var9 = var2d.pollLong();
            int var11 = unpackX(var9);
            int var12 = unpackY(var9);
            int var13 = unpackZ(var9);
            if (var12 >= 0 && var12 < 256 && this.isLoaded(var11, var13)) {
               this.relightCell(var11, var12, var13);
            }

            if ((++var7done & 15) == 0 && System.nanoTime() > var5 && !var2d.isEmpty()) { // R39: check every 16 cells
               break;
            }
         }
      }

      if (!var2d.isEmpty()) {
         synchronized (this.lightLock) {
            while (!var2d.isEmpty()) {
               long var9 = var2d.pollLong();
               if (this.relightQueued.add(var9)) {
                  this.relightQ.add(var9);
                  this.relightCount++;
               }
            }
         }
      }
   }

   private void relightCell(int var1, int var2, int var3) {
      this.relightChannel(var1, var2, var3, true);
      this.relightChannel(var1, var2, var3, false);
   }

   private void relightChannel(int var1, int var2, int var3, boolean var4) {
      Chunk var5 = this.chunkAt(var1, var3);
      if (var5 != null) {
         int var6 = var1 & 15;
         int var7 = var3 & 15;
         int var8 = var4 ? var5.getSky(var6, var2, var7) : var5.getBlk(var6, var2, var7);
         int var9 = var5.getBlock(var6, var2, var7);
         int var10 = Math.max(1, Blocks.opacity(var9));
         int var11 = var4 ? 0 : this.emission(var9, var1, var2, var3);
         if (var2 + 1 < 256) {
            int var12 = var4 ? this.getSky(var1, var2 + 1, var3) : 0;
            var11 = Math.max(var11, var4 && var12 == 15 && var10 == 1 ? 15 : var12 - var10);
         }

         if (var2 - 1 >= 0) {
            var11 = Math.max(var11, (var4 ? this.getSky(var1, var2 - 1, var3) : this.getBlk(var1, var2 - 1, var3)) - var10);
         }

         if (this.isLoaded(var1 + 1, var3)) {
            var11 = Math.max(var11, (var4 ? this.getSky(var1 + 1, var2, var3) : this.getBlk(var1 + 1, var2, var3)) - var10);
         }

         if (this.isLoaded(var1 - 1, var3)) {
            var11 = Math.max(var11, (var4 ? this.getSky(var1 - 1, var2, var3) : this.getBlk(var1 - 1, var2, var3)) - var10);
         }

         if (this.isLoaded(var1, var3 + 1)) {
            var11 = Math.max(var11, (var4 ? this.getSky(var1, var2, var3 + 1) : this.getBlk(var1, var2, var3 + 1)) - var10);
         }

         if (this.isLoaded(var1, var3 - 1)) {
            var11 = Math.max(var11, (var4 ? this.getSky(var1, var2, var3 - 1) : this.getBlk(var1, var2, var3 - 1)) - var10);
         }

         var11 = Math.clamp((long)var11, 0, 15);
         if (var11 != var8) {
            // v6 GC pass: unlight BFS carries (pos, oldLevel) in two parallel
            // rings; the spread BFS carries packed positions in one ring.
            LightScratch lsc = LIGHT_SCRATCH.get();
            LongRing var36 = lsc.unPos;
            LongRing unLvl = lsc.unLvl;
            LongRing var13 = lsc.spread;
            var36.clear();
            unLvl.clear();
            var13.clear();
            var36.add(pack(var1, var2, var3));
            unLvl.add((long)var8);
            if (var4) {
               var5.setSky(var6, var2, var7, 0);
            } else {
               var5.setBlk(var6, var2, var7, 0);
            }
            // R39 (void-patch F1): a relight that changes an already-LIT
            // chunk's light must re-ship its GI slab - the old path only
            // markDirty()'d the MESH, so border relights corrected after the
            // LIT transition never reached litTex and the chunk-aligned
            // seams/patches stayed until the next region anchor move.
            this.voxelDirty.add(Chunk.key(var5.cx, var5.cz));

            while (!var36.isEmpty()) {
               long var14 = var36.pollLong();
               int var15 = unpackX(var14);
               int var16 = unpackY(var14);
               int var17 = unpackZ(var14);
               int var18 = (int)unLvl.pollLong();

               for (int var19 = 0; var19 < 6; var19++) {
                  int var20 = var15 + (var19 == 0 ? 1 : (var19 == 1 ? -1 : 0));
                  int var21 = var16 + (var19 == 2 ? 1 : (var19 == 3 ? -1 : 0));
                  int var22 = var17 + (var19 == 4 ? 1 : (var19 == 5 ? -1 : 0));
                  Chunk var23 = this.chunkAt(var20, var22);
                  if (var23 != null && var21 >= 0 && var21 < 256) {
                     int var24 = var20 & 15;
                     int var25 = var22 & 15;
                     int var26 = var4 ? var23.getSky(var24, var21, var25) : var23.getBlk(var24, var21, var25);
                     if (var26 != 0) {
                        boolean var27 = var4 && var19 == 3 && var18 == 15 && var26 == 15;
                        if (var26 >= var18 && !var27) {
                           var13.add(pack(var20, var21, var22));
                        } else {
                           if (var4) {
                              var23.setSky(var24, var21, var25, 0);
                           } else {
                              var23.setBlk(var24, var21, var25, 0);
                           }

                           var36.add(pack(var20, var21, var22));
                           unLvl.add((long)var26);
                           var23.markDirty();
                           this.voxelDirty.add(Chunk.key(var23.cx, var23.cz)); // R39 F1
                        }
                     }
                  }
               }
            }

            int var37 = var4 ? 0 : this.emission(var9, var1, var2, var3);
            if (var37 > 0) {
               if (var4) {
                  var5.setSky(var6, var2, var7, var37);
               } else {
                  var5.setBlk(var6, var2, var7, var37);
               }

               var13.add(pack(var1, var2, var3));
               this.voxelDirty.add(Chunk.key(var5.cx, var5.cz)); // R39 F1
            }

            while (!var13.isEmpty()) {
               long var38 = var13.pollLong();
               int var39 = unpackX(var38);
               int var40 = unpackY(var38);
               int var41 = unpackZ(var38);
               Chunk var42 = this.chunkAt(var39, var41);
               if (var42 != null && var40 >= 0 && var40 < 256) {
                  int var43 = var39 & 15;
                  int var44 = var41 & 15;
                  int var45 = var4 ? var42.getSky(var43, var40, var44) : var42.getBlk(var43, var40, var44);
                  if (var45 > 0) {
                     for (int var46 = 0; var46 < 6; var46++) {
                        int var47 = var39 + (var46 == 0 ? 1 : (var46 == 1 ? -1 : 0));
                        int var48 = var40 + (var46 == 2 ? 1 : (var46 == 3 ? -1 : 0));
                        int var49 = var41 + (var46 == 4 ? 1 : (var46 == 5 ? -1 : 0));
                        Chunk var50 = this.chunkAt(var47, var49);
                        if (var50 != null && var48 >= 0 && var48 < 256) {
                           int var28 = var50.getBlock(var47 & 15, var48, var49 & 15);
                           if (!Blocks.opaque(var28)) {
                              int var29 = Math.max(1, Blocks.opacity(var28));
                              boolean var30 = var4 && var46 == 3 && var45 == 15 && var29 == 1;
                              int var31 = var30 ? 15 : var45 - var29;
                              int var32 = var47 & 15;
                              int var33 = var49 & 15;
                              int var34 = var4 ? var50.getSky(var32, var48, var33) : var50.getBlk(var32, var48, var33);
                              if (var31 > var34) {
                                 if (var4) {
                                    var50.setSky(var32, var48, var33, var31);
                                 } else {
                                    var50.setBlk(var32, var48, var33, var31);
                                 }

                                 var50.markDirty();
                                 this.voxelDirty.add(Chunk.key(var50.cx, var50.cz)); // R39 F1
                                 var13.add(pack(var47, var48, var49));
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public void scheduleFluid(int var1, int var2, int var3, int var4) {
      this.fluid.scheduleFluid(var1, var2, var3, var4);
   }

   public void tickFluid() {
      synchronized (this.fluidLock) {
         this.fluid.tick();
      }
   }

   public int getHeadPressure(int var1, int var2, int var3) {
      return this.fluid.getHeadPressure(var1, var2, var3);
   }

   public void enqueueStructural(int var1, int var2, int var3) {
      this.structural.enqueue(var1, var2, var3);
   }

   @Override
   public int getFlowAt(int var1, int var2, int var3) {
      Chunk var4 = this.chunkAt(var1, var3);
      return var4 == null ? 0 : var4.getFlow(var1 & 15, var2, var3 & 15);
   }

   @Override
   public int shapeAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 0 : var4.getShape(var1 & 15, var2, var3 & 15);
      } else {
         return 0;
      }
   }

   @Override
   public int fracStepsAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 8 : var4.getFracSteps(var1 & 15, var2, var3 & 15);
      } else {
         return 8;
      }
   }

   @Override
   public float surfaceTopAt(int var1, int var2, int var3) {
      return (float)var2 + (float)this.fracStepsAt(var1, var2, var3) / 8.0F;
   }

   public byte fracRawAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         Chunk var4 = this.chunkAt(var1, var3);
         return var4 == null ? 0 : var4.getFracRaw(var1 & 15, var2, var3 & 15);
      } else {
         return 0;
      }
   }

   // v6 GC pass: cellBoxes hands out per-thread rotating scratch arrays with
   // the Aabb instances filled in place (was a fresh Aabb[] + Aabb per call).
   // Audit: every caller consumes a result before calling cellBoxes again; a
   // 4-deep rotation per result-length covers any short nesting as well.
   private static final ThreadLocal<CellBoxScratch> CELL_SCRATCH = ThreadLocal.withInitial(CellBoxScratch::new);

   static final class CellBoxScratch {
      private static final int COPIES = 4;
      final Aabb[][][] byLen = new Aabb[17][][];
      int rot;

      Aabb[] lease(int var1) {
         if (var1 > 16) {
            return null;
         } else {
            Aabb[][] var2x = this.byLen[var1];
            if (var2x == null) {
               var2x = new Aabb[4][];
               this.byLen[var1] = var2x;
            }

            int var3 = this.rot++ & 3;
            Aabb[] var4 = var2x[var3];
            if (var4 == null) {
               var4 = new Aabb[var1];

               for (int var5 = 0; var5 < var1; var5++) {
                  var4[var5] = new Aabb(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
               }

               var2x[var3] = var4;
            }

            return var4;
         }
      }
   }

   public Aabb[] cellBoxes(int var1, int var2, int var3) {
      int var4 = this.getBlock(var1, var2, var3);
      if (var4 > 0 && Blocks.solid(var4)) {
         int var5 = this.shapeAt(var1, var2, var3);
         if (var5 != 0) {
            List<Aabb> var8 = ShapeMesher.worldBoxes(var1, var2, var3, var5);
            CellBoxScratch var9 = CELL_SCRATCH.get();
            Aabb[] var10 = var9.lease(var8.size());
            if (var10 == null) {
               return var8.toArray(new Aabb[0]);
            }

            for (int var11 = 0; var11 < var8.size(); var11++) {
               Aabb var12 = var8.get(var11);
               var10[var11].set(var12.x1, var12.y1, var12.z1, var12.x2, var12.y2, var12.z2);
            }

            return var10;
         } else {
            int var6 = this.fracStepsAt(var1, var2, var3);
            if (var6 < 8 && Blocks.isNatural(var4)) {
               float var7 = (float)var6 / 8.0F;
               Aabb[] var13 = CELL_SCRATCH.get().lease(1);
               var13[0].set((double)var1, (double)var2, (double)var3, (double)(var1 + 1), (double)((float)var2 + var7), (double)(var3 + 1));
               return var13;
            } else {
               Aabb[] var14 = CELL_SCRATCH.get().lease(1);
               var14[0].set((double)var1, (double)var2, (double)var3, (double)(var1 + 1), (double)(var2 + 1), (double)(var3 + 1));
               return var14;
            }
         }
      } else {
         return EMPTY_BOXES;
      }
   }

   public void setFrac(int var1, int var2, int var3, int var4, boolean var5) {
      Chunk var6 = this.chunkAt(var1, var3);
      if (var6 != null) {
         var6.setFracSteps(var1 & 15, var2, var3 & 15, var4, var5);
         var6.markDirty();
         this.voxelDirty.add(Chunk.key(var6.cx, var6.cz));
      }
   }

   public void setShape(int var1, int var2, int var3, int var4) {
      Chunk var5 = this.chunkAt(var1, var3);
      if (var5 != null) {
         var5.setShape(var1 & 15, var2, var3 & 15, var4);
         var5.markDirty();
         this.voxelDirty.add(Chunk.key(var5.cx, var5.cz));
      }
   }

   public void wakeGeneratedWater(Chunk var1, boolean var2) {
      synchronized (this.fluidLock) {
         this.fluid.wakeGeneratedWater(var1, var2);
      }
   }

   public static boolean isSand(int var0) {
      return var0 == 5 || var0 == 29 || var0 == 20;
   }

   public static boolean isLog(int var0) {
      // v5.8 CHOP FIX (v5.9 canon ids): + the strata flora trunks/roots (buttress
      // cedar 168/214, iron pine 215, cable kelp 217, tuning-tree stem/root 211/212).
      // Chopping any of these now cascades like a vanilla tree.
      return var0 == 6
         || var0 == 76
         || var0 == 45
         || var0 == 48
         || var0 == 79
         || var0 == 168
         || var0 == 214
         || var0 == 215
         || var0 == 217
         || var0 == 211
         || var0 == 212;
   }

   public static boolean isLeaf(int var0) {
      // v5.8 CHOP FIX: + the strata canopies (cedar canopy plate 180, iron
      // pine needle 217, kelp glow tip 219, tuning fork vane 220) so they
      // DECAY once their trunk is gone instead of hanging in the air.
      return var0 == 7 || var0 == 77 || var0 == 46 || var0 == 49 || var0 == 80 || var0 == 169 || var0 == 216 || var0 == 218 || var0 == 219;
   }

   private static boolean popsOff(int var0) {
      return var0 == 103
         || var0 == 40
         || var0 == 41
         || var0 == 42
         || var0 == 43
         || var0 == 74
         || var0 == 73
         || var0 == 98
         || var0 == 101
         || var0 == 102
         || var0 == 58;
   }

   static double hash2(int var0, int var1) {
      long var2 = (long)var0 * -7046029254386353131L ^ (long)var1 * -4417276706812531889L;
      var2 ^= var2 >>> 33;
      var2 *= -49064778989728563L;
      var2 ^= var2 >>> 33;
      return (double)(var2 >>> 40 & 16777215L) / 1.6777215E7;
   }

   public void scheduleSupportCheck(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256 && this.isLoaded(var1, var3)) {
         long var5 = pack(var1, var2, var3);
         if (!this.gravScheduled.contains(var5)) {
            this.gravScheduled.add(var5);
            long[] var7 = this.gravSlots.pollLast();
            if (var7 == null) {
               var7 = new long[2];
            }

            var7[0] = this.gravTick + (long)var4;
            var7[1] = var5;
            this.gravQ.add(var7);
         }
      }
   }

   public void tickGravity() {
      this.gravTick++;
      int var1 = 400;

      while (var1-- > 0 && !this.gravQ.isEmpty() && ((long[])this.gravQ.peek())[0] <= this.gravTick) {
         long[] var2 = this.gravQ.poll();
         this.gravScheduled.remove(var2[1]);
         this.updateSupport(unpackX(var2[1]), unpackY(var2[1]), unpackZ(var2[1]));
         this.gravSlots.add(var2);
      }
   }

   private void updateSupport(int var1, int var2, int var3) {
      int var4 = this.getBlock(var1, var2, var3);
      if (var4 > 0) {
         if (isSand(var4)) {
            this.tryFall(var1, var2, var3, var4);
         } else if (isLog(var4)) {
            if (!this.logSupported(var1, var2, var3)) {
               this.crumbleLog(var1, var2, var3);
            }
         } else if (isLeaf(var4)) {
            if (!this.logNearby(var1, var2, var3, 4)) {
               this.decayLeaf(var1, var2, var3);
            }
         } else if (popsOff(var4)) {
            int var5 = this.getBlock(var1, var2 - 1, var3);
            if (var5 == 0 || var5 == 9) {
               this.popBlock(var1, var2, var3);
            }
         }
      }
   }

   private static boolean fallPassable(int var0) {
      return var0 == 0 || var0 > 0 && Blocks.replaceable(var0) && !Blocks.solid(var0);
   }

   private boolean logSupported(int var1, int var2, int var3) {
      int var4 = this.getBlock(var1, var2 - 1, var3);
      if (isLog(var4)) {
         return true;
      } else {
         return var4 > 0 && Blocks.solid(var4) && !isLeaf(var4) && var4 != 32
            ? true
            : isLog(this.getBlock(var1 + 1, var2, var3))
               || isLog(this.getBlock(var1 - 1, var2, var3))
               || isLog(this.getBlock(var1, var2, var3 + 1))
               || isLog(this.getBlock(var1, var2, var3 - 1));
      }
   }

   private boolean logNearby(int var1, int var2, int var3, int var4) {
      for (int var5 = -var4; var5 <= var4; var5 += 2) {
         for (int var6 = -var4; var6 <= var4; var6++) {
            for (int var7 = -var4; var7 <= var4; var7++) {
               if ((var6 != 0 || var5 != 0 || var7 != 0) && isLog(this.getBlock(var1 + var6, var2 + var5, var3 + var7))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private void tryFall(int var1, int var2, int var3, int var4) {
      int var5 = this.getBlock(var1, var2 - 1, var3);
      if (var5 != -1) {
         if (!fallPassable(var5)) {
            this.addEvent(var1, var2, var3, 0);
         } else {
            this.setBlock(var1, var2, var3, 0, true);
            this.setBlock(var1, var2 - 1, var3, var4, true);
            this.addEvent(var1, var2 - 1, var3, 0);
            this.scheduleSupportCheck(var1, var2 - 1, var3, 2);
            this.scheduleSupportCheck(var1, var2 + 1, var3, 3);
         }
      }
   }

   private void crumbleLog(int var1, int var2, int var3) {
      int var0id = this.getBlock(var1, var2, var3);
      this.setBlock(var1, var2, var3, 0, true);
      this.addEvent(var1, var2, var3, 3);
      // v5.8 FALLING ANIMATION: the trunk segment becomes a real falling-block
      // entity (interpolated mesh, physics, lands and re-seats) instead of
      // silently popping out of existence.
      if (this.fallingSpawner != null && var0id > 0) {
         this.fallingSpawner.spawn(var1, var2, var3, var0id);
      }
      this.scheduleSupportCheck(var1, var2 + 1, var3, 3);
      this.scheduleSupportCheck(var1 + 1, var2, var3, 5);
      this.scheduleSupportCheck(var1 - 1, var2, var3, 5);
      this.scheduleSupportCheck(var1, var2, var3 + 1, 5);
      this.scheduleSupportCheck(var1, var2, var3 - 1, 5);

      for (int var4 = -2; var4 <= 2; var4++) {
         for (int var5 = -1; var5 <= 3; var5++) {
            for (int var6 = -2; var6 <= 2; var6++) {
               if ((var4 != 0 || var5 != 0 || var6 != 0) && isLeaf(this.getBlock(var1 + var4, var2 + var5, var3 + var6))) {
                  this.scheduleSupportCheck(var1 + var4, var2 + var5, var3 + var6, 8 + (int)(Math.abs(hash2(var1 + var4, var3 + var6)) * 30.0));
               }
            }
         }
      }
   }

   private void decayLeaf(int var1, int var2, int var3) {
      this.setBlock(var1, var2, var3, 0, true);
      this.addEvent(var1, var2, var3, 1);
      this.scheduleSupportCheck(var1 + 1, var2, var3, 4);
      this.scheduleSupportCheck(var1 - 1, var2, var3, 4);
      this.scheduleSupportCheck(var1, var2, var3 + 1, 4);
      this.scheduleSupportCheck(var1, var2, var3 - 1, 4);
      this.scheduleSupportCheck(var1, var2 + 1, var3, 6);
   }

   private void popBlock(int var1, int var2, int var3) {
      this.setBlock(var1, var2, var3, 0, true);
      this.addEvent(var1, var2, var3, 2);
   }

   private void addEvent(int var1, int var2, int var3, int var4) {
      if (this.events.size() < 256) {
         this.events.add(new int[]{var1, var2, var3, var4});
      }
   }

   // v6 GC pass: drainEvents rotates two reusable buffers (was a fresh
   // ArrayList copy per tick). Audit: Main drains once per tick and fully
   // consumes the list before the next drain, so double-buffering is safe.
   private final ArrayList<int[]> eventBufA = new ArrayList<>();
   private final ArrayList<int[]> eventBufB = new ArrayList<>();
   private boolean eventFlip;

   public List<int[]> drainEvents() {
      if (this.events.isEmpty()) {
         return List.of();
      } else {
         ArrayList<int[]> var1 = this.eventFlip ? this.eventBufA : this.eventBufB;
         this.eventFlip = !this.eventFlip;
         var1.clear();
         var1.addAll(this.events);
         this.events.clear();
         return var1;
      }
   }

   public int topAt(int var1, int var2) {
      Chunk var3 = this.chunkAt(var1, var2);
      return var3 == null ? -1 : var3.heightAt(var1 & 15, var2 & 15);
   }

   public static final class DensityField {
      public static double density(BlockView var0, double var1, double var3, double var5) {
         return bf.world.DensityField.density(var0, var1, var3, var5);
      }

      public static double[] grad(BlockView var0, double var1, double var3, double var5) {
         return bf.world.DensityField.grad(var0, var1, var3, var5);
      }

      public static boolean densitySolid(BlockView var0, int var1, int var2, int var3) {
         return bf.world.DensityField.densitySolid(var0, var1, var2, var3);
      }
   }
}
