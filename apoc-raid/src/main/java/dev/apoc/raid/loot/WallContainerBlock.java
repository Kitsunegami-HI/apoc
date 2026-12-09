package dev.apoc.raid.loot;

import com.mojang.serialization.MapCodec;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A loot container that hangs on a wall (a first-aid box): placed only against the side of a sturdy block, its back to
 * it, {@code facing} away from it. Like a sign on a wall it has no collision, so nobody snags on it. Once there it is a
 * fixture like the others: it stays if the wall goes.
 */
public class WallContainerBlock extends SearchContainerBlock {
    public static final MapCodec<WallContainerBlock> CODEC = simpleCodec(WallContainerBlock::new);

    public WallContainerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<WallContainerBlock> codec() {
        return CODEC;
    }

    @Override
    public List<ContainerLook> looks() {
        return ContainerLook.WALL;
    }

    /** One look so far: no property for it. */
    @Override
    public @Nullable EnumProperty<ContainerLook> lookProperty() {
        return null;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /** Whether a wall stands behind {@code pos} for a container facing {@code facing}. */
    public static boolean wallBehind(LevelReader level, BlockPos pos, Direction facing) {
        BlockPos wall = pos.relative(facing.getOpposite());
        return level.getBlockState(wall).isFaceSturdy(level, wall, facing);
    }

    /** Against the first wall among the directions the player looks, as a wall torch is; nowhere without one. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        for (Direction looking : context.getNearestLookingDirections()) {
            if (!looking.getAxis().isHorizontal()) continue;
            Direction facing = looking.getOpposite();
            if (wallBehind(level, pos, facing)) {
                return defaultBlockState().setValue(FACING, facing).setValue(WATERLOGGED, inWater(level, pos));
            }
        }
        return null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }
}
