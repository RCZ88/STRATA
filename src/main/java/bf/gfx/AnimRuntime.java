package bf.gfx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * R15 (S5): the animation EVENT RUNTIME + playback composition.
 *
 * THE EXACTLY-ONCE LAW (directive S5): every event fires exactly once per
 * action instance - deterministic ids, cursor-based dispatch, no
 * duplicates under blending, and correct behavior at any frame rate:
 *
 *   GAMEPLAY lane (hit, window, telegraph, projectile): consumed against
 *   the AUTHORITATIVE sim clock (20 TPS, milliseconds). The sim lane
 *   advances even during hitstop - hitstop is presentation-only and may
 *   never corrupt the authoritative timeline (fixed this round: hitstop
 *   used to skip the whole world tick).
 *
 *   COSMETIC lane (fx, sfx, camera, footstep, message): consumed against
 *   the presentation clock, which FREEZES during hitstop (the punch) and
 *   runs at real frame dt otherwise. At 144 fps the cursor crosses each
 *   event once; at 15 fps a frame may cross several - they all fire, in
 *   order, still once each.
 *
 * ACTION INSTANCES: starting a new action (or restarting a clip through
 * play()) mints a fresh deterministic action id (owner, per-owner
 * sequence) - every cursor resets with it, so blending/transition/retick
 * can never double-fire an event, and a target dying mid-attack simply
 * stops the player (its remaining events never fire - tested).
 *
 * LAYERS: PoseBlender blends an upper-body overlay onto a locomotion base
 * with bone-prefix masks (the directive's independent upper-body +
 * locomotion layers), plus clip cross-fades with per-bone weights.
 *
 * ROOT DISPLACEMENT (optional, collision-authoritative): clips authored
 * with a `root_motion` bone translate the ENTITY through the same
 * Physics.move that steps its collision body - the mesh can never outrun
 * or ghost through the body because the body performs the motion.
 */
public final class AnimRuntime {
   /** the canon event grammar (mirror of the DesignBridge studio) */
   public static final Set<String> CANON_EVENT_TYPES =
      Set.of("hit", "window", "telegraph", "fx", "sfx", "camera", "footstep", "projectile", "message");

   public static boolean isGameplayEvent(String var0) {
      return var0.equals("hit") || var0.equals("window") || var0.equals("telegraph") || var0.equals("projectile");
   }

   /** the sink receives every fired event with its action id */
   public interface EventSink {
      void onClipEvent(DesignBridge.ClipEvent var0, String var1, String var2, long var3);
   }

   /** One playback composition (one mob / one boss). */
   public static final class Player {
      private final String ownerKey;
      private final DesignBridge bridge;
      private long seq;
      private long actionId;
      private String clipName = "";
      private double presTimeSec;
      private double simTimeMs;
      private int presCursor;
      private int simCursor;
      private float rate = 1.0F;
      /** R38 (Issue 3): true when the last arm was an AUTO re-arm of a
       * FINISHED one-shot clip still being requested by the same persistent
       * action state (Main.play runs every tick). Cosmetic one-shot impact
       * channels - camera trauma above all - must NOT re-fire on those;
       * this is the player-lane twin of the R37 mob looping-clip camera law. */
      private boolean autoRearmed;
      /** R38 evidence: camera events suppressed by the auto-rearm law. */
      public static long cameraAutoRearmsSuppressed;
      private final List<Player> overlays = new ArrayList<>();
      private EventSink sink;

      public Player(String var0, DesignBridge var1) {
         this.ownerKey = var0;
         this.bridge = var1;
      }

      public void sink(EventSink var0) {
         this.sink = var0;
      }

      /** R35: the rig key this runtime currently drives (the Main tick
       * compares it with Renderer.playerRigKey() and REBINDS when the
       * character selection or the debug C-key cycle switched rigs at
       * runtime - a stale owner would keep firing the old rig's clip
       * events). */
      public String ownerKey() {
         return this.ownerKey;
      }

      public long actionId() {
         return this.actionId;
      }

      public String clip() {
         return this.clipName;
      }

      /** select a clip: idempotent when the same clip is already playing
       * (per-tick selection calls are safe); a FINISHED non-loop clip
       * re-arms. Call restart() to force a fresh action instance.
       * R38: the finished-clip re-arm is tagged as an AUTO re-arm - the
       * cosmetic camera channel does not re-fire on it (the old behavior
       * re-fired a persistent state's one-shot camera event every clip
       * duration: DEATH (2.5 s wait, 0.3 s death clip) re-fed ~0.28 trauma
       * every 0.3 s -> a violent continuous shake on the death screen, and
       * the same loop re-fed every stagger/knockdown window). sfx/fx keep
       * their per-cycle semantics (climb's one-shot grip loop relies on
       * them); a genuinely NEW action still fires everything once. */
      public void play(String var0, float var1) {
         DesignBridge.Clip var2 = this.bridge == null ? null : this.bridge.clip(this.ownerKey, var0);
         boolean var3 = !this.clipName.isEmpty() && var2 != null && !var2.loop && this.presTimeSec >= (double)var2.duration;
         if (!var0.equals(this.clipName)) {
            this.arm(var0, var1);
            this.autoRearmed = false;
         } else if (var3) {
            this.arm(var0, var1);
            this.autoRearmed = true;
         } else if (var1 != this.rate) {
            this.rate = var1;
         }

      }

