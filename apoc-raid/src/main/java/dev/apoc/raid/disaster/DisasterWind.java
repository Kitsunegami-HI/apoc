package dev.apoc.raid.disaster;

import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * The sound a disaster keeps up (a storm's wind), for one player: the client loops it, easing to {@code volume}, quieter
 * under a roof. Sent when it changes. Optional: a client without apoc-raid still joins and hears nothing.
 *
 * @param sound  the sound event; empty to let it die away
 * @param volume 0-1
 */
public record DisasterWind(Optional<ResourceLocation> sound, float volume) implements CustomPacketPayload {
    public static final DisasterWind STILL = new DisasterWind(Optional.empty(), 0);
    public static final Type<DisasterWind> TYPE = new Type<>(ApocRaid.id("disaster_wind"));
    public static final StreamCodec<ByteBuf, DisasterWind> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), DisasterWind::sound,
            ByteBufCodecs.FLOAT, DisasterWind::volume,
            DisasterWind::new);

    @Override
    public Type<DisasterWind> type() {
        return TYPE;
    }
}
