package dev.apoc.facility.safehouse;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A panel of a safehouse's gate: a barred steel gate that runs up into its lintel. With power ({@link SafehousePower}) it
 * is shut, and goes up for anyone who touches or uses it but the infected, for {@link #OPEN_TICKS}; without, it stands
 * open. All the panels that touch in its plane go together. The infected break it panel by panel, as they do doors
 * ({@code #apoc:doorlike}).
 */
public class SafehouseGateBlock extends Block implements SafehousePowered {
    public static final MapCodec<SafehouseGateBlock> CODEC = simpleCodec(SafehouseGateBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    /** Whether it is the topmost: where the bars hang while it is open. */
    public static final BooleanProperty TOP = BooleanProperty.create("top");
    /** How long it stays up. */
    public static final int OPEN_TICKS = 60;
    /** How many panels go together at most. */
    static final int PANELS = 32;

    private static final VoxelShape SHUT = Block.box(0, 0, 6.5, 16, 16, 9.5);
    private static final VoxelShape HANGING = Block.box(0, 13, 6.5, 16, 16, 9.5);

    public SafehouseGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, true).setValue(TOP, true));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN, TOP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(OPEN, !SafehousePower.at(context.getLevel(), pos)).setValue(TOP, !context.getLevel().getBlockState(pos.above()).is(this));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction toward, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos at) {
        return toward == Direction.UP ? state.setValue(TOP, !neighbour.is(this)) : state;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN) && !state.getValue(TOP)) return Shapes.empty();
        return VoxelShapes.rotateHorizontal(state.getValue(OPEN) ? HANGING : SHUT, state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return state.getValue(OPEN);
    }

    /** Shut, a door: who opens doors walks up to it, which opens it; the infected break it down. */
    @Override
    public @Nullable PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return state.getValue(OPEN) ? null : PathType.DOOR_WOOD_CLOSED;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(OPEN) || player.isSpectator()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) lift(server, pos, state);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel server) || !(entity instanceof LivingEntity) || entity.isSpectator()) return;
        if (!state.getValue(OPEN)) {
            if (!entity.getType().is(ApocTags.Entities.INFECTED) || !SafehousePower.at(level, pos)) lift(server, pos, state);
        } else if (!level.getBlockTicks().hasScheduledTick(pos, this) && SafehousePower.at(level, pos)) {
            level.scheduleTick(pos, this, OPEN_TICKS); // power came while it was not loaded
        }
    }

    @Override
    public void power(ServerLevel level, BlockPos pos, BlockState state, boolean on) {
        if (state.getValue(OPEN) == on) set(level, pos, state, !on);
    }

    /** Up it goes; with power, it comes down again after a while. */
    private void lift(ServerLevel level, BlockPos pos, BlockState state) {
        set(level, pos, state, true);
        if (SafehousePower.at(level, pos)) level.scheduleTick(pos, this, OPEN_TICKS);
    }

    /** Its time is up: down again, once nobody stands in it. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(OPEN) || !SafehousePower.at(level, pos)) return;
        for (BlockPos p : gate(level, pos, state)) {
            if (level.getEntitiesOfClass(LivingEntity.class, new AABB(p), e -> !e.isSpectator()).isEmpty()) continue;
            level.scheduleTick(pos, this, 10);
            return;
        }
        set(level, pos, state, false);
    }

    /** Opens or shuts the whole gate the panel at {@code pos} is of. */
    private void set(ServerLevel level, BlockPos pos, BlockState state, boolean open) {
        for (BlockPos p : gate(level, pos, state)) {
            BlockState panel = level.getBlockState(p);
            if (panel.getValue(OPEN) != open) level.setBlock(p, panel.setValue(OPEN, open), Block.UPDATE_CLIENTS);
        }
        level.playSound(null, pos, (open ? SafehouseSounds.GATE_OPEN : SafehouseSounds.GATE_CLOSE).get(), SoundSource.BLOCKS, 0.8f, 1);
    }

    /** The panels that go with the one at {@code pos}: those that touch, in its plane. */
    private Set<BlockPos> gate(Level level, BlockPos pos, BlockState state) {
        Direction.Axis across = state.getValue(FACING).getAxis();
        Set<BlockPos> gate = new LinkedHashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        gate.add(pos);
        next.add(pos);
        while (!next.isEmpty() && gate.size() < PANELS) {
            BlockPos at = next.poll();
            for (Direction d : Direction.values()) {
                BlockPos beside = at.relative(d);
                if (d.getAxis() == across || gate.contains(beside)) continue;
                BlockState there = level.getBlockState(beside);
                if (!there.is(this) || there.getValue(FACING).getAxis() != across) continue;
                gate.add(beside);
                next.add(beside);
            }
        }
        return gate;
    }
}
