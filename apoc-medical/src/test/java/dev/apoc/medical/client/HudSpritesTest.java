package dev.apoc.medical.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.medical.body.Part;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The body HUD's sprites: the ids the code asks for, and that the art the mod ships has every one of them (#90). */
class HudSpritesTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Path ASSETS = RESOURCES.resolve("assets");
    private static final Path INJURIES = RESOURCES.resolve("data/apoc_medical/apoc_medical/injury");

    @Test
    void markIdsFollowTheInjury() {
        ResourceLocation frostbite = ResourceLocation.fromNamespaceAndPath("somepack", "cold/frostbite");
        assertEquals(ResourceLocation.fromNamespaceAndPath("somepack", "hud/mark/cold/frostbite"), HudSprites.mark(frostbite, false));
        assertEquals(ResourceLocation.fromNamespaceAndPath("somepack", "hud/wound/cold/frostbite_treated"), HudSprites.wound(frostbite, true));
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_medical", "hud/mark/unknown_treated"), HudSprites.mark(HudSprites.UNKNOWN, true));
        assertEquals(ResourceLocation.fromNamespaceAndPath("apoc_medical", "hud/figure/left_leg"), HudSprites.part(Part.LEFT_LEG));
    }

    @Test
    void everySpriteIsShipped() throws IOException {
        List<String> missing = new ArrayList<>();
        for (ResourceLocation sprite : HudSprites.required(shippedInjuries())) {
            if (!Files.isRegularFile(file(sprite))) missing.add(sprite.toString());
        }
        assertTrue(missing.isEmpty(), "sprites the HUD draws are missing: " + missing);
    }

    @Test
    void figureLayersShareOneCanvas() throws IOException {
        List<ResourceLocation> layers = new ArrayList<>(List.of(HudSprites.CONTOUR, HudSprites.SHADING));
        for (Part p : Part.ALL) layers.add(HudSprites.part(p));
        BufferedImage contour = ImageIO.read(file(HudSprites.CONTOUR).toFile());
        for (ResourceLocation layer : layers) {
            BufferedImage image = ImageIO.read(file(layer).toFile());
            assertEquals(contour.getWidth(), image.getWidth(), layer + " is not as wide as the contour");
            assertEquals(contour.getHeight(), image.getHeight(), layer + " is not as tall as the contour");
        }
        BufferedImage track = ImageIO.read(file(HudSprites.BAR_BACKGROUND).toFile());
        BufferedImage fill = ImageIO.read(file(HudSprites.BAR_PROGRESS).toFile());
        assertEquals(track.getWidth(), fill.getWidth(), "the bar's two sprites differ in width");
        assertEquals(track.getHeight(), fill.getHeight(), "the bar's two sprites differ in height");
    }

    private static Path file(ResourceLocation sprite) {
        return ASSETS.resolve(sprite.getNamespace()).resolve("textures/gui/sprites").resolve(sprite.getPath() + ".png");
    }

    private static List<ResourceLocation> shippedInjuries() throws IOException {
        try (Stream<Path> files = Files.list(INJURIES)) {
            return files.map(f -> f.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .map(n -> ResourceLocation.fromNamespaceAndPath("apoc_medical", n.substring(0, n.length() - 5)))
                    .sorted()
                    .toList();
        }
    }
}
