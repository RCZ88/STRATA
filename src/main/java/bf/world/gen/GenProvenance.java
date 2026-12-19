package bf.world.gen;

import bf.game.Blocks;
import bf.gfx.DesignBridge;
import bf.world.World;

/**
 * v5.9.1 DEBUG PROVENANCE - "what generated thing is this?"
 *
 * The player asked for a debug aid: every generated thing that comes from a
 * JSON model (trees, litho formations, ground flora props, landmarks, macro
 * sites) should SHOW ITS NAME when hovered or when the player is near it, so
 * broken spawnings can be identified in the field. Everything here is a pure
 * deterministic recompute over the same worldgen math - zero stored metadata,
 * zero hot-loop cost (hover/proximity only).
 */
public final class GenProvenance {
   /** W5d (A3/T1) latch: the dead flora band 48..63 tags the generic
    * "flora_prop" fallback - loud for the first THREE hits, quiet after
    * (hover/proximity path; the DRAW-path latch lives in Renderer.appendKit
    * with the carrier position). */
   private static int FLORA_TAG_FALLBACK_WARNED = 0;

   private GenProvenance() {
   }

   /** Hover tag for the block at (x,y,z): the JSON model / structure key that
    * stamped it, falling back to the plain block key. Never returns null for a
    * non-air block. */
   public static String tagAt(World var0, int var1, int var2, int var3) {
      int var4 = var0.getBlock(var1, var2, var3);
      if (var4 == 0) {
         return null;
      } else if (var4 == Blocks.FLORA_PROP) {
         return floraPropTag(var0, var1, var2, var3);
      } else {
         String var5 = macroSiteTag(var0, var1, var3);
         if (var5 == null && var0.gen.regionFlora != null) {
            try {
               var5 = var0.gen.regionFlora.provenanceAt(var1, var2, var3);
            } catch (Exception var8) {
               var5 = null;
            }
         }

         if (var5 == null && var0.gen.landmarks != null) {
            try {
               var5 = var0.gen.landmarks.landmarkProvenanceAt(var1, var2, var3);
            } catch (Exception var7) {
               var5 = null;
            }
         }

         return var5 != null ? var5 : Blocks.key(var4);
      }
   }

   /** The flora_prop carrier (block 241) encodes its species boxmodel in the
   * 6-bit shape variant - decode it straight to the JSON model key. */
   public static String floraPropTag(World var0, int var1, int var2, int var3) {
      int var4 = var0.shapeAt(var1, var2, var3) >> 6 & 63;
      // ROUND 11: the 6-bit band carries both species tables - boxmodel props
      // (0..43) and organic mesh species (44..63, strata.flora.v1).
      if (var4 >= 0 && var4 < DesignBridge.FLORA_PROP_MODELS.length) {
         return DesignBridge.FLORA_PROP_MODELS[var4];
      } else {
         String var5 = DesignBridge.floraMeshKeyForVariant(var4);
         // W5d (A3/T1): band 48..63 resolves NO species in either table - the
         // tag falls back to the generic flora_prop (and the draw path renders
         // nothing). LATCH-3 WARN so the head-room band is never silent again;
         // resolution semantics unchanged (HeadlessTest pins hold).
         if (var5 == null && FLORA_TAG_FALLBACK_WARNED < 3) {
            FLORA_TAG_FALLBACK_WARNED++;
            System.err.println("[provenance] WARN (" + FLORA_TAG_FALLBACK_WARNED + "/3) flora_prop carrier at ("
               + var1 + "," + var2 + "," + var3 + ") variant " + var4
               + " resolves NO species (boxmodel table 0..43, mesh band 44..47, band 48..63 = head-room)"
               + " - falling back to the generic 'flora_prop' tag (no geometry - INVISIBLE PLANT risk).");
         }

         return var5 != null ? var5 : "flora_prop";
      }
   }

