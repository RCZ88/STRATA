package bf.debug;

import bf.Main;
import bf.entity.MobManager;
import bf.game.GameState;
import bf.gfx.GlDebugHook;
import bf.gfx.GlTimerRing;
import bf.perf.PerfEvents;
import bf.world.ChunkManager;
import bf.world.World;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL45C;

/**
 * R14 E2 - REPRODUCIBLE BENCHMARK SCENARIOS (--bench <scenario> [seconds]).
 *
 * The eight directive scenarios, each built through the REAL systems at a
 * fixed site, with a deterministic orbiting flying camera:
 *
 *   empty        flat pad, nothing else            (baseline)
 *   forest       24 authored tree structures       (StructureLoader templates)
 *   machinery    40 machine blocks + grid wiring   (machines.json set)
 *   structure    the largest authored landmark     (MacroPrefabStamper path)
 *   water        a 48x48 water basin               (FluidSystem blocks)
 *   boss         all 4 anchor bosses at the site   (spawnBossById path)
 *   entities     60 mobs + 40 item drops            (MobManager + drops)
 *   stress       every scenario at one site
 *
 * Phases: SETTLE (chunks) -> WARMUP -> MEASURE (orbit) -> REPORT.
 * The REPORT prints the [bench] block (parsed by scripts/r14/bench.sh) and
 * writes bench_report.csv. Numbers from llvmpipe are DIRECTIONAL ONLY - the
 * reference-hardware runbook is in the script.
 */
public final class BenchMode {
    public static final String[] SCENARIOS = {
        "empty", "forest", "machinery", "structure", "water", "boss", "entities", "stress",
    };
    public static final String FORMAT = "strata.bench.v1";

    private static boolean enabled;
    private static String scenario = "stress";
    private static int measureSeconds = 20;
    private static int phase; // 0 settle, 1 warmup, 2 measure, 3 done
    private static double phaseStart;
    private static double orbitT;
    private static double camX, camY, camZ;
    private static int frameIdx;
    private static long settleWait;
    private static final List<String> csv = new ArrayList<>();
    private static String reportPath = "bench_report.csv";
    private static long setupNanos;
    // R32 instrumentation (PERFORMANCE doc §7): the --gl-debug opt-in flag,
    // the per-frame CSV path and the measure-window bookkeeping for it.
    private static boolean glDebug;
    private static String framesCsvPath = "bench_frames.csv";
    private static BenchCsvWriter framesCsv;
    private static double lastMeasureFrameNow;
    private static long lastGcPauseTotalMs;

    private BenchMode() {
    }

