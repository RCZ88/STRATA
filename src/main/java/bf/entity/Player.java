package bf.entity;

import bf.game.Blocks;
import bf.game.Tools;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.HydroField;
import bf.world.World;

public final class Player extends Entity {
   /** R15 (S10): the persistent unlock set (canon-baseline + derived) */
   public final java.util.LinkedHashSet<String> unlocks = new java.util.LinkedHashSet<>();
   /** R15 (S10): live mastery counters (parries landed etc.) */
   public final java.util.Map<String, Integer> mastery = new java.util.HashMap<>();
   /** R15: the explicit action state machine (S1). Mirrors the legacy
    * dodge/parry/stagger/guard fields and owns the new data-driven attack
    * windows (S3/S4). Ticked from tick() at 20 TPS. */
   public final PlayerActions actions = new PlayerActions();
   /** v5.8: block/item id currently held in the hotbar (set each tick from
   * GameState). Used by the renderer to stage a held-torch dynamic light. */
   public int heldItemId;
   private final World world;
   public float yaw;
   public float pitch;
   public boolean flying;
   public boolean stepAssist = true;
   public boolean forward;
   public boolean back;
   public boolean left;
   public boolean right;
   public boolean jump;
   public boolean sneak;
   public boolean sprint;
   // R28 W6: the climb + glide posture flags (re-asserted by their tick
   // branches every tick, reset at the movement-chain head; PlayerActions
   // mirrors them into CLIMB/GLIDE for the TP pose).
   public boolean climbing;
   public boolean gliding;
   /** R28 W6b: the glide's descent clamp (blocks/tick) - a gentle ~1.1 m/s
    * sink while JUMP is held in a fall. */
   public static final float GLIDE_FALL_CLAMP_BPT = -0.055F;
   public double swing;
   public float bob;
   /** v5.9.1: bob value at the START of the current tick - lets the renderer
    * interpolate the view bob like px/py/pz instead of snapping it at 20 Hz
    * (the 20 Hz snap read as a rhythmic vertical judder at 60-144 fps). */
   public float prevBob;
   public int diagBoxes;
   public String diagUnder = "-";
   public double breakProgress;
   public int breakX;
   public int breakY;
   public int breakZ;
   public boolean breaking;
   public Player.Mode mode = Player.Mode.SURVIVAL;
   public volatile boolean lanternOn;
   public boolean magBoots;
   public boolean magBootStepped;
   public int potionRegenTicks;
   public float potionRegenPerTick;
   public static final int MAX_HEALTH = 20;
   public int health = 20;
   public int armorDefense;
   public int hurtFlash;
   public int air = 200;
   public static final float MAX_STAMINA = 100.0F;
   public static final float MAX_POISE = 100.0F;
   public float stamina = 100.0F;
   public float poise = 100.0F;
   public float hydroTurbulence;
   public int staminaDelay;
   public int staggerTicks;
   public int iframes;
   public int dodgeTicks;
   /** WO2 §3 pin (measure-before-tune, baseline E3): the dodge i-frame
    * window is now the MS-EXACT canon sub-window [100,300) of the 400 ms
    * dodge (CombatClock constants). The old path assigned 6 whole ticks
    * from t=0, so the capture measured the tail at ~350 ms and the start
    * at ~0 ms - front-loaded invulnerability the canon does not grant.
    * dodgeAgeMs advances on the 20 TPS sim clock; iframes MIRRORS the ms
    * gate (0/1) so observe captures and the damage gate agree. */
   public double dodgeAgeMs;
   /** WO2 §4 (W3.3 jump row: +0.05 trauma): a Runnable hook in the
    * onPoiseBreak style - Player owns the moment, Main binds the channel. */
   public Runnable onJump;
   /** WO2 §4 (W3.3 dash/roll rows: +0.10/+0.14 trauma, +7.0 FOV): fired by
    * PlayerActions.tryDodge right after the executor succeeds - ONE site for
    * the live input path and any programmatic dodge. Boolean arg =
    * wasBackstep. Player never touches GameState; Main binds it. */
   public java.util.function.Consumer<Boolean> onDodge;
   /** R2/T3 (A4, R2-d): the five-verb event lane. Player owns the EVENTS
    * (fired by the PlayerActions executors on accept), Main binds the
    * camera/audio/HUD consumers - Player never touches GameState. */
   public java.util.function.IntConsumer onRoll;
   public Runnable onAirDash;
   public Runnable onLunge;
   public java.util.function.IntConsumer onSlide;
   public double dodgeVx;
   // R33B (design doc section 2): the R1 five-clip LIVE evasion authority.
   // dodgeClipIdx >= 0 while a KingTide.DODGE_TABLE clip owns the dodge
   // (the legacy dodge/roll/airDash executors keep dodgeClipIdx == -1 and
   // their own pinned CombatClock windows).
   public int dodgeClipIdx = -1;
   public double dodgeDirX;
   public double dodgeDirZ;
   public double dodgeVz;
   private boolean sprintLock;
   private int noPoiseDamageTicks;
   public float rig = 100.0F;
   public float rigMax = 100.0F;
   /** R18 W5: O2 armor-rate fractional accumulator (air is an int tick
    * counter; bathysphere halves the drain — 0.5/tick needs a fraction). */
   public float o2DrainFrac;
   /** R18 W5: one-shot latches for the O2 warning/gasp cues (Main drains). */
   public boolean o2WarnLatch;
   public boolean o2GaspLatch;
   /** R18 W5: armor-aware O2 drain multiplier for the live tick (read by tests). */
   public float o2DrainMult() {
      if (this.equipment == null) {
         return 1.0F;
      } else {
         int bath = this.equipment.piecesOfSet("bathysphere");
         if (bath >= 4) {
            return 0.5F; // SPEC-01 canon: the full Abyssal Seal halves drain (2.0 -> 1.0/s)
         } else {
            return bath >= 2 ? 0.75F : 1.0F; // 2-piece: half the protection
         }
      }
   }
   public int healCharges = 3;
   /** v5.9.1 PHASE 3: the 4-slot equipment panel (armor.json driven). */
   public final bf.item.Equipment equipment = new bf.item.Equipment();
   public final bf.entity.HazardSystem hazards = new bf.entity.HazardSystem();
   public int healChannelTicks = -1;
   public int parryTicks;
   public boolean blocking;
   public int dimmedTicks;
   /** v5.9.1 PHASE 3: consecutive ticks in light >= 12 while Gloomed (the
    * 2 s strip window, driven by HazardSystem). */
   public int gloomLightTicks;
   public boolean gloomStrippedCheck() {
      return this.dimmedTicks > 0;
   }
   public int relicArcCharges;
   public boolean keystoneEquipped;
   public boolean keystoneAlt;
   public int capacitorId;
   public int relicId;
   public static final float RIG_LANTERN_DRAIN = 0.0125F;
   public static final float RIG_BREATH_DRAIN = 0.1F;
   public static final float RIG_VISOR_DRAIN = 0.025F;
   public static final float RIG_REFILL = 0.5F;
   public static final float STAMINA_REGEN_PER_TICK = 1.25F;
   public static final int STAMINA_DELAY_TICKS = 12;
   public Runnable onPoiseBreak;
   private int noDamageCd;
   private int regenCd;
   private int lavaCd;
   private int drownCd;
   private int voidCd;
   private long lastDamageTick = -1000L;
   public int xp;
   public int level;
   public int deathTick = -1;
   public String lastDamageCause = "";
   private long tickNo;
   private double fallVy;
   public boolean traceOn;
   public int traceTicks;
   public int visorMode;
   // W3 (engine round 2026-12): the coyote window is ms-exact - the
   // fractional 80 ms path. The old path granted CombatClock.coyoteTicks()
   // (= Math.round(80/50) = 2 ticks = 100 ms): the rounding silently widened
   // the canon 80 ms window by 25%. The window now advances on the SAME
   // 20 TPS sim clock as the dodge age (dodgeAgeMs) and is judged against
   // COYOTE_MS directly; `coyote` remains as a tick mirror for
   // observability only (never the eligibility source again).
   private double coyoteAgeMs = -1.0; // < 0 = no coyote window
   private int coyote; // tick mirror (ceil of the remaining eligible ms)
   private int jumpBuffer;
   private boolean jumpPrev;
   private int mx;
   private int my;
   private int mz;
   private static final int JUMP_BUF = 7;
   private static final double WALK = 0.19;
   private static final double SPRINT = 0.285;
   private static final double SNEAK = 0.07;
   private static final double FLY = 0.55;
   private static final double SWIM = 0.115;
   public float eyeOffsetY;
   public Runnable onSwing;

