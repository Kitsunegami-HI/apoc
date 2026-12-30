package dev.apoc.mobs.entity;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Feedback;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.threat.Threat;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.EventHooks;

/** Ground pickups go back into the world with their own bodies, injuries and identities. */
public final class Clump extends Mob {
    private int count;
    private ListTag members = new ListTag();
    private boolean soft;
    private float impact, multiplier, damageTaken;
    private @Nullable UUID after, horde;

    public Clump(EntityType<? extends Clump> type, Level level) {
        super(type, level);
        count(2);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    public int count() {
        return count;
    }

    /** The vanilla scale attribute keeps the model and the target the same size on both sides. */
    public void count(int number) {
        count = Mth.clamp(number, 2, 8);
        getAttribute(Attributes.SCALE).setBaseValue(scaleFor(count));
        refreshDimensions();
    }

    static double scaleFor(int count) {
        return 0.8 + (count - 2) * 0.35 / 6;
    }

    void take(Infected mob) {
        CompoundTag saved = new CompoundTag();
        mob.saveAsPassenger(saved);
        members.add(saved);
        Hordes.pickedUp(mob, this);
        mob.discard();
        count(members.size());
    }

    /** A lone ray can wrap members of several hordes together. Only this horde goes home. */
    public void withdraw(Set<UUID> ids) {
        if (members.isEmpty()) {
            discard();
            return;
        }
        if (!members.removeIf(tag -> ids.contains(((CompoundTag) tag).getUUID("UUID")))) return;
        if (members.size() >= 2) {
            count(members.size());
            if (getVehicle() instanceof Ray ray) ray.positionRider(this);
            return;
        }
        Entity vehicle = getVehicle();
        discard();
        if (members.isEmpty() || !(level() instanceof ServerLevel level)) return;
        Infected last = restore(level, 0, position());
        if (last == null) return;
        if (vehicle instanceof Ray ray && last.startRiding(ray, true)) ray.positionRider(last);
        else {
            if (soft) last.droppedByRay(after == null ? null : level.getPlayerByUUID(after));
            last.setDeltaMovement(getDeltaMovement());
            last.fallDistance = fallDistance;
        }
    }

    private @Nullable Infected restore(ServerLevel level, int index, Vec3 at) {
        if (!(EntityType.loadEntityRecursive(members.getCompound(index), level, e -> e) instanceof Infected mob)) return null;
        mob.moveTo(at);
        mob.setOnGround(false);
        if (!level.addFreshEntity(mob)) return null;
        // A recall can come before the next horde tick, while it is still falling.
        Hordes.pickedUp(mob, mob);
        return mob;
    }

    void droppedByRay() {
        soft = true;
    }

    void follow(UUID player, @Nullable UUID horde) {
        after = player;
        this.horde = horde;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("count", count);
        if (!members.isEmpty()) tag.put("Members", members.copy());
        tag.putBoolean("Soft", soft);
        if (after != null) tag.putUUID("After", after);
        if (horde != null) tag.putUUID("Horde", horde);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        members = tag.getList("Members", Tag.TAG_COMPOUND);
        count(members.isEmpty() ? tag.getInt("count") : members.size());
        soft = tag.getBoolean("Soft");
        after = tag.hasUUID("After") ? tag.getUUID("After") : null;
        horde = tag.hasUUID("Horde") ? tag.getUUID("Horde") : null;
    }

    @Override
    protected boolean isImmobile() {
        return true;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        // The block it hit decides how hard the landing was, just as for a single infected.
        if (!soft) {
            impact = distance;
            this.multiplier = multiplier;
        }
        return false;
    }

    @Override
    public void playAmbientSound() {
        playSound(MobsSounds.INFECTED_AMBIENT.get(), 0.8F, 0.65F);
    }

    @Override
    public int getAmbientSoundInterval() {
        return 140;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive() || isPassenger()) return;
        if (onGround() || isInWater() || tickCount == 1 && !level.noBlockCollision(this, getBoundingBox().move(0, -0.01, 0))) {
            open(level, null, 0);
        }
    }

    /** Health stops at zero. The damage container still has the full amount after reductions. */
    @Override
    public void onDamageTaken(DamageContainer damage) {
        super.onDamageTaken(damage);
        damageTaken = damage.getNewDamage();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float before = getHealth();
        damageTaken = 0;
        boolean hurt = super.hurt(source, amount);
        if (level() instanceof ServerLevel level && dead && !isRemoved()) {
            open(level, source, source.is(DamageTypeTags.IS_EXPLOSION) ? damageTaken - before : 0);
        }
        return hurt;
    }

    static Infected common(ServerLevel level, Vec3 at, float threat) {
        var type = threat >= 20 && level.random.nextInt(4) == 0 ? InfectedTypes.RUNNER : InfectedTypes.SHAMBLER;
        Infected mob = type.get().create(level);
        mob.moveTo(at.x, at.y, at.z, level.random.nextFloat() * 360, 0);
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.EVENT, null);
        return mob;
    }

    private void open(ServerLevel level, @Nullable DamageSource source, float excess) {
        boolean landed = source == null;
        Vec3 at = position();
        Feedback.clump(level, getBoundingBox().getCenter());
        discard();
        Player player = after == null ? null : level.getPlayerByUUID(after);
        float threat = Threat.forSpawn(level, blockPosition());
        for (int i = 0; i < count; i++) {
            Vec3 feet = landed ? space(level, at, i) : at;
            Infected mob;
            if (members.isEmpty()) {
                mob = common(level, feet, threat);
                if (mob.isSpawnCancelled()) continue;
                if (SpawnOrigin.marked(this)) SpawnOrigin.mark(mob, SpawnOrigin.get(this));
            } else {
                mob = restore(level, i, feet);
                if (mob == null) continue;
            }
            if (player != null) mob.followFromRay(player);
            mob.setOnGround(landed && !isInWater());
            mob.setDeltaMovement(landed ? Vec3.ZERO : getDeltaMovement());
            mob.fallDistance = landed ? 0 : fallDistance;
            if (landed) mob.crouchOnLanding();
            if (members.isEmpty()) {
                if (!level.addFreshEntity(mob)) continue;
                if (horde != null) Hordes.arrived(horde, mob);
            }
            if (impact > 0) mob.causeFallDamage(impact, multiplier, damageSources().fall());
            if (source != null && excess > 0) mob.hurt(source, excess);
        }
    }

    /** Start evenly spaced. If a wall or an earlier arrival is in the way, try round the rest of the ring. */
    private Vec3 space(ServerLevel level, Vec3 at, int index) {
        for (int i = 0; i < 48; i++) {
            double angle = Math.PI * 2 * ((double) index / count + i / 16.0);
            double radius = i < 16 ? 1.5 : i < 32 ? 0.8 : 2;
            Vec3 feet = at.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            AABB box = InfectedTypes.SHAMBLER.get().getSpawnAABB(feet.x, feet.y, feet.z);
            if (!level.noBlockCollision(this, box)) continue;
            if (!isInWater() && level.noBlockCollision(this, box.move(0, -0.05, 0))) continue;
            if (level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()) return feet;
        }
        return at;
    }
}
