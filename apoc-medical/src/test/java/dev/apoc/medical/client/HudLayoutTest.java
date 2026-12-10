package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.apoc.medical.body.Part;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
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

    /**
     * Each mark lies on its own part, over neither the figure's outline nor the lines between its parts, and no two marks
     * overlap: torso parts have two side by side, limbs three down, the head one (#131).
     */
    @Test
    void shippedMarksLieBetweenTheLines() throws IOException {
        HudLayout layout = HudLayout.parse(JsonParser.parseString(Files.readString(FILE)));
        BufferedImage outline = sprite("body/outline"), size = sprite("wound/unknown");
        Map<Part, Integer> count = Map.of(Part.HEAD, 1, Part.CHEST, 2, Part.ABDOMEN, 2, Part.LEFT_ARM, 3, Part.RIGHT_ARM, 3,
                Part.LEFT_LEG, 3, Part.RIGHT_LEG, 3);
        boolean[][] taken = new boolean[outline.getWidth()][outline.getHeight()];
        for (Part p : Part.ALL) {
            assertEquals(count.get(p), layout.spots(p).size(), "marks on " + p.id());
            BufferedImage mask = sprite("body/" + p.id());
            for (HudLayout.Spot spot : layout.spots(p)) {
                for (int x = spot.x(); x < spot.x() + size.getWidth(); x++) {
                    for (int y = spot.y(); y < spot.y() + size.getHeight(); y++) {
                        String at = p.id() + "'s mark at " + spot + ", pixel " + x + ", " + y;
                        assertTrue(mask.getRGB(x, y) >>> 24 != 0, at + " is off the part");
                        assertEquals(0, outline.getRGB(x, y) >>> 24, at + " is over a line");
                        assertFalse(taken[x][y], at + " is under another mark");
                        taken[x][y] = true;
                    }
                }
            }
        }
    }

    private static BufferedImage sprite(String path) throws IOException {
        return ImageIO.read(Path.of(System.getProperty("apoc.resources"), "assets/apoc_medical/textures/gui/sprites/hud", path + ".png").toFile());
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
