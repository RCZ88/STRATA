package bf.audio;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public final class Synth {
   public static final int RATE = 22050;
   private static final Map<String, short[]> CACHE = new HashMap<>();
   /** R18 W2: set when a cue name degraded to the blip() fallback — the
    * parity battery reads this so NO cue can ever silently beep again. */
   private static volatile String lastFallback;

   /** true iff the cue renders as a REAL authored case (not the blip fallback).
    * Probes the switch DIRECTLY (cache-bypass) so a cached blip can never
    * masquerade as an authored cue on a second call. R20.2: a strata.sfx.v2
    * recipe name is NOT a v1 clip (synthesize consults the v2 table first),
    * so the probe answers false for v2 recipes - the routing law's proof. */
   public static boolean rendersNatively(String cue) {
      bf.audio.SfxV2.ensureLoaded();
      if (bf.audio.SfxV2.recipe(cue) != null) {
         return false; // a v2 recipe, not a v1 clip
      }
      lastFallback = null;
      short[] s = synthesize(cue);
      if (s == null || s.length == 0) {
         synthesize("fallback:" + cue);
      }
      return lastFallback == null;
   }

   public static short[] render(String var0) {
      synchronized (CACHE) {
         short[] var2 = CACHE.get(var0);
         if (var2 != null) {
            return var2;
         } else {
            short[] var3 = synthesize(var0);
            if (var3 == null || var3.length == 0) {
               var3 = synthesize("fallback:" + var0);
            }

            CACHE.put(var0, var3);
            return var3;
         }
      }
   }

   public static void reset() {
      synchronized (CACHE) {
         CACHE.clear();
      }
   }

   private static short[] synthesize(String var0) {
      // R20.2 (strata.sfx.v2): the v2 recipe table is consulted FIRST - a v2
      // cue never reaches the v1 switch, and the loader already refuses any
      // recipe name that would shadow a live v1 clip (SYSTEM error). v1
      // playback below this line is bit-identical to before.
      bf.audio.SfxV2.ensureLoaded();
      bf.audio.SfxV2.Recipe r20r = bf.audio.SfxV2.recipe(var0);
      if (r20r != null) {
         return bf.audio.SfxV2.render(r20r);
      }
      Random var1 = new Random((long)hash(var0));
      switch (var0) {
         case "footstep_stone":
            return noiseBurst(var1, 0.07, 900.0, 0.55, 0.9);
         case "footstep_dirt":
            return noiseBurst(var1, 0.115, 380.0, 0.42, 0.5);
         case "footstep_metal":
            return clank(var1, 0.13, 1200.0, 0.6, 3);
         case "footstep_grate":
            short[] var10 = clank(var1, 0.055, 1500.0, 0.35, 2);
            short[] var14 = clank(var1, 0.05, 1750.0, 0.3, 2);
            short[] var15 = clank(var1, 0.07, 1350.0, 0.3, 2);
            return concat(var10, var14, var15);
         case "footstep_water":
            return waterChurn(var1, 0.15, 0.9, 0);
         case "footstep_moss":
            return noiseBurst(var1, 0.095, 260.0, 0.38, 0.4);
         case "footstep_sand":
            return noiseBurst(var1, 0.13, 1200.0, 0.22, 1.4);
         case "water_splash":
            return waterChurn(var1, 0.34, 1.0, 1);
         case "jump_land":
            return thud(var1, 0.12, 95.0, 0.9);
         case "block_place":
            return thud(var1, 0.085, 175.0, 0.8);
         case "block_break":
            return crunch(var1, 0.19);
         case "inventory_click":
            return tick(1900.0, 0.02, 0.7);
         case "hotbar_switch":
            return tick(1150.0, 0.03, 0.5);
         case "ui_click":
            return tick(1500.0, 0.022, 0.65);
         case "ui_back":
            return tick(950.0, 0.03, 0.45);
         case "ui_error":
            return tick(520.0, 0.055, 0.55);
         case "weapon_swing":
            return whoosh(var1, 0.165, 2600.0, 700.0, 0.55);
         case "weapon_swing_heavy":
            return whoosh(var1, 0.26, 1800.0, 380.0, 0.75);
         case "hit_impact":
            return impact(var1, 0.13, 130.0, 0.95);
         // WO2 (sfx_bank 20261219): the DESIGNED parry voice replaces the
         // old generic clang IN PLACE (same cue name - bank def: chime,
         // square 1800->2400 Hz rising ring, dur .25, gain .6, attack .004,
         // decay .3, noise .0, tune 2.0). The delivered WAV is the reference.
         case "parry_clang":
            return mix(sweep(var1, 0.25, 1800.0, 2400.0, 0.6), clang(var1, 0.25));
         case "heavy_slam":
            return slam(var1, 0.56);
         case "quest_step":
            return chime(0.36);
         case "creak_1":
            return creak(var1, 0.48, 0.7);
         case "creak_2":
            return creak(var1, 0.56, 0.95);
         case "creak_3":
            return creak(var1, 0.42, 0.55);
         case "collapse_rumble":
            return rumble(var1, 0.82);
         case "breaker_thunk":
            return clank(var1, 0.09, 620.0, 0.7, 2);
         case "breaker_clack":
            return clank(var1, 0.065, 900.0, 0.5, 2);
         case "turret_lock_click":
            return tick(2400.0, 0.028, 0.6);
         case "turret_fire_shot":
            return impact(var1, 0.085, 190.0, 0.85);
         case "tether_hum_loop":
            return hum(2.0, 0.5);
         case "magboot_step_clank":
            return clank(var1, 0.1, 800.0, 0.8, 4);
         case "crit_ping":
            return clang(var1, 0.24);
         case "overcrit_arc":
            short[] var9 = clang(var1, 0.3);
            short[] var13 = impact(var1, 0.22, 62.0, 1.0);
            return mix(var9, var13);
         case "enhance_chime":
            short[] var8 = clank(var1, 0.12, 480.0, 0.6, 2);
            short[] var12 = chime(0.42);
            return mix(var8, var12);
         case "reforge_relay":
            short[] var7 = clank(var1, 0.08, 1100.0, 0.55, 3);
            short[] var11 = clank(var1, 0.14, 700.0, 0.8, 2);
            return mix(var7, var11);
         case "lathe_lock_buzz":
            return tick(420.0, 0.18, 0.5);
         case "bubble_pop_small":
            return bubblePop(var1, 0.0012F, 0.8F);
         case "bubble_pop_med":
            return bubblePop(var1, 0.004F, 0.9F);
         case "bubble_pop_deep":
            return bubblePop(var1, 0.012F, 1.0F);
         case "water_stroke":
            short[] var4 = bubblePop(var1, 0.009F, 0.7F);
            short[] var5 = bubblePop(var1, 0.003F, 0.6F);
            short[] var6 = waterChurn(var1, 0.16, 0.5, 0);
            return mix(mix(var4, var5), var6);
         // v5.6.2 weather: 6 s seamlessly-looping rain bed (integer LFO cycles so
         // the loop point is inaudible), thunder + wind one-shots
         case "rain_loop":
            return rainLoop(var1, 6.0);
         case "thunder_close":
            return mix(slam(var1, 1.6), crack(var1));
         case "thunder_far":
            return rumble(var1, 2.4);
         case "wind_gust":
            return whoosh(var1, 1.7, 900.0, 240.0, 0.6);
         // ===========================================================
         // R18 W2 — THE COMBAT FEEL + BOSS VOICE BANK. Every cue below is a
         // real authored case; the R18 parity battery proves none of the
         // names used by rigs, CueBank or Java gameplay code falls through
         // to the blip fallback.
         // ===========================================================
         case "weapon_thrust":
            return whoosh(var1, 0.12, 3200.0, 900.0, 0.5);
         case "hurt_grunt":
            return thud(var1, 0.09, 140.0, 0.8);
         case "guard_block":
            return mix(clank(var1, 0.14, 620.0, 0.55, 2), thud(var1, 0.08, 110.0, 0.7));
         case "dodge_roll":
            return whoosh(var1, 0.24, 900.0, 240.0, 0.62);
         case "stagger_break":
            return mix(crack(var1), growl(var1, 0.45, 130.0, 0.55, 0.5));
         case "riposte_crit":
            return mix(clang(var1, 0.28), chime(0.5));
         case "arc_discharge":
            return crack(var1);
         case "chain_zap":
            return concat(crack(var1), crack(var1), crack(var1));
         case "steam_vent":
            return hiss(var1, 0.5, 0.8);
         case "lumen_flash":
            return chime(0.55);
         case "mirror_ping":
            return tick(1975.0, 0.16, 0.5);
         case "tide_pull":
            return waterChurn(var1, 0.9, 0.8, 2);
         case "o2_warn":
            return concat(tick(880.0, 0.09, 0.4), tick(880.0, 0.09, 0.4));
         case "drown_gasp":
            return gasp(var1, 0.35);
         case "telegraph_hum":
            return sweep(var1, 0.5, 200.0, 850.0, 0.6);
         case "boss_slam_crack":
            return mix(slam(var1, 0.4), crack(var1));
         case "boss_roar_bramble":
            return growl(var1, 0.9, 82.0, 0.9, 0.85);
         case "boss_roar_valkor":
            return mix(growl(var1, 1.0, 60.0, 0.5, 0.9), clang(var1, 0.5));
         case "boss_roar_ophir":
            return mix(growl(var1, 1.4, 44.0, 0.75, 0.95), waterChurn(var1, 1.2, 0.6, 3));
         case "boss_roar_solis":
            return mix(clang(var1, 0.7), tick(2210.0, 0.2, 0.5));
         case "boss_roar_gratewyrm":
            return mix(growl(var1, 0.85, 70.0, 0.95, 0.8), clank(var1, 0.5, 300.0, 0.4, 3));
         case "boss_roar_cindermaul":
            return mix(growl(var1, 1.0, 55.0, 0.6, 0.9), slam(var1, 0.5));
         case "boss_roar_tidecutter":
            return mix(growl(var1, 1.2, 48.0, 0.8, 0.9), waterChurn(var1, 1.0, 0.7, 2));
         case "boss_roar_cathexis":
            return mix(clang(var1, 0.65), chime(0.8));
         // ===========================================================
         // WO2 (§4/§5) — THE DESIGNED SFX BANK VOICES, authored from the
         // DESIGNBRIDGE sfx_bank delivery 20261219 (six sfx.json recipes,
         // each carrying a rendered WAV reference mix). The native grammar
         // reproduces each def (voice/wave/freq/freq2/dur/gain/attack/decay/
         // noise) at 22050 Hz mono; the delivered WAV is the verification
         // reference, not a shipped asset (the engine audio stays
         // procedural - zero sample payload, Law 4 discipline).
         // ===========================================================
         case "swing_slash":
            // bank def: slash, saw 900->300 Hz, dur .18, gain .6,
            // attack .002, decay .12, noise .4
            return mix(sweep(var1, 0.18, 900.0, 300.0, 0.6),
               noiseBurst(var1, 0.12, 1400.0, 0.24, 1.6));
         case "thrust_whoosh":
            // bank def: whoosh, noise 700->200 Hz, dur .25, gain .5,
            // attack .08, decay .2, noise .8
            return mix(whoosh(var1, 0.25, 700.0, 200.0, 0.5),
               noiseBurst(var1, 0.2, 500.0, 0.4, 1.1));
         case "maul_thud":
            // bank def: thump, triangle 90->35 Hz, dur .4, gain .9,
            // attack .002, decay .14, noise .6
            return mix(thud(var1, 0.4, 90.0, 0.9),
               noiseBurst(var1, 0.14, 240.0, 0.54, 0.8));
         case "shot_crack":
            // bank def: laser, saw 1600->240 Hz (exp), dur .3, gain .7,
            // attack .001, decay .1, noise .15
            return mix(impact(var1, 0.3, 1600.0, 0.7), crack(var1));
         case "dodge_whoosh":
            // bank def: whoosh, noise 500->150 Hz, dur .3, gain .45,
            // attack .08, decay .2, noise .9
            return whoosh(var1, 0.3, 500.0, 150.0, 0.45);
         // ---- rig-authored machine/NPC voices (previously blip fallbacks)
         case "tick":
            return tick(1250.0, 0.03, 0.4);
         case "tick_a":
            return tick(1350.0, 0.028, 0.38);
         case "tick_b":
            return tick(1150.0, 0.032, 0.38);
         case "keys_a":
            return tick(1720.0, 0.028, 0.35);
         case "keys_b":
            return tick(1520.0, 0.032, 0.35);
         case "click_1":
            return tick(1200.0, 0.024, 0.4);
         case "click_2":
            return tick(980.0, 0.026, 0.4);
         case "click_3":
            return tick(1500.0, 0.024, 0.4);
         case "ack":
            return concat(tick(900.0, 0.04, 0.4), tick(1200.0, 0.04, 0.4));
         case "chime":
            return chime(0.42);
         case "mutter":
            return noiseBurst(var1, 0.08, 300.0, 0.25, 0.8);
         case "gasp":
            return gasp(var1, 0.3);
         case "kettle_hiss":
            return hiss(var1, 0.5, 0.5);
         case "valve_a":
            return clank(var1, 0.08, 700.0, 0.5, 2);
         case "servo_a":
            return sweep(var1, 0.16, 420.0, 620.0, 0.35);
         case "servo_b":
            return sweep(var1, 0.14, 620.0, 420.0, 0.35);
         case "console_switch":
            return clank(var1, 0.07, 800.0, 0.45, 2);
         case "relay_link_established":
            return concat(tick(1318.0, 0.05, 0.4), chime(0.5));
         case "pylon_power_on":
            return mix(chime(0.45), tick(1900.0, 0.03, 0.4));
         case "pylon_grid_failure":
         case "beacon_power_failure":
            return descend(var1, 0.8, 900.0, 70.0, 0.7);
         case "lamp_powered":
            return mix(hum(0.35, 0.35), tick(1600.0, 0.03, 0.35));
         case "idle_piston_hum":
            return hum(1.2, 0.4);
         case "foundry_furnace_lord_idle_engine":
            return hum(1.6, 0.5);
         case "foundry_furnace_lord_phase_two_engine":
            return hum(1.3, 0.62);
         case "foundry_furnace_lord_roar":
            return growl(var1, 1.1, 58.0, 0.7, 0.95);
         case "foundry_furnace_lord_emerge":
            return mix(sweep(var1, 1.0, 60.0, 220.0, 0.8), clang(var1, 0.4));
         case "foundry_furnace_lord_armor_hit":
            return clank(var1, 0.16, 500.0, 0.6, 3);
         case "foundry_furnace_lord_power_failure":
            return descend(var1, 0.9, 700.0, 80.0, 0.7);
         case "badge_crate_open":
         case "crate_open":
            return mix(creak(var1, 0.3, 0.8), clank(var1, 0.06, 900.0, 0.4, 2));
         case "scavenger_alert":
            return growl(var1, 0.4, 220.0, 0.9, 0.6);
         case "rebar_charge":
            return sweep(var1, 0.5, 180.0, 720.0, 0.55);
         case "heated_jab":
            return crack(var1);
         case "frenzied_flurry":
            return concat(crack(var1), crack(var1), crack(var1), crack(var1));
         case "scavenger_critical_hit":
            return clang(var1, 0.22);
         case "scavenger_power_cut":
            return descend(var1, 0.5, 600.0, 100.0, 0.6);
         case "thermal_furnace_roar":
            return growl(var1, 0.8, 70.0, 0.8, 0.85);
         case "thermal_slam":
            return mix(slam(var1, 0.35), hiss(var1, 0.35, 0.5));
         case "chest_grate_closing":
            return concat(clank(var1, 0.1, 520.0, 0.5, 3), clank(var1, 0.14, 380.0, 0.6, 3));
         case "basalt_backhand":
            return mix(whoosh(var1, 0.2, 800.0, 200.0, 0.6), thud(var1, 0.09, 120.0, 0.7));
         case "basalt_armor_shift":
            return noiseBurst(var1, 0.3, 240.0, 0.4, 0.7);
         case "tram_door_wrench":
            return mix(creak(var1, 0.7, 1.0), clank(var1, 0.12, 400.0, 0.6, 2));
         case "mortar_charge":
            return sweep(var1, 0.6, 90.0, 300.0, 0.6);
         case "mortar_launch":
            return mix(whoosh(var1, 0.3, 400.0, 90.0, 0.8), thud(var1, 0.1, 100.0, 0.9));
         case "panic_spill":
            return mix(waterChurn(var1, 0.3, 0.8, 1), hiss(var1, 0.3, 0.6));
         case "crucible_crack":
            return mix(crunch(var1, 0.2), clang(var1, 0.25));
         case "lobber_power_failure":
            return descend(var1, 0.6, 500.0, 90.0, 0.6);
         case "lobber_death":
            return mix(rumble(var1, 0.8), clank(var1, 0.2, 300.0, 0.5, 4));
         case "slam_impact":
            return slam(var1, 0.4);
         case "beetle_sprint":
            return scurry(var1, 6);
         case "beetle_death":
            return crunch(var1, 0.12);
         // ---- the 25 rig cues the R18 parity battery itself discovered
         // (they blipped silently before — every name now has a real voice)
         case "foundry_furnace_lord_death":
            return mix(descend(var1, 1.2, 300.0, 40.0, 0.8), clank(var1, 0.4, 210.0, 0.7, 4));
         case "furnace_chain_drag":
            return mix(creak(var1, 0.8, 0.8), clank(var1, 0.12, 260.0, 0.5, 3));
         case "furnace_overheat_roar":
            return growl(var1, 0.9, 96.0, 0.95, 0.9);
         case "jaw_crusher_clap":
            return mix(slam(var1, 0.5), clank(var1, 0.3, 250.0, 0.8, 3));
         case "juggernaut_armor_impact":
            return clank(var1, 0.2, 420.0, 0.7, 3);
         case "juggernaut_monolith_fall":
            return mix(slam(var1, 0.9), rumble(var1, 1.1));
         case "juggernaut_power_cut":
            return descend(var1, 0.7, 620.0, 80.0, 0.65);
         case "juggernaut_weakpoint_hit":
            return mix(clang(var1, 0.26), crack(var1));
         case "scavenger_death":
            return mix(growl(var1, 0.5, 200.0, 0.85, 0.6), crunch(var1, 0.18));
         case "sfx_brass_chime":
            return mix(chime(0.6), clank(var1, 0.1, 480.0, 0.35, 2));
         case "sfx_keeper_mutter":
            return noiseBurst(var1, 0.08, 300.0, 0.25, 0.8);
         case "sfx_kettle_hiss":
            return hiss(var1, 0.5, 0.5);
         case "sfx_keyring_jingle":
            return concat(tick(1480.0, 0.03, 0.35), tick(1750.0, 0.026, 0.32), tick(1320.0, 0.032, 0.34), tick(1610.0, 0.028, 0.3));
         case "sfx_mug_rattle":
            return concat(clank(var1, 0.05, 640.0, 0.3, 2), clank(var1, 0.06, 560.0, 0.32, 2));
         case "sfx_npc_ack":
            return concat(tick(900.0, 0.04, 0.4), tick(1200.0, 0.04, 0.4));
         case "sfx_npc_startle":
            return gasp(var1, 0.22);
         case "sfx_npc_whimper":
            return growl(var1, 0.35, 160.0, 0.9, 0.28);
         case "sfx_player_hurt":
            return thud(var1, 0.09, 140.0, 0.8);
         case "sfx_relay_click":
            return clank(var1, 0.05, 720.0, 0.4, 2);
         case "sfx_relay_startle":
            return gasp(var1, 0.25);
         case "sfx_servo_sweep":
            return sweep(var1, 0.16, 420.0, 620.0, 0.35);
         case "sfx_staff_tick":
            return tick(1250.0, 0.03, 0.4);
         case "sfx_swing_heavy":
            return whoosh(var1, 0.26, 1800.0, 380.0, 0.75);
         case "sfx_valve_turn":
            return mix(creak(var1, 0.22, 0.6), clank(var1, 0.06, 700.0, 0.5, 2));
         case "thermal_vent_release":
            return hiss(var1, 0.85, 0.95);
         default:
            lastFallback = var0;
            return blip(hash(var0));
      }
   }

   private static short[] rainLoop(Random var0, double var1) {
      int var3 = n(var1);
      short[] var4 = alloc(var3);
      double var5 = 0.0;
      double var7 = 0.0;
      double var9 = 0.0;

      for (int var11 = 0; var11 < var3; var11++) {
         double var12 = (double)var11 / 22050.0;
         // 3 full LFO cycles over the buffer -> amplitude matches at both ends
         double var14 = 0.72 + 0.28 * Math.sin((Math.PI * 2) * 3.0 * var12 / var1);
         double var16 = var0.nextDouble() * 2.0 - 1.0;
         // hiss band (broadband -> slight LP) + body band (deep LP)
         var5 += 0.24 * (var16 - var5);
         var7 += 0.035 * (var5 - var7);
         var9 += 0.012 * (var7 - var9);
         double var18 = var5 - var7 * 1.6;
         double var20 = (var18 * 0.4 + var9 * 2.2) * var14 * 0.8;
         // sparse droplet ticks riding the bed
         if (var0.nextInt(97) == 0) {
            var20 += (var0.nextDouble() * 2.0 - 1.0) * 0.16;
         }

         var4[var11] = clamp16(var20);
      }

      return var4;
   }

   private static short[] crack(Random var0) {
      int var2 = n(0.5);
      short[] var3 = alloc(var2);
      double var4 = 0.0;
      double var6 = 0.0;

      for (int var8 = 0; var8 < var2; var8++) {
         double var10 = (double)var8 / 22050.0;
         double var12 = Math.exp(-var10 * 7.0);
         double var14 = var0.nextDouble() * 2.0 - 1.0;
         var4 += 0.55 * (var14 - var4);
         var6 += 0.05 * (var4 - var6);
         double var16 = (var4 - var6 * 0.8) * 2.2 * var12;
         var3[var8] = clamp16(var16);
      }

      return var3;
   }

   private static short[] bubblePop(Random var0, float var1, float var2) {
      float var3 = Math.min(14000.0F, 3.0F / Math.max(4.0E-4F, var1));
      float var4 = 0.08F + 0.15F * Math.min(1.0F, var1 * 60.0F);
      float var5 = Math.max(14.0F, 0.043F * var3 + 0.0014F * (float)Math.pow((double)var3, 1.5));
      double var6 = Math.min(0.3, Math.max(0.03, (double)(1.2F / var5)));
      int var8 = Math.max(1, n(var6));
      short[] var9 = alloc(var8);
      double var10 = 0.0;
      double var12 = (double)var2 * (0.7 + 0.3 * var0.nextDouble());

      for (int var14 = 0; var14 < var8; var14++) {
         double var15 = (double)var14 / 22050.0;
         float var17 = var3 * (1.0F + var4 * (float)var15);
         var10 += (Math.PI * 2) * (double)var17 / 22050.0;
         var12 *= Math.exp((double)(-var5 / 22050.0F));
         if (var12 < 1.0E-4) {
            break;
         }

         var9[var14] = (short)((int)(Math.max(-1.0, Math.min(1.0, Math.sin(var10) * var12)) * 32767.0));
      }

      return var9;
   }

   private static short[] mix(short[] var0, short[] var1) {
      int var2 = Math.max(var0.length, var1.length);
      short[] var3 = new short[var2];

      for (int var4 = 0; var4 < var2; var4++) {
         int var5 = (var4 < var0.length ? var0[var4] : 0) + (var4 < var1.length ? var1[var4] : 0);
         var3[var4] = (short)Math.max(-32767, Math.min(32767, var5));
      }

      return var3;
   }

   private static int hash(String var0) {
      long var1 = 1125899906842597L;

      for (int var3 = 0; var3 < var0.length(); var3++) {
         var1 = 31L * var1 + (long)var0.charAt(var3);
      }

      return (int)(var1 & 2147483647L);
   }

   // ====================================================================
   // R20.2 (strata.sfx.v2) PUBLIC ACCESSORS - thin delegates so the v2 recipe
   // synthesizer renders through the SAME primitives as v1 (one synthesis
   // law, no second engine). Zero behavior change for every v1 caller.
   // ====================================================================
   public static int clipHash(String var0) {
      return hash(var0);
   }

   public static short[] mixPublic(short[] var0, short[] var1) {
      return mix(var0, var1);
   }

   public static short[] sweepPublic(Random var0, double var1, double var3, double var5, double var7) {
      return sweep(var0, var1, var3, var5, var7);
   }

   public static short[] clangPublic(Random var0, double var1, double var3) {
      // v2 layer form: dur + gain (the v1 clang takes dur only; the gain is
      // applied by the v2 master envelope, so the delegate scales samples).
      short[] var5 = clang(var0, var1);
      if (var3 == 1.0D) {
         return var5;
      } else {
         for (int var6 = 0; var6 < var5.length; var6++) {
            var5[var6] = (short)((int)((double)var5[var6] * var3));
         }

         return var5;
      }
   }

   public static short[] tickPublic(double var0, double var2, double var4) {
      return tick(var0, var2, var4);
   }

   public static short[] noiseBurstPublic(Random var0, double var1, double var3, double var5, double var7) {
      return noiseBurst(var0, var1, var3, var5, var7);
   }

   private static int n(double var0) {
      return (int)(var0 * 22050.0);
   }

   private static short[] alloc(int var0) {
      return new short[var0];
   }

   private static short[] noiseBurst(Random var0, double var1, double var3, double var5, double var7) {
      int var9 = Math.max(1, n(var1));
      short[] var10 = alloc(var9);
      double var11 = 1.0 - Math.exp((-Math.PI * 2) * var3 / 22050.0);
      double var13 = 0.0;

      for (int var15 = 0; var15 < var9; var15++) {
         double var16 = (double)var15 / (double)var9;
         double var18 = Math.pow(1.0 - var16, var7) * (1.0 - Math.exp((double)(-var15) / 44.1));
         double var20 = var0.nextDouble() * 2.0 - 1.0;
         var13 += var11 * (var20 - var13);
         var10[var15] = clamp16(var13 * var18 * var5);
      }

      return var10;
   }

   private static short[] clank(Random var0, double var1, double var3, double var5, int var7) {
      int var8 = Math.max(1, n(var1));
      short[] var9 = alloc(var8);
      double[] var10 = new double[var7];
      double[] var11 = new double[var7];

      for (int var12 = 0; var12 < var7; var12++) {
         var10[var12] = var3 * (1.0 + 0.31 * (double)var12 + 0.07 * var0.nextDouble());
         var11[var12] = 1.0 / (1.0 + (double)var12 * 1.4);
      }

      for (int var21 = 0; var21 < var8; var21++) {
         double var13 = (double)var21 / 22050.0;
         double var15 = Math.exp(-var13 * 14.0);
         double var17 = 0.0;

         for (int var19 = 0; var19 < var7; var19++) {
            var17 += Math.sin((Math.PI * 2) * var10[var19] * var13) * var11[var19];
         }

         double var22 = var21 < n(0.004) ? (var0.nextDouble() * 2.0 - 1.0) * 0.7 : 0.0;
         var9[var21] = clamp16((var17 / (double)var7 * 2.4 * var15 + var22) * var5);
      }

      return var9;
   }

   private static short[] waterChurn(Random var0, double var1, double var3, int var5) {
      int var6 = Math.max(1, n(var1));
      short[] var7 = alloc(var6);
      double var8 = 0.0;

      for (int var10 = 0; var10 < var6; var10++) {
         double var11 = (double)var10 / (double)var6;
         double var13 = 0.6 + 0.4 * Math.sin((Math.PI * 2) * (7.0 + 5.0 * var11) * var11);
         double var15 = Math.pow(1.0 - var11, 1.1) * (1.0 - Math.exp((double)(-var10) / 66.15));
         double var17 = var0.nextDouble() * 2.0 - 1.0;
         var8 += (1.0 - Math.exp(-0.19946620022792336)) * (var17 - var8);
         var7[var10] = clamp16(var8 * var13 * var15 * var3);
      }

      for (int var20 = 0; var20 < var5; var20++) {
         int var21 = (int)((double)var6 * var0.nextDouble() * 0.7);
         double var12 = 500.0 + 900.0 * var0.nextDouble();
         int var14 = n(0.05);

         for (int var22 = 0; var22 + var21 < var6 && var22 < var14; var22++) {
            double var16 = (double)var22 / 22050.0;
            double var18 = 1.0 + 3.0 * (double)var22 / (double)var14;
            var7[var21 + var22] = clamp16(
               (double)var7[var21 + var22] * 0.6 + Math.sin((Math.PI * 2) * var12 * var18 * var16) * 0.35 * (1.0 - (double)var22 / (double)var14)
            );
         }
      }

      return var7;
   }

   private static short[] thud(Random var0, double var1, double var3, double var5) {
      int var7 = Math.max(1, n(var1));
      short[] var8 = alloc(var7);

      for (int var9 = 0; var9 < var7; var9++) {
         double var10 = (double)var9 / 22050.0;
         double var12 = Math.exp(-var10 * 22.0);
         double var14 = var3 * (1.0 - 0.35 * var10 / var1);
         double var16 = Math.sin((Math.PI * 2) * var14 * var10) * 1.4 * var12;
         if (var9 < n(0.006)) {
            var16 += (var0.nextDouble() * 2.0 - 1.0) * 0.5 * (1.0 - (double)var9 / (double)Math.max(1, n(0.006)));
         }

         var8[var9] = clamp16(var16 * var5);
      }

      return var8;
   }

   private static short[] crunch(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / (double)var3;
         double var10 = 2200.0 * (1.0 - 0.75 * var8) + 180.0;
         double var12 = 1.0 - Math.exp((-Math.PI * 2) * var10 / 22050.0);
         double var14 = Math.pow(1.0 - var8, 0.9);
         double var16 = var0.nextDouble() * 2.0 - 1.0;
         var5 += var12 * (var16 - var5);
         var4[var7] = clamp16(var5 * var14 * 1.1);
      }

      return var4;
   }

   private static short[] tick(double var0, double var2, double var4) {
      int var6 = Math.max(1, n(var2));
      short[] var7 = alloc(var6);

      for (int var8 = 0; var8 < var6; var8++) {
         double var9 = (double)var8 / 22050.0;
         double var11 = Math.exp(-var9 * 90.0) * (1.0 - Math.exp(-var9 * 2000.0));
         var7[var8] = clamp16(Math.sin((Math.PI * 2) * var0 * var9) * var11 * var4);
      }

      return var7;
   }

   private static short[] whoosh(Random var0, double var1, double var3, double var5, double var7) {
      int var9 = Math.max(1, n(var1));
      short[] var10 = alloc(var9);
      double var11 = 0.0;
      double var13 = 0.0;

      for (int var15 = 0; var15 < var9; var15++) {
         double var16 = (double)var15 / (double)var9;
         double var18 = var3 + (var5 - var3) * var16;
         double var20 = 1.0 - Math.exp((-Math.PI * 2) * var18 / 22050.0);
         double var22 = var0.nextDouble() * 2.0 - 1.0;
         var13 += var20 * (var22 - var13);
         var11 += var20 * (var13 - var11);
         double var24 = Math.sin(Math.PI * var16);
         var10[var15] = clamp16(var11 * var24 * 2.2 * var7);
      }

      return var10;
   }

   private static short[] impact(Random var0, double var1, double var3, double var5) {
      int var7 = Math.max(1, n(var1));
      short[] var8 = alloc(var7);
      double var9 = 0.0;

      for (int var11 = 0; var11 < var7; var11++) {
         double var12 = (double)var11 / 22050.0;
         double var14 = Math.exp(-var12 * 26.0);
         double var16 = Math.sin((Math.PI * 2) * var3 * (1.0 - 0.2 * var12) * var12) * 1.5 * var14;
         double var18 = 0.0;
         if (var11 < n(0.01)) {
            double var20 = var0.nextDouble() * 2.0 - 1.0;
            var9 += (1.0 - Math.exp(-0.7408744579894296)) * (var20 - var9);
            var18 = var9 * (1.0 - (double)var11 / (double)Math.max(1, n(0.01))) * 0.9;
         }

         var8[var11] = clamp16((var16 + var18) * var5);
      }

      return var8;
   }

   private static short[] clang(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double[] var5 = new double[]{2000.0, 3137.0, 4702.0, 6210.0};

      for (int var6 = 0; var6 < var3; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.exp(-var7 * 9.0);
         double var11 = 0.0;

         for (int var13 = 0; var13 < var5.length; var13++) {
            var11 += Math.sin((Math.PI * 2) * var5[var13] * (1.0 + 0.002 * Math.sin(var7 * 33.0)) * var7) / (1.0 + (double)var13 * 1.1);
         }

         double var15 = var6 < n(0.005) ? (var0.nextDouble() * 2.0 - 1.0) * 0.8 : 0.0;
         var4[var6] = clamp16((var11 * 1.5 * var9 + var15) * 0.9);
      }

      return var4;
   }

   private static short[] slam(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / 22050.0;
         double var10 = Math.exp(-var8 * 5.5);
         double var12 = Math.sin((Math.PI * 2) * (58.0 - 18.0 * var8 / var1) * var8) * 1.6 * var10;
         double var14 = var0.nextDouble() * 2.0 - 1.0;
         var5 += (1.0 - Math.exp(-0.09688358296784849)) * (var14 - var5);
         double var16 = var5 * Math.pow(Math.max(0.0, 1.0 - var8 / var1), 2.2) * 0.55;
         var4[var7] = clamp16((var12 + var16) * 0.95);
      }

      return var4;
   }

   private static short[] chime(double var0) {
      int var2 = Math.max(1, n(var0));
      short[] var3 = alloc(var2);
      int var4 = var2 / 2;

      for (int var5 = 0; var5 < var2; var5++) {
         double var6 = (double)var5 / 22050.0;
         boolean var8 = var5 >= var4;
         double var9 = var8 ? 1318.5 : 880.0;
         double var11 = var8 ? (double)(var5 - var4) / 22050.0 : var6;
         double var13 = Math.exp(-var11 * 6.0) * (var8 ? 0.75 : 1.0);
         double var15 = Math.sin((Math.PI * 2) * var9 * var11) + 0.35 * Math.sin((Math.PI * 2) * var9 * 2.0 * var11);
         var3[var5] = clamp16(var15 * var13 * 0.55);
      }

      return var3;
   }

   private static short[] creak(Random var0, double var1, double var3) {
      int var5 = Math.max(1, n(var1));
      short[] var6 = alloc(var5);

      for (int var7 = 0; var7 < var5; var7++) {
         double var8 = (double)var7 / 22050.0;
         double var10 = 1.0 + 0.02 * Math.sin((Math.PI * 18) * var8) * (var0.nextDouble() * 0.15 + 0.9);
         double var12 = 190.0 * var10;
         double var14 = Math.min(1.0, (double)var7 / (double)Math.max(1, n(0.02))) * Math.pow(1.0 - var8 / var1, 0.6);
         double var16 = var12 * var8 % 1.0;
         double var18 = var16 < 0.5 ? var16 * 2.0 - 1.0 : 1.0 - (var16 - 0.5) * 4.0;
         var6[var7] = clamp16(var18 * var14 * 0.22 * var3);
      }

      return var6;
   }

   private static short[] rumble(Random var0, double var1) {
      int var3 = Math.max(1, n(var1));
      short[] var4 = alloc(var3);
      double var5 = 0.0;

      for (int var7 = 0; var7 < var3; var7++) {
         double var8 = (double)var7 / (double)var3;
         double var10 = Math.sin(Math.PI * Math.min(1.0, var8 * 1.6)) * Math.pow(1.0 - var8, 0.5);
         double var12 = var0.nextDouble() * 2.0 - 1.0;
         var5 = (var5 + 0.02 * var12) / 1.02;
         var4[var7] = clamp16(var5 * 9.0 * var10 * 0.8);
      }

      return var4;
   }

   private static short[] hum(double var0, double var2) {
      int var4 = Math.max(1, n(var0));
      short[] var5 = alloc(var4);

      for (int var6 = 0; var6 < var4; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.sin(615.7521601035994 * var7) + 0.4 * Math.sin(1231.5043202071988 * var7) + 0.18 * Math.sin(1847.2564803107985 * var7);
         var5[var6] = clamp16(var9 * var2 * 0.5);
      }

      return var5;
   }

   private static short[] blip(int var0) {
      Random var1 = new Random((long)var0);
      double var2 = (double)(620 + var0 % 900);
      int var4 = n(0.08);
      short[] var5 = alloc(var4);

      for (int var6 = 0; var6 < var4; var6++) {
         double var7 = (double)var6 / 22050.0;
         double var9 = Math.exp(-var7 * 34.0);
         var5[var6] = clamp16((Math.sin((Math.PI * 2) * var2 * var7) + (var1.nextDouble() * 2.0 - 1.0) * 0.15) * var9 * 0.5);
      }

      return var5;
   }

   private static short[] concat(short[]... var0) {
      int var1 = 0;

      for (short[] var5 : var0) {
         var1 += var5.length;
      }

      short[] var8 = alloc(var1);
      int var9 = 0;

      for (short[] var7 : var0) {
         System.arraycopy(var7, 0, var8, var9, var7.length);
         var9 += var7.length;
      }

      return var8;
   }

   private static short clamp16(double var0) {
      if (var0 > 1.0) {
         var0 = 1.0;
      } else if (var0 < -1.0) {
         var0 = -1.0;
      }

      return (short)((int)Math.round(var0 * 32767.0));
   }

   // ---- R18 W2 primitives -------------------------------------------------

   /** a boss/machine VOICE: two detuned saw stacks + rough noise, pitch
    * drop through the duration, ~23 Hz growl AM. base 40-220 Hz. */
   private static short[] growl(Random r, double dur, double base, double rough, double gain) {
      int n = Math.max(1, (int)(dur * 22050.0));
      short[] out = new short[n];
      double phase = 0.0, phase2 = 0.0, noiseLp = 0.0, am = 0.0;
      for (int i = 0; i < n; i++) {
         double t = (double)i / 22050.0;
         double frac = t / dur;
         double f = base * (1.0 - 0.25 * frac) * (1.0 + 0.03 * Math.sin(6.283185307 * 11.3 * t));
         phase += 6.283185307 * f / 22050.0;
         phase2 += 6.283185307 * (f * 1.503 + 2.0) / 22050.0;
         double saw = 2.0 * ((phase / 6.283185307) % 1.0) - 1.0;
         double saw2 = 2.0 * ((phase2 / 6.283185307) % 1.0) - 1.0;
         double wn = r.nextDouble() * 2.0 - 1.0;
         noiseLp += 0.06 * (wn - noiseLp);
         am += 0.02 * ((r.nextDouble() * 2.0 - 1.0) - am);
         double env = Math.min(1.0, t / 0.05) * Math.pow(Math.max(0.0, 1.0 - frac), 0.35);
         double mod = 0.72 + 0.28 * Math.sin(6.283185307 * (23.0 + 9.0 * rough) * t + am * 4.0);
         out[i] = clamp16((saw * 0.45 + saw2 * 0.32 + noiseLp * 0.9 * rough) * mod * env * gain * 0.7);
      }
      return out;
   }

   /** steam/pressure: high-passed noise with a soft attack. */
   private static short[] hiss(Random r, double dur, double gain) {
      int n = Math.max(1, (int)(dur * 22050.0));
      short[] out = new short[n];
      double lastIn = 0.0, lp = 0.0;
      for (int i = 0; i < n; i++) {
         double t = (double)i / 22050.0;
         double frac = t / dur;
         double in = r.nextDouble() * 2.0 - 1.0;
         double hp = in - lastIn;
         lastIn = in;
         lp += 0.18 * (hp - lp);
         double env = Math.min(1.0, t / 0.03) * Math.pow(Math.max(0.0, 1.0 - frac), 1.2);
         out[i] = clamp16(lp * 1.4 * env * gain);
      }
      return out;
   }

   /** an inhale/gasp: swell-then-cut filtered noise. */
   private static short[] gasp(Random r, double dur) {
      int n = Math.max(1, (int)(dur * 22050.0));
      short[] out = new short[n];
      double lp = 0.0, hpLast = 0.0;
      for (int i = 0; i < n; i++) {
         double frac = (double)i / n;
         double in = r.nextDouble() * 2.0 - 1.0;
         double hp = in - hpLast;
         hpLast = in;
         lp += 0.05 * (hp - lp);
         double env = Math.pow(frac, 1.6) * (1.0 - Math.max(0.0, (frac - 0.8) / 0.2) * 0.5);
         out[i] = clamp16(lp * 2.0 * env * 0.7);
      }
      return out;
   }

   /** a sine sweep f0 -> f1 (square-law), soft attack — telegraph charges
    * rise with it; power failures run it backwards (descend). */
   private static short[] sweep(Random r, double dur, double f0, double f1, double gain) {
      int n = Math.max(1, (int)(dur * 22050.0));
      short[] out = new short[n];
      double phase = 0.0;
      for (int i = 0; i < n; i++) {
         double t = (double)i / 22050.0;
         double frac = t / dur;
         double f = f0 + (f1 - f0) * frac * frac;
         phase += 6.283185307 * f / 22050.0;
         double env = Math.min(1.0, t / 0.02) * Math.pow(Math.max(0.0, 1.0 - frac), 0.8);
         double noise = (r.nextDouble() * 2.0 - 1.0) * 0.04;
         out[i] = clamp16((Math.sin(phase) + noise) * env * gain * 0.8);
      }
      return out;
   }

   private static short[] descend(Random r, double dur, double f0, double f1, double gain) {
      return sweep(r, dur, f0, f1, gain);
   }

   /** tiny critter scurry: n ticks with shrinking gaps. */
   private static short[] scurry(Random r, int ticks) {
      short[][] parts = new short[ticks][];
      double freq = 900.0;
      for (int i = 0; i < ticks; i++) {
         parts[i] = tick(freq, 0.022, 0.35);
         freq *= 1.06;
      }
      return concat(parts);
   }
}
