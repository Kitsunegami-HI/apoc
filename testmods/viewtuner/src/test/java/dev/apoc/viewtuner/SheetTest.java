package dev.apoc.viewtuner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.fx.client.view.Darkness;
import dev.apoc.fx.client.view.Dial;
import dev.apoc.fx.client.view.View;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class SheetTest {
    private static JsonObject preset(String name) throws IOException {
        try (Reader in = new InputStreamReader(View.class.getResourceAsStream("/assets/apoc_fx/apoc_fx/view/" + name + ".json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    /** What the panel writes is what apoc-fx reads, for every view there is. */
    @Test
    void whatIsWrittenIsWhatWasRead() throws IOException {
        for (String name : Tuning.VIEWS) {
            if (name.equals(Tuning.NONE)) continue;
            View view = View.CODEC.parse(JsonOps.INSTANCE, preset(name)).getOrThrow();
            Sheet sheet = Sheet.of(view);
            assertEquals(view, sheet.view(), name);
            assertEquals(view, View.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(sheet.text())).getOrThrow(), name);
            assertEquals(sheet, Sheet.read(sheet.text()), name);
            assertEquals(preset(name), sheet.json(), name + " as apoc-fx has the file");
        }
        Darkness dark = new Darkness(2.5f, 0.3f, 0.1f);
        assertEquals(dark, Sheet.of(dark).darkness());
        assertTrue(Sheet.read(Sheet.of(dark).text()).dark());
    }

    @Test
    void numbersAreWrittenShort() {
        Sheet sheet = Sheet.read("{\"kind\": \"goggles\"}");
        sheet.set(View.GAIN, 1.23456f);
        sheet.set(View.LINES, 359.7f);
        sheet.color(0x12AB34);
        assertFalse(sheet.dark());
        assertEquals(1.23f, sheet.view().picture().gain());
        assertTrue(sheet.text().contains("\"lines\": 360"), sheet.text());
        assertTrue(sheet.text().contains("\"color\": \"#12AB34\""), sheet.text());
    }

    @Test
    void otherThingsAreNotTaken() {
        for (String text : new String[] {"", "hello", "[1]", "{}", "{\"kind\": \"spoon\"}", "{\"kind\": \"goggles\""}) {
            assertThrows(JsonParseException.class, () -> Sheet.read(text), text);
        }
    }

    /** The panel has a name for everything that can be set. */
    @Test
    void everythingHasAName() throws IOException {
        for (String lang : new String[] {"zh_cn", "en_us"}) {
            JsonObject names = JsonParser.parseString(Files.readString(Path.of(System.getProperty("apoc.resources"), "assets/apoc_viewtuner/lang/" + lang + ".json")))
                    .getAsJsonObject();
            for (Dial d : View.DIALS) {
                assertTrue(names.has("apoc_viewtuner.dial." + d.group() + "." + d.name()), lang + " " + d);
                assertTrue(names.has("apoc_viewtuner.group." + d.group()), lang + " " + d);
            }
            for (Dial d : Darkness.DIALS) assertTrue(names.has("apoc_viewtuner.dial." + d.group() + "." + d.name()), lang + " " + d);
            for (String view : Tuning.VIEWS) assertTrue(names.has("apoc_viewtuner.view." + (view.isEmpty() ? "none" : view)), lang + " " + view);
        }
    }
}
