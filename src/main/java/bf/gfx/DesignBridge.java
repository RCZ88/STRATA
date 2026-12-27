package bf.gfx;

import bf.game.BlockRegistry;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.stream.Stream;

public final class DesignBridge {
   private final Map<String, Model> models = new HashMap<>();
   private final Map<String, Map<String, String>> materialManifests = new HashMap<>();
   public static final Map<String, String> MODEL_ALIASES = Map.of(
      "valkor_boss", "valkor_iron_colossus",
      "valkor", "valkor_iron_colossus",
      "ophir", "ophir_abyssal_leviathan",
      "solis_zero", "solis_zero_broken_relay",
      // v5.9.1 PHASE 1: the two shipped bespoke machine rigs bind to their
      // canon mach_* keys (grid_stepdown_pylon export = untitled_model_f942).
      // Swapping in a future mach_floodlight_pylon.json needs zero code change:
      // the loader's direct search runs first, this alias is only the fallback.
      "mach_hv_relay_transformer", "untitled_model_f942",
      "mach_floodlight_pylon", "floodlight_pylon"
   );
   /** STRATA 1.0 PHASE 4: mob rig fallbacks. A mob whose own rig is still a
    * TODO(bible) asset renders its canon parent rig - when the finished
    * boxmodel lands on disk the fallback simply stops triggering (zero code
    * change, the direct lookup runs first). Skins map the shipped artist
    * variants onto their parent kinds. */
   public static final Map<String, String> MOB_MODEL_FALLBACK = Map.ofEntries(
      Map.entry("moss_stalker_d7f2", "moss_stalker"),
      Map.entry("gloom_lurker_299f", "gloom_lurker"),
      Map.entry("weld_hound", "slag_hound"),
      Map.entry("rusted_scuttler", "untitled_45a1"),
      Map.entry("conduit_eel", "slag_hound"),
      Map.entry("pressure_crab", "slag_hound"),
      Map.entry("loom_knight", "gloom_lurker"),
      Map.entry("prism_wraith", "gloom_lurker"),
      Map.entry("moss_stag", "moss_stalker"),
      Map.entry("lantern_ray", "wildlife_cinder_beetle"),
      Map.entry("cloud_glider", "wildlife_cinder_beetle"),
      // R40 (spec 9 / E_POPULATION §3.2): the 16 unresolved model keys resolve
      // to shipped canon rigs today (direct lookup runs first, so a real
      // export landing later simply takes over with zero code change).
      Map.entry("critter_45a1", "untitled_45a1"),
      Map.entry("furnace_foreman_k9", "foundry_furnace_lord"),
      Map.entry("bathysphere_warden", "iron_colossus"),
      Map.entry("twin_relay_warden", "solis_zero_broken_relay"),
      Map.entry("twin_relay_wardens", "solis_zero_broken_relay"),
      Map.entry("ophir_leviathan", "ophir_abyssal_leviathan"),
      Map.entry("npc", "npc_sluice_keeper"),
      Map.entry("npc_kaelen", "npc_relay_surveyor"),
      Map.entry("npc_unit_07", "npc_unit_1740"),
      Map.entry("npc_okafor", "npc_sluice_keeper"),
      Map.entry("npc_sol_remnant", "npc_unit_1740"),
      Map.entry("husk", "gloom_lurker"),
      Map.entry("grazer", "moss_stalker"),
      Map.entry("cinder", "wildlife_cinder_beetle"),
      Map.entry("stalker", "gloom_lurker"),
      Map.entry("husk_king", "valkor_iron_colossus")
   );
   public static final Map<String, String> BLOCKMODEL_KEYS = Map.of("mirror_panel", "mirror_panel_floor");
   /** V5.9 CANON 12-LUT PBR MATERIALS (Law 4 - No-Mob-Texture Law).
   * Row format: {hex, r, g, b, LUT material name, emissive channel, anchor block key}.
   * The LUT name drives mob flat-color rendering (Atlas SOLID_FLAT_LAYERS) and
   * cube-color normalization; the anchor block key resolves atlas texture layers
   * for NON-entity kit rendering (machines/props keep block art).
   * Structural/Natural (8) + Emissive (4). Colors are shipped palette values,
   * authored block paint bases (optic_cyan #32e6ff) or averages of the authored
   * PNG art (cast_iron_plate, lush_moss_turf, gloom_tendril) - nothing invented.
   * Legacy aliases normalized: weathered_iron->titanium_silver, spire_ceramic->
   * lumen_white, furnace_blackbody/thermal_smelter->thermal_slag_orange,
   * abyssal_cyan_core->abyssal_teal, gloom_tendril->gloom_violet. */
   static final Object[][] HEX_PALETTE = new Object[][]{
      {"22252a", 34, 37, 42, "soot_basalt_steel", null, "soot_basalt_steel"},
      {"2f3338", 47, 51, 56, "titanium_silver", null, "mag_rail_plate"},
      {"c79a4b", 199, 154, 75, "brushed_brass", null, "brushed_brass"},
      {"3f602f", 63, 96, 47, "overgrown_moss", null, "moss_block"},
      {"32e6ff", 50, 230, 255, "abyssal_teal", null, "optic_cyan"},
      {"4e7d70", 78, 125, 112, "oxidized_copper", null, "oxidized_copper"},
      {"8c8982", 140, 137, 130, "cast_concrete_brut", null, "cast_concrete_brut"},
      {"6b5436", 107, 84, 54, "cedar_heartwood", null, "buttress_cedar_log"},
      {"ffb830", 255, 184, 48, "hv_arc_amber", "voltage", "relay_pylon"},
      {"ff6a1a", 255, 106, 26, "thermal_slag_orange", "thermal", "thermal_smelter"},
      {"eae6df", 234, 230, 223, "lumen_white", "optic", "spire_ceramic"},
      {"301e40", 48, 30, 64, "gloom_violet", "gloom", "gloom_vein_stone"}
   };

   /** V5.9: anchor block key for a canonical LUT material name (nearest cube
   * colors resolve to a LUT name via hexMaterial; this maps that name to the
   * block whose atlas layers texture the cuboid for kit/machine rendering). */
   public static String materialBlockKey(String var0) {
      for (Object[] var4 : HEX_PALETTE) {
         if (var4[4].equals(var0)) {
            return (String)var4[6];
         }
      }

      return var0;
   }

   /** V5.9 REGION FLORA PROPS: the worldgen-stampable boxmodel species carried
   * by the single flora_prop block (id 241) through its 6-bit shape variant:
   * 6 _s saplings + 28 ground-flora/calciform/litho variants. Index = variant.
   * The Rift entries (tree_rift_helix_banyan_s, calciform_unspooled_architect,
   * litho_shear_obsidian_lotus) are Post-1.0 and excluded from 1.0 spawn pools. */
   public static final String[] FLORA_PROP_MODELS = new String[]{
      "tree_sluice_cedar_s",
      "tree_cinder_banyan_s",
      "tree_abyssal_mangrove_s",
      "tree_spire_cypress_s",
      "tree_conduit_strangler_s",
      "tree_rift_helix_banyan_s",
      "flora_sluice_siphon_reed_2",
      "flora_sluice_siphon_reed_3",
      "flora_capacitor_bracket_shelf_2",
      "flora_capacitor_bracket_shelf_3",
      "calciform_commuter_grove_2",
      "calciform_commuter_grove_3",
      "calciform_cinder_choir_pillar_2",
      "calciform_cinder_choir_pillar_3",
      "litho_slag_dendrite_spire_2",
      "litho_slag_dendrite_spire_3",
      "litho_bellows_vent_reed_2",
      "litho_bellows_vent_reed_3",
      "calciform_pressure_bloom_diver_2",
      "calciform_pressure_bloom_diver_3",
      "flora_cable_kelp_stalk_2",
      "flora_cable_kelp_stalk_3",
      "litho_siphon_glass_chimney_2",
      "litho_siphon_glass_chimney_3",
      "flora_pipe_coral_lattice_fan_2",
      "flora_pipe_coral_lattice_fan_3",
      "calciform_refracted_chorus_stele_2",
      "calciform_refracted_chorus_stele_3",
      "anomaly_prism_lattice_arbor_2",
      "anomaly_prism_lattice_arbor_3",
      "litho_resonant_tuning_spire_2",
      "litho_resonant_tuning_spire_3",
      "anomaly_cloud_moss_bramble_2",
      "anomaly_cloud_moss_bramble_3",
      "calciform_wall_graft_listener_2",
      "calciform_wall_graft_listener_3",
      "flora_conduit_mycelium_column_2",
      "flora_conduit_mycelium_column_3",
      "flora_substation_arc_fern_2",
      "flora_substation_arc_fern_3",
      "calciform_unspooled_architect_2",
      "calciform_unspooled_architect_3",
      "litho_shear_obsidian_lotus_2",
      "litho_shear_obsidian_lotus_3",
      // R20.2 (2026.12.19-4 budget law): the four former FLORA_MESH species,
      // converted to boxmodel props (108/108/72/120 tris - cap 400). They keep
      // carrier variants 44..47 and the same species keys, so stamped worlds
      // and the region_flora plans resolve bit-identically - only the render
      // model changed (organic mesh -> boxmodel prop).
      "flora_grove_duskcap_fern",
      "flora_ashen_bloomthorn_shrub",
      "flora_cap_shelf_mosslet",
      "flora_cedar_refinery_stand"
   };

   /** ROUND 11 / R20.2: the ORGANIC MESH species band carried by flora_prop
    * (241) through the 6-bit shape-variant band. R20.2 (2026.12.19-4): the
    * four shipped species measured 1956..3904 triangles against the 400-tri /
    * 15,600-float hard cap and were CONVERTED to boxmodel props (same keys,
    * variants 44..47, see FLORA_PROP_MODELS). This band is now EMPTY - the
    * flora manifest only accepts under-cap organics; FloraMesh.loadAll
    * refuses over-budget stems with a categorized ASSET error, and refuses
    * retired-19-1 landmark names with a SYSTEM error (routing law).
    * Future under-cap organic species join at variants 48..63. */
   public static final String[] FLORA_MESH_MODELS = new String[]{
   };

   /** R20.2: first shape-variant index owned by the (now empty, but
    * contract-preserved) flora MESH band - moved from 44 to 48 because the
    * four converted species own 44..47 as BOXMODEL props. */
   public static final int FLORA_MESH_VARIANT_BASE = 48;

   /** V5.9: shape-variant index for a flora prop model key, or -1. */
   public static int floraPropVariant(String var0) {
      for (int var2 = 0; var2 < FLORA_PROP_MODELS.length; var2++) {
         if (FLORA_PROP_MODELS[var2].equals(var0)) {
            return var2;
         }
      }

      return -1;
   }

   /** ROUND 11: shape-variant for a flora MESH key (band 44..63), or -1. */
   public static int floraMeshVariant(String var0) {
      for (int var2 = 0; var2 < FLORA_MESH_MODELS.length; var2++) {
         if (FLORA_MESH_MODELS[var2].equals(var0)) {
            return FLORA_MESH_VARIANT_BASE + var2;
         }
      }

      return -1;
   }

   /** ROUND 11: the carrier shape-variant for EITHER species band - the
    * boxmodel table first (0..43, bit-identical behaviour), then the flora
    * mesh band (44..). One resolution for both stamping and labels. */
   public static int floraCarrierVariant(String var0) {
      int var1 = floraPropVariant(var0);
      return var1 >= 0 ? var1 : floraMeshVariant(var0);
   }

