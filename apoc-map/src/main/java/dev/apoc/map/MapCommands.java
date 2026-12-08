package dev.apoc.map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_map survey <from> <to> [<dimension>]} (permission 2): surveys an area that already exists, such as one
 * pre-generated before apoc-map was installed, and reports how long it took and how big the result is.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
final class MapCommands {
    /** 256 × 256 chunks. */
    static final int MAX_CHUNKS = 65_536;
    private static final Dynamic2CommandExceptionType TOO_LARGE = new Dynamic2CommandExceptionType(
            (asked, most) -> Component.translatable("commands.apoc_map.survey.too_large", asked, most));

    private MapCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("apoc_map")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("survey")
                        .then(Commands.argument("from", ColumnPosArgument.columnPos())
                                .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                        .executes(c -> survey(c, c.getSource().getLevel()))
                                        .then(Commands.argument("dimension", DimensionArgument.dimension())
                                                .executes(c -> survey(c, DimensionArgument.getDimension(c, "dimension"))))))));
    }

    private static int survey(CommandContext<CommandSourceStack> c, ServerLevel level) throws CommandSyntaxException {
        ColumnPos from = ColumnPosArgument.getColumnPos(c, "from"), to = ColumnPosArgument.getColumnPos(c, "to");
        ChunkPos a = new ChunkPos(from.x() >> 4, from.z() >> 4), b = new ChunkPos(to.x() >> 4, to.z() >> 4);
        long chunks = (long) (Math.abs(a.x - b.x) + 1) * (Math.abs(a.z - b.z) + 1);
        if (chunks > MAX_CHUNKS) throw TOO_LARGE.create(chunks, MAX_CHUNKS);
        CommandSourceStack source = c.getSource();
        source.sendSuccess(() -> Component.translatable("commands.apoc_map.survey.started", chunks, level.dimension().location().toString()), true);
        TerrainSummary.survey(level, a, b).thenAccept(r -> source.sendSuccess(() -> Component.translatable("commands.apoc_map.survey.done",
                r.surveyed(), r.fromLoaded(), r.fromSaved(), r.notGenerated(), r.notFull() + r.otherVersion() + r.unreadable(),
                String.format(java.util.Locale.ROOT, "%.1f", r.nanos() / 1e6), r.shards(), String.format(java.util.Locale.ROOT, "%.1f", r.bytes() / 1024.0)), true));
        return (int) chunks;
    }
}
