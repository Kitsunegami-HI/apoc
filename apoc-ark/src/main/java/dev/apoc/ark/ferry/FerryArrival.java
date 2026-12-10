package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.fx.CameraShots;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tells the client of someone the ferry has brought down to show them arrive, once it has the ferry: from outside, the
 * ferry on its pad, shut; then the camera comes in through the glass of its nose, and from the pilots' to their own
 * eyes. It says {@link Over} when they have their controls back, and the ferry opens.
 *
 * @param pad  the middle of the pad's floor
 * @param spot where the camera stands outside
 */
public record FerryArrival(Vec3 pad, Vec3 spot) implements CustomPacketPayload {
    /** How far towards the ferry's nose from the middle of the pad the doorway to the pilots is, and how far off its middle the camera comes by. */
    private static final double DOORWAY = 2.2, OFF = 0.35;
    /** How far from that doorway the camera stands, or from someone beside the ferry; and how it comes up, to a block. */
    private static final double OUTSIDE = 6.3, UP = 0.06;
    /** Whoever is further to the side than this is not in the ferry, but beside it. */
    private static final double BESIDE = 2;

    private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
    public static final Type<FerryArrival> TYPE = new Type<>(ApocArk.id("ferry_arrival"));
    public static final StreamCodec<ByteBuf, FerryArrival> STREAM_CODEC = StreamCodec.composite(VEC3, FerryArrival::pad, VEC3, FerryArrival::spot, FerryArrival::new);

    @Override
    public Type<FerryArrival> type() {
        return TYPE;
    }

    /** From the client: they have seen it, and have their controls back. */
    public record Over() implements CustomPacketPayload {
        public static final Type<Over> TYPE = new Type<>(ApocArk.id("ferry_arrival_over"));
        public static final StreamCodec<ByteBuf, Over> STREAM_CODEC = StreamCodec.unit(new Over());

        @Override
        public Type<Over> type() {
            return TYPE;
        }
    }

    /** Shows {@code player}, who is there, the ferry that faces {@code facing} on the pad over {@code beacon}. */
    static void show(ServerPlayer player, BlockPos beacon, Direction facing) {
        Vec3 pad = Vec3.atBottomCenterOf(beacon.above()), eyes = player.getEyePosition();
        Vec3 left = Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()), ahead = Vec3.atLowerCornerOf(facing.getNormal());
        double side = eyes.subtract(pad).dot(left);
        // Straight through the doorway to their eyes; or beside the ferry, from behind them.
        boolean beside = Math.abs(side) > BESIDE;
        Vec3 doorway = pad.add(ahead.scale(DOORWAY)).add(left.scale(side < -0.5 ? -OFF : OFF)).add(0, eyes.y - pad.y, 0);
        Vec3 from = beside ? eyes : doorway, out = beside ? left.scale(Math.signum(side)).add(ahead.scale(0.5)).add(0, 0.2, 0) : doorway.subtract(eyes).normalize().add(0, -UP, 0);
        Vec3 spot = CameraShots.reach(player.level(), from, from.add(out.normalize().scale(OUTSIDE)));
        // The GameTests' players have no client to show it.
        if (player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, new FerryArrival(pad, spot));
    }
}
