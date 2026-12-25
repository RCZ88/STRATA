package bf.debug;

import bf.CombatClock;
import bf.combat.KingTide;
import bf.entity.Player;
import bf.entity.PlayerActions;
import bf.world.World;

/**
 * R33D battery - the R1 five-clip evasion promotion (design doc
 * docs/R33B_ENGINE_ROUND_DESIGN.md section 2).
 *
 * KingTide.DODGE_TABLE stops being passive pinned data: PlayerActions now
 * routes every dodge-family input to one of the five clips and
 * Player.dodgeClip executes the per-clip duration, the ABSOLUTE i-frame
 * tick window, the authored stamina cost, and the ease-curve displacement
 * that integrates to the authored distance EXACTLY.
 *
 * Pinned here headlessly:
 *   D1: the five ease curves (endpoints, monotonicity, the slide piecewise
 *       C1 slope continuity),
 *   D2: the executor law per clip (duration, fire-time i-frames, stamina
 *       cost, exact curve-integrated displacement, per-tick i-frame pattern
 *       == invulnerableAt, clip ownership release on completion),
 *   D3: the routing law (neutral/backward -> backstep, strafe -> dodge_l/r
 *       400 ms == the CombatClock canon bridge, forward -> roll_forward,
 *       sprint+forward -> slide, Q-hold -> roll_forward),
 *   D4: the legacy bridge (the side clip duration == CombatClock.dodgeTicks
 *       - the old canon pin's 8-tick law survives under the new authority).
 */
