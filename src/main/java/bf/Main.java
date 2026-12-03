package bf;

import bf.entity.EntityManager;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.entity.Valkor;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Crafting;
import bf.game.GameState;
import bf.game.InputController;
import bf.game.ItemRegistry;
import bf.game.Journal;
import bf.game.Quests;
import bf.gfx.BootOverlay;
import bf.gfx.HandRenderer;
import bf.gfx.Hud;
import bf.gfx.MobRenderer;
import bf.gfx.Renderer;
import bf.gfx.Shader;
import bf.phys.Raycast;
import bf.ui.CommandDispatcher;
import bf.ui.Console;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.world.ChunkManager;
import bf.world.World;
import bf.world.save.SaveManager;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLDebugMessageCallback;

import java.nio.ByteBuffer;
import java.util.Map;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45C.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * STRATA - Engine Dev (Phase 3).
 *
 * Main stays ONLY the bootstrap + tick/render orchestrator. Phase 2 additions:
 * data-driven ItemRegistry/Crafting (items.json + recipes.json), 36-slot
 * PlayerInventory, Entity/ItemEntity/EntityManager, InputBuffer + stamina/poise
 * combat, the sensory CombatFx post-FX feed, the HandRenderer viewmodel and
 * the async strata-mesher pool driven through ChunkManager.
 *
 * Persistence: a local SQLite database (saves/strata.db) stores the player
 * state (incl. inventory), and every player/physics-edited chunk. Untouched
 * chunks are never stored - they regenerate from the seed - so saves stay
 * tiny and fast. Phase 1 databases load unchanged.
 */
public final class Main {
    private static long window;
    private static int width = 1280, height = 720;
    private static boolean glReady = false;
    private static Renderer renderer;
    private static ChunkManager manager;
    private static World world;
    private static Hud hud;
    private static Inventory inv;
    private static Menu menu;
    private static Journal journal;
    private static MobManager mobs;
    private static EntityManager entities;
    private static HandRenderer hand;
    private static Quests quests;
    private static Player player;
    private static GameState state;
    /** Stage B: the data-driven Act I-V milestone machine + sector state. */
    private static bf.game.CampaignStateMachine campaign;
    private static bf.game.RegionSectorState sectors;
    private static boolean campaignBusy;
    /** Stage C6: enemy-camp guard system (spawn / clear / reclaim conversion). */
    private static bf.entity.CampSystem camps;
    /** Stage D1: the territory tier system (frontier/secured + blackout grace). */
    private static bf.game.TerritorySystem territory;
    private static InputController input;
    private static CommandDispatcher commands;
    private static SaveManager save;
    /** G1.5: the real OpenAL output backend (null-safe when init fails). */
    private static bf.audio.OpenAlBackend audioOut;
    /** G1.5: footstep cadence state (distance walked since the last step). */
    private static double stepAccum, lastStepX = Double.NaN, lastStepZ;
    /** PART 1: wall-clock perf file logger (logs/perf_*.log + latest_perf.log). */
    private static bf.debug.PerfLogger perfLog;
    /** PART 1: main-thread stall watchdog (HITCH >150ms / FREEZE >500ms). */
    private static bf.debug.StallWatchdog watchdog;

    private static String inputTeleportArg;

    /** PHASE 1.1: the JVM launch arguments for the GPU-preference relaunch
     *  (the full current-process arguments when the JVM exposes them, else
     *  "bf.Main" + the boot args). */
    private static String[] bootArgs = new String[0];

    private static java.util.List<String> launchArguments() {
        try {
            String[] args = ProcessHandle.current().info().arguments().orElse(null);
            if (args != null && args.length > 0)
                return java.util.Arrays.asList(args);
        } catch (Exception ignored) { }
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add("bf.Main");
        out.addAll(java.util.Arrays.asList(bootArgs));
        return out;
    }

    // Phase 5: foundries whose Valkor was defeated this session (packed center keys)
    // + the last slam sequence seen, for the shockwave trigger edge.
    // Phase 9: the sets live on GameState so the HUD boss locator filters
    // defeated arenas by the same data the spawn logic uses.
    private static final java.util.Set<Long> defeatedFoundries = GameState.defeatedFoundries;
    /** Phase 8: Iron Colossus blast-hall victories (session-scoped). */
    private static final java.util.Set<Long> defeatedForges = GameState.defeatedForges;
    private static long valkorSlamSeq = -1;

