package bf.world.gen;

import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MacroPrefabStamper {
   private final WorldGen gen;
   private final World world;
   public final Map<String, Long> stampedCells = new LinkedHashMap<>();
   private final Map<String, Integer> anchorYCache = new LinkedHashMap<>();

   public MacroPrefabStamper(World var1, WorldGen var2) {
      this.world = var1;
      this.gen = var2;

      for (String var6 : new String[]{"great_sluice_dam", "excavator_09", "abyssal_sump_cathedral", "crown_tether_drum"}) {
         this.stampedCells.put(var6, 0L);
      }
   }

   /** v5.9.1 TERRAIN LAW INVERSION: macro prefabs anchor to the NATURAL ground
    * height at the site center. The terrain is never carved to the JSON padY
    * anymore; each prefab's own foundation() columns bridge down to whatever
    * ground is actually there (structure adapts, ground stays natural). */
   private int anchorY(MacroSiteRegistry.ReservedSite var1) {
      Integer var2 = this.anchorYCache.get(var1.id);
      if (var2 == null) {
         var2 = Math.max(8, Math.min(190, this.gen.heightAt((int)Math.round(var1.cx), (int)Math.round(var1.cz))));
         this.anchorYCache.put(var1.id, var2);
      }

      return var2;
   }

   public void stampForChunk(Chunk var1) {
      int var2 = var1.cx * 16;
      int var3 = var1.cz * 16;

      for (MacroSiteRegistry.ReservedSite var5 : this.gen.macroSites.sites()) {
         int var6 = (int)Math.round(var5.cx);
         int var7 = (int)Math.round(var5.cz);
         int var8 = (int)Math.ceil(var5.radius);
         if (var6 + var8 >= var2 && var6 - var8 <= var2 + 15 && var7 + var8 >= var3 && var7 - var8 <= var3 + 15) {
            long var9 = cellCount(var1);
            String var11 = var5.id;
            switch (var11) {
               case "great_sluice_dam":
                  this.stampDam(var5, var1);
                  break;
               case "excavator_09":
                  this.stampExcavator(var5, var1);
                  break;
               case "abyssal_sump_cathedral":
                  this.stampCathedral(var5, var1);
                  break;
               case "crown_tether_drum":
                  this.stampDrum(var5, var1);
            }

            long var13 = cellCount(var1) - var9;
            if (var13 > 0L) {
               this.stampedCells.merge(var5.id, var13, Long::sum);
            }
         }
      }
   }

   private static long cellCount(Chunk var0) {
      long var1 = 0L;

      for (int var3 = 0; var3 < var0.blocks.length; var3++) {
         if (var0.blocks[var3] != 0) {
            var1++;
         }
      }

      return var1;
   }

   private void put(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 255) {
         if (var5 != 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
            var1.setFracRaw(var6, var3, var7, (byte)16);
         } else {
            var1.setBlockRaw(var6, var3, var7, 0);
            var1.setFracRaw(var6, var3, var7, (byte)0);
         }
      }
   }

   private void putForm(Chunk var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      this.put(var1, var2, var3, var4, var5);
      int var8 = var2 - var1.cx * 16;
      int var9 = var4 - var1.cz * 16;
      if (var8 >= 0 && var8 <= 15 && var9 >= 0 && var9 <= 15 && var3 > 0 && var3 < 255) {
         if (var5 != 0 && var6 > 0 && var6 <= 12) {
            var1.setShape(var8, var3, var9, var6 | var7 << 6);
         }
      }
   }

   private void putIfAir(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 255) {
         if (var1.getBlock(var6, var3, var7) == 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
         }
      }
   }

   private void foundation(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15) {
         int var8 = this.gen.heightAt(var2, var4);

         for (int var9 = Math.min(var3 - 1, Math.max(var8, 1)); var9 > 0; var9--) {
            int var10 = var1.getBlock(var6, var9, var7);
            if (var10 != 0 && Blocks.solid(var10) && !Blocks.liquid(var10)) {
               break;
            }

            var1.setBlockRaw(var6, var9, var7, var5);
            var1.setFracRaw(var6, var9, var7, (byte)16);
         }
      }
   }

   private void noFeature(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      if (var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15) {
         var1.markNoFeature(var4, var5);
      }
   }

   private int weather(MacroSiteRegistry.ReservedSite var1, Rng var2, int var3) {
      if (var3 == 0) {
         return 0;
      } else {
         return switch (var1.stratum) {
            case 1 -> var2.chance(0.16) ? (var2.chance(0.5) ? 106 : 81) : var3;
            case 2 -> var2.chance(0.24) ? (var2.chance(0.5) ? 124 : 116) : var3;
            case 3 -> var2.chance(0.1) ? 117 : var3;
            case 4, 5 -> var2.chance(0.12) ? 160 : var3;
            default -> var3;
         };
      }
   }

   private void registerTurbine(int var1, int var2, int var3) {
      for (int[] var5 : this.world.macroTurbines) {
         if (var5[0] == var1 && var5[1] == var2 && var5[2] == var3) {
            return;
         }
      }

      this.world.macroTurbines.add(new int[]{var1, var2, var3});
   }

   private void registerLoot(int var1, int var2, int var3, String var4) {
      ItemRegistry var5 = ItemRegistry.get();
      int var6 = var5.resolve("archive_tablet");
      if (var6 > 0) {
         this.world.pendingLoot.add(new long[]{(long)var1, (long)var2, (long)var3, (long)var6, 1L, 0L});
      }

      this.world.pendingLootLore.put(StructureLoader.posKey((long)var1, (long)var2, (long)var3), var4);
   }

   private boolean ownsCell(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      return var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15;
   }

   private static int siteSalt(double var0) {
      return (int)(Double.doubleToLongBits(var0) & 65535L);
   }

   private static double angDist(double var0, double var2) {
      double var4 = Math.abs(var0 - var2) % 360.0;
      return Math.min(var4, 360.0 - var4);
   }

   private void stampDam(MacroSiteRegistry.ReservedSite var1, Chunk var2) {
      int var3 = (int)Math.round(var1.cx);
      int var4 = (int)Math.round(var1.cz);
      byte var5 = 64;
      int var6 = this.anchorY(var1) - 4;
      int var7 = this.anchorY(var1) + 30;
      int var8 = var2.cx * 16;
      int var9 = var2.cz * 16;
      Rng var10 = Rng.seed2(this.gen.seed(), 54433, siteSalt(var1.cx), siteSalt(var1.cz));

      for (int var11 = var8; var11 < var8 + 16; var11++) {
         for (int var12 = var9; var12 < var9 + 16; var12++) {
            double var13 = Math.hypot((double)var11 - var1.cx, (double)var12 - var1.cz);
            if (!(var13 > (double)(var5 + 10))) {
               this.noFeature(var2, var11, var12);
               double var15 = Math.toDegrees(Math.atan2((double)var12 - var1.cz, (double)var11 - var1.cx));
               double var17 = (var15 % 360.0 + 360.0) % 360.0;
               double var19 = Math.min(Math.min(angDist(var17, 60.0), angDist(var17, 180.0)), angDist(var17, 300.0));
               boolean var21 = var19 < 6.5 && var13 > (double)(var5 - 14) && var13 < (double)(var5 + 14);
               if (var13 > (double)(var5 - 9) && var13 < (double)(var5 + 9)) {
                  for (int var22 = var6; var22 <= var7; var22++) {
                     double var23 = (double)(var22 - var6) / (double)(var7 - var6);
                     double var25 = 8.0 - 3.0 * var23;
                     if (Math.abs(var13 - (double)var5) <= var25) {
                        boolean var27 = var21 && var22 > var6 + 1 && var22 < var6 + 16;
                        if (!var27) {
                           int var28 = this.weather(var1, var10, var22 < var6 + 6 ? 35 : 113);
                           this.put(var2, var11, var22, var12, var28);
                        } else {
                           this.put(var2, var11, var22, var12, 0);
                        }
                     }
                  }

                  this.foundation(var2, var11, var6, var12, 35);
                  this.putForm(var2, var11, var7 + 1, var12, 113, 1, 0);
                  if (var13 >= (double)var5 + 5.2) {
                     this.putForm(var2, var11, var7 + 1, var12, 115, 11, 0);
                  }

                  if (var21) {
                     this.put(var2, var11, var6, var12, 162);
                     this.put(var2, var11, var6 + 1, var12, 0);
                     if (var13 > (double)(var5 + 5)) {
                        this.putIfAir(var2, var11, var6 + 16, var12, 153);
                     }
                  }
               }

               if (var13 > (double)(var5 + 4) && var13 < (double)(var5 + 8) && (Math.abs(var17 % 60.0) < 1.6 || Math.abs(var17 % 60.0 - 60.0) < 1.6)) {
                  this.putIfAir(var2, var11, var7 + 2, var12, 153);
               }

               if (var1.stratum == 1 && var13 > (double)(var5 - 10) && var13 < (double)var5 - 8.6 && var10.chance(0.1)) {
                  this.putIfAir(var2, var11, var6 + 12, var12, 55);
               }
            }
         }
      }

      for (int var14 : new int[]{60, 180, 300}) {
         double var32 = Math.toRadians((double)var14);
         int var33 = var3 + (int)Math.round(Math.cos(var32) * (double)(var5 - 6));
         int var18 = var4 + (int)Math.round(Math.sin(var32) * (double)(var5 - 6));
         this.put(var2, var33, var6 + 1, var18, 150);
         if (this.ownsCell(var2, var33, var18)) {
            this.registerTurbine(var33, var6 + 1, var18);
         }
      }

      if (this.ownsCell(var2, var3, var4 + var5 - 6)) {
         this.registerLoot(
            var3, this.anchorY(var1) + 1, var4 + var5 - 6, "GREAT SLUICE DAM: 'THREE TURBINES HELD THE VALLEY'S POWER. REPAIR THEM AND THE GLOOM RECEDES.'"
         );
      }
   }

   private void stampExcavator(MacroSiteRegistry.ReservedSite var1, Chunk var2) {
      int var3 = (int)Math.round(var1.cx);
      int var4 = (int)Math.round(var1.cz);
      int var5 = this.anchorY(var1);
      int var6 = var2.cx * 16;
      int var7 = var2.cz * 16;
      Rng var8 = Rng.seed2(this.gen.seed(), 58057, siteSalt(var1.cx), siteSalt(var1.cz));

      for (int var9 = var6; var9 < var6 + 16; var9++) {
         for (int var10 = var7; var10 < var7 + 16; var10++) {
            int var11 = var9 - var3;
            int var12 = var10 - var4;
            if (Math.abs(var11) <= 44 && Math.abs(var12) <= 16) {
               this.noFeature(var2, var9, var10);
               if ((Math.abs(var12 - 12) < 2 || Math.abs(var12 + 12) < 2) && Math.abs(var11) <= 32) {
                  this.putForm(var2, var9, var5, var10, 111, 8, 0);
                  if (Math.floorMod(var11, 6) == 0) {
                     this.put(var2, var9, var5 + 1, var10, 109);
                  }

                  this.foundation(var2, var9, var5, var10, 91);
               }

               if (Math.abs(var11) <= 12 && Math.abs(var12) <= 8) {
                  for (int var13 = var5 + 2; var13 <= var5 + 13; var13++) {
                     boolean var14 = Math.abs(var11) >= 11 || Math.abs(var12) >= 7 || var13 == var5 + 2 || var13 == var5 + 13;
                     int var15 = var14 ? this.weather(var1, var8, var13 == var5 + 13 ? 142 : 138) : 0;
                     this.put(var2, var9, var13, var10, var15);
                     if (var14 && var13 == var5 + 7 && Math.floorMod(var11 + 12, 4) == 2) {
                        this.putIfAir(var2, var9, var13 + 1, var10, 156);
                     }
                  }

                  if (Math.abs(var11) <= 12 && Math.abs(var12) <= 8) {
                     this.foundation(var2, var9, var5 + 2, var10, 35);
                  }

                  if (Math.abs(var11) <= 10 && Math.abs(var12) <= 6) {
                     this.put(var2, var9, var5 + 5, var10, 162);
                  }
               }

               if (var11 >= 9 && var11 <= 15 && Math.abs(var12) <= 4) {
                  for (int var20 = var5 + 14; var20 <= var5 + 19; var20++) {
                     boolean var25 = var11 == 9 || var11 == 15 || Math.abs(var12) == 4 || var20 == var5 + 14 || var20 == var5 + 19;
                     int var28 = var25 ? (var20 == var5 + 19 ? 115 : 125) : 0;
                     if (var25 && var20 > var5 + 15 && var20 < var5 + 19 && (var11 == 15 || Math.abs(var12) == 4)) {
                        var28 = 114;
                     }

                     this.put(var2, var9, var20, var10, var28);
                  }
               }

               if (var11 > 12 && var11 <= 40) {
                  int var21 = var12 * var12;
                  if (var21 <= 9) {
                     int var26 = (var11 - 12) / 2;

                     for (int var29 = var5 + 13 + var26; var29 <= var5 + 14 + var26; var29++) {
                        this.putForm(var2, var9, var29, var10, 139, 4, 0);
                     }

                     if (var11 % 3 == 0 && Math.abs(var12) == 3) {
                        this.putForm(var2, var9, var5 + 13 + var26 + 1, var10, 140, 8, 0);
                     }
                  }

                  if (var11 >= 36) {
                     double var27 = Math.hypot((double)(var11 - 39), (double)var12);
                     if (var27 < 6.5 && var27 > 4.5) {
                        this.put(var2, var9, var5 + 13 + 12 + 2, var10, this.weather(var1, var8, 111));
                     }

                     if (var27 <= 4.5 && Math.abs(var27 - 3.0) < 1.2) {
                        this.putForm(var2, var9, var5 + 13 + 12 + 2, var10, 138, 6, 0);
                     }
                  }
               }

               if (var11 <= -12 && var11 >= -18 && Math.abs(var12) <= 7) {
                  for (int var22 = var5 + 2; var22 <= var5 + 9; var22++) {
                     this.put(var2, var9, var22, var10, this.weather(var1, var8, 143));
                  }

                  if (this.ownsCell(var2, var9, var10)) {
                     this.foundation(var2, var9, var5 + 2, var10, 35);
                  }
               }

               if (var12 >= 9 && var12 <= 15 && Math.abs(var11) <= 14) {
                  int var23 = (var12 - 9) / 3;
                  this.putForm(var2, var9, var5 + 2 + var23, var10, 140, 4, 1);
               }
            }
         }
      }

      int[][] var16 = new int[][]{
         {var3 - 14, var5 + 1, var4 + 10, 228},
         {var3 + 2, var5 + 14, var4 - 9, 226},
         {var3 + 26, var5 + 1, var4 - 14, 131},
         {var3 + 26, var5 + 1, var4 + 14, 131}
      };

      for (int[] var24 : var16) {
         this.put(var2, var24[0], var24[1], var24[2], var24[3]);
         this.foundation(var2, var24[0], var24[1], var24[2], 35);
      }

      if (this.ownsCell(var2, var3, var4)) {
         this.registerLoot(var3, var5 + 14, var4, "EXCAVATOR-09: 'THE RIG FROZE MID-CUT. THE ORE IT CAME FOR IS STILL DOWN THERE.'");
      }
   }

   private void stampCathedral(MacroSiteRegistry.ReservedSite var1, Chunk var2) {
      int var3 = (int)Math.round(var1.cx);
      int var4 = (int)Math.round(var1.cz);
      int var5 = this.anchorY(var1);
      int var6 = var2.cx * 16;
      int var7 = var2.cz * 16;
      Rng var8 = Rng.seed2(this.gen.seed(), 23164, siteSalt(var1.cx), siteSalt(var1.cz));
      byte var9 = 19;
      byte var10 = 34;
      int var11 = var5 + 14;
      int var12 = var5 + 20;

      for (int var13 = var6; var13 < var6 + 16; var13++) {
         for (int var14 = var7; var14 < var7 + 16; var14++) {
            int var15 = var13 - var3;
            int var16 = var14 - var4;
            if (Math.abs(var15) <= var9 + 6 && Math.abs(var16) <= var10 + 8) {
               this.noFeature(var2, var13, var14);
               boolean var17 = Math.abs(var15) <= var9 && Math.abs(var16) <= var10;
               if (var17) {
                  this.put(var2, var13, var5, var14, this.weather(var1, var8, 85));
                  if (Math.abs(var15) <= 1) {
                     this.put(var2, var13, var5, var14, 162);
                  }

                  this.foundation(var2, var13, var5, var14, 35);
               }

               if (var17 && (Math.abs(var15) == var9 || Math.abs(var16) == var10)) {
                  boolean var18 = Math.floorMod(var16 + 100, 8) < 2 || Math.floorMod(var15 + 100, 8) < 2;

                  for (int var19 = var5 + 1; var19 <= var11; var19++) {
                     boolean var20 = var19 >= var5 + 6 && var19 <= var5 + 10 && !var18 && Math.floorMod(var16 + var15 + 100, 6) >= 3;
                     int var21;
                     if (var20) {
                        var21 = 155;
                     } else if (var18) {
                        var21 = this.weather(var1, var8, 85);
                     } else {
                        var21 = this.weather(var1, var8, 35);
                     }

                     this.put(var2, var13, var19, var14, var21);
                  }

                  if (var18) {
                     this.putForm(var2, var13, var11, var14, 85, 9, 0);
                  }
               }

               if (!var17 && Math.abs(var15) == var9 + 3 && Math.abs(var16) <= var10 && Math.floorMod(var16 + 100, 8) < 2) {
                  for (int var27 = var5 + 1; var27 <= var11 - 2; var27++) {
                     this.put(var2, var13, var27, var14, this.weather(var1, var8, 85));
                  }
               }

               if (var17 && Math.abs(var16) <= var10 - 1) {
                  int var28 = Math.max(0, var9 - Math.abs(var15));
                  int var31 = var11 + Math.round((float)var28 * 0.3F);
                  this.putForm(var2, var13, var31, var14, 122, 4, var15 > 0 ? 3 : 1);
                  if (Math.abs(var15) == 0) {
                     this.put(var2, var13, var12 - 1, var14, 123);
                  }
               }

               if (var17 && Math.abs(var15) == 8 && Math.floorMod(var16 + 100, 6) == 0) {
                  for (int var29 = var5 + 1; var29 <= var11 - 2; var29++) {
                     this.putForm(var2, var13, var29, var14, 85, 7, 0);
                  }
               }

               if (Math.abs(var15) <= 3 && var16 == var10 - 4) {
                  this.put(var2, var13, var5 + 1, var14, 143);
                  if (var15 == 0) {
                     this.put(var2, var13, var5 + 2, var14, 136);
                  }

                  if (Math.abs(var15) == 2) {
                     this.put(var2, var13, var5 + 2, var14, 130);
                  }
               }
            }
         }
      }

      // v5.9.1: flood the main nave's interior air up to the waterline (the
      // cathedral carries its own sump water now - the terrain is never carved).
      for (int var33 = var6; var33 < var6 + 16; var33++) {
         for (int var34 = var7; var34 < var7 + 16; var34++) {
            int var35n = var33 - var3;
            int var36n = var34 - var4;
            if (Math.abs(var35n) <= var9 - 1 && Math.abs(var36n) <= var10 - 1) {
               for (int var37n = var5 + 1; var37n <= var5 + 12; var37n++) {
                  if (this.ownsCell(var2, var33, var34) && var2.getBlock(var33 - var6, var37n, var34 - var7) == 0) {
                     this.put(var2, var33, var37n, var34, 9);
                  }
               }
            }
         }
      }

      for (int var22 = var6; var22 < var6 + 16; var22++) {
         for (int var23 = var7; var23 < var7 + 16; var23++) {
            int var24 = var22 - var3;
            int var25 = var23 - var4;
            if (Math.abs(var24) <= 6 && var25 >= -var10 - 10 && var25 <= -var10 - 1) {
               this.noFeature(var2, var22, var23);

               for (int var26 = var5 + 1; var26 <= var5 + 30; var26++) {
                  boolean var30 = Math.abs(var24) == 6 || var25 == -var10 - 1 || var25 == -var10 - 10 || var26 == var5 + 30;
                  int var32 = var30 ? this.weather(var1, var8, 85) : 0;
                  if (var26 > var5 + 24 && (Math.abs(var24) == 6 || var25 == -var10 - 1 || var25 == -var10 - 10)) {
                     var32 = 114;
                  }

                  // v5.9.1: the sump-cathedral's own interior is flooded up to
                  // its waterline (the structure carries the water; the terrain
                  // around it is never carved to make a pit anymore).
                  if (var32 == 0 && var26 <= var5 + 12) {
                     var32 = 9;
                  }

                  this.put(var2, var22, var26, var23, var32);
               }

               this.put(var2, var22, var5, var23, 85);
               this.foundation(var2, var22, var5, var23, 35);
            }
         }
      }

      this.putIfAir(var2, var3 - 2, var5 + 26, var4 - var10 - 5, 156);
      this.putIfAir(var2, var3 + 2, var5 + 26, var4 - var10 - 5, 156);
      this.put(var2, var3, var5 + 1, var4 - var10 - 6, 229);
      this.foundation(var2, var3, var5 + 1, var4 - var10 - 6, 35);
      if (this.ownsCell(var2, var3, var4 - var10 - 6)) {
         this.registerLoot(
            var3,
            var5 + 2,
            var4 - var10 - 6,
            "ABYSSAL SUMP-CATHEDRAL: 'DR. OKAFOR SEALED HIMSELF IN WHEN THE VALVES FAILED. POWER THE PUMP; DRAIN THE TRENCH.'"
         );
      }
   }

   private void stampDrum(MacroSiteRegistry.ReservedSite var1, Chunk var2) {
      int var3 = (int)Math.round(var1.cx);
      int var4 = (int)Math.round(var1.cz);
      int var5 = this.anchorY(var1);
      int var6 = var2.cx * 16;
      int var7 = var2.cz * 16;
      Rng var8 = Rng.seed2(this.gen.seed(), 50189, siteSalt(var1.cx), siteSalt(var1.cz));
      byte var9 = 16;
      int var10 = var5 + 24;

      for (int var11 = var6; var11 < var6 + 16; var11++) {
         for (int var12 = var7; var12 < var7 + 16; var12++) {
            int var13 = var11 - var3;
            int var14 = var12 - var4;
            if (Math.abs(var13) <= 22 && Math.abs(var14) <= 22) {
               this.noFeature(var2, var11, var12);
               double var15 = Math.hypot((double)var13, (double)var14);
               if (var15 <= 21.0) {
                  this.put(var2, var11, var5, var12, this.weather(var1, var8, Math.abs(var13) % 6 != 0 && Math.abs(var14) % 6 != 0 ? 125 : 123));
                  this.foundation(var2, var11, var5, var12, 35);
               }

               if (var15 <= (double)(var9 + 1)) {
                  for (int var17 = var5 + 4; var17 <= var10; var17++) {
                     boolean var18 = var15 > (double)(var9 - 3);
                     boolean var19 = var17 == var5 + 4 || var17 == var10 || var17 == var5 + 14;
                     if (var18) {
                        int var20 = var19 ? 123 : this.weather(var1, var8, 125);
                        this.put(var2, var11, var17, var12, var20);
                     } else if (var17 < var10 - 1) {
                        this.put(var2, var11, var17, var12, 0);
                     }
                  }

                  if (var15 <= 2.0) {
                     this.put(var2, var11, var5 + 4 + (var10 - var5 - 4) / 2, var12, 136);
                  }

                  if (var15 <= 1.0 && var14 == 0 && var13 == 0) {
                     this.put(var2, var11, var10 - 2, var12, 228);
                  }
               }

               int var21 = var10 + 1 - var5;
               if (Math.abs(var13) == 21 || Math.abs(var14) == 21) {
                  double var22 = (21.0 - var15) / 21.0;
                  int var24 = var5 + 1 + (int)Math.round((double)(var10 + 1 - var5 - 1) * (1.0 - var22));
                  if (Math.abs(var13) == Math.abs(var14) && var24 > var5) {
                     this.putForm(var2, var11, var24, var12, 111, 8, Math.abs(var13) == Math.abs(var14) ? (var13 > 0 ? 0 : 1) : 0);
                  }
               }

               if (Math.abs(var13) == 12 && Math.abs(var14) == 12) {
                  for (int var23 = var5 + 1; var23 <= var5 + 10; var23++) {
                     this.putForm(var2, var11, var23, var12, 130, 7, 0);
                  }
               }

               if (Math.abs(var13) == 12 && Math.abs(var14) == 12) {
                  this.foundation(var2, var11, var5, var12, 35);
               }

               if (var15 > 19.0 && var15 < 21.0 && (var13 + var14) % 10 == 0) {
                  this.putIfAir(var2, var11, var5 + 1, var12, 153);
               }
            }
         }
      }

      this.put(var2, var3 + 4, var5 + 1, var4, 226);
      if (this.ownsCell(var2, var3, var4)) {
         this.registerLoot(var3 + 4, var5 + 2, var4, "CROWN TETHER DRUM: 'ALIGN THE MIRROR HALL. BURN THE SEAL. SOLIS-ZERO WAITS ABOVE.'");
      }
   }
}
