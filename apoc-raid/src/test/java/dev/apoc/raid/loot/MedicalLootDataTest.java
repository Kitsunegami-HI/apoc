package dev.apoc.raid.loot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The data round the biological and medical loot agrees with itself: prices, qualities, who buys it, and where it lies. */
class MedicalLootDataTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath();
    private static final Path MODULES = RESOURCES.resolve("../../../..").normalize();
    private static final Path RAID = RESOURCES.resolve("data/apoc_raid");

    private static final List<String> SPECIMENS = Stream.of("contaminated_swab", "tissue_slide_box", "infected_serum", "vein_culture_dish",
            "gland_fluid_ampoule", "mutant_nerve_cord", "nest_stem_cells", "strain_cryotube", "patient_zero_csf", "progenitor_strain_case").map("apoc_raid:"::concat).toList();
    private static final List<String> INSTRUMENTS = Stream.of("infusion_set", "glass_thermometers", "pulse_oximeter", "blood_pressure_monitor", "ophthalmoscope_set",
            "portable_centrifuge", "infusion_pump", "portable_ultrasound", "portable_ventilator", "vein_finder", "artificial_heart", "ecmo_machine").map("apoc_raid:"::concat).toList();
    private static final String NEEDLE = "apoc_raid:sampling_needle", LIVING = "apoc_raid:living_sample", PATHOGEN = "apoc_raid:pathogen_sample";
    private static final List<String> ALL = Stream.of(SPECIMENS, INSTRUMENTS, List.of(NEEDLE, LIVING)).flatMap(List::stream).toList();

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static JsonObject values() throws IOException {
        return read(RAID.resolve("apoc_trade/value/goods.json")).getAsJsonObject("values");
    }

    /** The items of every file under {@code dir}, by the file. */
    private static Map<String, List<JsonObject>> items(Path dir) throws IOException {
        Map<String, List<JsonObject>> all = new HashMap<>();
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                List<JsonObject> items = new ArrayList<>();
                read(file).getAsJsonArray("items").forEach(e -> items.add(e.getAsJsonObject()));
                all.put(dir.relativize(file).toString().replace('\\', '/').replace(".json", ""), items);
            }
        }
        return all;
    }

    private static Set<String> ids(List<JsonObject> items) {
        Set<String> ids = new TreeSet<>();
        items.forEach(item -> { if (item.get("item").isJsonPrimitive()) ids.add(item.get("item").getAsString()); });
        return ids;
    }

    /** A tag's entries, whether it asks for them or not. */
    private static Set<String> tag(Path file) throws IOException {
        Set<String> ids = new TreeSet<>();
        for (JsonElement e : read(file).getAsJsonArray("values")) ids.add(e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString());
        return ids;
    }

    @Test
    void theMedicalBuildingsAreAllThere() throws IOException {
        Set<String> wanted = new TreeSet<>();
        for (String building : List.of("clinic", "triage_camp", "quarantined_building", "general_hospital", "bio_lab")) {
            wanted.add("apoc_facility:" + building);
            wanted.add("apoc_facility:" + building + "_desert");
        }
        Set<String> tagged = tag(RAID.resolve("tags/worldgen/structure/medical.json"));
        assertEquals(wanted, tagged);
        tagged.removeAll(buildings());
        assertEquals(Set.of(), tagged, "tagged, but apoc-facility puts none in the world");
    }

    /** What apoc-facility puts in the world, by its own list: a building renamed there would quietly lose its instruments. */
    private static Set<String> buildings() throws IOException {
        Set<String> all = new TreeSet<>();
        for (JsonElement e : read(MODULES.resolve("apoc-facility/src/main/resources/data/apoc_facility/worldgen/structure_set/military.json")).getAsJsonArray("structures")) {
            all.add(e.getAsJsonObject().get("structure").getAsString());
        }
        return all;
    }

    @Test
    void poolsAndPrizesNameRealBuildings() throws IOException {
        Set<String> named = new TreeSet<>();
        for (String file : List.of("loot_pool/medical/cabinets", "loot_pool/medical/cases", "loot_pool/biological/bio_lab_cabinets", "loot_pool/biological/bio_lab_cases", "loot_prize/medical_devices")) {
            read(RAID.resolve("apoc_raid/" + file + ".json")).getAsJsonArray("structures").forEach(e -> named.add(e.getAsString()));
        }
        assertTrue(named.remove("#apoc_raid:medical"), "none is for the medical buildings");
        assertTrue(named.containsAll(List.of("apoc_facility:bio_lab", "apoc_facility:bio_lab_desert", "apoc_facility:military_base", "apoc_facility:military_base_desert")), "only for " + named);
        named.removeAll(buildings());
        assertEquals(Set.of(), named, "apoc-facility puts none in the world");
    }

    @Test
    void poolsSayWhatThingsAreWorth() throws IOException {
        JsonObject values = values();
        Map<String, List<JsonObject>> pools = items(RAID.resolve("apoc_raid/loot_pool"));
        int checked = 0;
        for (var pool : pools.entrySet()) {
            if (!pool.getKey().startsWith("medical/") && !pool.getKey().startsWith("biological/")) continue;
            for (JsonObject item : pool.getValue()) {
                String id = item.get("item").getAsString();
                assertEquals(values.get(id).getAsDouble(), item.get("worth").getAsDouble(), id + " in " + pool.getKey());
                checked++;
            }
        }
        assertTrue(checked > 60, "only " + checked + " entries read");
    }

    /** Quality goes by price, as with everything else: 120 purple, 300 gold, 600 red. */
    @Test
    void qualityGoesWithThePrice() throws IOException {
        JsonObject values = values();
        Map<String, Integer> least = Map.of("epic", 120, "legendary", 300, "mythic", 600);
        for (String quality : least.keySet()) {
            Set<String> tagged = tag(RAID.resolve("tags/item/quality/" + quality + ".json"));
            int from = least.get(quality), to = quality.equals("epic") ? 300 : quality.equals("legendary") ? 600 : Integer.MAX_VALUE;
            for (String id : ALL) {
                int value = values.get(id).getAsInt();
                assertEquals(value >= from && value < to, tagged.contains(id), id + ", worth " + value + ", in " + quality);
            }
        }
    }

    @Test
    void scavengersBuyIt() throws IOException {
        Set<String> bought = new TreeSet<>();
        JsonObject groups = read(MODULES.resolve("apoc-trade/src/main/resources/data/apoc_trade/apoc_trade/buyback/scavengers.json")).getAsJsonObject("groups");
        for (var group : groups.entrySet()) {
            for (JsonElement e : group.getValue().getAsJsonObject().getAsJsonArray("items")) {
                JsonObject ingredient = e.getAsJsonObject().getAsJsonObject("ingredient");
                if (ingredient.has("item")) bought.add(ingredient.get("item").getAsString());
            }
        }
        Set<String> left = new TreeSet<>(ALL);
        left.removeAll(bought);
        assertEquals(Set.of(), left, "nobody buys");
    }

    /** Every specimen is in the sort a nest's core buys from, every instrument where the hospitals keep them. */
    @Test
    void everythingLiesSomewhere() throws IOException {
        Map<String, List<JsonObject>> pools = items(RAID.resolve("apoc_raid/loot_pool"));
        Set<String> biological = new TreeSet<>(SPECIMENS);
        biological.add(PATHOGEN);
        assertEquals(biological, ids(pools.get("biological/specimens")));
        assertEquals("biological", read(RAID.resolve("apoc_raid/loot_pool/biological/specimens.json")).get("sort").getAsString());
        assertTrue(ids(pools.get("medical/cabinets")).containsAll(INSTRUMENTS), "not all in the cabinets");
        assertTrue(ids(pools.get("medical/cabinets")).contains(NEEDLE), "no needle to be had");
    }

    /** The living sample is only to be had with a needle, and is worth going back for: more than anything short of red a nest drops. */
    @Test
    void theLivingSampleIsDrawnNotFound() throws IOException {
        JsonObject values = values();
        for (String dir : List.of("loot_pool", "loot_prize")) {
            items(RAID.resolve("apoc_raid").resolve(dir)).forEach((file, items) -> assertTrue(!ids(items).contains(LIVING), "found in " + dir + "/" + file));
        }
        int living = values.get(LIVING).getAsInt();
        for (String id : Stream.concat(Stream.of(PATHOGEN), SPECIMENS.stream()).toList()) {
            if (values.get(id).getAsInt() < 600) assertTrue(living > values.get(id).getAsInt(), "worth no more than " + id);
        }
    }
}
