package bf.world;

/**
 * R33C (docs/R33B_ENGINE_ROUND_DESIGN.md section 3): the rain WETNESS system.
 *
 * The operator directive: rain must WET the world - darkened glossy surfaces,
 * realistic PUDDLES in the low ground, and the water itself rippling under
 * raindrops. The R28 rain layer (procedural streaks + lens wetness) renders
 * the FALLING rain; this system renders the world's RESPONSE to it.
 *
 * Model (straight-down rain law, per column, zero heap churn):
 *   wet'     = clamp(wet + WET_RATE * rain * dt, 0, 1)      while raining
 *   wet'     = clamp(wet - DRY_RATE * dt, 0, 1)             while dry
 *   puddle   = wet^2 * isRunoffAccumulation(top vs 4-neighbors)
 * A column's surface is the heightmap top: rain lands there unless something
 * solid is above it - which cannot be, because the heightmap top IS the
 * highest solid in the column (canopy tops get wet; the ground under a
 * canopy stays dry through its own top not being the exposed surface).
 *
 * R37 PUDDLE SPARSITY (the operator's "wet system makes everything
 * transparent / research it properly before implementing" directive - see
 * docs/R37_WETNESS_RESEARCH.md, the physical model section):
 *   * a STRICT local minimum (top below ALL 4 neighbors) is a runoff basin -
 *     standing water pools there on ANY material once the ground saturates;
 *   * FLAT ties only sheet on IMPERMEABLE constructed surfaces (concrete,
 *     brick, metal - the asphalt-sheet look), and only at half depth (a
 *     thin film, not a pool);
 *   * natural terrain (grass/soil/sand/rock) INFILTRATES - a flat field
 *     never becomes one giant mirror again (the R33C tie-law turned every
 *     flat natural column in the world into a full-depth puddle, and the
 *     old shader fresnel made each one a 55-95% sky mirror viewed from
 *     above: the whole world up-facing turned into sky - reported as
 *     "everything transparent, see through the entire world");
 *   * a column with any UNLOADED neighbor is disqualified (no false
 *     puddles ringing the loaded frontier).
 *
 * Consumers: Renderer.uWetTex (chunk.farg wet darkening + puddle mirror +
 * rain ripples), water.frag uRain ripples, all gated by the
 * graphics.rainWetness settings row and the BF_WET_OFF kill switch.
 *
 * Pinned headlessly by R33CChecks: accumulation/drying laws, the local-
 * minimum puddle law, the byte encoding, and the dirty-mark propagation.
 */
public final class WetnessSystem {

   /** Saturation time at full rain: ~12 s (authored). */
   public static final float WET_RATE_PER_SEC = 1.0F / 12.0F;
   /** Full dry-down time: ~90 s (puddles outlast the shower, then vanish). */
   public static final float DRY_RATE_PER_SEC = 1.0F / 90.0F;
   /** R37: a flat-tie sheet is HALF-depth water (a film on an impermeable
    * slab), never a pooled basin. */
   public static final float SHEET_DEPTH = 0.5F;
   /** R37: the missing-neighbor sentinel (disqualifies frontier columns). */
   private static final int MISSING_NEIGHBOR = Integer.MIN_VALUE;

   /** Kill switch (design doc rollback law). */
   public static final boolean DISABLED =
       "1".equals(System.getenv("BF_WET_OFF"))
       || "true".equals(System.getProperty("strata.wet.off"));

   /** Live settings gate (set by the frame loop from graphics.rainWetness). */
   public volatile boolean enabled = true;

   private final World world;
   private final ChunkManager chunks;
   /** sim-tick accumulator (ChunkManager.update runs per frame). */
   private float tickAccumMs;

   public WetnessSystem(World world, ChunkManager chunks) {
      this.world = world;
      this.chunks = chunks;
   }

   /** Called from ChunkManager.update (any frame cadence); steps the sim at
    * 20 TPS internally so the wet laws are tick-exact regardless of fps. */
   public void update(float frameDtMs) {
      if (DISABLED) {
         return;
      }
      // Live settings gate (graphics.rainWetness) - the SAME row the
      // renderer's uWetOn uniform reads, so the CPU sim and the shader
      // agree every frame.
      this.enabled = bf.gfx.Settings.get().bool("rainWetness", true);
      if (!this.enabled) {
         return;
      }
      this.tickAccumMs += frameDtMs;
      while (this.tickAccumMs >= 50.0F) {
         this.tickAccumMs -= 50.0F;
         this.tick();
      }
   }

