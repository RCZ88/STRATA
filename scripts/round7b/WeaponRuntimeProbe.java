import com.google.gson.Gson;
import com.google.gson.JsonObject;
import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.WeaponMk;
import bf.entity.Player;
import bf.gfx.Atlas;
import bf.gfx.DesignBridge;
import bf.gfx.HandRenderer;
import bf.gfx.ItemIcons;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.TreeMap;

/**
 * ROUND 7B task 7B-b diagnostic probe (read-only on the game tree).
 * Captures for weapon item `cutter_blade` (family kinetic_rim_caster):
 *   1. runtime asset id resolution (ItemRegistry/WeaponMk/WeaponLoadout)
 *   2. the resolved held-rig model + per-cuboid texture-layer binding as it
 *      stands AFTER DesignBridge.resolveMaterials()
 *   3. runtime UV stream of the first-person weapon rig, read back from
 *      HandRenderer's private vertex FloatBuffer (renderer==null test mode:
 *      flush() only counts verts, the buffer retains the emitted vertices)
 *   4. layer -> stem/block reverse map (reflection on Atlas bake results)
 *   5. CWD-sidecar vs classpath layer precedence evidence
 * Writes JSON to an output dir given as argv[0]. Never modifies game files.
 */
public class WeaponRuntimeProbe {

