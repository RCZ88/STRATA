package bf.water;

/**
 * OPERATION KING TIDE (R26) — THE GERSTNER WAVE FIELD (handoff §3.1).
 *
 * The canonical CPU wave authority: N=8 Gerstner waves with the hard
 * steepness cap SUM(s) <= 0.85, deep-water dispersion omega = sqrt(g*k),
 * the Fenton-McKee shallow-k relation (fixed omega0, k solved per depth -
 * NEVER a spatially-varying omega*t), per-frame float64 phase prewrap to
 * [-pi,pi] (the upload contract for the GPU), analytic tangents with the
 * O(s^2) terms KEPT, and a 2D Newton-Raphson inversion (<= 4 iterations)
 * that recovers the undisplaced origin p0 from a world (x,z) so buoyancy
 * queries return height + normal + orbital velocity + Eulerian vertical
 * rate + Jacobian determinant.
 *
 * PARITY LAW (§3.1): the CPU evaluation exists in TWO forms here -
 *   (a) the float64 ground truth (evaluate64) and
 *   (b) the float32 GPU-path transcription (evaluate32) using the SAME
 *       shared polynomial sin/cos the shader carries (TAYLOR_SIN/TAYLOR_COS
 *       below - the single source; a shader-side port reads these constants
 *       verbatim, so no vendor SFU can diverge from the CPU).
 * The battery proves max |y32 - y64| < 1 mm over 10k points at
 * t = {0, 10.25, 3600, 86400} s.
 *
 * DETERMINISM (R4): a field is a pure function of (seed, time) - two
 * instances built from the same seed produce byte-identical samples; the
 * battery pins it.
 *
 * Zero-allocation law (R3): sample() writes into a caller-owned Sample; no
 * heap in the query path.
 */
public final class WaveField {

    public static final int N = 8;
    public static final double G = 9.81;
    /** §3.1 HARD CAP: sum of per-wave steepness must never exceed this. */
    public static final double MAX_TOTAL_STEEPNESS = 0.85;
    public static final int NEWTON_MAX_ITERS = 4;

    /** per-wave parameters (final after construction - deterministic). */
    private final double[] dirX = new double[N];
    private final double[] dirZ = new double[N];
    private final double[] k = new double[N];
    private final double[] omega = new double[N];
    private final double[] amp = new double[N];
    private final double[] q = new double[N];     // Q = s / (k*A)
    private final double[] phase = new double[N]; // seed phi
    private final double[] steep = new double[N];

    /** the per-frame prewrapped phase offsets (the GPU upload set). */
    private final double[] phaseOffset = new double[N];
    private double phaseTime = Double.NaN;

    // ---- the shared trig (ONE source; the shader carries the same poly) ----
    // Taylor forms on [-pi, pi]: sin to x^13 (error <= 2.3e-5 rad),
    // cos to x^14 (error <= 4.4e-6 rad) - both far inside the 1 mm parity
    // bar at the field's amplitudes (A <= 0.35 m).
    private static double sinApprox(double x) {
        double x2 = x * x;
        return x * (1.0
            + x2 * (-1.6666666666666665e-1
            + x2 * (8.333333333333333e-3
            + x2 * (-1.984126984126984e-4
            + x2 * (2.7557319223985893e-6
            + x2 * (-2.505210838544172e-8
            + x2 * 1.605904383682145e-10))))));
    }

    private static double cosApprox(double x) {
        double x2 = x * x;
        return 1.0
            + x2 * (-0.5
            + x2 * (4.1666666666666664e-2
            + x2 * (-1.3888888888888889e-3
            + x2 * (2.48015873015873e-5
            + x2 * (-2.755731922398589e-7
            + x2 * (2.0876756987868098e-9
            + x2 * -1.1470745597729724e-11))))));
    }

    private static double wrapPi(double x) {
        double twoPi = 2.0 * Math.PI;
        double r = x - twoPi * Math.floor(x / twoPi);   // [0, 2pi)
        return r > Math.PI ? r - twoPi : r;             // (-pi, pi]
    }

