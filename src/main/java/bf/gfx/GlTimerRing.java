package bf.gfx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;

/**
 * R32 instrumentation (PERFORMANCE doc §7) - the NON-BLOCKING GL TIMER RING.
 *
 * A 4-slot ring of GL_TIME_ELAPSED query pairs per render pass: begin(pass)
 * issues glBeginQuery into slot (frameIndex % 4) of that pass; collect(pass)
 * reads the result of the slot written 3 FRAMES AGO. THE 3-FRAME-OLD LAW
 * (the whole reason this class exists): NEVER call GL_QUERY_RESULT on the
 * same frame you issue the query - an unretired timer query forces a full
 * pipeline flush (the driver must drain to know the elapsed time), which
 * would destroy the very frame being measured. Reading 3 frames late gives
 * the GPU three full frames of slack, and the 4th slot keeps the reused slot
 * one frame away from its next begin() so a slow result never collides.
 *
 * Polling is ALWAYS two-step, in this order, and never blocks:
 *   1. glGetQueryObjectiv(id, GL_QUERY_RESULT_AVAILABLE) - if 0, count a
 *      miss (notReady) and return -1. The value comes "a frame late or
 *      never", which is exactly the non-blocking contract.
 *   2. glGetQueryObjectiv(id, GL_QUERY_RESULT) - only after availability
 *      confirmed. Result of a GL_TIME_ELAPSED query is nanoseconds.
 *
 * SOFTWARE RENDERER LAW: under llvmpipe / softpipe / SVGA3D the GPU timer
 * values are meaningless (a CPU rasteriser has no GPU clock to report), so
 * collect() skips ALL polling when setSoftwareRenderer(true) says so and
 * returns -1 without touching GL. setSoftwareRenderer is driven by the
 * bench harness from Main's existing software-GL detection.
 *
 * COMPLEMENT, NOT DUPLICATE: Renderer.java already runs its own 3-slot
 * query ring for terrain/water/post (gpuQueries, its private section
 * timers). This class does NOT overlap it at runtime - only ONE
 * GL_TIME_ELAPSED query may be active at a time (a nested begin is INVALID
 * OPERATION), so this ring is armed for the 8 NAMED PASSES and the callers
 * that begin()/end() them own their spans exclusively. begin() also
 * self-heals a forgotten end() (see begin) so a stray pair can never poison
 * the context with GL errors.
 *
 * Headless-safe: until ensureInit succeeds on a live GL context, EVERY
 * method is a no-op making ZERO GL calls - the HeadlessTest battery can
 * touch this class all it wants. Pass names resolve by linear scan over a
 * String[] (8 passes - a HashMap would be slower to first-use and another
 * class to load; law: pass count <= 8).
 *
 * Thread law: render-thread only, no locking - GL contexts are per-thread
 * and the one scratch IntBuffer is shared by design.
 */
public final class GlTimerRing {

   /** The canonical render passes (PERFORMANCE doc §7). Order is the ring's
    *  identity: ensureInit stores indices once and begin/collect look them
    *  up by name. 8 passes x 4 slots = 32 query objects, created once. */
   public static final String[] PASSES = {
      "shadow", "terrain", "kit", "machine", "water", "post", "ui", "gi_upload",
   };

   private static final int SLOTS = 4;

   private static volatile boolean enabled;
   private static String[] names = new String[0];
   private static int[] queries;         // [passIdx * SLOTS + slot] -> query id
   private static boolean[] issued;      // same indexing: slot has seen a begin
   private static long frameIndex;       // advanced by nextFrame(), render thread
   private static long notReady;         // GL_QUERY_RESULT_AVAILABLE said "no"
   private static volatile boolean softwareRenderer;
   private static int activePass = -1;   // -1 = no open query pair

   /** Reusable poll scratch (Renderer.java uses the same one-int pattern for
    *  its vram query; direct buffer because LWJGL requires off-heap). */
   private static final IntBuffer POLL =
      ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();

   private GlTimerRing() {
   }

   // ------------------------------------------------------------------
   // lifecycle
   // ------------------------------------------------------------------

   /** Creates the query objects ONCE for the given pass names. Second call
    *  is a no-op (first init wins). No GL context -> silently stays disabled
    *  (headless guard) and every other method no-ops with zero GL calls.
    *  Call from the render thread after renderer init. */
   public static void ensureInit(String[] passNames) {
      if (enabled || passNames == null || passNames.length == 0) {
         return;
      }
      if (!glContextLive()) {
         return; // headless / pre-init: stay disabled, all methods no-op
      }
      try {
         int n = Math.min(passNames.length, 8);
         String[] copy = new String[n];
         System.arraycopy(passNames, 0, copy, 0, n);
         int[] ids = new int[n * SLOTS];
         GL45C.glCreateQueries(GL45C.GL_TIME_ELAPSED, ids);
         names = copy;
         queries = ids;
         issued = new boolean[n * SLOTS];
         frameIndex = 0;
         activePass = -1;
         enabled = true;
      } catch (Throwable t) {
         // driver refusal / context loss mid-init: instrumentation stays off
         enabled = false;
      }
   }

   /** Advance the ring to the next frame. Call ONCE per frame on the render
    *  thread, before the first begin() of that frame - the 3-frame-old law
    *  is computed from this counter. No-op when disabled. */
   public static void nextFrame() {
      if (enabled) {
         frameIndex++;
      }
   }

