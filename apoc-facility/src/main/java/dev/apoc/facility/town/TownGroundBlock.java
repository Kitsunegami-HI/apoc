package dev.apoc.facility.town;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.util.TriState;

/**
 * Ground of a town's yards and lots and of the country round it. It is {@code #minecraft:dirt}: what people plant stands on it
 * as on any earth, unless it is {@code barren}. But it is there before the country grows over, and what the biome strews and
 * plants then is bright green and looks it: none of that comes up here.
 */
public class TownGroundBlock extends Block {
    /** What a hoe and a shovel take it for; null if they do nothing to it. */
    private final @Nullable Block worked;
    private final boolean barren;

    public TownGroundBlock(Properties properties, @Nullable Block worked, boolean barren) {
        super(properties);
        this.worked = worked;
        this.barren = barren;
    }

    @Override
    public TriState canSustainPlant(BlockState state, BlockGetter level, BlockPos soil, Direction facing, BlockState plant) {
        return barren || level instanceof WorldGenRegion ? TriState.FALSE : TriState.DEFAULT;
    }

    /** A hoe makes farmland of it, a shovel a path, as of vanilla's. */
    @Override
    public @Nullable BlockState getToolModifiedState(BlockState state, UseOnContext context, ItemAbility ability, boolean simulate) {
        if (worked != null && (ability == ItemAbilities.HOE_TILL || ability == ItemAbilities.SHOVEL_FLATTEN)) {
            return worked.getToolModifiedState(worked.defaultBlockState(), context, ability, simulate);
        }
        return super.getToolModifiedState(state, context, ability, simulate);
    }
}
