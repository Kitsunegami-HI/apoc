package dev.apoc.gear.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Inventory, hand, frame and placed assets for the three tactical batches. */
class OrdnanceAssetsTest {
    private static final List<String> SHIELDS = List.of("riot_shield", "ballistic_shield", "briefcase_shield");
    private static final List<String> ITEMS = List.of(
            "m67_grenade", "f1_grenade", "rgd5_grenade", "rgn_grenade", "vog25_grenade",
            "molotov", "an_m14_thermite",
            "c2_charge", "c4_charge", "m57_detonator", "claymore", "tripwire_trap",
            "m84_flashbang", "zarya3_flashbang", "nine_bang", "stinger_grenade", "cs_gas_grenade",
            "m18_smoke", "m18_smoke_green", "m18_smoke_red", "rdg2b_smoke",
            "chemlight_green", "chemlight_red", "chemlight_blue", "chemlight_ir", "road_flare",
            "decoy_grenade", "rangefinder", "optiwand",
            "riot_shield", "ballistic_shield", "briefcase_shield", "deployable_shield",
            "pressure_mine", "bouncing_betty", "door_booby_trap", "slam_mine", "ied_charge",
            "cellphone_detonator", "concertina_wire", "bear_trap", "laser_trip_alarm", "m15_wp_grenade",
            "thermal_monocular", "tactical_binoculars", "shot_detector", "motion_sensor_beacon");
    private static final List<String> BLOCKS = List.of(
            "c2_charge", "c4_charge", "claymore", "tripwire_trap",
            "chemlight_green", "chemlight_red", "chemlight_blue", "chemlight_ir", "road_flare",
            "deployable_shield", "pressure_mine", "bouncing_betty", "door_booby_trap", "slam_mine",
            "ied_charge", "concertina_wire", "bear_trap", "laser_trip_alarm", "motion_sensor_beacon");
    private static final List<String> DAMAGE_TYPES = List.of(
            "shrapnel_blast", "high_explosive", "breach_blast", "molotov_fire", "thermite_fire",
            "grenade_thud", "rubber_pellet", "tear_gas");

    @Test
    void everyOrdnanceItemHasIconAnd3dWorldModel() throws IOException {
        for (String id : ITEMS) {
            BufferedImage icon = image("item/" + id);
            assertEquals(16, icon.getWidth(), id);
            assertEquals(16, icon.getHeight(), id);

            JsonObject wrapper = checkItem(id, "");
            if (SHIELDS.contains(id)) {
                var override = wrapper.getAsJsonArray("overrides").get(0).getAsJsonObject();
                assertEquals(1, override.getAsJsonObject("predicate").get("blocking").getAsInt(), id);
                assertEquals("apoc_gear:item/" + id + "_blocking", override.get("model").getAsString(), id);
                checkItem(id, "_blocking");
            }
        }
    }

    private static JsonObject checkItem(String id, String suffix) throws IOException {
        String path = "item/ordnance/" + id + suffix;
        JsonObject wrapper = json("/assets/apoc_gear/models/item/" + id + suffix + ".json");
        assertEquals("neoforge:separate_transforms", wrapper.get("loader").getAsString(), id);
        assertEquals("apoc_gear:item/" + id,
                wrapper.getAsJsonObject("base").getAsJsonObject("textures").get("layer0").getAsString(), id);
        JsonObject model = switch (id) {
            case "riot_shield", "ballistic_shield" -> checkWindow(path, "item/ordnance/" + id);
            case "deployable_shield" -> {
                var held = json("/assets/apoc_gear/models/" + path + ".json");
                assertEquals("apoc_gear:block/deployable_shield", held.get("parent").getAsString());
                yield held;
            }
            default -> checkModel(path);
        };
        for (String view : List.of("thirdperson_righthand", "thirdperson_lefthand",
                "firstperson_righthand", "firstperson_lefthand", "ground", "fixed")) {
            assertEquals("apoc_gear:" + path, wrapper.getAsJsonObject("perspectives")
                    .getAsJsonObject(view).get("parent").getAsString(), path + " " + view);
            assertTrue(model.getAsJsonObject("display").has(view), path + " " + view);
        }
        return wrapper;
    }

    // Some shader packs make translucent item faces opaque. Separate the frame and cut out the line of sight.
    private static JsonObject checkWindow(String path, String base) throws IOException {
        var model = json("/assets/apoc_gear/models/" + path + ".json");
        assertEquals("neoforge:composite", model.get("loader").getAsString(), path);
        var children = model.getAsJsonObject("children");
        var frame = children.getAsJsonObject("frame");
        assertEquals("minecraft:solid", frame.get("render_type").getAsString(), path);
        assertEquals("apoc_gear:" + base + "_frame", frame.get("parent").getAsString(), path);
        checkModel(base + "_frame");
        var visor = children.getAsJsonObject("visor");
        assertEquals("minecraft:cutout", visor.get("render_type").getAsString(), path);
        var texture = visor.getAsJsonObject("textures").get("pane").getAsString();
        var glass = image(ResourceLocation.parse(texture).getPath());
        boolean highlights = false;
        for (int y = 0; y < glass.getHeight(); y++) {
            for (int x = 0; x < glass.getWidth(); x++) {
                int alpha = glass.getRGB(x, y) >>> 24;
                assertTrue(alpha == 0 || alpha == 255, texture);
                if (Math.abs(x - glass.getWidth() / 2) < glass.getWidth() / 6
                        && Math.abs(y - glass.getHeight() / 2) < glass.getHeight() / 4) {
                    assertEquals(0, alpha, texture);
                }
                highlights |= alpha == 255;
            }
        }
        assertTrue(highlights, texture);
        return model;
    }

