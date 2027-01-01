package dev.apoc.mobs.entity;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.BulwarkBlow;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.anatomy.Feedback;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.entity.BulwarkPart.Place;
import dev.apoc.mobs.npc.Smoke;
import dev.apoc.mobs.threat.FarEnd;
import dev.apoc.mobs.threat.Peril;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The first through a breach. It can lose both knees and still fight. */
public final class Bulwark extends Monster {
    public static final int DOWN = 100, FALL = 28, DYING = 60;
    /** About 1.6 blocks a second, as fast as the horde behind it; 1 on one good knee, a third of one on its arms. */
    private static final double WALK = 0.19, LIMP = 0.15, CRAWL = 0.09;
    private static final EntityDataAccessor<Integer> BROKEN = SynchedEntityData.defineId(Bulwark.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> FELL = SynchedEntityData.defineId(Bulwark.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> BLOW = SynchedEntityData.defineId(Bulwark.class, EntityDataSerializers.LONG);
    private final BulwarkPart[] parts = new BulwarkPart[Place.values().length];
    private final BulwarkBlow blow = new BulwarkBlow();
    private float left = 40, right = 40;
    private boolean roared, kneelingSize;
    private float striking;
    private @Nullable Vec3 road;
    private int roadUntil;
    private @Nullable Vec3 leaving;
    private int leavingUntil;
    private Vec3 was = Vec3.ZERO;
    private boolean stopped;
    /** Seconds it has not got on. */
    private int stoppedFor;
    private long nextBlow;
    private record Round(int id, long tick, @Nullable Place box, @Nullable Place place) {}
    private @Nullable Round lastRound;

    public Bulwark(EntityType<? extends Bulwark> type, Level level) {
        super(type, level);
        xpReward = 60;
        for (Place place : Place.values()) parts[place.ordinal()] = new BulwarkPart(this, place);
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 300)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.MOVEMENT_SPEED, WALK)
                // No more than a block: higher, and it walks up what is piled against a wall and stands on the wall.
                .add(Attributes.STEP_HEIGHT, 1)
                .add(Attributes.SAFE_FALL_DISTANCE, 6)
                .add(Attributes.ATTACK_DAMAGE, 14)
                .add(Attributes.FOLLOW_RANGE, 96);
    }

    /** The end of a wave and vanilla's random despawn must both leave it fighting. */
    @Override
    public boolean removeWhenFarAway(double distance) {
        return distance >= 128 * 128;
    }

