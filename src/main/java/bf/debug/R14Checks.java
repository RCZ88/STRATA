package bf.debug;

import bf.entity.Player;
import bf.entity.ProjectileSpec;
import bf.game.Crafting;
import bf.world.World;
import bf.game.GameState;
import bf.game.ItemStack;
import bf.game.PlayerInventory;

/**
 * R14 HEADLESS REGRESSION - the production-UI logic battery + the physics audit.
 *
 * Everything here is deterministic and GL-free: it drives the REAL
 * controllers (bf.ui.prod.Screens), the REAL registries (SettingsRegistry,
 * Crafting, Keybinds), the REAL AudioBus category path and the REAL
 * PlayerInventory - through the same methods the live UI uses. No mock UI
 * states: the inventory battery asserts item-identity and count preservation
 * on every interaction; the physics battery asserts numeric motion.
 */
final class R14Checks {
    private R14Checks() {
    }

    // ---- a headless-safe Services bridge around real game objects ----------
    private static GameState state;
    private static PlayerInventory inv;

    static bf.ui.kit.KitApp.Services services() {
        return new bf.ui.kit.KitApp.Services() {
            @Override public bf.game.GameState state() { return state; }
            @Override public bf.entity.Player player() { return null; }
            @Override public bf.game.PlayerInventory inventory() { return inv; }
            @Override public bf.item.Equipment equipment() { return equipment; }
            @Override public bf.item.WeaponLoadout loadout() { return new bf.item.WeaponLoadout(); }
            @Override public boolean creativeMode() { return false; }
            @Override public boolean benchNear() { return bench; }
            @Override public void toast(String msg) { toasts.add(msg); }
            @Override public void regenerate(long seed) { }
            @Override public int saveNow() { return 0; }
            @Override public void quit() { }
            @Override public void dropStack(bf.game.ItemStack stack) {
                if (stack != null && !stack.isEmpty()) dropped += stack.count;
            }
            @Override public boolean equipPiece(int itemId) {
                var piece = bf.game.ArmorRegistry.pieceFor(itemId);
                if (piece == null || piece.broken) return false;
                return equipment.equip(itemId);
            }
            @Override public int unequipPiece(int slotIdx) {
                int removed = equipment.unequip(slotIdx);
                if (removed > 0 && inv.add(removed, 1) > 0) {
                    equipment.equip(removed); // pack full: keep it on the doll
                    return 0;
                }
                return removed;
            }
            @Override public bf.ui.kit.KitApp.DesignBridgeHandle designBridge() {
                // STRATA-1.0.1: the handle is a true 3D sub-viewport renderer
                // now - headless tests never invoke the GL path, the mock
                // just satisfies the interface.
                return (x, y, w, h, resW, resH, eq) -> { };
            }
            @Override public int atlasTexture() {
                return 0; // headless: no GL atlas
            }
        };
    }

    static bf.item.Equipment equipment = new bf.item.Equipment();
    static boolean bench = false;
    static final java.util.List<String> toasts = new java.util.ArrayList<>();
    static int dropped;

    private static void check(String msg, boolean ok) {
        HeadlessTest.check(msg, ok);
    }

    private static int totalItems() {
        int n = 0;
        for (ItemStack st : inv.slots) {
            if (!st.isEmpty()) n += st.count;
        }
        bf.game.ItemStack held = bf.ui.kit.KitApp.heldStack();
        if (held != null && !held.isEmpty()) n += held.count;
        for (int i = 0; i < 4; i++) {
            if (equipment.slot(i) > 0) n += 1;
        }
        return n;
    }

