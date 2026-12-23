package dev.apoc.land.gametest;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.land.ApocLand;
import dev.apoc.land.place.Ground;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.Sited;
import dev.apoc.land.place.Source;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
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

    private static String ms(double of) {
        return String.format(java.util.Locale.ROOT, "%.2f", of);
    }
}