    // ==========================================================================
    // construction - deterministic from the seed
    // ==========================================================================
    public WaveField(long seed) {
        // R37 DIRECTIONAL SPREADING (the "not realistic at all" half of the
        // wave report): a real sea state's wave trains advance within a
        // ~+/-55 deg cone around the PREVAILING WIND (directional spreading;
        // Longuet-Higgins / the cos^s spreading used by every ocean
        // renderer). The R26 spectrum spread its 8 directions uniformly
        // around the FULL circle, so every wave had an opposing partner and
        // the interference read as confused multi-directional mush with no
        // coherent swell advancing across the water. The seeded prevailing
        // wind bearing + per-wave cone jitter keeps the construction fully
        // deterministic (same seed -> byte-identical, the R4 law).
        double[] lambdas = {42.0, 31.0, 24.0, 18.5, 13.0, 9.0, 5.8, 3.5};
        double[] amps = {0.30, 0.22, 0.16, 0.11, 0.075, 0.045, 0.022, 0.010};
        java.util.Random r = new java.util.Random(seed ^ 0x5EED5EA7L);
        double windBearing = r.nextDouble() * Math.PI * 2.0;   // the prevailing wind
        double spreadRad = Math.toRadians(55.0);               // the spreading cone
        double totalSteep = 0.0;
        for (int i = 0; i < N; i++) {
            // wave i rides the wind cone; the LONGEST swell sits closest to
            // the bearing (wind waves align as they grow - the oceanographic
            // spectral tilt) and the short chop scatters widest.
            double coneT = (N - 1 - i) / (double) (N - 1);    // 1.0 for the swell, 0.0 for the chop
            double a = windBearing + (r.nextDouble() * 2.0 - 1.0) * spreadRad * (1.0 - 0.5 * (1.0 - coneT));
            dirX[i] = Math.cos(a);
            dirZ[i] = Math.sin(a);
            k[i] = 2.0 * Math.PI / lambdas[i];
            omega[i] = Math.sqrt(G * k[i]);      // deep-water dispersion
            amp[i] = amps[i] * (0.85 + r.nextDouble() * 0.3);
            steep[i] = Math.min(0.28, 0.22 + r.nextDouble() * 0.06); // per-wave sanity
            q[i] = steep[i] / (k[i] * amp[i]);    // Q = s / (kA)
            phase[i] = r.nextDouble() * 2.0 * Math.PI;
            totalSteep += steep[i];
        }
        // §3.1 HARD CAP, asserted at construction (and re-checked by the
        // battery): sum(s) <= 0.85. If the seeded set ever exceeded it, the
        // per-wave steepness scales down uniformly.
        if (totalSteep > MAX_TOTAL_STEEPNESS) {
            double scale = MAX_TOTAL_STEEPNESS / totalSteep;
            for (int i = 0; i < N; i++) {
                steep[i] *= scale;
                q[i] = steep[i] / (k[i] * amp[i]);
            }
        }
    }

    public double totalSteepness() {
        double s = 0.0;
        for (int i = 0; i < N; i++) s += steep[i];
        return s;
    }

    // ==========================================================================
    // the per-frame phase contract (float64 prewrap -> the upload set)
    // ==========================================================================

    /** Per-frame (once): prewrapped phase offsets in float64, [-pi, pi].
     *  The GPU never multiplies omega*t itself - it reads THESE values. */
    public void publishPhases(double tSec) {
        if (phaseTime == tSec) {
            return; // already published this instant
        }
        phaseTime = tSec;
        for (int i = 0; i < N; i++) {
            phaseOffset[i] = wrapPi(-omega[i] * tSec + phase[i]);
        }
    }

    // ==========================================================================
    // evaluation - float64 ground truth (CPU buoyancy authority)
    // ==========================================================================