    static final String WEAPON_ITEM = "cutter_blade";
    static final String CAPACITOR_ITEM = "strata_core"; // HeadlessTest p2 default loadout
    static final String RELIC_ITEM = "wardens_lamp";

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args.length > 0 ? args[0] : ".");
        Files.createDirectories(outDir);
        Map<String, Object> report = new LinkedHashMap<>();

        report.put("cwd", Path.of("").toAbsolutePath().toString());
        report.put("javaVersion", System.getProperty("java.version"));

        // ---------- 0. layer precedence evidence: does a CWD sidecar exist here? ----------
        Map<String, Object> cwd = new LinkedHashMap<>();
        for (String rel : new String[]{
                "boxmodels", "boxmodels/materials", "boxmodels/materials/grid_lamp.json",
                "textures", "textures/materials.txt", "items.json", "weapons.json"}) {
            cwd.put(rel, Files.exists(Path.of(rel)));
        }
        report.put("cwdSidecarProbe", cwd);

        // ---------- 1. registries ----------
        BlockRegistry.load();
        ItemRegistry items = ItemRegistry.get();
        WeaponMk.ensureLoaded();
        int itemId = items.resolve(WEAPON_ITEM);
        int capId = items.resolve(CAPACITOR_ITEM);
        int relicId = items.resolve(RELIC_ITEM);
        WeaponMk.Def fam = WeaponMk.forKey("kinetic_rim_caster");

        Map<String, Object> reg = new LinkedHashMap<>();
        reg.put("weaponItemId", itemId);
        reg.put("weaponItemKey", items.key(itemId));
        reg.put("weaponCategory", String.valueOf(items.category(itemId)));
        reg.put("weaponDefLayer_preBake", items.def(itemId) != null ? items.def(itemId).layer : -1);
        reg.put("capacitorItemId", capId);
        reg.put("relicItemId", relicId);
        reg.put("familyKey", fam != null ? fam.key : null);
        reg.put("familyItemId", fam != null ? fam.itemId : -1);
        reg.put("familyRelease", fam != null ? fam.release : null);
        reg.put("headFamily", bf.item.WeaponLoadout.headFamily(itemId));
        reg.put("mk1Model", bf.item.WeaponLoadout.headModelFor(itemId, 1));
        reg.put("mk2Model", bf.item.WeaponLoadout.headModelFor(itemId, 2));
        reg.put("mk3Model", bf.item.WeaponLoadout.headModelFor(itemId, 3));
        report.put("registry", reg);

        // ---------- 2. atlas bake + layer reverse map ----------
        Atlas atlas = new Atlas();
        atlas.bake(BlockRegistry.get());
        int layers = atlas.layers();
        report.put("atlasLayers", layers);

        Map<Integer, String> layerOwner = new HashMap<>();
        // material stems (materials.txt list) via reflection on private static maps
        layerOwner.putAll(reflectLayerMap(Atlas.class, "MATERIAL_LAYERS", "material:"));
        layerOwner.putAll(reflectLayerMap(Atlas.class, "BLOCK_TEXTURE_LAYERS", "blockpng:"));
        layerOwner.putAll(reflectLayerMap(Atlas.class, "SOLID_FLAT_LAYERS", "solidflat:"));
        // block-owned layers
        for (BlockRegistry.Def d : BlockRegistry.get().all()) {
            tagLayer(layerOwner, d.layerTop, "block:" + d.key + ":top");
            tagLayer(layerOwner, d.layerSide, "block:" + d.key + ":side");
            tagLayer(layerOwner, d.layerBottom, "block:" + d.key + ":bottom");
        }
        Map<String, Object> layerInfo = new LinkedHashMap<>();
        layerInfo.put("handLayerIdx", atlas.handLayer());
        // item icon layers are assigned by bake() AFTER registry load - re-read here
        layerInfo.put("weaponItemIconLayer", items.def(itemId) != null ? items.def(itemId).layer : -1);
        layerInfo.put("capacitorItemIconLayer", capId > 0 && items.def(capId) != null ? items.def(capId).layer : -1);
        layerInfo.put("relicItemIconLayer", relicId > 0 && items.def(relicId) != null ? items.def(relicId).layer : -1);
        layerInfo.put("familyItemIconLayer", fam != null && fam.itemId > 0 && items.def(fam.itemId) != null ? items.def(fam.itemId).layer : -1);
        layerInfo.put("explicitItemsBaked", items.explicitItems().size());
        report.put("atlas", layerInfo);

        // ---------- 3. design bridge: model + per-cuboid binding ----------
        DesignBridge db = new DesignBridge();
        db.loadAll();
        String modelKey = bf.item.WeaponLoadout.headModelFor(itemId, 1);
        DesignBridge.Model model = db.modelForRender(modelKey);
        report.put("modelResolved", model != null);
        report.put("modelCuboids", model != null ? model.cuboids.size() : -1);
        Map<String, String> manifestForThisModel = db.materialManifest(modelKey);
        report.put("manifestForThisModel", manifestForThisModel == null ? "null (no wpn_* materials manifest -> LUT block-anchor binding)" : manifestForThisModel);
        // sidecar-vs-classpath precedence witnesses:
        Map<String, String> gridLamp = db.materialManifest("grid_lamp");
        report.put("gridLampManifest_effective", gridLamp == null ? "null" : gridLamp);
        DesignBridge.Model rim = db.modelForRender("wpn_rim_caster_mk1");
        report.put("rimCasterModelName_effective", rim != null ? rim.name : "null");

        List<Map<String, Object>> cuboids = new ArrayList<>();
        if (model != null) {
            int i = 0;
            for (DesignBridge.Cuboid c : model.cuboids) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("index", i++);
                e.put("bone", c.bone);
                double[] f = c.from, t = c.to;
                double sx = t[0] - f[0], sy = t[1] - f[1], sz = t[2] - f[2];
                e.put("modelUnitsXYZ", new double[]{round(sx), round(sy), round(sz)});
                e.put("boxmodelPxXYZ", new double[]{round(sx / 0.0625), round(sy / 0.0625), round(sz / 0.0625)});
                e.put("handWorldXYZ_m_atScale0.028", new double[]{round(sx * 0.028), round(sy * 0.028), round(sz * 0.028)});
                e.put("hexColor", c.hexColor);
                e.put("material", c.material);
                e.put("emissiveChannel", c.emissiveChannel);
                e.put("emissive", c.emissive);
                e.put("layerTop", c.layerTop);
                e.put("layerSide", c.layerSide);
                e.put("layerBottom", c.layerBottom);
                e.put("ownerTop", layerOwner.get(c.layerTop));
                e.put("ownerSide", layerOwner.get(c.layerSide));
                e.put("ownerBottom", layerOwner.get(c.layerBottom));
                cuboids.add(e);
            }
        }
        report.put("cuboidBindings", cuboids);

        // ---------- 4. runtime UV capture through HandRenderer ----------
        Player player = new Player(null);
        player.swing = 0.0F;
        HandRenderer hr = new HandRenderer(null);
        hr.testBridge = db;
        hr.bobPhase = 1.0F;
        hr.setCamera(0.0, 70.0, 0.0,
                1.0, 0.0, 0.0,   // right
                0.0, 1.0, 0.0,   // up
                0.0, 0.0, -1.0,  // forward (stored negated; dbg forward = -Z)
                15, 0);
        hr.heldMk = 1;
        hr.renderHand(null, player, itemId, 0);
        long verts = hr.testVerts;

        Field fbField = HandRenderer.class.getDeclaredField("fb");
        fbField.setAccessible(true);
        FloatBuffer fb = (FloatBuffer) fbField.get(hr);
        fb = fb.duplicate();
        fb.position(0).limit(fb.capacity());

        int vertCount = (int) (verts);
        List<Map<String, Object>> faces = new ArrayList<>();
        Map<String, Integer> uvTriples = new TreeMap<>();
        Map<Integer, Integer> layerHist = new TreeMap<>();
        double minU = 2, maxU = -2, minV = 2, maxV = -2;
        int stride = 13;
        for (int v = 0; v < (int) verts; v++) {
            int b = v * stride;
            float u = fb.get(b + 3), w = fb.get(b + 4);
            int layer = (int) fb.get(b + 5);
            minU = Math.min(minU, u); maxU = Math.max(maxU, u);
            minV = Math.min(minV, w); maxV = Math.max(maxV, w);
            uvTriples.merge(u + "," + w, 1, Integer::sum);
            layerHist.merge(layer, 1, Integer::sum);
        }
        // group vertices into faces (6 verts each) for representative face records
        List<double[]> vertsFlat = new ArrayList<>(); // per vert: pos3, uv2, layer, normal3, light4 (13 floats)
        for (int f = 0; f + 5 < (int) verts; f += 6) {
            int b = f * stride;
            Map<String, Object> e = new LinkedHashMap<>();
            double[] pos = new double[3];
            for (int k = 0; k < 3; k++) {
                double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
                for (int q = 0; q < 6; q++) {
                    double val = fb.get(b + q * stride + k);
                    mn = Math.min(mn, val); mx = Math.max(mx, val);
                }
                pos[k] = round(mx - mn);
            }
            e.put("faceIndex", f / 6);
            e.put("worldSizeXYZ_m", pos);
            e.put("uv000", new double[]{fb.get(b + 3), fb.get(b + 4)});
            e.put("uv111", new double[]{fb.get(b + 1 * stride + 3), fb.get(b + 1 * stride + 4)});
            e.put("uv211", new double[]{fb.get(b + 2 * stride + 3), fb.get(b + 2 * stride + 4)});
            e.put("uv120", new double[]{fb.get(b + 5 * stride + 3), fb.get(b + 5 * stride + 4)});
            e.put("layer", (int) fb.get(b + 5));
            e.put("layerOwner", layerOwner.get((int) fb.get(b + 5)));
            faces.add(e);
        }

        Map<String, Object> uv = new LinkedHashMap<>();
        uv.put("emittedVerts", verts);
        uv.put("floatStride", stride);
        uv.put("uvMin", new double[]{minU, minV});
        uv.put("uvMax", new double[]{maxU, maxV});
        uv.put("uniqueUvTriples", uvTriples);
        uv.put("layerHistogram", layerHist);
        uv.put("debugMinFwd", hr.debugMinFwd);
        report.put("runtimeUv", uv);
        report.put("runtimeFaces", faces);

        // full vertex stream (for the software preview rasterizer) - world-space
        // positions from vertB's basis transform, uv2, layer, normal3, light4
        for (int v = 0; v < (int) verts; v++) {
            int b = v * stride;
            double[] row = new double[stride];
            for (int k = 0; k < stride; k++) row[k] = fb.get(b + k);
            vertsFlat.add(row);
        }
        Path vertsOut = outDir.resolve("runtime_verts.json");
        Files.writeString(vertsOut, new Gson().toJson(vertsFlat));
        System.out.println("[probe] wrote " + vertsOut.toAbsolutePath() + " (" + vertsFlat.size() + " verts x " + stride + " floats)");

        // mk2 variant capture (vertex counts differ per mk)
        hr.testVerts = 0;
        hr.heldMk = 2;
        hr.renderHand(null, player, itemId, 0);
        report.put("mk2Verts", hr.testVerts);
        hr.testVerts = 0;
        hr.heldMk = 3;
        hr.renderHand(null, player, itemId, 0);
        report.put("mk3Verts", hr.testVerts);

        // ---------- 5. icon path facts ----------
        ItemIcons.IconSpec spec = ItemIcons.specOf(itemId);
        Map<String, Object> icon = new LinkedHashMap<>();
        icon.put("kind", String.valueOf(spec.kind));
        icon.put("modelKey", spec.modelKey);
        icon.put("glyphKey", spec.glyphKey);
        icon.put("geometryQuads", spec.kind == ItemIcons.Kind.MODEL ? ItemIcons.modelGeometry(spec.modelKey).size() : ItemIcons.geometry(itemId).size());
        report.put("iconPath", icon);

        // ---------- 6. raw layer list for python post-processing ----------
        List<Integer> usedLayers = new ArrayList<>(layerHist.keySet());
        Map<String, Object> layersOut = new LinkedHashMap<>();
        layersOut.put("totalLayers", layers);
        layersOut.put("usedByWeaponRig", usedLayers);
        layersOut.put("ownerByLayer", layerOwner.entrySet().stream()
                .collect(TreeMap::new, (m, e) -> m.put(String.valueOf(e.getKey()), e.getValue()), TreeMap::putAll));
        report.put("layers", layersOut);

        Path out = outDir.resolve("runtime_capture.json");
        Files.writeString(out, new Gson().toJson(report));
        System.out.println("[probe] wrote " + out.toAbsolutePath());
        System.out.println("[probe] weaponItem=" + itemId + " model=" + modelKey
                + " cuboids=" + (model != null ? model.cuboids.size() : -1)
                + " rigVerts=" + verts + " atlasLayers=" + layers);
    }

    static double round(double v) {
        return Math.round(v * 100000.0) / 100000.0;
    }

    static void tagLayer(Map<Integer, String> map, int layer, String tag) {
        if (layer >= 0) map.putIfAbsent(layer, tag);
    }

    @SuppressWarnings("unchecked")
    static Map<Integer, String> reflectLayerMap(Class<?> cls, String field, String prefix) throws Exception {
        Map<Integer, String> out = new HashMap<>();
        try {
            Field f = cls.getDeclaredField(field);
            f.setAccessible(true);
            Map<Object, Object> m = (Map<Object, Object>) f.get(null);
            for (Map.Entry<Object, Object> e : m.entrySet()) {
                int layer = ((Number) e.getValue()).intValue();
                out.putIfAbsent(layer, prefix + e.getKey());
            }
        } catch (NoSuchFieldException ignored) {
        }
        return out;
    }
}
