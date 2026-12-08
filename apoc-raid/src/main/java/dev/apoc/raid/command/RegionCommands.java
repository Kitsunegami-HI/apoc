package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.region.Regions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid region}, for admins (permission level 2), to look at and nudge region state while play-testing:
 * <ul>
 * <li>{@code region} or {@code region at <pos>}: the region there, as {@code RegionQuery} reports it;
 * <li>{@code region add miasma|depletion <amount>}: adds to the region the command runs in (negative takes away), the way
 *     any mod does, through a {@link RegionImpactEvent}.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class RegionCommands {
    public static final ResourceLocation CAUSE = ApocRaid.id("command");

    private RegionCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID).requires(s -> s.hasPermission(2))
                .then(Commands.literal("region")
                        .executes(c -> show(c, BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> show(c, BlockPosArgument.getBlockPos(c, "pos")))))
                        .then(Commands.literal("add")
                                .then(Commands.literal("miasma").then(Commands.argument("amount", FloatArgumentType.floatArg(-100, 100))
                                        .executes(c -> add(c, FloatArgumentType.getFloat(c, "amount"), 0))))
                                .then(Commands.literal("depletion").then(Commands.argument("amount", FloatArgumentType.floatArg(-100, 100))
                                        .executes(c -> add(c, 0, FloatArgumentType.getFloat(c, "amount"))))))));
    }

    private static int show(CommandContext<CommandSourceStack> c, BlockPos pos) {
        ServerLevel level = c.getSource().getLevel();
        if (!Regions.tracks(level)) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.region.untracked", level.dimension().location().toString()));
            return 0;
        }
        RegionPos region = RegionPos.of(pos);
        RegionQuery.Info info = RegionQuery.get().at(level, pos);
        Component type = info.regionType().<Component>map(t -> Component.literal(t.toString()))
                .orElse(Component.translatable("commands.apoc_raid.region.no_type"));
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.region.info", region.x(), region.z(),
                String.format("%.1f", info.miasma()), String.format("%.1f", info.depletion()), info.tier(), type,
                info.surge().getSerializedName(), info.epoch(),
                Component.translatable(info.safeZone() ? "gui.yes" : "gui.no")), false);
        return 1;
    }

    private static int add(CommandContext<CommandSourceStack> c, float miasma, float depletion) {
        ServerLevel level = c.getSource().getLevel();
        if (!Regions.tracks(level)) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.region.untracked", level.dimension().location().toString()));
            return 0;
        }
        RegionPos region = RegionPos.of(BlockPos.containing(c.getSource().getPosition()));
        RegionImpactEvent.post(level, region, depletion, miasma, CAUSE);
        return show(c, region.center(BlockPos.containing(c.getSource().getPosition()).getY()));
    }
}
