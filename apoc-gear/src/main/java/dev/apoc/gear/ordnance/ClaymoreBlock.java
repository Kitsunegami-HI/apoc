package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * M18A1 Claymore directional anti-personnel mine: faces downrange away from the placer, triggers on movement in a
 * 60-degree forward cone or via {@link M57DetonatorItem}, and fires directional shrapnel out to 8 meters.
 */
public final class ClaymoreBlock extends BaseEntityBlock {
    public static final MapCodec<ClaymoreBlock> CODEC = simpleCodec(ClaymoreBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE_NS = Block.box(2.0, 0.0, 5.5, 14.0, 10.5, 10.5);
    private static final VoxelShape SHAPE_EW = Block.box(5.5, 0.0, 2.0, 10.5, 10.5, 14.0);
    private static final double LETHAL_RANGE = 8.0;
    private static final double BACKBLAST_RANGE = 1.5;

    public ClaymoreBlock(Properties properties) {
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
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState candidate = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        return canSurvive(candidate, ctx.getLevel(), ctx.getClickedPos()) ? candidate : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null && level.getBlockEntity(pos) instanceof ClaymoreBlockEntity be) {
            be.setOwner(OrdnanceBlast.OrdnanceOwner.of(placer));
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }

    @Override
    protected BlockState updateShape(
            BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !canSurvive(state, level, pos)) {
            if (level.getBlockEntity(pos) instanceof ClaymoreBlockEntity be && be.isTriggered()) {
                return state;
            }
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ClaymoreBlockEntity be
                && be.isTriggered()) {
            return List.of();
        }
        return super.getDrops(state, params);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        OrdnanceBlast.OrdnanceOwner pendingBlastOwner = null;
        if (!state.is(newState.getBlock())
                && level instanceof ServerLevel
                && level.getBlockEntity(pos) instanceof ClaymoreBlockEntity be
                && be.isTriggered()
                && !be.isDetonated()) {
            pendingBlastOwner = be.ownerInfo();
            be.markDetonated();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (pendingBlastOwner != null && level instanceof ServerLevel serverLevel) {
            detonate(serverLevel, pos, state, pendingBlastOwner);
        }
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
        if (!player.isShiftKeyDown() || !(level.getBlockEntity(pos) instanceof ClaymoreBlockEntity be)) {
            return InteractionResult.PASS;
        }
        if (be.isTriggered()) {
            return InteractionResult.CONSUME;
        }
        // Only disarm safely when outside the lethal front trigger cone.
        Vec3 forward = Vec3.atLowerCornerOf(state.getValue(FACING).getNormal());
        Vec3 toPlayer = player.position().subtract(Vec3.atCenterOf(pos));
        double horiz = Math.hypot(toPlayer.x, toPlayer.z);
        if (horiz > 0.05 && (toPlayer.x * forward.x + toPlayer.z * forward.z) / horiz >= ClaymoreBlockEntity.CONE_COS) {
            return InteractionResult.FAIL;
        }
        be.markDetonated();
        level.removeBlock(pos, false);
        ItemStack refund = new ItemStack(Ordnance.CLAYMORE.get());
        if (!player.addItem(refund)) player.drop(refund, false);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof ClaymoreBlockEntity be) {
            be.triggerIn(1);
        }
    }

    public void detonate(ServerLevel level, BlockPos pos, BlockState state, OrdnanceBlast.OrdnanceOwner owner) {
        Direction facing = state.getValue(FACING);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        Entity attacker = owner.resolve(level);

        if (level.getBlockState(pos).is(this)) {
            level.removeBlock(pos, false);
        }

        Vec3 origin = Vec3.atBottomCenterOf(pos).add(0.0, 0.4, 0.0);
        AABB area = new AABB(origin, origin).inflate(LETHAL_RANGE);
        for (Entity target : level.getEntities((Entity) null, area,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
            Vec3 delta = target.getBoundingBox().getCenter().subtract(origin);
            double dist = delta.length();
            if (dist > LETHAL_RANGE) continue;
            Vec3 norm = dist > 1.0e-5 ? delta.scale(1.0 / dist) : forward;
            double horiz = Math.hypot(delta.x, delta.z);
            double horizDot = horiz > 1.0e-5 ? (delta.x * forward.x + delta.z * forward.z) / horiz : 1.0;
            boolean inFrontCone = horizDot >= ClaymoreBlockEntity.CONE_COS;

            if (!inFrontCone && dist > BACKBLAST_RANGE) continue;

            float seen = Explosion.getSeenPercent(origin, target);
            if (seen <= 0.0F) continue;

            float dmg = inFrontCone
                    ? (float) (42.0 - 28.0 * (dist / LETHAL_RANGE))
                    : (float) (10.0 * (1.0 - dist / BACKBLAST_RANGE));
            target.hurt(OrdnanceDamage.directional(level, OrdnanceDamage.SHRAPNEL_BLAST, attacker, origin, norm), dmg * seen);
            double push = inFrontCone ? 0.9 * (1.0 - dist / LETHAL_RANGE) : 0.3;
            target.push(norm.x * push * seen, 0.25, norm.z * push * seen);
            target.hurtMarked = true;
        }

        // Shatter glass inside the forward shrapnel fan.
        int r = Mth.ceil(LETHAL_RANGE);
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-r, -1, -r), pos.offset(r, 3, r))) {
            Vec3 offset = Vec3.atCenterOf(p).subtract(origin);
            double dist = offset.length();
            if (dist > LETHAL_RANGE || dist < 0.2) continue;
            double horiz = Math.hypot(offset.x, offset.z);
            if (horiz > 0.1 && (offset.x * forward.x + offset.z * forward.z) / horiz < ClaymoreBlockEntity.CONE_COS) {
                continue;
            }
            BlockState bs = level.getBlockState(p);
            if ((bs.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS)
                    || bs.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES))
                    && OrdnanceBlast.canModifyBlock(level, owner, p, bs)) {
                level.destroyBlock(p, false, attacker);
            }
        }

        OrdnanceBlast.armNearbyCharges(level, origin, 2.5);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
        for (int i = 0; i < 24; i++) {
            double spreadX = (level.random.nextDouble() - 0.5) * 0.55;
            double spreadY = (level.random.nextDouble() - 0.2) * 0.35;
            double spreadZ = (level.random.nextDouble() - 0.5) * 0.55;
            level.sendParticles(ParticleTypes.CRIT,
                    origin.x + forward.x * 0.3, origin.y, origin.z + forward.z * 0.3,
                    0, forward.x * 1.4 + spreadX, 0.1 + spreadY, forward.z * 1.4 + spreadZ, 0.8);
        }
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.8F, 1.0F);
        NoiseEvent.post(level, origin, 75.0F, ApocGear.id("claymore"), attacker);
        AreaStrikeEvent.post(level, origin.add(forward.scale(3.5)), 4.5F, 36.0F, ApocGear.id("claymore"), attacker);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ClaymoreBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.CLAYMORE_BE.get(), ClaymoreBlockEntity::serverTick);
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
