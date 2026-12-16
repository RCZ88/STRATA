package bf.gfx;

import java.util.Locale;

/**
 * R14 E1 - FRAME STATISTICS RING (avg FPS / 1% low / p99 frame time).
 *
 * A preallocated float ring (zero allocation on the hot path): every frame
 * pushes its delta; the F3 overlay and the bench harness read percentile
 * summaries. "1% low" = the mean of the worst 1% frame times (the standard
 * reviewer metric), computed by selection over the ring copy-free (the ring
 * is small: 240 entries copied into a scratch array reused per read).
 */
public final class FrameStats {
    public static final int RING = 240;
    private final float[] framesMs = new float[RING];
    private final float[] scratch = new float[RING];
    private int head;      // next write index
    private int count;     // valid entries (<= RING)
    private float simMsLast = -1;

    /** bench hook: clear the ring (start a clean measurement window). */
    public void reset() {
        head = 0;
        count = 0;
    }

    public void push(float frameMs) {
        framesMs[head] = frameMs;
        head = (head + 1) % RING;
        if (count < RING) count++;
    }

    public void setSimMs(float simMs) {
        this.simMsLast = simMs;
    }

    public float simMs() {
        return simMsLast;
    }

    public boolean primed() {
        return count >= 30;
    }

    private void copySorted() {
        System.arraycopy(framesMs, 0, scratch, 0, count);
        java.util.Arrays.sort(scratch, 0, count);
    }

    /** mean frame time over the ring (ms). */
    public float avgMs() {
        if (count == 0) return 0;
        double sum = 0;
        for (int i = 0; i < count; i++) sum += framesMs[i];
        return (float) (sum / count);
    }

    public float avgFps() {
        float ms = avgMs();
        return ms > 0.01F ? 1000.0F / ms : 0;
    }

    /** p99 frame time (ms): 99% of frames are at or below this. */
    public float p99Ms() {
        if (count == 0) return 0;
        copySorted();
        int idx = Math.max(0, (int) Math.ceil(0.99 * count) - 1);
        return scratch[idx];
    }

    /** 1% low FPS: the mean FPS of the worst 1% of frames. */
    public float fps1Low() {
        if (count < 10) return 0;
        copySorted();
        int worst = Math.max(1, count / 100);
        double sum = 0;
        for (int i = 0; i < worst; i++) sum += scratch[i];
        float meanMs = (float) (sum / worst);
        return meanMs > 0.01F ? 1000.0F / meanMs : 0;
    }

    /** worst frame time in the ring (ms). */
    public float worstMs() {
        if (count == 0) return 0;
        copySorted();
        return scratch[count - 1];
    }

    // STRATA 1.0 F3: min/max FPS over the ring. min fps = 1000/worstMs
    // (the deepest dip), max fps = 1000/minMs (the smoothest sample).

    /** best frame time in the ring (ms) - the max-FPS sample. */
    public float minMs() {
        if (count == 0) return 0;
        copySorted();
        return scratch[0];
    }

    /** max FPS over the ring: 1000 / best frame time. */
    public float maxFps() {
        float ms = minMs();
        return ms > 0.01F ? 1000.0F / ms : 0;
    }

    /** min FPS over the ring: 1000 / worst frame time. */
    public float minFps() {
        float ms = worstMs();
        return ms > 0.01F ? 1000.0F / ms : 0;
    }

    public String summaryLine() {
        return String.format(Locale.ROOT,
            "fps %.0f (avg) | 1%% low %.0f | frame %.2fms avg / %.2fms p99 / %.2fms worst | n=%d",
            avgFps(), fps1Low(), avgMs(), p99Ms(), worstMs(), count);
    }
}
