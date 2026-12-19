package bf.ui.a7;

/**
 * Distinct SHAPE language for the 6 canon statuses so NO status relies on hue alone.
 * Decomposes every glyph into basic primitives directly in HudCommandRing so both
 * GPU HUD backends and greyscale IoU shape tests evaluate identical geometry.
 */
public final class HudStatusGlyphs {

    // Canon 6 statuses (SHARED ENGINE CONTEXT)
    public static final int STATUS_WET       = 1 << 0; // pointed teardrop
    public static final int STATUS_BURNING   = 1 << 1; // 3-tongue jagged flame
    public static final int STATUS_SHOCKED   = 1 << 2; // diagonal Z lightning bolt
    public static final int STATUS_STAGGERED = 1 << 3; // sheared split-bracket fracture
    public static final int STATUS_GLOOMED   = 1 << 4; // thick barred shroud visor frame
    public static final int STATUS_DIMMED    = 1 << 5; // thin half-filled ring + 4 stub rays

    public static final int STATUS_COUNT = 6;

    // STRATA canon LUT survey accent colors (passed through CVD remapper before draw)
    public static final int COLOR_WET       = 0xFF66F0FF; // abyssal_teal
    public static final int COLOR_BURNING   = 0xFFFF6A1A; // thermal_slag_orange
    public static final int COLOR_SHOCKED   = 0xFFFFB830; // hv_arc_amber
    public static final int COLOR_STAGGERED = 0xFFC79A4B; // brushed_brass
    public static final int COLOR_GLOOMED   = 0xFF9B59D0; // lifted gloom_violet for contrast
    public static final int COLOR_DIMMED    = 0xFFC9D1D9; // titanium_silver

    public static final int[] ALL_BITS = new int[] {
        STATUS_WET, STATUS_BURNING, STATUS_SHOCKED,
        STATUS_STAGGERED, STATUS_GLOOMED, STATUS_DIMMED
    };

    public static final int[] ALL_COLORS = new int[] {
        COLOR_WET, COLOR_BURNING, COLOR_SHOCKED,
        COLOR_STAGGERED, COLOR_GLOOMED, COLOR_DIMMED
    };

    public static final String[] NAMES = new String[] {
        "Wet", "Burning", "Shocked", "Staggered", "Gloomed", "Dimmed"
    };

    private HudStatusGlyphs() {
    }

    public static void emitGlyph(
            HudCommandRing ring, HudAccessibility access,
            int statusBit, float cx, float cy, float size) {

        float h = size * 0.5f;
        float stroke = Math.max(0.002f, h * 0.16f);

        if (statusBit == STATUS_WET) {
            int c = access.mapColor(COLOR_WET);
            // Pointed teardrop: sharp upper apex + round lower bulb
            ring.pushTriFill(cx, cy - 0.88f * h, cx - 0.56f * h, cy + 0.08f * h, cx + 0.56f * h, cy + 0.08f * h, c);
            ring.pushCircleFill(cx, cy + 0.22f * h, 0.56f * h, c);
        } else if (statusBit == STATUS_BURNING) {
            int c = access.mapColor(COLOR_BURNING);
            // Triple-tongue flame silhouette: wide crown with 3 sharp peaks
            ring.pushTriFill(cx - 0.04f * h, cy - 0.94f * h, cx - 0.44f * h, cy + 0.62f * h, cx + 0.40f * h, cy + 0.62f * h, c);
            ring.pushTriFill(cx - 0.80f * h, cy - 0.34f * h, cx - 0.62f * h, cy + 0.68f * h, cx - 0.10f * h, cy + 0.68f * h, c);
            ring.pushTriFill(cx + 0.76f * h, cy - 0.50f * h, cx + 0.10f * h, cy + 0.68f * h, cx + 0.62f * h, cy + 0.68f * h, c);
            ring.pushRectFill(cx - 0.58f * h, cy + 0.48f * h, 1.16f * h, 0.30f * h, c);
        } else if (statusBit == STATUS_SHOCKED) {
            int c = access.mapColor(COLOR_SHOCKED);
            // Sharp diagonal Z-zigzag lightning bolt
            ring.pushTriFill(cx + 0.44f * h, cy - 0.92f * h, cx - 0.54f * h, cy + 0.06f * h, cx + 0.20f * h, cy + 0.06f * h, c);
            ring.pushTriFill(cx - 0.12f * h, cy - 0.06f * h, cx + 0.56f * h, cy - 0.06f * h, cx - 0.44f * h, cy + 0.92f * h, c);
        } else if (statusBit == STATUS_STAGGERED) {
            int c = access.mapColor(COLOR_STAGGERED);
            // Split poise-fracture brackets sheared vertically with hollow center gap
            ring.pushRectFill(cx - 0.88f * h, cy - 0.48f * h, 0.68f * h, 0.26f * h, c);
            ring.pushLine(cx - 0.84f * h, cy - 0.44f * h, cx - 0.84f * h, cy + 0.26f * h, stroke, c);
            ring.pushLine(cx - 0.22f * h, cy - 0.44f * h, cx - 0.44f * h, cy + 0.26f * h, stroke, c);

            ring.pushRectFill(cx + 0.20f * h, cy + 0.22f * h, 0.68f * h, 0.26f * h, c);
            ring.pushLine(cx + 0.84f * h, cy + 0.44f * h, cx + 0.84f * h, cy - 0.26f * h, stroke, c);
            ring.pushLine(cx + 0.22f * h, cy + 0.44f * h, cx + 0.44f * h, cy - 0.26f * h, stroke, c);
        } else if (statusBit == STATUS_GLOOMED) {
            int c = access.mapColor(COLOR_GLOOMED);
            // Thick barred visor frame enclosing closed horizontal slit
            ring.pushRectFill(cx - 0.84f * h, cy - 0.78f * h, 1.68f * h, 0.28f * h, c);
            ring.pushRectFill(cx - 0.84f * h, cy + 0.50f * h, 1.68f * h, 0.28f * h, c);
            ring.pushRectFill(cx - 0.84f * h, cy - 0.50f * h, 0.26f * h, 1.00f * h, c);
            ring.pushRectFill(cx + 0.58f * h, cy - 0.50f * h, 0.26f * h, 1.00f * h, c);
            ring.pushRectFill(cx - 0.40f * h, cy - 0.11f * h, 0.80f * h, 0.22f * h, c);
        } else if (statusBit == STATUS_DIMMED) {
            int c = access.mapColor(COLOR_DIMMED);
            // Thin sun ring, half-arc fill on left, 4 detached cardinal ray stubs
            float thin = Math.max(0.0018f, h * 0.13f);
            ring.pushCircleStroke(cx, cy, 0.40f * h, thin, c);
            ring.pushArcStroke(cx, cy, 0.22f * h, (float) Math.PI, (float) Math.PI, thin * 1.2f, c);
            ring.pushLine(cx, cy - 0.62f * h, cx, cy - 0.90f * h, thin, c);
            ring.pushLine(cx, cy + 0.62f * h, cx, cy + 0.90f * h, thin, c);
            ring.pushLine(cx - 0.62f * h, cy, cx - 0.90f * h, cy, thin, c);
            ring.pushLine(cx + 0.62f * h, cy, cx + 0.90f * h, cy, thin, c);
        }
    }
}
