package dev.apoc.raid.sortie;

import dev.apoc.raid.RaidConfig;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Where sorties happen: the config's risk dimensions, from {@code riskMinDistance} blocks off the world spawn outwards
 * (0: the whole dimension). Nothing is a risk zone while the extraction layer is off. A region's safe zone does not end a
 * sortie: it is a place inside the risk zone.
 */
public final class RiskZones {
    private RiskZones() {}

    public static boolean contains(ServerLevel level, BlockPos pos) {
        return RaidConfig.sortieEnabled()
                && contains(level.dimension().location(), pos, level.getSharedSpawnPos(), RaidConfig.riskDimensions(), RaidConfig.riskMinDistance());
    }

    public static boolean contains(ResourceLocation dimension, BlockPos pos, BlockPos spawn, List<ResourceLocation> dimensions, double minDistance) {
        return dimensions.contains(dimension) && (minDistance <= 0 || distance(pos, spawn) >= minDistance);
    }

    /** Whether {@code pos}, not in a risk zone, is at most {@code reach} blocks from the edge of one. */
    public static boolean justOutside(ServerLevel level, BlockPos pos, double reach) {
        return RaidConfig.sortieEnabled() && RaidConfig.riskDimensions().contains(level.dimension().location())
                && distance(pos, level.getSharedSpawnPos()) >= RaidConfig.riskMinDistance() - reach;
    }

    private static double distance(BlockPos pos, BlockPos spawn) {
        return Math.hypot(pos.getX() - spawn.getX(), pos.getZ() - spawn.getZ());
    }
}
