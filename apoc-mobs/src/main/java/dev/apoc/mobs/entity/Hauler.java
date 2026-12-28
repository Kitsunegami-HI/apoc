package dev.apoc.mobs.entity;

import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.ai.water.GripGoal;
import dev.apoc.mobs.ai.water.HaulGoal;
import dev.apoc.mobs.ai.water.RiseGoal;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Hit;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import java.util.Comparator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The hauler (design doc, mobs: those of the water): a diver in lead and copper, who walks on the bed, slowly, an anchor
 * dragging behind. He hears a boat under way, or somebody who swims, from close by, and throws the anchor at them
 * ({@link HaulGoal}, {@link Anchor}). His core is behind the window of his helmet, which has to go first.
 */
public class Hauler extends WaterLurker {
    /** His anchor: in his hand, on its chain, or gone for good. */
    public static final byte IN_HAND = 0, OUT = 1, GONE = 2;
    /** Where the chain leaves his hand, from his feet, along his body, his arm held out. */
    private static final Vec3 HAND = new Vec3(0.4, 1.55, 0.55);
    /** Where the anchor drags. */
    private static final Vec3 DRAGS = new Vec3(0.6, 0, -1.2);
    /** Whoever is so near to where a noise came from made it, for so long after it: in blocks, and in ticks. */
    private static final double MADE_IT = 4;
    private static final int RINGS = 40;
    /** How often he listens, in ticks. */
    private static final int LISTENS = 5;

    private static final EntityDataAccessor<Byte> DATA_ANCHOR = SynchedEntityData.defineId(Hauler.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_GLASS = SynchedEntityData.defineId(Hauler.class, EntityDataSerializers.BOOLEAN);

    /** Clients: since he threw it. */
    public final AnimationState throwAnimation = new AnimationState();

    private @Nullable Anchor anchor;
    private @Nullable Vec3 noise;
    private long noiseAt;
    private @Nullable LivingEntity quarry;

    public Hauler(EntityType<? extends Infected> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ANCHOR, IN_HAND);
        builder.define(DATA_GLASS, true);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.removeAllGoals(g -> g instanceof GripGoal || g instanceof RiseGoal);
        goalSelector.addGoal(1, new HaulGoal(this));
    }

    // --- whom he hears

    @Override
    public void heard(Vec3 where) {
        super.heard(where);
        if (where.distanceTo(position()) > MobsConfig.haulerHears()) return;
        noise = where;
        noiseAt = level().getGameTime();
    }

    /** Whom he would throw it at: the nearest in the water or in a boat whom he hears; null for nobody. */
    public @Nullable LivingEntity quarry() {
        if (quarry != null && (!hears(quarry) || !quarry.isAlive() || quarry.isRemoved())) quarry = null;
        if (quarry == null && (tickCount + getId()) % LISTENS == 0) {
            quarry = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(MobsConfig.haulerHears()), e -> e != this && hears(e))
                    .stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        }
        if (quarry != null) stir();
        return quarry;
    }

    /** Whether he hears {@code e}, who is in the water or on it: going about, or by the noise they just made. */
    public boolean hears(LivingEntity e) {
        double within = MobsConfig.haulerHears();
        if (e.distanceToSqr(this) > within * within || !e.isInWater() && Boats.under(e) == null) return false;
        return hearsAbout(e, within) || noise != null && level().getGameTime() - noiseAt < RINGS && noise.distanceTo(e.position()) < MADE_IT && Targets.fair(this, e);
    }

    @Override
    protected boolean wakerNear() {
        return quarry() != null || super.wakerNear();
    }

    // --- his anchor

    /** {@link #IN_HAND}, {@link #OUT} or {@link #GONE}, as clients and the server both see it. */
    public byte anchor() {
        return entityData.get(DATA_ANCHOR);
    }

    /** The anchor while it is out; null else. Server side. */
    public @Nullable Anchor out() {
        return anchor;
    }

    public boolean mayThrow() {
        return anchor() == IN_HAND && !limb(Limb.RIGHT_ARM).gone();
    }

    /** Turns to {@code at}. */
    public void face(Vec3 at) {
        float yaw = (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90;
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    /** Where the chain leaves his hand. */
    public Vec3 hand() {
        return position().add(HitLocator.alongBody(yBodyRot, HAND));
    }

    /** What a boat, or somebody, on the chain is held by: it does not go about with his hand as he turns. */
    public Vec3 chest() {
        return position().add(0, HAND.y, 0);
    }

    public void throwAt(Vec3 at) {
        if (!(level() instanceof ServerLevel server) || !mayThrow()) return;
        entityData.set(DATA_ANCHOR, OUT);
        anchor = Anchor.thrown(server, this, at);
    }

    /** Its chain is broken: he has none any more. */
    void loseAnchor() {
        anchor = null;
        entityData.set(DATA_ANCHOR, GONE);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (anchor != null && anchor.isRemoved()) {
            anchor = null;
            entityData.set(DATA_ANCHOR, IN_HAND);
        }
    }

    // --- the window of his helmet

    /** Whether it is whole, as clients and the server both see it. */
    public boolean hasGlass() {
        return entityData.get(DATA_GLASS);
    }

    @Override
    public void anatomyChanged(Anatomy anatomy, AnatomyState state, @Nullable Hit hit) {
        super.anatomyChanged(anatomy, state, hit);
        entityData.set(DATA_GLASS, state.cover(anatomy) > 0);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        Anatomy anatomy = Anatomies.of(getType());
        if (!level().isClientSide() && anatomy != null) entityData.set(DATA_GLASS, Anatomies.state(this).cover(anatomy) > 0);
    }

    // --- what is seen of him

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_ANCHOR.equals(key) && level().isClientSide()) throwAnimation.animateWhen(anchor() == OUT, tickCount);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() && anchor() == IN_HAND && !isDormant() && isAlive() && isInWater() && !limb(Limb.RIGHT_ARM).gone()
                && Mth.square(getX() - xo) + Mth.square(getZ() - zo) > 4e-4) showMarks();
    }

    /** Clients: the anchor ploughs up the bed behind him. */
    private void showMarks() {
        Vec3 at = position().add(HitLocator.alongBody(yBodyRot, DRAGS));
        BlockState bed = level().getBlockState(BlockPos.containing(at.x, at.y - 0.3, at.z));
        if (bed.isAir() || !bed.getFluidState().isEmpty()) return;
        for (int i = 0; i < 2; i++) level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, bed), at.x + random.triangle(0, 0.25), at.y + 0.1, at.z + random.triangle(0, 0.25), 0, 0.05, 0);
        if (tickCount % 3 == 0) level().addParticle(new BlockParticleOption(ParticleTypes.DUST_PILLAR, bed), at.x, at.y + 0.05, at.z, 0, 0.04, 0);
        if (tickCount % 4 == 0) level().addParticle(ParticleTypes.BUBBLE, at.x, at.y + 0.2, at.z, 0, 0.1, 0);
    }

    // --- saving

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (anchor() == GONE) tag.putBoolean("NoAnchor", true);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_ANCHOR, tag.getBoolean("NoAnchor") ? GONE : IN_HAND);
    }
}
