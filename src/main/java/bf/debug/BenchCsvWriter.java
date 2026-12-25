package bf.debug;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * R32 instrumentation (PERFORMANCE doc §7) - the per-frame CSV BENCH LOGGER.
 *
 * ONE ROW PER FRAME, 13 columns in this EXACT order (the doc's contract -
 * scripts index by position, never by name):
 *
 *   frame_idx, frame_cpu_ms, frame_gpu_ms, gc_pause_ms, alloc_mb_per_s,
 *   gi_upload_bytes, gi_upload_cpu_ms, relight_q_depth, relight_dropped,
 *   drain_chunks_ms, save_capture_ms, wal_ms, gl_query_not_ready_count
 *
 * A header COMMENT block records the run's identity first (gl_vendor,
 * gl_renderer, gl_version, session_type, jvm_args) followed by the column
 * header row.
 *
 * Laws:
 *   1. CALLER-THREAD WRITES, NO LOCKS. Only the render thread calls row();
 *      open()/close() happen on the same thread (bench phase transitions).
 *      There is no synchronization anywhere in this class - by design, and
 *      the first cross-thread row() would prove a bug, not a data race to
 *      tolerate.
 *   2. NEVER THROW. open(), row() and close() swallow every I/O failure and
 *      count it in failureCount() - a broken csv path must never be able to
 *      stall or kill a measurement run. After an open() failure the writer
 *      is a healthy no-op (rows() stays 0).
 *   3. NO String.format IN THE ROW PATH. Rows are built in ONE reused
 *      StringBuilder with primitive appends (long/int/double - the JDK's
 *      shortest-round-trip double printer), drained through ONE reused
 *      char[] into a java.io.BufferedWriter. The hot path allocates NOTHING
 *      (String.format would parse the format string and box every value,
 *      per frame).
 *   4. FLUSH ON CLOSE, AND ONLY THEN. BufferedWriter batches; close()
 *      flushes + closes. A hard kill mid-run loses the unflushed tail - an
 *      accepted trade (per-frame flush would turn the logger into an
 *      fsync benchmark and skew the very numbers it measures).
 *
 * This is a DIFFERENT dataset from BenchMode's bench_report.csv (that file
 * is one SUMMARY row per scenario run; this file is the per-frame raw feed
 * the optimisation rounds diff). Both coexist; neither replaces the other.
 */
public final class BenchCsvWriter {

   /** Format tag for the header comment (parsed by the bench scripts). */
   public static final String FORMAT = "strata.bench.frames.v1";

   /** The column contract (exact order - law above). */
   public static final String[] COLUMNS = {
      "frame_idx", "frame_cpu_ms", "frame_gpu_ms", "gc_pause_ms", "alloc_mb_per_s",
      "gi_upload_bytes", "gi_upload_cpu_ms", "relight_q_depth", "relight_dropped",
      "drain_chunks_ms", "save_capture_ms", "wal_ms", "gl_query_not_ready_count",
   };

   private static volatile BenchCsvWriter ACTIVE;

   private final StringBuilder sb = new StringBuilder(256);
   private char[] chars = new char[256];
   private BufferedWriter out;
   private boolean open;
   private long rows;
   private long failures;

   private BenchCsvWriter() {
   }

   // ------------------------------------------------------------------
   // open / active / close
   // ------------------------------------------------------------------

   /** Opens (truncates) the csv, writes the header comment + column row and
    *  registers this writer as the ACTIVE one (closing any previous). Never
    *  throws (law 2): on failure the writer is an inert no-op. */
   public static BenchCsvWriter open(Path path, String glVendor, String glRenderer,
         String glVersion, String sessionType, String jvmArgs) {
      BenchCsvWriter w = new BenchCsvWriter();
      w.start(path, glVendor, glRenderer, glVersion, sessionType, jvmArgs);
      BenchCsvWriter prev = ACTIVE;
      ACTIVE = w;
      if (prev != null && prev != w) {
         prev.close(); // single-active law; prev.close() sees ACTIVE != prev
      }
      return w;
   }

   /** Convenience overload: unknown header values ("?"). */
   public static BenchCsvWriter open(Path path) {
      return open(path, "?", "?", "?", "session", "");
   }

