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
 * SURVIVAL: clean 36-slot grid (9 hotbar + 27 backpack) + a side FIELD
 * CRAFTING DRAWER driven by recipes.json. Left-click = pick/swap stack,
 * right-click = split half / place one, shift-click = quick-move between
 * hotbar and backpack. Click a recipe row to craft (craftable rows are lit,
 * the rest stay dim) - zero nested menu bloat.
 *
 * CREATIVE: the searchable block & tool catalog from Phase 1, unchanged
 * (click assigns to the selected hotbar slot).
 */
public final class Inventory {
    public boolean open;
    private final Hud hud;
    private boolean survivalMode = true;
    private String search = "";
    private int category = 0; // 0 = all
    private int scroll = 0;
    private int hoverId = -1;
    private double mx, my;
    private int w, h;
    private List<Integer> shown = List.of();
    private static final String[] CATS = {"all", "tools", "natural", "stone", "wood", "built", "decor", "flora", "light", "ore", "liquid"};
    private final Map<Integer, Integer> catCounts = new HashMap<>();

    // ---- cursor stack for the survival grid ----
    private ItemStack cursor = new ItemStack();

    // ---- creative catalog layout (unchanged Phase 1 grid) ----
    private static final float PANEL_W = 620, PANEL_H = 420;
    private static final float CELL = 26, COLS = 17, MAX_ROWS = 13;
    private static final float TAB_W = 62, TAB_H = 18;
    private static final float PAD = 12;

    // ---- survival layout ----
    private static final float S_W = 640, S_H = 432;
    private static final float S_CELL = 32, S_COLS = 9;

    private record Grid(float px, float py, float gx, float gy) { }

    private Grid grid(int w, int h) {
        float px = w / 2f - PANEL_W / 2, py = h / 2f - PANEL_H / 2;
        return new Grid(px, py, px + 160, py + 34);
    }

    private Grid sgrid(int w, int h) {
        float px = w / 2f - S_W / 2, py = h / 2f - S_H / 2;
        return new Grid(px, py, px + 16, py + 30);
    }

    public Inventory(Hud hud) { this.hud = hud; }

    public void toggle(Player player) {
        open = !open;
        survivalMode = player == null || player.isSurvival();
        if (!open) { search = ""; cursor.itemId = 0; cursor.count = 0; }
    }

    public void type(int cp) {
        if (survivalMode) return;   // no search field in the survival grid
        if (cp == 8) {
            if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
        } else if (cp >= 32 && cp < 127) {
            search += Character.toUpperCase((char) cp);
        }
        scroll = 0;
    }

    public void mouseMove(double x, double y, int w, int h) { mx = x; my = y; this.w = w; this.h = h; updateHover(); }

    public void scroll(double dir) { scroll = Math.max(0, scroll + (int) -dir); updateShown(); updateHover(); }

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
        if (survivalMode) { clickSurvival(x, y, w, h, shift, button, state); return; }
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
        // clicking a hotbar/inventory slot with a cursor stack: place / swap
        int slot = survivalSlotAt(g, x, y);
        if (slot >= 0 && !cursor.isEmpty()) {
            ItemStack s = state.inventory.get(slot);
            if (s.isEmpty()) {
                state.inventory.setHotbar(slot, cursor.itemId, cursor.count);
                cursor.itemId = 0; cursor.count = 0;
            } else if (s.itemId == cursor.itemId) {
                int left = s.add(cursor.count);
                cursor.count = left;
                if (left <= 0) cursor.itemId = 0;
            } else {
                int ci = cursor.itemId, cc = cursor.count;
                cursor.set(s.itemId, s.count);
                state.inventory.setHotbar(slot, ci, cc);
            }
            return;
        }
        // empty click with a cursor stack: drop it back
        if (!cursor.isEmpty()) { cursor.itemId = 0; cursor.count = 0; }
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