      /** force a fresh action instance: new deterministic id, cursors reset -
       * every event of the new action will fire exactly once. */
      public void restart(String var0, float var1) {
         this.arm(var0, var1);
      }

      private void arm(String var0, float var1) {
         this.clipName = var0;
         this.seq++;
         this.actionId = (long)this.ownerKey.hashCode() * 1000003L + this.seq;
         this.presTimeSec = 0.0;
         this.simTimeMs = 0.0;
         this.presCursor = 0;
         this.simCursor = 0;
         this.rate = var1;
      }

      /** stop: the remaining events of this action instance NEVER fire. */
      public void stop() {
         this.clipName = "";
         this.presCursor = Integer.MAX_VALUE;
         this.simCursor = Integer.MAX_VALUE;
      }

      public boolean playing() {
         return !this.clipName.isEmpty();
      }

      /** AUTHORITATIVE sim step (20 TPS, ms). Advances even in hitstop -
       * hitstop is presentation-only. Fires GAMEPLAY-lane events. */
      public void advanceSim(double var0) {
         if (this.clipName.isEmpty()) {
            return;
         }

         this.simTimeMs += var0;
         DesignBridge.Clip var2 = this.clipRef();
         if (var2 == null) {
            return;
         }

         while (this.simCursor < var2.events.size() && var2.events.get(this.simCursor).t * 1000.0 <= this.simTimeMs) {
            DesignBridge.ClipEvent var4 = var2.events.get(this.simCursor++);
            // W2 (SEAM-5): the PLAYER event lane records into the observe
            // ring exactly like the ONE mob call site
            // (BoxmodelMob.fireClipCosmeticEvents:159). entityId 0 = the
            // player dispatcher (AnimRuntime.Player IS the player channel;
            // this is not a third dispatcher). One branch, off by default.
            if (bf.debug.Observe.ENABLED) {
               bf.debug.Observe.recordClipEvent(0, var4.name, (long)this.simTimeMs);
            }

            if (isGameplayEvent(var4.type) && this.sink != null) {
               this.sink.onClipEvent(var4, this.ownerKey, this.clipName, this.actionId);
            }
         }

      }

      /** PRESENTATION step (seconds). dt is ALREADY hitstop-scaled by the
       * caller (PresentClock.poseDt()). Fires COSMETIC-lane events. */
      public void advancePres(double var0) {
         if (this.clipName.isEmpty()) {
            return;
         }

         this.presTimeSec += var0 * (double)this.rate;
         // R23 W6 (A6 feel probe, BUILD ONLY): pose site - the presentation
         // lane's active clip + cursor (hit-stop freezes read zero dt here).
         if (bf.debug.FeelProbe.ENABLED) {
            bf.debug.FeelProbe.notePose(System.nanoTime(),
               bf.debug.FeelProbe.slot(this.clipName), (float) (this.presTimeSec * 1000.0));
         }
         DesignBridge.Clip var2 = this.clipRef();
         if (var2 == null) {
            return;
         }

         while (this.presCursor < var2.events.size() && var2.events.get(this.presCursor).t <= this.presTimeSec) {
            DesignBridge.ClipEvent var4 = var2.events.get(this.presCursor++);
            // W2 (SEAM-5): player-lane record - see advanceSim. tick here is
            // the presentation cursor in ms (the lane PresentClock froze
            // during hitstop reads zero dt, so events hold until the freeze
            // ends - exactly the R1 presentation-only hitstop law).
            if (bf.debug.Observe.ENABLED) {
               bf.debug.Observe.recordClipEvent(0, var4.name, (long)(this.presTimeSec * 1000.0));
            }

            // R38 (Issue 3, the ACTUAL persistent-shake source): a cosmetic
            // CAMERA event does not re-fire on an AUTO re-arm of a finished
            // one-shot clip whose action state persists (death/stagger/
            // knockdown windows, long attack holds). Camera trauma is a
            // ONE-SHOT impact channel - the same law R37 applied to looping
            // mob clips. Everything else (sfx/fx/footstep/gameplay) keeps its
            // exact per-cycle semantics.
            if (this.autoRearmed && "camera".equals(var4.type)) {
               cameraAutoRearmsSuppressed++;
               continue;
            }

            if (!isGameplayEvent(var4.type) && this.sink != null) {
               // R28 W4 (A5b, FX CHAIN FIX, hop 1): an fx event consumes its
               // AUTHORED name (params.fx) and its OWN bone/socket anchor,
               // so the runtime hands the DefaultSink the firing context
               // right before the dispatch: the live bridge (the rig's fx
               // recipe bank) and the clip pose AT the fire instant,
               // evaluated into a REUSED map (cleared once per action
               // instance, never per event - Law 7). Same-file handoff: the
               // EventSink signature is UNTOUCHED, the exactly-once cursor
               // walk above is UNTOUCHED, and every other sink (gameplay
               // listeners, the batteries' lambdas) keeps its exact
               // behavior.
               if ("fx".equals(var4.type) && this.sink instanceof DefaultSink w4ds) {
                  w4ds.fx_bridge = this.bridge;
                  w4ds.fx_modelKey = this.ownerKey;
                  w4ds.fx_pose = this.w4FxPose();
               }

               this.sink.onClipEvent(var4, this.ownerKey, this.clipName, this.actionId);
            }
         }

      }

