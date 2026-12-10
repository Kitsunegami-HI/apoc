package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.client.ClientTreatment;
import dev.apoc.medical.drug.Treatments;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * The packets of using a drug from the medical screen (#135; {@link Treatments}). From the client: use a slot's drug on
 * a part of someone ({@link UseOnPart}), stop it ({@link Cancel}), answer someone's request ({@link Answer}). To the
 * client, for the screen: someone asks to treat you ({@link Asked}), a use began or ended ({@link Under}). Parts go by
 * id, items by registry; a part the server does not know is refused.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class TreatPackets {
    private TreatPackets() {}

    /** Use the drug in inventory {@code slot} on {@code part} of the player with entity id {@code patient} (one's own for oneself). */
    public record UseOnPart(int patient, int slot, String part) implements CustomPacketPayload {
        public static final Type<UseOnPart> TYPE = new Type<>(ApocMedical.id("use_on_part"));
        static final StreamCodec<RegistryFriendlyByteBuf, UseOnPart> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, UseOnPart::patient,
                ByteBufCodecs.VAR_INT, UseOnPart::slot,
                ByteBufCodecs.STRING_UTF8, UseOnPart::part,
                UseOnPart::new);

        @Override
        public Type<UseOnPart> type() {
            return TYPE;
        }
    }

    /** Stop one's use under way, keeping the drug. */
    public record Cancel() implements CustomPacketPayload {
        public static final Type<Cancel> TYPE = new Type<>(ApocMedical.id("cancel_treatment"));
        static final StreamCodec<RegistryFriendlyByteBuf, Cancel> STREAM_CODEC = StreamCodec.unit(new Cancel());

        @Override
        public Type<Cancel> type() {
            return TYPE;
        }
    }

    /** The answer to the request of the player with entity id {@code user}. */
    public record Answer(int user, boolean yes) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ApocMedical.id("answer_treatment"));
        static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Answer::user,
                ByteBufCodecs.BOOL, Answer::yes,
                Answer::new);

        @Override
        public Type<Answer> type() {
            return TYPE;
        }
    }

    /**
     * The player with entity id {@code user} asks to use {@code item} on your {@code part}; the request lasts
     * {@code seconds}, 0 when they have taken it back.
     *
     * @param stage the overdose stage it would bring you to ({@code Overdose}: 3 the heart faltering, 4 lethal); from 3 on
     *              you are asked every time
     */
    public record Asked(int user, Item item, String part, int stage, int seconds) implements CustomPacketPayload {
        public static final Type<Asked> TYPE = new Type<>(ApocMedical.id("treatment_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, Asked> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Asked::user,
                ByteBufCodecs.registry(Registries.ITEM), Asked::item,
                ByteBufCodecs.STRING_UTF8, Asked::part,
                ByteBufCodecs.VAR_INT, Asked::stage,
                ByteBufCodecs.VAR_INT, Asked::seconds,
                Asked::new);

        @Override
        public Type<Asked> type() {
            return TYPE;
        }
    }

    /**
     * A use from the screen: {@code user} uses {@code item} on {@code part} of {@code patient} (entity ids; -1 for a patient
     * gone), taking {@code length} ticks from now; 0 when it ended (done or stopped). Sent to both.
     */
    public record Under(int user, int patient, Item item, String part, int length) implements CustomPacketPayload {
        public static final Type<Under> TYPE = new Type<>(ApocMedical.id("treatment"));
        static final StreamCodec<RegistryFriendlyByteBuf, Under> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Under::user,
                ByteBufCodecs.VAR_INT, Under::patient,
                ByteBufCodecs.registry(Registries.ITEM), Under::item,
                ByteBufCodecs.STRING_UTF8, Under::part,
                ByteBufCodecs.VAR_INT, Under::length,
                Under::new);

        @Override
        public Type<Under> type() {
            return TYPE;
        }
    }

    /** New packets of their own channel version; apoc-medical's older ones are in {@link BodySync}. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned("1")
                .playToServer(UseOnPart.TYPE, UseOnPart.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user) Treatments.request(user, p.patient(), p.slot(), Part.byId(p.part()));
                })
                .playToServer(Cancel.TYPE, Cancel.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user) Treatments.cancel(user);
                })
                .playToServer(Answer.TYPE, Answer.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer patient) Treatments.answer(patient, p.user(), p.yes());
                })
                .playToClient(Asked.TYPE, Asked.STREAM_CODEC, (p, context) -> ClientTreatment.asked(p))
                .playToClient(Under.TYPE, Under.STREAM_CODEC, (p, context) -> ClientTreatment.under(p));
    }
}