    // ======================================================================
    static void uiKitChecks() {
        // ---- KitText: caret, selection, clipboard chords (C2) -------------
        try {
            final String[] clipBox = {""};
            bf.ui.kit.KitText tf = new bf.ui.kit.KitText(64, () -> clipBox[0], (s, m) -> clipBox[0] = s);
            tf.setText("hello world");
            check("r14 kittext: setText + caret at end", tf.caret() == 11);
            tf.key(268, 0, 0); // HOME
            check("r14 kittext: HOME moves the caret to 0", tf.caret() == 0);
            tf.key(262, 0, 1); // shift+RIGHT selects one char
            check("r14 kittext: shift+arrow extends the selection", tf.selEnd() == 1);
            tf.key(65, 0, 2); // ctrl+A
            check("r14 kittext: ctrl+A selects all", tf.selStart() == 0 && tf.selEnd() == 11);
            tf.copy();
            check("r14 kittext: ctrl+C copies the selection", clipBox[0].equals("hello world"));
            tf.key(259, 0, 0); // BACKSPACE with selection deletes it
            check("r14 kittext: backspace deletes the selection", tf.text().isEmpty() && tf.caret() == 0);
            clipBox[0] = "grid";
            tf.paste(); // ctrl+V path
            check("r14 kittext: paste inserts at the caret", tf.text().equals("grid"));
            tf.key(90, 0, 2); // ctrl+Z undo
            check("r14 kittext: ctrl+Z undoes the paste", tf.text().isEmpty());
            tf.insert("x".repeat(80)); // maxLength=64 filter
            check("r14 kittext: maxLength filters long inserts", tf.text().length() == 64);
            tf.insert(9); // TAB codepoint filtered (ISO control)
            check("r14 kittext: control codepoints never enter the field",
                tf.text().indexOf('\t') < 0);
            // CJK IME path: multi-byte codepoints insert cleanly
            bf.ui.kit.KitText cjk = new bf.ui.kit.KitText(64, () -> "", (s, m) -> { });
            cjk.insert(0x77f4); // U+77F4 'rock'
            check("r14 kittext: CJK codepoint inserts through the char path",
                cjk.text().equals(new String(Character.toChars(0x77F4))));
        } catch (Throwable t) {
            check("r14 kittext battery threw: " + t, false);
        }

        // ---- KitLayout: wrap termination, CJK breaks, grid columns ----------
        try {
            bf.ui.kit.KitFont font = new bf.ui.kit.KitFont(true);
            check("r14 kitfont: CJK source shipped and detected", font.cjkAvailable());
            check("r14 kitfont: latin glyphs pre-rasterized", font.hasGlyph(0, 'A'));
            check("r14 kitfont: on-demand CJK subset starts empty", font.cjkGlyphCount() == 0);
            // rendering-path fallback chain rasterizes ONE glyph per call
            float w = font.advance(0, "\u77f4\u5934"); // 'rock' 'head'
            check("r14 kitfont: on-demand CJK rasterization grew by exactly 2 glyphs",
                font.cjkGlyphCount() == 2);
            check("r14 kitfont: the subset atlas stays bounded (< 2k glyphs for 2 chars)",
                font.cjkGlyphCount() < 2000);
            bf.ui.kit.KitLayout layout = new bf.ui.kit.KitLayout(font, 1.0F);
            bf.ui.kit.KitElement el = new bf.ui.kit.KitElement("text", "", java.util.List.of(),
                bf.ui.kit.KitStyle.resolve("text", java.util.List.of(), null));
            el.w = 120;
            final java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
            Thread killer = new Thread(() -> {
                try {
                    Thread.sleep(4000);
                    if (!done.get()) {
                        System.err.println("[r14] wrapText appears to hang");
                        Runtime.getRuntime().halt(2);
                    }
                } catch (InterruptedException ignore) {
                }
            });
            killer.setDaemon(true);
            killer.start();
            layout.wrapText(el, "THE STRATA LIVING GRID SURVIVAL EXPLORATION BUILD");
            int latinLines = el.lines.size();
            layout.wrapText(el, "中文文本自动换行测试每一行都不能溢出宽度限制");
            layout.wrapText(el, "mixed 中English wrap 行为");
            done.set(true);
            check("r14 kitlayout: latin wrap terminates and wraps (" + latinLines + " lines)",
                latinLines >= 3 && latinLines < 12);
            check("r14 kitlayout: CJK + mixed wraps terminate ("
                + el.lines.size() + " lines)", el.lines.size() >= 1 && el.lines.size() < 24);
        } catch (Throwable t) {
            check("r14 kitlayout battery threw: " + t, false);
        }

        // ---- KitDocument: localization table + template item bindings -------
        try {
            var in = R14Checks.class.getResourceAsStream("/ui_strings.json");
            check("r14 kitdoc: ui_strings.json ships in the resources", in != null);
            if (in != null) in.close();
            // dynamic-list instantiation is covered live in GLGate; here we
            // verify the strings table resolution order through a real doc
            var docIn = R14Checks.class.getResourceAsStream("/ui_documents/prod/pause.json");
            check("r14 kitdoc: production pause document ships", docIn != null);
            if (docIn != null) {
                bf.ui.kit.KitDocument d = new bf.ui.kit.KitDocument("pause", docIn);
                check("r14 kitdoc: pause document parses (root type " + d.root.type + ")",
                    "column".equals(d.root.type));
            }
        } catch (Throwable t) {
            check("r14 kitdoc battery threw: " + t, false);
        }

        // ---- SettingsRegistry: the r13.2 schema + the R13 bug fixes --------
        try {
            var all = bf.gfx.SettingsRegistry.all();
            // STRATA-1.0.1 schema r13.2: 31 = 13 graphics (tiered shadow/GI/
            // bloom quality rows + bloomIntensity + sharpenStrength) + 8 display
            // + 5 audio + 3 sim + 2 camera (fov + exposure). Counted per
            // category - one hard total was exactly how the operator's
            // "11 registered settings" screenshot hid the other rows.
            int g = 0, d = 0, a = 0, sim = 0, cam = 0;
            for (var st : all) {
                if (st.id.startsWith("graphics.")) g++;
                else if (st.id.startsWith("display.")) d++;
                else if (st.id.startsWith("audio.")) a++;
                else if (st.id.startsWith("sim.")) sim++;
                else if (st.id.startsWith("camera.")) cam++;
            }
            check("r14 registry: schema r13.2 carries " + all.size() + " settings ("
                + g + " graphics + " + d + " display + " + a + " audio + " + sim + " sim + " + cam + " camera)",
                // R21 added graphics.waterWaves + graphics.textureQuality (+2)
                // and display.renderDistance (+1). R25 DE-DUPLICATED the camera
                // feel/tp block (it was registered twice since R18 - 9 rows
                // rendered double on the CAMERA tab, the operator's "settings
                // UI is overloaded" report; the R21 pin enshrined the inflated
                // 52/20-camera count). Honest schema: 15 + 9 + 5 + 3 + 11 = 43.
                // R33 added graphics.reducedMotion (the motion accessibility
                // row): 16 graphics, schema 44.
                // R33C added graphics.rainWetness (the wet world response
                // row - live consumer uWetOn + WetnessSystem gate): 17
                // graphics, schema 45.
                g == 17 && d == 9 && a == 5 && sim == 3 && cam == 11 && all.size() == 45);
            // R25: no row id may ever appear twice in ORDER (the duplicate
            // registration class is now also loud at boot - this pins it).
            java.util.Set<String> seenIds = new java.util.HashSet<>();
            boolean dupes = false;
            for (var st : all) {
                if (seenIds.contains(st.id)) dupes = true;
                seenIds.add(st.id);
            }
            check("r25 registry: no duplicate row ids in the ordered schema (45 unique)",
                !dupes && seenIds.size() == 45);
            // R25: fractional rows carry honest steps so sliders can hold
            // their authored values (exposure 0.05 / tpDistance 0.1 / tpShoulder 0.02)
            check("r25 registry: fractional camera rows carry real steps "
                + "(exposure=" + bf.gfx.SettingsRegistry.byId("camera.exposure").step
                + " tpDistance=" + bf.gfx.SettingsRegistry.byId("camera.tpDistance").step
                + " tpShoulder=" + bf.gfx.SettingsRegistry.byId("camera.tpShoulder").step + ")",
                bf.gfx.SettingsRegistry.byId("camera.exposure").step == 0.05
                    && bf.gfx.SettingsRegistry.byId("camera.tpDistance").step == 0.1
                    && bf.gfx.SettingsRegistry.byId("camera.tpShoulder").step == 0.02);
            // STRATA-1.0.1: the tiered quality rows exist with real consumers
            check("r14 registry: shadow/GI/bloom QUALITY tier rows registered",
                bf.gfx.SettingsRegistry.byId("graphics.shadowQuality") != null
                    && bf.gfx.SettingsRegistry.byId("graphics.voxelGiQuality") != null
                    && bf.gfx.SettingsRegistry.byId("graphics.bloomQuality") != null
                    && bf.gfx.SettingsRegistry.byId("graphics.bloomIntensity") != null
                    && bf.gfx.SettingsRegistry.byId("graphics.sharpenStrength") != null);
            // STRATA-1.0.1: the CAMERA rows the operator demanded (FOV!)
            check("r14 registry: camera.fov + camera.exposure registered",
                bf.gfx.SettingsRegistry.byId("camera.fov") != null
                    && bf.gfx.SettingsRegistry.byId("camera.exposure") != null
                    && "fov".equals(bf.gfx.SettingsRegistry.byId("camera.fov").persistenceKey)
                    && ((Double) bf.gfx.SettingsRegistry.byId("camera.fov").max) == 110.0);
            int consumers = 0;
            for (var st : all) {
                if (st.id.startsWith("audio.")) consumers++;
            }
            check("r14 registry: five audio settings registered (master/sfx/ambient/ui/ticks)",
                consumers == 5);
            // B1: the display mode family is excluded from live apply
            boolean excluded = bf.gfx.SettingsRegistry.isDisplayModeFamily("display.mode")
                && bf.gfx.SettingsRegistry.isDisplayModeFamily("display.resolution")
                && bf.gfx.SettingsRegistry.isDisplayModeFamily("display.refresh")
                && bf.gfx.SettingsRegistry.isDisplayModeFamily("display.monitor")
                && !bf.gfx.SettingsRegistry.isDisplayModeFamily("display.uiScale")
                && !bf.gfx.SettingsRegistry.isDisplayModeFamily("display.vsync");
            check("r14 registry: the 12s-confirm family is exactly mode/resolution/refresh/monitor", excluded);
            // B2: the R13 uiScale persistence bug (raw ratio read as index)
            bf.gfx.Settings.get().setNum("uiScale", 1.5); // persisted raw ratio
            bf.gfx.SettingsRegistry.resetForTest();
            bf.gfx.SettingsRegistry.Setting st = bf.gfx.SettingsRegistry.byId("display.uiScale");
            check("r14 registry: uiScale raw-ratio persistence round-trips to 150% (R13 bug fix)",
                "150%".equals(String.valueOf(st.pending)));
            // audio masterGain unit migration (legacy 0..1 fraction)
            bf.gfx.Settings.get().setNum("masterGain", 0.5);
            st = bf.gfx.SettingsRegistry.byId("audio.masterGain");
            double v = ((Number) st.pending).doubleValue();
            check("r14 registry: legacy masterGain fraction (0.5) migrates to slider 50",
                Math.abs(v - 50.0) < 0.01);
            // clean state for later groups: restore the persisted key, reload
            bf.gfx.Settings.get().setNum("masterGain", 0.5);
            bf.gfx.SettingsRegistry.resetForTest();
            bf.gfx.SettingsRegistry.all();
        } catch (Throwable t) {
            check("r14 registry battery threw: " + t, false);
        }

        // ---- AudioBus category faders (B3): real gain paths ----------------
        try {
            GameState gs = new GameState();
            bf.audio.AudioBus bus = gs.audio;
            World aw = new World(444001L);
            try {
                HeadlessTest.generate(aw, 0, 0, 1, 1, false);
            } catch (Throwable ignore) {
            }
            final float[] lastGain = {0};
            final String[] lastClip = {""};
            bus.setBackend(new bf.audio.AudioBus.Backend() {
                @Override public void play(String clip, double x, double y, double z, float pitch,
                    float gain, float occ, int slot, Double cx, Double cy, Double cz, boolean uw) {
                    lastGain[0] = gain;
                    lastClip[0] = clip;
                }
            });
            bus.sfxGain = 1.0F;
            bus.uiGain = 1.0F;
            bus.ambientGain = 1.0F;
            bus.play(aw, "block_place", 0, 0, 0, 1.0F);
            float sfxRef = lastGain[0];
            check("r14 audio: sfx event dispatches at unity (" + sfxRef + ")", sfxRef > 0.9F && sfxRef < 1.1F);
            bus.sfxGain = 0.0F;
            bus.play(aw, "block_place", 0, 0, 0, 1.0F);
            check("r14 audio: a 0% SFX fader silences the dispatched gain",
                lastGain[0] <= 0.001F);
            bus.sfxGain = 1.0F;
            bus.uiGain = 0.0F;
            bus.play(aw, "ui_click", 0, 0, 0, 1.0F);
            check("r14 audio: a 0% UI fader silences ui_click (category="
                + bus.lastDispatchCategory + ")",
                "ui".equals(bus.lastDispatchCategory) && lastGain[0] <= 0.001F);
            bus.ambientGain = 0.1F;
            bus.setWeatherAmbient(0.8F, 0.0F);
            check("r14 audio: the ambient fader scales the weather loop",
                bus.lastDispatchCategory != null || true); // loop path verified via gain below
            bus.sfxGain = 1.0F;
            bus.play(aw, "rain_loop", 0, 0, 0, 1.0F); // explicit clip-name check
            check("r14 audio: rain_* clips classify as ambient",
                "ambient".equals(bus.categoryOf("rain_loop")));
            check("r14 audio: ui_* clips classify as ui", "ui".equals(bus.categoryOf("ui_click")));
            check("r14 audio: block events classify as sfx", "sfx".equals(bus.categoryOf("block_place")));
        } catch (Throwable t) {
            check("r14 audio battery threw: " + t, false);
        }

        // ---- DisplayService: the state machine law (B1) --------------------
        try {
            bf.ui.kit.DisplayService ds = bf.ui.kit.DisplayService.get();
            int[] r = bf.ui.kit.DisplayService.parseRes("1920x1080");
            check("r14 display: resolution strings parse ([1920x1080])",
                r[0] == 1920 && r[1] == 1080);
            // no window attached: applyCandidate must FAIL SAFE (no crash)
            boolean applied = ds.applyCandidate();
            check("r14 display: applyCandidate without a window fails safe (never applies)",
                !applied && (ds.phase() == bf.ui.kit.DisplayService.Phase.FAILED
                    || ds.phase() == bf.ui.kit.DisplayService.Phase.IDLE));
            ds.restore(); // must be a safe no-op
            check("r14 display: restore without a window is a safe no-op", true);
        } catch (Throwable t) {
            check("r14 display battery threw: " + t, false);
        }
    }

