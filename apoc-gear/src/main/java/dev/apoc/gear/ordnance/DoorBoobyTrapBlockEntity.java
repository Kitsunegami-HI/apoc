package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Block entity for {@link DoorBoobyTrapBlock}: holds one mounted grenade and triggers when its door opens or breaks. */
public class DoorBoobyTrapBlockEntity extends BlockEntity {
    private ItemStack payload = ItemStack.EMPTY;
    private @Nullable UUID owner;
    private boolean playerPlaced;
    private boolean watchedDoorOpen;
    private boolean triggered;

    public DoorBoobyTrapBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.DOOR_BOOBY_TRAP_BE.get(), pos, state);
    }

    public ItemStack payload() {
        return payload;
    }

    public boolean isLoaded() {
        return !payload.isEmpty() && !triggered;
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        return new OrdnanceBlast.OrdnanceOwner(owner, playerPlaced);
    }

    public void setPayload(ItemStack stack, OrdnanceBlast.OrdnanceOwner ownerInfo, boolean doorOpen) {
        this.payload = stack.copyWithCount(1);
        this.owner = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        this.watchedDoorOpen = doorOpen;
        this.triggered = false;
        sync();
    }

    public ItemStack clearPayload() {
        ItemStack taken = payload;
        payload = ItemStack.EMPTY;
        watchedDoorOpen = false;
        sync();
        return taken;
    }

    public boolean watchedDoorOpen() {
        return watchedDoorOpen;
    }

    public void setWatchedDoorOpen(boolean open) {
        this.watchedDoorOpen = open;
        setChanged();
    }

    public boolean isTriggered() {
        return triggered;
    }

    public void markTriggered() {
        this.triggered = true;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    /** Pulls the pin on the mounted throwable in place with a short doorway fuse. */
    public void trigger(ServerLevel serverLevel) {
        if (triggered || payload.isEmpty()) return;
        triggered = true;
        ItemStack mounted = payload.copyWithCount(1);
        payload = ItemStack.EMPTY;
        sync();

        OrdnanceSpec spec = OrdnanceSpec.fromStack(mounted);
        ThrownOrdnanceEntity proj = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), serverLevel);
        proj.setItem(mounted);
        proj.setOwnerInfo(ownerInfo());
        proj.setFromTrap(true);
        proj.setFuse(Math.max(2, Math.min(6, spec.trapFuseTicks)));
        proj.setPos(worldPosition.getX() + 0.5, worldPosition.getY() + 0.45, worldPosition.getZ() + 0.5);
        serverLevel.addFreshEntity(proj);
        serverLevel.playSound(null, worldPosition, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 1.0F, 1.7F);
        if (serverLevel.getBlockState(worldPosition).getBlock() instanceof DoorBoobyTrapBlock) {
            serverLevel.setBlock(worldPosition,
                    serverLevel.getBlockState(worldPosition).setValue(DoorBoobyTrapBlock.LOADED, false),
                    Block.UPDATE_ALL);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DoorBoobyTrapBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !be.isLoaded()) return;
        BlockPos doorPos = pos.relative(state.getValue(DoorBoobyTrapBlock.FACING).getOpposite());
        BlockState doorState = serverLevel.getBlockState(doorPos);
        if (!(doorState.getBlock() instanceof DoorBlock) && !(doorState.getBlock() instanceof TrapDoorBlock)) {
            be.trigger(serverLevel);
            return;
        }
        boolean open = DoorBoobyTrapBlock.isDoorOpen(doorState);
        if (open && !be.watchedDoorOpen) {
            be.trigger(serverLevel);
        } else if (open != be.watchedDoorOpen) {
            be.setWatchedDoorOpen(open);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!payload.isEmpty()) tag.put("Payload", payload.save(registries));
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("PlayerPlaced", playerPlaced);
        tag.putBoolean("WatchedDoorOpen", watchedDoorOpen);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        payload = tag.contains("Payload") ? ItemStack.parseOptional(registries, tag.getCompound("Payload")) : ItemStack.EMPTY;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        watchedDoorOpen = tag.getBoolean("WatchedDoorOpen");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        // Never an empty tag: a client does not read one, and would go on showing the grenade that is gone.
        tag.putBoolean("Loaded", !payload.isEmpty());
        if (!payload.isEmpty()) tag.put("Payload", payload.save(registries));
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
