package dev.apoc.facility.kit;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.Map;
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
 */
public class BigBlock extends WreckVehicleBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final Map<Integer, IntegerProperty> PARTS = new ConcurrentHashMap<>();

    private final IntegerProperty part;
    private final @Nullable Look<?> look;
    /** Walked through, all of it. */
    private final boolean through;

    public BigBlock(String id, int width, int height, int depth, Properties properties) {
        this(id, width, height, depth, null, properties);
    }

    public BigBlock(String id, int width, int height, int depth, @Nullable Look<?> look, Properties properties) {
        super(width, height, depth, Shapes.of(id).body(width, height, depth), Look.give(parts(width * height * depth), look == null ? null : look.property(), properties));
        this.look = look;
        this.part = parts(width * height * depth);
        this.through = !hasCollision || Shapes.of(id).through();
        registerDefaultState((look == null ? defaultBlockState() : look.usual(defaultBlockState())).setValue(WATERLOGGED, false));
    }

    private static IntegerProperty parts(int cells) {
        return PARTS.computeIfAbsent(cells, n -> IntegerProperty.create("part", 0, n - 1));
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
