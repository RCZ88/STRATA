package bf.entity;

import bf.game.AttackDefs;
import bf.util.Rng;
import bf.world.World;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R15 STRATA COMBAT ENGINEERING (directive S7): the data-driven enemy
 * combat controller.
 *
 * EXPLICIT STATES: IDLE/PATROL, DETECT, APPROACH, POSITION, TELEGRAPH,
 * ATTACK, RECOVERY, STAGGER, SEARCH, RETURN (leash), DEATH.
 *
 * NOT a rush-zerg: enemies hold a PREFERRED RANGE band, strafe, feint
 * (abort a windup into a reposition), delay attacks inside their windup
 * (baiting early dodges), select attacks by distance / orientation /
 * cooldown / recovery state (not a random damage timer), respect their
 * leash, and investigate the last-seen position when LOS breaks.
 *
 * Kinds WITHOUT an entry in enemy_ai.json keep their verified legacy
 * chase behavior - this brain is strictly additive.
 *
 * TELEGRAPH -> DAMAGE: the brain spawns a DangerVolume (S9) whose
 * telegraph geometry IS the attack geometry (the parity law); the volume
 * applies damage through the canonical playerHit path (parry first,
 * i-frames inside Player.damage), exactly once per instance, sampled
 * every active tick. The telegraph decal and the damage share one shape.
 *
 * DETERMINISM: every roll comes from the mob's own seeded Rng, so the
 * same seed + tick stream replays identically (proven in the battery).
 * For fully deterministic regression runs, setForceNoRandom(true)
 * disables feints/delays/strafe rolls.
 */
public final class EnemyBrain {
   public static final String FORMAT = "strata.enemyai.v1";
   private static final Map<String, BrainDef> DEFS = new LinkedHashMap<>();
   private static volatile boolean loaded;
   public static final List<String> lastLoadErrors = new ArrayList<>();
   /** regression switch: kill every randomizer for deterministic replays */
   public static volatile boolean forceNoRandom = false;
   /** wired by Main/boot: spawns volumes into the live MobManager */
   public interface VolumeSpawner {
      DangerVolume spawn(AttackDefs.Def var0, Mob var1, double var2, double var3, double var5, float var7, boolean var8);
   }

   private static volatile VolumeSpawner spawner;
   private static final Map<String, Integer> r15Stats = new HashMap<>();

   public static void spawner(VolumeSpawner var0) {
      spawner = var0;
   }

   public static void stat(String var0, int var1) {
      r15Stats.merge(var0, var1, Integer::sum);
   }

   public static int stat(String var0) {
      return r15Stats.getOrDefault(var0, 0);
   }

   public static final class AttackRef {
      public final String id;
      public final double cooldownMs;
      public final double weight;
      public final double minRange;
      public final double maxRange;
      public final double maxAngleDeg;
      public double lastUsedMs = -1.0E9;

      AttackRef(JsonObject var1) {
         this.id = var1.get("id").getAsString();
         this.cooldownMs = var1.has("cooldownMs") ? var1.get("cooldownMs").getAsDouble() : 1000.0;
         this.weight = var1.has("weight") ? var1.get("weight").getAsDouble() : 1.0;
         this.minRange = var1.has("minRange") ? var1.get("minRange").getAsDouble() : 0.0;
         this.maxRange = var1.has("maxRange") ? var1.get("maxRange").getAsDouble() : 4.0;
         this.maxAngleDeg = var1.has("maxAngleDeg") ? var1.get("maxAngleDeg").getAsDouble() : 60.0;
      }
   }

   public static final class BrainDef {
      public final String kind;
      public final double detectRadius;
      public final double leashRadius;
      public final double preferredMin;
      public final double preferredMax;
      public final double strafe;
      public final double searchMs;
      public final double feintChance;
      public final double delayedChance;
      public final double[] delayedExtraMs;
      public final List<AttackRef> attacks;

