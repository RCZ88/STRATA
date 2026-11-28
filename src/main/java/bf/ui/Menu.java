package bf.ui;

import bf.gfx.Hud;
import bf.gfx.Renderer;

import java.util.function.Consumer;

/**
 * Escape menu: SETTINGS (every RTX feature with a description of what it does),
 * CONTROLS, and the seed UI (type a seed, apply, regenerate the world).
 */
public final class Menu {
    public boolean open;
    public enum Page { MAIN, SETTINGS, CONTROLS, GUIDE, REBIND, GRAPHICS }
    private Page page = Page.MAIN;
    private final Hud hud;
    private final Renderer renderer;
    private final Host host;
    private double mx, my;
    private int w, h;
    private String seedInput = "";
    private boolean seedFocus = false;
    private final Runnable onClose;

    /** Phase 9: scrolling support for the Codex + rebind list. */
    public int codexScroll = 0;
    public int rebindScroll = 0;

    public interface Host {
        int radius();
        void setRadius(int r);
        void setSmooth(boolean s);
        boolean smooth();
        void setTime(double t);
        void regenerate(long seed);
        void quit();
        /** STRATA Phase 1B: survival/creative toggle from the settings menu. */
        boolean creativeMode();
        void setGameMode(boolean creative);
    }

    public Menu(Hud hud, Renderer renderer, Host host, Runnable onClose) {
        this.hud = hud;
        this.renderer = renderer;
        this.host = host;
        this.onClose = onClose;
    }

    public void toggle() { open = !open; page = Page.MAIN; seedFocus = false; if (!open) onClose.run(); }
    public void close() { open = false; seedFocus = false; onClose.run(); }

    private record Row(int y, float x, float w, float h, String label) { }

