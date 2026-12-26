package dev.apoc.instance;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where someone who comes in at a marker is put: right there, or as near as there is room, never through a wall. */
final class Places {
    /** How far from the marker, in steps. */
    private static final int FAR = 5;

    private Places() {}

    /**
     * The nearest place to {@code marker} where one can stand and nobody does or is about to ({@code taken}); if they are all
     * taken, the nearest one can stand at; the marker itself if there is none.
     */
    static BlockPos by(CollisionGetter level, BlockPos marker, Set<BlockPos> taken) {
        Deque<BlockPos> next = new ArrayDeque<>(Set.of(marker));
        Set<BlockPos> seen = new HashSet<>(next);
        BlockPos nearest = null;
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            boolean free = at.equals(marker) ? free(level, at) : stands(level, at);
            if (free && !taken.contains(at)) return at;
            if (free && nearest == null) nearest = at;
            if (at.distManhattan(marker) >= FAR) continue;
            for (Direction way : Direction.Plane.HORIZONTAL) for (int up : new int[] {0, 1, -1}) {
                BlockPos beside = at.relative(way).above(up);
                if (!stands(level, beside)) continue;
                if (seen.add(beside)) next.add(beside);
                break;
            }
        }
        return nearest != null ? nearest : marker;
    }

    /** The blocks the feet of {@code players} are in, but for {@code one}'s. */
    static Set<BlockPos> stood(Iterable<? extends Player> players, Player one) {
        Set<BlockPos> stood = new HashSet<>();
        for (Player player : players) if (player != one && player.isAlive() && !player.isSpectator()) stood.add(player.blockPosition());
        return stood;
    }

    private static boolean stands(CollisionGetter level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) && level.getFluidState(pos).isEmpty() && free(level, pos);
    }

    private static boolean free(CollisionGetter level, BlockPos pos) {
        AABB body = EntityType.PLAYER.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(pos)).deflate(1e-3);
        return level.noBlockCollision((Entity) null, body);
    }
}
