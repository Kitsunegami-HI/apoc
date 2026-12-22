package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.surge.SurgeRules;
import dev.apoc.raid.surge.Surges;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringUtil;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid surge}, for admins (permission level 2):
 * <ul>
 * <li>{@code surge}: where the clock stands;
 * <li>{@code surge start}: the warning begins now;
 * <li>{@code surge next}: the next phase begins now (from the ebb, what is left withdraws; into the aftermath, epochs
 *     tick over);
 * <li>{@code surge stop}: back to calm now, with a fresh interval, skipping what the ebb and aftermath would do; also while the
 *     clock is off (surge.enabled), which otherwise stands still where it was.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SurgeCommands {
    private SurgeCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("surge").requires(s -> s.hasPermission(2))
                        .executes(SurgeCommands::show)
                        .then(Commands.literal("start").executes(c -> force(c, SurgePhase.WARNING)))
                        .then(Commands.literal("next").executes(c -> force(c, SurgeRules.next(Surges.phase(c.getSource().getServer())))))
                        .then(Commands.literal("stop").executes(c -> force(c, SurgePhase.CALM)))));
    }

    private static int show(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        if (!RaidConfig.surge().enabled()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.surge.off"));
            return 0;
        }
        Surges.Status s = Surges.status(server);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.surge.info", s.surge(), s.inSeason(), s.phase().getSerializedName(),
                StringUtil.formatTickDuration((int) Math.min(Integer.MAX_VALUE, s.left()), 20), s.wave(), s.debt()), false);
        return 1;
    }

    private static int force(CommandContext<CommandSourceStack> c, SurgePhase to) {
        if (!RaidConfig.surge().enabled()) {
            // Off, the clock stands still where it was; stop still puts it back to calm, for when it is switched on again.
            if (to == SurgePhase.CALM) {
                Surges.force(c.getSource().getServer(), to);
                c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.surge.stopped_off"), true);
                return 1;
            }
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.surge.off"));
            return 0;
        }
        Surges.force(c.getSource().getServer(), to);
        return show(c);
    }
}