    public void mouseMove(double x, double y, int w, int h) { mx = x; my = y; this.w = w; this.h = h; }
    public void type(int cp) {
        if (!seedFocus) return;
        if (cp == 8) { if (!seedInput.isEmpty()) seedInput = seedInput.substring(0, seedInput.length() - 1); }
        else if ((cp >= '0' && cp <= '9') || cp == '-' || (cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
            if (seedInput.length() < 18) seedInput += (char) cp;
        }
    }

    private boolean in(float x, float y, float bw, float bh) { return mx >= x && mx <= x + bw && my >= y && my <= y + bh; }

    // ---- settings geometry (26px rows, 17 rows, then seed field, hint, BACK) ----
    private static final int SETTING_ROWS = 17;
    private float rowY(int row) { return h / 2f - 170 + row * 26; }
    private float seedY() { return h / 2f - 170 + SETTING_ROWS * 26 + 8; }
    private float hintY() { return seedY() + 30; }
    private float backY() { return seedY() + 52; }
    private float panelTop() { return h / 2f - 184; }
    private float panelBottom() { return backY() + 38; }

    public void click(double x, double y, int w, int h) {
        this.w = w; this.h = h;
        mx = x; my = y;
        float cx = w / 2f;
        if (page == Page.MAIN) {
            // Phase 9 FIX (the Codex instant-quit bug): the click dispatch still
            // had FOUR rows when render() draws FIVE - row 3 was `host.quit()` so
            // clicking GUIDE / CODEX closed the game instantly. Rows now match
            // the drawn buttons exactly (RESUME/SETTINGS/CONTROLS/GUIDE/QUIT).
            if (in(cx - 110, cy(0), 220, 30)) close();
            else if (in(cx - 110, cy(1), 220, 30)) page = Page.SETTINGS;
            else if (in(cx - 110, cy(2), 220, 30)) page = Page.CONTROLS;
            else if (in(cx - 110, cy(3), 220, 30)) { page = Page.GUIDE; codexScroll = 0; }
            else if (in(cx - 110, cy(4), 220, 30)) host.quit();
        } else if (page == Page.CONTROLS) {
            if (in(cx - 110, cy(7), 220, 30)) page = Page.MAIN;
        } else if (page == Page.GUIDE) {
            if (in(cx - 110, backY(), 220, 30)) { page = Page.MAIN; return; }
            clickCodexTabs(cx);
        } else if (page == Page.REBIND) {
            clickRebind(x, y, cx);
        } else if (page == Page.GRAPHICS) {
            if (in(cx - 110, backY(), 220, 30)) { page = Page.MAIN; return; }
            clickGraphics(cx);
        } else {
            if (in(cx - 110, backY(), 220, 30)) { page = Page.MAIN; return; }   // back button first
            handleSettingsClicks(cx);
        }
    }

    private float cy(int row) { return h / 2f - 90 + row * 40; }

    private void handleSettingsClicks(float cx) {
        Renderer.Rtx r = renderer.rtx;
        float px = cx - 260;
        int row = 0;
        if (clickCycle(px, row++, () -> host.setGameMode(!host.creativeMode()))) return;
        if (clickCycle(px, row++, () -> r.shadows = !r.shadows)) return;
        if (clickCycle(px, row++, () -> r.gi = (r.gi + 1) % 3)) return;
        if (clickCycle(px, row++, () -> { // render scale: 50 / 67 / 77 / 100 %
            int[] scales = {50, 67, 77, 100};
            int i = 0;
            for (int k = 0; k < scales.length; k++) if (scales[k] == Math.max(50, Math.min(100, r.renderScale))) i = k;
            r.renderScale = scales[(i + 1) % scales.length];
            renderer.requestResize();
        })) return;
        if (clickToggle(px, row++, () -> r.denoise = !r.denoise)) return;
        if (clickToggle(px, row++, () -> r.sharpen = !r.sharpen)) return;
        if (clickCycle(px, row++, () -> r.ssr = !r.ssr)) return;
        if (clickToggle(px, row++, () -> r.bloom = !r.bloom)) return;
        if (clickToggle(px, row++, () -> r.fog = !r.fog)) return;
        if (clickToggle(px, row++, () -> r.vignette = !r.vignette)) return;
        if (clickToggle(px, row++, () -> r.darkOut = !r.darkOut)) return;
        if (clickRange(px, row++, -1, 1, v -> host.setRadius(host.radius() + v))) return;
        if (clickRange(px, row++, -1, 1, v -> r.fov = Math.clamp(r.fov + v * 5, 55, 110))) return;
        if (clickRange(px, row++, -1, 1, v -> r.sensMult = Math.round(Math.clamp(r.sensMult + v * 0.25f, 0.25f, 3.0f) * 100f) / 100f)) return;
        if (clickRange(px, row++, -1, 1, v -> r.exposure = Math.round(Math.clamp(r.exposure + v * 0.10f, 0.30f, 3.00f) * 100f) / 100f)) return;
        if (clickToggle(px, row++, () -> host.setSmooth(!host.smooth()))) return;
        if (clickCycle(px, row++, () -> {
            double[] times = {0.0, 0.25, 0.5, 0.75};
            timeIdx = (timeIdx + 1) % 4;
            host.setTime(times[timeIdx]);
        })) return;
        // seed field + apply button
        if (in(px, seedY(), 300, 26)) { seedFocus = true; return; }
        if (in(px, seedY() + 34, 300, 26)) { seedFocus = false; return; }
        seedFocus = false;
        if (in(px + 310, seedY(), 120, 26)) {
            try {
                long s = seedInput.isEmpty() ? new java.util.Random().nextLong() : Long.parseLong(seedInput, 36);
                seedInput = "";
                host.regenerate(s);
            } catch (NumberFormatException ignored) { }
        }
    }

    private int timeIdx = 1;

    // ---- Phase 9: Codex tab state ----
    private int codexTab = 0;
    private static final String[] CODEX_TABS = {
            "CONTROLS", "CRAFTING & MACHINES", "NON-CUBE SHAPES", "LIGHTING TIERS", "TEMPLATES", "COMMANDS"
    };

    private void clickCodexTabs(float cx) {
        float tabY = h / 2f - 216;
        for (int i = 0; i < CODEX_TABS.length; i++) {
            float tw = 96;
            float tx = cx - 300 + 8 + i * (tw + 4);
            if (in(tx, tabY, tw, 20)) { codexTab = i; codexScroll = 0; return; }
        }
    }

    // ---- Phase 9: graphics quality presets ----
    private void clickGraphics(float cx) {
        bf.gfx.Settings q = bf.gfx.Settings.get();
        float px = cx - 260;
        if (clickCycle(px, 0, () -> q.cyclePreset())) return;
        if (clickToggle(px, 1, () -> q.set("rtgi", !q.bool("rtgi")))) return;
        if (clickToggle(px, 2, () -> q.set("pom", !q.bool("pom")))) return;
        if (clickToggle(px, 3, () -> q.set("ssr", !q.bool("ssr")))) return;
        if (clickToggle(px, 4, () -> q.set("shadows", !q.bool("shadows")))) return;
        if (clickRange(px, 5, -1, 1, v -> host.setRadius(Math.max(2, Math.min(16, host.radius() + v))))) return;
        if (clickCycle(px, 6, () -> q.set("scale", String.valueOf(q.scalePct())))) return;
    }

    // ---- Phase 9: click-to-rebind page ----
    public String rebindAction = null;   // set when a rebind row was clicked; InputController captures the next key

    private void clickRebind(double x, double y, float cx) {
        float bx = cx - 240, by0 = h / 2f - 178;
        if (in(cx - 110, cy(7), 220, 30)) { page = Page.CONTROLS; return; }
        String[] actions = {"jump", "sneak", "sprint", "sprintAlt", "dodge", "lantern", "rotate", "shape", "stepAssist"};
        for (int i = 0; i < actions.length; i++) {
            float ry = by0 + i * 30;
            if (x >= bx + 330 && x <= bx + 420 && y >= ry && y <= ry + 24) {
                rebindAction = actions[i];
                return;
            }
        }
    }

    private static int renderScaleIdx(int scale) {
        int[] scales = {50, 67, 77, 100};
        for (int i = 0; i < scales.length; i++) if (scales[i] == scale) return i;
        return 3;
    }

    private boolean clickToggle(float x, int row, Runnable action) {
        if (in(x + 330, rowY(row), 70, 24)) { action.run(); return true; }
        return false;
    }

    private boolean clickCycle(float x, int row, Runnable action) {
        if (in(x + 330, rowY(row), 70, 24)) { action.run(); return true; }
        return false;
    }

    private boolean clickRange(float x, int row, int a, int b, Consumer<Integer> action) {
        // Round 5 FIX: the "+" hitbox was 30px to the LEFT of the drawn button
        // (x+370 vs drawn at x+400) - the glyph had NO clickable area at all,
        // so EXPOSURE/FOV/SENSITIVITY/DISTANCE could never be raised by mouse.
        // Hitboxes now match the drawn rects exactly (rowBase x+330..360 "-",
        // x+400..430 "+"), value text x+360..400 is inert.
        if (in(x + 330, rowY(row), 30, 24)) { action.accept(a); return true; }
        if (in(x + 400, rowY(row), 30, 24)) { action.accept(b); return true; }
        return false;
    }

    public void key(int key) {
        if (key == 259) type(8); // backspace
    }

    public void render(int width, int height) {
        this.w = width; this.h = height;
        Hud hud = this.hud;
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 620f);
        hud.ui.rect(0, 0, width, height, 0.02f, 0.03f, 0.06f, 0.55f);
        float cx = width / 2f;
        hud.ui.textC(cx, height / 2f - 232, "STRATA", 1, 0.85f, 0.45f, 1, sc * 2.0f);
        hud.ui.textC(cx, height / 2f - 208, "ENGINE DEV - PHASE 2", 0.8f, 0.85f, 0.95f, 0.9f, sc);

        if (page == Page.MAIN) {
            button(cx, 0, "RESUME", in(cx - 110, cy(0), 220, 30), sc);
            button(cx, 1, "SETTINGS", in(cx - 110, cy(1), 220, 30), sc);
            button(cx, 2, "GRAPHICS", in(cx - 110, cy(2), 220, 30), sc);
            button(cx, 3, "CONTROLS", in(cx - 110, cy(3), 220, 30), sc);
            button(cx, 4, "GUIDE / CODEX", in(cx - 110, cy(4), 220, 30), sc);
            button(cx, 5, "QUIT", in(cx - 110, cy(5), 220, 30), sc);
        } else if (page == Page.GUIDE) {
            renderCodex(cx, sc);
            button(cx, 7, "BACK", in(cx - 110, cy(7), 220, 30), sc);
        } else if (page == Page.REBIND) {
            renderRebind(cx, sc);
            button(cx, 7, "BACK", in(cx - 110, cy(7), 220, 30), sc);
        } else if (page == Page.GRAPHICS) {
            renderGraphics(cx, sc);
            button(cx, 7, "BACK", in(cx - 110, cy(7), 220, 30), sc);
        } else if (page == Page.CONTROLS) {
            panel(cx - 240, height / 2f - 190, 480, 360, sc);
            String[] lines = {
                    "WASD MOVE  |  SPACE JUMP (1.27 BLOCKS)",
                    "LEFT_SHIFT SPRINT (ALT ALSO)  |  C SNEAK",
                    "X STEP ASSIST  |  F FLY (CREATIVE)",
                    "E INVENTORY + RECIPE BOOK",
                    "LMB MINE / ATTACK MOBS",
                    "RMB PLACE / USE MACHINE  |  MMB PICK",
                    "R ROTATE HELD SHAPE  |  G CYCLE SHAPE FORM",
                    "1-9 / WHEEL SELECT SLOT",
                    "F10 BLOCK/SMOOTH TERRAIN",
                    "F4 DEBUG VIEW  |  F5 BACKFACE CULL",
                    "F3 PERF+DEBUG INFO  |  F1 HIDE HUD",
                    "F2 SCREENSHOT  |  F11 FULLSCREEN",
                    "Z (HOLD) REWIND TIME (CHRONOSHARD)",
                    "T OR / CONSOLE  |  H CONTROLS OVERLAY",
                    "L LANTERN  |  Q DODGE",
                    "",
                    "NIGHTS SPAWN HUSKS - SLAY THEM FOR XP",
                    "QUESTS TOP RIGHT - XP LEVELS HEAL YOU",
                    "NO DEFAULT CTRL CHORDS (LINUX IME-SAFE)",
            };
            float ty = height / 2f - 178;
            for (String s : lines) {
                hud.ui.text(cx - 228, ty, s, 0.9f, 0.93f, 1, 1, sc);
                ty += 12 * sc;
            }
            // Phase 9: rebind entry button
            float rbx = cx - 110, rby = cy(7);
            boolean rbh = in(rbx, rby, 220, 30);
            hud.ui.rect(rbx, rby, 220, 30, rbh ? 0.2f : 0.12f, rbh ? 0.35f : 0.14f, rbh ? 0.5f : 0.2f, 0.92f);
            hud.ui.textC(cx, rby + 9, "REBIND KEYS", 1, 1, 1, 1, sc);
        } else {
            // settings panel sized to fit all 16 rows + seed + hint + BACK
            panel(cx - 270, panelTop(), 540, panelBottom() - panelTop(), sc);
            Renderer.Rtx r = renderer.rtx;
            float px = cx - 260;
            int row = 0;
            cycleRow(px, row++, "GAME MODE", new String[]{"SURVIVAL", "CREATIVE"}, host.creativeMode() ? 1 : 0,
                    "Survival: hearts + timed mining. Creative: fly + instant break", sc);
            toggleRow(px, row++, "RT SHADOWS", r.shadows, "Ray-traced soft sun shadows (voxel DDA rays)", sc);
            cycleRow(px, row++, "RT GI", new String[]{"OFF", "LOW", "HIGH"}, r.gi, "One-bounce global illumination (indirect light)", sc);
            cycleRow(px, row++, "RENDER SCALE", new String[]{"50%", "67%", "77%", "100%"}, renderScaleIdx(r.renderScale),
                    "Internal resolution, FSR1-upscaled to the window", sc);
            toggleRow(px, row++, "RT DENOISER", r.denoise, "Edge-aware spatial filter smoothing the GI", sc);
            toggleRow(px, row++, "RCAS SHARPEN", r.sharpen, "Contrast-adaptive sharpening after upscale", sc);
            toggleRow(px, row++, "SSR", r.ssr, "Screen-space reflections on water", sc);
            toggleRow(px, row++, "BLOOM", r.bloom, "Glow around emissive/lit surfaces", sc);
            toggleRow(px, row++, "FOG", r.fog, "Distance + underwater fog", sc);
            toggleRow(px, row++, "VIGNETTE", r.vignette, "Subtle screen edge darkening", sc);
            toggleRow(px, row++, "DARK-OUT BLIND", r.darkOut, "Accessibility: blind flash dims instead of a white flash", sc);
            rangeRow(px, row++, "RENDER DISTANCE", String.valueOf(host.radius()), "Chunks generated around you", sc);
            rangeRow(px, row++, "FOV", String.valueOf(r.fov), "Field of view in degrees", sc);
            rangeRow(px, row++, "SENSITIVITY", String.format("%.2fX", r.sensMult), "Mouse look speed", sc);
            rangeRow(px, row++, "EXPOSURE", String.format("%.2f EV", r.exposure), "HDR exposure before tone mapping", sc);
            toggleRow(px, row++, "SMOOTH TERRAIN", host.smooth(), "Surface-Nets smooth terrain (vs blocky)", sc);
            cycleRow(px, row++, "TIME OF DAY", new String[]{"DAWN", "NOON", "DUSK", "NIGHT"}, timeIdx, "Sets the sun position", sc);
            // seed field
            boolean sf = seedFocus;
            hud.ui.rect(px, seedY(), 300, 26, sf ? 0.2f : 0.1f, sf ? 0.3f : 0.12f, sf ? 0.45f : 0.16f, 0.9f);
            hud.ui.text(px + 8, seedY() + 8, "SEED: " + seedInput + (sf ? "_" : ""), 1, 1, 1, 1, sc);
            hud.ui.rect(px + 310, seedY(), 120, 26, 0.16f, 0.4f, 0.2f, 0.95f);
            hud.ui.text(px + 330, seedY() + 8, "APPLY", 1, 1, 1, 1, sc);
            hud.ui.text(px, hintY(), "NUMBER = FIXED SEED  |  EMPTY = RANDOM", 0.75f, 0.8f, 0.9f, 0.85f, sc * 0.85f);
            // BACK below everything - no longer overlapping the seed UI
            float bx = cx - 110, by = backY();
            boolean hover = in(bx, by, 220, 30);
            hud.ui.rect(bx, by, 220, 30, hover ? 0.2f : 0.12f, hover ? 0.35f : 0.14f, hover ? 0.5f : 0.2f, 0.92f);
            hud.ui.textC(cx, by + 9, "BACK", 1, 1, 1, 1, sc);
        }
        hud.ui.end();
    }

