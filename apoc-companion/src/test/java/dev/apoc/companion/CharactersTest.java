package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.companion.character.Persona;
import dev.apoc.companion.character.Recruitment;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.ragdoll.RagdollSetup;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Skeleton;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * Every character in the data ({@code data/apoc_companion/apoc_companion/characters/}): her data reads; her name and what
 * each outfit is called are in both languages; each outfit has its model, clips, texture, ragdoll and a skeleton that fits
 * it, on the skeleton armour is fitted to; and her lines: both languages the same keys and placeholders, each event's
 * counted from 1, and as many as she picks from; an event she has no lines for is unsaid (the lead, 2026-12-20: a new
 * character's lines come a few at a time). Those who join when asked have their greetings.
 */
class CharactersTest {
    private static final Path RESOURCES = ModelFiles.RESOURCES;
    private static final Path CHARACTERS = RESOURCES.resolve("data/apoc_companion/apoc_companion/characters");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\w+}");

    private static JsonObject json(Path path) throws Exception {
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return GsonHelper.parse(r);
        }
    }

    private static Map<ResourceLocation, Persona> characters() throws Exception {
        Map<ResourceLocation, Persona> out = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(CHARACTERS)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String name = f.getFileName().toString();
                Persona p = Persona.CODEC.parse(JsonOps.INSTANCE, json(f)).getOrThrow(e -> new AssertionError(name + ": " + e));
                out.put(ApocCompanion.id(name.substring(0, name.length() - ".json".length())), p);
            }
        }
        return out;
    }

    private static Map<String, String> lang(String language) throws Exception {
        Map<String, String> out = new TreeMap<>();
        JsonObject json = json(RESOURCES.resolve("assets/apoc_companion/lang/" + language + ".json"));
        for (String key : json.keySet()) out.put(key, json.get(key).getAsString());
        return out;
    }

    private static List<String> placeholders(String line) {
        List<String> out = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(line);
        while (m.find()) out.add(m.group());
        out.sort(null);
        return out;
    }

    @Test
    void theCharactersAreThere() throws Exception {
        Map<ResourceLocation, Persona> all = characters();
        assertEquals(Recruitment.HIRE, all.get(Persona.SENRYOU).recruit(), "千两 is not hired");
        for (String who : List.of("kotoba", "nekoyashiki", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui")) {
            Persona p = all.get(ApocCompanion.id(who));
            assertNotNull(p, who + " is not in the data");
            assertEquals(Recruitment.ASK, p.recruit(), who + " does not join when asked");
        }
        assertEquals("breacher", all.get(Persona.AKARI).specialty().getSerializedName());
        assertEquals("reclaimer", all.get(Persona.YUI).specialty().getSerializedName());
        assertEquals("scout", all.get(Persona.HARU).specialty().getSerializedName());
        all.forEach((id, persona) -> assertEquals(persona.recruit() == Recruitment.RESERVE
                ? List.of(Outfit.FIELD, Outfit.SHOP) : List.of(Outfit.values()), persona.outfits(), id.toString()));
        assertEquals("medic", all.get(ApocCompanion.id("kotoba")).specialty().getSerializedName());
        assertEquals("marksman", all.get(ApocCompanion.id("nekoyashiki")).specialty().getSerializedName());
        assertEquals("assault", all.get(ApocCompanion.id("kosaka_akane")).specialty().getSerializedName());
    }

    @Test
    void oneContractPerSpecialtyAndStableNames() throws Exception {
        var all = characters();
        var roles = dev.apoc.companion.character.Reserves.ROLES;
        assertEquals(List.of(dev.apoc.companion.character.Specialty.values()), roles);
        assertEquals(roles.size(), all.values().stream().filter(p -> p.recruit() == Recruitment.RESERVE).count());
        for (var role : roles) {
            var id = dev.apoc.companion.character.Reserves.id(role);
            var p = all.get(id);
            assertEquals(Recruitment.RESERVE, p.recruit());
            assertEquals(role, p.specialty());
            assertFalse(Files.exists(CHARACTERS.resolveSibling("bonds").resolve(id.getPath() + ".json")));
        }
        for (String locale : List.of("en_us", "zh_cn", "ja_jp")) {
            var lang = lang(locale);
            var names = new java.util.HashSet<String>();
            for (int i = 0; i < dev.apoc.companion.character.Reserves.NAMES; i++) {
                var name = lang.get("apoc_companion.reserve.given." + i);
                assertTrue(name != null && !name.isBlank() && !name.contains(" ") && names.add(name), locale + i);
            }
        }
    }

    @Test
    void newcomersHaveEverySpokenAndQuietVariant() throws Exception {
        for (String actor : List.of("uzuki_akari", "makino_haru", "haibara_yui")) checkLines(actor);
    }

    private void checkLines(String actor) throws Exception {
        for (String language : List.of("zh_cn", "en_us")) {
            var words = lang(language);
            String prefix = "apoc_companion.line." + actor + ".";
            for (boolean whisper : List.of(true, false)) {
                for (var entry : (whisper ? Lines.QUIET : Lines.COUNT).entrySet()) {
                    for (int n = 1; n <= entry.getValue(); n++) {
                        String k = prefix + entry.getKey() + (whisper ? ".quiet." : ".") + n;
                        assertFalse(words.getOrDefault(k, "").isBlank(), k);
                        String example = words.get(k.replace(actor, "senryou"));
                        if (example != null) assertEquals(placeholders(example), placeholders(words.get(k)), k);
                    }
                }
            }
        }
    }

    @Test
    void aRestrictedWardrobeStillNeedsBothBaseOutfitsAndNoDuplicates() throws Exception {
        JsonObject raw = json(CHARACTERS.resolve("uzuki_akari.json"));
        raw.add("outfits", com.google.gson.JsonParser.parseString("[\"field\",\"shop\"]"));
        assertEquals(List.of(Outfit.FIELD, Outfit.SHOP), Persona.CODEC.parse(JsonOps.INSTANCE, raw).getOrThrow().outfits());
        for (String bad : List.of("[\"field\"]", "[\"field\",\"shop\",\"shop\"]", "[\"field\",\"shop\",\"other\"]")) {
            raw.add("outfits", com.google.gson.JsonParser.parseString(bad));
            assertTrue(Persona.CODEC.parse(JsonOps.INSTANCE, raw).error().isPresent(), bad);
        }
    }

    @Test
    void herNameAndOutfitsAreInBothLanguages() throws Exception {
        Map<String, String> zh = lang("zh_cn"), en = lang("en_us");
        for (Map.Entry<ResourceLocation, Persona> e : characters().entrySet()) {
            List<String> keys = new ArrayList<>(List.of(e.getValue().name()));
            for (Outfit o : e.getValue().outfits()) keys.add("apoc_companion." + e.getKey().getPath() + ".outfit." + o.serialName());
            for (String key : keys) assertTrue(zh.containsKey(key) && en.containsKey(key), e.getKey() + ": " + key + " is not in both languages");
        }
    }

    @Test
    void eachOutfitHasHerModelOnTheSkeleton() throws Exception {
        Path assets = RESOURCES.resolve("assets/apoc_companion");
        for (var entry : characters().entrySet()) {
            ResourceLocation who = entry.getKey();
            for (Outfit outfit : entry.getValue().outfits()) {
                String model = outfit.model(who).getPath();
                for (String file : List.of("geo/" + model + ".geo.json", "animations/" + model + ".animation.json", "textures/entity/" + model + ".png",
                        "ragdoll/" + model + ".json", "ragdoll/skeleton/" + model + ".json",
                        "secondary_motion/" + model + ".json", "wetness/" + model + ".json")) {
                    assertTrue(Files.exists(assets.resolve(file)), who + " has no " + file);
                }
                Rig rig = new Rig(GeoJson.bake(json(assets.resolve("geo/" + model + ".geo.json"))));
                assertNotNull(BodyFit.of(rig), model + " is not on the skeleton armour is fitted to");
                RagdollConfig config = RagdollConfig.read(json(assets.resolve("ragdoll/" + model + ".json")));
                Skeleton skeleton = Skeleton.read(json(assets.resolve("ragdoll/skeleton/" + model + ".json")));
                assertFalse(RagdollSetup.of(rig, config, skeleton).derived, model + "'s ragdoll skeleton does not fit her model");
            }
        }
    }

    @Test
    void herLinesAreWholeInBothLanguages() throws Exception {
        Map<String, String> zh = lang("zh_cn"), en = lang("en_us");
        for (Map.Entry<ResourceLocation, Persona> e : characters().entrySet()) {
            String prefix = e.getValue().lines() + ".";
            Pattern key = Pattern.compile(Pattern.quote(prefix) + "([a-z0-9_]+)\\.(quiet\\.)?(\\d+)");
            Map<String, Integer> loud = new TreeMap<>(), quiet = new TreeMap<>();
            for (String k : zh.keySet()) {
                if (!k.startsWith(prefix)) continue;
                Matcher m = key.matcher(k);
                assertTrue(m.matches(), "not a line key: " + k);
                assertTrue(en.containsKey(k), k + " is not in en_us");
                assertEquals(placeholders(zh.get(k)), placeholders(en.get(k)), k + ": the placeholders differ");
                assertFalse(zh.get(k).contains("%") || en.get(k).contains("%"), k + " has a %, which the game would read as an argument");
                (m.group(2) == null ? loud : quiet).merge(m.group(1), 1, Integer::sum);
            }
            for (String k : en.keySet()) if (k.startsWith(prefix)) assertTrue(zh.containsKey(k), k + " is not in zh_cn");
            for (Map.Entry<String, Integer> ev : loud.entrySet()) {
                String event = ev.getKey();
                int want = event.equals(Lines.GREETING) ? Lines.GREETINGS : Lines.count(event, false);
                assertTrue(want > 0, e.getKey() + " has lines for " + event + ", which nobody says");
                assertEquals(want, ev.getValue(), e.getKey() + ": " + event + " has not the lines she picks from");
                for (int n = 1; n <= want; n++) assertTrue(zh.containsKey(prefix + event + "." + n), e.getKey() + ": no line " + n + " for " + event);
            }
            for (Map.Entry<String, Integer> ev : quiet.entrySet()) {
                assertEquals(Lines.count(ev.getKey(), true), ev.getValue(), e.getKey() + ": " + ev.getKey() + " has not the quiet lines she picks from");
            }
            // Every order she takes has its lines, said aloud and quietly as the others are: those are what a captain hears most.
            for (String ack : List.of(Lines.ACK_MOVE, Lines.ACK_FOLLOW, Lines.ACK_HOLD, Lines.ACK_REGROUP, Lines.ACK_RETREAT, Lines.RECRUITED)) {
                assertTrue(loud.containsKey(ack), e.getKey() + " has no lines for " + ack);
            }
            if (e.getValue().recruit() == Recruitment.ASK) assertTrue(loud.containsKey(Lines.GREETING), e.getKey() + " joins when asked and has no greeting");
        }
    }
}
