package dev.apoc.anomaly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Where apoc-raid's containers get bolts: its pools are read there, so not loaded in this mod's GameTests. */
class BoltLootTest {
    private static final Path POOLS = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("data/apoc_anomaly/apoc_raid/loot_pool");

    /** A few among the junk, in the towns as elsewhere, and only with apoc-raid. */
    @Test
    void boltsAreAmongTheJunkInBothThemes() throws IOException {
        for (String[] pool : new String[][] {{"bolts", "apoc_raid:military"}, {"bolts_civil", "apoc_raid:civil"}}) {
            JsonObject read = JsonParser.parseString(Files.readString(POOLS.resolve(pool[0] + ".json"))).getAsJsonObject();
            JsonObject condition = read.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject();
            assertEquals("neoforge:mod_loaded apoc_raid", condition.get("type").getAsString() + " " + condition.get("modid").getAsString(), pool[0]);
            assertEquals(pool[1], read.has("theme") ? read.get("theme").getAsString() : "apoc_raid:military", pool[0]);
            assertEquals("junk", read.get("sort").getAsString(), pool[0]);
            JsonObject item = read.getAsJsonArray("items").get(0).getAsJsonObject();
            assertEquals("apoc_anomaly:bolt", item.get("item").getAsString(), pool[0]);
            // The junk there is weighs 110 to 120 in all.
            assertTrue(item.get("weight").getAsInt() <= 5, pool[0] + " has more than a few");
        }
    }
}
