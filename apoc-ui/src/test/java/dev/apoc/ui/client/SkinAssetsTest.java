package dev.apoc.ui.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Every skin the library ships has a style that reads cleanly, and either all the sprites the widgets draw or none, each
 * with an mcmeta vanilla accepts that matches the picture. A skin with sprites of its own has all the colours and sizes
 * too. Both language files name every key the code uses.
 */
class SkinAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));

    private static Path file(ResourceLocation id) {
        return RESOURCES.resolve("assets").resolve(id.getNamespace()).resolve(id.getPath());
    }

    private static List<ResourceLocation> sprites(ResourceLocation skin) {
        return UiSprites.ALL.stream().map(s -> Skins.sprite(skin, UiSprites.name(s))).filter(s -> Files.exists(file(Skins.picture(s)))).toList();
    }

    @Test
    void everySkinHasAllItsSpritesOrNone() throws IOException {
        assertEquals(UiSprites.ALL.size(), sprites(Skins.DEFAULT).size(), "the default skin has every sprite");
        for (ResourceLocation skin : Skins.BUILT_IN) {
            List<ResourceLocation> sprites = sprites(skin);
            assertTrue(sprites.isEmpty() || sprites.size() == UiSprites.ALL.size(), skin + " has only " + sprites);
            for (ResourceLocation sprite : sprites) {
                Path png = file(Skins.picture(sprite));
                BufferedImage image = ImageIO.read(png.toFile());
                Path meta = png.resolveSibling(png.getFileName() + ".mcmeta");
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
    }

    @Test
    void everySkinsStyleReadsCleanly() throws IOException {
        for (ResourceLocation skin : Skins.BUILT_IN) {
            SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseString(Files.readString(file(Skins.styleFile(skin)))));
            assertEquals(List.of(), parsed.problems(), skin.toString());
            Set<String> colours = parsed.spec().colours().keySet();
            for (String key : colours) {
                if (key.startsWith("tooltip.")) {
                    assertTrue(SkinSpec.STANDARD_COLOURS.containsKey(key.replaceFirst("tooltip", "text")), skin + ": no text colour for " + key);
                }
            }
            if (sprites(skin).isEmpty()) continue;
            assertTrue(colours.containsAll(SkinSpec.STANDARD_COLOURS.keySet()), skin + " lacks colours");
            assertTrue(parsed.spec().metrics().keySet().containsAll(SkinSpec.STANDARD_METRICS.keySet()), skin + " lacks sizes");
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
