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
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * STRATA Phase 6: DesignBridge boxmodel pipeline.
 *
 * Two formats live side by side (full backward compatibility):
 *
 *  [legacy] "strata_boxmodel_v2" (static cuboids) and "strata_boxmodel_v3"
 *  (v2 + named bones + runtime poses + dynamic emissive multiplier). The
 *  Phase 4/5 semantics are preserved EXACTLY - see the v3 block below.
 *
 *  [new]    "designbridge.boxmodel.v1" - the DesignBridge Studio export:
 *  {
 *    "format": "designbridge.boxmodel.v1",
 *    "name": "hydro_turbine",                  // telemetry only; registry key
 *                                               // is the FILE stem (valkor.json -> "valkor")
 *    "bones": [                                // ORDERED array
 *      { "name": "base_frame", "parent": null,
 *        "pivot": [0,0,0],                     // VOXEL units (16 = 1 block)
 *        "cubes": [ { "origin": [-16,0,-16],   // voxel units, model-local
 *                     "size": [32,6,32],
 *                     "color": "#8C8982" } ] } // hex -> PBR palette
 *    ],
 *    "animations": {                          // keyframe clips
 *      "spin_generate": { "loop": true,
 *        "keys": [ { "t": 0.0, "bone": "rotor_wheel",
 *                     "rot": [0,0,0], "pos": [0,0,0] } ] }   // deg / voxel units
 *    }
 *  }
 *
 *  v1 coordinate frame: 16 voxels = 1 block. CELL-anchored models (machines,
 *  ruin transition kit) get the +0.5 block-center alignment on X/Z with
 *  Y=0 at the placement cell floor, so 1x1 / 2x2 / 2x3 footprints sit flush.
 *  The Valkor boss model is ENTITY-anchored (local origin = his feet anchor,
 *  no centering shift) and yaws around local (0,0) instead of the cell center.
 *
 *  Bones with "cubes": [] are empty-bone SOCKETS (vfx_exhaust_L, vfx_slam_origin,
 *  power_in, ...): registered with parent + pivot and queryable in world space
 *  after the full bone-chain transform + entity/block yaw (socketWorld).
 *
 *  Hex -> PBR material atlas mapping (case-insensitive, nearest-RGB fallback
 *  so minor variations never render black/magenta):
 *    #8C8982 poured_concrete  #3A3F45 weathered_iron  #6B5436 cut_timber
 *    #4E7D70 oxidized_copper  #C79A4B brushed_brass    #22252A soot_basalt_steel
 *    #1A1A1C wet_soot         #E8A020 hazard_enamel    #EAE6DF spire_ceramic
 *    #FF6A1A thermal emissive (channel "thermal")     #FFB830 voltage emissive
 *    (channel "voltage") - both ride the dynamic vEmis multiplier, capped 6.0.
 *  Phase 7 adds #32E6FF optic_cyan emissive (channel "optic", block 130) -
 *  three distinct emissive channels now inject colored light into the dynamic
 *  light system (thermal orange / voltage amber / optic cyan).
 *
 *  Keyframe animator: keys grouped per bone, sorted by t, clip duration =
 *  max t; loop clips wrap t % duration, non-loop clips clamp to [0,duration]
 *  and hold the last key. rot interpolates in DEGREES around the bone pivot,
 *  pos in voxel units / 16. The evaluated pose carries float[6]
 *  {rx,ry,rz,tx,ty,tz} per bone (legacy float[3] {rx,ry,rz} stays accepted
 *  everywhere), applied hierarchically leaf -> root, then whole-model yaw.
 *
 * Solid-face-culling rule (never an air gap or see-through seam) - unchanged:
 *  - STATIC axis-aligned cuboids that tile against each other cull their
 *    shared internal faces (sealed volumes);
 *  - rotated OR boned-under-pose cuboids never cull (correctness over overdraw);
 *  - machine/kit BLOCK cells are opaque+solid in blocks.json but renderType 3,
 *    so Blocks.occluder() == false: neighbor terrain faces never cull.
 */
public final class DesignBridge {

    public static final class Cuboid {
        public double[] from = {0, 0, 0}, to = {1, 1, 1};
        public double[] rot = null, pivot = null;
        public String material;
        /** PART 1: the ORIGINAL authoring hex color (strata.materials.v1 binds
         *  textures by this color); null on legacy models. */
        public String hexColor;
        public String bone;                            // v3/v1: rides this named bone
        public float wear;
        public boolean emissive;
        public String emissiveChannel;                 // "thermal" | "voltage" (documentation)
        public int layerTop = -1, layerSide = -1, layerBottom = -1;
        public double[] rFrom, rTo;   // world-oriented AABB after rotation (for culling/telemetry)
    }

    /** v3/v1 named bone: pivot in block-local space + optional parent -> hierarchy. */
    public static final class Bone {
        public final String name;
        public double[] pivot = {0.5, 0.5, 0.5};
        public String parent;          // null = root
        Bone(String name) { this.name = name; }
    }

