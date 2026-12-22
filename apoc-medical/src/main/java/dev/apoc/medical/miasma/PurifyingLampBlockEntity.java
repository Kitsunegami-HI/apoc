package dev.apoc.medical.miasma;

import dev.apoc.medical.drug.MedicalItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** What a {@link PurifyingLampBlock} has left to burn. In the hand it is the item's durability. */
public class PurifyingLampBlockEntity extends BlockEntity {
    private static final String LEFT = "left";
    /** In seconds. */
    private int left;

    public PurifyingLampBlockEntity(BlockPos pos, BlockState state) {
        super(MedicalItems.PURIFYING_LAMP_ENTITY.get(), pos, state);
    }

    public int left() {
        return left;
    }

    public void fill(int seconds) {
        left = Mth.clamp(left + seconds, 0, PurifyingLampBlock.FULL);
        setChanged();
    }

    static void tick(Level level, BlockPos pos, BlockState state, PurifyingLampBlockEntity lamp) {
        if ((level.getGameTime() + pos.asLong()) % 20 != 0) return;
        lamp.fill(-1);
        if (lamp.left == 0) PurifyingLampBlock.light(level, pos, state, false);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        PurifyingLamps.add(this);
    }

    /** Gone, or its chunk is. */
    @Override
    public void setRemoved() {
        PurifyingLamps.remove(this);
        super.setRemoved();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        left = tag.getInt(LEFT);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(LEFT, left);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        left = Mth.clamp(PurifyingLampBlock.FULL - input.getOrDefault(DataComponents.DAMAGE, 0), 0, PurifyingLampBlock.FULL);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(DataComponents.DAMAGE, PurifyingLampBlock.FULL - left);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove(LEFT);
    }
}
