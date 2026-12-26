package dev.apoc.instance.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/** Players who really join the server, in survival; what the server sends them is kept in their connection, an embedded channel. */
final class TestPlayers {
    private TestPlayers() {}

    static ServerPlayer join(MinecraftServer server) {
        UUID id = UUID.randomUUID();
        return join(server, new GameProfile(id, "in-" + id.toString().substring(0, 8)));
    }

    /** One who has left logs in again. */
    static ServerPlayer rejoin(ServerPlayer left) {
        return join(left.server, left.getGameProfile());
    }

    private static ServerPlayer join(MinecraftServer server, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static void leave(ServerPlayer player) {
        if (player.server.getPlayerList().getPlayers().contains(player)) player.server.getPlayerList().remove(player);
    }
}
