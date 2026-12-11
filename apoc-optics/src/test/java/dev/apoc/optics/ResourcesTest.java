package dev.apoc.optics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Each device has a picture, a name and a line in both languages, and a price. */
class ResourcesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final List<String> DEVICES = List.of("flashlight", "headlamp", "weapon_light", "old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor", "thermal");

    private static JsonObject read(String file) throws IOException {
        return JsonParser.parseString(Files.readString(RESOURCES.resolve(file))).getAsJsonObject();
    }

    @Test
    void eachDeviceHasAll() throws IOException {
        JsonObject en = read("assets/apoc_optics/lang/en_us.json"), zh = read("assets/apoc_optics/lang/zh_cn.json"),
                values = read("data/apoc_optics/apoc_trade/value/devices.json").getAsJsonObject("values");
        assertEquals(en.keySet(), zh.keySet());
        assertEquals(DEVICES.size(), values.size());
        for (String device : DEVICES) {
            assertTrue(zh.has("item.apoc_optics." + device) && zh.has("item.apoc_optics." + device + ".desc"), device);
            assertTrue(values.has("apoc_optics:" + device), device);
            assertTrue(read("assets/apoc_optics/models/item/" + device + ".json").has("parent"), device);
        }
    }
}
