package bf.ui.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * PHASE 2: the layout-driven UI stack. Every menu screen is a tree of
 * {@link FlexNode}s (column/row containers, text leaves with WORD-WRAPPING,
 * plates, spacers, scroll views) laid out by {@link FlexLayout} - NO screen
 * uses hardcoded pixel positions anymore. The SAME node tree produces both
 * the draw rects and the hit-test rects (unified coordinate space).
 *
 * Semantics implement the CSS-Flexbox subset Yoga (lwjgl-yoga) exposes:
 *  - flexDirection ROW/COLUMN, gap, padding;
 *  - justifyContent START/CENTER/END/BETWEEN;
 *  - alignItems START/CENTER/END/STRETCH;
 *  - grow factors for flexible children;
 *  - intrinsic (content) measurement with a measure pass BEFORE layout;
 *  - text nodes wrap greedily to the available width (same 6px/char metric
 *    Ui2D.textWidth uses, so tests and rendering agree exactly);
 *  - containers can request SCROLL clipping (the renderer wraps those in a
 *    GL scissor; the hit-tester offsets by the scroll).
 */
public final class FlexNode {

    public enum Dir { ROW, COLUMN }
    public enum Justify { START, CENTER, END, BETWEEN }
    public enum Align { START, CENTER, END, STRETCH }

    // ---------------------------------------------------------------- identity

    /** Stable id for hit-testing ("main.resume", "guide.topic.3"...). */
    public final String id;
    /** node kind: CONTAINER lays out children; TEXT is a measured leaf. */
    public final boolean text;
    /** Container direction (ignored for text). */
    public Dir dir = Dir.COLUMN;
    public Justify justify = Justify.START;
    public Align align = Align.START;
    /** Flex grow factor (0 = intrinsic size). */
    public float grow;
    /** Base size along the main axis (px) when grow == 0; <=0 = auto. */
    public float basis = -1;
    /** Cross-axis fixed size (<=0 = auto/stretch). */
    public float crossSize = -1;
    public float padLeft, padRight, padTop, padBottom;
    public float gap;
    /** TEXT payload (word-wrapped by the engine). */
    public String label = "";
    /** Text scale multiplier (char cell is 6x7 px at scale 1). */
    public float scale = 1f;
    /** WRAPPED lines after layout (measure output). */
    public final List<String> lines = new ArrayList<>();
    /** True when the renderer should scroll-clip this container. */
    public boolean scrollable;
    /** Scroll offset (px, content space; the owner UI advances it). */
    public float scrollY;
    /** PHASE 2 draw hint: "text" (default) / "button" / "panel" / "title" / "hint" / "key". */
    public String style = "text";
    /** Layout output: final rect in PARENT content space. */
    public float x, y, w, h;
    /** Layout output: intrinsic measured main-axis size. */
    public float measuredMain, measuredCross;
    /** PHASE 2 (axis fix): intrinsic CONTENT dimensions of a text leaf -
     *  the widest wrapped line (width) and the wrapped line count x line
     *  height (height). The PARENT maps these onto its main/cross axes (a
     *  ROW reads intrinsicW as its main size, a COLUMN reads intrinsicH). */
    public float intrinsicW, intrinsicH;

    public final List<FlexNode> children = new ArrayList<>();

    private FlexNode(String id, boolean text) {
        this.id = id == null ? "" : id;
        this.text = text;
    }

    // ---------------------------------------------------------------- builders

    public static FlexNode column(String id) {
        FlexNode n = new FlexNode(id, false);
        n.dir = Dir.COLUMN;
        return n;
    }

    public static FlexNode row(String id) {
        FlexNode n = new FlexNode(id, false);
        n.dir = Dir.ROW;
        return n;
    }

    public static FlexNode text(String id, String label, float scale) {
        FlexNode n = new FlexNode(id, true);
        n.label = label == null ? "" : label;
        n.scale = scale;
        return n;
    }

    public static FlexNode spacer(String id, float main) {
        FlexNode n = new FlexNode(id, false);
        n.basis = main;
        n.measuredMain = main;
        return n;
    }

    public FlexNode add(FlexNode child) {
        children.add(child);
        return this;
    }

    public FlexNode pad(float all) {
        padLeft = padRight = padTop = padBottom = all;
        return this;
    }

    public FlexNode pad(float x, float y) {
        padLeft = padRight = x;
        padTop = padBottom = y;
        return this;
    }

    public FlexNode gap(float g) {
        gap = g;
        return this;
    }

    public FlexNode setGrow(float g) {
        grow = g;
        return this;
    }

    public FlexNode basis(float b) {
        basis = b;
        return this;
    }

    public FlexNode cross(float c) {
        crossSize = c;
        return this;
    }

    public FlexNode center() {
        justify = Justify.CENTER;
        align = Align.CENTER;
        return this;
    }

    // ---------------------------------------------------------------- layout results

    /** Screen-space rect of this node (parent-relative chain resolved). */
    public float[] rect() { return new float[]{x, y, w, h}; }

    /** True when (px,py) lands inside this node's rect (screen space). */
    public boolean hits(float px, float py) {
        return px >= x && px <= x + w && py >= y && py <= y + h;
    }

    /** Depth-first hit search for the node with a non-empty id under (px,py). */
    public FlexNode hitTest(float px, float py) {
        for (int i = children.size() - 1; i >= 0; i--) {
            FlexNode hit = children.get(i).hitTest(px, py);
            if (hit != null) return hit;
        }
        if (!id.isEmpty() && hits(px, py)) return this;
        return null;
    }

    /** Content-space scroll-adjusted top edge (children clip below this). */
    public float contentTop() { return padTop; }
}
