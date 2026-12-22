package dev.apoc.fx.client.warp;

import net.minecraft.world.phys.Vec3;

/**
 * Space bent round a point, as a lens bends it: whatever is seen past it is out of place. Only the picture is; nothing is
 * moved. What stands before it is not bent.
 *
 * @param centre where it is, in the world
 * @param radius how far from the centre a line of sight is still bent, in blocks
 * @param pull   how much what is behind is drawn in towards the middle, as a share of the radius (0.5 is strong); less than
 *               0 swells it instead
 * @param twist  how far the middle is turned round, in radians; the edge is not
 * @param ripple 0–1: how much rings running inwards show in it
 * @param dim    0–1: how dark the middle is
 */
public record SpaceWarp(Vec3 centre, float radius, float pull, float twist, float ripple, float dim) {
    /** Whether anything of it can be seen, and all of it are numbers. */
    boolean sound() {
        return radius > 0 && Float.isFinite(radius) && Double.isFinite(centre.lengthSqr()) && Float.isFinite(pull) && Float.isFinite(twist)
                && Float.isFinite(ripple) && Float.isFinite(dim) && (pull != 0 || twist != 0 || dim > 0);
    }

    /** All of it but its size, times {@code by}. */
    public SpaceWarp scaled(float by) {
        return new SpaceWarp(centre, radius, pull * by, twist * by, ripple, dim * by);
    }
}
