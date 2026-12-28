package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * M4A1 SLAM wall/surface directional IR side-attack munition: projects an invisible infrared beam (visible only
 * through NVG/thermal), fires a focused high-explosive EFP cone, and supports remote detonation via {@link M57DetonatorItem}.
 */
public final class SlamMineBlock extends BaseEntityBlock {
    public static final MapCodec<SlamMineBlock> CODEC = simpleCodec(SlamMineBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    private static final double EFP_RANGE = 6.5;
    private static final double CONE_COS = Math.cos(Math.toRadians(28.0));

    private static final VoxelShape SHAPE_UP = Block.box(4.0, 0.0, 4.0, 12.0, 4.0, 12.0);
    private static final VoxelShape SHAPE_DOWN = Block.box(4.0, 12.0, 4.0, 12.0, 16.0, 12.0);
    private static final VoxelShape SHAPE_NORTH = Block.box(4.0, 4.0, 12.0, 12.0, 12.0, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(4.0, 4.0, 0.0, 12.0, 12.0, 4.0);
    private static final VoxelShape SHAPE_WEST = Block.box(12.0, 4.0, 4.0, 16.0, 12.0, 12.0);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 4.0, 4.0, 4.0, 12.0, 12.0);

    public SlamMineBlock(Properties properties) {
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
        return switch (state.getValue(FACING)) {
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
            default -> SHAPE_UP;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getClickedFace());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null && level.getBlockEntity(pos) instanceof SlamMineBlockEntity be) {
            be.setOwner(OrdnanceBlast.OrdnanceOwner.of(placer));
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
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof SlamMineBlockEntity be) || be.isTriggered()) {
            return InteractionResult.CONSUME;
        }
        be.markDetonated();
        level.removeBlock(pos, false);
        ItemStack refund = new ItemStack(Ordnance.SLAM_MINE.get());
        if (!player.addItem(refund)) player.drop(refund, false);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof SlamMineBlockEntity be) {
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

        Vec3 origin = Vec3.atCenterOf(pos).subtract(forward.scale(0.15));
        AABB area = new AABB(origin, origin).inflate(EFP_RANGE);
        for (Entity target : level.getEntities((Entity) null, area,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
            Vec3 delta = target.getBoundingBox().getCenter().subtract(origin);
            double dist = delta.length();
            if (dist > EFP_RANGE) continue;
            Vec3 norm = dist > 1.0e-5 ? delta.scale(1.0 / dist) : forward;
            boolean inCone = norm.dot(forward) >= CONE_COS;
            if (!inCone && dist > 2.0) continue;
            float seen = Explosion.getSeenPercent(origin, target);
            if (seen <= 0.0F) continue;
            float dmg = inCone
                    ? (float) (32.0 - 14.0 * (dist / EFP_RANGE))
                    : (float) (14.0 * (1.0 - dist / 2.0));
            target.hurt(OrdnanceDamage.directional(level, OrdnanceDamage.HIGH_EXPLOSIVE, attacker, origin, norm), dmg * seen);
            double push = inCone ? 0.95 * (1.0 - dist / EFP_RANGE) : 0.35;
            target.push(norm.x * push * seen, 0.25, norm.z * push * seen);
            target.hurtMarked = true;
        }

        OrdnanceBlast.breakBreakables(level, owner, origin, 2.0);
        OrdnanceBlast.shatterGlass(level, owner, origin, 3.0);
        OrdnanceBlast.armNearbyCharges(level, origin, 2.5);

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
        for (int i = 0; i < 18; i++) {
            level.sendParticles(ParticleTypes.CRIT,
                    origin.x + forward.x * 0.3, origin.y + forward.y * 0.3, origin.z + forward.z * 0.3,
                    0,
                    forward.x * 1.5 + (level.random.nextDouble() - 0.5) * 0.35,
                    forward.y * 1.5 + (level.random.nextDouble() - 0.5) * 0.35,
                    forward.z * 1.5 + (level.random.nextDouble() - 0.5) * 0.35,
                    0.85);
        }
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 2.8F, 0.95F);
        NoiseEvent.post(level, origin, 78.0F, ApocGear.id("slam_mine"), attacker);
        AreaStrikeEvent.post(level, origin, (float) EFP_RANGE, 32.0F, ApocGear.id("slam_mine"), attacker);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SlamMineBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.SLAM_MINE_BE.get(), SlamMineBlockEntity::serverTick);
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
