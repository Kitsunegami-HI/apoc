package dev.apoc.facility.land;

import dev.apoc.facility.kit.AxisBlock;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The trunk of a dead tree. Upright it ends as what is over it asks: it goes on, thins into a branch, or is broken off. On its
 * side it is one that fell: it lies on the floor of its block.
 */
public class BareTrunkBlock extends AxisBlock {
    /** What an upright one does at its upper end. */
    public enum Top implements StringRepresentable {
        TRUNK, BRANCH, BROKEN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Top> TOP = EnumProperty.create("top", Top.class);

    public BareTrunkBlock(String id, Properties properties) {
        super(id, properties);
        registerDefaultState(defaultBlockState().setValue(TOP, Top.BROKEN));
    }

    private static Top under(BlockState above, BlockGetter level, BlockPos pos) {
        if (above.getBlock() instanceof BranchBlock) return Top.BRANCH;
        return above.is(BlockTags.LOGS) || !above.is(BlockTags.LEAVES) && above.isFaceSturdy(level, pos, Direction.DOWN) ? Top.TRUNK : Top.BROKEN;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos above = context.getClickedPos().above();
        return super.getStateForPlacement(context).setValue(TOP, under(context.getLevel().getBlockState(above), context.getLevel(), above));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        state = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        return direction == Direction.UP ? state.setValue(TOP, under(neighborState, level, neighborPos)) : state;
    }

    // Dry wood: as vanilla's logs burn.
    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(WATERLOGGED) ? 0 : 5;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(WATERLOGGED) ? 0 : 5;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TOP);
    }
}
