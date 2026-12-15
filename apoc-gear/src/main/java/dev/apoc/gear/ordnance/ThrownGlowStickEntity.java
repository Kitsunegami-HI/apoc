package dev.apoc.gear.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Thrown chemlight or road flare projectile that bounces gently off walls and places itself as a
 * {@link GlowStickBlock} upon landing on a solid surface.
 */
public class ThrownGlowStickEntity extends ThrowableItemProjectile {
    public ThrownGlowStickEntity(EntityType<? extends ThrownGlowStickEntity> type, Level level) {
        super(type, level);
    }

    public ThrownGlowStickEntity(Level level, LivingEntity owner, ItemStack stack) {
        super(Ordnance.THROWN_GLOW_STICK.get(), owner, level);
        setItem(stack);
    }

    @Override
    protected Item getDefaultItem() {
        return Ordnance.CHEMLIGHT_GREEN.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && tickCount % 2 == 0) {
            if (getItem().is(Ordnance.ROAD_FLARE.get())) {
                level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), 0.0, 0.01, 0.0);
            } else if (!getItem().is(Ordnance.CHEMLIGHT_IR.get())) {
                level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        setDeltaMovement(getDeltaMovement().scale(-0.25));
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (level().isClientSide) return;

        Direction dir = result.getDirection();
        Vec3 v = getDeltaMovement();
        if (dir != Direction.UP) {
            Vec3 normal = Vec3.atLowerCornerOf(dir.getNormal());
            double vn = v.dot(normal);
            Vec3 reflected = v.subtract(normal.scale(vn * 1.45)).scale(0.5);
            setPos(result.getLocation().add(normal.scale(0.06)));
            if (reflected.lengthSqr() > 0.008) {
                setDeltaMovement(reflected);
                level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BAMBOO_WOOD_HIT, SoundSource.PLAYERS, 0.35F, 1.5F);
                return;
            }
        }

        BlockPos placePos = result.getBlockPos().relative(dir);
        if (tryPlaceStick(placePos)) {
            discard();
            return;
        }
        // Fallback: check block directly at current position, otherwise drop the item cleanly.
        if (tryPlaceStick(blockPosition())) {
            discard();
            return;
        }
        ItemStack stack = getItem().copyWithCount(1);
        if (!stack.is(Ordnance.ROAD_FLARE.get())) {
            level().addFreshEntity(new ItemEntity(level(), getX(), getY() + 0.1, getZ(), stack));
        }
        discard();
    }

    private boolean tryPlaceStick(BlockPos pos) {
        ItemStack stack = getItem();
        if (!(stack.getItem() instanceof GlowStickItem item)) return false;
        BlockState existing = level().getBlockState(pos);
        if (!existing.canBeReplaced()) return false;
        Direction facing = Direction.fromYRot(getYRot());
        BlockState state = item.glowBlock().defaultBlockState()
                .setValue(GlowStickBlock.FACING, facing)
                .setValue(GlowStickBlock.LIT, true);
        if (!state.canSurvive(level(), pos)) return false;
        level().setBlock(pos, state, 3);
        level().playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.45F, 1.4F);
        return true;
    }
}
