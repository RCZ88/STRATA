package bf.world.gen;

import bf.game.Blocks;
import bf.util.Rng;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CampSpawner {
   private final WorldGen gen;
   private final World world;
   public final Map<Integer, Integer> stamped = new LinkedHashMap<>();
   // ---------------------------------------------------------------------
   // STAGE-3A: the socket's authored structure, honored. Every campSocket in
   // macro_sites.json carries a `structure` pick (MacroSiteRegistry rolls
   // one deterministically from the socket's `structures` list:
   // habitat_theta_7 / perimeter_watchtower / raider_camp_outpost /
   // industrial_kiln_foundry ...) - before Stage-3A CampSpawner IGNORED it
   // and stamped the same hard-coded tent ring everywhere. Now the chosen
   // template stamps BESIDE the camp disc (pushed radially outward from
   // world origin by the disc radius + a margin, so the proven camp core -
   // tents, sentry turret, transformer, loot pod, CampSystem spawn - stays
   // byte-identical while the socket's structure makes the camp read as
   // what it IS). The stamps ride the FULL structure path (building mode:
   // the template's own support columns adapt down to the real ground, the
   // terrain never changes) and are memoized per socket for the headless
   // battery + provenance.
   // ---------------------------------------------------------------------
   /** socketKey -> the honored structure key ("<stratum>#<index>"). */
   public final Map<String, String> campStructures = new LinkedHashMap<>();
   /** socketKey -> {ax, ay, az} of the honored structure placement. */
   public final Map<String, int[]> campStructureAnchor = new LinkedHashMap<>();
   /** socketKey|structureKey -> stamped cell count (the full footprint,
   * across chunks, per SOCKET so neighbor sockets sharing a structure pick
   * never pollute each other's accounting). */
   public final Map<String, Long> campStructureCells = new LinkedHashMap<>();
   private final Map<String, int[]> campStructureCache = new LinkedHashMap<>();

   public CampSpawner(World var1, WorldGen var2) {
      this.world = var1;
      this.gen = var2;
   }

   public void stampForChunk(Chunk var1) {
      int var2 = var1.cx * 16;
      int var3 = var1.cz * 16;
      int[] var4 = new int[]{1, 2};
      int var5 = var4.length;

      for (int var6 = 0; var6 < var5; var6++) {
         Integer var7 = var4[var6];
         List var8 = this.gen.macroSites.campSockets(var7);

         for (int var9 = 0; var9 < var8.size(); var9++) {
            MacroSiteRegistry.CampSocket var10 = (MacroSiteRegistry.CampSocket)var8.get(var9);
            int var11 = (int)Math.round(var10.cx);
            int var12 = (int)Math.round(var10.cz);
            int var13 = (int)Math.ceil(var10.radius) + 3;
            if (var11 + var13 >= var2 && var11 - var13 <= var2 + 15 && var12 + var13 >= var3 && var12 - var13 <= var3 + 15) {
               this.stampCamp(var10, var9, var1);
            }

            // STAGE-3A: honor the socket's authored structure - the template
            // stamps its own intersection in EVERY chunk its footprint
            // touches (independently of the smaller camp disc).
            this.stampSocketStructure(var10, var7.intValue(), var9, var1);
         }
      }
   }

   /** Resolve (once, memoized) where the socket's chosen structure lands:
   * anchored at the authored anchor, pushed radially outward from world
   * origin by (disc radius + 6 + half the larger footprint axis) so the
   * template sits beside the camp, not on its tents. Returns null when the
   * socket has no stampable template (unknown key or StructureLoader not
   * wired) - the hard-coded camp core still stamps in that case. */
   private int[] socketStructureAt(MacroSiteRegistry.CampSocket var1, int var2, int var3) {
      String var4 = var2 + "#" + var3;
      int[] var5 = this.campStructureCache.get(var4);
      if (var5 != null) {
         return var5.length == 0 ? null : var5;
      } else {
         String var6 = var1.structure;
         StructureLoader.Landmark var7 = var6 != null && this.gen.landmarks != null
            ? this.gen.landmarks.get(var6)
            : null;
         if (var7 == null) {
            if (var6 != null) {
               System.out.println("[camps] socket " + var4 + " structure '" + var6 + "' has no loaded template - keeping the procedural camp core");
            }

            this.campStructureCache.put(var4, new int[0]);
            return null;
         } else {
            double var8 = Math.hypot(var1.cx, var1.cz);
            double var10 = var8 > 1.0E-4 ? var1.cx / var8 : 1.0;
            double var12 = var8 > 1.0E-4 ? var1.cz / var8 : 0.0;
            int var14 = (int)Math.round(var1.cx + var10 * (var1.radius + 6.0 + (double)Math.max(var7.w, var7.d) / 2.0));
            int var15 = (int)Math.round(var1.cz + var12 * (var1.radius + 6.0 + (double)Math.max(var7.w, var7.d) / 2.0));
            // the authored anchor lands at the push-out point (anchorX/Z
            // offsets INSIDE the template), at the camp's own ground level
            // - the template's support columns adapt down from there.
            int var16 = Math.max(64, this.gen.heightAt((int)Math.round(var1.cx), (int)Math.round(var1.cz)));
            int var17 = var14 - (var7.hasAnchor ? var7.anchorX : var7.w / 2);
            int var18 = var15 - (var7.hasAnchor ? var7.anchorZ : var7.d / 2);
            int[] var19 = new int[]{var17, var16, var18};
            this.campStructureCache.put(var4, var19);
            this.campStructures.put(var4, var6);
            this.campStructureAnchor.put(var4, var19);
            return var19;
         }
      }
   }

   /** Stamp the socket's chosen structure where it intersects this chunk
   * (building mode: support columns down, no terrain modification) and
   * count the cells for the battery. */
   private void stampSocketStructure(MacroSiteRegistry.CampSocket var1, int var2, int var3, Chunk var4) {
      int[] var5 = this.socketStructureAt(var1, var2, var3);
      if (var5 != null) {
         StructureLoader.Landmark var6 = this.gen.landmarks.get(var1.structure);
         if (var5[0] < var4.cx * 16 + 16 && var5[0] + var6.w > var4.cx * 16 && var5[2] < var4.cz * 16 + 16 && var5[2] + var6.d > var4.cz * 16) {
            StructureLoader.Placement var7 = new StructureLoader.Placement();
            var7.landmark = var6;
            var7.ax = var5[0];
            var7.ay = var5[1];
            var7.az = var5[2];
            var7.medianY = var5[1] - 1;
            long var8 = this.gen.landmarks.stampCampSocket(var7, var4);
            if (var8 > 0L) {
               this.campStructureCells.merge(var2 + "#" + var3 + "|" + var6.key, var8, Long::sum);
            }
         }
      }
   }

   private void stampCamp(MacroSiteRegistry.CampSocket var1, int var2, Chunk var3) {
      int var4 = (int)Math.round(var1.cx);
      int var5 = (int)Math.round(var1.cz);
      int var6 = var3.cx * 16;
      int var7 = var3.cz * 16;
      int var8 = Math.max(64, this.gen.heightAt(var4, var5));
      Rng var9 = Rng.seed2(this.gen.seed(), 50345, siteSalt(var1.cx), siteSalt(var1.cz));
      boolean var10 = false;

      for (int var11 = var6; var11 < var6 + 16; var11++) {
         for (int var12 = var7; var12 < var7 + 16; var12++) {
            int var13 = var11 - var4;
            int var14 = var12 - var5;
            double var15 = Math.hypot((double)var13, (double)var14);
            if (!(var15 > var1.radius + 4.0)) {
               this.noFeature(var3, var11, var12);
               var10 = true;
               // v5.9.1 TERRAIN LAW: the camp skirt that terraformed the 4-block
               // ring around each camp to the camp's Y is REMOVED - the ground
               // never changes for a structure. The camp's own disc + foundation
               // columns adapt down to whatever ground is actually there.
               if (var15 <= var1.radius) {
                  this.put(var3, var11, var8, var12, var15 < 6.5 ? 162 : 4);
                  this.foundation(var3, var11, var8, var12, 4);
                  if (var15 > var1.radius - 2.0 && var15 < var1.radius) {
                     if ((var13 + var14) % 3 == 0) {
                        this.putForm(var3, var11, var8 + 1, var12, 111, 8, 0);
                     } else if ((var13 + var14) % 6 == 3) {
                        this.put(var3, var11, var8 + 1, var12, 103);
                     }
                  }

                  if (Math.abs(var13 - 5) < 2 && Math.abs(var14 - 5) < 2) {
                     for (int var17 = var8 + 1; var17 <= var8 + 3; var17++) {
                        this.put(var3, var11, var17, var12, 111);
                     }

                     if (var13 == 5 && var14 == 5) {
                        this.put(var3, var11, var8 + 4, var12, 227);
                        if (this.ownsCell(var3, var11, var12)) {
                           boolean var23 = false;

                           for (int[] var19 : this.world.campTurrets) {
                              if (var19[0] == var11 && var19[1] == var8 + 4 && var19[2] == var12) {
                                 var23 = true;
                                 break;
                              }
                           }

                           if (!var23) {
                              this.world.campTurrets.add(new int[]{var11, var8 + 4, var12, var1.stratum, var2});
                           }
                        }
                     }
                  }

                  if (var13 == 6 && var14 == 6) {
                     this.put(var3, var11, var8 + 1, var12, 228);
                  }

                  if (var13 == 5 && var14 == 6) {
                     for (int var24 = var8 + 1; var24 <= var8 + 4; var24++) {
                        this.put(var3, var11, var24, var12, 189);
                     }
                  }

                  if (inTent(var13, var14, -6, -3) || inTent(var13, var14, -6, 3)) {
                     for (int var25 = var8 + 1; var25 <= var8 + 3; var25++) {
                        boolean var28 = var25 == var8 + 1 || Math.abs(var14 % 5) == 2 || var25 == var8 + 3;
                        this.put(var3, var11, var25, var12, var28 ? 8 : 0);
                     }

                     this.putForm(var3, var11, var8 + 3, var12, 8, 1, 0);
                  }

                  if ((var14 == -3 || var14 == 3) && Math.abs(var13 + 6) <= 1 && var13 % 2 == 0) {
                     this.put(var3, var11, var8 + 4, var12, 6);
                  }

                  if (var13 == 0 && var14 == 0) {
                     this.put(var3, var11, var8 + 1, var12, 229);
                  }

                  if (var1.stratum == 2 && var15 < 6.0 && var9.chance(0.2)) {
                     this.putIfAir(var3, var11, var8 + 1, var12, 116);
                  }
               }
            }
         }
      }

      if (var10 && this.ownsCell(var3, var4, var5)) {
         boolean var20 = false;

         for (int[] var22 : this.world.campCenters) {
            if (var22[4] == var2 && var22[3] == var1.stratum) {
               var20 = true;
               break;
            }
         }

         if (!var20) {
            this.world.campCenters.add(new int[]{var4, var8 + 1, var5, var1.stratum, var2});
            this.stamped.merge(var1.stratum, 1, Integer::sum);
         }
      }
   }

   private static int siteSalt(double var0) {
      return (int)(Double.doubleToLongBits(var0) & 65535L);
   }

   private static boolean inTent(int var0, int var1, int var2, int var3) {
      return var0 >= var2 && var0 <= var2 + 4 && var1 >= var3 - 2 && var1 <= var3 + 2;
   }

   private void put(Chunk var1, int var2, int var3, int var4, int var5) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var4 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15 && var3 > 0 && var3 < 255) {
         var1.setBlockRaw(var6, var3, var7, var5);
         if (var5 != 0) {
            var1.setFracRaw(var6, var3, var7, (byte)16);
         } else {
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

   private void skirtColumn(Chunk var1, int var2, int var3, double var4) {
      int var6 = var2 - var1.cx * 16;
      int var7 = var3 - var1.cz * 16;
      if (var6 >= 0 && var6 <= 15 && var7 >= 0 && var7 <= 15) {
         int var8 = (int)Math.round(var4 * 8.0);
         int var9 = Math.max(1, var8 - 1 >> 3);
         int var10 = Math.max(1, Math.min(8, var8 - (var9 << 3)));
         int var11 = Math.min(254, var9 + 12);
         int var12 = -1;
         int var13 = 2;

         for (int var14 = var11; var14 > 0; var14--) {
            int var15 = var1.getBlock(var6, var14, var7);
            if (var15 != 0 && Blocks.solid(var15)) {
               var12 = var14;
               if (Blocks.isNatural(var15)) {
                  var13 = var15;
               }
               break;
            }
         }

         if (var12 >= 0) {
            if (var9 >= var12) {
               for (int var16 = var12 + 1; var16 < var9; var16++) {
                  var1.setBlockRaw(var6, var16, var7, 3);
               }
            } else {
               for (int var17 = var9 + 1; var17 <= var12; var17++) {
                  var1.setBlockRaw(var6, var17, var7, 0);
               }
            }

            var1.setBlockRaw(var6, var9, var7, var13);
            var1.setFracSteps(var6, var9, var7, var10, false);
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

   private boolean ownsCell(Chunk var1, int var2, int var3) {
      int var4 = var2 - var1.cx * 16;
      int var5 = var3 - var1.cz * 16;
      return var4 >= 0 && var4 <= 15 && var5 >= 0 && var5 <= 15;
   }
}
