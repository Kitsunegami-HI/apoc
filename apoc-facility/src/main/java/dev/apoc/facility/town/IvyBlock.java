package dev.apoc.facility.town;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Ivy. As a world is made it stays whatever is laid beside it, for its wall may be laid after it, or be the next chunk's and not built yet;
 * who builds there clears away what has none in the end.
 */
final class IvyBlock extends VineBlock {
    IvyBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return waits(state, level, pos) || super.canSurvive(state, level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState there, LevelAccessor level, BlockPos pos, BlockPos next) {
        return level instanceof WorldGenRegion ? state : super.updateShape(state, side, there, level, pos, next);
    }

    private static boolean waits(BlockState state, LevelReader level, BlockPos pos) {
        if (!(level instanceof WorldGenRegion region)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = pos.relative(side);
            int x = SectionPos.blockToSectionCoord(wall.getX()), z = SectionPos.blockToSectionCoord(wall.getZ());
            if (state.getValue(getPropertyForFace(side)) && (x != SectionPos.blockToSectionCoord(pos.getX()) || z != SectionPos.blockToSectionCoord(pos.getZ()))
                    && region.hasChunk(x, z) && !region.getChunk(x, z, ChunkStatus.EMPTY).getPersistedStatus().isOrAfter(ChunkStatus.FEATURES)) return true;
        }
        return false;
    }
}