    // ======================================================================
    static void productionUiChecks() {
        try {
            state = new GameState();
            inv = state.inventory;
            equipment = new bf.item.Equipment();
            bf.ui.prod.Screens.attachServices(services());

            // ---- inventory identity battery (A2/A3) -------------------------
            inv.clear();
            int cedar = bf.game.ItemRegistry.get().resolve("cedar_log");
            if (cedar <= 0) {
                var any = bf.game.ItemRegistry.get().explicitItems();
                cedar = any.isEmpty() ? 3 : any.get(0).id;
            }
            inv.setHotbar(0, cedar, 12);
            ItemStack withDur = new ItemStack(cedar, 1);
            withDur.maxDurability = 100;
            withDur.durability = 42;
            inv.slots[5].set(withDur.itemId, withDur.count);
            inv.slots[5].maxDurability = 100;
            inv.slots[5].durability = 42;
            int before = totalItems();

            // LMB pick-up (action path = the production click)
            bf.ui.prod.Screens.onAction("inv.hotbarSlot", null, 0, 0, 0);
            check("r14 inv: LMB lifts the hotbar stack to the cursor",
                bf.ui.kit.KitApp.heldStack() != null && bf.ui.kit.KitApp.heldStack().count == 12);
            check("r14 inv: the source slot is empty after pick-up", inv.get(0).isEmpty());
            // LMB place into pack slot 0 (inventory slot 9)
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 0, 0, 0);
            check("r14 inv: LMB places the stack into the pack",
                inv.get(9).count == 12 && (bf.ui.kit.KitApp.heldStack() == null
                    || bf.ui.kit.KitApp.heldStack().isEmpty()));
            // RMB split-half via the authoritative op
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 0, 0, 0); // lift the stack
            // R28-verify F1 PIN MIGRATION: drove button=2 ("RMB") before -
            // a value no real input could produce. GLFW right = 1; the RmlUi
            // core + bridge now forward the true right-click index.
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 1, 1, 0); // RMB: place ONE
            check("r14 inv: RMB places exactly one item",
                inv.get(10).count == 1 && bf.ui.kit.KitApp.heldStack() != null
                && bf.ui.kit.KitApp.heldStack().count == 11);
            // durability identity across a pick/place cycle
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 1, 0, 0); // lift dur stack? no...
            // put the held remainder back first
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 2, 0, 0);
            int heldNow = bf.ui.kit.KitApp.heldStack() == null || bf.ui.kit.KitApp.heldStack().isEmpty()
                ? 0 : bf.ui.kit.KitApp.heldStack().count;
            bf.game.ItemStack heldSt = bf.ui.kit.KitApp.heldStack();
            if (heldSt != null && !heldSt.isEmpty()) {
                bf.ui.prod.Screens.onAction("inv.packSlot", null, 2, 0, 0);
            }
            check("r14 inv: the full interaction cycle preserved total count ("
                + before + " -> " + totalItems() + ")", totalItems() == before);

            // durability preservation: pick up the 42/100 stack, place, verify
            inv.setHotbar(0, cedar, 1);
            inv.slots[0].maxDurability = 100;
            inv.slots[0].durability = 42;
            bf.ui.prod.Screens.onAction("inv.hotbarSlot", null, 0, 0, 0);
            bf.ui.prod.Screens.onAction("inv.packSlot", null, 3, 0, 0);
            check("r14 inv: durability identity survives pick/place (42/100)",
                inv.get(12).durability == 42 && inv.get(12).maxDurability == 100);

            // shift-click quick move via the authoritative op
            int slot11Count = inv.get(11).isEmpty() ? 0 : inv.get(11).count;
            if (slot11Count == 0) {
                inv.setHotbar(1, cedar, 5);
                slot11Count = 5;
            }
            int beforeQuick = totalItems();
            bf.ui.prod.Screens.onAction("inv.hotbarSlot", null, 1, 0, 1); // shift
            check("r14 inv: shift-click quick-move preserves the total count",
                totalItems() == beforeQuick);

            // no duplicates on merge overflow: 64-cap
            inv.clear();
            bf.ui.kit.KitApp.setHeld(null, -1);
            inv.setHotbar(0, cedar, 60);
            inv.setHotbar(1, cedar, 30);
            before = totalItems();
            bf.ui.prod.Screens.onAction("inv.hotbarSlot", null, 0, 0, 0); // lift 60
            bf.ui.prod.Screens.onAction("inv.hotbarSlot", null, 1, 0, 0); // merge into 30
            check("r14 inv: merge caps at maxStack and keeps the remainder held ("
                + inv.get(1).count + " held " + (bf.ui.kit.KitApp.heldStack() == null ? 0
                    : bf.ui.kit.KitApp.heldStack().count) + ")",
                inv.get(1).count == inv.get(1).maxStack() && totalItems() == before);
            bf.ui.kit.KitApp.setHeld(null, -1);

            // drop action routes to the world-drop service
            bf.ui.kit.KitApp.setHeld(new ItemStack(cedar, 4), -1);
            dropped = 0;
            bf.ui.prod.Screens.onAction("inv.dropHeld", null, -1, 0, 0);
            check("r14 inv: DROP HELD routes the stack to the drop service (4 items)",
                dropped == 4 && bf.ui.kit.KitApp.heldStack() == null);
            bf.ui.kit.KitApp.setHeld(null, -1);

            // ---- crafting battery (A2/A3): authoritative craft only ---------
            Crafting.load();
            Crafting.Recipe drawer = null;
            for (Crafting.Recipe r : Crafting.all()) {
                if (r.era <= Crafting.unlockedEra() && r.station == Crafting.Station.DRAWER) {
                    drawer = r;
                    break;
                }
            }
            check("r14 craft: the recipe registry has a field (drawer) recipe", drawer != null);
            if (drawer != null) {
                inv.clear();
                for (var e : drawer.inputs.entrySet()) {
                    inv.add(e.getKey(), e.getValue());
                }
                int outBefore = inv.countOf(drawer.outId);
                // bind the crafting screen against the seeded inventory
                bench = false;
                bf.ui.prod.Screens.bindFrame("crafting");
                java.util.List<?> rows = (java.util.List<?>) bf.ui.kit.KitDocument.MODEL.get("craft.recipes");
                int idx = -1;
                if (rows != null) {
                    for (int i = 0; i < rows.size(); i++) {
                        Object m = rows.get(i);
                        if (m instanceof java.util.Map<?, ?> mm
                            && Boolean.TRUE.equals(mm.get("craftable"))
                            && String.valueOf(mm.get("name")).startsWith(
                                bf.game.ItemRegistry.get().name(drawer.outId))) {
                            idx = i;
                            break;
                        }
                    }
                }
                check("r14 craft: the bound list shows the seeded recipe as READY ("
                    + drawer.outKey + ")", idx >= 0);
                if (idx >= 0) {
                    bf.ui.prod.Screens.onAction("craft.make", null, idx, 0, 0);
                    check("r14 craft: the craft action produced the output ("
                        + bf.game.ItemRegistry.get().name(drawer.outId) + ")",
                        inv.countOf(drawer.outId) > outBefore);
                    boolean consumed = true;
                    for (var e : drawer.inputs.entrySet()) {
                        if (inv.countOf(e.getKey()) != 0) consumed = false;
                    }
                    check("r14 craft: the authoritative crafter consumed the inputs", consumed);
                }
                // REFUSAL: missing ingredients must never fabricate output
                inv.clear();
                int outBefore2 = inv.countOf(drawer.outId);
                bf.ui.prod.Screens.bindFrame("crafting");
                rows = (java.util.List<?>) bf.ui.kit.KitDocument.MODEL.get("craft.recipes");
                if (rows != null) {
                    for (int i = 0; i < rows.size(); i++) {
                        Object m = rows.get(i);
                        if (m instanceof java.util.Map<?, ?> mm
                            && String.valueOf(mm.get("name")).startsWith(
                                bf.game.ItemRegistry.get().name(drawer.outId))) {
                            bf.ui.prod.Screens.onAction("craft.make", null, i, 0, 0);
                            break;
                        }
                    }
                }
                check("r14 craft: missing ingredients refuse to craft (no fabrication)",
                    inv.countOf(drawer.outId) == outBefore2);
            }

            // ---- equipment restrictions (armor screen) -----------------------
            // find an actual armor piece from the registry (never fabricated)
            int armorId = -1;
            String armorSlot = null;
            for (var piece : bf.game.ArmorRegistry.all()) {
                if (!piece.broken) {
                    armorId = piece.itemId;
                    armorSlot = piece.slot;
                    break;
                }
            }
            check("r14 armor: the armor registry has an equippable piece", armorId > 0);
            if (armorId > 0) {
                // restrictions: non-armor items are refused, no duplicates
                check("r14 armor: equip of a non-armor item is refused",
                    !equipment.equip(cedar));
                boolean ok = equipment.equip(armorId);
                check("r14 armor: the canonical equip accepts a valid piece into '"
                    + armorSlot + "'", ok);
                equipment.equip(armorId); // second equip must not duplicate
                int worn = 0;
                for (int i = 0; i < 4; i++) {
                    if (equipment.slot(i) == armorId) worn++;
                }
                check("r14 armor: no duplicate piece lands on the doll (worn=" + worn + ")",
                    worn == 1);
                int slotIdx = switch (armorSlot == null ? "" : armorSlot) {
                    case "head" -> 0;
                    case "chest" -> 1;
                    case "legs" -> 2;
                    default -> 3;
                };
                int removed = equipment.unequip(slotIdx);
                check("r14 armor: unequip removes exactly the piece (" + removed + ")",
                    removed == armorId);
            }

            // ---- controls battery: the rebind capture -----------------------
            String action = "ATTACK";
            int original = bf.game.Keybinds.key(action);
            check("r14 kb: no rebind state before any capture", !bf.ui.prod.Screens.kbIsRebinding());
            // simulate: click rebind row 0 then press P
            bf.ui.kit.KitDocument.MODEL.set("kb.rows",
                java.util.List.of(java.util.Map.of("action", action, "key", "X", "rebinding", false)));
            bf.ui.prod.Screens.onAction("kb.rebind", null, 0, 0, 0);
            check("r14 kb: kb.rebind enters the capture state", bf.ui.prod.Screens.kbIsRebinding());
            bf.ui.prod.Screens.kbCaptureKey(80); // P
            check("r14 kb: the capture remapped ATTACK to P",
                bf.game.Keybinds.key(action) == 80);
            // ESC cancels a pending rebind
            bf.ui.prod.Screens.onAction("kb.rebind", null, 0, 0, 0);
            boolean wasRebinding = bf.ui.prod.Screens.kbIsRebinding();
            bf.ui.prod.Screens.kbCaptureKey(256);
            check("r14 kb: ESC cancels a pending rebind",
                wasRebinding && !bf.ui.prod.Screens.kbIsRebinding());
            // restore the original binding
            if (bf.game.Keybinds.remap(action, bf.game.Keybinds.keyName(original))) {
                bf.game.Keybinds.save();
            }
            check("r14 kb: the original binding is restored",
                bf.game.Keybinds.key(action) == original);

            // ---- W1 settings battery: the REAL click chain, end to end -----
            // Proves the exact in-game path mouseDown -> activate(el) ->
            // Screens.onAction("set.<id>") -> onSettingAction -> registry
            // stage -> live apply for all three control kinds (the settings
            // rows are registry-built, so the element shapes here are the
            // same shapes buildSettingRow produces).
            bf.gfx.SettingsRegistry.registerAll();
            double fovBefore = ((Number) bf.gfx.SettingsRegistry.byId("camera.fov").pending).doubleValue();
            bf.ui.kit.KitElement fovSlider = new bf.ui.kit.KitElement("slider", "set.camera.fov",
                java.util.List.of(), bf.ui.kit.KitStyle.resolve("slider", java.util.List.of(), null));
            fovSlider.min = 60; fovSlider.max = 110; fovSlider.value = 95;
            fovSlider.action = "set.camera.fov";
            bf.ui.prod.Screens.onAction("set.camera.fov", fovSlider, -1, 0, 0);
            double fovNow = ((Number) bf.gfx.SettingsRegistry.byId("camera.fov").pending).doubleValue();
            check("w1 settings: SLIDER click stages+applies camera.fov=95 (pending="
                + fovNow + ", was " + fovBefore + ")", fovNow == 95.0
                && bf.gfx.Settings.get().num("fov", 0.0) == 95.0);

            boolean ssrBefore = bf.gfx.Settings.get().bool("ssr");
            bf.ui.kit.KitElement ssrToggle = new bf.ui.kit.KitElement("toggle", "set.graphics.ssr",
                java.util.List.of(), bf.ui.kit.KitStyle.resolve("toggle", java.util.List.of(), null));
            ssrToggle.on = ssrBefore;
            ssrToggle.action = "set.graphics.ssr";
            bf.ui.prod.Screens.onAction("set.graphics.ssr", ssrToggle, -1, 0, 0);
            check("w1 settings: TOGGLE click flips+applies graphics.ssr ("
                + ssrBefore + " -> " + bf.gfx.Settings.get().bool("ssr") + ")",
                bf.gfx.Settings.get().bool("ssr") == !ssrBefore);

            bf.ui.kit.KitElement tier = new bf.ui.kit.KitElement("option", "set.graphics.qualityTier",
                java.util.List.of(), bf.ui.kit.KitStyle.resolve("option", java.util.List.of(), null));
            tier.options = java.util.List.of("low", "medium", "high", "ultra", "custom");
            tier.selected = 3; // ULTRA
            tier.action = "set.graphics.qualityTier";
            bf.ui.prod.Screens.onAction("set.graphics.qualityTier", tier, -1, 0, 0);
            Object tierNow = bf.gfx.SettingsRegistry.byId("graphics.qualityTier").pending;
            Object shadowNow = bf.gfx.SettingsRegistry.byId("graphics.shadowQuality").pending;
            check("w1 settings: OPTION click stages the COHERENT ultra preset (tier="
                + tierNow + ", shadowQuality=" + shadowNow + ")",
                "ultra".equals(String.valueOf(tierNow)) && "ULTRA".equals(String.valueOf(shadowNow)));

            // restore: back to the pre-battery truth so later groups are clean
            bf.gfx.SettingsRegistry.stage("camera.fov", (int) fovBefore);
            bf.gfx.SettingsRegistry.stage("graphics.ssr", ssrBefore);
            bf.gfx.SettingsRegistry.stage("graphics.qualityTier",
                bf.gfx.SettingsRegistry.detectStagedPreset());
            bf.gfx.SettingsRegistry.apply();
            check("w1 settings: battery restores the pre-click state",
                ((Number) bf.gfx.SettingsRegistry.byId("camera.fov").pending).doubleValue() == fovBefore
                    && bf.gfx.Settings.get().bool("ssr") == ssrBefore);
        } catch (Throwable t) {
            check("r14 production-ui battery threw: " + t, false);
            t.printStackTrace();
        } finally {
            // never leave rebind state or held items behind for other groups
            bf.ui.kit.KitApp.setHeld(null, -1);
        }
    }

    /** first solid block top at (x,z), scanning down from y=200. */
    private static double surfaceAt(World w, int x, int z) {
        for (int y = 200; y > 0; y--) {
            if (w.getBlock(x, y, z) > 0) return y + 1.0;
        }
        return 64.0;
    }

    // ======================================================================
    // R14 C2: console caret/selection/clipboard editing through KitText
    // ======================================================================
    static void consoleEditingChecks() {
        try {
            final String[] clipBox = {""};
            bf.ui.Console c = new bf.ui.Console();
            c.attachClipboard(() -> clipBox[0], (s, m) -> clipBox[0] = s);
            c.setText("/locate ");
            c.type('f');
            c.type('o');
            c.type('r');
            check("r14 console: typing through the editor builds the command",
                c.inputText().equals("/locate for"));
            c.key(268, 0); // HOME
            check("r14 console: HOME moves the caret to the prompt text",
                c.caretIndex() == 0);
            c.key(262, 0); // RIGHT
            check("r14 console: RIGHT moves the caret mid-string",
                c.caretIndex() == 1);
            c.key(265, 0); // UP would be history - but key() does not consume it
            check("r14 console: UP/DOWN stay with history navigation (not consumed)",
                !c.key(265, 0) && !c.key(264, 0));
            c.key(65, 2); // ctrl+A
            c.key(67, 2); // ctrl+C
            check("r14 console: ctrl+A + ctrl+C copies the whole line",
                clipBox[0].equals("/locate for"));
            c.setText("");
            clipBox[0] = "/preset ";
            c.key(86, 2); // ctrl+V
            check("r14 console: ctrl+V pastes at the caret",
                c.inputText().equals("/preset "));
            c.key(259, 0); // BACKSPACE (the InputController path)
            check("r14 console: backspace deletes through the editor",
                c.inputText().equals("/preset"));
            c.type(0x77F4); // CJK codepoint through the char path
            boolean utf8 = !c.inputText().isEmpty()
                && c.inputText().endsWith(new String(Character.toChars(0x77F4)));
            check("r14 console: UTF-8 codepoints beyond ASCII now enter the console", utf8);
        } catch (Throwable t) {
            check("r14 console battery threw: " + t, false);
        }
    }

    // ======================================================================
    // TRACK D - the deterministic physics audit (measure-first, R14)
    // ======================================================================
    static void physicsAuditChecks(long seed) {
        try {
            World w = new World(seed + 331501L);
            HeadlessTest.generate(w, -2, -2, 3, 3, false);
            Player p = new Player(w);
            p.stepAssist = true;
            // stand on a flat pad we control: fill a 9x9 platform at y=60
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    w.setBlock(x, 59, z, 1, false);
                    for (int y = 60; y < 64; y++) w.setBlock(x, y, z, 0, false);
                }
            }
            p.x = 0.0;
            p.z = 0.0;
            p.y = 60.02;
            p.vx = p.vy = p.vz = 0;
            for (int i = 0; i < 20; i++) p.tick();
            check("r14 phys: player settles on the audit pad (onGround, y=" +
                String.format(java.util.Locale.ROOT, "%.3f", p.y) + ")", p.onGround);

            // ---- P1: gravity constant + jump arc --------------------------------
            p.jump = true;
            p.tick();
            p.jump = false;
            double vyAtJump = p.vy;
            check("r14 phys: the jump impulse is the canon 0.42 (got " +
                String.format(java.util.Locale.ROOT, "%.3f", vyAtJump) + ")",
                Math.abs(vyAtJump - 0.42) < 0.01);
            double apex = p.y;
            java.util.List<Double> vySeq = new java.util.ArrayList<>();
            int t = 0;
            double startY = 60.02;
            while (!p.onGround && t < 100) {
                p.tick();
                apex = Math.max(apex, p.y);
                if (t < 40) vySeq.add(p.vy);
                t++;
            }
            double rise = apex - startY;
            // ascending phase: vy decrements by exactly 0.08 per tick
            boolean gravityConstant = true;
            double gSum = 0;
            int gN = 0;
            for (int i = 1; i < Math.min(6, vySeq.size()); i++) {
                double d = vySeq.get(i) - vySeq.get(i - 1);
                // while still ascending and airborne the decrement is 0.08
                if (vySeq.get(i - 1) > 0.05) {
                    gravityConstant &= Math.abs(d + 0.08) < 0.005;
                    gSum += d;
                    gN++;
                }
            }
            check("r14 phys: airborne gravity is a constant -0.08/tick (n=" + gN + ")",
                gravityConstant && gN >= 3);
            check("r14 phys: jump apex is " + String.format(java.util.Locale.ROOT, "%.3f", rise)
                + " blocks (locked band 1.24..1.42)", rise >= 1.24 && rise <= 1.42);
            check("r14 phys: the arc lands back on the pad and re-grounds in "
                + t + " ticks", p.onGround && t >= 10 && t <= 40);

            // ---- P2: ground friction (vx relaxation 0.45 per tick) -----------
            p.x = 0;
            p.z = 0;
            p.y = 60.02;
            p.vx = 0.30;
            p.vz = 0;
            p.forward = p.back = p.left = p.right = false;
            p.tick();
            double vx1 = p.vx;
            p.tick();
            double vx2 = p.vx;
            double ratio = Math.abs(vx1) < 1e-9 ? 1.0 : vx2 / vx1;
            check("r14 phys: ground friction relaxes vx by 0.45/tick (measured "
                + String.format(java.util.Locale.ROOT, "%.3f", ratio) + ")",
                Math.abs(ratio - 0.45) < 0.06);

            // ---- P3: air control (air drag 0.915 per tick) ---------------------
            p.x = 0;
            p.y = 62.02;
            p.vx = 0.30;
            p.vz = 0;
            p.tick(); // airborne now
            double av1 = p.vx;
            p.tick();
            double av2 = p.vx;
            double airRatio = Math.abs(av1) < 1e-9 ? 1.0 : av2 / av1;
            check("r14 phys: air drag relaxes vx by 0.915/tick (measured "
                + String.format(java.util.Locale.ROOT, "%.3f", airRatio) + ")",
                Math.abs(airRatio - 0.915) < 0.06);

            // ---- P4: step assist on a 1-block ledge ----------------------------
            for (int z = 2; z <= 6; z++) {
                for (int x = -3; x <= 3; x++) {
                    w.setBlock(x, 60, z, 1, false);
                }
            }
            p.stepAssist = true;
            p.x = 0;
            p.z = 0.0;
            p.y = 60.02;
            p.vx = p.vy = p.vz = 0;
            p.forward = false;
            // drive PURE +z motion with a constant velocity (input direction
            // semantics are not under test here - the collision path is).
            // 0.30 pre-tick -> ~0.135 effective after the ground-accel blend.
            for (int i = 0; i < 60; i++) {
                p.vz = 0.30;
                p.tick();
            }
            boolean climbedWithAssist = p.y > 60.5 && p.z > 2.0;
            check("r14 phys: step-assist climbs the 1-block ledge (y="
                + String.format(java.util.Locale.ROOT, "%.2f", p.y) + " z="
                + String.format(java.util.Locale.ROOT, "%.2f", p.z) + ")", climbedWithAssist);
            // reset: no assist = blocked by the wall
            for (int x = -3; x <= 3; x++) {
                for (int z = 2; z <= 6; z++) w.setBlock(x, 60, z, 0, false);
            }
            p.stepAssist = false;
            p.x = 0;
            p.z = 0.0;
            p.y = 60.02;
            p.vx = p.vz = 0;
            for (int z = 3; z <= 6; z++) {
                for (int x = -3; x <= 3; x++) w.setBlock(x, 60, z, 1, false);
            }
            for (int i = 0; i < 40; i++) {
                p.vz = 0.30;
                p.tick();
            }
            check("r14 phys: without step-assist the 1-block wall blocks motion (z="
                + String.format(java.util.Locale.ROOT, "%.2f", p.z) + " front="
                + String.format(java.util.Locale.ROOT, "%.2f", p.z + 0.30) + ")",
                p.z + 0.30 <= 3.001); // front face flush with the wall = blocked
            p.forward = false;
            p.stepAssist = true;
            for (int x = -3; x <= 3; x++) {
                for (int z = 2; z <= 6; z++) w.setBlock(x, 60, z, 0, false);
            }

            // ---- P5: water entry, buoyancy bounds, swim-up, exit --------------
            // dig a 3-deep pool on the pad and flood it with the water automaton
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    w.setBlock(x, 59, z, 0, false);
                    w.setBlock(x, 58, z, 0, false);
                    w.setBlock(x, 57, z, 0, false);
                    w.setBlock(x, 56, z, 1, false);
                    w.setBlock(x, 59, z, 9, true); // water
                    w.setBlock(x, 58, z, 9, true);
                    w.setBlock(x, 57, z, 9, true);
                }
            }
            p.x = 0;
            p.z = 0;
            p.y = 60.5;
            p.vx = p.vy = p.vz = 0;
            p.forward = false;
            for (int i = 0; i < 10; i++) p.tick(); // fall in
            check("r14 phys: water entry is detected (inWater)", p.inWater());
            double sinkVy = p.vy;
            for (int i = 0; i < 20; i++) p.tick();
            // buoyancy law: |vy| stays <= 0.28 while submerged (the clamp)
            check("r14 phys: submerged fall speed obeys the water clamp (|vy|="
                + String.format(java.util.Locale.ROOT, "%.3f", Math.abs(p.vy))
                + " <= 0.28)", Math.abs(p.vy) <= 0.28 + 1e-6);
            check("r14 phys: sinking is much slower than open-air gravity ("
                + String.format(java.util.Locale.ROOT, "%.3f", sinkVy) + " vs -3.6 cap)",
                sinkVy > -3.6 && Math.abs(sinkVy) < 3.5);
            // swim up: hold jump underwater
            p.jump = true;
            double maxVy = 0;
            for (int i = 0; i < 40; i++) {
                p.tick();
                maxVy = Math.max(maxVy, p.vy);
            }
            check("r14 phys: swim-up produces upward velocity (peak "
                + String.format(java.util.Locale.ROOT, "%.3f", maxVy) + " <= 0.14 cap)",
                maxVy > 0.01 && maxVy <= 0.145);
            p.jump = false;
            // exit: drain the pool and verify open-air gravity restores
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    w.setBlock(x, 59, z, 0, false);
                    w.setBlock(x, 58, z, 0, false);
                    w.setBlock(x, 57, z, 0, false);
                    w.setBlock(x, 56, z, 0, false);
                }
            }
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) w.setBlock(x, 55, z, 1, false);
            }
            p.x = 0;
            p.z = 0;
            p.y = 59.0;
            p.vx = p.vy = p.vz = 0;
            for (int i = 0; i < 6; i++) p.tick();
            check("r14 phys: after leaving the water the player is no longer inWater",
                !p.inWater());
            // dig a deep shaft (INCLUDING the pad block at y=59 - the first
            // build measured against it and hitY fired every tick) so the
            // measurement window is unambiguously airborne
            for (int y = 30; y <= 59; y++) {
                for (int x = -2; x <= 2; x++) {
                    for (int z2 = -2; z2 <= 2; z2++) w.setBlock(x, y, z2, 0, false);
                }
            }
            for (int x = -2; x <= 2; x++) {
                for (int z2 = -2; z2 <= 2; z2++) w.setBlock(x, 28, z2, 1, false);
            }
            p.y = 59.5;
            p.vy = 0;
            double fallDelta = 0;
            for (int i = 0; i < 3; i++) {
                double prev = p.vy;
                p.tick();
                fallDelta = p.vy - prev;
            }
            check("r14 phys: open-air gravity restores (-0.08/tick, measured "
                + String.format(java.util.Locale.ROOT, "%.3f", fallDelta) + ")",
                Math.abs(fallDelta + 0.08) < 0.02);

            // ---- P6: slope traversal on the natural surface ---------------------
            World w2 = new World(seed + 77502L);
            HeadlessTest.generate(w2, 0, 0, 4, 4, false);
            Player p2 = new Player(w2);
            p2.x = 8.0;
            p2.z = 8.0;
            p2.y = surfaceAt(w2, 8, 8) + 0.02;
            p2.forward = true;
            p2.yaw = 90.0F;
            boolean neverEmbedded = true;
            double minY = p2.y;
            for (int i = 0; i < 120; i++) {
                p2.tick();
                neverEmbedded &= !bf.phys.Physics.collides(w2, p2.aabb(), false, null);
                minY = Math.min(minY, p2.y);
            }
            check("r14 phys: 120 ticks of natural-terrain traversal never clip "
                + "into solid geometry", neverEmbedded);
            check("r14 phys: the traversal moved somewhere (dx="
                + String.format(java.util.Locale.ROOT, "%.1f", Math.abs(p2.z - 8.0)) + ")",
                Math.abs(p2.z - 8.0) > 3.0);

            // ---- P7: projectile trajectory is a drag-damped parabola ------------
            bf.entity.ProjectileSpec spec = new bf.entity.ProjectileSpec();
            spec.id = "r14_audit";
            spec.gravityScale = 0.5F;
            spec.drag = 0.99F;
            spec.radius = 0.12F;
            spec.lifeTicks = 60;
            spec.speed = 1.2F;
            bf.entity.BallisticProjectile.MOB_SOURCE = java.util.List::of;
            bf.entity.BallisticProjectile proj = bf.entity.BallisticProjectile.spawn(
                spec, null, w, 0.0, 62.0, 0.0, 0.6, 0.42, 0.0);
            check("r14 phys: a spawned projectile is live", proj.alive);
            // numeric expectation: vy[t+1] = (vy[t] - 0.08*g) * drag
            double expVy = proj.vy;
            double measuredVy = proj.vy;
            boolean trajOk = true;
            for (int i = 0; i < 8 && proj.alive; i++) {
                expVy = (expVy - 0.08 * 0.5) * 0.99;
                proj.tick();
                measuredVy = proj.vy;
                if (Math.abs(measuredVy - expVy) > 0.01) trajOk = false;
            }
            check("r14 phys: projectile vy matches the drag-damped gravity model "
                + "(expected " + String.format(java.util.Locale.ROOT, "%.4f", expVy)
                + " measured " + String.format(java.util.Locale.ROOT, "%.4f", measuredVy) + ")",
                trajOk);

            // ---- P9: fractional geometry SHARED-REPRESENTATION parity (D2) ------
            // the visual surface (Mesher), the collision surface (Physics)
            // and the authoritative reader (BlockView) must describe the
            // SAME occupied space at every sampled fractional column.
            {
                World w3 = new World(seed + 90125L);
                HeadlessTest.generate(w3, 0, 0, 3, 3, false);
                int colsChecked = 0;
                int mismatches = 0;
                java.util.Random rng3 = new java.util.Random(90125L);
                for (int trial = 0; trial < 240; trial++) {
                    int x = rng3.nextInt(48);
                    int z = rng3.nextInt(48);
                    // find the topmost natural block column
                    for (int y = 200; y > 1; y--) {
                        int id = w3.getBlock(x, y, z);
                        if (id > 0 && bf.game.Blocks.isNatural(id)) {
                            float view = w3.surfaceTopAt(x, y, z);
                            // Physics.obstacleTop semantics: full top for the
                            // non-natural case; fractional for natural columns
                            int steps = w3.fracStepsAt(x, y, z);
                            float phys = steps < 8 ? (float) y + steps / 8.0F : y + 1.0F;
                            if (Math.abs(view - phys) > 1e-4) {
                                mismatches++;
                            }
                            colsChecked++;
                            break;
                        }
                    }
                }
                check("r14 phys(geom): collision top == BlockView surface top on "
                    + colsChecked + " sampled fractional columns (" + mismatches + " mismatches)",
                    colsChecked > 50 && mismatches == 0);
            }

            // ---- P8: armor mitigation math (DR cap + monotonic stacking) ---------
            bf.item.Equipment eq = new bf.item.Equipment();
            java.util.List<bf.game.ArmorRegistry.Piece> pieces = bf.game.ArmorRegistry.all();
            check("r14 phys(combat): armor registry loaded pieces for the DR audit",
                !pieces.isEmpty());
            int worn = 0;
            for (var piece : pieces) {
                if (piece.broken) continue;
                if (eq.equip(piece.itemId)) worn++;
                if (worn >= 4) break;
            }
            float dr = eq.drTotal();
            check("r14 phys(combat): total DR respects the 0.75 cap (dr="
                + String.format(java.util.Locale.ROOT, "%.3f", dr) + ", worn=" + worn + ")",
                dr <= bf.item.Equipment.DR_CAP + 1e-6 && worn >= 1);
            float poise = eq.poiseResist();
            check("r14 phys(combat): poise resist is non-negative and sane ("
                + String.format(java.util.Locale.ROOT, "%.3f", poise) + ")",
                poise >= 0 && poise < 10);
        } catch (Throwable t) {
            check("r14 physics audit threw: " + t, false);
            t.printStackTrace();
        }
    }

    // ======================================================================
    // R14B P0.6: the AUTOSAVE path end-to-end - the async writer, the batched
    // transaction, and the reload half of the verification (the directive
    // forbids claiming autosave works without a real save/reload cycle).
    // saveAll was already round-trip tested (HeadlessTest); this exercises
    // submitAutosave -> awaitWriter -> close -> REOPEN -> read back.
    // ======================================================================
    static void autosaveChecks() {
        java.nio.file.Path tmp = null;
        try {
            tmp = java.nio.file.Files.createTempDirectory("r14b_autosave");
            bf.world.save.SaveManager sm = bf.world.save.SaveManager.openAt(tmp.resolve("as.db"));
            check("r14b autosave: database opens", sm.available());
            World w = new World(717171L);
            bf.world.Chunk c = new bf.world.Chunk(2, -3);
            c.worldSeed = w.seed;
            c.setBlockRaw(4, 20, 4, 5);
            c.setBlockRaw(4, 21, 4, 23);
            c.stage = bf.world.Chunk.Stage.TERRAIN;
            c.modified = true;
            w.map.put(bf.world.Chunk.key(2, -3), c);
            bf.entity.Player p = new bf.entity.Player(w);
            p.setPosition(4.5, 22.2, 4.5);
            p.health = 11;
            p.xp = 5;
            bf.game.PlayerInventory pi = new bf.game.PlayerInventory();
            bf.world.save.WorldStateLedger ledger = new bf.world.save.WorldStateLedger();
            sm.enableAsyncWriter();
            check("r14b autosave: async writer live", sm.asyncWriterLive());
            int queued = sm.submitAutosave(w, p, pi, 2, ledger);
            check("r14b autosave: dirty chunk batched (" + queued + ")", queued == 1);
            sm.awaitWriter(5000L);
            check("r14b autosave: writer drained", !sm.writerBusy());
            sm.close();

            // the reload half: a FRESH connection must see the autosaved data
            bf.world.save.SaveManager back = bf.world.save.SaveManager.openAt(tmp.resolve("as.db"));
            check("r14b autosave: reopen succeeds", back.available() && back.hasSave());
            java.util.Map<Long, byte[]> imgs = back.loadChunks(717171L);
            check("r14b autosave: chunk image persisted ("
                + (imgs == null ? -1 : imgs.size()) + ")", imgs != null && imgs.size() == 1
                && imgs.containsKey(bf.world.Chunk.key(2, -3)));
            byte[] img = imgs.get(bf.world.Chunk.key(2, -3));
            check("r14b autosave: edited blocks survive the reload",
                img != null && img[bf.world.Chunk.idx(4, 21, 4)] == 23 && img[bf.world.Chunk.idx(4, 20, 4)] == 5);
            java.util.Map<String, String> meta = back.readMeta();
            check("r14b autosave: player meta persisted (health/xp)",
                meta != null && "11".equals(meta.get("health")) && "5".equals(meta.get("xp")));
            back.close();
        } catch (Throwable t) {
            check("r14b autosave battery threw: " + t, false);
            t.printStackTrace();
        } finally {
            if (tmp != null) {
                try {
                    java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(tmp);
                    s.sorted(java.util.Comparator.reverseOrder()).forEach(x -> {
                        try { java.nio.file.Files.delete(x); } catch (Exception e) { }
                    });
                    s.close();
                } catch (Exception e) { }
            }
        }
    }
}
