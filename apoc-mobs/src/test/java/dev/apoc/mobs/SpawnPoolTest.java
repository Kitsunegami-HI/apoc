package dev.apoc.mobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * The spawn pool this mod gives apoc-raid's director (read there, so not loaded in this mod's GameTests): every entry
 * names one of this mod's entity types and a role the director knows, and the elites (design decision 40) come in the
 * elite role, tagged {@code #apoc:elite}, with their arrival sound.
 */
class SpawnPoolTest {
    private static final File DATA = new File(System.getProperty("apoc.resources"), "data");
    private static final Set<String> ROLES = Set.of("main", "mixed_in", "elite", "boss", "ambient", "scavenger");

    @Test
    void entriesNameThisModsInfected() throws IOException {
        Set<String> elites = values(new File(DATA, "apoc/tags/entity_type/elite.json"));
        Set<String> sounds = json(new File(DATA.getParentFile(), "assets/apoc_mobs/sounds.json")).keySet();
        int eliteEntries = 0;
        for (JsonElement e : json(new File(DATA, "apoc_mobs/apoc_raid/spawn_pool/infected.json")).getAsJsonArray("entries")) {
            JsonObject entry = e.getAsJsonObject();
            ResourceLocation entity = ResourceLocation.parse(entry.get("entity").getAsString());
            assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(entity), entity + " is not registered");
            String role = entry.has("role") ? entry.get("role").getAsString() : "main";
            assertTrue(ROLES.contains(role), entity + " has role " + role);
            assertEquals(elites.contains(entity.toString()), role.equals("elite"), entity + ": elite role and #apoc:elite disagree");
            if (role.equals("elite")) {
                eliteEntries++;
                ResourceLocation sound = ResourceLocation.parse(entry.get("sound").getAsString());
                assertEquals(MobsSounds.ELITE_ARRIVE.getId(), sound, entity + " arrives with " + sound);
                assertTrue(sounds.contains(sound.getPath()), sound + " is not in sounds.json");
            }
        }
        assertEquals(2, eliteEntries, "one elite entry per archetype");
    }

    /** They are apoc-raid's to read: without it, none of them is loaded. */
    @Test
    void everyPoolIsForApocRaidOnly() throws IOException {
        List<Path> pools;
        try (Stream<Path> found = Files.walk(new File(DATA, "apoc_mobs/apoc_raid/spawn_pool").toPath())) {
            pools = found.filter(f -> f.toString().endsWith(".json")).toList();
        }
        assertTrue(pools.size() > 5, "only " + pools);
        for (Path pool : pools) {
            JsonElement conditions = json(pool.toFile()).get("neoforge:conditions");
            assertTrue(conditions != null && conditions.getAsJsonArray().asList().stream().map(JsonElement::getAsJsonObject)
                    .anyMatch(c -> c.get("type").getAsString().equals("neoforge:mod_loaded") && c.get("modid").getAsString().equals("apoc_raid")),
                    pool + " does not ask for apoc_raid");
        }
    }

    private static JsonObject json(File file) throws IOException {
        try (Reader r = new FileReader(file)) {
            return JsonParser.parseReader(r).getAsJsonObject();
        }
    }

    private static Set<String> values(File tag) throws IOException {
        Set<String> out = new HashSet<>();
        JsonArray values = json(tag).getAsJsonArray("values");
        for (JsonElement v : values) out.add(v.getAsString());
        return out;
    }
}
