package bf.ui;

import bf.entity.MobManager;
import bf.game.BlockRegistry;
import bf.game.EggRegistry;
import bf.game.RegionSectorState;
import bf.world.TemplateManager;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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

final class BrigadierCommands {
   static final Object SOURCE = new Object();

   private BrigadierCommands() {
   }

   static com.mojang.brigadier.CommandDispatcher<Object> build() {
      com.mojang.brigadier.CommandDispatcher var0 = new com.mojang.brigadier.CommandDispatcher();
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("spawn")
               .then(
                  LiteralArgumentBuilder.literal("mob")
                     .then(
                        arg("mob_id", () -> MobManager.mobIds())
                           .executes(var0x -> 1)
                           .then(
                              ((RequiredArgumentBuilder)RequiredArgumentBuilder.argument("count", IntegerArgumentType.integer(1, 64)).executes(var0x -> 1))
                                 .then(positionArgs())
                           )
                           .then(positionArgs())
                     )
               ))
            .then(LiteralArgumentBuilder.literal("boss").then(arg("boss_id", () -> MobManager.bossIds()).executes(var0x -> 1).then(positionArgs())))
      );
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("place")
               .then(
                  LiteralArgumentBuilder.literal("structure")
                     .then(
                        arg("structure_id", BrigadierCommands::structureIds)
                           .executes(var0x -> 1)
                           .then(arg("rotation", () -> List.of("0", "90", "180", "270")).executes(var0x -> 1).then(positionArgs()))
                           .then(positionArgs())
                     )
               ))
            .then(LiteralArgumentBuilder.literal("block").then(arg("block_id", BrigadierCommands::blockIds).executes(var0x -> 1).then(positionArgs())))
      );
      var0.register(
         (LiteralArgumentBuilder)LiteralArgumentBuilder.literal("give")
            .then(
               ((LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("egg")
                        .then(LiteralArgumentBuilder.literal("mob").then(arg("id", () -> MobManager.mobIds()).executes(var0x -> 1))))
                     .then(LiteralArgumentBuilder.literal("boss").then(arg("id", () -> MobManager.bossIds()).executes(var0x -> 1))))
                  .then(LiteralArgumentBuilder.literal("structure").then(arg("id", BrigadierCommands::structureIds).executes(var0x -> 1)))
            )
      );
      var0.register((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("undo").executes(var0x -> 1));
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("boss")
               .then(
                  ((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("locate").executes(var0x -> 1))
                     .then(arg("boss_id", () -> MobManager.bossIds()).executes(var0x -> 1))
               ))
            .then(LiteralArgumentBuilder.literal("tp").then(arg("boss_id", () -> MobManager.bossIds()).executes(var0x -> 1)))
      );
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal(
                           "gpu"
                        )
                        .then(LiteralArgumentBuilder.literal("info").executes(var0x -> 1)))
                     .then(LiteralArgumentBuilder.literal("default").executes(var0x -> 1)))
                  .then(LiteralArgumentBuilder.literal("power").executes(var0x -> 1)))
               .then(LiteralArgumentBuilder.literal("performance").executes(var0x -> 1)))
            .executes(var0x -> 1)
      );
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("perf")
               .then(
                  ((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("overlay").then(LiteralArgumentBuilder.literal("on").executes(var0x -> 1)))
                     .then(LiteralArgumentBuilder.literal("off").executes(var0x -> 1))
               ))
            .executes(var0x -> 1)
      );
      var0.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("tp")
                  .then(
                     RequiredArgumentBuilder.argument("x", IntegerArgumentType.integer())
                        .then(
                           RequiredArgumentBuilder.argument("y", IntegerArgumentType.integer())
                              .then(RequiredArgumentBuilder.argument("z", IntegerArgumentType.integer()).executes(var0x -> 1))
                        )
                  ))
               .then(LiteralArgumentBuilder.literal("stratum").then(arg("stratum", () -> List.of("1", "2", "3", "4", "5")).executes(var0x -> 1))))
            .then(LiteralArgumentBuilder.literal("region").then(arg("region_id", BrigadierCommands::regionIds).executes(var0x -> 1)))
            .then(LiteralArgumentBuilder.literal("landmark").then(arg("landmark_id", BrigadierCommands::landmarkIds).executes(var0x -> 1)))
      );
      var0.register((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("regions").executes(var0x -> 1));
      // v5.6.2: weather + time-cycle autocomplete
      LiteralArgumentBuilder<Object> varWx = LiteralArgumentBuilder.literal("weather");
      varWx.then(weatherState("clear"));
      varWx.then(weatherState("rain"));
      varWx.then(weatherState("storm"));
      varWx.then(
         LiteralArgumentBuilder.literal("cycle")
            .then(LiteralArgumentBuilder.literal("on").executes(var0x -> 1))
            .then(LiteralArgumentBuilder.literal("off").executes(var0x -> 1))
      );
      varWx.then(LiteralArgumentBuilder.literal("next").executes(var0x -> 1));
      varWx.then(LiteralArgumentBuilder.literal("status").executes(var0x -> 1));
      varWx.executes(var0x -> 1);
      var0.register(varWx);
      LiteralArgumentBuilder<Object> varTs = LiteralArgumentBuilder.literal("time");
      varTs.then(LiteralArgumentBuilder.literal("freeze").executes(var0x -> 1));
      varTs.then(LiteralArgumentBuilder.literal("unfreeze").executes(var0x -> 1));
      varTs.then(LiteralArgumentBuilder.literal("status").executes(var0x -> 1));
      varTs.then(
         LiteralArgumentBuilder.literal("speed")
            .then(
               RequiredArgumentBuilder.argument("mult", IntegerArgumentType.integer(1, 50))
                  .suggests((var0x, var1x) -> suggest(var1x, List.of("1", "2", "5", "10", "20")))
                  .executes(var0x -> 1)
            )
            .executes(var0x -> 1)
      );
      var0.register(varTs);
      return var0;
   }

   private static ArgumentBuilder<Object, ?> weatherState(String var0) {
      return LiteralArgumentBuilder.literal(var0)
         .executes(var1x -> 1)
         .then(
            RequiredArgumentBuilder.argument("minutes", IntegerArgumentType.integer(1, 720))
               .suggests((var1x, var2) -> suggest(var2, List.of("1", "5", "10", "30", "60")))
               .executes(var1x -> 1)
         )
         .then(LiteralArgumentBuilder.literal("forever").executes(var1x -> 1));
   }

   private static ArgumentBuilder<Object, ?> arg(String var0, Supplier<List<String>> var1) {
      return RequiredArgumentBuilder.argument(var0, BrigadierCommands.ValidIdArgument.of(var1))
         .suggests((var1x, var2) -> suggest(var2, (List<String>)var1.get()));
   }

   private static ArgumentBuilder<Object, ?> positionArgs() {
      return RequiredArgumentBuilder.argument("x", IntegerArgumentType.integer())
         .then(
            RequiredArgumentBuilder.argument("y", IntegerArgumentType.integer())
               .then(RequiredArgumentBuilder.argument("z", IntegerArgumentType.integer()).executes(var0 -> 1))
         );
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
      ArrayList var0 = new ArrayList();

      try {
         for (RegionSectorState.Sector var2 : RegionSectorState.load().all()) {
            var0.add(var2.id.toLowerCase());
         }
      } catch (Exception var3) {
      }

      return var0;
   }

   static List<String> structureIds() {
      ArrayList var0 = new ArrayList<>(EggRegistry.structureEggIds());

      try {
         for (TemplateManager.Template var2 : TemplateManager.get().all()) {
            var0.add(var2.key);
         }
      } catch (Exception var3) {
      }

      return var0;
   }

   static List<String> blockIds() {
      ArrayList var0 = new ArrayList();

      for (BlockRegistry.Def var2 : BlockRegistry.get().all()) {
         var0.add(var2.key);
      }

      return var0;
   }

   static List<String> landmarkIds() {
      return Arrays.asList(EggRegistry.LANDMARK_KEYS);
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
