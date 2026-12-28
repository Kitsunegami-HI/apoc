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
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The weapons for the hand: each has its icon in the bag, its mesh in the hand, its name and what is said of it, and its numbers in the others' data. */
class WeaponAssetsTest {
    private static final List<String> ITEMS = List.of(
            "kitchen_knife", "baseball_bat", "fire_axe", "combat_knife",
            "fluorescent_tube", "crowbar", "machete", "tactical_baton", "entrenching_shovel",
            "m9_bayonet", "kukri", "tactical_tomahawk", "red_rebel_icepick",
            "karambit", "butterfly_knife", "reaver_dagger", "uchigatana", "thermal_katana");
    private static final Map<String, List<String>> PATTERNS = Map.of(
            "fluorescent_tube", List.of("blue", "green", "red", "gold", "purple"),
            "uchigatana", List.of("moonveil", "rivers", "yamato"),
            "thermal_katana", List.of("murasama", "cyber_cyan", "overdrive"));
    private static final Set<String> PERSPECTIVES = Set.of(
            "thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand", "ground", "fixed");

    @Test
    void eachHasItsIconAndItsModel() throws IOException {
        for (String id : ITEMS) {
            checkArt(id);
            JsonObject model = json("/assets/apoc_gear/models/item/" + id + ".json");
            assertEquals("neoforge:separate_transforms", model.get("loader").getAsString(), id);
            assertEquals(PERSPECTIVES, model.getAsJsonObject("perspectives").keySet(), id);
        }
    }

    @Test
    void patternsHaveListsOverridesModelsAndTranslations() throws IOException {
        for (var entry : PATTERNS.entrySet()) {
            String id = entry.getKey();
            List<String> expected = entry.getValue();
            var list = json("/assets/apoc_gear/patterns/" + id + ".json").getAsJsonArray("patterns");
            assertEquals(expected.size(), list.size(), id);
            for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), list.get(i).getAsString(), id);

            var overrides = json("/assets/apoc_gear/models/item/" + id + ".json").getAsJsonArray("overrides");
            assertNotNull(overrides, id + " overrides");
            assertEquals(expected.size(), overrides.size(), id + " override count");
            for (int i = 0; i < expected.size(); i++) {
                String pat = expected.get(i);
                JsonObject ov = overrides.get(i).getAsJsonObject();
                assertEquals(i + 1, ov.getAsJsonObject("predicate").get("apoc_gear:pattern").getAsInt(), id + "_" + pat);
                assertEquals("apoc_gear:item/" + id + "_" + pat, ov.get("model").getAsString(), id + "_" + pat);
                checkArt(id + "_" + pat);
                JsonObject patModel = json("/assets/apoc_gear/models/item/" + id + "_" + pat + ".json");
                assertEquals("neoforge:separate_transforms", patModel.get("loader").getAsString(), id + "_" + pat);
                assertEquals(PERSPECTIVES, patModel.getAsJsonObject("perspectives").keySet(), id + "_" + pat);
            }

            for (String language : List.of("en_us", "zh_cn")) {
                JsonObject names = json("/assets/apoc_gear/lang/" + language + ".json");
                for (String pat : expected) {
                    String key = "item.apoc_gear." + id + ".pattern." + pat;
                    assertTrue(names.has(key) && names.has(key + ".desc"), key + " in " + language);
                }
            }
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

    @Test
    void customWeaponSoundsExist() throws IOException {
        JsonObject sounds = json("/assets/apoc_gear/sounds.json");
        for (String event : List.of("weapon.tube_ignite", "weapon.tube_swing", "weapon.tube_cut", "weapon.tube_extinguish", "weapon.thermal_sear")) {
            assertTrue(sounds.has(event), event);
            for (var element : sounds.getAsJsonObject(event).getAsJsonArray("sounds")) {
                String name = element.getAsJsonObject().get("name").getAsString();
                assertTrue(name.startsWith("apoc_gear:"), name);
                String path = "/assets/apoc_gear/sounds/" + name.substring("apoc_gear:".length()) + ".ogg";
                assertNotNull(resource(path), path);
            }
        }
    }

    private static void checkArt(String id) throws IOException {
        String path = "item/weapon/" + id;
        JsonObject wrapper = json("/assets/apoc_gear/models/item/" + id + ".json");
        assertEquals("apoc_gear:item/" + id, wrapper.getAsJsonObject("base")
                .getAsJsonObject("textures").get("layer0").getAsString(), id);
        for (String view : PERSPECTIVES) {
            assertEquals("apoc_gear:" + path, wrapper.getAsJsonObject("perspectives")
                    .getAsJsonObject(view).get("parent").getAsString(), id + " " + view);
        }
        try (var icon = resource("/assets/apoc_gear/textures/item/" + id + ".png")) {
            assertNotNull(icon, id);
            var sprite = ImageIO.read(icon);
            assertEquals(16, sprite.getWidth(), id);
            assertEquals(16, sprite.getHeight(), id);
        }

        JsonObject model = json("/assets/apoc_gear/models/" + path + ".json");
        assertEquals("apoc_fx:kit", model.get("loader").getAsString(), id);
        assertEquals(PERSPECTIVES, model.getAsJsonObject("display").keySet(), id);
        assertEquals("apoc_gear:" + path, model.getAsJsonObject("textures").get("all").getAsString(), id);
        assertTrue(model.getAsJsonArray("quads").size() > 0, id);
        for (var face : model.getAsJsonArray("quads")) {
            var quad = face.getAsJsonObject().getAsJsonArray("points");
            assertEquals(4, quad.size(), id);
            for (var point : quad) {
                var vertex = point.getAsJsonArray();
                assertEquals(5, vertex.size(), id);
                for (int k = 3; k <= 4; ++k) {
                    float uv = vertex.get(k).getAsFloat();
                    assertTrue(0 <= uv && uv <= 16, id);
                }
            }
        }
        try (var file = resource("/assets/apoc_gear/textures/" + path + ".png")) {
            assertNotNull(file, path);
            var base = ImageIO.read(file);
            for (String kind : List.of("_n", "_s")) {
                try (var in = resource("/assets/apoc_gear/textures/" + path + kind + ".png")) {
                    assertNotNull(in, id + kind);
                    var map = ImageIO.read(in);
                    assertEquals(base.getWidth(), map.getWidth(), id + kind);
                    assertEquals(base.getHeight(), map.getHeight(), id + kind);
                }
            }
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
