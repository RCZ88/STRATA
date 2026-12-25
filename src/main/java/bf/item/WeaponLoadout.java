package bf.item;

import bf.game.ItemRegistry;
import bf.game.WeaponMk;

/**
 * v5.9.1 PHASE 2 - THE WEAPON LOADOUT.
 *
 * A weapon carries three sockets: HEAD (the business end), CAPACITOR (the
 * elemental rider) and RELIC (the passive artifact). The layout is VERSIONED:
 * v1 is the three-socket 1.0 shape and a future 4th socket slots in without
 * breaking saves (the array is sized SOCKET_COUNT and accessors clamp).
 *
 * The three canonical 1.0 heads render their family rigs from disk
 * (wpn_rim_caster / wpn_seam_pinner / wpn_anvil_clamp at MK I-III); every
 * other family is release-gated post-1.0 in weapons.json.
 */
public final class WeaponLoadout {
   public static final int VERSION = 1;
   public static final int SOCKET_COUNT = 3;
   public static final int SOCKET_HEAD = 0;
   public static final int SOCKET_CAPACITOR = 1;
   public static final int SOCKET_RELIC = 2;

   private final int[] sockets = new int[SOCKET_COUNT];

   public int version() {
      return VERSION;
   }

   public int socket(int var1) {
      return var1 >= 0 && var1 < SOCKET_COUNT ? this.sockets[var1] : 0;
   }

   public void setSocket(int var1, int var2) {
      if (var1 >= 0 && var1 < SOCKET_COUNT) {
         this.sockets[var1] = var2;
      }
   }

   public boolean isEmpty() {
      return this.sockets[0] == 0 && this.sockets[1] == 0 && this.sockets[2] == 0;
   }

   /** The canon 1.0 head items. */
   public static final String HEAD_CUTTER = "cutter_blade";
   public static final String HEAD_PIKE = "arc_pike";
   public static final String HEAD_MAUL = "breaker_maul";

   /** Head item key -> its weapon FAMILY (weapons.json) and rig prefix.
    * Cutter = kinetic rim caster disc; Pike = seam pinner spike;
    * Maul = hydraulic anvil clamp. */
   public static String headFamily(int var0) {
      if (var0 == ItemRegistry.get().resolve(HEAD_CUTTER)) {
         return "kinetic_rim_caster";
      } else if (var0 == ItemRegistry.get().resolve(HEAD_PIKE)) {
         return "seam_pinner";
      } else {
         return var0 == ItemRegistry.get().resolve(HEAD_MAUL) ? "hydraulic_anvil_clamp" : null;
      }
   }

   public static boolean isCanonHead(int var0) {
      return headFamily(var0) != null;
   }

   /** The boxmodel key for a head at a mark level (mk clamped 1..3 in 1.0).
    * The HELD art is the artist's family-rig exports (muzzle at -Z, the
    * HandRenderer emitCuboidRifle law) - REFRESHED in R33 from the delivered
    * native bundle with fixed geometry (import_head_native_assets.py).
    * The delivered ladder keys (wpn_cutter/pike/maul_mk1..4) and head-item
    * keys (wpn_head_*) are STANDING Y-up display art (35-51 vox tall, floor
    * y=0) - live on disk for the lathe showcase / icon lanes, never wired as
    * held viewmodels (a Y-up model in the hand is the held-flagpole bug the
    * ROUND 10 fix documents). */
   public static String headModelFor(int var0, int var1) {
      String var2 = headFamily(var0);
      if (var2 == null) {
         return null;
      } else {
         int var3 = Math.max(1, Math.min(3, var1));
         return switch (var2) {
            case "kinetic_rim_caster" -> switch (var3) {
               case 1 -> "wpn_rim_caster_mk1";
               case 2 -> "wpn_rim_caster_mk2_gyro";
               default -> "wpn_rim_caster_mk3_arch";
            };
            case "seam_pinner" -> switch (var3) {
               case 1 -> "wpn_seam_pinner_mk1";
               case 2 -> "wpn_seam_pinner_mk2_cap";
               default -> "wpn_seam_pinner_mk3_collar";
            };
            case "hydraulic_anvil_clamp" -> switch (var3) {
               case 1 -> "wpn_anvil_clamp_mk1_copy";
               case 2 -> "wpn_anvil_clamp_mk2_rams_copy";
               default -> "wpn_anvil_clamp_mk3_core_copy";
            };
            default -> null;
         };
      }
   }

   /** True when the family is a 1.0 release family (weapons.json release tag). */
   public static boolean familyReleased10(String var0) {
      WeaponMk.Def var1 = WeaponMk.forKey(var0);
      return var1 == null || var1.release10;
   }

   // ------------------------------------------------------------------
   // WO2 (SEAM-W side 2): a held FSM FAMILY weapon draws its boxmodel
   // document at the live hand socket. Explicit on-disk rig names per
   // (weapon key, mk) - the same discipline as headModelFor: resolved by
   // exact file key, no string surgery, mk clamped 1..3. mk1 today for the
   // TP lane (no inventory sightline yet - the contract records this).
   // ------------------------------------------------------------------
   public static String familyWeaponModel(String var0, int var1) {
      if (var0 == null) {
         return null;
      } else {
         int var3 = Math.max(1, Math.min(3, var1));
         return switch (var0) {
            case "crucible_vacuum_forge" -> switch (var3) {
               case 1 -> "wpn_vacuum_forge_mk1";
               case 2 -> "wpn_vacuum_forge_mk2_crucible";
               default -> "wpn_vacuum_forge_mk3_thrusters";
            };
            case "hydraulic_anvil_clamp" -> switch (var3) {
               case 1 -> "wpn_anvil_clamp_mk1_copy";
               case 2 -> "wpn_anvil_clamp_mk2_rams_copy";
               default -> "wpn_anvil_clamp_mk3_core_copy";
            };
            case "heliostat_prism_loom" -> switch (var3) {
               case 1 -> "wpn_prism_loom_mk1";
               case 2 -> "wpn_prism_loom_mk2_carousel";
               default -> "wpn_prism_loom_mk3_petals";
            };
            case "harmonic_gyro_vane" -> switch (var3) {
               case 1 -> "wpn_gyro_vane_mk1_copy";
               case 2 -> "wpn_gyro_vane_mk2_halo_copy";
               default -> "wpn_gyro_vane_mk3_chimes_copy";
            };
            case "ballast_winch_pendulum" -> switch (var3) {
               case 1 -> "wpn_ballast_pendulum_mk1_copy";
               case 2 -> "wpn_ballast_pendulum_mk2_flukes_copy";
               default -> "wpn_ballast_pendulum_mk3_hydrojets_copy";
            };
            case "induction_arc_bola" -> switch (var3) {
               case 1 -> "wpn_arc_bola_mk1_copy";
               case 2 -> "wpn_arc_bola_mk2_forks_copy";
               default -> "wpn_arc_bola_mk3_cage_copy";
            };
            case "fold_axis_singularity" -> switch (var3) {
               case 1 -> "wpn_fold_frame_mk1_copy";
               case 2 -> "wpn_fold_frame_mk2_gimbal_copy";
               default -> "wpn_fold_frame_mk3_crown_copy";
            };
            default -> null;
         };
      }
   }
}
