package dev.apoc.trade.insurance;

import dev.apoc.trade.ApocTrade;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Tells a client the number of its player's policy now, so that it can tell what is insured from what was ({@link Insured}). */
@EventBusSubscriber(modid = ApocTrade.MODID)
public record InsurancePeriod(int period) implements CustomPacketPayload {
    public static final Type<InsurancePeriod> TYPE = new Type<>(ApocTrade.id("insurance_period"));
    public static final StreamCodec<ByteBuf, InsurancePeriod> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(InsurancePeriod::new, InsurancePeriod::period);

    @Override
    public Type<InsurancePeriod> type() {
        return TYPE;
    }

    static void tell(ServerPlayer player) {
        if (player.connection != null && player.connection.hasChannel(TYPE)) {
            PacketDistributor.sendToPlayer(player, new InsurancePeriod(Insurance.get(player.server).period(player.getUUID())));
        }
    }

    /** The client handler reaches the client class inside a lambda, so a dedicated server never loads it. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.InsuredLine.period(p.period())));
    }
}
