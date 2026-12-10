package dev.apoc.raid.extraction;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * One way out (decided item 28): a marker block an admin or the pack placed, or a point scattered over the surface. Its
 * id is where it is: the marker's block, or the column (y 0) of a scattered point. The camp and the safehouses have
 * none: there people call a pickup ({@link Pickups}).
 *
 * <p>A scattered point stands on the ground near its column: of the columns within {@link #SETTLE}
 * blocks, the lowest whose top is solid and dry (not water or lava), the nearest of those; so not on a lake, and off a
 * roof onto the street beside it where it can. Its circle reaches {@code radius} across and counts only those standing
 * about on that ground, not on the roof above or in a tunnel below.
 *
 * @param id       where it is, and what its countdowns are keyed by
 * @param kind     which kind
 * @param radius   how far across the circle reaches
 * @param requires what it asks for
 */
public record ExtractionPoint(GlobalPos id, Kind kind, int radius, Requirement requires) {
    /** How far from its column a scattered point, or the camp's beacon, may settle onto ground. */
    public static final int SETTLE = 8;
    /** How far below the circle's ground, and above it, a player still counts as standing in it. */
    public static final double BELOW = 1, ABOVE = 2.5;
    /** Ticks a settled centre is kept before it is looked for again. */
    private static final long SETTLED_FOR = 200;

    public enum Kind { MARKER, SCATTERED }

    private record Settled(@Nullable Vec3 centre, long until) {}

    private static final Map<ExtractionPoint, Settled> SETTLED = new ConcurrentHashMap<>();

    /** The circle's centre on its ground now, or null where that ground is not loaded or there is none dry. */
    public @Nullable Vec3 centre(ServerLevel level) {
        BlockPos p = id.pos();
        if (kind == Kind.MARKER) return Vec3.atBottomCenterOf(p.above());
        if (!level.hasChunkAt(p)) return null;
        long now = level.getGameTime();
        Settled settled = SETTLED.get(this);
        if (settled != null && settled.until() > now) return settled.centre();
        Vec3 centre = settle(level, p, above -> true);
        if (SETTLED.size() > 4096) SETTLED.values().removeIf(old -> old.until() <= now);
        SETTLED.put(this, new Settled(centre, now + SETTLED_FOR));
        return centre;
    }

    /** The ground near {@code column}, where {@code above} takes what is over it; null if there is none. */
    static @Nullable Vec3 settle(ServerLevel level, BlockPos column, Predicate<BlockState> above) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Vec3 best = null;
        int bestY = Integer.MAX_VALUE;
        int bestDistance = Integer.MAX_VALUE;
        for (int dx = -SETTLE; dx <= SETTLE; dx++) {
            for (int dz = -SETTLE; dz <= SETTLE; dz++) {
                int x = column.getX() + dx;
                int z = column.getZ() + dz;
                if (!level.hasChunkAt(at.set(x, 0, z))) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                at.set(x, top - 1, z);
                BlockState ground = level.getBlockState(at);
                if (!ground.getFluidState().isEmpty() || !ground.isFaceSturdy(level, at, Direction.UP)) continue;
                if (!above.test(level.getBlockState(at.setY(top)))) continue;
                int distance = dx * dx + dz * dz;
                if (top < bestY || top == bestY && distance < bestDistance) {
                    best = new Vec3(x + 0.5, top, z + 0.5);
                    bestY = top;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    /** Whether {@code at} stands in the circle. */
    public boolean holds(ServerLevel level, Vec3 at) {
        if (!level.dimension().equals(id.dimension())) return false;
        Vec3 c = centre(level);
        if (c == null) return false;
        double dx = at.x - c.x;
        double dz = at.z - c.z;
        return dx * dx + dz * dz <= (radius + 0.5) * (radius + 0.5) && at.y >= c.y - BELOW && at.y <= c.y + ABOVE;
    }
}
