package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

/** The Geiger counter's clicks and dial: how many clicks for how much radiation, and that its sounds and looks are all there. */
class GeigerTest {
    private static final Path ASSETS = Path.of(System.getProperty("apoc.resources")).resolve("assets/apoc_medical");

    @Test
    void moreRadiationMoreClicks() {
        assertEquals(0, GeigerClicks.rate(0));
        double last = 0;
        for (float reading : new float[] {0.01f, 0.05f, 0.1f, 0.5f, 1, 3, 10}) {
            assertTrue(GeigerClicks.rate(reading) > last, "no more at " + reading + ": " + GeigerClicks.rate(reading));
            last = GeigerClicks.rate(reading);
        }
        assertEquals(16, GeigerClicks.rate(1), 1e-9);
        assertEquals(GeigerClicks.MOST, GeigerClicks.rate(1000));
    }

    /** As many as they ought to be over time, and no two ticks alike: as much spread as chance gives (the variance is the mean). */
    @Test
    void chanceHasTheirNumber() {
        RandomSource random = RandomSource.create(42);
        for (double mean : new double[] {0.05, 0.8, 8}) {
            double sum = 0, squares = 0;
            int times = 40000;
            for (int i = 0; i < times; i++) {
                int n = GeigerClicks.drawn(mean, random);
                sum += n;
                squares += (double) n * n;
            }
            double is = sum / times;
            assertEquals(mean, is, mean * 0.05);
            assertEquals(mean, squares / times - is * is, mean * 0.08);
        }
        for (int i = 0; i < 1000; i++) assertEquals(0, GeigerClicks.drawn(0, random));
    }

    @Test
    void theSoundsAreThere() throws IOException {
        JsonObject sounds = JsonParser.parseString(Files.readString(ASSETS.resolve("sounds.json"))).getAsJsonObject();
        Set<String> named = new HashSet<>();
        for (String event : new String[] {"geiger.click", "geiger.crackle", "geiger.roar", "geiger.switch_on", "geiger.switch_off"}) {
            for (JsonElement one : sounds.getAsJsonObject(event).getAsJsonArray("sounds")) named.add(one.getAsJsonObject().get("name").getAsString());
        }
        Set<String> files = new HashSet<>();
        try (var dir = Files.list(ASSETS.resolve("sounds/geiger"))) {
            dir.forEach(p -> files.add("apoc_medical:geiger/" + p.getFileName().toString().replace(".ogg", "")));
        }
        assertEquals(files, named);
    }

    @Test
    void theNeedleHasAPictureForEach() throws IOException {
        JsonArray looks = JsonParser.parseString(Files.readString(ASSETS.resolve("models/item/geiger_counter.json"))).getAsJsonObject().getAsJsonArray("overrides");
        float[] is = {GeigerDial.needle(true, 0), GeigerDial.needle(true, 0.01f), GeigerDial.needle(true, GeigerDial.MID), GeigerDial.needle(true, GeigerDial.HIGH)};
        assertEquals(is.length, looks.size());
        for (int i = 0; i < is.length; i++) {
            JsonObject look = looks.get(i).getAsJsonObject();
            assertEquals(is[i], look.getAsJsonObject("predicate").get("apoc_medical:geiger").getAsFloat());
            String model = look.get("model").getAsString().replace("apoc_medical:", "");
            assertTrue(Files.isRegularFile(ASSETS.resolve("models/" + model + ".json")) && Files.isRegularFile(ASSETS.resolve("textures/" + model + ".png")), "no " + model);
        }
        assertEquals(0, GeigerDial.needle(false, 5));
    }

    @Test
    void theReadingIsShort() {
        assertEquals("0.01", GeigerDial.number(0.01f));
        assertEquals("9.90", GeigerDial.number(9.9f));
        assertEquals("12.5", GeigerDial.number(12.49f));
    }
}
