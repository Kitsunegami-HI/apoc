package dev.apoc.raid.supply;

import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A plane flies over ({@code apoc_raid:flyover}): every client in the dimension makes its sound where it is. */
public record Flyover(Vec3 from, Vec3 to, int ticks) implements CustomPacketPayload {
    public static final Type<Flyover> TYPE = new Type<>(ApocRaid.id("flyover"));
    private static final StreamCodec<ByteBuf, Vec3> VEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
    public static final StreamCodec<ByteBuf, Flyover> STREAM_CODEC = StreamCodec.composite(VEC, Flyover::from, VEC, Flyover::to,
            ByteBufCodecs.VAR_INT, Flyover::ticks, Flyover::new);

    /** What the client does with one; set by the client. */
    public static Consumer<Flyover> clientHandler = flyover -> {};

    Flyover(Flight flight) {
        this(flight.from(), flight.to(), flight.ticks());
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, STREAM_CODEC, (flyover, context) -> context.enqueueWork(() -> clientHandler.accept(flyover)));
    }

    @Override
    public Type<Flyover> type() {
        return TYPE;
    }
}
