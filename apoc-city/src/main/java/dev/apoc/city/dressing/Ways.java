package dev.apoc.city.dressing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Lot;
import dev.apoc.city.lost.Wayside;
import javax.annotation.Nullable;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The ways out of a town. The Lost Cities cuts a street off where the town ends, over the land or under it: from there a
 * ramp goes down to the land, or up through it, on a bank of earth or in a cutting; into water, a slip. All of it is in the
 * one chunk next to the street, so that it does not matter which of the two is made first.
 *
 * @param road     what a ramp is paved with, first
 * @param track    what is left of that further down
 * @param half     half a step of either
 * @param slip     what a slip is of
 * @param slipHalf half a step of that
 */
public record Ways(BlockState road, BlockState track, BlockState half, BlockState slip, BlockState slipHalf) {
    static final Codec<Ways> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("road").forGetter(Ways::road),
            BlockState.CODEC.fieldOf("track").forGetter(Ways::track),
            BlockState.CODEC.fieldOf("half").forGetter(Ways::half),
            BlockState.CODEC.fieldOf("slip").forGetter(Ways::slip),
            BlockState.CODEC.fieldOf("slip_half").forGetter(Ways::slipHalf)
    ).apply(i, Ways::new));

    /** The blocks of a street's side at which nothing stands in the way: what `ledge` leaves free in tools/city/streets/frontage.py. */
    private static final int FIRST = 6, LAST = 9;
    /** How often there is one from a street that runs along the edge of a town, and not out of it. */
    private static final float ALONG = 0.3f;
    /** How far a slip goes under water; and after how many blocks half of the paving is gone. */
    private static final int UNDER = 2, WORN = 9;

    /** The column so far out from the street, so far along it. */
    private static BlockPos column(ChunkPos here, Direction town, int out, int along) {
        int from = town.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 15 - out : out;
        return town.getAxis() == Direction.Axis.X ? here.getBlockAt(from, 0, along) : here.getBlockAt(along, 0, from);
    }

    /** Lays the way out of the town beside {@code here} that ends in it, if there is one; {@code here} is no town. */
    boolean lay(WorldGenLevel level, IDimensionInfo of, ChunkPos here) {
        Direction town = from(level, of, here);
        if (town == null) return false;
        int street = Lot.of(level, of, new ChunkPos(here.x + town.getStepX(), here.z + town.getStepZ())).ground();
        int[] land = new int[16], heights = new int[16];
        boolean[] wet = new boolean[16];
        for (int out = 0; out < 16; out++) {
            int sum = 0;
            for (int along = FIRST; along <= LAST; along++) {
                BlockPos at = column(here, town, out, along);
                int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1;
                sum += top;
                if (!level.getFluidState(at.atY(top + 1)).isEmpty()) {
                    wet[out] = true;
                    heights[out] = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()) - 1;
                }
            }
            land[out] = Math.floorDiv(2 * sum + 4, 8);
            if (wet[out]) land[out] = Math.max(land[out], heights[out] - UNDER);
        }
        // Half steps if it gets there with them, else whole ones; in halves.
        int[] way = null;
        int end = -1;
        for (int step = 1; step <= 2 && end < 0; step++) {
            way = new int[16];
            for (int out = 0, at = 2 * street; out < 16 && end < 0; out++) {
                at += Math.clamp(2 * land[out] - at, -step, step);
                way[out] = at;
                if (Math.abs(2 * land[out] - at) <= 1) end = out;
            }
        }
        if (end < 0) return false;
        for (int out = 0; out <= end; out++) for (int along = 0; along < 16; along++) {
            BlockPos at = column(here, town, out, along);
            int beside = Math.max(0, Math.max(FIRST - along, along - LAST)), full = Math.floorDiv(way[out], 2), top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1;
            long dice = Patches.dice(level.getSeed(), at.getX(), 21, at.getZ());
            if (beside == 0) {
                BlockState paved = wet[out] ? slip : Patches.roll(dice, 0) * (out + 1) < WORN / 2f ? road : track;
                for (int y = Math.min(top + 1, full); y <= Math.max(top, full); y++) level.setBlock(at.atY(y), y < full ? wet[out] ? slip : Blocks.DIRT.defaultBlockState() : y == full ? paved : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                if ((way[out] & 1) != 0) {
                    BlockPos over = at.atY(full + 1);
                    BlockState step = wet[out] ? slipHalf : half;
                    level.setBlock(over, step.trySetValue(BlockStateProperties.WATERLOGGED, !level.getFluidState(over).isEmpty()), Block.UPDATE_CLIENTS);
                }
            } else if (!wet[out] && level.getFluidState(at.atY(top + 1)).isEmpty()) {
                for (int y = top + 1; y <= full - beside; y++) level.setBlock(at.atY(y), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int y = full + beside + 1; y <= top; y++) level.setBlock(at.atY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                if (top > full + beside) level.setBlock(at.atY(full + beside), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return true;
    }

    /** On which side of {@code here} the street is that has its way out there: one that was to lead on, or now and then one along the edge. */
    @Nullable
    private static Direction from(WorldGenLevel level, IDimensionInfo of, ChunkPos here) {
        boolean leads = Fronts.planned(of, here.x, here.z);
        Direction found = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            ChunkPos next = new ChunkPos(here.x + side.getStepX(), here.z + side.getStepZ());
            if (!Lot.town(of, next)) continue;
            if (!leads && Patches.roll(Patches.dice(level.getSeed(), here.x, 20 + side.ordinal(), here.z), 0) >= ALONG) continue;
            if (Lot.of(level, of, next).road()) {
                found = side;
                break;
            }
        }
        if (found == null || !Wayside.bare(level.getChunk(here.x, here.z)) || BuildingInfo.hasHighway(new ChunkCoord(of.getType(), here.x, here.z), of, of.getProfile())) return null;
        return found;
    }
}
