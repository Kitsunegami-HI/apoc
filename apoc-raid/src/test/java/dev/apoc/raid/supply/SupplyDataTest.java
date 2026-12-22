package dev.apoc.raid.supply;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The survivors' supplies' data: the themes, what they are bought from, and what is to be found and bought beside them. */
class SupplyDataTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path DATA = RESOURCES.resolve("data/apoc_raid/apoc_raid");

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static Map<String, JsonObject> themes() throws IOException {
        Map<String, JsonObject> all = new TreeMap<>();
        try (Stream<Path> files = Files.list(DATA.resolve("supply_theme"))) {
            for (Path file : files.toList()) all.put(file.getFileName().toString().replace(".json", ""), read(file));
        }
        return all;
    }

    @Test
    void thereAreSevenThemesEachNamedAndBoughtFromPoolsThereAre() throws IOException {
        Map<String, JsonObject> themes = themes();
        assertEquals(List.of("food", "gear", "materials", "medicine", "sundries", "vaccine", "weapons"), List.copyOf(themes.keySet()));
        JsonObject zh = read(RESOURCES.resolve("assets/apoc_raid/lang/zh_cn.json")), en = read(RESOURCES.resolve("assets/apoc_raid/lang/en_us.json"));
        for (Map.Entry<String, JsonObject> theme : themes.entrySet()) {
            String key = "supply_theme.apoc_raid." + theme.getKey();
            assertTrue(zh.has(key) && en.has(key), key + " has no name");
            // Without the mods the pools are from, there still is something: a pool of our own things, or things named.
            boolean always = false;
            for (JsonElement roll : theme.getValue().getAsJsonArray("rolls")) {
                for (JsonElement one : roll.getAsJsonObject().getAsJsonArray("from")) {
                    JsonObject choice = one.getAsJsonObject();
                    JsonArray pools = choice.has("pools") ? choice.getAsJsonArray("pools") : new JsonArray();
                    always |= choice.has("items");
                    for (JsonElement pool : pools) {
                        String id = pool.getAsString();
                        assertTrue(id.startsWith("apoc_raid:"), id);
                        Path file = DATA.resolve("loot_pool/" + id.substring("apoc_raid:".length()) + ".json");
                        assertTrue(Files.exists(file), theme.getKey() + " buys from " + id + ", which there is not");
                        always |= !read(file).has("neoforge:conditions");
                    }
                }
            }
            assertTrue(always, theme.getKey() + " has nothing without other mods");
        }
    }

    /** Eight in ten of the guns, and of what is shot, are from the last world war, under two in ten from the cold war, the rest newer. */
    @Test
    void theWeaponsAreMostlyOld() throws IOException {
        int guns = 0;
        for (JsonElement roll : themes().get("weapons").getAsJsonArray("rolls")) {
            Map<String, Double> share = new TreeMap<>();
            for (JsonElement one : roll.getAsJsonObject().getAsJsonArray("from")) {
                JsonObject choice = one.getAsJsonObject();
                if (choice.has("fallback") || !choice.has("weight")) continue;
                String first = choice.getAsJsonArray("pools").get(0).getAsString();
                share.merge(first.contains("/old_") ? "old" : first.contains("/cold_war_") ? "cold" : "modern", choice.get("weight").getAsDouble(), Double::sum);
                for (JsonElement pool : choice.getAsJsonArray("pools")) {
                    String era = first.contains("/cold_war_") ? "/cold_war_" : first.contains("/old_") ? "/old_" : "/modern_";
                    assertTrue(pool.getAsString().contains(era), pool + " among those of " + first);
                }
            }
            if (share.isEmpty()) continue;
            guns++;
            assertEquals(Map.of("old", 80.0, "cold", 18.0, "modern", 2.0), share);
        }
        assertEquals(2, guns, "the rolls for guns and for what is shot");
    }

    @Test
    void theFlareIsFoundOnlyBehindLocksAndIsWorthSomething() throws IOException {
        JsonObject prize = read(DATA.resolve("loot_prize/survivor_flare.json"));
        assertTrue(!prize.getAsJsonArray("locks").isEmpty(), "it is found anywhere");
        assertEquals("apoc_raid:survivor_flare", prize.getAsJsonArray("items").get(0).getAsJsonObject().get("item").getAsString());
        double value = read(RESOURCES.resolve("data/apoc_raid/apoc_trade/value/supplies.json")).getAsJsonObject("values").get("apoc_raid:survivor_flare").getAsDouble();
        assertTrue(value >= 200 && value <= 400, "worth " + value);
        try (Stream<Path> files = Files.walk(RESOURCES.resolve("data"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json") && !p.endsWith("survivor_flare.json") && !p.endsWith("supplies.json")).toList()) {
                assertTrue(!Files.readString(file).contains("survivor_flare"), file + " has it too");
            }
        }
    }
}
