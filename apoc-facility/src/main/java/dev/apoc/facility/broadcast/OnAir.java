package dev.apoc.facility.broadcast;

import dev.apoc.facility.ApocFacility;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * What the loudspeakers of a town say now: the client plays it from those it knows of round its player.
 *
 * @param sound  {@link Broadcast.Take#sound}
 * @param centre the town's middle, from where it goes out
 * @param radius how far the town reaches, in blocks
 * @param age    ticks since it began; below 0, it is still to begin
 * @param ticks  how long it runs
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public record OnAir(ResourceLocation sound, ChunkPos centre, int radius, int age, int ticks) implements CustomPacketPayload {
    public static final Type<OnAir> TYPE = new Type<>(ApocFacility.id("on_air"));
    public static final StreamCodec<ByteBuf, OnAir> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, OnAir::sound,
            ByteBufCodecs.VAR_LONG.map(ChunkPos::new, ChunkPos::toLong), OnAir::centre,
            ByteBufCodecs.VAR_INT, OnAir::radius,
            ByteBufCodecs.VAR_INT, OnAir::age,
            ByteBufCodecs.VAR_INT, OnAir::ticks,
            OnAir::new);

    @Override
    public Type<OnAir> type() {
        return TYPE;
    }

    /** The client's class is reached inside the lambda alone, so a dedicated server never loads it. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocFacility.MODID).versioned("1").playToClient(TYPE, STREAM_CODEC, (told, context) -> dev.apoc.facility.client.LoudspeakerSounds.hear(told));
    }
}
