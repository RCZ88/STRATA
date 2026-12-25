package bf.entity;

import bf.CombatClock;
import bf.game.AttackDefs;
import java.util.ArrayList;
import java.util.List;

/**
 * R15 STRATA COMBAT ENGINEERING (directive S1): the explicit player action
 * state machine.
 *
 * Every state in the directive is represented. Two kinds of state live here:
 *
 *  OWNED states (this machine is the authority, the windows come from
 *  AttackDefs data - startup / active / recovery / cancel / chain):
 *    LIGHT_ATTACK, CHARGED_ATTACK, ATTACK_FOLLOWUP
 *    These are NEW - R14B had an instant raycast on click. The machine
 *    gives them real commitment: the hit applies only inside the ACTIVE
 *    window, cancels obey cancelAfterMs/cancelInto from the data, and the
 *    visual swing (startSwing) fires exactly when the active window opens
 *    so the animation, the hitbox and the audio can never disagree.
 *
 *  MIRRORED states (the existing, verified Player fields remain the
 *  authority - this machine CLASSIFIES them, it never fights them):
 *    ROLL/BACKSTEP (dodgeTicks + iframes - Player.dodge is untouched),
 *    GUARD (blocking), PARRY (parryTicks), STAGGER/KNOCKDOWN
 *    (staggerTicks), HIT_REACTION (hurtFlash), DEATH (deathTick), and
 *    the locomotion family (onGround/vy/move flags). CombatClock keeps
 *    the canon windows (400 ms dodge, 100-300 ms i-frames, 150 ms
 *    parry, 150 ms buffer, 80 ms coyote) - nothing here re-rounds them.
 *
 * NEUTRAL-DODGE LAW (new, directive-listed BACKSTEP state): a dodge tap
 * with NO directional input is now a BACKSTEP (short backward hop) instead
 * of the legacy forward roll; a directional tap ROLLS as before. Both are
 * the same 400 ms CombatClock dodge with the same 20-stamina cost and the
 * same collision-tested movement curve (Player.dodge + Physics.move) -
 * only the horizontal direction differs.
 *
 * Input buffering is the EXISTING InputBuffer (150 ms) plus the chain
 * windows from attacks.json. No window is ever rounded to whole ticks:
 * the sim steps age in 50 ms quanta but every transition test compares
 * fractional milliseconds.
 *
 * Movement: attack lunges are impulses on player.vx/vz - they are
 * consumed by the SAME Physics.move that steps the collision body each
 * tick, so the visible mesh and the physical body are the same thing and
 * a wall always stops a lunge (the swept tests prove displacement).
 */
public final class PlayerActions {
   public enum State {
      IDLE,
      LOCOMOTION,
      SPRINT,
      JUMP,
      FALLING,
      LANDING,
      BACKSTEP,
      DASH,
      AIR_DASH,
      ROLL,
      SLIDE,
      WATER_LUNGE,
      GUARD,
      PARRY,
      LIGHT_ATTACK,
      HEAVY_ATTACK,
      CHARGED_ATTACK,
      ATTACK_FOLLOWUP,
      HIT_REACTION,
      STAGGER,
      KNOCKBACK,
      KNOCKDOWN,
      DEATH,
      RELIC,
      // R28 W6: the three authored action postures + creative flight.
      PLACE,
      GLIDE,
      CLIMB,
      FLY;
   }

   public static final double TICK_MS = CombatClock.TICK_MS;
   /** legacy heavy threshold: LMB held >= 20 ticks (1000 ms) fires the
    * charged attack (the old heavyAttack trigger, preserved exactly) */
   public static final int CHARGE_THRESHOLD_TICKS = 20;
   /** legacy heavy charge bonus: 0.15 x min(4, heldTicks - 20) */
   public static final double CHARGE_BONUS_PER_TICK = 0.15;
   public static final int CHARGE_BONUS_CAP = 4;
   /** window after a roll/backstep ends in which ATTACK buffers a
    * follow-up (if the family defines one) */
   public static final double FOLLOWUP_WINDOW_MS = 300.0;

