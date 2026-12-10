package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.disaster.DisasterClock;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.disaster.Storm;
import dev.apoc.raid.region.Regions;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid disaster}, for admins (permission level 2), after the surge's:
 * <ul>
 * <li>{@code disaster}: what is on, where its eye is, and its phase and strength where you stand;
 * <li>{@code disaster start [<kind> [<pos>]] [keep_plan]}: its warning begins now, the eye over {@code pos} (or you);
 *     without a kind, one by the data's weights; whatever was on stops first. Chance and the calm's window do not count,
 *     but it is this calm's disaster: what was planned is dropped and the calm is not rolled for again ({@code keep_plan},
 *     last, with or without a kind and a place, keeps the plan, which then comes after it if it still fits). Like any
 *     other it is over in time for the next surge: the reply says when it will clear early for that, and it is refused
 *     when it could not even reach its eye first, or while a surge is on;
 * <li>{@code disaster next}: the next phase now (from the warning it arrives, from full force everything clears, from
 *     clearing it is over);
 * <li>{@code disaster stop}: over now, without what its end does; its phases still come out in order;
 * <li>{@code disaster plan}: what this calm has planned.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class DisasterCommands {
    private DisasterCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("disaster").requires(s -> s.hasPermission(2))
                        .executes(DisasterCommands::show)
                        .then(Commands.literal("start")
                                .executes(c -> start(c, Optional.empty(), c.getSource().getPosition(), false))
                                // A literal wins over the kind argument, so "start keep_plan" is not read as a kind.
                                .then(Commands.literal("keep_plan").executes(c -> start(c, Optional.empty(), c.getSource().getPosition(), true)))
                                .then(Commands.argument("kind", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(Disasters.kinds().keySet(), b))
                                        .executes(c -> start(c, Optional.of(ResourceLocationArgument.getId(c, "kind")), c.getSource().getPosition(), false))
                                        .then(Commands.literal("keep_plan")
                                                .executes(c -> start(c, Optional.of(ResourceLocationArgument.getId(c, "kind")), c.getSource().getPosition(), true)))
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(c -> start(c, Optional.of(ResourceLocationArgument.getId(c, "kind")),
                                                        Vec3.atCenterOf(BlockPosArgument.getBlockPos(c, "pos")), false))
                                                .then(Commands.literal("keep_plan")
                                                        .executes(c -> start(c, Optional.of(ResourceLocationArgument.getId(c, "kind")),
                                                                Vec3.atCenterOf(BlockPosArgument.getBlockPos(c, "pos")), true))))))
                        .then(Commands.literal("next").executes(DisasterCommands::next))
                        .then(Commands.literal("stop").executes(DisasterCommands::stop))
                        .then(Commands.literal("plan").executes(DisasterCommands::plan))));
    }

    private static boolean off(CommandContext<CommandSourceStack> c) {
        if (RaidConfig.disasters().enabled()) return false;
        c.getSource().sendFailure(Component.translatable("commands.apoc_raid.disaster.off"));
        return true;
    }

    private static int show(CommandContext<CommandSourceStack> c) {
        if (off(c)) return 0;
        MinecraftServer server = c.getSource().getServer();
        Storm s = Disasters.current(server);
        if (s == null) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.none"), false);
            return 0;
        }
        long now = Regions.now(server);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.info", s.index(), Disasters.name(s.kind()),
                s.stage(now).phase.getSerializedName(), duration(s.left(now)), s.eye().x(), s.eye().z(), s.reach()), false);
        ServerLevel level = c.getSource().getLevel();
        Vec3 at = c.getSource().getPosition();
        Optional<Disasters.Here> here = Disasters.here(level, at.x, at.z);
        c.getSource().sendSuccess(() -> here.map(h -> Component.translatable("commands.apoc_raid.disaster.here",
                        h.phase().getSerializedName(), Disasters.percent(h.intensity())))
                .orElse(Component.translatable("commands.apoc_raid.disaster.not_here")), false);
        return 1;
    }

    private static int start(CommandContext<CommandSourceStack> c, Optional<ResourceLocation> kind, Vec3 at, boolean keepPlan) {
        if (off(c)) return 0;
        MinecraftServer server = c.getSource().getServer();
        Optional<ResourceLocation> id = kind.isPresent() ? kind : Disasters.pick(server.overworld().getRandom());
        if (id.isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.disaster.no_kinds"));
            return 0;
        }
        if (Disasters.kind(id.get()).isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.disaster.unknown", id.get().toString()));
            return 0;
        }
        ServerLevel level = c.getSource().getLevel();
        Disasters.CommandStart started = Disasters.startByCommand(server, id.get(), level, RegionPos.of(BlockPos.containing(at)), keepPlan);
        if (started.refusal() != null) {
            c.getSource().sendFailure(started.refusal());
            return 0;
        }
        int shown = show(c);
        if (started.shortened()) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.shortened",
                    Math.round(RaidConfig.disasters().beforeSurgeMinutes())), false);
        }
        return shown;
    }

    private static int next(CommandContext<CommandSourceStack> c) {
        if (off(c)) return 0;
        if (!Disasters.next(c.getSource().getServer())) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.disaster.none"));
            return 0;
        }
        return Disasters.current(c.getSource().getServer()) == null ? 1 : show(c);
    }

    private static int stop(CommandContext<CommandSourceStack> c) {
        if (!Disasters.stop(c.getSource().getServer())) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.disaster.none"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.stopped"), true);
        return 1;
    }

    private static int plan(CommandContext<CommandSourceStack> c) {
        if (off(c)) return 0;
        MinecraftServer server = c.getSource().getServer();
        DisasterClock clock = Disasters.schedule(server);
        ResourceLocation planned = clock == null ? null : clock.plannedKind();
        if (planned == null) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.plan.none"), false);
            return 0;
        }
        long now = Regions.now(server);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.disaster.plan", Disasters.name(planned),
                duration(clock.plannedAt() - now), duration(clock.plannedLatest() - now)), false);
        return 1;
    }

    private static String duration(long ticks) {
        return StringUtil.formatTickDuration((int) Math.max(0, Math.min(Integer.MAX_VALUE, ticks)), 20);
    }
}
