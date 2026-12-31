package bf.ui.prod;

import bf.game.Crafting;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.ui.kit.KitApp;
import bf.ui.Ui;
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
    /** S3: the active CATEGORY CHIP: all|resources|tools|circuitry|schematics
    *  (the mission chips mapped onto the REAL item data - see invCategoryOf). */
    private static String invCat = "all";
    /** STRATA-1.0.1 W2 ARMOR PICKER: the slot being fitted (-1 = closed) and
    *  the selected candidate itemId. Clicking a doll slot opens the picker;
    *  picking a piece shows the COMPARE readout; EQUIP runs the authoritative
    *  equipArmorFromPack swap. */
    private static int armorPickerSlot = -1;
    private static int armorPickerSel = 0;
    private static String craftTag = "all";
    // ---- UI INTEGRATION HANDOFF section 5: the generic confirm dialog -------
    // Destructive navigation (NEW WORLD) must never run without an explicit
    // confirm, and the confirm itself is data-safe: the YES branch saves the
    // live world FIRST (zero data loss) and only then regenerates. The old
    // seed's rows stay in the database (seeds coexist), so nothing is
    // silently overwritten.
    private static final int CONFIRM_NONE = 0;
    private static final int CONFIRM_NEW_WORLD = 1;
    private static int pendingConfirm = CONFIRM_NONE;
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
        // R39 (first-char loss): a dangling keybind-rebind capture consumed
        // exactly ONE keystroke then cleared - armed by kb.rebind, never
        // cancelled by clicking away / switching screens / typing text, the
        // first typed character was silently re-bound away. Cancel it on
        // every screen open.
        kbRebinding = null;
        // STRATA-1.0.1 W2: the armor picker is modal to its own screen
        if (!("armor".equals(screen) || "confirm".equals(screen))) {
            armorPickerSlot = -1;
            armorPickerSel = 0;
        }
        switch (screen) {
            case "inventory" -> invSelected = -1;
            case "crafting" -> {
            }
            case "graphics", "display", "audio", "sim", "camera" -> syncSettingsRows();
            default -> {
            }
        }
    }

    public static void bindFrame() {
        KitApp.Services s = svcRef;
        if (s == null) return;
        bindFrame(Ui.current() == null ? "" : Ui.current());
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
            case "character_select" -> bindCharacterSelect(s);
            case "controls" -> bindControls(s);
            case "codex" -> bindCodex(s);
            case "graphics", "display", "audio", "sim", "camera" -> bindSettings(s);
            case "confirm" -> bindConfirm();
            case "pause" -> bindPause(s);
            // R29 FIX: main_menu.rml binds the SAME pause_saveStatus /
            // pause_version / pause_mode slots as pause.rml, but this switch
            // had no "main_menu" case - the menu's expedition-status card
            // rendered blank/stale on every boot.
            case "main_menu" -> bindPause(s);
            default -> {
            }
        }
    }

    // ===================================================== PAUSE
    // ---- R36: the command console binding (prod console.rml) -------------
    private static bf.ui.Console conDoc;
    private static long conLastBlinkFlip;
    private static boolean conCaretOn = true;

    /** Main attaches the live Console instance once at boot. */
    public static void attachConsole(bf.ui.Console c) {
        conDoc = c;
    }

    /** R39 (console truth log): the live suggestion count (-1 = no console). */
    public static int consoleSuggestionCount() {
        return conDoc == null ? -1 : conDoc.suggestionWindow().size();
    }

    /** R39 (console truth log): the live command line. */
    public static String consoleCommandText() {
        return conDoc == null ? "" : conDoc.inputText();
    }

    /** Per-frame console binding: the KitText editor mirror (head/tail split
     * at the caret), the 8-row next-word prediction panel (R36 single-source
     * Brigadier tree), and the log tail. Change-gated pushes only. */
    public static void bindConsole() {
        if (conDoc == null || !conDoc.open) return;
        String text = conDoc.inputText();
        int caret = Math.clamp(conDoc.caretIndex(), 0, text.length());
        // R40: console.rml renders a static "/" prompt, and the Console seed
        // line is "/" - strip the leading slash from the mirrored text so the
        // input renders "/gamemode " and never "//gamemode ".
        boolean slash = text.startsWith("/");
        int off = slash ? 1 : 0;
        String shown = slash ? text.substring(1) : text;
        int visCaret = Math.clamp(caret - off, 0, shown.length());
        setIfChanged("con.head", shown.substring(0, visCaret));
        setIfChanged("con.tail", visCaret >= shown.length() ? "" : shown.substring(visCaret));
        setIfChanged("con.hint", text.isEmpty() ? "COMMAND LINE"
            : (conDoc.inputValid() ? "READY - ENTER RUNS" : "UNKNOWN TOKEN"));
        // R39: console.rml's data-class-con-input--bad="con_valid == 0" was
        // NEVER fed - the input line carried the --bad (invalid) styling
        // permanently from boot.
        setIfChanged("con.valid", conDoc.inputValid() ? 1 : 0);
        int total = conDoc.suggestionWindow().size();
        setIfChanged("con.status", total + " NEXT-WORD PREDICTION" + (total == 1 ? "" : "S"));
        setIfChanged("con.history", conDoc.historyDepth() + " HISTORY");
        long now = System.currentTimeMillis();
        if (now - conLastBlinkFlip >= 530L) {
            conLastBlinkFlip = now;
            conCaretOn = !conCaretOn;
            KitDocument.MODEL.set("con.caretOn", conCaretOn ? 1 : 0);
        }
        List<String> view = conDoc.suggestionView(8);
        int selInView = conDoc.suggestionViewSel(8);
        List<Map<String, Object>> rows = new ArrayList<>(view.size());
        for (int i = 0; i < view.size(); i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", view.get(i));
            m.put("short", conHintFor(view.get(i)));
            m.put("sel", i == selInView ? 1 : 0);
            rows.add(m);
        }
        KitDocument.MODEL.set("con.suggest", rows);
        List<String> msgs = conDoc.messages;
        List<Map<String, Object>> log = new ArrayList<>(Math.min(9, msgs.size()));
        int from = Math.max(0, msgs.size() - 9);
        for (int i = from; i < msgs.size(); i++) {
            String line = msgs.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", line);
            m.put("short", conLineKind(line));
            log.add(m);
        }
        KitDocument.MODEL.set("con.log", log);
    }

    /** one-line arg grammar for the predicted token (the panel's right column). */
    private static String conHintFor(String token) {
        return switch (token) {
            case "gamemode" -> "survival | creative | s | c | 0 | 1";
            case "fly" -> "on | off (creative mode)";
            case "tp" -> "<x y z> | stratum | region | landmark";
            case "give" -> "egg mob|boss|structure <id>";
            case "spawn" -> "mob|boss <id> [count] [pos]";
            case "place" -> "structure|block <id> [rot] [pos]";
            case "time" -> "day|noon|night|freeze|speed <n>|set N";
            case "weather" -> "clear|rain|storm [minutes]|cycle|next";
            case "gi" -> "off | low | high";
            case "scale" -> "50 | 67 | 77 | 100";
            case "rd" -> "<2..32> chunks";
            case "fov" -> "<55..110>";
            case "gpu" -> "info | default | power | performance";
            case "glass" -> "on | off (modal backdrop blur)";
            case "preset" -> "low | medium | high | ultra";
            case "boss" -> "locate | tp <boss_id>";
            default -> {
                String h = TOGGLE_HINTS.get(token);
                yield h != null ? h : "";
            }
        };
    }

    private static final Map<String, String> TOGGLE_HINTS = Map.ofEntries(
        Map.entry("rt", "on | off (voxel GI shadow lane)"),
        Map.entry("csm", "on | off (cascade shadows)"),
        Map.entry("taa", "on | off (temporal AA)"),
        Map.entry("gtao", "on | off (ambient occlusion)"),
        Map.entry("ssr", "on | off (screen-space reflections)"),
        Map.entry("bloom", "on | off"),
        Map.entry("vsync", "on | off (frame pacing)"),
        Map.entry("pom", "on | off (parallax materials)"),
        Map.entry("denoise", "on | off (GI denoise)"),
        Map.entry("sharp", "on | off (RCAS sharpen)"),
        Map.entry("darkout", "on | off (accessibility dim)"),
        Map.entry("fog", "on | off"),
        Map.entry("adapt", "on | off (eye adaptation)"),
        Map.entry("undo", "revert the last stamp"),
        Map.entry("heal", "restore full health"),
        Map.entry("kill", "respawn at the last beacon"),
        Map.entry("mobs", "census of living mobs"),
        Map.entry("biome", "biome at the player"),
        Map.entry("seed", "world seed"),
        Map.entry("save", "write the world database"),
        Map.entry("load", "reload from the save"),
        Map.entry("help", "the command index"),
        Map.entry("regions", "strata ring index"),
        Map.entry("creative", "creative catalog index"),
        Map.entry("tools", "tool registry index"),
        Map.entry("errors", "system + asset error ledger"),
        Map.entry("power", "grid telemetry"),
        Map.entry("machine", "target machine status"));

    private static String conLineKind(String line) {
        if (line.startsWith("[errors]") || line.startsWith("unknown command") || line.contains("FAILED")) return "err";
        if (line.startsWith("> ")) return "reply";
        return "";
    }

    private static void bindPause(KitApp.Services s) {
        setIfChanged("pause.mode", s.player() != null && s.player().isCreative() ? "CREATIVE" : "SURVIVAL");
        setIfChanged("pause.gamepad", bf.ui.kit.GamepadNav.present()
            ? "PAD: " + bf.ui.kit.GamepadNav.name() : "PAD: -");
        setIfChanged("pause.version", "STRATA R35");
        // R35: the active operative rig name (main menu + pause readout)
        setIfChanged("char.activeName", bf.gfx.CharacterRigs.selectedEntry().name());
        // R14B (P0.6): the pause row shows real persistence state
        setIfChanged("pause.saveStatus", s.saveStatus());
    }

    // ===================================================== INVENTORY
    private static String invSignature(PlayerInventory inv) {
        StringBuilder sb = new StringBuilder(64);
        for (int i = 0; i < PlayerInventory.SIZE; i++) {
            ItemStack st = inv.get(i);
            sb.append(st.isEmpty() ? 0 : st.itemId).append('x')
                .append(st.count).append(':').append(st.durability).append(';');
        }
        ItemStack h = Ui.heldStack();
        sb.append(h == null || h.isEmpty() ? '-' : h.itemId + "x" + h.count);
        return sb.toString();
    }

    // ---- S3: CATEGORY CHIPS -> the real item data ---------------------------
    /** the canonical chip ids the mission maps onto real categories. */
    private static final String[] INV_CATS = {"all", "resources", "tools", "circuitry", "schematics"};

    /** chip id of an item id - "RESOURCES / TOOLS & GEAR / CIRCUITRY & PARTS /
     *  SCHEMATICS" mapped onto the authoritative registries: items.json
     *  categories + Tools + weapons.json + ArmorRegistry + egg items +
     *  blocks.json categories. */
    private static String invCategoryOf(int itemId) {
        if (itemId <= 0) return "resources";
        if (itemId >= 1000) {
            var piece = bf.game.ArmorRegistry.pieceFor(itemId);
            if (piece != null) return "tools"; // armor pieces are wearable gear
            var tool = bf.game.Tools.def(itemId);
            if (tool != null) return "tools";
            var def = bf.game.ItemRegistry.get().def(itemId);
            if (def != null) {
                String key = def.key == null ? "" : def.key;
                // structure eggs + blueprints/archive docs are schematics
                if (key.startsWith("egg_") || key.contains("blueprint")
                    || def.category == bf.game.ItemRegistry.Category.ARCHIVE) {
                    return "schematics";
                }
                if (def.weapon != null) return "tools";
                // machine components: cells, cores, capacitors, relays
                if (key.contains("cell") || key.contains("capacitor")
                    || def.category == bf.game.ItemRegistry.Category.CORE) {
                    return "circuitry";
                }
                // remaining materials + consumables are cargo/resources
                return "resources";
            }
            return "resources";
        }
        // block items: blocks.json categories
        String cat = bf.game.Blocks.category(itemId);
        switch (cat == null ? "" : cat) {
            case "machine", "light", "industrial", "built", "architectural", "decor":
                return "circuitry"; // parts + assemblies you place
            case "structure", "archive":
                return "schematics"; // structure eggs + archive templates
            default:
                return "resources"; // ore/flora/wood/stone/metal/glass/liquid/natural
        }
    }

    /** S3: does this stack pass the ACTIVE chip + text filter? */
    private static boolean invItemMatches(ItemStack st, String q) {
        if (st.isEmpty()) return false;
        if (!q.isEmpty() && !nameOf(st.itemId).toLowerCase(Locale.ROOT).contains(q)) return false;
        if (!invCat.equals("all") && !invCategoryOf(st.itemId).equals(invCat)) return false;
        return true;
    }

    /** S3: one-line descriptor for the tooltip body. */
    private static String itemDescriptor(ItemStack st) {
        if (st.isEmpty()) return "EMPTY CARGO SLOT";
        String cat = invCategoryOf(st.itemId);
        switch (cat) {
            case "tools" -> {
                if (bf.game.ArmorRegistry.pieceFor(st.itemId) != null) return "EQUIPABLE ARMOR PIECE";
                if (bf.game.Tools.def(st.itemId) != null) return "FIELD TOOL";
                return "GRID-FORGED WEAPON";
            }
            case "circuitry" -> {
                return "MACHINE COMPONENT / PART";
            }
            case "schematics" -> {
                return "SCHEMATIC / STRUCTURE TEMPLATE";
            }
            default -> {
                if (st.itemId < 1000) return "CONSTRUCTION BLOCK / RAW CARGO";
                return "RAW MATERIAL / CARGO";
            }
        }
    }

    private static String romanTier(int ordinal) {
        return switch (ordinal) {
            case 0 -> "I";
            case 1 -> "II";
            case 2 -> "III";
            case 3 -> "IV";
            default -> "V";
        };
    }

    /** S3: "TIER II - MAUL - MK 2" - the mk line for the analysis panel. */
    private static String itemTierLine(ItemStack st) {
        if (st.isEmpty()) return "-";
        var tool = bf.game.Tools.def(st.itemId);
        if (tool != null) {
            String base = "TIER " + romanTier(tool.tier.ordinal()) + " - " + tool.kind.name();
            return st.mk > 0 ? base + " - MK " + (st.mk + 1) : base;
        }
        var piece = bf.game.ArmorRegistry.pieceFor(st.itemId);
        if (piece != null) {
            return piece.set.toUpperCase(Locale.ROOT) + " - MK " + piece.mk;
        }
        var def = bf.game.ItemRegistry.get().def(st.itemId);
        if (def != null && def.weapon != null) {
            // the canon head families read by their lathe name
            String family = bf.item.WeaponLoadout.headFamily(st.itemId);
            String label = family != null
                ? switch (family) {
                    case "kinetic_rim_caster" -> "CUTTER";
                    case "seam_pinner" -> "PIKE";
                    case "hydraulic_anvil_clamp" -> "MAUL";
                    default -> family.toUpperCase(Locale.ROOT);
                }
                : "WEAPON";
            return "TIER " + romanTier(Math.min(4, st.mk)) + " - " + label + " - MK " + (st.mk + 1);
        }
        if (st.itemId < 1000) return "BLOCK - " + bf.game.Blocks.category(st.itemId).toUpperCase(Locale.ROOT);
        var d2 = bf.game.ItemRegistry.get().def(st.itemId);
        return d2 != null ? d2.category.name() : "CARGO";
    }

    /** S3: the category chip this item belongs to (ties the panel to the chips). */
    private static String itemTypeLine(ItemStack st) {
        if (st.isEmpty()) return "-";
        return switch (invCategoryOf(st.itemId)) {
            case "tools" -> "TOOLS & GEAR";
            case "circuitry" -> "CIRCUITRY & PARTS";
            case "schematics" -> "SCHEMATICS";
            default -> "RESOURCES";
        };
    }

    /** S3: damage/durability/reach (weapons), defense/hazard (armor), stack (cargo). */
    private static String itemSpecLine(ItemStack st) {
        if (st.isEmpty()) return "-";
        List<String> parts = new ArrayList<>(3);
        var tool = bf.game.Tools.def(st.itemId);
        var def = bf.game.ItemRegistry.get().def(st.itemId);
        var piece = bf.game.ArmorRegistry.pieceFor(st.itemId);
        if (def != null && def.weapon != null) {
            parts.add(String.format(Locale.ROOT, "DMG %.0f", def.weapon.damage));
            parts.add(String.format(Locale.ROOT, "REACH %.1f", def.weapon.reach));
        } else if (tool != null) {
            parts.add("ATK " + tool.attack);
            parts.add(String.format(Locale.ROOT, "SPD %.1fx", tool.speed));
        }
        if (piece != null) {
            parts.add("DEF " + piece.defense);
            parts.add("DR " + Math.round(piece.dr * 100) + "%");
        }
        if (st.maxDurability > 0) {
            parts.add("DUR " + st.durability + "/" + st.maxDurability);
        }
        if (st.count > 1 && parts.isEmpty()) {
            parts.add("STACK x" + st.count);
        }
        return parts.isEmpty() ? "-" : String.join(" / ", parts);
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
        // S3: chip-selected visibility booleans (the doc stacks a selected +
        // unselected chip per category; only one is visible)
        for (String c : INV_CATS) {
            boolean on = invCat.equals(c);
            setIfChanged("inv.catIs" + capital(c), on);
            setIfChanged("inv.catNot" + capital(c), !on);
        }
        boolean filtered = !invCat.equals("all") || !q.isEmpty();
        // change-gated list rebuild: identical inventory -> zero relayout
        String sig = invSignature(inv) + '|' + q + '|' + invSelected + '|' + invCat;
        if (!sig.equals(invSig)) {
            invSig = sig;
            List<Map<String, Object>> hotbar = new ArrayList<>(9);
            for (int i = 0; i < 9; i++) hotbar.add(slotMap(inv.get(i), i));
            KitDocument.MODEL.set("inv.hotbar", hotbar);
            // S6: the 36-slot pack (slots 9..44). S3: the chip+text filter
            // applies here AND to the creative catalog below.
            List<Map<String, Object>> pack = new ArrayList<>(PlayerInventory.SIZE - 9);
            int matches = 0;
            for (int i = 9; i < PlayerInventory.SIZE; i++) {
                ItemStack st = inv.get(i);
                if (filtered && !invItemMatches(st, q)) continue;
                pack.add(slotMap(st, i));
                if (!st.isEmpty() && invItemMatches(st, q)) matches++;
            }
            for (int i = 0; i < 9; i++) {
                if (invItemMatches(inv.get(i), q)) matches++;
            }
            KitDocument.MODEL.set("inv.pack", pack);
            setIfChanged("inv.matchCount", filtered ? matches + " ITEMS" : (PlayerInventory.SIZE - 9) + " PACK SLOTS");
            setIfChanged("inv.catEmpty", pack.isEmpty());
            if (creative) {
                // R41 FIX (the R40 "weapons still nonexistent" defect): the
                // old loop bounded BOTH the scan (id < 8192) and the list
                // (catalog.size() < 90) - the 90-entry cap filled the
                // catalog with low registry ids and never reached the
                // STRATA weapon ids at 5000+, so EVERY weapon was missing
                // from the creative inventory. The scan now covers the full
                // registry range (ids < 16384) with NO count cap; the
                // catalog renders in the bounded scroll grid (inventory.rml
                // R41 flex law) and unregistered ids still skip in O(1).
                List<Map<String, Object>> catalog = new ArrayList<>();
                for (int id = 1; id < 16384; id++) {
                    var def = bf.game.ItemRegistry.get().def(id);
                    if (def == null) continue;
                    if (!q.isEmpty() && !def.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                    if (!invCat.equals("all") && !invCategoryOf(id).equals(invCat)) continue;
                    catalog.add(slotMap(new ItemStack(id, 1), -1));
                }
                KitDocument.MODEL.set("inv.catalog", catalog);
            }
        }

        if (invSelected >= 0 && invSelected < PlayerInventory.SIZE && !inv.get(invSelected).isEmpty()) {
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
            setIfChanged("inv.selTierType", itemTierLine(st));
            setIfChanged("inv.selIcon", st.itemId);
            setIfChanged("inv.selIsArmor", piece != null);
            // S3: CALIBRATE AT LATHE - weapon/tool + a lathe within 4 blocks
            boolean calibratable = tool != null || (def != null && def.weapon != null);
            boolean lathe = calibratable && latheNear(s);
            setIfChanged("inv.canCalibrate", lathe);
            // S3: SALVAGE FOR SCRAP - reverse recipe lookup + pack room
            Crafting.Recipe sr = salvageRecipeFor(st.itemId);
            boolean salvageable = sr != null && salvageRefund(sr, st.count, null);
            setIfChanged("inv.canSalvage", salvageable);
            String note;
            if (calibratable && !lathe) {
                note = "NO CALIBRATION LATHE WITHIN 4 BLOCKS";
            } else if (!salvageable) {
                note = sr == null ? "NO KNOWN SCHEMATIC BREAKDOWN" : "BREAKDOWN YIELDS NOTHING RECOVERABLE";
            } else {
                note = "";
            }
            setIfChanged("inv.actionNote", note);
        } else {
            setIfChanged("inv.selName", "");
            setIfChanged("inv.selCat", "");
            setIfChanged("inv.selFacts", "");
            setIfChanged("inv.selTierType", "");
            setIfChanged("inv.selIsArmor", false);
            setIfChanged("inv.canCalibrate", false);
            setIfChanged("inv.canSalvage", false);
            setIfChanged("inv.actionNote", "NOTHING SELECTED - LMB A CARGO SLOT");
        }
        setIfChanged("inv.held", heldLabel());
    }

    /** "all" -> "All" for the per-chip visibility booleans. */
    private static String capital(String c) {
        return Character.toUpperCase(c.charAt(0)) + c.substring(1);
    }

    // ---- S3: CALIBRATE AT LATHE proximity (the nearWorkbench pattern) ---------
    private static long latheCheckAt = -10_000;
    private static boolean latheNearCached;
    private static int latheBlockId = -2;

    /** true when an arc_calibration_lathe machine block stands within 4 blocks
     *  of the player (the same +/-4 scan Main.workbenchNear uses; cached for
     *  400ms so the per-frame bind pass never rescans chunks). */
    private static boolean latheNear(KitApp.Services s) {
        long now = System.currentTimeMillis();
        if (now - latheCheckAt < 400) return latheNearCached;
        latheCheckAt = now;
        latheNearCached = false;
        try {
            bf.entity.Player p = s.player();
            if (p == null) return false;
            if (latheBlockId == -2) {
                latheBlockId = bf.game.BlockRegistry.get().id("arc_calibration_lathe");
            }
            if (latheBlockId <= 0) return false;
            bf.world.World w = p.world();
            if (w == null) return false;
            int px = (int) Math.floor(p.x);
            int py = (int) Math.floor(p.y);
            int pz = (int) Math.floor(p.z);
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    for (int dx = -4; dx <= 4; dx++) {
                        if (w.getBlock(px + dx, py + dy, pz + dz) == latheBlockId) {
                            latheNearCached = true;
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignore) {
            // proximity is a convenience, never a crash path
        }
        return latheNearCached;
    }

    // ---- S3: SALVAGE FOR SCRAP - the reverse recipe lookup --------------------
    /** the recipe that PRODUCES this item id (first match, authoritative list). */
    private static Crafting.Recipe salvageRecipeFor(int itemId) {
        for (Crafting.Recipe r : Crafting.all()) {
            if (r.outId == itemId) return r;
        }
        return null;
    }

    /** the salvage refund table: floor(need * 0.5) of each ingredient per
     *  CRAFT the stack covers (count / outCount) - inherently lossy, so the
     *  breakdown can never fabricate items. Pass a null map to only test
     *  whether anything is recoverable. */
    private static boolean salvageRefund(Crafting.Recipe r, int count, Map<Integer, Integer> out) {
        boolean any = false;
        for (Map.Entry<Integer, Integer> e : r.inputs.entrySet()) {
            int perCraft = (int) Math.floor(e.getValue() * 0.5);
            int total = (int) Math.floor((double) perCraft * count / Math.max(1, r.outCount));
            if (total > 0) {
                any = true;
                if (out != null) out.put(e.getKey(), total);
            }
        }
        return any;
    }

    /** free capacity for one item id across the whole pack (partial stacks + empties). */
    private static int freeCapacity(PlayerInventory inv, int itemId) {
        int max = Math.max(1, bf.game.ItemRegistry.maxStack(itemId));
        int free = 0;
        for (int i = 0; i < PlayerInventory.SIZE; i++) {
            ItemStack st = inv.get(i);
            if (st.isEmpty()) free += max;
            else if (st.itemId == itemId) free += Math.max(0, st.maxStack() - st.count);
        }
        return free;
    }

    private static String invSig = "";
    private static String craftSig = "";

    private static String heldLabel() {
        ItemStack h = Ui.heldStack();
        if (h == null || h.isEmpty()) return "";
        return nameOf(h.itemId) + (h.count > 1 ? " x" + h.count : "");
    }

    private static Map<String, Object> slotMap(ItemStack st, int slotIndex) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slotIndex", slotIndex);
        m.put("icon", st.isEmpty() ? 0 : st.itemId);
        m.put("count", st.isEmpty() || st.count <= 1 ? "" : String.valueOf(st.count));
        m.put("name", st.isEmpty() ? "" : nameOf(st.itemId));
        // R22: the selection channel for the RmlUi host (i1 in the packed row)
        // R36 FIX (the operator's 'glitchy square' report): the amber slot
        // frame now marks only FILLED slots. An emptied slot kept the full
        // selection square after a pick-up, which read as a glitch artifact
        // rather than a focus marker; the selection model (invSelected) is
        // unchanged - only its visual gate is honest now.
        // R38 FIX (Issue 7, the 'flashing white block' / all-slots-selected
        // band): the creative CATALOG rows carry the sentinel slotIndex -1
        // (Screens.bindInventory builds them with slotMap(stack, -1)), and
        // invSelected is ALSO -1 whenever nothing is selected - so
        // invSelected == slotIndex was TRUE for all 90 catalog rows at once,
        // lighting st-slot--sel on the whole strip. A sentinel index can
        // never read as selected; selection is a bounded state on ONE slot.
        m.put("sel", !st.isEmpty() && slotIndex >= 0 && invSelected == slotIndex);
        // S3: the extended per-item tooltip fields (title/body/facts)
        m.put("desc", itemDescriptor(st));
        m.put("tierLine", itemTierLine(st));
        m.put("typeLine", itemTypeLine(st));
        m.put("specLine", itemSpecLine(st));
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

    /** S3: pack list index -> real inventory slot. The filtered pack grid
    *  carries each row's slotIndex; the unfiltered layout is the identity
    *  mapping (itemIndex + 9), which is also the fallback the headless
    *  batteries drive when no model rows exist. */
    private static int packSlotIndex(int itemIndex) {
        List<?> pack = (List<?>) KitDocument.MODEL.get("inv.pack");
        if (pack != null && itemIndex >= 0 && itemIndex < pack.size()) {
            Object m = pack.get(itemIndex);
            if (m instanceof Map<?, ?> mm && mm.get("slotIndex") instanceof Number n) {
                return n.intValue();
            }
        }
        return itemIndex + 9;
    }

    /** S3: the CALIBRATE AT LATHE action - weapon/tool only, lathe within
    *  4 blocks, tier from the live grid supply, catalyst consumed in
    *  survival. The authoritative Enhancement.enhance mutates the stack
    * in place (same op as the lathe panel's E key). */
    private static void calibrateSelected(KitApp.Services s) {
        PlayerInventory inv = s.inventory();
        if (invSelected < 0 || invSelected >= PlayerInventory.SIZE
            || inv.get(invSelected).isEmpty()) {
            s.toast("SELECT A WEAPON OR TOOL TO CALIBRATE");
            return;
        }
        ItemStack st = inv.get(invSelected);
        var tool = bf.game.Tools.def(st.itemId);
        var def = bf.game.ItemRegistry.get().def(st.itemId);
        boolean calibratable = tool != null || (def != null && def.weapon != null);
        if (!calibratable) {
            s.toast("ONLY WEAPONS AND TOOLS CALIBRATE");
            return;
        }
        if (!latheNear(s)) {
            s.toast("NO CALIBRATION LATHE WITHIN 4 BLOCKS");
            return;
        }
        bf.entity.Player p = s.player();
        bf.world.World w = p != null ? p.world() : null;
        if (w == null) {
            s.toast("NO WORLD CONTEXT");
            return;
        }
        bf.game.Enhancement.LatheTier tier = bf.game.Enhancement.tierFor(w.electrical.gridSupply());
        boolean survival = p.isSurvival();
        int catalyst = bf.game.ItemRegistry.get().resolve(bf.game.Enhancement.catalystFor(st.enhLevel));
        boolean hasCatalyst = !survival || inv.hasItem(catalyst);
        bf.game.Enhancement.OpResult res = bf.game.Enhancement.enhance(st, tier, hasCatalyst,
            s.state() != null ? s.state().rng : new java.util.Random());
        if (res.ok) {
            if (survival) {
                inv.consume(catalyst, 1);
            }
            s.toast("CALIBRATED +" + res.level
                + (st.enhLevel % 4 == 0 ? "  SUBSTAT SLOT UNLOCKED" : ""));
            Ui.notify("LATHE", "CALIBRATED +" + res.level);
        } else {
            s.toast(res.reason);
        }
    }

    /** S3: the SALVAGE FOR SCRAP action - reverse recipe lookup. Refunds
    *  floor(need * 0.5) of each ingredient per CRAFT the stack covers
    *  (lossy by construction - never fabricates items); refuses without pack
    *  room and when the item is not a recipe output. */
    private static void salvageSelected(KitApp.Services s) {
        PlayerInventory inv = s.inventory();
        if (invSelected < 0 || invSelected >= PlayerInventory.SIZE
            || inv.get(invSelected).isEmpty()) {
            s.toast("NOTHING SELECTED");
            return;
        }
        ItemStack st = inv.get(invSelected);
        String itemName = nameOf(st.itemId);
        int count = st.count;
        Crafting.Recipe r = salvageRecipeFor(st.itemId);
        if (r == null) {
            s.toast("NO KNOWN SCHEMATIC BREAKDOWN");
            return;
        }
        Map<Integer, Integer> refund = new LinkedHashMap<>();
        if (!salvageRefund(r, count, refund)) {
            s.toast("BREAKDOWN YIELDS NOTHING RECOVERABLE");
            return;
        }
        for (Map.Entry<Integer, Integer> e : refund.entrySet()) {
            if (freeCapacity(inv, e.getKey()) < e.getValue()) {
                s.toast("INSUFFICIENT ROOM - CLEAR PACK SPACE");
                return;
            }
        }
        inv.clearSlot(invSelected);
        StringBuilder comps = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : refund.entrySet()) {
            inv.add(e.getKey(), e.getValue());
            if (comps.length() > 0) comps.append(" + ");
            comps.append(e.getValue()).append("x ").append(nameOf(e.getKey()));
        }
        s.toast("SALVAGED x" + count + " -> " + comps);
        Ui.notify("SALVAGE", "x" + count + " " + itemName);
    }

    /** legacy-parity click semantics, extended with full identity preservation.
     *  Invariants (HeadlessTest-verified): counts never duplicate or vanish.
     *
     *  R28-verify F1 PIN MIGRATION (documented, VERIFY & COMPLETE round): the
     *  RMB split/place-one branches used to test `button == 2`, a value NO
     *  real input could ever produce (GLFW right = 1 in both UI hosts; the
     *  RmlUi core historically generated Click events only for the primary
     *  button and the bridge forwarded nothing else) - the footer's
     *  "RMB SPLIT / PLACE ONE" advertised an interaction that could never
     *  fire. The core now also clicks the right button and forwards its true
     *  index, so the branches read `button == 1` = GLFW/RmlUi right.
     *  Old pin (R14Checks drove 2): semantic label unchanged, driven value
     *  migrated 2 -> 1, reason recorded here + the round report. */
    private static void clickInvSlot(int slotIndex, int button, int mods) {
        PlayerInventory inv = svcRef.inventory();
        ItemStack slot = inv.get(slotIndex);
        ItemStack held = Ui.heldStack();
        boolean shift = (mods & 1) != 0;

        if (shift && (held == null || held.isEmpty()) && !slot.isEmpty()) {
            inv.quickMove(slotIndex); // authoritative quick-move
            return;
        }
        if (held == null || held.isEmpty()) {
            if (!slot.isEmpty()) {
                if (button == 1) {
                    ItemStack half = inv.splitHalf(slotIndex); // authoritative split
                    if (half != null) Ui.setHeld(half, slotIndex);
                } else {
                    ItemStack picked = copyStack(slot);
                    inv.clearSlot(slotIndex);
                    Ui.setHeld(picked, slotIndex);
                }
            }
            return;
        }
        if (button == 1) {
            inv.placeOne(slotIndex, held); // authoritative single-place
            if (held.count <= 0) Ui.setHeld(null, -1);
            return;
        }
        if (slot.isEmpty()) {
            writeStack(slot, held);
            Ui.setHeld(null, -1);
            invSelected = slotIndex;
            return;
        }
        if (slot.itemId == held.itemId && slot.maxStack() > 1) {
            int remainder = slot.add(held.count);
            held.count = remainder;
            if (remainder <= 0) Ui.setHeld(null, -1);
            return;
        }
        ItemStack swapIn = copyStack(held);
        ItemStack swapOut = copyStack(slot);
        writeStack(slot, swapIn);
        Ui.setHeld(swapOut, slotIndex);
    }

    /** R31 (R31_DESIGN_INVENTORY_UI.md section 6): the 1-9 keys place the
     *  cursor-held stack on the hotbar. Empty slot -> whole stack placed;
     *  same item -> merge (remainder stays held); different item -> swap
     *  (the previous hotbar stack becomes the held stack). All identity
     *  (durability/mk) travels with its stack. Counts can never duplicate
     *  or vanish: every branch is a move/merge/swap, same laws as
     *  clickInvSlot (HeadlessTest/GLGate-proven). */
    private static void placeHeldOnHotbar(KitApp.Services s, int hotbarSlot) {
        if (hotbarSlot < 0 || hotbarSlot > 8) return;
        ItemStack held = Ui.heldStack();
        if (held == null || held.isEmpty()) return; // dead key with an empty hand
        PlayerInventory inv = s.inventory();
        ItemStack slot = inv.get(hotbarSlot);
        if (slot.isEmpty()) {
            writeStack(slot, held);
            Ui.setHeld(null, -1);
            s.toast("PLACED " + nameOf(held.itemId) + " x" + held.count + " ON BAR SLOT " + (hotbarSlot + 1));
        } else if (slot.itemId == held.itemId && slot.maxStack() > 1 && slot.count < slot.maxStack()) {
            int moved = Math.min(slot.maxStack() - slot.count, held.count);
            slot.count += moved;
            held.count -= moved;
            if (held.count <= 0) {
                Ui.setHeld(null, -1);
            }
            s.toast("MERGED x" + moved + " ON BAR SLOT " + (hotbarSlot + 1));
        } else {
            // full same-id stack (no room) or a different item: SWAP
            ItemStack swapIn = copyStack(held);
            ItemStack swapOut = copyStack(slot);
            writeStack(slot, swapIn);
            Ui.setHeld(swapOut, hotbarSlot);
            s.toast("SWAPPED BAR SLOT " + (hotbarSlot + 1));
        }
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
                // v6 S5: compact row state - the full locked reason stays in
                // the details panel; long era strings overlapped the 120px column
                m.put("state", locked == null ? "READY"
                    : locked.startsWith("LOCKED") ? "ERA LOCKED"
                    : locked.startsWith("NEEDS") ? "NO BENCH"
                    : "MISSING PARTS");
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
        // S4: mission labels for the four canonical equipment rows
        String[] slotNames = {"HELMET // VISOR", "CHEST // RIG HARNESS", "LEGS // EXOSKELETON", "BOOTS // MAG-BOOTS"};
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
        // STRATA-1.0.1 SPEC: Poise is an ADDITIVE FLAT attribute - pieces sum
        // their poiseResist (x1.25 at 2+ set pieces) into POISE POINTS on the
        // 100-point bar, NOT a percentage. The readout shows plain points.
        setIfChanged("armor.poise", String.valueOf(Math.round(eq.poiseResist() * 100.0F)));
        setIfChanged("armor.set", eq.dominantSet() == null ? "NONE" : eq.dominantSet());
        setIfChanged("armor.setPieces", String.valueOf(
            eq.dominantSet() == null ? 0 : eq.piecesOfSet(eq.dominantSet())));
        setIfChanged("armor.held", heldLabel());

        // S4: [ INTEGRITY ] - live player HP (same source as char.hp)
        bf.entity.Player p = s.player();
        if (p != null) {
            setIfChanged("armor.hp", p.health + " / 20 ("
                + Math.round(p.health * 100.0 / 20.0) + "%)");
        } else {
            setIfChanged("armor.hp", "-");
        }

        // S4: [ HAZARD RESIST ] - the four canon hazard keys (no rift in canon)
        setIfChanged("armor.hazGloom", String.format(Locale.ROOT, "%.0f%%", eq.hazardResist("gloom") * 100));
        setIfChanged("armor.hazThermal", String.format(Locale.ROOT, "%.0f%%", eq.hazardResist("thermal") * 100));
        setIfChanged("armor.hazPressure", String.format(Locale.ROOT, "%.0f%%", eq.hazardResist("pressure") * 100));
        setIfChanged("armor.hazThinAir", String.format(Locale.ROOT, "%.0f%%", eq.hazardResist("thin_air") * 100));

        // S4: [ GRID LOAD ] - the live electrical totals (world reached through
        // the player ref the services already expose)
        if (p != null && p.world() != null) {
            setIfChanged("armor.gridLoad", String.format(Locale.ROOT, "%.1f / %.1f kW",
                p.world().electrical.totalDemand / 1000.0F,
                p.world().electrical.totalSupply / 1000.0F));
        } else {
            setIfChanged("armor.gridLoad", "- / - kW");
        }

        // 3-socket weapon loadout: HEAD / CAPACITOR / RELIC - the canon 1.0
        // ruling LANDED (3-socket modular, Track F closed): still DISPLAY ONLY
        // on this screen (no mutation here; sockets are managed by the
        // loadout/crafting flows).
        bf.item.WeaponLoadout wl = s.loadout();
        String[] socketNames = {"HEAD // CUTTER", "CAPACITOR // ARC CORE", "RELIC // WARDEN'S LAMP"};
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

        // ===================================================== W2 ARMOR PICKER
        syncArmorPicker(s);
    }

    /** STRATA-1.0.1 W2: builds the picker model - owned pieces compatible with
     *  the picked slot, plus the COMPARE readout of the selected candidate
     *  against the currently worn piece. Only REAL owned pieces appear; the
     *  pack is the authority (state.inventory through Services.inventory()). */
    private static void syncArmorPicker(KitApp.Services s) {
        boolean open = armorPickerSlot >= 0 && armorPickerSlot < 4;
        KitDocument.MODEL.set("armor.pickerOpen", open);
        KitDocument.MODEL.set("armor.pickerClosed", !open);
        if (!open) {
            KitDocument.MODEL.set("armor.picker", List.of());
            return;
        }

        String[] slotNames = {"HELMET // VISOR", "CHEST // RIG HARNESS", "LEGS // EXOSKELETON", "BOOTS // MAG-BOOTS"};
        String[] slotKeys = {"head", "chest", "legs", "boots"};

        // owned compatible pieces, deduped by id, sorted mk-desc
        Map<Integer, Integer> owned = new LinkedHashMap<>();
        for (int i = 0; i < PlayerInventory.SIZE; i++) {
            var st = s.inventory().get(i);
            if (st.isEmpty()) continue;
            var piece = bf.game.ArmorRegistry.pieceFor(st.itemId);
            if (piece == null || piece.broken || !piece.slot.equals(slotKeys[armorPickerSlot])) continue;
            owned.merge(st.itemId, st.count, Integer::sum);
        }
        List<Integer> ids = new ArrayList<>(owned.keySet());
        ids.sort((a, b) -> {
            var pa = bf.game.ArmorRegistry.pieceFor(a);
            var pb = bf.game.ArmorRegistry.pieceFor(b);
            int d = (pb == null ? 0 : pb.mk) - (pa == null ? 0 : pa.mk);
            return d != 0 ? d : Integer.compare(a, b);
        });
        if (armorPickerSel > 0 && !owned.containsKey(armorPickerSel)) {
            armorPickerSel = 0; // candidate left the pack - selection cleared
        }

        List<Map<String, Object>> picker = new ArrayList<>(ids.size());
        for (int id : ids) {
            var piece = bf.game.ArmorRegistry.pieceFor(id);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("icon", id);
            m.put("name", piece != null ? piece.key.replace('_', ' ').toUpperCase(Locale.ROOT) : nameOf(id));
            m.put("mk", piece != null ? "MK" + piece.mk : "");
            m.put("set", piece != null ? piece.set : "");
            m.put("count", "x" + owned.get(id));
            m.put("sel", id == armorPickerSel);
            picker.add(m);
        }
        KitDocument.MODEL.set("armor.picker", picker);
        setIfChanged("armor.pickerTitle", "FITTING: " + slotNames[armorPickerSlot]
            + " - " + ids.size() + " OWNED PIECE(S)");
        setIfChanged("armor.pickerEmpty", ids.isEmpty()
            ? "NO COMPATIBLE PIECE IN THE CARGO PACK - SALVAGE OR CRAFT ONE FIRST"
            : "");

        // ---- COMPARE: selected candidate vs the currently worn piece -------
        bf.item.Equipment eq = s.equipment();
        int cur = eq.slot(armorPickerSlot);
        setIfChanged("armor.cmpCur", cur > 0 ? nameOf(cur) : "NONE");
        if (armorPickerSel > 0) {
            var cand = bf.game.ArmorRegistry.pieceFor(armorPickerSel);
            var worn = cur > 0 ? bf.game.ArmorRegistry.pieceFor(cur) : null;
            setIfChanged("armor.cmpName", nameOf(armorPickerSel));
            setIfChanged("armor.cmpMk", "MK" + (cand != null ? cand.mk : 0)
                + " / OWNED: x" + String.valueOf(ownedCount(armorPickerSel)));
            setIfChanged("armor.cmpSet", cand != null ? cand.set.toUpperCase(Locale.ROOT) : "-");
            setIfChanged("armor.cmpDef", cmpDelta(cand != null ? cand.defense : 0, worn != null ? worn.defense : 0, false));
            setIfChanged("armor.cmpDr", cmpDelta(Math.round((cand != null ? cand.dr : 0) * 100),
                Math.round((worn != null ? worn.dr : 0) * 100), false) + "%");
            setIfChanged("armor.cmpPoise", cmpDelta(Math.round((cand != null ? cand.poiseResist : 0) * 100),
                Math.round((worn != null ? worn.poiseResist : 0) * 100), false));
            setIfChanged("armor.cmpHazGloom", cmpHaz(cand, worn, "gloom"));
            setIfChanged("armor.cmpHazThermal", cmpHaz(cand, worn, "thermal"));
            setIfChanged("armor.cmpHazPressure", cmpHaz(cand, worn, "pressure"));
            setIfChanged("armor.cmpHazThinAir", cmpHaz(cand, worn, "thin_air"));
        } else {
            setIfChanged("armor.cmpName", "SELECT A PIECE TO COMPARE");
            for (String k : new String[]{"armor.cmpMk", "armor.cmpSet", "armor.cmpDef", "armor.cmpDr", "armor.cmpPoise",
                "armor.cmpHazGloom", "armor.cmpHazThermal", "armor.cmpHazPressure", "armor.cmpHazThinAir"}) {
                setIfChanged(k, "-");
            }
        }
    }

    /** how many of the candidate id the pack holds (picker list count). */
    private static int ownedCount(int itemId) {
        KitApp.Services s = svcRef;
        return s == null ? 0 : s.inventory().countOf(itemId);
    }

    /** +2 / -1 / = (higher is better) with an arrow glyph. */
    private static String cmpDelta(double cand, double worn, boolean lowerBetter) {
        double d = cand - worn;
        if (Math.abs(d) < 0.005) return "=";
        boolean better = lowerBetter ? d < 0 : d > 0;
        return String.format(Locale.ROOT, "%s%.0f%s", better ? "+" : "", d, better ? " ^" : " v");
    }

    private static String cmpHaz(bf.game.ArmorRegistry.Piece cand, bf.game.ArmorRegistry.Piece worn, String key) {
        float cv = cand != null ? cand.hazardResist.getOrDefault(key, 0.0F) : 0.0F;
        float wv = worn != null ? worn.hazardResist.getOrDefault(key, 0.0F) : 0.0F;
        return cmpDelta(Math.round(cv * 100), Math.round(wv * 100), false) + "%";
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

    // ===================================================== R35 OPERATIVE SELECT
    /** cached bound-tile count per rig key (recomputed only on selection
     *  change; materialPrecedenceReport walks every cuboid, too heavy per
     *  frame). */
    private static String charselTexKey = "";
    private static String charselTexText = "-";

    private static void bindCharacterSelect(KitApp.Services s) {
        bf.gfx.DesignBridge db = s.designBridgeRaw();
        int sel = bf.gfx.CharacterRigs.selected();
        List<Map<String, Object>> rows = new ArrayList<>(bf.gfx.CharacterRigs.count());
        for (int i = 0; i < bf.gfx.CharacterRigs.count(); i++) {
            bf.gfx.CharacterRigs.Entry e = bf.gfx.CharacterRigs.selectable().get(i);
            bf.gfx.DesignBridge.Model m = db != null ? db.modelAny(e.key()) : null;
            String parts = m != null
                ? m.cuboids.size() + " CUBES / " + m.bones.size() + " BONES"
                : "NOT LOADED";
            String clips = m != null
                ? m.clips.size() + " CLIPS / " + m.fx.size() + " FX"
                : "-";
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("name", e.name());
            r.put("label", e.role());
            r.put("desc", e.origin());
            r.put("path", parts);
            r.put("era", e.frameVox() + " VOX FRAME");
            r.put("badge", clips);
            r.put("index", i);
            r.put("selected", i == sel);
            rows.add(r);
        }
        KitDocument.MODEL.set("charsel.models", rows);

        bf.gfx.CharacterRigs.Entry cur = bf.gfx.CharacterRigs.selectedEntry();
        bf.gfx.DesignBridge.Model m = db != null ? db.modelAny(cur.key()) : null;
        setIfChanged("charsel.name", cur.name());
        setIfChanged("charsel.role", cur.role());
        setIfChanged("charsel.origin", cur.origin());
        setIfChanged("charsel.mode", s.player() != null && s.player().isCreative() ? "CREATIVE" : "SURVIVAL");
        setIfChanged("charsel.frame",
            cur.frameVox() + " VOX // SCALE 28/" + (int) cur.frameVox());
        setIfChanged("charsel.parts", m != null
            ? m.cuboids.size() + " CUBES / " + m.bones.size() + " BONES" : "NOT LOADED");
        setIfChanged("charsel.clips", m != null
            ? m.clips.size() + " CLIPS / " + m.sockets.size() + " SOCKETS" : "-");
        // the LIVE bound-tile count (DesignBridge material precedence rows,
        // cached per rig key; "NOT LOADED" when the model has no sidecar).
        String texKey = cur.key();
        if (!texKey.equals(charselTexKey)) {
            charselTexKey = texKey;
            int tiles = 0;
            if (db != null && m != null) {
                java.util.Set<String> won = new java.util.HashSet<>();
                for (bf.gfx.DesignBridge.MaterialPrecedence p : db.materialPrecedenceReport(texKey)) {
                    if (p.wonChannel != null && p.wonChannel.equals("sidecar") && p.resolvedTexture != null) {
                        won.add(p.resolvedTexture);
                    }
                }
                tiles = won.size();
            }
            charselTexText = tiles > 0 ? tiles + " BOUND TILES" : "FLAT LUT";
        }
        setIfChanged("charsel.textures", charselTexText);
        setIfChanged("charsel.description", cur.description());
        setIfChanged("charsel.note", "ARMOR OVERLAYS: "
            + (bf.gfx.CharacterRigs.armorAnchorsOn(cur.key()) ? "ANCHORED" : "SKIPPED (FRAME MISMATCH)")
            + " - GRIP SOCKET: " + bf.gfx.CharacterRigs.gripSocketFor(cur.key()).toUpperCase(Locale.ROOT));
        KitDocument.MODEL.set("charsel.selectedIndex", sel);
    }

    // ===================================================== CONTROLS
    private static void bindControls(KitApp.Services s) {
        // S7: per-row conflict highlight - rows whose current key is one of
        // the conflicted ACTIONS paint their key plate in critJammed.
        java.util.Set<String> conflicted = new java.util.HashSet<>();
        for (bf.game.Keybinds.InputAction c : bf.game.Keybinds.conflicts()) {
            conflicted.add(c.name());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, Integer> e : bf.game.Keybinds.all().entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("action", e.getKey());
            m.put("key", bf.game.Keybinds.keyName(e.getValue()));
            m.put("rebinding", kbRebinding != null && kbRebinding.equals(e.getKey()));
            boolean isConflict = conflicted.contains(e.getKey());
            m.put("rowConflict", isConflict);
            m.put("rowOk", !isConflict);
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
        setIfChanged("kb.imeGuard", bf.util.LinuxIme.statusLine());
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

    /** R39 (first-char loss): cancel a dangling rebind capture - chars are
     * text and can never be binds; called on char input and on screen open. */
    public static void kbCancelRebind() {
        kbRebinding = null;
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
                        // R22: the KEYS card reads the LIVE keybinds (label +
                        // resolved action keys) so the RmlUi codex can render
                        // real keycaps - the same resolver the legacy path used.
                        m.put("label", e.label == null ? "" : e.label);
                        if (e.actions != null && e.text == null) {
                            StringBuilder kb = new StringBuilder();
                            for (String a : e.actions) {
                                Integer kc = bf.game.Keybinds.all().get(a);
                                if (kc == null) continue;
                                if (kb.length() > 0) kb.append("  +  ");
                                kb.append(bf.game.Keybinds.keyName(kc));
                            }
                            m.put("text", kb.toString());
                        }
                    }
                    case bf.ui.GuideData.Entry.CARD -> {
                        m.put("isCard", true);
                        m.put("title", e.title);
                        m.put("desc", e.desc);
                        // STRATA-1.0.1 W3: the VISUAL codex - cards carry their
                        // resolved block/item icon (atlas cube, glyph or the
                        // boxmodel projection through ItemIcons), never a
                        // text-only row when the asset exists.
                        int iconId = bf.ui.GuideData.iconId(e.icon);
                        m.put("icon", iconId);
                        m.put("hasIcon", iconId > 0);
                        if (e.stats != null && e.stats.length > 0) {
                            m.put("text", String.join(" | ", e.stats));
                        }
                    }
                    case bf.ui.GuideData.Entry.MOB -> {
                        m.put("isMob", true);
                        m.put("title", e.title);
                        m.put("desc", e.desc);
                        // W3: mobs get a REAL icon when a canon spawn egg of
                        // that name exists (the R16 egg glyphs), else the
                        // tested bestiary badge initials.
                        int mobIcon = 0;
                        try {
                            String eggKey = "egg_" + e.title.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace("'", "");
                            mobIcon = bf.game.ItemRegistry.get().resolve(eggKey);
                        } catch (Exception ignore) {
                        }
                        if (mobIcon <= 0) {
                            var badge = bf.ui.GuideData.mobIconDraw(e.title, e.tag);
                            m.put("badge", badge.letters);
                            m.put("hasBadge", Boolean.TRUE);
                        } else {
                            m.put("badge", "");
                            m.put("hasBadge", Boolean.FALSE);
                        }
                        m.put("icon", mobIcon);
                        m.put("hasIcon", mobIcon > 0);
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
        for (String screen : new String[]{"graphics", "display", "audio", "sim", "camera"}) {
            pushSettingRowsToModel(screen);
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
                // registry id; an empty query shows the full category. The
                // rule is factored into settingMatchesSearch so the R16
                // findability proof exercises the REAL filter, not a copy.
                if (!settingMatchesSearch(st, q)) continue;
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

    /** R14B P1 filter rule (public for the R16 findability proof): a row is
     *  shown when the query is empty or matches the label, the help text or
     *  the registry id. THE search path for every settings screen. */
    public static boolean settingMatchesSearch(bf.gfx.SettingsRegistry.Setting st, String query) {
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) return true;
        String hay = (st.label + " " + (st.help == null ? "" : st.help) + " " + st.id)
            .toLowerCase(Locale.ROOT);
        return hay.contains(q);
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
        String screen = Ui.current();
        KitDocument d = KitApp.document(screen);
        // R22: the search filter + MODEL writes are host-agnostic (the RmlUi
        // host has no KitDocument); only the KitElement control sync below
        // needs the Kit tree, and it is inert when d == null.
        // R14B P1: the settings search box drives row filtering
        Object sv = KitDocument.MODEL.get("set.search");
        String q = sv == null ? "" : String.valueOf(sv);
        if (!q.equals(settingsSearch)) {
            settingsSearch = q;
            syncSettingsRows();
        }
        // R22: the registry-driven row lists for the RmlUi settings tabs
        for (String tab : new String[]{"graphics", "display", "audio", "sim", "camera"}) {
            pushSettingRowsToModel(tab);
        }
        KitElement rows = d == null ? null : KitApp.findByRawId(d.root, screen + ".rows");
        if (d != null && rows != null) {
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
            // HANDOFF SECTION 3: the driver fact is its own line - the
            // nvidia-smi precondition gates the NVIDIA offload apply, so the
            // screen must say plainly when the driver is unavailable.
            setIfChanged("disp.gpuDriver", bf.gfx.GpuPrefs.nvidiaDriverLabel());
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
    /** R29 FIX (modal state hygiene): called by the UI host whenever the
     *  confirm document leaves the screen stack by ANY exit (ESC, yes,
     *  no, backdrop navigation). Previously only the YES/NO buttons reset
     *  the state, so ESC-ing out of a NEW WORLD confirm left
     *  confirm.isGeneric=1 + pendingConfirm=NEW_WORLD set - and the next
     *  display-mode confirm rendered the wrong footer (YES/NO instead of
     *  KEEP/REVERT) with a dead YES that just popped. */
    public static void resetConfirmState() {
        pendingConfirm = CONFIRM_NONE;
        KitDocument.MODEL.set("confirm.isGeneric", false);
    }

    private static void bindConfirm() {
        bf.ui.kit.DisplayService ds = bf.ui.kit.DisplayService.get();
        if (Ui.displayConfirmVisible()) {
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
            // STAGE-3B (the un-closable machine workspace): the engine opens
            // the workspace through GameState.machineOpen and BOTH hosts
            // mirror that flag every frame (the machine doc re-pushes itself
            // while it stays set). The on-screen CLOSE button and every
            // cross-nav away from the machine screen must clear the ENGINE
            // flag, or the workspace bounces right back open the next frame
            // (E/ESC already cleared it on the input path; the click path
            // never did).
            case "nav.close", "nav.pause", "nav.continue", "nav.inventory",
                 "nav.crafting", "nav.armor", "nav.character", "nav.characterSelect",
                 "nav.controls", "nav.codex", "nav.graphics", "nav.display", "nav.camera",
                 "nav.audio", "nav.sim", "nav.mainMenu" -> {
                if ("machine".equals(Ui.current())
                    && s.state() != null && s.state().machineOpen) {
                    s.state().machineOpen = false;
                    MachineScreens.close();
                }
                switch (action) {
                    case "nav.close" -> Ui.pop();
                    case "nav.pause" -> Ui.show("pause");
                    case "nav.continue" -> Ui.close();
                    case "nav.inventory" -> Ui.show("inventory");
                    case "nav.crafting" -> Ui.show("crafting");
                    case "nav.armor" -> Ui.show("armor");
                    case "nav.character" -> Ui.show("character");
                    case "nav.characterSelect" -> Ui.show("character_select");
                    case "nav.controls" -> Ui.show("controls");
                    case "nav.codex" -> Ui.show("codex");
                    case "nav.graphics" -> Ui.show("graphics");
                    case "nav.display" -> Ui.show("display");
                    case "nav.camera" -> Ui.show("camera");
                    case "nav.audio" -> Ui.show("audio");
                    case "nav.sim" -> Ui.show("sim");
                    default -> {
                        int n = s.saveNow();
                        if (n > 0) {
                            s.toast("WORLD SAVED (" + n + " CHUNKS)");
                        }
                        Ui.show("main_menu");
                    }
                }
            }

            // ---- pause
            case "pause.new" -> {
                // destructive action law: confirm first, save before execute
                KitDocument.MODEL.set("confirm.title", "START A NEW WORLD?");
                KitDocument.MODEL.set("confirm.body",
                    "THE CURRENT WORLD IS SAVED FIRST, THEN A FRESH SEED IS "
                        + "GENERATED. THE OLD SEED KEEPS ITS SAVE IN THE DATABASE "
                        + "- NOTHING IS OVERWRITTEN SILENTLY.");
                KitDocument.MODEL.set("confirm.isGeneric", true);
                pendingConfirm = CONFIRM_NEW_WORLD;
                Ui.push("confirm");
            }
            case "pause.save" -> {
                int n = s.saveNow();
                s.toast(n > 0 ? "WORLD SAVED (" + n + " CHUNKS)" : "SAVE UNAVAILABLE");
                Ui.notify("SAVE", n > 0 ? n + " CHUNKS STORED" : "UNAVAILABLE");
            }
            case "pause.savequit" -> {
                int n = s.saveNow();
                Ui.notify("SAVE", n > 0 ? "SAVED" : "UNAVAILABLE");
                s.quit();
            }
            case "pause.diagnostics" -> {
                // W3: the F4 graph page reachable through the UI too - opens the
                // STATS page and closes the menu so the graphs are in view.
                if (s.openDiagnostics()) {
                    Ui.close();
                }
            }
            case "pause.quit" -> s.quit();

            // ---- inventory (hotbar itemIndex 0-8 => slots 0-8;
            //      pack itemIndex => row.slotIndex (S3 filter-safe; falls back
            //      to the identity 9+i layout when the model has no rows);
            //      distinct actions)
            case "charsel.pick" -> {
                // R35: a registry card click -> the authoritative CharacterRigs
                // row (same writer as the debug C-key; Settings atomic save).
                if (bf.gfx.CharacterRigs.select(itemIndex)) {
                    bf.gfx.CharacterRigs.Entry e = bf.gfx.CharacterRigs.selectedEntry();
                    s.toast("OPERATIVE: " + e.name());
                }
            }
            case "charsel.confirm" -> {
                // R35: DEPLOY - the selection is already persisted by the card
                // click; confirm returns to the field.
                Ui.pop();
            }
            case "inv.hotbarSlot" -> {
                invSelected = itemIndex;
                clickInvSlot(itemIndex, button, mods);
            }
            case "inv.packSlot" -> {
                int slot = packSlotIndex(itemIndex);
                invSelected = slot;
                clickInvSlot(slot, button, mods);
            }
            // ---- S3: the CATEGORY CHIP row
            case "inv.cat.all" -> invCat = "all";
            case "inv.cat.resources" -> invCat = "resources";
            case "inv.cat.tools" -> invCat = "tools";
            case "inv.cat.circuitry" -> invCat = "circuitry";
            case "inv.cat.schematics" -> invCat = "schematics";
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
                            if (Ui.heldStack() == null || Ui.heldStack().isEmpty()) {
                                Ui.setHeld(give, -1);
                            } else {
                                int rem = s.inventory().add(give.itemId, give.count);
                                if (rem > 0) s.toast("INVENTORY FULL");
                            }
                        }
                    }
                }
            }
            case "inv.equipHeld" -> {
                // STRATA-1.0.1 UI FIX (equipment flow): the EQUIP action now
                // works from BOTH the cursor AND the selection. The old
                // handler only recognized a picked-up cursor stack - a player
                // who SELECTED an armor piece in the pack/hotbar and clicked
                // [ EQUIP TO RIG ] got "CANNOT EQUIP" (armor page and pack
                // felt like two disconnected worlds). Selection now runs the
                // AUTHORITATIVE equipFromPack (ownership + slot swap + the
                // previously worn piece returns to the pack). The held path
                // also stops discarding the whole stack: exactly ONE piece is
                // consumed from the cursor stack.
                ItemStack held = Ui.heldStack();
                if (held != null && !held.isEmpty()) {
                    // STRATA-1.0.1 (lossless swap): free the target slot FIRST
                    // (the previously worn piece returns to the pack) - a bare
                    // equipPiece would silently overwrite it.
                    var piece = bf.game.ArmorRegistry.pieceFor(held.itemId);
                    int slotIdx = piece != null && !piece.broken
                        ? bf.item.Equipment.slotIndexFor(piece.slot) : -1;
                    boolean slotFree = slotIdx >= 0
                        && (s.equipment().slot(slotIdx) == 0 || s.unequipPiece(slotIdx) > 0);
                    if (slotFree && s.equipPiece(held.itemId)) {
                        held.count--;
                        if (held.count <= 0) Ui.setHeld(null, -1);
                        s.toast("ARMOR EQUIPPED");
                    } else if (!slotFree) {
                        s.toast("CARGO PACK FULL - CLEAR A SLOT TO SWAP");
                    } else {
                        s.toast("CANNOT EQUIP (NOT A VALID PIECE, BROKEN, OR ALREADY WORN)");
                    }
                } else if (invSelected >= 0 && invSelected < PlayerInventory.SIZE
                    && !s.inventory().get(invSelected).isEmpty()) {
                    ItemStack st = s.inventory().get(invSelected);
                    int rc = s.equipFromPack(st.itemId);
                    if (rc == 1) {
                        s.toast("EQUIPPED: " + nameOf(st.itemId));
                    } else if (rc == -1) {
                        s.toast("CARGO PACK FULL - SWAP REVERTED");
                    } else {
                        s.toast("CANNOT EQUIP (NOT A VALID PIECE, BROKEN, OR ALREADY WORN)");
                    }
                } else {
                    s.toast("SELECT OR HOLD AN ARMOR PIECE TO EQUIP");
                }
            }
            case "inv.dropHeld" -> {
                ItemStack held = Ui.heldStack();
                if (held != null && !held.isEmpty()) {
                    s.dropStack(held);
                    Ui.setHeld(null, -1);
                }
            }
            // ---- S3: CALIBRATE AT LATHE - the same authoritative
            // Enhancement.enhance op the lathe panel runs (catalyst consume
            // + grid tier), driven from the SELECTED stack.
            case "inv.calibrate" -> {
                calibrateSelected(s);
            }
            // ---- S3: SALVAGE FOR SCRAP - reverse recipe lookup, lossy refund
            case "inv.salvage" -> {
                salvageSelected(s);
            }
            // ---- R31 (R31_DESIGN_INVENTORY_UI.md section 5): SORT PACK -
            // consolidate + order the pack slots 9..44 through the
            // AUTHORITATIVE sortPack (hotbar untouched, counts preserved).
            case "inv.sort" -> {
                int merges = s.inventory().sortPack();
                if (merges > 0) {
                    s.toast("PACK SORTED - " + merges + " STACKS CONSOLIDATED");
                    Ui.notify("SORT", merges + " STACKS MERGED");
                } else {
                    s.toast("PACK SORTED");
                }
            }
            // ---- R31 (R31_DESIGN_INVENTORY_UI.md section 6): number keys
            // 1-9 place the cursor-held stack on hotbar slot N-1
            // (empty -> place; same id -> merge; different -> swap).
            case "inv.hk.1", "inv.hk.2", "inv.hk.3", "inv.hk.4", "inv.hk.5",
                 "inv.hk.6", "inv.hk.7", "inv.hk.8", "inv.hk.9" -> {
                int hotbarSlot = action.charAt(action.length() - 1) - '1';
                placeHeldOnHotbar(s, hotbarSlot);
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
                        Ui.notify("CRAFT", locked);
                    } else if (Crafting.craft(s.inventory(), r)) {
                        s.toast("CRAFTED " + nameOf(r.outId) + (r.outCount > 1 ? " x" + r.outCount : ""));
                        Ui.notify("CRAFTED", nameOf(r.outId));
                    } else {
                        s.toast("INVENTORY FULL - CLEAR SPACE TO CRAFT");
                        Ui.notify("CRAFT", "INVENTORY FULL");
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
            case "armor.slotClick" -> {
                // W2: clicking a doll slot opens the FITTING PICKER
                if (itemIndex >= 0 && itemIndex < 4) {
                    armorPickerSlot = itemIndex;
                    armorPickerSel = 0;
                }
            }
            case "armor.pickSelect" -> {
                // W2: select a candidate from the picker list (itemIndex -> row)
                List<?> picker = (List<?>) KitDocument.MODEL.get("armor.picker");
                if (picker != null && itemIndex >= 0 && itemIndex < picker.size()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) picker.get(itemIndex);
                    Number icon = (Number) m.get("icon");
                    if (icon != null) {
                        armorPickerSel = icon.intValue();
                    }
                }
            }
            case "armor.equipSelected" -> {
                // W2: the authoritative equip (ownership + swap + mirrors)
                if (armorPickerSel > 0 && svcRef != null) {
                    int rc = svcRef.equipFromPack(armorPickerSel);
                    if (rc == 1) {
                        svcRef.toast("EQUIPPED: " + nameOf(armorPickerSel));
                        armorPickerSel = 0;
                    } else if (rc == -1) {
                        svcRef.toast("CARGO PACK FULL - SWAP REVERTED");
                    } else {
                        svcRef.toast("CANNOT EQUIP (NOT IN THE PACK OR BROKEN)");
                    }
                }
            }
            case "armor.unequipSlot" -> {
                // W2: explicit UNEQUIP for the slot being fitted
                if (armorPickerSlot >= 0 && svcRef != null) {
                    int removed = svcRef.unequipPiece(armorPickerSlot);
                    svcRef.toast(removed > 0
                        ? "UNEQUIPPED: " + nameOf(removed) + " - RETURNED TO THE PACK"
                        : "SLOT ALREADY EMPTY");
                    if (removed > 0) armorPickerSel = 0;
                }
            }
            case "armor.pickerClose" -> {
                armorPickerSlot = -1;
                armorPickerSel = 0;
                // R29 FIX (stale COMPARE card): bindArmor early-returns while
                // the picker is closed, so the cmp.* fields kept showing the
                // last candidate forever. The card keys on cmpName != '' -
                // clearing it hides the card until the next real compare.
                KitDocument.MODEL.set("armor.cmpName", "");
            }
            case "armor.unequip" -> {
                int removed = s.unequipPiece(itemIndex);
                if (removed > 0) {
                    s.toast("UNEQUIPPED TO PACK");
                } else {
                    s.toast("PACK FULL OR EMPTY SLOT");
                }
            }
            case "armor.equipHeld" -> {
                // STRATA-1.0.1 UI FIX (equipment flow): mirror of inv.equipHeld
                // - consume exactly ONE piece from the cursor stack (the old
                // path threw the whole stack away after equipping) and point
                // empty-cursor clicks at the FITTING picker (the slot flow).
                ItemStack held = Ui.heldStack();
                if (held != null && !held.isEmpty()) {
                    // STRATA-1.0.1 (lossless swap, mirrors inv.equipHeld): free
                    // the target slot FIRST, then consume exactly ONE piece
                    // from the cursor stack.
                    var piece = bf.game.ArmorRegistry.pieceFor(held.itemId);
                    int slotIdx = piece != null && !piece.broken
                        ? bf.item.Equipment.slotIndexFor(piece.slot) : -1;
                    boolean slotFree = slotIdx >= 0
                        && (s.equipment().slot(slotIdx) == 0 || s.unequipPiece(slotIdx) > 0);
                    if (slotFree && s.equipPiece(held.itemId)) {
                        held.count--;
                        if (held.count <= 0) Ui.setHeld(null, -1);
                        s.toast("ARMOR EQUIPPED");
                    } else if (!slotFree) {
                        s.toast("CARGO PACK FULL - CLEAR A SLOT TO SWAP");
                    } else {
                        s.toast("NOT AN EQUIPPABLE PIECE");
                    }
                } else {
                    s.toast("HOLD A PIECE, OR CLICK A RIG SLOT TO FIT FROM THE PACK");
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
            // R18 W1: re-run the Fedora Ctrl+Space guard on demand and
            // report the honest status (never throws, degrades to a notice).
            case "kb.imefix" -> {
                if (bf.util.LinuxIme.uiFixNow()) {
                    s.toast(bf.util.LinuxIme.status() == bf.util.LinuxIme.CLEAN
                        ? "NO CONFLICTING DESKTOP BINDING FOUND" : "CTRL+SPACE GUARD APPLIED");
                } else {
                    s.toast("GUARD N/A OR FAILED - SEE CONSOLE FOR THE MANUAL ONE-LINER");
                }
            }

            // ---- codex
            case "codex.topic" -> codexTopic = Math.max(0, itemIndex);

            // ---- settings apply/revert/reset
            case "set.apply" -> {
                List<String> failures = bf.gfx.SettingsRegistry.apply();
                if (failures.isEmpty()) {
                    s.toast("SETTINGS APPLIED");
                    Ui.notify("SETTINGS", "APPLIED");
                } else {
                    s.toast("APPLY FAILED: " + failures.get(0) + " (ROLLED BACK)");
                    Ui.notify("SETTINGS", "FAILED: " + failures.get(0));
                }
                // R25: the display-mode family (window mode / resolution /
                // refresh / monitor) is deliberately excluded from the plain
                // apply (SettingsRegistry.apply SKIPS it) - it owns the
                // 12-second confirmation transaction. Previously there was
                // NO path from these rows to the transaction at all, so the
                // operator's fullscreen/resolution/refresh changes silently
                // did nothing. Now APPLY offers the transaction whenever the
                // family carries staged changes.
                if (bf.gfx.SettingsRegistry.displayFamilyPendingChanges()) {
                    Ui.beginDisplayConfirm();
                    s.toast("DISPLAY MODE CANDIDATE LIVE - KEEP OR REVERT WITHIN 12S");
                }
            }
            case "set.applyDisplay" -> Ui.beginDisplayConfirm();
            case "gpu.restartNow" -> {
                // R14B P0: relaunch with the GPU-mode environment injected -
                // gpuRestart() saves the world first, so nothing is lost.
                if (!s.gpuRestart()) {
                    s.toast("RESTART FAILED - CLOSE AND RELAUNCH MANUALLY");
                    Ui.notify("GPU", "RESTART FAILED");
                }
            }
            case "set.revert" -> {
                bf.gfx.SettingsRegistry.revert();
                s.toast("STAGED CHANGES DISCARDED");
            }
            case "set.reset" -> {
                bf.gfx.SettingsRegistry.resetCategory(Ui.current() + ".");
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
                    Ui.notify("AUDIO TEST", "UI + SFX + AMBIENT DISPATCHED");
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
            case "confirm.keep" -> Ui.finishDisplayConfirm(true);
            case "confirm.revert" -> Ui.finishDisplayConfirm(false);
            // ---- generic confirm (handoff section 5 + 6: destructive
            //      actions need confirm + data safety)
            case "confirm.yes" -> {
                int kind = pendingConfirm;
                pendingConfirm = CONFIRM_NONE;
                KitDocument.MODEL.set("confirm.isGeneric", false);
                Ui.pop(); // close the dialog BEFORE the world swap
                if (kind == CONFIRM_NEW_WORLD) {
                    // HARD REQUIREMENT: save before any destructive action
                    int n = s.saveNow();
                    if (n > 0) {
                        s.toast("WORLD SAVED (" + n + " CHUNKS) - GENERATING NEW SEED");
                    }
                    s.regenerate(System.currentTimeMillis());
                    Ui.notify("NEW WORLD", "OLD SEED ARCHIVED IN THE SAVE DATABASE");
                }
            }
            case "confirm.no" -> {
                pendingConfirm = CONFIRM_NONE;
                KitDocument.MODEL.set("confirm.isGeneric", false);
                Ui.pop();
            }

            default -> {
            }
        }
    }

    /** staged slider/option/toggle rows: stage + live-safe apply (B4).
     *  Display mode/resolution/monitor rows NEVER live-apply (confirm flow). */
    // ===================================================== R22 RMLUI ADAPTERS
    /** The registry-driven settings rows for one tab, as MODEL list maps (the
     *  RmlUi host packs these into its row lists; the Kit host keeps its own
     *  KitElement rows built from the same SettingsRegistry truth). */
    private static void pushSettingRowsToModel(String tab) {
        String q = settingsSearch.toLowerCase(Locale.ROOT).trim();
        String prefix = tab + ".";
        List<Map<String, Object>> out = new ArrayList<>();
        int total = 0;
        for (bf.gfx.SettingsRegistry.Setting st : bf.gfx.SettingsRegistry.all()) {
            if (!st.id.startsWith(prefix)) continue;
            total++;
            if (!settingMatchesSearch(st, q)) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", st.id);
            m.put("label", st.label + (st.restartRequired ? " *" : ""));
            m.put("help", st.help == null ? "" : st.help);
            m.put("type", st.type.name());
            m.put("valueText", st.type == bf.gfx.SettingsRegistry.Type.NUMBER
                ? fmtNum(((Number) st.pending).doubleValue()) : String.valueOf(st.pending));
            m.put("restart", st.restartRequired);
            double pendingNum = 0;
            if (st.pending instanceof Number nV) {
                pendingNum = nV.doubleValue();
            } else if (Boolean.TRUE.equals(st.pending)) {
                pendingNum = 1;
            }
            m.put("value", st.type == bf.gfx.SettingsRegistry.Type.BOOL
                ? (Boolean.TRUE.equals(st.pending) ? 1 : 0)
                : pendingNum);
            m.put("min", st.min instanceof Number nMin ? nMin.doubleValue() : 0);
            m.put("max", st.max instanceof Number nMax ? nMax.doubleValue() : 0);
            m.put("step", st.step); // R25: the row's real step (was hardcoded 1)
            m.put("selected", st.type == bf.gfx.SettingsRegistry.Type.OPTION
                ? Math.max(0, st.options.indexOf(String.valueOf(st.pending))) : -1);
            if (st.options != null && !st.options.isEmpty()) {
                m.put("options", new ArrayList<>(st.options));
            }
            out.add(m);
        }
        KitDocument.MODEL.set("set." + tab + ".rows", out);
        KitDocument.MODEL.set("set." + tab + ".note", q.isEmpty()
            ? out.size() + " REGISTERED SETTINGS (SCHEMA " + bf.gfx.SettingsRegistry.SCHEMA_VERSION + ")"
            : out.size() + "/" + total + " SETTINGS MATCH \"" + settingsSearch.toUpperCase(Locale.ROOT) + "\"");
    }

    /** Public item-name resolver (the RmlUi held-ghost label). */
    public static String itemName(int itemId) {
        return nameOf(itemId);
    }

    /**
     * R22: the explicit-value settings action - the same staging law as
     * onSettingAction, but the new control value comes from the RmlUi event
     * (toggle flip / option label / slider value) instead of a KitElement.
     * ONE source of truth for the staging side effects.
     */
    public static void onSettingValue(String settingId, Class<?> type, Object rawValue) {
        bf.gfx.SettingsRegistry.Setting st = bf.gfx.SettingsRegistry.byId(settingId);
        if (st == null) return;
        Object v = switch (st.type) {
            case BOOL -> Boolean.TRUE.equals(st.pending) ? Boolean.FALSE : Boolean.TRUE;
            case NUMBER -> {
                double d = rawValue instanceof Number n ? n.doubleValue() : 0;
                // R25: quantize to the row's own step grid (was Math.round on
                // EVERY slider - exposure/tpDistance/tpShoulder could never
                // hold fractional values, and any slider dragged to 0.49
                // snapped to 0). The step is registry truth, not a guess.
                yield st.snapToStep(d);
            }
            case OPTION -> rawValue == null ? null : String.valueOf(rawValue);
            default -> null;
        };
        if (v == null) return;
        stageSetting(settingId, v);
    }

    /** the shared staging tail of onSettingAction / onSettingValue. */
    private static void stageSetting(String settingId, Object v) {
        // STRATA-1.0.1: picking LOW/MEDIUM/HIGH/ULTRA stages the WHOLE coherent
        // preset; picking CUSTOM stages nothing (it is a display state).
        if ("graphics.qualityTier".equals(settingId)) {
            if ("custom".equals(v)) {
                bf.gfx.SettingsRegistry.stage("graphics.qualityTier",
                    bf.gfx.SettingsRegistry.detectStagedPreset());
                return;
            }
            bf.gfx.SettingsRegistry.stagePreset(String.valueOf(v));
            bf.gfx.SettingsRegistry.apply();
            return;
        }
        if (bf.gfx.SettingsRegistry.stage(settingId, v)) {
            if (settingId.startsWith("graphics.")) {
                bf.gfx.SettingsRegistry.stage("graphics.qualityTier",
                    bf.gfx.SettingsRegistry.detectStagedPreset());
            }
            boolean displayModeChange = settingId.startsWith("display.mode")
                || settingId.startsWith("display.resolution")
                || settingId.startsWith("display.refresh")
                || settingId.startsWith("display.monitor");
            if (!displayModeChange) {
                bf.gfx.SettingsRegistry.apply(); // live-safe: rolls back on failure
            }
        } else if (svcRef != null) {
            svcRef.toast("INVALID VALUE: " + bf.gfx.SettingsRegistry.byId(settingId).lastError);
        }
    }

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
        stageSetting(settingId, v);
    }

    // ---- search state (textinput release path writes here) --------------------
    public static void setInvSearch(String q) {
        invSearch = q == null ? "" : q;
    }

    public static void setCraftSearch(String q) {
        craftSearch = q == null ? "" : q;
    }
}
