package bf.item;

import bf.game.ArmorRegistry;
import bf.game.ItemRegistry;
import bf.game.PlayerInventory;
import java.util.HashMap;
import java.util.Map;

/**
 * v5.9.1 PHASE 3 - THE EQUIPMENT PANEL MODEL.
 *
 * Four canonical armor slots (HEAD / CHEST / LEGS / FEET). Aggregates the
 * canon mitigation figures from armor.json:
 *
 *   DR_total       = min(0.75, sum(piece.dr))
 *   poiseResist    = sum(piece.poiseResist) x set bonus (2+ pieces: x1.25)
 *   hazardResist   = min(1.0, sum(piece.hazardResist[hazard]))
 *   4-piece set    = hazard immunity pulse
 *
 * Broken pieces (failed DesignBridge exports) can never be equipped.
 */
public final class Equipment {
   public static final int SLOTS = 4;
   public static final int HEAD = 0;
   public static final int CHEST = 1;
   public static final int LEGS = 2;
   public static final int FEET = 3;
   public static final float DR_CAP = 0.75F;
   public static final float POISE_SET_BONUS_MUL = 1.25F;
   public static final int SET_BONUS_PIECES = 2;
   public static final int SET_FULL_PIECES = 4;

   private final int[] items = new int[SLOTS];

   public int slot(int var0) {
      return var0 >= 0 && var0 < SLOTS ? this.items[var0] : 0;
   }

   /** R19 W3 (A7 HUD contract): whether the piece in the given slot belongs
    * to the named armor set (slot 0 = HEAD — the bathysphere helmet gates
    * the A7 pressure vignette / breath-fog lane). */
   public boolean slotIsSet(int var0, String var1) {
      ArmorRegistry.Piece var2 = ArmorRegistry.pieceFor(this.slot(var0));
      return var2 != null && var2.set.equals(var1);
   }

   /** Equips into the piece's own slot; returns false for broken/unknown pieces. */
   public boolean equip(int var0) {
      if (var0 <= 0) {
         return false;
      } else {
         ArmorRegistry.Piece var1 = ArmorRegistry.pieceFor(var0);
         if (var1 == null || var1.broken) {
            return false;
         } else {
            int var2 = switch (var1.slot) {
               case "head" -> HEAD;
               case "chest" -> CHEST;
               case "legs" -> LEGS;
               case "boots" -> FEET;
               default -> -1;
            };
            if (var2 < 0) {
               return false;
            } else {
               this.items[var2] = var0;
               return true;
            }
         }
      }
   }

   public int unequip(int var0) {
      if (var0 >= 0 && var0 < SLOTS) {
         int var1 = this.items[var0];
         this.items[var0] = 0;
         return var1;
      } else {
         return 0;
      }
   }

   public boolean isEmpty() {
      return this.items[0] == 0 && this.items[1] == 0 && this.items[2] == 0 && this.items[3] == 0;
   }

   public int piecesOfSet(String var0) {
      int var1 = 0;

      for (int var2 = 0; var2 < SLOTS; var2++) {
         if (this.items[var2] != 0) {
            ArmorRegistry.Piece var3 = ArmorRegistry.pieceFor(this.items[var2]);
            if (var3 != null && var3.set.equals(var0)) {
               var1++;
            }
         }
      }

      return var1;
   }

   public String dominantSet() {
      Map<String, Integer> var0 = new HashMap<>();
      String var1 = null;
      int var2 = 0;

      for (int var3 = 0; var3 < SLOTS; var3++) {
         if (this.items[var3] != 0) {
            ArmorRegistry.Piece var4 = ArmorRegistry.pieceFor(this.items[var3]);
            if (var4 != null) {
               int var5 = var0.merge(var4.set, 1, Integer::sum);
               if (var5 > var2) {
                  var2 = var5;
                  var1 = var4.set;
               }
            }
         }
      }

      return var1;
   }

   /** Total damage reduction fraction, canon-capped at 0.75. */
   public float drTotal() {
      float var0 = 0.0F;

      for (int var1 = 0; var1 < SLOTS; var1++) {
         if (this.items[var1] != 0) {
            ArmorRegistry.Piece var2 = ArmorRegistry.pieceFor(this.items[var1]);
            if (var2 != null) {
               var0 += var2.dr;
            }
         }
      }

      return Math.min(DR_CAP, var0);
   }

   /** Poise resistance fraction (2+ same-set pieces multiply by the set bonus). */
   public float poiseResist() {
      float var0 = 0.0F;

      for (int var1 = 0; var1 < SLOTS; var1++) {
         if (this.items[var1] != 0) {
            ArmorRegistry.Piece var2 = ArmorRegistry.pieceFor(this.items[var1]);
            if (var2 != null) {
               var0 += var2.poiseResist;
            }
         }
      }

      return this.dominantSet() != null && this.piecesOfSet(this.dominantSet()) >= SET_BONUS_PIECES
         ? var0 * POISE_SET_BONUS_MUL
         : var0;
   }

