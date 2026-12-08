package dev.apoc.trade.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.shelf.Shelf;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The branches of {@code /apoc_trade} that place trade points.
 *
 * <ul>
 *   <li>{@code recycler place <pos> [<profile>]}: the block at {@code pos} (in the operator's dimension) opens a recycler
 *   with that profile, {@code apoc_trade:default} if none is named.</li>
 *   <li>{@code shelf place <pos> <shelf>}: the block at {@code pos} opens that shelf.</li>
 *   <li>{@code points remove <pos>}: the block there opens nothing any more.</li>
 *   <li>{@code points list}: every trade point, in every dimension.</li>
 * </ul>
 */
final class PointCommands {
    private PointCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> recycler() {
        return Commands.literal("recycler")
                .then(Commands.literal("place")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> place(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                        TradePoints.Kind.RECYCLER, RecyclerProfile.DEFAULT, RecyclerProfile.LOADER))
                                .then(Commands.argument("profile", ResourceLocationArgument.id())
                                        .suggests(suggest(RecyclerProfile.LOADER))
                                        .executes(c -> place(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                TradePoints.Kind.RECYCLER, ResourceLocationArgument.getId(c, "profile"), RecyclerProfile.LOADER)))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> shelf() {
        return Commands.literal("shelf")
                .then(Commands.literal("place")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("shelf", ResourceLocationArgument.id())
                                        .suggests(suggest(Shelf.LOADER))
                                        .executes(c -> place(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                TradePoints.Kind.SHELF, ResourceLocationArgument.getId(c, "shelf"), Shelf.LOADER)))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> points() {
        return Commands.literal("points")
                .then(Commands.literal("remove")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> remove(c.getSource(), BlockPosArgument.getBlockPos(c, "pos")))))
                .then(Commands.literal("list")
                        .executes(c -> list(c.getSource())));
    }

    private static SuggestionProvider<CommandSourceStack> suggest(CodecJsonLoader<?> loader) {
        return (c, builder) -> SharedSuggestionProvider.suggestResource(loader.entries().keySet(), builder);
    }

    private static int place(CommandSourceStack source, BlockPos pos, TradePoints.Kind kind, ResourceLocation id, CodecJsonLoader<?> loader) {
        if (loader.get(id).isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.points.unknown", kind.getSerializedName(), id.toString()));
            return 0;
        }
        GlobalPos at = GlobalPos.of(source.getLevel().dimension(), pos);
        TradePoints.get(source.getServer()).set(at, new TradePoints.Point(kind, id));
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.placed", kind.getSerializedName(), id.toString(),
                describe(at)), true);
        return 1;
    }

    private static int remove(CommandSourceStack source, BlockPos pos) {
        GlobalPos at = GlobalPos.of(source.getLevel().dimension(), pos);
        if (TradePoints.get(source.getServer()).remove(at).isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.points.none_at", describe(at)));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.removed", describe(at)), true);
        return 1;
    }

    private static int list(CommandSourceStack source) {
        Map<GlobalPos, TradePoints.Point> all = TradePoints.get(source.getServer()).all();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.empty"), false);
            return 0;
        }
        all.forEach((at, point) -> source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.entry",
                describe(at), point.kind().getSerializedName(), point.id().toString()), false));
        return all.size();
    }

    private static String describe(GlobalPos at) {
        BlockPos p = at.pos();
        return at.dimension().location() + " " + p.getX() + " " + p.getY() + " " + p.getZ();
    }
}
