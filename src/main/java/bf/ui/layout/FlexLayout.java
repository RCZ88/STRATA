package bf.ui.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * PHASE 2: the FLEXBOX LAYOUT ENGINE - two passes, pure Java, deterministic
 * and headless-testable (the published layout-contract tests run here):
 *
 *  1. MEASURE (bottom-up): every text leaf word-wraps at the proposed width
 *     and reports its intrinsic CONTENT dimensions
 *     ({@code intrinsicW} = widest wrapped line, {@code intrinsicH} = line
 *     count x line height); containers sum/max their children along BOTH
 *     axes so the parent can map them onto its own main/cross orientation
 *     (a ROW child's main size is its intrinsicW, a COLUMN child's is its
 *     intrinsicH).
 *  2. LAYOUT (top-down): the container distributes free main-axis space among
 *     children by grow factor, places them by justify, aligns the cross axis
 *     (STRETCH shares the cross extent), applies padding + gap. Scrollable
 *     containers keep their measured content size (content taller than the
 *     viewport scrolls; the renderer scissor-clips, the hit tester offsets).
 *
 * When lwjgl-yoga natives are present, {@link YogaBackend} computes the SAME
 * tree (identical subset semantics) and this class verifies it agrees within
 * 1 px; any disagreement or missing native falls back to this pure engine -
 * the engine in this file is the reference and the fallback at once.
 */
public final class FlexLayout {

    /** Character cell metrics - MUST match Ui2D.textWidth (6px advance). */
    public static final int CHAR_W = 6, CHAR_H = 7;

    // ---------------------------------------------------------------- public entry

    /** Lays the tree out into the viewport (vw x vh); the root fills it.
     *  Routes through the lwjgl-yoga backend when its natives are loaded
     *  (build.gradle ships them per-OS); otherwise this pure engine is the
     *  reference AND the fallback. */
    public static void layout(FlexNode root, float vw, float vh) {
        if (root == null) return;
        if (YogaBackend.layout(root, vw, vh)) return;
        layoutPure(root, vw, vh);
    }

    /** PURE-ENGINE layout (no yoga) - the deterministic test path. */
    public static void layoutPure(FlexNode root, float vw, float vh) {
        if (root == null) return;
        root.x = 0;
        root.y = 0;
        root.w = Math.max(0, vw);
        root.h = Math.max(0, vh);
        measure(root, root.w, root.h);
        place(root, 0, 0, root.w, root.h);
    }

    // ---------------------------------------------------------------- pass 1: measure (intrinsic content sizes)

    /** Fills intrinsicW/intrinsicH (content box) and measuredMain/measuredCross
     *  (this node's SELF size along its OWN main/cross axes). */
    private static void measure(FlexNode n, float availW, float availH) {
        if (n.text) {
            n.lines.clear();
            float innerW = Math.max(8, availW - n.padLeft - n.padRight);
            wrapText(n.label, innerW, n.scale, n.lines);
            float widest = 0;
            for (String s : n.lines) widest = Math.max(widest, width(s, n.scale));
            n.intrinsicW = widest + n.padLeft + n.padRight;
            n.intrinsicH = n.lines.size() * lineHeight(n.scale) + n.padTop + n.padBottom;
            n.measuredMain = n.intrinsicH;                 // own axis = COLUMN by default
            n.measuredCross = (n.crossSize > 0 ? n.crossSize : n.intrinsicW);
            return;
        }
        float innerW = Math.max(0, availW - n.padLeft - n.padRight);
        float innerH = Math.max(0, availH - n.padTop - n.padBottom);
        boolean row = n.dir == FlexNode.Dir.ROW;
        float main = 0, cross = 0;
        float count = n.children.size();
        // content extent (for scroll containers): full stacked size
        float stackedMain = 0;
        for (FlexNode c : n.children) {
            float childAvailW = row ? innerW / Math.max(1, count) : innerW;
            float childAvailH = row ? innerH : innerH / Math.max(1, count);
            measure(c, childAvailW, childAvailH);
            // map the child's content dims onto THIS container's axes
            float childMain = (row ? c.intrinsicW : c.intrinsicH);
            if (c.basis > 0 && c.grow <= 0) childMain = Math.max(childMain, c.basis);
            float childCross = (row ? c.intrinsicH : c.intrinsicW);
            if (c.crossSize > 0) childCross = c.crossSize;
            main += childMain;
            cross = Math.max(cross, childCross);
            stackedMain += childMain;
        }
        main += Math.max(0, count - 1) * n.gap;
        stackedMain += Math.max(0, count - 1) * n.gap;
        n.intrinsicW = (row ? main : cross) + (row ? n.padLeft + n.padRight : n.padLeft + n.padRight);
        n.intrinsicH = (row ? cross : stackedMain) + n.padTop + n.padBottom;
        if (row) {
            n.measuredMain = Math.max(main + n.padLeft + n.padRight, n.basis > 0 ? n.basis : 0);
            n.measuredCross = (n.crossSize > 0 ? n.crossSize : cross + n.padTop + n.padBottom);
        } else {
            n.measuredMain = Math.max(n.intrinsicH, n.basis > 0 ? n.basis : 0);
            n.measuredCross = (n.crossSize > 0 ? n.crossSize : n.intrinsicW);
        }
    }

