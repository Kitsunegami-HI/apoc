package dev.apoc.gear.ordnance;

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

/** Block entity for {@link PressureMineBlock} (PMN-2): 1.5s arming delay and pressure-plate detonation. */
public class PressureMineBlockEntity extends BlockEntity {
    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int armingTicks = 30;
    private int triggerCountdown = -1;
    private boolean detonated;

    public PressureMineBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.PRESSURE_MINE_BE.get(), pos, state);
    }

    public void setOwner(OrdnanceBlast.OrdnanceOwner ownerInfo) {
        this.owner = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        setChanged();
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        return new OrdnanceBlast.OrdnanceOwner(owner, playerPlaced);
    }

    public boolean isArmed() {
        return armingTicks <= 0;
    }

    public boolean isTriggered() {
        return triggerCountdown >= 0;
    }

    public boolean isDetonated() {
        return detonated;
    }

    public void markDetonated() {
        detonated = true;
    }

    public void triggerIn(int ticks) {
        if (detonated) return;
        if (triggerCountdown < 0 || ticks < triggerCountdown) {
            triggerCountdown = Math.max(1, ticks);
            setChanged();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PressureMineBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.detonated) return;
        if (be.triggerCountdown >= 0) {
            be.triggerCountdown--;
            be.setChanged();
            if (be.triggerCountdown <= 0) {
                be.detonated = true;
                if (state.getBlock() instanceof PressureMineBlock mine) {
                    mine.detonate(serverLevel, pos, be.ownerInfo());
                }
            }
            return;
        }
        if (be.armingTicks > 0) {
            be.armingTicks--;
            be.setChanged();
            if (be.armingTicks == 0) {
                serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.45F, 1.85F);
            }
            return;
        }
        AABB pad = new AABB(
                pos.getX() + 0.2, pos.getY(), pos.getZ() + 0.2,
                pos.getX() + 0.8, pos.getY() + 0.25, pos.getZ() + 0.8);
        if (!serverLevel.getEntitiesOfClass(LivingEntity.class, pad,
                e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
            serverLevel.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.8F, 1.7F);
            be.triggerIn(1);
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
