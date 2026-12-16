package dev.apoc.facility.commercial;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * Abandoned logistics delivery box truck, 2 cells wide, 3 high and 5 long (30 cells): short cab and full-height cargo box.
 */
public final class BoxTruckWreckBlock extends WreckVehicleBlock {
    public static final MapCodec<BoxTruckWreckBlock> CODEC = simpleCodec(BoxTruckWreckBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 29);
    private static final List<AABB> BODY = List.of(
            new AABB(1, 0, 0, 31, 20, 14),
            new AABB(1, 0, 14, 31, 36, 30),
            new AABB(0, 0, 30, 32, 46, 80));

    public BoxTruckWreckBlock(Properties properties) {
        super(2, 3, 5, BODY, properties);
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
