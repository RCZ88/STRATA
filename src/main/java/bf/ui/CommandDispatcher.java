package bf.ui;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.Blocks;
import bf.game.GameState;
import bf.gfx.Renderer;
import bf.ui.Console;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.World;

/**
 * STRATA Phase 1B: the console command table extracted from the old Main
 * god-class. Same keybinds and same command behavior as before, plus the
 * Phase 1 additions: /scale, /denoise, /sharp, /save, /load, /autosave.
 */
public final class CommandDispatcher {

    /** Orchestration only Main can fulfill. */
    public interface Host {
        void regenerate(long seed);
        void loadFromSave();
        int saveNow();          // returns chunks written, -1 on failure
        void setVsync(boolean on);   // Sprint 1: live glfwSwapInterval switch
        /** PHASE 1.1: persist the GPU preference (Windows registry write + sidecar) + toast. */
        void setGpuPref(bf.gfx.GpuPrefs.Pref pref);
    }

    private final GameState state;
    private final World world;
    private final Player player;
    private final Renderer renderer;
    private final ChunkManager manager;
    private final MobManager mobs;
    private final Console console;
    private final Host host;

    public CommandDispatcher(GameState state, World world, Player player, Renderer renderer,
                             ChunkManager manager, MobManager mobs, Console console, Host host) {
        this.state = state;
        this.world = world;
        this.player = player;
        this.renderer = renderer;
        this.manager = manager;
        this.mobs = mobs;
        this.console = console;
        this.host = host;
    }

    /** True when the id names a placeable structure (landmark or template). */
    boolean structureExists(String id) {
        String k = id == null ? "" : id.toLowerCase();
        for (String s : bf.game.EggRegistry.structureEggIds())
            if (s.equals(k)) return true;
        return false;
    }

    /**
     * PHASE 4: places a structure by id (the /place + blueprint-egg path).
     * Landmarks convert into TemplateManager templates (ghost + R-rotation +
     * 5-level /undo); templates select directly; anchors default to the
     * player position.
     */
    String placeStructure(String sid, int rotIdx, int[] pos) {
        bf.world.gen.StructureLoader sl = world.gen.landmarks;
        bf.world.TemplateManager tm = bf.world.TemplateManager.get();
        // templates first (player-saved + built-ins)
        for (var t : tm.all())
            if (t.key.equals(sid)) {
                tm.selected = t;
                tm.ghostRot = rotIdx & 3;
                return "selected template '" + sid + "' - RMB (creative) stamps at the cursor, R rotates, /undo reverts";
            }
        if (sl != null) {
            bf.world.gen.StructureLoader.Landmark l = sl.get(sid);
            if (l != null) {
                bf.world.TemplateManager.Template t = templateFromLandmark(l);
                tm.selected = t;
                tm.ghostRot = rotIdx & 3;
                if (pos != null) {
                    String res = tm.stampAt(world, pos[0], pos[1], pos[2]);
                    tm.selected = null;
                    return "placed landmark '" + sid + "' (" + res + ") - /undo reverts";
                }
                return "selected landmark '" + sid + "' (" + t.w + "x" + t.h + "x" + t.d
                        + ") - RMB (creative) stamps, R rotates, /undo reverts";
            }
        }
        return "unknown structure '" + sid + "' (autocomplete lists every id)";
    }

    /** Converts a StructureLoader landmark into a TemplateManager template
     *  (the ghost/stamp/undo pipeline works on templates). */
    private bf.world.TemplateManager.Template templateFromLandmark(bf.world.gen.StructureLoader.Landmark l) {
        bf.world.TemplateManager.Template t = new bf.world.TemplateManager.Template();
        t.key = l.key;
        t.name = l.key;
        t.w = l.w; t.h = l.h; t.d = l.d;
        for (int i = 0; i < l.count; i++)
            t.cells.add(new int[]{l.cellX[i], l.cellY[i], l.cellZ[i], l.matBlocks[l.cellMat[i]] & 0xFF,
                    ((l.cellForm[i] & 0x3F) | ((l.cellOrient[i] & 0x3F) << 6))});
        return t;
    }

