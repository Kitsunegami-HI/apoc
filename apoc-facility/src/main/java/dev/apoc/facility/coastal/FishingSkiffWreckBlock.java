package dev.apoc.facility.coastal;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * Small weathered coastal fishing skiff wreck, 2 cells wide, 2 high and 4 long (16 cells):
 * wooden plank hull, bow gunwale, rowing benches, and stern outboard motor.
 */
public final class FishingSkiffWreckBlock extends WreckVehicleBlock {
    public static final MapCodec<FishingSkiffWreckBlock> CODEC = simpleCodec(FishingSkiffWreckBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 15);
    private static final List<AABB> BODY = List.of(
            new AABB(4, 0, 2, 28, 17, 18),
            new AABB(2, 0, 18, 30, 16, 55),
            new AABB(2, 0, 55, 30, 23, 63.5));

    public FishingSkiffWreckBlock(Properties properties) {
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
