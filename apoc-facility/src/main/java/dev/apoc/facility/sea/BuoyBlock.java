package dev.apoc.facility.sea;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.military.PowerState;
import net.minecraft.world.level.block.state.BlockState;

/** A buoy with a lamp, that is on, off or broken. It has one lamp, not four: that is in the lowest-numbered of the cells round the top of its tower. */
public class BuoyBlock extends BigBlock {
    private static final int LAMP = 4, LIGHT = 12;

    public BuoyBlock(String id, int width, int height, int depth, Properties properties) {
        super(id, width, height, depth, SeaLooks.BUOY, properties.lightLevel(BuoyBlock::light));
    }

    private static int light(BlockState state) {
        return state.getValue(PowerState.STATE) == PowerState.ON && state.getValue(((BuoyBlock) state.getBlock()).part()) == LAMP ? LIGHT : 0;
    }
}