    private void renderCodex(float cx, float sc) {
        panel(cx - 300, h / 2f - 232, 600, 452, sc);
        float tabY = h / 2f - 216;
        for (int i = 0; i < CODEX_TABS.length; i++) {
            float tw = 96;
            float tx = cx - 300 + 8 + i * (tw + 4);
            boolean sel = i == codexTab;
            hud.ui.rect(tx, tabY, tw, 20, sel ? 0.22f : 0.1f, sel ? 0.4f : 0.12f, sel ? 0.55f : 0.18f, 0.95f);
            String t = CODEX_TABS[i];
            hud.ui.text(tx + 3, tabY + 6, t.length() > 14 ? t.substring(0, 14) : t, 1, 1, 1, sel ? 1 : 0.7f, sc * 0.66f);
        }
        String[] lines = codexLines();
        int maxVis = 25;
        int maxScroll = Math.max(0, lines.length - maxVis);
        codexScroll = Math.clamp(codexScroll, 0, maxScroll);
        float ty = h / 2f - 188;
        for (int i = codexScroll; i < lines.length && i < codexScroll + maxVis; i++) {
            hud.ui.text(cx - 288, ty, lines[i], 0.88f, 0.92f, 0.98f, 1, sc * 0.8f);
            ty += 12.5f * sc * 0.8f + 2;
        }
        hud.ui.text(cx - 288, h / 2f + 200, "WHEEL SCROLLS  |  ESC BACK", 0.6f, 0.68f, 0.8f, 0.9f, sc * 0.7f);
    }

