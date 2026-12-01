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

    /** Candidate staging budget per frame ( eviction trims to MAX_LIGHTS). */
    public static final int MAX_CANDIDATES = 64;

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

    // ---- Sprint 2B: candidate staging for the 16-slot eviction policy ----
    // Slot 0 = the player lantern (priority); slots 1..15 = the closest active
    // emitters by squared distance to the player eye. Distant tether stakes
    // yield cleanly to nearby machines and combat VFX without overflowing
    // the frozen 16-light Binding-1 UBO.
    private final float[] cX = new float[MAX_CANDIDATES];
    private final float[] cY = new float[MAX_CANDIDATES];
    private final float[] cZ = new float[MAX_CANDIDATES];
    private final float[] cR = new float[MAX_CANDIDATES];
    private final float[] cG = new float[MAX_CANDIDATES];
    private final float[] cB = new float[MAX_CANDIDATES];
    private final float[] cI = new float[MAX_CANDIDATES];
    private final float[] cRad = new float[MAX_CANDIDATES];
    private final float[] cDx = new float[MAX_CANDIDATES];
    private final float[] cDy = new float[MAX_CANDIDATES];
    private final float[] cDz = new float[MAX_CANDIDATES];
    private final float[] cCone = new float[MAX_CANDIDATES];
    private final float[] cDistSq = new float[MAX_CANDIDATES];
    private int candidates;
    private boolean lanternStaged;
    private float lX, lY, lZ, lR, lG, lB, lI, lRad;
    private float eyeX, eyeY, eyeZ;

    /** Starts a collection frame with the player eye position (eviction sort key). */
    public void beginFrame(float eyeX, float eyeY, float eyeZ) {
        candidates = 0;
        lanternStaged = false;
        count = 0;
        this.eyeX = eyeX;
        this.eyeY = eyeY;
        this.eyeZ = eyeZ;
    }

    /** Backward-compatible clear(): clears BOTH staging and committed lists. */
    public void clear() {
        count = 0;
        candidates = 0;
        lanternStaged = false;
    }

    /** Stages the PLAYER LANTERN - it claims slot 0 unconditionally (priority). */
    public void addLantern(float px, float py, float pz,
                           float cr, float cg, float cb, float inten, float rad) {
        lX = px; lY = py; lZ = pz;
        lR = cr; lG = cg; lB = cb; lI = inten; lRad = rad;
        lanternStaged = true;
    }

    /** Stages one candidate light (omni: coneCos <= -1). Returns false when the
     *  staging budget is full. Committed by {@link #commitBudget()}. */
    public boolean add(float px, float py, float pz,
                       float cr, float cg, float cb, float inten, float rad,
                       float dx, float dy, float dz, float cone) {
        if (candidates >= MAX_CANDIDATES) return false;
        int i = candidates++;
        cX[i] = px; cY[i] = py; cZ[i] = pz;
        cR[i] = cr; cG[i] = cg; cB[i] = cb;
        cI[i] = inten; cRad[i] = rad;
        cDx[i] = dx; cDy[i] = dy; cDz[i] = dz;
        cCone[i] = cone;
        float ddx = px - eyeX, ddy = py - eyeY, ddz = pz - eyeZ;
        cDistSq[i] = ddx * ddx + ddy * ddy + ddz * ddz;
        return true;
    }

    /**
     * Sprint 2B 16-light Binding-1 eviction policy (deterministic):
     *  - slot 0 = the player lantern (when lit),
     *  - slots 1..15 = the closest staged emitters sorted by squared distance
     *    to the player eye (stable insertion order breaks ties), so the
     *    nearest combat VFX and machines always survive and the most distant
     *    staged light is evicted first.
     */
    public void commitBudget() {
        count = 0;
        if (lanternStaged) {
            x[0] = lX; y[0] = lY; z[0] = lZ;
            r[0] = lR; g[0] = lG; b[0] = lB;
            intensity[0] = lI; radius[0] = lRad;
            dirX[0] = 0; dirY[0] = 0; dirZ[0] = 0; coneCos[0] = -1f;
            count = 1;
        }
        if (candidates == 0) return;
        // stable distance-ascending index order
        Integer[] order = new Integer[candidates];
        for (int i = 0; i < candidates; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b2) -> {
            int c = Float.compare(cDistSq[a], cDistSq[b2]);
            return c != 0 ? c : Integer.compare(a, b2);
        });
        for (int k = 0; k < order.length && count < MAX_LIGHTS; k++) {
            int i = order[k], slot = count++;
            x[slot] = cX[i]; y[slot] = cY[i]; z[slot] = cZ[i];
            r[slot] = cR[i]; g[slot] = cG[i]; b[slot] = cB[i];
            intensity[slot] = cI[i]; radius[slot] = cRad[i];
            dirX[slot] = cDx[i]; dirY[slot] = cDy[i]; dirZ[slot] = cDz[i];
            coneCos[slot] = cCone[i];
        }
    }

    /** Number of staged candidates this frame (pre-eviction, diagnostics/tests). */
    public int stagedCandidates() { return candidates; }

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
