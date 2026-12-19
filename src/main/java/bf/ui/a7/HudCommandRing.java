package bf.ui.a7;

/**
 * Zero-allocation primitive command ring for Layer 0 (HUD) of the 5-layer UI stack.
 * Coordinates are normalized screen space: (0,0) top-left, (1,1) bottom-right.
 * Polar convention across compass & damage arcs:
 *   angle = 0       -> top (12 o'clock / ahead)
 *   angle = +PI/2   -> right (3 o'clock / right)
 *   angle = PI      -> bottom (6 o'clock / behind)
 *   angle = -PI/2   -> left (9 o'clock / left)
 * All static text uses pre-cached String references (Law 7).
 */
public final class HudCommandRing {

    // Canon 5-layer UI stack
    public static final int LAYER_L0_HUD = 0;
    public static final int LAYER_L1_RADIAL = 1;
    public static final int LAYER_L2_WORKSPACE = 2;
    public static final int LAYER_L3_OVERLAY = 3;
    public static final int LAYER_L4_MODAL = 4;

    // Primitive opcodes
    public static final int CMD_LINE = 1;            // f0=x0, f1=y0, f2=x1, f3=y1, f4=stroke
    public static final int CMD_RECT_FILL = 2;       // f0=x, f1=y, f2=w, f3=h
    public static final int CMD_TRI_FILL = 3;        // f0=x0, f1=y0, f2=x1, f3=y1, f4=x2, f5=y2
    public static final int CMD_CIRCLE_FILL = 4;     // f0=cx, f1=cy, f2=r
    public static final int CMD_CIRCLE_STROKE = 5;   // f0=cx, f1=cy, f2=r, f3=stroke
    public static final int CMD_ARC_STROKE = 6;      // f0=cx, f1=cy, f2=r, f3=startRad, f4=sweepRad, f5=stroke
    public static final int CMD_VIGNETTE_FRAME = 7;  // f0=intensity01, f1=innerPad, f2=edgeWidth, auxInt=shapeKind
    public static final int CMD_DROPLET = 8;         // f0=cx, f1=cy, f2=rx, f3=ry, f4=alpha01
    public static final int CMD_RIPPLE_RING = 9;     // f0=cx, f1=cy, f2=r, f3=stroke, f4=alpha01
    public static final int CMD_TABULAR_CHAR = 10;   // f0=cx, f1=cy, f2=cellW, f3=cellH, auxInt=ascii
    public static final int CMD_STATIC_LABEL = 11;   // f0=cx, f1=cy, f2=scale, auxInt=labelId

    // CMD_VIGNETTE_FRAME shapeKind values (pressure is steel/violet bezel, NEVER red flash)
    public static final int VIGNETTE_PRESSURE_BEZEL = 0;
    public static final int VIGNETTE_HEARTBEAT = 1;
    public static final int VIGNETTE_BREATH_FOG = 2;

    // Cached static labels — zero String allocation in draw path
    public static final int LABEL_O2 = 0;
    public static final int LABEL_DEPTH = 1;
    public static final int LABEL_CURR = 2;
    public static final int LABEL_LIGHT_SAFE = 3;
    public static final int LABEL_LIGHT_GLOOM = 4;
    public static final int LABEL_LIGHT_MID = 5;
    public static final int LABEL_BARO = 6;

    public static final String[] STATIC_LABELS = new String[] {
        "O2",
        "DEPTH",
        "CURR",
        "LIT>=12",
        "GLOOM<=7",
        "LUX",
        "PRESS>20m"
    };

    public static final int DEFAULT_CAPACITY = 1024;

    public final int capacity;
    public final int[] opcode;
    public final int[] layer;
    public final int[] argb;
    public final int[] auxInt;
    public final float[] f0;
    public final float[] f1;
    public final float[] f2;
    public final float[] f3;
    public final float[] f4;
    public final float[] f5;

    public int count;
    public int droppedCount;
    public long dirtyMask;

