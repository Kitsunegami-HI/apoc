package dev.apoc.trade.merchant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Every merchant the mod ships wears a skin the mod ships: 64×64, a player's layout. tools/art draws them. But for 千两,
 * whose profile is her shop alone: apoc-companion's companion is her.
 */
class MerchantSkinsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources", "src/main/resources"));
    /** Shops kept by apoc-companion's own. */
    private static final java.util.Set<String> KEPT = java.util.Set.of("senryou.json", "reserve.json");

    @Test
    void everyMerchantHasItsSkin() throws IOException {
        List<Path> merchants;
        try (Stream<Path> files = Files.list(RESOURCES.resolve("data/apoc_trade/apoc_trade/merchant"))) {
            merchants = files.filter(f -> f.toString().endsWith(".json") && !KEPT.contains(f.getFileName().toString())).toList();
        }
        assertFalse(merchants.isEmpty(), "no merchants");
        for (Path merchant : merchants) {
            JsonObject json = JsonParser.parseString(Files.readString(merchant)).getAsJsonObject();
            assertTrue(json.has("skin"), merchant + " has no skin");
            String skin = json.get("skin").getAsString();
            assertTrue(skin.startsWith("apoc_trade:"), merchant + " borrows " + skin);
            Path texture = RESOURCES.resolve("assets/apoc_trade").resolve(skin.substring("apoc_trade:".length()));
            assertTrue(Files.isRegularFile(texture), merchant + " has no " + texture);
            BufferedImage image = ImageIO.read(texture.toFile());
            assertEquals(64, image.getWidth(), skin + "'s width");
            assertEquals(64, image.getHeight(), skin + "'s height");
        }
    }
}
