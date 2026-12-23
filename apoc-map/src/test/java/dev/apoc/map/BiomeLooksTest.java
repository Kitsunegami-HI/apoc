package dev.apoc.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What data packs say biomes look like from above ({@link BiomeLooks}), and that the estimate shows it. */
class BiomeLooksTest {
    private static final HolderLookup.Provider VANILLA = VanillaRegistries.createLookup();

    private static BiomeLooks.Entry read(String json) {
        return BiomeLooks.Entry.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static Holder<Biome> biome(net.minecraft.resources.ResourceKey<Biome> key) {
        return VANILLA.lookupOrThrow(Registries.BIOME).getOrThrow(key);
    }

    @AfterEach
    void forget() {
        BiomeLooks.use(Map.of());
    }

    @Test
    void theGroundIsOfTheBlocksGiven() {
        BiomeLooks.use(Map.of(ResourceLocation.parse("pack:ash"), read("""
                {"biomes": ["minecraft:plains", "#pack:ash"], "ground": {"minecraft:gravel": 3, "minecraft:tuff": 1, "nobody:has_this": 9},
                 "trees": 0.25, "canopy": 7, "leaves": {"minecraft:oak_leaves": 1}}""")));
        TerrainEstimate.Look look = TerrainEstimate.Look.of(biome(Biomes.PLAINS));
        assertEquals(2, look.ground().colours().length, "a block nobody has is left out");
        assertEquals(net.minecraft.world.level.block.Blocks.GRAVEL.defaultMapColor().id, look.ground().at(0.7f));
        assertEquals(net.minecraft.world.level.block.Blocks.TUFF.defaultMapColor().id, look.ground().at(0.8f));
        assertTrue(look.snowCovers() && look.trees() == 0.25f && look.canopy() == 7 && look.leaves().at(0.5f) == MapColor.PLANT.id, "it reads as " + look);
        assertNull(BiomeLooks.of(biome(Biomes.FOREST)), "a biome nothing is said of");
        assertEquals(MapColor.GRASS.id, TerrainEstimate.Look.of(biome(Biomes.FOREST)).ground().at(0));
    }

    @Test
    void withNoBlockAnybodyHasThereAreNoTrees() {
        BiomeLooks.use(Map.of(ResourceLocation.parse("pack:x"), read("{\"biomes\": \"minecraft:plains\", \"ground\": {\"nobody:turf\": 1}, \"trees\": 1, \"leaves\": {\"nobody:leaves\": 1}}")));
        TerrainEstimate.Look look = TerrainEstimate.Look.of(biome(Biomes.PLAINS));
        assertEquals(0, look.trees());
        assertEquals(MapColor.GRASS.id, look.ground().at(0));
    }

    /** Land all of one biome: as much of each ground, and as much under leaves, as was said; and another version than without. */
    @Test
    void theEstimateShowsIt() {
        NoiseGeneratorSettings settings = VANILLA.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        RandomState random = RandomState.create(settings, VANILLA.lookupOrThrow(Registries.NOISE), 1);
        long before = new TerrainEstimate(null, 1, "noise").version();
        BiomeLooks.use(Map.of(ResourceLocation.parse("pack:ash"), read("""
                {"biomes": "minecraft:plains", "ground": {"minecraft:gravel": 3, "minecraft:tuff": 1}, "snow": false, "trees": 0.2, "leaves": {"minecraft:oak_leaves": 1}}""")));
        TerrainEstimate estimate = new TerrainEstimate(new TerrainEstimate.NoiseColumns(settings, settings.noiseSettings(), random, new FixedBiomeSource(biome(Biomes.PLAINS)), 1), 1, "noise");
        assertNotEquals(before, estimate.version(), "clients keep what they had");
        Map<Integer, Integer> count = new HashMap<>();
        int land = 0;
        for (int i = 0; i < 9; i++) {
            TerrainTile tile = estimate.compute(new ShardPos(i % 3 * 7, i / 3 * 7), 3);
            for (int x = 0; x < tile.side(); x++) for (int z = 0; z < tile.side(); z++) if (tile.depth(x, z) == 0) {
                land++;
                count.merge(tile.colour(x, z), 1, Integer::sum);
            }
        }
        assertTrue(land > 2000, "only " + land + " samples of land");
        double leaves = count.getOrDefault(MapColor.PLANT.id, 0) / (double) land, gravel = count.getOrDefault(MapColor.STONE.id, 0) / (double) land, tuff = count.getOrDefault(MapColor.TERRACOTTA_GRAY.id, 0) / (double) land;
        assertEquals(0.2, leaves, 0.04, "under leaves");
        assertEquals(0.6, gravel, 0.06, "gravel");
        assertEquals(0.2, tuff, 0.06, "tuff");
        assertEquals(1, leaves + gravel + tuff, 1e-6, "nothing else: " + count);
    }
}
