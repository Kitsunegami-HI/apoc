package dev.apoc.guns.client;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.apoc.guns.ApocGuns;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import org.slf4j.Logger;

/**
 * The colour of each calibre's magazines. Resource packs say, in {@code assets/<namespace>/apoc_guns/calibres.json}:
 * {@code {"tacz:9mm": "#E6EAEC"}}. Any other has one that is always the same.
 */
final class CalibreColours {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Codec<Map<ResourceLocation, TextColor>> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, TextColor.CODEC);
    private static volatile Map<ResourceLocation, Integer> colors = Map.of();

    static final ResourceManagerReloadListener LISTENER = CalibreColours::load;

    private CalibreColours() {}

    static int color(ResourceLocation ammo) {
        Integer color = colors.get(ammo);
        return color != null ? color : 0xFF000000 | Mth.hsvToRgb(Math.floorMod(ammo.hashCode(), 360) / 360F, 0.55F, 0.9F);
    }

    private static void load(ResourceManager resources) {
        Map<ResourceLocation, Integer> read = new HashMap<>();
        for (String namespace : resources.getNamespaces()) {
            for (Resource file : resources.getResourceStack(ResourceLocation.fromNamespaceAndPath(namespace, ApocGuns.MODID + "/calibres.json"))) {
                try (Reader reader = file.openAsReader()) {
                    CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow().forEach((ammo, color) -> read.put(ammo, 0xFF000000 | color.getValue()));
                } catch (Exception e) {
                    LOG.error("The colours of calibres in {}, {}", namespace, file.sourcePackId(), e);
                }
            }
        }
        colors = Map.copyOf(read);
    }
}
