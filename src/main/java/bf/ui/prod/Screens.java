package bf.ui.prod;

import bf.game.Crafting;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.ui.kit.KitApp;
import bf.ui.kit.KitDocument;
import bf.ui.kit.KitElement;
import bf.ui.kit.KitStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * R14 PRODUCTION SCREEN CONTROLLERS.
 *
 * The single place where the UiKit documents meet real game systems. Laws:
 *   - every value shown comes from an authoritative source (PlayerInventory,
 *     Equipment, Crafting, Keybinds, GuideData, SettingsRegistry, Player) -
 *     the UI can never fabricate gameplay data;
 *   - every visible interactive control routes to a real action (a registry
 *     stage/apply, an inventory mutation, a crafting call, a screen change);
 *   - bindFrame only WRITES the model when a value changed (no layout churn);
 *   - inventory mutations use the authoritative PlayerInventory operations
 *     and preserve full item identity (durability, mk, pins, enhancements).
 */
public final class Screens {
    private Screens() {
    }

    private static KitApp.Services svcRef;

    public static void attachServices(KitApp.Services services) {
        svcRef = services;
    }

    // ---- view-model helper (change-detected writes only) ----------------------
    private static void setIfChanged(String path, Object v) {
        Object cur = KitDocument.MODEL.get(path);
        String s = String.valueOf(v);
        if (cur == null || !s.equals(String.valueOf(cur))) {
            KitDocument.MODEL.set(path, v);
        }
    }

    // ---- per-screen state ------------------------------------------------------
    private static int invSelected = -1;
    private static String invSearch = "";
    private static String craftTag = "all";
    /** R14B P1: the settings search box - filters registry rows by label,
    *  help text and id (the typed registry is the authority). */
    private static String settingsSearch = "";
    private static String craftSearch = "";
    /** R14B (P0.5): the selected recipe row - the details panel and the CRAFT
    *  button bind to it; clicking a row selects, CRAFT is the only path that
    *  consumes ingredients (authoritative Crafting.craft, unchanged). */
    private static int craftSelected = -1;
    private static int codexTopic = 0;
    private static String kbRebinding;

    private static final List<Crafting.Recipe> shownRecipes = new ArrayList<>();

    // ---- lifecycle ---------------------------------------------------------------
    public static void bindModel() {
        syncSettingsRows();
    }

    public static void onOpen(String screen) {
        switch (screen) {
            case "inventory" -> invSelected = -1;
            case "crafting" -> {
            }
            case "graphics", "display", "audio" -> syncSettingsRows();
            default -> {
            }
        }
    }

    public static void bindFrame() {
        KitApp.Services s = svcRef;
        if (s == null) return;
        bindFrame(KitApp.current() == null ? "" : KitApp.current());
    }

    /** per-screen bind pass; the screen name is a parameter so the headless
     *  regression can drive every screen without GL (R14). */
    public static void bindFrame(String screen) {
        KitApp.Services s = svcRef;
        if (s == null) return;
        switch (screen == null ? "" : screen) {
            case "inventory" -> bindInventory(s);
            case "crafting" -> bindCrafting(s);
            case "armor" -> bindArmor(s);
            case "character" -> bindCharacter(s);
            case "controls" -> bindControls(s);
            case "codex" -> bindCodex(s);
            case "graphics", "display", "audio" -> bindSettings(s);
            case "confirm" -> bindConfirm();
            case "pause" -> bindPause(s);
            default -> {
            }
        }
    }

    // ===================================================== PAUSE
    private static void bindPause(KitApp.Services s) {
        setIfChanged("pause.mode", s.player() != null && s.player().isCreative() ? "CREATIVE" : "SURVIVAL");
        setIfChanged("pause.gamepad", bf.ui.kit.GamepadNav.present()
            ? "PAD: " + bf.ui.kit.GamepadNav.name() : "PAD: -");
        setIfChanged("pause.version", "STRATA R14");
        // R14B (P0.6): the pause row shows real persistence state
        setIfChanged("pause.saveStatus", s.saveStatus());
    }

