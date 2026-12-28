package dev.apoc.mobs.entity;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.KeepAwayGoal;
import dev.apoc.mobs.ai.ScreamGoal;
import dev.apoc.mobs.ai.water.GripGoal;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.kind.Scream;
import java.util.Objects;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * The lurer (design doc, mobs: those of the water). It hangs upright under the top, and out of the water there is only the lamp
 * that grew out of its back, lit as a buoy's: but it drifts. When it hears somebody close by the lamp goes out, and it calls
 * all those of the water about to that place ({@link Scream}, which says from how near, how far and how often). Then it is
 * gone, and shines somewhere near once all has been quiet. The lamp breaks with one shot, from however far: then it cannot
 * call, and comes for whoever it hears with its claws, as the sunken do, but for their grip.
 */
public class Lurer extends WaterLurker {
    /** Its lamp: lit, out, or broken. */
    public static final byte LIT = 0, OUT = 1, BROKEN = 2;
    /** How far under the top its feet are: its head is just in the water. In blocks. */
    public static final double HANGS = 2.0;
    /** How fast it drifts, and how fast it goes under water, in blocks a tick. */
    private static final double DRIFTS = 0.15 / 20, PACE = 0.15;
    /** How far under the top it hides, and how far off it comes up again, in blocks. */
    private static final double HIDES = 8, NEAREST = 8, FURTHEST = 16;
    /** How long it calls for all to see, in ticks. */
    private static final int CALLING = 20;
    /** Where the lamp is, from its feet, along its body, in blocks; and as it lies on land. */
    private static final Vec3 LAMP = new Vec3(0, 2.31, 0.4), LAMP_LYING = new Vec3(0, 0.3, 0.8);
    private static final int LIGHT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final EntityDataAccessor<Byte> DATA_LAMP = SynchedEntityData.defineId(Lurer.class, EntityDataSerializers.BYTE);

    private enum Does { HANGS, CALLS, HIDES }

    private final LampPart lamp;
    private Does does = Does.HANGS;
    /** Until it calls, in ticks; then below zero, for how long it has. */
    private int ticks;
    /** Where it heard them, and where it comes up next. */
    private Vec3 there = Vec3.ZERO, next = Vec3.ZERO;
    /** Clients: where its light is in the level. */
    private @Nullable BlockPos shines;

    public Lurer(EntityType<? extends Infected> type, Level level) {
        super(type, level);
        lamp = new LampPart(this);
        // One id more than the others take, for the lamp.
        setId(ENTITY_COUNTER.getAndAdd(LyingPart.pieces() + 2) + 1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LAMP, LIT);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.removeAllGoals(g -> g instanceof GripGoal || g instanceof ScreamGoal || g instanceof KeepAwayGoal);
    }

    /** {@link #LIT}, {@link #OUT} or {@link #BROKEN}, as clients and the server both see it. */
    public byte lamp() {
        return entityData.get(DATA_LAMP);
    }

    private void setLamp(byte lamp) {
        entityData.set(DATA_LAMP, lamp);
    }

    /** Whether it lures: it does as long as its lamp is whole, and hunts nobody. */
    private boolean lures() {
        return lamp() != BROKEN;
    }

    /** Where the lamp is. */
    public Vec3 lampAt() {
        return position().add(HitLocator.alongBody(yBodyRot, isLying() ? LAMP_LYING : LAMP));
    }

    // --- luring

    @Override
    public void heard(Vec3 where) {
        if (!lures()) {
            super.heard(where);
            return;
        }
        stir();
        Scream scream = Scream.ALL.of(getType());
        if (scream != null && where.distanceTo(position()) <= scream.range()) douse(where);
    }

    @Override
    public void follow(Vec3 where, long until) {
        if (!lures()) super.follow(where, until);
    }

