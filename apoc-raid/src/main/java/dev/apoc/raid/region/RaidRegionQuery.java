package dev.apoc.raid.region;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.sortie.RiskZones;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * raid's {@link RegionQuery}: the region a place is in ({@link Regions#info}), the disasters on there ({@link Disasters#at}) and
 * whether sorties happen there ({@link RiskZones}).
 */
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

    @Override
    public boolean risk(ServerLevel level, BlockPos pos) {
        return RiskZones.contains(level, pos);
    }
}