   /** ROUND 11: the flora MESH key for a 6-bit carrier variant, or null
    * (variants 0..43 and unused mesh slots resolve nothing). */
   public static String floraMeshKeyForVariant(int var0) {
      return var0 >= FLORA_MESH_VARIANT_BASE && var0 - FLORA_MESH_VARIANT_BASE < FLORA_MESH_MODELS.length
         ? FLORA_MESH_MODELS[var0 - FLORA_MESH_VARIANT_BASE]
         : null;
   }
   private static final String[] MANIFEST_STEMS = new String[]{
      "abyssal_kelp",
      "bramble_vine",
      "brass_gimbal_block",
      "buried_conduit",
      "cedar_canopy_plate",
      "charter_lamp",
      "cloud_moss",
      "coolant_pipe",
      "cooled_ingot",
      "core_knight", "horizon_vane", "kiln_ronin", "vein_walker_v9",
      "wpn_solarc_halberd", "wpn_veinbore_lance", "wpn_shatter_claymore", "wpn_resonance_katana",
      "grid_lamp",
      "grid_lamp_off",
      "mag_rail_plate",
      "mirror_panel_floor",
      "mirror_panel_upright",
      "sluice_gate_steel",
      // ROUND 11: the ten newly-authored ground-stage props (species
      // texture sidecars - see scripts/round11/assets/boxmodels/*.model).
      "litho_slag_dendrite_spire_2",
      "litho_slag_dendrite_spire_3",
      "litho_siphon_glass_chimney_2",
      "litho_siphon_glass_chimney_3",
      "anomaly_prism_lattice_arbor_2",
      "anomaly_prism_lattice_arbor_3",
      "litho_resonant_tuning_spire_2",
      "litho_resonant_tuning_spire_3",
      "flora_conduit_mycelium_column_2",
      "flora_conduit_mycelium_column_3",
      // ROUND 12: the 49 dedicated weapon-material manifests
      // (strata.materials.v1 sidecars binding every weapon cube colour to
      // its wpn_* texture - the outstanding Post-R10 art task, closed).
"wpn_anvil_clamp_mk1_copy",
      "wpn_anvil_clamp_mk2_rams_copy",
      "wpn_anvil_clamp_mk3_core_copy",
      "wpn_anvil_clamp_mk4a_shears_copy",
      "wpn_anvil_clamp_mk4b_forgefoot_copy",
      "wpn_arc_bola_mk1_copy",
      "wpn_arc_bola_mk2_forks_copy",
      "wpn_arc_bola_mk3_cage_copy",
      "wpn_arc_bola_mk4a_snare_copy",
      "wpn_arc_bola_mk4b_faraday_copy",
      "wpn_ballast_pendulum_mk1_copy",
      "wpn_ballast_pendulum_mk2_flukes_copy",
      "wpn_ballast_pendulum_mk3_hydrojets_copy",
      "wpn_ballast_pendulum_mk4a_drogue_copy",
      "wpn_ballast_pendulum_mk4b_plummet_copy",
      "wpn_cavitation_bell_mk1_copy",
      "wpn_cavitation_bell_mk2_rings_copy",
      "wpn_cavitation_bell_mk3_fins_copy",
      "wpn_cavitation_bell_mk4a_depthloom_copy",
      "wpn_cavitation_bell_mk4b_breacher_copy",
      "wpn_fold_frame_mk1_copy",
      "wpn_fold_frame_mk2_gimbal_copy",
      "wpn_fold_frame_mk3_crown_copy",
      "wpn_fold_frame_mk4a_collapseloom",
      "wpn_fold_frame_mk4b_gateslit",
      "wpn_gyro_vane_mk1_copy",
      "wpn_gyro_vane_mk2_halo_copy",
      "wpn_gyro_vane_mk3_chimes_copy",
      "wpn_gyro_vane_mk4a_shearfork_copy",
      "wpn_gyro_vane_mk4b_halosaw_copy",
      "wpn_prism_loom_mk1",
      "wpn_prism_loom_mk2_carousel",
      "wpn_prism_loom_mk3_petals",
      "wpn_prism_loom_mk4a_laserloom",
      "wpn_prism_loom_mk4b_cruciblelens",
      "wpn_rim_caster_mk1",
      "wpn_rim_caster_mk2_gyro",
      "wpn_rim_caster_mk3_arch",
      "wpn_rim_caster_mk4a_claw",
      "wpn_rim_caster_mk4b_guillotine",
      "wpn_seam_pinner_mk1",
      "wpn_seam_pinner_mk2_cap",
      "wpn_seam_pinner_mk3_collar",
      "wpn_seam_pinner_mk4a_rung_array",
      "wpn_seam_pinner_mk4b_piledriver",
      "wpn_vacuum_forge_mk1",
      "wpn_vacuum_forge_mk2_crucible",
      "wpn_vacuum_forge_mk3_thrusters",
      "wpn_vacuum_forge_mk4a_extruder",
      // WO2 (asset delivery 20261219): the head-mapped vanguard v6 sidecar
      // (binds by vertex colour to the delivered vanguard_* textures). A
      // shipped sidecar with no stem is the EXACT silent-mispaint class the
      // WO2 §0 evidence names - it never binds. Loud forever now.
      "vanguard_base_rig",
      // W8 (R28 VERIFY machine rigs): the 15 canon mach_* sidecars that bind
      // the authored rigs' industrial hexes to staged texture stems. Without
      // a stem here a classpath sidecar never binds (the same silent-mispaint
      // law the WO2 vanguard entry closed).
      "mach_rotary_drill",
      "mach_fluid_pump_refinery",
      "mach_jaw_crusher",
      "mach_blast_furnace",
      "mach_assembler",
      "mach_robotics_bay",
      "mach_waterwheel_gen",
      "mach_steam_geothermal",
      "mach_optical_relay_solar",
      "mach_aether_reactor",
      "mach_battery_bank",
      "mach_hv_relay_transformer",
      "mach_floodlight_pylon",
      "mach_protocol_stash",
      "mach_research_terminal",
      // R35 (native-bundle character import): the two delivered rig
      // sidecars (vein_walker / runeblade_vanguard). A shipped sidecar
      // with no stem here never binds - the same silent-mispaint law the
      // WO2 vanguard entry closed; both new rigs are player-selectable
      // bodies now, so their palettes must load on every boot.
      "vein_walker",
      "runeblade_vanguard"
   };
   private static final double V1_S = 0.0625;
      /** V5.9 entity-anchored rig classification. A rig listed here is
    * entity-space: no +0.5 x/z parse shift, yaw rotation around the
    * entity origin. ROUND 12: completed for every LIVE entity-path rig
    * (bosses, mobs, artist skins, NPCs, the F5 paper-doll base and its
    * armor attachments). All of these rigs are authored origin-centred
    * (verified: cube bbox centres within 4 vox of 0,0), but the
    * classification had not been updated since v5.7, so they parsed as
    * BLOCK-anchored: the mesh rendered 0.5 m off the entity position and
    * yaw-rotated around a corner 0.71 m from the true centre (a turning
    * bramble sentinel orbited its anchor; F5 body + armour sat 0.5 m off
    * the camera centre). Kit/block models (machines, props, weapons,
    * flora carriers) are intentionally NOT listed - they anchor at the
    * block centre by contract. Parity reference.py mirrors this list.
    */
   private static final Set<String> ENTITY_ANCHORED = Set.of(
     "valkor", "gloom_stalker", "iron_colossus", "moss_stalker", "gloom_lurker", "slag_hound",
     "kiln_warden", "valkor_iron_colossus", "ophir_abyssal_leviathan",
     "solis_zero_broken_relay", "armor_bathysphere_mk1_boots", "armor_bathysphere_mk1_chest",
     "armor_bathysphere_mk1_head", "armor_bathysphere_mk1_legs", "armor_bathysphere_mk2_boots",
     "armor_bathysphere_mk2_chest", "armor_bathysphere_mk2_head", "armor_bathysphere_mk2_legs",
     "armor_bathysphere_mk3_boots", "armor_bathysphere_mk3_head", "armor_bathysphere_mk3_legs",
     "armor_charter_shift_mk1_boots", "armor_charter_shift_mk1_head",
     "armor_charter_shift_mk1_legs", "armor_charter_shift_mk2_boots",
     "armor_charter_shift_mk2_legs", "armor_charter_shift_mk3_boots",
     "armor_charter_shift_mk3_chest", "armor_charter_shift_mk3_head",
     "armor_charter_shift_mk3_legs", "armor_kiln_breaker_mk1_boots",
     "armor_kiln_breaker_mk1_chest", "armor_kiln_breaker_mk1_head",
     "armor_kiln_breaker_mk1_legs", "armor_kiln_breaker_mk2_boots",
     "armor_kiln_breaker_mk2_chest", "armor_kiln_breaker_mk2_head",
     "armor_kiln_breaker_mk2_legs", "armor_kiln_breaker_mk3_boots",
     "armor_kiln_breaker_mk3_chest", "armor_kiln_breaker_mk3_head",
     "armor_kiln_breaker_mk3_legs", "armor_solis_loom_mk1_boots", "armor_solis_loom_mk1_chest",
     "armor_solis_loom_mk1_head", "armor_solis_loom_mk1_legs", "armor_solis_loom_mk2_boots",
     "armor_solis_loom_mk2_chest", "armor_solis_loom_mk2_head", "armor_solis_loom_mk2_legs",
     "armor_solis_loom_mk3_boots", "armor_solis_loom_mk3_chest", "armor_solis_loom_mk3_head",
     "armor_solis_loom_mk3_legs", "armor_vanguard_sluice_mk1_boots",
     "armor_vanguard_sluice_mk1_head", "armor_vanguard_sluice_mk1_legs",
     "armor_vanguard_sluice_mk2_boots", "armor_vanguard_sluice_mk2_chest",
     "armor_vanguard_sluice_mk2_head", "armor_vanguard_sluice_mk2_legs",
     "armor_vanguard_sluice_mk3_boots", "armor_vanguard_sluice_mk3_chest",
     "armor_vanguard_sluice_mk3_head", "armor_vanguard_sluice_mk3_legs", "bramble_sentinel",
     "char_lineman", "cinder_scavenger", "crusher_juggernaut", "feral_automaton",
     // W1 (vanguard batch): the 2nd-gen player base rig - entity-anchored like
     // char_lineman (feet at the entity origin, symmetric x, no +0.5 cell shift)
     "vanguard_base_rig",
     // R35 (native-bundle character import): the two delivered player bodies -
     // entity-anchored like the vanguard rig (feet at the entity origin,
     // symmetric x per the delivered OBJ bboxes, no +0.5 cell shift, yaw
     // around the entity centre - otherwise a turning body orbits its anchor
     // 0.71 m off centre, the exact V5.9 defect class).
     "vein_walker",
     "runeblade_vanguard",
     // R38 (Issue 2): the three R37 hero kits are vanguard/v5-grammar rigs
     // authored the same way (feet at the entity origin, symmetric x, no
     // +0.5 cell shift) - they were MISSING from this set, so parseV1
     // applied the +0.5 block X/Z shift to every cube/bone pivot: the body
     // rendered ~0.5*scale (~0.41 m) displaced from the player's actual
     // position while the entity-anchored armor overlays stayed at the
     // origin - the exact defect class the adjacent V5.9 comment documents.
     "core_knight",
     "horizon_vane",
     "vein_walker_v9",
     "gloom_lurker_299f", "moss_stalker_d7f2", "npc_relay_surveyor", "npc_sluice_keeper",
     "npc_unit_1740", "slag_lobber", "untitled_45a1", "valkor_boss", "weld_hound",
     "wildlife_cinder_beetle"
   );

   private static final Map<String, String> SOCKET_BONE_FALLBACK = Map.of(
      "kiln_warden:weakpoint_drum",
      "radiator",
      "field_tether_stake:power_in",
      "capacitor",
      "field_tether_stake:light_origin",
      "lantern_crown",
      "catenary_power_pylon:cable_anchor_L",
      "insulator_left",
      "catenary_power_pylon:cable_anchor_R",
      "insulator_right",
      "oscilloscope_field_console:power_in",
      "rear_junction"
   );
   private final Set<String> scaledKeys = new HashSet<>();
   /** v5.8 FLAT MOB COLORS: when true, appendModel swaps every cuboid's atlas
   * layer for its SOLID palette tile - mobs/bosses render as pure color with
   * no block textures. Machines/props keep textures (this flag is only set
   * around the mob entity-mesh build in MobRenderer). */
   public boolean flatColors;
   private static final int[][] FACE_N = new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

   public static String[] hexMaterial(String var0) {
      String var1 = var0 == null ? "" : var0.trim().toLowerCase();
      if (var1.startsWith("#")) {
         var1 = var1.substring(1);
      }

      int var2 = -1;
      int var3 = -1;
      int var4 = -1;
      if (var1.length() == 6) {
         try {
            var2 = Integer.parseInt(var1.substring(0, 2), 16);
            var3 = Integer.parseInt(var1.substring(2, 4), 16);
            var4 = Integer.parseInt(var1.substring(4, 6), 16);
         } catch (NumberFormatException var20) {
         }
      }

      if (var2 < 0) {
         return new String[]{"smooth_stone", null};
      } else {
         Object[] var5 = null;
         long var6 = Long.MAX_VALUE;

         for (Object[] var11 : HEX_PALETTE) {
            if (var11[0].equals(var1)) {
               return new String[]{(String)var11[4], (String)var11[5]};
            }

            long var12 = (long)(var2 - (Integer)var11[1]);
            long var14 = (long)(var3 - (Integer)var11[2]);
            long var16 = (long)(var4 - (Integer)var11[3]);
            long var18 = var12 * var12 + var14 * var14 + var16 * var16;
            if (var18 < var6) {
               var6 = var18;
               var5 = var11;
            }
         }

         return new String[]{(String)var5[4], (String)var5[5]};
      }
   }