    @Override
    public @Nullable LivingEntity prey() {
        return lures() ? null : super.prey();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        Scream scream = Scream.ALL.of(getType());
        if (!lures() || !isInWater() || scream == null) return;
        boolean listens = (tickCount + getId()) % 5 == 0;
        switch (does) {
            case HANGS -> {
                if (!listens) return;
                if (lamp() == OUT && Math.abs(upTo(HANGS)) < 0.05) setLamp(LIT);
                LivingEntity near = nearest(scream.range());
                if (near != null) douse(near.position());
            }
            case CALLS -> {
                if (--ticks == 0) call(scream);
                else if (ticks <= -CALLING) hide();
            }
            case HIDES -> {
                if (listens && nearest(scream.range()) != null) stir();
                if (silence() >= scream.cooldown()) does = Does.HANGS;
            }
        }
    }

    /** Its lamp goes out: in a moment it calls to {@code where}. */
    private void douse(Vec3 where) {
        Scream scream = Scream.ALL.of(getType());
        if (does != Does.HANGS || lamp() != LIT || scream == null || !isInWater()) return;
        there = where;
        does = Does.CALLS;
        ticks = scream.windUp();
        setLamp(OUT);
        setAct(ticks);
        stir();
        playSound(MobsSounds.LAMP_OUT.get(), 1.5F, 1);
    }

    /** All of the water within its reach wake and know the place. */
    private void call(Scream scream) {
        setAct(-CALLING);
        playSound(MobsSounds.WATER_CALL.get(), 4, 1);
        double r = scream.radius();
        for (WaterInfected other : level().getEntitiesOfClass(WaterInfected.class, getBoundingBox().inflate(r), o -> o != this && o.isAlive() && o.distanceToSqr(this) <= r * r)) {
            other.heard(there);
        }
    }

    /** Down, and off to where it will come up. */
    private void hide() {
        does = Does.HIDES;
        setAct(0);
        next = position();
        double top = surface();
        for (int i = 0; i < 32; i++) {
            double way = random.nextDouble() * Mth.TWO_PI, off = Mth.lerp(random.nextDouble(), NEAREST, FURTHEST);
            BlockPos at = BlockPos.containing(getX() + Math.cos(way) * off, top - 0.2, getZ() + Math.sin(way) * off);
            if (!level().getFluidState(at).is(FluidTags.WATER) || !level().getBlockState(at.above()).isAir() || !level().getFluidState(at.below(2)).is(FluidTags.WATER)) continue;
            Vec3 to = Vec3.atBottomCenterOf(at);
            if (level().clip(new ClipContext(getEyePosition(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            next = to;
            return;
        }
    }

    @Override
    public void travel(Vec3 input) {
        if (isEffectiveAi() && isAlive() && lures() && isInWater()) swim(way());
        super.travel(input);
    }

    private Vec3 way() {
        if (does != Does.HIDES) return (does == Does.HANGS ? adrift(DRIFTS, 2) : Vec3.ZERO).add(0, upTo(HANGS), 0);
        if (horizontalCollision) next = position();
        Vec3 across = next.subtract(position()).multiply(1, 0, 1);
        return (across.length() > PACE ? across.normalize().scale(PACE) : across).add(0, upTo(HIDES), 0);
    }

    /** Luring it hangs at the top from the first, awake; else it sleeps on the bed as the others do. */
    @Override
    public void fallDormant(BlockGetter blocks) {
        if (lures()) surface(blocks, HANGS);
        else super.fallDormant(blocks);
    }

    // --- struck

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (level().isClientSide() || !hurt || !lures()) return hurt;
        if (source.is(DamageTypeTags.IS_EXPLOSION) || throughTheLamp(source)) breakLamp(source);
        else if (isAlive()) douse(source.getSourcePosition() != null ? source.getSourcePosition() : position());
        return hurt;
    }

    /** Whether what strikes its body has the lamp in its way: the game takes an arrow for a hit a little beside a box. */
    private boolean throughTheLamp(DamageSource source) {
        Entity round = source.getDirectEntity();
        if (round == null || !source.is(HitLocator.STRUCK)) return false;
        Vec3 step = round.getDeltaMovement();
        return lamp.getBoundingBox().clip(round.position().subtract(step), round.position().add(step)).isPresent();
    }

    /** The lamp itself is struck: whatever it was, it breaks. */
    boolean struckInTheLamp(DamageSource source, float amount) {
        if (level().isClientSide() || !(amount > 0) || !lures() || !isAlive()) return false;
        breakLamp(source);
        return true;
    }

    private void breakLamp(DamageSource source) {
        setLamp(BROKEN);
        setAct(0);
        Vec3 at = lampAt();
        level().playSound(null, at.x, at.y, at.z, MobsSounds.GLASS_BREAK.get(), getSoundSource(), 2, 1.1F);
        if (level() instanceof ServerLevel server) {
            server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), at.x, at.y, at.z, 24, 0.15, 0.15, 0.15, 0.1);
        }
        if (source.getEntity() instanceof LivingEntity by && !isAlliedTo(by)) heard(by.position());
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && lamp() == LIT) setLamp(OUT);
    }