   public void drinkPotion(float var1, float var2, float var3, int var4) {
      this.health = (int)Math.min(20.0F, (float)this.health + var1);
      this.stamina = Math.min(100.0F, this.stamina + var2);
      this.poise = Math.min(100.0F, this.poise + 4.0F);
      this.potionRegenTicks = var4;
      this.potionRegenPerTick = var4 > 0 ? var3 / (float)var4 : 0.0F;
   }

   public boolean isCreative() {
      return this.mode == Player.Mode.CREATIVE;
   }

   public boolean isSurvival() {
      return this.mode == Player.Mode.SURVIVAL;
   }

   public String setMode(Player.Mode var1) {
      if (var1 == this.mode) {
         return "already in " + var1;
      } else {
         this.mode = var1;
         this.breaking = false;
         this.breakProgress = 0.0;
         if (var1 == Player.Mode.SURVIVAL) {
            this.flying = false;
            this.vy = 0.0;
         }

         return var1 == Player.Mode.CREATIVE ? "CREATIVE" : "SURVIVAL";
      }
   }

   public boolean staggered() {
      return this.staggerTicks > 0;
   }

   public boolean canAct() {
      return this.staggerTicks <= 0;
   }

   public boolean dodge(double var1, double var3) {
      if (this.staggerTicks > 0 || this.dodgeTicks > 0 || this.rollTicks > 0) {
         return false;
      } else if (this.isSurvival() && this.stamina < DASH_STAMINA) {
         this.refuse(VERB_DASH);
         // R23 W6 (A6 feel probe, BUILD ONLY): stamina refusal site (dash).
         if (bf.debug.FeelProbe.ENABLED) {
            bf.debug.FeelProbe.noteStamina(System.nanoTime(), this.stamina, -1.0F);
         }
         return false;
      } else {
         if (this.isSurvival()) {
            this.stamina -= DASH_STAMINA;
            this.staminaDelay = STAMINA_DELAY_TICKS;
            // R23 W6 (A6 feel probe, BUILD ONLY): stamina spend site (dash).
            if (bf.debug.FeelProbe.ENABLED) {
               bf.debug.FeelProbe.noteStamina(System.nanoTime(), this.stamina, DASH_STAMINA);
            }
         }
         double var5 = Math.sqrt(var1 * var1 + var3 * var3);
         if (var5 < 1.0E-4) {
            var1 = Math.sin((double)this.yaw);
            var3 = -Math.cos((double)this.yaw);
            var5 = 1.0;
         }

         this.dodgeVx = var1 / var5 * 0.5;
         this.dodgeVz = var3 / var5 * 0.5;
         // v5.9.1 PHASE 2 + WO2 §3: dodge timing comes from the canon
         // CombatClock domain (400 ms dodge, i-frames ONLY inside the ms-exact
         // 100..300 ms sub-window - see dodgeIframesActive). No front-loaded
         // tick counter anymore; the baseline capture measured the old tail
         // at ~350 ms vs canon 300.
         this.dodgeTicks = bf.CombatClock.dodgeTicks();
         this.dodgeAgeMs = 0.0;
         this.iframes = 0;
         this.vx = this.vx + this.dodgeVx * 0.6;
         this.vz = this.vz + this.dodgeVz * 0.6;
         return true;
      }
   }

   /** WO2 §3: the canon i-frame gate - ms-exact against the sim-domain
    * dodge age, the CombatClock constants the whole engine already uses
    * (CombatClock.java:21-22). Never a rounded tick count.
    * R33B: when a KingTide clip owns the dodge, the clip's ABSOLUTE tick
    * window (invulnerableAt) is the authority instead - same ms-exact
    * grammar, per-clip windows (the R1 ruling). */
   public boolean dodgeIframesActive() {
      if (this.dodgeClipIdx >= 0) {
         if (this.dodgeTicks <= 0) {
            return false;
         }
         bf.combat.KingTide.DodgeClip var1 = bf.combat.KingTide.DODGE_TABLE[this.dodgeClipIdx];
         return var1.invulnerableAt(var1.durationTicks - this.dodgeTicks);
      }
      return this.dodgeTicks > 0
         && this.dodgeAgeMs >= bf.CombatClock.DODGE_IFRAME_START_MS
         && this.dodgeAgeMs < bf.CombatClock.DODGE_IFRAME_END_MS;
   }

   /** R33B (design doc section 2): the R1 five-clip LIVE evasion executor.
    * KingTide.DODGE_TABLE[clipIdx] owns the duration, the ABSOLUTE i-frame
    * tick window, the stamina cost, and the authored distance + ease
    * curve. Displacement integrates the curve exactly: the fire ships
    * step 1, every ager tick ships the next delta, total == distanceM.
    *
    * Entry gates: stagger/death are the CALLER's (PlayerActions); here it
    * is mutual exclusion with every committed verb. The ground clips
    * (roll_forward idx 3, slide idx 4) additionally refuse airborne /
    * water / flight - the caller falls back to the side dodge, which is
    * exactly the pinned dash-stroke water law (EngineR2Checks G-A4.5). */
   public boolean dodgeClip(int clipIdx, double dx, double dz) {
      bf.combat.KingTide.DodgeClip clip = bf.combat.KingTide.DODGE_TABLE[clipIdx];
      if (this.staggerTicks > 0 || this.dodgeTicks > 0 || this.rollTicks > 0 || this.slideTicks > 0) {
         return false;
      } else if (clipIdx == bf.combat.KingTide.CLIP_ROLL_FWD
          || clipIdx == bf.combat.KingTide.CLIP_SLIDE) {
         if (!this.onGround || this.flying || this.inWater()) {
            return false;
         }
      }

      if (this.isSurvival() && this.stamina < (float) clip.staminaCost) {
         this.refuse(VERB_DASH);
         if (bf.debug.FeelProbe.ENABLED) {
            bf.debug.FeelProbe.noteStamina(System.nanoTime(), this.stamina, -1.0F);
         }
         return false;
      } else {
         if (this.isSurvival()) {
            this.stamina -= (float) clip.staminaCost;
            this.staminaDelay = STAMINA_DELAY_TICKS;
            if (bf.debug.FeelProbe.ENABLED) {
               bf.debug.FeelProbe.noteStamina(System.nanoTime(), this.stamina, (float) clip.staminaCost);
            }
         }

         double var7 = Math.sqrt(dx * dx + dz * dz);
         if (var7 < 1.0E-4) {
            dx = Math.sin((double) this.yaw);
            dz = -Math.cos((double) this.yaw);
            var7 = 1.0;
         }

         this.dodgeDirX = dx / var7;
         this.dodgeDirZ = dz / var7;
         this.dodgeClipIdx = clipIdx;
         this.dodgeTicks = clip.durationTicks;
         this.dodgeAgeMs = 0.0;
         this.iframes = this.dodgeIframesActive() ? 1 : 0;
         // frame-0 displacement: curve step 1 (fast start, no teleport);
         // the ager ships steps 2..T from here.
         float var9 = clip.ease(1.0F / (float) clip.durationTicks);
         this.dodgeVx = this.dodgeDirX * (double) (clip.distanceM * var9);
         this.dodgeVz = this.dodgeDirZ * (double) (clip.distanceM * var9);
         return true;
      }
   }

