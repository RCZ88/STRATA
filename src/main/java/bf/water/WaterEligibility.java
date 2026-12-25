package bf.water;

import bf.world.BlockView;

/**
 * R32 (regression D, the "every surface is one ocean" root cause): the
 * per-water-body ELIGIBILITY MASK. Before this, water.vert applied the world
 * Gerstner field (and, on the no-field path, the region curl) to EVERY water
 * vertex - a 1-block puddle heaved like the open ocean. This class classifies
 * each liquid surface cell into one of five behavioural states
 *
 *   FLAT (0)     - isolated cells / tiny puddles: ZERO geometric displacement
 *   RIPPLING (1) - ponds + small enclosed pools: normal-map ripple only
 *   FLOWING (2)  - rivers / streams / waterfall faces: flow shimmer, no swell
 *   SWELL (3)    - fetch-eligible open water: full Gerstner displacement
 *   BREAKING (4) - swell shoaling into shallow water: foam-boosted swell
 *
 * and derives a smooth geometric weight geoWeight in [0, 1] from
 *   fetch        (how far open water reaches, 4..8 m ramp)
 *   shoreline    (0 at the bank, full 4 m offshore - shoreline locking)
 *   depth        (no displacement under 1 m, full at 3 m)
 * so shorelines weld to the terrain and puddles never move.
 *
 * CHUNK-BORDER DETERMINISM (the R21 crack law): every probe is capped at
 * PROBE_CAP = 8 blocks, well inside the Mesher's 3x3 MeshSnapshot margin
 * (+/-16), so the SAME world cell evaluates bit-identically no matter which
 * adjacent chunk's mesh build asks. Corners average the 4 touching cells and
 * force 0 whenever any of them is solid, so a vertex shared by two chunks
 * carries the same weight on both sides - the surface can never crack.
 *
 * Law 7 (zero-allocation hot paths): the mesher calls this per liquid cell;
 * the per-cell results are memoised in a thread-local primitive open-addressing
 * table (no boxing, no records) that resets when the build moves to a new
 * chunk. The linear probes are early-exit; a fully open body costs 8 probes
 * per direction (64 gets/cell worst case, an array lookup each).
 */
public final class WaterEligibility {
   public static final int STATE_FLAT = 0;
   public static final int STATE_RIPPLING = 1;
   public static final int STATE_FLOWING = 2;
   public static final int STATE_SWELL = 3;
   public static final int STATE_BREAKING = 4;

   // ---- tunables (1 block = 1.0 m) --------------------------------------
   // FLAT below this connected-area estimate (m^2): a 3x3 puddle is ~7.
   public static final float MIN_AREA_FLAT = 16.0F;
   // open-all-round bodies (every probe hit the cap) are treated as at least
   // this area so big lakes classify SWELL even though the 8 m probe cannot
   // measure their true extent.
   public static final float OPEN_AREA_FLOOR = 512.0F;
   // fetch ramp for the geometric weight: < 4 m open water = no geo waves.
   public static final float FETCH_GEO_MIN = 4.0F;
   public static final float FETCH_GEO_FULL = 8.0F;
   // shoreline damping window: geoWeight = 0 at the bank, 1 at 4 m offshore.
   public static final float SHORE_DAMP_FULL = 4.0F;
   // depth ramp: shallow water cannot carry swell without z-fighting banks.
   public static final float DEPTH_GEO_MIN = 1.0F;
   public static final float DEPTH_GEO_FULL = 3.0F;
   // a body shallower than this with live fetch is shoaling (BREAKING).
   public static final float BREAKING_DEPTH = 2.2F;
   // the CA flow-gradient magnitude (level-steps per block) that makes a
   // river: anything above this flows and never takes ocean swell.
   public static final float FLOW_SPEED_THRESH = 0.25F;
   // the depth probe + open-water probe cap (see the determinism note above).
   public static final int PROBE_CAP = 8;
   // sector area weight: 8 rays of pi/4 each cover the full circle.
   private static final float SECTOR = 0.3926991F; // pi/8

   private static final int MISS = Integer.MIN_VALUE;

   // the packed per-cell value: state | geoMilli | depth (see encode/decode)
   private static final int STATE_BITS = 3;
   private static final int GEO_BITS = 14;
   private static final int DEPTH_BITS = 8;

