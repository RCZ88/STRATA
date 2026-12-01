package bf.ui;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.suggestion.Suggestions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * PHASE 4.1: the MINECRAFT-STYLE COMMAND CONSOLE (Mojang Brigadier).
 *
 * `/` or T opens it. As the player types, the live CONTEXT-AWARE AUTOCOMPLETE
 * window floats above the input bar (Brigadier parses the partial input and
 * suggests every legal next token - `/spawn ` suggests `mob`/`boss`, then the
 * valid ids, then count/position); TAB completes the top suggestion, UP/DOWN
 * walk the suggestion list (UP/DOWN walk the HISTORY only when the list is
 * empty or nothing matches), ENTER runs + closes, ESC closes, and every
 * result gets clear red/green feedback (green = executed, red = parse error
 * with the exact caret). The full legacy command catalog still runs through
 * {@link CommandDispatcher} - Brigadier owns the new Phase 4 surface and the
 * autocomplete for everything.
 */
public final class Console {
    public boolean open;
    public final List<String> messages = new ArrayList<>();
    public Consumer<String> exec;
    private final StringBuilder input = new StringBuilder();
    private final List<String> history = new ArrayList<>();
    private int histPos = -1;
    /** Suggestion window: live rows ("label  usage") computed from the parse. */
    private List<String> suggestions = new ArrayList<>();
    /** Selected suggestion row (-1 = none; TAB takes the selected row). */
    private int suggestionSel = -1;
    /** True when the current input parses to a complete, runnable command. */
    private boolean inputValid;
    /** The command tree (built lazily by BrigadierCommands on first open). */
    private CommandDispatcher<Object> tree;

    public void toggle() { open = !open; }

    // ---------------------------------------------------------------- input editing

    public void type(int cp) {
        if (cp == 8) {
            if (input.length() > 0) input.deleteCharAt(input.length() - 1);
        } else if (cp >= 32 && cp < 127) {
            input.appendCodePoint(cp);
        }
        refreshSuggestions();
    }

    /** Direct text injection (the `/` prefill + tests). */
    public void setText(String text) {
        input.setLength(0);
        input.append(text);
        refreshSuggestions();
    }

    // ---------------------------------------------------------------- Brigadier autocomplete

    /** Returns the live command tree (building it on first use). */
    CommandDispatcher<Object> tree() {
        if (tree == null) tree = BrigadierCommands.build();
        return tree;
    }

    /** Recomputes the suggestion window + validity from the current input. */
    void refreshSuggestions() {
        suggestions = new ArrayList<>();
        suggestionSel = -1;
        inputValid = false;
        if (input.length() == 0 || input.charAt(0) != '/') return;
        try {
            // Brigadier's standard pattern: parse the (possibly incomplete)
            // input and ask the tree for completion suggestions FROM the last
            // valid node - incomplete parses are exactly how "/place structure "
            // suggests the id list.
            ParseResults<Object> parse = tree().parse(input.substring(1), BrigadierCommands.SOURCE);
            CompletableFuture<Suggestions> fut = tree().getCompletionSuggestions(parse);
            Suggestions s = fut.get();
            List<String> opts = new ArrayList<>();
            for (var it : s.getList()) opts.add(it.getText());
            suggestions = opts;
            // green feedback when the parse consumed the WHOLE input, a node
            // in the chain carries an executor AND every id ARGUMENT value is
            // a known id (unknown ids turn the input red the moment they complete)
            inputValid = !parse.getReader().canRead() && parse.getExceptions().isEmpty();
            for (ParsedCommandNode<Object> n : parse.getContext().getNodes()) {
                if (n.getNode().getCommand() != null && inputValid) inputValid = true;
                String argName = n.getNode().getName();
                if (inputValid && (argName.endsWith("_id") || argName.equals("id"))) {
                    var pa = parse.getContext().getArguments().get(argName);
                    if (pa != null) {
                        String value = String.valueOf(pa.getResult());
                        if (!value.isEmpty() && !BrigadierCommands.isKnownId(value))
                            inputValid = false;
                    }
                }
            }
        } catch (Exception any) {
            inputValid = false;   // unexpected: neutral, suggestions stay empty
        }
    }

    /** Live suggestion rows for the popup (null-safe; empty = no popup). */
    public List<String> suggestionWindow() {
        return suggestions;
    }

    public int suggestionSelected() { return suggestionSel; }

    /** True when the current input parses cleanly to a runnable command. */
    public boolean inputValid() { return inputValid; }

    /** TAB: complete the selected (or the first) suggestion token - a partial
     *  last token is REPLACED by the completion (MC behavior). */
    public void tab() {
        if (suggestions.isEmpty()) return;
        int take = suggestionSel >= 0 ? suggestionSel : 0;
        String token = suggestions.get(Math.min(take, suggestions.size() - 1));
        String cur = input.toString();
        int lastSpace = cur.lastIndexOf(' ');
        String lastTok = lastSpace >= 0 ? cur.substring(lastSpace + 1) : cur.substring(cur.startsWith("/") ? 1 : 0);
        if (!lastTok.isEmpty() && token.toLowerCase().startsWith(lastTok.toLowerCase()) && !lastTok.startsWith("/")) {
            // replace the partial token with the full completion
            input.setLength(lastSpace + 1);
            input.append(token);
        } else if (cur.endsWith(" ") || cur.equals("/")) {
            input.append(token);
        } else {
            input.append(' ').append(token);
        }
        refreshSuggestions();
    }

    /** UP/DOWN: walk the suggestion list when one is open, else the history. */
    public void up() {
        if (!suggestions.isEmpty()) {
            suggestionSel = suggestionSel < 0 ? 0 : Math.max(0, suggestionSel - 1);
            return;
        }
        histUp();
    }

    public void down() {
        if (!suggestions.isEmpty()) {
            suggestionSel = suggestionSel < 0 ? 0
                    : Math.min(suggestions.size() - 1, suggestionSel + 1);
            return;
        }
        histDown();
    }

    // ---------------------------------------------------------------- submit

    public void submit() {
        String cmd = input.toString();
        input.setLength(0);
        suggestions = new ArrayList<>();
        suggestionSel = -1;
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
        setText(history.get(histPos));
    }

    public void histDown() {
        if (histPos < 0) return;
        histPos++;
        if (histPos >= history.size()) { histPos = -1; setText(""); return; }
        setText(history.get(histPos));
    }

    public String inputText() { return input.toString(); }

    public void clear() { messages.clear(); }
}
