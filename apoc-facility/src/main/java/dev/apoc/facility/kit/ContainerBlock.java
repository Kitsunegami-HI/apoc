package dev.apoc.facility.kit;

import dev.apoc.facility.military.ContainerShellBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A {@link PropBlock} other mods search, by their data: it has the {@link ContainerShellBlockEntity} they keep things on. */
public class ContainerBlock extends PropBlock implements EntityBlock {
    public ContainerBlock(String id, boolean onWall, @Nullable Look<?> look, Properties properties) {
        super(id, onWall, look, properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ContainerShellBlockEntity(pos, state);
    }
}
