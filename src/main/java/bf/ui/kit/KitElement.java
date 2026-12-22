package bf.ui.kit;

import java.util.ArrayList;
import java.util.List;

/**
 * R13 UiKit ELEMENT - the retained-mode node.
 *
 * One node type carries every widget: type + style carry the visual role
 * (column/row/text/button/toggle/slider/option/tabs/slot/bar/tooltip), the
 * states are data (hover/active/focus/enabled/visible), actions are names
 * dispatched through the coordinator (never Java callbacks stored in
 * markup), and bindings are declarative references resolved per frame from
 * the view-model registry (KitDocument.Model).
 */
public final class KitElement {
    public final String type;
    public String id;
    public final List<String> classes;
    public final KitStyle style;
    public final List<KitElement> children = new ArrayList<>();

    // content
    public String text = "";
    /** wrapped text lines (filled by the layout pass when width-constrained) */
    public final java.util.ArrayList<String> lines = new java.util.ArrayList<>();
    public String bindText;         // model path for text
    public String bindVisible;      // model path for visibility
    public String action;           // dispatched through the host action router
    public Tooltip tooltip;         // nullable

    // R14: dynamic lists (repeater / slotgrid): rebuilt from MODEL[bindList]
    public String bindList;         // model path -> List<Map<String,Object>>
    public String listKey;          // per-item key pushed back to MODEL on activate ("itemIndex")
    public com.google.gson.JsonObject template; // authored once; instantiated per item
    public int itemIndex = -1;      // set on generated children (index in the list)

    // R14: icon content (atlas layer >= 0, or model/glyph quads)
    public String bindIcon;         // model path -> int itemId (icon resolved by host)
    public int iconItemId;

    // R14: textinput state (editing shared through KitText)
    public int caret;
    public int selAnchor;
    public String placeholder = "";
    public int maxLength = 256;
    public float caretBlink;

    // R14: enabled binding (rows grey out when their setting cannot change)
    public String bindEnabled;

    // control state (sliders/toggles/options/tabs)
    public float value, min, max = 100;
    public boolean on;
    public List<String> options;
    public int selected;
    public String bindValue;        // model path for the control value

    // runtime state
    public boolean visible = true;
    public boolean enabled = true;
    public boolean hovered;
    public boolean pressed;
    public boolean focused;
    public float hoverAmount;       // 0..1, tweened per theme motion tokens

    // layout output
    public float x, y, w, h;
    /** R14: parent pointer (set by the document builder; never rebuild
   *  bookkeeping maps per frame). */
    public KitElement parent;

    // scroll (containers)
    public float scrollY;
    public float scrollMax;        // content height - viewport height (>= 0)

    public static final class Tooltip {
        public final String title;
        public final String body;
        public final String[][] facts;

        Tooltip(String title, String body, String[][] facts) {
            this.title = title;
            this.body = body;
            this.facts = facts;
        }
    }

    public KitElement(String type, String id, List<String> classes, KitStyle style) {
        this.type = type;
        this.id = id == null ? "" : id;
        this.classes = classes == null ? List.of() : classes;
        this.style = style;
    }

    public boolean hitTest(float px, float py) {
        return px >= x && px <= x + w && py >= y && py <= y + h;
    }

    /** deepest interactive element under the point (id must be non-empty or have an action) */
    public KitElement pick(float px, float py) {
        if (!visible) return null;
        for (int i = children.size() - 1; i >= 0; i--) {
            KitElement hit = children.get(i).pick(px, py);
            if (hit != null) return hit;
        }
        boolean interactive = !id.isEmpty() || action != null || "slider".equals(type) || "toggle".equals(type)
            || "option".equals(type) || "tab".equals(type) || "scroll-area".equals(type)
            || "slot".equals(type) || "textinput".equals(type);
        if (interactive && hitTest(px, py)) return this;
        return null;
    }

    /** focusable = interactive AND enabled */
    public boolean focusable() {
        return visible && enabled && ("button".equals(type) || "toggle".equals(type)
            || "slider".equals(type) || "option".equals(type) || "tab".equals(type)
            || "slot".equals(type) || "textinput".equals(type));
    }

    public void forEach(java.util.function.Consumer<KitElement> fn) {
        fn.accept(this);
        for (KitElement c : children) c.forEach(fn);
    }

    public KitElement byId(String target) {
        if (id.equals(target)) return this;
        for (KitElement c : children) {
            KitElement f = c.byId(target);
            if (f != null) return f;
        }
        return null;
    }

    public float centerX() { return x + w * 0.5F; }
    public float centerY() { return y + h * 0.5F; }
}
