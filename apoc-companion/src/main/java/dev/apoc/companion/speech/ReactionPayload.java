package dev.apoc.companion.speech;

import dev.apoc.companion.ApocCompanion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A sound a companion makes with no words ({@link Reactions}), to play from her: who (her network id), which (a sound
 * event, as {@code namespace:path}; "" for falling silent), how sure it is to be heard over what she is making, and how
 * long it runs.
 */
public record ReactionPayload(int speaker, String sound, int priority, int ticks) implements CustomPacketPayload {
    public static final Type<ReactionPayload> TYPE = new Type<>(ApocCompanion.id("reaction"));
    public static final StreamCodec<ByteBuf, ReactionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ReactionPayload::speaker,
            ByteBufCodecs.STRING_UTF8, ReactionPayload::sound,
            ByteBufCodecs.VAR_INT, ReactionPayload::priority,
            ByteBufCodecs.VAR_INT, ReactionPayload::ticks,
            ReactionPayload::new);

    @Override
    public Type<ReactionPayload> type() {
        return TYPE;
    }
}
