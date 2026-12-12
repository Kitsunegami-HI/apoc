package dev.apoc.facility.medical;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.military.HorizontalPropBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;

/**
 * Walk-through medical and quarantine prop (ward privacy curtains, decon shower arch, strip curtains) constructed with
 * {@code .noCollission().noOcclusion()} so entities pass unobstructed while keeping a directional interaction outline.
 */
public class PassThroughPropBlock extends HorizontalPropBlock {
    public static final MapCodec<PassThroughPropBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ShapePreset.CODEC.fieldOf("preset").forGetter(HorizontalPropBlock::preset),
            Codec.BOOL.optionalFieldOf("wall_placed", false).forGetter(b -> b.wallPlaced),
            propertiesCodec()
    ).apply(i, PassThroughPropBlock::new));

    private final boolean wallPlaced;

    public PassThroughPropBlock(ShapePreset preset, Properties properties) {
        this(preset, false, properties);
    }

    public PassThroughPropBlock(ShapePreset preset, boolean wallPlaced, Properties properties) {
        super(preset, wallPlaced, properties);
        this.wallPlaced = wallPlaced;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return true;
    }
}
