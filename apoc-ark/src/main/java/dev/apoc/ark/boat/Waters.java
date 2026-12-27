package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What a boat finds about it: the water it floats on, what is in its way, and what breaks before its bow. */
final class Waters {
    /** Too thin to stop a boat: it breaks, and there is water where it lay. */
    static final TagKey<Block> BREAKS = TagKey.create(Registries.BLOCK, ApocArk.id("boats_break"));
    /** Where the water is measured, on the boat. */
    private static final List<Vec3> SOUNDED = List.of(Vec3.ZERO, new Vec3(0, 0, 4.5), new Vec3(0, 0, -4.5), new Vec3(1.8, 0, 3), new Vec3(-1.8, 0, 3), new Vec3(1.8, 0, -3), new Vec3(-1.8, 0, -3));

    private record Thin(BlockPos pos, BoatDrift.Slab slab) {}

    private final List<BoatDrift.Slab> solid = new ArrayList<>();
    private final List<Thin> thin = new ArrayList<>();

    private Waters() {}

    /** The world about a boat at {@code pose}, as far as it gets in a tick. */
    static Waters about(Level level, CabinBoat boat, BoatPose pose) {
        Waters found = new Waters();
        AABB box = reach(pose).inflate(0.7, 0.3, 0.7);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX); x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ); z++) {
                for (int y = Mth.floor(box.minY) - 1; y <= Mth.floor(box.maxY); y++) {
                    BlockState state = level.getBlockState(at.set(x, y, z));
                    if (state.isAir() || state.is(Blocks.WATER)) continue;
                    VoxelShape shape = state.getCollisionShape(level, at);
                    if (shape.isEmpty()) continue;
                    if (state.is(BREAKS)) found.thin.add(new Thin(at.immutable(), BoatDrift.Slab.of(shape.bounds().move(at))));
                    else for (AABB part : shape.toAabbs()) found.solid.add(BoatDrift.Slab.of(part.move(at)));
                }
            }
        }
        for (CabinBoat other : CabinBoat.in(level)) if (other != boat && other.position().closerThan(new Vec3(pose.x(), pose.y(), pose.z()), 16)) found.solid.addAll(BoatDrift.slabs(other.now));
        return found;
    }

    /** The upright box about a boat at {@code pose}. */
    static AABB reach(BoatPose pose) {
        BoatDrift.Slab hull = BoatDrift.slabs(pose).getFirst();
        double x = hull.halfX() * Math.abs(hull.cos()) + hull.halfZ() * Math.abs(hull.sin()), z = hull.halfX() * Math.abs(hull.sin()) + hull.halfZ() * Math.abs(hull.cos());
        return new AABB(pose.x() - x, pose.y() + BoatShape.KEEL, pose.z() - z, pose.x() + x, pose.y() + BoatShape.ROOF, pose.z() + z);
    }

    List<BoatDrift.Slab> solid() {
        return solid;
    }

    /** Breaks what thin things the boat is in at {@code pose}; how many. */
    int breakAt(ServerLevel level, BoatPose pose) {
        List<Thin> broken = thin.isEmpty() ? List.of() : BoatDrift.touched(pose, thin, Thin::slab);
        for (Thin it : broken) {
            boolean ice = level.getBlockState(it.pos()).is(BlockTags.ICE);
            level.destroyBlock(it.pos(), false);
            // Ice that holds no water of its own leaves a hole.
            if (ice && level.isEmptyBlock(it.pos())) level.setBlockAndUpdate(it.pos(), Blocks.WATER.defaultBlockState());
        }
        return broken.size();
    }

    /** How high the water stands under a boat at {@code pose}; empty if there is none. */
    static OptionalDouble surface(Level level, BoatPose pose) {
        double sum = 0;
        int n = 0;
        for (Vec3 spot : SOUNDED) {
            BlockPos.MutableBlockPos at = BlockPos.containing(pose.out(spot)).mutable();
            int from = at.getY();
            // Up through water that has risen, or down to where it stands.
            int y = from + 1;
            while (y < from + 8 && wet(level, at.setY(y))) y++;
            while (y > from - 4 && !wet(level, at.setY(y))) y--;
            FluidState fluid = level.getFluidState(at.setY(y));
            if (!fluid.is(FluidTags.WATER)) continue;
            // Frozen over she lies in the ice as high as she lay in the water.
            sum += level.getBlockState(at.setY(y + 1)).is(BlockTags.ICE) ? y + 1 + 8 / 9.0 : y + fluid.getHeight(level, at.setY(y));
            n++;
        }
        return n == 0 ? OptionalDouble.empty() : OptionalDouble.of(sum / n);
    }

    static boolean wet(Level level, BlockPos at) {
        return level.getFluidState(at).is(FluidTags.WATER);
    }
}
