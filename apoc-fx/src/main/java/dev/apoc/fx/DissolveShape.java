package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The order a dissolve eats its target in: what goes first, what goes last.
 * <ul>
 *     <li>{@link Kind#NOISE}: holes open everywhere at once.</li>
 *     <li>{@link Kind#SPHERE}: grows out from a point inside the target, given as a share of its size on each axis (0 to
 *     1; {@code 0.5, 0, 0.5} is the middle of the feet).</li>
 *     <li>{@link Kind#POINT}: grows out the same way, from a point in the world (where a hit landed).</li>
 *     <li>{@link Kind#SWEEP}: a front crosses the target in a direction (in world axes).</li>
 * </ul>
 * {@link #reversed()} turns the order round (a sphere that closes in); {@link #rough(float)} is how far noise frays the
 * front, 0 being a clean line and 1 pure noise.
 */
public record DissolveShape(Kind kind, float x, float y, float z, boolean inward, float rough) {
    public enum Kind { NOISE, SPHERE, POINT, SWEEP }

    /** How frayed a front is unless said otherwise. */
    public static final float ROUGH = 0.3f;

    public static final StreamCodec<ByteBuf, DissolveShape> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, s -> s.kind().ordinal(),
            ByteBufCodecs.FLOAT, DissolveShape::x,
            ByteBufCodecs.FLOAT, DissolveShape::y,
            ByteBufCodecs.FLOAT, DissolveShape::z,
            ByteBufCodecs.BOOL, DissolveShape::inward,
            ByteBufCodecs.FLOAT, DissolveShape::rough,
            (kind, x, y, z, inward, rough) -> new DissolveShape(Kind.values()[Math.floorMod(kind, Kind.values().length)], x, y, z, inward, rough));

    /** The names {@link #parse} knows: for commands and data. */
    public static final String[] NAMES = {"noise", "sphere", "implode", "feet", "head", "down", "up", "north", "south", "east", "west"};

    public DissolveShape {
        rough = Math.clamp(rough, 0, 1);
    }

    public static DissolveShape noise() {
        return new DissolveShape(Kind.NOISE, 0, 0, 0, false, 1);
    }

    /** Out from a point inside the target: {@code x y z} from 0 to 1 across its size on each axis. */
    public static DissolveShape sphere(float x, float y, float z) {
        return new DissolveShape(Kind.SPHERE, x, y, z, false, ROUGH);
    }

    /** Out from a point in the world. */
    public static DissolveShape point(double x, double y, double z) {
        return new DissolveShape(Kind.POINT, (float) x, (float) y, (float) z, false, ROUGH);
    }

    /** A front moving across the target in direction {@code dx dy dz} (world axes, any length). */
    public static DissolveShape sweep(float dx, float dy, float dz) {
        return new DissolveShape(Kind.SWEEP, dx, dy, dz, false, ROUGH);
    }

    /** The same shape running the other way: a sphere closing in, a sweep coming back. */
    public DissolveShape reversed() {
        return new DissolveShape(kind, x, y, z, !inward, rough);
    }

    /** How far noise frays the front: 0 a clean line, 1 pure noise. */
    public DissolveShape rough(float rough) {
        return new DissolveShape(kind, x, y, z, inward, rough);
    }

    public static @Nullable DissolveShape parse(String name) {
        return switch (name) {
            case "noise" -> noise();
            case "sphere" -> sphere(0.5f, 0.5f, 0.5f);
            case "implode" -> sphere(0.5f, 0.5f, 0.5f).reversed();
            case "feet" -> sphere(0.5f, 0, 0.5f);
            case "head" -> sphere(0.5f, 1, 0.5f);
            case "down" -> sweep(0, -1, 0);
            case "up" -> sweep(0, 1, 0);
            case "north" -> sweep(0, 0, -1);
            case "south" -> sweep(0, 0, 1);
            case "east" -> sweep(1, 0, 0);
            case "west" -> sweep(-1, 0, 0);
            default -> null;
        };
    }
}
