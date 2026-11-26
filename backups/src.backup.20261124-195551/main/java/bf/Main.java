package bf;

import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Journal;
import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.phys.Aabb;
import bf.phys.Raycast;
import bf.ui.Inventory;
import bf.world.ChunkManager;
import bf.world.World;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLDebugMessageCallback;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;
import static org.lwjgl.system.MemoryUtil.NULL;

public final class Main {
    private static long window;
    private static int width = 1280, height = 720;
    private static boolean grabbed = true, hasLast = false, glReady = false, debug = true, hudOn = true;
    private static double lastX, lastY, lastSpace = -1;
    private static final float SENS = 0.0024f;
    private static int slot = 0;
    private static int[] hotbar = {Blocks.STONE, Blocks.COBBLE, Blocks.PLANKS, Blocks.LOG,
            Blocks.GLASS, Blocks.WATER, Blocks.GLOWSTONE, Blocks.BRICK, Blocks.LANTERN};
    private static Raycast.Hit hit;
    private static Player player;
    private static String toast = "";
    private static double toastUntil;
    private static boolean rewinding;
    private static double rewindFrac = 1.0;
    private static long rewindTarget;
    private static double mouseX, mouseY;
    private static boolean stepDust;
    private static int breakCd, placeCd;
    private static boolean rmbHeld;
    private static final bf.ui.Console console = new bf.ui.Console();
    private static int lastTx = Integer.MIN_VALUE, lastTy, lastTz;
    private static final int BREAK_REPEAT = 5;   // 150 ms between breaks
    private static final int PLACE_REPEAT = 6;   // 200 ms between placements

    private static void toast(String s) { toast = s; toastUntil = glfwGetTime() + 2.6; }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        long seed = 1337; int rd = 8; boolean selftest = false; boolean smoothArg = false;
        for (int i = 0; i < args.length; i++) {
            if ("--seed".equals(args[i]) && i + 1 < args.length) seed = Long.parseLong(args[++i]);
            else if ("--rd".equals(args[i]) && i + 1 < args.length) rd = Math.max(2, Math.min(16, Integer.parseInt(args[++i])));
            else if ("--selftest".equals(args[i])) selftest = true;
            else if ("--smooth".equals(args[i])) smoothArg = true;
        }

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
        window = glfwCreateWindow(width, height, "Blockforge M2 - Chronoshard", NULL, NULL);
        if (window == NULL) throw new IllegalStateException("Window failed (need OpenGL 4.5)");

        World world = new World(seed);
        Journal journal = new Journal(world);
        Renderer renderer = new Renderer();
        Hud hud = new Hud(renderer);
        Inventory inv = new Inventory();
        ChunkManager manager = new ChunkManager(world, renderer, rd);

