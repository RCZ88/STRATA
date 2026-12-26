package bf.ui;

import bf.entity.MobManager;
import bf.game.BlockRegistry;
import bf.game.Crafting;
import bf.game.EggRegistry;
import bf.game.RegionSectorState;
import bf.world.TemplateManager;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * R36 SINGLE SOURCE OF TRUTH for command suggestions.
 *
 * THE R36 ROOT CAUSE this file fixes: the suggestion tree and the executor
 * (CommandDispatcher.dispatch) were two disconnected, hand-maintained
 * registries - the tree knew 11 roots while the executor accepted ~62, so
 * every command that existed only in the dispatch switch ('/gamemode' being
 * the operator's report) parsed as an UNKNOWN root literal, Brigadier's
 * getCompletionSuggestions() returned an empty list and the panel never
 * showed next-word predictions.
 *
 * The tree now mirrors EVERY root the dispatcher accepts, with the
 * sub-argument vocabulary taken from the dispatch code itself (each entry
 * cites the dispatcher behaviour it mirrors). The dispatcher remains the
 * executor; this tree is the suggestion/validation schema.
 */
final class BrigadierCommands {
   static final Object SOURCE = new Object();

   private BrigadierCommands() {
   }

   static com.mojang.brigadier.CommandDispatcher<Object> build() {
      com.mojang.brigadier.CommandDispatcher<Object> d = new com.mojang.brigadier.CommandDispatcher<>();

      // ---- complex/positional commands (verbatim R22-R35 shapes) -----------
      // /spawn mob <mob_id> [count 1-64] [x y z] | /spawn boss <boss_id> [x y z]
      d.register(literal("spawn")
         .then(literal("mob")
            .then(arg("mob_id", () -> MobManager.mobIds())
               .executes(c -> 1)
               .then(RequiredArgumentBuilder.<Object, Integer>argument("count", IntegerArgumentType.integer(1, 64))
                  .executes(c -> 1).then(positionArgs()))
               .then(positionArgs())))
         .then(literal("boss").then(arg("boss_id", () -> MobManager.bossIds()).executes(c -> 1).then(positionArgs()))));
      // /place structure <id> [0|90|180|270] [x y z] | /place block <id> [x y z]
      d.register(literal("place")
         .then(literal("structure")
            .then(arg("structure_id", BrigadierCommands::structureIds)
               .executes(c -> 1)
               .then(arg("rotation", () -> List.of("0", "90", "180", "270")).executes(c -> 1).then(positionArgs()))
               .then(positionArgs())))
         .then(literal("block").then(arg("block_id", BrigadierCommands::blockIds).executes(c -> 1).then(positionArgs()))));
      // /give egg mob|boss|structure <id>  (the dispatcher's only give branch)
      d.register(literal("give")
         .then(literal("egg")
            .then(literal("mob").then(arg("id", () -> MobManager.mobIds()).executes(c -> 1)))
            .then(literal("boss").then(arg("id", () -> MobManager.bossIds()).executes(c -> 1)))
            .then(literal("structure").then(arg("id", BrigadierCommands::structureIds).executes(c -> 1)))));
      // /undo
      d.register(literal("undo").executes(c -> 1));
      // /boss locate [id] | /boss tp <id>
      d.register(literal("boss")
         .then(literal("locate").executes(c -> 1).then(arg("boss_id", () -> MobManager.bossIds()).executes(c -> 1)))
         .then(literal("tp").then(arg("boss_id", () -> MobManager.bossIds()).executes(c -> 1))));
      // /gpu info|default|power|performance
      d.register(literal("gpu")
         .then(literal("info").executes(c -> 1))
         .then(literal("default").executes(c -> 1))
         .then(literal("power").executes(c -> 1))
         .then(literal("performance").executes(c -> 1))
         .executes(c -> 1));
      // /perf overlay on|off | /perf dump
      d.register(literal("perf")
         .then(literal("overlay").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)))
         .then(literal("dump").executes(c -> 1))
         .executes(c -> 1));
      // /tp <x y z> | /tp stratum 1-5 | /tp region <id> | /tp landmark <id>
      d.register(literal("tp")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("x", IntegerArgumentType.integer())
            .then(RequiredArgumentBuilder.<Object, Integer>argument("y", IntegerArgumentType.integer())
               .then(RequiredArgumentBuilder.<Object, Integer>argument("z", IntegerArgumentType.integer()).executes(c -> 1))))
         .then(literal("stratum").then(arg("stratum", () -> List.of("1", "2", "3", "4", "5")).executes(c -> 1)))
         .then(literal("region").then(arg("region_id", BrigadierCommands::regionIds).executes(c -> 1)))
         .then(literal("landmark").then(arg("landmark_id", BrigadierCommands::landmarkIds).executes(c -> 1))));
      // /regions  (alias: /sectors)
      d.register(literal("regions").executes(c -> 1));
      d.register(literal("sectors").executes(c -> 1));

      // ---- R36: the full dispatcher mirror (was the missing-link set) ------
      d.register(literal("help").executes(c -> 1));
      d.register(literal("fix").then(literal("all").executes(c -> 1)).executes(c -> 1));
      d.register(literal("visor")
         .then(literal("off").executes(c -> 1)).then(literal("current").executes(c -> 1))
         .then(literal("stress").executes(c -> 1)).executes(c -> 1));
      d.register(literal("tone")
         .then(literal("neutral").executes(c -> 1)).then(literal("aces").executes(c -> 1))
         .then(literal("agx").executes(c -> 1)).then(literal("filmic").executes(c -> 1))
         .executes(c -> 1));
      d.register(literal("power").executes(c -> 1));
      d.register(literal("machine").executes(c -> 1));
      d.register(literal("stress").executes(c -> 1));
      d.register(literal("breaker").then(literal("reset").executes(c -> 1)).executes(c -> 1));
      // /ruin <id|list>
      d.register(literal("ruin").then(arg("ruin_id", BrigadierCommands::ruinIds).executes(c -> 1)).executes(c -> 1));
      // /stamp <id|list>  (landmark keys)
      d.register(literal("stamp").then(arg("structure_id", BrigadierCommands::structureIds).executes(c -> 1)).executes(c -> 1));
      // /spatial <key>
      d.register(literal("spatial").then(arg("key", BrigadierCommands::structureIds).executes(c -> 1)).executes(c -> 1));
      d.register(literal("errors").executes(c -> 1));
      // /nature | /nature mode <n>
      d.register(literal("nature").then(literal("mode")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("n", IntegerArgumentType.integer(0, 9))
            .suggests((c, b) -> suggest(b, List.of("0", "1", "2", "3"))).executes(x -> 1)).executes(c -> 1))
         .executes(c -> 1));
      // /locate <landmark_id>
      d.register(literal("locate").then(arg("landmark_id", BrigadierCommands::landmarkIds).executes(c -> 1)).executes(c -> 1));
      d.register(literal("preset")
         .then(literal("low").executes(c -> 1)).then(literal("medium").executes(c -> 1))
         .then(literal("high").executes(c -> 1)).then(literal("ultra").executes(c -> 1))
         .executes(c -> 1));
      d.register(literal("template").executes(c -> 1));
      d.register(literal("lantern").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)).executes(c -> 1));
      // /keybind [list] | /keybind <action> <KEY>
      d.register(literal("keybind")
         .then(literal("list").executes(c -> 1))
         .then(RequiredArgumentBuilder.<Object, String>argument("action", StringArgumentType.word())
            .suggests((c, b) -> suggest(b, keybindActions())).executes(c -> 1))
         .executes(c -> 1));
      d.register(literal("difficulty")
         .then(literal("calm").executes(c -> 1)).then(literal("peaceful").executes(c -> 1))
         .then(literal("easy").executes(c -> 1)).then(literal("normal").executes(c -> 1))
         .then(literal("harsh").executes(c -> 1)).then(literal("hard").executes(c -> 1))
         .then(literal("p").executes(c -> 1)).then(literal("e").executes(c -> 1))
         .then(literal("n").executes(c -> 1)).then(literal("h").executes(c -> 1))
         .executes(c -> 1));
      d.register(literal("sounddebug").executes(c -> 1));
      d.register(literal("creative").executes(c -> 1));
      // /fx <damage|stun|blind|gloom> <0..1>
      d.register(literal("fx")
         .then(literal("damage").executes(c -> 1)).then(literal("stun").executes(c -> 1))
         .then(literal("blind").executes(c -> 1)).then(literal("gloom").executes(c -> 1))
         .executes(c -> 1));
      // /craft <recipe_key>
      d.register(literal("craft").then(arg("recipe_key", BrigadierCommands::recipeKeys).executes(c -> 1)).executes(c -> 1));
      d.register(literal("tools").executes(c -> 1));
      // /canvas [palette <s>]
      d.register(literal("canvas").then(literal("palette")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("secs", IntegerArgumentType.integer(1, 600))
            .suggests((c, b) -> suggest(b, List.of("1", "5", "10", "30"))).executes(x -> 1)).executes(c -> 1))
         .executes(c -> 1));

      // ---- weather + time (verbatim accepted vocabularies) ----------------
      LiteralArgumentBuilder<Object> wx = literal("weather");
      for (String s : new String[]{"clear", "rain", "storm"}) {
         wx.then(literal(s)
            .executes(c -> 1)
            .then(RequiredArgumentBuilder.<Object, Integer>argument("minutes", IntegerArgumentType.integer(1, 720))
               .suggests((c, b) -> suggest(b, List.of("1", "5", "10", "30", "60"))).executes(x -> 1))
            .then(literal("forever").executes(c -> 1))
            .then(literal("hold").executes(c -> 1)));
      }
      wx.then(literal("cycle").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)));
      wx.then(literal("next").executes(c -> 1));
      wx.then(literal("status").executes(c -> 1));
      wx.executes(c -> 1);
      d.register(wx);

      LiteralArgumentBuilder<Object> ts = literal("time");
      for (String s : new String[]{"day", "dawn", "noon", "dusk", "night", "midnight",
          "freeze", "pause", "unfreeze", "resume", "status", "set", "add"}) {
         ts.then(literal(s).executes(c -> 1));
      }
      ts.then(literal("speed")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("mult", IntegerArgumentType.integer(1, 50))
            .suggests((c, b) -> suggest(b, List.of("1", "2", "5", "10", "20"))).executes(x -> 1))
         .executes(c -> 1));
      ts.executes(c -> 1);
      d.register(ts);

      d.register(literal("seed").executes(c -> 1));
      d.register(literal("fly").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)).executes(c -> 1));
      // THE operator report: '/gamemode ' must suggest survival|creative|s|c|0|1
      LiteralArgumentBuilder<Object> gm = literal("gamemode");
      for (String s : new String[]{"survival", "creative", "s", "c", "0", "1"}) {
         gm.then(literal(s).executes(c -> 1));
      }
      gm.executes(c -> 1);
      d.register(gm);
      LiteralArgumentBuilder<Object> gmA = literal("gm");
      for (String s : new String[]{"survival", "creative", "s", "c", "0", "1"}) {
         gmA.then(literal(s).executes(c -> 1));
      }
      gmA.executes(c -> 1);
      d.register(gmA);
      d.register(literal("clear").executes(c -> 1));

      // ---- graphics toggles (on|off unless noted) --------------------------
      d.register(literal("rt").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)).executes(c -> 1));
      d.register(literal("glass").then(literal("on").executes(c -> 1)).then(literal("off").executes(c -> 1)).executes(c -> 1));
      for (String t : new String[]{"csm", "taa", "gtao", "adapt", "ssr", "bloom", "fog",
          "denoise", "sharp", "darkout", "pom", "vsync"}) {
         LiteralArgumentBuilder<Object> b = literal(t);
         b.then(literal("on").executes(c -> 1));
         b.then(literal("off").executes(c -> 1));
         b.executes(c -> 1);
         d.register(b);
      }
      // /gi off|low|high (0|1|2 aliases)
      LiteralArgumentBuilder<Object> gi = literal("gi");
      for (String s : new String[]{"off", "low", "high", "0", "1", "2"}) {
         gi.then(literal(s).executes(c -> 1));
      }
      gi.executes(c -> 1);
      d.register(gi);
      // /scale <50|67|77|100>
      d.register(literal("scale")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("pct", IntegerArgumentType.integer(25, 100))
            .suggests((c, b) -> suggest(b, List.of("50", "67", "77", "100"))).executes(x -> 1))
         .executes(c -> 1));
      d.register(literal("save").executes(c -> 1));
      d.register(literal("load").executes(c -> 1));
      d.register(literal("autosave")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("seconds", IntegerArgumentType.integer(5, 3600))
            .suggests((c, b) -> suggest(b, List.of("30", "60", "120", "300"))).executes(x -> 1))
         .then(literal("off").executes(c -> 1))
         .executes(c -> 1));
      // /rd <2..32>
      d.register(literal("rd")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("chunks", IntegerArgumentType.integer(2, 32))
            .suggests((c, b) -> suggest(b, List.of("4", "8", "12", "16", "24"))).executes(x -> 1)));
      // /brightness <0.5..2.5>  |  /fov <55..110>
      d.register(literal("brightness")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("mult", IntegerArgumentType.integer(0, 3))
            .suggests((c, b) -> suggest(b, List.of("1", "1.5", "2"))).executes(x -> 1)));
      d.register(literal("fov")
         .then(RequiredArgumentBuilder.<Object, Integer>argument("deg", IntegerArgumentType.integer(55, 110))
            .suggests((c, b) -> suggest(b, List.of("70", "75", "90"))).executes(x -> 1)));
      d.register(literal("biome").executes(c -> 1));
      d.register(literal("heal").executes(c -> 1));
      d.register(literal("kill").executes(c -> 1));
      d.register(literal("mobs").executes(c -> 1));
      return d;
   }

   // ---------------------------------------------------------------- helpers
   private static LiteralArgumentBuilder<Object> literal(String name) {
      return LiteralArgumentBuilder.literal(name);
   }

   private static ArgumentBuilder<Object, ?> weatherState(String var0) {
      return literal(var0)
         .executes(var1x -> 1)
         .then(RequiredArgumentBuilder.<Object, Integer>argument("minutes", IntegerArgumentType.integer(1, 720))
            .suggests((var1x, var2) -> suggest(var2, List.of("1", "5", "10", "30", "60")))
            .executes(var1x -> 1))
         .then(literal("forever").executes(var1x -> 1));
   }

   private static ArgumentBuilder<Object, ?> arg(String var0, Supplier<List<String>> var1) {
      return RequiredArgumentBuilder.<Object, String>argument(var0, BrigadierCommands.ValidIdArgument.of(var1))
         .suggests((var1x, var2) -> suggest(var2, (List<String>)var1.get()));
   }

   private static ArgumentBuilder<Object, ?> positionArgs() {
      return RequiredArgumentBuilder.<Object, Integer>argument("x", IntegerArgumentType.integer())
         .then(RequiredArgumentBuilder.<Object, Integer>argument("y", IntegerArgumentType.integer())
            .then(RequiredArgumentBuilder.<Object, Integer>argument("z", IntegerArgumentType.integer()).executes(var0 -> 1)));
   }

   /** every root command the tree registers - the R36 dispatcher census key. */
   static List<String> rootCommands(com.mojang.brigadier.CommandDispatcher<Object> d) {
      ArrayList<String> out = new ArrayList<>();
      for (var node : d.getRoot().getChildren()) {
         out.add(node.getName());
      }
      return out;
   }

   static List<String> idListFor(String var0) {
      return switch (var0) {
         case "mob_id", "id" -> null;
         case "boss_id" -> MobManager.bossIds();
         case "structure_id" -> structureIds();
         case "block_id" -> blockIds();
         case "landmark_id" -> landmarkIds();
         case "region_id" -> regionIds();
         default -> null;
      };
   }

   static boolean isKnownId(String var0) {
      return MobManager.mobIds().contains(var0) || MobManager.bossIds().contains(var0) || structureIds().contains(var0) || blockIds().contains(var0);
   }

   private static CompletableFuture<Suggestions> suggest(SuggestionsBuilder var0, List<String> var1) {
      String var2 = var0.getRemaining().toLowerCase();
      for (String var4 : var1) {
         if (var4.toLowerCase().startsWith(var2)) {
            var0.suggest(var4);
         }
      }
      return var0.buildFuture();
   }

   static List<String> regionIds() {
      ArrayList<String> var0 = new ArrayList<>();
      try {
         for (RegionSectorState.Sector var2 : RegionSectorState.load().all()) {
            var0.add(var2.id.toLowerCase());
         }
      } catch (Exception var3) {
      }
      return var0;
   }

   static List<String> structureIds() {
      ArrayList<String> var0 = new ArrayList<>(EggRegistry.structureEggIds());
      try {
         for (TemplateManager.Template var2 : TemplateManager.get().all()) {
            var0.add(var2.key);
         }
      } catch (Exception var3) {
      }
      return var0;
   }

   static List<String> blockIds() {
      ArrayList<String> var0 = new ArrayList<>();
      for (BlockRegistry.Def var2 : BlockRegistry.get().all()) {
         var0.add(var2.key);
      }
      return var0;
   }

   static List<String> landmarkIds() {
      return Arrays.asList(EggRegistry.LANDMARK_KEYS);
   }

   static List<String> ruinIds() {
      // the ruin template bank lives on the world generator (no static lane),
      // so the suggestion vocabulary is the documented constant: list.
      return new ArrayList<>(List.of("list"));
   }

   static List<String> recipeKeys() {
      ArrayList<String> out = new ArrayList<>();
      try {
         for (Crafting.Recipe r : Crafting.all()) {
            out.add(r.outKey);
         }
      } catch (Throwable ignore) {
      }
      return out;
   }

   private static List<String> keybindActions() {
      ArrayList<String> out = new ArrayList<>();
      try {
         for (var e : bf.game.Keybinds.all().entrySet()) {
            if (!"scheme".equals(e.getKey())) {
               out.add(e.getKey().toLowerCase());
            }
         }
      } catch (Throwable ignore) {
      }
      out.add("list");
      return out;
   }

   static final class ValidIdArgument implements ArgumentType<String> {
      final Supplier<List<String>> ids;

      private ValidIdArgument(Supplier<List<String>> var1) {
         this.ids = var1;
      }

      static BrigadierCommands.ValidIdArgument of(Supplier<List<String>> var0) {
         return new BrigadierCommands.ValidIdArgument(var0);
      }

      public String parse(StringReader var1) {
         return var1.readUnquotedString();
      }

      public Collection<String> getExamples() {
         return Collections.emptyList();
      }

      List<String> values() {
         return this.ids.get();
      }
   }
}
