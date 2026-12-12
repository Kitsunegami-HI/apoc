package dev.apoc.ark.voyage;

import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * A voyage of the ark, from the anchor it leaves to the one it moors at, as a path over the surface in time: where it
 * seems to be at any moment, worked out the same way on the server and on every client, so nothing but the plan is ever
 * sent. Times are the world's game time in ticks; places are surface columns.
 *
 * <p>The path, all of it smooth (no jumps in place or in heading):
 * <ol>
 *   <li>Moored at {@code from} until {@code departs}.</li>
 *   <li>Straight out, gathering speed over {@code accelTicks}, then at {@code speed}, along the line that just touches
 *   the circle of the hold radius round {@code to}.</li>
 *   <li>On reaching that circle ({@link #holdFrom}), round it at the same speed: holding, for as long as the landing
 *   area there is not ready.</li>
 *   <li>From {@code spiralStart} (set once it is ready, at the earliest on reaching the circle), spiralling in to
 *   {@code to} over {@code spiralTicks}, slowing to a stop on it: arriving.</li>
 * </ol>
 *
 * @param speed       blocks a tick
 * @param holdRadius  the circle it holds on; a short voyage holds on a smaller one ({@link #radius})
 * @param spiralStart the tick it starts spiralling in, or -1 while it is not known yet
 */
public record VoyagePlan(ResourceKey<Level> surface, int fromX, int fromZ, int toX, int toZ, long ordered, long departs, double speed,
                         double holdRadius, int accelTicks, int spiralTicks, long spiralStart) {
    /** Ticks it takes to gather speed. */
    public static final int ACCEL_TICKS = 400;
    /** The shortest and longest the spiral in may take. */
    public static final int MIN_SPIRAL_TICKS = 400, MAX_SPIRAL_TICKS = 3000;
    /**
     * The spiral in takes this many times as long as it would take to cross the circle's radius at speed: long enough
     * that, as it turns in, it never goes faster than it did on the circle (2.45 or more does; the radius closes as a
     * smoothstep while it keeps turning as fast).
     */
    static final double SPIRAL_RADII = 3;

    public static final StreamCodec<ByteBuf, VoyagePlan> STREAM_CODEC = StreamCodec.of(VoyagePlan::write, VoyagePlan::read);

    /** Where the voyage has got to. */
    public enum Phase {
        /** Still moored, counting down. */
        DEPARTING,
        /** On the way out, straight. */
        FLYING,
        /** Round the destination, waiting for the landing area there. */
        HOLDING,
        /** Spiralling in to moor. */
        ARRIVING,
        /** Moored at the destination. */
        ARRIVED
    }

    /** A place on the path and the way it is going there, in blocks and blocks a tick. */
    public record Point(double x, double z, double vx, double vz) {
        public double speed() {
            return Math.sqrt(vx * vx + vz * vz);
        }
    }

    /**
     * The plan for a voyage ordered at {@code now}: it sets off {@code departTicks} later at {@code blocksPerSecond}, or
     * slower if it would take less than {@code minFlightTicks} from setting off to mooring.
     */
    public static VoyagePlan of(ResourceKey<Level> surface, int fromX, int fromZ, int toX, int toZ, long now, int departTicks,
                                double blocksPerSecond, int minFlightTicks, double holdRadius) {
        double length = Math.max(1, Math.hypot(toX - fromX, toZ - fromZ));
        double cruise = blocksPerSecond / 20;
        double r = Math.min(holdRadius, length / 2);
        double leg = Math.sqrt(length * length - r * r);
        double legTicks = Math.max(leg / cruise + ACCEL_TICKS / 2.0, Math.max(minFlightTicks - spiralFor(r, cruise), ACCEL_TICKS));
        double speed = leg / (legTicks - ACCEL_TICKS / 2.0);
        return new VoyagePlan(surface, fromX, fromZ, toX, toZ, now, now + departTicks, speed, holdRadius, ACCEL_TICKS, spiralFor(r, speed), -1);
    }

    /** How long the spiral in takes from a circle of {@code radius}, at {@code speed} blocks a tick. */
    static int spiralFor(double radius, double speed) {
        return (int) Mth.clamp(Math.round(SPIRAL_RADII * radius / speed), MIN_SPIRAL_TICKS, MAX_SPIRAL_TICKS);
    }

    /** The same plan, spiralling in from {@code tick} on, or on reaching the circle if that is later. */
    public VoyagePlan spiralFrom(long tick) {
        return new VoyagePlan(surface, fromX, fromZ, toX, toZ, ordered, departs, speed, holdRadius, accelTicks, spiralTicks,
                Math.max(tick, (long) Math.ceil(holdFrom())));
    }

    /** How far it is from where it leaves to where it moors, in a straight line. */
    public double length() {
        return Math.max(1, Math.hypot(toX - fromX, toZ - fromZ));
    }

    /** The radius of the circle it holds on: the hold radius, but at most half the way. */
    public double radius() {
        return Math.min(holdRadius, length() / 2);
    }

    /** The tick it reaches the circle round its destination and would start holding. */
    public double holdFrom() {
        return departs + legLength() / speed + accelTicks / 2.0;
    }

    /** The tick it moors, or -1 while that is not known. */
    public long arrives() {
        return spiralStart < 0 ? -1 : spiralStart + spiralTicks;
    }

    public Phase phase(double time) {
        if (time < departs) return Phase.DEPARTING;
        if (time < holdFrom()) return Phase.FLYING;
        if (spiralStart < 0 || time < spiralStart) return Phase.HOLDING;
        if (time < arrives()) return Phase.ARRIVING;
        return Phase.ARRIVED;
    }

    // ---- The path.

    /** The straight leg out: its length and direction, and where it meets the circle. */
    private record Leg(double length, double ux, double uz, double theta, int turn) {}

    private Leg leg() {
        double dx = fromX - toX, dz = fromZ - toZ, length = length();
        double ax = dx / length, az = dz / length;
        double r = radius(), phi = Math.acos(Mth.clamp(r / length, -1, 1));
        double cos = Math.cos(phi), sin = Math.sin(phi);
        // Where the line from the start just touches the circle, a turn of phi from the start as seen from the destination.
        double ex = toX + r * (cos * ax - sin * az), ez = toZ + r * (sin * ax + cos * az);
        double lx = ex - fromX, lz = ez - fromZ, legLength = Math.hypot(lx, lz);
        double ux = legLength < 1e-9 ? -ax : lx / legLength, uz = legLength < 1e-9 ? -az : lz / legLength;
        double theta = Math.atan2(ez - toZ, ex - toX);
        // Round the circle the way the leg was going: (-sin, cos) is anticlockwise as x and z go.
        int turn = -Math.sin(theta) * ux + Math.cos(theta) * uz >= 0 ? 1 : -1;
        return new Leg(legLength, ux, uz, theta, turn);
    }

    private double legLength() {
        double length = length(), r = radius();
        return Math.sqrt(Math.max(0, length * length - r * r));
    }

    /** Where it seems to be at {@code time} (game ticks, with a fraction for the frame), and which way it is going. */
    public Point at(double time) {
        if (time <= departs) return new Point(fromX, fromZ, 0, 0);
        long arrives = arrives();
        if (arrives >= 0 && time >= arrives) return new Point(toX, toZ, 0, 0);
        Leg leg = leg();
        double holdFrom = holdFrom();
        if (time < holdFrom) {
            double t = time - departs, a = accelTicks;
            double s = t < a ? speed * t * t / (2 * a) : speed * a / 2 + speed * (t - a);
            double v = t < a ? speed * t / a : speed;
            return new Point(fromX + leg.ux * s, fromZ + leg.uz * s, leg.ux * v, leg.uz * v);
        }
        double r = radius(), omega = leg.turn * speed / r;
        if (spiralStart < 0 || time < spiralStart) {
            double theta = leg.theta + omega * (time - holdFrom);
            return circle(r, theta, 0, omega);
        }
        double thetaS = leg.theta + omega * (spiralStart - holdFrom);
        double t = time - spiralStart, u = t / spiralTicks;
        double radius = r * (1 - u * u * (3 - 2 * u)), dr = -r * 6 * u * (1 - u) / spiralTicks;
        return circle(radius, thetaS + omega * t, dr, omega);
    }

    private Point circle(double r, double theta, double dr, double omega) {
        double cos = Math.cos(theta), sin = Math.sin(theta);
        return new Point(toX + r * cos, toZ + r * sin, dr * cos - r * omega * sin, dr * sin + r * omega * cos);
    }

    /** How far from its destination it seems to be at {@code time}, in a straight line. */
    public double remaining(double time) {
        Point p = at(time);
        return Math.hypot(toX - p.x(), toZ - p.z());
    }

    /** How fast it is going at {@code time}, as a share of its cruising speed (0 moored, 1 at full speed). */
    public double throttle(double time) {
        return speed <= 0 ? 0 : Mth.clamp(at(time).speed() / speed, 0, 1);
    }

    // ---- Saving and sending.

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("surface", surface.location().toString());
        tag.putIntArray("from", new int[] {fromX, fromZ});
        tag.putIntArray("to", new int[] {toX, toZ});
        tag.putLong("ordered", ordered);
        tag.putLong("departs", departs);
        tag.putDouble("speed", speed);
        tag.putDouble("hold_radius", holdRadius);
        tag.putInt("accel_ticks", accelTicks);
        tag.putInt("spiral_ticks", spiralTicks);
        tag.putLong("spiral_start", spiralStart);
        return tag;
    }

    /** The plan saved as {@code tag}; null if it is not one. */
    public static @Nullable VoyagePlan load(CompoundTag tag) {
        ResourceLocation surface = ResourceLocation.tryParse(tag.getString("surface"));
        int[] from = tag.getIntArray("from"), to = tag.getIntArray("to");
        double speed = tag.getDouble("speed");
        if (surface == null || from.length != 2 || to.length != 2 || !(speed > 0) || tag.getInt("spiral_ticks") <= 0) return null;
        return new VoyagePlan(ResourceKey.create(Registries.DIMENSION, surface), from[0], from[1], to[0], to[1], tag.getLong("ordered"),
                tag.getLong("departs"), speed, tag.getDouble("hold_radius"), tag.getInt("accel_ticks"), tag.getInt("spiral_ticks"),
                tag.getLong("spiral_start"));
    }

    private static void write(ByteBuf buf, VoyagePlan p) {
        FriendlyByteBuf out = new FriendlyByteBuf(buf);
        out.writeResourceKey(p.surface);
        out.writeVarInt(p.fromX);
        out.writeVarInt(p.fromZ);
        out.writeVarInt(p.toX);
        out.writeVarInt(p.toZ);
        out.writeVarLong(p.ordered);
        out.writeVarLong(p.departs);
        out.writeDouble(p.speed);
        out.writeDouble(p.holdRadius);
        out.writeVarInt(p.accelTicks);
        out.writeVarInt(p.spiralTicks);
        out.writeLong(p.spiralStart);
    }

    private static VoyagePlan read(ByteBuf buf) {
        FriendlyByteBuf in = new FriendlyByteBuf(buf);
        return new VoyagePlan(in.readResourceKey(Registries.DIMENSION), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(),
                in.readVarLong(), in.readVarLong(), in.readDouble(), in.readDouble(), in.readVarInt(), in.readVarInt(), in.readLong());
    }
}
