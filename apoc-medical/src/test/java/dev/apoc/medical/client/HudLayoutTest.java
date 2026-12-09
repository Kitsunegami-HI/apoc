package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.apoc.medical.body.Part;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The body HUD's figure layout file. */
class HudLayoutTest {
    private static final Path FILE = Path.of(System.getProperty("apoc.resources"), "assets/apoc_medical/hud/body.json");

    @Test
    void shippedLayoutPlacesMarksOnEveryPart() throws IOException {
        HudLayout layout = HudLayout.parse(JsonParser.parseString(Files.readString(FILE)));
        assertTrue(layout != HudLayout.NONE, "the shipped layout does not parse");
        for (Part p : Part.ALL) assertTrue(layout.marks().containsKey(p), "no marks for " + p.id());
        assertTrue(layout.maxMarks() >= 1);
    }

    @Test
    void marksFollowTheStep() {
        HudLayout layout = HudLayout.parse(JsonParser.parseString(
                "{\"padding\": 2, \"marks\": {\"left_arm\": {\"at\": [3, 17], \"step\": [0, 6]}}}"));
        assertEquals(2, layout.padding());
        assertEquals(3, layout.maxMarks(), "max_marks defaults to 3");
        HudLayout.Anchor arm = layout.marks().get(Part.LEFT_ARM);
        assertArrayEquals(new int[] {3, 17}, arm.at(0));
        assertArrayEquals(new int[] {3, 29}, arm.at(2));
    }

    @Test
    void brokenLayoutDrawsNoMarks() {
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"marks\": {\"tail\": {\"at\": [0, 0], \"step\": [0, 1]}}}")));
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"marks\": {\"head\": {\"at\": [0], \"step\": [0, 1]}}}")));
        assertSame(HudLayout.NONE, HudLayout.parse(JsonParser.parseString("{\"padding\": -1, \"marks\": {}}")));
    }
}
