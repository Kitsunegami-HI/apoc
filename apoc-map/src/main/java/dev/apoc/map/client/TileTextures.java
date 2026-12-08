package dev.apoc.map.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.map.ApocMap;
import dev.apoc.map.TerrainTile;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The 2D map's textures: one per tile, shaded by {@link MapShading}, made again when the tile's version changes, at
 * most {@link #MAX} at a time (least recently drawn go first). Render thread only.
 */
final class TileTextures {
    static final int MAX = 192;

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

    /** The texture of a tile, made or remade if needed. */
    static ResourceLocation get(TerrainClient.Key key, TerrainTile tile) {
        Held held = HELD.get(key);
        if (held != null && held.version == tile.version() && held.texture.getPixels() != null
                && held.texture.getPixels().getWidth() == tile.side()) {
            return held.id;
        }
        NativeImage image = paint(tile);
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

    static NativeImage paint(TerrainTile tile) {
        int side = tile.side();
        NativeImage image = new NativeImage(side, side, true);
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) image.setPixelRGBA(x, z, MapShading.abgr(MapShading.argb(tile, x, z)));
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
