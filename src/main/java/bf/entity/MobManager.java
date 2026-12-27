package bf.entity;

import bf.game.Blocks;
import bf.game.GameState;
import bf.game.ItemRegistry;
import bf.game.LightLaw;
import bf.game.AttackDefs;
import bf.util.Rng;
import bf.world.World;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

public final class MobManager {
   /** R15 (S9): the live danger volumes (enemy/boss telegraphs + AOE +
    * hazards). One authoritative set, stepped at 20 TPS inside update(),
    * readable by the renderer for decals. */
   public final DangerVolume.Manager dangerVolumes = new DangerVolume.Manager();
   /** R15 (S8): the live boss slam decal volumes, keyed per boss instance */
   private final java.util.HashMap<String, DangerVolume> bossDecals = new java.util.HashMap<>();
   /** the World the update() loop is currently stepping (for decal audio) */
   private World worldRef;
   /** v5.9 pathing (mission B): the ONE time-budgeted A* instance - the
    *  per-tick deadline is enforced inside tryPlan, requests past the
    *  budget defer to the next tick (legacy steering meanwhile, never a
    *  block) and the cursor hands the grant window around fairly. */
   private final PathFinder pathFinder = new PathFinder();
   private int pathCursor;
   private int mgrTick;
   private long pathingNanos;

   {
      // R15 (S7): the enemy brain spawns its telegraph volumes through the
      // live manager - one authoritative volume set for the whole game
      EnemyBrain.spawner((var0, var1, var2, var3, var4, var5, var6) -> this.spawnVolume(var0, var1, var2, var3, var4, var5, var6));
   }
   /** V5.9: wildlife Gloom-Tide flee window - blocks wildlife respawn for 30 s
    * (600 ticks) after a tide ends; the flee itself triggers 10 s before the
    * wave (tidePhase 1, tideRemaining <= 200) in update(). */
   private int wildlifeReturnCd;
   private boolean wildlifeWasTide;
   public final List<Mob> mobs = new ArrayList<>();
   private final Rng rng;
   private int spawnCd = 40;
   public BiPredicate<Integer, Integer> hostileSpawnGate;
   public Consumer<Valkor> valkorDeathHook;
   public Consumer<IronColossus> colossusDeathHook;
   public Consumer<KilnWarden> kilnWardenDeathHook;
   public Consumer<Mob> bossDeathHook;
   private static final Map<String, MobManager.BossDef> BOSS_DEFS = loadBossDefs();

   // ------------------------------------------------------------------
   // v5.9 F3 entity stats (mission C): census snapshot refreshed at the END
   // of every update(); read by the debug overlay through statsLine().
   public int entTotal;
   public int entActive;
   public int entSuspended;
   public int entWildlife;
   public int entHostileMobs;
   public int entBosses;
   /** ms of A* planning spent this tick (budget 2.5 ms) */
   public float pathingMsLast;
   /** plans granted this tick (deferred requests are NOT counted) */
   public int pathPlans;
   /** mobs currently with stuckTicks > 0 / cumulative stuck resets */
   public int stuckNow;
   public int stuckTotal;

   /** R15 (S8): read access for the BossPhases data layer. */
   public static Map<String, MobManager.BossDef> bossDefMap() {
      return BOSS_DEFS;
   }
   private final ArrayList<MobManager.PendingSpawn> pendingSpawns = new ArrayList<>();

   public MobManager() {
      this(343789L);
   }

   public MobManager(long var1) {
      this.rng = new Rng(var1);
   }

   public Mob boss() {
      for (Mob var2 : this.mobs) {
         if (var2.boss) {
            return var2;
         }
      }

      return null;
   }

   public Valkor valkor() {
      for (Mob var2 : this.mobs) {
         if (var2 instanceof Valkor) {
            return (Valkor)var2;
         }
      }

      return null;
   }

   /** R36: the 4->16 m camera-event falloff (squared-distance in). Full
    *  weight inside 4 m, linear decay to zero at 16 m, hard zero beyond -
    *  pure static so the headless battery pins the curve at 4/8/16/32 m. */
   public static float cameraEventFalloff(double distSq) {
      if (distSq <= 16.0) return 1.0F;
      if (distSq >= 256.0) return 0.0F;
      double d = Math.sqrt(distSq);
      return (float) ((16.0 - d) / 12.0);
   }

   public static List<String> mobIds() {
      ArrayList var0 = new ArrayList();

      for (Mob.Kind var4 : Mob.Kind.values()) {
         var0.add(var4.name().toLowerCase());
      }

      return var0;
   }

   /** V5.9 CANON: 4 anchor bosses + kiln_warden, with the legacy duplicates
    * purged. "valkor" now resolves to the consolidated canon crucible gantry
    * (ValkorIronColossus); husk_king and iron_colossus are gone from every
    * spawn and boss table. */
   public static List<String> bossIds() {
      return List.of(
         "bramble_sentinel",
         "valkor",
         "valkor_iron_colossus",
         "valkor_boss",
         "ophir",
         "ophir_abyssal_leviathan",
         "solis_zero",
         "solis_zero_broken_relay",
         "kiln_warden"
      );
   }

   public static Mob.Kind resolveMobId(String var0) {
      String var1 = var0 == null ? "" : var0.trim().toLowerCase();

      for (Mob.Kind var5 : Mob.Kind.values()) {
         if (var5.name().toLowerCase().equals(var1)) {
            return var5;
         }
      }

      if (var1.equals("husk_king") || var1.equals("king")) {
         return Mob.Kind.HUSK_KING;
      } else {
         return var1.equals("colossus") ? Mob.Kind.IRON_COLOSSUS : null;
      }
   }

   public static boolean isBossId(String var0) {
      return resolveBossId(var0) != null;
   }

   public static Mob.Kind resolveBossId(String var0) {
      String var1 = var0 == null ? "" : var0.trim().toLowerCase();
      switch (var1) {
         // V5.9: husk_king and iron_colossus are PURGED (legacy v5.6
         // placeholders); "valkor" consolidates onto the canon crucible gantry.
         case "valkor":
         case "cold_forge":
            return Mob.Kind.VALKOR_IRON_COLOSSUS;
         case "kiln_warden":
            return Mob.Kind.KILN_WARDEN;
         case "valkor_iron_colossus":
         case "valkor_boss":
         case "valkor2":
            return Mob.Kind.VALKOR_IRON_COLOSSUS;
         case "ophir":
         case "ophir_abyssal_leviathan":
            return Mob.Kind.OPHIR_LEVIATHAN;
         case "solis_zero":
         case "solis_zero_broken_relay":
            return Mob.Kind.SOLIS_ZERO;
         case "bramble_sentinel":
         case "spillway_warden":
            return Mob.Kind.BRAMBLE_SENTINEL;
         // STRATA 1.0 PHASE 6 elites
         case "furnace_foreman_k9":
            return Mob.Kind.FURNACE_FOREMAN_K9;
         case "bathysphere_warden":
            return Mob.Kind.BATHYSPHERE_WARDEN;
         case "twin_relay_wardens":
            return Mob.Kind.TWIN_RELAY_WARDEN;
         default:
            return null;
      }
   }

   public static String bossModelKey(Mob.Kind var0) {
      return switch (var0) {
         case VALKOR -> "valkor";
         case IRON_COLOSSUS -> "iron_colossus";
         case KILN_WARDEN -> "kiln_warden";
         case VALKOR_IRON_COLOSSUS -> "valkor_iron_colossus";
         case OPHIR_LEVIATHAN -> "ophir_abyssal_leviathan";
         case SOLIS_ZERO -> "solis_zero_broken_relay";
         case BRAMBLE_SENTINEL -> "bramble_sentinel";
         default -> null;
      };
   }

   public Mob spawnMobById(String var1, World var2, double var3, double var5, double var7) {
      // v5.9 UNFREEZE (mission D): eggs/console/bench used to build a BARE Mob
      // for any kind - plain Mob is not a BoxmodelMob and matches no
      // MobRenderer case, so every boxmodel kind hatched INVISIBLE. Route
      // every spawn through the renderable factory instead; spawns.json-only
      // aliases (slag_lobber/cinder_scavenger/crusher_juggernaut) ride the
      // ambient table factory directly.
      if (SpawnTables.get().def(var1) != null) {
         Mob varTab = SpawnTables.get().create(var1, var3, var5, var7, this.rng);
         if (varTab != null) {
            this.mobs.add(varTab);
            System.out.println("[spawn] mob " + varTab.kind.name() + " (" + var1 + ") at " + (int)var3 + "," + (int)var5 + "," + (int)var7);
            return varTab;
         }
      }

      Mob.Kind var9 = resolveMobId(var1);
      if (var9 == null) {
         System.out.println("[spawn] UNKNOWN MOB ID '" + var1 + "' (known: " + mobIds() + ")");
         return null;
      } else {
         Mob var10 = this.createMob(var9, var3, var5, var7);
         this.mobs.add(var10);
         System.out.println("[spawn] mob " + var9.name() + " at " + (int)var3 + "," + (int)var5 + "," + (int)var7);
         return var10;
      }
   }

   /** the spawns.json id carrying this kind (prefers the kind-named entry) */
   private static String tableIdOf(Mob.Kind var0) {
      String var1 = var0.name().toLowerCase();
      SpawnTables.Def var3 = SpawnTables.get().def(var1);
      if (var3 != null && var3.kind == var0) {
         return var1;
      } else {
         for (SpawnTables.Def var5 : SpawnTables.get().defs().values()) {
            if (var5.kind == var0) {
               return var5.id;
            }
         }

         return null;
      }
   }

