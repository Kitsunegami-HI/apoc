package dev.apoc.raid.corpse;

import dev.apoc.raid.corpse.CorpsePose.Shape;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How a corpse lies on the ground it fell on: in which pose, where the middle of its body is and the way it faces, out of
 * the walls and with ground under all of it.
 */
public record CorpseLie(CorpsePose pose, Vec3 at, float yaw) {
    /** Half a player's width: how far from where they stood there may be the ground they stood on. */
    private static final double FEET = 0.3;
    /** The ground may be so far under the body, or stick up into it: a carpet, a path beside grass. */
    private static final double UNDER = 0.2, OVER = 0.1;
    /** The eight directions, by how far round from the one it faced. */
    private static final int[] EIGHTHS = {0, 1, -1, 2, -2, 3, -3, 4};

    /**
     * How one that fell at {@code fell}, facing {@code yaw}, comes to lie: in the first of {@code wanted} there is room
     * for, where it fell or else in the middle of a block it fell on, the nearest of the eight directions to the one it
     * faced. With room for none of them it sits on a stair it fell on, or lies curled up.
     */
    public static CorpseLie find(Level level, Vec3 fell, float yaw, List<CorpsePose> wanted) {
        return find(level, fell, yaw, wanted, pose -> pose.shape);
    }

    static CorpseLie find(Level level, Vec3 fell, float yaw, List<CorpsePose> wanted, Function<CorpsePose, Shape> shape) {
        List<Vec3> blocks = blocksUnder(level, fell);
        List<Vec3> places = new ArrayList<>(blocks);
        if (ground(level, fell)) places.addFirst(fell);
        int facing = Math.round(yaw / 45);
        for (CorpsePose pose : wanted) {
            Shape body = shape.apply(pose);
            for (Vec3 place : places) {
                for (int eighth : EIGHTHS) {
                    float turned = Mth.wrapDegrees((facing + eighth) * 45f);
                    Vec3 at = pose == CorpsePose.SITTING ? againstWall(level, place, turned) : place;
                    if (at != null && room(level, body, at, turned) && groundUnder(level, body, at, turned)) return new CorpseLie(pose, at, turned);
                }
            }
        }
        BlockPos under = BlockPos.containing(fell.x, fell.y - 0.1, fell.z);
        BlockState stair = level.getBlockState(under);
        if (stair.getBlock() instanceof StairBlock && stair.getValue(StairBlock.HALF) == Half.BOTTOM) {
            Vec3 at = under.getBottomCenter().add(0, 1, 0);
            float turned = stair.getValue(StairBlock.FACING).getOpposite().toYRot();
            if (room(level, shape.apply(CorpsePose.STAIRS), at, turned)) return new CorpseLie(CorpsePose.STAIRS, at, turned);
        }
        return new CorpseLie(CorpsePose.CURLED, blocks.isEmpty() ? fell : blocks.getFirst(), Mth.wrapDegrees(Math.round(yaw / 90) * 90f));
    }

    /** The middles of the blocks its feet were over that are ground at that height, nearest first. */
    private static List<Vec3> blocksUnder(Level level, Vec3 fell) {
        List<Vec3> blocks = new ArrayList<>();
        for (int x = Mth.floor(fell.x - FEET); x <= Mth.floor(fell.x + FEET); x++) {
            for (int z = Mth.floor(fell.z - FEET); z <= Mth.floor(fell.z + FEET); z++) {
                Vec3 at = new Vec3(x + 0.5, fell.y, z + 0.5);
                if (ground(level, at)) blocks.add(at);
            }
        }
        blocks.sort(Comparator.comparingDouble(fell::distanceToSqr));
        return blocks;
    }

    /** Where a body that sits down at {@code place} has its back to a wall within a block; null if there is none. */
    private static @Nullable Vec3 againstWall(Level level, Vec3 place, float yaw) {
        if (yaw % 90 != 0) return null;
        Direction out = Direction.fromYRot(yaw);
        Vec3 back = Vec3.atLowerCornerOf(out.getOpposite().getNormal());
        double wall = -1;
        for (double height : new double[] {0.3, 0.8}) {
            Vec3 from = place.add(0, height, 0);
            BlockHitResult hit = level.clip(new ClipContext(from, from.add(back), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != out) return null;
            double distance = hit.getLocation().distanceTo(from);
            if (wall >= 0 && Math.abs(distance - wall) > 0.01) return null;
            wall = distance;
        }
        return place.add(back.scale(wall - CorpsePose.SITTING_BACK));
    }

    /** Whether no block is in the body's way. */
    private static boolean room(Level level, Shape body, Vec3 at, float yaw) {
        Vec3 along = CorpsePose.along(yaw);
        double x = Math.abs(along.x) * body.halfLength() + Math.abs(along.z) * body.halfWidth();
        double z = Math.abs(along.z) * body.halfLength() + Math.abs(along.x) * body.halfWidth();
        AABB around = new AABB(at.x - x, at.y + OVER, at.z - z, at.x + x, at.y + body.height(), at.z + z);
        for (VoxelShape shape : level.getBlockCollisions(null, around)) {
            for (AABB block : shape.toAabbs()) {
                if (block.maxY > around.minY && block.minY < around.maxY && overlap(block, body, at, along)) return false;
            }
        }
        return true;
    }

    /** Whether {@code block} and the body, which may lie askew, overlap seen from above: no line keeps them apart. */
    private static boolean overlap(AABB block, Shape body, Vec3 at, Vec3 along) {
        double dx = block.getCenter().x - at.x, dz = block.getCenter().z - at.z;
        double bx = block.getXsize() / 2, bz = block.getZsize() / 2;
        double ax = Math.abs(along.x), az = Math.abs(along.z);
        return Math.abs(dx) < bx + body.halfLength() * ax + body.halfWidth() * az
                && Math.abs(dz) < bz + body.halfLength() * az + body.halfWidth() * ax
                && Math.abs(dx * along.x + dz * along.z) < body.halfLength() + bx * ax + bz * az
                && Math.abs(dz * along.x - dx * along.z) < body.halfWidth() + bx * az + bz * ax;
    }

    /** Whether there is ground under the middle of the body and both its ends, on either side. */
    private static boolean groundUnder(Level level, Shape body, Vec3 at, float yaw) {
        Vec3 along = CorpsePose.along(yaw);
        Vec3 side = new Vec3(along.z, 0, -along.x).scale(body.halfWidth() - 0.2);
        for (int end = -1; end <= 1; end++) {
            Vec3 middle = at.add(along.scale(end * (body.halfLength() - 0.1)));
            if (!ground(level, middle.add(side)) || !ground(level, middle.subtract(side))) return false;
        }
        return true;
    }

    /** Whether there is ground to lie on at {@code at}: a block under it, and not a wall. */
    private static boolean ground(Level level, Vec3 at) {
        AABB point = new AABB(at.x - 0.01, at.y, at.z - 0.01, at.x + 0.01, at.y, at.z + 0.01);
        return !level.noBlockCollision(null, point.expandTowards(0, -UNDER, 0)) && level.noBlockCollision(null, point.move(0, OVER, 0).expandTowards(0, OVER, 0));
    }
}
