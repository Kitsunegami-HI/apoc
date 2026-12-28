package dev.apoc.ark.boat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * Where a boat is and which way it heads. In its own space y 0 is the water it floats on and +z its bow; {@code yaw} is
 * as Minecraft's, in degrees, and never wrapped, so that between two of them it turns the short way.
 */
public record BoatPose(double x, double y, double z, double yaw) {
    static final StreamCodec<ByteBuf, BoatPose> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, BoatPose::x, ByteBufCodecs.DOUBLE, BoatPose::y,
            ByteBufCodecs.DOUBLE, BoatPose::z, ByteBufCodecs.DOUBLE, BoatPose::yaw, BoatPose::new);

    /** A direction in the boat's space, in the world's. */
    public Vec3 turnOut(Vec3 v) {
        double a = Math.toRadians(yaw), s = Math.sin(a), c = Math.cos(a);
        return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
    }

    /** A direction in the world, in the boat's space. */
    public Vec3 turnIn(Vec3 v) {
        double a = Math.toRadians(yaw), s = Math.sin(a), c = Math.cos(a);
        return new Vec3(v.x * c + v.z * s, v.y, v.z * c - v.x * s);
    }

    /** A place in the boat's space, in the world. */
    public Vec3 out(Vec3 local) {
        return turnOut(local).add(x, y, z);
    }

    /** A place in the world, in the boat's space. */
    public Vec3 in(Vec3 world) {
        return turnIn(new Vec3(world.x - x, world.y - y, world.z - z));
    }

    /** From {@code from} to here. */
    public Vec3 minus(BoatPose from) {
        return new Vec3(x - from.x, y - from.y, z - from.z);
    }

    /** Between this at 0 and {@code to} at 1, or past them. */
    BoatPose lerp(BoatPose to, double t) {
        return new BoatPose(x + (to.x - x) * t, y + (to.y - y) * t, z + (to.z - z) * t, yaw + (to.yaw - yaw) * t);
    }

    BoatPose moved(double dx, double dy, double dz, double turned) {
        return new BoatPose(x + dx, y + dy, z + dz, yaw + turned);
    }
}