      BrainDef(String var1, JsonObject var2) {
         this.kind = var1;
         this.detectRadius = var2.has("detectRadius") ? var2.get("detectRadius").getAsDouble() : 18.0;
         this.leashRadius = var2.has("leashRadius") ? var2.get("leashRadius").getAsDouble() : 40.0;
         JsonArray var3 = var2.getAsJsonArray("preferredRange");
         this.preferredMin = var3.get(0).getAsDouble();
         this.preferredMax = var3.get(1).getAsDouble();
         this.strafe = var2.has("strafe") ? var2.get("strafe").getAsDouble() : 0.3;
         this.searchMs = var2.has("searchMs") ? var2.get("searchMs").getAsDouble() : 2500.0;
         this.feintChance = var2.has("feintChance") ? var2.get("feintChance").getAsDouble() : 0.0;
         this.delayedChance = var2.has("delayedMsChance") ? var2.get("delayedMsChance").getAsDouble() : 0.0;
         JsonArray var4 = var2.has("delayedExtraMs") ? var2.getAsJsonArray("delayedExtraMs") : new JsonArray();
         this.delayedExtraMs = new double[]{var4.size() > 0 ? var4.get(0).getAsDouble() : 200.0, var4.size() > 1 ? var4.get(1).getAsDouble() : 400.0};
         this.attacks = new ArrayList<>();

         for (JsonElement var5 : var2.getAsJsonArray("attacks")) {
            this.attacks.add(new AttackRef(var5.getAsJsonObject()));
         }
      }
   }

   /** per-mob runtime state (lives on the Mob under brains) */
   public static final class State {
      public final BrainDef def;
      public BrainStates state = BrainStates.IDLE;
      public double stateMs;
      public double strafeDir = 1.0;
      public double lastSeenX;
      public double lastSeenZ;
      public boolean seen;
      public AttackRef current;
      public AttackDefs.Def currentDef;
      public DangerVolume volume;
      public double delayedByMs;
      public int strafeHoldTicks;
      /** the brain's global clock (ms) - cooldown bookkeeping lives here,
       * NOT on the per-state timer */
      public double totalMs;

      State(BrainDef var1) {
         this.def = var1;
      }
   }

   public enum BrainStates {
      IDLE,
      PATROL,
      DETECT,
      APPROACH,
      POSITION,
      TELEGRAPH,
      ATTACK,
      RECOVERY,
      STAGGER,
      SEARCH,
      RETURN,
      DEATH;
   }

   public static boolean hasData(String var0) {
      if (!ensureLoadedQuiet()) {
         return false;
      } else {
         return DEFS.containsKey(var0);
      }
   }

   public static BrainDef def(String var0) {
      if (!ensureLoadedQuiet()) {
         return null;
      } else {
         return DEFS.get(var0);
      }
   }

   public static Map<String, BrainDef> defs() {
      if (!ensureLoadedQuiet()) {
         return Map.of();
      } else {
         return Map.copyOf(DEFS);
      }
   }

   public static void load() {
      ensureLoaded();
   }

   /** v5.9 unfreeze: degraded-mode latch. A data mismatch used to throw
    *  IllegalStateException out of ensureLoaded on EVERY drive() call,
    *  aborting Main's whole mob pass each tick (mass freeze + toast spam).
    *  The boot path (load()) stays STRICT - Main crashes on bad data - but
    *  the per-tick hot path logs the failure ONCE and folds every brainless
    *  call to the verified legacy chase forever after. */
   private static volatile boolean degraded;

   /** never-throw load check for the per-tick hot path (hasData/def/defs) */
   private static boolean ensureLoadedQuiet() {
      if (loaded) {
         return true;
      } else if (degraded) {
         return false;
      } else {
         try {
            ensureLoaded();
            return loaded;
         } catch (Throwable var1) {
            degraded = true;
            System.err.println("[enemyai] DEGRADED - brain data invalid, brains disabled (legacy chase active): " + var1);
            return false;
         }
      }
   }

