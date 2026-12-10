package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class DirectorTest {
    private static final DirectorSettings S = DirectorSettings.DEFAULT;
    private static final RegionQuery.Info NEUTRAL = RegionQuery.Info.NEUTRAL;

    @Test
    void nearbyPlayersChainIntoOneCluster() {
        Vec3 a = new Vec3(0, 64, 0), b = new Vec3(50, 64, 0), c = new Vec3(100, 64, 0), far = new Vec3(500, 64, 0);
        List<List<Vec3>> clusters = Director.clusters(List.of(a, far, c, b), Function.identity(), 64);
        assertEquals(2, clusters.size());
        assertTrue(clusters.stream().anyMatch(cl -> cl.size() == 3 && cl.containsAll(List.of(a, b, c))), clusters.toString());
        assertTrue(clusters.stream().anyMatch(cl -> cl.equals(List.of(far))), clusters.toString());
        assertEquals(List.of(), Director.clusters(List.<Vec3>of(), Function.identity(), 64));
    }

    @Test
    void budgetFollowsPlayersNightRegionAndNoise() {
        assertEquals(3, Director.budget(S, 1, 1, false, NEUTRAL, 0));
        assertEquals(8, Director.budget(S, 1, 1, true, NEUTRAL, 0));
        assertEquals(16, Director.budget(S, 2, 2, true, NEUTRAL, 0));
        // An idle player counts 0.3.
        assertEquals(Math.round(8 * 1.3), Director.budget(S, 2, 1.3, true, NEUTRAL, 0));
        // Full miasma doubles it, a wave triples it, a heat of 64 or more doubles it.
        RegionQuery.Info thick = new RegionQuery.Info(100, 0, 1, Optional.empty(), SurgePhase.CALM, false, 0);
        assertEquals(16, Director.budget(S, 1, 1, true, thick, 0));
        RegionQuery.Info wave = new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.WAVE, false, 0);
        assertEquals(24, Director.budget(S, 1, 1, true, wave, 0));
        assertEquals(16, Director.budget(S, 1, 1, true, NEUTRAL, 64));
        assertEquals(16, Director.budget(S, 1, 1, true, NEUTRAL, 500));
        // Capped at capPerPlayer per player in the cluster.
        assertEquals(30, Director.budget(S, 1, 1, true, wave, 500));
    }

    @Test
    void noiseHalvesEvery45Seconds() {
        assertEquals(64, NoiseHeat.decayed(64, 0), 1e-9);
        assertEquals(32, NoiseHeat.decayed(64, 900), 1e-9);
        assertEquals(16, NoiseHeat.decayed(64, 1800), 1e-9);
    }

    @Test
    void poolEntriesHaveDefaults() {
        SpawnPool pool = SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"entries": [{"entity": "minecraft:zombie"},
                             {"entity": "born_in_chaos_v1:barrel_zombie", "weight": 5, "role": "mixed_in", "time": "night",
                              "min_miasma": 40, "min_count": 2, "max_count": 4}]}""")).getOrThrow();
        assertEquals(List.of(), pool.dimensions());
        assertEquals(1, pool.minTier());
        assertEquals(5, pool.maxTier());
        SpawnPool.Entry plain = pool.entries().get(0);
        assertEquals(SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("zombie"), 1), plain);
        SpawnPool.Entry mixed = pool.entries().get(1);
        assertEquals(SpawnPool.Role.MIXED_IN, mixed.role());
        assertFalse(mixed.matches(true, NEUTRAL), "miasma 0 is below 40");
        assertTrue(mixed.matches(true, new RegionQuery.Info(50, 0, 1, Optional.empty(), SurgePhase.CALM, false, 0)));
        assertFalse(mixed.matches(false, new RegionQuery.Info(50, 0, 1, Optional.empty(), SurgePhase.CALM, false, 0)));
    }

    @Test
    void heavyWeightsDoNotOverflow() {
        SpawnPool.Entry heavy = SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("zombie"), SpawnPool.Entry.MAX_WEIGHT);
        List<SpawnPool.Entry> many = Collections.nCopies(5000, heavy); // 5 billion in all, past an int
        RandomSource random = RandomSource.create(1);
        for (int i = 0; i < 100; i++) assertSame(heavy, Director.pickEntry(many, random));
        assertTrue(SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"entries\": [{\"entity\": \"minecraft:zombie\", \"weight\": 2000000}]}")).isError());
    }

    @Test
    void noSpawnZonesParseAndCover() {
        SpawnZone column = SpawnZone.parse("minecraft:overworld radius 100 64 -100 16").orElseThrow();
        assertEquals(Level.OVERWORLD, column.dimension());
        assertTrue(column.covers(Level.OVERWORLD, new BlockPos(110, -50, -100)), "a column covers every height");
        assertTrue(column.covers(Level.OVERWORLD, new BlockPos(100, 300, -116)));
        assertFalse(column.covers(Level.OVERWORLD, new BlockPos(112, 64, -112)), "17 blocks out is outside a radius of 16");
        assertFalse(column.covers(Level.NETHER, new BlockPos(100, 64, -100)), "a zone holds in its own dimension only");

        SpawnZone box = SpawnZone.parse(" minecraft:the_nether  box 10 0 10 -10 20 -10 ").orElseThrow();
        assertTrue(box.covers(Level.NETHER, new BlockPos(-10, 0, 10)), "corners are in, in either order");
        assertFalse(box.covers(Level.NETHER, new BlockPos(0, 21, 0)));
        assertEquals("minecraft:the_nether box -10 0 -10 10 20 10", box.describe());

        for (String bad : List.of("", "minecraft:overworld", "minecraft:overworld radius 1 2 3", "minecraft:overworld radius 0 0 0 0",
                "minecraft:overworld box 1 2 3 4 5", "minecraft:overworld sphere 0 0 0 5", "Not A Dimension radius 0 0 0 5",
                "minecraft:overworld radius x 0 0 5")) {
            assertTrue(SpawnZone.parse(bad).isEmpty(), "parsed: " + bad);
        }
    }

    @Test
    void aPlaceInAZoneIsDrawnWithinReach() {
        RandomSource random = RandomSource.create(1);
        BlockPos from = new BlockPos(0, 70, 0);
        SpawnZone box = SpawnZone.box("box", Level.OVERWORLD, new BlockPos(20, 60, -3), new BlockPos(90, 64, 3));
        SpawnZone column = SpawnZone.column("column", Level.OVERWORLD, new BlockPos(2_000_000_000, 0, 0), 2_000_000_000);
        for (int i = 0; i < 200; i++) {
            BlockPos in = box.somewhere(from, 32, random);
            assertTrue(box.covers(Level.OVERWORLD, in) && in.getX() <= 32 && in.getY() == 64, "drew " + in + " in the box");
            BlockPos at = column.somewhere(from, 32, random);
            assertTrue(Math.abs(at.getX()) <= 32 && at.getX() >= 0 && Math.abs(at.getZ()) <= 32 && at.getY() == 70, "drew " + at + " in the column");
        }
        assertTrue(box.near(Level.OVERWORLD, from, 20) && !box.near(Level.OVERWORLD, from, 19));
        assertFalse(box.near(Level.NETHER, from, 64));
        assertFalse(box.near(Level.OVERWORLD, new BlockPos(40, 60, 40), 36));
    }

    @Test
    void badPoolsAreRejected() {
        assertTrue(SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"min_tier\": 4, \"max_tier\": 2, \"entries\": []}")).isError());
        assertTrue(SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"entries\": [{\"entity\": \"minecraft:zombie\", \"min_count\": 3, \"max_count\": 1}]}")).isError());
        assertTrue(SpawnPool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"entries\": [{\"entity\": \"minecraft:zombie\", \"weight\": 0}]}")).isError());
    }

    /** Share of {@code n} draws of {@link Director#angle} for which {@code test} holds of the direction drawn. */
    private static double share(Director.Weather w, Vec3 look, Vec3 toHotspot, java.util.function.Predicate<Vec3> test) {
        RandomSource random = RandomSource.create(42);
        int n = 20_000;
        int hits = 0;
        for (int i = 0; i < n; i++) {
            double a = Director.angle(w, look, toHotspot, random);
            if (test.test(new Vec3(Math.cos(a), 0, Math.sin(a)))) hits++;
        }
        return (double) hits / n;
    }

    /**
     * Noise comes first: in an ash storm (0.9 towards noise, 0.5 from behind) with a hot spot ahead, nine in ten go towards
     * it and only about 5% from behind (7.5% with the even rest); without a hot spot, half come from behind (three in
     * four with the even rest). Clear weather is even all round.
     */
    @Test
    void noiseFirstThenBehind() {
        Director.Weather storm = new Director.Weather(1.3, 16, 40, 0.5, 0.9);
        Vec3 look = new Vec3(0, 0, 1);
        Vec3 ahead = new Vec3(0, 0, 10);
        double cos45 = Math.cos(Math.toRadians(45)) - 1e-9;
        java.util.function.Predicate<Vec3> behind = d -> d.dot(look) < 0;
        assertTrue(share(storm, look, ahead, d -> d.dot(look) >= cos45) >= 0.9, "a hot spot ahead does not draw nine in ten");
        assertEquals(0.075, share(storm, look, ahead, behind), 0.01, "with a hot spot, from behind");
        assertEquals(0.75, share(storm, look, null, behind), 0.01, "without a hot spot, from behind");
        Director.Weather clear = new Director.Weather(1, 24, 64, 0, 0.6);
        assertEquals(0.5, share(clear, look, null, behind), 0.01, "clear weather is not even all round");
        assertEquals(0.6 + 0.4 * 0.25, share(clear, look, ahead, d -> d.dot(look) >= cos45), 0.01, "clear weather leans 60% on noise");
    }
}
