package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.lib.service.FerryDestinations;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The ferry on the wire. Its desk's screen: the server opens it, the client answers with where to. And arriving in it
 * ({@link FerryArrival}).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class FerryPayloads {
    private FerryPayloads() {}

    /**
     * Opens the ferry screen.
     *
     * @param desk       the desk used, or the block under a ferry whose panel was, sent back with the choice
     * @param berth      the number of the berth it sends off, to show; 0 when the ark has only the one
     * @param area       the landing area: the map is centred on its anchor, where the camp is
     * @param safehouses the safehouses it flies to, by their generators
     * @param more       where other mods have it go
     */
    public record OpenFerryScreen(BlockPos desk, int berth, LandingArea area, List<BlockPos> safehouses, List<FerryDestinations.Destination> more) implements CustomPacketPayload {
        public static final Type<OpenFerryScreen> TYPE = new Type<>(ApocArk.id("ferry_screen"));
        private static final StreamCodec<RegistryFriendlyByteBuf, FerryDestinations.Destination> DESTINATION = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, FerryDestinations.Destination::id,
                ComponentSerialization.STREAM_CODEC, FerryDestinations.Destination::name,
                ComponentSerialization.STREAM_CODEC, FerryDestinations.Destination::detail,
                FerryDestinations.Destination::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenFerryScreen> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenFerryScreen::desk,
                ByteBufCodecs.VAR_INT, OpenFerryScreen::berth,
                LandingArea.STREAM_CODEC, OpenFerryScreen::area,
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), OpenFerryScreen::safehouses,
                DESTINATION.apply(ByteBufCodecs.list()), OpenFerryScreen::more,
                OpenFerryScreen::new);

        @Override
        public Type<OpenFerryScreen> type() {
            return TYPE;
        }
    }

    /**
     * Where the player sends the ferry: {@link PodLaunches#CAMP}, {@link FerryBerth#SAFEHOUSE} with its generator, or
     * the id of one of {@link OpenFerryScreen#more}, with any block.
     * Which ferry is the desk's, or the one they are in: the server looks that up again ({@link FerryDesks#choose}).
     */
    public record FerryChoice(BlockPos desk, ResourceLocation to, BlockPos target) implements CustomPacketPayload {
        public static final Type<FerryChoice> TYPE = new Type<>(ApocArk.id("ferry_choice"));
        public static final StreamCodec<ByteBuf, FerryChoice> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, FerryChoice::desk,
                ResourceLocation.STREAM_CODEC, FerryChoice::to,
                BlockPos.STREAM_CODEC, FerryChoice::target,
                FerryChoice::new);

        @Override
        public Type<FerryChoice> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        // 3: the ferry screen lists where other mods have it go.
        PayloadRegistrar r = event.registrar("3");
        r.playToClient(OpenFerryScreen.TYPE, OpenFerryScreen.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.FerryScreen.open(p)));
        r.playToServer(FerryChoice.TYPE, FerryChoice.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> FerryDesks.choose((ServerPlayer) ctx.player(), p)));
        r.playToClient(FerryArrival.TYPE, FerryArrival.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ferry.FerryArrivals.show(p)));
        r.playToServer(FerryArrival.Over.TYPE, FerryArrival.Over.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> Ferries.arrived((ServerPlayer) ctx.player())));
    }
}