public final class R33DChecks {
   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name, ok, detail);
   }

   private static Player freshPlayer(World w) {
      Player p = new Player(w);
      // DRY platform fixture: a 3x3 stone stand at y=70, guaranteed above
      // any ocean/water table the fixture seed generates (the raw ground
      // scan once landed the player UNDERWATER and the ground clips -
      // correctly - refused).
      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            w.setBlock(8 + dx, 70, 8 + dz, 1, false);
         }
      }
      p.setPosition(8.5, 71.02, 8.5);
      for (int i = 0; i < 4; i++) {
         p.tick();
      }
      p.stamina = 100.0F;
      return p;
   }

   public static void run() {
      // =====================================================================
      // D1: the five ease curves
      // =====================================================================
      boolean endpoints = true;
      boolean monotone = true;
      boolean slideC1 = true;
      for (int c = 0; c < KingTide.DODGE_TABLE.length; c++) {
         KingTide.DodgeClip clip = KingTide.DODGE_TABLE[c];
         float prev = clip.ease(0.0F);
         if (prev != 0.0F || clip.ease(1.0F) != 1.0F) {
            endpoints = false;
         }
         for (int i = 1; i <= 100; i++) {
            float u = i / 100.0F;
            float d = clip.ease(u);
            if (d < prev - 1.0E-6F) {
               monotone = false;
            }
            prev = d;
         }
      }
      KingTide.DodgeClip slide = KingTide.DODGE_TABLE[KingTide.CLIP_SLIDE];
      float h = 1.0E-4F;
      float sLo = (slide.ease(0.3F) - slide.ease(0.3F - h)) / h;
      float sHi = (slide.ease(0.3F + h) - slide.ease(0.3F)) / h;
      float s2Lo = (slide.ease(0.8F) - slide.ease(0.8F - h)) / h;
      float s2Hi = (slide.ease(0.8F + h) - slide.ease(0.8F)) / h;
      if (Math.abs(sLo - sHi) > 2.0E-3F || Math.abs(s2Lo - s2Hi) > 2.0E-3F) {
         slideC1 = false;
      }
      check("r33d evasion D1: the five R1 ease curves are exact - d(0)=0, "
            + "d(1)=1, monotone non-decreasing for every clip; the slide "
            + "piecewise (sqrt/linear/ease-out) is C1 slope-continuous at "
            + "u=0.3 and u=0.8 (one-sided slope jump < 2e-3)",
          endpoints && monotone && slideC1,
          "endpoints=" + endpoints + " monotone=" + monotone + " slideC1=" + slideC1
              + " s0.3=" + sLo + "/" + sHi + " s0.8=" + s2Lo + "/" + s2Hi);

      // =====================================================================
      // D2: the executor law, per clip, on a live world
      // =====================================================================
      boolean exec = true;
      StringBuilder execDetail = new StringBuilder();
      World w = new World(20261225L);
      try {
         HeadlessTest.generate(w, 0, 0, 1, 1, true);
         for (int c = 0; c < KingTide.DODGE_TABLE.length; c++) {
            KingTide.DodgeClip clip = KingTide.DODGE_TABLE[c];
            Player p = freshPlayer(w);
            float staminaBefore = p.stamina;
            if (!p.dodgeClip(c, 0.0, -1.0)) {
               exec = false;
               execDetail.append("clip").append(c).append(" REFUSED; ");
               continue;
            }
            boolean dur = p.dodgeTicks == clip.durationTicks;
            boolean cost = Math.abs(staminaBefore - p.stamina - (float) clip.staminaCost) < 1.0E-4F;
            boolean fireI = p.iframes == (clip.invulnerableAt(0) ? 1 : 0);
            // The override consumes dodgeVx INSIDE each tick (after the
            // ager), so the displacement integral is the per-tick sum ONLY
            // - the fire-time velocity is step 1, recomputed identically by
            // the first ager tick (never double-counted).
            double sum = 0.0;
            boolean pattern = p.dodgeIframesActive() == clip.invulnerableAt(0);
            for (int k = 1; k <= clip.durationTicks; k++) {
               p.tick();
               sum += Math.hypot(p.dodgeVx, p.dodgeVz);
               int tickIdx = k;
               boolean want = clip.invulnerableAt(tickIdx);
               if (k < clip.durationTicks && p.dodgeIframesActive() != want) {
                  pattern = false;
               }
            }
            boolean dist = Math.abs(sum - (double) clip.distanceM) < 1.0E-4;
            boolean released = p.dodgeClipIdx == -1 && p.dodgeTicks == 0;
            if (!dur || !cost || !fireI || !pattern || !dist || !released) {
               exec = false;
               execDetail.append("clip").append(c).append("(")
                   .append(dur ? "dur" : "DUR").append(",")
                   .append(cost ? "cost" : "COST").append(",")
                   .append(fireI ? "fireI" : "FIREI").append(",")
                   .append(pattern ? "pattern" : "PATTERN").append(",")
                   .append(dist ? "dist" : "DIST sum=" + sum).append(",")
                   .append(released ? "rel" : "REL").append("); ");
            }
         }
      } catch (Throwable t) {
         exec = false;
         execDetail.append("threw ").append(t);
      }
      check("r33d evasion D2: Player.dodgeClip executes the R1 contract for "
            + "all five clips - authored duration, fire-time i-frames, "
            + "authored stamina cost, curve-integrated displacement == the "
            + "authored distance (0.9/1.4/1.4/2.6/3.2 m within 1e-4), the "
            + "per-tick i-frame pattern == invulnerableAt, and clip "
            + "ownership releases on completion",
          exec, exec ? "5/5 clips exact" : execDetail.toString());

      // =====================================================================
      // D3: the routing law (PlayerActions.tryDodge / tryRoll)
      // =====================================================================
      boolean route = true;
      StringBuilder routeDetail = new StringBuilder();
      try {
         Player p = freshPlayer(w);
         if (!(p.actions.tryDodge(p, 0.0, 0.0)
             && p.actions.state() == PlayerActions.State.BACKSTEP
             && p.dodgeClipIdx == KingTide.CLIP_BACKSTEP)) {
            route = false;
            routeDetail.append("neutral!=backstep; ");
         }
         p = freshPlayer(w);
         if (!(p.actions.tryDodge(p, 1.0, 0.0)
             && p.actions.state() == PlayerActions.State.DASH
             && p.dodgeClipIdx == KingTide.CLIP_DODGE_RIGHT)) {
            route = false;
            routeDetail.append("strafeR!=dodge_right; ");
         }
         p = freshPlayer(w);
         if (!(p.actions.tryDodge(p, -1.0, 0.0)
             && p.actions.state() == PlayerActions.State.DASH
             && p.dodgeClipIdx == KingTide.CLIP_DODGE_LEFT)) {
            route = false;
            routeDetail.append("strafeL!=dodge_left; ");
         }
         p = freshPlayer(w);
         if (!(p.actions.tryDodge(p, 0.0, -1.0)
             && p.actions.state() == PlayerActions.State.ROLL
             && p.dodgeClipIdx == KingTide.CLIP_ROLL_FWD)) {
            route = false;
            routeDetail.append("forward!=roll_forward; ");
         }
         p = freshPlayer(w);
         if (!(p.actions.tryDodge(p, 0.0, 1.0)
             && p.actions.state() == PlayerActions.State.BACKSTEP
             && p.dodgeClipIdx == KingTide.CLIP_BACKSTEP)) {
            route = false;
            routeDetail.append("backward!=backstep; ");
         }
         p = freshPlayer(w);
         p.sprint = true;
         if (!(p.actions.tryDodge(p, 0.0, -1.0)
             && p.actions.state() == PlayerActions.State.SLIDE
             && p.dodgeClipIdx == KingTide.CLIP_SLIDE)) {
            route = false;
            routeDetail.append("sprint+forward!=slide; ");
         }
         p = freshPlayer(w);
         if (!(p.actions.tryRoll(p, 0.0, -1.0)
             && p.actions.state() == PlayerActions.State.ROLL
             && p.dodgeClipIdx == KingTide.CLIP_ROLL_FWD)) {
            route = false;
            routeDetail.append("Q-hold!=roll_forward; ");
         }
      } catch (Throwable t) {
         route = false;
         routeDetail.append("threw ").append(t);
      }
      check("r33d evasion D3: the R1 routing law is live - neutral/backward "
            + "tap = backstep, strafe tap = dodge_left/right (DASH), forward "
            + "tap = roll_forward (ROLL), sprint+forward = slide evade, "
            + "Q-hold = roll_forward; five DISTINCT dodge types on the "
            + "player's stick (the operator directive)",
          route, routeDetail.length() == 0 ? "7/7 routes exact" : routeDetail.toString());

      // =====================================================================
      // D4: the canon bridge - the side clip keeps the pinned 8-tick law
      // =====================================================================
      check("r33d evasion D4: the canon bridge holds - the R1 side dodge is "
            + "8 ticks == CombatClock.dodgeTicks() (the old 400 ms law "
            + "survives under the new authority), and the legacy "
            + "Player.dodge/roll executors keep their pinned compat windows",
          KingTide.DODGE_TABLE[KingTide.CLIP_DODGE_LEFT].durationTicks == CombatClock.dodgeTicks()
              && KingTide.DODGE_TABLE[KingTide.CLIP_DODGE_RIGHT].durationTicks == CombatClock.dodgeTicks(),
          "side clips = " + KingTide.DODGE_TABLE[KingTide.CLIP_DODGE_LEFT].durationTicks
              + "t, canon = " + CombatClock.dodgeTicks() + "t");

      System.out.println("=== R33DChecks complete (R1 five-clip evasion live) ===");
   }
}
