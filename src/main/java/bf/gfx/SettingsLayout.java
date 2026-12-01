package bf.gfx;

import java.util.ArrayList;
import java.util.List;

/**
 * PART 3 (Settings UI fix): PURE geometry for the tabbed settings panel - no
 * OpenGL, no GLFW, fully headless-testable. Every number the panel draws or
 * hit-tests with comes from here, so HeadlessTest can assert the layout
 * contract at 1280x720 / 1600x900 / 1920x1080 for every tab:
 *
 *  - panel = clamp(vw*0.74, 680, 980) x clamp(vh*0.80, 480, 720), centered;
 *  - two HARD columns inside the padded content box: the left 0..54% carries
 *    the title + WORD-WRAPPED description (never past contentLeft+leftColW),
 *    the right 54%+gap..100% carries the control, right-aligned to
 *    contentRight;
 *  - segmented buttons split the right column evenly:
 *    btnW = (rightColW - (n-1)*btnGap) / n - no hardcoded widths anywhere;
 *  - row height is dynamic: max(controlH, titleH + wrappedLines*lineH) +
 *    rowPadY, so long descriptions can never collide with the next row;
 *  - the scrolling viewport sits strictly between the tab header and the
 *    APPLY/RESET/BACK footer; the GL scissor rect (bottom-left origin) is
 *    precomputed here as {@link #scissorX..scissorH}.
 *
 * Fonts: the Ui2D cell font is 5x7 with 6px advance, so a string of n chars
 * at scale sc is exactly n*6*sc wide - the wrap math below uses that exact
 * metric (same one Ui2D.textWidth uses), keeping tests and rendering honest.
 */
public final class SettingsLayout {

    public static final float PAD_X = 24f, PAD_Y = 18f;
    public static final float GAP = 20f;            // column gap
    public static final float LEFT_COL_FRAC = 0.54f;
    public static final float TAB_H = 36f;           // tab header strip
    public static final float FOOTER_H = 46f;       // APPLY/RESET/BACK strip
    public static final float ROW_PAD_Y = 10f;      // extra breathing per row
    public static final float CTRL_H = 28f;         // control height (segment/pill/track)
    public static final float BTN_GAP = 8f;         // gap between segmented buttons
    public static final float SCROLLBAR_W = 10f;
    public static final float TITLE_SC = 0.78f;     // title text scale factor (x sc)
    public static final float DESC_SC = 0.66f;      // description text scale factor (x sc)
    public static final float LINE_H = 10f;          // per wrapped desc line

    // ---------------------------------------------------------------- panel + columns

    public final float vw, vh;
    public final float panelX, panelY, panelW, panelH;
    public final float contentLeft, contentTop, contentRight, contentBottom;
    public final float contentW;
    public final float leftColW;
    public final float rightColX, rightColW;
    /** Top of the tab header strip (screen y-down). */
    public final float tabY;
    /** Top of the footer strip (screen y-down). */
    public final float footerY;
    /** GL scissor rect for the scrolling viewport (bottom-left origin!). */
    public final float scissorX, scissorY, scissorW, scissorH;

    private SettingsLayout(float vw, float vh) {
        this.vw = vw; this.vh = vh;
        panelW = Math.clamp(vw * 0.74f, 680f, 980f);
        panelH = Math.clamp(vh * 0.80f, 480f, 720f);
        panelX = (vw - panelW) / 2f;
        panelY = (vh - panelH) / 2f;
        contentLeft = panelX + PAD_X;
        contentTop = panelY + PAD_Y;
        contentRight = panelX + panelW - PAD_X;
        contentBottom = panelY + panelH - PAD_Y;
        contentW = contentRight - contentLeft;
        leftColW = contentW * LEFT_COL_FRAC;
        rightColX = contentLeft + leftColW + GAP;
        rightColW = contentRight - rightColX;
        tabY = contentTop;
        footerY = contentBottom - FOOTER_H;
        // viewport: between the tab strip and the footer; GL y is measured from
        // the BOTTOM-left, so the clip's bottom edge = vh - footerY and its
        // height = footerY - (tabY + TAB_H).
        scissorX = panelX;
        scissorW = panelW;
        scissorH = footerY - (tabY + TAB_H);
        scissorY = vh - footerY;
    }

    public static SettingsLayout of(float vw, float vh) { return new SettingsLayout(vw, vh); }

    /** Top of the scrollable content area (below the tab strip). */
    public float viewportTop() { return tabY + TAB_H; }

    /** Bottom of the scrollable content area (top of the footer). */
    public float viewportBottom() { return footerY; }

    // ---------------------------------------------------------------- rows

