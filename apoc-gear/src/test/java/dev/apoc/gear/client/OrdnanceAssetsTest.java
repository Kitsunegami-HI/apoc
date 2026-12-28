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

/** Verifies every Batch 1 & Batch 2 tactical ordnance item/block ships icons, 3D models, blockstates, loot tables, damage types, and lang keys. */
class OrdnanceAssetsTest {
    private static final List<String> ITEMS = List.of(
            "m67_grenade", "f1_grenade", "rgd5_grenade", "rgn_grenade", "vog25_grenade",
            "molotov", "an_m14_thermite",
            "c2_charge", "c4_charge", "m57_detonator", "claymore", "tripwire_trap",
            "m84_flashbang", "zarya3_flashbang", "nine_bang", "stinger_grenade", "cs_gas_grenade",
            "m18_smoke", "m18_smoke_green", "m18_smoke_red", "rdg2b_smoke",
            "chemlight_green", "chemlight_red", "chemlight_blue", "chemlight_ir", "road_flare",
            "decoy_grenade", "rangefinder", "optiwand");
    private static final List<String> BLOCKS = List.of(
            "c2_charge", "c4_charge", "claymore", "tripwire_trap",
            "chemlight_green", "chemlight_red", "chemlight_blue", "chemlight_ir", "road_flare");
    private static final List<String> DAMAGE_TYPES = List.of(
            "shrapnel_blast", "high_explosive", "breach_blast", "molotov_fire", "thermite_fire",
            "grenade_thud", "rubber_pellet", "tear_gas");

    @Test
    void everyOrdnanceItemHasIconAnd3dWorldModel() throws IOException {
        for (String id : ITEMS) {
            BufferedImage icon = image("item/" + id);
            assertEquals(16, icon.getWidth(), id);
            assertEquals(16, icon.getHeight(), id);

            JsonObject wrapper = json("/assets/apoc_gear/models/item/" + id + ".json");
            assertEquals("neoforge:separate_transforms", wrapper.get("loader").getAsString(), id);
            assertEquals("apoc_gear:item/" + id,
                    wrapper.getAsJsonObject("base").getAsJsonObject("textures").get("layer0").getAsString(), id);
            String path = "item/ordnance/" + id;
            JsonObject model = checkModel(path);
            for (String view : List.of("thirdperson_righthand", "thirdperson_lefthand",
                    "firstperson_righthand", "firstperson_lefthand", "ground", "fixed")) {
                assertEquals("apoc_gear:" + path, wrapper.getAsJsonObject("perspectives")
                        .getAsJsonObject(view).get("parent").getAsString(), id + " " + view);
                assertTrue(model.getAsJsonObject("display").has(view), id + " " + view);
            }
        }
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
                "road_flare", "road_flare_spent")) {
            checkModel("block/" + m);
        }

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
