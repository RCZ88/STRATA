package bf.ui.kit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R13 UiKit DOCUMENT - "strata.ui.doc.v1" (R14: dynamic lists + localization).
 *
 * A document is a JSON element tree + optional strings table. Documents are
 * pure data: ids/classes/actions/bindings only - no logic. Runtime data
 * comes from the view-model registry (bind*) so re-skinning or authoring a
 * new screen requires zero Java (the R13/R14 architecture requirement).
 *
 * Element fields:
 *   type: column|row|text|button|toggle|slider|option|tabs|tab|slot|slotgrid|
 *         bar|divider|spacer|scroll-area|repeater|textinput|icon|tooltip-anchor
 *   id, classes[], text, action
 *   bind: { text, visible, value, list, icon, enabled }  (view-model paths)
 *   bindList: model path -> List<Map<String,Object>>; one template instance
 *             per item, with "{field}" substitution in text/tooltip facts and
 *             "#i" item-index suffix on ids/actions (dynamic lists, grids).
 *   template: the per-item element tree for bindList containers
 *   tooltip: { title, body, facts: [[k,v],...] }
 *   control: value/min/max/on/options/selected
 *   placeholder/maxLength: textinput
 *   style: { bg, border, fontSize, ... } (inline, merges over classes)
 *   children: [...]
 *
 * Strings resolution order (localization-ready, R14 C3):
 *   document "strings" table -> /ui_strings.json[<locale>] -> literal text.
 */
public final class KitDocument {
    public static final String FORMAT = "strata.ui.doc.v1";
    public final String name;
    public final KitElement root;
    public final Map<String, String> strings = new HashMap<>();

    /** the view-model: observable paths -> values (host-updated). */
    public static final class Model {
        private final Map<String, Object> values = new LinkedHashMap<>();
        private int revision;

        public Object get(String path) { return values.get(path); }
        public void set(String path, Object v) { values.put(path, v); revision++; }
        /** cheap mutation detection for the per-frame bind pass. */
        public int revision() { return revision; }
        /** R22: read-only iteration for the RmlUi presentation host (no copy). */
        public Iterable<Map.Entry<String, Object>> entries() { return values.entrySet(); }
    }

    public static final Model MODEL = new Model();

    /** global localization table: locale -> key -> text (ui_strings.json). */
    private static final Map<String, Map<String, String>> STRINGS = new LinkedHashMap<>();
    private static String locale = "en";
    private static boolean stringsLoaded;

