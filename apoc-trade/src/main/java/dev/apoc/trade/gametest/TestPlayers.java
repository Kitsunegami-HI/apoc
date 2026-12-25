package dev.apoc.trade.gametest;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Players and small helpers for the GameTests. */
final class TestPlayers {
    private TestPlayers() {}

    /** A survival player logging in to the test's level now, with a name of its own (commands pick it out by name). */
    static ServerPlayer join(GameTestHelper h) {
        return join(h, UUID.randomUUID());
    }

    /** As {@link #join(GameTestHelper)}, for the player with this UUID: logging in fires the login event. */
    static ServerPlayer join(GameTestHelper h, UUID id) {
        MinecraftServer server = h.getLevel().getServer();
        String name = "tt-" + id.toString().substring(0, 8);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // TaCZ sends its gun packs to whoever joins, and takes it ill if they cannot be taken (the compat tests).
        if (ModList.get().isLoaded("tacz")) NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }

    /** Takes the player off the server again: from now on they are offline. */
    static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    /** Whether the player has the advancement. */
    static boolean has(ServerPlayer player, ResourceLocation advancement) {
        return player.getAdvancements().getOrStartProgress(player.server.getAdvancements().get(advancement)).isDone();
    }

    /** An operator's command source (permission level 4) whose output is dropped. */
    static CommandSourceStack operator(GameTestHelper h) {
        return h.getLevel().getServer().createCommandSourceStack().withPermission(4).withSuppressedOutput();
    }

    static void run(GameTestHelper h, String command) {
        MinecraftServer server = h.getLevel().getServer();
        server.getCommands().performPrefixedCommand(operator(h), command);
    }

    /** The selector for exactly this player, for commands. */
    static String select(ServerPlayer player) {
        return "@a[name=" + player.getGameProfile().getName() + ",limit=1]";
    }

    static <T> T parse(GameTestHelper h, Codec<T> codec, String json) {
        return codec.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString(json))
                .getOrThrow(message -> new IllegalStateException("could not parse " + json + ": " + message));
    }
}
