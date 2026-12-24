package dev.apoc.land.look;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Earth that has slid down against every step of the land that is one block high, so that a slope is a slope and no flight of
 * cubes. What it is of goes by the ground at its foot ({@link Look.Ground#banks}).
 *
 * <p>Each corner of a column is high if one of the three others that meet there is exactly one block higher, else low. One
 * corner high is an {@code outer} bank, two along a side a {@code straight}, three an {@code inner} one: so any two that lie side
 * by side meet. None lies at the brink of a cliff, on the shore, or beside a building or a town.
 */
public final class Banks {
    /** A drop of so many blocks is a cliff. One of two is still part of the slope: left bare, such columns stand in it like teeth. */
    private static final int CLIFF = 3;

    /** {@code facing} is the way down. {@code straight} leans on what is behind it, {@code inner} on that and on its right too, {@code outer} on what is behind it on the right alone. */
    public record Bank(Direction facing, String shape) {
        /** {@code stairs} that climb where it does. */
        public BlockState stairs(BlockState stairs) {
            return Growth.set(Growth.set(stairs, "facing", facing.getOpposite().getSerializedName()), "shape", shape.equals("straight") ? shape : shape + "_left");
        }
    }

    private Banks() {}

    /**
     * In a chunk where all is built and all trees stand.
     *
     * @param but where the step is to stay as it is
     */
    static void lay(WorldGenLevel level, ChunkPos chunk, Look.Here looks, Built built, Predicate<BlockPos> but) {
        Relief relief = new Relief(level, chunk, built);
        int west = chunk.getMinBlockX() - 1, north = chunk.getMinBlockZ() - 1;
        int[][] top = new int[18][18];
        for (int i = 0; i < 18; i++) for (int k = 0; k < 18; k++) top[i][k] = relief.top(west + i, north + k);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 1; i <= 16; i++) for (int k = 1; k <= 16; k++) {
            int x = west + i, z = north + k, y = top[i][k];
            if (y == Relief.NONE || !free(level.getBlockState(at.set(x, y + 1, z))) || built.holds(at)) continue;
            Look look = looks.at(x, y, z);
            Block of = look == null ? null : look.ground().banks().get(level.getBlockState(at.set(x, y, z)).getBlock());
            Bank bank = of == null ? null : at(top, i, k, x, z).orElse(null);
            if (bank == null || but.test(at.set(x, y + 1, z))) continue;
            level.setBlock(at, Growth.set(Growth.set(of.defaultBlockState(), "facing", bank.facing.getSerializedName()), "shape", bank.shape), Block.UPDATE_CLIENTS);
            while (!level.getBlockState(at.move(Direction.UP)).canSurvive(level, at)) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Nothing is there, or a mushroom or the like of the game's, which grows out of the next chunk too: that may be there already or not yet. */
    private static boolean free(BlockState there) {
        return there.isAir() || !there.blocksMotion() && there.getFluidState().isEmpty() && BuiltInRegistries.BLOCK.getKey(there.getBlock()).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
    }

    /** The bank that is to lie on the column {@code i, k}, which is {@code x, z} in the world, by how high that and the eight round it are; none if none is. */
    public static Optional<Bank> at(int[][] top, int i, int k, int x, int z) {
        int y = top[i][k];
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (top[i + dx][k + dz] == Relief.NONE) return Optional.empty();
        // By each way one may look down, the corner that is behind on the right then.
        boolean[] high = new boolean[4];
        for (Direction way : Direction.Plane.HORIZONTAL) {
            Direction behind = way.getOpposite(), right = way.getClockWise();
            if (top[i + way.getStepX()][k + way.getStepZ()] <= y - CLIFF) return Optional.empty();
            high[way.get2DDataValue()] = top[i + behind.getStepX()][k + behind.getStepZ()] == y + 1 || top[i + right.getStepX()][k + right.getStepZ()] == y + 1 || top[i + behind.getStepX() + right.getStepX()][k + behind.getStepZ() + right.getStepZ()] == y + 1;
        }
        // All four: a pit. It is filled but for one corner; where several lie together, those round one point dip towards that.
        if (high[0] && high[1] && high[2] && high[3]) high[(x & 1) == 0 ? (z & 1) == 0 ? 0 : 3 : (z & 1) == 0 ? 1 : 2] = false;
        // Two across from each other: there is a bank for one of them only.
        if (high[0] && high[2] && !high[1] && !high[3]) high[2] = false;
        if (high[1] && high[3] && !high[0] && !high[2]) high[3] = false;
        for (int d = 0; d < 4; d++) {
            if (!high[d] || high[d + 3 & 3]) continue;
            // The first of those in a row.
            Direction way = Direction.from2DDataValue(d);
            return Optional.of(!high[d + 1 & 3] ? new Bank(way, "outer") : !high[d + 2 & 3] ? new Bank(way, "straight") : new Bank(way.getClockWise(), "inner"));
        }
        return Optional.empty();
    }
}
