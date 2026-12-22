package dev.apoc.raid.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which buildings are quiet underground, as apoc-facility, which is not here as the GameTests run, puts them in the world. */
class NoSpawnsUndergroundTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path BUILDINGS = RESOURCES.resolve("../../../../apoc-facility/src/main/resources/data/apoc_facility/worldgen/structure").normalize();

    @Test
    void bothPrepperBunkersAre() throws IOException {
        List<String> named = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(Files.readString(RESOURCES.resolve("data/apoc_raid/tags/worldgen/structure/no_spawns_underground.json")))
                .getAsJsonObject().getAsJsonArray("values")) {
            named.add(e.getAsJsonObject().get("id").getAsString());
        }
        named.remove("#apoc_raid:gametest/no_spawns_underground");
        assertEquals(List.of("apoc_facility:prepper_bunker", "apoc_facility:prepper_bunker_desert"), named);
        for (String id : named) assertTrue(Files.exists(BUILDINGS.resolve(id.substring("apoc_facility:".length()) + ".json")), id + " is no building");
    }
}
