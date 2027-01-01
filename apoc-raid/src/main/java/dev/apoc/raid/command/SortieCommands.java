package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.RiskZones;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.raid.squad.RaidSquadControl;
import dev.apoc.raid.squad.Squads;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid squad} for every player: {@code invite <player>}, {@code accept}, {@code decline}, {@code leave},
 * {@code kick <player>} (the leader), {@code list}; all but the list as the lib's {@code SquadControl} does them
 * ({@link RaidSquadControl}), which the integrated screen uses. No one joins a squad that is out on a sortie (decided
 * item 27). {@code /apoc_raid sortie} for admins (permission level 2):
 * {@code status [player]}, {@code start <player>} (where they are, if that is a risk zone and they are on none), {@code extract <player>} (extracts at once, as {@code apoc_raid:command}),
 * {@code abandon <player>}.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SortieCommands {
    private SortieCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("squad")
                        .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::invite)))
                        .then(Commands.literal("accept").executes(SortieCommands::accept))
                        .then(Commands.literal("decline").executes(SortieCommands::decline))
                        .then(Commands.literal("leave").executes(SortieCommands::leave))
                        .then(Commands.literal("kick").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::kick)))
                        .then(Commands.literal("list").executes(SortieCommands::list)))
                .then(Commands.literal("sortie").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("status").executes(c -> status(c, c.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player()).executes(c -> status(c, EntityArgument.getPlayer(c, "player")))))
                        .then(Commands.literal("start").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::start)))
                        .then(Commands.literal("extract").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::extract)))
                        .then(Commands.literal("abandon").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::abandon)))));
    }

    /** How a squad action went, told to whoever ran the command. */
    private static int reply(CommandContext<CommandSourceStack> c, SquadControl.Outcome outcome) {
        if (outcome.done()) c.getSource().sendSuccess(outcome::message, false);
        else c.getSource().sendFailure(outcome.message());
        return outcome.done() ? 1 : 0;
    }

    private static int invite(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return reply(c, RaidSquadControl.INSTANCE.invite(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player")));
    }

    private static int accept(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return reply(c, RaidSquadControl.INSTANCE.accept(c.getSource().getPlayerOrException()));
    }

    private static int decline(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return reply(c, RaidSquadControl.INSTANCE.decline(c.getSource().getPlayerOrException()));
    }

    private static int leave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return reply(c, RaidSquadControl.INSTANCE.leave(c.getSource().getPlayerOrException()));
    }

    private static int kick(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return reply(c, RaidSquadControl.INSTANCE.kick(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player").getUUID()));
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        MinecraftServer server = c.getSource().getServer();
        Optional<Squads.Squad> squad = Squads.of(server).squadOf(player.getUUID());
        if (squad.isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.squad.none"));
            return 0;
        }
        List<UUID> members = squad.get().members();
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.squad.list", members.size()), false);
        for (UUID member : members) {
            String name = RaidSquadControl.name(server, member);
            boolean leader = member.equals(squad.get().leader());
            c.getSource().sendSuccess(() -> Component.translatable(leader ? "commands.apoc_raid.squad.entry.leader" : "commands.apoc_raid.squad.entry", name), false);
        }
        return members.size();
    }

    private static int status(CommandContext<CommandSourceStack> c, ServerPlayer player) {
        Sortie sortie = Sorties.current(player);
        if (!sortie.active()) {
            c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.sortie.none", player.getDisplayName()), false);
            return 0;
        }
        long seconds = (c.getSource().getServer().overworld().getGameTime() - sortie.startedAt()) / 20;
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.sortie.status", player.getDisplayName(),
                sortie.id().toString(), seconds, sortie.kills(), sortie.landing().pos().toShortString()), false);
        return 1;
    }

    /** For a story that has nobody come down ({@code apoc_instance:command}): nobody is told. */
    private static int start(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        if (Sorties.current(player).active() || !RiskZones.contains(player.serverLevel(), player.blockPosition())) return 0;
        Sorties.start(player, player.blockPosition());
        return 1;
    }

    private static int extract(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        Optional<SortieSummary> summary = Sorties.extract(player, Sorties.BY_COMMAND);
        if (summary.isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.sortie.none", player.getDisplayName()));
            return 0;
        }
        int intel = summary.get().intelCount();
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.sortie.extracted", player.getDisplayName(), intel), true);
        return 1;
    }

    private static int abandon(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        if (!Sorties.current(player).active()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.sortie.none", player.getDisplayName()));
            return 0;
        }
        Sorties.abandon(player);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_raid.sortie.abandoned", player.getDisplayName()), true);
        return 1;
    }
}
