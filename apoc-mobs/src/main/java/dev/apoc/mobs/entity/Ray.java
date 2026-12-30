package dev.apoc.mobs.entity;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.horde.Hordes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Comes beside a horde, taking those stuck outside over the wall one at a time. */
public final class Ray extends Monster {
    private static final TagKey<EntityType<?>> CARRIED = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("carried"));
    private static final EntityDataAccessor<Float> LEFT = SynchedEntityData.defineId(Ray.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RIGHT = SynchedEntityData.defineId(Ray.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CORE = SynchedEntityData.defineId(Ray.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BANK = SynchedEntityData.defineId(Ray.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> REACH = SynchedEntityData.defineId(Ray.class, EntityDataSerializers.BOOLEAN);
    static final double HANG = 1.75, FORWARD = 0.3;
    private final RayFlight flight = new RayFlight();
    private final RayPart[] parts = RayPart.make(this);
    private @Nullable UUID horde, player;
    private @Nullable Infected fetch;
    private final Map<UUID, Integer> retry = new HashMap<>();
    private int reachingSince;
    private @Nullable RayFlight.Drop yard;
    private int look, empty, warn, falling, nextDrop;
    private boolean leaving;
    private int spin;
    private @Nullable UUID downedBy;
    private @Nullable RayPart struck, previous;
    private int lastDirect;
    private long lastTick = -1;

    public Ray(EntityType<? extends Ray> type, Level level) {
        super(type, level);
        xpReward = 10;
        setNoGravity(true);
        lookControl = new LookControl(this) {
            @Override
            public void tick() {}
        };
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 36).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LEFT, 9F);
        builder.define(RIGHT, 9F);
        builder.define(CORE, 1F);
        builder.define(BANK, 0F);
        builder.define(REACH, false);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (horde != null) tag.putUUID("Horde", horde);
        if (player != null) tag.putUUID("After", player);
        tag.putBoolean("Leaving", leaving);
        tag.putFloat("LeftWing", entityData.get(LEFT));
        tag.putFloat("RightWing", entityData.get(RIGHT));
        tag.putInt("Spin", spin);
        tag.putInt("Falling", falling);
        if (downedBy != null) tag.putUUID("DownedBy", downedBy);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        horde = tag.hasUUID("Horde") ? tag.getUUID("Horde") : null;
        player = tag.hasUUID("After") ? tag.getUUID("After") : null;
        leaving = tag.getBoolean("Leaving");
        if (tag.contains("LeftWing")) {
            entityData.set(LEFT, tag.getFloat("LeftWing"));
            entityData.set(RIGHT, tag.getFloat("RightWing"));
            spin = tag.getInt("Spin");
            falling = tag.getInt("Falling");
            downedBy = tag.hasUUID("DownedBy") ? tag.getUUID("DownedBy") : null;
        }
    }

    public void join(UUID horde, Player after) {
        this.horde = horde;
        player = after.getUUID();
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return other.getType().is(ApocTags.Entities.INFECTED) || super.isAlliedTo(other);
    }

    @Override
    public void checkDespawn() {
        if (level().getDifficulty() == Difficulty.PEACEFUL || level().getNearestPlayer(this, 128) == null) discard();
    }

    @Override
    public void travel(Vec3 input) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {}

    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        return null;
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    private Vec3 hands() {
        return position().add(HitLocator.alongBody(getYRot(), new Vec3(0, -HANG, FORWARD)));
    }

    @Override
    protected void positionRider(Entity rider, MoveFunction move) {
        Vec3 at = hands();
        move.accept(rider, at.x, at.y, at.z);
        rider.setYRot(getYRot());
        rider.setYHeadRot(getYRot());
        rider.setYBodyRot(getYRot());
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return hands();
    }

    @Override
    public void tick() {
        // In clear air most ticks need neither ground checks nor the goal selectors.
        if (!level().isClientSide() && tickCount > 1 && tickCount % 20 != 0 && isAlive() && !isNoAi()
                && hurtTime == 0 && invulnerableTime == 0 && !isOnFire() && getActiveEffects().isEmpty()) {
            customServerAiStep();
        } else {
            super.tick();
        }
        if (isAlive()) RayPart.follow(this, parts);
    }

    @Override
    protected void customServerAiStep() {
        ServerLevel level = (ServerLevel) level();
        if (spin != 0) {
            spiral(level);
            return;
        }
        if ((level.getGameTime() + getId()) % 32 == 0 && phase(0) < 3 * Mth.TWO_PI) {
            playSound(MobsSounds.RAY_FLAP.get(), 1.2F, 1);
        }
        Player after = player == null ? level.getNearestPlayer(this, 128) : level.getPlayerByUUID(player);
        if (after == null || !after.isAlive() || after.isSpectator() || horde != null && !Hordes.active(horde)) leaving = true;
        if (leaving) {
            if (isVehicle()) release(null);
            Player near = level.getNearestPlayer(this, 64);
            if (near == null) discard();
            else fly(level, position().add(position().subtract(near.position()).multiply(1, 0, 1)).add(0, 4, 0));
            return;
        }
        player = after.getUUID();
        if (getFirstPassenger() instanceof Infected carried && carried.isAlive()) {
            carry(level, after, carried);
            return;
        }
        if (isVehicle()) release(null);
        warn = 0;
        yard = null;
        if (fetch != null && !ready(fetch, after)) fetch = null;
        if (fetch != null && reachingSince != 0 && tickCount - reachingSince >= 100) {
            retry.put(fetch.getUUID(), tickCount + 600);
            fetch = null;
        }
        if (fetch == null && tickCount >= look) {
            reachingSince = 0;
            fetch = choose(level, after);
            look = tickCount + 20;
        }
        if (fetch == null) {
            entityData.set(REACH, false);
            if (++empty >= 1200) leaving = true;
            double angle = tickCount * 0.018;
            fly(level, after.position().add(18 * Math.cos(angle), 10, 18 * Math.sin(angle)));
            return;
        }
        empty = 0;
        pickUp(level);
    }

    private void pickUp(ServerLevel level) {
        Vec3 at = fetch.position();
        if (at.subtract(position()).horizontalDistanceSqr() > 3) {
            entityData.set(REACH, false);
            fly(level, at.add(0, HANG, 0));
            return;
        }
        if (reachingSince == 0) reachingSince = tickCount;
        // Face a wall the passenger is pressed against, so the wings lie along it.
        float yaw = getYRot();
        double back = FORWARD;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos beside = fetch.blockPosition().relative(d);
            if (RayFlight.top(level, beside.getX(), beside.getZ()) <= at.y + 2) continue;
            yaw = d.toYRot();
            back = 1.1;
            break;
        }
        entityData.set(REACH, true);
        Vec3 above = at.add(0, HANG, 0).subtract(Vec3.directionFromRotation(0, yaw).scale(back));
        if (!hover(level, above, yaw) || !level.noCollision(fetch, fetch.getBoundingBox().move(hands().subtract(at)))) return;
        fetch.stopInPlace();
        if (fetch.startRiding(this)) {
            positionRider(fetch);
            fetch = null;
            nextDrop = 0;
            entityData.set(REACH, false);
        }
    }

    /** Work from paths they already paid for. A horde never borrows a neighbour's infected. */
    private @Nullable Infected choose(ServerLevel level, Player after) {
        retry.values().removeIf(until -> tickCount >= until);
        Iterable<? extends Mob> candidates = horde == null
                ? level.getEntitiesOfClass(Infected.class, after.getBoundingBox().inflate(48)) : Hordes.of(horde);
        Infected best = null;
        boolean blocked = false;
        for (Mob mob : candidates) {
            if (!(mob instanceof Infected infected) || retry.containsKey(mob.getUUID()) || !ready(infected, after)) continue;
            boolean stuck = infected.blocked();
            if (best == null || stuck && !blocked || stuck == blocked && distanceToSqr(infected) < distanceToSqr(best)) {
                best = infected;
                blocked = stuck;
            }
        }
        return best;
    }

    private boolean ready(Infected mob, Player after) {
        double d = mob.distanceToSqr(after);
        return d >= 64 && d <= 48 * 48 && mob.isAlive() && !mob.isDormant() && mob.getType().is(CARRIED)
                && !mob.isPassenger() && mob.aboard() == null && mob.overSide() == null && mob.onGround()
                && level().canSeeSky(mob.blockPosition())
                && RayFlight.top((ServerLevel) level(), mob.getBlockX(), mob.getBlockZ()) <= mob.getY() + 1;
    }

    private void carry(ServerLevel level, Player after, Infected passenger) {
        if (warn == 0 && tickCount >= nextDrop) {
            yard = RayFlight.drop(after.blockPosition(), getYRot(), (x, z) -> RayFlight.floor(level, x, z, passenger),
                    drop -> drop.fits(level));
            nextDrop = tickCount + 10;
        }
        if (yard == null) {
            fly(level, after.position().add(0, 10, 0));
            return;
        }
        Vec3 at = yard.ground().add(0, RayFlight.HOVER, 0);
        if (at.subtract(position()).horizontalDistanceSqr() >= 1) {
            fly(level, at);
            return;
        }
        if (!hover(level, yard.hover(), yard.yaw())) return;
        if (warn == 0) playSound(MobsSounds.RAY_MOAN.get(), 2, 1);
        dip(warn++);
        if (warn <= 40) return;
        BlockPos column = BlockPos.containing(yard.ground());
        if (RayFlight.floor(level, column.getX(), column.getZ(), passenger) == yard.ground().y && yard.fits(level)) {
            release(after);
            look = tickCount + 100;
        } else {
            yard = null;
            warn = 0;
        }
    }

    private void release(@Nullable Player after) {
        Entity rider = getFirstPassenger();
        ejectPassengers();
        if (after != null && rider instanceof Infected infected) infected.droppedByRay(after.position());
        warn = 0;
        yard = null;
    }

    private void fly(ServerLevel level, Vec3 to) {
        RayFlight.Step step = RayFlight.steer(position(), getYRot(), to, isVehicle());
        Vec3 motion = flight.cruise(level, position(), step, position().subtract(to).horizontalDistance(), to.y, tickCount);
        // Rise straight out of a narrow pickup before swinging the passenger round.
        float yaw = motion.horizontalDistanceSqr() == 0 ? getYRot() : step.yaw();
        if (motion.y > 0 && getY() < flight.near() && !clear(level, motion)) motion = Vec3.ZERO;
        moveToAir(yaw, motion, -Mth.degreesDifference(getYRot(), yaw) * 0.1F);
    }

    /** Line up above the column before lowering the hands. */
    private boolean hover(ServerLevel level, Vec3 to, float yaw) {
        Vec3 d = to.subtract(position());
        Vec3 flat = d.multiply(1, 0, 1);
        float heading = Mth.approachDegrees(getYRot(), yaw, 4);
        boolean aligned = Math.abs(Mth.degreesDifference(heading, yaw)) < 1;
        double pace = isVehicle() ? 0.27 : 0.35;
        Vec3 motion = flat.lengthSqr() > pace * pace ? flat.normalize().scale(pace) : flat;
        if (aligned && flat.lengthSqr() <= pace * pace) motion = motion.add(0, Mth.clamp(d.y, -0.32, 0.32), 0);
        if (motion.lengthSqr() > 0 && !clear(level, motion)) {
            motion = new Vec3(0, 0.32, 0);
            if (!clear(level, motion)) return false;
        }
        moveToAir(heading, motion, 0);
        return distanceToSqr(to) < 0.01 && aligned;
    }

    /** Below cruising height the column alone is too narrow for the tips and the passenger. */
    private boolean clear(ServerLevel level, Vec3 motion) {
        if (!level.noBlockCollision(this, getBoundingBox().expandTowards(motion))) return false;
        if (isVehicle() && !level.noBlockCollision(this, getFirstPassenger().getBoundingBox().expandTowards(motion))) return false;
        for (RayPart part : parts) {
            if (!level.noBlockCollision(this, part.getBoundingBox().expandTowards(motion))) return false;
        }
        return true;
    }

    private void moveToAir(float yaw, Vec3 motion, float bank) {
        setYRot(yaw);
        setYHeadRot(yaw);
        yBodyRot = yaw;
        boolean lowering = isVehicle() && motion.horizontalDistanceSqr() == 0 && motion.y < 0;
        setXRot(Mth.approach(getXRot(), lowering ? 0 : (float) -motion.y * 45, 2));
        entityData.set(BANK, Mth.approach(bank(), bank, 0.05F));
        setDeltaMovement(motion);
        setPos(position().add(motion));
    }

    /** A broken wing pulls it round to that side. Only the ray takes the impact. */
    private void spiral(ServerLevel level) {
        float yaw = getYRot() - spin * 9;
        Vec3 across = Vec3.directionFromRotation(0, yaw).scale(0.18);
        Vec3 next = position().add(across);
        int ground = RayFlight.top(level, Mth.floor(next.x), Mth.floor(next.z));
        if (ground == Integer.MIN_VALUE || ground > getY()) {
            across = Vec3.ZERO;
            ground = RayFlight.top(level, getBlockX(), getBlockZ());
        }
        double down = Math.max(0, getY() - ground);
        double sink = down / Math.max(1, 50 - falling++);
        moveToAir(yaw, across.add(0, -sink, 0), spin * 1.35F);
        if (sink >= down) {
            setOnGround(true);
            invulnerableTime = 0;
            Entity attacker = downedBy == null ? null : level.getEntity(downedBy);
            if (attacker == null && downedBy != null) attacker = level.getServer().getPlayerList().getPlayer(downedBy);
            DamageSource impact = new DamageSource(damageSources().fall().typeHolder(), null, attacker);
            hurt(impact, getHealth() + getAbsorptionAmount());
        }
    }

    @Override
    protected AABB makeBoundingBox() {
        return AABB.ofSize(position().add(0, 1.52, 0), 0.8, 0.46, 0.8);
    }

    /** The small trunk alone would disappear before the horde's approach was in view. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        double far = 128 * getViewScale();
        return distanceSqr < far * far;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3);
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
    public RayPart[] getParts() {
        return parts;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        Anatomy anatomy = Anatomies.of(getType());
        if (!level().isClientSide() && anatomy != null && hasData(Anatomies.STATE)) {
            coreLeft(Anatomies.state(this).core(anatomy) / anatomy.core().health());
        }
        RayPart.follow(this, parts);
    }

    boolean strike(RayPart part, DamageSource source, float amount) {
        struck = part;
        try {
            return hurt(source, amount);
        } finally {
            struck = null;
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // A piercing round may also meet the next span, or the trunk.
        Entity direct = source.getDirectEntity();
        if (direct != null && !source.is(DamageTypeTags.IS_EXPLOSION) && !level().isClientSide()) {
            if (lastTick == level().getGameTime() && lastDirect == direct.getId() && previous != struck) return false;
            lastTick = level().getGameTime();
            lastDirect = direct.getId();
            previous = struck;
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && !isAlive() && isVehicle()) release(null);
        return hurt;
    }

    public Vec3 belly(Vec3 offset) {
        return position().add(0, 1.5, 0).add(RayPart.turn(this, offset));
    }

    public boolean coreHit() {
        return struck != null && struck.side() == RayPart.CORE;
    }

    /** The wing takes the whole hit, the body only half of it. */
    public float bookWing(DamageSource source, float damage) {
        if (struck == null || coreHit()) return damage;
        var wing = struck.side() == RayPart.LEFT ? LEFT : RIGHT;
        float remaining = Math.max(0, entityData.get(wing) - damage);
        entityData.set(wing, remaining);
        if (remaining == 0) {
            if (spin == 0) {
                spin = struck.side();
                if (source.getEntity() != null) downedBy = source.getEntity().getUUID();
                release(null);
            }
            playSound(MobsSounds.SEVER.get(), 1.5F, 0.7F);
        }
        return damage * 0.5F;
    }

    public boolean lost(int side) {
        return entityData.get(side == RayPart.LEFT ? LEFT : RIGHT) <= 0;
    }

    /** The warning before it lets go. */
    public void dip(int tick) {
        entityData.set(BANK, 0.32F * Mth.sin(tick * Mth.PI / 40));
    }

    public float bank() {
        return entityData.get(BANK);
    }

    public boolean reaching() {
        return entityData.get(REACH);
    }

    public float coreLeft() {
        return entityData.get(CORE);
    }

    public void coreLeft(float share) {
        entityData.set(CORE, Math.max(0, share));
    }

    /** Three beats and a glide, on the same clock for the hit boxes and the model. */
    public float phase(float partial) {
        if (isNoAi() && !isVehicle()) return 3.5F * Mth.TWO_PI;
        return ((level().getGameTime() + getId()) % 128 + partial) * (Mth.TWO_PI / 32);
    }

    public static float fold(float phase, int span) {
        float wave = phase - span * 0.65F;
        return -0.04F + (wave < 0 || wave > 3 * Mth.TWO_PI ? 0 : 0.16F * Mth.sin(wave));
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.RAY_DEATH.get();
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id != EntityEvent.POOF) super.handleEntityEvent(id);
    }
}