        glfwSetFramebufferSizeCallback(window, (win, w, h) -> {
            width = Math.max(1, w); height = Math.max(1, h);
            if (glReady) glViewport(0, 0, width, height);
        });
        glfwSetCharCallback(window, (win, cp) -> { if (console.open) console.type(cp); else inv.type(cp); });
        glfwSetKeyCallback(window, (win, key, sc, action, mods) -> {
            if (action == GLFW_REPEAT && key != GLFW_KEY_BACKSPACE) return;
            if (action != GLFW_PRESS && action != GLFW_REPEAT) return;
            if (console.open) {
                if (key == GLFW_KEY_ESCAPE) { console.open = false; grab(true); }
                else if (key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) { console.submit(); grab(true); }
                else if (key == GLFW_KEY_BACKSPACE) console.type(8);
                else if (key == GLFW_KEY_UP) console.histUp();
                else if (key == GLFW_KEY_DOWN) console.histDown();
                return;
            }
            if (key == GLFW_KEY_T || key == GLFW_KEY_SLASH) { console.toggle(); grab(false); return; }
            if (key == GLFW_KEY_ESCAPE) {
                if (inv.open) { inv.toggle(); grab(true); }
                else { grab(!grabbed); }
                return;
            }
            if (key == GLFW_KEY_E) { inv.toggle(); grab(!inv.open); return; }
            if (inv.open) { if (key == GLFW_KEY_BACKSPACE) inv.type(8); return; }
            if (key == GLFW_KEY_F3) debug = !debug;
            else if (key == GLFW_KEY_F4) {
                renderer.debugChannel = (renderer.debugChannel + 1) % 8;
                String[] n = {"normal","albedo","sky-light","block-light","shade/AO","UV","material-id","lighting"};
                toast("Debug view: " + n[renderer.debugChannel]);
            }
            else if (key == GLFW_KEY_F5) {
                renderer.cullEnabled = !renderer.cullEnabled;
                toast("Backface cull " + (renderer.cullEnabled ? "ON" : "OFF"));
            }
            else if (key == GLFW_KEY_C) { hud.showControls = !hud.showControls;
            }
            else if (key == GLFW_KEY_F8) { player.traceOn = !player.traceOn; player.traceTicks = 0;
                System.out.println("=== PHYSICS TRACE " + (player.traceOn ? "ON" : "OFF") + " ==="); }
            else if (key == GLFW_KEY_F1) hudOn = !hudOn;
            else if (key == GLFW_KEY_G) { player.stepAssist = !player.stepAssist; toast("Surefooted step-assist " + (player.stepAssist ? "ON" : "OFF")); }
            else if (key == GLFW_KEY_F6) {
                try { BlockRegistry.reload(); toast("Registry reloaded: " + BlockRegistry.get().count() + " blocks (restart to re-bake textures)"); }
                catch (Exception ex) { toast("Reload failed: " + ex.getMessage()); }
            }
            else if (key == GLFW_KEY_F7) {
                try { toast("blocks.json saved -> " + BlockRegistry.get().save()); }
                catch (Exception ex) { toast("Save failed: " + ex.getMessage()); }
            }
            else if (key >= GLFW_KEY_1 && key <= GLFW_KEY_9) slot = key - GLFW_KEY_1;
            else if (key == GLFW_KEY_F) {
                player.flying = !player.flying; player.vy = 0;
                toast("Fly " + (player.flying ? "ON" : "OFF"));
            }
            else if (key == GLFW_KEY_F10) {
                renderer.smoothMode = !renderer.smoothMode;
                world.smooth = renderer.smoothMode;
                toast("Terrain: " + (world.smooth ? "SMOOTH" : "BLOCK"));
            }
        });
        glfwSetCursorPosCallback(window, (win, x, y) -> {
            mouseX = x; mouseY = y;
            if (!grabbed || player == null) { if (player != null) inv.mouseMove(x, y, width, height); return; }
            if (!hasLast) { lastX = x; lastY = y; hasLast = true; return; }
            double dx = x - lastX, dy = y - lastY; lastX = x; lastY = y;
            if (rewinding) { rewindFrac = Math.clamp(rewindFrac + dx / 700.0, 0, 1); return; }
            player.yaw += (float) dx * SENS;
            player.pitch = Math.clamp(player.pitch + (float) dy * SENS, -1.55f, 1.55f);
        });
        glfwSetMouseButtonCallback(window, (win, button, action, mods) -> {
            if (action != GLFW_PRESS) return;
            if (inv.open) { inv.click(mouseX, mouseY, width, height, (mods & GLFW_MOD_SHIFT) != 0, hotbar, slot); return; }
            if (!grabbed && button == GLFW_MOUSE_BUTTON_LEFT) { grab(true); return; }
            if (grabbed && button == GLFW_MOUSE_BUTTON_MIDDLE && hit != null) hotbar[slot] = hit.id();
        });
        glfwSetScrollCallback(window, (win, xo, yo) -> {
            if (inv.open) inv.scroll(yo);
            else if (grabbed) slot = Math.floorMod(slot - (int) Math.signum(yo), 9);
        });

        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        GL.createCapabilities();
        glReady = true;
        if (GL.getCapabilities().OpenGL43) {
            glEnable(GL_DEBUG_OUTPUT);
            glDebugMessageCallback(GLDebugMessageCallback.create((src, type, id, sev, len, msg, user) -> {
                if (sev != GL_DEBUG_SEVERITY_NOTIFICATION && sev != GL_DEBUG_SEVERITY_LOW)
                    System.err.println("[GL] " + GLDebugMessageCallback.getMessage(len, msg));
            }), 0);
        }
        int[] fw = new int[1], fh = new int[1];
        glfwGetFramebufferSize(window, fw, fh);
        width = fw[0]; height = fh[0];
        glViewport(0, 0, width, height);

