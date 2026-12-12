package dev.apoc.map.client.gametest;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.map.ShardPos;
import dev.apoc.map.SurveyReport;
import dev.apoc.map.TerrainSummary;
import dev.apoc.map.TerrainTile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar; {@code -PmapScenes -PmapScenesOnly=canopy}): how the estimated terrain's canopy
 * compares with surveyed terrain, biome by biome. In a world of seed 1 it finds the nearest patch of each common
 * biome, generates and surveys 8 × 8 chunks there, and compares the two over the samples of that biome (see
 * {@link #compare}).
 */
@EventBusSubscriber(modid = dev.apoc.map.ApocMap.MODID)
final class CanopyBench {
    private static final Logger LOG = LogUtils.getLogger();
    private static final List<ResourceKey<Biome>> BIOMES = List.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.FOREST,
            Biomes.FLOWER_FOREST, Biomes.BIRCH_FOREST, Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.DARK_FOREST, Biomes.CHERRY_GROVE, Biomes.TAIGA,
            Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.SNOWY_TAIGA, Biomes.GROVE, Biomes.SNOWY_PLAINS, Biomes.JUNGLE,
            Biomes.SPARSE_JUNGLE, Biomes.BAMBOO_JUNGLE, Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA, Biomes.WINDSWEPT_HILLS,
            Biomes.WINDSWEPT_FOREST, Biomes.WINDSWEPT_GRAVELLY_HILLS, Biomes.SWAMP, Biomes.MANGROVE_SWAMP, Biomes.WOODED_BADLANDS, Biomes.DESERT,
            Biomes.STONY_PEAKS, Biomes.SNOWY_SLOPES);
    /** Chunks along a patch's side. */
    private static final int PATCH = 8;
    private static final long GENERATE_NANOS = 40_000_000L;

    private enum Step { IDLE, DUMP, LOCATE, GENERATE, SURVEY, DONE }

    private record Patch(ResourceKey<Biome> biome, ChunkPos from, ChunkPos to) {}

    private static volatile Step step = Step.IDLE;
    private static ServerLevel level;
    private static BlockPos origin;
    private static int next;
    private static final List<Patch> patches = new ArrayList<>();
    private static final List<ChunkPos> toGenerate = new ArrayList<>();
    @Nullable
    private static CompletableFuture<Void> surveys;

    private CanopyBench() {}

    /** Starts the bench (server thread). */
    static void start(ServerLevel at, BlockPos spawn) {
        level = at;
        origin = spawn;
        next = 0;
        step = Step.DUMP;
    }

    static boolean done() {
        return step == Step.DONE;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        switch (step) {
            case DUMP -> {
                dump();
                LOG.info("apoc-map canopy: locating {} biomes round {}", BIOMES.size(), origin);
                step = Step.LOCATE;
            }
            case LOCATE -> locate();
            case GENERATE -> generate();
            case SURVEY -> {
                if (surveys != null && surveys.isDone()) compare();
            }
            default -> {}
        }
    }

    /**
     * The estimate over the ark scenes' route (blocks -512 to 2048 east, -512 to 1024 south) at levels 1 to 4, as
     * top-down pictures in {@code screenshots/canopy/} (a pixel a sample, its map colour, lit by the slope), with the
     * share of leaves at each level, and how often its bare ground lies well below the generator's own surface.
     */
    private static void dump() {
        var generator = level.getChunkSource().getGenerator();
        var randomState = level.getChunkSource().randomState();
        java.nio.file.Path dir = net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots/canopy");
        try {
            java.nio.file.Files.createDirectories(dir);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (int lod = 1; lod <= 4; lod++) {
            int side = TerrainTile.side(lod), step = TerrainTile.step(lod), w = 5 * side, h = 3 * side;
            int leaves = 0, land = 0, checked = 0, below = 0, above = 0;
            long started = System.nanoTime();
            try (com.mojang.blaze3d.platform.NativeImage image = new com.mojang.blaze3d.platform.NativeImage(w, h, false)) {
                for (int sz = -1; sz <= 1; sz++) {
                    for (int sx = -1; sx <= 3; sx++) {
                        ShardPos pos = new ShardPos(sx, sz);
                        TerrainTile e = TerrainSummary.estimateNow(level, pos, lod);
                        for (int z = 0; z < side; z++) {
                            for (int x = 0; x < side; x++) {
                                int px = (sx + 1) * side + x, pz = (sz + 1) * side + z;
                                if (!e.known(x, z)) continue;
                                int c = e.colour(x, z), y = e.height(x, z);
                                int west = x > 0 && e.known(x - 1, z) ? e.height(x - 1, z) : y, north = z > 0 && e.known(x, z - 1) ? e.height(x, z - 1) : y;
                                float light = Math.max(0.6f, Math.min(1.25f, 1 + (y - west + y - north) * 0.04f));
                                int rgb = MapColor.byId(c).col;
                                int r = Math.min(255, (int) ((rgb >> 16 & 0xFF) * light)), g = Math.min(255, (int) ((rgb >> 8 & 0xFF) * light)), b = Math.min(255, (int) ((rgb & 0xFF) * light));
                                image.setPixelRGBA(px, pz, 0xFF000000 | b << 16 | g << 8 | r);
                                if (e.depth(x, z) > 0) continue;
                                land++;
                                boolean leaf = c == MapColor.PLANT.id || c == MapColor.COLOR_PINK.id;
                                if (leaf) leaves++;
                                // Bare ground against the generator's own surface, on a sparse grid.
                                if (!leaf && x % 8 == 3 && z % 8 == 3) {
                                    int bx = pos.minBlockX() + x * step + (step / 2 & ~3), bz = pos.minBlockZ() + z * step + (step / 2 & ~3);
                                    int truth = generator.getBaseHeight(bx, bz, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, level, randomState);
                                    checked++;
                                    if (y < truth - 8) below++;
                                    if (y > truth + 8) above++;
                                }
                            }
                        }
                    }
                }
                image.writeToFile(dir.resolve("estimate-lod" + lod + ".png"));
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
            LOG.info("apoc-map canopy: the route at level {} ({} ms): leaves {}% of land; bare ground against the generator: {} checked, {} more than 8 below, {} more than 8 above",
                    lod, (System.nanoTime() - started) / 1_000_000, percent(leaves, land), checked, below, above);
        }
    }

    /** One biome a tick: its nearest patch, as {@code /locate biome} finds it. */
    private static void locate() {
        if (next >= BIOMES.size()) {
            for (Patch p : patches) {
                for (int z = p.from.z; z <= p.to.z; z++) for (int x = p.from.x; x <= p.to.x; x++) toGenerate.add(new ChunkPos(x, z));
            }
            next = 0;
            step = Step.GENERATE;
            LOG.info("apoc-map canopy: {} patches found, generating {} chunks", patches.size(), toGenerate.size());
            return;
        }
        ResourceKey<Biome> key = BIOMES.get(next++);
        Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(h -> h.is(key), origin, 4096, 32, 64);
        if (found == null) {
            LOG.info("apoc-map canopy: no {} within 4096 blocks", key.location());
            return;
        }
        ChunkPos c = new ChunkPos(found.getFirst());
        patches.add(new Patch(key, new ChunkPos(c.x - PATCH / 2, c.z - PATCH / 2), new ChunkPos(c.x + PATCH / 2 - 1, c.z + PATCH / 2 - 1)));
    }

    private static void generate() {
        long deadline = System.nanoTime() + GENERATE_NANOS;
        while (next < toGenerate.size() && System.nanoTime() < deadline) {
            ChunkPos c = toGenerate.get(next++);
            level.getChunk(c.x, c.z);
        }
        if (next < toGenerate.size()) return;
        List<CompletableFuture<SurveyReport>> all = new ArrayList<>();
        for (Patch p : patches) all.add(TerrainSummary.survey(level, p.from, p.to));
        surveys = CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
        step = Step.SURVEY;
    }

    /** What a biome's samples show, surveyed and estimated. */
    private static final class Count {
        int samples, surveyedLeaves, estimatedLeaves, surveyedPairs, estimatedPairs;
        long surveyedLift, estimatedLift;
        final Map<Integer, Integer> surveyedColours = new TreeMap<>(), estimatedColours = new TreeMap<>();
    }

    /** Whether a sample shows leaves from above: leaves, cherry leaves, or snow lying on leaves (well over the ground). */
    private static boolean leaves(TerrainTile t, int x, int z) {
        if (x >= t.side() || z >= t.side() || !t.known(x, z)) return false;
        int c = t.colour(x, z);
        if (c == MapColor.PLANT.id || c == MapColor.COLOR_PINK.id) return true;
        return c == MapColor.SNOW.id && lift(t, x, z) >= 4;
    }

    /** How far a sample stands over the lowest within 4 blocks or so of it. */
    private static int lift(TerrainTile t, int x, int z) {
        int lo = t.height(x, z), r = Math.max(1, 4 / t.step());
        for (int b = -r; b <= r; b++) {
            for (int a = -r; a <= r; a++) {
                int i = x + a, j = z + b;
                if (i >= 0 && j >= 0 && i < t.side() && j < t.side() && t.known(i, j)) lo = Math.min(lo, t.height(i, j));
            }
        }
        return t.height(x, z) - lo;
    }

    /**
     * The survey as the deck sees it (level 0, a sample every 2 blocks) against the estimate (level 1, every 4 blocks;
     * level 0 stretches it), over samples whose biome is the patch's: share of leaves, how clumped they are (the chance
     * the sample 4 blocks east is leaves too), how high they stand, and the commonest colours.
     */
    private static void compare() {
        Map<ResourceKey<Biome>, Count> counts = new LinkedHashMap<>();
        Map<ShardPos, TerrainTile> estimates = new java.util.HashMap<>();
        var generator = level.getChunkSource().getGenerator();
        var sampler = level.getChunkSource().randomState().sampler();
        for (Patch p : patches) {
            ShardPos a = ShardPos.ofChunk(p.from.x, p.from.z), b = ShardPos.ofChunk(p.to.x, p.to.z);
            for (int sz = a.z(); sz <= b.z(); sz++) {
                for (int sx = a.x(); sx <= b.x(); sx++) {
                    ShardPos pos = new ShardPos(sx, sz);
                    TerrainTile s = TerrainSummary.tile(level, pos, 0);
                    if (s == null) continue;
                    TerrainTile e = estimates.computeIfAbsent(pos, q -> TerrainSummary.estimateNow(level, q, 1));
                    for (int z = 0; z < s.side(); z++) {
                        for (int x = 0; x < s.side(); x++) {
                            int bx = pos.minBlockX() + x * s.step(), bz = pos.minBlockZ() + z * s.step(), ex = x / 2, ez = z / 2;
                            if (bx < p.from.getMinBlockX() || bx > p.to.getMaxBlockX() - 4 || bz < p.from.getMinBlockZ() || bz > p.to.getMaxBlockZ()) continue;
                            if (!s.known(x, z) || !e.known(ex, ez) || s.depth(x, z) > 0 || e.depth(ex, ez) > 0) continue;
                            Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(bx), QuartPos.fromBlock(s.height(x, z) - lift(s, x, z)),
                                    QuartPos.fromBlock(bz), sampler);
                            if (!biome.is(p.biome)) continue;
                            Count c = counts.computeIfAbsent(p.biome, k -> new Count());
                            c.samples++;
                            if (leaves(s, x, z)) {
                                c.surveyedLeaves++;
                                c.surveyedLift += lift(s, x, z);
                                if (leaves(s, x + 2, z)) c.surveyedPairs++;
                            }
                            if (leaves(e, ex, ez)) {
                                c.estimatedLeaves++;
                                c.estimatedLift += lift(e, ex, ez);
                                if (leaves(e, ex + 1, ez)) c.estimatedPairs++;
                            }
                            c.surveyedColours.merge(s.colour(x, z), 1, Integer::sum);
                            c.estimatedColours.merge(e.colour(ex, ez), 1, Integer::sum);
                        }
                    }
                }
            }
        }
        LOG.info("apoc-map canopy: biome: samples; leaves surveyed / estimated (share of samples); clumped (leaves 4 blocks east of leaves); lift; colours");
        for (Map.Entry<ResourceKey<Biome>, Count> me : counts.entrySet()) {
            Count c = me.getValue();
            LOG.info("apoc-map canopy: {}: {}; leaves {}% / {}%; clumped {}% / {}%; lift {} / {}; colours {} / {}",
                    me.getKey().location().getPath(), c.samples, percent(c.surveyedLeaves, c.samples), percent(c.estimatedLeaves, c.samples),
                    percent(c.surveyedPairs, c.surveyedLeaves), percent(c.estimatedPairs, c.estimatedLeaves),
                    tenths(c.surveyedLift, c.surveyedLeaves), tenths(c.estimatedLift, c.estimatedLeaves),
                    top(c.surveyedColours, c.samples), top(c.estimatedColours, c.samples));
        }
        step = Step.DONE;
    }

    private static String tenths(long sum, int n) {
        return n == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f", sum / (double) n);
    }

    private static int percent(int part, int whole) {
        return whole == 0 ? 0 : Math.round(part * 100f / whole);
    }

    /** The commonest map colours: "grass 61%, plant 30%, ...". */
    private static String top(Map<Integer, Integer> colours, int whole) {
        return colours.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(4)
                .map(e -> name(e.getKey()) + " " + percent(e.getValue(), whole) + "%").reduce((x, y) -> x + ", " + y).orElse("-");
    }

    private static String name(int colour) {
        for (var f : MapColor.class.getFields()) {
            try {
                if (f.getType() == MapColor.class && ((MapColor) f.get(null)).id == colour) return f.getName().toLowerCase(java.util.Locale.ROOT);
            } catch (IllegalAccessException ignored) {
                // public fields
            }
        }
        return "#" + colour;
    }
}