    // ---- Stage A (Sprint 2B/3A): live turret state (per packed cell) ----
    /** Turret cell -> fire cooldown ticks remaining. */
    private static final Map<Long, Integer> turretFireCd = new java.util.HashMap<>();
    /** Turret cell -> accumulated heat (0..100; overheated turrets pause). */
    private static final Map<Long, Integer> turretHeat = new java.util.HashMap<>();
    /** Turret cell -> currently locked target mob (WeakReference-free: cleared on death). */
    private static final Map<Long, Mob> turretTarget = new java.util.HashMap<>();
    /** Sprint 3A: tether-stake hum throttle (tick counter). */
    private static int tetherHumCd;
    /** Sprint 3A: weakpoint highlight toast throttle. */
    private static int weakpointToastCd;
    /** PHASE 1.2: fracture-warning FX aggregation counters (per-tick + boot). */
    private static int fractureWarnedThisTick, fractureWarnedTotal;
    private static long lastFractureLogNs;

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        // ---- Phase 9: GLOBAL CRASH HANDLER - "the game silently closes" fix.
        // Every uncaught Throwable on every thread is logged to stderr AND
        // crash.log with the full stack trace instead of an instant silent exit
        // (the Guide/Codex quit bug was the visible symptom of this class of hole).
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            String trace = "[crash] thread=" + t.getName() + " " + e + "\n";
            for (StackTraceElement s : e.getStackTrace()) trace += "    at " + s + "\n";
            System.err.print(trace);
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of("crash.log"),
                        java.nio.file.Files.exists(java.nio.file.Path.of("crash.log"))
                                ? java.nio.file.Files.readString(java.nio.file.Path.of("crash.log")) + "\n" + trace
                                : trace);
            } catch (Exception ignored) { }
        });
        try {
            BlockRegistry.load();
            ItemRegistry.load();      // items.json (after blocks, before atlas bake)
            Crafting.load();          // recipes.json
        } catch (Exception e) { throw new RuntimeException("registry", e); }

        long seed = 1337; int rd = 8; boolean selftest = false; int shotAt = -1; int debugView = -1;
        double playtestSeconds = 0;   // G1.3 verify: auto-close after N seconds (perf-log CI runs)
        bootArgs = args;   // PHASE 1.1: kept for the GPU-preference relaunch
        boolean seedArgGiven = false; boolean syncMeshArg = false;
        for (int i = 0; i < args.length; i++) {
            if ("--seed".equals(args[i]) && i + 1 < args.length) { seed = Long.parseLong(args[++i]); seedArgGiven = true; }
            else if ("--rd".equals(args[i]) && i + 1 < args.length) rd = Math.max(2, Math.min(16, Integer.parseInt(args[++i])));
            else if ("--selftest".equals(args[i])) selftest = true;
            else if ("--syncmesh".equals(args[i])) syncMeshArg = true;
            else if ("--shot".equals(args[i]) && i + 1 < args.length) shotAt = Integer.parseInt(args[++i]);
            else if ("--debugview".equals(args[i]) && i + 1 < args.length) debugView = Integer.parseInt(args[++i]);
            else if ("--tp".equals(args[i]) && i + 1 < args.length) inputTeleportArg = args[++i];
            else if ("--seconds".equals(args[i]) && i + 1 < args.length) playtestSeconds = Double.parseDouble(args[++i]);
        }
        if ("1".equals(System.getenv("BF_SYNC_MESH"))) syncMeshArg = true;

        GLFWErrorCallback.createPrint(System.err).set();
        if (!glfwInit()) throw new IllegalStateException("GLFW init failed");
        if ("1".equals(System.getenv("BF_X11"))) {
            try {
                int hint = org.lwjgl.glfw.GLFW.class.getField("GLFW_PLATFORM").getInt(null);
                int x11 = org.lwjgl.glfw.GLFW.class.getField("GLFW_PLATFORM_X11").getInt(null);
                glfwInitHint(hint, x11);
            } catch (ReflectiveOperationException ignored) { }
        }
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 5);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        glfwWindowHint(GLFW_OPENGL_DEBUG_CONTEXT, GLFW_TRUE);
        window = glfwCreateWindow(width, height, "STRATA - Engine Dev (Phase 3)", NULL, NULL);
        if (window == NULL) throw new IllegalStateException("Window failed (need OpenGL 4.5)");

        // PHASE 10: detach the Windows IME from the game window so OS hotkeys
        // (Ctrl+Space IME toggle, Alt+Shift...) never fire while STRATA has
        // focus. No-op on Linux/macOS; self-healing if the DLL is missing.
        bf.util.WinIme.detach(window);

        // GL context must be current BEFORE any GPU object (shader, VAO, texture) is created.
        glfwMakeContextCurrent(window);
        // Sprint 1: vsync is a persisted setting (default ON keeps every boot
        // gate unchanged); /vsync toggles it live at runtime.
        glfwSwapInterval(bf.gfx.Settings.get().bool("vsync") ? 1 : 0);
        GL.createCapabilities();
        glReady = true;
        // ---- PHASE 1.1: full adapter diagnostics on boot (vendor + renderer +
        //      version; also feeds the ShaderCache key + the Graphics tab +
        //      the integrated-GPU banner decision in GpuPrefs).
        String glVendorStr = glGetString(GL_VENDOR), glRendererStr = glGetString(GL_RENDERER), glVersionStr = glGetString(GL_VERSION);
        System.out.println("[GL] vendor=" + glVendorStr + " | renderer=" + glRendererStr + " | version=" + glVersionStr
                + (bf.gfx.GpuPrefs.looksIntegrated(glRendererStr)
                ? "  [!] INTEGRATED ADAPTER DETECTED - Settings > Graphics > Preferred GPU switches it"
                : ""));
        Shader.rendererTag = glRendererStr == null ? "" : glRendererStr;
        Shader.versionTag = glVersionStr == null ? "" : glVersionStr;

        // ---- local-database save: restore the last session when one exists ----
        state = new GameState();
        save = SaveManager.open();
        Map<String, String> meta = save.hasSave() ? save.readMeta() : Map.of();
        if (!seedArgGiven && meta.containsKey("seed")) {
            try { seed = Long.parseLong(meta.get("seed")); System.out.println("[save] restoring saved world (seed " + seed + ")"); }
            catch (NumberFormatException ignored) { }
        }

        world = new World(seed);
        if (meta.containsKey("day_time")) {
            try { world.dayTime = Math.clamp(Double.parseDouble(meta.get("day_time")), 0, 0.999); }
            catch (NumberFormatException ignored) { }
        }
        try { if (System.getenv("BF_TIME") != null) world.dayTime = Math.clamp(Double.parseDouble(System.getenv("BF_TIME")), 0, 0.999); }
        catch (NumberFormatException ignored) { }
        world.savedChunks = save.loadChunks(world.seed);
        if (!world.savedChunks.isEmpty())
            System.out.println("[save] " + world.savedChunks.size() + " edited chunk(s) queued for restore");
        // Phase 3D: v3 database - restore playerPlaced provenance + reconstruction ghosts
        world.savedExtras = save.loadExtras(world.seed);
        if (!world.savedExtras.isEmpty())
            System.out.println("[save] " + world.savedExtras.size() + " chunk(s) carry placement/ghost records");
        // Sprint 1: restore the WorldStateLedger (save schema v6) and rebuild
        // the boss-arena defeat sets - defeated arenas STAY cleared across
        // save/reload (the live boss-respawn bug).
        state.ledger.loadFrom(save, world.seed);
        state.ledger.applyDefeats(GameState.defeatedFoundries, GameState.defeatedForges);
        // PHASE 10: restore the crafting era from the persisted unlocks so the
        // recipe book shows the right machine tier on a returning save.
        Crafting.refreshEra(state.ledger);
        if (!GameState.defeatedFoundries.isEmpty() || !GameState.defeatedForges.isEmpty())
            System.out.println("[ledger] restored " + (GameState.defeatedFoundries.size() + GameState.defeatedForges.size())
                    + " boss-arena defeat(s) for seed " + world.seed);

        // Stage B: the campaign machine boots off the restored ledger and
        // re-evaluates on every live ledger mutation (the pub/sub bus), so
        // milestones fire the instant gameplay satisfies them and never
        // double-fire (completion is itself a ledger key).
        campaign = bf.game.CampaignStateMachine.load();
        sectors = bf.game.RegionSectorState.load();
        int firedNow = campaign.evaluate(state.ledger);
        state.ledger.addListener((k, t, v, s) -> {
            if (campaignBusy) return;              // reentrancy guard
            campaignBusy = true;
            try { campaign.evaluate(state.ledger); } finally { campaignBusy = false; }
        });
        // PHASE 10: the bark system + the 12 relay logs ride the same ledger
        // bus - a milestone (or any trigger key) landing instantly queues its
        // line on the subtitle band, once per seed, never over each other.
        bf.game.Barks.load();
        bf.game.Barks.attach(state.ledger, () -> (float) glfwGetTime());
        bf.game.RelayLogs.load();
        state.ledger.addListener((k, t, v, s) -> bf.game.Barks.evaluate());
        if (!state.ledger.getBool("world.booted")) {
            state.ledger.setBool("world.booted", true);
            bf.game.Barks.onWorldStart();   // "Up, Vanguard. Rig's alive..."
        }
        if (firedNow > 0)
            System.out.println("[campaign] restored world completed " + firedNow + " milestone(s)");
        System.out.println("[campaign] " + campaign.size() + " milestones armed; "
                + sectors.count() + " tactical sectors online");
        // Stage D1 BOOT-ORDER FIX: the game's mobs + entities must exist BEFORE
        // wireStageC/D run - the shipped Stage C order dereferenced null mobs
        // (hostileSpawnGate) at this exact point, a boot NPE both gates missed
        // (HeadlessTest never boots Main; GLBootTest boots its own harness).
        mobs = new MobManager(seed);
        entities = new EntityManager(world, seed);
        wireStageC();
        wireStageD();                  // Stage D1: territory + night debt + tides

        Console console = new Console();
        journal = new Journal(world);
        renderer = new Renderer();
        String glr = glGetString(GL_RENDERER);
        renderer.softwareGL = glr != null && glr.toLowerCase().matches(".*(llvmpipe|softpipe|swiftshader|software).*");
        if (renderer.softwareGL) {
            renderer.rtx.gi = 0;
            renderer.rtx.ssr = false;
            System.out.println("[Perf] Software renderer detected - RT GI/SSR off for playability (CSM+GTAO+TAA run at degraded sizes)");
        }
        // Phase 9: apply the persisted graphics quality preset (LOW/MEDIUM/HIGH/ULTRA
        // + individual RTGI/POM/SSR/shadow toggles from settings.json)
        try { bf.gfx.Settings.get().apply(renderer); }
        catch (Exception e) { System.err.println("[settings] preset apply failed: " + e); }
        int[] fw = new int[1], fh = new int[1];
        glfwGetFramebufferSize(window, fw, fh);
        width = fw[0]; height = fh[0];
        glViewport(0, 0, width, height);

        // ---- GPU resources first, THEN UI objects: Hud captures the atlas texture
        // id at construction; building it before renderer.init() bound texture 0
        // and every hotbar/inventory icon rendered black (invisible on dark slots)
        //
        // PHASE 1.2: the BOOT PROGRESS OVERLAY draws live shader/atlas bake
        // progress (one frame per boot step + event pump) so the window never
        // sits as a stale "still compiling" plate; finish() closes it
        // explicitly - the indicator can never linger into gameplay.
        BootOverlay bootOverlay = null;
        try {
            bootOverlay = new BootOverlay(window, width, height, "STRATA",
                    "GPU: " + (glRendererStr == null ? "UNKNOWN" : glRendererStr));
            bootOverlay.frame();
            // boot watchdog: if a boot step stalls >5 s, LOG it (never block) -
            // the overlay itself advances monotonically and always clears.
            final BootOverlay ob = bootOverlay;
            Thread bootWatchdog = new Thread(() -> {
                int last = -1; long lastAdvance = System.currentTimeMillis();
                while (!ob.isClosed()) {
                    try { Thread.sleep(500); } catch (InterruptedException e) { return; }
                    if (ob.stepsDone() != last) { last = ob.stepsDone(); lastAdvance = System.currentTimeMillis(); continue; }
                    if (System.currentTimeMillis() - lastAdvance > 5000) {
                        System.err.println("[boot] step '" + ob.current() + "' has taken >5s (driver compile?) - continuing");
                        lastAdvance = System.currentTimeMillis();
                    }
                }
            }, "boot-watchdog");
            bootWatchdog.setDaemon(true);
            bootWatchdog.start();
        } catch (Throwable t) {
            System.err.println("[boot] progress overlay unavailable (continuing headless-style): " + t);
        }
        renderer.init(bootOverlay);
        if (bootOverlay != null) bootOverlay.finish();
        System.out.println("[shaders] " + bf.gfx.ShaderCache.telemetry());
        // Phase 4: boxmodels + machine defs + electrical grid bootstrap
        try {
            renderer.designBridge.loadAll();
            world.electrical.loadDefs();
        } catch (Exception ex) {
            System.err.println("[grid] Phase 4 data load failed (machines unavailable): " + ex);
        }
        System.out.println("[grid] machines.json: " + world.electrical.machineDefs().size() + " defs, "
                + renderer.designBridge.models().size() + " boxmodels loaded");
        // Phase 6: bind the parsed valkor.json clips (keyframe animator);
        // unbound models fall back to a static pose, never a crash
        Valkor.bindModel(renderer.designBridge.model("valkor"));
        // Phase 7: bind the Wave-2 boxmodel mobs (same pattern)
        bf.entity.GloomStalker.bindModel(renderer.designBridge.model("gloom_stalker"));
        bf.entity.IronColossus.bindModel(renderer.designBridge.model("iron_colossus"));
        // Phase 8: bind the Wave-3 boxmodel mobs
        bf.entity.FeralAutomaton.bindModel(renderer.designBridge.model("feral_automaton"));
        bf.entity.Critter45a1.bindModel(renderer.designBridge.model("untitled_45a1"));
        // Sprint 2A: bind the four v5 rigged mobs (clips keyed per MODEL)
        bf.entity.MossStalker.bindModel(renderer.designBridge.model("moss_stalker"));
        bf.entity.GloomLurker.bindModel(renderer.designBridge.model("gloom_lurker"));
        bf.entity.SlagHound.bindModel(renderer.designBridge.model("slag_hound"));
        bf.entity.KilnWarden.bindModel(renderer.designBridge.model("kiln_warden"));
        // PART 1: the Act II-IV apex rigs (Design Bridge batch 2026-11-29)
        bf.entity.ValkorIronColossus.bindModel(renderer.designBridge.model("valkor_iron_colossus"));
        bf.entity.OphirAbyssalLeviathan.bindModel(renderer.designBridge.model("ophir_abyssal_leviathan"));
        bf.entity.SolisZeroBrokenRelay.bindModel(renderer.designBridge.model("solis_zero_broken_relay"));
        System.out.println("[part1] apex rigs bound: valkor_iron_colossus=" + bf.entity.BoxmodelMob.bindOk("valkor_iron_colossus")
                + " ophir=" + bf.entity.BoxmodelMob.bindOk("ophir_abyssal_leviathan")
                + " solis_zero=" + bf.entity.BoxmodelMob.bindOk("solis_zero_broken_relay"));
        System.out.println("[stage-a] v5 mobs bound: "
                + (bf.entity.BoxmodelMob.bindOk("kiln_warden") ? "4/4 " : "0 ")
                + " field_tether_stake.light_origin="
                + (renderer.designBridge.model("field_tether_stake") != null
                    && renderer.designBridge.model("field_tether_stake").sockets.containsKey("light_origin"))
                + " catenary_pylon.sockets="
                + (renderer.designBridge.model("catenary_power_pylon") != null
                    ? renderer.designBridge.model("catenary_power_pylon").sockets.size() : 0));
        // Phase 7: AgX filmic is the default tonemapper (0=Neutral, 1=ACES stay)
        renderer.toneMode = 2;
        if (debugView >= 0) { renderer.debugChannel = debugView % 8; System.out.println("[debug] view channel " + renderer.debugChannel); }
        hud = new Hud(renderer);
        hud.init();
        // ---- PART 1: diagnostics live from boot (before the loop) so shader
        // compilation and first-chunk streaming hitches are captured too. ----
        perfLog = new bf.debug.PerfLogger();
        perfLog.init(renderer.glVendor, renderer.gpuName, renderer.glVersion,
                bf.gfx.Settings.get().presetName, renderer.effectiveScale(), rd,
                Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1)));
        watchdog = new bf.debug.StallWatchdog(perfLog, bf.debug.PerfTrace.I);
        watchdog.setQueueDepths(new bf.debug.StallWatchdog.QueueDepths() {
            @Override public int mesher() { return manager.pendingMeshJobs(); }
            @Override public int upload() { return manager.pendingUploads(); }
            @Override public int dirty() { return manager.dirtyMeshCount(); }
        });
        watchdog.start();
        hud.watchdog = watchdog;
        InputController.perfDump = perfLog;
        // ---- PART 2: autosave compression + SQLite batch writes move to a
        // dedicated background thread; the main thread only snapshots. ----
        save.enableAsyncWriter();
        inv = new Inventory(hud);
        manager = new ChunkManager(world, renderer, rd, save, syncMeshArg);
        hand = new HandRenderer(renderer);
        MobRenderer mobRenderer = new MobRenderer();
        // Phase 5: Valkor renders as a posed boxmodel through the chunk shader
        // (Renderer.renderBoxmodelEntity) - the mob cube pass skips Kind.VALKOR
        mobRenderer.setBossPath(renderer, world);
        // mobs + entities were constructed BEFORE wireStageC/D (boot-order fix)

        // ---- Sprint 3A: reactive AudioBus event registration (Stage A SFX) ----
        state.audio.register("creak", "creak_1", "creak_2", "creak_3");
        state.audio.register("collapse", "collapse_rumble");
        state.audio.register("breaker_trip", "breaker_thunk");
        state.audio.register("breaker_reset", "breaker_clack");
        state.audio.register("tether_hum", "tether_hum_loop");
        state.audio.register("turret_lock", "turret_lock_click");
        state.audio.register("turret_fire", "turret_fire_shot");
        state.audio.register("magboot_step", "magboot_step_clank");

        // ---- G1.5: the core gameplay sound set (synthesized PCM recipes) ----
        // footsteps per material (the tick driver in the game loop picks the
        // kind from the block underfoot)
        state.audio.register("footstep_stone", "footstep_stone");
        state.audio.register("footstep_dirt", "footstep_dirt");
        state.audio.register("footstep_metal", "footstep_metal");
        state.audio.register("footstep_grate", "footstep_grate");
        state.audio.register("footstep_water", "footstep_water");
        state.audio.register("footstep_moss", "footstep_moss");
        state.audio.register("footstep_sand", "footstep_sand");
        state.audio.register("place", "block_place");
        state.audio.register("break", "block_break");
        state.audio.register("ui", "ui_click");
        state.audio.register("ui_back", "ui_back");
        state.audio.register("ui_error", "ui_error");
        state.audio.register("hotbar", "hotbar_switch");
        state.audio.register("swing", "weapon_swing");
        state.audio.register("swing_heavy", "weapon_swing_heavy");
        state.audio.register("hit", "hit_impact");
        state.audio.register("parry", "parry_clang");
        state.audio.register("slam", "heavy_slam");
        // ---- GROUP 6: the tiered crit / gear-forge SFX set ----
        state.audio.register("crit", "crit_ping");
        state.audio.register("overcrit", "overcrit_arc");
        state.audio.register("enhance", "enhance_chime");
        state.audio.register("reforge", "reforge_relay");
        state.audio.register("lathe_lock", "lathe_lock_buzz");
        state.audio.register("quest", "quest_step");
        state.audio.register("splash", "water_splash");
        state.audio.register("land", "jump_land");
        state.audio.register("inventory", "inventory_click");
        // G1.5: the REAL OpenAL output layer. Every clip is synthesized PCM
        // (bf.audio.Synth); failures degrade to one log line + the silent
        // backend so the game always boots.
        audioOut = new bf.audio.OpenAlBackend();
        if (audioOut.init()) state.audio.setBackend(audioOut);
        // pre-bake the hot clips so the FIRST footstep/place/hit never hitches
        for (String hot : new String[]{"footstep_stone", "footstep_dirt", "block_place", "block_break",
                "ui_click", "hotbar_switch", "weapon_swing", "hit_impact", "quest_step"})
            try { bf.audio.Synth.render(hot); } catch (Exception ignored) { }

        // ---- Sprint 3A: grid breaker HUD/Oscilloscope + solenoid THUNK/clack ----
        world.electrical.setGridListener(new bf.world.ElectricalSystem.GridListener() {
            @Override public void onBreakerTripped(float supply, float demand) {
                state.toast("GRID BREAKER TRIPPED - NON-ESSENTIAL LOAD SHED (" + String.format("%.0f", demand) + "W) - /breaker reset");
                state.audio.play(world, "breaker_trip", player.x, player.y + 1.2, player.z, 1.6f);
            }
            @Override public void onBreakerReset() {
                state.audio.play(world, "breaker_reset", player.x, player.y + 1.2, player.z, 1.2f);
            }
        });
        quests = new Quests(new Quests.Hooks() {
            public void grantXp(int amount) { player.grantXp(amount); }
            public void toast(String message) {
                state.toast(message);
                // G1.5: quest step chime (Quests.Hooks.toast fires on step completion)
                state.audio.play(world, "quest", player.x, player.y + 1.5, player.z, 1.0f);
            }
            public String biomeName() {
                int bx = (int) Math.floor(player.x), bz = (int) Math.floor(player.z);
                return bf.world.WorldGen.name(world.gen.biomeAt(bx, bz));
            }
            public double playerY() { return player.y; }
        });
        // Phase 5: Valkor's death - loot drops + victory banner + foundry cleared
        mobs.valkorDeathHook = v -> {
            v.dropLoot(entities);
            if (v.foundryKey != -1) defeatedFoundries.add(v.foundryKey);
            state.bossRisen = false;
            state.victoryUntil = glfwGetTime() + 6.0;
            quests.bossSlain++;
            // PHASE 10: the story ledger key fires the campaign milestone chain
            // (M6) AND Kaelen/UNIT-07's defeat barks over the radio
            state.ledger.setBool("boss.defeated.valkor", true);
            state.toast("THE COLD FORGE GUTTERS OUT  +" + v.xpReward + " XP");
        };
        // Phase 8: Iron Colossus death - blast-hall cleared + loot + banner
        mobs.colossusDeathHook = ic -> {
            ic.lootDropped = true;
            entities.spawnDrop(ic.x + 0.5, ic.y + 0.5, ic.z + 0.5,
                    ItemRegistry.get().resolve("strata_core"), 3);
            entities.spawnDropLore(ic.x + 0.5, ic.y + 1.5, ic.z + 0.5,
                    ItemRegistry.get().resolve("archive_tablet"), 1,
                    "COLD FORGE BLAST HALL: 'THE OVENS KEPT BURNING LONG AFTER THE KEEPERS LEFT. SOMETHING STILL STOKES THEM.'");
            if (ic.forgeKey != -1) defeatedForges.add(ic.forgeKey);
            state.bossRisen = false;
            state.victoryUntil = glfwGetTime() + 6.0;
            quests.bossSlain++;
            state.ledger.setBool("boss.defeated.valkor", true);   // PHASE 10: the forge keeper's line
            state.toast("THE IRON COLOSSUS FALLS  +" + ic.xpReward + " XP");
        };

        // PART 1: the generic apex-boss death hook - loot + arena cleared +
        // the victory banner for the Act II-IV bosses (Valkor Iron Colossus /
        // Ophir / Solis Zero)
        // PHASE 10: the elemental FX hook - particles tinted by world material
        bf.game.Combat.fx = (w, x, y, z, e) -> renderer.particles.burst(w,
                (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z),
                switch (e) {
                    case KINETIC -> Blocks.STONE;
                    case ARC -> Blocks.ARC_CONDUIT_CORE;
                    case THERMAL -> Blocks.FORGE_HEARTH_GRATE;
                    case LUMEN -> Blocks.BULKHEAD_CAGE_LAMP;
                }, 10);
        mobs.bossDeathHook = boss -> {
            entities.spawnDrop(boss.x + 0.5, boss.y + 0.5, boss.z + 0.5,
                    ItemRegistry.get().resolve("strata_core"), 4);
            entities.spawnDropLore(boss.x + 0.5, boss.y + 1.5, boss.z + 0.5,
                    ItemRegistry.get().resolve("archive_tablet"), 1,
                    bossLore(boss.kind));
            // PHASE 10: each apex boss drops its canon RELIC - the
            // rule-breaker tied to its story (Combat.md)
            String relicKey = switch (boss.kind) {
                case VALKOR, VALKOR_IRON_COLOSSUS -> "dynamo_core_relic";
                case OPHIR_LEVIATHAN -> "abyssal_lens";
                case SOLIS_ZERO -> "resonance_keystone";
                default -> null;
            };
            if (relicKey != null) {
                entities.spawnDrop(boss.x + 0.5, boss.y + 0.5, boss.z + 0.5,
                        ItemRegistry.get().resolve(relicKey), 1);
                state.toast("THE " + bossToast(boss.kind) + " DROPS ITS RELIC: "
                        + ItemRegistry.get().name(ItemRegistry.get().resolve(relicKey)));
            }
            if (boss.arenaKey != -1) world.defeatedArenas.add(boss.arenaKey);
            state.bossRisen = false;
            state.victoryUntil = glfwGetTime() + 6.0;
            quests.bossSlain++;
            // PHASE 10: per-boss story keys (barks + milestones key off these)
            switch (boss.kind) {
                case VALKOR, VALKOR_IRON_COLOSSUS -> state.ledger.setBool("boss.defeated.valkor", true);
                case OPHIR_LEVIATHAN -> state.ledger.setBool("boss.defeated.ophir", true);
                case SOLIS_ZERO -> state.ledger.setBool("boss.defeated.solis_zero", true);
                default -> { }
            }
            state.toast(bossToast(boss.kind) + "  +" + boss.xpReward + " XP");
        };

        input = new InputController(window, state, world, renderer, manager, hud, inv,
                console, mobs, journal, quests, entities, new InputController.Host() {
                    public void regenerate(long s) { Main.regenerate(s); }
                    public void quit() { glfwSetWindowShouldClose(window, true); }
                });
        menu = new Menu(hud, renderer, new Menu.Host() {
            public int radius() { return manager.radius(); }
            public void setRadius(int r) { manager.setRadius(r); state.toast("Render distance " + r); }
            public void setTime(double t) { world.dayTime = t; }
            public void regenerate(long s) { Main.regenerate(s); }   // was: regenerate(s) -> infinite recursion -> StackOverflowError
            public void quit() { glfwSetWindowShouldClose(window, true); }
            public boolean creativeMode() { return player != null && player.isCreative(); }
            public void setGameMode(boolean creative) {
                Player.Mode m = creative ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL;
                player.setMode(m);
                state.toast(m == Player.Mode.CREATIVE
                        ? "CREATIVE MODE - no hearts, flight (F), instant break"
                        : "SURVIVAL MODE - hearts, timed mining, no flight");
            }
            // ---- PART 3: the tabbed settings panel's extended host surface ----
            public void setVsync(boolean on) {
                glfwSwapInterval(on ? 1 : 0);
                bf.gfx.Settings.get().set("vsync", on);
            }
            public boolean invertY() { return state.invertY; }
            public void setInvertY(boolean v) { state.invertY = v; }
            public boolean stepAssist() { return player.stepAssist; }
            public void setStepAssist(boolean v) { player.stepAssist = v; }
            public int autosaveSec() { return state.autosaveSec; }
            public void setAutosaveSec(int sec) { state.autosaveSec = sec; }
            public bf.audio.AudioBus audioBus() { return state.audio; }
            public void toastMsg(String msg) { state.toast(msg); }
            public void setGpuPref(bf.gfx.GpuPrefs.Pref pref) {
                bf.gfx.GpuPrefs.save(pref);
                String result = bf.gfx.GpuPrefs.applyToRegistry(bf.gfx.GpuPrefs.currentJavaExe(), pref);
                System.out.println("[gpu] " + result);
                state.toast("GPU PREFERENCE SAVED - " + bf.gfx.GpuPrefs.label(pref)
                        + " (RESTART TO APPLY)");
            }
            public boolean gpuRestart() {
                // PHASE 1.1: save the world + relaunch the JVM so the
                // (registry-written) GPU preference applies to the new process.
                state.toast("SAVING + RESTARTING TO APPLY GPU PREFERENCE");
                if (save.available()) { save.awaitWriter(5000); saveSession(); }
                if (bf.gfx.GpuPrefs.restartProcess(launchArguments())) {
                    glfwSetWindowShouldClose(window, true);
                    return true;
                }
                return false;
            }
        }, () -> { if (!input.grabbed) input.grab(true); });
        // the menu + player are constructed after the controller - hand them over
        input.attachMenu(menu);

        input.install(() -> width, () -> height);

        glfwSetFramebufferSizeCallback(window, (win, w, h) -> {
            width = Math.max(1, w); height = Math.max(1, h);
            if (glReady) glViewport(0, 0, width, height);
        });

        if (GL.getCapabilities().OpenGL43) {
            glEnable(GL_DEBUG_OUTPUT);
            // print each unique GL message once: a repeating error would otherwise
            // flood the console and slow the game to a crawl
            final java.util.HashSet<Long> glSeen = new java.util.HashSet<>();
            glDebugMessageCallback(GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                if (sev != GL_DEBUG_SEVERITY_NOTIFICATION && sev != GL_DEBUG_SEVERITY_LOW
                        && glSeen.add(((long) type << 32) | (id & 0xFFFFFFFFL)))
                    System.err.println("[GL] " + GLDebugMessageCallback.getMessage(len, msg));
            }), 0);
        }

        manager.ensureSpawn();

        // ---- G1.3: background chunk GENERATION (nearest-first strata-gen
        // workers). Terrain, structure stamping and the light bake leave the
        // main thread entirely - a teleport fills the load radius in ~1 s
        // instead of the old 3 ms/frame trickle (3+ s for the visible ring,
        // voids for minutes at distance). ensureSpawn above stays synchronous
        // so the boot 3x3 is on screen before the first frame. ----
        manager.enableAsyncGen();

        // ---- Phase 3A: structural integrity wiring ----
        world.structural.setListener(new bf.phys.StructuralSystem.Listener() {
            public void onStrainWarning(int x, int y, int z, float ratio) {
                state.toast("STRUCTURAL STRAIN DETECTED - " + Blocks.name(world.getBlock(x, y, z)).toUpperCase() + " CREAKS");
            }
            public void onBlockCollapsed(int x, int y, int z, int blockId) {
                boolean placed = world.chunkAt(x, z) != null
                        && world.chunkAt(x, z).isPlayerPlaced(x & 15, y, z & 15);
                world.setBlock(x, y, z, 0, true);
                world.ghosts.onBlockDestroyed(x, y, z, blockId, bf.world.BlueprintGhostManager.Cause.COLLAPSE);
                // Sprint 3A: collapse impact rumble - volume scales with
                // log(1 + E_impact) (m*9.81*v^2 approximation via mass + fall)
                float e = 0.5f * Blocks.mass(blockId) * 8f;
                state.audio.play(world, "collapse", x + 0.5, y + 0.5, z + 0.5,
                        (float) Math.min(2.5, 0.4 + Math.log(1 + e)));
                entities.spawnFalling(x, y, z, blockId, placed, (e2, bx, by, bz, fall) -> {
                    // impact damage: crush entities under the landing cell
                    bf.phys.Aabb cell = bf.phys.Aabb.block(bx, by, bz).grow(0.2, 0.6, 0.2);
                    double dmg = Math.min(14, 1.0 + fall * bf.entity.FallingBlockEntity.IMPACT_DMG_PER_BLOCK);
                    if (player.deathTick < 0 && cell.intersects(player.aabb()))
                        player.damage((int) Math.ceil(dmg), "Crushed by falling " + Blocks.name(e2.blockId));
                    for (Mob m : mobs.mobs)
                        if (!m.dead && cell.intersects(m.aabb()))
                            m.hurt(dmg * 0.8, bx + 0.5, bz + 0.5, 6f);
                    // Sprint 3A: landing impact thud (log-scaled kinetic energy)
                    float ke = 0.5f * Blocks.mass(e2.blockId) * (float) (fall * fall) * 9.81f;
                    state.audio.play(world, "collapse", bx + 0.5, by + 0.3, bz + 0.5,
                            (float) Math.min(2.2, 0.3 + Math.log(1 + ke) * 0.45));
                    renderer.particles.burst(world, bx, by, bz, e2.blockId, 10);
                });
            }
            // ---- Sprint 3A: 60-tick Fracture Warning window hooks ----
            // PHASE 1.2 (fracture-freeze fix): the old path fired a full toast
            // + 4 dust bursts + audio PER FAILING CELL - a 200-cell warning
            // window queued 200 toasts and 800 particle bursts into one tick.
            // Now the per-tick FX is aggregated: ONE toast naming the batch,
            // dust for at most 4 cells, one creak - and a throttled log line
            // for the perf log instead of UI spam.
            @Override public void onFractureWarning(int x, int y, int z) {
                fractureWarnedThisTick++;
                fractureWarnedTotal++;
                if (fractureWarnedThisTick == 1) {
                    state.toast("FRACTURE WARNING - " + Blocks.name(world.getBlock(x, y, z)).toUpperCase()
                            + " HOLDS FOR 3 SECONDS");
                    state.audio.play(world, "creak", x + 0.5, y + 0.5, z + 0.5, 0.6f);
                }
                if (fractureWarnedThisTick <= 4)
                    for (int i = 0; i < 4; i++)
                        renderer.particles.dust(world, x + 0.5, y + 0.5, z + 0.5, world.getBlock(x, y, z));
                long nowNs = System.nanoTime();
                if (nowNs - lastFractureLogNs > 2_000_000_000L) {
                    lastFractureLogNs = nowNs;
                    System.out.println("[fracture] warning window active (" + fractureWarnedTotal
                            + " cells since boot; structural backlog=" + world.structural.backlog() + ")");
                }
            }
            @Override public void onFractureCreak(int x, int y, int z, float intensity) {
                state.audio.play(world, "creak", x + 0.5, y + 0.5, z + 0.5, 0.6f + 0.8f * intensity);
                if (intensity > 0.4f)
                    renderer.particles.dust(world, x + 0.5, y + 0.6, z + 0.5, world.getBlock(x, y, z));
            }
            public void toast(String s) { state.toast(s); }
        });
        // PHASE 1.2: the structural solver runs on its own daemon thread - the
        // 44k-cell revalidation BFS no longer eats the main sim tick during
        // fracture cascades (the "3-second freezes" with the warning).
        world.structural.enableAsyncWorker();
        // GROUP 1.1 (playtest lockdown): automatic structural collapse is OFF
        // in the live game. Edits, fluid erosion and machine shakes can no
        // longer queue revalidations around stamped landmarks or player builds:
        // buildings stay intact, no Fracture Warning popups/freezes, no dark
        // stress veins over structures. Explicit QA hook: /stress (and the
        // visor STRUCTURAL lens still reads the pre-baked stress cache).
        world.structural.autoCollapse = false;
        // G1.2: the stress hairline veins/darkening are part of the OPT-IN
        // hazard - live buildings never wear the dark "corruption" veins.
        renderer.stressVeins = false;

        player = new Player(world);
        // G5.1: bind the settings choke point to the LIVE object graph, then
        // restore every persisted gameplay setting (fov, exposure, sensitivity,
        // master volume, invert-Y, step-assist). A loaded SAVE still wins for
        // game mode / radius / time - loadAndApply skips those by design.
        bf.game.GameSettings.bind(new bf.game.GameSettings.Live() {
            @Override public float fov() { return renderer.rtx.fov; }
            @Override public void fov(float v) { renderer.rtx.fov = Math.round(v); }
            @Override public float exposure() { return renderer.rtx.exposure; }
            @Override public void exposure(float v) { renderer.rtx.exposure = v; }
            @Override public float sensitivity() { return renderer.rtx.sensMult; }
            @Override public void sensitivity(float v) { renderer.rtx.sensMult = v; }
            @Override public float masterGain() { return state.audio.masterGain; }
            @Override public void masterGain(float v) { state.audio.masterGain = v; }
            @Override public int radius() { return manager.radius(); }
            @Override public void radius(int v) { manager.setRadius(v); state.toast("Render distance " + v); }
            @Override public boolean creative() { return player != null && player.isCreative(); }
            @Override public void creative(boolean v) {
                Player.Mode m = v ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL;
                player.setMode(m);   // the EXACT mutation the Settings UI + /gamemode use
            }
            @Override public boolean invertY() { return state.invertY; }
            @Override public void invertY(boolean v) { state.invertY = v; }
            @Override public boolean stepAssist() { return player.stepAssist; }
            @Override public void stepAssist(boolean v) { player.stepAssist = v; }
            @Override public int autosaveSec() { return state.autosaveSec; }
            @Override public void autosaveSec(int v) { state.autosaveSec = v; }
            @Override public double timeOfDay() { return world.dayTime; }
            @Override public void timeOfDay(double v) { world.dayTime = v; }
        });
        try { bf.game.GameSettings.loadAndApply(); } catch (Exception e) { System.out.println("[settings] restore skipped: " + e); }
        // G1.5: every armed swing (hand, weapon, tool, placement) plays the whoosh
        player.onSwing = () -> state.audio.play(world, "swing", player.x, player.y + 1.4, player.z, 0.9f);
        // player poise break -> full stun sensory feedback (post.frag radial blur)
        player.onPoiseBreak = () -> state.fx.applyStun(1.0f);
        double[] sp = findSpawn(world);
        state.spawnX = sp[0]; state.spawnY = sp[1]; state.spawnZ = sp[2];
        player.setPosition(sp[0], sp[1], sp[2]);
        if (!meta.isEmpty()) applyPlayerMeta(meta);
        else {
            // fresh sessions: survival starts empty (punch trees, earn tools);
            // creative keeps the classic starter hotbar
            if (player.isCreative()) state.giveCreativeDefaults();
        }
        if (meta.containsKey("inv_0")) {
            java.util.List<bf.game.ItemStack> savedInv = save.readInventory();
            if (savedInv != null) {
                state.inventory.restore(savedInv);
                state.inventory.sanitize();   // Round 4: clamp legacy counts to maxStack
            }
            state.slot = save.readSelectedSlot();
        }
        // headless-test camera control: BF_YAW / BF_PITCH (radians)
        try {
            if (System.getenv("BF_YAW") != null) player.yaw = Float.parseFloat(System.getenv("BF_YAW"));
            if (System.getenv("BF_PITCH") != null) player.pitch = Math.clamp(Float.parseFloat(System.getenv("BF_PITCH")), -1.54f, 1.54f);
        } catch (NumberFormatException ignored) { }
        if (selftest) bf.debug.PhysicsProbe.run(world, sp[0], sp[1], sp[2]);
        input.setPlayer(player);
        input.setTeleportArg(inputTeleportArg);
        commands = new CommandDispatcher(state, world, player, renderer, manager, mobs, console, new CommandDispatcher.Host() {
            public void regenerate(long s) { Main.regenerate(s); }
            public void loadFromSave() { Main.loadFromSave(); }
            public int saveNow() { return saveSession(); }
            public void setVsync(boolean on) { glfwSwapInterval(on ? 1 : 0); }
            public void setGpuPref(bf.gfx.GpuPrefs.Pref pref) {
                bf.gfx.GpuPrefs.save(pref);
                String result = bf.gfx.GpuPrefs.applyToRegistry(
                        bf.gfx.GpuPrefs.currentJavaExe(), pref);
                System.out.println("[gpu] " + result);
                state.toast("GPU PREFERENCE SAVED - " + bf.gfx.GpuPrefs.label(pref)
                        + " (RESTART TO APPLY)");
            }
        });
        console.exec = cmd -> commands.dispatch(cmd);
        input.grab(true);
        System.out.println("STRATA - Engine Dev (Phase 3) | seed=" + seed + " rd=" + rd + " blocks=" + BlockRegistry.get().count()
                + " items=" + (bf.game.Tools.all().size() + ItemRegistry.get().explicitItems().size())
                + " recipes=" + Crafting.count()
                + " | save db: " + (save.available() ? "ready (" + save.savedChunkCount(seed) + " stored chunks)" : "unavailable"));
        System.out.println("WASD | Space jump | Q dodge (i-frames) | LEFT_SHIFT sprint (SHIFT+W fly-sprint) | C sneak | ALT frees mouse | O step-assist");
        System.out.println("M switch SURVIVAL/CREATIVE | LMB mine/attack | RMB place | MMB pick | E inventory + crafting | ESC menu | T console");
        System.out.println("F2 screenshot | F3 perf overlay + graphs | F4 profiler graphs | F9 perf dump | F10 debug view | Z rewind | H controls");
        System.out.println("R rotate held shape | G cycle shape form | L lantern | /locate /template /preset /perf commands");
        System.out.println("SURVIVAL: hearts + stamina + poise, timed mining (right tool!), block drops, tool durability, E = inventory + field crafting");
        System.out.println("CREATIVE: no hearts, invulnerable, flight (F), instant break, full catalog");
        System.out.println("/save /load /autosave <sec|off> - world persists in the local SQLite database");
        System.out.println("/scale <50|67|77|100> - internal render scale, FSR1 EASU + RCAS upscale to the window");
        System.out.println("/fx <damage|stun|blind|gloom> <0..1> - sensory post-FX QA  |  /darkout on|off - accessibility blind mode");
        System.out.println("falling sand & toppled trees; husks at night, cinders near lava, stalkers in the dark; the HUSK KING awaits quest 6");
        System.out.println("CRITS: jump on a mob while falling or strike mid-sprint 1.75x; staggered mobs take 1.5x RIPOSTE damage");

        final double STEP = 1.0 / 20.0;
        /** PART 2: at most 3 simulation ticks per frame (60 fps x 3 = 180 tps
         *  of catch-up headroom; a 50 ms 20 Hz simulation never chains). */
        final int MAX_TICKS_PER_FRAME = 3;
        long lastPollNs = System.nanoTime();
        double last = glfwGetTime(), acc = 0, fpsT = 0;
        int frames = 0, fps = 0, totalFrames = 0;
        // Phase 9 telemetry: frame times (rolling avg + 1% low), TPS + tick ms
        double frameTimeAcc = 0; int frameTimeN = 0;
        double tickT = 0; int ticks = 0; long t0 = System.nanoTime();

        double playtestEnd = playtestSeconds > 0 ? glfwGetTime() + playtestSeconds : -1;
        while (!glfwWindowShouldClose(window)) {
            if (playtestEnd > 0 && glfwGetTime() > playtestEnd) glfwSetWindowShouldClose(window, true);
            // ---- Phase 9 CRASH-SAFE MAIN LOOP: any Throwable inside a frame is
            // logged to stderr + crash.log and the loop CONTINUES (a UI bug can
            // no longer silently close the whole game).
            try {
            bf.debug.PerfTrace.enter(bf.debug.PerfTrace.GLFW_POLL);
            glfwPollEvents();
            bf.debug.PerfTrace.exit(bf.debug.PerfTrace.GLFW_POLL);
            lastPollNs = System.nanoTime();
            totalFrames++;
            if (shotAt > 0 && totalFrames >= shotAt) { input.screenshot(); System.out.println("[shot] saved after " + totalFrames + " frames"); break; }
            double now = glfwGetTime();
            // PART 2: 100 ms dt clamp (was 250) - a hitch can no longer dump a
            // quarter-second of catch-up ticks into the next frame.
            double dt = Math.min(now - last, 0.1);
            last = now;
            frames++; fpsT += dt;
            if (fpsT >= 0.5) {
                fps = (int) (frames / fpsT);
                // Phase 9 telemetry: rolling avg frame time + 1% low + TPS
                double avg = fpsT / frames;
                state.frameTimeMs = avg * 1000.0;
                state.fps = fps;
                frames = 0; fpsT = 0;
            }
            frameTimeAcc += dt; frameTimeN++;
            // ---- LAG FIX (Stage E): AUTO PERFORMANCE GUARD. Watches the real
            // measured frame rate; when the game runs BELOW 22 fps for two
            // consecutive 5-second checks (after a 15 s warm-up so shader
            // compilation + first-chunk streaming settle first), steps the
            // graphics preset one rung down (high -> medium -> low) and applies
            // it live (Settings.applyPreset -> Renderer's per-frame poll). This
            // is the "4 FPS out of the box" fix: hardware that cannot feed the
            // loaded preset degrades to a playable one automatically instead of
            // locking up. Manual /preset or the settings menu still wins - the
            // guard only ever steps DOWN, never up (no oscillation). ----
            perfGuard(now, fps);
            // TPS + tick ms (recomputed every 60 frames)
            if (totalFrames % 60 == 0) {
                double tpsSpan = (System.nanoTime() - t0) / 1e9;
                state.tps = ticks / Math.max(0.001, tpsSpan);
                state.tickMs = ticks > 0 ? (tickT / 1e6) / ticks : 0;
                state.ramUsedMb = (int) ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20);
                state.ramMaxMb = (int) (Runtime.getRuntime().maxMemory() >> 20);
                ticks = 0; tickT = 0; t0 = System.nanoTime();
            }
            state.tickToast(now);
            state.fx.update((float) Math.min(dt, 0.1));   // Phase 2A sensory decay

            boolean active = input.frameUpdate(totalFrames);

            acc += dt;
            // PART 2: catch-up cap. A slow frame used to queue unbounded ticks;
            // the spiral (ticks eat the budget -> slower frames -> more ticks)
            // starved glfwPollEvents until the OS flagged the window dead.
            int ticksThisFrame = 0;
            bf.debug.PerfTrace.enter(bf.debug.PerfTrace.SIM_TICK);
            while (acc >= STEP && ticksThisFrame < MAX_TICKS_PER_FRAME) {
                long tickNano0 = System.nanoTime();
                fractureWarnedThisTick = 0;   // PHASE 1.2: aggregate per-tick
                // PHASE 10: HITSTOP - the combat freeze frames (canon: 35 ms
                // light, 65 ms heavy, 55 ms parry, 100 ms poise break). The
                // counter eats whole ticks: the world holds its breath for a
                // beat, which is what makes a heavy hit feel like it landed.
                if (state.hitstopTicks > 0) { state.hitstopTicks--; acc -= STEP; ticksThisFrame++; continue; }
                world.dayTime = (world.dayTime + STEP / 1200.0) % 1.0;
                journal.advance();
                boolean wasGround = player.onGround;
                double fallSpeed = player.vy;
                player.tick();
                world.tickFluid();
                world.tickGravity();
                world.structural.tick();          // Phase 3A: event-driven structural solver
                world.electrical.tick();          // Phase 4: event-driven electrical grid
                territory.tick();                 // Stage D1: sector tiers + 90 s blackout grace
                world.nightDebt.tick(player.x, player.z);   // Stage D1: night debt + Gloom Tides
                world.drawdown.tick();           // Stage C1: animated sector water drawdown
                camps.playerRef = player;   // G3.4: live targeting reference
                camps.tick(player.x, player.y, player.z);   // Stage C6: camp guards + clears
                world.processRelights(2);
                // Phase 8: sound bus listener + ambient state (~4 Hz recompute)
                state.audio.updateListener(world, player.x, player.y + 1.6, player.z);

                // Phase 3C: ruin loot caches materialize on first player proximity
                if (!world.pendingLoot.isEmpty()) {
                    for (java.util.Iterator<long[]> it = world.pendingLoot.iterator(); it.hasNext(); ) {
                        long[] l = it.next();
                        if (l[5] != 0) continue;
                        double dx2 = (l[0] + 0.5) - player.x, dy2 = (l[1] + 0.5) - player.y, dz2 = (l[2] + 0.5) - player.z;
                        if (dx2 * dx2 + dy2 * dy2 + dz2 * dz2 < 24 * 24) {
                            l[5] = 1;
                            // Phase 8: lore-aware tablet drops - the archive tablet
                            // lands carrying the landmark's own vignette
                            String lore = world.pendingLootLore.get(
                                    bf.world.gen.StructureLoader.posKey(l[0], l[1], l[2]));
                            entities.spawnDropLore(l[0] + 0.5, l[1] + 0.5, l[2] + 0.5,
                                    (int) l[3], (int) l[4], lore);
                        }
                    }
                }

                // block-gravity particles: landings, leaf decay, torch pops, log crashes
                for (int[] ev : world.drainEvents()) {
                    if (ev[3] == 1) renderer.particles.burst(world, ev[0], ev[1], ev[2], Blocks.LEAVES, 4);
                    else if (ev[3] == 2) renderer.particles.burst(world, ev[0], ev[1], ev[2], Blocks.TORCH, 4);
                    else if (ev[3] == 3) renderer.particles.burst(world, ev[0], ev[1], ev[2], Blocks.LOG, 14);
                    else renderer.particles.dust(world, ev[0] + 0.5, ev[1] + 0.4, ev[2] + 0.5,
                            world.getBlock(ev[0], ev[1], ev[2]));
                }

                // Stage D1 traverse-trigger hooks (the 12-milestone spine):
                // M4 = physically entering Stratum 2 crosses the Foundry span;
                // M7 = descending onto the S3_VALVE_WEST seabed (y < 62).
                if (!state.ledger.getBool("poi.cleared.foundry_span")
                        && world.gen.strata.stratumAt((int) Math.floor(player.x), (int) Math.floor(player.z)) == 2)
                    state.ledger.setBool("poi.cleared.foundry_span", true);
                if (!state.ledger.getBool("poi.cleared.valve_station_descent")
                        && player.y < 61 && world.gen.strata.stratumAt((int) Math.floor(player.x), (int) Math.floor(player.z)) == 3)
                    state.ledger.setBool("poi.cleared.valve_station_descent", true);

                // night = sun below the horizon (dayTime 0.5..1.0)
                boolean night = Math.sin(world.dayTime * Math.PI * 2.0) < -0.06;
                // PHASE 10: the first nightfall is a story trigger (UNIT-07's
                // badge bark) - one ledger write, the bus does the rest
                if (night && !state.ledger.getBool("world.first_night"))
                    state.ledger.setBool("world.first_night", true);
                mobs.update(world, player, night, state);
                entities.update(player, state.inventory, state);   // Phase 2B: drops + projectiles
                stageATick();    // Sprint 2B/3A: turrets, tether aura, mag-boots, reactive audio

                // Phase 5: Valkor rises at an undefeated Cold Forge Foundry
                // when the player closes within 24 blocks of the arena center
                if (mobs.valkor() == null && !world.foundryCenters.isEmpty()) {
                    for (int[] fc : world.foundryCenters) {
                        long fkey = ((long) fc[0] << 32) ^ (fc[2] & 0xFFFFFFFFL);
                        if (defeatedFoundries.contains(fkey)) continue;
                        double fdx = player.x - fc[0], fdz = player.z - fc[2];
                        if (fdx * fdx + fdz * fdz < 24 * 24) {
                            Valkor v = mobs.spawnValkor(world, fc[0] + 0.5, fc[1] + 1, fc[2] + 0.5);
                            v.foundryKey = fkey;
                            state.bossRisen = true;
                            state.toast("VALKOR, THE COLD FORGE AWAKENS");
                            break;
                        }
                    }
                }

                // Phase 8: the Iron Colossus rises at an undefeated Cold Forge
                // BLAST HALL (landmark arena) when the player closes within 26
                // blocks of the cleared pad - the colossus slam drives the same
                // u_shockwaveOriginTime path as Valkor inside the hall
                if (mobs.boss() == null || !(mobs.boss() instanceof bf.entity.IronColossus)) {
                    for (int[] fc : world.forgeCenters) {
                        long fkey = ((long) fc[0] << 32) ^ (fc[2] & 0xFFFFFFFFL);
                        if (defeatedForges.contains(fkey)) continue;
                        double fdx = player.x - fc[0], fdz = player.z - fc[2];
                        if (fdx * fdx + fdz * fdz < 26 * 26) {
                            bf.entity.IronColossus col = mobs.spawnIronColossus(world, fc[0] + 0.5, fc[1] + 1, fc[2] + 0.5);
                            col.forgeKey = fkey;
                            state.bossRisen = true;
                            state.toast("THE IRON COLOSSUS AWAKENS IN THE BLAST HALL");
                            break;
                        }
                    }
                }

                // PART 1: the Act II-IV apex arenas - the named boss rises when
                // the player closes within 26 blocks of an UNDEFEATED arena
                // (habitat_theta_7 dome -> solis_zero; ruined_gloom_vault ->
                // ophir; industrial_kiln_foundry -> valkor_iron_colossus)
                if (mobs.boss() == null && !world.bossArenas.isEmpty()) {
                    for (int[] arena : world.bossArenas) {
                        long akey = ((long) arena[1] << 32) ^ (arena[3] & 0xFFFFFFFFL);
                        if (world.defeatedArenas.contains(akey)) continue;
                        double adx = player.x - arena[1], adz = player.z - arena[3];
                        if (adx * adx + adz * adz < 26 * 26) {
                            String bossId = world.bossArenaIds.get(arena[0]);
                            Mob boss = mobs.spawnBossById(bossId, world,
                                    arena[1] + 0.5, arena[2] + 1, arena[3] + 0.5);
                            if (boss != null) {
                                boss.arenaKey = akey;
                                state.bossRisen = true;
                                state.toast(arenaToast(bossId));
                            }
                            break;
                        }
                    }
                }

                if (!wasGround && player.onGround && fallSpeed < -0.35) {
                    int under = world.getBlock((int) Math.floor(player.x), (int) Math.floor(player.y - 0.1), (int) Math.floor(player.z));
                    for (int i = 0; i < 6; i++) renderer.particles.dust(world, player.x, player.y, player.z, under);
                    // G1.5: landing thump (gain scales with the fall)
                    state.audio.play(world, "land", player.x, player.y + 0.2, player.z,
                            (float) Math.min(1.6, 0.5 + Math.abs(fallSpeed) * 1.2));
                }
                if (player.inWater() && Math.abs(player.vy) > 0.05) {
                    renderer.particles.splash(world, player.x, player.y + 0.9, player.z, 1);
                    // G1.5: swimming splash (throttled by the same gate as the particles)
                    state.audio.play(world, "splash", player.x, player.y + 0.9, player.z, 0.8f);
                }

                // ---- G1.5: FOOTSTEP DRIVER - distance-based cadence, material from the block underfoot ----
                double stepDX = player.x - (Double.isNaN(lastStepX) ? player.x : lastStepX);
                double stepDZ = player.z - lastStepZ;
                lastStepX = player.x; lastStepZ = player.z;
                if (player.onGround && !player.flying) {
                    stepAccum += Math.sqrt(stepDX * stepDX + stepDZ * stepDZ);
                    double stride = player.sneak ? 1.4 : player.sprint ? 2.7 : 2.05;
                    if (stepAccum >= stride && Math.abs(player.vx) + Math.abs(player.vz) > 0.08) {
                        stepAccum = 0;
                        state.audio.play(world, footstepKind(), player.x, player.y + 0.1, player.z, 0.9f);
                    }
                } else stepAccum = 0;
                input.interact(active);

                // death + respawn
                if (player.deathTick >= 0 && state.respawnAt < 0) {
                    state.respawnAt = now + 2.5;
                    System.out.println("[death] " + player.lastDamageCause + " (xp " + player.xp + ")");
                }
                acc -= STEP;
                ticksThisFrame++;
                ticks++;
                tickT += System.nanoTime() - tickNano0;
                // PART 2: the window must digest events at least every 30 ms -
                // polling between catch-up ticks keeps the OS "not responding"
                // watchdog happy during heavy multi-tick frames.
                if (System.nanoTime() - lastPollNs > 30_000_000L) {
                    glfwPollEvents();
                    lastPollNs = System.nanoTime();
                }
            }

            if (state.respawnAt > 0 && glfwGetTime() >= state.respawnAt) {
                state.respawnAt = -1;
                player.revive(state.spawnX, state.spawnY, state.spawnZ);
                mobs.clear();
                manager.ensureSpawn();
                state.toast("Respawned - lost a little XP. The world keeps its scars.");
            }

            bf.debug.PerfTrace.exit(bf.debug.PerfTrace.SIM_TICK);
            if (ticksThisFrame >= MAX_TICKS_PER_FRAME && acc >= STEP) {
                acc = 0;   // discard the unsimulated backlog, never spiral
            }
            float alpha = (float) (acc / STEP);
            long tA = System.nanoTime();
            renderer.particles.update(world, (float) dt);
            manager.update(player.x, player.z);
            long tB = System.nanoTime();

            // Wave 3: exponential decay of the smoothed camera offset (~60 ms
            // half-life), then the pick ray follows the actual camera eye
            player.eyeOffsetY *= (float) Math.pow(0.5, dt / 0.06);
            double ex = player.px + (player.x - player.px) * alpha;
            double ey = player.py + (player.y - player.py) * alpha + player.eyeH() + player.eyeOffsetY;
            double ez = player.pz + (player.z - player.pz) * alpha;
            double cp = Math.cos(player.pitch);
            input.hit = Raycast.cast(world, ex, ey, ez, Math.sin(player.yaw) * cp, -Math.sin(player.pitch),
                    -Math.cos(player.yaw) * cp, 6.0);   // G5.3: 6.0 m placement reach (spec)
            // G5.3: arm the live build ghost (validity-colored placement preview)
            renderer.armBuildGhost(world, state.heldShapeForm, state.heldShapeOrient, state.heldHeightSteps,
                    state.inventory.heldId(state.slot), input.hit, !inv.open && input.grabbed);

            // Phase 4: visor lens + damage numbers + machines feed the renderer
            renderer.visorLensMode = state.visorMode;
            state.damageNumbers.update((float) Math.min(dt, 0.1));
            renderer.machines = world.electrical.visibleMachines(player.x, player.z, 160);
            renderer.fallingBlocks = entities.falling;
            renderer.ghostList = world.ghosts.ghostsNear(Math.floorDiv((int) Math.floor(player.x), 16),
                    Math.floorDiv((int) Math.floor(player.z), 16), 1);

            // Phase 5: Valkor's heavy slams drive the radial floor shockwave ring
            // (his posed boxmodel draws inside the scene pass via MobRenderer)
            Valkor valkor = mobs.valkor();
            if (valkor != null && valkor.slamSeq != valkorSlamSeq) {
                valkorSlamSeq = valkor.slamSeq;
                // Phase 6: the ring breaks at the transformed vfx_slam_origin
                // SOCKET (bone hierarchy + entity yaw + render scale) - where
                // the plow actually hits the ground
                renderer.triggerValkorShockwave(valkor);
            }

            // Phase 9: feed the hand pass the player's chiseled shape selection
            hand.heldShape = (state.heldShapeForm != 0
                    && state.inventory.heldId(state.slot) > 0
                    && state.inventory.heldId(state.slot) < Blocks.COUNT)
                    ? (state.heldShapeForm | (state.heldShapeOrient << 6)) : 0;
            // Stage C2: the per-frame ambient clarity (gloom haze by stratum,
            // lifted by sector reclamation) - set BEFORE the render pass.
            renderer.gloom = gloomAt(player.x, player.z);
            bf.debug.PerfTrace.enter(bf.debug.PerfTrace.RENDER_SUBMIT);
            renderer.render(world, player, alpha, world.dayTime, width, height, input.hit, rd, state.inventory.heldId(state.slot),
                    !inv.open, mobRenderer, mobs.mobs, state.fx, entities.items, hand);
            long tC = System.nanoTime();
            if (state.hudOn) {
                hud.setStats(renderer);
                hud.setManagerAsync(!manager.syncMeshing);
                hud.setDropsLive(entities.itemCount());
                hud.gridTelemetry = state.visorMode == 1
                        ? world.electrical.telemetry() + "  |  " + world.nightDebt.telemetry()
                                + "  |  " + (territory != null ? territory.telemetry() : "")
                        : "";
                hud.machineStatus = aimedMachineStatus(input.hit, world);
                // G4.1 + G4.4: the live stratum badge + the codex CURRENT REGION body
                int sbx = (int) Math.floor(player.x), sbz = (int) Math.floor(player.z);
                int sb = world.gen.getStratumAt(sbx, sbz);
                hud.stratumBadge = world.gen.stratumBadgeAt(sbx, sbz);
                Menu.liveRegionBody = new String[][]{
                        {"h", "CURRENT REGION + STRATA"},
                        {"p", world.gen.stratumBadgeAt(sbx, sbz) + " - BIOME: "
                                + bf.world.WorldGen.name(world.gen.biomeAt(sbx, sbz)).toUpperCase()},
                        {"p", world.gen.strata.stratum(sb - 1) != null
                                ? "LANDFORM: " + world.gen.strata.stratum(sb - 1).campaign.toUpperCase()
                                + "  ·  ELEVATION BAND Y " + world.gen.strata.stratum(sb - 1).yMin + ".." + world.gen.strata.stratum(sb - 1).yMax
                                : "LANDFORM: INTERSTRATA TRANSITION BELT"},
                        {"p", "STRATA BLEND ACROSS WIDE TRANSITION BELTS - NO HARD SEAMS. THE HUD BADGE UPDATES LIVE AS YOU CROSS THEM."},
                };
                hud.render(width, height, player, alpha, fps, state.debug, input.grabbed, world, state,
                        journal, state.rewinding, (float) state.rewindFrac, renderer.particles.live(), state.toast, quests, mobs.mobs.size(),
                        mobs.boss());
                hud.renderDamageNumbers(state, renderer.lastVp(), width, height);
            }
            if (inv.open) inv.render(width, height, state, player);
            if (menu.open) menu.render(width, height);
            if (hud.showControls) hud.renderControls(width, height, world, player);
            hud.renderConsole(console, width, height);
            bf.debug.PerfTrace.exit(bf.debug.PerfTrace.RENDER_SUBMIT);
            long tD = System.nanoTime();
            if (totalFrames == 299)
                System.out.printf("[frame] pipeline=%.1fms render=%.1fms hud=%.1fms chunks=%d meshed=%d visible=%d drawn=%d hp=%d pos=%.2f,%.2f,%.2f pitch=%.2f under=%s%n",
                        (tB - tA) / 1e6, (tC - tB) / 1e6, (tD - tC) / 1e6,
                        world.map.size(), renderer.diagMeshed, renderer.diagVisible, renderer.chunksDrawn(), player.health, player.x, player.y, player.z, player.pitch, player.headUnder());
            // ---- LAG FIX (Stage E): rolling [perf] telemetry (every 600 frames
            // ~= 10-60 s): the same numbers the F3 overlay shows, on the console
            // so a slow machine can be diagnosed from a log paste alone. ----
            if (totalFrames > 0 && totalFrames % 600 == 0) {
                System.out.printf("[perf] fps=%d tps=%.1f tickMs=%.1f frameMs=%.1f preset=%s%s ram=%d/%dMB "
                                + "chunks=%d meshed=%d visible=%d machines=%d structQ=%d collapseQ=%d fluidQ=%d relightQ=%d saved=%d%n",
                        fps, state.tps, state.tickMs, state.frameTimeMs,
                        bf.gfx.Settings.get().presetName, renderer.softwareGL ? "(softwareGL)" : "",
                        state.ramUsedMb, state.ramMaxMb,
                        world.map.size(), renderer.diagMeshed, renderer.diagVisible,
                        world.electrical.knownCells.size(), world.structural.dirtySeeds(),
                        world.structural.pendingCollapses(), world.fluid.queueSize(), world.relightQueueSize(),
                        save.savedChunkCount(world.seed));
            }
            if (totalFrames == 499) {
                for (Mob m : mobs.mobs)
                    System.out.printf("  %s pos=(%.1f,%.1f,%.1f) v=(%.2f,%.2f,%.2f) hp=%.0f/%.0f yaw=%.2f ground=%s dead=%s%n",
                            m.kind, m.x, m.y, m.z, m.vx, m.vy, m.vz, m.health, m.maxHealth, m.yaw, m.onGround, m.dead);
            }
            if (selftest) {
                bf.debug.SelfTest.fieldChecks(world);
                bf.debug.SelfTest.fracChecks(world);
                bf.debug.SelfTest.run(renderer, hud, inv, width, height);
                glfwSetWindowShouldClose(window, true);
            }
            // PART 2: autosave with a BOUNDED main-thread snapshot (<= 16 chunks of
            // memcpy + meta strings); zlib + the batched SQLite transaction run on
            // the background writer thread. A backlog drains at 16 chunks/s.
            bf.debug.PerfTrace.enter(bf.debug.PerfTrace.AUTOSAVE);
            if (save.available() && state.autosaveSec > 0 && now - state.lastSaveAt >= state.autosaveSec) {
                state.lastSaveAt = now;
                if (save.asyncWriterLive()) {
                    int n = save.submitAutosave(world, player, state.inventory, state.slot, state.ledger);
                    if (n > 0) System.out.println("[save] autosave: " + n + " chunk(s) snapshotted (writing in background)");
                    if (n >= SaveManager.SNAPSHOT_CHUNKS_PER_SAVE)
                        state.lastSaveAt = now - state.autosaveSec + 1.0;   // backlog: drain more in 1 s
                } else {
                    int n = saveSession();
                    if (n > 0) System.out.println("[save] autosaved " + n + " edited chunk(s)");
                }
            }
            bf.debug.PerfTrace.exit(bf.debug.PerfTrace.AUTOSAVE);
            bf.debug.PerfTrace.enter(bf.debug.PerfTrace.GLFW_SWAP);
            glfwSwapBuffers(window);
            bf.debug.PerfTrace.exit(bf.debug.PerfTrace.GLFW_SWAP);
            // PART 1: publish the finished frame to the ring (watchdog + log + overlay)
            bf.debug.PerfTrace.I.frameEnd(renderer.gpuSkyMs(), (float) renderer.gpuTerrainMs,
                    (float) renderer.gpuWaterMs, (float) renderer.gpuPostMs, (float) renderer.gpuTotalMs,
                    renderer.drawCalls, renderer.lastTriCount,
                    manager.pendingMeshJobs(), manager.pendingUploads(),
                    manager.dirtyMeshCount(), manager.loadedChunks());
            } catch (Throwable frameCrash) {
                // Phase 9: log + continue instead of the silent window close
                String trace = "[frame-crash] " + frameCrash + "\n";
                for (StackTraceElement s : frameCrash.getStackTrace()) trace += "    at " + s + "\n";
                System.err.print(trace);
                try {
                    java.nio.file.Path p = java.nio.file.Path.of("crash.log");
                    java.nio.file.Files.writeString(p,
                            (java.nio.file.Files.exists(p) ? java.nio.file.Files.readString(p) + "\n" : "") + trace);
                } catch (Exception ignored) { }
                state.toast("Recovered from a frame error (see crash.log)");
            }
        }

        // PART 1: diagnostics off before the save (the final summary lands in the log)
        if (watchdog != null) watchdog.stop();
        // final flush: player + every modified chunk + the ledger go to the database
        if (save.available()) {
            save.awaitWriter(5000);
            int n = saveSession();
            System.out.println("[save] session saved (" + n + " edited chunks)");
        }
        if (perfLog != null) perfLog.close();
        manager.shutdown();
        if (audioOut != null) audioOut.shutdown();   // G1.5: close OpenAL cleanly
        renderer.shutdown();
        save.close();
        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);
        glfwTerminate();
        GLFWErrorCallback cb = glfwSetErrorCallback(null);
        if (cb != null) cb.free();
    }

    // ------------------------------------------------------------------ save/load

    /** Sprint 1: the single session-save path - mirrors the live boss-arena
     *  defeat sets into the WorldStateLedger and writes chunks + player +
     *  machines + ledger in ONE atomic transaction. */
    private static int saveSession() {
        state.ledger.captureDefeats(GameState.defeatedFoundries, GameState.defeatedForges);
        int n = save.saveAll(world, player, state.inventory, state.slot, state.ledger);
        if (n >= 0) state.lastSaveAt = glfwGetTime();
        return n;
    }

    // ------------------------------------------------------------------ LAG FIX: auto performance guard

    /** Guard state: warm-up deadline, next-check deadline, consecutive low-fps windows. */
    private static double perfGuardWarmupAt = -1, perfGuardNextAt = -1;
    private static int perfGuardLowStreak;
    private static boolean perfGuardSteppedDown;

    /** Steps the graphics preset DOWN when the measured frame rate cannot feed
     *  it. Downgrade-only (manual /preset or the settings menu still rules), one
     *  rung at a time, only after a 15 s warm-up and two consecutive 5 s windows
     *  under 22 fps - a single heavy frame or an intentional cinematic hitch
     *  never degrades quality. This is the "4 FPS out of the box" fix. */
    private static void perfGuard(double now, int fps) {
        if (perfGuardWarmupAt < 0) { perfGuardWarmupAt = now + 15.0; perfGuardNextAt = now + 20.0; return; }
        if (now < perfGuardNextAt) return;
        perfGuardNextAt = now + 5.0;
        bf.gfx.Settings s = bf.gfx.Settings.get();
        if (fps < 22) {
            // PART 2: step the preset down ONLY when the GPU is the bottleneck
            // (gpuTotalMs > 40 ms, or the GPU passes own ~90% of the frame time).
            // A CPU-side stall (autosave freeze, GC pause, worldgen burst) drags
            // fps to 4 with tiny GPU times - dropping RTGI there fixes nothing.
            boolean gpuBound = renderer.gpuTotalMs > 40.0
                    || renderer.gpuTotalMs > 8 && renderer.gpuTotalMs > state.frameTimeMs * 0.85;
            if (!gpuBound) { perfGuardLowStreak = 0; return; }
            if (perfGuardLowStreak++ >= 1) {
                String lower = s.stepDownName();
                if (lower != null) {
                    s.applyPreset(lower);
                    System.out.println("[perf] PERFORMANCE GUARD: " + fps + " fps is below playable - graphics preset -> "
                            + lower.toUpperCase() + " (the ladder sheds RTGI/POM/SSR as it steps down; raise it back with /preset or the settings menu)");
                    state.toast("PERFORMANCE GUARD: preset -> " + lower.toUpperCase());
                    perfGuardSteppedDown = true;
                }
            }
        } else {
            perfGuardLowStreak = 0;
            if (perfGuardSteppedDown && fps > 45)
                System.out.println("[perf] " + fps + " fps after the guard stepped down - headroom available (manual /preset to raise quality)");
        }
    }

    /** PART 1: the rise toast for an apex arena. */
    private static String arenaToast(String bossId) {
        return switch (bossId == null ? "" : bossId) {
            case "ophir" -> "OPHIR, THE ABYSSAL LEVIATHAN COILS IN THE VAULT";
            case "solis_zero" -> "SOLIS ZERO SPLITS THE DOME LIGHT";
            case "valkor_iron_colossus" -> "VALKOR, THE IRON COLOSSUS TAKES THE KILN FLOOR";
            case "bramble_sentinel" -> "THE BRAMBLE SENTINEL RISES FROM THE SPILLWAY";   // G5.2b
            default -> "THE APEX STIRS";
        };
    }

    /** PART 1: the victory toast for an apex kind. */
    private static String bossToast(Mob.Kind kind) {
        return switch (kind) {
            case VALKOR_IRON_COLOSSUS -> "VALKOR, THE IRON COLOSSUS FALLS";
            case OPHIR_LEVIATHAN -> "OPHIR, THE ABYSSAL LEVIATHAN SLUMBERS";
            case SOLIS_ZERO -> "SOLIS ZERO'S RELAY GOES DARK";
            default -> "THE APEX FALLS";
        };
    }

    /** PART 1: the archive-tablet lore dropped by an apex. */
    private static String bossLore(Mob.Kind kind) {
        return switch (kind) {
            case VALKOR_IRON_COLOSSUS -> "KILN FOUNDRY: 'THE POUR NEVER STOPPED. THE LADLE KEPT ITS OWN COUNCIL.'";
            case OPHIR_LEVIATHAN -> "GLOOM VAULT: 'WE FLOODED THE CRYPT TO DROWN THE HUMMING. IT LEARNED TO LIKE IT.'";
            case SOLIS_ZERO -> "BATHYAL DOME: 'THE MIRROR HALL SPLIT THE SUN FOR US. IT KEPT ONE SHARE.'";
            default -> "THE STRATA REMEMBER";
        };
    }

    /** Round 5 Pillar 4: bottleneck state of the AIMED machine (shape-first
     *  icons on the HUD). Reading the live machine state through the same
     *  rules the machines themselves follow: full output = CLOG, network
     *  brownout = BROWNOUT, no input buffer = MISSING_INPUT, deep into a hot
     *  working cycle at full power = OVERHEAT. */
    private static String aimedMachineStatus(Raycast.Hit hit, World w) {
        if (hit == null) return "";
        int x = hit.x(), y = hit.y(), z = hit.z();
        int id = w.getBlock(x, y, z);
        if (id <= 0 || !w.electrical.isGridBlock(id)) return "";
        bf.world.ElectricalSystem.MachineState st =
                w.electrical.machineState.get(bf.world.ElectricalSystem.key(x, y, z));
        if (id == w.electrical.turbineId()) {
            return w.fluid.getHeadPressure(x, y + 1, z) > 0 ? "" : "MISSING_INPUT";
        }
        if (st == null || (st.inKey.isEmpty() && st.active == null)) return "MISSING_INPUT";
        if (!st.outKey.isEmpty() && st.outCount > 0) return "CLOG";
        if (w.electrical.brownout) return "BROWNOUT";
        if (st.active != null && st.progress > st.active.ticks * 0.75f
                && w.powerAt(x, y, z) > 0.85f) return "OVERHEAT";
        return "";
    }

    /** Applies the saved player snapshot (position, look, vitals, mode). */
    private static void applyPlayerMeta(Map<String, String> m) {
        if (!m.containsKey("px")) return;
        try {
            player.setPosition(Double.parseDouble(m.get("px")), Double.parseDouble(m.get("py")), Double.parseDouble(m.get("pz")));
            player.yaw = Float.parseFloat(m.getOrDefault("yaw", "0"));
            player.pitch = Math.clamp(Float.parseFloat(m.getOrDefault("pitch", "0")), -1.54f, 1.54f);
            player.health = Math.clamp(Integer.parseInt(m.getOrDefault("health", "20")), 1, Player.MAX_HEALTH);
            player.air = Math.clamp(Integer.parseInt(m.getOrDefault("air", "200")), 0, 200);
            player.xp = Math.max(0, Integer.parseInt(m.getOrDefault("xp", "0")));
            player.level = Math.max(0, Integer.parseInt(m.getOrDefault("level", "0")));
            try { player.stamina = Math.clamp(Float.parseFloat(m.getOrDefault("stamina", "100")), 0, Player.MAX_STAMINA); }
            catch (NumberFormatException ignored) { }
            try { player.poise = Math.clamp(Float.parseFloat(m.getOrDefault("poise", "100")), 0, Player.MAX_POISE); }
            catch (NumberFormatException ignored) { }
            if ("creative".equals(m.get("gamemode"))) {
                player.setMode(Player.Mode.CREATIVE);
                // legacy sessions never saved an inventory: seed the classic hotbar once
                if (!m.containsKey("inv_0") && state.inventory.countOf(0) == 36) state.giveCreativeDefaults();
            }
            player.flying = Boolean.parseBoolean(m.getOrDefault("flying", "false")) && player.isCreative();
            player.deathTick = -1;
            System.out.printf("[save] player restored at %.1f,%.1f,%.1f (%s)%n",
                    player.x, player.y, player.z, player.mode);
        } catch (NumberFormatException e) {
            System.err.println("[save] corrupt player meta, keeping fresh spawn: " + e);
        }
    }

    /** /load: wipes the session and restores everything the database has for the
     *  saved seed (world, clock, player). */
    // ================================================================== Stage A

    /**
     * Stage A fixed-tick systems:
     *  - CAMP SENTRY TURRET: powered turrets track hostiles within 12 blocks,
     *    consume power per shot, accumulate heat (overheat = forced cooldown),
     *    fire with turret lock/fire audio + muzzle VFX;
     *  - FIELD TETHER STAKE aura: powered stakes within 6 m regenerate player
     *    stamina/suit energy + highlight nearby structural weakpoints;
     *  - MAG-BOOTS: worn while held in the hotbar; seabed footstep audio.
     */
    private static int proxyCd;
    private static void stageATick() {
        campaignProxiesTick();   // PHASE 10: the era-1/era-2 unlock proxies
        turretTick();
        tetherAuraTick();
        magBootsTick();
    }

    /** Sprint 2A: powered camp sentry turrets track + fire on hostiles. */
    private static void turretTick() {
        turretTarget.values().removeIf(m -> m.dead);
        for (int[] c : world.electrical.visibleMachines(player.x, player.z, 48)) {
            int x = c[0], y = c[1], z = c[2];
            if (world.getBlock(x, y, z) != Blocks.CAMP_SENTRY_TURRET) continue;
            float band = world.powerAt(x, y, z);
            long key = bf.world.ElectricalSystem.key(x, y, z);
            int heat = turretHeat.getOrDefault(key, 0);
            if (heat > 0) turretHeat.put(key, Math.max(0, heat - 1));   // passive cooling
            if (band <= 0.05f) { turretTarget.remove(key); continue; }   // unpowered: dead turret

            // acquire/hold the nearest hostile target within 12 blocks
            Mob best = null;
            double bestD = 12 * 12;
            for (Mob m : mobs.mobs) {
                if (m.dead || !m.hostile()) continue;
                double dx = m.x - (x + 0.5), dz = m.z - (z + 0.5), dy = m.y - y;
                double d = dx * dx + dz * dz + dy * dy * 0.25;
                if (d < bestD) { bestD = d; best = m; }
            }
            if (best != turretTarget.get(key)) {
                turretTarget.put(key, best);
                if (best != null) {
                    state.audio.play(world, "turret_lock", x + 0.5, y + 1.2, z + 0.5, 1.0f);
                    state.toast("SENTRY TURRET: TARGET LOCKED");
                }
            }
            if (best == null) continue;

            // fire cadence + heat budget (overheated turrets pause until cooled)
            int cd = turretFireCd.getOrDefault(key, 0);
            if (cd > 0) { turretFireCd.put(key, cd - 1); continue; }
            if (heat > 80) continue;    // heat lockout
            turretHeat.put(key, heat + 6);
            turretFireCd.put(key, 40);
            // kinetic shot: E = 0.5*m*v^2 (m=0.6, v=24) ~ 172 J -> 4.5 dmg + poise
            best.hurt(4.5, x + 0.5, z + 0.5, 9f);
            renderer.particles.burst(world, x, y + 1, z, Blocks.CAMP_SENTRY_TURRET, 6);
            state.audio.play(world, "turret_fire", x + 0.5, y + 1.2, z + 0.5, 1.4f);
        }
    }

    /**
     * Sprint 2B: FIELD TETHER STAKE combat-factory synergy. A powered stake's
     * 6 m proximity aura regenerates player stamina/suit energy and highlights
     * nearby structural weakpoints (visor flag + toast when strained cells
     * sit inside the aura).
     */
    /**
     * PHASE 10: CAMPAIGN PROXY WRITERS. The canon milestone triggers for the
     * Substation Shrine (M1) and Excavator-09 (M5) name POIs whose buildings
     * are still Design Bridge briefs - so until those structures land, the
     * ACT of the milestone is what fires it: the first grid-fed light holding
     * unlocks ERA 1, a grid carrying >= 1000 W unlocks ERA 2. One-shot,
     * ledger-persisted, toast-announced.
     */
    private static void campaignProxiesTick() {
        if (++proxyCd < 40) return;   // every 2 s is plenty for a one-shot
        proxyCd = 0;
        if (world.electrical == null) return;
        if (!state.ledger.getBool("poi.cleared.substation_shrine")) {
            for (int[] c : world.electrical.knownCells.values()) {
                int id = world.getBlock(c[0], c[1], c[2]);
                if ((id == Blocks.FLOODLIGHT_TOWER || id == Blocks.ARC_BRAZIER)
                        && world.electrical.isCellEnergized(c[0], c[1], c[2])) {
                    state.ledger.setBool("poi.cleared.substation_shrine", true);
                    state.toast("THE FIRST GRID LIGHT HOLDS - THE SHRINE ANSWERS  (ERA 1 RECIPES UNLOCKED)");
                    break;
                }
            }
        }
        if (!state.ledger.getBool("poi.cleared.excavator_09")
                && world.electrical.totalDelivered >= 1000) {
            state.ledger.setBool("poi.cleared.excavator_09", true);
            state.toast("A THOUSAND WATTS ON THE LINE - THE EXCAVATOR WOULD TURN AGAIN  (ERA 2 RECIPES UNLOCKED)");
        }
    }

    private static void tetherAuraTick() {
        if (tetherHumCd > 0) tetherHumCd--;
        boolean inAura = false;
        int weakpoints = 0;
        for (int[] c : world.electrical.visibleMachines(player.x, player.z, 32)) {
            int x = c[0], y = c[1], z = c[2];
            if (world.getBlock(x, y, z) != Blocks.FIELD_TETHER_STAKE) continue;
            if (world.powerAt(x, y, z) <= 0.5f) continue;      // unpowered: no aura
            double dx = player.x - (x + 0.5), dy = player.y - y, dz = player.z - (z + 0.5);
            if (dx * dx + dy * dy + dz * dz > 6 * 6) continue;
            inAura = true;
            // stamina/suit-energy regeneration (the suit energy IS the stamina
            // system in this engine) + poise trickle
            player.stamina = Math.min(Player.MAX_STAMINA, player.stamina + 0.8f);
            player.poise = Math.min(Player.MAX_POISE, player.poise + 0.3f);
            // weakpoint scan: strained cells inside the aura
            for (int sx = x - 2; sx <= x + 2; sx++)
                for (int sy = y - 2; sy <= y + 2; sy++)
                    for (int sz = z - 2; sz <= z + 2; sz++)
                        if (world.structural.stressAt(sx, sy, sz) >= 0.75f) weakpoints++;
        }
        if (inAura) {
            if (tetherHumCd <= 0) {
                tetherHumCd = 40;
                state.audio.play(world, "tether_hum", player.x, player.y + 1.0, player.z, 0.5f);
            }
            if (weakpoints > 0 && weakpointToastCd-- <= 0) {
                weakpointToastCd = 100;
                state.toast("TETHER AURA: " + weakpoints + " STRUCTURAL WEAKPOINT(S) IN RANGE");
            }
        }
    }

    /** Sprint 2B: mag-boots are worn while held in the selected hotbar slot. */
    private static void magBootsTick() {
        int heldId = state.inventory.heldId(state.slot);
        player.magBoots = heldId > 0
                && "mag_boots".equals(ItemRegistry.get().key(heldId));
        if (player.magBootStepped) {
            player.magBootStepped = false;
            state.audio.play(world, "magboot_step", player.x, player.y + 0.2, player.z, 0.8f);
        }
    }

    /** Stage C wiring: drawdown + water plane + gloom consumers + camp system.
     *  Called at boot, /load and /seed (every world rebuild). */
    private static void wireStageC() {
        // C1: the animated sector drawdown listens for sector.<ID>.waterLevel
        // writes; the worldgen water plane consults the same override so new
        // chunks flood to the drained level.
        world.drawdown.configure(sectors, world.gen.strata, state.ledger);
        // Stage D1: the water plane now resolves through the drawdown system
        // so NAMED RESERVOIR footprints flood to their authored stage level
        // (chunks generated during/after a staged drain agree with it).
        world.gen.setWaterPlane((x, z) -> world.drawdown.effectiveWaterPlane(
                sectors, world.gen.strata, state.ledger, x, z));
        // C2: reclaimed sectors gate the gloom-lurker spawns (gloom recession)
        mobs.hostileSpawnGate = (x, z) -> {
            bf.game.RegionSectorState.Sector sec = sectors.sectorAt(world.gen.strata, x, z);
            return sec != null && sectors.reclaimed(state.ledger, sec.id);
        };
        // C6: the enemy-camp guard system (spawn/clear + camp conversion)
        camps = new bf.entity.CampSystem(world, mobs);
        camps.configure(sectors, world.gen.strata, state.ledger);
        camps.toast = msg -> state.toast(msg);
        // G3.4: the sentry turret defense circuit - bolts live in the entity
        // manager, damage rides Player.damage (armor/creative rules apply),
        // shots crack through the G1.5 audio bus.
        camps.projectiles = entities.projectiles;
        camps.playerRef = player;
        camps.hitPlayer = (dmg, cause) -> { if (player != null) player.damage(dmg, cause); };
        camps.shotFx = () -> state.audio.play(world, "turret", player.x, player.y + 1.4, player.z, 1.0f);
    }

    /** Stage D1 wiring: the TERRITORY TIERS (sector.<id>.tier frontier/secured
     *  + the 90 s blackout grace), the NIGHT DEBT ENGINE (score tiers, the
     *  Gloom Tide scheduler, the unlabelled RESIDUAL console signal) and the
     *  Light Law spawn gate. The ledger is the authority for every key. */
    private static void wireStageD() {
        // ---- territory: frontier/secured + the 90 s frontier blackout grace
        territory = new bf.game.TerritorySystem(world);
        territory.configure(sectors, state.ledger);
        // ---- night debt: tiers + Gloom Tides + the RESIDUAL waveform
        world.nightDebt.configure(sectors, world.gen.strata, state.ledger, mobs);
        world.nightDebt.restoreTideFromLedger();   // mid-tide save/load resumes exactly
        world.nightDebt.tideToast = msg -> {
            state.toast(msg);
            // the 60 s telegraph hooks: low hum under the warning, the Spire
            // pulse reads the ledger event keys (D-2 wires the skyline pass)
            if (msg.contains("GATHERS"))
                state.audio.play(world, "tether_hum", player.x, player.y + 1.6, player.z, 1.3f);
            else if (msg.contains("BREAKS"))
                state.audio.play(world, "breaker_trip", player.x, player.y + 1.6, player.z, 0.9f);
        };
        world.nightDebt.residueDrop = pos -> {
            if (world.nightDebt.residueBlockId > 0)
                entities.spawnDrop(pos[0], pos[1], pos[2], world.nightDebt.residueBlockId, 1);
        };
        // ---- the Light Law + territory spawn gate: dark-zone hostile spawns
        //      are suppressed inside SECURED sectors (never decay) and through
        //      the 90 s frontier blackout grace (reads the ledger directly).
        mobs.hostileSpawnGate = (x, z) -> {
            String t = territory.tierAt(x, z);
            if ("secured".equals(t)) return true;
            return territory.graceActiveAt(x, z);
        };
    }

    /** Stage C2: the AMBIENT CLARITY the player's stratum reads as - base
     *  haze by stratum depth, lifted by sector reclamation and clearance
     *  tier (0 = the authored clear air of a reclaimed country). */
    private static float gloomAt(double x, double z) {
        int stratum = world.gen.strata.stratumAt((int) Math.floor(x), (int) Math.floor(z));
        float base = switch (stratum) {
            case 1 -> 0.10f;   // moss haze on the Overgrown Shelf
            case 2 -> 0.22f;   // ash + steam murk over the Foundry Basin
            case 3 -> 0.42f;   // abyssal pressure gloom
            case 4 -> 0.52f;   // the Gloom-sealed crown strata
            default -> 0.62f;  // Rift murk
        };
        bf.game.RegionSectorState.Sector sec = sectors.sectorAt(world.gen.strata,
                (int) Math.floor(x), (int) Math.floor(z));
        if (sec != null && sectors.reclaimed(state.ledger, sec.id)) base *= 0.30f;
        // Stage D1: a live Gloom Tide presses the frontier (the secured
        // country stays clear except at its border edges)
        if (world.nightDebt.tideActive() || world.nightDebt.tideTelegraph()) {
            String t = territory != null ? territory.tierAt((int) Math.floor(x), (int) Math.floor(z)) : "wild";
            if (!"secured".equals(t)) {
                float press = world.nightDebt.tideActive() ? 0.10f + 0.05f * world.nightDebt.tideTier : 0.04f;
                base = Math.min(0.88f, base + press);
            }
        }
        return base;
    }

    private static void loadFromSave() {
        Map<String, String> meta = save.readMeta();
        if (meta.isEmpty()) {
            state.toast("No save found");
            return;
        }
        try {
            long s = Long.parseLong(meta.getOrDefault("seed", Long.toString(world.seed)));
            if (s != world.seed) {
                world.seed = s;
                world.gen = new bf.world.WorldGen(s);
                world.rewireGen();          // Stage C: never drop the structure pipeline on /load
            }
            for (bf.world.Chunk c : new java.util.ArrayList<>(world.map.values())) renderer.deleteChunk(c);
            world.map.clear();
            world.savedChunks = save.loadChunks(world.seed);
            journal.clear();
            mobs.clear();
            defeatedFoundries.clear();   // rebuilt from the ledger below (Sprint 1)
            defeatedForges.clear();
            valkorSlamSeq = -1;
            // Sprint 1: the ledger rides /load too - defeats, unlocks and
            // progress marks come back with the world
            state.ledger.loadFrom(save, world.seed);
            state.ledger.applyDefeats(defeatedFoundries, defeatedForges);
            wireStageC();                   // Stage C: rewire drawdown/water plane/camps post-load
            wireStageD();                   // Stage D1: territory + night debt post-load
            // Phase 5 v4: machine input/output buffers + recipe progress come
            // back with the world; the chunk scan self-heals the grid + power
            // bands on the following ticks (enqueueSeed wakes the solve).
            world.electrical.machineState.clear();
            world.electrical.restoreMachines(save.readMachines(world.seed));
            if (meta.containsKey("day_time"))
                world.dayTime = Math.clamp(Double.parseDouble(meta.get("day_time")), 0, 0.999);
            applyPlayerMeta(meta);
            player.deathTick = -1;
            state.respawnAt = -1;
            manager.ensureSpawn();
            state.toast("Loaded " + world.savedChunks.size() + " edited chunk(s) from the database");
        } catch (Exception e) {
            state.toast("Load failed: " + e.getMessage());
            System.err.println("[save] load failed: " + e);
        }
    }

    /** New world from a seed: drops every chunk + GPU mesh, resets queues,
     *  mobs and the player (menu seed field and /seed both land here). */
    private static void regenerate(long ns) {
        for (bf.world.Chunk c : new java.util.ArrayList<>(world.map.values())) renderer.deleteChunk(c);
        world.regenerate(ns);
        journal.clear();
        mobs.clear();
        defeatedFoundries.clear();   // Phase 5: new world, fresh foundries
        defeatedForges.clear();
        state.ledger.reset();         // Sprint 1: new seed, fresh ledger state
        valkorSlamSeq = -1;
        wireStageC();                  // Stage C: fresh drawdown/water plane/camps on the new world
        wireStageD();                  // Stage D1: fresh territory + night debt on the new world
        manager.ensureSpawn();
        double[] sp = findSpawn(world);
        state.spawnX = sp[0]; state.spawnY = sp[1]; state.spawnZ = sp[2];
        player.setPosition(sp[0], sp[1], sp[2]);
        player.health = Player.MAX_HEALTH;
        player.deathTick = -1;
        state.respawnAt = -1;
        state.toast("Regenerated world with seed " + ns);
    }

    // ------------------------------------------------------------------ spawn helpers

    /** G1.5: the footstep event kind for the material underfoot (stone /
     *  dirt / metal / grate / moss / sand / water). */
    private static String footstepKind() {
        int bx = (int) Math.floor(player.x), bz = (int) Math.floor(player.z);
        int feet = world.getBlock(bx, (int) Math.floor(player.y), bz);
        if (feet > 0 && Blocks.liquid(feet)) return "footstep_water";
        int under = world.getBlock(bx, (int) Math.floor(player.y - 0.1), bz);
        if (under <= 0) return "footstep_stone";
        String key = Blocks.key(under);
        if (key != null && (key.contains("sand") || key.contains("gravel"))) return "footstep_sand";
        String cat = Blocks.category(under);
        return switch (cat) {
            case "metal", "machine" -> "footstep_metal";
            case "flora" -> "footstep_moss";
            case "natural" -> "footstep_dirt";
            case "decor" -> "footstep_grate";
            default -> "footstep_stone";
        };
    }

    private static double[] findSpawn(World w) {
        for (int r = 0; r <= 12; r += 2)
            for (int a = 0; a < 12; a++) {
                int x = (int) Math.round(Math.cos(a * 0.5236) * r), z = (int) Math.round(Math.sin(a * 0.5236) * r);
                int y = surface(w, x, z);
                if (y > 63 && y < 200) return new double[]{x + 0.5, y + 0.02, z + 0.5};
            }
        return new double[]{0.5, Math.max(surface(w, 0, 0), 70) + 0.02, 0.5};
    }

    private static int surface(World w, int x, int z) {
        for (int y = 220; y >= 1; y--) {
            int b = w.getBlock(x, y, z);
            if (b == -1) return -1;
            if (Blocks.solid(b) && !Blocks.cross(b) && w.getBlock(x, y + 1, z) != Blocks.WATER) return y + 1;
        }
        return -1;
    }
}
