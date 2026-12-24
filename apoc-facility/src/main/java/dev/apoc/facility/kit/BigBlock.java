package dev.apoc.facility.kit;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A thing of {@code width x height x depth} cells that one item puts up and any cell takes down, as the wrecked vehicles
 * are ({@link WreckVehicleBlock}), with the shape its painter gave it ({@link Shapes}) cut up among its cells, and water in
 * those that stand in some.
 *
 * <p>One is hollow if its shape file says which cells it has: under a gate or between the legs of a mast there is then none of
 * it, and whatever else may stand there. The numbers of those it has are the ones they have in the whole box, so that a cell
 * more or less changes no other's.
 */
public class BigBlock extends WreckVehicleBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final Map<List<Integer>, IntegerProperty> PARTS = new ConcurrentHashMap<>();

    private final IntegerProperty part;
    private final @Nullable Look<?> look;
    /** Walked through, all of it. */
    private final boolean through;

    public BigBlock(String id, int width, int height, int depth, Properties properties) {
        this(id, width, height, depth, null, properties);
    }

    public BigBlock(String id, int width, int height, int depth, @Nullable Look<?> look, Properties properties) {
        super(width, height, depth, state -> Shapes.of(id).body(state, width, height, depth), Look.give(parts(id, width, height, depth), look == null ? null : look.property(), properties));
        this.look = look;
        this.part = parts(id, width, height, depth);
        this.through = !hasCollision || Shapes.of(id).through();
        registerDefaultState((look == null ? defaultBlockState() : look.usual(defaultBlockState())).setValue(WATERLOGGED, false));
    }

    private static IntegerProperty parts(String id, int width, int height, int depth) {
        Shapes shapes = Shapes.of(id);
        int all = width * height * depth;
        if (shapes.cells().isEmpty()) return PARTS.computeIfAbsent(List.of(all), n -> IntegerProperty.create("part", 0, all - 1));
        if (!shapes.size().equals(List.of(width, height, depth))) {
            throw new IllegalStateException(id + " is " + width + " x " + height + " x " + depth + " cells, but its shape file is of one of " + shapes.size());
        }
        return PARTS.computeIfAbsent(shapes.cells(), HollowPart::new);
    }

    /** The {@code part} of a hollow thing: only the numbers of the cells it has, or it would have thousands of states nobody can put down. */
    private static final class HollowPart extends IntegerProperty {
        private final Set<Integer> cells;

        HollowPart(List<Integer> cells) {
            super("part", 0, Collections.max(cells));
            this.cells = Collections.unmodifiableSet(new TreeSet<>(cells));
        }

        @Override
        public Collection<Integer> getPossibleValues() {
            return cells;
        }

        @Override
        public Optional<Integer> getValue(String name) {
            return super.getValue(name).filter(cells::contains);
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof HollowPart part && part.cells.equals(cells);
        }

        @Override
        public int generateHashCode() {
            return cells.hashCode();
        }
    }

    @Override
    public IntegerProperty part() {
        // Block's constructor asks for it before it is set.
        return part != null ? part : (IntegerProperty) Look.given();
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return through ? net.minecraft.world.phys.shapes.Shapes.empty() : getShape(state, level, pos, context);
    }

    /** Through the cells with nothing in them: under a sign, between the posts of a hoop. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return through || shape(state).isEmpty();
    }

    @Override
    protected BlockState inCell(Level level, BlockPos cell, BlockState state) {
        return state.setValue(WATERLOGGED, level.getFluidState(cell).getType() == Fluids.WATER);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        return inCell(context.getLevel(), context.getClickedPos(), look == null ? state : look.at(context.getClickedPos(), state));
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(WATERLOGGED);
        if (Look.second() != null) builder.add(Look.second());
    }
}
