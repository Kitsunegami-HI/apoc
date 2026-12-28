package dev.apoc.gear.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Persists structural damage on a placed {@link DeployableShieldBlock} so picking it up preserves durability. */
public class DeployableShieldBlockEntity extends BlockEntity {
    private int damageTaken;

    public DeployableShieldBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.DEPLOYABLE_SHIELD_BE.get(), pos, state);
    }

    public int damageTaken() {
        return damageTaken;
    }

    public void setDamageTaken(int value) {
        damageTaken = Math.max(0, Math.min(DeployableShieldBlock.MAX_DURABILITY - 1, value));
        setChanged();
    }

    /** Adds structural wear; returns {@code true} if the cover shattered. */
    public boolean addDamage(int amount) {
        if (amount <= 0) return false;
        damageTaken += amount;
        setChanged();
        return damageTaken >= DeployableShieldBlock.MAX_DURABILITY;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("DamageTaken", damageTaken);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        damageTaken = Math.max(0, tag.getInt("DamageTaken"));
    }
}