   /** W3 (engine round 2026-12): the coyote eligibility gate - ms-exact
    * against the sim-domain coyote age (the fractional 80 ms path, same
    * grammar as CombatClock.isCoyoteEligible). Replaces every read of the
    * rounded coyoteTicks() count; the old Math.round(80/50)=2-tick grant
    * silently widened the canon window to 100 ms. */
   public boolean coyoteActive() {
      return this.coyoteAgeMs >= 0.0 && this.coyoteAgeMs <= bf.CombatClock.COYOTE_MS;
   }

   /** W3: open a fresh ms-exact coyote window (the ledge was lost or the
    * ground was just regained). `coyote` mirrors the remaining eligible
    * ticks for observability; eligibility itself reads coyoteActive(). */
   private void grantCoyote() {
      this.coyoteAgeMs = 0.0;
      this.coyote = (int)Math.ceil(bf.CombatClock.COYOTE_MS / bf.CombatClock.TICK_MS);
   }

   /** W3: consume the coyote window (a jump fired through it). */
   private void consumeCoyote() {
      this.coyoteAgeMs = -1.0;
      this.coyote = 0;
   }

   // ── R19 W3: the WATER LUNGE (the fifth movement verb, §4 C1) ────────────
   // Stamina 18 is A4's canon number. Every other constant is a PROPOSAL,
   // named and tunable (§4 protocol): 400 ms action (8 ticks), 1.5x the
   // dodge impulse, a vertical component that follows the look pitch
   // (bathysphere 4pc = full 3D swim + lunge), and NO i-frames — it is
   // mobility, not a dodge.
   public static final float WATER_LUNGE_STAMINA = 18.0F;
   public static final double WATER_LUNGE_SPEED = 0.75;
   public static final int WATER_LUNGE_TICKS = 8;

   public int lungeTicks;
   public double lungeVx;
   public double lungeVz;

   /** Dive-capable rigs only (C1: CAP_DIVE_3D_SWIM — bathysphere 4pc or a
    * rig O2 cell). A bare rig keeps the established dash-stroke dodge on Q
    * (A4's ruling: Q's behaviour is preserved, never silently rebound).
    * R2/T3: the stamina refusal now fires the exhaustion event lane. */
   public boolean waterLunge(double var1, double var3) {
      if (this.staggerTicks > 0 || this.dodgeTicks > 0 || this.rollTicks > 0 || this.lungeTicks > 0 || !this.inWater()) {
         return false;
      }
      bf.water.WaterRuntime var5 = bf.water.WaterRuntime.active();
      if (var5 == null || (var5.caps & bf.water.WaterOxygenAndTraversal.CAP_DIVE_3D_SWIM) == 0) {
         return false;
      } else if (this.isSurvival() && this.stamina < WATER_LUNGE_STAMINA) {
         this.refuse(VERB_LUNGE);
         return false;
      } else {
         if (this.isSurvival()) {
            this.stamina -= WATER_LUNGE_STAMINA;
            this.staminaDelay = STAMINA_DELAY_TICKS;
         }
         double var7 = Math.sqrt(var1 * var1 + var3 * var3);
         if (var7 < 1.0E-4) {
            var1 = Math.sin((double)this.yaw);
            var3 = -Math.cos((double)this.yaw);
            var7 = 1.0;
         }

         this.lungeVx = var1 / var7 * WATER_LUNGE_SPEED;
         this.lungeVz = var3 / var7 * WATER_LUNGE_SPEED;
         // PROPOSAL: the 3D component follows the look pitch (positive pitch
         // looks down - the renderer convention), clamped to the swim envelope.
         this.vy = Math.max(-0.28, Math.min(0.2, -Math.sin((double)this.pitch) * WATER_LUNGE_SPEED));
         this.lungeTicks = WATER_LUNGE_TICKS;
         this.vx = this.vx + this.lungeVx * 0.6;
         this.vz = this.vz + this.lungeVz * 0.6;
         return true;
      }
   }

   public void onMeleeSwing(float var1) {
      this.stamina = Math.max(0.0F, this.stamina - var1);
      this.staminaDelay = 35;
   }

   // ── R2/T3 (A4, ruling R2-d): the five-verb traversal economy ────────────
   // Q tap on ground = DASH (this dodge executor, retuned: 22 stamina,
   // 400 ms, i-frames [100,300)); Q hold 350 ms = ROLL (own 500 ms
   // executor, i-frames [120,360), 26 stamina); Q in air = AIR-DASH
   // (1 charge, refills on landing, 30 stamina); Q submerged tier>=1 =
   // WATER LUNGE (existing, 18 stamina); sprint+crouch = SLIDE
   // (12 stamina per second). Regeneration: 18/s, 24/s with lit
   // Hydro-Traction, after a 600 ms post-spend delay (12 ticks).
   public static final float DASH_STAMINA = 22.0F;
   public static final float ROLL_STAMINA = 26.0F;
   public static final float AIR_DASH_STAMINA = 30.0F;
   public static final float WATER_LUNGE_STAMINA_R2 = 18.0F;
   public static final float SLIDE_STAMINA_PER_S = 12.0F;
   public static final double SLIDE_FRICTION_PER_TICK = 0.985;
   public static final int SLIDE_MAX_TICKS = 40;
   public static final float STAMINA_REGEN_PER_S_R2 = 18.0F;
   public static final float STAMINA_REGEN_LIT_PER_S_R2 = 24.0F;
   public static final int AIR_DASH_MAX_CHARGES = 1;
   // refusal verb ids (the exhaustion event lane)
   public static final int VERB_DASH = 0;
   public static final int VERB_ROLL = 1;
   public static final int VERB_AIR_DASH = 2;
   public static final int VERB_SLIDE = 3;
   public static final int VERB_LUNGE = 4;

   /** R2/T3: the roll's own 500 ms executor state (mirrors the dodge
    * grammar: tick countdown + ms-exact age for the [120,360) i-frame
    * window; iframes MIRRORS the combined gate). */
   public int rollTicks;
   public double rollAgeMs;
   public double rollVx;
   public double rollVz;
   /** R2/T3: the air-dash charge (max 1, refills on landing). */
   public int airDashCharges = AIR_DASH_MAX_CHARGES;
   /** R2/T3: the slide's committed glide (ticks remaining). */
   public int slideTicks;
   /** R2/T3: exhaustion observability - a monotonically rising counter
    * every stamina refusal bumps (HUD + audio ride the Main-bound hook). */
   public long refusalSeq;
   public int lastRefusalVerb = -1;
   public java.util.function.IntConsumer onVerbRefused;

   public boolean rollIframesActive() {
      return this.rollTicks > 0
         && this.rollAgeMs >= bf.CombatClock.ROLL_IFRAME_START_MS
         && this.rollAgeMs < bf.CombatClock.ROLL_IFRAME_END_MS;
   }

   private void refuse(int var1) {
      this.refusalSeq++;
      this.lastRefusalVerb = var1;
      if (this.onVerbRefused != null) {
         this.onVerbRefused.accept(var1);
      }
   }

   /** the visible exhaustion state (the HUD reads this each frame). */
   public boolean exhausted() {
      return this.isSurvival() && this.stamina <= 0.01F;
   }

