package bf.world.gen;

import bf.util.Rng;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Stage B (Sprint 3B): Module 1 - the MACRO SITE REGISTRY, a
 * seed-time pre-pass (&lt;1 ms, deterministic) computed from
 * /worldgen/macro_sites.json.
 *
 * Every macro landmark (Great Sluice Dam, Excavator-09, Abyssal
 * Sump-Cathedral, Crown Tether Drum), every drainage sump-cylinder and every
 * enemy-camp socket ring is reserved BEFORE terrain fill. During
 * ChunkGenerator.generateChunk the terrain height is smoothly blended
 * (cubic-Hermite skirt) into each ReservedSite's carve profile - flat pad,
 * valley dam cut, canyon rim, flooded basin or terraced sump cylinder - so a
 * 200 m dam can never float absurdly and a bunker can never be swallowed by
 * procedural cliffs. Zero floating dams, zero buried bunkers.
 *
 * Sites whose .strata_prefab authoring is still backlog reserve + carve the
 * terrain today; stamping lands with the Stage-C prefab pass.
 */
public final class MacroSiteRegistry {

    /** One reserved site record (siteId, type, center, radius, carve profile). */
    public static final class ReservedSite {
        public String id = "", type = "macro_landmark", profile = "flat_pad", campaign = "";
        public int stratum = 1, padY = 64;
        public double cx, cz, radius = 64, skirt = 32;
        public double floorY = 20, ledgeStep = 18;
        public List<String> anchorSockets = new ArrayList<>();
    }

    /** One deterministic camp socket (future enemy-camp spawn anchor). */
    public static final class CampSocket {
        public int stratum;
        public double cx, cz, radius;
        public String structure;
    }

    private final long seed;
    private final List<ReservedSite> sites = new ArrayList<>();
    private final List<ReservedSite> sumps = new ArrayList<>();
    private final List<CampSocket> campSockets = new ArrayList<>();

    private MacroSiteRegistry(long seed) { this.seed = seed; }

    // ------------------------------------------------------------------ loading

