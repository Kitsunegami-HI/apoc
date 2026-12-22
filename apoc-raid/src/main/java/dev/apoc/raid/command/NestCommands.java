package dev.apoc.raid.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.nest.Nest;
import dev.apoc.raid.nest.NestKind;
import dev.apoc.raid.nest.NestMarkerBlockEntity;
import dev.apoc.raid.nest.Nests;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid nest} (permission level 2), for trying {@link Nests} out:
 * <ul>
 * <li>{@code place [<kind>]}: one comes where the command runs, for as long as the region's epoch, whether anyone sees or
 *     not; its veins still grow only where nobody does;
 * <li>{@code list}: the level's, the nearest first;
 * <li>{@code clear}: the nearest goes, with all of it, and nothing dropped.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class NestCommands {
    private static final DynamicCommandExceptionType NO_KIND = new DynamicCommandExceptionType(
            kind -> Component.translatable("commands.apoc_raid.nest.no_kind", kind));
    private static final SimpleCommandExceptionType NO_ROOM = new SimpleCommandExceptionType(Component.translatable("commands.apoc_raid.nest.no_room"));
    private static final SimpleCommandExceptionType NONE = new SimpleCommandExceptionType(Component.translatable("commands.apoc_raid.nest.none"));

    private NestCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocRaid.MODID).then(Commands.literal("nest").requires(s -> s.hasPermission(2))
                .then(Commands.literal("place").executes(c -> place(c, NestMarkerBlockEntity.BUILDING))
                        .then(Commands.argument("kind", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(NestKind.LOADER.entries().keySet(), b))
                                .executes(c -> place(c, ResourceLocationArgument.getId(c, "kind")))))
                .then(Commands.literal("list").executes(NestCommands::list))
                .then(Commands.literal("clear").executes(NestCommands::clear))));
    }

    private static int place(CommandContext<CommandSourceStack> c, ResourceLocation kind) throws CommandSyntaxException {
        if (NestKind.LOADER.get(kind).isEmpty()) throw NO_KIND.create(kind.toString());
        ServerLevel level = c.getSource().getLevel();
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        if (Nests.get(level).come(level, kind, at, RegionQuery.get().at(level, at).epoch()).isEmpty()) throw NO_ROOM.create();
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nest.placed", kind.toString(), at.toShortString()), true);
        return 1;
    }

    private static List<Nest> nearest(CommandSourceStack source) {
        return Nests.get(source.getLevel()).all().stream().filter(n -> n.state() != Nest.State.GONE)
                .sorted(Comparator.comparingDouble(n -> n.at().distToCenterSqr(source.getPosition()))).toList();
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        List<Nest> nests = nearest(c.getSource());
        if (nests.isEmpty()) throw NONE.create();
        for (Nest n : nests) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nest.info", n.kindId().toString(), n.at().toShortString(), n.state().name(),
                    n.size(), n.doors().size(), Math.round(n.alert())), false);
        }
        return nests.size();
    }

    private static int clear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        List<Nest> nests = nearest(c.getSource());
        if (nests.isEmpty()) throw NONE.create();
        Nest nest = nests.getFirst();
        ServerLevel level = c.getSource().getLevel();
        Nests.get(level).remove(level, nest);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nest.cleared", nest.at().toShortString()), true);
        return 1;
    }
}
