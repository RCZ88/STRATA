package bf.world.gen;

import bf.util.Noise;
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
 * STRATA Stage B (Sprint 3B): the concentric-strata WORLD TOPOLOGY + alien
 * landform math, loaded from src/main/resources/worldgen/strata_layout.json.
 *
 * Aurelia-IX is a shelved planetary megastructure, NOT a Minecraft biome
 * patchwork: the campaign flows outward through polar stratum rings around
 * World Origin (0,0) -
 *   Stratum 1  Overgrown Shelf      r in [0, 900)      tilted tectonic slabs + flooded spillways
 *   Stratum 2  Ashen Foundry Basin  r in [900, 2100)   quantized hexagonal quarry benches (step 6)
 *   Stratum 3  Abyssal Trench       2 angular sectors  deep below the water plane
 *   Stratum 4  Fractured Spire      r in [2100, 3200)  Voronoi-lifted stepped monoliths
 *   Stratum 5  Rift Strata          r >= 3200          dimensional shear faults
 *
 * Ring geometry is SEED-INDEPENDENT (the campaign pacing contract: minute-1
 * spawn is always Stratum 1, the Dam is always in spawn's sightline, the
 * S4 spire silhouettes are always on the horizon); only the intra-strata
 * noise fields are seeded. Two adjacent strata blend across a 2 * ringBlend
 * Hermite skirt so the height function stays continuous everywhere, and the
 * class enforces the max-1-block height delta budget (&lt;= 8 per block) the
 * mesher/decorator rely on: quantization steps are 6 (S2) and 7 (S4), fault
 * transitions are smoothed, and every field is smooth by construction.
 *
 * Trench sectors OVERRIDE the ring classification inside their angular wedges
 * (the S3 trench cuts through the S2/S4 rings - the sunken reservoir canyons).
 */
public final class StrataLayout {

    /** One stratum ring config (parsed from JSON). */
    public static final class Stratum {
        public int id;
        public String name = "";
        public int rInner, rOuter;
        public int yMin, yMax;
        public String campaign = "";
        /** Trench-only strata (S3) classify positions ONLY inside their angular
         *  wedges - they never participate in the ring sequence (the S4 spire
         *  ring owns r [2100,3200) and the trench cuts through it). */
        public boolean trenchOnly;
        // landform params
        public double slabWavelength = 190, slabAmplitude = 14, poolThreshold = -6, poolTarget = 61;
        public int slabOctaves = 2;
        public double benchStep = 6, windX = 0.83, windZ = 0.55, stretch = 6.0, warpAmplitude = 5;
        public int trenchFloorMin = 8, trenchFloorMax = 38, trenchFloorWavelength = 260, sectorBlendDeg = 8;
        public double[][] trenchSectorsDeg = new double[0][];
        public double spireCell = 220, spireLiftMax = 140, spireQuantStep = 7;
        public double faultOffset = 30, faultWavelength = 220, faultSharpness = 30;
        // Stage C4: mega rib-arch landform params (S2 + S4 rings) - giant broken
        // arch ribs standing over the benches, visible from any horizon
        public double ribCell = 0, ribTube = 13, ribApex = 0, ribDensity = 0;
    }

    private final List<Stratum> strata = new ArrayList<>();
    private final long seed;
    private final double ringBlend;

    // seeded intra-strata noise fields (fixed salts - part of the layout contract)
    private final Noise nSlab, nPool, nWarp, nTrenchFloor, nFault;
    private final long cellHashSeed;

    private StrataLayout(long seed, double ringBlend) {
        this.seed = seed;
        this.ringBlend = ringBlend;
        this.nSlab = new Noise(seed ^ 0x5171A7B1L);
        this.nPool = new Noise(seed ^ 0x5171A7B2L);
        this.nWarp = new Noise(seed ^ 0x5171A7B3L);
        this.nTrenchFloor = new Noise(seed ^ 0x5171A7B4L);
        this.nFault = new Noise(seed ^ 0x5171A7B5L);
        this.cellHashSeed = seed ^ 0x5171A7B6L;
    }

    // ------------------------------------------------------------------ loading

