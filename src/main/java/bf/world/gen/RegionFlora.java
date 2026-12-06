package bf.world.gen;

import bf.gfx.DesignBridge;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.WorldGen;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v5.8 REGION NATURE SYSTEM - the per-region flora plan (worldgen/region_flora.json).
 *
 * V5.9 CANON REWIRE (Master Stratum Reconciliation Map):
 *  - Every stratum now spawns its exact canonical species: 6 tree families x
 *    4 bent sizes with the canon -3/2 self-thinning size cohorts (_s 45% as a
 *    2-4 m boxmodel PROP, _m 35% structure 7-10 m, _l 15% structure 13-17 m,
 *    _xl 5% structure 22-32 m), the 22 flora/calciform/litho/anomaly ground
 *    species (28 _2/_3 boxmodel variants + structure litho formations), and
 *    the special kelp understory.
 *  - Ground species are stamped as the generic flora_prop carrier block (id
 *    241); the 6-bit shape variant selects the species boxmodel (Renderer
 *    kitModelKey resolves DesignBridge.FLORA_PROP_MODELS[variant]).
 *  - The Under-Shelf band (Y < 55, any stratum) swaps to its own pool:
 *    conduit stranglers, wall-graft listeners, mycelium columns, arc ferns.
 *  - Stratum 5 (Rift) is Post-1.0: its plan carries "postRelease": true and is
 *    skipped entirely in the 1.0 build, so no rift species leaks into pools.
 *  - Species anchors are excluded from T1-T4 structure footprints plus a
 *    1-column transition ring around every reservation.
 */
public final class RegionFlora {
   private static final int FLORA_SALT = 517823;
   private static final int GROUND_SALT = 770017;
   private final WorldGen gen;
   private final StructureLoader structures;
   private final Map<Integer, Plan> plans = new HashMap<>();
   private final Map<String, Override> overrides = new HashMap<>();
   private final List<double[]> sectorRanges = new ArrayList<>();
   private final List<String> sectorIds = new ArrayList<>();
   private long stamped;
   private long propStamped;

   public RegionFlora(WorldGen var1, StructureLoader var2) {
      this.gen = var1;
      this.structures = var2;
      this.load();
   }

   private void load() {
      String var1 = null;

      try {
         Path var2 = Path.of("worldgen", "region_flora.json");
         if (Files.exists(var2)) {
            var1 = Files.readString(var2);
         }
      } catch (Exception var17) {
      }

      if (var1 == null) {
         try (InputStream var3 = RegionFlora.class.getResourceAsStream("/worldgen/region_flora.json")) {
            if (var3 != null) {
               var1 = new String(var3.readAllBytes(), StandardCharsets.UTF_8);
            }
         } catch (Exception var16) {
         }
      }

      if (var1 == null) {
         System.err.println("[region-flora] no region_flora.json found - region flora disabled");
      } else {
         try {
            JsonObject var18 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
            this.loadSectors();
            JsonArray var4 = var18.getAsJsonArray("strata");

            for (JsonElement var5 : var4) {
               JsonObject var6 = var5.getAsJsonObject();
               Plan var7 = new Plan();
               var7.stratum = var6.get("stratum").getAsInt();
               var7.name = var6.has("name") ? var6.get("name").getAsString() : ("Stratum " + var7.stratum);
               var7.density = var6.has("density") ? var6.get("density").getAsFloat() : 1.0F;
               var7.canopy = this.readEntries(var6.getAsJsonArray("canopy"));
               if (var6.has("litho")) {
                  var7.litho = this.readEntries(var6.getAsJsonArray("litho"));
               }

               var7.lithoChance = var6.has("lithoChance") ? var6.get("lithoChance").getAsFloat() : 0.0F;
               if (var6.has("groundcover")) {
                  var7.groundcover = this.readEntries(var6.getAsJsonArray("groundcover"));
                  var7.groundcoverDensity = var6.has("groundcoverDensity") ? var6.get("groundcoverDensity").getAsFloat() : 3.0F;
               }

               if (var6.has("underShelf")) {
                  var7.underShelf = this.readEntries(var6.getAsJsonArray("underShelf"));
                  var7.underShelfY = var6.has("underShelfY") ? var6.get("underShelfY").getAsInt() : 55;
               }

               var7.postRelease = var6.has("postRelease") && var6.get("postRelease").getAsBoolean();
               if (var7.postRelease) {
                  System.out.println("[region-flora] stratum " + var7.stratum + " (" + var7.name + ") is POST-1.0 - plan gated off");
               }

               this.plans.put(var7.stratum, var7);
            }

            if (var18.has("sectorOverrides")) {
               for (JsonElement var8 : var18.getAsJsonArray("sectorOverrides")) {
                  JsonObject var9 = var8.getAsJsonObject();
                  Override var10 = new Override();
                  var10.densityMul = var9.has("densityMul") ? var9.get("densityMul").getAsFloat() : 1.0F;
                  var10.lithoChanceMul = var9.has("lithoChanceMul") ? var9.get("lithoChanceMul").getAsFloat() : 1.0F;
                  if (var9.has("canopyAdd")) {
                     var10.canopyAdd = this.readEntries(var9.getAsJsonArray("canopyAdd"));
                  }

                  this.overrides.put(var9.get("sector").getAsString(), var10);
               }
            }

            System.out.println(
               "[region-flora] "
                  + this.plans.size()
                  + " stratum plans, "
                  + this.overrides.size()
                  + " sector overrides, "
                  + this.sectorIds.size()
                  + " sectors resolved"
            );
         } catch (Exception var15) {
            System.err.println("[region-flora] failed to parse region_flora.json: " + var15);
         }
      }
   }

