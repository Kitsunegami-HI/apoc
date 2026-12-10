package dev.apoc.raid.extraction;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * One way out (decided item 28): a marker block an admin or the pack placed. The camp and the safehouses have none: there
 * people call a pickup ({@link Pickups}).
 *
 * @param id       where the marker is, and what its countdowns are keyed by
 * @param radius   how far across the circle on top of it reaches
 * @param requires what it asks for
 */
public record ExtractionPoint(GlobalPos id, int radius, Requirement requires) {
    /** How far below the circle's ground, and above it, a player still counts as standing in it. */
    public static final double BELOW = 1, ABOVE = 2.5;

    /** The circle's centre, on its ground. */
    public Vec3 centre() {
        return Vec3.atBottomCenterOf(id.pos().above());
    }

    /** Whether {@code at} stands in the circle. */
    public boolean holds(ServerLevel level, Vec3 at) {
        if (!level.dimension().equals(id.dimension())) return false;
        Vec3 c = centre();
        double dx = at.x - c.x;
        double dz = at.z - c.z;
        return dx * dx + dz * dz <= (radius + 0.5) * (radius + 0.5) && at.y >= c.y - BELOW && at.y <= c.y + ABOVE;
    }
}
