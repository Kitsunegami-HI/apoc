package dev.apoc.facility.kit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What grows or lies about, and goes when what it is on does: weeds, moss, leaves on anything at all under them, or, if it
 * {@code hangs}, a vine from a ceiling or from more of itself.
 */
public class PlantBlock extends PropBlock {
    private final boolean hangs;

    public PlantBlock(String id, boolean hangs, @javax.annotation.Nullable Look<?> look, Properties properties) {
        super(id, false, look, properties);
        this.hangs = hangs;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!hangs) return !level.isEmptyBlock(pos.below());
        BlockState above = level.getBlockState(pos.above());
        return above.is(this) || above.isFaceSturdy(level, pos.above(), Direction.DOWN);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == (hangs ? Direction.UP : Direction.DOWN) && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }
}
