package dev.apoc.facility.kit;

import dev.apoc.facility.military.ContainerShellBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A {@link BigBlock} other mods search, by their data, as one container: that is its cell {@code main}, which alone has the
 * {@link ContainerShellBlockEntity} they keep things on. Their data may join the cells beside that one to it; a use of any
 * other is passed on to it here.
 */
public class BigContainerBlock extends BigBlock implements EntityBlock {
    private final int main;

    public BigContainerBlock(String id, int width, int height, int depth, int main, @Nullable Look<?> look, Properties properties) {
        super(id, width, height, depth, look, properties);
        this.main = main;
        if (!has(main)) throw new IllegalStateException(id + " has its container in cell " + main + ", which it has not");
    }

    /** The cell that is the container. */
    public int main() {
        return main;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(part()) == main ? new ContainerShellBlockEntity(pos, state) : null;
    }

    /** With an empty hand, whatever is in it: where that cell has no use either, it is this one the item is used on. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos to = cell(origin(pos, state), state.getValue(FACING), main);
        if (to.equals(pos) || !(player instanceof ServerPlayer user) || !level.isLoaded(to) || !level.mayInteract(user, to)
                || !level.getBlockState(to).is(this)) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        return user.gameMode.useItemOn(user, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(hit.getLocation(), hit.getDirection(), to, hit.isInside()));
    }
}
