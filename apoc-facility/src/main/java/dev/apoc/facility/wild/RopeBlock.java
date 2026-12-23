package dev.apoc.facility.wild;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.military.HorizontalPropBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;

/**
 * A length of rope, one block long, by eighths of a block, so that many of them in a row hang in a smooth curve. It runs
 * along its facing, from the middle of one side of its cell to the middle of the other, and climbs towards the side it
 * faces.
 *
 * <p>{@link #HEIGHT}: how high its lower end, the one behind, lies over the floor of its cell. {@link #RISE}: how much higher
 * the other end is; it may reach into the cell above. Heights are those of the rope's underside. So between two borders at
 * {@code a} and {@code b} eighths over the ground it is the cell {@code floorDiv(min(a, b), 8)} up, {@code height =
 * floorMod(min(a, b), 8)}, {@code rise = |a - b|}, facing the higher one; the same height at a border is the same place.
 *
 * <p>{@code rise=9}: it hangs straight down at the border it faces, from the top of its cell to {@code height} over its floor
 * (0: right through, and the next one below goes on). Where a slanted length ends at the floor of its cell, one that faces
 * the same way, a cell on and a cell down, goes on from there; so does one that faces a mast's clamp, under it.
 *
 * <p>The ropes of a mast that faces north ({@code pylon_head}, its cells from the west, from below and from the north): each
 * lies through the middle row, z 1, at height 0 of its cell: the lower arms' at [0, 0, 1] and [8, 0, 1], the upper arms' at
 * [1, 2, 1] and [7, 2, 1], all four there already; over the peak it is one of these, in the first cell above, [4, 5, 1]. So
 * on either side, to the north from z 0 and to the south from z 2, a rope that falls begins one cell lower, at its top: x 0
 * and 8 at y -1, x 1 and 7 at y 1, x 4 at y 4. These cells are free.
 */
public class RopeBlock extends HorizontalPropBlock {
    public static final IntegerProperty HEIGHT = IntegerProperty.create("height", 0, 7), RISE = IntegerProperty.create("rise", 0, 9);
    /** The rise that is none: straight down. */
    public static final int HANGS = 9;

    public RopeBlock(Properties properties) {
        super(ShapePreset.FULL, properties);
        registerDefaultState(defaultBlockState().setValue(HEIGHT, 0).setValue(RISE, 0));
    }

    /** Nothing makes these from data; this only says what they are. */
    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    /** One walks through it, and so does everybody. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return true;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HEIGHT, RISE);
    }
}