   private static void ensureLoaded() {
      if (loaded) {
         return;
      }
      synchronized (EnemyBrain.class) {
         if (loaded) {
            return;
         }
         // ORDER LAW: brain validation references attacks.json - the attack
         // registry MUST be loaded first (idempotent, so this is safe
         // wherever the brain first ticks)
         if (!bf.game.AttackDefs.loaded()) {
            bf.game.AttackDefs.load();
         }

         lastLoadErrors.clear();

         try {
            JsonObject var0;
            InputStream var1 = EnemyBrain.class.getResourceAsStream("/enemy_ai.json");
            if (var1 != null) {
               var0 = JsonParser.parseReader(new InputStreamReader(var1, StandardCharsets.UTF_8)).getAsJsonObject();
            } else {
               var0 = JsonParser.parseReader(Files.newBufferedReader(Path.of("enemy_ai.json"))).getAsJsonObject();
            }

            if (!FORMAT.equals(var0.get("format").getAsString())) {
               throw new IllegalStateException("[enemyai] wrong format " + var0.get("format"));
            }

            for (Map.Entry<String, JsonElement> var2 : var0.getAsJsonObject("mobs").entrySet()) {
               BrainDef var3 = new BrainDef(var2.getKey(), var2.getValue().getAsJsonObject());
               for (AttackRef var5 : var3.attacks) {
                  if (bf.game.AttackDefs.byId(var5.id) == null) {
                     lastLoadErrors.add(var3.kind + ": attack '" + var5.id + "' missing from attacks.json");
                  } else if (AttackDefs.byId(var5.id).telegraphMs <= 0.0 && !AttackDefs.byId(var5.id).actor.endsWith(var3.kind)) {
                     lastLoadErrors.add(var3.kind + ": attack '" + var5.id + "' is not authored for this kind");
                  }
               }

               DEFS.put(var2.getKey(), var3);
            }
         } catch (Exception var9) {
            lastLoadErrors.add("failed to load enemy_ai.json: " + var9);
         }

         if (!lastLoadErrors.isEmpty()) {
            throw new IllegalStateException("[enemyai] " + String.join("; ", lastLoadErrors));
         }

         loaded = true;
      }
   }

   /** attach (lazily, idempotent) the brain state to a mob */
   public static State stateOf(Mob var0) {
      if (var0.brainState == null) {
         BrainDef var1 = def(var0.kind.name());
         if (var1 != null) {
            var0.brainState = new State(var1);
         }
      }

      return var0.brainState;
   }

   /** v5.9 unfreeze: fold the brain home (stuck reset / suspension handoff)
   *  - RETURN forgets the target and the leash logic drops to IDLE/DETECT on
   *  its own rules next tick. Cancels any armed telegraph (nothing lands). */
   static void resetToReturn(Mob var0) {
      State var1 = var0.brainState;
      if (var1 != null) {
         var1.state = BrainStates.RETURN;
         var1.stateMs = 0.0;
         if (var1.volume != null) {
            var1.volume.cancel();
            var1.volume = null;
         }
      }
   }

   /** v5.9 unfreeze: cancel this mob's armed telegraph (owner death/removal)
   *  so an orphaned volume can never land on the player. */
   public static void cancelTelegraph(Mob var0) {
      State var1 = var0.brainState;
      if (var1 != null && var1.volume != null) {
         var1.volume.cancel();
         var1.volume = null;
      }
   }

   /** APPROACH behavior: close to the preferred band at chase speed,
    * facing the target; hands over to POSITION inside the band. */
   private static double approach(Mob var0, State var1, double var2, float var3, boolean var4, boolean var5) {
      if (!var4 || !var5) {
         var1.state = BrainStates.SEARCH;
         var1.stateMs = 0.0;
         return 0.0;
      } else if (var2 < var1.def.preferredMax) {
         var1.state = BrainStates.POSITION;
         var1.stateMs = 0.0;
         stat("position", 1);
         var0.yaw = var3;
         return var2 > var1.def.preferredMin ? (double)var0.moveSpeed : 0.0;
      } else {
         // close the gap at chase speed, facing the target - the legacy
         // chase moved on EVERY tick (s1/wave34/g2.4 parity)
         var0.yaw = var3;
         return (double)var0.moveSpeed;
      }
   }

