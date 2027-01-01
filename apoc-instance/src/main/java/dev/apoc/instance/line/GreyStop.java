package dev.apoc.instance.line;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.SlabType;

/** A plain stop of the last tram, put up block by block for trying it out: track, platform, a roof over a bench, lamps. */
public final class GreyStop {
    /** Half the track's length, half the platform's, and how deep that is. */
    private static final int TRACK = 44, PLATFORM = 12, DEEP = 4;

    private GreyStop() {}

    /** Along {@code way}, its middle some blocks ahead of {@code ground}, a block of the ground; the platform on the right. */
    public static BlockPos build(ServerLevel level, BlockPos ground, Direction way) {
        Direction right = way.getClockWise();
        // Whoever looks along the track stands on the platform.
        BlockPos stop = ground.relative(right, -3);
        for (int along = -TRACK; along <= TRACK; along++) for (int out = -4; out <= 2 + DEEP + 2; out++) {
            BlockPos at = stop.relative(way, along).relative(right, out);
            boolean track = Math.abs(out) <= 1, platform = out >= 2 && out < 2 + DEEP && Math.abs(along) <= PLATFORM;
            for (int up = 1; up <= 7; up++) set(level, at.above(up), Blocks.AIR.defaultBlockState());
            set(level, at, track ? Blocks.GRAVEL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState());
            if (track && out != 0 && along % 2 == 0) set(level, at.above(), Blocks.IRON_TRAPDOOR.defaultBlockState());
            if (track && along % 2 != 0) set(level, at, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, right.getAxis()));
            if (platform) set(level, at.above(), out == 2 ? Blocks.YELLOW_TERRACOTTA.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState());
        }
        BlockState post = Blocks.DARK_OAK_FENCE.defaultBlockState(), lamp = Blocks.WAXED_COPPER_BULB.defaultBlockState();
        for (int along : new int[] {-PLATFORM + 1, -6, 6, PLATFORM - 1}) {
            BlockPos at = stop.relative(way, along).relative(right, 2 + DEEP - 1);
            for (int up = 2; up <= 4; up++) set(level, at.above(up), post);
            set(level, at.above(5), lamp);
        }
        for (int along = -3; along <= 3; along++) for (int out = 3; out <= 2 + DEEP; out++) {
            BlockPos at = stop.relative(way, along).relative(right, out);
            set(level, at.above(5), Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
            if (out == 2 + DEEP) for (int up = 1; up <= 4; up++) set(level, at.above(up), Blocks.SPRUCE_PLANKS.defaultBlockState());
            if (out == 1 + DEEP && Math.abs(along) <= 2) set(level, at.above(2), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, right));
            if (out == 4 && along == 0) set(level, at.above(4), lamp);
        }
        set(level, stop, TramStops.BLOCK.get().defaultBlockState().setValue(TramStops.Stop.WAY, way).setValue(TramStops.Stop.PLATFORM, DoorHingeSide.RIGHT));
        if (level.getBlockEntity(stop) instanceof TramStops.Clock clock) clock.track(TRACK, TRACK);
        return stop;
    }

    private static void set(ServerLevel level, BlockPos at, BlockState state) {
        level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
