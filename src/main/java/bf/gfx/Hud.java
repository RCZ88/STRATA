package bf.gfx;

import bf.entity.Mob;

import java.util.List;
import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.CombatFx;
import bf.game.GameState;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.game.Journal;
import bf.game.Quests;
import bf.game.Tools;
import bf.ui.Console;
import bf.world.Chunk;
import bf.world.World;
import org.lwjgl.opengl.GL45C;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.opengl.GL45C.*;
import static org.lwjgl.glfw.GLFW.glfwGetTime;

/**
 * STRATA Phase 2A: native-resolution tactical HUD.
 * Visual language: "Minimal Surface, Tactical Depth" - dark frosted
 * translucent panels (rgba(10,14,22,0.72)), crisp 1px amber/cyan accents,
 * sharp contrast over bright lava and dark RTX shadows.
 *
 * Components: bottom-left exploration/combat cluster (health with white
 * recent-damage trailing bar, stamina, poise, Suit Lux/gloom indicator with
 * idle auto-fade), top resonance compass strip, compact 9-slot hotbar with
 * counts/durability/name fade-in, boss health + poise bar, non-pausing
 * victory banner, quest tracker, F3 debug, toasts, console.
 */
public final class Hud {
    public boolean showControls = false;
    // ---- G4.4: collapsible quest tracker (top right) ----
    /** J toggles it; collapsed shows only the one-line title strip. */
    public boolean trackerCollapsed = false;
    // ---- G4.1: live stratum badge text (Main computes it every frame) ----
    /** e.g. "STRATUM 1 · SPILLWAY SHELF" - empty string hides the badge. */
    public String stratumBadge = "";
    /** PART 1: the stall watchdog (stall counters for the SYSTEM graph). */
    public bf.debug.StallWatchdog watchdog;
    /** PART 1: the F3/F4 profiler graphs (frame-time / GPU / heap+CPU). */
    public final ProfilerOverlay profiler = new ProfilerOverlay();
    public final Ui2D ui;

    // palette
    private static final float[] PANEL_BG = {0.039f, 0.055f, 0.086f};   // #0A0E16
    private static final float PANEL_A = 0.72f;
    private static final float[] AMBER = {1.00f, 0.72f, 0.29f};     // state only (voltage/current)
    private static final float[] CYAN = {0.36f, 0.86f, 0.96f};      // compass only (optic signal)
    private static final float[] RED = {0.92f, 0.16f, 0.18f};       // crimson: damage/overheat only
    private static final float[] WHITE = {1f, 1f, 1f};
    /** Round 5 Pillar 4: ACHROMATIC UI chrome - frosted neutral grey/white
     *  panels. Amber and cyan belong to the WORLD emissives (voltage / optic);
     *  UI color only ever means a state. The compass keeps its single optic
     *  hue (Loom-Keeper signal) per the Art Direction Playbook. */
    private static final float[] NEUTRAL = {0.62f, 0.66f, 0.72f};   // #9FA8B8-ish steel grey
    private static final float[] BAR_LIGHT = {0.90f, 0.92f, 0.95f}; // achromatic stat fill

    public Hud(Renderer renderer) {
        ui = new Ui2D(new Shader("hud"));
        ui.setAtlas(renderer.atlas.albedoTexture());
        this.rendererRef = renderer;
    }
    private final Renderer rendererRef;

    private static final String[] LETTERS = {
            ".XXX.|X...X|X...X|XXXXX|X...X|X...X|X...X", // A
            "XXXX.|X...X|X...X|XXXX.|X...X|X...X|XXXX.", // B
            ".XXXX|X....|X....|X....|X....|X....|.XXXX", // C
            "XXXX.|X...X|X...X|X...X|X...X|X...X|XXXX.", // D
            "XXXXX|X....|X....|XXXX.|X....|X....|XXXXX", // E
            "XXXXX|X....|X....|XXXX.|X....|X....|X....", // F
            ".XXXX|X....|X....|X..XX|X...X|X...X|.XXXX", // G
            "X...X|X...X|X...X|XXXXX|X...X|X...X|X...X", // H
            "XXXXX|..X..|..X..|..X..|..X..|..X..|XXXXX", // I
            "..XXX|...X.|...X.|...X.|...X.|X..X.|.XX..", // J
            "X...X|X..X.|X.X..|XX...|X.X..|X..X.|X...X", // K
            "X....|X....|X....|X....|X....|X....|XXXXX", // L
            "X...X|XX.XX|X.X.X|X.X.X|X...X|X...X|X...X", // M
            "X...X|XX..X|X.X.X|X..XX|X...X|X...X|X...X", // N
            ".XXX.|X...X|X...X|X...X|X...X|X...X|.XXX.", // O
            "XXXX.|X...X|X...X|XXXX.|X....|X....|X....", // P
            ".XXX.|X...X|X...X|X...X|X.X.X|X..X.|.XX.X", // Q
            "XXXX.|X...X|X...X|XXXX.|X.X..|X..X.|X...X", // R
            ".XXXX|X....|X....|.XXX.|....X|....X|XXXX.", // S
            "XXXXX|..X..|..X..|..X..|..X..|..X..|..X..", // T
            "X...X|X...X|X...X|X...X|X...X|X...X|.XXX.", // U
            "X...X|X...X|X...X|X...X|X...X|.X.X.|..X..", // V
            "X...X|X...X|X...X|X.X.X|X.X.X|XX.XX|X...X", // W
            "X...X|X...X|.X.X.|..X..|.X.X.|X...X|X...X", // X
            "X...X|X...X|.X.X.|..X..|..X..|..X..|..X..", // Y
            "XXXXX|....X|...X.|..X..|.X...|X....|XXXXX", // Z
            ".XXX.|X...X|X..XX|X.X.X|XX..X|X...X|.XXX.", // 0
            "..X..|.XX..|..X..|..X..|..X..|..X..|XXXXX", // 1
            ".XXX.|X...X|....X|...X.|..X..|.X...|XXXXX", // 2
            "XXXX.|....X|....X|.XXX.|....X|....X|XXXX.", // 3
            "...X.|..XX.|.X.X.|X..X.|XXXXX|...X.|...X.", // 4
            "XXXXX|X....|X....|XXXX.|....X|....X|XXXX.", // 5
            ".XXX.|X....|X....|XXXX.|X...X|X...X|.XXX.", // 6
            "XXXXX|....X|...X.|..X..|..X..|..X..|..X..", // 7
            ".XXX.|X...X|X...X|.XXX.|X...X|X...X|.XXX.", // 8
            ".XXX.|X...X|X...X|.XXXX|....X|....X|.XXX.", // 9
            ".....|.....|.....|.....|.....|.....|.....", // space fallback
            ".....|.....|.....|.....|.....|.XX..|.XX..", // .
            ".....|.....|.....|.....|.XX..|.X...|X....", // ,
            ".....|.XX..|.XX..|.....|.XX..|.XX..|.....", // :
            "..X..|..X..|..X..|..X..|..X..|.....|..X..", // !
            ".XXX.|X...X|....X|..XX.|..X..|.....|..X..", // ?
            ".....|..X..|..X..|XXXXX|..X..|..X..|.....", // +
            ".....|.....|.....|XXXXX|.....|.....|.....", // -
            "....X|...X.|..X..|..X..|.X...|X....|.....", // /
            "XX..X|XX..X|...X.|..X..|.X...|X..XX|X..XX", // %
            "..X..|..X..|.....|.....|.....|.....|.....", // '
            "...X.|..X..|..X..|..X..|..X..|..X..|...X.", // (
            ".X...|..X..|..X..|..X..|..X..|..X..|.X...", // )
            "..XX.|..X..|..X..|..X..|..X..|..X..|..XX.", // [
            ".XX..|..X..|..X..|..X..|..X..|..X..|.XX..", // ]
            "...X.|..X..|.X...|X....|.X...|..X..|...X.", // <
            ".X...|..X..|...X.|....X|...X.|..X..|.X...", // >
            ".....|.....|XXXXX|.....|XXXXX|.....|.....", // =
            "..X..|..X..|..X..|..X..|..X..|..X..|..X..", // |
            ".X.X.|.X.X.|.....|.....|.....|.....|.....", // "
            ".X.X.|XXXXX|.X.X.|.X.X.|XXXXX|.X.X.|.....", // #
            ".....|X.X.X|.XXX.|XXXXX|.XXX.|X.X.X|.....", // *
            ".XXX.|X...X|X.XXX|X.X.X|X.XX.|X....|.XXXX", // @
            ".....|.....|.....|.....|.....|.....|XXXXX", // _
            "..X..|.X.X.|X...X|.....|.....|.....|.....", // ^
    };

