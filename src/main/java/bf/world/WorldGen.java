package bf.world;

import bf.game.Blocks;
import bf.util.Noise;
import bf.util.Rng;
import bf.world.gen.CampSpawner;
import bf.world.gen.MacroPrefabStamper;
import bf.world.gen.MacroSiteRegistry;
import bf.world.gen.RuinGenerator;
import bf.world.gen.StarterMachineSpawner;
import bf.world.gen.StrataLayout;
import bf.world.gen.RegionFlora;
import bf.world.gen.StructureLoader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WorldGen {
   public RuinGenerator ruins;
   public StructureLoader landmarks;
   /** v5.8 REGION NATURE SYSTEM: per-stratum/sector flora plan (region_flora.json). */
   public RegionFlora regionFlora;
   public StrataLayout strata;
   public MacroSiteRegistry macroSites;
   public MacroPrefabStamper macroPrefabs;
   public CampSpawner campSpawner;
   public StarterMachineSpawner starterMachines;
   private WorldGen.WaterPlane waterPlane;
   public static final int SEA = 62;
   public static final int WORLD_BOTTOM = 0;
   public static final int DEEP_OCEAN = 0;
   public static final int OCEAN = 1;
   public static final int RIVER = 2;
   public static final int BEACH = 3;
   public static final int STONY_SHORE = 4;
   public static final int PLAINS = 5;
   public static final int FOREST = 6;
   public static final int BIRCH_FOREST = 7;
   public static final int TAIGA = 8;
   public static final int SNOWY_PLAINS = 9;
   public static final int DESERT = 10;
   public static final int BADLANDS = 11;
   public static final int SAVANNA = 12;
   public static final int SWAMP = 13;
   public static final int JUNGLE = 14;
   public static final int MOUNTAINS = 15;
   public static final int SNOWY_PEAKS = 16;
   public static final int CHERRY_GROVE = 17;
   public static final String[] NAMES = new String[]{
      "Deep Ocean",
      "Ocean",
      "River",
      "Beach",
      "Stony Shore",
      "Plains",
      "Forest",
      "Birch Forest",
      "Taiga",
      "Snowy Plains",
      "Desert",
      "Badlands",
      "Savanna",
      "Swamp",
      "Jungle",
      "Mountains",
      "Snowy Peaks",
      "Cherry Grove"
   };
   private final long seed;
   private final Noise nCont;
   private final Noise nEros;
   private final Noise nRidge;
   private final Noise nMount;
   private final Noise nDetail;
   private final Noise nTemp;
   private final Noise nHumid;
   private final Noise nRiver;
   private final Noise nBad;
   private final Noise nPatch;
   private final Noise nCaveA;
   private final Noise nCaveB;
   private final Noise nCheese;
   private final Noise nClay;
   private final Noise nCherry;
   private static final int REGION = 24;
   private final Map<Long, List<WorldGen.Building>> regionCache = new LinkedHashMap<>();

   public void setWaterPlane(WorldGen.WaterPlane var1) {
      this.waterPlane = var1;
   }

   /** R20.2: the water plane Y at a column (the surface water block), with the
   * documented flat-62 fallback when no hydro field is installed - identical to
   * the value the terrain pass floods to. Read-only access for placement
   * contracts (mangrove open-water anchoring). */
   public int waterPlaneAt(int var1, int var2) {
      return this.waterPlane != null ? this.waterPlane.at(var1, var2) : 62;
   }

   /** R20.2: is this column OPEN WATER (a wet column: the terrain surface is
   * below the water plane, so the column floods)? Deterministic, gen-data
   * only - safe to call from any decorate() pass for any anchor column. */
   public boolean isWetColumn(int var1, int var2) {
      return (int)Math.floor(this.exactHeightAt(var1, var2)) < this.waterPlaneAt(var1, var2);
   }

   public WorldGen(long var1) {
      this.seed = var1;
      this.strata = StrataLayout.load(var1);
      this.macroSites = MacroSiteRegistry.load(var1);
      this.nCont = new Noise(var1 ^ 790526L);
      this.nEros = new Noise(var1 ^ 58373L);
      this.nRidge = new Noise(var1 ^ 138606L);
      this.nMount = new Noise(var1 ^ 319655L);
      this.nDetail = new Noise(var1 ^ 909729L);
      this.nTemp = new Noise(var1 ^ 32333L);
      this.nHumid = new Noise(var1 ^ 18461L);
      this.nRiver = new Noise(var1 ^ 138978L);
      this.nBad = new Noise(var1 ^ 47633L);
      this.nPatch = new Noise(var1 ^ 632772L);
      this.nCaveA = new Noise(var1 ^ 828129L);
      this.nCaveB = new Noise(var1 ^ 828130L);
      this.nCheese = new Noise(var1 ^ 806629L);
      this.nClay = new Noise(var1 ^ 49575L);
      this.nCherry = new Noise(var1 ^ 806439L);
   }

   public long seed() {
      return this.seed;
   }

   private static double ss(double var0, double var2, double var4) {
      double var6 = Math.clamp((var4 - var0) / (var2 - var0), 0.0, 1.0);
      return var6 * var6 * (3.0 - 2.0 * var6);
   }

   private static double lerp(double var0, double var2, double var4) {
      return var0 + (var2 - var0) * var4;
   }

   public double terrainHeight(int var1, int var2) {
      // v5.9.1 TERRAIN LAW: terrain height is PURE nature - legacy noise + strata
      // shaping, nothing else. The macro-site carve that flattened whole valleys
      // to fixed pad heights ("the ground changing for the buildings") is gone;
      // macro prefabs now anchor to the natural surface and extend their own
      // foundations instead.
      double var3 = this.legacyTerrainHeight(var1, var2);
      var3 = this.strata.shape(var1, var2, var3);
      return Math.clamp(var3, 8.0, 190.0);
   }

   private double legacyTerrainHeight(int var1, int var2) {
      // v5.6.1: two-stage asymmetric domain warp. The old direct sampling produced
      // mathematically "too perfect" symmetrical hills and perfectly straight
      // coastlines (user report). Warping the sample domain shears macro shapes
      // off-axis while staying deterministic per (x,z) and chunk-border safe.
      double varWarpX = this.nEros.fbm2((double)var1 / 430.0, (double)var2 / 430.0, 23, 2) * 52.0;
      double varWarpZ = this.nEros.fbm2((double)(var1 + 51231) / 430.0, (double)(var2 - 51231) / 430.0, 24, 2) * 52.0;
      double varWX = (double)var1 + varWarpX;
      double varWZ = (double)var2 + varWarpZ;
      double var9 = this.nCont.fbm2(varWX / 950.0, varWZ / 950.0, 11, 5);
      double var11 = this.nEros.fbm2(varWX / 520.0, varWZ / 520.0, 12, 4);
      double var13 = this.nRidge.ridged2(varWX / 300.0, varWZ / 300.0, 13, 5);
      double var15 = this.nDetail.fbm2(varWX / 95.0, varWZ / 95.0, 14, 4);
      // micro-crag jitter: kills the plastic-smooth close-up ramps on land.
      // ROUND 10 (v6.0 geomorph spec s1.2 item 5): amplitude 0.35 -> 1.25 -
      // at 0.35 the 23 m crag was invisible next to the 95 m detail field,
      // one of the three compounding reasons the land read synthetic/flat.
      // The analytic term flows straight into the 1/8 frac grid (and the
      // flora/structure anchors sample the same function), so nothing
      // downstream changes.
      if (var9 > 0.0) {
         var15 += this.nDetail.fbm2((double)var1 / 23.0, (double)var2 / 23.0, 25, 2) * 1.25;
      }
      double var17 = ss(0.0, 0.45, this.nMount.fbm2((double)var1 / 600.0, (double)var2 / 600.0, 15, 3)) * ss(-0.05, 0.3, var9);
      // ROUND 10: the ocean/land branch used to HARD-SWITCH at var9 == 0, and
      // the two formulas disagree there by up to ~8 m (detail 3.5 vs 7*1.2 +
      // ridged mountains) - the coastline was a 1-column cliff that sat one
      // tenth under the 8 m continuity guard. Blending across var9 in
      // [-0.08, 0.08] makes the shelf edge a smooth continental slope (the
      // v6.0 spec's 'submarine escarpment' archetype), and the S1 rolling
      // dry floor can no longer push any coast column over the guard.
      double var7o = 67.0 + var9 * 26.0 + var15 * 3.5;
      double var7l = 66.0 + var9 * 26.0 + var15 * 7.0 * (0.6 + 0.4 * var11 * 0.5 + 0.4);
      var7l += var13 * 95.0 * var17;
      double var7 = lerp(var7o, var7l, ss(-0.08, 0.08, var9));

      double var5;
      // ROUND 10: river bank ramp widened 0.015..0.055 -> 0.010..0.095 - the
      // old razor-thin transition put the whole ~8 m dry-to-channel drop over
      // ~1 column (bank delta 7.96, one tenth under the continuity guard), so
      // ANY dry-side relief (the S1 rolling floor) broke it. Wider banks
      // spread the same drop (deep core narrows 0.015 -> 0.010) - gentler
      // shorelines, walkable banks, guard-safe with S1 relief on top.
      if (var7 > 61.0 && (var5 = 1.0 - ss(0.01, 0.095, Math.abs(this.nRiver.fbm2((double)var1 / 760.0, (double)var2 / 760.0, 16, 3)))) > 0.0) {
         double var19 = 60.0 - 2.0 * var5;
         var7 = lerp(var7, var19, Math.min(1.0, var5 * 1.8) * ss(63.0, 74.0, var7));
      }

      double var3;
      if ((var3 = this.nBad.fbm2((double)var1 / 420.0, (double)var2 / 420.0, 17, 3)) > 0.55 && var7 > 62.0) {
         var7 += (var3 - 0.55) * 34.0 * ss(0.45, 0.75, this.nTemp.fbm2((double)var1 / 750.0, (double)var2 / 750.0, 18, 3));
      }

      return var7;
   }

   public int groundHeight(int var1, int var2) {
      return (int)Math.round(this.terrainHeight(var1, var2));
   }

   public double exactHeightAt(int var1, int var2) {
      return this.terrainHeight(var1, var2);
   }

   public int heightAt(int var1, int var2) {
      return this.groundHeight(var1, var2);
   }

   public float cornerDensity(int var1, int var2, int var3) {
      return this.cornerDensity(var1, var2, var3, this.groundHeight(var1, var3));
   }

   public float cornerDensity(int var1, int var2, int var3, int var4) {
      if (var2 < 0) {
         return 1.0F;
      } else if (var2 >= 256) {
         return 0.0F;
      } else {
         int var5 = var4 - var2;
         float var6 = var5 > 2 ? 1.0F : (var5 < -2 ? 0.0F : 0.5F + (float)var5 * 0.25F);
         if (Math.abs(var5) <= 3) {
            double var7 = this.nDetail.fbm3((double)var1 / 33.0, (double)var2 / 24.0, (double)var3 / 33.0, 31, 2);
            var6 += (float)(var7 * 0.16);
         }

         if (var2 > 5 && var2 <= var4 && this.caveAt(var1, var2, var3) > 0.5F) {
            var6 = 0.0F;
         }

         return Math.clamp(var6, 0.0F, 1.0F);
      }
   }

   public int biomeAt(int var1, int var2) {
      int var3 = this.groundHeight(var1, var2);
      return this.biomeAt(var1, var2, var3);
   }

   public int biomeAt(int var1, int var2, int var3) {
      double var5 = this.nTemp.fbm2((double)var1 / 750.0, (double)var2 / 750.0, 18, 3) * 0.5 + 0.5;
      double var7 = this.nHumid.fbm2((double)var1 / 620.0, (double)var2 / 620.0, 19, 3) * 0.5 + 0.5;
      double var9 = this.nBad.fbm2((double)var1 / 420.0, (double)var2 / 420.0, 17, 3);
      double var11 = this.nRiver.fbm2((double)var1 / 760.0, (double)var2 / 760.0, 16, 3);
      boolean var4 = Math.abs(var11) < 0.035 && var3 >= 59 && var3 < 90;
      if (var3 < 48) {
         return 0;
      } else if (var3 < 62) {
         return 1;
      } else if (var4) {
         return 2;
      } else if (var3 <= 63) {
         return var5 < 0.22 ? 9 : (ss(0.3, 0.55, this.nMount.fbm2((double)var1 / 600.0, (double)var2 / 600.0, 15, 3)) > 0.5 ? 4 : 3);
      } else if (var3 > 142) {
         return 16;
      } else if (var3 > 108) {
         return 15;
      } else if (var9 > 0.62 && var5 > 0.45) {
         return 11;
      } else if (var5 < 0.22) {
         return var7 > 0.5 ? 8 : 9;
      } else if (var5 > 0.72) {
         return var7 < 0.35 ? 10 : 12;
      } else if (var7 > 0.72) {
         return var5 > 0.55 ? 14 : 13;
      } else if (var7 > 0.5) {
         return 6;
      } else if (var7 > 0.36) {
         return 7;
      } else {
         return this.nCherry.fbm2((double)var1 / 340.0, (double)var2 / 340.0, 20, 3) > 0.52 ? 17 : 5;
      }
   }

   public static String name(int var0) {
      return NAMES[Math.floorMod(var0, NAMES.length)];
   }

   public int getStratumAt(int var1, int var2) {
      return this.strata != null ? this.strata.stratumAt(var1, var2) : 1;
   }

   public static String stratumLabel(int var0) {
      return switch (var0) {
         case 1 -> "SPILLWAY SHELF";
         case 2 -> "SLAG FOUNDRY + BASALT QUARRY";
         case 3 -> "ABYSSAL TRENCH";
         case 4 -> "CLOUD SPIRE";
         default -> "RIFT STRATA";
      };
   }

   public String stratumBadgeAt(int var1, int var2) {
      int var3 = this.getStratumAt(var1, var2);
      return "STRATUM " + var3 + " · " + stratumLabel(var3);
   }

   public void generateTerrain(Chunk var1) {
      int var5 = var1.cx * 16;
      int var6 = var1.cz * 16;
      var1.worldSeed = this.seed;
      var1.modified = false;
      byte var7 = 5;
      byte var8 = 5;
      byte var9 = 33;
      float[][][] var10 = new float[var7][var9][var8];

      for (int var4 = 0; var4 < var7; var4++) {
         for (int var3 = 0; var3 < var8; var3++) {
            for (int var2 = 0; var2 < var9; var2++) {
               var10[var4][var2][var3] = this.caveAt(var5 + var4 * 4, var2 * 8, var6 + var3 * 4);
            }
         }
      }

      for (int var30 = 0; var30 < 16; var30++) {
         for (int var29 = 0; var29 < 16; var29++) {
            int var28 = var5 + var30;
            int var14 = var6 + var29;
            double var15 = this.terrainHeight(var28, var14);
            int var17 = (int)Math.round(var15 * 8.0);
            int var18 = var17 - 1 >> 3;
            int var19 = var17 - (var18 << 3);
            int var20 = this.groundHeight(var28, var14);
            int var21 = this.biomeAt(var28, var14, var20);
            var1.setBiome(var30, var29, var21);
            boolean var22 = var21 == 13;
            int var23 = var18;
            if (var22) {
               var23 = Math.min(var18, 60 + (int)Math.round(this.nDetail.fbm2((double)var28 / 60.0, (double)var14 / 60.0, 14, 2) * 1.6));
            }

            var19 = Math.max(1, Math.min(8, var17 - (var23 << 3)));

            for (int var13 = 0; var13 <= var23; var13++) {
               int var12 = this.stoneOr(var13, var28, var14);
               if (var13 == 0) {
                  var12 = 11;
               } else if (var13 <= 3 && Rng.seed2(this.seed, 48642, var28 * 31 + var13, var14).chance(0.4)) {
                  var12 = 11;
               } else if (var13 < 11) {
                  var12 = this.stoneOr(var13, var28, var14) == 87 ? 87 : 24;
               }

               if (var13 <= 5 || var13 > var23 || !(interpGrid(var10, var30, var13, var29, var7, var9, var8) > 0.5F)) {
                  var1.setBlockRaw(var30, var13, var29, var12);
               }
            }

            if (var1.getBlock(var30, var23, var29) == 3 || var1.getBlock(var30, var23, var29) == 24) {
               this.applySurface(var1, var30, var29, var28, var14, var23, var21);
            }

            int var32;
            if ((var32 = var1.getBlock(var30, var23, var29)) > 0 && Blocks.isNatural(var32)) {
               var1.setFracSteps(var30, var23, var29, var19, false);
            }

            int var31 = this.waterPlane != null ? this.waterPlane.at(var28, var14) : 62;
            int var11 = var21 == 13 ? Math.min(61, var31) : var31;
            if (var23 <= var11) {
               boolean var25 = var21 == 9 || var21 == 8 || var21 == 16;

               for (int var26 = var11; var26 >= 1; var26--) {
                  int var27 = var1.getBlock(var30, var26, var29);
                  if (var27 == 0) {
                     var1.setBlockRaw(var30, var26, var29, var25 && var26 == var11 && var26 >= 61 ? 31 : 9);
                     var1.setFlow(var30, var26, var29, 8);
                  } else if (var27 != 9) {
                     break;
                  }
               }
            }

            var1.computeHeight(var30, var29);
         }
      }

      this.placeOres(var1);
      var1.stage = Chunk.Stage.TERRAIN;
      var1.markDirty();
   }

   private int stoneOr(int var1, int var2, int var3) {
      double var4 = this.nPatch.fbm3((double)var2 / 90.0, (double)var1 / 60.0, (double)var3 / 90.0, 21, 2);
      if (var1 > 11 && var4 > 0.62) {
         return 25;
      } else if (var1 > 11 && var4 < -0.68) {
         return 26;
      } else {
         return var1 > 11 && Math.abs(var4) < 0.045 ? 27 : 3;
      }
   }

   private float caveAt(int var1, int var2, int var3) {
      double var6 = this.nCaveA.fbm3((double)var1 / 130.0, (double)var2 / 62.0, (double)var3 / 130.0, 22, 3);
      double var4;
      double var8 = var6 * var6 + (var4 = this.nCaveB.fbm3((double)var1 / 130.0, (double)var2 / 62.0, (double)var3 / 130.0, 23, 3)) * var4 < 0.012 ? 1.0 : 0.0;
      double var10 = var2 >= 8 && var2 < 34 && this.nCheese.fbm3((double)var1 / 240.0, (double)var2 / 150.0, (double)var3 / 240.0, 24, 3) > 0.68 ? 1.0 : 0.0;
      double var12 = 1.0;
      if (var2 > 100) {
         var12 = Math.max(0.0, 1.0 - (double)(var2 - 100) / 30.0);
      }

      return (float)Math.clamp(Math.max(var8, var10) * var12, 0.0, 1.0);
   }

   private static float interpGrid(float[][][] var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      double var7 = Math.clamp((double)var1 / 4.0, 0.0, (double)var4 - 1.001);
      double var9 = Math.clamp((double)var2 / 8.0, 0.0, (double)var5 - 1.001);
      double var11 = Math.clamp((double)var3 / 4.0, 0.0, (double)var6 - 1.001);
      int var13 = (int)var7;
      int var14 = (int)var9;
      int var15 = (int)var11;
      double var16 = var7 - (double)var13;
      double var18 = var9 - (double)var14;
      double var20 = var11 - (double)var15;
      float var22 = 0.0F;

      for (int var23 = 0; var23 <= 1; var23++) {
         for (int var24 = 0; var24 <= 1; var24++) {
            for (int var25 = 0; var25 <= 1; var25++) {
               double var26 = (var23 == 0 ? 1.0 - var16 : var16) * (var24 == 0 ? 1.0 - var18 : var18) * (var25 == 0 ? 1.0 - var20 : var20);
               var22 = (float)((double)var22 + (double)var0[var13 + var23][var14 + var24][var15 + var25] * var26);
            }
         }
      }

      return var22;
   }

   private void applySurface(Chunk var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      if (!this.applyStratumSurface(var1, var2, var3, var4, var5, var6)) {
         switch (var7) {
            case 0:
            case 1:
               double var13 = this.nClay.fbm2((double)var4 / 50.0, (double)var5 / 50.0, 25, 2);
               int var15 = var13 > 0.55 ? 30 : (var7 == 0 ? 20 : 5);
               var1.setBlockRaw(var2, var6, var3, var15);
               if (var1.getBlock(var2, var6 - 1, var3) == 3 || var1.getBlock(var2, var6 - 1, var3) == 24) {
                  var1.setBlockRaw(var2, var6 - 1, var3, var15);
               }
               break;
            case 2:
            case 3:
               var1.setBlockRaw(var2, var6, var3, 5);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 5);
               }
               break;
            case 4:
               var1.setBlockRaw(var2, var6, var3, Rng.seed2(this.seed, 22274, var4, var5).chance(0.4) ? 20 : 3);
               break;
            case 5:
            case 6:
            case 7:
            case 12:
            default:
               var1.setBlockRaw(var2, var6, var3, 1);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 2);
               }
               break;
            case 8:
               var1.setBlockRaw(var2, var6, var3, Rng.seed2(this.seed, 40193, var4, var5).chance(0.25) ? 44 : 1);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 2);
               }
               break;
            case 9:
               var1.setBlockRaw(var2, var6, var3, 21);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 2);
               }
               break;
            case 10:
               var1.setBlockRaw(var2, var6, var3, 5);

               for (int var12 = 1; var12 <= 3; var12++) {
                  var1.setBlockRaw(var2, var6 - var12, var3, var12 == 3 ? 28 : 5);
               }
               break;
            case 11:
               var1.setBlockRaw(var2, var6, var3, 29);

               for (int var11 = 1; var11 <= 6; var11++) {
                  int var14 = Math.floorMod(var6 - var11, 8);
                  int var10 = var14 < 2 ? 53 : (var14 < 4 ? 51 : (var14 < 5 ? 54 : (var14 < 7 ? 52 : 51)));
                  var1.setBlockRaw(var2, var6 - var11, var3, var10);
               }
               break;
            case 13:
               int var9 = var1.getBlock(var2, var6 + 1, var3);
               boolean var8 = var6 < 61 || var9 == 9;
               var1.setBlockRaw(var2, var6, var3, var8 ? 82 : (Rng.seed2(this.seed, 13217, var4, var5).chance(0.2) ? 82 : 1));
               break;
            case 14:
               var1.setBlockRaw(var2, var6, var3, Rng.seed2(this.seed, 36893, var4, var5).chance(0.3) ? 44 : 1);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 2);
               }
               break;
            case 15:
               if (var6 > 120) {
                  var1.setBlockRaw(var2, var6, var3, 32);
               } else if (var6 > 100) {
                  var1.setBlockRaw(var2, var6, var3, Rng.seed2(this.seed, 24865, var4, var5).chance(0.35) ? 20 : 3);
               } else {
                  var1.setBlockRaw(var2, var6, var3, 1);
                  if (var6 - 1 > 4) {
                     var1.setBlockRaw(var2, var6 - 1, var3, 2);
                  }
               }
               break;
            case 16:
               var1.setBlockRaw(var2, var6, var3, 32);
               if (var6 - 1 > 4) {
                  var1.setBlockRaw(var2, var6 - 1, var3, 3);
               }
         }

         // ROUND 10: biome surfaces get the same deterministic shape accents
         // (gravel/cobble shores, badlands scree - v6.0 spec 'talus aprons'),
         // gated on the material actually allowing shapes.
         this.r10SurfaceAccent(var1, var2, var3, var4, var5, var6);
      }
   }

   private void placeOres(Chunk var1) {
      Rng var2 = Rng.seed2(this.seed, 3045, var1.cx, var1.cz);
      this.oreVein(var1, var2, 12, 14, 40, 130, 5, 9);
      this.oreVein(var1, var2, 13, 10, 20, 90, 4, 7);
      this.oreVein(var1, var2, 18, 8, 30, 80, 4, 7);
      this.oreVein(var1, var2, 14, 4, 5, 40, 3, 6);
      this.oreVein(var1, var2, 16, 5, 3, 30, 4, 7);
      this.oreVein(var1, var2, 17, 3, 5, 45, 3, 5);
      this.oreVein(var1, var2, 15, 3, 3, 20, 2, 5);
      this.oreVein(var1, var2, 2, 6, 20, 90, 6, 10);
      this.oreVein(var1, var2, 20, 5, 20, 90, 6, 10);
      if (this.biomeAt(var1.cx * 16 + 8, var1.cz * 16 + 8) == 15) {
         for (int var3 = 0; var3 < 6; var3++) {
            int var4 = var2.nextInt(16);
            int var5 = var2.nextInt(16);
            int var6 = 40 + var2.nextInt(70);
            if (var1.getBlock(var4, var6, var5) == 3) {
               var1.setBlockRaw(var4, var6, var5, 19);
            }
         }
      }
   }

   private void oreVein(Chunk var1, Rng var2, int var3, int var4, int var5, int var6, int var7, int var8) {
      for (int var9 = 0; var9 < var4; var9++) {
         int var10 = var2.nextInt(16);
         int var11 = var2.nextInt(16);
         int var12 = var5 + var2.nextInt(Math.max(1, var6 - var5));
         int var13 = var7 + var2.nextInt(Math.max(1, var8 - var7));
         int var14 = var10;
         int var15 = var12;
         int var16 = var11;

         for (int var17 = 0; var17 < var13; var17++) {
            int var18 = var1.getBlock(var14, var15, var16);
            if (var18 == 3 || var18 == 24) {
               var1.setBlockRaw(var14, var15, var16, var3);
            }

            var14 = Math.clamp((long)(var14 + var2.nextInt(3) - 1), 0, 15);
            var16 = Math.clamp((long)(var16 + var2.nextInt(3) - 1), 0, 15);
            var15 = Math.clamp((long)(var15 + var2.nextInt(3) - 1), 1, 254);
         }
      }
   }

   private boolean applyStratumSurface(Chunk var1, int var2, int var3, int var4, int var5, int var6) {
      int var9 = this.getStratumAt(var4, var5);
      if (var9 >= 1 && var9 <= 5) {
         int var10 = this.getStratumAt(var4 + 24, var5);
         int var11 = this.getStratumAt(var4 - 24, var5);
         int var12 = this.getStratumAt(var4, var5 + 24);
         int var13 = this.getStratumAt(var4, var5 - 24);
         if (var10 == var9 && var11 == var9 && var12 == var9 && var13 == var9) {
            short var8;
            short var10000;
            switch (var9) {
               case 1:
                  var8 = 233;
                  var10000 = 164;
                  break;
               case 2:
                  var8 = 236;
                  var10000 = 173;
                  break;
               case 3:
                  var8 = 209;
                  var10000 = 24;
                  break;
               case 4:
                  var8 = 210;
                  var10000 = 211;
                  break;
               default:
                  var8 = 213;
                  var10000 = 24;
            }

            short var14 = var10000;
            if (var6 >= 1 && var6 < 256) {
               int var15 = var1.getBlock(var2, var6, var3);
               if (Blocks.liquid(var15)) {
                  return false;
               } else {
                  var1.setBlockRaw(var2, var6, var3, var8);
                  // ROUND 10 (v6.0 geomorph spec s1.2/s1.3): authored SHAPE
                  // VARIETY on stratum surfaces - the generator never placed
                  // a single non-full-cube before, so industrial decks read
                  // as flat paint. Deterministic per-column accents.
                  this.r10SurfaceAccent(var1, var2, var3, var4, var5, var6);

                  int var7;
                  for (int var16 = 1; var16 <= 3 && (var7 = var6 - var16) >= 1; var16++) {
                     int var17 = var1.getBlock(var2, var7, var3);
                     if (var17 == 3 || var17 == 24 || var17 == 0) {
                        var1.setBlockRaw(var2, var7, var3, var14);
                     }
                  }

                  return true;
               }
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   /** ROUND 10 (v6.0 geomorph spec): deterministic per-column surface shape
    * accents. Only shapeLayers != 1 materials, only walkable forms that
    * COLLIDE AS RENDERED (19 CARPET 1/8, 2 QUARTER PLATE 1/4, 1 HALF SLAB
    * 1/2, 13 INGOT BAR 5/8 - never 14/16/17/18 whose collide boxes differ
    * from their render boxes). Chance ~1/8; the position hash makes it
    * seed-deterministic and chunk-border safe. */
   private void r10SurfaceAccent(Chunk var1, int var2, int var3, int var4, int var5, int var6) {
      int var7 = var1.getBlock(var2, var6, var3);
      if (var7 > 0 && Blocks.shapeLayers(var7) != 1) {
         Rng var8 = Rng.seed2(this.seed, 77031, var4, var5);
         if (var8.chance(0.12)) {
            int var9 = var8.nextInt(100);
            int var10 = var9 < 34 ? 19 : (var9 < 62 ? 2 : (var9 < 84 ? 1 : 13));
            int var11 = var10 == 13 ? var8.nextInt(4) : 0;
            var1.setShape(var2, var6, var3, var10 | var11 << 6);
         }
      }
   }

   private void strataFlora(Chunk var1, Rng var2) {
      int var3 = this.getStratumAt(var1.cx * 16 + 8, var1.cz * 16 + 8);
      if (!var1.noFeatureAt(8, 8)) {
         switch (var3) {
            case 1:
               if (var2.chance(0.35)) {
                  this.stampButtressCedar(var1, var2);
               }
               break;
            case 2:
               if (var2.chance(0.28)) {
                  this.stampIronPine(var1, var2);
               }
               break;
            case 3:
               if (var2.chance(0.6)) {
                  this.stampKelpCluster(var1, var2);
               }
               break;
            case 4:
               if (var2.chance(0.22)) {
                  this.stampTuningTree(var1, var2);
               }
         }
      }
   }

   private int[] floraSpot(Chunk var1, Rng var2) {
      for (int var3 = 0; var3 < 8; var3++) {
         int var7 = 2 + var2.nextInt(12);
         int var8 = var1.cx * 16 + var7;
         int var4;
         int var5;
         if (!this.insideAnyReservation(var8, var1.cz * 16 + (var5 = 2 + var2.nextInt(12))) && (var4 = var1.heightAt(var7, var5)) > 6 && var4 < 236) {
            return new int[]{var7, var4, var5};
         }
      }

      return null;
   }

   private World wRef() {
      return this.landmarks != null ? this.landmarks.world() : null;
   }

   /** v5.8: public wrapper so RegionFlora can skip reserved ground. */
   public boolean reservedAt(int var1, int var2) {
      return this.insideAnyReservation(var1, var2);
   }

   private boolean insideAnyReservation(int var1, int var2) {
      World var3 = this.wRef();
      if (var3 == null) {
         return false;
      } else {
         for (int[] var5 : var3.foundryCenters) {
            if (Math.abs(var5[0] - var1) <= 12 && Math.abs(var5[2] - var2) <= 12) {
               return true;
            }
         }

         for (int[] var10 : var3.forgeCenters) {
            if (Math.abs(var10[0] - var1) <= 12 && Math.abs(var10[2] - var2) <= 12) {
               return true;
            }
         }

         for (int[] var11 : var3.campCenters) {
            if (Math.abs(var11[0] - var1) <= 12 && Math.abs(var11[2] - var2) <= 12) {
               return true;
            }
         }

         for (int[] var12 : var3.bossArenas) {
            if (Math.abs(var12[1] - var1) <= 12 && Math.abs(var12[3] - var2) <= 12) {
               return true;
            }
         }

         for (int[] var13 : var3.landmarkBoxes) {
            if (var1 >= var13[0] && var1 <= var13[2] && var2 >= var13[1] && var2 <= var13[3]) {
               return true;
            }
         }

         return false;
      }
   }

   private void rootDown(Chunk var1, int var2, int var3, int var4, int var5, int var6) {
      for (int var7 = 0; var7 < var6; var7++) {
         int var8 = var3 - var7;
         if (var8 <= 1) {
            return;
         }

         int var9 = var1.getBlock(var2, var8, var4);
         if (var9 != 0 && var9 != 9) {
            return;
         }

         this.setGen(var1, var1.cx * 16 + var2, var8, var1.cz * 16 + var4, var5);
      }
   }

   private void stampButtressCedar(Chunk var1, Rng var2) {
      int[] var5 = this.floraSpot(var1, var2);
      if (var5 != null) {
         int var6 = var5[0];
         int var7 = var5[1];
         int var8 = var5[2];
         int var9 = 5 + var2.nextInt(3);

         for (int var4 = 0; var4 < var9; var4++) {
            this.setGen(var1, var1.cx * 16 + var6, var7 + var4, var1.cz * 16 + var8, 168);
         }

         for (int var14 = -2; var14 <= 2; var14++) {
            for (int var10 = -2; var10 <= 2; var10++) {
               if (Math.abs(var14) + Math.abs(var10) <= 3 && var2.chance(0.75)) {
                  this.setGen(var1, var1.cx * 16 + var6 + var14, var7 + var9, var1.cz * 16 + var8 + var10, 169);
               }
            }
         }

         // ROUND 8 FIX (COMMIT 2C): the old corner-root writes targeted
         // var7-1 (the solid surface block itself) and var7-2 (underground),
         // so setGen's never-overwrite-solid rule combined with rootDown's
         // stop-at-first-solid produced ZERO BUTTRESS_CEDAR_ROOT (214) blocks
         // everywhere. Roots now start at trunk grade - the first air cell
         // beside the trunk base (var7+1) - and grow DOWN each corner column
         // through empty cells until they terminate at solid terrain: a
         // visible root nub on flat ground, a slope-clasping column on hills.
         // Solids are never overwritten (rootDown only writes air), the
         // depth stays capped, and the result is fully deterministic.
         for (int[] var13 : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
            this.rootDown(var1, var6 + var13[0], var7 + 1, var8 + var13[1], 214, 4);
         }

         this.rootDown(var1, var6, var7 - 1, var8, 168, 6);
      }
   }

   private void stampIronPine(Chunk var1, Rng var2) {
      int[] var3 = this.floraSpot(var1, var2);
      if (var3 != null) {
         int var4 = var3[0];
         int var5 = var3[1];
         int var6 = var3[2];
         int var7 = 6 + var2.nextInt(4);

         for (int var8 = 0; var8 < var7; var8++) {
            int var9 = var8 / 5;
            int var10 = var8 / 5;
            this.setGen(var1, var1.cx * 16 + var4 + var9, var5 + var8, var1.cz * 16 + var6 + var10, 215);
            if (var8 > var7 - 3) {
               for (int var11 = -1; var11 <= 1; var11++) {
                  for (int var12 = -1; var12 <= 1; var12++) {
                     if (var2.chance(0.7)) {
                        this.setGen(var1, var1.cx * 16 + var4 + var9 + var11, var5 + var8 + 1, var1.cz * 16 + var6 + var10 + var12, 216);
                     }
                  }
               }
            }
         }

         this.rootDown(var1, var4, var5 - 1, var6, 215, 6);
      }
   }

   private void stampKelpCluster(Chunk var1, Rng var2) {
      for (int var3 = 0; var3 < 3 + var2.nextInt(4); var3++) {
         int[] var4 = this.floraSpot(var1, var2);
         if (var4 == null) {
            return;
         }

         this.stampKelpAt(var1, var2, var1.cx * 16 + var4[0], var1.cz * 16 + var4[2], var4[1]);
      }
   }

   /** v5.8 KELP FIX: kelp used to grow DOWN from the WATER SURFACE (the height
    * cache counts water as ground), leaving the whole column suspended above
    * the seabed. Now the stem is rooted at the actual seabed and grows up
    * through the water to just above the surface. */
   public void stampKelpAt(Chunk var1, int var1x, int var1z, int var1top) {
      this.stampKelpAt(var1, (Rng)null, var1x, var1z, var1top);
   }

   private void stampKelpAt(Chunk var1, Rng var2, int var1x, int var1z, int var1top) {
      int var2lx = var1x - var1.cx * 16;
      int var2lz = var1z - var1.cz * 16;
      if (var2lx < 0 || var2lx > 15 || var2lz < 0 || var2lz > 15) {
         return;
      }

      int var3 = Math.min(254, Math.max(2, var1top));
      int var4 = var3;
      int var5 = 0;

      while (var4 > 1 && var5 < 40) {
         int var6 = var1.getBlock(var2lx, var4, var2lz);
         if (var6 != 0 && var6 != 9) {
            break;
         }

         var4--;
         var5++;
      }

      if (var5 >= 40 || var5 < 1) {
         return;
      }

      if (var1.getBlock(var2lx, var4 + 1, var2lz) != 9) {
         return;
      }

      int var7 = var4 + 1;
      int var8 = Math.min(253, var3 + 1 + (var2 != null ? var2.nextInt(2) : 1));

      for (int var9 = var7; var9 <= var8; var9++) {
         this.setGen(var1, var1x, var9, var1z, 217);
      }

      this.setGen(var1, var1x, var8 + 1, var1z, 218);
      this.rootDown(var1, var2lx, var4, var2lz, 217, 3);
      // v5.9.1 TERRAIN LAW: no seabed frac pinning - the kelp root extends
      // into the partial seabed cell instead (the plant adapts, not the ground).
      if (var1.hasFracHeights() && var4 > 1 && var4 < 255 && var1.getFracSteps(var2lx, var4, var2lz) < 8) {
         var1.setBlockRaw(var2lx, var4, var2lz, 217);
         var1.setFracRaw(var2lx, var4, var2lz, (byte)0);
      }
   }

   private void stampTuningTree(Chunk var1, Rng var2) {
      int[] var3 = this.floraSpot(var1, var2);
      if (var3 != null) {
         int var4 = var3[0];
         int var5 = var3[1];
         int var6 = var3[2];
         this.setGen(var1, var1.cx * 16 + var4, var5 - 1, var1.cz * 16 + var6, 211);
         int var7 = 5 + var2.nextInt(3);

         for (int var8 = 0; var8 < var7; var8++) {
            this.setGen(var1, var1.cx * 16 + var4, var5 + var8, var1.cz * 16 + var6, 215);
         }

         this.setGen(var1, var1.cx * 16 + var4, var5 + var7, var1.cz * 16 + var6, 219);
         this.setGen(var1, var1.cx * 16 + var4 + 1, var5 + var7 - 1, var1.cz * 16 + var6, 219);
         this.setGen(var1, var1.cx * 16 + var4 - 1, var5 + var7 - 1, var1.cz * 16 + var6, 219);
         this.rootDown(var1, var4, var5 - 2, var6, 212, 5);
      }
   }

   public void decorate(Chunk var1) {
      Rng var2 = Rng.seed2(this.seed, 789996, var1.cx, var1.cz);
      int var3 = var1.biomeAt(8, 8);
      // v5.8 REGION NATURE: where a region flora plan exists for this chunk's
      // stratum, the legacy oak/birch/spruce/acacia/cherry/jungle BIOME trees
      // are suppressed - they are what made every region look identical. Grass,
      // flowers, cactus, cane and other understory still generate.
      int var0st = this.getStratumAt(var1.cx * 16 + 8, var1.cz * 16 + 8);
      boolean var0rf = this.regionFlora != null && this.regionFlora.hasPlan(var0st);
      this.stampStructures(var1, var2);
      if (!var1.noFeatureAt(8, 8)) {
         switch (var3) {
            case 0:
            case 1:
               this.oceanFeatures(var1, var2);
               break;
            case 2:
            case 3:
               this.sugarCane(var1, var2, 3);
            case 4:
            case 16:
            default:
               break;
            case 5:
               if (!var0rf && var2.chance(0.35)) {
                  this.treesOak(var1, var2, 1);
               }

               this.grassPatch(var1, var2, 18);
               this.flowers(var1, var2, 5);
               this.pumpkinPatch(var1, var2);
               break;
            case 6:
               if (!var0rf) {
                  this.treesOak(var1, var2, 6);
               }
               this.grassPatch(var1, var2, 16);
               this.flowers(var1, var2, 4);
               break;
            case 7:
               if (!var0rf) {
                  this.treesBirch(var1, var2, 6);
               }
               this.grassPatch(var1, var2, 14);
               this.flowers(var1, var2, 3);
               break;
            case 8:
               if (!var0rf) {
                  this.treesSpruce(var1, var2, 6);
               }
               this.ferns(var1, var2, 8);
               break;
            case 9:
               if (!var0rf) {
                  this.treesSpruce(var1, var2, 1);
               }
               break;
            case 10:
               this.cactus(var1, var2, 3);
               this.deadBush(var1, var2, 3);
               break;
            case 11:
               this.deadBush(var1, var2, 3);
               this.cactus(var1, var2, 1);
               break;
            case 12:
               if (!var0rf) {
                  this.treesAcacia(var1, var2, 2);
               }
               this.grassPatch(var1, var2, 22);
               break;
            case 13:
               if (!var0rf) {
                  this.treesSwampOak(var1, var2, 3);
               }
               this.lilyPads(var1, var2, 8);
               this.blueOrchid(var1, var2, 4);
               this.sugarCane(var1, var2, 4);
               break;
            case 14:
               if (!var0rf) {
                  this.treesJungle(var1, var2, 4);
               }
               this.grassPatch(var1, var2, 20);
               this.ferns(var1, var2, 10);
               this.melonPatch(var1, var2);
               break;
            case 15:
               if (!var0rf && var2.chance(0.4)) {
                  this.treesSpruce(var1, var2, 2);
               }
               break;
            case 17:
               if (!var0rf) {
                  this.treesCherry(var1, var2, 4);
               }
               this.grassPatch(var1, var2, 12);
               this.flowers(var1, var2, 6);
         }

         if (var2.chance(0.12) && var3 != 1 && var3 != 0) {
            this.mushroomSpot(var1, var2);
         }
      }

      if (this.ruins != null) {
         this.ruins.stampForChunk(var1, var2);
      }

      if (this.landmarks != null) {
         this.landmarks.stampForChunk(var1, var2);
      }

      if (this.macroPrefabs != null) {
         this.macroPrefabs.stampForChunk(var1);
      }

      if (this.campSpawner != null) {
         this.campSpawner.stampForChunk(var1);
      }

      if (this.starterMachines != null) {
         this.starterMachines.stampForChunk(var1);
      }

      if (this.regionFlora != null) {
         this.regionFlora.decorate(var1);
      } else {
         this.strataFlora(var1, var2);
      }

      var1.modified = false;
      var1.stage = Chunk.Stage.DECORATED;
      var1.markDirty();
   }

   private void setGen(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 >= 0 && var3 < 256) {
         int var8 = var1.getBlock(var6, var3, var7);
         if (var8 != 0 && (var8 != 9 || var5 != 9)) {
            if ((var5 == 6 || var5 == 76 || var5 == 45 || var5 == 48 || var5 == 79) && (var8 == 7 || var8 == 77 || var8 == 46 || var8 == 49 || var8 == 80)) {
               var1.setBlockRaw(var6, var3, var7, var5);
            }
         } else {
            var1.setBlockRaw(var6, var3, var7, var5);
         }
      }
   }

   private boolean groundOk(Chunk var1, int var2, int var3, int var4) {
      int var5 = var1.getBlock(var2, var3, var4);
      return var5 == 1
         || var5 == 2
         || var5 == 44
         || var5 == 82
         || var5 == 84
         || var5 == 81
         || var5 == 233
         || var5 == 236
         || var5 == 210
         || var5 == 209
         || var5 == 213;
   }

   private void tree(Chunk var1, Rng var2, int var3, int var4, int var5, int var6, int var7, int var8, boolean var9, int var10, boolean var11) {
      for (int var16 = 1; var16 <= var8; var16++) {
         this.setGen(var1, var3, var4 + var16, var5, var6);
      }

      int var25 = var4 + var8;
      if (var9) {
         int[] var17 = new int[]{2, 1, 2, 1, 1, 0};

         for (int var15 = 0; var15 < 6 && var25 - var15 > var4 + 2; var15++) {
            int var14 = var17[var15];

            for (int var13 = -var14; var13 <= var14; var13++) {
               for (int var12 = -var14; var12 <= var14; var12++) {
                  if (Math.abs(var13) + Math.abs(var12) <= var14 + (var14 > 1 ? 1 : 0) && (var13 != 0 || var12 != 0 || var15 <= 0)) {
                     this.setGen(var1, var3 + var13, var25 - var15, var5 + var12, var7);
                  }
               }
            }
         }

         this.setGen(var1, var3, var25 + 1, var5, var7);
      } else {
         for (int var26 = -2; var26 <= 1; var26++) {
            int var23 = var26 <= -1 ? var10 : (var26 == 0 ? var10 - 1 : var10 - 2);
            if (var23 < 0) {
               var23 = 0;
            }

            for (int var21 = -var23; var21 <= var23; var21++) {
               for (int var19 = -var23; var19 <= var23; var19++) {
                  if (Math.abs(var21) != var23 || Math.abs(var19) != var23 || !var2.chance(0.6)) {
                     this.setGen(var1, var3 + var21, var25 + var26, var5 + var19, var7);
                  }
               }
            }
         }
      }

      if (var11) {
         for (int var27 = 0; var27 < 5; var27++) {
            int var24 = var2.nextInt(5) - 2;
            int var22 = var2.nextInt(5) - 2;
            if (Math.abs(var24) >= 2 || Math.abs(var22) >= 2) {
               int var20 = 1 + var2.nextInt(3);

               for (int var18 = 0; var18 < var20; var18++) {
                  this.setGen(var1, var3 + var24, var25 - var18, var5 + var22, 55);
               }
            }
         }
      }

      this.setGen(var1, var3, var4, var5, 2);
      // v5.9.1 TERRAIN LAW: the ground block is no longer pinned to full height
      // for the tree. Instead the trunk extends DOWN into the partial surface
      // cell when that cell is fractional, so the tree adapts to the ground
      // it finds (trunk cells may overwrite terrain; terrain is never edited).
      int var28lx = var3 - var1.cx * 16;
      int var29lz = var5 - var1.cz * 16;
      if (var28lx >= 0 && var28lx <= 15 && var29lz >= 0 && var29lz <= 15 && var4 > 1 && var4 < 255) {
         if (var1.hasFracHeights() && var1.getFracSteps(var28lx, var4, var29lz) < 8) {
            var1.setBlockRaw(var28lx, var4, var29lz, var6);
            var1.setFracRaw(var28lx, var4, var29lz, (byte)0);
         }
      }
   }

   /** v5.6.1: actual topmost solid y at a local column, walking down from the cached
    *  column height. The height[] cache can drift above the real surface when strata
    *  shaping or macro-site carving lowered terrain after the cache was filled, which
    *  is what made trees FLOAT above the ground. */
   private int surfaceBelow(Chunk var1, int var2, int var3) {
      int var4 = Math.min(255, Math.max(1, var1.heightAt(var2, var3) - 1));
      while (var4 > 1) {
         int var5 = var1.getBlock(var2, var4, var3);
         if (var5 != 0 && !Blocks.liquid(var5)) {
            return var4;
         }

         var4--;
      }

      return var4;
   }

   private boolean treeSpot(Chunk var1, int var2, int var3) {
      if (var1.noFeatureAt(var2, var3)) {
         return false;
      } else {
         int var4 = this.surfaceBelow(var1, var2, var3) + 1;
         return var4 > 62 && var4 < 244 ? this.groundOk(var1, var2, var4 - 1, var3) : false;
      }
   }

   private void treesOak(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 6, 7, 4 + var2.nextInt(3), false, 2, false);
         }
      }
   }

   private void treesBirch(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 76, 77, 5 + var2.nextInt(3), false, 2, false);
         }
      }
   }

   private void treesSpruce(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 45, 46, 6 + var2.nextInt(4), true, 2, false);
         }
      }
   }

   private void treesAcacia(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 48, 49, 5 + var2.nextInt(2), false, 3, false);
         }
      }
   }

   private void treesCherry(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 79, 80, 5 + var2.nextInt(3), false, 3, false);
         }
      }
   }

   private void treesJungle(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 2 + var2.nextInt(12);
         int var5;
         if (this.treeSpot(var1, var6, var5 = 2 + var2.nextInt(12))) {
            this.tree(var1, var2, var1.cx * 16 + var6, this.surfaceBelow(var1, var6, var5), var1.cz * 16 + var5, 6, 7, 8 + var2.nextInt(5), false, 3, true);
         }
      }
   }

   private void treesSwampOak(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var7 = 2 + var2.nextInt(12);
         int var5;
         int var6;
         if (!var1.noFeatureAt(var7, var6 = 2 + var2.nextInt(12)) && (var5 = this.surfaceBelow(var1, var7, var6) + 1) > 63 && this.groundOk(var1, var7, var5 - 1, var6)) {
            this.tree(var1, var2, var1.cx * 16 + var7, var5 - 1, var1.cz * 16 + var6, 6, 7, 4 + var2.nextInt(2), false, 3, true);
         }
      }
   }

   private void grassPatch(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = var2.nextInt(16);
         int var5;
         int var7 = var1.heightAt(var6, var5 = var2.nextInt(16));
         if (var7 > 62 && this.groundOk(var1, var6, var7 - 1, var5) && !var1.noFeatureAt(var6, var5) && var1.getBlock(var6, var7, var5) == 0) {
            var1.setBlockRaw(var6, var7, var5, 40);
         }
      }
   }

   private void flowers(Chunk var1, Rng var2, int var3) {
      int[] var4 = new int[]{41, 42, 99, 100};

      for (int var5 = 0; var5 < var3; var5++) {
         int var7 = var2.nextInt(16);
         int var6;
         int var8 = var1.heightAt(var7, var6 = var2.nextInt(16));
         if (var8 > 62 && this.groundOk(var1, var7, var8 - 1, var6) && !var1.noFeatureAt(var7, var6) && var1.getBlock(var7, var8, var6) == 0) {
            var1.setBlockRaw(var7, var8, var6, var4[var2.nextInt(var4.length)]);
         }
      }
   }

   private void blueOrchid(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = var2.nextInt(16);
         int var5;
         int var7 = var1.heightAt(var6, var5 = var2.nextInt(16));
         if (var7 > 62 && this.groundOk(var1, var6, var7 - 1, var5) && !var1.noFeatureAt(var6, var5) && var1.getBlock(var6, var7, var5) == 0) {
            var1.setBlockRaw(var6, var7, var5, 43);
         }
      }
   }

   private void ferns(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = var2.nextInt(16);
         int var5;
         int var7 = var1.heightAt(var6, var5 = var2.nextInt(16));
         if (var7 > 62 && this.groundOk(var1, var6, var7 - 1, var5) && !var1.noFeatureAt(var6, var5) && var1.getBlock(var6, var7, var5) == 0) {
            var1.setBlockRaw(var6, var7, var5, 74);
         }
      }
   }

   private void deadBush(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var5 = var2.nextInt(16);
         int var6 = var2.nextInt(16);
         int var7 = var1.heightAt(var5, var6);
         int var8 = var1.getBlock(var5, var7 - 1, var6);
         if (var7 > 62 && !var1.noFeatureAt(var5, var6) && (var8 == 5 || var8 == 29 || var8 == 51) && var1.getBlock(var5, var7, var6) == 0) {
            var1.setBlockRaw(var5, var7, var6, 73);
         }
      }
   }

   private void cactus(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = 1 + var2.nextInt(14);
         int var7 = 1 + var2.nextInt(14);
         int var8 = var1.heightAt(var6, var7);
         int var9 = var1.getBlock(var6, var8 - 1, var7);
         if (var8 > 62 && !var1.noFeatureAt(var6, var7) && (var9 == 5 || var9 == 29)) {
            int var10 = 1 + var2.nextInt(3);
            boolean var11 = true;

            for (int var5 = 0; var5 < var10; var5++) {
               if (var1.getBlock(var6, var8 + var5, var7) != 0) {
                  var11 = false;
               }
            }

            if (var11) {
               for (int var12 = 0; var12 < var10; var12++) {
                  var1.setBlockRaw(var6, var8 + var12, var7, 57);
               }
            }
         }
      }
   }

   private void sugarCane(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var7 = 1 + var2.nextInt(14);
         int var6;
         int var8 = var1.heightAt(var7, var6 = 1 + var2.nextInt(14));
         int var5;
         if (var8 > 63 && !var1.noFeatureAt(var7, var6) && ((var5 = var1.getBlock(var7, var8 - 1, var6)) == 1 || var5 == 5 || var5 == 2 || var5 == 82)) {
            boolean var9 = false;

            for (int[] var13 : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int var14 = var1.getBlock(Math.clamp((long)(var7 + var13[0]), 0, 15), var8 - 1, Math.clamp((long)(var6 + var13[1]), 0, 15));
               if (var14 == 9 || var14 == 31) {
                  var9 = true;
               }
            }

            if (var9) {
               int var16 = 2 + var2.nextInt(3);

               for (int var15 = 0; var15 < var16 && var8 + var15 < 256; var15++) {
                  if (var1.getBlock(var7, var8 + var15, var6) == 0) {
                     var1.setBlockRaw(var7, var8 + var15, var6, 58);
                  }
               }
            }
         }
      }
   }

   private void lilyPads(Chunk var1, Rng var2, int var3) {
      for (int var4 = 0; var4 < var3; var4++) {
         int var6 = var2.nextInt(16);
         int var5;
         int var7 = var1.heightAt(var6, var5 = var2.nextInt(16));
         if (var7 == 62 && var1.getBlock(var6, var7 - 1, var5) == 9 && !var1.noFeatureAt(var6, var5) && var1.getBlock(var6, var7, var5) == 0) {
            var1.setBlockRaw(var6, var7, var5, 56);
         }
      }
   }

   private void pumpkinPatch(Chunk var1, Rng var2) {
      if (var2.chance(0.06)) {
         int var4 = 2 + var2.nextInt(12);
         int var3;
         int var5 = var1.heightAt(var4, var3 = 2 + var2.nextInt(12));
         if (var5 > 62 && this.groundOk(var1, var4, var5 - 1, var3) && !var1.noFeatureAt(var4, var3)) {
            if (var1.getBlock(var4, var5, var3) == 0) {
               var1.setBlockRaw(var4, var5, var3, 59);
            }
         }
      }
   }

   private void melonPatch(Chunk var1, Rng var2) {
      if (var2.chance(0.1)) {
         int var4 = 2 + var2.nextInt(12);
         int var3;
         int var5 = var1.heightAt(var4, var3 = 2 + var2.nextInt(12));
         if (var5 > 62 && this.groundOk(var1, var4, var5 - 1, var3) && !var1.noFeatureAt(var4, var3)) {
            if (var1.getBlock(var4, var5, var3) == 0) {
               var1.setBlockRaw(var4, var5, var3, 60);
            }
         }
      }
   }

   private void mushroomSpot(Chunk var1, Rng var2) {
      int var4 = var2.nextInt(16);
      int var3;
      int var5 = var1.heightAt(var4, var3 = var2.nextInt(16));
      if (var5 > 64 && this.groundOk(var1, var4, var5 - 1, var3) && !var1.noFeatureAt(var4, var3)) {
         int var6 = var1.getSky(var4, var5, var3);
         if (var6 <= 7) {
            if (var1.getBlock(var4, var5, var3) == 0) {
               var1.setBlockRaw(var4, var5, var3, var2.chance(0.5) ? 101 : 102);
            }
         }
      }
   }

   private void oceanFeatures(Chunk var1, Rng var2) {
      Rng var3 = Rng.seed2(this.seed, 844199, var1.cx, var1.cz);
      boolean var4 = this.biomeAt(var1.cx * 16 + 8, var1.cz * 16 + 8) == 1
         && this.nTemp.fbm2((double)(var1.cx * 16 + 8) / 750.0, (double)(var1.cz * 16 + 8) / 750.0, 18, 3) * 0.5 + 0.5 > 0.62;

      for (int var5 = 0; var5 < 10; var5++) {
         int var10 = var2.nextInt(16);
         int var9;
         int var11 = var1.heightAt(var10, var9 = var2.nextInt(16));
         if (var11 < 61 && var1.getBlock(var10, var11 - 1, var9) != 9) {
            if (var4 && var3.chance(0.18)) {
               for (int var15 = 0; var15 < 3 + var3.nextInt(4); var15++) {
                  int var14 = var3.nextInt(3) - 1;
                  int var12 = var3.nextInt(3) - 1;
                  int var13 = var3.nextInt(2);
                  if (var1.getBlock(Math.floorMod(var10 + var14, 16), var11 + var13, Math.floorMod(var9 + var12, 16)) == 0) {
                     var1.setBlockRaw(Math.floorMod(var10 + var14, 16), var11 + var13, Math.floorMod(var9 + var12, 16), var3.chance(0.5) ? 69 : 70);
                  }
               }

               if (var3.chance(0.08)) {
                  var1.setBlockRaw(var10, var11, var9, 68);
               }
            } else if (var3.chance(0.4)) {
               int var7 = 2 + var3.nextInt(5);

               for (int var6 = 0; var6 < var7 && var11 + var6 < 62; var6++) {
                  if (var1.getBlock(var10, var11 + var6, var9) == 9) {
                     var1.setBlockRaw(var10, var11 + var6, var9, 71);
                  }
               }
            } else if (var3.chance(0.5) && var1.getBlock(var10, var11, var9) == 9) {
               var1.setBlockRaw(var10, var11, var9, 72);
            }
         }
      }
   }

   private List<WorldGen.Building> regionBuildings(int var1, int var2) {
      long var3 = (long)var1 << 32 ^ (long)var2 & 4294967295L;
      List var5 = this.regionCache.get(var3);
      if (var5 != null) {
         return var5;
      } else {
         ArrayList var6 = new ArrayList();
         Rng var7 = Rng.seed2(this.seed, 22444, var1, var2);
         var7.nextInt(4);
         if (this.regionCache.size() > 96) {
            this.regionCache.remove(this.regionCache.keySet().iterator().next());
         }

         this.regionCache.put(var3, var6);
         return var6;
      }
   }

   private void stampStructures(Chunk var1, Rng var2) {
      int var3 = Math.floorDiv(var1.cx, 24);
      int var4 = Math.floorDiv(var1.cz, 24);
      boolean var5 = false;

      for (WorldGen.Building var7 : this.regionBuildings(var3, var4)) {
         if (var7.x <= var1.cx * 16 + 15 && var7.z <= var1.cz * 16 + 15 && var7.x + var7.w >= var1.cx * 16 && var7.z + var7.d >= var1.cz * 16) {
            var5 = true;
            switch (var7.type) {
               case 0:
                  this.hut(var1, var7);
                  break;
               case 1:
                  this.farm(var1, var7);
                  break;
               case 2:
                  this.well(var1, var7);
                  break;
               case 3:
                  this.lamp(var1, var7);
                  break;
               case 4:
                  this.ruins(var1, var7);
                  break;
               case 5:
                  this.pyramid(var1, var7);
                  break;
               case 6:
                  this.vault(var1, var7);
                  break;
               case 7:
                  this.witchHut(var1, var7);
            }
         }
      }

      if (var5) {
         for (int var8 = 0; var8 < 16; var8++) {
            for (int var9 = 0; var9 < 16; var9++) {
               var1.noFeature[var9 << 4 | var8] = true;
            }
         }
      }
   }

   private static boolean inChunk(Chunk var0, int var1, int var2) {
      return var1 >= var0.cx * 16 && var1 <= var0.cx * 16 + 15 && var2 >= var0.cz * 16 && var2 <= var0.cz * 16 + 15;
   }

   private void put(Chunk var1, int var2, int var3, int var4, int var5, boolean var6) {
      int var7 = var2 - var1.cx * 16;
      int var8 = var4 - var1.cz * 16;
      if (var7 >= 0 && var7 <= 15 && var8 >= 0 && var8 <= 15 && var3 >= 1 && var3 < 256) {
         int var9 = var1.getBlock(var7, var3, var8);
         if (var9 != 11) {
            if (var6 || var9 == 0 || var9 == 9 || Blocks.replaceable(var9)) {
               var1.setBlockRaw(var7, var3, var8, var5);
            }
         }
      }
   }

   private void box(Chunk var1, int var2, int var3, int var4, int var5, int var6, int var7, int var8, boolean var9, boolean var10) {
      for (int var11 = var2; var11 <= var5; var11++) {
         for (int var12 = var3; var12 <= var6; var12++) {
            for (int var13 = var4; var13 <= var7; var13++) {
               boolean var14 = var11 == var2 || var11 == var5 || var12 == var3 || var12 == var6 || var13 == var4 || var13 == var7;
               if (!var9 || var14) {
                  this.put(var1, var11, var12, var13, var8, var10);
               }
            }
         }
      }
   }

   private void hut(Chunk var1, WorldGen.Building var2) {
      int var3 = var2.variant == 0 ? 8 : (var2.variant == 1 ? 50 : 28);
      int var4 = var2.variant == 0 ? 6 : (var2.variant == 1 ? 48 : 28);
      int var5 = var2.variant == 2 ? 91 : 8;
      int var6 = var2.variant == 1 ? 50 : 47;
      int var7 = var2.x;
      int var8 = var2.z;
      int var9 = var2.x + var2.w - 1;
      int var10 = var2.z + var2.d - 1;
      int var11 = var2.y;

      for (int var12 = var7; var12 <= var9; var12++) {
         for (int var13 = var8; var13 <= var10; var13++) {
            int var15 = this.groundHeight(var12, var13);

            for (int var14 = Math.min(var15, var11); var14 <= Math.max(var15, var11); var14++) {
               this.put(var1, var12, var14, var13, var14 == var11 ? var5 : 2, var14 >= Math.min(var15, var11));
            }

            for (int var23 = var11 + 1; var23 <= var11 + 8; var23++) {
               this.put(var1, var12, var23, var13, 0, true);
            }
         }
      }

      this.box(var1, var7, var11 + 1, var8, var9, var11 + 3, var10, var3, true, false);

      for (int var25 : new int[]{var7, var9}) {
         for (int var19 : new int[]{var8, var10}) {
            this.box(var1, var25, var11 + 1, var19, var25, var11 + 3, var19, var4, false, false);
         }
      }

      this.box(var1, var7, var11 + 4, var8, var9, var11 + 4, var10, var6, false, false);
      int var21 = (var7 + var9) / 2;
      this.put(var1, var21, var11 + 1, var10, 0, true);
      this.put(var1, var21, var11 + 2, var10, 0, true);
      this.put(var1, var7, var11 + 2, (var8 + var10) / 2, 10, true);
      this.put(var1, var9, var11 + 2, (var8 + var10) / 2, 10, true);
      this.put(var1, var7 + 1, var11 + 3, var8 + 1, 103, true);
      this.put(var1, var9 - 1, var11 + 3, var10 - 1, 36, true);
   }

   private void farm(Chunk var1, WorldGen.Building var2) {
      int var7 = var2.x;
      int var8 = var2.z;
      int var9 = var2.x + var2.w - 1;
      int var10 = var2.z + var2.d - 1;
      int var11 = var2.y;

      for (int var6 = var7; var6 <= var9; var6++) {
         for (int var5 = var8; var5 <= var10; var5++) {
            int var4 = this.groundHeight(var6, var5);

            for (int var3 = Math.min(var4, var11); var3 <= Math.max(var4, var11); var3++) {
               this.put(var1, var6, var3, var5, var3 == var11 ? 2 : 2, true);
            }

            for (int var12 = var11 + 1; var12 <= var11 + 3; var12++) {
               this.put(var1, var6, var12, var5, 0, true);
            }
         }
      }

      this.box(var1, var7, var11, var8, var9, var11, var10, 6, false, false);
      int var18 = (var7 + var9) / 2;

      for (int var16 = var8 + 1; var16 <= var10 - 1; var16++) {
         this.put(var1, var18, var11, var16, 9, true);
         int var14 = var18 - var1.cx * 16;
         int var13 = var16 - var1.cz * 16;
         if (var14 >= 0 && var14 < 16 && var13 >= 0 && var13 < 16) {
            var1.setFlow(var14, var11, var13, 8);
         }
      }

      for (int var17 = var7 + 1; var17 <= var9 - 1; var17++) {
         for (int var15 = var8 + 1; var15 <= var10 - 1; var15++) {
            if (var17 != var18) {
               this.put(var1, var17, var11, var15, 2, true);
               this.put(var1, var17, var11 + 1, var15, 98, false);
            }
         }
      }
   }

   private void well(Chunk var1, WorldGen.Building var2) {
      int var3 = var2.y;
      this.box(var1, var2.x, var3, var2.z, var2.x + 2, var3, var2.z + 2, 4, false, true);
      this.put(var1, var2.x + 1, var3, var2.z + 1, 9, true);
      int var4 = var2.x + 1 - var1.cx * 16;
      int var5 = var2.z + 1 - var1.cz * 16;
      if (var4 >= 0 && var4 < 16 && var5 >= 0 && var5 < 16) {
         var1.setFlow(var4, var3, var5, 8);
      }

      for (int var9 : new int[]{var2.x, var2.x + 2}) {
         for (int var13 : new int[]{var2.z, var2.z + 2}) {
            this.box(var1, var9, var3 + 1, var13, var9, var3 + 2, var13, 4, false, false);
         }
      }

      this.box(var1, var2.x, var3 + 3, var2.z, var2.x + 2, var3 + 3, var2.z + 2, 47, false, false);
      this.put(var1, var2.x + 1, var3 + 2, var2.z + 1, 36, false);
   }

   private void lamp(Chunk var1, WorldGen.Building var2) {
      int var3 = this.groundHeight(var2.x, var2.z);
      this.put(var1, var2.x, var3, var2.z, 6, true);
      this.put(var1, var2.x, var3 + 1, var2.z, 6, false);
      this.put(var1, var2.x, var3 + 2, var2.z, 36, false);
   }

   private void ruins(Chunk var1, WorldGen.Building var2) {
      Rng var3 = Rng.seed2(this.seed, 11799, var2.x, var2.z);
      this.box(var1, var2.x, var2.y, var2.z, var2.x + 6, var2.y, var2.z + 6, 4, false, true);

      for (int var4 = var2.x; var4 <= var2.x + 6; var4++) {
         for (int var5 = var2.z; var5 <= var2.z + 6; var5++) {
            boolean var6 = var4 == var2.x || var4 == var2.x + 6 || var5 == var2.z || var5 == var2.z + 6;
            if (var6) {
               int var8 = 1 + var3.nextInt(3);

               for (int var9 = 1; var9 <= var8; var9++) {
                  this.put(var1, var4, var2.y + var9, var5, var3.chance(0.5) ? 34 : 4, false);
               }
            }
         }
      }

      if (var3.chance(0.6)) {
         this.put(var1, var2.x + 3, var2.y + 1, var2.z + 3, 36, false);
      }
   }

   private void pyramid(Chunk var1, WorldGen.Building var2) {
      for (int var3 = 0; var3 < 5; var3++) {
         int var4 = 5 - var3;
         this.box(var1, var2.x + 5 - var4, var2.y + var3, var2.z + 5 - var4, var2.x + 5 + var4, var2.y + var3, var2.z + 5 + var4, 28, false, true);
      }

      this.box(var1, var2.x + 3, var2.y, var2.z + 3, var2.x + 7, var2.y + 2, var2.z + 7, 28, true, true);
      this.put(var1, var2.x + 5, var2.y + 1, var2.z + 5, 93, true);
      this.put(var1, var2.x + 4, var2.y + 1, var2.z + 5, 94, true);
      this.put(var1, var2.x + 6, var2.y + 1, var2.z + 5, 36, true);
      this.put(var1, var2.x + 5, var2.y + 1, var2.z + 3, 0, true);
      this.put(var1, var2.x + 5, var2.y + 2, var2.z + 3, 0, true);
   }

   private void vault(Chunk var1, WorldGen.Building var2) {
      this.box(var1, var2.x, var2.y, var2.z, var2.x + 6, var2.y + 4, var2.z + 6, 24, true, true);
      this.box(var1, var2.x + 1, var2.y + 1, var2.z + 1, var2.x + 5, var2.y + 3, var2.z + 5, 0, false, true);

      for (int var6 : new int[]{var2.x + 1, var2.x + 5}) {
         for (int var10 : new int[]{var2.z + 1, var2.z + 5}) {
            this.box(var1, var6, var2.y + 1, var10, var6, var2.y + 2, var10, 37, false, false);
         }
      }

      this.put(var1, var2.x + 3, var2.y + 4, var2.z + 3, 68, true);
      this.put(var1, var2.x + 3, var2.y + 1, var2.z + 3, 15, true);
      this.put(var1, var2.x + 3, var2.y + 1, var2.z + 2, 93, true);
   }

   private void witchHut(Chunk var1, WorldGen.Building var2) {
      int var3 = Math.max(var2.y, 63);

      for (int var4 = var2.x; var4 <= var2.x + 4; var4++) {
         for (int var5 = var2.z; var5 <= var2.z + 4; var5++) {
            for (int var6 = this.groundHeight(var4, var5); var6 < var3; var6++) {
               this.put(var1, var4, var6, var5, 6, true);
            }

            this.box(var1, var4, var3, var5, var4, var3, var5, 47, false, true);

            for (int var7 = var3 + 1; var7 <= var3 + 8; var7++) {
               this.put(var1, var4, var7, var5, 0, true);
            }
         }
      }

      this.box(var1, var2.x, var3 + 1, var2.z, var2.x + 4, var3 + 3, var2.z + 4, 47, true, false);
      this.box(var1, var2.x, var3 + 4, var2.z, var2.x + 4, var3 + 4, var2.z + 4, 47, false, false);
      this.put(var1, var2.x + 2, var3 + 1, var2.z + 4, 0, true);
      this.put(var1, var2.x + 2, var3 + 2, var2.z + 4, 0, true);
      this.put(var1, var2.x + 1, var3 + 3, var2.z + 1, 103, false);
   }

   private static final class Building {
      final int type;
      final int x;
      final int z;
      final int w;
      final int d;
      final int y;
      final int variant;

      Building(int var1, int var2, int var3, int var4, int var5, int var6, int var7) {
         this.type = var1;
         this.x = var2;
         this.z = var3;
         this.w = var4;
         this.d = var5;
         this.y = var6;
         this.variant = var7;
      }
   }

   public interface WaterPlane {
      int at(int var1, int var2);
   }
}
