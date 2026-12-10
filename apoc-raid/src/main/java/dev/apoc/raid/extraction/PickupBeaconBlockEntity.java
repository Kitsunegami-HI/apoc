package dev.apoc.raid.extraction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Tells {@link PickupBeacons} of a beacon that came with its chunk (a building's). It keeps nothing. */
public class PickupBeaconBlockEntity extends BlockEntity {
    public PickupBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(Extractions.PICKUP_BEACON_ENTITY.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) PickupBeacons.of(server).put(worldPosition, getBlockState().getValue(PickupBeaconBlock.SAFEHOUSE));
    }
}
