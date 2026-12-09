package dev.apoc.raid.extraction;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.RaidConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

/**
 * The extraction points scattered over the surface (decided item 28). Nothing is placed in the world: each region of a
 * risk dimension has its points worked out when asked for, the same every time, from the world seed and the region
 * (how many, and what they want, by {@link ExtractionDensity}); a point's height is the surface's when someone comes.
 * The points keep a margin from the region's edges, so a circle lies in one region.
 */
public final class ScatteredPoints {
    /** Blocks between a region's edge and its points. */
    public static final int MARGIN = 24;

    private record Key(GlobalPos region, ExtractionDensity density) {}

    private static final Map<Key, List<ExtractionPoint>> CACHE = new ConcurrentHashMap<>();

    private ScatteredPoints() {}

    /** Drops what was worked out (the data changed). */
    static void forget() {
        CACHE.clear();
    }

    /** The scattered points of {@code region} in {@code level}; none outside the risk dimensions. */
    public static List<ExtractionPoint> in(ServerLevel level, RegionPos region) {
        if (!RaidConfig.sortieEnabled() || !RaidConfig.riskDimensions().contains(level.dimension().location())) return List.of();
        ExtractionDensity density = ExtractionDensity.forRegion(RegionQuery.get().at(level, region.center(level.getSeaLevel())).regionType());
        GlobalPos key = GlobalPos.of(level.dimension(), new BlockPos(region.x(), 0, region.z()));
        return CACHE.computeIfAbsent(new Key(key, density), k -> scatter(level, region, density));
    }

    private static List<ExtractionPoint> scatter(ServerLevel level, RegionPos region, ExtractionDensity density) {
        long seed = level.getSeed() ^ level.dimension().location().hashCode() * 0x9E3779B97F4A7C15L ^ region.asLong() * 0xC2B2AE3D27D4EB4FL;
        RandomSource random = RandomSource.create(seed);
        int side = RegionPos.sizeBlocks();
        int span = Math.max(1, side - 2 * MARGIN);
        List<ExtractionPoint> out = new ArrayList<>(density.points());
        for (int i = 0; i < density.points(); i++) {
            int x = region.minBlockX() + MARGIN + random.nextInt(span);
            int z = region.minBlockZ() + MARGIN + random.nextInt(span);
            double r = random.nextDouble();
            Requirement requires = r < density.keyShare() ? Requirement.KEY
                    : r < density.keyShare() + density.intelShare() ? Requirement.INTEL : Requirement.NONE;
            out.add(new ExtractionPoint(GlobalPos.of(level.dimension(), new BlockPos(x, 0, z)), ExtractionPoint.Kind.SCATTERED,
                    density.radius(), requires));
        }
        return List.copyOf(out);
    }
}
