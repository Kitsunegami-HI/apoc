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
 * @param feel what the player feels and may do
 * @param down downed and the lethal wound
 */
public record BodyState(List<PartState> parts, Feel feel, DownState down) implements CustomPacketPayload {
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

    /**
     * Downed and the lethal wound. Clocks in whole seconds, so the state changes once a second rather than every tick.
     *
     * @param downedSeconds seconds left before bleeding out while down
     * @param lethalSeconds seconds left before the lethal wound drains away once up (0 while down)
     * @param rescue        how far along getting this player up is, 0–1
     */
    public record DownState(boolean downed, int downedSeconds, boolean lethal, int lethalSeconds, boolean stabilized, float rescue) {
        public static final DownState NONE = new DownState(false, 0, false, 0, false, 0);
        static final StreamCodec<RegistryFriendlyByteBuf, DownState> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, DownState::downed,
                ByteBufCodecs.VAR_INT, DownState::downedSeconds,
                ByteBufCodecs.BOOL, DownState::lethal,
                ByteBufCodecs.VAR_INT, DownState::lethalSeconds,
                ByteBufCodecs.BOOL, DownState::stabilized,
                ByteBufCodecs.FLOAT, DownState::rescue,
                DownState::new);
    }

    /**
     * What the player feels and may do.
     *
     * @param pain      pain felt (wounds' pain less what drugs take away)
     * @param canSprint not both legs disabled, not out of breath, not downed
     * @param rescuing  how far along getting someone else up is, 0–1; 0 when not helping anyone
     * @param symptoms  of what they are not told about
     */
    public record Feel(float pain, boolean canSprint, boolean breathless, float rescuing, Symptoms symptoms) {
        static final StreamCodec<RegistryFriendlyByteBuf, Feel> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Feel::pain,
                ByteBufCodecs.BOOL, Feel::canSprint,
                ByteBufCodecs.BOOL, Feel::breathless,
                ByteBufCodecs.FLOAT, Feel::rescuing,
                Symptoms.STREAM_CODEC, Feel::symptoms,
                Feel::new);
    }

    /**
     * Symptoms, whose causes stay hidden (decision 47).
     *
     * @param overdose the drug load's stage (0 none, 1 nausea, 2 vomiting and shaking, 3 the heart faltering, 4 lethal)
     * @param sickness what the infection does now (0 nothing, 1 fever, 2 wasting, 3 failing); an infection that does not
     *                 show yet is not sent
     * @param drowsy   how drowsy drugs make the player (the edge of sight darkens)
     */
    public record Symptoms(int overdose, int sickness, float drowsy) {
        public static final Symptoms NONE = new Symptoms(0, 0, 0);
        static final StreamCodec<RegistryFriendlyByteBuf, Symptoms> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Symptoms::overdose,
                ByteBufCodecs.VAR_INT, Symptoms::sickness,
                ByteBufCodecs.FLOAT, Symptoms::drowsy,
                Symptoms::new);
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
            Feel.STREAM_CODEC, BodyState::feel,
            DownState.STREAM_CODEC, BodyState::down,
            BodyState::new);

    public boolean downed() {
        return down.downed();
    }

    public float pain() {
        return feel.pain();
    }

    public boolean canSprint() {
        return feel.canSprint();
    }

    public boolean breathless() {
        return feel.breathless();
    }

    public float rescuing() {
        return feel.rescuing();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