    private int fontTex;
    private final int[] cells = new int[128];

    public void init() {
        buildFont();
        ui.setFont(fontTex, cells);
        // the atlas is uploaded in Renderer.init() which may run AFTER this Hud
        // was constructed - rebind the real texture id here so block icons work
        ui.setAtlas(rendererRef.atlas.albedoTexture());
    }

    private void buildFont() {
        fontTex = buildFont(cells);
    }

    /** PHASE 1.2: static font bake (shared with the boot overlay - the same
     *  96x32 5x7 cell font + the same cell packing Ui2D reads). Writes the
     *  packed u/v cells into {@code cells} and returns the GL texture id. */
    public static int buildFont(int[] cells) {
        java.util.Arrays.fill(cells, 0);
        // font texture: 96x32, 16x4 cells of 6x8
        ByteBuffer px = ByteBuffer.allocateDirect(96 * 32).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 96 * 32; i++) px.put((byte) 0);
        for (int gi = 0; gi < LETTERS.length && gi < 96; gi++) {
            int col = gi % 16, row = gi / 16;
            int cellX = col * 6, cellY = row * 8;
            String[] rows = LETTERS[gi].split("\\|");
            for (int y = 0; y < 7 && y < rows.length; y++) {
                String r5 = rows[y];
                for (int x = 0; x < 5; x++) {
                    if (r5.charAt(x) == 'X') {
                        px.put((cellY + y) * 96 + cellX + x, (byte) 255);
                    }
                }
            }
            int ch;
            if (gi < 26) ch = 'A' + gi;
            else if (gi < 36) ch = '0' + (gi - 26);
            else if (gi == 36) ch = ' ';
            else if (gi == 37) ch = '.';
            else if (gi == 38) ch = ',';
            else if (gi == 39) ch = ':';
            else if (gi == 40) ch = '!';
            else if (gi == 41) ch = '?';
            else if (gi == 42) ch = '+';
            else if (gi == 43) ch = '-';
            else if (gi == 44) ch = '/';
            else if (gi == 45) ch = '%';
            else if (gi == 46) ch = '\'';
            else if (gi == 47) ch = '(';
            else if (gi == 48) ch = ')';
            else if (gi == 49) ch = '[';
            else if (gi == 50) ch = ']';
            else if (gi == 51) ch = '<';
            else if (gi == 52) ch = '>';
            else if (gi == 53) ch = '=';
            else if (gi == 54) ch = '|';
            else if (gi == 55) ch = '"';
            else if (gi == 56) ch = '#';
            else if (gi == 57) ch = '*';
            else if (gi == 58) ch = '@';
            else if (gi == 59) ch = '_';
            else if (gi == 60) ch = '^';
            else continue;
            cells[ch] = (cellY << 16) | cellX;
        }
        px.rewind();
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, 96, 32, 0, GL_RED, GL_UNSIGNED_BYTE, px);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glBindTexture(GL_TEXTURE_2D, 0);
        return tex;
    }

    /** PHASE 1.2: convenience for early-boot callers (the BootOverlay): bakes
     *  the font into a fresh cells array and returns {textureId}. */
    public static int[] buildFontTexture() {
        int[] cells = new int[128];
        int tex = buildFont(cells);
        return new int[]{tex};
    }

    // ------------------------------------------------------------------ tactical surface helpers

    /** Frosted tactical panel: dark translucent fill + crisp 1px accent frame. */
    private void panelTac(float x, float y, float w, float h, float[] accent, float bgAlpha) {
        ui.rect(x, y, w, h, PANEL_BG[0], PANEL_BG[1], PANEL_BG[2], bgAlpha);
        ui.rect(x, y, w, 1, accent[0], accent[1], accent[2], 0.85f);          // top accent
        ui.rect(x, y + h - 1, w, 1, accent[0] * 0.45f, accent[1] * 0.45f, accent[2] * 0.45f, 0.7f);
        ui.rect(x, y, 1, h, accent[0] * 0.7f, accent[1] * 0.7f, accent[2] * 0.7f, 0.6f);
        ui.rect(x + w - 1, y, 1, h, accent[0] * 0.7f, accent[1] * 0.7f, accent[2] * 0.7f, 0.6f);
    }

    /** Horizontal stat bar inside a 1px frame. */
    private void statBar(float x, float y, float w, float h, float frac,
                         float[] color, float[] accent, float alpha) {
        frac = Math.clamp(frac, 0f, 1f);
        ui.rect(x, y, w, h, 0.05f, 0.07f, 0.11f, 0.85f * alpha);
        ui.rect(x + 1, y + 1, (w - 2) * frac, h - 2, color[0], color[1], color[2], alpha);
        // right edge glint at the fill line
        if (frac > 0.01f && frac < 1f)
            ui.rect(x + 1 + (w - 2) * frac - 1, y + 1, 1, h - 2,
                    Math.min(1, color[0] + 0.35f), Math.min(1, color[1] + 0.35f), Math.min(1, color[2] + 0.35f), alpha);
        ui.rect(x, y, w, 1, accent[0], accent[1], accent[2], 0.55f * alpha);
        ui.rect(x, y + h - 1, w, 1, accent[0], accent[1], accent[2], 0.55f * alpha);
    }

    // ------------------------------------------------------------------ animation state

    private float dispHealth = Player.MAX_HEALTH;   // smoothed health
    private float trailHealth = Player.MAX_HEALTH;  // delayed white trailing bar
    private double trailAt = -10;                   // when damage was taken (trail waits a beat)
    private double lastFrameT = -1;
    private double fullSince = -1;                  // stamina+poise full continuously since
    private double combatSince = -1;                // last damage/stun moment
    private int lastSlot = -1;
    private double slotChangedAt = -10;

    /** Live electrical grid telemetry line for the CURRENT visor badge (Main sets it). */
    public String gridTelemetry = "";

    /** Round 5 Pillar 4: aimed-machine bottleneck state for the shape-first
     *  icons (Main sets it): "", "CLOG", "BROWNOUT", "MISSING_INPUT", "OVERHEAT". */
    public String machineStatus = "";

    /** Phase 4: world-anchored damage numerals (called from Main AFTER hud.render
     *  at native res; text is never tonemapped or blurred). */
    public void renderDamageNumbers(GameState state, org.joml.Matrix4f vp, int width, int height) {
        if (state == null || state.damageNumbers.isEmpty()) return;
        float sc = Math.max(1.6f, height / 480f);
        ui.begin(width, height);
        state.damageNumbers.render(ui, vp, width, height, sc);
        ui.end();
    }

    // ------------------------------------------------------------------ game HUD

    /** G4.3: the boss HUD (bar + bearing locator) shows only inside the 96 m
     *  combat envelope; beyond it the boss is hidden/away, not fought. */
    public static final double BOSS_HUD_RANGE = 96.0;

    /** Public so the headless tests pin the exact gating contract. */
    public static boolean bossHudGate(Player player, Mob boss) {
        if (player == null || boss == null || boss.dead) return false;
        double dx = boss.x - player.x, dy = boss.y - player.y, dz = boss.z - player.z;
        // G5.2b: the gate scales with the anchor boss's worldScale (a 14 m
        // colossus reads its bar from further away than a 1 m mob boss)
        double r = BOSS_HUD_RANGE * boss.worldScale();
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    public void render(int width, int height, Player player, float alpha, int fps, boolean debug,
                       boolean grabbed, World world, GameState state, Journal journal,
                       boolean rewinding, float rewindFrac, int particlesLive, String toast, Quests quests,
                       int mobsAlive, Mob boss) {
        ui.begin(width, height);
        float sc = Math.max(1.6f, height / 480f);
        double now = glfwGetTime();
        float dt = lastFrameT < 0 ? 0.016f : (float) Math.min(0.1, now - lastFrameT);
        lastFrameT = now;

        // hurt flash / death overlay
        if (player.hurtFlash > 0) {
            float a = Math.min(0.45f, player.hurtFlash / 14f * 0.45f);
            ui.rect(0, 0, width, height, 0.55f, 0.02f, 0.02f, a);
        }
        if (player.deathTick >= 0) {
            ui.rect(0, 0, width, height, 0.25f, 0.0f, 0.0f, 0.45f);
            ui.textC(width / 2f, height / 2f - 20, "YOU DIED", 1, 0.15f, 0.1f, 1, sc * 2.4f);
            ui.textC(width / 2f, height / 2f + 16, player.lastDamageCause.toUpperCase(), 1, 0.8f, 0.75f, 0.9f, sc);
            ui.textC(width / 2f, height / 2f + 16 + 12 * sc, "RESPAWNING...", 0.9f, 0.9f, 0.9f, 0.9f, sc);
            ui.end();
            return;
        }

        // crosshair
        if (grabbed) {
            float cx = width / 2f, cy = height / 2f;
            ui.rect(cx - 8 * sc * 0.5f, cy - 0.5f, 8 * sc, 1.2f, 1, 1, 1, 0.85f);
            ui.rect(cx - 0.6f, cy - 8 * sc * 0.5f, 1.2f, 8 * sc, 1, 1, 1, 0.85f);
        }

        // ---- bottom-center hotbar (compact, counts + durability + name fade) ----
        float slotSize = 30 * Math.max(1.0f, height / 540f);
        float total = slotSize * 9 + 8 * 2;
        float hx = width / 2f - total / 2, hy = height - slotSize - 8;
        if (state.slot != lastSlot) { lastSlot = state.slot; slotChangedAt = now; }
        panelTac(hx - 6, hy - 6, total + 12, slotSize + 12, NEUTRAL, PANEL_A);
        BlockRegistry reg = BlockRegistry.get();
        for (int i = 0; i < 9; i++) {
            float x = hx + i * (slotSize + 2);
            boolean sel = i == state.slot;
            if (sel) {
                ui.rect(x - 2, hy - 2, slotSize + 4, slotSize + 4, WHITE[0], WHITE[1], WHITE[2], 0.9f);
            }
            ui.rect(x, hy, slotSize, slotSize, 0.10f, 0.11f, 0.14f, 0.85f);
            ItemStack s = state.inventory.get(i);
            if (!s.isEmpty()) {
                int id = s.itemId;
                if (id >= Tools.BASE) {
                    // GROUP 6: tools/materials get their authored vector GLYPH
                    // icons (chisel/sword/pickaxe/billet/...) - and weapons with
                    // gear state show the enhancement level pip
                    ItemIcons.draw(ui, x + 3, hy + 2, slotSize - 6, id, -1, -1,
                            Tools.def(id) != null ? Tools.def(id).layer
                                    : (ItemRegistry.get().def(id) != null ? ItemRegistry.get().def(id).layer : -1));
                } else if (id > 0) {
                    BlockRegistry.Def d = reg.def(id);
                    // GROUP 6: machine blocks project their own boxmodel icon
                    ItemIcons.draw(ui, x + 3, hy + 2, slotSize - 6, id, d.layerTop, d.layerSide, -1);
                }
                // GROUP 6: enhancement level pip (+N) on calibrated gear
                if (id >= Tools.BASE && s.enhLevel > 0)
                    ui.textC(x + slotSize - 8, hy + 4, "+" + s.enhLevel, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.95f, sc * 0.8f);
                // stack count
                if (s.count > 1)
                    ui.textC(x + slotSize - 8, hy + slotSize - 9, String.valueOf(s.count), 1, 1, 1, 0.95f, sc * 0.8f);
                // durability bar
                if (s.maxDurability > 0 && s.durability < s.maxDurability) {
                    float frac = (float) s.durability / s.maxDurability;
                    float dw = (slotSize - 6) * frac;
                    float dr = 1f - frac, dg = 0.25f + frac * 0.7f;
                    ui.rect(x + 3, hy + slotSize - 4, slotSize - 6, 2, 0.1f, 0.1f, 0.1f, 0.9f);
                    ui.rect(x + 3, hy + slotSize - 4, dw, 2, dr, dg, 0.1f, 0.95f);
                }
            }
        }
        // item name fade-in on slot switch
        float nameAlpha = (float) Math.clamp(1.0 - (now - slotChangedAt - 0.9) / 0.7, 0, 1);
        if (nameAlpha > 0.01f) {
            ItemStack hs = state.inventory.held(state.slot);
            String heldName = hs.isEmpty() ? "EMPTY HAND" : ItemRegistry.get().name(hs.itemId);
            ui.textC(width / 2f, hy - 14 * sc, heldName, 1, 1, 0.92f, 0.95f * nameAlpha, sc);
        }

        // ---- bottom-left exploration & combat cluster ----
        float clw = 168 * Math.max(1.0f, height / 620f);
        float clx = 10, clH = 106 * Math.max(1.0f, height / 620f);   // PHASE 10: +rig bar + charge row
        float cly = height - slotSize - 18 - clH;

        // smooth health + trailing bar animation
        float hp = player.health;
        dispHealth += (hp - dispHealth) * Math.min(1f, dt * 12f);
        if (hp < trailHealth) {
            if (now - trailAt > 0.35) trailHealth += (hp - trailHealth) * Math.min(1f, dt * 5f);
        } else {
            trailHealth = hp;
        }
        if (hp < trailHealth && hp < dispHealth && trailAt < now - 0.9) trailAt = now;
        if (state.fx.damage > 0.02f) combatSince = now;

        // idle auto-fade: bars full + out of combat > 4s -> gently fade
        boolean full = player.stamina >= Player.MAX_STAMINA - 0.5f && player.poise >= Player.MAX_POISE - 0.5f;
        if (full) { if (fullSince < 0) fullSince = now; } else fullSince = -1;
        float fade = 1f;
        if (full && fullSince > 0 && now - fullSince > 4.0) {
            fade = Math.max(0.30f, 1f - (float) ((now - fullSince - 4.0) / 1.2));
        }
        float[] hpColor = hp < Player.MAX_HEALTH * 0.3 ? RED : BAR_LIGHT;

        panelTac(clx, cly, clw, clH, NEUTRAL, PANEL_A);
        float bw = clw - 20;
        float bx = clx + 10;
        float rowY = cly + 8;
        float barH = Math.max(6, 7 * Math.max(1.0f, height / 720f));
        // health: white trailing bar shows recent damage
        statBar(bx, rowY, bw, barH, trailHealth / Player.MAX_HEALTH, new float[]{0.92f, 0.92f, 0.95f}, NEUTRAL, 1f);
        statBar(bx, rowY, bw, barH, dispHealth / Player.MAX_HEALTH, hpColor, NEUTRAL, 1f);
        ui.text(bx + 2, rowY + barH + 2, "VITALS", 0.55f, 0.62f, 0.75f, 0.9f, sc * 0.62f);
        ui.text(bx + bw - 34, rowY + barH + 2, hp + "/" + Player.MAX_HEALTH, 1f, 0.9f, 0.9f, 0.95f, sc * 0.62f);
        rowY += barH + 11 * sc * 0.62f + 4;
        // stamina (achromatic fill - amber belongs to the world's voltage channel)
        statBar(bx, rowY, bw, barH, player.stamina / Player.MAX_STAMINA, BAR_LIGHT, NEUTRAL, fade);
        ui.text(bx + 2, rowY + barH + 2, "STAMINA", 0.55f, 0.62f, 0.75f, 0.9f * fade, sc * 0.62f);
        rowY += barH + 11 * sc * 0.62f + 4;
        // poise (achromatic)
        statBar(bx, rowY, bw, barH, player.poise / Player.MAX_POISE, BAR_LIGHT, NEUTRAL, fade);
        ui.text(bx + 2, rowY + barH + 2, "POISE", 0.55f, 0.62f, 0.75f, 0.9f * fade, sc * 0.62f);
        if (player.staggered())
            ui.text(bx + bw - 60, rowY + barH + 2, "STAGGERED", 1f, 0.55f, 0.15f, 0.95f, sc * 0.62f);
        rowY += barH + 11 * sc * 0.62f + 4;
        // PHASE 10: RIG CHARGE - the battery behind lantern, breath, visor and
        // elemental hits; refills inside grid light >= 12 or a tether aura
        statBar(bx, rowY, bw, barH, player.rig / Math.max(1f, player.rigMax), Ui2D.CYAN, NEUTRAL, fade);
        ui.text(bx + 2, rowY + barH + 2, "RIG CHARGE", 0.55f, 0.62f, 0.75f, 0.9f * fade, sc * 0.62f);
        if (player.healChannelTicks > 0)
            ui.text(bx + bw - 62, rowY + barH + 2, "HEALING", 0.4f, 0.95f, 0.45f, 0.95f, sc * 0.62f);
        rowY += barH + 11 * sc * 0.62f + 4;
        // PHASE 10: heal charges (3 squares) + the elemental status line -
        // read the statuses HERE, feel them in the world (Wet drips, Burning
        // glows, Shocked crackles - the icons are the backup cue, never the
        // only one)
        for (int hc = 0; hc < 3; hc++) {
            boolean on = hc < player.healCharges;
            ui.rect(bx + hc * 10, rowY + 1, 7, 7,
                    on ? 0.4f : 0.12f, on ? 0.95f : 0.12f, on ? 0.45f : 0.14f, 0.9f);
        }
        int statusX = (int) bx + 36;
        if (player.dimmedTicks > 0) {
            ui.text(statusX, rowY, "DIMMED", 0.75f, 0.45f, 0.95f, 0.95f, sc * 0.62f);
            statusX += 44;
        }
        if (player.blocking) {
            ui.text(statusX, rowY, "GUARD", 0.9f, 0.9f, 0.95f, 0.95f, sc * 0.62f);
            statusX += 42;
        }
        if (player.capacitorId > 0) {
            ItemRegistry.Capacitor cap = ItemRegistry.capacitor(player.capacitorId);
            if (cap != null) {
                float[] ec = bf.game.Combat.color(cap.element);
                ui.text(statusX, rowY, cap.element.toString(), ec[0], ec[1], ec[2], 0.95f, sc * 0.62f);
                statusX += 52;
            }
        }
        if (player.relicId > 0 && player.relicArcCharges > 0)
            ui.text(statusX, rowY, "ARC x" + player.relicArcCharges, Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 0.95f, sc * 0.62f);
        // Suit Lux / Gloom exposure indicator
        float lux = 1f - Math.clamp(state.fx.gloom, 0f, 1f);
        float luxY = cly + clH - barH - 6;
        statBar(bx, luxY, bw, 4, lux, BAR_LIGHT, NEUTRAL, 0.9f);
        ui.text(bx + 2, luxY - 9 * sc * 0.6f, "SUIT LUX / GLOOM", 0.5f, 0.58f, 0.72f, 0.85f, sc * 0.55f);

        // ---- top resonance compass strip ----
        drawCompass(width, height, sc, world, player, boss);

        // ---- Round 5 Pillar 4: diegetic visor edge framing while a lens is
        // active - thin achromatic hardware brackets at the screen corners so
        // telemetry reads as coming through the Rig's optics. ----
        if (state.visorMode != 0) {
            float m = 10 * Math.max(1.0f, height / 720f), L = 22 * Math.max(1.0f, height / 720f);
            float a = 0.30f + 0.10f * (float) Math.sin(now * 2.2);
            float[][] cs = {{m, m}, {width - m - 4, m}, {m, height - m - 4}, {width - m - 4, height - m - 4}};
            for (float[] c : cs) {
                ui.rect(c[0], c[1], L, 1, 1, 1, 1, a);
                ui.rect(c[0], c[1], 1, L, 1, 1, 1, a);
            }
        }

        // ---- Round 5 Pillar 4: shape-first machine bottleneck icon (aimed
        // machine or under the CURRENT visor). Silhouette carries the meaning;
        // color is redundant reinforcement (crimson ONLY for overheat). ----
        drawMachineStatusIcon(width, height, machineStatus, sc);

        // quest tracker (top right) - G4.4: collapsible (J)
        if (quests != null) {
            String qt = (trackerCollapsed ? "QUEST (J): " : "QUEST: ") + quests.title();
            String qg = quests.goal() + "   " + quests.progress();
            float tw = Math.max(ui.textWidth(qt, sc), trackerCollapsed ? 0 : ui.textWidth(qg, sc)) + 20;
            float th = trackerCollapsed ? 18 : 40;
            panelTac(width - tw - 10, 40, tw, th, NEUTRAL, PANEL_A);
            ui.text(width - tw, 46, qt, 1, 1, 1, 1, sc);
            if (!trackerCollapsed) {
                ui.text(width - tw, 46 + 11 * sc, qg, 0.85f, 0.92f, 1, 0.9f, sc);
            }
        }

        // ---- G4.1: live stratum badge (top-right corner strip, above the
        // quest tracker; the visor badge owns the 88+ band below it) ----
        if (!stratumBadge.isEmpty()) {
            float bw4 = ui.textWidth(stratumBadge, sc * 0.78f) + 14;
            panelTac(width - bw4 - 10, 22, bw4, 16, NEUTRAL, 0.62f);
            ui.textC(width - bw4 / 2f - 10, 26, stratumBadge,
                    0.72f, 0.92f, 0.78f, 0.92f, sc * 0.78f);
        }

        // ---- G3.1 + G5.3: VISUAL SHAPE STRIP (above the hotbar) ----
        // A compact icon strip of the chisel forms with the ACTIVE form
        // highlighted, plus the live height offset + the exit keys - the
        // current shape state is ALWAYS visible while a non-cube form is
        // armed, so the build can never silently drift.
        if (state.heldShapeForm != 0) {
            String[] fn = {"HALF SLAB", "QUARTER PLATE", "STAIR", "SLOPE 45",
                    "SLOPE CORNER", "CHAMFER", "COLUMN", "GIRDER", "CORBEL ARCH", "CHANNEL", "TRIM EDGE"};
            // the strip: CUBE (always first) + the 11 authored forms
            String[] names = new String[fn.length + 1];
            names[0] = "CUBE";
            System.arraycopy(fn, 0, names, 1, fn.length);
            String[] shorts = {"CUBE", "SLAB", "PLATE", "STAIR", "SLOPE", "CORNER",
                    "CHAM", "COL", "GIRDER", "ARCH", "CHAN", "TRIM"};
            float cellW = 34 * sc * 0.72f + 6;
            float stripW = shorts.length * cellW + 8;
            float fy2 = hy - 34 * Math.max(1.0f, height / 540f);
            float sx = width / 2f - stripW / 2;
            panelTac(sx, fy2, stripW, 15, NEUTRAL, PANEL_A * 0.9f);
            for (int i = 0; i < shorts.length; i++) {
                boolean active = (i == state.heldShapeForm);
                float cx = sx + 4 + i * cellW + cellW / 2 - 3;
                ui.textC(cx, fy2 + 4, shorts[i],
                        active ? 0.31f : 0.62f, active ? 0.92f : 0.62f, active ? 0.98f : 0.55f, active ? 0.95f : 0.7f,
                        sc * 0.62f);
            }
            // the live state line: form word + orient + HEIGHT + keys
            String form = "FORM: " + fn[Math.max(0, state.heldShapeForm - 1)]
                    + "  ·  ORIENT " + state.heldShapeOrient
                    + String.format("  ·  HEIGHT +%.2f", state.heldHeightSteps * 0.25)
                    + "  ·  V CYCLES · R ROTATES · Y/T HEIGHT · X/ESC EXIT";
            float fw2 = ui.textWidth(form, sc * 0.72f) + 16;
            float fx2 = width / 2f - fw2 / 2, fy3 = fy2 - 16 * Math.max(1.0f, height / 540f);
            panelTac(fx2, fy3, fw2, 14, NEUTRAL, PANEL_A * 0.9f);
            ui.textC(width / 2f, fy3 + 3, form, 1f, 0.9f, 0.55f, 0.95f, sc * 0.72f);
        }

        // ---- PHASE 10: bark / relay-log SUBTITLE BAND (bottom center) ----
        // The hub NPC bodies are Design Bridge briefs, so every line arrives
        // over the rig radio - the [RADIO] mark is the diegetic static burst.
        {
            bf.game.Barks.Line line = bf.game.Barks.poll(now);
            if (line != null) {
                String prefix = line.radio ? "[RADIO] " : "";
                // manual wrap at ~64% screen width (Ui2D has no layout engine
                // here - same forced-wrap rule the menu stack uses)
                List<String> rows = new java.util.ArrayList<>();
                for (String word : (prefix + line.speaker + ": " + line.text).split(" ")) {
                    String cand = rows.isEmpty() ? word : rows.get(rows.size() - 1) + " " + word;
                    if (!rows.isEmpty() && ui.textWidth(cand, sc * 0.85f) > width * 0.62f) rows.add(word);
                    else if (rows.isEmpty()) rows.add(word);
                    else rows.set(rows.size() - 1, cand);
                }
                float lh = 15 * sc * 0.85f;
                float bandH = rows.size() * lh + 14;
                float bandY = height - slotSize - 34 - bandH;
                panelTac(width / 2f - width * 0.32f, bandY, width * 0.64f, bandH, NEUTRAL, PANEL_A * 0.85f);
                float ry = bandY + 7;
                for (int ri = 0; ri < rows.size(); ri++) {
                    String row = rows.get(ri);
                    float rx = width / 2f - ui.textWidth(row, sc * 0.85f) / 2;
                    boolean speakerRow = ri == 0;
                    ui.text(rx, ry, row,
                            speakerRow ? 1f : 0.94f, speakerRow ? 0.85f : 0.94f, speakerRow ? 0.45f : 0.94f, 0.96f, sc * 0.85f);
                    ry += lh;
                }
            }
        }

        // ---- Phase 4/5: visor lens badge (top-right, under quest tracker) ----
        // Achromatic chrome + live-state color only: emerald for structural,
        // amber for electrical. Only color communicates state (design rule 4).
        if (state.visorMode == 2) {
            String badge = "VISOR: STRUCTURAL STRESS";
            float bw3 = ui.textWidth(badge, sc * 0.8f) + 14;
            float pulse = 0.75f + 0.25f * (float) Math.sin(now * 4.0);
            panelTac(width - bw3 - 10, 88, bw3, 16, NEUTRAL, 0.62f);
            ui.textC(width - bw3 / 2f - 10, 92, badge, 0.35f, 1f, 0.55f, pulse, sc * 0.8f);
        } else if (state.visorMode == 1) {
            String badge = "VISOR: CURRENT";
            float bw3 = ui.textWidth(badge, sc * 0.8f) + 14;
            float pulse = 0.75f + 0.25f * (float) Math.sin(now * 4.6);
            panelTac(width - bw3 - 10, 88, bw3, 16, NEUTRAL, 0.62f);
            ui.textC(width - bw3 / 2f - 10, 92, badge, 1f, 0.78f, 0.28f, pulse, sc * 0.8f);
            if (gridTelemetry != null && !gridTelemetry.isEmpty()) {
                ui.text(width - bw3 - 10, 106, gridTelemetry, 0.85f, 0.8f, 0.62f, 0.8f, sc * 0.72f);
            }
        }


        // ---- boss health + poise bar (bottom-center above hotbar) ----
        // Achromatic chrome: crimson is scoped to player damage / machine
        // overheat / lens-2 stress - a boss bar is telemetry, not damage.
        // G4.3 DISTANCE GATE: the bar + locator are hidden when the boss is
        // dead or beyond 96 m (the directive's playability contract - the
        // tracker is a COMBAT instrument, not a world map).
        if (boss != null && !boss.dead && bossHudGate(player, boss)) {
            float bw2 = width * 0.46f;
            float bx2 = width / 2f - bw2 / 2, by2 = hy - 30 * Math.max(1.0f, height / 620f);
            String bossName = switch (boss.kind.name()) {
                case "VALKOR" -> "VALKOR, THE COLD FORGE";
                case "IRON_COLOSSUS" -> "IRON COLOSSUS";
                case "KILN_WARDEN" -> "THE KILN WARDEN";
                case "VALKOR_IRON_COLOSSUS" -> "VALKOR, THE IRON COLOSSUS";
                case "OPHIR_LEVIATHAN" -> "OPHIR, THE ABYSSAL LEVIATHAN";
                case "SOLIS_ZERO" -> "SOLIS ZERO, THE BROKEN RELAY";
                default -> "THE HUSK KING";
            };
            panelTac(bx2 - 8, by2 - 14, bw2 + 16, 30, NEUTRAL, PANEL_A);
            ui.textC(width / 2f, by2 - 10, bossName, 1f, 1f, 1f, 1, sc);
            float hpFrac = Math.clamp(boss.health / boss.maxHealth, 0f, 1f);
            statBar(bx2, by2 + 4, bw2, 7, hpFrac, BAR_LIGHT, NEUTRAL, 1f);
            float poFrac = Math.clamp(boss.poise / boss.maxPoise, 0f, 1f);
            statBar(bx2, by2 + 13, bw2, 4, poFrac, new float[]{0.55f, 0.60f, 0.66f}, NEUTRAL, 0.9f);

            // ---- BOSS LOCATOR: a real answer to "where is the boss?" ----
            // The old cue was a 3 px compass tick nobody could navigate by.
            // Directly under the boss bar: a large bearing arrow that always
            // points along the TRUE bearing to the boss (pointing down =
            // he is behind you, turn around), plus meters and a vertical
            // caret for elevation.
            // PHASE 3.1 FIX: the heading used to run through a DOUBLE
            // Math.toDegrees() (heading = deg * 57.3), so the arrow swung
            // effectively at random while turning. The relative bearing now
            // comes from the camera's actual forward/right vectors through
            // bf.util.Bearing (0 = dead ahead, +90 = right, +/-180 = behind).
            double bdx = boss.x - player.x, bdz = boss.z - player.z;
            int distM = (int) Math.round(Math.sqrt(bdx * bdx + bdz * bdz));
            float rel = bf.util.Bearing.relative(player.yaw, bdx, bdz);   // +right / -left / 0 ahead
            float acx = width / 2f, acy = by2 + 30f;
            panelTac(acx - 64 * sc * 0.8f, acy - 10, 128 * sc * 0.8f, 26, NEUTRAL, PANEL_A * 0.8f);
            float pulse = 0.72f + 0.28f * (float) Math.sin(now * 4.2);
            float r = 10 * sc * 0.9f;
            double ang = Math.toRadians(rel);
            float tipX = acx - 44 * sc * 0.8f + (float) Math.sin(ang) * r;
            float tipY = acy - 1 + (float) -Math.cos(ang) * r;
            float bcx = acx - 44 * sc * 0.8f - (float) Math.sin(ang) * r * 0.55f;
            float bcy = acy - 1 + (float) Math.cos(ang) * r * 0.55f;
            float hw = 4.4f * sc * 0.9f;
            float perpX = (float) Math.cos(ang), perpY = (float) Math.sin(ang);
            ui.triangle(tipX, tipY, bcx + perpX * hw, bcy + perpY * hw,
                    bcx - perpX * hw, bcy - perpY * hw, 1f, 0.92f, 0.55f, pulse);
            double dyB = boss.y - player.y;
            String caret = dyB > 2.0 ? "^" : dyB < -2.0 ? "v" : "-";
            String behind = Math.abs(rel) > 100 ? "  BEHIND YOU" : "";
            ui.text(acx - 24 * sc * 0.8f, acy - 6, "BOSS " + distM + "M " + caret + behind,
                    1f, 0.95f, 0.6f, 0.95f, sc * 0.8f);
        }

        // ---- non-pausing victory banner ----
        if (state.victoryUntil > now) {
            float a = (float) Math.clamp((state.victoryUntil - now) / 1.2, 0, 1);
            float vw = 480 * Math.max(1.0f, height / 620f);
            float vx = width / 2f - vw / 2, vy = 78;
            ui.rect(vx, vy, vw, 46, 0.02f, 0.04f, 0.08f, 0.62f * a);
            ui.rect(vx, vy, vw, 1, WHITE[0], WHITE[1], WHITE[2], 0.9f * a);
            ui.rect(vx, vy + 45, vw, 1, WHITE[0], WHITE[1], WHITE[2], 0.9f * a);
            ui.textC(width / 2f, vy + 8, "BOSS NEUTRALIZED", 1f, 1f, 1f, a, sc * 1.35f);
            ui.textC(width / 2f, vy + 27, "STRATA CORE ACQUIRED", 0.75f, 0.85f, 0.95f, a * 0.95f, sc);
        }

        // toast
        if (toast != null && !toast.isEmpty()) {
            ui.textC(width / 2f, 20, toast, 1, 1, 0.85f, 1.0f, sc);
        }
        // GROUP 6.3: the muted FORM LOCKED warning (material-to-shape
        // eligibility + missing chisel). Amber hazard trim, ~2 s hold.
        if (state.formLockWarnTicks > 0) {
            state.formLockWarnTicks--;
            float wl = Math.min(1f, state.formLockWarnTicks / 20f);
            ui.hazardStripes(width / 2f - 160 * sc, height - slotSize - 44 * sc, 320 * sc, 12 * sc);
            ui.textC(width / 2f, height - slotSize - 42 * sc + 14, state.formLockWarn,
                    Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], wl, sc * 0.8f);
        }
        // GROUP 6.5: the ARC CALIBRATION LATHE overlay (3-column schematic)
        if (state.latheOpen) drawLatheOverlay(width, height, state, player, sc);
        // rewind bar
        if (rewinding) {
            float rw = width * 0.4f;
            float rwx = width / 2f - rw / 2, rwy = height - slotSize - 30;
            ui.rect(rwx, rwy, rw, 6, 0.1f, 0.1f, 0.12f, 0.8f);
            ui.rect(rwx, rwy, rw * Math.clamp(rewindFrac, 0, 1), 6, 0.9f, 0.35f, 0.15f, 1.0f);
            ui.textC(width / 2f, rwy - 14 * sc, "CHRONOSHARD REWIND", 1, 0.6f, 0.3f, 1, sc);
        }

        // F3 debug + Phase 9 performance telemetry overlay (FPS / frame time /
        // TPS / RAM / GPU+VRAM / GPU pass breakdown / world stats)
        if (debug) {
            int px2 = (int) Math.floor(player.x), py2 = (int) Math.floor(player.y), pz2 = (int) Math.floor(player.z);
            Chunk c = world.chunkAt(px2, pz2);
            int biome = c != null ? c.biomeAt(Math.floorMod(px2, 16), Math.floorMod(pz2, 16)) : -1;
            float y = 8;
            String vram = rtRef.vramTotalMb > 0
                    ? rtRef.vramUsedMb + "/" + rtRef.vramTotalMb + " MB"
                    : "N/A";
            String[] lines = {
                    String.format("FPS %d  (%.1f MS AVG)", state.fps, state.frameTimeMs),
                    String.format("TPS %.1f  (%.2f MS/TICK)", state.tps, state.tickMs),
                    String.format("RAM JVM %d / %d MB   VRAM %s",
                            state.ramUsedMb, state.ramMaxMb, vram),
                    "GPU " + (rtRef.gpuName.isEmpty() ? "?" : rtRef.gpuName),
                    String.format("GPU PASSES  TERRAIN %.1f MS   WATER %.1f MS   POST %.1f MS",
                            rtRef.gpuTerrainMs, rtRef.gpuWaterMs, rtRef.gpuPostMs),
                    String.format("XYZ %.2f / %.2f / %.2f", player.x, player.y, player.z),
                    "BLOCK " + px2 + " " + py2 + " " + pz2 + "  CHUNK " + (c == null ? "-" : c.cx + " " + c.cz),
                    "BIOME " + (biome >= 0 ? bf.world.WorldGen.name(biome) : "-"),
                    "LIGHT SKY " + world.getSky(px2, py2, pz2) + " BLK " + world.getBlk(px2, py2, pz2)
                            + "  UNDER " + player.diagUnder,
                    "MESHER "
                            + (managerAsync() ? "ASYNC" : "SYNC")
                            + "  PRESET " + Settings.get().presetName.toUpperCase()
                            + "  POM " + (rtRef.pom ? "ON" : "OFF"),
                    "TRIS " + lastTris + "  CHUNKS DRAWN " + lastChunks + "  MESHED " + rtRef.diagMeshed + "/" + rtRef.diagNonEmpty
                            + "  VIS " + rtRef.diagVisible + "  DRAWS " + rtRef.drawCalls
                            + "  FLUID Q " + world.fluid.queueSize(),
                    "ENTITIES  MOBS " + mobsAlive + "  DROPS " + dropsLive + "  PARTICLES " + particlesLive
                            + "  DYN LIGHTS " + rtRef.dynamicLightsCount(),
                    "HP " + player.health + "/" + Player.MAX_HEALTH + "  STA " + (int) player.stamina
                            + "  POISE " + (int) player.poise + "  AIR " + (player.air / 20) + "S  XP " + player.xp
                            + "/" + player.xpToNext(),
                    "FX DMG " + String.format("%.2f", state.fx.damage) + "  STUN " + String.format("%.2f", state.fx.stun)
                            + "  BLIND " + String.format("%.2f", state.fx.blind) + "  GLOOM " + String.format("%.2f", state.fx.gloom),
                    "RT SHADOWS " + (rtRef.rtx.shadows ? "ON" : "OFF") + "  GI " + (rtRef.rtx.gi == 0 ? "OFF" : rtRef.rtx.gi == 1 ? "LOW" : "HIGH")
                            + "  SSR " + (rtRef.rtx.ssr ? "ON" : "OFF") + "  BLOOM " + (rtRef.rtx.bloom ? "ON" : "OFF")
                            + "  DARKOUT " + (rtRef.rtx.darkOut ? "ON" : "OFF"),
                    "JOURNAL TICK " + journal.tick + " (" + journal.recordedTicks() + " recorded)",
            };
            panelTac(4, 4, 348, lines.length * 9 * sc + 10, NEUTRAL, 0.62f);
            for (String s : lines) {
                ui.text(10, y, s, 0.95f, 0.97f, 1.0f, 1.0f, sc);
                y += 9 * sc;
            }
        }

        // PART 1: the F3/F4 profiler graphs share this UI pass (one extra
        // translucent panel per visible graph, no new GL objects)
        profiler.watchdog = watchdog;
        profiler.draw(ui, width, height, debug, rendererRef);

        ui.end();
    }

    /** Round 5 Pillar 4: SHAPE-FIRST bottleneck states, legible in greyscale:
     *  CLOG = blocked square, BROWNOUT = sagging wave, MISSING_INPUT = hollow
     *  outline, OVERHEAT = radiating burst (crimson). Drawn beside the
     *  crosshair when a machine is aimed, with a small label for onboarding. */
    private void drawMachineStatusIcon(int width, int height, String status, float sc) {
        if (status == null || status.isEmpty()) return;
        float isz = 13 * Math.max(1.0f, height / 720f);   // icon cell
        float cx0 = width / 2f + 26 * Math.max(1.0f, height / 720f);
        float cy0 = height / 2f - isz / 2f;
        float w = 0.95f;
        float[] c = {w, w, w};
        String label = "";
        switch (status) {
            case "CLOG" -> {                      // blocked square: filled core
                label = "OUTPUT FULL";
                ui.rect(cx0, cy0, isz, isz, c[0], c[1], c[2], 0.28f);
                float k = isz * 0.42f;
                ui.rect(cx0 + (isz - k) / 2f, cy0 + (isz - k) / 2f, k, k, c[0], c[1], c[2], 0.95f);
                ui.rect(cx0, cy0, isz, 1, c[0], c[1], c[2], 0.9f);
                ui.rect(cx0, cy0 + isz - 1, isz, 1, c[0], c[1], c[2], 0.9f);
                ui.rect(cx0, cy0, 1, isz, c[0], c[1], c[2], 0.9f);
                ui.rect(cx0 + isz - 1, cy0, 1, isz, c[0], c[1], c[2], 0.9f);
            }
            case "BROWNOUT" -> {                  // sagging wave: stepped drop-and-recover
                label = "LOW VOLTAGE";
                float seg = isz / 5f;
                for (int i = 0; i < 5; i++) {
                    float sag = i < 3 ? i * seg * 0.55f : (4 - i) * seg * 0.55f;   // down then up
                    ui.rect(cx0 + i * seg, cy0 + isz * 0.30f + sag, Math.max(1.5f, seg - 1f), 2.2f, c[0], c[1], c[2], 0.95f);
                }
            }
            case "MISSING_INPUT" -> {              // hollow outline: corner brackets only
                label = "FEED EMPTY";
                float k2 = isz / 3f;
                float[][] cs2 = {{0, 0}, {isz - k2, 0}, {0, isz - k2}, {isz - k2, isz - k2}};
                for (float[] b : cs2) {
                    ui.rect(cx0 + b[0], cy0 + b[1], k2, 1, c[0], c[1], c[2], 0.95f);
                    ui.rect(cx0 + b[0], cy0 + b[1], 1, k2, c[0], c[1], c[2], 0.95f);
                }
            }
            case "OVERHEAT" -> {                   // radiating burst, crimson
                label = "OVERHEAT";
                c = RED;
                float mid = isz / 2f;
                ui.rect(cx0 + mid - 2.5f, cy0 + mid - 2.5f, 5, 5, c[0], c[1], c[2], 0.95f);
                for (int a = 0; a < 8; a++) {
                    double ang = a * Math.PI / 4.0;
                    float dx = (float) Math.cos(ang), dy = (float) Math.sin(ang);
                    float r0 = 4.5f, r1 = isz / 2f + 1.5f;
                    ui.rect(cx0 + mid + dx * r0 - 0.5f, cy0 + mid + dy * r0 - 0.5f,
                            Math.max(1f, Math.abs(dx) * (r1 - r0)), Math.max(1f, Math.abs(dy) * (r1 - r0)),
                            c[0], c[1], c[2], 0.9f);
                }
            }
            default -> { return; }
        }
        ui.textC(cx0 + isz / 2f, cy0 + isz + 4, label, c[0], c[1], c[2], 0.85f, sc * 0.62f);
    }

    // ------------------------------------------------------------------ GROUP 6.5: ARC CALIBRATION LATHE overlay

    /** The 3-column brutalist calibration schematic (weapon telemetry /
     *  substat matrix / controls). Rendered while state.latheOpen. */
    private void drawLatheOverlay(int width, int height, GameState state, Player player, float sc) {
        float w = Math.min(width - 40, 780 * sc), h = 300 * sc;
        float x = width / 2f - w / 2f, y = height / 2f - h / 2f;
        ui.plate(x, y, w, h, 10 * sc);
        ui.hazardStripes(x + 10 * sc, y + 6 * sc, w - 20 * sc, 8 * sc);
        ui.textC(width / 2f, y + 26 * sc, "ARC CALIBRATION LATHE", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1f, sc * 1.1f);

        ItemStack st = null;
        int heldId = state.inventory.heldId(state.slot);
        if (heldId >= Tools.BASE) st = state.inventory.held(state.slot);

        // ---- LEFT COLUMN: weapon rig + telemetry ----
        float lx = x + 14 * sc, ly = y + 46 * sc, lw = w * 0.30f;
        ui.screenPanel(lx, ly, lw, h - 70 * sc);
        if (st != null && !st.isEmpty()) {
            ItemIcons.draw(ui, lx + lw / 2f - 22 * sc, ly + 12 * sc, 44 * sc, heldId, -1, -1, -1);
            String nm = ItemRegistry.get().name(heldId);
            ui.textC(lx + lw / 2f, ly + 62 * sc, nm, Ui2D.CERAMIC[0], Ui2D.CERAMIC[1], Ui2D.CERAMIC[2], 1f, sc * 0.8f);
            ui.textC(lx + lw / 2f, ly + 76 * sc, "CALIBRATION +" + st.enhLevel + " / +20",
                    Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1f, sc * 0.9f);
            // pity meter
            ui.meter(lx + 10 * sc, ly + 96 * sc, lw - 20 * sc, 8 * sc, st.pity / 10f, Ui2D.CYAN);
            ui.textC(lx + lw / 2f, ly + 110 * sc, "CALIBRATION CHARGE " + st.pity + "/10",
                    Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 0.9f, sc * 0.7f);
        } else {
            ui.textC(lx + lw / 2f, ly + 40 * sc, "HOLD A WEAPON", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1f, sc * 0.8f);
            ui.textC(lx + lw / 2f, ly + 56 * sc, "IN THE HOTBAR", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1f, sc * 0.8f);
        }

        // ---- CENTER COLUMN: substat matrix ----
        float cx = x + w * 0.33f, cw = w * 0.34f;
        ui.screenPanel(cx, ly, cw, h - 70 * sc);
        ui.text(cx + 8 * sc, ly + 8 * sc, "SUBSTAT MATRIX", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1f, sc * 0.8f);
        if (st != null) {
            int slots = bf.game.Enhancement.slotsAt(st.enhLevel);
            for (int i = 0; i < 4; i++) {
                float ry = ly + 26 * sc + i * 34 * sc;
                if (i >= slots) {
                    ui.text(cx + 10 * sc, ry + 6 * sc, "SLOT " + (i + 1) + " LOCKED (+" + (4 * (i + 1)) + ")",
                            0.5f, 0.52f, 0.56f, 0.8f, sc * 0.66f);
                    continue;
                }
                int kind = st.subKind[i];
                if (kind == 0) {
                    ui.text(cx + 10 * sc, ry + 6 * sc, "SLOT " + (i + 1) + " UNROLLED", 0.5f, 0.52f, 0.56f, 0.8f, sc * 0.66f);
                    continue;
                }
                bf.game.Enhancement.Stat s2 = bf.game.Enhancement.Stat.values()[kind - 1];
                // quality tier color: 70% slate / 80% cyan / 90% amber / 100% gold
                float frac = (st.subVal[i] - s2.min) / (s2.max - s2.min);
                float[] col = frac >= 0.999f ? new float[]{1f, 0.84f, 0.35f}
                        : frac >= 0.85f ? Ui2D.VOLTAGE
                        : frac >= 0.72f ? Ui2D.CYAN
                        : new float[]{0.55f, 0.57f, 0.6f};
                ui.text(cx + 10 * sc, ry, s2.label, col[0], col[1], col[2], 1f, sc * 0.7f);
                String pct = s2 == bf.game.Enhancement.Stat.CRIT_RATE || s2 == bf.game.Enhancement.Stat.CRIT_DMG
                        ? String.format("+%.1f%%", st.subVal[i] * 100) : String.format("+%.1f%%", st.subVal[i] * 100);
                ui.text(cx + cw - 62 * sc, ry, pct, col[0], col[1], col[2], 1f, sc * 0.7f);
                ui.meter(cx + 10 * sc, ry + 9 * sc, cw - 20 * sc, 6 * sc, Math.clamp(frac, 0, 1), col);
                if (bf.game.Enhancement.pinned(st, i))
                    ui.text(cx + cw - 14 * sc, ry - 2 * sc, "PIN", Ui2D.BRASS[0], Ui2D.BRASS[1], Ui2D.BRASS[2], 1f, sc * 0.62f);
                if (state.latheBefore != null && state.latheBefore.subKind[i] != 0 && state.latheBefore.subKind[i] != kind) {
                    ui.text(cx + cw / 2f, ry + 9 * sc, "->", 1f, 1f, 1f, 0.9f, sc * 0.7f);
                }
            }
        }

        // ---- RIGHT COLUMN: controls ----
        float rx = x + w * 0.69f, rw = w * 0.29f;
        ui.screenPanel(rx, ly, rw, h - 70 * sc);
        String[] rows = {
                "E  ENHANCE +1", "R  REFORGE", "K  KEEP NEW", "V  REVERT OLD",
                "P  MAGNETIC PIN", "O  OVERCLOCK SURGE", "B  BREAKER RESET", "X  CLOSE"
        };
        ui.text(rx + 8 * sc, ly + 8 * sc, "CONTROLS", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1f, sc * 0.8f);
        for (int i = 0; i < rows.length; i++)
            ui.text(rx + 8 * sc, ly + 22 * sc + i * 14 * sc, rows[i], 0.85f, 0.86f, 0.9f, 0.95f, sc * 0.66f);
        if (state.latheSurge) {
            ui.toggleSwitch(rx + rw - 44 * sc, ly + h - 108 * sc, 34 * sc, 14 * sc, true);
            ui.text(rx + 8 * sc, ly + h - 100 * sc, "SURGE ARMED 2.5x", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1f, sc * 0.66f);
        }
        if (state.latheBefore != null)
            ui.text(rx + 8 * sc, ly + h - 84 * sc, "PENDING ROLL: K/V", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1f, sc * 0.66f);
    }

    /** Compass strip: heading ticks + directional marker toward the boss (or
     *  origin). The compass keeps its single optic hue (Loom-Keeper signal,
     *  per the Art Direction Playbook - the one colored UI element allowed). */
    private void drawCompass(int width, int height, float sc, World world, Player player, Mob boss) {
        float stripW = 300 * Math.max(1.0f, height / 620f);
        float sx = width / 2f - stripW / 2, sy = 8;
        panelTac(sx, sy, stripW, 18, CYAN, 0.62f);
        // PHASE 3.1 FIX: same double-toDegrees bug lived here - the compass
        // strip (ticks + cardinal letters) rotated wrongly while turning.
        float heading = bf.util.Bearing.heading(player.yaw);
        float pxPerDeg = stripW / 120f;   // 120 degrees visible
        // ticks every 15 deg, cardinal labels
        for (int d = 0; d < 360; d += 15) {
            float diff = wrapDeg(d - heading);
            if (Math.abs(diff) > 60) continue;
            float x = width / 2f + diff * pxPerDeg;
            boolean cardinal = d % 90 == 0;
            ui.rect(x, sy + (cardinal ? 3 : 6), 1, cardinal ? 8 : 5, 1, 1, 1, cardinal ? 0.95f : 0.5f);
            if (cardinal) {
                String lbl = d == 0 ? "N" : d == 90 ? "E" : d == 180 ? "S" : "W";
                ui.textC(x, sy + 11, lbl, CYAN[0], CYAN[1], CYAN[2], 1, sc * 0.62f);
            }
        }
        // center heading caret
        ui.rect(width / 2f - 0.5f, sy + 2, 1, 6, 1f, 0.95f, 0.6f, 0.9f);
        // ---- Phase 8/9 BOSS LOCATOR ----
        //  1. DIFFICULTY-gated: CALM/STANDARD show it, HARSH hides it.
        //  2. Phase 9: shows BOTH a live spawned boss AND the nearest UNDEFEATED
        //     boss arena (Valkor foundry / colossus blast hall) - the old
        //     spawn-only gate meant it NEVER appeared during exploration.
        //  3. Phase 9: the Iron Colossus stealth hide flag only applies on HARSH
        //     (it hid on every difficulty in Phase 8 = "never shows up").
        boolean showBoss = GameState.difficulty < 2;
        // live boss first (nearest active)
        double tx = 0, tz = 0;
        String targetLabel = null;
        if (boss != null && !boss.dead) {
            boolean stealthy = boss.stealthyBoss() && GameState.difficulty >= 2;
            if (!stealthy) { tx = boss.x; tz = boss.z; targetLabel = "BOSS"; }
        }
        // no live boss: nearest UNDEFEATED arena center (foundry + forge halls)
        if (targetLabel == null && world != null) {
            double best = Double.MAX_VALUE;
            for (int[] fc : world.getFoundryCenters()) {
                if (GameState.defeatedFoundries.contains(packArena(fc))) continue;
                double d = (fc[0] - player.x) * (fc[0] - player.x) + (fc[2] - player.z) * (fc[2] - player.z);
                if (d < best) { best = d; tx = fc[0]; tz = fc[2]; targetLabel = "FORGE"; }
            }
            for (int[] fc : world.getForgeCenters()) {
                if (GameState.defeatedForges.contains(packArena(fc))) continue;
                double d = (fc[0] - player.x) * (fc[0] - player.x) + (fc[2] - player.z) * (fc[2] - player.z);
                if (d < best) { best = d; tx = fc[0]; tz = fc[2]; targetLabel = "HALL"; }
            }
        }
        boolean show = showBoss && targetLabel != null;
        // directional tick toward the target (or world origin anchor)
        double dx = show ? tx - player.x : -player.x;
        double dz = show ? tz - player.z : -player.z;
        float targetDeg = bf.util.Bearing.worldBearing(dx, dz);
        float tdiff = wrapDeg(targetDeg - heading);
        float mx = width / 2f + Math.clamp(tdiff, -60, 60) * pxPerDeg;
        float[] col = show ? WHITE : CYAN;
        ui.rect(mx - 1.5f, sy + 13, 3, 3, col[0], col[1], col[2], 0.95f);
        if (Math.abs(tdiff) > 60)
            ui.rect(mx - 1, sy + 15.5f, 2, 2, col[0], col[1], col[2], 0.7f);
        // Phase 9: locator readout - icon, distance in meters, elevation arrow
        if (show) {
            double dist = Math.sqrt(dx * dx + dz * dz);
            double dyA = targetLabel != null && (targetLabel.equals("FORGE") || targetLabel.equals("HALL"))
                    ? arenaY(world, tx, tz) - player.y : (boss != null ? boss.y - player.y : 0);
            String arrow = dyA > 2 ? "^" : dyA < -2 ? "v" : "-";
            ui.textC(width / 2f, sy + 22, targetLabel + " " + (int) dist + "M " + arrow,
                    1f, 0.95f, 0.6f, 0.95f, sc * 0.62f);
        }
    }

    private static long packArena(int[] fc) {
        return ((long) fc[0] << 32) ^ (fc[2] & 0xFFFFFFFFL);
    }

    private static double arenaY(World world, double x, double z) {
        if (world == null) return 0;
        for (int[] fc : world.getFoundryCenters())
            if (fc[0] == (int) x && fc[2] == (int) z) return fc[1];
        for (int[] fc : world.getForgeCenters())
            if (fc[0] == (int) x && fc[2] == (int) z) return fc[1];
        return 0;
    }

    private static float wrapDeg(float d) {
        d = ((d + 180) % 360 + 360) % 360 - 180;
        return d;
    }

    // wiring for debug lines
    private boolean managerAsync = true;
    public void setManagerAsync(boolean a) { managerAsync = a; }
    private boolean managerAsync() { return managerAsync; }
    public void setDropsLive(int n) { dropsLive = n; }
    private int dropsLive;

    private int lastTris, lastChunks;
    private Renderer rtRef;

    public void setStats(Renderer r) {
        rtRef = r;
        lastTris = r.lastTriCount;
        lastChunks = r.chunksDrawn();
    }

    // ------------------------------------------------------------------ controls overlay

    public void renderControls(int width, int height, World world, Player player) {
        ui.begin(width, height);
        float sc = Math.max(1.4f, height / 560f);
        float w = 340, h = 268;
        float x = width - w - 12, y = 12;
        panelTac(x, y, w, h, NEUTRAL, 0.78f);
        String[] lines = {
                "CONTROLS",
                "",
                "WASD - MOVE        SPACE - JUMP",
                "CTRL - SPRINT      SHIFT - SNEAK",
                "Q - DODGE (STAMINA + I-FRAMES)",
                "F - FLY (CREATIVE) G - STEP ASSIST",
                "E - INVENTORY + CRAFTING",
                "LMB - MINE / ATTACK  RMB - PLACE",
                "MMB - PICK BLOCK   1-9 / WHEEL - SLOT",
                "F10 - BLOCK/SMOOTH TERRAIN",
                "F4 - DEBUG VIEW    F5 - BACKFACE CULL",
                "F3 - DEBUG INFO    F1 - HIDE HUD",
                "F2 - SCREENSHOT    F11 - FULLSCREEN",
                "Z (HOLD) - REWIND TIME",
                "T OR / - CONSOLE   C - THIS PANEL",
                "ESC - MENU (SETTINGS/SEED)",
                "",
                "POISE BREAKS STAGGER - DODGE PAYS OFF",
        };
        float ty = y + 8;
        for (int i = 0; i < lines.length; i++) {
            boolean title = i == 0;
            ui.text(x + 10, ty, lines[i], title ? 1 : 0.85f, title ? 0.85f : 0.9f, title ? 0.6f : 1.0f, 1, sc);
            ty += 10 * sc;
        }
        ui.end();
    }

    // ------------------------------------------------------------------ console

    public void renderConsole(Console console, int width, int height) {
        if (!console.open && console.messages.isEmpty()) return;
        ui.begin(width, height);
        float sc = Math.max(1.4f, height / 560f);
        float w = Math.min(620, width - 24);
        int shown = console.open ? 10 : 4;
        float lineH = 9 * sc;
        // PHASE 4.1: the live AUTOCOMPLETE popup floats above the input bar
        List<String> sugg = console.open ? console.suggestionWindow() : List.of();
        int suggRows = Math.min(8, sugg.size());
        float suggH = suggRows > 0 ? suggRows * lineH + 14 : 0;
        float h = lineH * (shown + (console.open ? 2 : 1)) + 12;
        float x = 10, y = height - h - 10 - suggH;
        // the suggestion popup (oscilloscope screen + selection rail)
        if (suggRows > 0) {
            ui.screenPanel(x, y, w, suggH);
            float sy = y + 7;
            for (int i = 0; i < suggRows; i++) {
                boolean sel = i == console.suggestionSelected();
                if (sel) ui.rect(x + 2, sy - 2, w - 4, lineH, 0.16f, 0.42f, 0.3f, 0.85f);
                ui.text(x + 10, sy, sugg.get(i), sel ? 1f : 0.62f, sel ? 1f : 0.78f, sel ? 0.7f : 0.92f, 0.95f, sc * 0.9f);
                sy += lineH;
            }
            ui.text(x + w - 150 * sc, y + 7, "TAB COMPLETES  ARROWS SELECT", 0.5f, 0.6f, 0.75f, 0.9f, sc * 0.55f);
            y += suggH;
        }
        // Stage D1 UI revamp: the console reads as the oscilloscope screen -
        // black glass, brass bezel, cyan data + the amber entry caret
        ui.screenPanel(x, y, w, h);
        ui.voltageRail(x, y + 2, h - 4);
        int n = console.messages.size();
        float ty = y + 6;
        for (int i = Math.max(0, n - shown); i < n; i++) {
            String m = console.messages.get(i);
            if (m.length() > 92) m = m.substring(0, 92);
            ui.text(x + 8, ty, m, Ui2D.CYAN[0] * 0.8f, Ui2D.CYAN[1] * 0.8f, Ui2D.CYAN[2] * 0.8f, 0.95f, sc);
            ty += lineH;
        }
        if (console.open) {
            // PHASE 4.1: red/green feedback - green when the input parses to a
            // runnable command, red when Brigadier rejects it, ceramic while empty
            boolean valid = console.inputValid();
            boolean hasText = !console.inputText().isEmpty();
            float r = hasText ? (valid ? 0.5f : 0.85f) : Ui2D.CERAMIC[0];
            float g = hasText ? (valid ? 1f : 0.35f) : Ui2D.CERAMIC[1];
            float b = hasText ? (valid ? 0.55f : 0.35f) : Ui2D.CERAMIC[2];
            ui.text(x + 8, ty + 2, ">", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1, sc);
            String in = console.inputText();
            if (in.length() > 74) in = in.substring(0, 74);
            ui.text(x + 8 + 6 * 6 * sc, ty + 2, in + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : ""),
                    r, g, b, 1, sc);
        }
        ui.end();
    }

}
