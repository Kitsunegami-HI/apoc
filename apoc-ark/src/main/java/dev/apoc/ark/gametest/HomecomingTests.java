package dev.apoc.ark.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Homecoming;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.event.SortieEvent;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/** The end of a story ({@link Homecoming}): who sees it, and when. What is seen is in the client's {@code HomecomingScenes}. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class HomecomingTests {
    private HomecomingTests() {}

    /** What has been sent to {@code player} of it since the last call. */
    private static List<Homecoming.Show> shown(ServerPlayer player) {
        player.connection.resumeFlushing();
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<Homecoming.Show> shown = new ArrayList<>();
        for (Object message; (message = channel.readOutbound()) != null; ) {
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof Homecoming.Show show) shown.add(show);
        }
        return shown;
    }

    private static void extracts(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), ApocArk.id("gametest")));
    }

    /** A story has it coming, he dies, and comes back; his next extraction ends so, and the one after that does not. */
    @GameTest(template = "gametest/empty")
    public static void theNextExtractionEndsSo(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(Homecoming.Show.TYPE.id());
        extracts(player);
        h.assertTrue(shown(player).isEmpty() && !Homecoming.due(player), "it is shown though no story has it coming");
        Reward.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString("{\"type\": \"apoc_ark:homecoming\"}")).getOrThrow().grant(player);
        h.assertTrue(shown(player).isEmpty() && Homecoming.due(player), "it is shown at once, or not coming");
        player.hasChangedDimension();
        player.kill();
        ServerPlayer again = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        ChannelAttributes.getOrCreateAdHocChannels(again.connection.getConnection()).add(Homecoming.Show.TYPE.id());
        h.assertTrue(Homecoming.due(again), "dead and back again he has it coming no more");
        shown(again);
        extracts(again);
        h.assertValueEqual(shown(again), List.of(new Homecoming.Show(false)), "shown as he extracts");
        extracts(again);
        h.assertTrue(shown(again).isEmpty() && !Homecoming.due(again), "it is shown a second time");
        again.server.getPlayerList().remove(again);
        h.succeed();
    }
}
