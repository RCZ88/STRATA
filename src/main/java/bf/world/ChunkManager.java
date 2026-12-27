package bf.world;

import bf.debug.PerfTrace;
import bf.gfx.Renderer;
import bf.world.save.SaveManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class ChunkManager {
   private final World world;
   private final Renderer renderer;
   private final SaveManager save;
   private int radius;
   private final ConcurrentLinkedQueue<MeshResult> finished = new ConcurrentLinkedQueue<>();
   private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
   private ExecutorService mesherPool;
   private final AtomicInteger poolThreadNo = new AtomicInteger();
   public static final int SNAPSHOT_POOL_SIZE = 16;
   private final ConcurrentLinkedQueue<MeshSnapshot> snapshotPool = new ConcurrentLinkedQueue<>();
   private final AtomicInteger snapshotsLeased = new AtomicInteger();
   public int diagPoolHits;
   public int diagPoolMisses;
   private static final long UPLOAD_BUDGET_NS = 2000000L;
   public int diagSubmitted;
   public int diagUploaded;
   public int diagDropped;
   public final boolean syncMeshing;
   private volatile boolean asyncGen;
   private ExecutorService genPool;
   private final Set<Long> genInFlight = ConcurrentHashMap.newKeySet();
   private final AtomicInteger genThreadNo = new AtomicInteger();
   public int diagGenTerrain;
   public int diagGenDecorated;
   private int lastCx = Integer.MAX_VALUE;
   private int lastCz = Integer.MAX_VALUE;
   // R33C: the rain-wetness system (owned here because the dirty marks need
   // the renderer; headless constructions pass renderer == null and the
   // marks no-op while the wet laws still simulate for the battery).
   private final WetnessSystem wetness;
   private long wetnessLastNs;
   // v6 GC pass: reused per-frame scan lists, cached spiral (rebuilt only when
   // the radius changes; absolute coords refreshed in place), hoisted
   // comparators, and a free-memory guard for new gen/mesh job submissions.
   private final ArrayList<Chunk> evictCandidates = new ArrayList<>();
   private final ArrayList<Chunk> meshScan = new ArrayList<>();
   private ArrayList<int[]> spiralCache;
   private int spiralRadius = -1;
   private static final Comparator<int[]> SPIRAL_ORDER = Comparator.comparingInt(var0 -> var0[2]);
   private final Comparator<Chunk> evictOrder = Comparator.comparingLong(var2 -> (long)(-Math.abs(var2.cx - this.lastCx) - Math.abs(var2.cz - this.lastCz)));
   private final Comparator<Chunk> meshOrder = Comparator.comparingLong(var2 -> (long)(Math.abs(var2.cx - this.lastCx) + Math.abs(var2.cz - this.lastCz)));
   private boolean memguardActive;

   public void enableAsyncGen() {
      this.asyncGen = true;
      this.ensureGenPool();
   }

   public boolean asyncGen() {
      return this.asyncGen;
   }

   public int pendingGenJobs() {
      return this.genInFlight.size();
   }

   private void ensureGenPool() {
      if (this.asyncGen && this.genPool == null) {
         int var1 = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1));
         this.genPool = Executors.newFixedThreadPool(var1, var1x -> {
            Thread var2 = new Thread(var1x, "strata-gen-" + this.genThreadNo.incrementAndGet());
            var2.setDaemon(true);
            var2.setPriority(4);
            return var2;
         });
         System.out.println("[gen] async generation pool ready (" + var1 + " thread" + (var1 == 1 ? "" : "s") + ")");
      }
   }

   // v6 GC pass: skip NEW job submissions when free heap headroom (max - used)
   // falls below 15% of max; resume above 20% (hysteresis). In-flight jobs
   // always finish; the loading loop retries the same chunks next frame.
   private boolean memguardOn() {
      Runtime var1 = Runtime.getRuntime();
      long var2 = var1.maxMemory() - (var1.totalMemory() - var1.freeMemory());
      long var4 = var1.maxMemory();
      if (!this.memguardActive) {
         if (var4 > 0L && var2 < var4 * 15L / 100L) {
            this.memguardActive = true;
            System.err.println("[memguard] low heap headroom (free " + var2 + "/" + var4 + ") - deferring new gen/mesh jobs");
         }
      } else if (var2 > var4 * 20L / 100L) {
         this.memguardActive = false;
         System.err.println("[memguard] heap headroom recovered (free " + var2 + "/" + var4 + ") - resuming gen/mesh jobs");
      }

      return this.memguardActive;
   }

   private void submitTerrainTask(int var1, int var2) {
      if (this.memguardOn()) {
         return;
      }

      long var3 = Chunk.key(var1, var2);
      if (this.world.map.get(var3) == null) {
         if (this.genInFlight.add(var3)) {
            this.ensureGenPool();
            this.genPool.submit(() -> {
               try {
                  if (this.world.map.get(var3) == null) {
                     Chunk var5 = new Chunk(var1, var2);
                     this.world.gen.generateTerrain(var5);
                     if (this.world.savedChunks != null) {
                        synchronized (this.world.savedChunks) {
                           byte[] var7 = this.world.savedChunks.remove(var3);
                           if (var7 != null) {
                              this.world.applySavedImage(var5, var7);
                           }
                        }
                     }

                     if (this.world.savedExtras != null) {
                        synchronized (this.world.savedExtras) {
                           SaveManager.ChunkExtras var20 = this.world.savedExtras.remove(var3);
                           if (var20 != null) {
                              this.world.ghosts.restoreChunk(var5, var20.placed, var20.ghosts);
                              if (var20.shapeData != null) {
                                 var5.shapeData = var20.shapeData;
                              }

                              if (var20.fracHeight != null) {
                                 var5.fracHeight = var20.fracHeight;
                              }
                           }
                        }
                     }

                     this.world.map.put(var3, var5);
                     this.diagGenTerrain++;
                     return;
                  }
               } catch (Throwable var17) {
                  System.err.println("[gen] terrain task failed for " + var1 + "," + var2 + ": " + var17);
                  return;
               } finally {
                  this.genInFlight.remove(var3);
               }
            });
         }
      }
   }

   private void submitDecorateTask(Chunk var1) {
      if (this.memguardOn()) {
         return;
      }

      long var2 = Chunk.key(var1.cx, var1.cz);
      if (var1.stage == Chunk.Stage.TERRAIN) {
         for (int var4 = -1; var4 <= 1; var4++) {
            for (int var5 = -1; var5 <= 1; var5++) {
               if ((var4 != 0 || var5 != 0) && this.world.chunk(var1.cx + var4, var1.cz + var5) == null) {
                  return;
               }
            }
         }

         if (this.genInFlight.add(var2)) {
            this.ensureGenPool();
            this.genPool.submit(() -> {
               try {
                  Chunk var4x = this.world.map.get(var2);
                  if (var4x != null && var4x.stage == Chunk.Stage.TERRAIN) {
                     synchronized (this.world.genLock) {
                        this.world.gen.decorate(var4x);
                        this.world.wakeGeneratedWater(var4x, true);
                     }

                     // R38: initLightLock (NOT lightLock) - the lock split
                     // keeps the relight queue uncontended while preserving
                     // the initLight <-> relightCell exclusion.
                     synchronized (this.world.initLightLock) {
                        this.world.initLight(var4x);
                     }
                     // R38 (holes, stage #4): a chunk that reaches LIT after a
                     // region anchor move was NEVER GI-uploaded - its
                     // vox/lit/col texels stayed at the previous anchor's
                     // stale bytes (chunk-aligned gray/black patches on lit
                     // terrain). Every LIT transition now marks regionDirty so
                     // the bounded slab path ships it.
                     if (this.renderer != null) {
                        this.renderer.markRegionDirty(var2);
                     }

                     this.diagGenDecorated++;
                     return;
                  }
               } catch (Throwable var15) {
                  System.err.println("[gen] decorate task failed for " + var1.cx + "," + var1.cz + ": " + var15);
                  return;
               } finally {
                  this.genInFlight.remove(var2);
               }
            });
         }
      }
   }

   private void submitLightTask(Chunk var1) {
      if (this.memguardOn()) {
         return;
      }

      long var2 = Chunk.key(var1.cx, var1.cz);
      if (var1.stage == Chunk.Stage.DECORATED) {
         if (this.genInFlight.add(var2)) {
            this.ensureGenPool();
            this.genPool.submit(() -> {
               try {
                  Chunk var4 = this.world.map.get(var2);
                  if (var4 != null && var4.stage == Chunk.Stage.DECORATED) {
                     // R38: initLightLock (NOT lightLock) - see the split note
                     // in submitDecorateTask.
                     synchronized (this.world.initLightLock) {
                        this.world.initLight(var4);
                     }
                     // R38 (holes, stage #4): every LIT transition enters the
                     // GI slab queue (late-loaded chunks were never shipped).
                     if (this.renderer != null) {
                        this.renderer.markRegionDirty(var2);
                     }

                     this.diagGenDecorated++;
                     return;
                  }
               } catch (Throwable var12) {
                  System.err.println("[gen] light task failed for " + var1.cx + "," + var1.cz + ": " + var12);
                  return;
               } finally {
                  this.genInFlight.remove(var2);
               }
            });
         }
      }
   }

   public ChunkManager(World var1, Renderer var2, int var3) {
      this(var1, var2, var3, null, false);
   }

   public ChunkManager(World var1, Renderer var2, int var3, SaveManager var4) {
      this(var1, var2, var3, var4, false);
   }

   public ChunkManager(World var1, Renderer var2, int var3, SaveManager var4, boolean var5) {
      this.world = var1;
      this.renderer = var2;
      this.radius = var3;
      this.save = var4;
      this.syncMeshing = var5;
      this.wetness = new WetnessSystem(var1, this);
      this.wetnessLastNs = System.nanoTime();
   }

   public ChunkManager(World var1, int var2) {
      this(var1, null, var2, null, false);
   }

   private void ensurePool() {
      if (!this.syncMeshing && this.mesherPool == null) {
         int var1 = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1));
         this.mesherPool = Executors.newFixedThreadPool(var1, var1x -> {
            Thread var2 = new Thread(var1x, "strata-mesher-" + this.poolThreadNo.incrementAndGet());
            var2.setDaemon(true);
            var2.setPriority(4);
            return var2;
         });
         System.out.println("[mesher] async pool ready (" + var1 + " thread" + (var1 == 1 ? "" : "s") + ")");
      }
   }

   private MeshSnapshot leaseSnapshot(Chunk var1) {
      MeshSnapshot var2 = this.snapshotPool.poll();
      if (var2 != null) {
         this.diagPoolHits++;
         return var2.refill(this.world, var1);
      } else {
         this.diagPoolMisses++;
         this.snapshotsLeased.incrementAndGet();
         return MeshSnapshot.of(this.world, var1);
      }
   }

   private void releaseSnapshot(MeshSnapshot var1) {
      if (this.snapshotPool.size() < 16) {
         this.snapshotPool.add(var1);
      } else {
         this.snapshotsLeased.decrementAndGet();
      }
   }

   public int pooledSnapshots() {
      return this.snapshotPool.size();
   }

   private void submitMesh(Chunk var1) {
      if (this.memguardOn()) {
         return;
      }

      long var2 = Chunk.key(var1.cx, var1.cz);
      if (this.inFlight.add(var2)) {
         this.ensurePool();
         PerfTrace.enter(5);
         MeshSnapshot var4 = this.leaseSnapshot(var1);
         PerfTrace.exit(5);
         Chunk var5 = var4.centerChunk();
         if (this.syncMeshing) {
            Mesher.Buf[] var6 = Mesher.buildBlock(var4, var5);
            if (this.renderer != null) {
               this.renderer.uploadBuffers(var2, var1, var6, this.world);
            } else {
               this.markMeshed(var1);
            }

            Mesher.releaseBufs(var6);
            this.inFlight.remove(var2);
            this.diagSubmitted++;
            this.releaseSnapshot(var4);
         } else {
            this.diagSubmitted++;
            this.mesherPool.submit(() -> {
               try {
                  Mesher.Buf[] var6x = Mesher.buildBlock(var4, var5);
                  this.finished.add(new MeshResult(var2, var1, var6x));
               } catch (Throwable var10) {
                  System.err.println("[mesher] job failed for chunk " + var1.cx + "," + var1.cz + ": " + var10);
                  this.inFlight.remove(var2);
               } finally {
                  this.releaseSnapshot(var4);
               }
            });
         }
      }
   }

   private void markMeshed(Chunk var1) {
      var1.meshDirty = false;
      var1.stage = Chunk.Stage.MESHED;
   }

   private void drainFinished() {
      if (!this.finished.isEmpty()) {
         // R21 FRAME-DROP FIX: 2.0 ms -> 1.25 ms per frame AND a hard cap of 3
         // uploads per frame. A single large chunk upload can itself cost over
         // a millisecond; the old time-only check let a burst land 4-6 heavy
         // uploads in one frame right after crossing a chunk border - the
         // "random frame drop while walking". Ready meshes simply wait a frame.
         long var1 = System.nanoTime() + 1250000L;
         int uploadsThisFrame = 0;
         PerfTrace.enter(6);

         MeshResult var3;
         while ((var3 = this.finished.poll()) != null && uploadsThisFrame < 3) {
            this.inFlight.remove(var3.key);
            this.diagUploaded++;
            uploadsThisFrame++;
            Chunk var4 = this.world.map.get(var3.key);
            if (var4 != null && var4 == var3.chunk) {
               if (this.renderer != null) {
                  this.renderer.uploadBuffers(var3.key, var3.chunk, var3.bufs, this.world);
               } else {
                  this.markMeshed(var3.chunk);
               }

               Mesher.releaseBufs(var3.bufs);
               if (System.nanoTime() >= var1) {
                  break;
               }
            } else {
               this.diagDropped++;
               Mesher.releaseBufs(var3.bufs);
            }
         }

         PerfTrace.exit(6);
      }
   }

   /** R33C: a chunk's wet/puddle bytes changed - the re-copy rides the
    * existing region-dirty path (Ticket-5 grant, <= 4 chunks/frame). */
   public void markWetDirty(Chunk var1) {
      if (this.renderer != null) {
         this.renderer.markRegionDirty(Chunk.key(var1.cx, var1.cz));
      }
   }

   /** R33C: the wetness system (settings gate + battery probe access). */
   public WetnessSystem wetness() {
      return this.wetness;
   }

   public void setRadius(int var1) {
      this.radius = Math.max(2, Math.min(32, var1)); // v5.6.1: cap raised 16 -> 32
      ArrayList<Long> var2 = new ArrayList();

      for (Chunk var4 : this.world.map.values()) {
         if (Math.max(Math.abs(var4.cx - this.lastCx), Math.abs(var4.cz - this.lastCz)) > this.radius + 2) {
            var2.add(Chunk.key(var4.cx, var4.cz));
         }
      }

      for (Long var7 : var2) {
         Chunk var5 = this.world.map.remove(var7);
         if (var5 != null) {
            var5.unloaded = true; // v5.7 P0.5: invalidate chunk-memo entries
            if (this.save != null) {
               this.save.saveIfModified(var5);
            }

            if (this.renderer != null) {
               this.renderer.deleteChunk(var5);
            }

            // v5.6: forget the scan state so the chunk's machines re-register when it reloads
            if (this.world.electrical != null) {
               this.world.electrical.onChunkUnloaded(var5.cx, var5.cz);
            }
         }
      }
   }

   public int radius() {
      return this.radius;
   }

   private Chunk createChunk(int var1, int var2) {
      Chunk var3 = new Chunk(var1, var2);
      this.world.gen.generateTerrain(var3);
      if (this.world.savedChunks != null) {
         byte[] var4 = this.world.savedChunks.remove(Chunk.key(var1, var2));
         if (var4 != null) {
            this.world.applySavedImage(var3, var4);
         }
      }

      if (this.world.savedExtras != null) {
         SaveManager.ChunkExtras var5 = this.world.savedExtras.remove(Chunk.key(var1, var2));
         if (var5 != null) {
            this.world.ghosts.restoreChunk(var3, var5.placed, var5.ghosts);
            if (var5.shapeData != null) {
               var3.shapeData = var5.shapeData;
            }

            if (var5.fracHeight != null) {
               var3.fracHeight = var5.fracHeight;
            }
         }
      }

      this.world.map.put(Chunk.key(var1, var2), var3);
      // v5.9.1 PHASE 1: legacy machines auto-upgrade to their canon IDs at Mk I
      // on chunk load (after the saved image applies, so old saves migrate too).
      if (this.world.electrical != null) {
         int var6 = LegacyMachineUpgrader.upgradeChunk(var3, this.world.electrical);
         if (var6 > 0) {
            System.out.println("[grid] legacy machines upgraded to canon ids in chunk " + var1 + "," + var2 + " (" + var6 + ")");
         }
      }

      return var3;
   }

   public void ensureSpawn() {
      for (int var1 = -1; var1 <= 1; var1++) {
         for (int var2 = -1; var2 <= 1; var2++) {
            Chunk var3 = this.world.chunk(var1, var2);
            if (var3 == null) {
               var3 = this.createChunk(var1, var2);
            }

            this.decorateAround(var1, var2);
            if (var3.stage == Chunk.Stage.DECORATED) {
               this.world.wakeGeneratedWater(var3, true);
            }

            if (var3.stage != Chunk.Stage.LIT && var3.stage.ordinal() < 3) {
               this.world.initLight(var3);
               // R39 (void-patch F3): this LIT path never marked the GI slot
               // dirty (unlike the three other LIT sites) - a chunk that lit
               // through ensureSpawn after its slot was swept-done kept the
               // sweep's stale bytes until the next region anchor move.
               if (this.renderer != null) {
                  this.renderer.markRegionDirty(Chunk.key(var3.cx, var3.cz));
               }
            }
         }
      }
   }

   public void ensureAreaLIT(int var1, int var2) {
      int var3 = Math.floorDiv(var1, 16);
      int var4 = Math.floorDiv(var2, 16);

      for (int var5 = -2; var5 <= 2; var5++) {
         for (int var6 = -2; var6 <= 2; var6++) {
            Chunk var7 = this.world.chunk(var3 + var5, var4 + var6);
            if (var7 == null) {
               var7 = this.createChunk(var3 + var5, var4 + var6);
            }

            this.decorateAround(var3 + var5, var4 + var6);
            if (var7.stage == Chunk.Stage.DECORATED) {
               this.world.wakeGeneratedWater(var7, true);
            }

            if (var7.stage != Chunk.Stage.LIT && var7.stage.ordinal() < 3) {
               this.world.initLight(var7);
               // R39 (void-patch F3): same markRegionDirty law as ensureSpawn.
               if (this.renderer != null) {
                  this.renderer.markRegionDirty(Chunk.key(var7.cx, var7.cz));
               }
            }
         }
      }
   }

   private void decorateAround(int var1, int var2) {
      Chunk var3 = this.world.chunk(var1, var2);
      if (var3 != null && var3.stage != Chunk.Stage.EMPTY) {
         for (int var4 = -1; var4 <= 1; var4++) {
            for (int var5 = -1; var5 <= 1; var5++) {
               Chunk var6 = this.world.chunk(var1 + var4, var2 + var5);
               if (var6 == null) {
                  this.createChunk(var1 + var4, var2 + var5);
               }
            }
         }

         if (var3.stage == Chunk.Stage.TERRAIN) {
            this.world.gen.decorate(var3);
            this.world.wakeGeneratedWater(var3, true);
         }
      }
   }

   public void update(double var1, double var3) {
      int var5 = Math.floorDiv((int)Math.floor(var1), 16);
      int var6 = Math.floorDiv((int)Math.floor(var3), 16);
      this.lastCx = var5;
      this.lastCz = var6;
      // R33C: step the wetness sim at wall-clock cadence (internally
      // tick-quantized to 20 TPS so the wet/dry laws are tick-exact).
      long varNow = System.nanoTime();
      float varDtMs = (varNow - this.wetnessLastNs) * 1.0E-6F;
      this.wetnessLastNs = varNow;
      this.wetness.update(Math.min(varDtMs, 250.0F));
      this.drainFinished();
      int evictTarget = (this.radius * 2 + 3) * (this.radius * 2 + 3) + 64;
      if (this.world.map.size() > evictTarget) {
         // v6 GC pass: reused candidate list; deeper backlog (target+32) gets a
         // bigger still-bounded per-frame eviction cap.
         ArrayList<Chunk> var7 = this.evictCandidates;
         var7.clear();

         for (Chunk var9 : this.world.map.values()) {
            if (Math.max(Math.abs(var9.cx - var5), Math.abs(var9.cz - var6)) > this.radius + 2) {
               var7.add(var9);
            }
         }

         var7.sort(this.evictOrder);
         int evictCap = this.world.map.size() > evictTarget + 32 ? 32 : 8;

         for (int var19 = 0; var19 < Math.min(evictCap, var7.size()); var19++) {
            Chunk var24 = var7.get(var19);
            this.world.map.remove(Chunk.key(var24.cx, var24.cz));
            var24.unloaded = true; // v5.7 P0.5: invalidate chunk-memo entries
            if (this.save != null) {
               this.save.saveIfModified(var24);
            }

            if (this.renderer != null) {
               this.renderer.deleteChunk(var24);
            }
         }
      }

      // v6 GC pass: spiral cached per radius (entries {absX, absZ, d2, dx, dz});
      // only the absolute coords are refreshed as the player crosses chunks.
      ArrayList<int[]> var18 = this.spiralCache;
      if (var18 == null || this.spiralRadius != this.radius) {
         this.spiralRadius = this.radius;
         var18 = new ArrayList<>();

         // R38 RIM LAW (holes, stage #1 "no chunk mesh was generated"): the
         // spiral used to stop at `radius`, so a rim chunk's out-of-spiral
         // neighbor was only ever TERRAIN - neighborsLit (which requires
         // all 8 >= LIT) failed FOREVER for the outermost ring and that ring
         // never meshed: a permanent circular see-through band at the load
         // boundary (~192 m under only ~62% fog). Generating/decorating/
         // lighting ONE extra ring (radius+1) meshes the whole old radius and
         // pushes the unmeshable boundary to the r+1 ring (~208 m, ~80%
         // fog); eviction stays at Chebyshev radius+2 so the extended spiral
         // still fits inside the eviction margin.
         int r38r = this.radius + 1;
         // R39 (void-patch F4): the spiral was a EUCLIDEAN disk while
         // meshing requires all 8 CHEBYSHEV neighbors LIT - chunk (6,6) was
         // inside the disk but its diagonal neighbor (7,7) was not, so the
         // diagonal chunks NEVER meshed: permanently unmeshed notches at
         // ~118-136 m, well inside the fog band. The full Chebyshev square at
         // radius+1 guarantees every chunk within radius r can satisfy
         // neighborsLit; eviction stays at Chebyshev radius+2 so it still fits.
         for (int var20 = -r38r; var20 <= r38r; var20++) {
            for (int var25 = -r38r; var25 <= r38r; var25++) {
               if (Math.abs(var20) <= r38r && Math.abs(var25) <= r38r) {
                  var18.add(new int[]{var5 + var20, var6 + var25, Math.max(Math.abs(var20), Math.abs(var25)) * Math.max(Math.abs(var20), Math.abs(var25)), var20, var25});
               }
            }
         }

         var18.sort(SPIRAL_ORDER);
         this.spiralCache = var18;
      } else {
         for (int[] var10 : var18) {
            var10[0] = var5 + var10[3];
            var10[1] = var6 + var10[4];
         }
      }

      if (this.asyncGen) {
         int var21 = 48;

         for (int[] var10 : var18) {
            int var11 = var10[0];
            int var12 = var10[1];
            Chunk var13 = this.world.chunk(var11, var12);
            if (var13 == null) {
               if (var21-- <= 0) {
                  break;
               }

               this.submitTerrainTask(var11, var12);
            } else if (var13.stage != Chunk.Stage.TERRAIN) {
               if (var13.stage == Chunk.Stage.DECORATED) {
                  if (var21-- <= 0) {
                     break;
                  }

                  this.submitLightTask(var13);
               }
            } else {
               if (var21-- <= 0) {
                  break;
               }

               for (int var14 = -1; var14 <= 1; var14++) {
                  for (int var15 = -1; var15 <= 1; var15++) {
                     if ((var14 != 0 || var15 != 0) && this.world.chunk(var11 + var14, var12 + var15) == null) {
                        this.submitTerrainTask(var11 + var14, var12 + var15);
                     }
                  }
               }

               this.submitDecorateTask(var13);
            }

            if (var13 != null && var13.stage == Chunk.Stage.LIT && var13.meshDirty && this.neighborsLit(var11, var12)) {
               this.submitMesh(var13);
            }
         }
      } else {
         long var22 = System.nanoTime() + 3000000L;
         long var27 = System.nanoTime() + 2000000L;
         int var31 = 0;

         for (int[] var36 : var18) {
            int var37 = var36[0];
            int var16 = var36[1];
            Chunk var17 = this.world.chunk(var37, var16);
            if (var17 == null) {
               if (System.nanoTime() >= var22 && var31 > 0) {
                  break;
               }

               PerfTrace.enter(3);
               this.createChunk(var37, var16);
               PerfTrace.exit(3);
               var31++;
            } else {
               if (var17.stage == Chunk.Stage.TERRAIN) {
                  if (System.nanoTime() >= var22 && var31 > 0) {
                     break;
                  }

                  PerfTrace.enter(3);
                  this.decorateAround(var37, var16);
                  PerfTrace.exit(3);
                  var31++;
               }

               if (var17.stage == Chunk.Stage.DECORATED) {
                  if (System.nanoTime() >= var27 && var31 > 0) {
                     break;
                  }

                  PerfTrace.enter(4);
                  this.world.initLight(var17);
                  PerfTrace.exit(4);
                  // R38: the sync path lights chunks too - same LIT -> GI
                  // slab law as the async workers.
                  if (this.renderer != null) {
                     this.renderer.markRegionDirty(Chunk.key(var37, var16));
                  }
                  var31++;
               }

               if (var17.stage == Chunk.Stage.LIT && var17.meshDirty && this.neighborsLit(var37, var16)) {
                  this.submitMesh(var17);
               }
            }
         }
      }

      long var23 = System.nanoTime() + 5000000L;
      ArrayList<Chunk> var28 = this.meshScan;
      var28.clear();

      for (Chunk var32 : this.world.map.values()) {
         if (var32.meshDirty
            && Math.max(Math.abs(var32.cx - var5), Math.abs(var32.cz - var6)) <= this.radius + 1
            && var32.stage.ordinal() >= Chunk.Stage.DECORATED.ordinal()) {
            var28.add(var32);
         }
      }

      var28.sort(this.meshOrder);
      int var30 = 8;

      for (Chunk var35 : var28) {
         if (var30-- <= 0 || System.nanoTime() >= var23) {
            break;
         }

         if (this.neighborsLit(var35.cx, var35.cz)) {
            this.submitMesh(var35);
         }
      }
   }

   private boolean neighborsLit(int var1, int var2) {
      for (int var3 = -1; var3 <= 1; var3++) {
         for (int var4 = -1; var4 <= 1; var4++) {
            Chunk var5 = this.world.chunk(var1 + var3, var2 + var4);
            if (var5 == null || var5.stage.ordinal() < Chunk.Stage.LIT.ordinal()) {
               return false;
            }
         }
      }

      return true;
   }

   public int pendingMeshJobs() {
      return this.inFlight.size();
   }

   public int pendingUploads() {
      return this.finished.size();
   }

   public int dirtyMeshCount() {
      int var1 = 0;

      for (Chunk var3 : this.world.map.values()) {
         if (var3.meshDirty) {
            var1++;
         }
      }

      return var1;
   }

   public int loadedChunks() {
      return this.world.map.size();
   }

   public void awaitMeshing() {
      if (this.asyncGen && this.genPool != null) {
         long var1 = System.currentTimeMillis();

         while (!this.genInFlight.isEmpty() && System.currentTimeMillis() - var1 < 15000L) {
            try {
               Thread.sleep(2L);
            } catch (InterruptedException var5) {
               Thread.currentThread().interrupt();
               break;
            }
         }
      }

      if (!this.syncMeshing) {
         long var6 = System.currentTimeMillis();

         while (!this.inFlight.isEmpty() && System.currentTimeMillis() - var6 < 5000L) {
            this.drainFinished();
            if (!this.inFlight.isEmpty()) {
               try {
                  Thread.sleep(2L);
               } catch (InterruptedException var4) {
                  Thread.currentThread().interrupt();
                  break;
               }
            }
         }

         this.drainFinished();
      }
   }

   public void shutdown() {
      if (this.save != null) {
         for (Chunk var2 : this.world.map.values()) {
            this.save.saveIfModified(var2);
         }
      }

      this.awaitMeshing();
      if (this.genPool != null) {
         this.genPool.shutdown();

         try {
            if (!this.genPool.awaitTermination(3L, TimeUnit.SECONDS)) {
               this.genPool.shutdownNow();
            }
         } catch (InterruptedException var4) {
            this.genPool.shutdownNow();
            Thread.currentThread().interrupt();
         }

         this.genPool = null;
      }

      if (this.mesherPool != null) {
         this.mesherPool.shutdown();

         try {
            if (!this.mesherPool.awaitTermination(3L, TimeUnit.SECONDS)) {
               this.mesherPool.shutdownNow();
            }
         } catch (InterruptedException var3) {
            this.mesherPool.shutdownNow();
            Thread.currentThread().interrupt();
         }

         this.mesherPool = null;
      }

      if (this.renderer != null) {
         for (Chunk var6 : this.world.map.values()) {
            this.renderer.deleteChunk(var6);
         }
      }
   }

   public static final class MeshResult {
      public final long key;
      public final Chunk chunk;
      public final Mesher.Buf[] bufs;

      MeshResult(long var1, Chunk var3, Mesher.Buf[] var4) {
         this.key = var1;
         this.chunk = var3;
         this.bufs = var4;
      }
   }
}
