package bf.ui.rml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import bf.ui.Ui;
import bf.ui.kit.KitDocument;

/**
 * R22 PRODUCTION UI HOST - RmlUi 6 documents rendered in the live game.
 *
 * The FIELD SURVEY // LIVING GRID design package (design/rmlui_design/) is
 * the visual source of truth; its tokens, fonts, textures and component
 * grammar are ported to RCSS under src/main/resources/rmlui_prod/. This host
 * is PRESENTATION ONLY:
 *
 *   - {@link bf.ui.prod.Screens} stays the single controller: it writes the
 *     shared view-model (KitDocument.MODEL) and receives every action through
 *     the same onAction router the Kit host used.
 *   - This host reads the model each frame (revision-gated, change-detected)
 *     and pushes the diff over the JNI data-model bridge (text/num slots +
 *     packed row lists).
 *   - Clicks / changes / text input arrive from the native bridge through
 *     {@link #onUiEvent} and are routed into the Screens action layer -
 *     real-input only, no id-based shortcuts.
 *
 * The R13 comparison harness (bf.ui.prototype.RmlHost) is untouched and keeps
 * working through the same .so.
 */
public final class RmlUi implements Ui.Host {
    public static final String NAME = "rmlui";
    private static volatile boolean bridgeLoaded;
    public static boolean bridgeWasLoaded() { return bridgeLoaded; }
    public static void hardExit(int code) { try { nExitNow(code); } catch (Throwable t) { Runtime.getRuntime().halt(code); } }

    /** Documents this host loads at boot (settings tabs share one document). */
    public static final String[] DOCS = {
        "pause", "main_menu", "settings", "controls", "inventory", "crafting",
        "armor", "character", "character_select", "codex", "confirm", "machine", "toasts", "ghost", "boot",
        // R36: the production command console (LAMPWORK v2 doc; display-only
        // overlay - pointer-events none, non-exclusive show like toasts).
        "console",
        // R30: the hover-tooltip overlay - loads LAST so it paints above every
        // screen; content is model-driven (ui.tip*) and never intercepts input.
        "tooltip",
    };

    /** Kit-compatible screen ids (the stack vocabulary). */
    private static final List<String> SETTINGS_TABS =
        Arrays.asList("graphics", "display", "audio", "camera", "sim");

    // ------------------------------------------------------------------------
    // STAGE-3A: the data-model boot schema.
    //
    // The Stage-1 boot gap: nBindTexts/nBindNums/nBindRows were never called,
    // so every document's data-view/data-for attach ran against a data model
    // with ZERO of the production variables - each attach logged "Could not
    // find variable name" (the 286x warning flood) and the binding stayed
    // dead for the whole session (native lazy-bind in nSet cannot repair a
    // failed attach). The schema below is the FULL production vocabulary,
    // bound ONCE at boot before any document loads.
    //
    // The three lists hold the JAVA-side (dotted) push paths; the native
    // bridge translates them to legal RmlUi variable names (dots ->
    // underscores, e.g. "set.graphics.rows" -> "set_graphics_rows") - the
    // exact transform the .rml documents' data expressions expect.
    //
    // TYPE LAW: a slot's type must match how Screens/MachineScreens push it
    // (pushModel routes Number/Boolean -> num, everything else -> text,
    // List -> rows). A wrong guess would fork one path into two variables
    // (the second Bind fails as a duplicate), so this list mirrors the push
    // sites, not the documents.
    // ------------------------------------------------------------------------

    /** Row-list slots: every packed list the packers in this host emit. */
    private static final String[] ROW_PATHS = {
        // settings tabs (registry-driven; seeded by Screens.bindModel)
        "set.graphics.rows", "set.display.rows", "set.audio.rows",
        "set.camera.rows", "set.sim.rows",
        "kb.rows",                                    // controls screen
        "codex.topics", "codex.entries",              // codex guide
        "craft.recipes", "craft.ingredients",        // crafting
        "inv.catalog", "inv.hotbar", "inv.pack",     // inventory
        "char.hotbar",                                // character strip
        "charsel.models",                             // R35 operative select
        "armor.slots", "armor.picker", "armor.sockets", // armor screen
        "machine.metrics",                            // machine workspace
        "con.suggest", "con.log",                     // R36 command console
        "ui.toasts",                                  // toast overlay
    };

    /** Text slots (String pushes). */
    private static final String[] TEXT_PATHS = {
        // R36 command console (KitText mirror + suggestion/log rows)
        "con.head", "con.tail", "con.hint", "con.status", "con.history",
        // pause + main menu
        "pause.mode", "pause.gamepad", "pause.version", "pause.saveStatus",
        // settings chrome
        "settings.tab", "set.dirty", "set.search",
        "set.graphics.note", "set.display.note", "set.audio.note",
        "set.camera.note", "set.sim.note",
        // character
        "char.hp", "char.stamina", "char.poise", "char.dr", "char.defense",
        "char.set", "char.mode", "char.describe", "char.heldName",
        "char.activeName",
        // R35 operative select detail card
        "charsel.name", "charsel.role", "charsel.origin", "charsel.mode",
        "charsel.frame", "charsel.parts", "charsel.clips", "charsel.textures",
        "charsel.description", "charsel.note",
        // controls
        "kb.rebindHint", "kb.conflicts", "kb.gamepad", "kb.imeGuard",
        // inventory
        "inv.actionNote", "inv.selFacts", "inv.selTierType", "inv.selName",
        "inv.matchCount", "inv.held", "inv.selCat",
        // codex guide
        "codex.title",
        // crafting
        "craft.bench", "craft.era", "craft.detailName", "craft.detailDesc",
        "craft.detailEra", "craft.detailStation", "craft.detailState",
        // armor
        "armor.held", "armor.hp", "armor.defense", "armor.dr", "armor.poise",
        "armor.set", "armor.setPieces", "armor.hazGloom", "armor.hazThermal",
        "armor.hazPressure", "armor.hazThinAir", "armor.gridLoad",
        "armor.cmpName", "armor.cmpSet", "armor.cmpMk", "armor.cmpDef",
        "armor.cmpDr", "armor.cmpPoise", "armor.cmpHazGloom", "armor.cmpHazPressure",
        "armor.cmpHazThermal", "armor.cmpHazThinAir", "armor.cmpCur",
        "armor.pickerTitle", "armor.pickerEmpty",
        // display settings readouts
        "disp.current", "disp.phase", "disp.gpuActive", "disp.gpuDetected",
        "disp.gpuDriver", "disp.gpuSaved", "disp.monitors",
        // crafting: the selected recipe's icon as a staged texture path
        // (derived from the numeric craft.detailIcon item id by pushModel)
        "craft.detailIconPath",
        // audio settings readouts
        "audio.masterLive", "audio.sfxLive", "audio.ambientLive",
        "audio.uiLive", "audio.lastDispatch",
        // machine workspace
        "machine.title", "machine.key", "machine.statusLabel", "machine.wattsLabel",
        "machine.nightDebtLabel", "machine.recipe", "machine.notes",
        "machine.slotIn", "machine.slotOut", "machine.tempLabel",
        // confirm dialog
        "confirm.title", "confirm.body",
        // held ghost + boot overlay
        "ui.heldIcon", "ui.heldName", "ui.heldCount", "boot.stage",
        // R30: hover-tooltip content slots (written by data-event-mouseover
        // expressions in the documents themselves; pushed paths exist so the
        // native schema registers them before any document attaches)
        "ui.tipTitle", "ui.tipBody", "ui.tipTier", "ui.tipSpec",
    };

    /** Numeric slots (Number/Boolean pushes; compared with == in data-visible). */
    private static final String[] NUM_PATHS = {
        "machine.readOnly", "machine.hasPower", "machine.progress01",
        "machine.gridRatio", "machine.heat01",
        "armor.pickerOpen", "armor.pickerClosed",
        "confirm.isGeneric", "confirm.isDisplay",
        "inv.creative", "inv.selIcon", "inv.selIsArmor", "inv.canCalibrate",
        "inv.canSalvage", "inv.catEmpty", "inv.catIsAll", "inv.catIsResources",
        "inv.catIsTools", "inv.catIsCircuitry", "inv.catIsSchematics",
        "inv.catNotAll", "inv.catNotResources", "inv.catNotTools",
        "inv.catNotCircuitry", "inv.catNotSchematics",
        "craft.canCraft", "craft.detailIcon",
        "disp.gpuRestartPending",
        "boot.progress01", "ui.heldVisible",
        "ui.tipVisible", "ui.tipX", "ui.tipY",
        // R33: the motion-accessibility class law (every document body
        // carries data-class-reduced-motion="ui_reducedMotion == 1").
        "ui.reducedMotion",
        // R35 operative select
        "charsel.selectedIndex",
        // R36 command console (input validity + caret blink)
        "con.valid", "con.caretOn",
    };

    private static RmlUi instance;

