package bf.audio;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * STRATA G1.5: deterministic PCM synthesis for every game sound event.
 *
 * The game ships zero audio assets, so every clip is PAINTED from a recipe:
 * noise bursts, sine partials, one-pole filters and exponential envelopes at
 * 22.05 kHz mono 16-bit - small, allocation-free to render once, and
 * headlessly testable (no device needed: the buffers themselves are the
 * artifact under test).
 *
 * Recipes (name -> character):
 *  - footstep_stone    short bright scuff (filtered noise, hard attack)
 *  - footstep_dirt     soft dull thud
 *  - footstep_metal    clank with a 1.2 kHz ring partial
 *  - footstep_grate    metallic rattle (3 fast clanks)
 *  - footstep_water    splashy churn (amplitude-modulated noise)
 *  - footstep_moss     muffled pad
 *  - footstep_sand     granular hiss
 *  - water_splash      fuller splash (chirped noise)
 *  - jump_land         landing thump scaled like a fall
 *  - block_place       woody knock + sub thud
 *  - block_break       crunch (descending-band noise burst)
 *  - inventory_click   crisp 2 ms tick
 *  - hotbar_switch     softer lower tick
 *  - ui_click / ui_back / ui_error  UI ticks at three pitches
 *  - weapon_swing      band-swept whoosh
 *  - weapon_swing_heavy  deeper slower whoosh
 *  - hit_impact        130 Hz punch + snap
 *  - parry_clang       detuned metallic partials (2.0k/3.1k/4.7k) + transient
 *  - heavy_slam        60 Hz boom with rubble tail
 *  - quest_step        two-note chime (A5 -> E6)
 *  - creak_1/2/3       slow wobbling strain groans (3 variants)
 *  - collapse_rumble    long brown-noise rumble
 *  - breaker_thunk / breaker_clack    electrical breaker actions
 *  - turret_lock_click / turret_fire_shot
 *  - tether_hum_loop    2 s stable hum (loops under the aura)
 *  - magboot_step_clank heavy magnetic boot clamp
 *
 * Unknown names fall back to a deterministic hash-tuned blip so new events
 * can never be silent.
 */
public final class Synth {
    public static final int RATE = 22050;

    private static final Map<String, short[]> CACHE = new HashMap<>();

    /** Renders (and caches) one clip by name. Never returns null or empty. */
    public static short[] render(String name) {
        synchronized (CACHE) {
            short[] cached = CACHE.get(name);
            if (cached != null) return cached;
            short[] pcm = synthesize(name);
            if (pcm == null || pcm.length == 0) pcm = synthesize("fallback:" + name);
            CACHE.put(name, pcm);
            return pcm;
        }
    }

    /** Clears the cache (tests render fresh buffers). */
    public static void reset() { synchronized (CACHE) { CACHE.clear(); } }

    // ------------------------------------------------------------------ recipe dispatch

