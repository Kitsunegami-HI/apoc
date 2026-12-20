package dev.apoc.companion.speech;

import dev.apoc.companion.ApocCompanion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A line a companion says, to show as a subtitle: who says it (her network id and name), the line (a translation key,
 * with what fills its {@code {placeholders}}), whether quietly, and for how long; and her recording of it to play with it,
 * if it is voiced ({@link VoiceTable}), with how sure it is to be heard over what she is saying ({@link Reactions}).
 *
 * @param names    the placeholders filled, without their braces
 * @param values   what fills each, in the same order
 * @param voice    the recording's sound event, as {@code namespace:path}; "" for a line shown only
 * @param priority how sure it is to be heard over another sound of hers ({@link Reactions#LINE} and the like)
 */
public record SubtitlePayload(int speaker, Component name, String key, List<String> names, List<Component> values, boolean quiet, int ticks,
                              String voice, int priority)
        implements CustomPacketPayload {
    public static final Type<SubtitlePayload> TYPE = new Type<>(ApocCompanion.id("subtitle"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SubtitlePayload> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.speaker());
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.name());
        buf.writeUtf(p.key());
        buf.writeVarInt(p.names().size());
        for (int i = 0; i < p.names().size(); i++) {
            buf.writeUtf(p.names().get(i));
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.values().get(i));
        }
        buf.writeBoolean(p.quiet());
        buf.writeVarInt(p.ticks());
        buf.writeUtf(p.voice());
        buf.writeVarInt(p.priority());
    }, buf -> {
        int speaker = buf.readVarInt();
        Component name = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        String key = buf.readUtf();
        int n = buf.readVarInt();
        List<String> names = new ArrayList<>();
        List<Component> values = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            names.add(buf.readUtf());
            values.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf));
        }
        return new SubtitlePayload(speaker, name, key, names, values, buf.readBoolean(), buf.readVarInt(), buf.readUtf(), buf.readVarInt());
    });

    @Override
    public Type<SubtitlePayload> type() {
        return TYPE;
    }
}
