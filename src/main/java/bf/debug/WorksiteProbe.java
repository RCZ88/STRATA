package bf.debug;

import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.world.Chunk;
import bf.world.World;
import bf.world.gen.StarterMachineSpawner;

public final class WorksiteProbe {
   public static void main(String[] var0) throws Exception {
      BlockRegistry.load();
      ItemRegistry.load();
      World var1 = new World(12345L);
      StarterMachineSpawner var2 = var1.gen.starterMachines;
      System.out.println("[probe] worksite center = " + var2.centerX() + "," + var2.centerZ() + " ground=" + var2.groundLevel());
      int var3 = Math.floorDiv(var2.centerX(), 16);
      int var4 = Math.floorDiv(var2.centerZ(), 16);

      for (int var5 = var3 - 1; var5 <= var3 + 1; var5++) {
         for (int var6 = var4 - 1; var6 <= var4 + 1; var6++) {
            Chunk var7 = new Chunk(var5, var6);
            var1.gen.generateTerrain(var7);
            var1.map.put(Chunk.key(var5, var6), var7);
         }
      }

      for (int var26 = var3 - 1; var26 <= var3 + 1; var26++) {
         for (int var28 = var4 - 1; var28 <= var4 + 1; var28++) {
            Chunk var30 = var1.chunk(var26, var28);
            if (var30.stage == Chunk.Stage.TERRAIN) {
               var1.gen.decorate(var30);
               var1.initLight(var30);
            }
         }
      }

      int var27 = 0;
      int var29 = 0;
      int var31 = 0;
      int var8 = 0;
      int var9 = 0;
      int var10 = 0;
      int var11 = 0;
      boolean var12 = false;
      int var13 = BlockRegistry.get().id("hydro_turbine");
      int var14 = BlockRegistry.get().id("ore_crusher");
      int var15 = BlockRegistry.get().id("thermal_smelter");
      int var16 = BlockRegistry.get().id("relay_pylon");
      int var17 = BlockRegistry.get().id("arc_brazier");
      int var18 = BlockRegistry.get().id("floodlight_tower");
      int var19 = BlockRegistry.get().id("water");

      for (int var20 = var2.centerX() - 9; var20 <= var2.centerX() + 9; var20++) {
         for (int var21 = var2.centerZ() - 9; var21 <= var2.centerZ() + 9; var21++) {
            for (int var22 = var2.groundLevel() - 1; var22 <= var2.groundLevel() + 15; var22++) {
               int var23 = var1.getBlock(var20, var22, var21);
               if (var23 == var13) {
                  var27++;
                  int var24 = var1.fluid.getHeadPressure(var20, var22 + 1, var21);
                  System.out.println("[probe] turbine at " + var20 + "," + var22 + "," + var21 + " head-pressure=" + var24);
                  var9 = Math.max(var9, var24);
               } else if (var23 == var14) {
                  var29++;
               } else if (var23 == var15) {
                  var31++;
               } else if (var23 == var16) {
                  var8++;
               } else if (var23 == var17) {
                  var10++;
               } else if (var23 == var18) {
                  var11++;
               }
            }
         }
      }

      System.out
         .println(
            "[probe] turbines="
               + var27
               + " crushers="
               + var29
               + " smelters="
               + var31
               + " pylons="
               + var8
               + " braziers="
               + var10
               + " floodlights="
               + var11
               + " maxHeads="
               + var9
         );
      var1.electrical.loadDefs();

      for (int var32 = 0; var32 < 200; var32++) {
         var1.electrical.tick();
      }

      System.out
         .println(
            "[probe] knownCells="
               + var1.electrical.knownCells.size()
               + " supply="
               + var1.electrical.totalSupply
               + "W demand="
               + var1.electrical.totalDemand
               + "W brownout="
               + var1.electrical.brownout
         );
      boolean var33 = false;
      boolean var34 = false;

      for (int[] var37 : var1.electrical.knownCells.values()) {
         int var25 = var1.getBlock(var37[0], var37[1], var37[2]);
         if (var25 == var14 && var1.electrical.isCellEnergized(var37[0], var37[1], var37[2])) {
            var33 = true;
         }

         if (var25 == var17 && var1.electrical.isCellEnergized(var37[0], var37[1], var37[2])) {
            var34 = true;
         }
      }

      System.out.println("[probe] crusherEnergized=" + var33 + " brazierEnergized=" + var34);
      World var36 = new World(12345L);
      System.out
         .println(
            "[probe] deterministic placement = "
               + (var36.gen.starterMachines.centerX() == var2.centerX() && var36.gen.starterMachines.centerZ() == var2.centerZ())
         );
      boolean var38 = var27 == 2 && var29 == 1 && var31 == 1 && var8 >= 10 && var9 >= 10 && var1.electrical.knownCells.size() > 0 && var33 && var34;
      System.out.println(var38 ? "WORKSITE PROBE: PASS" : "WORKSITE PROBE: FAIL");
      System.exit(var38 ? 0 : 1);
   }
}
