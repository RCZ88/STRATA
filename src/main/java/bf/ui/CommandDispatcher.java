package bf.ui;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.Blocks;
import bf.game.GameState;
import bf.gfx.Renderer;
import bf.ui.Console;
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

    public void dispatch(String raw) {
        String s = raw.trim();
        if (s.startsWith("/")) s = s.substring(1);
        String[] a = s.split("\\s+");
        if (a.length == 0 || a[0].isEmpty()) return;
        try {
            switch (a[0].toLowerCase()) {
                case "help" -> {
                    console.say("/time day|night|noon|dawn|dusk|<0..1>");
                    console.say("/seed [n]   /tp <x> <y> <z>   /gamemode survival|creative");
                    console.say("/give <block|tool|item>   /tools (list tools)   /craft <key>   /clear");
                    console.say("/fx <damage|stun|blind|gloom> <0..1>  (sensory FX QA)");
                    console.say("/rt on|off  /gi off|low|high  /ssr on|off  /bloom on|off");
                    console.say("/fog on|off /rd <2..16>   /fov <55..110>  /biome");
                    console.say("/heal  /kill (respawn)  /mobs (census)  /boss (summon)");
                    console.say("/scale <50|67|77|100>   /denoise on|off   /sharp on|off");
                    console.say("/darkout on|off   /save   /load   /autosave <seconds|off>");
                    console.say("/visor <off|current|stress>   /stress (inspect block + fluid head)   /ruin <id|list>");
                    console.say("/tone neutral|aces   /power (grid telemetry)   /machine (target status)");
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
                    // Phase 9: F3 performance overlay toggle
                    state.debug = a.length < 2 || a[1].equalsIgnoreCase("on");
                    console.say("perf overlay (F3) " + (state.debug ? "ON" : "OFF")
                            + " - FPS/TPS/RAM/GPU/VRAM + pass breakdown");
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
                case "time" -> {
                    if (a.length < 2) { console.say(String.format("dayTime = %.3f", world.dayTime)); break; }
                    switch (a[1].toLowerCase()) {
                        case "dawn" -> world.dayTime = 0.00;
                        case "noon", "day" -> world.dayTime = 0.25;
                        case "dusk" -> world.dayTime = 0.50;
                        case "night" -> world.dayTime = 0.75;
                        default -> world.dayTime = Math.clamp(Double.parseDouble(a[1]), 0, 0.999);
                    }
                    console.say(String.format("time -> %.3f", world.dayTime));
                }
                case "seed" -> {
                    if (a.length < 2) { console.say("seed = " + world.seed); break; }
                    host.regenerate(Long.parseLong(a[1]));
                }
                case "tp" -> {
                    if (a.length < 4) { console.say("/tp <x> <y> <z>"); break; }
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
                    if (m == null) { console.say("/gamemode survival|creative"); break; }
                    player.setMode(m);
                    console.say("mode -> " + m);
                    state.toast(m == Player.Mode.CREATIVE ? "CREATIVE MODE" : "SURVIVAL MODE");
                }
                case "mode" -> {
                    boolean sm = a.length > 1 && a[1].equalsIgnoreCase("smooth");
                    renderer.smoothMode = sm; world.smooth = sm;
                    for (bf.world.Chunk c : world.map.values()) c.markDirty();
                    console.say("terrain " + (sm ? "SMOOTH (experimental)" : "BLOCK"));
                }
                case "give" -> {
                    if (a.length < 2) { console.say("/give <block_key | tool_key | item_key>"); break; }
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
                case "boss" -> {
                    Mob king = mobs.spawnBoss(world, player);
                    state.bossRisen = true;
                    console.say(String.format("the Husk King rises at %.0f,%.0f,%.0f (120 HP)", king.x, king.y, king.z));
                    state.toast("THE HUSK KING RISES. FELL HIM.");
                }
                default -> console.say("unknown command: " + a[0] + "   (/help)");
            }
        } catch (Exception e) { console.say("error: " + e); }
    }
}