    public void dispatch(String raw) {
        String s = raw.trim();
        if (s.startsWith("/")) s = s.substring(1);
        String[] a = s.split("\\s+");
        if (a.length == 0 || a[0].isEmpty()) return;
        try {
            switch (a[0].toLowerCase()) {
                case "help" -> {
                    console.say("/perf dump - write logs/perf_dump_<stamp>.log (F9 does the same)");
                    console.say("/gpu info - active adapter + shader binary cache + GPU preference");
                    console.say("/time day|night|noon|dawn|dusk|<0..1>");
                    console.say("/seed [n]   /tp <x> <y> <z>   /gamemode survival|creative");
                    console.say("/give <block|tool|item>   /tools (list tools)   /craft <key>   /clear");
                    console.say("/fx <damage|stun|blind|gloom> <0..1>  (sensory FX QA)");
                    console.say("/rt on|off  /gi off|low|high  /ssr on|off  /bloom on|off");
                    console.say("/fog on|off /rd <2..16>   /fov <55..110>  /biome");
                    console.say("/heal  /kill (respawn)  /mobs (census)  /boss (summon)");
                    console.say("/scale <50|67|77|100>   /denoise on|off   /sharp on|off");
                    console.say("/vsync on|off   /darkout on|off   /save   /load   /autosave <seconds|off>");
                    console.say("/visor <off|current|stress>   /stress (inspect block + fluid head)   /ruin <id|list>");
                    console.say("/tone neutral|aces   /power (grid telemetry)   /machine (target status)");
                    console.say("/breaker [reset] - grid breaker status / manual reset");
                }
                case "visor" -> {
                    // Phase 4: visor lens modes - off / CURRENT (electrical) / STRESS
                    int m = state.visorMode;
                    if (a.length < 2) m = (m + 1) % 3;
                    else m = switch (a[1].toLowerCase()) {
                        case "current", "electrical", "1" -> 1;
                        case "stress", "structural", "2" -> 2;
                        default -> 0;
                    };
                    state.visorMode = m;
                    renderer.visorLensMode = m;
                    console.say("visor lens -> " + switch (m) {
                        case 1 -> "CURRENT (electrical)";
                        case 2 -> "STRUCTURAL STRESS";
                        default -> "NORMAL";
                    });
                }
                case "tone" -> {
                    // Phase 4 Issue A: tonemapper select - PBR Neutral (default,
                    // hue-preserving), ACES (filmic reference), or Phase 7 AgX
                    // (filmic default). A/B/C toggle preserved.
                    renderer.toneMode = switch (a.length >= 2 ? a[1].toLowerCase() : "") {
                        case "aces" -> 1;
                        case "neutral", "pbr" -> 0;
                        case "agx", "filmic", "" -> 2;
                        default -> renderer.toneMode;
                    };
                    console.say("tonemapper -> " + switch (renderer.toneMode) {
                        case 1 -> "ACES (filmic reference)";
                        case 2 -> "AGX FILMIC (Phase 7 default)";
                        default -> "PBR NEUTRAL (hue-preserving)";
                    });
                }
                case "power" -> {
                    // Phase 4: electrical grid telemetry
                    console.say(world.electrical.telemetry());
                    console.say("grid cells: " + world.electrical.knownCells.size()
                            + "  machines: " + world.electrical.machineState.size()
                            + "  wattsPerHead=" + world.electrical.wattsPerHead
                            + "  lossPerHop=" + world.electrical.lossPerHop);
                }
                case "breaker" -> {
                    // Sprint 3A: manual grid breaker reset / status
                    if (a.length >= 2 && a[1].equalsIgnoreCase("reset")) {
                        boolean was = world.electrical.breakerTripped;
                        world.electrical.resetBreaker();
                        if (was) {
                            console.say("GRID BREAKER RESET - re-solving network");
                            state.audio.play(world, "breaker_reset", player.x, player.y, player.z);
                        } else console.say("breaker not tripped");
                    } else {
                        console.say(world.electrical.breakerTripped
                                ? "BREAKER TRIPPED (load shed)  |  streak " + world.electrical.brownoutStreak
                                    + "/" + bf.world.ElectricalSystem.BREAKER_TICKS + "  |  /breaker reset"
                                : "breaker nominal  |  brownout streak " + world.electrical.brownoutStreak
                                    + "/" + bf.world.ElectricalSystem.BREAKER_TICKS
                                    + "  (trips at ratio < " + bf.world.ElectricalSystem.BREAKER_RATIO + ")");
                    }
                }
                case "machine" -> {
                    // Phase 4: status of the machine being looked at
                    double mex = player.x, mey = player.y + player.eyeH(), mez = player.z;
                    double mcp = Math.cos(player.pitch);
                    double mdx = Math.sin(player.yaw) * mcp, mdy = -Math.sin(player.pitch), mdz = -Math.cos(player.yaw) * mcp;
                    int mx = (int) Math.floor(mex), my = (int) Math.floor(mey), mz = (int) Math.floor(mez);
                    int id2 = 0;
                    for (double t = 0.5; t <= 6.0; t += 0.25) {
                        int cx = (int) Math.floor(mex + mdx * t), cy = (int) Math.floor(mey + mdy * t), cz = (int) Math.floor(mez + mdz * t);
                        int b = world.getBlock(cx, cy, cz);
                        if (b > 0) { mx = cx; my = cy; mz = cz; id2 = b; break; }
                    }
                    if (!world.electrical.isGridBlock(id2)) { console.say("no machine in reach"); break; }
                    console.say("[" + mx + "," + my + "," + mz + "] " + Blocks.name(id2)
                            + "  load=" + world.electrical.powerAt(mx, my, mz)
                            + "  " + world.electrical.status(mx, my, mz));
                    console.say("grid: " + world.electrical.telemetry());
                }
                case "stress" -> {
                    // Phase 3A/3B QA: inspect the targeted block's structural state + fluid head
                    double ex = player.x, ey = player.y + player.eyeH(), ez = player.z;
                    double cp = Math.cos(player.pitch);
                    double dx = Math.sin(player.yaw) * cp, dy = -Math.sin(player.pitch), dz = -Math.cos(player.yaw) * cp;
                    int bx = (int) Math.floor(ex), by = (int) Math.floor(ey), bz = (int) Math.floor(ez);
                    int id = 0;
                    for (double t = 0.5; t <= 6.0; t += 0.25) {
                        int cx = (int) Math.floor(ex + dx * t), cy = (int) Math.floor(ey + dy * t), cz = (int) Math.floor(ez + dz * t);
                        int b = world.getBlock(cx, cy, cz);
                        if (b > 0) { bx = cx; by = cy; bz = cz; id = b; break; }
                    }
                    if (id <= 0) { console.say("no block in reach"); break; }
                    console.say("[" + bx + "," + by + "," + bz + "] " + world.structural.describe(bx, by, bz));
                    if (Blocks.liquid(id))
                        console.say("fluid: head pressure = " + world.getHeadPressure(bx, by, bz) + "  flow lvl = " + world.getFlowAt(bx, by, bz));
                    console.say("solver: revalidations=" + world.structural.revalidationCount()
                            + "  pendingCollapses=" + world.structural.pendingCollapses());
                }
                case "ruin" -> {
                    // Phase 3C QA: stamp a data-driven ruin at the player position
                    bf.world.gen.RuinGenerator rg = world.gen.ruins;
                    if (rg == null) { console.say("ruin engine not wired"); break; }
                    if (a.length < 2) {
                        console.say("ruins: " + rg.all().size() + " templates");
                        for (bf.world.gen.RuinGenerator.Template t : rg.all())
                            console.say("  " + t.id + " - " + t.name + " (" + t.tier + ", chance " + t.chance + ")");
                        break;
                    }
                    int px = (int) Math.floor(player.x), py = (int) Math.floor(player.y), pz = (int) Math.floor(player.z);
                    console.say(rg.spawnAt(a[1].toLowerCase(), px + 6, Math.max(bf.world.WorldGen.SEA + 2, py + 1), pz + 6));
                }
                case "stamp" -> {
                    // Phase 8 QA: stamp a loaded LANDMARK structure near the
                    // player (blast_hall_04 / habitat_theta_7 / hydro_substation)
                    bf.world.gen.StructureLoader sl = world.gen.landmarks;
                    if (sl == null) { console.say("structure loader not wired"); break; }
                    if (a.length < 2 || a[1].equalsIgnoreCase("list")) {
                        console.say("landmarks: " + sl.all().size() + " loaded");
                        for (bf.world.gen.StructureLoader.Landmark l : sl.all())
                            console.say("  " + l.key + " - " + l.w + "x" + l.h + "x" + l.d
                                    + " (" + l.count + " cells" + (l.procedural ? ", procedural" : "") + ")");
                        break;
                    }
                    int px = (int) Math.floor(player.x), py = (int) Math.floor(player.y), pz = (int) Math.floor(player.z);
                    console.say(sl.spawnAt(a[1].toLowerCase(), px + 8, Math.max(bf.world.WorldGen.SEA + 2, py + 1), pz + 8));
                }
                case "locate" -> {
                    // Phase 9: landmark locator - coordinates, cardinal direction,
                    // distance (searches the 5x5 surrounding landmark regions)
                    bf.world.gen.StructureLoader sl = world.gen.landmarks;
                    if (sl == null) { console.say("structure loader not wired"); break; }
                    if (a.length < 2) {
                        console.say("/locate <blast_hall_04|habitat_theta_7|hydro_substation>");
                        break;
                    }
                    String want = a[1].toLowerCase();
                    int px = (int) Math.floor(player.x), pz = (int) Math.floor(player.z);
                    int homeR = Math.floorDiv(px, bf.world.gen.StructureLoader.REGION * 16);
                    int homeRZ = Math.floorDiv(pz, bf.world.gen.StructureLoader.REGION * 16);
                    int foundX = Integer.MIN_VALUE, foundY = 0, foundZ = 0;
                    for (int drx = -2; drx <= 2 && foundX == Integer.MIN_VALUE; drx++)
                        for (int drz = -2; drz <= 2 && foundX == Integer.MIN_VALUE; drz++) {
                            // the placement logic lives private; probe by re-running the
                            // deterministic decision through the loader's own finder
                            int[] at = sl.locateNear(want, homeR + drx, homeRZ + drz);
                            if (at != null) { foundX = at[0]; foundY = at[1]; foundZ = at[2]; }
                        }
                    if (foundX == Integer.MIN_VALUE) { console.say(want + " not found within ~5 regions"); break; }
                    int dx = foundX - px, dz = foundZ - pz;
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    String dir = Math.abs(dx) < 8 && Math.abs(dz) < 8 ? "HERE"
                            : Math.abs(dx) > Math.abs(dz)
                            ? (dx > 0 ? "EAST" : "WEST") : (dz > 0 ? "SOUTH" : "NORTH");
                    console.say(want + " at " + foundX + "," + foundY + "," + foundZ
                            + " - " + Math.round(dist) + "m " + dir + " (follow the compass marker)");
                }
                case "perf" -> {
                    // PART 1: /perf dump writes the full ring + phase + thread
                    // stack to logs/perf_dump_<stamp>.log (F9 does the same).
                    if (a.length >= 2 && a[1].equalsIgnoreCase("dump")) {
                        bf.debug.PerfLogger lg = bf.game.InputController.perfDump;
                        if (lg != null) console.say(lg.dump());
                        else console.say("perf logger is not running");
                    } else {
                        // Phase 9: F3 performance overlay toggle
                        state.debug = a.length < 2 || a[1].equalsIgnoreCase("on");
                        console.say("perf overlay (F3) " + (state.debug ? "ON" : "OFF")
                                + " - FPS/TPS/RAM/GPU/VRAM + pass breakdown (see /perf dump)");
                    }
                }
                case "preset" -> {
                    // Phase 9: graphics quality presets
                    bf.gfx.Settings q = bf.gfx.Settings.get();
                    if (a.length < 2) {
                        console.say("preset: " + q.presetName + "  (/preset low|medium|high|ultra)");
                        break;
                    }
                    q.applyPreset(a[1].toLowerCase());
                    console.say("graphics preset -> " + q.presetName.toUpperCase()
                            + " (rtgi " + q.bool("rtgi") + ", pom " + q.bool("pom") + ", ssr " + q.bool("ssr")
                            + ", shadows " + q.bool("shadows") + ", scale " + q.scalePct() + "%)");
                }
                case "pom" -> {
                    renderer.pom = a.length < 2 || a[1].equalsIgnoreCase("on");
                    bf.gfx.Settings.get().set("pom", renderer.pom);
                    console.say("POM parallax " + (renderer.pom ? "ON" : "OFF"));
                }
                case "gpu" -> {
                    // PHASE 1.1: adapter diagnostics + the GPU preference lever
                    // (renderer null-safe: the headless command tests pass null)
                    if (renderer == null) { console.say("GPU: no GL context on this run (headless)"); break; }
                    console.say("GPU VENDOR   " + renderer.glVendor);
                    console.say("GPU RENDERER " + renderer.gpuName);
                    console.say("GL VERSION   " + renderer.glVersion);
                    console.say("VRAM         " + (renderer.vramTotalMb > 0
                            ? renderer.vramUsedMb + "/" + renderer.vramTotalMb + " MB" : "N/A"));
                    console.say("PREF (next launch) " + bf.gfx.GpuPrefs.label(bf.gfx.GpuPrefs.load())
                            + "  - Settings > Graphics > PREFERRED GPU, or /gpu <default|power|performance>");
                    if (bf.gfx.GpuPrefs.looksIntegrated(renderer.gpuName)) {
                        console.say("[!] INTEGRATED ADAPTER ACTIVE - " + bf.gfx.GpuPrefs.bannerText(renderer.gpuName));
                    }
                    console.say(bf.gfx.ShaderCache.telemetry());
                    if (a.length >= 2 && !a[1].equalsIgnoreCase("info")) {
                        switch (a[1].toLowerCase()) {
                            case "default", "0" -> host.setGpuPref(bf.gfx.GpuPrefs.Pref.SYSTEM_DEFAULT);
                            case "power", "powersaving", "1" -> host.setGpuPref(bf.gfx.GpuPrefs.Pref.POWER_SAVING);
                            case "performance", "high", "2" -> host.setGpuPref(bf.gfx.GpuPrefs.Pref.HIGH_PERFORMANCE);
                            default -> { console.say("/gpu <default|power|performance>"); break; }
                        }
                    }
                }
                case "vsync" -> {
                    // Sprint 1: persisted vsync toggle (default ON - the boot
                    // gates were calibrated with it). /vsync off unlocks the
                    // render rate from the display refresh; the 20 TPS fixed
                    // step is untouched.
                    boolean on = a.length < 2 || a[1].equalsIgnoreCase("on") || a[1].equalsIgnoreCase("1");
                    if (a.length >= 2 && !on && !a[1].equalsIgnoreCase("off") && !a[1].equalsIgnoreCase("0")) {
                        console.say("/vsync on|off");
                        break;
                    }
                    bf.gfx.Settings.get().set("vsync", on);
                    host.setVsync(on);
                    console.say("vsync " + (on ? "ON (glfwSwapInterval 1)" : "OFF (glfwSwapInterval 0 - unlocked render rate)")
                            + " - persisted, 20 TPS sim unchanged");
                }
                case "template" -> {
                    // Phase 9: machine/area template manager
                    console.say(bf.world.TemplateManager.get().command(a, world, player, state));
                }
                case "lantern" -> {
                    // Phase 8: player-carried lantern toggle (off-hand light,
                    // feeds Binding-1 + the gloom_stalker flinch threshold)
                    if (a.length < 2) {
                        console.say("lantern is " + (player.lanternOn ? "ON" : "OFF") + "  (/lantern on|off, or the L key)");
                        break;
                    }
                    player.lanternOn = a[1].equalsIgnoreCase("on") || a[1].equalsIgnoreCase("1");
                    console.say(player.lanternOn ? "Lantern lit" : "Lantern shuttered");
                }
                case "keybind" -> {
                    // Phase 8: keybind config layer (Linux Ctrl+Space fix)
                    if (a.length < 2 || a[1].equalsIgnoreCase("list")) {
                        console.say("keybinds (Linux note: sprint also holds LEFT_ALT so Ctrl+Space IME users never need Ctrl):");
                        for (var e : bf.game.Keybinds.all().entrySet())
                            console.say("  " + e.getKey() + " -> GLFW#" + e.getValue() + " (" + bf.game.Keybinds.nameOf(e.getValue()) + ")");
                        console.say("/keybind <action> <KEY_NAME> to remap (e.g. /keybind sprint R)");
                        break;
                    }
                    if (a.length < 3) { console.say("/keybind <action> <KEY_NAME>  (actions: jump sneak sprint sprintAlt dodge lantern)"); break; }
                    if (bf.game.Keybinds.remap(a[1].toLowerCase(), a[2].toUpperCase()))
                        console.say("keybind '" + a[1] + "' -> GLFW#" + bf.game.Keybinds.key(a[1].toLowerCase()) + " (saved to keybinds.json)");
                    else
                        console.say("unknown action or key name");
                }
                case "difficulty" -> {
                    // Phase 8: difficulty selector (governs the boss locator)
                    if (a.length < 2) {
                        console.say("difficulty: " + GameState.DIFFICULTY_NAMES[GameState.difficulty]
                                + "  (boss locator " + (GameState.difficulty < 2 ? "ENABLED" : "DISABLED") + ")");
                        console.say("/difficulty calm|standard|harsh");
                        break;
                    }
                    String d = a[1].toLowerCase();
                    GameState.difficulty = switch (d) {
                        case "calm", "0" -> 0;
                        case "harsh", "2" -> 2;
                        default -> 1;
                    };
                    console.say("difficulty set to " + GameState.DIFFICULTY_NAMES[GameState.difficulty]
                            + "  (boss locator " + (GameState.difficulty < 2 ? "ENABLED" : "DISABLED") + ")");
                }
                case "sounddebug" -> {
                    // Phase 8: voxel acoustics overlay (occlusion + reverb + bus state)
                    for (String line : state.audio.debugLines(world))
                        console.say(line);
                }
                case "creative" -> {
                    // Phase 8: browsable Creative catalog (blocks, mobs,
                    // stamps, lighting toggles) - the command palette companion
                    // to the in-game Guide (ESC -> GUIDE / CODEX)
                    console.say("STRATA CREATIVE CATALOG  (mode: " + player.mode + ")");
                    console.say("blocks: " + Blocks.COUNT + " registered");
                    console.say("structures: /stamp " + (world.gen.landmarks == null ? "n/a" :
                            String.join(" ", world.gen.landmarks.all().stream().map(l -> l.key).toList())));
                    console.say("mobs: husk grazer cinder stalker husk_king valkor gloom_stalker iron_colossus feral_automaton critter");
                    console.say("boss: /boss summons the Husk King; colossus rises at blast-hall arenas");
                    console.say("lighting toggles: /rt /gi /csm /taa /gtao /adapt /ssr /bloom /tone");
                    console.say("time presets: /time 0.05 dawn  0.30 noon  0.55 dusk  0.75 midnight");
                    console.say("give anything: /give <itemKey> <count>  (e.g. /give potion_enhanced 3)");
                }
                case "fx" -> {
                    // Phase 2A sensory FX QA: /fx <damage|stun|blind|gloom> <0..1>
                    if (a.length < 2) {
                        console.say("/fx <damage|stun|blind|gloom> <0..1>");
                        break;
                    }
                    float v = a.length >= 3 ? Math.clamp(Float.parseFloat(a[2]), 0f, 1f) : 1.0f;
                    switch (a[1].toLowerCase()) {
                        case "damage" -> {
                            state.fx.damage = v;
                            state.fx.onDamaged(player.x + (float) Math.sin(player.yaw + Math.PI) * 2, player.z, player.x, player.z);
                            state.fx.damage = v;   // pin the requested intensity
                            console.say("damage fx -> " + v);
                        }
                        case "stun" -> { state.fx.applyStun(v); console.say("stun fx -> " + v); }
                        case "blind" -> { state.fx.applyBlind(v); console.say("blind fx -> " + v); }
                        case "gloom" -> { state.fx.gloom = Math.clamp(v, 0f, 1f); console.say("gloom density -> " + v); }
                        default -> console.say("unknown fx channel: " + a[1]);
                    }
                }
                case "craft" -> {
                    if (a.length < 2) { console.say("/craft <recipe_key>"); break; }
                    String key = a[1].toLowerCase();
                    for (bf.game.Crafting.Recipe r : bf.game.Crafting.all()) {
                        if (r.outKey.equals(key)) {
                            boolean ok = bf.game.Crafting.craft(state.inventory, r);
                            console.say(ok ? "crafted " + key : "missing ingredients (or inventory full)");
                            return;
                        }
                    }
                    console.say("unknown recipe: " + key);
                }
                case "tools" -> {
                    for (bf.game.Tools.Def d : bf.game.Tools.all())
                        console.say(d.key + " - " + d.name + " (speed x" + (int) d.speed + ", atk +" + d.attack + ")");
                }
                case "canvas" -> {
                    // G5.5c: the CREATIVE BUILDER CANVAS - a flattened 48x48 m
                    // sandbox around the player with live stratum palette
                    // switching + structure-stamp export.
                    int R = 24;   // half-extent (48 m canvas)
                    int pcx = (int) Math.floor(player.x), pcy = (int) Math.floor(player.y), pcz = (int) Math.floor(player.z);
                    String sub = a.length >= 2 ? a[1].toLowerCase() : "";
                    if (sub.equals("palette")) {
                        int st = 1;
                        if (a.length >= 3) {
                            try { st = Integer.parseInt(a[2].replace("s", "").replace("S", "")); } catch (NumberFormatException e) { st = -1; }
                        }
                        if (st < 1 || st > 5) { console.say("/canvas palette <1|2|3|4|5>  (S1 moss, S2 basalt, S3 seabed, S4 ceramic, S5 rift)"); break; }
                        int cap = switch (st) {
                            case 1 -> Blocks.MOSS_CONCRETE_DECK;
                            case 2 -> Blocks.QUARRY_BASALT_BENCH;
                            case 3 -> Blocks.ABYSSAL_SEABED_ROCK;
                            case 4 -> Blocks.SPIRE_CERAMIC_SLAB;
                            default -> Blocks.RIFT_SHEAR_ROCK;
                        };
                        int painted = 0;
                        int deckY = (int) Math.floor(player.y - 0.5);   // the block under the feet
                        for (int x = pcx - R; x <= pcx + R; x++)
                            for (int z = pcz - R; z <= pcz + R; z++) {
                                if (world.getBlock(x, deckY, z) != 0 || world.getBlock(x, deckY - 1, z) != 0) {
                                    world.setBlock(x, deckY, z, cap, false); painted++;
                                }
                            }
                        console.say("canvas palette -> S" + st + " (" + painted + " deck cells repainted at y=" + deckY + ")");
                        break;
                    }
                    if (sub.equals("export")) {
                        String name = a.length >= 3 ? a[2].replaceAll("[^a-z0-9_-]", "") : "canvas_patch";
                        int[][] cells = new int[(2 * R + 1) * (2 * R + 1)][3];
                        int n = 0;
                        for (int x = pcx - R; x <= pcx + R; x++)
                            for (int z = pcz - R; z <= pcz + R; z++) {
                                int id = world.getBlock(x, pcy, z);
                                if (id > 0) cells[n++] = new int[]{x - pcx + R, 0, z - pcz + R, id};
                            }
                        try {
                            StringBuilder sb = new StringBuilder("{\"format\":\"strata.canvas.v1\",\"origin\":["
                                    + pcx + "," + pcy + "," + pcz + "],\"half\":" + R + ",\"cells\":[");
                            for (int i = 0; i < n; i++) {
                                if (i > 0) sb.append(',');
                                sb.append('[').append(cells[i][0]).append(',').append(cells[i][1]).append(',')
                                        .append(cells[i][2]).append(',').append(cells[i][3]).append(']');
                            }
                            sb.append("]}");
                            java.nio.file.Path out = java.nio.file.Path.of("templates", name + ".json");
                            java.nio.file.Files.createDirectories(out.getParent());
                            java.nio.file.Files.writeString(out, sb.toString());
                            console.say("canvas export -> templates/" + name + ".json (" + n + " cells, origin " + pcx + "," + pcy + "," + pcz + ")");
                        } catch (Exception e) { console.say("export failed: " + e); }
                        break;
                    }
                    // default: FLATTEN the canvas (creative sandbox deck at the
                    // block under the player's feet, with support columns so the
                    // deck never floats over a cliff)
                    int cleared = 0;
                    int deckY = (int) Math.floor(player.y - 0.5);
                    for (int x = pcx - R; x <= pcx + R; x++)
                        for (int z = pcz - R; z <= pcz + R; z++) {
                            // clear the air above the deck (headroom 10)
                            for (int y = deckY + 1; y <= Math.min(Chunk.SY - 2, deckY + 10); y++)
                                if (world.getBlock(x, y, z) != 0) { world.setBlock(x, y, z, 0, false); cleared++; }
                            // the deck cell + grounded support column down to terrain
                            world.setBlock(x, deckY, z, Blocks.MOSS_CONCRETE_DECK, false);
                            for (int y = deckY - 1; y >= 2; y--) {
                                if (world.getBlock(x, y, z) != 0) break;   // met ground
                                world.setBlock(x, y, z, Blocks.MOSS_CONCRETE_DECK, false);
                            }
                        }
                    if (!player.isCreative()) { player.setMode(Player.Mode.CREATIVE); bf.game.GameSettings.setAndApply("gamemode", true); }
                    console.say("canvas -> 49x49 m deck at y=" + deckY + " (" + cleared + " cells cleared) - /canvas palette <1-5>, /canvas export <name>");
                }
                case "time" -> {
                    // G5.1: /time [set] <day|noon|dusk|night|midnight|0..24000> and
                    // /time add <ticks>. Ticks map 24000 -> a full day cycle (dayTime 0..1).
                    // Sun angle / sky / fog uniforms recompute every frame from
                    // world.dayTime (live read in Renderer.render), so the change
                    // is visible the SAME frame; the ambient skylight sweep is
                    // queued under lightLock through World.enqueueRelight.
                    if (a.length < 2) { console.say(String.format("dayTime = %.3f (tick %d)", world.dayTime, (int) Math.round(world.dayTime * 24000))); break; }
                    java.util.function.Function<String, Double> parseTicksOrName = specIn -> {
                        switch (specIn.toLowerCase()) {
                            case "day", "dawn" -> { return Double.valueOf(0.00); }
                            case "noon" -> { return Double.valueOf(0.25); }
                            case "dusk" -> { return Double.valueOf(0.50); }
                            case "night" -> { return Double.valueOf(0.75); }
                            case "midnight" -> { return Double.valueOf(0.50); }   // midnight = half a cycle from dawn
                            default -> {
                                try {
                                    double ticks = Double.parseDouble(specIn);
                                    if (ticks >= 0 && ticks <= 24000) return Double.valueOf(ticks / 24000.0);
                                } catch (NumberFormatException ignored) { }
                                return null;
                            }
                        }
                    };
                    String spec = a[1];
                    boolean add = a.length >= 2 && a[1].equalsIgnoreCase("add");
                    if (add && a.length >= 3) spec = a[2];
                    else if (a.length >= 3 && a[1].equalsIgnoreCase("set")) spec = a[2];
                    else if (a.length >= 3) spec = a[2];   // "/time 1400"-style legacy stays
                    double v = parseTicksOrName.apply(spec) == null ? Double.NaN : parseTicksOrName.apply(spec);
                    if (Double.isNaN(v)) { console.say("/time set <day|noon|dusk|night|midnight|0..24000>   /time add <ticks>"); break; }
                    world.dayTime = add ? ((world.dayTime + v) % 1.0) : v;
                    // wake the sky-light sweep around the player (synchronized lightLock inside)
                    int px = (int) Math.floor(player.x), pz = (int) Math.floor(player.z);
                    for (int dx = -8; dx <= 8; dx += 4)
                        for (int dz = -8; dz <= 8; dz += 4)
                            world.enqueueRelight(px + dx, (int) Math.ceil(player.y) + 12, pz + dz);
                    console.say(String.format("time -> %.3f (tick %d)", world.dayTime, (int) Math.round(world.dayTime * 24000)));
                }
                case "seed" -> {
                    if (a.length < 2) { console.say("seed = " + world.seed); break; }
                    host.regenerate(Long.parseLong(a[1]));
                }
                case "tp" -> {
                    // PHASE 4 / G4.5: /tp landmark <id> - generate + STAMP the
                    // full landmark FIRST (terrain grading, foundations,
                    // fixtures, architectural lighting all ride the chunk
                    // pipeline), THEN place the player on a VERIFIED SAFE
                    // ARRIVAL DECK: solid floor below, two air cells at the
                    // body, never liquid - even if that means carving a small
                    // landing pocket. No more teleporting into raw terrain.
                    // G5.5c: /tp stratum <1|2|3|4> - rides the G4.5 ensureAreaLIT +
                    // safeArrivalDeck pipeline so every region is reachable
                    // immediately (no 900-2100 m foot trek).
                    if (a.length >= 3 && a[1].equalsIgnoreCase("stratum")) {
                        int want;
                        try { want = Integer.parseInt(a[2]); } catch (NumberFormatException e) { want = -1; }
                        if (want < 1 || want > 4) { console.say("/tp stratum <1|2|3|4>"); break; }
                        // deterministic stratum sample point (the StrataLayout ring bands)
                        int radius = want == 1 ? 200 : want == 2 ? 1100 : want == 3 ? 1500 : 2200;
                        int tx = (int) (radius * 0.9), tz = (int) (radius * 0.44);
                        manager.ensureAreaLIT(tx + 4, tz + 4);
                        double[] deck = safeArrivalDeck(tx, tz, 90);
                        player.setPosition(deck[0], deck[1], deck[2]);
                        player.vx = player.vy = player.vz = 0;
                        int got = world.gen.getStratumAt(tx, tz);
                        console.say("tp -> STRATUM " + want + " (sample " + tx + "," + (int) deck[1] + "," + tz
                                + ", region reads S" + got + (got == want ? "" : " - ring offset, walk outward")
                                + ", arrival deck safe)");
                        break;
                    }
                    if (a.length >= 3 && a[1].equalsIgnoreCase("landmark")) {
                        bf.world.gen.StructureLoader sl = world.gen.landmarks;
                        if (sl == null) { console.say("structure loader not wired"); break; }
                        String want = a[2].toLowerCase();
                        int px = (int) Math.floor(player.x), pz = (int) Math.floor(player.z);
                        int homeR = Math.floorDiv(px, bf.world.gen.StructureLoader.REGION * 16);
                        int homeRZ = Math.floorDiv(pz, bf.world.gen.StructureLoader.REGION * 16);
                        int[] found = null;
                        for (int drx = -2; drx <= 2 && found == null; drx++)
                            for (int drz = -2; drz <= 2 && found == null; drz++) {
                                int[] at = sl.locateNear(want, homeR + drx, homeRZ + drz);
                                if (at != null) found = at;
                            }
                        if (found == null) { console.say(want + " not found within ~5 regions"); break; }
                        long stampsBefore = sl.stampCount();
                        // 1. force the destination + surroundings through the
                        //    full generation pipeline (this STAMPS the landmark
                        //    with foundations + fixtures + lighting)
                        manager.ensureAreaLIT(found[0] + 4, found[2] + 4);
                        boolean stampedHere = sl.stampCount() > stampsBefore;
                        // 2. find the safe arrival deck near the anchor
                        bf.world.gen.StructureLoader.Landmark lm = sl.get(want);
                        int deckX = found[0] + (lm != null ? lm.w / 2 : 2);
                        int deckZ = found[2] + (lm != null ? lm.d / 2 : 2);
                        double[] deck = safeArrivalDeck(deckX, deckZ, found[1]);
                        // 3. place the player on it
                        player.setPosition(deck[0], deck[1], deck[2]);
                        player.vx = player.vy = player.vz = 0;
                        console.say("tp -> " + want + " at " + found[0] + "," + found[1] + "," + found[2]
                                + " (arrival deck " + (int) deck[0] + "," + (int) deck[1] + "," + (int) deck[2]
                                + (stampedHere ? ", structure stamped" : ", pre-stamped") + ")");
                        break;
                    }
                    if (a.length < 4) { console.say("/tp <x> <y> <z>   or   /tp landmark <landmark_id>"); break; }
                    player.setPosition(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
                    console.say("tp -> " + a[1] + " " + a[2] + " " + a[3]);
                }
                case "fly" -> {
                    if (player.isSurvival()) {
                        console.say("Flight requires CREATIVE mode (M to switch)");
                        break;
                    }
                    player.flying = a.length < 2 || a[1].equalsIgnoreCase("on");
                    player.vy = 0;
                    console.say("fly " + (player.flying ? "ON" : "OFF"));
                }
                case "gamemode", "gm" -> {
                    Player.Mode m = a.length < 2 ? null : switch (a[1].toLowerCase()) {
                        case "survival", "s", "0" -> Player.Mode.SURVIVAL;
                        case "creative", "c", "1" -> Player.Mode.CREATIVE;
                        default -> null;
                    };
                    if (m == null) { console.say("/gamemode survival|creative|s|c|0|1"); break; }
                    // G5.1: the command runs the EXACT same mutation the Settings
                    // UI uses (player.setMode) and additionally funnels through
                    // GameSettings.setAndApply so the mode persists across
                    // restarts. Live wiring in Main re-asserts the same call.
                    player.setMode(m);
                    bf.game.GameSettings.setAndApply("gamemode", m == Player.Mode.CREATIVE);
                    console.say("mode -> " + m + " [applied+saved]");
                    state.toast(m == Player.Mode.CREATIVE ? "CREATIVE MODE" : "SURVIVAL MODE");
                }
                case "give" -> {
                    // PHASE 4: /give egg <mob|boss|structure> <id> - the spawn eggs
                    if (a.length >= 3 && a[1].equalsIgnoreCase("egg")) {
                        String kind = a[2].toLowerCase();
                        String target = a.length >= 4 ? a[3].toLowerCase() : "";
                        String eggKey = null;
                        switch (kind) {
                            case "mob" -> { if (MobManager.resolveMobId(target) != null) eggKey = bf.game.EggRegistry.eggKey(bf.game.EggRegistry.Kind.MOB, target); }
                            case "boss" -> { if (MobManager.resolveBossId(target) != null) eggKey = bf.game.EggRegistry.eggKey(bf.game.EggRegistry.Kind.BOSS, target); }
                            case "structure" -> { if (structureExists(target)) eggKey = bf.game.EggRegistry.eggKey(bf.game.EggRegistry.Kind.STRUCTURE, target); }
                            default -> { console.say("/give egg <mob|boss|structure> <id>"); break; }
                        }
                        if (eggKey != null) {
                            int eggId = bf.game.ItemRegistry.get().resolve(eggKey);
                            if (eggId > 0) {
                                int left = state.inventory.add(eggId, 1);
                                console.say("gave " + bf.game.ItemRegistry.get().name(eggId)
                                        + " - right-click a surface: "
                                        + (kind.equals("structure") ? "ghost preview, R rotates, RMB stamps, /undo"
                                        : "spawns facing you"));
                            } else {
                                console.say("egg item not registered: " + eggKey);
                            }
                        } else {
                            console.say("unknown " + kind + " id '" + target + "' (autocomplete lists every valid id)");
                        }
                        break;
                    }
                    if (a.length < 2) { console.say("/give <block_key | tool_key | item_key>  or  /give egg <mob|boss|structure> <id>"); break; }
                    int n = a.length >= 3 ? Math.max(1, Integer.parseInt(a[2])) : 1;
                    int id = bf.game.ItemRegistry.get().resolve(a[1]);
                    if (id <= 0) { console.say("unknown key: " + a[1]); break; }
                    int left = state.inventory.add(id, n);
                    console.say("gave " + bf.game.ItemRegistry.get().name(id) + " x" + (n - left)
                            + (left > 0 ? " (" + left + " lost - inventory full)" : ""));
                }
                case "clear" -> console.clear();
                case "rt" -> { renderer.rtx.shadows = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("CSM shadows " + (renderer.rtx.shadows ? "ON" : "OFF")); }
                // ---- Phase 7: lighting pipeline toggles ----
                case "csm" -> { renderer.rtx.shadows = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("CSM shadows " + (renderer.rtx.shadows ? "ON (3 cascades)" : "OFF")); }
                case "taa" -> { renderer.rtx.taa = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("TAA " + (renderer.rtx.taa ? "ON" : "OFF")); }
                case "gtao" -> { renderer.rtx.gtao = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("GTAO " + (renderer.rtx.gtao ? "ON" : "OFF")); }
                case "adapt" -> { renderer.rtx.eyeAdapt = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("eye adaptation " + (renderer.rtx.eyeAdapt ? "ON" : "OFF")); }
                case "gi" -> {
                    if (a.length >= 2) {
                        renderer.rtx.gi = switch (a[1].toLowerCase()) {
                            case "off", "0" -> 0;
                            case "low", "1" -> 1;
                            case "high", "2" -> 2;
                            default -> renderer.rtx.gi;
                        };
                    }
                    console.say("GI " + (renderer.rtx.gi == 0 ? "OFF" : renderer.rtx.gi == 1 ? "LOW" : "HIGH"));
                }
                case "ssr" -> { renderer.rtx.ssr = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("SSR " + renderer.rtx.ssr); }
                case "bloom" -> { renderer.rtx.bloom = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("Bloom " + renderer.rtx.bloom); }
                case "fog" -> { renderer.rtx.fog = a.length < 2 || a[1].equalsIgnoreCase("on"); console.say("Fog " + renderer.rtx.fog); }
                case "denoise" -> {
                    renderer.rtx.denoise = a.length < 2 || a[1].equalsIgnoreCase("on");
                    console.say("RT denoiser " + (renderer.rtx.denoise ? "ON" : "OFF"));
                }
                case "sharp" -> {
                    renderer.rtx.sharpen = a.length < 2 || a[1].equalsIgnoreCase("on");
                    console.say("RCAS sharpening " + (renderer.rtx.sharpen ? "ON" : "OFF"));
                }
                case "darkout" -> {
                    renderer.rtx.darkOut = a.length < 2 || a[1].equalsIgnoreCase("on");
                    console.say("dark-out blindness " + (renderer.rtx.darkOut ? "ON" : "OFF"));
                }
                case "scale" -> {
                    if (a.length < 2) { console.say("render scale = " + renderer.effectiveScale() + "%"); break; }
                    try {
                        int v = Integer.parseInt(a[1].replace("%", ""));
                        int clamped = Math.clamp(v, 25, 100);
                        // snap to the sanctioned FSR1 stops when close to one
                        for (int s2 : new int[]{50, 67, 77, 100}) if (Math.abs(s2 - clamped) <= 2) clamped = s2;
                        renderer.rtx.renderScale = clamped;
                        renderer.requestResize();
                        console.say("render scale -> " + clamped + "% (FSR1 EASU upscale + RCAS)");
                    } catch (NumberFormatException nfe) {
                        console.say("/scale <50|67|77|100>");
                    }
                }
                case "save" -> {
                    int n = host.saveNow();
                    console.say(n >= 0 ? "saved " + n + " edited chunk(s) + player state to the local database"
                            : "save failed: " + "database unavailable");
                }
                case "load" -> {
                    host.loadFromSave();
                }
                case "autosave" -> {
                    if (a.length < 2 || a[1].equalsIgnoreCase("off") || a[1].equals("0")) {
                        state.autosaveSec = 0;
                        console.say("autosave OFF");
                    } else {
                        int sec = Math.clamp(Integer.parseInt(a[1]), 5, 3600);
                        state.autosaveSec = sec;
                        console.say("autosave every " + sec + "s");
                    }
                }
                case "rd" -> {
                    int r = Math.clamp(Integer.parseInt(a[1]), 2, 16);
                    manager.setRadius(r);
                    console.say("render distance " + r);
                }
                case "fov" -> { renderer.rtx.fov = Math.clamp(Integer.parseInt(a[1]), 55, 110); console.say("fov " + renderer.rtx.fov); }
                case "biome" -> {
                    int bx = (int) Math.floor(player.x), bz = (int) Math.floor(player.z);
                    console.say("biome: " + bf.world.WorldGen.name(world.gen.biomeAt(bx, bz)));
                }
                case "heal" -> {
                    player.health = Player.MAX_HEALTH;
                    console.say("healed");
                }
                case "kill" -> {
                    player.damage(1000, "You chose to fall");
                }
                case "mobs" -> {
                    console.say("mobs alive: " + mobs.mobs.size()
                            + " (husks " + mobs.count(Mob.Kind.HUSK) + ", grazers " + mobs.count(Mob.Kind.GRAZER)
                            + ", cinders " + mobs.count(Mob.Kind.CINDER) + ", stalkers " + mobs.count(Mob.Kind.STALKER)
                            + ", king " + mobs.count(Mob.Kind.HUSK_KING) + ")");
                }
                case "spawn" -> {
                    // PHASE 4: /spawn mob <id> [count] [x y z] | /spawn boss <id> [x y z]
                    if (a.length < 3 || !a[1].equalsIgnoreCase("mob") && !a[1].equalsIgnoreCase("boss")) {
                        console.say("/spawn mob <mob_id> [count] [x y z]   |   /spawn boss <boss_id> [x y z]");
                        break;
                    }
                    double sx = a.length >= 5 ? Double.parseDouble(a[a.length - 3]) : player.x;
                    double sy = a.length >= 5 ? Double.parseDouble(a[a.length - 2]) : player.y + 0.02;
                    double sz = a.length >= 5 ? Double.parseDouble(a[a.length - 1]) : player.z;
                    if (a[1].equalsIgnoreCase("mob")) {
                        int count = a.length >= 4 && a.length < 5 ? Math.max(1, Integer.parseInt(a[3])) : 1;
                        // [id] [count] [x y z] form: count sits at a[3] when xyz follow
                        if (a.length >= 7) count = Math.max(1, Integer.parseInt(a[3]));
                        int n = Math.min(64, count);
                        for (int i = 0; i < n; i++) {
                            double jx = sx + (n > 1 ? (mobs.hashCode() % 7) - 3 + i * 0.4 : 0);
                            Mob m = mobs.spawnMobById(a[2], world, jx, sy, sz);
                            if (m == null) break;
                        }
                        console.say("spawned " + n + "x " + a[2].toLowerCase());
                    } else {
                        Mob boss = mobs.spawnBossById(a[2], world, sx, sy, sz);
                        if (boss != null) {
                            state.bossRisen = true;
                            console.say("boss " + boss.kind + " rises (see the HUD locator - the bearing arrow under the boss bar)");
                        }
                    }
                }
                case "place" -> {
                    // PHASE 4: /place structure <id> [rot 0|90|180|270] [x y z]
                    //           /place block <id> [x y z]
                    if (a.length < 3) { console.say("/place structure <id> [0|90|180|270] [x y z]   |   /place block <id> [x y z]"); break; }
                    if (a[1].equalsIgnoreCase("block")) {
                        int bid = bf.game.BlockRegistry.get().id(a[2]);
                        if (bid <= 0) { console.say("unknown block id: " + a[2]); break; }
                        int bx = a.length >= 5 ? Integer.parseInt(a[3]) : (int) Math.floor(player.x) + 2;
                        int by = a.length >= 6 ? Integer.parseInt(a[4]) : (int) Math.floor(player.y);
                        int bz = a.length >= 6 ? Integer.parseInt(a[5]) : (int) Math.floor(player.z);
                        world.setBlock(bx, by, bz, bid, true);
                        console.say("placed " + a[2] + " at " + bx + "," + by + "," + bz);
                        break;
                    }
                    if (!a[1].equalsIgnoreCase("structure")) { console.say("/place structure|block ..."); break; }
                    String sid = a[2].toLowerCase();
                    int rotIdx = 0;
                    int[] pos = null;
                    if (a.length >= 4 && (a[3].equals("0") || a[3].equals("90") || a[3].equals("180") || a[3].equals("270"))) {
                        rotIdx = Integer.parseInt(a[3]) / 90;
                    }
                    if (a.length >= 7) {
                        pos = new int[]{Integer.parseInt(a[a.length - 3]), Integer.parseInt(a[a.length - 2]), Integer.parseInt(a[a.length - 1])};
                    }
                    console.say(placeStructure(sid, rotIdx, pos));
                }
                case "undo" -> {
                    // PHASE 4: /undo reverts the last debug structure placement
                    // (the 5-level undo stack covers template + structure stamps)
                    String[] args = {"template", "undo"};
                    console.say(bf.world.TemplateManager.get().command(args, world, player, state));
                }
                case "boss" -> {
                    // PHASE 4: /boss (summon) | /boss locate <id> | /boss tp <id>
                    if (a.length >= 2 && a[1].equalsIgnoreCase("locate")) {
                        String id = a.length >= 3 ? a[2].toLowerCase() : "";
                        Mob found = null;
                        for (Mob m : mobs.mobs) {
                            if (!m.dead && m.boss && (id.isEmpty()
                                    || m.kind == MobManager.resolveBossId(id))) { found = m; break; }
                        }
                        if (found == null) { console.say("no live boss" + (id.isEmpty() ? "" : " matching " + id)); break; }
                        double dx = found.x - player.x, dz = found.z - player.z;
                        String dir = bf.util.Bearing.cardinal(bf.util.Bearing.worldBearing(dx, dz));
                        console.say(String.format("%s at %.0f,%.0f,%.0f - %.0f m %s of you",
                                found.kind, found.x, found.y, found.z, Math.sqrt(dx * dx + dz * dz), dir));
                        break;
                    }
                    if (a.length >= 2 && a[1].equalsIgnoreCase("tp")) {
                        String id = a.length >= 3 ? a[2].toLowerCase() : "";
                        for (Mob m : mobs.mobs) {
                            if (!m.dead && m.boss && (id.isEmpty() || m.kind == MobManager.resolveBossId(id))) {
                                player.setPosition(m.x, m.y + 0.2, m.z + 2.0);
                                manager.ensureSpawn();
                                console.say("tp -> " + m.kind + " at " + (int) m.x + "," + (int) m.y + "," + (int) m.z);
                                break;
                            }
                        }
                        break;
                    }
                    Mob king = mobs.spawnBoss(world, player);
                    state.bossRisen = true;
                    console.say(String.format("the Husk King rises at %.0f,%.0f,%.0f (120 HP)", king.x, king.y, king.z));
                    state.toast("THE HUSK KING RISES. FELL HIM.");
                }
                default -> console.say("unknown command: " + a[0] + "   (/help)");
            }
        } catch (Exception e) { console.say("error: " + e); }
    }

    // ------------------------------------------------------------------ G4.5: safe arrival decks

    /**
     * Finds (or CARVES) a safe arrival deck near (x,z): scans down from the
     * terrace level for a solid, dry floor with two clear body cells; if the
     * column is buried or flooded, clears a small 3x3 landing pocket at the
     * terrace level and lays a smooth-stone deck. Returns {x+0.5, deckY+1.02,
     * z+0.5} - feet one tenth above the floor, never inside a block, never in
     * liquid. Used by /tp landmark so the teleport always lands ON something.
     */
    private double[] safeArrivalDeck(int x, int z, int terraceY) {
        int top = Math.min(Chunk.SY - 3, terraceY + 6);
        for (int y = top; y >= 1; y--) {
            int body0 = world.getBlock(x, y, z);
            int body1 = world.getBlock(x, y + 1, z);
            int floor = world.getBlock(x, y - 1, z);
            boolean dry = !Blocks.liquid(body0) && !Blocks.liquid(body1)
                    && !Blocks.liquid(floor);
            boolean bodyClear = body0 == 0 && body1 == 0;
            boolean solidFloor = floor > 0 && Blocks.solid(floor) && !Blocks.liquid(floor);
            if (dry && bodyClear && solidFloor)
                return new double[]{x + 0.5, y + 0.02, z + 0.5};
        }
        // nothing safe: carve a 3x3x3 landing pocket at the terrace level and
        // lay a real deck (a lit arrival pad, not a fall into the dark)
        int dy = Math.max(2, terraceY);
        Chunk c = world.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16));
        if (c != null) {
            int lx = Math.floorMod(x, 16), lz = Math.floorMod(z, 16);
            c.setBlockRaw(lx, dy, lz, Blocks.SMOOTH_STONE);
            for (int ax2 = -1; ax2 <= 1; ax2++)
                for (int az2 = -1; az2 <= 1; az2++) {
                    int cx2 = Math.floorMod(x + ax2, 16), cz2 = Math.floorMod(z + az2, 16);
                    Chunk cc = world.chunk(Math.floorDiv(x + ax2, 16), Math.floorDiv(z + az2, 16));
                    if (cc == null) continue;
                    cc.setBlockRaw(cx2, dy + 1, cz2, 0);
                    cc.setBlockRaw(cx2, dy + 2, cz2, 0);
                    cc.setShape(cx2, dy + 1, cz2, 0);
                    cc.setShape(cx2, dy + 2, cz2, 0);
                }
            if (Math.floorMod(x, 16) == lx && Math.floorMod(z, 16) == lz)
                c.setBlockRaw(lx, dy + 2, lz, Blocks.TORCH);   // arrival light
            world.enqueueRelight(x, dy + 1, z);
        }
        return new double[]{x + 0.5, dy + 1.02, z + 0.5};
    }
}
