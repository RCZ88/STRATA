package bf.gfx;

import java.util.ArrayList;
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
      private final List<Player> overlays = new ArrayList<>();
      private EventSink sink;

      public Player(String var0, DesignBridge var1) {
         this.ownerKey = var0;
         this.bridge = var1;
      }

      public void sink(EventSink var0) {
         this.sink = var0;
      }

      public long actionId() {
         return this.actionId;
      }

      public String clip() {
         return this.clipName;
      }

      /** select a clip: idempotent when the same clip is already playing
       * (per-tick selection calls are safe); a FINISHED non-loop clip
       * re-arms. Call restart() to force a fresh action instance. */
      public void play(String var0, float var1) {
         DesignBridge.Clip var2 = this.bridge == null ? null : this.bridge.clip(this.ownerKey, var0);
         boolean var3 = !this.clipName.isEmpty() && var2 != null && !var2.loop && this.presTimeSec >= (double)var2.duration;
         if (!var0.equals(this.clipName) || var3) {
            this.arm(var0, var1);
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

            if (!isGameplayEvent(var4.type) && this.sink != null) {
               this.sink.onClipEvent(var4, this.ownerKey, this.clipName, this.actionId);
            }
         }

      }

      private DesignBridge.Clip clipRef() {
         return this.bridge == null ? null : this.bridge.clip(this.ownerKey, this.clipName);
      }

      /** current pose (rotPos map, VOXEL->block conversion included) */
      public Map<String, float[]> pose() {
         DesignBridge.Clip var0 = this.clipRef();
         Map<String, float[]> var1 = new java.util.HashMap<>();
         if (var0 != null) {
            DesignBridge.evalClip(var0, (float)this.presTimeSec, var1);
         }

         return var1;
      }

      /** current per-bone visual state (scale/color/visible) */
      public Map<String, DesignBridge.Visual> visual() {
         DesignBridge.Clip var0 = this.clipRef();
         Map<String, DesignBridge.Visual> var1 = new java.util.HashMap<>();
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
                  String var13 = var0.paramS("fx", var0.name);
                  if (this.state != null) {
                     this.particles.burst(this.world, (int)Math.floor(var5), (int)Math.floor(var7), (int)Math.floor(var9), 39, Math.max(4, (int)var0.paramD("count", 10.0)));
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
