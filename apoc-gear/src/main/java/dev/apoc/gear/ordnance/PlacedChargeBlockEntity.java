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

/** Block entity shared by {@link C2ChargeBlock} and {@link C4ChargeBlock}, storing owner, fuse, and armed state. */
public class PlacedChargeBlockEntity extends BlockEntity {
    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int countdown = -1;
    private boolean detonated;

    public PlacedChargeBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.PLACED_CHARGE_BE.get(), pos, state);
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
        return countdown >= 0;
    }

    public boolean isDetonated() {
        return detonated;
    }

    public void markDetonated() {
        this.detonated = true;
    }

    /** Arms this charge with {@code ticks} countdown; if already armed with a longer timer, shortens to {@code ticks}. */
    public void arm(int ticks) {
        int next = Math.max(1, ticks);
        if (this.countdown < 0 || next < this.countdown) {
            this.countdown = next;
        }
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.hasProperty(C2ChargeBlock.ARMED) && !state.getValue(C2ChargeBlock.ARMED)) {
                level.setBlock(worldPosition, state.setValue(C2ChargeBlock.ARMED, true), 3);
            }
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

    public static void serverTick(Level level, BlockPos pos, BlockState state, PlacedChargeBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.countdown < 0) return;

        if (state.getBlock() instanceof C4ChargeBlock && be.countdown > 2) {
            int interval = be.countdown <= 20 ? 5 : 15;
            if (be.countdown % interval == 0) {
                serverLevel.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.7F, 1.85F);
            }
        }

        be.countdown--;
        be.setChanged();
        if (be.countdown <= 0 && !be.detonated) {
            be.detonated = true;
            OrdnanceBlast.OrdnanceOwner ownerInfo = be.ownerInfo();
            if (state.getBlock() instanceof C2ChargeBlock c2) {
                c2.detonate(serverLevel, pos, state, ownerInfo);
            } else if (state.getBlock() instanceof C4ChargeBlock c4) {
                c4.detonate(serverLevel, pos, state, ownerInfo);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("PlayerPlaced", playerPlaced);
        tag.putInt("Countdown", countdown);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        countdown = tag.contains("Countdown") ? tag.getInt("Countdown") : -1;
    }
}
