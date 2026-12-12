package dev.apoc.facility.military;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The block entity of a container prop ({@link ContainerPropBlock}, the stocked industrial shelf). It holds nothing of its
 * own: it is there so other mods can keep things on these blocks (apoc-raid's loot marks, as the data component
 * {@code apoc_raid:loot}), which its NBT ({@code components}), structure templates and {@code /clone} carry. The client
 * learns what it keeps, so a creative pick-block with ctrl takes it along.
 */
public class ContainerShellBlockEntity extends BlockEntity {
    public ContainerShellBlockEntity(BlockPos pos, BlockState state) {
        super(MilitaryBlocks.CONTAINER_ENTITY.get(), pos, state);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
