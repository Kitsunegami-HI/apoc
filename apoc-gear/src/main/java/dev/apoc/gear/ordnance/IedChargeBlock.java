package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Improvised 122mm artillery-shell IED wired to a keypad cellphone: dialed remotely up to 128m via
 * {@link CellphoneDetonatorItem}, rings for 0.7s, then detonates in a heavy 11.5m / 45-damage blast.
 */
public final class IedChargeBlock extends BaseEntityBlock {
    public static final MapCodec<IedChargeBlock> CODEC = simpleCodec(IedChargeBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE_NS = Block.box(3.0, 0.0, 1.0, 13.0, 7.0, 15.0);
    private static final VoxelShape SHAPE_EW = Block.box(1.0, 0.0, 3.0, 15.0, 7.0, 13.0);

    public IedChargeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? SHAPE_EW : SHAPE_NS;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportRigidBlock(level, pos.below());
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState candidate = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        return canSurvive(candidate, ctx.getLevel(), ctx.getClickedPos()) ? candidate : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null && level.getBlockEntity(pos) instanceof IedChargeBlockEntity be) {
            be.setOwner(OrdnanceBlast.OrdnanceOwner.of(placer));
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.is(Ordnance.CELLPHONE_DETONATOR.get())) {
            if (level instanceof ServerLevel serverLevel) {
                if (!PlayerActionEvent.allowed(player, CellphoneDetonatorItem.ACTION_DIAL)) {
                    return ItemInteractionResult.FAIL;
                }
                CellphoneDetonatorItem.dialOwned(serverLevel, player);
                player.getCooldowns().addCooldown(stack.getItem(), 20);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof IedChargeBlockEntity be) || be.isTriggered()) {
            return InteractionResult.CONSUME;
        }
        be.markDetonated();
        level.removeBlock(pos, false);
        ItemStack refund = new ItemStack(Ordnance.IED_CHARGE.get());
        if (!player.addItem(refund)) player.drop(refund, false);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof IedChargeBlockEntity be) {
            be.triggerIn(2);
        }
    }

    public void detonate(ServerLevel level, BlockPos pos, OrdnanceBlast.OrdnanceOwner owner) {
        if (level.getBlockState(pos).is(this)) {
            level.removeBlock(pos, false);
        }
        Vec3 center = Vec3.atBottomCenterOf(pos).add(0.0, 0.35, 0.0);
        OrdnanceBlast.breakBreakables(level, owner, center, 3.2);
        OrdnanceBlast.detonateShrapnel(
                level, owner, center, 11.5, 45.0F, 6.5,
                OrdnanceDamage.HIGH_EXPLOSIVE, 96.0F, ApocGear.id("ied_charge"));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new IedChargeBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.IED_CHARGE_BE.get(), IedChargeBlockEntity::serverTick);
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