   /** STRATA 1.0 renderable mob factory: every kind resolves to a class the
    * renderer can draw - the bespoke subclass when one exists, the table
    * StrataMob for table kinds, else the hand-drawn plain Mob (HUSK, GRAZER,
    * CINDER, STALKER, HUSK_KING render through MobRenderer's quads). A bare
    * Mob never spawns for a boxmodel kind again. Bosses spawned through
    * spawnBossById keep their data-applied stats (this path uses the kind
    * canon defaults). */
   public Mob createMob(Mob.Kind var1, double var2, double var4, double var6) {
      switch (var1) {
         case GLOOM_STALKER:
            return new GloomStalker(var2, var4, var6, this.rng);
         case FERAL_AUTOMATON:
            return new FeralAutomaton(var2, var4, var6, this.rng);
         case CRITTER_45A1:
            return new Critter45a1(var2, var4, var6, this.rng);
         case MOSS_STALKER:
            return new MossStalker(var2, var4, var6, this.rng);
         case GLOOM_LURKER:
            return new GloomLurker(var2, var4, var6, this.rng);
         case SLAG_HOUND:
            return new SlagHound(var2, var4, var6, this.rng);
         case WELD_HOUND:
            return new WeldHound(var2, var4, var6, this.rng);
         case WILDLIFE_CINDER_BEETLE:
            return new Wildlife(var2, var4, var6, this.rng);
         case RUSTED_SCUTTLER:
         case CONDUIT_EEL:
         case PRESSURE_CRAB:
         case PRISM_WRAITH:
         case LOOM_KNIGHT:
         case MOSS_STAG:
         case LANTERN_RAY:
         case CLOUD_GLIDER: {
            String var8 = tableIdOf(var1);
            if (var8 != null) {
               Mob var9 = SpawnTables.get().create(var8, var2, var4, var6, this.rng);
               if (var9 != null) {
                  return var9;
               }
            }
            break;
         }
         case NPC:
            // egg NPC: a stand-in keeper with the shipped sluice-keeper rig
            return new NpcEntity("npc", "Wanderer", "npc_sluice_keeper", 1.0F, var2, var4, var6, 0, this.rng);
         case VALKOR:
            return new Valkor(var2, var4, var6);
         case IRON_COLOSSUS:
            return new IronColossus(var2, var4, var6, this.rng);
         case KILN_WARDEN:
            return new KilnWarden(var2, var4, var6, this.rng);
         case VALKOR_IRON_COLOSSUS:
            return new ValkorIronColossus(var2, var4, var6, this.rng);
         case OPHIR_LEVIATHAN:
            return new OphirAbyssalLeviathan(var2, var4, var6, this.rng);
         case SOLIS_ZERO:
            return new SolisZeroBrokenRelay(var2, var4, var6, this.rng);
         case BRAMBLE_SENTINEL:
            return new BrambleSentinel(var2, var4, var6, this.rng);
         case FURNACE_FOREMAN_K9:
            return new EliteMob("furnace_foreman_k9", eliteModel("furnace_foreman_k9", "foundry_furnace_lord"), 1.0F, var2, var4, var6, this.rng);
         case BATHYSPHERE_WARDEN:
            return new EliteMob("bathysphere_warden", eliteModel("bathysphere_warden", "pressure_crab"), 1.25F, var2, var4, var6, this.rng);
         case TWIN_RELAY_WARDEN:
            return new EliteMob("twin_relay_wardens", eliteModel("twin_relay_wardens", "gloom_lurker_299f"), 1.25F, var2, var4, var6, this.rng);
         default:
            // HUSK, GRAZER, CINDER, STALKER, HUSK_KING: the hand-drawn quads
            return new Mob(var1, var2, var4, var6, this.rng);
      }

      return new Mob(var1, var2, var4, var6, this.rng);
   }

   public Mob spawnBossById(String var1, World var2, double var3, double var5, double var7) {
      Mob.Kind var9 = resolveBossId(var1);
      if (var9 == null) {
         System.out.println("[spawn] UNKNOWN BOSS ID '" + var1 + "' (known: " + bossIds() + ")");
         return null;
      } else {
         Object var10 = switch (var9) {
            case VALKOR -> new Valkor(var3, var5, var7);
            case IRON_COLOSSUS -> new IronColossus(var3, var5, var7, this.rng);
            case KILN_WARDEN -> new KilnWarden(var3, var5, var7, this.rng);
            case VALKOR_IRON_COLOSSUS -> new ValkorIronColossus(var3, var5, var7, this.rng);
            case OPHIR_LEVIATHAN -> new OphirAbyssalLeviathan(var3, var5, var7, this.rng);
            case SOLIS_ZERO -> new SolisZeroBrokenRelay(var3, var5, var7, this.rng);
            case BRAMBLE_SENTINEL -> new BrambleSentinel(var3, var5, var7, this.rng);
            // STRATA 1.0 PHASE 6 elites (rig + scale from the bosses.json entry)
            case FURNACE_FOREMAN_K9 -> new EliteMob("furnace_foreman_k9", eliteModel(var1, "foundry_furnace_lord"), 1.0F, var3, var5, var7, this.rng);
            case BATHYSPHERE_WARDEN -> new EliteMob("bathysphere_warden", eliteModel(var1, "pressure_crab"), 1.25F, var3, var5, var7, this.rng);
            case TWIN_RELAY_WARDEN -> new EliteMob("twin_relay_wardens", eliteModel(var1, "gloom_lurker_299f"), 1.25F, var3, var5, var7, this.rng);
            case HUSK_KING -> new Mob(Mob.Kind.HUSK_KING, var3, var5, var7, this.rng);
            default -> null;
         };
         if (var10 == null) {
            System.out.println("[spawn] boss kind " + var9 + " is not a boss");
            return null;
         } else {
            MobManager.BossDef var11 = bossDef(var1);
            if (var11 != null) {
               if (var11.health > 0) {
                  ((Mob)var10).maxHealth = (float)var11.health;
                  ((Mob)var10).health = (float)var11.health;
               }

               if (var11.damage > 0) {
                  ((Mob)var10).damage = var11.damage;
               }

               if (var11.poise > 0) {
                  ((Mob)var10).maxPoise = (float)var11.poise;
               }

               if (var11.kbResist >= 0.0F) {
                  ((Mob)var10).knockbackResist = Math.min(0.99F, var11.kbResist);
               }

               ((Mob)var10).health = Math.min(((Mob)var10).health, ((Mob)var10).maxHealth);
            }

            this.mobs.add((Mob)var10);
            // STRATA 1.0 PHASE 6: the Twin Relay Wardens arrive as a linked pair
            if (var10 instanceof EliteMob varEl && eliteIsTwin(var1)) {
               EliteMob varTwin = new EliteMob("twin_relay_wardens", eliteModel(var1, "gloom_lurker_299f"), eliteScale(var1, 1.25F), var3 + 2.5, var5, var7 + 1.5, this.rng);
               EliteMob.TwinLink varLink = new EliteMob.TwinLink();
               varLink.a = varEl;
               varLink.b = varTwin;
               varEl.twin = varLink;
               varTwin.twin = varLink;
               if (var11 != null) {
                  if (var11.health > 0) {
                     varTwin.maxHealth = (float)var11.health;
                     varTwin.health = (float)var11.health;
                  }

                  if (var11.damage > 0) {
                     varTwin.damage = var11.damage;
                  }
               }

               this.mobs.add(varTwin);
            }
            String var12 = bossModelKey(var9);
            System.out
               .println(
                  "[spawn] boss "
                     + var9.name()
                     + " at "
                     + (int)var3
                     + ","
                     + (int)var5
                     + ","
                     + (int)var7
                     + (var11 != null ? " (data=bosses.json hp=" + (int)((Mob)var10).maxHealth + ")" : "")
                     + (var12 != null ? " (rig " + var12 + " bound=" + BoxmodelMob.bindOk(var12) + ")" : "")
               );
            return (Mob)var10;
         }
      }
   }

   private static Map<String, MobManager.BossDef> loadBossDefs() {
      HashMap var0 = new HashMap();

      try {
         HashMap var12;
         try (InputStream var1 = MobManager.class.getResourceAsStream("/worldgen/bosses.json")) {
            if (var1 != null) {
               JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

               for (JsonElement var4 : var2.getAsJsonArray("bosses")) {
                  JsonObject var5 = var4.getAsJsonObject();
                  ArrayList var6 = new ArrayList();
                  if (var5.has("aliases")) {
                     for (JsonElement var8 : var5.getAsJsonArray("aliases")) {
                        var6.add(var8.getAsString());
                     }
                  }

                  var0.put(
                     var5.get("id").getAsString(),
                     new MobManager.BossDef(
                        var5.get("id").getAsString(),
                        var5.has("kind") ? var5.get("kind").getAsString() : "",
                        var6,
                        var5.has("health") ? var5.get("health").getAsInt() : 0,
                        var5.has("damage") ? var5.get("damage").getAsInt() : 0,
                        var5.has("poise") ? var5.get("poise").getAsInt() : 0,
                        var5.has("knockbackResist") ? var5.get("knockbackResist").getAsFloat() : -1.0F,
                        var5.has("model") ? var5.get("model").getAsString() : null,
                        var5.has("modelFallback") ? var5.get("modelFallback").getAsString() : null,
                        var5.has("renderScale") ? var5.get("renderScale").getAsFloat() : 1.0F,
                        var5.has("twin") && var5.get("twin").getAsBoolean()
                     )
                  );
               }

               System.out.println("[spawn] boss catalog loaded: " + var0.size() + " defs (worldgen/bosses.json)");
               return var0;
            }

            var12 = var0;
         }

         return var12;
      } catch (Exception var11) {
         System.err.println("[spawn] boss catalog unavailable (code defaults stand): " + var11);
         return var0;
      }
   }

