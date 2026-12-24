package dev.apoc.mobs.crow;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a crow looks and flies past: whatever would stop it, but only as high as it is seen to be. By what vanilla stops one
 * with, one on a fence would sit in the fence, which goes on for half a block over its top, and see nobody below.
 */
final class Sight extends ClipContext {
    private final @Nullable BlockPos not;

    private Sight(Vec3 from, Vec3 to, @Nullable BlockPos not) {
        super(from, to, Block.COLLIDER, Fluid.NONE, CollisionContext.empty());
        this.not = not;
    }

    @Override
    public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
        return pos.equals(not) || super.getBlockShape(state, level, pos).isEmpty() ? Shapes.empty() : state.getShape(level, pos, CollisionContext.empty());
    }

    /** Whether nothing is between them, but for the block {@code not}, which it sits on. */
    static boolean clear(Level level, Vec3 from, Vec3 to, @Nullable BlockPos not) {
        return level.clip(new Sight(from, to, not)).getType() == HitResult.Type.MISS;
    }
}
