package dev.apoc.fx.atmosphere;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The clouds and the mist: how they mix, the land the mist lies on, the noise both are drawn with, and what mist may hide. */
class AirTest {
    private static AtmosphereProfile read(String json) {
        return AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static AtmosphereMix.Layer layer(String key, AtmosphereProfile p, float strength, int priority) {
        return new AtmosphereMix.Layer(key, p, AtmosphereOptions.NONE, strength, priority);
    }

    // The profile and the mix.

    @Test
    void theNewLayersHaveDefaultsAndRanges() {
        AtmosphereProfile none = read("{}");
        assertTrue(none.clouds().isEmpty() && none.mist().isEmpty() && none.hush() == 0);
        assertEquals(AtmosphereProfile.Pool.NEVER, read("{\"mist\": {}}").mist().orElseThrow().pool());
        AtmosphereProfile p = read("{\"clouds\": {\"cover\": 3}, \"mist\": {\"density\": 9, \"far\": 900, \"pool\": \"dawn\"}, \"hush\": 2, \"particles\": [{}]}");
        assertEquals(1, p.clouds().orElseThrow().cover());
        assertEquals(0.5f, p.mist().orElseThrow().density());
        assertEquals(224, p.mist().orElseThrow().far());
        assertEquals(AtmosphereProfile.Pool.DAWN, p.mist().orElseThrow().pool());
        assertEquals(1, p.hush());
        AtmosphereProfile.Particles plain = p.particles().getFirst();
        assertTrue(plain.roofed() && plain.day() == 1 && plain.night() == 1 && plain.pulse() == 0 && plain.halo() == 0 && plain.above() >= 32, "particles as they were before");
        assertTrue(AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"mist\": {\"pool\": \"often\"}}")).isError());
    }

    /** A night is one number, as it was, or a colour; the clouds may have one of their own. */
    @Test
    void theNightHasAColour() {
        AtmosphereProfile grey = read("{\"haze\": {}, \"clouds\": {\"amount\": 1}, \"night\": 0.1}"), blue = read("{\"haze\": {}, \"clouds\": {\"amount\": 1, \"night\": \"#000033\"}, \"night\": \"#336699\"}");
        AtmosphereMix.Mixed one = AtmosphereMix.mix(List.of(layer("grey", grey, 1, 0)), 63);
        assertEquals(0.2f, read("{}").night().red());
        for (int c = 0; c < 3; c++) assertEquals(0.1f, one.night[c], 1e-6);
        assertEquals(0.1f, one.cloudNight[2], 1e-6, "clouds without one of their own have the rest's");
        AtmosphereMix.Mixed both = AtmosphereMix.mix(List.of(layer("grey", grey, 0.5f, 0), layer("blue", blue, 0.5f, 0)), 63);
        assertArrayEquals(new float[] {0.15f, 0.25f, 0.35f}, both.night, 1e-6f);
        assertArrayEquals(new float[] {0.05f, 0.05f, 0.15f}, both.cloudNight, 1e-6f);
        for (AtmosphereProfile p : List.of(grey, blue)) {
            assertEquals(p, AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, AtmosphereProfile.CODEC.encodeStart(JsonOps.INSTANCE, p).getOrThrow()).getOrThrow(), "written and read again");
        }
        assertTrue(AtmosphereProfile.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"night\": \"blue\"}")).isError());
    }

    /** A disaster has no clouds: as it comes up over the land's it takes them away by its strength, and what is left of them lies behind its haze. */
    @Test
    void aStormClosesOverTheClouds() {
        AtmosphereProfile land = read("{\"haze\": {\"visibility\": 200, \"sky\": 0.9}, \"clouds\": {\"dark\": \"#000000\", \"light\": \"#FFFFFF\", \"amount\": 0.8}}");
        AtmosphereProfile storm = read("{\"haze\": {\"visibility\": 24, \"sky\": 0.97}}");
        AtmosphereMix.Mixed calm = AtmosphereMix.mix(List.of(layer("land", land, 1, -2)), 63);
        assertTrue(calm.clouds);
        assertEquals(0.8f, calm.cloudAmount, 1e-6);
        assertEquals(0, calm.hazeOver, "the land's own haze is under its clouds");
        AtmosphereMix.Mixed near = AtmosphereMix.mix(List.of(layer("land", land, 1, -2), layer("storm", storm, 0.5f, 0)), 63);
        assertEquals(0.4f, near.cloudAmount, 1e-6);
        assertEquals(200f / 224, near.hazeOver, 1e-4, "by how thick each haze is");
        assertEquals(0.97f, near.skyOver, 1e-6);
        AtmosphereMix.Mixed in = AtmosphereMix.mix(List.of(layer("land", land, 1, -2), layer("storm", storm, 1, 0)), 63);
        assertFalse(in.clouds, "nothing is left of them in the middle of it");
    }

    @Test
    void twoLandsShareTheirCloudsAndMist() {
        AtmosphereProfile a = read("{\"clouds\": {\"dark\": \"#000000\", \"cover\": 0.4, \"amount\": 0.8}, \"mist\": {\"density\": 0.06, \"height\": 1, \"pool\": \"always\"}, \"hush\": 0.8}");
        AtmosphereProfile b = read("{\"clouds\": {\"dark\": \"#FFFFFF\", \"cover\": 0.8, \"amount\": 0.8}, \"mist\": {\"density\": 0.02, \"height\": 3, \"pool\": \"dawn\"}}");
        AtmosphereMix.Mixed m = AtmosphereMix.mix(List.of(layer("a", a, 0.5f, -2), layer("b", b, 0.5f, -2)), 63);
        assertEquals(0.5f, m.cloudDark[0], 1e-6);
        assertEquals(0.6f, m.cloudCover, 1e-6);
        assertEquals(0.8f, m.cloudAmount, 1e-6, "as much of them as in each");
        assertEquals(0.04f, m.mistDensity, 1e-6);
        assertEquals(1.5f, m.mistHeight, 1e-6, "by how much mist each brings");
        assertEquals(0.5f, m.poolAlways, 1e-6);
        assertEquals(0.5f, m.poolDawn, 1e-6);
        assertEquals(0.4f, m.hush, 1e-6);
    }

    // What mist may hide.

    /** Those who hunt a player do not see the mist: whatever it is, with the haze it covers at most half of what is within thirty blocks. */
    @Test
    void whatIsNearIsNeverMoreThanHalfCovered() {
        Random random = new Random(1);
        for (int i = 0; i < 20000; i++) {
            double distance = random.nextDouble() * MistMath.CLEAR, haze = HazeMath.densityFor(8 + random.nextFloat() * 504) * distance;
            double mist = MistMath.drawn(random.nextDouble() * random.nextInt(100), MistMath.room(distance, random.nextDouble() * 12 - 3, random.nextDouble() * 2 - 1, haze));
            assertTrue(mist >= 0);
            assertTrue(HazeMath.cover(haze + mist) <= Math.max(0.5, HazeMath.cover(haze)) + 1e-9, "covered by " + HazeMath.cover(haze + mist) + " at " + distance);
        }
        // Who stands up from the ground is clearer than the ground, and more so further off.
        assertEquals(0.36, HazeMath.cover(MistMath.drawn(1e6, MistMath.room(30, 1.6, 0, 0))), 0.01);
        assertEquals(0.59, HazeMath.cover(MistMath.drawn(1e6, MistMath.room(60, 1.6, 0, 0))), 0.01);
        assertTrue(HazeMath.cover(MistMath.drawn(1e6, MistMath.room(60, 0, -0.1, 0))) > 0.95, "the ground is gone by then");
        // A crown goes with the slope it stands on, and up a hill less is gone than down into a valley.
        assertEquals(MistMath.room(60, 0, 0, 0), MistMath.room(60, 8, 0, 0), 1e-9, "a crown stands cut out of the ground behind it");
        assertEquals(MistMath.room(60, 0, 0.3, 0), MistMath.room(60, 1.6, 0.3, 0), 1e-9, "a line along the hill, where it is a little higher than the map");
        assertEquals(0.79, HazeMath.cover(MistMath.drawn(1e6, MistMath.room(60, 0, 0.3, 0))), 0.01);
        // Thin mist is drawn as it is, and behind a storm's haze there is none.
        assertEquals(0.01, MistMath.drawn(0.01, MistMath.room(30, 0, 0, 0)), 1e-4);
        assertEquals(0, MistMath.drawn(5, MistMath.room(30, 0, 0, HazeMath.densityFor(24) * 30)));
    }

    /** What the clouds are moved by is worked out in Java, how wide they lie in the shader: with other numbers they would run ahead of the camera. */
    @Test
    void theCloudsAreAsWideInTheShader() throws IOException {
        String clouds = Files.readString(Path.of(System.getProperty("apoc.resources", "src/main/resources"), "assets/apoc_fx/shaders/include/clouds.glsl"));
        assertEquals(AirNoise.MASSES_WIDE, constant(clouds, "CLOUD_MASSES"));
        assertEquals(AirNoise.BILLOWS_WIDE, constant(clouds, "CLOUD_BILLOWS"));
        assertEquals(AtmosphereClient.CLOUD_HEIGHT, constant(clouds, "CLOUD_HEIGHT"));
        assertTrue(clouds.contains("const mat2 CLOUD_TURN = mat2(0.80, 0.60, -0.60, 0.80);"), "as the renderer turns the billows");
    }

    /** The shader has the same numbers and applies them; that the picture keeps the rule is measured in the scene {@code air_rule}. */
    @Test
    void theShaderKeepsTheSameRule() throws IOException {
        String mist = Files.readString(Path.of(System.getProperty("apoc.resources", "src/main/resources"), "assets/apoc_fx/shaders/include/mist.glsl"));
        assertEquals(MistMath.CLEAR, constant(mist, "MIST_CLEAR"));
        assertEquals(MistMath.GROUND, constant(mist, "MIST_GROUND"));
        assertEquals(MistMath.FURTHER, constant(mist, "MIST_FURTHER"));
        assertEquals(MistMath.RISING, constant(mist, "MIST_RISING"));
        assertEquals(MistMath.RISES, constant(mist, "MIST_RISES"));
        assertEquals(MistMath.STANDS, constant(mist, "MIST_STANDS"));
        assertEquals(MistMath.MAN, constant(mist, "MIST_MAN"));
        assertEquals(MistMath.OVER, constant(mist, "MIST_OVER"));
        assertEquals(MistMath.POOL_DENSITY, constant(mist, "POOL_DENSITY"));
        assertTrue(mist.contains("float rises = smoothstep(0.0, MIST_RISES, dir.y), further = mix(MIST_FURTHER, MIST_RISING, rises);"));
        assertTrue(mist.contains("float ground = MIST_GROUND + further * max(dist - MIST_CLEAR, 0.0), stands = MIST_STANDS * max(dist, MIST_CLEAR) / MIST_CLEAR;"));
        assertTrue(mist.contains("float man = clamp(h0 - 0.5, 0.0, 1.0) * (1.0 - smoothstep(MIST_MAN, MIST_OVER, h0)) * (1.0 - rises);"));
        assertTrue(mist.contains("float room = max(mix(ground, stands, man) - hazeOptical("), "how much room there is");
        assertTrue(mist.contains("room * (1.0 - exp(-sum / room))"), "and that no more is drawn");
    }

    private static float constant(String source, String name) {
        Matcher m = Pattern.compile("const float " + name + " = ([\\d.]+);").matcher(source);
        assertTrue(m.find(), name);
        return Float.parseFloat(m.group(1));
    }

    // The land.

    private static float[] settle(GroundMap map, int x, int z, GroundMap.Ground ground) {
        for (int i = 0; i < 200; i++) map.tick(x, z, ground);
        return map.texels();
    }

    private static int cell(int x, int z) {
        return (Math.floorMod(Math.floorDiv(z, GroundMap.CELL), GroundMap.CELLS) * GroundMap.CELLS + Math.floorMod(Math.floorDiv(x, GroundMap.CELL), GroundMap.CELLS)) * 4;
    }

    @Test
    void mistRunsIntoTheLowGroundOnly() {
        // A plain at 70 with a bowl 12 deep, 24 across from rim to middle, at 40, 40; and a hill as high at -60, -60.
        GroundMap.Ground land = (x, z) -> (float) (70 - 12 * Math.max(0, 1 - Math.hypot(x - 40, z - 40) / 24) + 12 * Math.max(0, 1 - Math.hypot(x + 60, z + 60) / 24));
        float[] t = settle(new GroundMap(), 0, 0, land);
        int bowl = cell(40, 40), hill = cell(-60, -60), plain = cell(0, -100);
        assertTrue(t[bowl + 1] > 4 && t[bowl + 1] <= GroundMap.DEEPEST, "the bowl holds " + t[bowl + 1]);
        assertTrue(t[bowl] + t[bowl + 1] < 70, "and does not run over");
        assertTrue(t[hill + 1] < -4, "none on the hill: " + t[hill + 1]);
        assertEquals(0, t[plain + 1], 0.6, "none to speak of on the plain");
        assertEquals(1, t[plain + 2], 1e-6);
        // Its top is level: what is higher in the bowl stands out of it, or nearer to it by as much as it is higher.
        int side = cell(40, 52);
        assertEquals(t[bowl] + t[bowl + 1], t[side] + t[side + 1], 1, "the top over the middle and half way up the side");
        // A valley deeper than that is not filled any deeper.
        float[] deep = settle(new GroundMap(), 0, 0, (x, z) -> Math.abs(x) < 24 ? 20 : 100);
        assertEquals(GroundMap.DEEPEST, deep[cell(0, 0) + 1], 1e-6);
    }

    /** On a slope the lowest ground near by is always lower: no pool may come of that. */
    @Test
    void mistDoesNotStayOnASlope() {
        for (float steep : new float[] {0.1f, 0.5f, 1}) {
            float[] t = settle(new GroundMap(), 0, 0, (x, z) -> steep * x);
            for (int x = -100; x <= 100; x += 20) assertTrue(t[cell(x, 0) + 1] <= 0, "a pool of " + t[cell(x, 0) + 1] + " on a slope of " + steep);
        }
    }

    @Test
    void housesAreNotTheGround() {
        // A house of 8 by 8, 9 high, on a slope of one in four.
        GroundMap.Ground land = (x, z) -> 64 + Math.floorDiv(x, 4) + (x >= 0 && x < 8 && z >= 0 && z < 8 ? 9 : 0);
        float[] t = settle(new GroundMap(), 20, 0, land);
        for (int x = 2; x < 8; x += 4) for (int z = 2; z < 8; z += 4) {
            assertEquals(64 + x / 4, t[cell(x, z)], 1, "where the house stands");
            assertEquals(9, t[cell(x, z) + 3], 1, "so high there is no mist over the ground: it is in its rooms");
        }
        assertEquals(64 + 10, t[cell(42, 2)], 1e-6, "the slope is as it is");
        assertEquals(0, t[cell(42, 2) + 3], "and nothing is built on it");
    }

    @Test
    void aMoveReadsOnlyWhatComesIntoReach() {
        GroundMap map = new GroundMap();
        int[] asked = new int[1];
        GroundMap.Ground land = (x, z) -> {
            asked[0]++;
            return 64;
        };
        settle(map, 0, 0, land);
        assertFalse(map.tick(1, 1, land), "nothing new: no new texture");
        asked[0] = 0;
        map.tick(GroundMap.CELL + 1, 1, land);
        assertEquals(GroundMap.CELLS + GroundMap.AGAIN, asked[0], "one row, and those read again every tick");
        asked[0] = 0;
        map.tick(100000, 100000, land);
        assertEquals(GroundMap.NEW + GroundMap.AGAIN, asked[0], "far away: so many at once and no more");
    }

    /** After a landing the land comes chunk by chunk: each has its mist as it comes, and not seconds after it. */
    @Test
    void aChunkThatComesIsReadAtOnce() {
        GroundMap map = new GroundMap();
        boolean[] there = new boolean[1];
        GroundMap.Ground land = (x, z) -> there[0] && x >= 32 && x < 48 && z >= 0 && z < 16 ? 64 : Float.NaN;
        settle(map, 0, 0, land);
        there[0] = true;
        map.arrived(2, 0);
        for (int i = 0; i < 20; i++) map.tick(0, 0, land);
        for (int x = 34; x < 48; x += 4) for (int z = 2; z < 16; z += 4) assertEquals(1, map.texels()[cell(x, z) + 2], 1e-6, "at " + x + ", " + z);
    }

    /** No mist over land that is not there yet; it comes up once it is, and changes of the land are seen. */
    @Test
    void landNotLoadedHasNoMist() {
        GroundMap map = new GroundMap();
        float[] t = settle(map, 0, 0, (x, z) -> x < 0 ? 64 : Float.NaN);
        assertEquals(1, t[cell(-30, 0) + 2], 1e-6);
        assertEquals(0, t[cell(30, 0) + 2]);
        assertEquals(64, t[cell(6, 0)], 1e-3, "what is beside it is not drawn down");
        t = settle(map, 0, 0, (x, z) -> 70);
        assertEquals(1, t[cell(30, 0) + 2], 1e-6);
        assertEquals(70, t[cell(-30, 0)], 1e-6);
        map.clear();
        map.tick(0, 0, (x, z) -> Float.NaN);
        assertEquals(0, map.texels()[cell(-30, 0) + 2], "another level");
    }

    // The noise.

    @Test
    void theNoiseHasNoSeamAndEveryValueIsAsFrequent() {
        short[] n = AirNoise.make();
        int s = AirNoise.SIZE;
        for (int c = 0; c < AirNoise.CHANNELS; c++) {
            double inside = 0, seam = 0;
            int[] tenth = new int[10];
            for (int j = 0; j < s; j++) {
                for (int i = 0; i < s; i++) tenth[Math.min(9, (int) (at(n, i, j, c) * 10))]++;
                inside = Math.max(inside, Math.abs(at(n, 200, j, c) - at(n, 201, j, c)) + Math.abs(at(n, j, 200, c) - at(n, j, 201, c)));
                seam = Math.max(seam, Math.abs(at(n, s - 1, j, c) - at(n, 0, j, c)) + Math.abs(at(n, j, s - 1, c) - at(n, j, 0, c)));
            }
            assertTrue(seam < 2 * inside + 0.02, "channel " + c + " has a seam of " + seam + " where it changes by " + inside);
            for (int t : tenth) assertEquals(0.1, (double) t / (s * s), 0.01, "channel " + c);
        }
    }

    private static double at(short[] n, int i, int j, int c) {
        return (n[(j * AirNoise.SIZE + i) * AirNoise.CHANNELS + c] & 0xFFFF) / 65535.0;
    }
}
