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
            "mre_ration", "iskra_ration", "condensed_milk", "unstoppable_water", "moonshine",
            "explosive_dish", "doctor_kettle");

    private static final List<String> MEDICAL_LOOT = List.of(
            "contaminated_swab", "tissue_slide_box", "infected_serum", "vein_culture_dish", "gland_fluid_ampoule",
            "mutant_nerve_cord", "nest_stem_cells", "strain_cryotube", "patient_zero_csf",
            "infusion_set", "glass_thermometers", "pulse_oximeter", "blood_pressure_monitor", "ophthalmoscope_set",
            "portable_centrifuge", "infusion_pump", "portable_ultrasound", "portable_ventilator", "vein_finder",
            "sampling_needle", "living_sample");

    private static final List<String> COLLECTIBLES = List.of(
            "chrome_lighter", "brass_spinner", "windup_frog", "ivory_dice", "storm_glass",
            "golden_pocket_watch", "arcane_puzzle_cube", "toy_revolver", "velvet_music_box", "vintage_radio",
            "gold_commemorative_coin", "divination_orb", "gilded_rooster", "silver_samovar", "ark_snowglobe",
            "brass_astrolabe", "btx_pro_9000", "golden_phonograph", "golden_lion_statue", "arcane_orrery",
            "jeweled_music_egg", "amber_reliquary",
            "blue_white_bowl", "steel_plate_45", "gilded_mantel_clock", "heart_of_the_world",
            "divergence_meter", "neuralyzer_pen", "bonfire_bonsai", "the_world_console", "pachinko_machine",
            "progenitor_strain_case", "artificial_heart", "ecmo_machine");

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
        for (String id : MEDICAL_LOOT) checkFlatItem(id, zh, values);
        for (String id : COLLECTIBLES) checkCollectible(id, zh, values);
        checkTwoTallCollectible("ripe_mango_box", zh, values);

        // Verify doctor_kettle 2-phase use textures/models & the_world_console 90515 value
        assertEquals(90515, values.get("apoc_raid:the_world_console").getAsInt(), "The World console must be valued at 90515");
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/textures/item/doctor_kettle_noodles.png")));
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/textures/item/doctor_kettle_pouring.png")));
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/item/doctor_kettle_noodles.json")));
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/item/doctor_kettle_pouring.json")));
        assertTrue(Files.exists(RESOURCES.resolve("data/apoc_raid/apoc_guns/armor/collectibles.json")));
        assertTrue(Files.exists(RESOURCES.resolve("data/apoc_mobs/data_maps/item/concealment.json")));
    }

    private static void checkTwoTallCollectible(String id, JsonObject lang, JsonObject values) throws IOException {
        checkFlatItem(id, lang, values);
        assertTrue(lang.has("block.apoc_raid." + id), "missing block name: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/blockstates/" + id + ".json")), "missing blockstate: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/block/collectible/" + id + "_lower.json")), "missing lower 3D model: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/block/collectible/" + id + "_upper.json")), "missing upper 3D model: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("assets/apoc_raid/models/item/collectible/" + id + ".json")), "missing 3D held model: " + id);
        assertTrue(Files.exists(RESOURCES.resolve("data/apoc_raid/loot_table/blocks/" + id + ".json")), "missing block loot table: " + id);
        JsonObject itemModel = read("assets/apoc_raid/models/item/" + id + ".json");
        assertEquals("neoforge:separate_transforms", itemModel.get("loader").getAsString(), "expected separate_transforms for " + id);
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