    /** v1 keyframe clip: per-bone sorted tracks + loop mode + duration (max t). */
    public static final class Clip {
        public final String name;
        public final boolean loop;
        public final float duration;
        public final Map<String, Track> tracks = new LinkedHashMap<>();
        Clip(String name, boolean loop, float duration) { this.name = name; this.loop = loop; this.duration = duration; }
        public int keyCount() {
            int n = 0;
            for (Track t : tracks.values()) n += t.ts.length;
            return n;
        }
    }

    /** One bone's sorted keyframe track inside a clip. */
    public static final class Track {
        public final String bone;
        public final float[] ts;        // ascending seconds
        public final float[][] rot;    // [n][3] degrees
        public final float[][] pos;    // [n][3] voxel units (may be all zeros)
        Track(String bone, float[] ts, float[][] rot, float[][] pos) {
            this.bone = bone; this.ts = ts; this.rot = rot; this.pos = pos;
        }
    }

    public static final class Model {
        public String key;
        public String name;                                   // v1 telemetry (JSON "name")
        public final List<Cuboid> cuboids = new ArrayList<>();
        public final Map<String, Bone> bones = new HashMap<>();      // v3/v1
        public final List<Bone> boneOrder = new ArrayList<>();       // v1: authoring order
        public final Map<String, double[]> sockets = new HashMap<>();
        public final Map<String, String> socketBones = new HashMap<>();  // socket -> riding bone (v1)
        public final Map<String, Clip> clips = new LinkedHashMap<>();   // v1 keyframe clips
        public boolean entityAnchored;                        // v1: feet-anchored (Valkor), yaw around local 0
        public int faces;             // emitted face count (test gate: multiple of 4 verts)
    }

    private final Map<String, Model> models = new HashMap<>();

    /** PART 1 (Design Bridge ingest): per-model color->texture bindings from
     *  boxmodels/materials/<stem>.json (strata.materials.v1) - every face of a
     *  color renders that texture's atlas layer instead of the palette
     *  nearest-neighbor material. */
    private final Map<String, Map<String, String>> materialManifests = new HashMap<>();

    /** PART 1: model KEY aliases (the Act II-IV boss registrations): resolves
     *  valkor_boss/valkor -> valkor_iron_colossus, ophir -> ophir_abyssal_leviathan,
     *  solis_zero -> solis_zero_broken_relay. A REAL key always wins first. */
    public static final Map<String, String> MODEL_ALIASES = Map.of(
            "valkor_boss", "valkor_iron_colossus",
            "valkor", "valkor_iron_colossus",
            "ophir", "ophir_abyssal_leviathan",
            "solis_zero", "solis_zero_broken_relay");

    /** PART 1: block key -> boxmodel stem where the block key differs from the
     *  exported model name (the dual-state mirror: block 190 'mirror_panel'
     *  renders the mirror_panel_floor export; block 199 renders the upright). */
    public static final Map<String, String> BLOCKMODEL_KEYS = Map.of(
            "mirror_panel", "mirror_panel_floor");

    // ------------------------------------------------------------------ v1 hex -> PBR material palette

    /** {hex, r, g, b, material, emissiveChannel(null = plain)} - the palette
     *  order doubles as the nearest-RGB fallback candidate list. */
    private static final Object[][] HEX_PALETTE = {
            {"8c8982", 0x8C, 0x89, 0x82, "poured_concrete", null},
            {"3a3f45", 0x3A, 0x3F, 0x45, "weathered_iron", null},
            {"6b5436", 0x6B, 0x54, 0x36, "cut_timber", null},
            {"4e7d70", 0x4E, 0x7D, 0x70, "oxidized_copper", null},
            {"c79a4b", 0xC7, 0x9A, 0x4B, "brushed_brass", null},
            {"22252a", 0x22, 0x25, 0x2A, "soot_basalt_steel", null},
            {"1a1a1c", 0x1A, 0x1A, 0x1C, "wet_soot", null},
            {"e8a020", 0xE8, 0xA0, 0x20, "hazard_enamel", null},
            {"eae6df", 0xEA, 0xE6, 0xDF, "spire_ceramic", null},
            {"ff6a1a", 0xFF, 0x6A, 0x1A, "thermal_smelter", "thermal"},
            {"ffb830", 0xFF, 0xB8, 0x30, "relay_pylon", "voltage"},
            {"32e6ff", 0x32, 0xE6, 0xFF, "optic_cyan", "optic"},
    };

    /** Case-insensitive hex -> {material, emissiveChannel|null}. Exact match
     *  first; otherwise the NEAREST palette RGB by squared distance, so minor
     *  hex variations never fail to load or render black/magenta. Returns
     *  {smooth_stone, null} for garbage input (never null). */
    public static String[] hexMaterial(String hex) {
        String h = hex == null ? "" : hex.trim().toLowerCase();
        if (h.startsWith("#")) h = h.substring(1);
        int r = -1, g = -1, b = -1;
        if (h.length() == 6) {
            try {
                r = Integer.parseInt(h.substring(0, 2), 16);
                g = Integer.parseInt(h.substring(2, 4), 16);
                b = Integer.parseInt(h.substring(4, 6), 16);
            } catch (NumberFormatException ignored) { }
        }
        if (r < 0) return new String[]{"smooth_stone", null};
        Object[] best = null;
        long bestD = Long.MAX_VALUE;
        for (Object[] e : HEX_PALETTE) {
            if (e[0].equals(h)) return new String[]{(String) e[4], (String) e[5]};
            long dr = r - (Integer) e[1], dg = g - (Integer) e[2], db = b - (Integer) e[3];
            long d = dr * dr + dg * dg + db * db;
            if (d < bestD) { bestD = d; best = e; }
        }
        return new String[]{(String) best[4], (String) best[5]};
    }

