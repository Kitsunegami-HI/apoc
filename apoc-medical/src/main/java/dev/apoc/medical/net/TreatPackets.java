package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.client.ClientTreatment;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.DrugItem;
import dev.apoc.medical.drug.Treatments;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * The packets of using a drug from the medical screen (#135; {@link Treatments}). From the client: use a slot's drug on
 * a part of someone ({@link UseOnPart}), operate on them ({@link Operate}), stop it ({@link Cancel}). To the client, for the screen: a use began or ended
 * ({@link Under}). Parts go by id, items by registry; a part the server does not know is refused.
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

    /** Operate on {@code part} of the player with entity id {@code patient}, who lies on a surgery bed. */
    public record Operate(int patient, String part) implements CustomPacketPayload {
        public static final Type<Operate> TYPE = new Type<>(ApocMedical.id("operate"));
        static final StreamCodec<RegistryFriendlyByteBuf, Operate> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Operate::patient,
                ByteBufCodecs.STRING_UTF8, Operate::part,
                Operate::new);

        @Override
        public Type<Operate> type() {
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

    /** Undo a use the client started before the server could check it. Only the hand goes over the wire. */
    public record StopUse(InteractionHand hand) implements CustomPacketPayload {
        public static final Type<StopUse> TYPE = new Type<>(ApocMedical.id("stop_drug_use"));
        static final StreamCodec<RegistryFriendlyByteBuf, StopUse> STREAM_CODEC = StreamCodec.composite(
                NeoForgeStreamCodecs.enumCodec(InteractionHand.class), StopUse::hand, StopUse::new);

        public void stop(Player player) {
            if (player.getUsedItemHand() == hand && player.getUseItem().getItem() instanceof DrugItem) player.stopUsingItem();
        }

        @Override
        public Type<StopUse> type() {
            return TYPE;
        }
    }

    /** Give up while downed or unconscious, bleeding out immediately. */
    public record GiveUp() implements CustomPacketPayload {
        public static final Type<GiveUp> TYPE = new Type<>(ApocMedical.id("give_up"));
        static final StreamCodec<RegistryFriendlyByteBuf, GiveUp> STREAM_CODEC = StreamCodec.unit(new GiveUp());

        @Override
        public Type<GiveUp> type() {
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

    /**
     * On a separate channel version from {@link BodySync}. 2: whom to operate on, not which bed at.
     * 3: give up while downed. 4: stop a refused use in hand.
     */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned("4")
                .playToServer(UseOnPart.TYPE, UseOnPart.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user) Treatments.request(user, p.patient(), p.slot(), Part.byId(p.part()));
                })
                .playToServer(Operate.TYPE, Operate.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user) Treatments.operate(user, p.patient(), Part.byId(p.part()));
                })
                .playToServer(Cancel.TYPE, Cancel.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user) Treatments.cancel(user);
                })
                .playToServer(GiveUp.TYPE, GiveUp.STREAM_CODEC, (p, context) -> {
                    if (context.player() instanceof ServerPlayer user && Downed.is(user)) Downed.bleedOut(user);
                })
                .playToClient(StopUse.TYPE, StopUse.STREAM_CODEC, (p, context) -> p.stop(context.player()))
                .playToClient(Under.TYPE, Under.STREAM_CODEC, (p, context) -> ClientTreatment.under(p));
    }
}
