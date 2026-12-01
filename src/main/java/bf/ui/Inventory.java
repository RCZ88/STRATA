package bf.ui;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Crafting;
import bf.game.GameState;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.entity.Player;
import bf.gfx.Hud;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 2B inventory screens.
 *
 * SURVIVAL: clean 36-slot grid (9 hotbar + 27 backpack) + a side RECIPE BOOK
 * drawer driven by recipes.json. Left-click = pick/swap stack, right-click =
 * split half / place one, shift-click = quick-move.
 *
 * PHASE 10 RECIPE BOOK REBUILD (the crafting UX pass):
 *  - fixed the two click-mapping bugs (hit-test used a different drawer
 *    origin than render, and the click loop stopped one row short of what
 *    was drawn) so a click now crafts exactly the row you see;
 *  - the drawer scrolls its OWN list (the creative catalog's clamp used to
 *    hide every recipe past the 11th);
 *  - text search + category chips + a CRAFTABLE-ONLY switch;
 *  - per-ingredient live counts, green when covered / red when short, no
 *    more mid-word truncation;
 *  - station + era badges: WORKBENCH recipes grey out with a NEEDS BENCH
 *    badge until you stand next to a bench, era recipes show their campaign
 *    unlock ("ERA 1 - POWER THE SUBSTATION SHRINE");
 *  - honest crafting feedback: the toast reports missing ingredients vs
 *    bench vs era, and Crafting.craft rolls back instead of eating inputs
 *    on a full inventory;
 *  - hover a recipe for a full spec card (description, have/need, output).
 *
 * CREATIVE: the searchable block & tool catalog from Phase 1, unchanged
 * (click assigns to the selected hotbar slot) + a machine category tab.
 */
public final class Inventory {
    public boolean open;
    private final Hud hud;
    private boolean survivalMode = true;
    // ---- creative catalog state ----
    private String search = "";
    private int category = 0; // 0 = all
    private int scroll = 0;
    private int hoverId = -1;
    // ---- survival recipe-book state ----
    private String recipeSearch = "";
    private int recipeCat = 0;
    private int recipeScroll = 0;
    private boolean craftableOnly = false;
    private List<Crafting.Recipe> shownRecipes = List.of();
    private boolean benchNear = false;
    private int recipeHover = -1;
    private double mx, my;
    private int w, h;
    private List<Integer> shown = List.of();
    private static final String[] CATS = {"all", "tools", "machine", "natural", "stone", "wood", "built", "decor", "flora", "light", "ore", "liquid"};
    private static final String[] RECIPE_CATS = {"all", "basics", "tools", "light", "grid", "machines", "special"};
    private final Map<Integer, Integer> catCounts = new HashMap<>();

    // ---- cursor stack for the survival grid ----
    private ItemStack cursor = new ItemStack();

    // ---- creative catalog layout (unchanged Phase 1 grid) ----
    private static final float PANEL_W = 620, PANEL_H = 420;
    private static final float CELL = 38, COLS = 12, MAX_ROWS = 7;
    private static final float TAB_W = 62, TAB_H = 18;
    private static final float PAD = 12;

    // ---- survival layout ----
    private static final float S_W = 640, S_H = 432;
    private static final float S_CELL = 32, S_COLS = 9;
    private static final float ROW_H = 34, ROW_GAP = 4;

    private record Grid(float px, float py, float gx, float gy) { }

    private Grid grid(int w, int h) {
        float px = w / 2f - PANEL_W / 2, py = h / 2f - PANEL_H / 2;
        return new Grid(px, py, px + 160, py + 34);
    }

    private Grid sgrid(int w, int h) {
        float px = w / 2f - S_W / 2, py = h / 2f - S_H / 2;
        return new Grid(px, py, px + 16, py + 30);
    }

    /** Left edge + width of the recipe drawer (ONE source of truth for render
     *  AND hit-test - the Phase-9 build drew at one Y and clicked at another). */
    private static int drawerX(Grid g) { return (int) (g.gx + S_COLS * (S_CELL + 2) + 14); }
    private static float drawerWidth(Grid g) { return g.px + S_W - drawerX(g) - 14; }
    private static float drawerTop(Grid g) { return g.py + 58; }

    public Inventory(Hud hud) { this.hud = hud; }

    public void toggle(Player player) {
        open = !open;
        survivalMode = player == null || player.isSurvival();
        if (!open) { search = ""; cursor.itemId = 0; cursor.count = 0; }
    }

    /** True while a text field holds content (letters route to it, not to the
     *  close/console keys). */
    public boolean searchActive() {
        return survivalMode ? !recipeSearch.isEmpty() : !search.isEmpty();
    }

    public void type(int cp) {
        if (survivalMode) {
            if (cp == 8) {
                if (!recipeSearch.isEmpty()) recipeSearch = recipeSearch.substring(0, recipeSearch.length() - 1);
            } else if (cp >= 32 && cp < 127) {
                recipeSearch += Character.toUpperCase((char) cp);
            }
            recipeScroll = 0;
            updateRecipes();
        } else {
            if (cp == 8) {
                if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
            } else if (cp >= 32 && cp < 127) {
                search += Character.toUpperCase((char) cp);
            }
            scroll = 0;
        }
    }

    public void mouseMove(double x, double y, int w, int h) { mx = x; my = y; this.w = w; this.h = h; updateHover(); }

    public void scroll(double dir) {
        if (survivalMode) { recipeScroll = Math.max(0, recipeScroll + (int) -dir); updateRecipes(); }
        else { scroll = Math.max(0, scroll + (int) -dir); updateShown(); }
        updateHover();
    }

