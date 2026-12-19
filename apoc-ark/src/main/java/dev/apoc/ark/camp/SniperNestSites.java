package dev.apoc.ark.camp;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.map.TerrainSample;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;

/**
 * Where the moving high-ground sniper nest may stand ({@link SniperNests}). Shares distance, structure-gap, dry-ground,
 * and slope checks with {@link StallSites}, and adds:
 * <ol>
 *   <li>keeping {@value #STALL_GAP} blocks from 千両屋 ({@link ArkState.Stall}), if present in the same dimension;</li>
 *   <li>preferring open snowy or grassy hilly biomes ({@code #apoc_ark:sniper_nest_biomes});</li>
 *   <li>scoring unloaded candidates by elevation and local prominence so ridges and hilltops are tried first;</li>
 *   <li>rejecting hollows and uphill-facing placements under strict rules, and orienting the front firing parapet
 *   ({@link Rotation} of {@link Direction#NORTH}) downhill.</li>
 * </ol>
 */
public final class SniperNestSites {
    public static final int STRUCTURE_GAP = StallSites.STRUCTURE_GAP;
    public static final int STALL_GAP = 96;
    static final int SLOPE = StallSites.SLOPE;
    static final int STEP = 3, STEP_EASED = 5;
    /** Radius in blocks sampled round a site to gauge ridge prominence and downhill line of sight. */
    public static final int LOOKOUT = 12, FAR_LOOKOUT = 24;
    /** Preferred biomes (snowy plains/slopes and grassy plains/hills) tried before falling back. */
    public static final TagKey<Biome> SNIPER_NEST_BIOMES = TagKey.create(Registries.BIOME, ApocArk.id("sniper_nest_biomes"));

    private SniperNestSites() {}

    /**
     * What a sniper nest site must satisfy.
     *
     * @param distance how near its middle may come to the anchor and safehouses
     * @param eased    whether biome, hollow/uphill, steeper slope, and tree checks are relaxed
     */
    public record Rules(int distance, boolean eased) {}

    /** Unloaded check for a candidate site (plus distance from {@code stall} and cached wet-ground rejection). */
    public static Optional<String> far(ServerLevel level, LandingArea area, @Nullable ArkState.Stall stall, StallSites.Site site, Rules rules) {
        Optional<String> common = StallSites.far(level, area, site, new StallSites.Rules(rules.distance(), rules.eased()));
        if (common.isPresent()) return common;
        if (stall != null && stall.dimension().equals(level.dimension())) {
            int stallGap = Math.min(rules.distance(), STALL_GAP);
            long far = (long) stallGap * stallGap;
            int sx = (stall.box().minX() + stall.box().maxX()) / 2;
            int sz = (stall.box().minZ() + stall.box().maxZ()) / 2;
            if (StallSites.flat(site, sx, sz) < far) return Optional.of("stall");
        }
        if (TerrainSummary.sampleAt(level, site.centerX(), site.centerZ()).filter(TerrainSample::wet).isPresent()) {
            return Optional.of("water");
        }
        return Optional.empty();
    }

    /** Loaded-chunk check for biome, structures, dry/flat pad, trees, and high-ground downhill sightline. */
    public static Optional<String> ground(ServerLevel level, StallSites.Site site, Rules rules) {
        if (!rules.eased()) {
            int y = CampGround.ground(level, site.centerX(), site.centerZ()).y();
            if (!level.getBiome(new BlockPos(site.centerX(), y, site.centerZ())).is(SNIPER_NEST_BIOMES)) {
                return Optional.of("biome");
            }
        }
        StallSites.GroundCheck check = StallSites.checkGround(level, site, rules.eased() ? STEP_EASED : STEP, rules.eased());
        if (check.reason().isPresent()) return check.reason();
        if (rules.eased()) return Optional.empty();

        int cx = site.centerX(), cz = site.centerZ();
        int padFloor = check.medianFloor();
        Direction front = site.rotation().rotate(Direction.NORTH);
        long cardinalSum = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int floor = CampGround.ground(level, cx + dir.getStepX() * LOOKOUT, cz + dir.getStepZ() * LOOKOUT).floor();
            if (dir == front && floor > padFloor) return Optional.of("uphill");
            cardinalSum += floor;
        }
        if (4L * padFloor < cardinalSum) return Optional.of("hollow");
        return Optional.empty();
    }

    /**
     * Scores candidate high-ground quality using pre-surveyed {@link TerrainSummary} and generator noise biomes without
     * loading chunks: preferred biomes rank highest, followed by local prominence and elevation.
     */
    public static double terrainScore(ServerLevel level, int x, int z) {
        Optional<TerrainSample> center = TerrainSummary.sampleAt(level, x, z);
        int y = center.map(TerrainSample::height).orElse(level.getSeaLevel());
        boolean match = level.getChunkSource().getGenerator().getBiomeSource()
                .getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                        level.getChunkSource().randomState().sampler())
                .is(SNIPER_NEST_BIOMES);
        double score = match ? 1000.0 : 0.0;
        if (center.isEmpty()) return score;
        if (center.get().wet()) return score - 500.0;
        int sum = 0, count = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int dist : new int[] {LOOKOUT, FAR_LOOKOUT}) {
                Optional<TerrainSample> s = TerrainSummary.sampleAt(level, x + dir.getStepX() * dist, z + dir.getStepZ() * dist);
                if (s.isPresent()) {
                    sum += s.get().height();
                    count++;
                }
            }
        }
        double avgAround = count == 0 ? y : sum / (double) count;
        double prominence = y - avgAround;
        return score + prominence * 3.0 + y * 0.5;
    }

    /**
     * Orders the four horizontal template rotations so the nest's front ({@link Rotation#rotate} of {@code NORTH})
     * faces the lowest surrounding terrain first, breaking ties with {@code random}.
     */
    public static List<Rotation> rotationsDownhill(ServerLevel level, int x, int z, boolean loaded, RandomSource random) {
        record Scored(Rotation rotation, double aheadHeight, int tie) {}
        List<Scored> list = new ArrayList<>(4);
        for (Rotation rotation : Rotation.values()) {
            Direction front = rotation.rotate(Direction.NORTH);
            double near = lookoutFloor(level, x + front.getStepX() * LOOKOUT, z + front.getStepZ() * LOOKOUT, loaded);
            double far = lookoutFloor(level, x + front.getStepX() * FAR_LOOKOUT, z + front.getStepZ() * FAR_LOOKOUT, loaded);
            list.add(new Scored(rotation, near * 0.7 + far * 0.3, random.nextInt()));
        }
        list.sort(Comparator.comparingDouble(Scored::aheadHeight).thenComparingInt(Scored::tie));
        return list.stream().map(Scored::rotation).toList();
    }

    private static double lookoutFloor(ServerLevel level, int x, int z, boolean loaded) {
        if (loaded) return CampGround.ground(level, x, z).floor();
        return TerrainSummary.sampleAt(level, x, z).map(s -> (double) s.height()).orElse(0.0);
    }
}
