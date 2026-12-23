package dev.apoc.raid.supply;

import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.director.SpawnSquads;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Where a crate comes down: firm, dry, level ground under the open sky, out of the camp and the safehouses. Chunks are
 * looked at one after another as they load; the more have had nothing, the less is asked of a place.
 */
public final class DropSites {
    /** Columns looked at in each chunk. */
    private static final int COLUMNS = 12;
    /** Until this many chunks have been looked at, not in or on a building, and on level ground; until the second, on a slope. */
    private static final int OPEN_GROUND = 12, SLOPE = 24;
    /** After this many there is no place. */
    static final int MOST = 48;

    private DropSites() {}

    /** A chunk to look at next: within {@code reach} blocks of {@code centre}, along x and along z. */
    static ChunkPos next(BlockPos centre, int reach, RandomSource random) {
        return new ChunkPos(new BlockPos(centre.getX() + Mth.randomBetweenInclusive(random, -reach, reach), 0,
                centre.getZ() + Mth.randomBetweenInclusive(random, -reach, reach)));
    }

    /** A place in {@code chunk}, which is loaded, within {@code reach} of {@code centre}; {@code looked} chunks have had none. */
    static Optional<BlockPos> in(ServerLevel level, ChunkPos chunk, BlockPos centre, int reach, int looked, RandomSource random) {
        for (int i = 0; i < COLUMNS; i++) {
            // Not at its edge: what is beside the place is in the chunk too.
            int x = chunk.getMinBlockX() + 1 + random.nextInt(14), z = chunk.getMinBlockZ() + 1 + random.nextInt(14);
            if (Math.abs(x - centre.getX()) > reach || Math.abs(z - centre.getZ()) > reach) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (fits(level, at, looked < OPEN_GROUND ? 0 : looked < SLOPE ? 1 : 3, looked < OPEN_GROUND)) return Optional.of(at);
        }
        return Optional.empty();
    }

    /**
     * Whether a crate can stand at {@code at}, the block over the highest that stops movement.
     *
     * @param steep  how much higher or lower the columns round it may be
     * @param ground not in or on a building
     */
    public static boolean fits(ServerLevel level, BlockPos at, int steep, boolean ground) {
        if (at.getY() <= level.getMinBuildHeight() || !level.getWorldBorder().isWithinBounds(at)) return false;
        BlockState floor = level.getBlockState(at.below());
        // The open sky: nothing over it, and not the top of a tree either.
        if (!floor.isFaceSturdy(level, at.below(), Direction.UP) || floor.is(BlockTags.LEAVES) || floor.is(BlockTags.LOGS)
                || !floor.getFluidState().isEmpty() || !level.getFluidState(at).isEmpty()) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int beside = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + dx, at.getZ() + dz);
                if (Math.abs(beside - at.getY()) > steep) return false;
            }
        }
        if (ground && building(level, at)) return false;
        return !SpawnSquads.keptFree(level, at);
    }

    /**
     * Whether {@code at} is over, in or on a piece of any structure, those that change place too ({@link MovingStructures}),
     * or on a town's building ({@link TownQuery}) or a lone one ({@link BuildingQuery}): streets are as good as any ground, roofs may have no way up.
     */
    private static boolean building(ServerLevel level, BlockPos at) {
        for (StructureStart start : level.structureManager().startsForStructure(new ChunkPos(at), structure -> true)) {
            if (start.getPieces().stream().anyMatch(p -> over(p.getBoundingBox(), at))) return true;
        }
        return MovingStructures.get().standing(level).stream().anyMatch(s -> over(s.box(), at)) || TownQuery.get().building(level, new ChunkPos(at)).isPresent()
                || BuildingQuery.get().at(level, at.below()).isPresent();
    }

    private static boolean over(BoundingBox box, BlockPos at) {
        return box.minX() <= at.getX() && at.getX() <= box.maxX() && box.minZ() <= at.getZ() && at.getZ() <= box.maxZ()
                // Not what lies deep under it: a mineshaft, a stronghold.
                && box.maxY() >= at.getY() - 6;
    }
}