      /** R28 W4 (A5b): the pose an fx event anchors against - the clip
       * evaluated at the fire instant into a buffer owned by THIS player
       * and reused forever (cleared ONCE per action instance so a bone
       * that left the new clip can never leak its old transform; Law 7:
       * zero allocation per event in steady state). */
      private final Map<String, float[]> w4FxPoseBuf = new HashMap<>();
      private String w4FxPoseClip = "";

      private Map<String, float[]> w4FxPose() {
         if (!this.clipName.equals(this.w4FxPoseClip)) {
            this.w4FxPoseBuf.clear();
            this.w4FxPoseClip = this.clipName;
         }

         DesignBridge.Clip var1 = this.clipRef();
         if (var1 != null) {
            DesignBridge.evalClip(var1, (float)this.presTimeSec, this.w4FxPoseBuf);
         }

         return this.w4FxPoseBuf;
      }

      private DesignBridge.Clip clipRef() {
         return this.bridge == null ? null : this.bridge.clip(this.ownerKey, this.clipName);
      }

      /** current pose (rotPos map, VOXEL->block conversion included) */
      public Map<String, float[]> pose() {
         DesignBridge.Clip var0 = this.clipRef();
         Map<String, float[]> var1 = new HashMap<>();
         if (var0 != null) {
            DesignBridge.evalClip(var0, (float)this.presTimeSec, var1);
         }

         return var1;
      }

      /** current per-bone visual state (scale/color/visible) */
      public Map<String, DesignBridge.Visual> visual() {
         DesignBridge.Clip var0 = this.clipRef();
         Map<String, DesignBridge.Visual> var1 = new HashMap<>();
         if (var0 != null) {
            DesignBridge.evalVisual(var0, (float)this.presTimeSec, var1);
         }

         return var1;
      }
   }

   /** S5.6 blending + S5.7 layers: weighted pose blend with bone masks.
    * mask = a set of bone-name PREFIXES; a bone is blended only when it
    * matches (upper-body overlay = prefixes like "thorax", "head", "arm"). */
   public static final class PoseBlender {
      public static void blend(Map<String, float[]> var0, Map<String, float[]> var1, float var2, Set<String> var3) {
         for (Map.Entry<String, float[]> var5 : var1.entrySet()) {
            if (var3 != null && !matchesMask(var5.getKey(), var3)) {
               continue;
            }

            float[] var6 = var0.get(var5.getKey());
            if (var6 == null) {
               var6 = new float[6];
               var0.put(var5.getKey(), var6);
            }

            for (int var7 = 0; var7 < 6; var7++) {
               var6[var7] += (((float[])var5.getValue())[var7] - var6[var7]) * var2;
            }
         }

      }

      /** additive overlay (Valkor phase2_overdrive-style) with a mask */
      public static void add(Map<String, float[]> var0, Map<String, float[]> var1, float var2, Set<String> var3) {
         for (Map.Entry<String, float[]> var5 : var1.entrySet()) {
            if (var3 != null && !matchesMask(var5.getKey(), var3)) {
               continue;
            }

            float[] var6 = var0.get(var5.getKey());
            if (var6 == null) {
               var6 = new float[6];
               var0.put(var5.getKey(), var6);
            }

            for (int var7 = 0; var7 < 6; var7++) {
               var6[var7] += ((float[])var5.getValue())[var7] * var2;
            }
         }

      }

      static boolean matchesMask(String var0, Set<String> var1) {
         for (String var3 : var1) {
            if (var0.startsWith(var3)) {
               return true;
            }
         }

         return false;
      }
   }

