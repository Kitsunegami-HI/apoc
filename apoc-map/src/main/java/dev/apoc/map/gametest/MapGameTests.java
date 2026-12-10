package dev.apoc.map.gametest;

import dev.apoc.map.ApocMap;
import dev.apoc.map.MapConfig;
import dev.apoc.map.ShardPos;
import dev.apoc.map.Silhouette;
import dev.apoc.map.Silhouettes;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSample;
import dev.apoc.map.TerrainSummary;
import dev.apoc.map.TerrainTile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Server-side checks of apoc-map. Run with {@code ./gradlew :apoc-map:runGameTestServer}. */
@GameTestHolder(ApocMap.MODID)
@PrefixGameTestTemplate(false)
public final class MapGameTests {
    private static final String EMPTY = "gametest/empty";
    /** 24 × 8 × 24 of air on the flat test world's grass. */
    private static final String FIELD = "gametest/field";
    /** Far from every test and never generated: the GameTest world only generates where tests stand. */
    private static final int FAR = 40_000;

    /** The library loads on its own, next to apoc-lib only. */
    @GameTest(template = EMPTY)
    public static void loads(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMap.MODID), "apoc_map is not loaded");
        h.succeed();
    }

    /**
     * Two 4 × 4 sample cells in the field: a gold platform three high, and a stone basin of water three deep. Returns
     * the absolute north-west column of the platform; the basin's is 8 blocks east.
     */
    private static BlockPos buildCells(GameTestHelper h) {
        BlockPos corner = h.absolutePos(new BlockPos(1, 0, 2));
        int ax = Math.floorDiv(corner.getX() + 3, 4) * 4, az = Math.floorDiv(corner.getZ() + 3, 4) * 4, y = corner.getY();
        ServerLevel level = h.getLevel();
        for (int dz = 0; dz < 4; dz++) {
            for (int dx = 0; dx < 4; dx++) {
                for (int dy = 0; dy < 3; dy++) level.setBlock(new BlockPos(ax + dx, y + dy, az + dz), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        int wx = ax + 8;
        for (int dz = -1; dz <= 4; dz++) {
            for (int dx = -1; dx <= 4; dx++) {
                boolean wall = dx == -1 || dx == 4 || dz == -1 || dz == 4;
                for (int dy = 0; dy < 4; dy++) {
                    Block block = wall || dy == 0 ? Blocks.STONE : Blocks.WATER;
                    level.setBlock(new BlockPos(wx + dx, y + dy, az + dz), block.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        return new BlockPos(ax, y, az);
    }

    /** Ticks a test waits for surveys at most: at least 10 seconds of real time, see {@link #succeedWhen}. */
    private static final int WAIT_TICKS = 2000;

    /**
     * {@link GameTestHelper#succeedWhen}, resting 5 ms of real time after a tick the check did not pass. The GameTest
     * server runs its ticks back to back, so a timeout in ticks alone may be over in a fraction of a second, while a
     * survey reads and encodes on background threads: with every module's server running at once, those did not get
     * their turn in time.
     */
    private static void succeedWhen(GameTestHelper h, Runnable check) {
        h.succeedWhen(() -> {
            try {
                check.run();
            } catch (GameTestAssertException e) {
                LockSupport.parkNanos(5_000_000L);
                throw e;
            }
        });
    }

    /** Waits for a survey, then checks its report. */
    private static void whenSurveyed(GameTestHelper h, CompletableFuture<SurveyReport> survey, Consumer<SurveyReport> check) {
        succeedWhen(h, () -> {
            h.assertTrue(survey.isDone(), "the survey has not finished");
            check.accept(survey.join());
        });
    }

    private static void assertSample(GameTestHelper h, Optional<TerrainSample> sample, int height, MapColor colour, int depth, String what) {
        h.assertTrue(sample.isPresent(), what + ": no sample");
        TerrainSample s = sample.get();
        h.assertTrue(s.height() == height && s.colour() == colour.id && s.depth() == depth,
                what + ": expected height " + height + ", colour " + colour.id + ", depth " + depth + "; got " + s);
    }

    /** Loaded chunks are read on the main thread: heights, map colours and water depth come out as built. */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void surveysLoadedChunks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos gold = buildCells(h);
        BlockPos water = gold.offset(8, 0, 0);
        ChunkPos a = new ChunkPos(gold), b = new ChunkPos(water);
        whenSurveyed(h, TerrainSummary.survey(level, a, b), r -> {
            h.assertTrue(r.fromLoaded() == r.chunks() && r.fromSaved() == 0, "expected only loaded chunks: " + r);
            assertSample(h, TerrainSummary.sampleAt(level, gold.getX(), gold.getZ()), gold.getY() + 3, MapColor.GOLD, 0, "gold platform");
            assertSample(h, TerrainSummary.sampleAt(level, water.getX() + 3, water.getZ() + 3), water.getY() + 4, MapColor.WATER, 3, "water basin");
            h.assertTrue(TerrainSummary.surveyed(level, a) && TerrainSummary.surveyed(level, b), "chunks not marked surveyed");
            h.assertTrue(TerrainSummary.coverage(level, a, a) == 1f, "coverage of a surveyed chunk is not 1");
            TerrainTile coarse = TerrainSummary.tile(level, ShardPos.of(a), 2);
            h.assertTrue(coarse != null && coarse.surveyed(a.x - ShardPos.of(a).minChunkX(), a.z - ShardPos.of(a).minChunkZ()),
                    "the coarse tile does not hold the chunk");
        });
    }

    /**
     * A chunk that is not loaded is read from its saved data off the main thread, and gives the same samples as the
     * loaded chunk it was saved from; a chunk saved part-way through generation is left alone.
     */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void surveysSavedChunks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos gold = buildCells(h);
        LevelChunk source = level.getChunkAt(gold);
        int shift = FAR + 100 * (h.absolutePos(BlockPos.ZERO).getX() & 0xFF);
        ChunkPos copy = new ChunkPos(source.getPos().x + shift, source.getPos().z + shift);
        ChunkPos unfinished = new ChunkPos(copy.x + 1, copy.z);
        h.assertTrue(level.getChunkSource().getChunkNow(copy.x, copy.z) == null, "the copy's place is loaded");
        CompoundTag tag = ChunkSerializer.write(level, source);
        tag.putInt("xPos", copy.x);
        tag.putInt("zPos", copy.z);
        level.getChunkSource().chunkMap.write(copy, tag);
        CompoundTag partial = tag.copy();
        partial.putString("Status", "minecraft:features");
        level.getChunkSource().chunkMap.write(unfinished, partial);
        // Onto the disk: the storage would otherwise answer from the copies it has yet to write.
        level.getChunkSource().chunkMap.flushWorker();
        int bx = gold.getX() + shift * 16, bz = gold.getZ() + shift * 16;
        whenSurveyed(h, TerrainSummary.survey(level, copy, unfinished), r -> {
            h.assertTrue(r.fromSaved() == 1 && r.notFull() == 1 && r.fromLoaded() == 0, "expected one saved and one unfinished chunk: " + r);
            assertSample(h, TerrainSummary.sampleAt(level, bx, bz), gold.getY() + 3, MapColor.GOLD, 0, "gold platform read from disk");
            h.assertTrue(level.getChunkSource().getChunkNow(copy.x, copy.z) == null, "the survey loaded the chunk");
            h.assertFalse(TerrainSummary.surveyed(level, unfinished), "an unfinished chunk was surveyed");
        });
    }

    /** Surveying where nothing was generated generates nothing. */
    @GameTest(template = EMPTY, timeoutTicks = WAIT_TICKS)
    public static void neverGenerates(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Path regions = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region");
        // The development test world is kept between runs: start where no region file exists yet.
        int shift = FAR + 100 * (h.absolutePos(BlockPos.ZERO).getX() & 0xFF);
        while (Files.exists(regions.resolve("r." + (-shift >> 5) + "." + (-shift >> 5) + ".mca"))) shift += 64;
        ChunkPos from = new ChunkPos(-shift, -shift), to = new ChunkPos(-shift + 1, -shift + 1);
        Path region = regions.resolve("r." + (from.x >> 5) + "." + (from.z >> 5) + ".mca");
        whenSurveyed(h, TerrainSummary.survey(level, from, to), r -> {
            h.assertTrue(r.notGenerated() == 4 && r.surveyed() == 0, "expected four chunks that were never generated: " + r);
            // No region file: nothing was saved there, and asking the storage did not make an empty one either.
            h.assertFalse(Files.exists(region), "a region file was made");
            for (int z = from.z; z <= to.z; z++) {
                for (int x = from.x; x <= to.x; x++) {
                    h.assertTrue(level.getChunkSource().getChunkNow(x, z) == null, "chunk " + x + "," + z + " was loaded");
                }
            }
            h.assertTrue(TerrainSummary.coverage(level, from, to) == 0f, "coverage where nothing was surveyed is not 0");
            h.assertTrue(TerrainSummary.tile(level, ShardPos.of(from), 0) == null, "a shard was made for nothing");
        });
    }

    /** Surveying a chunk again after it changed replaces its samples. */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void followsChanges(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos gold = buildCells(h);
        ChunkPos chunk = new ChunkPos(gold);
        CompletableFuture<SurveyReport> first = TerrainSummary.survey(level, chunk, chunk);
        @SuppressWarnings("unchecked") CompletableFuture<SurveyReport>[] second = new CompletableFuture[1];
        succeedWhen(h, () -> {
            h.assertTrue(first.isDone(), "the first survey has not finished");
            if (second[0] == null) {
                for (int dz = 0; dz < 4; dz++) {
                    for (int dx = 0; dx < 4; dx++) {
                        for (int dy = 3; dy < 5; dy++) level.setBlock(gold.offset(dx, dy, dz), Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                second[0] = TerrainSummary.survey(level, chunk, chunk);
            }
            h.assertTrue(second[0].isDone(), "the second survey has not finished");
            assertSample(h, TerrainSummary.sampleAt(level, gold.getX(), gold.getZ()), gold.getY() + 5, MapColor.DIAMOND, 0, "raised platform");
        });
    }

    /**
     * The passive survey: a tracked dimension (the overworld, by the config's default) surveys a changed chunk when it
     * is saved. Saved with flushing: an ordinary save skips a chunk saved in the last 10 seconds, which the GameTest
     * server, running ticks without waiting, never reaches.
     */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void followsSavedChanges(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.assertTrue(MapConfig.dimensions().contains("minecraft:overworld"), "the config does not track the overworld by default");
        BlockPos gold = buildCells(h);
        ChunkPos chunk = new ChunkPos(gold);
        CompletableFuture<SurveyReport> first = TerrainSummary.survey(level, chunk, chunk);
        boolean[] raised = {false};
        succeedWhen(h, () -> {
            h.assertTrue(first.isDone(), "the first survey has not finished");
            if (!raised[0]) {
                raised[0] = true;
                for (int dz = 0; dz < 4; dz++) {
                    for (int dx = 0; dx < 4; dx++) {
                        for (int dy = 3; dy < 6; dy++) level.setBlock(gold.offset(dx, dy, dz), Blocks.EMERALD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                level.getChunkSource().save(true);
            }
            assertSample(h, TerrainSummary.sampleAt(level, gold.getX(), gold.getZ()), gold.getY() + 6, MapColor.EMERALD, 0, "platform raised and saved");
        });
    }

    /** A silhouette's column: lowest and highest block, and the map colour of the lowest. */
    private static void assertColumn(GameTestHelper h, Silhouette s, BlockPos at, int low, int high, MapColor colour, String what) {
        int cx = (at.getX() - s.minX()) / Silhouette.CELL, cz = (at.getZ() - s.minZ()) / Silhouette.CELL;
        h.assertTrue(!s.empty(cx, cz), what + ": the column is empty");
        h.assertTrue(s.bottom(cx, cz) == low && s.top(cx, cz) == high && s.colour(cx, cz) == colour.id,
                what + ": expected " + low + " to " + high + ", colour " + colour.id + "; got " + s.bottom(cx, cz) + " to " + s.top(cx, cz) + ", colour " + s.colour(cx, cz));
    }

    /** An id of this test run's own: the development test world, and the silhouettes stored in it, outlive a run. */
    private static ResourceLocation silhouetteId(GameTestHelper h, String name) {
        BlockPos o = h.absolutePos(BlockPos.ZERO);
        return ApocMap.id("gametest/" + name + "_" + o.getX() + "_" + o.getZ());
    }

    private static Silhouette joined(GameTestHelper h, CompletableFuture<Silhouette> sampling, String what) {
        h.assertTrue(sampling.isDone(), what + " has not finished");
        return sampling.join();
    }

    /**
     * A hull sampled as a silhouette: from a gap above the ground, with its lowest and highest blocks and the colour of
     * its underside. Sampled again unchanged it keeps its version; changed, it gets a new one, and both the server's
     * answer and the file have it.
     */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void samplesSilhouettes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ResourceLocation id = silhouetteId(h, "hull");
        BlockPos hull = h.absolutePos(new BlockPos(4, 3, 4));
        // A 6 × 4 deck of gold, emerald on top of its west end: the gold is what the ground sees.
        for (int dz = 0; dz < 4; dz++) {
            for (int dx = 0; dx < 6; dx++) level.setBlock(hull.offset(dx, 0, dz), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int dx = 0; dx < 2; dx++) level.setBlock(hull.offset(dx, 2, dz), Blocks.EMERALD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // The box ends above the ground, and is wider than the hull.
        BoundingBox box = BoundingBox.fromCorners(hull.offset(-2, -1, -2), hull.offset(9, 4, 9));
        CompletableFuture<Silhouette> first = Silhouettes.sample(level, box, id);
        CompletableFuture<?>[] later = new CompletableFuture<?>[2];
        succeedWhen(h, () -> {
            Silhouette s = joined(h, first, "the first sampling");
            h.assertTrue(s.filled() == 3 * 2, "expected 6 columns, got " + s.filled());
            assertColumn(h, s, hull, hull.getY(), hull.getY() + 2, MapColor.GOLD, "the tower's column");
            assertColumn(h, s, hull.offset(4, 0, 2), hull.getY(), hull.getY(), MapColor.GOLD, "the deck's column");
            h.assertTrue(s.empty(0, 0), "a column beside the hull is not empty");
            if (later[0] == null) later[0] = Silhouettes.sample(level, box, id);
            @SuppressWarnings("unchecked") Silhouette same = joined(h, (CompletableFuture<Silhouette>) later[0], "the second sampling");
            h.assertTrue(same.version() == s.version(), "unchanged, but version " + s.version() + " became " + same.version());
            if (later[1] == null) {
                level.setBlock(hull.offset(4, 3, 2), Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                later[1] = Silhouettes.sample(level, box, id);
            }
            @SuppressWarnings("unchecked") Silhouette changed = joined(h, (CompletableFuture<Silhouette>) later[1], "the third sampling");
            h.assertTrue(changed.version() == s.version() + 1, "changed, but version " + s.version() + " became " + changed.version());
            assertColumn(h, changed, hull.offset(4, 0, 2), hull.getY(), hull.getY() + 3, MapColor.GOLD, "the raised column");
            h.assertTrue(Silhouettes.get(level.getServer(), id).filter(k -> k.version() == changed.version()).isPresent(), "the server does not know the new one");
            Path file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("data/apoc_map/silhouettes/" + id.getNamespace() + "/" + id.getPath() + ".sil");
            try {
                h.assertTrue(Silhouette.decode(Files.readAllBytes(file)).sameShape(changed), "the file does not hold the new one");
            } catch (IOException e) {
                h.fail("the silhouette's file: " + e);
            }
        });
    }

    /** A silhouette of chunks on disk reads them there without loading them; where nothing was generated, it is empty and generates nothing. */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void silhouettesNeverLoadChunks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos gold = buildCells(h);
        LevelChunk source = level.getChunkAt(gold);
        // Clear of the chunks the other tests put on disk.
        int shift = 2 * FAR + 100 * (h.absolutePos(BlockPos.ZERO).getX() & 0xFF);
        ChunkPos copy = new ChunkPos(source.getPos().x + shift, source.getPos().z + shift);
        h.assertTrue(level.getChunkSource().getChunkNow(copy.x, copy.z) == null, "the copy's place is loaded");
        CompoundTag tag = ChunkSerializer.write(level, source);
        tag.putInt("xPos", copy.x);
        tag.putInt("zPos", copy.z);
        level.getChunkSource().chunkMap.write(copy, tag);
        level.getChunkSource().chunkMap.flushWorker();
        BlockPos there = gold.offset(shift * 16, 0, shift * 16);
        CompletableFuture<Silhouette> saved = Silhouettes.sample(level, BoundingBox.fromCorners(there, there.offset(1, 5, 1)), silhouetteId(h, "saved"));

        Path regions = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region");
        int away = 3 * FAR + 100 * (h.absolutePos(BlockPos.ZERO).getX() & 0xFF);
        while (Files.exists(regions.resolve("r." + (-away >> 5) + "." + (-away >> 5) + ".mca"))) away += 64;
        ChunkPos never = new ChunkPos(-away, -away);
        Path region = regions.resolve("r." + (never.x >> 5) + "." + (never.z >> 5) + ".mca");
        BlockPos corner = never.getWorldPosition().atY(gold.getY());
        CompletableFuture<Silhouette> nothing = Silhouettes.sample(level, BoundingBox.fromCorners(corner, corner.offset(15, 20, 15)), silhouetteId(h, "nothing"));
        succeedWhen(h, () -> {
            Silhouette s = joined(h, saved, "sampling the saved chunk");
            assertColumn(h, s, there, gold.getY(), gold.getY() + 2, MapColor.GOLD, "the platform read from disk");
            h.assertTrue(level.getChunkSource().getChunkNow(copy.x, copy.z) == null, "sampling loaded the saved chunk");
            h.assertTrue(joined(h, nothing, "sampling nothing").filled() == 0, "something was found where nothing was generated");
            h.assertTrue(level.getChunkSource().getChunkNow(never.x, never.z) == null, "sampling generated a chunk");
            h.assertFalse(Files.exists(region), "a region file was made");
        });
    }
}
