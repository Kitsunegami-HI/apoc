package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.NoiseEvent;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Block entity for {@link LaserTripAlarmBlock}: projects a 10m beam, sounds double-beep alarms, and alerts its owner. */
public class LaserTripAlarmBlockEntity extends BlockEntity {
    public static final double BEAM_MAX_RANGE = 10.0;
    public static final int ALARM_DURATION_TICKS = 40;

    private @Nullable UUID owner;
    private int cooldownTicks;
    private int scanCooldown;
    private float beamLength = (float) BEAM_MAX_RANGE;

    public LaserTripAlarmBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.LASER_TRIP_ALARM_BE.get(), pos, state);
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        setChanged();
    }

    public float beamLength() {
        return beamLength;
    }

    public void setBeamLengthForPreview(float length) {
        beamLength = length;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LaserTripAlarmBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (be.cooldownTicks > 0) {
            be.cooldownTicks--;
            if (be.cooldownTicks == 28) {
                serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.0F, 2.0F);
            }
            if (be.cooldownTicks == 0 && state.getValue(LaserTripAlarmBlock.TRIGGERED)) {
                serverLevel.setBlock(pos, state.setValue(LaserTripAlarmBlock.TRIGGERED, false), Block.UPDATE_ALL);
            }
            be.setChanged();
            return;
        }

        if (--be.scanCooldown > 0) return;
        be.scanCooldown = 3;

        Direction facing = state.getValue(LaserTripAlarmBlock.FACING);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 start = Vec3.atCenterOf(pos).subtract(forward.scale(0.3));
        Vec3 maxEnd = start.add(forward.scale(BEAM_MAX_RANGE));
        HitResult hit = serverLevel.clip(new ClipContext(start, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? maxEnd : hit.getLocation();
        float dist = (float) start.distanceTo(end);
        if (Math.abs(dist - be.beamLength) > 0.1F) {
            be.beamLength = dist;
            be.sync();
        }

        AABB sweep = new AABB(start, end).inflate(0.25);
        for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, sweep,
                e -> e.isAlive() && !e.isSpectator())) {
            if (be.owner != null && target.getUUID().equals(be.owner) && target.isShiftKeyDown()) continue;
            if (target.getBoundingBox().inflate(0.12).clip(start, end).isPresent()) {
                be.cooldownTicks = ALARM_DURATION_TICKS;
                serverLevel.setBlock(pos, state.setValue(LaserTripAlarmBlock.TRIGGERED, true), Block.UPDATE_ALL);
                serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.0F, 2.0F);
                NoiseEvent.post(serverLevel, Vec3.atCenterOf(pos), 42.0F, ApocGear.id("laser_trip_alarm"), target);
                OrdnancePackets.sendSensorAlert(serverLevel, be.owner, 0, pos, 1,
                        (float) target.getX(), (float) target.getZ());
                be.setChanged();
                return;
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("CooldownTicks", cooldownTicks);
        tag.putFloat("BeamLength", beamLength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        cooldownTicks = Math.max(0, tag.getInt("CooldownTicks"));
        beamLength = tag.contains("BeamLength") ? tag.getFloat("BeamLength") : (float) BEAM_MAX_RANGE;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("BeamLength", beamLength);
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
