import bf.ui.kit.KitDocument;
import bf.ui.kit.KitFont;
import bf.ui.kit.KitLayout;
import bf.ui.kit.KitElement;
import java.io.InputStream;
import java.util.concurrent.*;

/** R14 diagnostic: load each prod doc + run the layout pass (headless, no GL). */
public class KitDocDiag {
    public static void main(String[] args) throws Exception {
        KitFont font = new KitFont(true); // headless mode: AWT only, no GL
        System.out.println("font ok (cjk=" + font.cjkAvailable() + ")");
        KitLayout layout = new KitLayout(font, 1.25F);
        String[] docs = {
            "pause", "inventory", "crafting", "armor", "character", "controls",
            "codex", "graphics", "display", "audio", "confirm", "main_menu",
        };
        for (String name : docs) {
            long t0 = System.nanoTime();
            InputStream in = KitDocDiag.class.getResourceAsStream("/ui_documents/prod/" + name + ".json");
            if (in == null) {
                System.out.println("MISSING " + name);
                continue;
            }
            final KitDocument d = new KitDocument(name, in);
            // seed dynamic lists so the layout exercises generated children
            if (name.equals("inventory")) {
                java.util.List<java.util.Map<String, Object>> hotbar = new java.util.ArrayList<>();
                for (int i = 0; i < 9; i++) {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("slotIndex", i);
                    m.put("icon", 3);
                    m.put("count", "12");
                    m.put("name", "Cedar Log");
                    hotbar.add(m);
                }
                KitDocument.MODEL.set("inv.hotbar", hotbar);
                KitDocument.MODEL.set("inv.pack", new java.util.ArrayList<>(hotbar));
                KitDocument.MODEL.set("inv.catalog", new java.util.ArrayList<>(hotbar));
            }
            if (name.equals("crafting")) {
                java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
                for (int i = 0; i < 20; i++) {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("icon", 3);
                    m.put("name", "Recipe " + i);
                    m.put("desc", "x");
                    m.put("ingredients", "a 1/2");
                    m.put("craftable", true);
                    m.put("state", "READY");
                    m.put("station", "FIELD");
                    rows.add(m);
                }
                KitDocument.MODEL.set("craft.recipes", rows);
            }
            if (name.equals("codex")) {
                java.util.List<java.util.Map<String, Object>> t = new java.util.ArrayList<>();
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("title", "Topic");
                t.add(m);
                KitDocument.MODEL.set("codex.topics", t);
                java.util.List<java.util.Map<String, Object>> es = new java.util.ArrayList<>();
                for (int i = 0; i < 30; i++) {
                    java.util.Map<String, Object> e = new java.util.LinkedHashMap<>();
                    e.put(i % 2 == 0 ? "isPara" : "isHeader", true);
                    e.put("text", "Entry " + i);
                    es.add(e);
                }
                KitDocument.MODEL.set("codex.entries", es);
            }
            if (name.equals("controls")) {
                java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
                for (int i = 0; i < 10; i++) {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("action", "ACTION_" + i);
                    m.put("key", "K" + i);
                    m.put("rebinding", false);
                    rows.add(m);
                }
                KitDocument.MODEL.set("kb.rows", rows);
            }
            if (name.equals("armor")) {
                java.util.List<java.util.Map<String, Object>> slots = new java.util.ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("icon", 7);
                    m.put("label", "S" + i);
                    m.put("name", "Piece");
                    m.put("empty", false);
                    slots.add(m);
                }
                KitDocument.MODEL.set("armor.slots", slots);
                KitDocument.MODEL.set("armor.sockets", new java.util.ArrayList<>(slots));
            }
            if (name.equals("character")) {
                KitDocument.MODEL.set("char.hotbar", new java.util.ArrayList<>());
            }
            ExecutorService ex = Executors.newSingleThreadExecutor();
            Future<?> f = ex.submit(() -> {
                try {
                    d.applyBindings();
                    layout.layout(d.root, 1280, 720);
                } catch (Throwable t) {
                    throw new RuntimeException(t);
                }
            });
            try {
                f.get(8, TimeUnit.SECONDS);
                System.out.printf("ok %-10s %.1fms root=%dx%d%n", name,
                    (System.nanoTime() - t0) / 1e6, (int) d.root.w, (int) d.root.h);
            } catch (TimeoutException te) {
                System.out.println("HANG in " + name);
                f.cancel(true);
            } catch (Exception e) {
                System.out.println("ERROR in " + name + ": " + e.getCause());
            }
            ex.shutdownNow();
        }
        System.out.println("diag done");
    }
}
