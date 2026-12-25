package bf.ui.kit;

import bf.gfx.Shader;
import bf.gfx.Ui2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * R14 UiKit PRODUCTION HOST.
 *
 * KitHost (R13) stays as the uiproto comparison harness; THIS class is the
 * production player-facing UI. It owns:
 *
 *   - the screen stack (pause / inventory / armor / crafting / character /
 *     controls / codex / settings graphics|display|audio / confirm / hud)
 *   - controllers per screen (bf.ui.prod.Screens) that sync the view-model
 *     from REAL game state (PlayerInventory, Equipment, Crafting, Keybinds,
 *     GuideData, SettingsRegistry) every frame while the screen is open -
 *     the UI can only display authoritative data, never fabricate it;
 *   - input: mouse hover/press, keyboard focus navigation, gamepad,
 *     text-entry fields (KitText) with clipboard and caret;
 *   - drag-and-drop with an exact item-identity cursor stack (counts and
 *     durability can never duplicate or vanish - HeadlessTest verifies);
 *   - notifications/toasts overlay + tooltips + the display confirm modal;
 *   - UI scale from the settings registry x the OS framebuffer DPI ratio
 *     (B2), applied to layout, fonts, hitboxes, tooltips, dialogs.
 *
 * Rendering goes through KitDraw on the existing hud shader contract inside
 * the live game frame - zero new GL programs (the R13 architecture law).
 * Rollback: --legacy-ui boots the pre-R13 Menu/Inventory UI (mode OFF).
 */
public final class KitApp {
    // ---- the game-service bridge (Main implements; keeps kit game-agnostic) --
    public interface Services {
        bf.game.GameState state();
        bf.entity.Player player();
        bf.game.PlayerInventory inventory();
        bf.item.Equipment equipment();
        bf.item.WeaponLoadout loadout();
        boolean creativeMode();
        boolean benchNear();
        void toast(String msg);
        void regenerate(long seed);
        int saveNow();
        void quit();
        void dropStack(bf.game.ItemStack stack);
        /** R14B (P0.6): the visible save-status line for the HUD chip and the
        *  pause row ("SAVING", "SAVED 12s AGO", "AUTOSAVE OFF - SAVED ...").
        *  Default: empty (screens hide the row when blank). */
        default String saveStatus() { return ""; }
        /** R14B P0: save world + relaunch with the GPU-mode environment
        *  injected (the only moment the GL driver can be re-picked). */
        default boolean gpuRestart() { return false; }
        /** STRATA-1.0.1 W3: open the F4 performance-graph page (STATS) from
        *  the pause menu - the graph view must be reachable through the UI,
        *  not only through the F4 shortcut. Returns true when it opened. */
        default boolean openDiagnostics() { return false; }
        /** canonical equip: Equipment.equip + the legacy armorDefense/
   *  equippedArmor mirror (the exact InputController semantics). */
        boolean equipPiece(int itemId);
        /** STRATA-1.0.1 W2: the armor-picker flow. Verifies pack ownership +
   *  slot compatibility, CONSUMES one piece from the pack, swaps the previous
   *  occupant back. 1 = equipped, 0 = not owned/broken, -1 = pack full. */
        default int equipFromPack(int itemId) { return 0; }
        /** canonical unequip (first production caller): Equipment.unequip +
   *  mirror removal; returns the itemId placed into the pack, 0 on fail. */
        int unequipPiece(int slotIdx);
        DesignBridgeHandle designBridge();

        /** the live tile atlas (GL array texture name) for slot icons. */
        int atlasTexture();

        /** R35: the RAW DesignBridge (model/clip/socket stats for the
        *  operative-select screen; null under the legacy harness, which has
        *  no bridge - the screen then shows NOT LOADED honestly). */
        default bf.gfx.DesignBridge designBridgeRaw() { return null; }
    }

    /** minimal handle so the armor screen can render the paper doll.
    *  STRATA-1.0.1 UI FIX (TRUE 3D PAPERDOLL): the old 2D contract projected
    *  every model through ItemIcons' per-piece icon normalization - each armor
    *  piece got scaled to ITS OWN bounding box, so the doll drew floating
    *  mis-sized shards. The handle now receives the ELEMENT RECT + the
    *  framebuffer size and renders the base rig + armor assembly in the
    *  SHARED body coordinate system inside a true 3D sub-viewport
    *  (depth-tested, back-face culled, 3/4 hero-angle camera), restoring the
    *  full viewport + scissor state before returning. */
    public interface DesignBridgeHandle {
        void renderPaperDoll(float x, float y, float w, float h, int resW, int resH, bf.item.Equipment eq);
    }

    public static final String[] SCREENS = {
        "pause", "inventory", "armor", "crafting", "character", "controls",
        "codex", "graphics", "display", "camera", "audio", "sim", "confirm", "main_menu",
    };

    private static boolean booted;
    private static boolean failed;
    private static String failure;
    private static KitFont font;

    private static KitDraw draw;
    private static KitLayout layout;
    private static Ui2D shared2d; // paper doll / icon side-channel
    private static final Map<String, KitDocument> docs = new LinkedHashMap<>();
    private static final List<String> stack = new ArrayList<>(); // screen stack
    private static Services svc;
    private static int fbW = 1280, fbH = 720;
    private static float dpiRatio = 1.0F;
    private static float uiScale = 1.0F;

    // interaction state
    private static float mouseX = -9999, mouseY = -9999;
    private static KitElement hover;
    private static KitElement pressedOn;
    private static int pressMods;
    private static KitElement focusEl;
    private static float tooltipDelay;
    private static KitElement tooltipOwner;
    private static KitElement textInputOwner;
    private static final Map<KitElement, KitText> textFields = new java.util.IdentityHashMap<>();
    private static long glfwWindow = -1;

    // drag & drop cursor stack (exact identity, never duplicated)
    private static bf.game.ItemStack held;
    private static int heldFromSlot = -1;

    // notifications
    private static final List<Notify> notifyItems = new ArrayList<>();

    private static final class Notify {
        final String title;
        final String body;
        float ttl = 4.0F;
        Notify(String t, String b) { this.title = t; this.body = b; }
    }

    // display-confirm state mirror
    private static boolean displayConfirmVisible;

    // measurements (F3 + regression evidence)
    public static long initNanos;
    public static long layoutNanos;
    public static long lastRenderNanos;
    public static double emaRenderNanos = Double.NaN;

    private KitApp() {
    }

    // ---- boot -----------------------------------------------------------------
    public static synchronized void boot(Services services, long window, int width, int height) {
        if (booted || failed) return;
        long t0 = System.nanoTime();
        svc = services;
        glfwWindow = window;
        fbW = width;
        fbH = height;
        try {
            font = new KitFont();
            draw = new KitDraw(new Shader("hud"));
            shared2d = new Ui2D(new Shader("hud"));
            DisplayService.get().attach(window);
            rebuildScale();
            for (String s : SCREENS) {
                try (var in = KitApp.class.getResourceAsStream("/ui_documents/prod/" + s + ".json")) {
                    if (in == null) throw new IllegalStateException("missing ui_documents/prod/" + s + ".json");
                    KitDocument d = new KitDocument(s, in);
                    docs.put(s, d);
                }
            }
            if (svc != null && svc.atlasTexture() > 0) {
                draw.setAtlasTexture(svc.atlasTexture());
                // S4: the paper-doll side channel shares the hud shader - give
                // the shared2d batch the REAL tile atlas so its begin() binds a
                // valid array texture on unit 1 (same driver-safety rule as
                // KitDraw.bindDummyAtlas).
                shared2d.setAtlas(svc.atlasTexture());
            }
            bf.ui.prod.Screens.bindModel(); // initial view-model seed
            GamepadNav.rescan();
            booted = true;
            // apply the persisted UI scale + DPI at boot (B2): both the
            // registry value and the OS framebuffer ratio must be live from
            // the first frame, not only after the first apply()
            try {
                int[] winW = new int[1], winH = new int[1];
                GLFW.glfwGetWindowSize(window, winW, winH);
                int[] fbW2 = new int[1], fbH2 = new int[1];
                GLFW.glfwGetFramebufferSize(window, fbW2, fbH2);
                if (winW[0] > 0 && winH[0] > 0) {
                    dpiRatio = Math.max(1.0F, Math.max(
                        (float) fbW2[0] / (float) winW[0], (float) fbH2[0] / (float) winH[0]));
                }
            } catch (Throwable ignore) {
            }
            try {
                var st = bf.gfx.SettingsRegistry.byId("display.uiScale");
                if (st != null && st.pending instanceof String pct) {
                    applyUiScale(Float.parseFloat(((String) pct).replace("%", "")) / 100.0F);
                }
            } catch (Throwable ignore) {
            }
            rebuildScale();
            relayoutAll();
        } catch (Throwable t) {
            failed = true;
            failure = String.valueOf(t);
            System.err.println("[kitapp] BOOT FAILED (production UI disabled): " + t);
            t.printStackTrace();
        } finally {
            initNanos = System.nanoTime() - t0;
        }
    }

    public static boolean booted() { return booted; }
    public static boolean failed() { return failed; }
    public static String failure() { return failure; }

    // ---- scale (B2: registry uiScale x OS DPI) ---------------------------------
    public static float uiScale() {
        return uiScale;
    }

    private static float registryScale = 1.25F;

