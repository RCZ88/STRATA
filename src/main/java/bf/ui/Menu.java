package bf.ui;

import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.gfx.SettingsLayout;
import bf.ui.layout.FlexLayout;
import bf.ui.layout.FlexNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * STRATA PHASE 2: the LAYOUT-DRIVEN menu stack.
 *
 * Every screen except the (already contract-tested) tabbed settings panel is
 * a {@link FlexNode} tree laid out by {@link FlexLayout} (the CSS-Flexbox
 * engine; the lwjgl-yoga backend computes it when natives are present):
 *
 *  - MAIN / CONTROLS / GUIDE / REBIND: NO hardcoded pixel positions - rows
 *    and columns with gap/padding/grow; every TEXT node WORD-WRAPS into its
 *    measured width (nothing can overflow horizontally anymore);
 *  - GUIDE + REBIND + the console history scroll inside GL-scissor-clipped
 *    viewports (clips exactly what draws outside the container);
 *  - ONE GEOMETRY, TWO CONSUMERS: the same laid-out tree feeds the renderer
 *    (drawNode walks it) and the click handler (hitTest) - the DPI-aware
 *    coordinate space and the scroll offset are identical by construction,
 *    so a widget drawn at X always clicks at X.
 *
 * The tabbed settings panel keeps its SettingsLayout contract (the
 * HeadlessTest layout gates at 1280x720 / 1600x900 / 1920x1080) - PART 3
 * delivered it and it is the reference implementation for the same
 * invariants.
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
    /** PHASE 2: guide topic index (left tree -> right reading pane). */
    public int guideTopic = 0;

    // ------------------------------------------------------------------ PART 3: settings panel state
    /** 0 GRAPHICS / 1 AUDIO / 2 CONTROLS / 3 WORLD. */
    public int settingsTab = 0;
    /** Viewport scroll offset (px, content space). */
    public int settingsScroll = 0;
    private boolean thumbDrag = false, sliderDrag = false;
    private int sliderDragIdx = -1;
    /** Geometry as last RENDERED - the click handler hit-tests the same rects. */
    private SettingsLayout lastLayout;
    private List<SettingsLayout.RowLayout> lastRowLayouts;
    private List<Entry> lastEntries;
    private float lastSc = 1;
    private float lastMaxScroll = 0;

    /** True while the tabbed settings panel is the active menu page. */
    public boolean settingsPanelOpen() {
        return open && (page == Page.SETTINGS || page == Page.GRAPHICS);
    }

    /** PHASE 2: the flex tree as last laid out (draw + hit share it). */
    private FlexNode tree;

    // ------------------------------------------------------------------ Host (orchestration)

    public interface Host {
        int radius();
        void setRadius(int r);
        void setTime(double t);
        void regenerate(long s);
        void quit();
        boolean creativeMode();
        void setGameMode(boolean creative);
        void setVsync(boolean on);
        boolean invertY();
        void setInvertY(boolean v);
        boolean stepAssist();
        void setStepAssist(boolean v);
        int autosaveSec();
        void setAutosaveSec(int sec);
        bf.audio.AudioBus audioBus();
        void toastMsg(String msg);
        /** PHASE 1.1: persist the GPU preference (UserGpuPreferences on Windows). */
        void setGpuPref(bf.gfx.GpuPrefs.Pref pref);
        /** PHASE 1.1: save + relaunch to apply the GPU preference. */
        boolean gpuRestart();
    }

    public Menu(Hud hud, Renderer renderer, Host host, Runnable onClose) {
        this.hud = hud;
        this.renderer = renderer;
        this.host = host;
        this.onClose = onClose;
    }

    public void toggle() { open = !open; page = Page.MAIN; seedFocus = false; if (!open) onClose.run(); }
    public void close() { open = false; seedFocus = false; onClose.run(); }

    /** PHASE 2 test/diagnostic accessors (the click-driven pages also change
     *  through the real click() path - see menuFlexHitTestChecks). */
    public Page page() { return page; }
    public void gotoPage(Page p) { page = p; }

    public void mouseMove(double x, double y, int w, int h) { mouseMove(x, y, w, h, false); }

    /** PART 3: cursor move with the mouse-button state, for thumb + slider drags. */
    public void mouseMove(double x, double y, int w, int h, boolean leftDown) {
        mx = x; my = y; this.w = w; this.h = h;
        if (!leftDown) { thumbDrag = false; sliderDrag = false; sliderDragIdx = -1; return; }
        if (thumbDrag && lastLayout != null) dragThumbTo(my);
        if (sliderDrag && lastEntries != null && sliderDragIdx >= 0 && sliderDragIdx < lastEntries.size())
            slideTo(sliderDragIdx, (float) mx);
    }
    public void type(int cp) {
        if (!seedFocus) return;
        if (cp == 8) { if (!seedInput.isEmpty()) seedInput = seedInput.substring(0, seedInput.length() - 1); }
        else if ((cp >= '0' && cp <= '9') || cp == '-' || (cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
            if (seedInput.length() < 18) seedInput += (char) cp;
        }
    }

    private boolean in(float x, float y, float bw, float bh) { return mx >= x && mx <= x + bw && my >= y && my <= y + bh; }

    public void click(double x, double y, int w, int h) {
        this.w = w; this.h = h;
        mx = x; my = y;
        if (page == Page.MAIN) {
            // PHASE 2: the flex tree's own geometry decides (no hardcoded rects)
            FlexNode hit = hitTestFlex((float) x, (float) y);
            if (hit == null) return;
            switch (hit.id) {
                case "main.resume" -> close();
                case "main.settings" -> { page = Page.SETTINGS; settingsTab = 0; settingsScroll = 0; }
                case "main.graphics" -> { page = Page.SETTINGS; settingsTab = 0; settingsScroll = 0; }
                case "main.controls" -> page = Page.CONTROLS;
                case "main.guide" -> { page = Page.GUIDE; codexScroll = 0; }
                case "main.quit" -> host.quit();
            }
        } else if (page == Page.CONTROLS) {
            FlexNode hit = hitTestFlex((float) x, (float) y);
            if (hit == null) return;
            if ("controls.rebind".equals(hit.id)) page = Page.REBIND;
            else if ("controls.back".equals(hit.id)) page = Page.MAIN;
        } else if (page == Page.GUIDE) {
            FlexNode hit = hitTestFlex((float) x, (float) y);
            if (hit == null) return;
            if (hit.id.startsWith("guide.topic.")) {
                guideTopic = Integer.parseInt(hit.id.substring("guide.topic.".length()));
                codexScroll = 0;
            } else if ("guide.back".equals(hit.id)) page = Page.MAIN;
        } else if (page == Page.REBIND) {
            FlexNode hit = hitTestFlex((float) x, (float) y);
            if (hit == null) return;
            // the row, its label and its key badge all arm the same action
            String action = null;
            if (hit.id.startsWith("rebind.row.")) action = hit.id.substring("rebind.row.".length());
            else if (hit.id.startsWith("rebind.key.")) action = hit.id.substring("rebind.key.".length());
            else if (hit.id.startsWith("rebind.label.")) action = hit.id.substring("rebind.label.".length());
            if (action != null) {
                rebindAction = action;
            } else if ("rebind.reset".equals(hit.id)) {
                bf.game.Keybinds.resetDefaults();
                host.toastMsg("CONTROLS RESET TO DEFAULTS");
            } else if ("rebind.back".equals(hit.id)) {
                page = Page.CONTROLS;
            }
        } else if (page == Page.GRAPHICS) {
            page = Page.SETTINGS; settingsTab = 0; settingsScroll = 0;   // PART 3: merged into the panel
        } else {
            clickSettingsPanel();
        }
    }

    /**
     * PHASE 2 hit-test against the LAST RENDERED tree, applying each
     * scrollable viewport's offset exactly like the renderer - the drawn rect
     * and the clickable rect are the same rect by construction.
     */
    private FlexNode hitTestFlex(float x, float y) {
        if (tree == null) return null;
        return hitScrolled(tree, x, y);
    }

    private FlexNode hitScrolled(FlexNode n, float x, float y) {
        if (n.scrollable) {
            float oy = scrollOffset(n);
            FlexNode best = null;
            for (int i = n.children.size() - 1; i >= 0; i--) {
                FlexNode c = n.children.get(i);
                c.y += oy;
                FlexNode hit = hitScrolled(c, x, y);
                c.y -= oy;
                if (hit != null) best = hit;
            }
            if (best == null && !n.id.isEmpty() && n.hits(x, y)) best = n;
            return best;
        }
        return n.hitTest(x, y);
    }

    // ------------------------------------------------------------------ PHASE 2: the flex tree per page

    /** PHASE 2 headless-test hook: builds + lays out a page's tree WITHOUT GL
     *  (no hud/renderer access) so the exact click() path the game drives is
     *  testable headlessly. */
    public FlexNode layoutPage(Page p, int w, int h) {
        this.w = w; this.h = h;
        tree = buildTree(w, h, p);
        FlexLayout.layoutPure(tree, w, h);
        return tree;
    }

    /** Guide topics (left tree) - content lives in {@link #guideBody(int)}. */
    private static final String[] GUIDE_TOPICS = {
            "GETTING STARTED", "CONTROLS", "CURRENT REGION + STRATA", "STRATA GUIDE", "ENEMIES + BOSSES",
            "MACHINES + POWER", "NON-CUBE SHAPES", "LIGHT + DARK", "TEMPLATES", "COMMANDS"
    };

    // ---- G4.4: the LIVE REGION topic (Main feeds it every frame) ----
    /** {style, text} rows describing the player's CURRENT stratum/region:
     *  stratum badge, landform character, hazards, landmarks nearby. Set by
     *  Main; empty (or null) renders the fallback explainer. */
    public static String[][] liveRegionBody = null;

    private float uiScale() { return Math.max(1.2f, h / 620f); }

    /** Builds this page's FlexNode tree (pure - no GL; tests drive it too). */
    FlexNode buildTree(int width, int height, Page p) {
        this.w = width; this.h = height;
        if (p == Page.MAIN) return buildMain();
        if (p == Page.CONTROLS) return buildControls();
        if (p == Page.GUIDE) return buildGuide();
        if (p == Page.REBIND) return buildRebind();
        return FlexNode.column("settings");
    }

    private FlexNode buildMain() {
        FlexNode root = FlexNode.column("main").pad(24).center();
        FlexNode mast = FlexNode.column("main.mast").cross(460).center().gap(4);
        FlexNode title = FlexNode.text("main.title", "STRATA", uiScale() * 1.95f);
        title.style = "title";
        mast.add(title);
        FlexNode sub = FlexNode.text("main.subtitle", "ENGINE DEV - PHASE UI", uiScale() * 0.9f);
        sub.style = "hint";
        mast.add(sub);
        root.add(mast);
        root.add(FlexNode.spacer("main.spacer", 26));
        String[] items = {"RESUME", "SETTINGS", "CONTROLS", "GUIDE / CODEX", "QUIT"};
        String[] ids = {"main.resume", "main.settings", "main.controls", "main.guide", "main.quit"};
        for (int i = 0; i < items.length; i++)
            root.add(buttonNode(ids[i], items[i], uiScale()));
        root.add(FlexNode.spacer("main.spacer2", 14));
        FlexNode foot = FlexNode.text("main.foot", "SETTINGS HOLDS THE GRAPHICS/AUDIO/CONTROLS/WORLD TABS", uiScale() * 0.62f);
        foot.style = "hint";
        root.add(foot);
        return root;
    }

    private FlexNode buttonNode(String id, String label, float sc) {
        FlexNode b = FlexNode.text(id, label, sc).cross(240).pad(0, 8);
        b.style = "button";
        b.justify = FlexNode.Justify.CENTER;
        return b;
    }

    /** A button inside a ROW container: fixed main-axis (width) size instead
     *  of the cross size a column parent would read. */
    private FlexNode rowButtonNode(String id, String label, float sc, float width) {
        FlexNode b = FlexNode.text(id, label, sc).basis(width).pad(0, 8);
        b.style = "button";
        b.justify = FlexNode.Justify.CENTER;
        return b;
    }

    private FlexNode buildControls() {
        FlexNode root = FlexNode.column("controls").pad(24).gap(10);
        FlexNode t = FlexNode.text("controls.title", "CONTROLS", uiScale() * 1.3f);
        t.style = "title";
        root.add(t);
        // two-column cheat sheet: labels column + key column (aligned rows),
        // everything word-wrapped so narrow windows can never collide.
        FlexNode sheet = FlexNode.column("controls.sheet").gap(6).setGrow(1);
        sheet.style = "panel";
        sheet.scrollable = true;
        for (String[] row : controlsSheet()) {
            FlexNode r = FlexNode.row("controls.row." + row[0]).gap(10);
            FlexNode label = FlexNode.text("controls.label." + row[0], row[0], uiScale()).setGrow(1);
            FlexNode key = FlexNode.text("controls.key." + row[0], row[1], uiScale() * 0.85f).basis(150);
            key.style = "key";
            r.add(label);
            r.add(key);
            sheet.add(r);
        }
        root.add(sheet);
        root.add(buttonNode("controls.rebind", "REBIND KEYS", uiScale()));
        root.add(buttonNode("controls.back", "BACK", uiScale()));
        return root;
    }

    private String[][] controlsSheet() {
        bf.game.Keybinds.InputAction[] keys = {
                bf.game.Keybinds.InputAction.FORWARD, bf.game.Keybinds.InputAction.BACK,
                bf.game.Keybinds.InputAction.LEFT, bf.game.Keybinds.InputAction.RIGHT,
                bf.game.Keybinds.InputAction.JUMP, bf.game.Keybinds.InputAction.SPRINT,
                bf.game.Keybinds.InputAction.SNEAK, bf.game.Keybinds.InputAction.DODGE,
                bf.game.Keybinds.InputAction.STEP_ASSIST, bf.game.Keybinds.InputAction.ATTACK,
                bf.game.Keybinds.InputAction.USE, bf.game.Keybinds.InputAction.PICK,
                bf.game.Keybinds.InputAction.INVENTORY, bf.game.Keybinds.InputAction.CONSOLE,
                bf.game.Keybinds.InputAction.PAUSE, bf.game.Keybinds.InputAction.LANTERN,
                bf.game.Keybinds.InputAction.ROTATE, bf.game.Keybinds.InputAction.SHAPE,
                bf.game.Keybinds.InputAction.FLY, bf.game.Keybinds.InputAction.GAMEMODE,
                bf.game.Keybinds.InputAction.VISOR, bf.game.Keybinds.InputAction.REWIND,
                bf.game.Keybinds.InputAction.DEBUG_OVERLAY, bf.game.Keybinds.InputAction.SCREENSHOT,
        };
        String[][] out = new String[keys.length][];
        for (int i = 0; i < keys.length; i++)
            out[i] = new String[]{keys[i].display,
                    bf.game.Keybinds.keyName(bf.game.Keybinds.key(keys[i]))};
        return out;
    }

    private FlexNode buildGuide() {
        FlexNode root = FlexNode.row("guide").pad(16).gap(14);
        root.align = FlexNode.Align.STRETCH;   // both panes fill the full height
        // LEFT: scrollable topic tree
        FlexNode left = FlexNode.column("guide.tree").basis(280).pad(10).gap(6);   // fixed main-axis (width) under the row parent
        left.style = "panel";
        for (int i = 0; i < GUIDE_TOPICS.length; i++) {
            FlexNode topic = FlexNode.text("guide.topic." + i, GUIDE_TOPICS[i], uiScale() * 0.72f).cross(-1);
            topic.style = i == guideTopic ? "button" : "text";
            left.add(topic);
        }
        // RIGHT: reading pane with wrapped paragraphs (scrollable viewport)
        FlexNode right = FlexNode.column("guide.pane").setGrow(1).pad(14).gap(8);
        right.style = "panel";
        right.scrollable = true;
        for (String[] para : guideBody(guideTopic)) {
            FlexNode p = FlexNode.text("guide.para", para[1], uiScale() * (para[0].equals("h") ? 1.1f : 0.85f));
            p.style = para[0].equals("h") ? "title" : "text";
            right.add(p);
        }
        root.add(left);
        root.add(right);
        root.add(rowButtonNode("guide.back", "BACK", uiScale(), 120));
        return root;
    }

    private FlexNode buildRebind() {
        FlexNode root = FlexNode.column("rebind").pad(18).gap(8);
        FlexNode t = FlexNode.text("rebind.title", "REBIND KEYS", uiScale() * 1.25f);
        t.style = "title";
        root.add(t);
        FlexNode hint = FlexNode.text("rebind.hint", "CLICK A KEY BADGE, THEN PRESS A NEW KEY. ESC CANCELS. DUPLICATE KEYS ARE FLAGGED.", uiScale() * 0.7f);
        hint.style = "hint";
        root.add(hint);
        FlexNode list = FlexNode.column("rebind.list").gap(5).setGrow(1);
        list.style = "panel";
        list.scrollable = true;
        List<String> conflicts = new ArrayList<>();
        for (var a : bf.game.Keybinds.conflicts()) conflicts.add(a.name());
        for (bf.game.Keybinds.InputAction a : bf.game.Keybinds.InputAction.values()) {
            FlexNode r = FlexNode.row("rebind.row." + a.name()).gap(10);
            FlexNode label = FlexNode.text("rebind.label." + a.name(), a.display, uiScale() * 0.8f).setGrow(1);
            r.add(label);
            String keyText = bf.game.Keybinds.keyName(bf.game.Keybinds.key(a));
            FlexNode key = FlexNode.text("rebind.key." + a.name(),
                    (rebindAction != null && rebindAction.equals(a.name()) ? "PRESS KEY" : keyText), uiScale() * 0.8f).basis(110);
            key.style = conflicts.contains(a.name()) ? "conflict" : "key";
            r.add(key);
            list.add(r);
        }
        root.add(list);
        FlexNode footer = FlexNode.row("rebind.footer").gap(10);
        footer.add(rowButtonNode("rebind.reset", "RESET TO DEFAULTS", uiScale(), 260));
        footer.add(rowButtonNode("rebind.back", "BACK", uiScale(), 140));
        root.add(footer);
        return root;
    }

    /** Guide article bodies: {style, text} rows - h = heading, p = paragraph. */
    private String[][] guideBody(int topic) {
        return switch (Math.floorMod(topic, GUIDE_TOPICS.length)) {
            case 2 -> {   // G4.4: CURRENT REGION + STRATA (live world state)
                if (liveRegionBody != null && liveRegionBody.length > 0) yield liveRegionBody;
                yield new String[][]{
                        {"h", "CURRENT REGION + STRATA"},
                        {"p", "THE HUD TOP-RIGHT BADGE SHOWS THE STRATUM YOU ARE STANDING IN: S1 SPILLWAY SHELF, S2 SLAG FOUNDRY + BASALT QUARRY, S3 ABYSSAL TRENCH, S4 CLOUD SPIRE, S5 RIFT STRATA."},
                        {"p", "EACH STRATUM HAS ITS OWN LANDFORM CHARACTER, FAUNA AND LANDMARKS - CROSS THE TRANSITION BELTS TO SEE THE WORLD CHANGE."},
                };
            }
            case 0 -> new String[][]{
                    {"h", "HOW TO SURVIVE THE STRATA"},
                    {"p", "MINE ORE, CRUSH IT, SMELT IT, FORGE TOOLS. NIGHTS SPAWN HUSKS - SLAY THEM FOR XP. QUESTS ON THE TOP RIGHT LEVEL YOU UP AND LEVELS HEAL YOU."},
                    {"h", "MOVEMENT"},
                    {"p", "FORWARD/BACK/LEFT/RIGHT MOVE. JUMP JUMPS (1.27 BLOCKS). SPRINT HOLDS LEFT_SHIFT (RIGHT_SHIFT ALSO WORKS). SNEAK CROUCHES. DODGE GIVES I-FRAMES. FLY IS CREATIVE-ONLY (SHIFT DESCENDS WHILE FLYING)."},
                    {"h", "COMBAT"},
                    {"p", "ATTACK (LEFT MOUSE) MINES AND FIGHTS. USE (RIGHT MOUSE) PLACES AND OPERATES MACHINES. CRITS: FALLING STRIKES OR SPRINT STRIKES DEAL 1.75X. STAGGERED MOBS TAKE 1.5X RIPOSTE DAMAGE."},
            };
            case 1 -> new String[][]{
                    {"h", "EVERY CONTROL, ONE PLACE"},
                    {"p", "THE CONTROLS SCREEN LISTS EVERY LIVE BIND. PRESS ESC TO OPEN THE MENU, CHOOSE CONTROLS, THEN REBIND KEYS TO REMAP ANYTHING - THE SAME TABLE PERSISTS TO CONTROLS.JSON."},
                    {"p", "DEFAULTS ARE LINUX-SAFE: NO CTRL CHORDS ANYWHERE, SO IBUS/FCTITX IME USERS NEVER LOSE A KEY."},
                    {"p", "DEBUG: F3 PERF OVERLAY, F4 PROFILER GRAPHS, F9 PERF DUMP, F10 DEBUG VIEW, F2 SCREENSHOT, F11 FULLSCREEN, F1 HIDE HUD."},
            };
            case 3 -> new String[][]{   // was 2: STRATA GUIDE
                    {"h", "THE STRATA"},
                    {"p", "THE WORLD IS FOUR STRATA STACKED DOWNWARD: THE OVERGROWN SHELF, THE SLAG FOUNDRY BASIN, THE ABYSSAL TRENCH AND THE CLOUDED SPIRE CROWN. EACH HOLDS A HERO LANDMARK, MEDIUM POIS AND RUIN SCATTER."},
                    {"p", "TERRAIN IS FRACTIONAL: BLOCKS SIT AT EIGHTH-BLOCK HEIGHTS. STEP ASSIST CLIMBS THE FINE STEPS."},
                    {"p", "STRUCTURAL PHYSICS ARE REAL: LONG CANTILEVERS STRAIN, WARN AND COLLAPSE. BUILD WITH PILLARS."},
            };
            case 4 -> new String[][]{   // was 3: ENEMIES + BOSSES
                    {"h", "ENEMIES"},
                    {"p", "HUSKS PROWL AT NIGHT. CINDERS CRAWL FROM LAVA. STALKERS AND GLOOM STALKERS HAUNT TRUE DARK. SLAG HOUNDS RUN THE FORGE COUNTRY IN PACKS. KILN WARDENS GUARD THE DEEP KILNS."},
                    {"h", "BOSSES"},
                    {"p", "THE HUSK KING RISES WHEN THE QUESTS SUMMON HIM. VALKOR AWAKENS AT THE COLD FORGE FOUNDRY. THE IRON COLOSSUS GUARDS THE BLAST HALL. THE HUD BOSS LOCATOR POINTS THE TRUE BEARING + DISTANCE + ELEVATION."},
            };
            case 5 -> new String[][]{   // was 4: MACHINES + POWER
                    {"h", "THE PRODUCTION LINE"},
                    {"p", "MINE ORE, FEED THE ORE CRUSHER, THEN THE THERMAL SMELTER, THEN THE BLAST FURNACE. FORGE TOOLS AND WEAPONS AT THE WORKBENCH."},
                    {"h", "POWER"},
                    {"p", "WATERWHEEL GENERATORS NEED A WATER HEAD ABOVE. DYNAMO CORES BURN FUEL. CAPACITOR BANKS BUFFER. RELAY PYLONS CARRY POWER ACROSS DISTANCE. MACHINES LINK BY PROXIMITY."},
                    {"h", "MACHINE STATES"},
                    {"p", "HOLLOW SQUARE = EMPTY FEED. FILLED SQUARE = CLOG. SAGGING WAVE = LOW VOLTAGE. RED BURST = OVERHEAT."},
            };
            case 6 -> new String[][]{   // was 5: NON-CUBE SHAPES
                    {"h", "NON-CUBE SHAPES"},
                    {"p", "HOLD A BUILDING BLOCK AND CYCLE ITS FORM: FULL CUBE, HALF SLAB, QUARTER PLATE, STAIR, SLOPE 45, SLOPE CORNER, CHAMFER, COLUMN, GIRDER, CORBEL ARCH, CHANNEL, TRIM EDGE. ROTATE TURNS THE HELD SHAPE."},
                    {"p", "SHAPED CELLS NEVER CULL NEIGHBOR FACES, SUPPORT WALK-UP COLLISION AND FIT THE RAYCAST SELECTION BOX."},
            };
            case 7 -> new String[][]{   // was 6: LIGHT + DARK
                    {"h", "THE LIGHT LAW"},
                    {"p", "FIRE LETS YOU SEE. CURRENT KEEPS YOU SAFE. EVERY WATT YOU DRAW IS BORROWED FROM THE DARK."},
                    {"p", "UNPOWERED PLAYER LIGHT (TORCH, LANTERN, SCONCE) ONLY ILLUMINATES. GRID-FED LAMPS AT LIGHT 12+ UNSUPPRESS GLOOM SPAWNS, STRIP GLOOM ARMOR AND BURN GLOOM MOBS."},
                    {"p", "NIGHT DEBT RISES WITH DELIVERED WATTS; THE OSCILLOSCOPE'S RESIDUAL TRACE TRACKS IT. GLOOM TIDES GATHER ON THE FRONTIER."},
            };
            case 8 -> new String[][]{   // was 7: TEMPLATES
                    {"h", "TEMPLATES"},
                    {"p", "THE TEMPLATE MANAGER SAVES AND REPLAYS REGIONS WITH SHAPES AND MACHINES. LOAD A TEMPLATE, A GHOST FOLLOWS THE CURSOR, ROTATE SPINS IT, RIGHT-CLICK STAMPS, UNDO REVERTS."},
                    {"p", "BUILT-INS: HYDRO POWER STATION, FOUNDRY SMELTER BAY, PERIMETER FLOODLIGHT TOWER, STARTER WORKSHOP."},
            };
            case 9 -> new String[][]{   // COMMANDS
                    {"h", "COMMAND CATALOG"},
                    {"p", "THE CONSOLE OPENS WITH T OR /. TYPE / AND THE LIVE AUTOCOMPLETE LISTS EVERY SUBCOMMAND, MOB, BOSS, STRUCTURE AND BLOCK ID. TAB COMPLETES. UP/DOWN WALK HISTORY."},
                    {"p", "CORE: SPAWN, PLACE, GIVE, UNDO, BOSS, GPU, PERF, TP. LEGACY: STAMP, LOCATE, PRESET, TEMPLATE, KEYBIND, DIFFICULTY, TONE, POWER, MACHINE, BREAKER."},
            };
            default -> new String[][]{   // defensive: falls through to COMMANDS for any index
                    {"h", "COMMAND CATALOG"},
                    {"p", "THE CONSOLE OPENS WITH T OR /. TYPE / AND THE LIVE AUTOCOMPLETE LISTS EVERY SUBCOMMAND, MOB, BOSS, STRUCTURE AND BLOCK ID. TAB COMPLETES. UP/DOWN WALK HISTORY."},
            };
        };
    }

    // ------------------------------------------------------------------ PHASE 2: render (walk the tree)

    public void key(int key) {
        if (key == 259) type(8); // backspace
    }

    public void render(int width, int height) {
        this.w = width; this.h = height;
        Hud hud = this.hud;
        hud.ui.begin(width, height);
        float sc = uiScale();
        hud.ui.rect(0, 0, width, height, 0.02f, 0.03f, 0.06f, 0.62f);

        if (page == Page.GUIDE || page == Page.REBIND || page == Page.CONTROLS || page == Page.MAIN) {
            // PHASE 2: build + lay out the tree, then draw it. The tree is
            // kept for the click handler - ONE geometry for draw + hit-test.
            tree = buildTree(width, height, page);
            FlexLayout.layout(tree, width, height);
            drawNode(tree, hud, sc);
        } else if (page == Page.GRAPHICS) {
            renderSettingsPanel(sc);   // PART 3: old GRAPHICS page merged into the tabbed panel
        } else {
            renderSettingsPanel(sc);
        }
        hud.ui.end();
    }

    /** Depth-first renderer for the flex tree (word-wrapped text, plates, buttons). */
    private void drawNode(FlexNode n, Hud hud, float sc) {
        boolean hover = !n.id.isEmpty() && n.hits((float) mx, (float) my);
        switch (n.style) {
            case "button" -> {
                boolean danger = "main.quit".equals(n.id);
                float bh = Math.max(n.h, 26 * Math.max(1f, sc * 0.9f));
                hud.ui.plate(n.x, n.y, n.w, bh, 4);
                if (danger) hud.ui.hazardStripes(n.x + n.w - 40, n.y + bh - 5, 34, 4);
                if (hover) hud.ui.voltageRail(n.x + 3, n.y + 3, Math.min(20, bh - 6));
                float[] c = danger ? bf.gfx.Ui2D.HAZARD : (hover ? bf.gfx.Ui2D.VOLTAGE : bf.gfx.Ui2D.CERAMIC);
                if (n.text)
                    for (int i = 0; i < n.lines.size(); i++)
                        hud.ui.textC(n.x + n.w / 2, n.y + i * FlexLayout.lineHeight(n.scale) + 3,
                                n.lines.get(i), c[0], c[1], c[2], 1, n.scale);
                return;
            }
            case "title" -> {
                for (int i = 0; i < n.lines.size(); i++)
                    hud.ui.text(n.x, n.y + i * FlexLayout.lineHeight(n.scale) + 2, n.lines.get(i),
                            bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, n.scale);
                return;
            }
            case "hint" -> {
                for (int i = 0; i < n.lines.size(); i++)
                    hud.ui.text(n.x, n.y + i * FlexLayout.lineHeight(n.scale) + 2, n.lines.get(i),
                            0.55f, 0.62f, 0.74f, 0.95f, n.scale);
                return;
            }
            case "key", "conflict" -> {
                boolean armed = n.id.contains(".key.") && rebindAction != null
                        && n.id.endsWith(rebindAction);
                float[] bc = n.style.equals("conflict") ? bf.gfx.Ui2D.HAZARD
                        : armed ? new float[]{0.5f, 0.4f, 0.2f} : new float[]{0.16f, 0.20f, 0.26f};
                hud.ui.rect(n.x - 3, n.y - 1, n.w + 6, n.h, bc[0], bc[1], bc[2], 0.95f);
                hud.ui.rect(n.x - 3, n.y - 1, n.w + 6, 1, 0.28f, 0.30f, 0.34f, 0.9f);
                for (int i = 0; i < n.lines.size(); i++)
                    hud.ui.textC(n.x + n.w / 2, n.y + i * FlexLayout.lineHeight(n.scale) + 2, n.lines.get(i),
                            n.style.equals("conflict") ? 1f : 0.9f, n.style.equals("conflict") ? 0.85f : 0.94f,
                            n.style.equals("conflict") ? 0.4f : 1f, 1, n.scale);
                return;
            }
            default -> { /* plain text + containers */ }
        }
        if (n.text) {
            for (int i = 0; i < n.lines.size(); i++)
                hud.ui.text(n.x, n.y + i * FlexLayout.lineHeight(n.scale) + 2, n.lines.get(i),
                        0.86f, 0.90f, 0.96f, 0.96f, n.scale);
            return;
        }
        // panel containers
        if ("panel".equals(n.style)) {
            hud.ui.plate(n.x, n.y, n.w, n.h, 6);
            if (n.scrollable) {
                hud.ui.flush();
                org.lwjgl.opengl.GL45C.glEnable(org.lwjgl.opengl.GL45C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL45C.glScissor((int) n.x, (int) (h - n.y - n.h), (int) n.w, (int) n.h);
            }
        }
        float oy = n.scrollable ? scrollOffset(n) : 0;
        for (FlexNode c : n.children) {
            if (n.scrollable) drawScrolled(c, hud, oy);
            else drawNode(c, hud, sc);
        }
        if ("panel".equals(n.style) && n.scrollable) {
            hud.ui.flush();
            org.lwjgl.opengl.GL45C.glDisable(org.lwjgl.opengl.GL45C.GL_SCISSOR_TEST);
        }
    }

    /** Per-page scroll offset for the flex viewports. */
    private float scrollOffset(FlexNode container) {
        if (page == Page.REBIND && "rebind.list".equals(container.id)) return -rebindScroll;
        return -codexScroll;
    }

    /** Scrollable subtree draw (children shifted by the scroll offset). */
    private void drawScrolled(FlexNode c, Hud hud, float oy) {
        float savedY = c.y;
        c.y += oy;
        if (c.y + c.h < 0 || c.y > h) { c.y = savedY; return; }   // outside the viewport
        drawNode(c, hud, 1);
        c.y = savedY;
    }

    // ------------------------------------------------------------------ PART 3: tabbed settings panel

    private static final String[] TABS = {"GRAPHICS", "AUDIO", "CONTROLS", "WORLD"};

    /** One settings row + the action wiring (which of the three is set depends on the kind). */
    private static final class Entry {
        final SettingsLayout.Row row;
        final java.util.function.IntConsumer segment;      // set segmented index
        final Runnable toggle;                              // flip a boolean
        final java.util.function.DoubleConsumer slider;    // set a raw value
        Entry(SettingsLayout.Row row, java.util.function.IntConsumer segment,
              Runnable toggle, java.util.function.DoubleConsumer slider) {
            this.row = row; this.segment = segment; this.toggle = toggle; this.slider = slider;
        }
    }

    /** Builds the rows for the live tab - values read fresh each render/click. */
    private List<Entry> settingsEntries() {
        // G5.1: renderer may be null in headless tests - the row set still builds
        // (against a default Rtx) so the actual widget lambdas stay clickable+
        // testable without a GPU. The live game always passes the real renderer.
        Renderer.Rtx r = renderer != null ? renderer.rtx : new Renderer.Rtx();
        List<Entry> out = new ArrayList<>();
        switch (settingsTab) {
            case 0 -> {   // ---- GRAPHICS ----
                // PHASE 1.1: adapter diagnostics + the GPU preference lever at
                // the top of the Graphics tab (the "runs on the Intel Arc
                // instead of the RTX" fix - OpenGL cannot hot-swap adapters, so
                // the preference applies on the next launch).
                out.add(new Entry(SettingsLayout.Row.info("ACTIVE GPU",
                        (renderer != null ? renderer.gpuName + " | " + renderer.glVendor + " | " + renderer.glVersion
                                + (bf.gfx.GpuPrefs.looksIntegrated(renderer.gpuName)
                                ? " | [!] INTEGRATED ADAPTER - SWITCH BELOW OR USE THE STRATA LAUNCHER" : "")
                                : "HEADLESS PANEL (no GPU)")),
                        null, null, null));
                out.add(new Entry(SettingsLayout.Row.segment("PREFERRED GPU",
                        "Windows hybrid systems: which adapter the game gets on the NEXT launch. High Performance = the discrete RTX/AMD part.",
                        new String[]{"DEFAULT", "POWER SAVE", "HIGH PERF"}, gpuPrefIdx()),
                        i -> host.setGpuPref(gpuPrefValues()[i]), null, null));
                out.add(new Entry(SettingsLayout.Row.action("APPLY GPU PREFERENCE",
                        "Saves the preference and relaunches the game (the session saves first)."),
                        null, () -> {
                            if (!host.gpuRestart())
                                host.toastMsg("GPU PREFERENCE SAVED - RESTART THE GAME TO APPLY");
                        }, null));
                out.add(new Entry(SettingsLayout.Row.segment("QUALITY PRESET",
                        "Overall graphics tier. Stepping down sheds RTGI, POM and SSR before resolution and distance.",
                        new String[]{"LOW", "MEDIUM", "HIGH", "ULTRA"}, bf.gfx.Settings.get().presetIdx()),
                        i -> {
                            bf.gfx.Settings.get().applyPreset(bf.gfx.Settings.PRESETS[i]);
                            bf.gfx.Settings.get().poll(renderer);
                        }, null, null));
                out.add(new Entry(SettingsLayout.Row.segment("RENDER SCALE",
                        "Internal resolution, FSR1-upscaled to the window. 77% is the sweet spot on weak GPUs.",
                        new String[]{"50%", "67%", "77%", "100%"}, renderScaleIdx(r.renderScale)),
                        i -> { int[] scaleOpts = {50, 67, 77, 100}; r.renderScale = scaleOpts[i]; renderer.requestResize(); }, null, null));
                out.add(new Entry(SettingsLayout.Row.segment("GLOBAL ILLUM",
                        "One-bounce voxel global illumination (indirect light) plus its edge-aware denoiser.",
                        new String[]{"OFF", "LOW", "HIGH"}, r.gi), i -> r.gi = i, null, null));
                out.add(new Entry(SettingsLayout.Row.toggle("RT SHADOWS",
                        "Ray-traced soft sun shadows (voxel DDA rays through the cascades).", r.shadows),
                        null, () -> r.shadows = !r.shadows, null));
                out.add(new Entry(SettingsLayout.Row.toggle("SSR",
                        "Screen-space reflections on water and glass.", r.ssr), null, () -> r.ssr = !r.ssr, null));
                out.add(new Entry(SettingsLayout.Row.toggle("DENOISER",
                        "Edge-aware spatial filter smoothing the GI; costs a post pass.", r.denoise),
                        null, () -> r.denoise = !r.denoise, null));
                out.add(new Entry(SettingsLayout.Row.toggle("SHARPEN",
                        "Contrast-adaptive sharpening after the upscale.", r.sharpen),
                        null, () -> r.sharpen = !r.sharpen, null));
                out.add(new Entry(SettingsLayout.Row.toggle("BLOOM",
                        "Glow around emissive and strongly lit surfaces.", r.bloom), null, () -> r.bloom = !r.bloom, null));
                out.add(new Entry(SettingsLayout.Row.toggle("FOG",
                        "Distance and underwater fog.", r.fog), null, () -> r.fog = !r.fog, null));
                out.add(new Entry(SettingsLayout.Row.toggle("VIGNETTE",
                        "Subtle screen edge darkening.", r.vignette), null, () -> r.vignette = !r.vignette, null));
                out.add(new Entry(SettingsLayout.Row.toggle("DARK-OUT BLIND",
                        "Accessibility: the blind flash dims the screen instead of a white flash.", r.darkOut),
                        null, () -> r.darkOut = !r.darkOut, null));
                out.add(new Entry(SettingsLayout.Row.toggle("VSYNC",
                        "Cap frames to the monitor refresh (latency rises, power drops).",
                        bf.gfx.Settings.get().bool("vsync")),
                        null, () -> host.setVsync(!bf.gfx.Settings.get().bool("vsync")), null));
                out.add(new Entry(SettingsLayout.Row.slider("FIELD OF VIEW",
                        "Camera FOV in degrees. 55 is narrow/tele, 110 is wide/fisheye.",
                        55, 110, r.fov, (int) r.fov + " DEG"),
                        null, null, v -> bf.game.GameSettings.setAndApply("fov", v)));   // G5.1 choke point (live + persist + label)
                out.add(new Entry(SettingsLayout.Row.slider("EXPOSURE",
                        "HDR exposure before tone mapping. Raise for gloomy depths.",
                        0.30f, 3.00f, r.exposure, String.format("%.2f EV", r.exposure)),
                        null, null, v -> bf.game.GameSettings.setAndApply("exposure", v)));
            }
            case 1 -> {   // ---- AUDIO ----
                out.add(new Entry(SettingsLayout.Row.slider("MASTER VOLUME",
                        "Bus gain applied to every spatial sound event. 0 mutes the world.",
                        0, 1, audioBus().masterGain, (int) Math.round(audioBus().masterGain * 100) + "%"),
                        null, null, v -> bf.game.GameSettings.setAndApply("masterGain", v)));   // G5.1: persists now
                out.add(new Entry(SettingsLayout.Row.toggle("AUDIO DEBUG",
                        "Print the ambient audio mix + listener state lines to the console.",
                        audioBus().debug), null, () -> audioBus().debug = !audioBus().debug, null));
            }
            case 2 -> {   // ---- CONTROLS ----
                out.add(new Entry(SettingsLayout.Row.slider("MOUSE SENSITIVITY",
                        "Look speed multiplier. 0.25 is precise, 3.0 is twitch.",
                        0.25f, 3.0f, r.sensMult, String.format("%.2fX", r.sensMult)),
                        null, null, v -> bf.game.GameSettings.setAndApply("sens", v)));   // G5.1: persists now
                out.add(new Entry(SettingsLayout.Row.toggle("INVERT Y",
                        "Flip the vertical look axis (flight-sim style).", host.invertY()),
                        null, () -> { host.setInvertY(!host.invertY()); bf.game.GameSettings.setAndApply("invertY", host.invertY()); }, null));
                out.add(new Entry(SettingsLayout.Row.toggle("STEP ASSIST",
                        "Climb 1/8-block terrain steps smoothly (the O key toggles this in game).",
                        host.stepAssist()),
                        null, () -> { host.setStepAssist(!host.stepAssist()); bf.game.GameSettings.setAndApply("stepAssist", host.stepAssist()); }, null));
                out.add(new Entry(SettingsLayout.Row.slider("FIELD OF VIEW",
                        "Camera FOV in degrees (same slider as the GRAPHICS tab).",
                        55, 110, r.fov, (int) r.fov + " DEG"),
                        null, null, v -> bf.game.GameSettings.setAndApply("fov", v)));   // G5.1 choke point
                out.add(new Entry(SettingsLayout.Row.action("REBIND KEYS",
                        "Opens the full rebind page: click a badge, press a new key, ESC cancels."),
                        null, () -> { page = Page.REBIND; rebindScroll = 0; }, null));
            }
            default -> {   // ---- WORLD ----
                out.add(new Entry(SettingsLayout.Row.segment("GAME MODE",
                        "Survival: hearts, timed mining, no flight. Creative: fly (F or double-tap SPACE) and instant break.",
                        new String[]{"SURVIVAL", "CREATIVE"}, host.creativeMode() ? 1 : 0),
                        i -> { host.setGameMode(i == 1); bf.game.GameSettings.setAndApply("gamemode", i == 1); }, null, null));   // G5.1: same path as /gamemode
                out.add(new Entry(SettingsLayout.Row.slider("VIEW DISTANCE",
                        "Chunk radius kept generated around the player. Each step costs mesh + VRAM.",
                        2, 16, host.radius(), host.radius() + " CH"),
                        null, null, v -> bf.game.GameSettings.setAndApply("radius", v)));   // G5.1: live routes to host.setRadius
                out.add(new Entry(SettingsLayout.Row.segment("TIME OF DAY",
                        "Sun position: drives light angle, color and the night spawns.",
                        new String[]{"DAWN", "NOON", "DUSK", "NIGHT"}, timeIdx),
                        i -> { timeIdx = i; host.setTime(new double[]{0.0, 0.25, 0.5, 0.75}[i]); bf.game.GameSettings.setAndApply("timeOfDay", new double[]{0.0, 0.25, 0.5, 0.75}[i]); }, null, null));
                out.add(new Entry(SettingsLayout.Row.segment("AUTOSAVE",
                        "How often edited chunks + your position snapshot to the background save thread.",
                        new String[]{"30S", "60S", "120S", "OFF"}, autosaveIdx()),
                        i -> { host.setAutosaveSec(new int[]{30, 60, 120, 0}[i]); bf.game.GameSettings.setAndApply("autosave", new int[]{30, 60, 120, 0}[i]); }, null, null));
                out.add(new Entry(SettingsLayout.Row.textApply("WORLD SEED",
                        "Type a seed then APPLY: empty means a random one. APPLY regenerates the world.",
                        seedInput), null, null, null));
            }
        }
        return out;
    }

    private int autosaveIdx() {
        int s = host.autosaveSec();
        if (s == 30) return 0; if (s == 60) return 1; if (s == 120) return 2; return 3;
    }

    /** PHASE 1.1: the GPU preference segment index. */
    private static int gpuPrefIdx() {
        return switch (bf.gfx.GpuPrefs.load()) {
            case POWER_SAVING -> 1;
            case HIGH_PERFORMANCE -> 2;
            default -> 0;
        };
    }

    /** Render-scale percent -> segment index (50/67/77/100). */
    private static int renderScaleIdx(int scale) {
        int[] scales = {50, 67, 77, 100};
        for (int i = 0; i < scales.length; i++) if (scales[i] == scale) return i;
        return 3;
    }

    private static bf.gfx.GpuPrefs.Pref[] gpuPrefValues() {
        return new bf.gfx.GpuPrefs.Pref[]{bf.gfx.GpuPrefs.Pref.SYSTEM_DEFAULT,
                bf.gfx.GpuPrefs.Pref.POWER_SAVING, bf.gfx.GpuPrefs.Pref.HIGH_PERFORMANCE};
    }

    private bf.audio.AudioBus audioBus() { return host.audioBus(); }

    // ------------------------------------------------------------------ render

    private void renderSettingsPanel(float sc) {
        SettingsLayout L = SettingsLayout.of(w, h);
        lastLayout = L; lastSc = sc;
        List<Entry> entries = settingsEntries();
        lastEntries = entries;
        List<SettingsLayout.Row> pure = new ArrayList<>(entries.size());
        for (Entry e : entries) pure.add(e.row);
        List<SettingsLayout.RowLayout> rl = SettingsLayout.layoutRows(L, pure, sc);
        lastRowLayouts = rl;

        // panel plate + masthead
        hud.ui.plate(L.panelX, L.panelY, L.panelW, L.panelH, 6);
        hud.ui.text(L.contentLeft, L.tabY + 2, "SETTINGS", bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, sc * 0.9f);
        hud.ui.rect(L.contentLeft + 100 * sc, L.tabY + 14, 60 * sc, 1,
                bf.gfx.Ui2D.BRASS[0] * 0.6f, bf.gfx.Ui2D.BRASS[1] * 0.6f, bf.gfx.Ui2D.BRASS[2] * 0.6f, 0.8f);
        hud.ui.hazardStripes(L.contentRight - 92 * sc, L.tabY + 10, 88 * sc, 4);

        // tab strip (outside the scissor)
        float tabW = (L.contentW - (TABS.length - 1) * 8f * sc) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            float tx = L.contentLeft + i * (tabW + 8f * sc);
            boolean sel = i == settingsTab;
            float ty = L.tabY + 18;
            hud.ui.plate(tx, ty, tabW, SettingsLayout.TAB_H * 0.5f, 3);
            if (sel) hud.ui.voltageRail(tx + 2, ty + 2, 14);
            hud.ui.textC(tx + tabW / 2, ty + 6, TABS[i], sel ? 1f : 0.62f, sel ? 1f : 0.66f, sel ? 1f : 0.72f, 1, sc * 0.7f);
        }

        // footer (outside the scissor): APPLY / RESET / BACK
        float fw = 110f * sc, fh = 26f * sc, fGap = 12f * sc;
        float f1 = L.contentLeft, f2 = f1 + fw + fGap, f3 = L.contentRight - fw;
        float fy = L.footerY + (SettingsLayout.FOOTER_H - 26f * sc) / 2f;
        footerButton(f1, fy, fw, fh, "APPLY", sc);
        footerButton(f2, fy, fw, fh, "RESET", sc);
        footerButton(f3, fy, fw, fh, "BACK", sc);

        // ---- scrolling viewport (scissor-clipped between tabs and footer) ----
        // Ui2D batches everything; flush the panel + tabs + footer BEFORE the
        // scissor goes up, or they would be drawn inside the clip and vanish.
        hud.ui.flush();
        org.lwjgl.opengl.GL45C.glEnable(org.lwjgl.opengl.GL45C.GL_SCISSOR_TEST);
        org.lwjgl.opengl.GL45C.glScissor((int) L.scissorX, (int) L.scissorY, (int) L.scissorW, (int) L.scissorH);
        try {
            float viewportH = L.viewportBottom() - L.viewportTop();
            float contentH = SettingsLayout.contentHeight(rl);
            lastMaxScroll = Math.max(0, contentH - viewportH);
            settingsScroll = (int) Math.clamp(settingsScroll, 0, lastMaxScroll);
            float viewTop = L.viewportTop() - settingsScroll;

            for (int i = 0; i < rl.size(); i++) {
                SettingsLayout.RowLayout r = rl.get(i);
                float rowScreenY = viewTop + r.top;
                if (rowScreenY + r.h < L.viewportTop() - 4) continue;   // scrolled out the top
                if (rowScreenY > L.viewportBottom() + 4) break;          // below the clip
                drawRow(L, r, rowScreenY, entries.get(i), sc);
            }

            // scrollbar in the right padding gutter
            if (lastMaxScroll > 0) {
                float trackX = L.contentRight + (SettingsLayout.PAD_X - SettingsLayout.SCROLLBAR_W) / 2f;
                float trackY = L.viewportTop(), trackH = viewportH;
                hud.ui.rect(trackX, trackY, SettingsLayout.SCROLLBAR_W, trackH, 0.08f, 0.1f, 0.14f, 0.8f);
                float thumbH = Math.max(24f, viewportH * viewportH / Math.max(1, contentH));
                float thumbY = trackY + (viewportH - thumbH) * (settingsScroll / lastMaxScroll);
                hud.ui.rect(trackX, thumbY, SettingsLayout.SCROLLBAR_W, thumbH, 0.5f, 0.55f, 0.62f, 0.9f);
            }
            // Ui2D batches quads - the clip only bites if the buffered rows are
            // SUBMITTED while the scissor is live, so flush before releasing it.
            hud.ui.flush();
        } finally {
            org.lwjgl.opengl.GL45C.glDisable(org.lwjgl.opengl.GL45C.GL_SCISSOR_TEST);
        }
    }

    private void drawRow(SettingsLayout L, SettingsLayout.RowLayout r, float y, Entry e, float sc) {
        // y is the row's SCREEN top (viewTop - scroll + r.top); the control rects
        // are content-space, so shift them by the same origin (y - r.top)
        float oy = y - r.top;
        // title + wrapped description in the LEFT column (hard-bounded to leftColW)
        hud.ui.text(L.contentLeft, y + 2, e.row.title, 0.92f, 0.94f, 1f, 1, SettingsLayout.TITLE_SC * sc);
        float dy = y + 2 + SettingsLayout.LINE_H * sc;
        for (String line : r.descLines) {
            hud.ui.text(L.contentLeft, dy, line, 0.56f, 0.60f, 0.66f, 0.95f, SettingsLayout.DESC_SC * sc);
            dy += SettingsLayout.LINE_H * sc;
        }
        // control in the RIGHT column
        switch (SettingsLayout.Kind.valueOf(e.row.kind)) {
            case SEGMENT -> {
                for (int i = 0; i < e.row.options.length; i++) {
                    float bx = r.segX[i], by = oy + r.segY, bw = r.segW, bh = r.segH;
                    boolean sel = i == e.row.selected;
                    boolean hov = !thumbDrag && in(bx, by, bw, bh);
                    hud.ui.plate(bx, by, bw, bh, 3);
                    if (sel) hud.ui.voltageRail(bx + 2, by + 2, Math.min(14, bw * 0.2f));
                    hud.ui.textC(bx + bw / 2, by + bh / 2 - 4 * sc, e.row.options[i],
                            sel ? 1f : hov ? 0.85f : 0.6f, sel ? 1f : hov ? 0.88f : 0.64f, sel ? 1f : hov ? 0.95f : 0.72f,
                            1, sc * 0.62f);
                }
            }
            case TOGGLE -> {
                boolean on = e.row.on;
                float px = r.pillX, py = oy + r.pillY, pw = r.pillW, ph = r.pillH;
                hud.ui.plate(px, py, pw, ph, 12);
                hud.ui.rect(px + 2, py + 2, pw - 4, ph - 4,
                        on ? 0.16f : 0.1f, on ? 0.42f : 0.13f, on ? 0.3f : 0.16f, 0.9f);
                float knobX = on ? px + pw - pw * 0.42f : px + 2;
                hud.ui.rect(knobX, py + 2, pw * 0.4f - 4, ph - 4, 0.9f, 0.92f, 0.95f, 1f);
                hud.ui.textC(px + pw / 2, py + ph / 2 - 4 * sc, on ? "ON" : "OFF",
                        on ? 0.2f : 0.5f, on ? 0.6f : 0.55f, on ? 0.25f : 0.6f, 1, sc * 0.62f);
            }
            case SLIDER -> {
                float tx = r.trackX, ty = oy + r.trackY;
                hud.ui.rect(tx, ty, r.trackW, r.trackH, 0.08f, 0.1f, 0.14f, 0.95f);
                float frac = e.row.sliderMax > e.row.sliderMin
                        ? Math.clamp((e.row.sliderValue - e.row.sliderMin) / (e.row.sliderMax - e.row.sliderMin), 0, 1) : 0;
                hud.ui.rect(tx, ty, r.trackW * frac, r.trackH, 0.42f, 0.66f, 0.86f, 0.95f);
                hud.ui.rect(r.knobX, ty - 2 * sc, 14f * sc, r.trackH + 4 * sc, 0.92f, 0.94f, 0.98f, 1f);
                hud.ui.text(r.valueX, oy + r.valueY, e.row.valueText, 0.85f, 0.9f, 0.95f, 1, sc * 0.7f);
            }
            case TEXT_APPLY -> {
                boolean focus = seedFocus;
                float fy = oy + r.fieldY, ay = oy + r.applyY;
                hud.ui.screenPanel(r.fieldX, fy, r.fieldW, r.fieldH);
                hud.ui.text(r.fieldX + 6 * sc, fy + 8 * sc, "SEED:",
                        bf.gfx.Ui2D.BRASS[0], bf.gfx.Ui2D.BRASS[1], bf.gfx.Ui2D.BRASS[2], 1, sc * 0.7f);
                hud.ui.text(r.fieldX + 40 * sc, fy + 8 * sc, e.row.text + (focus ? "_" : ""),
                        bf.gfx.Ui2D.CYAN[0], bf.gfx.Ui2D.CYAN[1], bf.gfx.Ui2D.CYAN[2], 1, sc * 0.7f);
                hud.ui.plate(r.applyX, ay, r.applyW, r.applyH, 4);
                hud.ui.voltageRail(r.applyX + 3, ay + 3, 16);
                hud.ui.textC(r.applyX + r.applyW / 2, ay + 8 * sc, "APPLY",
                        bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, sc * 0.7f);
            }
            case ACTION -> {
                float ax = r.pillX, ay = oy + r.pillY, aw = r.pillW, ah = r.pillH;
                boolean hov = !thumbDrag && in(ax, ay, aw, ah);
                float[] tc = hov ? bf.gfx.Ui2D.VOLTAGE : bf.gfx.Ui2D.CERAMIC;
                hud.ui.plate(ax, ay, aw, ah, 4);
                hud.ui.voltageRail(ax + 3, ay + 3, 16);
                hud.ui.textC(ax + aw / 2, ay + ah / 2 - 4 * sc, e.row.title,
                        tc[0], tc[1], tc[2], 1, sc * 0.62f);
            }
            case INFO -> {
                // label-only diagnostics row: title ceramic + wrapped text in
                // the left column (same wrap contract as every description)
            }
        }
    }

    private void footerButton(float x, float y, float w, float h, String label, float sc) {
        boolean hov = in(x, y, w, h);
        hud.ui.plate(x, y, w, h, 4);
        if (hov) hud.ui.voltageRail(x + 3, y + 3, 18);
        if (label.equals("BACK")) hud.ui.hazardStripes(x + w - 40, y + h - 6, 34, 3);
        hud.ui.textC(x + w / 2, y + h / 2 - 4 * sc, label, hov ? 1f : 0.86f, hov ? 1f : 0.9f, hov ? 1f : 0.96f, 1, sc * 0.72f);
    }

    // ------------------------------------------------------------------ click + drag

    private void clickSettingsPanel() {
        SettingsLayout L = lastLayout;
        if (L == null || lastEntries == null || lastRowLayouts == null) return;   // not rendered yet

        // tab strip
        float sc = lastSc;
        float tabW = (L.contentW - (TABS.length - 1) * 8f * sc) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            float tx = L.contentLeft + i * (tabW + 8f * sc);
            if (in(tx, L.tabY + 18, tabW, SettingsLayout.TAB_H * 0.5f)) {
                settingsTab = i; settingsScroll = 0; seedFocus = false; return;
            }
        }

        // footer: APPLY (re-assert) / RESET (defaults) / BACK
        float fw = 110f * sc, fh = 26f * sc, fGap = 12f * sc;
        float f1 = L.contentLeft, f2 = f1 + fw + fGap, f3 = L.contentRight - fw;
        float fy = L.footerY + (SettingsLayout.FOOTER_H - 26f * sc) / 2f;
        if (in(f1, fy, fw, fh)) {
            bf.gfx.Settings.get().poll(renderer);
            host.toastMsg("SETTINGS APPLIED");
            return;
        }
        if (in(f2, fy, fw, fh)) { resetTab(); return; }
        if (in(f3, fy, fw, fh)) { page = Page.MAIN; seedFocus = false; return; }

        // scrollbar thumb: start a drag
        if (lastMaxScroll > 0) {
            float trackX = L.contentRight + (SettingsLayout.PAD_X - SettingsLayout.SCROLLBAR_W) / 2f;
            if (in(trackX, L.viewportTop(), SettingsLayout.SCROLLBAR_W, L.viewportBottom() - L.viewportTop())) {
                thumbDrag = true;
                dragThumbTo(my);
                return;
            }
        }

        // clicks outside the scrolling viewport are ignored (the clip is the law)
        if (my < L.viewportTop() || my > L.viewportBottom()) { seedFocus = false; return; }
        // The row layouts live in CONTENT space (0 = top of the scroll content),
        // while mx/my are SCREEN space. The renderer draws content at
        // viewportTop() - settingsScroll, so use the SAME origin here - not
        // my +/- scroll, which made every row test compare my against itself.
        float oy = L.viewportTop() - settingsScroll;   // screen y of content origin
        float cy = (float) my - oy;                    // content-space y under the cursor

        for (int i = 0; i < lastRowLayouts.size(); i++) {
            SettingsLayout.RowLayout r = lastRowLayouts.get(i);
            Entry e = lastEntries.get(i);
            if (cy < r.top || cy > r.top + r.h) continue;
            switch (SettingsLayout.Kind.valueOf(e.row.kind)) {
                case SEGMENT -> {
                    for (int k = 0; k < r.segX.length; k++)
                        if (in(r.segX[k], oy + r.segY, r.segW, r.segH)) {
                            if (e.segment != null) e.segment.accept(k);
                            return;
                        }
                }
                case TOGGLE -> {
                    if (in(r.pillX, oy + r.pillY, r.pillW, r.pillH)) {
                        if (e.toggle != null) e.toggle.run();
                        return;
                    }
                }
                case SLIDER -> {
                    if (in(r.trackX - 4, oy + r.trackY - 6, r.trackW + 8, r.trackH + 12)) {
                        sliderDrag = true; sliderDragIdx = i;
                        slideTo(i, (float) mx);
                        return;
                    }
                }
                case TEXT_APPLY -> {
                    if (in(r.fieldX, oy + r.fieldY, r.fieldW, r.fieldH)) { seedFocus = true; return; }
                    if (in(r.applyX, oy + r.applyY, r.applyW, r.applyH)) { applySeed(); return; }
                }
                case ACTION -> {
                    if (in(r.pillX, oy + r.pillY, r.pillW, r.pillH)) {
                        if (e.toggle != null) e.toggle.run();
                        return;
                    }
                }
                case INFO -> { /* label-only row */ }
            }
        }
        seedFocus = false;
    }

    /** Slider drag: pointer x -> raw value. */
    private void slideTo(int idx, float px) {
        SettingsLayout L = lastLayout;
        if (L == null) return;
        SettingsLayout.RowLayout r = lastRowLayouts.get(idx);
        Entry e = lastEntries.get(idx);
        if (e.slider == null) return;
        float frac = Math.clamp((px - r.trackX) / Math.max(1, r.trackW), 0, 1);
        e.slider.accept(e.row.sliderMin + frac * (e.row.sliderMax - e.row.sliderMin));
    }

    /** Thumb drag: pointer y -> scroll offset. */
    private void dragThumbTo(double py) {
        SettingsLayout L = lastLayout;
        if (L == null || lastMaxScroll <= 0) return;
        float viewportH = L.viewportBottom() - L.viewportTop();
        float contentH = viewportH + lastMaxScroll;
        float thumbH = Math.max(24f, viewportH * viewportH / Math.max(1, contentH));
        float frac = (float) Math.clamp((py - L.viewportTop() - thumbH / 2) / Math.max(1, viewportH - thumbH), 0, 1);
        settingsScroll = (int) Math.round(frac * lastMaxScroll);
    }

    private void applySeed() {
        try {
            long sd = seedInput.isEmpty() ? new java.util.Random().nextLong() : Long.parseLong(seedInput, 36);
            seedInput = "";
            host.regenerate(sd);
        } catch (NumberFormatException ignored) { }
    }

    private void resetTab() {
        Renderer.Rtx r = renderer.rtx;
        switch (settingsTab) {
            case 0 -> {
                bf.gfx.Settings.get().applyPreset("medium");
                bf.gfx.Settings.get().poll(renderer);
                r.fov = 70; r.exposure = 1f;
            }
            case 1 -> audioBus().masterGain = 1f;
            case 2 -> { r.sensMult = 1f; host.setInvertY(false); host.setStepAssist(true); }
            default -> { host.setRadius(8); host.setAutosaveSec(60); }
        }
        host.toastMsg("TAB RESET TO DEFAULTS");
    }

    private int timeIdx = 1;

    /** PHASE 2: the rebind capture state (InputController captures the next key). */
    public String rebindAction = null;

    /** Scissor-clipped scroll advance for the guide + rebind viewports. */
    public void scroll(int dir) {
        if (page == Page.GUIDE) codexScroll = Math.max(0, codexScroll - dir * 12);
        else if (page == Page.REBIND) rebindScroll = Math.max(0, rebindScroll - dir * 12);
    }
}
