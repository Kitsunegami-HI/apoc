package dev.apoc.facility.interior;

import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.military.SandbagBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Sacks of rice, stacked as {@link SandbagBlock} is: the first goes down on the ground, each other one on top of it, three to a block. */
public class RiceSackBlock extends PropBlock {
    public RiceSackBlock(String id, Properties properties) {
        super(id, false, Look.SACKS, properties);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return SandbagBlock.addCourse(stack, state, level, pos, player);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(SandbagBlock.LAYERS, 1);
    }
}
