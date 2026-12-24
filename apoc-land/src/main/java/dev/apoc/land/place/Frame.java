package dev.apoc.land.place;

import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * How the frame a place is told in ({@link Place}) lies in the world.
 *
 * @param west  the north-western corner of what it takes
 * @param wide  from its own west to its own east, and
 * @param deep  from its own north to its own south, as it is told
 * @param turn  how it is turned
 */
public record Frame(int west, int north, int wide, int deep, Rotation turn) {
    public int x(int x, int z) {
        return west + switch (turn) {
            case NONE -> x;
            case CLOCKWISE_90 -> deep - 1 - z;
            case CLOCKWISE_180 -> wide - 1 - x;
            case COUNTERCLOCKWISE_90 -> z;
        };
    }

    public int z(int x, int z) {
        return north + switch (turn) {
            case NONE -> z;
            case CLOCKWISE_90 -> x;
            case CLOCKWISE_180 -> deep - 1 - z;
            case COUNTERCLOCKWISE_90 -> wide - 1 - x;
        };
    }

    /** A point of it, {@code y} over {@code ground}. */
    public Vec3 at(Vec3 p, double ground) {
        return switch (turn) {
            case NONE -> new Vec3(west + p.x, ground + p.y, north + p.z);
            case CLOCKWISE_90 -> new Vec3(west + deep - p.z, ground + p.y, north + p.x);
            case CLOCKWISE_180 -> new Vec3(west + wide - p.x, ground + p.y, north + deep - p.z);
            case COUNTERCLOCKWISE_90 -> new Vec3(west + p.z, ground + p.y, north + wide - p.x);
        };
    }

    /** What {@code wide} by {@code deep} columns from {@code x, z} on take, at {@code low} to {@code high}. */
    public BoundingBox box(int x, int z, int wide, int deep, int low, int high) {
        int ax = x(x, z), az = z(x, z), bx = x(x + wide - 1, z + deep - 1), bz = z(x + wide - 1, z + deep - 1);
        return new BoundingBox(Math.min(ax, bx), low, Math.min(az, bz), Math.max(ax, bx), high, Math.max(az, bz));
    }

    /** All of it, across. */
    public BoundingBox box() {
        return box(0, 0, wide, deep, 0, 0);
    }

    /** The same, so far beside. */
    Frame moved(int x, int z) {
        return new Frame(west + x, north + z, wide, deep, turn);
    }
}