   public void loadAll() throws Exception {
      this.models.clear();
      r9UnitsDeclared = 0;
      r9UnitsUndeclared = 0;
      r9SocketsLoaded = 0;
      r9SocketsDropped = 0;
      r9IgnoredAnimKeys = 0;
      r9Rejected = 0;
      Gson var1 = new Gson();
      ArrayList<Path> var2 = new ArrayList();
      Path var3 = Path.of("boxmodels");
      if (Files.isDirectory(var3)) {
         try (Stream<Path> var4 = Files.list(var3)) {
            var4.filter(var0 -> var0.toString().endsWith(".json")).forEach(var2::add);
         }
      }

      for (Path var5 : var2) {
         try {
            String var6 = var5.getFileName().toString().replaceFirst("\\.json$", "");
            Model var7 = this.parse((JsonObject)var1.fromJson(Files.readString(var5), JsonObject.class), var6);
            if (var7 == null) {
               r9Rejected++;
            } else {
               this.models.put(var7.key, var7);
            }
         } catch (Exception var14) {
            r9Rejected++;
            System.err.println("[designbridge] skipping bad model " + var5 + ": " + var14);
         }
      }

      for (String var21 : new String[]{
         "hydro_turbine",
         "relay_pylon",
         "ore_crusher",
         "thermal_smelter",
         "valkor",
         "rubble_skirt",
         "sediment_fill",
         "broken_edge_block",
         "embedded_fragment",
         "floodlight_tower",
         "arc_brazier",
         "conveyor_belt",
         "capacitor_bank",
         "blast_furnace",
         "dynamo_core",
         "waterwheel_gen",
         "lantern",
         "gloom_stalker",
         "iron_colossus",
         "blade_foundry_cleaver",
         "guard_ribbed_collar",
         "handle_copper_capacitor",
         "feral_automaton",
         "waterwheel_generator",
         "untitled_45a1",
         "moss_stalker",
         "gloom_lurker",
         "slag_hound",
         "kiln_warden",
         "camp_sentry_turret",
         "field_tether_stake",
         "catenary_power_pylon",
         "camp_transformer_box",
         "oscilloscope_field_console",
         "orbital_loot_pod",
         "coolant_pipe",
         "cooled_ingot",
         "sluice_gate_steel",
         "grid_lamp",
         "grid_lamp_off",
         "charter_lamp",
         "mirror_panel_floor",
         "mirror_panel_upright",
         "brass_gimbal_block",
         "mag_rail_plate",
         "buried_conduit",
         "cedar_canopy_plate",
         "bramble_vine",
         "abyssal_kelp",
         "cloud_moss",
         "valkor_iron_colossus",
         "ophir_abyssal_leviathan",
         "solis_zero_broken_relay",
         // V5.9: the 16 canonical machines (IDs 193-208). TODO(bible): bespoke
         // rigs for the 15 mach_* keys are not on disk yet - the animated
         // placeholder rig keeps them rendering until the asset wave lands.
         "mach_rotary_drill",
         "mach_fluid_pump_refinery",
         "mach_jaw_crusher",
         "mach_blast_furnace",
         "mach_assembler",
         "mach_robotics_bay",
         "mach_waterwheel_gen",
         "mach_steam_geothermal",
         "mach_optical_relay_solar",
         "mach_aether_reactor",
         "mach_battery_bank",
         "mach_hv_relay_transformer",
         "mach_floodlight_pylon",
         "mach_protocol_stash",
         "mach_research_terminal"
      }) {
         // v5.9.1: keys with a MODEL_ALIASES fallback never get a placeholder -
         // modelAny() resolves them to the shipped bespoke rig instead.
         if (!this.models.containsKey(var21) && !MODEL_ALIASES.containsKey(var21)) {
            String var8 = null;

            for (Path var10 : var2) {
               if (var10.getFileName().toString().startsWith(var21)) {
                  var8 = Files.readString(var10);
                  break;
               }
            }

            if (var8 == null) {
               try (InputStream var22 = DesignBridge.class.getResourceAsStream("/boxmodels/" + var21 + ".json")) {
                  if (var22 != null) {
                     var8 = new String(var22.readAllBytes(), StandardCharsets.UTF_8);
                  }
               }
            }

            if (var8 == null) {
               System.err.println("[designbridge] MISSING MODEL '" + var21 + "' - rendering an animated placeholder rig");
               Model var23 = this.parse((JsonObject)new Gson().fromJson(placeholderV1(var21), JsonObject.class), var21);
               this.models.put(var23.key, var23);
            } else {
               Model var24 = this.parse((JsonObject)var1.fromJson(var8, JsonObject.class), var21);
               if (var24 == null) {
                  r9Rejected++;
               } else {
                  this.models.put(var24.key, var24);
               }
            }
         }
      }

      // v5.7: data-driven resource manifest. The hardcoded list above covers the
      // legacy shipped rigs; boxmodels/_manifest.txt (one model key per line,
      // generated from the resources dir) lets any new boxmodel load from the
      // classpath without touching Java - jars cannot be directory-listed.
      try (InputStream var25 = DesignBridge.class.getResourceAsStream("/boxmodels/_manifest.txt")) {
         if (var25 != null) {
            for (String var26 : new String(var25.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
               String var27 = var26.trim();
               if (!var27.isEmpty() && !var27.startsWith("#") && !this.models.containsKey(var27)) {
                  try (InputStream var28 = DesignBridge.class.getResourceAsStream("/boxmodels/" + var27 + ".json")) {
                     if (var28 != null) {
                        Model var29 = this.parse((JsonObject)var1.fromJson(new String(var28.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class), var27);
                        if (var29 == null) {
                           r9Rejected++;
                        } else {
                           this.models.put(var29.key, var29);
                        }
                     }
                  } catch (Exception var30) {
                     r9Rejected++;
                     System.err.println("[designbridge] skipping bad model " + var27 + ": " + var30);
                  }
               }
            }
         }
      } catch (Exception var31) {
         System.err.println("[designbridge] manifest read failed: " + var31);
      }

      // ROUND 9: one aggregated contract line - every default/fallback/loss
      // the loader applied is observable without spamming stderr per file.
      System.out.println(
         "[designbridge] ROUND 9 contract: " + this.models.size() + " models loaded, " + r9Rejected
            + " rejected; units declared " + r9UnitsDeclared + " / undeclared " + r9UnitsUndeclared
            + " (vox/16 assumed per contract); sockets objects loaded " + r9SocketsLoaded + ", dropped "
            + r9SocketsDropped + "; unsupported animation keys ignored: " + r9IgnoredAnimKeys
      );
      // WO2 §13-1 (SEAM-A): the ease INGESTION REPORT - every token the
      // corpus actually authors, with per-token key counts, plus the count
      // of latched-unknown tokens. A missing token here means nobody
      // authored it; a latched token means a rig is silently degrading to
      // linear and the report names it.
      StringBuilder easeSb = new StringBuilder();
      for (Entry<String, Integer> easeEntry : this.easeIngest.entrySet()) {
         if (easeSb.length() > 0) {
            easeSb.append(", ");
         }

         easeSb.append(easeEntry.getKey()).append('=').append(easeEntry.getValue());
      }

      System.out.println("[designbridge] WO2 ease ingestion (strata.ease/1): resolved keys per token {"
         + easeSb + "}; latched-unknown (clip:bone:token) count " + this.easeWarnLatch.size());
      this.loadMaterialManifests(var1);
      this.resolveMaterials();

      // ROUND 11: the strata.flora.v1 mesh registry - loaded and determin-
      // istically rebuilt AFTER material resolution so texture-name -> atlas
      // layers are resolvable. Refusals (wrong format, FAIL verdicts, parity
      // count mismatch) log one line each; a refused asset simply renders
      // nothing, exactly like an unresolved boxmodel key.
      this.floraMeshes.putAll(FloraMesh.loadAll());
      BlockRegistry var32 = BlockRegistry.get();
      BlockRegistry.Def var33 = var32.def(3);
      int[] var34 = new int[]{var33.layerTop, var33.layerSide, var33.layerBottom};

      for (FloraMesh var36 : this.floraMeshes.values()) {
         var36.resolveLayers(var34, Atlas::textureLayerAny);
      }

      System.out.println(
         "[designbridge] ROUND 11 flora meshes: " + this.floraMeshes.size() + " strata.flora.v1 assets loaded"
      );
   }

   private static String placeholderV1(String var0) {
      return "{\"name\": \""
         + var0
         + " (PLACEHOLDER)\",\"format\": \"designbridge.boxmodel.v1\",\"bones\": [ {\"name\": \"body\", \"parent\": null, \"pivot\": [0, 0, 0], \"cubes\": [  {\"origin\": [-6, 0, -6], \"size\": [12, 14, 12], \"color\": \"#3d434b\"},  {\"origin\": [-4, 14, -4], \"size\": [8, 6, 8], \"color\": \"#22252a\"},  {\"origin\": [-4, 15, -4], \"size\": [2, 2, 2], \"color\": \"#41e0ff\"},  {\"origin\": [2, 15, -4], \"size\": [2, 2, 2], \"color\": \"#41e0ff\"} ] }, {\"name\": \"leg_l\", \"parent\": \"body\", \"pivot\": [-4, 0, 0], \"cubes\": [  {\"origin\": [-5, 0, -2], \"size\": [2, 8, 4], \"color\": \"#2e3339\"} ] }, {\"name\": \"leg_r\", \"parent\": \"body\", \"pivot\": [4, 0, 0], \"cubes\": [  {\"origin\": [3, 0, -2], \"size\": [2, 8, 4], \"color\": \"#2e3339\"} ] }]}";
   }

   private void loadMaterialManifests(Gson var1) {
      this.materialManifests.clear();
      ArrayList<String> var2 = new ArrayList();
      Path var3 = Path.of("boxmodels", "materials");
      if (Files.isDirectory(var3)) {
         try (Stream<Path> var4 = Files.list(var3)) {
            var4.filter(var0 -> var0.toString().endsWith(".json")).forEach(var1x -> var2.add(var1x.getFileName().toString().replaceFirst("\\.json$", "")));
         } catch (Exception var22) {
         }
      }

      // ROUND 4 FIX 2: merge, never replace. Previously ANY file in the CWD
      // boxmodels/materials/ dir shadowed every one of the 15 shipped
      // classpath manifests (a mod dropping one sidecar silently unbound all
      // built-in bound-color assets - round 3 Q2 deploy trap). CWD manifests
      // keep winning per key (the read loop below prefers the CWD file);
      // classpath stems are added only for keys absent from the CWD list.
      for (String var7 : MANIFEST_STEMS) {
         if (!var2.contains(var7)) {
            try (InputStream var8 = DesignBridge.class.getResourceAsStream("/boxmodels/materials/" + var7 + ".json")) {
               if (var8 != null) {
                  var2.add(var7);
               }
            } catch (Exception var20) {
            }
         }
      }

      for (String var25 : var2) {
         try {
            Path var27 = Path.of("boxmodels", "materials", var25 + ".json");
            String var26;
            if (Files.exists(var27)) {
               var26 = Files.readString(var27);
            } else {
               try (InputStream var28 = DesignBridge.class.getResourceAsStream("/boxmodels/materials/" + var25 + ".json")) {
                  if (var28 == null) {
                     continue;
                  }

                  var26 = new String(var28.readAllBytes(), StandardCharsets.UTF_8);
               }
            }

            JsonObject var29 = (JsonObject)var1.fromJson(var26, JsonObject.class);
            HashMap var9 = new HashMap();
            if (var29.has("slots")) {
               for (JsonElement var11 : var29.getAsJsonArray("slots")) {
                  JsonObject var12 = var11.getAsJsonObject();
                  if (var12.has("color") && var12.has("texture")) {
                     String var13 = var12.get("color").getAsString().replace("#", "").toLowerCase();
                     var9.put(var13, var12.get("texture").getAsString());
                  }
               }
            }

            this.materialManifests.put(var25, var9);
         } catch (Exception var18) {
            System.err.println("[designbridge] bad materials manifest " + var25 + ": " + var18);
         }
      }

      if (!this.materialManifests.isEmpty()) {
         System.out.println("[designbridge] " + this.materialManifests.size() + " strata.materials.v1 manifests loaded");
      }
   }

   // =====================================================================
   // ENG-T2: MATERIAL PRECEDENCE OBSERVABILITY
   //
   // Measured defect (R15 nature diagnostic): kit blocks never go through
   // the chunk mesher, so their blocks.json PNG binding is unreachable;
   // resolveModelMaterials applies the strata.materials.v1 SIDECAR first and
   // boxmodels/materials/cedar_canopy_plate.json binds 6b5436 ->
   // cut_timber_deck, so every drawn canopy plate is a TIMBER DECK while
   // cedar_canopy_plate_surface.png sits baked in the atlas, unused.
   //
   // This API changes NO precedence. It makes the WINNER observable, per
   // cuboid: which channel won (sidecar | blockBinding | fallback), the
   // competing stems/layers on both channels, and the resolved texture name
   // - so the asset probe can report it and no binding is ever silent.
   // =====================================================================

   /** ENG-T2: one material-precedence row (pure report, no state changes). */
   public static final class MaterialPrecedence {
      public String modelKey;
      public int cuboidIndex;
      /** The cuboid's authored vertex colour, display form ("#6b5436"). */
      public String hexColor;
      /** The cuboid's authored material stem (the block-key channel). */
      public String materialStem;
      /** strata.materials.v1 slot: texture stem this colour maps to, or null. */
      public String sidecarTexture;
      /** Atlas layer the sidecar stem resolved to (-1 = stem not baked). */
      public int sidecarLayer = -1;
      /** The block-binding channel: resolved block key (materialBlockKey). */
      public String blockBindingKey;
      public int blockBindingId;
      /** The block def's side-texture stem (blocks.json paint), or null. */
      public String blockBindingTexture;
      public int blockBindingLayer = -1;
      /** "sidecar" | "blockBinding" | "fallbackBlock3" - the channel that won. */
      public String wonChannel;
      /** The texture stem that actually draws. */
      public String resolvedTexture;
   }

   /** ENG-T2: the sorted model keys that carry a strata.materials.v1 sidecar
    * (the only models where the two channels can disagree). */
   public List<String> materialManifestKeys() {
      ArrayList<String> var1 = new ArrayList<>(this.materialManifests.keySet());
      java.util.Collections.sort(var1);
      return var1;
   }

   /** ENG-T2: per-cuboid precedence rows for one model - replicates
    * resolveModelMaterials' exact decision tree (sidecar first, then the
    * blocks.json block binding, then block 3) without applying anything. */
   public List<MaterialPrecedence> materialPrecedenceReport(String var1) {
      ArrayList<MaterialPrecedence> var2 = new ArrayList<>();
      Model var3 = this.modelForRender(var1);
      if (var3 == null) {
         return var2;
      } else {
         Map var4 = this.materialManifests.get(var3.key);
         BlockRegistry var5 = BlockRegistry.get();

         for (int var6 = 0; var6 < var3.cuboids.size(); var6++) {
            Cuboid var7 = var3.cuboids.get(var6);
            MaterialPrecedence var8 = new MaterialPrecedence();
            var8.modelKey = var3.key;
            var8.cuboidIndex = var6;
            var8.hexColor = var7.hexColor == null ? null : "#" + var7.hexColor;
            var8.materialStem = var7.material;
            if (var4 != null && var7.hexColor != null) {
               String var9 = (String)var4.get(var7.hexColor);
               if (var9 != null) {
                  var8.sidecarTexture = var9;
                  var8.sidecarLayer = Atlas.textureLayerAny(var9);
               }
            }

            String var10 = materialBlockKey(var7.material);
            var8.blockBindingKey = var10;
            int var11 = var5.id(var10);
            var8.blockBindingId = var11;
            BlockRegistry.Def var12 = var11 > 0 ? var5.def(var11) : null;
            if (var12 != null) {
               var8.blockBindingTexture = var12.side != null ? var12.side.png : null;
               var8.blockBindingLayer = var12.layerSide;
            }

            if (var8.sidecarLayer >= 0) {
               var8.wonChannel = "sidecar";
               var8.resolvedTexture = var8.sidecarTexture;
            } else if (var12 != null) {
               var8.wonChannel = "blockBinding";
               var8.resolvedTexture = var8.blockBindingTexture;
            } else {
               BlockRegistry.Def var13 = var5.def(3);
               var8.wonChannel = "fallbackBlock3";
               var8.resolvedTexture = var13 != null && var13.side != null ? var13.side.png : null;
            }

            var2.add(var8);
         }

         return var2;
      }
   }

   public Map<String, String> materialManifest(String var1) {
      return this.materialManifests.get(var1);
   }

   public Model modelAny(String var1) {
      Model var2 = this.models.get(var1);
      if (var2 != null) {
         return var2;
      } else {
         String var3 = MODEL_ALIASES.get(var1);
         return var3 != null ? this.models.get(var3) : null;
      }
   }

   /** WO2 (SEAM-W): the exported-geometry blade measurement. Walks the
    * PARSED document (the same cuboids the draw lane emits - never a
    * replica, never a code constant): out[0] = the model's forward (muzzle,
    * -Z per Law 3) extent in meters measured from the root plane; out[1] =
    * the max lateral half-extent in meters. Returns false when the key does
    * not resolve. Caller-owned buffer (Law 7: no allocation). */
   public boolean bladeExtentInto(String var1, double[] var2) {
      Model var3 = this.modelAny(var1);
      if (var3 == null) {
         return false;
      } else {
         double var4 = 0.0;
         double var6 = 0.0;
         for (Cuboid var10 : var3.cuboids) {
            var4 = Math.min(var4, Math.min(var10.from[2], var10.to[2]));
            var6 = Math.max(var6, Math.max(Math.abs(var10.from[0]), Math.abs(var10.to[0])));
            var6 = Math.max(var6, Math.max(Math.abs(var10.from[1]), Math.abs(var10.to[1])));
         }

         var2[0] = -var4;
         var2[1] = var6;
         return true;
      }
   }

   /** ROUND 11: the strata.flora.v1 mesh registry. */
   private final LinkedHashMap<String, FloraMesh> floraMeshes = new LinkedHashMap<>();

   public FloraMesh floraMesh(String var1) {
      return this.floraMeshes.get(var1);
   }

   public boolean isFloraMesh(String var1) {
      return var1 != null && this.floraMeshes.containsKey(var1);
   }

   public int floraMeshCount() {
      return this.floraMeshes.size();
   }

   /** ROUND 11: append a flora MESH through the same 13-float kit contract as
    * appendModel - geometry/materials/scale are the authored ones (16 px =
   * 1 m), the carrier block centre is the anchor, kit yaw rotates the whole
    * plant around it, and every triangle keeps its per-part atlas layer. */
   public int appendFloraMesh(FloatBuffer var1, String var2, float var3, float var4, float var5, float var6, float var7,
                               float var8) {
      FloraMesh var9 = this.floraMeshes.get(var2);
      return var9 == null ? 0 : var9.append(var1, var3, var4, var5, var6, var7, var8);
   }

   /** ROUND 11: capacity accounting for a flora mesh key - must equal what
    * appendFloraMesh will actually write, so the pre-check in appendKit can
    * never guess low. */
   public int floraMeshFloatNeed(String var1) {
      FloraMesh var2 = this.floraMeshes.get(var1);
      return var2 == null ? 0 : var2.floatNeed();
   }

   /** ROUND 4 FIX 1: the shared machine/kit render resolution path.
    * Exact model-key lookup first, then the explicit MODEL_ALIASES fallback.
    * The machine mesh path (Renderer buildMachineMesh -> Blocks.key(blockId))
    * and the kit path (appendKit -> kitModelKey) both hand the RAW block key
    * to appendModel, whose old models.get() exact lookup silently returned 0
    * verts for every aliased machine (mach_floodlight_pylon,
    * mach_hv_relay_transformer rendered NOTHING at all - round 3, §5).
    * Exact keys keep winning; only currently-invisible models change.
    * Unresolved keys get ONE clear stderr warning per key per session
    * (round 3 R3-P2: make the next invisible machine a log line). */
   public Model modelForRender(String var1) {
      Model var2 = this.models.get(var1);
      if (var2 == null) {
         String var3 = MODEL_ALIASES.get(var1);
         if (var3 != null) {
            var2 = this.models.get(var3);
         }
      }

      if (var2 == null) {
         warnUnresolvedModelKey(var1);
      }

      return var2;
   }

   private static final Set<String> UNRESOLVED_MODEL_WARNED = new HashSet<>();

   // ROUND 9: observability counters for the designbridge.boxmodel.v1
   // contract (docs/ROUND9_SPATIAL_CONTRACTS.md s2/s5). Shipped assets were
   // measured BEFORE this change: 0/248 declare units, 85 carry sockets
   // objects the v1 parser silently dropped, animation keys carry
   // scale/ease/visible/color the rig ignores (104/102/10/25 keys).
   private static int r9UnitsDeclared;
   private static int r9UnitsUndeclared;
   private static int r9SocketsLoaded;
   private static int r9SocketsDropped;
   private static int r9IgnoredAnimKeys;
   /** WO2 §13-1 (SEAM-A): per-DesignBridge ease ingestion - token -> resolved
    * key count (boot-time only; parsing is off the hot path). */
   private final LinkedHashMap<String, Integer> easeIngest = new LinkedHashMap<>();
   /** WO2 §13-1: the latch for genuinely-unknown ease tokens - one warn per
    * (clip, token), named in the ingestion report. Silent fallback BANNED. */
   private final HashSet<String> easeWarnLatch = new HashSet<>();
   private static int r9Rejected;

   private static void warnUnresolvedModelKey(String var0) {
      if (var0 != null && !var0.isEmpty() && UNRESOLVED_MODEL_WARNED.add(var0)) {
         System.err.println(
            "[designbridge] WARNING: no boxmodel for key '"
               + var0
               + "' (no exact match and no MODEL_ALIASES entry) - it renders NOTHING on the machine/kit path"
         );
      }
   }

   /** ROUND 8 FIX (COMMIT 1): shared dominant-axis planar UV synthesis.
    * Faithful Java port of DesignBridge Studio ui/js/07-slot-textures.js
    * generatePlanarUVsInto (~L188-207): the face's dominant axis is chosen
    * from |normal| (X-dominant -> (u,v)=(z,y), Y-dominant -> (x,z),
    * Z-dominant -> (x,y)) and uv = voxelCoordinate / tileVoxels.
    * Inputs are STATIC pivot-relative model-space face corners in BLOCK
    * units (1 block = 16 voxels, so voxel = block * 16 and uv = block * 16
    * / tileVoxels); with tileVoxels = 16 one texture tile spans exactly one
    * block face, i.e. the engine's 16-texels-per-metre convention.
    * Callers must pass pre-pose / pre-yaw / pre-hand-transform corners so
    * animated rigs never get swimming UVs. This is the ONE implementation
    * shared by HandRenderer (held weapons/items) and the machine/kit/mob
    * mesher (appendFace) so the two paths cannot diverge. */
   public static void planarFaceUVs(double[][] corners, double[] normal, int tileVoxels, float[] outU, float[] outV) {
      double nx = Math.abs(normal[0]);
      double ny = Math.abs(normal[1]);
      double nz = Math.abs(normal[2]);
      double scale = 16.0 / (double)tileVoxels;

      for (int i = 0; i < corners.length; i++) {
         double u;
         double v;
         if (nx >= ny && nx >= nz) {
            u = corners[i][2];
            v = corners[i][1];
         } else if (ny >= nx && ny >= nz) {
            u = corners[i][0];
            v = corners[i][2];
         } else {
            u = corners[i][0];
            v = corners[i][1];
         }

         outU[i] = (float)(u * scale);
         outV[i] = (float)(v * scale);
      }
   }

   public Model parseJson(String var1, String var2) {
      return this.parse((JsonObject)new Gson().fromJson(var1, JsonObject.class), var2);
   }

   private Model parse(JsonObject var1, String var2) {
      if (var1.has("format")
         && !var1.get("format").isJsonNull()
         && var1.get("format").isJsonPrimitive()
         && !var1.get("format").getAsJsonPrimitive().isNumber()
         && "designbridge.boxmodel.v1".equals(var1.get("format").getAsString())) {
         return this.parseV1(var1, var2);
      } else {
         Model var3 = new Model();
         var3.key = var1.has("key") ? var1.get("key").getAsString() : var2;
         if (var1.has("cuboids")) {
            for (JsonElement var5 : var1.getAsJsonArray("cuboids")) {
               JsonObject var6 = var5.getAsJsonObject();
               Cuboid var7 = new Cuboid();
               var7.from = vec(var6, "from", new double[]{0.0, 0.0, 0.0});
               var7.to = vec(var6, "to", new double[]{1.0, 1.0, 1.0});
               var7.rot = var6.has("rot") ? vec(var6, "rot", null) : null;
               var7.pivot = var6.has("pivot") ? vec(var6, "pivot", null) : null;
               var7.material = var6.has("material") ? var6.get("material").getAsString() : "smooth_stone";
               var7.bone = var6.has("bone") ? var6.get("bone").getAsString() : null;
               var7.wear = var6.has("wear") ? var6.get("wear").getAsFloat() : 0.0F;
               var7.emissive = var6.has("emissive") && var6.get("emissive").getAsBoolean();
               if (var6.has("emissiveChannel")) {
                  var7.emissiveChannel = var6.get("emissiveChannel").getAsString();
               }

               var3.cuboids.add(var7);
            }
         }

         if (var1.has("sockets")) {
            JsonObject var9 = var1.getAsJsonObject("sockets");

            for (Entry var13 : var9.entrySet()) {
               var3.sockets.put((String)var13.getKey(), vecEl((JsonElement)var13.getValue()));
            }
         }

         if (var1.has("bones")) {
            JsonObject var10 = var1.getAsJsonObject("bones");

            for (Entry var14 : var10.entrySet()) {
               Bone var15 = new Bone((String)var14.getKey());
               JsonObject var8 = ((JsonElement)var14.getValue()).getAsJsonObject();
               if (var8.has("pivot")) {
                  var15.pivot = vecEl(var8.get("pivot"));
               }

               if (var8.has("parent")) {
                  var15.parent = var8.get("parent").getAsString();
               }

               var3.bones.put(var15.name, var15);
            }
         }

         return var3;
      }
   }

   /** ROUND 9 strict 3-number array read for the boxmodel contract: rejects
    * (throws, with the full field path) short/typed/non-finite arrays that
    * vec() would silently misread via Gson (getAsDouble on strings,
    * ArrayIndexOutOfBounds on short arrays, NaN accepted). */
   private static double[] r9vec3(JsonObject var0, String var1, String var2) {
      if (!var0.has(var1) || !var0.get(var1).isJsonArray()) {
         throw new IllegalArgumentException(var2 + ": field '" + var1 + "' must be a 3-number array");
      }

      JsonArray var3 = var0.getAsJsonArray(var1);
      if (var3.size() != 3) {
         throw new IllegalArgumentException(var2 + ": field '" + var1 + "' must have 3 numbers, got " + var3.size());
      }

      double[] var4 = new double[3];

      for (int var5 = 0; var5 < 3; var5++) {
         if (!var3.get(var5).isJsonPrimitive() || var3.get(var5).getAsJsonPrimitive().isString() || var3.get(var5).getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(var2 + ": field '" + var1 + "'[" + var5 + "] must be a number");
         }

         double var6;

         try {
            var6 = var3.get(var5).getAsDouble();
         } catch (NumberFormatException var8x) {
            throw new IllegalArgumentException(var2 + ": field '" + var1 + "'[" + var5 + "] is not a finite number");
         }

         if (!Double.isFinite(var6)) {
            throw new IllegalArgumentException(var2 + ": field '" + var1 + "'[" + var5 + "] is not finite: " + var6);
         }

         var4[var5] = var6;
      }

      return var4;
   }

   private Model parseV1(JsonObject var1, String var2) {
      // ROUND 9 units declaration (JSON_FORMATS s2): a v1 file may declare
      // "units": "vox" + "voxPerMetre": 16. When declared, ANY other value is
      // a rejection (the engine implements exactly one conversion); when
      // absent, the vox/16 interpretation is applied and counted so the
      // undeclared state is observable.
      String r9units = var1.has("units") && !var1.get("units").isJsonNull() && var1.get("units").isJsonPrimitive() && var1.get("units").getAsJsonPrimitive().isString()
         ? var1.get("units").getAsString() : null;
      double r9vpm = Double.NaN;
      if (var1.has("voxPerMetre") && !var1.get("voxPerMetre").isJsonNull() && var1.get("voxPerMetre").isJsonPrimitive() && !var1.get("voxPerMetre").getAsJsonPrimitive().isString()) {
         try {
            r9vpm = var1.get("voxPerMetre").getAsDouble();
         } catch (NumberFormatException r9e) {
            r9vpm = Double.NaN;
         }
      }

      if (r9units != null || !Double.isNaN(r9vpm)) {
         if (!"vox".equals(r9units) || Double.isNaN(r9vpm) || Math.abs(r9vpm - 16.0) > 1.0E-9) {
            System.err.println("[designbridge] REJECTED '" + var2 + "': units declaration \"units\": \"" + r9units
               + "\", \"voxPerMetre\": " + (Double.isNaN(r9vpm) ? "<missing>" : String.valueOf(r9vpm))
               + " is not the supported \"vox\"/16 contract (docs/ROUND9_SPATIAL_CONTRACTS.md s2)");
            return null;
         }

         r9UnitsDeclared++;
      } else {
         r9UnitsUndeclared++;
      }

      Model var3 = new Model();
      var3.key = var2;
      var3.name = var1.has("name") && var1.get("name").isJsonPrimitive() ? var1.get("name").getAsString() : var2;
      var3.entityAnchored = ENTITY_ANCHORED.contains(var2);
      double var4 = var3.entityAnchored ? 0.0 : 0.5;

      for (JsonElement var8 : var1.has("bones") ? var1.getAsJsonArray("bones") : new JsonArray()) {
         JsonObject var9 = var8.getAsJsonObject();
         String var10 = var9.has("name") ? var9.get("name").getAsString() : "bone";
         Bone var11 = new Bone(var10);
         if (var9.has("parent") && !var9.get("parent").isJsonNull()) {
            var11.parent = var9.get("parent").getAsString();
         }

         double[] var12 = vec(var9, "pivot", new double[]{0.0, 0.0, 0.0});
         // ROUND 9: when a pivot IS authored it must be a clean 3-number array.
         if (var9.has("pivot")) {
            r9vec3(var9, "pivot", "model '" + var2 + "' bone '" + var10 + "'");
         }

         var11.pivot = new double[]{var12[0] * 0.0625 + var4, var12[1] * 0.0625, var12[2] * 0.0625 + var4};
         var3.bones.put(var10, var11);
         var3.boneOrder.add(var11);
         JsonArray var13 = var9.has("cubes") ? var9.getAsJsonArray("cubes") : new JsonArray();

         for (JsonElement var15 : var13) {
            JsonObject var16 = var15.getAsJsonObject();
            Cuboid var17 = new Cuboid();
            // ROUND 9: strict reads for authored geometry - origin/size must be
            // clean 3-number arrays (no short arrays, no NaN), else the model
            // is rejected with the exact field path.
            if (var16.has("origin")) {
               r9vec3(var16, "origin", "model '" + var2 + "' bone '" + var10 + "' cube");
            }

            if (var16.has("size")) {
               r9vec3(var16, "size", "model '" + var2 + "' bone '" + var10 + "' cube");
            }

            double[] var18 = vec(var16, "origin", new double[]{0.0, 0.0, 0.0});
            double[] var19 = vec(var16, "size", new double[]{1.0, 1.0, 1.0});
            var17.from = new double[]{var18[0] * 0.0625 + var4, var18[1] * 0.0625, var18[2] * 0.0625 + var4};
            var17.to = new double[]{(var18[0] + var19[0]) * 0.0625 + var4, (var18[1] + var19[1]) * 0.0625, (var18[2] + var19[2]) * 0.0625 + var4};
            String var20 = var16.has("color") ? var16.get("color").getAsString() : null;
            String[] var21 = hexMaterial(var20);
            var17.material = var21[0];
            var17.emissiveChannel = var21[1];
            var17.emissive = var21[1] != null;
            var17.wear = var17.emissive ? 0.0F : 0.15F;
            var17.hexColor = var20 == null ? null : var20.replace("#", "").toLowerCase();
            var17.bone = var10;
            var3.cuboids.add(var17);
         }

         if (var13.isEmpty()) {
            var3.sockets.put(var10, (double[])var11.pivot.clone());
            var3.socketBones.put(var10, var10);
         }
      }

      // ROUND 9: the v1 schema's sockets object {name: {bone, offset:[3]}}
      // was silently dropped by this adapter before (85 of 248 shipped files
      // carry one - armor footstep/fx anchors, machine power/vfx points).
      // Socket position = bone pivot + offset (offset in VOXELS, x0.0625);
      // the socket RIDES the named bone in socketWorld/boneTransformPoint.
      // Unknown bone = lint rule R2: warn + drop that socket, never guess.
      if (var1.has("sockets") && var1.get("sockets").isJsonObject()) {
         for (Entry r9se : var1.getAsJsonObject("sockets").entrySet()) {
            String r9name = (String)r9se.getKey();
            JsonObject r9sock = ((JsonElement)r9se.getValue()).getAsJsonObject();
            String r9bone = r9sock.has("bone") && !r9sock.get("bone").isJsonNull() ? r9sock.get("bone").getAsString() : null;
            if (r9bone == null || !var3.bones.containsKey(r9bone)) {
               if (r9SocketsDropped < 5) {
                  System.err.println("[designbridge] model '" + var2 + "': socket '" + r9name + "' names unknown bone '"
                     + r9bone + "' - dropped (lint R2: did you mean one of " + var3.bones.keySet().stream().limit(6).toList() + "?)");
               }

               r9SocketsDropped++;
               continue;
            }

            double[] r9off = r9sock.has("offset") ? r9vec3(r9sock, "offset", "model '" + var2 + "' socket '" + r9name + "'") : new double[]{0.0, 0.0, 0.0};
            Bone r9sb = var3.bones.get(r9bone);
            var3.sockets.put(r9name, new double[]{r9sb.pivot[0] + r9off[0] * 0.0625, r9sb.pivot[1] + r9off[1] * 0.0625, r9sb.pivot[2] + r9off[2] * 0.0625});
            var3.socketBones.put(r9name, r9bone);
            r9SocketsLoaded++;
         }
      }

      if (var1.has("animations")) {
         JsonObject var26 = var1.getAsJsonObject("animations");

         for (Entry var28 : var26.entrySet()) {
            String var29 = (String)var28.getKey();
            JsonObject var30 = ((JsonElement)var28.getValue()).getAsJsonObject();
            boolean var31 = var30.has("loop") && var30.get("loop").getAsBoolean();
            JsonArray var32 = var30.has("keys") ? var30.getAsJsonArray("keys") : new JsonArray();
            LinkedHashMap<String, List<double[]>> var33 = new LinkedHashMap<>();
            // R15 (S5): parallel per-key visual state (ease/scale/color/visible)
            LinkedHashMap<String, List<Object[]>> r15keys = new LinkedHashMap<>();
            float var34 = 0.0F;

            for (JsonElement var37 : var32) {
               JsonObject var39 = var37.getAsJsonObject();
               // W1: hoist the bone name BEFORE the ease check so the
               // unknown-token latch can name clip+bone+token (the latch key
               // and the warn line both carry all three).
               String var41 = var39.has("bone") ? var39.get("bone").getAsString() : "bone";
               // R15 (S5): the runtime IMPLEMENTS the studio key grammar now -
               // scale/ease/visible/color are parsed, validated and applied.
               // r9IgnoredAnimKeys now counts only UNPARSEABLE values (it
               // stays honest for genuinely broken rigs).
               String r15ease = var39.has("ease") && !var39.get("ease").isJsonNull() ? var39.get("ease").getAsString() : null;
               if (r15ease != null) {
                  if (AnimEases.of(r15ease) == null) {
                     // WO2 §13-1 / W1: BANNED silent fallback. One loud LATCHED
                     // warn per (clip, BONE, token) instead of the per-key
                     // spam, the token is named in the ingestion report, and
                     // the key falls to linear (the hot path stays safe).
                     // Measured before the alias map: 274 authored keys
                     // across the corpus hit this branch (in_out 204 / out 64
                     // / in 6) - every attack, dodge and parry played LINEAR.
                     if (this.easeWarnLatch.add(var29 + ":" + var41 + ":" + r15ease)) {
                        System.err.println("[designbridge] clip '" + var29 + "' bone '" + var41
                           + "': unknown ease token '" + r15ease
                           + "' - linear fallback LATCHED (named in the ease ingestion report;"
                           + " fix the rig or extend AnimEases.ALIASES)");
                     }
                     r9IgnoredAnimKeys++;
                     r15ease = null;
                  } else {
                     this.easeIngest.merge(r15ease, 1, Integer::sum);
                  }
               }

               double[] r15scale = null;
               String r15color = null;
               Boolean r15vis = null;
               if (var39.has("scale") && !var39.get("scale").isJsonNull()) {
                  try {
                     JsonArray r15s = var39.getAsJsonArray("scale");
                     r15scale = new double[]{r15s.get(0).getAsDouble(), r15s.get(1).getAsDouble(), r15s.get(2).getAsDouble()};
                     if (r15s.size() != 3) {
                        r15scale = null;
                     }
                  } catch (Exception var40x) {
                     System.err.println("[designbridge] clip '" + var29 + "': bad scale key - dropped");
                     r9IgnoredAnimKeys++;
                  }
               }

               if (var39.has("color") && !var39.get("color").isJsonNull()) {
                  r15color = var39.get("color").getAsString();
               }

               if (var39.has("visible") && !var39.get("visible").isJsonNull()) {
                  r15vis = var39.get("visible").getAsBoolean();
               }

               // (bone name var41 hoisted above for the W1 latch)
               double[] var43 = vec(var39, "rot", new double[]{0.0, 0.0, 0.0});
               double[] var45 = var39.has("pos") ? vec(var39, "pos", new double[]{0.0, 0.0, 0.0}) : new double[]{0.0, 0.0, 0.0};
               // ROUND 9 VERIFIED: pos keys are authored in VOXELS and are
               // converted x0.0625 at EVAL time (evalClip), not at parse -
               // the Track stores raw voxel numbers and every evalClip output
               // is already in model-space blocks. (A parse-time conversion
               // here would double-scale - caught by the Fixture E E2E.)
               double var22 = var39.has("t") ? var39.get("t").getAsDouble() : 0.0;
               var34 = Math.max(var34, (float)var22);
               List<double[]> r15list = var33.computeIfAbsent(var41, var0 -> new ArrayList<>());
               r15list.add(new double[]{var22, var43[0], var43[1], var43[2], var45[0], var45[1], var45[2]});
               r15keys.computeIfAbsent(var41, var0 -> new ArrayList<>()).add(new Object[]{var22, r15ease, r15scale, r15color, r15vis});
            }

            Clip var36 = new Clip(var29, var31, var34);

            for (Entry<String, List<double[]>> var40 : var33.entrySet()) {
               List<double[]> var42 = var40.getValue();
               var42.sort((var0, var1x) -> Double.compare(var0[0], var1x[0]));
               List<Object[]> r15k = r15keys.get(var40.getKey());
               if (r15k != null) {
                  r15k.sort((var0, var1x) -> Double.compare((Double)var0[0], (Double)var1x[0]));
               }

               int var44 = var42.size();
               float[] var46 = new float[var44];
               float[][] var47 = new float[var44][3];
               float[][] var23 = new float[var44][3];
               String[] r15easeArr = new String[var44];
               float[][] r15scaleArr = new float[var44][];
               String[] r15colorArr = new String[var44];
               Boolean[] r15visArr = new Boolean[var44];

               for (int var24 = 0; var24 < var44; var24++) {
                  double[] var25 = (double[])var42.get(var24);
                  var46[var24] = (float)var25[0];
                  var47[var24][0] = (float)var25[1];
                  var47[var24][1] = (float)var25[2];
                  var47[var24][2] = (float)var25[3];
                  var23[var24][0] = (float)var25[4];
                  var23[var24][1] = (float)var25[5];
                  var23[var24][2] = (float)var25[6];
                  if (r15k != null && var24 < r15k.size()) {
                     Object[] r15row = r15k.get(var24);
                     r15easeArr[var24] = (String)r15row[1];
                     if (r15row[2] instanceof double[] r15sc) {
                        r15scaleArr[var24] = new float[]{(float)r15sc[0], (float)r15sc[1], (float)r15sc[2]};
                     }

                     r15colorArr[var24] = (String)r15row[3];
                     r15visArr[var24] = (Boolean)r15row[4];
                  }
               }

               var36.tracks.put((String)var40.getKey(), new Track((String)var40.getKey(), var46, var47, var23, r15easeArr, r15scaleArr, r15colorArr, r15visArr));
            }

            // R15 (S5): the event schedule - parsed, validated against the
            // nine canon types, sorted by t. Unknown types are REFUSED with
            // a loud error (the directive: never claim an event works just
            // because the JSON parser accepted it).
            if (var30.has("events")) {
               for (JsonElement r15ev : var30.getAsJsonArray("events")) {
                  JsonObject r15e = r15ev.getAsJsonObject();
                  String r15type = r15e.has("type") ? r15e.get("type").getAsString() : null;
                  if (r15type == null || !AnimRuntime.CANON_EVENT_TYPES.contains(r15type)) {
                     System.err.println("[designbridge] clip '" + var29 + "': REFUSED event with type '" + r15type + "' (canon types: " + AnimRuntime.CANON_EVENT_TYPES + ")");
                     r9IgnoredAnimKeys++;
                     continue;
                  }

                  double r15t = r15e.has("t") ? r15e.get("t").getAsDouble() : 0.0;
                  ClipEvent r15ce = new ClipEvent(
                     r15t,
                     r15type,
                     r15e.has("name") ? r15e.get("name").getAsString() : "",
                     r15e.has("bone") && !r15e.get("bone").isJsonNull() ? r15e.get("bone").getAsString() : null,
                     r15e.has("socket") && !r15e.get("socket").isJsonNull() ? r15e.get("socket").getAsString() : null
                  );
                  if (r15e.has("params") && r15e.get("params").isJsonObject()) {
                     for (Entry<String, JsonElement> r15p : r15e.getAsJsonObject("params").entrySet()) {
                        JsonElement r15pv = r15p.getValue();
                        if (r15pv.isJsonPrimitive() && r15pv.getAsJsonPrimitive().isNumber()) {
                           r15ce.params.put(r15p.getKey(), r15pv.getAsDouble());
                        } else if (r15pv.isJsonPrimitive()) {
                           r15ce.params.put(r15p.getKey(), r15pv.getAsString());
                        }
                     }
                  }

                  var36.events.add(r15ce);
               }

               var36.events.sort((var0, var1x) -> Double.compare(var0.t, var1x.t));
            }

            // R15 (S5): the runtime-only extras
            if (var30.has("shake")) {
               for (JsonElement r15sh : var30.getAsJsonArray("shake")) {
                  JsonObject r15so = r15sh.getAsJsonObject();
                  var36.shakes.add(new ShakeExtra(
                     r15so.has("bone") ? r15so.get("bone").getAsString() : "root",
                     r15so.has("amp") ? r15so.get("amp").getAsFloat() : 1.0F,
                     r15so.has("freq") ? r15so.get("freq").getAsFloat() : 10.0F
                  ));
               }
            }

            if (var30.has("spin")) {
               for (JsonElement r15sp : var30.getAsJsonArray("spin")) {
                  JsonObject r15so = r15sp.getAsJsonObject();
                  var36.spins.add(new SpinExtra(
                     r15so.has("bone") ? r15so.get("bone").getAsString() : "root",
                     r15so.has("axis") ? r15so.get("axis").getAsString() : "y",
                     r15so.has("rate") ? r15so.get("rate").getAsFloat() : 1.0F
                  ));
               }
            }

            if (var30.has("fps") && !var30.get("fps").isJsonNull()) {
               var36.fps = var30.get("fps").getAsFloat();
            }

            var3.clips.put(var29, var36);
         }
      }

      // R15 (S5): the studio fx bank declared on the model (name -> recipe
      // params; the CONSUMERS live in AnimRuntime/particles).
      if (var1.has("fx") && var1.get("fx").isJsonObject()) {
         for (Entry<String, JsonElement> r15fx : var1.getAsJsonObject("fx").entrySet()) {
            JsonObject r15fo = r15fx.getValue().getAsJsonObject();
            Map<String, Object> r15m = new LinkedHashMap<>();

            for (Entry<String, JsonElement> r15e2 : r15fo.entrySet()) {
               JsonElement r15pv = r15e2.getValue();
               if (r15pv.isJsonPrimitive() && r15pv.getAsJsonPrimitive().isNumber()) {
                  r15m.put(r15e2.getKey(), r15pv.getAsDouble());
               } else if (r15pv.isJsonPrimitive()) {
                  r15m.put(r15e2.getKey(), r15pv.getAsString());
               }
            }

            var3.fx.put(r15fx.getKey(), r15m);
         }
      }

      return var3;
   }

   /** v5.6.1: name of the model's first looping clip (for data-driven machine
    *  animation fallbacks), or null when the model has no looping clip. */
   public String firstLoopingClip(String var1) {
      Model var2 = this.models.get(var1);
      if (var2 == null) {
         return null;
      } else {
         for (Entry<String, Clip> var4 : var2.clips.entrySet()) {
            if (var4.getValue().loop) {
               return var4.getKey();
            }
         }

         return null;
      }
   }

   /** R15 (S5): the clip accessor the AnimRuntime players use. */
   public Clip clip(String var1, String var2) {
      Model var3 = this.models.get(var1);
      return var3 == null ? null : var3.clips.get(var2);
   }

   public Map<String, float[]> evaluatePose(String var1, String var2, float var3, Map<String, float[]> var4) {
      Model var5 = this.models.get(var1);
      if (var5 == null) {
         return null;
      } else {
         Clip var6 = var5.clips.get(var2);
         return var6 == null ? null : evalClip(var6, var3, var4);
      }
   }

   public static Map<String, float[]> evalClip(Clip var0, float var1, Map<String, float[]> var2) {
      float var3 = var0.duration > 1.0E-6F ? (var0.loop ? positiveMod(var1, var0.duration) : Math.min(Math.max(var1, 0.0F), var0.duration)) : 0.0F;

      for (Track var5 : var0.tracks.values()) {
         float[] var6 = (float[])var2.get(var5.bone);
         if (var6 == null || var6.length < 6) {
            var6 = new float[6];
            var2.put(var5.bone, var6);
         }

         int var7 = var5.ts.length;
         if (var7 != 0) {
            int var8 = 0;

            while (var8 < var7 - 1 && var5.ts[var8 + 1] < var3) {
               var8++;
            }

            if (var8 >= var7 - 1) {
               var6[0] = var5.rot[var7 - 1][0];
               var6[1] = var5.rot[var7 - 1][1];
               var6[2] = var5.rot[var7 - 1][2];
               var6[3] = (float)((double)var5.pos[var7 - 1][0] * 0.0625);
               var6[4] = (float)((double)var5.pos[var7 - 1][1] * 0.0625);
               var6[5] = (float)((double)var5.pos[var7 - 1][2] * 0.0625);
            } else {
               float var9 = var5.ts[var8];
               float var10 = var5.ts[var8 + 1];
               float var11 = var10 > var9 + 1.0E-6F ? (var3 - var9) / (var10 - var9) : 0.0F;
               var11 = Math.max(0.0F, Math.min(1.0F, var11));
               // R15 (S5): the per-segment ease from the studio grammar
               String r15e = var5.ease != null && var8 < var5.ease.length ? var5.ease[var8] : null;
               float var11e = r15e != null ? AnimEases.apply(r15e, var11) : var11;

               for (int var12 = 0; var12 < 3; var12++) {
                  var6[var12] = var5.rot[var8][var12] + (var5.rot[var8 + 1][var12] - var5.rot[var8][var12]) * var11e;
                  var6[3 + var12] = (float)((double)(var5.pos[var8][var12] + (var5.pos[var8 + 1][var12] - var5.pos[var8][var12]) * var11e) * 0.0625);
               }
            }
         }
      }

      return var2;
   }

   /** R15 (S5): the per-key visual state at time t - scale, color tint and
    * visibility interpolated in step with the pose (linear between
    * keys; step-ease authors get exact control through their keys). */
   public static void evalVisual(Clip var0, float var1, Map<String, Visual> var2) {
      float var3 = var0.duration > 1.0E-6F ? (var0.loop ? positiveMod(var1, var0.duration) : Math.min(Math.max(var1, 0.0F), var0.duration)) : 0.0F;

      for (Track var5 : var0.tracks.values()) {
         if (var5.scale == null && var5.color == null && var5.visible == null) {
            continue;
         }

         int var7 = var5.ts.length;
         if (var7 == 0) {
            continue;
         }

         int var8 = 0;

         while (var8 < var7 - 1 && var5.ts[var8 + 1] < var3) {
            var8++;
         }

         Visual var9 = var2.get(var5.bone);
         if (var9 == null) {
            var9 = new Visual();
            var2.put(var5.bone, var9);
         }

         float[] var10 = var5.scale != null && var8 < var5.scale.length ? var5.scale[var8] : null;
         if (var10 != null) {
            var9.scaleX = var10[0];
            var9.scaleY = var10[1];
            var9.scaleZ = var10[2];
         }

         if (var5.color != null && var8 < var5.color.length && var5.color[var8] != null) {
            var9.color = var5.color[var8];
         }

         if (var5.visible != null && var8 < var5.visible.length && var5.visible[var8] != null) {
            var9.visible = var5.visible[var8];
         }
      }

   }

   private static float positiveMod(float var0, float var1) {
      float var2 = var0 % var1;
      return var2 < 0.0F ? var2 + var1 : var2;
   }

   public double[] socketWorld(String var1, String var2, double var3, double var5, double var7, float var9, Map<String, float[]> var10, float var11) {
      Model var12 = this.models.get(var1);
      if (var12 == null) {
         return null;
      } else {
         double[] var13 = var12.sockets.get(var2);
         String var14 = var12.socketBones.get(var2);
         if (var13 == null) {
            Object var15 = null;
            if (var12.bones.containsKey(var2)) {
               var15 = var2;
            } else {
               var15 = SOCKET_BONE_FALLBACK.get(var1 + ":" + var2);
            }

            if (var15 != null) {
               Bone var16 = var12.bones.get(var15);
               if (var16 != null) {
                  var13 = new double[]{var16.pivot[0], var16.pivot[1], var16.pivot[2]};
                  var14 = (String)var15;
               }
            }
         }

         if (var13 == null) {
            return null;
         } else {
            if (var14 != null && var10 != null && !var10.isEmpty()) {
               var13 = this.boneTransformPoint(var12, var14, var13, var10);
            }

            var13 = rotYAroundPivot(var13[0], var13[1], var13[2], (double)var9, var12.entityAnchored ? new double[]{0.0, 0.0} : new double[]{0.5, 0.5});
            return new double[]{var3 + var13[0] * (double)var11, var5 + var13[1] * (double)var11, var7 + var13[2] * (double)var11};
         }
      }
   }

   /** STRATA 1.0 perf: allocation-free socketWorld - writes the world socket
    * position into out[0..2] and returns out, or null when unresolved (same
    * contract as socketWorld). Hot per-frame light staging goes through here
    * with a reused scratch array. */
   public double[] socketWorldInto(
      String var1, String var2, double var3, double var5, double var7, float var9, Map<String, float[]> var10, float var11, double[] var12out
   ) {
      Model var12 = this.models.get(var1);
      if (var12 == null) {
         return null;
      } else {
         double[] var13 = var12.sockets.get(var2);
         String var14 = var12.socketBones.get(var2);
         if (var13 == null) {
            Object var15 = null;
            if (var12.bones.containsKey(var2)) {
               var15 = var2;
            } else {
               var15 = SOCKET_BONE_FALLBACK.get(var1 + ":" + var2);
            }

            if (var15 != null) {
               Bone var16 = var12.bones.get(var15);
               if (var16 != null) {
                  var13 = var16.pivot;
                  var14 = (String)var15;
               }
            }
         }

         if (var13 == null) {
            return null;
         } else {
            double var17x = var13[0];
            double var17y = var13[1];
            double var17z = var13[2];
            if (var14 != null && var10 != null && !var10.isEmpty()) {
               double[] var17t = this.boneTransformPoint(var12, var14, new double[]{var17x, var17y, var17z}, var10);
               var17x = var17t[0];
               var17y = var17t[1];
               var17z = var17t[2];
            }

            double var22 = var12.entityAnchored ? 0.0 : 0.5;
            double var24 = var17x - var22;
            double var26 = var17z - var22;
            double var28 = (double)var9 * Math.PI / 180.0;
            double var30 = Math.sin(var28);
            double var32 = Math.cos(var28);
            double var34x = var22 + var24 * var32 + var26 * var30;
            double var34z = var22 - var24 * var30 + var26 * var32;
            var12out[0] = var3 + var34x * (double)var11;
            var12out[1] = var5 + var17y * (double)var11;
            var12out[2] = var7 + var34z * (double)var11;
            return var12out;
         }
      }
   }

   public boolean socketResolves(String var1, String var2) {
      Model var3 = this.models.get(var1);
      if (var3 == null) {
         return false;
      } else if (var3.sockets.containsKey(var2)) {
         return true;
      } else {
         return var3.bones.containsKey(var2) ? true : SOCKET_BONE_FALLBACK.containsKey(var1 + ":" + var2);
      }
   }

   // ------------------------------------------------------------------
   // W2 (SEAM-2 lease, A2 dispatch): the socket ORIENTATION complement to
   // socketWorldInto. socketWorldInto composes POSITION ONLY down the bone
   // chain (boneTransformPoint) - the W1 report's stated limitation: "Held-
   // weapon orientation rides body yaw, not accumulated arm rotation".
   // boneMatrixInto composes the SAME chain walk (child-first, depth cap 8)
   // with ROTATION as well, using the SAME Euler grammar (rotXyz order:
   // Z, then Y, then X - the editor-matching convention) and the SAME yaw
   // convention (rotY), so there is exactly one rotation grammar in this
   // class. No second resolver: the socket/bone resolution block below is
   // copied verbatim from socketWorldInto, and the translation written into
   // out[12..14] IS the socketWorldInto position (called directly, so the
   // two can never diverge - socketWorldInto stays unchanged, additive).
   //
   // OUTPUT: 16 COLUMN-MAJOR floats (OpenGL convention, out[col*4+row])
   // mapping rig-local geometry to WORLD space:
   //     p_world = M . p_local
   // where the rotation part is Yaw . (bone-chain rotation) and the
   // translation part is the live socket world position. The shipped
   // muzzle convention (-Z forward weapon-local) needs NO conversion here:
   // callers transform their -Z-forward geometry by M directly and the
   // convention is preserved end to end (documented, converted never).
   //
   // Law 7: caller-owned buffer (no allocation here); the chain walk reuses
   // the same ArrayList pattern as boneTransformPoint (render thread only,
   // off the sim tick path).
   // ------------------------------------------------------------------
   private static final double[] SOCKET_POS_SCRATCH = new double[3];

   public float[] boneMatrixInto(
      String modelKey, String socketName, double wx, double wy, double wz,
      float yawDeg, Map<String, float[]> pose, float posScale, float[] out16
   ) {
      Model model = this.models.get(modelKey);
      if (model == null) {
         return null;
      } else {
         double[] sock = model.sockets.get(socketName);
         String socketBone = model.socketBones.get(socketName);
         if (sock == null) {
            String fb = null;
            if (model.bones.containsKey(socketName)) {
               fb = socketName;
            } else {
               fb = SOCKET_BONE_FALLBACK.get(modelKey + ":" + socketName);
            }

            if (fb != null) {
               Bone b = model.bones.get(fb);
               if (b != null) {
                  sock = b.pivot;
                  socketBone = fb;
               }
            }
         }

         if (sock == null) {
            return null;
         } else {
            // --- rotation: compose the SAME chain, child-first, as
            // boneTransformPoint - but as a 3x3 instead of per-point. Each
            // bone contributes rotXyz(rx, ry, rz) = Rx.Ry.Rz (applied to a
            // point: Z first, then Y, then X), matching rotXyz exactly.
            // row-major r[3][3]: r[row][col], v' = r . v
            float r00 = 1.0F, r01 = 0.0F, r02 = 0.0F;
            float r10 = 0.0F, r11 = 1.0F, r12 = 0.0F;
            float r20 = 0.0F, r21 = 0.0F, r22 = 1.0F;
            if (socketBone != null && pose != null && !pose.isEmpty()) {
               ArrayList<String> chain = new ArrayList<>();
               String cur = socketBone;
               while (cur != null && model.bones.containsKey(cur)) {
                  chain.add(cur);
                  cur = model.bones.get(cur).parent;
                  if (chain.size() > 8) {
                     break;
                  }
               }

               for (int i = 0; i < chain.size(); i++) {
                  float[] p = pose.get(chain.get(i));
                  if (p == null) {
                     continue;
                  }

                  // bone rotation matrix (row-major)
                  float[] m = eulerZyxMatrix(p[0], p[1], p[2]);
                  // left-multiply: R <- R_bone . R  (the child was applied
                  // first in the point math, so its matrix sits rightmost;
                  // walking the list child-first means each new bone
                  // premultiplies - same composite as boneTransformPoint)
                  float n00 = m[0] * r00 + m[1] * r10 + m[2] * r20;
                  float n01 = m[0] * r01 + m[1] * r11 + m[2] * r21;
                  float n02 = m[0] * r02 + m[1] * r12 + m[2] * r22;
                  float n10 = m[3] * r00 + m[4] * r10 + m[5] * r20;
                  float n11 = m[3] * r01 + m[4] * r11 + m[5] * r21;
                  float n12 = m[3] * r02 + m[4] * r12 + m[5] * r22;
                  float n20 = m[6] * r00 + m[7] * r10 + m[8] * r20;
                  float n21 = m[6] * r01 + m[7] * r11 + m[8] * r21;
                  float n22 = m[6] * r02 + m[7] * r12 + m[8] * r22;
                  r00 = n00; r01 = n01; r02 = n02;
                  r10 = n10; r11 = n11; r12 = n12;
                  r20 = n20; r21 = n21; r22 = n22;
               }
            }

            // --- entity yaw, SAME convention as socketWorldInto's inline
            // rotY (x' = x.cos + z.sin, z' = -x.sin + z.cos): R <- Yaw . R
            if (yawDeg != 0.0F) {
               double rad = (double)yawDeg * Math.PI / 180.0;
               double s = Math.sin(rad), c = Math.cos(rad);
               float n00 = (float)(c * (double)r00 + s * (double)r20);
               float n01 = (float)(c * (double)r01 + s * (double)r21);
               float n02 = (float)(c * (double)r02 + s * (double)r22);
               float n10 = r10;
               float n11 = r11;
               float n12 = r12;
               float n20 = (float)(-(s * (double)r00) + c * (double)r20);
               float n21 = (float)(-(s * (double)r01) + c * (double)r21);
               float n22 = (float)(-(s * (double)r02) + c * (double)r22);
               r00 = n00; r01 = n01; r02 = n02;
               r20 = n20; r21 = n21; r22 = n22;
            }

            // --- translation: the socketWorldInto position, verbatim (the
            // shared scratch is this-class-private; single-threaded render)
            double[] pos = this.socketWorldInto(modelKey, socketName, wx, wy, wz, yawDeg, pose, posScale, SOCKET_POS_SCRATCH);
            if (pos == null) {
               return null;
            } else {
               // column-major: out[col*4 + row]
               out16[0] = r00; out16[1] = r10; out16[2] = r20; out16[3] = 0.0F;
               out16[4] = r01; out16[5] = r11; out16[6] = r21; out16[7] = 0.0F;
               out16[8] = r02; out16[9] = r12; out16[10] = r22; out16[11] = 0.0F;
               out16[12] = (float)pos[0]; out16[13] = (float)pos[1]; out16[14] = (float)pos[2]; out16[15] = 1.0F;
               return out16;
            }
         }
      }
   }

   /** row-major 3x3 of the editor Euler order (three.js 'XYZ' = Rx.Ry.Rz,
   * applied to a point: Z first, then Y, then X) - the SAME grammar as
   * rotXyz, degrees in. {m00,m01,m02, m10,m11,m12, m20,m21,m22}. */
   private static float[] eulerZyxMatrix(float rxDeg, float ryDeg, float rzDeg) {
      double rx = Math.toRadians(rxDeg), ry = Math.toRadians(ryDeg), rz = Math.toRadians(rzDeg);
      // Rz
      double cz = Math.cos(rz), sz = Math.sin(rz);
      // Ry
      double cy = Math.cos(ry), sy = Math.sin(ry);
      // Rx
      double cx = Math.cos(rx), sx = Math.sin(rx);
      // M = Rx . Ry . Rz
      // Ry.Rz = [[cy.cz, -cy.sz, sy], [sz, cz, 0], [-sy.cz, sy.sz, cy]]
      // Rx.(Ry.Rz):
      double m00 = cy * cz;
      double m01 = -cy * sz;
      double m02 = sy;
      double m10 = sx * sy * cz + cx * sz;
      double m11 = -sx * sy * sz + cx * cz;
      double m12 = -sx * cy;
      double m20 = -cx * sy * cz + sx * sz;
      double m21 = cx * sy * sz + sx * cz;
      double m22 = cx * cy;
      return new float[]{(float)m00, (float)m01, (float)m02,
         (float)m10, (float)m11, (float)m12,
         (float)m20, (float)m21, (float)m22};
   }

   public Model model(String var1) {
      return this.models.get(var1);
   }

   /** ROUND 10 PARITY CHECK SYSTEM: every loaded model key (sorted copy), so
    * SpatialProbe --parity-dump can walk the FULL parsed set without
    * touching the private map. */
   public List<String> modelKeys() {
      ArrayList<String> var1 = new ArrayList<>(this.models.keySet());
      java.util.Collections.sort(var1);
      return var1;
   }

   /** STRATA 1.0 PHASE 4: entity rig resolution - own key first, then the
    * canon mob fallback chain (see MOB_MODEL_FALLBACK), then the shared
    * MODEL_ALIASES (valkor_boss -> valkor_iron_colossus etc.). A key that
    * still resolves to nothing is logged ONCE per session (latch) and the
    * caller renders the cached warning rig - a mob/boss is NEVER silently
    * invisible. Never returns a placeholder for a resolved mob: a missing
    * rig degrades to its parent rig. */
   private static final Set<String> MOB_MODEL_WARNED = new HashSet<>();

   public Model mobModel(String var1) {
      Model var2 = this.models.get(var1);
      if (var2 != null) {
         return var2;
      } else {
         String var3 = MOB_MODEL_FALLBACK.get(var1);
         if (var3 != null && !var3.equals(var1)) {
            var2 = this.models.get(var3);
            if (var2 != null) {
               return var2;
            }
         }

         String var4 = MODEL_ALIASES.get(var1);
         if (var4 != null && !var4.equals(var1)) {
            var2 = this.models.get(var4);
            if (var2 != null) {
               return var2;
            }
         }

         if (MOB_MODEL_WARNED.add(var1)) {
            System.err.println("[gfx] unresolved model key: " + var1 + " - falling back to warning rig");
         }

         return null;
      }
   }

   /** STRATA 1.0 GFX FALLBACK: the cached WARNING rig - placeholderV1 geometry
    * re-authored in magenta/black, parsed and material-resolved ONCE on first
    * use and registered under its own key so appendModel can render it.
    * Registered lazily (never at boot) so boot-time model counts and the
    * asset report stay unchanged. */
   public Model warningRig() {
      if (this.warningRigCache == null) {
         try {
            Model var1 = this.parse((JsonObject)new Gson().fromJson(warningRigV1(), JsonObject.class), "warning_rig");
            if (var1 != null) {
               this.resolveModelMaterials(var1);
               this.models.put(var1.key, var1);
            }

            this.warningRigCache = var1;
         } catch (Throwable var3) {
            System.err.println("[gfx] warning rig unavailable (falling back to log + skip): " + var3);
         }
      }

      return this.warningRigCache;
   }

   private Model warningRigCache;

   private static String warningRigV1() {
      return "{\"name\": \"WARNING RIG (UNRESOLVED MODEL)\",\"format\": \"designbridge.boxmodel.v1\",\"bones\": [ {\"name\": \"body\", \"parent\": null, \"pivot\": [0, 0, 0], \"cubes\": [  {\"origin\": [-6, 0, -6], \"size\": [12, 14, 12], \"color\": \"#ff00ff\"},  {\"origin\": [-4, 14, -4], \"size\": [8, 6, 8], \"color\": \"#22252a\"},  {\"origin\": [-4, 15, -4], \"size\": [2, 2, 2], \"color\": \"#ff00ff\"},  {\"origin\": [2, 15, -4], \"size\": [2, 2, 2], \"color\": \"#ff00ff\"} ] }, {\"name\": \"leg_l\", \"parent\": \"body\", \"pivot\": [-4, 0, 0], \"cubes\": [ {\"origin\": [-5, 0, -2], \"size\": [2, 8, 4], \"color\": \"#0a0a0a\"} ] }, {\"name\": \"leg_r\", \"parent\": \"body\", \"pivot\": [4, 0, 0], \"cubes\": [ {\"origin\": [3, 0, -2], \"size\": [2, 8, 4], \"color\": \"#0a0a0a\"} ] }]}";
   }

   /** the concrete key mobModel() would resolve (own key if shipped, fallback key otherwise) */
   public String mobModelKey(String var1) {
      if (this.models.containsKey(var1)) {
         return var1;
      } else {
         String var2 = MOB_MODEL_FALLBACK.get(var1);
         return var2 != null ? var2 : var1;
      }
   }

   public Map<String, Model> models() {
      return this.models;
   }

   private static double[] vec(JsonObject var0, String var1, double[] var2) {
      return !var0.has(var1) ? var2 : vecEl(var0.get(var1));
   }

   private static double[] vecEl(JsonElement var0) {
      if (var0.isJsonArray()) {
         JsonArray var2 = var0.getAsJsonArray();
         return new double[]{var2.get(0).getAsDouble(), var2.get(1).getAsDouble(), var2.get(2).getAsDouble()};
      } else {
         JsonObject var1 = var0.getAsJsonObject();
         return new double[]{var1.get("x").getAsDouble(), var1.get("y").getAsDouble(), var1.get("z").getAsDouble()};
      }
   }

   private void resolveMaterials() {
      for (Model var3 : this.models.values()) {
         this.resolveModelMaterials(var3);
      }
   }

   /** STRATA 1.0 gfx fallback: per-model material resolution, split out so the
    * lazily-parsed warning rig gets the SAME layer/AABB treatment the boot
    * models get. */
   private void resolveModelMaterials(Model var1) {
      BlockRegistry var1x = BlockRegistry.get();
      Map var4 = this.materialManifests.get(var1.key);

      for (Cuboid var6 : var1.cuboids) {
         int var7 = -1;
         if (var4 != null && var6.hexColor != null) {
            String var8 = (String)var4.get(var6.hexColor);
            if (var8 != null) {
               var7 = Atlas.textureLayerAny(var8);
            }
         }

         if (var7 >= 0) {
            var6.layerTop = var6.layerSide = var6.layerBottom = var7;
         } else {
            int var19 = var1x.id(materialBlockKey(var6.material));
            BlockRegistry.Def var9 = var19 > 0 ? var1x.def(var19) : null;
            if (var9 != null) {
               var6.layerTop = var9.layerTop;
               var6.layerSide = var9.layerSide;
               var6.layerBottom = var9.layerBottom;
            } else {
               BlockRegistry.Def var10 = var1x.def(3);
               var6.layerTop = var10.layerTop;
               var6.layerSide = var10.layerSide;
               var6.layerBottom = var10.layerBottom;
            }
         }

         var6.rFrom = (double[])var6.from.clone();
         var6.rTo = (double[])var6.to.clone();
         if (var6.rot != null) {
            double[] var20 = new double[]{Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
            double[] var21 = new double[]{Double.MIN_VALUE, Double.MIN_VALUE, Double.MIN_VALUE};

            for (int var22 = 0; var22 < 8; var22++) {
               double var11 = (var22 & 1) == 0 ? var6.from[0] : var6.to[0];
               double var13 = (var22 & 2) == 0 ? var6.from[1] : var6.to[1];
               double var15 = (var22 & 4) == 0 ? var6.from[2] : var6.to[2];
               double[] var17 = rotate(var11, var13, var15, var6);

               for (int var18 = 0; var18 < 3; var18++) {
                  var20[var18] = Math.min(var20[var18], var17[var18]);
                  var21[var18] = Math.max(var21[var18], var17[var18]);
               }
            }

            var6.rFrom = var20;
            var6.rTo = var21;
         }
      }
   }

   private static double[] rotate(double var0, double var2, double var4, Cuboid var6) {
      double[] var7 = var6.pivot != null
         ? var6.pivot
         : new double[]{(var6.from[0] + var6.to[0]) / 2.0, (var6.from[1] + var6.to[1]) / 2.0, (var6.from[2] + var6.to[2]) / 2.0};
      double var8 = var0 - var7[0];
      double var10 = var2 - var7[1];
      double var12 = var4 - var7[2];
      double var14 = Math.PI / 180.0;
      // ROUND 9: editor-matching Euler order (three.js 'XYZ' = Rx.Ry.Rz ->
      // apply Z, then Y, then X to the point); see rotXyz.
      if (var6.rot[2] != 0.0) {
         double var27 = var6.rot[2] * var14;
         double var29 = Math.sin(var27);
         double var31 = Math.cos(var27);
         double var33 = var8 * var31 - var10 * var29;
         double var35 = var8 * var29 + var10 * var31;
         var8 = var33;
         var10 = var35;
      }

      if (var6.rot[1] != 0.0) {
         double var26 = var6.rot[1] * var14;
         double var28 = Math.sin(var26);
         double var30 = Math.cos(var26);
         double var32 = var8 * var30 + var12 * var28;
         double var34 = -var8 * var28 + var12 * var30;
         var8 = var32;
         var12 = var34;
      }

      if (var6.rot[0] != 0.0) {
         double var16 = var6.rot[0] * var14;
         double var18 = Math.sin(var16);
         double var20 = Math.cos(var16);
         double var22 = var10 * var20 - var12 * var18;
         double var24 = var10 * var18 + var12 * var20;
         var10 = var22;
         var12 = var24;
      }

      return new double[]{var8 + var7[0], var10 + var7[1], var12 + var7[2]};
   }

   public int appendModel(FloatBuffer var1, String var2, float var3, float var4, float var5, float var6, float var7, float var8) {
      return this.appendModel(var1, var2, var3, var4, var5, var6, var7, var8, 0.0F, null, 1.0F);
   }

   public int appendModel(
      FloatBuffer var1,
      String var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      Map<String, float[]> var10,
      float var11
   ) {
      return this.appendModel(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, var11, null);
   }

   public int appendModel(
      FloatBuffer var1,
      String var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      Map<String, float[]> var10,
      float var11,
      Map<String, Float> var12
   ) {
      // ROUND 4 FIX 1: render resolution goes through modelForRender (exact
      // key first, then MODEL_ALIASES fallback) so aliased machine blocks
      // render instead of silently returning 0 verts.
      Model var13 = this.modelForRender(var2);
      if (var13 == null) {
         return 0;
      } else {
         boolean var14 = var10 != null && !var10.isEmpty() && !var13.bones.isEmpty();
         int var15 = 0;

         for (int var16 = 0; var16 < var13.cuboids.size(); var16++) {
            Cuboid var17 = var13.cuboids.get(var16);
            ensureBounds(var17);
            boolean var18 = var17.rot != null || var17.bone != null && var14;

            for (int var19 = 0; var19 < 6; var19++) {
               if (var18 || !this.faceCulled(var13, var16, var19)) {
                  var15 += this.appendFace(var1, var13, var17, var19, var3, var4, var5, var6, var7, var8, var9, var14 ? var10 : null, var11, var12, null);
               }
            }
         }

         return var15;
      }
   }

   /** W2 (SEAM-2 lease): the matrix-orientation variant of appendModel for
    * held geometry - m16 is a boneMatrixInto local->world matrix (column-
    * major). Identical resolution/loop structure to appendModel; appendFace
    * takes m16 instead of yaw+translate. ADDITIVE: appendModel and its
    * existing overloads are unchanged (they pass m16 = null). */
   public int appendModelMatrix(
      FloatBuffer buf, String key, float light, float sky, float blk,
      float[] m16, Map<String, float[]> pose
   ) {
      Model model = this.modelForRender(key);
      if (model == null) {
         return 0;
      } else {
         boolean poseLive = pose != null && !pose.isEmpty() && !model.bones.isEmpty();
         int written = 0;

         for (int ci = 0; ci < model.cuboids.size(); ci++) {
            Cuboid cub = model.cuboids.get(ci);
            ensureBounds(cub);
            boolean needsPerFace = cub.rot != null || cub.bone != null && poseLive;

            for (int face = 0; face < 6; face++) {
               if (needsPerFace || !this.faceCulled(model, ci, face)) {
                  written += this.appendFace(buf, model, cub, face, 0.0F, 0.0F, 0.0F, light, sky, blk, 0.0F, poseLive ? pose : null, 1.0F, null, m16);
               }
            }
         }

         return written;
      }
   }

   public void applyInstanceScale(String var1, float var2) {
      Model var3 = this.models.get(var1);
      if (var3 != null && !(var2 <= 0.0F) && var2 != 1.0F) {
         if (this.scaledKeys.add(var1)) {
            double[] var4 = new double[]{0.5, 0.0, 0.5};

            for (Cuboid var6 : var3.cuboids) {
               ensureBounds(var6);

               for (int var7 = 0; var7 < 3; var7++) {
                  var6.from[var7] = var4[var7] + (var6.from[var7] - var4[var7]) * (double)var2;
                  var6.to[var7] = var4[var7] + (var6.to[var7] - var4[var7]) * (double)var2;
                  var6.rFrom[var7] = var4[var7] + (var6.rFrom[var7] - var4[var7]) * (double)var2;
                  var6.rTo[var7] = var4[var7] + (var6.rTo[var7] - var4[var7]) * (double)var2;
               }

               if (var6.pivot != null) {
                  for (int var10 = 0; var10 < 3; var10++) {
                     var6.pivot[var10] = var4[var10] + (var6.pivot[var10] - var4[var10]) * (double)var2;
                  }
               }
            }

            for (Bone var9 : var3.bones.values()) {
               for (int var11 = 0; var11 < 3; var11++) {
                  var9.pivot[var11] = var4[var11] + (var9.pivot[var11] - var4[var11]) * (double)var2;
               }
            }
         }
      }
   }

   private boolean faceCulled(Model var1, int var2, int var3) {
      Cuboid var4 = var1.cuboids.get(var2);
      ensureBounds(var4);
      if (var4.rot != null) {
         return false;
      } else {
         int var5 = var3 / 2;
         boolean var6 = var3 % 2 == 0;
         double var7 = var6 ? var4.rTo[var5] : var4.rFrom[var5];
         int var9 = (var5 + 1) % 3;
         int var10 = (var5 + 2) % 3;

         for (int var11 = 0; var11 < var1.cuboids.size(); var11++) {
            if (var11 != var2) {
               Cuboid var12 = var1.cuboids.get(var11);
               ensureBounds(var12);
               if (var12.rot == null) {
                  boolean var13 = var6 ? Math.abs(var12.rFrom[var5] - var7) < 1.0E-6 : Math.abs(var12.rTo[var5] - var7) < 1.0E-6;
                  if (var13
                     && var12.rTo[var9] > var4.rFrom[var9] + 1.0E-6
                     && var12.rFrom[var9] < var4.rTo[var9] - 1.0E-6
                     && var12.rTo[var10] > var4.rFrom[var10] + 1.0E-6
                     && var12.rFrom[var10] < var4.rTo[var10] - 1.0E-6) {
                     return true;
                  }
               }
            }
         }

         return false;
      }
   }

   private static void ensureBounds(Cuboid var0) {
      if (var0.rFrom == null || var0.rTo == null) {
         var0.rFrom = (double[])var0.from.clone();
         var0.rTo = (double[])var0.to.clone();
      }
   }

   /** ROUND 9 (SpatialProbe): public bounds accessor so the spatial
    * diagnostics facility can report exact parsed extents without touching
    * private state. Rotation AABBs are computed on first use, exactly as
    * the mesher does. */
   public static void ensureBoundsPublic(Cuboid var0) {
      ensureBounds(var0);
   }

   private int appendFace(
      FloatBuffer var1,
      Model var2,
      Cuboid var3,
      int var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      float var10,
      float var11,
      Map<String, float[]> var12,
      float var13,
      Map<String, Float> var14,
      float[] m16
   ) {
      // W2: m16 != null = matrix mode (boneMatrixInto local->world, column-
      // major). The yaw rotate (var11) and the (var5,var6,var7) translate are
      // REPLACED by the matrix - never composed with it.
      boolean hasM = m16 != null;
      int[] var15 = FACE_N[var4];
      int var16 = var4 == 2 ? var3.layerTop : (var4 == 3 ? var3.layerBottom : var3.layerSide);
      if (var16 < 0) {
         var16 = var3.layerSide;
      }

      if (this.flatColors) {
         int var16f = Atlas.solidFlatLayer(var3.material);
         if (var16f >= 0) {
            var16 = var16f;
         }
      }

      double[][] var17 = this.faceCorners(var3, var4);
      double[] var18 = var3.rot != null ? this.rotateNormal(var15, var3) : new double[]{(double)var15[0], (double)var15[1], (double)var15[2]};
      if (var12 != null && var3.bone != null) {
         var18 = this.boneNormal(var2, var3, var18, var12);
      }

      if (hasM) {
         // column-major: m[row][col] = m16[col*4+row]
         double nx = (double)m16[0] * var18[0] + (double)m16[4] * var18[1] + (double)m16[8] * var18[2];
         double ny = (double)m16[1] * var18[0] + (double)m16[5] * var18[1] + (double)m16[9] * var18[2];
         double nz = (double)m16[2] * var18[0] + (double)m16[6] * var18[1] + (double)m16[10] * var18[2];
         var18 = new double[]{nx, ny, nz};
      } else if (var11 != 0.0F) {
         var18 = rotY(var18[0], var18[1], var18[2], (double)var11);
      }

      float var19 = var3.emissive
         ? Math.min(6.0F, Math.max(0.15F, var14 != null && var3.bone != null && var14.containsKey(var3.bone) ? (Float)var14.get(var3.bone) : var13))
         : 0.0F;
      float var20 = var3.rot == null && var3.bone == null ? Math.max(0.25F, 1.0F - var3.wear * 0.55F) : Math.max(0.3F, 1.0F - var3.wear * 0.45F);
      float var21 = var8 > 0.0F ? var8 : var20;
      double[] var22 = var2.entityAnchored ? new double[]{0.0, 0.0} : new double[]{0.5, 0.5};
      double[][] var23 = new double[4][];

      for (int var24 = 0; var24 < 4; var24++) {
         double[] var25 = var17[var24];
         double[] var26 = var3.rot != null ? rotate(var25[0], var25[1], var25[2], var3) : var25;
         if (var12 != null && var3.bone != null) {
            var26 = this.boneTransform(var2, var3, var26, var12);
         }

         if (hasM) {
            // R39-D (L5 anchor FIX): the yaw path compensates the parse-time
            // +0.5 m x/z centre shift via rotYAroundPivot's {0.5,0.5} pivot
            // for non-entity models; the matrix path never did, so a weapon
            // drawn through appendModelMatrix floated ~0.5 m off the hand
            // socket. Subtract the same shift before the transform.
            double r39Ax = var2.entityAnchored ? 0.0 : 0.5;
            double r39Wx = var26[0] - r39Ax;
            double r39Wz = var26[2] - r39Ax;
            double wxx = (double)m16[0] * r39Wx + (double)m16[4] * var26[1] + (double)m16[8] * r39Wz + (double)m16[12];
            double wyy = (double)m16[1] * r39Wx + (double)m16[5] * var26[1] + (double)m16[9] * r39Wz + (double)m16[13];
            double wzz = (double)m16[2] * r39Wx + (double)m16[6] * var26[1] + (double)m16[10] * r39Wz + (double)m16[14];
            var26 = new double[]{wxx, wyy, wzz};
         } else {
            if (var11 != 0.0F) {
               var26 = rotYAroundPivot(var26[0], var26[1], var26[2], (double)var11, var22);
            }
         }

         var23[var24] = var26;
      }

      // ROUND 8 FIX (COMMIT 1): the machine/kit/mob mesher had the same
      // full-tile 0..1 UV assignment as the held-weapon path (ROUND7B audit:
      // every cuboid face received one complete texture tile regardless of
      // its size). UVs are now the shared dominant-axis planar projection
      // (planarFaceUVs above), computed from STATIC model-space corners -
      // cuboid's own rotation applied, but NOT the bone pose (var12) and NOT
      // the kit yaw (var11) - so animated rigs keep stable UVs and this path
      // can never diverge from HandRenderer.
      double[][] varUVc = new double[4][];

      for (int varUVi = 0; varUVi < 4; varUVi++) {
         double[] varUVs = var17[varUVi];
         varUVc[varUVi] = var3.rot != null ? rotate(varUVs[0], varUVs[1], varUVs[2], var3) : varUVs;
      }

      double[] varUVn = var3.rot != null ? this.rotateNormal(var15, var3) : new double[]{(double)var15[0], (double)var15[1], (double)var15[2]};
      float[] var31 = new float[4];
      float[] var32 = new float[4];
      planarFaceUVs(varUVc, varUVn, 16, var31, var32);
      int[] var33 = new int[]{0, 1, 2, 0, 2, 3};

      for (int var30 : var33) {
         var1.put((float)((double)(hasM ? 0.0F : var5) + var23[var30][0])).put((float)((double)(hasM ? 0.0F : var6) + var23[var30][1])).put((float)((double)(hasM ? 0.0F : var7) + var23[var30][2]));
         var1.put(var31[var30]).put(var32[var30]).put((float)var16);
         var1.put((float)var18[0]).put((float)var18[1]).put((float)var18[2]);
         var1.put(var9).put(var10).put(var21).put(var19);
      }

      return 6;
   }

   private double[] boneTransform(Model var1, Cuboid var2, double[] var3, Map<String, float[]> var4) {
      return this.boneTransformPoint(var1, var2.bone, var3, var4);
   }

   /** ROUND 9 (Fixture E / E2E): public read-only hook to the runtime bone
    * FK chain so the conformance tests can compare the runtime composition
    * against the editor's scene-graph math on exact coordinates. No
    * behaviour change - it calls the same private implementation the
    * mesher uses. */
   public double[] debugBoneChainPoint(Model var1, String var2, double[] var3, Map<String, float[]> var4) {
      return this.boneTransformPoint(var1, var2, var3, var4);
   }

   private double[] boneTransformPoint(Model var1, String var2, double[] var3, Map<String, float[]> var4) {
      ArrayList<String> var5 = new ArrayList();
      String var6 = var2;

      while (var6 != null && var1.bones.containsKey(var6)) {
         var5.add(var6);
         var6 = var1.bones.get(var6).parent;
         if (var5.size() > 8) {
            break;
         }
      }

      for (String var8 : var5) {
         float[] var9 = (float[])var4.get(var8);
         if (var9 != null) {
            double[] var10 = var1.bones.get(var8).pivot;
            var3 = rotXyz(var3[0], var3[1], var3[2], var10, (double)var9[0], (double)var9[1], (double)var9[2]);
            if (var9.length >= 6) {
               var3 = new double[]{var3[0] + (double)var9[3], var3[1] + (double)var9[4], var3[2] + (double)var9[5]};
            }
         }
      }

      return var3;
   }

   private double[] boneNormal(Model var1, Cuboid var2, double[] var3, Map<String, float[]> var4) {
      String var5 = var2.bone;
      ArrayList<String> var6 = new ArrayList();

      while (var5 != null && var1.bones.containsKey(var5)) {
         var6.add(var5);
         var5 = var1.bones.get(var5).parent;
         if (var6.size() > 8) {
            break;
         }
      }

      for (String var8 : var6) {
         float[] var9 = (float[])var4.get(var8);
         if (var9 != null) {
            var3 = rotXyz(var3[0], var3[1], var3[2], new double[]{0.0, 0.0, 0.0}, (double)var9[0], (double)var9[1], (double)var9[2]);
         }
      }

      return var3;
   }

   private static double[] rotYAroundPivot(double var0, double var2, double var4, double var6, double[] var8) {
      double var9 = var0 - var8[0];
      double var11 = var4 - var8[1];
      double var13 = var6 * Math.PI / 180.0;
      double var15 = Math.sin(var13);
      double var17 = Math.cos(var13);
      return new double[]{var8[0] + var9 * var17 + var11 * var15, var2, var8[1] - var9 * var15 + var11 * var17};
   }

   private static double[] rotY(double var0, double var2, double var4, double var6) {
      double var8 = var6 * Math.PI / 180.0;
      double var10 = Math.sin(var8);
      double var12 = Math.cos(var8);
      return new double[]{var0 * var12 + var4 * var10, var2, -var0 * var10 + var4 * var12};
   }

   /** ROUND 9: rotation application order aligned with the editor. The
    * DesignBridge Studio stage animates bones with three.js Euler order
    * 'XYZ', whose matrix is Rx.Ry.Rz (verified against three.js
    * makeRotationFromEuler): applied to a point sequentially that means
    * rotate about Z FIRST, then Y, then X. The old code applied X, then Y,
    * then Z - the opposite convention - which only agrees with the editor
    * when at most one axis of a key is non-zero (102 shipped keys across 16
    * rigs have 2+ non-zero axes: bosses, feral automaton, floodlight pylon,
    * char_lineman...). Units stay degrees. */
   private static double[] rotXyz(double var0, double var2, double var4, double[] var6, double var7, double var9, double var11) {
      double var13 = var0 - var6[0];
      double var15 = var2 - var6[1];
      double var17 = var4 - var6[2];
      if (var11 != 0.0) {
         double var30 = var11 * Math.PI / 180.0;
         double var32 = Math.sin(var30);
         double var34 = Math.cos(var30);
         double var36 = var13 * var34 - var15 * var32;
         double var38 = var13 * var32 + var15 * var34;
         var13 = var36;
         var15 = var38;
      }

      if (var9 != 0.0) {
         double var29 = var9 * Math.PI / 180.0;
         double var31 = Math.sin(var29);
         double var33 = Math.cos(var29);
         double var35 = var13 * var33 + var17 * var31;
         double var37 = -var13 * var31 + var17 * var33;
         var13 = var35;
         var17 = var37;
      }

      if (var7 != 0.0) {
         double var19 = var7 * Math.PI / 180.0;
         double var21 = Math.sin(var19);
         double var23 = Math.cos(var19);
         double var25 = var15 * var23 - var17 * var21;
         double var27 = var15 * var21 + var17 * var23;
         var15 = var25;
         var17 = var27;
      }

      return new double[]{var13 + var6[0], var15 + var6[1], var17 + var6[2]};
   }

   private double[] rotateNormal(int[] var1, Cuboid var2) {
      double var3 = (double)var1[0];
      double var5 = (double)var1[1];
      double var7 = (double)var1[2];
      double var9 = Math.PI / 180.0;
      // ROUND 9: editor-matching Euler order (three.js 'XYZ' = Rx.Ry.Rz ->
      // apply Z, then Y, then X to the direction); see rotXyz.
      if (var2.rot[2] != 0.0) {
         double var22 = var2.rot[2] * var9;
         double var24 = Math.sin(var22);
         double var26 = Math.cos(var22);
         double var28 = var3 * var26 - var5 * var24;
         double var30 = var3 * var24 + var5 * var26;
         var3 = var28;
         var5 = var30;
      }

      if (var2.rot[1] != 0.0) {
         double var21 = var2.rot[1] * var9;
         double var23 = Math.sin(var21);
         double var25 = Math.cos(var21);
         double var27 = var3 * var25 + var7 * var23;
         double var29 = -var3 * var23 + var7 * var25;
         var3 = var27;
         var7 = var29;
      }

      if (var2.rot[0] != 0.0) {
         double var11 = var2.rot[0] * var9;
         double var13 = Math.sin(var11);
         double var15 = Math.cos(var11);
         double var17 = var5 * var15 - var7 * var13;
         double var19 = var5 * var13 + var7 * var15;
         var5 = var17;
         var7 = var19;
      }

      return new double[]{var3, var5, var7};
   }

   private double[][] faceCorners(Cuboid var1, int var2) {
      double var3 = var1.from[0];
      double var5 = var1.to[0];
      double var7 = var1.from[1];
      double var9 = var1.to[1];
      double var11 = var1.from[2];
      double var13 = var1.to[2];

      return switch (var2) {
         case 0 -> new double[][]{{var5, var7, var13}, {var5, var7, var11}, {var5, var9, var11}, {var5, var9, var13}};
         case 1 -> new double[][]{{var3, var7, var11}, {var3, var7, var13}, {var3, var9, var13}, {var3, var9, var11}};
         case 2 -> new double[][]{{var3, var9, var13}, {var5, var9, var13}, {var5, var9, var11}, {var3, var9, var11}};
         case 3 -> new double[][]{{var3, var7, var11}, {var5, var7, var11}, {var5, var7, var13}, {var3, var7, var13}};
         case 4 -> new double[][]{{var3, var7, var13}, {var5, var7, var13}, {var5, var9, var13}, {var3, var9, var13}};
         default -> new double[][]{{var5, var7, var11}, {var3, var7, var11}, {var3, var9, var11}, {var5, var9, var11}};
      };
   }

   public static final class Bone {
      public final String name;
      public double[] pivot = new double[]{0.5, 0.5, 0.5};
      public String parent;

      Bone(String var1) {
         this.name = var1;
      }
   }

   public static final class Clip {
      public final String name;
      public final boolean loop;
      public final float duration;
      public final Map<String, Track> tracks = new LinkedHashMap<>();
      /** R15 (S5): the parsed + validated event schedule (sorted by t) */
      public final List<ClipEvent> events = new ArrayList<>();
      public final List<ShakeExtra> shakes = new ArrayList<>();
      public final List<SpinExtra> spins = new ArrayList<>();
      /** stepped playback rate (frames per second the author intended), 0 = continuous */
      public float fps;

      Clip(String var1, boolean var2, float var3) {
         this.name = var1;
         this.loop = var2;
         this.duration = var3;
      }

      public boolean hasEvents() {
         return !this.events.isEmpty();
      }

      public int keyCount() {
         int var1 = 0;

         for (Track var3 : this.tracks.values()) {
            var1 += var3.ts.length;
         }

         return var1;
      }
   }

   public static final class Cuboid {
      public double[] from = new double[]{0.0, 0.0, 0.0};
      public double[] to = new double[]{1.0, 1.0, 1.0};
      public double[] rot = null;
      public double[] pivot = null;
      public String material;
      public String hexColor;
      public String bone;
      public float wear;
      public boolean emissive;
      public String emissiveChannel;
      public int layerTop = -1;
      public int layerSide = -1;
      public int layerBottom = -1;
      public double[] rFrom;
      public double[] rTo;
   }

   public static final class Model {
      public String key;
      public String name;
      public final List<Cuboid> cuboids = new ArrayList<>();
      public final Map<String, Bone> bones = new HashMap<>();
      public final List<Bone> boneOrder = new ArrayList<>();
      public final Map<String, double[]> sockets = new HashMap<>();
      public final Map<String, String> socketBones = new HashMap<>();
      public final Map<String, Clip> clips = new LinkedHashMap<>();
      /** R15 (S5): the studio fx bank this model declares (name -> recipe) */
      public final Map<String, Map<String, Object>> fx = new LinkedHashMap<>();
      public boolean entityAnchored;
      public int faces;
   }

   public static final class Track {
      public final String bone;
      public final float[] ts;
      public final float[][] rot;
      public final float[][] pos;
      // R15 (S5): the studio grammar key fields the runtime now implements
      public final String[] ease;      // per-KEY ease name: applies to the segment AFTER this key
      public final float[][] scale;    // per-key scale xyz (may be null rows)
      public final String[] color;     // per-key color hex or null
      public final Boolean[] visible;  // per-key visibility or null

      Track(String var1, float[] var2, float[][] var3, float[][] var4) {
         this(var1, var2, var3, var4, null, null, null, null);
      }

      Track(String var1, float[] var2, float[][] var3, float[][] var4, String[] var5, float[][] var6, String[] var7, Boolean[] var8) {
         this.bone = var1;
         this.ts = var2;
         this.rot = var3;
         this.pos = var4;
         this.ease = var5;
         this.scale = var6;
         this.color = var7;
         this.visible = var8;
      }
   }

   /** R15 (S5): one animation event, parsed and validated. The nine canon
    * types are the studio grammar: hit, window, telegraph, fx, sfx,
    * camera, footstep, projectile, message. */
   public static final class ClipEvent {
      public final double t;
      public final String type;
      public final String name;
      public final String bone;
      public final String socket;
      public final Map<String, Object> params = new LinkedHashMap<>();

      ClipEvent(double var1, String var3, String var4, String var5, String var6) {
         this.t = var1;
         this.type = var3;
         this.name = var4;
         this.bone = var5;
         this.socket = var6;
      }

      public double paramD(String var1, double var2) {
         Object var4 = this.params.get(var1);
         return var4 instanceof Number var5 ? var5.doubleValue() : var2;
      }

      public String paramS(String var1, String var2) {
         Object var4 = this.params.get(var1);
         return var4 == null ? var2 : String.valueOf(var4);
      }
   }

   /** R15 (S5): the studio's runtime-only shake/spin extras. */
   public static final class ShakeExtra {
      public final String bone;
      public final float amp;
      public final float freq;

      ShakeExtra(String var1, float var2, float var3) {
         this.bone = var1;
         this.amp = var2;
         this.freq = var3;
      }
   }

   public static final class SpinExtra {
      public final String bone;
      public final String axis;
      public final float rate;

      SpinExtra(String var1, String var2, float var3) {
         this.bone = var1;
         this.axis = var2;
         this.rate = var3;
      }
   }

   /** R15 (S5): the per-key visual state (scale/color/visibility) the
    * runtime interpolates in step with the pose. */
   public static final class Visual {
      public float scaleX = 1.0F;
      public float scaleY = 1.0F;
      public float scaleZ = 1.0F;
      public String color;
      public Boolean visible = Boolean.TRUE;
   }
}
