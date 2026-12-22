package dev.apoc.ark.camp;

import java.util.Arrays;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Makes level ground for a camp, and for the structures that change place ({@code MovingJobs}). Its floor goes at the height the ground there mostly has, a block over water; what
 * stands higher is cut away, what lies lower is filled up (over water, to a platform). Round it the ground is cut and
 * filled to a slope, so the camp stands neither in a pit nor on a pillar; but a platform in the water stands alone.
 */
public final class CampGround {
    /** How far out the ground is sloped, and how far of that is level still. */
    static final int SLOPE = 12, LEVEL = 2;
    /** How deep it fills under the floor at most, and how thick a platform over water is. */
    private static final int DEEP = 32, PLATFORM = 2;
    /** Blocks are put in as they are: water and sand stay put, nothing drops. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private CampGround() {}

    /** The ground of a column: its top block, and whether that is under water (or lava). */
    public record Ground(int y, BlockState top, boolean wet) {
        /** Where a floor flush with it would be: over water, a block up. */
        public int floor() {
            return wet ? y + 1 : y;
        }
    }

    /**
     * Levels the ground under a camp {@code sizeX} by {@code sizeZ} whose north-west corner is at {@code x, z}. The
     * chunks there must be loaded.
     *
     * @return the y of its floor
     */
    static int level(ServerLevel level, int x, int z, int sizeX, int sizeZ) {
        return level(level, x, z, sizeX, sizeZ, SLOPE, true, CampGround::set);
    }

    /** Puts a block in the world. */
    @FunctionalInterface
    public interface Put {
        void set(ServerLevel level, BlockPos pos, BlockState state);
    }

    /**
     * The same, the ground round it sloped {@code slope} blocks out (and the first {@link #LEVEL} of them level), every
     * block put in by {@code put}; {@code bare}: trodden bare where it stands, else what each column had on top stays.
     */
    public static int level(ServerLevel level, int x, int z, int sizeX, int sizeZ, int slope, boolean bare, Put put) {
        int wide = sizeX + 2 * slope, deep = sizeZ + 2 * slope;
        Ground[][] grounds = new Ground[wide][deep];
        int[] floors = new int[sizeX * sizeZ];
        for (int i = 0; i < wide; i++) {
            for (int j = 0; j < deep; j++) {
                Ground ground = grounds[i][j] = ground(level, x + i - slope, z + j - slope);
                int dx = i - slope, dz = j - slope;
                if (dx >= 0 && dx < sizeX && dz >= 0 && dz < sizeZ) floors[dx * sizeZ + dz] = ground.floor();
            }
        }
        Arrays.sort(floors);
        int floor = floors[floors.length / 2];
        for (int i = 0; i < wide; i++) {
            for (int j = 0; j < deep; j++) {
                int dx = i - slope, dz = j - slope;
                int out = out(dx, dz, sizeX, sizeZ);
                BlockPos column = new BlockPos(x + dx, 0, z + dz);
                if (out == 0) pad(level, column, floor, bare || grounds[i][j].wet() ? Blocks.COARSE_DIRT.defaultBlockState() : grounds[i][j].top(), put);
                else if (out <= slope) slope(level, column, grounds[i][j], floor, Math.max(0, out - LEVEL), put);
            }
        }
        return floor;
    }

    /** How far outside the camp a column is: 0 in it. */
    private static int out(int dx, int dz, int sizeX, int sizeZ) {
        int x = Math.max(0, Math.max(-dx, dx - sizeX + 1)), z = Math.max(0, Math.max(-dz, dz - sizeZ + 1));
        return (int) Math.round(Math.sqrt(x * x + z * z));
    }

    /** A column of the camp: nothing over the floor, and something under it. */
    private static void pad(ServerLevel level, BlockPos column, int floor, BlockState top, Put put) {
        clear(level, column, floor, put);
        put.set(level, column.atY(floor), top);
        for (int down = 1, wet = 0; down <= DEEP && floor - down > level.getMinBuildHeight(); down++) {
            BlockPos pos = column.atY(floor - down);
            BlockState there = level.getBlockState(pos);
            if (solid(there)) return;
            if (!there.getFluidState().isEmpty() && ++wet > PLATFORM) return;
            put.set(level, pos, (down <= 3 ? Blocks.DIRT : Blocks.COBBLESTONE).defaultBlockState());
        }
    }

    /** A column beside the camp: no higher over its floor than {@code by}, and no lower under it, but for the water. */
    private static void slope(ServerLevel level, BlockPos column, Ground ground, int floor, int by, Put put) {
        if (ground.y() > floor + by) {
            clear(level, column, floor + by, put);
            put.set(level, column.atY(floor + by), ground.wet() ? Blocks.DIRT.defaultBlockState() : ground.top());
        } else if (ground.floor() < floor - by) {
            put.set(level, column.atY(floor - by), ground.wet() ? Blocks.SAND.defaultBlockState() : ground.top());
            BlockState fill = (ground.wet() ? Blocks.SAND : Blocks.DIRT).defaultBlockState();
            for (int down = 1; down <= DEEP && !solid(level.getBlockState(column.atY(floor - by - down))); down++) put.set(level, column.atY(floor - by - down), fill);
        }
    }

    /** Clears a column of everything over {@code y}, to the sky. */
    private static void clear(ServerLevel level, BlockPos column, int y, Put put) {
        for (int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1; top > y; top--) {
            put.set(level, column.atY(top), Blocks.AIR.defaultBlockState());
        }
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        Clearable.tryClear(level.getBlockEntity(pos));
        level.setBlock(pos, state, FLAGS);
    }

    /** The ground of a column: under the trees and the grass. */
    public static Ground ground(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        while (pos.getY() > level.getMinBuildHeight()) {
            BlockState state = level.getBlockState(pos);
            boolean wet = !state.getFluidState().isEmpty();
            if (wet || solid(state)) return new Ground(pos.getY(), state, wet);
            pos.move(0, -1, 0);
        }
        return new Ground(pos.getY(), Blocks.DIRT.defaultBlockState(), false);
    }

    /** Plants as solid as ground is. */
    private static final Set<Block> PLANTS = Set.of(Blocks.CACTUS, Blocks.MELON, Blocks.PUMPKIN, Blocks.BAMBOO);

    /** Whether it is ground: not a plant, a trunk, or something someone put there. */
    private static boolean solid(BlockState state) {
        return state.blocksMotion() && !PLANTS.contains(state.getBlock()) && state.getFluidState().isEmpty() && !state.hasBlockEntity() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES);
    }
}
