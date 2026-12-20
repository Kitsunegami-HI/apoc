package dev.apoc.facility.coastal;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * Abandoned yellow industrial forklift wreck, 2 cells wide, 2 high and 3 long (12 cells):
 * front steel forks & mast, overhead operator cage, and rear counterweight.
 */
public final class ForkliftWreckBlock extends WreckVehicleBlock {
    public static final MapCodec<ForkliftWreckBlock> CODEC = simpleCodec(ForkliftWreckBlock::new);
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 11);
    private static final List<AABB> BODY = List.of(
            new AABB(6, 0, 0, 26, 3, 16),
            new AABB(2, 0, 16, 30, 31, 47));

    public ForkliftWreckBlock(Properties properties) {
        super(2, 2, 3, BODY, properties);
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
