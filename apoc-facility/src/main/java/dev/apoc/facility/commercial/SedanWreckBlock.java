package dev.apoc.facility.commercial;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * Abandoned civilian sedan wreck, 2 cells wide, 2 high and 4 long (16 cells): hood, cabin, and rear trunk down to the ground.
 */
public final class SedanWreckBlock extends WreckVehicleBlock {
    public static final MapCodec<SedanWreckBlock> CODEC = simpleCodec(SedanWreckBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 15);
    private static final List<AABB> BODY = List.of(
            new AABB(1, 0, 0, 31, 15, 18),
            new AABB(1, 0, 18, 31, 26, 48),
            new AABB(1, 0, 48, 31, 16, 64));

    public SedanWreckBlock(Properties properties) {
        super(2, 2, 4, BODY, properties);
    }

    @Override
    protected IntegerProperty part() {
        return PART;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }
}