    private String[] codexLines() {
        return switch (codexTab) {
            case 0 -> new String[]{
                    "HOW TO SURVIVE THE STRATA:",
                    "  MINE ORE -> CRUSH -> SMELT -> FORGE TOOLS",
                    "  NIGHTS SPAWN HUSKS; DARK NICHES SPAWN STALKERS",
                    "  QUESTS (TOP RIGHT) LEVEL YOU; LEVELS HEAL",
                    "",
                    "MOVEMENT:",
                    "  WASD MOVE  |  SPACE JUMP (1.27 BLOCKS)",
                    "  LEFT_SHIFT SPRINT (LEFT_ALT ALSO WORKS)",
                    "  C SNEAK  |  X STEP ASSIST  |  Q DODGE (I-FRAMES)",
                    "  F FLY (CREATIVE)  |  SWIM: SPACE RISES IN WATER",
                    "",
                    "COMBAT:",
                    "  LMB MINE / ATTACK  |  RMB PLACE / USE / EXTRACT",
                    "  CRITS: FALLING STRIKE OR SPRINT STRIKE 1.75X",
                    "  STAGGERED MOBS TAKE 1.5X RIPOSTE DAMAGE",
                    "",
                    "LIGHT + DARK:",
                    "  L LIGHTS THE OFF-HAND LANTERN",
                    "  GLOOM STALKERS FLINCH FROM LANTERN + LIGHT",
                    "  F3 PERFORMANCE + RAM + GPU OVERLAY",
            };
            case 1 -> new String[]{
                    "THE PRODUCTION LINE:",
                    "  MINE ORE -> ORE_CRUSHER -> THERMAL_SMELTER",
                    "  -> BLAST_FURNACE -> FORGE TOOLS + WEAPONS",
                    "",
                    "POWER (ELECTRICAL GRID):",
                    "  WATERWHEEL_GENERATOR: NEEDS WATER HEAD ABOVE",
                    "    (A WATER COLUMN 2+ DEEP DRIVES THE WHEEL)",
                    "  DYNAMO_CORE: BURNS FUEL, STANDALONE POWER",
                    "  CAPACITOR_BANK: STORES + BUFFERS THE GRID",
                    "  RELAY_PYLON: CARRIES POWER ACROSS DISTANCE",
                    "  WIRED BY PROXIMITY - MACHINES LINK AUTO",
                    "",
                    "MACHINE STATES (HUD ICON BESIDE CROSSHAIR):",
                    "  FEED EMPTY = HOLLOW SQUARE (ADD INPUT)",
                    "  CLOG = FILLED SQUARE (EXTRACT OUTPUT)",
                    "  LOW VOLTAGE = SAGGING WAVE (MORE POWER)",
                    "  OVERHEAT = RED BURST (LET IT COOL)",
                    "",
                    "WATER PHYSICS:",
                    "  WATER IS A FINITE CA: GRAVITY FIRST, THEN",
                    "  HORIZONTAL LEVELING. LEVEL 8 = SOURCE,",
                    "  7..1 = FLOWING MASS. DAMS BREACH AND FLOOD.",
                    "  WATERWHEELS READ HEAD PRESSURE (COLUMN H).",
            };
            case 2 -> new String[]{
                    "NON-CUBE SHAPES (R = ROTATE, G = CYCLE FORM):",
                    "  HOLD A BUILDING BLOCK AND PRESS G TO CYCLE:",
                    "",
                    "  FULL CUBE      - THE CLASSIC 1x1x1",
                    "  HALF SLAB     - FLAT 0.5 SLAB (TOP/BOTTOM)",
                    "  QUARTER PLATE - 0.5 x 0.25 FOOTING TILE",
                    "  STAIR         - STEP PROFILE, WALK UP FREELY",
                    "  SLOPE 45      - RAMP, WALK UP WITHOUT JUMPING",
                    "  SLOPE CORNER  - DIAGONAL CORNER RAMP",
                    "  CHAMFER EDGE  - CORNER-CUT BLOCK (SOFT EDGE)",
                    "  COLUMN        - CENTERED 0.5x1x0.5 PILLAR",
                    "  GIRDER        - THIN 0.25 BEAM ALONG AN AXIS",
                    "  CORBEL ARCH   - SUPPORTED ARCH TOP",
                    "  CHANNEL TROUGH - SLAB WITH A CENTER GROOVE",
                    "  TRIM EDGE     - THIN L-SHAPED EDGING",
                    "",
                    "  SHAPED CELLS NEVER CULL NEIGHBOR FACES,",
                    "  SUPPORT STAIR/SLOPE WALK-UP COLLISION,",
                    "  AND FIT THE RAYCAST SELECTION BOX.",
                    "  LANDMARKS STAMP THEIR AUTHORED SHAPES.",
            };
            case 3 -> new String[]{
                    "LIGHTING TIERS (SURVIVAL-CRAFTABLE):",
                    "",
                    "  T1 ACCENT / RUNE    LIGHT 6   RADIUS 5",
                    "     ARCHIVED TABLET, RUNE FRAGMENTS",
                    "  T2 TORCH / SCONCE   LIGHT 11  RADIUS 9",
                    "     TORCH + WALL_SCONCE (WARM #FF9B3D)",
                    "  T3 LANTERN / LAMP   LIGHT 13  RADIUS 13",
                    "     PLAYER LANTERN, ARC_BRAZIER, CEILING_LAMP",
                    "  T4 INDUSTRIAL/OPTIC LIGHT 14 RADIUS 16",
                    "     OPTIC_CYAN, WORK LAMPS (CRISP #32E6FF)",
                    "  T5 FLOODLIGHT/MAGMA LIGHT 15 RADIUS 22",
                    "     FLOODLIGHT_TOWER, LAVA, ACTIVE BLAST_FURNACE",
                    "",
                    "  BLOCK LIGHT PROPAGATES 0..15 THROUGH AIR",
                    "  ACROSS CHUNK BORDERS (BFS + SEAM RELIGHT)",
                    "  DYNAMIC LIGHTS: LANTERN TAKES SLOT 0, THEN",
                    "  THE 15 BRIGHTEST SOURCES BY INTENSITY/DIST^2",
            };
            case 4 -> new String[]{
                    "TEMPLATES (PHASE 9):",
                    "  /template list   - THE 4 BUILT-INS + YOUR SAVES",
                    "  /template load <name>  - SELECT FOR STAMPING",
                    "  /template pos1 / pos2 - SELECT A REGION",
                    "  /template save <name> - SAVE IT (SHAPES+MACHINES)",
                    "  /template delete <name>",
                    "",
                    "  CREATIVE: GHOST PREVIEW AT CURSOR,",
                    "    R ROTATES 90, SHIFT+WHEEL VERTICAL OFFSET,",
                    "    RMB STAMPS INSTANTLY, /template undo (5 LEVELS)",
                    "",
                    "  SURVIVAL: A BLUEPRINT ANCHOR PLACES A",
                    "    HOLOGRAM + MATERIALS CHECKLIST HUD;",
                    "    BUILD INTO THE GHOST OR PRESS F ON THE",
                    "    ANCHOR TO AUTO-ASSEMBLE FROM INVENTORY.",
                    "",
                    "  BUILT-INS: hydro_power_station, foundry_smelter_bay,",
                    "    perimeter_floodlight_tower, starter_workshop",
            };
            default -> new String[]{
                    "COMMAND CATALOG (T OR / TO OPEN):",
                    "  /help /time /seed /tp /give /clear /heal /kill",
                    "  /stamp list|<structure>   /locate <landmark>",
                    "  /lantern on|off   /difficulty calm|standard|harsh",
                    "  /keybind list | /keybind <action> <KEY>",
                    "  /template pos1|pos2|save|load|list|delete|undo",
                    "  /perf on|off (F3 TELEMETRY)  /preset low..ultra",
                    "  /sounddebug (voxel acoustics overlay)",
                    "  /creative (full block/mob/catalog)",
                    "  /boss /mobs /mobinfo /biome /rd /fov /scale",
                    "  RTX toggles: /rt /gi /csm /taa /gtao /adapt",
                    "    /ssr /bloom /fog /denoise /sharp /darkout /pom",
                    "  /tone agx|neutral|aces   /machine /power /craft",
                    "",
                    "LORE ARCHIVE:",
                    "  ARCHIVED TABLETS CARRY LANDMARK VIGNETTES",
                    "  READ THEM, PLACE THEM, REBUILD UPWARD",
            };
        };
    }