   /** S5.10 optional root displacement, collision-authoritative: returns
    * the clip's `root_motion` bone translation between times t0..t1
    * (seconds, VOXEL units like every pos key). The CALLER feeds this
    * through the entity's Physics.move - the body performs the motion,
    * the visible mesh never outruns it. */
   public static double[] rootMotion(DesignBridge.Clip var0, double var1, double var3) {
      DesignBridge.Track var5 = var0.tracks.get("root_motion");
      if (var5 == null) {
         var5 = var0.tracks.get("root");
      }

      if (var5 == null || var5.ts.length == 0) {
         return new double[3];
      } else {
         double var6 = 0.0;
         double var8 = 0.0;
         double var10 = 0.0;

         for (int var12 = 0; var12 < var5.ts.length - 1; var12++) {
            float var13 = var5.ts[var12];
            float var14 = var5.ts[var12 + 1];
            if ((double)var13 <= var3 && (double)var14 >= var1) {
               double var15 = Math.max(var1, (double)var13);
               double var17 = Math.min(var3, (double)var14);
               if (var17 > var15) {
                  float var19 = var14 > var13 + 1.0E-6F ? (float)((var17 - var15) / (double)(var14 - var13)) : 0.0F;

                  for (int var20 = 0; var20 < 3; var20++) {
                     double var21 = var5.pos[var12][var20] + (var5.pos[var12 + 1][var20] - var5.pos[var12][var20]) * (double)var19;
                     double var23 = var5.pos[var12][var20];
                     double var25 = var21 - var23;
                     if (var20 == 0) {
                        var6 += var25;
                     } else if (var20 == 1) {
                        var8 += var25;
                     } else {
                        var10 += var25;
                     }
                  }
               }
            }
         }

         return new double[]{var6, var8, var10};
      }
   }

   /** R2-e (T3 hot-path ruling): the CALLER-OWNED root-motion variant.
    * Same walk, same math, same segment accumulation as rootMotion()
    * above - but the deltas land in the caller's float[>=3] and NOTHING
    * is allocated (Law 7). Callers on any per-frame/per-tick path MUST
    * use this one; the allocating rootMotion() stays for tests and
    * one-shot authoring queries only. */
   public static void rootMotionInto(float[] var0, DesignBridge.Clip var1, double var2, double var4) {
      if (var0 != null && var0.length >= 3) {
         var0[0] = 0.0F;
         var0[1] = 0.0F;
         var0[2] = 0.0F;
      }

      if (var0 != null && var0.length >= 3 && var1 != null) {
         DesignBridge.Track var6 = var1.tracks.get("root_motion");
         if (var6 == null) {
            var6 = var1.tracks.get("root");
         }

         if (var6 != null && var6.ts.length > 0) {
            for (int var8 = 0; var8 < var6.ts.length - 1; var8++) {
               float var9 = var6.ts[var8];
               float var10 = var6.ts[var8 + 1];
               if ((double)var9 <= var4 && (double)var10 >= var2) {
                  double var11 = Math.max(var2, (double)var9);
                  double var13 = Math.min(var4, (double)var10);
                  if (var13 > var11) {
                     float var15 = var10 > var9 + 1.0E-6F ? (float)((var13 - var11) / (double)(var10 - var9)) : 0.0F;

                     for (int var16 = 0; var16 < 3; var16++) {
                        double var17 = var6.pos[var8][var16] + (var6.pos[var8 + 1][var16] - var6.pos[var8][var16]) * (double)var15;
                        double var19 = var6.pos[var8][var16];
                        var0[var16] += (float)(var17 - var19);
                     }
                  }
               }
            }
         }
      }
   }

   /** R2-e test seam (never called by the game): the Clip/Track constructors
    * are package-private, so the battery's synthetic root_motion clip is
    * built in-package here. Runs BOTH the allocating rootMotion() and the
    * caller-owned rootMotionInto() over the same window and returns
    * [0..2] alloc deltas (0.25..0.75 s), [3..5] the into deltas for the
    * same window, [6..8] the into deltas for a twice-reused buffer
    * (0..0.5 s), [9..11] the into deltas for a rootless clip. */
   public static double[] rootMotionAgreementForTest() {
      DesignBridge.Clip clip = new DesignBridge.Clip("r2root", false, 1.0F);
      DesignBridge.Track track = new DesignBridge.Track("root_motion",
         new float[]{0.0F, 1.0F},
         new float[][]{{0.0F, 0.0F, 0.0F}, {0.0F, 0.0F, 0.0F}},
         new float[][]{{0.0F, 0.0F, 0.0F}, {3.0F, 1.0F, -2.0F}});
      clip.tracks.put("root_motion", track);
      double[] alloc = rootMotion(clip, 0.25, 0.75);
      float[] into = new float[3];
      rootMotionInto(into, clip, 0.25, 0.75);
      double a0 = into[0];
      double a1 = into[1];
      double a2 = into[2];
      rootMotionInto(into, clip, 0.0, 0.5);
      rootMotionInto(into, clip, 0.0, 0.5);
      double r0 = into[0];
      double r1 = into[1];
      double r2 = into[2];
      DesignBridge.Clip empty = new DesignBridge.Clip("r2empty", false, 1.0F);
      rootMotionInto(into, empty, 0.0, 1.0);
      return new double[]{alloc[0], alloc[1], alloc[2], a0, a1, a2, r0, r1, r2, into[0], into[1], into[2]};
   }

