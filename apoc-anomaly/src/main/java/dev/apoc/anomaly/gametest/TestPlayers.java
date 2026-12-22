package dev.apoc.anomaly.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.anomaly.ApocAnomaly;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Players for the GameTests: in survival, on the player list. They do not tick, so what moves one by its own speed does
 * not. Tests take theirs off when done; any still there {@link #LIFETIME} ticks after joining is taken off here.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class TestPlayers {
    /** Longer than any test that uses one runs. */
    static final int LIFETIME = 600;
    private static final Map<ServerPlayer, Integer> JOINED = new HashMap<>();

    private TestPlayers() {}

    /** One at {@code at} (relative to the test). Take it off with {@link #leave}. */
    static ServerPlayer join(GameTestHelper h, Vec3 at) {
        MinecraftServer server = h.getLevel().getServer();
        UUID id = UUID.randomUUID();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "an-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Its client said nothing of what it takes: without this, what a relic tells it (relic/Shown) is refused.
        ChannelAttributes.getOrCreateAdHocChannels(connection).add(SyncAttachmentsPayload.TYPE.id());
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        // They do not tick, so it would never run out.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        JOINED.put(player, server.getTickCount());
        Vec3 world = h.absoluteVec(at);
        player.moveTo(world.x, world.y, world.z, 0, 0);
        return player;
    }

    /** One a test still waits with, for what takes as long as it takes: their {@link #LIFETIME} begins again. */
    static void stays(ServerPlayer player) {
        JOINED.replace(player, player.server.getTickCount());
    }

    static void leave(ServerPlayer player) {
        JOINED.remove(player);
        if (player.server.getPlayerList().getPlayers().contains(player)) player.server.getPlayerList().remove(player);
    }

    /**
     * Takes off everybody there is, those the libraries' own tests leave about too: for a test that needs nobody near,
     * alone in its batch.
     */
    static void leaveAll(MinecraftServer server) {
        JOINED.clear();
        List.copyOf(server.getPlayerList().getPlayers()).forEach(server.getPlayerList()::remove);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (JOINED.isEmpty()) return;
        List<ServerPlayer> late = JOINED.entrySet().stream().filter(e -> event.getServer().getTickCount() - e.getValue() > LIFETIME).map(Map.Entry::getKey).toList();
        late.forEach(TestPlayers::leave);
    }
}