   private State state = State.IDLE;
   private State prevActionState = State.IDLE;
   private double ageMs = 0.0;
   /** R28 W6a: sim-clock stamp of the place-pose one-shot (ageMs only
    * advances inside owned attack states, so PLACE tracks its own window). */
   private double placeStartMs = -1.0;
   private AttackDefs.Def currentAttack;
   private String currentWeaponKey;
   private double chargeBonus = 0.0;
   private boolean activeWindowOpened;
   private boolean activeWindowClosed;
   private boolean swingFired;
   private int chainStep;
   private String chainFrom;
   private double chainDeadlineMs = -1.0;
   private double followupDeadlineMs = -1.0;
   private boolean lastDodgeWasBackstep;
   private double lastDodgeEndMs = -1.0E9;
   private double lungeRemaining;
   private double lungeTotalMs;
   private double lungeVx;
   private double lungeVz;
   private double lungeDirX;
   private double lungeDirZ;
   /** deterministic per-action ids for event dispatch (S5) */
   private long actionSeq;
   /** internal monotonic sim clock (ms) - ONE domain for every window;
    * advanced by tick(), read by the transition methods. Never mixed
    * with wall-clock GLFW time. */
   private double simNowMs;

   public interface ActiveSample {
      /** called once when the active window opens (swing visual, cues) */
      void onActiveStart(AttackDefs.Def var0, String var1, double var2);

      /** called for EVERY tick inside the active window with the live
       * player aim - the consumer sweeps the authoritative hitbox shape
       * against mobs (swept collision, S3). */
      void onActiveTick(AttackDefs.Def var0, String var1, double var2, double var3, double var4);
   }

   private ActiveSample activeConsumer;
   public final List<String> trace = new ArrayList<>();

   public State state() {
      return this.state;
   }

   public AttackDefs.Def currentAttack() {
      return this.currentAttack;
   }

   public String currentWeaponKey() {
      return this.currentWeaponKey;
   }

   public double ageMs() {
      return this.ageMs;
   }

   public int chainStep() {
      return this.chainStep;
   }

   public double chargeBonus() {
      return this.chargeBonus;
   }

   public boolean inOwnedAttackState() {
      return this.state == State.LIGHT_ATTACK || this.state == State.CHARGED_ATTACK || this.state == State.ATTACK_FOLLOWUP;
   }

   public long actionId() {
      return this.actionSeq;
   }

   public void bindConsumer(ActiveSample var0) {
      this.activeConsumer = var0;
   }

   /** milliseconds elapsed inside the current action phase */
   public double phaseMs() {
      return this.ageMs;
   }

   public boolean isInStartup() {
      return this.inOwnedAttackState() && this.currentAttack != null && this.ageMs < this.currentAttack.startupMs;
   }

   public boolean isInActiveWindow() {
      return this.inOwnedAttackState() && this.currentAttack != null && this.ageMs >= this.currentAttack.startupMs
         && this.ageMs < this.currentAttack.startupMs + this.currentAttack.activeMs;
   }

   public boolean isInRecovery() {
      return this.inOwnedAttackState() && this.currentAttack != null && this.ageMs >= this.currentAttack.startupMs + this.currentAttack.activeMs;
   }

   /** the cancel gate from the data: past cancelAfterMs, into a legal target */
   public boolean canCancelInto(State var1) {
      if (!this.inOwnedAttackState() || this.currentAttack == null) {
         return false;
      } else {
         if (this.ageMs < this.currentAttack.cancelAfterMs) {
            return false;
         } else {
            for (String var3 : this.currentAttack.cancelInto) {
               if (var3.equals(var1.name())) {
                  return true;
               }
            }

            return false;
         }
      }
   }

   public boolean wasBackstep() {
      return this.lastDodgeWasBackstep;
   }

   /** true when a roll/backstep just ended and a follow-up may buffer */
   public boolean followupWindowOpen() {
      return this.simNowMs - this.lastDodgeEndMs <= FOLLOWUP_WINDOW_MS;
   }

   // -------------------------------------------------------------- transitions

