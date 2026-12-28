package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity for {@link IedChargeBlock} (122mm shell IED): tracks cellphone remote trigger and ringtone countdown. */
public class IedChargeBlockEntity extends BlockEntity {
    public static final int RINGTONE_TICKS = 14;

    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int triggerCountdown = -1;
    private boolean detonated;

    public IedChargeBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.IED_CHARGE_BE.get(), pos, state);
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

    public static void serverTick(Level level, BlockPos pos, BlockState state, IedChargeBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.detonated || be.triggerCountdown < 0) return;

        // Play Nokia-style keypad ringtone pips as the cellphone counts down to detonation.
        if (be.triggerCountdown == 13 || be.triggerCountdown == 9) {
            serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.4F, 1.65F);
        } else if (be.triggerCountdown == 11 || be.triggerCountdown == 7) {
            serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 1.4F, 1.95F);
        } else if (be.triggerCountdown == 4) {
            serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.6F, 2.0F);
        }

        be.triggerCountdown--;
        be.setChanged();
        if (be.triggerCountdown <= 0) {
            be.detonated = true;
            if (state.getBlock() instanceof IedChargeBlock ied) {
                ied.detonate(serverLevel, pos, be.ownerInfo());
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("PlayerPlaced", playerPlaced);
        tag.putInt("TriggerCountdown", triggerCountdown);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        triggerCountdown = tag.contains("TriggerCountdown") ? tag.getInt("TriggerCountdown") : -1;
    }
}