    private static BufferedImage image(String path) throws IOException {
        try (InputStream stream = resource("/assets/apoc_gear/textures/" + path + ".png")) {
            assertNotNull(stream, path);
            BufferedImage image = ImageIO.read(stream);
            assertNotNull(image, path);
            return image;
        }
    }

    private static JsonObject checkModel(String path) throws IOException {
        JsonObject model = json("/assets/apoc_gear/models/" + path + ".json");
        assertEquals("apoc_fx:kit", model.get("loader").getAsString(), path);
        assertEquals("apoc_gear:" + path, model.getAsJsonObject("textures").get("all").getAsString(), path);
        assertTrue(model.getAsJsonArray("quads").size() > 0, path);
        for (var face : model.getAsJsonArray("quads")) {
            var quad = face.getAsJsonObject();
            assertEquals("#all", quad.get("texture").getAsString(), path);
            var points = quad.getAsJsonArray("points");
            assertEquals(4, points.size(), path);
            for (var point : points) {
                var vertex = point.getAsJsonArray();
                assertEquals(5, vertex.size(), path);
                for (int i = 3; i < 5; i++) {
                    float uv = vertex.get(i).getAsFloat();
                    assertTrue(uv >= 0 && uv <= 16, path);
                }
            }
        }
        BufferedImage sheet = image(path);
        for (String suffix : List.of("_n", "_s")) {
            BufferedImage map = image(path + suffix);
            assertEquals(sheet.getWidth(), map.getWidth(), path + suffix);
            assertEquals(sheet.getHeight(), map.getHeight(), path + suffix);
        }
        return model;
    }

    @Test
    void everyPlaceableOrdnanceBlockHasStateModelsAndLootTable() throws IOException {
        for (String id : BLOCKS) {
            assertNotNull(resource("/assets/apoc_gear/blockstates/" + id + ".json"), "missing blockstate: " + id);
            assertNotNull(resource("/data/apoc_gear/loot_table/blocks/" + id + ".json"), "missing loot table: " + id);
        }
        for (String m : List.of(
                "c2_charge", "c2_charge_armed", "c4_charge", "c4_charge_armed",
                "claymore", "tripwire_wire", "tripwire_stake_neg", "tripwire_stake_pos", "tripwire_mount",
                "chemlight_green", "chemlight_red", "chemlight_blue", "chemlight_ir",
                "road_flare", "road_flare_spent", "pressure_mine", "bouncing_betty", "door_booby_trap",
                "slam_mine", "ied_charge", "concertina_wire", "bear_trap_armed", "bear_trap_sprung",
                "laser_trip_alarm", "laser_trip_alarm_triggered", "motion_sensor_beacon")) {
            checkModel("block/" + m);
        }

        checkWindow("block/deployable_shield", "block/deployable_shield");

        // Regression guard (Item 13): axis=x stakes must use y=270 so neg maps to -X (west) and pos maps to +X (east).
        JsonObject tripwireState = json("/assets/apoc_gear/blockstates/tripwire_trap.json");
        int xStakesAt270 = 0;
        for (var elem : tripwireState.getAsJsonArray("multipart")) {
            JsonObject part = elem.getAsJsonObject();
            JsonObject when = part.getAsJsonObject("when");
            if ("x".equals(when.get("axis").getAsString()) && (when.has("neg") || when.has("pos"))) {
                assertEquals(270, part.getAsJsonObject("apply").get("y").getAsInt(),
                        "axis=x end stake must rotate 270 degrees");
                xStakesAt270++;
            }
        }
        assertEquals(2, xStakesAt270);
    }

    @Test
    void translationsAndDamageTypesMatchAcrossBothLanguages() {
        JsonObject en = json("/assets/apoc_gear/lang/en_us.json");
        JsonObject zh = json("/assets/apoc_gear/lang/zh_cn.json");

        assertTrue(en.has("itemGroup.apoc_gear.ordnance"));
        assertTrue(zh.has("itemGroup.apoc_gear.ordnance"));

        for (String id : ITEMS) {
            String descKey = Util.makeDescriptionId("item", ResourceLocation.fromNamespaceAndPath("apoc_gear", id)) + ".desc";
            assertTrue(en.has("item.apoc_gear." + id), "en_us missing item: " + id);
            assertTrue(zh.has("item.apoc_gear." + id), "zh_cn missing item: " + id);
            assertTrue(en.has(descKey), "en_us missing desc: " + descKey);
            assertTrue(zh.has(descKey), "zh_cn missing desc: " + descKey);
        }
        for (String id : BLOCKS) {
            assertTrue(en.has("block.apoc_gear." + id), "en_us missing block: " + id);
            assertTrue(zh.has("block.apoc_gear." + id), "zh_cn missing block: " + id);
        }
        for (String dt : DAMAGE_TYPES) {
            assertNotNull(resource("/data/apoc_gear/damage_type/" + dt + ".json"), "missing damage type: " + dt);
            assertTrue(en.has("death.attack.apoc_gear." + dt), "en_us missing death msg: " + dt);
            assertTrue(zh.has("death.attack.apoc_gear." + dt), "zh_cn missing death msg: " + dt);
            assertTrue(en.has("death.attack.apoc_gear." + dt + ".player"), "en_us missing player death msg: " + dt);
            assertTrue(zh.has("death.attack.apoc_gear." + dt + ".player"), "zh_cn missing player death msg: " + dt);
        }
    }

    private static InputStream resource(String path) {
        return OrdnanceAssetsTest.class.getResourceAsStream(path);
    }

    private static JsonObject json(String path) {
        try (InputStream stream = resource(path)) {
            assertNotNull(stream, "missing resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            throw new AssertionError("Failed reading " + path, e);
        }
    }
}
