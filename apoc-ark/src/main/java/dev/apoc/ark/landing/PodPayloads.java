package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The pod screen on the wire: the server opens it at a pod, the client answers with the player's choice. */
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class PodPayloads {
    private PodPayloads() {}

    /**
     * Opens the pod screen: the map of the surface round the ark's anchor, the landing area outlined.
     *
     * @param pod        the pod block used, sent back with the choice
     * @param area       the landing area: the map is centred on its anchor
     * @param surveying  how far the area's preparation has got, 0–99, or -1 once it is ready ({@link LandingPregen})
     * @param standard   whether the standard pod can launch (the pod bay works); the others always can
     * @param safehouses the safehouses it can land at, by their generators
     */
    public record OpenPodScreen(BlockPos pod, LandingArea area, int surveying, boolean standard, List<BlockPos> safehouses) implements CustomPacketPayload {
        public static final Type<OpenPodScreen> TYPE = new Type<>(ApocArk.id("pod_screen"));
        public static final StreamCodec<ByteBuf, OpenPodScreen> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenPodScreen::pod,
                LandingArea.STREAM_CODEC, OpenPodScreen::area,
                ByteBufCodecs.VAR_INT, OpenPodScreen::surveying,
                ByteBufCodecs.BOOL, OpenPodScreen::standard,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), OpenPodScreen::safehouses,
                OpenPodScreen::new);

        @Override
        public Type<OpenPodScreen> type() {
            return TYPE;
        }
    }

    /**
     * The player's choice on the pod screen: the kind of pod ({@link PodLaunches#CAMP}, {@link PodLaunches#STANDARD} or
     * {@link PodLaunches#SAFEHOUSE}) and where to: the point picked on the map (its y does not count), or the safehouse's
     * generator.
     */
    public record PodChoice(BlockPos pod, ResourceLocation kind, BlockPos target) implements CustomPacketPayload {
        public static final Type<PodChoice> TYPE = new Type<>(ApocArk.id("pod_choice"));
        public static final StreamCodec<ByteBuf, PodChoice> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PodChoice::pod,
                ResourceLocation.STREAM_CODEC, PodChoice::kind,
                BlockPos.STREAM_CODEC, PodChoice::target,
                PodChoice::new);

        @Override
        public Type<PodChoice> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        // 2: the screen carries the landing area round the anchor instead of a region (#130). 3: the camp instead of the
        // emergency pod (#183). 4: the safehouses (#185).
        PayloadRegistrar r = event.registrar("4");
        r.playToClient(OpenPodScreen.TYPE, OpenPodScreen.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.PodScreen.open(p)));
        r.playToServer(PodChoice.TYPE, PodChoice.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> PodScreens.choose((ServerPlayer) ctx.player(), p)));
    }
}
