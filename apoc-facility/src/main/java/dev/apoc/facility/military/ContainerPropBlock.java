package dev.apoc.facility.military;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A prop that is a container to other mods (apoc-raid searches it, by its data): a {@link HorizontalPropBlock} with a
 * {@link ContainerShellBlockEntity}, which holds nothing of its own, so that what they keep on such a block (raid's loot
 * marks, a data component) has somewhere to be, in the world and in structure templates.
 */
public class ContainerPropBlock extends HorizontalPropBlock implements EntityBlock {
    public static final MapCodec<ContainerPropBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ShapePreset.CODEC.fieldOf("preset").forGetter(ContainerPropBlock::preset),
            propertiesCodec()
    ).apply(i, ContainerPropBlock::new));

    public ContainerPropBlock(ShapePreset preset, Properties properties) {
        super(preset, properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ContainerShellBlockEntity(pos, state);
    }
}
