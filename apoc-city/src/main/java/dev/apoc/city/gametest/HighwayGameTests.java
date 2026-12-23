package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import mcjty.lostcities.worldgen.highway.HighwayRoute;
import mcjty.lostcities.worldgen.highway.HubKey;
import mcjty.lostcities.worldgen.highway.IntercityHighwayPlanner;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The highways between the towns, as whoever builds in the land is told of them: nothing here is built. */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class HighwayGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    /** How far to each side of the place looked at, in chunks. */
    private static final int LOOK = 96;
    /** The middle of land no other test asks about: no highway is planned there yet. */
    private static final ChunkPos FAR = new ChunkPos(3000, 3000);
    /** How many places along the highways each building is tried at. */
    private static final int PLACES = 8;

    private HighwayGameTests() {}

    /** Every chunk round {@code middle} that a highway is planned through, from there or from further off. */
    private static Set<ChunkPos> planned(ServerLevel level, ChunkPos middle) {
        IntercityHighwayPlanner planner = Towns.of(level).getHighwayPlanner();
        HubKey first = planner.getPlanningCell(middle.x - LOOK, middle.z - LOOK), last = planner.getPlanningCell(middle.x + LOOK, middle.z + LOOK);
        int more = planner.settings().hubSearchRadiusCells();
        Set<ChunkPos> chunks = new HashSet<>();
        for (int x = first.planningCellX() - more; x <= last.planningCellX() + more; x++) for (int z = first.planningCellZ() - more; z <= last.planningCellZ() + more; z++)
            for (HighwayRoute route : planner.getOwnedRoutes(new HubKey(x, z)))
                route.segments().forEach(s -> ChunkPos.rangeClosed(new ChunkPos(s.startX(), s.startZ()), new ChunkPos(s.endX(), s.endZ())).forEach(chunks::add));
        chunks.removeIf(c -> c.getChessboardDistance(middle) > LOOK);
        return chunks;
    }

    /**
     * World generation is told of a highway where one is planned, in town and out, and nowhere else; on its own threads, many
     * asking at once, and before anything is planned there, so that the planning is done for many at once too.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void aHighwayIsKnownWhereItRuns(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        TownQuery towns = TownQuery.get();
        long began = System.nanoTime();
        List<CompletableFuture<List<ChunkPos>>> rows = new ArrayList<>();
        for (int row = -LOOK; row <= LOOK; row++) {
            int z = FAR.z + row;
            rows.add(CompletableFuture.supplyAsync(() -> ChunkPos.rangeClosed(new ChunkPos(FAR.x - LOOK, z), new ChunkPos(FAR.x + LOOK, z)).filter(c -> towns.isRoad(generator, c)).toList(), Util.backgroundExecutor()));
        }
        Set<ChunkPos> told = new HashSet<>();
        rows.forEach(r -> told.addAll(r.join()));
        long took = System.nanoTime() - began;
        Set<ChunkPos> planned = planned(level, FAR);
        long out = planned.stream().filter(c -> !towns.isTown(level, c)).count();
        LOG.info("Highways through {} of {} chunks, {} of them out of town; asked in {} ms", told.size(), (2 * LOOK + 1) * (2 * LOOK + 1), out, took / 1_000_000);
        h.assertTrue(out > 0 && out < planned.size(), "of " + planned.size() + " chunks with a highway " + out + " are out of town");
        long wrong = Stream.concat(told.stream().filter(c -> !planned.contains(c)), planned.stream().filter(c -> !told.contains(c))).count();
        h.assertTrue(wrong == 0, "of " + planned.size() + " chunks with a highway " + told.size() + " are told of, and " + wrong + " are told wrong");
        ChunkPos one = planned.iterator().next();
        h.assertTrue(!towns.isRoad(h.getLevel().registryAccess().registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator(), one),
                "a highway in a world that is not there");
        h.succeed();
    }

    /** None of the world's fixed buildings, those of apoc-facility, is put where a highway runs, wherever along it one would come; beside it some are. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void noBuildingStandsOnAHighway(GameTestHelper h) {
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        LevelHeightAccessor heights = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        Set<ChunkPos> planned = planned(level, ChunkPos.ZERO);
        // Out on dry land, some way from each other.
        List<ChunkPos> places = new ArrayList<>();
        planned.stream().sorted((a, b) -> a.x != b.x ? a.x - b.x : a.z - b.z)
                .filter(c -> ChunkPos.rangeClosed(c, 4).noneMatch(n -> TownQuery.get().isTown(level, n)))
                .filter(c -> generator.getBaseHeight(c.getMiddleBlockX(), c.getMiddleBlockZ(), Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState()) > level.getSeaLevel())
                .forEach(c -> { if (places.size() < PLACES && places.stream().allMatch(p -> p.getChessboardDistance(c) > 6)) places.add(c); });
        h.assertValueEqual(places.size(), PLACES, "places along the highways");
        int stand = 0;
        List<String> on = new ArrayList<>();
        for (Holder.Reference<Structure> kind : access.registryOrThrow(Registries.STRUCTURE).holders().filter(s -> s.key().location().getNamespace().equals("apoc_facility")).toList()) {
            for (ChunkPos at : places) {
                StructureStart start = kind.value().generate(access, generator, generator.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0, heights, biome -> true);
                if (!start.isValid()) continue;
                stand++;
                for (StructurePiece piece : start.getPieces()) {
                    BoundingBox box = piece.getBoundingBox();
                    ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).filter(planned::contains).findFirst()
                            .ifPresent(c -> on.add(kind.key().location().getPath() + " " + box + " on the highway at chunk " + c));
                }
            }
        }
        LOG.info("Of the buildings tried at {} places along the highways {} stand, {} of their pieces on one", places, stand, on.size());
        h.assertTrue(on.isEmpty(), on.size() + " pieces of buildings on a highway: " + on.stream().limit(4).toList());
        h.assertTrue(stand > 0, "no building at all by a highway");
        h.succeed();
    }
}
