package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Block entity for {@link ClaymoreBlock}: 1.5s arming delay, directional 60-degree trip sensor, and M57 tracking. */
public class ClaymoreBlockEntity extends BlockEntity {
    /** cos(30 deg) = ~0.866: defines a 60-degree horizontal forward trigger cone. */
    static final double CONE_COS = Math.cos(Math.toRadians(30.0));
    static final double TRIGGER_RANGE = 4.5;

    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int armingTicks = 30;
    private int triggerCountdown = -1;
    private int scanCooldown = 0;
    private boolean detonated;

    public ClaymoreBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.CLAYMORE_BE.get(), pos, state);
    }

    public void setOwner(OrdnanceBlast.OrdnanceOwner ownerInfo) {
        if (this.owner != null && level != null && !level.isClientSide) {
            ActiveCharges.untrack(this.owner, level, worldPosition);
        }
        this.owner = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        if (this.owner != null && level != null && !level.isClientSide) {
            ActiveCharges.track(this.owner, level, worldPosition);
        }
        setChanged();
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        return new OrdnanceBlast.OrdnanceOwner(owner, playerPlaced);
    }

    public @Nullable UUID owner() {
        return owner;
    }

    public boolean isArmed() {
        return armingTicks <= 0;
    }

    public boolean isTriggered() {
        return triggerCountdown >= 0 || detonated;
    }

    public boolean isDetonated() {
        return detonated;
    }

    public void markDetonated() {
        this.detonated = true;
    }

    public void triggerIn(int ticks) {
        int next = Math.max(1, ticks);
        if (triggerCountdown < 0 || next < triggerCountdown) {
            triggerCountdown = next;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (owner != null && level != null && !level.isClientSide) {
            ActiveCharges.track(owner, level, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        if (owner != null && level != null && !level.isClientSide) {
            ActiveCharges.untrack(owner, level, worldPosition);
        }
        super.setRemoved();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ClaymoreBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.detonated) return;

        if (be.triggerCountdown >= 0) {
            be.triggerCountdown--;
            be.setChanged();
            if (be.triggerCountdown <= 0) {
                be.detonated = true;
                if (state.getBlock() instanceof ClaymoreBlock claymore) {
                    claymore.detonate(serverLevel, pos, state, be.ownerInfo());
                }
            }
            return;
        }

        if (be.armingTicks > 0) {
            be.armingTicks--;
            be.setChanged();
            if (be.armingTicks == 0) {
                serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.9F);
            }
            return;
        }

        if (--be.scanCooldown > 0) return;
        be.scanCooldown = 4;

        Direction facing = state.getValue(ClaymoreBlock.FACING);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 eye = Vec3.atBottomCenterOf(pos).add(0.0, 0.35, 0.0);
        AABB scan = new AABB(eye, eye.add(forward.scale(TRIGGER_RANGE))).inflate(3.0, 2.0, 3.0);

        for (Entity target : serverLevel.getEntities((Entity) null, scan,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
            Vec3 center = target.getBoundingBox().getCenter();
            double dx = center.x - eye.x;
            double dz = center.z - eye.z;
            double dy = target.getY() - pos.getY();
            if (dy < -0.6 || dy > 2.2) continue;
            double horizSq = dx * dx + dz * dz;
            if (horizSq < 0.01 || horizSq > TRIGGER_RANGE * TRIGGER_RANGE) continue;
            double horiz = Math.sqrt(horizSq);
            double dot = (dx * forward.x + dz * forward.z) / horiz;
            if (dot < CONE_COS) continue;
            if (Explosion.getSeenPercent(eye, target) <= 0.0F) continue;

            serverLevel.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.9F, 1.6F);
            be.triggerIn(1);
            return;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("PlayerPlaced", playerPlaced);
        tag.putInt("ArmingTicks", armingTicks);
        tag.putInt("TriggerCountdown", triggerCountdown);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        armingTicks = tag.contains("ArmingTicks") ? tag.getInt("ArmingTicks") : 0;
        triggerCountdown = tag.contains("TriggerCountdown") ? tag.getInt("TriggerCountdown") : -1;
    }
}
