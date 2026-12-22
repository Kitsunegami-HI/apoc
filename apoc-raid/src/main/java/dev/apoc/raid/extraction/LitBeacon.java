package dev.apoc.raid.extraction;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** An extraction beacon on the ground, burning ({@link ExtractionBeacons}): only something to see. It is never saved. */
public class LitBeacon extends Entity {
    private static final EntityDataAccessor<Long> LIT_AT = SynchedEntityData.defineId(LitBeacon.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> TICKS = SynchedEntityData.defineId(LitBeacon.class, EntityDataSerializers.INT);
    /** Those the client has: their light in the air is drawn from here. */
    public static final Set<LitBeacon> SEEN = Collections.newSetFromMap(new WeakHashMap<>());

    public LitBeacon(EntityType<? extends LitBeacon> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    LitBeacon(Level level, Vec3 at, float yaw, long now, int ticks) {
        this(ExtractionBeacons.LIT.get(), level);
        setPos(at);
        setYRot(yaw);
        entityData.set(LIT_AT, now);
        entityData.set(TICKS, ticks);
    }

    /** How far through it is, 0 to 1. */
    public float through(float partialTick) {
        return Mth.clamp((level().getGameTime() - entityData.get(LIT_AT) + partialTick) / Math.max(1, entityData.get(TICKS)), 0, 1);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) SEEN.add(this);
        else if (!ExtractionBeacons.isSomebodys(this)) discard();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LIT_AT, 0L);
        builder.define(TICKS, 1);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }
}