    private void renderRebind(float cx, float sc) {
        panel(cx - 240, h / 2f - 198, 480, 376, sc);
        hud.ui.textC(cx, h / 2f - 190, "CLICK A KEY BADGE, THEN PRESS A NEW KEY", 1, 0.9f, 0.5f, 1, sc);
        String[] actions = {"jump", "sneak", "sprint", "sprintAlt", "dodge", "lantern", "rotate", "shape", "stepAssist"};
        String[] labels = {"JUMP", "SNEAK", "SPRINT", "SPRINT ALT", "DODGE", "LANTERN", "ROTATE SHAPE", "CYCLE SHAPE", "STEP ASSIST"};
        float bx = cx - 240, by0 = h / 2f - 178;
        for (int i = 0; i < actions.length; i++) {
            float ry = by0 + i * 30;
            hud.ui.text(bx + 8, ry + 7, labels[i], 1, 1, 0.95f, 1, sc);
            boolean armed = actions[i].equals(rebindAction);
            int code = bf.game.Keybinds.key(actions[i]);
            String kn = bf.game.Keybinds.keyName(code);
            hud.ui.rect(bx + 330, ry, 90, 24, armed ? 0.5f : 0.2f, armed ? 0.4f : 0.25f, armed ? 0.2f : 0.35f, 0.95f);
            hud.ui.textC(bx + 375, ry + 7, armed ? "PRESS KEY" : kn, 1, 1, 1, 1, sc * 0.9f);
        }
        hud.ui.textC(cx, by0 + actions.length * 30 + 8,
                "DEFAULTS ARE LINUX-SAFE: NO CTRL CHORDS ANYWHERE", 0.6f, 0.7f, 0.85f, 0.9f, sc * 0.8f);
    }

