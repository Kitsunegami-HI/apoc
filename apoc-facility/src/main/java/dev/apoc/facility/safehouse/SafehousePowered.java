package dev.apoc.facility.safehouse;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** A block that runs off a safehouse's generator: {@link SafehousePower} tells it when one near it starts or falls. */
public interface SafehousePowered {
    /** There is power at {@code pos} now, or there is none; it may know already. */
    void power(ServerLevel level, BlockPos pos, BlockState state, boolean on);
}
