package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.apoc.medical.body.Part;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The body HUD's figure layout file. */
class HudLayoutTest {
    private static final Path FILE = Path.of(System.getProperty("apoc.resources"), "assets/apoc_medical/hud/body.json");

    @Test
    void shippedLayoutPlacesMarksOnEveryPart() throws IOException {
        HudLayout layout = HudLayout.parse(JsonParser.parseString(Files.readString(FILE)));
        assertTrue(layout != HudLayout.NONE, "the shipped layout does not parse");
        for (Part p : Part.ALL) assertTrue(!layout.spots(p).isEmpty(), "no spot for marks on " + p.id());
    }

    @Test
    void spotsPerPart() {
        HudLayout layout = HudLayout.parse(JsonParser.parseString(
                "{\"padding\": 2, \"marks\": {\"left_arm\": [[3, 17], [3, 25]]}}"));
        assertEquals(2, layout.padding());
        assertEquals(List.of(new HudLayout.Spot(3, 17), new HudLayout.Spot(3, 25)), layout.spots(Part.LEFT_ARM));
        assertEquals(List.of(), layout.spots(Part.HEAD), "a part the file leaves out shows no marks");
        assertEquals(3, HudLayout.parse(JsonParser.parseString("{\"marks\": {}}")).padding(), "padding defaults to 3");
    }

    @Test
    void brokenLayoutDrawsNoMarks() {
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"marks\": {\"tail\": [[0, 0]]}}")));
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"marks\": {\"head\": [[0]]}}")));
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"padding\": -1, \"marks\": {}}")));
    }
}
