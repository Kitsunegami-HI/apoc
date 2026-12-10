package dev.apoc.facility.security;

import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The {@link AccessLock} of a security door (its lower half), a shutter housing or a keycard reader. */
public class SecurityLockBlockEntity extends BlockEntity {
    private AccessLock lock;

    public SecurityLockBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityBlocks.LOCK_BLOCK_ENTITY.get(), pos, state);
        LockMode defaultMode = LockMode.EITHER;
        if (state.getBlock() instanceof SecurityDoorBlock door) {
            defaultMode = door.defaultLockMode();
        } else if (state.getBlock() instanceof KeycardReaderBlock) {
            defaultMode = LockMode.KEYCARD_ONLY;
        }
        this.lock = AccessLock.unlocked(defaultMode, FacilityConfig.defaultAutoCloseSeconds());
    }

    public AccessLock lock() {
        return lock;
    }

    public void setLock(AccessLock lock) {
        this.lock = lock;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) OpenGates.get(server.getServer()).loaded(server, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        AccessLock.CODEC.encodeStart(NbtOps.INSTANCE, lock).result().ifPresent(nbt -> tag.put("lock", nbt));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("lock")) {
            AccessLock.CODEC.parse(NbtOps.INSTANCE, tag.get("lock")).result().ifPresent(l -> this.lock = l);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