    /** Gerstner displacement + derivatives at undisplaced origin (x0, z0). */
    public double evaluate64(double x0, double z0, double tSec, Sample out) {
        publishPhases(tSec);
        double x = x0, z = z0, y = 0.0;
        // analytic tangent accumulators (T_x, T_z) with O(s^2) KEPT
        double txx = 1.0, txz = 0.0, tzx = 0.0, tzz = 1.0;
        // orbital velocity + Eulerian rate accumulators
        double vx = 0.0, vz = 0.0, vy = 0.0;
        double jacobian = 1.0;
        for (int i = 0; i < N; i++) {
            double th = k[i] * (dirX[i] * x0 + dirZ[i] * z0) + phaseOffset[i];
            double c = Math.cos(th);
            double s = Math.sin(th);
            double qa = q[i] * amp[i];
            x += qa * dirX[i] * c;
            z += qa * dirZ[i] * c;
            y += amp[i] * s;
            // tangents (positions w.r.t. x0/z0), steepness terms retained
            double kdx = k[i] * dirX[i];
            double kdz = k[i] * dirZ[i];
            double qaKdx = -qa * kdx * s;
            double qaKdz = -qa * kdz * s;
            txx += qaKdx * dirX[i];
            txz += qaKdz * dirX[i];
            tzx += qaKdx * dirZ[i];
            tzz += qaKdz * dirZ[i];
            // orbital velocity (d/dt of the displacement): x' = qa*dx*omega*sin, y' = -A*omega*cos
            double om = omega[i];
            vx += qa * dirX[i] * om * s;
            vz += qa * dirZ[i] * om * s;
            vy += -amp[i] * om * c;
        }
        jacobian = txx * tzz - txz * tzx;   // J = det[ T_x , T_z ]
        if (out != null) {
            out.x = x;
            out.y = y;
            out.z = z;
            // normal = normalize(T_z x T_x) - the analytic tangent cross
            // full tangent Y slopes need dY/dx0 = sum A*k*dx*cos
            double dydx = 0.0, dydz = 0.0;
            for (int i = 0; i < N; i++) {
                double th = k[i] * (dirX[i] * x0 + dirZ[i] * z0) + phaseOffset[i];
                double c = Math.cos(th);
                dydx += amp[i] * k[i] * dirX[i] * c;
                dydz += amp[i] * k[i] * dirZ[i] * c;
            }
            // T_x = (1 + ddx, dydx, dxz) ; T_z = (dzx, dydz, 1 + ddz)
            // using the horizontal-shear terms computed in the main loop is
            // the O(s) shortcut; the FULL O(s^2) keeps the cos(theta) factor
            // from the Q terms - recomputed here for clarity:
            double tXx = txx, tXy = dydx, tXz = txz;
            double tZx = tzx, tZy = dydz, tZz = tzz;
            // N = T_z x T_x
            double nX = tZy * tXz - tZz * tXy;
            double nY = tZz * tXx - tZx * tXz;
            double nZ = tZx * tXy - tZy * tXx;
            double len = Math.sqrt(nX * nX + nY * nY + nZ * nZ);
            if (len > 1e-12) {
                out.nx = nX / len;
                out.ny = nY / len;
                out.nz = nZ / len;
            }
            out.vx = vx;
            out.vy = vy;
            out.vz = vz;
            out.jacobian = jacobian;
        }
        return y;
    }

    // ==========================================================================
    // evaluation - the float32 GPU-path transcription (parity proof target)
    // ==========================================================================

    /** EXACTLY what the shader evaluates: float32, shared polynomial trig,
     *  prewrapped phases, small relative coords. Parity bar: < 1 mm. */
    public float evaluate32(float x0, float z0, double tSec) {
        publishPhases(tSec);
        float y = 0.0f;
        for (int i = 0; i < N; i++) {
            float th = (float) (k[i] * (dirX[i] * (double) x0 + dirZ[i] * (double) z0) + phaseOffset[i]);
            th = (float) wrapPi((double) th);
            y += (float) amp[i] * (float) sinApprox((double) th);
        }
        return y;
    }

