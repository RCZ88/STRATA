package bf.debug;

/**
 * R27 battery — the research-to-code conversion round (Brief E camera first).
 *
 * Pins every new system the way the established batteries do:
 *   E-1  free orbit: exp re-center, no overshoot, sign-hold, pitch clamp band
 *   E-2  wheel zoom: the [ZOOM_MIN_M, ZOOM_MAX_M] law, step, both clamp ends
 *   E-3  body-yaw autonomy: velocity-anchored facing, idle hold, combat
 *        anchor, the 120-degree snap, shortest-arc wrap, engine yaw law
 *   E-4  spring arm: whisker axis math (unit, convention), arm floor
 *   E-5  the wired contract: InputController routes orbit/zoom, Renderer
 *        applies the orbit offset + whisker probes + the autonomous body yaw
 *        (source scans, the KingTideChecks pattern)
 * Everything here is PRESENTATION-ONLY math; the 20 TPS sim seam (player.yaw
 * stays the aim authority) is pinned explicitly.
 */
public final class R27Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   public static void run() {
      var T = bf.gfx.ThirdPersonFeel.class;

      // =========================================================================
      // E-1: free-orbit re-center (exp decay - never overshoots, never flips)
      // =========================================================================
      float off = 1.2F;
      for (int i = 0; i < 90; i++) {
         off = bf.gfx.ThirdPersonFeel.orbitRecenter(off, 1.0F / 60.0F);
      }
      check("r27 orbit: 1.20 rad offset re-centers below 0.01 rad within 1.5 s @60fps",
          off < 0.01F && off > 0.0F,
          "after=" + off);
      float twoFrame = bf.gfx.ThirdPersonFeel.orbitRecenter(0.5F, 1.0F / 60.0F);
      float expectTwo = 0.5F * (float) Math.exp((double) (-bf.gfx.ThirdPersonFeel.ORBIT_RECENTER_RATE / 60.0));
      check("r27 orbit: the decay is exactly offset*exp(-rate*dt) (rate pinned, no overshoot)",
          Math.abs(twoFrame - expectTwo) < 1.0E-6F && Math.signum(twoFrame) == Math.signum(0.5F),
          "got=" + twoFrame);
      check("r27 orbit: negative offsets decay negative (sign-hold), 0 stays 0",
          bf.gfx.ThirdPersonFeel.orbitRecenter(-0.8F, 0.016F) < 0.0F
              && bf.gfx.ThirdPersonFeel.orbitRecenter(0.0F, 0.016F) == 0.0F);
      check("r27 orbit: the pitch offset rides the +-1.55 band (ORBIT_PITCH_CLAMP)",
          bf.gfx.ThirdPersonFeel.ORBIT_PITCH_CLAMP == 1.55F);

      // =========================================================================
      // E-2: the wheel-zoom law
      // =========================================================================
      float base = bf.gfx.FeelSettings.tpDistance;
      float maxed = bf.gfx.ThirdPersonFeel.zoomDeltaAfter(base, 0.0F, 1000);
      float mined = bf.gfx.ThirdPersonFeel.zoomDeltaAfter(base, 0.0F, -1000);
      check("r27 zoom: 1000 wheel-up notches clamp at ZOOM_MAX_M=" + bf.gfx.ThirdPersonFeel.ZOOM_MAX_M,
          Math.abs((base + maxed) - bf.gfx.ThirdPersonFeel.ZOOM_MAX_M) < 1.0E-4F);
      check("r27 zoom: 1000 wheel-down notches clamp at ZOOM_MIN_M=" + bf.gfx.ThirdPersonFeel.ZOOM_MIN_M,
          Math.abs((base + mined) - bf.gfx.ThirdPersonFeel.ZOOM_MIN_M) < 1.0E-4F);
      float one = bf.gfx.ThirdPersonFeel.zoomDeltaAfter(base, 0.0F, 1);
      check("r27 zoom: one notch = ZOOM_STEP_M=" + bf.gfx.ThirdPersonFeel.ZOOM_STEP_M + " m",
          Math.abs(one - bf.gfx.ThirdPersonFeel.ZOOM_STEP_M) < 1.0E-4F);
      check("r27 zoom: the clamp law holds for any raw input (defense in depth)",
          bf.gfx.ThirdPersonFeel.zoomClampMeters(0.1F) == bf.gfx.ThirdPersonFeel.ZOOM_MIN_M
              && bf.gfx.ThirdPersonFeel.zoomClampMeters(99.0F) == bf.gfx.ThirdPersonFeel.ZOOM_MAX_M
              && bf.gfx.ThirdPersonFeel.zoomClampMeters(3.2F) == 3.2F);

