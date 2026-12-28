package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What raid's data says of the icebreaker by name: apoc-facility, which has her, is not here as the GameTests run. */
class NoSpawnsInsideTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath(), DATA = RESOURCES.resolve("data/apoc_raid/apoc_raid");
    private static final Path FACILITY = RESOURCES.resolve("../../../../apoc-facility/src/main/resources/data/apoc_facility").normalize();
    private static final String SHIP = "apoc_facility:icebreaker";

    @Test
    void theIcebreakerIsQuietInAllHerRooms() throws IOException {
        List<String> named = new ArrayList<>();
        for (JsonElement e : read(RESOURCES.resolve("data/apoc_raid/tags/worldgen/structure/no_spawns_inside.json")).getAsJsonArray("values")) named.add(e.getAsJsonObject().get("id").getAsString());
        assertEquals(List.of(SHIP, "#apoc_raid:gametest/no_spawns_inside"), named);
        assertTrue(Files.exists(FACILITY.resolve("worldgen/structure/icebreaker.json")));
    }

    /** One canister at least in every crate of her store, and in nothing behind her key that holds no machine parts: the captain's boxes. */
    @Test
    void herStoreHasFuel() throws IOException {
        JsonObject always = read(DATA.resolve("loot_prize/ship_fuel.json")), more = read(DATA.resolve("loot_prize/ship_fuel_more.json"));
        assertEquals(1, always.get("chance").getAsDouble());
        assertTrue(more.get("chance").getAsDouble() < 1);
        for (JsonObject prize : List.of(always, more)) {
            assertEquals("[\"" + SHIP + "\"]", prize.get("structures").toString());
            assertEquals("[\"apoc_facility:ship_stores\"]", prize.get("locks").toString());
            assertEquals("apoc_ark:fuel_canister", prize.getAsJsonArray("items").get(0).getAsJsonObject().get("item").getAsString());
            String sort = prize.get("sort").getAsString();
            assertTrue(sorts("large_crate").contains(sort), "a shipping crate holds no " + sort);
            for (String kind : List.of("safe", "suitcase", "locker", "supply", "file_cabinet")) assertTrue(!sorts(kind).contains(sort), "a " + kind + " may have one, too");
        }
    }

    private static List<String> sorts(String kind) throws IOException {
        return read(DATA.resolve("container_type/" + kind + ".json")).getAsJsonArray("sorts").asList().stream().map(JsonElement::getAsString).toList();
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
