package bf.game;

import bf.entity.Mob;
import bf.entity.EntityManager;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.GameState;
import bf.game.InputBuffer;
import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.phys.Aabb;
import bf.phys.Raycast;
import bf.ui.Console;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.world.ChunkManager;
import bf.world.World;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/**
 * STRATA Phase 1B: every piece of player input extracted from the old Main
 * god-class - GLFW callbacks (keyboard, char, cursor, buttons, scroll),
 * per-frame movement polling, chronoshard rewind edge detection, debug
 * teleport, screenshot/fullscreen, and the fixed-step block interaction
 * (mining, combat, placing) that used to live inline in the main loop.
 *
 * Keybinds and command behavior are unchanged - this is a clean cut, the code
 * just moved. The one behavioral fix layered on top: movement polling keeps
 * working exactly as Player.tick expects (camera-consistent strafe basis,
 * see Player.tick for the basis derivation).
 */
public final class InputController {

    /** Orchestration callbacks only Main can fulfill (world regeneration, quit). */
    public interface Host {
        void regenerate(long seed);
        void quit();
    }

    private final long window;
    private final GameState state;
    private final World world;
    private final Renderer renderer;
    private final ChunkManager manager;
    private final Hud hud;
    /** PART 1: the live perf logger, injected by Main for F9 dumps. */
    public static volatile bf.debug.PerfLogger perfDump;
    private final Inventory inv;
    private final Console console;
    private final MobManager mobs;
    private final Journal journal;
    private final Quests quests;
    private final EntityManager entities;
    /** Phase 2B: 150 ms action buffer (jump / attack / dodge). */
    public final InputBuffer buffer = new InputBuffer();
    private final Host host;
    // created after the controller (they need each other's references)
    private Player player;
    private Menu menu;

    public boolean grabbed = true;
    public Raycast.Hit hit;          // camera ray this frame (selection + mining)
    private boolean hasLast;
    private double lastX, lastY;
    private double mouseX, mouseY;
    // Reused scratch for the window->framebuffer scale (no per-move allocation).
    private final int[] winSizeW = new int[1], winSizeH = new int[1];
    private static final float SENS = 0.0024f;
    private static final int BREAK_REPEAT = 5;
    private static final int PLACE_REPEAT = 6;
    private boolean fullscreen = false;

    private String tpArg = null;     // "x,y,z" debug teleport at frame 60
    private int tpDone = 0;
    private boolean jumpKeyPrev;
    private int jumpLatch;

    public InputController(long window, GameState state, World world, Renderer renderer,
                           ChunkManager manager, Hud hud, Inventory inv, Console console,
                           MobManager mobs, Journal journal, Quests quests,
                           EntityManager entities, Host host) {
        this.window = window;
        this.state = state;
        this.world = world;
        this.renderer = renderer;
        this.manager = manager;
        this.hud = hud;
        this.inv = inv;
        this.console = console;
        this.mobs = mobs;
        this.journal = journal;
        this.quests = quests;
        this.entities = entities;
        this.host = host;
    }

    /** Late-binding: Player is created after spawn gen, Menu after the controller. */
    public void setPlayer(Player p) { this.player = p; }

    /** Late-binding for the menu (callbacks read menu.open). */
    public void attachMenu(Menu m) { this.menu = m; }

    // ------------------------------------------------------------------ cursor

    public void grab(boolean on) {
        grabbed = on;
        hasLast = false;
        glfwSetInputMode(window, GLFW_CURSOR, on ? GLFW_CURSOR_DISABLED : GLFW_CURSOR_NORMAL);
    }

    /** Converts a GLFW cursor position (window/content units) into framebuffer
     *  pixels. The UI lays out and hit-tests in framebuffer pixels, so on a
     *  HiDPI or fractional-scaled desktop (very common on Fedora/GNOME) raw
     *  window coordinates land next to every button. On 1:1 displays the
     *  scale is 1.0 and nothing changes. */
    private void updateMousePosition(double x, double y, int fbw, int fbh) {
        glfwGetWindowSize(window, winSizeW, winSizeH);
        double sx = winSizeW[0] > 0 ? (double) fbw / winSizeW[0] : 1.0;
        double sy = winSizeH[0] > 0 ? (double) fbh / winSizeH[0] : 1.0;
        mouseX = x * sx;
        mouseY = y * sy;
    }

    public void toggleFullscreen() {
        fullscreen = !fullscreen;
        long monitor = glfwGetPrimaryMonitor();
        if (fullscreen) {
            org.lwjgl.glfw.GLFWVidMode vm = glfwGetVideoMode(monitor);
            if (vm != null) glfwSetWindowMonitor(window, monitor, 0, 0, vm.width(), vm.height(), vm.refreshRate());
        } else {
            glfwSetWindowMonitor(window, NULL, 100, 100, 1280, 720, GLFW_DONT_CARE);
        }
    }

    // ------------------------------------------------------------------ callbacks