    /** Grid cell under (x,y), or -1: skip-relative index into `shown`, same walk as render(). */
    private int cellAt(Grid g, double x, double y) {
        int skip = scroll * (int) COLS;
        int maxCells = (int) (COLS * MAX_ROWS);
        for (int i = skip; i < shown.size() && (i - skip) < maxCells; i++) {
            int col = (i - skip) % (int) COLS, row = (i - skip) / (int) COLS;
            float cx = g.gx + col * CELL, cy = g.gy + row * CELL;
            if (x >= cx && x <= cx + CELL - 2 && y >= cy && y <= cy + CELL - 2) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ clicks

    /** Phase 9: creative catalog clicks now use CURSOR-STACK semantics:
     *  - Left-click a catalog cell: pick up a full stack onto the cursor.
     *  - Left-click a hotbar/inventory slot: place / stack-merge / swap.
     *  - Shift+Left-click a catalog cell: quick-insert into the FIRST OPEN
     *    hotbar slot (NEVER silently overwrite an occupied one).
     *  - Hover + 1-9: swap the hovered slot with hotbar slot 1-9. */
    public void click(double x, double y, int w, int h, boolean shift, int button, GameState state, Player player) {
        this.w = w; this.h = h;
        mx = x; my = y;
        if (survivalMode) { clickSurvival(x, y, w, h, shift, button, state, player); return; }
        // creative catalog
        Grid g = grid(w, h);
        for (int i = 0; i < CATS.length; i++) {
            float tabX = g.px + PAD + (i % 2) * (TAB_W + 6);
            float tabY = g.py + 34 + (i / 2) * (TAB_H + 4);
            if (x >= tabX && x <= tabX + TAB_W && y >= tabY && y <= tabY + TAB_H) {
                category = i;
                scroll = 0;
                updateShown();
                return;
            }
        }
        updateShown();
        int i = cellAt(g, x, y);
        if (i >= 0) {
            int id = shown.get(i);
            if (shift && button == 0) {
                // quick-insert into the FIRST OPEN slot (no overwriting)
                int target = firstOpenSlot(state);
                if (target >= 0) state.inventory.setHotbar(target, id, maxStack(id));
                else state.toast("Hotbar full");
                return;
            }
            // pick a full stack onto the cursor (replacing any held cursor item)
            cursor.itemId = id;
            cursor.count = maxStack(id);
            cursor.durability = 0;
            cursor.maxDurability = 0;
            return;
        }
        // G2.1 FIX: the creative hotbar row clicks through the EXACT geometry
        // the renderer draws (gx + col*(CELL+2), py + PANEL_H - 90). The old
        // path read survivalSlotAt - a DIFFERENT 32 px-pitch grid at a
        // different Y - so the drawn hotbar row never received a click
        // ("click coordinates vs layout rectangles" defect).
        int slot = creativeHotbarAt(g, x, y);
        if (slot >= 0) {
            if (!cursor.isEmpty()) {
                ItemStack s = state.inventory.get(slot);
                if (s.isEmpty()) {
                    s.set(cursor.itemId, cursor.count);
                    s.maxDurability = cursor.maxDurability;
                    s.durability = cursor.durability;
                    cursor.itemId = 0; cursor.count = 0;
                } else if (s.itemId == cursor.itemId) {
                    int left = s.add(cursor.count);
                    cursor.count = left;
                    if (left <= 0) cursor.itemId = 0;
                } else {
                    int ci = cursor.itemId, cc = cursor.count, cmd = cursor.maxDurability, cd = cursor.durability;
                    cursor.set(s.itemId, s.count);
                    cursor.maxDurability = s.maxDurability;
                    cursor.durability = s.durability;
                    s.set(ci, cc);
                    s.maxDurability = cmd;
                    s.durability = cd;
                }
            } else if (!state.inventory.get(slot).isEmpty()) {
                // empty cursor + occupied slot: pick the stack up
                ItemStack s = state.inventory.get(slot);
                cursor.set(s.itemId, s.count);
                cursor.maxDurability = s.maxDurability;
                cursor.durability = s.durability;
                state.inventory.clearSlot(slot);
            }
            return;
        }
        // empty click with a cursor stack: drop it back
        if (!cursor.isEmpty()) { cursor.itemId = 0; cursor.count = 0; }
    }

    /** The creative catalog's own hotbar row: EXACTLY the geometry the
     *  renderer draws (9 cells, 40 px pitch, at py + PANEL_H - 90). */
    private int creativeHotbarAt(Grid g, double x, double y) {
        for (int col = 0; col < 9; col++) {
            float cx = g.gx + col * (CELL + 2), cy = g.py + PANEL_H - 90;
            if (x >= cx && x <= cx + CELL - 2 && y >= cy && y <= cy + CELL - 2) return col;
        }
        return -1;
    }

    private static int maxStack(int id) {
        var d = ItemRegistry.get().def(id);
        return d != null ? d.maxStack : 64;
    }

    private int firstOpenSlot(GameState state) {
        for (int s = 0; s < 9; s++)
            if (state.inventory.get(s).isEmpty()) return s;
        return -1;
    }

    /** Phase 9: hover + 1-9 swaps the hovered slot with hotbar slot n. */
    public void hoverKey(int n, GameState state) {
        if (survivalMode) {
            Grid g = sgrid(w, h);
            int slot = survivalSlotAt(g, mx, my);
            if (slot >= 0) state.inventory.swap(slot, n - 1);
        }
    }

    private int survivalSlotAt(Grid g, double x, double y) {
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < (int) S_COLS; col++) {
                float cx = g.gx + col * (S_CELL + 2), cy = g.gy + row * (S_CELL + 2);
                if (x >= cx && x <= cx + S_CELL && y >= cy && y <= cy + S_CELL) {
                    // row 0-2 = backpack 9..35, row 3 = hotbar 0..8
                    return row == 3 ? col : 9 + row * (int) S_COLS + col;
                }
            }
        return -1;
    }

    // ------------------------------------------------------------------ G2.1 hit-test seams (tests + tooltips)

    /** Pixel center of survival slot 0..35 - the EXACT geometry the click
     *  hit-test reads (row 3 = hotbar 0..8, rows 0-2 = backpack 9..35). The
     *  G2.1 tests click through these to prove hitbox <-> slot parity. */
    public static double[] survivalSlotCenter(int w, int h, int slot) {
        float px = w / 2f - S_W / 2f, py = h / 2f - S_H / 2f;
        float gx = px + 16, gy = py + 30;
        int row, col;
        if (slot < 9) { row = 3; col = slot; }
        else { row = (slot - 9) / (int) S_COLS; col = (slot - 9) % (int) S_COLS; }
        return new double[]{gx + col * (S_CELL + 2) + S_CELL / 2.0,
                gy + row * (S_CELL + 2) + S_CELL / 2.0};
    }

    /** Pixel center of the creative catalog's DRAWN hotbar row slot 0..8
     *  (the geometry creativeHotbarAt reads - render == hit parity). */
    public static double[] creativeHotbarSlotCenter(int w, int h, int slot) {
        float px = w / 2f - PANEL_W / 2, py = h / 2f - PANEL_H / 2;
        float gx = px + 160;
        return new double[]{gx + slot * (CELL + 2) + (CELL - 2) / 2.0,
                py + PANEL_H - 90 + (CELL - 2) / 2.0};
    }

    /** Pixel center of the creative catalog cell holding shown-item index i
     *  (same scroll math as cellAt). */
    public static double[] catalogCellCenter(int w, int h, int index) {
        float px = w / 2f - PANEL_W / 2, py = h / 2f - PANEL_H / 2;
        float gx = px + 160, gy = py + 34;
        int skip = 0;   // tests use scroll 0
        int vis = index - skip;
        int col = vis % (int) COLS, row = vis / (int) COLS;
        return new double[]{gx + col * CELL + CELL / 2.0 - 1, gy + row * CELL + CELL / 2.0 - 1};
    }

    // ---- G2.1 test seams (cursor-stack introspection) ----
    /** True when the cursor holds exactly (id, count). */
    public boolean cursorHolds(int id, int count) { return cursor.itemId == id && cursor.count == count; }
    /** True when the cursor carries no stack. */
    public boolean cursorEmptyForTest() { return cursor.isEmpty(); }
    /** Cursor stack size (tests + telemetry). */
    public int cursorCountForTest() { return cursor.count; }

    /** True when (x,y) is OUTSIDE every survival panel region (the return-to-
     *  inventory drop zone the G2.1 tests exercise). */
    public static boolean outsideSurvivalPanel(int w, int h, double x, double y) {
        float px = w / 2f - S_W / 2f, py = h / 2f - S_H / 2f;
        return x < px || x > px + S_W || y < py || y > py + S_H;
    }

    // ------------------------------------------------------------------ workbench proximity

    /** True when a workbench block sits within reach of the player (4 m box,
     *  y+/-2). Recipes tagged station=workbench need this. */
    private boolean nearWorkbench(Player p) {
        if (p == null) return false;
        bf.world.World wo = p.world();
        if (wo == null) return false;
        int bx = (int) Math.floor(p.x), by = (int) Math.floor(p.y), bz = (int) Math.floor(p.z);
        for (int dy = -2; dy <= 2; dy++)
            for (int dz = -4; dz <= 4; dz++)
                for (int dx = -4; dx <= 4; dx++)
                    if (wo.getBlock(bx + dx, by + dy, bz + dz) == Blocks.WORKBENCH) return true;
        return false;
    }

    // ------------------------------------------------------------------ survival clicks

    private void clickSurvival(double x, double y, int w, int h, boolean shift, int button, GameState state, Player player) {
        Grid g = sgrid(w, h);
        PlayerInventory inv = state.inventory;
        int slot = survivalSlotAt(g, x, y);
        if (slot >= 0) {
            if (shift && button == 0) {
                inv.quickMove(slot);
            } else if (button == 2) {   // right-click
                if (cursor.isEmpty()) {
                    ItemStack half = inv.splitHalf(slot);
                    if (half != null) { cursor.itemId = half.itemId; cursor.count = half.count;
                        cursor.maxDurability = half.maxDurability; cursor.durability = half.durability; }
                } else {
                    inv.placeOne(slot, cursor);
                }
            } else {                    // left-click: pick up / swap / merge
                ItemStack s = inv.get(slot);
                if (cursor.isEmpty()) {
                    if (!s.isEmpty()) {
                        cursor.set(s.itemId, s.count);
                        cursor.maxDurability = s.maxDurability;
                        cursor.durability = s.durability;
                        inv.clearSlot(slot);
                    }
                } else if (s.isEmpty()) {
                    inv.get(slot).set(cursor.itemId, cursor.count);
                    inv.get(slot).maxDurability = cursor.maxDurability;
                    inv.get(slot).durability = cursor.durability;
                    cursor.itemId = 0; cursor.count = 0;
                } else if (s.itemId == cursor.itemId && s.maxStack() > 1) {
                    int left = s.add(cursor.count);
                    cursor.count = left;
                    if (left <= 0) cursor.itemId = 0;
                } else {
                    int ci = cursor.itemId, cc = cursor.count, cmd = cursor.maxDurability, cd = cursor.durability;
                    cursor.set(s.itemId, s.count);
                    cursor.maxDurability = s.maxDurability;
                    cursor.durability = s.durability;
                    s.set(ci, cc);
                    s.maxDurability = cmd;
                    s.durability = cd;
                }
            }
            return;
        }
        updateRecipes();
        float dx = drawerX(g), dw = drawerWidth(g);
        // ---- recipe category chips (one row under the header) ----
        float chipY = g.py + 40, chipH = 14;
        float chipW = dw / RECIPE_CATS.length;
        if (y >= chipY && y <= chipY + chipH && x >= dx && x <= dx + dw) {
            int idx = (int) ((x - dx) / chipW);
            if (idx >= 0 && idx < RECIPE_CATS.length) {
                recipeCat = idx;
                recipeScroll = 0;
                updateRecipes();
                state.toast("Recipes: " + RECIPE_CATS[recipeCat].toUpperCase());
            }
            return;
        }
        // ---- craftable-only switch (footer) ----
        float footY = g.py + S_H - 26;
        if (y >= footY && y <= footY + 16 && x >= dx && x <= dx + 118) {
            craftableOnly = !craftableOnly;
            recipeScroll = 0;
            updateRecipes();
            return;
        }
        // ---- recipe rows: SAME geometry as render (the Phase-9 build clicked
        //      14 px above what it drew) ----
        int maxRows = drawerRows(g);
        int idx = (int) ((y - drawerTop(g)) / (ROW_H + ROW_GAP));
        if (idx >= 0 && idx < maxRows) {
            int ri = recipeScroll + idx;
            if (ri < shownRecipes.size()) {
                Crafting.Recipe r = shownRecipes.get(ri);
                String why = Crafting.lockedReason(inv, r, benchNear);
                if (why == null) {
                    if (Crafting.craft(inv, r))
                        state.toast("Crafted " + ItemRegistry.get().name(r.outId)
                                + (r.outCount > 1 ? " x" + r.outCount : ""));
                    else
                        state.toast("INVENTORY FULL - clear space to craft " + ItemRegistry.get().name(r.outId));
                } else {
                    state.toast(why + "  (" + ItemRegistry.get().name(r.outId) + ")");
                }
                updateRecipes();
                return;
            }
        }
        // click outside slots with a cursor stack: drop it back into the inventory
        if (!cursor.isEmpty()) {
            int left = inv.add(cursor.itemId, cursor.count);
            cursor.itemId = 0; cursor.count = 0;
            if (left > 0) state.toast("Inventory full");
        }
    }

    private int drawerRows(Grid g) {
        return Math.max(1, (int) ((g.py + S_H - 30 - drawerTop(g)) / (ROW_H + ROW_GAP)));
    }

    // ------------------------------------------------------------------ recipe filtering

    /** Recomputes the visible recipe list (search + category + craftable-only
     *  + era/station states live in the row render, not the filter). */
    private void updateRecipes() {
        List<Crafting.Recipe> out = new ArrayList<>();
        String cat = RECIPE_CATS[Math.max(0, recipeCat) % RECIPE_CATS.length];
        String q = recipeSearch.trim().toUpperCase();
        for (Crafting.Recipe r : Crafting.all()) {
            if (!cat.equals("all") && !r.tag.equals(cat)) continue;
            if (craftableOnly && !Crafting.canCraftAt(state_inventory, r, benchNear)) continue;
            if (!q.isEmpty()) {
                String name = ItemRegistry.get().name(r.outId).toUpperCase();
                if (!name.contains(q) && !r.outKey.toUpperCase().contains(q)
                        && (r.desc == null || !r.desc.toUpperCase().contains(q)))
                    continue;
            }
            out.add(r);
        }
        shownRecipes = out;
        int maxScroll = Math.max(0, shownRecipes.size() - drawerRows(sgrid(w, h)));
        if (recipeScroll > maxScroll) recipeScroll = maxScroll;
    }

    /** Late-bound so updateRecipes can honour the CRAFTABLE-ONLY filter even
     *  from non-render call paths (typing, wheel). */
    private PlayerInventory state_inventory;

    // ------------------------------------------------------------------ creative catalog

    private void updateShown() {
        List<Integer> out = new ArrayList<>();
        String cat = CATS[Math.max(0, category) % CATS.length];
        if (cat.equals("tools")) {
            for (bf.game.Tools.Def d : bf.game.Tools.all())
                if (search.isEmpty() || d.name.toUpperCase().contains(search) || d.key.toUpperCase().contains(search))
                    out.add(d.id);
        } else {
            for (BlockRegistry.Def d : BlockRegistry.get().all()) {
                if (d.id == 0) continue;
                if (category != 0 && !d.category().equals(cat)) continue;
                if (!search.isEmpty() && !d.name().toUpperCase().contains(search) && !d.key.toUpperCase().contains(search)) continue;
                out.add(d.id);
            }
            if (category == 0) {   // "all" also shows tools + items at the end
                for (bf.game.Tools.Def d : bf.game.Tools.all())
                    if (search.isEmpty() || d.name.toUpperCase().contains(search) || d.key.toUpperCase().contains(search))
                        out.add(d.id);
                for (ItemRegistry.ItemDef d : ItemRegistry.get().explicitItems())
                    if (search.isEmpty() || d.name.toUpperCase().contains(search) || d.key.toUpperCase().contains(search))
                        out.add(d.id);
            }
        }
        shown = out;
        int maxScroll = Math.max(0, (shown.size() - 1) / (int) COLS - (int) MAX_ROWS + 1);
        if (scroll > maxScroll) scroll = maxScroll;
    }

    private void updateHover() {
        hoverId = -1;
        recipeHover = -1;
        if (!open) return;
        if (survivalMode) {
            updateRecipes();
            Grid g = sgrid(w, h);
            if (survivalSlotAt(g, mx, my) < 0) {
                float dy = drawerTop(g);
                int idx = (int) ((my - dy) / (ROW_H + ROW_GAP));
                if (idx >= 0 && idx < drawerRows(g)
                        && mx >= drawerX(g) && mx <= drawerX(g) + drawerWidth(g)
                        && my >= dy) {
                    int ri = recipeScroll + idx;
                    if (ri < shownRecipes.size()) recipeHover = ri;
                }
            }
        } else {
            Grid g = grid(w, h);
            int i = cellAt(g, mx, my);
            if (i >= 0) hoverId = shown.get(i);
        }
    }

    // ------------------------------------------------------------------ render

    public void render(int width, int height, GameState state, Player player) {
        this.state_inventory = state.inventory;
        if (survivalMode) renderSurvival(width, height, state, player);
        else renderCreative(width, height, state);
    }

    private void renderCreative(int width, int height, GameState state) {
        updateShown();
        Grid g = grid(width, height);
        Hud hud = this.hud;
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 620f);
        // Stage D1 UI revamp: the industrial design system - chamfered plate,
        // amber masthead, brass rule, machined category tabs
        hud.ui.plate(g.px, g.py, PANEL_W, PANEL_H, 7);
        hud.ui.text(g.px + 12, g.py + 10, "BLOCK & TOOL CATALOG", bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, sc);
        hud.ui.rect(g.px + 12, g.py + 24, 130, 1, bf.gfx.Ui2D.BRASS[0] * 0.6f, bf.gfx.Ui2D.BRASS[1] * 0.6f, bf.gfx.Ui2D.BRASS[2] * 0.6f, 0.8f);
        hud.ui.text(g.px + PANEL_W - 210, g.py + 10, "SEARCH: ", bf.gfx.Ui2D.BRASS[0], bf.gfx.Ui2D.BRASS[1], bf.gfx.Ui2D.BRASS[2], 1, sc);
        hud.ui.text(g.px + PANEL_W - 210 + 8 * 6 * sc, g.py + 10, search + "_", bf.gfx.Ui2D.CYAN[0], bf.gfx.Ui2D.CYAN[1], bf.gfx.Ui2D.CYAN[2], 1, sc);

        for (int i = 0; i < CATS.length; i++) {
            float tabX = g.px + PAD + (i % 2) * (TAB_W + 6);
            float tabY = g.py + 34 + (i / 2) * (TAB_H + 4);
            boolean sel = i == category;
            hud.ui.plate(tabX, tabY, TAB_W, TAB_H, 3);
            if (sel) hud.ui.voltageRail(tabX + 2, tabY + 3, TAB_H - 6);
            hud.ui.text(tabX + 6, tabY + 5, CATS[i].toUpperCase(), sel ? 1f : 0.58f, sel ? 1f : 0.60f, sel ? 1f : 0.66f, sel ? 1 : 0.8f, sc * 0.9f);
        }

        int skip = scroll * (int) COLS;
        int maxCells = (int) (COLS * MAX_ROWS);
        int idx = 0;
        for (int i = skip; i < shown.size() && (i - skip) < maxCells; i++) {
            int id = shown.get(i);
            int col = idx % (int) COLS, row = idx / (int) COLS;
            float cx = g.gx + col * CELL, cy = g.gy + row * CELL;
            // machined slot: dark well + top-left hairline
            hud.ui.rect(cx, cy, CELL - 2, CELL - 2, 0.085f, 0.095f, 0.115f, 0.92f);
            hud.ui.rect(cx, cy, CELL - 2, 1, 0.18f, 0.19f, 0.22f, 0.9f);
            hud.ui.rect(cx, cy, 1, CELL - 2, 0.15f, 0.16f, 0.19f, 0.85f);
            if (id >= bf.game.Tools.BASE) {
                // GROUP 6: authored vector glyphs for tools/materials
                bf.game.Tools.Def td = bf.game.Tools.def(id);
                ItemRegistry.ItemDef idf = ItemRegistry.get().def(id);
                int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
                bf.gfx.ItemIcons.draw(hud.ui, cx + 1, cy, CELL - 5, id, -1, -1, layer);
            } else {
                BlockRegistry.Def d = BlockRegistry.get().def(id);
                // GROUP 6: machine blocks project their own boxmodel icon
                bf.gfx.ItemIcons.draw(hud.ui, cx + 1, cy, CELL - 5, id, d.layerTop, d.layerSide, -1);
            }
            idx++;
        }
        hud.ui.text(g.px + 12, g.py + PANEL_H - 34, "CLICK = PICK UP STACK   SHIFT+CLICK = INSERT IN OPEN SLOT   WHEEL = SCROLL   E/ESC = CLOSE", 0.85f, 0.9f, 1, 0.9f, sc);
        hud.ui.text(g.px + 12, g.py + PANEL_H - 52, shown.size() + " ITEMS", 0.7f, 0.8f, 0.9f, 0.9f, sc);

        // Phase 9: hotbar row + cursor stack (creative cursor-stack controls)
        for (int col = 0; col < 9; col++) {
            float cx2 = g.gx + col * (CELL + 2), cy2 = g.py + PANEL_H - 90;
            hud.ui.rect(cx2, cy2, CELL - 2, CELL - 2, 0.10f, 0.105f, 0.125f, 0.92f);
            hud.ui.rect(cx2, cy2, CELL - 2, 1, 0.19f, 0.20f, 0.23f, 0.9f);
            hud.ui.rect(cx2, cy2 + CELL - 3, CELL - 2, 1, bf.gfx.Ui2D.VOLTAGE[0] * 0.75f, bf.gfx.Ui2D.VOLTAGE[1] * 0.75f, bf.gfx.Ui2D.VOLTAGE[2] * 0.75f, 0.5f);
            drawStack(hud, state.inventory.get(col), cx2, cy2, CELL, sc);
        }
        if (!cursor.isEmpty()) drawStack(hud, cursor, (float) mx - CELL / 2, (float) my - CELL / 2, CELL, sc);

        updateHover();
        if (hoverId > 0) renderStatCard(hoverId, sc);
        hud.ui.end();
    }