    @Override
    public void checkDespawn() {
        super.checkDespawn();
        if (!isPersistenceRequired() && level().players().isEmpty()) discard();
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return other.getType().is(ApocTags.Entities.INFECTED) || super.isAlliedTo(other);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BROKEN, 0);
        builder.define(FELL, -1L);
        builder.define(BLOW, -1L);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("LeftKnee", left);
        tag.putFloat("RightKnee", right);
        tag.putLong("Fell", entityData.get(FELL));
        tag.putBoolean("Roared", roared);
        tag.putLong("NextBlow", nextBlow);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.contains("LeftKnee")) return;
        left = tag.getFloat("LeftKnee");
        right = tag.getFloat("RightKnee");
        entityData.set(FELL, tag.getLong("Fell"));
        roared = tag.getBoolean("Roared");
        nextBlow = tag.getLong("NextBlow");
        knees();
    }

    public boolean broken(boolean left) {
        return (entityData.get(BROKEN) & (left ? 1 : 2)) != 0;
    }

    public boolean crawling() {
        return entityData.get(BROKEN) == 3;
    }

    public float downAge(float partial) {
        long at = entityData.get(FELL);
        return at < 0 ? DOWN + 20 : level().getGameTime() - at + partial;
    }

    public boolean kneeling() {
        return !crawling() && downAge(0) < DOWN;
    }

    public float blowAge(float partial) {
        long at = entityData.get(BLOW);
        return at < 0 ? BulwarkBlow.INTERVAL : level().getGameTime() - at + partial;
    }

    public boolean guarding() {
        return isAggressive() && !crawling() && !kneeling() && blowAge(0) >= BulwarkBlow.WIND_UP + BulwarkBlow.RECOVER;
    }

    private void knees() {
        int mask = (left <= 0 ? 1 : 0) | (right <= 0 ? 2 : 0);
        entityData.set(BROKEN, mask);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(mask == 0 ? WALK : mask == 3 ? CRAWL : LIMP);
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (crawling()) return EntityDimensions.scalable(1.8F, 2).withEyeHeight(1.1F);
        if (kneeling()) return EntityDimensions.scalable(1.8F, 3.2F).withEyeHeight(2.05F);
        return super.getDefaultDimensions(pose);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BROKEN.equals(key) || FELL.equals(key) && level().isClientSide()) {
            kneelingSize = kneeling();
            refreshDimensions();
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(2);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public BulwarkPart[] getParts() {
        return parts;
    }

    /** Far out it is stronger, as the rest of them are ({@link FarEnd}). */
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor world, DifficultyInstance difficulty, MobSpawnType reason, @Nullable SpawnGroupData group) {
        if (world instanceof ServerLevel level) {
            FarEnd.strengthen(this, Peril.at(level, blockPosition()));
            setHealth(getMaxHealth());
        }
        return super.finalizeSpawn(world, difficulty, reason, group);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        for (BulwarkPart part : parts) part.follow();
    }

    @Override
    public void tick() {
        // World time can pass while this chunk isn't ticking entities.
        if (kneelingSize && !kneeling()) {
            kneelingSize = false;
            refreshDimensions();
        }
        super.tick();
        if (!isAlive()) return;
        for (BulwarkPart part : parts) part.follow();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return strike(null, source, amount);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return !effect.is(MobEffects.MOVEMENT_SLOWDOWN) && super.canBeAffected(effect);
    }

    /** Wire and webs tear at it, and do not hold it. */
    @Override
    public void makeStuckInBlock(BlockState state, Vec3 slowed) {}

    /** A shot from the side can enter the body's box before it reaches the knee inside. */
    private @Nullable Place locate(DamageSource source) {
        Entity round = source.getDirectEntity();
        if (round != null && !source.is(DamageTypeTags.IS_EXPLOSION) && (source.is(HitLocator.STRUCK) || source.is(HitLocator.MELEE))) {
            Vec3 step = round.getDeltaMovement();
            Vec3 from = round.position().subtract(step), to = round.position().add(step).add(step.normalize().scale(3));
            if (round instanceof LivingEntity attacker) {
                from = attacker.getEyePosition();
                to = from.add(attacker.getViewVector(1).scale(distanceTo(attacker) + 3));
            }
            BulwarkPart first = null;
            double nearest = Double.MAX_VALUE;
            for (BulwarkPart part : parts) {
                if (!part.isPickable()) continue;
                Vec3 hit = part.getBoundingBox().clip(from, to).orElse(null);
                if (hit != null && hit.distanceToSqr(from) < nearest) {
                    first = part;
                    nearest = hit.distanceToSqr(from);
                }
            }
            if (first != null) return first.place;
        }
        return null;
    }

    boolean strike(@Nullable Place box, DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel level)) return false;
        Entity direct = source.getDirectEntity();
        Vec3 from = source.getSourcePosition();
        Vec3 to = from == null ? Vec3.ZERO : from.subtract(position());
        boolean shot = direct != null && source.is(HitLocator.STRUCK);
        Place place;
        if (shot && lastRound != null && lastRound.tick == level.getGameTime() && lastRound.id == direct.getId()) {
            // Both portions of a TaCZ round land together, even if the first broke the knee.
            if (box != lastRound.box) return false;
            place = lastRound.place;
        } else {
            if (box != null && !parts[box.ordinal()].isPickable()) return false;
            place = box == null ? locate(source) : box;
            if (shot) lastRound = new Round(direct.getId(), level.getGameTime(), box, place);
        }
        if (shot && direct.getDeltaMovement().horizontalDistanceSqr() > 1.0e-6) to = direct.getDeltaMovement().reverse();
        boolean blocked = guarding() && to.horizontalDistanceSqr() > 0 && BulwarkBlow.inFront(getYRot(), to.x, to.z);
        float before = getHealth();
        if (!super.hurt(source, amount * (blocked ? 0.25F : place == Place.HEAD && !guarding() ? 2 : 1))) return false;
        if (blocked) {
            Feedback.plate(level, parts[Place.WALL.ordinal()].position());
        } else if (place == Place.LEFT && !broken(true) || place == Place.RIGHT && !broken(false)) {
            float damage = before - getHealth();
            if (place == Place.LEFT) left -= damage;
            else right -= damage;
            boolean broke = (place == Place.LEFT ? left : right) <= 0;
            Feedback.knee(level, parts[place.ordinal()].position(), broke);
            if (broke) {
                entityData.set(FELL, level.getGameTime());
                entityData.set(BLOW, -1L);
                getNavigation().stop();
                knees();
            }
        }
        return true;
    }

    /** It has done, and goes off to {@code away}: good for a second. It strikes nobody on its way. */
    public void leave(Vec3 away) {
        leaving = away;
        leavingUntil = tickCount + 20;
        super.setTarget(null);
        setAggressive(false);
    }

    /** It does not go after all. */
    public void stay() {
        leaving = null;
    }

    /** The horde knows where to go even while there is a wall between them; {@code road} is the next stretch of the way it found, or null, and good for a second. */
    public void follow(LivingEntity prey, @Nullable Vec3 road) {
        this.road = road;
        roadUntil = tickCount + 20;
        if (getTarget() == null && Targets.fair(this, prey)) setTarget(prey);
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        super.setTarget(target);
        setAggressive(getTarget() != null);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (leaving != null && tickCount <= leavingUntil && !kneeling()) {
            super.setTarget(null);
            if (tickCount % 10 == 0 || getNavigation().isDone()) getNavigation().moveTo(leaving.x, leaving.y, leaving.z, 1);
            setYRot(Mth.approachDegrees(getYRot(), (float) (Mth.atan2(leaving.z - getZ(), leaving.x - getX()) * Mth.RAD_TO_DEG) - 90, 15));
            setYHeadRot(getYRot());
            return;
        }
        LivingEntity target = getTarget();
        if (target != null && (target.level() != level() || !Targets.fair(this, target) || distanceToSqr(target) > 128 * 128)) {
            setTarget(null);
            getNavigation().stop();
        }
        float age = blowAge(0);
        if (kneeling() || age < BulwarkBlow.WIND_UP + BulwarkBlow.RECOVER) {
            getNavigation().stop();
            if (!kneeling()) {
                setYRot(striking);
                if (age == BulwarkBlow.WIND_UP) blow.sweep(this, (ServerLevel) level());
            }
            setYHeadRot(getYRot());
            return;
        }
        if (tickCount % 5 == 0 && (getTarget() == null || distanceToSqr(getTarget()) > BulwarkBlow.REACH * BulwarkBlow.REACH)) {
            LivingEntity near = Targets.touched(this, BulwarkBlow.REACH, e -> Targets.fair(this, e)
                    && distanceToSqr(e) <= BulwarkBlow.REACH * BulwarkBlow.REACH
                    && BulwarkBlow.inFront(getYRot(), e.getX() - getX(), e.getZ() - getZ()) && Smoke.sees(this, e));
            if (near != null) setTarget(near);
        }
        if (getTarget() == null && tickCount % 10 == 0) {
            setTarget(Targets.best(this, 8, e -> Targets.fair(this, e) && Smoke.sees(this, e)));
        }
        target = getTarget();
        if (target == null) return;
        if (!roared && Smoke.sees(this, target)) {
            playSound(MobsSounds.BULWARK_ROAR.get(), 3, 1);
            roared = true;
        }
        Vec3 to = target.position().subtract(position());
        if (tickCount > roadUntil) road = null;
        Vec3 next = road != null && to.lengthSqr() > 16 * 16 ? road : target.position();
        // On the way it looks where it goes: what stands there is what it has to strike.
        Vec3 way = next.subtract(position());
        float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
        setYRot(Mth.approachDegrees(getYRot(), yaw, 15));
        setYHeadRot(getYRot());
        boolean close = to.lengthSqr() <= BulwarkBlow.REACH * BulwarkBlow.REACH;
        if (!close) {
            // A town is full of things to strike. It walks over and round them, and strikes only what has brought it to a stand.
            if (tickCount % 20 == 0) {
                // A third of what it walks in a second, whatever its knees leave it.
                double pace = 13 * getAttributeValue(Attributes.MOVEMENT_SPEED) * getAttributeValue(Attributes.MOVEMENT_SPEED);
                stopped = position().distanceToSqr(was) < pace * pace;
                stoppedFor = stopped ? stoppedFor + 1 : 0;
                was = position();
            }
            if (!stopped || tickCount % 5 != 0 || !blow.blocked(this)) {
                // Where it finds no way and nothing to strike it shoves straight on.
                if (stoppedFor > 5) getMoveControl().setWantedPosition(next.x, next.y, next.z, 1);
                else if (tickCount % 10 == 0) {
                    if (next == road) getNavigation().moveTo(road.x, road.y, road.z, 1);
                    else getNavigation().moveTo(target, 1);
                }
                return;
            }
        }
        getNavigation().stop();
        if (level().getGameTime() >= nextBlow && BulwarkBlow.inFront(getYRot(), way.x, way.z)) {
            striking = getYRot();
            entityData.set(BLOW, level().getGameTime());
            nextBlow = level().getGameTime() + BulwarkBlow.INTERVAL;
        }
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(MobsSounds.BULWARK_STEP.get(), 1.4F, 1);
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.INFECTED_DEATH.get();
    }

    @Override
    protected void tickDeath() {
        if (++deathTime >= DYING && !level().isClientSide()) remove(RemovalReason.KILLED);
    }
}
