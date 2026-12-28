package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Boats on the wire: where they are ({@link At}), and where on them everybody is ({@link Walk}, {@link Seen}, {@link Fix}), instead of vanilla's word of where that is in the world. */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class BoatPayloads {
    private static final StreamCodec<ByteBuf, Vec3> PLACE = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);

    private BoatPayloads() {}

    /** Where a boat is at a tick of its own count, as long as it moves. */
    public record At(int boat, int tick, BoatPose pose) implements CustomPacketPayload {
        static final Type<At> TYPE = new Type<>(ApocArk.id("boat_at"));
        static final StreamCodec<ByteBuf, At> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, At::boat, ByteBufCodecs.VAR_INT, At::tick, BoatPose.CODEC, At::pose, At::new);

        @Override
        public Type<At> type() {
            return TYPE;
        }
    }

    /**
     * Where on a boat the player who sends it is, or, sitting, only what they see.
     *
     * @param fix  the last correction they got
     * @param seen when the boat, by its count, was where they saw it as they were there
     */
    public record Walk(int boat, int fix, Vec3 local, float yaw, float pitch, boolean onGround, double seen) implements CustomPacketPayload {
        static final Type<Walk> TYPE = new Type<>(ApocArk.id("boat_walk"));
        static final StreamCodec<ByteBuf, Walk> CODEC = StreamCodec.of((buf, w) -> {
            ByteBufCodecs.VAR_INT.encode(buf, w.boat);
            ByteBufCodecs.VAR_INT.encode(buf, w.fix);
            PLACE.encode(buf, w.local);
            buf.writeFloat(w.yaw).writeFloat(w.pitch).writeBoolean(w.onGround).writeDouble(w.seen);
        }, buf -> new Walk(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), PLACE.decode(buf), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readDouble()));

        @Override
        public Type<Walk> type() {
            return TYPE;
        }
    }

    /** Where on a boat somebody else is; or, with -1 for the boat, where in the world, on none any more. */
    public record Seen(int entity, int boat, Vec3 at, float yaw, float head, float pitch) implements CustomPacketPayload {
        static final Type<Seen> TYPE = new Type<>(ApocArk.id("boat_seen"));
        static final StreamCodec<ByteBuf, Seen> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Seen::entity, ByteBufCodecs.VAR_INT, Seen::boat, PLACE, Seen::at,
                ByteBufCodecs.FLOAT, Seen::yaw, ByteBufCodecs.FLOAT, Seen::head, ByteBufCodecs.FLOAT, Seen::pitch, Seen::new);

        @Override
        public Type<Seen> type() {
            return TYPE;
        }
    }

    /** The server puts the player somewhere on a boat. */
    public record Fix(int boat, int fix, Vec3 local, float yaw, float pitch) implements CustomPacketPayload {
        static final Type<Fix> TYPE = new Type<>(ApocArk.id("boat_fix"));
        static final StreamCodec<ByteBuf, Fix> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Fix::boat, ByteBufCodecs.VAR_INT, Fix::fix, PLACE, Fix::local,
                ByteBufCodecs.FLOAT, Fix::yaw, ByteBufCodecs.FLOAT, Fix::pitch, Fix::new);

        @Override
        public Type<Fix> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(At.TYPE, At.CODEC, (p, ctx) -> Shown.at(ctx.player().level(), p));
        r.playToClient(Seen.TYPE, Seen.CODEC, (p, ctx) -> Shown.told(ctx.player(), p));
        r.playToClient(Fix.TYPE, Fix.CODEC, (p, ctx) -> Shown.fixed(ctx.player(), p));
        r.playToServer(Walk.TYPE, Walk.CODEC, (p, ctx) -> WalkCheck.walked((ServerPlayer) ctx.player(), p));
    }

    static void toWatchers(CabinBoat boat, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntity(boat, payload);
    }

    static void to(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }

    /** Tells {@code player}, who has just come to see {@code e}, where on a boat it is, if it is on one. */
    public static void toNewcomer(ServerPlayer player, Entity e) {
        ClientboundCustomPayloadPacket seen = seen(e);
        if (seen != null && player.connection.hasChannel(Seen.TYPE)) player.connection.send(seen);
    }

    /** What others are told of {@code e}, which is on a boat; null if vanilla's packets are to do. */
    public static @Nullable ClientboundCustomPayloadPacket seen(Entity e) {
        Aboard b = Aboard.of(e);
        if (b == null || b.boat == null || e.isPassenger()) return null;
        BoatPose now = b.boat.now;
        boolean player = e instanceof ServerPlayer;
        return new ClientboundCustomPayloadPacket(new Seen(e.getId(), b.boat.getId(), player ? b.local : now.in(e.position()), player ? b.yaw : (float) (e.getYRot() - now.yaw()),
                player ? b.yaw : (float) (e.getYHeadRot() - now.yaw()), e.getXRot()));
    }

    /** That {@code e} is on none any more. */
    public static ClientboundCustomPayloadPacket unseen(Entity e) {
        return new ClientboundCustomPayloadPacket(new Seen(e.getId(), -1, e.position(), e.getYRot(), e.getYHeadRot(), e.getXRot()));
    }
}
