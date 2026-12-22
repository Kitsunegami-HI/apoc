package dev.apoc.trade.senryou;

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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 千両屋's data in the jar, as the shelf proposal the lead looked over has it (most of it is other mods' goods, which the
 * standalone GameTests do not have): four tiers, each line with its multiplier and its limit for each restock; tiers 2 to
 * 4 behind her trust; every line of another mod's goods there only with that mod; the four rare ones of tier 4 (the
 * lead, 2026-12-19: stocked only now and then) at a chance of one in ten, one each; one survivors' flare (the lead,
 * 2026-12-22: now and then) at one in five, and no other line left to chance but the cabins. And the values the black
 * market prices itself by: the explosives that had none, and apoc-guns' special rounds, each what pressing it on the bench
 * takes (tools/values/special_rounds.py).
 */
class SenryouDataTest {
    private static final Path DATA = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("data/apoc_trade/apoc_trade");

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(DATA.resolve(path))).getAsJsonObject();
    }

    @Test
    void herShelfIsTheProposal() throws IOException {
        JsonArray offers = read("shelf/senryou.json").getAsJsonArray("offers");
        Map<Integer, Integer> perTier = new HashMap<>();
        Set<String> ids = new HashSet<>(), rare = new HashSet<>();
        int lastTier = 1;
        for (JsonElement e : offers) {
            JsonObject offer = e.getAsJsonObject();
            String id = offer.get("id").getAsString();
            assertTrue(ids.add(id), "two lines are " + id);
            assertFalse(offer.has("price"), id + " has a price: the black market prices itself from the value table");
            double multiplier = offer.get("multiplier").getAsDouble();
            assertTrue(multiplier >= 1.8 && multiplier <= 4.0, id + " at " + multiplier);
            int limit = offer.get("limit").getAsInt();
            assertTrue(limit >= 1 && limit <= 6, id + " limited to " + limit);
            int tier = 1;
            if (offer.has("condition")) {
                JsonObject condition = offer.getAsJsonObject("condition");
                assertEquals("apoc_trade:trust", condition.get("type").getAsString(), id);
                assertEquals("apoc_trade:senryou", condition.get("faction").getAsString(), id);
                tier = condition.get("level").getAsInt();
            }
            assertTrue(tier >= lastTier && tier <= 4, id + " is tier " + tier + " after tier " + lastTier);
            lastTier = tier;
            perTier.merge(tier, 1, Integer::sum);

            JsonObject item = offer.getAsJsonObject("reward").getAsJsonObject("item");
            Set<String> mods = new HashSet<>();
            if (offer.has("neoforge:conditions")) {
                for (JsonElement c : offer.getAsJsonArray("neoforge:conditions")) {
                    assertEquals("neoforge:mod_loaded", c.getAsJsonObject().get("type").getAsString(), id);
                    mods.add(c.getAsJsonObject().get("modid").getAsString());
                }
            }
            for (String needed : needs(item)) assertTrue(mods.contains(needed), id + " is there without " + needed);
            String what = item.get("id").getAsString();
            if (Set.of("apoc_ark:cabin_twilight", "apoc_ark:cabin_stars", "apoc_ark:cabin_palace").contains(what)) {
                assertEquals(what.equals("apoc_ark:cabin_palace") ? 0.2 : 0.35, offer.get("chance").getAsDouble(), 1e-9);
                assertEquals(1, tier);
                assertEquals(1, limit);
            } else if (what.equals("apoc_raid:survivor_flare")) {
                assertEquals(0.2, offer.get("chance").getAsDouble(), 1e-9);
                assertEquals(1, tier);
                assertEquals(1, limit);
            } else if (RARE.contains(what)) {
                assertEquals(0.1, offer.get("chance").getAsDouble(), 1e-9, what + "'s chance");
                assertEquals(1, limit, what + "'s limit");
                assertEquals(4, tier, what + "'s tier");
                rare.add(what);
            } else {
                assertFalse(offer.has("chance"), id + " is left to chance");
            }
        }
        assertEquals(Set.copyOf(RARE), rare, "the rare four");
        assertEquals(Map.of(1, 21, 2, 21, 3, 22, 4, 15), perTier, "lines in each tier");
    }

    private static final List<String> RARE = List.of("apoc_guns:maska_helmet", "apoc_guns:heavy_armor", "apoc_optics:thermal", "apoc_optics:white_phosphor");

    /** The mods a line's goods need: the item's, a TaCZ id's, the component's; a magazine's worth is apoc-raid's data. */
    private static Set<String> needs(JsonObject item) {
        Set<String> out = new HashSet<>();
        String namespace = item.get("id").getAsString().split(":")[0];
        if (!namespace.equals("minecraft") && !namespace.equals("apoc_trade")) out.add(namespace);
        if (item.has("components")) {
            for (String component : item.getAsJsonObject("components").keySet()) {
                String owner = component.split(":")[0];
                if (!owner.equals("minecraft")) out.add(owner);
            }
        }
        if (item.get("id").getAsString().equals("apoc_guns:magazine")) out.add("apoc_raid");
        return out;
    }

    @Test
    void herTrustIsFourTiersOfSpending() throws IOException {
        JsonObject faction = read("faction/senryou.json");
        assertEquals(3, faction.getAsJsonArray("trust").size(), "four tiers are three steps");
        assertTrue(faction.get("spending_only").getAsBoolean(), "her trust comes of what is spent");
        JsonObject profile = read("merchant/senryou.json");
        assertEquals("apoc_trade:senryou", profile.get("shelf").getAsString());
        assertEquals("apoc_trade:senryou", profile.get("faction").getAsString());
        assertEquals("apoc_trade:scavengers", profile.get("buyback").getAsString(), "she buys at the scavengers' prices");
    }

    @Test
    void theExplosivesHaveValues() throws IOException {
        JsonObject values = read("value/modules.json").getAsJsonObject("values");
        Map<String, Double> want = Map.of("apoc_gear:c2_charge", 55.0, "apoc_gear:c4_charge", 100.0, "apoc_gear:claymore", 70.0,
                "apoc_gear:tripwire_trap", 25.0, "apoc_gear:m57_detonator", 50.0);
        want.forEach((item, value) -> assertEquals(value, values.get(item).getAsDouble(), item));
    }

    /**
     * Each special round's value checks both its calibre and its round, so it comes before the calibre's own; there is one
     * for each of the eight rounds; and those on her shelf are worth what the bench takes to press them: a box's casings,
     * primer, powder and bullet, and 5 % for the work, over the rounds in a box.
     */
    @Test
    void specialRoundsAreWorthWhatPressingThemTakes() throws IOException {
        JsonObject file = read("value/rounds.json");
        assertEquals("apoc_guns", file.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject().get("modid").getAsString());
        Map<String, Double> values = new HashMap<>();
        Set<String> rounds = new HashSet<>();
        for (JsonElement e : file.getAsJsonArray("special")) {
            JsonObject item = e.getAsJsonObject().getAsJsonObject("item");
            assertEquals("tacz:ammo", item.get("items").getAsString());
            String round = item.getAsJsonObject("components").get("apoc_guns:round").getAsString();
            String calibre = item.getAsJsonObject("predicates").getAsJsonObject("minecraft:custom_data").get("AmmoId").getAsString();
            rounds.add(round);
            assertTrue(values.put(round + " " + calibre, e.getAsJsonObject().get("value").getAsDouble()) == null, "twice: " + round + " " + calibre);
        }
        assertEquals(8, rounds.size(), "rounds: " + rounds);
        // A press: 4 casings (copper at 1.25), primer 45, powder 22, and the bullet; a box of 30 (9 mm, 5.56, 7.62x39),
        // 20 (.308) or 10 (12 gauge, .338).
        Map<String, Double> want = Map.ofEntries(
                Map.entry("apoc_guns:hollow_point tacz:9mm", 2.8), Map.entry("apoc_guns:slug tacz:12g", 8.4),
                Map.entry("apoc_guns:subsonic tacz:9mm", 2.8), Map.entry("apoc_guns:subsonic tacz:556x45", 2.8),
                Map.entry("apoc_guns:overpressure tacz:762x39", 3.57), Map.entry("apoc_guns:armor_piercing tacz:556x45", 4.62),
                Map.entry("apoc_guns:armor_piercing tacz:762x39", 4.62), Map.entry("apoc_guns:armor_piercing tacz:308", 6.93),
                Map.entry("apoc_guns:incendiary tacz:762x39", 4.27), Map.entry("apoc_guns:explosive tacz:12g", 14.91),
                Map.entry("apoc_guns:explosive tacz:338", 14.91), Map.entry("apoc_guns:core_breaker tacz:9mm", 7.77),
                Map.entry("apoc_guns:core_breaker tacz:556x45", 7.77));
        want.forEach((round, value) -> assertEquals(value, values.get(round), 1e-9, round));
    }
}
