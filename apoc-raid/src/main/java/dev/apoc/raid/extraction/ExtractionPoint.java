package dev.apoc.raid.extraction;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * One way out (decided item 28): a marker block an admin or the pack placed, a point scattered over the surface, or the
 * camp under the ark. Its id is where it is: the marker's block, or the column (y 0) of a scattered point or the camp,
 * whose height is the surface's when someone comes.
 *
 * @param id       where it is, and what its spending and countdowns are keyed by
 * @param kind     which kind
 * @param radius   how far across the circle reaches
 * @param requires what it asks for
 */
public record ExtractionPoint(GlobalPos id, Kind kind, int radius, Requirement requires) {
    /** How far up or down from its centre a player still stands in the circle. */
    public static final int REACH_UP_DOWN = 4;

    public enum Kind { MARKER, SCATTERED, CAMP }

    /** The circle's centre now, or null where the surface is not loaded (a scattered point or the camp). */
    public @Nullable Vec3 centre(ServerLevel level) {
        BlockPos p = id.pos();
        if (kind == Kind.MARKER) return Vec3.atBottomCenterOf(p.above());
        if (!level.hasChunkAt(p)) return null;
        return new Vec3(p.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()), p.getZ() + 0.5);
    }

    /** Whether {@code at} stands in the circle. */
    public boolean holds(ServerLevel level, Vec3 at) {
        if (!level.dimension().equals(id.dimension())) return false;
        Vec3 c = centre(level);
        if (c == null) return false;
        double dx = at.x - c.x;
        double dz = at.z - c.z;
        return dx * dx + dz * dz <= (radius + 0.5) * (radius + 0.5) && Math.abs(at.y - c.y) <= REACH_UP_DOWN;
    }

    /** The camp's point is always open and never spent. */
    public boolean spendable() {
        return kind != Kind.CAMP;
    }
}
