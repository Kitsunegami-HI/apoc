package dev.apoc.facility.interior;

import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.Look;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/** A tank wagon: the ladder up either flank is one, and leads to the walkway on its top. */
public class TankWagonBlock extends BigContainerBlock {
    private static final int MAIN = 31;
    /** How far back the ladders are, in cells from the wagon's front. */
    private static final int LADDERS = 3;

    public TankWagonBlock(String id, int width, int height, int depth, Properties properties) {
        super(id, width, height, depth, MAIN, Look.VARIANT3, properties);
    }

    /** In the cells the ladders are in, the outer ones of the wagon's middle: nobody climbs a bare barrel. */
    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        int part = state.getValue(part());
        return part / 9 == LADDERS && part % 3 != 1;
    }
}
