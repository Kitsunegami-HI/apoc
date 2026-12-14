package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity for {@link TripwireTrapBlock}: holds one mounted {@code #apoc_gear:throwables} item and arming grace. */
public class TripwireTrapBlockEntity extends BlockEntity {
    private ItemStack payload = ItemStack.EMPTY;
    private @Nullable UUID owner;
    private int graceTicks;
    private boolean sprung;

    public TripwireTrapBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.TRIPWIRE_TRAP_BE.get(), pos, state);
    }

    public ItemStack payload() {
        return payload;
    }

    public @Nullable UUID owner() {
        return owner;
    }

    public boolean isInGrace() {
        return graceTicks > 0;
    }

    public boolean isSprung() {
        return sprung;
    }

    public void markSprung() {
        this.sprung = true;
    }

    public void setPayload(ItemStack stack, @Nullable UUID owner, int graceTicks) {
        this.payload = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        this.owner = stack.isEmpty() ? null : owner;
        this.graceTicks = stack.isEmpty() ? 0 : graceTicks;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            boolean loaded = !this.payload.isEmpty();
            if (state.hasProperty(TripwireTrapBlock.LOADED) && state.getValue(TripwireTrapBlock.LOADED) != loaded) {
                level.setBlock(worldPosition, state.setValue(TripwireTrapBlock.LOADED, loaded), 3);
            } else {
                level.sendBlockUpdated(worldPosition, state, state, 3);
            }
        }
    }

    public ItemStack clearPayload() {
        ItemStack out = this.payload;
        setPayload(ItemStack.EMPTY, null, 0);
        return out;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TripwireTrapBlockEntity be) {
        if (level instanceof ServerLevel && be.graceTicks > 0) {
            be.graceTicks--;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!payload.isEmpty()) tag.put("Payload", payload.save(registries));
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("GraceTicks", graceTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        payload = tag.contains("Payload") ? ItemStack.parseOptional(registries, tag.getCompound("Payload")) : ItemStack.EMPTY;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        graceTicks = tag.getInt("GraceTicks");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