    private void renderGraphics(float cx, float sc) {
        bf.gfx.Settings q = bf.gfx.Settings.get();
        panel(cx - 270, h / 2f - 150, 540, 340, sc);
        hud.ui.textC(cx, h / 2f - 142, "GRAPHICS QUALITY", 1, 0.9f, 0.5f, 1, sc);
        float px = cx - 260;
        cycleRow(px, 0, "QUALITY PRESET", new String[]{"LOW", "MEDIUM", "HIGH", "ULTRA"}, q.presetIdx(),
                "LOW/ULTRA bundles: RTGI, POM, SSR, shadows, scale, render distance", sc);
        toggleRow(px, 1, "RT GLOBAL ILLUM", q.bool("rtgi"), "One-bounce voxel GI + denoiser", sc);
        toggleRow(px, 2, "POM PARALLAX", q.bool("pom"), "Parallax-occlusion relief on near terrain", sc);
        toggleRow(px, 3, "SSR REFLECTIONS", q.bool("ssr"), "Screen-space reflections on water/glass", sc);
        toggleRow(px, 4, "CSM SHADOWS", q.bool("shadows"), "Cascaded soft sun shadows", sc);
        rangeRow(px, 5, "RENDER DISTANCE", String.valueOf(host.radius()), "Chunks generated around you", sc);
        cycleRow(px, 6, "RENDER SCALE", new String[]{"50%", "67%", "77%", "100%"}, scaleIdx(q.scalePct()),
                "Internal resolution, FSR1-upscaled to the window", sc);
        hud.ui.text(px, h / 2f + 150, "PRESETS APPLY INSTANTLY AND PERSIST TO settings.json", 0.6f, 0.68f, 0.8f, 0.9f, sc * 0.8f);
    }

