package dev.apoc.map.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.map.ApocMap;
import dev.apoc.map.TerrainLayer;
import dev.apoc.map.TerrainTile;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The 2D map's textures: one per tile, shaded by {@link MapShading}, made again when the tile's version changes, at
 * most {@link #MAX} at a time (least recently drawn go first): more than a map can show at once, so drawing every frame
 * never pushes out a texture the same frame needs. Render thread only.
 */
final class TileTextures {
    /**
     * More than {@link TerrainMapWidget} draws at most in a frame, both layers (21 × 21 shards each, surveyed and
     * estimated), so a map drawn whole never pushes out a texture it is drawing; most are small, at the coarse levels a
     * wide map uses.
     */
    static final int MAX = 2 * TerrainMapWidget.MOST_DRAWN + 64;

    /** A texture ready to draw, and the side of the tile it shows. */
    record Ready(ResourceLocation id, int side) {}

    private static final class Held {
        final ResourceLocation id;
        final DynamicTexture texture;
        long version;

        Held(ResourceLocation id, DynamicTexture texture, long version) {
            this.id = id;
            this.texture = texture;
            this.version = version;
        }
    }

    private static final LinkedHashMap<TerrainClient.Key, Held> HELD = new LinkedHashMap<>(64, 0.75f, true);
    private static int next;

    private TileTextures() {}

    /** The texture of a tile if it is made and current, without making it. */
    @javax.annotation.Nullable
    static Ready ready(TerrainClient.Key key, TerrainTile tile) {
        Held held = HELD.get(key);
        if (held != null && held.version == tile.version() && held.texture.getPixels() != null
                && held.texture.getPixels().getWidth() == tile.side()) {
            return new Ready(held.id, tile.side());
        }
        return null;
    }

    /** Whatever texture there is for a tile, current or not (to stand in while another is made). */
    @javax.annotation.Nullable
    static Ready any(TerrainClient.Key key) {
        Held held = HELD.get(key);
        return held == null || held.texture.getPixels() == null ? null : new Ready(held.id, held.texture.getPixels().getWidth());
    }

    /** The texture of a tile, made or remade if needed. */
    static ResourceLocation get(TerrainClient.Key key, TerrainTile tile) {
        Ready ready = ready(key, tile);
        if (ready != null) return ready.id();
        Held held = HELD.get(key);
        NativeImage image = paint(tile, key.layer() == TerrainLayer.ESTIMATED);
        if (held != null && held.texture.getPixels() != null && held.texture.getPixels().getWidth() == tile.side()) {
            held.texture.setPixels(image);
            held.texture.upload();
            held.version = tile.version();
            return held.id;
        }
        if (held != null) release(key, held);
        ResourceLocation id = ApocMap.id("terrain/" + next++);
        DynamicTexture texture = new DynamicTexture(image);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        HELD.put(key, new Held(id, texture, tile.version()));
        for (Iterator<Map.Entry<TerrainClient.Key, Held>> it = HELD.entrySet().iterator(); HELD.size() > MAX && it.hasNext(); ) {
            Map.Entry<TerrainClient.Key, Held> eldest = it.next();
            it.remove();
            Minecraft.getInstance().getTextureManager().release(eldest.getValue().id);
        }
        return id;
    }

    /** The tile's picture; {@code estimated}: faded and hatched ({@link MapShading#estimated}). */
    static NativeImage paint(TerrainTile tile, boolean estimated) {
        int side = tile.side();
        NativeImage image = new NativeImage(side, side, true);
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                int argb = MapShading.argb(tile, x, z);
                image.setPixelRGBA(x, z, MapShading.abgr(estimated ? MapShading.estimated(argb, x, z) : argb));
            }
        }
        return image;
    }

    private static void release(TerrainClient.Key key, Held held) {
        HELD.remove(key);
        Minecraft.getInstance().getTextureManager().release(held.id);
    }

    static void clear() {
        for (Held held : HELD.values()) Minecraft.getInstance().getTextureManager().release(held.id);
        HELD.clear();
    }
}