   /** One 20 TPS wetness step over every loaded chunk. */
   public void tick() {
      float rain = this.world.weather.rainAmount();
      float dWet = WET_RATE_PER_SEC * rain * 0.05F;
      float dDry = DRY_RATE_PER_SEC * 0.05F;

      for (Chunk c : this.world.map.values()) {
         boolean changed = false;
         for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
               int ci = z << 4 | x;
               if (c.height[ci] <= 0) {
                  // no solid surface in this column: nothing to wet
                  if (c.wet[ci] != 0 || c.wetF[ci] != 0.0F) {
                     c.wet[ci] = 0;
                     c.puddle[ci] = 0;
                     c.wetF[ci] = 0.0F;
                     changed = true;
                  }
                  continue;
               }
               float wet = c.wetF[ci];
               wet = rain > 0.01F
                   ? Math.min(1.0F, wet + dWet)
                   : Math.max(0.0F, wet - dDry);
               c.wetF[ci] = wet;
               byte w = (byte) (wet * 255.0F);
               if (w != c.wet[ci]) {
                  c.wet[ci] = w;
                  changed = true;
               }
               // R37 puddle law: strict-minimum basins pool; impermeable
               // ties sheet at half depth; natural ground infiltrates; an
               // unloaded neighbor disqualifies the column (no frontier
               // puddles - the old MAX_VALUE 'higher ground' stand-in made
               // every loaded-edge column a full-depth tie winner).
               float pud;
               if (wet > 0.05F) {
                  int wx = c.cx * 16 + x;
                  int wz = c.cz * 16 + z;
                  int top = c.height[ci];
                  int n1 = this.topAt(wx + 1, wz);
                  int n2 = this.topAt(wx - 1, wz);
                  int n3 = this.topAt(wx, wz + 1);
                  int n4 = this.topAt(wx, wz - 1);
                  if (n1 == MISSING_NEIGHBOR || n2 == MISSING_NEIGHBOR
                      || n3 == MISSING_NEIGHBOR || n4 == MISSING_NEIGHBOR) {
                     pud = 0.0F;
                  } else if (top < n1 && top < n2 && top < n3 && top < n4) {
                     pud = wet * wet;                       // a dip: water pools
                  } else if (top == n1 && top == n2 && top == n3 && top == n4
                      && this.surfaceImpermeable(wx, top, wz)) {
                     pud = wet * wet * SHEET_DEPTH;          // a film on concrete
                  } else {
                     pud = 0.0F;                             // runoff / infiltration
                  }
               } else {
                  pud = 0.0F;
               }
               byte p = (byte) (pud * 255.0F);
               if (p != c.puddle[ci]) {
                  c.puddle[ci] = p;
                  changed = true;
               }
            }
         }
         if (changed) {
            // the wet bytes ride the EXISTING region-dirty path: the Ticket-5
            // subregion grant re-copies the chunk (col/vox/lit + the wet RG
            // columns) at <= 4 chunks/frame - never a full-volume upload.
            this.chunks.markWetDirty(c);
         }
      }
   }

   /** The highest solid column top at world (wx, wz); MISSING_NEIGHBOR when
    * the neighbor chunk is not loaded (the column is disqualified from
    * puddling - the old Integer.MAX_VALUE stand-in made every frontier
    * column a tie winner). */
   private int topAt(int wx, int wz) {
      Chunk c = this.world.chunk(wx >> 4, wz >> 4);
      return c == null ? MISSING_NEIGHBOR : c.height[(wz & 15) << 4 | (wx & 15)];
   }

   /** R37: is the surface block at this column top an IMPERMEABLE
    * constructed material (concrete/brick/metal - terrainClass R)? Natural
    * ground (N) and surface-attached plants (S) infiltrate: no sheet. */
   private boolean surfaceImpermeable(int wx, int top, int wz) {
      int id = this.world.getBlock(wx, top - 1, wz);
      return bf.game.Blocks.isRigid(id);
   }
}
