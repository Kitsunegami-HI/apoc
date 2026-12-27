package dev.apoc.gear.ordnance;

import com.mojang.serialization.MapCodec;
import dev.apoc.gear.ApocGear;
import dev.apoc.lib.service.MedicalApi;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * PMN-2 concealed pressure anti-personnel mine: detonates low at foot level, shredding legs and inflicting heavy
 * bleeding within close proximity while remaining instantly lethal to anyone stepping directly onto it.
 */
public final class PressureMineBlock extends BaseEntityBlock {
    public static final MapCodec<PressureMineBlock> CODEC = simpleCodec(PressureMineBlock::new);
    private static final VoxelShape SHAPE = Block.box(4.0, 0.0, 4.0, 12.0, 2.0, 12.0);
    private static final ResourceLocation HEAVY_BLEED = ResourceLocation.fromNamespaceAndPath("apoc_medical", "heavy_bleed");

    public PressureMineBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer != null && level.getBlockEntity(pos) instanceof PressureMineBlockEntity be) {
            be.setOwner(OrdnanceBlast.OrdnanceOwner.of(placer));
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof PressureMineBlockEntity be) || be.isTriggered()) {
            return InteractionResult.CONSUME;
        }
        // Only disarm safely when crouching outside the central pressure pad.
        double dx = player.getX() - (pos.getX() + 0.5);
        double dz = player.getZ() - (pos.getZ() + 0.5);
        if (Math.hypot(dx, dz) < 0.42) {
            return InteractionResult.FAIL;
        }
        be.markDetonated();
        level.removeBlock(pos, false);
        ItemStack refund = new ItemStack(Ordnance.PRESSURE_MINE.get());
        if (!player.addItem(refund)) player.drop(refund, false);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.8F, 1.1F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide && level.getBlockEntity(hit.getBlockPos()) instanceof PressureMineBlockEntity be) {
            be.triggerIn(1);
        }
    }

    public void detonate(ServerLevel level, BlockPos pos, OrdnanceBlast.OrdnanceOwner owner) {
        if (level.getBlockState(pos).is(this)) {
            level.removeBlock(pos, false);
        }
        Vec3 center = Vec3.atBottomCenterOf(pos).add(0.0, 0.25, 0.0);
        OrdnanceBlast.detonateShrapnel(
                level, owner, center, 4.0, 28.0F, 1.5,
                OrdnanceDamage.SHRAPNEL_BLAST, 72.0F, ApocGear.id("pressure_mine"));
        AABB bleedZone = new AABB(center, center).inflate(1.6);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, bleedZone,
                e -> e.isAlive() && !e.isSpectator())) {
            if (victim.position().distanceToSqr(center) <= 1.6 * 1.6) {
                MedicalApi.get().injure(victim, HEAVY_BLEED, 0.8F,
                        new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 1));
            }
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PressureMineBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Ordnance.PRESSURE_MINE_BE.get(), PressureMineBlockEntity::serverTick);
    }
}
