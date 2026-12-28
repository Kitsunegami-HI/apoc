package dev.apoc.ark.battery;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Breech, ejector and rammer are driven by the same server clock, including for a late observer. */
public final class MachineEntity extends BlockEntity {
    public static final int CYCLE = 96;
    private long fired = -CYCLE;

    public MachineEntity(BlockPos pos, BlockState state) {
        super(Machinery.MACHINE.get(), pos, state);
    }

    public int elapsed() {
        return level == null ? CYCLE : (int) Math.clamp(level.getGameTime() - fired, 0L, CYCLE);
    }

    static void cycle(ServerLevel level, BlockPos pos, MachineEntity gun) {
        switch (gun.elapsed()) {
            case 9 -> level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.4f, .68f);
            case 28 -> level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 1, .7f);
            case 40 -> level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.3f, .7f);
            case 76 -> level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.3f, .75f);
            case 94 -> level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.4f, .8f);
        }
    }

    void fire() {
        fired = level.getGameTime();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("LastShot", fired);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fired = tag.contains("LastShot") ? tag.getLong("LastShot") : -CYCLE;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