    /** load /ui_strings.json once (missing file = monolingual literals). */
    static synchronized void loadStringsTable() {
        if (stringsLoaded) return;
        stringsLoaded = true;
        try (InputStream in = KitDocument.class.getResourceAsStream("/ui_strings.json")) {
            if (in == null) return; // optional resource: literals still work
            JsonObject root = KitStyle.parse(in);
            for (Map.Entry<String, JsonElement> loc : root.entrySet()) {
                if (!loc.getValue().isJsonObject()) continue;
                Map<String, String> table = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> e : loc.getValue().getAsJsonObject().entrySet()) {
                    table.put(e.getKey(), e.getValue().getAsString());
                }
                STRINGS.put(loc.getKey(), table);
            }
        } catch (Exception e) {
            System.err.println("[uikit] ui_strings.json load failed: " + e);
        }
    }

    public static synchronized void setLocale(String l) {
        loadStringsTable();
        if (l != null && STRINGS.containsKey(l)) locale = l;
    }

    public static synchronized String locale() {
        return locale;
    }

    /** resolve a text key: doc strings -> ui_strings[locale] -> literal. */
    String resolveText(String key) {
        String v = strings.get(key);
        if (v != null) return v;
        Map<String, String> table = STRINGS.get(locale);
        if (table != null) {
            v = table.get(key);
            if (v != null) return v;
        }
        return key;
    }

    public KitDocument(String name, InputStream in) {
        loadStringsTable();
        this.name = name;
        JsonObject root = KitStyle.parse(in);
        if (root.has("format") && !FORMAT.equals(root.get("format").getAsString())) {
            throw new IllegalStateException("bad doc format in " + name);
        }
        JsonObject stringsNode = root.has("strings") ? root.getAsJsonObject("strings") : null;
        if (stringsNode != null) {
            for (Map.Entry<String, JsonElement> e : stringsNode.entrySet()) {
                strings.put(e.getKey(), e.getValue().getAsString());
            }
        }
        JsonObject rootEl = root.has("root") ? root.getAsJsonObject("root") : root.getAsJsonObject("element");
        this.root = build(rootEl);
        if (this.root.type == null) {
            throw new IllegalStateException("doc " + name + " has no root element");
        }
    }

    private KitElement build(JsonObject node) {
        String type = node.has("type") ? node.get("type").getAsString() : "column";
        String id = node.has("id") ? node.get("id").getAsString() : null;
        List<String> classes = new ArrayList<>();
        if (node.has("classes")) {
            for (JsonElement c : node.getAsJsonArray("classes")) classes.add(c.getAsString());
        }
        JsonObject inline = node.has("style") ? node.getAsJsonObject("style") : null;
        KitElement el = new KitElement(type, id, classes, KitStyle.resolve(type, classes, inline));

        if (node.has("text")) {
            String t = node.get("text").getAsString();
            el.text = resolveText(t);
        }
        if (node.has("bind")) {
            JsonObject b = node.getAsJsonObject("bind");
            if (b.has("text")) el.bindText = b.get("text").getAsString();
            if (b.has("visible")) el.bindVisible = b.get("visible").getAsString();
            if (b.has("value")) el.bindValue = b.get("value").getAsString();
            if (b.has("list")) el.bindList = b.get("list").getAsString();
            if (b.has("icon")) el.bindIcon = b.get("icon").getAsString();
            if (b.has("enabled")) el.bindEnabled = b.get("enabled").getAsString();
        }
        if (node.has("listKey")) el.listKey = node.get("listKey").getAsString();
        if (node.has("action")) el.action = node.get("action").getAsString();
        if (node.has("tooltip")) {
            JsonObject tt = node.getAsJsonObject("tooltip");
            String title = tt.has("title") ? tt.get("title").getAsString() : "";
            String body = tt.has("body") ? tt.get("body").getAsString() : "";
            String[][] facts = new String[0][];
            if (tt.has("facts")) {
                JsonArray f = tt.getAsJsonArray("facts");
                facts = new String[f.size()][2];
                for (int i = 0; i < f.size(); i++) {
                    JsonArray pair = f.get(i).getAsJsonArray();
                    facts[i][0] = pair.get(0).getAsString();
                    facts[i][1] = pair.get(1).getAsString();
                }
            }
            el.tooltip = new KitElement.Tooltip(title, body, facts);
        }
        if (node.has("value")) el.value = (float)node.get("value").getAsDouble();
        if (node.has("min")) el.min = (float)node.get("min").getAsDouble();
        if (node.has("max")) el.max = (float)node.get("max").getAsDouble();
        if (node.has("on")) el.on = node.get("on").getAsBoolean();
        if (node.has("options")) {
            el.options = new ArrayList<>();
            for (JsonElement o : node.getAsJsonArray("options")) el.options.add(o.getAsString());
        }
        if (node.has("selected")) el.selected = node.get("selected").getAsInt();
        if (node.has("enabled")) el.enabled = node.get("enabled").getAsBoolean();
        if (node.has("visible")) el.visible = node.get("visible").getAsBoolean();
        if (node.has("placeholder")) el.placeholder = resolveText(node.get("placeholder").getAsString());
        if (node.has("maxLength")) el.maxLength = node.get("maxLength").getAsInt();

        if (node.has("children")) {
            for (JsonElement c : node.getAsJsonArray("children")) {
                KitElement child = build(c.getAsJsonObject());
                child.parent = el;
                el.children.add(child);
            }
        }
        // dynamic-list containers author their per-item tree under "template"
        if (node.has("template")) {
            el.template = node.getAsJsonObject("template");
        }
        return el;
    }

    /** apply model bindings (text/visible/value/list/icon/enabled) to the tree. */
    @SuppressWarnings("unchecked")
    public void applyBindings() {
        root.forEach(el -> {
            if (el.bindText != null) {
                Object v = MODEL.get(el.bindText);
                el.text = v == null ? "" : String.valueOf(v);
            }
            if (el.bindVisible != null) {
                Object v = MODEL.get(el.bindVisible);
                el.visible = v == null || Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
            }
            if (el.bindEnabled != null) {
                Object v = MODEL.get(el.bindEnabled);
                el.enabled = v == null || Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
            }
            if (el.bindValue != null) {
                Object v = MODEL.get(el.bindValue);
                if (v instanceof Number n) {
                    el.value = n.floatValue();
                } else if (v instanceof Boolean b) {
                    el.on = b;
                } else if (v instanceof String s && el.options != null) {
                    el.selected = Math.max(0, el.options.indexOf(s));
                }
            }
            if (el.bindIcon != null) {
                Object v = MODEL.get(el.bindIcon);
                el.iconItemId = v instanceof Number n ? n.intValue() : 0;
            }
        });
        // dynamic lists: rebuild generated subtrees (deepest-first is safe;
        // generated children carry itemIndex >= 0 and are pruned each pass)
        rebuildLists(root);
    }

    /** instantiate el.template once per MODEL[el.bindList] item. */
    @SuppressWarnings("unchecked")
    private void rebuildLists(KitElement el) {
        if (el.bindList != null && el.template != null) {
            Object v = MODEL.get(el.bindList);
            List<?> items = v instanceof List<?> l ? l : List.of();
            el.children.clear();
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                Map<String, Object> fields = item instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of("value", item);
                KitElement gen = instantiate(el.template, fields, i);
                gen.itemIndex = i;
                el.children.add(gen);
            }
        }
        for (int i = 0; i < el.children.size(); i++) {
            rebuildLists(el.children.get(i));
        }
    }

    /** one template instance: "{field}" substitution + "#i" id/action suffix.
     *  Fully JSON-driven: children recurse through the RAW template nodes so
     *  the built subtree never aliases the authored tree. */
    private KitElement instantiate(JsonObject node, Map<String, Object> fields, int index) {
        KitElement el = build(node);
        if (el.text != null) el.text = subst(el.text, fields);
        if (el.placeholder != null && !el.placeholder.isEmpty()) el.placeholder = subst(el.placeholder, fields);
        if (!el.id.isEmpty()) el.id = subst(el.id, fields) + "#" + index;
        if (el.action != null) el.action = subst(el.action, fields);
        // the host resolves WHICH list item fired by walking to the nearest
        // ancestor with itemIndex >= 0 (actions stay per-row identical)
        if (el.bindIcon != null && el.bindIcon.startsWith("item.")) {
            Object v = fields.get(el.bindIcon.substring(5));
            el.iconItemId = v instanceof Number n ? n.intValue() : 0;
            el.bindIcon = null;
        }
        // per-item bindings resolve at instantiation time (each generated row
        // sees its OWN fields; no global model path can vary per row)
        if (el.bindText != null && el.bindText.startsWith("item.")) {
            Object v = fields.get(el.bindText.substring(5));
            el.text = v == null ? "" : String.valueOf(v);
            el.bindText = null;
        }
        if (el.bindVisible != null && el.bindVisible.startsWith("item.")) {
            Object v = fields.get(el.bindVisible.substring(5));
            el.visible = v == null || Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
            el.bindVisible = null;
        }
        if (el.bindEnabled != null && el.bindEnabled.startsWith("item.")) {
            Object v = fields.get(el.bindEnabled.substring(5));
            el.enabled = v == null || Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
            el.bindEnabled = null;
        }
        if (el.bindValue != null && el.bindValue.startsWith("item.")) {
            Object v = fields.get(el.bindValue.substring(5));
            if (v instanceof Number n) el.value = n.floatValue();
            else if (v instanceof Boolean b) el.on = b;
            else if (v instanceof String s && el.options != null) el.selected = Math.max(0, el.options.indexOf(s));
            el.bindValue = null;
        }
        if (el.tooltip != null) {
            String title = subst(el.tooltip.title, fields);
            String body = subst(el.tooltip.body, fields);
            String[][] facts = new String[el.tooltip.facts.length][];
            for (int f = 0; f < facts.length; f++) {
                facts[f] = new String[] { subst(el.tooltip.facts[f][0], fields),
                    subst(el.tooltip.facts[f][1], fields) };
            }
            el.tooltip = new KitElement.Tooltip(title, body, facts);
        }
        // recurse through the raw children so generated subtrees are fresh
        el.children.clear();
        if (node.has("children")) {
            int i = 0;
            for (JsonElement c : node.getAsJsonArray("children")) {
                KitElement child = instantiate(c.getAsJsonObject(), fields, i);
                child.parent = el;
                el.children.add(child);
                i++;
            }
        }
        return el;
    }

    /** "{field}" -> fields[field] (unknown fields resolve empty). */
    private static String subst(String s, Map<String, Object> fields) {
        if (s.indexOf('{') < 0) return s;
        StringBuilder out = new StringBuilder(s.length() + 16);
        int i = 0;
        while (i < s.length()) {
            int open = s.indexOf('{', i);
            if (open < 0) { out.append(s, i, s.length()); break; }
            int close = s.indexOf('}', open);
            if (close < 0) { out.append(s, i, s.length()); break; }
            out.append(s, i, open);
            Object v = fields.get(s.substring(open + 1, close));
            out.append(v == null ? "" : String.valueOf(v));
            i = close + 1;
        }
        return out.toString();
    }

    @SuppressWarnings("serial")
    static final class Unused { }
}
