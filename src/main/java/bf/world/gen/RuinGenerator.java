package bf.world.gen;

import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;
import com.google.gson.Gson;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RuinGenerator {
   private final WorldGen gen;
   private final World world;
   private final List<RuinGenerator.Template> templates = new ArrayList<>();
   private long stampCount;
   private long crumbledCells;
   private long foundationCells;

   public RuinGenerator(World var1, WorldGen var2) {
      this.world = var1;
      this.gen = var2;
      this.loadTemplates();
   }

   private void loadTemplates() {
      String[] var1 = new String[]{
         "vanguard_stasis_pod", "lattice_relay_pylon", "stone_aqueduct", "collapsed_smelter_hall", "cold_forge_monolith", "cold_forge_foundry"
      };
      Gson var2 = new Gson();

      for (String var6 : var1) {
         try (InputStream var7 = RuinGenerator.class.getResourceAsStream("/ruins/" + var6 + ".json")) {
            if (var7 != null) {
               this.templates.add((RuinGenerator.Template)var2.fromJson(new String(var7.readAllBytes(), StandardCharsets.UTF_8), RuinGenerator.Template.class));
            } else {
               System.err.println("[ruins] missing template " + var6);
            }
         } catch (Exception var12) {
            System.err.println("[ruins] template " + var6 + " failed: " + var12);
         }
      }

      System.out.println("[ruins] " + this.templates.size() + " templates loaded");
   }

   public List<RuinGenerator.Template> all() {
      return this.templates;
   }

   public long stampCount() {
      return this.stampCount;
   }

   public long crumbledCells() {
      return this.crumbledCells;
   }

   public long foundationCells() {
      return this.foundationCells;
   }

   public RuinGenerator.Template template(String var1) {
      for (RuinGenerator.Template var3 : this.templates) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public void stampForChunk(Chunk var1, Rng var2) {
      int var3 = var1.cx * 16;
      int var4 = var1.cz * 16;

      for (RuinGenerator.Template var6 : this.templates) {
         if (!(var2.nextFloat() >= var6.chance)) {
            int var7 = var1.biomeAt(8, 8);
            if (this.biomeAllowed(var6, WorldGen.name(var7))) {
               int var8 = var3 + var2.nextInt(Math.max(1, 17 - Math.min(16, var6.size[0])));
               int var9 = var4 + var2.nextInt(Math.max(1, 17 - Math.min(16, var6.size[2])));
               int var10 = Math.max(64, Math.min(256 - var6.size[1] - 2, this.gen.heightAt(var8 + var6.size[0] / 2, var9 + var6.size[2] / 2) + 1));
               this.stampIntersection(var6, var1, var8, var10, var9, var2);
            }
         }
      }
   }

   public String spawnAt(String var1, int var2, int var3, int var4) {
      RuinGenerator.Template var5 = this.template(var1);
      if (var5 == null) {
         return "unknown ruin id (try /ruin list)";
      } else {
         Chunk var6 = this.world.chunkAt(var2, var4);
         if (var6 == null) {
            return "chunk not loaded";
         } else {
            Rng var7 = Rng.seed2(this.world.seed, 12013, var2, var4);
            this.stampIntersection(var5, var6, var2 - var5.size[0] / 2, var3, var4 - var5.size[2] / 2, var7);
            return "stamped " + var5.name + " at " + var2 + "," + var3 + "," + var4;
         }
      }
   }

   private boolean biomeAllowed(RuinGenerator.Template var1, String var2) {
      for (String var6 : var1.biomes) {
         if (var6.equalsIgnoreCase(var2)) {
            return true;
         }
      }

      return false;
   }

   private void stampIntersection(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      this.stampCount++;
      int var7 = var2.cx * 16;
      int var8 = var2.cz * 16;
      int var9 = var1.size[0];
      int var10 = var1.size[2];
      int var11 = Math.max(var3, var7);
      int var12 = Math.min(var3 + var9 - 1, var7 + 15);
      int var13 = Math.max(var5, var8);
      int var14 = Math.min(var5 + var10 - 1, var8 + 15);
      if (var11 <= var12 && var13 <= var14) {
         for (int var15 = var11; var15 <= var12; var15++) {
            for (int var16 = var13; var16 <= var14; var16++) {
               int var17 = var15 - var7;
               int var18 = var16 - var8;
               int var19 = this.gen.heightAt(var15, var16);
               int var20 = Math.max(62, var19);

               for (int var21 = Math.min(var20, var4 - 1); var21 > 0; var21--) {
                  int var22 = var2.getBlock(var17, var21, var18);
                  if (var22 != 0 && Blocks.solid(var22) && !Blocks.liquid(var22)) {
                     break;
                  }

                  var2.setBlockRaw(var17, var21, var18, 91);
                  this.foundationCells++;
               }
            }
         }

         String var23 = var1.id;
         switch (var23) {
            case "vanguard_stasis_pod":
               this.stampPod(var1, var2, var3, var4, var5, var6);
               break;
            case "lattice_relay_pylon":
               this.stampPylon(var1, var2, var3, var4, var5, var6);
               break;
            case "stone_aqueduct":
               this.stampAqueduct(var1, var2, var3, var4, var5, var6);
               break;
            case "collapsed_smelter_hall":
               this.stampSmelter(var1, var2, var3, var4, var5, var6);
               break;
            case "cold_forge_monolith":
               this.stampMonolith(var1, var2, var3, var4, var5, var6);
               break;
            case "cold_forge_foundry":
               this.stampFoundry(var1, var2, var3, var4, var5, var6);
               break;
            default:
               this.stampGenericShell(var1, var2, var3, var4, var5, var6);
         }

         if (var1.id.equals("cold_forge_foundry") || var1.id.equals("collapsed_smelter_hall")) {
            this.stampFixture(var2, var3 + var9 / 2 + 3, var4 + 1, var5 + var10 / 2, 132);
            if (var9 >= 8 && var10 >= 8) {
               this.stampFixture(var2, var3 + 1, var4 + 1, var5 + var10 - 2, 131);
            }
         }

         this.rubbleSkirt(var1, var2, var11, var12, var13, var14, var6);

         for (int var24 = Math.max(0, var11 - var7); var24 <= Math.min(15, var12 - var7); var24++) {
            for (int var26 = Math.max(0, var13 - var8); var26 <= Math.min(15, var14 - var8); var26++) {
               var2.markNoFeature(var24, var26);
            }
         }

         this.preBakeValidation(var1, var2, var3, var4, var5);
      }
   }

   private int pal(RuinGenerator.Template var1, String var2, int var3) {
      String var4 = var1.palette.getOrDefault(var2, "");
      int var5 = var4.isEmpty() ? var3 : Blocks.idOf(var4);
      return var5 > 0 ? var5 : var3;
   }

   private void lootCache(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5) {
      if (var3 >= 0 && var3 < 16 && var5 >= 0 && var5 < 16 && var4 > 0 && var4 < 256) {
         var2.setBlockRaw(var3, var4, var5, 68);
      }

      ItemRegistry var6 = ItemRegistry.get();
      int var7 = var2.cx * 16 + var3;
      int var8 = var2.cz * 16 + var5;

      for (RuinGenerator.Template.Loot var10 : var1.loot) {
         int var11 = var6.resolve(var10.item);
         if (var11 > 0) {
            this.world.pendingLoot.add(new long[]{(long)var7, (long)var4, (long)var8, (long)var11, (long)Math.max(1, var10.count), 0L});
         }
      }

      if (!var1.lore.isEmpty()) {
         this.world.pendingLoot.add(new long[]{(long)var7, (long)var4, (long)var8, -1L, 0L, 0L});
      }
   }

   private void stampFixture(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 256) {
         if (var1.getBlock(var6, var3, var7) == 0) {
            var1.setBlockRaw(var6, var3, var7, var5);
         }
      }
   }

   private void stampPod(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "wall", 39);
      int var8 = this.pal(var1, "glass", 10);
      int var9 = this.pal(var1, "floor", 91);
      int var10 = this.pal(var1, "core", 109);
      int var11 = var1.size[0];
      int var12 = var1.size[2];

      for (int var13 = 0; var13 < var11; var13++) {
         for (int var14 = 0; var14 < var12; var14++) {
            double var15 = ((double)var13 - (double)(var11 - 1) / 2.0) / ((double)var11 / 2.0);
            double var17 = ((double)var14 - (double)(var12 - 1) / 2.0) / ((double)var12 / 2.0);
            double var19 = var15 * var15 + var17 * var17;
            if (!(var19 > 1.0)) {
               int var21 = var3 - var2.cx * 16 + var13;
               int var22 = var5 - var2.cz * 16 + var14;
               if (var21 >= 0 && var21 <= 15 && var22 >= 0 && var22 <= 15) {
                  boolean var23 = var19 > 0.42;

                  for (int var24 = 0; var24 < var1.size[1]; var24++) {
                     int var25;
                     if (var24 == 0) {
                        var25 = var9;
                     } else if (var24 == var1.size[1] - 1 && !var23) {
                        var25 = var8;
                     } else if (var23) {
                        var25 = var7;
                     } else if (var24 == 2 && var13 == var11 / 2 && var14 == var12 / 2) {
                        var25 = var10;
                     } else {
                        var25 = 0;
                     }

                     if (var25 != 0 && var6.nextFloat() < var1.damage * 0.25F) {
                        var25 = 110;
                     }

                     var2.setBlockRaw(var21, var4 + var24, var22, var25);
                  }
               }
            }
         }
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + var11 / 2 - var2.cx * 16, 16), var4 + 1, Math.floorMod(var5 + var12 / 2 - var2.cz * 16, 16));
   }

   private void stampPylon(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "frame", 39);
      int var8 = this.pal(var1, "tip", 22);
      int var9 = this.pal(var1, "floor", 91);
      int var10 = var3 - var2.cx * 16;
      int var11 = var5 - var2.cz * 16;
      if (var10 >= 0 && var10 <= 15 && var11 >= 0 && var11 <= 15) {
         int var12 = var1.size[1];
         int var13 = 2 + var6.nextInt(Math.max(2, var12 - 4));

         for (int var14 = 0; var14 <= var13; var14++) {
            var2.setBlockRaw(var10, var4 + var14, var11, var14 == 0 ? var9 : var7);
            if (var14 > 0 && var14 < 4) {
               if (var10 + 1 < 16) {
                  var2.setBlockRaw(var10 + 1, var4 + var14, var11, var6.nextFloat() < 0.4F ? var7 : 0);
               }

               if (var10 - 1 >= 0) {
                  var2.setBlockRaw(var10 - 1, var4 + var14, var11, var6.nextFloat() < 0.4F ? var7 : 0);
               }
            }
         }

         int var17 = var12 - var13;

         for (int var15 = 0; var15 < var17; var15++) {
            int var16 = var10 + 1 + var15;
            if (var16 > 15) {
               break;
            }

            var2.setBlockRaw(var16, var4 + 1, var11, var15 == var17 - 1 ? var8 : (var6.nextFloat() < 0.3F ? 110 : var7));
         }

         this.lootCache(var1, var2, var10, var4 + 1, Math.min(15, var11 + 2));
      }
   }

   private void stampAqueduct(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "wall", 35);
      int var8 = this.pal(var1, "deck", 91);
      int var9 = this.pal(var1, "pillar", 28);
      byte var10 = 9;
      int var11 = var1.size[0];
      int var12 = var1.size[2];
      int var13 = var4 + var1.size[1] - 4;

      for (int var14 = 0; var14 < var12; var14++) {
         for (int var15 = 0; var15 < var11; var15++) {
            int var16 = var3 - var2.cx * 16 + var15;
            int var17 = var5 - var2.cz * 16 + var14;
            if (var16 >= 0 && var16 <= 15 && var17 >= 0 && var17 <= 15) {
               boolean var18 = var15 == 0 || var15 == var11 - 1;
               boolean var19 = var18 || var14 % 5 == 0;
               var2.setBlockRaw(var16, var13, var17, var8);
               if (var18) {
                  var2.setBlockRaw(var16, var13 + 1, var17, var7);
                  var2.setBlockRaw(var16, var13 + 2, var17, var7);
               } else if (var15 != 1 && var15 != var11 - 2) {
                  var2.setBlockRaw(var16, var13 + 1, var17, var10);
                  var2.setFlow(var16, var13 + 1, var17, 8);
               } else {
                  var2.setBlockRaw(var16, var13 + 1, var17, var7);
               }

               if (var19) {
                  int var20 = this.gen.heightAt(var2.cx * 16 + var16, var2.cz * 16 + var17);
                  int var21 = Math.max(62, var20);
                  int var22 = var13 - 2;

                  for (int var23 = var22; var23 >= Math.min(var21, var4 - 2); var23--) {
                     double var24 = (double)(var22 - var23) / (double)Math.max(1, var22 - Math.min(var21, var4 - 2));
                     boolean var26 = var24 < 0.55 || var18 || var15 >= 2 && var15 <= var11 - 3 && var14 % 10 < 2;
                     if (var26) {
                        var2.setBlockRaw(var16, var23, var17, var24 > 0.8 ? var9 : var7);
                     }
                  }
               }

               if (var6.nextFloat() < var1.damage * 0.3F) {
                  int var27 = var13 + 1 + var6.nextInt(2);
                  if (var2.getBlock(var16, var27, var17) != 0) {
                     var2.setBlockRaw(var16, var27, var17, 110);
                  }
               }
            }
         }
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + var11 / 2 - var2.cx * 16, 16), var13 + 3, Math.floorMod(var5 + var12 / 2 - var2.cz * 16, 16));
   }

   private void stampSmelter(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "wall", 35);
      int var8 = this.pal(var1, "arch", 25);
      int var9 = this.pal(var1, "pillar", 39);
      int var10 = this.pal(var1, "scorched", 86);
      int var11 = this.pal(var1, "floor", 107);
      int var12 = this.pal(var1, "heat", 92);
      int var13 = var1.size[0];
      int var14 = var1.size[2];
      int var15 = var1.size[1];

      for (int var16 = 0; var16 < var14; var16++) {
         for (int var17 = 0; var17 < var13; var17++) {
            int var18 = var3 - var2.cx * 16 + var17;
            int var19 = var5 - var2.cz * 16 + var16;
            if (var18 >= 0 && var18 <= 15 && var19 >= 0 && var19 <= 15) {
               var2.setBlockRaw(var18, var4, var19, var6.nextFloat() < var1.damage * 0.5F ? 110 : var11);
               boolean var20 = var17 == 0 || var17 == var13 - 1 || var16 == 0 || var16 == var14 - 1;
               boolean var21 = var16 % 3 == 0 && (var17 % 4 == 0 || var17 == var13 / 2);

               for (int var22 = 1; var22 < var15; var22++) {
                  int var23 = 0;
                  if (var20) {
                     var23 = var22 == var15 - 1 ? var8 : (var6.nextFloat() < var1.damage * 0.4F ? 110 : var7);
                  } else if (var21) {
                     var23 = var10;
                  } else if (var17 % 6 == 3 && var16 % 4 == 2) {
                     var23 = var9;
                  }

                  if (var23 != 0) {
                     var2.setBlockRaw(var18, var4 + var22, var19, var23);
                  }
               }

               if (!var20 && var17 > 2 && var17 < var13 - 3 && var16 % 3 == 1 && var6.nextFloat() < 0.35F) {
                  var2.setBlockRaw(var18, var4, var19, var12);
               }
            }
         }
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + var13 / 2 - var2.cx * 16, 16), var4 + 1, Math.floorMod(var5 + 2 - var2.cz * 16, 16));
   }

   private void stampMonolith(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "plate", 109);
      int var8 = this.pal(var1, "pillar", 35);
      int var9 = this.pal(var1, "accent", 37);
      int var10 = this.pal(var1, "light", 68);
      int var11 = var1.size[0];
      int var12 = var1.size[2];
      int var13 = var1.size[1];

      for (int var14 = 0; var14 < var12; var14++) {
         for (int var15 = 0; var15 < var11; var15++) {
            int var16 = var3 - var2.cx * 16 + var15;
            int var17 = var5 - var2.cz * 16 + var14;
            if (var16 >= 0 && var16 <= 15 && var17 >= 0 && var17 <= 15) {
               boolean var18 = var15 < 2 || var15 >= var11 - 2 || var14 < 2 || var14 >= var12 - 2;
               boolean var19 = Math.abs(var15 - var11 / 2) < 3 && Math.abs(var14 - var12 / 2) < 3;
               var2.setBlockRaw(var16, var4, var17, var7);
               var2.setBlockRaw(var16, var4 - 1, var17, var7);
               if (var18) {
                  for (int var21 = 1; var21 <= 3; var21++) {
                     var2.setBlockRaw(var16, var4 + var21, var17, var21 == 2 && (var15 + var14) % 6 == 0 ? var10 : var7);
                  }
               } else if (var19) {
                  var2.setBlockRaw(var16, var4 + 1, var17, var9);
               } else if (var15 % 6 == 3 && var14 % 6 == 3) {
                  for (int var20 = 1; var20 <= var13 - 2; var20++) {
                     var2.setBlockRaw(var16, var4 + var20, var17, var8);
                  }

                  var2.setBlockRaw(var16, var4 + var13 - 1, var17, var9);
               }
            }
         }
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + 2 - var2.cx * 16, 16), var4 + 1, Math.floorMod(var5 + 2 - var2.cz * 16, 16));
   }

   private void stampFoundry(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "plate", 109);
      int var8 = this.pal(var1, "pillar", 35);
      int var9 = this.pal(var1, "accent", 37);
      int var10 = this.pal(var1, "light", 68);
      int var11 = this.pal(var1, "tank", 115);
      int var12 = var1.size[0];
      int var13 = var1.size[2];
      int var14 = var1.size[1];

      for (int var15 = 0; var15 < var13; var15++) {
         for (int var16 = 0; var16 < var12; var16++) {
            int var17 = var3 - var2.cx * 16 + var16;
            int var18 = var5 - var2.cz * 16 + var15;
            if (var17 >= 0 && var17 <= 15 && var18 >= 0 && var18 <= 15) {
               boolean var19 = var16 < 2 || var16 >= var12 - 2 || var15 < 2 || var15 >= var13 - 2;
               boolean var20 = Math.abs(var16 - var12 / 2) < 3 && Math.abs(var15 - var13 / 2) < 3;
               var2.setBlockRaw(var17, var4, var18, var7);
               var2.setBlockRaw(var17, var4 - 1, var18, var7);
               if (var19) {
                  for (int var36 = 1; var36 <= 3; var36++) {
                     var2.setBlockRaw(var17, var4 + var36, var18, var36 == 2 && (var16 + var15) % 6 == 0 ? var10 : var7);
                  }
               } else if (var20) {
                  if (var16 == var12 / 2 && var15 == var13 / 2) {
                     var2.setBlockRaw(var17, var4, var18, var9);
                  }
               } else if (var16 % 6 == 3 && var15 % 6 == 3) {
                  for (int var21 = 1; var21 <= var14 - 2; var21++) {
                     var2.setBlockRaw(var17, var4 + var21, var18, var8);
                  }

                  var2.setBlockRaw(var17, var4 + var14 - 1, var18, var9);
               }
            }
         }
      }

      for (int var25 = 0; var25 < 4; var25++) {
         int var27;
         int var29;
         if (var25 < 2) {
            var27 = var3 + var12 / 2 - 2;
            var29 = var5 + (var25 == 0 ? 0 : var13 - 4);
         } else {
            var27 = var3 + (var25 == 2 ? 0 : var12 - 4);
            var29 = var5 + var13 / 2 - 2;
         }

         for (int var31 = 0; var31 < 5; var31++) {
            for (int var33 = 0; var33 < 4; var33++) {
               for (int var35 = 0; var35 < 3; var35++) {
                  int var37 = var27 - var2.cx * 16 + var31;
                  int var22 = var29 - var2.cz * 16 + var33;
                  int var23 = var4 + 4 + var35;
                  if (var37 >= 0 && var37 <= 15 && var22 >= 0 && var22 <= 15 && var23 < 256) {
                     boolean var24 = var31 == 0 || var31 == 4 || var33 == 0 || var33 == 3 || var35 == 0 || var35 == 2;
                     if (var24) {
                        var2.setBlockRaw(var37, var23, var22, var11);
                     } else {
                        var2.setBlockRaw(var37, var23, var22, 9);
                        var2.setFlow(var37, var23, var22, 8);
                     }
                  }
               }
            }
         }
      }

      int var26 = var3 + var12 / 2;
      int var28 = var5 + var13 / 2;
      boolean var30 = false;

      for (int[] var34 : this.world.foundryCenters) {
         if (var34[0] == var26 && var34[2] == var28) {
            var30 = true;
            break;
         }
      }

      if (!var30) {
         this.world.foundryCenters.add(new int[]{var26, var4, var28});
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + 2 - var2.cx * 16, 16), var4 + 1, Math.floorMod(var5 + 2 - var2.cz * 16, 16));
   }

   private void rubbleSkirt(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, int var6, Rng var7) {
      if (var1.skirt) {
         int var8 = var2.cx * 16;
         int var9 = var2.cz * 16;

         for (int var10 = var3 - 5; var10 <= var4 + 5; var10++) {
            for (int var11 = var5 - 5; var11 <= var6 + 5; var11++) {
               int var12 = var10 - var8;
               int var13 = var11 - var9;
               if (var12 >= 0 && var12 <= 15 && var13 >= 0 && var13 <= 15 && (var10 < var3 || var10 > var4 || var11 < var5 || var11 > var6)) {
                  int var14 = Math.max(Math.max(var3 - var10, var10 - var4), Math.max(var5 - var11, var11 - var6));
                  if (var14 >= 1 && var14 <= 5) {
                     int var15 = var2.heightAt(var12, var13) - 1;
                     if (var15 >= 1 && var15 + 1 < 256) {
                        int var16 = var2.getBlock(var12, var15, var13);
                        boolean var17 = var16 >= 126 && var16 <= 129;
                        if (var16 > 0 && !var17 && Blocks.solid(var16) && !Blocks.liquid(var16) && var16 != 110 && var2.getBlock(var12, var15 + 1, var13) == 0) {
                           if (var14 <= 2) {
                              if (!(var7.nextFloat() >= 0.55F)) {
                                 int var18 = var14 == 1 && var7.nextFloat() < 0.4F ? 128 : (var7.nextFloat() < 0.6F ? 126 : 127);
                                 var2.setBlockRaw(var12, var15, var13, var18);
                              }
                           } else if (var7.nextFloat() < 0.08F) {
                              var2.setBlockRaw(var12, var15, var13, 129);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void stampGenericShell(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5, Rng var6) {
      int var7 = this.pal(var1, "wall", 35);
      int var8 = this.pal(var1, "floor", 91);
      int var9 = var1.size[0];
      int var10 = var1.size[2];
      int var11 = var1.size[1];

      for (int var12 = 0; var12 < var10; var12++) {
         for (int var13 = 0; var13 < var9; var13++) {
            int var14 = var3 - var2.cx * 16 + var13;
            int var15 = var5 - var2.cz * 16 + var12;
            if (var14 >= 0 && var14 <= 15 && var15 >= 0 && var15 <= 15) {
               var2.setBlockRaw(var14, var4, var15, var8);
               if (var13 == 0 || var13 == var9 - 1 || var12 == 0 || var12 == var10 - 1) {
                  for (int var16 = 1; var16 < var11; var16++) {
                     var2.setBlockRaw(var14, var4 + var16, var15, var6.nextFloat() < var1.damage ? 110 : var7);
                  }
               }
            }
         }
      }

      this.lootCache(var1, var2, Math.floorMod(var3 + var9 / 2 - var2.cx * 16, 16), var4 + 1, Math.floorMod(var5 + var10 / 2 - var2.cz * 16, 16));
   }

   private void preBakeValidation(RuinGenerator.Template var1, Chunk var2, int var3, int var4, int var5) {
      int var6 = var2.cx * 16 + 8;
      int var7 = var2.cz * 16 + 8;
      this.world.structural.validateNow(var6, var4 + var1.size[1] / 2, var7);
      int var8 = var2.cx * 16;
      int var9 = var2.cz * 16;
      int var10 = var1.size[0];
      int var11 = var1.size[2];
      int var12 = var1.size[1];

      for (int var13 = 0; var13 < var11; var13++) {
         for (int var14 = 0; var14 < var10; var14++) {
            int var15 = var3 - var2.cx * 16 + var14;
            int var16 = var5 - var2.cz * 16 + var13;
            if (var15 >= 0 && var15 <= 15 && var16 >= 0 && var16 <= 15) {
               for (int var17 = 1; var17 < var12 + 4; var17++) {
                  int var18 = var4 + var17;
                  if (var18 < 0 || var18 >= 256) {
                     break;
                  }

                  int var19 = var2.getBlock(var15, var18, var16);
                  if (var19 > 0 && Blocks.structural(var19)) {
                     float var20 = this.world.stressAt(var8 + var15, var18, var9 + var16);
                     if (var20 >= 1.0F) {
                        var2.setBlockRaw(var15, var18, var16, 110);
                        var2.stress[Chunk.idx(var15, var18, var16)] = 0;
                        this.crumbledCells++;
                     }
                  }
               }
            }
         }
      }

      this.world.structural.validateNow(var6, var4 + var1.size[1] / 2, var7);
   }

   public static final class Template {
      public String id;
      public String name;
      public String tier;
      public float chance;
      public String[] biomes;
      public int[] size;
      public Map<String, String> palette = new HashMap<>();
      public String lore = "";
      public List<RuinGenerator.Template.Loot> loot = new ArrayList<>();
      public float damage = 0.3F;
      public boolean skirt;

      public static final class Loot {
         public String item;
         public int count;
      }
   }
}
