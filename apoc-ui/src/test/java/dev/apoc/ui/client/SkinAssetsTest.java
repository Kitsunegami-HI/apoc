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
 * Every skin the library ships has a style that reads cleanly, every sprite the widgets draw or none (then it draws the
 * default's), each with an mcmeta vanilla accepts that matches the picture; a skin with sprites of its own lists every
 * colour and size; no sprite folder lacks a style. Both language files name every key the code uses.
 */
class SkinAssetsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    private static final Path ASSETS = RESOURCES.resolve("assets");

    private static Path file(ResourceLocation id) {
        return ASSETS.resolve(id.getNamespace()).resolve(id.getPath());
    }

    @Test
    void everyShippedSkinHasEverySpriteOrNoneAndEachStretchesAsItSays() throws IOException {
        for (ResourceLocation skin : Skins.BUILT_IN) {
            List<ResourceLocation> own = UiSprites.ALL.stream().filter(s -> Files.isRegularFile(file(Skins.spriteFile(Skins.sprite(skin, UiSprites.name(s)))))).toList();
            if (skin.equals(Skins.DEFAULT)) assertEquals(UiSprites.ALL, own, "the default skin has every sprite");
            else assertTrue(own.isEmpty() || own.equals(UiSprites.ALL), skin + " has every sprite or none, not only " + own);
            for (ResourceLocation sprite : own) {
                ResourceLocation id = Skins.sprite(skin, UiSprites.name(sprite));
                Path png = file(Skins.spriteFile(id));
                BufferedImage image = ImageIO.read(png.toFile());
                Path meta = png.resolveSibling(png.getFileName() + ".mcmeta");
                if (!Files.exists(meta)) continue;
                JsonObject json = JsonParser.parseString(Files.readString(meta)).getAsJsonObject();
                GuiSpriteScaling scaling = GuiSpriteScaling.CODEC.parse(JsonOps.INSTANCE, json.getAsJsonObject("gui").get("scaling"))
                        .getOrThrow(e -> new AssertionError(id + ".png.mcmeta: " + e));
                if (scaling instanceof GuiSpriteScaling.NineSlice nine) {
                    assertEquals(image.getWidth(), nine.width(), id + ": nine-slice width is the picture's");
                    assertEquals(image.getHeight(), nine.height(), id + ": nine-slice height is the picture's");
                }
            }
        }
    }

    @Test
    void everyShippedSkinsStyleReadsCleanly() throws IOException {
        for (ResourceLocation skin : Skins.BUILT_IN) {
            Path style = file(Skins.styleFile(skin));
            assertTrue(Files.isRegularFile(style), "no style for " + skin);
            SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseString(Files.readString(style)));
            assertEquals(List.of(), parsed.problems(), skin.toString());
            for (String key : parsed.spec().colours().keySet()) {
                if (!key.startsWith(SkinSpec.TOOLTIP)) continue;
                String text = SkinSpec.TEXT + key.substring(SkinSpec.TOOLTIP.length());
                assertTrue(SkinSpec.STANDARD_COLOURS.containsKey(text), skin + ": " + key + " is no text colour's (there is no " + text + ")");
            }
            boolean ownSprites = Files.isRegularFile(file(Skins.spriteFile(Skins.sprite(skin, UiSprites.name(UiSprites.PANEL)))));
            if (skin.equals(Skins.DEFAULT) || ownSprites) assertEquals(List.of(), parsed.spec().leftOut(), skin + " lists every colour and size");
        }
    }

    @Test
    void everySpriteFolderBelongsToASkin() throws IOException {
        Path folders = ASSETS.resolve("apoc_ui").resolve(Skins.GUI_SPRITES + Skins.SPRITE_FOLDER);
        try (Stream<Path> skins = Files.list(folders)) {
            for (Path folder : skins.toList()) {
                ResourceLocation skin = ResourceLocation.fromNamespaceAndPath("apoc_ui", folder.getFileName().toString());
                assertTrue(Files.isRegularFile(file(Skins.styleFile(skin))), folder + " has sprites but " + skin + " has no style json");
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
