package dev.apoc.map;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-map: the surface's terrain summary, a grid of heights and map colours scanned from chunks that already exist
 * (and, beyond them, estimated from the world generator: {@link TerrainEstimate}), and the maps and distant views drawn
 * from it (the landing map, the bridge's 3D map, the terrain below the ark out to the horizon, the ark's silhouette seen
 * from the ground). Embedded (Jar-in-Jar) in the mods that use it. Design: docs/design,
 * decisions 19 and 26, and issue #29.
 *
 * <p>The server keeps the summary ({@link TerrainSummary}); clients ask for the parts they draw
 * ({@code dev.apoc.map.client.TerrainClient}) and show them in a map widget ({@code TerrainMapWidget}) that other mods
 * put in their screens and draw over ({@code MapOverlay}).
 */
@Mod(ApocMap.MODID)
public final class ApocMap {
    public static final String MODID = "apoc_map";

    public ApocMap(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, MapConfig.SPEC);
        // Read on the client only; a dedicated server never loads it.
        container.registerConfig(ModConfig.Type.CLIENT, dev.apoc.map.client.MapClientConfig.SPEC);
        modBus.addListener(MapPayloads::register);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
