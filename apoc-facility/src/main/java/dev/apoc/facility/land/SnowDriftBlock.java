package dev.apoc.facility.land;

import dev.apoc.facility.military.MilitaryBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Snow the wind has heaped up, in layers as the game's own: against a step of the land, a wall, a train. It lies on anything that is whole on top, deep snow too, but for a
 * grating, through which it falls; and no lamp melts it.
 */
public class SnowDriftBlock extends SnowLayerBlock {
    public SnowDriftBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        // The game's own snow goes by #minecraft:snow_layer_cannot_survive_on; much of what is in there is what this lies on.
        if (below.is(MilitaryBlocks.METAL_CATWALK)) return false;
        return below.isFaceSturdy(level, pos.below(), Direction.UP) || below.is(this) && below.getValue(LAYERS) == MAX_HEIGHT;
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return false;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {}
}
