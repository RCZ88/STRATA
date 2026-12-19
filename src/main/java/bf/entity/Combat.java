package bf.entity;


/**
 * v5.9.1 PHASE 2 - THE CANONICAL COMBAT RESOLVER.
 *
 * One place implements the canon order of operations for every hit:
 *
 *   1. PARRY      - a live parry negates the hit and reflects +30 attacker poise.
 *   2. DODGE      - active i-frames negate the hit entirely.
 *   3. WEAKPOINT  - sub-part multipliers (lamp_eye 2.5x, drum 2.5x, crucible 3.0x).
 *   4. PLATE DR   - vine plates 0.80x, Gloomed targets 0.50x.
 *   5. ELEMENT    - Kinetic / Arc / Thermal / Lumen riders.
 *   6. POISE      - Maul-type heads 2.0x poise; Kinetic on Shocked 2.0x.
 *   7. STAGGER    - poise break staggers 2.5 s (mob) / 4.0 s (boss), riposte 3.0x.
 *   8. COMBOS     - Wet+Arc chains 4 m; Wet+Thermal bursts steam stagger.
 *
 * PoiseState and StatusSet are value carriers the entities own; everything
 * here is a pure static function - no allocation, no world access.
 */
public final class Combat {
   public enum Element {
      KINETIC,
      ARC,
      THERMAL,
      LUMEN
   }

   /** Canon sub-part weakpoint multipliers (bosses.json mechanics). */
   public static final float MULT_LAMP_EYE = 2.5F;
   public static final float MULT_DRUM = 2.5F;
   public static final float MULT_CRUCIBLE = 3.0F;
   /** Canon plate damage reduction: vine plates keep 80% (DR 0.80). */
   public static final float KEEP_VINE_PLATE = 0.80F;
   /** Gloomed targets take half damage from Lumen-adjacent sources (DR 0.50). */
   public static final float KEEP_GLOOMED = 0.50F;
   public static final float POISE_MULT_MAUL = 2.0F;
   public static final float POISE_MULT_KINETIC_ON_SHOCKED = 2.0F;
   public static final int STAGGER_MOB_TICKS = 50;
   public static final int STAGGER_BOSS_TICKS = 80;
   public static final float RIPOSTE_MULT = 3.0F;
   public static final float PARRY_ATTACKER_POISE = 30.0F;
   public static final float ARC_CHAIN_RADIUS = 4.0F;

   /** The canon weakpoint families. */
   public static float weakpointMult(String var0) {
      return switch (var0 == null ? "" : var0) {
         case "weakpoint_lamp_eye" -> MULT_LAMP_EYE;
         case "weakpoint_drum" -> MULT_DRUM;
         case "weakpoint_crucible" -> MULT_CRUCIBLE;
         default -> 1.0F;
      };
   }

   /** Poise accumulation state for one entity (mob or player). */
   public static final class PoiseState {
      public float poise;
      public float maxPoise = 100.0F;
      public int staggerTicks;
      public boolean boss;

      /** Adds poise damage; a break staggers 2.5 s (mob) / 4.0 s (boss) and
       * refunds half the bar (the canon recovery curve). Returns true on break. */
      public boolean add(float var1) {
         if (this.staggerTicks > 0) {
            return false;
         } else {
            this.poise += var1;
            if (this.poise >= this.maxPoise) {
               this.staggerTicks = this.boss ? STAGGER_BOSS_TICKS : STAGGER_MOB_TICKS;
               this.poise = this.maxPoise * 0.5F;
               return true;
            } else {
               return false;
            }
         }
      }

      public void tick() {
         if (this.staggerTicks > 0) {
            this.staggerTicks--;
         } else if (this.poise > 0.0F) {
            this.poise = Math.max(0.0F, this.poise - 2.0F);
         }
      }

      public boolean staggered() {
         return this.staggerTicks > 0;
      }
   }

   /** The canon status set (bitmask-free value carrier). */
   public static final class StatusSet {
      public int wetTicks;
      public int burningTicks;
      public int shockedTicks;
      public int staggerTicks;
      public int gloomedTicks;
      public int dimmedTicks;

      public boolean wet() {
         return this.wetTicks > 0;
      }

      public boolean burning() {
         return this.burningTicks > 0;
      }

      public boolean shocked() {
         return this.shockedTicks > 0;
      }

      public boolean staggered() {
         return this.staggerTicks > 0;
      }

      public boolean gloomed() {
         return this.gloomedTicks > 0;
      }