   private void loadSectors() {
      String var1 = null;

      try {
         Path var2 = Path.of("worldgen", "sectors.json");
         if (Files.exists(var2)) {
            var1 = Files.readString(var2);
         }
      } catch (Exception var9) {
      }

      if (var1 == null) {
         try (InputStream var3 = RegionFlora.class.getResourceAsStream("/worldgen/sectors.json")) {
            if (var3 != null) {
               var1 = new String(var3.readAllBytes(), StandardCharsets.UTF_8);
            }
         } catch (Exception var8) {
         }
      }

      if (var1 != null) {
         try {
            JsonObject var10 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);

            for (JsonElement var4 : var10.getAsJsonArray("sectors")) {
               JsonObject var5 = var4.getAsJsonObject();
               JsonArray var6 = var5.getAsJsonArray("thetaDeg");
               this.sectorIds.add(var5.get("id").getAsString());
               this.sectorRanges.add(new double[]{(double)var6.get(0).getAsFloat(), (double)var6.get(1).getAsFloat(), (double)var5.get("stratum").getAsInt()});
            }
         } catch (Exception var7) {
         }
      }
   }

   private List<Entry> readEntries(JsonArray var1) {
      ArrayList var2 = new ArrayList();

      for (JsonElement var3 : var1) {
         JsonObject var4 = var3.getAsJsonObject();
         Entry var5 = new Entry();
         var5.key = var4.get("key").getAsString();
         var5.weight = var4.has("weight") ? var4.get("weight").getAsInt() : 1;
         var2.add(var5);
      }

      return var2;
   }

   public boolean hasPlan(int var1) {
      Plan var2 = this.plans.get(var1);
      return var2 != null && !var2.postRelease;
   }

   public int planCount() {
      return this.plans.size();
   }

   public long stamped() {
      return this.stamped;
   }

   public long propStamped() {
      return this.propStamped;
   }

   private String sectorAt(int var1, int var2, int var3) {
      double var4 = Math.toDegrees(Math.atan2((double)var2, (double)var1));
      if (var4 < 0.0) {
         var4 += 360.0;
      }

      for (int var6 = 0; var6 < this.sectorRanges.size(); var6++) {
         double[] var7 = this.sectorRanges.get(var6);
         if ((int)var7[2] == var1 && var4 >= var7[0] && var4 < var7[1]) {
            return this.sectorIds.get(var6);
         }
      }

      return null;
   }

   /** Stamps this chunk's region flora. Called from WorldGen.decorate AFTER
    * landmarks/ruins/camps (so their reservations are known).
    *
    * Placement is deterministic per (chunk, index) AND spacing-checked: the
    * 3x3 neighbourhood's placements are regenerated in a fixed order and
    * accepted greedily with a minimum anchor distance, so overlapping trees
    * never carve each other's trunks (the v5.8 "floating trunk" bug) and every
    * chunk independently computes the IDENTICAL accepted set. */
   public void decorate(Chunk var1) {
      int var2 = this.gen.getStratumAt(var1.cx * 16 + 8, var1.cz * 16 + 8);
      Plan var3 = this.plans.get(var2);
      if (var3 != null && !var3.postRelease) {
         String var4 = this.sectorAt(var2, var1.cx * 16 + 8, var1.cz * 16 + 8);
         Override var5 = var4 != null ? this.overrides.get(var4) : null;
         float var6 = var3.density * (var5 != null ? var5.densityMul : 1.0F);
         float var7 = var3.lithoChance * (var5 != null ? var5.lithoChanceMul : 1.0F);
         ArrayList<int[]> var8 = new ArrayList<>();
         ArrayList<Entry> var9 = new ArrayList<>();

         for (int var10 = -1; var10 <= 1; var10++) {
            for (int var11 = -1; var11 <= 1; var11++) {
               int var12 = var1.cx + var10;
               int var13 = var1.cz + var11;
               Rng var14 = Rng.seed2(this.gen.seed(), FLORA_SALT, var12, var13);
               int var15 = (int)var6;
               if (var14.nextFloat() < var6 - (float)var15) {
                  var15++;
               }

               for (int var16 = 0; var16 < var15; var16++) {
                  int var17x = var12 * 16 + var14.nextInt(16);
                  int var17z = var13 * 16 + var14.nextInt(16);
                  // V5.9: position first, then the pool - the Under-Shelf band
                  // (Y < 55) swaps to its own species list before picking.
                  Entry var17 = this.pickPoolEntry(var3, var17x, var17z, var5, var14);
                  if (var17 != null) {
                     var8.add(new int[]{var17x, var17z});
                     var9.add(var17);
                  }
               }

               if (var3.litho != null && !var3.litho.isEmpty() && var14.chance(var7)) {
                  Entry var18 = this.pickLitho(var3, var14);
                  if (var18 != null) {
                     var8.add(new int[]{var12 * 16 + var14.nextInt(16), var13 * 16 + var14.nextInt(16)});
                     var9.add(var18);
                  }
               }
            }
         }

         for (int var19 = 0; var19 < var8.size(); var19++) {
            int[] var20 = var8.get(var19);
            boolean var21 = true;

            for (int var22 = 0; var22 < var19; var22++) {
               int[] var23 = var8.get(var22);
               if (Math.abs(var20[0] - var23[0]) < 14 && Math.abs(var20[1] - var23[1]) < 14) {
                  var21 = false;
                  break;
               }
            }

            if (var21) {
               this.stampOne(var1, var9.get(var19), var20[0], var20[1]);
            }
         }

         this.decorateGroundcover(var1, var3);
      }
   }

   /** v5.9.1 DEBUG PROVENANCE anchor: one accepted flora/litho anchor. */
   public static final class Anchor {
      public final int x;
      public final int z;
      public final String key;

      Anchor(int var1, int var2, String var3) {
         this.x = var1;
         this.z = var2;
         this.key = var3;
      }
   }

   /** v5.9.1 DEBUG PROVENANCE: deterministic recompute of the canopy candidate
    * set for the chunk containing (x,z), answering "which JSON model stamped
    * the block at (x,y,z)?" for the hover debug tag. Replicates decorate()'s
    * exact rng stream + greedy spacing filter + stampOne's accept/reject rules
    * so the answer matches what actually stamped. Returns the entry key or null. */
   public String provenanceAt(int var1, int var2, int var3) {
      Anchor[] var4 = this.acceptedAnchorsNear(Math.floorDiv(var1, 16), Math.floorDiv(var3, 16));

      for (Anchor var5 : var4) {
         if (this.anchorCovers(var5, var1, var2, var3)) {
            return var5.key;
         }
      }

      return null;
   }

   /** v5.9.1 DEBUG PROVENANCE: nearest accepted flora anchor to (x,z) within
    * maxDist blocks - powers the "NEARBY:" proximity debug line. Returns
    * "KEY (+Dm)" or null. */
   public String nearestAnchorTag(int var1, int var2, int var3) {
      Anchor[] var4 = this.acceptedAnchorsNear(Math.floorDiv(var1, 16), Math.floorDiv(var2, 16));
      String var5 = null;
      double var6 = (double)var3;

      for (Anchor var9 : var4) {
         double var10 = Math.hypot((double)var9.x - (double)var1, (double)var9.z - (double)var2);
         if (var10 < var6) {
            var6 = var10;
            var5 = var9.key;
         }
      }

      return var5 != null ? var5 + " (+" + (int)var6 + "m)" : null;
   }

   /** Recompute the accepted anchor set for the 3x3 chunk neighborhood around
    * chunk (cx,cz): the same candidate stream decorate() uses, the same greedy
    * Chebyshev-14 spacing filter and the same stampOne rejects. */
   private Anchor[] acceptedAnchorsNear(int var1, int var2) {
      int varStratum = this.gen.getStratumAt(var1 * 16 + 8, var2 * 16 + 8);
      Plan var3 = this.plans.get(varStratum);
      if (var3 == null || var3.postRelease) {
         return new Anchor[0];
      } else {
         String var4 = this.sectorAt(varStratum, var1 * 16 + 8, var2 * 16 + 8);
         Override var5 = var4 != null ? this.overrides.get(var4) : null;
         float var6 = var3.density * (var5 != null ? var5.densityMul : 1.0F);
         float var7 = var3.lithoChance * (var5 != null ? var5.lithoChanceMul : 1.0F);
         ArrayList<int[]> var8 = new ArrayList<>();
         ArrayList<Entry> var9 = new ArrayList<>();

         for (int var10 = -1; var10 <= 1; var10++) {
            for (int var11 = -1; var11 <= 1; var11++) {
               int var12 = var1 + var10;
               int var13 = var2 + var11;
               Rng var14 = Rng.seed2(this.gen.seed(), FLORA_SALT, var12, var13);
               int var15 = (int)var6;
               if (var14.nextFloat() < var6 - (float)var15) {
                  var15++;
               }

               for (int var16 = 0; var16 < var15; var16++) {
                  int var17x = var12 * 16 + var14.nextInt(16);
                  int var17z = var13 * 16 + var14.nextInt(16);
                  Entry var17 = this.pickPoolEntry(var3, var17x, var17z, var5, var14);
                  if (var17 != null) {
                     var8.add(new int[]{var17x, var17z});
                     var9.add(var17);
                  }
               }

               if (var3.litho != null && !var3.litho.isEmpty() && var14.chance(var7)) {
                  Entry var18 = this.pickLitho(var3, var14);
                  if (var18 != null) {
                     var8.add(new int[]{var12 * 16 + var14.nextInt(16), var13 * 16 + var14.nextInt(16)});
                     var9.add(var18);
                  }
               }
            }
         }

         ArrayList<Anchor> var19 = new ArrayList<>();

         for (int var20 = 0; var20 < var8.size(); var20++) {
            int[] var21 = var8.get(var20);
            boolean var22 = true;

            for (int var23 = 0; var23 < var20; var23++) {
               int[] var24 = var8.get(var23);
               if (Math.abs(var21[0] - var24[0]) < 14 && Math.abs(var21[1] - var24[1]) < 14) {
                  var22 = false;
                  break;
               }
            }

            if (var22
               && !this.gen.reservedAt(var21[0], var21[1])
               && !this.gen.reservedAt(var21[0] + 1, var21[1])
               && !this.gen.reservedAt(var21[0] - 1, var21[1])
               && !this.gen.reservedAt(var21[0], var21[1] + 1)
               && !this.gen.reservedAt(var21[0], var21[1] - 1)) {
               int var25 = this.gen.heightAt(var21[0], var21[1]) + 1;
               if (var25 > 2 && var25 < 244) {
                  var19.add(new Anchor(var21[0], var21[1], var9.get(var20).key));
               }
            }
         }

         return var19.toArray(new Anchor[0]);
      }
   }

   /** Does the accepted anchor place structure geometry covering world cell
    * (x,y,z)? Applies stampOne's exact footprint math (footprint-max anchor,
    * cliff reject) so rejected candidates never mislabel. */
   private boolean anchorCovers(Anchor var1, int var2, int var3, int var4) {
      if (var1.key.equals("special:kelp_cluster")) {
         return Math.abs(var2 - var1.x) <= 1 && Math.abs(var4 - var1.z) <= 1;
      } else {
         StructureLoader.Landmark var5 = this.structures != null ? this.structures.get(var1.key) : null;
         if (var5 == null) {
            return Math.abs(var2 - var1.x) <= 1 && Math.abs(var4 - var1.z) <= 1;
         } else {
            int var6 = var1.x - var5.w / 2;
            int var7 = var1.z - var5.d / 2;
            if (var2 < var6 || var2 >= var6 + var5.w || var4 < var7 || var4 >= var7 + var5.d) {
               return false;
            } else {
               int var8min = Integer.MAX_VALUE;
               int var9max = Integer.MIN_VALUE;
               int[][] var10pts = new int[][]{
                  {var1.x, var1.z}, {var6, var7}, {var6 + var5.w - 1, var7}, {var6, var7 + var5.d - 1}, {var6 + var5.w - 1, var7 + var5.d - 1}
               };

               for (int[] var11pts : var10pts) {
                  int var12h = this.gen.heightAt(var11pts[0], var11pts[1]);
                  var8min = Math.min(var8min, var12h);
                  var9max = Math.max(var9max, var12h);
               }

               if (var9max - var8min > 12) {
                  return false;
               } else {
                  int var13 = var9max + 1;
                  return var3 >= var13 - 2 && var3 <= var13 + var5.h + 6;
               }
            }
         }
      }
   }

   /** V5.9 UNDERSTORY PASS (canon Pass 6): per-chunk ground species stamped as
    * flora_prop carrier blocks (single cell, no cross-chunk footprint needed).
    * Uses its own salt so the canopy rng stream stays bit-identical to v5.8. */
   private void decorateGroundcover(Chunk var1, Plan var2) {
      if (var2.groundcover != null && !var2.groundcover.isEmpty()) {
         Rng var3 = Rng.seed2(this.gen.seed(), GROUND_SALT, var1.cx, var1.cz);
         int var4 = (int)var2.groundcoverDensity;
         if (var3.nextFloat() < var2.groundcoverDensity - (float)var4) {
            var4++;
         }

         ArrayList<int[]> var5 = new ArrayList<>();

         for (int var6 = 0; var6 < var4; var6++) {
            int var7 = var3.nextInt(16);
            int var8 = var3.nextInt(16);
            boolean var9 = false;

            for (int[] var10 : var5) {
               if (Math.abs(var10[0] - var7) < 3 && Math.abs(var10[1] - var8) < 3) {
                  var9 = true;
                  break;
               }
            }

            if (!var9) {
               var5.add(new int[]{var7, var8});
            }
         }

         for (int[] var11 : var5) {
            int var12 = var1.cx * 16 + var11[0];
            int var13 = var1.cz * 16 + var11[1];
            Entry var14 = this.pickUnderShelfOrGround(var2, var12, var13, var3);
            if (var14 != null) {
               this.stampOne(var1, var14, var12, var13);
            }
         }
      }
   }

   private Entry pickPoolEntry(Plan var1, int var2, int var3, Override var4, Rng var5) {
      List<Entry> var6 = this.activePool(var1, var2, var3);
      return this.pickWeighted(var6, var4 != null && var4.canopyAdd != null && var6 == var1.canopy ? var4.canopyAdd : null, var5, var6.isEmpty() ? null : var6.get(0));
   }

   private Entry pickUnderShelfOrGround(Plan var1, int var2, int var3, Rng var4) {
      List<Entry> var5 = this.activePool(var1, var2, var3);
      if (var5 != var1.groundcover && var1.groundcover != null && !var1.groundcover.isEmpty()) {
         var5 = var1.groundcover;
      }

      return this.pickWeighted(var5, null, var4, var5.isEmpty() ? null : var5.get(0));
   }

   /** The Under-Shelf band (Y < underShelfY) swaps to the underShelf pool. */
   private List<Entry> activePool(Plan var1, int var2, int var3) {
      if (var1.underShelf != null && !var1.underShelf.isEmpty()) {
         int var4 = this.gen.heightAt(var2, var3) + 1;
         if (var4 < var1.underShelfY) {
            return var1.underShelf;
         }
      }

      return var1.canopy;
   }

   private Entry pickWeighted(List<Entry> var1, List<Entry> var2, Rng var3, Entry var4) {
      int var5 = 0;

      for (Entry var6 : var1) {
         var5 += var6.weight;
      }

      if (var2 != null) {
         for (Entry var7 : var2) {
            var5 += var7.weight;
         }
      }

      if (var5 <= 0) {
         return var4;
      } else {
         int var8 = var3.nextInt(var5);
         int var9 = 0;

         for (Entry var10 : var1) {
            var9 += var10.weight;
            if (var8 < var9) {
               return var10;
            }
         }

         if (var2 != null) {
            for (Entry var11 : var2) {
               var9 += var11.weight;
               if (var8 < var9) {
                  return var11;
               }
            }
         }

         return var4;
      }
   }

   private Entry pickLitho(Plan var1, Rng var2) {
      int var3 = 0;

      for (Entry var4 : var1.litho) {
         var3 += var4.weight;
      }

      int var5 = var2.nextInt(var3);
      int var6 = 0;

      for (Entry var7 : var1.litho) {
         var6 += var7.weight;
         if (var5 < var6) {
            return var7;
         }
      }

      return var1.litho.get(0);
   }

   private void stampOne(Chunk var1, Entry var5, int var6, int var7) {
      if (var5 == null) {
         return;
      }

      if (this.gen.reservedAt(var6, var7)) {
         return;
      }

      // V5.9: 1-column transition ring - species anchors keep one clear column
      // around every T1-T4 structure reservation.
      if (this.gen.reservedAt(var6 + 1, var7) || this.gen.reservedAt(var6 - 1, var7) || this.gen.reservedAt(var6, var7 + 1) || this.gen.reservedAt(var6, var7 - 1)) {
         return;
      }

      // STRATA 1.0 FRACTIONAL-ANCHOR FIX: gen.heightAt ROUNDS the fractional
      // terrain height, so on every column with frac >= 4/8 it returns one
      // cell too high and the ground check below rejected ~5/8 of all ground
      // species ("no natural generation"). The anchor is now floor-exact:
      // first air cell above the fractional surface block.
      int var8 = (int)Math.floor(this.gen.exactHeightAt(var6, var7)) + 1;
      if (var8 <= 2 || var8 >= 244) {
         return;
      }

      if (var5.key.equals("special:kelp_cluster")) {
         int var15 = var6 - var1.cx * 16;
         int var16 = var7 - var1.cz * 16;
         if (var15 >= 0 && var15 <= 15 && var16 >= 0 && var16 <= 15) {
            int var17 = var8;

            while (var17 < 250 && var1.getBlock(var15, var17, var16) == 9) {
               var17++;
            }

            this.gen.stampKelpAt(var1, var6, var7, var17);
         }
      } else {
         StructureLoader.Landmark var9 = this.structures != null ? this.structures.get(var5.key) : null;
         if (var9 != null) {
            int var10 = var6 - var9.w / 2;
            int var11 = var7 - var9.d / 2;
            if (var10 < var1.cx * 16 + 16 && var10 + var9.w > var1.cx * 16 && var11 < var1.cz * 16 + 16 && var11 + var9.d > var1.cz * 16) {
               // v5.9.1 TERRAIN LAW: trees ADAPT to the ground instead of the
               // ground being padded under them. The anchor sits at the HIGHEST
               // surface column of the footprint, so the trunk base is always
               // grounded (never floats) and the tree simply grows out of the
               // hill it finds - no pillars, no clearing, no carving. Absurd
               // placements (cliff walls taller than 12) are still skipped.
               int var12min = Integer.MAX_VALUE;
               int var13max = Integer.MIN_VALUE;
               int[][] var14pts = new int[][]{
                  {var6, var7}, {var10, var11}, {var10 + var9.w - 1, var11}, {var10, var11 + var9.d - 1}, {var10 + var9.w - 1, var11 + var9.d - 1}
               };

               for (int[] var15pts : var14pts) {
                  int var16h = (int)Math.floor(this.gen.exactHeightAt(var15pts[0], var15pts[1]));
                  var12min = Math.min(var12min, var16h);
                  var13max = Math.max(var13max, var16h);
               }

               if (var13max - var12min > 12) {
                  return;
               }

               // v5.9.1: anchor at the FOOTPRINT MAX so every trunk column is
               // grounded on natural terrain (terrain never changes for trees).
               this.structures.stampFlora(var9, var1, var10, var13max + 1, var11);
               this.stamped++;
            }
         } else {
            // V5.9: no structure with this key - it is a GROUND SPECIES carried
            // by the flora_prop block: resolve the species boxmodel (exact key
            // or _2/_3 variant), stamp the carrier with the variant in its
            // 6-bit shape slot, and root it to the surface below.
            String var10m = this.propModelKey(var5.key, var6, var7);
            int var11v = var10m != null ? DesignBridge.floraPropVariant(var10m) : -1;
            int var12l = var6 - var1.cx * 16;
            int var13l = var7 - var1.cz * 16;
            if (var11v >= 0 && var12l >= 0 && var12l <= 15 && var13l >= 0 && var13l <= 15) {
               int var14b = var1.getBlock(var12l, var8 - 1, var13l);
               if (var14b != 0 && var14b != 9 && var1.getBlock(var12l, var8, var13l) == 0) {
                  var1.setBlockRaw(var12l, var8, var13l, bf.game.Blocks.FLORA_PROP);
                  var1.setShape(var12l, var8, var13l, var11v << 6);
                  this.propStamped++;
               }
            }
         }
      }
   }

   /** Resolve a plan species key to a flora prop model: the exact key (saplings
    * like tree_sluice_cedar_s) or the _2/_3 ground variants of the species
    * (picked deterministically from the anchor column so all chunks agree). */
   private String propModelKey(String var1, int var2, int var3) {
      if (DesignBridge.floraPropVariant(var1) >= 0) {
         return var1;
      } else {
         String var4 = (var2 + var3 & 1) == 0 ? "_2" : "_3";
         String var5 = var4.equals("_2") ? "_3" : "_2";
         if (DesignBridge.floraPropVariant(var1 + var4) >= 0) {
            return var1 + var4;
         } else {
            return DesignBridge.floraPropVariant(var1 + var5) >= 0 ? var1 + var5 : null;
         }
      }
   }

   private static final class Entry {
      String key;
      int weight;
   }

   private static final class Plan {
      int stratum;
      String name;
      float density;
      List<Entry> canopy = new ArrayList<>();
      List<Entry> litho;
      float lithoChance;
      List<Entry> groundcover;
      float groundcoverDensity = 3.0F;
      List<Entry> underShelf;
      int underShelfY = 55;
      boolean postRelease;
   }

   private static final class Override {
      float densityMul = 1.0F;
      float lithoChanceMul = 1.0F;
      List<Entry> canopyAdd;
   }
}
