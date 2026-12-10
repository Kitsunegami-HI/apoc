package dev.apoc.fx.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.net.FxPayloads;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class AtmosphereTest {
    private static final Path PROFILES = Path.of(System.getProperty("apoc.resources", "src/main/resources"),
            "assets/apoc_fx/apoc_fx/atmosphere/gametest");

    private static AtmosphereProfile read(String json) {
        return AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static AtmosphereProfile sample(String name) throws IOException {
        JsonElement json = JsonParser.parseString(Files.readString(PROFILES.resolve(name + ".json")));
        return AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    private static AtmosphereMix.Layer layer(String key, AtmosphereProfile p, float strength, int priority) {
        return new AtmosphereMix.Layer(key, p, AtmosphereOptions.NONE, strength, priority);
    }

    // The profile format.

    @Test
    void theSamplesParse() throws IOException {
        AtmosphereProfile ash = sample("ash_storm");
        assertEquals(24, ash.haze().orElseThrow().visibility());
        assertEquals(Optional.empty(), ash.haze().orElseThrow().base(), "no base given: sea level");
        assertEquals(3, ash.particles().size());
        assertEquals(AtmosphereProfile.Blend.ADD, ash.particles().get(2).blend());
        assertEquals(AtmosphereProfile.LensKind.DUST, ash.lens().getFirst().kind());
        assertEquals(0x8C7B68, ash.grade().orElseThrow().wash());
        for (String name : List.of("violet_haze", "thunder_rain", "cold_snap")) sample(name);
    }

    @Test
    void everythingHasADefault() {
        AtmosphereProfile empty = read("{}");
        assertTrue(empty.grade().isEmpty() && empty.haze().isEmpty() && empty.particles().isEmpty() && empty.flash().isEmpty());
        AtmosphereProfile.Haze haze = read("{\"haze\": {}}").haze().orElseThrow();
        assertEquals(64, haze.visibility());
        assertEquals(8, haze.indoor());
        assertEquals(1, haze.sky());
        assertEquals(Optional.of(70), read("{\"haze\": {\"base\": 70}}").haze().orElseThrow().base());
    }

    @Test
    void valuesOutOfRangeAreClamped() {
        AtmosphereProfile p = read("{\"haze\": {\"visibility\": 2}, \"grade\": {\"saturation\": 5}, \"flash\": {\"brightness\": 3},"
                + " \"particles\": [{\"count\": 100000, \"radius\": 100, \"size\": [10, 0.001]}]}");
        assertEquals(8, p.haze().orElseThrow().visibility());
        assertEquals(2, p.grade().orElseThrow().saturation());
        assertEquals(FlashSchedule.MAX_BRIGHTNESS, p.flash().orElseThrow().brightness());
        assertEquals(AtmosphereProfile.Particles.MAX_COUNT, p.particles().getFirst().count());
        assertEquals(32, p.particles().getFirst().radius());
        // A size out of range is clamped too, not the whole profile turned away.
        assertEquals(0.005f, p.particles().getFirst().sizeMin());
        assertEquals(4, p.particles().getFirst().sizeMax());
    }

    @Test
    void badColoursAndBasesAreRejected() {
        assertTrue(AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"haze\": {\"color\": \"red\"}}")).isError());
        assertTrue(AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"haze\": {\"base\": \"ground\"}}")).isError());
    }

    // Mixing several sources.

    @Test
    void aHigherPriorityCoversTheLowerOnesByItsStrength() {
        AtmosphereProfile p = AtmosphereProfile.EMPTY;
        List<AtmosphereMix.Layer> layers = List.of(layer("a", p, 1, 0), layer("b", p, 1, 0), layer("c", p, 0.6f, 10));
        float[] w = AtmosphereMix.weights(layers);
        assertEquals(0.4f, w[0], 1e-6);
        assertEquals(0.4f, w[1], 1e-6);
        assertEquals(0.6f, w[2], 1e-6);
        // At full, the higher one covers them completely: a clear sky over a storm.
        float[] full = AtmosphereMix.weights(List.of(layer("a", p, 1, 0), layer("clear", p, 1, 10)));
        assertEquals(0, full[0], 1e-6);
        assertEquals(1, full[1], 1e-6);
    }

    @Test
    void gradesBlendByWeightWithoutAddingUpPastFull() {
        AtmosphereProfile grey = read("{\"grade\": {\"saturation\": 0.4}}");
        AtmosphereProfile vivid = read("{\"grade\": {\"saturation\": 1.6}}");
        assertEquals(0.7f, AtmosphereMix.mix(List.of(layer("g", grey, 0.5f, 0)), 63).saturation, 1e-5, "half strength: half way");
        // Two at full give their average, not the sum of both changes.
        AtmosphereProfile grey2 = read("{\"grade\": {\"saturation\": 0.6}}");
        assertEquals(0.5f, AtmosphereMix.mix(List.of(layer("g", grey, 1, 0), layer("h", grey2, 1, 0)), 63).saturation, 1e-5);
        assertEquals(1.0f, AtmosphereMix.mix(List.of(layer("g", grey, 1, 0), layer("v", vivid, 1, 0)), 63).saturation, 1e-5);
        // A source with no grade does not water down another's.
        AtmosphereProfile hazeOnly = read("{\"haze\": {}}");
        assertEquals(0.4f, AtmosphereMix.mix(List.of(layer("g", grey, 1, 0), layer("z", hazeOnly, 1, 0)), 63).saturation, 1e-5);
    }

    @Test
    void hazesAddUpButNeverPastTheThinnestVisibility() {
        AtmosphereProfile a = read("{\"haze\": {\"visibility\": 40, \"color\": \"#FF0000\"}}");
        AtmosphereProfile b = read("{\"haze\": {\"visibility\": 40, \"color\": \"#0000FF\"}}");
        AtmosphereMix.Mixed m = AtmosphereMix.mix(List.of(layer("a", a, 1, 0), layer("b", b, 1, 0)), 63);
        assertEquals(2 * HazeMath.densityFor(40), m.density, 1e-6);
        assertEquals(0.5f, m.hazeColor[0], 1e-3, "the colour is averaged by density");
        assertEquals(0.5f, m.hazeColor[2], 1e-3);
        assertEquals(63, m.base, 1e-3, "sea level when the profile gives no base");
        AtmosphereProfile thick = read("{\"haze\": {\"visibility\": 8}}");
        AtmosphereMix.Mixed t = AtmosphereMix.mix(List.of(layer("a", thick, 1, 0), layer("b", thick, 1, 1)), 63);
        assertEquals(HazeMath.densityFor(AtmosphereMix.MIN_VISIBILITY), t.density, 1e-6);
    }

    @Test
    void oneProfileUnderTwoSourcesCountsOnce() throws IOException {
        AtmosphereProfile ash = sample("ash_storm");
        AtmosphereMix.Mixed m = AtmosphereMix.mix(List.of(layer("ash", ash, 0.7f, 0), layer("ash", ash, 0.7f, 0)), 63);
        assertEquals(3, m.particles.size(), "the particle layers are not drawn twice");
        assertEquals(ash.particles().getFirst().count(), m.particles.getFirst().count(), 1e-3, "the strengths add up to at most 1");
        // Each with its own wind: still once, and the wind is the two by strength.
        AtmosphereOptions east = AtmosphereOptions.NONE.withWindDirection(270).withWindSpeed(6);
        AtmosphereOptions south = AtmosphereOptions.NONE.withWindDirection(0).withWindSpeed(6);
        AtmosphereMix.Mixed two = AtmosphereMix.mix(List.of(new AtmosphereMix.Layer("ash", ash, east, 0.6f, 0),
                new AtmosphereMix.Layer("ash", ash, south, 0.2f, 0)), 63);
        assertEquals(3, two.particles.size());
        assertEquals(0.8f * ash.particles().getFirst().count(), two.particles.getFirst().count(), 1e-2);
        assertEquals(3, two.windX / two.windZ, 1e-4, "three parts east to one part south");
        assertEquals(0.8f * 6, Math.hypot(two.windX, two.windZ), 1e-4, "as strong as each, times the strength");
    }

    @Test
    void theParticleBudgetCutsEveryLayerAlike() {
        float[] fits = AtmosphereMix.share(new float[] {4000, 2000}, 16000);
        assertEquals(4000, fits[0]);
        assertEquals(2000, fits[1]);
        float[] cut = AtmosphereMix.share(new float[] {12000, 8000}, 10000);
        assertEquals(6000, cut[0], 1e-3);
        assertEquals(4000, cut[1], 1e-3);
    }

    @Test
    void theCallCanTurnTheWindAndPointTheHaze() throws IOException {
        AtmosphereProfile ash = sample("ash_storm");
        AtmosphereOptions west = AtmosphereOptions.NONE.withWindDirection(90).withWindSpeed(10).withHazeToward(500, -20);
        AtmosphereMix.Mixed m = AtmosphereMix.mix(List.of(new AtmosphereMix.Layer("ash", ash, west, 1, 0)), 63, 100, -20);
        assertEquals(-10, m.windX, 1e-4, "90 blows towards the west (-x)");
        assertEquals(0, m.windZ, 1e-4);
        assertEquals(1, m.bearingX, 1e-6, "the point lies east of the camera");
        assertEquals(0, m.bearingZ, 1e-6);
        assertEquals(0.8f, m.directional, 1e-6);
        AtmosphereMix.Mixed bearing = AtmosphereMix.mix(List.of(new AtmosphereMix.Layer("ash", ash, AtmosphereOptions.NONE.withHazeBearing(90), 1, 0)), 63);
        assertEquals(-1, bearing.bearingX, 1e-6, "a bearing of 90 lies west");
        // Without a point or bearing from the call, the directional haze has nowhere to go.
        assertEquals(0, AtmosphereMix.mix(List.of(layer("ash", ash, 1, 0)), 63).directional);
        // The profile's own wind: 250 degrees at 6 a second.
        AtmosphereMix.Mixed own = AtmosphereMix.mix(List.of(layer("ash", ash, 1, 0)), 63);
        assertEquals(6, Math.hypot(own.windX, own.windZ), 1e-4);
    }

    @Test
    void eachParticleLayerHasItsOwnPattern() throws IOException {
        Set<Integer> seeds = new HashSet<>();
        for (String name : List.of("ash_storm", "violet_haze", "thunder_rain", "cold_snap")) {
            ResourceLocation id = ResourceLocation.parse("apoc_fx:gametest/" + name);
            for (int i = 0; i < sample(name).particles().size(); i++) assertTrue(seeds.add(AtmosphereMix.seed(id, i)));
            assertEquals(AtmosphereMix.seed(id, 0), AtmosphereMix.seed(ResourceLocation.parse("apoc_fx:gametest/" + name), 0), "the same every time");
        }
        assertNotEquals(AtmosphereMix.seed("a", 0) >>> 16, AtmosphereMix.seed("a", 1) >>> 16, "all 32 bits change, not the low ones alone");
    }

    // Sources and their changes.

    private static final ResourceLocation DISASTER = ResourceLocation.parse("apoc_raid:disaster");
    private static final ResourceLocation ASH = ResourceLocation.parse("apoc_fx:gametest/ash_storm");

    /**
     * raid sets the storm's eye and wind every 10-20 ticks as the storm moves: the profile stays one layer (its
     * particles drawn once, never twice as thick or twice as fast), the wind and the directional haze swing round
     * smoothly, and the haze never thins where the old and new options meet.
     */
    @Test
    void newOptionsEaseInPlace() throws IOException {
        AtmosphereProfile ash = sample("ash_storm");
        AtmosphereSources sources = new AtmosphereSources();
        double t = 0;
        assertTrue(sources.set(DISASTER, ASH, 1, 20, 0, AtmosphereOptions.NONE.withWindDirection(250).withHazeToward(400, 0), t));
        t += 40;
        float lastWindX = Float.NaN, lastWindZ = 0, lastBearingX = 0, lastBearingZ = 0;
        AtmosphereOptions last = null;
        for (int call = 0; call < 40; call++) {
            double angle = call * 0.08;
            last = AtmosphereOptions.NONE.withWindDirection(250 + call * 2).withWindSpeed(6 + call % 3)
                    .withHazeToward(400 * Math.cos(angle), 400 * Math.sin(angle));
            assertTrue(sources.strength(DISASTER, 1, 20, last, t));
            for (int step = 0; step < 15; step++) {
                t += 1;
                sources.tick(t);
                List<AtmosphereMix.Layer> layers = sources.layers(t, id -> ash);
                assertEquals(1, layers.size(), "the profile is one layer");
                AtmosphereMix.Mixed m = AtmosphereMix.mix(layers, 63);
                assertEquals(ash.particles().size(), m.particles.size(), "its particles once");
                for (int i = 0; i < ash.particles().size(); i++) assertEquals(ash.particles().get(i).count(), m.particles.get(i).count(), 1e-2);
                assertTrue(m.directional > 0.79f, "the directional haze thinned to " + m.directional);
                if (!Float.isNaN(lastWindX)) {
                    assertTrue(Math.hypot(m.windX - lastWindX, m.windZ - lastWindZ) < 0.3, "the wind jumped");
                    assertTrue(Math.hypot(m.bearingX - lastBearingX, m.bearingZ - lastBearingZ) < 0.02, "the haze jumped round");
                }
                lastWindX = m.windX;
                lastWindZ = m.windZ;
                lastBearingX = m.bearingX;
                lastBearingZ = m.bearingZ;
            }
        }
        t += 40;
        sources.tick(t);
        List<AtmosphereMix.Layer> layers = sources.layers(t, id -> ash);
        assertEquals(1, layers.getFirst().options().size(), "the old options are dropped once eased out");
        assertEquals(last, layers.getFirst().options().getFirst().options());
    }

    private static final ResourceLocation SURGE = ResourceLocation.parse("apoc_raid:surge");
    private static final ResourceLocation VIOLET = ResourceLocation.parse("apoc_fx:gametest/violet_haze");

    /** The mix of {@code sources} at each tick from {@code from} to {@code to}, ash and violet haze known. */
    private static List<AtmosphereMix.Mixed> run(AtmosphereSources sources, double from, double to) throws IOException {
        AtmosphereProfile ash = sample("ash_storm"), violet = sample("violet_haze");
        List<AtmosphereMix.Mixed> out = new ArrayList<>();
        for (double t = from; t <= to; t++) {
            sources.tick(t);
            out.add(AtmosphereMix.mix(sources.layers(t, id -> id.equals(ASH) ? ash : violet), 63));
        }
        return out;
    }

    private static void assertSmooth(List<AtmosphereMix.Mixed> mixes, double wind, double pull) {
        for (int i = 1; i < mixes.size(); i++) {
            AtmosphereMix.Mixed a = mixes.get(i - 1), b = mixes.get(i);
            assertTrue(Math.hypot(b.windX - a.windX, b.windZ - a.windZ) < wind, "the wind jumped by " + Math.hypot(b.windX - a.windX, b.windZ - a.windZ));
            double jump = Math.hypot(b.directional * b.bearingX - a.directional * a.bearingX, b.directional * b.bearingZ - a.directional * a.bearingZ);
            assertTrue(jump < pull, "the directional haze jumped by " + jump);
        }
    }

    /** A wind brought in by the options of a layer that had none comes in with its weight, not all at once. */
    @Test
    void aWindFromTheOptionsComesInWithItsWeight() throws IOException {
        AtmosphereSources sources = new AtmosphereSources();
        sources.set(DISASTER, ASH, 1, 6, 0, AtmosphereOptions.NONE, 0);
        sources.set(SURGE, VIOLET, 1, 6, 0, AtmosphereOptions.NONE, 0);
        List<AtmosphereMix.Mixed> before = run(sources, 10, 20);
        assertEquals(6, Math.hypot(before.getLast().windX, before.getLast().windZ), 1e-4, "the storm's own wind");
        sources.strength(SURGE, 1, 40, AtmosphereOptions.NONE.withWindSpeed(4).withWindDirection(250), 20);
        List<AtmosphereMix.Mixed> during = run(sources, 20, 80);
        assertSmooth(during, 0.2, 0.05);
        assertEquals(5, Math.hypot(during.getLast().windX, during.getLast().windZ), 1e-3, "then the average of the two");
    }

    /** A second source pointing its haze another way comes in with its weight too. */
    @Test
    void aSecondPointedHazeComesInWithItsWeight() throws IOException {
        AtmosphereSources sources = new AtmosphereSources();
        sources.set(DISASTER, ASH, 1, 6, 0, AtmosphereOptions.NONE.withHazeBearing(0), 0);
        sources.set(SURGE, VIOLET, 1, 6, 0, AtmosphereOptions.NONE, 0);
        run(sources, 0, 10);
        sources.strength(SURGE, 1, 40, AtmosphereOptions.NONE.withHazeBearing(0), 10);
        assertSmooth(run(sources, 10, 60), 0.05, 0.05);
    }

    /** Turning the haze a quarter round keeps it as strong; turning it right round fades it through nothing, without a jump. */
    @Test
    void aBigTurnSwingsRoundWithoutFading() throws IOException {
        AtmosphereSources sources = new AtmosphereSources();
        sources.set(DISASTER, ASH, 1, 6, 0, AtmosphereOptions.NONE.withHazeBearing(0).withWindDirection(0), 0);
        run(sources, 0, 10);
        sources.strength(DISASTER, 1, 40, AtmosphereOptions.NONE.withHazeBearing(90).withWindDirection(120), 10);
        List<AtmosphereMix.Mixed> quarter = run(sources, 10, 60);
        assertSmooth(quarter, 1.0, 0.08);
        for (AtmosphereMix.Mixed m : quarter) {
            assertEquals(0.8f, m.directional, 1e-3, "a quarter turn keeps the haze");
            assertEquals(6, Math.hypot(m.windX, m.windZ), 1e-3, "a turn of 120 keeps the wind");
        }
        sources.strength(DISASTER, 1, 40, AtmosphereOptions.NONE.withHazeBearing(270).withWindDirection(300), 60);
        List<AtmosphereMix.Mixed> half = run(sources, 60, 110);
        assertSmooth(half, 1.0, 0.15);
        assertTrue(half.stream().anyMatch(m -> m.directional < 0.1), "right round: through nothing");
        assertEquals(1, half.getLast().bearingX, 1e-4, "and out the other side (270: east)");
    }

    /** Options changed faster than they ease out: no more than the cap kept, and nothing jumps when one goes. */
    @Test
    void manyChangesAtOnceStayWithinTheCap() throws IOException {
        AtmosphereSources sources = new AtmosphereSources();
        sources.set(DISASTER, ASH, 1, 6, 0, AtmosphereOptions.NONE.withHazeToward(400, 0), 0);
        double t = 10;
        run(sources, 0, t);
        List<AtmosphereMix.Mixed> mixes = new ArrayList<>(run(sources, t, t));
        for (int call = 0; call < 100; call++) {
            double angle = call * 0.03;
            sources.strength(DISASTER, 1, 200, AtmosphereOptions.NONE.withHazeToward(400 * Math.cos(angle), 400 * Math.sin(angle))
                    .withWindDirection(250 + call), t);
            mixes.addAll(run(sources, t + 1, t + 2));
            t += 2;
        }
        assertSmooth(mixes, 0.3, 0.03);
        assertTrue(sources.layers(t, id -> AtmosphereProfile.EMPTY).getFirst().options().size() <= AtmosphereSources.MAX_OPTIONS);
        // Thirty different options in one tick: past the cap the lightest go (the ones that never got any weight, after
        // the first), their weight to the set after them, so the picture hardly moves.
        AtmosphereMix.Mixed before = run(sources, t, t).getFirst();
        for (int call = 0; call < 30; call++) sources.strength(DISASTER, 1, 20, AtmosphereOptions.NONE.withHazeBearing(call), t);
        AtmosphereMix.Mixed after = run(sources, t, t).getFirst();
        assertEquals(before.bearingX, after.bearingX, 0.01, "hardly moved at once");
        assertEquals(before.windX, after.windX, 0.05);
    }

    /** One profile fading in at a higher priority covers the rest by its own strength, not by its strength elsewhere. */
    @Test
    void aProfileAtTwoPrioritiesCoversByItsOwnStrength() throws IOException {
        AtmosphereProfile ash = sample("ash_storm"), violet = sample("violet_haze");
        List<AtmosphereMix.Layer> two = List.of(new AtmosphereMix.Layer(ASH, ash, AtmosphereOptions.NONE, 0.9f, 0),
                new AtmosphereMix.Layer(VIOLET, violet, AtmosphereOptions.NONE, 1, 0));
        List<AtmosphereMix.Layer> three = new ArrayList<>(two);
        three.add(new AtmosphereMix.Layer(ASH, ash, AtmosphereOptions.NONE, 0.001f, 10));
        AtmosphereMix.Mixed a = AtmosphereMix.mix(two, 63), b = AtmosphereMix.mix(three, 63);
        assertEquals(a.total, b.total, 0.01, "the violet haze stays");
        assertEquals(ash.particles().size(), b.particles.stream().filter(p -> p.key().equals(ASH)).count(), "the ash once");
    }

    @Test
    void aDifferentProfileCrossFades() throws IOException {
        AtmosphereProfile ash = sample("ash_storm"), rain = sample("thunder_rain");
        ResourceLocation rainId = ResourceLocation.parse("apoc_fx:gametest/thunder_rain");
        AtmosphereSources sources = new AtmosphereSources();
        sources.set(DISASTER, ASH, 1, 20, 0, AtmosphereOptions.NONE, 0);
        sources.set(DISASTER, rainId, 1, 20, 0, AtmosphereOptions.NONE, 40);
        List<AtmosphereMix.Layer> half = sources.layers(50, id -> id.equals(ASH) ? ash : rain);
        assertEquals(2, half.size());
        assertEquals(0.5f, half.get(0).strength(), 1e-5, "half each, half way through");
        assertEquals(0.5f, half.get(1).strength(), 1e-5);
        // Back to the first before the second is in: from where it is, not from nothing.
        sources.set(DISASTER, ASH, 1, 20, 0, AtmosphereOptions.NONE, 50);
        List<AtmosphereMix.Layer> back = sources.layers(50, id -> id.equals(ASH) ? ash : rain);
        assertEquals(2, back.size());
        assertEquals(0.5f, back.stream().filter(l -> l.key().equals(ASH)).findFirst().orElseThrow().strength(), 1e-5);
        sources.tick(100);
        List<AtmosphereMix.Layer> after = sources.layers(100, id -> id.equals(ASH) ? ash : rain);
        assertEquals(1, after.size(), "the other is gone once faded out");
        assertEquals(ASH, after.getFirst().key());
    }

    @Test
    void valuesThatAreNotNumbersAreTurnedAway() throws IOException {
        AtmosphereProfile ash = sample("ash_storm");
        AtmosphereSources sources = new AtmosphereSources();
        assertFalse(sources.set(DISASTER, ASH, Float.NaN, 20, 0, AtmosphereOptions.NONE, 0));
        assertFalse(sources.any(), "nothing was put on");
        assertTrue(sources.set(DISASTER, ASH, 0.5f, 6, 0, AtmosphereOptions.NONE, 0));
        assertFalse(sources.strength(DISASTER, Float.POSITIVE_INFINITY, 6, null, 10));
        assertFalse(sources.strength(DISASTER, 1, 6, AtmosphereOptions.NONE.withHazeToward(Double.NaN, 0), 10));
        assertFalse(sources.set(DISASTER, ASH, 1, 6, 0, AtmosphereOptions.NONE.withWindDirection(Float.NaN), 10));
        assertEquals(0.5f, sources.layers(20, id -> ash).getFirst().strength(), "the strength did not move");
        AtmosphereMix.Mixed m = AtmosphereMix.mix(sources.layers(20, id -> ash), 63);
        assertTrue(Float.isFinite(m.windX) && Float.isFinite(m.density) && Float.isFinite(m.saturation));

        assertFalse(AtmosphereOptions.NONE.withWindSpeed(Float.NaN).finite());
        assertFalse(AtmosphereOptions.NONE.withHazeToward(0, Double.NEGATIVE_INFINITY).finite());
        assertFalse(AtmosphereOptions.NONE.withHazeBearing(Float.NaN).finite());
        assertTrue(AtmosphereOptions.NONE.withWindSpeed(Float.POSITIVE_INFINITY).finite(), "a speed is clamped to 30");
        // A ramp given one anyway stays a number.
        assertEquals(0, Ramp.at(0.5f).toward(Float.NaN, 10, 0).value(20));
        assertEquals(0, Ramp.at(Float.NaN).value(0));
    }

    // The height map.

    /** Particles gone and back while the camera stands still (a second storm, clear then set) read the map again. */
    @Test
    void theHeightMapIsReadAgainWhenParticlesComeBack() {
        Object here = new Object();
        MapRefresh r = new MapRefresh(20, 8);
        assertTrue(r.due(here, 5, 5), "the first tick reads it");
        for (int i = 1; i < 20; i++) assertFalse(r.due(here, 5, 5));
        assertTrue(r.due(here, 5, 5), "every 20 ticks");
        assertTrue(r.due(here, 13, 5), "a move of 8 blocks reads it at once");
        for (int round = 0; round < 1000; round++) {
            r.invalidate();
            assertTrue(r.due(here, 13, 5), "back after the particles were gone: read again where it was");
            for (int i = 1; i < 5; i++) assertFalse(r.due(here, 13, 5));
        }
    }

    /**
     * A change of dimension or world, with the camera landing within 8 blocks of where the old map was read and the
     * particles back before any tick without them: the old level's map is not used.
     */
    @Test
    void theHeightMapIsReadAgainInAnotherLevel() {
        Object overworld = new Object(), nether = new Object();
        MapRefresh r = new MapRefresh(20, 8);
        assertTrue(r.due(overworld, 5, 5));
        assertFalse(r.due(overworld, 6, 5));
        assertTrue(r.due(nether, 6, 5), "another level reads it at once");
        assertFalse(r.due(nether, 6, 5));
    }

    // Changes of strength.

    @Test
    void fromRestARampIsASmoothstep() {
        Ramp r = Ramp.at(0).toward(1, 20, 0);
        assertEquals(0, r.value(0));
        assertEquals(0.5f, r.value(10), 1e-6);
        assertEquals(1, r.value(20));
        assertEquals(0.15625f, r.value(5), 1e-6);
        assertTrue(r.settled(20) && !r.settled(19.9));
    }

    @Test
    void noChangeIsFasterThanSixTicks() {
        Ramp r = Ramp.at(0).toward(1, 1, 0);
        assertEquals(Ramp.MIN_TICKS, r.duration());
        assertTrue(r.value(Ramp.MIN_TICKS - 0.5) < 1);
    }

    /**
     * raid moves the target every 10-20 ticks as a player crosses a region border: the strength must move smoothly,
     * with no jump in value or in speed where a new target comes in, never leave 0-1, and end at the last target.
     */
    @Test
    void aMovingTargetGivesOneSmoothMotion() {
        Ramp r = Ramp.at(0);
        double t = 0;
        float last = 0, lastSpeed = 0;
        List<Float> targets = new ArrayList<>();
        for (int i = 0; i < 40; i++) targets.add((float) (0.5 + 0.45 * Math.sin(i * 0.4)));
        for (float target : targets) {
            float before = r.value(t), speedBefore = r.speed(t);
            r = r.toward(target, 20, t);
            assertEquals(before, r.value(t), 1e-6, "a new target moved the strength at once");
            assertEquals(speedBefore, r.speed(t), 1e-4, "a new target changed the speed at once");
            for (int step = 0; step < 15; step++) {
                t += 1;
                float v = r.value(t);
                assertTrue(v >= 0 && v <= 1);
                assertTrue(Math.abs(v - last) < 0.1, "jumped " + (v - last) + " in a tick");
                assertTrue(Math.abs(r.speed(t) - lastSpeed) < 0.02, "the speed jumped");
                last = v;
                lastSpeed = r.speed(t);
            }
        }
        t += 40;
        assertEquals(targets.getLast(), r.value(t), 1e-6);
    }

    @Test
    void aRampDoesNotOvershootItsTarget() {
        Ramp r = Ramp.at(0).toward(1, 20, 0);
        // Half way up and moving fast, the target is lowered to just above where it is.
        Ramp lower = r.toward(0.55f, 20, 10);
        for (double t = 10; t <= 30; t += 0.5) assertTrue(lower.value(t) <= 0.55f + 1e-5, "overshot to " + lower.value(t));
    }

    // Flashes.

    @Test
    void flashesComeNoFasterThanTheRulesAllow() {
        FlashSchedule f = new FlashSchedule();
        List<Long> starts = new ArrayList<>();
        for (long tick = 0; tick < 2000; tick++) if (f.tick(tick, 1, true, () -> 0)) starts.add(tick);
        assertFalse(starts.isEmpty());
        for (int i = 1; i < starts.size(); i++) assertTrue(starts.get(i) - starts.get(i - 1) >= FlashSchedule.MIN_GAP);
        // In any second (20 ticks) at most one flash starts: one swing from dark to light and back, under the limit of 3.
        for (long from = 0; from < 1980; from++) {
            long f0 = from;
            assertTrue(starts.stream().filter(s -> s >= f0 && s < f0 + 20).count() <= 1);
        }
        // Each fades in and out over at least six ticks.
        FlashSchedule one = new FlashSchedule();
        one.tick(100, 1, true, () -> 0);
        assertEquals(0, one.amount(100));
        assertTrue(one.amount(103) < 1);
        assertEquals(1, one.amount(100 + FlashSchedule.IN), 1e-6);
        assertTrue(FlashSchedule.IN >= 6 && FlashSchedule.OUT >= 6);
        assertEquals(0, one.amount(100 + FlashSchedule.IN + FlashSchedule.OUT));
    }

    @Test
    void noFlashesWithLightningFlashesHidden() {
        FlashSchedule f = new FlashSchedule();
        for (long tick = 0; tick < 1000; tick++) assertFalse(f.tick(tick, 1, false, () -> 0));
    }

    // The haze's arithmetic.

    @Test
    void theHazeCoversNinetyFivePercentAtItsVisibility() {
        float d = HazeMath.densityFor(24);
        assertEquals(0.95, HazeMath.cover(HazeMath.opticalDepth(d, 63, 0, 63, 0, 0, 24)), 1e-6);
        // Indoors the first blocks are clear.
        assertEquals(0, HazeMath.opticalDepth(d, 63, 0, 63, 0, 8, 8));
    }

    @Test
    void theHazeThinsOutWithHeight() {
        float d = HazeMath.densityFor(24);
        double atBase = HazeMath.opticalDepth(d, 63, 0, 63, 40, 0, 10);
        double above = HazeMath.opticalDepth(d, 103, 0, 63, 40, 0, 10);
        assertEquals(atBase / 2, above, 1e-9, "one falloff above the base: half as thick");
        // Below the base it does not get thicker.
        assertEquals(atBase, HazeMath.opticalDepth(d, 20, 0, 63, 40, 0, 10), 1e-9);
        // Looking up, the sky's haze adds up to a finite amount (a light haze leaves some sky); looking down at the
        // ground far away it is all haze.
        float light = HazeMath.densityFor(200);
        double up = HazeMath.opticalDepth(light, 63, 0.7, 63, 40, 0, HazeMath.SKY_DISTANCE);
        double upFurther = HazeMath.opticalDepth(light, 63, 0.7, 63, 40, 0, 100 * HazeMath.SKY_DISTANCE);
        assertEquals(up, upFurther, 1e-6);
        assertTrue(HazeMath.cover(up) < 0.95);
        assertTrue(HazeMath.cover(HazeMath.opticalDepth(d, 63, -0.1, 63, 40, 0, 500)) > 0.999);
        // Split at the base, the pieces add up to the whole.
        double whole = HazeMath.opticalDepth(d, 50, 0.3, 63, 40, 0, 200);
        double split = HazeMath.opticalDepth(d, 50, 0.3, 63, 40, 0, 30) + HazeMath.opticalDepth(d, 50, 0.3, 63, 40, 30, 200);
        assertEquals(whole, split, 1e-9);
    }

    // On the wire.

    @Test
    void optionsAndMessagesSurviveTheWire() {
        AtmosphereOptions o = AtmosphereOptions.NONE.withWindDirection(135).withWindSpeed(7.5f).withHazeToward(1e6 + 0.25, -3.5);
        ByteBuf buf = Unpooled.buffer();
        FxPayloads.SetAtmosphere sent = new FxPayloads.SetAtmosphere(ResourceLocation.parse("apoc_raid:disaster"),
                ResourceLocation.parse("apoc_raid:ash_storm"), 0.75f, 60, 2, o);
        FxPayloads.SetAtmosphere.STREAM_CODEC.encode(buf, sent);
        assertEquals(sent, FxPayloads.SetAtmosphere.STREAM_CODEC.decode(buf));

        AtmosphereOptions bearing = AtmosphereOptions.NONE.withHazeBearing(270);
        FxPayloads.AtmosphereStrength strength = new FxPayloads.AtmosphereStrength(ResourceLocation.parse("apoc_raid:disaster"), 0.3f, 15,
                Optional.of(bearing));
        FxPayloads.AtmosphereStrength.STREAM_CODEC.encode(buf, strength);
        assertEquals(strength, FxPayloads.AtmosphereStrength.STREAM_CODEC.decode(buf));

        FxPayloads.ClearAtmosphere clear = new FxPayloads.ClearAtmosphere(Optional.empty(), 40);
        FxPayloads.ClearAtmosphere.STREAM_CODEC.encode(buf, clear);
        assertEquals(clear, FxPayloads.ClearAtmosphere.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }
}
