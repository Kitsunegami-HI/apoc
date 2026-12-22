package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.Optional;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/** A building for facility's GameTests, as apoc-raid would tell of it: one block, whose time is told in a region far off. */
final class StandInBuilding {
    private static final BlockPos HOME = new BlockPos(20_000, 0, 20_000);
    private static @Nullable BlockPos at;

    static {
        BuildingQuery.add((level, pos) -> pos.equals(at) ? Optional.of(new BuildingQuery.Building(ApocFacility.id("gametest"), HOME, HOME.asLong(), false)) : Optional.empty());
    }

    private StandInBuilding() {}

    /** It is the block at {@code pos}; null: there is none. */
    static void at(@Nullable BlockPos pos) {
        at = pos;
    }

    /** Regions in epoch {@code home} where its time is told, and in {@code elsewhere} everywhere else. */
    static RegionQuery regions(LongSupplier home, LongSupplier elsewhere) {
        return (level, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, (pos.equals(HOME) ? home : elsewhere).getAsLong());
    }
}