   /** Hazard resistance fraction for one hazard family, capped at 1.0. */
   public float hazardResist(String var0) {
      float var1 = 0.0F;

      for (int var2 = 0; var2 < SLOTS; var2++) {
         if (this.items[var2] != 0) {
            ArmorRegistry.Piece var3 = ArmorRegistry.pieceFor(this.items[var2]);
            if (var3 != null) {
               Float var4 = var3.hazardResist.get(var0);
               if (var4 != null) {
                  var1 += var4;
               }
            }
         }
      }

      return Math.min(1.0F, var1);
   }

   /** The 4-piece set bonus: full hazard immunity pulse. */
   public boolean setImmunity(String var0) {
      String var1 = this.dominantSet();
      return var1 != null && this.piecesOfSet(var1) >= SET_FULL_PIECES && this.hazardResist(var0) >= 0.6F;
   }

   /** Aggregate flat defense (compat with the legacy armorDefense path). */
   public int flatDefense() {
      int var0 = 0;

      for (int var1 = 0; var1 < SLOTS; var1++) {
         if (this.items[var1] != 0) {
            ArmorRegistry.Piece var2 = ArmorRegistry.pieceFor(this.items[var1]);
            if (var2 != null) {
               var0 += var2.defense;
            }
         }
      }

      return var0;
   }

   public String describe() {
      StringBuilder var0 = new StringBuilder();

      for (int var1 = 0; var1 < SLOTS; var1++) {
         if (this.items[var1] != 0) {
            if (var0.length() > 0) {
               var0.append(" / ");
            }

            var0.append(ItemRegistry.get().name(this.items[var1]).toUpperCase());
         }
      }

      return var0.length() == 0 ? "UNEQUIPPED" : var0.toString();
   }

   // =========================================================================
   // STRATA-1.0.1 W2: the picker equip path + the save round trip. The
   // authoritative state machine lives HERE (the class that owns the slots);
   // Main only layers the legacy armorDefense/equippedArmor mirrors on top.
   // =========================================================================

   /** piece.slot ("head"/"chest"/"legs"/"boots") -> slot index, or -1. */
   public static int slotIndexFor(String slot) {
      return switch (slot) {
         case "head" -> HEAD;
         case "chest" -> CHEST;
         case "legs" -> LEGS;
         case "boots" -> FEET;
         default -> -1;
      };
   }

   /**
    * The ARMOR-PICKER equip contract (mission P2.5, run headless-testable):
    * (1) the piece must exist, be intact and fit a real slot;
    * (2) OWNERSHIP: the pack must hold at least one;
    * (3) consume exactly ONE from the pack;
    * (4) swap any previous occupant back into the pack;
    * (5) update this authoritative state.
    * Returns 1 = equipped, 0 = refused (unknown/broken/not owned), -1 = pack
    * full on the swap-back (state and pack unchanged).
    */
   public int equipFromPack(int itemId, PlayerInventory pack) {
      if (itemId <= 0) {
         return 0;
      }
      ArmorRegistry.Piece piece = ArmorRegistry.pieceFor(itemId);
      if (piece == null || piece.broken) {
         return 0;
      }
      int slot = slotIndexFor(piece.slot);
      if (slot < 0) {
         return 0;
      }
      int prev = this.items[slot];
      if (prev == itemId) {
         return 1; // already worn - honest no-op
      }
      if (pack == null || pack.countOf(itemId) <= 0) {
         return 0; // not owned
      }
      if (!pack.consume(itemId, 1)) {
         return 0;
      }
      if (prev > 0) {
         int leftover = pack.add(prev, 1);
         if (leftover > 0) {
            // pack full: revert the consume, keep the old piece on the doll
            pack.add(itemId, 1);
            return -1;
         }
         this.items[slot] = 0;
      }
      this.items[slot] = itemId;
      return 1;
   }

   /** the SAVE encoding ("head,chest,legs,feet" ids; 0 = empty slot). */
   public String encoded() {
      StringBuilder var0 = new StringBuilder();
      for (int var1 = 0; var1 < SLOTS; var1++) {
         if (var1 > 0) var0.append(',');
         var0.append(this.items[var1]);
      }
      return var0.toString();
   }

   /** decodes the save encoding; null when malformed (caller keeps nothing worn). */
   public static int[] decode(String encoded) {
      if (encoded == null || encoded.isBlank()) {
         return null;
      }
      try {
         String[] var0 = encoded.split(",");
         int[] var1 = new int[SLOTS];
         for (int var2 = 0; var2 < SLOTS && var2 < var0.length; var2++) {
            var1[var2] = Integer.parseInt(var0[var2].trim());
         }
         return var1;
      } catch (NumberFormatException var3) {
         return null;
      }
   }
}