    /** Control kinds the panel supports. INFO = label-only row; ACTION = one
     *  full-width button in the right column (PHASE 1.1 GPU panel). */
    public enum Kind { SEGMENT, TOGGLE, SLIDER, TEXT_APPLY, ACTION, INFO }

    /** One settings row's pure data - labels, options, current value. */
    public static final class Row {
        public final String title, desc, kind;
        public final String[] options;      // SEGMENT labels
        public final int selected;          // SEGMENT index
        public final boolean on;            // TOGGLE
        public final float sliderMin, sliderMax, sliderValue;   // SLIDER
        public final String valueText;       // SLIDER readout ("" = none)
        public final String text;            // TEXT_APPLY field content

        private Row(String title, String desc, String kind, String[] options, int selected,
                    boolean on, float sMin, float sMax, float sVal, String valueText, String text) {
            this.title = title; this.desc = desc; this.kind = kind; this.options = options;
            this.selected = selected; this.on = on;
            this.sliderMin = sMin; this.sliderMax = sMax; this.sliderValue = sVal;
            this.valueText = valueText; this.text = text;
        }

        public static Row segment(String t, String d, String[] opts, int sel) {
            return new Row(t, d, "SEGMENT", opts, sel, false, 0, 0, 0, "", "");
        }
        public static Row toggle(String t, String d, boolean on) {
            return new Row(t, d, "TOGGLE", null, 0, on, 0, 0, 0, "", "");
        }
        public static Row slider(String t, String d, float min, float max, float val, String readout) {
            return new Row(t, d, "SLIDER", null, 0, false, min, max, val, readout, "");
        }
        public static Row textApply(String t, String d, String text) {
            return new Row(t, d, "TEXT_APPLY", null, 0, false, 0, 0, 0, "", text);
        }
        /** PHASE 1.1: a single button (right column) - e.g. SAVE + RESTART GPU. */
        public static Row action(String t, String d) {
            return new Row(t, d, "ACTION", null, 0, false, 0, 0, 0, "", "");
        }
        /** PHASE 1.1: label-only row (diagnostics text - ACTIVE GPU). */
        public static Row info(String t, String d) {
            return new Row(t, d, "INFO", null, 0, false, 0, 0, 0, "", "");
        }
    }

    /** A row placed in the viewport: every rect the renderer draws and the
     *  click handler hit-tests, in CONTENT space (y grows downward from
     *  viewportTop() - subtract the scroll offset at draw/hit time). */
    public static final class RowLayout {
        public final Row row;
        public final float top, h;             // row rect in content space
        public final String[] descLines;       // wrapped description lines
        public final float[] segX;      // SEGMENT button x positions
        public final float segW;       // SEGMENT button rects (y shared)
        public final float segY, segH;
        public final float pillX, pillY, pillW, pillH;      // TOGGLE pill
        public final float trackX, trackY, trackW, trackH; // SLIDER track
        public final float knobX;                              // SLIDER knob left
        public final float valueX, valueY;                    // SLIDER readout
        public final float fieldX, fieldY, fieldW, fieldH;    // TEXT_APPLY input
        public final float applyX, applyY, applyW, applyH;     // TEXT_APPLY button

        RowLayout(Row r, float top, float h, String[] descLines, float[] segX, float segW,
                  float segY, float segH, float pillX, float pillY, float pillW, float pillH,
                  float trackX, float trackY, float trackW, float trackH, float knobX,
                  float valueX, float valueY, float fieldX, float fieldY, float fieldW, float fieldH,
                  float applyX, float applyY, float applyW, float applyH) {
            this.row = r; this.top = top; this.h = h; this.descLines = descLines;
            this.segX = segX; this.segW = segW; this.segY = segY; this.segH = segH;
            this.pillX = pillX; this.pillY = pillY; this.pillW = pillW; this.pillH = pillH;
            this.trackX = trackX; this.trackY = trackY; this.trackW = trackW; this.trackH = trackH;
            this.knobX = knobX; this.valueX = valueX; this.valueY = valueY;
            this.fieldX = fieldX; this.fieldY = fieldY; this.fieldW = fieldW; this.fieldH = fieldH;
            this.applyX = applyX; this.applyY = applyY; this.applyW = applyW; this.applyH = applyH;
        }
    }