    private void clickSurvival(double x, double y, int w, int h, boolean shift, int button, GameState state) {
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
        // field crafting drawer rows
        List<Crafting.Recipe> recipes = Crafting.all();
        int drawerX = (int) (g.px + 16 + S_COLS * (S_CELL + 2) + 14);
        float rowH = 34;
        float drawerY = g.py + 26;
        for (int i = scroll; i < recipes.size() && i < scroll + 9; i++) {
            Crafting.Recipe r = recipes.get(i);
            float rx = drawerX, ry = drawerY + (i - scroll) * (rowH + 4);
            if (x >= rx && x <= rx + 190 && y >= ry && y <= ry + rowH) {
                boolean can = Crafting.canCraft(inv, r);
                if (can) Crafting.craft(inv, r);
                state.toast(can ? "Crafted " + ItemRegistry.get().name(r.outId)
                        : "Missing ingredients");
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
        Grid g = grid(w, h);
        int i = cellAt(g, mx, my);
        if (i >= 0) hoverId = shown.get(i);
    }

    // ------------------------------------------------------------------ render

    public void render(int width, int height, GameState state, Player player) {
        if (survivalMode) renderSurvival(width, height, state);
        else renderCreative(width, height, state);
    }

    private void renderCreative(int width, int height, GameState state) {
        updateShown();
        Grid g = grid(width, height);
        Hud hud = this.hud;
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 620f);
        hud.ui.panel(g.px, g.py, PANEL_W, PANEL_H, 0.04f, 0.05f, 0.08f, 0.9f);
        hud.ui.text(g.px + 12, g.py + 10, "BLOCK & TOOL CATALOG", 1, 0.9f, 0.5f, 1, sc);
        hud.ui.text(g.px + PANEL_W - 210, g.py + 10, "SEARCH: " + search + "_", 0.9f, 0.95f, 1, 1, sc);

        for (int i = 0; i < CATS.length; i++) {
            float tabX = g.px + PAD + (i % 2) * (TAB_W + 6);
            float tabY = g.py + 34 + (i / 2) * (TAB_H + 4);
            boolean sel = i == category;
            hud.ui.rect(tabX, tabY, TAB_W, TAB_H, sel ? 0.25f : 0.12f, sel ? 0.45f : 0.13f, sel ? 0.7f : 0.18f, 0.9f);
            hud.ui.text(tabX + 6, tabY + 5, CATS[i].toUpperCase(), 1, 1, 1, sel ? 1 : 0.8f, sc * 0.9f);
        }

        int skip = scroll * (int) COLS;
        int maxCells = (int) (COLS * MAX_ROWS);
        int idx = 0;
        for (int i = skip; i < shown.size() && (i - skip) < maxCells; i++) {
            int id = shown.get(i);
            int col = idx % (int) COLS, row = idx / (int) COLS;
            float cx = g.gx + col * CELL, cy = g.gy + row * CELL;
            hud.ui.rect(cx, cy, CELL - 2, CELL - 2, 0.10f, 0.11f, 0.15f, 0.9f);
            if (id >= bf.game.Tools.BASE) {
                bf.game.Tools.Def td = bf.game.Tools.def(id);
                ItemRegistry.ItemDef idf = ItemRegistry.get().def(id);
                int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
                if (layer >= 0) hud.ui.iconFlat(cx + 1, cy, CELL - 5, layer);
            } else {
                BlockRegistry.Def d = BlockRegistry.get().def(id);
                hud.ui.icon(cx + 1, cy, CELL - 5, d.layerTop, d.layerSide);
            }
            idx++;
        }
        hud.ui.text(g.px + 12, g.py + PANEL_H - 34, "CLICK = PICK UP STACK   SHIFT+CLICK = INSERT IN OPEN SLOT   WHEEL = SCROLL   E/ESC = CLOSE", 0.85f, 0.9f, 1, 0.9f, sc);
        hud.ui.text(g.px + 12, g.py + PANEL_H - 52, shown.size() + " ITEMS", 0.7f, 0.8f, 0.9f, 0.9f, sc);

        // Phase 9: hotbar row + cursor stack (creative cursor-stack controls)
        for (int col = 0; col < 9; col++) {
            float cx2 = g.gx + col * (CELL + 2), cy2 = g.py + PANEL_H - 90;
            hud.ui.rect(cx2, cy2, CELL - 2, CELL - 2, 0.10f, 0.11f, 0.15f, 0.9f);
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
        hud.ui.panel(x, y, cw, ch, 0.02f, 0.02f, 0.05f, 0.94f);
        hud.ui.text(x + 8, y + 8, name, 1, 1, 0.9f, 1, sc);
        float ly = y + 24;
        for (String s : lines) {
            hud.ui.text(x + 8, ly, s, 0.75f, 0.82f, 0.95f, 1, sc * 0.72f);
            ly += 13 * sc * 0.8f;
        }
    }

    private void renderSurvival(int width, int height, GameState state) {
        Grid g = sgrid(width, height);
        Hud hud = this.hud;
        PlayerInventory inv = state.inventory;
        hud.ui.begin(width, height);
        float sc = Math.max(1.2f, height / 640f);

        hud.ui.panel(g.px, g.py, S_W, S_H, 0.04f, 0.05f, 0.09f, 0.92f);
        hud.ui.text(g.px + 16, g.py + 10, "SURVIVAL INVENTORY", 1, 0.85f, 0.5f, 1, sc);
        hud.ui.text(g.px + 16, g.py + 20, "L-CLICK PICK/SWAP  R-CLICK SPLIT  SHIFT-CLICK QUICK-MOVE", 0.55f, 0.62f, 0.78f, 0.9f, sc * 0.7f);

        // 36 slots: rows 0-2 backpack (9..35), row 3 hotbar (0..8)
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < (int) S_COLS; col++) {
                int slot = row == 3 ? col : 9 + row * (int) S_COLS + col;
                float cx = g.gx + col * (S_CELL + 2), cy = g.gy + row * (S_CELL + 2);
                boolean hotbarRow = row == 3;
                hud.ui.rect(cx, cy, S_CELL, S_CELL, hotbarRow ? 0.13f : 0.10f, hotbarRow ? 0.14f : 0.11f, hotbarRow ? 0.18f : 0.15f, 0.9f);
                if (hotbarRow) hud.ui.rect(cx, cy + S_CELL - 1, S_CELL, 1, 1f, 0.72f, 0.29f, 0.55f);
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

        // ---- Phase 9 RECIPE BOOK drawer (owned / required counts, craftable lit,
        //      machine how-it-works blurbs; click to craft) ----
        List<Crafting.Recipe> recipes = Crafting.all();
        int drawerX = (int) (g.gx + S_COLS * (S_CELL + 2) + 14);
        float drawerW = g.px + S_W - drawerX - 14;
        float drawerY = g.py + 40;
        hud.ui.text(drawerX, g.py + 12, "RECIPE BOOK", 1f, 0.72f, 0.29f, 1, sc);
        float rowH = 34;
        int maxRows = (int) ((g.py + S_H - drawerY - 10) / (rowH + 4));
        for (int i = scroll; i < recipes.size() && i < scroll + maxRows; i++) {
            Crafting.Recipe r = recipes.get(i);
            float rx = drawerX, ry = drawerY + (i - scroll) * (rowH + 4);
            boolean can = Crafting.canCraft(inv, r);
            hud.ui.rect(rx, ry, drawerW, rowH, can ? 0.14f : 0.08f, can ? 0.20f : 0.09f, can ? 0.30f : 0.12f, can ? 0.95f : 0.55f);
            if (can) hud.ui.rect(rx, ry, 2, rowH, 1f, 0.72f, 0.29f, 0.95f);
            // output icon
            int outId = r.outId;
            if (outId >= bf.game.Tools.BASE) {
                bf.game.Tools.Def td = bf.game.Tools.def(outId);
                ItemRegistry.ItemDef idf = ItemRegistry.get().def(outId);
                int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
                if (layer >= 0) hud.ui.iconFlat(rx + 4, ry + 4, rowH - 8, layer);
            } else {
                BlockRegistry.Def d = BlockRegistry.get().def(outId);
                hud.ui.icon(rx + 4, ry + 4, rowH - 8, d.layerTop, d.layerSide);
            }
            String ing = recipeCountsText(inv, r);
            hud.ui.text(rx + rowH + 6, ry + 5, ItemRegistry.get().name(outId) + (r.outCount > 1 ? " x" + r.outCount : ""),
                    1, 1, 0.95f, can ? 1f : 0.55f, sc * 0.85f);
            hud.ui.text(rx + rowH + 6, ry + 5 + 10 * sc * 0.85f, ing, 0.6f, 0.68f, 0.8f, can ? 0.95f : 0.5f, sc * 0.72f);
        }
        if (scroll > 0) hud.ui.text(drawerX, g.py + S_H - 14, "SCROLL FOR MORE", 0.6f, 0.7f, 0.9f, 0.8f, sc * 0.7f);

        // cursor stack on top
        if (!cursor.isEmpty()) drawStack(hud, cursor, (float) mx - S_CELL / 2, (float) my - S_CELL / 2, S_CELL, sc);

        hud.ui.end();
    }

    /** Phase 9: recipe ingredient line with LIVE owned/required counts -
     *  green when the inventory covers the count, red when short. */
    private String recipeCountsText(PlayerInventory inv, Crafting.Recipe r) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
            if (sb.length() > 0) sb.append("  ");
            int have = inv.countOf(e.getKey());
            int need = e.getValue();
            String mark = have >= need ? "+" : "-";
            sb.append(mark).append(need).append("x ").append(ItemRegistry.get().name(e.getKey()))
                    .append("(").append(have).append(")");
        }
        String s = sb.toString();
        return s.length() > 30 ? s.substring(0, 30) : s;
    }

    private String ingredientsText(Crafting.Recipe r) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
            if (sb.length() > 0) sb.append("  ");
            sb.append(e.getValue()).append("x ").append(ItemRegistry.get().name(e.getKey()));
        }
        String s = sb.toString();
        return s.length() > 26 ? s.substring(0, 26) : s;
    }

    private void drawStack(Hud hud, ItemStack s, float x, float y, float cell, float sc) {
        if (s.isEmpty()) return;
        int id = s.itemId;
        if (id >= bf.game.Tools.BASE) {
            bf.game.Tools.Def td = bf.game.Tools.def(id);
            ItemRegistry.ItemDef idf = ItemRegistry.get().def(id);
            int layer = td != null ? td.layer : (idf != null ? idf.layer : -1);
            if (layer >= 0) hud.ui.iconFlat(x + 3, y + 3, cell - 8, layer);
        } else {
            BlockRegistry.Def d = BlockRegistry.get().def(id);
            hud.ui.icon(x + 3, y + 3, cell - 8, d.layerTop, d.layerSide);
        }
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
