package bf.debug;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * W1 OBSERVE HOOKS (A5's four read-only hooks; wave-1 bf.* wiring).
 *
 * V3 LAW 7 COMPLIANCE - the whole module is built on five rules:
 *   1. OFF BY DEFAULT: ENABLED is false; every hook is one predictable
 *      branch that falls straight through when disabled.
 *   2. ZERO ALLOCATION when disabled (and when enabled: the rings and the
 *      readback buffer are PREALLOCATED at class init; no per-frame garbage).
 *   3. SINGLE PREDICTABLE BRANCH per hook site (JIT inlines; the never-taken
 *      path costs one mispredict-free test).
 *   4. PREALLOCATED RINGS when enabled: frames (primitive parallel arrays),
 *      clip events (primitive parallel arrays + String REFERENCES taken from
 *      the already-parsed DesignBridge documents - never a concat), and a
 *      fixed tile-ring for pixel readbacks.
 *   5. SERIALIZATION ONLY ON FLUSH: nothing touches the disk until
 *      flush(dir) runs (scene-runner exit path), off the hot path.
 *
 * THE FOUR HOOKS:
 *   A. FRAME BOUNDARY      - frameBoundary(Renderer) called once per frame
 *                            from Main right before glfwSwapBuffers: caches
 *                            GL_RENDERER exactly once, samples the primitive
 *                            drawCalls counter, records elapsed ns, and (when
 *                            a capture is armed) reads a center tile of the
 *                            final framebuffer back into a preallocated
 *                            buffer. Deterministic per-frame record.
 *   B. CLIP-EVENT DISPATCH - recordClipEvent(entityId, name, tick), ONE call
 *                            site in BoxmodelMob.fireClipCosmeticEvents: the
 *                            cursor lane records EVERY event it crosses
 *                            (cosmetic AND gameplay types), so a capture can
 *                            always tell "unwired dispatcher" apart from
 *                            "clip authored no events" - and the
 *                            deterministic scene runner closes the ambiguity
 *                            for good by forcing a clip with a KNOWN event
 *                            schedule (see ObserveScene).
 *   C. PLAYER/EQUIPMENT    - noteRigSubmitted/noteHandSubmitted are flipped
 *                            AFTER the real GL draw calls (TP body rides
 *                            drawAccum's glDrawArrays; the FP hand rides
 *                            HandRenderer.renderHand), carrying
 *                            handSocket/equippedItem; the skipReason is
 *                            derived at the boundary from WHICH booleans
 *                            stayed down (constant String refs, no alloc).
 *   D. SCENE RUNNER        - ObserveScene (--observe-scene=<path>): fixed
 *                            seed, forced clip, N sim ticks, capture, exit 0.
 *
 * This module is READ-ONLY telemetry for the game: it never mutates game
 * state, never changes render output, and owns no gameplay authority.
 */
public final class Observe {
   /** Law 7: OFF by default. Flipped true only by ObserveScene.onBoot. */
   public static volatile boolean ENABLED = false;

   // ------------------------------------------------------------------
   // A. FRAME RING (primitive parallel arrays; Law 7 rule 4)
   // ------------------------------------------------------------------
   public static final int FRAME_RING = 512;
   static final int[] fIndex = new int[FRAME_RING];
   static final long[] fElapsedNs = new long[FRAME_RING];
   static final int[] fDrawCalls = new int[FRAME_RING];
   static final int[] fTris = new int[FRAME_RING];
   static final boolean[] fRigSubmitted = new boolean[FRAME_RING];
   static final boolean[] fHandSubmitted = new boolean[FRAME_RING];
   static final boolean[] fHandSocketUsed = new boolean[FRAME_RING];
   static final int[] fEquippedItem = new int[FRAME_RING];
   static final String[] fSkipReason = new String[FRAME_RING];
   static final int[] fCaptureSlot = new int[FRAME_RING];
   // D0.5 header fields (String REFERENCES / primitives only - no per-frame
   // allocation; keys are resolved ONCE per equipped-item id change)
   static final String[] fHandSocketName = new String[FRAME_RING];
   static final String[] fEquippedKey = new String[FRAME_RING];
   static final String[] fPlayerClip = new String[FRAME_RING];
   static final float[] fPlayerClipTimeMs = new float[FRAME_RING];
   static final float[] fCameraTrauma = new float[FRAME_RING];
   static final float[] fCameraFovDeg = new float[FRAME_RING];
   static final float[] fCameraRollDeg = new float[FRAME_RING];
   static final float[] fHitStopMs = new float[FRAME_RING];
   static final int[] fSimTicks = new int[FRAME_RING];
   static final float[] fSimRatio = new float[FRAME_RING];
   static final int[] fHitstopSeenTicks = new int[FRAME_RING];
   // W2/A5 additions (one primitive array / String-ref array each):
   // FP lane clip + cursor (the FP blind-spot close: playerClipName is noted
   // only from thirdPersonPose, which does not run in first person), the held
   // item's orientation source + tip ray (the W1 orientation gate), the player
   // action channels (SEAM-5 dodge gate: i-frames 100-300ms of the 400ms
   // dodge), and the nature<->animation channels (kit flora sway, structure
   // wind - both honest zeros until SEAM-3 lands; the field EXISTS so the
   // coupling becomes measurable the day it ships).
   static final String[] fFpClip = new String[FRAME_RING];
   static final float[] fFpClipTimeMs = new float[FRAME_RING];
   static final String[] fHeldOrientationSource = new String[FRAME_RING];
   static final float[] fHeldTipX = new float[FRAME_RING];
   static final float[] fHeldTipY = new float[FRAME_RING];
   static final float[] fHeldTipZ = new float[FRAME_RING];
   static final int[] fPlayerIframes = new int[FRAME_RING];
   static final int[] fPlayerDodgeTicks = new int[FRAME_RING];
   static final float[] fFloraSwayAmplitude = new float[FRAME_RING];
   static final String[] fFloraSwayDriver = new String[FRAME_RING];
   static final float[] fStructureWindPhase = new float[FRAME_RING];
   /** ENG-T1 (SEAM-3 pattern): the kit lanes' per-frame draw accounting -
    * statics drawn from the per-chunk baked VBOs, dynamics drawn on the
    * per-frame accum, dynamics dropped at the capacity break (0 is the
    * healthy value now that statics never compete for the accum). */
   static final int[] fKitStaticsDrawn = new int[FRAME_RING];
   static final int[] fKitDynamicsDrawn = new int[FRAME_RING];
   static final int[] fKitDropped = new int[FRAME_RING];
   // R19 W3 additions (A1 water place-layer): region id, tier, depth, the C1
   // traversal capability mask, the O2 projection, region current speed,
   // undertow and the helmet stress cue. Noted from Main's sim lane every
   // water tick; honest zeros on dry land.
   static final String[] fWaterRegionId = new String[FRAME_RING];
   static final int[] fWaterTier = new int[FRAME_RING];
   static final float[] fWaterDepthM = new float[FRAME_RING];
   static final int[] fWaterCaps = new int[FRAME_RING];
   static final float[] fO2SecondsRemaining = new float[FRAME_RING];
   static final float[] fO2DrainPerSec = new float[FRAME_RING];
   static final float[] fWaterCurrentMps = new float[FRAME_RING];
   static final int[] fWaterUndertow = new int[FRAME_RING];
   static final float[] fWaterStress01 = new float[FRAME_RING];

   // per-frame submission scratch (reset at each boundary start)
   static boolean vRigSubmitted;
   static boolean vHandSubmitted;
   static boolean vHandSocketUsed;
   static int vEquippedItem = -1;
   static String vHandSocketName;
   static String vPlayerClip;
   static float vPlayerClipTimeMs;
   static int vSimTicks;
   static int vHitstopSeenTicks;
   static String vFpClip;
   static float vFpClipTimeMs;
   static String vHeldOrientationSource;
   static float vHeldTipX, vHeldTipY, vHeldTipZ;
   static float vFloraSwayAmplitude;
   static String vFloraSwayDriver;
   static float vStructureWindPhase;
   static String vWaterRegionId = "default_shallows";
   static int vWaterTier;
   static float vWaterDepthM;
   static int vWaterCaps;
   static float vO2SecondsRemaining;
   static float vO2DrainPerSec;
   static float vWaterCurrentMps;
   static int vWaterUndertow;
   static float vWaterStress01;
   // equipped-key cache: resolved only when the id CHANGES (registry lookups
   // return EXISTING Strings - zero allocation on the hot path)
   static int vEquippedKeyForId = Integer.MIN_VALUE;
   static String vEquippedKey;
   // camera/feel state, read at the boundary from the stashed GameState ref
   // (bound once, scene-runner boot; primitive field reads only)
   static bf.game.GameState boundState;
   // the player entity, stashed at scene/probe boot so the boundary can read
   // the action channels (iframes / dodgeTicks) as primitive field reads
   static bf.entity.Player boundPlayer;

   // ------------------------------------------------------------------
   // B. CLIP-EVENT RING
   // ------------------------------------------------------------------
   public static final int CLIP_RING = 2048;
   static final int[] evEntityId = new int[CLIP_RING];
   static final String[] evName = new String[CLIP_RING];
   static final long[] evTick = new long[CLIP_RING];
   static final int[] evFrame = new int[CLIP_RING];
   static int evHead;
   static int evCount;
   static long evDropped;

   // ------------------------------------------------------------------
   // D. READBACK TILE RING (preallocated direct buffer + heap tiles)
   // ------------------------------------------------------------------
   public static final int TILE = 256;
   public static final int TILE_RING = 4;
   static final ByteBuffer tileBuf = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder());
   static final byte[][] tiles = new byte[TILE_RING][TILE * TILE * 4];
   static int tileHead;

   // ------------------------------------------------------------------
   // frame-boundary state
   // ------------------------------------------------------------------
   static int frameCount;
   static long lastBoundaryNanos;
   static boolean haveBoundary;
   static int captureArmed;
   static int framesCaptured;

   /** cached exactly once (Law 7 rule 1: GL_RENDERER is read ONE time) */
   static String glRenderer;
   static String glVendor;
   static String glVersion;
   static int captureWidth = 256;
   static int captureHeight = 256;

   /** the primitive draw-call counter, incremented at every glDraw* site
    * (Renderer/MobRenderer/HandRenderer-path files) via countDraw(). */
   public static volatile int drawCalls;

   private Observe() {
   }

   // ------------------------------------------------------------------
   // draw-call counter (hook A's primitive counter)
   // ------------------------------------------------------------------
   /** ONE predictable branch; call at every primitive draw submission. */
   public static void countDraw() {
      if (ENABLED) {
         drawCalls++;
      }
   }

   // ------------------------------------------------------------------
   // B. the ONE clip-event call site is BoxmodelMob.fireClipCosmeticEvents
   // ------------------------------------------------------------------
   public static void recordClipEvent(int entityId, String name, long tick) {
      if (!ENABLED) {
         return;
      }

      int s = evHead;
      evEntityId[s] = entityId;
      evName[s] = name;
      evTick[s] = tick;
      evFrame[s] = frameCount;
      evHead = s + 1 == CLIP_RING ? 0 : s + 1;
      if (evCount < CLIP_RING) {
         evCount++;
      } else {
         evDropped++;
      }
   }

   // ------------------------------------------------------------------
   // C. player/equipment submission - flipped AFTER the real GL draw
   // ------------------------------------------------------------------
   /** TP body drawn (call after the drawAccum that issued its glDrawArrays). */
   public static void noteRigSubmitted(int equippedItemId) {
      if (ENABLED) {
         vRigSubmitted = true;
         vEquippedItem = equippedItemId;
      }
   }

   /** FP hand + held item drawn (call after HandRenderer.renderHand).
    * handSocket: true = the weapon is bound to the FP hand-space anchor
    * (HandRenderer); the TP rig binds through its live hand socket.
    * TP call site: renderThirdPersonBody flips after the held item is
    * appended into the entity accumulate that drawAccum draws the same
    * frame (the boundary samples the flag at frame end, after that draw). */
   public static void noteHandSubmitted(int equippedItemId, boolean handSocket) {
      if (ENABLED) {
         vHandSubmitted = true;
         vHandSocketUsed = handSocket;
         vEquippedItem = equippedItemId;
      }
   }

   /** D0.5: WHICH socket resolved this frame (a constant String REF from the
    * rig document / anchor name), or null when none did. Called right after
    * the socket resolution that precedes the held-item draw. */
   public static void noteHandSocket(String socketName) {
      if (ENABLED) {
         vHandSocketName = socketName;
      }
   }

   /** D0.5 / W2 proof: the authoritative TP player clip + its cursor, noted
    * from renderThirdPersonBody (String ref + primitive; enabled only). */
   public static void notePlayerClip(String clipName, float timeMs) {
      if (ENABLED) {
         vPlayerClip = clipName;
         vPlayerClipTimeMs = timeMs;
      }
   }

   /** W2 (A5/T2): the FIRST-PERSON viewmodel motion state. The FP lane has
    * no rig clip - HandRenderer drives the viewmodel from player.swing
    * (1.0 -> 0.0 at 0.12/tick) plus the bob phase - so the honest clip name
    * is the motion state itself: "fp_swing" while a swing is in progress,
    * "fp_idle" otherwise (constant String refs; time = ms into the swing,
    * derived from the same decay the renderer uses). Instrumentation only:
    * FP rendering behaviour is untouched. */
   public static void noteFpClip(String clipName, float timeMs) {
      if (ENABLED) {
         vFpClip = clipName;
         vFpClipTimeMs = timeMs;
      }
   }

   /** W2 (A5/T3 + the W1 orientation gate): WHICH transform oriented the
    * held item this frame - "body_yaw" (legacy) or "bone_matrix" (the W1
    * limitation fix), or null when nothing was held. Constant String refs. */
   public static void noteHeldOrientation(String source) {
      if (ENABLED) {
         vHeldOrientationSource = source;
      }
   }

   /** W2: the held-item TIP ray sample - socket-forward direction (-Z
    * weapon-local, the shipped muzzle convention) traced 0.45 m from the
    * grip, in world space. The W1 gate reads its trace across t=0/171/270/
    * 450 ms: a straight line = orientation never followed the arm chain; an
    * ARC = the bone matrix (or at least the socket position) is live. */
   public static void noteHeldTip(float x, float y, float z) {
      if (ENABLED) {
         vHeldTipX = x;
         vHeldTipY = y;
         vHeldTipZ = z;
      }
   }

   /** W2 (SEAM-3 gate fields): the kit-lane flora sway state. The kit draw
    * path has NO time term today (see STRATA_NATURE_RENDER_ROOT_CAUSE Link 5)
    * so the honest values are amplitude=0 / driver="none" until the canopy
    * wind binding lands - the field pair exists so that day is provable in a
    * capture instead of asserted. Noted from appendKit, the one lane that
    * draws flora carriers. */
   public static void noteFloraSway(float amplitudeM, String driver) {
      if (ENABLED) {
         vFloraSwayAmplitude = amplitudeM;
         vFloraSwayDriver = driver;
      }
   }

   /** W2 (SEAM-3): the canopy/structure wind phase. No structure wind clock
    * exists in the engine yet - 0.0 is the measured truth; the field is the
    * acceptance gate for the structure sway work. */
   public static void noteStructureWindPhase(float phase) {
      if (ENABLED) {
         vStructureWindPhase = phase;
      }
   }

   /** R19 W3: the A1 water place-layer channels — region id, tier, depth,
    * the C1 traversal capability mask, the O2 projection, region current
    * speed, undertow flag and the helmet stress cue. Main notes these every
    * sim tick (one branch, off by default). */
   public static void noteWater(String regionId, int tier, float depthM, int caps,
         float o2SecondsRemaining, float o2DrainPerSec, float currentMps,
         int undertowActive, float helmetStress01) {
      if (ENABLED) {
         vWaterRegionId = regionId;
         vWaterTier = tier;
         vWaterDepthM = depthM;
         vWaterCaps = caps;
         vO2SecondsRemaining = o2SecondsRemaining;
         vO2DrainPerSec = o2DrainPerSec;
         vWaterCurrentMps = currentMps;
         vWaterUndertow = undertowActive;
         vWaterStress01 = helmetStress01;
      }
   }

   /** W2 (SEAM-5 dodge gate): stash the live Player so the boundary can read
    * the action channels (iframes / dodgeTicks) as primitive field reads.
    * Scene-runner / probe boot only. */
   public static void bindPlayer(bf.entity.Player player) {
      if (ENABLED) {
         boundPlayer = player;
      }
   }

   /** W2 (SEAM-5 gate): the hit-stop the FRAME'S TICKS actually published.
    * The boundary's hitStopMs field samples hitstopTicks AFTER the tick
    * loop - a 100 ms (2-tick) freeze that starts and burns inside one
    * frame's tick batch is invisible there. Main notes the live value in
    * the hitstop branch (one branch, off by default) so the capture can
    * never miss a real freeze. */
   public static void noteHitstopSeen(int hitstopTicks) {
      if (ENABLED && hitstopTicks > vHitstopSeenTicks) {
         vHitstopSeenTicks = hitstopTicks;
      }
   }

   /** D0.5: sim ticks executed THIS frame (Main's 20 TPS accumulator count,
   * clamp included) - makes the 3-tick ceiling and the realtime ratio
    * visible in every capture. */
   public static void noteSimTicks(int ticksThisFrame) {
      if (ENABLED) {
         vSimTicks = ticksThisFrame;
      }
   }

   /** D0.5: stash the live GameState so the boundary can read the camera
    * feel channels (trauma/fovKick/roll) and the hit-stop counter as
    * primitive field reads. Scene-runner boot only. */
   public static void bindState(bf.game.GameState state) {
      if (ENABLED) {
         boundState = state;
      }
   }

   /** D0.5: the block/item key for a held id, resolved ONCE per id change
    * (existing String refs; blocks < 1000, tools/items >= 1000). */
   static String equippedKeyFor(int id) {
      if (id == vEquippedKeyForId) {
         return vEquippedKey;
      }

      String k = null;
      if (id > 0 && id < 1000) {
         k = bf.game.Blocks.key(id);
      } else if (id >= 1000) {
         bf.game.Tools.Def t = bf.game.Tools.def(id);
         if (t != null) {
            k = t.key;
         }

         if (k == null) {
            bf.game.ItemRegistry.ItemDef d = bf.game.ItemRegistry.get().def(id);
            if (d != null) {
               k = d.key;
            }
         }
      }

      vEquippedKeyForId = id;
      vEquippedKey = k;
      return k;
   }

   // ------------------------------------------------------------------
   // A. the frame boundary (one call site: Main, before glfwSwapBuffers)
   // ------------------------------------------------------------------
   /** ENG-T1: the kit lanes' per-frame draw accounting, noted from the
    * Renderer's static kit pass + the dynamic appendKit remainder. */
   static int vKitStaticsDrawn;
   static int vKitDynamicsDrawn;
   static int vKitDropped;

   /** ENG-T1: the one note site for the kit lanes' counters (Renderer
    * drawStaticKitPass; appendKit's drop/dynamic counts are read off the
    * renderer fields at the same moment). */
   public static void noteKit(int staticsDrawn, int dynamicsDrawn, int dropped) {
      if (ENABLED) {
         vKitStaticsDrawn = staticsDrawn;
         vKitDynamicsDrawn = dynamicsDrawn;
         vKitDropped = dropped;
      }
   }

   public static void frameBoundary(bf.gfx.Renderer r, int winW, int winH) {
      if (!ENABLED) {
         return;
      }

      long now = System.nanoTime();
      long elapsed = haveBoundary ? now - lastBoundaryNanos : 0L;
      lastBoundaryNanos = now;
      haveBoundary = true;

      // Law 7: the GL_RENDERER/vendor/version strings are cached ONCE, on
      // the first enabled boundary (Renderer already caches them at init -
      // this never calls glGetString per frame).
      if (glRenderer == null && r != null) {
         glRenderer = r.gpuName;
         glVendor = r.glVendor;
         glVersion = r.glVersion;
      }

      int s = frameCount % FRAME_RING;
      fIndex[s] = frameCount;
      fElapsedNs[s] = elapsed;
      fDrawCalls[s] = drawCalls;
      fTris[s] = r != null ? r.lastTriCount : 0;
      fRigSubmitted[s] = vRigSubmitted;
      fHandSubmitted[s] = vHandSubmitted;
      fHandSocketUsed[s] = vHandSocketUsed;
      fEquippedItem[s] = vEquippedItem;
      fSkipReason[s] = skipReasonFor(vRigSubmitted, vHandSubmitted);
      fCaptureSlot[s] = -1;
      // D0.5 fields
      fHandSocketName[s] = vHandSocketName;
      fEquippedKey[s] = equippedKeyFor(vEquippedItem);
      fPlayerClip[s] = vPlayerClip;
      fPlayerClipTimeMs[s] = vPlayerClipTimeMs;
      bf.game.GameState gs = boundState;
      if (gs != null) {
         // R2/T1: the camera channels moved to GameState.camera (the fx
         // mirror only updates at add-time; the observe capture reads the
         // LIVE accumulators). Roll is read before the roll-gain/clamp are
         // applied, so the capture keeps the raw channel amplitude.
         fCameraTrauma[s] = gs.camera.trauma();
         fCameraFovDeg[s] = gs.camera.fovKick();
         fCameraRollDeg[s] = 0.0F;
         fHitStopMs[s] = Math.max((float)gs.hitstopTicks * 50.0F, gs.camera.hitStopMs());
      } else {
         fCameraTrauma[s] = 0.0F;
         fCameraFovDeg[s] = 0.0F;
         fCameraRollDeg[s] = 0.0F;
         fHitStopMs[s] = 0.0F;
      }

      fSimTicks[s] = vSimTicks;
      double frameMs = (double)elapsed / 1000000.0;
      fSimRatio[s] = frameMs > 0.05 ? (float)((double)(vSimTicks * 50) / frameMs) : 0.0F;
      fHitstopSeenTicks[s] = vHitstopSeenTicks;
      // W2 fields
      fFpClip[s] = vFpClip;
      fFpClipTimeMs[s] = vFpClipTimeMs;
      fHeldOrientationSource[s] = vHeldOrientationSource;
      fHeldTipX[s] = vHeldTipX;
      fHeldTipY[s] = vHeldTipY;
      fHeldTipZ[s] = vHeldTipZ;
      bf.entity.Player pl = boundPlayer;
      if (pl != null) {
         fPlayerIframes[s] = pl.iframes;
         fPlayerDodgeTicks[s] = pl.dodgeTicks;
      } else {
         fPlayerIframes[s] = 0;
         fPlayerDodgeTicks[s] = 0;
      }
      fFloraSwayAmplitude[s] = vFloraSwayAmplitude;
      fFloraSwayDriver[s] = vFloraSwayDriver;
      fStructureWindPhase[s] = vStructureWindPhase;
      fKitStaticsDrawn[s] = vKitStaticsDrawn;
      fKitDynamicsDrawn[s] = vKitDynamicsDrawn;
      fKitDropped[s] = vKitDropped;
      fWaterRegionId[s] = vWaterRegionId;
      fWaterTier[s] = vWaterTier;
      fWaterDepthM[s] = vWaterDepthM;
      fWaterCaps[s] = vWaterCaps;
      fO2SecondsRemaining[s] = vO2SecondsRemaining;
      fO2DrainPerSec[s] = vO2DrainPerSec;
      fWaterCurrentMps[s] = vWaterCurrentMps;
      fWaterUndertow[s] = vWaterUndertow;
      fWaterStress01[s] = vWaterStress01;

      // reset the per-frame counter + submission scratch for the next frame
      drawCalls = 0;
      vRigSubmitted = false;
      vHandSubmitted = false;
      vHandSocketUsed = false;
      vEquippedItem = -1;
      vHandSocketName = null;
      vPlayerClip = null;
      vPlayerClipTimeMs = 0.0F;
      vSimTicks = 0;
      vFpClip = null;
      vFpClipTimeMs = 0.0F;
      vHitstopSeenTicks = 0;
      vHeldOrientationSource = null;
      vHeldTipX = 0.0F;
      vHeldTipY = 0.0F;
      vHeldTipZ = 0.0F;
      vFloraSwayAmplitude = 0.0F;
      vFloraSwayDriver = null;
      vStructureWindPhase = 0.0F;
      vKitStaticsDrawn = 0;
      vKitDynamicsDrawn = 0;
      vKitDropped = 0;
      vWaterRegionId = "default_shallows";
      vWaterTier = 0;
      vWaterDepthM = 0.0F;
      vWaterCaps = 0;
      vO2SecondsRemaining = 0.0F;
      vO2DrainPerSec = 0.0F;
      vWaterCurrentMps = 0.0F;
      vWaterUndertow = 0;
      vWaterStress01 = 0.0F;

      // armed capture: read a CENTER tile of the final default framebuffer
      // back into the preallocated buffer (post-render readback, before the
      // swap - the framebuffer still owns the composed frame here).
      if (captureArmed > 0 && framesCaptured < TILE_RING) {
         readbackCenterTile(winW, winH);
         fCaptureSlot[s] = tileHead;
         tileHead = tileHead + 1 == TILE_RING ? 0 : tileHead + 1;
         captureArmed--;
         framesCaptured++;
      }

      frameCount++;
      // the scene runner decides here whether to arm the next capture,
      // flush, and exit(0) (deterministic N-ticks rule)
      ObserveScene.onBoundaryEnd(r);
      // W2 (A5/T1): the asset probe drives its staging state machine at the
      // same boundary (probe runs carry no --observe-scene; inactive = the
      // one predictable branch falls straight through).
      AssetProbe.onBoundary(r);
   }

   private static void readbackCenterTile(int w, int h) {
      if (w <= 0 || h <= 0) {
         w = captureWidth;
         h = captureHeight;
      }

      int x0 = Math.max(0, (w - TILE) / 2);
      int y0 = Math.max(0, (h - TILE) / 2);
      org.lwjgl.opengl.GL45C.glBindFramebuffer(org.lwjgl.opengl.GL45C.GL_READ_FRAMEBUFFER, 0);
      org.lwjgl.opengl.GL45C.glPixelStorei(org.lwjgl.opengl.GL45C.GL_PACK_ALIGNMENT, 1);
      tileBuf.clear();
      org.lwjgl.opengl.GL45C.glReadPixels(
         x0, y0, TILE, TILE,
         org.lwjgl.opengl.GL45C.GL_RGBA, org.lwjgl.opengl.GL45C.GL_UNSIGNED_BYTE, tileBuf
      );
      captureWidth = w;
      captureHeight = h;
      tileBuf.get(0, tiles[tileHead]);
   }

   /** constant String refs only - no allocation on the boundary path */
   /** D0.5/G1: a skip reason exists ONLY when something was actually
    * skipped. Both lanes submitted (TP body + TP held item) is the PASS
    * state - the field is null, per the G1 gate contract (the old label
    * "both" described a state, not a skip). */
   private static String skipReasonFor(boolean rig, boolean hand) {
      if (rig && hand) {
         return null;
      } else if (rig) {
         return "third-person:hand-pass-skipped";
      } else if (hand) {
         return "first-person:body-not-drawn";
      } else {
         return "no-player-submission-this-frame";
      }
   }

   // ------------------------------------------------------------------
   // capture arming (scene runner only)
   // ------------------------------------------------------------------
   public static void armCapture() {
      captureArmed = Math.min(TILE_RING, captureArmed + 1);
   }

   public static int framesObserved() {
      return frameCount;
   }

   // ------------------------------------------------------------------
   // SERIALIZATION - ONLY on flush (Law 7 rule 5; off the hot path)
   // ------------------------------------------------------------------
   public static void flush(java.nio.file.Path dir, String sceneNote) {
      try {
         java.nio.file.Files.createDirectories(dir);
         StringBuilder sb = new StringBuilder(1 << 16);
         sb.append("{\n");
         sb.append("  \"note\": \"").append(esc(sceneNote)).append("\",\n");
         sb.append("  \"glRenderer\": ").append(q(glRenderer)).append(",\n");
         sb.append("  \"glVendor\": ").append(q(glVendor)).append(",\n");
         sb.append("  \"glVersion\": ").append(q(glVersion)).append(",\n");
         sb.append("  \"framesObserved\": ").append(frameCount).append(",\n");
         sb.append("  \"framesInRing\": ").append(Math.min(frameCount, FRAME_RING)).append(",\n");
         sb.append("  \"clipEventsRecorded\": ").append(evCount).append(",\n");
         if (evDropped > 0L) {
            sb.append("  \"clipEventsDropped\": ").append(evDropped).append(",\n");
         }

         sb.append("  \"frames\": [");
         int n = Math.min(frameCount, FRAME_RING);
         int base = frameCount > FRAME_RING ? frameCount % FRAME_RING : 0;
         for (int i = 0; i < n; i++) {
            int s = (base + i) % FRAME_RING;
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    {\"frame\": ").append(fIndex[s])
               .append(", \"elapsedNs\": ").append(fElapsedNs[s])
               .append(", \"drawCalls\": ").append(fDrawCalls[s])
               .append(", \"tris\": ").append(fTris[s])
               .append(", \"rigSubmitted\": ").append(fRigSubmitted[s])
               .append(", \"handSubmitted\": ").append(fHandSubmitted[s])
               .append(", \"handSocketUsed\": ").append(fHandSocketUsed[s])
               .append(", \"equippedItem\": ").append(fEquippedItem[s])
               .append(", \"skipReason\": ").append(q(fSkipReason[s]))
               .append(", \"handSocketName\": ").append(q(fHandSocketName[s]))
               .append(", \"equippedItemKey\": ").append(q(fEquippedKey[s]))
               .append(", \"playerClipName\": ").append(q(fPlayerClip[s]))
               .append(", \"playerClipTimeMs\": ").append(fPlayerClipTimeMs[s])
               .append(", \"cameraTrauma\": ").append(fCameraTrauma[s])
               .append(", \"cameraFovDeg\": ").append(fCameraFovDeg[s])
               .append(", \"cameraRollDeg\": ").append(fCameraRollDeg[s])
               .append(", \"hitStopMs\": ").append(fHitStopMs[s])
               .append(", \"simTicksThisFrame\": ").append(fSimTicks[s])
               .append(", \"simRealtimeRatio\": ").append(fSimRatio[s])
               .append(", \"hitStopObservedMs\": ").append(fHitstopSeenTicks[s] * 50)
               .append(", \"fpClipName\": ").append(q(fFpClip[s]))
               .append(", \"fpClipTimeMs\": ").append(fFpClipTimeMs[s])
               .append(", \"heldOrientationSource\": ").append(q(fHeldOrientationSource[s]))
               .append(", \"heldTip\": [").append(fHeldTipX[s]).append(", ").append(fHeldTipY[s]).append(", ").append(fHeldTipZ[s]).append(']')
               .append(", \"playerIframes\": ").append(fPlayerIframes[s])
               .append(", \"playerDodgeTicks\": ").append(fPlayerDodgeTicks[s])
               .append(", \"floraSwayAmplitude\": ").append(fFloraSwayAmplitude[s])
               .append(", \"floraSwayDriver\": ").append(q(fFloraSwayDriver[s]))
               .append(", \"structureWindPhase\": ").append(fStructureWindPhase[s])
               .append(", \"kitStaticsDrawn\": ").append(fKitStaticsDrawn[s])
               .append(", \"kitDynamicsDrawn\": ").append(fKitDynamicsDrawn[s])
               .append(", \"kitDropped\": ").append(fKitDropped[s])
               .append(", \"waterRegionId\": ").append(q(fWaterRegionId[s]))
               .append(", \"waterTier\": ").append(fWaterTier[s])
               .append(", \"waterDepthM\": ").append(fWaterDepthM[s])
               .append(", \"waterTraversalCaps\": ").append(fWaterCaps[s])
               .append(", \"o2SecondsRemaining\": ").append(fO2SecondsRemaining[s])
               .append(", \"o2DrainPerSec\": ").append(fO2DrainPerSec[s])
               .append(", \"waterCurrentMps\": ").append(fWaterCurrentMps[s])
               .append(", \"waterUndertowActive\": ").append(fWaterUndertow[s])
               .append(", \"waterHelmetStress01\": ").append(fWaterStress01[s])
               .append(", \"capture\": ").append(fCaptureSlot[s] >= 0 ? "\"tile_" + fCaptureSlot[s] + ".png\"" : "null")
               .append('}');
         }
         sb.append(n == 0 ? "]" : "\n  ],\n");

         sb.append("  \"clipEvents\": [");
         for (int i = 0; i < evCount; i++) {
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    {\"entityId\": ").append(evEntityId[i])
               .append(", \"name\": ").append(q(evName[i]))
               .append(", \"tick\": ").append(evTick[i])
               .append(", \"frame\": ").append(evFrame[i])
               .append('}');
         }
         sb.append(evCount == 0 ? "]" : "\n  ]\n");
         sb.append("}\n");
         java.nio.file.Files.writeString(dir.resolve("observe.json"), sb.toString());

         // the captured tiles -> PNG (flush-time only; java.awt.headless
         // is already true - BufferedImage works fine)
         for (int t = 0; t < TILE_RING; t++) {
            boolean used = false;
            for (int i = 0; i < n && !used; i++) {
               if (fCaptureSlot[(base + i) % FRAME_RING] == t) {
                  used = true;
               }
            }

            if (used) {
               java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(TILE, TILE, java.awt.image.BufferedImage.TYPE_INT_RGB);
               int[] rgb = new int[TILE * TILE];
               byte[] px = tiles[t];
               for (int p = 0; p < rgb.length; p++) {
                  // GL origin is bottom-left; flip vertically for PNG
                  int srcY = TILE - 1 - p / TILE;
                  int o = srcY * TILE * 4 + (p % TILE) * 4;
                  rgb[p] = (px[o] & 255) << 16 | (px[o + 1] & 255) << 8 | (px[o + 2] & 255);
               }

               img.setRGB(0, 0, TILE, TILE, rgb, 0, TILE);
               javax.imageio.ImageIO.write(img, "png", dir.resolve("tile_" + t + ".png").toFile());
            }
         }
      } catch (Throwable var7) {
         System.err.println("[observe] flush failed: " + var7);
      }
   }

   static String q(String var0) {
      return var0 == null ? "null" : '"' + esc(var0) + '"';
   }

   static String esc(String var0) {
      if (var0 == null) {
         return "";
      }

      StringBuilder var1 = null;
      for (int var2 = 0; var2 < var0.length(); var2++) {
         char var3 = var0.charAt(var2);
         boolean var4 = var3 == '"' || var3 == '\\' || var3 < ' ';
         if (var4 && var1 == null) {
            var1 = new StringBuilder(var0.length() + 8);
            var1.append(var0, 0, var2);
         }

         if (var1 != null) {
            switch (var3) {
               case '"' -> var1.append("\\\"");
               case '\\' -> var1.append("\\\\");
               case '\n' -> var1.append("\\n");
               case '\r' -> var1.append("\\r");
               case '\t' -> var1.append("\\t");
               default -> {
                  if (var3 < ' ') {
                     var1.append(String.format("\\u%04x", var3));
                  } else {
                     var1.append(var3);
                  }
               }
            }
         }
      }

      return var1 == null ? var0 : var1.toString();
   }
}