    // ------------------------------------------------------------------ loading

    /** Loads every boxmodels/*.json resource found on disk or the classpath.
     *  v1 registry key = FILE stem (valkor.json -> "valkor"); legacy v2/v3
     *  keep their inline "key" field when present. */
    public void loadAll() throws Exception {
        models.clear();
        Gson gson = new Gson();
        List<Path> files = new ArrayList<>();
        Path dir = Path.of("boxmodels");
        if (Files.isDirectory(dir)) {
            try (var s = Files.list(dir)) { s.filter(p -> p.toString().endsWith(".json")).forEach(files::add); }
        }
        // every model sitting next to the game (dev drops) loads first
        for (Path p : files) {
            try {
                String stem = p.getFileName().toString().replaceFirst("\\.json$", "");
                Model m = parse(gson.fromJson(Files.readString(p), JsonObject.class), stem);
                models.put(m.key, m);
            } catch (Exception bad) {
                System.err.println("[designbridge] skipping bad model " + p + ": " + bad);
            }
        }
        // then the packaged set: 4 machines + Valkor + the 4-piece ruin
        // transition kit (all designbridge.boxmodel.v1 in Phase 6) + the
        // Phase 7 wave (fixtures, machines, mobs and prop models)
        for (String name : new String[]{"hydro_turbine", "relay_pylon", "ore_crusher", "thermal_smelter",
                "valkor", "rubble_skirt", "sediment_fill", "broken_edge_block", "embedded_fragment",
                "floodlight_tower", "arc_brazier", "conveyor_belt", "capacitor_bank", "blast_furnace",
                "dynamo_core", "waterwheel_gen", "lantern", "gloom_stalker", "iron_colossus",
                "blade_foundry_cleaver", "guard_ribbed_collar", "handle_copper_capacitor",
                // Phase 8 Wave 3: the feral automaton mob (idle_twitch/walk_limp/arc_jab,
                // dual #FF6A1A/#FFB830 emissive cubes), the landmark waterwheel
                // generator (idle_dry/spin_generate) and the untitled_45a1 critter.
                "feral_automaton", "waterwheel_generator", "untitled_45a1",
                // Stage A (Sprint 2A): the v5 asset wave - 4 rigged mobs + 5 field
                // machines + the authored orbital loot pod (no export shipped).
                "moss_stalker", "gloom_lurker", "slag_hound", "kiln_warden",
                "camp_sentry_turret", "field_tether_stake", "catenary_power_pylon",
                "camp_transformer_box", "oscilloscope_field_console", "orbital_loot_pod",
                // PART 1 (Design Bridge batch 2026-11-29): the 15 approved
                // BlockTypes exports (canonical stems, version suffixes stripped).
                "coolant_pipe", "cooled_ingot", "sluice_gate_steel", "grid_lamp", "grid_lamp_off",
                "charter_lamp", "mirror_panel_floor", "mirror_panel_upright", "brass_gimbal_block",
                "mag_rail_plate", "buried_conduit", "cedar_canopy_plate", "bramble_vine",
                "abyssal_kelp", "cloud_moss",
                // PART 1: the Act II-IV boss exports.
                "valkor_iron_colossus", "ophir_abyssal_leviathan", "solis_zero_broken_relay"}) {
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
            Model m = parse(gson.fromJson(json, JsonObject.class), name);
            models.put(m.key, m);
        }
        loadMaterialManifests(gson);
        resolveMaterials();
    }

