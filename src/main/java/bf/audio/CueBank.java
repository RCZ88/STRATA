package bf.audio;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R18 W2 — THE CUE BANK. Every play()able cue name the game knows lives in
 * exactly one place, so the battery can prove the SFX PARITY LAW:
 *
 *   every cue name that can ever reach Synth.render() must be a real
 *   synth case — nothing may silently degrade to the blip() fallback.
 *
 * (Before R18, 50+ rig-authored sfx event names — boss roars, telegraph
 * growls, machine slams — fell through to a random beep. This file plus
 * the R18 battery closes that hole permanently.)
 *
 * registerAll() is IDEMPOTENT (AudioBus.register overwrites the same key).
 * HeadlessTest calls it against a throwaway AudioBus to introspect the
 * table without booting OpenAL.
 */
public final class CueBank {
   /** kind -> clip variants, insertion order stable for the parity test */
   public static final Map<String, List<String>> TABLE = new LinkedHashMap<>();

   private static void reg(String kind, String... clips) {
      TABLE.put(kind, List.of(clips));
   }

   public static void registerAll(AudioBus bus) {
      for (Map.Entry<String, List<String>> e : TABLE.entrySet()) {
         bus.register(e.getKey(), e.getValue().toArray(new String[0]));
      }
   }

   static {
      // ---- world / machinery (verified pre-R18 table, verbatim)
      reg("creak", "creak_1", "creak_2", "creak_3");
      reg("collapse", "collapse_rumble");
      reg("breaker_trip", "breaker_thunk");
      reg("breaker_reset", "breaker_clack");
      reg("tether_hum", "tether_hum_loop");
      reg("turret_lock", "turret_lock_click");
      reg("turret_fire", "turret_fire_shot");
      reg("magboot_step", "magboot_step_clank");
      reg("footstep_stone", "footstep_stone");
      reg("footstep_dirt", "footstep_dirt");
      reg("footstep_metal", "footstep_metal");
      reg("footstep_grate", "footstep_grate");
      reg("footstep_water", "footstep_water");
      reg("footstep_moss", "footstep_moss");
      reg("footstep_sand", "footstep_sand");
      reg("place", "block_place");
      reg("break", "block_break");
      reg("ui", "ui_click");
      reg("ui_back", "ui_back");
      reg("ui_error", "ui_error");
      reg("hotbar", "hotbar_switch");
      reg("swing", "weapon_swing");
      reg("swing_heavy", "weapon_swing_heavy");
      reg("hit", "hit_impact");
      reg("parry", "parry_clang");
      reg("slam", "heavy_slam");
      reg("bubble_small", "bubble_pop_small");
      reg("bubble_med", "bubble_pop_med");
      reg("bubble_deep", "bubble_pop_deep");
      reg("water_stroke", "water_stroke");
      reg("crit", "crit_ping");
      reg("overcrit", "overcrit_arc");
      reg("enhance", "enhance_chime");
      reg("reforge", "reforge_relay");
      reg("lathe_lock", "lathe_lock_buzz");
      reg("quest", "quest_step");
      reg("splash", "water_splash");
      // R15 (S5/S6): the DesignBridge studio voice grammar -> live cues
      reg("whoosh", "weapon_swing");
      reg("slash", "weapon_swing_heavy");
      reg("thump", "heavy_slam");
      reg("boom", "collapse_rumble");
      reg("roar", "boss_roar_gratewyrm");
      reg("laser", "turret_fire_shot");
      reg("chime", "enhance_chime");
      reg("blip", "ui_click");
      reg("land", "jump_land");
      reg("inventory", "inventory_click");
      reg("turret", "turret_fire_shot");

      // ---- R18 W2: the combat feel bank (windups, defensive reads,
      // elemental reactions, riposte moments — see the R18 ops plan F-laws)
      reg("thrust", "weapon_thrust");
      reg("hurt", "hurt_grunt");
      reg("guard_block", "guard_block");
      reg("dodge_roll", "dodge_roll");
      reg("stagger_break", "stagger_break");
      reg("riposte", "riposte_crit");
      reg("arc_zap", "arc_discharge");
      reg("chain_zap", "chain_zap");
      reg("steam_vent", "steam_vent");
      reg("lumen_flash", "lumen_flash");
      reg("mirror_ping", "mirror_ping");
      reg("tide_pull", "tide_pull");
      reg("o2_warn", "o2_warn");
      reg("drown_gasp", "drown_gasp");
      reg("telegraph_hum", "telegraph_hum");
      reg("boss_slam_crack", "boss_slam_crack");
      reg("boss_roar_bramble", "boss_roar_bramble");
      reg("boss_roar_valkor", "boss_roar_valkor");
      reg("boss_roar_ophir", "boss_roar_ophir");
      reg("boss_roar_solis", "boss_roar_solis");
      reg("boss_roar_gratewyrm", "boss_roar_gratewyrm");
      reg("boss_roar_cindermaul", "boss_roar_cindermaul");
      reg("boss_roar_tidecutter", "boss_roar_tidecutter");
      reg("boss_roar_cathexis", "boss_roar_cathexis");

      // ---- W1 (vanguard batch 2026-12-17): the player base rig's authored
      // clip-event cues, mapped onto the existing native synth clips so the
      // SFX PARITY LAW holds for the new rig (r18/w2 enforces: ZERO rig cues
      // may fall to the blip fallback). Aliases, not new synth cases.
      reg("swing_slash", "weapon_swing");       // attack_cutter_light/heavy wind-up
      reg("thrust_whoosh", "weapon_thrust");    // attack_pike_thrust
      reg("maul_thud", "heavy_slam");           // attack_maul_heavy
      reg("shot_crack", "turret_fire_shot");    // shoot_seam discharge
      reg("swap_click", "hotbar_switch");       // quickdraw_swap
      reg("dodge_whoosh", "dodge_roll");        // dodge roll/backstep
      reg("death_thud", "jump_land");           // death body-fall

      // ---- WO2 (§4/§5, sfx_bank delivery 20261219): the six DESIGNED
      // voices now exist as real synth cases (Synth "WO2 SFX BANK" block,
      // authored from the delivered sfx.json recipes). The rig cue names
      // STAY THE SAME; the underlying clip upgrades from the generic alias
      // to the designed case. Same key = overwrite, so the W1 alias lines
      // above are superseded for these entries; the SFX PARITY LAW holds
      // (every kind routes to a real authored case - r18/w2 enforces).
      reg("swing_slash", "swing_slash");
      reg("thrust_whoosh", "thrust_whoosh");
      reg("maul_thud", "maul_thud");
      reg("parry_clang", "parry_clang");
      reg("shot_crack", "shot_crack");
      reg("dodge_whoosh", "dodge_whoosh");
      // the v6 rig's short voice names -> the designed bank cases
      // (fixes three rig cues that previously fell to the blip fallback:
      // "clang", "thud", "crack" never had kinds of their own)
      reg("whoosh", "dodge_whoosh");       // dodge/backstep
      reg("slash", "swing_slash");         // cutter light/heavy wind-up
      reg("heavy_slash", "swing_slash");
      reg("thrust", "thrust_whoosh");       // pike thrust
      reg("thud", "maul_thud");            // maul slam
      reg("clang", "parry_clang");         // parry deflect
      reg("crack", "shot_crack");          // seam shot
      // WO2 (v6 head-mapped rig): the five NEW clip voices the vanguard v6
      // authors (jump/land/smash/use_item/swim) - mapped onto existing
      // native cases so the r18/w2 parity law keeps holding at ZERO blips.
      reg("item_blip", "ui_click");        // use_item chirp
      reg("jump_push", "gasp");            // jump effort breath
      reg("land_thump", "jump_land");      // land impact
      reg("smash_boom", "heavy_slam");     // maul smash quake
      reg("swim_stroke", "water_stroke");  // swim strokes
   }

   private CueBank() {
   }
}