        renderer.init();
        renderer.smoothMode = smoothArg;
        world.smooth = smoothArg;
        hud.init();
        inv.init(window, hud.fontTex, renderer.atlas);
        manager.ensureSpawn();
        
        player = new Player(world);
        double[] sp = findSpawn(world);
        player.setPosition(sp[0], sp[1], sp[2]);
        if (selftest) bf.debug.PhysicsProbe.run(world, sp[0], sp[1], sp[2]);
        console.exec = cmd -> runCommand(cmd, world, renderer, player, manager, journal, hotbar, console);
        grab(true);
        System.out.println("Blockforge M2 | seed=" + seed + " rd=" + rd + " blocks=" + BlockRegistry.get().count());
        System.out.println("WASD | Space jump | F fly | Ctrl/RCtrl sprint | Shift sneak | G step-assist");
        System.out.println("LMB mine | RMB place | MMB pick | E inventory | F4 debug-view | F5 cull | F10 terrain");
        System.out.println("HOLD Z + move mouse = Chronoshard rewind | F3 debug | Esc release mouse");

        final double STEP = 1.0 / 20.0;
        double last = glfwGetTime(), acc = 0, fpsT = 0;
        int frames = 0, fps = 0;

        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();
            double now = glfwGetTime();
            double dt = Math.min(now - last, 0.25);
            last = now;
            frames++; fpsT += dt;
            if (fpsT >= 0.5) { fps = (int) (frames / fpsT); frames = 0; fpsT = 0; }
            if (now > toastUntil) toast = "";

            boolean zDown = glfwGetKey(window, GLFW_KEY_Z) == GLFW_PRESS;
            if (zDown && !rewinding && grabbed && !inv.open) { rewinding = true; rewindFrac = 1.0; }
            if (!zDown && rewinding) {
                rewinding = false;
                long target = journal.oldestTick() + (long) ((journal.tick - journal.oldestTick()) * rewindFrac);
                int n = journal.rewindTo(target);
                if (n > 0) toast("Chronoshard restored " + n + " blocks");
            }

            boolean active = grabbed && !inv.open && !rewinding;
            if (active) {
                player.forward = glfwGetKey(window, GLFW_KEY_W) == GLFW_PRESS;
                player.back = glfwGetKey(window, GLFW_KEY_S) == GLFW_PRESS;
                player.left = glfwGetKey(window, GLFW_KEY_A) == GLFW_PRESS;
                player.right = glfwGetKey(window, GLFW_KEY_D) == GLFW_PRESS;
                player.jump = glfwGetKey(window, GLFW_KEY_SPACE) == GLFW_PRESS;
                player.sneak = glfwGetKey(window, GLFW_KEY_LEFT_SHIFT) == GLFW_PRESS;
                player.sprint = glfwGetKey(window, GLFW_KEY_LEFT_CONTROL) == GLFW_PRESS || glfwGetKey(window, GLFW_KEY_RIGHT_CONTROL) == GLFW_PRESS;
            } else {
                player.forward = player.back = player.left = player.right = false;
                player.jump = player.sneak = player.sprint = false;
            }

