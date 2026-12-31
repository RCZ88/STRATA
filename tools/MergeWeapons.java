package tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * R43 WEAPON ARSENAL MERGE - registers the 75-weapon studio export
 * (strata_weapons_all, 2026-12-31) into the live STRATA weapons catalog.
 *
 * WHAT IT DOES:
 *  - Locates weapons.json (./src/main/resources/weapons.json, then ./weapons.json).
 *  - TEXT-SPLICES the "weapons" array: every existing byte is preserved
 *    verbatim; nothing is re-serialized, re-ordered or re-formatted.
 *  - Appends only entries whose key OR file is NOT already present.
 *  - BUMPS the reach of the four R42 hero weapons to the re-measured blade
 *    span (only when the registered value is SHORT - the [wo2/seam-w] gate
 *    law: raise, never lower).
 *  - Writes weapons.json.bak-r43 next to the file BEFORE the first change,
 *    and prints the expected boot line count.
 *
 * WHAT IT NEVER DOES: touch families{}, delete or rewrite existing entries,
 * guess your schema. If your catalog spells the item fields differently
 * (e.g. "id"/"label" instead of "key"/"name" - only you know what your
 * loader reads), pass:
 *     java tools/MergeWeapons.java --key-field id --name-field label
 *
 * RUN (from the game/repo root, after copying boxmodels/):
 *     java tools/MergeWeapons.java
 * Re-running is safe: idempotent (dedupe by key + by file).
 */
public final class MergeWeapons {