    /** Numeric item-id slots whose document consumers need the resolved
     * staged texture path (the Kit host consumes the numeric id, the RmlUi
     * documents bind <img data-attr-src> against the derived *Path text
     * slot; iconPath returns "" for unknown ids so an unresolvable icon
     * issues no texture request at all). */
    private static final Map<String, String> ICON_ID_SLOTS = Map.of(
        "craft.detailIcon", "craft.detailIconPath"
    );

    /** Slots the R13 PROTOTYPE host owns natively (its nInit binds these to
     * its own g_live fields on the same "ui" model). The shared Java
     * KitDocument.MODEL still carries legacy writes for some of them; pushing
     * them through THIS host would attempt duplicate data-model binds. */
    private static final java.util.Set<String> PROTOTYPE_OWNED = java.util.Set.of(
        "preset", "renderScale", "shadows", "masterVolume", "fpsLabel", "animValue");

    private boolean booted;
    private String failure = "";
    private Path stageDir;
    private int fbW = 1280, fbH = 720;
    private float dpiRatio = 1.0f;
    // R25: the display.uiScale consumer state + the effective density actually
    // pushed to the native context (the R14B overflow cap law, RML edition).
    private float registryScale = 1.25f;
    private float effectiveDensity = -1.0f;

    private final List<String> stack = new ArrayList<>();
    private boolean displayConfirmVisible;

    // ---- measurement ------------------------------------------------------------
    public long initNanos;
    public long lastRenderNanos;
    public double emaRenderNanos = Double.NaN;
    public long lastPushNanos;
    public int lastPushCount;

    // ---- row registries (the Java-side view of packed lists, for actions) ------
    private final Map<String, List<Map<String, Object>>> rowSnapshot = new HashMap<>();
    private final Map<String, String> pushedText = new HashMap<>();
    private final Map<String, Double> pushedNum = new HashMap<>();
    private int lastModelRevision = -1;

    // ---- held ghost --------------------------------------------------------------
    private int ghostX = -1, ghostY = -1;
    private boolean ghostShown;

    // ---- R36: the console overlay (non-exclusive, stack-independent) ------
    private boolean consoleShown;

    /** R36: show the production console document (non-exclusive, like the
     * toast/tooltip overlays - the console renders over whatever screen owns
     * the display, gameplay HUD included). Called by Main on the console
     * open edge; safe to call every frame (idempotent on the shown flag). */
    public void showConsole() {
        if (!booted || consoleShown) return;
        nShow("console", 0b00);
        consoleShown = true;
        // R39 (first-frame visibility): the production loader (unlike the
        // R13 prototype's Show();Hide() pre-layout trick) never laid this
        // document out - run ONE context update now so the same frame's
        // nRender paints a laid-out document even if the R38 idle gate
        // would skip this frame's update, and so the truth log below can
        // read real element boxes.
        nUpdate(0.0f);
        if (!consoleTruthLogged) {
            consoleTruthLogged = true;
            logConsoleTruth();
        }
    }

    private boolean consoleTruthLogged;

    /** R39 (protocol evidence): the one-time console truth line - host mode,
     * staged resource dir + document hashes (staging-staleness proof),
     * document visibility, .con-shell box, load order, suggestion count and
     * command text. Fires once per session on the first console open. */
    private void logConsoleTruth() {
        try {
            String hostMode = Ui.rml() ? "rmlui-prod" : (Ui.booted() ? "kit-fallback" : "legacy");
            String dir = stageDir == null ? "<none>" : stageDir.toString();
            String hRml = sha256File(java.nio.file.Path.of(dir, "rmlui_prod", "console.rml"));
            String hRcss = sha256File(java.nio.file.Path.of(dir, "rmlui_prod", "strata.rcss"));
            float[] box = elementBox("console", "con-shell");
            int docIndex = java.util.Arrays.asList(DOCS).indexOf("console");
            System.out.println("[r39-console-truth] host=" + hostMode
                + " stageDir=" + dir
                + " console.rml.sha256=" + hRml
                + " strata.rcss.sha256=" + hRcss
                + " docShown=" + consoleShown
                + " docLoadIndex=" + docIndex + "/" + DOCS.length
                + " con-shell.box=" + (box == null ? "null(no layout)" : box[0] + "," + box[1] + " " + box[2] + "x" + box[3])
                + " suggestions=" + bf.ui.prod.Screens.consoleSuggestionCount()
                + " command=\"" + bf.ui.prod.Screens.consoleCommandText() + "\""
                + " legacyFallback=" + !Ui.rml()
                + " (verify both sha256 against sha256sum of src/main/resources/rmlui_prod/*)");
        } catch (Throwable t) {
            System.out.println("[r39-console-truth] FAILED: " + t);
        }
    }

    private static String sha256File(java.nio.file.Path p) {
        try {
            if (p == null || !java.nio.file.Files.exists(p)) return "<missing>";
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            try (java.io.InputStream in = java.nio.file.Files.newInputStream(p)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) md.update(buf, 0, r);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return "<" + t.getClass().getSimpleName() + ">";
        }
    }

    public void hideConsole() {
        if (!booted || !consoleShown) return;
        nHide("console");
        consoleShown = false;
    }

    public boolean consoleShown() {
        return consoleShown;
    }
    private boolean lastReducedMotion;

    // ---- icon resolution (numeric itemId -> staged texture path) ---------------
    private final Map<Integer, String> iconPathByItemId = new HashMap<>();

    /** R32 (regression C): the VISIBLE diagnostic fallback for REAL item ids
     *  whose icon art is not staged (eggs, unknown ids) - the 64x64 magenta/
     *  black checkerboard at tex/items/_missing.png. Never a per-key path:
     *  iconPathForKey never invents one (the R25 egg-alias law); this single
     *  well-known path is chosen here at query time so a missing ASSET is
     *  visible and distinct from an empty slot, instead of the solid white
     *  untextured quad an empty src="" used to emit. */
    public static final String MISSING_ICON_PATH = "tex/items/_missing.png";

    private RmlUi() {
    }

    // ============================================================================
    // boot
    // ============================================================================
    public static synchronized RmlUi boot(int width, int height, float dpiRatio) {
        if (instance != null) {
            return instance;
        }
        RmlUi ui = new RmlUi();
        ui.bootInternal(width, height, dpiRatio);
        // STAGE-2 FIX: only a SUCCESSFUL boot publishes the singleton. A
        // refused/failed boot (e.g. the headless guard below) must leave
        // get() == null so it can never poison later attempts and no code
        // path can ever hold a half-initialized host.
        if (ui.booted) {
            instance = ui;
            Ui.select(ui);
        }
        return ui;
    }

    public static RmlUi get() {
        return instance;
    }

