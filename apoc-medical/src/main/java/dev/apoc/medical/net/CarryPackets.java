package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.downed.Carry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Putting down whom one carries ({@link Carry}), from the client's use key: sneaking with the key anywhere (empty-handed
 * at the air, vanilla sends nothing), or the key on a surgery bed. Picking up needs none: it is the use key on someone,
 * which vanilla sends.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class CarryPackets {
    private CarryPackets() {}

    /** Put them down beside him. */
    public record PutDown() implements CustomPacketPayload {
        public static final Type<PutDown> TYPE = new Type<>(ApocMedical.id("put_down"));
        static final StreamCodec<RegistryFriendlyByteBuf, PutDown> STREAM_CODEC = StreamCodec.unit(new PutDown());

        @Override
        public Type<PutDown> type() {
            return TYPE;
        }
    }

    /** Lay them on the surgery bed at {@code bed} (either half). */
    public record Lay(BlockPos bed) implements CustomPacketPayload {
        public static final Type<Lay> TYPE = new Type<>(ApocMedical.id("lay_on_bed"));
        static final StreamCodec<RegistryFriendlyByteBuf, Lay> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Lay::bed, Lay::new);

        @Override
        public Type<Lay> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ApocMedical.MODID).versioned("1");
        registrar.playToServer(PutDown.TYPE, PutDown.STREAM_CODEC, (p, context) -> {
            if (context.player() instanceof ServerPlayer player) Carry.putDown(player);
        });
        registrar.playToServer(Lay.TYPE, Lay.STREAM_CODEC, (p, context) -> {
            if (context.player() instanceof ServerPlayer player) Carry.lay(player, p.bed());
        });
    }
}