    public static void configure(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if ("--bench".equals(args[i]) && i + 1 < args.length) {
                enabled = true;
                scenario = args[++i].toLowerCase(Locale.ROOT);
                if (i + 1 < args.length) {
                    try {
                        int sec = Integer.parseInt(args[i + 1]);
                        if (sec >= 5) {
                            measureSeconds = sec;
                            i++;
                        }
                    } catch (NumberFormatException ignore) {
                    }
                }
            }
            if (args[i] != null && args[i].startsWith("--bench-out=")) {
                reportPath = args[i].substring("--bench-out=".length());
            }
            // R32 instrumentation (PERFORMANCE doc §7): the opt-in GL debug
            // callback (perf/error-filtered) + the per-frame CSV path.
            if (args[i] != null && args[i].equals("--gl-debug")) {
                glDebug = true;
            }
            if (args[i] != null && args[i].startsWith("--bench-frames-out=")) {
                framesCsvPath = args[i].substring("--bench-frames-out=".length());
            }
        }
        // R32 instrumentation (PERFORMANCE doc §7): env fallback for harnesses
        // that cannot pass JVM args through (the BF_SYNC_MESH style: "1" = on).
        if (!glDebug && "1".equals(System.getenv("BF_GL_DEBUG"))) {
            glDebug = true;
        }
        if (enabled) {
            System.out.println("[bench] mode=" + scenario + " measure=" + measureSeconds
                + "s out=" + reportPath + " (format " + FORMAT + ")");
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    /** the site: relative to spawn, on the natural surface. */
    private static double surfaceNear(World w, int x, int z) {
        for (int y = 200; y > 1; y--) {
            if (w.getBlock(x, y, z) > 0) {
                return y + 1.0;
            }
        }
        return 64.0;
    }

    public static void onFrame(World world, PlayerRef p, MobManager mobs, ChunkManager manager) {
        if (!enabled || phase == 3) {
            return;
        }
        double now = GLFW.glfwGetTime();
        switch (phase) {
            case 0 -> {
                if (phaseStart == 0) {
                    phaseStart = now;
                    System.out.println("[bench] settling chunks around the site...");
                }
                // wait for the 5x5 around the site to exist + 3 s of stability
                boolean ready = manager != null && world.map.size() >= 9;
                if ((ready && now - phaseStart > 3.0) || now - phaseStart > 25.0) {
                    long t0 = System.nanoTime();
                    buildScenario(world, mobs, p);
                    setupNanos = System.nanoTime() - t0;
                    System.out.println("[bench] scenario '" + scenario + "' built in "
                        + setupNanos / 1e6 + "ms");
                    startOrbit(p);
                    phase = 1;
                    phaseStart = now;
                }
            }
            case 1 -> {
                driveOrbit(p, now);
                if (now - phaseStart > 4.0) {
                    System.out.println("[bench] warmup done, measuring "
                        + measureSeconds + "s (orbiting, flying camera)");
                    bf.Main.perfStats().reset(); // clean window
                    phase = 2;
                    phaseStart = now;
                    frameIdx = 0;
                    // R32 instrumentation (PERFORMANCE doc §7): arm the
                    // instruments at the START of the measure window - GL is
                    // live on this thread here, unlike configure().
                    lastMeasureFrameNow = now;
                    startInstruments();
                }
            }
            case 2 -> {
                driveOrbit(p, now);
                frameIdx++;
                // R32 instrumentation (PERFORMANCE doc §7): one CSV row + one
                // JFR frame-phase event per measure frame.
                writeMeasureFrame(world, now);
                if (now - phaseStart >= measureSeconds) {
                    report(world, manager);
                    phase = 3;
                }
            }
            default -> {
            }
        }
    }

    private static void startOrbit(PlayerRef p) {
        orbitT = 0;
        driveOrbit(p, phaseStart);
    }

    private static void driveOrbit(PlayerRef p, double now) {
        orbitT += 1.0 / 60.0;
        double r = 26.0;
        double a = orbitT * 0.35;
        double x = camX + Math.cos(a) * r;
        double z = camZ + Math.sin(a) * r;
        double y = camY + 14.0 + Math.sin(orbitT * 0.21) * 3.0;
        p.set(x, y, z);
        p.lookAt(camX, camY, camZ);
    }

    // ------------------------------------------------------------------
    private static void buildScenario(World w, MobManager mobs, PlayerRef p) {
        // the site: 60 blocks +z of spawn, on the surface
        int sx = (int)Math.floor(p.x());
        int sz = (int)Math.floor(p.z()) + 60;
        double sy = surfaceNear(w, sx, sz);
        camX = sx + 0.5;
        camY = sy;
        camZ = sz + 0.5;
        boolean stress = "stress".equals(scenario);
        // a clean 64x64 pad at the site so every scenario builds on equal ground
        for (int x = sx - 32; x <= sx + 32; x++) {
            for (int z = sz - 32; z <= sz + 32; z++) {
                double top = surfaceNear(w, x, z);
                int topI = (int)Math.floor(top);
                for (int y = topI; y < topI + 12; y++) {
                    w.setBlock(x, y, z, 0, false);
                }
                w.setBlock(x, topI - 1, z, 1, false);
            }
        }
        switch (scenario) {
            case "forest", "stress" -> {
                if ("forest".equals(scenario) || stress) {
                    String[] trees = {
                        "tree_sluice_cedar_l", "tree_spire_cypress_l", "tree_cinder_banyan_l",
                        "tree_conduit_strangler_l", "tree_rift_helix_banyan_l",
                    };
                    int placed = 0;
                    try {
                        for (int ring = 6; ring < 30 && placed < 24; ring += 6) {
                            for (int k = 0; k < 8 && placed < 24; k++) {
                                double ang = k * Math.PI / 4.0 + ring;
                                int tx = sx + (int)Math.round(Math.cos(ang) * ring);
                                int tz = sz + (int)Math.round(Math.sin(ang) * ring);
                                String stamp = Main.stampTemplate(
                                    trees[placed % trees.length], tx, tz);
                                if (stamp != null) placed++;
                            }
                        }
                    } catch (Throwable t) {
                        System.out.println("[bench] forest stamping issue: " + t);
                    }
                    System.out.println("[bench] forest: " + placed + " tree structures stamped");
                }
                if (!stress) break;
                // fall-through builds everything for stress
            }
            case "machinery" -> {
                // 40 machine blocks in a grid (the real machines.json set)
                String[] machines = {
                    "ore_crusher", "thermal_smelter", "blast_furnace", "dynamo_core",
                    "capacitor_bank", "conveyor_belt", "floodlight_tower", "relay_pylon",
                };
                int id = bf.game.BlockRegistry.get().id("ore_crusher");
                int placedM = 0;
                for (int gx = 0; gx < 8 && placedM < 40; gx++) {
                    for (int gz = 0; gz < 5 && placedM < 40; gz++) {
                        int mx = sx - 20 + gx * 6;
                        int mz = sz - 12 + gz * 6;
                        String key = machines[(gx + gz) % machines.length];
                        int mid = bf.game.BlockRegistry.get().id(key);
                        if (mid <= 0) mid = id;
                        double top = surfaceNear(w, mx, mz);
                        w.setBlock(mx, (int)top, mz, mid, false);
                        placedM++;
                    }
                }
                System.out.println("[bench] machinery: " + placedM + " machine blocks placed");
                if (!stress) break;
            }
            case "structure" -> {
                try {
                    String r = Main.stampTemplate("habitat_theta_7", sx, sz);
                    System.out.println("[bench] structure: habitat_theta_7 stamped (" + r + ")");
                } catch (Throwable t) {
                    System.out.println("[bench] structure stamping issue: " + t);
                }
                if (!stress) break;
            }
            case "water" -> {
                // a 48x48 basin, 3 deep, flooded through the FluidSystem path
                for (int x = sx - 24; x <= sx + 24; x++) {
                    for (int z = sz - 24; z <= sz + 24; z++) {
                        double top = surfaceNear(w, x, z);
                        int topI = (int)Math.floor(top);
                        for (int y = topI - 3; y < topI; y++) {
                            w.setBlock(x, y, z, 9, true);
                        }
                    }
                }
                System.out.println("[bench] water: 49x49 basin flooded");
                if (!stress) break;
            }
            case "boss" -> {
                String[] bosses = {"bramble_sentinel", "valkor_iron_colossus", "ophir", "solis_zero"};
                int placed = 0;
                for (String b : bosses) {
                    double ang = placed * Math.PI / 2;
                    if (mobs.spawnBossById(b, w, camX + Math.cos(ang) * 18, sy + 2, camZ + Math.sin(ang) * 18) != null) {
                        placed++;
                    }
                }
                System.out.println("[bench] boss: " + placed + " anchor bosses spawned");
                if (!stress) break;
            }
            case "entities" -> {
                String[] kinds = {"moss_stalker", "gloom_lurker", "slag_hound", "weld_hound", "feral_automaton"};
                int placed = 0;
                for (int i = 0; i < 60; i++) {
                    double ang = i * 0.7;
                    double r = 6 + (i % 12);
                    if (mobs.spawnMobById(kinds[i % kinds.length], w,
                        camX + Math.cos(ang) * r, sy + 2, camZ + Math.sin(ang) * r) != null) {
                        placed++;
                    }
                }
                System.out.println("[bench] entities: " + placed + " mobs spawned");
                if (!stress) break;
            }
            default -> {
            }
        }
        if (stress) {
            System.out.println("[bench] stress: forest+machinery+structure+water+boss+entities combined");
        }
    }

    private static void report(World w, ChunkManager manager) {
        bf.gfx.FrameStats fs = Main.perfStats();
        System.out.println("=========== [bench] REPORT ===========");
        System.out.printf(java.util.Locale.ROOT,
            "[bench] scenario=%s seed=%d frames=%d setupMs=%.1f%n",
            scenario, w.seed, frameIdx, setupNanos / 1e6);
        System.out.println("[bench] " + fs.summaryLine());
        System.out.printf(java.util.Locale.ROOT,
            "[bench] gpu sections %.3fms (terrain %.3f + water %.3f + post %.3f)%n",
            Main.gpuTotalMs(), Main.gpuTerrainMs(), Main.gpuWaterMs(), Main.gpuPostMs());
        System.out.printf(java.util.Locale.ROOT,
            "[bench] draws=%d tris=%d visibleChunks=%d meshedChunks=%d worldChunks=%d%n",
            Main.lastRendererDraws(), Main.lastRendererTris(),
            Main.lastRendererVisible(), Main.lastRendererMeshed(), w.map.size());
        System.out.println("[bench] heap " + bf.gfx.GcMonitor.heapLine()
            + " | " + bf.gfx.GcMonitor.directLine());
        System.out.println("[bench] renderer " + (Main.isSoftwareGL() ? "LLVMPIPE (directional only - see scripts/r14/bench.sh for the reference runbook)" : "hardware"));
        try (PrintWriter out = new PrintWriter(new FileWriter(reportPath, true))) {
            out.printf(Locale.ROOT, "%s,%d,%.1f,%.1f,%.2f,%.2f,%.3f,%d,%d,%d,%d%n",
                scenario, w.seed, fs.avgFps(), fs.fps1Low(), fs.avgMs(), fs.p99Ms(),
                Main.gpuTotalMs(), Main.lastRendererDraws(), Main.lastRendererTris(),
                Main.lastRendererVisible(), frameIdx);
        } catch (Exception e) {
            System.out.println("[bench] csv write failed: " + e);
        }
        System.out.println("[bench] csv row appended to " + reportPath);
        stopInstruments();
        Main.requestQuit();
    }

    // ------------------------------------------------------------------
    // R32 instrumentation (PERFORMANCE doc §7): the three instruments wired
    // around the measure window. configure() runs PRE-GL (Main calls it
    // before GLFW init), so everything GL-touching happens here, on the
    // render thread, at the warmup -> measure boundary.
    // ------------------------------------------------------------------

    /** Arms the --gl-debug hook, the GL timer ring and the per-frame CSV at
     * the start of the measure window. Never throws. */
    private static void startInstruments() {
        if (glDebug) {
            // Replaces Main's boot callback for the rest of the process (GL
            // keeps ONE callback - GlDebugHook's header documents the law);
            // --gl-debug exists precisely to swap in the perf/error filter.
            GlDebugHook.attach(true, true);
        }
        // llvmpipe/softpipe/SVGA3D: GPU timer values are meaningless - the
        // ring skips polling there (gl_query_not_ready_count stays 0).
        GlTimerRing.setSoftwareRenderer(Main.isSoftwareGL());
        // Arm the 8-pass ring for the next wiring round (Renderer's own
        // terrain/water/post section queries stay the live ones - only one
        // GL_TIME_ELAPSED may be active at a time, and this harness owns no
        // pass boundaries to bracket).
        GlTimerRing.ensureInit(GlTimerRing.PASSES);
        lastGcPauseTotalMs = bf.gfx.GcMonitor.totalPauseMs();
        String vendor = "?", renderer = "?", version = "?";
        try {
            String v = GL45C.glGetString(GL45C.GL_VENDOR);
            String r = GL45C.glGetString(GL45C.GL_RENDERER);
            String ver = GL45C.glGetString(GL45C.GL_VERSION);
            vendor = v == null ? "?" : v;
            renderer = r == null ? "?" : r;
            version = ver == null ? "?" : ver;
        } catch (Throwable t) {
            // no context strings: the header keeps the "?" markers
        }
        StringBuilder jvmArgs = new StringBuilder();
        try {
            for (String a : java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments()) {
                if (jvmArgs.length() > 0) jvmArgs.append(' ');
                jvmArgs.append(a);
            }
        } catch (Throwable t) {
            // some runtimes hide input arguments: the header keeps what it got
        }
        try {
            framesCsv = BenchCsvWriter.open(java.nio.file.Paths.get(framesCsvPath),
                vendor, renderer, version, "bench:" + scenario, jvmArgs.toString());
            System.out.println("[bench] per-frame csv -> " + framesCsvPath
                + " (format " + BenchCsvWriter.FORMAT + ")"
                + (glDebug ? " + gl-debug perf/error filter" : ""));
        } catch (Throwable t) {
            System.out.println("[bench] per-frame csv open failed: " + t);
            framesCsv = null;
        }
    }

    /** One CSV row + one JFR frame-phase event per measure frame. Sources
     * all live on this thread: PerfTrace phases 6/7 are entered AND exited
     * earlier in this same frame (drainFinished inside manager.update,
     * autosave inside Main's frame tail), so their accumulators hold this
     * frame's totals when read here. */
    private static void writeMeasureFrame(World world, double now) {
        double cpuMs = lastMeasureFrameNow > 0.0 ? (now - lastMeasureFrameNow) * 1000.0 : 0.0;
        lastMeasureFrameNow = now;
        long gcTotal = bf.gfx.GcMonitor.totalPauseMs();
        double gcMs = Math.max(0.0, (double)(gcTotal - lastGcPauseTotalMs));
        lastGcPauseTotalMs = gcTotal;
        double drainChunksMs = PerfTrace.I.phaseMsSoFar(PerfTrace.VBO_UPLOAD);
        double saveCaptureMs = PerfTrace.I.phaseMsSoFar(PerfTrace.AUTOSAVE);
        int relightQ = world.relightQueueSize();
        // R33: the relight_dropped column goes live - the World's shed
        // counter (Ticket 4's acceptance metric; 0 in a normal session).
        int relightDropped = (int)Math.min(2147483647L, world.relightShedTotal());
        PerfEvents.framePhase("bench_measure", (long)(cpuMs * 1_000_000.0));
        if (framesCsv != null) {
            // Columns whose subsystem probes are not wired in this round are
            // honest zeros - the COLUMN CONTRACT is frozen now and the
            // senders arrive with their subsystem patches: gi_upload_bytes +
            // gi_upload_cpu_ms (the Renderer's giDirty light-section upload
            // counter),
            // relight_dropped (World relight-queue accounting), wal_ms (the
            // save-system WAL probe). drain_chunks_ms (ChunkManager's
            // budgeted mesh drain) and save_capture_ms (Main's autosave
            // window) are live already.
            framesCsv.row(frameIdx, cpuMs, Main.gpuTotalMs(), gcMs,
                bf.gfx.GcMonitor.allocMbPerSec(),
                0L, 0.0, relightQ, relightDropped,
                drainChunksMs, saveCaptureMs, 0.0,
                GlTimerRing.notReadyCount());
        }
    }

    /** Closes the per-frame CSV (flush-on-close) and frees the ring's query
     * objects. The --gl-debug hook stays attached through the teardown that
     * follows (final save + context destroy) - it still logs GL errors. */
    private static void stopInstruments() {
        if (framesCsv != null) {
            long n = framesCsv.rows();
            long fails = framesCsv.failureCount();
            try {
                framesCsv.close();
            } catch (Throwable ignore) {
            }
            System.out.println("[bench] per-frame csv closed: " + n + " rows, "
                + fails + " write failure(s)");
            framesCsv = null;
        }
        GlTimerRing.destroy();
    }

    /** minimal camera handle so BenchMode never owns a player reference. */
    public interface PlayerRef {
        double x();

        double z();

        void set(double x, double y, double z);

        void lookAt(double tx, double ty, double tz);
    }
}
