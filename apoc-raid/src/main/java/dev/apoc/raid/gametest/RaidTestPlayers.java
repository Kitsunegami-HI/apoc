package dev.apoc.raid.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Players for the GameTests, each with a name of its own (vanilla's mock players are all "test-mock-player", which
 * scoreboard teams, keyed by name, cannot tell apart). They are on the player list but never ticked.
 */
final class RaidTestPlayers {
    /** The players made and not yet taken off: a test that fails half way leaves its players here. */
    private static final Set<ServerPlayer> LIVE = new HashSet<>();

    private RaidTestPlayers() {}

    /** Takes off every test player still on the server, so a failed test's players do not count in later batches. */
    static void leaveAll() {
        for (ServerPlayer p : List.copyOf(LIVE)) leave(p);
    }

    /** A player standing at {@code x, y, z} in the test's coordinates. */
    static ServerPlayer at(GameTestHelper h, double x, double y, double z) {
        UUID id = UUID.randomUUID();
        ServerPlayer player = join(h.getLevel(), new GameProfile(id, "rt-" + id.toString().substring(0, 8)));
        Vec3 at = h.absoluteVec(new Vec3(x, y, z));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return neutral(player);
    }

    /** Logs a player in; one who was on the server before comes back as they were saved. */
    private static ServerPlayer join(ServerLevel level, GameProfile profile) {
        MinecraftServer server = level.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        LIVE.add(player);
        return player;
    }

    /** {@code player}'s connection is lost, whatever they have open left as it is, and they log in again. */
    static ServerPlayer relog(ServerPlayer player) {
        LIVE.remove(player);
        player.disconnect();
        player.server.getPlayerList().remove(player);
        return join(player.serverLevel(), player.getGameProfile());
    }

    /**
     * Fixes a test player's difficulty where they count as one plain player (#87: count factor 1, elites at their full
     * share), so the director's numbers come out as the tests expect. Tests of difficulty itself set their own.
     */
    static ServerPlayer neutral(ServerPlayer player) {
        PlayerDifficulty.fix(player, OptionalDouble.of(RaidConfig.difficulty().neutral()));
        return player;
    }

    /** Closes whatever the player has open and takes them off the server. */
    static void leave(ServerPlayer player) {
        LIVE.remove(player);
        // A player respawned is a new object on the list; the old one is already off it.
        if (player.server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        player.closeContainer();
        player.server.getPlayerList().remove(player);
    }

    /** A scoreboard team of its own with these players on it. */
    static PlayerTeam team(ServerPlayer... players) {
        Scoreboard scoreboard = players[0].server.getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("rt" + UUID.randomUUID().toString().substring(0, 8));
        for (ServerPlayer p : players) scoreboard.addPlayerToTeam(p.getScoreboardName(), team);
        return team;
    }

    static void removeTeam(PlayerTeam team, MinecraftServer server) {
        server.getScoreboard().removePlayerTeam(team);
    }
}