   // ------------------------------------------------------------------
   // issue side
   // ------------------------------------------------------------------

   /** Begins this frame's GL_TIME_ELAPSED query for the pass, in ring slot
    *  (frameIndex % 4). Self-healing: if the caller forgot end() for a
    *  previous pass, the dangling pair is closed first - only ONE
    *  GL_TIME_ELAPSED may be active at a time and leaving one open would
    *  turn every later begin into INVALID OPERATION. */
   public static void begin(String pass) {
      if (!enabled) {
         return;
      }
      int p = indexOf(pass);
      if (p < 0) {
         return;
      }
      if (activePass >= 0) {
         endPair(); // close the forgotten pair; its slot value is garbage
      }
      int idx = p * SLOTS + (int)(frameIndex & (SLOTS - 1));
      GL45C.glBeginQuery(GL45C.GL_TIME_ELAPSED, queries[idx]);
      issued[idx] = true;
      activePass = p;
   }

   /** Ends the currently open query pair. A stray end (wrong pass or none
    *  open) is ignored - never an exception, never a GL error. */
   public static void end(String pass) {
      if (!enabled) {
         return;
      }
      int p = indexOf(pass);
      if (p < 0 || activePass != p) {
         return;
      }
      endPair();
   }

   private static void endPair() {
      GL45C.glEndQuery(GL45C.GL_TIME_ELAPSED);
      activePass = -1;
   }

   // ------------------------------------------------------------------
   // read side (never blocks)
   // ------------------------------------------------------------------

   /** Returns the elapsed nanoseconds of the query issued for this pass 3
    *  frames ago, or -1 when: not enabled, unknown pass, warm-up (fewer than
    *  3 frames issued), no query ever issued in that slot, the software-
    *  renderer flag is set (values meaningless - no poll at all), or the
    *  result is not ready yet (a notReady miss is counted for that last
    *  case only). Idempotent within a frame: polling the same slot twice
    *  just reads the same result again. */
   public static long collect(String pass) {
      if (!enabled) {
         return -1L;
      }
      int p = indexOf(pass);
      if (p < 0) {
         return -1L;
      }
      if (softwareRenderer) {
         return -1L; // llvmpipe/softpipe/SVGA3D: skip polling entirely
      }
      if (frameIndex < SLOTS - 1) {
         return -1L; // ring warm-up: the 3-frame-old slot has no query yet
      }
      int idx = p * SLOTS + (int)((frameIndex - (SLOTS - 1)) & (SLOTS - 1));
      if (!issued[idx]) {
         return -1L;
      }
      try {
         POLL.clear();
         // step 1: availability FIRST - never block on the result
         GL45C.glGetQueryObjectiv(queries[idx], GL45C.GL_QUERY_RESULT_AVAILABLE, POLL);
         if (POLL.get(0) == 0) {
            notReady++;
            return -1L;
         }
         // step 2: safe read (availability confirmed), ns for TIME_ELAPSED
         POLL.clear();
         GL45C.glGetQueryObjectiv(queries[idx], GL45C.GL_QUERY_RESULT, POLL);
         return POLL.get(0);
      } catch (Throwable t) {
         return -1L;
      }
   }

   /** Total count of polls that came back not-ready (ring health). */
   public static long notReadyCount() {
      return notReady;
   }

   // ------------------------------------------------------------------
   // flags + teardown
   // ------------------------------------------------------------------

   /** Software-renderer gate: true makes collect() skip all GL polling
    *  (GPU timer values are meaningless under llvmpipe/softpipe/SVGA3D). */
   public static void setSoftwareRenderer(boolean sw) {
      softwareRenderer = sw;
   }

   public static boolean softwareRenderer() {
      return softwareRenderer;
   }

   /** True when the GL_RENDERER string names a software rasteriser (the
    *  PERF doc's exact list) - callers use this to drive the setter. */
   public static boolean looksSoftware(String glRenderer) {
      if (glRenderer == null) {
         return false;
      }
      String r = glRenderer.toLowerCase(java.util.Locale.ROOT);
      return r.contains("llvmpipe") || r.contains("softpipe") || r.contains("svga3d");
   }

   /** Deletes the query objects and disarms the ring. Safe to call twice /
    *  without a context (the delete is guarded). State resets so a later
    *  ensureInit re-arms fresh. */
   public static void destroy() {
      if (!enabled) {
         return;
      }
      try {
         if (activePass >= 0) {
            endPair(); // do not delete a live query
         }
         GL45C.glDeleteQueries(queries);
      } catch (Throwable t) {
         // context already torn down: the ids died with it
      }
      enabled = false;
      names = new String[0];
      queries = null;
      issued = null;
      frameIndex = 0;
      notReady = 0;
      activePass = -1;
   }

   // ------------------------------------------------------------------
   // internals
   // ------------------------------------------------------------------

   /** Linear name scan - 8 passes, no HashMap (the doc's law). */
   private static int indexOf(String pass) {
      String[] n = names;
      for (int i = 0; i < n.length; i++) {
         if (n[i].equals(pass)) {
            return i;
         }
      }
      return -1;
   }

   /** Context probe that never throws regardless of LWJGL's capabilities
    *  behaviour on a bare thread (null or exception both read as "no GL"). */
   private static boolean glContextLive() {
      try {
         return GL.getCapabilities() != null;
      } catch (Throwable t) {
         return false;
      }
   }
}
