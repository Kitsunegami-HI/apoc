package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.NoSpawnZone;
import dev.apoc.raid.director.NoSpawnZones;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid nospawn}, for admins (permission level 2):
 * <ul>
 * <li>{@code nospawn add <name> radius <centre> <radius>}: the director spawns nothing within radius blocks of the centre,
 *     at any height, in the dimension the command runs in ({@code execute in} for another);
 * <li>{@code nospawn add <name> box <from> <to>}: nor in that box;
 * <li>{@code nospawn remove <name>}, {@code nospawn list}.
 * </ul>
 * The zones are kept with the world. The config's {@code noSpawnZones} adds fixed ones.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class RaidCommands {
    private RaidCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // The root has no requirement of its own: /apoc_raid squad is for every player (SortieCommands).
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("nospawn").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("list").executes(RaidCommands::list))
                        .then(Commands.literal("add").then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.literal("radius").then(Commands.argument("centre", BlockPosArgument.blockPos())
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 100_000)).executes(c -> add(c,
                                                NoSpawnZone.column(StringArgumentType.getString(c, "name"), c.getSource().getLevel().dimension(),
                                                        BlockPosArgument.getBlockPos(c, "centre"), IntegerArgumentType.getInteger(c, "radius")))))))
                                .then(Commands.literal("box").then(Commands.argument("from", BlockPosArgument.blockPos())
                                        .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(c -> add(c,
                                                NoSpawnZone.box(StringArgumentType.getString(c, "name"), c.getSource().getLevel().dimension(),
                                                        BlockPosArgument.getBlockPos(c, "from"), BlockPosArgument.getBlockPos(c, "to")))))))))
                        .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word())
                                .executes(RaidCommands::remove)))));
    }

    private static int add(CommandContext<CommandSourceStack> c, NoSpawnZone zone) {
        boolean replaced = NoSpawnZones.of(c.getSource().getServer()).put(zone).isPresent();
        c.getSource().sendSuccess(() -> Component.translatable(replaced ? "commands.apoc_raid.nospawn.replaced" : "commands.apoc_raid.nospawn.added",
                zone.name(), zone.describe()), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "name");
        if (NoSpawnZones.of(c.getSource().getServer()).remove(name).isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.nospawn.unknown", name));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nospawn.removed", name), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        List<NoSpawnZone> zones = NoSpawnZones.of(c.getSource().getServer()).all();
        if (zones.isEmpty()) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nospawn.none"), false);
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nospawn.list", zones.size()), false);
        for (NoSpawnZone zone : zones) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.nospawn.entry", zone.name(), zone.describe()), false);
        }
        return zones.size();
    }
}
