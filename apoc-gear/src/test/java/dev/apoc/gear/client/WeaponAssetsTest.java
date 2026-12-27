package dev.apoc.gear.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The weapons for the hand: each has its icon in the bag, its boxes in the hand, its name and what is said of it, and its numbers in the others' data. */
class WeaponAssetsTest {
    private static final List<String> ITEMS = List.of("kitchen_knife", "baseball_bat", "fire_axe", "combat_knife");

    @Test
    void eachHasItsIconAndItsModel() throws IOException {
        for (String id : ITEMS) {
            for (String file : List.of("textures/item/" + id + ".png", "textures/item/weapon/" + id + ".png", "models/item/weapon/" + id + ".json")) assertNotNull(resource("/assets/apoc_gear/" + file), file);
            JsonObject model = json("/assets/apoc_gear/models/item/" + id + ".json");
            assertEquals("neoforge:separate_transforms", model.get("loader").getAsString(), id);
            assertEquals(Set.of("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand", "ground", "fixed"), model.getAsJsonObject("perspectives").keySet(), id);
        }
    }

    @Test
    void eachIsNamedInBothLanguages() throws IOException {
        for (String language : List.of("en_us", "zh_cn")) {
            JsonObject names = json("/assets/apoc_gear/lang/" + language + ".json");
            assertTrue(names.has("itemGroup.apoc_gear.weapons"), language);
            for (String id : ITEMS) assertTrue(names.has("item.apoc_gear." + id) && names.has("item.apoc_gear." + id + ".desc"), id + " in " + language);
        }
    }

    @Test
    void eachIsInTheOthersData() throws IOException {
        for (String file : List.of("apoc/data_maps/item/severing", "apoc_mobs/data_maps/item/blow")) {
            JsonObject values = json("/data/" + file + ".json").getAsJsonObject("values");
            for (String id : ITEMS) assertTrue(values.has("apoc_gear:" + id), id + " in " + file);
        }
    }

    private static InputStream resource(String path) {
        return WeaponAssetsTest.class.getResourceAsStream(path);
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStream in = resource(path)) {
            assertNotNull(in, path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