   /** Nearest macro-site (dam / excavator / cathedral / drum / sump) whose
    * reserved disc contains (x,z), or null. */
   public static String macroSiteTag(World var0, int var1, int var2) {
      if (var0.gen.macroSites == null) {
         return null;
      } else {
         try {
            for (MacroSiteRegistry.ReservedSite var3 : var0.gen.macroSites.sites()) {
               if (Math.hypot((double)var1 - var3.cx, (double)var2 - var3.cz) <= (double)(var3.radius + var3.skirt)) {
                  return var3.id;
               }
            }

            for (MacroSiteRegistry.ReservedSite var4 : var0.gen.macroSites.sumps()) {
               if (Math.hypot((double)var1 - var4.cx, (double)var2 - var4.cz) <= (double)(var4.radius + var4.skirt)) {
                  return var4.id;
               }
            }
         } catch (Exception var5) {
         }

         return null;
      }
   }

   /** Proximity tag: the nearest generated JSON-model feature (flora anchor,
    * landmark, macro site) within maxDist of the player. "KEY (+Dm)" or null. */
   public static String nearestFeature(World var0, double var1, double var3, int var5) {
      int var6 = (int)Math.floor(var1);
      int var7 = (int)Math.floor(var3);
      String var8 = null;
      double var9 = (double)var5;
      if (var0.gen.regionFlora != null) {
         try {
            String var11 = var0.gen.regionFlora.nearestAnchorTag(var6, var7, var5);
            if (var11 != null) {
               var8 = var11;
               int var12 = var11.lastIndexOf("(+");
               if (var12 > 0) {
                  var9 = Double.parseDouble(var11.substring(var12 + 2, var11.length() - 2));
               }
            }
         } catch (Exception var13) {
         }
      }

      try {
         int var14 = Math.floorDiv(var6, 176);
         int var15 = Math.floorDiv(var7, 176);

         for (int var16 = -1; var16 <= 1; var16++) {
            for (int var17 = -1; var17 <= 1; var17++) {
               String var18 = nearestLandmarkInRegion(var0, var14 + var16, var15 + var17, var6, var7, var9);
               if (var18 != null) {
                  var8 = var18;
                  int var19 = var18.lastIndexOf("(+");
                  if (var19 > 0) {
                     var9 = Double.parseDouble(var18.substring(var19 + 2, var18.length() - 2));
                  }
               }
            }
         }
      } catch (Exception var20) {
      }

      try {
         String var10 = nearestMacroSite(var0, var6, var7, var9);
         if (var10 != null) {
            var8 = var10;
         }
      } catch (Exception var21) {
      }

      return var8;
   }

   private static String nearestLandmarkInRegion(World var0, int var1, int var2, int var3, int var4, double var5) {
      if (var0.gen.landmarks == null) {
         return null;
      } else {
         StructureLoader.Placement var7 = var0.gen.landmarks.placementForRegion(var1, var2);
         if (var7 == null) {
            return null;
         } else {
            double var8 = Math.hypot((double)(var7.ax + var7.landmark.w / 2) - (double)var3, (double)(var7.az + var7.landmark.d / 2) - (double)var4);
            return var8 < var5 ? var7.landmark.key + " (+" + (int)var8 + "m)" : null;
         }
      }
   }

   private static String nearestMacroSite(World var0, int var1, int var2, double var3) {
      if (var0.gen.macroSites == null) {
         return null;
      } else {
         String var5 = null;

         for (MacroSiteRegistry.ReservedSite var7 : var0.gen.macroSites.sites()) {
            double var8 = Math.hypot(var7.cx - (double)var1, var7.cz - (double)var2);
            if (var8 < var3) {
               var3 = var8;
               var5 = var7.id + " (+" + (int)var8 + "m)";
            }
         }

         for (MacroSiteRegistry.ReservedSite var10 : var0.gen.macroSites.sumps()) {
            double var11 = Math.hypot(var10.cx - (double)var1, var10.cz - (double)var2);
            if (var11 < var3) {
               var3 = var11;
               var5 = var10.id + " (+" + (int)var11 + "m)";
            }
         }

         return var5;
      }
   }

}
