package dev.apoc.ark.tram;

import dev.apoc.lib.service.Trams.Side;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What of the tram is in one's way, and where things are in it: in its own space, +z the way it goes, +x to its left, y 0 the
 * ground under the track. Three blocks wide and thirteen long, its floor a block up, as high as the platform; two doors on
 * either side, near its ends, and a bench along either side between them.
 */
public final class TramShape {
    public static final double FLOOR = 1, HALF = 1.5, LONG = 6.5, CEILING = 3.4, TOP = 3.6;
    private static final double WALL = 0.15, END = 0.2, UNDER = 0.5, LINTEL = 3.05;
    /** Along it: from where to where its doors are, the one ahead; the other lies as far behind. */
    public static final double DOOR_FROM = 3.9, DOOR_TO = 5.3;
    /** All of it. */
    static final AABB OUTLINE = new AABB(-HALF, 0, -LONG, HALF, TOP, LONG);
    /** In it: where whoever is there goes along. */
    static final AABB CABIN = new AABB(-HALF, FLOOR - 0.3, -LONG, HALF, CEILING, LONG);
    private static final AABB COLUMN = new AABB(-HALF - 0.4, 0, -LONG - 0.4, HALF + 0.4, TOP + 4, LONG + 0.4);
    static final AABB ROOFED = new AABB(-HALF, FLOOR, -LONG, HALF, TOP, LONG);
    private static final List<List<AABB>> SOLID = List.of(boxes(null), boxes(Side.LEFT), boxes(Side.RIGHT));

    /** How many sit in it: five to a side, the left one first, each from its middle. */
    public static final int SEATS = 10;
    private static final double[] ALONG = {0, 1.3, -1.3, 2.6, -2.6};
    /** How high the benches are, how far in the middle of who sits on one is, and where one stands before it. */
    public static final double BENCH = FLOOR + 7 / 16.0;
    private static final double SITS = 1.02, BEFORE = 0.3;

    private TramShape() {}

    private static List<AABB> boxes(@Nullable Side open) {
        List<AABB> all = new ArrayList<>();
        all.add(new AABB(-HALF, UNDER, -LONG, HALF, FLOOR, LONG));
        all.add(new AABB(-HALF, CEILING, -LONG, HALF, TOP, LONG));
        all.add(new AABB(-HALF, FLOOR, LONG - END, HALF, CEILING, LONG));
        all.add(new AABB(-HALF, FLOOR, -LONG, HALF, CEILING, -LONG + END));
        for (Side side : Side.values()) {
            double out = side == Side.LEFT ? HALF : -HALF, in = out - Math.signum(out) * WALL;
            if (side != open) {
                all.add(new AABB(in, FLOOR, -LONG, out, CEILING, LONG));
                continue;
            }
            all.add(new AABB(in, FLOOR, -LONG, out, CEILING, -DOOR_TO));
            all.add(new AABB(in, FLOOR, -DOOR_FROM, out, CEILING, DOOR_FROM));
            all.add(new AABB(in, FLOOR, DOOR_TO, out, CEILING, LONG));
            all.add(new AABB(in, LINTEL, -LONG, out, CEILING, LONG));
        }
        return List.copyOf(all);
    }

    /** All that is solid of it, with the doors on one side {@code open}, or none. */
    static List<AABB> solid(@Nullable Side open) {
        return SOLID.get(open == null ? 0 : 1 + open.ordinal());
    }

    static boolean far(Vec3 at, double reach) {
        return at.x < OUTLINE.minX - reach || at.x > OUTLINE.maxX + reach || at.y < OUTLINE.minY - reach || at.y > OUTLINE.maxY + reach || at.z < OUTLINE.minZ - reach || at.z > OUTLINE.maxZ + reach;
    }

    static boolean within(Vec3 at) {
        return COLUMN.contains(at);
    }

    // ---- Its places.

    private static double side(int place) {
        return place < SEATS / 2 ? 1 : -1;
    }

    /** Where the {@code place}th seat is: on the bench. */
    public static Vec3 seat(int place) {
        return new Vec3(side(place) * SITS, BENCH, ALONG[place % (SEATS / 2)]);
    }

    /** Which way one sits there, from the way it goes, in degrees: across. */
    static float turn(int place) {
        return (float) side(place) * 90;
    }

    /** Where one stands who gets up from it. */
    static Vec3 before(int place) {
        return new Vec3(side(place) * BEFORE, FLOOR, ALONG[place % (SEATS / 2)]);
    }

    /** On the platform, before the door on {@code side} that is nearer to {@code from}. */
    static Vec3 outside(Side side, Vec3 from) {
        return new Vec3((side == Side.LEFT ? 1 : -1) * (HALF + 0.7), FLOOR, Math.copySign((DOOR_FROM + DOOR_TO) / 2, from.z));
    }
}