    /** PART 1: loads every boxmodels/materials/<stem>.json manifest (disk
     *  first, then the classpath) into {@link #materialManifests}. */
    private void loadMaterialManifests(Gson gson) {
        materialManifests.clear();
        List<String> stems = new ArrayList<>();
        Path dir = Path.of("boxmodels", "materials");
        if (Files.isDirectory(dir)) {
            try (var s = Files.list(dir)) { s.filter(p -> p.toString().endsWith(".json")).forEach(p -> stems.add(p.getFileName().toString().replaceFirst("\\.json$", ""))); }
            catch (Exception ignored) { }
        }
        if (stems.isEmpty()) {
            // classpath set (the packaged manifests)
            for (String stem : MANIFEST_STEMS) {
                try (InputStream in = DesignBridge.class.getResourceAsStream("/boxmodels/materials/" + stem + ".json")) {
                    if (in != null) stems.add(stem);
                } catch (Exception ignored) { }
            }
        }
        for (String stem : stems) {
            try {
                String json;
                Path p = Path.of("boxmodels", "materials", stem + ".json");
                if (Files.exists(p)) json = Files.readString(p);
                else {
                    try (InputStream in = DesignBridge.class.getResourceAsStream("/boxmodels/materials/" + stem + ".json")) {
                        if (in == null) continue;
                        json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
                JsonObject o = gson.fromJson(json, JsonObject.class);
                Map<String, String> colorToTexture = new HashMap<>();
                if (o.has("slots"))
                    for (var e : o.getAsJsonArray("slots")) {
                        JsonObject slot = e.getAsJsonObject();
                        if (slot.has("color") && slot.has("texture")) {
                            String c = slot.get("color").getAsString().replace("#", "").toLowerCase();
                            colorToTexture.put(c, slot.get("texture").getAsString());
                        }
                    }
                materialManifests.put(stem, colorToTexture);
            } catch (Exception bad) {
                System.err.println("[designbridge] bad materials manifest " + stem + ": " + bad);
            }
        }
        if (!materialManifests.isEmpty())
            System.out.println("[designbridge] " + materialManifests.size() + " strata.materials.v1 manifests loaded");
    }

    /** PART 1: the packaged per-asset manifest stems. */
    private static final String[] MANIFEST_STEMS = {
            "abyssal_kelp", "bramble_vine", "brass_gimbal_block", "buried_conduit",
            "cedar_canopy_plate", "charter_lamp", "cloud_moss", "coolant_pipe",
            "cooled_ingot", "grid_lamp", "grid_lamp_off", "mag_rail_plate",
            "mirror_panel_floor", "mirror_panel_upright", "sluice_gate_steel"
    };

    /** PART 1: the color->texture manifest for a model key (null = none). */
    public Map<String, String> materialManifest(String modelKey) {
        return materialManifests.get(modelKey);
    }

    /** PART 1: resolve by REAL key first, then the alias table. */
    public Model modelAny(String keyOrAlias) {
        Model m = models.get(keyOrAlias);
        if (m != null) return m;
        String alias = MODEL_ALIASES.get(keyOrAlias);
        return alias != null ? models.get(alias) : null;
    }

    /** Public test hook: parse a raw JSON document (v1 or legacy v2/v3). */
    public Model parseJson(String json, String keyHint) {
        return parse(new Gson().fromJson(json, JsonObject.class), keyHint);
    }

    private Model parse(JsonObject root, String keyHint) {
        if (root.has("format") && !root.get("format").isJsonNull()
                && root.get("format").isJsonPrimitive() && !root.get("format").getAsJsonPrimitive().isNumber()
                && "designbridge.boxmodel.v1".equals(root.get("format").getAsString()))
            return parseV1(root, keyHint);
        Model m = new Model();
        m.key = root.has("key") ? root.get("key").getAsString() : keyHint;
        if (root.has("cuboids")) {
            for (JsonElement e : root.getAsJsonArray("cuboids")) {
                JsonObject o = e.getAsJsonObject();
                Cuboid c = new Cuboid();
                c.from = vec(o, "from", new double[]{0, 0, 0});
                c.to = vec(o, "to", new double[]{1, 1, 1});
                c.rot = o.has("rot") ? vec(o, "rot", null) : null;
                c.pivot = o.has("pivot") ? vec(o, "pivot", null) : null;
                c.material = o.has("material") ? o.get("material").getAsString() : "smooth_stone";
                c.bone = o.has("bone") ? o.get("bone").getAsString() : null;
                c.wear = o.has("wear") ? o.get("wear").getAsFloat() : 0f;
                c.emissive = o.has("emissive") && o.get("emissive").getAsBoolean();
                if (o.has("emissiveChannel")) c.emissiveChannel = o.get("emissiveChannel").getAsString();
                m.cuboids.add(c);
            }
        }
        if (root.has("sockets")) {
            JsonObject so = root.getAsJsonObject("sockets");
            for (Map.Entry<String, JsonElement> en : so.entrySet())
                m.sockets.put(en.getKey(), vecEl(en.getValue()));
        }
        if (root.has("bones")) {                    // v3 articulation
            JsonObject bo = root.getAsJsonObject("bones");
            for (Map.Entry<String, JsonElement> en : bo.entrySet()) {
                Bone b = new Bone(en.getKey());
                JsonObject o = en.getValue().getAsJsonObject();
                if (o.has("pivot")) b.pivot = vecEl(o.get("pivot"));
                if (o.has("parent")) b.parent = o.get("parent").getAsString();
                m.bones.put(b.name, b);
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ designbridge.boxmodel.v1

    /** Voxel scale: 16 voxels = 1 block. */
    private static final double V1_S = 1.0 / 16.0;

    /** Entity-anchored v1 models (feet anchor + local-origin yaw). */
    private static final java.util.Set<String> ENTITY_ANCHORED =
            java.util.Set.of("valkor", "gloom_stalker", "iron_colossus",
                    // Stage A (Sprint 2A): the four v5 rigged mobs
                    "moss_stalker", "gloom_lurker", "slag_hound", "kiln_warden",
                    // PART 1: the Act II-IV boss exports (feet-anchored rigs)
                    "valkor_iron_colossus", "ophir_abyssal_leviathan", "solis_zero_broken_relay");

    private Model parseV1(JsonObject root, String fileKey) {
        Model m = new Model();
        m.key = fileKey;
        m.name = root.has("name") && root.get("name").isJsonPrimitive() ? root.get("name").getAsString() : fileKey;
        // Valkor (Phase 5) and the Phase 7 entity mobs (gloom_stalker,
        // iron_colossus) are entity-anchored: feet anchor at local 0,0,0,
        // yaw around local origin; machines + transition kit anchor to their
        // placement cell (block-center alignment + Y=0 at the cell floor).
        m.entityAnchored = ENTITY_ANCHORED.contains(fileKey);
        double shift = m.entityAnchored ? 0.0 : 0.5;
        JsonArray bones = root.has("bones") ? root.getAsJsonArray("bones") : new JsonArray();
        for (JsonElement be : bones) {
            JsonObject bo = be.getAsJsonObject();
            String name = bo.has("name") ? bo.get("name").getAsString() : "bone";
            Bone b = new Bone(name);
            if (bo.has("parent") && !bo.get("parent").isJsonNull())
                b.parent = bo.get("parent").getAsString();
            double[] pv = vec(bo, "pivot", new double[]{0, 0, 0});
            b.pivot = new double[]{pv[0] * V1_S + shift, pv[1] * V1_S, pv[2] * V1_S + shift};
            m.bones.put(name, b);
            m.boneOrder.add(b);
            JsonArray cubes = bo.has("cubes") ? bo.getAsJsonArray("cubes") : new JsonArray();
            for (JsonElement ce : cubes) {
                JsonObject co = ce.getAsJsonObject();
                Cuboid c = new Cuboid();
                double[] o = vec(co, "origin", new double[]{0, 0, 0});
                double[] s = vec(co, "size", new double[]{1, 1, 1});
                // origin/size (voxels) -> min/max bounds (blocks) with the
                // cell-center XZ alignment + Y=0 floor grounding
                c.from = new double[]{o[0] * V1_S + shift, o[1] * V1_S, o[2] * V1_S + shift};
                c.to = new double[]{(o[0] + s[0]) * V1_S + shift, (o[1] + s[1]) * V1_S, (o[2] + s[2]) * V1_S + shift};
                String color = co.has("color") ? co.get("color").getAsString() : null;
                String[] mat = hexMaterial(color);
                c.material = mat[0];
                c.emissiveChannel = mat[1];
                c.emissive = mat[1] != null;
                c.wear = c.emissive ? 0f : 0.15f;
                // PART 1: keep the AUTHORING color for the materials.json binding
                c.hexColor = color == null ? null : color.replace("#", "").toLowerCase();
                c.bone = name;
                m.cuboids.add(c);
            }
            if (cubes.isEmpty()) {
                // empty bone = SOCKET: registered with parent + pivot,
                // queryable live through socketWorld() after hierarchy + yaw
                m.sockets.put(name, b.pivot.clone());
                m.socketBones.put(name, name);
            }
        }
        if (root.has("animations")) {
            JsonObject an = root.getAsJsonObject("animations");
            for (Map.Entry<String, JsonElement> en : an.entrySet()) {
                String clipName = en.getKey();
                JsonObject co = en.getValue().getAsJsonObject();
                boolean loop = co.has("loop") && co.get("loop").getAsBoolean();
                JsonArray keys = co.has("keys") ? co.getAsJsonArray("keys") : new JsonArray();
                // group keys by bone, then sort each group by t
                Map<String, List<double[]>> byBone = new LinkedHashMap<>();
                float dur = 0f;
                for (JsonElement ke : keys) {
                    JsonObject k = ke.getAsJsonObject();
                    String bone = k.has("bone") ? k.get("bone").getAsString() : "bone";
                    double[] rot = vec(k, "rot", new double[]{0, 0, 0});
                    double[] pos = k.has("pos") ? vec(k, "pos", new double[]{0, 0, 0}) : new double[]{0, 0, 0};
                    double t = k.has("t") ? k.get("t").getAsDouble() : 0;
                    dur = Math.max(dur, (float) t);
                    byBone.computeIfAbsent(bone, bb -> new ArrayList<>()).add(new double[]{t, rot[0], rot[1], rot[2], pos[0], pos[1], pos[2]});
                }
                Clip clip = new Clip(clipName, loop, dur);
                for (Map.Entry<String, List<double[]>> te : byBone.entrySet()) {
                    List<double[]> k = te.getValue();
                    k.sort((a, b2) -> Double.compare(a[0], b2[0]));
                    int n = k.size();
                    float[] ts = new float[n];
                    float[][] rot = new float[n][3], pos = new float[n][3];
                    for (int i = 0; i < n; i++) {
                        double[] row = k.get(i);
                        ts[i] = (float) row[0];
                        rot[i][0] = (float) row[1]; rot[i][1] = (float) row[2]; rot[i][2] = (float) row[3];
                        pos[i][0] = (float) row[4]; pos[i][1] = (float) row[5]; pos[i][2] = (float) row[6];
                    }
                    clip.tracks.put(te.getKey(), new Track(te.getKey(), ts, rot, pos));
                }
                m.clips.put(clipName, clip);
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ keyframe animator

    /** Evaluates a clip at time t (seconds) into dest (reused map, minimal GC).
     *  Loop clips wrap t % duration; non-loop clips clamp and hold the last
     *  key. Each pose value is float[6] {rx,ry,rz,tx,ty,tz} - rot in DEGREES,
     *  translation in BLOCK units (voxels / 16). Returns dest, or null when
     *  the model/clip does not exist (caller falls back). */
    public Map<String, float[]> evaluatePose(String modelKey, String clipName, float t, Map<String, float[]> dest) {
        Model m = models.get(modelKey);
        if (m == null) return null;
        Clip c = m.clips.get(clipName);
        if (c == null) return null;
        return evalClip(c, t, dest);
    }

    /** Static core (Valkor binds the parsed clips without holding a
     *  DesignBridge instance): samples one clip into dest. */
    public static Map<String, float[]> evalClip(Clip c, float t, Map<String, float[]> dest) {
        float ct = c.duration > 1e-6f ? (c.loop ? positiveMod(t, c.duration) : Math.min(Math.max(t, 0f), c.duration)) : 0f;
        for (Track tr : c.tracks.values()) {
            float[] pose = dest.get(tr.bone);
            if (pose == null || pose.length < 6) { pose = new float[6]; dest.put(tr.bone, pose); }
            int n = tr.ts.length;
            if (n == 0) continue;
            // bracketing keys (ts sorted ascending; hold boundaries)
            int i = 0;
            while (i < n - 1 && tr.ts[i + 1] < ct) i++;
            if (i >= n - 1) {                       // at/after the last key: hold
                pose[0] = tr.rot[n - 1][0]; pose[1] = tr.rot[n - 1][1]; pose[2] = tr.rot[n - 1][2];
                pose[3] = (float) (tr.pos[n - 1][0] * V1_S); pose[4] = (float) (tr.pos[n - 1][1] * V1_S); pose[5] = (float) (tr.pos[n - 1][2] * V1_S);
                continue;
            }
            float t0 = tr.ts[i], t1 = tr.ts[i + 1];
            float f = t1 > t0 + 1e-6f ? (ct - t0) / (t1 - t0) : 0f;
            f = Math.max(0f, Math.min(1f, f));
            for (int a = 0; a < 3; a++) {
                pose[a] = tr.rot[i][a] + (tr.rot[i + 1][a] - tr.rot[i][a]) * f;
                pose[3 + a] = (float) ((tr.pos[i][a] + (tr.pos[i + 1][a] - tr.pos[i][a]) * f) * V1_S);
            }
        }
        return dest;
    }

    private static float positiveMod(float t, float dur) {
        float m = t % dur;
        return m < 0 ? m + dur : m;
    }

    // ------------------------------------------------------------------ sockets

    /** Live world-space position of a socket after the full bone-chain pose
     *  transform + whole-model yaw + world translation (+ optional uniform
     *  render scale around the anchor). Returns null for unknown sockets. */
    public double[] socketWorld(String modelKey, String socketName, double wx, double wy, double wz,
                                float yawDeg, Map<String, float[]> poses, float scale) {
        Model m = models.get(modelKey);
        if (m == null) return null;
        double[] p = m.sockets.get(socketName);
        String bone = m.socketBones.get(socketName);
        if (p == null) {
            // ---- Stage-C ingest: DETERMINISTIC SOCKET FALLBACK CHAIN ----
            // A raw Studio export without authored "sockets" metadata never
            // silently fails: the socket resolves to the model's OWN bone of
            // the same name (Stage A authored socket bones like weakpoint_drum
            // into the v5 exports), then to a named fallback bone, then null.
            String fb = null;
            if (m.bones.containsKey(socketName)) fb = socketName;
            else fb = SOCKET_BONE_FALLBACK.get(modelKey + ":" + socketName);
            if (fb != null) {
                Bone b = m.bones.get(fb);
                if (b != null) {
                    p = new double[]{b.pivot[0], b.pivot[1], b.pivot[2]};
                    bone = fb;
                }
            }
        }
        if (p == null) return null;
        if (bone != null && poses != null && !poses.isEmpty())
            p = boneTransformPoint(m, bone, p, poses);
        p = rotYAroundPivot(p[0], p[1], p[2], yawDeg,
                m.entityAnchored ? new double[]{0, 0} : new double[]{0.5, 0.5});
        return new double[]{wx + p[0] * scale, wy + p[1] * scale, wz + p[2] * scale};
    }

    /** Stage-C ingest: named socket -> fallback bone per model (the task's
     *  deterministic resolution table; e.g. the Kiln Warden's weakpoint_drum
     *  falls back to the radiator bone when socket metadata is absent). */
    private static final Map<String, String> SOCKET_BONE_FALLBACK = Map.of(
            "kiln_warden:weakpoint_drum", "radiator",
            "field_tether_stake:power_in", "capacitor",
            "field_tether_stake:light_origin", "lantern_crown",
            "catenary_power_pylon:cable_anchor_L", "insulator_left",
            "catenary_power_pylon:cable_anchor_R", "insulator_right",
            "oscilloscope_field_console:power_in", "rear_junction");

    /** Stage-C ingest: true when a socket resolves through authored metadata
     *  OR the deterministic fallback chain (boot-gate + tests). */
    public boolean socketResolves(String modelKey, String socketName) {
        Model m = models.get(modelKey);
        if (m == null) return false;
        if (m.sockets.containsKey(socketName)) return true;
        if (m.bones.containsKey(socketName)) return true;
        return SOCKET_BONE_FALLBACK.containsKey(modelKey + ":" + socketName);
    }

    // ------------------------------------------------------------------ accessors

    public Model model(String key) { return models.get(key); }
    public Map<String, Model> models() { return models; }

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
            // PART 1: the per-model color->texture manifest (strata.materials.v1)
            Map<String, String> manifest = materialManifests.get(m.key);
            for (Cuboid c : m.cuboids) {
                // manifest binding wins when the texture baked as a standalone
                // material layer - the authored color drives the texture
                int manifestLayer = -1;
                if (manifest != null && c.hexColor != null) {
                    String texture = manifest.get(c.hexColor);
                    if (texture != null) manifestLayer = Atlas.textureLayerAny(texture);
                }
                if (manifestLayer >= 0) {
                    c.layerTop = c.layerSide = c.layerBottom = manifestLayer;
                } else {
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

    // ------------------------------------------------------------------ mesh compile

    /** Legacy v2 entry point (static models). */
    public int appendModel(java.nio.FloatBuffer fb, String key, float x, float y, float z,
                           float aoSlot, float sky, float blk) {
        return appendModel(fb, key, x, y, z, aoSlot, sky, blk, 0f, null, 1f);
    }

    /** v3/v1: appends the model's triangles (13-float terrain layout) into fb at
     *  world cell (x,y,z) with a live pose:
     *   - yawDeg rotates the whole model around its yaw center (cell center
     *     0.5,0.5 for block-anchored models; local origin for entity-anchored),
     *   - bonePoses maps bone name -> {rx, ry, rz} DEGREES (+ optional tx,ty,tz
     *     translation in block units when length >= 6) applied around each
     *     bone pivot, LEAF first then up the parent chain (parents carry
     *     children), after the cuboid's static rot,
     *   - emisMult scales the vEmis glow (capped at 6, floor 0.15).
     *  aoSlot carries the power band. Returns the appended vertex count. */
    public int appendModel(java.nio.FloatBuffer fb, String key, float x, float y, float z,
                           float aoSlot, float sky, float blk,
                           float yawDeg, Map<String, float[]> bonePoses, float emisMult) {
        return appendModel(fb, key, x, y, z, aoSlot, sky, blk, yawDeg, bonePoses, emisMult, null);
    }

    /** Phase 7 overload: per-BONE emissive override (bone name -> multiplier).
     *  Bones absent from the map fall back to the global emisMult - this is how
     *  capacitor_bank lights its four charge bars individually against the live
     *  grid charge ratio while the cabinet stays steady. */
    public int appendModel(java.nio.FloatBuffer fb, String key, float x, float y, float z,
                           float aoSlot, float sky, float blk,
                           float yawDeg, Map<String, float[]> bonePoses, float emisMult,
                           Map<String, Float> boneEmis) {
        Model m = models.get(key);
        if (m == null) return 0;
        boolean posed = bonePoses != null && !bonePoses.isEmpty() && !m.bones.isEmpty();
        int verts = 0;
        for (int ci = 0; ci < m.cuboids.size(); ci++) {
            Cuboid c = m.cuboids.get(ci);
            ensureBounds(c);
            // sealed-volume interior culling only for STATIC axis-aligned cuboids:
            // rotated or boned parts move, so their shared faces may surface
            boolean movable = c.rot != null || (c.bone != null && posed);
            for (int f = 0; f < 6; f++) {
                if (!movable && faceCulled(m, ci, f)) continue;
                verts += appendFace(fb, m, c, f, x, y, z, aoSlot, sky, blk,
                        yawDeg, posed ? bonePoses : null, emisMult, boneEmis);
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

    private int appendFace(java.nio.FloatBuffer fb, Model m, Cuboid c, int f,
                           float x, float y, float z, float aoSlot, float sky, float blk,
                           float yawDeg, Map<String, float[]> bonePoses, float emisMult,
                           Map<String, Float> boneEmis) {
        int[] n = FACE_N[f];
        int layer = (f == 2) ? c.layerTop : (f == 3) ? c.layerBottom : c.layerSide;
        if (layer < 0) layer = c.layerSide;
        // 4 corners of the face in cuboid-local space
        double[][] corners = faceCorners(c, f);
        // normal: static rot, then bone chain, then model yaw (directions only)
        double[] nv = c.rot != null ? rotateNormal(n, c) : new double[]{n[0], n[1], n[2]};
        if (bonePoses != null && c.bone != null)
            nv = boneNormal(m, c, nv, bonePoses);
        if (yawDeg != 0f)
            nv = rotY(nv[0], nv[1], nv[2], yawDeg);
        // v3/v1 dynamic emissive: multiplier rides the free vEmis vertex float
        // (chunk.frag: diffuse * vEmis * 2.2) - no shader/UBO changes needed.
        // Phase 7: a per-bone override wins over the global multiplier.
        float emis = c.emissive ? Math.min(6f, Math.max(0.15f,
                boneEmis != null && c.bone != null && boneEmis.containsKey(c.bone) ? boneEmis.get(c.bone) : emisMult)) : 0f;
        float ao = c.rot == null && c.bone == null ? Math.max(0.25f, 1f - c.wear * 0.55f) : Math.max(0.30f, 1f - c.wear * 0.45f);
        float slot = aoSlot > 0 ? aoSlot : ao;
        double[] yawCtr = m.entityAnchored ? new double[]{0, 0} : new double[]{0.5, 0.5};
        double[][] w = new double[4][];
        for (int i = 0; i < 4; i++) {
            double[] p = corners[i];
            double[] pt = c.rot != null ? rotate(p[0], p[1], p[2], c) : p;
            if (bonePoses != null && c.bone != null)
                pt = boneTransform(m, c, pt, bonePoses);
            if (yawDeg != 0f)
                pt = rotYAroundPivot(pt[0], pt[1], pt[2], yawDeg, yawCtr);
            w[i] = pt;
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

    // ---- v3/v1 transform helpers (pipeline: static rot -> bone chain leaf->root -> model yaw) ----

    /** Rotates a block-local point around each bone pivot in the cuboid's chain,
     *  LEAF first then up the parent links (so parent rotations + translations
     *  carry children). Pose rows are {rx,ry,rz} or {rx,ry,rz,tx,ty,tz}. */
    private double[] boneTransform(Model m, Cuboid c, double[] pt, Map<String, float[]> poses) {
        return boneTransformPoint(m, c.bone, pt, poses);
    }

    /** Chain transform of an arbitrary point riding `boneName`. */
    private double[] boneTransformPoint(Model m, String boneName, double[] pt, Map<String, float[]> poses) {
        ArrayList<String> chain = new ArrayList<>();
        String bn = boneName;
        while (bn != null && m.bones.containsKey(bn)) {
            chain.add(bn);                       // leaf-first
            bn = m.bones.get(bn).parent;
            if (chain.size() > 8) break;        // cycle guard
        }
        for (String name : chain) {
            float[] a = poses.get(name);
            if (a == null) continue;
            double[] pivot = m.bones.get(name).pivot;
            pt = rotXyz(pt[0], pt[1], pt[2], pivot, a[0], a[1], a[2]);
            if (a.length >= 6)                  // v1 keyframe translation (block units)
                pt = new double[]{pt[0] + a[3], pt[1] + a[4], pt[2] + a[5]};
        }
        return pt;
    }

    /** Direction-only version for normals (translations do not bend normals). */
    private double[] boneNormal(Model m, Cuboid c, double[] n, Map<String, float[]> poses) {
        String bn = c.bone;
        ArrayList<String> chain = new ArrayList<>();
        while (bn != null && m.bones.containsKey(bn)) {
            chain.add(bn);
            bn = m.bones.get(bn).parent;
            if (chain.size() > 8) break;
        }
        for (String name : chain) {
            float[] a = poses.get(name);
            if (a == null) continue;
            n = rotXyz(n[0], n[1], n[2], new double[]{0, 0, 0}, a[0], a[1], a[2]);
        }
        return n;
    }

    /** Whole-model yaw around an explicit XZ center (cell 0.5/0.5, or local
     *  origin for entity-anchored bodies like Valkor). */
    private static double[] rotYAroundPivot(double x, double y, double z, double yawDeg, double[] ctr) {
        double cx = x - ctr[0], cz = z - ctr[1];
        double a = yawDeg * Math.PI / 180.0, s = Math.sin(a), co = Math.cos(a);
        return new double[]{ctr[0] + cx * co + cz * s, y, ctr[1] - cx * s + cz * co};
    }

    /** Yaw rotation for a direction vector. */
    private static double[] rotY(double x, double y, double z, double yawDeg) {
        double a = yawDeg * Math.PI / 180.0, s = Math.sin(a), co = Math.cos(a);
        return new double[]{x * co + z * s, y, -x * s + z * co};
    }

    /** Generic X/Y/Z Euler rotation of a point around an arbitrary pivot (degrees). */
    private static double[] rotXyz(double x, double y, double z, double[] pivot, double rx, double ry, double rz) {
        double px = x - pivot[0], py = y - pivot[1], pz = z - pivot[2];
        if (rx != 0) {
            double a = rx * Math.PI / 180.0, s = Math.sin(a), co = Math.cos(a);
            double ny = py * co - pz * s, nz = py * s + pz * co;
            py = ny; pz = nz;
        }
        if (ry != 0) {
            double a = ry * Math.PI / 180.0, s = Math.sin(a), co = Math.cos(a);
            double nx = px * co + pz * s, nz = -px * s + pz * co;
            px = nx; pz = nz;
        }
        if (rz != 0) {
            double a = rz * Math.PI / 180.0, s = Math.sin(a), co = Math.cos(a);
            double nx = px * co - py * s, ny = px * s + py * co;
            px = nx; py = ny;
        }
        return new double[]{px + pivot[0], py + pivot[1], pz + pivot[2]};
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
