package dev.apoc.facility.military;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Wall- or ceiling-mounted electric drive motor box ({@code apoc_facility:rail_motor}) powering connected
 * {@link CeilingRailBlock} networks. Power can be cut either silently by sneaking and right-clicking its breaker lever
 * ({@code powered=false}, gated by {@link PlayerActionEvent}) or violently via gunfire or explosions ({@code broken=true}).
 */
public class RailMotorBlock extends Block {
    /** Action id checked via {@link PlayerActionEvent} before a player pulls the motor's shutoff breaker. */
    public static final ResourceLocation SHUTOFF_ACTION = ApocFacility.id("rail_motor_shutoff");

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WALL = BooleanProperty.create("wall");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");

    private static final VoxelShape MOTOR_BODY = Block.box(2, 6, 2, 14, 16, 14);
    private static final VoxelShape WALL_NORTH = Shapes.or(MOTOR_BODY, Block.box(3, 2, 14, 13, 16, 16));
    private static final VoxelShape WALL_SOUTH = Shapes.or(MOTOR_BODY, Block.box(3, 2, 0, 13, 16, 2));
    private static final VoxelShape WALL_WEST = Shapes.or(MOTOR_BODY, Block.box(14, 2, 3, 16, 16, 13));
    private static final VoxelShape WALL_EAST = Shapes.or(MOTOR_BODY, Block.box(0, 2, 3, 2, 16, 13));

    public RailMotorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WALL, false)
                .setValue(POWERED, true)
                .setValue(BROKEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WALL, POWERED, BROKEN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!state.getValue(WALL)) {
            return MOTOR_BODY;
        }
        return switch (state.getValue(FACING)) {
            case SOUTH -> WALL_SOUTH;
            case WEST -> WALL_WEST;
            case EAST -> WALL_EAST;
            default -> WALL_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : ctx.getHorizontalDirection().getOpposite();
        boolean wall = isWallBacked(ctx.getLevel(), ctx.getClickedPos(), facing);
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(WALL, wall)
                .setValue(POWERED, true)
                .setValue(BROKEN, false);
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighborState,
            LevelAccessor level, BlockPos currentPos, BlockPos neighborPos) {
        Direction facing = state.getValue(FACING);
        boolean wall = isWallBacked(level, currentPos, facing);
        if (state.getValue(WALL) != wall) {
            return state.setValue(WALL, wall);
        }
        return state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide && level instanceof ServerLevel sl && !oldState.is(this)) {
            CeilingRailBlock.syncNeighborConnections(sl, pos);
            CeilingRailNetwork.refreshAround(sl, pos);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!level.isClientSide && level instanceof ServerLevel sl && !state.is(newState.getBlock())) {
            CeilingRailBlock.syncNeighborConnections(sl, pos);
            CeilingRailNetwork.refreshAround(sl, pos);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown() || state.getValue(BROKEN) || !state.getValue(POWERED)) {
            return InteractionResult.PASS;
        }
        if (!PlayerActionEvent.allowed(player, SHUTOFF_ACTION)) {
            return InteractionResult.FAIL;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        ServerLevel sl = (ServerLevel) level;
        sl.setBlock(pos, state.setValue(POWERED, false), Block.UPDATE_ALL);
        sl.playSound(null, pos, MilitaryBlocks.RAIL_MOTOR_SHUTOFF.get(), SoundSource.BLOCKS, 1.0F, 0.9F);
        sl.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.65F, 1.45F);
        sl.gameEvent(player, GameEvent.BLOCK_DEACTIVATE, pos);
        CeilingRailNetwork.refreshAround(sl, pos);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        super.onProjectileHit(level, state, hit, projectile);
        if (!(level instanceof ServerLevel sl)) return;
        BlockPos pos = hit.getBlockPos();
        if (projectile.getOwner() instanceof ServerPlayer sp && !sl.mayInteract(sp, pos)) {
            return;
        }
        breakMotor(sl, pos, state);
    }

    /** Called by facility hitscan weapons ({@code MachineGun}, {@code BallTurretWeapon}) when a round hits a rail motor. */
    public static boolean onWeaponHit(ServerLevel level, @Nullable ServerPlayer shooter, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(MilitaryBlocks.RAIL_MOTOR.get())) return false;
        if (shooter != null && !level.mayInteract(shooter, pos)) return false;
        return breakMotor(level, pos, state);
    }

    /** Transitions an intact motor to {@code broken=true, powered=false} with sparks, audio, and network BFS refresh. */
    public static boolean breakMotor(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.is(MilitaryBlocks.RAIL_MOTOR.get()) || state.getValue(BROKEN)) {
            return false;
        }
        level.setBlock(pos, state.setValue(BROKEN, true).setValue(POWERED, false), Block.UPDATE_ALL);
        level.playSound(null, pos, MilitaryBlocks.RAIL_MOTOR_BREAK.get(), SoundSource.BLOCKS, 1.15F, 0.95F + level.random.nextFloat() * 0.1F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5,
                14, 0.3, 0.25, 0.3, 0.12);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                6, 0.2, 0.2, 0.2, 0.03);
        CeilingRailNetwork.refreshAround(level, pos);
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    public static boolean isWallBacked(LevelReader level, BlockPos pos, Direction facing) {
        BlockPos back = pos.relative(facing.getOpposite());
        return level.getBlockState(back).isFaceSturdy(level, back, facing);
    }
}
