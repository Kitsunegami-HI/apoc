package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Tells clients where the ark hangs over the surface ({@link ArkPlace}): on logging in, and whenever it changes (the
 * config reloaded, the world spawn moved, the hull placed), noticed within {@value #CHECK_TICKS} ticks; at once when it
 * moors after a voyage. While it sails, clients work out where it seems to be from the voyage's plan
 * ({@code Voyages}).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkPlaces {
    static final int CHECK_TICKS = 40;
    /** What clients were last told. */
    private static Optional<ArkPlace> told = Optional.empty();

    private ArkPlaces() {}

    /** Where the ark is, or that there is none to see. */
    public record ArkPlacePayload(Optional<ArkPlace> place) implements CustomPacketPayload {
        public static final Type<ArkPlacePayload> TYPE = new Type<>(ApocArk.id("ark_place"));
        public static final StreamCodec<ByteBuf, ArkPlacePayload> STREAM_CODEC =
                ByteBufCodecs.optional(ArkPlace.STREAM_CODEC).map(ArkPlacePayload::new, ArkPlacePayload::place);

        @Override
        public Type<ArkPlacePayload> type() {
            return TYPE;
        }
    }

    @EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        private Registration() {}

        /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(ArkPlacePayload.TYPE, ArkPlacePayload.STREAM_CODEC,
                    (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ArkSights.receive(p.place())));
        }
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) send(player, ArkPlace.current(player.server));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_TICKS == 0) sendNow(server);
    }

    /** Tells everyone where the ark is now if that is not what they were told: at once, as when it moors after a voyage. */
    public static void sendNow(MinecraftServer server) {
        Optional<ArkPlace> now = ArkPlace.current(server);
        if (now.equals(told)) return;
        told = now;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, now);
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        told = Optional.empty();
    }

    private static void send(ServerPlayer player, Optional<ArkPlace> place) {
        if (player.connection == null || !player.connection.hasChannel(ArkPlacePayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, new ArkPlacePayload(place));
    }
}