    /**
     * STAGE-2 FIX (the HeadlessTest SIGSEGV gate): true only when a live
     * OpenGL context is current on THIS thread. In the windowed game
     * (and the GLGate llvmpipe runs) Main makes the context current and
     * calls GL.createCapabilities() long before Ui.boot(), so this is the
     * precise, honest signal. In a headless process (HeadlessTest, BootProbe,
     * Observe, the asset/bench probes) there is no context: LWJGL throws
     * IllegalStateException from getCapabilities(), or the GL classes are
     * not even loadable - both mean "do not touch the native RmlUi host".
     * This one gate makes it impossible for libstrata_rml.so to load or
     * tick in a process that cannot present a UI.
     */
    static boolean glContextLive() {
        try {
            return org.lwjgl.opengl.GL.getCapabilities() != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private void bootInternal(int width, int height, float dpiRatio) {
        this.fbW = width;
        this.fbH = height;
        this.dpiRatio = dpiRatio;
        long t0 = System.nanoTime();
        try {
            // STAGE-2 FIX: headless guard - the native host needs the real GL
            // context; without one the bridge half-initializes and any later
            // tick walks freed RmlUi elements (the hs_err Rml::Element::
            // GetAddress crash). Refuse BEFORE the .so ever loads.
            if (!glContextLive()) {
                throw new IllegalStateException(
                    "headless guard: no live GL context - the RmlUi production host "
                    + "is disabled in headless processes (windowed gameplay is unaffected)");
            }
            Path libPath = Path.of("lib/native/libstrata_rml.so");
            if (Files.exists(libPath)) {
                System.load(libPath.toAbsolutePath().toString());
            } else {
                Path tmp = Files.createTempFile("libstrata_rml", ".so");
                try (InputStream in = RmlUi.class.getResourceAsStream("/native/libstrata_rml.so")) {
                    if (in == null) {
                        throw new IllegalStateException("libstrata_rml.so not found");
                    }
                    Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                System.load(tmp.toAbsolutePath().toString());
            }

            bridgeLoaded = true;
            stageDir = Files.createTempDirectory("strata_rml_prod");
            stageTree("rmlui_prod");
            stageTree("fonts");

            long r = nInit(width, height, dpiRatio, stageDir.toString());
            if (r <= 0) {
                throw new IllegalStateException("rml init failed code " + r);
            }

            loadFonts();
            // R25: the boot-time display.uiScale truth (the same row the
            // registry apply() pushes live) - the density law starts honest.
            try {
                var st = bf.gfx.SettingsRegistry.byId("display.uiScale");
                if (st != null && st.pending instanceof String pct) {
                    registryScale = (float) Double.parseDouble(
                        pct.replace("%", "")) / 100.0f;
                }
            } catch (Throwable ignore) {
            }
            buildIconIndex();

            // STAGE-3A (the Stage-1 data-model boot gap closed):
            // 1) seed the shared Java view-model EXACTLY like the Kit host
            //    does at its boot (KitApp.boot -> Screens.bindModel) - this
            //    is what fills the registry-driven set.<tab>.rows lists the
            //    gate proves are in the model;
            // 2) bind the full slot schema on the native data model BEFORE
            //    any document loads, so every data-view/data-for attach finds
            //    its variable (no "Could not find variable name" flood, no
            //    dead bindings). Values are pushed by the first update().
            bf.ui.prod.Screens.bindModel();
            if (!nBindTexts(TEXT_PATHS)) {
                throw new IllegalStateException("rml text slot schema bind failed");
            }
            if (!nBindNums(NUM_PATHS)) {
                throw new IllegalStateException("rml num slot schema bind failed");
            }
            if (!nBindRows(ROW_PATHS)) {
                throw new IllegalStateException("rml row slot schema bind failed");
            }

            for (String doc : DOCS) {
                long dr = nLoadDocument(doc, stageDir + "/rmlui_prod/" + doc + ".rml");
                if (dr <= 0) {
                    throw new IllegalStateException("rml document load failed: " + doc);
                }
            }
            // overlays start hidden
            nHide("toasts");
            nHide("ghost");
            nHide("boot");
            // R30: the tooltip overlay starts SHOWN (content stays hidden until
            // a hover lights ui.tipVisible; pointer-events:none keeps input with
            // the live screen)
            nShow("tooltip", 0b00);
            rebuildDensity();

            booted = true;
            System.out.println(String.format(Locale.ROOT,
                "[r22] RmlUi production host booted (init=%.1fms docs=%d icons=%d)",
                initNanos / 1e6, DOCS.length, iconPathByItemId.size()));
        } catch (Throwable t) {
            booted = false;
            failure = String.valueOf(t);
            System.err.println("[r22] RmlUi BOOT FAILED: " + t);
            t.printStackTrace();
        } finally {
            initNanos = System.nanoTime() - t0;
        }
    }

    private void stageResource(String rel) throws IOException {
        Path target = stageDir.resolve(rel);
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        try (InputStream in = RmlUi.class.getResourceAsStream("/" + rel)) {
            if (in == null) {
                throw new IOException("missing resource " + rel);
            }
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void stageIfNeeded(String rel) throws IOException {
        Path target = stageDir.resolve(rel);
        if (!Files.exists(target)) {
            stageResource(rel);
        }
    }

    /**
     * Stage a full classpath directory tree. In the dev tree the classpath
     * maps to src/main/resources (walked directly); in packaged builds the
     * rmlui_prod/MANIFEST.txt lists every staged file.
     */
    private void stageTree(String root) throws IOException {
        String cpRoot = System.getProperty("strata.rml.cp", "src/main/resources");
        Path srcDir = Path.of(cpRoot, root);
        if (Files.isDirectory(srcDir)) {
            try (var walk = Files.walk(srcDir)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String rel = root + "/" + srcDir.relativize(p).toString().replace('\\', '/');
                    stageResource(rel);
                }
            }
            return;
        }
        try (InputStream in = RmlUi.class.getResourceAsStream("/" + root + "/MANIFEST.txt")) {
            if (in == null) {
                throw new IOException("staging manifest missing for " + root);
            }
            String txt = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            for (String line : txt.split("\n")) {
                String rel = line.trim();
                if (!rel.isEmpty() && !rel.startsWith("#")) {
                    stageResource(rel);
                }
            }
        }
    }

    // ---- fonts -------------------------------------------------------------------
    // RmlUi resolves font-family by exact string match on the registered
    // family name; single-word names are the proven form (the R13 prototype
    // registered "Strata" the same way).
    private static final String[][] FONTS = {
        // R34: the v6.0 "MONOLITH RIG" tri-voice - Cinzel (monumental serif
        // display/headline, weight 600), Space Grotesk (title/body sans) and
        // JetBrains Mono (tabular label voice), all OFL. Marcellus/Barlow/
        // IBMPlexMono stay registered (back-compat + the boot fallback face
        // law); the v6 theme consumes the three new families. Fallback stays
        // the global 'Strata' (DejaVu) per-glyph fallback.
        {"Cinzel-SemiBold.ttf", "Cinzel", "600"},
        {"SpaceGrotesk-Regular.ttf", "SpaceGrotesk", "400"},
        {"SpaceGrotesk-Medium.ttf", "SpaceGrotesk", "500"},
        {"SpaceGrotesk-SemiBold.ttf", "SpaceGrotesk", "600"},
        {"JetBrainsMono-Regular.ttf", "JetBrainsMono", "400"},
        {"JetBrainsMono-Medium.ttf", "JetBrainsMono", "500"},
        {"Marcellus-Regular.ttf", "Marcellus", "400"},
        {"ChakraPetch-Regular.ttf", "ChakraPetch", "400"},
        {"ChakraPetch-Medium.ttf", "ChakraPetch", "500"},
        {"ChakraPetch-SemiBold.ttf", "ChakraPetch", "600"},
        {"ChakraPetch-Bold.ttf", "ChakraPetch", "700"},
        {"Barlow-Regular.ttf", "Barlow", "400"},
        {"Barlow-Medium.ttf", "Barlow", "500"},
        {"Barlow-SemiBold.ttf", "Barlow", "600"},
        {"Barlow-Bold.ttf", "Barlow", "700"},
        {"IBMPlexMono-Regular.ttf", "IBMPlexMono", "400"},
        {"IBMPlexMono-Medium.ttf", "IBMPlexMono", "500"},
        {"IBMPlexMono-SemiBold.ttf", "IBMPlexMono", "600"},
        {"DejaVuSans.ttf", "Strata", "400"},
        {"DejaVuSans-Bold.ttf", "Strata", "700"},
    };

    private void loadFonts() {
        for (String[] f : FONTS) {
            try {
                stageIfNeeded("fonts/" + f[0]);
            } catch (IOException e) {
                System.err.println("[r22] font staging failed: " + f[0]);
                continue;
            }
            String path = stageDir + "/fonts/" + f[0];
            // The Strata (DejaVu) faces register as GLOBAL per-glyph fallbacks
            // too: the design faces have thin glyph coverage and RmlUi has no
            // per-element family lists (the whole font-family value is one
            // family-map key), so a global fallback is the only mechanism that
            // can fill the gaps.
            boolean fallback = "Strata".equals(f[1]);
            if (!nLoadFont(path, f[1], 0, Integer.parseInt(f[2]), fallback)) {
                System.err.println("[r22] font load failed: " + f[0] + " (family " + f[1] + " " + f[2] + ")");
            }
        }
    }

    /**
     * Numeric itemId -> staged icon texture path. R25 (W-A): blocks (ids
     * < 1000) resolve through BlockRegistry keys too - the original index
     * only walked ItemRegistry, so every dirt/stone/wood/canopy slot in the
     * inventory + hotbar rendered an iconless empty box. Egg cards try the
     * egg_mob_* / egg_* alias spellings before giving up.
     */
    private void buildIconIndex() {
        int found = 0;
        for (int id = 0; id < 60000; id++) {
            var def = bf.game.ItemRegistry.get().def(id);
            if (def == null) continue;
            String p = iconPathForKey(def.key);
            if (!p.isEmpty()) {
                try {
                    stageIfNeeded("rmlui_prod/" + p);
                } catch (IOException e) {
                    continue;
                }
                iconPathByItemId.put(id, p);
                found++;
            }
        }
        // R25 (W-A) BLOCK BRANCH: block items never live in ItemRegistry.def
        // (nameOf documents that since R14) - walk the block registry so every
        // worldgen/buildable block with a staged icon binds it.
        int blocks = bf.game.BlockRegistry.get().count();
        for (int id = 1; id < blocks; id++) {
            if (iconPathByItemId.containsKey(id)) continue;
            var d = bf.game.BlockRegistry.get().def(id);
            if (d == null || d.key == null || d.key.isEmpty()) continue;
            String p = iconPathForKey(d.key);
            if (!p.isEmpty()) {
                try {
                    stageIfNeeded("rmlui_prod/" + p);
                } catch (IOException e) {
                    continue;
                }
                iconPathByItemId.put(id, p);
                found++;
            }
        }
        System.out.println("[r22] icon index: " + found + " ids resolved to captured icons");
        // R32: stage the _missing diagnostic fallback with the real icons -
        // a missing-asset slot must always have a texture to draw (an
        // unstageable src would hand ElementImage another white quad).
        try {
            stageIfNeeded("rmlui_prod/" + MISSING_ICON_PATH);
        } catch (IOException e) {
            System.err.println("[r22] _missing icon staging failed: " + e);
        }
    }

    /** R25 (W-A): one registry key -> staged icon path ("" when unstaged).
     *  Pure classpath truth - the same file the native <img> will load after
     *  staging. Egg keys also try the alias spellings (egg_X <-> egg_mob_X). */
    public static String iconPathForKey(String key) {
        if (key == null || key.isEmpty()) return "";
        if (iconResourceExists(key)) return "tex/items/" + key + ".png";
        if (key.startsWith("egg_")) {
            String alt = key.startsWith("egg_mob_")
                ? "egg_" + key.substring(8)
                : "egg_mob_" + key.substring(4);
            if (iconResourceExists(alt)) return "tex/items/" + alt + ".png";
        }
        return "";
    }

    static boolean iconResourceExists(String key) {
        try (InputStream in = RmlUi.class.getResourceAsStream(
                "/rmlui_prod/tex/items/" + key + ".png")) {
            return in != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** R25: headless resolution probe (battery) - how many item + block ids
     *  resolve to staged icons through the exact boot-time rules. */
    public static int headlessResolvedIconCount() {
        int n = 0;
        for (int id = 0; id < 60000; id++) {
            var def = bf.game.ItemRegistry.get().def(id);
            if (def != null && !iconPathForKey(def.key).isEmpty()) n++;
        }
        int blocks = bf.game.BlockRegistry.get().count();
        for (int id = 1; id < blocks; id++) {
            if (bf.game.ItemRegistry.get().def(id) != null) continue; // counted above
            var d = bf.game.BlockRegistry.get().def(id);
            if (d != null && !iconPathForKey(d.key).isEmpty()) n++;
        }
        return n;
    }

    /** Icon path for an item id.
     *  R32 (regression C): id 0 - the empty-slot sentinel Screens.slotMap
     *  pushes - stays "" so the slot renders its intentional empty
     *  presentation (the RML img carries data-if="r.s3 != ''"). A REAL id
     *  with no staged art (eggs, unknown ids) returns MISSING_ICON_PATH
     *  instead of "": an empty src still made ElementImage emit a white
     *  untextured 44x44 quad (the R31 gate's 42 inventory blobs), so a
     *  broken ASSET is now visible and distinct from an empty slot. */
    public static String iconPath(int itemId) {
        if (itemId == 0) return "";
        RmlUi ui = instance;
        String p = ui == null ? null : ui.iconPathByItemId.get(itemId);
        if (p == null) {
            // Headless (no booted host) or an id the boot index skipped:
            // the same registry + classpath rules buildIconIndex walks,
            // resolved for one id and cached (the held ghost re-asks every
            // frame; classpath truth never changes inside a session).
            p = resolveIconPathCached(itemId);
        }
        if (!p.isEmpty()) return p;
        reportMissingIcon(itemId);
        return MISSING_ICON_PATH;
    }

    // ---- R32: the missing-asset diagnostic ----------------------------------
    private static final Map<Integer, String> resolvedIconCache = new HashMap<>();
    private static final HashSet<Integer> reportedMissingIcons = new HashSet<>();

    /** R32: the registry key an item id resolves to ("" when neither
     *  registry knows the id). Mirrors the buildIconIndex walk order:
     *  ItemRegistry first, BlockRegistry for block-range ids only (its def
     *  list is index-bounded - the boot walk never queries past count()). */
    static String iconKeyFor(int itemId) {
        var def = bf.game.ItemRegistry.get().def(itemId);
        if (def != null) return def.key == null ? "" : def.key;
        int blocks = bf.game.BlockRegistry.get().count();
        if (itemId > 0 && itemId < blocks) {
            var d = bf.game.BlockRegistry.get().def(itemId);
            if (d != null && d.key != null && !d.key.isEmpty()) return d.key;
        }
        return "";
    }

    /** R32: single-id mirror of the buildIconIndex rules - pure registry +
     *  classpath truth, so the icon law is testable with no GL context (the
     *  R25/R28 headless battery pattern). Only resolves REAL staged PNGs;
     *  the _missing decision is made by iconPath at query time. */
    static String resolveIconPathCached(int itemId) {
        String cached = resolvedIconCache.get(itemId);
        if (cached != null) return cached;
        String key = iconKeyFor(itemId);
        String p = key.isEmpty() ? "" : iconPathForKey(key);
        resolvedIconCache.put(itemId, p);
        return p;
    }

    /** R32: ONE stderr line per distinct broken id per session (the held
     *  ghost re-resolves every frame - never a spam). The empty-slot id 0
     *  never reports: that resolution is intentional, not a broken asset. */
    private static void reportMissingIcon(int itemId) {
        if (!reportedMissingIcons.add(itemId)) return;
        System.err.println("[rml-icon] MISSING ASSET: id=" + itemId
            + " key=" + iconKeyFor(itemId)
            + " src=\"\" -> fallback=" + MISSING_ICON_PATH
            + " (no staged PNG)");
    }

    // ============================================================================
    // stack semantics (KitApp-compatible)
    // ============================================================================
    @Override
    public boolean booted() {
        return booted;
    }

    @Override
    public boolean failed() {
        return !booted && !failure.isEmpty();
    }

    @Override
    public String failure() {
        return failure;
    }

    @Override
    public boolean active() {
        return booted && !stack.isEmpty();
    }

    @Override
    public String current() {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    @Override
    public int stackDepth() {
        return stack.size();
    }

    @Override
    public void show(String screen) {
        if (!booted) return;
        stack.clear();
        push(screen);
    }

    @Override
    public void push(String screen) {
        if (!booted || screen == null) return;
        stack.add(screen);
        openScreen(screen);
    }

    /** Show the document for a Kit screen id (settings tabs share one doc). */
    private void openScreen(String kitScreen) {
        String doc = SETTINGS_TABS.contains(kitScreen) ? "settings" : kitScreen;
        if (SETTINGS_TABS.contains(kitScreen)) {
            pushText("settings.tab", kitScreen);
        }
        nShow(doc, 0b11); // exclusive show + focus
        // R30: the exclusive show hides every other document (bridge law),
        // including the tooltip overlay - re-assert it so hover tooltips stay
        // live on the newly opened screen (same coexistence law as toasts).
        nShow("tooltip", 0b00);
        // R36 FIX (held-stack ghost): the exclusive show also hides the GHOST
        // overlay, but the Java ghostShown flag stayed true - so a stack pick
        // up followed by ANY screen switch turned the held stack invisible on
        // the cursor (the operator's 'items stuck in the inventory' report;
        // the stack itself was safe). Re-assert the ghost the same way - the
        // ghost's own visibility gate (ui.heldVisible) still controls content.
        if (ghostShown) nShow("ghost", 0b00);
        // R36: same law for the console overlay (it outlives screens).
        if (consoleShown) nShow("console", 0b00);
        // R30: a screen switch hides the hovered rows without firing their
        // mouseout (the doc is hidden, not un-hovered), so a tooltip lit on
        // the previous screen would float stale over the new one (proven:
        // the ui-scale evidence captures carried a lit Field-Bench tooltip
        // from the crafting step). Clear the shared tooltip state on every
        // screen open - the new screen's rows relight it on their own hover.
        pushNum("ui.tipVisible", 0.0);
        bf.ui.prod.Screens.onOpen(kitScreen);
        syncScreenBindings(kitScreen);
    }

    @Override
    public void pop() {
        if (!booted || stack.isEmpty()) return;
        Ui.returnHeldToInventory();
        String popped = stack.remove(stack.size() - 1);
        // R29 (modal hygiene): every exit from the confirm doc must reset
        // the generic-confirm state, or a cancelled NEW WORLD confirm
        // poisons the next display-mode confirm footer.
        if ("confirm".equals(popped)) {
            bf.ui.prod.Screens.resetConfirmState();
        }
        if (!stack.isEmpty()) {
            openScreen(current());
        } else {
            nHide(SETTINGS_TABS.contains(popped) ? "settings" : popped);
        }
    }

    @Override
    public void close() {
        if (!booted) return;
        Ui.returnHeldToInventory();
        for (String s : stack) {
            // R29 (modal hygiene): same reset as pop() for the stack-clearing
            // exit (nav.continue / Ui.close() paths).
            if ("confirm".equals(s)) {
                bf.ui.prod.Screens.resetConfirmState();
            }
            nHide(SETTINGS_TABS.contains(s) ? "settings" : s);
        }
        stack.clear();
    }

    @Override
    public void escape() {
        if ("machine".equals(current()) && !displayConfirmVisible) {
            closeMachineFromUi();
            return;
        }
        if (displayConfirmVisible) {
            bf.ui.kit.DisplayService.get().restore();
            displayConfirmVisible = false;
            pop();
            return;
        }
        // R29 (nested modal): the armor FITTING picker is modal to its own
        // screen - ESC must close the picker first, not the whole armor
        // screen (and the model state must go through the real action so
        // the stale COMPARE card clears too).
        if ("armor".equals(current())) {
            Object pickerOpen = KitDocument.MODEL.get("armor.pickerOpen");
            if (Boolean.TRUE.equals(pickerOpen)) {
                handleUiEvent("armor", "", "armor.pickerClose", null, -1, 0, 0, 0);
                return;
            }
        }
        if (stack.size() > 1) {
            pop();
        } else {
            close();
        }
    }

    @Override
    public void openPauseOrClose() {
        if (active()) {
            escape();
        } else {
            show("pause");
        }
    }

    @Override
    public void clearTransientPointer() {
        // STAGE-2 FIX: never tick the native context from a host that is not
        // fully booted (the pre-boot call path through InputController).
        if (!booted) return;
        nMouseLeave();
    }

    // ============================================================================
    // per-frame: model refresh -> diff push -> native update
    // ============================================================================
    @Override
    public void update(float dt) {
        if (!booted) return;
        Ui.ageToasts(dt);
        // R25: the display-confirm countdown (KitApp parity). The 12-second
        // auto-restore previously ONLY ticked inside KitApp.update - with this
        // host live the countdown never ran, so an ignored confirm modal kept
        // the candidate mode (and the confirm screen) up forever. The registry
        // rows are reverted with the window so the dirty chip never lies.
        if (displayConfirmVisible && bf.ui.kit.DisplayService.get().tickConfirm()) {
            try {
                bf.gfx.SettingsRegistry.revertDisplayFamily();
            } catch (Throwable ignore) {
            }
            Ui.notify("DISPLAY", "UNCHANGED - PREVIOUS MODE RESTORED");
            displayConfirmVisible = false;
            if ("confirm".equals(current())) {
                pop();
            }
        }
        if (!stack.isEmpty()) {
            String kitScreen = current();
            if (SETTINGS_TABS.contains(kitScreen)) {
                String tab = pushedText.getOrDefault("settings.tab", "graphics");
                try {
                    bf.ui.prod.Screens.bindFrame(tab);
                } catch (Throwable t) {
                    oncePerSecondError("bindFrame", t);
                }
            } else if (!"toasts".equals(kitScreen) && !"ghost".equals(kitScreen)) {
                try {
                    bf.ui.prod.Screens.bindFrame(kitScreen);
                } catch (Throwable t) {
                    oncePerSecondError("bindFrame", t);
                }
            }
        }
        // R36: the console overlay binds outside the stack vocabulary - it
        // must refresh even with an empty stack (it renders over gameplay).
        if (consoleShown) {
            try {
                bf.ui.prod.Screens.bindConsole();
            } catch (Throwable t) {
                oncePerSecondError("bindConsole", t);
            }
        }
        pollMachineScreen();
        pushModel();
        updateHeldGhost();
        // R38 (Issue 8 step 7 - bound native RmlUi updates): nUpdate ran EVERY
        // frame of pure gameplay with nothing RmlUi-owned on screen and
        // measured 150-190 ms native stalls under streaming load (the R38
        // perf log's renderSubmit hitches at RmlUi.nUpdate). The gate mirrors
        // the render() gate exactly (stack empty + console closed = nothing
        // RmlUi-visible paints) plus a one-frame grace so a close tween that
        // started on the last visible frame can finish. The boot doc and
        // every screen/console/toast/ghost overlay state all set stack/
        // consoleShown (toasts/ghost only ever appear behind an open screen,
        // per the R37 render-gate law).
        if (!stack.isEmpty() || consoleShown) {
            uiIdleFrames = 0;
            nUpdate(dt);
        } else if (uiIdleFrames < 1) {
            uiIdleFrames++;
            nUpdate(dt);
        } else {
            nUpdateSkips++;
        }
    }

    private int uiIdleFrames;
    private long nUpdateSkips;

    /** R38 evidence: native RmlUi updates skipped while nothing RmlUi-owned
     * is visible (the gameplay-frame stall budget this round recovered). */
    public long nUpdateSkipCount() {
        return nUpdateSkips;
    }

    /**
     * The machine workspace is opened by the ENGINE (right-click on a grid
     * block sets GameState.machineOpen); the host mirrors that state into the
     * screen stack and binds the REAL machine telemetry every frame. E/ESC
     * close through the same state so the legacy input path and this host can
     * never disagree.
     */
    private void pollMachineScreen() {
        var svc = Ui.services();
        if (svc == null || svc.state() == null) return;
        var st = svc.state();
        if (st.machineOpen) {
            String key = machineKeyAt(st);
            if (key == null) return;
            if (!"machine".equals(current())) {
                bf.ui.prod.MachineScreens.open(key);
                push("machine");
            }
            bf.ui.prod.MachineScreens.bind(key);
        } else if ("machine".equals(current())) {
            bf.ui.prod.MachineScreens.close();
            pop();
        }
    }

    /** The machine def key at the tracked position (null when unresolvable). */
    private String machineKeyAt(bf.game.GameState st) {
        try {
            var p = Ui.services().player();
            if (p == null) return null;
            var w = p.world();
            if (w == null || w.electrical == null) return null;
            int block = w.getBlock(st.machineX, st.machineY, st.machineZ);
            if (block <= 0) return null;
            var def = w.electrical.machineDef(block);
            return def == null ? null : def.key;
        } catch (Throwable t) {
            return null;
        }
    }

    private long lastErrNanos;
    private String lastErrKey;

    private void oncePerSecondError(String key, Throwable t) {
        long now = System.nanoTime();
        if (key.equals(lastErrKey) && now - lastErrNanos < 1_000_000_000L) return;
        lastErrKey = key;
        lastErrNanos = now;
        System.err.println("[r22] " + key + " error: " + t);
    }

    /** Model diff -> native slots (revision-gated, change-detected). */
    private void pushModel() {
        long t0 = System.nanoTime();
        pushToasts();
        KitDocument.Model model = KitDocument.MODEL;
        if (model.revision() != lastModelRevision) {
            lastModelRevision = model.revision();
            lastPushCount = 0;
            for (Map.Entry<String, Object> e : model.entries()) {
                String path = e.getKey();
                Object v = e.getValue();
                if (v == null) continue;
                if (PROTOTYPE_OWNED.contains(path)) continue; // the R13 host binds these natively
                if (v instanceof List<?> list) {
                    if (isSettingsRows(path)) {
                        pushSettingRows(path, list);
                    } else if ("codex.entries".equals(path)) {
                        pushCodexRows(path, list);
                    } else {
                        pushRowsGeneric(path, list);
                    }
                } else if (v instanceof Boolean b) {
                    pushNum(path, b ? 1.0 : 0.0);
                } else if (v instanceof Number n) {
                    double val = n.doubleValue();
                    pushNum(path, val);
                    String iconSlot = ICON_ID_SLOTS.get(path);
                    if (iconSlot != null) {
                        pushText(iconSlot, iconPath((int) val));
                    }
                } else {
                    pushText(path, String.valueOf(v));
                }
                lastPushCount++;
            }
        }
        updateHeldGhost();
        lastPushNanos = System.nanoTime() - t0;
    }

    private static boolean isSettingsRows(String path) {
        return path.endsWith(".rows") && path.startsWith("set.");
    }

    private void pushText(String path, String value) {
        String prev = pushedText.get(path);
        if (value.equals(prev)) return;
        pushedText.put(path, value);
        nSet(path, value);
    }

    private void pushNum(String path, double value) {
        Double prev = pushedNum.get(path);
        if (prev != null && prev == value) return;
        pushedNum.put(path, value);
        nSetNum(path, value);
    }

    // ---- row packing -------------------------------------------------------------
    // units \u001F, fields \u001E, options \u001D (matches the native protocol)
    private static final char UNIT = '\u001F';
    private static final char FIELD = '\u001E';
    private static final char OPT = '\u001D';

    private static String clean(String s) {
        if (s == null) return "";
        if (s.indexOf(UNIT) >= 0 || s.indexOf(FIELD) >= 0 || s.indexOf(OPT) >= 0) {
            return s.replace(UNIT, ' ').replace(FIELD, ' ').replace(OPT, ' ');
        }
        return s;
    }

    private void pushRowsGeneric(String path, List<?> rows) {
        StringBuilder sb = new StringBuilder(Math.max(64, rows.size() * 64));
        List<Map<String, Object>> snap = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Object o = rows.get(i);
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (sb.length() > 0) sb.append(UNIT);
            String iconFile = "";
            Object icon = m.get("icon");
            if (icon instanceof Number nId) {
                iconFile = iconPath(nId.intValue());
            }
            sb.append(clean(str(m.get("name"), m.get("label"), m.get("title"), m.get("action")))).append(FIELD);
            sb.append(clean(str(m.get("count"), m.get("short"), m.get("qty"), m.get("key"), m.get("label")))).append(FIELD);
            sb.append(clean(str(m.get("desc"), m.get("body"), m.get("help"), m.get("key"), m.get("state")))).append(FIELD);
            sb.append(iconFile.isEmpty() ? clean(str(m.get("iconFile"), m.get("path"))) : iconFile).append(FIELD);
            sb.append(clean(str(m.get("tierLine"), m.get("era"), m.get("station"), m.get("typeLine")))).append(FIELD);
            sb.append(clean(str(m.get("specLine"), m.get("mk"), m.get("set"), m.get("badge"))));
            sb.append(FIELD).append(num(d(m.get("progress"), m.get("value"), m.get("dur"))));
            sb.append(FIELD).append(num(d(m.get("min"), m.get("have"))));
            sb.append(FIELD).append(num(d(m.get("max"), m.get("need"))));
            sb.append(FIELD).append(num(d(m.get("step"))));
            sb.append(FIELD).append(lng(d(m.get("slotIndex"), m.get("itemIndex"), m.get("index"),
                m.get("sel"), m.get("empty"), m.get("rowConflict"))));
            sb.append(FIELD).append(lng(d(m.get("selected"), m.get("selIndex"), m.get("optSel"),
                m.get("sel"), m.get("rebinding"))));
            snap.add(m);
        }
        pushRows(path, sb.toString(), snap);
    }

    /**
     * Codex entries: the guide renderer grammar (headers / paragraphs /
     * keybind cards / item-machine cards / mob cards / gaps). The entry KIND
     * lands in i0: 0 header, 1 para, 2 keys, 3 card, 4 mob, 5 gap.
     */
    private void pushCodexRows(String path, List<?> rows) {
        StringBuilder sb = new StringBuilder(Math.max(64, rows.size() * 64));
        List<Map<String, Object>> snap = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Object o = rows.get(i);
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (sb.length() > 0) sb.append(UNIT);
            int kind = 1;
            if (bool(m.get("isHeader"))) kind = 0;
            else if (bool(m.get("isKeys"))) kind = 2;
            else if (bool(m.get("isMob"))) kind = 4;
            else if (bool(m.get("isGap"))) kind = 5;
            else if (bool(m.get("isCard"))) kind = 3;
            String iconFile = "";
            Object icon = m.get("icon");
            if (icon instanceof Number nId) {
                iconFile = iconPath(nId.intValue());
            }
            sb.append(clean(str(m.get("title"), m.get("name"), m.get("label")))).append(FIELD);
            sb.append("").append(FIELD);
            sb.append(clean(str(m.get("text"), m.get("desc")))).append(FIELD);
            sb.append(iconFile).append(FIELD);
            sb.append("").append(FIELD);
            sb.append(clean(str(m.get("badge"))));
            sb.append(FIELD).append("0").append(FIELD).append("0").append(FIELD).append("0").append(FIELD).append("0");
            sb.append(FIELD).append(kind);
            sb.append(FIELD).append(bool(m.get("hasBadge")) ? 1 : 0);
            snap.add(m);
        }
        pushRows(path, sb.toString(), snap);
    }

    private static boolean bool(Object o) {
        return Boolean.TRUE.equals(o);
    }

    /** Settings rows carry the option list; dedicated field order. */
    private void pushSettingRows(String path, List<?> rows) {
        StringBuilder sb = new StringBuilder(Math.max(64, rows.size() * 128));
        List<Map<String, Object>> snap = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Object o = rows.get(i);
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (sb.length() > 0) sb.append(UNIT);
            sb.append(clean(str(m.get("id")))).append(FIELD);
            sb.append(clean(str(m.get("label")))).append(FIELD);
            sb.append(clean(str(m.get("help")))).append(FIELD);
            sb.append(clean(str(m.get("type")))).append(FIELD);
            sb.append(clean(str(m.get("valueText")))).append(FIELD);
            sb.append(clean(str(m.get("extra"), m.get("restart"))).equals("true") ? "RESTART" : clean(str(m.get("extra"))));
            sb.append(FIELD).append(num(d(m.get("value"))));
            sb.append(FIELD).append(num(d(m.get("min"))));
            sb.append(FIELD).append(num(d(m.get("max"))));
            sb.append(FIELD).append(num(d(m.get("step"))));
            sb.append(FIELD).append(lng(d(m.get("index"))));
            sb.append(FIELD).append(lng(d(m.get("selected"))));
            Object opts = m.get("options");
            if (opts instanceof List<?> list && !list.isEmpty()) {
                sb.append(FIELD);
                for (int k = 0; k < list.size(); k++) {
                    if (k > 0) sb.append(OPT);
                    sb.append(clean(String.valueOf(list.get(k))));
                }
            }
            snap.add(m);
        }
        pushRows(path, sb.toString(), snap);
    }

    private void pushRows(String path, String packed, List<Map<String, Object>> snap) {
        String prev = pushedText.get("#rows:" + path);
        if (packed.equals(prev)) return;
        pushedText.put("#rows:" + path, packed);
        if (snap != null) {
            rowSnapshot.put(path, snap);
        }
        nSetRows(path, packed);
    }

    private static String num(double d) {
        if (Double.isNaN(d)) return "0";
        if (d == Math.rint(d) && Math.abs(d) < 1e9) {
            return String.valueOf((long) d);
        }
        return String.format(Locale.ROOT, "%.3f", d);
    }

    private static String lng(double d) {
        return Double.isNaN(d) ? "-1" : String.valueOf((long) d);
    }

    private static String str(Object... candidates) {
        for (Object c : candidates) {
            if (c instanceof Boolean) {
                continue; // booleans feed the int channels only - never text
            }
            if (c != null) {
                String s = String.valueOf(c);
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }

    private static double d(Object... candidates) {
        for (Object c : candidates) {
            if (c instanceof Number n) return n.doubleValue();
            if (c instanceof Boolean b) return b ? 1 : 0;
        }
        return Double.NaN;
    }

    // ============================================================================
    // event routing (native -> Screens)
    // ============================================================================
    public static final int FWD_CLICK = 0;
    public static final int FWD_CHANGE = 1;
    public static final int FWD_TEXTINPUT = 2;
    public static final int FWD_SUBMIT = 3;

    /**
     * STAGE-3A: the documents carry underscore action ids
     * (data-action="inv_cat.all", "set_apply", "set_row.toggle"), while
     * the Screens action router speaks the dotted family
     * ("inv.cat.all", "set.apply", "set.row.toggle") - the two spellings
     * existed side by side since Stage 1 and nothing ever bridged them
     * (invisible because click forwarding itself was dead). The namespace
     * separator is the FIRST underscore before the first dot.
     */
    private static String normalizeAction(String a) {
        if (a == null) return null;
        int u = a.indexOf('_');
        if (u <= 0) return a;               // no underscore / leading underscore
        int d = a.indexOf('.');
        if (d >= 0 && d < u) return a;       // already dotted ("nav.continue")
        return a.substring(0, u) + '.' + a.substring(u + 1);
    }

    /**
     * Called by the native bridge (render thread). JNI contract (R28-verify
     * F2): (doc, id, action, value, index, type, button, mods)V - the native
     * forwarder passes the mouse button and the GLFW-bit modifier state
     * (SHIFT=1, CONTROL=2, ALT=4, SUPER=8) captured at press time.
     */
    public static void onUiEvent(String doc, String id, String action, String value,
                                 int index, int type, int button, int mods) {
        RmlUi ui = instance;
        if (ui == null || !ui.booted) return;
        ui.handleUiEvent(doc, id, action == null ? null : normalizeAction(action),
            value, index, type, button, mods);
    }

    private void handleUiEvent(String doc, String id, String action, String value,
                               int index, int type, int button, int mods) {
        switch (action == null ? "" : action) {
            case "set.row.toggle" -> bf.ui.prod.Screens.onSettingValue(id, Boolean.class, null);
            case "set.row.option" -> bf.ui.prod.Screens.onSettingValue(id, String.class, value);
            case "set.row.slider" -> {
                double v;
                try {
                    v = Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    return;
                }
                bf.ui.prod.Screens.onSettingValue(id, Double.class, v);
            }
            case "ui.search" -> {
                String elValue = nGetAttribute(doc, id, "value");
                String q = elValue == null ? "" : elValue;
                if ("search-inv".equals(id)) {
                    bf.ui.prod.Screens.setInvSearch(q);
                } else if ("search-craft".equals(id)) {
                    bf.ui.prod.Screens.setCraftSearch(q);
                } else if ("search-set".equals(id)) {
                    KitDocument.MODEL.set("set.search", q);
                }
            }
            case "confirm.keep" -> {
                if (displayConfirmVisible) {
                    finishDisplayConfirm(true);
                } else {
                    bf.ui.prod.Screens.onAction("confirm.keep", null, -1, button, mods);
                }
            }
            case "confirm.revert" -> {
                if (displayConfirmVisible) {
                    finishDisplayConfirm(false);
                } else {
                    bf.ui.prod.Screens.onAction("confirm.revert", null, -1, button, mods);
                }
            }
            default -> {
                // the real action router: nav.*, pause.*, inv.*, craft.*,
                // armor.*, codex.*, kb.* - exactly the Kit contract
                try {
                    bf.ui.prod.Screens.onAction(action, null, index, button, mods);
                } catch (Throwable t) {
                    oncePerSecondError("onAction", t);
                }
            }
        }
    }

    // ============================================================================
    // input
    // ============================================================================
    @Override
    public void mouseMove(float x, float y) {
        if (!booted) return; // STAGE-2: no native ticks unless fully booted
        ghostX = (int) x;
        ghostY = (int) y;
        nMouseMoved((int) x, (int) y);
    }

    @Override
    public void mouseDown(int button, int mods) {
        if (!booted) return;
        // R28-verify F2: mods ride into the core now (the bridge repacks them
        // onto every forwarded event) - shift-click quick-move needs this.
        nMouseButtonDownMods(button, mods);
    }

    @Override
    public void mouseUp(int button) {
        if (!booted) return;
        nMouseButtonUp(button);
    }

    @Override
    public boolean key(int glfwKey, int mods) {
        if (!booted) return false;
        if ("machine".equals(current()) && glfwKey == 69 /* GLFW_KEY_E */) {
            closeMachineFromUi();
            return true;
        }
        return nKeyDown(glfwKey, mods);
    }

    /** E/ESC on the machine workspace: one close path for both hosts. */
    private void closeMachineFromUi() {
        var svc = Ui.services();
        if (svc != null && svc.state() != null) {
            svc.state().machineOpen = false;
        }
        bf.ui.prod.MachineScreens.close();
        pop();
    }

    @Override
    public void text(int codepoint) {
        if (!booted) return;
        nTextInput(new String(Character.toChars(codepoint)));
    }

    @Override
    public void scroll(int delta) {
        if (!booted) return;
        nScroll(delta);
    }

    @Override
    public void gamepadFocus(int dirKey) {
        if (!booted) return;
        nKeyDown(dirKey, 0);
    }

    @Override
    public void gamepadActivate() {
        if (!booted) return;
        nKeyDown(257 /* GLFW_KEY_ENTER */, 0);
    }

    @Override
    public void gamepadCancel() {
        if (!booted) return;
        nKeyDown(256 /* GLFW_KEY_ESCAPE */, 0);
    }

    @Override
    public void gamepadTab(boolean forward) {
        if (!booted) return;
        nKeyDown(258 /* GLFW_KEY_TAB */, forward ? 0 : 1 /* GLFW_MOD_SHIFT */);
    }

    @Override
    public void gamepadTabGroup(int dir) {
        if (!booted) return;
        nKeyDown(dir < 0 ? 263 : 262, 0);
    }

    @Override
    public void gamepadScroll(float dy) {
        if (!booted) return;
        if (dy != 0) {
            nScroll((int) Math.signum(dy));
        }
    }

    @Override
    public void onGamepad(boolean connected, String name) {
        pushText("pause.gamepad", connected ? "PAD: " + name : "PAD: -");
    }

    // ============================================================================
    // render
    // ============================================================================
    @Override
    public void render() {
        // R37 FIX (operator: "NOTHING IS CURRENTLY SHOWING WHEN I CLICK THE
        // '/' SHORTCUT"): the console overlay renders over GAMEPLAY with an
        // EMPTY screen stack - the old stack.isEmpty() gate made the console
        // open, accept blind typing and EXECUTE commands, but never PAINT.
        // The gameplay veil stays stack-gated (renderVeil below); the
        // overlays that legitimately own a frame with no screen on the
        // stack are exactly consoleShown (toasts/ghost only ever appear
        // behind an open screen and stay covered by the active() path).
        if (!booted || (stack.isEmpty() && !consoleShown)) return;
        long t0 = System.nanoTime();
        nRender();
        paintArmorPaperDoll();
        lastRenderNanos = System.nanoTime() - t0;
        if (Double.isNaN(emaRenderNanos)) {
            emaRenderNanos = lastRenderNanos;
        } else {
            emaRenderNanos = emaRenderNanos * 0.992 + lastRenderNanos * 0.008;
        }
    }

    @Override
    public void renderVeil() {
        if (!booted || stack.isEmpty()) return;
        try {
            if (veil2d == null) {
                veil2d = new bf.gfx.Ui2D(new bf.gfx.Shader("hud"));
            }
            float[] tint = bf.ui.UiTheme.rgba("veilTint");
            String c = current();
            boolean liveWorkspace = "inventory".equals(c) || "armor".equals(c)
                || "crafting".equals(c) || "character".equals(c) || "codex".equals(c)
                || "machine".equals(c);
            // R36 GLASS LAW: the pause veil is SEMI-TRANSLUCENT so the frozen
            // world reads through the menu (the design intent the R34 opaque
            // v6-draft backdrop silently reverted). The backdrop blur pass
            // (Renderer.drawGlassBlur) softens the world behind the glass;
            // without it the same alpha still shows the live frame.
            float alpha = liveWorkspace ? 0.62F : ("pause".equals(c) ? 0.45F : 0.62F);
            veil2d.begin(fbW, fbH);
            veil2d.rect(0.0F, 0.0F, fbW, fbH, tint[0], tint[1], tint[2], alpha);
            veil2d.end();
        } catch (Throwable t) {
            System.err.println("[r22] veil failed: " + t);
        }
    }

    private bf.gfx.Ui2D veil2d;

    /** R29 FIX (armor paperdoll parity): the Kit host paints the live 3D
     * paperdoll into its doll rect (KitApp.paintPaperDoll), but this host
     * rendered the armor screen's doll-area as an EMPTY inset box while
     * its caption claimed live compositing. After the native UI pass,
     * paint the REAL doll (the same Main.renderPaperDoll service) through
     * the element's own computed rect: visible bounds, focus bounds and
     * hit-test bounds stay identical because the rect comes from the same
     * native layout the click path uses. */
    private void paintArmorPaperDoll() {
        if (!"armor".equals(current())) return;
        var svc = Ui.services();
        if (svc == null) return;
        try {
            float[] box = elementBox("armor", "doll-area");
            if (box == null || box[2] < 16 || box[3] < 16) return;
            // R29 FIX (transform offset): the bridge's GetAbsoluteOffset is a
            // PRE-TRANSFORM layout offset - the 960px shell wrapper centers
            // itself with left:50% + translateX(-50%), so the reported offset
            // sits SHELL_W/2 right of where the chrome actually renders.
            // visual = reported - SHELL_W/2 for every shell-width document.
            // R30: the shells are dp units now, so the wrapper renders at
            // SHELL_W * effectiveDensity px - the correction scales with it.
            float dens = Math.max(0.5f, effectiveDensity);
            float x = box[0] - (SHELL_W * dens) / 2.0f;
            float y = box[1];
            if (System.nanoTime() - lastDollBoxLogNanos > 5_000_000_000L) {
                lastDollBoxLogNanos = System.nanoTime();
                System.out.println("[r29] doll-area raw box=" + box[0] + "," + box[1] + " " + box[2]
                    + "x" + box[3] + " -> corrected x=" + x);
            }
            var doll = svc.designBridge();
            if (doll == null) return;
            // inset by the panel border so the native chrome stays visible
            doll.renderPaperDoll(x + 3, y + 3, box[2] - 6, box[3] - 6,
                fbW, fbH, svc.equipment());
        } catch (Throwable t) {
            // a broken doll must never take the armor screen down
            // (same containment law as KitApp.paintPaperDoll)
        }
    }

    private long lastDollBoxLogNanos;

    // ---- toasts --------------------------------------------------------------------
    private void pushToasts() {
        var toasts = Ui.toastSnapshot();
        StringBuilder sb = new StringBuilder();
        for (var t : toasts) {
            if (sb.length() > 0) sb.append(UNIT);
            sb.append(clean(t.title)).append(FIELD).append(clean(t.body));
        }
        pushRows("ui.toasts", sb.toString(), null);
        if (toasts.isEmpty() && wasToastsVisible) {
            nHide("toasts");
            wasToastsVisible = false;
        } else if (!toasts.isEmpty() && !wasToastsVisible) {
            nShow("toasts", 0b00);
            wasToastsVisible = true;
        }
    }

    private boolean wasToastsVisible;

    // ---- held ghost ---------------------------------------------------------------
    private void updateHeldGhost() {
        var h = Ui.heldStack();
        boolean held = h != null && !h.isEmpty();
        // STAGE-3A: the ghost document gates its content on ui_heldVisible
        // (data-visible="ui_heldVisible == 1") - push the real state, not
        // just the nShow/nHide of the overlay document.
        pushNum("ui.heldVisible", held ? 1.0 : 0.0);
        // R33: the reduced-motion class law. CHANGE-GATED on purpose: a raw
        // MODEL.set every frame would bump the revision counter and force
        // the per-frame push scan - the row flips rarely, so the push rides
        // the heldVisible cadence with a private edge detector. When it
        // flips, every document body carries data-class-reduced-motion and
        // gains the class the same frame: the .reduced-motion * rule
        // (transition:none; animation:none) takes over the flow pulses.
        boolean rm = bf.gfx.Settings.get().bool("reducedMotion", false);
        if (rm != lastReducedMotion) {
            lastReducedMotion = rm;
            KitDocument.MODEL.set("ui.reducedMotion", rm ? 1 : 0);
        }
        if (!held) {
            if (ghostShown) {
                nHide("ghost");
                ghostShown = false;
            }
            return;
        }
        if (!ghostShown) {
            nShow("ghost", 0b00);
            ghostShown = true;
        }
        pushText("ui.heldIcon", iconPath(h.itemId));
        pushText("ui.heldName", heldName(h));
        pushText("ui.heldCount", h.count > 1 ? String.valueOf(h.count) : "");
        if (ghostX >= 0) {
            nSetAttribute("ghost", "ghost", "style",
                "position: absolute; left: " + (ghostX - 24) + "px; top: " + (ghostY - 24) + "px;");
        }
    }

    private static String heldName(bf.game.ItemStack h) {
        return bf.ui.prod.Screens.itemName(h.itemId) + " x" + h.count;
    }

    // ============================================================================
    // display confirm transaction
    // ============================================================================
    @Override
    public void beginDisplayConfirm() {
        if (bf.ui.kit.DisplayService.get().applyCandidate()) {
            displayConfirmVisible = true;
            push("confirm");
        } else {
            Ui.notify("DISPLAY", "MODE REJECTED: " + bf.ui.kit.DisplayService.get().lastError());
        }
    }

    @Override
    public void finishDisplayConfirm(boolean keep) {
        if (keep) {
            bf.ui.kit.DisplayService.get().confirm();
            Ui.notify("DISPLAY", "MODE KEPT: " + bf.ui.kit.DisplayService.get().candidateLabel());
        } else {
            bf.ui.kit.DisplayService.get().restore();
            Ui.notify("DISPLAY", "PREVIOUS MODE RESTORED");
        }
        displayConfirmVisible = false;
        if ("confirm".equals(current())) {
            pop();
        }
    }

    public boolean displayConfirmVisible() {
        return displayConfirmVisible;
    }

    // ============================================================================
    // density (R25: the R14B P0.5 overflow-cap law, RMLUi host edition)
    // ============================================================================
    /** The largest production shell, in design px: the settings panel is a
     *  fixed 960x640; the inventory/crafting shells are 960 wide with
     *  height-adaptive columns. The cap guarantees those shells can never
     *  outgrow the window at any OS-DPI x UI-scale combination. */
    public static final float SHELL_W = 960.0f;
    public static final float SHELL_H = 640.0f;

    /** Pure density law (headless-pinnable): registry uiScale x OS dpi ratio,
     *  capped so the fixed shells always fit the window. KitApp has held the
     *  same law since R14B; the RML host previously pushed the raw OS ratio
     *  and ignored display.uiScale entirely, so 125-150% scaling on Windows
     *  pushed the fixed panels past the window edges (the operator's
     *  "settings UI overflows" report). */
    public static float cappedDensity(float registryUiScale, float osDpiRatio, int w, int h) {
        // R36 small-window law: the 0.5 floor kept a 960x640dp shell LARGER
        // than any window under ~504x344 (the unverified % clamp had to catch
        // it alone). The floor now drops to 0.32 so the density cap alone fits
        // the shell down to ~322x232px - settings can never paint past the
        // framebuffer at any supported size.
        float want = Math.max(0.5f, Math.max(0.5f, registryUiScale) * Math.max(1.0f, osDpiRatio));
        if (w > 0 && h > 0) {
            float capW = Math.max(0.32f, (w - 24.0f) / SHELL_W);
            float capH = Math.max(0.32f, (h - 24.0f) / SHELL_H);
            want = Math.min(want, Math.min(capW, capH));
        }
        return Math.max(0.32f, want);
    }

    private void rebuildDensity() {
        float eff = cappedDensity(registryScale, dpiRatio, fbW, fbH);
        if (eff != effectiveDensity) {
            effectiveDensity = eff;
            nSetDensity(eff);
        }
    }

    /** R30: the live density (probes/gate read this to prove the uiScale
     *  law end to end; -1.0 before the first rebuild). */
    public float effectiveDensity() {
        return effectiveDensity;
    }

    /** R25: the display.uiScale consumer (SettingsRegistry.apply routes
     *  here next to KitApp.applyUiScale). No-op when this host is not live. */
    public static void applyUiScale(float registryUiScale) {
        RmlUi ui = instance;
        if (ui == null || !ui.booted) return;
        ui.registryScale = Math.max(0.5f, registryUiScale);
        ui.rebuildDensity();
    }

    // ============================================================================
    // misc facade surface
    // ============================================================================
    @Override
    public void resize(int w, int h) {
        fbW = w;
        fbH = h;
        if (!booted) return;
        nResize(w, h);
        rebuildDensity();
    }

    @Override
    public void setDpiRatio(float r) {
        dpiRatio = r;
        if (!booted) return;
        rebuildDensity();
    }

    @Override
    public float[] elementBox(String doc, String id) {
        if (!booted) return null;
        float[] out = new float[4];
        return nGetElementBox(doc, id, out) ? out : null;
    }

    @Override
    public void forceRelayout() {
        if (!booted) return;
        nResize(fbW, fbH);
    }

    public static int fbW() {
        return instance != null ? instance.fbW : 1280;
    }

    public static int fbH() {
        return instance != null ? instance.fbH : 720;
    }

    // ---- harness helpers -----------------------------------------------------------
    public static void clickById(String doc, String id) {
        if (instance != null && instance.booted) {
            nClickElementById(doc, id);
        }
    }

    public static void setControlValue(String doc, String id, String value) {
        if (instance != null && instance.booted) {
            nSetControlValue(doc, id, value);
        }
    }

    public static String getElementAttribute(String doc, String id, String attr) {
        if (instance == null || !instance.booted) return null;
        return nGetAttribute(doc, id, attr);
    }

    /** The row snapshot a path was last packed from (action-handling context). */
    public static List<Map<String, Object>> rows(String path) {
        RmlUi ui = instance;
        return ui == null ? null : ui.rowSnapshot.get(path);
    }

    private void syncScreenBindings(String kitScreen) {
        if (SETTINGS_TABS.contains(kitScreen)) {
            Object q = KitDocument.MODEL.get("set.search");
            nSetControlValue("settings", "search-set", q == null ? "" : String.valueOf(q));
        }
    }

    public static String report() {
        RmlUi ui = instance;
        if (ui == null) return "rmlui: not booted";
        return String.format(Locale.ROOT,
            "rmlui: init=%.1fms render-ema=%.3fms push=%.2fms keys=%d fb=%dx%d dpi=%.2f stack=%d",
            ui.initNanos / 1e6, ui.emaRenderNanos / 1e6, ui.lastPushNanos / 1e6, ui.lastPushCount,
            ui.fbW, ui.fbH, ui.dpiRatio, ui.stack.size());
    }

    public static boolean bootedStatic() {
        return instance != null && instance.booted;
    }

    /**
     * Clean native teardown (documents closed, context released) so an abrupt
     * process exit right after a gate report cannot land inside in-flight RmlUi
     * frame code. Safe to call twice; headless/no-op when never booted.
     */
    public static void shutdown() {
        RmlUi ui = instance;
        if (ui == null || !ui.booted) return;
        try {
            nShutdown();
        } catch (Throwable t) {
            System.err.println("[r22] shutdown: " + t);
        }
        ui.booted = false;
        instance = null;
    }

    // ============================================================================
    // natives (see native/rmlui_bridge.cpp, class bf.ui.rml.RmlUi)
    // ============================================================================
    private static native long nInit(int width, int height, float dpiRatio, String dataDir);

    private static native boolean nLoadFont(String path, String family, int style, int weight, boolean fallback);

    private static native boolean nBindTexts(String[] paths);

    private static native boolean nBindNums(String[] paths);

    private static native boolean nBindRows(String[] paths);

    private static native boolean nSet(String path, String value);

    private static native boolean nSetNum(String path, double value);

    private static native boolean nSetRows(String path, String packed);

    private static native long nLoadDocument(String name, String path);

    private static native void nShow(String name, int flags);

    private static native void nHide(String name);

    private static native void nFocusDocument(String name);

    private static native boolean nSetControlValue(String doc, String id, String value);

    private static native boolean nSetClass(String doc, String id, String cls, boolean on);

    private static native boolean nSetAttribute(String doc, String id, String attr, String value);

    private static native String nGetAttribute(String doc, String id, String attr);

    private static native boolean nGetElementBox(String doc, String id, float[] out);

    private static native void nClickElementById(String doc, String id);

    private static native void nMouseMoved(int x, int y);

    private static native void nMouseButtonDown(int button);

    /** R28-verify F2: press with the live modifier state (GLFW bits). */
    private static native void nMouseButtonDownMods(int button, int mods);

    private static native void nMouseButtonUp(int button);

    private static native void nMouseLeave();

    private static native void nScroll(int delta);

    private static native boolean nKeyDown(int glfwKey, int mods);

    private static native void nTextInput(String text);

    /** STAGE-3B diagnostics: live scrollbar state dump for one document. */
    public static String debugScrollInfo(String doc) {
        var ui = get();
        return ui != null && ui.booted ? ui.nDebugScrollInfo(doc) : "<host down>";
    }

    private static native String nDebugScrollInfo(String doc);

    private static native void nUpdate(float dt);

    private static native void nRender();

    private static native void nResize(int w, int h);

    private static native void nSetDensity(float dpi);

    private static native void nHideAll();

    private static native boolean nIsPointOverUi(int x, int y);

    private static native void nShutdown();
    private static native void nExitNow(int code);
}
