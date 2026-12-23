package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Lot;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * A town in the land of apoc-land, which lays its own ground under all of the country: both have features in the same steps
 * of the same biomes. Only with that mod there, {@code ./gradlew :apoc-city:runGameTestServer -PcityLand}; all the other
 * tests of this mod run in its land then as well. Alone they pass at once.
 */
@GameTestHolder(ApocCity.MODID)
@PrefixGameTestTemplate(false)
public final class TownInTheLandGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty", LAND = "apoc_land";
    private static final TagKey<Biome> DRESSED = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(LAND, "land"));
    /** How far round a town is looked, in chunks: as far as it fades; and how near to a border of other land it is not, in blocks. */
    private static final int ROUND = 6, BORDER = 12;

    private TownInTheLandGameTests() {}

    private static Block ours(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", name)).orElseThrow();
    }

    /** No grass and no bare earth of the game's is left in a town or round it, the ground beside it is the town's and more and more the land's further out, and it is as overgrown there as before. */
    @GameTest(template = EMPTY, timeoutTicks = 6000)
    public static void aTownFadesIntoTheLand(GameTestHelper h) {
        if (!ModList.get().isLoaded(LAND)) {
            h.succeed();
            return;
        }
        ServerLevel level = TestTown.level(h.getLevel().getServer());
        // The nearest town with an edge that has little but such land before it.
        List<ChunkPos> town = List.of();
        ChunkPos edge = null;
        for (int n = 0; edge == null; n++) {
            List<ChunkPos> its = town = TestTown.land(level, TestTown.large(level, n));
            edge = its.stream().filter(c -> ChunkPos.rangeClosed(c, 1).anyMatch(o -> !TownQuery.get().isTown(level, o)))
                    .filter(c -> ChunkPos.rangeClosed(c, ROUND).filter(o -> dressed(level, o.getMiddleBlockPosition(0))).count() * 10 > 9 * (2 * ROUND + 1) * (2 * ROUND + 1)).findFirst().orElse(null);
        }
        List<ChunkPos> chunks = ChunkPos.rangeClosed(edge, ROUND).toList();
        Block turf = ours("town_turf"), soil = ours("town_soil");
        Set<Block> plants = Set.of(ours("weeds"), ours("silver_grass"), ours("shrub"), ours("leaf_litter"));
        List<String> games = new ArrayList<>();
        Map<Integer, int[]> bands = new TreeMap<>();
        Map<String, Integer> where = new TreeMap<>();
        for (ChunkPos c : chunks) {
            ChunkPos.rangeClosed(c, 1).forEach(n -> level.getChunk(n.x, n.z));
            boolean in = TownQuery.get().isTown(level, c);
            for (BlockPos p : BlockPos.betweenClosed(c.getBlockAt(0, 0, 0), c.getBlockAt(15, 0, 15))) {
                if (!dressed(level, p)) continue;
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(p.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1, p.getZ());
                boolean planted = false;
                BlockState state;
                for (state = level.getBlockState(at); !state.blocksMotion() && state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS); state = level.getBlockState(at.move(0, -1, 0))) planted |= plants.contains(state.getBlock());
                if (!state.getFluidState().isEmpty()) continue;
                if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL)) {
                    games.add(at.toShortString() + (in ? " in town" : ""));
                    where.merge(c + " " + BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + " " + Lot.of(level, Towns.of(level), c), 1, Integer::sum);
                }
                if (in) continue;
                int[] band = bands.computeIfAbsent((int) away(town, p) / 16, b -> new int[3]);
                band[0]++;
                if (state.is(turf) || state.is(soil)) band[1]++;
                if (planted) band[2]++;
            }
        }
        StringBuilder all = new StringBuilder();
        bands.forEach((band, n) -> all.append(String.format(Locale.ROOT, " %d-%d: %d columns, %.0f%% turf and soil, %.0f%% overgrown;", band * 16, band * 16 + 15, n[0], 100.0 * n[1] / n[0], 100.0 * n[2] / n[0])));
        LOG.info("A town in the land: {} chunks, {} columns with the game's ground {}; by how far from the town:{}", chunks.size(), games.size(), where, all);
        h.assertTrue(games.isEmpty(), games.size() + " columns show ground of the game's: " + games.stream().limit(8).toList());
        int[] near = bands.get(0);
        h.assertTrue(near[0] > 500 && near[1] * 10 > near[0] * 7 && near[2] * 10 > near[0] * 2, "beside the town " + near[1] + " of " + near[0] + " columns are of its turf and soil, " + near[2] + " overgrown");
        h.succeed();
    }

    private static boolean dressed(ServerLevel level, BlockPos at) {
        for (int dx = -BORDER; dx <= BORDER; dx += BORDER) for (int dz = -BORDER; dz <= BORDER; dz += BORDER)
            if (!level.getUncachedNoiseBiome(at.getX() + dx >> 2, level.getMaxBuildHeight() - 17 >> 2, at.getZ() + dz >> 2).is(DRESSED)) return false;
        return true;
    }

    /** How far it is to the town, in blocks. */
    private static double away(List<ChunkPos> town, BlockPos at) {
        return Math.sqrt(town.stream().mapToDouble(c -> {
            int x = Math.max(0, Math.max(c.getMinBlockX() - at.getX(), at.getX() - c.getMaxBlockX())), z = Math.max(0, Math.max(c.getMinBlockZ() - at.getZ(), at.getZ() - c.getMaxBlockZ()));
            return x * x + (double) z * z;
        }).min().orElseThrow());
    }
}