   /** ROLL: the Q-hold verb - its OWN 500 ms executor (CombatClock canon),
    * i-frames exactly [120,360) ms, committed (no steering inside the
    * roll; the velocity override + Physics.move stay authoritative).
    * Neutral input rolls BACKWARD (the backstep grammar). */
   public boolean roll(double var1, double var3) {
      if (this.staggerTicks > 0 || this.dodgeTicks > 0 || this.rollTicks > 0
         || this.slideTicks > 0 || !this.onGround || this.flying || this.inWater()) {
         return false;
      } else if (this.isSurvival() && this.stamina < ROLL_STAMINA) {
         this.refuse(VERB_ROLL);
         return false;
      } else {
         if (this.isSurvival()) {
            this.stamina -= ROLL_STAMINA;
            this.staminaDelay = STAMINA_DELAY_TICKS;
         }

         double var5 = Math.sqrt(var1 * var1 + var3 * var3);
         if (var5 < 1.0E-4) {
            // neutral roll = backward (the established backstep read)
            var1 = -Math.sin((double)this.yaw);
            var3 = Math.cos((double)this.yaw);
            var5 = 1.0;
         }

         this.rollVx = var1 / var5 * 0.42;
         this.rollVz = var3 / var5 * 0.42;
         this.rollTicks = bf.CombatClock.rollTicks();
         this.rollAgeMs = 0.0;
         this.iframes = 0;
         this.vx = this.vx + this.rollVx * 0.6;
         this.vz = this.vz + this.rollVz * 0.6;
         return true;
      }
   }

   /** AIR-DASH: Q in the air - one charge, refills on landing; the body
    * reuses the canon 400 ms dodge executor (same clock, same [100,300)
    * i-frames - "dash keeps 400 ms / 100-300 ms"), the CHARGE is what
    * makes it a distinct verb economically. */
   public boolean airDash(double var1, double var3) {
      if (this.staggerTicks > 0 || this.dodgeTicks > 0 || this.rollTicks > 0
         || this.onGround || this.flying || this.inWater()) {
         return false;
      } else if (this.airDashCharges < 1) {
         this.refuse(VERB_AIR_DASH);
         return false;
      } else if (this.isSurvival() && this.stamina < AIR_DASH_STAMINA) {
         this.refuse(VERB_AIR_DASH);
         return false;
      } else {
         this.airDashCharges--;
         if (this.isSurvival()) {
            this.stamina -= AIR_DASH_STAMINA;
            this.staminaDelay = STAMINA_DELAY_TICKS;
         }

         double var5 = Math.sqrt(var1 * var1 + var3 * var3);
         if (var5 < 1.0E-4) {
            var1 = Math.sin((double)this.yaw);
            var3 = -Math.cos((double)this.yaw);
            var5 = 1.0;
         }

         this.dodgeVx = var1 / var5 * 0.5;
         this.dodgeVz = var3 / var5 * 0.5;
         this.dodgeTicks = bf.CombatClock.dodgeTicks();
         this.dodgeAgeMs = 0.0;
         this.iframes = 0;
         this.vx = this.vx + this.dodgeVx * 0.6;
         this.vz = this.vz + this.dodgeVz * 0.6;
         return true;
      }
   }

   /** SLIDE: sprint+crouch - a committed low glide (no input accel inside
    * the slide, gentle friction, 12 stamina per second, sprint speed
    * carried in). The gate reads the raw SPRINT KEY (not sprinting(),
    * which the crouch leg intentionally breaks) + real motion. */
   public boolean tryStartSlide() {
      if (this.staggerTicks > 0 || this.slideTicks > 0 || this.dodgeTicks > 0
         || this.rollTicks > 0 || !this.onGround || this.flying || this.inWater()
         || !this.sprint || Math.abs(this.vx) + Math.abs(this.vz) < 0.05) {
         return false;
      } else if (this.isSurvival() && this.stamina < 1.0F) {
         this.refuse(VERB_SLIDE);
         return false;
      } else {
         this.slideTicks = SLIDE_MAX_TICKS;
         return true;
      }
   }

   public boolean sliding() {
      return this.slideTicks > 0;
   }

   public boolean sprintBlocked() {
      return this.sprintLock;
   }

   public Player(World var1) {
      this.world = var1;
   }

   public World world() {
      return this.world;
   }

   public void setPosition(double var1, double var3, double var5) {
      this.x = this.px = var1;
      this.y = this.py = var3;
      this.z = this.pz = var5;
      this.vx = this.vy = this.vz = 0.0;
   }

   // v6 GC pass: per-player scratch box refilled on every aabb() call (was a
   // fresh Aabb per call, 1-2x/tick + renderer/input probes). Audit: no caller
   // holds a Player aabb() result across another aabb() call; Physics.move()
   // consumes the box within the call.
   private final Aabb aabbScratch = new Aabb(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3);
   private static final int[][] RAIL_DIRS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

   @Override
   public Aabb aabb() {
      return this.aabbScratch.set(this.x - 0.3, this.y, this.z - 0.3, this.x + 0.3, this.y + 1.8, this.z + 0.3);
   }

   public double eyeH() {
      return this.sneak && !this.flying ? 1.5 : 1.62;
   }

   /** v5.9.1: frame-interpolated view bob for the renderer (partial 0..1). */
   public float bobAt(float var1) {
      return this.prevBob + (this.bob - this.prevBob) * var1;
   }

   public boolean sprinting() {
      return this.sprint && this.forward && !this.sneak && !this.inWater();
   }

   public boolean inWater() {
      int var1 = (int)Math.floor(this.x);
      int var2 = (int)Math.floor(this.z);
      return this.world.getBlock(var1, (int)Math.floor(this.y + 0.2), var2) == 9 || this.world.getBlock(var1, (int)Math.floor(this.y + 1.0), var2) == 9;
   }

   public boolean railAdjacent() {
      int var1 = (int)Math.floor(this.x);
      int var2 = (int)Math.floor(this.z);
      int var3 = (int)Math.floor(this.y + 0.2);
      int var4 = (int)Math.floor(this.y + 1.0);

      for (int[] var8 : RAIL_DIRS) {
         if (this.world.getBlock(var1 + var8[0], var3, var2 + var8[1]) == 188 || this.world.getBlock(var1 + var8[0], var4, var2 + var8[1]) == 193) {
            return true;
         }
      }

      return false;
   }

   /** R28 W6c: is a CLIMBABLE surface (vine 55 / bramble_vine 170 - the
    *  authored climbable set; the mag-rail lane keeps 188/193) adjacent at
    *  the feet or head level? Same probe geometry as railAdjacent. */
   public boolean climbAdjacent() {
      int var1 = (int)Math.floor(this.x);
      int var2 = (int)Math.floor(this.z);
      int var3 = (int)Math.floor(this.y + 0.2);
      int var4 = (int)Math.floor(this.y + 1.0);

      for (int[] var8 : RAIL_DIRS) {
         int var9 = this.world.getBlock(var1 + var8[0], var3, var2 + var8[1]);
         if (var9 == 55 || var9 == 170) {
            return true;
         }
         var9 = this.world.getBlock(var1 + var8[0], var4, var2 + var8[1]);
         if (var9 == 55 || var9 == 170) {
            return true;
         }
      }

      return false;
   }

   public boolean inLava() {
      int var1 = (int)Math.floor(this.x);
      int var2 = (int)Math.floor(this.z);
      return this.world.getBlock(var1, (int)Math.floor(this.y + 0.2), var2) == 75 || this.world.getBlock(var1, (int)Math.floor(this.y + 1.0), var2) == 75;
   }

