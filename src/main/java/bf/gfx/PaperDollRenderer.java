package bf.gfx;

import bf.game.ArmorRegistry;
import bf.game.ItemRegistry;
import java.util.HashMap;
import java.util.Map;

/**
 * v5.9.1 PHASE 3 - PAPER DOLL RENDERER.
 *
 * The loadout mannequin: the char_lineman base rig with the four equipped
 * armor piece meshes attached at their canonical anchor points. The model
 * resolution is fully data-driven - when the artist drops a fixed
 * armor_*.json, the mesh attaches automatically (zero code changes). Broken
 * pieces never attach (they cannot be equipped in the first place).
 *
 * The GL draw path reuses MobRenderer's model pipeline; the slot->model
 * resolution here is pure and unit-testable headlessly.
 */
public final class PaperDollRenderer {
   /** The base mannequin rig shipped on disk. */
   public static final String BASE_RIG = "char_lineman";

   /** Canonical attach anchors on the base rig per equipment slot. */
   public static final Map<String, String> SLOT_ANCHORS = Map.of(
      "head", "head", "chest", "chest", "legs", "pelvis", "boots", "foot_l"
   );

   /** Resolves the armor boxmodel key for an equipment slot's item id
    * (null when empty / unknown / broken). */
   public static String armorModelFor(int var0) {
      if (var0 <= 0) {
         return null;
      } else {
         ArmorRegistry.Piece var1 = ArmorRegistry.pieceFor(var0);
         return var1 != null && !var1.broken ? var1.key : null;
      }
   }

   /** The attach spec for one equipment slot: {modelKey, anchorBone}. */
   public static final class Attach {
      public final String modelKey;
      public final String anchorBone;

      Attach(String var1, String var2) {
         this.modelKey = var1;
         this.anchorBone = var2;
      }
   }

   /** Full attachment set for an Equipment: 4 slots -> model + anchor. */
   public static Map<Integer, Attach> attachmentsFor(bf.item.Equipment var0) {
      Map<Integer, Attach> var1 = new HashMap<>();

      for (int var2 = 0; var2 < bf.item.Equipment.SLOTS; var2++) {
         int var3 = var0.slot(var2);
         if (var3 != 0) {
            String var4 = armorModelFor(var3);
            if (var4 != null) {
               ArmorRegistry.Piece var5 = ArmorRegistry.pieceFor(var3);
               String var6 = SLOT_ANCHORS.get(var5.slot);
               var1.put(var2, new Attach(var4, var6 != null ? var6 : "chest"));
            }
         }
      }

      return var1;
   }

   /** The paper-doll draw list for the inventory Loadout panel: the base rig
    * followed by every attached armor mesh. GL-only; headless tests cover the
    * attachment resolution instead. */
   public static int render(DesignBridge var0, Ui2D var1, float var2, float var3, float var4, bf.item.Equipment var5) {
      int var6 = 0;
      DesignBridge.Model var7 = var0.modelAny(BASE_RIG);
      if (var7 != null) {
         var6 += ItemIcons.drawModelFlat(var1, var2, var3, var4, var7);
      }

      for (Attach var9 : attachmentsFor(var5).values()) {
         DesignBridge.Model var10 = var0.modelAny(var9.modelKey);
         if (var10 != null) {
            var6 += ItemIcons.drawModelFlat(var1, var2, var3, var4, var10);
         }
      }

      return var6;
   }

   private PaperDollRenderer() {
   }
}
