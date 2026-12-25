package dev.apoc.land.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Trees;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.PowerLines;
import dev.apoc.land.place.RailPiece;
import dev.apoc.land.place.Railway;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The railways of the snow country: where they run, and how track, halt, crossing and train come out ({@link TestLand}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class RailwayGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    private static final BoundingBox ABOUT = new BoundingBox(-6144, 0, -6144, 6143, 0, 6143);

    private RailwayGameTests() {}

    private static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }

    private static int cells(String id) {
        Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", id)).orElseThrow();
        return block.getStateDefinition().getProperty("part").getPossibleValues().size();
    }

    /** Over twelve kilometres each way: they run through snow alone, off all that is there before them, and one section goes on where the last one ends. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aRailwayRunsAsFarAsTheSnow(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Plan plan = Plan.of(level);
        long from = System.nanoTime();
        List<Railway.Section> all = Railway.of(level).near(ABOUT, 0);
        double took = (System.nanoTime() - from) / 1e6;
        List<String> wrong = new ArrayList<>();
        Map<Railway.Kind, Integer> kinds = new EnumMap<>(Railway.Kind.class);
        Map<Integer, Integer> runs = new TreeMap<>();
        int trains = 0, bridged = 0, steps = 0, region = RegionPos.sizeBlocks(), snow = 0;
        for (int x = ABOUT.minX(); x < ABOUT.maxX(); x += 64) for (int z = ABOUT.minZ(); z < ABOUT.maxZ(); z += 64) if (TestLand.biome(level, x, z).is(Railway.THROUGH)) snow++;
        for (Railway.Section s : all) {
            String its = s.kind() + " at " + s.slot() + ", " + s.box();
            kinds.merge(s.kind(), 1, Integer::sum);
            if (s.hasTrain()) trains++;
            int start = s.box().minX();
            for (int x = start; x < start + Railway.SECTION; x++) {
                if (s.bridged(x)) bridged++;
                if (x > start && s.height(x) != s.height(x - 1)) steps++;
                if (x > start && Math.abs(s.height(x) - s.height(x - 1)) > 1) wrong.add(its + " jumps at " + x);
            }
            Optional<Railway.Section> next = Railway.of(level).next(s.slot(), 1), last = Railway.of(level).next(s.slot(), -1);
            next.ifPresent(n -> {
                if (n.line() != s.line() || Math.abs(n.height(start + Railway.SECTION) - s.height(start + Railway.SECTION - 1)) > 1) wrong.add(its + " does not go on");
            });
            // It goes on over a bridge, but does not end on one.
            for (int way = -1; way <= 1; way += 2) if ((way < 0 ? last : next).isEmpty()) {
                int end = way < 0 ? start : start + Railway.SECTION - 1;
                while (end >= start && end < start + Railway.SECTION && !s.laid(end)) end -= way;
                if (end >= start && end < start + Railway.SECTION && s.bridged(end)) wrong.add(its + " ends on a bridge at " + end);
            }
            if (last.isEmpty()) {
                int n = 1;
                while (Railway.of(level).next(s.slot(), n).isPresent()) n++;
                runs.merge(n * Railway.SECTION, 1, Integer::sum);
            }
            if (Math.abs(Math.floorMod(s.line(), region) - region / 2) < 60) wrong.add(its + " runs by the middle of a region");
            for (Plan.Placed p : plan.near(s.box(), 0)) if (p.box().intersects(s.box().minX(), s.box().minZ(), s.box().maxX(), s.box().maxZ())) wrong.add(its + " runs through " + p.id());
            if (!plan.free(s.box(), 32)) wrong.add(its + " runs through a town, a camp or a highway");
            for (PowerLines.Mast m : PowerLines.of(level).near(s.box(), 3)) wrong.add("a mast stands on " + its + " at " + m.foot());
        }
        LOG.info("{} sections in {} ms, {} m of track to a square kilometre of snow: {}, {} trains, {} blocks of bridge, {} steps; so many run so far: {}", all.size(), Math.round(took),
                Math.round(all.size() * 64 / (snow * 64 * 64 / 1e6)), kinds, trains, bridged, steps, runs);
        for (Railway.Kind kind : Railway.Kind.values()) all.stream().filter(s -> s.kind() == kind).limit(3).forEach(s -> LOG.info("{} at {} {} {}, in {}, train {}", kind, s.middle(), s.height(s.box().minX()), s.line(), TestLand.biome(level, s.box().minX(), s.line()).unwrapKey().orElseThrow().location(), s.hasTrain()));
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(8).toList()));
        h.assertTrue(trains >= 4 && kinds.getOrDefault(Railway.Kind.HALT, 0) >= 4 && kinds.getOrDefault(Railway.Kind.CROSSING, 0) >= 3 && bridged > 0 && steps > 0, "there are " + kinds + ", " + trains + " trains, " + bridged + " blocks of bridge, " + steps + " steps");
        h.succeed();
    }

    private static Railway.Section nearest(ServerLevel level, String what, Predicate<Railway.Section> is) {
        return Railway.of(level).nearest(BlockPos.ZERO, 6000, is).orElseThrow(() -> new IllegalStateException("no " + what + " anywhere"));
    }

    private static StructureStart start(ServerLevel level, Railway.Section s) {
        ChunkPos chunk = new ChunkPos(new BlockPos(s.box().minX() + Railway.SECTION / 2, 0, s.line()));
        return level.getChunk(chunk.x, chunk.z).getStartForStructure(level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ApocLand.id("railway")));
    }

    private static List<ChunkPos> chunks(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
    }

    /** The land under a section is as the plan says, all that stands on it is whole, and no tree reaches in; saved and read again it is the same. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void whatStandsOnARailwayIsWhole(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<String> wrong = new ArrayList<>();
        for (Railway.Section s : List.of(nearest(level, "train", s -> s.hasTrain() && s.kind() == Railway.Kind.PLAIN), nearest(level, "halt", s -> s.kind() == Railway.Kind.HALT), nearest(level, "crossing", s -> s.kind() == Railway.Kind.CROSSING),
                nearest(level, "bridge", s -> s.bridged(s.box().minX() + 20)), nearest(level, "end by a bridge", s -> !s.laid(s.box().minX()) || !s.laid(s.box().maxX())))) {
            String its = s.kind() + " at " + s.box();
            StructureStart start = start(level, s);
            if (start == null || !start.isValid()) {
                wrong.add(its + " does not begin in its chunk");
                continue;
            }
            chunks(start.getBoundingBox().inflatedBy(16)).forEach(c -> level.getChunk(c.x, c.z));
            StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);
            StructureStart read = StructureStart.loadStaticStart(context, start.createTag(context, start.getChunkPos()), level.getSeed());
            if (read == null || !read.createTag(context, start.getChunkPos()).equals(start.createTag(context, start.getChunkPos()))) wrong.add(its + " is not read as it was saved");
            Map<String, Long> cells = new TreeMap<>();
            int trees = 0, bare = 0, high = 0;
            for (StructurePiece piece : start.getPieces()) for (BlockPos p : BlockPos.betweenClosed(piece.getBoundingBox().minX(), piece.getBoundingBox().minY(), piece.getBoundingBox().minZ(), piece.getBoundingBox().maxX(), piece.getBoundingBox().maxY() + 2, piece.getBoundingBox().maxZ())) {
                BlockState state = level.getBlockState(p);
                cells.merge(name(state), 1L, Long::sum);
                if (state.is(Trees.TREES)) trees++;
            }
            for (int x = s.box().minX(); x <= s.box().maxX(); x++) for (int z = s.line() - 2; z <= s.line() + 2; z++) {
                if (s.bridged(x) || !s.laid(x)) continue;
                BlockPos on = new BlockPos(x, s.height(x), z);
                if (!level.getBlockState(on).blocksMotion()) bare++;
                if (level.getBlockState(on.above(1)).is(CoverFeature.GROUND)) high++;
            }
            // Nothing big hangs over the land: under what stands on the ground there is some, whatever was there.
            int hangs = 0, lies = 0;
            for (int x = s.box().minX(); x <= s.box().maxX(); x++) for (int z = s.box().minZ(); z <= s.box().maxZ(); z++) {
                for (int up = 1; up <= 2; up++) {
                    BlockPos p = new BlockPos(x, s.height(x) + up, z);
                    if (name(level.getBlockState(p)).matches("halt_house|halt_deck|level_crossing_signal_snow|station_board|left_suitcase") && level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) hangs++;
                }
                // And no hill lies on a bridge.
                if (s.laid(x) && s.bridged(x) && Math.abs(z - s.line()) <= 1) for (int up = 2; up <= 4; up++) if (level.getBlockState(new BlockPos(x, s.height(x) + up, z)).is(CoverFeature.GROUND)) lies++;
            }
            if (hangs > 0 || lies > 0) wrong.add(its + ": " + hangs + " cells stand on air, " + lies + " blocks of ground lie on a bridge");
            if (bare > 0 || high > 0) wrong.add(its + ": under the track " + bare + " blocks of ground are not there, " + high + " lie on it");
            if (trees > 0) wrong.add(its + ": " + trees + " blocks of trees reach in");
            Map<String, Integer> want = new TreeMap<>();
            if (s.hasTrain()) want.putAll(Map.of("railcar_end", 2, "railcar_door", 2, "railcar_saloon", 2));
            if (s.kind() == Railway.Kind.HALT) want.putAll(Map.of("halt_house", 1, "station_board", 1));
            if (s.kind() == Railway.Kind.CROSSING) want.put("level_crossing_signal_snow", 2);
            want.forEach((id, n) -> {
                if (cells.getOrDefault(id, 0L) != (long) n * cells(id)) wrong.add(its + " has " + cells.getOrDefault(id, 0L) + " cells of " + id + ", not " + n + " times " + cells(id));
            });
            for (String id : List.of("rail_track_snow", "rail_bridge", "snow_pole")) if (cells.getOrDefault(id, 0L) % cells(id) != 0) wrong.add(its + " has " + cells.get(id) + " cells of " + id);
            LOG.info("{}: {}", its, cells.entrySet().stream().filter(e -> e.getKey().matches("rail.*|halt.*|station.*|snow_.*|level.*|telegraph.*|asphalt.*|left.*|weathered.*")).map(Object::toString).collect(Collectors.joining(", ")));
        }
        Holder<Structure> railway = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(ApocLand.id("railway")).orElseThrow();
        if (!railway.is(TagKey.create(Registries.STRUCTURE, ResourceLocation.parse("apoc_ark:unmarked")))) wrong.add("every section has a mark on the chart");
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** Whether a block lies open: below the ground each chunk strews its lumps of dirt and ore into those beside it, when it is made. */
    private static boolean seen(ServerLevel level, BlockPos p) {
        return Direction.stream().anyMatch(d -> level.getBlockState(p.relative(d)).isAir());
    }

    /** Two sections made from one end and from the other are the same. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aRailwayIsTheSameWhicheverChunkIsFirst(GameTestHelper h) {
        ServerLevel one = TestLand.level(h.getLevel().getServer(), TestLand.ONE), other = TestLand.level(h.getLevel().getServer(), TestLand.OTHER);
        Railway.Section s = nearest(one, "halt with another beside it", a -> a.kind() == Railway.Kind.HALT && Railway.of(one).next(a.slot(), 1).isPresent());
        BoundingBox box = s.box(), wide = new BoundingBox(box.minX() - 8, box.minY() - 4, box.minZ(), box.maxX() + 40, box.maxY() + 1, box.maxZ());
        List<ChunkPos> chunks = chunks(wide.inflatedBy(4));
        chunks.forEach(c -> one.getChunk(c.x, c.z));
        chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
        List<String> wrong = new ArrayList<>();
        int same = 0;
        for (BlockPos p : BlockPos.betweenClosed(wide.minX(), wide.minY(), wide.minZ(), wide.maxX(), wide.maxY(), wide.maxZ())) {
            BlockState a = one.getBlockState(p), b = other.getBlockState(p);
            if (a == b) same++;
            else if (name(a).matches("rail.*|halt.*|station.*|telegraph.*") || name(b).matches("rail.*|halt.*|station.*|telegraph.*") || a.is(GroundFeature.EARTH) != b.is(GroundFeature.EARTH) && (seen(one, p) || seen(other, p))) wrong.add(a + " and " + b + " at " + p.toShortString());
        }
        LOG.info("a halt at {} made both ways round: {} blocks alike, {} not", s.box(), same, wrong.size());
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }
}