   // ------------------------------------------------------------------
   // R28 W4 (A5b, FX CHAIN FIX): the shared fx-event resolver + emitter.
   // The chain audit found both consumer hops dead: the player-lane
   // DefaultSink fetched the authored name and dropped it (a generic
   // 39-particle burst at entity center+1, whatever the clip asked for),
   // and BoxmodelMob's event dispatch had no "fx" branch at all - so
   // 116/141 corpus fx events spawned nothing. Both lanes now resolve
   // through HERE: the model's fx recipe bank (DesignBridge.Model.fx,
   // parsed since R15 but dead until this round) supplies
   // count/color/color2/size/life/kind, and the EVENT's own socket (bone
   // fallback) anchors the spawn through the same socketWorldInto the
   // held-item grip uses. No recipe AND no resolvable anchor = today's
   // exact generic burst (never lost). The downstream particle lane is
   // untouched: spawnNature (the R20.2 additive entry, same P record,
   // same 2048 budget, same update/draw) and burst() for the generic.
   //
   // Law 7 audit of the new per-event path: zero string work (names
   // were latched by the DesignBridge parse; recipe hexes parse ONCE
   // per (model, fx name) into a static latch), zero scratch allocation
   // (the FxSpawn + double[3] are consumer-owned and reused; the pose
   // map rides the reused buffers). The one socket resolve per ANCHORED
   // event is socketWorldInto - the same resolver the held-item grip
   // pays per frame.
   // ------------------------------------------------------------------

   /** the RESOLVED fx request - consumer-owned and REUSED (Law 7: one
   * per DefaultSink / per BoxmodelMob, never allocated per event). */
   public static final class FxSpawn {
      public String fxName = "";
      /** the model's fx bank carried this name */
      public boolean hasRecipe;
      /** the event's socket/bone resolved to a world position */
      public boolean anchored;
      /** particles to spawn */
      public int count;
      /** recipe color (rgb 0..1) */
      public float r = 0.6F, g = 0.6F, b = 0.6F;
      /** recipe color2 (a copy of color when not authored) */
      public float r2 = 0.6F, g2 = 0.6F, b2 = 0.6F;
      /** particle size in px ("size" recipe param) */
      public float size = 2.4F;
      /** particle life in seconds ("life" recipe param) */
      public double life = 0.7;
      /** authored motion shape ("kind" recipe param) */
      public String kind = "burst";
      /** the resolved world anchor */
      public double x, y, z;
   }

   /** resolve one fx event into `out` (reused, caller-owned). Always fills
   * the full descriptor: hasRecipe=false means the generic fallback - the
   * caller's spawn call then re-emits today's material-39 burst, just
   * repositioned to the event's anchor when one resolved. */
   public static void resolveFx(DesignBridge bridge, String modelKey, String fxName,
      DesignBridge.ClipEvent ev, double ex, double ey, double ez, float yawDeg, float posScale,
      Map<String, float[]> pose, FxSpawn out, double[] scratch) {
      out.fxName = fxName != null ? fxName : "";
      out.hasRecipe = false;
      out.anchored = false;
      // the EVENT's own anchor first: socket (the author's explicit attach
      // point), else bone; the fallback stays today's entity center+1.
      out.x = ex;
      out.y = ey + 1.0;
      out.z = ez;
      String w4anchor = ev != null ? (ev.socket != null ? ev.socket : ev.bone) : null;
      if (w4anchor != null && !w4anchor.isEmpty() && bridge != null && scratch != null) {
         double[] w4p = bridge.socketWorldInto(modelKey, w4anchor, ex, ey, ez, yawDeg, pose, posScale, scratch);
         if (w4p != null) {
            out.x = w4p[0];
            out.y = w4p[1];
            out.z = w4p[2];
            out.anchored = true;
         }
      }

      // the model's fx bank (DesignBridge.Model.fx - parsed, now consumed)
      Map<String, Object> w4rec = null;
      if (bridge != null && out.fxName != null && !out.fxName.isEmpty()) {
         DesignBridge.Model w4m = bridge.model(modelKey);
         w4rec = w4m != null ? w4m.fx.get(out.fxName) : null;
      }

      int w4evCount = ev != null ? (int)ev.paramD("count", 10.0) : 10;
      if (w4rec == null) {
         // no recipe: TODAY'S generic burst (material-39 look + the exact
         // count law), repositioned to the resolved anchor.
         out.count = Math.max(4, w4evCount);
         out.r = out.g = out.b = out.r2 = out.g2 = out.b2 = 0.6F;
         out.size = 2.4F;
         out.life = 0.7;
         out.kind = "generic";
         return;
      }

      out.hasRecipe = true;
      Object w4c = w4rec.get("count");
      out.count = w4c instanceof Number var5
         ? Math.max(1, Math.min(64, var5.intValue())) : Math.max(1, w4evCount);
      Object w4s = w4rec.get("size");
      out.size = w4s instanceof Number var6 ? Math.max(0.4F, var6.floatValue()) : 2.4F;
      Object w4l = w4rec.get("life");
      out.life = w4l instanceof Number var7 ? Math.max(0.05, var7.doubleValue()) : 0.7;
      Object w4k = w4rec.get("kind");
      out.kind = w4k instanceof String var8 && !var8.isEmpty() ? var8 : "burst";
      float[] w4col = w4RecipeColors(modelKey, out.fxName, w4rec); // latched once (Law 7)
      out.r = w4col[0];
      out.g = w4col[1];
      out.b = w4col[2];
      out.r2 = w4col[3];
      out.g2 = w4col[4];
      out.b2 = w4col[5];
   }

