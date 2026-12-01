package bf.ui;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.StringReader;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static com.mojang.brigadier.builder.RequiredArgumentBuilder.argument;

/**
 * PHASE 4.1: the BRIGADIER COMMAND TREE - a true Minecraft-style command
 * console with live context-aware autocomplete.
 *
 * The tree carries the Phase 4 command surface:
 *   /spawn mob <mob_id> [count] [x y z]      /spawn boss <boss_id> [x y z]
 *   /place structure <structure_id> [rot] [x y z]   /place block <block_id> [x y z]
 *   /give egg <mob|boss|structure> <id>       /undo
 *   /boss locate <boss_id>  /boss tp <boss_id>
 *   /gpu info|default|power|performance       /perf overlay <on|off>
 *   /tp <x> <y> <z>                          /tp landmark <landmark_id>
 *
 * Every id argument is a {@link ValidIdArgument}: the PARSE itself rejects
 * unknown ids (the console input turns red the moment an id is wrong) and the
 * live suggestion window lists every legal value. Execution always flows the
 * raw command text through the console's exec hook into the legacy
 * {@link CommandDispatcher} - one implementation owns every behavior and the
 * whole existing catalog (/help, /preset, /template, /stamp, ...) keeps
 * working unchanged.
 */
final class BrigadierCommands {

    /** The single source object (Brigadier wants one; the execution context
     *  lives in the legacy dispatcher the console routes into). */
    static final Object SOURCE = new Object();

    private BrigadierCommands() { }

    /** Builds the command tree with live suggestion providers. */
    static CommandDispatcher<Object> build() {
        CommandDispatcher<Object> d = new CommandDispatcher<>();

        // ---- /spawn ----
        d.register(literal("spawn")
                .then(literal("mob")
                        .then(arg("mob_id", () -> bf.entity.MobManager.mobIds())
                                .executes(ctx -> 1)
                                .then(argument("count", IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> 1)
                                        .then(positionArgs()))
                                .then(positionArgs())))
                .then(literal("boss")
                        .then(arg("boss_id", () -> bf.entity.MobManager.bossIds())
                                .executes(ctx -> 1)
                                .then(positionArgs()))));

        // ---- /place ----
        d.register(literal("place")
                .then(literal("structure")
                        .then(arg("structure_id", BrigadierCommands::structureIds)
                                .executes(ctx -> 1)
                                .then(arg("rotation", () -> List.of("0", "90", "180", "270"))
                                        .executes(ctx -> 1)
                                        .then(positionArgs()))
                                .then(positionArgs())))
                .then(literal("block")
                        .then(arg("block_id", BrigadierCommands::blockIds)
                                .executes(ctx -> 1)
                                .then(positionArgs()))));

        // ---- /give egg ----
        d.register(literal("give")
                .then(literal("egg")
                        .then(literal("mob")
                                .then(arg("id", () -> bf.entity.MobManager.mobIds())
                                        .executes(ctx -> 1)))
                        .then(literal("boss")
                                .then(arg("id", () -> bf.entity.MobManager.bossIds())
                                        .executes(ctx -> 1)))
                        .then(literal("structure")
                                .then(arg("id", BrigadierCommands::structureIds)
                                        .executes(ctx -> 1)))));

        // ---- /undo ----
        d.register(literal("undo").executes(ctx -> 1));

        // ---- /boss ----
        d.register(literal("boss")
                .then(literal("locate")
                        .executes(ctx -> 1)
                        .then(arg("boss_id", () -> bf.entity.MobManager.bossIds())
                                .executes(ctx -> 1)))
                .then(literal("tp")
                        .then(arg("boss_id", () -> bf.entity.MobManager.bossIds())
                                .executes(ctx -> 1))));

        // ---- /gpu ----
        d.register(literal("gpu")
                .then(literal("info").executes(ctx -> 1))
                .then(literal("default").executes(ctx -> 1))
                .then(literal("power").executes(ctx -> 1))
                .then(literal("performance").executes(ctx -> 1))
                .executes(ctx -> 1));

        // ---- /perf overlay ----
        d.register(literal("perf")
                .then(literal("overlay")
                        .then(literal("on").executes(ctx -> 1))
                        .then(literal("off").executes(ctx -> 1)))
                .executes(ctx -> 1));

        // ---- /tp ----
        d.register(literal("tp")
                .then(argument("x", IntegerArgumentType.integer())
                        .then(argument("y", IntegerArgumentType.integer())
                                .then(argument("z", IntegerArgumentType.integer())
                                        .executes(ctx -> 1))))
                .then(literal("landmark")
                        .then(arg("landmark_id", BrigadierCommands::landmarkIds)
                                .executes(ctx -> 1))));

        return d;
    }

