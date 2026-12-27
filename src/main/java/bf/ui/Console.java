package bf.ui;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class Console {
   public boolean open;
   public final List<String> messages = new ArrayList<>();
   public Consumer<String> exec;
   private final StringBuilder input = new StringBuilder();
   /** R14 C2: full caret/selection/clipboard editing through the same
    *  KitText model the UiKit text fields use. */
   private bf.ui.kit.KitText edit = new bf.ui.kit.KitText(256, null, null);
   private final List<String> history = new ArrayList<>();
   private int histPos = -1;
   private List<String> suggestions = new ArrayList<>();
   private int suggestionSel = -1;
   private boolean inputValid;
   private com.mojang.brigadier.CommandDispatcher<Object> tree;
   private int viewOffset;

   public void toggle() {
      this.open = !this.open;
   }

   public void type(int var1) {
      // R14 C2: every input mutation goes through the KitText editor so the
      // caret, selection and undo state stay coherent with the text
      if (var1 == 8) {
         this.edit.key(259, 0, 0);
      } else if (var1 >= 32 && !Character.isISOControl(var1)) {
         this.edit.insert(var1); // UTF-8 safe: any printable codepoint
      }
      this.syncFromEditor();
   }

   /** R14 C2: keyboard editing chords (arrows/home/end + ctrl A/C/V/X/Z/Y).
    *  Returns true when the key was consumed; UP/DOWN/PAGE stay with the
    *  history + suggestion navigation in InputController. */
   public boolean key(int glfwKey, int mods) {
      switch (glfwKey) {
         case 259, 261, 262, 263, 268, 269, 65, 67, 86, 88, 90, 89 -> {
            this.edit.key(glfwKey, 0, mods);
            this.syncFromEditor();
            return true;
         }
         default -> {
            return false;
         }
      }
   }

   /** the host (InputController) injects the GLFW clipboard bridge. */
   public void attachClipboard(java.util.function.Supplier<String> get,
                               java.util.function.BiConsumer<String, String> set) {
      this.edit = new bf.ui.kit.KitText(256, get, set);
      this.edit.setText(this.input.toString());
   }

   /** caret index for the input-line render (C2 visual feedback). */
   public int caretIndex() {
      return this.edit.caret();
   }

   private void syncFromEditor() {
      String t = this.edit.text();
      this.input.setLength(0);
      this.input.append(t);
      this.viewOffset = 0;
      this.refreshSuggestions();
   }

   public void setText(String var1) {
      this.input.setLength(0);
      this.input.append(var1);
      this.edit.setText(var1);
      this.viewOffset = 0;
      this.refreshSuggestions();
   }

   com.mojang.brigadier.CommandDispatcher<Object> tree() {
      if (this.tree == null) {
         this.tree = BrigadierCommands.build();
      }

      return this.tree;
   }

   void refreshSuggestions() {
      this.suggestions = new ArrayList<>();
      this.suggestionSel = -1;
      this.inputValid = false;
      if (this.input.length() != 0 && this.input.charAt(0) == '/') {
         try {
            ParseResults var1 = this.tree().parse(this.input.substring(1), BrigadierCommands.SOURCE);
            // R36: caret-aware completion. The R14 pipeline always asked at
            // end-of-string, so a caret parked mid-line (arrow-key edit)
            // suggested tokens for the tail, not the token under the caret.
            // Brigadier's 2-arg form computes the suggestions AT the caret
            // (clamped to the line); end-of-string behaviour is unchanged.
            int caretInCmd = Math.clamp(this.edit.caret() - 1, 0, this.input.length() - 1);
            CompletableFuture var2 = this.tree().getCompletionSuggestions(var1, caretInCmd);
            Suggestions var3 = (Suggestions)var2.get();
            ArrayList var4 = new ArrayList();

            for (Suggestion var6 : var3.getList()) {
               var4.add(var6.getText());
            }

            this.suggestions = var4;
            this.inputValid = !var1.getReader().canRead() && var1.getExceptions().isEmpty();

            for (Object var12o : var1.getContext().getNodes()) {
               ParsedCommandNode var12 = (ParsedCommandNode)var12o;
               if (var12.getNode().getCommand() != null && this.inputValid) {
                  this.inputValid = true;
               }

               String var7 = var12.getNode().getName();
               if (this.inputValid && (var7.endsWith("_id") || var7.equals("id"))) {
                  ParsedArgument var8 = (ParsedArgument)var1.getContext().getArguments().get(var7);
                  if (var8 != null) {
                     String var9 = String.valueOf(var8.getResult());
                     if (!var9.isEmpty() && !BrigadierCommands.isKnownId(var9)) {
                        this.inputValid = false;
                     }
                  }
               }
            }
         } catch (Exception var10) {
            this.inputValid = false;
         }
      }
   }

   public List<String> suggestionWindow() {
      return this.suggestions;
   }

   public int suggestionSelected() {
      return this.suggestionSel;
   }

   public List<String> suggestionView(int var1) {
      if (!this.suggestions.isEmpty() && var1 > 0) {
         int var2 = 0;
         if (this.suggestionSel >= 0) {
            var2 = Math.clamp((long)(this.suggestionSel - var1 / 2), 0, Math.max(0, this.suggestions.size() - var1));
         }

         return this.suggestions.subList(var2, Math.min(this.suggestions.size(), var2 + var1));
      } else {
         return this.suggestions;
      }
   }

   public int suggestionViewSel(int var1) {
      if (this.suggestionSel >= 0 && !this.suggestions.isEmpty()) {
         int var2 = Math.clamp((long)(this.suggestionSel - var1 / 2), 0, Math.max(0, this.suggestions.size() - var1));
         return this.suggestionSel - var2;
      } else {
         return -1;
      }
   }

   public boolean inputValid() {
      return this.inputValid;
   }

   public void tab() {
      if (!this.suggestions.isEmpty()) {
         int var1 = this.suggestionSel >= 0 ? this.suggestionSel : 0;
         if (var1 < this.suggestions.size() - 1) {
            String var2 = this.input.toString();
            String var3 = this.suggestions.get(var1);
            if (var2.toLowerCase().endsWith(var3.toLowerCase())) {
               this.suggestionSel = var1 + 1;
               this.applySuggestion(this.suggestions.get(this.suggestionSel));
               return;
            }
         }

         this.suggestionSel = var1;
         this.applySuggestion(this.suggestions.get(Math.min(this.suggestionSel, this.suggestions.size() - 1)));
      }
   }

   private void applySuggestion(String var1) {
      // R39 (predict-next-word FIX): the old first-token branch dropped the
      // leading '/' on completion (input.setLength(0) when no space existed
      // yet), which killed the suggestion panel the moment TAB/ENTER applied
      // the first prediction ("no next-word prediction" - the user's exact
      // report); it also never synced the KitText editor, so the completion
      // visibly reverted on the next keystroke, and TAB cycling appended a
      // second token instead of replacing the one under the caret.
      String var2 = this.input.toString();
      int var3 = var2.lastIndexOf(32);
      boolean var4slash = var2.startsWith("/");
      int var4keep = var3 >= 0 ? var3 + 1 : (var4slash ? 1 : 0);
      String var5 = var2.substring(var4keep);
      if (var5.isEmpty() || var1.toLowerCase().startsWith(var5.toLowerCase())) {
         this.input.setLength(var4keep); // replace the token under the caret, keep '/'
         this.input.append(var1);
      } else if (!var2.endsWith(" ") && !var2.equals("/")) {
         this.input.append(' ').append(var1);
      } else {
         this.input.append(var1);
      }

      this.edit.setText(this.input.toString()); // R39: keep the KitText mirror in sync
      this.refreshSuggestions();
      if (this.suggestionSel < 0 || this.suggestionSel >= this.suggestions.size()) {
         this.suggestionSel = -1;
      }
   }

   public void up() {
      if (!this.suggestions.isEmpty()) {
         this.suggestionSel = this.suggestionSel <= 0 ? this.suggestions.size() - 1 : this.suggestionSel - 1;
      } else {
         this.histUp();
      }
   }

   public void down() {
      if (!this.suggestions.isEmpty()) {
         this.suggestionSel = this.suggestionSel >= 0 && this.suggestionSel < this.suggestions.size() - 1 ? this.suggestionSel + 1 : 0;
      } else {
         this.histDown();
      }
   }

   public void page(int var1) {
      if (!this.suggestions.isEmpty()) {
         int var2 = (this.suggestionSel < 0 ? 0 : this.suggestionSel) + var1 * 8;
         this.suggestionSel = Math.floorMod(var2, this.suggestions.size());
      } else {
         this.viewOffset += var1 * 6;
      }
   }

   public void scroll(int var1) {
      this.viewOffset += var1;
   }

   public int viewOffset() {
      return this.viewOffset;
   }

   public void resetView() {
      this.viewOffset = 0;
   }

   /** R39: returns true when this call COMPLETED a highlighted prediction
    * (the caller keeps the console open so the next-argument suggestions are
    * visible - "predict next word"); false when the line was dispatched or
    * empty (the caller closes). */
   public boolean submit() {
      if (this.suggestionSel >= 0 && !this.suggestions.isEmpty()) {
         int var1 = Math.min(this.suggestionSel, this.suggestions.size() - 1);
         String var2 = this.suggestions.get(var1);
         String var3 = this.input.toString();
         if (!var3.toLowerCase().endsWith(var2.toLowerCase())) {
            this.applySuggestion(var2);
            return true; // completed, not dispatched - keep the console open
         }
      }

      String var4 = this.input.toString();
      this.input.setLength(0);
      this.edit.setText(""); // R39: clear the editor too (the stale-resurrect bug)
      this.suggestions = new ArrayList<>();
      this.suggestionSel = -1;
      this.viewOffset = 0;
      if (!var4.isBlank()) {
         this.say("> " + var4);
         this.history.add(var4);
         if (this.history.size() > 64) {
            this.history.remove(0);
         }

         this.histPos = -1;
         if (this.exec != null) {
            this.exec.accept(var4);
         }
      }

      return false;
   }

   public void say(String var1) {
      for (String var5 : var1.split("\n")) {
         this.messages.add(var5);
      }

      while (this.messages.size() > 200) {
         this.messages.remove(0);
      }

      this.viewOffset = 0;
   }

   public void histUp() {
      if (!this.history.isEmpty()) {
         this.histPos = this.histPos < 0 ? this.history.size() - 1 : (this.histPos == 0 ? this.history.size() - 1 : this.histPos - 1);
         this.setText(this.history.get(this.histPos));
      }
   }

   public void histDown() {
      if (this.histPos >= 0) {
         this.histPos++;
         if (this.histPos >= this.history.size()) {
            this.histPos = 0;
         }

         this.setText(this.history.get(this.histPos));
      }
   }

   public String inputText() {
      return this.input.toString();
   }

   /** R36: the console footer readout (the prod doc's history counter). */
   public int historyDepth() {
      return this.history.size();
   }

   public void clear() {
      this.messages.clear();
   }
}
