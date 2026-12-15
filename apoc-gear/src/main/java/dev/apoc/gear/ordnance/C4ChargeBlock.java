package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * C4 M112 plastic explosive brick with radio receiver: sticks to any 6 faces, detonates remotely via {@link M57DetonatorItem}
 * or on a 3s timer when clicked directly. It blows a 3 x 3 hole, two blocks deep, into the face it sits on, through anything
 * with explosion resistance up to {@link #MAX_RESISTANCE} (stone, bricks, deepslate, concrete, iron doors and bars; not
 * obsidian or unbreakable blocks), clears {@code #apoc:breakable} barricades and glass around it, and throws shrapnel.
 */
public final class C4ChargeBlock extends BaseEntityBlock {
    public static final MapCodec<C4ChargeBlock> CODEC = simpleCodec(C4ChargeBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ARMED = C2ChargeBlock.ARMED;
    /** C4 breaks blocks up to this explosion resistance: stone, cobblestone, bricks, deepslate (6), iron doors (5). */
    public static final float MAX_RESISTANCE = 6.0F;

    private static final VoxelShape SHAPE_UP = Block.box(3.5, 0.0, 4.5, 12.5, 5.0, 11.5);
    private static final VoxelShape SHAPE_DOWN = Block.box(3.5, 11.0, 4.5, 12.5, 16.0, 11.5);
    private static final VoxelShape SHAPE_NORTH = Block.box(3.5, 4.5, 11.0, 12.5, 11.5, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(3.5, 4.5, 0.0, 12.5, 11.5, 5.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 4.5, 3.5, 5.0, 11.5, 12.5);
    private static final VoxelShape SHAPE_WEST = Block.box(11.0, 4.5, 3.5, 16.0, 11.5, 12.5);

    public C4ChargeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(ARMED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ARMED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_UP;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState candidate = defaultBlockState().setValue(FACING, ctx.getClickedFace());
        return canSurvive(candidate, ctx.getLevel(), ctx.getClickedPos()) ? candidate : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null && level.getBlockEntity(pos) instanceof PlacedChargeBlockEntity be) {
            be.setOwner(OrdnanceBlast.OrdnanceOwner.of(placer));
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockPos support = pos.relative(facing.getOpposite());
        BlockState supportState = level.getBlockState(support);
        return !supportState.isAir() && !supportState.getCollisionShape(level, support).isEmpty();
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(Ordnance.M57_DETONATOR.get())) {
            if (level instanceof ServerLevel serverLevel) {
                if (!PlayerActionEvent.allowed(player, M57DetonatorItem.ACTION_DETONATE)) {
                    return ItemInteractionResult.FAIL;
                }
                M57DetonatorItem.detonateOwned(serverLevel, player);
                player.getCooldowns().addCooldown(stack.getItem(), 8);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof PlacedChargeBlockEntity be)) return InteractionResult.PASS;
        if (be.isArmed()) return InteractionResult.CONSUME;

        if (player.isShiftKeyDown()) {
            be.markDetonated();
            level.removeBlock(pos, false);
            ItemStack refund = new ItemStack(Ordnance.C4_CHARGE.get());
            if (!player.addItem(refund)) player.drop(refund, false);
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
            return InteractionResult.CONSUME;
        }

        if (!PlayerActionEvent.allowed(player, C2ChargeBlock.ACTION_PRIME)) return InteractionResult.FAIL;
        be.arm(60);
        level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.8F, 1.85F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof PlacedChargeBlockEntity be) {
            be.arm(2);
        }
    }

    public void detonate(ServerLevel level, BlockPos pos, BlockState state, OrdnanceBlast.OrdnanceOwner owner) {
        level.removeBlock(pos, false);
        Vec3 center = Vec3.atCenterOf(pos);
        Direction into = state.getValue(FACING).getOpposite();
        Set<BlockPos> targets = new LinkedHashSet<>(holeTargets(level, pos.relative(into), into, OrdnanceBlast.probe(level, center)));
        targets.addAll(OrdnanceBlast.breakablesWithin(level, center, 3.5));
        OrdnanceBlast.destroyBlocks(level, owner, center, targets);
        OrdnanceBlast.detonateShrapnel(
                level, owner, center, 7.0, 46.0F, 0.0,
                OrdnanceDamage.HIGH_EXPLOSIVE, 85.0F, ApocGear.id("c4_charge"));
    }

    /**
     * The hole a charge stuck to {@code support} blows: the 3 x 3 square of the face centred on that block, and the square
     * behind it. A block behind goes only if the one in front of it goes or is open.
     */
    static List<BlockPos> holeTargets(ServerLevel level, BlockPos support, Direction into, Explosion probe) {
        Direction.Axis[] across = new Direction.Axis[2];
        int n = 0;
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (axis != into.getAxis()) across[n++] = axis;
        }
        Direction u = Direction.get(Direction.AxisDirection.POSITIVE, across[0]);
        Direction v = Direction.get(Direction.AxisDirection.POSITIVE, across[1]);
        List<BlockPos> out = new ArrayList<>();
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos front = support.relative(u, a).relative(v, b);
                boolean goes = OrdnanceBlast.yields(level, front, MAX_RESISTANCE, probe);
                if (goes) out.add(front);
                BlockPos behind = front.relative(into);
                if ((goes || level.getBlockState(front).getCollisionShape(level, front).isEmpty())
                        && OrdnanceBlast.yields(level, behind, MAX_RESISTANCE, probe)) {
                    out.add(behind);
                }
            }
        }
        return out;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PlacedChargeBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.PLACED_CHARGE_BE.get(), PlacedChargeBlockEntity::serverTick);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
