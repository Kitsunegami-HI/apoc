package dev.apoc.facility.kit;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.military.HorizontalPropBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A thing of one cell, with a facing, water in it if there is some, a look of its own ({@link Look}) if it has several, and
 * the shape its painter gave it ({@link Shapes}). A panel ({@code onWall}) faces away from the wall it is put on.
 */
public class PropBlock extends HorizontalPropBlock {
    private final @Nullable Look<?> look;
    private final Shapes shapes;

    public PropBlock(String id, boolean onWall, @Nullable Look<?> look, Properties properties) {
        super(ShapePreset.FULL, onWall, Look.give(look == null ? null : look.property(), properties));
        this.look = look;
        this.shapes = Shapes.of(id);
        if (look != null) registerDefaultState(look.usual(defaultBlockState()));
    }

    /** Nothing makes these from data; this only says what they are. */
    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    public @Nullable Look<?> look() {
        return look;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.outline(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return bare(state) ? net.minecraft.world.phys.shapes.Shapes.empty() : shapes.collision(state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return look == null ? state : look.at(context.getClickedPos(), state);
    }

    /** As with every prop, not into what one would bump into; through the rest. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return bare(state) || shapes.collision(state).isEmpty();
    }

    /** Whether nothing holds up what comes this way: one climbs and shoots through a window whose glass is out. */
    private boolean bare(BlockState state) {
        return !hasCollision || look != null && state.getValue(look.property()) == Look.Condition.BROKEN;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        if (Look.given() != null) builder.add(Look.given());
    }
}
