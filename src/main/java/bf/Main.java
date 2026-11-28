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
import bf.gfx.HandRenderer;
import bf.gfx.Hud;
import bf.gfx.MobRenderer;
import bf.gfx.Renderer;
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
    private static InputController input;
    private static CommandDispatcher commands;
    private static SaveManager save;

    private static String inputTeleportArg;

    // Phase 5: foundries whose Valkor was defeated this session (packed center keys)
    // + the last slam sequence seen, for the shockwave trigger edge.
    // Phase 9: the sets live on GameState so the HUD boss locator filters
    // defeated arenas by the same data the spawn logic uses.
    private static final java.util.Set<Long> defeatedFoundries = GameState.defeatedFoundries;
    /** Phase 8: Iron Colossus blast-hall victories (session-scoped). */
    private static final java.util.Set<Long> defeatedForges = GameState.defeatedForges;
    private static long valkorSlamSeq = -1;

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

        long seed = 1337; int rd = 8; boolean selftest = false; boolean smoothArg = false; int shotAt = -1; int debugView = -1;
        boolean seedArgGiven = false; boolean syncMeshArg = false;
        for (int i = 0; i < args.length; i++) {
            if ("--seed".equals(args[i]) && i + 1 < args.length) { seed = Long.parseLong(args[++i]); seedArgGiven = true; }
            else if ("--rd".equals(args[i]) && i + 1 < args.length) rd = Math.max(2, Math.min(16, Integer.parseInt(args[++i])));
            else if ("--selftest".equals(args[i])) selftest = true;
            else if ("--smooth".equals(args[i])) smoothArg = true;
            else if ("--syncmesh".equals(args[i])) syncMeshArg = true;
            else if ("--shot".equals(args[i]) && i + 1 < args.length) shotAt = Integer.parseInt(args[++i]);
            else if ("--debugview".equals(args[i]) && i + 1 < args.length) debugView = Integer.parseInt(args[++i]);
            else if ("--tp".equals(args[i]) && i + 1 < args.length) inputTeleportArg = args[++i];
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

        // GL context must be current BEFORE any GPU object (shader, VAO, texture) is created.
        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        GL.createCapabilities();
        glReady = true;
        System.out.println("[GL] " + glGetString(GL_RENDERER) + " | " + glGetString(GL_VERSION));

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
        renderer.init();
        renderer.smoothMode = smoothArg;
        world.smooth = smoothArg;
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
        // Phase 7: AgX filmic is the default tonemapper (0=Neutral, 1=ACES stay)
        renderer.toneMode = 2;
        if (debugView >= 0) { renderer.debugChannel = debugView % 8; System.out.println("[debug] view channel " + renderer.debugChannel); }
        hud = new Hud(renderer);
        hud.init();
        inv = new Inventory(hud);
        manager = new ChunkManager(world, renderer, rd, save, syncMeshArg);
        hand = new HandRenderer(renderer);
        MobRenderer mobRenderer = new MobRenderer();
        // Phase 5: Valkor renders as a posed boxmodel through the chunk shader
        // (Renderer.renderBoxmodelEntity) - the mob cube pass skips Kind.VALKOR
        mobRenderer.setBossPath(renderer, world);
        mobs = new MobManager(seed);
        entities = new EntityManager(world, seed);
        quests = new Quests(new Quests.Hooks() {
            public void grantXp(int amount) { player.grantXp(amount); }
            public void toast(String message) { state.toast(message); }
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
            state.toast("THE IRON COLOSSUS FALLS  +" + ic.xpReward + " XP");
        };

        input = new InputController(window, state, world, renderer, manager, hud, inv,
                console, mobs, journal, quests, entities, new InputController.Host() {
                    public void regenerate(long s) { Main.regenerate(s); }
                    public void quit() { glfwSetWindowShouldClose(window, true); }
                });
        menu = new Menu(hud, renderer, new Menu.Host() {
            public int radius() { return manager.radius(); }
            public void setRadius(int r) { manager.setRadius(r); state.toast("Render distance " + r); }
            public void setSmooth(boolean s) {
                renderer.smoothMode = s; world.smooth = s;
                for (bf.world.Chunk c : world.map.values()) c.markDirty();
                state.toast("Terrain: " + (s ? "SMOOTH" : "BLOCK"));
            }
            public boolean smooth() { return world.smooth; }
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
                entities.spawnFalling(x, y, z, blockId, placed, (e, bx, by, bz, fall) -> {
                    // impact damage: crush entities under the landing cell
                    bf.phys.Aabb cell = bf.phys.Aabb.block(bx, by, bz).grow(0.2, 0.6, 0.2);
                    double dmg = Math.min(14, 1.0 + fall * bf.entity.FallingBlockEntity.IMPACT_DMG_PER_BLOCK);
                    if (player.deathTick < 0 && cell.intersects(player.aabb()))
                        player.damage((int) Math.ceil(dmg), "Crushed by falling " + Blocks.name(e.blockId));
                    for (Mob m : mobs.mobs)
                        if (!m.dead && cell.intersects(m.aabb()))
                            m.hurt(dmg * 0.8, bx + 0.5, bz + 0.5, 6f);
                    renderer.particles.burst(world, bx, by, bz, e.blockId, 10);
                });
            }
            public void toast(String s) { state.toast(s); }
        });

        player = new Player(world);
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
            public int saveNow() {
                int n = save.saveAll(world, player, state.inventory, state.slot);
                if (n >= 0) state.lastSaveAt = glfwGetTime();
                return n;
            }
        });
        console.exec = cmd -> commands.dispatch(cmd);
        input.grab(true);
        System.out.println("STRATA - Engine Dev (Phase 3) | seed=" + seed + " rd=" + rd + " blocks=" + BlockRegistry.get().count()
                + " items=" + (bf.game.Tools.all().size() + ItemRegistry.get().explicitItems().size())
                + " recipes=" + Crafting.count()
                + " | save db: " + (save.available() ? "ready (" + save.savedChunkCount(seed) + " stored chunks)" : "unavailable"));
        System.out.println("WASD | Space jump | Q dodge (i-frames) | LEFT_SHIFT sprint (ALT too) | C sneak | X step-assist");
        System.out.println("M switch SURVIVAL/CREATIVE | LMB mine/attack | RMB place | MMB pick | E inventory + crafting | ESC menu | T console");
        System.out.println("F2 screenshot | F3 perf+debug overlay | F4 debug view | F10 terrain mode | Z rewind | H controls");
        System.out.println("R rotate held shape | G cycle shape form | L lantern | /locate /template /preset /perf commands");
        System.out.println("SURVIVAL: hearts + stamina + poise, timed mining (right tool!), block drops, tool durability, E = inventory + field crafting");
        System.out.println("CREATIVE: no hearts, invulnerable, flight (F), instant break, full catalog");
        System.out.println("/save /load /autosave <sec|off> - world persists in the local SQLite database");
        System.out.println("/scale <50|67|77|100> - internal render scale, FSR1 EASU + RCAS upscale to the window");
        System.out.println("/fx <damage|stun|blind|gloom> <0..1> - sensory post-FX QA  |  /darkout on|off - accessibility blind mode");
        System.out.println("falling sand & toppled trees; husks at night, cinders near lava, stalkers in the dark; the HUSK KING awaits quest 6");
        System.out.println("CRITS: jump on a mob while falling or strike mid-sprint 1.75x; staggered mobs take 1.5x RIPOSTE damage");

        final double STEP = 1.0 / 20.0;
        double last = glfwGetTime(), acc = 0, fpsT = 0;
        int frames = 0, fps = 0, totalFrames = 0;
        // Phase 9 telemetry: frame times (rolling avg + 1% low), TPS + tick ms
        double frameTimeAcc = 0; int frameTimeN = 0;
        double tickT = 0; int ticks = 0; long t0 = System.nanoTime();

        while (!glfwWindowShouldClose(window)) {
            // ---- Phase 9 CRASH-SAFE MAIN LOOP: any Throwable inside a frame is
            // logged to stderr + crash.log and the loop CONTINUES (a UI bug can
            // no longer silently close the whole game).
            try {
            glfwPollEvents();
            totalFrames++;
            if (shotAt > 0 && totalFrames >= shotAt) { input.screenshot(); System.out.println("[shot] saved after " + totalFrames + " frames"); break; }
            double now = glfwGetTime();
            double dt = Math.min(now - last, 0.25);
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
            while (acc >= STEP) {
                long tickNano0 = System.nanoTime();
                world.dayTime = (world.dayTime + STEP / 1200.0) % 1.0;
                journal.advance();
                boolean wasGround = player.onGround;
                double fallSpeed = player.vy;
                player.tick();
                world.tickFluid();
                world.tickGravity();
                world.structural.tick();          // Phase 3A: event-driven structural solver
                world.electrical.tick();          // Phase 4: event-driven electrical grid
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

                // night = sun below the horizon (dayTime 0.5..1.0)
                boolean night = Math.sin(world.dayTime * Math.PI * 2.0) < -0.06;
                mobs.update(world, player, night, state);
                entities.update(player, state.inventory, state);   // Phase 2B: drops + projectiles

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

                if (!wasGround && player.onGround && fallSpeed < -0.35) {
                    int under = world.getBlock((int) Math.floor(player.x), (int) Math.floor(player.y - 0.1), (int) Math.floor(player.z));
                    for (int i = 0; i < 6; i++) renderer.particles.dust(world, player.x, player.y, player.z, under);
                }
                if (player.inWater() && Math.abs(player.vy) > 0.05)
                    renderer.particles.splash(world, player.x, player.y + 0.9, player.z, 1);
                input.interact(active);

                // death + respawn
                if (player.deathTick >= 0 && state.respawnAt < 0) {
                    state.respawnAt = now + 2.5;
                    System.out.println("[death] " + player.lastDamageCause + " (xp " + player.xp + ")");
                }
                acc -= STEP;
                ticks++;
                tickT += System.nanoTime() - tickNano0;
            }

            if (state.respawnAt > 0 && glfwGetTime() >= state.respawnAt) {
                state.respawnAt = -1;
                player.revive(state.spawnX, state.spawnY, state.spawnZ);
                mobs.clear();
                manager.ensureSpawn();
                state.toast("Respawned - lost a little XP. The world keeps its scars.");
            }

            float alpha = (float) (acc / STEP);
            long tA = System.nanoTime();
            renderer.particles.update(world, (float) dt);
            manager.update(player.x, player.z);
            long tB = System.nanoTime();

            double ex = player.px + (player.x - player.px) * alpha;
            double ey = player.py + (player.y - player.py) * alpha + player.eyeH();
            double ez = player.pz + (player.z - player.pz) * alpha;
            double cp = Math.cos(player.pitch);
            input.hit = Raycast.cast(world, ex, ey, ez, Math.sin(player.yaw) * cp, -Math.sin(player.pitch),
                    -Math.cos(player.yaw) * cp, 5.0);
            if (world.smooth) {
                int[] sr = world.raycastSmooth(ex, ey, ez, Math.sin(player.yaw) * cp,
                        -Math.sin(player.pitch), -Math.cos(player.yaw) * cp, 6.0);
                if (sr != null) {
                    int sid = world.getBlock(sr[0], sr[1], sr[2]);
                    if (sid <= 0) sid = Blocks.STONE;
                    input.hit = new Raycast.Hit(sr[0], sr[1], sr[2], sr[3] - sr[0], sr[4] - sr[1], sr[5] - sr[2], sid);
                } else input.hit = null;
            }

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
            renderer.render(world, player, alpha, world.dayTime, width, height, input.hit, rd, state.inventory.heldId(state.slot),
                    !inv.open, mobRenderer, mobs.mobs, state.fx, entities.items, hand);
            long tC = System.nanoTime();
            if (state.hudOn) {
                hud.setStats(renderer);
                hud.setManagerAsync(!manager.syncMeshing);
                hud.setDropsLive(entities.itemCount());
                hud.gridTelemetry = state.visorMode == 1 ? world.electrical.telemetry() : "";
                hud.machineStatus = aimedMachineStatus(input.hit, world);
                hud.render(width, height, player, alpha, fps, state.debug, input.grabbed, world, state,
                        journal, state.rewinding, (float) state.rewindFrac, renderer.particles.live(), state.toast, quests, mobs.mobs.size(),
                        mobs.boss());
                hud.renderDamageNumbers(state, renderer.lastVp(), width, height);
            }
            if (inv.open) inv.render(width, height, state, player);
            if (menu.open) menu.render(width, height);
            if (hud.showControls) hud.renderControls(width, height, world, player);
            hud.renderConsole(console, width, height);
            long tD = System.nanoTime();
            if (totalFrames == 299)
                System.out.printf("[frame] pipeline=%.1fms render=%.1fms hud=%.1fms chunks=%d meshed=%d visible=%d drawn=%d hp=%d pos=%.2f,%.2f,%.2f pitch=%.2f under=%s%n",
                        (tB - tA) / 1e6, (tC - tB) / 1e6, (tD - tC) / 1e6,
                        world.map.size(), renderer.diagMeshed, renderer.diagVisible, renderer.chunksDrawn(), player.health, player.x, player.y, player.z, player.pitch, player.headUnder());
            if (totalFrames == 499) {
                for (Mob m : mobs.mobs)
                    System.out.printf("  %s pos=(%.1f,%.1f,%.1f) v=(%.2f,%.2f,%.2f) hp=%.0f/%.0f yaw=%.2f ground=%s dead=%s%n",
                            m.kind, m.x, m.y, m.z, m.vx, m.vy, m.vz, m.health, m.maxHealth, m.yaw, m.onGround, m.dead);
            }
            if (selftest) {
                bf.debug.SelfTest.fieldChecks(world);
                bf.debug.SelfTest.smoothChecks(world);
                bf.debug.SelfTest.run(renderer, hud, inv, width, height);
                glfwSetWindowShouldClose(window, true);
            }
            // autosave: only edited chunks + player meta are written (cheap WAL commit)
            if (save.available() && state.autosaveSec > 0 && now - state.lastSaveAt >= state.autosaveSec) {
                state.lastSaveAt = now;
                int n = save.saveAll(world, player, state.inventory, state.slot);
                if (n > 0) System.out.println("[save] autosaved " + n + " edited chunk(s)");
            }
            glfwSwapBuffers(window);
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

        // final flush: player + every modified chunk go to the local database
        if (save.available()) {
            int n = save.saveAll(world, player, state.inventory, state.slot);
            System.out.println("[save] session saved (" + n + " edited chunks)");
        }
        manager.shutdown();
        renderer.shutdown();
        save.close();
        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);
        glfwTerminate();
        GLFWErrorCallback cb = glfwSetErrorCallback(null);
        if (cb != null) cb.free();
    }

    // ------------------------------------------------------------------ save/load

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
            }
            for (bf.world.Chunk c : new java.util.ArrayList<>(world.map.values())) renderer.deleteChunk(c);
            world.map.clear();
            world.savedChunks = save.loadChunks(world.seed);
            journal.clear();
            mobs.clear();
            defeatedFoundries.clear();   // Phase 5: session-scoped foundry victories
            valkorSlamSeq = -1;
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
        valkorSlamSeq = -1;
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
