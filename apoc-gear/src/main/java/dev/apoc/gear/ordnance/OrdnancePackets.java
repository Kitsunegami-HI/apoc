package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Optional server-to-client tactical telemetry packets for the shot detector, laser trip alarm, and seismic beacon.
 * Client consumers register callbacks via {@link #bindClientHandlers} so server code never touches client classes.
 */
public final class OrdnancePackets {
    private static Consumer<AcousticPingPayload> acousticHandler = p -> {};
    private static Consumer<SensorAlertPayload> sensorHandler = p -> {};

    private OrdnancePackets() {}

    public static void bindClientHandlers(
            Consumer<AcousticPingPayload> onAcoustic, Consumer<SensorAlertPayload> onSensor) {
        acousticHandler = onAcoustic;
        sensorHandler = onSensor;
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(AcousticPingPayload.TYPE, AcousticPingPayload.STREAM_CODEC,
                        (payload, ctx) -> acousticHandler.accept(payload))
                .playToClient(SensorAlertPayload.TYPE, SensorAlertPayload.STREAM_CODEC,
                        (payload, ctx) -> sensorHandler.accept(payload)));
    }

    public static void sendAcousticPing(ServerPlayer player, float x, float y, float z, float loudness, String kind) {
        if (player.connection != null && player.connection.hasChannel(AcousticPingPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new AcousticPingPayload(x, y, z, loudness, kind));
        }
    }

    public static void sendSensorAlert(
            ServerLevel level, @Nullable UUID owner, int kind, BlockPos pos, int count, float targetX, float targetZ) {
        if (owner == null) return;
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(owner);
        if (sp == null || sp.level() != level || sp.hasDisconnected()) return;
        if (pos.distToCenterSqr(sp.position()) > 128.0 * 128.0) return;
        if (sp.connection != null && sp.connection.hasChannel(SensorAlertPayload.TYPE)) {
            PacketDistributor.sendToPlayer(sp, new SensorAlertPayload(kind, pos, count, targetX, targetZ));
        }
    }

    public record AcousticPingPayload(float x, float y, float z, float loudness, String kind)
            implements CustomPacketPayload {
        public static final Type<AcousticPingPayload> TYPE = new Type<>(ApocGear.id("acoustic_ping"));
        public static final StreamCodec<ByteBuf, AcousticPingPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, AcousticPingPayload::x,
                ByteBufCodecs.FLOAT, AcousticPingPayload::y,
                ByteBufCodecs.FLOAT, AcousticPingPayload::z,
                ByteBufCodecs.FLOAT, AcousticPingPayload::loudness,
                ByteBufCodecs.stringUtf8(64), AcousticPingPayload::kind,
                AcousticPingPayload::new);

        @Override
        public Type<AcousticPingPayload> type() {
            return TYPE;
        }
    }

    /** {@code kind}: {@code 0} = laser trip alarm, {@code 1} = seismic motion beacon. */
    public record SensorAlertPayload(int kind, BlockPos pos, int count, float targetX, float targetZ)
            implements CustomPacketPayload {
        public static final int KIND_LASER_ALARM = 0;
        public static final int KIND_SEISMIC_BEACON = 1;
        public static final Type<SensorAlertPayload> TYPE = new Type<>(ApocGear.id("sensor_alert"));
        public static final StreamCodec<ByteBuf, SensorAlertPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SensorAlertPayload::kind,
                BlockPos.STREAM_CODEC, SensorAlertPayload::pos,
                ByteBufCodecs.VAR_INT, SensorAlertPayload::count,
                ByteBufCodecs.FLOAT, SensorAlertPayload::targetX,
                ByteBufCodecs.FLOAT, SensorAlertPayload::targetZ,
                SensorAlertPayload::new);

        @Override
        public Type<SensorAlertPayload> type() {
            return TYPE;
        }
    }
}
