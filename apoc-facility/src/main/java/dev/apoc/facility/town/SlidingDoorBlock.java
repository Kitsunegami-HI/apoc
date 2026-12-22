package dev.apoc.facility.town;

import dev.apoc.facility.VoxelShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A door that slides into the wall on its hinge's side instead of swinging. Open, all that is left in the doorway is the
 * edge of the leaf.
 */
public class SlidingDoorBlock extends DoorBlock {
    // As seen from the door's front, facing north: the leaf is at the back of the block, as vanilla's.
    private static final VoxelShape EDGE_LEFT = Block.box(0, 0, 13, 3, 16, 16), EDGE_RIGHT = Block.box(13, 0, 13, 16, 16, 16);

    public SlidingDoorBlock(BlockSetType type, Properties properties) {
        super(type, properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!state.getValue(OPEN)) return super.getShape(state, level, pos, context);
        Direction facing = state.getValue(FACING);
        return VoxelShapes.rotateHorizontal(state.getValue(HINGE) == DoorHingeSide.LEFT ? EDGE_LEFT : EDGE_RIGHT, facing);
    }
}