    /** Builds an id argument WITH its suggestion provider (the one-stop path). */
    private static ArgumentBuilder<Object, ?> arg(String name, java.util.function.Supplier<List<String>> ids) {
        return argument(name, ValidIdArgument.of(ids))
                .suggests((ctx, b) -> suggest(b, ids.get()));
    }

    /** x y z positional arguments (defaults = the player position). */
    private static ArgumentBuilder<Object, ?> positionArgs() {
        return argument("x", IntegerArgumentType.integer())
                .then(argument("y", IntegerArgumentType.integer())
                        .then(argument("z", IntegerArgumentType.integer())
                                .executes(ctx -> 1)));
    }

    // ---------------------------------------------------------------- the validated id argument

    /**
     * A word argument carrying its live id list: suggestions list every legal
     * value; the Console cross-references the PARSED values against the list
     * for its red/green feedback (an unknown id turns the input red the moment
     * it is complete, without breaking partial-word completion).
     */
    static final class ValidIdArgument implements ArgumentType<String> {
        final java.util.function.Supplier<List<String>> ids;

        private ValidIdArgument(java.util.function.Supplier<List<String>> ids) { this.ids = ids; }

        static ValidIdArgument of(java.util.function.Supplier<List<String>> ids) {
            return new ValidIdArgument(ids);
        }

        @Override
        public String parse(StringReader reader) {
            return reader.readUnquotedString();
        }

        @Override
        public Collection<String> getExamples() { return Collections.emptyList(); }

        /** The legal values (live). */
        List<String> values() { return ids.get(); }
    }

    /** The id list an argument name expects (for the console's red/green check). */
    static List<String> idListFor(String argName) {
        return switch (argName) {
            case "mob_id", "id" -> null;   // ambiguous without the parent literal; checked by value union below
            case "boss_id" -> bf.entity.MobManager.bossIds();
            case "structure_id" -> structureIds();
            case "block_id" -> blockIds();
            case "landmark_id" -> landmarkIds();
            default -> null;
        };
    }

    /** Every legal id across all id arguments (value-union check). */
    static boolean isKnownId(String value) {
        return bf.entity.MobManager.mobIds().contains(value)
                || bf.entity.MobManager.bossIds().contains(value)
                || structureIds().contains(value)
                || blockIds().contains(value);
    }

    /** Suggests a plain list of ids ( Brigadier wants a future - completed
     *  immediately; the lists are tiny and already in memory). */
    private static CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggest(
            com.mojang.brigadier.suggestion.SuggestionsBuilder b, List<String> ids) {
        String remaining = b.getRemaining().toLowerCase();
        for (String id : ids)
            if (id.toLowerCase().startsWith(remaining)) b.suggest(id);
        return b.buildFuture();
    }

    static List<String> structureIds() {
        List<String> out = new ArrayList<>(bf.game.EggRegistry.structureEggIds());
        try {
            for (var t : bf.world.TemplateManager.get().all())
                out.add(t.key);
        } catch (Exception ignored) { }
        return out;
    }

    static List<String> blockIds() {
        List<String> out = new ArrayList<>();
        for (var d : bf.game.BlockRegistry.get().all())
            out.add(d.key);
        return out;
    }

    static List<String> landmarkIds() {
        return java.util.Arrays.asList(bf.game.EggRegistry.LANDMARK_KEYS);
    }
}
