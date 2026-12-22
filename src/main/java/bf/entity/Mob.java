package bf.entity;

import bf.game.Combat;
import bf.game.LightLaw;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public class Mob extends Entity {
   public final Mob.Kind kind;
   public float yaw;
   public long arenaKey = -1L;
   public boolean lootDropped;
   public float pyaw;
   public float health;
   public float maxHealth;
   public float poise;
   public float maxPoise;
   public int staggerTicks;
   public int hurtFlash;
   public int attackCd;
   public int wanderCd;
   public int burnCd;
   public int hitCd;
   public boolean dead;
   public double walkAnim;
   public double wanderYaw;
   public double fallSpeedPeak;
   public float armor;
   public boolean armorStripped;
   public int gloomBurnCd;
   public boolean gloomTagged;
   public boolean tideSpawned;
   public boolean playerVulnerable = true;
   public int wetTicks;
   public int burningTicks;
   public int shockedTicks;
   /** W4 LUMEN (engine round 2026-12): target-side Dimmed - granted to a
    * Gloomed target by a Lumen strip hit for the canon 6.0 s (Combat.DIMMED_
    * TICKS = 120 ticks at 20 TPS) and burned at 6 damage/s by game/Combat.
    * tickStatuses. ADDITIVE on the persisted state: 1.0 saves have no such
    * field and load with the zero default (zero loss). The player-side twin
    * is Player.dimmedTicks - ONE grammar, see entity/Combat.StatusSet. */
   public int dimmedTicks;
   public float overload;
   public int overloadShutdownTicks;
   public final float moveSpeed;
   public int damage;
   public final int xpReward;
   public final boolean hostile;
   public final boolean burnsInDay;
   public float knockbackResist;
   public final boolean boss;
   private double fallStart;
   private final Rng rng;
   public double lookX;
   public double lookY;
   public double lookZ;
   public boolean playerSeen;
   /** R15 (S7): per-mob EnemyBrain state (lazy; null for kinds without
    * brain data - those keep the verified legacy chase behavior). */
   public EnemyBrain.State brainState;
   /** R18 W3: presentation-cue mailbox, drained by MobManager at 20 TPS.
    * Gameplay classes (and BoxmodelMob's clip-event lane) queue audio/camera
    * cues here because the entities own no AudioBus/GameState. */
   public transient String pendingCue;
   public transient float pendingCueGain = 1.0F;
   /** R18 W3: queued camera trauma (clip `camera` events), drained per tick. */
   public transient float pendingTrauma;

   /** queue a positional audio cue for the next MobManager drain */
   public void queueCue(String cue, float gain) {
      this.pendingCue = cue;
      this.pendingCueGain = gain;
   }
   /** v5.9 unfreeze: chunk-edge suspension - set/cleared by MobManager; a
    * suspended mob stops ticking (no wall-grinding at the loaded-space
    * boundary) and stays in the list until its neighborhood is back. */
   public boolean isSuspended;
   /** v5.9 unfreeze: cached suspension verdict (re-checked every 10 ticks) */
   public int suspendCheckTick;
   /** v5.9 unfreeze: stuck bookkeeping - a hostile that WANTS to move but
    *  cannot for 20 straight ticks folds home instead of grinding a wall. */
   public int stuckTicks;
   /** v5.9 unfreeze: total stuck resets (F3 debug overlay) */
   public static int stuckResets;
   /** v5.9 unfreeze: per-mob exception-fence bookkeeping (transient) */
   public transient int strikes;
   public transient int errLogCd;
   /** v5.9 unfreeze: cached decal-map key ("decal:"+identityHashCode) so the
    *  per-tick boss slam path stops re-concatenating strings */
   public transient String decalKey;
   /** v5.9 pathing (mission B): reusable A* waypoints owned by the mob.
    * pathIdx < pathLen = a live leg; arrays grow once, then stay stable. */
   public float[] pathX;
   public float[] pathY;
   public float[] pathZ;
   public int pathLen;
   public int pathIdx;
   /** where the last plan aimed (re-plan once the target moved > 3 blocks) */
   public double pathEndX;
   public double pathEndZ;
   /** cooldown until this mob may request another plan (MobManager grants) */
   public int repathCd;

   public Mob(Mob.Kind var1, double var2, double var4, double var6) {
      this(var1, var2, var4, var6, new Rng((long)(19723 ^ Double.hashCode(var2) ^ Double.hashCode(var6))));
   }

   public Mob(Mob.Kind var1, double var2, double var4, double var6, Rng var8) {
      this.kind = var1;
      this.rng = var8;
      this.x = this.px = var2;
      this.y = this.py = var4;
      this.z = this.pz = var6;
      this.pyaw = this.yaw;
      switch (var1) {
         case HUSK:
            this.maxHealth = 20.0F;
            this.moveSpeed = 0.155F;
            this.damage = 2;
            this.xpReward = 12;
            this.hostile = true;
            this.burnsInDay = true;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 20.0F;
            break;
         case GRAZER:
            this.maxHealth = 10.0F;
            this.moveSpeed = 0.045F;
            this.damage = 0;
            this.xpReward = 5;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 10.0F;
            break;
         case CINDER:
            this.maxHealth = 12.0F;
            this.moveSpeed = 0.21F;
            this.damage = 3;
            this.xpReward = 18;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.2F;
            this.boss = false;
            this.maxPoise = 16.0F;
            break;
         case STALKER:
            this.maxHealth = 16.0F;
            this.moveSpeed = 0.19F;
            this.damage = 3;
            this.xpReward = 25;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.1F;
            this.boss = false;
            this.maxPoise = 26.0F;
            break;
         case HUSK_KING:
            this.maxHealth = 120.0F;
            this.moveSpeed = 0.11F;
            this.damage = 5;
            this.xpReward = 250;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.75F;
            this.boss = true;
            this.maxPoise = 80.0F;
            break;
         case VALKOR:
            this.maxHealth = 240.0F;
            this.moveSpeed = 0.1F;
            this.damage = 7;
            this.xpReward = 400;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.85F;
            this.boss = true;
            this.maxPoise = 120.0F;
            break;
         case GLOOM_STALKER:
            this.maxHealth = 34.0F;
            this.moveSpeed = 0.165F;
            this.damage = 4;
            this.xpReward = 40;
            this.hostile = true;
            this.burnsInDay = true;
            this.knockbackResist = 0.05F;
            this.boss = false;
            this.maxPoise = 30.0F;
            break;
         case IRON_COLOSSUS:
            this.maxHealth = 200.0F;
            this.moveSpeed = 0.085F;
            this.damage = 9;
            this.xpReward = 320;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.9F;
            this.boss = true;
            this.maxPoise = 100.0F;
            break;
         case FERAL_AUTOMATON:
            this.maxHealth = 26.0F;
            this.moveSpeed = 0.14F;
            this.damage = 3;
            this.xpReward = 28;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.15F;
            this.boss = false;
            this.maxPoise = 22.0F;
            break;
         case CRITTER_45A1:
            this.maxHealth = 6.0F;
            this.moveSpeed = 0.1F;
            this.damage = 0;
            this.xpReward = 2;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 6.0F;
            break;
         case MOSS_STALKER:
            this.maxHealth = 60.0F;
            this.moveSpeed = 0.2F;
            this.damage = 4;
            this.xpReward = 30;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.1F;
            this.boss = false;
            this.maxPoise = 30.0F;
            break;
         case GLOOM_LURKER:
            this.maxHealth = 45.0F;
            this.moveSpeed = 0.17F;
            this.damage = 5;
            this.xpReward = 45;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.05F;
            this.boss = false;
            this.maxPoise = 20.0F;
            break;
         case SLAG_HOUND:
            this.maxHealth = 70.0F;
            this.moveSpeed = 0.24F;
            this.damage = 3;
            this.xpReward = 22;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.05F;
            this.boss = false;
            this.maxPoise = 35.0F;
            break;
         case KILN_WARDEN:
            this.maxHealth = 260.0F;
            this.moveSpeed = 0.085F;
            this.damage = 8;
            this.xpReward = 280;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.85F;
            this.boss = true;
            this.maxPoise = 120.0F;
            break;
         case VALKOR_IRON_COLOSSUS:
            this.maxHealth = 320.0F;
            this.moveSpeed = 0.082F;
            this.damage = 9;
            this.xpReward = 500;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.9F;
            this.boss = true;
            this.maxPoise = 130.0F;
            break;
         case OPHIR_LEVIATHAN:
            this.maxHealth = 420.0F;
            this.moveSpeed = 0.11F;
            this.damage = 10;
            this.xpReward = 650;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.92F;
            this.boss = true;
            this.maxPoise = 150.0F;
            break;
         case SOLIS_ZERO:
            this.maxHealth = 520.0F;
            this.moveSpeed = 0.1F;
            this.damage = 11;
            this.xpReward = 800;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.95F;
            this.boss = true;
            this.maxPoise = 170.0F;
            break;
         case BRAMBLE_SENTINEL:
            this.maxHealth = 1400.0F;
            this.moveSpeed = 0.13F;
            this.damage = 6;
            this.xpReward = 350;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.8F;
            this.boss = true;
            this.maxPoise = 300.0F;
            break;
         case WELD_HOUND:
            this.maxHealth = 55.0F;
            this.moveSpeed = 0.22F;
            this.damage = 4;
            this.xpReward = 24;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.1F;
            this.boss = false;
            this.maxPoise = 28.0F;
            break;
         case RUSTED_SCUTTLER:
            this.maxHealth = 25.0F;
            this.moveSpeed = 0.24F;
            this.damage = 3;
            this.xpReward = 16;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 5.0F;
            break;
         case CONDUIT_EEL:
            this.maxHealth = 90.0F;
            this.moveSpeed = 0.2F;
            this.damage = 5;
            this.xpReward = 60;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.15F;
            this.boss = false;
            this.maxPoise = 40.0F;
            break;
         case PRESSURE_CRAB:
            this.maxHealth = 180.0F;
            this.moveSpeed = 0.14F;
            this.damage = 6;
            this.xpReward = 90;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.6F;
            this.boss = false;
            this.maxPoise = 90.0F;
            break;
         case PRISM_WRAITH:
            this.maxHealth = 70.0F;
            this.moveSpeed = 0.19F;
            this.damage = 5;
            this.xpReward = 55;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.05F;
            this.boss = false;
            this.maxPoise = 20.0F;
            break;
         case LOOM_KNIGHT:
            this.maxHealth = 320.0F;
            this.moveSpeed = 0.13F;
            this.damage = 7;
            this.xpReward = 180;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.55F;
            this.boss = false;
            this.maxPoise = 140.0F;
            break;
         case MOSS_STAG:
            this.maxHealth = 40.0F;
            this.moveSpeed = 0.26F;
            this.damage = 0;
            this.xpReward = 18;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 12.0F;
            break;
         case LANTERN_RAY:
            this.maxHealth = 35.0F;
            this.moveSpeed = 0.16F;
            this.damage = 0;
            this.xpReward = 20;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 10.0F;
            break;
         case CLOUD_GLIDER:
            this.maxHealth = 30.0F;
            this.moveSpeed = 0.3F;
            this.damage = 0;
            this.xpReward = 22;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 8.0F;
            break;
         case NPC:
            this.maxHealth = 40.0F;
            this.moveSpeed = 0.03F;
            this.damage = 0;
            this.xpReward = 0;
            this.hostile = false;
            this.burnsInDay = false;
            this.knockbackResist = 1.0F;
            this.boss = false;
            this.maxPoise = 100.0F;
            break;
         case FURNACE_FOREMAN_K9:
            this.maxHealth = 600.0F;
            this.moveSpeed = 0.1F;
            this.damage = 8;
            this.xpReward = 300;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.6F;
            this.boss = true;
            this.maxPoise = 90.0F;
            break;
         case BATHYSPHERE_WARDEN:
            this.maxHealth = 450.0F;
            this.moveSpeed = 0.12F;
            this.damage = 9;
            this.xpReward = 260;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.7F;
            this.boss = true;
            this.maxPoise = 80.0F;
            break;
         case TWIN_RELAY_WARDEN:
            this.maxHealth = 380.0F;
            this.moveSpeed = 0.17F;
            this.damage = 6;
            this.xpReward = 220;
            this.hostile = true;
            this.burnsInDay = false;
            this.knockbackResist = 0.5F;
            this.boss = true;
            this.maxPoise = 70.0F;
            break;
         default:
            this.maxHealth = 20.0F;
            this.moveSpeed = 0.15F;
            this.damage = 2;
            this.xpReward = 10;
            this.hostile = true;
            this.burnsInDay = true;
            this.knockbackResist = 0.0F;
            this.boss = false;
            this.maxPoise = 20.0F;
      }

      this.health = this.maxHealth;
      if (var1 == Mob.Kind.GLOOM_LURKER || var1 == Mob.Kind.GLOOM_STALKER) {
         LightLaw.tag(this);
      }

      this.poise = this.maxPoise;
      this.wanderYaw = var8.nextDouble() * Math.PI * 2.0;
   }

   public boolean staggered() {
      return this.staggerTicks > 0;
   }

   public void addPoise(double var1) {
      if (!(var1 <= 0.0)) {
         this.poise = (float)((double)this.poise - var1);
         if (this.poise <= 0.0F) {
            this.poise = this.maxPoise * 0.5F;
            this.staggerTicks = this.boss ? 80 : 50;
            this.vy = Math.max(this.vy, 0.1);
         }
      }
   }

   protected final void snapshotPose() {
      this.px = this.x;
      this.py = this.y;
      this.pz = this.z;
      this.pyaw = this.yaw;
   }

   public double ix(float var1) {
      return this.px + (this.x - this.px) * (double)var1;
   }

   public double iy(float var1) {
      return this.py + (this.y - this.py) * (double)var1;
   }

   public double iz(float var1) {
      return this.pz + (this.z - this.pz) * (double)var1;
   }

   public float yawAt(float var1) {
      float var2 = this.yaw - this.pyaw;

      while (var2 > (float) Math.PI) {
         var2 -= (float) (Math.PI * 2);
      }

      while (var2 < (float) -Math.PI) {
         var2 += (float) (Math.PI * 2);
      }

      return this.pyaw + var2 * var1;
   }

   private Aabb aabbBase() {
      return switch (this.kind) {
         case HUSK -> new Aabb(this.x - 0.3, this.y, this.z - 0.3, this.x + 0.3, this.y + 1.9, this.z + 0.3);
         case GRAZER -> new Aabb(this.x - 0.45, this.y, this.z - 0.45, this.x + 0.45, this.y + 1.35, this.z + 0.45);
         case CINDER -> new Aabb(this.x - 0.28, this.y, this.z - 0.28, this.x + 0.28, this.y + 1.05, this.z + 0.28);
         case STALKER -> new Aabb(this.x - 0.3, this.y, this.z - 0.3, this.x + 0.3, this.y + 2.25, this.z + 0.3);
         case HUSK_KING -> new Aabb(this.x - 0.55, this.y, this.z - 0.55, this.x + 0.55, this.y + 3.4, this.z + 0.55);
         case VALKOR -> new Aabb(this.x - 0.8, this.y, this.z - 0.8, this.x + 0.8, this.y + 2.6, this.z + 0.8);
         case GLOOM_STALKER -> new Aabb(this.x - 0.45, this.y, this.z - 0.55, this.x + 0.45, this.y + 1.62, this.z + 0.55);
         case IRON_COLOSSUS -> new Aabb(
         this.x - 1.1391999745368957, this.y, this.z - 0.7999999821186066, this.x + 1.1391999745368957, this.y + 4.479999899864197, this.z + 0.7999999821186066
      );
         case FERAL_AUTOMATON -> new Aabb(this.x - 0.3, this.y, this.z - 0.3, this.x + 0.3, this.y + 1.45, this.z + 0.3);
         case CRITTER_45A1 -> new Aabb(this.x - 0.28, this.y, this.z - 0.28, this.x + 0.28, this.y + 0.9, this.z + 0.28);
         case MOSS_STALKER -> new Aabb(this.x - 0.55, this.y, this.z - 0.55, this.x + 0.55, this.y + 0.95, this.z + 0.55);
         case GLOOM_LURKER -> new Aabb(this.x - 0.4, this.y, this.z - 0.4, this.x + 0.4, this.y + 1.9, this.z + 0.4);
         case SLAG_HOUND -> new Aabb(this.x - 0.45, this.y, this.z - 0.55, this.x + 0.45, this.y + 1.0, this.z + 0.55);
         case KILN_WARDEN -> new Aabb(this.x - 0.9, this.y, this.z - 0.9, this.x + 0.9, this.y + 2.3, this.z + 0.9);
         case VALKOR_IRON_COLOSSUS -> {
            double var6 = 1.9800000429153444;
            double var8 = 6.6000001430511475;
            yield new Aabb(this.x - var6, this.y, this.z - var6, this.x + var6, this.y + var8, this.z + var6);
         }
         case OPHIR_LEVIATHAN -> {
            double var5 = 2.604000020027161;
            double var7 = 5.2700000405311584;
            yield new Aabb(this.x - var5, this.y, this.z - var5, this.x + var5, this.y + var7, this.z + var5);
         }
         case SOLIS_ZERO -> {
            double var1 = 2.28000009059906;
            double var3 = 6.000000238418579;
            yield new Aabb(this.x - var1, this.y, this.z - var1, this.x + var1, this.y + var3, this.z + var1);
         }
         case BRAMBLE_SENTINEL -> new Aabb(this.x - 0.55, this.y, this.z - 0.55, this.x + 0.55, this.y + 0.95, this.z + 0.55);
         case WILDLIFE_CINDER_BEETLE -> new Aabb(this.x - 0.35, this.y, this.z - 0.35, this.x + 0.35, this.y + 0.45, this.z + 0.35);
         case WELD_HOUND -> new Aabb(this.x - 0.45, this.y, this.z - 0.55, this.x + 0.45, this.y + 1.0, this.z + 0.55);
         case RUSTED_SCUTTLER -> new Aabb(this.x - 0.4, this.y, this.z - 0.5, this.x + 0.4, this.y + 0.7, this.z + 0.5);
         case CONDUIT_EEL -> new Aabb(this.x - 0.5, this.y, this.z - 0.5, this.x + 0.5, this.y + 0.8, this.z + 0.5);
         case PRESSURE_CRAB -> new Aabb(this.x - 0.85, this.y, this.z - 0.75, this.x + 0.85, this.y + 1.1, this.z + 0.75);
         case PRISM_WRAITH -> new Aabb(this.x - 0.45, this.y, this.z - 0.45, this.x + 0.45, this.y + 1.9, this.z + 0.45);
         case LOOM_KNIGHT -> new Aabb(this.x - 0.6, this.y, this.z - 0.55, this.x + 0.6, this.y + 2.4, this.z + 0.55);
         case MOSS_STAG -> new Aabb(this.x - 0.6, this.y, this.z - 0.6, this.x + 0.6, this.y + 1.5, this.z + 0.6);
         case LANTERN_RAY -> new Aabb(this.x - 0.6, this.y, this.z - 0.6, this.x + 0.6, this.y + 0.5, this.z + 0.6);
         case CLOUD_GLIDER -> new Aabb(this.x - 0.7, this.y, this.z - 0.7, this.x + 0.7, this.y + 0.6, this.z + 0.7);
         case NPC -> new Aabb(this.x - 0.35, this.y, this.z - 0.35, this.x + 0.35, this.y + 1.8, this.z + 0.35);
         case FURNACE_FOREMAN_K9 -> new Aabb(this.x - 1.1, this.y, this.z - 1.1, this.x + 1.1, this.y + 3.4, this.z + 1.1);
         case BATHYSPHERE_WARDEN -> new Aabb(this.x - 1.0, this.y, this.z - 1.0, this.x + 1.0, this.y + 1.6, this.z + 1.0);
         case TWIN_RELAY_WARDEN -> new Aabb(this.x - 0.55, this.y, this.z - 0.55, this.x + 0.55, this.y + 2.2, this.z + 0.55);
      };
   }

   public float worldScale() {
      return 1.0F;
   }

   @Override
   public Aabb aabb() {
      Aabb var1 = this.aabbBase();
      float var2 = this.worldScale();
      if (var2 == 1.0F) {
         return var1;
      } else {
         double var3 = (var1.x1 + var1.x2) / 2.0;
         double var5 = (var1.z1 + var1.z2) / 2.0;
         return new Aabb(
            var3 - (var1.x2 - var1.x1) / 2.0 * (double)var2,
            this.y,
            var5 - (var1.z2 - var1.z1) / 2.0 * (double)var2,
            var3 + (var1.x2 - var1.x1) / 2.0 * (double)var2,
            this.y + (var1.y2 - var1.y1) * (double)var2,
            var5 + (var1.z2 - var1.z1) / 2.0 * (double)var2
         );
      }
   }

   public void seePlayer(double var1, double var3, double var5) {
      this.lookX = var1;
      this.lookY = var3;
      this.lookZ = var5;
      this.playerSeen = true;
   }

   /** v5.8 UNSTICK: the campaign bosses spawn at arena CENTERS, which sit on
    * solid set-piece geometry (kiln foundry hearth column, habitat core pillar,
    * hydro-substation cage, vault roof beams). Physics.move refines to ~zero
    * when the AABB already overlaps solids, so an embedded boss NEVER moves
    * again - "it doesn't even move, it's stuck". This self-heals: every 8
    * ticks, if the (inset) body box truly intersects solids, lift straight up
    * to the first free slot. */
   protected void unstickTick(World var1) {
      if ((this.age & 7) != 0) {
         return;
      }

      Aabb var2 = this.aabb();
      if (var2.x2 - var2.x1 < 0.12 || var2.y2 - var2.y1 < 0.12) {
         return;
      }

      Aabb var3 = new Aabb(var2.x1 + 0.05, var2.y1 + 0.06, var2.z1 + 0.05, var2.x2 - 0.05, var2.y2 - 0.05, var2.z2 - 0.05);
      int[] var4 = new int[1];
      if (Physics.collides(var1, var3, false, var4)) {
         for (int var5 = 1; var5 <= 8; var5++) {
            if (!Physics.collides(var1, var3.offset(0.0, (double)var5, 0.0), false, var4)) {
               this.y += (double)var5;
               this.vy = 0.0;
               return;
            }
         }
      }
   }

   public boolean hostile() {
      return this.hostile;
   }

   /** the mob's own seeded Rng (EnemyBrain determinism rolls from the
    *  subclasses that wired the brain in - SlagHound/WeldHound). */
   Rng mobRng() {
      return this.rng;
   }

   /** grow-once the reusable waypoint arrays (PathFinder writes into them) */
   public void ensurePath(int var1) {
      if (this.pathX == null || this.pathX.length < var1) {
         int var2 = Math.max(16, var1 * 2);
         this.pathX = new float[var2];
         this.pathY = new float[var2];
         this.pathZ = new float[var2];
      }
   }

   /** v5.9 pathing: quick 3-sample XZ line test - is the direct walk to the
    *  target blocked by head-height geometry? (jump-assist already clears
    *  1-block steps, so only real walls count). */
   static boolean directLineBlocked(World var0, double var1, double var3, double var5, double var7, double var9) {
      int var11 = (int)Math.floor(var3 + 1.0);

      for (int var13 = 1; var13 <= 3; var13++) {
         double var15 = (double)var13 / 4.0;
         if (var0.isSolidAt((int)Math.floor(var1 + (var7 - var1) * var15), var11, (int)Math.floor(var5 + (var9 - var5) * var15))) {
            return true;
         }
      }

      return false;
   }

   /** v5.9 pathing: the yaw to steer this tick - the current A* waypoint
    *  while a live leg exists AND the direct line is walled, else the direct
    *  yaw. Legs within 0.6 of the body pop as they are consumed. */
   float steerYaw(World var1, double var2, double var4, float var6) {
      if (this.pathIdx < this.pathLen && this.pathX != null) {
         while (this.pathIdx < this.pathLen) {
            double var8 = (double)this.pathX[this.pathIdx] - this.x;
            double var10 = (double)this.pathZ[this.pathIdx] - this.z;
            if (var8 * var8 + var10 * var10 > 0.36) {
               break;
            }

            this.pathIdx++;
         }

         if (this.pathIdx < this.pathLen && Mob.directLineBlocked(var1, this.x, this.y, this.z, var2, var4)) {
            return (float)Math.atan2((double)this.pathX[this.pathIdx] - this.x, -(double)this.pathZ[this.pathIdx] - this.z);
         }
      }

      return var6;
   }

   /** v5.9 unfreeze: stuck bookkeeping - a hostile that wants to move at
    *  speed but physically cannot for 20 straight ticks drops its path,
    *  re-rolls its wander heading and folds the brain home (RETURN) so the
    *  next request can route around whatever pinned it. */
   protected void trackStuck(boolean var1, double var2) {
      if (var1 && var2 < 0.005) {
         if (++this.stuckTicks >= 20) {
            this.stuckTicks = 0;
            ++stuckResets;
            this.pathIdx = this.pathLen;
            this.repathCd = Math.min(this.repathCd, 5);
            this.wanderYaw = this.rng.nextDouble() * Math.PI * 2.0;
            EnemyBrain.resetToReturn(this);
         }
      } else {
         this.stuckTicks = 0;
      }
   }

   public boolean stealthyBoss() {
      return this.boss && this.kind == Mob.Kind.IRON_COLOSSUS;
   }

   public void hurt(double var1, double var3, double var5) {
      this.hurt(var1, var3, var5, var1 * 1.6);
   }

   public void hurt(double var1, double var3, double var5, double var7) {
      if (!this.dead && this.hitCd <= 0) {
         if (this.armor > 0.0F) {
            var1 = Math.max(0.5, var1 - (double)this.armor);
         }

         this.health = (float)((double)this.health - var1);
         this.hurtFlash = 12;
         this.hitCd = this.boss ? 3 : 6;
         double var9 = this.x - var3;
         double var11 = this.z - var5;
         double var13 = Math.max(0.01, Math.sqrt(var9 * var9 + var11 * var11));
         double var15 = 0.34 * (double)(1.0F - this.knockbackResist);
         this.vx += var9 / var13 * var15;
         this.vz += var11 / var13 * var15;
         if (this.onGround) {
            this.vy = 0.21 * (1.0 - (double)this.knockbackResist * 0.8);
         }

         this.addPoise(var7);
         if (this.health <= 0.0F) {
            this.dead = true;
            this.alive = false;
         }
      }
   }

   @Override
   public void tick() {
   }

   public void mobTick(World var1, double var2, double var4, double var6, boolean var8) {
      this.age++;
      this.alive = !this.dead;
      this.snapshotPose();
      if (this.hurtFlash > 0) {
         this.hurtFlash--;
      }

      if (this.attackCd > 0) {
         this.attackCd--;
      }

      if (this.hitCd > 0) {
         this.hitCd--;
      }

      Combat.tickStatuses(var1, this);
      if (this.staggerTicks > 0) {
         this.staggerTicks--;
         this.wanderCd = Math.max(this.wanderCd, 4);
      }

      if (this.wanderCd > 0) {
         this.wanderCd--;
      }

      if (this.poise < this.maxPoise) {
         this.poise = Math.min(this.maxPoise, this.poise + 0.25F);
      }

      double var9 = var2 - this.x;
      double var11 = var6 - this.z;
      double var13 = var9 * var9 + var11 * var11;
      double var15 = 0.0;
      boolean var17 = false;
      if (this.hostile() && this.playerVulnerable && this.staggerTicks <= 0 && this.shockedTicks <= 0 && this.overloadShutdownTicks <= 0) {
         double var18 = this.boss ? 40.0 : 18.0;
         // R15 (S7): the data-driven combat controller takes over for
         // kinds with brain data (approach band, strafing, telegraphed
         // attacks through DangerVolumes, feints, delays, leash/search);
         // every other kind keeps the verified legacy chase untouched.
         double varR15 = EnemyBrain.drive(this, var1, var2, var6, this.playerVulnerable, this.rng);
         if (varR15 >= 0.0) {
            var17 = true;
            var15 = varR15;
         } else if (var13 < var18 * var18) {
            var17 = true;
            // v5.9 pathing: A* waypoints override the direct chase only while
            // the direct line is actually walled (paths are for obstacles)
            this.yaw = this.steerYaw(var1, var2, var6, (float)Math.atan2(var9, -var11));
            var15 = var13 > 2.2 ? (double)this.moveSpeed : 0.0;
         }

         if (this.burnsInDay
            && var8
            && var1.getSky((int)Math.floor(this.x), (int)Math.floor(this.y + 1.5), (int)Math.floor(this.z)) >= 14
            && --this.burnCd <= 0) {
            this.burnCd = 20;
            this.hurt(1.0, this.x + 0.01, this.z);
            this.hurtFlash = 8;
         }
      }

      if (!var17) {
         if (this.wanderCd <= 0) {
            this.wanderCd = 60 + this.rng.nextInt(120);
            this.wanderYaw = this.rng.nextDouble() * Math.PI * 2.0;
            if (this.rng.chance(0.35)) {
               this.wanderCd = 30;
            }
         }

         boolean var32 = this.hurtFlash > 0 && !this.hostile();
         if (var32) {
            this.yaw = (float)Math.atan2(-var9, var11);
            var15 = 0.21;
         } else if (this.wanderCd > 30) {
            this.yaw = (float)this.wanderYaw;
            var15 = this.hostile() ? 0.055 : 0.045;
         }
      }

      double var33 = Math.sin((double)this.yaw);
      double var20 = Math.cos((double)this.yaw);
      this.vx = this.vx + (var33 * var15 - this.vx) * 0.25;
      this.vz = this.vz + (-var20 * var15 - this.vz) * 0.25;
      boolean var22 = var1.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.3), (int)Math.floor(this.z)) == 9;
      if (var22) {
         this.vy += 0.055;
         this.vy = Math.clamp(this.vy, -0.12, 0.12);
         this.vx *= 0.8;
         this.vz *= 0.8;
      } else {
         this.vy = Math.max(this.vy - 0.08, -3.6);
      }

      boolean var23 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      if (var23 && this.onGround && this.staggerTicks <= 0) {
         int var24 = (int)Math.floor(this.x + Math.signum(this.vx) * 0.5);
         int var25 = (int)Math.floor(this.z + Math.signum(this.vz) * 0.5);
         int var26 = (int)Math.floor(this.y);
         double var27 = Physics.topAt(var1, var24, var26, var25);
         if (var27 < 0.0) {
            var27 = Physics.topAt(var1, (int)Math.floor(this.x + Math.signum(this.vx) * 0.6), var26, (int)Math.floor(this.z + Math.signum(this.vz) * 0.6));
         }

         boolean var29 = var27 >= 0.0;
         if (var29 && !var1.isSolidAt(var24, var26 + 1, var25)) {
            double var30 = var27 - this.y;
            if (var30 > 0.5 && var30 <= 1.25) {
               this.vy = 0.42;
            }
         }
      }

      Physics.MoveResult var34 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, this.onGround);
      this.x = var34.x;
      this.y = var34.y;
      this.z = var34.z;
      // v5.8 UNSTICK: only bosses self-healed embedded spawns before - the
      // base tick now heals EVERY mob that spawns inside geometry instead of
      // freezing forever (rate-limited internally by (age & 7)).
      this.unstickTick(var1);
      if (var34.hitX) {
         this.vx = 0.0;
      }

      if (var34.hitZ) {
         this.vz = 0.0;
      }

      if (var34.hitY) {
         if (this.vy < 0.0) {
            double var35 = this.fallStart - this.y;
            if (var35 > 4.0) {
               this.hurt(Math.floor(var35 - 3.0), this.x, this.z + 0.01);
            }

            this.fallStart = this.y;
         }

         this.vy = 0.0;
      }

      if (var34.onGround || this.vy > 0.0) {
         this.fallStart = this.y;
      }

      this.onGround = var34.onGround;
      double var36 = Math.sqrt((this.x - this.px) * (this.x - this.px) + (this.z - this.pz) * (this.z - this.pz));
      if (var36 > 0.005) {
         this.walkAnim += var36 * 5.0;
      }

      // v5.9 unfreeze: stuck detection - a chasing hostile that made no
      // progress for 20 ticks resets (never grinds the same wall forever)
      this.trackStuck(var17 && var15 > 0.0 && !this.isSuspended, var36);
      if (this.y < -4.0) {
         this.dead = true;
      }

      // v5.6.1: bosses no longer despawn by player distance - walking away made the
      // active boss silently vanish ("the boss dies by itself"). Regular mobs keep
      // the 72 m despawn. Bosses persist until killed (or the world is left).
      if (!this.boss) {
         double var37 = 72.0;
         if (var13 > var37 * var37) {
            this.dead = true;
         }
      }

      this.alive = !this.dead;
   }

   public int tryAttack(double var1, double var3, double var5) {
      if (this.hostile() && this.playerVulnerable && this.attackCd <= 0 && this.staggerTicks <= 0) {
         double var7 = var1 - this.x;
         double var9 = var3 + 0.9 - (this.y + 1.0);
         double var11 = var5 - this.z;
         double var13 = this.boss ? 5.5 : 2.6;
         if (var7 * var7 + var11 * var11 < var13 && Math.abs(var9) < (this.boss ? 2.6 : 1.8)) {
            this.attackCd = this.boss ? 22 : 16;
            return this.damage;
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   public static enum Kind {
      HUSK,
      GRAZER,
      CINDER,
      STALKER,
      HUSK_KING,
      VALKOR,
      GLOOM_STALKER,
      IRON_COLOSSUS,
      FERAL_AUTOMATON,
      CRITTER_45A1,
      MOSS_STALKER,
      GLOOM_LURKER,
      SLAG_HOUND,
      KILN_WARDEN,
      VALKOR_IRON_COLOSSUS,
      OPHIR_LEVIATHAN,
      SOLIS_ZERO,
      BRAMBLE_SENTINEL,
      WILDLIFE_CINDER_BEETLE,
      WELD_HOUND,
      RUSTED_SCUTTLER,
      CONDUIT_EEL,
      PRESSURE_CRAB,
      PRISM_WRAITH,
      LOOM_KNIGHT,
      MOSS_STAG,
      LANTERN_RAY,
      CLOUD_GLIDER,
      NPC,
      FURNACE_FOREMAN_K9,
      BATHYSPHERE_WARDEN,
      TWIN_RELAY_WARDEN;
   }
}