   public static MobManager.BossDef bossDef(String var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.toLowerCase();
         MobManager.BossDef var2 = BOSS_DEFS.get(var1);
         if (var2 != null) {
            return var2;
         } else {
            for (MobManager.BossDef var4 : BOSS_DEFS.values()) {
               if (var4.aliases.contains(var1) || var4.kind.equals(var1)) {
                  return var4;
               }
            }

            return null;
         }
      }
   }

   public static int bossCatalogSize() {
      return BOSS_DEFS.size();
   }

   /** STRATA 1.0 PHASE 6: elite rig resolution (own key if shipped, fallback
    * otherwise; swap-in later needs zero code change). */
   private static String eliteModel(String var0, String var1) {
      MobManager.BossDef var2 = bossDef(var0);
      return var2 != null && var2.model != null ? var2.model : var1;
   }

   private static float eliteScale(String var0, float var1) {
      MobManager.BossDef var2 = bossDef(var0);
      return var2 != null && var2.renderScale > 0.0F ? var2.renderScale : var1;
   }

   private static boolean eliteIsTwin(String var0) {
      MobManager.BossDef var2 = bossDef(var0);
      return var2 != null && var2.twin;
   }

   public void update(World var1, Player var2, boolean var3) {
      this.update(var1, var2, var3, null);
   }

   /** v5.9 unfreeze: chunk-edge suspension check. A mob deep inside its own
    * chunk ticks normally (battery canon: g2.4/slam tests run deliberately
    * thin worlds); one whose 3-block corner samples reach into unloaded
    * space freezes safely instead of grinding the isSolidAt wall at the
    * loaded-space boundary. Re-checked every 10 ticks per mob (4 lookups). */
   private boolean suspendCheck(World var1, Mob var2) {
      int var3 = (int)Math.floor(var2.x);
      int var4 = (int)Math.floor(var2.z);
      return !var1.isLoaded(var3 - 3, var4 - 3)
         || !var1.isLoaded(var3 + 3, var4 - 3)
         || !var1.isLoaded(var3 - 3, var4 + 3)
         || !var1.isLoaded(var3 + 3, var4 + 3);
   }

   public void update(World var1, Player var2, boolean var3, GameState var4) {
      // R15 (S9): advance every danger volume on the authoritative clock;
      // active samples test the live player state so dodgeability is
      // evaluated against the ACTUAL collision window
      this.worldRef = var1;
      this.mgrTick++;
      this.stepDangerVolumes(var1, var2, var4, 50.0);
      // ------------------------------------------------------------------
      // v5.9 pathing (mission B): the per-tick AI budget. Every hostile mob
      // in range may request one plan; grants are handed out in round-robin
      // order while the shared 2.5 ms deadline holds, then the REST DEFER to
      // the next tick - a deferred mob keeps the verified legacy direct
      // chase, so pathing can never block or stall the sim tick.
      this.pathingNanos = 0L;
      this.pathPlans = 0;
      long varAiDeadline = System.nanoTime() + 2_500_000L;
      int varMobN = this.mobs.size();
      if (varMobN > 0 && this.pathCursor >= varMobN) {
         this.pathCursor = 0;
      }

      for (int varI = 0; varI < varMobN; varI++) {
         Mob varM = this.mobs.get(this.pathCursor + varI >= varMobN ? this.pathCursor + varI - varMobN : this.pathCursor + varI);
         if (varM.repathCd > 0) {
            varM.repathCd--;
         }

         if (varM.dead || varM.isSuspended || varM.boss || !varM.hostile()) {
            continue;
         }

         double varDx = var2.x - varM.x;
         double varDz = var2.z - varM.z;
         if (varDx * varDx + varDz * varDz > 576.0) {
            continue;
         }

         boolean varNeed = varM.stuckTicks >= 5 || varM.pathX == null || varM.pathIdx >= varM.pathLen
            || (varM.pathEndX - var2.x) * (varM.pathEndX - var2.x) + (varM.pathEndZ - var2.z) * (varM.pathEndZ - var2.z) > 9.0;
         if (!varNeed || varM.repathCd > 0) {
            continue;
         }

         if (System.nanoTime() >= varAiDeadline) {
            break;
         }

         this.pathFinder.tryPlan(var1, varM, var2.x, var2.y, var2.z, varAiDeadline);
         this.pathingNanos += this.pathFinder.lastPlanNanos;
         this.pathPlans++;
         varM.repathCd = 30;
      }

      if (varMobN > 0) {
         this.pathCursor = this.pathCursor + 1 >= varMobN ? 0 : this.pathCursor + 1;
      }

      this.pathingMsLast = (float)((double)this.pathingNanos / 1_000_000.0);
      boolean var5 = !var2.isCreative();
      Iterator var6 = this.mobs.iterator();

      while (var6.hasNext()) {
         Mob var7 = (Mob)var6.next();
         var7.playerVulnerable = var5;
         if (var7.errLogCd > 0) {
            var7.errLogCd--;
         }

         // v5.9 unfreeze: chunk-boundary suspension - cached per mob and
         // re-checked every 10 ticks; suspended mobs keep their list slot
         // and their state, they just do not tick (no physics, no AI).
         if (this.mgrTick - var7.suspendCheckTick >= 10) {
            var7.suspendCheckTick = this.mgrTick;
            var7.isSuspended = this.suspendCheck(var1, var7);
         }

         if (var7.isSuspended) {
            continue;
         }

         // v5.9 UNFREEZE: per-mob exception fence. One throwing mob used to
         // abort the WHOLE synchronous pass every tick, freezing every mob
         // after it in the list. Now the throw is contained: rate-limited
         // log, strike on the mob, and eviction at 3 strikes so a
         // persistent offender cannot wedge the pass forever.
         try {
         // v5.8 EYES: track the player only while actually nearby (~1.2x the
         // 40 m aggro radius). playerSeen used to latch TRUE on the first tick
         // and was NEVER cleared, so every boss head/eye bone stared at the
         // player through walls from any distance, even while idle.
         double var9e = var2.x - var7.x;
         double var11e = var2.y - var7.y;
         double var13e = var2.z - var7.z;
         if (var9e * var9e + var11e * var11e + var13e * var13e <= 2304.0) {
            var7.seePlayer(var2.x, var2.y, var2.z);
         } else {
            var7.playerSeen = false;
         }

         var7.mobTick(var1, var2.x, var2.y, var2.z, !var3);
         LightLaw.applyGloomBurn(var1, var7);
         // R18 W3: drain the presentation-cue mailbox — clip sfx/camera
         // events (BoxmodelMob cosmetic lane) + boss windup roars queued by
         // the bespoke machines. One cue + one trauma per mob per tick.
         if (var7.pendingCue != null) {
            String cue = var7.pendingCue;
            var7.pendingCue = null;
            if (var4 != null) {
               var4.audio.play(var1, cue, var7.x, var7.y + 1.5, var7.z, var7.pendingCueGain);
            }
         }
         if (var7.pendingTrauma > 0.0F) {
            if (var4 != null) {
               // R36 (the 'keeps shaking' report): mob boxmodel clips author
               // "camera" events on LOOPING patrol/chase clips (every footstep,
               // strength ~0.3) and this lane forwarded them straight into the
               // player camera with NO distance law - any walking mob in view
               // distance pinned the trauma spring at 0.2-0.5 forever, i.e. a
               // CONTINUOUS idle shake. The feedback now follows the same
               // 4->16 m falloff as CombatFx.addTraumaAt: full weight inside
               // 4 m (a crusher next to you still rumbles), linear to zero at
               // 16 m, hard zero beyond. Trauma decays at 1.55/s, so even a
               // patrol loop at 8 m now settles under the perceptual floor.
               double varTdX = var2.x - var7.x;
               double varTdY = var2.y - var7.y;
               double varTdZ = var2.z - var7.z;
               float varFall = cameraEventFalloff(varTdX * varTdX + varTdY * varTdY + varTdZ * varTdZ);
               if (varFall > 0.0F) {
                  var4.fx.addTrauma(var7.pendingTrauma * varFall);
               }
            }
            var7.pendingTrauma = 0.0F;
         }
         // STRATA 1.0 PHASE 4: conduit_eel arc discharge - queued by the mob
         // when it shares water with the player, resolved here with the
         // player reference the mob never had.
         if (var7 instanceof StrataMob var7s && var7s.pendingArc > 0.0F) {
            float var9a = var7s.pendingArc;
            var7s.pendingArc = 0.0F;
            double var9x = var2.x - var7s.x;
            double var9z = var2.z - var7s.z;
            int var9px = (int)Math.floor(var2.x);
            int var9py = (int)Math.floor(var2.y + 0.3);
            int var9pz = (int)Math.floor(var2.z);
            if (var9x * var9x + var9z * var9z < 16.0 && var1.getBlock(var9px, var9py, var9pz) == 9) {
               this.playerHit(var2, var7s, (int)var9a, "Arc discharge from a conduit eel", var4);
               if (var4 != null) {
                  var4.toast("ARC DISCHARGE - THE POOL LIGHTS UP");
               }
            }
         }

         // R15 (S8): the legacy boss slams gain geometry-exact TELEGRAPH
         // DECALS (damageAuthority=false - the proven damage path below
         // stays the single applier; the decal never applies anything).
         // R18 W3: every anchor boss + elite now has telegraph decals + a
         // kind-specific roar (the amber flip == the parry window).
         if (var7 instanceof Valkor var8v) {
            this.bossSlamDecal(var8v, var8v.telegraph, "valkor_gantry_slam", var4);
         } else if (var7 instanceof KilnWarden var8k) {
            this.bossSlamDecal(var8k, var8k.telegraphing(), "kiln_warden_crucible_slam", var4);
         } else if (var7 instanceof BrambleSentinel var8b) {
            this.bossSlamDecal(var8b, var8b.telegraphActive, var8b.decalAttackId(), var4);
         } else if (var7 instanceof OphirAbyssalLeviathan var8o) {
            this.bossSlamDecal(var8o, var8o.attackT > 4, var8o.attackState == 1 ? "ophir_jaw_snap" : "ophir_capacitor_surge", var4);
         } else if (var7 instanceof SolisZeroBrokenRelay var8s) {
            this.bossSlamDecal(var8s, var8s.attackT > 4, var8s.attackState == 1 ? "solis_mirror_beam_sweep" : "solis_petal_shatter_ring", var4);
         } else if (var7 instanceof EliteMob var8e) {
            this.bossSlamDecal(var8e, var8e.telegraphActive, var8e.decalAttackId(), var4);
         }

         // R18 W3: the Bramble Sentinel's bespoke three-move set lands here
         // (same contract as Valkor/Ophir/Solis: geometry from attacks.json,
         // damage through the canonical playerHit path).
         if (var7 instanceof BrambleSentinel varB && varB.attackLanded) {
            varB.attackLanded = false;
            double bdx = var2.x - varB.x;
            double bdz = var2.z - varB.z;
            double bd2 = bdx * bdx + bdz * bdz;
            double bReach = varB.attackState == 1 ? 3.4 : (varB.attackState == 2 ? 4.6 : 6.0);
            int bDmg = varB.attackState == 1
               ? Math.round((float)varB.damage * 2.0F)
               : (varB.attackState == 2 ? Math.round((float)varB.damage) : Math.round((float)varB.damage * 1.4F));
            String bMsg = varB.attackState == 1
               ? "Flattened by the Bramble Sentinel's floodgate slam"
               : (varB.attackState == 2 ? "Lashed by the Sentinel's vine whip" : "Caught in the root burst");
            if (bd2 < bReach * bReach && this.playerHit(var2, varB, bDmg, bMsg, var4)) {
               double bN = Math.max(0.01, Math.sqrt(bd2));
               var2.vx += bdx / bN * (varB.attackState == 1 ? 0.65 : 0.4);
               var2.vz += bdz / bN * (varB.attackState == 1 ? 0.65 : 0.4);
               if (var4 != null) {
                  var4.fx.onDamaged(varB.x, varB.z, var2.x, var2.z);
                  var4.fx.applyStun(varB.attackState == 1 ? 0.45F : 0.25F);
               }
            }
         }

         // R18 W3: the elites could NEVER attack before this round — the
         // bespoke windup/land machine (mirrored from the anchor bosses)
         // resolves here per elite kind.
         if (var7 instanceof EliteMob varE && varE.attackLanded) {
            varE.attackLanded = false;
            double edx = var2.x - varE.x;
            double edz = var2.z - varE.z;
            double ed2 = edx * edx + edz * edz;
            EliteMob el = varE;
            double eReach = el.closeReach();
            int eDmg;
            String eMsg;
            boolean close;
            if (el.attackState == 2) {
               eReach = el.closeReach();
               eDmg = Math.round((float)el.damage * (el.enraged ? 1.5F : 1.0F));
               eMsg = el.eliteCloseMsg();
               close = true;
            } else {
               eReach = el.rangedReach();
               eDmg = Math.round((float)el.damage * 0.8F * (el.enraged ? 1.5F : 1.0F));
               eMsg = el.eliteRangedMsg();
               close = false;
            }
            if (ed2 < eReach * eReach && this.playerHit(var2, el, eDmg, eMsg, var4)) {
               double eN = Math.max(0.01, Math.sqrt(ed2));
               var2.vx += edx / eN * (close ? 0.55 : 0.3);
               var2.vz += edz / eN * (close ? 0.55 : 0.3);
               if (var4 != null) {
                  var4.fx.onDamaged(el.x, el.z, var2.x, var2.z);
                  if (close) {
                     var4.fx.applyStun(0.3F);
                  }
                  if ("twin_relay_wardens".equals(el.eliteId) && el.attackState == 1) {
                     var4.fx.applyBlind(0.3F);
                  }
               }
            }
         }

         if (var7 instanceof Valkor var8 && var8.slammedThisTick) {
            double var9 = var2.x - var8.x;
            double var11 = var2.z - var8.z;
            double var13 = var2.y - var8.y;
            if (var2.onGround
               && var9 * var9 + var11 * var11 < 25.0
               && Math.abs(var13) < 4.0
               && this.playerHit(var2, var8, var8.slamDamage(), "Slammed by Valkor, the Cold Forge", var4)) {
               double var15 = Math.max(0.01, Math.sqrt(var9 * var9 + var11 * var11));
               var2.vx += var9 / var15 * 0.75;
               var2.vz += var11 / var15 * 0.75;
               var2.vy = Math.max(var2.vy, 0.42);
               if (var4 != null) {
                  var4.fx.onDamaged(var8.x, var8.z, var2.x, var2.z);
                  var4.fx.applyStun(0.5F);
               }
            }
         }

         if (var7 instanceof KilnWarden var31 && var31.slammedThisTick) {
            double var37 = var2.x - var31.x;
            double var45 = var2.z - var31.z;
            double var51 = var2.y - var31.y;
            if (var2.onGround
               && var37 * var37 + var45 * var45 < 9.0
               && Math.abs(var51) < 3.0
               && this.playerHit(var2, var31, var31.slamDamage(), "Crushed by the Kiln Warden's slam", var4)) {
               double var57 = Math.max(0.01, Math.sqrt(var37 * var37 + var45 * var45));
               var2.vx += var37 / var57 * 0.6;
               var2.vz += var45 / var57 * 0.6;
               var2.vy = Math.max(var2.vy, 0.34);
               if (var4 != null) {
                  var4.fx.onDamaged(var31.x, var31.z, var2.x, var2.z);
                  var4.fx.applyStun(0.45F);
               }
            }
         }

         if (var7 instanceof ValkorIronColossus var32 && var32.attackLanded) {
            var32.attackLanded = false;
            if (var32.attackState == 1) {
               double var38 = var2.x - var32.x;
               double var46 = var2.z - var32.z;
               if (var38 * var38 + var46 * var46 < 20.25
                  && this.playerHit(var2, var32, var32.sweepDamage(), "Hook-swept by Valkor, the Iron Colossus", var4)
                  && var4 != null) {
                  double var52 = Math.max(0.01, Math.sqrt(var38 * var38 + var46 * var46));
                  var2.vx += var38 / var52 * 0.55;
                  var2.vz += var46 / var52 * 0.55;
                  var4.fx.applyStun(0.4F);
               }
            } else if (this.playerHit(var2, var32, var32.pourDamage(), "Scalded by the Iron Colossus' molten pour", var4) && var4 != null) {
               var4.fx.applyBlind(0.3F);
            }
         }

         if (var7 instanceof OphirAbyssalLeviathan var33 && var33.attackLanded) {
            var33.attackLanded = false;
            double var39 = var2.x - var33.x;
            double var47 = var2.z - var33.z;
            if (var39 * var39 + var47 * var47 < (var33.attackState == 1 ? 3.5 : 2.5) * (var33.attackState == 1 ? 3.5 : 2.5)
               && this.playerHit(
                  var2,
                  var33,
                  var33.attackState == 1 ? var33.snapDamage() : var33.surgeDamage(),
                  var33.attackState == 1 ? "Bitten clean through by Ophir, the Abyssal Leviathan" : "Surged through by the Abyssal Leviathan",
                  var4
               )
               && var4 != null) {
               double var53 = Math.max(0.01, Math.sqrt(var39 * var39 + var47 * var47));
               var2.vx += var39 / var53 * 0.5;
               var2.vz += var47 / var53 * 0.5;
               var4.fx.applyStun(0.35F);
            }
         }

         if (var7 instanceof SolisZeroBrokenRelay var34 && var34.attackLanded) {
            var34.attackLanded = false;
            double var40 = var2.x - var34.x;
            double var48 = var2.z - var34.z;
            // STRATA 1.0 PHASE 6: her split beam, caught by a mirror panel
            // (185/232), reflects back and shatters one of her 12 petals -
            // and every aligned mirror advances poi.mirrors_aligned (M10).
            if (var34.attackState == 1
               && BossSubPart.reflectMirrorBeam(var1, var34, var2.x, var2.y, var2.z, var4 != null ? var4.ledger : null)
               && var4 != null) {
               var4.toast("MIRROR ALIGNED - A PETAL SHATTERS (" + BossSubPart.liveCount(var34) + " LEFT)");
            }

            double var54 = var34.attackState == 1 ? 18.0 : 3.0;
            if (var40 * var40 + var48 * var48 < var54 * var54
               && this.playerHit(
                  var2,
                  var34,
                  var34.attackState == 1 ? var34.splitDamage() : var34.overloadDamage(),
                  var34.attackState == 1 ? "Split by Solis Zero's broken sun" : "Overloaded by the Broken Relay",
                  var4
               )
               && var4 != null) {
               var4.fx.applyBlind(0.45F);
               var4.fx.applyStun(0.3F);
            }
         }

         int var35 = var7.tryAttack(var2.x, var2.y, var2.z);
         // v5.6.1: difficulty scales melee damage (easy 0.7x, hard 1.4x)
         var35 = Math.max(0, Math.round((float)var35 * var1.hostileDamageMult()));
         if (var35 > 0
            && this.playerHit(
               var2,
               var7,
               var35,
               var7.kind == Mob.Kind.HUSK_KING
                  ? "Crushed by the Husk King"
                  : (
                     var7.kind == Mob.Kind.VALKOR
                        ? "Gored by Valkor, the Cold Forge"
                        : (
                           var7.kind == Mob.Kind.CINDER
                              ? "Burned by a Cinder"
                              : (
                                 var7.kind == Mob.Kind.STALKER
                                    ? "Cut down by a Stalker"
                                    : (
                                       var7.kind == Mob.Kind.GLOOM_STALKER
                                          ? "Slain by a Gloom Stalker"
                                          : (
                                             var7.kind == Mob.Kind.IRON_COLOSSUS
                                                ? "Flattened by the Iron Colossus"
                                                : (
                                                   var7.kind == Mob.Kind.VALKOR_IRON_COLOSSUS
                                                      ? "Crushed by Valkor, the Iron Colossus"
                                                      : (
                                                         var7.kind == Mob.Kind.OPHIR_LEVIATHAN
                                                            ? "Drowned by Ophir, the Abyssal Leviathan"
                                                            : (
                                                               var7.kind == Mob.Kind.SOLIS_ZERO
                                                                  ? "Unmade by Solis Zero, the Broken Relay"
                                                                  : (
                                                                     var7.kind == Mob.Kind.FERAL_AUTOMATON
                                                                        ? "Welded apart by a Feral Automaton"
                                                                        : (
                                                                           var7.kind == Mob.Kind.MOSS_STALKER
                                                                              ? "Ambushed by a Moss Stalker"
                                                                              : (
                                                                                 var7.kind == Mob.Kind.GLOOM_LURKER
                                                                                    ? "Carved by a Gloom Lurker"
                                                                                    : (
                                                                                       var7.kind == Mob.Kind.SLAG_HOUND
                                                                                          ? "Run down by a Slag Hound"
                                                                                          : (
                                                                                             var7.kind == Mob.Kind.KILN_WARDEN
                                                                                                ? "Flattened by the Kiln Warden"
                                                                                                : "Slain by a Husk"
                                                                                          )
                                                                                    )
                                                                              )
                                                                        )
                                                                  )
                                                            )
                                                      )
                                                )
                                          )
                                    )
                              )
                        )
                  ),
               var4
            )) {
            if (var4 != null) {
               var4.fx.onDamaged(var7.x, var7.z, var2.x, var2.z);
               if (var7.kind == Mob.Kind.CINDER) {
                  var4.fx.applyBlind(0.35F);
               }

               if (var7.kind == Mob.Kind.HUSK_KING) {
                  var4.fx.applyStun(0.35F);
               }

               if (var7.kind == Mob.Kind.VALKOR) {
                  var4.fx.applyStun(0.35F);
               }
            }

            double var41 = var2.x - var7.x;
            double var49 = var2.z - var7.z;
            double var55 = Math.max(0.01, Math.sqrt(var41 * var41 + var49 * var49));
            double var58 = var7.kind == Mob.Kind.HUSK_KING ? 0.55 : 0.3;
            var2.vx += var41 / var55 * var58;
            var2.vz += var49 / var55 * var58;
            var2.vy = Math.max(var2.vy, var7.kind == Mob.Kind.HUSK_KING ? 0.34 : 0.18);
         }

         if (var7.dead) {
            if (var7 instanceof Valkor var42 && !var42.lootDropped && this.valkorDeathHook != null) {
               this.valkorDeathHook.accept(var42);
            }

            if (var7 instanceof IronColossus var43 && !var43.lootDropped && this.colossusDeathHook != null) {
               this.colossusDeathHook.accept(var43);
            }

            if (var7 instanceof KilnWarden var43k && !var43k.lootDropped && this.kilnWardenDeathHook != null) {
               this.kilnWardenDeathHook.accept(var43k);
            }

            if (var7.boss
               && !(var7 instanceof Valkor)
               && !(var7 instanceof IronColossus)
               && !(var7 instanceof KilnWarden)
               && !var7.lootDropped
               && this.bossDeathHook != null) {
               this.bossDeathHook.accept(var7);
            }

            this.retireVolumes(var7);
            var6.remove();
         }
         } catch (Throwable varTick) {
            // v5.9 UNFREEZE: the throw is fenced - the pass continues with
            // the next mob. One log line per mob per minute, a strike per
            // throw, eviction at 3 strikes (dead offenders leave at once).
            var7.strikes++;
            if (var7.errLogCd <= 0) {
               var7.errLogCd = 1200;
               System.err.println("[mobs] tick error on " + var7.kind + " #" + System.identityHashCode(var7) + ": " + varTick);
            }

            if (var7.dead || var7.strikes >= 3) {
               this.retireVolumes(var7);
               var6.remove();
            }
         }
      }

      // v5.6.1: /difficulty peaceful - existing hostiles quietly leave (bosses stay)
      if (bf.game.GameState.difficulty == 0) {
         Iterator<Mob> varPeace = this.mobs.iterator();
         while (varPeace.hasNext()) {
            Mob varPeaceMob = varPeace.next();
            if (!varPeaceMob.boss && varPeaceMob.hostile()) {
               EnemyBrain.cancelTelegraph(varPeaceMob);
               this.retireVolumes(varPeaceMob);
               varPeace.remove();
            }
         }
      }

      for (int var27 = this.pendingSpawns.size() - 1; var27 >= 0; var27--) {
         MobManager.PendingSpawn var29 = this.pendingSpawns.get(var27);
         if (var29.ticksLeft() <= 1) {
            // STRATA 1.0 PHASE 4: every released table mob can materialize
            // from a deferred dark spawn, not just the gloom lurker.
            Mob var29m = SpawnTables.get().create(var29.kind(), var29.x(), var29.y(), var29.z(), this.rng);
            if (var29m != null) {
               this.mobs.add(var29m);
            }

            this.pendingSpawns.remove(var27);
         } else {
            this.pendingSpawns.set(var27, new MobManager.PendingSpawn(var29.kind(), var29.x(), var29.y(), var29.z(), var29.ticksLeft() - 1));
         }
      }

      if (--this.spawnCd <= 0) {
         this.spawnCd = 40 + this.rng.nextInt(50);
         // v5.6.1: /difficulty peaceful - no ambient hostile spawns at all
         if (bf.game.GameState.difficulty > 0) {
         int var28 = 0;
         int var30 = 0;
         int var36 = 0;
         int var44 = 0;
         int var10 = 0;
         int var50 = 0;
         int var12 = 0;
         int var56 = 0;
         int var14 = 0;
         int var59 = 0;
         int var16 = 0;
         int var17 = 0;

         for (Mob var19 : this.mobs) {
            switch (var19.kind) {
               case IRON_COLOSSUS:
                  var50++;
                  break;
               case KILN_WARDEN:
                  var17++;
               case VALKOR_IRON_COLOSSUS:
               case OPHIR_LEVIATHAN:
               case SOLIS_ZERO:
               case BRAMBLE_SENTINEL:
               case HUSK_KING:
               default:
                  break;
               case HUSK:
                  var28++;
                  break;
               case GRAZER:
                  var30++;
                  break;
               case CINDER:
                  var36++;
                  break;
               case STALKER:
                  var44++;
                  break;
               case GLOOM_STALKER:
                  var10++;
                  break;
               case FERAL_AUTOMATON:
                  var12++;
                  break;
               case CRITTER_45A1:
                  var56++;
                  break;
               case MOSS_STALKER:
                  var14++;
                  break;
               case GLOOM_LURKER:
                  var59++;
                  break;
               case SLAG_HOUND:
                  var16++;
            }
         }

         if (var16 >= 2) {
            for (Mob var20 : this.mobs) {
               if (var20 instanceof SlagHound var60) {
                  var60.packRush = true;
               }
            }
         }

         if (var3 || var1.gen.getStratumAt((int)var2.x, (int)var2.z) >= 2) {
            double[] var63 = this.findSpot(var1, var2, 12, 26);
            if (var63 != null) {
               int var76 = var1.gen.getStratumAt((int)var63[0], (int)var63[2]);

               // STRATA 1.0 PHASE 4: the per-stratum roster is data-driven
               // (worldgen/spawns.json): S1 moss_stalker + weld_hound, S2
               // slag_hound packs (+ scuttler near cables + kiln_warden block
               // below), S3 conduit_eel/pressure_crab, S4 loom_knight/
               // prism_wraith. Rigs resolve through the DesignBridge fallback
               // chain; deferred entries never spawn. Real subclasses spawn
               // (never plain Mob) so every ambient renders.
               java.util.List<String> var82 = SpawnTables.get().base(var76);

               for (int var21t = 0; var21t < 4 && !var82.isEmpty(); var21t++) {
                  String var82s = var82.get(this.rng.nextInt(var82.size()));
                  if (SpawnTables.get().count(this.mobs, var82s) < SpawnTables.get().capBasePerKind) {
                     Mob var23 = SpawnTables.get().create(var82s, var63[0], var63[1], var63[2], this.rng);
                     if (var23 != null) {
                        this.mobs.add(var23);
                        break;
                     }
                  }
               }
            }
         }

         // STRATA 1.0 PHASE 4 wildlife (flee 10 s before the Gloom Tide,
         // return 30 s after): per-stratum table - S1 cinder beetle + moss
         // stag (stag bolts 15 s early, the tide clock), S2 cinder beetle,
         // S3 lantern ray (light-6 safe zone), S4 cloud glider. The
         // critter_45a1 rig is release:deferred, so it never spawns.
         if (this.wildlifeReturnCd > 0) {
            this.wildlifeReturnCd--;
         }

         if (var1.nightDebt != null) {
            if (var1.nightDebt.tidePhase == 1 && var1.nightDebt.tideRemaining <= 200) {
               for (Mob var70w : this.mobs) {
                  if (var70w instanceof Wildlife || var70w instanceof StrataMob var70s && !var70s.def.hostile) {
                     var70w.dead = true;
                  }
               }
            } else if (var1.nightDebt.tidePhase == 0 && this.wildlifeReturnCd == 0 && this.wildlifeWasTide) {
               this.wildlifeReturnCd = 600;
               this.wildlifeWasTide = false;
            }

            if (var1.nightDebt.tidePhase != 0) {
               this.wildlifeWasTide = true;
            }
         }

         boolean var3w = var1.nightDebt == null || var1.nightDebt.tidePhase == 0 && this.wildlifeReturnCd == 0;
         int var56w = 0;

         for (Mob var70c : this.mobs) {
            if (var70c instanceof Wildlife || var70c instanceof StrataMob var70d && !var70d.def.hostile) {
               var56w++;
            }
         }

         if (!var3 && var3w && var56w < SpawnTables.get().capWildlife && this.rng.nextInt(3) == 0) {
            double[] var69 = this.findSpot(var1, var2, 10, 26);
            if (var69 != null) {
               int var69s = var1.gen.getStratumAt((int)Math.floor(var69[0]), (int)Math.floor(var69[2]));
               java.util.List<String> var69w = SpawnTables.get().wildlife(var69s);
               if (!var69w.isEmpty()) {
                  String var69k = var69w.get(this.rng.nextInt(var69w.size()));
                  Mob var69m = SpawnTables.get().create(var69k, var69[0], var69[1], var69[2], this.rng);
                  if (var69m != null) {
                     this.mobs.add(var69m);
                  }
               }
            }
         }

         if (var14 < 2 && this.rng.nextInt(5) == 0) {
            double[] var70 = this.findSpot(var1, var2, 12, 30);
            if (var70 != null && var1.getBlock((int)Math.floor(var70[0]), (int)Math.floor(var70[1] - 0.5), (int)Math.floor(var70[2])) == 1) {
               this.mobs.add(new MossStalker(var70[0], var70[1], var70[2], this.rng));
            }
         }

         // STRATA 1.0 PHASE 4: rusted_scuttler special spawn - only near live
         // surface cable runs (relay pylon / conduit trim), capped at 2. They
         // chew the player grid apart if left alone.
         if (SpawnTables.get().spawnable("rusted_scuttler")
            && SpawnTables.get().count(this.mobs, "rusted_scuttler") < SpawnTables.get().capScuttler
            && this.rng.nextInt(7) == 0) {
            double[] var70s = this.findSpot(var1, var2, 14, 30);
            if (var70s != null
               && StrataMob.findCable(
                  var1, (int)Math.floor(var70s[0]), (int)Math.floor(var70s[1]), (int)Math.floor(var70s[2]), 14
               )
                  != null) {
               this.mobs.add(SpawnTables.get().create("rusted_scuttler", var70s[0], var70s[1], var70s[2], this.rng));
            }
         }

         if (var59 + this.pendingSpawns.size()
            < (int)Math.ceil((double)(2.0F * var1.nightDebt.spawnWeightAt((int)Math.floor(var2.x), (int)Math.floor(var2.z))))) {
            double[] var71 = this.findDarkSpot(var1, var2, 16, 34, 60);
            if (var71 != null) {
               int var79 = (int)Math.floor(var71[0]);
               int var85 = (int)Math.floor(var71[1]);
               int var90 = (int)Math.floor(var71[2]);
               int var95 = Math.max(var1.getBlk(var79, var85, var90), var1.getSky(var79, var85 + 1, var90));
               boolean var100 = this.hostileSpawnGate != null && this.hostileSpawnGate.test(var79, var90);
               if (var95 <= 10 && !var100) {
                  this.pendingSpawns.add(new MobManager.PendingSpawn("gloom_lurker", var71[0], var71[1], var71[2], 30));
                  if (var4 != null) {
                     var4.toast("THE FLOOR RIPPLES NEARBY...");
                  }
               }
            }
         }

         if (var16 < 4) {
            double[] var72 = this.findDarkSpot(var1, var2, 12, 30, 60);
            if (var72 != null) {
               int var80 = (int)Math.floor(var72[0]);
               int var86 = (int)Math.floor(var72[1]);
               int var91 = (int)Math.floor(var72[2]);
               boolean var96 = false;

               for (byte var101 = -6; var101 <= 6 && !var96; var101 += 3) {
                  for (byte var104 = -4; var104 <= 4 && !var96; var104 += 2) {
                     for (byte var107 = -6; var107 <= 6 && !var96; var107 += 3) {
                        int var109 = var1.getBlock(var80 + var101, var86 + var104, var91 + var107);
                        if (var109 == 75 || var109 == 154 || var109 == 138 || var109 == 139 || var109 == 121 || var109 == 135) {
                           var96 = true;
                        }
                     }
                  }
               }

               if (var96) {
                  this.mobs.add(new SlagHound(var72[0], var72[1], var72[2], this.rng));
               }
            }
         }

         if (var17 < 1 && this.rng.nextInt(10) == 0) {
            double[] var73 = this.findDarkSpot(var1, var2, 22, 40, 46);
            if (var73 != null) {
               int var81 = (int)Math.floor(var73[0]);
               int var87 = (int)Math.floor(var73[1]);
               int var92 = (int)Math.floor(var73[2]);
               boolean var97 = false;

               for (byte var102 = -8; var102 <= 8 && !var97; var102 += 4) {
                  for (byte var105 = -4; var105 <= 4 && !var97; var105 += 2) {
                     for (byte var108 = -8; var108 <= 8 && !var97; var108 += 4) {
                        int var110 = var1.getBlock(var81 + var102, var87 + var105, var92 + var108);
                        if (var110 == 154 || var110 == 135 || var110 == 121 || var110 == 124 || var110 == 116) {
                           var97 = true;
                        }
                     }
                  }
               }

               if (var97) {
                  this.mobs.add(new KilnWarden(var73[0], var73[1], var73[2], this.rng));
               }
            }
         }
         } // v5.6.1: end difficulty gate
      }

      // ------------------------------------------------------------------
      // v5.9 F3 entity stats (mission C): snapshot at the END of update() so
      // the overlay reads a consistent per-tick census.
      this.entTotal = this.mobs.size();
      this.entActive = 0;
      this.entSuspended = 0;
      this.entWildlife = 0;
      this.entHostileMobs = 0;
      this.entBosses = 0;
      this.stuckNow = 0;
      java.util.Set<Mob.Kind> varBossKinds = bossKindSet();

      for (Mob varStat : this.mobs) {
         if (varStat.isSuspended) {
            this.entSuspended++;
         } else {
            this.entActive++;
         }

         if (varStat instanceof Wildlife || varStat instanceof StrataMob varStatS && !varStatS.def.hostile) {
            this.entWildlife++;
         } else if (varBossKinds.contains(varStat.kind)) {
            this.entBosses++;
         } else if (varStat.hostile()) {
            this.entHostileMobs++;
         }

         if (varStat.stuckTicks > 0) {
            this.stuckNow++;
         }
      }

      this.stuckTotal = Mob.stuckResets;
   }

   private static java.util.Set<Mob.Kind> bossKindSet() {
      java.util.EnumSet<Mob.Kind> var0 = java.util.EnumSet.noneOf(Mob.Kind.class);

      for (String var4 : bossIds()) {
         Mob.Kind var5 = resolveBossId(var4);
         if (var5 != null) {
            var0.add(var5);
         }
      }

      return var0;
   }

   /** compact one-liner for the F3 debug overlay */
   public String statsLine() {
      return "total=" + this.entTotal + " active=" + this.entActive + " susp=" + this.entSuspended + " wild=" + this.entWildlife
         + " mobs=" + this.entHostileMobs + " boss=" + this.entBosses + " path=" + String.format("%.2f", this.pathingMsLast) + "ms"
         + " stuck=" + this.stuckNow + "/" + this.stuckTotal;
   }

   /** v5.9 unfreeze: retire every live volume artifact keyed to this mob -
    *  cancel the brain's armed telegraph (an orphaned volume must never
    *  land on the player) and drop the cached slam-decal map entry so dead
    *  bosses stop leaking resolved decals into the map. */
   private void retireVolumes(Mob var1) {
      EnemyBrain.cancelTelegraph(var1);
      if (var1.decalKey != null) {
         DangerVolume var2 = this.bossDecals.remove(var1.decalKey);
         if (var2 != null && !var2.done()) {
            var2.cancel();
         }
      }
   }

   public KilnWarden spawnKilnWarden(World var1, double var2, double var4, double var6) {
      KilnWarden var8 = new KilnWarden(var2, var4, var6, this.rng);
      this.mobs.add(var8);
      return var8;
   }

   public IronColossus spawnIronColossus(World var1, double var2, double var4, double var6) {
      IronColossus var8 = new IronColossus(var2, var4, var6, this.rng);
      this.mobs.add(var8);
      return var8;
   }

   public Mob spawnBoss(World var1, Player var2) {
      if (this.boss() != null) {
         return this.boss();
      } else {
         double[] var3 = this.findSpotAhead(var1, var2, 16, 22);
         if (var3 == null) {
            var3 = this.findSpot(var1, var2, 16, 22);
         }

         if (var3 == null) {
            var3 = this.findDarkSpot(var1, var2, 14, 24, 128);
         }

         if (var3 == null) {
            var3 = new double[]{var2.x + 14.0, var2.y + 1.0, var2.z};
         }

         // V5.9 CANON: the generic boss riser summons the Act I anchor boss (the
         // legacy husk_king placeholder is purged from every spawn table).
         Mob var4 = new BrambleSentinel(var3[0], var3[1], var3[2], this.rng);
         this.mobs.add(var4);
         return var4;
      }
   }

   private double[] findSpotAhead(World var1, Player var2, int var3, int var4) {
      for (int var5 = 0; var5 < 8; var5++) {
         double var6 = ((double)var5 - 3.5) / 3.5 * Math.toRadians(55.0);
         double var8 = (double)var2.yaw + var6 + (var5 == 7 ? (this.rng.nextDouble() - 0.5) * 0.2 : 0.0);
         int var10 = var3 + this.rng.nextInt(Math.max(1, var4 - var3));
         int var11 = (int)Math.floor(var2.x + Math.sin(var8) * (double)var10);
         int var12 = (int)Math.floor(var2.z - Math.cos(var8) * (double)var10);
         if (var1.isLoaded(var11, var12)) {
            for (int var13 = 120; var13 >= 8; var13--) {
               int var14 = var1.getBlock(var11, var13, var12);
               if (var14 == -1) {
                  return null;
               }

               if (var14 > 0 && Blocks.solid(var14)) {
                  if (var1.getBlock(var11, var13 + 1, var12) == 0
                     && var1.getBlock(var11, var13 + 2, var12) == 0
                     && var1.getBlock(var11, var13 + 1, var12) != 9
                     && var1.getSky(var11, var13 + 1, var12) >= 7) { // R39-E sky gate: canopy floor reopened, caves still excluded
                     return new double[]{(double)var11 + 0.5, (double)var13 + 1.02, (double)var12 + 0.5};
                  }
                  break;
               }
            }
         }
      }

      return null;
   }

   public Valkor spawnValkor(World var1, double var2, double var4, double var6) {
      Valkor var8 = new Valkor(var2, var4, var6);
      this.mobs.add(var8);
      return var8;
   }

   public ValkorIronColossus spawnValkorIronColossus(World var1, double var2, double var4, double var6) {
      ValkorIronColossus var8 = new ValkorIronColossus(var2, var4, var6, this.rng);
      this.mobs.add(var8);
      return var8;
   }

   public OphirAbyssalLeviathan spawnOphir(World var1, double var2, double var4, double var6) {
      OphirAbyssalLeviathan var8 = new OphirAbyssalLeviathan(var2, var4, var6, this.rng);
      this.mobs.add(var8);
      return var8;
   }

   public SolisZeroBrokenRelay spawnSolisZero(World var1, double var2, double var4, double var6) {
      SolisZeroBrokenRelay var8 = new SolisZeroBrokenRelay(var2, var4, var6, this.rng);
      this.mobs.add(var8);
      return var8;
   }

   private double[] findSpot(World var1, Player var2, int var3, int var4) {
      for (int var5 = 0; var5 < 8; var5++) {
         double var6 = this.rng.nextDouble() * Math.PI * 2.0;
         int var8 = var3 + this.rng.nextInt(Math.max(1, var4 - var3));
         int var9 = (int)Math.floor(var2.x + Math.cos(var6) * (double)var8);
         int var10 = (int)Math.floor(var2.z + Math.sin(var6) * (double)var8);
         if (var1.isLoaded(var9, var10)) {
            for (int var11 = 120; var11 >= 8; var11--) {
               int var12 = var1.getBlock(var9, var11, var10);
               if (var12 == -1) {
                  return null;
               }

               if (var12 > 0 && Blocks.solid(var12)) {
                  if (var1.getBlock(var9, var11 + 1, var10) == 0
                     && var1.getBlock(var9, var11 + 2, var10) == 0
                     && var1.getBlock(var9, var11 + 1, var10) != 9
                     && var1.getSky(var9, var11 + 1, var10) >= 7) { // R39-E sky gate (twin site)
                     return new double[]{(double)var9 + 0.5, (double)var11 + 1.02, (double)var10 + 0.5};
                  }
                  break;
               }
            }
         }
      }

      return null;
   }

   private double[] findDarkSpot(World var1, Player var2, int var3, int var4, int var5) {
      for (int var6 = 0; var6 < 10; var6++) {
         double var7 = this.rng.nextDouble() * Math.PI * 2.0;
         int var9 = var3 + this.rng.nextInt(Math.max(1, var4 - var3));
         int var10 = (int)Math.floor(var2.x + Math.cos(var7) * (double)var9);
         int var11 = (int)Math.floor(var2.z + Math.sin(var7) * (double)var9);
         if (var1.isLoaded(var10, var11)) {
            int var12 = Math.min(var5, 150);

            for (int var13 = var12; var13 >= 8; var13--) {
               int var14 = var1.getBlock(var10, var13, var11);
               if (var14 == -1) {
                  return null;
               }

               if (var14 > 0 && Blocks.solid(var14)) {
                  if (var1.getBlock(var10, var13 + 1, var11) == 0
                     && var1.getBlock(var10, var13 + 2, var11) == 0
                     && var1.getBlock(var10, var13 + 1, var11) != 9
                     && var1.getSky(var10, var13 + 1, var11) < 8) {
                     return new double[]{(double)var10 + 0.5, (double)var13 + 1.02, (double)var11 + 0.5};
                  }
                  break;
               }
            }
         }
      }

      return null;
   }

   public Mob raycast(double var1, double var3, double var5, double var7, double var9, double var11, double var13, double[] var15) {
      Mob var16 = null;
      double var17 = var13;

      for (Mob var20 : this.mobs) {
         if (!var20.dead) {
            double[] var21 = hitboxOf(var20);
            double var22 = rayAabb(
               var1, var3, var5, var7, var9, var11, var20.x - var21[0], var20.y, var20.z - var21[2], var20.x + var21[0], var20.y + var21[1], var20.z + var21[2]
            );
            if (var22 >= 0.0 && var22 < var17) {
               var17 = var22;
               var16 = var20;
            }
         }
      }

      if (var15 != null && var15.length > 0) {
         var15[0] = var17;
      }

      return var16;
   }

   public Mob raycast(double var1, double var3, double var5, double var7, double var9, double var11, double var13) {
      return this.raycast(var1, var3, var5, var7, var9, var11, var13, null);
   }

   public List<Mob> mobsInRadius(double var1, double var3, double var5, double var7) {
      ArrayList var9 = new ArrayList();
      double var10 = var7 * var7;

      for (Mob var13 : this.mobs) {
         if (!var13.dead) {
            double var14 = var13.x - var1;
            double var16 = var13.y + 0.8 - var3;
            double var18 = var13.z - var5;
            if (var14 * var14 + var16 * var16 + var18 * var18 <= var10) {
               var9.add(var13);
            }
         }
      }

      return var9;
   }

   /** R15 (S9): advance volumes and apply ACTIVE samples to the live
    * player through the canonical playerHit path - parry first, dodge
    * i-frames inside Player.damage - so every counterplay rule the
    * contact path honors is honored here too. Exactly-once per volume
    * instance; a dodged sample is NOT marked (the player may re-enter
    * the volume inside the same active window and get hit - the window
    * is the ACTUAL collision interval, never the animation length). */
   private void stepDangerVolumes(World var1, Player var2, GameState var3, double var4) {
      List<DangerVolume> var6 = this.dangerVolumes.step(var4);

      // v5.9 UNFREEZE: orphan sweep - a volume whose owning mob died (or was
      // removed) mid-telegraph is dropped outright; it can never land on the
      // player from beyond the grave.
      this.dangerVolumes.live().removeIf(var8x -> var8x.ownerMob != null && var8x.ownerMob.dead);

      for (DangerVolume var7 : var6) {
         if (var3 != null && var7.damageAuthority) {
            var3.audio.play(var1, "slam", var7.originX, var7.originY, var7.originZ, 1.0F);
            var3.hitstopTicks = Math.max(var3.hitstopTicks, 1);
         }
      }

      for (DangerVolume var8 : this.dangerVolumes.live()) {
         if (var8.state() != DangerVolume.State.ACTIVE || var8.alreadyAppliedTo("player") || !var8.damageAuthority) {
            continue;
         }

         if (!var8.overlapsPlayer(var2)) {
            continue;
         }

         Mob var9 = var8.ownerMob;
         String var10 = var9 != null && !var9.dead ? "Slain by " + var9.kind : "Caught in " + var8.attackId;
         if (var8.parryable && var2.parryTicks > 0 && var9 != null && !var9.dead) {
            this.playerHit(var2, var9, (int)Math.max(1.0, Math.round(var8.damage)), var10, var3);
            var8.markApplied("player");
         } else {
            boolean var11 = this.playerHit(var2, var9, (int)Math.max(1.0, Math.round(var8.damage)), var10, var3);
            if (var11) {
               var8.markApplied("player");
            }

            if (var11 && var8.poiseDamage > 0.0) {
               var2.applyPoiseDamage((float)var8.poiseDamage);
            }
         }
      }
   }

   /** spawn a danger volume from an enemy attack def (EnemyBrain/boss hooks) */
   public DangerVolume spawnVolume(AttackDefs.Def var1, Mob var2, double var3, double var5, double var7, float var9, boolean var10) {
      DangerVolume var11 = new DangerVolume(var1, "mob:" + var2.kind, var3, var5, var7, var9, var10, var1.damageScale, var1.poiseScale);
      var11.ownerMob = var2;
      return this.dangerVolumes.spawn(var11);
   }

   /** R18 W3: every boss roars in its OWN voice when a telegraph decal
    * spawns (previously every boss played the generic rumble). */
   private String bossRoarCue(Mob var0) {
      return switch (var0.kind) {
         case BRAMBLE_SENTINEL -> "boss_roar_bramble";
         case VALKOR_IRON_COLOSSUS -> "boss_roar_valkor";
         case OPHIR_LEVIATHAN -> "boss_roar_ophir";
         case SOLIS_ZERO -> "boss_roar_solis";
         case KILN_WARDEN -> "thermal_furnace_roar";
         case FURNACE_FOREMAN_K9 -> "foundry_furnace_lord_roar";
         case BATHYSPHERE_WARDEN -> "boss_roar_ophir";
         case TWIN_RELAY_WARDEN -> "boss_roar_solis";
         default -> "roar";
      };
   }

   /** R15 (S8): spawn/maintain/cancel one boss slam telegraph decal per
    * boss instance (edge-detected on the boss's own telegraph flag). */
   private void bossSlamDecal(Mob var0, boolean var1, String var2, GameState var3) {
      if (!bf.game.AttackDefs.loaded()) {
         return;
      } else {
         // v5.9 unfreeze: compose the per-boss key ONCE and cache it on the
         // mob (was: a fresh "decal:"+identityHashCode concat every tick per
         // boss; retireVolumes clears the cached key on death so the map
         // stops leaking resolved decals per boss).
         String var4 = var0.decalKey;
         if (var4 == null) {
            var4 = var0.decalKey = "decal:" + System.identityHashCode(var0);
         }
         DangerVolume var5 = this.bossDecals.get(var4);
         if (var1 && (var5 == null || var5.done())) {
            bf.game.AttackDefs.Def var6 = bf.game.AttackDefs.byId(var2);
            if (var6 != null) {
               DangerVolume var7 = new DangerVolume(var6, "boss:" + var0.kind, var0.x, var0.y, var0.z, (float)Math.toDegrees((double)var0.yaw), true, var6.damageScale, var6.poiseScale);
               var7.damageAuthority = false;
               var7.ownerMob = var0;
               this.bossDecals.put(var4, this.dangerVolumes.spawn(var7));
               if (var3 != null) {
                  var3.audio.play(this.mobsWorld(), bossRoarCue(var0), var0.x, var0.y + 2.0, var0.z, 0.95F);
               }
            }
         } else if (!var1 && var5 != null && !var5.done()) {
            var5.cancel();
            this.bossDecals.remove(var4);
         }

      }
   }

   private World mobsWorld() {
      return this.worldRef;
   }

   private boolean playerHit(Player var1, Mob var2, int var3, String var4, GameState var5) {
      if (var1.isCreative()) {
         return false;
      } else if (var1.parryTicks > 0 && var2 != null && !var2.dead) {
         var1.parryTicks = 0;
         var1.mastery.merge("parries_landed", 1, Integer::sum);
         var2.hurt(0.0, var1.x + 0.01, var1.z, 30.0);
         if ("dynamo_core_relic".equals(ItemRegistry.relic(var1.relicId))) {
            var1.relicArcCharges = 3;
         }

         if (var5 != null) {
            var5.hitstopTicks = 3;
            var5.toast("PARRY!");
            // R25 (R24 W-E, handoff §5/§8): the parry chime carries the held
            // weapon's temper rank - playback rate x (1 + 0.04 x refineRank),
            // the rank folded from the stack's +0..+20 calibration ladder.
            int varChimeRank = bf.combat.WeaponInstance.refineRankOf(
                var5.inventory.held(var5.slot));
            var5.audio.play(var1.world(), "parry", var1.x, var1.y + 1.4, var1.z, 1.2F,
                bf.combat.WeaponInstance.parryChimeRate(varChimeRank));
            // R2/T1 (A3 connect): the named parry camera moment (trauma
            // 0.26 + FOV -4.5 + 88 ms hit-stop + flash) - the values the old
            // addTrauma(0.25)/kickFov(4.0) pair approximated, one owner.
            var5.camera.parry();
         }

         return false;
      } else {
         boolean var6 = var1.damage(var3, var4);
         if (var6) {
            if (var2.gloomTagged) {
               var1.dimmedTicks = 120;
            }

            // R2/T1 + R2-c/T2: THE central post-success player-damage hook
            // (ONE place - every VIC/Ophir/Solis/DangerVolume contact lands
            // here after the parry/dodge/i-frame gates). Two presentation
            // consumers, no second damage resolver: (a) the camera hurt
            // moment with the source-relative yaw so the roll reads the hit
            // direction; (b) the A7 directional damage arc, recorded from
            // the damage authority itself.
            if (var5 != null && var2 != null) {
               float hpFracLost = (float)var3 / (float)Player.MAX_HEALTH;
               // bearing of the source in the engine's yaw grammar - the
               // SAME convention as CombatFx.onDamaged's damageAngle
               // (atan2(dx, -dz)) minus the live look yaw, in degrees.
               float yawDeltaDeg = (float)Math.toDegrees(
                  Math.atan2(var2.x - var1.x, -(var2.z - var1.z))) - (float)Math.toDegrees(var1.yaw);
               var5.camera.hurtFrom(Math.min(1.0F, hpFracLost), yawDeltaDeg);
               var5.hudA7.immersion.recordDamageHit(var2.x, var2.z, var1.x, var1.z,
                  (float)var3, (float)Player.MAX_HEALTH);
               // R23 W6 (A6 feel probe, BUILD ONLY): damage site - the ONE
               // central post-success player-damage hook.
               if (bf.debug.FeelProbe.ENABLED) {
                  bf.debug.FeelProbe.noteDamage(System.nanoTime(), (float)var3,
                     (float)(var2.x - var1.x), (float)(var2.z - var1.z));
               }
            } else if (var5 != null) {
               // sourceless damage (environment): the undirected hurt moment
               float hpFrac = (float)var3 / (float)Player.MAX_HEALTH;
               var5.camera.hurt(Math.min(1.0F, hpFrac));
            }
         }

         return var6;
      }
   }

   /** v5.9 unfreeze: hitbox half-extents per kind, preallocated ONCE in a
    * static table (was: a fresh double[3] per mob PER RAYCAST call - the
    * entity ray path allocated on every crosshair tick). Every kind is
    * pinned; values are byte-identical to the old switch. */
   private static final double[][] HITBOXES = new double[Mob.Kind.values().length][];

   static {
      HITBOXES[Mob.Kind.VALKOR.ordinal()] = new double[]{1.0, 2.75, 1.0};
      HITBOXES[Mob.Kind.IRON_COLOSSUS.ordinal()] = new double[]{1.1391999745368957, 4.479999899864197, 0.7999999821186066};
      HITBOXES[Mob.Kind.KILN_WARDEN.ordinal()] = new double[]{0.9, 2.3, 0.9};
      HITBOXES[Mob.Kind.VALKOR_IRON_COLOSSUS.ordinal()] = new double[]{4.0, 14.0, 4.0};
      HITBOXES[Mob.Kind.OPHIR_LEVIATHAN.ordinal()] = new double[]{4.2, 7.2, 4.2};
      HITBOXES[Mob.Kind.SOLIS_ZERO.ordinal()] = new double[]{2.6, 6.5, 2.6};
      HITBOXES[Mob.Kind.BRAMBLE_SENTINEL.ordinal()] = new double[]{3.5, 9.0, 3.5};
      HITBOXES[Mob.Kind.HUSK_KING.ordinal()] = new double[]{0.62, 3.4, 0.62};
      HITBOXES[Mob.Kind.HUSK.ordinal()] = new double[]{0.34, 1.9, 0.34};
      HITBOXES[Mob.Kind.GRAZER.ordinal()] = new double[]{0.52, 1.35, 0.52};
      HITBOXES[Mob.Kind.CINDER.ordinal()] = new double[]{0.32, 1.05, 0.32};
      HITBOXES[Mob.Kind.STALKER.ordinal()] = new double[]{0.34, 2.25, 0.34};
      HITBOXES[Mob.Kind.GLOOM_STALKER.ordinal()] = new double[]{0.45, 1.62, 0.55};
      HITBOXES[Mob.Kind.FERAL_AUTOMATON.ordinal()] = new double[]{0.3, 1.45, 0.3};
      HITBOXES[Mob.Kind.CRITTER_45A1.ordinal()] = new double[]{0.28, 0.9, 0.28};
      HITBOXES[Mob.Kind.MOSS_STALKER.ordinal()] = new double[]{0.55, 0.95, 0.55};
      HITBOXES[Mob.Kind.GLOOM_LURKER.ordinal()] = new double[]{0.4, 1.9, 0.4};
      HITBOXES[Mob.Kind.SLAG_HOUND.ordinal()] = new double[]{0.45, 1.0, 0.55};
      HITBOXES[Mob.Kind.WILDLIFE_CINDER_BEETLE.ordinal()] = new double[]{0.35, 0.45, 0.35};
      // STRATA 1.0 PHASE 4 strata mobs (mirrors Mob.aabbBase)
      HITBOXES[Mob.Kind.WELD_HOUND.ordinal()] = new double[]{0.45, 1.0, 0.55};
      HITBOXES[Mob.Kind.RUSTED_SCUTTLER.ordinal()] = new double[]{0.4, 0.7, 0.5};
      HITBOXES[Mob.Kind.CONDUIT_EEL.ordinal()] = new double[]{0.5, 0.8, 0.5};
      HITBOXES[Mob.Kind.PRESSURE_CRAB.ordinal()] = new double[]{0.85, 1.1, 0.75};
      HITBOXES[Mob.Kind.PRISM_WRAITH.ordinal()] = new double[]{0.45, 1.9, 0.45};
      HITBOXES[Mob.Kind.LOOM_KNIGHT.ordinal()] = new double[]{0.6, 2.4, 0.55};
      HITBOXES[Mob.Kind.MOSS_STAG.ordinal()] = new double[]{0.6, 1.5, 0.6};
      HITBOXES[Mob.Kind.LANTERN_RAY.ordinal()] = new double[]{0.6, 0.5, 0.6};
      HITBOXES[Mob.Kind.CLOUD_GLIDER.ordinal()] = new double[]{0.7, 0.6, 0.7};
      HITBOXES[Mob.Kind.NPC.ordinal()] = new double[]{0.35, 1.8, 0.35};
      HITBOXES[Mob.Kind.FURNACE_FOREMAN_K9.ordinal()] = new double[]{1.1, 3.4, 1.1};
      HITBOXES[Mob.Kind.BATHYSPHERE_WARDEN.ordinal()] = new double[]{1.0, 1.6, 1.0};
      HITBOXES[Mob.Kind.TWIN_RELAY_WARDEN.ordinal()] = new double[]{0.55, 2.2, 0.55};
   }

   private static double[] hitboxOf(Mob var0) {
      double[] var1 = HITBOXES[var0.kind.ordinal()];
      if (var1 == null) {
         var1 = HITBOXES[var0.kind.ordinal()] = new double[]{0.4, 1.8, 0.4};
      }

      return var1;
   }

   private static double rayAabb(
      double var0,
      double var2,
      double var4,
      double var6,
      double var8,
      double var10,
      double var12,
      double var14,
      double var16,
      double var18,
      double var20,
      double var22
   ) {
      double var24 = 0.0;
      double var26 = Double.MAX_VALUE;
      if (Math.abs(var6) < 1.0E-9) {
         if (var0 < var12 || var0 > var18) {
            return -1.0;
         }
      } else {
         double var28 = (var12 - var0) / var6;
         double var30 = (var18 - var0) / var6;
         var24 = Math.max(var24, Math.min(var28, var30));
         var26 = Math.min(var26, Math.max(var28, var30));
      }

      if (Math.abs(var8) < 1.0E-9) {
         if (var2 < var14 || var2 > var20) {
            return -1.0;
         }
      } else {
         double var32 = (var14 - var2) / var8;
         double var34 = (var20 - var2) / var8;
         var24 = Math.max(var24, Math.min(var32, var34));
         var26 = Math.min(var26, Math.max(var32, var34));
      }

      if (Math.abs(var10) < 1.0E-9) {
         if (var4 < var16 || var4 > var22) {
            return -1.0;
         }
      } else {
         double var33 = (var16 - var4) / var10;
         double var35 = (var22 - var4) / var10;
         var24 = Math.max(var24, Math.min(var33, var35));
         var26 = Math.min(var26, Math.max(var33, var35));
      }

      return var26 >= var24 && var26 > 0.0 ? Math.max(var24, 0.0) : -1.0;
   }

   public void clear() {
      this.mobs.clear();
   }

   public int count(Mob.Kind var1) {
      int var2 = 0;

      for (Mob var4 : this.mobs) {
         if (var4.kind == var1) {
            var2++;
         }
      }

      return var2;
   }

   public static final class BossDef {
      public final String id;
      public final String kind;
      public final List<String> aliases;
      public final int health;
      public final int damage;
      public final int poise;
      public final float kbResist;
      /** STRATA 1.0 PHASE 6: elite rig + scale (own key if shipped, fallback otherwise) */
      public final String model;
      public final String modelFallback;
      public final float renderScale;
      public final boolean twin;

      BossDef(String var1, String var2, List<String> var3, int var4, int var5, int var6, float var7) {
         this(var1, var2, var3, var4, var5, var6, var7, null, null, 1.0F, false);
      }

      BossDef(String var1, String var2, List<String> var3, int var4, int var5, int var6, float var7, String var8, String var9, float var10, boolean var11) {
         this.id = var1;
         this.kind = var2;
         this.aliases = var3;
         this.health = var4;
         this.damage = var5;
         this.poise = var6;
         this.kbResist = var7;
         this.model = var8;
         this.modelFallback = var9;
         this.renderScale = var10;
         this.twin = var11;
      }
   }

   private static record PendingSpawn(String kind, double x, double y, double z, int ticksLeft) {
   }
}