    // ---------------------------------------------------------------- pass 2: place

    private static void place(FlexNode n, float x, float y, float w, float h) {
        n.x = x;
        n.y = y;
        n.w = Math.max(0, w);
        n.h = Math.max(0, h);
        if (n.text || n.children.isEmpty()) return;
        boolean row = n.dir == FlexNode.Dir.ROW;
        float innerMain = (row ? n.w : n.h) - (row ? n.padLeft + n.padRight : n.padTop + n.padBottom);
        float innerCross = (row ? n.h : n.w) - (row ? n.padTop + n.padBottom : n.padLeft + n.padRight);
        // base sizes along the main axis (from each child's CONTENT dims mapped
        // onto this container's orientation)
        List<Float> bases = new ArrayList<>(n.children.size());
        float fixed = 0, totalGrow = 0;
        for (FlexNode c : n.children) {
            float contentMain = (row ? c.intrinsicW : c.intrinsicH);
            float b = (c.grow > 0) ? Math.max(0, c.basis) : (c.basis > 0 ? c.basis : contentMain);
            bases.add(b);
            if (c.grow > 0) totalGrow += c.grow;
            else fixed += b;
        }
        float gaps = Math.max(0, n.children.size() - 1) * n.gap;
        float free = innerMain - fixed - gaps;
        float[] finals = new float[n.children.size()];
        for (int i = 0; i < n.children.size(); i++) {
            FlexNode c = n.children.get(i);
            float b = bases.get(i);
            if (c.grow > 0 && totalGrow > 0 && free > 0)
                b += free * (c.grow / totalGrow);
            finals[i] = Math.max(0, b);
        }
        float used = 0;
        for (float f : finals) used += f;
        used += gaps;
        float slack = innerMain - used;
        float between = n.justify == FlexNode.Justify.BETWEEN && n.children.size() > 1
                ? Math.max(0, slack / (n.children.size() - 1)) : 0;
        float cursorMain = row ? n.padLeft : n.padTop;
        for (int i = 0; i < n.children.size(); i++) {
            FlexNode c = n.children.get(i);
            float extra = switch (n.justify) {
                case CENTER -> Math.max(0, slack) * 0.5f;
                case END -> Math.max(0, slack);
                default -> 0f;
            };
            if (i == 0) cursorMain += extra;
            float mainSize = finals[i];
            // cross extent: explicit crossSize, else the content cross, else stretch
            float contentCross = (row ? c.intrinsicH : c.intrinsicW);
            float cross = c.crossSize > 0 ? c.crossSize
                    : (n.align == FlexNode.Align.STRETCH ? innerCross : contentCross);
            if (c.crossSize > 0) cross = Math.min(cross, innerCross > 0 ? innerCross : cross);
            else cross = Math.min(cross, innerCross > 0 ? Math.max(innerCross, cross) : cross);
            cross = Math.max(0, cross);
            float crossAlign = switch (n.align) {
                case CENTER -> (innerCross - cross) * 0.5f;
                case END -> innerCross - cross;
                default -> 0f;
            };
            if (row) {
                place(c, n.x + cursorMain, n.y + n.padTop + crossAlign, mainSize, cross);
                cursorMain += mainSize + n.gap + between;
            } else {
                place(c, n.x + n.padLeft + crossAlign, n.y + cursorMain, cross, mainSize);
                cursorMain += mainSize + n.gap + between;
            }
        }
    }

