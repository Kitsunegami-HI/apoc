package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Every sprite the widgets draw is in the skin, with an mcmeta vanilla accepts that matches the picture; both language
 * files name every key the code uses.
 */
class SkinAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path SPRITES = RESOURCES.resolve("assets/apoc_ui/textures/gui/sprites");

    @Test
    void everySpriteIsThereAndStretchesAsItSays() throws IOException {
        for (ResourceLocation sprite : UiSprites.ALL) {
            Path png = SPRITES.resolve(sprite.getPath() + ".png");
            assertTrue(Files.isRegularFile(png), "no sprite " + sprite);
            BufferedImage image = ImageIO.read(png.toFile());
            Path meta = SPRITES.resolve(sprite.getPath() + ".png.mcmeta");
            if (!Files.exists(meta)) continue;
            JsonObject json = JsonParser.parseString(Files.readString(meta)).getAsJsonObject();
            GuiSpriteScaling scaling = GuiSpriteScaling.CODEC.parse(JsonOps.INSTANCE, json.getAsJsonObject("gui").get("scaling"))
                    .getOrThrow(e -> new AssertionError(sprite + ".png.mcmeta: " + e));
            if (scaling instanceof GuiSpriteScaling.NineSlice nine) {
                assertEquals(image.getWidth(), nine.width(), sprite + ": nine-slice width is the picture's");
                assertEquals(image.getHeight(), nine.height(), sprite + ": nine-slice height is the picture's");
            }
        }
    }

    @Test
    void bothLanguagesNameEveryKeyTheCodeUses() throws IOException {
        Set<String> used = new HashSet<>();
        Pattern key = Pattern.compile("\"(apoc_ui\\.[a-z_.]+)\"");
        Path sources = RESOURCES.getParent().resolve("java");
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java") && !p.toString().contains("gametest")).toList()) {
                Matcher m = key.matcher(Files.readString(f));
                while (m.find()) used.add(m.group(1));
            }
        }
        assertTrue(!used.isEmpty(), "found no keys under " + sources);
        Set<String> first = null;
        for (String lang : new String[] {"en_us", "zh_cn"}) {
            JsonObject names = JsonParser.parseString(Files.readString(RESOURCES.resolve("assets/apoc_ui/lang/" + lang + ".json"))).getAsJsonObject();
            for (String k : used) assertTrue(names.has(k), lang + " has no " + k);
            if (first == null) first = names.keySet();
            else assertEquals(first, names.keySet(), "both languages have the same keys");
        }
    }
}
