package bf.perf;

import jdk.jfr.Category;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;

/**
 * R32 instrumentation (PERFORMANCE doc §7) - the P0 JFR custom events.
 *
 * The four measurement events the performance doc names, one per subsystem
 * the optimisation rounds are about to touch:
 *
 *   FramePhaseEvent  (phase, durationNs)          - a named CPU frame phase
 *   GiUploadEvent    (chunkCount, bytes, dirtySections) - the giDirty-
 *                     driven light-section upload work
 *   RelightTickEvent (enqueued, deduped, drained, dropped, queueDepth) - the
 *                     relight queue's per-tick bookkeeping (depth + drops are
 *                     the two regressions the doc hunts)
 *   SaveCaptureEvent (chunkCount, bytes, durationNs) - one save capture batch
 *
 * Laws:
 *   1. ZERO ALLOCATION DISCIPLINE. The static helpers below allocate exactly
 *      one object - the JFR event itself - and nothing else. When the event
 *      type is not enabled (no recording, or the event not in the recording
 *      settings), HotSpot ELIDES even that allocation: jdk.jfr.Event has
 *      dedicated intrinsics and the disabled-event path is escape-analysed,
 *      so the event object is scalar-replaced and the whole helper compiles
 *      down to a branch on a global flag. The extra isEnabled() guard skips
 *      the field writes too, so a disabled event costs a handful of ns.
 *      Record with: -XX:StartFlightRecording=... or the jfr tool.
 *   2. INSTANT EVENTS WITH EXPLICIT NANOSECONDS. The caller already holds a
 *      System.nanoTime() pair; the helpers take the measured durationNs and
 *      commit once. (For in-place timing the base jdk.jfr.Event pattern also
 *      works - Event implements AutoCloseable, so
 *      try (SaveCaptureEvent e = new SaveCaptureEvent()) { work; }
 *      measures + commits at close - but the helpers below are the intended
 *      hot-path API and stay allocation-flat.)
 *   3. NAMES. Events publish as strata.* so a JFR dump groups them under one
 *      prefix and never collides with the stock jdk.* events.
 *
 * Headless-safe: no static initializer touches GL, files, or threads; the
 * class is pure JDK and every helper is safe to call from any battery check.
 */
public final class PerfEvents {

   private PerfEvents() {
   }

   // ------------------------------------------------------------------
   // the four events
   // ------------------------------------------------------------------

   /** One measured CPU frame phase (e.g. simTick, renderSubmit, drainChunks). */
   @Name("strata.FramePhase")
   @Label("Frame Phase")
   @Category({"Strata", "Perf"})
   public static class FramePhaseEvent extends Event {
      @Label("Phase")
      public String phase;
      @Label("Duration ns")
      public long durationNs;
   }

   /** One global-illumination section upload batch: the chunk's giDirty
    *  light-section data re-uploaded to GL buffers. */
   @Name("strata.GiUpload")
   @Label("GI Upload")
   @Category({"Strata", "Perf"})
   public static class GiUploadEvent extends Event {
      @Label("Chunk Count")
      public int chunkCount;
      @Label("Bytes")
      public long bytes;
      @Label("Dirty Sections")
      public int dirtySections;
   }

   /** One relight pass over the queue: what went in, what coalesced, what
    *  fell out the bottom (drops are the queue-overflow regression signal). */
   @Name("strata.RelightTick")
   @Label("Relight Tick")
   @Category({"Strata", "Perf"})
   public static class RelightTickEvent extends Event {
      @Label("Enqueued")
      public int enqueued;
      @Label("Deduped")
      public int deduped;
      @Label("Drained")
      public int drained;
      @Label("Dropped")
      public int dropped;
      @Label("Queue Depth")
      public int queueDepth;
   }

   /** One save capture batch: chunk images snapshotted for the async writer. */
   @Name("strata.SaveCapture")
   @Label("Save Capture")
   @Category({"Strata", "Perf"})
   public static class SaveCaptureEvent extends Event {
      @Label("Chunk Count")
      public int chunkCount;
      @Label("Bytes")
      public long bytes;
      @Label("Duration ns")
      public long durationNs;
   }

   // ------------------------------------------------------------------
   // the helpers (allocation: the event object only, elided when disabled)
   // ------------------------------------------------------------------

   /** Records a named frame phase. durationNs is already measured by the
    *  caller (a System.nanoTime() pair) - law 2 above. */
   public static void framePhase(String phase, long durationNs) {
      FramePhaseEvent e = new FramePhaseEvent();
      if (!e.isEnabled()) {
         return; // not recording: the allocation was elided (law 1)
      }
      e.phase = phase;
      e.durationNs = durationNs;
      e.commit();
   }

   /** Records one giDirty light-section upload batch (bytes + how many
    *  dirty sections went in). */
   public static void giUpload(int chunkCount, long bytes, int dirtySections) {
      GiUploadEvent e = new GiUploadEvent();
      if (!e.isEnabled()) {
         return;
      }
      e.chunkCount = chunkCount;
      e.bytes = bytes;
      e.dirtySections = dirtySections;
      e.commit();
   }

   /** Records one relight tick. dropped > 0 means the queue shed work - the
    *  regression the RelightTick round is tuned to prevent. */
   public static void relightTick(int enqueued, int deduped, int drained, int dropped, int queueDepth) {
      RelightTickEvent e = new RelightTickEvent();
      if (!e.isEnabled()) {
         return;
      }
      e.enqueued = enqueued;
      e.deduped = deduped;
      e.drained = drained;
      e.dropped = dropped;
      e.queueDepth = queueDepth;
      e.commit();
   }

   /** Records one save capture batch (durationNs measured by the caller). */
   public static void saveCapture(int chunkCount, long bytes, long durationNs) {
      SaveCaptureEvent e = new SaveCaptureEvent();
      if (!e.isEnabled()) {
         return;
      }
      e.chunkCount = chunkCount;
      e.bytes = bytes;
      e.durationNs = durationNs;
      e.commit();
   }
}
