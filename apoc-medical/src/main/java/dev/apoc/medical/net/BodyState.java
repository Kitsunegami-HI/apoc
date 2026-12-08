package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * What a player's client knows of their own body: every part's health and state, the wounds on it, the pain, and what
 * the body allows. Sent to that player only, when it changes ({@link BodySync}); the HUD draws it and the client holds
 * back a sprint it does not allow. The server's body stays the only true record.
 *
 * @param canSprint no disabled leg, not out of breath, not downed
 */
public record BodyState(List<PartState> parts, float pain, boolean downed, boolean canSprint, boolean breathless)
        implements CustomPacketPayload {
    public static final Type<BodyState> TYPE = new Type<>(ApocMedical.id("body_state"));

    /** One part: its health and maximum, whether it is heavily hurt, and its wounds. */
    public record PartState(float hp, float max, boolean heavy, List<WoundState> wounds) {
        static final StreamCodec<RegistryFriendlyByteBuf, PartState> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, PartState::hp,
                ByteBufCodecs.FLOAT, PartState::max,
                ByteBufCodecs.BOOL, PartState::heavy,
                WoundState.STREAM_CODEC.apply(ByteBufCodecs.list()), PartState::wounds,
                PartState::new);

        public boolean disabled() {
            return hp <= 0;
        }
    }

    /** One wound: which injury, how bad, whether treated. */
    public record WoundState(ResourceLocation injury, float severity, boolean treated) {
        static final StreamCodec<RegistryFriendlyByteBuf, WoundState> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, WoundState::injury,
                ByteBufCodecs.FLOAT, WoundState::severity,
                ByteBufCodecs.BOOL, WoundState::treated,
                WoundState::new);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, BodyState> STREAM_CODEC = StreamCodec.composite(
            PartState.STREAM_CODEC.apply(ByteBufCodecs.list()), BodyState::parts,
            ByteBufCodecs.FLOAT, BodyState::pain,
            ByteBufCodecs.BOOL, BodyState::downed,
            ByteBufCodecs.BOOL, BodyState::canSprint,
            ByteBufCodecs.BOOL, BodyState::breathless,
            BodyState::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
