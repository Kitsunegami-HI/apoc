package dev.apoc.mobs.entity;

import java.util.Comparator;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Looks down the course before descending. Only the final approach to a passenger goes below cruising height. */
final class RayFlight {
    static final int HOVER = 6;
    private static final BlockPos[] YARD = IntStream.rangeClosed(-10, 10).boxed()
            .flatMap(x -> IntStream.rangeClosed(-10, 10).mapToObj(z -> new BlockPos(x, 0, z)))
            .filter(p -> p.distSqr(BlockPos.ZERO) <= 100)
            .sorted(Comparator.comparingDouble(p -> p.distSqr(BlockPos.ZERO))).toArray(BlockPos[]::new);
    private int ahead, near, lastX, lastZ;
    private int refresh;

    /** A replacement starts small, however many trips its predecessor made. */
    static int loadSize(int delivered, boolean pair) {
        return switch (delivered) {
            case 0 -> pair ? 2 : 1;
            case 1 -> 3;
            case 2 -> 5;
            default -> 8;
        };
    }

    record Drop(Vec3 ground, float yaw) {
        Vec3 hover() {
            return ground.add(0, HOVER, 0).subtract(Vec3.directionFromRotation(0, yaw).scale(Ray.FORWARD));
        }

        /** Leave room for both wings all the way down, including the dip before release. */
        boolean fits(ServerLevel level) {
            Vec3 at = hover();
            double sin = Math.abs(Mth.sin(yaw * Mth.DEG_TO_RAD)), cos = Math.abs(Mth.cos(yaw * Mth.DEG_TO_RAD));
            double x = 2.7 * cos + 0.72 * sin, z = 2.7 * sin + 0.72 * cos;
            return highest(level, Mth.floor(at.x - x), Mth.floor(at.z - z), Mth.floor(at.x + x), Mth.floor(at.z + z)) <= at.y - 0.5;
        }
    }

    interface Floor {
        double at(int x, int z);
    }

    /** Try turning along the wall before giving up the nearest column. */
    static @Nullable Drop drop(BlockPos player, float yaw, Floor floor, Predicate<Drop> fits) {
        for (BlockPos offset : YARD) {
            int x = player.getX() + offset.getX(), z = player.getZ() + offset.getZ();
            double y = floor.at(x, z);
            if (!Double.isFinite(y)) continue;
            Vec3 ground = new Vec3(x + 0.5, y, z + 0.5);
            Drop drop = new Drop(ground, yaw);
            if (fits.test(drop)) return drop;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                drop = new Drop(ground, d.toYRot());
                if (fits.test(drop)) return drop;
            }
        }
        return null;
    }

    /** A bottom slab supports the passenger half a block below the height map. */
    static double floor(ServerLevel level, int x, int z, Entity passenger) {
        int y = top(level, x, z);
        if (y <= level.getMinBuildHeight()) return Double.NaN;
        BlockPos feet = new BlockPos(x, y, z), below = feet.below();
        if (!level.canSeeSky(feet) || level.getFluidState(below).getHeight(level, below) > 0) return Double.NaN;
        double ground = y - 1 + level.getBlockState(below).getCollisionShape(level, below).max(Direction.Axis.Y, 0.5, 0.5);
        if (!Double.isFinite(ground)) return Double.NaN;
        Vec3 to = new Vec3(x + 0.5, ground, z + 0.5).subtract(passenger.position());
        return level.noBlockCollision(passenger, passenger.getBoundingBox().move(to).expandTowards(0, HOVER - Ray.hang(passenger), 0)) ? ground : Double.NaN;
    }

    /** Check the descent over the street, including both tips and the ball under the hands. */
    static boolean canLift(ServerLevel level, double x, double y, double z) {
        int i = Mth.floor(x), k = Mth.floor(z);
        return highest(level, i - 1, k - 1, i + 1, k + 1) <= Math.ceil(y)
                && highest(level, i - 3, k - 3, i + 3, k + 3) <= y + 2;
    }

    static int top(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        return chunk == null ? Integer.MIN_VALUE : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
    }

    record Step(float yaw, Vec3 motion) {}

    /** A broad turn at speed, braking into a hover for the last couple of blocks. */
    static Step steer(Vec3 from, float yaw, Vec3 to, boolean loaded) {
        Vec3 d = to.subtract(from);
        double far = d.horizontalDistance();
        float wanted = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90;
        float heading = far < 0.6 ? yaw : Mth.approachDegrees(yaw, wanted, 4);
        double pace = loaded ? 0.27 : 0.35;
        double speed = Math.min(pace, 0.04 + far * 0.08);
        Vec3 motion = far < 2 ? d.multiply(1, 0, 1).scale(Math.min(1, speed / Math.max(0.01, far)))
                : Vec3.directionFromRotation(0, heading).scale(speed * Math.min(1, far / 6));
        return new Step(heading, motion);
    }

    /** Look well ahead every few ticks. At a sudden rise stop short of it until even the load is clear. */
    Vec3 cruise(ServerLevel level, Vec3 at, Step step, double distance, double height, int tick) {
        Vec3 motion = step.motion(), next = at.add(motion);
        boolean look = tick >= refresh;
        if (look) {
            refresh = tick + 5;
            ahead = Integer.MIN_VALUE;
            Vec3 dir = motion.normalize();
            for (int i = 1; i <= Math.min(14, distance); i++) {
                int x = Mth.floor(at.x + dir.x * i), z = Mth.floor(at.z + dir.z * i);
                ahead = Math.max(ahead, top(level, x, z));
            }
        }
        int x = Mth.floor(next.x), z = Mth.floor(next.z);
        int under = top(level, x, z);
        if (under == Integer.MIN_VALUE) return Vec3.ZERO;
        if (look || x != lastX || z != lastZ) {
            lastX = x;
            lastZ = z;
            near = highest(level, x - 3, z - 3, x + 3, z + 3);
        }
        double high = Math.max(height, Math.max(near, ahead) + 6);
        if (at.y < Math.max(under, near) + 6) motion = Vec3.ZERO;
        return motion.add(0, Mth.clamp(high - at.y, -0.28, 0.34), 0);
    }

    int near() {
        return near;
    }

    private static int highest(ServerLevel level, int x0, int z0, int x1, int z1) {
        int near = Integer.MIN_VALUE;
        // Cover both tips, including on the inside of a turn. Read each loaded chunk once.
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int i = Math.max(x0, cx * 16); i <= Math.min(x1, cx * 16 + 15); i++) {
                    for (int k = Math.max(z0, cz * 16); k <= Math.min(z1, cz * 16 + 15); k++) {
                        near = Math.max(near, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, i & 15, k & 15) + 1);
                    }
                }
            }
        }
        return near;
    }
}
