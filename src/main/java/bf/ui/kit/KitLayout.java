package bf.ui.kit;

/**
 * R13/R14 UiKit LAYOUT - a deterministic pure-Java flexbox pass.
 *
 * Semantics (documented for authoring):
 *   - "basis" = fixed main-axis size (row -> width, column -> height);
 *   - "w"/"h" = absolute sizes, axis-independent (authoring-friendly);
 *   - grow    = share of the leftover main-axis space (fixed items first);
 *   - content-sized items use their measured content as the basis;
 *   - justify start|center|end|between; alignCross start|center|end|stretch;
 *   - "cols"  = slotgrid column count: children wrap row-major into a grid
 *     of uniform cells (inventory/codex lists stay pure JSON);
 *   - scroll-area children lay out at FULL content height; the host clips and
 *     offsets by scrollY (clamped to scrollMax = content - viewport);
 *   - layout runs on resize/scale/mutation only - hover tweens never relayout.
 */
public final class KitLayout {
    private final KitFont font;
    private final float uiScale;

    public KitLayout(KitFont font, float uiScale) {
        this.font = font;
        this.uiScale = uiScale;
    }

    private float px(float v) { return v * uiScale; }

    public void layout(KitElement root, int screenW, int screenH) {
        measure(root);
        root.x = 0;
        root.y = 0;
        root.w = screenW;
        root.h = screenH;
        placeChildren(root);
        // phase 2: grow-resolved widths are final -> wrap text, recompute
        // heights bottom-up, and place again (deterministic 2-pass flexbox)
        reflow(root, true);
        placeChildren(root);
        // the stage rect is LAW: children may overflow (clipped/scroll), but
        // the root itself always fills the screen exactly
        root.w = screenW;
        root.h = screenH;
        // phase 3: scroll containers learn their content extent (children were
        // placed with the scroll-area at its viewport height already)
        computeScroll(root);
    }

