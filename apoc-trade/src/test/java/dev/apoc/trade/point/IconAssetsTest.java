package dev.apoc.trade.point;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Every trade icon has its item model, a 16×16 texture the model points at, a name in both language files, and is kept
 * out of recipe viewers. tools/art overwrites the textures; this catches a renamed or missing file.
 */
class IconAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path ASSETS = RESOURCES.resolve("assets/apoc_trade");

    @Test
    void everyIconHasModelAndTexture() throws IOException {
        for (TradeIcon icon : TradeIcon.values()) {
            String item = "icon_" + icon.iconName();
            Path model = ASSETS.resolve("models/item/" + item + ".json");
            assertTrue(Files.isRegularFile(model), "no model for " + item + ": " + model);
            JsonObject json = JsonParser.parseString(Files.readString(model)).getAsJsonObject();
            assertEquals("apoc_trade:item/" + item, json.getAsJsonObject("textures").get("layer0").getAsString(), item + "'s model");

            Path texture = ASSETS.resolve("textures/item/" + item + ".png");
            assertTrue(Files.isRegularFile(texture), "no texture for " + item + ": " + texture);
            BufferedImage image = ImageIO.read(texture.toFile());
            assertEquals(16, image.getWidth(), item + "'s texture width");
            assertEquals(16, image.getHeight(), item + "'s texture height");
        }
    }

    @Test
    void everyIconIsNamedAndHidden() throws IOException {
        String hidden = Files.readString(RESOURCES.resolve("data/c/tags/item/hidden_from_recipe_viewers.json"));
        for (String lang : new String[] {"en_us", "zh_cn"}) {
            JsonObject names = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/" + lang + ".json"))).getAsJsonObject();
            for (TradeIcon icon : TradeIcon.values()) {
                assertTrue(names.has("item.apoc_trade.icon_" + icon.iconName()), "no " + lang + " name for icon_" + icon.iconName());
            }
        }
        for (TradeIcon icon : TradeIcon.values()) {
            assertTrue(hidden.contains("\"apoc_trade:icon_" + icon.iconName() + "\""), "icon_" + icon.iconName() + " is not hidden from recipe viewers");
        }
    }
}
