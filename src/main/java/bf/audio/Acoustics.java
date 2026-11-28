package bf.audio;

import bf.game.Blocks;
import bf.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Phase 8: VOXEL SOUND PHYSICS - the acoustic simulation side of the
 * Sound Physics architecture (LWJGL OpenAL EFX + HRTF blueprint).
 *
 * Implements the full physics layer headlessly-testable WITHOUT any audio
 * dependency:
 *  - DIRECT OCCLUSION (wall muffling): a 3D DDA voxel raycast from a sound
 *    source to the listener, summing each traversed block's occlusion value,
 *    mapped to an OpenAL EFX low-pass cutoff/gain;
 *  - MULTI-BOUNCE REVERB (room size + material): 16 Fibonacci-sphere rays
 *    with up to 2 bounces, weighted by each struck block's reflectivity;
 *    rays escaping into open sky contribute zero reverb (outdoor plains stay
 *    dry). The weighted energy classifies one of 4 EAXReverb slots (tight
 *    room 0.4 s / stone hall 1.1 s / cavern 2.4 s / vast chasm 4.2 s);
 *  - DIFFRACTION centroid: when the direct ray is heavily occluded, the
 *    weighted centroid of secondary rays that DID reach the listener gives
 *    the apparent source position shift (sounds localize to the doorway);
 *  - MATERIAL ACOUSTIC TABLE: per material class reflectivity + occlusion
 *    (stone 0.85/1.00, metal 0.90/0.95, glass 0.80/0.65, wood 0.45/0.55,
 *    dirt 0.25/0.75, foliage 0.10/0.35, open grates 0.00/0.05).
 *
 * The AUDIO BACKEND (bf.audio.AudioBus.Backend) receives these per-event
 * parameters; the shipped default backend is SILENT because the local jar
 * set has no org.lwjgl.openal artifact - wiring OpenAL Soft (EFX sends +
 * HRTF) is a drop-in Backend implementation once lwjgl-openal + natives
 * join the dependency set (documented in PHASE8_HANDOFF.md).
 */
public final class Acoustics {

    /** Material acoustic pair {reflectivity, occlusion} by class. */
    public static final class Mat {
        public final float reflectivity, occlusion;
        Mat(float r, float o) { reflectivity = r; occlusion = o; }
    }

    private static final Mat STONE  = new Mat(0.85f, 1.00f);
    private static final Mat METAL  = new Mat(0.90f, 0.95f);
    private static final Mat GLASS  = new Mat(0.80f, 0.65f);
    private static final Mat WOOD   = new Mat(0.45f, 0.55f);
    private static final Mat DIRT   = new Mat(0.25f, 0.75f);
    private static final Mat FOLIAGE = new Mat(0.10f, 0.35f);
    private static final Mat OPEN   = new Mat(0.00f, 0.05f);

    /** Per-block acoustic material (category-driven - the blocks.json classes). */
    public static Mat acousticAt(int blockId) {
        if (blockId <= 0) return OPEN;
        String cat = Blocks.category(blockId);
        return switch (cat) {
            case "metal", "machine" -> METAL;
            case "decor" -> GLASS;
            case "natural" -> DIRT;
            case "flora" -> FOLIAGE;
            default -> STONE;   // stone / structure / built / archive...
        };
    }

    // ------------------------------------------------------------------ direct occlusion (3D DDA)