    /** the settings-registry consumer for display.uiScale (B2): the layout,
     *  fonts, hitboxes, tooltips and dialogs all derive from this product. */
    public static void applyUiScale(float registryUiScale) {
        registryScale = Math.max(0.5F, registryUiScale);
        rebuildScale();
        relayoutAll();
    }

    private static void rebuildScale() {
        float want = Math.max(0.5F, registryScale * Math.max(1.0F, dpiRatio));
        // R14B FIX (P0.5): the crafting/inventory panels are authored at a
        // ~900px content width; multiplied by a 150-200% UI-scale setting on a
        // 1280-wide window the fixed panels grew PAST the window and the header
        // row, search box, tag buttons and status line drew on top of each
        // other. The user-chosen scale is honored whenever the widest
        // production screen fits the window; when it cannot, the effective
        // scale is capped so content never overflows the stage.
        if (fbW > 0 && fbH > 0) {
            float capW = Math.max(0.5F, (fbW - 24.0F) / 920.0F);
            float capH = Math.max(0.5F, (fbH - 24.0F) / 660.0F);
            want = Math.min(want, Math.min(capW, capH));
        }
        uiScale = Math.max(0.5F, want);
        layout = new KitLayout(font, uiScale);
    }

    /** OS framebuffer/window ratio (high-DPI), called on resize. */
    public static void setDpiRatio(float r) {
        dpiRatio = Math.max(1.0F, r);
        rebuildScale();
        relayoutAll();
    }

    // ---- screens -----------------------------------------------------------------
    public static boolean active() {
        return booted && !stack.isEmpty();
    }

