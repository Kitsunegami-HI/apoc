package dev.apoc.mobs.entity;

import dev.apoc.lib.body.Severing;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.DamageCategory;
import dev.apoc.mobs.anatomy.Feedback;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.npc.Smoke;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A parked shell. The tendrils are a single animal underneath it, not passengers or separate mobs. */
public final class WreckMimic extends Monster {
    private static final TagKey<Block> ROADS = TagKey.create(Registries.BLOCK, ApocMobs.id("mimic_roads"));
    private static final EntityDataAccessor<Long> OPENED = SynchedEntityData.defineId(WreckMimic.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> LASH = SynchedEntityData.defineId(WreckMimic.class, EntityDataSerializers.LONG);
    public static final int RISE = 12, WIND_UP = 8, RECOVER = 8;
    private static final int COOLDOWN = 30;
    private static final double WAKE = 5, REACH = 3.2;
    private int unseen;

    // Low fourteen bits are missing arms; the next fourteen distinguish shattered ones.
    private static final EntityDataAccessor<Integer> LOST = SynchedEntityData.defineId(WreckMimic.class, EntityDataSerializers.INT);
    private static final float HEALTH = 8;
    private static final float SHELL_SHARE = 0.25F;
    private final float[] health = new float[TendrilPose.COUNT];
    private final float[] weight = new float[TendrilPose.COUNT];
    private @Nullable TendrilPart[] parts;
    private @Nullable TendrilPart struck, previous;
    private @Nullable DamageSource hitting;
    private int lastDirect, shooter;
    private long lastTick = -1, fired = -1;

    public WreckMimic(EntityType<? extends WreckMimic> type, Level level) {
        super(type, level);
        xpReward = 10;
        Arrays.fill(health, HEALTH);
        // Reserve client/server ids just as for the lying infected. Parked cars have no parts in the level.
        setId(ENTITY_COUNTER.getAndAdd(TendrilPart.TOTAL + 1) + 1);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 56)
                .add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.7)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    // The director asks the placement type even when it skips vanilla light checks. Never take a real wreck's place.
    public static final SpawnPlacementType ROAD = (level, pos, type) ->
            level.getBlockState(pos.below()).is(ROADS) && SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, pos, type)
                    && parkingAxis(level, pos) != null;

    private static @Nullable Direction.Axis parkingAxis(LevelReader level, BlockPos at) {
        for (Direction d : new Direction[] {Direction.SOUTH, Direction.EAST}) {
            BlockPos a = at.relative(d, 2), b = at.relative(d, -2);
            if (!level.hasChunkAt(a) || !level.hasChunkAt(b)) continue;
            if (!level.getBlockState(a.below()).is(ROADS) || !level.getBlockState(b.below()).is(ROADS)) continue;
            if (level.noCollision(parkedBox(Vec3.atBottomCenterOf(at), d.getAxis()))) return d.getAxis();
        }
        return null;
    }

    private static AABB parkedBox(Vec3 feet, Direction.Axis axis) {
        return AABB.ofSize(feet.add(0, 0.85, 0), axis == Direction.Axis.X ? 3.5 : 1.6, 1.7, axis == Direction.Axis.Z ? 3.5 : 1.6);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData group) {
        group = super.finalizeSpawn(level, difficulty, reason, group);
        Direction.Axis axis = reason == MobSpawnType.NATURAL || reason == MobSpawnType.REINFORCEMENT
                ? parkingAxis(level, blockPosition()) : null;
        float yaw = axis == null ? getDirection().toYRot() : (axis == Direction.Axis.X ? 90 : 0) + (random.nextBoolean() ? 180 : 0);
        setYRot(yaw);
        setYHeadRot(yaw);
        yBodyRot = yaw;
        reapplyPosition();
        return group;
    }

    @Override
    protected AABB makeBoundingBox() {
        return parked() ? parkedBox(position(), getDirection().getAxis()) : super.makeBoundingBox();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(3);
    }

    @Override
    public boolean isPushable() {
        return !parked() && super.isPushable();
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return !parked() && super.canBeSeenAsEnemy();
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        // A reinforcement order alone must not give away a parked car to the target's squad.
        if (target == null || !parked()) super.setTarget(target);
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return other.getType().is(ApocTags.Entities.INFECTED) || super.isAlliedTo(other);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OPENED, -1L);
        builder.define(LASH, -1L);
        builder.define(LOST, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (OPENED.equals(key)) reapplyPosition();
        if (LOST.equals(key)) {
            if (parts != null) {
                for (TendrilPart part : parts) {
                    if (gone(part.index())) part.setBoundingBox(new AABB(part.position(), part.position()));
                }
            }
            if (!level().isClientSide()) applyLosses();
        }
    }

    public boolean parked() {
        return entityData.get(OPENED) < 0;
    }

    public float opening(float partial) {
        return parked() ? 0 : Mth.clamp((level().getGameTime() - entityData.get(OPENED) + partial) / RISE, 0, 1);
    }

    public float lashAge(float partial) {
        long start = entityData.get(LASH);
        return start < 0 ? COOLDOWN : level().getGameTime() - start + partial;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!parked()) {
            tag.putLong("Opened", entityData.get(OPENED));
            tag.putInt("LostTendrils", entityData.get(LOST));
            ListTag limbs = new ListTag();
            for (float left : health) limbs.add(FloatTag.valueOf(left));
            tag.put("TendrilHealth", limbs);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OPENED, tag.contains("Opened") ? tag.getLong("Opened") : -1L);
        entityData.set(LASH, -1L);
        entityData.set(LOST, tag.getInt("LostTendrils"));
        ListTag limbs = tag.getList("TendrilHealth", Tag.TAG_FLOAT);
        Arrays.fill(health, HEALTH);
        for (int i = 0; i < Math.min(health.length, limbs.size()); i++) {
            health[i] = Mth.clamp(limbs.getFloat(i), 0, HEALTH);
        }
        if (!level().isClientSide()) applyLosses();
        reapplyPosition();
    }

    public int lost() {
        return entityData.get(LOST) & TendrilPose.ALL;
    }

    public boolean gone(int index) {
        return (lost() & (1 << index)) != 0;
    }

    public boolean shattered(int index) {
        return (entityData.get(LOST) & (1 << (index + TendrilPose.COUNT))) != 0;
    }

    public Vec3 tendrilCentre(int index) {
        return parts == null ? getBoundingBox().getCenter() : parts[index * TendrilPart.SEGMENTS + 2].position();
    }

    public int supports() {
        return TendrilPose.SUPPORTS - Integer.bitCount(lost() & TendrilPose.FEET);
    }

    public int lashes() {
        return TendrilPose.LASHES - Integer.bitCount(lost() & ~TendrilPose.FEET);
    }

    private void applyLosses() {
        fraction(getAttribute(Attributes.MOVEMENT_SPEED), supports(), TendrilPose.SUPPORTS);
        fraction(getAttribute(Attributes.ATTACK_DAMAGE), lashes(), TendrilPose.LASHES);
        if (supports() == 0) {
            getNavigation().stop();
            setSpeed(0);
        }
        if (lashes() == 0) entityData.set(LASH, -1L);
    }

    private static void fraction(AttributeInstance attribute, int left, int total) {
        var id = ApocMobs.id("lost_tendrils");
        attribute.removeModifier(id);
        if (left < total) attribute.addTransientModifier(new AttributeModifier(id, (double) left / total - 1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return parts != null;
    }

    @Override
    public @Nullable TendrilPart[] getParts() {
        return parts;
    }

    @Override
    public void tick() {
        super.tick();
        if (parked() || !isAlive() || lost() == TendrilPose.ALL) {
            if (parts != null) {
                InfectedPiece.find(level(), parts, false);
                parts = null;
            }
            return;
        }
        if (opening(0) <= 0) return;
        if (parts == null) {
            parts = new TendrilPart[TendrilPart.TOTAL];
            for (int i = 0; i < parts.length; i++) parts[i] = new TendrilPart(this, i / TendrilPart.SEGMENTS);
            setId(getId());
            if (isAddedToLevel()) InfectedPiece.find(level(), parts, true);
        }
        TendrilPart.follow(this, parts);
    }

    boolean strike(TendrilPart part, DamageSource source, float amount) {
        if (level().isClientSide() || source.getDirectEntity() == null || source.is(DamageTypeTags.IS_EXPLOSION)
                || !part.isPickable() && !sameShot(source)) return false;
        struck = part;
        hitting = source;
        try {
            return hurt(source, amount);
        } finally {
            struck = null;
            hitting = null;
        }
    }

    private boolean sameShot(DamageSource source) {
        Entity round = source.getDirectEntity();
        return round != null && source.is(HitLocator.STRUCK) && fired == level().getGameTime() - round.tickCount
                && shooter == (source.getEntity() == null ? round : source.getEntity()).getId();
    }

    /** At the same post-armour stage as a humanoid limb. Only a quarter of a limb hit reaches the shell. */
    public float bookTendril(DamageSource source, float damage) {
        if (hitting != source || struck == null || damage <= 0) return damage;
        int i = struck.index();
        if (!sameShot(source)) {
            Arrays.fill(weight, 0);
            Entity round = source.getDirectEntity();
            shooter = (source.getEntity() == null ? round : source.getEntity()).getId();
            fired = source.is(HitLocator.STRUCK) ? level().getGameTime() - round.tickCount : -1;
        }
        weight[i] += damage * Severing.of(source);
        health[i] = Math.max(0, health[i] - damage * Anatomy.DEFAULT_LIMB_FACTORS.of(DamageCategory.of(source)));
        boolean burst = weight[i] >= HEALTH * Anatomy.Part.BURST;
        if (burst || health[i] <= 0 && weight[i] >= HEALTH * Anatomy.Part.SEVER) {
            Feedback.lost(this, lost());
            int bits = entityData.get(LOST) | (1 << i);
            if (burst) bits |= 1 << (i + TendrilPose.COUNT);
            entityData.set(LOST, bits);
        }
        return damage * SHELL_SHARE;
    }

    private void open(@Nullable LivingEntity prey) {
        if (!parked()) return;
        entityData.set(OPENED, level().getGameTime());
        setTarget(prey);
        playSound(SoundEvents.IRON_GOLEM_DAMAGE, 1.5F, 0.65F);
        playSound(SoundEvents.SLIME_BLOCK_BREAK, 2, 0.7F);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // The same piercing round may meet several sections of a limb and then the shell.
        Entity direct = source.getDirectEntity();
        if (direct != null && !source.is(DamageTypeTags.IS_EXPLOSION) && !level().isClientSide()) {
            if (lastTick == level().getGameTime() && lastDirect == direct.getId() && previous != struck) return false;
            lastTick = level().getGameTime();
            lastDirect = direct.getId();
            previous = struck;
        }
        boolean hit = super.hurt(source, amount);
        if (hit && !level().isClientSide && isAlive() && parked()) {
            open(source.getEntity() instanceof LivingEntity attacker && canAttack(attacker) ? attacker : null);
        }
        return hit;
    }

    private @Nullable Player nearest(double range) {
        Player best = null;
        double distance = range * range;
        for (Player player : level().players()) {
            double d = distanceToSqr(player);
            if (d > range * range || player.isCreative() || player.isSpectator() || !canAttack(player) || !Smoke.sees(this, player)) continue;
            if (best != null && Targets.downed(best) != Targets.downed(player)) {
                if (Targets.downed(player)) continue;
            } else if (d > distance) continue;
            best = player;
            distance = d;
        }
        return best;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (parked()) {
            if ((tickCount + getId()) % 4 == 0) {
                Player player = nearest(WAKE);
                if (player != null) open(player);
            }
            return;
        }
        if (opening(0) < 1) return;
        LivingEntity target = getTarget();
        double range = getAttributeValue(Attributes.FOLLOW_RANGE);
        unseen = target == null || Smoke.sees(this, target) ? 0 : unseen + 1;
        if (target != null && (!canAttack(target) || distanceToSqr(target) > range * range || unseen > 60)) {
            setTarget(null);
            target = null;
            unseen = 0;
            getNavigation().stop();
        }
        if ((target == null || Targets.downed(target)) && (tickCount + getId()) % 10 == 0) {
            Player next = nearest(range);
            if (next != null) setTarget(next);
            target = getTarget();
        }
        if (target == null) return;

        float age = lashAge(0);
        if (age < WIND_UP + RECOVER) {
            Vec3 to = target.position().subtract(position()).multiply(1, 0, 1);
            if (age == WIND_UP && distanceToSqr(target) <= REACH * REACH && Smoke.sees(this, target)
                    && (to.lengthSqr() < 1 || to.normalize().dot(Vec3.directionFromRotation(0, getYRot())) >= 0.5)
                    && target.hurt(InfectedDamage.claw(this, InfectedDamage.CLAW), (float) getAttributeValue(Attributes.ATTACK_DAMAGE))) {
                target.knockback(0.65 * lashes() / TendrilPose.LASHES, getX() - target.getX(), getZ() - target.getZ());
                playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 1, 1.25F);
            }
            return;
        }
        if (distanceToSqr(target) <= REACH * REACH && Smoke.sees(this, target)) {
            getNavigation().stop();
            float yaw = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 25));
            if (lashes() > 0 && age >= COOLDOWN && Mth.degreesDifferenceAbs(getYRot(), yaw) < 25) {
                entityData.set(LASH, level().getGameTime());
                playSound(SoundEvents.WARDEN_TENDRIL_CLICKS, 1.5F, 0.7F);
            }
        } else if (supports() > 0 && (tickCount + getId()) % 8 == 0) {
            getNavigation().moveTo(target, 1);
        }
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.RAVAGER_DEATH;
    }
}