    private static short[] synthesize(String name) {
        Random rng = new Random(hash(name));
        switch (name) {
            case "footstep_stone":    return noiseBurst(rng, 0.070, 900, 0.55, 0.9);
            case "footstep_dirt":     return noiseBurst(rng, 0.115, 380, 0.42, 0.5);
            case "footstep_metal":   return clank(rng, 0.130, 1200, 0.6, 3);
            case "footstep_grate":   {
                short[] a = clank(rng, 0.055, 1500, 0.35, 2);
                short[] b = clank(rng, 0.050, 1750, 0.30, 2);
                short[] c = clank(rng, 0.070, 1350, 0.30, 2);
                return concat(a, b, c);
            }
            case "footstep_water":   return waterChurn(rng, 0.150, 0.9, 0);
            case "footstep_moss":    return noiseBurst(rng, 0.095, 260, 0.38, 0.4);
            case "footstep_sand":    return noiseBurst(rng, 0.130, 1200, 0.22, 1.4);
            case "water_splash":      return waterChurn(rng, 0.340, 1.0, 1);
            case "jump_land":         return thud(rng, 0.120, 95, 0.9);
            case "block_place":       return thud(rng, 0.085, 175, 0.8);
            case "block_break":       return crunch(rng, 0.190);
            case "inventory_click":   return tick(1900, 0.020, 0.7);
            case "hotbar_switch":     return tick(1150, 0.030, 0.5);
            case "ui_click":          return tick(1500, 0.022, 0.65);
            case "ui_back":           return tick(950, 0.030, 0.45);
            case "ui_error":          return tick(520, 0.055, 0.55);
            case "weapon_swing":      return whoosh(rng, 0.165, 2600, 700, 0.55);
            case "weapon_swing_heavy": return whoosh(rng, 0.260, 1800, 380, 0.75);
            case "hit_impact":        return impact(rng, 0.130, 130, 0.95);
            case "parry_clang":       return clang(rng, 0.330);
            case "heavy_slam":         return slam(rng, 0.560);
            case "quest_step":        return chime(0.360);
            case "creak_1":            return creak(rng, 0.480, 0.7);
            case "creak_2":            return creak(rng, 0.560, 0.95);
            case "creak_3":            return creak(rng, 0.420, 0.55);
            case "collapse_rumble":    return rumble(rng, 0.820);
            case "breaker_thunk":      return clank(rng, 0.090, 620, 0.7, 2);
            case "breaker_clack":      return clank(rng, 0.065, 900, 0.5, 2);
            case "turret_lock_click":  return tick(2400, 0.028, 0.6);
            case "turret_fire_shot":   return impact(rng, 0.085, 190, 0.85);
            case "tether_hum_loop":    return hum(2.000, 0.5);
            case "magboot_step_clank": return clank(rng, 0.100, 800, 0.8, 4);
            // ---- GROUP 6: the crit / gear-forge SFX matrix ----
            // crit: crisp bell-steel harmonic ping, < 8 ms transient
            case "crit_ping":           return clang(rng, 0.240);
            // overcrit: resonant arc-capacitor crack + sub-bass drop + fifth shimmer
            case "overcrit_arc":        { short[] a = clang(rng, 0.300);
                                           short[] b = impact(rng, 0.220, 62, 1.0);
                                           return mix(a, b); }
            // enhance: hydraulic clamp -> coil whine -> anvil chime
            case "enhance_chime":       { short[] a = clank(rng, 0.120, 480, 0.6, 2);
                                           short[] b = chime(0.420);
                                           return mix(a, b); }
            // reforge: rapid relay-stepper clicks -> solenoid CLACK settle
            case "reforge_relay":       { short[] a = clank(rng, 0.080, 1100, 0.55, 3);
                                           short[] b = clank(rng, 0.140, 700, 0.8, 2);
                                           return mix(a, b); }
            // lathe locked (no grid current): dead low buzz
            case "lathe_lock_buzz":     return tick(420, 0.180, 0.5);
            default:                    return blip(hash(name));
        }
    }

