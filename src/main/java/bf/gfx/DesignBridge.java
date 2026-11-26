package bf.gfx;

import bf.game.BlockRegistry;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 4: DesignBridge boxmodel pipeline ("strata_boxmodel_v2").
 *
 * Loads JSON prop models (boxmodels/*.json) and compiles them into the
 * standard 13-float terrain vertex layout so machines render through the
 * SAME chunk shader as terrain: full PBR (material atlas layer carries
 * roughness/metallic), sun + RT shadow/GI + fog + the visor heatmaps all
 * just work with zero new shader programs.
 *
 * Format (strata_boxmodel_v2):
 * {
 *   "format": 2, "key": "hydro_turbine",
 *   "cuboids": [
 *     { "from": [x,y,z], "to": [x,y,z],            // block-local 0..1
 *       "material": "smooth_stone",                  // block key -> atlas layers + PBR
 *       "rot": [rxDeg, ryDeg, rzDeg], "pivot": [x,y,z],
 *       "wear": 0.15,                                 // 0..1 grime (drives ao slot)
 *       "emissive": true,                             // vEmis=1 -> 2.2x albedo glow
 *       "emissiveChannel": "voltage" }               // documentation; color = material tile
 *   ],
 *   "sockets": { "power_out": [0.5,0,0.5], "fluid_intake": [0.5,1,0.5] }
 * }
 *
 * Solid-face-culling rule (never an air gap or see-through seam):
 *  - cuboids with rot == 0 that tile against each other cull their shared
 *    internal faces (coplanar + overlapping projections), so a body made of
 *    several slabs reads as ONE sealed volume;
 *  - rotated cuboids never cull (safe overdraw instead of risk of holes);
 *  - the machine BLOCK itself is opaque+solid in blocks.json, so chunk-face
 *    culling against neighbors is exact by construction.
 */
public final class DesignBridge {

    public static final class Cuboid {
        public double[] from = {0, 0, 0}, to = {1, 1, 1};
        public double[] rot = null, pivot = null;
        public String material;
        public float wear;
        public boolean emissive;
        public int layerTop = -1, layerSide = -1, layerBottom = -1;
        public double[] rFrom, rTo;   // world-oriented AABB after rotation (for culling/telemetry)
    }

    public static final class Model {
        public String key;
        public final List<Cuboid> cuboids = new ArrayList<>();
        public final Map<String, double[]> sockets = new HashMap<>();
        public int faces;             // emitted face count (test gate: multiple of 4 verts)
    }

    private final Map<String, Model> models = new HashMap<>();

    /** Loads every boxmodels/*.json resource found on disk or the classpath. */
    public void loadAll() throws Exception {
        models.clear();
        Gson gson = new Gson();
        List<Path> files = new ArrayList<>();
        Path dir = Path.of("boxmodels");
        if (Files.isDirectory(dir)) {
            try (var s = Files.list(dir)) { s.filter(p -> p.toString().endsWith(".json")).forEach(files::add); }
        }
        for (String name : new String[]{"hydro_turbine", "relay_pylon", "ore_crusher", "thermal_smelter"}) {
            if (models.containsKey(name)) continue;
            String json = null;
            for (Path p : files) {
                if (p.getFileName().toString().startsWith(name)) { json = Files.readString(p); break; }
            }
            if (json == null) {
                try (InputStream in = DesignBridge.class.getResourceAsStream("/boxmodels/" + name + ".json")) {
                    if (in != null) json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            if (json == null) continue;
            Model m = parse(gson.fromJson(json, JsonObject.class));
            models.put(m.key, m);
        }
        resolveMaterials();
    }

    private Model parse(JsonObject root) {
        Model m = new Model();
        m.key = root.has("key") ? root.get("key").getAsString() : "model";
        if (root.has("cuboids")) {
            for (JsonElement e : root.getAsJsonArray("cuboids")) {
                JsonObject o = e.getAsJsonObject();
                Cuboid c = new Cuboid();
                c.from = vec(o, "from", new double[]{0, 0, 0});
                c.to = vec(o, "to", new double[]{1, 1, 1});
                c.rot = o.has("rot") ? vec(o, "rot", null) : null;
                c.pivot = o.has("pivot") ? vec(o, "pivot", null) : null;
                c.material = o.has("material") ? o.get("material").getAsString() : "smooth_stone";
                c.wear = o.has("wear") ? o.get("wear").getAsFloat() : 0f;
                c.emissive = o.has("emissive") && o.get("emissive").getAsBoolean();
                m.cuboids.add(c);
            }
        }
        if (root.has("sockets")) {
            JsonObject so = root.getAsJsonObject("sockets");
            for (Map.Entry<String, JsonElement> en : so.entrySet())
                m.sockets.put(en.getKey(), vecEl(en.getValue()));
        }
        return m;
    }

    private static double[] vec(JsonObject o, String k, double[] def) {
        if (!o.has(k)) return def;
        return vecEl(o.get(k));
    }

    /** Accepts either a JSON array [x,y,z] or an object {"x":..,"y":..,"z":..}. */
    private static double[] vecEl(JsonElement el) {
        if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
        }
        JsonObject o = el.getAsJsonObject();
        return new double[]{o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble()};
    }

    private void resolveMaterials() {
        BlockRegistry reg = BlockRegistry.get();
        for (Model m : models.values()) {
            for (Cuboid c : m.cuboids) {
                int id = reg.id(c.material);
                BlockRegistry.Def d = id > 0 ? reg.def(id) : null;
                if (d != null) {
                    c.layerTop = d.layerTop;
                    c.layerSide = d.layerSide;
                    c.layerBottom = d.layerBottom;
                } else {
                    BlockRegistry.Def fb = reg.def(bf.game.Blocks.STONE);
                    c.layerTop = fb.layerTop;
                    c.layerSide = fb.layerSide;
                    c.layerBottom = fb.layerBottom;
                }
                c.rFrom = c.from.clone();
                c.rTo = c.to.clone();
                if (c.rot != null) {
                    // rotated cuboid: grow a conservative AABB around the rotated corners
                    double[] mn = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
                    double[] mx = {Double.MIN_VALUE, Double.MIN_VALUE, Double.MIN_VALUE};
                    for (int i = 0; i < 8; i++) {
                        double px = (i & 1) == 0 ? c.from[0] : c.to[0];
                        double py = (i & 2) == 0 ? c.from[1] : c.to[1];
                        double pz = (i & 4) == 0 ? c.from[2] : c.to[2];
                        double[] p = rotate(px, py, pz, c);
                        for (int a = 0; a < 3; a++) {
                            mn[a] = Math.min(mn[a], p[a]);
                            mx[a] = Math.max(mx[a], p[a]);
                        }
                    }
                    c.rFrom = mn;
                    c.rTo = mx;
                }
            }
        }
    }

    private static double[] rotate(double x, double y, double z, Cuboid c) {
        double[] pivot = c.pivot != null ? c.pivot
                : new double[]{(c.from[0] + c.to[0]) / 2, (c.from[1] + c.to[1]) / 2, (c.from[2] + c.to[2]) / 2};
        double px = x - pivot[0], py = y - pivot[1], pz = z - pivot[2];
        double rad = Math.PI / 180.0;
        if (c.rot[0] != 0) {   // pitch around X
            double a = c.rot[0] * rad, s = Math.sin(a), co = Math.cos(a);
            double ny = py * co - pz * s, nz = py * s + pz * co;
            py = ny; pz = nz;
        }
        if (c.rot[1] != 0) {   // yaw around Y
            double a = c.rot[1] * rad, s = Math.sin(a), co = Math.cos(a);
            double nx = px * co + pz * s, nz = -px * s + pz * co;
            px = nx; pz = nz;
        }
        if (c.rot[2] != 0) {   // roll around Z
            double a = c.rot[2] * rad, s = Math.sin(a), co = Math.cos(a);
            double nx = px * co - py * s, ny = px * s + py * co;
            px = nx; py = ny;
        }
        return new double[]{px + pivot[0], py + pivot[1], pz + pivot[2]};
    }

    public Model model(String key) { return models.get(key); }
    public Map<String, Model> models() { return models; }

    // ------------------------------------------------------------------ mesh compile

    /** Appends the model's triangles (13-float terrain layout) into fb at world
     * cell (x,y,z). aoSlot carries the power band; returns appended vertex count. */
    public int appendModel(java.nio.FloatBuffer fb, String key, float x, float y, float z,
                           float aoSlot, float sky, float blk) {
        Model m = models.get(key);
        if (m == null) return 0;
        int verts = 0;
        for (int ci = 0; ci < m.cuboids.size(); ci++) {
            Cuboid c = m.cuboids.get(ci);
            ensureBounds(c);
            for (int f = 0; f < 6; f++) {
                if (faceCulled(m, ci, f)) continue;
                verts += appendFace(fb, c, f, x, y, z, aoSlot, sky, blk);
            }
        }
        return verts;
    }

    /** Interior face culling: two axis-aligned cuboids that tile against each
     *  other drop the shared internal face (a sealed volume, no z-fighting
     *  seams). Rotated cuboids never cull - correctness over micro-optimization. */
    private boolean faceCulled(Model m, int ci, int face) {
        Cuboid self = m.cuboids.get(ci);
        ensureBounds(self);
        if (self.rot != null) return false;
        // face axis: 0/1 = X, 2/3 = Y, 4/5 = Z (from FACE_N semantics)
        int axis = face / 2;
        boolean positive = (face % 2) == 0;
        double boundary = positive ? self.rTo[axis] : self.rFrom[axis];
        int a1 = (axis + 1) % 3, a2 = (axis + 2) % 3;
        for (int j = 0; j < m.cuboids.size(); j++) {
            if (j == ci) continue;
            Cuboid o = m.cuboids.get(j);
            ensureBounds(o);
            if (o.rot != null) continue;
            // neighbor on the far side of this face, flush with it
            boolean flush = positive
                    ? Math.abs(o.rFrom[axis] - boundary) < 1e-6
                    : Math.abs(o.rTo[axis] - boundary) < 1e-6;
            if (!flush) continue;
            // projections must overlap on BOTH tangent axes
            if (o.rTo[a1] > self.rFrom[a1] + 1e-6 && o.rFrom[a1] < self.rTo[a1] - 1e-6
                    && o.rTo[a2] > self.rFrom[a2] + 1e-6 && o.rFrom[a2] < self.rTo[a2] - 1e-6)
                return true;
        }
        return false;
    }

    /** Initializes the rotated/world-oriented AABB lazily (manual models skip
     *  resolveMaterials; production models get it from loadAll). */
    private static void ensureBounds(Cuboid c) {
        if (c.rFrom == null || c.rTo == null) {
            c.rFrom = c.from.clone();
            c.rTo = c.to.clone();
        }
    }

    /** FACE_N: {normal axis offsets} - indices 0..5 = +X,-X,+Y,-Y,+Z,-Z. */
    private static final int[][] FACE_N = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private int appendFace(java.nio.FloatBuffer fb, Cuboid c, int f,
                           float x, float y, float z, float aoSlot, float sky, float blk) {
        int[] n = FACE_N[f];
        int layer = (f == 2) ? c.layerTop : (f == 3) ? c.layerBottom : c.layerSide;
        if (layer < 0) layer = c.layerSide;
        // 4 corners of the face in cuboid-local space
        double[][] corners = faceCorners(c, f);
        // rotate + translate into world space; rotate the normal too
        double[] nv = c.rot != null ? rotateNormal(n, c) : new double[]{n[0], n[1], n[2]};
        float emis = c.emissive ? 1f : 0f;
        float ao = c.rot == null ? Math.max(0.25f, 1f - c.wear * 0.55f) : Math.max(0.30f, 1f - c.wear * 0.45f);
        float slot = aoSlot > 0 ? aoSlot : ao;
        double[][] w = new double[4][];
        for (int i = 0; i < 4; i++) {
            double[] p = corners[i];
            w[i] = c.rot != null ? rotate(p[0], p[1], p[2], c) : p;
        }
        float[] us = {0, 1, 1, 0}, vs = {0, 0, 1, 1};
        int[] order = {0, 1, 2, 0, 2, 3};
        for (int i : order) {
            fb.put((float) (x + w[i][0])).put((float) (y + w[i][1])).put((float) (z + w[i][2]));
            fb.put(us[i]).put(vs[i]).put(layer);
            fb.put((float) nv[0]).put((float) nv[1]).put((float) nv[2]);
            fb.put(sky).put(blk).put(slot).put(emis);
        }
        return 6;
    }

    private double[] rotateNormal(int[] n, Cuboid c) {
        double x = n[0], y = n[1], z = n[2];
        double rad = Math.PI / 180.0;
        if (c.rot[0] != 0) {
            double a = c.rot[0] * rad, s = Math.sin(a), co = Math.cos(a);
            double ny = y * co - z * s, nz = y * s + z * co; y = ny; z = nz;
        }
        if (c.rot[1] != 0) {
            double a = c.rot[1] * rad, s = Math.sin(a), co = Math.cos(a);
            double nx = x * co + z * s, nz = -x * s + z * co; x = nx; z = nz;
        }
        if (c.rot[2] != 0) {
            double a = c.rot[2] * rad, s = Math.sin(a), co = Math.cos(a);
            double nx = x * co - y * s, ny = x * s + y * co; x = nx; y = ny;
        }
        return new double[]{x, y, z};
    }

    /** CCW corners (viewed from outside) of face f in cuboid-local coords. */
    private double[][] faceCorners(Cuboid c, int f) {
        double x0 = c.from[0], x1 = c.to[0], y0 = c.from[1], y1 = c.to[1], z0 = c.from[2], z1 = c.to[2];
        return switch (f) {
            case 0 -> new double[][]{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};   // +X
            case 1 -> new double[][]{{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};   // -X
            case 2 -> new double[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}};   // +Y
            case 3 -> new double[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};   // -Y
            case 4 -> new double[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};   // +Z
            default -> new double[][]{{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};   // -Z
        };
    }
}
