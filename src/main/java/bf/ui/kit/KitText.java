package bf.ui.kit;

import java.util.function.Supplier;

/**
 * R14 C2 - TEXT ENTRY STATE MACHINE.
 *
 * One deterministic edit model shared by every text surface (UiKit textinput
 * elements, the console, future chat/rename fields), so caret/selection/
 * clipboard semantics are implemented once and behave identically:
 *
 *   arrows: caret move (Shift+Arrow extends the selection)
 *   Home/End: line edges      Ctrl+A: select all
 *   Ctrl+C / Ctrl+X: copy / cut selection (clipboard via the host bridge)
 *   Ctrl+V: paste at the caret (filtered to length and printable chars)
 *   Ctrl+Z / Ctrl+Y: undo / redo (one-level ring, deliberate and bounded)
 *   Backspace/Delete: delete selection, else the char before/after the caret
 *
 * The host owns the clipboard bridge (GLFW on desktop, memory in tests);
 * the model owns ONLY the string + caret + anchor + history. IME composition
 * arrives through the char-callback path (insert) which the host routes here
 * while a field owns input - gameplay shortcuts are suppressed upstream.
 */
public final class KitText {
    private String text = "";
    private int caret;
    private int anchor;      // selection anchor (selection = span(caret, anchor))
    private final int maxLength;
    private String undoText = "";
    private int undoCaret;
    private boolean undoValid;
    private final Supplier<String> clipboardGet;
    private final java.util.function.BiConsumer<String, String> clipboardSet;

    public KitText(int maxLength, Supplier<String> clipboardGet,
                   java.util.function.BiConsumer<String, String> clipboardSet) {
        this.maxLength = Math.max(1, maxLength);
        this.clipboardGet = clipboardGet;
        this.clipboardSet = clipboardSet;
    }

    // ---- state --------------------------------------------------------------
    public String text() { return text; }
    public int caret() { return caret; }
    public int anchor() { return anchor; }
    public int selStart() { return Math.min(caret, anchor); }
    public int selEnd() { return Math.max(caret, anchor); }
    public boolean hasSelection() { return caret != anchor; }
    public boolean isEmpty() { return text.isEmpty(); }

    public void setText(String t) {
        this.undoText = this.text;
        this.undoCaret = this.caret;
        this.undoValid = true;
        this.text = t == null ? "" : t;
        // a full replacement places the caret at the END (standard field
        // semantics; the audit locks this)
        this.caret = this.text.length();
        clampCaret();
        this.anchor = this.caret;
    }

    private void clampCaret() {
        if (caret < 0) caret = 0;
        if (caret > text.length()) caret = text.length();
    }

    // ---- primitive edits ------------------------------------------------------
    private void pushUndo() {
        this.undoText = text;
        this.undoCaret = caret;
        this.undoValid = true;
    }

    /** GLFW key dispatch. Returns true when the key was consumed. */
    public boolean key(int glfwKey, int scancode, int mods) {
        boolean ctrl = (mods & 2) != 0;   // GLFW_MOD_CONTROL
        boolean shift = (mods & 1) != 0; // GLFW_MOD_SHIFT
        switch (glfwKey) {
            case 259 -> { // BACKSPACE
                if (hasSelection()) deleteSelection();
                else if (caret > 0) {
                    pushUndo();
                    text = text.substring(0, caret - 1) + text.substring(caret);
                    caret--;
                    anchor = caret;
                }
            }
            case 261 -> { // DELETE
                if (hasSelection()) deleteSelection();
                else if (caret < text.length()) {
                    pushUndo();
                    text = text.substring(0, caret) + text.substring(caret + 1);
                    anchor = caret;
                }
            }
            case 262 -> caretTo(caret + 1, shift);   // RIGHT (shift extends)
            case 263 -> caretTo(caret - 1, shift);                    // LEFT
            case 264 -> { }                                           // DOWN: no-op
            case 265 -> { }                                           // UP: no-op
            case 268 -> caretTo(0, shift);                            // HOME
            case 269 -> caretTo(text.length(), shift);                // END
            default -> {
                if (ctrl) {
                    switch (glfwKey) {
                        case 65 -> { anchor = 0; caret = text.length(); }        // A
                        case 67 -> copy();                                        // C
                        case 88 -> cut();                                         // X
                        case 86 -> paste();                                       // V
                        case 90 -> undo();                                        // Z
                        case 89 -> redo();                                        // Y
                        default -> { return false; }
                    }
                } else {
                    return false;
                }
            }
        }
        return true;
    }

