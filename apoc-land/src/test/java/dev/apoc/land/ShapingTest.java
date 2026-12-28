package dev.apoc.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The buildings that shape the land round them, as their own files say, are those this mod is told of ({@code #apoc_land:shaping}). */
class ShapingTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path FACILITY = RESOURCES.resolve("../../../../apoc-facility/src/main/resources").normalize();

    @Test
    void everyBuildingWithEarthworkIsInTheTag() throws IOException {
        Set<String> shaping = new TreeSet<>(), told = new TreeSet<>();
        try (Stream<Path> files = Files.list(FACILITY.resolve("data/apoc_facility/worldgen/structure"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (read(file).has("earthwork")) shaping.add("apoc_facility:" + file.getFileName().toString().replace(".json", ""));
            }
        }
        read(RESOURCES.resolve("data/apoc_land/tags/worldgen/structure/shaping.json")).getAsJsonArray("values")
                .forEach(value -> told.add(value.getAsJsonObject().get("id").getAsString()));
        assertEquals(shaping, told);
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