   /**
    * THE controller tick. Returns the movement scalar for the hostile
    * branch (the caller applies it through the same vx/vz smoothing +
    * Physics.move it always has - collision-authoritative movement).
    *
    * @param playerVulnerable false in Creative / safe zones: brain idles
    */
   public static double drive(Mob var0, World var1, double var2, double var6, boolean var8, Rng var9) {
      State var10 = stateOf(var0);
      if (var10 == null) {
         return -1.0;
      } else {
         var10.stateMs += 50.0;
         var10.totalMs += 50.0;
         double var11 = var2 - var0.x;
         double var13 = var6 - var0.z;
         double var15 = var11 * var11 + var13 * var13;
         double var17 = Math.sqrt(var15);
         float var19 = (float)Math.atan2(var11, -var13);
         boolean var20 = var17 <= var10.def.detectRadius;
         if (var0.dead) {
            var10.state = BrainStates.DEATH;
            if (var10.volume != null) {
               var10.volume.cancel();
               var10.volume = null;
            }

            return 0.0;
         } else {
            if (var20 && var8) {
               var10.lastSeenX = var2;
               var10.lastSeenZ = var6;
               var10.seen = true;
            }

            // DEATH of the state machine: stagger overrides everything the
            // same way the live stagger code does
            if (var0.staggerTicks > 0) {
               var10.state = BrainStates.STAGGER;
               if (var10.volume != null) {
                  // S9: staggered owner cancels its telegraph without applying
                  var10.volume.cancel();
                  var10.volume = null;
               }

               return 0.0;
            }

            // v5.9 UNFREEZE watchdog: no brain state may lock in - anything
            // older than 10 s falls back to RETURN, which drops to IDLE/DETECT
            // on its own rules next tick. Guards against any future terminal
            // state; every legitimate transition resets stateMs.
            if (var10.stateMs > 10_000.0 && var10.state != BrainStates.DEATH) {
               stat("watchdog", 1);
               if (var10.volume != null) {
                  var10.volume.cancel();
                  var10.volume = null;
               }

               var10.state = BrainStates.RETURN;
               var10.stateMs = 0.0;
               return 0.0;
            }

            // v5.9 pathing: while the direct line to the target is walled and a
            // live A* leg exists, movement steers the waypoint instead of the
            // target (the states/band/strafe logic below is untouched)
            float var19p = var0.steerYaw(var1, var2, var6, var19);

            switch (var10.state) {
               case IDLE:
               case PATROL:
                  if (var20 && var8) {
                     // DETECT is a same-tick classification: the legacy
                     // chase moved on the FIRST tick and the regression
                     // battery pins that responsiveness (s1/wave34/g2.4) -
                     // the transition EXECUTES immediately below
                     var10.state = BrainStates.APPROACH;
                     var10.stateMs = 0.0;
                     stat("detect", 1);
                     stat("approach", 1);
                     return approach(var0, var10, var17, var19p, var20, var8);
                  }
                  return 0.0;
               case DETECT:
                  if (!var20 || !var8) {
                     var10.state = BrainStates.IDLE;
                     return 0.0;
                  } else {
                     var10.state = BrainStates.APPROACH;
                     var10.stateMs = 0.0;
                     return approach(var0, var10, var17, var19p, var20, var8);
                  }
               case APPROACH:
                  return approach(var0, var10, var17, var19p, var20, var8);
               case POSITION: {
                  if (!var20 || !var8) {
                     var10.state = BrainStates.SEARCH;
                     var10.stateMs = 0.0;
                     return 0.0;
                  }

                  var0.yaw = var19p;
                  if (--var10.strafeHoldTicks <= 0) {
                     var10.strafeHoldTicks = 10 + var9.nextInt(14);
                     double var21 = forceNoRandom ? 0.0 : var10.def.strafe;
                     if (var9.nextDouble() < var21) {
                        var10.strafeDir = var9.nextInt(2) == 0 ? -1.0 : 1.0;
                        stat("strafe", 1);
                        // strafe drift: face the player, slide sideways
                        double var23 = Math.sin((double)var0.yaw + Math.PI / 2.0 * var10.strafeDir);
                        double var25 = -Math.cos((double)var0.yaw + Math.PI / 2.0 * var10.strafeDir);
                        double var27 = var17 > var10.def.preferredMin ? 0.0 : (double)var0.moveSpeed * 0.4;
                        var0.vx += var23 * (double)var0.moveSpeed * 0.55 + var11 / Math.max(0.5, var17) * var27;
                        var0.vz += var25 * (double)var0.moveSpeed * 0.55 + var13 / Math.max(0.5, var17) * var27;
                     }
                  }

                  double var31 = var17 < var10.def.preferredMin ? (double)var0.moveSpeed : 0.0;
                  if (var17 > var10.def.preferredMax * 1.25) {
                     var10.state = BrainStates.APPROACH;
                  }

                  var10.stateMs = 0.0;
                  AttackRef var33 = pickAttack(var10, var17, var19 - var0.yaw, var9);
                  if (var33 != null) {
                     var10.current = var33;
                     var10.currentDef = AttackDefs.byId(var33.id);
                     var10.delayedByMs = 0.0;
                     if (!forceNoRandom && var10.currentDef.telegraphMs > 0.0 && var9.nextDouble() < var10.def.delayedChance) {
                        var10.delayedByMs = var10.def.delayedExtraMs[0] + var9.nextDouble() * (var10.def.delayedExtraMs[1] - var10.def.delayedExtraMs[0]);
                        stat("delayed", 1);
                     }

                     var10.state = BrainStates.TELEGRAPH;
                     var10.stateMs = 0.0;
                     stat("telegraph", 1);
                     // THE TELEGRAPH VOLUME: geometry == attack geometry (S9)
                     double var35 = var0.x + var11 / Math.max(0.5, var17) * var10.currentDef.reach * 0.35;
                     double var37 = var0.z + var13 / Math.max(0.5, var17) * var10.currentDef.reach * 0.35;
                     if (var10.currentDef.shape == AttackDefs.Shape.CIRCLE) {
                        var35 = var2;
                        var37 = var6;
                     }

                     if (spawner != null) {
                        var10.volume = spawner.spawn(var10.currentDef, var0, var35, var0.y, var37, (float)Math.toDegrees(Math.atan2(var11, -var13)), true);
                     }

                     var33.lastUsedMs = var10.totalMs + var10.delayedByMs;
                  }

                  return var31;
               }
               case TELEGRAPH: {
                  // face the target during the windup
                  var0.yaw = var19;
                  double var33x = var10.currentDef.telegraphMs + var10.delayedByMs;
                  // feint: abort the windup into a reposition
                  if (!forceNoRandom && var10.stateMs < 50.0 && var9.nextDouble() < var10.def.feintChance) {
                     stat("feint", 1);
                     if (var10.volume != null) {
                        var10.volume.cancel();
                        var10.volume = null;
                     }

                     var10.state = BrainStates.POSITION;
                     var10.stateMs = 0.0;
                     var10.current.lastUsedMs = -1.0E9;
                     return (double)var0.moveSpeed;
                  }

                  if (var17 > var10.def.preferredMax * 1.4 + var10.currentDef.reach) {
                     // target escaped: cancel without applying
                     if (var10.volume != null) {
                        var10.volume.cancel();
                        var10.volume = null;
                     }

                     var10.state = BrainStates.APPROACH;
                     var10.stateMs = 0.0;
                     return (double)var0.moveSpeed;
                  }

                  if (var10.stateMs >= var33x + var10.currentDef.startupMs + var10.currentDef.activeMs) {
                     var10.state = BrainStates.RECOVERY;
                     var10.stateMs = 0.0;
                     var10.volume = null;
                     if (var10.current != null) {
                        var10.current.lastUsedMs = var10.totalMs;
                     }

                     return 0.0;
                  }

                  return 0.0;
               }
               case ATTACK:
                  // v5.9 UNFREEZE: the damage window is applied by
                  // MobManager.stepDangerVolumes (the volume IS the attack);
                  // ATTACK is an honest 1-tick pass-through into RECOVERY so
                  // it can never trap a mob if a future state sets it.
                  var10.volume = null;
                  var10.state = BrainStates.RECOVERY;
                  var10.stateMs = 0.0;
                  if (var10.current != null) {
                     var10.current.lastUsedMs = var10.totalMs;
                  }

                  return 0.0;
               case RECOVERY:
                  // the recovery punish window: the enemy stands open
                  if (var10.stateMs >= var10.currentDef.recoveryPunishMs) {
                     var10.state = BrainStates.POSITION;
                     var10.stateMs = 0.0;
                  }

                  return 0.0;
               case STAGGER:
                  var10.state = BrainStates.POSITION;
                  return 0.0;
               case SEARCH:
                  // v5.9 UNFREEZE: the walk-to-lastSeen had NO timeout - a
                  // mob that lost LOS walked into a wall forever. searchMs
                  // (the authored investigation budget) now bounds it.
                  if (var10.stateMs > var10.def.searchMs) {
                     var10.state = BrainStates.RETURN;
                     var10.stateMs = 0.0;
                     return 0.0;
                  }

                  if (!var20 || !var8) {
                     double var23 = var10.lastSeenX - var0.x;
                     double var25 = var10.lastSeenZ - var0.z;
                     if (var23 * var23 + var25 * var25 < 1.0) {
                        var10.state = BrainStates.RETURN;
                        var10.stateMs = 0.0;
                     } else {
                        var0.yaw = (float)Math.atan2(var23, -var25);
                        return (double)var0.moveSpeed * 0.7;
                     }
                  } else {
                     var10.state = BrainStates.APPROACH;
                     var10.stateMs = 0.0;
                  }
                  break;
               case RETURN: {
                  // leash: walk home, forget the target
                  double var27 = var10.def.searchMs;
                  if (var10.stateMs > var27 * 4.0 || !var10.seen) {
                     var10.state = BrainStates.IDLE;
                     var10.stateMs = 0.0;
                     var10.seen = false;
                  }

                  if (var20 && var8) {
                     var10.state = BrainStates.DETECT;
                     var10.stateMs = 0.0;
                  }
                  break;
               }
               case DEATH:
                  return 0.0;
            }

            return 0.0;
         }
      }
   }

   /** attack SELECTION by fight state: distance band, orientation cone,
    * per-attack cooldown; weighted pick among the legal set; weighted
    * random ONLY inside the legal set (never a random damage timer). */
   private static AttackRef pickAttack(State var0, double var1, double var3, Rng var5) {
      double var7 = Math.abs(Math.toDegrees(Math.atan2(Math.sin(Math.toRadians(var3)), Math.cos(Math.toRadians(var3)))));
      List<AttackRef> var9 = new ArrayList<>();

      for (AttackRef var11 : var0.def.attacks) {
         if (var1 >= var11.minRange && var1 <= var11.maxRange && var7 <= var11.maxAngleDeg
            && var0.totalMs - var11.lastUsedMs >= var11.cooldownMs) {
            var9.add(var11);
         }
      }

      if (var9.isEmpty()) {
         return null;
      } else {
         double var12 = 0.0;

         for (AttackRef var14 : var9) {
            var12 += var14.weight;
         }

         double var15 = var5.nextDouble() * var12;

         for (AttackRef var17 : var9) {
            var15 -= var17.weight;
            if (var15 <= 0.0) {
               return var17;
            }
         }

         return var9.get(var9.size() - 1);
      }
   }
}
