package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * C2 linear breaching charge: sticks to doors, walls, floors and ceilings and blows a hole a player gets through in
 * anything with explosion resistance up to {@link #MAX_RESISTANCE} (earth, wood, wooden doors, glass, wool; not stone).
 * On a wall the opening is one wide and two tall, two blocks deep; on a floor or ceiling, the block it sits on and the
 * one beyond. A wooden door goes whole, with its paired double door. Then it stuns and hurts whoever is behind the
 * breach. Unbreakable blocks (destroy speed below 0) stay.
 */
public final class C2ChargeBlock extends BaseEntityBlock {
    public static final MapCodec<C2ChargeBlock> CODEC = simpleCodec(C2ChargeBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ARMED = BooleanProperty.create("armed");
    public static final ResourceLocation ACTION_PRIME = ApocGear.id("prime_charge");
    /** C2 breaks blocks up to this explosion resistance: dirt, sand, wood, wooden doors, glass, wool; stone (6) stays. */
    public static final float MAX_RESISTANCE = 3.0F;

    private static final VoxelShape SHAPE_NORTH = Block.box(4.5, 2.0, 13.5, 11.5, 14.5, 16.0);
    private static final VoxelShape SHAPE_SOUTH = Block.box(4.5, 2.0, 0.0, 11.5, 14.5, 2.5);
    private static final VoxelShape SHAPE_WEST = Block.box(13.5, 2.0, 4.5, 16.0, 14.5, 11.5);
    private static final VoxelShape SHAPE_EAST = Block.box(0.0, 2.0, 4.5, 2.5, 14.5, 11.5);
    private static final VoxelShape SHAPE_UP = Block.box(4.5, 0.0, 2.0, 11.5, 2.5, 14.5);
    private static final VoxelShape SHAPE_DOWN = Block.box(4.5, 13.5, 1.5, 11.5, 16.0, 14.0);

    public C2ChargeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ARMED, false));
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
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            case UP -> SHAPE_UP;
            case DOWN -> SHAPE_DOWN;
            default -> SHAPE_NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState clicked = defaultBlockState().setValue(FACING, ctx.getClickedFace());
        if (canSurvive(clicked, ctx.getLevel(), ctx.getClickedPos())) return clicked;
        for (Direction looking : ctx.getNearestLookingDirections()) {
            BlockState candidate = defaultBlockState().setValue(FACING, looking.getOpposite());
            if (canSurvive(candidate, ctx.getLevel(), ctx.getClickedPos())) return candidate;
        }
        return null;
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
        if (supportState.isAir()) return false;
        if (supportState.getBlock() instanceof DoorBlock || supportState.getBlock() instanceof TrapDoorBlock) return true;
        return supportState.isFaceSturdy(level, support, facing)
                || !supportState.getCollisionShape(level, support).isEmpty();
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
            ItemStack refund = new ItemStack(Ordnance.C2_CHARGE.get());
            if (!player.addItem(refund)) player.drop(refund, false);
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
            return InteractionResult.CONSUME;
        }

        if (!PlayerActionEvent.allowed(player, ACTION_PRIME)) return InteractionResult.FAIL;
        be.arm(30);
        level.playSound(null, pos, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1.0F, 1.3F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof PlacedChargeBlockEntity be) {
            be.arm(2);
        }
    }

    public void detonate(ServerLevel level, BlockPos pos, BlockState state, OrdnanceBlast.OrdnanceOwner owner) {
        Direction outward = state.getValue(FACING);
        Direction breachDir = outward.getOpposite();
        BlockPos doorPos = pos.relative(breachDir);
        Entity attacker = owner.resolve(level);

        // Remove the charge block before breaking what it sticks to so neighbor checks never drop a duplicate item.
        level.removeBlock(pos, false);

        Vec3 at = Vec3.atCenterOf(pos);
        OrdnanceBlast.destroyBlocks(level, owner, at, breachTargets(level, doorPos, breachDir, OrdnanceBlast.probe(level, at)));

        boolean breached = level.getBlockState(doorPos).getCollisionShape(level, doorPos).isEmpty();
        Vec3 forwardVec = Vec3.atLowerCornerOf(breachDir.getNormal());
        Vec3 breachOrigin = breached
                ? Vec3.atCenterOf(doorPos).add(forwardVec.scale(0.35))
                : Vec3.atCenterOf(pos);

        // Directional overpressure & concussive stun cone into the room behind the door.
        double reach = 5.5;
        AABB forwardArea = new AABB(breachOrigin, breachOrigin).inflate(reach);
        for (Entity target : level.getEntities((Entity) null, forwardArea,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
            Vec3 delta = target.getBoundingBox().getCenter().subtract(breachOrigin);
            double dist = delta.length();
            if (dist > reach) continue;
            Vec3 dir = dist > 1.0e-5 ? delta.scale(1.0 / dist) : forwardVec;
            double dot = dir.dot(forwardVec);
            if (dot < 0.25 && dist > 1.2) continue;

            float seen = Explosion.getSeenPercent(breachOrigin, target);
            if (seen <= 0.0F) continue;

            boolean frontDanger = dot < 0.0;
            float baseDmg = frontDanger ? 8.0F : (float) (24.0 - 16.0 * (dist / reach));
            target.hurt(OrdnanceDamage.directional(level, OrdnanceDamage.BREACH_BLAST, attacker, breachOrigin, dir),
                    baseDmg * seen);

            if (!frontDanger && target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 2));
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 1));
                living.push(forwardVec.x * 0.75 * seen, 0.25, forwardVec.z * 0.75 * seen);
                living.hurtMarked = true;
            }
        }

        OrdnanceBlast.armNearbyCharges(level, breachOrigin, 2.5);

        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, breachOrigin.x, breachOrigin.y, breachOrigin.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,
                breachOrigin.x, breachOrigin.y, breachOrigin.z, 16, 0.5, 0.5, 0.5, 0.08);
        level.playSound(null, breachOrigin.x, breachOrigin.y, breachOrigin.z,
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.4F, 1.05F);
        NoiseEvent.post(level, breachOrigin, 68.0F, ApocGear.id("c2_charge"), attacker);
        AreaStrikeEvent.post(level, breachOrigin, (float) reach, 24.0F, ApocGear.id("c2_charge"), attacker);
    }

    /**
     * What a charge stuck to {@code support} (blasting along {@code breachDir}) opens. On a wall: the block it is stuck to
     * and the one above it (the one below instead, if the one above does not yield and the one below does), and the same
     * two one block further in. On a floor or ceiling: the block it is stuck to and the one beyond. A block further in
     * goes only if the one in front of it goes or is open. A wooden door's paired double door goes with it.
     */
    static List<BlockPos> breachTargets(ServerLevel level, BlockPos support, Direction breachDir, Explosion probe) {
        List<BlockPos> front = new ArrayList<>();
        front.add(support);
        if (breachDir.getAxis().isHorizontal()) {
            BlockPos above = support.above();
            BlockPos below = support.below();
            boolean useBelow = !yields(level, above, probe) && yields(level, below, probe);
            front.add(useBelow ? below : above);
        }

        Set<BlockPos> out = new LinkedHashSet<>();
        for (BlockPos pos : front) {
            boolean goes = yields(level, pos, probe);
            if (goes) out.add(pos);
            BlockPos behind = pos.relative(breachDir);
            if ((goes || level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) && yields(level, behind, probe)) {
                out.add(behind);
            }
        }

        BlockState state = level.getBlockState(support);
        if (state.getBlock() instanceof DoorBlock && out.contains(support)) {
            // Paired double doors: same DoorBlock + facing, opposite hinge beside it.
            Direction doorFacing = state.getValue(DoorBlock.FACING);
            DoorHingeSide hinge = state.getValue(DoorBlock.HINGE);
            Direction side = hinge == DoorHingeSide.LEFT ? doorFacing.getClockWise() : doorFacing.getCounterClockWise();
            BlockPos pairPos = support.relative(side);
            BlockState pairState = level.getBlockState(pairPos);
            if (pairState.is(state.getBlock())
                    && pairState.getValue(DoorBlock.FACING) == doorFacing
                    && pairState.getValue(DoorBlock.HINGE) != hinge
                    && yields(level, pairPos, probe)) {
                out.add(pairPos);
            }
        }
        return new ArrayList<>(out);
    }

    private static boolean yields(ServerLevel level, BlockPos pos, Explosion probe) {
        return OrdnanceBlast.yields(level, pos, MAX_RESISTANCE, probe);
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
