package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.TerrainMapWidget;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * The map on the pod screen and the ferry screen: the surface round the ark's anchor, the landing area outlined, region
 * borders as a grid, the camp and the safehouses marked.
 */
final class LandingMap {
    private static final int OUTLINE = 0xFFE8F4FF, CAMP = 0xFF60D060, SAFEHOUSE = 0xFF60B0FF;
    /** Its top, down the screen. */
    static final int TOP = 24;

    private LandingMap() {}

    /** How big it is, on a screen that size. */
    static int size(int width, int height) {
        return Math.max(64, Math.min(width - 32, height - 80));
    }

    static TerrainMapWidget widget(LandingArea area, int width, int height, Supplier<List<MapOverlays.Marker>> markers) {
        int size = size(width, height);
        TerrainMapWidget map = new TerrainMapWidget((width - size) / 2, TOP, size, size, area.surface())
                .grid(RegionPos.sizeBlocks())
                .addOverlay(MapOverlays.outline(area.minX(), area.minZ(), area.maxX(), area.maxZ(), OUTLINE))
                .addOverlay(MapOverlays.markers(markers));
        // A little of the ground round the area shows, so its outline stands inside the map, not on its edge.
        int margin = Math.max(16, area.radius() / 8);
        map.viewport().fit(area.minX() - margin, area.minZ() - margin, area.maxX() + 1 + margin, area.maxZ() + 1 + margin);
        map.viewport().bound(area.minX(), area.minZ(), area.maxX(), area.maxZ());
        return map;
    }

    /** The camp, and the safehouses by these generators, numbered in this order. */
    static List<MapOverlays.Marker> places(LandingArea area, List<BlockPos> safehouses) {
        List<MapOverlays.Marker> all = new ArrayList<>();
        all.add(new MapOverlays.Marker(area.centerX() + 0.5, area.centerZ() + 0.5, CAMP, Component.translatable("apoc_ark.pod_screen.camp_marker")));
        for (int i = 0; i < safehouses.size(); i++) {
            BlockPos generator = safehouses.get(i);
            all.add(new MapOverlays.Marker(generator.getX() + 0.5, generator.getZ() + 0.5, SAFEHOUSE, Component.translatable("apoc_ark.pod_screen.safehouse", i + 1)));
        }
        return all;
    }
}
