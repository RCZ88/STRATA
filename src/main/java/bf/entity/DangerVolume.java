package bf.entity;

import bf.game.AttackDefs;
import bf.entity.Player;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * R15 STRATA COMBAT ENGINEERING (directive S9): the common danger-volume
 * architecture. ONE instance owns the attack's authoritative geometry -
 * the same shape object, dimensions, origin and yaw drive BOTH the
 * pre-activation telegraph decal and the active-interval damage test, so
 * a circular visual can never hide a larger cone or box (the parity law
 * is enforced structurally AND validated in AttackDefs).
 *
 * Lifecycle (all timings in CombatClock milliseconds; the 20 TPS sim
 * steps them in whole ticks while fractional callers keep the ms):
 *   SPAWNED -> TELEGRAPH (durationMs, cancellable, harmless)
 *           -> ACTIVE    (activeMs; swept/target samples each tick)
 *           -> RESOLVED  (volume stops existing; owner may be in
 *                         recoveryPunishMs - that window belongs to the
 *                         ATTACKER's recovery, reported by EnemyBrain)
 *
 * Dodge fairness law (S9): a target that i-frames THROUGH an active
 * sample is simply not hit - and because volumes sample EVERY tick of
 * the active window against the live player state, dodgeability is
 * evaluated against the ACTUAL collision window, never the visual
 * animation length.
 *
 * Exactly-once per instance per target: a volume can never double-hit -
 * every applied target id is recorded on the instance.
 *
 * Determinism: instance sequence numbers come from a monotonic counter
 * (deterministic given the same tick stream); no wall clock, no RNG.
 */
public final class DangerVolume {
   /** teleporting owner kinds may add their own ids; ids are stable ints
    * so saves/tests can reference them. */
   private static long instanceSeq = 0L;

   public final long id;
   public final AttackDefs.Shape shape;
   public final Map<String, Double> dims;
   public final double originX;
   public final double originY;
   public final double originZ;
   public final float yaw;         // degrees, attacker facing
   /** true when the shape follows the OWNER each tick (charges, dashes);
    * false = fixed at spawn (slam zones, hazards). */
   public final boolean tracking;
   public final double telegraphMs;
   public final double activeMs;
   public final double damage;        // absolute hit damage
   public final double poiseDamage;  // absolute poise damage
   public final String element;      // Combat.Element name or null
   public final Map<String, Integer> statuses;
   public final boolean parryable;
   public final boolean dodgeable;
   /** STRATA 1.0 perf: the dims map unboxed ONCE at spawn - the per-tick
    * shape test reads primitives (no Double boxing on the hot path); the map
    * itself stays final and untouched for serialization/parity tests. */
   final double dimRadius;
   final double dimInnerRadius;
   final double dimOuterRadius;
   final double dimAngleDeg;
   final double dimLength;
   final double dimWidth;
   final double dimDepth;
   final double dimHeight;
   public final String attackId;     // the AttackDefs id (or "hazard:<name>")
   public final String ownerId;      // stable owner key ("mob:<n>", "hazard")
   /** sample targets already hit by this instance (exactly-once law) */
   private final Map<String, Boolean> applied = new HashMap<>();
   /** game clock state (ms since volume spawn) */
   private double ageMs;
   private State state = State.TELEGRAPH;
   private boolean cancelled;
   public String vfxName;          // optional decal fx name for the renderer
   /** callback when the ACTIVE window opens (audio/fx/anim trigger) */
   public Runnable onActivate;
   /** transient owner backref for parry retaliation (never serialized) */
   public transient Mob ownerMob;
   /** R15 (S8): when false the volume is a TELEGRAPH/DECAL ONLY - the
    * boss's own proven damage path stays authoritative and the volume
    * never applies anything (prevents double application while still
    * giving the attack a visible, geometry-exact telegraph). */
   public boolean damageAuthority = true;

   public enum State {
      TELEGRAPH,
      ACTIVE,
      RESOLVED,
      CANCELLED;
   }

   public DangerVolume(AttackDefs.Def var0, String var1, double var2, double var4, double var6, float var8,
                       boolean var10, double var12, double var14) {
      this.id = ++instanceSeq;
      this.attackId = var0.id;
      this.ownerId = var1;
      this.shape = var0.telegraphShape != null ? var0.telegraphShape : var0.shape;
      this.dims = var0.telegraphDims != null ? var0.telegraphDims : var0.dims;
      this.dimRadius = dim(this.dims, "radius");
      this.dimInnerRadius = dim(this.dims, "innerRadius");
      this.dimOuterRadius = dim(this.dims, "outerRadius");
      this.dimAngleDeg = dimOr(this.dims, "angleDeg", 360.0);
      this.dimLength = dim(this.dims, "length");
      this.dimWidth = dim(this.dims, "width");
      this.dimDepth = dim(this.dims, "depth");
      this.dimHeight = dim(this.dims, "height");
      this.originX = var2;
      this.originY = var4;
      this.originZ = var6;
      this.yaw = var8;
      this.tracking = var10;
      // a mob attack's damageScale/poiseScale are absolute (schema doc)
      this.damage = var0.damageScale;
      this.poiseDamage = var0.poiseScale;
      this.element = var0.element;
      this.statuses = var0.statuses;
      this.parryable = var0.parryable;
      this.dodgeable = var0.dodgeable;
      this.telegraphMs = var0.telegraphMs;
      this.activeMs = var0.activeMs;
      if (this.telegraphMs <= 0.0) {
         this.state = State.ACTIVE;
         this.ageMs = 0.0;
      }
   }

   /** hazard / arena volumes not driven by an AttackDef */
   public DangerVolume(String var0, String var1, AttackDefs.Shape var2, Map<String, Double> var3,
                       double var4, double var6, double var8, float var10,
                       double var12, double var14, String var16, double var18, double var20) {
      this.id = ++instanceSeq;
      this.attackId = var0;
      this.ownerId = var1;
      this.shape = var2;
      this.dims = var3;
      this.dimRadius = dim(this.dims, "radius");
      this.dimInnerRadius = dim(this.dims, "innerRadius");
      this.dimOuterRadius = dim(this.dims, "outerRadius");
      this.dimAngleDeg = dimOr(this.dims, "angleDeg", 360.0);
      this.dimLength = dim(this.dims, "length");
      this.dimWidth = dim(this.dims, "width");
      this.dimDepth = dim(this.dims, "depth");
      this.dimHeight = dim(this.dims, "height");
      this.originX = var4;
      this.originY = var6;
      this.originZ = var8;
      this.yaw = var10;
      this.tracking = false;
      this.damage = var12;
      this.poiseDamage = var14;
      this.element = var16;
      this.statuses = Map.of();
      this.parryable = false;
      this.dodgeable = true;
      this.telegraphMs = var18;
      this.activeMs = var20;
      if (this.telegraphMs <= 0.0) {
         this.state = State.ACTIVE;
         this.ageMs = 0.0;
      }
   }

   private static double dim(Map<String, Double> var0, String var1) {
      Double var3 = var0.get(var1);
      return var3 == null ? 0.0 : var3;
   }

   private static double dimOr(Map<String, Double> var0, String var1, double var2) {
      Double var5 = var0.get(var1);
      return var5 == null ? var2 : var5;
   }

   public static void resetInstanceSeqForTest() {
      instanceSeq = 0L;
   }

   public State state() {
      return this.state;
   }

   public boolean done() {
      return this.state == State.RESOLVED || this.state == State.CANCELLED;
   }

   public double ageMs() {
      return this.ageMs;
   }

   public void cancel() {
      // S9: cancellation (owner death/stagger/interrupt) removes the
      // volume WITHOUT applying anything it had not already applied.
      this.cancelled = true;
      if (this.state != State.RESOLVED) {
         this.state = State.CANCELLED;
      }
   }

   public boolean cancelled() {
      return this.cancelled;
   }

   /** advance the authoritative ms clock. Returns false when the volume is done. */
   public boolean advance(double var1) {
      if (this.done()) {
         return false;
      } else {
         this.ageMs += var1;
         if (this.state == State.TELEGRAPH && this.ageMs >= this.telegraphMs) {
            this.state = State.ACTIVE;
            if (this.onActivate != null) {
               this.onActivate.run();
            }
         } else if (this.state == State.ACTIVE && this.ageMs >= this.telegraphMs + this.activeMs) {
            this.state = State.RESOLVED;
         }

         return !this.done();
      }
   }

   /** has THIS instance already applied to the target key? (exactly-once) */
   public boolean alreadyAppliedTo(String var0) {
      return this.applied.containsKey(var0);
   }

   public void markApplied(String var0) {
      this.applied.put(var0, Boolean.TRUE);
   }

   // ---------------------------------------------------------------- geometry
   // The ONE authoritative shape test. The telegraph decal draws from the
   // same shape/dims/yaw/origin - parity by construction. All math is pure
   // so the deterministic battery can exercise it without a world.

   /** THE authoritative pure shape test - shared by telegraph decals, AOE
    * damage and MELEE sweep hitboxes (S3/S9 parity). */
   public static boolean pointInShape(AttackDefs.Shape var0, Map<String, Double> var1, double var2, double var4, double var6, float var8, double var10, double var12, double var14) {
      double var16 = var10 - var2;
      double var18 = var14 - var6;
      double var20 = Math.sqrt(var16 * var16 + var18 * var18);
      switch (var0) {
         case CIRCLE:
            return var20 <= var1.getOrDefault("radius", 0.0) && Math.abs(var12 - var4) < 3.0;
         case RING: {
            double var22 = var1.getOrDefault("innerRadius", 0.0);
            double var24 = var1.getOrDefault("outerRadius", 0.0);
            return var20 >= var22 && var20 <= var24 && Math.abs(var12 - var4) < 3.0;
         }
         case SECTOR: {
            double var26 = var1.getOrDefault("innerRadius", 0.0);
            double var28 = var1.getOrDefault("outerRadius", 0.0);
            if (var20 < var26 || var20 > var28 || Math.abs(var12 - var4) >= 3.0) {
               return false;
            }

            return withinAngle(var16, var18, var8, var1.getOrDefault("angleDeg", 360.0));
         }
         case CONE: {
            double var30 = var1.getOrDefault("radius", 0.0);
            if (var20 > var30 || Math.abs(var12 - var4) >= 3.0) {
               return false;
            }

            return withinAngle(var16, var18, var8, var1.getOrDefault("angleDeg", 360.0));
         }
         case LINE:
         case CAPSULE: {
            double var32 = Math.sin(Math.toRadians(var8));
            double var34 = -Math.cos(Math.toRadians(var8));
            double var36 = var1.getOrDefault("length", 0.0);
            double var38 = var1.getOrDefault("radius", 0.0);
            double var40 = var16 * var32 + var18 * var34;
            double var42 = -var34 * var16 + var32 * var18;
            if (var40 < -var38 || var40 > var36 + var38) {
               return false;
            }

            double var44 = Math.abs(var42);
            return var44 <= var38 && Math.abs(var12 - var4) < 2.0;
         }
         case BOX: {
            double var46 = Math.sin(Math.toRadians(var8));
            double var48 = -Math.cos(Math.toRadians(var8));
            double var50 = var1.getOrDefault("width", 0.0) / 2.0;
            double var52 = var1.getOrDefault("depth", 0.0) / 2.0;
            double var54 = var1.getOrDefault("height", 0.0);
            double var40 = var16 * var46 + var18 * var48;
            double var42 = -var48 * var16 + var46 * var18;
            return var40 >= -var52 && var40 <= var52 && Math.abs(var42) <= var50 && var12 >= var4 && var12 <= var4 + var54;
         }
         case SPHERE: {
            double var56 = var12 - (var4 + 1.0);
            return var16 * var16 + var56 * var56 + var18 * var18 <= var1.getOrDefault("radius", 0.0) * var1.getOrDefault("radius", 0.0);
         }
         default:
            return false;
      }
   }

   /** true when any corner/center sample of the player's AABB falls inside
    * the volume (2.5-D sampling - sufficient for the blocky 0.6x1.8 AABB
    * against these analytic shapes). */
   private static final double[] OVERLAP_OFFSETS = new double[]{0.0, -0.3, 0.3};

   public boolean overlapsPlayer(Player var0) {
      double[] var3 = OVERLAP_OFFSETS;
      for (int var5 = 0; var5 < 3; var5++) {
         for (int var7 = 0; var7 < 3; var7++) {
            if (this.containsPoint(var0.x + var3[var5], var0.y + 0.3, var0.z + var3[var7])
               || this.containsPoint(var0.x + var3[var5], var0.y + 1.5, var0.z + var3[var7])) {
               return true;
            }
         }
      }

      return this.containsPoint(var0.x, var0.y + 0.9, var0.z);
   }

   /** mob AABB sample test against the authoritative shape (the melee
    * sweep path - S3 swept collision uses the SAME geometry). */
   public static boolean shapeHitsAabb(AttackDefs.Shape var0, Map<String, Double> var1, double var2, double var4, double var6, float var8, bf.phys.Aabb var10) {
      double[] var11 = {var10.x1, (var10.x1 + var10.x2) / 2.0, var10.x2};
      double[] var12 = {var10.z1, (var10.z1 + var10.z2) / 2.0, var10.z2};
      double[] var13 = {var10.y1 + 0.3, (var10.y1 + var10.y2) / 2.0, Math.max(var10.y1, var10.y2 - 0.2)};

      for (int var14 = 0; var14 < 3; var14++) {
         for (int var15 = 0; var15 < 3; var15++) {
            for (int var16 = 0; var16 < 3; var16++) {
               if (pointInShape(var0, var1, var2, var4, var6, var8, var11[var14], var13[var16], var12[var15])) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public boolean containsPoint(double var0, double var2, double var4) {
      // STRATA 1.0 perf: primitive mirror of pointInShape reading the cached
      // spawn-time dim fields - identical math, no Double boxing per sample.
      double var6 = var0 - this.originX;
      double var8 = var4 - this.originZ;
      double var10 = Math.sqrt(var6 * var6 + var8 * var8);
      switch (this.shape) {
         case CIRCLE:
            return var10 <= this.dimRadius && Math.abs(var2 - this.originY) < 3.0;
         case RING:
            return var10 >= this.dimInnerRadius && var10 <= this.dimOuterRadius && Math.abs(var2 - this.originY) < 3.0;
         case SECTOR:
            if (var10 < this.dimInnerRadius || var10 > this.dimOuterRadius || Math.abs(var2 - this.originY) >= 3.0) {
               return false;
            }

            return withinAngle(var6, var8, this.yaw, this.dimAngleDeg);
         case CONE:
            if (var10 > this.dimRadius || Math.abs(var2 - this.originY) >= 3.0) {
               return false;
            }

            return withinAngle(var6, var8, this.yaw, this.dimAngleDeg);
         case LINE:
         case CAPSULE: {
            double var12 = Math.sin(Math.toRadians(this.yaw));
            double var14 = -Math.cos(Math.toRadians(this.yaw));
            double var16 = var6 * var12 + var8 * var14;
            double var18 = -var14 * var6 + var12 * var8;
            if (var16 < -this.dimRadius || var16 > this.dimLength + this.dimRadius) {
               return false;
            }

            double var20 = Math.abs(var18);
            return var20 <= this.dimRadius && Math.abs(var2 - this.originY) < 2.0;
         }
         case BOX: {
            double var12 = Math.sin(Math.toRadians(this.yaw));
            double var14 = -Math.cos(Math.toRadians(this.yaw));
            double var16 = var6 * var12 + var8 * var14;
            double var18 = -var14 * var6 + var12 * var8;
            double var22 = this.dimWidth / 2.0;
            double var24 = this.dimDepth / 2.0;
            return var16 >= -var24 && var16 <= var24 && Math.abs(var18) <= var22 && var2 >= this.originY && var2 <= this.originY + this.dimHeight;
         }
         case SPHERE: {
            double var12 = var2 - (this.originY + 1.0);
            return var6 * var6 + var12 * var12 + var8 * var8 <= this.dimRadius * this.dimRadius;
         }
         default:
            return false;
      }
   }

   private static boolean withinAngle(double var0, double var2, float var4, double var6) {
      if (var6 >= 360.0) {
         return true;
      } else {
         double var8 = Math.toRadians(var4);
         double var10 = Math.sin(var8);
         double var12 = -Math.cos(var8);
         // angle FROM the forward axis: atan2(dot_right, dot_forward)
         double var14 = Math.atan2(var0 * var12 - var2 * var10, var0 * var10 + var2 * var12);
         double var16 = Math.toRadians(var6 / 2.0);
         return var14 <= var16 && var14 >= -var16;
      }
   }

   // ---------------------------------------------------------------- manager
   /** the live volume set - one authoritative list, stepped by the 20 TPS
    * sim, read by the renderer for decals. */
   public static final class Manager {
      private final List<DangerVolume> volumes = new ArrayList<>();
      /** STRATA 1.0 perf: reused activation list (was: a fresh ArrayList + a
       * capturing removeIf lambda every tick). Cleared per step; the only
       * caller (MobManager.stepDangerVolumes) consumes it before the next
       * step, so reuse is safe. */
      private final List<DangerVolume> activated = new ArrayList<>();

      public DangerVolume spawn(DangerVolume var0) {
         this.volumes.add(var0);
         return var0;
      }

      public List<DangerVolume> live() {
         return this.volumes;
      }

      public int liveCount() {
         return this.volumes.size();
      }

      /** step all volumes by deltaMs; drop resolved/cancelled ones.
       * Returns volumes whose ACTIVE window JUST opened this step. */
      public List<DangerVolume> step(double var0) {
         this.activated.clear();
         List<DangerVolume> var2 = this.volumes;
         int var3 = 0;

         for (int var4 = 0; var4 < var2.size(); var4++) {
            DangerVolume var5 = var2.get(var4);
            boolean var6 = var5.advance(var0);
            if (var5.state() == State.ACTIVE && var5.ageMs() - var0 < var5.telegraphMs + 0.001) {
               this.activated.add(var5);
            }

            if (var6) {
               if (var3 != var4) {
                  var2.set(var3, var5);
               }

               var3++;
            }
         }

         for (int var7 = var2.size() - 1; var7 >= var3; var7--) {
            var2.remove(var7);
         }

         return this.activated;
      }

      public void clear() {
         this.volumes.clear();
         this.activated.clear();
      }
   }
}