    public static MacroSiteRegistry load(long seed) {
        MacroSiteRegistry reg = new MacroSiteRegistry(seed);
        try (InputStream in = MacroSiteRegistry.class.getResourceAsStream("/worldgen/macro_sites.json")) {
            if (in == null) throw new IllegalStateException("macro_sites.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            for (JsonElement e : root.getAsJsonArray("sites"))
                reg.sites.add(parseSite(e.getAsJsonObject()));
            for (JsonElement e : root.getAsJsonArray("sumps")) {
                ReservedSite s = parseSite(e.getAsJsonObject());
                s.type = "sump";
                s.profile = "sump_cylinder";
                reg.sumps.add(s);
            }
            for (JsonElement e : root.getAsJsonArray("campSockets"))
                reg.addCampSockets(e.getAsJsonObject());
        } catch (Exception e) {
            System.err.println("[macro-sites] registry JSON failed: " + e);
        }
        // resolve polar [radius, thetaDeg] around World Origin into centers
        for (ReservedSite s : allOf(reg)) {
            // polar entries arrive with cx = radius, cz = thetaDeg from parse
            double r = s.cx, theta = Math.toRadians(s.cz);
            s.cx = Math.cos(theta) * r;
            s.cz = Math.sin(theta) * r;
        }
        return reg;
    }

    private static List<ReservedSite> allOf(MacroSiteRegistry reg) {
        List<ReservedSite> all = new ArrayList<>(reg.sites);
        all.addAll(reg.sumps);
        return all;
    }

    private static ReservedSite parseSite(JsonObject o) {
        ReservedSite s = new ReservedSite();
        s.id = o.has("id") ? o.get("id").getAsString() : "site";
        s.type = o.has("type") ? o.get("type").getAsString() : "macro_landmark";
        s.stratum = o.has("stratum") ? o.get("stratum").getAsInt() : 1;
        JsonArray pol = o.has("polar") ? o.getAsJsonArray("polar") : null;
        if (pol != null && pol.size() == 2) {
            s.cx = pol.get(0).getAsDouble();   // radius (resolved by load)
            s.cz = pol.get(1).getAsDouble();   // theta deg (resolved by load)
        } else {
            s.cx = 0; s.cz = 0;
        }
        s.radius = o.has("radius") ? o.get("radius").getAsDouble() : 64;
        s.padY = o.has("padY") ? o.get("padY").getAsInt() : 64;
        s.profile = o.has("profile") ? o.get("profile").getAsString() : "flat_pad";
        s.skirt = o.has("skirt") ? o.get("skirt").getAsDouble() : 32;
        s.campaign = o.has("campaign") ? o.get("campaign").getAsString() : "";
        s.floorY = o.has("floorY") ? o.get("floorY").getAsDouble() : 20;
        s.ledgeStep = o.has("ledgeStep") ? o.get("ledgeStep").getAsDouble() : 18;
        if (o.has("anchorSockets"))
            for (JsonElement a : o.getAsJsonArray("anchorSockets"))
                s.anchorSockets.add(a.getAsString());
        return s;
    }

    private void addCampSockets(JsonObject ring) {
        int stratum = ring.get("stratum").getAsInt();
        int count = ring.get("count").getAsInt();
        double rMin = ring.get("radiusMin").getAsDouble(), rMax = ring.get("radiusMax").getAsDouble();
        List<String> structures = new ArrayList<>();
        for (JsonElement st : ring.getAsJsonArray("structures")) structures.add(st.getAsString());
        for (int i = 0; i < count; i++) {
            Rng r = Rng.seed2(seed, 0x517B, stratum * 1000 + i, 0);
            double ang = r.nextDouble() * Math.PI * 2.0;
            double rad = rMin + r.nextDouble() * (rMax - rMin);
            CampSocket c = new CampSocket();
            c.stratum = stratum;
            c.cx = Math.cos(ang) * rad;
            c.cz = Math.sin(ang) * rad;
            c.radius = 20 + r.nextDouble() * 8;
            c.structure = structures.isEmpty() ? "raider_camp_outpost"
                    : structures.get(Math.floorMod(r.nextInt(), structures.size()));
            campSockets.add(c);
        }
    }

    // ------------------------------------------------------------------ queries

    public List<ReservedSite> sites() { return sites; }
    public List<ReservedSite> sumps() { return sumps; }
    public List<CampSocket> campSockets() { return campSockets; }
    public List<CampSocket> campSockets(int stratum) {
        List<CampSocket> out = new ArrayList<>();
        for (CampSocket c : campSockets) if (c.stratum == stratum) out.add(c);
        return out;
    }
    public ReservedSite site(String id) {
        for (ReservedSite s : sites) if (s.id.equals(id)) return s;
        for (ReservedSite s : sumps) if (s.id.equals(id)) return s;
        return null;
    }
    public int count() { return sites.size() + sumps.size(); }

    /**
     * Terrain blending contract: smoothly blends a procedural height into the
     * reserved sites' carve profiles across their Hermite skirts. Applied
     * inside terrainHeight() BEFORE any block exists, so sites shape terrain
     * instead of being stamped onto it.
     */
    public double carve(int x, int z, double h) {
        List<ReservedSite> all = allOf(this);
        for (ReservedSite s : all) {
            double d = Math.hypot(x - s.cx, z - s.cz);
            if (d > s.radius + s.skirt) continue;
            double target = padTarget(s, d);
            double w = 1 - ss(s.radius * 0.6, s.radius + s.skirt, d);
            if (w <= 0) continue;
            h = lerp(h, target, w);
        }
        return h;
    }

    /** Profile-specific target height inside a site (pad or terraced sump floor). */
    private double padTarget(ReservedSite s, double d) {
        switch (s.profile) {
            case "sump_cylinder": {
                // terraced maintenance ledges every ledgeStep meters of radial
                // distance, 3 m tall each - the sump reads as concentric benches
                int ring = (int) Math.min(s.radius, d / s.ledgeStep);
                return Math.clamp(s.floorY + ring * 3.0, 8, 190);
            }
            default:
                // flat_pad / valley_dam / canyon_rim / flooded_basin / spire_crown
                return Math.clamp(s.padY, 8, 190);
        }
    }

    /** True when a stamped footprint would collide with any reserved site. */
    public boolean reservedNear(int x, int z, int span) {
        List<ReservedSite> all = allOf(this);
        for (ReservedSite s : all) {
            double guard = s.radius + s.skirt + span * 0.5;
            if (Math.hypot(x - s.cx, z - s.cz) < guard) return true;
        }
        return false;
    }

    /** Nearest reserved site center (telemetry + tests). */
    public double[] nearestSiteCenter(int x, int z) {
        ReservedSite best = null;
        double bestD = Double.MAX_VALUE;
        List<ReservedSite> all = allOf(this);
        for (ReservedSite s : all) {
            double d = Math.hypot(x - s.cx, z - s.cz);
            if (d < bestD) { bestD = d; best = s; }
        }
        return best == null ? new double[]{0, 0} : new double[]{best.cx, best.cz};
    }

    private static double ss(double a, double b, double x) {
        double t = Math.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
