package bf.gfx;

import org.joml.Vector3f;

/**
 * STRATA Phase 7: authored 8-keyframe time-of-day table.
 *
 * Replaces the ad-hoc lerp sky math with a physically calibrated, authored
 * keyframe set so noon never washes out, golden hour sings, and nights keep
 * rich indigo silhouettes instead of muddy gray. Each keyframe carries:
 *  - sunRGB:      linear HDR directional irradiance (the PBR pass divides by PI)
 *  - skyRGB:     upper-hemisphere ambient (sky irradiance)
 *  - groundRGB:  lower-hemisphere bounce (earth tone fill)
 *  - fogRGB:     horizon / aerial-perspective color
 *  - min/max exposure clamps for the GPU eye-adaptation system
 *
 * dayTime convention: 0.0 dawn, 0.25 noon, 0.5 dusk, 0.75 midnight.
 * Interpolation is smoothstep-shaped (no color kinks at keyframes).
 */
public final class TimeOfDayPresets {
    private TimeOfDayPresets() { }

    public static final class Keyframe {
        public final float t;              // 0.0 dawn .. 0.75 midnight
        public final float[] sunRGB;      // linear HDR directional irradiance
        public final float[] skyRGB;      // upper hemisphere ambient
        public final float[] groundRGB;   // lower hemisphere bounce
        public final float[] fogRGB;      // horizon color
        public final float minExposure;   // eye-adaptation clamp floor (bright day)
        public final float maxExposure;   // eye-adaptation clamp ceiling (night/caves)

        Keyframe(float t, float[] sun, float[] sky, float[] ground, float[] fog, float minE, float maxE) {
            this.t = t; this.sunRGB = sun; this.skyRGB = sky;
            this.groundRGB = ground; this.fogRGB = fog;
            this.minExposure = minE; this.maxExposure = maxE;
        }
    }

    /** Calibrated for PI-normalized Lambertian PBR + AgX filmic tonemapping. */
    private static final Keyframe[] KEYS = {
        // 0.000: dawn (cool sky + warm amber low sun)
        new Keyframe(0.000f, new float[]{2.40f, 1.05f, 0.45f}, new float[]{0.35f, 0.45f, 0.72f},
                new float[]{0.14f, 0.11f, 0.10f}, new float[]{0.55f, 0.40f, 0.34f}, 0.55f, 2.80f),
        // 0.080: morning golden hour (warm saturated key)
        new Keyframe(0.080f, new float[]{4.10f, 3.00f, 1.80f}, new float[]{0.50f, 0.74f, 1.18f},
                new float[]{0.26f, 0.21f, 0.15f}, new float[]{0.50f, 0.62f, 0.80f}, 0.45f, 2.40f),
        // 0.250: high noon (crisp saturated sun; sunlit surfaces ~0.78 display, zero whiteout)
        new Keyframe(0.250f, new float[]{4.75f, 4.20f, 3.45f}, new float[]{0.58f, 0.84f, 1.38f},
                new float[]{0.36f, 0.30f, 0.22f}, new float[]{0.42f, 0.66f, 0.94f}, 0.40f, 2.20f),
        // 0.420: afternoon golden hour
        new Keyframe(0.420f, new float[]{3.95f, 2.75f, 1.65f}, new float[]{0.50f, 0.68f, 1.05f},
                new float[]{0.25f, 0.20f, 0.16f}, new float[]{0.56f, 0.56f, 0.68f}, 0.45f, 2.40f),
        // 0.500: sunset / dusk
        new Keyframe(0.500f, new float[]{2.65f, 0.95f, 0.38f}, new float[]{0.32f, 0.36f, 0.64f},
                new float[]{0.14f, 0.10f, 0.11f}, new float[]{0.58f, 0.32f, 0.26f}, 0.55f, 2.90f),
        // 0.560: blue hour / twilight
        new Keyframe(0.560f, new float[]{0.55f, 0.60f, 0.88f}, new float[]{0.18f, 0.25f, 0.48f},
                new float[]{0.08f, 0.09f, 0.14f}, new float[]{0.14f, 0.19f, 0.33f}, 0.85f, 3.40f),
        // 0.750: midnight (readable moonlit indigo - no crushed blacks)
        new Keyframe(0.750f, new float[]{0.36f, 0.45f, 0.72f}, new float[]{0.11f, 0.16f, 0.30f},
                new float[]{0.055f, 0.065f, 0.10f}, new float[]{0.05f, 0.075f, 0.15f}, 1.00f, 3.60f),
        // 0.940: pre-dawn
        new Keyframe(0.940f, new float[]{0.55f, 0.52f, 0.78f}, new float[]{0.17f, 0.22f, 0.42f},
                new float[]{0.07f, 0.08f, 0.12f}, new float[]{0.15f, 0.18f, 0.30f}, 0.85f, 3.40f),
    };

    /** Interpolated sky state (reused every frame - zero allocation). */
    public static final class Sample {
        public final Vector3f sunColor = new Vector3f();
        public final Vector3f skyAmbient = new Vector3f();
        public final Vector3f groundBounce = new Vector3f();
        public final Vector3f fogColor = new Vector3f();
        public float minExposure, maxExposure;
    }

    /** Samples the keyframe table at dayTime (wraps at 1.0) into out. */
    public static void sample(float dayTime, Sample out) {
        float t = dayTime - (float) Math.floor(dayTime);
        int i0 = KEYS.length - 1, i1 = 0;
        for (int i = 0; i < KEYS.length; i++) {
            int next = (i + 1) % KEYS.length;
            float t0 = KEYS[i].t;
            float t1 = (next == 0) ? 1.0f : KEYS[next].t;
            if (t >= t0 && t < t1) {
                i0 = i; i1 = next;
                float u = (t - t0) / Math.max(t1 - t0, 1e-5f);
                u = u * u * (3.0f - 2.0f * u);      // smoothstep: no color kinks
                lerpVec(KEYS[i0].sunRGB, KEYS[i1].sunRGB, u, out.sunColor);
                lerpVec(KEYS[i0].skyRGB, KEYS[i1].skyRGB, u, out.skyAmbient);
                lerpVec(KEYS[i0].groundRGB, KEYS[i1].groundRGB, u, out.groundBounce);
                lerpVec(KEYS[i0].fogRGB, KEYS[i1].fogRGB, u, out.fogColor);
                out.minExposure = KEYS[i0].minExposure + (KEYS[i1].minExposure - KEYS[i0].minExposure) * u;
                out.maxExposure = KEYS[i0].maxExposure + (KEYS[i1].maxExposure - KEYS[i0].maxExposure) * u;
                return;
            }
        }
        // exact wrap edge (t == 1.0): dawn keyframe
        Keyframe k = KEYS[0];
        out.sunColor.set(k.sunRGB[0], k.sunRGB[1], k.sunRGB[2]);
        out.skyAmbient.set(k.skyRGB[0], k.skyRGB[1], k.skyRGB[2]);
        out.groundBounce.set(k.groundRGB[0], k.groundRGB[1], k.groundRGB[2]);
        out.fogColor.set(k.fogRGB[0], k.fogRGB[1], k.fogRGB[2]);
        out.minExposure = k.minExposure;
        out.maxExposure = k.maxExposure;
    }

    public static int keyframeCount() { return KEYS.length; }

    private static void lerpVec(float[] a, float[] b, float u, Vector3f dst) {
        dst.set(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u);
    }
}
