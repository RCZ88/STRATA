package bf.gfx;

/**
 * STRATA Phase 7: dynamic socket-anchored light list.
 *
 * Pure-Java (no GL) live light registry - the renderer fills it every frame
 * from DesignBridge sockets (light_origin / light_target / vfx_* origins)
 * modulated by the ElectricalSystem power ratio, then:
 *  - uploads it to the binding-1 DynamicLightsUBO for chunk.frag / box.frag /
 *    water.frag (colored point + spot light shading), and
 *  - gameplay queries it headlessly (gloom_stalker light-flinch triggers when
 *    it steps into a lit floodlight cone - HeadlessTest drives the same math).
 *
 * Light model (CPU + GLSL mirror):
 *  - smooth window falloff: (1 - (d/r)^2)^2, hard zero at r,
 *  - spot lights add a cone term (dot(L, dir) >= coneCos),
 *  - three authored emissive channels inject distinct colored light:
 *    thermal #FF6A1A, voltage #FFB830, optic #32E6FF.
 */
public final class DynamicLights {
    /** Bounded light budget (UBO binding 1 arrays are MAX_LIGHTS long). */
    public static final int MAX_LIGHTS = 16;

    // flat packed arrays (one update per frame, zero per-frame allocation)
    public final float[] x = new float[MAX_LIGHTS];
    public final float[] y = new float[MAX_LIGHTS];
    public final float[] z = new float[MAX_LIGHTS];
    public final float[] r = new float[MAX_LIGHTS];
    public final float[] g = new float[MAX_LIGHTS];
    public final float[] b = new float[MAX_LIGHTS];
    public final float[] intensity = new float[MAX_LIGHTS];
    public final float[] radius = new float[MAX_LIGHTS];
    public final float[] dirX = new float[MAX_LIGHTS];
    public final float[] dirY = new float[MAX_LIGHTS];
    public final float[] dirZ = new float[MAX_LIGHTS];
    /** Cone cosine threshold; <= -1.0 marks an OMNI light. */
    public final float[] coneCos = new float[MAX_LIGHTS];
    public int count;

    public void clear() { count = 0; }

    /** Adds one light (omni: coneCos <= -1). Returns false when the budget is full. */
    public boolean add(float px, float py, float pz,
                       float cr, float cg, float cb, float inten, float rad,
                       float dx, float dy, float dz, float cone) {
        if (count >= MAX_LIGHTS) return false;
        int i = count++;
        x[i] = px; y[i] = py; z[i] = pz;
        r[i] = cr; g[i] = cg; b[i] = cb;
        intensity[i] = inten; radius[i] = rad;
        dirX[i] = dx; dirY[i] = dy; dirZ[i] = dz;
        coneCos[i] = cone;
        return true;
    }

    /** Smooth window falloff (mirrored in the shaders): (1-(d/r)^2)^2. */
    public static float falloff(float dist, float radius) {
        if (radius <= 1e-4f || dist >= radius) return 0f;
        float q = dist / radius;
        float w = 1f - q * q;
        return w * w;
    }

    /**
     * Total scalar illumination estimate at a world point (cone-weighted,
     * falloff-attenuated intensity sum). Gameplay threshold reference: a
     * fully-lit floodlight cone delivers ~1.4+; open noon sky is not counted
     * here (callers add the voxel sky light separately).
     */
    public float illuminationAt(float px, float py, float pz) {
        float sum = 0f;
        for (int i = 0; i < count; i++) {
            float dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float f = falloff(d, radius[i]);
            if (f <= 0f) continue;
            if (coneCos[i] > -1f) {           // spot: cone membership test
                float inv = 1f / Math.max(d, 1e-4f);
                float dot = (dx * dirX[i] + dy * dirY[i] + dz * dirZ[i]) * inv;
                if (dot < coneCos[i]) continue;
                f *= (dot - coneCos[i]) / Math.max(1e-3f, 1f - coneCos[i]) * 0.6f + 0.4f;
            }
            sum += intensity[i] * f;
        }
        return sum;
    }

    /** True when the point sits inside any active spot cone with falloff > 0. */
    public boolean inAnyCone(float px, float py, float pz) {
        for (int i = 0; i < count; i++) {
            if (coneCos[i] <= -1f) continue;
            float dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (falloff(d, radius[i]) <= 0f) continue;
            float inv = 1f / Math.max(d, 1e-4f);
            float dot = (dx * dirX[i] + dy * dirY[i] + dz * dirZ[i]) * inv;
            if (dot >= coneCos[i]) return true;
        }
        return false;
    }

    /** Strongest contributing light at a point: {x, z, contribution} (0,0,0 when none). */
    public float[] strongestLightAt(float px, float py, float pz) {
        float best = 0f, bx = 0f, bz = 0f;
        for (int i = 0; i < count; i++) {
            float dx = px - x[i], dy = py - y[i], dz = pz - z[i];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float f = falloff(d, radius[i]);
            if (f <= 0f) continue;
            if (coneCos[i] > -1f) {
                float inv = 1f / Math.max(d, 1e-4f);
                float dot = (dx * dirX[i] + dy * dirY[i] + dz * dirZ[i]) * inv;
                if (dot < coneCos[i]) continue;
                f *= (dot - coneCos[i]) / Math.max(1e-3f, 1f - coneCos[i]) * 0.6f + 0.4f;
            }
            float c = intensity[i] * f;
            if (c > best) { best = c; bx = x[i]; bz = z[i]; }
        }
        return new float[]{bx, bz, best};
    }

    // ---- authored emissive channel colors (linear RGB) ----
    public static final float[] THERMAL = {1.00f, 0.36f, 0.08f};   // #FF6A1A
    public static final float[] VOLTAGE = {1.00f, 0.62f, 0.15f};    // #FFB830
    public static final float[] OPTIC   = {0.25f, 0.85f, 1.00f};    // #32E6FF

    /** Typical authored radii (blocks) per light class. */
    public static final float RADIUS_FLOODLIGHT = 26f;
    public static final float RADIUS_BRAZIER = 9f;
    public static final float RADIUS_MACHINE = 5f;
}
