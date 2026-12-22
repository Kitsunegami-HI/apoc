package dev.apoc.raid.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * raid's own {@code loot_value} file knows every building apoc-facility puts in the world and every lock its cards open:
 * one it does not know is worth as little as the wild, and nothing says so in game.
 */
class LootPlacesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path FACILITY = RESOURCES.resolve("../../../../apoc-facility/src/main/resources").normalize();

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static JsonObject values() throws IOException {
        return read(RESOURCES.resolve("data/apoc_raid/apoc_raid/loot_value/default.json"));
    }

    @Test
    void everyBuildingHasItsValue() throws IOException {
        Set<String> left = new TreeSet<>();
        for (JsonElement e : read(FACILITY.resolve("data/apoc_facility/worldgen/structure_set/military.json")).getAsJsonArray("structures")) {
            left.add(e.getAsJsonObject().get("structure").getAsString());
        }
        assertFalse(left.isEmpty(), "no buildings read");
        left.removeAll(values().getAsJsonObject("structures").keySet());
        assertEquals(Set.of(), left, "buildings without a value");
    }

    @Test
    void everyRoomHasItsValue() throws IOException {
        // apoc_facility.room.<category>: what a card or key opens, as its tooltip names it.
        String room = "apoc_facility.room.";
        Set<String> left = new TreeSet<>();
        for (String key : read(FACILITY.resolve("assets/apoc_facility/lang/en_us.json")).keySet()) {
            if (key.startsWith(room)) left.add(key.substring(room.length()).replaceFirst("\\.", ":"));
        }
        assertFalse(left.isEmpty(), "no rooms read");
        left.removeAll(values().getAsJsonObject("locks").keySet());
        assertEquals(Set.of(), left, "locked rooms without a value");
    }
}
