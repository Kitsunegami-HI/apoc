package dev.apoc.fx.client.title;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The title cards of all the mods, as their files are written: every one is read, and the font has every character they use. */
class TitleCardTest {
    private static final Path FX = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath(), MODS = FX.getParent().getParent().getParent().getParent();

    /** The files of cards in this repository, by what the game calls them. */
    private static Map<ResourceLocation, JsonElement> files() throws IOException {
        Map<ResourceLocation, JsonElement> files = new TreeMap<>();
        try (Stream<Path> mods = Files.list(MODS)) {
            for (Path assets : mods.map(mod -> mod.resolve("src/main/resources/assets")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> all = Files.walk(assets, 6)) {
                    for (Path file : all.filter(p -> p.toString().replace('\\', '/').matches(".*/apoc_fx/titles/.*\\.json")).toList()) {
                        Path of = assets.relativize(file);
                        String name = of.subpath(3, of.getNameCount()).toString().replace('\\', '/');
                        files.put(ResourceLocation.fromNamespaceAndPath(of.getName(0).toString(), name.substring(0, name.length() - 5)), JsonParser.parseString(Files.readString(file)));
                    }
                }
            }
        }
        return files;
    }

    @Test
    void everyCardIsRead() throws IOException {
        Map<ResourceLocation, JsonElement> files = files();
        assertFalse(files.isEmpty(), "no cards under " + MODS);
        files.forEach((file, json) -> assertEquals(json.getAsJsonObject().size(), TitleCards.read(file, json).size(), "cards read of " + file));
    }

    @Test
    void theFontHasEveryCharacter() throws Exception {
        Font font = Font.createFont(Font.TRUETYPE_FONT, FX.resolve("assets/apoc_fx/apoc_fx/title_font/serif.ttf").toFile());
        TreeSet<String> missing = new TreeSet<>();
        files().forEach((file, json) -> TitleCards.read(file, json).forEach((id, card) -> card.lines().forEach(line -> line.text().codePoints()
                .filter(c -> c != '{' && c != '}' && !Character.isSpaceChar(c) && !font.canDisplay(c)).forEach(c -> missing.add(Character.toString(c) + " of " + id)))));
        assertTrue(missing.isEmpty(), "run tools/titles/title_font.py: the font has no " + missing);
    }

    @Test
    void aLineIsOneThing() {
        List<String> lines = List.of("{\"name\": \"a\", \"role\": \"b\"}", "{}", "{\"scale\": 2}");
        for (String line : lines) assertTrue(TitleCard.Line.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(line)).isError(), line);
        for (String line : List.of("{\"name\": \"琴葉　{饰}　琴葉\"}", "{\"rule\": 0.2}", "{\"image\": \"a:b.png\", \"height\": 0.2}", "{\"display\": \"c\", \"scale\": 1.5}")) {
            TitleCard.Line read = TitleCard.Line.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(line)).getOrThrow();
            assertEquals(read, TitleCard.Line.CODEC.parse(JsonOps.INSTANCE, TitleCard.Line.CODEC.encodeStart(JsonOps.INSTANCE, read).getOrThrow()).getOrThrow());
        }
    }

    @Test
    void cardsTakeAsLongAsTheySay() throws IOException {
        Map<ResourceLocation, TitleCard> cards = files().entrySet().stream().flatMap(e -> TitleCards.read(e.getKey(), e.getValue()).entrySet().stream())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        // None stays so long that the next has to wait for more than a breath; each can be read.
        cards.forEach((id, card) -> assertTrue(Titles.total(card) / 20 < 12 && Titles.total(card) / 20 > 4, id + " takes " + Titles.total(card) / 20 + " s"));
    }
}