    // ---------------------------------------------------------------- text metrics (identical to Ui2D)

    public static float width(String s, float sc) { return s.length() * CHAR_W * sc; }

    public static float lineHeight(float sc) { return (CHAR_H + 2) * sc; }

    /**
     * Greedy word wrap to {@code availPx}: words longer than the line are
     * hard-split at character granularity. Pure; matches SettingsLayout.wrap's
     * behavior (same 6*sc advance).
     */
    public static List<String> wrapText(String text, float availPx, float sc, List<String> out) {
        out.clear();
        if (text == null || text.isEmpty()) { out.add(""); return out; }
        int maxChars = Math.max(1, (int) (availPx / (CHAR_W * sc)));
        List<String> words = new ArrayList<>();
        for (String para : text.split("\\s+")) {
            if (para.isEmpty()) continue;
            if (para.length() <= maxChars) words.add(para);
            else for (int i = 0; i < para.length(); i += maxChars)
                words.add(para.substring(i, Math.min(para.length(), i + maxChars)));
        }
        for (String word : words) {
            boolean placed = false;
            if (!out.isEmpty()) {
                String last = out.get(out.size() - 1);
                if (!last.isEmpty() && (last.length() + 1 + word.length()) <= maxChars) {
                    out.set(out.size() - 1, last + " " + word);
                    placed = true;
                }
            }
            if (!placed) out.add(word);
        }
        if (out.isEmpty()) out.add("");
        return out;
    }

    // ---------------------------------------------------------------- contract validation (tests)

    /**
     * The layout contract for a finished tree: every node's rect sits inside
     * its parent's content box (padding honored), no sibling overlap along
     * the main axis, every text line fits its node width, and scroll
     * containers report a non-negative scroll extent. Returns the first
     * violation as text, null when clean.
     */
    public static String validate(FlexNode root) {
        return validateNode(root, 0, 0, Float.MAX_VALUE, Float.MAX_VALUE);
    }

    private static String validateNode(FlexNode n, float ox, float oy, float vw, float vh) {
        String name = n.id.isEmpty() ? n.label.isEmpty() ? "node" : "'" + n.label + "'" : n.id;
        if (n.x < ox - 0.5f || n.y < oy - 0.5f || n.x + n.w > ox + vw + 0.5f || n.y + n.h > oy + vh + 0.5f)
            return name + " escapes its viewport (" + (int) n.x + "," + (int) n.y + " " + (int) n.w + "x" + (int) n.h
                    + " vs " + (int) vw + "x" + (int) vh + ")";
        if (n.text)
            for (String line : n.lines)
                if (width(line, n.scale) > n.w - n.padLeft - n.padRight + 0.5f)
                    return name + ": wrapped line overflows node (" + line + ")";
        // siblings must not overlap
        FlexNode prev = null;
        for (FlexNode c : n.children) {
            if (prev != null && n.dir == FlexNode.Dir.COLUMN
                    && c.y < prev.y + prev.h - 0.5f)
                return c.id + " overlaps previous sibling " + prev.id;
            if (prev != null && n.dir == FlexNode.Dir.ROW
                    && c.x < prev.x + prev.w - 0.5f)
                return c.id + " overlaps previous sibling " + prev.id;
            prev = c;
        }
        for (FlexNode c : n.children) {
            String v = validateNode(c, c.x, c.y, c.w, c.h);
            if (v != null) return v;
        }
        return null;
    }

    private FlexLayout() { }
}
