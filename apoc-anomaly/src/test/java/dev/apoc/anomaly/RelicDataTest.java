package dev.apoc.anomaly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.anomaly.relic.Seek;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What of the relics can be told without a world. */
class RelicDataTest {
    private static final Path DATA = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("data");

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(DATA.resolve(path))).getAsJsonObject();
    }

    /** The better one is, the more seldom it is found: a relic without a weight would be as rare as the zero crystal. */
    @Test
    void theyAreFoundByTheirQuality() throws IOException {
        Map<String, Integer> weights = new HashMap<>();
        Map.of("epic", 10, "legendary", 4, "mythic", 1).forEach((quality, weight) -> {
            try {
                for (JsonElement e : read("apoc_raid/tags/item/quality/" + quality + ".json").getAsJsonArray("values")) weights.put(e.getAsString(), weight);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        JsonObject pool = read("apoc_anomaly/loot_table/relics.json").getAsJsonArray("pools").get(0).getAsJsonObject();
        for (JsonElement e : pool.getAsJsonArray("entries")) {
            JsonObject entry = e.getAsJsonObject();
            String name = entry.get("name").getAsString();
            int weight = entry.has("weight") ? entry.get("weight").getAsInt() : 1;
            if (weights.containsKey(name)) assertEquals(weights.get(name), weight, name);
            else assertTrue(weight >= 10, name + ", less than epic, is as rare as " + weight);
        }
    }

    /** 指北锥 turns the faster the nearer an anomaly is, and idles without one. */
    @Test
    void theConeTurnsFasterTheNearer() {
        float idle = Seek.speed(-1, 64), last = Seek.speed(64, 64);
        assertTrue(idle > 0 && idle < last, idle + ", " + last);
        for (int away = 63; away >= 0; away--) {
            float now = Seek.speed(away, 64);
            assertTrue(now > last, "at " + away + ": " + now + ", further " + last);
            last = now;
        }
        assertEquals(idle, Seek.speed(65, 64));
    }
}
