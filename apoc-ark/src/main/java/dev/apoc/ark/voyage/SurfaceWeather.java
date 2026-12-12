package dev.apoc.ark.voyage;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Tells the players aboard the weather on the surface below ({@code [ark] surface}): how hard it rains and storms there,
 * as vanilla's levels (0–1). The clouds under the deck follow it ({@code VoyageClouds}); a client aboard cannot read
 * another dimension's weather. Sent when either has changed by {@value #STEP} or more (vanilla eases them, so a change
 * of weather comes as a few small steps), when it reaches clear or full, and to a player logging in or coming aboard.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class SurfaceWeather {
    /** How much either level changes before it is sent again. */
    static final float STEP = 0.05f;
    private static final int EVERY = 10;
    private static float toldRain = -1, toldThunder = -1;

    private SurfaceWeather() {}

    /** How hard it rains and storms on the surface, 0–1 each. */
    public record WeatherPayload(float rain, float thunder) implements CustomPacketPayload {
        public static final Type<WeatherPayload> TYPE = new Type<>(ApocArk.id("surface_weather"));
        public static final StreamCodec<ByteBuf, WeatherPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, WeatherPayload::rain,
                ByteBufCodecs.FLOAT, WeatherPayload::thunder,
                WeatherPayload::new);

        @Override
        public Type<WeatherPayload> type() {
            return TYPE;
        }
    }

    @SuppressWarnings("removal") // Bus.MOD, as the other payloads here
    @EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        private Registration() {}

        /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(WeatherPayload.TYPE, WeatherPayload.STREAM_CODEC,
                    (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.voyage.VoyageClient.receiveWeather(p.rain(), p.thunder())));
        }
    }

    /** The weather on the surface now; clear without one. */
    static WeatherPayload now(MinecraftServer server) {
        ServerLevel surface = server.getLevel(ArkConfig.ship().surface());
        return surface == null ? new WeatherPayload(0, 0) : new WeatherPayload(surface.getRainLevel(1), surface.getThunderLevel(1));
    }

    /** Whether {@code now} differs enough from {@code told} to send. */
    static boolean worthSending(float told, float now) {
        return Math.abs(now - told) >= STEP || now != told && (now == 0 || now == 1);
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        WeatherPayload now = now(server);
        if (!worthSending(toldRain, now.rain()) && !worthSending(toldThunder, now.thunder())) return;
        toldRain = now.rain();
        toldThunder = now.thunder();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level().dimension().equals(ArkDimension.key())) send(player, now);
        }
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) send(player, now(player.server));
    }

    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTo().equals(ArkDimension.key())) send(player, now(player.server));
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        toldRain = toldThunder = -1;
    }

    private static void send(ServerPlayer player, WeatherPayload weather) {
        if (player.connection == null || !player.connection.hasChannel(WeatherPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, weather);
    }
}