    // --- the lamp among the level's entities

    @Override
    public void setId(int id) {
        super.setId(id);
        if (lamp != null) lamp.setId(id + LyingPart.pieces() + 1);
    }

    /** Broken it is not there to strike any more, on either side. */
    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_LAMP.equals(key) && lamp() == BROKEN && lamp != null) InfectedPiece.find(level(), new PartEntity<?>[] {lamp}, false);
    }

    @Override
    public boolean isMultipartEntity() {
        return lures() || super.isMultipartEntity();
    }

    @Override
    public PartEntity<?>[] getParts() {
        PartEntity<?>[] lying = super.isMultipartEntity() ? super.getParts() : null;
        return Stream.concat(Stream.of(lamp), lying == null ? Stream.empty() : Stream.of(lying)).toArray(PartEntity<?>[]::new);
    }

    @Override
    public void tick() {
        super.tick();
        lamp.follow();
        if (!level().isClientSide()) return;
        shine(lamp() == LIT && isAlive() ? BlockPos.containing(lampAt()) : null);
        if (act() < 0 && tickCount % 4 == 0) showCall();
    }

    // --- what is seen of it

    /**
     * Clients: a light in the level where its lamp is, as a buoy's is a block that shines. The server's level has none of it, so
     * that none is ever left behind.
     */
    private void shine(@Nullable BlockPos at) {
        if (at != null && !level().getBlockState(at).isAir() && !level().getBlockState(at).is(LureLight.BLOCK)) at = null;
        if (Objects.equals(at, shines) && (at == null || level().getBlockState(at).is(LureLight.BLOCK))) return;
        if (shines != null && level().getBlockState(shines).is(LureLight.BLOCK)) level().setBlock(shines, Blocks.AIR.defaultBlockState(), LIGHT_FLAGS);
        shines = at;
        if (at != null) level().setBlock(at, LureLight.BLOCK.get().defaultBlockState(), LIGHT_FLAGS);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level().isClientSide()) shine(null);
    }

    /** Clients: rings of bubbles, going out from its mouth. */
    private void showCall() {
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10;
            level().addParticle(ParticleTypes.BUBBLE, getX() + Math.cos(a) * 0.4, getEyeY(), getZ() + Math.sin(a) * 0.4, Math.cos(a) * 0.9, 0, Math.sin(a) * 0.9);
        }
    }

    /** As far as the server tells of it: a buoy is a block, and seen from as far as there are any. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(0.5, 0, 0.5).expandTowards(0, 1, 0);
    }

    // --- saving, sounds

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Lamp", lamp());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setLamp((byte) Mth.clamp(tag.getByte("Lamp"), LIT, BROKEN));
    }

    /** A buoy makes no sound. */
    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return lures() ? null : super.getAmbientSound();
    }
}