            acc += dt;
            while (acc >= STEP) {
                world.dayTime = (world.dayTime + STEP / 1200.0) % 1.0;
                journal.advance();
                boolean wasGround = player.onGround;
                double fallSpeed = player.vy;
                player.tick();
                double ex0 = player.x, ey0 = player.y + player.eyeH(), ez0 = player.z;
                double cp0 = Math.cos(player.pitch);
                double fx0 = Math.sin(player.yaw)*cp0, fy0 = -Math.sin(player.pitch), fz0 = -Math.cos(player.yaw)*cp0;
                world.tickFluid();
                world.processRelights(2);
                                if (!wasGround && player.onGround && fallSpeed < -0.35) {
                    int under = world.getBlock((int) Math.floor(player.x), (int) Math.floor(player.y - 0.1), (int) Math.floor(player.z));
                    for (int i = 0; i < 6; i++) renderer.particles.dust(world, player.x, player.y, player.z, under);
                }
                if (breakCd > 0) breakCd--;
                if (placeCd > 0) placeCd--;
                if (active) {
                    boolean lmb = glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_LEFT) == GLFW_PRESS;
                    boolean rmb = glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_RIGHT) == GLFW_PRESS;
                    boolean rmbEdge = rmb && !rmbHeld;
                    rmbHeld = rmb;

                    int tx = 0, ty = 0, tz = 0, px = 0, py = 0, pz = 0, tid = 0;
                    boolean have = false;
                    if (world.smooth) {
                        int[] r = world.raycastSmooth(ex0, ey0, ez0, fx0, fy0, fz0, 6.0);
                        if (r != null) {
                            tx=r[0]; ty=r[1]; tz=r[2]; px=r[3]; py=r[4]; pz=r[5];
                            tid = world.getBlock(tx,ty,tz); if (tid <= 0) tid = Blocks.STONE;
                            have = true;
                        }
                    } else if (hit != null) {
                        tx=hit.x(); ty=hit.y(); tz=hit.z(); tid=hit.id();
                        px=tx+hit.nx(); py=ty+hit.ny(); pz=tz+hit.nz();
                        have = true;
                    }

                    if (lmb && have) {
                        player.startSwing();
                        if (breakCd == 0 && player.advanceMining(tx,ty,tz,tid,true)) {
                            renderer.particles.burst(world,tx,ty,tz,tid,26);
                            journal.set(tx,ty,tz,Blocks.AIR);
                            breakCd = BREAK_REPEAT;
                        }
                    } else player.cancelMining();