   public boolean headUnder() {
      return this.world.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + this.eyeH()), (int)Math.floor(this.z)) == 9;
   }

   public boolean headInLava() {
      return this.world.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + this.eyeH()), (int)Math.floor(this.z)) == 75;
   }

   /** R18 W5: THREE-AXIS SWIM CONTROL (the S3 trench contract, S3_SWIM
    * TRAVERSAL_DESIGN.md §3): SNEAK DIVES deliberately (-0.22 m/s), JUMP
    * ascends (canon), and NO input AUTO-LEVELS toward neutral buoyancy —
    * a swimmer holds depth instead of sinking. The live branch and the
    * test seam call the SAME law (no drift possible). */
   private void swimVerticalControl() {
      if (this.sneak) {
         this.vy = Math.max(this.vy - 0.05, -0.22);
      } else if (this.jump) {
         this.vy = Math.min(this.vy + 0.055, 0.14);
      } else {
         this.vy += (0.0 - this.vy) * 0.12;
      }

      this.vy = Math.clamp(this.vy * 0.92, -0.28, 0.16);
   }

   /** R18 W5 test seam: one free-swim vertical control step (battery-pinned;
    * never called by the game). */
   public void swimTickForTest() {
      this.swimVerticalControl();
   }

   /** R18 W5 test seam: one canon breath tick (air 1/tick headUnder).
    * Pins the 10 s curve; never called by the game. */
   public void breathTickForTest(boolean headUnder) {
      if (headUnder) {
         this.air--;
      } else {
         this.air = Math.min(200, this.air + 6);
      }
   }

   public void startSwing() {
      this.swing = 1.0;
      if (this.onSwing != null) {
         this.onSwing.run();
      }
   }

   public int xpToNext() {
      return 15 + this.level * 10;
   }

   public void grantXp(int var1) {
      for (this.xp += var1; this.xp >= this.xpToNext(); this.lastDamageTick = this.tickNo) {
         this.xp = this.xp - this.xpToNext();
         this.level++;
         this.health = 20;
      }
   }

   public boolean damage(int var1, String var2) {
      if (this.isCreative()) {
         return false;
      } else if (var1 <= 0 || this.noDamageCd > 0) {
         return false;
      } else if (this.iframes > 0 || this.dodgeIframesActive() || this.rollIframesActive()) {
         return false;
      } else {
         this.healChannelTicks = -1;
         if (this.blocking) {
            this.stamina -= (float)var1 * 0.8F;
            if (this.stamina <= 0.0F) {
               this.stamina = 0.0F;
               this.sprintLock = true;
               this.staggerTicks = Math.max(this.staggerTicks, 30);
               this.blocking = false;
            }

            var1 = Math.max(1, (int)Math.round((double)var1 * 0.7));
         }

         if (this.armorDefense > 0) {
            var1 = Math.max(1, var1 - this.armorDefense);
         }

         // v5.9.1 PHASE 3: equipment DR (percentage, canon-capped 0.75) on top
         // of the legacy flat defense, with poise resistance softening the
         // stagger window.
         if (!this.equipment.isEmpty()) {
            float varDR = this.equipment.drTotal();
            if (varDR > 0.0F) {
               var1 = Math.max(1, Math.round((float)var1 * (1.0F - varDR)));
            }
         }

         this.health -= var1;
         this.noDamageCd = 10;
         this.hurtFlash = 14;
         this.regenCd = 100;
         this.lastDamageTick = this.tickNo;
         this.lastDamageCause = var2;
         this.applyPoiseDamage((float)var1 * 2.4F);
         if (this.health <= 0) {
            this.health = 0;
            this.deathTick = (int)this.tickNo;
         }

         return true;
      }
   }

   public void applyPoiseDamage(float var1) {
      if (!(var1 <= 0.0F)) {
         // v5.9.1 PHASE 3: armor poise resistance (set bonus at 2+ pieces).
         if (!this.equipment.isEmpty()) {
            float varPR = this.equipment.poiseResist();
            if (varPR > 0.0F) {
               var1 *= 1.0F - Math.min(0.9F, varPR);
            }
         }

         this.poise -= var1;
         this.noPoiseDamageTicks = 45;
         if (this.poise <= 0.0F) {
            this.poise = 40.0F;
            this.staggerTicks = 45;
            // R23 W6 (A6 feel probe, BUILD ONLY): poise site - the break.
            if (bf.debug.FeelProbe.ENABLED) {
               bf.debug.FeelProbe.notePoise(System.nanoTime(), this.poise, 100.0F);
            }
            this.iframes = Math.max(this.iframes, 6);
            if (this.onPoiseBreak != null) {
               this.onPoiseBreak.run();
            }
         }
      }
   }

   public boolean recentlyHurt() {
      return this.tickNo - this.lastDamageTick < 60L;
   }

   private void survivalTick() {
      if (this.noDamageCd > 0) {
         this.noDamageCd--;
      }

      if (this.hurtFlash > 0) {
         this.hurtFlash--;
      }

      if (this.deathTick < 0) {
         if (this.inLava() && this.lavaCd-- <= 0) {
            this.lavaCd = 10;
            this.damage(3, "Melted in lava");
         }

         if (this.y < -2.0 && this.voidCd-- <= 0) {
            this.voidCd = 5;
            this.damage(5, "Fell out of the world");
         }

         boolean var1 = this.headUnder();
         if (var1) {
            // R18 W5: breath drains at the canon 10 s curve (1/tick); the
            // ARMOR-AWARE O2 economy applies to the RIG drain (SPEC-01: the
            // full bathysphere set halves 2.0 -> 1.0/s; 2 pieces x0.75).
            this.air--;
            if (this.air <= 0 && this.drownCd-- <= 0) {
               this.drownCd = 20;
               this.damage(2, "Drowned");
            }

            // R18 W5: the ARMOR-AWARE O2 economy applies to the RIG drain
            // (SPEC-01: the full bathysphere set halves 2.0 -> 1.0/s; 2
            // pieces x0.75). R19 W3: in Tier 2 (> 20 m) the region pressure
            // multiplier (A1 computePressure: 2.0 base step + slope per m of
            // excess depth) multiplies the rig drain as well — a pure
            // addition; identity (1.0x) everywhere shallower.
            float o2Mult = this.o2DrainMult();
            bf.water.WaterRuntime varWr = bf.water.WaterRuntime.active();
            if (varWr != null) {
               o2Mult *= varWr.pressure.o2DrainMult;
            }
            this.rig = Math.max(0.0F, this.rig - 0.1F * o2Mult);
            if (this.rig <= 0.0F && this.drownCd-- <= 0) {
               this.drownCd = 4;
               this.damage(1, "Rig dead - drowned");
            }
         } else {
            this.air = Math.min(200, this.air + 6);
            this.o2DrainFrac = 0.0F;
            // R18 W5: surfacing after a low-air dive gasps (the latch resets
            // only after the cue fired — Main reads o2GaspLatch)
         }

         if (this.lanternOn) {
            this.rig = Math.max(0.0F, this.rig - 0.0125F);
         }

         if (this.visorMode > 0) {
            this.rig = Math.max(0.0F, this.rig - 0.025F);
         }

         if (this.world != null) {
            int var2 = Math.max(
               this.world.getBlk((int)Math.floor(this.x), (int)Math.floor(this.y + 1.0), (int)Math.floor(this.z)),
               this.world.getBlk((int)Math.floor(this.x), (int)Math.floor(this.y + 1.6), (int)Math.floor(this.z))
            );
            if (var2 >= 12) {
               this.rig = Math.min(this.rigMax, this.rig + 0.5F);
               if (this.dimmedTicks > 0) {
                  this.dimmedTicks = 0;
               }
            }
         }

         if (this.dimmedTicks > 0) {
            this.dimmedTicks--;
         }

         if (this.healChannelTicks > 0) {
            this.healChannelTicks--;
            if (this.healChannelTicks == 0 && this.healCharges > 0) {
               this.healCharges--;
               this.health = Math.min(20, this.health + 8);
            }
         }

         if (this.health > 0 && this.health < 20 && this.regenCd-- <= 0 && !this.recentlyHurt() && !this.inLava()) {
            this.regenCd = 50;
            this.health = Math.min(20, this.health + 1);
         }

         if (this.iframes > 0) {
            this.iframes--;
         }

         if (this.staggerTicks > 0) {
            this.staggerTicks--;
         }

         if (this.dodgeTicks > 0) {
            this.dodgeTicks--;
            // WO2 §3: advance the ms-exact dodge age; iframes mirrors the
            // canon [100,300) gate for the observe capture + damage checks.
            this.dodgeAgeMs += bf.CombatClock.TICK_MS;
            if (this.dodgeClipIdx >= 0) {
               // R33B: the R1 clip curve advances with the countdown. The
               // movement override consumes dodgeVx AFTER this ager inside
               // the SAME tick, so the k-th ager tick ships curve step k
               // (stepsShipped = duration - dodgeTicks = k): delta =
               // D*(d(k/T) - d((k-1)/T)) integrates to the authored
               // distance EXACTLY (the fire-time velocity equals step 1
               // and is overwritten by the identical value here).
               bf.combat.KingTide.DodgeClip varC = bf.combat.KingTide.DODGE_TABLE[this.dodgeClipIdx];
               int varTotal = varC.durationTicks;
               int varSteps = varTotal - this.dodgeTicks;
               float varDNow = varC.ease((float) varSteps / (float) varTotal);
               float varDPrev = varC.ease((float) (varSteps - 1) / (float) varTotal);
               double varStep = (double) varC.distanceM * (double) (varDNow - varDPrev);
               this.dodgeVx = this.dodgeDirX * varStep;
               this.dodgeVz = this.dodgeDirZ * varStep;
               if (this.dodgeTicks <= 0) {
                  this.dodgeClipIdx = -1;
               }
            }
            this.iframes = this.dodgeIframesActive() ? 1 : 0;
         }

         // R2/T3: the roll's own 500 ms executor advances on the same 20 TPS
         // clock; iframes mirrors the combined ms gate ([120,360) roll,
         // [100,300) dash - the verbs are mutually exclusive by entry gate).
         if (this.rollTicks > 0) {
            this.rollTicks--;
            this.rollAgeMs += bf.CombatClock.TICK_MS;
            this.iframes = this.rollIframesActive() ? 1 : 0;
         }

         if (this.parryTicks > 0) {
            this.parryTicks--;
         }

         if (this.staminaDelay > 0) {
            this.staminaDelay--;
         } else {
            // R2/T3 (A4): the canon regen is 18/s; a lit Hydro-Traction set
            // (vanguard_sluice 4pc - the WaterRuntime's own Hydro-Traction
            // state, the same read the hydro drag lane uses) regens 24/s.
            float r2regen = STAMINA_REGEN_PER_S_R2 / 20.0F;
            bf.water.WaterRuntime varWrR2 = bf.water.WaterRuntime.active();
            if (varWrR2 != null && varWrR2.vanguardSluicePieces >= 4) {
               r2regen = STAMINA_REGEN_LIT_PER_S_R2 / 20.0F;
            }

            this.stamina = Math.min(100.0F, this.stamina + r2regen);
         }

         if (this.stamina <= 0.01F) {
            this.sprintLock = true;
         }

         if (this.sprintLock && this.stamina >= 20.0F) {
            this.sprintLock = false;
         }

         if (this.noPoiseDamageTicks > 0) {
            this.noPoiseDamageTicks--;
         } else if (this.poise < 100.0F) {
            this.poise = Math.min(100.0F, this.poise + 0.8F);
         }
      }
   }

   public void revive(double var1, double var3, double var5) {
      this.setPosition(var1, var3, var5);
      this.health = 20;
      this.air = 200;
      this.deathTick = -1;
      this.hurtFlash = 0;
      this.xp = (int)((double)this.xp * 0.75);
   }

   public void cancelMining() {
      this.breaking = false;
      this.breakProgress = 0.0;
      this.mx = Integer.MIN_VALUE;
   }

   public boolean advanceMining(int var1, int var2, int var3, int var4, int var5, boolean var6) {
      if (var6 && var5 > 0 && !(Blocks.hardness(var5) < 0.0F)) {
         if (this.mx != var2 || this.my != var3 || this.mz != var4) {
            this.mx = var2;
            this.my = var3;
            this.mz = var4;
            this.breakProgress = 0.0;
         }

         this.breaking = true;
         this.breakX = var2;
         this.breakY = var3;
         this.breakZ = var4;
         if (this.isCreative()) {
            this.breakProgress = 0.0;
            this.breaking = false;
            return true;
         } else {
            float var7 = Tools.miningSpeed(var1, var5);
            double var8 = Math.max(2.0, (double)Blocks.hardness(var5) * 7.0 / (double)var7);
            this.breakProgress += 1.0 / var8;
            if (this.breakProgress >= 1.0) {
               this.breakProgress = 0.0;
               this.breaking = false;
               return true;
            } else {
               return false;
            }
         }
      } else {
         this.cancelMining();
         return false;
      }
   }

   public boolean seabedNear() {
      int var1 = (int)Math.floor(this.x);
      int var2 = (int)Math.floor(this.z);

      for (int var3 = 0; var3 <= 1; var3++) {
         int var4 = (int)Math.floor(this.y) - var3;
         if (this.world.getBlock(var1, var4, var2) > 0 && Blocks.solid(this.world.getBlock(var1, var4, var2))) {
            return true;
         }
      }

      return false;
   }

   @Override
   public void tick() {
      this.px = this.x;
      this.py = this.y;
      this.pz = this.z;
      this.prevBob = this.bob;
      this.tickNo++;
      this.swing = Math.max(0.0, this.swing - 0.12);
      this.survivalTick();
      // R15 (S1): the action FSM steps on the authoritative 20 TPS clock;
      // windows are fractional ms, never rounded
      this.actions.tick(this, (double)this.tickNo * PlayerActions.TICK_MS);
      if (this.potionRegenTicks > 0) {
         this.potionRegenTicks--;
         this.health = (int)Math.min(20.0F, (float)this.health + this.potionRegenPerTick);
      }

      if (this.flying && this.isSurvival()) {
         this.flying = false;
         this.vy = 0.0;
      }

      boolean var1 = this.inWater();
      double var2 = Math.sin((double)this.yaw);
      double var4 = Math.cos((double)this.yaw);
      double var6 = 0.0;
      double var8 = 0.0;
      if (this.forward) {
         var6 += var2;
         var8 += -var4;
      }

      if (this.back) {
         var6 += -var2;
         var8 += var4;
      }

      if (this.left) {
         var6 += -var4;
         var8 += -var2;
      }

      if (this.right) {
         var6 += var4;
         var8 += var2;
      }

      double var10 = Math.sqrt(var6 * var6 + var8 * var8);
      if (var10 > 1.0E-6) {
         var6 /= var10;
         var8 /= var10;
      }

      boolean var12 = this.sprinting() && !this.sprintLock;
      if (this.isSurvival() && var12 && var10 > 0.0) {
         this.stamina = Math.max(0.0F, this.stamina - 0.3F);
         this.staminaDelay = Math.max(this.staminaDelay, 25);
      }

      // v5.6.3 (canon Track 1): sprint (LEFT CTRL) boosts FLIGHT speed too - previously flying ignored
      // sprint entirely, and holding sprint while flying actually DESCENDED (bug).
      double var13 = this.flying ? (this.sprint ? 1.15 : 0.55) : (var1 ? 0.115 : (this.sneak ? 0.07 : (var12 ? 0.285 : 0.19)));
      if (this.staggerTicks > 0 && !this.flying) {
         var13 *= 0.35F;
      }

      if (this.jump && !this.jumpPrev) {
         this.jumpBuffer = bf.CombatClock.bufferTicks();
      }

      this.jumpPrev = this.jump;
      if (this.jumpBuffer > 0) {
         this.jumpBuffer--;
      }

      // R28 W6: the climb/glide posture flags reset here (chain head) -
      // whichever branch owns the tick re-asserts its own flag below.
      this.climbing = false;
      this.gliding = false;

      if (this.coyoteAgeMs >= 0.0) {
         // W3: advance the ms-exact coyote age on the 20 TPS sim clock
         // (mirrors the dodge age advance below) and expire once older
         // than the canon 80 ms - the fractional path, not the rounded
         // coyoteTicks() count.
         this.coyoteAgeMs += bf.CombatClock.TICK_MS;
         if (this.coyoteAgeMs > bf.CombatClock.COYOTE_MS) {
            this.coyoteAgeMs = -1.0;
            this.coyote = 0;
         } else {
            this.coyote = (int)Math.ceil((bf.CombatClock.COYOTE_MS - this.coyoteAgeMs) / bf.CombatClock.TICK_MS);
         }
      }

      if (this.flying) {
         this.vx = this.vx + (var6 * var13 - this.vx) * 0.25;
         this.vz = this.vz + (var8 * var13 - this.vz) * 0.25;
         // v5.6.1: vertical flight is jump=up, sneak=down; sprint no longer descends
         double var15 = this.jump ? 0.42 : (this.sneak ? -0.42 : 0.0);
         this.vy = this.vy + (var15 - this.vy) * 0.3;
      } else if (var1) {
         if (this.magBoots && this.seabedNear()) {
            double var32 = this.sneak ? 0.07 : (var12 ? 0.285 : 0.19);
            double var17 = this.onGround ? 0.55 : 0.085;
            this.vx = this.vx + (var6 * var32 - this.vx) * var17;
            this.vz = this.vz + (var8 * var32 - this.vz) * var17;
            this.vy = Math.max(this.vy - 0.10800000000000001, -3.6);
            if (this.jumpBuffer > 0 && this.staggerTicks <= 0 && (this.onGround || this.coyoteActive())) {
               this.vy = 0.42;
               this.jumpBuffer = 0;
               this.consumeCoyote();
               this.onGround = false;
               if (this.isSurvival()) {
                  this.stamina = Math.max(0.0F, this.stamina - 6.0F);
                  this.staminaDelay = Math.max(this.staminaDelay, 20);
               }
            } else if (this.jump) {
               this.vy = Math.min(this.vy + 0.075, 0.28);
               if (this.isSurvival()) {
                  this.stamina = Math.max(0.0F, this.stamina - 0.15F);
               }
            }

            if (this.onGround && Math.abs(this.vx) + Math.abs(this.vz) > 0.05 && this.tickNo % 10L == 0L) {
               this.magBootStepped = true;
            }
         } else {
            this.vx = this.vx + (var6 * var13 - this.vx) * 0.2;
            this.vz = this.vz + (var8 * var13 - this.vz) * 0.2;
            this.swimVerticalControl();
            // R19 W3 (C1): the region current couples as a bounded velocity
            // blend in FREE SWIM — the curl gyre drives the drift target and
            // the undertow term fights the auto-level, so a diver in a
            // draining column must actively swim up. Mag-Boot anchored rigs
            // get a zeroed field (WaterRuntime feeds the anchor state).
            // R21: the target now ALSO carries the local CA flow
            // (caFlowXMs/caFlowZMs) — the same neighbour gradient the water
            // mesh bakes into its visible outflow — so a river that LOOKS
            // like it is racing down a channel now PUSHES the swimmer
            // downstream. Combined magnitude clamps at 2.5 m/s.
            bf.water.WaterRuntime varWr = bf.water.WaterRuntime.active();
            if (varWr != null && !varWr.current.zeroedByMagBoot) {
               double varCurX = (double)(varWr.current.velX * bf.water.WaterRuntime.MPS_TO_BLOCKS_PER_TICK)
                              + (double)(varWr.caFlowXMs * bf.water.WaterRuntime.MPS_TO_BLOCKS_PER_TICK);
               double varCurZ = (double)(varWr.current.velZ * bf.water.WaterRuntime.MPS_TO_BLOCKS_PER_TICK)
                              + (double)(varWr.caFlowZMs * bf.water.WaterRuntime.MPS_TO_BLOCKS_PER_TICK);
               double varCurMag = Math.sqrt(varCurX * varCurX + varCurZ * varCurZ);
               if (varCurMag > 0.125) {
                  varCurX = varCurX / varCurMag * 0.125;
                  varCurZ = varCurZ / varCurMag * 0.125;
               }

               this.vx = this.vx + (varCurX - this.vx) * bf.water.WaterRuntime.CURRENT_HORIZONTAL_BLEND;
               this.vz = this.vz + (varCurZ - this.vz) * bf.water.WaterRuntime.CURRENT_HORIZONTAL_BLEND;
               if (varWr.current.undertowActive) {
                  double varCurY = (double)(varWr.current.velY * bf.water.WaterRuntime.MPS_TO_BLOCKS_PER_TICK);
                  this.vy = this.vy + (varCurY - this.vy) * bf.water.WaterRuntime.CURRENT_VERTICAL_BLEND;
               }
            }
         }

         if (this.world != null) {
            HydroField.Sample var33 = HydroField.sample(this.world, this.x, this.y, this.z, this.world.dayTime);
            // R19 W3: HYDRO-TRACTION — vanguard_sluice 4pc cuts the hydro
            // drag gain 40% (canon, A1 contract; partial sets grant nothing).
            float varDg = 0.9F;
            bf.water.WaterRuntime varWr2 = bf.water.WaterRuntime.active();
            if (varWr2 != null && varWr2.vanguardSluicePieces >= 4) {
               varDg = 0.54F;
            }

            float[] var16 = HydroField.dragImpulse(var33, this.vx, this.vz, 1.0, varDg);
            this.vx = this.vx + (double)var16[0];
            this.vz = this.vz + (double)var16[1];
            this.vy = this.vy + Math.clamp((double)var33.vy * 0.25, -0.01, 0.01);
            this.hydroTurbulence = var33.turbulence;
         }
      } else if (this.climbAdjacent() && !this.flying) {
         // R28 W6c: CLIMB - vines / bramble curtains. Same contract as the
         // mag-rail branch it mirrors: JUMP climbs up, SNEAK descends, move
         // keys shift + nudge upward, survival stamina drains on the
         // ascent; releasing everything holds position. Detach happens
         // naturally when no climbable block remains (the branch stops
         // matching and gravity reclaims), and the buffered jump gives a
         // small mantle hop at the top.
         double var34 = this.jump ? 0.24 : (this.sneak ? -0.2 : 0.0);
         this.vy = this.vy + (var34 - this.vy) * 0.4;
         this.vx *= 0.82;
         this.vz *= 0.82;
         if (this.forward || this.back || this.left || this.right) {
            this.vy += 0.004;
         }

         if (this.jump && this.isSurvival()) {
            this.stamina = Math.max(0.0F, this.stamina - 0.20F);
            this.staminaDelay = Math.max(this.staminaDelay, 10);
         }

         this.climbing = true;
         this.onGround = false;
      } else if (this.railAdjacent()) {
         double var34 = this.jump ? 0.24 : (this.sneak ? -0.2 : 0.0);
         this.vy = this.vy + (var34 - this.vy) * 0.4;
         this.vx *= 0.82;
         this.vz *= 0.82;
         if (this.forward || this.back || this.left || this.right) {
            this.vy += 0.004;
         }

         if (this.jump && this.isSurvival()) {
            this.stamina = Math.max(0.0F, this.stamina - 0.25F);
            this.staminaDelay = Math.max(this.staminaDelay, 10);
         }

         if (Math.abs(this.vy) > 0.05 && this.tickNo % 8L == 0L) {
            this.magBootStepped = true;
         }

         this.onGround = false;
      } else if (this.slideTicks > 0 && this.onGround && !this.flying && !var1) {
         // R2/T3: SLIDE - the committed low glide. No input acceleration
         // inside the slide: gentle friction only, 12 stamina per second,
         // ends on release (sprint/crouch lifted), on leaving the ground,
         // or at zero stamina (the sprint lock also ends it).
         this.slideTicks--;
         if (this.isSurvival()) {
            this.stamina = Math.max(0.0F, this.stamina - SLIDE_STAMINA_PER_S / 20.0F);
            this.staminaDelay = Math.max(this.staminaDelay, STAMINA_DELAY_TICKS);
         }

         this.vy = Math.max(this.vy - 0.08, -3.6);
         if (this.slideTicks <= 0 || !this.sprint || !this.sneak || this.stamina <= 0.0F) {
            this.slideTicks = 0;
            this.vx += (var6 * var13 - this.vx) * 0.35;
            this.vz += (var8 * var13 - this.vz) * 0.35;
         } else {
            this.vx *= SLIDE_FRICTION_PER_TICK;
            this.vz *= SLIDE_FRICTION_PER_TICK;
         }
      } else {
         double var35 = this.onGround ? 0.55 : 0.085;
         this.vx = this.vx + (var6 * var13 - this.vx) * var35;
         this.vz = this.vz + (var8 * var13 - this.vz) * var35;
         this.vy = Math.max(this.vy - 0.08, -3.6);
         // R28 W6b: GLIDE - hold JUMP while falling: the descent clamps to
         // a gentle ~1.1 m/s sink, the move keys keep steering authority
         // through var35 air control, and survival stamina bleeds slowly
         // (1.6/s). Release / landing / water / fly all exit through the
         // branch structure (the flags reset at the chain head).
         if (this.jump && !this.onGround && this.vy < -0.05 && this.stamina > 0.0F) {
            this.gliding = true;
            this.vy = Math.max(this.vy, (double)GLIDE_FALL_CLAMP_BPT);
            if (this.isSurvival()) {
               this.stamina = Math.max(0.0F, this.stamina - 0.08F);
               this.staminaDelay = Math.max(this.staminaDelay, 6);
            }
         }
         if (this.jumpBuffer > 0 && this.staggerTicks <= 0 && (this.onGround || this.coyoteActive())) {
            this.vy = 0.42;
            this.jumpBuffer = 0;
            this.consumeCoyote();
            this.onGround = false;
            if (this.isSurvival()) {
               this.stamina = Math.max(0.0F, this.stamina - 6.0F);
               this.staminaDelay = Math.max(this.staminaDelay, 20);
            }

            if (var12 && var10 > 0.0) {
               this.vx += var6 * 0.18;
               this.vz += var8 * 0.18;
            }

            // WO2 §4 (W3.3 jump row): Main binds the camera moment (+0.05
            // trauma) through the hook - Player never touches GameState.
            if (this.onJump != null) {
               this.onJump.run();
            }
         }
      }

      if (this.dodgeTicks > 0 && !this.flying) {
         this.vx = this.dodgeVx;
         this.vz = this.dodgeVz;
      }

      // R2/T3: the roll's committed velocity override (same authority as
      // the dodge override - Physics.move stays the collision truth).
      if (this.rollTicks > 0 && !this.flying) {
         this.vx = this.rollVx;
         this.vz = this.rollVz;
      }

      // R19 W3: the WATER LUNGE velocity override (the dodge override's
      // sibling; releases if the lunge carries the diver out of the water).
      if (this.lungeTicks > 0 && !this.flying) {
         this.lungeTicks--;
         if (this.inWater()) {
            this.vx = this.lungeVx;
            this.vz = this.lungeVz;
         } else {
            this.lungeTicks = 0;
         }
      }

      double var36 = this.y;
      boolean var37 = this.jumpBuffer > 0 && (this.onGround || this.coyoteActive()) && !this.flying;
      Physics.MoveResult var18 = Physics.move(
         this.world, this.aabb(), this.vx, this.vy, this.vz, false, this.onGround && !this.sneak && !this.flying && this.stepAssist
      );
      double var19 = var18.x - this.x;
      double var21 = var18.z - this.z;
      this.x = var18.x;
      this.y = var18.y;
      this.z = var18.z;
      double var23 = this.y - var36;
      if (var18.stepped && var23 > 0.01 && var23 <= 0.5) {
         this.eyeOffsetY -= (float)var23;
      }

      this.diagBoxes = var18.boxesChecked;
      if (var18.hitX) {
         this.vx = 0.0;
      }

      if (var18.hitZ) {
         this.vz = 0.0;
      }

      if (var18.hitY) {
         if (this.vy < 0.0) {
            this.grantCoyote();
         }

         this.vy = 0.0;
      }

      boolean var25 = this.onGround;
      this.onGround = var18.onGround;
      // v6 GC pass: Physics.move hands out a reusable result; hoist the fields
      // read after the ground-probe move below so the second move() cannot
      // clobber them (values identical - read earlier from the same object).
      boolean mrHitY = var18.hitY;
      boolean mrStepped = var18.stepped;
      int mrBoxes = var18.boxesChecked;
      if (var25 && !this.onGround && !var37 && !this.flying && this.vy <= 0.0 && !this.inWater()) {
         Physics.MoveResult var26 = Physics.move(this.world, this.aabb(), 0.0, -0.375, 0.0, false, false);
         if (var26.onGround && var36 - var26.y <= 0.375) {
            double var27 = this.y - var26.y;
            this.y = var26.y;
            this.onGround = true;
            this.vy = Math.min(this.vy, 0.0);
            this.eyeOffsetY += (float)var27;
         }
      }

      if (this.vy < -0.05) {
         this.fallVy = this.vy;
      }

      if (!var25 && this.onGround) {
         this.grantCoyote();
      }

      if (var25 && !this.onGround && this.vy <= 0.0 && !this.flying && !this.inWater() && !this.coyoteActive()) {
         this.grantCoyote();
      }

      if (!var25 && this.onGround && !this.flying) {
         // R2/T3: landing refills the air-dash charge (ruling R2-d).
         this.airDashCharges = AIR_DASH_MAX_CHARGES;
         double var38 = Math.max(0.0, this.fallVy * this.fallVy / 0.16);
         if (var38 > 3.5 && this.fallVy < -0.4) {
            int var28 = (int)Math.floor(var38 - 3.0);
            if (var28 > 0) {
               this.damage(var28, "Fell from a high place");
            }
         }
      }

      if (mrHitY && this.vy > 0.0) {
         this.vy = 0.0;
      }

      double var39 = Math.sqrt(var19 * var19 + var21 * var21);
      if (this.onGround && var39 > 0.01) {
         this.bob += (float)var39 * 1.6F;
      } else {
         this.bob *= 0.86F;
         if (this.bob < 0.001F) {
            this.bob = 0.0F;
         }

         if (this.prevBob < 0.001F) {
            this.prevBob = 0.0F;
         }
      }

      int var40 = (int)Math.floor(this.x);
      int var29 = (int)Math.floor(this.y - 0.2);
      int var30 = (int)Math.floor(this.z);
      int var31 = this.world.getBlock(var40, var29, var30);
      this.diagUnder = var31 > 0 ? Blocks.name(var31) : (var31 == 0 ? "air" : "-");
      if (this.traceOn) {
         this.traceTicks++;
         if (this.traceTicks % 10 == 0) {
            System.out
               .printf(
                  "[trace t%d] pos=(%.3f, %.3f, %.3f) v=(%.3f, %.3f, %.3f) ground=%s step=%d boxes=%d%n",
                  this.tickNo,
                  this.x,
                  this.y,
                  this.z,
                  this.vx,
                  this.vy,
                  this.vz,
                  this.onGround,
                  mrStepped ? 1 : 0,
                  mrBoxes
               );
         }
      }
   }

   public static enum Mode {
      SURVIVAL,
      CREATIVE;
   }
}
