package dev.apoc.raid.region;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.disaster.Disasters;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** raid's {@link RegionQuery}: the region a place is in ({@link Regions#info}) and the disasters on there ({@link Disasters#at}). */
public final class RaidRegionQuery implements RegionQuery {
    public static final RaidRegionQuery INSTANCE = new RaidRegionQuery();

    private RaidRegionQuery() {}

    @Override
    public Info at(ServerLevel level, BlockPos pos) {
        return Regions.info(level, pos);
    }

    @Override
    public List<ActiveDisaster> disasters(ServerLevel level, BlockPos pos) {
        return Disasters.at(level, pos);
    }
}
