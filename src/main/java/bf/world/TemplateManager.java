package bf.world;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.GameState;
import bf.entity.Player;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;

/**
 * STRATA Phase 9: STRUCTURE / MACHINE / AREA TEMPLATE MANAGER.
 *
 * Reusable multi-block templates for Creative (instant ghost-stamp with R
 * rotation + Shift+Wheel vertical offset + 5-level undo) and Survival (a
 * Hologram Blueprint Anchor with a live materials checklist; blocks placed
 * into the ghost OR F on the anchor auto-assembles from the inventory).
 *
 * Ships 4 built-in starter templates (resources/templates/*.json) and
 * persists player-saved regions to templates/<name>.json capturing blocks,
 * NON-CUBE FORMS + ORIENTATIONS and machine cells.
 */
public final class TemplateManager {
    private static final TemplateManager INSTANCE = new TemplateManager();

    public static TemplateManager get() { return INSTANCE; }

    public static final class Template {
        public String key = "template", name = "Template";
        public int w, h, d;
        /** {x, y, z, blockId, shapeWord} - shapeWord 0 = plain cube. */
        public List<int[]> cells = new ArrayList<>();
        public boolean builtin;
    }

    private final List<Template> templates = new ArrayList<>();

    // ---- live selection state (creative ghost + survival blueprint) ----
    public Template selected;
    public int ghostRot;          // 0..3 quarter turns
    public int ghostYOffset;       // Shift+Wheel vertical offset
    /** Creative cursor-follow ghost preview anchor (world coords) or null. */
    public int[] ghostAt;
    /** 5-level undo stack: each entry = {anchorX,anchorY,anchorZ,rot,yOff,templateKey}. */
    private final ArrayDeque<Object[]> undo = new ArrayDeque<>();

    private TemplateManager() {
        for (String f : new String[]{"hydro_power_station", "foundry_smelter_bay",
                "perimeter_floodlight_tower", "starter_workshop"}) {
            try (InputStream in = TemplateManager.class.getResourceAsStream("/templates/" + f + ".json")) {
                if (in != null) {
                    Template t = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    if (t != null) { t.key = f; t.name = f; t.builtin = true; templates.add(t); }
                }
            } catch (Exception e) { System.err.println("[templates] built-in " + f + " failed: " + e); }
        }
        // player-saved templates from the templates/ dir
        try {
            Path dir = Path.of("templates");
            if (Files.isDirectory(dir)) {
                try (var s = Files.list(dir)) {
                    s.filter(p -> p.toString().endsWith(".json")).forEach(p -> {
                        try {
                            Template t = parse(Files.readString(p));
                            if (t != null) templates.add(t);
                        } catch (Exception ignored) { }
                    });
                }
            }
        } catch (Exception ignored) { }
        System.out.println("[templates] " + templates.size() + " templates loaded: " + keys());
    }

    private String keys() {
        StringBuilder sb = new StringBuilder();
        for (Template t : templates) { if (sb.length() > 0) sb.append(", "); sb.append(t.key); }
        return sb.toString();
    }

    private Template parse(String json) {
        try {
            JsonObject o = new Gson().fromJson(json, JsonObject.class);
            Template t = new Template();
            if (o.has("key")) t.key = o.get("key").getAsString();
            if (o.has("name")) t.name = o.get("name").getAsString();
            JsonArray size = o.getAsJsonArray("size");
            t.w = size.get(0).getAsInt(); t.h = size.get(1).getAsInt(); t.d = size.get(2).getAsInt();
            for (var e : o.getAsJsonArray("cells")) {
                JsonArray c = e.getAsJsonArray();
                t.cells.add(new int[]{c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt(),
                        c.get(3).getAsInt(), c.size() > 4 ? c.get(4).getAsInt() : 0});
            }
            return t;
        } catch (Exception e) { return null; }
    }

    public List<Template> all() { return templates; }

    /** PHASE 4: template by key (the /place + blueprint-egg path). */
    public Template templateByKey(String key) {
        for (Template t : templates) if (t.key.equals(key)) return t;
        return null;
    }

    /** PHASE 4: converts a loaded LANDMARK into a template (ghost + R-rotate +
     *  RMB stamp + 5-level /undo all work on templates). Null when the
     *  landmark is not loaded. */
    public static Template fromLandmark(World world, String landmarkKey) {
        if (world == null || world.gen.landmarks == null) return null;
        var l = world.gen.landmarks.get(landmarkKey);
        if (l == null) return null;
        Template t = new Template();
        t.key = l.key;
        t.name = l.key;
        t.w = l.w; t.h = l.h; t.d = l.d;
        for (int i = 0; i < l.count; i++)
            t.cells.add(new int[]{l.cellX[i], l.cellY[i], l.cellZ[i],
                    l.matBlocks[l.cellMat[i]] & 0xFF,
                    ((l.cellForm[i] & 0x3F) | ((l.cellOrient[i] & 0x3F) << 6))});
        return t;
    }