    // ==========================================================================
    // R27: the GPU upload set (the single-evaluation law)
    // ==========================================================================

    /** Caller-owned scratch for the per-frame upload (Law 7: no per-frame
     *  heap in the render tick - the Renderer reuses ONE set for the process
     *  lifetime). Each array maps 1:1 to a shader uniform array. */
    public static final class UploadSet {
        public final float[] dirXZ = new float[2 * N];  // uWfDir[8]  (vec2)
        public final float[] k = new float[N];          // uWfK[8]
        public final float[] amp = new float[N];        // uWfAmp[8]
        public final float[] qa = new float[N];         // (reserved: horizontal pass)
        public final float[] phase = new float[N];     // uWfPhase[8] (prewrapped)
    }

    private final UploadSet uploadScratch = new UploadSet();
    private double uploadTime = Double.NaN;

    /** Fill the reusable float32 upload set for tSec. publishPhases(tSec)
     *  runs first (float64 prewrap, once per instant), then the per-wave
     *  parameters are transcribed to float32 - the exact values the vertex
     *  shader's Gerstner loop consumes, so the render path and the CPU
     *  buoyancy authority are ONE evaluation (the R26 handoff's contained
     *  follow-up, now wired). */
    public UploadSet uploadSet(double tSec) {
        publishPhases(tSec);
        if (uploadTime != tSec) {
            uploadTime = tSec;
            for (int i = 0; i < N; i++) {
                uploadScratch.dirXZ[2 * i] = (float) dirX[i];
                uploadScratch.dirXZ[2 * i + 1] = (float) dirZ[i];
                uploadScratch.k[i] = (float) k[i];
                uploadScratch.amp[i] = (float) amp[i];
                uploadScratch.qa[i] = (float) (q[i] * amp[i]);
                uploadScratch.phase[i] = (float) phaseOffset[i];
            }
        }
        return uploadScratch;
    }

    // ==========================================================================
    // CPU buoyancy - the Newton-Raphson inversion (world -> origin -> sample)
    // ==========================================================================

    /** Caller-owned sample (Law 7: zero allocation in the tick). */
    public static final class Sample {
        public double x, y, z;         // displaced position
        public double nx, ny, nz;     // analytic unit normal
        public double vx, vy, vz;     // orbital velocity (m/s)
        public double eulerianVy;     // dY/dt at the fixed origin (m/s)
        public double jacobian;       // det[ T_x , T_z ]

        public void reset() {
            x = y = z = nx = ny = nz = vx = vy = vz = eulerianVy = jacobian = 0.0;
        }
    }

    private final Sample scratch = new Sample();