   /** request the light chain (or running attack / follow-up variants).
    * Returns the accepted Def, or null when the request was rejected. */
   public AttackDefs.Def tryStartLight(Player var0, String var1, boolean sprinting, boolean backHeld) {
      double nowMs = this.simNowMs;
      if (var0.staggerTicks > 0 || var0.deathTick >= 0 || var1 == null) {
         return null;
      } else {
         if (this.inOwnedAttackState()) {
            // mid-attack press: only a legal CHAIN press inside the chain
            // window (or during recovery) continues the combo - never a
            // restart. This preserves attack commitment.
            if (this.currentAttack == null) {
               return null;
            }

            boolean var6 = this.simNowMs <= this.chainDeadlineMs && this.chainFrom != null && this.ageMs >= this.currentAttack.startupMs;
            boolean var7 = this.ageMs >= this.currentAttack.startupMs + this.currentAttack.activeMs;
            if (!var6 && !var7) {
               return null;
            }

            String var8 = var6 ? this.currentAttack.chainNext : null;
            if (var8 == null && var6) {
               var8 = this.chainFrom;
            }

            if (var8 == null) {
               return null;
            }

            AttackDefs.Def var9 = AttackDefs.byId(var8);
            if (var9 == null || !var9.requiredState.equals("LIGHT_ATTACK")) {
               return null;
            }

            return this.begin(var0, var9, var1, 0.0, nowMs) ? var9 : null;
         } else {
            List<AttackDefs.Def> var10 = AttackDefs.forWeapon(var1);
            if (var10.isEmpty()) {
               return null;
            } else {
               AttackDefs.Def var11 = null;
               String var12 = null;
               if (this.followupWindowOpen()) {
                  var12 = findFollowup(var10);
                  if (var12 != null) {
                     var11 = AttackDefs.byId(var12);
                  }
               }

               if (var11 == null) {
                  var12 = sprinting ? findRunning(var10) : null;
                  if (var12 != null) {
                     var11 = AttackDefs.byId(var12);
                  }
               }

               if (var11 == null && backHeld) {
                  var12 = findSweep(var10);
                  if (var12 != null) {
                     var11 = AttackDefs.byId(var12);
                  }
               }

               if (var11 == null) {
                  var12 = findChainStart(var10);
                  if (var12 != null) {
                     var11 = AttackDefs.byId(var12);
                  }
               }

               if (var11 == null) {
                  return null;
               } else {
                  int var13 = var11.requiredState.equals("ATTACK_FOLLOWUP") ? 1 : 0;
                  return this.begin(var0, var11, var1, 0.0, nowMs) ? var11 : null;
               }
            }
         }
      }
   }

   /** request the charged attack. heldTicks is the LMB hold length in
    * ticks; the legacy threshold and bonus curve are preserved. */
   public AttackDefs.Def tryStartCharged(Player var0, String var1, int var4) {
      double var2 = this.simNowMs;
      if (var4 < CHARGE_THRESHOLD_TICKS || var0.staggerTicks > 0 || var0.deathTick >= 0 || this.inOwnedAttackState()) {
         return null;
      } else {
         AttackDefs.Def var5 = null;

         for (AttackDefs.Def var7 : AttackDefs.forWeapon(var1)) {
            if (var7.requiredState.equals("CHARGED_ATTACK")) {
               var5 = var7;
               break;
            }
         }

         if (var5 == null) {
            return null;
         } else {
            this.chargeBonus = CHARGE_BONUS_PER_TICK * Math.min(CHARGE_BONUS_CAP, var4 - CHARGE_THRESHOLD_TICKS);
            return this.begin(var0, var5, var1, this.chargeBonus, var2) ? var5 : null;
         }
      }
   }