    // ------------------------------------------------------------------ /template command

    /** Handles /template pos1|pos2|save|load|list|delete|undo|clear. */
    public String command(String[] a, World world, Player player, GameState state) {
        String sub = a.length < 2 ? "list" : a[1].toLowerCase();
        switch (sub) {
            case "list" -> {
                StringBuilder sb = new StringBuilder("templates: ");
                for (Template t : all())
                    sb.append(t.key).append(t.builtin ? "*" : "").append(" (").append(t.w).append("x")
                            .append(t.h).append("x").append(t.d).append(")  ");
                return sb + "| * = built-in  (/template load <name>, pos1/pos2/save <name>)";
            }
            case "pos1" -> {
                int[] p = { (int) Math.floor(player.x), (int) Math.floor(player.y), (int) Math.floor(player.z) };
                sel1 = p;
                return "corner 1 set at " + p[0] + "," + p[1] + "," + p[2];
            }
            case "pos2" -> {
                int[] p = { (int) Math.floor(player.x), (int) Math.floor(player.y), (int) Math.floor(player.z) };
                sel2 = p;
                return "corner 2 set at " + p[0] + "," + p[1] + "," + p[2];
            }
            case "save" -> {
                if (a.length < 3) return "/template save <name>";
                if (sel1 == null || sel2 == null) return "set both corners first (/template pos1, /template pos2)";
                String name = a[2].toLowerCase().replaceAll("[^a-z0-9_]", "");
                if (name.isEmpty()) return "bad name";
                Template t = capture(sel1, sel2, world);
                if (t == null) return "region capture failed";
                t.key = name; t.name = name;
                templates.removeIf(x -> x.key.equals(name));
                templates.add(t);
                try {
                    Path dir = Path.of("templates");
                    Files.createDirectories(dir);
                    Files.writeString(dir.resolve(name + ".json"), serialize(t));
                    return "saved '" + name + "' (" + t.w + "x" + t.h + "x" + t.d + ", " + t.cells.size() + " cells, shapes+machines included)";
                } catch (Exception e) { return "save failed: " + e; }
            }
            case "load" -> {
                if (a.length < 3) return "/template load <name>";
                Template t = null;
                for (Template x : all()) if (x.key.equals(a[2].toLowerCase())) { t = x; break; }
                if (t == null) return "unknown template (see /template list)";
                selected = t;
                ghostRot = 0; ghostYOffset = 0;
                return "selected '" + t.key + "' - RMB (creative) stamps at the cursor; R rotates, Shift+Wheel vertical offset";
            }
            case "delete" -> {
                if (a.length < 3) return "/template delete <name>";
                boolean removed = templates.removeIf(x -> x.key.equals(a[2].toLowerCase()));
                if (removed) {
                    try { Files.deleteIfExists(Path.of("templates", a[2].toLowerCase() + ".json")); } catch (Exception ignored) { }
                    return "deleted";
                }
                return "unknown template";
            }
            case "undo" -> {
                if (undo.isEmpty()) return "nothing to undo";
                Object[] entry = undo.pop();
                Template t = (Template) entry[5];
                int rot = (int) entry[3], yOff = (int) entry[4];
                int ax = (int) entry[0], ay = (int) entry[1], az = (int) entry[2];
                // erase the stamped volume back to air within the template's own bounds
                for (int x = 0; x < t.w; x++)
                    for (int z = 0; z < t.d; z++)
                        for (int y = 0; y < t.h; y++) {
                            int wx = ax + rotX(x, z, rot, t.w, t.d), wz = az + rotZ(x, z, rot, t.w, t.d);
                            Chunk c = world.chunkAt(wx, wz);
                            if (c == null) continue;
                            c.setBlockRaw(wx & 15, ay + y + yOff, wz & 15, 0);
                            c.setShape(wx & 15, ay + y + yOff, wz & 15, 0);
                            c.markDirty();
                        }
                return "undone (" + undo.size() + " undo levels left)";
            }
            case "clear" -> {
                selected = null; ghostAt = null;
                return "selection cleared";
            }
            default -> { return "usage: /template list|pos1|pos2|save|load|delete|undo|clear"; }
        }
    }

