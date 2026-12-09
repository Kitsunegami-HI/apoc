package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.mixin.CompositeRenderTypeAccess;
import dev.apoc.fx.mixin.CompositeStateAccess;
import dev.apoc.fx.mixin.TextureStateAccess;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

/**
 * Which pixels of a model's texture are really there, and how big the texture is. Outer layers (a zombie's jacket, a
 * hat) are whole boxes cut out by the texture: the see-through parts must neither glow nor spark. The size lets a face
 * be cut along its texels. Read once per texture: an atlas through its sprites, a texture from the resources, a
 * texture made in memory from its pixels, anything else (a downloaded skin) back from the graphics card.
 */
abstract sealed class DissolveSkin {
    private static final Logger LOG = LogUtils.getLogger();
    /** Alpha below this counts as see-through (cut-out shaders drop under 0.1). */
    private static final int SOLID_ALPHA = 26;
    /** Larger textures are not read back from the graphics card. */
    private static final int MAX_DOWNLOAD = 2048 * 2048;
    private static final Map<ResourceLocation, Optional<DissolveSkin>> SKINS = new HashMap<>();

    final int width, height;

    private DissolveSkin(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** Whether the texel at {@code u v} (0 to 1 across the whole texture) is there. */
    abstract boolean solid(float u, float v);

    /** The dissolve noise at {@code u v}: sticks to the texture, so holes move with the skin. */
    float noise(float u, float v) {
        return DissolveNoise.uv(u, v, width, height);
    }

    static void clear() {
        SKINS.clear();
    }

    /** A resource reload rebuilds the atlases and frees their sprites' pixels: forget everything read from them. */
    @EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    static final class Reload {
        private Reload() {}

        @SubscribeEvent
        static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> {
                clear();
                DissolveMesh.clear();
            });
        }
    }

    /** The texture {@code type} draws with, or null if it has none or cannot be read. */
    static @Nullable DissolveSkin of(RenderType type) {
        ResourceLocation id = texture(type);
        if (id == null) return null;
        Optional<DissolveSkin> skin = SKINS.get(id);
        if (skin == null) {
            skin = Optional.ofNullable(read(id));
            SKINS.put(id, skin);
        }
        return skin.orElse(null);
    }

    private static @Nullable ResourceLocation texture(RenderType type) {
        if (!((Object) type instanceof CompositeRenderTypeAccess composite)) return null;
        Object state = composite.apoc_fx$state();
        Object shard = ((CompositeStateAccess) state).apoc_fx$texture();
        return ((TextureStateAccess) shard).apoc_fx$texture().orElse(null);
    }

    private static @Nullable DissolveSkin read(ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        AbstractTexture texture = mc.getTextureManager().getTexture(id, null);
        try {
            if (texture instanceof TextureAtlas atlas) return AtlasSkin.of(atlas);
            if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null) return ImageSkin.of(dynamic.getPixels());
            Optional<Resource> resource = mc.getResourceManager().getResource(id);
            if (resource.isPresent()) {
                try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                    return ImageSkin.of(image);
                }
            }
            return texture == null ? null : download(texture);
        } catch (Exception e) {
            LOG.debug("apoc-fx: cannot read texture {} for a dissolve", id, e);
            return null;
        }
    }

    /** A texture with nothing left in memory (a downloaded skin): read back from the graphics card. */
    private static @Nullable DissolveSkin download(AbstractTexture texture) {
        int before = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(texture.getId());
        try {
            int w = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int h = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (w <= 0 || h <= 0 || (long) w * h > MAX_DOWNLOAD) return null;
            try (NativeImage image = new NativeImage(w, h, false)) {
                image.downloadTexture(0, false);
                return ImageSkin.of(image);
            }
        } finally {
            GlStateManager._bindTexture(before);
        }
    }

    /** A plain texture: one bit per pixel. */
    private static final class ImageSkin extends DissolveSkin {
        private final BitSet solid;

        private ImageSkin(int width, int height, BitSet solid) {
            super(width, height);
            this.solid = solid;
        }

        static ImageSkin of(NativeImage image) {
            int w = image.getWidth(), h = image.getHeight();
            BitSet solid = new BitSet(w * h);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if ((image.getPixelRGBA(x, y) >>> 24) >= SOLID_ALPHA) solid.set(y * w + x);
                }
            }
            return new ImageSkin(w, h, solid);
        }

        @Override
        boolean solid(float u, float v) {
            return solid.get(Mth.clamp((int) (v * height), 0, height - 1) * width + Mth.clamp((int) (u * width), 0, width - 1));
        }
    }

    /** An atlas (blocks, items, chests): finds the sprite under a point, then asks the sprite. */
    private static final class AtlasSkin extends DissolveSkin {
        /** The atlas is split into this many buckets a side, each listing the sprites that reach into it. */
        private static final int GRID = 64;
        private final List<List<TextureAtlasSprite>> buckets;

        private AtlasSkin(int width, int height, List<List<TextureAtlasSprite>> buckets) {
            super(width, height);
            this.buckets = buckets;
        }

        static @Nullable AtlasSkin of(TextureAtlas atlas) {
            List<List<TextureAtlasSprite>> buckets = new ArrayList<>(GRID * GRID);
            for (int i = 0; i < GRID * GRID; i++) buckets.add(new ArrayList<>(2));
            int width = 0, height = 0;
            for (TextureAtlasSprite s : atlas.getTextures().values()) {
                if (s.getU1() <= s.getU0() || s.getV1() <= s.getV0()) continue;
                if (width == 0) {
                    width = Math.round(s.contents().width() / (s.getU1() - s.getU0()));
                    height = Math.round(s.contents().height() / (s.getV1() - s.getV0()));
                }
                int x0 = bucket(s.getU0()), x1 = bucket(Math.nextDown(s.getU1())), y0 = bucket(s.getV0()), y1 = bucket(Math.nextDown(s.getV1()));
                for (int y = y0; y <= y1; y++) {
                    for (int x = x0; x <= x1; x++) buckets.get(y * GRID + x).add(s);
                }
            }
            return width == 0 ? null : new AtlasSkin(width, height, buckets);
        }

        private static int bucket(float uv) {
            return Mth.clamp((int) (uv * GRID), 0, GRID - 1);
        }

        private @Nullable TextureAtlasSprite sprite(float u, float v) {
            for (TextureAtlasSprite s : buckets.get(bucket(v) * GRID + bucket(u))) {
                if (u >= s.getU0() && u < s.getU1() && v >= s.getV0() && v < s.getV1()) return s;
            }
            return null;
        }

        @Override
        boolean solid(float u, float v) {
            TextureAtlasSprite s = sprite(u, v);
            if (s == null) return true;
            int w = s.contents().width(), h = s.contents().height();
            int x = Mth.clamp((int) ((u - s.getU0()) / (s.getU1() - s.getU0()) * w), 0, w - 1);
            int y = Mth.clamp((int) ((v - s.getV0()) / (s.getV1() - s.getV0()) * h), 0, h - 1);
            return !s.contents().isTransparent(0, x, y);
        }

        /**
         * By the point's place within its sprite: a layer laid over another from another sprite of the same layout (an
         * armour trim, a banner pattern, a second item layer) gets the same holes as the layer under it.
         */
        @Override
        float noise(float u, float v) {
            TextureAtlasSprite s = sprite(u, v);
            if (s == null) return DissolveNoise.uv(u, v, width, height);
            return DissolveNoise.uv((u - s.getU0()) / (s.getU1() - s.getU0()), (v - s.getV0()) / (s.getV1() - s.getV0()),
                    s.contents().width(), s.contents().height());
        }
    }
}