    /** Phase 8: rich hover STAT CARD - exact weapon damage / reach / poise,
     *  tool durability, potion potency + duration, block hardness + light,
     *  rendered near the cursor for both the creative catalog and the
     *  survival grid. */
    private void renderStatCard(int id, float sc) {
        ItemRegistry ir = ItemRegistry.get();
        String name = ir.name(id);
        List<String> lines = new ArrayList<>();
        ItemRegistry.ItemDef def = ir.def(id);
        ItemRegistry.Weapon wpn = ir.weapon(id);
        if (wpn != null) {
            lines.add(String.format("DMG %.1f   POISE %.0f   REACH %.1f", wpn.damage, wpn.poiseDamage, wpn.reach));
            // GROUP 6: the crit readout (base 5% / +50%)
            lines.add(String.format("CRIT %.0f%%   CRIT DMG +%.0f%%", wpn.critRate * 100, wpn.critDmg * 100));
            lines.add(String.format("STAMINA %.0f PER SWING", wpn.staminaCost));
        }
        if (def != null && def.potion != null) {
            ItemRegistry.Potion p = def.potion;
            lines.add(String.format("HEAL +%.0f   STAMINA +%.0f", p.heal, p.stamina));
            lines.add(String.format("POTENCY %.0f%%   REGEN %.0fs", p.potency * 100, p.durationTicks / 20f));
        }
        if (id > 0 && id < Blocks.COUNT) {
            BlockRegistry.Def bd = BlockRegistry.get().def(id);
            lines.add(String.format("HARDNESS %.1f   LIGHT %d", bd.hardness(), bd.light()));
            lines.add("MASS " + bd.mass() + "   CATEGORY " + bd.category().toUpperCase());
            // GROUP 6.2: the MATERIAL DETAIL the builders asked for - structural
            // strengths + the shape kit this material admits
            if (bd.compressiveStrength() > 0)
                lines.add(String.format("SIGMA-C %.0f   SPAN %d BLOCKS", bd.compressiveStrength(), bd.maxHorizontalSupport()));
            lines.add(bd.shapeLayers() != 1
                    ? "SHAPES: FULL CORE-12 KIT (NEEDS CHISEL)"
                    : "SHAPES: CUBE ONLY");
            if ("machine".equals(bd.category())) lines.add("GRID MACHINE - WIRE TO A GENERATOR");
        } else if (def != null && def.category == ItemRegistry.Category.TOOL) {
            int max = def.maxDurability;
            if (max > 0) lines.add("DURABILITY " + max);
            lines.add("STACK " + def.maxStack);
        } else if (def != null) {
            lines.add("STACK " + def.maxStack + "   " + def.category);
        }
        float cw = hud.ui.textWidth(name, sc) + 16;
        for (String s : lines) cw = Math.max(cw, hud.ui.textWidth(s, sc * 0.72f) + 16);
        float x = (float) mx + 10, y = (float) my - 8;
        if (x + cw > w - 8) x = w - cw - 8;
        float ch = 24 + lines.size() * 13 * sc * 0.8f;
        // Stage D1 UI revamp: the stat card reads as a brass-bezeled
        // oscilloscope screen - the world's diagnostic instrument language
        hud.ui.screenPanel(x, y, cw, ch);
        hud.ui.text(x + 8, y + 8, name, bf.gfx.Ui2D.CERAMIC[0], bf.gfx.Ui2D.CERAMIC[1], bf.gfx.Ui2D.CERAMIC[2], 1, sc);
        float ly = y + 24;
        for (String s : lines) {
            hud.ui.text(x + 8, ly, s, bf.gfx.Ui2D.CYAN[0] * 0.85f, bf.gfx.Ui2D.CYAN[1] * 0.85f, bf.gfx.Ui2D.CYAN[2] * 0.85f, 1, sc * 0.72f);
            ly += 13 * sc * 0.8f;
        }
        hud.ui.voltageRail(x, y + 2, 6);
    }

