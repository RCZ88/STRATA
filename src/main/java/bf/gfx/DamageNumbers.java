package bf.gfx;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Phase 4: diegetic melee damage readout ("Reclamation Rig visor
 * telemetry"). Every landed hit projects a crisp tabular numeral at the hit
 * position: voltage-amber numbers, larger + white impact flash for crits,
 * repeated hits on the same target stack into ONE cumulative tally that
 * counts up (1.5 s window, then it decays away) - weighty and readable, no
 * arcade spam.
 *
 * Pure UI pass: Hud renders these AFTER post at native resolution from the
 * world-space anchor projected through the live view-projection matrix.
 */
public final class DamageNumbers {

    private static final class Num {
        double x, y, z;        // world anchor
        float amount;           // cumulative tally
        int hits;
        boolean crit;
        double born;            // seconds
        double lastHit;
    }

    private final List<Num> live = new ArrayList<>();
    private double clock = 0;

    public void update(float dt) {
        clock += dt;
        double horizon = 1.6;
        live.removeIf(n -> clock - n.lastHit > horizon);
    }

    /** Register a hit at world (x,y,z). Same-target hits within the tally
     *  window merge into one counting number. */
    public void add(double x, double y, double z, float amount, boolean crit) {
        for (Num n : live) {
            if (Math.abs(n.x - x) < 2.0 && Math.abs(n.y - y) < 3.0 && Math.abs(n.z - z) < 2.0) {
                n.amount += amount;
                n.hits++;
                n.crit |= crit;
                n.lastHit = clock;
                return;
            }
        }
        Num n = new Num();
        n.x = x; n.y = y; n.z = z;
        n.amount = amount;
        n.hits = 1;
        n.crit = crit;
        n.born = n.lastHit = clock;
        live.add(n);
    }

    public boolean isEmpty() { return live.isEmpty(); }

    /** Renders through the shared Ui2D immediate-mode pipeline (called from
     *  Hud at native res AFTER post - text is never tonemapped or blurred). */
    public void render(Ui2D ui, Matrix4f vp, int width, int height, float uiScale) {
        if (live.isEmpty()) return;
        Vector4f clip = new Vector4f();
        for (Num n : live) {
            double age = clock - n.lastHit;
            float alpha = (float) (1.0 - Math.max(0.0, (age - 0.9)) / 0.7);
            if (alpha <= 0.05f) continue;
            clip.set((float) n.x, (float) n.y, (float) n.z, 1f).mul(vp);
            if (clip.w <= 0.001f) continue;                  // behind the camera
            float sx = (clip.x / clip.w * 0.5f + 0.5f) * width;
            float rise = (float) ((clock - n.born) * 26.0);  // slow, weighty drift up
            float sy = (1.0f - (clip.y / clip.w * 0.5f + 0.5f)) * height - rise;
            if (sx < -50 || sx > width + 50 || sy < -30 || sy > height + 30) continue;
            String text = formatAmount(n.amount);
            float sc = uiScale * (n.crit ? 1.35f : 1.0f);
            // visor tabular aesthetic: amber number, crits flash white on impact
            float impact = (float) Math.max(0.0, 1.0 - (clock - n.lastHit) / 0.18);
            float r = n.crit ? 1.0f : 1.0f, g = n.crit ? 0.86f : 0.68f, b = n.crit ? 0.55f : 0.19f;
            r = Math.min(1, r + impact * 0.2f); g = Math.min(1, g + impact * 0.3f);
            ui.textC(sx, sy, text, r, g, b, alpha, sc);
            if (n.hits > 1) {
                ui.textC(sx, sy + 12 * sc, "x" + n.hits, 0.85f, 0.85f, 0.9f, alpha * 0.8f, sc * 0.8f);
            }
        }
    }

    private static String formatAmount(float a) {
        if (a >= 100f) return String.valueOf((int) a);
        if (a == (int) a) return String.valueOf((int) a);
        return String.format("%.1f", a);
    }
}