   private static final int[][] DIRS = new int[][]{
      {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
   };

   // ---- thread-local memo (primitive open addressing; zero boxing) -------
   private static final ThreadLocal<CellCache> CACHE = new ThreadLocal<CellCache>() {
      @Override
      protected CellCache initialValue() {
         return new CellCache();
      }
   };

   static final class CellCache {
      long[] keys = new long[1024];
      int[] vals = new int[1024];
      int mask = 1023;
      int size = 0;
      int chunkX = Integer.MIN_VALUE;
      int chunkZ = Integer.MIN_VALUE;

      CellCache() {
         java.util.Arrays.fill(this.vals, MISS);
      }

      void clear() {
         java.util.Arrays.fill(this.vals, MISS);
         this.size = 0;
      }

      int get(long key) {
         int idx = (int)(key & this.mask) & this.mask;
         while (true) {
            int v = this.vals[idx];
            if (v == MISS) {
               return MISS;
            }
            if (this.keys[idx] == key) {
               return v;
            }
            idx = (idx + 1) & this.mask;
         }
      }

      void put(long key, int val) {
         if ((this.size + 1) * 4 > this.mask * 3) { // 75% load
            this.grow();
         }
         int idx = (int)(key & this.mask) & this.mask;
         while (this.vals[idx] != MISS && this.keys[idx] != key) {
            idx = (idx + 1) & this.mask;
         }
         if (this.vals[idx] == MISS) {
            this.size++;
         }
         this.keys[idx] = key;
         this.vals[idx] = val;
      }

      private void grow() {
         long[] oldK = this.keys;
         int[] oldV = this.vals;
         int n = (this.mask + 1) << 1;
         this.keys = new long[n];
         this.vals = new int[n];
         this.mask = n - 1;
         java.util.Arrays.fill(this.vals, MISS);
         for (int i = 0; i < oldV.length; i++) {
            if (oldV[i] != MISS) {
               int idx = (int)(oldK[i] & this.mask) & this.mask;
               while (this.vals[idx] != MISS) {
                  idx = (idx + 1) & this.mask;
               }
               this.keys[idx] = oldK[i];
               this.vals[idx] = oldV[i];
            }
         }
      }
   }

   private WaterEligibility() {
   }

   // ---- packed value encode/decode ---------------------------------------
   static long key(int x, int y, int z) {
      return ((long)(x & 0x1FFFFF) << 42) | ((long)(z & 0x1FFFFF) << 21) | (long)(y & 0x1FFFFF);
   }

   static int encode(int state, float geoWeight, int depth) {
      int geo = Math.round(clamp01(geoWeight) * 1000.0F);
      int d = Math.max(0, Math.min(255, depth));
      return (state & 7) | (geo << STATE_BITS) | (d << (STATE_BITS + GEO_BITS));
   }

   public static int stateOf(int packed) {
      return packed & 7;
   }

   public static float geoWeightOf(int packed) {
      return (float)((packed >>> STATE_BITS) & ((1 << GEO_BITS) - 1)) / 1000.0F;
   }

   public static int depthOf(int packed) {
      return (packed >>> (STATE_BITS + GEO_BITS)) & ((1 << DEPTH_BITS) - 1);
   }

   // -----------------------------------------------------------------------
   // the per-cell classification (mesh-time; snapshot-bounded, deterministic)
   // -----------------------------------------------------------------------

   /**
    * Full classification of the liquid surface cell (wx, wy, wz) of body
    * liquidId. Returns the packed mask; memoised per chunk build. The flow
    * gradient is computed HERE from the BlockView (a pure port of
    * Mesher.neighborLevel - the same rule WaterRuntime mirrors) so every
    * evaluation of a cell - its own quad, a neighbour's corner average, or
    * the adjacent chunk's build - sees the identical value (the crack law).
    */
   public static int cellMask(BlockView view, int wx, int wy, int wz, int liquidId) {
      CellCache cache = CACHE.get();
      int cx = wx >> 4;
      int cz = wz >> 4;
      if (cx != cache.chunkX || cz != cache.chunkZ) {
         cache.clear();
         cache.chunkX = cx;
         cache.chunkZ = cz;
      }
      long k = key(wx, wy, wz);
      int hit = cache.get(k);
      if (hit != MISS) {
         return hit;
      }
      int packed = evaluate(view, wx, wy, wz, liquidId);
      cache.put(k, packed);
      return packed;
   }

   /** The uncached evaluation (also the headless-testable seam). */
   public static int evaluate(BlockView view, int wx, int wy, int wz, int liquidId) {
      float gradMag = flowGradient(view, wx, wy, wz, liquidId);
      // 1. flowing first: a river/waterfall body never takes ocean swell.
      //    A spill edge (air below + a live gradient toward the drop) counts
      //    as falling even when the source cell itself is level-full.
      boolean liquidBelow = view.getBlock(wx, wy - 1, wz) == liquidId;
      boolean fall = !liquidBelow && gradMag > 0.05F;
      boolean flowing = gradMag >= FLOW_SPEED_THRESH || fall;
      if (flowing) {
         return encode(STATE_FLOWING, 0.0F, probeDepth(view, wx, wy, wz, liquidId));
      }

      // 2. depth (meters; capped for perf - only the 1..3 m ramp matters).
      int depth = probeDepth(view, wx, wy, wz, liquidId);

      // 3. the 8-ray open-water probe: distance to the first non-liquid cell
      //    per direction, capped at PROBE_CAP (the snapshot determinism law).
      float minShore = PROBE_CAP;
      float maxFetch = 0.0F;
      float areaEst = 0.0F;
      boolean openAllRound = true;
      for (int di = 0; di < 8; di++) {
         int dx = DIRS[di][0];
         int dz = DIRS[di][1];
         float stepLen = (dx != 0 && dz != 0) ? 1.4142135F : 1.0F;
         float dist = 0.0F;
         for (int s = 1; s <= PROBE_CAP; s++) {
            if (view.getBlock(wx + dx * s, wy, wz + dz * s) != liquidId) {
               break;
            }
            dist = s * stepLen;
         }
         if (dist < minShore) {
            minShore = dist;
         }
         if (dist > maxFetch) {
            maxFetch = dist;
         }
         if (dist < PROBE_CAP * stepLen - 0.01F) {
            openAllRound = false;
         }
         areaEst += SECTOR * dist * dist;
      }
      if (openAllRound) {
         // the probe cannot see far enough to measure this body - it is at
         // least this big (interior cells of any lake/ocean).
         areaEst = OPEN_AREA_FLOOR;
      }

      // 4. the smooth geometric weight (fetch x shoreline x depth).
      float fetchW = smoothstep(FETCH_GEO_MIN, FETCH_GEO_FULL, maxFetch);
      float shoreW = smoothstep(0.0F, SHORE_DAMP_FULL, minShore);
      float depthW = smoothstep(DEPTH_GEO_MIN, DEPTH_GEO_FULL, (float)depth);
      float geo = fetchW * shoreW * depthW;

      // 5. the state label (frag path selection; geometry already smooth).
      int state;
      if (geo > 0.04F && areaEst >= OPEN_AREA_FLOOR * 0.5F || openAllRound && geo > 0.04F) {
         state = depth < BREAKING_DEPTH && fetchW > 0.25F ? STATE_BREAKING : STATE_SWELL;
      } else if (areaEst >= MIN_AREA_FLAT) {
         state = STATE_RIPPLING;
      } else {
         state = STATE_FLAT;
      }
      return encode(state, state >= STATE_SWELL ? geo : 0.0F, depth);
   }

   /**
    * The corner rule (crack law): a shared corner vertex takes the AVERAGE of
    * the 4 cells touching it, forced to 0 whenever ANY of them is not the
    * same liquid - so every shoreline vertex welds to the bank and adjacent
    * chunks emit bit-identical weights on their shared edge.
    */
   public static float cornerGeo(BlockView view, int cornerX, int wy, int cornerZ, int liquidId) {
      float sum = 0.0F;
      int count = 0;
      for (int dx = -1; dx <= 0; dx++) {
         for (int dz = -1; dz <= 0; dz++) {
            int x = cornerX + dx;
            int z = cornerZ + dz;
            if (view.getBlock(x, wy, z) == liquidId) {
               int m = cellMask(view, x, wy, z, liquidId);
               sum += geoWeightOf(m);
               count++;
            } else {
               return 0.0F;
            }
         }
      }
      return count > 0 ? sum / (float)count : 0.0F;
   }

   /**
    * The corner state: the MAX state of the 4 touching liquid cells (the
    * strongest behaviour the corner participates in; interpolated across the
    * quad by the rasteriser). Solid neighbours do NOT force FLAT here - the
    * geo weight already locked displacement to 0 and the waterline state
    * still needs SWELL/BREAKING for the shore-foam gate.
    */
   public static float cornerState(BlockView view, int cornerX, int wy, int cornerZ, int liquidId) {
      int max = STATE_FLAT;
      for (int dx = -1; dx <= 0; dx++) {
         for (int dz = -1; dz <= 0; dz++) {
            int x = cornerX + dx;
            int z = cornerZ + dz;
            if (view.getBlock(x, wy, z) == liquidId) {
               int s = stateOf(cellMask(view, x, wy, z, liquidId));
               if (s > max) {
                  max = s;
               }
            }
         }
      }
      return (float)max;
   }

   private static int probeDepth(BlockView view, int wx, int wy, int wz, int liquidId) {
      int d = 0;
      while (d < PROBE_CAP && view.getBlock(wx, wy - d, wz) == liquidId) {
         d++;
      }
      return d;
   }

   /**
    * The CA flow-gradient magnitude at (wx, wy, wz) - a PURE PORT of
    * Mesher.neighborLevel's rule (same-liquid neighbour -> its level, a
    * solid/occluding wall -> the cell's own level, else 0), computed from
    * the same snapshot so the mesher, the corner rule and every adjacent
    * chunk's build all agree bit-exactly. Returns level-steps per block
    * (the RAW gradient length before the mesher's unit clamp).
    */
   static float flowGradient(BlockView view, int wx, int wy, int wz, int liquidId) {
      int own = view.getFlowAt(wx, wy, wz);
      if (own <= 0) {
         own = 8;
      }
      float dx = neighborLevel(view, wx - 1, wy, wz, liquidId, own)
            - neighborLevel(view, wx + 1, wy, wz, liquidId, own);
      float dz = neighborLevel(view, wx, wy, wz - 1, liquidId, own)
            - neighborLevel(view, wx, wy, wz + 1, liquidId, own);
      return (float)Math.sqrt((double)(dx * dx + dz * dz));
   }

   private static float neighborLevel(BlockView view, int x, int y, int z, int liquidId, int own) {
      int b = view.getBlock(x, y, z);
      if (b == liquidId) {
         int f = view.getFlowAt(x, y, z);
         return f <= 0 ? 8.0F : (float)f;
      }
      // b <= 0 (air / unknown out-of-snapshot) reads as open drain; any
      // positive non-liquid block that is not replaceable is a wall.
      return b > 0 && (!bf.game.Blocks.replaceable(b) || bf.game.Blocks.liquid(b)) ? (float)own : 0.0F;
   }

   // -----------------------------------------------------------------------
   // the pure classification seam (headless-testable without a BlockView)
   // -----------------------------------------------------------------------

   /**
    * The pure decision kernel, factored out so the headless battery can pin
    * the exact state/weight mapping on synthetic geometry: given the probed
    * open-water metrics, returns the packed mask.
    */
   public static int classify(float areaEst, boolean openAllRound, float maxFetch,
         float minShore, int depth, float gradMag, boolean fall) {
      if (gradMag >= FLOW_SPEED_THRESH || fall) {
         return encode(STATE_FLOWING, 0.0F, depth);
      }
      float fetchW = smoothstep(FETCH_GEO_MIN, FETCH_GEO_FULL, maxFetch);
      float shoreW = smoothstep(0.0F, SHORE_DAMP_FULL, minShore);
      float depthW = smoothstep(DEPTH_GEO_MIN, DEPTH_GEO_FULL, (float)depth);
      float geo = fetchW * shoreW * depthW;
      float area = openAllRound ? OPEN_AREA_FLOOR : areaEst;
      int state;
      if (area >= OPEN_AREA_FLOOR * 0.5F && geo > 0.04F) {
         state = depth < BREAKING_DEPTH && fetchW > 0.25F ? STATE_BREAKING : STATE_SWELL;
      } else if (area >= MIN_AREA_FLAT) {
         state = STATE_RIPPLING;
      } else {
         state = STATE_FLAT;
      }
      return encode(state, state >= STATE_SWELL ? geo : 0.0F, depth);
   }

   // ---- math ------------------------------------------------------------
   static float clamp01(float v) {
      return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = clamp01((x - e0) / (e1 - e0));
      return t * t * (3.0F - 2.0F * t);
   }
}
