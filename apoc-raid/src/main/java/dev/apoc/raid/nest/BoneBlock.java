package dev.apoc.raid.nest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A bone, half a block thick, that holds a wild nest up. */
public class BoneBlock extends RotatedPillarBlock {
    private static final VoxelShape X = Block.box(0, 4, 4, 16, 12, 12), Y = Block.box(4, 0, 4, 12, 16, 12), Z = Block.box(4, 4, 0, 12, 12, 16);

    public BoneBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction.Axis axis = state.getValue(AXIS);
        return axis == Direction.Axis.X ? X : axis == Direction.Axis.Y ? Y : Z;
    }
}