    // ===================================================== INVENTORY
    private static String invSignature(PlayerInventory inv) {
        StringBuilder sb = new StringBuilder(40);
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.get(i);
            sb.append(st.isEmpty() ? 0 : st.itemId).append('x')
                .append(st.count).append(':').append(st.durability).append(';');
        }
        ItemStack h = KitApp.heldStack();
        sb.append(h == null || h.isEmpty() ? '-' : h.itemId + "x" + h.count);
        return sb.toString();
    }

    private static void bindInventory(KitApp.Services s) {
        PlayerInventory inv = s.inventory();
        boolean creative = s.creativeMode();
        setIfChanged("inv.creative", creative);

        // single source of truth for the search box: the MODEL (the textinput
        // commits into it; Screens never keeps a divergent copy)
        Object sv = KitDocument.MODEL.get("inv.search");
        if (sv != null && !invSearch.equals(String.valueOf(sv))) {
            invSearch = String.valueOf(sv);
        }
        String q = invSearch.toLowerCase(Locale.ROOT).trim();
        // change-gated list rebuild: identical inventory -> zero relayout
        String sig = invSignature(inv) + '|' + q + '|' + invSelected;
        if (!sig.equals(invSig)) {
            invSig = sig;
            List<Map<String, Object>> hotbar = new ArrayList<>(9);
            for (int i = 0; i < 9; i++) hotbar.add(slotMap(inv.get(i), i));
            KitDocument.MODEL.set("inv.hotbar", hotbar);
            List<Map<String, Object>> pack = new ArrayList<>(27);
            for (int i = 9; i < 36; i++) pack.add(slotMap(inv.get(i), i));
            KitDocument.MODEL.set("inv.pack", pack);
            if (creative) {
                List<Map<String, Object>> catalog = new ArrayList<>();
                for (int id = 1; id < 8192 && catalog.size() < 90; id++) {
                    var def = bf.game.ItemRegistry.get().def(id);
                    if (def == null) continue;
                    if (!q.isEmpty() && !def.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                    catalog.add(slotMap(new ItemStack(id, 1), -1));
                }
                KitDocument.MODEL.set("inv.catalog", catalog);
            }
        }

        if (invSelected >= 0 && invSelected < 36 && !inv.get(invSelected).isEmpty()) {
            ItemStack st = inv.get(invSelected);
            var def = bf.game.ItemRegistry.get().def(st.itemId);
            var tool = bf.game.Tools.def(st.itemId);
            setIfChanged("inv.selName", def != null ? def.name : nameOf(st.itemId));
            setIfChanged("inv.selCat", def != null ? def.category.name() : "");
            List<String[]> facts = new ArrayList<>();
            if (st.maxDurability > 0) facts.add(new String[]{"DURABILITY", st.durability + "/" + st.maxDurability});
            if (st.count > 1) facts.add(new String[]{"COUNT", String.valueOf(st.count)});
            if (tool != null) {
                facts.add(new String[]{"TOOL", tool.kind.name() + " " + tool.tier.name()});
                facts.add(new String[]{"ATTACK", String.valueOf(tool.attack)});
                facts.add(new String[]{"SPEED", String.format(Locale.ROOT, "%.1fx", tool.speed)});
            }
            if (def != null && def.weapon != null) {
                facts.add(new String[]{"WEAPON", String.format(Locale.ROOT, "DMG %.0f - REACH %.1f",
                    def.weapon.damage, def.weapon.reach)});
            }
            var piece = bf.game.ArmorRegistry.pieceFor(st.itemId);
            if (piece != null) {
                facts.add(new String[]{"ARMOR", piece.set + " MK" + piece.mk});
                facts.add(new String[]{"SLOT", piece.slot.toUpperCase(Locale.ROOT)});
                facts.add(new String[]{"DEFENSE", String.valueOf(piece.defense)});
                if (piece.broken) facts.add(new String[]{"STATE", "BROKEN"});
            }
            StringBuilder sb = new StringBuilder();
            for (String[] f : facts) {
                if (sb.length() > 0) sb.append('|');
                sb.append(f[0]).append('=').append(f[1]);
            }
            setIfChanged("inv.selFacts", sb.toString());
            setIfChanged("inv.selIcon", st.itemId);
            setIfChanged("inv.selIsArmor", piece != null);
        } else {
            setIfChanged("inv.selName", "");
            setIfChanged("inv.selCat", "");
            setIfChanged("inv.selFacts", "");
            setIfChanged("inv.selIsArmor", false);
        }
        setIfChanged("inv.held", heldLabel());
    }

    private static String invSig = "";
    private static String craftSig = "";

    private static String heldLabel() {
        ItemStack h = KitApp.heldStack();
        if (h == null || h.isEmpty()) return "";
        return nameOf(h.itemId) + (h.count > 1 ? " x" + h.count : "");
    }

    private static Map<String, Object> slotMap(ItemStack st, int slotIndex) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slotIndex", slotIndex);
        m.put("icon", st.isEmpty() ? 0 : st.itemId);
        m.put("count", st.isEmpty() || st.count <= 1 ? "" : String.valueOf(st.count));
        m.put("name", st.isEmpty() ? "" : nameOf(st.itemId));
        return m;
    }

    private static String nameOf(int itemId) {
        // the AUTHORITATIVE name resolver (the same one the legacy inventory
        // uses): covers registry items AND block items (planks etc. are not
        // in ItemRegistry.def - the first R14 build showed "? x4" rows)
        String n = bf.game.ItemRegistry.get().name(itemId);
        if (n != null && !n.isEmpty() && !n.startsWith("#")) return n;
        var t = bf.game.Tools.def(itemId);
        return t != null ? t.name : (n == null ? "?" : n);
    }

    // ---- exact item-identity stack copy (durability, mk, pins, enhancements) --
    private static ItemStack copyStack(ItemStack src) {
        ItemStack c = new ItemStack(src.itemId, src.count);
        c.maxDurability = src.maxDurability;
        c.durability = src.durability;
        c.mk = src.mk;
        c.pins = src.pins;
        c.pity = src.pity;
        c.enhLevel = src.enhLevel;
        for (int i = 0; i < 4; i++) {
            c.subKind[i] = src.subKind[i];
            c.subVal[i] = src.subVal[i];
        }
        return c;
    }

    private static void writeStack(ItemStack dst, ItemStack src) {
        dst.set(src.itemId, src.count);
        dst.maxDurability = src.maxDurability;
        dst.durability = src.durability;
        dst.mk = src.mk;
        dst.pins = src.pins;
        dst.pity = src.pity;
        dst.enhLevel = src.enhLevel;
        for (int i = 0; i < 4; i++) {
            dst.subKind[i] = src.subKind[i];
            dst.subVal[i] = src.subVal[i];
        }
    }

    /** legacy-parity click semantics, extended with full identity preservation.
     *  Invariants (HeadlessTest-verified): counts never duplicate or vanish. */
    private static void clickInvSlot(int slotIndex, int button, int mods) {
        PlayerInventory inv = svcRef.inventory();
        ItemStack slot = inv.get(slotIndex);
        ItemStack held = KitApp.heldStack();
        boolean shift = (mods & 1) != 0;

        if (shift && (held == null || held.isEmpty()) && !slot.isEmpty()) {
            inv.quickMove(slotIndex); // authoritative quick-move
            return;
        }
        if (held == null || held.isEmpty()) {
            if (!slot.isEmpty()) {
                if (button == 2) {
                    ItemStack half = inv.splitHalf(slotIndex); // authoritative split
                    if (half != null) KitApp.setHeld(half, slotIndex);
                } else {
                    ItemStack picked = copyStack(slot);
                    inv.clearSlot(slotIndex);
                    KitApp.setHeld(picked, slotIndex);
                }
            }
            return;
        }
        if (button == 2) {
            inv.placeOne(slotIndex, held); // authoritative single-place
            if (held.count <= 0) KitApp.setHeld(null, -1);
            return;
        }
        if (slot.isEmpty()) {
            writeStack(slot, held);
            KitApp.setHeld(null, -1);
            invSelected = slotIndex;
            return;
        }
        if (slot.itemId == held.itemId && slot.maxStack() > 1) {
            int remainder = slot.add(held.count);
            held.count = remainder;
            if (remainder <= 0) KitApp.setHeld(null, -1);
            return;
        }
        ItemStack swapIn = copyStack(held);
        ItemStack swapOut = copyStack(slot);
        writeStack(slot, swapIn);
        KitApp.setHeld(swapOut, slotIndex);
    }

    // ===================================================== CRAFTING
    private static void bindCrafting(KitApp.Services s) {
        PlayerInventory inv = s.inventory();
        boolean bench = s.benchNear();
        setIfChanged("craft.bench", bench ? "WORKBENCH IN RANGE" : "NO WORKBENCH NEARBY");
        setIfChanged("craft.era", "ERA " + Crafting.unlockedEra());

        Object sv = KitDocument.MODEL.get("craft.search");
        if (sv != null && !craftSearch.equals(String.valueOf(sv))) {
            craftSearch = String.valueOf(sv);
        }
        String q = craftSearch.toLowerCase(Locale.ROOT).trim();
        String sig = craftTag + '|' + q + '|' + bench + '|' + Crafting.unlockedEra() + '|' + craftSelected;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.get(i);
            sig += st.isEmpty() ? 0 : st.itemId * 131 + st.count;
        }
        if (!sig.equals(craftSig)) {
            craftSig = sig;
            List<Map<String, Object>> rows = new ArrayList<>();
            shownRecipes.clear();
            for (Crafting.Recipe r : Crafting.all()) {
                if (!craftTag.equals("all") && !r.tag.equals(craftTag)) continue;
                if (!q.isEmpty() && !nameOf(r.outId).toLowerCase(Locale.ROOT).contains(q)) continue;
                shownRecipes.add(r);
                if (rows.size() >= 60) break;
                String locked = Crafting.lockedReason(inv, r, bench);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("icon", r.outId);
                m.put("name", nameOf(r.outId) + (r.outCount > 1 ? " x" + r.outCount : ""));
                m.put("desc", r.desc == null ? "" : r.desc);
                m.put("craftable", locked == null);
                m.put("state", locked != null ? locked : "READY");
                m.put("station", r.station == Crafting.Station.WORKBENCH ? "BENCH" : "FIELD");
                rows.add(m);
            }
            KitDocument.MODEL.set("craft.recipes", rows);
        }

        // R14B (P0.5): the selected-recipe details panel - real ingredient
        // names/icons/current-vs-required counts, station + era requirements,
        // the precise unavailable reason, and an honestly enabled CRAFT
        // action. If the selected row falls out of the filtered list the
        // first visible row is selected instead (never a stale index).
        if (craftSelected < 0 || craftSelected >= shownRecipes.size()) {
            craftSelected = shownRecipes.isEmpty() ? -1 : 0;
        }
        if (craftSelected >= 0 && craftSelected < shownRecipes.size()) {
            Crafting.Recipe r = shownRecipes.get(craftSelected);
            String locked = Crafting.lockedReason(inv, r, bench);
            setIfChanged("craft.detailIcon", r.outId);
            setIfChanged("craft.detailName", nameOf(r.outId) + (r.outCount > 1 ? " x" + r.outCount : ""));
            setIfChanged("craft.detailDesc", r.desc == null ? "" : r.desc);
            setIfChanged("craft.detailStation",
                (r.station == Crafting.Station.WORKBENCH ? "WORKBENCH RECIPE" : "FIELD RECIPE")
                    + (r.station == Crafting.Station.WORKBENCH && !bench ? " - NOT NEAR A WORKBENCH" : ""));
            setIfChanged("craft.detailEra",
                Crafting.eraUnlocked(r) ? "ERA OK: " + Crafting.eraLabel(r) : "NEEDS ERA: " + Crafting.eraLabel(r));
            setIfChanged("craft.detailState", locked == null ? "READY - ALL REQUIREMENTS MET" : locked);
            setIfChanged("craft.canCraft", locked == null);
            List<Map<String, Object>> ingRows = new ArrayList<>();
            for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
                int have = inv.countOf(e.getKey());
                int need = e.getValue();
                Map<String, Object> im = new LinkedHashMap<>();
                im.put("icon", e.getKey());
                im.put("name", nameOf(e.getKey()));
                im.put("qty", Math.min(have, need) + "/" + need + (have < need ? "  SHORT " + (need - have) : ""));
                im.put("short", have < need);
                ingRows.add(im);
            }
            KitDocument.MODEL.set("craft.ingredients", ingRows);
        } else {
            setIfChanged("craft.detailIcon", 0);
            setIfChanged("craft.detailName", "NO RECIPE SELECTED");
            setIfChanged("craft.detailDesc", "");
            setIfChanged("craft.detailStation", "");
            setIfChanged("craft.detailEra", "");
            setIfChanged("craft.detailState", "");
            setIfChanged("craft.canCraft", false);
            KitDocument.MODEL.set("craft.ingredients", new ArrayList<>());
        }
    }

    // ===================================================== ARMOR / LOADOUT
    private static void bindArmor(KitApp.Services s) {
        bf.item.Equipment eq = s.equipment();
        String[] slotNames = {"HEAD", "CHEST", "LEGS", "FEET"};
        List<Map<String, Object>> slots = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            int id = eq.slot(i);
            m.put("icon", id);
            m.put("label", slotNames[i]);
            m.put("name", id > 0 ? nameOf(id) : "-");
            m.put("empty", id <= 0);
            slots.add(m);
        }
        KitDocument.MODEL.set("armor.slots", slots);
        setIfChanged("armor.dr", String.format(Locale.ROOT, "%.0f%%", eq.drTotal() * 100));
        setIfChanged("armor.defense", String.valueOf(eq.flatDefense()));
        setIfChanged("armor.poise", String.format(Locale.ROOT, "%.0f%%", eq.poiseResist() * 100));
        setIfChanged("armor.set", eq.dominantSet() == null ? "NONE" : eq.dominantSet());
        setIfChanged("armor.setPieces", String.valueOf(
            eq.dominantSet() == null ? 0 : eq.piecesOfSet(eq.dominantSet())));
        setIfChanged("armor.held", heldLabel());

        // 3-socket weapon loadout: DISPLAY ONLY (the modular-vs-Mk canon
        // ruling is open - Track F decision 3; no mutation from this screen)
        bf.item.WeaponLoadout wl = s.loadout();
        String[] socketNames = {"HEAD", "CAPACITOR", "RELIC"};
        List<Map<String, Object>> sockets = new ArrayList<>(3);
        for (int i = 0; i < 3; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            int id = wl.socket(i);
            m.put("label", socketNames[i]);
            m.put("name", id > 0 ? nameOf(id) : "-");
            m.put("empty", id <= 0);
            sockets.add(m);
        }
        KitDocument.MODEL.set("armor.sockets", sockets);
    }

    // ===================================================== CHARACTER
    private static void bindCharacter(KitApp.Services s) {
        bf.entity.Player p = s.player();
        bf.item.Equipment eq = s.equipment();
        setIfChanged("char.hp", p.health + " / 20");
        setIfChanged("char.stamina", String.format(Locale.ROOT, "%.0f", p.stamina));
        setIfChanged("char.poise", String.format(Locale.ROOT, "%.0f", p.poise));
        setIfChanged("char.dr", String.format(Locale.ROOT, "%.0f%%", eq.drTotal() * 100));
        setIfChanged("char.defense", String.valueOf(eq.flatDefense()));
        setIfChanged("char.set", eq.dominantSet() == null ? "NONE" : eq.dominantSet());
        setIfChanged("char.mode", p.isCreative() ? "CREATIVE" : "SURVIVAL");
        setIfChanged("char.describe", eq.describe() == null ? "-" : eq.describe());
        setIfChanged("char.heldName", p.heldItemId > 0 ? nameOf(p.heldItemId) : "-");
        List<Map<String, Object>> hotbar = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) hotbar.add(slotMap(s.inventory().get(i), i));
        KitDocument.MODEL.set("char.hotbar", hotbar);
    }

    // ===================================================== CONTROLS
    private static void bindControls(KitApp.Services s) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, Integer> e : bf.game.Keybinds.all().entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("action", e.getKey());
            m.put("key", bf.game.Keybinds.keyName(e.getValue()));
            m.put("rebinding", kbRebinding != null && kbRebinding.equals(e.getKey()));
            rows.add(m);
        }
        KitDocument.MODEL.set("kb.rows", rows);
        setIfChanged("kb.rebindHint", kbRebinding == null
            ? "CLICK REBIND, THEN PRESS THE NEW KEY"
            : "PRESS THE NEW KEY FOR: " + kbRebinding + "  (ESC CANCELS)");
        StringBuilder sb = new StringBuilder();
        for (bf.game.Keybinds.InputAction c : bf.game.Keybinds.conflicts()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(c.name());
        }
        setIfChanged("kb.conflicts", sb.length() == 0 ? "NO CONFLICTS" : sb.toString());
        setIfChanged("kb.gamepad", bf.ui.kit.GamepadNav.present()
            ? "CONTROLLER: " + bf.ui.kit.GamepadNav.name() : "CONTROLLER: NONE DETECTED");
    }

    /** key capture while rebinding (called from KitApp.key). */
    public static boolean kbCaptureKey(int glfwKey) {
        if (kbRebinding == null) return false;
        if (glfwKey == 256) {
            kbRebinding = null;
            return true;
        }
        if (glfwKey == 342 || glfwKey == 346) return true;
        String action = kbRebinding;
        kbRebinding = null;
        if (bf.game.Keybinds.remap(action, bf.game.Keybinds.keyName(glfwKey))) {
            bf.game.Keybinds.save();
            if (svcRef != null) {
                svcRef.toast("REBOUND " + action + " -> " + bf.game.Keybinds.keyName(glfwKey));
            }
        }
        return true;
    }

    public static boolean kbIsRebinding() {
        return kbRebinding != null;
    }

    // ===================================================== CODEX
    private static void bindCodex(KitApp.Services s) {
        List<bf.ui.GuideData.Topic> topics = bf.ui.GuideData.topics();
        if (codexTopic >= topics.size()) codexTopic = 0;
        List<Map<String, Object>> tabs = new ArrayList<>();
        for (bf.ui.GuideData.Topic t : topics) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", t.title);
            tabs.add(m);
        }
        KitDocument.MODEL.set("codex.topics", tabs);

        List<Map<String, Object>> entries = new ArrayList<>();
        if (!topics.isEmpty()) {
            bf.ui.GuideData.Topic t = topics.get(codexTopic);
            setIfChanged("codex.title", t.title);
            for (bf.ui.GuideData.Entry e : t.entries) {
                Map<String, Object> m = new LinkedHashMap<>();
                switch (e.type) {
                    case bf.ui.GuideData.Entry.HEADER -> {
                        m.put("isHeader", true);
                        m.put("text", e.text);
                    }
                    case bf.ui.GuideData.Entry.PARA -> {
                        m.put("isPara", true);
                        m.put("text", e.text);
                    }
                    case bf.ui.GuideData.Entry.KEYS -> {
                        m.put("isKeys", true);
                        m.put("text", e.text);
                    }
                    case bf.ui.GuideData.Entry.CARD -> {
                        m.put("isCard", true);
                        m.put("title", e.title);
                        m.put("desc", e.desc);
                        if (e.stats != null && e.stats.length > 0) {
                            m.put("text", String.join(" | ", e.stats));
                        }
                    }
                    case bf.ui.GuideData.Entry.MOB -> {
                        m.put("isMob", true);
                        m.put("title", e.title);
                        m.put("desc", e.desc);
                        m.put("text", "HP " + e.hp + " | DMG " + e.dmg + " | POISE " + e.poise
                            + (e.tag != null && !e.tag.isEmpty() ? " | " + e.tag : ""));
                    }
                    case bf.ui.GuideData.Entry.GAP -> m.put("isGap", true);
                    default -> {
                        m.put("isPara", true);
                        m.put("text", e.text == null ? "" : e.text);
                    }
                }
                entries.add(m);
            }
        }
        KitDocument.MODEL.set("codex.entries", entries);
    }

    // ===================================================== SETTINGS ROWS
    /** builds the rows of one settings screen from the REGISTRY schema
     *  (an unregistered setting cannot appear; every row is real). */
    private static void syncSettingsRows() {
        String q = settingsSearch.toLowerCase(Locale.ROOT).trim();
        for (String screen : new String[]{"graphics", "display", "audio"}) {
            KitDocument d = KitApp.document(screen);
            if (d == null) continue;
            KitElement rows = KitApp.findByRawId(d.root, screen + ".rows");
            if (rows == null) continue;
            rows.children.clear();
            String prefix = screen + ".";
            int total = 0;
            for (bf.gfx.SettingsRegistry.Setting st : bf.gfx.SettingsRegistry.all()) {
                if (!st.id.startsWith(prefix)) continue;
                total++;
                // R14B P1: searchable settings - match on label, help text or
                // registry id; an empty query shows the full category.
                if (!q.isEmpty()) {
                    String hay = (st.label + " " + (st.help == null ? "" : st.help)
                        + " " + st.id).toLowerCase(Locale.ROOT);
                    if (!hay.contains(q)) continue;
                }
                rows.children.add(buildSettingRow(st));
            }
            KitElement note = KitApp.findByRawId(d.root, screen + ".note");
            if (note != null) {
                note.text = q.isEmpty()
                    ? rows.children.size() + " REGISTERED SETTINGS (SCHEMA "
                        + bf.gfx.SettingsRegistry.SCHEMA_VERSION + ")"
                    : rows.children.size() + "/" + total + " SETTINGS MATCH \"" + settingsSearch.toUpperCase(Locale.ROOT) + "\"";
            }
        }
    }

    /** one registry setting -> label + control + help row (styled by JSON classes). */
    private static KitElement buildSettingRow(bf.gfx.SettingsRegistry.Setting st) {
        KitElement row = new KitElement("row", "row-" + st.id, List.of("row-panel"),
            KitStyle.resolve("row", List.of("row-panel"), null));
        row.style.gap = 14;
        KitElement label = new KitElement("text", "", List.of(),
            KitStyle.resolve("text", List.of("body"), null));
        label.text = st.label + (st.restartRequired ? " *" : "");
        label.style.w = 190;
        label.style.basis = -1;
        row.children.add(label);

        Object val = st.pending;
        switch (st.type) {
            case BOOL -> {
                KitElement t = new KitElement("toggle", "set." + st.id, List.of(),
                    KitStyle.resolve("toggle", List.of(), null));
                t.on = Boolean.TRUE.equals(val);
                t.action = "set." + st.id;
                row.children.add(t);
            }
            case NUMBER -> {
                KitElement sl = new KitElement("slider", "set." + st.id, List.of(),
                    KitStyle.resolve("slider", List.of(), null));
                sl.min = ((Number) st.min).floatValue();
                sl.max = ((Number) st.max).floatValue();
                sl.value = ((Number) val).floatValue();
                sl.action = "set." + st.id;
                sl.style.w = 220;
                row.children.add(sl);
                KitElement num = new KitElement("text", "setval." + st.id, List.of(),
                    KitStyle.resolve("text", List.of("mono"), null));
                num.text = fmtNum(((Number) val).doubleValue());
                num.style.w = 46;
                row.children.add(num);
            }
            case OPTION -> {
                KitElement opt = new KitElement("option", "set." + st.id, List.of(),
                    KitStyle.resolve("option", List.of(), null));
                opt.options = new ArrayList<>(st.options);
                opt.selected = Math.max(0, st.options.indexOf(String.valueOf(val)));
                opt.action = "set." + st.id;
                opt.style.w = Math.max(240, st.options.size() * 88);
                row.children.add(opt);
            }
            default -> {
            }
        }
        KitElement help = new KitElement("text", "", List.of(),
            KitStyle.resolve("text", List.of("small"), null));
        help.text = st.help == null ? "" : st.help;
        help.style.grow = 1;
        row.children.add(help);
        return row;
    }

    private static String fmtNum(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e6) return String.valueOf((long) d);
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private static void bindSettings(KitApp.Services s) {
        String screen = KitApp.current();
        KitDocument d = KitApp.document(screen);
        if (d == null) return;
        // R14B P1: the settings search box drives row filtering
        Object sv = KitDocument.MODEL.get("set.search");
        String q = sv == null ? "" : String.valueOf(sv);
        if (!q.equals(settingsSearch)) {
            settingsSearch = q;
            syncSettingsRows();
        }
        KitElement rows = KitApp.findByRawId(d.root, screen + ".rows");
        if (rows != null) {
            for (KitElement row : rows.children) {
                String sid = row.id != null && row.id.startsWith("row-") ? row.id.substring(4) : null;
                if (sid == null) continue;
                bf.gfx.SettingsRegistry.Setting st = bf.gfx.SettingsRegistry.byId(sid);
                if (st == null) continue;
                for (KitElement c : row.children) {
                    if (c.id == null || !c.id.startsWith("set.")) continue;
                    if ("toggle".equals(c.type)) c.on = Boolean.TRUE.equals(st.pending);
                    if ("slider".equals(c.type)) c.value = ((Number) st.pending).floatValue();
                    if ("option".equals(c.type)) {
                        c.selected = Math.max(0, st.options.indexOf(String.valueOf(st.pending)));
                    }
                }
                KitElement val = KitApp.findByRawId(row, "setval." + sid);
                if (val != null && st.type == bf.gfx.SettingsRegistry.Type.NUMBER) {
                    val.text = fmtNum(((Number) st.pending).doubleValue());
                }
            }
        }
        setIfChanged("set.dirty", bf.gfx.SettingsRegistry.hasPendingChanges()
            ? "PENDING CHANGES - APPLY TO KEEP" : "IN SYNC WITH SAVED SETTINGS");
        if ("display".equals(screen)) {
            bf.ui.kit.DisplayService ds = bf.ui.kit.DisplayService.get();
            setIfChanged("disp.current", ds.mode() + " " + ds.windowWidth() + "x" + ds.windowHeight());
            setIfChanged("disp.phase", ds.phase().name());
            // R14B P0: the GPU report - the ACTIVE renderer (from the real GL
            // context) is shown SEPARATELY from the saved preference and the
            // detected adapter list; a restart is only offered when the saved
            // mode is not the one this process booted with.
            bf.gfx.Renderer rt = bf.gfx.SettingsRegistry.currentRenderer();
            String active = rt != null
                ? rt.gpuName.toUpperCase() + " (VENDOR " + rt.glVendor.toUpperCase() + ")"
                : "GL CONTEXT NOT UP YET";
            setIfChanged("disp.gpuActive", "ACTIVE NOW: " + active);
            List<String> adapters = bf.gfx.GpuPrefs.enumerateAdapters();
            setIfChanged("disp.gpuDetected", "DETECTED ADAPTERS: "
                + (adapters.isEmpty() ? "ENUMERATION UNAVAILABLE ON THIS PLATFORM" : String.join(" | ", adapters)));
            setIfChanged("disp.gpuSaved", bf.gfx.GpuPrefs.savedModeLabel());
            setIfChanged("disp.gpuRestartPending", !bf.gfx.GpuPrefs.savedModeActive());
            setIfChanged("disp.monitors", ds.monitorCount() + " DISPLAY(S)");
        }
        if ("audio".equals(screen)) {
            bf.audio.AudioBus bus = s.state() == null ? null : s.state().audio;
            if (bus != null) {
                setIfChanged("audio.masterLive", String.format(Locale.ROOT, "%.0f%%", bus.masterGain * 100));
                setIfChanged("audio.sfxLive", String.format(Locale.ROOT, "%.0f%%", bus.sfxGain * 100));
                setIfChanged("audio.ambientLive", String.format(Locale.ROOT, "%.0f%%", bus.ambientGain * 100));
                setIfChanged("audio.uiLive", String.format(Locale.ROOT, "%.0f%%", bus.uiGain * 100));
                setIfChanged("audio.lastDispatch", bus.lastDispatchCategory == null ? "-"
                    : bus.lastDispatchCategory + " GAIN "
                        + String.format(Locale.ROOT, "%.2f", bus.lastDispatchGain));
            }
        }
    }

    // ===================================================== CONFIRM
    private static void bindConfirm() {
        bf.ui.kit.DisplayService ds = bf.ui.kit.DisplayService.get();
        if (KitApp.displayConfirmVisible()) {
            setIfChanged("confirm.title", "KEEP THIS DISPLAY MODE?");
            setIfChanged("confirm.body", ds.candidateLabel() + "  -  REVERTING IN "
                + String.format(Locale.ROOT, "%.0f", ds.secondsLeft()) + "S");
            setIfChanged("confirm.isDisplay", true);
        } else {
            setIfChanged("confirm.isDisplay", false);
        }
    }

    // ===================================================== ACTION ROUTER
    public static void onAction(String action, KitElement el, int itemIndex, int button, int mods) {
        KitApp.Services s = svcRef;
        if (s == null || action == null) return;
        if (action.startsWith("set.")) {
            onSettingAction(action.substring(4), el);
            return;
        }
        switch (action) {
            // ---- navigation
            case "nav.close" -> KitApp.pop();
            case "nav.pause" -> KitApp.show("pause");
            case "nav.continue" -> KitApp.close();
            case "nav.inventory" -> KitApp.show("inventory");
            case "nav.crafting" -> KitApp.show("crafting");
            case "nav.armor" -> KitApp.show("armor");
            case "nav.character" -> KitApp.show("character");
            case "nav.controls" -> KitApp.show("controls");
            case "nav.codex" -> KitApp.show("codex");
            case "nav.graphics" -> KitApp.show("graphics");
            case "nav.display" -> KitApp.show("display");
            case "nav.audio" -> KitApp.show("audio");

            // ---- pause
            case "pause.new" -> {
                KitApp.close();
                s.regenerate(System.currentTimeMillis());
            }
            case "pause.save" -> {
                int n = s.saveNow();
                s.toast(n > 0 ? "WORLD SAVED (" + n + " CHUNKS)" : "SAVE UNAVAILABLE");
                KitApp.notify("SAVE", n > 0 ? n + " CHUNKS STORED" : "UNAVAILABLE");
            }
            case "pause.savequit" -> {
                int n = s.saveNow();
                KitApp.notify("SAVE", n > 0 ? "SAVED" : "UNAVAILABLE");
                s.quit();
            }
            case "pause.quit" -> s.quit();

            // ---- inventory (hotbar itemIndex 0-8 => slots 0-8;
            //      pack itemIndex 0-26 => slots 9-35; distinct actions)
            case "inv.hotbarSlot" -> {
                invSelected = itemIndex;
                clickInvSlot(itemIndex, button, mods);
            }
            case "inv.packSlot" -> {
                invSelected = itemIndex + 9;
                clickInvSlot(itemIndex + 9, button, mods);
            }
            case "inv.slotCatalog" -> {
                if (s.creativeMode() && itemIndex >= 0) {
                    List<?> cat = (List<?>) KitDocument.MODEL.get("inv.catalog");
                    if (cat != null && itemIndex < cat.size()) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> m = (Map<String, Object>) cat.get(itemIndex);
                        Number id = (Number) m.get("icon");
                        if (id != null) {
                            ItemStack give = new ItemStack(id.intValue(),
                                Math.max(1, bf.game.ItemRegistry.maxStack(id.intValue())));
                            if (KitApp.heldStack() == null || KitApp.heldStack().isEmpty()) {
                                KitApp.setHeld(give, -1);
                            } else {
                                int rem = s.inventory().add(give.itemId, give.count);
                                if (rem > 0) s.toast("INVENTORY FULL");
                            }
                        }
                    }
                }
            }
            case "inv.equipHeld" -> {
                ItemStack held = KitApp.heldStack();
                if (held != null && !held.isEmpty() && s.equipPiece(held.itemId)) {
                    KitApp.setHeld(null, -1); // the piece is on the doll now
                    s.toast("ARMOR EQUIPPED");
                } else {
                    s.toast("CANNOT EQUIP (NOT A VALID PIECE, BROKEN, OR ALREADY WORN)");
                }
            }
            case "inv.dropHeld" -> {
                ItemStack held = KitApp.heldStack();
                if (held != null && !held.isEmpty()) {
                    s.dropStack(held);
                    KitApp.setHeld(null, -1);
                }
            }
            case "inv.search" -> {
                // committed by the textinput release path
            }

            // ---- crafting
            case "craft.select" -> {
                // R14B (P0.5): clicking a recipe row SELECTS it (the details
                // panel + CRAFT button are the confirmation step); the row
                // click no longer crafts directly.
                if (itemIndex >= 0 && itemIndex < shownRecipes.size()) {
                    craftSelected = itemIndex;
                }
            }
            case "craft.make" -> {
                int craftIdx = itemIndex >= 0 && itemIndex < shownRecipes.size() ? itemIndex : craftSelected;
                if (craftIdx >= 0 && craftIdx < shownRecipes.size()) {
                    Crafting.Recipe r = shownRecipes.get(craftIdx);
                    String locked = Crafting.lockedReason(s.inventory(), r, s.benchNear());
                    if (locked != null) {
                        s.toast(locked + "  (" + nameOf(r.outId) + ")");
                        KitApp.notify("CRAFT", locked);
                    } else if (Crafting.craft(s.inventory(), r)) {
                        s.toast("CRAFTED " + nameOf(r.outId) + (r.outCount > 1 ? " x" + r.outCount : ""));
                        KitApp.notify("CRAFTED", nameOf(r.outId));
                    } else {
                        s.toast("INVENTORY FULL - CLEAR SPACE TO CRAFT");
                        KitApp.notify("CRAFT", "INVENTORY FULL");
                    }
                }
            }
            case "craft.tag.all" -> craftTag = "all";
            case "craft.tag.basics" -> craftTag = "basics";
            case "craft.tag.tools" -> craftTag = "tools";
            case "craft.tag.light" -> craftTag = "light";
            case "craft.tag.grid" -> craftTag = "grid";
            case "craft.tag.machines" -> craftTag = "machines";
            case "craft.tag.special" -> craftTag = "special";

            // ---- armor
            case "armor.unequip" -> {
                int removed = s.unequipPiece(itemIndex);
                if (removed > 0) {
                    s.toast("UNEQUIPPED TO PACK");
                } else {
                    s.toast("PACK FULL OR EMPTY SLOT");
                }
            }
            case "armor.equipHeld" -> {
                ItemStack held = KitApp.heldStack();
                if (held != null && !held.isEmpty() && s.equipPiece(held.itemId)) {
                    KitApp.setHeld(null, -1);
                    s.toast("ARMOR EQUIPPED");
                } else {
                    s.toast("NOT AN EQUIPPABLE PIECE");
                }
            }

            // ---- controls
            case "kb.rebind" -> {
                List<?> rows = (List<?>) KitDocument.MODEL.get("kb.rows");
                if (rows != null && itemIndex >= 0 && itemIndex < rows.size()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) rows.get(itemIndex);
                    kbRebinding = String.valueOf(m.get("action"));
                }
            }
            case "kb.reset" -> {
                bf.game.Keybinds.resetDefaults();
                bf.game.Keybinds.save();
                s.toast("KEYBINDS RESET TO DEFAULTS");
            }

            // ---- codex
            case "codex.topic" -> codexTopic = Math.max(0, itemIndex);

            // ---- settings apply/revert/reset
            case "set.apply" -> {
                List<String> failures = bf.gfx.SettingsRegistry.apply();
                if (failures.isEmpty()) {
                    s.toast("SETTINGS APPLIED");
                    KitApp.notify("SETTINGS", "APPLIED");
                } else {
                    s.toast("APPLY FAILED: " + failures.get(0) + " (ROLLED BACK)");
                    KitApp.notify("SETTINGS", "FAILED: " + failures.get(0));
                }
            }
            case "set.applyDisplay" -> KitApp.beginDisplayConfirm();
            case "gpu.restartNow" -> {
                // R14B P0: relaunch with the GPU-mode environment injected -
                // gpuRestart() saves the world first, so nothing is lost.
                if (!s.gpuRestart()) {
                    s.toast("RESTART FAILED - CLOSE AND RELAUNCH MANUALLY");
                    KitApp.notify("GPU", "RESTART FAILED");
                }
            }
            case "set.revert" -> {
                bf.gfx.SettingsRegistry.revert();
                s.toast("STAGED CHANGES DISCARDED");
            }
            case "set.reset" -> {
                bf.gfx.SettingsRegistry.resetCategory(KitApp.current() + ".");
                s.toast("CATEGORY RESET TO DEFAULTS - APPLY TO KEEP");
            }

            // ---- audio B3
            case "audio.test" -> {
                bf.entity.Player p = s.player();
                if (p != null && s.state() != null) {
                    bf.audio.AudioBus bus = s.state().audio;
                    bus.play(p.world(), "ui_click", p.x, p.y, p.z, 1.0F);
                    bus.play(p.world(), "block_place", p.x, p.y, p.z, 1.0F);
                    bus.setWeatherAmbient(0.8F, 0.0F);
                    KitApp.notify("AUDIO TEST", "UI + SFX + AMBIENT DISPATCHED");
                    s.toast("AUDIO TEST: 3 KNOWN EVENTS DISPATCHED");
                }
            }
            case "audio.mute" -> {
                bf.audio.AudioBus bus = s.state() == null ? null : s.state().audio;
                if (bus != null) {
                    bus.masterGain = bus.masterGain <= 0.001F ? 1.0F : 0.0F;
                    s.toast(bus.masterGain <= 0.001F ? "MUTED (SLIDER SHOWS 0)"
                        : "UNMUTED (MASTER RESTORED)");
                    bf.gfx.SettingsRegistry.stage("audio.masterGain",
                        Math.round(bus.masterGain * 100));
                    bf.gfx.SettingsRegistry.apply();
                }
            }

            // ---- display confirm modal
            case "confirm.keep" -> KitApp.finishDisplayConfirm(true);
            case "confirm.revert" -> KitApp.finishDisplayConfirm(false);

            default -> {
            }
        }
    }

    /** staged slider/option/toggle rows: stage + live-safe apply (B4).
     *  Display mode/resolution/monitor rows NEVER live-apply (confirm flow). */
    private static void onSettingAction(String settingId, KitElement el) {
        bf.gfx.SettingsRegistry.Setting st = bf.gfx.SettingsRegistry.byId(settingId);
        if (st == null) return;
        Object v = switch (st.type) {
            case BOOL -> Boolean.TRUE.equals(st.pending) ? Boolean.FALSE : Boolean.TRUE;
            case NUMBER -> (double) Math.round(el.value);
            case OPTION -> el.options.get(Math.max(0, el.selected));
            default -> null;
        };
        if (v == null) return;
        if (bf.gfx.SettingsRegistry.stage(settingId, v)) {
            boolean displayModeChange = settingId.startsWith("display.mode")
                || settingId.startsWith("display.resolution")
                || settingId.startsWith("display.refresh")
                || settingId.startsWith("display.monitor");
            if (!displayModeChange) {
                bf.gfx.SettingsRegistry.apply(); // live-safe: rolls back on failure
            }
        } else if (svcRef != null) {
            svcRef.toast("INVALID VALUE: " + st.lastError);
        }
    }

    // ---- search state (textinput release path writes here) --------------------
    public static void setInvSearch(String q) {
        invSearch = q == null ? "" : q;
    }

    public static void setCraftSearch(String q) {
        craftSearch = q == null ? "" : q;
    }
}
