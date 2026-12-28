package dev.apoc.facility.reactor;

import dev.apoc.facility.ApocFacility;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Reactors on the wire, and what a client knows of them: where, and how far each has gone. Light, sound, smoke and sky are its own business. */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class ReactorPayloads {
    /** On the client, by the source. */
    private static final Map<BlockPos, Known> KNOWN = new ConcurrentHashMap<>();

    /** What a client knows of one. */
    public record Known(Sight sight, Course course) {}

    private ReactorPayloads() {}

    record Told(BlockPos source, Sight sight, Course course) implements CustomPacketPayload {
        static final Type<Told> TYPE = new Type<>(ApocFacility.id("reactor"));
        static final StreamCodec<ByteBuf, Told> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Told::source, ByteBufCodecs.fromCodec(Sight.CODEC), Told::sight,
                ByteBufCodecs.fromCodec(Course.CODEC), Told::course, Told::new);

        @Override
        public Type<Told> type() {
            return TYPE;
        }
    }

    record Gone(BlockPos source) implements CustomPacketPayload {
        static final Type<Gone> TYPE = new Type<>(ApocFacility.id("reactor_gone"));
        static final StreamCodec<ByteBuf, Gone> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Gone::source, Gone::new);

        @Override
        public Type<Gone> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocFacility.MODID).versioned("1")
                .playToClient(Told.TYPE, Told.STREAM_CODEC, (told, context) -> KNOWN.put(told.source(), new Known(told.sight(), told.course())))
                .playToClient(Gone.TYPE, Gone.STREAM_CODEC, (gone, context) -> KNOWN.remove(gone.source()));
    }

    static void tell(ServerPlayer player, Reactor r, Course shown) {
        if (player.connection != null && player.connection.hasChannel(Told.TYPE)) PacketDistributor.sendToPlayer(player, new Told(r.source, r.sight, shown));
    }

    static void gone(ServerLevel level, Reactor r) {
        for (ServerPlayer player : level.players()) {
            if (r.told.contains(player.getUUID()) && player.connection != null && player.connection.hasChannel(Gone.TYPE)) PacketDistributor.sendToPlayer(player, new Gone(r.source));
        }
    }

    // ---- On the client.

    public static Map<BlockPos, Known> known() {
        return KNOWN;
    }

    /** How far the one whose source is there has gone. */
    public static Course course(BlockPos source) {
        Known known = KNOWN.get(source);
        return known == null ? Course.QUIET : known.course();
    }
}
