package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.illness.Symptom;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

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

    /**
     * One part: its health and maximum, its maximum with nothing taken off it ({@code full}: surgery off a surgery bed takes
     * a share), whether it is heavily hurt, whether it is a limb that has come off or a prosthetic in the place of one, and
     * its wounds. A disabled limb can be free of its limp or tremor while a drug works.
     */
    public record PartState(float hp, float max, float full, boolean heavy, boolean severed, boolean prosthetic,
            boolean limpOrTremor, List<WoundState> wounds) {
        private static final StreamCodec<RegistryFriendlyByteBuf, List<WoundState>> WOUNDS = WoundState.STREAM_CODEC.apply(ByteBufCodecs.list());
        static final StreamCodec<RegistryFriendlyByteBuf, PartState> STREAM_CODEC = StreamCodec.of(
                (buf, s) -> {
                    buf.writeFloat(s.hp);
                    buf.writeFloat(s.max);
                    buf.writeFloat(s.full);
                    buf.writeBoolean(s.heavy);
                    buf.writeBoolean(s.severed);
                    buf.writeBoolean(s.prosthetic);
                    buf.writeBoolean(s.limpOrTremor);
                    WOUNDS.encode(buf, s.wounds);
                },
                buf -> new PartState(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(),
                        buf.readBoolean(), buf.readBoolean(), WOUNDS.decode(buf)));

        /** A part none of whose maximum is taken off. */
        public PartState(float hp, float max, boolean heavy, List<WoundState> wounds) {
            this(hp, max, max, heavy, false, false, false, wounds);
        }

        /** Whether it has the wound {@code injury}. */
        public boolean has(ResourceLocation injury) {
            for (WoundState w : wounds) if (w.injury().equals(injury)) return true;
            return false;
        }

        public boolean disabled() {
            return hp <= 0;
        }

        /** Whether surgery off a surgery bed has taken some of its maximum away (to a hundredth, as it is sent). */
        public boolean reduced() {
            return max < full - 0.005f;
        }
    }

    /**
     * Downed, unconscious or blacked out, and the lethal wound. Clocks in whole seconds, so the state changes once a
     * second rather than every tick.
     *
     * @param downedSeconds seconds left before bleeding out while down
     * @param faintSeconds  seconds left before waking from a temporary blackout (0 when not fainted)
     * @param lethalSeconds seconds left before the lethal wound drains away once up (0 while down)
     * @param rescue        how far along getting this player up or waking them is, 0–1
     */
    public record DownState(boolean downed, boolean unconscious, int downedSeconds, int faintSeconds, boolean lethal, int lethalSeconds, boolean stabilized, float rescue) {
        public static final DownState NONE = new DownState(false, false, 0, 0, false, 0, false, 0);
        static final StreamCodec<RegistryFriendlyByteBuf, DownState> STREAM_CODEC = StreamCodec.of(
                (buf, s) -> {
                    buf.writeBoolean(s.downed);
                    buf.writeBoolean(s.unconscious);
                    buf.writeVarInt(s.downedSeconds);
                    buf.writeVarInt(s.faintSeconds);
                    buf.writeBoolean(s.lethal);
                    buf.writeVarInt(s.lethalSeconds);
                    buf.writeBoolean(s.stabilized);
                    buf.writeFloat(s.rescue);
                },
                buf -> new DownState(buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean(), buf.readVarInt(), buf.readBoolean(), buf.readFloat()));
    }

    /**
     * What the player feels and may do.
     *
     * @param pain      pain felt (wounds' pain less what drugs take away)
     * @param canSprint not both legs disabled, not out of breath, not downed
     * @param rescuing  how far along getting someone else up is, 0–1; 0 when not helping anyone
     * @param symptoms  of what they are not told about
     * @param nearOverdose whether what they have taken is near too much, or past it: for those who know what to look for
     */
    public record Feel(float pain, boolean canSprint, boolean breathless, float rescuing, Symptoms symptoms, boolean nearOverdose) {
        static final StreamCodec<RegistryFriendlyByteBuf, Feel> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Feel::pain,
                ByteBufCodecs.BOOL, Feel::canSprint,
                ByteBufCodecs.BOOL, Feel::breathless,
                ByteBufCodecs.FLOAT, Feel::rescuing,
                Symptoms.STREAM_CODEC, Feel::symptoms,
                ByteBufCodecs.BOOL, Feel::nearOverdose,
                Feel::new);

        /** Of one who has not taken too much. */
        public Feel(float pain, boolean canSprint, boolean breathless, float rescuing, Symptoms symptoms) {
            this(pain, canSprint, breathless, rescuing, symptoms, false);
        }
    }

    /**
     * Symptoms, whose causes stay hidden (decision 47).
     *
     * @param felt   which, and how bad; aches are in the pain instead
     * @param drowsy how drowsy drugs make the player (the edge of sight darkens)
     * @param calm   how much a sedative steadies the view
     * @param blur   how far the drug itself blurs sight
     */
    public record Symptoms(Map<Symptom, Integer> felt, float drowsy, float calm, float blur) {
        public Symptoms(Map<Symptom, Integer> felt, float drowsy) {
            this(felt, drowsy, 0, 0);
        }

        public static final Symptoms NONE = new Symptoms(Map.of(), 0);
        static final StreamCodec<RegistryFriendlyByteBuf, Symptoms> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(n -> new EnumMap<>(Symptom.class), NeoForgeStreamCodecs.enumCodec(Symptom.class), ByteBufCodecs.VAR_INT), Symptoms::felt,
                ByteBufCodecs.FLOAT, Symptoms::drowsy,
                ByteBufCodecs.FLOAT, Symptoms::calm,
                ByteBufCodecs.FLOAT, Symptoms::blur,
                Symptoms::new);

        /** How bad {@code symptom} is; 0 for not at all. */
        public int level(Symptom symptom) {
            return felt.getOrDefault(symptom, 0);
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
