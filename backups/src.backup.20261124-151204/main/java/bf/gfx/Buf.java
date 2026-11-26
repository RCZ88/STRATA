package bf.gfx;

import java.util.Arrays;

/** Growable float buffer used by the mesher and HUD. */
public final class Buf {
    public float[] a = new float[4096];
    public int n = 0;

    public void add(float v) {
        if (n == a.length) a = Arrays.copyOf(a, a.length * 2);
        a[n++] = v;
    }
    public void reset() { n = 0; }
    public float[] trim() { return Arrays.copyOf(a, n); }
}