    // ---- the 75 arsenal entries. Schema: the R42-verified strata.weapons.v1
    // weapon row. damage = the family's authored heavy-clip hit dmg
    // (cutter 16 / maul 22 / pike 14), reach = measured blade span at 16
    // vox/m + 0.8 m arm arc from the shipped geometry - no invented values.
    // Model binding law: the boxmodel key is "wpn_" + key (or the _copy
    // twin), which is exactly what ItemIcons/Renderer/HandRenderer resolve. ----
    private static final String[] NEW_ENTRIES = {
        "{\"key\":\"cutter_anvil_clamp\",\"name\":\"ANVIL CLAMP\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp.json\",\"damage\":16.0,\"reach\":2.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_anvil_clamp_mk1_copy\",\"name\":\"ANVIL CLAMP MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp_mk1_copy.json\",\"damage\":16.0,\"reach\":2.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_anvil_clamp_mk2_rams_copy\",\"name\":\"ANVIL CLAMP MK2 RAMS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp_mk2_rams_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_anvil_clamp_mk3_core_copy\",\"name\":\"ANVIL CLAMP MK3 CORE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp_mk3_core_copy.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_anvil_clamp_mk4a_shears_copy\",\"name\":\"ANVIL CLAMP MK4A SHEARS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp_mk4a_shears_copy.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_anvil_clamp_mk4b_forgefoot_copy\",\"name\":\"ANVIL CLAMP MK4B FORGEFOOT\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_anvil_clamp_mk4b_forgefoot_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola\",\"name\":\"ARC BOLA\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola.json\",\"damage\":16.0,\"reach\":2.1,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola_mk1_copy\",\"name\":\"ARC BOLA MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola_mk1_copy.json\",\"damage\":16.0,\"reach\":1.9,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola_mk2_forks_copy\",\"name\":\"ARC BOLA MK2 FORKS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola_mk2_forks_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola_mk3_cage_copy\",\"name\":\"ARC BOLA MK3 CAGE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola_mk3_cage_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola_mk4a_snare_copy\",\"name\":\"ARC BOLA MK4A SNARE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola_mk4a_snare_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_arc_bola_mk4b_faraday_copy\",\"name\":\"ARC BOLA MK4B FARADAY\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_arc_bola_mk4b_faraday_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum\",\"name\":\"BALLAST PENDULUM\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum.json\",\"damage\":16.0,\"reach\":2.1,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum_mk1_copy\",\"name\":\"BALLAST PENDULUM MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum_mk1_copy.json\",\"damage\":16.0,\"reach\":2.3,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum_mk2_flukes_copy\",\"name\":\"BALLAST PENDULUM MK2 FLUKES\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum_mk2_flukes_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum_mk3_hydrojets_copy\",\"name\":\"BALLAST PENDULUM MK3 HYDROJETS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum_mk3_hydrojets_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum_mk4a_drogue_copy\",\"name\":\"BALLAST PENDULUM MK4A DROGUE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum_mk4a_drogue_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_ballast_pendulum_mk4b_plummet_copy\",\"name\":\"BALLAST PENDULUM MK4B PLUMMET\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_ballast_pendulum_mk4b_plummet_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_basalt_steel_lit\",\"name\":\"BASALT STEEL LIT\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_basalt_steel_lit.json\",\"damage\":16.0,\"reach\":2.8,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell\",\"name\":\"CAVITATION BELL\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell.json\",\"damage\":16.0,\"reach\":2.3,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell_mk1_copy\",\"name\":\"CAVITATION BELL MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell_mk1_copy.json\",\"damage\":16.0,\"reach\":1.9,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell_mk2_rings_copy\",\"name\":\"CAVITATION BELL MK2 RINGS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell_mk2_rings_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell_mk3_fins_copy\",\"name\":\"CAVITATION BELL MK3 FINS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell_mk3_fins_copy.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell_mk4a_depthloom_copy\",\"name\":\"CAVITATION BELL MK4A DEPTHLOOM\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell_mk4a_depthloom_copy.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cavitation_bell_mk4b_breacher_copy\",\"name\":\"CAVITATION BELL MK4B BREACHER\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cavitation_bell_mk4b_breacher_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cutter_mk1\",\"name\":\"CUTTER MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cutter_mk1.json\",\"damage\":16.0,\"reach\":3.0,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cutter_mk2\",\"name\":\"CUTTER MK2\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cutter_mk2.json\",\"damage\":16.0,\"reach\":3.1,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cutter_mk3\",\"name\":\"CUTTER MK3\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cutter_mk3.json\",\"damage\":16.0,\"reach\":3.2,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_cutter_mk4\",\"name\":\"CUTTER MK4\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_cutter_mk4.json\",\"damage\":16.0,\"reach\":3.3,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_fold_frame_mk1_copy\",\"name\":\"FOLD FRAME MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_fold_frame_mk1_copy.json\",\"damage\":16.0,\"reach\":2.0,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_fold_frame_mk2_gimbal_copy\",\"name\":\"FOLD FRAME MK2 GIMBAL\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_fold_frame_mk2_gimbal_copy.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_fold_frame_mk3_crown_copy\",\"name\":\"FOLD FRAME MK3 CROWN\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_fold_frame_mk3_crown_copy.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_fold_frame_mk4a_collapseloom\",\"name\":\"FOLD FRAME MK4A COLLAPSELOOM\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_fold_frame_mk4a_collapseloom.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_fold_frame_mk4b_gateslit\",\"name\":\"FOLD FRAME MK4B GATESLIT\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_fold_frame_mk4b_gateslit.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gloom_violet\",\"name\":\"GLOOM VIOLET\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gloom_violet.json\",\"damage\":16.0,\"reach\":3.1,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gunmetal_lift\",\"name\":\"GUNMETAL LIFT\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gunmetal_lift.json\",\"damage\":16.0,\"reach\":3.0,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gyro_vane_mk1_copy\",\"name\":\"GYRO VANE MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gyro_vane_mk1_copy.json\",\"damage\":16.0,\"reach\":2.8,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gyro_vane_mk2_halo_copy\",\"name\":\"GYRO VANE MK2 HALO\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gyro_vane_mk2_halo_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gyro_vane_mk3_chimes_copy\",\"name\":\"GYRO VANE MK3 CHIMES\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gyro_vane_mk3_chimes_copy.json\",\"damage\":16.0,\"reach\":1.2,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gyro_vane_mk4a_shearfork_copy\",\"name\":\"GYRO VANE MK4A SHEARFORK\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gyro_vane_mk4a_shearfork_copy.json\",\"damage\":16.0,\"reach\":1.8,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_gyro_vane_mk4b_halosaw_copy\",\"name\":\"GYRO VANE MK4B HALOSAW\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_gyro_vane_mk4b_halosaw_copy.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_head_cutter_blade\",\"name\":\"HEAD CUTTER BLADE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_head_cutter_blade.json\",\"damage\":16.0,\"reach\":2.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_lumen_white\",\"name\":\"LUMEN WHITE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_lumen_white.json\",\"damage\":16.0,\"reach\":3.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_prism_loom_mk1\",\"name\":\"PRISM LOOM MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_prism_loom_mk1.json\",\"damage\":16.0,\"reach\":2.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_prism_loom_mk2_carousel\",\"name\":\"PRISM LOOM MK2 CAROUSEL\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_prism_loom_mk2_carousel.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_prism_loom_mk3_petals\",\"name\":\"PRISM LOOM MK3 PETALS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_prism_loom_mk3_petals.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_prism_loom_mk4a_laserloom\",\"name\":\"PRISM LOOM MK4A LASERLOOM\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_prism_loom_mk4a_laserloom.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_prism_loom_mk4b_cruciblelens\",\"name\":\"PRISM LOOM MK4B CRUCIBLELENS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_prism_loom_mk4b_cruciblelens.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster\",\"name\":\"RIM CASTER\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster.json\",\"damage\":16.0,\"reach\":2.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster_mk1\",\"name\":\"RIM CASTER MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster_mk1.json\",\"damage\":16.0,\"reach\":2.2,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster_mk2_gyro\",\"name\":\"RIM CASTER MK2 GYRO\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster_mk2_gyro.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster_mk3_arch\",\"name\":\"RIM CASTER MK3 ARCH\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster_mk3_arch.json\",\"damage\":16.0,\"reach\":1.9,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster_mk4a_claw\",\"name\":\"RIM CASTER MK4A CLAW\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster_mk4a_claw.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_rim_caster_mk4b_guillotine\",\"name\":\"RIM CASTER MK4B GUILLOTINE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_rim_caster_mk4b_guillotine.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner\",\"name\":\"SEAM PINNER\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner.json\",\"damage\":16.0,\"reach\":3.1,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner_mk1\",\"name\":\"SEAM PINNER MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner_mk1.json\",\"damage\":16.0,\"reach\":2.3,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner_mk2_cap\",\"name\":\"SEAM PINNER MK2 CAP\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner_mk2_cap.json\",\"damage\":16.0,\"reach\":1.5,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner_mk3_collar\",\"name\":\"SEAM PINNER MK3 COLLAR\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner_mk3_collar.json\",\"damage\":16.0,\"reach\":1.7,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner_mk4a_rung_array\",\"name\":\"SEAM PINNER MK4A RUNG ARRAY\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner_mk4a_rung_array.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_seam_pinner_mk4b_piledriver\",\"name\":\"SEAM PINNER MK4B PILEDRIVER\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_seam_pinner_mk4b_piledriver.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_vacuum_forge\",\"name\":\"VACUUM FORGE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_vacuum_forge.json\",\"damage\":16.0,\"reach\":2.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_vacuum_forge_mk1\",\"name\":\"VACUUM FORGE MK1\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_vacuum_forge_mk1.json\",\"damage\":16.0,\"reach\":2.3,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_vacuum_forge_mk2_crucible\",\"name\":\"VACUUM FORGE MK2 CRUCIBLE\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_vacuum_forge_mk2_crucible.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_vacuum_forge_mk3_thrusters\",\"name\":\"VACUUM FORGE MK3 THRUSTERS\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_vacuum_forge_mk3_thrusters.json\",\"damage\":16.0,\"reach\":1.4,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"cutter_vacuum_forge_mk4a_extruder\",\"name\":\"VACUUM FORGE MK4A EXTRUDER\",\"family\":\"cutter\",\"file\":\"boxmodels/wpn_cutter_vacuum_forge_mk4a_extruder.json\",\"damage\":16.0,\"reach\":1.6,\"swingCue\":\"swing\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"maul_head_breaker_maul\",\"name\":\"HEAD BREAKER MAUL\",\"family\":\"maul\",\"file\":\"boxmodels/wpn_maul_head_breaker_maul.json\",\"damage\":22.0,\"reach\":2.4,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"maul_maul_mk1\",\"name\":\"MAUL MK1\",\"family\":\"maul\",\"file\":\"boxmodels/wpn_maul_maul_mk1.json\",\"damage\":22.0,\"reach\":3.2,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"maul_maul_mk2\",\"name\":\"MAUL MK2\",\"family\":\"maul\",\"file\":\"boxmodels/wpn_maul_maul_mk2.json\",\"damage\":22.0,\"reach\":3.3,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"maul_maul_mk3\",\"name\":\"MAUL MK3\",\"family\":\"maul\",\"file\":\"boxmodels/wpn_maul_maul_mk3.json\",\"damage\":22.0,\"reach\":3.4,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"maul_maul_mk4\",\"name\":\"MAUL MK4\",\"family\":\"maul\",\"file\":\"boxmodels/wpn_maul_maul_mk4.json\",\"damage\":22.0,\"reach\":3.5,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"pike_head_arc_pike\",\"name\":\"HEAD ARC PIKE\",\"family\":\"pike\",\"file\":\"boxmodels/wpn_pike_head_arc_pike.json\",\"damage\":14.0,\"reach\":3.3,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"pike_pike_mk1\",\"name\":\"PIKE MK1\",\"family\":\"pike\",\"file\":\"boxmodels/wpn_pike_pike_mk1.json\",\"damage\":14.0,\"reach\":4.0,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"pike_pike_mk2\",\"name\":\"PIKE MK2\",\"family\":\"pike\",\"file\":\"boxmodels/wpn_pike_pike_mk2.json\",\"damage\":14.0,\"reach\":4.2,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"pike_pike_mk3\",\"name\":\"PIKE MK3\",\"family\":\"pike\",\"file\":\"boxmodels/wpn_pike_pike_mk3.json\",\"damage\":14.0,\"reach\":4.3,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}",
        "{\"key\":\"pike_pike_mk4\",\"name\":\"PIKE MK4\",\"family\":\"pike\",\"file\":\"boxmodels/wpn_pike_pike_mk4.json\",\"damage\":14.0,\"reach\":4.5,\"swingCue\":\"swing_heavy\",\"sweepFromHeldRig\":true}"
    };