      public boolean dimmed() {
         return this.dimmedTicks > 0;
      }

      public void tick() {
         if (this.wetTicks > 0) {
            this.wetTicks--;
         }

         if (this.burningTicks > 0) {
            this.burningTicks--;
         }

         if (this.shockedTicks > 0) {
            this.shockedTicks--;
         }

         if (this.staggerTicks > 0) {
            this.staggerTicks--;
         }

         if (this.gloomedTicks > 0) {
            this.gloomedTicks--;
         }

         if (this.dimmedTicks > 0) {
            this.dimmedTicks--;
         }
      }
   }

   /** One hit request through the canon pipeline. All fields public value
    * carriers - constructed by the caller (no allocation inside resolve). */
   public static final class Hit {
      public float damage;
      public float poiseDamage;
      public Element element = Element.KINETIC;
      public boolean maulHead;
      public String weakpoint;
      public boolean vinePlate;
      public boolean parryActive;
      public boolean dodgeActive;
      public boolean targetWet;
      public boolean targetShocked;
      public boolean targetGloomed;
      public boolean targetBoss;
      public float attackerPoise;
   }

   /** The result envelope. */
   public static final class Result {
      public float damage;
      public float poiseDamage;
      public boolean negated;
      public boolean parried;
      public boolean poiseBreak;
      public boolean staggered;
      public boolean arcChain;
      public boolean steamBurst;
      public float attackerPoiseGain;

      void reset() {
         this.damage = 0.0F;
         this.poiseDamage = 0.0F;
         this.negated = false;
         this.parried = false;
         this.poiseBreak = false;
         this.staggered = false;
         this.arcChain = false;
         this.steamBurst = false;
         this.attackerPoiseGain = 0.0F;
      }
   }

   private static final Combat.Result SHARED = new Combat.Result();

   /** Resolve one hit through the canon order of operations. Thread of the
    * 20 TPS sim only. Returns a SHARED result - read it immediately. */
   public static Combat.Result resolveHit(Combat.Hit var0, Combat.PoiseState var1, StatusSet var2) {
      Combat.Result var3 = SHARED;
      var3.reset();
      // 1. PARRY
      if (var0.parryActive) {
         var3.negated = true;
         var3.parried = true;
         var3.attackerPoiseGain = PARRY_ATTACKER_POISE;
         return var3;
      } else {
         // 2. DODGE i-frames
         if (var0.dodgeActive) {
            var3.negated = true;
            return var3;
         } else {
            float var4 = var0.damage;
            // 3. WEAKPOINT
            var4 *= weakpointMult(var0.weakpoint);
            // 4. PLATE DR
            if (var0.vinePlate) {
               var4 *= KEEP_VINE_PLATE;
            }

            if (var0.targetGloomed) {
               var4 *= KEEP_GLOOMED;
            }

            // 5. ELEMENT mults + combos
            switch (var0.element) {
               case ARC:
                  if (var0.targetWet) {
                     var3.arcChain = true;
                  }
                  break;
               case THERMAL:
                  if (var0.targetWet) {
                     var3.steamBurst = true;
                     var4 *= 1.15F;
                  }
                  break;
               case KINETIC:
               default:
                  break;
            }

            var3.damage = var4;
            // 6. POISE accumulation
            float var5 = var0.poiseDamage;
            if (var0.maulHead) {
               var5 *= POISE_MULT_MAUL;
            }

            if (var0.element == Element.KINETIC && var0.targetShocked) {
               var5 *= POISE_MULT_KINETIC_ON_SHOCKED;
            }

            var3.poiseDamage = var5;
            // 7. STAGGER on poise break (+ riposte window)
            if (var1 != null) {
               var3.poiseBreak = var1.add(var5);
               var3.staggered = var1.staggered();
               if (var3.staggered) {
                  var3.damage = var4 * (var1.staggerTicks == (var1.boss ? STAGGER_BOSS_TICKS : STAGGER_MOB_TICKS) ? RIPOSTE_MULT : 1.0F);
               }
            }

            // 8. STATUS COMBOS on the target's set
            if (var2 != null) {
               if (var3.arcChain) {
                  var2.shockedTicks = bf.game.Combat.SHOCKED_TICKS;
               }

               if (var3.steamBurst) {
                  var2.staggerTicks = 50;
                  var2.burningTicks = 0;
                  var2.wetTicks = 0;
               }
            }

            return var3;
         }
      }
   }

   private Combat() {
   }
}
