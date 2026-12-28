package dev.apoc.ark.cabin;

import com.mojang.serialization.MapCodec;
import dev.apoc.ark.block.ArkBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Only the central plinth has a block entity. No tickers, item containers or per-frame packets. */
public final class WorkshopDrive extends Block implements EntityBlock {
    private static final MapCodec<WorkshopDrive> CODEC = simpleCodec(WorkshopDrive::new);
    public static final BooleanProperty AMMO = BooleanProperty.create("ammo");

    public WorkshopDrive(Properties properties) { super(properties); }

    @Override protected MapCodec<WorkshopDrive> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AMMO); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Motor(pos, state); }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return WorkshopUnit.useCell(state.getValue(AMMO) ? 19 : 31, level, pos, player);
    }

    /** Phase is measured in 1/240 turns. Integrate the old speed before switching, even when stopping. */
    public static final class Motor extends BlockEntity {
        private long start;
        private int phase, rate;

        public Motor(BlockPos pos, BlockState state) {
            super(ArkBlocks.WORKSHOP_MOTOR.get(), pos, state);
        }

        public int rate() { return rate; }

        public float cycle(float partial) {
            long ticks = level == null ? 0 : Math.max(0L, level.getGameTime() - start);
            return ((phase + ticks * rate) % 240 + partial * rate) % 240 / 240f;
        }

        void drive(int flags) {
            int jobs = Integer.bitCount(flags & 7);
            int next = jobs == 0 ? 0 : 3 + jobs + ((flags & 8) != 0 ? 2 : 0);
            if (rate == next || level == null) return;
            phase = Math.round(cycle(0) * 240);
            start = level.getGameTime();
            rate = next;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            // Restart only after the server has checked the owner, structure, recipes and stock.
            tag.putInt("phase", Math.round(cycle(0) * 240));
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            phase = tag.getInt("phase");
            start = tag.getLong("start");
            rate = tag.getInt("rate");
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            CompoundTag state = new CompoundTag();
            state.putInt("phase", phase);
            state.putLong("start", start);
            state.putInt("rate", rate);
            return state;
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }
}
