package dev.apoc.companion.client.fit;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Which texels of a texture are painted (not see-through). Armour models are whole boxes, and their textures leave much
 * of them clear (vanilla leggings paint only the bottom of the torso); what is clear does not cover her.
 */
public final class TextureMask {
    private static final Map<ResourceLocation, TextureMask> MASKS = new HashMap<>();

    private final int width, height;
    private final boolean[] painted;

    /** A mask of {@code width} by {@code height} texels, {@code painted} row by row. */
    public TextureMask(int width, int height, boolean[] painted) {
        this.width = width;
        this.height = height;
        this.painted = painted;
    }

    /** The texture's mask, read once per resource reload; null if it cannot be read (then it counts as painted all over). */
    public static @Nullable TextureMask of(ResourceLocation texture) {
        if (MASKS.containsKey(texture)) return MASKS.get(texture);
        TextureMask mask = null;
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(texture); NativeImage image = NativeImage.read(in)) {
            boolean[] painted = new boolean[image.getWidth() * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) painted[y * image.getWidth() + x] = (image.getPixelRGBA(x, y) >>> 24) > 16;
            }
            mask = new TextureMask(image.getWidth(), image.getHeight(), painted);
        } catch (Exception ignored) {
            // No such texture, or not one this can read: treated as painted.
        }
        MASKS.put(texture, mask);
        return mask;
    }

    public static void clear() {
        MASKS.clear();
    }

    /** Whether at least half of the texels in the rectangle (texture coordinates, 0 to 1) are painted. */
    public boolean painted(float u0, float v0, float u1, float v1) {
        int x0 = Mth.clamp((int) Math.floor(Math.min(u0, u1) * width + 1e-4F), 0, width - 1);
        int x1 = Mth.clamp((int) Math.ceil(Math.max(u0, u1) * width - 1e-4F), x0 + 1, width);
        int y0 = Mth.clamp((int) Math.floor(Math.min(v0, v1) * height + 1e-4F), 0, height - 1);
        int y1 = Mth.clamp((int) Math.ceil(Math.max(v0, v1) * height - 1e-4F), y0 + 1, height);
        int on = 0, all = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                all++;
                if (painted[y * width + x]) on++;
            }
        }
        return all > 0 && on * 2 >= all;
    }
}