   /** roll/backstep request - R33B (design doc section 2): the R1
    * FIVE-CLIP routing law, live. KingTide.DODGE_TABLE is the authority:
    *   neutral tap        -> BACKSTEP  (clip 0: 6t, [0,4) i-frames, cost 10, 0.9 m)
    *   backward tap       -> BACKSTEP  (clip 0, input direction)
    *   strafe tap         -> DASH      (clips 1/2: 8t, [0,6), cost 14, 1.4 m)
    *   forward tap        -> ROLL      (clip 3: 12t, [1,10), cost 18, 2.6 m;
    *                         water/air falls back to the side dodge - the
    *                         pinned dash-stroke law, EngineR2Checks G-A4.5)
    *   sprint+forward tap -> SLIDE     (clip 4: 12t, [2,9), cost 20, 3.2 m)
    * The legacy Player.dodge executor (cost 22, 400 ms, [100,300)) stays
    * untouched as the pinned compat surface; it is no longer the live
    * input path. */
   public boolean tryDodge(Player var0, double var1, double var3) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0) {
         return false;
      } else {
         if (this.inOwnedAttackState() && !this.canCancelInto(State.ROLL) && !this.canCancelInto(State.BACKSTEP)) {
            return false;
         } else {
            double var7 = Math.sqrt(var1 * var1 + var3 * var3);
            this.lastDodgeWasBackstep = var7 < 1.0E-4;
            // the facing basis (yaw): fwd = (sin, -cos), right = (-fwdZ, fwdX)
            double varFwdX = Math.sin((double) var0.yaw);
            double varFwdZ = -Math.cos((double) var0.yaw);
            double varRightX = -varFwdZ;
            double varRightZ = varFwdX;
            boolean varFired = false;
            int varClip = -1;
            if (this.lastDodgeWasBackstep) {
               // neutral tap = backstep (clip 0), backward-facing direction
               varFired = var0.dodgeClip(bf.combat.KingTide.CLIP_BACKSTEP, -varFwdX, -varFwdZ);
               varClip = bf.combat.KingTide.CLIP_BACKSTEP;
            } else {
               double varFwdness = (var1 * varFwdX + var3 * varFwdZ) / var7;
               double varLateral = (var1 * varRightX + var3 * varRightZ) / var7;
               int varSideClip = varLateral >= 0.0
                   ? bf.combat.KingTide.CLIP_DODGE_RIGHT : bf.combat.KingTide.CLIP_DODGE_LEFT;
               if (varFwdness > 0.5) {
                  if (var0.sprint) {
                     varFired = var0.dodgeClip(bf.combat.KingTide.CLIP_SLIDE, var1, var3);
                     varClip = bf.combat.KingTide.CLIP_SLIDE;
                  } else {
                     varFired = var0.dodgeClip(bf.combat.KingTide.CLIP_ROLL_FWD, var1, var3);
                     varClip = bf.combat.KingTide.CLIP_ROLL_FWD;
                     if (!varFired) {
                        varFired = var0.dodgeClip(varSideClip, var1, var3);
                        varClip = varSideClip;
                     }
                  }
               } else if (varFwdness < -0.5) {
                  varFired = var0.dodgeClip(bf.combat.KingTide.CLIP_BACKSTEP, var1, var3);
                  varClip = bf.combat.KingTide.CLIP_BACKSTEP;
               } else {
                  varFired = var0.dodgeClip(varSideClip, var1, var3);
                  varClip = varSideClip;
               }
            }

            if (varFired) {
               // WO2 §4: the camera moment fires from the executor hook so
               // every dodge path (live input OR programmatic) shares it.
               if (var0.onDodge != null) {
                  var0.onDodge.accept(varClip == bf.combat.KingTide.CLIP_BACKSTEP ? Boolean.TRUE : Boolean.FALSE);
               }

               this.endOwnedAttack("dodge-cancel");
               this.state = varClip == bf.combat.KingTide.CLIP_BACKSTEP ? State.BACKSTEP
                   : varClip == bf.combat.KingTide.CLIP_ROLL_FWD ? State.ROLL
                   : varClip == bf.combat.KingTide.CLIP_SLIDE ? State.SLIDE
                   : State.DASH;
               this.ageMs = 0.0;
               return true;
            } else {
               return false;
            }
         }
      }
   }

   /** R2/T3 (ruling R2-d) + R33B: the Q-hold ROLL now fires the R1
    * roll_forward clip (12t, i-frames [1,10), cost 18, 2.6 m ease-out
    * cubic) - the same commitment gates as every dodge-family verb. The
    * legacy Player.roll executor (500 ms, [120,360), cost 26) stays as
    * the pinned compat surface its batteries encode. Camera moment via
    * the Main-bound onRoll hook. */
   public boolean tryRoll(Player var0, double var1, double var3) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0) {
         return false;
      } else if (this.inOwnedAttackState() && !this.canCancelInto(State.ROLL) && !this.canCancelInto(State.BACKSTEP)) {
         return false;
      } else if (var0.dodgeClip(bf.combat.KingTide.CLIP_ROLL_FWD, var1, var3)) {
         double var7 = Math.sqrt(var1 * var1 + var3 * var3);
         int dir = var7 < 1.0E-4 ? -1 : 1;
         if (var0.onRoll != null) {
            var0.onRoll.accept(dir);
         }

         this.endOwnedAttack("roll-cancel");
         this.state = State.ROLL;
         this.ageMs = 0.0;
         return true;
      } else {
         return false;
      }
   }

   /** R2/T3 (ruling R2-d): the Q-in-air AIR-DASH - one charge, refills on
    * landing (Player.airDash). The charge + the airborne gate are what
    * make it a distinct verb; the body keeps the canon 400 ms dodge
    * executor. Camera moment via the Main-bound onAirDash hook. */
   public boolean tryAirDash(Player var0, double var1, double var3) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0) {
         return false;
      } else if (this.inOwnedAttackState() && !this.canCancelInto(State.ROLL) && !this.canCancelInto(State.BACKSTEP)) {
         return false;
      } else if (var0.airDash(var1, var3)) {
         if (var0.onAirDash != null) {
            var0.onAirDash.run();
         }

         this.endOwnedAttack("air-dash-cancel");
         this.state = State.AIR_DASH;
         this.ageMs = 0.0;
         return true;
      } else {
         return false;
      }
   }

   /** R2/T3 (ruling R2-d): sprint+crouch SLIDE - committed glide, 12
    * stamina per second. NOT cancelable out of an owned attack (the
    * cancel matrix: slide is locomotion, it waits for the swing). */
   public boolean trySlide(Player var0) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0 || this.inOwnedAttackState()) {
         return false;
      } else if (var0.tryStartSlide()) {
         int dir = (var0.forward ? 1 : 0) - (var0.back ? 1 : 0);
         if (var0.onSlide != null) {
            var0.onSlide.accept(dir != 0 ? dir : 1);
         }

         this.state = State.SLIDE;
         this.ageMs = 0.0;
         return true;
      } else {
         return false;
      }
   }

   /** R19 W3 (§4 C1): the WATER LUNGE — the fifth movement verb. Same
    * commitment gates as the dodge (stagger/death/cancel-window), but the
    * executor is Player.waterLunge (A4 canon stamina 18, proposal timings)
    * and it is only accepted for dive-capable rigs in water. Falls through
    * as a plain false so the caller can route the input to the legacy
    * dash-stroke dodge (Q's established behaviour is preserved). */
   public boolean tryWaterLunge(Player var0, double var1, double var3) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0) {
         return false;
      } else {
         if (this.inOwnedAttackState() && !this.canCancelInto(State.ROLL) && !this.canCancelInto(State.BACKSTEP)) {
            return false;
         } else if (var0.waterLunge(var1, var3)) {
            if (var0.onLunge != null) {
               var0.onLunge.run();
            }

            this.endOwnedAttack("water-lunge-cancel");
            this.state = State.WATER_LUNGE;
            this.ageMs = 0.0;
            return true;
         } else {
            return false;
         }
      }
   }

   /** guard request; a guard press also refreshes the parry chain window */
   public boolean tryGuard(Player var0, double var1) {
      if (var0.staggerTicks > 0 || var0.deathTick >= 0 || !var0.canAct()) {
         return false;
      } else if (this.inOwnedAttackState() && !this.canCancelInto(State.GUARD)) {
         return false;
      } else {
         this.endOwnedAttack("guard-cancel");
         this.state = State.GUARD;
         this.ageMs = 0.0;
         return true;
      }
   }

   /** force a reaction state (HitReactions integration) */
   public void forceState(State var0, String var1) {
      this.trace.add("force " + var0 + " <- " + var1);
      this.endOwnedAttack("forced-" + var1);
      this.state = var0;
      this.ageMs = 0.0;
   }

   public void relicAction(double var0) {
      this.endOwnedAttack("relic");
      this.state = State.RELIC;
      this.ageMs = 0.0;
   }

   private void endOwnedAttack(String var0) {
      if (this.inOwnedAttackState()) {
         this.trace.add("end " + this.currentAttack + " (" + var0 + ")");
         this.prevActionState = this.state;
         this.currentAttack = null;
         this.activeWindowOpened = false;
         this.activeWindowClosed = false;
         this.chainStep = 0;
      }
   }

   private boolean begin(Player var0, AttackDefs.Def var1, String var2, double var3, double var5) {
      // entry conditions: any positive stamina (never fully locked out,
      // but no infinite loops - the cost lands at start and the delay
      // clock suppresses regen, exactly like the legacy swing path)
      if (var0.isSurvival() && var0.stamina <= 0.0F) {
         return false;
      } else {
         this.currentAttack = var1;
         this.currentWeaponKey = var2;
         this.chargeBonus = var3;
         this.ageMs = 0.0;
         this.activeWindowOpened = false;
         this.activeWindowClosed = false;
         this.swingFired = false;
         this.actionSeq++;
         this.chainDeadlineMs = var1.chainNext != null ? var5 + var1.chainWindowMs : -1.0;
         this.chainFrom = var1.id;
         this.state = switch (var1.requiredState) {
            case "CHARGED_ATTACK" -> State.CHARGED_ATTACK;
            case "ATTACK_FOLLOWUP" -> State.ATTACK_FOLLOWUP;
            default -> State.LIGHT_ATTACK;
         };
         this.trace.add("begin " + var1.id + " @" + var5);
         // R23 W6 (A6 feel probe, BUILD ONLY): action-start site - the FSM
         // action was ACCEPTED and its age resets to 0 here.
         if (bf.debug.FeelProbe.ENABLED) {
            bf.debug.FeelProbe.noteActionStart((long) var5, this.state.ordinal(),
               bf.debug.FeelProbe.slot(var1.id));
         }
         if (var1.movement != null && var1.movement != AttackDefs.MovementType.NONE && var1.moveDistance > 0.0 && var1.moveDuringMs > 0.0) {
            double var9 = Math.sin(var0.yaw);
            double var11 = -Math.cos(var0.yaw);
            switch (var1.movement) {
               case LUNGE -> {
                  this.lungeDirX = var9;
                  this.lungeDirZ = var11;
               }
               case HOP_BACK -> {
                  this.lungeDirX = -var9;
                  this.lungeDirZ = -var11;
               }
               case SIDE_STEP -> {
                  this.lungeDirX = (double)(float)-Math.cos(var0.yaw);
                  this.lungeDirZ = (double)(float)Math.sin(var0.yaw);
               }
               default -> {
                  this.lungeDirX = 0.0;
                  this.lungeDirZ = 0.0;
               }
            }

            this.lungeRemaining = var1.moveDistance;
            this.lungeTotalMs = var1.moveDuringMs;
         } else {
            this.lungeRemaining = 0.0;
            this.lungeTotalMs = 0.0;
         }

         if (var0.isSurvival()) {
            // the stamina entry cost: light = the weapon's own cost,
            // charged = x2 (the legacy heavyAttack cost)
            bf.game.ItemRegistry.Weapon var13 = bf.game.ItemRegistry.weapon(bf.game.ItemRegistry.get().resolve(var2));
            float var14 = var13 != null ? var13.staminaCost : 9.0F;
            if (this.state == State.CHARGED_ATTACK) {
               var14 *= 2.0F;
            }

            var0.onMeleeSwing(var14);
         }

         return true;
      }
   }

   private static String findChainStart(List<AttackDefs.Def> var0) {
      for (AttackDefs.Def var2 : var0) {
         if (var2.requiredState.equals("LIGHT_ATTACK") && var2.id.endsWith("_light_1")) {
            return var2.id;
         }
      }

      for (AttackDefs.Def var4 : var0) {
         if (var4.requiredState.equals("LIGHT_ATTACK")) {
            return var4.id;
         }
      }

      return null;
   }

   private static String findRunning(List<AttackDefs.Def> var0) {
      for (AttackDefs.Def var2 : var0) {
         if (var2.requiredState.equals("LIGHT_ATTACK") && var2.id.endsWith("_running")) {
            return var2.id;
         }
      }

      return null;
   }

   private static String findSweep(List<AttackDefs.Def> var0) {
      for (AttackDefs.Def var2 : var0) {
         if (var2.requiredState.equals("LIGHT_ATTACK") && var2.id.endsWith("_sweep")) {
            return var2.id;
         }
      }

      return null;
   }

   private static String findFollowup(List<AttackDefs.Def> var0) {
      for (AttackDefs.Def var2 : var0) {
         if (var2.requiredState.equals("ATTACK_FOLLOWUP")) {
            return var2.id;
         }
      }

      return null;
   }

   /** R28 W6a: the place-block pose state - a 500 ms one-shot upper-body
    * reach-and-press (the authored item_place clip). Non-owned: it never
    * cancels attacks/dodges, any owned request overrides it, and classify
    * releases it when the window elapses. */
   public void beginPlace() {
      if (this.state == State.DEATH || this.state == State.STAGGER) return;
      this.placeStartMs = this.simNowMs;
      this.state = State.PLACE;
   }

   // ------------------------------------------------------------------- tick
   /** authoritative 20 TPS step. nowMs = CombatClock-domain time (ms). */
   public void tick(Player var0, double var1) {
      this.simNowMs += TICK_MS;
      if (this.inOwnedAttackState() && this.currentAttack != null) {
         this.ageMs += TICK_MS;
         AttackDefs.Def var3 = this.currentAttack;
         // lunge impulses are consumed by Player.tick's Physics.move:
         // the collision body eats the displacement, walls stop it, and
         // the visible mesh IS the body (same x/y/z fields).
         if (this.lungeRemaining > 0.0 && this.ageMs <= this.lungeTotalMs + var3.startupMs) {
            double var4 = this.lungeRemaining * (TICK_MS / Math.max(1.0, this.lungeTotalMs));
            this.lungeRemaining -= var4;
            var0.vx += this.lungeDirX * var4;
            var0.vz += this.lungeDirZ * var4;
         }

         if (!this.activeWindowOpened && this.ageMs >= var3.startupMs) {
            this.activeWindowOpened = true;
            // R23 W6 (A6 feel probe, BUILD ONLY): active-frame site - the
            // def's active window opened (swing visual fires here).
            if (bf.debug.FeelProbe.ENABLED) {
               bf.debug.FeelProbe.noteActiveFrame((long) this.simNowMs,
                  bf.debug.FeelProbe.slot(var3.id), (float) this.ageMs);
            }
            if (!this.swingFired) {
               this.swingFired = true;
               var0.startSwing();
            }

            if (this.activeConsumer != null) {
               this.activeConsumer.onActiveStart(var3, this.currentWeaponKey, this.chargeBonus);
            }
         }

         if (this.activeWindowOpened && !this.activeWindowClosed && this.ageMs < var3.startupMs + var3.activeMs) {
            if (this.activeConsumer != null) {
               this.activeConsumer.onActiveTick(var3, this.currentWeaponKey, this.chargeBonus, var1, this.ageMs);
            }
         }

         if (this.ageMs >= var3.startupMs + var3.activeMs) {
            this.activeWindowClosed = true;
         }

         if (this.ageMs >= var3.totalMs()) {
            this.endOwnedAttack("completed");
         }
      } else {
         this.ageMs += TICK_MS;
         if (this.state == State.BACKSTEP || this.state == State.DASH || this.state == State.AIR_DASH
            || this.state == State.ROLL || this.state == State.WATER_LUNGE || this.state == State.SLIDE) {
            if (var0.dodgeTicks <= 0 && var0.lungeTicks <= 0 && var0.rollTicks <= 0 && var0.slideTicks <= 0) {
               this.lastDodgeEndMs = this.simNowMs;
               this.state = State.IDLE;
            }
         } else if (this.state != State.STAGGER && this.state != State.KNOCKBACK && this.state != State.KNOCKDOWN && this.state != State.HIT_REACTION && this.state != State.RELIC) {
            this.state = State.IDLE;
            this.ageMs = 0.0;
         }
      }

      this.classify(var0);
   }

   /** MIRROR pass: the legacy fields always win - this machine reads them
    * into the explicit states without ever writing them. */
   private void classify(Player var0) {
      if (var0.deathTick >= 0) {
         this.state = State.DEATH;
         this.currentAttack = null;
      } else if (this.inOwnedAttackState()) {
         // attacks hold the state until they end (tick() ends them);
         // stagger overrides everything (poise break interrupts)
         if (var0.staggerTicks > 0) {
            this.endOwnedAttack("poise-break");
            this.state = State.STAGGER;
         }
      } else {
         // R28 W6a: the place-block pose holds for its 500 ms one-shot
         // window on the sim clock, then falls through to the mirrors.
         if (this.state == State.PLACE) {
            if (this.placeStartMs >= 0.0 && this.simNowMs - this.placeStartMs <= 500.0) {
               return;
            }
            this.state = State.IDLE;
         }
         if (var0.staggerTicks > 0) {
            this.state = State.STAGGER;
         } else if (var0.parryTicks > 0) {
            this.state = State.PARRY;
         } else if (var0.lungeTicks > 0) {
            this.state = State.WATER_LUNGE;
         } else if (var0.slideTicks > 0) {
            this.state = State.SLIDE;
         } else if (var0.rollTicks > 0) {
            this.state = State.ROLL;
         } else if (var0.dodgeTicks > 0) {
            // R33B: the live dodge speaks KingTide clips - classify by the
            // OWNING clip (backstep/roll/slide/dash); the legacy executors
            // (clipIdx < 0) keep the lastDodgeWasBackstep law.
            this.state = var0.dodgeClipIdx == bf.combat.KingTide.CLIP_BACKSTEP ? State.BACKSTEP
                : var0.dodgeClipIdx == bf.combat.KingTide.CLIP_ROLL_FWD ? State.ROLL
                : var0.dodgeClipIdx == bf.combat.KingTide.CLIP_SLIDE ? State.SLIDE
                : this.lastDodgeWasBackstep ? State.BACKSTEP : State.DASH;
         } else if (var0.climbing) {
            // R28 W6c: the climb posture mirrors the climbing flag the tick's
            // climb branch re-asserts every tick (chain-head reset law).
            this.state = State.CLIMB;
         } else if (var0.gliding) {
            // R28 W6b: same mirror law for the hold-to-glide posture.
            this.state = State.GLIDE;
         } else if (var0.flying) {
            // R28 W6b: creative flight finally gets its authored fly pose
            // (was classified as grounded -> idle).
            this.state = State.FLY;
         } else if (var0.blocking) {
            this.state = State.GUARD;
         } else if (var0.hurtFlash > 0 && this.state != State.HIT_REACTION) {
            this.state = State.HIT_REACTION;
         } else if (this.state == State.HIT_REACTION && var0.hurtFlash <= 0) {
            this.state = State.IDLE;
         } else if (this.state == State.STAGGER && var0.staggerTicks <= 0
            || this.state == State.KNOCKDOWN && var0.staggerTicks <= 0
            || this.state == State.KNOCKBACK && var0.staggerTicks <= 0) {
            this.state = State.IDLE;
         } else {
            if (this.state != State.JUMP && this.state != State.FALLING && this.state != State.LANDING) {
               boolean var1 = var0.forward || var0.back || var0.left || var0.right;
               if (!var0.onGround && !var0.flying) {
                  this.state = var0.vy > 0.05 ? State.JUMP : State.FALLING;
               } else if (var0.sprinting()) {
                  this.state = State.SPRINT;
               } else if (var1) {
                  this.state = State.LOCOMOTION;
               } else if (this.state != State.RELIC) {
                  this.state = State.IDLE;
               }
            } else if (this.state == State.JUMP) {
               if (var0.vy <= 0.05) {
                  this.state = State.FALLING;
               }
            } else if (this.state == State.FALLING) {
               if (var0.onGround) {
                  this.state = State.LANDING;
               }
            } else if (this.state == State.LANDING) {
               if (this.ageMs > 100.0) {
                  this.state = State.IDLE;
               }
            }

            if (this.state == State.SPRINT || this.state == State.LOCOMOTION || this.state == State.IDLE) {
               if (!var0.onGround && !var0.flying) {
                  this.state = var0.vy > 0.05 ? State.JUMP : State.FALLING;
               }
            }
         }
      }
   }

   public void resetForTest() {
      this.state = State.IDLE;
      this.ageMs = 0.0;
      this.currentAttack = null;
      this.currentWeaponKey = null;
      this.chargeBonus = 0.0;
      this.activeWindowOpened = false;
      this.activeWindowClosed = false;
      this.swingFired = false;
      this.chainStep = 0;
      this.chainFrom = null;
      this.chainDeadlineMs = -1.0;
      this.followupDeadlineMs = -1.0;
      this.lastDodgeWasBackstep = false;
      this.lastDodgeEndMs = -1.0E9;
      this.trace.clear();
      this.actionSeq = 0;
   }
}