    /** Installs every GLFW callback. Call once after all game objects exist. */
    public void install(java.util.function.IntSupplier framebufferW, java.util.function.IntSupplier framebufferH) {
        glfwSetCharCallback(window, (win, cp) -> {
            // swallow the character generated by the keypress that just opened a
            // text UI (pressing E to open the inventory typed 'e' into the search)
            if (glfwGetTime() - state.uiOpenedAt < 0.25) return;
            if (console.open) console.type(cp);
            else if (menu.open) menu.type(cp);
            else if (inv.open) inv.type(cp);
        });
        glfwSetKeyCallback(window, (win, key, sc, action, mods) -> {
            // ---- PHASE 10: ALT = the always-working mouse-pointer toggle ----
            // Toggle on the PRESS edge: press ALT while captured -> free the
            // pointer; press again -> recapture. Press-edge handling is reliable
            // on Linux desktops that grab Alt chords (GNOME/Mutter), where the
            // RELEASE event can be swallowed. Alt+Wheel height-stepping still
            // works because the scroll handler runs while the pointer is free.
            if (key == GLFW_KEY_LEFT_ALT || key == GLFW_KEY_RIGHT_ALT) {
                boolean uiOpen = console.open || menu.open || inv.open
                        || (player != null && player.deathTick >= 0);
                if (action == GLFW_PRESS && !uiOpen) {
                    grab(!grabbed);
                    state.toast(grabbed
                            ? "Mouse captured - move the mouse to look"
                            : "Mouse pointer freed - press ALT or click to recapture");
                }
                return;
            }
            if (action == GLFW_REPEAT && key != GLFW_KEY_BACKSPACE) return;
            if (action != GLFW_PRESS && action != GLFW_REPEAT) return;
            if (console.open) {
                if (key == GLFW_KEY_ESCAPE) { console.open = false; grab(true); }
                else if (key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) {
                    console.submit();
                    console.open = false;   // Enter runs the command AND closes the chat
                    grab(true);
                }
                else if (key == GLFW_KEY_BACKSPACE) console.type(8);
                else if (key == GLFW_KEY_TAB) console.tab();   // PHASE 4: Brigadier completion
                else if (key == GLFW_KEY_UP) console.up();     // suggestion list first, then history
                else if (key == GLFW_KEY_DOWN) console.down();
                return;
            }
            if (menu.open) {
                if (Keybinds.is(Keybinds.InputAction.PAUSE, key)) { menu.close(); }
                else {
                    // Phase 9 / PHASE 2: the REBIND page captures the next physical key
                    if (menu.rebindAction != null) {
                        if (key != GLFW_KEY_ESCAPE) {
                            String act = menu.rebindAction;
                            menu.rebindAction = null;
                            if (Keybinds.remap(act, Keybinds.keyName(key)))
                                state.toast("Rebound " + act + " -> " + Keybinds.keyName(key));
                        }
                        return;
                    }
                    menu.key(key);
                }
                return;
            }
            // inventory owns the keyboard while open: typing T or / in the search
            // field must NOT pop the console open on top of it, and typing
            // letters must NOT close it (PHASE 10: while a search field holds
            // text, every key routes into the field - ESC still closes, and the
            // INVENTORY key only closes when the search is empty)
            if (inv.open) {
                boolean textMode = inv.searchActive();
                if (Keybinds.is(Keybinds.InputAction.PAUSE, key)) { inv.toggle(player); grab(true); }
                else if (Keybinds.is(Keybinds.InputAction.INVENTORY, key) && !textMode) { inv.toggle(player); grab(true); }
                else if (key == GLFW_KEY_BACKSPACE) inv.type(8);
                else if (!textMode && key >= GLFW_KEY_1 && key <= GLFW_KEY_9) inv.hoverKey(key - GLFW_KEY_1 + 1, state);   // Phase 9 hover swap
                return;
            }
            // ---- GROUP 6.5: the Arc Calibration Lathe overlay owns the keyboard ----
            if (state.latheOpen) {
                handleLatheKey(key, mods);
                return;
            }
            // PHASE 2: every gameplay key routes through the KeybindManager
            // (logical InputAction -> GLFW code; zero hardcoded gameplay keys).
            if (Keybinds.is(Keybinds.InputAction.CONSOLE, key) || key == GLFW_KEY_SLASH) {
                state.uiOpenedAt = glfwGetTime();          // drop this keypress's character
                console.open = true;
                if (key == GLFW_KEY_SLASH) console.type('/');   // MC-style / prefill
                grab(false);
                return;
            }
            else if (Keybinds.is(Keybinds.InputAction.PAUSE, key)) {
                if (state.heldShapeForm != 0) exitShapeMode();   // G5.3: ESC exits build/shape mode (no modal open)
                menu.toggle();
                // Opening frees the pointer; CLOSING must recapture it. The old
                // unconditional grab(false) left the camera dead after Resume.
                grab(!menu.open);
                return;
            }
            if (Keybinds.is(Keybinds.InputAction.INVENTORY, key)) {
                inv.toggle(player);
                grab(!inv.open);
                if (inv.open) state.uiOpenedAt = glfwGetTime();
                return;
            }
            if (Keybinds.is(Keybinds.InputAction.DODGE, key)) { buffer.press(InputBuffer.Action.DODGE); }   // consumed in frameUpdate
            // PHASE 10: BLOCK tap = the parry window (buffered); HEAL = the
            // 1 s field-heal channel (3 charges, damage cancels)
            if (Keybinds.is(Keybinds.InputAction.BLOCK, key)) buffer.press(InputBuffer.Action.BLOCK);
            if (Keybinds.is(Keybinds.InputAction.HEAL, key)) {
                if (player.healCharges <= 0) state.toast("NO HEAL CHARGES - refill at a powered tether stake");
                else if (player.health >= Player.MAX_HEALTH) state.toast("Already at full integrity");
                else if (player.healChannelTicks > 0) { /* channeling */ }
                else if (player.canAct()) {
                    player.healChannelTicks = 20;
                    state.toast("Field healing - HOLD POSITION");
                }
            }
            if (Keybinds.is(Keybinds.InputAction.LANTERN, key)) {
                // Phase 8: toggle the player lantern (off-hand warm light)
                player.lanternOn = !player.lanternOn;
                state.toast(player.lanternOn ? "Lantern lit" : "Lantern shuttered");
            }
            if (Keybinds.is(Keybinds.InputAction.DEBUG_OVERLAY, key)) state.debug = !state.debug;
            // PART 1: F4 cycles the profiler graphs (frame-time rides F3's
            // overlay; GPU / SYSTEM / ALL are the F4 pages). The old debug
            // channel view moved to F10 (terrain mode was removed in Wave 2).
            else if (Keybinds.is(Keybinds.InputAction.PROFILER, key)) {
                hud.profiler.page = (hud.profiler.page + 1) % 4;
                state.toast("Profiler: " + bf.gfx.ProfilerOverlay.PAGE_NAMES[hud.profiler.page]);
            }
            else if (Keybinds.is(Keybinds.InputAction.PERF_DUMP, key)) {
                if (perfDump != null) state.toast(perfDump.dump());
                else state.toast("Perf dump: logger not running");
            }
            else if (Keybinds.is(Keybinds.InputAction.DEBUG_VIEW, key)) {
                renderer.debugChannel = (renderer.debugChannel + 1) % 8;
                String[] n = {"full lighting", "albedo", "normals", "sky-light", "block-light", "AO", "UV", "atlas layer"};
                state.toast("Debug view: " + n[renderer.debugChannel]);
            }
            else if (Keybinds.is(Keybinds.InputAction.CULL, key)) {
                renderer.cullEnabled = !renderer.cullEnabled;
                state.toast("Backface cull " + (renderer.cullEnabled ? "ON" : "OFF"));
            }
            else if (Keybinds.is(Keybinds.InputAction.HIDE_HUD, key)) state.hudOn = !state.hudOn;
            else if (key == GLFW_KEY_H) { hud.showControls = !hud.showControls; }   // Phase 9: C is now SNEAK
            else if (key == GLFW_KEY_J) {   // G4.4: collapse/expand the quest tracker
                hud.trackerCollapsed = !hud.trackerCollapsed;
                state.toast(hud.trackerCollapsed ? "Quest tracker collapsed (J expands)" : "Quest tracker expanded");
            }
            else if (Keybinds.is(Keybinds.InputAction.TRACE, key)) { player.traceOn = !player.traceOn; player.traceTicks = 0;
                System.out.println("=== PHYSICS TRACE " + (player.traceOn ? "ON" : "OFF") + " ==="); }
            else if (Keybinds.is(Keybinds.InputAction.SCREENSHOT, key)) screenshot();
            else if (Keybinds.is(Keybinds.InputAction.FULLSCREEN, key)) toggleFullscreen();
            else if (Keybinds.is(Keybinds.InputAction.STEP_ASSIST, key)) { player.stepAssist = !player.stepAssist; state.toast("Surefooted step-assist " + (player.stepAssist ? "ON" : "OFF")); }   // G5.3: now on O
            // ---- G5.3: EXPLICIT BUILD-MODE EXIT (X or ESC) + block HEIGHT STEP (Y) ----
            else if (Keybinds.is(Keybinds.InputAction.SHAPE_EXIT, key)) {
                exitShapeMode();
            }
            else if (Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, key)
                    || (key == GLFW_KEY_T && state.heldShapeForm != 0)) {   // T while shaping = height step, else console
                int heldIdT = state.inventory.heldId(state.slot);
                if (state.heldShapeForm != 0 && heldIdT > 0 && heldIdT < Blocks.COUNT && Blocks.solid(heldIdT)) {
                    stepHeightOffset(key == GLFW_KEY_T ? 1 : (Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, key) ? 1 : 1));
                } else if (!Keybinds.is(Keybinds.InputAction.HEIGHT_STEP, key)) {
                    // plain T with no shape armed: falls through to the console bind below
                    if (Keybinds.is(Keybinds.InputAction.CONSOLE, key)) {
                        state.uiOpenedAt = glfwGetTime(); console.open = true; grab(false); return;
                    }
                }
            }
            // ---- Phase 9 / G3.1: shape chisel workflow (R rotate / V or G cycle form) ----
            // EXPLICIT switching only: the form changes when the player presses
            // V/G and ONLY then - placement never mutates the selection (the
            // G3.2 regression tests pin the state across N placements).
            else if (Keybinds.is(Keybinds.InputAction.ROTATE, key)) {
                // with a template selected, R rotates the GHOST instead
                bf.world.TemplateManager tm = bf.world.TemplateManager.get();
                if (tm.selected != null) {
                    tm.ghostRot = (tm.ghostRot + 1) & 3;
                    state.toast("Template rotated 90 (" + tm.ghostRot * 90 + " degrees)");
                } else {
                    state.heldShapeOrient = (state.heldShapeOrient + 1) & 63;
                    if (state.heldShapeForm != 0)
                        state.toast("Shape rotated (orient " + state.heldShapeOrient + ")");
                }
            }
            else if (Keybinds.is(Keybinds.InputAction.SHAPE, key)
                    || Keybinds.is(Keybinds.InputAction.SHAPE_ALT, key)) {
                int heldId = state.inventory.heldId(state.slot);
                if (heldId > 0 && heldId < Blocks.COUNT && Blocks.solid(heldId)) {
                    state.heldShapeForm = (state.heldShapeForm + 1) % 13;
                    if (state.heldShapeForm == 0) state.heldShapeOrient = 0;
                    String[] fn = {"FULL CUBE", "HALF SLAB", "QUARTER PLATE", "STAIR", "SLOPE 45",
                            "SLOPE CORNER", "CHAMFER", "COLUMN", "GIRDER", "CORBEL ARCH", "CHANNEL", "TRIM EDGE"};
                    state.toast("Form: " + fn[Math.max(0, state.heldShapeForm - 1)] + (state.heldShapeForm == 0 ? " (plain block)" : "  R=rotate")
                            + (!Blocks.canShape(heldId) ? "  [MATERIAL LOCKED: CUBE ONLY]" : ""));
                } else {
                    state.toast("Hold a building block to chisel shapes (V or G)");
                }
            }
            else if (Keybinds.is(Keybinds.InputAction.REGISTRY_RELOAD, key)) {
                try { BlockRegistry.reload(); state.toast("Registry reloaded: " + BlockRegistry.get().count() + " blocks (restart to re-bake textures)"); }
                catch (Exception ex) { state.toast("Reload failed: " + ex.getMessage()); }
            }
            else if (Keybinds.is(Keybinds.InputAction.REGISTRY_SAVE, key)) {
                try { state.toast("blocks.json saved -> " + BlockRegistry.get().save()); }
                catch (Exception ex) { state.toast("Save failed: " + ex.getMessage()); }
            }
            else if (key >= GLFW_KEY_1 && key <= GLFW_KEY_9) {
                state.slot = key - GLFW_KEY_1;
                state.audio.play(world, "hotbar", player.x, player.y + 1.4, player.z, 0.8f);   // G1.5
            }
            else if (Keybinds.is(Keybinds.InputAction.FLY, key)) {
                if (player.isCreative()) {
                    player.flying = !player.flying; player.vy = 0;
                    state.toast("Fly " + (player.flying ? "ON" : "OFF"));
                } else {
                    state.toast("Flight is CREATIVE-only (press M to switch mode)");
                }
            }
            else if (Keybinds.is(Keybinds.InputAction.GAMEMODE, key)) {
                player.setMode(player.isSurvival() ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL);
                if (player.isCreative()) state.toast("CREATIVE MODE - no hearts, flight (F), instant break");
                else state.toast("SURVIVAL MODE - hearts, timed mining, no flight");
            }
            else if (Keybinds.is(Keybinds.InputAction.VISOR, key)) {
                // Phase 4: visor lens cycles OFF -> CURRENT (electrical) ->
                // STRUCTURAL STRESS -> OFF through the same UBO field
                state.visorMode = (state.visorMode + 1) % 3;
                renderer.visorLensMode = state.visorMode;
                player.visorMode = state.visorMode;   // PHASE 10: rig drain mirrors the lens
                state.toast("VISOR: " + switch (state.visorMode) {
                    case 1 -> "CURRENT";
                    case 2 -> "STRUCTURAL STRESS";
                    default -> "NORMAL";
                });
            }
        });
        glfwSetCursorPosCallback(window, (win, x, y) -> {
            // UI coordinates are framebuffer pixels (see updateMousePosition).
            updateMousePosition(x, y, framebufferW.getAsInt(), framebufferH.getAsInt());
            if (!grabbed || player == null) {
                // PART 3: sliders + the scrollbar thumb need the left-button state
                // while the cursor moves, or a drag ends on the first motion event.
                if (menu.open) menu.mouseMove(mouseX, mouseY, framebufferW.getAsInt(), framebufferH.getAsInt(),
                        glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_LEFT) == GLFW_PRESS);
                if (inv.open) inv.mouseMove(mouseX, mouseY, framebufferW.getAsInt(), framebufferH.getAsInt());
                return;
            }
            if (!hasLast) { lastX = x; lastY = y; hasLast = true; return; }
            double dx = x - lastX, dy = y - lastY; lastX = x; lastY = y;
            if (state.rewinding) { state.rewindFrac = Math.clamp(state.rewindFrac + dx / 700.0, 0, 1); return; }
            float sens = SENS * renderer.rtx.sensMult;
            player.yaw += (float) dx * sens;
                // PART 3: invert-Y (settings CONTROLS tab)
                if (state.invertY) dy = -dy;
            player.pitch = Math.clamp(player.pitch + (float) dy * sens, -1.55f, 1.55f);
        });
        glfwSetMouseButtonCallback(window, (win, button, action, mods) -> {
            if (action != GLFW_PRESS) return;
            int w = framebufferW.getAsInt(), h = framebufferH.getAsInt();
            // Refresh the click point from the live cursor (scaled to framebuffer
            // pixels) so a click without prior motion cannot use stale coords.
            double[] cxp = new double[1], cyp = new double[1];
            glfwGetCursorPos(window, cxp, cyp);
            updateMousePosition(cxp[0], cyp[0], w, h);
            if (menu.open) {
                menu.click(mouseX, mouseY, w, h);
                // G1.5: UI button click
                state.audio.play(world, "ui", player.x, player.y + 1.4, player.z, 0.7f);
                return;
            }
            if (inv.open) {
                inv.click(mouseX, mouseY, w, h, (mods & GLFW_MOD_SHIFT) != 0,
                        button == GLFW_MOUSE_BUTTON_RIGHT ? 2 : 0, state, player);
                // G1.5: inventory slot click
                state.audio.play(world, "inventory", player.x, player.y + 1.4, player.z, 0.8f);
                return;
            }
            if (!grabbed && button == GLFW_MOUSE_BUTTON_LEFT) { grab(true); return; }
            if (grabbed && button == GLFW_MOUSE_BUTTON_LEFT) buffer.press(InputBuffer.Action.ATTACK);
            if (grabbed && button == GLFW_MOUSE_BUTTON_MIDDLE && hit != null) {
                state.inventory.setHotbar(state.slot, hit.id(), 64);
                state.audio.play(world, "inventory", player.x, player.y + 1.4, player.z, 0.7f);   // G1.5
            }
        });
        glfwSetScrollCallback(window, (win, xo, yo) -> {
            // PART 3: the settings panel scrolls its own viewport (scissor-clipped)
            if (menu.open && menu.settingsPanelOpen()) menu.settingsScroll += (int) Math.signum(yo) * 6;
            else if (menu.open) menu.scroll((int) Math.signum(yo));   // PHASE 2: guide/rebind flex viewports
            else if (inv.open) inv.scroll(yo);
            else {
                // G5.3: Alt+Wheel steps the armed block height offset (0.00..0.75).
                // Checked BEFORE the grabbed gate: ALT now frees the pointer on
                // press, so this must keep working while the cursor is free.
                int heldId0 = state.inventory.heldId(state.slot);
                if (state.heldShapeForm != 0 && heldId0 > 0 && heldId0 < Blocks.COUNT
                        && (glfwGetKey(window, GLFW_KEY_LEFT_ALT) == GLFW_PRESS
                            || glfwGetKey(window, GLFW_KEY_RIGHT_ALT) == GLFW_PRESS)) {
                    stepHeightOffset((int) Math.signum(yo));
                    return;
                }
                if (!grabbed) return;
                int prevSlot = state.slot;
                state.slot = Math.floorMod(state.slot - (int) Math.signum(yo), 9);
                if (state.slot != prevSlot)   // G1.5: hotbar scroll switch
                    state.audio.play(world, "hotbar", player.x, player.y + 1.4, player.z, 0.8f);
            }
        });
        // ---- PHASE 10: focus loss ALWAYS frees the pointer. Alt-tab out of the
        // game must leave the OS cursor usable; returning, click or ALT
        // recaptures. Without this a captured cursor plus the stolen ESC made
        // the pointer permanently unrecoverable.
        glfwSetWindowFocusCallback(window, (win, focused) -> {
            if (!focused && grabbed) grab(false);
        });
    }

    // ------------------------------------------------------------------ G5.3 build-mode helpers

    /** Last Space rising-edge time (double-tap flight toggle). */
    private double lastSpaceEdgeAt;

    /** G5.3: steps the armed block height offset in quarter-block steps (0..3 = 0.00..0.75). */
    private void stepHeightOffset(int dir) {
        state.heldHeightSteps = Math.floorMod(state.heldHeightSteps + dir, 4);
        state.toast(String.format("BLOCK HEIGHT +%.2f  (Y / T / ALT+WHEEL cycles)", state.heldHeightSteps * 0.25));
    }

    /** G5.3: EXPLICIT build/shape-mode exit - back to the plain full cube,
     * orientation + height offset cleared, ghost hidden. */
    public void exitShapeMode() {
        boolean wasArmed = state.heldShapeForm != 0 || state.heldHeightSteps != 0;
        state.heldShapeForm = 0;
        state.heldShapeOrient = 0;
        state.heldHeightSteps = 0;
        state.toast(wasArmed ? "BUILD MODE OFF - plain cube (X / ESC exits)" : "Build mode already off (plain cube)");
    }


    /** Runs once per frame before the fixed-step ticks: debug teleport, chronoshard
     *  rewind edge detection and WASD movement polling. Returns the gameplay-active
     *  flag (also consumed by the fixed-step interaction below). */
    public boolean frameUpdate(int totalFrames) {
        boolean zDown = glfwGetKey(window, GLFW_KEY_Z) == GLFW_PRESS;
        if (tpArg != null && tpDone == 0 && totalFrames >= 60) {
            tpDone = 1;
            String[] p = tpArg.split(",");
            player.setPosition(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
            System.out.println("[tp] debug teleport to " + tpArg + " pos=" + player.x + "," + player.y + "," + player.z);
        }
        if (zDown && !state.rewinding && grabbed && !inv.open && !menu.open) { state.rewinding = true; state.rewindFrac = 1.0; }
        if (!zDown && state.rewinding) {
            state.rewinding = false;
            state.rewindTarget = journal.oldestTick() + (long) ((journal.tick - journal.oldestTick()) * state.rewindFrac);
            int n = journal.rewindTo(state.rewindTarget);
            if (n > 0) state.toast("Chronoshard restored " + n + " blocks");
        }

        boolean active = grabbed && !inv.open && !menu.open && !state.rewinding && player.deathTick < 0;
        if (active) {
            // PHASE 2: the KeybindManager drives every movement action
            // (FORWARD/BACK/LEFT/RIGHT are logical actions now - WASD are just
            // the defaults; Linux-safe sprint also accepts LEFT_ALT so
            // Ctrl+Space IME users never need Ctrl at all)
            boolean jumpKey = Keybinds.jumpHeld(window);
            if (jumpKey && !jumpKeyPrev) {
                buffer.press(InputBuffer.Action.JUMP);
                // G5.3 SPACEBAR AUDIT: double-tap (two rising edges within 260 ms)
                // toggles Creative flight - strictly edge-paired, so HOLDING space
                // or closing menus can never toggle it. Ground jump stays the
                // buffered edge + onGround path below.
                double now = glfwGetTime();
                if (lastSpaceEdgeAt > 0 && now - lastSpaceEdgeAt <= 0.260 && player.isCreative()) {
                    player.flying = !player.flying;
                    player.vy = 0;
                    state.toast(player.flying ? "FLIGHT ON (double-tap)" : "FLIGHT OFF (double-tap)");
                    lastSpaceEdgeAt = 0;   // consume: no triple-tap chain
                } else {
                    lastSpaceEdgeAt = now;
                }
            }
            jumpKeyPrev = jumpKey;
            // Phase 8 jumpLatch (was a dead field): a sprint-jump latches a few
            // extra ticks so an IME-swallowed key RELEASE (press arrives,
            // release stolen - the common Ctrl+Space IBus steal mode) cannot
            // cut the jump short
            if (jumpKey) jumpLatch = 4;
            if (jumpLatch > 0) jumpLatch--;
            player.forward = Keybinds.held(window, Keybinds.InputAction.FORWARD);
            player.back = Keybinds.held(window, Keybinds.InputAction.BACK);
            player.left = Keybinds.held(window, Keybinds.InputAction.LEFT);
            player.right = Keybinds.held(window, Keybinds.InputAction.RIGHT);
            player.jump = jumpKey || jumpLatch > 0;
            player.sneak = Keybinds.sneakHeld(window);
            player.sprint = Keybinds.sprintHeld(window) && !player.sprintBlocked();

            // ---- Phase 2B: buffered dodge executes on the first legal tick ----
            // direction: current WASD basis (camera-consistent, see Player.tick)
            if (buffer.pending(InputBuffer.Action.DODGE) && player.staggerTicks <= 0) {
                double sy = Math.sin(player.yaw), cy = Math.cos(player.yaw);
                double dx = 0, dz = 0;
                if (player.forward) { dx += sy; dz += -cy; }
                if (player.back) { dx += -sy; dz += cy; }
                if (player.left) { dx += -cy; dz += -sy; }
                if (player.right) { dx += cy; dz += sy; }
                if (player.dodge(dx, dz)) buffer.consume(InputBuffer.Action.DODGE);
                // not consumed when dodging is on cooldown / no stamina: the
                // 150 ms window keeps the press alive for the next legal tick
            }
        } else {
            player.forward = player.back = player.left = player.right = false;
            player.jump = player.sneak = player.sprint = false;
        }
        return active;
    }

    /** True when gameplay input is currently live (not paused by UI / death / rewind). */
    public boolean gameplayActive() {
        return grabbed && !inv.open && !menu.open && !state.rewinding && player.deathTick < 0;
    }

    // ------------------------------------------------------------------ fixed-step interaction

    /** Mining / combat / placing / quest progress for one fixed tick.
     *  Cooldown counters always advance; interaction only runs while active. */
    public void interact(boolean active) {
        if (state.breakCd > 0) state.breakCd--;
        if (state.placeCd > 0) state.placeCd--;

        // GROUP 6: while the Arc Calibration Lathe overlay is open it owns
        // input - no mining/placing behind the schematic.
        if (state.latheOpen) { player.cancelMining(); return; }

        if (!active) { player.cancelMining(); return; }

        double ex0 = player.x, ey0 = player.y + player.eyeH(), ez0 = player.z;
        double cp0 = Math.cos(player.pitch);
        double fx0 = Math.sin(player.yaw) * cp0, fy0 = -Math.sin(player.pitch), fz0 = -Math.cos(player.yaw) * cp0;

        boolean lmb = glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_LEFT) == GLFW_PRESS;
        boolean rmb = glfwGetMouseButton(window, GLFW_MOUSE_BUTTON_RIGHT) == GLFW_PRESS;
        boolean rmbEdge = rmb && !state.rmbHeld;
        boolean lmbEdge = lmb && !state.lmbHeld;
        state.lmbHeld = lmb;
        state.rmbHeld = rmb;

        // Phase 2B: unified held-item id from the 36-slot inventory (0 = empty hand)
        int heldId = state.inventory.heldId(state.slot);
        ItemStack heldStack = state.inventory.held(state.slot);
        boolean survival = player.isSurvival();

        // ---- PHASE 10: THE KIT - parry window + block hold ----
        // BLOCK tap = parry (150 ms deflect window); BLOCK hold = the panic
        // button (30% cut + stamina bleed, guard break at 0 - resolved in
        // Player.damage). Parry presses ride the 150 ms input buffer.
        player.blocking = Keybinds.held(window, Keybinds.InputAction.BLOCK) && player.canAct();
        if (buffer.consume(InputBuffer.Action.BLOCK) && player.canAct()) {
            player.parryTicks = 3;   // the canon 150 ms window
            if (survival) player.stamina = Math.max(0, player.stamina - 5f);
        }

        // heavy-charge bookkeeping: hold LMB >= 400 ms (20 ticks), cap 1.2 s
        if (lmb) {
            if (state.lmbHeldTicks < 40) state.lmbHeldTicks++;
        } else if (state.lmbHeldTicks >= 20) {
            heavyAttack(ex0, ey0, ez0, fx0, fy0, fz0, heldId, heldStack, survival);
            state.lmbHeldTicks = 0;
        } else {
            state.lmbHeldTicks = 0;
        }

        // ---- combat: mobs have priority over block mining ----
        double[] hitT = new double[1];
        Mob target = mobs.raycast(ex0, ey0, ez0, fx0, fy0, fz0, 3.4, hitT);
        // PHASE 10: a light attack fires on the PRESS EDGE only - holding LMB
        // now CHARGES the heavy instead of machine-gunning lights (one timing
        // verb: tap = light string, hold = heavy).
        boolean attackIntent = (lmb && lmbEdge) || buffer.pending(InputBuffer.Action.ATTACK);
        if (attackIntent && target != null) {
            buffer.consume(InputBuffer.Action.ATTACK);
            player.startSwing();
            player.cancelMining();
            if (state.breakCd == 0) {
                // crits: falling strike or sprint strike; RIPOSTE: the poise-
                // broken execution window (canon: light x3, kills non-elites)
                boolean guaranteedCrit = player.vy < -0.25 || player.sprinting();
                boolean riposte = target.staggered();
                // Phase 3 ARCHITECTURE LOCK #1: melee stats are FULLY data-driven from
                // items.json (attackDamage / poiseDamage / staminaCost / reach).
                // Unarmed fallback: 2.0 flat + 0.25 per level; non-weapon tools add
                // half their tool attack so tier still matters when swinging a pick.
                ItemRegistry.Weapon w = ItemRegistry.weapon(heldId);
                float base = w != null ? w.damage
                        : 2.0f + 0.25f * player.level
                          + (heldId >= Tools.BASE ? Tools.attackBonus(heldId) * 0.5f : 0f);
                // PHASE 10: the 3-hit light string - hit 3 deals x1.2
                state.comboHits = state.comboTicks > 0 ? state.comboHits + 1 : 1;
                state.comboTicks = 24;
                boolean stringFinisher = state.comboHits >= 3;
                if (stringFinisher) state.comboHits = 0;
                // ---- Sprint 2A: KILN WARDEN weakpoint drum - a strike landing
                // within 0.65 m of the live weakpoint_drum socket position applies
                // 2.5x poise AND HP damage (canon multiplier). GROUP 6: resolved
                // BEFORE the damage math so the crit roll can layer the +35%
                // weakpoint crit-rate bonus. ----
                String weakHit = null;
                float weakMult = 1f;
                if (target instanceof bf.entity.KilnWarden kw) {
                    double hx = ex0 + fx0 * hitT[0], hy = ey0 + fy0 * hitT[0], hz = ez0 + fz0 * hitT[0];
                    float mult = kw.weakpointMultiplier(renderer.designBridge, hx, hy, hz);
                    if (mult > 1f) {
                        weakMult = mult;
                        weakHit = "WEAKPOINT STRUCK";
                    }
                }
                // ---- GROUP 6.4: the TIERED CRIT ROLL. Layered rate = weapon base
                // (5%) + substats + guaranteed (sprint/fall -> 1.0) + riposte
                // (1.0) + weakpoint (+35%); rate > 1.0 rolls an OVER-CRIT at
                // 1 + 1.75*C_d. The legacy floor keeps sprint/fall strikes at the
                // canon 1.75x for zero-substat weapons. ----
                float critRate = Crit.critRate(w, heldStack);
                float critDmg = Crit.critDmg(w, heldStack);
                if (guaranteedCrit) critRate = Math.max(critRate, 1f);
                if (riposte) critRate = 1f;
                if (weakMult > 1f) critRate += Crit.WEAKPOINT_BONUS;
                Crit.Result critRes = Crit.roll(critRate, critDmg,
                        guaranteedCrit ? Crit.LEGACY_CRIT_FLOOR : 0f, state.rng);
                double dmg = base * critRes.multiplier
                        * (riposte ? 3.0 : 1.0)
                        * (stringFinisher ? 1.2 : 1.0)
                        * weakMult;
                float poise = w != null ? w.poiseDamage : (float) dmg * 1.2f;
                if (weakMult > 1f) poise *= weakMult;
                // ---- melee: register the diegetic damage readout BEFORE hurt ----
                state.damageNumbers.add(target.x, target.y + 1.1, target.z,
                        (float) dmg, critRes.crit());
                target.hurt(dmg, player.x, player.z, poise);
                // G1.5 / GROUP 6.4: tiered melee hit SFX (hit / crit ping / overcrit arc)
                state.audio.play(world, critRes.over() ? "overcrit" : critRes.crit() ? "crit" : "hit",
                        target.x, target.y + 1.0, target.z, 1.0f);
                // ---- PHASE 10: the elemental layer - capacitors convert 30%
                // of the hit (0.5 rig charge); relics layer Arc / Lumen on top
                Combat.Element elem = resolveElement();
                if (elem != null && survival) {
                    player.rig = Math.max(0, player.rig - Combat.RIG_COST_PER_ELEMENTAL_HIT);
                    double bonus = Combat.applyElementalHit(world, mobs, target, elem,
                            dmg * 0.3, poise * 0.3, (long) glfwGetTime() * 20);
                    if (bonus > 0) state.damageNumbers.add(target.x, target.y + 1.4, target.z, (float) bonus, true);
                }
                if (weakHit != null) state.toast(weakHit + "  2.5x DAMAGE");
                if (survival) {
                    player.onMeleeSwing(w != null ? w.staminaCost : 9f);
                    if (heldStack.maxDurability > 0 && heldStack.damageItem(1)) {
                        state.inventory.clearSlot(state.slot);
                        state.toast(ItemRegistry.get().name(heldId) + " BROKE");
                    }
                }
                renderer.particles.burst(world, (int) Math.floor(target.x),
                        (int) Math.floor(target.y + 1), (int) Math.floor(target.z), heldId, critRes.crit() ? 16 : 8);
                state.breakCd = critRes.crit() ? 5 : 8;
                // PHASE 10: hitstop - light 35 ms, poise break 100 ms;
                // GROUP 6.4: an OVER-CRIT adds a 70 ms camera kick
                state.hitstopTicks = (riposte || target.staggered()) ? 5
                        : critRes.over() ? 4 : critRes.crit() ? 3 : 2;
                if (riposte) {
                    // canon: a poise-broken non-elite DIES to the riposte
                    if (!target.boss && !target.dead) { target.health = 0; target.dead = true; target.alive = false; }
                    state.toast("RIPOSTE!");
                }
                else if (critRes.over()) state.toast("ARC-SURGE OVER-CRIT!");
                else if (critRes.crit()) state.toast("CRITICAL!");
                if (target.dead) {
                    player.grantXp(target.xpReward);
                    quests.kills++;
                    if (target.kind == Mob.Kind.HUSK_KING) {
                        quests.bossSlain++;
                        state.bossRisen = false;
                        state.victoryUntil = glfwGetTime() + 6.0;
                        // Phase 2B: the boss drops a physical strata_core item entity
                        if (entities != null)
                            entities.spawnItem(target.x, target.y + 1.4, target.z,
                                    new ItemStack(ItemRegistry.get().resolve("strata_core"), 1));
                        state.toast("THE HUSK KING FALLS  +" + target.xpReward + " XP");
                    } else {
                        renderer.particles.burst(world, (int) Math.floor(target.x),
                                (int) Math.floor(target.y + 1), (int) Math.floor(target.z), heldId, 22);
                        state.toast(target.kind + " slain  +" + target.xpReward + " XP");
                    }
                }
            }
        } else if (lmb) {
            int tx = 0, ty = 0, tz = 0, tid = 0;
            boolean have = false;
            if (hit != null) {
                tx = hit.x(); ty = hit.y(); tz = hit.z(); tid = hit.id();
                have = true;
            }
            if (have) {
                player.startSwing();
                if (state.breakCd == 0 && player.advanceMining(heldId, tx, ty, tz, tid, true)) {
                    renderer.particles.burst(world, tx, ty, tz, tid, 26);
                    journal.set(tx, ty, tz, Blocks.AIR);
                    quests.mined++;
                    state.breakCd = BREAK_REPEAT;
                    // G1.5: block break crunch
                    state.audio.play(world, "break", tx + 0.5, ty + 0.5, tz + 0.5, 1.0f);
                    // Phase 2B: survival drops a physical item + consumes tool durability
                    if (survival) {
                        if (entities != null)
                            entities.spawnItem(tx + 0.5, ty + 0.4, tz + 0.5, new ItemStack(tid, 1));
                        if (heldStack.maxDurability > 0 && Tools.def(heldId) != null) {
                            if (heldStack.damageItem(1)) {
                                state.inventory.clearSlot(state.slot);
                                state.toast(ItemRegistry.get().name(heldId) + " BROKE");
                            }
                        }
                    }
                }
            } else player.cancelMining();
        } else if (buffer.consume(InputBuffer.Action.ATTACK)) {
            // buffered attack with no mob and no block in reach: swing anyway (whiff)
            player.startSwing();
        } else player.cancelMining();

        if (rmb) {
            int px = 0, py = 0, pz = 0;
            boolean have = false;
            // ---- PHASE 4.2: DEBUG SPAWN EGGS - right-click uses the held egg
            //      (mob/boss eggs spawn facing the player; structure eggs arm
            //      the live ghost preview with R rotation + RMB stamp + /undo) ----
            if (rmbEdge && hit != null) {
                int eggHeldId = state.inventory.heldId(state.slot);
                EggRegistry.Egg egg = EggRegistry.eggFor(eggHeldId);
                if (egg != null) {
                    double ex = hit.x() + hit.nx() + 0.5, ey = hit.y() + hit.ny(), ez = hit.z() + hit.nz() + 0.5;
                    switch (egg.kind) {
                        case MOB -> {
                            Mob m = mobs.spawnMobById(egg.target, world, ex, ey, ez);
                            if (m != null) {
                                m.yaw = (float) Math.atan2(player.x - ex, -(player.z - ez));
                                m.pyaw = m.yaw;
                                state.toast(m.kind + " EGG HATCHED");
                            }
                        }
                        case BOSS -> {
                            Mob b = mobs.spawnBossById(egg.target, world, ex, ey, ez);
                            if (b != null) {
                                b.yaw = (float) Math.atan2(player.x - ex, -(player.z - ez));
                                b.pyaw = b.yaw;
                                state.bossRisen = true;
                                state.toast(egg.target.toUpperCase() + " EGG HATCHED");
                            }
                        }
                        case STRUCTURE -> {
                            bf.world.TemplateManager tm = bf.world.TemplateManager.get();
                            var t = tm.templateByKey(egg.target);
                            if (t == null) t = bf.world.TemplateManager.fromLandmark(world, egg.target);
                            if (t != null) {
                                tm.selected = t;
                                tm.ghostRot = 0;
                                state.toast(t.key.toUpperCase() + " BLUEPRINT ARMED - R ROTATES, RMB STAMPS, /UNDO");
                            } else {
                                state.toast("BLUEPRINT LOAD FAILED: " + egg.target);
                            }
                        }
                    }
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                    return;
                }
            }
            // ---- Phase 9: CREATIVE template ghost-stamp (with a template
            //      selected, RMB stamps it at the aimed block, R rotates) ----
            if (rmbEdge) {
                bf.world.TemplateManager tm = bf.world.TemplateManager.get();
                if (tm.selected != null && player.isCreative() && hit != null) {
                    String res = tm.stampAt(world, hit.x() + 1, hit.y() + 1, hit.z() + 1);
                    state.toast(res);
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                    return;
                }
            }
            // Phase 4: machine interaction target = the machine block ITSELF
            int mx = Integer.MIN_VALUE, my = 0, mz = 0;
            boolean mHave = false;
            if (hit != null) {
                px = hit.x() + hit.nx(); py = hit.y() + hit.ny(); pz = hit.z() + hit.nz();
                have = true;
                mx = hit.x(); my = hit.y(); mz = hit.z(); mHave = true;
            }
            // ---- Phase 4: machines have priority over placement ----
            if (mHave && world.getBlock(mx, my, mz) == Blocks.ORBITAL_LOOT_POD && rmbEdge) {
                // ---- Sprint 2A: OPENING an orbital loot pod grants loot and
                // records poi.loot.<id> = true in the WorldStateLedger (one
                // grant per pod - re-opens say EMPTY). ----
                openLootPod(mx, my, mz);
                player.startSwing();
                state.placeCd = PLACE_REPEAT;
            } else if (mHave && rmbEdge && world.getBlock(mx, my, mz) == Blocks.WATERWHEEL_GENERATOR) {
                // ---- Stage C3: REPAIRING a Great Sluice Dam turbine -
                // right-clicking one of the dam's 3 macro turbines flips
                // poi.turbine.<n> and increments poi.turbines_repaired (the
                // CampaignStateMachine milestone 2 trigger). ----
                repairMacroTurbine(mx, my, mz);
            } else if (mHave && rmbEdge && heldIsChisel() && canChiselTarget(mx, my, mz)) {
                // ---- GROUP 6.3: the Reshape Chisel reshapes a PLACED block in
                // place: each use cycles its Core-12 form and wears the chisel
                // 1 durability (survival). Creative never wears it. ----
                cyclePlacedShape(mx, my, mz);
            } else if (mHave && world.electrical.isGridBlock(world.getBlock(mx, my, mz))) {
                if (rmbEdge && (world.getBlock(mx, my, mz) == Blocks.OSCILLOSCOPE_FIELD_CONSOLE
                        || world.getBlock(mx, my, mz) == Blocks.RELAY_PYLON)
                        && world.electrical.isCellEnergized(mx, my, mz)) {
                    // ---- PHASE 10: RELAY CONSOLE LOG READER - a powered
                    // console plays the next unheard black-box log (one per
                    // console, ascending stratum order). Every log is a
                    // reward for engineering: a dark console plays nothing.
                    RelayLogs.LogEntry log = RelayLogs.nextFor(state.ledger);
                    if (log != null) {
                        RelayLogs.play(log, state.ledger);
                        state.toast("RELAY CONSOLE: " + log.logId() + " ARCHIVED");
                    }
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                    return;
                }
                if (rmbEdge && world.getBlock(mx, my, mz) == Blocks.CAMP_TRANSFORMER_BOX) {
                    // Sprint 3A: right-clicking the transformer box is the in-world
                    // manual breaker reset (solenoid clack + re-solve)
                    boolean was = world.electrical.breakerTripped;
                    world.electrical.resetBreaker();
                    state.audio.play(world, "breaker_reset", mx + 0.5, my + 1.0, mz + 0.5, was ? 1.2f : 0.5f);
                    state.toast(was ? "TRANSFORMER BREAKER RESET - GRID RE-SOLVING"
                            : "TRANSFORMER NOMINAL - " + world.electrical.telemetry());
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                } else if (rmbEdge && world.getBlock(mx, my, mz) == Blocks.ARC_CALIBRATION_LATHE) {
                    // ---- GROUP 6.5: the ARC CALIBRATION LATHE. Right-clicking
                    // the placed machine opens the calibration overlay (E=enhance,
                    // R=reforge, K/V=keep/revert, P=pin, O=overclock surge). ----
                    state.latheOpen = true;
                    state.latheX = mx; state.latheY = my; state.latheZ = mz;
                    state.latheBefore = null;
                    state.latheSurge = false;
                    state.toast("ARC CALIBRATION LATHE - " + world.electrical.telemetry());
                    state.audio.play(world, "ui", mx + 0.5, my + 1.0, mz + 0.5, 0.7f);
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                } else if (rmbEdge) {
                    if (heldId > 0 && heldStack != null && !heldStack.isEmpty()
                            && world.electrical.tryInsert(mx, my, mz, heldId, heldStack.count)) {
                        player.startSwing();
                        state.placeCd = PLACE_REPEAT;
                        if (survival) {
                            heldStack.count = 0;
                            state.inventory.clearSlot(state.slot);
                        }
                        state.toast("LOADED " + ItemRegistry.get().name(heldId) + " -> "
                                + world.electrical.status(mx, my, mz));
                    } else {
                        ItemStack out = world.electrical.tryExtract(mx, my, mz);
                        if (out != null) {
                            state.inventory.add(out.itemId, out.count);
                            player.startSwing();
                            state.placeCd = PLACE_REPEAT;
                            state.toast("EXTRACTED " + ItemRegistry.get().name(out.itemId) + " x" + out.count);
                        } else {
                            state.toast(world.electrical.status(mx, my, mz) + "  |  "
                                    + world.electrical.telemetry());
                        }
                    }
                }
            } else if (rmb && have) {
                if (rmbEdge) state.placeCd = 0;
                // ---- Phase 3A: reconstruction ghost snap-rebuild takes priority ----
                // right-clicking a ghost while holding the matching block restores it
                if (rmbEdge && world.ghosts != null && world.ghosts.trySnap(px, py, pz, heldId)) {
                    player.startSwing();
                    state.placeCd = PLACE_REPEAT;
                    if (survival) {
                        heldStack.count--;
                        if (heldStack.count <= 0) state.inventory.clearSlot(state.slot);
                    }
                } else if (heldId > 0 && ItemRegistry.get().category(heldId) == ItemRegistry.Category.CONSUMABLE) {
                    // Phase 8: enhanced potion tiers - drink for the real effect
                    if (rmbEdge) {
                        ItemRegistry.Potion po = ItemRegistry.get().def(heldId).potion;
                        if (po != null) {
                            player.drinkPotion(po.heal, po.stamina, po.potency, po.durationTicks);
                            state.toast("DRANK " + ItemRegistry.get().name(heldId)
                                    + "  +" + po.heal + " HP  +" + po.stamina + " STA  potency "
                                    + Math.round(po.potency * 100) + "%");
                            if (survival) {
                                heldStack.count--;
                                if (heldStack.count <= 0) state.inventory.clearSlot(state.slot);
                            }
                            player.startSwing();
                        }
                    }
                } else if (rmbEdge && heldId > 0 && ArmorRegistry.pieceFor(heldId) != null) {
                    // G5.5c: EQUIP the held ARMOR piece (the worn set stacks a
                    // flat defense reduction into Player.damage; equips are
                    // additive, a duplicate piece is refused)
                    ArmorRegistry.Piece pc = ArmorRegistry.pieceFor(heldId);
                    if (!state.equippedArmor.contains(heldId)) {
                        state.equippedArmor.add(heldId);
                        player.armorDefense += pc.defense;
                        state.toast("ARMOR EQUIPPED: " + ArmorRegistry.setTag(pc.set)
                                + " " + pc.slot.toUpperCase() + " MK" + pc.mk + " (DEF " + player.armorDefense + ")");
                    } else {
                        state.toast("Already wearing that piece (DEF " + player.armorDefense + ")");
                    }
                    player.startSwing();
                } else if (rmbEdge && heldId > 0 && ItemRegistry.capacitor(heldId) != null) {
                    // PHASE 10: EQUIP the held capacitor (30% of damage becomes
                    // its element; swapping unequips the old one)
                    player.capacitorId = heldId;
                    ItemRegistry.Capacitor cap = ItemRegistry.capacitor(heldId);
                    state.toast("CAPACITOR ARMED: " + cap.element + " (30% of damage, 0.5 rig per hit)");
                    player.startSwing();
                } else if (rmbEdge && heldId > 0 && ItemRegistry.relic(heldId) != null) {
                    // PHASE 10: EQUIP the held boss relic (one slot, rule-breaker)
                    String relicKey = ItemRegistry.relic(heldId);
                    player.relicId = heldId;
                    player.keystoneEquipped = "resonance_keystone".equals(relicKey);
                    state.toast(switch (relicKey) {
                        case "wardens_lamp" -> "WARDEN'S LAMP - charged heavy releases a Lumen flash";
                        case "dynamo_core_relic" -> "DYNAMO CORE - parries charge your next 3 hits with Arc";
                        case "abyssal_lens" -> "ABYSSAL LENS - parries deflect projectiles";
                        case "resonance_keystone" -> "RESONANCE KEYSTONE - light attacks alternate Lumen / Thermal";
                        default -> "RELIC EQUIPPED: " + relicKey;
                    });
                    player.startSwing();
                } else if (heldId > 0 && ItemRegistry.get().category(heldId) == ItemRegistry.Category.ARCHIVE) {
                    // Phase 8 archived_tablet fix: READ it (the most recently
                    // collected tablet's lore, else the default vignette) +
                    // journal it; with a solid face targeted, PLACE it as the
                    // glowing archived_tablet block instead
                    if (rmbEdge) {
                        boolean placed = false;
                        if (hit != null) {
                            int px2 = hit.x() + hit.nx(), py2 = hit.y() + hit.ny(), pz2 = hit.z() + hit.nz();
                            int cur = world.getBlock(px2, py2, pz2);
                            boolean fits = !Aabb.block(px2, py2, pz2).intersects(player.aabb());
                            if (Blocks.replaceable(cur) && cur != heldId && fits) {
                                journal.set(px2, py2, pz2, Blocks.ARCHIVED_TABLET);
                                if (world.ghosts != null) world.ghosts.notePlayerPlaced(px2, py2, pz2);
                                quests.placed++;
                                player.startSwing();
                                if (survival) {
                                    heldStack.count--;
                                    if (heldStack.count <= 0) state.inventory.clearSlot(state.slot);
                                }
                                state.toast("ARCHIVED TABLET SET INTO THE STRATA");
                                placed = true;
                            }
                        }
                        if (!placed) {
                            String lore = state.lastTabletLore != null ? state.lastTabletLore
                                    : "...THE LATTICE WENT QUIET. THE STRATA KEPT HUMMING. REBUILD UPWARD.";
                            state.toast("ARCHIVE TABLET: '" + lore + "'");
                        }
                    }
                } else {
                // anti-duplicate: only place when the target cell actually changed
                boolean newTarget = px != state.lastPx || py != state.lastPy || pz != state.lastPz;
                if (state.placeCd == 0 && (rmbEdge || newTarget)) {
                    int cur = world.getBlock(px, py, pz);
                    int id = heldId;
                    // PART 1: the DUAL-STATE mirror panel - placing against a
                    // WALL face plants the upright thin reflector (oriented to
                    // the wall); a floor/ceiling face keeps the flush walkable
                    // floor state. The upright is the rotatable reflector.
                    int placeOrient = -1;
                    if (id == Blocks.MIRROR_PANEL && hit != null && hit.ny() == 0) {
                        id = Blocks.MIRROR_PANEL_UPRIGHT;
                        placeOrient = Math.abs(hit.nx()) > 0 ? 1 : 3;   // panel plane parallel to the wall
                    } else if (id == Blocks.MIRROR_PANEL_UPRIGHT) {
                        // free placement (palette/creative): face the player
                        placeOrient = (int) (Math.floorMod((int) Math.round(Math.toDegrees(player.yaw)) / 90, 4));
                    }
                    if (id <= 0) {
                        // empty hand in survival: nothing to place
                    } else {
                        boolean fits = !Blocks.solid(id) || !Aabb.block(px, py, pz).intersects(player.aabb());
                        boolean support = placeSupportOk(px, py, pz, id);
                        if (Blocks.replaceable(cur) && cur != id && fits && support) {
                            journal.set(px, py, pz, id);
                            // GROUP 6.3: the shape rides placement ONLY when the
                            // block's MATERIAL admits forms (shapeLayers) and a
                            // Reshape Chisel is carried in survival. Otherwise a
                            // plain cube lands + a muted FORM LOCKED warning - the
                            // armed form selection is NEVER silently mutated.
                            if (world != null && state.heldShapeForm != 0 && Blocks.solid(id)) {
                                int chiselId = Tools.idOfKey("reshape_chisel");
                                boolean materialOk = Blocks.canShape(id);
                                boolean chiselOk = !survival || (chiselId > 0 && state.inventory.hasItem(chiselId));
                                if (materialOk && chiselOk) {
                                    // G5.3c: corner stitching - the placement and the 3D ghost
                                    // preview share the SAME resolver, so the ghost shows the exact
                                    // corner mesh before the click. G3.2: only THIS cell's word
                                    // changes - neighbors are read-only.
                                    int shapeWord = bf.world.ShapeStitcher.resolveCornerWord(world, px, py, pz,
                                            state.heldShapeForm, state.heldShapeOrient, state.heldHeightSteps * 2);
                                    world.setShape(px, py, pz, shapeWord);
                                    // G5.3b: the armed height offset rides placement (frac sidecar)
                                    if (state.heldHeightSteps > 0)
                                        world.setFrac(px, py, pz, state.heldHeightSteps * 2, false);
                                    if (survival && chiselId > 0
                                            && state.inventory.damageOne(chiselId, 1) >= 0)
                                        state.toast("RESHAPE CHISEL SPENT");
                                } else {
                                    state.formLockWarn = materialOk
                                            ? "SHAPING NEEDS A RESHAPE CHISEL - PLACED PLAIN CUBE"
                                            : "FORM LOCKED: CUBE ONLY FOR " + Blocks.name(id).toUpperCase();
                                    state.formLockWarnTicks = 160;
                                }
                            }
                            // PART 1: the upright reflector always stores its
                            // yaw quarter (the kit pass renders it rotated)
                            if (world != null && id == Blocks.MIRROR_PANEL_UPRIGHT && placeOrient >= 0)
                                world.setShape(px, py, pz, placeOrient << 6);
                            if (world.ghosts != null) world.ghosts.notePlayerPlaced(px, py, pz);
                            quests.placed++;
                            postPlaceStrainPreview(px, py, pz);
                            // G1.5: block placement knock
                            state.audio.play(world, "place", px + 0.5, py + 0.5, pz + 0.5, 0.9f);
                            player.startSwing();
                            state.placeCd = PLACE_REPEAT;
                            state.lastPx = px; state.lastPy = py; state.lastPz = pz;
                            // Phase 2B: survival consumes one item from the stack
                            if (survival) {
                                heldStack.count--;
                                if (heldStack.count <= 0) state.inventory.clearSlot(state.slot);
                            }
                        }
                    }
                }
                }
            } else state.lastPx = Integer.MIN_VALUE;
        } else state.lastPx = Integer.MIN_VALUE;

        // quest progress: biome discovery + depth, checked twice a second
        if (journal.tick % 10 == 0) {
            int bx = (int) Math.floor(player.x), bz = (int) Math.floor(player.z);
            quests.explore(bf.world.WorldGen.name(world.gen.biomeAt(bx, bz)), player.y);
            quests.tick();
            // the boss quest activates -> summon the Husk King
            if (quests.bossStageActive()) {
                if (!state.bossRisen) {
                    state.bossRisen = true;
                    Mob king = mobs.spawnBoss(world, player);
                    state.toast("THE HUSK KING RISES. FELL HIM.");
                    System.out.printf("[boss] Husk King spawned at %.1f,%.1f,%.1f%n", king.x, king.y, king.z);
                } else if (mobs.boss() == null) {
                    state.bossRisen = false;   // he fell/despawned: he rises again
                }
            }
        }
    }

    // ------------------------------------------------------------------ PHASE 10: heavy attack + elements

    /**
     * The HEAVY ATTACK (hold LMB >= 400 ms, cap 1.2 s): 28-40 canon damage
     * territory - x2.2 base damage, x3 poise, x1.75 crit synergy. The Breaker
     * Maul's charged heavy that lands on a strained structural block (stress
     * >= 0.75) forces the solver to re-validate it - the collapse the canon
     * describes when you bring a ruin down on something.
     */
    private void heavyAttack(double ex, double ey, double ez, double fx, double fy, double fz,
                             int heldId, ItemStack heldStack, boolean survival) {
        if (state.breakCd > 0) return;
        player.startSwing();
        player.cancelMining();
        double[] hitT = new double[1];
        Mob target = mobs.raycast(ex, ey, ez, fx, fy, fz, 3.4, hitT);
        ItemRegistry.Weapon w = ItemRegistry.weapon(heldId);
        float base = w != null ? w.damage : 2.0f + 0.25f * player.level;
        // charge 20..24 ticks scales 2.0x..2.6x (canon 28-40 on a 12-dmg light)
        float charge = 2.0f + 0.15f * Math.min(4, state.lmbHeldTicks - 20);
        double dmg = base * charge * (player.vy < -0.25 || player.sprinting() ? 1.35 : 1.0);
        float poise = (w != null ? w.poiseDamage : (float) (dmg * 1.2)) * 3.0f;
        Combat.Element elem = resolveElement();
        if (target != null) {
            state.damageNumbers.add(target.x, target.y + 1.1, target.z, (float) dmg, true);
            target.hurt(dmg, player.x, player.z, poise);
            if (elem != null && survival) {
                player.rig = Math.max(0, player.rig - Combat.RIG_COST_PER_ELEMENTAL_HIT);
                double bonus = Combat.applyElementalHit(world, mobs, target, elem, dmg * 0.3, poise * 0.3, 0);
                if (bonus > 0) state.damageNumbers.add(target.x, target.y + 1.4, target.z, (float) bonus, true);
            }
            renderer.particles.burst(world, (int) Math.floor(target.x), (int) Math.floor(target.y + 1),
                    (int) Math.floor(target.z), heldId, 24);
            state.hitstopTicks = 3;   // 65 ms canon window
            state.breakCd = 9;
            // G1.5: heavy slam release
            state.audio.play(world, "slam", target.x, target.y + 1.0, target.z, 1.3f);
            state.audio.play(world, "swing_heavy", player.x, player.y + 1.4, player.z, 0.9f);
            if (survival) player.onMeleeSwing(w != null ? w.staminaCost * 2f : 25f);
            state.toast("HEAVY STRIKE");
        } else if (hit != null) {
            // structural strike: the Breaker Maul stresses what it hits
            int bx = hit.x(), by = hit.y(), bz = hit.z();
            boolean maul = w != null && "breaker_maul".equals(ItemRegistry.get().key(heldId));
            float stress = world.structural.stressAt(bx, by, bz);
            if (maul && stress >= bf.phys.StructuralSystem.STRAIN_THRESHOLD) {
                world.structural.enqueue(bx, by, bz);
                state.toast("THE STRUCTURE SHUDDERS UNDER THE MAUL");
            }
            renderer.particles.burst(world, bx, by, bz, hit.id(), 14);
            state.hitstopTicks = 2;
            state.breakCd = 9;
            if (survival) player.onMeleeSwing(w != null ? w.staminaCost * 2f : 25f);
        }
        if (survival && heldStack.maxDurability > 0 && heldStack.damageItem(2)) {
            state.inventory.clearSlot(state.slot);
            state.toast(ItemRegistry.get().name(heldId) + " BROKE");
        }
        // PHASE 10: WARDEN'S LAMP - a charged heavy releases the canon Lumen
        // flash: light 14 in 4 m for 2 s, stripping Gloomed armor outright
        if ("wardens_lamp".equals(ItemRegistry.relic(player.relicId))) {
            double cx = ex, cy = ey, cz = ez;
            for (Mob other : mobs.mobsInRadius(cx, cy, cz, 4.0)) {
                if (other.dead) continue;
                if (other.gloomTagged) {
                    other.armor = 0;
                    other.armorStripped = true;
                    other.hurt(4, cx, cz, 0);
                }
            }
            state.hitstopTicks = Math.max(state.hitstopTicks, 3);
            state.toast("WARDEN'S LAMP FLASHES - THE GLOOM PEELS OFF");
        }
    }

    /**
     * Resolves the element of the current swing, in priority order:
     * Dynamo Core relic charges (parry-fueled Arc) > Resonance Keystone
     * (alternating Lumen/Thermal) > the equipped capacitor (30% share).
     * Returns null for a plain Kinetic swing.
     */
    private Combat.Element resolveElement() {
        if (player.relicArcCharges > 0) {
            player.relicArcCharges--;
            return Combat.Element.ARC;
        }
        if (player.keystoneEquipped) {
            player.keystoneAlt = !player.keystoneAlt;
            return player.keystoneAlt ? Combat.Element.LUMEN : Combat.Element.THERMAL;
        }
        if (player.capacitorId > 0) {
            ItemRegistry.Capacitor cap = ItemRegistry.capacitor(player.capacitorId);
            if (cap != null) return cap.element;
        }
        return null;
    }

    /** Stage C3: repairs one of the Great Sluice Dam's 3 macro turbines (the
     *  milestone-2 trigger: poi.turbines_repaired >= 3 reclaims the valley).
     *  Only the dam's registered turbine cells respond; generic waterwheels
     *  stay on the machine interaction path. */
    private void repairMacroTurbine(int mx, int my, int mz) {
        for (int i = 0; i < world.macroTurbines.size(); i++) {
            int[] t = world.macroTurbines.get(i);
            if (t[0] != mx || t[1] != my || t[2] != mz) continue;
            String key = "poi.turbine." + i;
            if (!state.ledger.getBool(key)) {
                state.ledger.setBool(key, true);
                int n = state.ledger.increment("poi.turbines_repaired");
                state.toast("SLUICE TURBINE REPAIRED (" + n + "/3) - HYDRO GRID LIVE");
                state.audio.play(world, "breaker_reset", mx + 0.5, my + 1.0, mz + 0.5, 1.0f);
            } else {
                state.toast("TURBINE ALREADY REPAIRED");
            }
            player.startSwing();
            state.placeCd = PLACE_REPEAT;
            return;
        }
    }

    /** Sprint 2A: opens the orbital loot pod at (x,y,z) - grants loot once and
     *  records {@code poi.loot.<packedPos> = true} in the WorldStateLedger;
     *  already-opened pods report EMPTY (no double grants across sessions). */
    private void openLootPod(int x, int y, int z) {
        String key = bf.world.save.WorldStateLedger.PREFIX_POI_LOOT
                + World.pack(x, y, z);
        if (state.ledger.getBool(key)) {
            state.toast("POD ALREADY SCAVENGED");
            return;
        }
        state.ledger.setBool(key, true);
        if (entities != null) {
            entities.spawnDrop(x + 0.5, y + 1.0, z + 0.5,
                    ItemRegistry.get().resolve("strata_core"), 1);
            entities.spawnDrop(x + 0.5, y + 1.2, z + 0.5,
                    ItemRegistry.get().resolve("copper_ore"), 4);
            entities.spawnDrop(x + 0.5, y + 0.8, z + 0.5,
                    ItemRegistry.get().resolve("coal"), 6);
        }
        renderer.particles.burst(world, x, y, z, Blocks.ORBITAL_LOOT_POD, 24);
        state.audio.play(world, "collapse", x + 0.5, y + 0.5, z + 0.5, 0.7f);
        state.toast("ORBITAL LOOT POD OPENED - SUPPLIES SECURED");
    }

    /**
     * Sprint 3A: POST-PLACE STRAIN PREVIEW-LITE. Immediately after a player
     * block placement, force-validate the local structural neighborhood and
     * flash an amber visor/HUD warning toast when the new cell (or a neighbor
     * it now loads) reads strain > 0.75.
     */
    private void postPlaceStrainPreview(int x, int y, int z) {
        if (world.structural == null) return;
        world.structural.forceValidate(x, y, z);
        float worst = 0f;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++)
                    worst = Math.max(worst, world.structural.stressAt(x + dx, y + dy, z + dz));
        if (worst > 0.75f)
            state.toast("VISOR WARNING: HIGH STRUCTURAL STRAIN ("
                    + String.format("%.0f", worst * 100f) + "%) - EXPECT CREAKS");
    }

    /** Flora/torch placement rules: needs ground, water, or free placement per support type. */
    private boolean placeSupportOk(int x, int y, int z, int id) {
        if (id <= 0 || Blocks.solid(id)) return true;
        String support = BlockRegistry.get().def(id).support();
        int below = world.getBlock(x, y - 1, z);
        switch (support) {
            case "ground" -> { return Blocks.solid(below) && below != Blocks.GLASS; }
            case "water" -> { return below == Blocks.WATER || world.getBlock(x, y, z) == Blocks.WATER; }
            case "waterSurface" -> { return below == Blocks.WATER && world.getBlock(x, y + 1, z) == 0; }
            default -> { return true; }
        }
    }

    // ------------------------------------------------------------------ screenshots

    public void screenshot() {
        int[] fw = new int[1], fh = new int[1];
        glfwGetFramebufferSize(window, fw, fh);
        int w = Math.max(1, fw[0]), h = Math.max(1, fh[0]);
        ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                int r = buf.get(i) & 255, g = buf.get(i + 1) & 255, b = buf.get(i + 2) & 255;
                img.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        try {
            File dir = new File("screenshots");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, "strata_" + System.currentTimeMillis() + ".png");
            ImageIO.write(img, "png", out);
            if ("1".equals(System.getenv("BF_DUMP_SCENE")))
                renderer.dumpScene(out.getAbsolutePath().replace(".png", "_scene.png"));
            state.toast("Screenshot: " + out.getName());
        } catch (Exception e) {
            state.toast("Screenshot failed: " + e.getMessage());
        }
    }

    /** --tp argument passed through from Main's arg parser (debug teleport). */
    public void setTeleportArg(String arg) { this.tpArg = arg; }

    // ------------------------------------------------------------------ GROUP 6: shape eligibility + Reshape Chisel + Calibration Lathe

    /** True when the currently held item is the Reshape Chisel. */
    private boolean heldIsChisel() {
        Tools.Def d = Tools.def(state.inventory.heldId(state.slot));
        return d != null && d.kind == Tools.Kind.CHISEL;
    }

    /** A chisel target: a placed, solid, shape-eligible block (not air/machine). */
    private boolean canChiselTarget(int x, int y, int z) {
        int id = world.getBlock(x, y, z);
        return id > 0 && Blocks.solid(id) && Blocks.canShape(id)
                && !world.electrical.isGridBlock(id);
    }

    /** GROUP 6.3: cycle a PLACED block's Core-12 form with the chisel (1 wear). */
    private void cyclePlacedShape(int x, int y, int z) {
        int cur = world.shapeAt(x, y, z);
        int form = cur & 0x3F, orient = (cur >> 6) & 0x3F;
        int next = (form + 1) % 13;
        world.setShape(x, y, z, next | (orient << 6));
        String[] fn = {"FULL CUBE", "HALF SLAB", "QUARTER PLATE", "STAIR", "SLOPE 45",
                "SLOPE CORNER", "CHAMFER", "COLUMN", "GIRDER", "CORBEL ARCH", "CHANNEL", "TRIM EDGE"};
        state.toast("RESHAPED -> " + (next == 0 ? "FULL CUBE" : fn[next - 1]));
        boolean survival = player.isSurvival();
        int chiselId = Tools.idOfKey("reshape_chisel");
        if (survival && chiselId > 0 && state.inventory.damageOne(chiselId, 1) >= 0)
            state.toast("RESHAPE CHISEL SPENT");
        state.audio.play(world, "place", x + 0.5, y + 0.5, z + 0.5, 0.7f);
        player.startSwing();
        state.placeCd = PLACE_REPEAT;
    }

    /** The lathe's live grid tier (real ElectricalSystem supply). */
    private Enhancement.LatheTier latheTier() {
        return Enhancement.tierFor(world.electrical.gridSupply());
    }

    /** The stack the lathe works on: the HELD tool/weapon. */
    private ItemStack latheTarget() {
        int heldId = state.inventory.heldId(state.slot);
        if (heldId < Tools.BASE) return null;
        ItemStack st = state.inventory.held(state.slot);
        return (st == null || st.isEmpty()) ? null : st;
    }

    /** GROUP 6.5: the Arc Calibration Lathe overlay keyboard. */
    private void handleLatheKey(int key, int mods) {
        if (Keybinds.is(Keybinds.InputAction.PAUSE, key) || key == GLFW_KEY_ESCAPE || key == GLFW_KEY_X) {
            closeLathe();
            return;
        }
        ItemStack target = latheTarget();
        Enhancement.LatheTier tier = latheTier();
        boolean survival = player.isSurvival();

        if (key == GLFW_KEY_E) {                                    // ENHANCE +1
            if (target == null) { state.toast("HOLD A WEAPON/TOOL TO CALIBRATE"); return; }
            String cat = Enhancement.catalystFor(target.enhLevel);
            int catId = ItemRegistry.get().resolve(cat);
            boolean have = !survival || state.inventory.hasItem(catId);
            Enhancement.OpResult r = Enhancement.enhance(target, tier, have, state.rng);
            if (r.ok) {
                if (survival) state.inventory.consume(catId, 1);
                state.audio.play(world, "enhance", state.latheX + 0.5, state.latheY + 1, state.latheZ + 0.5, 1f);
                state.toast("CALIBRATED +" + r.level + (target.enhLevel % 4 == 0 ? "  SUBSTAT SLOT UNLOCKED" : ""));
            } else {
                state.audio.play(world, "lathe_lock", state.latheX + 0.5, state.latheY + 1, state.latheZ + 0.5, 0.8f);
                state.toast(r.reason);
            }
        } else if (key == GLFW_KEY_R) {                             // REFORGE roll
            if (target == null) { state.toast("HOLD A WEAPON/TOOL TO CALIBRATE"); return; }
            if (state.latheBefore != null) { state.toast("COMMIT (K) OR REVERT (V) THIS ROLL FIRST"); return; }
            if (Enhancement.slotsAt(target.enhLevel) == 0) { state.toast("SUBSTATS UNLOCK AT +4"); return; }
            // the Overclock Surge raises the roll floor 0.70 -> 0.85 while armed
            float floor = 0.70f;
            if (state.latheSurge) {
                boolean armed = world.electrical.requestSurge(240f * (float) Enhancement.SURGE_MULT);
                if (!armed) {
                    state.audio.play(world, "breaker_trip", state.latheX + 0.5, state.latheY + 1, state.latheZ + 0.5, 1.3f);
                    state.toast("BREAKER TRIPPED - SURGE DEMAND EXCEEDS GRID SUPPLY");
                    state.latheSurge = false;
                    return;
                }
                floor = 0.85f;
            }
            state.latheBefore = Enhancement.reforge(target, tier, null, floor, state.rng);
            state.audio.play(world, "reforge", state.latheX + 0.5, state.latheY + 1, state.latheZ + 0.5, 1f);
            state.toast("REFORGE ROLLED - KEEP (K) OR REVERT (V)  |  CALIBRATION CHARGE "
                    + (target.pity) + "/10");
        } else if (key == GLFW_KEY_K) {                             // KEEP NEW
            if (state.latheBefore == null) { state.toast("NO PENDING ROLL TO KEEP"); return; }
            state.latheBefore = null;
            state.toast("KEPT NEW CALIBRATION");
        } else if (key == GLFW_KEY_V) {                             // REVERT OLD
            if (state.latheBefore == null) { state.toast("NO PENDING ROLL TO REVERT"); return; }
            Enhancement.revert(latheTarget(), state.latheBefore);
            state.latheBefore = null;
            state.toast("REVERTED TO PRIOR CALIBRATION");
        } else if (key == GLFW_KEY_P) {                             // MAGNETIC PIN
            if (target == null) { state.toast("HOLD A WEAPON/TOOL TO CALIBRATE"); return; }
            int cap = Enhancement.pinCap(tier);
            if (cap == 0) { state.toast("MAGNETIC PINS NEED A 450 W GRID"); return; }
            int slots = Math.min(Enhancement.slotsAt(target.enhLevel), 4);
            if (slots == 0) { state.toast("SUBSTATS UNLOCK AT +4"); return; }
            int toggled = -1;
            for (int i = 0; i < Math.min(slots, cap); i++) {
                if (!Enhancement.pinned(target, i)) { target.pins |= (1 << i); toggled = i; break; }
            }
            if (toggled < 0) {   // all allowed pins set: clear them
                target.pins = 0;
                state.toast("MAGNETIC PINS CLEARED");
            } else {
                state.toast("PIN LOCKED SUBSTAT SLOT " + (toggled + 1) + " (" + (cap - Integer.bitCount(target.pins)) + " LEFT)");
            }
        } else if (key == GLFW_KEY_O) {                             // OVERCLOCK SURGE
            state.latheSurge = !state.latheSurge;
            state.toast(state.latheSurge
                    ? "OVERCLOCK SURGE ARMED (2.5x WATTAGE, MIN ROLL 85%)"
                    : "OVERCLOCK SURGE OFF");
        } else if (key == GLFW_KEY_B) {                             // BREAKER RESET
            world.electrical.resetBreaker();
            state.audio.play(world, "breaker_reset", state.latheX + 0.5, state.latheY + 1, state.latheZ + 0.5, 1f);
            state.toast(world.electrical.telemetry());
        }
    }

    private void closeLathe() {
        // a pending roll auto-KEEPS on close (zero destruction: never bricked)
        state.latheBefore = null;
        state.latheOpen = false;
        state.latheSurge = false;
        state.toast("LATHE CLOSED");
    }
}
