package dev.apoc.map;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * apoc-map: the surface's terrain summary, a coarse grid of heights and map colours scanned from chunks that already
 * exist, and the maps and distant views drawn from it (the landing map, the bridge's 3D map, the terrain below the ark,
 * the ark's silhouette seen from the ground). Embedded (Jar-in-Jar) in the mods that use it. Design: docs/design,
 * decisions 19 and 26, and issue #29.
 */
@Mod(ApocMap.MODID)
public final class ApocMap {
    public static final String MODID = "apoc_map";

    public ApocMap(IEventBus modBus) {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
