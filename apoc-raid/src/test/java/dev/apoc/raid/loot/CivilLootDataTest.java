package dev.apoc.raid.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What there is in the towns: things there are, at the price they fetch, with the other mods' things behind a condition. */
class CivilLootDataTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path MODULES = RESOURCES.resolve("../../../..").normalize();
    private static final Path RAID = RESOURCES.resolve("data/apoc_raid/apoc_raid");

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static List<Path> under(Path dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(f -> f.toString().endsWith(".json") && !f.toString().contains("gametest")).toList();
        }
    }

    private static String id(JsonElement item) {
        return item.isJsonPrimitive() ? item.getAsString() : item.getAsJsonObject().get("id").getAsString();
    }

    @Test
    void thePoolsNameRealThings() throws IOException {
        List<Path> pools = under(RAID.resolve("loot_pool/civil"));
        assertTrue(pools.size() >= 9, "only " + pools);
        for (Path file : pools) {
            JsonObject pool = read(file);
            assertEquals("apoc_raid:civil", pool.get("theme").getAsString(), file.toString());
            JsonObject when = pool.has("neoforge:conditions") ? pool.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject() : new JsonObject();
            // One for when a mod is not there has nothing of it.
            String mod = when.has("modid") ? when.get("modid").getAsString() : "apoc_raid";
            Set<String> ids = new TreeSet<>();
            for (JsonElement e : pool.getAsJsonArray("items")) {
                String id = id(e.getAsJsonObject().get("item")), of = id.substring(0, id.indexOf(':'));
                assertTrue(ids.add(id) || !e.getAsJsonObject().get("item").isJsonPrimitive(), id + " twice in " + file);
                if (of.equals("minecraft")) continue;
                assertEquals(mod, of, id + " in " + file + ", which does not ask for its mod");
                JsonObject names = read(MODULES.resolve(mod.replace('_', '-') + "/src/main/resources/assets/" + mod + "/lang/en_us.json"));
                assertTrue(names.has("item." + id.replace(':', '.')) || names.has("block." + id.replace(':', '.')), "there is no " + id);
            }
        }
    }

    @Test
    void thingsAreWorthWhatTheyFetch() throws IOException {
        TreeMap<String, Double> values = new TreeMap<>();
        for (String mod : List.of("trade", "raid", "optics", "anomaly", "guns")) {
            for (Path file : under(MODULES.resolve("apoc-" + mod + "/src/main/resources/data/apoc_" + mod + "/apoc_trade/value"))) {
                JsonObject all = read(file);
                if (all.has("values")) all.getAsJsonObject("values").entrySet().forEach(e -> { if (e.getValue().isJsonPrimitive()) values.put(e.getKey(), e.getValue().getAsDouble()); });
            }
        }
        int known = 0;
        for (Path file : under(RAID.resolve("loot_pool/civil"))) {
            for (JsonElement e : read(file).getAsJsonArray("items")) {
                String id = id(e.getAsJsonObject().get("item"));
                Double value = values.get(id);
                if (value == null || !e.getAsJsonObject().get("item").isJsonPrimitive()) continue;
                known++;
                assertEquals(value, e.getAsJsonObject().get("worth").getAsDouble(), id + " in " + file.getFileName());
            }
        }
        assertTrue(known > 80, "only " + known + " with a price");
    }

    /** The food, the clothes, the medicine, the books, the batteries, the money: each sort people had has a pool that needs no other mod. */
    @Test
    void everySortPeopleHadIsThere() throws IOException {
        Set<String> sorts = new TreeSet<>();
        for (Path file : under(RAID.resolve("loot_pool/civil"))) if (!read(file).has("neoforge:conditions")) sorts.add(read(file).get("sort").getAsString());
        assertEquals(new TreeSet<>(Set.of("food", "household", "junk", "gear", "goods", "medicine", "papers", "electronics", "valuables")), sorts);
        assertEquals("apoc_raid:civil", read(RAID.resolve("loot_value/default.json")).getAsJsonObject("town").get("theme").getAsString());
    }
}
