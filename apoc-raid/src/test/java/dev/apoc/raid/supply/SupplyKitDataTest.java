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
        int magazines = 0;
        for (String name : KITS) {
            JsonObject kit = kit(name);
            Map<String, Integer> crate = lines(kit, "crate");
            last.forEach((item, count) -> assertTrue(crate.getOrDefault(item, 0) >= count, name + " has less of " + item));
            JsonObject ammo = kit.getAsJsonObject("ammo");
            assertTrue(ammo.get("worth").getAsDouble() >= 2 * worth, name + "'s ammunition: with less than twice as much it may have fewer magazines");
            assertTrue(ammo.get("magazines").getAsInt() > magazines, name + "'s magazines");
            double share = ammo.has("special") ? ammo.get("special").getAsDouble() : 0;
            assertTrue(share > special, name + "'s special rounds");
            worth = ammo.get("worth").getAsDouble();
            magazines = ammo.get("magazines").getAsInt();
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

    /** A gun as the pack prices its ammunition: a full magazine, how many are in it, an ordinary round, the dearest special one. */
    private record Gun(String name, double magazine, int holds, double each, double special) {}

    private static final List<Gun> GUNS = List.of(new Gun("glock_17", 10.91, 17, 0.39, 4.62), new Gun("ak47", 15.57, 30, 0.83, 4.62), new Gun("sks_tactical", 19.77, 10, 0.83, 4.62),
            new Gun("m249", 23.78, 75, 0.65, 4.62), new Gun("deagle", 12.37, 8, 1.78, 11.55), new Gun("aa12", 21.66, 8, 2.63, 13.86), new Gun("m107", 28.53, 10, 9.17, 17.33));

    /**
     * However many share it, a better kit has no fewer magazines for the same gun; all of the money goes on something; and
     * of the best kit's, half or more goes on special rounds, never more than their share.
     */
    @Test
    void aBetterOneHasNoFewerMagazines() throws IOException {
        for (Gun gun : GUNS) {
            for (int guns = 1; guns <= 12; guns++) {
                int last = 0;
                for (String name : KITS) {
                    JsonObject ammo = kit(name).getAsJsonObject("ammo");
                    double money = ammo.get("worth").getAsDouble() / guns, special = ammo.has("special") ? ammo.get("special").getAsDouble() : 0;
                    int most = ammo.get("magazines").getAsInt();
                    for (double each : new double[]{gun.special, gun.each, 0}) {
                        SupplyAmmo.Share share = SupplyAmmo.Share.of(money, special, most, gun.holds, gun.magazine, gun.each, each);
                        String which = name + " for " + guns + " of " + gun.name + ", a special round at " + each + ": " + share;
                        assertTrue(share.magazines() >= last && share.magazines() <= most && share.special() <= share.magazines(), which + ", the one below " + last);
                        assertTrue(share.forSpecial() >= 0 && share.forRest() >= 0, which);
                        double full = Math.max(gun.magazine, gun.holds * gun.each), inside = share.special() * gun.holds * each;
                        assertEquals(money, share.magazines() * full + share.special() * gun.holds * (each - gun.each) + share.forSpecial() + share.forRest(), 1e-6, which);
                        assertTrue(inside + share.forSpecial() <= money * special + 1e-6, which + ", more for special rounds than there is");
                        if (special > 0.9 && each == gun.special) assertTrue(inside + share.forSpecial() >= money / 2 - 1e-6, which + ", less than half for special rounds");
                    }
                    last = SupplyAmmo.Share.of(money, special, most, gun.holds, gun.magazine, gun.each, gun.special).magazines();
                }
            }
        }
        // Money for one magazine and hardly more: the magazine itself is not for the ordinary rounds' money alone to pay.
        assertEquals(1, SupplyAmmo.Share.of(66, 0.95, 4, 10, 19.77, 0.83, 4.62).magazines());
        // None for a gun that takes none; a magazine is never bought for less than what is in it.
        assertEquals(new SupplyAmmo.Share(0, 0, 57, 3), SupplyAmmo.Share.of(60, 0.95, 0, 0, 0, 0.83, 4.62));
        assertEquals(2, SupplyAmmo.Share.of(59, 0, 4, 30, 15, 0.8, 0).magazines());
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
