package dev.apoc.meme;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A non-pickable performer. The server owns its clock, movement and one kill per shot. */
public final class Gunner extends Entity {
    public static final int WINDUP = 50;
    public static final int LIFETIME = 1200;
    private static final double RANGE = 10;
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(Gunner.class, EntityDataSerializers.LONG);
    private static final byte FIRE = 4;
    private static final TicketType<ChunkPos> ACTIVE = TicketType.create("apoc_meme_dage",
            java.util.Comparator.comparingLong(ChunkPos::toLong), 30);
    private int flashTick = -100;
    private int lastTarget = Integer.MIN_VALUE;
    private double heading;
    private Vec3 home;

    public Gunner(EntityType<? extends Gunner> type, Level level) {
        super(type, level);
        entityData.set(START, level.getGameTime());
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(START, 0L);
    }

    public int age() { return (int) Math.clamp(level().getGameTime() - entityData.get(START), 0L, LIFETIME); }
    public int ticksSinceShot() { return tickCount - flashTick; }

    @Override public void handleEntityEvent(byte event) {
        if (event == FIRE) flashTick = tickCount;
        else super.handleEntityEvent(event);
    }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean hurt(DamageSource source, float amount) { return false; }
    @Override public boolean isInvulnerableTo(DamageSource source) { return true; }

    public static Component departure() {
        return Component.translatable("multiplayer.player.left", ApocMeme.GUNNER.get().getDescription())
                .withStyle(ChatFormatting.YELLOW);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        int age = age();
        if (age >= LIFETIME) {
            level.getServer().getPlayerList().broadcastSystemMessage(departure(), false);
            discard();
            return;
        }
        if (home == null) home = position();
        // Keep ticking after the last nearby player dies. The ticket expires on its own.
        if (tickCount % 10 == 1) level.getChunkSource().addRegionTicket(ACTIVE, chunkPosition(), 2, chunkPosition());
        boolean active = age >= WINDUP;
        if (active) {
            LivingEntity target = acquire(level);
            if (target != null || (age - WINDUP) % 4 == 0) fire(level, target);
        }
        Vec3 v = getDeltaMovement();
        if (active && onGround()) {
            // Carry lateral speed between hops and curve back towards the deployment area.
            Vec3 back = home.subtract(position());
            heading = back.horizontalDistanceSqr() > 9 || horizontalCollision
                    ? Math.atan2(back.z, back.x) + random.nextDouble() * .7 - .35
                    : heading + 1.1 + random.nextDouble() * .8;
            v = new Vec3(.26 * Math.cos(heading), .39, .26 * Math.sin(heading));
        }
        move(MoverType.SELF, v);
        setDeltaMovement(horizontalCollision ? 0 : v.x, ((verticalCollision ? 0 : v.y) - .08) * .98,
                horizontalCollision ? 0 : v.z);
    }

    private LivingEntity acquire(ServerLevel level) {
        // Cycle IDs so a target that ignores a kill cannot stall the entire queue.
        LivingEntity first = null, next = null;
        for (var e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(RANGE))) {
            if (!e.isAlive() || e.isSpectator() || e instanceof ArmorStand || distanceToSqr(e) > RANGE * RANGE) continue;
            if (first == null || e.getId() < first.getId()) first = e;
            if (e.getId() > lastTarget && (next == null || e.getId() < next.getId())) next = e;
        }
        return next == null ? first : next;
    }

    private void fire(ServerLevel level, LivingEntity target) {
        level.broadcastEntityEvent(this, FIRE);
        level.playSound(null, getX(), getY() + 1.4, getZ(), ApocMeme.SHOT.get(), SoundSource.HOSTILE,
                .55f, .93f + random.nextFloat() * .14f);
        if (target == null) return;
        lastTarget = target.getId();
        Vec3 from = position().add(0, 1.4, 0);
        Vec3 delta = target.getBoundingBox().getCenter().subtract(from);
        for (int i = 1; i <= 8; i++) {
            Vec3 p = from.add(delta.scale(i / 8.0));
            level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        target.kill();
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("Started", entityData.get(START));
        if (home != null) {
            tag.putDouble("HomeX", home.x);
            tag.putDouble("HomeZ", home.z);
        }
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Started")) entityData.set(START, tag.getLong("Started"));
        if (tag.contains("HomeX")) home = new Vec3(tag.getDouble("HomeX"), getY(), tag.getDouble("HomeZ"));
    }
}