    /**
     * Places the rows vertically from {@code startY} (content space), wrapping
     * descriptions to the left column. Pure function of (layout, rows, sc).
     */
    public static List<RowLayout> layoutRows(SettingsLayout L, List<Row> rows, float sc) {
        List<RowLayout> out = new ArrayList<>(rows.size());
        float y = 0f;   // content space; caller adds viewportTop() - scroll
        float titleH = LINE_H * sc;
        for (Row r : rows) {
            String[] descLines = wrap(r.desc, L.leftColW, DESC_SC * sc);
            float textH = titleH + descLines.length * LINE_H * sc;
            float h = Math.max(CTRL_H * sc, textH) + ROW_PAD_Y * sc;
            float ctrlY = y + (h - CTRL_H * sc) / 2f;   // vertically centered in the row

            float[] segX = null; float segW = 0, segY = 0, segH = 0;
            float pillX = 0, pillY = 0, pillW = 0, pillH = 0;
            float trackX = 0, trackY = 0, trackW = 0, trackH = 0, knobX = 0;
            float valueX = 0, valueY = 0;
            float fieldX = 0, fieldY = 0, fieldW = 0, fieldH = 0;
            float applyX = 0, applyY = 0, applyW = 0, applyH = 0;

            switch (Kind.valueOf(r.kind)) {
                case SEGMENT -> {
                    int n = r.options.length;
                    segW = (L.rightColW - (n - 1) * BTN_GAP * sc) / n;
                    segX = new float[n];
                    for (int i = 0; i < n; i++)
                        segX[i] = L.rightColX + i * (segW + BTN_GAP * sc);
                    segY = ctrlY; segH = CTRL_H * sc;
                }
                case TOGGLE -> {
                    pillW = 64f * sc; pillH = CTRL_H * sc;
                    pillX = L.contentRight - pillW;   // right-aligned to the panel edge
                    pillY = ctrlY;
                }
                case SLIDER -> {
                    float valueW = textW(r.valueText, 0.7f * sc) + 6 * sc;
                    trackW = L.rightColW - valueW - 8f * sc;
                    trackX = L.rightColX;
                    trackY = ctrlY + (CTRL_H * sc - 10f * sc) / 2f;
                    trackH = 10f * sc;
                    float frac = r.sliderMax > r.sliderMin
                            ? Math.clamp((r.sliderValue - r.sliderMin) / (r.sliderMax - r.sliderMin), 0, 1) : 0;
                    knobX = trackX + frac * Math.max(0, trackW - 14f * sc);
                    valueX = L.rightColX + trackW + 8f * sc;
                    valueY = ctrlY + 10f * sc;
                }
                case TEXT_APPLY -> {
                    applyW = Math.max(90f * sc, Math.min(140f * sc, L.rightColW * 0.38f));
                    fieldW = L.rightColW - applyW - BTN_GAP * sc;
                    fieldH = CTRL_H * sc;
                    fieldX = L.rightColX; fieldY = ctrlY;
                    applyX = L.rightColX + fieldW + BTN_GAP * sc;
                    applyY = ctrlY; applyH = CTRL_H * sc;
                }
                case ACTION -> {
                    pillW = Math.min(190f * sc, L.rightColW);
                    pillH = CTRL_H * sc;
                    pillX = L.contentRight - pillW;   // right-aligned button
                    pillY = ctrlY;
                }
                case INFO -> { /* label-only row: no control rect */ }
            }
            out.add(new RowLayout(r, y, h, descLines, segX, segW, segY, segH,
                    pillX, pillY, pillW, pillH, trackX, trackY, trackW, trackH, knobX,
                    valueX, valueY, fieldX, fieldY, fieldW, fieldH, applyX, applyY, applyW, applyH));
            y += h;
        }
        return out;
    }

    /** Total content height of the laid-out rows (scroll extent). */
    public static float contentHeight(List<RowLayout> rows) {
        float h = 0;
        for (RowLayout r : rows) h += r.h;
        return h;
    }

    // ---------------------------------------------------------------- text metrics (matches Ui2D exactly)

    /** n chars at 6px advance: the same metric Ui2D.textWidth uses. */
    public static int textW(String s, float sc) { return (int) (s.length() * 6 * sc); }

    /**
     * Greedy word wrap to {@code widthPx}. Pure; honors the exact 6*sc advance.
     * Words longer than the line are hard-split at character granularity.
     */
    public static String[] wrap(String text, float widthPx, float sc) {
        if (text == null || text.isEmpty()) return new String[0];
        List<String> lines = new ArrayList<>();
        for (String para : text.split("\\s+")) {
            if (para.isEmpty()) continue;
            int maxChars = Math.max(1, (int) (widthPx / (6f * sc)));
            // hard-split overlong words
            List<String> pieces = new ArrayList<>();
            if (para.length() <= maxChars) pieces.add(para);
            else for (int i = 0; i < para.length(); i += maxChars)
                pieces.add(para.substring(i, Math.min(para.length(), i + maxChars)));
            for (String piece : pieces) {
                boolean placed = false;
                if (!lines.isEmpty()) {
                    String last = lines.get(lines.size() - 1);
                    if (!last.isEmpty() && (last.length() + 1 + piece.length()) * 6f * sc <= widthPx) {
                        lines.set(lines.size() - 1, last + " " + piece);
                        placed = true;
                    }
                }
                if (!placed) lines.add(piece);
            }
        }
        return lines.toArray(new String[0]);
    }

