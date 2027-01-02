package dev.apoc.land.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.CoverFeature;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.LandAir;
import dev.apoc.land.look.Trees;
import dev.apoc.land.place.Fan;
import dev.apoc.land.place.Frame;
import dev.apoc.land.place.Ground;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.PlaceStructure;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.Rims;
import dev.apoc.land.place.Sited;
import dev.apoc.land.place.Sites;
import dev.apoc.land.place.Source;
import dev.apoc.land.place.TemplatePart;
import dev.apoc.land.place.Track;
import dev.apoc.land.place.TrackPiece;
import dev.apoc.lib.region.RegionPos;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** Where the places of the wild stand, and what becomes of the land there ({@link TestLand}). */
@GameTestHolder(ApocLand.MODID)
@PrefixGameTestTemplate(false)
public final class PlaceGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation MILITARY = ResourceLocation.fromNamespaceAndPath("apoc_facility", "military");

    private PlaceGameTests() {}

    /** The heights a place is sought by are the game's own, to the block, in every sort of land. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void theHeightsAreTheGames(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Source source = Source.of(level);
        Ground ground = Ground.of(source);
        RandomSource random = RandomSource.create(5);
        List<String> wrong = new ArrayList<>();
        int near = 0, wet = 0, all = 600;
        long mine = 0, games = 0;
        for (int i = 0; i < all; i++) {
            int x = random.nextInt(16000) - 8000, z = random.nextInt(16000) - 8000;
            long from = System.nanoTime();
            int floor = ground.floor(x, z), surface = ground.surface(x, z);
            mine += System.nanoTime() - from;
            from = System.nanoTime();
            int itsFloor = source.generator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, source.noise()) - 1, itsSurface = source.generator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, source.noise()) - 1;
            games += System.nanoTime() - from;
            if (floor != itsFloor || surface != itsSurface) wrong.add(x + ", " + z + ": " + floor + " and " + surface + " for " + itsFloor + " and " + itsSurface);
            if (ground.wet(x, z)) wet++;
            else if (floor - ground.about(x, z) >= -4 && floor - ground.about(x, z) <= 9) near++;
        }
        LOG.info("{} columns, {} of them wet: {} ms for one, the game's own way {}; {} of the dry ones near what the climate alone says", all, wet, ms(mine / 1e6 / all), ms(games / 1e6 / all), near);
        h.assertTrue(wrong.isEmpty(), "other heights than the game's: " + String.join("; ", wrong));
        h.assertTrue(near * 10 >= (all - wet) * 8, "only " + near + " of " + (all - wet) + " dry columns are about as high as the climate says");
        h.succeed();
    }

    /** What {@link Sited} says a cell has is what its chunk then begins, piece by piece; its time is printed. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void whatIsSitedIsWhatIsBuilt(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        RandomSpreadStructurePlacement grid = (RandomSpreadStructurePlacement) level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(MILITARY).placement();
        List<String> wrong = new ArrayList<>();
        Map<String, Integer> found = new TreeMap<>();
        // A landing has 41 cells; the first of them wait for the game's code to run warm.
        for (int landing = 0; landing < 4; landing++) {
            Sited sited = new Sited(Source.of(level), List.of(MILITARY));
            List<int[]> cells = new ArrayList<>();
            for (int x = 0; x < 7; x++) for (int z = 0; z < 6 && cells.size() < 41; z++) cells.add(new int[] {x + 7 * landing, z});
            double[] took = new double[cells.size()];
            int far = 0;
            for (int i = 0; i < took.length; i++) {
                long from = System.nanoTime();
                Optional<Sited.Building> its = sited.of(0, cells.get(i)[0], cells.get(i)[1]);
                took[i] = (System.nanoTime() - from) / 1e6;
                if (its.isPresent()) far = Math.max(far, Math.max(Math.max(its.get().start().getMinBlockX() - its.get().box().minX(), its.get().box().maxX() - its.get().start().getMaxBlockX()), Math.max(its.get().start().getMinBlockZ() - its.get().box().minZ(), its.get().box().maxZ() - its.get().start().getMaxBlockZ())));
                found.merge(its.map(b -> b.id().getPath() + " bank " + b.bank()).orElse("none"), 1, Integer::sum);
                if (landing > 0) continue;
                ChunkPos chunk = grid.getPotentialStructureChunk(level.getSeed(), cells.get(i)[0] * grid.spacing(), cells.get(i)[1] * grid.spacing());
                ChunkAccess made = level.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS);
                Optional<StructureStart> start = made.getAllStarts().entrySet().stream().filter(e -> e.getValue().isValid() && level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(e.getKey()).getNamespace().equals("apoc_facility")).map(Map.Entry::getValue).findFirst();
                if (!its.map(Sited.Building::pieces).equals(start.map(s -> s.getPieces().stream().map(StructurePiece::getBoundingBox).toList()))) wrong.add(chunk + " is to have " + its + " and has " + start.map(StructureStart::getBoundingBox));
            }
            double[] sorted = took.clone();
            Arrays.sort(sorted);
            LOG.info("41 cells of fixed buildings sited: {} ms in all, {} the median, {} the dearest; the furthest reaches {} from its chunk", ms(Arrays.stream(took).sum()), ms(sorted[20]), ms(sorted[40]), far);
        }
        LOG.info("sited in 4 landings: {}", found);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** A place's file with everything in it that one may say; what is wrong in one is told, not taken for nothing. */
    @GameTest(template = EMPTY)
    public static void aPlaceIsReadWhole(GameTestHelper h) {
        String rim = "{'north': [9, null, 9], 'east': [9, 5, 0, 0], 'south': [0, 0, 0], 'west': [9, 5, 0, 0]}", whole = """
                {"size": "middle", "weights": {"#apoc_land:mist_wood": 4, "minecraft:plains": 3},
                 "site": {"type": "slope", "rise": [8, 18], "side": 5, "dig": 4, "water": {"least": 0.2, "most": 0.6, "deep": 3}, "high": true, "open": {"side": "any", "from": 16, "to": 96, "below": 8}},
                 "parts": [{"templates": [{"id": "apoc_land:a/0", "weight": 5, "processors": "minecraft:empty", "rim": RIM}, {"id": "apoc_land:a/1", "rim": RIM}], "at": [1, 0, 2], "ground": 2, "walls": ["north"], "sunk": [0, 1]},
                           {"mast": {"body": "apoc_land:body", "head": "apoc_land:head", "high": [3, 8], "line": [14, 0.25]}, "at": [2, 0, 50], "seat": "own", "optional": true}],
                 "trees": "under", "ropes": [[[0, 1, 2, 3], [1, 0, 0, 0], 4], [[1, 0, 0, 0], null, 6]],
                 "lead": [{"way": "apoc_land:flagstone", "from": [2, 3], "side": "south", "straight": 6, "turn": "east", "long": [32, 48], "beside": "apoc_land:choishi"}],
                 "heralds": [{"piece": "apoc_land:pieces/lantern_fallen", "side": "west", "off": [24, 40]}], "tracks": [{"way": "apoc_land:trodden", "from": [0, 1, 1], "to": [1, 0, 0]}],
                 "views": [{"from": [20, 1.6, 54], "to": [13, 14, 8], "wide": 16}], "quiet": true, "kin": "apoc_land:hamlet", "air": {"atmosphere": "apoc_land:shrine", "full": 24, "none": 72},
                 "heard": [{"sound": "apoc_land:drip", "at": [1, 2, 3], "every": [160, 400], "far": 12}, {"sound": "apoc_land:drip", "at": [1, 2, 3], "hour": 17, "far": 160}]}""".replace("RIM", rim.replace('\'', '"'));
        Place place = Place.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(whole)).getOrThrow();
        h.assertTrue(place.wide() == 4 && place.deep() == 50 && place.size() == Place.Size.MIDDLE && place.weights().size() == 2 && place.weight(h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS)) == 3, "it is " + place);
        Place.Rim its = place.parts().getFirst().templates().getFirst().rim();
        h.assertTrue(its.north()[1] == Place.Rim.NONE && its.north()[2] == 9 && its.row(Direction.WEST)[1] == 5, "its rim is " + Arrays.toString(its.north()) + " and " + Arrays.toString(its.west()));
        h.assertTrue(place.ropes().get(1).to().isEmpty() && place.ropes().getFirst().to().orElseThrow().getFirst() == 1 && place.site().open().orElseThrow().side().isEmpty(), "its ropes are " + place.ropes() + ", its site " + place.site());
        for (String[] wrong : new String[][] {{"null, 9]", "\"x\", 9]"}, {"\"east\": [9, ", "\"east\": ["}, {"\"dig\": 4", "\"dig\": 0"}, {"[1, 0, 2]", "[1, 0, 500]"}, {"\"middle\"", "\"huge\""}})
            h.assertTrue(Place.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(whole.replace(wrong[0], wrong[1]))).isError(), "nobody minds " + wrong[1]);
        h.succeed();
    }

    /** The plan of sixteen landings: each size about as often as it is to be, nobody on anybody's ground, and what it costs. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void thePlanGivesWay(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Plan plan = Plan.test(level, TestPlaces.all(level));
        Map<Place.Size, List<Plan.Placed>> all = new EnumMap<>(Place.Size.class);
        for (Place.Size size : List.of(Place.Size.LARGE, Place.Size.MIDDLE, Place.Size.SMALL)) {
            int side = 4096 / size.cell;
            double[] took = new double[side * side];
            List<Plan.Placed> found = new ArrayList<>();
            for (int i = 0; i < took.length; i++) {
                long from = System.nanoTime();
                plan.in(size, i / side - side / 2, i % side - side / 2).ifPresent(found::add);
                took[i] = (System.nanoTime() - from) / 1e6;
            }
            Arrays.sort(took);
            Map<String, Long> kinds = found.stream().collect(Collectors.groupingBy(p -> p.id().getPath(), TreeMap::new, Collectors.counting()));
            LOG.info("{} cells of {}: {} places {}, {} ms a chunk of land, {} the median, {} the dearest", took.length, size, found.size(), kinds, ms(Arrays.stream(took).sum() / 65536), ms(took[took.length / 2]), ms(took[took.length - 1]));
            all.put(size, found);
        }
        // What the game's asking at every chunk costs once the plan is known.
        List<Structure> asked = TestPlaces.all(level).keySet().stream().map(id -> level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id)).toList();
        LevelHeightAccessor heights = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        int begin = 0;
        long from = System.nanoTime();
        for (int i = 0; i < 4096; i++) for (Structure s : asked) if (s.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), new ChunkPos(i / 64 - 32, i % 64 - 32), 0, heights, b -> true).isValid()) begin++;
        LOG.info("4096 chunks asked for {} kinds: {} ms a chunk, {} places begin there", asked.size(), ms((System.nanoTime() - from) / 4096e6), begin);
        List<String> wrong = new ArrayList<>();
        if (all.get(Place.Size.LARGE).size() < 3 || all.get(Place.Size.MIDDLE).size() < 40 || all.get(Place.Size.SMALL).size() < 70) wrong.add("there are too few");
        List<Plan.Placed> every = all.values().stream().flatMap(List::stream).toList();
        BlockPos spawn = level.getChunkSource().randomState().sampler().findSpawnPosition();
        int region = RegionPos.sizeBlocks(), open = 0;
        TagKey<Biome> far = TagKey.create(Registries.BIOME, ApocLand.id("open"));
        for (int i = 0; i < every.size(); i++) {
            Plan.Placed p = every.get(i);
            BoundingBox box = p.box();
            BlockPos middle = box.getCenter();
            if (Math.max(box.getXSpan(), box.getZSpan()) > Place.LONGEST) wrong.add(p.id() + " is too long: " + box);
            if (away(box, new BlockPos(Math.floorDiv(middle.getX(), region) * region + region / 2, 0, Math.floorDiv(middle.getZ(), region) * region + region / 2)) < 48) wrong.add(p.id() + " stands in the ark's camp: " + box);
            if (away(box, spawn) < 64) wrong.add(p.id() + " stands at the spawn: " + box);
            // Its heralds too keep off the land that a building shapes.
            for (Sited.Building b : plan.sited().near(box, 64)) if (p.place().quiet() && away(box, b.box()) < 40 || p.taken().stream().anyMatch(t -> away(t, b.box()) < b.bank() + 8)) wrong.add(p.id() + " at " + p.taken() + " stands " + away(box, b.box()) + " from " + b.id() + " at " + b.box());
            boolean inOpen = p.place().size() == Place.Size.SMALL && TestLand.biome(level, middle.getX(), middle.getZ()).is(far);
            if (inOpen) open++;
            for (Plan.Placed q : every.subList(0, i)) {
                int least = p.place().size() == q.place().size() ? 2 * p.place().size().margin : 24;
                if (inOpen && q.place().size() == Place.Size.SMALL && TestLand.biome(level, q.box().getCenter().getX(), q.box().getCenter().getZ()).is(far)) least = 96;
                if (away(box, q.box()) < least) wrong.add(p.id() + " stands " + away(box, q.box()) + " from " + q.id() + ", not " + least);
                // Of two cells side by side that begin with one kind, one has another.
                if (p.id().equals(q.id()) && beside(p, q, p.place().size().cell) && Stream.of(p, q).allMatch(o -> plan.first(o.place().size(), Math.floorDiv(o.box().minX(), o.place().size().cell), Math.floorDiv(o.box().minZ(), o.place().size().cell)).equals(Optional.of(o.id()))))
                    wrong.add("two neighbours began with " + p.id());
            }
            for (Fan view : p.views()) for (Sited.Building b : plan.sited().near(box, 96)) if (view.meets(b.box(), 96)) wrong.add(b.id() + " stands in the view of " + p.id());
        }
        h.assertTrue(open > 3, "only " + open + " small ones stand in open land");
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));

        // With a town and a highway where some stand now these move or go; the rest of the plan stays.
        Set<ChunkPos> town = every.stream().filter(p -> p.place().size() == Place.Size.MIDDLE).limit(6).map(Plan.Placed::start).collect(Collectors.toSet()), road = every.stream().filter(p -> p.place().size() == Place.Size.MIDDLE).skip(6).limit(6).map(Plan.Placed::start).collect(Collectors.toSet());
        // And where a building stood as well: those are tried with a generator that only passes for the level's.
        Sited.Building stood = plan.sited().near(every.getFirst().box(), 400).getFirst();
        town.add(new ChunkPos(stood.box().getCenter()));
        StandInTowns.in(level.getChunkSource().getGenerator(), town::contains, road::contains);
        int stay = 0;
        try {
            Plan other = Plan.test(level, TestPlaces.all(level));
            for (Sited.Building b : other.sited().near(stood.box(), 0)) if (b.pieces().stream().anyMatch(q -> away(q, of(new ChunkPos(stood.box().getCenter()))) < 0)) wrong.add(b.id() + " is sited in the town");
            for (Plan.Placed p : every) {
                if (p.place().size() != Place.Size.MIDDLE) continue;
                Optional<Plan.Placed> now = other.in(Place.Size.MIDDLE, Math.floorDiv(p.box().minX(), 256), Math.floorDiv(p.box().minZ(), 256));
                if (now.isEmpty()) continue;
                if (now.get().box().equals(p.box())) stay++;
                for (ChunkPos c : town) if (away(now.get().box(), of(c)) < 32) wrong.add(now.get().id() + " stands " + away(now.get().box(), of(c)) + " from a town");
                for (ChunkPos c : road) if (away(now.get().box(), of(c)) < 12) wrong.add(now.get().id() + " stands " + away(now.get().box(), of(c)) + " from a highway");
            }
        } finally {
            StandInTowns.in(level.getChunkSource().getGenerator(), c -> false, c -> false);
            Plan.test(level, TestPlaces.all(level));
        }
        h.assertTrue(wrong.isEmpty() && stay > 20, stay + " stay where they were; " + String.join("; ", wrong));
        h.succeed();
    }

    /** Beside a yard, in its cell or one of the eight round it, there is no walled place, whose kin it is; else there would be. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void noneStandsNearItsKin(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES_OTHER);
        try {
            for (boolean kin : new boolean[] {false, true}) {
                Plan plan = Plan.test(level, TestPlaces.kin(level, kin));
                Plan.Placed yard = plan.nearest(TestPlaces.YARD, BlockPos.ZERO, 4096).orElseThrow();
                int x = Math.floorDiv(yard.box().minX(), 512) * 2, z = Math.floorDiv(yard.box().minZ(), 512) * 2;
                long near = IntStream.range(0, 36).filter(i -> plan.in(Place.Size.MIDDLE, x - 2 + i / 6, z - 2 + i % 6).isPresent()).count();
                h.assertTrue(kin ? near == 0 : near > 2, near + " walled ones stand near the yard, their kin or not: " + kin);
            }
        } finally {
            Plan.test(level, TestPlaces.all(level));
        }
        h.succeed();
    }

    /** What is to stand at the edge of a town stands nowhere else, and keeps off it as all do; and a middle place gives way to a long one. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void someStandOnlyByATown(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES_OTHER);
        // Towns of five by five chunks, one in every 32 each way.
        Predicate<ChunkPos> town = c -> Math.floorMod(c.x, 32) < 5 && Math.floorMod(c.z, 32) < 5;
        int[] found = new int[2], beside = new int[2];
        List<String> wrong = new ArrayList<>();
        try {
            for (int towns = 0; towns < 2; towns++) {
                StandInTowns.in(level.getChunkSource().getGenerator(), towns == 0 ? c -> false : town, c -> false);
                Plan plan = Plan.test(level, TestPlaces.byATown(level));
                for (int i = 0; i < 144; i++) {
                    Plan.Placed its = plan.in(Place.Size.LONG, i / 12 - 6, i % 12 - 6).orElse(null), other = plan.in(Place.Size.MIDDLE, i / 12 - 6, i % 12 - 6).orElse(null);
                    if (other != null) beside[towns]++;
                    if (its == null) continue;
                    found[towns]++;
                    int away = ChunkPos.rangeClosed(new ChunkPos(its.box().getCenter()), 16).filter(town).mapToInt(c -> away(its.box(), of(c))).min().orElse(Integer.MAX_VALUE);
                    if (away < 32 || away >= 96) wrong.add(its.id() + " stands " + away + " from a town");
                    if (other != null && other.taken().stream().anyMatch(b -> away(its.box(), b) < 24)) wrong.add(other.id() + " stands too near " + its.id());
                }
            }
        } finally {
            StandInTowns.in(level.getChunkSource().getGenerator(), c -> false, c -> false);
            Plan.test(level, TestPlaces.all(level));
        }
        h.assertTrue(found[0] == 0 && found[1] > 3 && wrong.isEmpty(), found[0] + " where there is no town, " + found[1] + " where there are; " + String.join("; ", wrong));
        h.assertTrue(beside[0] > 3 && beside[1] > 3, "of the middle ones there are " + beside[0] + " and " + beside[1]);
        h.succeed();
    }

    /** Whether two stand in cells side by side, or in the same. */
    private static boolean beside(Plan.Placed p, Plan.Placed q, int cell) {
        return Math.abs(Math.floorDiv(p.box().minX(), cell) - Math.floorDiv(q.box().minX(), cell)) <= 1 && Math.abs(Math.floorDiv(p.box().minZ(), cell) - Math.floorDiv(q.box().minZ(), cell)) <= 1;
    }

    /** How many blocks lie between two boxes, across. */
    private static int away(BoundingBox a, BoundingBox b) {
        return Math.max(Math.max(a.minX() - b.maxX(), b.minX() - a.maxX()), Math.max(a.minZ() - b.maxZ(), b.minZ() - a.maxZ())) - 1;
    }

    private static int away(BoundingBox a, BlockPos b) {
        return away(a, new BoundingBox(b));
    }

    private static BoundingBox of(ChunkPos chunk) {
        return new BoundingBox(chunk.getMinBlockX(), 0, chunk.getMinBlockZ(), chunk.getMaxBlockX(), 0, chunk.getMaxBlockZ());
    }

    /** Asked by many threads at once, each in an order of its own, as chunks are made and Distant Horizons makes them: the plan is the same. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void thePlanIsTheSameWhoeverAsksFirst(GameTestHelper h) throws Exception {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES_OTHER);
        List<int[]> cells = new ArrayList<>();
        for (int i = 0; i < 200; i++) cells.add(new int[] {i % 3, i / 3 % 9 - 4, i / 27 - 4});
        List<List<String>> plans = new ArrayList<>();
        for (int round = 0; round < 2; round++) {
            Plan plan = Plan.test(level, TestPlaces.all(level));
            String[] told = new String[cells.size()];
            try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
                List<Future<?>> all = new ArrayList<>();
                List<Integer> order = new ArrayList<>(IntStream.range(0, cells.size()).boxed().toList());
                Collections.shuffle(order, new java.util.Random(round));
                for (int i : order) all.add(threads.submit(() -> {
                    int[] c = cells.get(i);
                    told[i] = plan.in(Place.Size.values()[c[0]], c[1], c[2]).map(p -> p.id() + " " + p.site().frame() + " " + Arrays.toString(p.site().seats()) + " " + p.heralds() + " " + p.start()).orElse("");
                }));
                for (Future<?> one : all) one.get();
            }
            plans.add(List.of(told));
        }
        h.assertTrue(plans.getFirst().stream().filter(s -> !s.isEmpty()).count() > 20, "hardly anything stands there");
        h.assertValueEqual(plans.getLast(), plans.getFirst(), "the plan asked in another order");
        h.succeed();
    }

    /**
     * What is known of the heights goes from thread to thread, as the making of chunks does: kept for the next is only as much as
     * was asked for at once, and little of it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void littleIsKeptOfTheHeights(GameTestHelper h) throws Exception {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Source source = Source.of(level);
        CyclicBarrier all = new CyclicBarrier(8);
        long[] room = new long[2];
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            for (boolean once : new boolean[] {false, true}) {
                List<Future<?>> asked = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    int from = 4096 * i;
                    asked.add(threads.submit(() -> {
                        try (Ground ground = Ground.of(source)) {
                            for (int k = 0; k < 2500; k++) ground.surface(from + k % 50 * 8, k / 50 * 8);
                            if (once) all.await();
                        }
                        return null;
                    }));
                    if (!once) asked.getLast().get();
                }
                for (Future<?> f : asked) f.get();
                int many = source.idle().size();
                h.assertTrue(once ? many <= 8 : many == 1, many + " are kept once 8 threads have asked, " + (once ? "all at once" : "one after another"));
                room[once ? 1 : 0] = room(source);
            }
        }
        LOG.info("of the heights of 8 times 2500 columns there is room for {} numbers left, asked all at once for {}", room[0], room[1]);
        h.assertTrue(room[1] < 8 * 8192, "there is still room for " + room[1] + " numbers");
        h.succeed();
    }

    /** How many numbers there is room for in all that is kept: the maps in it have more than they hold. */
    private static long room(Source source) throws ReflectiveOperationException {
        long room = 0;
        for (Object heights : source.idle()) for (Field field : heights.getClass().getDeclaredFields()) {
            Object its = of(heights, field);
            if (its instanceof Long2IntOpenHashMap) room += room(its);
            else if (its instanceof HashMap<?, ?> mine) for (Object f : mine.values()) for (Field known : f.getClass().getSuperclass().getDeclaredFields()) if (known.getName().equals("known")) room += room(of(f, known));
        }
        return room;
    }

    private static long room(Object map) throws ReflectiveOperationException {
        return ((long[]) of(map, map.getClass().getDeclaredField("key"))).length;
    }

    private static Object of(Object its, Field field) throws ReflectiveOperationException {
        field.setAccessible(true);
        return field.get(its);
    }

    /** The nearest of a kind to the middle of the level. */
    private static Plan.Placed nearest(ServerLevel level, ResourceLocation id) {
        return Plan.of(level).nearest(id, BlockPos.ZERO, 12000).orElseThrow(() -> new IllegalStateException("no " + id + " stands anywhere"));
    }

    /** The highest block of a finished column's ground: under trees, plants and water. */
    private static int top(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
        while (level.getBlockState(at).is(Trees.TREES) || !level.getBlockState(at).blocksMotion()) at.move(Direction.DOWN);
        return at.getY();
    }

    private static List<ChunkPos> chunks(BoundingBox round) {
        return ChunkPos.rangeClosed(new ChunkPos(round.minX() >> 4, round.minZ() >> 4), new ChunkPos(round.maxX() >> 4, round.maxZ() >> 4)).toList();
    }

    /** Some of each of the tests' places, most of those on slopes and on the edge of a cliff, made as the world is; and into the nearest one walks from the land before it. */
    @GameTest(template = EMPTY, timeoutTicks = 12000)
    public static void aPlaceIsBuiltIntoTheLand(GameTestHelper h) {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        List<String> wrong = new ArrayList<>();
        List<Plan.Placed> all = new ArrayList<>(), first = new ArrayList<>();
        Map.of(TestPlaces.YARD, 1, TestPlaces.SLOPE, 7, TestPlaces.OWN, 3, TestPlaces.WALLED, 3, TestPlaces.HUT, 4, TestPlaces.LEDGE, 8).forEach((id, n) -> {
            first.add(nearest(level, id));
            List<Plan.Placed> its = Plan.of(level).near(new BoundingBox(BlockPos.ZERO), 6000).stream().filter(p -> p.id().equals(id)).sorted(Comparator.comparingDouble(p -> p.box().getCenter().distSqr(BlockPos.ZERO))).limit(n).toList();
            h.assertValueEqual(its.size(), n, "how many of " + id + " there are");
            all.addAll(its);
        });
        TestLand.inTurn(h, all.iterator(), placed -> {
            ResourceLocation id = placed.id();
            built(level, placed, wrong);
            if (first.stream().noneMatch(p -> p.box().equals(placed.box()))) return;
            // The middle of each part, and of the slope its back too.
            List<BlockPos> to = new ArrayList<>();
            for (int i = 0; i < placed.site().seats().length; i++) {
                Place.Part part = placed.place().parts().get(i);
                to.add(at(placed, i, part.wide() / 2, part.deep() / 2));
                if (id.equals(TestPlaces.SLOPE)) to.add(at(placed, i, part.wide() / 2, 0));
            }
            Set<BlockPos> walked = Walk.from(level, before(level, placed), BoundingBox.encapsulatingBoxes(placed.taken()).orElseThrow().inflatedBy(16));
            for (BlockPos at : to) if (walked.stream().noneMatch(w -> w.getX() == at.getX() && w.getZ() == at.getZ())) wrong.add("nobody gets to " + at.toShortString() + " in " + id);
        }, () -> {
            h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
            h.succeed();
        });
    }

    /** Every place the game has, made as the world is; and one gets on foot, two blocks high as the infected are, to all there is to search in it and to wherever somebody waits, but for what lies at the top of a ladder. */
    @GameTest(template = EMPTY, timeoutTicks = 12000)
    public static void everyPlaceIsBuiltWhole(GameTestHelper h) throws IOException {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        List<String> wrong = new ArrayList<>();
        for (ResourceLocation id : places(level)) {
            Plan.Placed placed = nearest(level, id);
            built(level, placed, wrong);
            Set<BlockPos> walked = Walk.from(level, before(level, placed), BoundingBox.encapsulatingBoxes(placed.taken()).orElseThrow().inflatedBy(16));
            BoundingBox box = placed.box();
            Set<BlockPos> climbed = Walk.climbing(level, walked, new BoundingBox(box.minX(), placed.site().y(), box.minZ(), box.maxX(), placed.site().y() + 32, box.maxZ()));
            for (BlockPos at : spots(level, placed)) if (climbed.stream().noneMatch(w -> w.distManhattan(at) <= 3 && Math.abs(w.getY() - at.getY()) <= 2)) wrong.add("nobody gets to " + level.getBlockState(at) + " at " + at.toShortString() + " in " + id);
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** In the rooms of the house in the hills there is their own light, for who stands there and as long as they do: not in its garden, nor under its floor. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aRoomHasItsOwnLight(GameTestHelper h) {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        Plan.Placed manor = nearest(level, ApocLand.id("manor"));
        Place.Room room = manor.place().rooms().getFirst();
        // In the frame of the place: before the piano, in the garden, under the dining room
        BlockPos in = at(manor, 0, 11, 29).atY(manor.site().y() + 11), garden = at(manor, 0, 27, 58).atY(manor.site().y() + 1), under = in.atY(manor.site().y());
        for (BlockPos at : List.of(in, garden)) level.getChunk(at);
        h.assertTrue(room.atmosphere().equals(LandAir.room(level, in)), "before the piano the light is " + LandAir.room(level, in));
        h.assertTrue(LandAir.room(level, garden) == null && LandAir.room(level, under) == null, "in the garden the light is " + LandAir.room(level, garden) + ", under the floor " + LandAir.room(level, under));
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Guest]"));
        List<Float> told = new ArrayList<>();
        try {
            LandAir.setTestScreen((to, air, strength, ticks) -> {
                if (to == player && air.equals(room.atmosphere())) told.add(strength);
            });
            for (BlockPos at : List.of(garden, in, in, garden, garden)) {
                player.setPos(at.getCenter());
                LandAir.look(player);
            }
            h.assertTrue(told.equals(List.of(1f, 0f)), "going in and out again one is told " + told);
        } finally {
            LandAir.setTestScreen(null);
        }
        h.succeed();
    }

    /** The commands tell of the plan, and the game's own puts a place down only near where the plan has it. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void thePlanIsToldByCommand(GameTestHelper h) throws Exception {
        ServerLevel level = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES);
        Plan.Placed placed = nearest(level, TestPlaces.HUT);
        CommandSourceStack from = level.getServer().createCommandSourceStack().withLevel(level).withPosition(placed.box().getCenter().getCenter()).withPermission(2).withSuppressedOutput();
        CommandDispatcher<CommandSourceStack> commands = level.getServer().getCommands().getDispatcher();
        int all = commands.execute("apoc_land places", from), small = commands.execute("apoc_land places small", from), large = commands.execute("apoc_land places large", from), middle = commands.execute("apoc_land places middle", from);
        h.assertTrue(small > 0 && middle > 0 && all == small + large + middle, all + " places, " + small + " small, " + middle + " middle, " + large + " large");
        // Cells that do not try a kind are passed over: the nearest of all it is still.
        Plan plan = Plan.of(level);
        for (ResourceLocation id : TestPlaces.all(level).keySet()) {
            double[] far = Stream.concat(plan.nearest(id, BlockPos.ZERO, 3000).stream(), plan.near(new BoundingBox(BlockPos.ZERO), 3000).stream().filter(p -> p.id().equals(id))).mapToDouble(p -> p.box().getCenter().atY(0).distSqr(BlockPos.ZERO)).toArray();
            h.assertTrue(far.length > 1 && far[0] == Arrays.stream(far).min().orElseThrow(), "the nearest " + id + " is " + Math.sqrt(far[0]) + " off, there are " + Arrays.toString(far));
        }
        for (String wrong : List.of("apoc_land goto apoc_land:nowhere", "apoc_land places huge")) try {
            commands.execute(wrong, from);
            h.fail("nobody minds /" + wrong);
        } catch (CommandSyntaxException e) {
            // As it is to be.
        }
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(TestPlaces.HUT);
        for (int off : new int[] {0, 3, 5}) {
            ChunkPos at = new ChunkPos(placed.start().x + off, placed.start().z);
            // By the plan's only start in reach, or by none.
            boolean near = Plan.of(level).near(placed.box().inflatedBy(200), 0).stream().filter(p -> p.id().equals(TestPlaces.HUT)).anyMatch(p -> p.start().getChessboardDistance(at) <= 4);
            for (LevelHeightAccessor by : List.of(level, LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()))) {
                StructureStart start = structure.generate(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().getGenerator().getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0, by, biome -> true);
                h.assertValueEqual(start.isValid(), by == level ? near : off == 0, "whether one begins " + off + " chunks off, by " + (by == level ? "command" : "the world"));
            }
        }
        h.succeed();
    }

    /** The game's own, without the tests'. */
    private static List<ResourceLocation> places(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Place.KEY).keySet().stream().sorted().toList();
    }

    /** A cell of one part, by its own columns. */
    private static BlockPos at(Plan.Placed placed, int part, int x, int z) {
        Place.Part of = placed.place().parts().get(part);
        Frame frame = placed.site().frame();
        return new BlockPos(frame.x(of.at().getX() + x, of.at().getZ() + z), placed.site().seats()[part] + of.at().getY(), frame.z(of.at().getX() + x, of.at().getZ() + z));
    }

    /** Where one comes to it: at the end of its first lead, or some blocks before the middle of its front. */
    private static BlockPos before(ServerLevel level, Plan.Placed placed) {
        List<BlockPos> line = placed.ways().isEmpty() ? List.of() : placed.ways().getFirst().line();
        Frame frame = placed.site().frame();
        int x = line.isEmpty() ? frame.x(frame.wide() / 2, frame.deep() + 4) : line.getLast().getX(), z = line.isEmpty() ? frame.z(frame.wide() / 2, frame.deep() + 4) : line.getLast().getZ();
        level.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, top(level, x, z) + 1, z);
    }

    /** All that is to be searched in a place, and where its monsters come: marked in its templates, or put there by their processors for other mods. */
    private static List<BlockPos> spots(ServerLevel level, Plan.Placed placed) throws IOException {
        List<BlockPos> all = new ArrayList<>();
        int[] drawn = placed.drawn();
        for (int i = 0; i < drawn.length; i++) {
            Place.Part part = placed.place().parts().get(i);
            if (placed.site().seats()[i] == Sites.OUT || part.templates().isEmpty()) continue;
            Place.Template its = part.templates().get(drawn[i]);
            List<BlockPos> in = new ArrayList<>();
            ListTag blocks = level.getStructureManager().getOrCreate(its.id()).save(new CompoundTag()).getList("blocks", Tag.TAG_COMPOUND);
            for (int k = 0; k < blocks.size(); k++) if (blocks.getCompound(k).getCompound("nbt").getCompound("components").contains("apoc_raid:loot")) {
                ListTag at = blocks.getCompound(k).getList("pos", Tag.TAG_INT);
                in.add(new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2)));
            }
            if (its.processors().isPresent()) {
                ResourceLocation id = its.processors().get().unwrapKey().orElseThrow().location();
                try (Reader file = level.getServer().getResourceManager().openAsReader(id.withPath("worldgen/processor_list/" + id.getPath() + ".json"))) {
                    for (JsonElement p : JsonParser.parseReader(file).getAsJsonObject().getAsJsonArray("processors")) if (p.getAsJsonObject().has("blocks")) for (JsonElement b : p.getAsJsonObject().getAsJsonArray("blocks"))
                        in.add(BlockPos.CODEC.parse(JsonOps.INSTANCE, b.getAsJsonObject().get("at")).getOrThrow());
                }
            }
            for (BlockPos p : in) all.add(at(placed, i, p.getX(), p.getZ()).above(p.getY() - part.ground() + 1));
        }
        return all;
    }

    /** There is water where its template has some, none has become ice, and no water of the ground has run into it. */
    private static void watered(ServerLevel level, ResourceLocation id, TemplatePart part, List<String> wrong) {
        // The piece's own settings are left with the chunk it was last in.
        StructurePlaceSettings whole = new StructurePlaceSettings().setRotation(part.placeSettings().getRotation());
        Map<Block, Map<BlockPos, BlockState>> drawn = new HashMap<>();
        Function<Block, Map<BlockPos, BlockState>> its = block -> drawn.computeIfAbsent(block, b -> part.template().filterBlocks(part.templatePosition(), whole, b).stream().collect(Collectors.toMap(StructureTemplate.StructureBlockInfo::pos, StructureTemplate.StructureBlockInfo::state)));
        its.apply(Blocks.WATER).keySet().stream().filter(p -> level.getFluidState(p).isEmpty()).forEach(p -> wrong.add(id + " has " + level.getBlockState(p) + " for its water at " + p.toShortString()));
        BoundingBox box = part.getBoundingBox();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = level.getBlockState(p);
            if (state.getFluidState().isEmpty()) continue;
            BlockState meant = its.apply(state.getBlock()).getOrDefault(p, its.apply(Blocks.AIR).get(p));
            if (meant != null && meant.getFluidState().isEmpty()) wrong.add(id + " has " + state + " at " + p.toShortString() + ", meant dry");
        }
    }

    /**
     * Whether a place is there whole: all its parts stand where the plan has them, on ground without a gap, none of the game's
     * grass or dirt is in them, under a roof neither, nor what our land shows where it is steep, and the land outside comes to their edges.
     */
    private static void built(ServerLevel level, Plan.Placed placed, List<String> wrong) {
        ResourceLocation id = placed.id();
        int bank = placed.site().bank(), shaped = 0, filled = 0, cliff = 0, untouched = 0;
        chunks(placed.box().inflatedBy(bank + 1)).forEach(c -> level.getChunk(c.x, c.z));
        StructureStart start = level.getChunk(placed.start().x, placed.start().z).getStartForStructure(level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id));
        if (start == null || !start.isValid()) {
            wrong.add(id + " does not begin at " + placed.start());
            return;
        }
        Ground was = Ground.of(Source.of(level));
        List<BoundingBox> pieces = start.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
        if (pieces.size() != placed.place().parts().size() + placed.heralds().size() + Stream.concat(placed.ways().stream(), placed.tracks().stream()).mapToInt(w -> w.boxes().size()).sum()) wrong.add(id + " has " + pieces.size() + " pieces");
        // Kept in the chunk and read again it is the same.
        StructurePieceSerializationContext context = StructurePieceSerializationContext.fromLevel(level);
        StructureStart read = StructureStart.loadStaticStart(context, start.createTag(context, placed.start()), level.getSeed());
        if (read == null || !read.createTag(context, placed.start()).equals(start.createTag(context, placed.start())) || !read.getPieces().stream().map(StructurePiece::getBoundingBox).toList().equals(pieces)) wrong.add(id + " is not itself when it is read again");
        Rims rims = placed.rims();
        for (int i = 0; i < placed.site().seats().length; i++) {
            BoundingBox box = pieces.get(i);
            int seat = placed.site().seats()[i] + placed.place().parts().get(i).at().getY();
            if (box.minY() != seat - placed.place().parts().get(i).ground() + 1) wrong.add(id + " has a part at " + box + ", not at " + seat);
            // Whoever built it left nothing of a steep slope there but what he brought himself.
            StructureTemplate its = level.getStructureManager().getOrCreate(placed.place().parts().get(i).templates().get(placed.drawn()[i]).id());
            Set<Block> steep = TestLand.steep(level);
            steep.removeIf(b -> !its.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), b).isEmpty());
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState state = level.getBlockState(p);
                // Lumps of dirt the game puts into any rock, later: where nobody sees them they may be.
                if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) && Direction.stream().anyMatch(d -> !level.getBlockState(p.relative(d)).isSolidRender(level, p.relative(d)))) wrong.add(id + " shows the game's " + state.getBlock() + " at " + p.toShortString());
                if (steep.contains(state.getBlock())) wrong.add(id + " has " + state.getBlock() + " of a slope in it at " + p.toShortString());
            }
            watered(level, id, (TemplatePart) start.getPieces().get(i), wrong);
            for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
                int land = was.floor(x, z);
                if (land < box.minY() - 1) filled++;
                for (int y = Math.max(land + 1, box.minY() - 32); y < box.minY(); y++) if (!level.getBlockState(new BlockPos(x, y, z)).blocksMotion()) wrong.add("a gap under " + id + " at " + x + ", " + y + ", " + z);
            }
        }
        BoundingBox round = placed.box().inflatedBy(bank);
        for (int x = round.minX(); x <= round.maxX(); x++) for (int z = round.minZ(); z <= round.maxZ(); z++) {
            int[] range = rims.holds(x, z) ? null : rims.range(x, z, bank);
            if (range == null) continue;
            int top = top(level, x, z);
            BlockState on = level.getBlockState(new BlockPos(x, top, z));
            if (!level.getFluidState(new BlockPos(x, top + 1, z)).isEmpty() || !on.is(CoverFeature.GROUND) && !on.is(GroundFeature.EARTH)) continue;
            // Nor is the ice of a frozen sea land.
            if (on.is(BlockTags.ICE) && !level.getFluidState(new BlockPos(x, top - 1, z)).isEmpty()) continue;
            int land = was.floor(x, z);
            // No earth is heaped up from the foot of a cliff; a way may run on some.
            int column = x, row = z, away = pieces.stream().limit(placed.site().seats().length).mapToInt(b -> (int) Math.hypot(Math.max(0, Math.max(b.minX() - column, column - b.maxX())), Math.max(0, Math.max(b.minZ() - row, row - b.maxZ())))).min().orElseThrow();
            if (!placed.contour().near(x, z, Track.SHOULDER) && top - land > bank + 1 - away) wrong.add("beside " + id + " the land is at " + top + " for " + range[0] + " to " + range[1] + " at " + x + ", " + z + ", was at " + land);
            // Where it is too steep to be met it has come nearer at least.
            if (top < range[0] || top > range[1]) {
                cliff++;
                // Beside a way of its own the land is as high as the way.
                if (top == land && !placed.contour().near(x, z, Track.SHOULDER)) untouched++;
            }
            if (top != land) shaped++;
        }
        // Out of a ravine a column may have come up to where it was before that was cut.
        if (untouched > 3) wrong.add("beside " + id + " " + untouched + " columns do not meet it, and nobody touched them");
        LOG.info("{} at {}, turned {}: bank {}, {} columns filled under it, {} shaped round it, {} of a cliff, {} heralds", id, placed.box().getCenter().atY(placed.site().y()).toShortString(), placed.site().frame().turn(), bank, filled, shaped, cliff, placed.heralds().size());
    }

    /** Made from one end and from the other, a place and the land shaped round it are the same; but for leaves and what grows, as anywhere. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aPlaceIsTheSameWhicheverChunkIsFirst(GameTestHelper h) {
        ServerLevel one = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES), other = TestPlaces.level(h.getLevel().getServer(), TestLand.PLACES_OTHER);
        List<String> wrong = new ArrayList<>();
        for (ResourceLocation id : List.of(TestPlaces.SLOPE, TestPlaces.OWN, TestPlaces.WALLED)) {
            Plan.Placed placed = nearest(one, id);
            BoundingBox round = placed.box().inflatedBy(Rims.BANK + 2);
            List<ChunkPos> chunks = Stream.concat(Stream.of(round), placed.taken().stream()).flatMap(b -> chunks(b).stream()).distinct().toList();
            chunks.forEach(c -> one.getChunk(c.x, c.z));
            chunks.reversed().forEach(c -> other.getChunk(c.x, c.z));
            int same = 0;
            for (StructurePiece piece : one.getChunk(placed.start().x, placed.start().z).getStartForStructure(one.registryAccess().registryOrThrow(Registries.STRUCTURE).get(id)).getPieces()) {
                BoundingBox box = piece.getBoundingBox();
                if (piece instanceof TrackPiece) {
                    // Of a way only the ground and what lies on it.
                    for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) for (int up = 0; up <= 1; up++) {
                        BlockPos a = new BlockPos(x, top(one, x, z) + up, z), b = new BlockPos(x, top(other, x, z) + up, z);
                        if (a.equals(b) && (one.getBlockState(a) == other.getBlockState(b) || !one.getBlockState(a).blocksMotion() && !other.getBlockState(b).blocksMotion() || !one.getBlockState(a).is(CoverFeature.GROUND))) same++;
                        else wrong.add("on a way to " + id + " there is " + one.getBlockState(a) + " at " + a.toShortString() + " and " + other.getBlockState(b) + " at " + b.getY());
                    }
                    continue;
                }
                for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                    BlockState a = one.getBlockState(at), b = other.getBlockState(at);
                    if (a == b) same++;
                    else if (a.blocksMotion() && !a.is(Trees.TREES) || b.blocksMotion() && !b.is(Trees.TREES)) wrong.add(id + " has " + a + " and " + b + " at " + at.toShortString());
                }
            }
            // Outside the ground alone: what the game puts into the rock is never the same.
            for (int x = round.minX(); x <= round.maxX(); x++) for (int z = round.minZ(); z <= round.maxZ(); z++) {
                BlockPos a = new BlockPos(x, top(one, x, z), z), b = new BlockPos(x, top(other, x, z), z);
                if (a.equals(b) && (one.getBlockState(a) == other.getBlockState(b) || !one.getBlockState(a).is(CoverFeature.GROUND))) same++;
                else wrong.add("beside " + id + " the land is " + one.getBlockState(a) + " at " + a.toShortString() + " and " + other.getBlockState(b) + " at " + b.getY());
            }
            LOG.info("{} made both ways round: {} blocks alike, {} not", id, same, wrong.size());
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + ": " + String.join("; ", wrong.stream().limit(12).toList()));
        h.succeed();
    }

    /** All a place needs besides itself is there: its structure, asked for by the set; its templates, as large as its data has them; and what the other mods and the languages say of it. */
    @GameTest(template = EMPTY)
    public static void everyPlaceIsKnownToAll(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<ResourceLocation> places = places(level);
        List<String> wrong = new ArrayList<>();
        ResourceManager files = level.getServer().getResourceManager();
        for (ResourceLocation id : places) {
            Place place = level.registryAccess().registryOrThrow(Place.KEY).get(id);
            Holder<Structure> its = structures.getHolder(id).orElse(null);
            if (its == null || !(its.value() instanceof PlaceStructure s) || !s.place().equals(id)) {
                wrong.add(id + " has no structure");
                continue;
            }
            StructureSet set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(ApocLand.id("places"));
            if (set == null || set.structures().stream().noneMatch(e -> e.structure().equals(its))) wrong.add("nobody asks where " + id + " begins");
            boolean small = place.size() == Place.Size.SMALL;
            for (Map.Entry<String, Boolean> tag : Map.of("apoc_raid:renewed", true, "apoc_ark:unmarked", small, "apoc_ark:unnamed", !small, "apoc_land:under_trees", place.trees() == Place.Trees.UNDER).entrySet())
                if (its.is(TagKey.create(Registries.STRUCTURE, ResourceLocation.parse(tag.getKey()))) != tag.getValue()) wrong.add(id + (tag.getValue() ? " is not in " : " is in ") + tag.getKey());
            try (Reader worth = files.openAsReader(ApocLand.id("apoc_raid/loot_value/wild.json"))) {
                if (!JsonParser.parseReader(worth).getAsJsonObject().getAsJsonObject("structures").has(id.toString())) wrong.add("nothing says how much there is to find in " + id);
            }
            for (String lang : List.of("en_us", "zh_cn")) try (Reader told = new InputStreamReader(PlaceGameTests.class.getResourceAsStream("/assets/apoc_land/lang/" + lang + ".json"), StandardCharsets.UTF_8)) {
                if (!JsonParser.parseReader(told).getAsJsonObject().has("structure.apoc_land." + id.getPath())) wrong.add(id + " has no name in " + lang);
            }
            for (Place.Part part : place.parts()) for (Place.Template t : part.templates()) {
                Vec3i size = level.getStructureManager().get(t.id()).map(StructureTemplate::getSize).orElse(Vec3i.ZERO);
                if (size.getX() != part.wide() || size.getZ() != part.deep()) wrong.add(t.id() + " is " + size.toShortString() + ", not " + part.wide() + " by " + part.deep());
            }
            for (Place.Herald herald : place.heralds()) if (level.getStructureManager().get(herald.piece()).isEmpty()) wrong.add("there is no " + herald.piece());
        }
        LOG.info("places of the wild: {}", places);
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    private static String ms(double of) {
        return String.format(java.util.Locale.ROOT, "%.3f", of);
    }
}
