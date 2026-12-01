package bf.ui.layout;

import org.lwjgl.util.yoga.YGSize;
import org.lwjgl.util.yoga.Yoga;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * PHASE 2: the lwjgl-yoga (CSS Flexbox) BACKEND.
 *
 * The directive's UI stack is flexbox; when the lwjgl-yoga natives are on the
 * runtime (they are on the gradle classpath through build.gradle's
 * runtimeOnly natives line), this backend maps the {@link FlexNode} tree onto
 * real YogaNodes (YGMeasureFunc word-wrapping on text leaves), runs
 * YGNodeCalculateLayout and copies the results back into the FlexNodes. When
 * the natives are absent (bare `java -cp` runs, headless test JVMs without the
 * natives jar), {@link #available()} is false and {@link FlexLayout} keeps
 * driving its pure-Java reference engine - the pure engine also computes the
 * published layout-contract tests deterministically.
 */
public final class YogaBackend {

    private static volatile Boolean probed;
    private static volatile boolean available;
    /** True once a tree was laid out through yoga (boot log / /gpu style diagnostics). */
    public static int layoutsComputed;

    /** True when the yoga native library loaded. */
    public static boolean available() {
        if (probed == null) {
            synchronized (YogaBackend.class) {
                if (probed == null) {
                    try {
                        long n = Yoga.YGNodeNew();
                        Yoga.YGNodeFree(n);
                        available = true;
                    } catch (Throwable t) {
                        available = false;
                    }
                    probed = true;
                }
            }
        }
        return available;
    }

    /** Lays the FlexNode tree out through yoga; false when natives are absent. */
    public static boolean layout(FlexNode root, float vw, float vh) {
        if (root == null || !available()) return false;
        try {
            Map<FlexNode, Long> nodes = new IdentityHashMap<>();
            long yRoot = build(root, nodes);
            Yoga.YGNodeStyleSetWidth(yRoot, vw);
            Yoga.YGNodeStyleSetHeight(yRoot, vh);
            Yoga.YGNodeCalculateLayout(yRoot, Float.NaN, Float.NaN, Yoga.YGDirectionLTR);
            copyBack(root, yRoot, nodes, 0, 0);
            freeTree(yRoot, nodes);
            layoutsComputed++;
            return true;
        } catch (Throwable t) {
            // never let a native hiccup break the UI - the caller falls back
            return false;
        }
    }

    private static long build(FlexNode n, Map<FlexNode, Long> nodes) {
        long y = Yoga.YGNodeNew();
        nodes.put(n, y);
        if (n.dir == FlexNode.Dir.ROW) Yoga.YGNodeStyleSetFlexDirection(y, Yoga.YGFlexDirectionRow);
        else Yoga.YGNodeStyleSetFlexDirection(y, Yoga.YGFlexDirectionColumn);
        switch (n.justify) {
            case CENTER -> Yoga.YGNodeStyleSetJustifyContent(y, Yoga.YGJustifyCenter);
            case END -> Yoga.YGNodeStyleSetJustifyContent(y, Yoga.YGJustifyFlexEnd);
            case BETWEEN -> Yoga.YGNodeStyleSetJustifyContent(y, Yoga.YGJustifySpaceBetween);
            default -> { }
        }
        switch (n.align) {
            case CENTER -> Yoga.YGNodeStyleSetAlignItems(y, Yoga.YGAlignCenter);
            case END -> Yoga.YGNodeStyleSetAlignItems(y, Yoga.YGAlignFlexEnd);
            case STRETCH -> Yoga.YGNodeStyleSetAlignItems(y, Yoga.YGAlignStretch);
            default -> { }
        }
        if (n.grow > 0) Yoga.YGNodeStyleSetFlexGrow(y, n.grow);
        if (n.gap > 0) Yoga.YGNodeStyleSetGap(y, Yoga.YGGutterAll, n.gap);
        if (n.padLeft > 0 || n.padRight > 0 || n.padTop > 0 || n.padBottom > 0)
            Yoga.YGNodeStyleSetPadding(y, Yoga.YGEdgeLeft, n.padLeft);
        Yoga.YGNodeStyleSetPadding(y, Yoga.YGEdgeRight, n.padRight);
        Yoga.YGNodeStyleSetPadding(y, Yoga.YGEdgeTop, n.padTop);
        Yoga.YGNodeStyleSetPadding(y, Yoga.YGEdgeBottom, n.padBottom);
        if (n.basis > 0) Yoga.YGNodeStyleSetFlexBasis(y, n.basis);
        if (n.crossSize > 0) {
            if (n.dir == FlexNode.Dir.ROW) Yoga.YGNodeStyleSetHeight(y, n.crossSize);
            else Yoga.YGNodeStyleSetWidth(y, n.crossSize);
        }
        if (n.text) {
            // measured leaf: yoga asks for the wrapped text size (the callback
            // writes width/height into the provided YGSize struct)
            Yoga.YGNodeSetMeasureFunc(y, (node, w, wm, hh, hm, sz) -> {
                float availW = (w == w && w >= 0) ? w : 100f;   // NaN/undefined guard
                YGSize m = measureNode(n, availW);
                sz.set(m.width(), m.height());
            });
        } else {
            for (FlexNode c : n.children) {
                long yc = build(c, nodes);
                Yoga.YGNodeInsertChild(y, yc, Yoga.YGNodeGetChildCount(y));
            }
        }
        return y;
    }

    private static YGSize measureNode(FlexNode text, float availW) {
        // wrap + report the intrinsic size (same wrap math as the pure engine)
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        float inner = Math.max(8, availW - text.padLeft - text.padRight);
        FlexLayout.wrapText(text.label, inner, text.scale, out);
        float widest = 0;
        for (String s : out) widest = Math.max(widest, FlexLayout.width(s, text.scale));
        YGSize sz = YGSize.malloc();
        sz.set(text.crossSize > 0 ? text.crossSize : widest + text.padLeft + text.padRight,
                out.size() * FlexLayout.lineHeight(text.scale) + text.padTop + text.padBottom);
        return sz;
    }

    private static void copyBack(FlexNode n, long y, Map<FlexNode, Long> nodes, float ox, float oy) {
        n.x = ox + Yoga.YGNodeLayoutGetLeft(y);
        n.y = oy + Yoga.YGNodeLayoutGetTop(y);
        n.w = Yoga.YGNodeLayoutGetWidth(y);
        n.h = Yoga.YGNodeLayoutGetHeight(y);
        if (n.text) {
            n.lines.clear();
            FlexLayout.wrapText(n.label, Math.max(8, n.w - n.padLeft - n.padRight), n.scale, n.lines);
        }
        for (int i = 0; i < n.children.size(); i++) {
            FlexNode c = n.children.get(i);
            long yc = nodes.get(c);
            copyBack(c, yc, nodes, n.x, n.y);
        }
    }

    private static void freeTree(long y, Map<FlexNode, Long> nodes) {
        for (Long l : nodes.values()) if (l != y) Yoga.YGNodeFree(l);
        Yoga.YGNodeFree(y);
    }

    private YogaBackend() { }
}
