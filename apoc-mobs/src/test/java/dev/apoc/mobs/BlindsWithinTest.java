package dev.apoc.mobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.mobs.bandit.Throwing;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * How near apoc-gear's flashbangs blind (the data map {@code apoc_mobs:blinds_within}; the radius in their {@code OrdnanceSpec}),
 * each only with apoc-gear there; and that Andrei's {@code flash_within} reaches past the Zarya-3's, so his flashbang of his
 * own has somewhere to go.
 */
class BlindsWithinTest {
    private static final File DATA = new File(System.getProperty("apoc.resources"), "data");
    private static final Map<String, Float> GEAR = Map.of("apoc_gear:m84_flashbang", 12F, "apoc_gear:zarya3_flashbang", 13.5F, "apoc_gear:nine_bang", 11.5F);

    @Test
    void gearsFlashbangsReachAsFarAsTheyBlind() throws IOException {
        JsonObject values = json(new File(DATA, "apoc_mobs/data_maps/item/blinds_within.json")).getAsJsonObject("values");
        assertEquals(GEAR.keySet(), values.keySet());
        for (Map.Entry<String, JsonElement> e : values.entrySet()) {
            JsonObject entry = e.getValue().getAsJsonObject();
            float blocks = Throwing.BlindsWithin.CODEC.parse(JsonOps.INSTANCE, entry).getOrThrow().blocks();
            assertEquals(GEAR.get(e.getKey()), blocks, e.getKey());
            JsonObject when = entry.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject();
            assertEquals("neoforge:mod_loaded", when.get("type").getAsString(), e.getKey());
            assertEquals("apoc_gear", when.get("modid").getAsString(), e.getKey());
        }
    }

    @Test
    void andreisOwnFlashbangHasRoom() throws IOException {
        float within = json(new File(DATA, "apoc_mobs/apoc_mobs/tactics/andrei.json")).get("flash_within").getAsFloat();
        assertTrue(within > GEAR.get("apoc_gear:zarya3_flashbang") + 3, "Andrei throws his own flashbang within " + within);
    }

    private static JsonObject json(File file) throws IOException {
        try (Reader r = new FileReader(file)) {
            return JsonParser.parseReader(r).getAsJsonObject();
        }
    }
}