      // =========================================================================
      // E-3: body-yaw autonomy
      // =========================================================================
      // engine yaw law: forward(yaw) = (sin yaw, -cos yaw) -> heading(vx,vz) = atan2(vx,-vz)
      check("r27 bodyyaw: the heading law - (vx,vz)=(0,-1) walks yaw 0, (1,0) walks yaw PI/2",
          Math.abs(bf.gfx.ThirdPersonFeel.velocityHeadingYaw(0.0, -1.0)) < 1.0E-4F
              && Math.abs(bf.gfx.ThirdPersonFeel.velocityHeadingYaw(1.0, 0.0) - (float) (Math.PI / 2.0)) < 1.0E-4F);
      // convergence: start facing yaw PI, walk +X (heading PI/2) -> inside 1 deg in 0.6 s
      float yaw = (float) Math.PI;
      for (int i = 0; i < 36; i++) {
         yaw = bf.gfx.ThirdPersonFeel.bodyYawStep(yaw, false, false, 1.0, 0.0, 0.0F, 1.0F / 60.0F);
      }
      check("r27 bodyyaw: a moving body converges on its velocity heading (<1 deg in 0.6 s)",
          Math.abs(bf.gfx.ThirdPersonFeel.wrapPi(yaw - (float) (Math.PI / 2.0))) < 0.02F,
          "errDeg=" + Math.toDegrees((double) bf.gfx.ThirdPersonFeel.wrapPi(yaw - (float) (Math.PI / 2.0))));
      // idle hold: below the move anchor the facing never changes
      float held = bf.gfx.ThirdPersonFeel.bodyYawStep(0.7F, false, false, 0.01, 0.01, 2.5F, 1.0F / 60.0F);
      check("r27 bodyyaw: an idle body HOLDS its facing while the camera orbits (sim yaw untouched)",
          held == 0.7F);
      // combat anchor: attacking/blocking faces the camera yaw
      float anchored = bf.gfx.ThirdPersonFeel.bodyYawStep(0.0F, true, false, 1.0, 0.0, 1.2F, 1.0F / 60.0F);
      check("r27 bodyyaw: an attacking body anchors to the CAMERA yaw (attack arcs aim where the player aims)",
          anchored > 0.0F && anchored < 1.2F + 1.0E-5F);
      float blockAnchor = bf.gfx.ThirdPersonFeel.bodyYawStep(0.0F, false, true, 1.0, 0.0, -1.2F, 1.0F / 60.0F);
      check("r27 bodyyaw: a blocking body anchors to the camera yaw too (dt=0 holds - presentation clock law)",
          blockAnchor < 0.0F && blockAnchor > -1.2F
              && bf.gfx.ThirdPersonFeel.bodyYawStep(0.0F, false, true, 1.0, 0.0, -1.2F, 0.0F) == 0.0F);
      // snap: a 180-deg delta lands in ONE frame (a turn-in-place, not a spin)
      float snapped = bf.gfx.ThirdPersonFeel.bodyYawStep(0.0F, false, false, 0.0, 1.0, 0.0F, 1.0F / 60.0F);
      check("r27 bodyyaw: a >=120-deg delta SNAP-lands in one frame (turn-in-place)",
          Math.abs(snapped - bf.gfx.ThirdPersonFeel.velocityHeadingYaw(0.0, 1.0)) < 1.0E-5F);
      // shortest arc: 3.0 rad -> -3.0 rad goes through the PI wrap (+0.28 rad, not the long way)
      float wrapYaw = 3.0F;
      float wrapStep = bf.gfx.ThirdPersonFeel.bodyYawStep(wrapYaw, true, false, 0.0, 0.0, -3.0F, 1.0F / 60.0F);
      for (int i = 0; i < 120; i++) {
         wrapYaw = bf.gfx.ThirdPersonFeel.bodyYawStep(wrapYaw, true, false, 0.0, 0.0, -3.0F, 1.0F / 60.0F);
      }
      check("r27 bodyyaw: shortest-arc wrap (3.0 -> -3.0 rad steps THROUGH the wrap and converges)",
          wrapStep > 3.0F
              && Math.abs(bf.gfx.ThirdPersonFeel.wrapPi(wrapYaw - (-3.0F))) < 0.02F,
          "convergedErr=" + bf.gfx.ThirdPersonFeel.wrapPi(wrapYaw + 3.0F));

