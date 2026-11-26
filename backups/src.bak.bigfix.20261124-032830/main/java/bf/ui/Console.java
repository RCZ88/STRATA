package bf.ui;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/** In-game command console. T or / opens, Enter runs, Esc closes, Up/Down history. */
public final class Console {
    public boolean open;
    public final StringBuilder text = new StringBuilder();
    public final ArrayDeque<String> messages = new ArrayDeque<>();
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private int histIdx = -1;
    public Consumer<String> exec;

    public void toggle() { open = !open; if (!open) text.setLength(0); }

    public void say(String s) {
        messages.addLast(s);
        while (messages.size() > 9) messages.pollFirst();
    }

    public void type(int cp) {
        if (cp == 8) { if (text.length() > 0) text.deleteCharAt(text.length() - 1); return; }
        if (cp == 13 || cp == 10) { submit(); return; }
        if (cp >= 32 && cp < 127 && text.length() < 96) text.append((char) cp);
    }

    public void submit() {
        String s = text.toString().trim();
        text.setLength(0);
        open = false;
        if (s.isEmpty()) return;
        history.addLast(s);
        histIdx = -1;
        say("> " + s);
        if (exec != null) exec.accept(s);
    }

    public void histUp() {
        if (history.isEmpty()) return;
        histIdx = histIdx < 0 ? history.size() - 1 : Math.max(0, histIdx - 1);
        text.setLength(0);
        text.append(history.toArray(new String[0])[histIdx]);
    }

    public void histDown() {
        if (history.isEmpty() || histIdx < 0) return;
        histIdx++;
        text.setLength(0);
        if (histIdx < history.size()) text.append(history.toArray(new String[0])[histIdx]);
        else histIdx = -1;
    }
}
