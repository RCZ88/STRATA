package bf.ui;

/**
 * R36: the headless battery's read-only view of the suggestion tree.
 * BrigadierCommands is package-private by design (the console is its only
 * production consumer); this accessor gives bf.debug the same tree the
 * live console parses with, for the single-source census checks.
 */
public final class BrigadierAccessor {
   private final com.mojang.brigadier.CommandDispatcher<Object> tree;

   public BrigadierAccessor() {
      this.tree = BrigadierCommands.build();
   }

   public com.mojang.brigadier.CommandDispatcher<Object> tree() {
      return this.tree;
   }

   public static java.util.List<String> roots(com.mojang.brigadier.CommandDispatcher<Object> t) {
      return BrigadierCommands.rootCommands(t);
   }
}
