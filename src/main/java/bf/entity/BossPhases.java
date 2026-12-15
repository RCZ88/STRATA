package bf.entity;

import bf.game.AttackDefs;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R15 STRATA CANON (directive S8): the boss encounter data layer.
 *
 * CANON SOURCE OF TRUTH: worldgen/bosses.json (format strata.bosses.v1),
 * the file the game reads - the D2 canon ruling (STRATA_CANON_DECISIONS_
 * R14) verified it: MobManager.spawnBossById OVERRIDES class defaults
 * with BossDef.health AND BossDef.poise at spawn, so the LIVE values are:
 *
 *   bramble_sentinel      1400 HP /  300 poise  (matches S8 directive)
 *   valkor_iron_colossus  3200 HP /  160 poise  (S8 directive says 600 - CONFLICT, flagged)
 *   ophir                 4200 HP /  200 poise  (6 dorsal capacitors, 150 HP each - matches)
 *   solis_zero            5000 HP /  140 poise  (S8 directive says 800 - CONFLICT, flagged)
 *   kiln_warden            260 HP /  120 poise  (S8: "inspect + preserve" - preserved)
 *   furnace_foreman_k9     600 HP /   90 poise  (elite)
 *   bathysphere_warden     450 HP /   80 poise  (elite)
 *   twin_relay_wardens     380 HP /   70 poise  (elite pair)
 *
 * The S8 directive's 600/800 poise numbers contradict the approved
 * in-repo canon; per the directive's own law (do not invent conflicting
 * numbers; the approved handoffs are bosses.json) the bosses.json values
 * STAY authoritative and the conflict is registered in the Master
 * Engineering Register awaiting the STRATA_COMBAT_DESIGN package owner.
 *
 * PHASES: the framework exposes a uniform phase model (health fractions)
 * for ANY boss + per-phase attack pools drawn from attacks.json
 * (actor mob:<KIND>) + mechanics notes from bosses.json. The bespoke,
 * verified boss machines (Valkor's phases/charge/slam/water-stun,
 * Bramble's grid-lighting counterplay, Ophir's drainage, Solis's mirror
 * reflection, Kiln Warden's slam) are NOT rewritten - they are the
 * authorities; this layer gives them shared phase thresholds, attack
 * pools for the combat-package movesets to slot into, and the victory/
 * defeat/reset behavior hooks that already exist (bossRisen, quests,
 * poi.ledger).
 *
 * TELEGRAPHS: Valkor's gantry slam and the Kiln Warden's crucible slam
 * now spawn TELEGRAPH DECAL volumes (damageAuthority=false) from their
 * attacks.json entries during their existing telegraph states - the
 * visible warning geometry is EXACTLY the live slam geometry (parity
 * law), while the proven damage path stays the single applier.
 */
public final class BossPhases {
   /** the four anchor bosses + Kiln Warden + the three elites (S8 set) */
   public static final String[] ANCHOR_BOSSES =
      {"bramble_sentinel", "valkor_iron_colossus", "ophir", "solis_zero"};
   public static final String[] ELITE_BOSSES =
      {"kiln_warden", "furnace_foreman_k9", "bathysphere_warden", "twin_relay_wardens"};

   /** a phase: entry health fraction, attack pool (attack ids), mechanics note */
   public static final class Phase {
      public final int index;
      public final double belowHealthFraction;
      public final List<String> attackIds;
      public final String note;

      Phase(int var0, double var1, List<String> var2, String var3) {
         this.index = var0;
         this.belowHealthFraction = var1;
         this.attackIds = var2;
         this.note = var3;
      }
   }

   public static final class Encounter {
      public final String id;
      public final String name;
      public final double health;
      public final double poise;
      public final String mechanics;
      public final int subpartCount;
      public final List<Phase> phases;

      Encounter(String var0, String var1, double var2, double var4, String var6, int var7, List<Phase> var8) {
         this.id = var0;
         this.name = var1;
         this.health = var2;
         this.poise = var4;
         this.mechanics = var6;
         this.subpartCount = var7;
         this.phases = var8;
      }

      /** the phase a boss is in at a given health fraction (the highest
       * phase whose threshold is met; phase 0 = full health) */
      public int phaseAt(double var0) {
         int var2 = 0;

         for (Phase var6 : this.phases) {
            if (var0 <= var6.belowHealthFraction) {
               var2 = Math.max(var2, var6.index);
            }
         }

         return var2;
      }

      /** the attack pool usable in a phase (phase pools are cumulative) */
      public List<String> poolFor(int var0) {
         List<String> var1 = new ArrayList<>();

         for (Phase var5 : this.phases) {
            if (var5.index <= var0) {
               var1.addAll(var5.attackIds);
            }
         }

         return var1;
      }
   }

   private static final Map<String, Encounter> ENCOUNTERS = new LinkedHashMap<>();
   private static volatile boolean loaded;

   private BossPhases() {
   }

   /** default phase model: phase 1 at 50% (Valkor's live threshold is
    * exactly maxHealth * 0.5 - the framework matches the machine).
    * kindName = the Mob.Kind name the attacks.json actor references. */
   private static List<Phase> defaultPhases(String var0) {
      List<Phase> var1 = new ArrayList<>();
      List<String> var2 = new ArrayList<>();

      for (AttackDefs.Def var6 : AttackDefs.forMob(var0)) {
         var2.add(var6.id);
      }

      var1.add(new Phase(0, 1.0, var2, "phase 1 (full health)"));
      var1.add(new Phase(1, 0.5, new ArrayList<>(), "phase 2 (<=50%: the live machines' threshold)"));
      return var1;
   }

   public static void load(Map<String, MobManager.BossDef> var0) {
      if (loaded) {
         return;
      }
      synchronized (BossPhases.class) {
         if (loaded) {
            return;
         }
         ENCOUNTERS.clear();

         for (Map.Entry<String, MobManager.BossDef> var2 : var0.entrySet()) {
            MobManager.BossDef var3 = var2.getValue();
            int var4 = 0;

            try {
               var4 = BossSubPart.defs(var3.id) != null ? BossSubPart.defs(var3.id).size() : 0;
            } catch (Exception var8) {
               var4 = 0;
            }

            ENCOUNTERS.put(var3.id, new Encounter(var3.id, var3.kind, (double)var3.health, (double)var3.poise,
               var3.kind, var4, defaultPhases(var3.kind)));
         }

         loaded = true;
      }
   }

   public static boolean loaded() {
      return loaded;
   }

   public static Encounter encounter(String var0) {
      return ENCOUNTERS.get(var0);
   }

   public static Map<String, Encounter> all() {
      return ENCOUNTERS;
   }

   /** the live canon table for the register/report - id, HP, poise, subparts */
   public static List<String> canonLines() {
      List<String> var0 = new ArrayList<>();

      for (Encounter var4 : ENCOUNTERS.values()) {
         var0.add(String.format("%-22s %6.0f HP %6.0f poise %d subparts  %s",
            var4.id, var4.health, var4.poise, var4.subpartCount, var4.mechanics));
      }

      return var0;
   }
}
