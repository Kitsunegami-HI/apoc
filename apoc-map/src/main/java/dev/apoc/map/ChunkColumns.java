package dev.apoc.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import javax.annotation.Nullable;

/**
 * The block columns of one chunk, as the sampler reads them: from a loaded chunk ({@link #of(LevelChunk)}, main thread)
 * or from a chunk's saved data ({@link SavedChunk}, any thread). Columns are counted 0–15 from the chunk's corner.
 */
interface ChunkColumns {
    int chunkX();

    int chunkZ();

    int minY();

    int height();

    /** One above the highest non-air block of a column (the {@code WORLD_SURFACE} heightmap), {@link #minY} if empty. */
    int surface(int lx, int lz);

    BlockState state(int lx, int y, int lz);

    static ChunkColumns of(LevelChunk chunk) {
        return new ChunkColumns() {
            private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

            @Override
            public int chunkX() {
                return chunk.getPos().x;
            }

            @Override
            public int chunkZ() {
                return chunk.getPos().z;
            }

            @Override
            public int minY() {
                return chunk.getMinBuildHeight();
            }

            @Override
            public int height() {
                return chunk.getHeight();
            }

            @Override
            public int surface(int lx, int lz) {
                return chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) + 1;
            }

            @Override
            public BlockState state(int lx, int y, int lz) {
                return chunk.getBlockState(cursor.set(lx, y, lz));
            }
        };
    }

    /**
     * The chunk alone as a {@link BlockGetter}, for blocks that ask about their surroundings when giving their map
     * colour: anything outside the chunk reads as air. Used off the main thread, where the level may not be touched.
     */
    static BlockGetter getter(ChunkColumns columns) {
        int minX = columns.chunkX() * 16, minZ = columns.chunkZ() * 16;
        return new BlockGetter() {
            @Override
            public BlockState getBlockState(BlockPos pos) {
                int lx = pos.getX() - minX, lz = pos.getZ() - minZ, y = pos.getY();
                if (lx < 0 || lz < 0 || lx > 15 || lz > 15 || y < columns.minY() || y >= columns.minY() + columns.height()) {
                    return Blocks.AIR.defaultBlockState();
                }
                return columns.state(lx, y, lz);
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return getBlockState(pos).getFluidState();
            }

            @Nullable
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                return null;
            }

            @Override
            public int getHeight() {
                return columns.height();
            }

            @Override
            public int getMinBuildHeight() {
                return columns.minY();
            }
        };
    }
}
