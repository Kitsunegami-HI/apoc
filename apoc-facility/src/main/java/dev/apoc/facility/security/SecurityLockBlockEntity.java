package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Holds the {@link AccessLock} (accepted key/keycard track, facility ID, categories, auto-close delay) and optional
 * explicit target door position for a {@link SecurityDoorBlock}, {@link SecurityShutterTopBlock}, or
 * {@link KeycardReaderBlock}.
 */
public class SecurityLockBlockEntity extends BlockEntity {
    private AccessLock lock;
    private @Nullable BlockPos linkedDoor;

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

    public @Nullable BlockPos linkedDoor() {
        return linkedDoor;
    }

    public void setLinkedDoor(@Nullable BlockPos linkedDoor) {
        this.linkedDoor = linkedDoor;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        AccessLock.CODEC.encodeStart(NbtOps.INSTANCE, lock).result().ifPresent(nbt -> tag.put("lock", nbt));
        if (linkedDoor != null) {
            BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, linkedDoor).result().ifPresent(nbt -> tag.put("linked_door", nbt));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("lock")) {
            AccessLock.CODEC.parse(NbtOps.INSTANCE, tag.get("lock")).result().ifPresent(l -> this.lock = l);
        }
        if (tag.contains("linked_door")) {
            Optional<BlockPos> parsed = BlockPos.CODEC.parse(NbtOps.INSTANCE, tag.get("linked_door")).result();
            this.linkedDoor = parsed.orElse(null);
        } else {
            this.linkedDoor = null;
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