    public HudCommandRing(int capacity) {
        int cap = Math.max(64, capacity);
        this.capacity = cap;
        this.opcode = new int[cap];
        this.layer = new int[cap];
        this.argb = new int[cap];
        this.auxInt = new int[cap];
        this.f0 = new float[cap];
        this.f1 = new float[cap];
        this.f2 = new float[cap];
        this.f3 = new float[cap];
        this.f4 = new float[cap];
        this.f5 = new float[cap];
    }

    public void reset(long frameDirtyMask) {
        this.count = 0;
        this.droppedCount = 0;
        this.dirtyMask = frameDirtyMask;
    }

    private int reserve(int op, int color, int aux) {
        if (count >= capacity) {
            droppedCount++;
            return -1;
        }
        int idx = count++;
        opcode[idx] = op;
        layer[idx] = LAYER_L0_HUD;
        argb[idx] = color;
        auxInt[idx] = aux;
        return idx;
    }

    public void pushLine(float x0, float y0, float x1, float y1, float stroke, int color) {
        int idx = reserve(CMD_LINE, color, 0);
        if (idx < 0) return;
        f0[idx] = x0; f1[idx] = y0; f2[idx] = x1; f3[idx] = y1; f4[idx] = stroke; f5[idx] = 0.0f;
    }

    public void pushRectFill(float x, float y, float w, float h, int color) {
        int idx = reserve(CMD_RECT_FILL, color, 0);
        if (idx < 0) return;
        f0[idx] = x; f1[idx] = y; f2[idx] = w; f3[idx] = h; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }

    public void pushTriFill(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        int idx = reserve(CMD_TRI_FILL, color, 0);
        if (idx < 0) return;
        f0[idx] = x0; f1[idx] = y0; f2[idx] = x1; f3[idx] = y1; f4[idx] = x2; f5[idx] = y2;
    }

    public void pushCircleFill(float cx, float cy, float r, int color) {
        int idx = reserve(CMD_CIRCLE_FILL, color, 0);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = r; f3[idx] = 0.0f; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }

    public void pushCircleStroke(float cx, float cy, float r, float stroke, int color) {
        int idx = reserve(CMD_CIRCLE_STROKE, color, 0);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = r; f3[idx] = stroke; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }

    public void pushArcStroke(float cx, float cy, float r, float startRad, float sweepRad, float stroke, int color) {
        int idx = reserve(CMD_ARC_STROKE, color, 0);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = r; f3[idx] = startRad; f4[idx] = sweepRad; f5[idx] = stroke;
    }

    public void pushVignetteFrame(int shapeKind, float intensity01, float innerPad, float edgeWidth, int color) {
        int idx = reserve(CMD_VIGNETTE_FRAME, color, shapeKind);
        if (idx < 0) return;
        f0[idx] = intensity01; f1[idx] = innerPad; f2[idx] = edgeWidth; f3[idx] = 0.0f; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }

    public void pushDroplet(float cx, float cy, float rx, float ry, float alpha01, int color) {
        int idx = reserve(CMD_DROPLET, color, 0);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = rx; f3[idx] = ry; f4[idx] = alpha01; f5[idx] = 0.0f;
    }

    public void pushRippleRing(float cx, float cy, float r, float stroke, float alpha01, int color) {
        int idx = reserve(CMD_RIPPLE_RING, color, 0);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = r; f3[idx] = stroke; f4[idx] = alpha01; f5[idx] = 0.0f;
    }

    public void pushTabularChar(float cx, float cy, float cellW, float cellH, int asciiCode, int color) {
        int idx = reserve(CMD_TABULAR_CHAR, color, asciiCode & 0x7F);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = cellW; f3[idx] = cellH; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }

    public void pushStaticLabel(float cx, float cy, float scale, int labelId, int color) {
        int safeId = (labelId >= 0 && labelId < STATIC_LABELS.length) ? labelId : 0;
        int idx = reserve(CMD_STATIC_LABEL, color, safeId);
        if (idx < 0) return;
        f0[idx] = cx; f1[idx] = cy; f2[idx] = scale; f3[idx] = 0.0f; f4[idx] = 0.0f; f5[idx] = 0.0f;
    }
}