    // ---------------------------------------------------------------- validation (used by HeadlessTest)

    /**
     * The layout contract, as one boolean: every control sits inside the right
     * column and inside the panel, every wrapped description line fits the
     * left column, no row overlaps another, and the panel is on screen.
     * Returns a human-readable violation on the first failure, null when OK.
     * {@code sc} is the SAME UI scale the renderer uses (so wrap/validate
     * agree with what lands on screen).
     */
    public static String validate(SettingsLayout L, float sc, List<RowLayout>... tabs) {
        if (L.panelX < 0 || L.panelY < 0 || L.panelX + L.panelW > L.vw + 0.5f
                || L.panelY + L.panelH > L.vh + 0.5f)
            return "panel " + (int) L.panelW + "x" + (int) L.panelH + " off-screen at "
                    + (int) L.vw + "x" + (int) L.vh;
        if (L.scissorH <= 0) return "scissor height " + L.scissorH + " <= 0";
        if (L.scissorY < -0.5f || L.scissorY + L.scissorH > L.vh + 0.5f)
            return "scissor exceeds viewport";
        for (List<RowLayout> rows : tabs) {
            float lastBottom = 0f;
            for (RowLayout r : rows) {
                String v = validateRow(L, r, lastBottom, sc);
                if (v != null) return v;
                lastBottom = r.top + r.h;
            }
        }
        return null;
    }

    private static String validateRow(SettingsLayout L, RowLayout r, float lastBottom, float sc) {
        String name = r.row.title;
        // left column: every wrapped line fits, measured at the same scale
        for (String line : r.descLines)
            if (line.length() * 6f * DESC_SC * sc > L.leftColW + 0.5f)
                return name + ": description line overflows left column (" + line + ")";
        if (r.row.title.length() * 6f * TITLE_SC * sc > L.leftColW + 0.5f)
            return name + ": title overflows left column";
        // vertical: rows stack without overlap
        if (r.top + 0.5f < lastBottom) return name + ": overlaps previous row";
        // right column controls
        switch (Kind.valueOf(r.row.kind)) {
            case SEGMENT -> {
                for (int i = 0; i < r.segX.length; i++)
                    if (r.segX[i] < L.rightColX - 0.5f || r.segX[i] + r.segW > L.contentRight + 0.5f)
                        return name + ": segment " + i + " escapes right column";
                for (int i = 1; i < r.segX.length; i++)
                    if (r.segX[i] < r.segX[i - 1] + r.segW - 0.5f)
                        return name + ": segments overlap";
            }
            case TOGGLE -> {
                if (r.pillX + r.pillW > L.contentRight + 0.5f) return name + ": pill past right edge";
                if (r.pillX < L.rightColX - 0.5f) return name + ": pill before right column";
            }
            case SLIDER -> {
                if (r.trackX + r.trackW > L.contentRight + 0.5f) return name + ": track past right edge";
                if (r.valueX + textW(r.row.valueText, 0.7f * sc) > L.contentRight + 0.5f)
                    return name + ": value readout past right edge";
                if (r.knobX < r.trackX - 0.5f || r.knobX + 14f * sc > r.trackX + r.trackW + 0.5f)
                    return name + ": knob escapes track";
            }
            case TEXT_APPLY -> {
                if (r.fieldX + r.fieldW + BTN_GAP * sc + r.applyW > L.contentRight + 0.5f)
                    return name + ": field+apply past right edge";
                if (r.fieldW < 40f) return name + ": field too narrow";
            }
            case ACTION -> {
                if (r.pillX + r.pillW > L.contentRight + 0.5f) return name + ": action button past right edge";
                if (r.pillX < L.rightColX - 0.5f) return name + ": action button before right column";
            }
            case INFO -> { /* label-only row: no control rect */ }
        }
        float ctrlY = switch (Kind.valueOf(r.row.kind)) {
            case SEGMENT -> r.segY;
            case TOGGLE -> r.pillY;
            case SLIDER -> r.trackY;
            case TEXT_APPLY -> r.fieldY;
            case ACTION -> r.pillY;
            case INFO -> r.top;
        };
        if (ctrlY < r.top - 0.5f || ctrlY > r.top + r.h + 0.5f)
            return name + ": control escapes its row vertically";
        return null;
    }
}
