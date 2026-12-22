package dev.apoc.city.lost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import mcjty.lostcities.config.LostCityProfile;
import org.junit.jupiter.api.Test;

class TownProfileTest {
    @Test
    void oursIsForAWorldNobodyChoseOneFor() {
        assertFalse(TownProfile.chosen(null, "", "", "", ""));
        assertTrue(TownProfile.chosen("default", "", "", "", ""), "the player making the world did");
        assertTrue(TownProfile.chosen(null, "ancient", "", "", ""), "the world has one");
        assertTrue(TownProfile.chosen(null, "", "{}", "", ""), "one of its own");
        assertTrue(TownProfile.chosen(null, "", "", "tallbuildings", ""), "the server's config names one");
        assertTrue(TownProfile.chosen(null, "", "", "", "{}"));
    }

    @Test
    void theProfileInTheJarIsWhatTheLostCitiesReads() {
        LostCityProfile profile = new LostCityProfile(TownProfile.NAME, TownProfile.shipped());
        var given = JsonParser.parseString(TownProfile.shipped()).getAsJsonObject();
        var read = profile.toJson(false);
        // What it does not know it passes over in silence: every key we give must come back as it went in.
        for (String part : new String[] {"lostcity", "cities", "explosions"}) {
            var all = read.getAsJsonObject(part);
            given.getAsJsonObject(part).entrySet().forEach(e -> {
                assertTrue(all.has(e.getKey()), part + " knows no " + e.getKey());
                if (e.getValue().getAsJsonPrimitive().isNumber()) assertEquals(e.getValue().getAsDouble(), all.get(e.getKey()).getAsDouble(), 1e-6, e.getKey());
                else assertEquals(e.getValue().getAsString(), all.get(e.getKey()).getAsString(), e.getKey());
            });
        }
        assertFalse(profile.GENERATE_SPAWNERS || profile.GENERATE_LOOT, "loot and enemies are ours to place");
        assertTrue(profile.CITY_CHANCE > 0, "below 0 the towns are of another kind, which our changes leave alone");
    }
}
