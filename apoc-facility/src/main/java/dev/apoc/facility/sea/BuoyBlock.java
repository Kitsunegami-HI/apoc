package dev.apoc.facility.sea;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.military.PowerState;
import net.minecraft.world.level.block.state.BlockState;

/** A buoy with a lamp, that is on, off or broken. The lamp stands where the four topmost cells meet; it is the lowest-numbered of them that shines. */
public class BuoyBlock extends BigBlock {
    public static final int LIGHT = 12;
    private static final int LAMP = 4;

    public BuoyBlock(String id, int width, int height, int depth, Properties properties) {
        super(id, width, height, depth, SeaLooks.BUOY, properties.lightLevel(BuoyBlock::light));
    }

    private static int light(BlockState state) {
        return state.getValue(PowerState.STATE) == PowerState.ON && part(state) == LAMP ? LIGHT : 0;
    }

    /** Whether it is one of the cells round a lamp that is on. */
    public static boolean isRoundTheLamp(BlockState state) {
        return state.getValue(PowerState.STATE) == PowerState.ON && part(state) / 2 % 3 == 2;
    }

    private static int part(BlockState state) {
        return state.getValue(((BuoyBlock) state.getBlock()).part());
    }
}
