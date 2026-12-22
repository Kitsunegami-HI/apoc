package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.DropSchedule;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyDrops;
import dev.apoc.raid.supply.SupplyKit;
import dev.apoc.raid.supply.SupplyRules;
import dev.apoc.raid.supply.SupplyTheme;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid supply}, for admins (permission level 2):
 * <ul>
 * <li>{@code supply}: when this round's two rolls come, and the drops there are;
 * <li>{@code supply drop [theme]}: one comes now, to somewhere in the landing area, as by itself;
 * <li>{@code supply here [theme]}: one comes now, down to where the command is given;
 * <li>{@code supply ark <kit>}: a pod of the ark's comes for the player who gives it and their squad, as to a flare.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SupplyCommands {
    private SupplyCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("supply").requires(s -> s.hasPermission(2))
                        .executes(SupplyCommands::show)
                        .then(Commands.literal("drop").executes(c -> drop(c, false, Optional.empty())).then(theme(false)))
                        .then(Commands.literal("here").executes(c -> drop(c, true, Optional.empty())).then(theme(true)))
                        .then(Commands.literal("ark").then(Commands.argument("kit", ResourceLocationArgument.id())
                                .suggests((c, builder) -> SharedSuggestionProvider.suggestResource(SupplyKit.LOADER.entries().keySet(), builder))
                                .executes(SupplyCommands::pod)))));
    }

    private static int pod(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(c, "kit");
        SupplyKit kit = SupplyKit.LOADER.entries().get(id);
        if (kit == null) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.supply.no_kit", id.toString()));
            return 0;
        }
        Supplies.callPod(player, id, kit, RaidConfig.pods());
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.supply.pod_sent", SupplyKit.name(id)), true);
        return 1;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> theme(boolean here) {
        return Commands.argument("theme", ResourceLocationArgument.id())
                .suggests((c, builder) -> SharedSuggestionProvider.suggestResource(SupplyTheme.LOADER.entries().keySet(), builder))
                .executes(c -> drop(c, here, Optional.of(ResourceLocationArgument.getId(c, "theme"))));
    }

    private static int show(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        SupplyRules rules = RaidConfig.supplies();
        SupplyDrops all = SupplyDrops.of(server);
        Supplies.refresh(server, all, rules);
        DropSchedule schedule = all.schedule();
        long now = Regions.now(server);
        if (!rules.scheduled()) c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.supply.off"), false);
        for (int i = 0; i < DropSchedule.ROLLS; i++) {
            long left = schedule.dueAt(i) - now;
            Component when = schedule.done(i) ? Component.translatable("commands.apoc_raid.supply.roll.done")
                    : left <= 0 ? Component.translatable("commands.apoc_raid.supply.roll.waiting")
                    : Component.translatable("commands.apoc_raid.supply.roll.in", StringUtil.formatTickDuration((int) Math.min(Integer.MAX_VALUE, left), 20));
            int roll = i + 1;
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.supply.roll", roll, when), false);
        }
        List<Drop> drops = all.all();
        for (Drop drop : drops) {
            BlockPos at = drop.pos();
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.supply.drop", Supplies.contentsName(drop.kind(), drop.theme()),
                    Component.translatable("commands.apoc_raid.supply.state." + state(drop)), at.getX(), at.getY(), at.getZ()), false);
        }
        return drops.size();
    }

    private static String state(Drop drop) {
        if (drop.phase() != Drop.Phase.LANDED) return drop.phase().name().toLowerCase(Locale.ROOT);
        return drop.opened() ? "opened" : drop.emptied() ? "emptied" : drop.guarded() ? "guarded" : "landed";
    }

    private static int drop(CommandContext<CommandSourceStack> c, boolean here, Optional<ResourceLocation> theme) {
        MinecraftServer server = c.getSource().getServer();
        if (theme.isPresent() && !SupplyTheme.LOADER.entries().containsKey(theme.get())) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.supply.no_theme", theme.get().toString()));
            return 0;
        }
        SupplyRules rules = RaidConfig.supplies();
        SupplyDrops all = SupplyDrops.of(server);
        Supplies.refresh(server, all, rules);
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        Supplies.Area area = here ? new Supplies.Area(c.getSource().getLevel(), at, 0) : Supplies.area(c.getSource().getLevel(), at, rules);
        Optional<Drop> drop = Supplies.send(server, all, area, theme, c.getSource().getLevel().getRandom());
        if (drop.isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.supply.no_theme", "*"));
            return 0;
        }
        if (here) Supplies.comeHere(area.level(), drop.get(), at, rules);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.supply.sent", SupplyTheme.name(drop.get().theme())), true);
        return 1;
    }
}
