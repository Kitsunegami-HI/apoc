package dev.apoc.anomaly.field;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Where somebody an anomaly throws out comes to lie: beside it, on something, where they can be got at without going in. */
public final class Edge {
    /** Out from its edge so far, the nearest first; and round it so many ways. */
    private static final double[] OUT = {0.9, 1.7, 2.6};
    private static final int WAYS = 16, UP = 2, DOWN = 4;

    private Edge() {}

    /**
     * A place for {@code who} beside {@code anomaly}, as near as may be to where they came from ({@code from}): on solid
     * ground, with room for them, nothing between it and the middle. Empty if it has none (it fills a shaft, say).
     */
    public static Optional<Vec3> of(ServerLevel level, AnomalyEntity anomaly, LivingEntity who, Vec3 from) {
        Vec3 middle = anomaly.middle();
        double reach = Math.max(anomaly.bounds().getXsize(), anomaly.bounds().getZsize()) / 2;
        double way = Mth.atan2(from.z - middle.z, from.x - middle.x);
        for (double out : OUT) {
            for (int i = 0; i < WAYS; i++) {
                // To this side and that of the way they came, further and further round.
                double turned = way + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.TAU / WAYS;
                double x = middle.x + Math.cos(turned) * (reach + out), z = middle.z + Math.sin(turned) * (reach + out);
                Optional<Vec3> at = stand(level, who, x, from.y, z);
                if (at.isPresent() && !anomaly.shape().touches(anomaly.position(), anomaly.bounds(), who.getDimensions(who.getPose()).makeBoundingBox(at.get()))
                        && open(level, who, middle, at.get())) return at;
            }
        }
        return Optional.empty();
    }

    private static Optional<Vec3> stand(ServerLevel level, LivingEntity who, double x, double y, double z) {
        for (int step = 0; step <= UP + DOWN; step++) {
            // Level with them first, then a little up, then down.
            int dy = step <= UP ? step : UP - step;
            BlockPos on = BlockPos.containing(x, y + dy - 0.01, z);
            double top = level.getBlockState(on).getCollisionShape(level, on).max(net.minecraft.core.Direction.Axis.Y);
            if (!(top > 0)) continue;
            Vec3 at = new Vec3(x, on.getY() + top, z);
            if (level.noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(at).deflate(1e-3)) && level.getFluidState(BlockPos.containing(at)).isEmpty()) return Optional.of(at);
        }
        return Optional.empty();
    }

    private static boolean open(ServerLevel level, LivingEntity who, Vec3 middle, Vec3 at) {
        return level.clip(new ClipContext(middle, at.add(0, who.getBbHeight() / 2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
    }
}
