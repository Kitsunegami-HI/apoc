package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Deployable steel mobile ballistic cover (1.0-block solid collider with armoured glass viewport slit).
 * Absorbs bullets and explosive shrapnel while tracking durability across packing/redeployment.
 */
public final class DeployableShieldBlock extends BaseEntityBlock {
    public static final MapCodec<DeployableShieldBlock> CODEC = simpleCodec(DeployableShieldBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final ResourceLocation ACTION_PACK = ApocGear.id("pack_shield");
    public static final int MAX_DURABILITY = 160;

    private static final VoxelShape SHAPE_NS = Block.box(0.0, 0.0, 5.0, 16.0, 16.0, 11.0);
    private static final VoxelShape SHAPE_EW = Block.box(5.0, 0.0, 0.0, 11.0, 16.0, 16.0);

    public DeployableShieldBlock(Properties properties) {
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
        return getShape(state, level, pos, ctx);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof DeployableShieldBlockEntity be) {
            be.setDamageTaken(stack.getDamageValue());
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!PlayerActionEvent.allowed(player, ACTION_PACK)) return InteractionResult.FAIL;
        int dmg = 0;
        if (level.getBlockEntity(pos) instanceof DeployableShieldBlockEntity be) {
            dmg = be.damageTaken();
        }
        level.removeBlock(pos, false);
        ItemStack packed = new ItemStack(Ordnance.DEPLOYABLE_SHIELD.get());
        packed.setDamageValue(Math.min(MAX_DURABILITY - 1, dmg));
        if (!player.addItem(packed)) player.drop(packed, false);
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 1.2F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            applyWear(serverLevel, hit.getBlockPos(), 2);
            serverLevel.playSound(null, hit.getBlockPos(), SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.35F, 1.7F);
        }
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel serverLevel) {
            applyWear(serverLevel, pos, 35);
        }
    }

    /** A blast wears it and leaves it standing ({@link #onBlockExploded}): nothing to drop. */
    @Override
    public boolean dropFromExplosion(Explosion explosion) {
        return false;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        ItemStack stack = new ItemStack(Ordnance.DEPLOYABLE_SHIELD.get());
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof DeployableShieldBlockEntity be) {
            stack.setDamageValue(Math.min(MAX_DURABILITY - 1, be.damageTaken()));
        }
        return List.of(stack);
    }

    /** Applies structural wear from blasts posted through {@link AreaStrikeEvent}. */
    public static void onAreaStrike(AreaStrikeEvent event) {
        ServerLevel level = event.level();
        Vec3 center = event.center();
        double reach = Math.min(8.0, event.radius());
        int r = Mth.ceil(reach);
        double rSq = reach * reach;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (!level.isLoaded(pos) || !level.getBlockState(pos).is(Ordnance.DEPLOYABLE_SHIELD_BLOCK.get())) continue;
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            applyWear(level, pos.immutable(), 35);
        }
    }

    public static void applyWear(ServerLevel level, BlockPos pos, int amount) {
        if (!(level.getBlockEntity(pos) instanceof DeployableShieldBlockEntity be)) return;
        if (be.addDamage(amount)) {
            level.removeBlock(pos, false);
            level.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1.0F, 0.85F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()),
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 16, 0.3, 0.3, 0.3, 0.1);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeployableShieldBlockEntity(pos, state);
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