                    if (rmb && have) {
                        if (rmbEdge) placeCd = 0;
                        lastTx=tx; lastTy=ty; lastTz=tz;
                        if (placeCd == 0) {
                            int cur = world.getBlock(px,py,pz);
                            int id = hotbar[slot];
                            boolean fits = !Blocks.solid(id) || !Aabb.block(px,py,pz).intersects(player.aabb());
                            if (Blocks.replaceable(cur) && fits) {
                                journal.set(px,py,pz,id);
                                player.startSwing();
                                placeCd = PLACE_REPEAT;
                            }
                        }
                    } else lastTx = Integer.MIN_VALUE;
                } else player.cancelMining();
                acc -= STEP;
            }
            float alpha = (float) (acc / STEP);
            renderer.particles.update(world, (float) dt);
            manager.update(player.x, player.z);

            double ex = player.px + (player.x - player.px) * alpha;
            double ey = player.py + (player.y - player.py) * alpha + player.eyeH();
            double ez = player.pz + (player.z - player.pz) * alpha;
            double cp = Math.cos(player.pitch);
            hit = Raycast.cast(world, ex, ey, ez, Math.sin(player.yaw) * cp, -Math.sin(player.pitch),
                    -Math.cos(player.yaw) * cp, 5.0);
            if (world.smooth) {
                int[] sr = world.raycastSmooth(ex, ey, ez, Math.sin(player.yaw) * cp,
                        -Math.sin(player.pitch), -Math.cos(player.yaw) * cp, 6.0);
                if (sr != null) {
                    int sid = world.getBlock(sr[0], sr[1], sr[2]);
                    if (sid <= 0) sid = Blocks.STONE;
                    hit = new Raycast.Hit(sr[0], sr[1], sr[2],
                            sr[3]-sr[0], sr[4]-sr[1], sr[5]-sr[2], sid);
                } else hit = null;
            }

            renderer.render(world, player, alpha, world.dayTime, width, height, hit, rd, hotbar[slot], !inv.open);
            if (hudOn) hud.render(width, height, player, alpha, fps, debug, grabbed, world, hotbar, slot,
                    journal, rewinding, rewindFrac, renderer.particles.live(), toast);
            inv.render(width, height, hotbar, slot);
        if (hud.showControls) hud.renderControls(width, height, world, player);
        if (console != null) hud.renderConsole(console, width, height);
        hud.renderConsole(console, width, height);
            if (selftest) {
                bf.debug.SelfTest.fieldChecks(world);
                bf.debug.SelfTest.smoothChecks(world);
                bf.debug.SelfTest.run(renderer, hud, inv, width, height);
                glfwSetWindowShouldClose(window, true);
            }
            glfwSwapBuffers(window);
        }

        manager.shutdown();
        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);
        glfwTerminate();
        GLFWErrorCallback cb = glfwSetErrorCallback(null);
        if (cb != null) cb.free();
    }

    private static void grab(boolean on) {
        grabbed = on;
        hasLast = false;
        glfwSetInputMode(window, GLFW_CURSOR, on ? GLFW_CURSOR_DISABLED : GLFW_CURSOR_NORMAL);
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

    private static void runCommand(String raw, World world, Renderer renderer, Player player,
                                   ChunkManager manager, Journal journal, int[] hotbar, bf.ui.Console cons) {
        String s = raw.trim();
        if (s.startsWith("/")) s = s.substring(1);
        String[] a = s.split("\\s+");
        if (a.length == 0 || a[0].isEmpty()) return;
        try {
            switch (a[0].toLowerCase()) {
                case "help" -> {
                    cons.say("/time day|night|noon|dawn|dusk|<0..1>");
                    cons.say("/seed [n]   /tp <x> <y> <z>   /fly [on|off]");
                    cons.say("/mode block|smooth   /give <key>   /clear");
                }
                case "time" -> {
                    if (a.length < 2) { cons.say(String.format("dayTime = %.3f", world.dayTime)); break; }
                    switch (a[1].toLowerCase()) {
                        case "dawn"  -> world.dayTime = 0.00;
                        case "noon", "day" -> world.dayTime = 0.25;
                        case "dusk"  -> world.dayTime = 0.50;
                        case "night" -> world.dayTime = 0.75;
                        default -> world.dayTime = Math.clamp(Double.parseDouble(a[1]), 0, 0.999);
                    }
                    cons.say(String.format("time -> %.3f", world.dayTime));
                }
                case "seed" -> {
                    if (a.length < 2) { cons.say("seed = " + world.seed); break; }
                    long ns = Long.parseLong(a[1]);
                    for (bf.world.Chunk c : new java.util.ArrayList<>(world.map.values()))
                        renderer.deleteChunk(c);
                    world.regenerate(ns);
                    journal.clear();
                    manager.ensureSpawn();
                    double[] sp = findSpawn(world);
                    player.setPosition(sp[0], sp[1], sp[2]);
                    cons.say("regenerated world with seed " + ns);
                }
                case "tp" -> {
                    if (a.length < 4) { cons.say("/tp <x> <y> <z>"); break; }
                    player.setPosition(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
                    cons.say("tp -> " + a[1] + " " + a[2] + " " + a[3]);
                }
                case "fly" -> {
                    player.flying = a.length < 2 || a[1].equalsIgnoreCase("on");
                    player.vy = 0;
                    cons.say("fly " + (player.flying ? "ON" : "OFF"));
                }
                case "mode" -> {
                    boolean sm = a.length > 1 && a[1].equalsIgnoreCase("smooth");
                    renderer.smoothMode = sm; world.smooth = sm;
                    for (bf.world.Chunk c : world.map.values()) c.smoothDirty = true;
                    cons.say("terrain " + (sm ? "SMOOTH (experimental)" : "BLOCK"));
                }
                case "give" -> {
                    if (a.length < 2) { cons.say("/give <key>"); break; }
                    int id = BlockRegistry.get().id(a[1]);
                    hotbar[slot] = id;
                    cons.say("gave " + BlockRegistry.get().def(id).name() + " -> slot " + (slot + 1));
                }
                case "clear" -> cons.messages.clear();
                default -> cons.say("unknown command: " + a[0] + "   (/help)");
            }
        } catch (Exception e) { cons.say("error: " + e); }
    }
}