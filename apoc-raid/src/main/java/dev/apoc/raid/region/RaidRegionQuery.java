package dev.apoc.raid.region;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.sortie.RiskZones;
import dev.apoc.raid.surge.Surges;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * raid's {@link RegionQuery}: the region a place is in ({@link Regions#info}), the disasters on there ({@link Disasters#at}),
 * whether sorties happen there ({@link RiskZones}) and where the surge clock stands ({@link Surges#cycle}).
 */
public final class RaidRegionQuery implements RegionQuery {
    public static final RaidRegionQuery INSTANCE = new RaidRegionQuery();

    private RaidRegionQuery() {}

    @Override
    public Info at(ServerLevel level, BlockPos pos) {
        return Regions.info(level, pos);
    }

    /** By the surge clock, where there are regions. That one region has been made new meanwhile, for standing empty or by a disaster's end, does not move it. */
    @Override
    public Optional<Cycle> cycle(ServerLevel level, BlockPos pos) {
        return Regions.tracks(level) ? Surges.cycle(level.getServer()) : Optional.empty();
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
