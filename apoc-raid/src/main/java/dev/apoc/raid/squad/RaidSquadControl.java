package dev.apoc.raid.squad;

import dev.apoc.lib.service.SquadControl;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * apoc-raid's {@link SquadControl} (lib 1.25.0): its {@link Squads}, by the rules of its {@code /apoc_raid squad}
 * commands, which go through here too. No one joins a squad out on a sortie (decided item 27); whom an action concerns
 * is told, in their chat, as the commands tell them; the player who acted gets the outcome to show where he acted.
 */
public final class RaidSquadControl implements SquadControl {
    public static final RaidSquadControl INSTANCE = new RaidSquadControl();
    /** Where the squad commands' words are: {@code commands.apoc_raid.squad.<key>}. */
    static final String KEYS = "commands.apoc_raid.squad.";

    private RaidSquadControl() {}

    @Override
    public List<UUID> members(UUID player) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? List.of() : Squads.of(server).squadOf(player).map(Squads.Squad::members).orElse(List.of());
    }

    @Override
    public Optional<Invitation> invitation(ServerPlayer player) {
        long now = now(player.server);
        return Squads.of(player.server).invitation(player.getUUID(), now)
                .map(i -> new Invitation(i.inviter(), (int) Math.min(Integer.MAX_VALUE, Math.max(0, i.expiresAt() - now))));
    }

    @Override
    public Outcome invite(ServerPlayer from, ServerPlayer to) {
        MinecraftServer server = from.server;
        if (outOnSortie(server, from.getUUID(), from, to)) return no("in_sortie");
        Squads.Outcome outcome = Squads.of(server).invite(from.getUUID(), to.getUUID(), now(server), RaidConfig.maxSquadSize());
        if (outcome.ok()) to.sendSystemMessage(Component.translatable(KEYS + "invite.received", from.getDisplayName()));
        return told(outcome, to.getDisplayName());
    }

    @Override
    public Outcome accept(ServerPlayer player) {
        MinecraftServer server = player.server;
        Squads squads = Squads.of(server);
        Optional<UUID> inviter = squads.inviterOf(player.getUUID(), now(server));
        if (inviter.isPresent() && outOnSortie(server, inviter.get(), player)) return no("in_sortie");
        Squads.Outcome outcome = squads.accept(player.getUUID(), now(server), RaidConfig.maxSquadSize());
        if (outcome.ok()) squads.squadOf(player.getUUID()).ifPresent(s -> tellMembers(server, s.members(), player, KEYS + "joined"));
        return told(outcome);
    }

    /** Turned down, the invitation is gone; the one who asked is told, if he is on. */
    @Override
    public Outcome decline(ServerPlayer player) {
        MinecraftServer server = player.server;
        Optional<UUID> inviter = Squads.of(server).decline(player.getUUID(), now(server));
        if (inviter.isEmpty()) return no("accept.none");
        ServerPlayer asked = server.getPlayerList().getPlayer(inviter.get());
        if (asked != null) asked.sendSystemMessage(Component.translatable(KEYS + "declined_by", player.getDisplayName()));
        return Outcome.done(Component.translatable(KEYS + "declined", name(server, inviter.get())));
    }

    @Override
    public Outcome leave(ServerPlayer player) {
        MinecraftServer server = player.server;
        Squads squads = Squads.of(server);
        Optional<Squads.Squad> was = squads.squadOf(player.getUUID());
        Squads.Outcome outcome = squads.leave(player.getUUID());
        was.ifPresent(s -> tellMembers(server, s.members(), player, KEYS + "member_left"));
        return told(outcome);
    }

    @Override
    public Outcome kick(ServerPlayer leader, UUID member) {
        MinecraftServer server = leader.server;
        Squads.Outcome outcome = Squads.of(server).kick(leader.getUUID(), member);
        ServerPlayer target = server.getPlayerList().getPlayer(member);
        if (outcome.ok() && target != null) target.sendSystemMessage(Component.translatable(KEYS + "kicked"));
        return told(outcome, target != null ? target.getDisplayName() : Component.literal(name(server, member)));
    }

    /**
     * Decided item 27: a squad takes no one in while it is out. True if any of {@code players}, or any member of
     * {@code squadOf}'s squad, online or not, is out on a sortie. Leaving is always allowed.
     */
    public static boolean outOnSortie(MinecraftServer server, UUID squadOf, ServerPlayer... players) {
        Squads squads = Squads.of(server);
        for (ServerPlayer p : players) if (squads.squadOut(p.getUUID())) return true;
        return squads.squadOut(squadOf);
    }

    /** The name {@code player} goes by: online, or as the server last knew them; their UUID for one it never knew. */
    public static String name(MinecraftServer server, UUID player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        return server.getProfileCache() == null ? player.toString()
                : server.getProfileCache().get(player).map(p -> p.getName()).orElse(player.toString());
    }

    static void tellMembers(MinecraftServer server, List<UUID> members, ServerPlayer about, String key) {
        for (UUID member : members) {
            ServerPlayer online = server.getPlayerList().getPlayer(member);
            if (online != null && online != about) online.sendSystemMessage(Component.translatable(key, about.getDisplayName()));
        }
    }

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    private static Outcome no(String key) {
        return Outcome.no(Component.translatable(KEYS + key));
    }

    private static Outcome told(Squads.Outcome outcome, Object... args) {
        Component message = Component.translatable(KEYS + outcome.key(), args);
        return outcome.ok() ? Outcome.done(message) : Outcome.no(message);
    }
}
