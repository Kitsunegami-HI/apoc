package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.GearConfig;
import dev.apoc.lib.event.NoiseEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Thrown (or dispensed) chemlight or road flare. It bounces gently off walls and, where it comes down on a sturdy floor,
 * becomes a {@link GlowStickBlock}, placed as a block is placed (the block-place event, so protection may refuse it).
 * Where it cannot become a block (no sturdy floor, no room, refused) it stays where it stopped as this entity, lying
 * there: it glows (but lights nothing around it, as entities give no light), still falls if its ground goes, is picked up
 * by a right-click if it is a chemlight, and as a road flare burns out like the block and is gone. A chemlight lying so
 * goes out after as long as the block glows ({@link GearConfig#chemlightTicks}, counted while it is loaded) and is gone.
 */
public class ThrownGlowStickEntity extends ThrowableItemProjectile {
    private static final EntityDataAccessor<Boolean> DATA_RESTING = SynchedEntityData.defineId(
            ThrownGlowStickEntity.class, EntityDataSerializers.BOOLEAN);

    private int burnTicks = GlowStickBlockEntity.FLARE_BURN_TICKS;
    /** Ticks a chemlight has lain glowing, loaded. */
    private int glowedTicks;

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
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_RESTING, false);
    }

    /** Whether it lies where it stopped, as an entity, instead of flying. */
    public boolean isResting() {
        return entityData.get(DATA_RESTING);
    }

    public boolean isFlare() {
        return getItem().is(Ordnance.ROAD_FLARE.get());
    }

    public boolean isInfrared() {
        return getItem().is(Ordnance.CHEMLIGHT_IR.get());
    }

    /** Ticks a resting road flare has left to burn. */
    public int burnTicks() {
        return burnTicks;
    }

    public void setBurnTicks(int ticks) {
        this.burnTicks = Math.max(0, ticks);
    }

    /** Ticks a resting chemlight has glowed. */
    public int glowedTicks() {
        return glowedTicks;
    }

    /** For GameTests, which do not wait half an hour. */
    public void setGlowedTicks(int ticks) {
        this.glowedTicks = Math.max(0, ticks);
    }

    /** The block this stick would be, lit and facing the way it flew; null for an item that is no glow stick. */
    public @Nullable BlockState glowState() {
        if (!(getItem().getItem() instanceof GlowStickItem item)) return null;
        return item.glowBlock().defaultBlockState()
                .setValue(GlowStickBlock.FACING, Direction.fromYRot(getYRot()))
                .setValue(GlowStickBlock.LIT, true);
    }

    @Override
    public void tick() {
        if (isResting()) {
            tickResting();
            return;
        }
        super.tick();
        if (level().isClientSide && tickCount % 2 == 0) {
            if (isFlare()) {
                level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), 0.0, 0.01, 0.0);
            } else if (!isInfrared()) {
                level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
            }
        }
    }

    private void tickResting() {
        baseTick();
        // As a dropped item lies: re-checked now and then while still, so it falls once its ground goes.
        if (!onGround() || getDeltaMovement().horizontalDistanceSqr() > 1.0E-5 || (tickCount + getId()) % 4 == 0) {
            applyGravity();
            move(MoverType.SELF, getDeltaMovement());
            double friction = onGround() ? 0.5 : 0.98;
            setDeltaMovement(getDeltaMovement().multiply(friction, 0.98, friction));
        }
        if (level().isClientSide) {
            if (isFlare()) flareParticles();
            return;
        }
        if (!isFlare() && ++glowedTicks >= GearConfig.chemlightTicks()) {
            discard();
            return;
        }
        if (isFlare() && level() instanceof ServerLevel serverLevel) {
            if (burnTicks <= 0) {
                serverLevel.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45F, 1.4F);
                discard();
                return;
            }
            if (burnTicks % 40 == 0) {
                NoiseEvent.post(serverLevel, position().add(0.0, 0.1, 0.0), 20.0F, ApocGear.id("road_flare"), null);
                serverLevel.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.4F, 1.6F);
            }
            burnTicks--;
        }
    }

    private void flareParticles() {
        if (random.nextInt(3) == 0) {
            level().addParticle(ParticleTypes.FLAME,
                    getX() + (random.nextDouble() - 0.5) * 0.16, getY() + 0.14, getZ() + (random.nextDouble() - 0.5) * 0.16,
                    0.0, 0.025, 0.0);
        }
        if (random.nextInt(4) == 0) {
            level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.16, getZ(), 0.0, 0.035, 0.0);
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
        if (level().isClientSide || isRemoved() || isResting()) return;

        Direction dir = result.getDirection();
        Vec3 v = getDeltaMovement();
        if (dir != Direction.UP) {
            Vec3 normal = Vec3.atLowerCornerOf(dir.getNormal());
            double vn = v.dot(normal);
            Vec3 reflected = v.subtract(normal.scale(vn * 1.45)).scale(0.5);
            setPos(result.getLocation().add(normal.scale(getBbWidth() * 0.5 + 0.01)));
            if (reflected.lengthSqr() > 0.008) {
                setDeltaMovement(reflected);
                level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.BAMBOO_WOOD_HIT, SoundSource.PLAYERS, 0.35F, 1.5F);
                return;
            }
            // Too slow to bounce: on the floor in front of the wall if that holds it, else it slides down the wall.
            if (tryPlaceStick(result.getBlockPos().relative(dir))) {
                discard();
                return;
            }
            setDeltaMovement(0.0, Math.min(0.0, v.y), 0.0);
            return;
        }

        if (tryPlaceStick(result.getBlockPos().above())) {
            discard();
            return;
        }
        // It cannot become a block here: it stays, lying where it came down.
        Vec3 at = result.getLocation();
        setPos(at.x, at.y, at.z);
        setDeltaMovement(Vec3.ZERO);
        entityData.set(DATA_RESTING, true);
        level().playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.45F, 1.4F);
    }

    /**
     * Places the stick at {@code pos} as a block, if the spot can be replaced, the floor holds it and nothing refuses the
     * placing: the block-place event is fired as for an item placed by hand (the block set first, put back if cancelled),
     * on behalf of the thrower if they are a player in this level, else of the stick itself.
     */
    private boolean tryPlaceStick(BlockPos pos) {
        if (!(level() instanceof ServerLevel level)) return false;
        BlockState state = glowState();
        if (state == null) return false;
        if (!level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level, pos)) return false;
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.setBlock(pos, state, Block.UPDATE_ALL)) return false;
        if (EventHooks.onBlockPlace(placer(), snapshot, Direction.UP)) {
            level.restoringBlockSnapshots = true;
            snapshot.restore(snapshot.getFlags() | Block.UPDATE_CLIENTS);
            level.restoringBlockSnapshots = false;
            return false;
        }
        if (state.getBlock() instanceof GlowStickBlock block) block.startGlow(level, pos);
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.45F, 1.4F);
        return true;
    }

    private Entity placer() {
        Entity owner = getOwner();
        return owner instanceof Player player && player.level() == level() && !player.isRemoved() ? player : this;
    }

    /** A lying chemlight goes back into the hand that picks it up (or drops at the player if there is no room). */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isResting() || isFlare() || isRemoved()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            ItemStack stack = getItem().copyWithCount(1);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.55F, 1.25F);
            discard();
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** Lying, it can be aimed at (to pick up); nothing flying hits it. */
    @Override
    public boolean isPickable() {
        return isResting();
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public float getPickRadius() {
        return isResting() ? 0.1F : 0.0F;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Resting", isResting());
        tag.putInt("BurnTicks", burnTicks);
        tag.putInt("GlowedTicks", glowedTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_RESTING, tag.getBoolean("Resting"));
        if (tag.contains("BurnTicks")) burnTicks = tag.getInt("BurnTicks");
        glowedTicks = tag.getInt("GlowedTicks");
    }
}