   /** the recipe's hex pair, parsed ONCE per (model, fx name) and latched
   * (Law 7 - steady-state events do zero string work). float[6] = r,g,b of
   * "color", then r,g,b of "color2" (color copied when color2 is absent,
   * so the per-particle alternation collapses to a single tint). */
   private static final Map<String, Map<String, float[]>> W4_FX_COLORS = new HashMap<>();

   private static float[] w4RecipeColors(String var0, String var1, Map<String, Object> var2) {
      Map<String, float[]> var3 = W4_FX_COLORS.get(var0);
      if (var3 == null) {
         var3 = new HashMap<>();
         W4_FX_COLORS.put(var0, var3);
      }

      float[] var4 = var3.get(var1);
      if (var4 == null) {
         float[] var5 = w4Hex(var2.get("color"), 0.6F, 0.6F, 0.6F);
         float[] var6 = var2.get("color2") != null
            ? w4Hex(var2.get("color2"), var5[0], var5[1], var5[2]) : var5;
         var4 = new float[]{var5[0], var5[1], var5[2], var6[0], var6[1], var6[2]};
         var3.put(var1, var4);
      }

      return var4;
   }

   /** "#rrggbb" -> rgb 0..1; anything malformed falls back to the given
   * default tint (the same gray the particle lane uses for unknown
   * materials). */
   private static float[] w4Hex(Object var0, float var1, float var2, float var3) {
      if (var0 instanceof String var4 && var4.length() >= 7 && var4.charAt(0) == '#') {
         try {
            int var6 = Integer.parseInt(var4.substring(1, 7), 16);
            return new float[]{(float)(var6 >> 16 & 0xFF) / 255.0F,
               (float)(var6 >> 8 & 0xFF) / 255.0F,
               (float)(var6 & 0xFF) / 255.0F};
         } catch (NumberFormatException var7) {
         }
      }

      return new float[]{var1, var2, var3};
   }

   /** emit the resolved fx through the EXISTING particle lane. The recipe
   * path spawns through Particles.spawnNature (the R20.2 additive entry:
   * the same P record, 2048 budget, update + GL_POINTS draw as burst);
   * the no-recipe path re-emits TODAY'S material-39 burst at the resolved
   * anchor. Returns the particle count pushed.
   *
   * NOTE: burst()'s World argument is unused by the existing
   * implementation (particles never collide at spawn), so a null world -
   * the mob lane has no World reference at event time - passes through
   * untouched. */
   public static int spawnResolvedFx(Particles var0, bf.world.World var1, FxSpawn var2) {
      if (var0 == null || var2 == null || var2.count <= 0) {
         return 0;
      } else if (!var2.hasRecipe) {
         var0.burst(var1, (int)Math.floor(var2.x), (int)Math.floor(var2.y), (int)Math.floor(var2.z), 39, var2.count);
         return var2.count;
      }

      int var3 = 0;

      for (int var4 = 0; var4 < var2.count && var0.live() < 2048; var4++) {
         double var5 = Math.random() - 0.5;
         double var7 = Math.random() - 0.5;
         double var9 = Math.random() - 0.5;
         double var11 = var2.x + var5 * 0.3;
         double var13 = var2.y + var7 * 0.3;
         double var15 = var2.z + var9 * 0.3;
         double var17;
         double var19;
         double var21;
         float var23 = var2.size;
         double var25 = var2.life;
         String var27 = var2.kind;
         if ("flash".equals(var27) || "aura".equals(var27) || "muzzle".equals(var27)) {
            // one bright lingering point (or a tight cluster): near-zero
            // velocity, the authored size, the authored short life
            var17 = var5 * 0.04;
            var19 = var7 * 0.04;
            var21 = var9 * 0.04;
            var23 = var2.size * 2.0F;
         } else if ("ring".equals(var27)) {
            // a horizontal radial pulse off the anchor
            double var28 = Math.random() * Math.PI * 2.0;
            double var30 = 1.1 + Math.random() * 1.1;
            var17 = Math.cos(var28) * var30;
            var21 = Math.sin(var28) * var30;
            var19 = 0.1 + Math.random() * 0.15;
            var11 = var2.x;
            var13 = var2.y;
            var15 = var2.z;
         } else if ("smoke".equals(var27)) {
            var17 = var5 * 0.06;
            var21 = var9 * 0.06;
            var19 = 0.25 + Math.random() * 0.2;
            var25 = var2.life * 1.4;
            var23 = var2.size * 1.2F;
         } else if ("spark".equals(var27)) {
            double var32 = Math.sqrt(var5 * var5 + var7 * var7 + var9 * var9) + 1.0E-9;
            double var34 = 1.6 + Math.random() * 1.6;
            var17 = var5 / var32 * var34;
            var21 = var9 / var32 * var34;
            var19 = var7 / var32 * var34 + 0.35;
         } else if ("debris".equals(var27)) {
            double var36 = Math.random() * Math.PI * 2.0;
            double var38 = 1.2 + Math.random() * 1.4;
            var17 = Math.cos(var36) * var38;
            var21 = Math.sin(var36) * var38;
            var19 = 0.8 + Math.random() * 0.6;
         } else if ("trail".equals(var27) || "beam".equals(var27)) {
            // R28 W4 DEFERRED: the trail/beam RIBBON geometry system is
            // NOT built this pass (a half-built ribbon would be worse than
            // none - see the W4 report's deferred list). The named fx emits
            // a dense, near-still, short-lived cluster AT the socket so
            // every authored trail event is VISIBLE and correctly anchored.
            var17 = var5 * 0.1;
            var19 = var7 * 0.1;
            var21 = var9 * 0.1;
            var23 = var2.size * 0.8F;
            var25 = var2.life * 0.9;
         } else {
            // "burst"/"projectile"/unknown: the up-fanned puff
            var17 = var5 * 1.2;
            var19 = 0.4 + Math.random() * 0.6;
            var21 = var9 * 1.2;
         }

         float var40 = 0.85F + (float)Math.random() * 0.3F;
         float var42 = ((var4 & 1) == 0 ? var2.r : var2.r2) * var40;
         float var43 = ((var4 & 1) == 0 ? var2.g : var2.g2) * var40;
         float var44 = ((var4 & 1) == 0 ? var2.b : var2.b2) * var40;
         var0.spawnNature(var11, var13, var15, var17, var19, var21, var42, var43, var44,
            var23 * (0.85F + (float)Math.random() * 0.3F), var25 * (0.75 + Math.random() * 0.5));
         var3++;
      }

      return var3;
   }