    /** Parses /worldgen/strata_layout.json; falls back to the built-in ring set on any error. */
    public static StrataLayout load(long seed) {
        double ringBlend = 60;
        List<Stratum> parsed = new ArrayList<>();
        try (InputStream in = StrataLayout.class.getResourceAsStream("/worldgen/strata_layout.json")) {
            if (in == null) throw new IllegalStateException("strata_layout.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            if (root.has("ringBlend")) ringBlend = root.get("ringBlend").getAsDouble();
            for (JsonElement e : root.getAsJsonArray("strata")) {
                JsonObject o = e.getAsJsonObject();
                Stratum s = new Stratum();
                s.id = o.get("id").getAsInt();
                s.name = o.has("name") ? o.get("name").getAsString() : "";
                s.rInner = o.get("rInner").getAsInt();
                s.rOuter = o.get("rOuter").getAsInt();
                s.yMin = o.get("yMin").getAsInt();
                s.yMax = o.get("yMax").getAsInt();
                s.campaign = o.has("campaign") ? o.get("campaign").getAsString() : "";
                JsonObject lf = o.has("landforms") ? o.getAsJsonObject("landforms") : null;
                if (lf != null) {
                    if (lf.has("tiltedSlabs")) {
                        JsonObject p = lf.getAsJsonObject("tiltedSlabs");
                        s.slabWavelength = p.has("wavelength") ? p.get("wavelength").getAsDouble() : s.slabWavelength;
                        s.slabAmplitude = p.has("amplitude") ? p.get("amplitude").getAsDouble() : s.slabAmplitude;
                        s.slabOctaves = p.has("octaves") ? p.get("octaves").getAsInt() : s.slabOctaves;
                        s.poolThreshold = p.has("poolThreshold") ? p.get("poolThreshold").getAsDouble() : s.poolThreshold;
                        s.poolTarget = p.has("poolTarget") ? p.get("poolTarget").getAsDouble() : s.poolTarget;
                    }
                    if (lf.has("hexBenches")) {
                        JsonObject p = lf.getAsJsonObject("hexBenches");
                        s.benchStep = p.has("step") ? p.get("step").getAsDouble() : s.benchStep;
                        JsonArray w = p.has("windDir") ? p.getAsJsonArray("windDir") : null;
                        if (w != null && w.size() == 2) {
                            double wx = w.get(0).getAsDouble(), wz = w.get(1).getAsDouble();
                            double len = Math.hypot(wx, wz);
                            if (len > 1e-6) { s.windX = wx / len; s.windZ = wz / len; }
                        }
                        s.stretch = p.has("stretch") ? p.get("stretch").getAsDouble() : s.stretch;
                        s.warpAmplitude = p.has("warpAmplitude") ? p.get("warpAmplitude").getAsDouble() : s.warpAmplitude;
                    }
                    if (lf.has("trench")) {
                        JsonObject p = lf.getAsJsonObject("trench");
                        s.trenchFloorMin = p.has("floorMin") ? p.get("floorMin").getAsInt() : s.trenchFloorMin;
                        s.trenchFloorMax = p.has("floorMax") ? p.get("floorMax").getAsInt() : s.trenchFloorMax;
                        s.trenchFloorWavelength = p.has("floorWavelength") ? p.get("floorWavelength").getAsInt() : s.trenchFloorWavelength;
                        s.sectorBlendDeg = p.has("sectorBlendDeg") ? p.get("sectorBlendDeg").getAsInt() : s.sectorBlendDeg;
                        if (p.has("sectorsDeg")) {
                            JsonArray a = p.getAsJsonArray("sectorsDeg");
                            s.trenchSectorsDeg = new double[a.size()][];
                            s.trenchOnly = a.size() > 0;
                            for (int i = 0; i < a.size(); i++) {
                                JsonArray sec = a.get(i).getAsJsonArray();
                                s.trenchSectorsDeg[i] = new double[]{sec.get(0).getAsDouble(), sec.get(1).getAsDouble()};
                            }
                        }
                    }
                    if (lf.has("spires")) {
                        JsonObject p = lf.getAsJsonObject("spires");
                        s.spireCell = p.has("cell") ? p.get("cell").getAsDouble() : s.spireCell;
                        s.spireLiftMax = p.has("liftMax") ? p.get("liftMax").getAsDouble() : s.spireLiftMax;
                        s.spireQuantStep = p.has("quantStep") ? p.get("quantStep").getAsDouble() : s.spireQuantStep;
                    }
                    if (lf.has("rift")) {
                        JsonObject p = lf.getAsJsonObject("rift");
                        s.faultOffset = p.has("faultOffset") ? p.get("faultOffset").getAsDouble() : s.faultOffset;
                        s.faultWavelength = p.has("faultFieldWavelength") ? p.get("faultFieldWavelength").getAsDouble() : s.faultWavelength;
                        s.faultSharpness = p.has("faultSharpness") ? p.get("faultSharpness").getAsDouble() : s.faultSharpness;
                    }
                    if (lf.has("ribArches")) {
                        JsonObject p = lf.getAsJsonObject("ribArches");
                        s.ribCell = p.has("cell") ? p.get("cell").getAsDouble() : 0;
                        s.ribTube = p.has("tube") ? p.get("tube").getAsDouble() : 13;
                        s.ribApex = p.has("apex") ? p.get("apex").getAsDouble() : 40;
                        s.ribDensity = p.has("density") ? p.get("density").getAsDouble() : 0;
                    }
                }
                parsed.add(s);
            }
        } catch (Exception e) {
            System.err.println("[strata] layout JSON failed, using built-in rings: " + e);
        }
        if (parsed.isEmpty()) { parsed = defaultStrata(); }
        parsed.sort((a, b) -> Integer.compare(a.rInner, b.rInner));
        StrataLayout lay = new StrataLayout(seed, ringBlend);
        lay.strata.addAll(parsed);
        return lay;
    }

    private static List<Stratum> defaultStrata() {
        List<Stratum> l = new ArrayList<>();
        double[][] rings = {{1, 0, 900}, {2, 900, 2100}, {3, 1200, 2600}, {4, 2100, 3200}, {5, 3200, 100000}};
        String[] names = {"Overgrown Shelf", "Ashen Foundry Basin", "Abyssal Trench", "Fractured Spire", "Rift Strata"};
        for (double[] r : rings) {
            Stratum s = new Stratum();
            s.id = (int) r[0];
            s.name = names[s.id - 1];
            s.rInner = (int) r[1];
            s.rOuter = (int) r[2];
            if (s.id == 3) s.trenchSectorsDeg = new double[][]{{30, 90}, {210, 270}};
            l.add(s);
        }
        return l;
    }

    // ------------------------------------------------------------------ queries

    public int size() { return strata.size(); }
    public Stratum stratum(int idx) { return strata.get(Math.clamp(idx, 0, strata.size() - 1)); }
    public List<Stratum> all() { return strata; }

    /** Ring classification by polar radius only (trench-only strata skipped). */
    public int ringStratum(double r) {
        for (Stratum s : strata) {
            if (s.trenchOnly) continue;
            if (r >= s.rInner && r < s.rOuter) return s.id;
        }
        for (int i = strata.size() - 1; i >= 0; i--) {
            Stratum s = strata.get(i);
            if (!s.trenchOnly) return s.id;
        }
        return strata.isEmpty() ? 1 : strata.get(strata.size() - 1).id;
    }

    /** Index into the NON-TRENCH ring sequence for radius r. */
    private int ringIndex(double r) {
        int idx = 0;
        for (Stratum s : strata) {
            if (s.trenchOnly) continue;
            if (r >= s.rInner && r < s.rOuter) return idx;
            idx++;
        }
        return Math.max(0, idx - (idx > 0 ? 1 : 0));
    }

    private Stratum ringRecord(int idx) {
        int i = 0;
        for (Stratum s : strata) {
            if (s.trenchOnly) continue;
            if (i == idx) return s;
            i++;
        }
        return null;
    }

    private Stratum stratumById(int id) {
        for (Stratum s : strata) if (s.id == id) return s;
        return null;
    }

    /** Full classification: trench sectors override the ring inside their wedges. */
    public int stratumAt(int x, int z) {
        double r = Math.hypot(x, z);
        int ring = ringStratum(r);
        return trenchMask(x, z, r) > 0.5 ? 3 : ring;
    }

    /** True inside an S3 trench wedge (the sunken reservoir canyons). */
    public boolean trenchAt(int x, int z) {
        double r = Math.hypot(x, z);
        return trenchMask(x, z, r) > 0.5;
    }

    public double ringBlend() { return ringBlend; }
    public long seed() { return seed; }

    // ------------------------------------------------------------------ shaping

    /**
     * The full landform pipeline over a legacy base height: per-stratum
     * shaping + ring-boundary Hermite blends (both sides of every boundary)
     * + trench carve. Pure, continuous, deterministic per seed.
     */
    public double shape(int x, int z, double hBase) {
        double r = Math.hypot(x, z);
        int idx = ringIndex(r);
        Stratum cur = ringRecord(idx);
        if (cur == null) return hBase;
        double h = shapeFor(cur, x, z, hBase);

        // blend toward the PREVIOUS ring just past its boundary
        if (idx > 0) {
            Stratum prev = ringRecord(idx - 1);
            double b = prev.rOuter;
            if (r < b + ringBlend) {
                double t = ss(b - ringBlend, b + ringBlend, r);
                h = lerp(shapeFor(prev, x, z, hBase), h, t);
            }
        }
        // blend toward the NEXT ring just before the current boundary
        if (r > cur.rOuter - ringBlend) {
            Stratum next = ringRecord(idx + 1);
            if (next != null) {
                double t = ss(cur.rOuter - ringBlend, cur.rOuter + ringBlend, r);
                h = lerp(h, shapeFor(next, x, z, hBase), t);
            }
        }

        // trench override cuts through whatever ring it crosses
        double m = trenchMask(x, z, r);
        if (m > 0) {
            double floor = trenchFloor(x, z);
            h = lerp(h, floor, m);
        }
        return h;
    }

    /** Per-stratum landform recipes (the anti-Minecraft look). */
    private double shapeFor(Stratum s, int x, int z, double hBase) {
        if (s == null) return hBase;
        switch (s.id) {
            case 1: {
                // Tilted tectonic megastructure slabs: a smooth gradient field at
                // ~190 m wavelength reads as flat tilted concrete slabs with organic
                // fracture seams; deep dips flood into spillway pools.
                double slab = nSlab.fbm2(x / s.slabWavelength, z / s.slabWavelength, 41, s.slabOctaves) * s.slabAmplitude;
                double h = hBase + slab;
                double pool = ss(s.poolThreshold, s.poolThreshold * 2, slab);
                if (pool > 0) {
                    double target = s.poolTarget + nPool.fbm2(x / 40.0, z / 40.0, 42, 2) * 1.5;
                    h = lerp(h, target, pool * 0.95);
                }
                return h;
            }
            case 2: {
                // Quantized hexagonal quarry benches: vertical staircase quantization
                // (step 6 m, strip-mining cuts) over a 6:1 wind-stretched anisotropic
                // warp - zero organic hills, every cliff is an abandoned strip-mine.
                // Stage C4: mega rib-arch ridges rise over the benches (the
                // excavator ribs the horizon like a frozen mining country).
                double wx = x * s.windX + z * s.windZ;
                double wy = -x * s.windZ + z * s.windX;
                double warp = nWarp.fbm2(wx / 38.0, wy / (38.0 * s.stretch), 43, 3) * s.warpAmplitude;
                double q = (hBase + warp + ribLift(s, x, z)) / s.benchStep;
                return s.benchStep * Math.floor(q + 0.5);
            }
            case 4: {
                // Fractured Spire monoliths: per-cell Voronoi lift (bilerped across
                // cell corners - continuous by construction) + 7 m step quantization.
                // Stage C4: rib-arch ridges share the ring (the crown strata's
                // skyline: spires AND broken tether ribs).
                double lift = spireLift(s, x, z) + ribLift(s, x, z);
                double h = hBase + lift;
                return s.spireQuantStep * Math.floor(h / s.spireQuantStep + 0.5);
            }
            case 5: {
                // Rift shear faults: razor-thin vertical offsets (+/-30 m) driven by a
                // low-frequency field squeezed through tanh - sheared terraces.
                double f = nFault.value2(x / s.faultWavelength, z / s.faultWavelength, 44);
                return hBase + s.faultOffset * Math.tanh(f * s.faultSharpness);
            }
            default:
                // S3 outside the trench wedges keeps the base ring height; the
                // trench override handles the abyssal carving.
                return hBase;
        }
    }

    /** Voronoi cell lift with bilinear corner blending (continuous spire field). */
    private double spireLift(Stratum s, int x, int z) {
        double inv = 1.0 / s.spireCell;
        double fx = x * inv, fz = z * inv;
        int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
        double tx = fx - x0, tz = fz - z0;
        double v00 = cellLift(s, x0, z0), v10 = cellLift(s, x0 + 1, z0);
        double v01 = cellLift(s, x0, z0 + 1), v11 = cellLift(s, x0 + 1, z0 + 1);
        return lerp(lerp(v00, v10, tx), lerp(v01, v11, tx), tz);
    }

    private double cellLift(Stratum s, int cx, int cz) {
        Rng r = Rng.seed2(cellHashSeed, 0x5171, cx, cz);
        return r.nextDouble() * s.spireLiftMax;
    }

    // ------------------------------------------------------------------ rib arches (Stage C4)

    /**
     * MEGA RIB-ARCH LIFT: an arch-ring SDF evaluated against the hosted arch
     * of every cell in the 3x3 neighborhood - continuous by construction (a
     * max of continuous functions), deterministic per seed. Each hosted cell
     * places one broken arch (center jittered inside the cell, radius up to
     * 0.55 * cell); points within {@code tube} meters of the ring get up to
     * {@code apex} meters of lift, falloff (1-d/tube)^1.5, so the rib reads
     * as a torus cross-section standing over the benches. The downstream
     * quantization (6 m S2 / 7 m S4) steps the arch into a megastructure.
     */
    private double ribLift(Stratum s, int x, int z) {
        if (s.ribCell <= 0 || s.ribDensity <= 0) return 0;
        int gx = (int) Math.floor(x / s.ribCell), gz = (int) Math.floor(z / s.ribCell);
        double best = 0;
        for (int cxx = gx - 1; cxx <= gx + 1; cxx++)
            for (int czz = gz - 1; czz <= gz + 1; czz++) {
                Rng r = Rng.seed2(cellHashSeed, 0x51BA, cxx, czz);
                if (!r.chance(s.ribDensity)) continue;               // cell hosts no arch
                double jx = (r.nextDouble() - 0.5) * 0.30 * s.ribCell;
                double jz = (r.nextDouble() - 0.5) * 0.30 * s.ribCell;
                double R = s.ribCell * (0.40 + r.nextDouble() * 0.15);
                double px = cxx * s.ribCell + s.ribCell * 0.5 + jx;
                double pz = czz * s.ribCell + s.ribCell * 0.5 + jz;
                double dr = Math.abs(Math.hypot(x - px, z - pz) - R);
                if (dr < s.ribTube) {
                    double f = 1.0 - dr / s.ribTube;
                    best = Math.max(best, s.ribApex * f * Math.sqrt(f));   // ^1.5 falloff
                }
            }
        return best;
    }

    /** Stage-C test hook: the rib-arch lift at a position under its ring's
     *  stratum parameters (0 outside S2/S4 or when no arch is near). */
    public double ribLiftAt(int x, int z) {
        Stratum s = stratumById(stratumAt(x, z));
        return s == null ? 0 : ribLift(s, x, z);
    }

    // ------------------------------------------------------------------ trench

    /** 0..1 angular wedge mask (1 deep inside a trench sector, Hermite to 0 at
     *  the sector edges; positions outside every wedge read 0). */
    public double trenchMask(int x, int z, double r) {
        Stratum s3 = stratumById(3);
        if (s3 == null || s3.trenchSectorsDeg.length == 0) return 0;
        if (r < s3.rInner - 40 || r > s3.rOuter + 40) return 0;
        // radial profile: full inside the band, 40 m Hermite skirts at both edges
        double mR = ss(s3.rInner - 40, s3.rInner + 40, r) * (1 - ss(s3.rOuter - 40, s3.rOuter + 40, r));
        if (mR <= 0) return 0;
        double theta = Math.toDegrees(Math.atan2(z, x));
        double t = ((theta % 360.0) + 360.0) % 360.0;
        double best = 0;
        for (double[] sec : s3.trenchSectorsDeg) {
            double lo = sec[0], hi = sec[1];
            boolean inside = (lo <= hi) ? (t >= lo && t < hi) : (t >= lo || t < hi);
            if (!inside) continue;
            double edge = Math.min(angDist(t, lo), angDist(t, hi));
            best = Math.max(best, ss(0, s3.sectorBlendDeg, edge));
        }
        return best * mR;
    }

    private static double angDist(double a, double b) {
        double d = Math.abs(a - b) % 360.0;
        return Math.min(d, 360.0 - d);
    }

    private double trenchFloor(int x, int z) {
        Stratum s3 = stratumById(3);
        double n = nTrenchFloor.fbm2(x / s3.trenchFloorWavelength, z / s3.trenchFloorWavelength, 45, 2) * 0.5 + 0.5;
        return s3.trenchFloorMin + (s3.trenchFloorMax - s3.trenchFloorMin) * n;
    }

    // ------------------------------------------------------------------ math

    private static double ss(double a, double b, double x) {
        double t = Math.clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
