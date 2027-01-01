package dev.apoc.fx.client.title;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** How wide the pictures of title cards are to their height, each read once. */
final class PictureSizes {
    private static final Map<ResourceLocation, Float> RATIOS = new HashMap<>();

    private PictureSizes() {}

    static void clear() {
        RATIOS.clear();
    }

    static float ratio(ResourceLocation image) {
        return RATIOS.computeIfAbsent(image, PictureSizes::read);
    }

    private static float read(ResourceLocation image) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(image); NativeImage pixels = NativeImage.read(in)) {
            return pixels.getWidth() / (float) pixels.getHeight();
        } catch (IOException e) {
            // Drawn as the missing texture, which is square.
            return 1;
        }
    }
}
