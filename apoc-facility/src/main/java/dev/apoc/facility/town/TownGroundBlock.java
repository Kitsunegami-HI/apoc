package dev.apoc.facility.town;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.TriState;

/**
 * Ground of a town's yards and lots. It is {@code #minecraft:dirt}: what people plant stands on it as on any earth. But the
 * towns are there before the country round them grows over, and what the biome strews and plants then is bright green and
 * looks it: none of that comes up here.
 */
public class TownGroundBlock extends Block {
    public TownGroundBlock(Properties properties) {
        super(properties);
    }

    @Override
    public TriState canSustainPlant(BlockState state, BlockGetter level, BlockPos soil, Direction facing, BlockState plant) {
        return level instanceof WorldGenRegion ? TriState.FALSE : TriState.DEFAULT;
    }
}
