package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.RegionType;
import dev.apoc.raid.region.Regions;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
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
 *     any mod does, through a {@link RegionImpactEvent};
 * <li>{@code region profile <id>}: pins a region profile to the region the command runs in, whatever its biome (until
 *     the pack's biome source is in, or for hand-made areas); {@code region profile clear} lets its biome decide again.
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
        // No requirement on the root: Brigadier keeps the first registration's, and /apoc_raid squad is for everyone.
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("region").requires(s -> s.hasPermission(2))
                        .executes(c -> show(c, BlockPos.containing(c.getSource().getPosition())))
                        .then(Commands.literal("at").then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(c -> show(c, BlockPosArgument.getBlockPos(c, "pos")))))
                        .then(Commands.literal("add")
                                .then(Commands.literal("miasma").then(Commands.argument("amount", FloatArgumentType.floatArg(-100, 100))
                                        .executes(c -> add(c, FloatArgumentType.getFloat(c, "amount"), 0))))
                                .then(Commands.literal("depletion").then(Commands.argument("amount", FloatArgumentType.floatArg(-100, 100))
                                        .executes(c -> add(c, 0, FloatArgumentType.getFloat(c, "amount"))))))
                        .then(Commands.literal("profile")
                                .then(Commands.literal("clear").executes(c -> pin(c, Optional.empty())))
                                .then(Commands.argument("profile", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(RegionProfiles.LOADER.entries().keySet(), b))
                                        .executes(c -> pin(c, Optional.of(ResourceLocationArgument.getId(c, "profile"))))))));
    }

    private static int show(CommandContext<CommandSourceStack> c, BlockPos pos) {
        ServerLevel level = c.getSource().getLevel();
        if (!Regions.tracks(level)) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.region.untracked", level.dimension().location().toString()));
            return 0;
        }
        RegionPos region = RegionPos.of(pos);
        RegionQuery.Info info = RegionQuery.get().at(level, pos);
        Registry<RegionType> types = level.registryAccess().registryOrThrow(RegionType.KEY);
        Component type = info.regionType().<Component>map(t -> Optional.ofNullable(types.get(t)).map(r -> r.displayName(t))
                        .orElse(Component.literal(t.toString())))
                .orElse(Component.translatable("commands.apoc_raid.region.no_type"));
        Component profile = RegionProfiles.idOf(level, region).<Component>map(id -> Component.literal(id.toString()))
                .orElse(Component.translatable("commands.apoc_raid.region.no_type"));
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.region.info", region.x(), region.z(), profile,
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

    private static int pin(CommandContext<CommandSourceStack> c, Optional<ResourceLocation> profile) {
        ServerLevel level = c.getSource().getLevel();
        if (!Regions.tracks(level)) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.region.untracked", level.dimension().location().toString()));
            return 0;
        }
        if (profile.isPresent() && RegionProfiles.LOADER.get(profile.get()).isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.region.unknown_profile", profile.get().toString()));
            return 0;
        }
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        Regions.pin(level, RegionPos.of(at), profile);
        return show(c, at);
    }
}
