package dev.apoc.trade.commission;

import dev.apoc.trade.ApocTrade;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What a player has taken on, as their status panel shows it wherever they are ({@code client.CommissionPanel}): the client
 * asks ({@link Ask}) about once a second while the panel is up, as it does for the balance.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public record CommissionsShown(List<CommissionView> taken) implements CustomPacketPayload {
    public static final Type<CommissionsShown> TYPE = new Type<>(ApocTrade.id("commissions"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CommissionsShown> STREAM_CODEC =
            CommissionView.STREAM_CODEC.apply(ByteBufCodecs.list()).map(CommissionsShown::new, CommissionsShown::taken);
    /** The fewest ticks between two answers to one player: a client asking more often is answered no more often. */
    private static final int ANSWER_TICKS = 10;
    private static final Map<ServerPlayer, Integer> ANSWERED = new WeakHashMap<>();

    /** The client asks for {@code CommissionsShown}. */
    public record Ask() implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ApocTrade.id("commissions_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.unit(new Ask());

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    @Override
    public Type<CommissionsShown> type() {
        return TYPE;
    }

    private static void asked(ServerPlayer player) {
        int now = player.server.getTickCount();
        Integer last = ANSWERED.get(player);
        if (last != null && now - last < ANSWER_TICKS && now >= last) return;
        ANSWERED.put(player, now);
        if (player.connection != null && player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, new CommissionsShown(CommissionView.taken(player)));
    }

    /** The client handler reaches the client class inside a lambda, so a dedicated server never loads it. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) asked(player);
        }));
        r.playToClient(TYPE, STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.CommissionPanel.shown(p)));
    }
}
