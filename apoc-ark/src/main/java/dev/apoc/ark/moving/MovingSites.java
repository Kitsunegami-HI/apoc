package dev.apoc.ark.moving;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.camp.CampGround;
import dev.apoc.ark.chart.ChartStructures;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.moving.MovingKind.Footing;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.map.TerrainSample;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Where a structure that changes place may stand. A site is its template's footprint, turned one of the four ways; its
 * pad is the ground under that, for one on levelled ground with a block all round it (the shop's customers, the room its
 * truck's doors swing out into). A site will do when:
 * <ol>
 *   <li>its pad, and the ground sloped round it, is inside the landing area and the world border, and its middle, unless it
 *   is to hang in the air, not in water by the terrain surveyed;</li>
 *   <li>its middle is the kind's {@code distance} at least from the anchor (where the camp is) and from every safehouse,
 *   measured flat: those that are on ({@link SafehouseQuery}), and the safehouse buildings the chart has noted, which
 *   are the structures in {@code #apoc_ark:far_from_stall};</li>
 *   <li>no other that changes place is within its {@code gap}, and nobody within its {@code quiet};</li>
 *   <li>none of that ground is town land or has a highway ({@link TownQuery}): what looks for level ground would take a
 *   roof or a highway's deck for it, and what is dug in would be dug through a house;</li>
 *   <li>no structure's bounding box comes within {@value #STRUCTURE_GAP} blocks of its pad, along x and along z; those
 *   underground ({@code #apoc_ark:not_charted}) do not count;</li>
 *   <li>nobody has built there: nothing with contents or a working of its own (a block entity) is where it would be;</li>
 *   <li>standing on the ground or in it, its pad is dry, and rises and falls by the kind's {@code step} at most, with no
 *   tree on it;</li>
 *   <li>looking for high ground, it is in one of the biomes, not in a hollow, and its front looks downhill.</li>
 * </ol>
 * The first four are looked at with nothing loaded ({@link #far}); the rest read the ground, whose chunks must be
 * loaded ({@link #ground}). Where a landing area has no such place it is eased: up to {@code eased_step} blocks, {@value
 * #EASED_STRUCTURE_GAP} blocks from the pieces of a structure, trees are cut down, and high ground need not be. A lone house
 * that comes with the ground ({@link BuildingQuery}) counts as a structure where the ground sloped round the pad is on its chunk.
 */
public final class MovingSites {
    /** How near a pad may come to a structure's bounding box, in blocks. */
    public static final int STRUCTURE_GAP = 32;
    /** The same once it is eased, to each of the structure's own pieces: between buildings that stand close there is room for it so. */
    public static final int EASED_STRUCTURE_GAP = 8;
    /** How far out the ground round a levelled pad is sloped to it. */
    public static final int SLOPE = 3;
    /** How far round a site its height is compared, to know a ridge from a hollow, and which way is down. */
    public static final int LOOKOUT = 12, FAR_LOOKOUT = 24;
    /** The structures all keep {@code distance} from, as from a safehouse that is on: the safehouses. */
    public static final TagKey<Structure> FAR_FROM_STALL = TagKey.create(Registries.STRUCTURE, ApocArk.id("far_from_stall"));

    private MovingSites() {}

    /**
     * A place for one: its template placed from {@code origin}, turned {@code rotation}, fills {@code box}; its
     * {@code pad} is one layer, under the template's bottom layer.
     */
    public record Site(BlockPos origin, Rotation rotation, BoundingBox box, BoundingBox pad) {
        public Site {
            origin = origin.immutable();
        }

        public StructurePlaceSettings settings() {
            return new StructurePlaceSettings().setRotation(rotation);
        }

        public int centerX() {
            return (pad.minX() + pad.maxX()) / 2;
        }

        public int centerZ() {
            return (pad.minZ() + pad.maxZ()) / 2;
        }

        /** The same site with the template's bottom layer at {@code y}, its pad under it. */
        public Site at(int y) {
            int dy = y - box.minY();
            return new Site(origin.above(dy), rotation, box.moved(0, dy, 0), pad.moved(0, dy, 0));
        }

        /** The chunks its pad, and the ground round it as far as a structure counts, reach into. */
        public List<ChunkPos> chunks() {
            return chunksOf(pad.inflatedBy(Math.max(STRUCTURE_GAP, SLOPE + 1)));
        }
    }

    static List<ChunkPos> chunksOf(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
    }

    /** The site of {@code template} turned {@code rotation}, its footprint's middle at {@code x, z}, its bottom layer at {@code y}. */
    public static Site site(StructureTemplate template, Footing footing, int x, int y, int z, Rotation rotation) {
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        BoundingBox from = template.getBoundingBox(settings, BlockPos.ZERO);
        BlockPos origin = new BlockPos(x - from.getXSpan() / 2 - from.minX(), y - from.minY(), z - from.getZSpan() / 2 - from.minZ());
        BoundingBox box = template.getBoundingBox(settings, origin);
        int ring = footing == Footing.FLAT ? 1 : 0;
        BoundingBox pad = new BoundingBox(box.minX() - ring, box.minY() - 1, box.minZ() - ring, box.maxX() + ring, box.minY() - 1, box.maxZ() + ring);
        return new Site(origin, rotation, box, pad);
    }

    /** How far two boxes are apart, squared, measured flat: 0 where they touch or overlap. */
    static long apart(BoundingBox a, BoundingBox b) {
        long dx = Math.max(0, Math.max(a.minX() - b.maxX(), b.minX() - a.maxX())), dz = Math.max(0, Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ()));
        return dx * dx + dz * dz;
    }

    /** Whether someone (no spectator) is within {@code quiet} blocks of {@code box}, measured flat. */
    static boolean watched(ServerLevel level, BoundingBox box, int quiet) {
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && apart(box, new BoundingBox(p.blockPosition())) < (long) quiet * quiet) return true;
        }
        return false;
    }

    /**
     * Why {@code site} will not do, by where it is (nothing needs to be loaded): empty if it may.
     *
     * @param others those that change place standing in this dimension
     * @param asked  someone asked for it to come: it does not mind being watched
     */
    public static Optional<String> far(ServerLevel level, LandingArea area, MovingKind kind, Site site, List<MovingState.Standing> others, boolean asked) {
        BoundingBox pad = site.pad();
        int out = SLOPE;
        WorldBorder border = level.getWorldBorder();
        if (!area.contains(pad.minX() - out, pad.minZ() - out) || !area.contains(pad.maxX() + out, pad.maxZ() + out)
                || !border.isWithinBounds(pad.minX() - out, pad.minZ() - out) || !border.isWithinBounds(pad.maxX() + out, pad.maxZ() + out)) {
            return Optional.of("outside");
        }
        if (TownQuery.get().touches(level, pad.inflatedBy(out))) return Optional.of("town");
        if (TownQuery.get().touchesRoad(level.getChunkSource().getGenerator(), pad.inflatedBy(out))) return Optional.of("road");
        long d = kind.distance(), far = d * d;
        if (flat(site, area.centerX(), area.centerZ()) < far) return Optional.of("anchor");
        for (SafehouseQuery.Safehouse s : Safehouses.query().active(level)) {
            if (flat(site, s.generator().getX(), s.generator().getZ()) < far) return Optional.of("safehouse");
        }
        for (MovingState.Standing s : others) {
            if (apart(pad, s.box()) < (long) kind.gap() * kind.gap()) return Optional.of("standing");
        }
        if (!asked && watched(level, site.box(), kind.quiet())) return Optional.of("watched");
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (ChartStructures.Mark m : ChartStructures.of(level).near(site.centerX(), site.centerZ(), kind.distance())) {
            boolean safehouse = registry.getHolder(ResourceKey.create(Registries.STRUCTURE, m.structure())).map(h -> h.is(FAR_FROM_STALL)).orElse(false);
            if (safehouse && flat(site, m.x(), m.z()) < far) return Optional.of("safehouse");
        }
        // As surveyed: a landing area by the sea has most of its tries on land so.
        if (kind.footing() != Footing.FLOATING && TerrainSummary.sampleAt(level, site.centerX(), site.centerZ()).filter(TerrainSample::wet).isPresent()) {
            return Optional.of("water");
        }
        return Optional.empty();
    }

    private static long flat(Site site, int x, int z) {
        long dx = site.centerX() - x, dz = site.centerZ() - z;
        return dx * dx + dz * dz;
    }

    /**
     * What a look at a site's ground found.
     *
     * @param reason why it will not do, if so
     * @param floor  the ground its bottom goes by: what the pad mostly has, or the highest there for one in the air
     */
    public record Look(Optional<String> reason, int floor) {
        static Look no(String reason) {
            return new Look(Optional.of(reason), 0);
        }
    }

    /** Looks at {@code site}'s ground: the chunks round it ({@link Site#chunks}) must be loaded. */
    public static Look ground(ServerLevel level, MovingKind kind, Site site, boolean eased) {
        boolean floating = kind.footing() == Footing.FLOATING;
        if (kind.highGround().isPresent() && !eased) {
            int y = CampGround.ground(level, site.centerX(), site.centerZ()).y();
            if (!level.getBiome(new BlockPos(site.centerX(), y, site.centerZ())).is(kind.highGround().get())) return Look.no("biome");
        }
        BoundingBox pad = site.pad();
        if (structureNear(level, pad, eased) || house(level, pad)) return Look.no("structure");
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, count = 0;
        int[] floors = new int[pad.getXSpan() * pad.getZSpan()];
        for (int x = pad.minX() - 1; x <= pad.maxX() + 1; x++) {
            for (int z = pad.minZ() - 1; z <= pad.maxZ() + 1; z++) {
                CampGround.Ground ground = CampGround.ground(level, x, z);
                if (ground.wet() && !floating) return Look.no("water");
                if (x < pad.minX() || x > pad.maxX() || z < pad.minZ() || z > pad.maxZ()) continue;
                floors[count++] = ground.floor();
                low = Math.min(low, ground.y());
                high = Math.max(high, ground.floor());
                if (eased || floating) continue;
                for (int y = ground.y() + 1; y <= ground.y() + site.box().getYSpan() - kind.depth() + 2; y++) {
                    if (level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.LOGS)) return Look.no("trees");
                }
            }
        }
        Arrays.sort(floors);
        int floor = floating ? high : floors[floors.length / 2];
        if (!floating && high - low > (eased ? kind.easedStep() : kind.step())) return Look.no("steep");
        if (built(level, kind, site, floor)) return Look.no("built");
        if (kind.highGround().isPresent() && !eased) {
            long round = 0;
            Direction front = site.rotation().rotate(Direction.NORTH);
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                int there = CampGround.ground(level, site.centerX() + dir.getStepX() * LOOKOUT, site.centerZ() + dir.getStepZ() * LOOKOUT).floor();
                if (dir == front && there > floor) return Look.no("uphill");
                round += there;
            }
            if (4L * floor < round) return Look.no("hollow");
        }
        return new Look(Optional.empty(), floor);
    }

    private static boolean structureNear(ServerLevel level, BoundingBox pad, boolean eased) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        BoundingBox near = pad.inflatedBy(eased ? EASED_STRUCTURE_GAP : STRUCTURE_GAP);
        for (ChunkPos c : chunksOf(near)) {
            for (StructureStart start : level.structureManager().startsForStructure(c, s -> !registry.wrapAsHolder(s).is(ChartStructures.NOT_CHARTED))) {
                Stream<BoundingBox> boxes = eased ? start.getPieces().stream().map(StructurePiece::getBoundingBox) : Stream.of(start.getBoundingBox());
                if (boxes.anyMatch(b -> b.intersects(near.minX(), near.minZ(), near.maxX(), near.maxZ()))) return true;
            }
        }
        return false;
    }

    /** Whether a house the world does not know as a structure is there: a lone one between the towns ({@link BuildingQuery}). It has all of its chunks. */
    private static boolean house(ServerLevel level, BoundingBox pad) {
        BoundingBox all = pad.inflatedBy(SLOPE);
        for (ChunkPos c : chunksOf(all)) {
            int x = Math.max(all.minX(), c.getMinBlockX()), z = Math.max(all.minZ(), c.getMinBlockZ());
            if (BuildingQuery.get().at(level, new BlockPos(x, CampGround.ground(level, x, z).y(), z)).isPresent()) return true;
        }
        return false;
    }

    /** Whether something with contents, or a working of its own, is where it would stand, or the ground be levelled. */
    private static boolean built(ServerLevel level, MovingKind kind, Site site, int floor) {
        BoundingBox at = switch (kind.footing()) {
            case FLAT -> {
                BoundingBox p = site.pad().inflatedBy(SLOPE);
                yield new BoundingBox(p.minX(), floor - 3, p.minZ(), p.maxX(), level.getMaxBuildHeight(), p.maxZ());
            }
            case DUG -> site.at(floor + 1 - kind.depth()).box();
            case FLOATING -> {
                BoundingBox b = site.box();
                yield new BoundingBox(b.minX(), floor + 1 + kind.height().getMinValue(), b.minZ(), b.maxX(), level.getMaxBuildHeight(), b.maxZ());
            }
        };
        for (ChunkPos c : chunksOf(at)) {
            for (BlockPos p : level.getChunk(c.x, c.z).getBlockEntities().keySet()) if (at.isInside(p)) return true;
        }
        if (kind.footing() != Footing.FLAT) return false;
        // Filling up hollows goes deeper: gone through as it would be done, nothing put in.
        BoundingBox pad = site.pad();
        boolean[] found = {false};
        CampGround.level(level, pad.minX(), pad.minZ(), pad.getXSpan(), pad.getZSpan(), SLOPE, kind.depth() == 0, (l, pos, state) -> found[0] |= l.getBlockEntity(pos) != null);
        return found[0];
    }

    // ---- High ground.

    /**
     * How good the high ground at {@code x, z} looks from the terrain surveyed and the generator's biomes, nothing loaded:
     * those biomes first, then what stands out over the ground round it, then what is high.
     */
    public static double height(ServerLevel level, TagKey<Biome> biomes, int x, int z) {
        Optional<TerrainSample> center = TerrainSummary.sampleAt(level, x, z);
        int y = center.map(TerrainSample::height).orElse(level.getSeaLevel());
        boolean match = level.getChunkSource().getGenerator().getBiomeSource()
                .getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), level.getChunkSource().randomState().sampler()).is(biomes);
        double score = match ? 1000.0 : 0.0;
        if (center.isEmpty()) return score;
        if (center.get().wet()) return score - 500.0;
        int sum = 0, count = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int dist : new int[] {LOOKOUT, FAR_LOOKOUT}) {
                Optional<TerrainSample> s = TerrainSummary.sampleAt(level, x + dir.getStepX() * dist, z + dir.getStepZ() * dist);
                if (s.isEmpty()) continue;
                sum += s.get().height();
                count++;
            }
        }
        double round = count == 0 ? y : sum / (double) count;
        return score + (y - round) * 3.0 + y * 0.5;
    }

    /**
     * The four ways to turn one whose front is its north side, the way its front looks down on lowest ground first, evens
     * at random. The chunks {@value #FAR_LOOKOUT} blocks round must be loaded.
     */
    public static List<Rotation> downhill(ServerLevel level, int x, int z, RandomSource random) {
        record Way(Rotation rotation, double ahead, int tie) {}
        List<Way> ways = new ArrayList<>(4);
        for (Rotation rotation : Rotation.values()) {
            Direction front = rotation.rotate(Direction.NORTH);
            double near = CampGround.ground(level, x + front.getStepX() * LOOKOUT, z + front.getStepZ() * LOOKOUT).floor();
            double far = CampGround.ground(level, x + front.getStepX() * FAR_LOOKOUT, z + front.getStepZ() * FAR_LOOKOUT).floor();
            ways.add(new Way(rotation, near * 0.7 + far * 0.3, random.nextInt()));
        }
        ways.sort(Comparator.comparingDouble(Way::ahead).thenComparingInt(Way::tie));
        return ways.stream().map(Way::rotation).toList();
    }
}
