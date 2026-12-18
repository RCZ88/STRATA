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
   }

   private CueBank() {
   }
}