    private void renderSurvival(int width, int height, GameState state, Player player) {
        Grid g = sgrid(width, height);
        Hud hud = this.hud;
        PlayerInventory inv = state.inventory;
        benchNear = nearWorkbench(player);
        updateRecipes();
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 640f);

        // Stage D1 UI revamp: the chamfered industrial plate + amber masthead
        hud.ui.plate(g.px, g.py, S_W, S_H, 7);
        hud.ui.text(g.px + 16, g.py + 10, "SURVIVAL INVENTORY", bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, sc);
        hud.ui.rect(g.px + 16, g.py + 24, 130, 1, bf.gfx.Ui2D.BRASS[0] * 0.6f, bf.gfx.Ui2D.BRASS[1] * 0.6f, bf.gfx.Ui2D.BRASS[2] * 0.6f, 0.8f);
        hud.ui.text(g.px + 16, g.py + 20, "L-CLICK PICK/SWAP  R-CLICK SPLIT  SHIFT-CLICK QUICK-MOVE", 0.5f, 0.54f, 0.6f, 0.9f, sc * 0.7f);

        // 36 slots: rows 0-2 backpack (9..35), row 3 hotbar (0..8)
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < (int) S_COLS; col++) {
                int slot = row == 3 ? col : 9 + row * (int) S_COLS + col;
                float cx = g.gx + col * (S_CELL + 2), cy = g.gy + row * (S_CELL + 2);
                boolean hotbarRow = row == 3;
                // machined slot well; the hotbar row carries the amber rail
                hud.ui.rect(cx, cy, S_CELL, S_CELL, hotbarRow ? 0.115f : 0.09f, hotbarRow ? 0.12f : 0.095f, hotbarRow ? 0.135f : 0.11f, 0.92f);
                hud.ui.rect(cx, cy, S_CELL, 1, hotbarRow ? 0.22f : 0.17f, hotbarRow ? 0.23f : 0.18f, hotbarRow ? 0.26f : 0.2f, 0.9f);
                if (hotbarRow) hud.ui.rect(cx, cy + S_CELL - 2, S_CELL, 2, bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 0.6f);
                drawStack(hud, inv.get(slot), cx, cy, S_CELL, sc);
            }

        // Phase 8: survival-grid hover STAT CARD (same rich card as the catalog)
        {
            int hoverSlot = -1;
            for (int row = 0; row < 4 && hoverSlot < 0; row++)
                for (int col = 0; col < (int) S_COLS; col++) {
                    float cx = g.gx + col * (S_CELL + 2), cy = g.gy + row * (S_CELL + 2);
                    if (mx >= cx && mx <= cx + S_CELL && my >= cy && my <= cy + S_CELL) {
                        hoverSlot = row == 3 ? col : 9 + row * (int) S_COLS + col;
                        break;
                    }
                }
            if (hoverSlot >= 0) {
                ItemStack hov = inv.get(hoverSlot);
                if (hov != null && !hov.isEmpty()) renderStatCard(hov.itemId, sc);
            }
        }

        // ---- PHASE 10 RECIPE BOOK (rebuilt) ----
        float dx = drawerX(g), dw = drawerWidth(g);
        hud.ui.text(dx, g.py + 12, "RECIPE BOOK", bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 1, sc);
        hud.ui.rect(dx, g.py + 26, 90, 1, bf.gfx.Ui2D.BRASS[0] * 0.6f, bf.gfx.Ui2D.BRASS[1] * 0.6f, bf.gfx.Ui2D.BRASS[2] * 0.6f, 0.8f);
        if (!recipeSearch.isEmpty()) {
            hud.ui.text(dx + dw - hud.ui.textWidth("FIND: " + recipeSearch + "_", sc * 0.75f) - 4, g.py + 12,
                    "FIND: " + recipeSearch + "_", bf.gfx.Ui2D.CYAN[0], bf.gfx.Ui2D.CYAN[1], bf.gfx.Ui2D.CYAN[2], 1, sc * 0.75f);
        }

        // category chips: one machined row, the selected chip carries the rail
        {
            float chipY = g.py + 40, chipH = 14;
            float chipW = dw / RECIPE_CATS.length;
            for (int i = 0; i < RECIPE_CATS.length; i++) {
                float cx0 = dx + i * chipW;
                boolean sel = i == recipeCat;
                hud.ui.rect(cx0 + 1, chipY, chipW - 2, chipH, sel ? 0.14f : 0.075f, sel ? 0.145f : 0.075f, sel ? 0.17f : 0.09f, 0.9f);
                if (sel) hud.ui.voltageRail(cx0 + 1, chipY + 2, chipH - 4);
                String label = RECIPE_CATS[i].toUpperCase();
                float tw = hud.ui.textWidth(label, sc * 0.66f);
                hud.ui.text(cx0 + (chipW - tw) / 2, chipY + 3, label, sel ? 1f : 0.6f, sel ? 1f : 0.62f, sel ? 1f : 0.68f, sel ? 1f : 0.8f, sc * 0.66f);
            }
        }

        int maxRows = drawerRows(g);
        updateHover();
        int rowsDrawn = 0;
        for (int i = recipeScroll; i < shownRecipes.size() && i - recipeScroll < maxRows; i++) {
            Crafting.Recipe r = shownRecipes.get(i);
            float rx = dx, ry = drawerTop(g) + rowsDrawn * (ROW_H + ROW_GAP);
            rowsDrawn++;
            boolean hovered = i == recipeHover;
            boolean hasIngredients = Crafting.canCraft(inv, r);
            boolean stationOk = r.station != Crafting.Station.WORKBENCH || benchNear;
            boolean eraOk = Crafting.eraUnlocked(r);
            boolean can = hasIngredients && stationOk && eraOk;
            // row body: energized plate when craftable, cold well otherwise,
            // warm hover highlight always
            if (hovered) hud.ui.rect(rx, ry, dw, ROW_H, 0.16f, 0.15f, 0.11f, 0.97f);
            hud.ui.rect(rx, ry, dw, ROW_H, can ? 0.13f : 0.065f, can ? 0.135f : 0.065f, can ? 0.16f : 0.075f, hovered ? 0.75f : (can ? 0.96f : 0.6f));
            hud.ui.rect(rx, ry, dw, 1, can ? 0.26f : 0.13f, can ? 0.27f : 0.13f, can ? 0.30f : 0.15f, can ? 0.95f : 0.7f);
            if (can) hud.ui.voltageRail(rx, ry + 2, ROW_H - 4);
            // output icon
            int outId = r.outId;
            if (outId >= bf.game.Tools.BASE) {
                bf.game.Tools.Def td = bf.game.Tools.def(outId);
                ItemRegistry.ItemDef idf = ItemRegistry.get().def(outId);
                int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
                bf.gfx.ItemIcons.draw(hud.ui, rx + 4, ry + 4, ROW_H - 8, outId, -1, -1, layer);
            } else {
                BlockRegistry.Def d = BlockRegistry.get().def(outId);
                bf.gfx.ItemIcons.draw(hud.ui, rx + 4, ry + 4, ROW_H - 8, outId, d.layerTop, d.layerSide, -1);
            }
            // name line (xN when it yields more than one)
            String name = ItemRegistry.get().name(outId) + (r.outCount > 1 ? " x" + r.outCount : "");
            float[] nameCol = can ? bf.gfx.Ui2D.CERAMIC : (!eraOk || !stationOk ? new float[]{0.62f, 0.64f, 0.70f} : bf.gfx.Ui2D.VOLTAGE);
            hud.ui.text(rx + ROW_H + 6, ry + 4, name, nameCol[0], nameCol[1], nameCol[2], can ? 1f : 0.85f, sc * 0.85f);
            // ingredient line: per-ingredient segments, GREEN when covered,
            // RED when short - no more mid-word truncation (wraps to 2 lines)
            float ix = rx + ROW_H + 6, iy = ry + 6 + 11 * sc * 0.8f;
            float maxX = rx + dw - 8;
            boolean first = true;
            for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
                int have = inv.countOf(e.getKey());
                int need = e.getValue();
                String seg = (first ? "" : "  ") + need + "x " + ItemRegistry.get().name(e.getKey()) + " (" + have + ")";
                float segW = hud.ui.textWidth(seg, sc * 0.72f);
                if (!first && ix + segW > maxX) { ix = rx + ROW_H + 6; iy += 10 * sc * 0.8f; seg = need + "x " + ItemRegistry.get().name(e.getKey()) + " (" + have + ")"; segW = hud.ui.textWidth(seg, sc * 0.72f); }
                boolean ok = have >= need;
                hud.ui.text(ix, iy, seg, ok ? 0.42f : 0.92f, ok ? 0.82f : 0.34f, ok ? 0.46f : 0.30f, can ? 1f : 0.9f, sc * 0.72f);
                ix += segW;
                first = false;
            }
            // lock badge (right-aligned): WHY the row is not craftable here
            String badge = !eraOk ? Crafting.eraLabel(r) : (!stationOk ? "NEEDS WORKBENCH" : null);
            if (badge != null) {
                float bw = hud.ui.textWidth(badge, sc * 0.62f);
                hud.ui.text(rx + dw - bw - 6, ry + 4, badge, 0.85f, 0.62f, 0.30f, 0.9f, sc * 0.62f);
            }
        }
        // scroll state hints (both directions, not just "already scrolled")
        int maxScroll = Math.max(0, shownRecipes.size() - maxRows);
        if (maxScroll > 0) {
            String hint = recipeScroll > 0 ? (recipeScroll < maxScroll ? "^ MORE ABOVE   MORE BELOW v" : "^ MORE ABOVE")
                    : "MORE BELOW v";
            hud.ui.text(dx + dw - hud.ui.textWidth(hint, sc * 0.7f) - 4, drawerTop(g) - 5,
                    hint, 0.55f, 0.58f, 0.64f, 0.8f, sc * 0.7f);
        }
        // footer: craftable-only switch + honest hint line
        float footY = g.py + S_H - 26;
        hud.ui.toggleSwitch(dx, footY + 2, 12, 12, craftableOnly);
        hud.ui.text(dx + 16, footY + 3, "CRAFTABLE ONLY", craftableOnly ? 0.9f : 0.55f, craftableOnly ? 0.72f : 0.58f, craftableOnly ? 0.35f : 0.64f, 0.9f, sc * 0.66f);
        String stat = shownRecipes.size() + " RECIPES" + (Crafting.unlockedEra() > 0 ? "   ERA " + Crafting.unlockedEra() : "");
        hud.ui.text(dx + 118, footY + 3, stat, 0.55f, 0.6f, 0.66f, 0.8f, sc * 0.66f);
        hud.ui.text(dx, g.py + S_H - 12, "TYPE = SEARCH   CLICK = CRAFT   WHEEL = SCROLL   E/ESC = CLOSE", 0.5f, 0.54f, 0.6f, 0.85f, sc * 0.62f);

        // recipe hover spec card: description + full ingredient ledger
        if (recipeHover >= 0 && recipeHover < shownRecipes.size() && survivalSlotAt(g, mx, my) < 0) {
            renderRecipeCard(shownRecipes.get(recipeHover), inv, sc);
        }

        // cursor stack on top
        if (!cursor.isEmpty()) drawStack(hud, cursor, (float) mx - S_CELL / 2, (float) my - S_CELL / 2, S_CELL, sc);

        hud.ui.end();
    }

    /** PHASE 10: the recipe spec card - what it makes, why you want it, what
     *  it costs, and where it can be built. */
    private void renderRecipeCard(Crafting.Recipe r, PlayerInventory inv, float sc) {
        Hud hud = this.hud;
        List<String[]> lines = new ArrayList<>();   // text, colorKey
        if (r.desc != null && !r.desc.isEmpty()) lines.add(new String[]{r.desc, "cyan"});
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
            int have = inv.countOf(e.getKey()), need = e.getValue();
            String[] row = {need + "x " + ItemRegistry.get().name(e.getKey()) + " - have " + have,
                    have >= need ? "ok" : "short"};
            lines.add(row);
        }
        if (r.station == Crafting.Station.WORKBENCH) lines.add(new String[]{"STATION: WORKBENCH", "amber"});
        if (r.era > 0) lines.add(new String[]{"UNLOCK: " + Crafting.eraLabel(r), "amber"});
        lines.add(new String[]{"CLICK ROW TO CRAFT", "grey"});
        float cw = 8, nameW = hud.ui.textWidth(ItemRegistry.get().name(r.outId), sc);
        cw = Math.max(cw, nameW + 16);
        for (String[] l : lines) cw = Math.max(cw, hud.ui.textWidth(l[0], sc * 0.72f) + 16);
        float x = (float) mx + 10, y = (float) my - 8;
        if (x + cw > w - 8) x = (float) mx - cw - 10;
        if (x < 8) x = 8;
        float ch = 24 + lines.size() * 13 * sc * 0.8f;
        hud.ui.screenPanel(x, y, cw, ch);
        hud.ui.text(x + 8, y + 8, ItemRegistry.get().name(r.outId), bf.gfx.Ui2D.CERAMIC[0], bf.gfx.Ui2D.CERAMIC[1], bf.gfx.Ui2D.CERAMIC[2], 1, sc);
        float ly = y + 24;
        for (String[] l : lines) {
            float[] col = switch (l[1]) {
                case "cyan" -> bf.gfx.Ui2D.CYAN;
                case "ok" -> new float[]{0.42f, 0.82f, 0.46f};
                case "short" -> new float[]{0.92f, 0.34f, 0.30f};
                case "amber" -> bf.gfx.Ui2D.VOLTAGE;
                default -> new float[]{0.6f, 0.62f, 0.68f};
            };
            hud.ui.text(x + 8, ly, l[0], col[0], col[1], col[2], 1, sc * 0.72f);
            ly += 13 * sc * 0.8f;
        }
        hud.ui.voltageRail(x, y + 2, 6);
    }

    private void drawStack(Hud hud, ItemStack s, float x, float y, float cell, float sc) {
        if (s.isEmpty()) return;
        int id = s.itemId;
        if (id >= bf.game.Tools.BASE) {
            bf.game.Tools.Def td = bf.game.Tools.def(id);
            ItemRegistry.ItemDef idf = ItemRegistry.get().def(id);
            int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
            // GROUP 6: glyph icons - never the plain block cube
            bf.gfx.ItemIcons.draw(hud.ui, x + 3, y + 3, cell - 8, id, -1, -1, layer);
        } else {
            BlockRegistry.Def d = BlockRegistry.get().def(id);
            // GROUP 6: machine blocks project their own boxmodel icon
            bf.gfx.ItemIcons.draw(hud.ui, x + 3, y + 3, cell - 8, id, d.layerTop, d.layerSide, -1);
        }
        // GROUP 6: the gear forge state rides every stack draw (+N pip)
        if (id >= bf.game.Tools.BASE && s.enhLevel > 0)
            hud.ui.textC(x + cell - 9, y + 6, "+" + s.enhLevel, bf.gfx.Ui2D.VOLTAGE[0], bf.gfx.Ui2D.VOLTAGE[1], bf.gfx.Ui2D.VOLTAGE[2], 0.95f, sc * 0.7f);
        if (s.count > 1)
            hud.ui.textC(x + cell - 9, y + cell - 10, String.valueOf(s.count), 1, 1, 1, 0.95f, sc * 0.8f);
        if (s.maxDurability > 0 && s.durability < s.maxDurability) {
            float frac = (float) s.durability / s.maxDurability;
            float dr = 1f - frac, dg = 0.25f + frac * 0.7f;
            hud.ui.rect(x + 3, y + cell - 5, cell - 8, 2, 0.1f, 0.1f, 0.1f, 0.9f);
            hud.ui.rect(x + 3, y + cell - 5, (cell - 8) * frac, 2, dr, dg, 0.1f, 0.95f);
        }
    }
}