    private int[] sel1, sel2;

    /** Captures the region between the two corners (blocks + shapes + machines). */
    private Template capture(int[] a, int[] b, World world) {
        int x0 = Math.min(a[0], b[0]), x1 = Math.max(a[0], b[0]);
        int y0 = Math.max(1, Math.min(a[1], b[1])), y1 = Math.min(Chunk.SY - 2, Math.max(a[1], b[1]));
        int z0 = Math.min(a[2], b[2]), z1 = Math.max(a[2], b[2]);
        if (x1 - x0 > 48 || y1 - y0 > 48 || z1 - z0 > 48) return null;   // bounded
        Template t = new Template();
        t.w = x1 - x0 + 1; t.h = y1 - y0 + 1; t.d = z1 - z0 + 1;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    int id = world.getBlock(x, y, z);
                    if (id <= 0) continue;
                    int shape = world.shapeAt(x, y, z);
                    t.cells.add(new int[]{x - x0, y - y0, z - z0, id, shape});
                }
        return t;
    }

    private String serialize(Template t) {
        JsonObject o = new JsonObject();
        o.addProperty("key", t.key);
        o.addProperty("name", t.name);
        JsonArray size = new JsonArray();
        size.add(t.w); size.add(t.h); size.add(t.d);
        o.add("size", size);
        JsonArray cells = new JsonArray();
        for (int[] c : t.cells) {
            JsonArray j = new JsonArray();
            j.add(c[0]); j.add(c[1]); j.add(c[2]); j.add(c[3]); j.add(c[4]);
            cells.add(j);
        }
        o.add("cells", cells);
        return new Gson().toJson(o);
    }

    // ------------------------------------------------------------------ stamping

    /** Rotates a template cell X by quarter turns. */
    private static int rotX(int x, int z, int quarter, int w, int d) {
        return switch (quarter & 3) {
            case 1 -> z;
            case 2 -> w - 1 - x;
            case 3 -> d - 1 - z;
            default -> x;
        };
    }

    private static int rotZ(int x, int z, int quarter, int w, int d) {
        return switch (quarter & 3) {
            case 1 -> w - 1 - x;
            case 2 -> d - 1 - z;
            case 3 -> z;
            default -> z;
        };
    }

    /** Applies the current rotation to a shape orientation word. */
    private static int rotShape(int shape, int quarter) {
        if (shape == 0) return 0;
        int form = shape & 0x3F;
        int orient = (shape >> 6) & 0x3F;
        int yaw = (orient + quarter) & 3;
        orient = (orient & ~3) | yaw;
        return form | (orient << 6);
    }

    /** Creative: stamps the selected template at the anchor, pushing an undo level. */
    public String stampAt(World world, int ax, int ay, int az) {
        if (selected == null) return "no template selected (/template load <name>)";
        Template t = selected;
        int stamped = 0;
        for (int[] c : t.cells) {
            int wx = ax + rotX(c[0], c[2], ghostRot, t.w, t.d);
            int wz = az + rotZ(c[0], c[2], ghostRot, t.w, t.d);
            int wy = ay + c[1] + ghostYOffset;
            Chunk ch = world.chunkAt(wx, wz);
            if (ch == null) continue;
            int lx = wx & 15, lz = wz & 15;
            if (wy <= 0 || wy >= Chunk.SY) continue;
            ch.setBlockRaw(lx, wy, lz, c[3]);
            ch.setShape(lx, wy, lz, rotShape(c[4], ghostRot));
            ch.markDirty();
            world.voxelDirty.add(Chunk.key(ch.cx, ch.cz));
            stamped++;
        }
        if (stamped > 0) {
            undo.push(new Object[]{ax, ay, az, ghostRot, ghostYOffset, t});
            while (undo.size() > 5) undo.pop();
            return "stamped '" + t.key + "' (" + stamped + " cells; /template undo)";
        }
        return "chunk not loaded";
    }

    /** Survival: materials checklist - missing {blockId -> count} for the anchor. */
    public java.util.Map<Integer, int[]> materialsNeeded(Template t, bf.game.PlayerInventory inv) {
        java.util.Map<Integer, int[]> need = new java.util.HashMap<>();
        for (int[] c : t.cells) {
            int id = c[3];
            need.computeIfAbsent(id, k -> new int[]{0})[0]++;
        }
        // subtract what the inventory holds
        for (var e : new ArrayList<>(need.entrySet())) {
            int have = inv.countOf(e.getKey());
            int missing = e.getValue()[0] - have;
            e.getValue()[0] = Math.max(0, missing);
        }
        return need;
    }
}