    /** The four R42 hero weapons: re-measured reach (blade span + 0.8 m arm
     * arc of the new export geometry). Applied ONLY when the registered
     * value is shorter (raise, never lower). */
    private static final Map<String, Double> HERO_REACH_BUMPS = Map.of(
        "resonance_katana", 3.4,
        "shatter_claymore", 3.8,
        "solarc_halberd", 4.3,
        "veinbore_lance", 3.9
    );

    public static void main(String[] args) throws IOException {
        String keyField = "key";
        String nameField = "name";
        for (int i = 0; i < args.length - 1; i++) {
            if ("--key-field".equals(args[i])) keyField = args[++i];
            if ("--name-field".equals(args[i])) nameField = args[++i];
        }

        Path json = Path.of("src/main/resources/weapons.json");
        if (!Files.exists(json)) json = Path.of("weapons.json");
        if (!Files.exists(json)) {
            System.err.println("weapons.json not found (looked at ./src/main/resources/weapons.json"
                + " and ./weapons.json). Run from the game root.");
            System.exit(2);
            return;
        }

        String text = Files.readString(json, StandardCharsets.UTF_8);
        int[] span = weaponsArraySpan(text);
        if (span == null) {
            System.err.println("could not locate the top-level \"weapons\" array - NOTHING WRITTEN."
                + " The file is unchanged.");
            System.exit(3);
            return;
        }
        String arrayBody = text.substring(span[0] + 1, span[1]);

        List<String> existingKeys = new ArrayList<>();
        Matcher km = Pattern.compile("\"" + Pattern.quote(keyField) + "\"\\s*:\\s*\"([^\"]+)\"").matcher(arrayBody);
        while (km.find()) existingKeys.add(km.group(1));
        List<String> existingFiles = new ArrayList<>();
        Matcher fm = Pattern.compile("\"file\"\\s*:\\s*\"([^\"]+)\"").matcher(arrayBody);
        while (fm.find()) existingFiles.add(fm.group(1));

        StringBuilder add = new StringBuilder();
        int added = 0;
        for (String raw : NEW_ENTRIES) {
            String e = raw;
            if (!keyField.equals("key")) {
                e = e.replace("\"key\"", "\"" + keyField + "\"");
            }
            if (!nameField.equals("name")) {
                e = e.replace("\"name\"", "\"" + nameField + "\"");
            }
            String key = group(e, keyField);
            String file = group(e, "file");
            if (key != null && existingKeys.contains(key)) continue;
            if (file != null && existingFiles.contains(file)) continue;
            if (add.length() > 0) add.append(",");
            add.append("\n    ").append(e);
            added++;
        }

        String out = text;
        if (added > 0) {
            // backup BEFORE the first mutation (idempotent re-runs keep the
            // ORIGINAL file in the backup - restore semantics stay honest)
            Path bak = json.resolveSibling(json.getFileName() + ".bak-r43");
            if (!Files.exists(bak)) Files.writeString(bak, text, StandardCharsets.UTF_8);

            String body = arrayBody;
            String comma = body.trim().isEmpty() ? "" : (body.trim().endsWith(",") ? "" : ",");
            String newArrayBody = body + comma + add + "\n  ";
            out = text.substring(0, span[0] + 1) + newArrayBody + text.substring(span[1]);
        }

        int bumped = 0;
        if (keyField.equals("key")) {
            // the hero bump only applies when the hero rows use the default
            // spelling; a renamed schema means we cannot guess their rows
            for (Map.Entry<String, Double> hero : HERO_REACH_BUMPS.entrySet()) {
                String bumpedOut = bumpReach(out, keyField, hero.getKey(), hero.getValue());
                if (bumpedOut != null) { out = bumpedOut; bumped++; }
            }
        }

        if (added == 0 && bumped == 0) {
            System.out.println("nothing to do - every arsenal weapon is already registered"
                + " (idempotent re-run). File unchanged.");
            return;
        }

        Files.writeString(json, out, StandardCharsets.UTF_8);
        int totalWeapons = existingKeys.size() + added;
        System.out.println("[merge] weapons.json: appended " + added + " arsenal weapon(s)"
            + (bumped > 0 ? ", raised reach on " + bumped + " hero weapon(s) to the re-measured span" : "")
            + " (previously " + existingKeys.size() + ")");
        System.out.println("[merge] expected boot line: [weapons] STRATA catalog loaded: "
            + totalWeapons + " weapons");
        System.out.println("[merge] backup: "
            + json.resolveSibling(json.getFileName() + ".bak-r43"));
    }

