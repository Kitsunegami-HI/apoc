package dev.apoc.raid.renewal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The tag {@code #apoc_raid:renewed} names every building apoc-facility puts in the world but the safehouses: one left out stays as it was left, and nothing says so in game. */
class RenewedStructuresTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path FACILITY = RESOURCES.resolve("../../../../apoc-facility/src/main/resources").normalize();

    @Test
    void everyBuildingButTheSafehousesIsRenewed() throws IOException {
        Set<String> built = new TreeSet<>();
        try (Stream<Path> files = Files.list(FACILITY.resolve("data/apoc_facility/worldgen/structure"))) {
            files.filter(Files::isRegularFile).map(file -> file.getFileName().toString().replace(".json", "")).filter(name -> !name.startsWith("safehouse")).forEach(name -> built.add("apoc_facility:" + name));
        }
        Set<String> renewed = new TreeSet<>();
        for (JsonElement e : JsonParser.parseString(Files.readString(RESOURCES.resolve("data/apoc_raid/tags/worldgen/structure/renewed.json"))).getAsJsonObject().getAsJsonArray("values")) {
            renewed.add(e.getAsJsonObject().get("id").getAsString());
        }
        assertEquals(built, renewed);
    }
}