      // =========================================================================
      // E-4: spring-arm whiskers
      // =========================================================================
      float[] right = new float[2];
      bf.gfx.ThirdPersonFeel.cameraRightXZ(0.0F, right);
      boolean rightAt0 = Math.abs(right[0] - 1.0F) < 1.0E-5F && Math.abs(right[1]) < 1.0E-5F;
      bf.gfx.ThirdPersonFeel.cameraRightXZ((float) (Math.PI / 2.0), right);
      boolean rightAt90 = Math.abs(right[0]) < 1.0E-5F && Math.abs(right[1] - 1.0F) < 1.0E-5F;
      boolean unit = true;
      for (int i = 0; i < 32; i++) {
         bf.gfx.ThirdPersonFeel.cameraRightXZ((float) (i * 0.2), right);
         float len = (float) Math.sqrt(right[0] * right[0] + right[1] * right[1]);
         if (Math.abs(len - 1.0F) > 1.0E-4F) {
            unit = false;
            break;
         }
      }
      check("r27 arm: the whisker axis is the camera ground right (unit, yaw-0 = +X, yaw-90 = +Z)",
          rightAt0 && rightAt90 && unit);
      check("r27 arm: whisker lateral offset + the arm floor + retract/extend rates are pinned",
          bf.gfx.ThirdPersonFeel.WHISKER_LATERAL_M == 0.14F
              // R28 W5: the arm floor moved 0.5 -> 1.2 m (0.5 sat inside the
              // character's head/shoulder volume at the eye anchor).
              && bf.gfx.ThirdPersonFeel.ARM_MIN_M == 1.2F
              && bf.gfx.ThirdPersonFeel.BOOM_RETRACT_RATE > bf.gfx.ThirdPersonFeel.BOOM_EXTEND_RATE);

      // =========================================================================
      // E-5: the wired contract (source scans - the KingTideChecks pattern)
      // =========================================================================
      boolean orbitRouted = false;
      boolean rmbHeld = false;
      boolean wheelZoom = false;
      boolean rendererWired = false;
      boolean simSeam = false;
      try {
         String ic = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/game/InputController.java"));
         orbitRouted = ic.contains("this.renderer.thirdPerson && this.renderer.tpOrbitHeld")
             && ic.contains("this.renderer.tpOrbitYaw += (float)var9 * var13");
         rmbHeld = ic.contains("if (var5 == 1) {")
             && ic.contains("this.renderer.tpOrbitHeld = var6 == 1 && this.grabbed;");
         wheelZoom = ic.contains("bf.gfx.ThirdPersonFeel.zoomDeltaAfter(");
         String rnd = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/gfx/Renderer.java"));
         rendererWired = rnd.contains("var2.yaw + var30 + this.tpOrbitYaw")
             && rnd.contains("cameraRightXZ(var34, this.tpWhiskerRight)")
             && rnd.contains("ThirdPersonFeel.bodyYawStep(this.tpBodyYaw")
             && rnd.contains("zoomClampMeters((float)varDistTarget)");
         // the sim seam: the 20 TPS movement basis must still read player.yaw
         // (only presentation reads tpBodyYaw/tpOrbitYaw)
         String pl = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/entity/Player.java"));
         simSeam = !pl.contains("tpBodyYaw") && !pl.contains("tpOrbitYaw");
      } catch (Throwable ignore) {
      }
      check("r27 wired: the mouse callback routes RMB-held deltas to the orbit offset (free orbit)",
          orbitRouted);
      check("r27 wired: RMB sets the orbit hold (grabbed-only), release clears it",
          rmbHeld);
      check("r27 wired: the scroll wheel owns TP zoom through the clamp law",
          wheelZoom);
      check("r27 wired: the Renderer applies the orbit offset, the whisker probes, "
          + "the zoom clamp and the autonomous body yaw", rendererWired);
      check("r27 wired: the 20 TPS sim seam - Player.java never reads orbit/body-yaw state",
          simSeam);

