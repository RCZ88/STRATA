package bf.debug;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * PART 1 (Stage E lag investigation): wall-clock performance file logger.
 *
 * On start it creates logs/perf_YYYYMMDD_HHMMSS.log plus the mirror
 * logs/latest_perf.log (overwritten each run). The header records OS / CPU
 * cores / JVM heap max / GL vendor+renderer+version / preset / render scale /
 * view distance / mesher threads. Every 2.0 s of WALL CLOCK it writes one
 * heartbeat line (fps, avg/p95/max frame ms, per-phase main-thread ms, GPU
 * pass ms, heap/GC deltas, queue depths) - flushed immediately so a frozen
 * process still leaves evidence up to the last completed heartbeat.
 *
 * The {@link StallWatchdog} writes its [HITCH]/[FREEZE] lines through the same
 * writer (one file holds the whole story). A JVM shutdown hook appends the
 * final summary + the last 60 frames.
 *
 * Headless-safe: never touches OpenGL; init() is called from Main AFTER the GL
 * context is up so the GL strings are real. close() is idempotent.
 */
public final class PerfLogger {

    private static final long HEARTBEAT_MS = 2000;

    /** Log directory (default "logs" under the game cwd); tests redirect to a temp dir. */
    public volatile Path logDir = Paths.get("logs");

    private volatile BufferedWriter writer;
    private volatile Path currentLog;
    private Thread hbThread;
    private Thread hook;
    private volatile boolean closed;
    private final long startNs = System.nanoTime();
    private final List<PerfTrace.Stats> scratch = new ArrayList<>();

    /** Counters for the final summary (guard by the logger thread). */
    private volatile int hitches, freezes;
    private volatile long framesLogged;
    private final double[] phaseTotals = new double[PerfTrace.PHASE_NAMES.length];

    // ------------------------------------------------------------------ start