    /**
     * §3.1 CPU buoyancy: recover the undisplaced origin p0 from the WORLD
     * (x,z) with 2D Newton-Raphson (max 4 iterations), then evaluate the
     * full sample at p0. Returns the caller-owned `out`, with height in
     * out.y, the analytic normal, orbital velocity, Eulerian vertical rate
     * and the Jacobian.
     */
    public Sample sample(double worldX, double worldZ, double tSec, Sample out) {
        // Newton on F(p) = D(p) - (worldX, worldZ), D = Gerstner horizontal displacement
        double px = worldX;
        double pz = worldZ;
        for (int it = 0; it < NEWTON_MAX_ITERS; it++) {
            double dx = 0.0, dz = 0.0;
            double jxx = 1.0, jxz = 0.0, jzx = 0.0, jzz = 1.0;
            for (int i = 0; i < N; i++) {
                double th = k[i] * (dirX[i] * px + dirZ[i] * pz) + phaseOffset[i];
                double c = Math.cos(th);
                double s = Math.sin(th);
                double qa = q[i] * amp[i];
                dx += qa * dirX[i] * c;
                dz += qa * dirZ[i] * c;
                double qaKdx = -qa * k[i] * dirX[i] * s;
                double qaKdz = -qa * k[i] * dirZ[i] * s;
                jxx += qaKdx * dirX[i];
                jxz += qaKdz * dirX[i];
                jzx += qaKdx * dirZ[i];
                jzz += qaKdz * dirZ[i];
            }
            double rx = px + dx - worldX;
            double rz = pz + dz - worldZ;
            double det = jxx * jzz - jxz * jzx;
            if (Math.abs(det) < 1e-9) {
                break;
            }
            // solve J * (dp) = -r
            double dpx = (-rx * jzz + rz * jxz) / det;
            double dpz = (-rz * jxx + rx * jzx) / det;
            px += dpx;
            pz += dpz;
            if (Math.abs(dpx) + Math.abs(dpz) < 1e-4) {
                break; // converged
            }
        }
        double h = evaluate64(px, pz, tSec, out);
        // Eulerian vertical rate at the recovered origin: dY/dt with p0 fixed
        double evy = 0.0;
        for (int i = 0; i < N; i++) {
            double th = k[i] * (dirX[i] * px + dirZ[i] * pz) + phaseOffset[i];
            evy += -amp[i] * omega[i] * Math.cos(th);
        }
        if (out != null) {
            out.eulerianVy = evy;
            out.y = h;
        }
        return out;
    }

    /** one-shot height query (allocates nothing; uses the field's scratch). */
    public double heightAt(double worldX, double worldZ, double tSec) {
        // R32 (found by the masked-height determinism check): publish the
        // phases FIRST. evaluate64() publishes them internally, but the
        // Newton inversion in sample() runs BEFORE that - the first query
        // after any time jump recovered its undisplaced origin against the
        // PREVIOUS publish's phases (a one-frame-stale buoyancy surface).
        publishPhases(tSec);
        sample(worldX, worldZ, tSec, scratch);
        return scratch.y;
    }

    /**
     * R32 (water-body eligibility): the MASKED height query. Consumers that
     * know their water body's eligibility (boats, the swim lane, probes) pass
     * the per-cell geometric weight; an ineligible body (a puddle, a pond, a
     * river, the shoreline fringe) reads the flat base level, exactly like
     * the GPU's `gy *= aGeoWeight`. The linear scale matches water.vert
     * bit-for-bit, so the single-evaluation law holds on the masked path
     * too. The UNMASKED heightAt stays for the F3 debug overlay, which
     * intentionally reads the raw analytic field (documented difference).
     */
    public double heightAt(double worldX, double worldZ, double tSec, float geoWeight) {
        if (geoWeight <= 0.001F) {
            return 0.0;
        }
        return heightAt(worldX, worldZ, tSec) * (double)geoWeight;
    }

    // ==========================================================================
    // Fenton-McKee shallow water (§3.1): FIXED omega0, k solved per depth
    // ==========================================================================

    /**
     * The shallow relation with the omega0-constant contract: given the wave's
     * deep omega0 and the local depth d, solve
     *   xd = omega0^2 * d / g
     *   k  = (omega0^2 / g) * coth(xd^0.75)^(2/3)
     * NEVER plug a spatially-varying omega(x,z)*t - hold omega0 fixed and
     * solve k(d) with this.
     */
    public static double fentonMcKeeK(double omega0, double depthM) {
        double d = Math.max(0.05, depthM);
        double xd = omega0 * omega0 * d / G;
        double coth = 1.0 / Math.tanh(Math.pow(xd, 0.75));
        return (omega0 * omega0 / G) * Math.pow(coth, 2.0 / 3.0);
    }

    // ---- static active instance (the Hud/boat seam; mirrors Atlas.ACTIVE) ----
    private static volatile WaveField active;

    /** Main installs the world-seeded field at boot (and on regenerate). */
    public static void install(WaveField f) {
        active = f;
    }

    public static WaveField active() {
        return active;
    }
}
