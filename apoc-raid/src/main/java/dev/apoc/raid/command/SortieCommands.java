package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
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
 * {@code /apoc_raid squad} for every player: {@code invite <player>}, {@code accept}, {@code leave},
 * {@code kick <player>} (the leader), {@code list}. No one joins a squad that is out on a sortie (decided item 27). {@code /apoc_raid sortie} for admins (permission level 2):
 * {@code status [player]}, {@code extract <player>} (extracts at once, as {@code apoc_raid:command}),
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
                        .then(Commands.literal("leave").executes(SortieCommands::leave))
                        .then(Commands.literal("kick").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::kick)))
                        .then(Commands.literal("list").executes(SortieCommands::list)))
                .then(Commands.literal("sortie").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("status").executes(c -> status(c, c.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player()).executes(c -> status(c, EntityArgument.getPlayer(c, "player")))))
                        .then(Commands.literal("extract").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::extract)))
                        .then(Commands.literal("abandon").then(Commands.argument("player", EntityArgument.player()).executes(SortieCommands::abandon)))));
    }

    private static long now(CommandContext<CommandSourceStack> c) {
        return c.getSource().getServer().overworld().getGameTime();
    }

    private static int reply(CommandContext<CommandSourceStack> c, Squads.Outcome outcome, Object... args) {
        Component message = Component.translatable("commands.apoc_raid.squad." + outcome.key(), args);
        if (outcome.ok()) c.getSource().sendSuccess(() -> message, false);
        else c.getSource().sendFailure(message);
        return outcome.ok() ? 1 : 0;
    }

    /**
     * Decided item 27: a squad takes no one in while it is out. True if any of {@code players}, or any online member of
     * {@code squadOf}'s squad, is on a sortie. Leaving is always allowed.
     */
    static boolean outOnSortie(MinecraftServer server, UUID squadOf, ServerPlayer... players) {
        for (ServerPlayer p : players) if (Sorties.current(p).active()) return true;
        List<UUID> members = Squads.of(server).squadOf(squadOf).map(Squads.Squad::members).orElse(List.of(squadOf));
        for (UUID member : members) {
            ServerPlayer online = server.getPlayerList().getPlayer(member);
            if (online != null && Sorties.current(online).active()) return true;
        }
        return false;
    }

    private static int invite(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer inviter = c.getSource().getPlayerOrException();
        ServerPlayer invitee = EntityArgument.getPlayer(c, "player");
        if (outOnSortie(c.getSource().getServer(), inviter.getUUID(), inviter, invitee)) return reply(c, Squads.Outcome.no("in_sortie"));
        Squads.Outcome outcome = Squads.of(c.getSource().getServer()).invite(inviter.getUUID(), invitee.getUUID(), now(c), RaidConfig.maxSquadSize());
        if (outcome.ok()) invitee.sendSystemMessage(Component.translatable("commands.apoc_raid.squad.invite.received", inviter.getDisplayName()));
        return reply(c, outcome, invitee.getDisplayName());
    }

    private static int accept(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Squads squads = Squads.of(c.getSource().getServer());
        Optional<UUID> inviter = squads.inviterOf(player.getUUID(), now(c));
        if (inviter.isPresent() && outOnSortie(c.getSource().getServer(), inviter.get(), player)) return reply(c, Squads.Outcome.no("in_sortie"));
        Squads.Outcome outcome = squads.accept(player.getUUID(), now(c), RaidConfig.maxSquadSize());
        if (outcome.ok()) tellSquad(c.getSource().getServer(), squads, player, "commands.apoc_raid.squad.joined");
        return reply(c, outcome);
    }

    private static int leave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Squads squads = Squads.of(c.getSource().getServer());
        Optional<Squads.Squad> was = squads.squadOf(player.getUUID());
        Squads.Outcome outcome = squads.leave(player.getUUID());
        was.ifPresent(s -> tellMembers(c.getSource().getServer(), s.members(), player, "commands.apoc_raid.squad.member_left"));
        return reply(c, outcome);
    }

    private static int kick(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer leader = c.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        Squads.Outcome outcome = Squads.of(c.getSource().getServer()).kick(leader.getUUID(), target.getUUID());
        if (outcome.ok()) target.sendSystemMessage(Component.translatable("commands.apoc_raid.squad.kicked"));
        return reply(c, outcome, target.getDisplayName());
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
            String name = name(server, member);
            boolean leader = member.equals(squad.get().leader());
            c.getSource().sendSuccess(() -> Component.translatable(leader ? "commands.apoc_raid.squad.entry.leader" : "commands.apoc_raid.squad.entry", name), false);
        }
        return members.size();
    }

    private static String name(MinecraftServer server, UUID player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        return server.getProfileCache() == null ? player.toString()
                : server.getProfileCache().get(player).map(p -> p.getName()).orElse(player.toString());
    }

    private static void tellSquad(MinecraftServer server, Squads squads, ServerPlayer about, String key) {
        squads.squadOf(about.getUUID()).ifPresent(s -> tellMembers(server, s.members(), about, key));
    }

    private static void tellMembers(MinecraftServer server, List<UUID> members, ServerPlayer about, String key) {
        for (UUID member : members) {
            ServerPlayer online = server.getPlayerList().getPlayer(member);
            if (online != null && online != about) online.sendSystemMessage(Component.translatable(key, about.getDisplayName()));
        }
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

    private static int extract(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        Optional<SortieSummary> summary = Sorties.extract(player, Sorties.BY_COMMAND);
        if (summary.isEmpty()) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_raid.sortie.none", player.getDisplayName()));
            return 0;
        }
        int intel = summary.get().intel().stream().mapToInt(s -> s.getCount()).sum();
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