    /** Creates the log files + starts the heartbeat thread. Idempotent. */
    public synchronized void init(String glVendor, String glRenderer, String glVersion,
                                 String preset, int renderScale, int viewDistance, int mesherThreads) {
        if (hbThread != null) return;
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        Path dir = logDir;
        try {
            Files.createDirectories(dir);
            currentLog = dir.resolve("perf_" + stamp + ".log");
            Path mirror = dir.resolve("latest_perf.log");
            writer = Files.newBufferedWriter(currentLog, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            // the mirror's own writer comes up FIRST so the header lands in BOTH files
            mirrorWriter = Files.newBufferedWriter(mirror, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            w(headerBlock(glVendor, glRenderer, glVersion, preset,
                    renderScale, viewDistance, mesherThreads));
        } catch (IOException e) {
            System.err.println("[perf] log open failed: " + e);
            writer = null;
            return;
        }
        hbThread = new Thread(this::loop, "strata-perflog");
        hbThread.setDaemon(true);
        hbThread.setPriority(Thread.MIN_PRIORITY + 1);
        hbThread.start();
        hook = new Thread(this::finalSummary, "strata-perflog-shutdown");
        Runtime.getRuntime().addShutdownHook(hook);
    }

    private String headerBlock(String glVendor, String glRenderer, String glVersion,
                               String preset, int renderScale, int viewDistance, int mesherThreads) {
        Runtime rt = Runtime.getRuntime();
        return "=== STRATA perf log " + new Date() + " ===\n"
                + "[sys] os=" + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                + " cores=" + Runtime.getRuntime().availableProcessors()
                + " jvmHeapMax=" + (rt.maxMemory() >> 20) + "MB"
                + " java=" + System.getProperty("java.version") + "\n"
                + "[gl] vendor=" + glVendor + " renderer=" + glRenderer + " version=" + glVersion + "\n"
                + "[cfg] preset=" + preset + " renderScale=" + renderScale + "%"
                + " viewDistance=" + viewDistance + " mesherThreads=" + mesherThreads + "\n"
                + "[note] heartbeat every " + HEARTBEAT_MS + "ms wall-clock; "
                + "phases: poll/tick/gen/light/meshUp/upload/save/render/swap; "
                + "HITCH>150ms FREEZE>500ms come from StallWatchdog\n";
    }

    // ------------------------------------------------------------------ heartbeat loop

    private void loop() {
        long lastBeat = System.currentTimeMillis();
        while (!closed) {
            try { Thread.sleep(200); } catch (InterruptedException e) { break; }
            long now = System.currentTimeMillis();
            if (now - lastBeat >= HEARTBEAT_MS) {
                lastBeat += HEARTBEAT_MS;
                heartbeat();
            }
        }
    }

    private void heartbeat() {
        if (writer == null) return;
        scratch.clear();
        int n = PerfTrace.I.snapshot(64, scratch);
        if (n == 0) {
            w("[hb] no frames yet (menu/loading)");
            return;
        }
        double[] a = PerfTrace.aggregate(scratch);
        PerfTrace.Stats last = scratch.get(scratch.size() - 1);
        long covered = PerfTrace.I.frames();
        String line = PerfTrace.heartbeatLine(a, n, last, hitches);
        framesLogged += n;
        synchronized (phaseTotals) {
            for (int i = 4; i < 4 + 10 && i < a.length; i++) phaseTotals[i - 4 + 1] += a[i];
        }
        w(line);
        if (last != null && last.gcTimeMs > 40)
            w("[gc] " + last.gcTimeMs + "ms across " + last.gcCount
                    + " collection(s) in the last window - sustained GC pressure");
    }

    // ------------------------------------------------------------------ shared writer (watchdog co-writes)

    private volatile BufferedWriter mirrorWriter;

    /** Writes one line to both log files, flushing immediately. Watchdog uses this. */
    public void line(String s) { w(s); }

    private void w(String s) {
        BufferedWriter bw = writer, mw = mirrorWriter;
        if (bw != null) try { bw.write(s.endsWith("\n") ? s : s + "\n"); bw.flush(); }
        catch (IOException ignored) { }
        if (mw != null) try { mw.write(s.endsWith("\n") ? s : s + "\n"); mw.flush(); }
        catch (IOException ignored) { }
    }

    /** Full dump to logs/perf_dump_<stamp>.log (F9 / /perf dump). */
    public synchronized String dump() {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        Path p = Paths.get("logs").resolve("perf_dump_" + stamp + ".log");
        try {
            Files.createDirectories(p.getParent());
            StringBuilder sb = new StringBuilder();
            sb.append("=== perf dump ").append(new Date()).append(" ===\n");
            sb.append("[phase] now=").append(PerfTrace.PHASE_NAMES[PerfTrace.I.phase])
                    .append(" phaseStartAgoMs=").append((System.nanoTime() - PerfTrace.I.phaseStartNs) / 1e6)
                    .append(" frameNo=").append(PerfTrace.I.frames())
                    .append(" lastFrameAgoMs=").append((System.nanoTime() - PerfTrace.I.lastFrameHeartbeatNs) / 1e6)
                    .append("\n");
            sb.append("[main] ").append(mainThreadStack(Thread.currentThread(), 24));
            scratch.clear();
            int n = PerfTrace.I.snapshot(PerfTrace.RING, scratch);
            sb.append("[ring] last ").append(n).append(" frames (newest last)\n");
            for (PerfTrace.Stats s : scratch) {
                sb.append(String.format(java.util.Locale.ROOT,
                        "  f=%8.2f poll=%5.2f tick=%5.2f gen=%5.2f light=%5.2f meshUp=%5.2f up=%5.2f "
                                + "save=%5.2f rend=%6.2f swap=%5.2f gpu=%5.1f heap=%d gc=%d/%dms q=%d/%d hitch=%s%n",
                        s.frameMs, s.pollMs, s.tickMs, s.chunkGenMs, s.lightMs, s.meshSnapMs, s.uploadMs,
                        s.saveMs, s.renderMs, s.swapMs, s.gpuTotalMs, s.heapUsedMb, s.gcCount, s.gcTimeMs,
                        s.mesherQ, s.uploadQ, s.hitch));
            }
            Files.writeString(p, sb.toString());
            return "perf dump -> " + p;
        } catch (IOException e) {
            return "perf dump failed: " + e;
        }
    }

    // ------------------------------------------------------------------ final summary (shutdown hook)

    /** Crash-safe: the JVM calls this on exit AND we call it on normal close(). */
    private void finalSummary() {
        if (closed) return;
        closed = true;
        try {
            Thread.sleep(50);   // let the last frames land
        } catch (InterruptedException ignored) { }
        if (writer == null) return;
        double secs = (System.nanoTime() - startNs) / 1e9;
        StringBuilder sb = new StringBuilder();
        sb.append("=== final summary ").append(new Date()).append(" ===\n");
        sb.append(String.format(java.util.Locale.ROOT,
                "[sum] uptime=%.1fs frames=%d avgFps=%.1f hitches=%d freezes=%d%n",
                secs, Math.max(framesLogged, PerfTrace.I.frames()),
                secs > 0 ? PerfTrace.I.frames() / secs : 0, hitches, freezes));
        synchronized (phaseTotals) {
            StringBuilder ph = new StringBuilder();
            for (int i = 1; i < phaseTotals.length; i++) if (phaseTotals[i] > 0)
                ph.append(String.format(java.util.Locale.ROOT, "%s=%.0fms ",
                        PerfTrace.PHASE_NAMES[i], phaseTotals[i]));
            sb.append("[sum] phase totals: ").append(ph).append('\n');
        }
        scratch.clear();
        int n = PerfTrace.I.snapshot(60, scratch);
        sb.append("[tail] last ").append(n).append(" frames:\n");
        for (PerfTrace.Stats s : scratch)
            sb.append(String.format(java.util.Locale.ROOT,
                    "  f=%8.2f gpu=%5.1f heap=%d/%dMB gc=%d/%dms q=%d/%d hitch=%s%n",
                    s.frameMs, s.gpuTotalMs, s.heapUsedMb, s.heapMaxMb, s.gcCount, s.gcTimeMs,
                    s.mesherQ, s.uploadQ, s.hitch));
        sb.append("=== end of log ===\n");
        w(sb.toString());
        closeFiles();
    }

    /** Normal-path close (Main.exit): same summary, no double write. */
    public void close() { finalSummary(); }

    private void closeFiles() {
        try { if (writer != null) writer.close(); } catch (IOException ignored) { }
        try { if (mirrorWriter != null) mirrorWriter.close(); } catch (IOException ignored) { }
        writer = null;
        mirrorWriter = null;
    }

    // ------------------------------------------------------------------ watchdog counters

    public void countHitch() { hitches++; }
    public void countFreeze() { freezes++; }
    public int hitches() { return hitches; }
    public int freezes() { return freezes; }
    public Path currentLog() { return currentLog; }

    // ------------------------------------------------------------------ stack helper (shared with the watchdog)

    /** First limit frames of a thread's stack, one per line. */
    static String stackOf(Thread t, int limit) {
        StringBuilder sb = new StringBuilder();
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(limit, st.length); i++)
            sb.append("\n    at ").append(st[i]);
        return sb.toString();
    }

    static String mainThreadStack(Thread t, int limit) {
        return "thread=" + t.getName() + " state=" + t.getState() + stackOf(t, limit);
    }
}
