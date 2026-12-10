package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnZones;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid nospawn} and {@code /apoc_raid spawnzone}, for admins (permission level 2):
 * <ul>
 * <li>{@code nospawn add <name> radius <centre> <radius>}: the director spawns nothing within radius blocks of the centre,
 *     at any height, in the dimension the command runs in ({@code execute in} for another);
 * <li>{@code nospawn add <name> box <from> <to>}: nor in that box;
 * <li>{@code nospawn remove <name>}, {@code nospawn list};
 * <li>{@code spawnzone} and the same: there it may, whatever no-spawn zone that lies in.
 * </ul>
 * The zones are kept with the world ({@link SpawnZones}). The config's {@code noSpawnZones} and {@code spawnZones} add fixed
 * ones.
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
        dispatcher.register(Commands.literal(ApocRaid.MODID).then(zones(SpawnZones.Kind.NO_SPAWN)).then(zones(SpawnZones.Kind.SPAWN)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> zones(SpawnZones.Kind kind) {
        return Commands.literal(kind.command).requires(s -> s.hasPermission(2))
                .then(Commands.literal("list").executes(c -> list(c, kind)))
                .then(Commands.literal("add").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.literal("radius").then(Commands.argument("centre", BlockPosArgument.blockPos())
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 100_000)).executes(c -> add(c, kind,
                                        SpawnZone.column(StringArgumentType.getString(c, "name"), c.getSource().getLevel().dimension(),
                                                BlockPosArgument.getBlockPos(c, "centre"), IntegerArgumentType.getInteger(c, "radius")))))))
                        .then(Commands.literal("box").then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(c -> add(c, kind,
                                        SpawnZone.box(StringArgumentType.getString(c, "name"), c.getSource().getLevel().dimension(),
                                                BlockPosArgument.getBlockPos(c, "from"), BlockPosArgument.getBlockPos(c, "to")))))))))
                .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word())
                        .executes(c -> remove(c, kind))));
    }

    private static Component message(SpawnZones.Kind kind, String what, Object... args) {
        return Component.translatable("commands.apoc_raid." + kind.command + "." + what, args);
    }

    private static int add(CommandContext<CommandSourceStack> c, SpawnZones.Kind kind, SpawnZone zone) {
        boolean replaced = SpawnZones.of(c.getSource().getServer()).put(kind, zone).isPresent();
        c.getSource().sendSuccess(() -> message(kind, replaced ? "replaced" : "added", zone.name(), zone.describe()), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> c, SpawnZones.Kind kind) {
        String name = StringArgumentType.getString(c, "name");
        if (SpawnZones.of(c.getSource().getServer()).remove(kind, name).isEmpty()) {
            c.getSource().sendFailure(message(kind, "unknown", name));
            return 0;
        }
        c.getSource().sendSuccess(() -> message(kind, "removed", name), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c, SpawnZones.Kind kind) {
        List<SpawnZone> zones = SpawnZones.of(c.getSource().getServer()).all(kind);
        if (zones.isEmpty()) {
            c.getSource().sendSuccess(() -> message(kind, "none"), false);
            return 0;
        }
        c.getSource().sendSuccess(() -> message(kind, "list", zones.size()), false);
        for (SpawnZone zone : zones) c.getSource().sendSuccess(() -> message(kind, "entry", zone.name(), zone.describe()), false);
        return zones.size();
    }
}
