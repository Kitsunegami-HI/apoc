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

    private static Silhouette joined(GameTestHelper h, CompletableFuture<Silhouette> sampling, String what) {
        h.assertTrue(sampling.isDone(), what + " has not finished");
        return sampling.join();
    }

    /**
     * A hull sampled as a silhouette: from a gap above the ground, with its lowest and highest blocks and the colour of
     * its underside. Sampled again unchanged it keeps its version; changed, it gets a new one, which the server then has.
     */
    @GameTest(template = FIELD, timeoutTicks = WAIT_TICKS)
    public static void samplesSilhouettes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ResourceLocation id = ApocMap.id("gametest/hull");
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
            h.assertTrue(Silhouettes.get(id).filter(k -> k.version() == changed.version()).isPresent(), "the server does not know the new one");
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
        CompletableFuture<Silhouette> saved = Silhouettes.sample(level, BoundingBox.fromCorners(there, there.offset(1, 5, 1)), ApocMap.id("gametest/saved"));

        Path regions = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region");
        int away = 3 * FAR + 100 * (h.absolutePos(BlockPos.ZERO).getX() & 0xFF);
        while (Files.exists(regions.resolve("r." + (-away >> 5) + "." + (-away >> 5) + ".mca"))) away += 64;
        ChunkPos never = new ChunkPos(-away, -away);
        Path region = regions.resolve("r." + (never.x >> 5) + "." + (never.z >> 5) + ".mca");
        BlockPos corner = never.getWorldPosition().atY(gold.getY());
        CompletableFuture<Silhouette> nothing = Silhouettes.sample(level, BoundingBox.fromCorners(corner, corner.offset(15, 20, 15)), ApocMap.id("gametest/nothing"));
        succeedWhen(h, () -> {
            Silhouette s = joined(h, saved, "sampling the saved chunk");
            assertColumn(h, s, there, gold.getY(), gold.getY() + 2, MapColor.GOLD, "the platform read from disk");
            h.assertTrue(level.getChunkSource().getChunkNow(copy.x, copy.z) == null, "sampling loaded the saved chunk");
            h.assertTrue(joined(h, nothing, "sampling nothing").filled() == 0, "something was found where nothing was generated");
            h.assertTrue(level.getChunkSource().getChunkNow(never.x, never.z) == null, "sampling generated a chunk");
            h.assertFalse(Files.exists(region), "a region file was made");
        });
    }

    /**
     * Land nobody surveyed is estimated from the generator: here the flat test world's own layers, the same as the ground
     * the test stands on, far from anything generated, generating nothing and loading nothing.
     */
    @GameTest(template = EMPTY, timeoutTicks = WAIT_TICKS)
    public static void estimatesTheFlatWorld(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos here = h.absolutePos(BlockPos.ZERO);
        int shift = FAR + 100 * (here.getX() & 0xFF);
        ShardPos far = ShardPos.ofChunk(-shift, shift);
        // What the generator itself makes there, by its own code.
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int surface = generator.getBaseHeight(far.minBlockX(), far.minBlockZ(), net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, level, random);
        MapColor top = generator.getBaseColumn(far.minBlockX(), far.minBlockZ(), level, random).getBlock(surface - 1).getMapColor(level, here);
        CompletableFuture<TerrainTile> estimate = TerrainSummary.estimate(level, far, 3);
        succeedWhen(h, () -> {
            h.assertTrue(estimate.isDone(), "the estimate has not been worked out");
            TerrainTile t = estimate.join();
            h.assertTrue(t.lod() == 3 && t.surveyedChunks() == 0, "an estimate surveys no chunk: " + t);
            for (int z = 0; z < t.side(); z += 7) {
                for (int x = 0; x < t.side(); x += 7) {
                    h.assertTrue(t.known(x, z) && t.height(x, z) == surface && t.colour(x, z) == top.id,
                            "sample " + x + "," + z + ": " + t.height(x, z) + "/" + t.colour(x, z) + ", the generator gives " + surface + "/" + top.id);
                }
            }
            for (int dz = 0; dz < 32; dz += 9) {
                for (int dx = 0; dx < 32; dx += 9) {
                    h.assertTrue(level.getChunkSource().getChunkNow(far.minChunkX() + dx, far.minChunkZ() + dz) == null, "the estimate loaded a chunk");
                }
            }
            h.assertFalse(TerrainSummary.surveyed(level, new ChunkPos(far.minChunkX(), far.minChunkZ())), "an estimate counts as surveyed");
        });
    }

    /**
     * The noise estimate reads the generator's own density: on the end's main island, estimated column by column, every
     * column on a corner of the noise's cells (every 8 blocks in the end; 4 in the overworld, where every column the
     * estimate reads is one) has the height the generator gives ({@code getBaseHeight}, the same noise through a chunk of
     * its own), and ground where the generator has ground. Worked out on four threads at once, it comes out the same.
     */
    @GameTest(template = EMPTY, timeoutTicks = WAIT_TICKS)
    public static void estimatesNoiseLikeTheGenerator(GameTestHelper h) {
        ServerLevel end = h.getLevel().getServer().getLevel(net.minecraft.world.level.Level.END);
        h.assertTrue(end != null, "no end in the test server");
        var generator = end.getChunkSource().getGenerator();
        h.assertTrue(generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator, "the end is not a noise generator: " + generator);
        ShardPos island = new ShardPos(-1, -1);
        long start = System.nanoTime();
        TerrainTile t = TerrainSummary.estimateNow(end, island, 1);
        long nanos = System.nanoTime() - start;
        int land = 0, agree = 0, voids = 0, wrong = 0, step = t.step();
        int corner = ((net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) generator).generatorSettings().value().noiseSettings().getCellWidth();
        // The island's quarter in this shard, and the void round it: the last 140 blocks to the east and south.
        for (int z = t.side() - 140 / step; z < t.side(); z++) {
            for (int x = t.side() - 140 / step; x < t.side(); x++) {
                int bx = island.minBlockX() + x * step, bz = island.minBlockZ() + z * step;
                if (Math.floorMod(bx, corner) != 0 || Math.floorMod(bz, corner) != 0) continue;
                int base = generator.getBaseHeight(bx, bz, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, end, end.getChunkSource().randomState());
                if (base <= end.getMinBuildHeight()) {
                    voids++;
                    if (t.known(x, z)) wrong++;
                    continue;
                }
                land++;
                if (!t.known(x, z)) wrong++;
                else if (Math.abs(t.height(x, z) - base) <= 1) agree++;
            }
        }
        h.assertTrue(land > 50 && voids > 50, "expected the island and the void round it: " + land + " land, " + voids + " void");
        h.assertTrue(wrong <= (land + voids) / 50, wrong + " of " + (land + voids) + " columns with ground on one side only");
        h.assertTrue(agree >= land * 97 / 100, agree + " of " + land + " columns within a block of the generator's height");
        com.mojang.logging.LogUtils.getLogger().info("apoc-map: end estimate at level 1: {} of {} land columns within a block of getBaseHeight, {} of {} columns "
                + "with ground on one side only; {} us a column", agree, land, wrong, land + voids, nanos / 1000 / (t.side() * t.side()));
        // The same columns from four threads at once: nothing they share changes under them.
        java.util.List<CompletableFuture<TerrainTile>> again = new java.util.ArrayList<>();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            for (int i = 0; i < 4; i++) again.add(CompletableFuture.supplyAsync(() -> TerrainSummary.estimateNow(end, island, 1), pool));
            for (CompletableFuture<TerrainTile> f : again) {
                TerrainTile u = f.join();
                for (int z = 0; z < t.side(); z++) {
                    for (int x = 0; x < t.side(); x++) {
                        h.assertTrue(u.known(x, z) == t.known(x, z) && (!t.known(x, z) || u.height(x, z) == t.height(x, z) && u.colour(x, z) == t.colour(x, z)),
                                "a different estimate on another thread at " + x + "," + z);
                    }
                }
            }
        } finally {
            pool.shutdown();
        }
        h.succeed();
    }
}
