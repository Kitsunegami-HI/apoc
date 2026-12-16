package dev.apoc.facility.commercial;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.HorizontalPropBlock;
import dev.apoc.facility.military.PowerStateBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Powered commercial prop (refrigerated display cooler, vending machine) carrying a {@link ContainerShellBlockEntity}
 * so loot marks persist across intact and power-failed ruined states.
 */
public class LitContainerPropBlock extends PowerStateBlock implements EntityBlock {
    public static final MapCodec<LitContainerPropBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            HorizontalPropBlock.ShapePreset.CODEC.fieldOf("preset").forGetter(b -> b.preset),
            Codec.BOOL.optionalFieldOf("wall_placed", false).forGetter(b -> b.wallPlaced),
            Codec.BOOL.optionalFieldOf("default_on", true).forGetter(b -> b.defaultOn),
            propertiesCodec()
    ).apply(i, LitContainerPropBlock::new));

    private final HorizontalPropBlock.ShapePreset preset;
    private final boolean wallPlaced;
    private final boolean defaultOn;

    public LitContainerPropBlock(
            HorizontalPropBlock.ShapePreset preset, boolean wallPlaced, boolean defaultOn, Properties properties) {
        super(preset, wallPlaced, defaultOn, properties);
        this.preset = preset;
        this.wallPlaced = wallPlaced;
        this.defaultOn = defaultOn;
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