    /** content height of el's children (pre-clip, what scrollMax derives from). */
    private float contentHeight(KitElement el) {
        KitStyle s = el.style;
        float padT = px(s.padT), padB = px(s.padB);
        float bottom = padB;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            bottom = Math.max(bottom, c.y + c.h - el.y + padB);
        }
        return bottom;
    }

    private void computeScroll(KitElement el) {
        if ("scroll-area".equals(el.type)) {
            float content = contentHeight(el);
            el.scrollMax = Math.max(0, content - el.h);
            if (el.scrollY > el.scrollMax) el.scrollY = el.scrollMax;
            if (el.scrollY < 0) el.scrollY = 0;
        }
        for (KitElement c : el.children) computeScroll(c);
    }

    /** wraps text leaves at their final widths and re-measures container
     *  heights bottom-up so wrapped labels grow their rows.
     *  isRoot: the stage element NEVER re-grows (screen rect is law). */
    private float reflow(KitElement el, boolean isRoot) {
        if (!el.children.isEmpty() && !isGrid(el)) {
            boolean row = el.style.dir.equals("row");
            float sumMain = 0;
            float maxCross = 0;
            for (KitElement c : el.children) {
                if (!c.visible) continue;
                float m = reflow(c, false);
                sumMain += (row ? c.w : c.h) + px(el.style.gap);
                maxCross = Math.max(maxCross, row ? c.h : c.w);
            }
            if (!el.children.isEmpty()) sumMain -= px(el.style.gap);
            float padW = px(el.style.padL) + px(el.style.padR);
            float padH = px(el.style.padT) + px(el.style.padB);
            if (row) {
                if (el.style.h < 0) el.h = maxCross + padH;
            } else {
                if (el.style.h < 0 && el.style.basis < 0 && !isRoot) el.h = sumMain + padH;
            }
            return sumMain + padH;
        }
        if (isGrid(el)) {
            gridSize(el);
            return el.h;
        }
        // leaf: wrap text-bearing elements (textinput stays single-line).
        // STRATA-1.0.1 UI FIX (tab wrapping): tabs/buttons/chips are LABELS on
        // fixed chrome - they NEVER wrap (the F-key workspace tab captions
        // were breaking their trailing "]" onto a second line at 140% scale).
        // Their measured width is law; reflow does not re-wrap or re-grow them.
        String t = el.text == null ? "" : el.text;
        boolean nowrap = "tab".equals(el.type) || "button".equals(el.type) || "chip".equals(el.type);
        if (!t.isEmpty() && !nowrap && !"textinput".equals(el.type)) {
            wrapText(el, t);
            float lineH = font.lineHeight(px(el.style.fontSize));
            float need = el.lines.size() * lineH + px(el.style.padT) + px(el.style.padB);
            if (el.style.h < 0) el.h = need;
        }
        return el.style.dir.equals("row") ? el.w : el.h;
    }

    /** slotgrid/repeater-with-cols detection (uniform grid semantics). */
    private boolean isGrid(KitElement el) {
        return "slotgrid".equals(el.type) && el.style.cols > 0;
    }

    /** measures a uniform grid: cells = max child extent, rows = ceil(n/cols). */
    private void gridSize(KitElement el) {
        KitStyle s = el.style;
        float cellW = 0, cellH = 0;
        int visible = 0;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            visible++;
            cellW = Math.max(cellW, c.w);
            cellH = Math.max(cellH, c.h);
        }
        int cols = Math.max(1, s.cols);
        int rows = (visible + cols - 1) / cols;
        float padW = px(s.padL) + px(s.padR);
        float padH = px(s.padT) + px(s.padB);
        float w = cols * cellW + (cols - 1) * px(s.gap) + padW;
        float h = rows * cellH + (rows - 1) * px(s.gap) + padH;
        if (s.w >= 0) el.w = px(s.w);
        else if (s.basis >= 0 && s.dir.equals("row")) el.w = px(s.basis);
        else el.w = Math.max(w, px(120));
        if (s.h < 0) el.h = h;
        el.lines.clear();
    }

    /** greedy word-wrap into el.lines using the element's final width.
     *  CJK-aware: ideographs may break between any two characters (no space
     *  needed), matching localization expectations. */
    public void wrapText(KitElement el, String t) {
        el.lines.clear();
        float avail = el.w - px(el.style.padL) - px(el.style.padR);
        if (avail <= 4) {
            el.lines.add(t);
            return;
        }
        el.lines.ensureCapacity(4);
        int i = 0;
        StringBuilder line = new StringBuilder(64);
        while (i < t.length()) {
            // take the next token: one space, one breakable char (CJK), or a
            // run of non-break, non-space characters. NEVER a zero-length
            // token (the space case) - that looped forever.
            int start = i;
            char c0 = t.charAt(i);
            if (c0 == ' ' || isBreakable(c0)) {
                i++;
            } else {
                while (i < t.length() && !isBreakable(t.charAt(i)) && t.charAt(i) != ' ') i++;
            }
            String tok = t.substring(start, i);
            String candidate = line.isEmpty() ? tok : line + tok;
            // S2 NEATNESS: half-pixel grace absorbs measure/paint rounding
            // (px() quantization + uiScale jitter) - without it a label that
            // fits its own measured width exactly wraps its LAST character
            // ("...PACK / ]") on the next frame. Real overflows are >> 0.5px.
            if (textW(candidate, el.style) <= avail + 0.5F || line.isEmpty()) {
                line.append(tok);
            } else {
                el.lines.add(line.toString());
                line.setLength(0);
                line.append(tok);
            }
        }
        if (!line.isEmpty()) el.lines.add(line.toString());
        if (el.lines.isEmpty()) el.lines.add("");
    }

    /** can a line break BEFORE this char (CJK ideographs + kana + hangul). */
    static boolean isBreakable(char c) {
        return (c >= 0x2E80 && c <= 0x9FFF)   // CJK radicals..CJK unified
            || (c >= 0xAC00 && c <= 0xD7AF)   // hangul
            || (c >= 0xF900 && c <= 0xFAFF)   // compat ideographs
            || (c >= 0xFF00 && c <= 0xFF60);  // fullwidth forms
    }

    /** computes each element's content size (w/h). */
    private void measure(KitElement el) {
        KitStyle s = el.style;
        if (isGrid(el)) {
            for (KitElement c : el.children) if (c.visible) measure(c);
            gridSize(el);
            return;
        }
        boolean container = !el.children.isEmpty();
        if (container) {
            boolean row = s.dir.equals("row");
            float sumMain = 0;
            float maxCross = 0;
            for (KitElement c : el.children) {
                if (!c.visible) continue;
                measure(c);
                float mainSize = row ? c.w : c.h;
                float crossSize = row ? c.h : c.w;
                sumMain += mainSize + px(s.gap);
                maxCross = Math.max(maxCross, crossSize);
            }
            if (!el.children.isEmpty()) sumMain -= px(s.gap);
            float padW = px(s.padL) + px(s.padR);
            float padH = px(s.padT) + px(s.padB);
            float crossFixed = row ? px(s.h) : px(s.w); // authoring-friendly absolute
            if (row) {
                el.w = s.w >= 0 ? px(s.w) : (s.basis >= 0 ? px(s.basis) : sumMain) + padW;
                el.h = s.h >= 0 ? px(s.h) : Math.max(maxCross, crossFixed) + padH;
            } else {
                el.w = s.w >= 0 ? px(s.w) : Math.max(maxCross, crossFixed) + padW;
                el.h = s.h >= 0 ? px(s.h) : (s.basis >= 0 ? px(s.basis) : sumMain) + padH;
            }
            return;
        }
        // leaf: text-bearing controls and text
        String t = el.text == null ? "" : el.text;
        float fs = px(s.fontSize);
        float textW = t.isEmpty() ? 0 : textW(t, s) + px(s.padL) + px(s.padR);
        float lineH = font.lineHeight(fs) + px(s.padT) + px(s.padB);
        boolean plainText = "text".equals(el.type);
        if (plainText) {
            el.w = s.w >= 0 ? px(s.w) : (s.basis >= 0 ? px(s.basis) : textW);
            el.h = s.h >= 0 ? px(s.h) : lineH;
        } else if ("textinput".equals(el.type)) {
            String shown = !t.isEmpty() ? t : el.placeholder;
            float wShown = shown.isEmpty() ? 0 : textW(shown, s) + px(s.padL) + px(s.padR);
            el.w = s.w >= 0 ? px(s.w) : Math.max(120, wShown);
            el.h = s.h >= 0 ? px(s.h) : Math.max(28, lineH + 8);
        } else {
            // control (button/tab/toggle/slider/bar/slot/...): honor style w/h,
            // with the text extent as the minimum width for labeled controls
            float w = s.w >= 0 ? px(s.w) : (s.basis >= 0 ? px(s.basis) : Math.max(textW, px(s.padL) + px(s.padR)));
            float h = s.h >= 0 ? px(s.h) : (s.basis >= 0 && s.dir.equals("row") ? Math.max(textW, 20) : lineH);
            el.w = "toggle".equals(el.type) || "slider".equals(el.type) ? Math.max(w, px(48)) : w;
            // S2: the 56px slot floor applies only when the style does not pin
            // an explicit h (the 6x6 pack grid uses 52px cells to fit 720p).
            el.h = "slot".equals(el.type) && s.h < 0 ? Math.max(h, px(56)) : h;
        }
    }

    private float textW(String t, KitStyle st) {
        float w = font.advance(KitStyle.pageOf(st.fontWeight), t) * (px(st.fontSize) / KitFont.unit());
        if (st.letterSpacing > 0) w += px(st.letterSpacing) * Math.max(0, t.length() - 1);
        return w;
    }

    public float textWidth(KitElement el) {
        return textW(el.text == null ? "" : el.text, el.style);
    }

    /** distributes children inside el's rect (el.w/el.h are final). */
    private void placeChildren(KitElement el) {
        if (isGrid(el)) {
            placeGrid(el);
            return;
        }
        KitStyle s = el.style;
        float padL = px(s.padL), padR = px(s.padR), padT = px(s.padT), padB = px(s.padB);
        boolean row = s.dir.equals("row");
        float availMain = (row ? el.w : el.h) - (row ? padL + padR : padT + padB);

        // pass 1: assign each visible child a main size
        int visible = 0;
        for (KitElement c : el.children) {
            if (!c.visible) { c.w = 0; c.h = 0; continue; }
            visible++;
            float size;
            if (row) {
                size = c.style.w >= 0 ? px(c.style.w)
                    : c.style.basis >= 0 ? px(c.style.basis)
                    : (c.style.grow > 0 ? 0 : c.w);
            } else {
                size = c.style.h >= 0 ? px(c.style.h)
                    : c.style.basis >= 0 ? px(c.style.basis)
                    : (c.style.grow > 0 ? 0 : c.h);
            }
            if (row) c.w = size; else c.h = size;
        }
        float fixedTotal = 0;
        int growCount = 0;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            fixedTotal += row ? c.w : c.h;
            if (c.style.grow > 0) growCount++;
        }
        if (visible > 1) fixedTotal += px(s.gap) * (visible - 1);
        float slack = availMain - fixedTotal;
        // UI INTEGRATION HANDOFF (responsive law): when the content exceeds
        // the available main axis, a CSS-like SHRINK phase compresses the
        // children weighted by shrink * base size (shrink=0 pins a child at
        // its measured size - menus pin their headers and let a scroll-area
        // absorb the deficit) instead of overflowing the viewport and
        // clipping. Screens that fit are untouched (slack >= 0 skips this).
        if (slack < 0 && !"scroll-area".equals(el.type)) {
            // STRATA-1.0.1 UI FIX (recipe list collapse): scroll-area children
            // are EXEMPT from the shrink phase. The viewport height of a
            // scroll-area is a WINDOW, not a content box - compressing the
            // children to fit it collapsed every recipe row to ~0px and left
            // scrollMax = content - viewport at 0 (nothing to scroll). Content
            // keeps its FULL measured height here; computeScroll derives the
            // real scrollMax afterwards.
            float shrinkTotal = 0;
            for (KitElement c : el.children) {
                if (!c.visible || c.style.shrink <= 0) continue;
                shrinkTotal += c.style.shrink * (row ? c.w : c.h);
            }
            if (shrinkTotal > 0) {
                float excess = -slack;
                float absorbed = 0;
                for (KitElement c : el.children) {
                    if (!c.visible || c.style.shrink <= 0) continue;
                    float base = row ? c.w : c.h;
                    float cut = excess * (c.style.shrink * base) / shrinkTotal;
                    float newSize = Math.max(0, base - cut);
                    absorbed += base - newSize;
                    if (row) c.w = newSize; else c.h = newSize;
                }
                fixedTotal -= absorbed;
                slack = availMain - fixedTotal;
            }
        }
        float eachGrow = growCount > 0 ? slack / growCount : 0;
        float grown = 0;
        for (KitElement c : el.children) {
            if (!c.visible || c.style.grow <= 0) continue;
            float add = eachGrow * c.style.grow;
            // grow children also absorb a DEFICIT (a scroll-area shrinks to
            // the space that is actually available instead of overflowing);
            // clamped at 0 so a heavy deficit never inverts a size.
            if (row) c.w = Math.max(0, c.w + add); else c.h = Math.max(0, c.h + add);
            grown += add;
        }
        // justify distributes only what grow did NOT already consume
        float postSlack = Math.max(0, slack - grown);

        // justify
        float startOffset = switch (s.justify) {
            case "center" -> postSlack * 0.5F;
            case "end" -> postSlack;
            default -> 0;
        };
        float between = "between".equals(s.justify) && visible > 1
            ? postSlack / (visible - 1) : 0;

        // pass 2: place
        float main = (row ? padL : padT) + startOffset;
        int placed = 0;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            if (placed > 0) main += px(s.gap) + between;
            placed++;
            if (row) {
                c.x = el.x + main;
                // adaptive cross law: NO child may exceed the content box - a
                // fixed-size child wider/taller than its parent is clamped
                // (max-width semantics) instead of clipping at the viewport.
                float contentH = Math.max(0, el.h - padT - padB);
                if (c.h > contentH) c.h = contentH;
                switch (s.alignCross) {
                    case "center" -> c.y = el.y + padT + Math.max(0, el.h - padT - padB - c.h) * 0.5F;
                    case "end" -> c.y = el.y + el.h - padB - c.h;
                    case "stretch" -> { c.h = Math.max(0, el.h - padT - padB); c.y = el.y + padT; }
                    default -> c.y = el.y + padT;
                }
                main += c.w;
            } else {
                c.y = el.y + main;
                // CSS-like default: container children fill the column's
                // width unless they carry an explicit w/basis; leaf content
                // (text/controls) keeps its measured size.
                boolean container = !c.children.isEmpty();
                boolean explicitW = c.style.w >= 0 || c.style.basis >= 0;
                String align = s.alignCross;
                if ("start".equals(align) && container && !explicitW) align = "stretch";
                // S2 NEATNESS GUARD: a leaf WIDER than the column's content
                // box is clamped + re-wrapped - leaf text must never spill
                // past its parent panel (the "shouldn't overflow" law).
                float contentW = Math.max(0, el.w - padL - padR);
                // adaptive cross law: containers with an explicit w are
                // CLAMPED to the content box too (max-width semantics) - a
                // 940px panel at 140% UI scale on a 1280px viewport narrows
                // instead of pushing past the screen edge (handoff: use
                // adaptive logic rather than scaling to unreadability).
                if (container && c.w > contentW) c.w = contentW;
                if (!container && c.w > contentW) {
                    c.w = contentW;
                    // STRATA-1.0.1 UI FIX (tab wrapping): same never-wrap law as
                    // reflow() - a clamped tab/button/chip keeps its single line.
                    boolean nowrapClamp = "tab".equals(c.type) || "button".equals(c.type)
                        || "chip".equals(c.type);
                    if (!nowrapClamp && c.text != null && !c.text.isEmpty() && !"textinput".equals(c.type)) {
                        wrapText(c, c.text);
                        if (c.style.h < 0) {
                            float lh = font.lineHeight(px(c.style.fontSize));
                            c.h = c.lines.size() * lh + px(c.style.padT) + px(c.style.padB);
                        }
                    }
                }
                switch (align) {
                    case "center" -> c.x = el.x + padL + Math.max(0, el.w - padL - padR - c.w) * 0.5F;
                    case "end" -> c.x = el.x + el.w - padR - c.w;
                    case "stretch" -> { c.w = Math.max(0, el.w - padL - padR); c.x = el.x + padL; }
                    default -> c.x = el.x + padL;
                }
                main += c.h;
            }
            placeChildren(c);
        }
    }

    /** row-major placement for uniform grids (slotgrid + cols). */
    private void placeGrid(KitElement el) {
        KitStyle s = el.style;
        float padL = px(s.padL), padT = px(s.padT), padR = px(s.padR);
        int cols = Math.max(1, s.cols);
        float cellW = 0, cellH = 0;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            cellW = Math.max(cellW, c.w);
            cellH = Math.max(cellH, c.h);
        }
        if (cellW > 0 && cellH > 0) {
            // adaptive grid law: when the (possibly parent-clamped) grid box
            // is narrower than the authored cells, the cells shrink to fit
            // the available width (uniform k so slots stay square) instead of
            // overflowing right - the cargo grid stays readable at 140% UI
            // scale on a 1280px viewport.
            float avail = el.w - padL - padR;
            float fit = (avail - (cols - 1) * px(s.gap)) / cols;
            if (fit > 0 && cellW > fit) {
                float k = fit / cellW;
                cellW = fit;
                cellH = cellH * k;
            }
        }
        int col = 0, rowIdx = 0;
        for (KitElement c : el.children) {
            if (!c.visible) continue;
            c.w = cellW;
            c.h = cellH;
            c.x = el.x + padL + col * (cellW + px(s.gap));
            c.y = el.y + padT + rowIdx * (cellH + px(s.gap));
            placeChildren(c);
            if (++col == cols) {
                col = 0;
                rowIdx++;
            }
        }
        // grid width may exceed the authored container: never overflow right
        float right = padL + cols * cellW + (cols - 1) * px(s.gap) + padR;
        if (right > el.w) el.w = right;
    }
}
