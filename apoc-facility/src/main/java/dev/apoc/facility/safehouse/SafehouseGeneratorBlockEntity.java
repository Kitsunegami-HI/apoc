package dev.apoc.facility.safehouse;

import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.PowerState;
import dev.apoc.lib.event.SafehouseEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;

/** How battered a safehouse generator is. */
public class SafehouseGeneratorBlockEntity extends BlockEntity {
    /** What it has taken since it was last whole; it breaks when this comes to its durability. */
    private float damage;

    public SafehouseGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityBlocks.SAFEHOUSE_GENERATOR_ENTITY.get(), pos, state);
    }

    /** Takes {@code amount} of damage, and breaks if that is the last of it; false if it is broken already. */
    boolean hit(ServerLevel level, float amount, @Nullable Entity by) {
        BlockState state = getBlockState();
        PowerState was = state.getValue(PowerState.STATE);
        if (was == PowerState.BROKEN) return false;
        damage += amount;
        setChanged();
        if (damage < FacilityConfig.safehouseGeneratorDurability()) {
            level.playSound(null, worldPosition, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.BLOCKS, 1, 0.9f);
            return true;
        }
        damage = 0; // whole again once it is repaired
        level.setBlock(worldPosition, state.setValue(PowerState.STATE, PowerState.BROKEN), Block.UPDATE_ALL);
        level.playSound(null, worldPosition, SoundEvents.ANVIL_DESTROY, SoundSource.BLOCKS, 2, 0.6f);
        if (was == PowerState.ON) NeoForge.EVENT_BUS.post(new SafehouseEvent.Fallen(level, Safehouses.safehouse(worldPosition), by));
        return true;
    }

    /** For a generator that came with the chunk (a structure's, or one the list missed). */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) Safehouses.note(server, worldPosition, getBlockState().getValue(PowerState.STATE) == PowerState.ON);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("damage", damage);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        damage = tag.getFloat("damage");
    }
}
