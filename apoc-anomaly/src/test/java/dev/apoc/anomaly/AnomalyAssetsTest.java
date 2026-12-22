package dev.apoc.anomaly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** Whatever this mod registers or names in its data has its picture, its sound and its words, whoever adds it. */
class AnomalyAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final String OWN = ApocAnomaly.MODID + ":";

    private static JsonObject read(String path) throws IOException {
        return JsonParser.parseString(Files.readString(RESOURCES.resolve(path))).getAsJsonObject();
    }

    private static boolean has(String path) {
        return Files.exists(RESOURCES.resolve(path));
    }

    private static List<ResourceLocation> own(net.minecraft.core.Registry<?> registry) {
        return registry.keySet().stream().filter(id -> id.getNamespace().equals(ApocAnomaly.MODID)).sorted().toList();
    }

    /** Every string in {@code of} under a key of {@code keys}, however deep. */
    private static void named(JsonElement of, Set<String> keys, Set<String> found) {
        if (of instanceof JsonArray list) list.forEach(e -> named(e, keys, found));
        if (!(of instanceof JsonObject o)) return;
        o.entrySet().forEach(e -> {
            if (keys.contains(e.getKey()) && e.getValue().isJsonPrimitive()) found.add(e.getValue().getAsString());
            named(e.getValue(), keys, found);
        });
    }

    @Test
    void whatIsRegisteredHasItsLookAndItsName() throws IOException {
        JsonObject zh = read("assets/apoc_anomaly/lang/zh_cn.json"), en = read("assets/apoc_anomaly/lang/en_us.json");
        assertEquals(zh.keySet(), en.keySet(), "the languages' keys");
        List<String> missing = new ArrayList<>();
        for (ResourceLocation id : own(BuiltInRegistries.BLOCK)) {
            if (!has("assets/apoc_anomaly/blockstates/" + id.getPath() + ".json")) missing.add("blockstate " + id);
            if (!zh.has("block.apoc_anomaly." + id.getPath())) missing.add("name of block " + id);
        }
        for (ResourceLocation id : own(BuiltInRegistries.ITEM)) {
            if (!has("assets/apoc_anomaly/models/item/" + id.getPath() + ".json")) missing.add("model " + id);
            if (!zh.has("item.apoc_anomaly." + id.getPath()) && !zh.has("block.apoc_anomaly." + id.getPath())) missing.add("name of item " + id);
        }
        for (ResourceLocation id : own(BuiltInRegistries.ENTITY_TYPE)) if (!zh.has("entity.apoc_anomaly." + id.getPath())) missing.add("name of entity " + id);
        for (ResourceLocation id : own(BuiltInRegistries.MOB_EFFECT)) if (!zh.has("effect.apoc_anomaly." + id.getPath())) missing.add("name of effect " + id);
        try (Stream<Path> all = Files.list(RESOURCES.resolve("data/apoc_anomaly/damage_type"))) {
            for (Path p : all.toList()) {
                String of = JsonParser.parseString(Files.readString(p)).getAsJsonObject().get("message_id").getAsString();
                if (!zh.has("death.attack." + of)) missing.add("what is said of a death by " + p.getFileName());
            }
        }
        assertTrue(missing.isEmpty(), missing.toString());
    }

    @Test
    void soundsAreThereWithTheirSubtitles() throws IOException {
        JsonObject sounds = read("assets/apoc_anomaly/sounds.json"), zh = read("assets/apoc_anomaly/lang/zh_cn.json");
        List<String> missing = new ArrayList<>();
        for (ResourceLocation id : own(BuiltInRegistries.SOUND_EVENT)) if (!sounds.has(id.getPath())) missing.add("sounds.json: " + id);
        for (String name : sounds.keySet()) {
            JsonObject one = sounds.getAsJsonObject(name);
            if (!one.has("subtitle") || !zh.has(one.get("subtitle").getAsString())) missing.add("subtitle of " + name);
            for (JsonElement e : one.getAsJsonArray("sounds")) {
                String file = e.isJsonPrimitive() ? e.getAsString() : e.getAsJsonObject().get("name").getAsString();
                if (file.startsWith(OWN) && !has("assets/apoc_anomaly/sounds/" + file.substring(OWN.length()) + ".ogg")) missing.add("file " + file);
            }
        }
        // What an anomaly's file, or a relic's data, has it sound like: a sound nobody has is silence, and no error.
        Set<String> asked = new HashSet<>();
        try (Stream<Path> kinds = Files.list(RESOURCES.resolve("data/apoc_anomaly/apoc_anomaly/anomaly"))) {
            for (Path p : kinds.toList()) named(JsonParser.parseString(Files.readString(p)), Set.of("hum", "goes_off", "returns", "sound"), asked);
        }
        named(read("data/apoc_anomaly/data_maps/item/relic.json"), Set.of("sound"), asked);
        for (String name : asked) if (name.startsWith(OWN) && !sounds.has(name.substring(OWN.length()))) missing.add("sound an anomaly or a relic asks for: " + name);
        assertTrue(missing.isEmpty(), missing.toString());
    }

    /** A relic is one by its data; that it can be told by its tag, is worth something and tells what is known of it must be seen to. */
    @Test
    void everyRelicIsTaggedValuedAndTold() throws IOException {
        JsonObject zh = read("assets/apoc_anomaly/lang/zh_cn.json");
        Set<String> tagged = new HashSet<>(), graded = new HashSet<>();
        read("data/apoc/tags/item/relic.json").getAsJsonArray("values").forEach(v -> tagged.add(v.getAsString()));
        try (Stream<Path> grades = Files.list(RESOURCES.resolve("data/apoc_raid/tags/item/quality"))) {
            for (Path p : grades.toList()) JsonParser.parseString(Files.readString(p)).getAsJsonObject().getAsJsonArray("values")
                    .forEach(v -> assertTrue(graded.add(v.getAsString()), v + " is of two qualities"));
        }
        JsonObject worth = read("data/apoc_anomaly/apoc_trade/value/relics.json").getAsJsonObject("values");
        Set<String> relics = read("data/apoc_anomaly/data_maps/item/relic.json").getAsJsonObject("values").keySet();
        assertEquals(relics, tagged, "#apoc:relic");
        assertEquals(relics, graded, "those with a quality");
        assertEquals(relics, worth.keySet(), "those with a value");
        for (String id : relics) {
            assertTrue(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)), id);
            assertTrue(zh.has("item.apoc_anomaly." + id.substring(OWN.length()) + ".tip.1"), "a tip for " + id);
        }
    }
}
