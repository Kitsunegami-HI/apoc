package dev.apoc.companion.brain;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A player's line of fire (the squad AI plan, 五: 不挡枪线): the cone {@link #HALF_ANGLE} degrees each side of where he looks,
 * {@link #LENGTH} blocks out from his eyes. A companion stands in it when any of her (her feet, middle or eyes, or within
 * her half-width of the line) is.
 */
public final class LineOfFire {
    public static final double HALF_ANGLE = 15, LENGTH = 30;
    /** Half her width (blocks): along the very line she is in it however near. */
    static final double HALF_WIDTH = 0.4;
    private static final double TAN = Math.tan(Math.toRadians(HALF_ANGLE));

    private LineOfFire() {}

    /** Whether {@code point} is in the cone from {@code eye} along {@code look} (length 1), widened by {@code pad} blocks. */
    public static boolean in(Vec3 eye, Vec3 look, Vec3 point, double pad) {
        Vec3 d = point.subtract(eye);
        double along = d.dot(look);
        if (along <= 0 || along > LENGTH) return false;
        double off = d.subtract(look.scale(along)).length();
        return off <= along * TAN + pad;
    }

    /** Whether one with the box {@code body} stands in the line of fire from {@code eye} along {@code look}. */
    public static boolean in(Vec3 eye, Vec3 look, AABB body) {
        double x = (body.minX + body.maxX) / 2, z = (body.minZ + body.maxZ) / 2;
        for (double y : new double[] {body.minY + 0.2, (body.minY + body.maxY) / 2, body.maxY - 0.1}) {
            if (in(eye, look, new Vec3(x, y, z), HALF_WIDTH)) return true;
        }
        return false;
    }

    /**
     * Which way, to his right (1) or left (-1) of where he looks, is the shorter way out of the cone for one at {@code point}.
     */
    public static int wayOut(Vec3 eye, Vec3 look, Vec3 point) {
        Vec3 right = new Vec3(-look.z, 0, look.x);
        return point.subtract(eye).dot(right) >= 0 ? 1 : -1;
    }
}
