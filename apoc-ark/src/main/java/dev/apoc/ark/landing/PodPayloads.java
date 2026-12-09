package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.region.RegionPos;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The pod screen on the wire: the server opens it at a pod, the client answers with the player's choice. */
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class PodPayloads {
    private PodPayloads() {}

    /**
     * Opens the pod screen: the map of {@code surface} around the ark's {@code region}.
     *
     * @param pod      the pod block used, sent back with the choice
     * @param standard whether the standard pod can launch (the pod bay works); the emergency pod always can
     */
    public record OpenPodScreen(BlockPos pod, ResourceKey<Level> surface, RegionPos region, boolean standard) implements CustomPacketPayload {
        public static final Type<OpenPodScreen> TYPE = new Type<>(ApocArk.id("pod_screen"));
        public static final StreamCodec<ByteBuf, OpenPodScreen> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenPodScreen::pod,
                ResourceKey.streamCodec(Registries.DIMENSION), OpenPodScreen::surface,
                RegionPos.STREAM_CODEC, OpenPodScreen::region,
                ByteBufCodecs.BOOL, OpenPodScreen::standard,
                OpenPodScreen::new);

        @Override
        public Type<OpenPodScreen> type() {
            return TYPE;
        }
    }

    /**
     * The player's choice on the pod screen: {@code pod} kind ({@link PodLaunches#EMERGENCY} or
     * {@link PodLaunches#STANDARD}) and, for the standard pod, the point picked on the map.
     */
    public record PodChoice(BlockPos pod, ResourceLocation kind, int x, int z) implements CustomPacketPayload {
        public static final Type<PodChoice> TYPE = new Type<>(ApocArk.id("pod_choice"));
        public static final StreamCodec<ByteBuf, PodChoice> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PodChoice::pod,
                ResourceLocation.STREAM_CODEC, PodChoice::kind,
                ByteBufCodecs.VAR_INT, PodChoice::x,
                ByteBufCodecs.VAR_INT, PodChoice::z,
                PodChoice::new);

        @Override
        public Type<PodChoice> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(OpenPodScreen.TYPE, OpenPodScreen.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.PodScreen.open(p)));
        r.playToServer(PodChoice.TYPE, PodChoice.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> PodScreens.choose((ServerPlayer) ctx.player(), p)));
    }
}
