package dev.apoc.fx.client.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ViewTest {
    private static final Path FILES = Path.of(System.getProperty("apoc.resources", "src/main/resources"), "assets/apoc_fx/apoc_fx");
    private static final List<String> GOGGLES = List.of("old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor");

    private static JsonObject file(String path) throws IOException {
        return JsonParser.parseString(Files.readString(FILES.resolve(path))).getAsJsonObject();
    }

    private static <T> T read(Codec<T> codec, JsonElement json) {
        return codec.parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    private static View view(String name) throws IOException {
        return read(View.CODEC, file("view/" + name + ".json"));
    }

    @Test
    void everyPresetIsThereAndComesBackAsItWas() throws IOException {
        Set<String> there;
        try (var files = Files.list(FILES.resolve("view"))) {
            there = files.map(f -> f.getFileName().toString().replace(".json", "")).collect(Collectors.toSet());
        }
        assertTrue(there.containsAll(GOGGLES) && there.containsAll(List.of("torch", "headlamp", "weapon_light", "thermal")), there.toString());
        for (String name : there) {
            View view = view(name);
            assertEquals(view, read(View.CODEC, View.CODEC.encodeStart(JsonOps.INSTANCE, view).getOrThrow()), name);
        }
        Darkness dark = read(Darkness.CODEC, file("darkness.json"));
        assertEquals(dark, read(Darkness.CODEC, Darkness.CODEC.encodeStart(JsonOps.INSTANCE, dark).getOrThrow()));
    }

    /** Everything a preset says is known, and a number that is none other than the file says. */
    @Test
    void presetsKeepToTheRanges() throws IOException {
        for (String name : List.of("old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor", "torch", "headlamp", "weapon_light", "thermal")) {
            for (Map.Entry<String, JsonElement> group : file("view/" + name + ".json").entrySet()) {
                if (!group.getValue().isJsonObject()) continue;
                keepsTo(name, View.DIALS.stream().filter(d -> d.group().equals(group.getKey())).toList(), group.getValue().getAsJsonObject());
            }
        }
        keepsTo("darkness", Darkness.DIALS, file("darkness.json"));
    }

    private static void keepsTo(String name, List<Dial> dials, JsonObject json) {
        for (String key : json.keySet()) {
            if (key.equals("circles") || key.equals("color")) continue;
            Dial dial = dials.stream().filter(d -> d.name().equals(key)).findFirst().orElseThrow(() -> new AssertionError(name + ": " + key));
            float v = json.get(key).getAsFloat();
            assertTrue(v >= dial.min() && v <= dial.max(), name + "." + key + " " + v);
        }
    }

    @Test
    void theGogglesGetBetter() throws IOException {
        View before = null;
        for (String name : GOGGLES) {
            View view = view(name);
            assertEquals(View.Kind.GOGGLES, view.kind());
            if (before != null) {
                assertTrue(view.grain().amount() < before.grain().amount(), name + " has less grain");
                assertTrue(view.picture().blur() <= before.picture().blur(), name + " is no less clear");
                assertTrue(view.shape().circles() >= before.shape().circles(), name + " is no narrower");
                assertTrue(view.glow().dazzle() < before.glow().dazzle(), name + " is dazzled less");
            }
            before = view;
        }
        assertTrue(before.glow().dazzle() > 0, "but all of them are");
    }

    @Test
    void theHeadlampIsWiderAndDimmerThanTheTorch() throws IOException {
        View torch = view("torch"), headlamp = view("headlamp");
        assertEquals(View.Kind.LAMP, torch.kind());
        assertEquals(View.Kind.LAMP, headlamp.kind());
        assertTrue(headlamp.shape().radius() > torch.shape().radius());
        assertTrue(headlamp.shape().softness() > torch.shape().softness());
        assertTrue(headlamp.picture().gain() < torch.picture().gain());
        assertTrue(headlamp.picture().range() < torch.picture().range());
    }

    @Test
    void theLightOnAGunIsNarrowerAndReachesFurtherThanTheTorch() throws IOException {
        View torch = view("torch"), weapon = view("weapon_light");
        assertEquals(View.Kind.LAMP, weapon.kind());
        assertTrue(weapon.shape().radius() < torch.shape().radius());
        assertTrue(weapon.shape().softness() < torch.shape().softness());
        assertTrue(weapon.picture().range() > torch.picture().range());
    }

    /** It takes no light to see by. */
    @Test
    void theThermalImagerHasTheWorldDrawnAsBrightAsCanBe() throws IOException {
        View thermal = view("thermal");
        assertEquals(View.Kind.THERMAL, thermal.kind());
        assertEquals(1, thermal.picture().light());
        assertEquals(0, thermal.glow().dazzle());
    }

    @Test
    void whatIsLeftOutIsStandardAndWhatIsTooMuchIsCut() {
        View view = read(View.CODEC, JsonParser.parseString("{\"kind\": \"goggles\", \"grain\": {\"amount\": 7}, \"picture\": {\"range\": -3}}"));
        assertEquals(1, view.grain().amount());
        assertEquals(0, view.picture().range());
        assertEquals(View.Shape.STANDARD, view.shape());
        assertEquals(View.GAIN.standard(), view.picture().gain());
        assertEquals(0, view.glow().dazzle(), "nothing dazzles that does not say so");
        for (Dial d : View.DIALS) assertTrue(d.standard() >= d.min() && d.standard() <= d.max(), d.name());
        assertTrue(View.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"kind\": \"goggles\", \"shape\": {\"circles\": 3}}")).isError());
        assertTrue(View.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"kind\": \"spoon\"}")).isError());
    }

    @Test
    void howDarkItIs() {
        float noon = Darkness.daylight(1), midnight = Darkness.daylight(0.2f);
        assertEquals(1, noon);
        assertEquals(0, midnight, 1e-6);
        assertEquals(0, Darkness.nightness(15, noon), "outdoors by day");
        assertEquals(1, Darkness.nightness(15, midnight), "outdoors at night");
        assertEquals(1, Darkness.nightness(0, noon), "underground");
        assertTrue(Darkness.nightness(8, noon) > Darkness.nightness(12, noon), "further in, darker");
        assertEquals(1, Darkness.gloom(15, 0, midnight), "a lamp is of use at night");
        assertEquals(0, Darkness.gloom(0, 15, midnight), "and of none by one that is on already");
        assertEquals(0, Darkness.gloom(15, 0, noon), "nor by day");
    }
}
