package dev.apoc.map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
    private static final DynamicCommandExceptionType BAD_SILHOUETTE = new DynamicCommandExceptionType(
            id -> Component.translatable("commands.apoc_map.silhouette.bad_id", id));
    private static final Dynamic2CommandExceptionType TOO_LARGE_SILHOUETTE = new Dynamic2CommandExceptionType(
            (asked, most) -> Component.translatable("commands.apoc_map.silhouette.too_large", asked, most));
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
                                                .executes(c -> survey(c, DimensionArgument.getDimension(c, "dimension")))))))
                .then(Commands.literal("silhouette")
                        .then(Commands.argument("id", ResourceLocationArgument.id())
                                .then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos())
                                                .executes(c -> silhouette(c, c.getSource().getLevel()))
                                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                                        .executes(c -> silhouette(c, DimensionArgument.getDimension(c, "dimension")))))))));
    }

    /** Samples a box as a silhouette (what ark does for its hull), for operators and testing. */
    private static int silhouette(CommandContext<CommandSourceStack> c, ServerLevel level) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        BoundingBox box = BoundingBox.fromCorners(BlockPosArgument.getBlockPos(c, "from"), BlockPosArgument.getBlockPos(c, "to"));
        int longest = Math.max(box.getXSpan(), Math.max(box.getYSpan(), box.getZSpan()));
        if (longest > Silhouette.MAX_SIDE) throw TOO_LARGE_SILHOUETTE.create(longest, Silhouette.MAX_SIDE);
        CommandSourceStack source = c.getSource();
        if (!Silhouettes.fileable(id)) throw BAD_SILHOUETTE.create(id.toString());
        Silhouettes.sample(level, box, id).whenCompleteAsync((s, e) -> {
            if (e != null) source.sendFailure(Component.translatable("commands.apoc_map.silhouette.failed", id.toString(), e.getMessage()));
            else source.sendSuccess(() -> Component.translatable("commands.apoc_map.silhouette.done", id.toString(), s.filled(), s.cellsX() * s.cellsZ(), s.version()), true);
        }, level.getServer());
        return 1;
    }

    private static int survey(CommandContext<CommandSourceStack> c, ServerLevel level) throws CommandSyntaxException {
        ColumnPos from = ColumnPosArgument.getColumnPos(c, "from"), to = ColumnPosArgument.getColumnPos(c, "to");
        ChunkPos a = new ChunkPos(from.x() >> 4, from.z() >> 4), b = new ChunkPos(to.x() >> 4, to.z() >> 4);
        long chunks = (long) (Math.abs(a.x - b.x) + 1) * (Math.abs(a.z - b.z) + 1);
        if (chunks > TerrainSummary.MAX_SURVEY_CHUNKS) throw TOO_LARGE.create(chunks, TerrainSummary.MAX_SURVEY_CHUNKS);
        CommandSourceStack source = c.getSource();
        source.sendSuccess(() -> Component.translatable("commands.apoc_map.survey.started", chunks, level.dimension().location().toString()), true);
        TerrainSummary.survey(level, a, b).thenAccept(r -> source.sendSuccess(() -> Component.translatable("commands.apoc_map.survey.done",
                r.surveyed(), r.fromLoaded(), r.fromSaved(), r.notGenerated(), r.notFull() + r.otherVersion() + r.unreadable(),
                String.format(java.util.Locale.ROOT, "%.1f", r.nanos() / 1e6), r.shards(), String.format(java.util.Locale.ROOT, "%.1f", r.bytes() / 1024.0)), true));
        return (int) chunks;
    }
}