    /** GROUP 6: sum two synthesized clips (layered SFX stacks). */
    private static short[] mix(short[] a, short[] b) {
        int n = Math.max(a.length, b.length);
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            int s = (i < a.length ? a[i] : 0) + (i < b.length ? b[i] : 0);
            out[i] = (short) Math.max(-Short.MAX_VALUE, Math.min(Short.MAX_VALUE, s));
        }
        return out;
    }

    // ------------------------------------------------------------------ primitives

    private static int hash(String s) {
        long h = 1125899906842597L;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return (int) (h & 0x7FFFFFFF);
    }

    private static int n(double seconds) { return (int) (seconds * RATE); }

    private static short[] alloc(int len) { return new short[len]; }

    /** Filtered noise burst with exponential attack/decay envelope. */
    private static short[] noiseBurst(Random rng, double seconds, double cutoffHz, double amp, double decayPow) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoffHz / RATE);
        double lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) len;
            double env = Math.pow(1.0 - t, decayPow) * (1.0 - Math.exp(-i / (RATE * 0.002)));
            double white = rng.nextDouble() * 2 - 1;
            lp += alpha * (white - lp);
            out[i] = clamp16(lp * env * amp);
        }
        return out;
    }

    /** Metallic clank: noise transient + ringing partials. */
    private static short[] clank(Random rng, double seconds, double partialHz, double amp, int modes) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double[] f = new double[modes];
        double[] a = new double[modes];
        for (int k = 0; k < modes; k++) {
            f[k] = partialHz * (1.0 + 0.31 * k + 0.07 * rng.nextDouble());
            a[k] = 1.0 / (1.0 + k * 1.4);
        }
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 14.0);
            double s = 0;
            for (int k = 0; k < modes; k++)
                s += Math.sin(2 * Math.PI * f[k] * t) * a[k];
            double transientV = (i < n(0.004)) ? (rng.nextDouble() * 2 - 1) * 0.7 : 0;
            out[i] = clamp16((s / modes * 2.4 * env + transientV) * amp);
        }
        return out;
    }

    /** Splashing water: amplitude-modulated low-noise with bubbly chirps. */
    private static short[] waterChurn(Random rng, double seconds, double amp, int bubbles) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) len;
            double churn = 0.6 + 0.4 * Math.sin(2 * Math.PI * (7 + 5 * t) * t);
            double env = Math.pow(1 - t, 1.1) * (1 - Math.exp(-i / (RATE * 0.003)));
            double white = rng.nextDouble() * 2 - 1;
            lp += (1.0 - Math.exp(-2 * Math.PI * 700 / RATE)) * (white - lp);
            out[i] = clamp16(lp * churn * env * amp);
        }
        for (int b = 0; b < bubbles; b++) {
            int start = (int) (len * rng.nextDouble() * 0.7);
            double bfreq = 500 + 900 * rng.nextDouble();
            int blen = n(0.05);
            for (int i = 0; i + start < len && i < blen; i++) {
                double t = i / (double) RATE;
                double rise = 1.0 + 3.0 * i / (double) blen;
                out[start + i] = clamp16(out[start + i] * 0.6 + Math.sin(2 * Math.PI * bfreq * rise * t) * 0.35 * (1 - i / (double) blen));
            }
        }
        return out;
    }

    /** Body thud: sine drop + soft noise click. */
    private static short[] thud(Random rng, double seconds, double hz, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 22.0);
            double sweep = hz * (1.0 - 0.35 * t / seconds);
            double s = Math.sin(2 * Math.PI * sweep * t) * 1.4 * env;
            if (i < n(0.006)) s += (rng.nextDouble() * 2 - 1) * 0.5 * (1 - i / (double) Math.max(1, n(0.006)));
            out[i] = clamp16(s * amp);
        }
        return out;
    }

    /** Block break: a descending-band crunch. */
    private static short[] crunch(Random rng, double seconds) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) len;
            double cutoff = 2200 * (1.0 - 0.75 * t) + 180;
            double alpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoff / RATE);
            double env = Math.pow(1 - t, 0.9);
            double white = rng.nextDouble() * 2 - 1;
            lp += alpha * (white - lp);
            out[i] = clamp16(lp * env * 1.1);
        }
        return out;
    }

    /** Pure UI tick. */
    private static short[] tick(double hz, double seconds, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 90.0) * (1 - Math.exp(-t * 2000.0));
            out[i] = clamp16(Math.sin(2 * Math.PI * hz * t) * env * amp);
        }
        return out;
    }

    /** Swing whoosh: band-swept noise. */
    private static short[] whoosh(Random rng, double seconds, double hzStart, double hzEnd, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double bp = 0, lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) len;
            double hz = hzStart + (hzEnd - hzStart) * t;
            double alpha = 1.0 - Math.exp(-2.0 * Math.PI * hz / RATE);
            double white = rng.nextDouble() * 2 - 1;
            lp += alpha * (white - lp);
            bp += alpha * (lp - bp);
            double env = Math.sin(Math.PI * t);
            out[i] = clamp16(bp * env * 2.2 * amp);
        }
        return out;
    }

    /** Hit impact: punchy body + snap. */
    private static short[] impact(Random rng, double seconds, double hz, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 26.0);
            double body = Math.sin(2 * Math.PI * hz * (1.0 - 0.2 * t) * t) * 1.5 * env;
            double snap = 0;
            if (i < n(0.010)) {
                double white = rng.nextDouble() * 2 - 1;
                lp += (1.0 - Math.exp(-2 * Math.PI * 2600 / RATE)) * (white - lp);
                snap = lp * (1 - i / (double) Math.max(1, n(0.010))) * 0.9;
            }
            out[i] = clamp16((body + snap) * amp);
        }
        return out;
    }

    /** Parry clang: detuned metallic partials with a bright transient. */
    private static short[] clang(Random rng, double seconds) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double[] f = {2000, 3137, 4702, 6210};
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 9.0);
            double s = 0;
            for (int k = 0; k < f.length; k++)
                s += Math.sin(2 * Math.PI * f[k] * (1.0 + 0.002 * Math.sin(t * 33)) * t) / (1.0 + k * 1.1);
            double transientV = (i < n(0.005)) ? (rng.nextDouble() * 2 - 1) * 0.8 : 0;
            out[i] = clamp16((s * 1.5 * env + transientV) * 0.9);
        }
        return out;
    }

    /** Heavy slam: deep boom + rubble tail. */
    private static short[] slam(Random rng, double seconds) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double lp = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 5.5);
            double body = Math.sin(2 * Math.PI * (58 - 18 * t / seconds) * t) * 1.6 * env;
            double white = rng.nextDouble() * 2 - 1;
            lp += (1.0 - Math.exp(-2 * Math.PI * 340 / RATE)) * (white - lp);
            double rubble = lp * Math.pow(Math.max(0, 1 - t / seconds), 2.2) * 0.55;
            out[i] = clamp16((body + rubble) * 0.95);
        }
        return out;
    }

    /** Quest chime: A5 -> E6 two-note sparkle. */
    private static short[] chime(double seconds) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        int split = len / 2;
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            boolean second = i >= split;
            double f = second ? 1318.5 : 880.0;
            double localT = second ? (i - split) / (double) RATE : t;
            double env = Math.exp(-localT * 6.0) * (second ? 0.75 : 1.0);
            double s = Math.sin(2 * Math.PI * f * localT) + 0.35 * Math.sin(2 * Math.PI * f * 2 * localT);
            out[i] = clamp16(s * env * 0.55);
        }
        return out;
    }

    /** Structural creak: slow wobbling strain groan. */
    private static short[] creak(Random rng, double seconds, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double wobble = 1.0 + 0.02 * Math.sin(2 * Math.PI * 9 * t) * (rng.nextDouble() * 0.15 + 0.9);
            double f = 190 * wobble;
            double env = Math.min(1.0, i / (double) Math.max(1, n(0.02))) * Math.pow(1.0 - t / seconds, 0.6);
            // slow saw-ish waveform + stick-slip ticks
            double phase = (f * t) % 1.0;
            double saw = phase < 0.5 ? phase * 2 - 1 : 1 - (phase - 0.5) * 4;
            out[i] = clamp16(saw * env * 0.22 * amp);
        }
        return out;
    }

    /** Collapse rumble: long brown noise with a slow swell. */
    private static short[] rumble(Random rng, double seconds) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        double brown = 0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) len;
            double env = Math.sin(Math.PI * Math.min(1.0, t * 1.6)) * Math.pow(1 - t, 0.5);
            double white = rng.nextDouble() * 2 - 1;
            brown = (brown + 0.02 * white) / 1.02;
            out[i] = clamp16(brown * 9.0 * env * 0.8);
        }
        return out;
    }

    /** Stable machine hum (loopable). */
    private static short[] hum(double seconds, double amp) {
        int len = Math.max(1, n(seconds));
        short[] out = alloc(len);
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double s = Math.sin(2 * Math.PI * 98 * t) + 0.4 * Math.sin(2 * Math.PI * 196 * t)
                    + 0.18 * Math.sin(2 * Math.PI * 294 * t);
            out[i] = clamp16(s * amp * 0.5);
        }
        return out;
    }

    /** Deterministic fallback blip (unknown events are never silent). */
    private static short[] blip(int seed) {
        Random rng = new Random(seed);
        double f = 620 + (seed % 900);
        int len = n(0.080);
        short[] out = alloc(len);
        for (int i = 0; i < len; i++) {
            double t = i / (double) RATE;
            double env = Math.exp(-t * 34.0);
            out[i] = clamp16((Math.sin(2 * Math.PI * f * t) + (rng.nextDouble() * 2 - 1) * 0.15) * env * 0.5);
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static short[] concat(short[]... parts) {
        int len = 0;
        for (short[] p : parts) len += p.length;
        short[] out = alloc(len);
        int at = 0;
        for (short[] p : parts) { System.arraycopy(p, 0, out, at, p.length); at += p.length; }
        return out;
    }

    private static short clamp16(double v) {
        if (v > 1) v = 1; else if (v < -1) v = -1;
        return (short) Math.round(v * 32767);
    }
}
