package bf.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Chat/command console (T or /). */
public final class Console {
    public boolean open;
    public final List<String> messages = new ArrayList<>();
    public Consumer<String> exec;
    private final StringBuilder input = new StringBuilder();
    private final List<String> history = new ArrayList<>();
    private int histPos = -1;

    public void toggle() { open = !open; }

    public void type(int cp) {
        if (cp == 8) {
            if (input.length() > 0) input.deleteCharAt(input.length() - 1);
        } else if (cp >= 32 && cp < 127) {
            input.appendCodePoint(cp);
        }
    }

    public void submit() {
        String cmd = input.toString();
        input.setLength(0);
        if (cmd.isBlank()) return;
        say("> " + cmd);
        history.add(cmd);
        if (history.size() > 64) history.remove(0);
        histPos = -1;
        if (exec != null) exec.accept(cmd);
    }

    public void say(String s) {
        for (String line : s.split("\n")) messages.add(line);
        while (messages.size() > 80) messages.remove(0);
    }

    public void histUp() {
        if (history.isEmpty()) return;
        histPos = histPos < 0 ? history.size() - 1 : Math.max(0, histPos - 1);
        input.setLength(0);
        input.append(history.get(histPos));
    }

    public void histDown() {
        if (histPos < 0) return;
        histPos++;
        input.setLength(0);
        if (histPos >= history.size()) { histPos = -1; return; }
        input.append(history.get(histPos));
    }

    public String inputText() { return input.toString(); }

    public void clear() { messages.clear(); }
}