      // =========================================================================
      // F: the procedural alive layer (Brief F)
      // =========================================================================
      // F-1: the breath - bounded, periodic, pure (deterministic in t)
      boolean breathBounded = true;
      boolean breathPeriodic = true;
      float maxBreath = 0.0F;
      for (int i = 0; i <= 400; i++) {
         float t = i * 0.01F;
         float p = bf.gfx.PlayerFeel.breathPitchDeg(t);
         float r = bf.gfx.PlayerFeel.breathRollDeg(t);
         maxBreath = Math.max(maxBreath, Math.abs(p));
         if (Math.abs(p) > bf.gfx.PlayerFeel.BREATH_CHEST_PITCH_DEG + 1.0E-4F
             || Math.abs(r) > bf.gfx.PlayerFeel.BREATH_CHEST_ROLL_DEG + 1.0E-4F) {
            breathBounded = false;
         }
      }
      float periodS = 1.0F / bf.gfx.PlayerFeel.BREATH_HZ;
      breathPeriodic = Math.abs(bf.gfx.PlayerFeel.breathPitchDeg(1.0F)
          - bf.gfx.PlayerFeel.breathPitchDeg(1.0F + periodS)) < 1.0E-4F;
      check("r27 breath: the chest pitch/roll are bounded by their amplitudes and "
          + "periodic at BREATH_HZ=" + bf.gfx.PlayerFeel.BREATH_HZ,
          breathBounded && breathPeriodic && maxBreath > bf.gfx.PlayerFeel.BREATH_CHEST_PITCH_DEG * 0.9F,
          "maxPitchDeg=" + maxBreath);
      check("r27 breath: the roll is 90-deg phase-shifted from the pitch (the asymmetry law)",
          Math.abs(bf.gfx.PlayerFeel.breathRollDeg(0.0F)) > 0.0F
              && Math.abs(bf.gfx.PlayerFeel.breathPitchDeg(0.0F)) < 1.0E-5F);

      // F-2: head look-at - the neck limits + the gain + the sign law
      float[] look = new float[2];
      bf.gfx.PlayerFeel.headLookDeg((float) Math.PI, 0.0F, look);
      boolean yawClamp = look[1] == bf.gfx.PlayerFeel.HEAD_YAW_LIMIT_DEG;
      bf.gfx.PlayerFeel.headLookDeg(0.0F, (float) Math.PI, look);
      boolean pitchClamp = look[0] == bf.gfx.PlayerFeel.HEAD_PITCH_LIMIT_DEG;
      bf.gfx.PlayerFeel.headLookDeg(0.5236F, 0.0F, look);   // ~30 deg error
      boolean yawGain = Math.abs(look[1] - 30.0F * bf.gfx.PlayerFeel.HEAD_FOLLOW_GAIN) < 0.05F;
      check("r27 head: the look-at clamps inside the mob neck limits (+-55 yaw / +-30 pitch)",
          yawClamp && pitchClamp && bf.gfx.PlayerFeel.HEAD_YAW_LIMIT_DEG == 55.0F
              && bf.gfx.PlayerFeel.HEAD_PITCH_LIMIT_DEG == 30.0F);
      check("r27 head: the follow gain rides the error (30-deg error -> "
          + bf.gfx.PlayerFeel.HEAD_FOLLOW_GAIN + " x 30 deg), signs follow the camera",
          yawGain && look[1] > 0.0F);