    public static String current() {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    public static int stackDepth() {
        return stack.size();
    }

    public static void show(String screen) {
        if (!booted) return;
        stack.clear();
        push(screen);
    }

    public static void push(String screen) {
        if (!booted || !docs.containsKey(screen)) return;
        // text fields lose focus on navigation
        textInputOwner = null;
        stack.add(screen);
        focusEl = null;
        clearHoverState();
        bf.ui.prod.Screens.onOpen(screen);
        relayout();
    }

    public static void pop() {
        if (!booted || stack.isEmpty()) return;
        returnHeldToInventory();
        stack.remove(stack.size() - 1);
        textInputOwner = null;
        focusEl = null;
        clearHoverState();
        if (!stack.isEmpty()) {
            bf.ui.prod.Screens.onOpen(current());
        }
        relayout();
    }

    public static void close() {
        if (!booted) return;
        returnHeldToInventory();
        stack.clear();
        textInputOwner = null;
        focusEl = null;
        clearHoverState();
    }

    /** R14B FIX (P0.3) - the sticky gold Crafting outline. push/pop/close
    *  used to null the static hover REFERENCE without resetting the element's
    *  hovered FIELD: the button you were hovering when you clicked into
    *  another screen kept hovered=true, so its gold border was still painted
    *  when you came back - looking like a permanent "selected" state left by
    *  a click. Hover is strictly pointer-inside-the-element; this resets the
    *  field (and any press latched by the transition) so the tween can decay. */
    private static void clearHoverState() {
        if (hover != null) hover.hovered = false;
        hover = null;
        if (pressedOn != null) {
            pressedOn.pressed = false;
            pressedOn = null;
        }
        tooltipOwner = null;
        tooltipDelay = 0.0F;
    }

    /** R14B FIX (P0.3): called by the window-focus callback - a pointer that
    *  left the window (Alt+Tab, focus loss) stops delivering cursor-pos
    *  events, so the last hovered element would keep its outline until the
    *  next move inside the window. */
    public static void clearTransientPointer() {
        clearHoverState();
    }

    /** ESC semantics: deepest screen closes; the pause root re-closes to game. */
    public static void escape() {
        if (displayConfirmVisible) {
            DisplayService.get().restore();
            displayConfirmVisible = false;
            pop();
            return;
        }
        if (stack.size() > 1) {
            pop();
        } else {
            close();
        }
    }

    public static void openPauseOrClose() {
        if (active()) {
            escape();
        } else {
            show("pause");
        }
    }

    private static KitDocument doc() {
        String c = current();
        return c == null ? null : docs.get(c);
    }

    private static void relayout() {
        KitDocument d = doc();
        if (d == null) return;
        long t0 = System.nanoTime();
        layout.layout(d.root, fbW, fbH);
        layoutNanos = System.nanoTime() - t0;
    }

    private static void relayoutAll() {
        for (KitDocument d : docs.values()) {
            layout.layout(d.root, fbW, fbH);
        }
    }

    // ---- per-frame ---------------------------------------------------------------
    public static void update(float dt) {
        if (!booted) return;
        // view-model refresh from authoritative game state (only while open:
        // bound data is always live, never cached fabrications). The layout
        // pass runs EVERY open frame after bindings: list rebuilds (repeater
        // children are FRESH elements at 0,0) are invisible without it - the
        // revision-detection variant shipped empty slot grids in the first
        // build (VLM-caught). Cost: the R13-measured 0.03ms layout pass.
        if (!stack.isEmpty()) {
            bf.ui.prod.Screens.bindFrame();
            KitDocument d = doc();
            if (d != null) {
                d.applyBindings();
                relayout();
            }
        }
        // hover tweens
        KitDocument d = doc();
        if (d != null) {
            float speed = Math.max(1.0F, dt * 1000.0F / 95.0F);
            d.root.forEach(el -> {
                float target = el.hovered ? 1.0F : 0.0F;
                el.hoverAmount += (target - el.hoverAmount) * Math.min(1.0F, 0.35F * speed);
            });
            if (focusEl != null && "textinput".equals(focusEl.type)) {
                focusEl.caretBlink += dt;
            }
        }
        if (tooltipDelay > 0) tooltipDelay -= dt;
        // notification expiry
        for (int i = notifyItems.size() - 1; i >= 0; i--) {
            notifyItems.get(i).ttl -= dt;
            if (notifyItems.get(i).ttl <= 0) notifyItems.remove(i);
        }
        // display confirm countdown (B1)
        if (DisplayService.get().tickConfirm()) {
            notify("DISPLAY", "UNCHANGED - PREVIOUS MODE RESTORED");
            displayConfirmVisible = false;
            if ("confirm".equals(current())) pop();
        }
        GamepadNav.poll(dt);
    }

    // ---- render --------------------------------------------------------------------
    public static void render() {
        if (!booted || (stack.isEmpty() && notifyItems.isEmpty())) return;
        long t0 = System.nanoTime();
        KitDocument d = doc();
        if (d != null) {
            draw.begin(fbW, fbH);
            paintTree(d.root, true);
            draw.end();
        }
        // overlays (own pass so screen batching stays simple)
        draw.begin(fbW, fbH);
        paintNotifications();
        if (d != null) {
            paintDragGhost();
            paintTooltip();
        }
        draw.end();
        lastRenderNanos = System.nanoTime() - t0;
        if (Double.isNaN(emaRenderNanos)) emaRenderNanos = lastRenderNanos;
        else emaRenderNanos = emaRenderNanos * 0.992 + lastRenderNanos * 0.008;
    }

    /** the dim veil behind modal screens (world stays visible - R13 law).
    *  S10: steel-tinted (token veilTint) instead of pure black.
    *  STRATA-1.0.1 UI FIX (overlay occlusion): L3 SYSTEM_OVERLAY / L4
    *  SYSTEM_MODAL screens (pause, settings family, confirm, hub - the world
    *  is PAUSED behind them) dim at 0.84 so boss bars / save chips / HUD
    *  telemetry stop bleeding through the modal; L2 INTERACTIVE WORKSPACE
    *  screens (inventory, armor, crafting, character, codex - world LIVE)
    *  keep the classic 0.62 see-through veil. */
    public static void renderVeil() {
        if (!booted || stack.isEmpty()) return;
        try {
            if (shared2d == null) shared2d = new Ui2D(new Shader("hud"));
            float[] tint = tok("veilTint");
            String c = current();
            boolean liveWorkspace = "inventory".equals(c) || "armor".equals(c)
                || "crafting".equals(c) || "character".equals(c) || "codex".equals(c);
            float alpha = liveWorkspace ? 0.62F : 0.84F;
            shared2d.begin(fbW, fbH);
            shared2d.rect(0.0F, 0.0F, fbW, fbH, tint[0], tint[1], tint[2], alpha);
            shared2d.end();
        } catch (Throwable t) {
            System.err.println("[kitapp] veil failed: " + t);
        }
    }

    /** S10: tokenized color lookup - returns the CACHED float[] instance
    *  straight from UiTheme (zero allocation on the render path). */
    private static float[] tok(String token) {
        return bf.ui.UiTheme.rgba(token);
    }

    private static float[] rgba(String spec) {
        return KitStyle.rgba(spec);
    }

    /** paints one element subtree; scroll-areas clip + offset their children. */
    private static void paintTree(KitElement el, boolean rootCall) {
        if (!el.visible) return;
        paintElement(el);
        boolean scroll = "scroll-area".equals(el.type);
        if (scroll) {
            draw.pushClip(el.x, el.y, el.w, el.h);
        }
        for (KitElement c : el.children) {
            if (scroll) {
                paintOffset(c, el.scrollY);
            } else {
                paintTree(c, false);
            }
        }
        if (scroll) {
            draw.popClip();
            paintScrollbar(el);
        }
    }

    /** recursive paint with a vertical scroll offset (clip stack active).
    *  STRATA-1.0.1 UI FIX (nested scroll clipping): a scroll-area nested inside
    *  another scroll-area (crafting: the recipe list column inside the page
    *  scroller) now pushes its OWN screen-space clip - KitDraw.pushClip
    *  intersects it with the stack top - offsets its subtree by the inherited
    *  parent offset PLUS its own scrollY, and paints its scrollbar. The old
    *  path recursed with the parent offset only: nested scroll content
    *  painted straight through the viewport edge and nested scrollbars
    *  never drew. */
    private static void paintOffset(KitElement el, float offY) {
        if (!el.visible) return;
        el.y -= offY;
        paintElement(el);
        boolean scroll = "scroll-area".equals(el.type);
        if (scroll) {
            draw.pushClip(el.x, el.y, el.w, el.h);
        }
        float childOff = scroll ? offY + el.scrollY : offY;
        for (KitElement c : el.children) {
            paintOffset(c, childOff);
        }
        if (scroll) {
            draw.popClip();
            paintScrollbar(el);
        }
        el.y += offY;
    }

    private static void paintScrollbar(KitElement el) {
        if (el.scrollMax <= 0) return;
        float barH = Math.max(24 * uiScale, el.h * el.h / Math.max(1, el.h + el.scrollMax));
        float trackY = el.y;
        float trackH = el.h;
        float frac = el.scrollMax > 0 ? el.scrollY / el.scrollMax : 0;
        float thumbY = trackY + (trackH - barH) * frac;
        // S10: steel track + oxidized-brass knob
        float[] track = tok("scrollTrack");
        float[] knob = tok("scrollThumb");
        draw.rect(el.x + el.w - 4, trackY, 3, trackH, track[0], track[1], track[2], 0.8F);
        draw.rect(el.x + el.w - 4, thumbY, 3, barH, knob[0], knob[1], knob[2], 0.95F);
    }

    private static void paintElement(KitElement el) {
        KitStyle s = el.style;
        float x = el.x, y = el.y, w = el.w, h = el.h;
        float ha = el.hoverAmount;
        switch (el.type) {
            case "text" -> {
                // S1: styled text may carry a machined plate background and a
                // thin brass rule under the run (section headers).
                if (!"transparent".equals(s.bg)) {
                    float[] bg = rgba(s.bg);
                    draw.chamferRect(x, y, w, h, Math.min(3 * uiScale, Math.min(w, h) * 0.3F),
                        bg[0], bg[1], bg[2], bg[3]);
                }
                paintText(el, s, x, y, w, h);
                if ("brass".equals(s.rule)) {
                    float[] b = tok("rivetBrass");
                    draw.rect(x + 2, y + h - Math.max(1, 1 * uiScale), w - 4,
                        Math.max(1, 1 * uiScale), b[0], b[1], b[2], 0.55F);
                }
            }
            case "button" -> {
                String bg = el.pressed && s.activeBg != null ? s.activeBg
                    : el.hovered && s.hoverBg != null ? s.hoverBg : s.bg;
                String bc = el.focused ? (s.focusBorder != null ? s.focusBorder : "focusRing")
                    : el.hovered && s.hoverBorder != null ? s.hoverBorder : s.borderColorToken;
                float[] b = rgba(spec(bc));
                float cham = Math.max(s.chamfer, 3) * uiScale;
                // STRATA-1.0.1 UI FIX (magenta elimination): mirror
                // paintContainer's transparent gate before the body quad - a
                // "transparent" bg (menu buttons, chips, tabs) must paint
                // NOTHING, not a magenta sentinel plate.
                if (!"transparent".equals(bg) && !"none".equals(bg)) {
                    float[] bgc = rgba(bg);
                    draw.chamferRect(x, y, w, h, cham, bgc[0], bgc[1], bgc[2], bgc[3]);
                    // S1: 1px bevel highlight on the top edge; press state darkens
                    // the steel body (machined-button feel)
                    float[] hi = tok("bevelHi");
                    draw.rect(x + cham, y, w - 2 * cham, Math.max(1, 1 * uiScale), hi[0], hi[1], hi[2], 0.6F);
                    if (el.pressed && s.activeBg == null) {
                        float[] d = tok("bevelLo");
                        draw.rect(x, y, w, h, d[0], d[1], d[2], 0.28F);
                    }
                }
                draw.border(x, y, w, h, b[0], b[1], b[2], el.enabled ? 0.95F : 0.35F);
                if (!el.enabled) {
                    float[] d = tok("bevelLo");
                    draw.rect(x, y, w, h, d[0], d[1], d[2], 0.45F);
                }
                paintText(el, s, x, y, w, h);
            }
            case "toggle" -> {
                float[] bg = rgba(el.hovered && s.hoverBg != null ? s.hoverBg : s.bg);
                float[] bc = rgba(spec(el.focused ? "focusRing"
                    : el.hovered && s.hoverBorder != null ? s.hoverBorder : s.borderColorToken));
                draw.chamferRect(x, y, w, h, 4 * uiScale, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], bc[3]);
                float knobW = w * 0.5F - 3 * uiScale;
                if (el.on) {
                    float[] v = tok("toggleOn");
                    draw.rect(x + 2, y + 2, w - 4, h - 4, v[0] * 0.14F, v[1] * 0.14F, v[2] * 0.14F, 0.75F);
                    draw.rect(x + w - knobW - 2, y + 2, knobW, h - 4, v[0], v[1], v[2], 0.95F);
                } else {
                    float[] v = tok("toggleOff");
                    draw.rect(x + 2, y + 2, knobW, h - 4, v[0], v[1], v[2], 0.9F);
                }
            }
            case "slider" -> {
                float trackY = y + h * 0.5F - 5 * uiScale;
                float[] tr = tok("layer0Base");
                draw.chamferRect(x, trackY, w, 10 * uiScale, 3 * uiScale, tr[0], tr[1], tr[2], 0.95F);
                float[] tb = tok("borderSubtle");
                draw.border(x, trackY, w, 10 * uiScale, tb[0], tb[1], tb[2], 0.9F);
                float frac = Math.max(0, Math.min(1, (el.value - el.min) / Math.max(1, el.max - el.min)));
                float[] v = tok("powerArc");
                draw.rect(x + 1, trackY + 1, Math.max(0, (w - 2) * frac), 10 * uiScale - 2, v[0] * 0.9F, v[1] * 0.9F, v[2] * 0.9F, 0.95F);
                draw.rect(x + 1 + (w - 2) * frac - 2, trackY - 2, 4, 14 * uiScale, 1.0F, 0.85F, 0.5F, 1.0F);
            }
            case "option" -> {
                float bw = Math.max(60 * uiScale, (w - (el.options.size() - 1) * 4) / (float) el.options.size());
                for (int i = 0; i < el.options.size(); i++) {
                    float bx = x + i * (bw + 4);
                    boolean sel = i == el.selected;
                    float[] bg = sel ? tok("optionSelectedBg") : tok("optionBg");
                    float[] bc = sel ? tok("powerArc") : tok("borderSubtle");
                    draw.chamferRect(bx, y, bw, h, 3 * uiScale, bg[0], bg[1], bg[2], bg[3]);
                    draw.border(bx, y, bw, h, bc[0], bc[1], bc[2], bc[3]);
                    String t = el.options.get(i);
                    float fs = 12 * uiScale;
                    float tw = font.advance(KitFont.REGULAR, t) * (fs / KitFont.unit());
                    float[] selT = tok("optionSelectedText");
                    draw.text(font, KitFont.REGULAR, t, bx + (bw - tw) * 0.5F,
                        y + (h - font.lineHeight(fs)) * 0.5F,
                        fs, sel ? selT[0] : 0.7F, sel ? selT[1] : 0.76F, sel ? selT[2] : 0.83F, 1);
                }
            }
            case "slot" -> {
                float[] bg = rgba(el.hovered && s.hoverBg != null ? s.hoverBg : s.bg);
                String bcs = el.focused ? "focusRing"
                    : el.hovered && s.hoverBorder != null ? s.hoverBorder : s.borderColorToken;
                float[] bc = rgba(spec(bcs));
                // S1: every slot is a recessed tray - dark base + machined
                // groove hatch + darker inner top edge
                float[] hatchC = tok("slotHatchLine");
                float[] edgeC = tok("slotHatch");
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                draw.hatch(x + 1, y + 1, w - 2, h - 2, hatchC[0], hatchC[1], hatchC[2], 0.5F,
                    edgeC[0], edgeC[1], edgeC[2]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], el.enabled ? 0.95F : 0.4F);
                paintIconContent(el, x, y, w, h);
            }
            case "textinput" -> {
                float[] bg = rgba(el.focused ? spec("inputFocusBg")
                    : s.bg.equals("transparent") ? spec("layer3Slot") : s.bg);
                float[] bc = rgba(spec(el.focused ? "powerArc"
                    : el.hovered && s.hoverBorder != null ? s.hoverBorder : s.borderColorToken));
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], bc[3]);
                KitText tf = textFields.get(el);
                String shown = tf != null ? tf.text() : el.text;
                if (shown.isEmpty() && !el.placeholder.isEmpty() && el != textInputOwner) {
                    float fs = s.fontSize * uiScale;
                    float phw = font.advance(KitFont.REGULAR, el.placeholder) * (fs / KitFont.unit());
                    float[] ph = tok("textMuted");
                    draw.text(font, KitFont.REGULAR, el.placeholder,
                        x + s.padL * uiScale, y + (h - font.lineHeight(fs)) * 0.5F, fs, ph[0], ph[1], ph[2], 0.9F);
                } else if (!shown.isEmpty()) {
                    float fs = s.fontSize * uiScale;
                    float tx = x + s.padL * uiScale;
                    // caret-anchored horizontal scroll (long text stays editable)
                    float caretW = font.advance(KitFont.REGULAR,
                        shown.substring(0, Math.min(shown.length(), tf != null ? tf.caret() : shown.length())))
                        * (fs / KitFont.unit());
                    float avail = w - (s.padL + s.padR) * uiScale;
                    if (caretW > avail) tx -= caretW - avail;
                    float[] tp = tok("textPrimary");
                    draw.text(font, KitFont.REGULAR, shown, tx,
                        y + (h - font.lineHeight(fs)) * 0.5F, fs, tp[0], tp[1], tp[2], 1);
                    if (tf != null && tf.hasSelection()) {
                        int a = Math.min(tf.caret(), tf.anchor());
                        int b = Math.max(tf.caret(), tf.anchor());
                        float[] fr = tok("focusRing");
                        float selX = tx + font.advance(KitFont.REGULAR, shown.substring(0, a)) * (fs / KitFont.unit());
                        float selW = font.advance(KitFont.REGULAR, shown.substring(a, b)) * (fs / KitFont.unit());
                        draw.rect(selX, y + 3 * uiScale, Math.max(2, selW), h - 6 * uiScale, fr[0], fr[1], fr[2], 0.28F);
                    }
                }
                if (el == textInputOwner && (el.caretBlink * 2.0F) % 1.0F < 0.5F && tf != null) {
                    float fs = s.fontSize * uiScale;
                    float baseX = x + s.padL * uiScale;
                    float avail = w - (s.padL + s.padR) * uiScale;
                    float caretW = font.advance(KitFont.REGULAR, shown.substring(0, tf.caret())) * (fs / KitFont.unit());
                    if (caretW > avail) baseX -= caretW - avail;
                    float cx = baseX + caretW;
                    float[] ct = tok("toggleOn");
                    draw.caret(cx, y + 4 * uiScale, h - 8 * uiScale, ct[0], ct[1], ct[2], 0.95F);
                }
            }
            case "tab" -> {
                boolean sel = el.classes.contains("tab-selected");
                float[] bg = sel ? tok("layer2Elevated") : tok("layer1Panel");
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
                float[] bc = sel ? tok("rivetBrass") : tok("borderSubtle");
                draw.border(x, y, w, h, bc[0], bc[1], bc[2], 0.9F);
                if (sel) {
                    // S1: amber underline + a 2px brass top bracket
                    float[] amber = tok("powerArc");
                    draw.rect(x + 2, y + h - 2, w - 4, 2, amber[0], amber[1], amber[2], 0.95F);
                    float[] brass = tok("rivetBrass");
                    draw.rect(x + 2, y, Math.min(10, w * 0.3F), 2, brass[0], brass[1], brass[2], 0.95F);
                    draw.rect(x + w - 2 - Math.min(10, w * 0.3F), y, Math.min(10, w * 0.3F), 2, brass[0], brass[1], brass[2], 0.95F);
                }
                paintText(el, s, x, y, w, h);
            }
            case "bar" -> {
                float[] tr = tok("layer0Base");
                draw.chamferRect(x, y, w, h, 2 * uiScale, tr[0], tr[1], tr[2], 1);
                float frac = Math.max(0, Math.min(1, (el.value - el.min) / Math.max(1, el.max - el.min)));
                float[] v = tok("powerArc");
                draw.rect(x + 1, y + 1, Math.max(0, (w - 2) * frac), h - 2, v[0] * 0.78F, v[1] * 0.6F, v[2] * 0.29F, 0.95F);
            }
            case "divider" -> {
                float[] bc = tok("borderSubtle");
                draw.rect(x, y, w, Math.max(1, 1 * uiScale), bc[0], bc[1], bc[2], 0.9F);
            }
            case "spacer" -> { }
            case "preview" -> paintPreview(el, x, y, w, h);
            case "paperdoll" -> paintPaperDoll(el, s, x, y, w, h);
            case "strata-bands" -> paintStrataBands(x, y, w, h);
            default -> {
                // panel / column / row / slotgrid / screen
                paintContainer(el, s, x, y, w, h);
            }
        }
        // UI V2 SURVEY SIGNATURE: amber corner brackets on the focused or
        // selected control (the reference's .brk.on / :focus-visible law).
        if (s.brackets != null && !"none".equals(s.brackets)
            && (el.focused || hasSelectedClass(el))) {
            paintBrackets(x, y, w, h);
        }
    }

    /** UI V2 motif: the four stratum bands (brass / teal / amber / verdigris)
    *  under the wordmark - the references' identity accent. Fixed widths from
    *  the :root motif, scaled by uiScale, laid out as a 2px-tall band stack. */
    private static void paintStrataBands(float x, float y, float w, float h) {
        float[][] bands = {
            { tok("rivetBrass")[0], tok("rivetBrass")[1], tok("rivetBrass")[2], 26 },
            { tok("abyssalCryo")[0], tok("abyssalCryo")[1], tok("abyssalCryo")[2], 44 },
            { tok("powerArc")[0], tok("powerArc")[1], tok("powerArc")[2], 17 },
            { tok("verdigris")[0], tok("verdigris")[1], tok("verdigris")[2], 33 },
        };
        float bandH = Math.max(1, 2 * uiScale);
        float gap = Math.max(1, 3 * uiScale);
        float bx = x;
        float by = y + (h - (bandH * 4 + gap * 3)) * 0.5F;
        for (float[] b : bands) {
            draw.rect(bx, by, b[3] * uiScale, bandH, b[0], b[1], b[2], 0.85F);
            by += bandH + gap;
        }
    }

    /** true when the element carries one of the *-selected classes (tabs,
    *  chips, slots get the bracket treatment for BOTH focus and selection). */
    private static boolean hasSelectedClass(KitElement el) {
        if (el.classes == null) return false;
        for (String c : el.classes) {
            if (c != null && c.endsWith("-selected")) return true;
        }
        return false;
    }

    /** survey brackets: two 7px amber corner Ls (top-left + bottom-right),
    *  1px thick, drawn in the same batch - the selection signature. */
    private static void paintBrackets(float x, float y, float w, float h) {
        float[] a = tok("powerArc");
        float arm = Math.min(7 * uiScale, Math.min(w, h) * 0.4F);
        float t = Math.max(1, 1 * uiScale);
        // top-left corner: horizontal arm + vertical arm
        draw.rect(x - t, y - t, arm, t, a[0], a[1], a[2], 0.95F);
        draw.rect(x - t, y - t, t, arm, a[0], a[1], a[2], 0.95F);
        // bottom-right corner
        draw.rect(x + w - arm + t, y + h, arm, t, a[0], a[1], a[2], 0.95F);
        draw.rect(x + w, y + h - arm + t, t, arm, a[0], a[1], a[2], 0.95F);
    }

    /** S1: container paint driven by the style chrome flag - bevelPanel body,
    *  corner rivets (>= 80px wide panels), opt-in scanlines. All quads stay in
    *  the SAME KitDraw batch as the element body (zero state changes). */
    private static void paintContainer(KitElement el, KitStyle s, float x, float y, float w, float h) {
        boolean hasBg = !"transparent".equals(s.bg);
        String chrome = s.chrome == null ? "none" : s.chrome;
        boolean chromePanel = !"none".equals(chrome);
        if (hasBg) {
            float[] bg = rgba(s.bg);
            if (chromePanel) {
                float ch = Math.max(Math.max(s.chamfer, s.radius), 4) * uiScale;
                float[] hi = tok("bevelHi");
                float[] lo = tok("bevelLo");
                draw.bevelPanel(x, y, w, h, ch, bg[0], bg[1], bg[2], bg[3],
                    hi[0], hi[1], hi[2], lo[0], lo[1], lo[2]);
                if (w >= 80 * uiScale) {
                    float[] rb = tok("rivetBrass");
                    float[] rd = tok("rivetDark");
                    draw.rivets(x, y, w, h, rb[0], rb[1], rb[2], 0.92F, rd[0], rd[1], rd[2]);
                }
                if ("panel-brackets".equals(chrome)) {
                    // S5: the machined clamp frame for detail panels
                    float[] rb = tok("rivetBrass");
                    draw.brackets(x, y, w, h, rb[0], rb[1], rb[2], 0.8F);
                }
                if ("panel-scan".equals(chrome)) {
                    float[] sc = tok("scanline");
                    float alpha = bf.ui.UiTheme.metric("scanlineAlphaPx", 14) / 255.0F;
                    float step = Math.max(2, bf.ui.UiTheme.metric("scanlineStepPx", 3)) * Math.max(1, uiScale);
                    draw.scanlines(x, y, w, h, sc[0], sc[1], sc[2], alpha, step);
                }
            } else if (s.chamfer > 0 || s.radius > 0) {
                float ch = Math.max(s.chamfer, s.radius) * uiScale;
                draw.chamferRect(x, y, w, h, ch, bg[0], bg[1], bg[2], bg[3]);
            } else {
                draw.rect(x, y, w, h, bg[0], bg[1], bg[2], bg[3]);
            }
        }
        if (!"none".equals(s.border)) {
            float[] bc = rgba(spec(s.borderColorToken));
            draw.border(x, y, w, h, bc[0], bc[1], bc[2], s.borderAlpha);
        }
    }

    /** S1/S5: corner brackets on top of an already-painted panel body - the
    *  machined clamp frame for detail panels (details panel, doll caption). */
    private static void paintBrackets(float x, float y, float w, float h, float alpha) {
        float[] b = tok("rivetBrass");
        draw.brackets(x, y, w, h, b[0], b[1], b[2], alpha);
    }

    /** S3: the rotating 3D ITEM ANALYSIS viewport. Paints the recessed tray,
    *  then the selected item: CUBE -> block tile, MODEL -> slow yaw rotation,
    *  GLYPH -> static silhouette. Zero per-frame allocation (scratch list). */
    private static final List<bf.gfx.ItemIcons.IconQuad> PREVIEW_QUADS = new ArrayList<>();

    private static void paintPreview(KitElement el, float x, float y, float w, float h) {
        float[] base = tok("layer3Slot");
        draw.chamferRect(x, y, w, h, 4 * uiScale, base[0], base[1], base[2], base[3]);
        float[] hatchC = tok("slotHatchLine");
        float[] edgeC = tok("slotHatch");
        draw.hatch(x + 2, y + 2, w - 4, h - 4, hatchC[0], hatchC[1], hatchC[2], 0.4F,
            edgeC[0], edgeC[1], edgeC[2]);
        float[] bc = tok("borderSubtle");
        draw.border(x, y, w, h, bc[0], bc[1], bc[2], 0.9F);
        int item = el.iconItemId;
        if (item <= 0) return;
        try {
            float inner = Math.min(w, h) - 14 * uiScale;
            float ix = x + (w - inner) * 0.5F;
            float iy = y + (h - inner) * 0.5F;
            // S3: slow yaw - (System.nanoTime()/1e7) % 360, one turn ~36s
            float yaw = (System.nanoTime() / 10_000_000L) % 360L;
            bf.gfx.ItemIcons.IconSpec spec = bf.gfx.ItemIcons.specOf(item);
            if (spec.kind == bf.gfx.ItemIcons.Kind.CUBE) {
                bf.game.BlockRegistry.Def def = bf.game.BlockRegistry.get().def(item);
                int layer = def != null && def.layerTop >= 0 ? def.layerTop
                    : def != null ? def.layerSide : -1;
                if (layer >= 0) draw.tile(ix, iy, inner, inner, layer, 1, 1, 1, 1);
                return;
            }
            List<bf.gfx.ItemIcons.IconQuad> quads = bf.gfx.ItemIcons.geometryRotated(item, yaw, PREVIEW_QUADS);
            if (quads != null) {
                float scale = inner;
                for (bf.gfx.ItemIcons.IconQuad q : quads) {
                    draw.quadRaw(ix + q.xy[0] * scale, iy + q.xy[1] * scale,
                        ix + q.xy[2] * scale, iy + q.xy[3] * scale,
                        ix + q.xy[4] * scale, iy + q.xy[5] * scale,
                        ix + q.xy[6] * scale, iy + q.xy[7] * scale, q.r, q.g, q.b, q.a);
                }
            }
        } catch (Throwable ignore) {
            // icon resolution must never take the UI down
        }
    }

    /** caller-owned clip-intersection scratch (zero-alloc law). */
    private static final float[] DOLL_CLIP = new float[4];

    /** S4: the LIVE PAPER DOLL viewport - a TRUE 3D sub-viewport render of the
    *  base rig + equipped armor in the shared body coordinate system (see
    * DesignBridgeHandle). The tray panel + brackets paint through the KitDraw
    * batch FIRST, then the handle renders the 3D assembly inside the element
    * rect (own viewport + scissor + depth pass), then the batch resumes. */
    private static void paintPaperDoll(KitElement el, KitStyle s, float x, float y, float w, float h) {
        paintContainer(el, s, x, y, w, h);
        paintBrackets(x, y, w, h, 0.75F);
        Services sv = svc;
        if (sv == null) return;
        try {
            DesignBridgeHandle doll = sv.designBridge();
            if (doll == null) return;
            draw.flush(); // panel chrome draws first, doll on top
            // STRATA-1.0.1 UI FIX: the doll rect intersects the active KitDraw
            // clip (the dollArea lives inside a scroll-area) BEFORE the handle
            // converts it to its own GL viewport + scissor - the doll can never
            // paint outside the scroll viewport it sits in.
            if (draw.activeClip(DOLL_CLIP)) {
                float cl = Math.max(x, DOLL_CLIP[0]), ct = Math.max(y, DOLL_CLIP[1]);
                float cr = Math.min(x + w, DOLL_CLIP[0] + DOLL_CLIP[2]);
                float cb = Math.min(y + h, DOLL_CLIP[1] + DOLL_CLIP[3]);
                if (cr - cl < 8.0F || cb - ct < 8.0F) return; // fully clipped away
                x = cl;
                y = ct;
                w = cr - cl;
                h = cb - ct;
            }
            doll.renderPaperDoll(x, y, w, h, fbW, fbH, sv.equipment());
            draw.resumeAfterExternalDraw();
        } catch (Throwable t) {
            // a broken doll must never take the armor screen down
            try {
                draw.resumeAfterExternalDraw();
            } catch (Throwable ignore) {
            }
        }
    }

    private static String spec(String c) {
        return c == null ? "borderSubtle" : (c.startsWith("#") || c.startsWith("token:")) ? c : "token:" + c;
    }

    private static String textOf(KitElement el) {
        return el.text == null ? "" : el.text;
    }

    private static void paintText(KitElement el, KitStyle s, float x, float y, float w, float h) {
        // STRATA-1.0.1 perf: single-line labels (tabs/buttons/chips never wrap
        // anymore - see KitLayout.reflow) read the element text directly; the
        // old List.of(...) wrapper allocated on every text element, every
        // frame (the zero-per-frame-allocation law).
        int lineCount = el.lines.isEmpty() ? 1 : el.lines.size();
        float fs = s.fontSize * uiScale;
        float lineH = font.lineHeight(fs);
        float blockH = lineCount * lineH;
        float ty = y + (h - blockH) * 0.5F;
        float[] col = rgba(colorOf(el, s));
        int page = KitStyle.pageOf(s);
        for (int i = 0; i < lineCount; i++) {
            String ln = el.lines.isEmpty() ? textOf(el) : el.lines.get(i);
            float tw = font.advance(page, ln) * (fs / KitFont.unit());
            if (s.letterSpacing > 0) tw += s.letterSpacing * uiScale * Math.max(0, ln.length() - 1);
            float tx = x;
            if ("center".equals(s.align)) tx = x + (w - tw) * 0.5F;
            else if ("right".equals(s.align)) tx = x + w - tw;
            else tx = x + s.padL * uiScale;
            draw.text(font, page, ln, tx, ty, fs, col[0], col[1], col[2], el.enabled ? col[3] : col[3] * 0.4F);
            ty += lineH;
        }
    }

    private static String colorOf(KitElement el, KitStyle s) {
        String c = s.colorToken;
        if (el.hovered && s.hoverColor != null) c = s.hoverColor;
        if (el.pressed && s.activeColor != null) c = s.activeColor;
        if (c == null) c = "textPrimary";
        return (c.startsWith("#") || c.startsWith("token:")) ? c : "token:" + c;
    }

    /** slot icon content: atlas tile or projected model/glyph quads. */
    private static void paintIconContent(KitElement el, float x, float y, float w, float h) {
        if (el.iconItemId <= 0) return;
        float inner = Math.min(w, h) - 12 * uiScale;
        float ix = x + (w - inner) * 0.5F;
        float iy = y + (h - inner) * 0.5F;
        try {
            bf.gfx.ItemIcons.IconSpec spec = bf.gfx.ItemIcons.specOf(el.iconItemId);
            if (spec.kind == bf.gfx.ItemIcons.Kind.CUBE) {
                // block item: the block registry owns the atlas layers
                bf.game.BlockRegistry.Def def = bf.game.BlockRegistry.get().def(el.iconItemId);
                int layer = def != null && def.layerTop >= 0 ? def.layerTop
                    : def != null ? def.layerSide : -1;
                if (layer >= 0) {
                    draw.tile(ix, iy, inner, inner, layer, 1, 1, 1, 1);
                }
            } else {
                List<bf.gfx.ItemIcons.IconQuad> quads = bf.gfx.ItemIcons.geometry(el.iconItemId);
                if (quads != null) {
                    // legacy contract: geometry coordinates multiply by the
                    // FULL icon size (ItemIcons.draw: xy * size) - the first
                    // build divided by an invented 44px space (invisible icons)
                    float scale = inner;
                    for (bf.gfx.ItemIcons.IconQuad q : quads) {
                        draw.quadRaw(ix + q.xy[0] * scale, iy + q.xy[1] * scale,
                            ix + q.xy[2] * scale, iy + q.xy[3] * scale,
                            ix + q.xy[4] * scale, iy + q.xy[5] * scale,
                            ix + q.xy[6] * scale, iy + q.xy[7] * scale, q.r, q.g, q.b, q.a);
                    }
                }
            }
            // stack count (bottom-right, tabular) - S1: BOLD mono on a small
            // dark plate so the digits read over bright icons
            String cnt = textOf(el);
            if (!cnt.isEmpty()) {
                float cfs = 12 * uiScale;
                float cw = font.advance(KitFont.BOLD, cnt) * (cfs / KitFont.unit());
                float chH = font.lineHeight(cfs);
                float[] plate = tok("bevelLo");
                float[] amber = tok("lumenCurrent");
                draw.rect(x + w - cw - 7 * uiScale, y + h - chH - 5 * uiScale,
                    cw + 5 * uiScale, chH + 2 * uiScale, plate[0], plate[1], plate[2], 0.85F);
                draw.text(font, KitFont.BOLD, cnt, x + w - cw - 4 * uiScale,
                    y + h - chH - 4 * uiScale, cfs, amber[0], amber[1], amber[2] * 0.62F, 1);
            }
        } catch (Throwable ignore) {
            // icon resolution must never take the UI down
        }
    }

    // ---- overlays -----------------------------------------------------------
    public static void notify(String title, String body) {
        notifyItems.add(new Notify(title, body));
        if (notifyItems.size() > 5) notifyItems.remove(0);
    }

    private static void paintNotifications() {
        float w = 300 * uiScale;
        float h = 46 * uiScale;
        float y = fbH - h - 24 * uiScale;
        float[] toast = tok("toastBg");
        float[] brass = tok("rivetBrass");
        float[] amber = tok("powerArc");
        float[] title = tok("lumenCurrent");
        float[] body = tok("textSecondary");
        for (int i = notifyItems.size() - 1; i >= 0; i--) {
            Notify n = notifyItems.get(i);
            float a = Math.min(1, n.ttl * 2.0F);
            float x = fbW - w - 18 * uiScale;
            // S10: mini bevelPanel (too small for rivets) + steel/brass tokens
            float[] hi = tok("bevelHi");
            float[] lo = tok("bevelLo");
            draw.bevelPanel(x, y, w, h, 5 * uiScale, toast[0], toast[1], toast[2], 0.92F * a,
                hi[0], hi[1], hi[2], lo[0], lo[1], lo[2]);
            draw.border(x, y, w, h, brass[0], brass[1], brass[2], 0.85F * a);
            draw.rect(x, y, 3 * uiScale, h, amber[0], amber[1], amber[2], 0.95F * a);
            float fs = 12 * uiScale;
            draw.text(font, KitFont.BOLD, n.title, x + 12 * uiScale, y + 7 * uiScale, fs, title[0], title[1], title[2], a);
            draw.text(font, KitFont.REGULAR, n.body, x + 12 * uiScale, y + 26 * uiScale, fs, body[0], body[1], body[2], a);
            y -= h + 8 * uiScale;
        }
    }

    private static void paintDragGhost() {
        if (held == null || held.isEmpty()) return;
        float s = 40 * uiScale;
        float[] steel = tok("layer2Elevated");
        float[] amber = tok("powerArc");
        float[] cnt = tok("lumenCurrent");
        draw.chamferRect(mouseX - s / 2, mouseY - s / 2, s, s, 4 * uiScale, steel[0], steel[1], steel[2], 0.97F);
        draw.border(mouseX - s / 2, mouseY - s / 2, s, s, amber[0], amber[1], amber[2], 1.0F);
        try {
            bf.gfx.ItemIcons.IconSpec spec = bf.gfx.ItemIcons.specOf(held.itemId);
            if (spec.kind == bf.gfx.ItemIcons.Kind.CUBE) {
                bf.game.BlockRegistry.Def def = bf.game.BlockRegistry.get().def(held.itemId);
                int layer = def != null && def.layerTop >= 0 ? def.layerTop : -1;
                if (layer >= 0) draw.tile(mouseX - s / 2 + 4, mouseY - s / 2 + 4, s - 8, s - 8, layer, 1, 1, 1, 1);
            } else {
                List<bf.gfx.ItemIcons.IconQuad> quads = bf.gfx.ItemIcons.geometry(held.itemId);
                if (quads != null) {
                    float scale = s - 8;
                    for (bf.gfx.ItemIcons.IconQuad q : quads) {
                        draw.quadRaw(mouseX - s / 2 + 4 + q.xy[0] * scale, mouseY - s / 2 + 4 + q.xy[1] * scale,
                            mouseX - s / 2 + 4 + q.xy[2] * scale, mouseY - s / 2 + 4 + q.xy[3] * scale,
                            mouseX - s / 2 + 4 + q.xy[4] * scale, mouseY - s / 2 + 4 + q.xy[5] * scale,
                            mouseX - s / 2 + 4 + q.xy[6] * scale, mouseY - s / 2 + 4 + q.xy[7] * scale,
                            q.r, q.g, q.b, q.a);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        if (held.count > 1) {
            String c = String.valueOf(held.count);
            float fs = 13 * uiScale;
            float cw = font.advance(KitFont.BOLD, c) * (fs / KitFont.unit());
            draw.text(font, KitFont.BOLD, c, mouseX + s / 2 - cw - 4, mouseY + s / 2 - font.lineHeight(fs) - 2, fs, cnt[0], cnt[1], cnt[2] * 0.6F, 1);
        }
    }

    private static void paintTooltip() {
        if (tooltipOwner == null || tooltipOwner.tooltip == null) return;
        if (tooltipDelay > 0) return;
        KitElement.Tooltip tt = tooltipOwner.tooltip;
        float fs = 12 * uiScale;
        float w = 260 * uiScale;
        float pad = 12 * uiScale;
        float lineH = font.lineHeight(fs);
        // measure body with wrap at the tooltip width
        List<String> bodyLines = new ArrayList<>();
        float avail = w - pad * 2;
        StringBuilder line = new StringBuilder();
        for (String word : (tt.body == null ? "" : tt.body).split(" ")) {
            String cand = line.isEmpty() ? word : line + " " + word;
            if (font.advance(KitFont.REGULAR, cand) * (fs / KitFont.unit()) <= avail || line.isEmpty()) {
                line.append(line.isEmpty() ? word : " " + word);
            } else {
                bodyLines.add(line.toString());
                line = new StringBuilder(word);
            }
        }
        if (!line.isEmpty()) bodyLines.add(line.toString());
        float h = pad * 2 + lineH * (1 + bodyLines.size() + (tt.facts != null ? tt.facts.length : 0) + 1);
        float x = Math.min(Math.max(8, mouseX + 16 * uiScale), fbW - w - 8);
        float y = Math.min(Math.max(8, mouseY + 18 * uiScale), fbH - h - 8);
        float[] tbg = tok("tooltipBg");
        float[] tbrd = tok("borderSubtle");
        float[] amber = tok("powerArc");
        float[] lum = tok("lumenCurrent");
        float[] body = tok("textSecondary");
        float[] muted = tok("textMuted");
        draw.chamferRect(x, y, w, h, 5 * uiScale, tbg[0], tbg[1], tbg[2], tbg[3]);
        draw.border(x, y, w, h, tbrd[0], tbrd[1], tbrd[2], 1);
        draw.rect(x, y, w, 2 * uiScale, amber[0], amber[1], amber[2], 0.9F);
        float ty = y + pad;
        draw.text(font, KitFont.BOLD, tt.title, x + pad, ty, fs, lum[0], lum[1], lum[2], 1);
        ty += lineH;
        for (String b : bodyLines) {
            draw.text(font, KitFont.REGULAR, b, x + pad, ty, fs, body[0], body[1], body[2], 1);
            ty += lineH;
        }
        if (tt.facts != null) {
            for (String[] f : tt.facts) {
                if (f.length < 2) continue;
                draw.text(font, KitFont.REGULAR, f[0], x + pad, ty, fs, muted[0], muted[1], muted[2], 1);
                String v = f[1];
                float vw = font.advance(KitFont.BOLD, v) * (fs / KitFont.unit());
                draw.text(font, KitFont.BOLD, v, x + w - pad - vw, ty, fs, lum[0] * 0.87F, lum[1] * 0.78F, lum[2] * 0.45F, 1);
                ty += lineH;
            }
        }
    }

    // ---- input: mouse ------------------------------------------------------
    public static void mouseMove(float mx, float my) {
        mouseX = mx;
        mouseY = my;
        KitDocument d = doc();
        if (d == null) return;
        KitElement hit = pickAt(d.root, mx, my, 0);
        if (hover != null) hover.hovered = false;
        hover = hit;
        if (hover != null) {
            hover.hovered = true;
            if (hover.tooltip != null && hover != tooltipOwner) {
                tooltipOwner = hover;
                tooltipDelay = 0.30F;
            }
        } else {
            tooltipOwner = null;
        }
    }

    /** pick that understands scroll-area offsets. */
    private static KitElement pickAt(KitElement el, float mx, float my, float offY) {
        if (!el.visible) return null;
        for (int i = el.children.size() - 1; i >= 0; i--) {
            KitElement c = el.children.get(i);
            KitElement hit = "scroll-area".equals(el.type)
                ? pickAt(c, mx, my + el.scrollY, el.scrollY)
                : pickAt(c, mx, my, offY);
            if (hit != null) return hit;
        }
        boolean interactive = !el.id.isEmpty() || el.action != null || "slider".equals(el.type)
            || "toggle".equals(el.type) || "option".equals(el.type) || "textinput".equals(el.type);
        if (interactive && offY != 0) {
            if (mx >= el.x && mx <= el.x + el.w && my - offY >= el.y && my - offY <= el.y + el.h) return el;
        } else if (interactive && el.hitTest(mx, my)) {
            return el;
        }
        return null;
    }

    public static void mouseDown(int button, int mods) {
        pressMods = mods;
        KitDocument d = doc();
        if (d == null) return;
        if (hover != null && hover.enabled) {
            hover.pressed = true;
            pressedOn = hover;
            // sliders track the press-drag; textinput takes the caret
            if ("textinput".equals(hover.type)) {
                takeTextInput(hover);
                placeCaretAt(hover, mouseX);
                return;
            }
            if ("slider".equals(hover.type)) {
                if (hover.hitTest(mouseX, mouseY)) {
                    setSliderFromMouse(hover);
                }
                activate(hover, button);
                return;
            }
        }
        // click outside any panel while holding an item = drop into the world
        if (held != null && !held.isEmpty()) {
            boolean overPanel = hover != null;
            if (!overPanel && svc != null) {
                dropHeldToWorld();
            }
        }
    }

    private static void dropHeldToWorld() {
        if (svc != null) {
            svc.dropStack(held);
        }
        held = null;
        heldFromSlot = -1;
    }

    public static void mouseUp(int button) {
        KitDocument d = doc();
        if (d == null) return;
        if (pressedOn != null) {
            pressedOn.pressed = false;
            KitElement el = pressedOn;
            pressedOn = null;
            if (el.hitTest(mouseX, mouseY)) {
                activate(el, button);
            }
        }
    }

    /** place the text caret under the mouse (approximate glyph hit). */
    private static void placeCaretAt(KitElement el, float mx) {
        KitText tf = textFields.get(el);
        if (tf == null) return;
        String t = tf.text();
        float fs = el.style.fontSize * uiScale;
        float tx = el.x + el.style.padL * uiScale;
        float avail = el.w - (el.style.padL + el.style.padR) * uiScale;
        float caretW = font.advance(KitFont.REGULAR, t.substring(0, tf.caret())) * (fs / KitFont.unit());
        if (caretW > avail) tx -= caretW - avail;
        float bestF = t.length();
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i <= t.length(); i++) {
            float w = font.advance(KitFont.REGULAR, t.substring(0, i)) * (fs / KitFont.unit());
            float dist = Math.abs(tx + w - mx);
            if (dist < bestDist) {
                bestDist = dist;
                bestF = i;
            }
        }
        tf.setText(t);
        tf.moveCaret((int) bestF);
    }

    private static void setSliderFromMouse(KitElement el) {
        float frac = Math.max(0, Math.min(1, (mouseX - el.x) / Math.max(1, el.w)));
        el.value = el.min + frac * (el.max - el.min);
    }

    // ---- activation routing ----------------------------------------------------
    private static void activate(KitElement el, int button) {
        if (!el.enabled) return;
        switch (el.type) {
            case "toggle" -> {
                el.on = !el.on;
                if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, el.on);
            }
            case "option" -> {
                // mouse over the control: pick the clicked segment; focused
                // but activated by keyboard/gamepad: cycle the selection.
                if (el.hitTest(mouseX, mouseY)) {
                    float bw = Math.max(60 * uiScale, (el.w - (el.options.size() - 1) * 4) / (float) el.options.size());
                    int idx = (int)((mouseX - el.x) / (bw + 4));
                    idx = Math.max(0, Math.min(el.options.size() - 1, idx));
                    el.selected = idx;
                } else {
                    el.selected = (el.selected + 1) % el.options.size();
                }
                if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, el.options.get(el.selected));
            }
            case "slider" -> {
                if (el.bindValue != null) KitDocument.MODEL.set(el.bindValue, Math.round(el.value));
            }
            case "textinput" -> takeTextInput(el);
        }
        String action = el.action != null ? el.action : el.id;
        if (action != null && !action.isEmpty()) {
            action = action.contains("#") ? action.substring(0, action.indexOf('#')) : action;
            int itemIndex = nearestItemIndex(el);
            uiTick();
            bf.ui.prod.Screens.onAction(action, el, itemIndex, button, pressMods);
        }
    }

    /** walk to the nearest generated-list ancestor for the item index. */
    private static int nearestItemIndex(KitElement el) {
        for (KitElement e = el; e != null; e = e.parent) {
            if (e.itemIndex >= 0) return e.itemIndex;
        }
        return -1;
    }

    private static void uiTick() {
        // audio consumer: the UI-sound fader path (B3) - category 'ui' so the
        // UI-volume fader scales it (regression-verified, not just a label)
        if (svc != null) {
            try {
                bf.game.GameState st = svc.state();
                bf.entity.Player p = svc.player();
                if (st != null && st.audio != null && p != null
                    && bf.gfx.Settings.get().bool("uiTicks")) {
                    st.audio.play(p.world(), "ui_click", 0, 0, 0, 1.0F);
                }
            } catch (Throwable ignore) {
            }
        }
    }

    // ---- input: keyboard -------------------------------------------------------
    /** returns true when the key was consumed (gameplay shortcuts stop). */
    public static boolean key(int glfwKey, int mods) {
        if (!active()) return false;
        // a focused textinput owns printable keys + edit chords (C2)
        if (textInputOwner != null) {
            KitText tf = textFields.get(textInputOwner);
            if (tf != null) {
                if (glfwKey == 257 || glfwKey == 335) { // enter: commit + release
                    releaseTextInput(true);
                    return true;
                }
                if (glfwKey == 258 && (mods & 1) != 0) { // shift+tab escapes the field
                    textInputOwner = null;
                    return tabFocus(true);
                }
                return tf.key(glfwKey, 0, mods);
            }
        }
        switch (glfwKey) {
            case 258 -> { return tabFocus((mods & 1) == 0); }
            case 262, 263, 264, 265 -> { return focusDirectional(glfwKey); }
            case 32, 257, 335 -> {
                if (focusEl != null) {
                    activate(focusEl, 0);
                    return true;
                }
                return false;
            }
            case 269 -> { // END: sliders jump to max (accessibility nicety)
                if (focusEl != null && "slider".equals(focusEl.type)) {
                    focusEl.value = focusEl.max;
                    if (focusEl.bindValue != null) KitDocument.MODEL.set(focusEl.bindValue, Math.round(focusEl.value));
                    return true;
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    public static void text(int codepoint) {
        if (textInputOwner != null) {
            KitText tf = textFields.get(textInputOwner);
            if (tf != null && tf.insert(codepoint)) {
                textInputOwner.caretBlink = 0;
            }
        }
    }

    /** claim the KitText for a textinput element (lazily created). */
    static KitText takeTextInput(KitElement el) {
        textInputOwner = el;
        focusEl = el;
        el.caretBlink = 0;
        KitText tf = textFields.get(el);
        if (tf == null) {
            tf = new KitText(el.maxLength, clipboardGetter(), clipboardSetter());
            tf.setText(el.text);
            textFields.put(el, tf);
        }
        return tf;
    }

    static void releaseTextInput(boolean commit) {
        KitText tf = textFields.get(textInputOwner);
        if (tf != null && commit) {
            textInputOwner.text = tf.text();
            if (textInputOwner.bindText != null) {
                KitDocument.MODEL.set(textInputOwner.bindText, tf.text());
            }
            bf.ui.prod.Screens.onAction(textInputOwner.action != null ? textInputOwner.action : textInputOwner.id,
                textInputOwner, -1, 0, 0);
        }
        textInputOwner = null;
    }

    private static Supplier<String> clipboardGetter() {
        return () -> {
            try {
                String s = GLFW.glfwGetClipboardString(glfwWindow);
                return s;
            } catch (Throwable t) {
                return "";
            }
        };
    }

    private static java.util.function.BiConsumer<String, String> clipboardSetter() {
        return (s, mode) -> {
            try {
                GLFW.glfwSetClipboardString(glfwWindow, s);
            } catch (Throwable ignore) {
            }
        };
    }

    // ---- focus navigation ---------------------------------------------------
    private static List<KitElement> focusRing() {
        List<KitElement> ring = new ArrayList<>();
        KitDocument d = doc();
        if (d == null) return ring;
        d.root.forEach(el -> {
            if (el.focusable()) ring.add(el);
        });
        return ring;
    }

    private static boolean tabFocus(boolean forward) {
        List<KitElement> ring = focusRing();
        if (ring.isEmpty()) return false;
        int next = focusEl == null ? 0 : Math.floorMod(ring.indexOf(focusEl) + (forward ? 1 : -1), ring.size());
        focusEl = ring.get(next);
        scrollFocusedIntoView();
        return true;
    }

    private static boolean focusDirectional(int glfwKey) {
        List<KitElement> ring = focusRing();
        if (ring.isEmpty()) return true;
        if (focusEl != null && "slider".equals(focusEl.type)) {
            // left/right nudge slider values (fine control without the mouse)
            float step = (focusEl.max - focusEl.min) / 20.0F;
            if (glfwKey == 263) focusEl.value = Math.max(focusEl.min, focusEl.value - step);
            if (glfwKey == 262) focusEl.value = Math.min(focusEl.max, focusEl.value + step);
            if (focusEl.bindValue != null) {
                KitDocument.MODEL.set(focusEl.bindValue, Math.round(focusEl.value));
                bf.ui.prod.Screens.onAction(focusEl.action != null ? focusEl.action : focusEl.id,
                    focusEl, -1, 0, 0);
            }
            return true;
        }
        if (focusEl == null) {
            focusEl = ring.get(0);
            scrollFocusedIntoView();
            return true;
        }
        KitElement best = null;
        float bestScore = Float.MAX_VALUE;
        for (KitElement cand : ring) {
            float dx = cand.centerX() - focusEl.centerX();
            float dy = cand.centerY() - focusEl.centerY();
            boolean dirOK = switch (glfwKey) {
                case 262 -> dx > 4;   // right
                case 263 -> dx < -4;  // left
                case 265 -> dy < -4;  // up
                default -> dy > 4;     // down
            };
            if (!dirOK) continue;
            float score = Math.abs(dx) + Math.abs(dy);
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        if (best != null) {
            focusEl = best;
            scrollFocusedIntoView();
        }
        return true;
    }

    private static void scrollFocusedIntoView() {
        if (focusEl == null) return;
        KitElement p = focusEl.parent;
        while (p != null) {
            if ("scroll-area".equals(p.type)) {
                if (focusEl.y + focusEl.h > p.y + p.h) {
                    p.scrollY += (focusEl.y + focusEl.h) - (p.y + p.h);
                }
                if (focusEl.y < p.y) {
                    p.scrollY -= p.y - focusEl.y;
                }
                p.scrollY = Math.max(0, Math.min(p.scrollMax, p.scrollY));
                return;
            }
            p = p.parent;
        }
    }

    // ---- gamepad entry points (GamepadNav dispatches here) ---------------------
    public static void gamepadFocus(int dirKey) {
        focusDirectional(dirKey);
    }

    public static void gamepadActivate() {
        if (focusEl != null) activate(focusEl, 0);
        else tabFocus(true);
    }

    public static void gamepadCancel() {
        escape();
    }

    public static void gamepadTab(boolean forward) {
        tabFocus(forward);
    }

    /** bumper navigation between tab groups (buttons named tab-*). */
    public static void gamepadTabGroup(int dir) {
        KitDocument d = doc();
        if (d == null) return;
        List<KitElement> tabs = new ArrayList<>();
        d.root.forEach(el -> {
            if ("tab".equals(el.type) && el.action != null) tabs.add(el);
        });
        if (tabs.isEmpty()) return;
        int idx = 0;
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).classes.contains("tab-selected")) idx = i;
        }
        KitElement next = tabs.get(Math.floorMod(idx + dir, tabs.size()));
        activate(next, 0);
    }

    public static void gamepadScroll(float dy) {
        KitDocument d = doc();
        if (d == null) return;
        KitElement target = null;
        if (hover != null) {
            for (KitElement e = hover; e != null; e = e.parent) {
                if ("scroll-area".equals(e.type)) { target = e; break; }
            }
        }
        if (target == null) {
            final KitElement[] found = new KitElement[1];
            d.root.forEach(el -> {
                if (found[0] == null && "scroll-area".equals(el.type) && el.scrollMax > 0) found[0] = el;
            });
            target = found[0];
        }
        if (target != null) {
            target.scrollY = Math.max(0, Math.min(target.scrollMax, target.scrollY + dy));
        }
    }

    public static void onGamepad(boolean connected, String name) {
        if (connected) notify("CONTROLLER", name + " CONNECTED");
    }

    // ---- scroll ---------------------------------------------------------------
    public static void scroll(int delta) {
        KitDocument d = doc();
        if (d == null) return;
        KitElement target = null;
        for (KitElement e = hover; e != null; e = e.parent) {
            if ("scroll-area".equals(e.type)) { target = e; break; }
        }
        if (target == null) {
            final KitElement[] found = new KitElement[1];
            d.root.forEach(el -> {
                if (found[0] == null && "scroll-area".equals(el.type) && el.scrollMax > 0) found[0] = el;
            });
            target = found[0];
        }
        if (target != null) {
            target.scrollY = Math.max(0, Math.min(target.scrollMax, target.scrollY - delta * 18 * uiScale));
        }
    }

    // ---- drag & drop state (exposed for the inventory controller) ---------------
    // R22: the cursor-held stack lives in the bf.ui.Ui facade so BOTH hosts
    // (Kit legacy + RmlUi production) share ONE held state; the KitApp-local
    // field is dead. The public surface is kept for the existing callers.
    public static bf.game.ItemStack heldStack() {
        return bf.ui.Ui.heldStack();
    }

    public static void setHeld(bf.game.ItemStack stack, int fromSlot) {
        bf.ui.Ui.setHeld(stack, fromSlot);
    }

    public static int heldFromSlot() {
        return bf.ui.Ui.heldFromSlot();
    }

    /** never lose a stack when a screen closes mid-drag (facade-owned state). */
    private static void returnHeldToInventory() {
        bf.ui.Ui.returnHeldToInventory();
    }

    public static void updateHeld(java.util.function.UnaryOperator<bf.game.ItemStack> op) {
        bf.ui.Ui.updateHeld(op);
    }

    // ---- display confirm (B1) -----------------------------------------------------
    public static void beginDisplayConfirm() {
        if (DisplayService.get().applyCandidate()) {
            displayConfirmVisible = true;
            push("confirm");
        } else {
            notify("DISPLAY", "MODE REJECTED: " + DisplayService.get().lastError());
        }
    }

    public static boolean displayConfirmVisible() {
        return displayConfirmVisible;
    }

    public static void finishDisplayConfirm(boolean keep) {
        if (keep) {
            DisplayService.get().confirm();
            notify("DISPLAY", "MODE KEPT: " + DisplayService.get().candidateLabel());
        } else {
            DisplayService.get().restore();
            notify("DISPLAY", "PREVIOUS MODE RESTORED");
        }
        displayConfirmVisible = false;
        if ("confirm".equals(current())) pop();
    }

    // ---- resize + harness --------------------------------------------------------
    public static void resize(int w, int h) {
        fbW = w;
        fbH = h;
        if (booted) relayoutAll();
    }

    public static int fbW() { return fbW; }
    public static int fbH() { return fbH; }

    public static void forceRelayout() {
        if (!booted) return;
        KitDocument d = doc();
        if (d != null) {
            d.applyBindings();
            relayout();
        }
    }

    public static float[] elementBox(String doc, String id) {
        KitDocument d = docs.get(doc);
        if (d == null) return null;
        KitElement el = findByRawId(d.root, id);
        return el == null ? null : new float[]{el.x, el.y, el.w, el.h};
    }

    /** id lookup ignoring the "#n" generated suffixes. */
    public static KitElement findByRawId(KitElement root, String id) {
        String want = id.contains("#") ? id : id;
        KitElement[] found = new KitElement[1];
        root.forEach(el -> {
            if (found[0] == null) {
                String e = el.id.contains("#") ? el.id.substring(0, el.id.indexOf('#')) : el.id;
                if (e.equals(want)) found[0] = el;
            }
        });
        return found[0];
    }

    public static KitDocument document(String name) {
        return docs.get(name);
    }

    /** test/harness activation by raw id (mirrors a real click). */
    public static void clickById(String docName, String id) {
        KitDocument d = docs.get(docName);
        if (d == null) return;
        KitElement el = findByRawId(d.root, id);
        if (el != null) {
            activate(el, 0);
        }
    }

    /** test/harness: click a generated list item by ACTION + index
     *  (mirrors a real click: same activation path as mouse/gamepad). */
    public static void clickAction(String docName, String action, int itemIndex) {
        KitDocument d = docs.get(docName);
        if (d == null) return;
        KitElement[] found = new KitElement[1];
        d.root.forEach(el -> {
            if (found[0] != null) return;
            if (action.equals(el.action) && el.itemIndex == itemIndex) found[0] = el;
        });
        if (found[0] != null) {
            activate(found[0], 0);
        }
    }

    /** test/harness: click a generated list item (raw id + item index). */
    public static void clickItem(String docName, String rawId, int itemIndex) {
        KitDocument d = docs.get(docName);
        if (d == null) return;
        KitElement[] found = new KitElement[1];
        d.root.forEach(el -> {
            if (found[0] != null || !"slot".equals(el.type)) return;
            String e = el.id.contains("#") ? el.id.substring(0, el.id.indexOf('#')) : el.id;
            if (e.equals(rawId) && el.itemIndex == itemIndex) found[0] = el;
        });
        if (found[0] != null) activate(found[0], 0);
    }

    public static int notificationCount() {
        return notifyItems.size();
    }

    /** test/harness: the focused control (keyboard/gamepad navigation proof). */
    public static KitElement focusElement() {
        return focusEl;
    }

    public static String report() {
        return String.format(Locale.ROOT,
            "kitapp: init=%.1fms layout=%.2fms render-ema=%.3fms fb=%dx%d scale=%.2f screens=%d held=%s",
            initNanos / 1e6, layoutNanos / 1e6, emaRenderNanos / 1e6, fbW, fbH, uiScale,
            stack.size(), held == null ? "none" : held.count + "x" + held.itemId);
    }

    /** GL state restore for the KitDraw pass (scissor cleanup safety). */
    public static void glCleanup() {
        GL11.glDisable(3089);
    }
}