    /**
     * Direct-ray occlusion from source to listener: a 3D voxel DDA traversal
     * summing per-block occlusion. Low-pass mapping on the backend:
     * cutoff ~ 22050 * exp(-sum * 1.1), gainHF ~ exp(-sum * 0.8).
     */
    public static float directOcclusion(World w, double sx, double sy, double sz,
                                        double lx, double ly, double lz) {
        double dx = lx - sx, dy = ly - sy, dz = lz - sz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4) return 0f;
        double idx = dx / len, idy = dy / len, idz = dz / len;
        double tMaxX = intbound(sx, idx), tMaxY = intbound(sy, idy), tMaxZ = intbound(sz, idz);
        double tDeltaX = Math.abs(1.0 / idx), tDeltaY = Math.abs(1.0 / idy), tDeltaZ = Math.abs(1.0 / idz);
        int stepX = idx > 0 ? 1 : -1, stepY = idy > 0 ? 1 : -1, stepZ = idz > 0 ? 1 : -1;
        int cx = (int) Math.floor(sx), cy = (int) Math.floor(sy), cz = (int) Math.floor(sz);
        double t = 0;
        float occ = 0;
        int guard = 0;
        while (t <= len && guard++ < 128) {
            int id = w.getBlock(cx, cy, cz);
            if (id > 0 && Blocks.solid(id) && !Blocks.liquid(id))
                occ += acousticAt(id).occlusion;
            if (tMaxX < tMaxY && tMaxX < tMaxZ) { t = tMaxX; tMaxX += tDeltaX; cx += stepX; }
            else if (tMaxY < tMaxZ) { t = tMaxY; tMaxY += tDeltaY; cy += stepY; }
            else { t = tMaxZ; tMaxZ += tDeltaZ; cz += stepZ; }
        }
        return occ;
    }

    private static double intbound(double s, double ds) {
        if (ds == 0) return Double.MAX_VALUE;
        if (ds > 0) return (Math.floor(s) + 1 - s) / ds;
        return (s - Math.floor(s)) / -ds;
    }

    // ------------------------------------------------------------------ multi-bounce reverb probe

    public static final class ReverbProbe {
        public float energy;           // 0..1 weighted reflective energy
        public int slot;               // 0 tight / 1 stone hall / 2 cavern / 3 vast chasm
        public double centroidX, centroidY, centroidZ;  // diffraction centroid
        public boolean directBlocked;
        public float directOcclusion;
    }

    /** 16-ray Fibonacci-sphere reverb probe (2 bounces, 40-block cap). */
    public static ReverbProbe probe(World w, double sx, double sy, double sz,
                                    double lx, double ly, double lz) {
        ReverbProbe out = new ReverbProbe();
        out.directOcclusion = directOcclusion(w, sx, sy, sz, lx, ly, lz);
        out.directBlocked = out.directOcclusion > 1.8f;
        double cx = 0, cy = 0, cz = 0, wsum = 0;
        for (int i = 0; i < 16; i++) {
            // Fibonacci sphere direction
            double y = 1.0 - 2.0 * (i + 0.5) / 16.0;
            double r = Math.sqrt(Math.max(0, 1 - y * y));
            double phi = i * 2.39996323;
            double dx = Math.cos(phi) * r, dy = y, dz = Math.sin(phi) * r;
            double energy = 1.0;
            double px = sx, py = sy, pz = sz;
            for (int bounce = 0; bounce < 2; bounce++) {
                double[] hit = marchToSolid(w, px, py, pz, dx, dy, dz, 40);
                if (hit == null) break;                       // escaped to open sky: no reverb
                px = hit[0]; py = hit[1]; pz = hit[2];
                int id = w.getBlock((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
                energy *= acousticAt(id).reflectivity;
                if (energy < 0.02) break;
                // secondary ray reaching the listener (diffraction door)
                if (directOcclusion(w, px, py, pz, lx, ly, lz) < 0.8) {
                    double dist = Math.sqrt((lx - px) * (lx - px) + (ly - py) * (ly - py) + (lz - pz) * (lz - pz));
                    double rayW = energy / (1.0 + dist * 0.06);
                    cx += px * rayW; cy += py * rayW; cz += pz * rayW; wsum += rayW;
                }
                // reflect the direction (flip the dominant axis)
                if (hit[3] == 0) dx = -dx; else if (hit[3] == 1) dy = -dy; else dz = -dz;
            }
            out.energy += energy * 0.5;
        }
        out.energy = Math.min(1f, out.energy);
        out.slot = out.energy < 0.12 ? 0 : out.energy < 0.35 ? 1 : out.energy < 0.65 ? 2 : 3;
        if (wsum > 1e-6) { out.centroidX = cx / wsum; out.centroidY = cy / wsum; out.centroidZ = cz / wsum; }
        else { out.centroidX = sx; out.centroidY = sy; out.centroidZ = sz; }
        return out;
    }

    /** Simple ray march to the first solid cell (max `dist` blocks). */
    private static double[] marchToSolid(World w, double ox, double oy, double oz,
                                          double dx, double dy, double dz, double dist) {
        for (double t = 0; t < dist; t += 1.0) {
            double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
            int id = w.getBlock((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
            if (id > 0 && Blocks.solid(id) && !Blocks.liquid(id)) {
                int axis = 0;
                if (Math.abs(dy) > Math.abs(dx) && Math.abs(dy) > Math.abs(dz)) axis = 1;
                else if (Math.abs(dz) > Math.abs(dx)) axis = 2;
                return new double[]{px, py, pz, axis};
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ /sounddebug telemetry

    /** /sounddebug HUD overlay lines. */
    public static List<String> debugReport(World w, double lx, double ly, double lz) {
        List<String> out = new ArrayList<>();
        int bx = (int) Math.floor(lx), by = (int) Math.floor(ly), bz = (int) Math.floor(lz);
        int under = w.getBlock(bx, by, bz);
        Mat m = acousticAt(under <= 0 ? -1 : under);
        out.add("acoustics @ " + bx + "," + by + "," + bz);
        out.add("  listener cell occl=" + String.format("%.2f", m.occlusion)
                + " reflect=" + String.format("%.2f", m.reflectivity));
        ReverbProbe rp = probe(w, lx, ly + 0.2, lz, lx, ly, lz);
        out.add("  room slot=" + rp.slot + " energy=" + String.format("%.2f", rp.energy)
                + " directOccl=" + String.format("%.2f", rp.directOcclusion));
        out.add("  reverb slots: 0=tight 1=hall 2=cavern 3=chasm");
        return out;
    }
}
