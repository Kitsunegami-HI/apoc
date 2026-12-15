package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Modular 1-block tripwire line: automatically connects along {@link #AXIS} with adjacent segments; right-click any
 * {@code #apoc_gear:throwables} item to mount it, and tripping any segment springs the whole line and activates every
 * mounted throwable in place.
 */
public final class TripwireTrapBlock extends BaseEntityBlock {
    public static final MapCodec<TripwireTrapBlock> CODEC = simpleCodec(TripwireTrapBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty NEG = BooleanProperty.create("neg");
    public static final BooleanProperty POS = BooleanProperty.create("pos");
    public static final BooleanProperty LOADED = BooleanProperty.create("loaded");
    public static final ResourceLocation ACTION_ARM_TRIPWIRE = ApocGear.id("arm_tripwire");

    private static final int MAX_CHAIN_EACH_WAY = 16;
    private static final VoxelShape SHAPE_X = Block.box(0.0, 0.0, 5.5, 16.0, 5.0, 10.5);
    private static final VoxelShape SHAPE_Z = Block.box(5.5, 0.0, 0.0, 10.5, 5.0, 16.0);

    public TripwireTrapBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(AXIS, Direction.Axis.X)
                .setValue(NEG, false)
                .setValue(POS, false)
                .setValue(LOADED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, NEG, POS, LOADED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!canSurviveAt(level, pos)) return null;

        boolean hasXNeighbor = isTripwireAxis(level, pos.west(), Direction.Axis.X)
                || isTripwireAxis(level, pos.east(), Direction.Axis.X);
        boolean hasZNeighbor = isTripwireAxis(level, pos.north(), Direction.Axis.Z)
                || isTripwireAxis(level, pos.south(), Direction.Axis.Z);
        Direction.Axis axis;
        if (hasXNeighbor && !hasZNeighbor) {
            axis = Direction.Axis.X;
        } else if (hasZNeighbor && !hasXNeighbor) {
            axis = Direction.Axis.Z;
        } else {
            // Stretch across the doorway perpendicular to the player's viewing direction.
            axis = ctx.getHorizontalDirection().getClockWise().getAxis();
        }
        return withConnections(defaultBlockState().setValue(AXIS, axis), level, pos);
    }

    private BlockState withConnections(BlockState state, LevelReader level, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        boolean neg = isTripwireAxis(level, pos.relative(negDir(axis)), axis);
        boolean posEnd = isTripwireAxis(level, pos.relative(posDir(axis)), axis);
        return state.setValue(NEG, neg).setValue(POS, posEnd);
    }

    private static boolean isTripwireAxis(LevelReader level, BlockPos pos, Direction.Axis axis) {
        BlockState s = level.getBlockState(pos);
        return s.getBlock() instanceof TripwireTrapBlock && s.getValue(AXIS) == axis;
    }

    public static Direction negDir(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
    }

    public static Direction posDir(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canSurviveAt(level, pos);
    }

    private static boolean canSurviveAt(LevelReader level, BlockPos pos) {
        return !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        Direction.Axis axis = state.getValue(AXIS);
        if (dir == negDir(axis)) {
            return state.setValue(NEG, neighbor.getBlock() instanceof TripwireTrapBlock && neighbor.getValue(AXIS) == axis);
        }
        if (dir == posDir(axis)) {
            return state.setValue(POS, neighbor.getBlock() instanceof TripwireTrapBlock && neighbor.getValue(AXIS) == axis);
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TripwireTrapBlockEntity be)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (ThrowableOrdnanceItem.canMountOnTripwire(stack) && be.payload().isEmpty() && !player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                if (!PlayerActionEvent.allowed(player, ACTION_ARM_TRIPWIRE)) return ItemInteractionResult.FAIL;
                be.setPayload(stack, OrdnanceBlast.OrdnanceOwner.of(player), 15);
                if (!player.getAbilities().instabuild) stack.shrink(1);
                level.playSound(null, pos, SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.9F, 1.1F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!be.payload().isEmpty()) {
            if (player.isShiftKeyDown() || (hand == InteractionHand.MAIN_HAND && stack.isEmpty())) {
                if (!level.isClientSide) {
                    ItemStack removed = be.clearPayload();
                    if (!removed.isEmpty() && !player.addItem(removed)) player.drop(removed, false);
                    level.playSound(null, pos, SoundEvents.TRIPWIRE_DETACH, SoundSource.BLOCKS, 0.9F, 1.1F);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TripwireTrapBlockEntity be) || be.payload().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!player.isShiftKeyDown() && !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack removed = be.clearPayload();
            if (!removed.isEmpty() && !player.addItem(removed)) player.drop(removed, false);
            level.playSound(null, pos, SoundEvents.TRIPWIRE_DETACH, SoundSource.BLOCKS, 0.9F, 1.1F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof TripwireTrapBlockEntity be && !be.isSprung() && !be.payload().isEmpty()) {
                Containers.dropItemStack(
                        level, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, be.detachPayloadForRemoval());
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)) return;
        if (!(entity instanceof LivingEntity) || entity.isSpectator() || entity.isIgnoringBlockTriggers()) return;
        net.minecraft.world.phys.AABB wireBox = state.getShape(serverLevel, pos).bounds().move(pos);
        if (!entity.getBoundingBox().intersects(wireBox)) return;

        Direction.Axis axis = state.getValue(AXIS);
        List<BlockPos> chain = collectChain(serverLevel, pos, axis);

        boolean anyLoaded = false;
        for (BlockPos p : chain) {
            if (serverLevel.getBlockEntity(p) instanceof TripwireTrapBlockEntity be) {
                if (be.isInGrace()) return;
                if (!be.payload().isEmpty()) anyLoaded = true;
            }
        }
        if (!anyLoaded) return;

        record ArmedPayload(BlockPos pos, ItemStack stack, OrdnanceBlast.OrdnanceOwner owner) {}
        List<ArmedPayload> armed = new ArrayList<>();
        for (BlockPos p : chain) {
            if (serverLevel.getBlockEntity(p) instanceof TripwireTrapBlockEntity be) {
                be.markSprung();
                if (!be.payload().isEmpty()) {
                    armed.add(new ArmedPayload(p.immutable(), be.payload().copyWithCount(1), be.ownerInfo()));
                }
            }
        }

        for (BlockPos p : chain) {
            serverLevel.removeBlock(p, false);
        }

        serverLevel.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 1.0F, 1.3F);
        serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.85F);

        for (ArmedPayload entry : armed) {
            Vec3 activateAt = Vec3.atBottomCenterOf(entry.pos()).add(0.0, 0.2, 0.0);
            if (!ThrowableOrdnanceItem.activateInPlace(serverLevel, activateAt, entry.owner(), entry.stack())) {
                Containers.dropItemStack(serverLevel, activateAt.x, activateAt.y, activateAt.z, entry.stack());
            }
        }
    }

    private static List<BlockPos> collectChain(ServerLevel level, BlockPos origin, Direction.Axis axis) {
        List<BlockPos> chain = new ArrayList<>();
        chain.add(origin.immutable());
        for (Direction dir : new Direction[] {negDir(axis), posDir(axis)}) {
            for (int step = 1; step <= MAX_CHAIN_EACH_WAY; step++) {
                BlockPos next = origin.relative(dir, step);
                BlockState s = level.getBlockState(next);
                if (!(s.getBlock() instanceof TripwireTrapBlock) || s.getValue(AXIS) != axis) break;
                chain.add(next.immutable());
            }
        }
        return chain;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TripwireTrapBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.TRIPWIRE_TRAP_BE.get(), TripwireTrapBlockEntity::serverTick);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        if (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90) {
            Direction.Axis toggled = state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            return state.setValue(AXIS, toggled);
        }
        return state;
    }
}
