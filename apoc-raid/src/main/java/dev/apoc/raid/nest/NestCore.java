package dev.apoc.raid.nest;

import dev.apoc.raid.loot.MedicalLoot;
import java.util.Optional;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A nest's core: a lump of flesh with an eye, rooted where it stands. It does nothing itself but scream as it is hurt, and
 * all its nest does hangs on it ({@link Nests}): with it dead the veins fall away. One whose nest is no more goes too.
 *
 * <p>How roused the nest is goes to the clients with it, which beat its heart by that.
 */
public class NestCore extends Mob implements Enemy {
    private static final EntityDataAccessor<Byte> ALERT = SynchedEntityData.defineId(NestCore.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(NestCore.class, EntityDataSerializers.FLOAT);
    /** How long it takes to burst, dead. */
    public static final int BURST_TICKS = 14;
    /** Between beats, in ticks, at rest and fully roused. */
    private static final float SLOW = 32, FAST = 10;

    /** On the client: how far its heart has beaten, in beats. */
    private float beats = random.nextFloat(), beatsBefore = beats;
    /** On the client: which way its eye looks, off from the way it faces (degrees); how long until it blinks, and since it did. */
    private float eyeYaw, eyeYawBefore, eyePitch, eyePitchBefore;
    private int blinksIn = 60, blinked = BLINK;
    private static final int BLINK = 6;

    public NestCore(EntityType<? extends NestCore> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPersistenceRequired();
        xpReward = 0;
        refreshDimensions(); // the client is told of its size only when that is not the usual one
    }

    static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, NestKind.DEFAULT.health()).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0)
                .add(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1);
    }

    /** As its kind has it, whole. */
    void be(NestKind kind) {
        AttributeInstance health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(kind.health());
        setHealth(getMaxHealth());
        entityData.set(SIZE, kind.size());
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ALERT, (byte) 0);
        builder.define(SIZE, NestKind.DEFAULT.size());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SIZE.equals(key)) refreshDimensions();
    }

    /** How wide it is, in blocks. */
    public float size() {
        return entityData.get(SIZE);
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return EntityDimensions.fixed(size(), size() * 0.9f).withEyeHeight(size() * 0.5f);
    }

    /** How roused its nest is, 0–100. */
    public int alert() {
        return entityData.get(ALERT);
    }

    void alert(float alert) {
        byte to = (byte) Mth.clamp(Math.round(alert), 0, 100);
        if (to != entityData.get(ALERT)) entityData.set(ALERT, to);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            beatsBefore = beats;
            eyeYawBefore = eyeYaw;
            eyePitchBefore = eyePitch;
            if (!isAlive()) return;
            beats += 1 / Mth.lerp(alert() / 100f, SLOW, FAST);
            if (beat()) level().playLocalSound(getX(), getY(0.5), getZ(), Nesting.HEARTBEAT.get(), getSoundSource(), 1.5f, 0.9f + 0.3f * alert() / 100, false);
            look();
        } else if (tickCount % 20 == 1 && isAlive() && Nests.of(this).isEmpty()) {
            discard();
        }
    }

    /** Its eye follows whoever is nearest, and blinks now and then. */
    private void look() {
        Player near = level().getNearestPlayer(this, 24);
        float yaw = 0, pitch = 0;
        if (near != null) {
            Vec3 to = near.getEyePosition().subtract(getEyePosition());
            yaw = Mth.clamp(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - getYRot()), -50, 50);
            pitch = Mth.clamp((float) Math.toDegrees(Math.atan2(-to.y, to.horizontalDistance())), -35, 35);
        }
        eyeYaw = Mth.lerp(0.3f, eyeYaw, yaw);
        eyePitch = Mth.lerp(0.3f, eyePitch, pitch);
        if (blinked < BLINK) blinked++;
        if (--blinksIn > 0) return;
        blinksIn = 50 + random.nextInt(110);
        blinked = 0;
    }

    public float eyeYaw(float partialTick) {
        return Mth.lerp(partialTick, eyeYawBefore, eyeYaw);
    }

    public float eyePitch(float partialTick) {
        return Mth.lerp(partialTick, eyePitchBefore, eyePitch);
    }

    /** How far its eye is shut, 0–1. */
    public float blink(float partialTick) {
        return blinked >= BLINK ? 0 : Mth.sin(Math.min(1, (blinked + partialTick) / BLINK) * Mth.PI);
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    /** Its roots run out further than it is hit. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(size(), 0.5, size());
    }

    /** On the client: how far its heart has beaten, in beats; a beat begins at each whole one. */
    public float beats(float partialTick) {
        return Mth.lerp(partialTick, beatsBefore, beats);
    }

    /** On the client: whether a beat began this tick. */
    public boolean beat() {
        return Mth.floor(beats) != Mth.floor(beatsBefore);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float before = getHealth();
        if (!super.hurt(source, amount)) return false;
        if (level() instanceof ServerLevel level && isAlive()) Nests.hurt(level, this, before, source.getEntity() instanceof LivingEntity by ? by : null);
        return true;
    }

    /** It breathes nothing, falls nowhere, and is not crushed by what it is against. */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source) || !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.FALL));
    }

    @Override
    public void die(DamageSource source) {
        boolean was = dead;
        super.die(source);
        if (!was && dead && level() instanceof ServerLevel level) Nests.died(level, this);
    }

    @Override
    protected void tickDeath() {
        deathTime++;
        if (deathTime < BURST_TICKS || isRemoved()) return;
        if (level() instanceof ServerLevel level) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Nesting.VEINS.get().defaultBlockState()), getX(), getY(0.5), getZ(), 120, size() / 3, size() / 3,
                    size() / 3, 0.2);
            remove(RemovalReason.KILLED);
        }
    }

    // ---- What is in the needle.

    /** A sampling needle draws a living sample from it, once; and rouses it. */
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(MedicalLoot.SAMPLING_NEEDLE.get()) || !isAlive()) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel level && player instanceof ServerPlayer by) {
            Optional<Nest> nest = Nests.of(this);
            if (nest.isEmpty()) return InteractionResult.PASS;
            if (nest.get().sampled()) {
                by.displayClientMessage(Component.translatable("apoc_raid.nest.sampled"), true);
                return InteractionResult.CONSUME;
            }
            stack.consume(1, by);
            ItemStack sample = new ItemStack(MedicalLoot.LIVING_SAMPLE.get());
            if (!by.getInventory().add(sample)) by.drop(sample, false);
            Nests.sampled(level, this, nest.get(), by);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    // ---- It stays where it is.

    @Override
    public void travel(Vec3 input) {}

    @Override
    public void push(Entity entity) {}

    @Override
    public void push(double x, double y, double z) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {}

    @Override
    public boolean canBeCollidedWith() {
        return isAlive();
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    protected float getBlockSpeedFactor() {
        return 1;
    }

    // ---- What it sounds like.

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.HOSTILE;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return Nesting.HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Nesting.BURST.get();
    }

    @Override
    protected float getSoundVolume() {
        return 1.6f;
    }

    // ---- Kept.

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("size", size());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("size", Tag.TAG_ANY_NUMERIC)) entityData.set(SIZE, Mth.clamp(tag.getFloat("size"), 0.5f, 4));
        setNoGravity(true);
        refreshDimensions();
    }
}