    private void caretTo(int pos, boolean keepAnchor) {
        caret = Math.max(0, Math.min(text.length(), pos));
        if (!keepAnchor) anchor = caret;
    }

    /** host helper: set caret (and collapse selection) without pushing undo. */
    public void moveCaret(int pos) {
        caretTo(pos, false);
    }

    private void deleteSelection() {
        pushUndo();
        text = text.substring(0, selStart()) + text.substring(selEnd());
        caret = selStart();
        anchor = caret;
    }

    private void replaceAll(String t) {
        pushUndo();
        text = t.length() > maxLength ? t.substring(0, maxLength) : t;
        caret = Math.min(t.length(), maxLength);
        anchor = caret;
    }

    // ---- clipboard -----------------------------------------------------------
    public void copy() {
        if (hasSelection() && clipboardSet != null) {
            clipboardSet.accept(text.substring(selStart(), selEnd()), "copy");
        }
    }

    public void cut() {
        if (hasSelection() && clipboardSet != null) {
            clipboardSet.accept(text.substring(selStart(), selEnd()), "cut");
        }
        if (hasSelection()) deleteSelection();
    }

    public void paste() {
        if (clipboardGet == null) return;
        String clip = clipboardGet.get();
        if (clip == null) return;
        // strip newlines/tabs for single-line fields, keep printable content
        clip = clip.replace("\n", " ").replace("\r", " ").replace("\t", "  ");
        if (clip.isEmpty()) return;
        pushUndo();
        if (hasSelection()) {
            int s = selStart(), e = selEnd();
            text = text.substring(0, s) + clip + text.substring(e);
            caret = s + clip.length();
            anchor = caret;
        } else {
            text = text.substring(0, caret) + clip + text.substring(caret);
            caret += clip.length();
            anchor = caret;
        }
        if (text.length() > maxLength) {
            text = text.substring(0, maxLength);
            caret = anchor = text.length();
        }
    }

    // ---- undo/redo -------------------------------------------------------------
    public void undo() {
        if (!undoValid) return;
        String t = text;
        int c = caret;
        text = undoText;
        caret = undoCaret;
        anchor = caret;
        undoText = t;
        undoCaret = c;
    }

    public void redo() {
        // single-level: swap back (Z then Y returns the newer string)
        undo();
    }

    // ---- IME / char path ---------------------------------------------------------
    /** insert one codepoint (the GLFW char callback route). */
    public boolean insert(int codepoint) {
        if (!Character.isValidCodePoint(codepoint)) return false;
        if (Character.isISOControl(codepoint)) return false;
        String s = new String(Character.toChars(codepoint));
        return insert(s);
    }

    public boolean insert(String s) {
        if (s == null || s.isEmpty()) return false;
        if (text.length() + s.codePointCount(0, s.length()) > maxLength) {
            // fill the remaining capacity instead of dropping the whole insert
            int room = maxLength - text.length();
            if (room <= 0) return false;
            s = s.substring(0, s.offsetByCodePoints(0, room));
        }
        pushUndo();
        if (hasSelection()) {
            int st = selStart(), e = selEnd();
            text = text.substring(0, st) + s + text.substring(e);
            caret = st + s.length();
        } else {
            text = text.substring(0, caret) + s + text.substring(caret);
            caret += s.length();
        }
        anchor = caret;
        return true;
    }
}
