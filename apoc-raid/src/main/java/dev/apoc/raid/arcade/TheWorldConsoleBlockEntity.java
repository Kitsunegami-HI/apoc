package dev.apoc.raid.arcade;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Tickless BlockEntity holding the 288-byte packed pocket MyCraft world on a placed "The World" handheld console. */
public final class TheWorldConsoleBlockEntity extends BlockEntity {
    private PocketWorldData world = new PocketWorldData(new PocketMcGame().pack());

    public TheWorldConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(ArcadeLoot.CONSOLE_BE.get(), pos, state);
    }

    public PocketWorldData world() {
        return world;
    }

    public void setWorld(PocketWorldData data) {
        this.world = data;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putByteArray("world", world.bytes());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("world")) {
            world = new PocketWorldData(tag.getByteArray("world"));
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(ArcadeLoot.POCKET_WORLD.get(), world);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        PocketWorldData data = input.get(ArcadeLoot.POCKET_WORLD.get());
        if (data != null) world = data;
    }
}