    private static int scaleIdx(int pct) {
        int[] v = {50, 67, 77, 100};
        for (int i = 0; i < v.length; i++) if (v[i] == pct) return i;
        return 3;
    }

    private void panel(float x, float y, float w, float h, float sc) {
        hud.ui.panel(x, y, w, h, 0.05f, 0.06f, 0.1f, 0.85f);
    }

    private void button(float cx, int row, String label, boolean hover, float sc) {
        float x = cx - 110, y = cy(row);
        hud.ui.rect(x, y, 220, 30, hover ? 0.2f : 0.12f, hover ? 0.35f : 0.14f, hover ? 0.5f : 0.2f, 0.92f);
        hud.ui.textC(cx, y + 9, label, 1, 1, 1, 1, sc);
    }

    private void toggleRow(float x, int row, String label, boolean on, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        hud.ui.rect(bx, by, 70, 24, on ? 0.15f : 0.35f, on ? 0.5f : 0.16f, on ? 0.25f : 0.2f, 0.95f);
        hud.ui.textC(bx + 35, by + 7, on ? "ON" : "OFF", 1, 1, 1, 1, sc);
    }

    private void cycleRow(float x, int row, String label, String[] vals, int idx, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        hud.ui.rect(bx, by, 70, 24, 0.1f, 0.25f, 0.5f, 0.95f);
        hud.ui.textC(bx + 35, by + 7, vals[Math.floorMod(idx, vals.length)], 1, 1, 1, 1, sc);
    }

