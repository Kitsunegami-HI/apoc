package dev.apoc.raid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verifies language parity, icons, 3D models, blockstates, loot tables and prices for all expanded apoc-raid loot. */
class RaidAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));

    private static final List<String> MATERIALS = List.of(
            "nail_box", "duct_tape", "lighter_fluid", "super_glue", "bleach_bottle",
            "sewing_kit", "silicone_tube", "brass_valve", "gas_canister", "water_filter",
            "spark_plug", "drive_belt", "pipe_wrench", "hydraulic_oil", "copper_coil",
            "bearing_set", "pressure_gauge", "brushless_motor", "gyroscope",
            "thermal_paste", "server_psu", "fiber_cable", "ssd_drive", "servo_motor",
            "computing_card", "rugged_tablet", "laser_rangefinder", "flight_recorder",
            "syringe_pack", "medical_alcohol", "saline_bag", "latex_tubing", "blood_cooler", "defib_module",
            "mana_shards", "silver_ink", "blank_parchment", "etched_conduit",
            "sealed_mercury", "cracked_prism", "arcane_capacitor", "dormant_core");

    private static final List<String> FOODS = List.of(
            "mre_ration", "iskra_ration", "condensed_milk", "unstoppable_water", "moonshine");

    private static final List<String> COLLECTIBLES = List.of(
            "chrome_lighter", "brass_spinner", "windup_frog", "ivory_dice", "storm_glass",
            "golden_pocket_watch", "arcane_puzzle_cube", "toy_revolver", "velvet_music_box", "vintage_radio",
            "gold_commemorative_coin", "divination_orb", "gilded_rooster", "silver_samovar", "ark_snowglobe",
            "brass_astrolabe", "btx_pro_9000", "golden_phonograph", "golden_lion_statue", "arcane_orrery",
            "jeweled_music_egg", "amber_reliquary");

    private static JsonObject read(String rel) throws IOException {
        return JsonParser.parseString(Files.readString(RESOURCES.resolve(rel))).getAsJsonObject();
    }

    @Test
    void languagesMatchAndAllExpandedLootHasAssets() throws IOException {
        JsonObject en = read("assets/apoc_raid/lang/en_us.json");
        JsonObject zh = read("assets/apoc_raid/lang/zh_cn.json");
        assertEquals(en.keySet(), zh.keySet(), "en_us and zh_cn must have identical keys");

        JsonObject values = read("data/apoc_raid/apoc_trade/value/goods.json").getAsJsonObject("values");

        for (String id : MATERIALS) checkFlatItem(id, zh, values);
        for (String id : FOODS) checkFlatItem(id, zh, values);
        for (String id : COLLECTIBLES) checkCollectible(id, zh, values);
    }

    private static void checkFlatItem(String id, JsonObject lang, JsonObject values) throws IOException {
        assertTrue(lang.has("item.apoc_raid." + id), "missing item name: " + id);
        assertTrue(lang.has("item.apoc_raid." + id + ".desc"), "missing item desc: " + id);
        assertTrue(values.has("apoc_raid:" + id), "missing trade value: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/textures/item/" + id + ".png")), "missing icon png: " + id);
        JsonObject model = read("assets/apoc_raid/models/item/" + id + ".json");
        assertTrue(model.has("parent"), "invalid item model: " + id);
    }

    private static void checkCollectible(String id, JsonObject lang, JsonObject values) throws IOException {
        checkFlatItem(id, lang, values);
        assertTrue(lang.has("block.apoc_raid." + id), "missing block name: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/blockstates/" + id + ".json")), "missing blockstate: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/block/collectible/" + id + ".json")), "missing 3D block model: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/item/collectible/" + id + ".json")), "missing 3D held model: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("data/apoc_raid/loot_table/blocks/" + id + ".json")), "missing block loot table: " + id);
        JsonObject itemModel = read("assets/apoc_raid/models/item/" + id + ".json");
        assertEquals("neoforge:separate_transforms", itemModel.get("loader").getAsString(), "expected separate_transforms for " + id);
    }
}
