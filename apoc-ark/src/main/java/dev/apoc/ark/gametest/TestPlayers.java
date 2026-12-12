package dev.apoc.ark.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/**
 * Players who really join the server, in survival: {@code GameTestHelper}'s mock players always answer that they are in
 * creative. Their connection is an embedded channel, so whatever the server sends them is kept, not sent anywhere.
 */
public final class TestPlayers {
    private TestPlayers() {}

    /**
     * A new player (a fresh id: the server has never seen them) joining the server, as a client logging in does. They
     * are put into {@code level} before joining; where they end up is the server's call (the world spawn, or aboard).
     *
     * @param beforeJoining run on the player before they join: to make them a returning player, say
     */
    public static ServerPlayer join(ServerLevel level, Consumer<ServerPlayer> beforeJoining) {
        return join(level, new GameProfile(UUID.randomUUID(), "test-player"), beforeJoining);
    }

    /** As {@link #join(ServerLevel, Consumer)}, under {@code name}: for tests that find players by name. */
    public static ServerPlayer join(ServerLevel level, String name, Consumer<ServerPlayer> beforeJoining) {
        return join(level, new GameProfile(UUID.randomUUID(), name), beforeJoining);
    }

    private static ServerPlayer join(ServerLevel level, GameProfile profile, Consumer<ServerPlayer> beforeJoining) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        beforeJoining.accept(player);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** Whether {@code player} has got the milestone {@code id} ({@code ArkMilestones}), which there must be. */
    static boolean has(ServerPlayer player, ResourceLocation id) {
        AdvancementHolder milestone = player.server.getAdvancements().get(id);
        if (milestone == null) throw new IllegalStateException("there is no milestone " + id);
        return player.getAdvancements().getOrStartProgress(milestone).isDone();
    }

    /** One who has logged out logs in again. */
    static ServerPlayer rejoin(ServerPlayer left) {
        return join(left.serverLevel(), left.getGameProfile(), p -> {});
    }

    /** The player logs out. */
    static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }
}
