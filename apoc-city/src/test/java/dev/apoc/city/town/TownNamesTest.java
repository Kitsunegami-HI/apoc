package dev.apoc.city.town;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class TownNamesTest {
    private static final Path LANG = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("assets/apoc_city/lang");

    private static JsonObject lang(String name) throws IOException {
        return JsonParser.parseString(Files.readString(LANG.resolve(name + ".json"))).getAsJsonObject();
    }

    @Test
    void bothLanguagesHaveEveryNameAndNoneTwice() throws IOException {
        JsonObject english = lang("en_us"), chinese = lang("zh_cn");
        assertEquals(english.keySet(), chinese.keySet());
        for (JsonObject lang : new JsonObject[] {english, chinese}) {
            Set<String> names = new HashSet<>();
            for (int i = 0; i < TownNames.NAMES; i++) {
                String key = "apoc_city.town.name." + i;
                assertTrue(lang.has(key), key);
                assertTrue(names.add(lang.get(key).getAsString()), "twice: " + lang.get(key));
            }
        }
    }

    @Test
    void aNameIsOfTheSeedAndThePlace() {
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            int n = TownNames.number(1, i * 7 - 5000, -i * 3);
            assertTrue(n >= 0 && n < TownNames.NAMES);
            assertEquals(n, TownNames.number(1, i * 7 - 5000, -i * 3));
            seen.add(n);
        }
        assertEquals(TownNames.NAMES, seen.size(), "every name comes up");
        int other = 0;
        for (int i = 0; i < 100; i++) if (TownNames.number(1, i, 0) != TownNames.number(2, i, 0)) other++;
        assertTrue(other > 80, "another world, other names");
    }

    @Test
    void aBigTownIsACity() {
        assertEquals("apoc_city.town.town", ((TranslatableContents) TownNames.of(1, 2, 3, TownNames.CITY - 1).getContents()).getKey());
        assertEquals("apoc_city.town.city", ((TranslatableContents) TownNames.of(1, 2, 3, TownNames.CITY).getContents()).getKey());
    }
}