   /** The current writer, or null when none is open (or the last one is
    *  closed) - bench wiring reads this so late-started probes find the
    *  live writer without holding a reference of their own. */
   public static BenchCsvWriter active() {
      BenchCsvWriter w = ACTIVE;
      return w != null && w.open ? w : null;
   }

   private void start(Path path, String glVendor, String glRenderer, String glVersion,
         String sessionType, String jvmArgs) {
      try {
         if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
         }
         out = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
         out.write("# " + FORMAT + " -- R32 instrumentation (PERFORMANCE doc 7)" + System.lineSeparator());
         out.write("# gl_vendor=" + safe(glVendor) + System.lineSeparator());
         out.write("# gl_renderer=" + safe(glRenderer) + System.lineSeparator());
         out.write("# gl_version=" + safe(glVersion) + System.lineSeparator());
         out.write("# session_type=" + safe(sessionType) + System.lineSeparator());
         out.write("# jvm_args=" + safe(jvmArgs) + System.lineSeparator());
         sb.setLength(0);
         for (int i = 0; i < COLUMNS.length; i++) {
            if (i > 0) {
               sb.append(',');
            }
            sb.append(COLUMNS[i]);
         }
         sb.append(System.lineSeparator());
         out.write(sb.toString()); // header: cold path, one small String is fine
         open = true;
      } catch (Throwable t) {
         out = null; // inert no-op writer (law 2)
         open = false;
         failures++;
      }
   }

   /** Flushes and closes. Idempotent. Never throws (law 2). Unregisters the
    *  writer from active() when it IS the active one. */
   public void close() {
      BufferedWriter o = out;
      out = null;
      open = false;
      if (o != null) {
         try {
            o.flush(); // flush-on-close (law 4)
         } catch (Throwable t) {
            failures++;
         }
         try {
            o.close();
         } catch (Throwable t) {
            failures++;
         }
      }
      if (ACTIVE == this) {
         ACTIVE = null;
      }
   }

   // ------------------------------------------------------------------
   // the row path (law 3: one reused builder, one reused char[], no format)
   // ------------------------------------------------------------------

   /** Appends one frame row - the 13 columns in contract order. Values are
    *  all primitives; the writer stays allocation-free. Columns whose probe
    *  has not been wired yet are the caller's business (honest zeros from
    *  the wiring side read better than silent omissions). */
   public void row(long frameIdx, double frameCpuMs, double frameGpuMs, double gcPauseMs,
         double allocMbPerS, long giUploadBytes, double giUploadCpuMs, int relightQDepth,
         int relightDropped, double drainChunksMs, double saveCaptureMs, double walMs,
         long glQueryNotReadyCount) {
      if (!open || out == null) {
         return; // writer disabled by an earlier failure (law 2)
      }
      StringBuilder b = sb;
      b.setLength(0);
      b.append(frameIdx).append(',');
      b.append(frameCpuMs).append(',');
      b.append(frameGpuMs).append(',');
      b.append(gcPauseMs).append(',');
      b.append(allocMbPerS).append(',');
      b.append(giUploadBytes).append(',');
      b.append(giUploadCpuMs).append(',');
      b.append(relightQDepth).append(',');
      b.append(relightDropped).append(',');
      b.append(drainChunksMs).append(',');
      b.append(saveCaptureMs).append(',');
      b.append(walMs).append(',');
      b.append(glQueryNotReadyCount).append('\n');
      int len = b.length();
      if (chars.length < len) {
         chars = new char[Math.max(len, chars.length * 2)];
      }
      b.getChars(0, len, chars, 0); // builder -> reused char[], no String
      try {
         out.write(chars, 0, len);
         rows++;
      } catch (IOException e) {
         failures++; // count, do not throw (law 2)
      }
   }

   // ------------------------------------------------------------------
   // counters
   // ------------------------------------------------------------------

   /** Rows successfully handed to the buffered writer. */
   public long rows() {
      return rows;
   }

   /** I/O failures swallowed since open (law 2's ledger). */
   public long failureCount() {
      return failures;
   }

   /** Header values are comment lines, but a newline inside one would forge
    *  a fake header row - flatten any line breaks. */
   private static String safe(String v) {
      if (v == null) {
         return "?";
      }
      String s = v.replace('\n', ' ').replace('\r', ' ');
      return s.isEmpty() ? "?" : s;
   }
}