   /** R28 W4 (A5b): the anchor's yaw in the socketWorldInto convention
   * (toDegrees(-yaw) - the exact conversion MobRenderer/Renderer apply).
   * Entity declares no yaw; Player and Mob each own one. */
   static float w4AnchorYawDeg(bf.entity.Entity var0) {
      float var1 = var0 instanceof bf.entity.Player var2 ? var2.yaw
         : var0 instanceof bf.entity.Mob var3 ? var3.yaw : 0.0F;
      return (float)Math.toDegrees(-(double)var1);
   }

   /** R28 W4 (A5b): the rig scale for socket math - the vanguard TP body
   * renders at the 28/34 frame scale (PaperDollRenderer's exact
   * rBodyScale), every other rig at 1.0. */
   static float w4ScaleFor(String var0) {
      // R38 (Issue 2): fx anchors ride the SAME per-rig frame law as the
      // rendered body (28/frameVox through CharacterRigs.scaleFor). The old
      // special case returned 28/34 ONLY for vanguard_base_rig and 1.0 for
      // every other rig, so clip fx (trails, impacts) spawned at the wrong
      // scale on all six non-vanguard rigs; unknown models still fall to 1.0.
      float var1 = CharacterRigs.scaleFor(var0);
      return var1;
   }

   /** S6/S5 consumers: the DEFAULT runtime sink - real audio, real
    * particles, real camera impulse. Every canon cosmetic type has a
    * genuine consumer here (the historical "SFX bank reader / FX
    * consumer gap" is closed: events route to the live AudioBus cue
    * registry and the live particle emitters). */
   public static final class DefaultSink implements EventSink {
      public final bf.game.GameState state;
      public final bf.world.World world;
      public final bf.entity.Entity anchor;
      public final Particles particles;
      /** gameplay-lane listener (the EnemyBrain / boss controller) */
      public EventSink gameplay;
      /** W2 (SEAM-5 reconciliation, engine-wins): the LIVE game already has
       * surface-aware procedural footsteps for the PLAYER (Main's stepAccum
       * lane, footstepKind()). The player's AnimRuntime sink SUPPRESSES the
       * clip-footstep cue so a walking player never double-fires audio;
       * mob/boss runtimes keep the clip route (they have no procedural
       * lane). The vanguard walk/run clips still AUTHOR footstep events and
       * they still record in observe - only the player's duplicate AUDIO
       * is suppressed. */
      public final boolean suppressFootstepAudio;
      /** R28 W4 (A5b, FX CHAIN FIX): the fx-event context the AnimRuntime
       * Player pushes just before dispatching an fx event (same-file
       * handoff - the EventSink interface is UNTOUCHED, so every existing
       * sink keeps compiling and behaving). Null/empty when this sink is
       * driven by anything else: the fx branch then falls back to today's
       * generic burst. fx_pose is the REUSED per-player pose buffer
       * evaluated at the fire instant (Law 7). */
      DesignBridge fx_bridge;
      String fx_modelKey;
      Map<String, float[]> fx_pose;
      /** R28 W4 (A5b): reused resolve + spawn scratch - zero steady-state
       * allocation per fx event (Law 7). */
      private final FxSpawn w4fx = new FxSpawn();
      private final double[] w4scratch = new double[3];
      /** R28 W4 (A5b) probe surface: the last RESOLVED fx request this sink
       * consumed (authored name, world anchor, recipe flag, particle
       * count) + the total fx events handled. Written every fx event;
       * the R28 battery pins the named path, the anchoring and the
       * exactly-once law through these. */
      public String lastFxName;
      public double lastFxX, lastFxY, lastFxZ;
      public int lastFxCount;
      public boolean lastFxHasRecipe;
      public int fxEventCount;

