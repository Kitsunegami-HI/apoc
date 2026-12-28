package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.NoiseEvent;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Block entity for {@link MotionSensorBeaconBlock}: scans 14m every second for moving non-sneaking entities and sends
 * seismic contact alerts to the placing owner within 128m.
 */
public class MotionSensorBeaconBlockEntity extends BlockEntity {
    public static final double SCAN_RADIUS = 14.0;

    private @Nullable UUID owner;
    private int armingTicks = 20;
    private int scanCooldown = 20;
    private int lastContacts;

    public MotionSensorBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.MOTION_SENSOR_BEACON_BE.get(), pos, state);
    }

    public int lastContacts() {
        return lastContacts;
    }

    public void armForTest() {
        armingTicks = 0;
        scanCooldown = 1;
        setChanged();
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MotionSensorBeaconBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (be.armingTicks > 0) {
            be.armingTicks--;
            if (be.armingTicks == 0) {
                serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.9F);
            }
            be.setChanged();
            return;
        }
        if (--be.scanCooldown > 0) return;
        be.scanCooldown = 20;

        Vec3 center = Vec3.atCenterOf(pos);
        AABB box = new AABB(center, center).inflate(SCAN_RADIUS);
        double rSq = SCAN_RADIUS * SCAN_RADIUS;
        int contacts = 0;
        double nearestSq = Double.MAX_VALUE;
        float tx = (float) center.x;
        float tz = (float) center.z;

        for (LivingEntity entity : serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator())) {
            if (be.owner != null && entity.getUUID().equals(be.owner)) continue;
            if (entity.isSteppingCarefully() || entity.isShiftKeyDown()) continue;
            double dSq = entity.position().distanceToSqr(center);
            if (dSq > rSq) continue;

            double mx = entity.getX() - entity.xOld;
            double mz = entity.getZ() - entity.zOld;
            double horizMoveSq = mx * mx + mz * mz;
            // A player walks between ticks, by his packets: only his known movement tells.
            double velSq = entity.getKnownMovement().horizontalDistanceSqr();
            if (horizMoveSq < 0.0004 && velSq < 0.0004) continue;

            contacts++;
            if (dSq < nearestSq) {
                nearestSq = dSq;
                tx = (float) entity.getX();
                tz = (float) entity.getZ();
            }
        }

        be.lastContacts = contacts;
        if (contacts > 0) {
            serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.5F, 1.8F);
            OrdnancePackets.sendSensorAlert(serverLevel, be.owner,
                    OrdnancePackets.SensorAlertPayload.KIND_SEISMIC_BEACON, pos, contacts, tx, tz);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("ArmingTicks", armingTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        armingTicks = tag.contains("ArmingTicks") ? tag.getInt("ArmingTicks") : 0;
    }
}