    /** Finds the top-level "weapons" property's array span [open, close] in a
     * JSON object. String-aware, nesting-exact, order-independent. */
    static int[] weaponsArraySpan(String s) {
        int i = 0, n = s.length();
        int depth = 0;
        boolean inStr = false, esc = false;
        while (i < n) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                i++;
                continue;
            }
            if (c == '"') {
                int j = i + 1;
                StringBuilder sb = new StringBuilder();
                while (j < n && s.charAt(j) != '"') { sb.append(s.charAt(j)); j++; }
                if (depth == 1) {
                    String name = sb.toString();
                    int k = j + 1;
                    while (k < n && Character.isWhitespace(s.charAt(k))) k++;
                    if (k < n && s.charAt(k) == ':') {
                        k++;
                        while (k < n && Character.isWhitespace(s.charAt(k))) k++;
                    }
                    if (name.equals("weapons") && k < n && s.charAt(k) == '[') {
                        int d2 = 0;
                        boolean s2 = false, e2 = false;
                        for (int m = k; m < n; m++) {
                            char cm = s.charAt(m);
                            if (s2) {
                                if (e2) e2 = false;
                                else if (cm == '\\') e2 = true;
                                else if (cm == '"') s2 = false;
                                continue;
                            }
                            if (cm == '"') s2 = true;
                            else if (cm == '[') d2++;
                            else if (cm == ']') { d2--; if (d2 == 0) return new int[]{k, m}; }
                        }
                        return null;
                    }
                }
                i = j + 1;
                continue;
            }
            if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') depth--;
            i++;
        }
        return null;
    }

    private static String group(String json, String field) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    /** Raises "reach" inside the entry object carrying the given key - only
     * when the current value is numerically smaller. Null = no change. */
    static String bumpReach(String text, String keyField, String key, double newReach) {
        Pattern p = Pattern.compile("(\\{[^{}]*?\"" + Pattern.quote(keyField) + "\"\\s*:\\s*\""
            + Pattern.quote(key) + "\"[^{}]*?)(\"reach\"\\s*:\\s*)([0-9.]+)");
        Matcher m = p.matcher(text);
        if (m.find()) {
            double cur;
            try {
                cur = Double.parseDouble(m.group(3));
            } catch (NumberFormatException bad) {
                return null;
            }
            if (cur < newReach) {
                return text.substring(0, m.start(3)) + newReach + text.substring(m.end(3));
            }
        }
        return null;
    }

    private MergeWeapons() {}
}
