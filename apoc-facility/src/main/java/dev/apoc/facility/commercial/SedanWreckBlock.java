package dev.apoc.facility.commercial;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import java.util.List;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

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

    /** Its coats, by where it stands. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : Look.PAINT.at(context.getClickedPos(), state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(Look.PAINT.property());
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
