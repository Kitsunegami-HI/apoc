package dev.apoc.fx.atmosphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.List;
import java.util.Optional;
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
                + " \"particles\": [{\"count\": 100000, \"radius\": 100}]}");
        assertEquals(8, p.haze().orElseThrow().visibility());
        assertEquals(2, p.grade().orElseThrow().saturation());
        assertEquals(FlashSchedule.MAX_BRIGHTNESS, p.flash().orElseThrow().brightness());
        assertEquals(AtmosphereProfile.Particles.MAX_COUNT, p.particles().getFirst().count());
        assertEquals(32, p.particles().getFirst().radius());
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
        AtmosphereMix.Mixed m = AtmosphereMix.mix(List.of(new AtmosphereMix.Layer("ash", ash, west, 1, 0)), 63);
        assertEquals(-10, m.windX, 1e-4, "90 blows towards the west (-x)");
        assertEquals(0, m.windZ, 1e-4);
        assertTrue(m.toward);
        assertEquals(500, m.towardX);
        assertEquals(0.8f, m.directional, 1e-6);
        // Without a point or bearing from the call, the directional haze has nowhere to go.
        assertEquals(0, AtmosphereMix.mix(List.of(layer("ash", ash, 1, 0)), 63).directional);
        // The profile's own wind: 250 degrees at 6 a second.
        AtmosphereMix.Mixed own = AtmosphereMix.mix(List.of(layer("ash", ash, 1, 0)), 63);
        assertEquals(6, Math.hypot(own.windX, own.windZ), 1e-4);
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