      // F-3: weight shift - the clamp + the yaw-error and strafe terms
      float leanBig = bf.gfx.PlayerFeel.weightLeanDeg((float) Math.PI, 0.0F);
      float leanStrafe = bf.gfx.PlayerFeel.weightLeanDeg(0.0F, 1.0F);
      check("r27 lean: the carried lean clamps at +-WEIGHT_LEAN_MAX_DEG="
          + bf.gfx.PlayerFeel.WEIGHT_LEAN_MAX_DEG + " and the strafe term adds its own deg",
          Math.abs(leanBig) == bf.gfx.PlayerFeel.WEIGHT_LEAN_MAX_DEG
              && Math.abs(leanStrafe - bf.gfx.PlayerFeel.STRAFE_LEAN_DEG) < 1.0E-4F);

      // F-4: weapon sway - trails the view, settles, clamps, deterministic
      float[] state = new float[4];
      float[] out = new float[2];
      bf.gfx.PlayerFeel.swayStep(3.0F, 0.0F, 1.0F / 60.0F, state, out);
      float firstYaw = out[0];
      for (int i = 0; i < 120; i++) {
         bf.gfx.PlayerFeel.swayStep(0.0F, 0.0F, 1.0F / 60.0F, state, out);
      }
      float settled = out[0];
      // determinism: an identical second run must be bit-identical
      float[] state2 = new float[4];
      float[] out2 = new float[2];
      bf.gfx.PlayerFeel.swayStep(3.0F, 0.0F, 1.0F / 60.0F, state2, out2);
      for (int i = 0; i < 120; i++) {
         bf.gfx.PlayerFeel.swayStep(0.0F, 0.0F, 1.0F / 60.0F, state2, out2);
      }
      // clamp law under absurd input
      float[] state3 = {0.0F, 0.0F, 0.0F, 0.0F};
      float[] out3 = new float[2];
      for (int i = 0; i < 30; i++) {
         bf.gfx.PlayerFeel.swayStep(50.0F, -50.0F, 1.0F / 60.0F, state3, out3);
      }
      check("r27 sway: the weapon TRAILS a fast look (opposite sign) and settles "
          + "below 0.05 deg within 2 s of the view stopping",
          firstYaw < 0.0F && Math.abs(settled) < 0.05F,
          "settledDeg=" + settled);
      check("r27 sway: the sway is bit-identical across identical runs (deterministic spring)",
          state2[0] == state[0] && state2[2] == state[2]);
      check("r27 sway: the hard clamp holds under absurd view velocity (<= SWAY_MAX_DEG="
          + bf.gfx.PlayerFeel.SWAY_MAX_DEG + ")",
          Math.abs(out3[0]) <= bf.gfx.PlayerFeel.SWAY_MAX_DEG + 1.0E-4F
              && Math.abs(out3[1]) <= bf.gfx.PlayerFeel.SWAY_MAX_DEG + 1.0E-4F);

      // F-5: the wired contract - the Renderer folds the layer into the TP pose
      boolean feelWired = false;
      try {
         String rnd = java.nio.file.Files.readString(
            java.nio.file.Path.of("src/main/java/bf/gfx/Renderer.java"));
         feelWired = rnd.contains("PlayerFeel.breathPitchDeg(this.tpFeelTime)")
             && rnd.contains("PlayerFeel.headLookDeg(r27YawErr, var0.pitch, this.tpHeadOut)")
             && rnd.contains("PlayerFeel.weightLeanDeg(r27YawErr, r27Strafe)")
             && rnd.contains("PlayerFeel.swayStep(r27YawVel, r27PitVel, var4,")
             && rnd.contains("this.tpApplyProc(\"head\", r27Head)")
             && rnd.contains("clip+proc SUMS so the");
      } catch (Throwable ignore) {
      }
      check("r27 wired: the Renderer folds breath + head look-at + weight shift + "
          + "weapon sway into the TP pose map as clip+proc sums (pooled, zero-alloc)",
          feelWired);
   }
}