    private void rangeRow(float x, int row, String label, String val, String desc, float sc) {
        rowBase(x, row, label, desc, sc);
        float bx = x + 330, by = rowY(row);
        // hover feedback so the steppers read as buttons (mx/my updated by mouseMove)
        boolean hoverMinus = in(bx, by, 30, 24);
        boolean hoverPlus = in(bx + 70, by, 30, 24);
        hud.ui.rect(bx, by, 30, 24, hoverMinus ? 0.32f : 0.2f, hoverMinus ? 0.32f : 0.2f, hoverMinus ? 0.38f : 0.25f, 0.95f);
        hud.ui.textC(bx + 15, by + 7, "-", 1, 1, 1, 1, sc);
        hud.ui.rect(bx + 70, by, 30, 24, hoverPlus ? 0.32f : 0.2f, hoverPlus ? 0.32f : 0.2f, hoverPlus ? 0.38f : 0.25f, 0.95f);
        hud.ui.textC(bx + 85, by + 7, "+", 1, 1, 1, 1, sc);
        hud.ui.textC(bx + 50, by + 7, val, 1, 1, 0.8f, 1, sc);
    }

    private void rowBase(float x, int row, String label, String desc, float sc) {
        hud.ui.text(x, rowY(row) + 7, label, 1, 1, 0.95f, 1, sc);
        hud.ui.text(x + 140, rowY(row) + 10, desc, 0.6f, 0.65f, 0.75f, 0.85f, sc * 0.72f);
    }
}