      public DefaultSink(bf.game.GameState var0, bf.world.World var1, bf.entity.Entity var2, Particles var3) {
         this(var0, var1, var2, var3, false);
      }

      public DefaultSink(bf.game.GameState var0, bf.world.World var1, bf.entity.Entity var2, Particles var3, boolean suppressFootstepAudio) {
         this.state = var0;
         this.world = var1;
         this.anchor = var2;
         this.particles = var3;
         this.suppressFootstepAudio = suppressFootstepAudio;
      }

      @Override
      public void onClipEvent(DesignBridge.ClipEvent var0, String var1, String var2, long var3) {
         if (isGameplayEvent(var0.type)) {
            if (this.gameplay != null) {
               this.gameplay.onClipEvent(var0, var1, var2, var3);
            }

         } else {
            double var5 = this.anchor != null ? this.anchor.x : 0.0;
            double var7 = this.anchor != null ? this.anchor.y + 1.0 : 0.0;
            double var9 = this.anchor != null ? this.anchor.z : 0.0;
            switch (var0.type) {
               case "sfx": {
                  String var11 = var0.paramS("sfx", var0.name);
                  if (this.state != null) {
                     this.state.audio.play(this.world, var11, var5, var7, var9, 1.0F);
                  }
                  break;
               }
               case "camera": {
                  float var12 = (float)var0.paramD("strength", 0.3);
                  if (this.state != null) {
                     this.state.fx.addTrauma(Math.min(0.5F, var12));
                  }
                  break;
               }
               case "fx": {
                  // R28 W4 (A5b, FX CHAIN FIX, hop 1): the AUTHORED name
                  // (params.fx, e.g. "cutter_trail") was fetched into a
                  // local and DROPPED here before - every fx event spawned
                  // the same material-39 burst at entity center+1, whatever
                  // the clip asked for. Now the name routes: the rig model's
                  // fx bank (DesignBridge.Model.fx, parsed since R15 but
                  // dead until this round) drives count/color/color2/size/
                  // life/kind, and the EVENT's own socket (bone fallback)
                  // anchors the spawn through the same socketWorldInto the
                  // held-item grip uses - the pose rides fx_pose, pushed by
                  // the Player right above the dispatch. No recipe and no
                  // resolvable anchor = today's exact generic burst (never
                  // lost). The state gate became the particles gate it
                  // always implied: the branch uses the particle system,
                  // not the GameState.
                  String w4fxName = var0.paramS("fx", var0.name);
                  this.fxEventCount++;
                  if (this.particles != null) {
                     String w4key = this.fx_modelKey != null ? this.fx_modelKey : var1;
                     double w4ex = this.anchor != null ? this.anchor.x : 0.0;
                     double w4ey = this.anchor != null ? this.anchor.y : 0.0;
                     double w4ez = this.anchor != null ? this.anchor.z : 0.0;
                     resolveFx(this.fx_bridge, w4key, w4fxName, var0, w4ex, w4ey, w4ez,
                        w4AnchorYawDeg(this.anchor), w4ScaleFor(w4key), this.fx_pose,
                        this.w4fx, this.w4scratch);
                     this.lastFxName = this.w4fx.fxName;
                     this.lastFxX = this.w4fx.x;
                     this.lastFxY = this.w4fx.y;
                     this.lastFxZ = this.w4fx.z;
                     this.lastFxCount = this.w4fx.count;
                     this.lastFxHasRecipe = this.w4fx.hasRecipe;
                     spawnResolvedFx(this.particles, this.world, this.w4fx);
                  }
                  break;
               }
               case "footstep": {
                  if (!this.suppressFootstepAudio && this.state != null) {
                     this.state.audio.play(this.world, "footstep_stone", var5, var7 - 0.9, var9, 0.7F);
                  }
                  break;
               }
               case "message":
                  break;
            }
         }
      }
   }

   private AnimRuntime() {
   }
}
