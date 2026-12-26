package dev.apoc.medical.net;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.drug.Treatments;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Looking at someone else's body (#135): a player with the medical screen open on another one near (a player, or a
 * non-player with a body) is sent that one's {@link BodyState}, every half second while they stay near. Nobody else is
 * sent it.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class BodyWatch {
    /** The action posted before looking at someone. */
    public static final ResourceLocation ACTION = ApocMedical.id("look_at_body");
    /** {@link Look#patient} for nobody (any more). */
    public static final int NOBODY = -1;
    private static final int EVERY = 10;

    /** Whom each player is looking at. */
    private static final Map<UUID, UUID> LOOKING = new HashMap<>();

    private BodyWatch() {}

    /** From the client: the screen is open on the one with entity id {@code patient}, or shut ({@link #NOBODY}). */
    public record Look(int patient) implements CustomPacketPayload {
        public static final Type<Look> TYPE = new Type<>(ApocMedical.id("look_at_body"));
        static final StreamCodec<RegistryFriendlyByteBuf, Look> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Look::patient, Look::new);

        @Override
        public Type<Look> type() {
            return TYPE;
        }
    }

    /** To the client: the body of the one with entity id {@code patient}. */
    public record Seen(int patient, BodyState body) implements CustomPacketPayload {
        public static final Type<Seen> TYPE = new Type<>(ApocMedical.id("body_seen"));
        static final StreamCodec<RegistryFriendlyByteBuf, Seen> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Seen::patient,
                BodyState.STREAM_CODEC, Seen::body,
                Seen::new);

        @Override
        public Type<Seen> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned("3")
                .playToServer(Look.TYPE, Look.STREAM_CODEC, (look, context) -> {
                    if (context.player() instanceof ServerPlayer viewer) look(viewer, look.patient());
                })
                .playToClient(Seen.TYPE, Seen.STREAM_CODEC, (seen, context) -> ClientBody.setSeen(seen));
    }

    /** {@code viewer} looks at the one with entity id {@code patientId} from now on, instead of anyone before. */
    public static void look(ServerPlayer viewer, int patientId) {
        LOOKING.remove(viewer.getUUID());
        if (viewer.serverLevel().getEntity(patientId) instanceof LivingEntity patient && Bodies.has(patient) && patient != viewer
                && PlayerActionEvent.allowed(viewer, ACTION) && show(viewer, patient)) {
            LOOKING.put(viewer.getUUID(), patient.getUUID());
        }
    }

    /** Sends {@code viewer} what they see of {@code patient}; whether they are near enough to see anything. */
    private static boolean show(@Nullable ServerPlayer viewer, @Nullable LivingEntity patient) {
        if (viewer == null || patient == null || !Bodies.has(patient) || !Treatments.near(viewer, patient)) return false;
        BodySync.sendTo(viewer, new Seen(patient.getId(), BodySync.state(patient, Bodies.of(patient))));
        return true;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        LOOKING.entrySet().removeIf(e -> {
            ServerPlayer viewer = event.getServer().getPlayerList().getPlayer(e.getKey());
            return !show(viewer, viewer == null ? null : viewer.serverLevel().getEntity(e.getValue()) instanceof LivingEntity patient ? patient : null);
        });
    }

    /** The table belongs to the server that kept it. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LOOKING.clear();
    }
}
