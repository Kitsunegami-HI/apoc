package dev.apoc.facility.commercial;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.TallPowerBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * A shop's machine two blocks high (display cooler, vending machine), its halves lit, dark or broken together. The lower
 * one is the container others mods search, and has the {@link ContainerShellBlockEntity} that keeps loot marks through a
 * building's ruin; the data joins the upper one to it.
 */
public class TallMachineBlock extends TallPowerBlock implements EntityBlock {
    public static final MapCodec<TallMachineBlock> CODEC = simpleCodec(TallMachineBlock::new);

    public TallMachineBlock(Properties properties) {
        super(HorizontalPropBlock.ShapePreset.LOCKER, true, properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new ContainerShellBlockEntity(pos, state) : null;
    }
}
