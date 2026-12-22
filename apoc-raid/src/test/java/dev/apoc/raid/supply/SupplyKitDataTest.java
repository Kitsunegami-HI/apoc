package dev.apoc.raid.supply;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The three kits of the ark's supply pods, and their flares on the quartermaster's shelf: what there is in each, and what it costs. */
class SupplyKitDataTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path MODULES = RESOURCES.resolve("../../../..").normalize();
    private static final List<String> KITS = List.of("green", "blue", "gold");

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static JsonObject kit(String name) throws IOException {
        return read(RESOURCES.resolve("data/apoc_raid/apoc_raid/supply_kit/" + name + ".json"));
    }

    private static Map<String, Integer> lines(JsonObject kit, String of) {
        Map<String, Integer> lines = new LinkedHashMap<>();
        for (JsonElement e : kit.getAsJsonArray(of)) {
            JsonObject line = e.getAsJsonObject();
            assertEquals(null, lines.put(line.get("item").getAsString(), line.get("count").getAsInt()), "twice: " + line);
        }
        return lines;
    }

    private static Map<String, Double> values() throws IOException {
        Map<String, Double> values = new HashMap<>();
        for (Path file : List.of(MODULES.resolve("apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/value/modules.json"),
                RESOURCES.resolve("data/apoc_raid/apoc_trade/value/goods.json"), RESOURCES.resolve("data/apoc_raid/apoc_trade/value/supplies.json"))) {
            for (Map.Entry<String, JsonElement> e : read(file).getAsJsonObject("values").entrySet()) values.put(e.getKey(), e.getValue().getAsDouble());
        }
        return values;
    }

    /** Everything in them is an item there is, with a name in its mod's language file. */
    @Test
    void whatIsInThemThereIs() throws IOException {
        for (String name : KITS) {
            for (String of : List.of("crate", "person")) {
                for (String item : lines(kit(name), of).keySet()) {
                    String mod = item.split(":")[0], path = item.split(":")[1];
                    JsonObject zh = read(MODULES.resolve(mod.replace('_', '-') + "/src/main/resources/assets/" + mod + "/lang/zh_cn.json"));
                    assertTrue(zh.has("item." + mod + "." + path) || zh.has("block." + mod + "." + path), name + " has " + item + ", which there is not");
                }
            }
            for (JsonElement round : kit(name).getAsJsonObject("ammo").has("rounds") ? kit(name).getAsJsonObject("ammo").getAsJsonArray("rounds") : new JsonArray()) {
                assertTrue(Files.exists(MODULES.resolve("apoc-guns/src/main/resources/data/apoc_guns/apoc_guns/round/" + round.getAsString().split(":")[1] + ".json")), name + " has " + round);
            }
        }
    }

    /** Each has all that the one below has, as much or more; and what only the better ones have is only in them. */
    @Test
    void eachIsMoreThanTheLast() throws IOException {
        Map<String, Integer> last = Map.of();
        double worth = 0, special = -1;
        for (String name : KITS) {
            JsonObject kit = kit(name);
            Map<String, Integer> crate = lines(kit, "crate");
            last.forEach((item, count) -> assertTrue(crate.getOrDefault(item, 0) >= count, name + " has less of " + item));
            JsonObject ammo = kit.getAsJsonObject("ammo");
            assertTrue(ammo.get("worth").getAsDouble() > worth, name + "'s ammunition");
            double share = ammo.has("special") ? ammo.get("special").getAsDouble() : 0;
            assertTrue(share > special, name + "'s special rounds");
            worth = ammo.get("worth").getAsDouble();
            special = share;
            last = crate;
        }
        Map<String, Integer> green = lines(kit("green"), "crate"), blue = lines(kit("blue"), "crate"), gold = last;
        for (String item : List.of("apoc_medical:field_kit", "apoc_medical:splint", "apoc_raid:gun_oil")) assertTrue(!green.containsKey(item) && blue.containsKey(item), item);
        for (String item : List.of("apoc_gear:molotov", "apoc_gear:m18_smoke", "apoc_medical:surgery_kit", "apoc_medical:iv_bag")) assertTrue(!blue.containsKey(item) && gold.containsKey(item), item);
        assertEquals(Map.of("apoc_raid:ration_can", 1), lines(kit("green"), "person"));
        assertEquals(Map.of("apoc_raid:mre_ration", 1), lines(kit("blue"), "person"));
        assertEquals(Map.of("apoc_raid:mre_ration", 2), lines(kit("gold"), "person"));
    }

    /** A flare is worth what its pod brings two, within a twentieth; the quartermaster asks a fifth more, and trust for the better two. */
    @Test
    void theyCostAFifthMoreThanWhatIsInThem() throws IOException {
        Map<String, Double> values = values();
        Map<String, JsonObject> shelf = new HashMap<>();
        for (JsonElement e : read(MODULES.resolve("apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/shelf/military.json")).getAsJsonArray("offers")) {
            shelf.put(e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject());
        }
        for (int i = 0; i < KITS.size(); i++) {
            String name = KITS.get(i);
            JsonObject kit = kit(name);
            double worth = kit.getAsJsonObject("ammo").get("worth").getAsDouble();
            for (Map.Entry<String, Integer> line : lines(kit, "crate").entrySet()) worth += line.getValue() * values.get(line.getKey());
            for (Map.Entry<String, Integer> line : lines(kit, "person").entrySet()) worth += 2 * line.getValue() * values.get(line.getKey());
            assertEquals(worth, values.get("apoc_raid:supply_flare_" + name), 0.05 * worth, name);

            JsonObject offer = shelf.get("supply_flare_" + name);
            assertEquals("apoc_raid:supply_flare_" + name, offer.getAsJsonObject("reward").getAsJsonObject("item").get("id").getAsString());
            assertEquals(1.2, offer.get("multiplier").getAsDouble());
            assertEquals("apoc_raid", offer.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject().get("modid").getAsString());
            if (i == 0) assertFalse(offer.has("condition"), "the green one asks for trust");
            else assertEquals(i + 1, offer.getAsJsonObject("condition").get("level").getAsInt(), name + "'s trust");
        }
    }

    /** With the numbers there are, a pod is down 40 seconds after its flare: some time out of sight, then the fall. */
    @Test
    void itIsDownAfterFortySeconds() {
        PodRules rules = PodRules.DEFAULT;
        assertEquals(Math.round(20 * (104 / 24.0 + 16 / 8.0)), rules.fallTicks());
        assertEquals(800, rules.inboundTicks() + rules.fallTicks());
        assertEquals(0, new PodRules(2, 12, 48, 48, 120, 24, 40, 5, 0.2).inboundTicks(), "no time left before it falls");
        assertTrue(rules.loudness() < SupplyRules.DEFAULT.loudness());
    }
}
