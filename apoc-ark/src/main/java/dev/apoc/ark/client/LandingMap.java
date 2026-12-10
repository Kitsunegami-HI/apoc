package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.TerrainMapWidget;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * What the pod screen and the ferry screen share: a panel with a map on the left, and room beside it. The map is of the
 * surface round the ark's anchor, the landing area outlined, region borders as a grid, the camp and the safehouses
 * marked.
 */
final class LandingMap {
    private static final int OUTLINE = 0xFFE8F4FF, CAMP = 0xFF60D060, SAFEHOUSE = 0xFF60B0FF;
    /** The panel at its largest, and how wide what is beside the map must be. */
    private static final int WIDTH = 420, HEIGHT = 270, BESIDE = 118;

    private LandingMap() {}

    /** The panel of a screen that size. */
    static Panel panel(int width, int height, Component title) {
        return new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title);
    }

    /** How big the map in {@code panel} is. */
    private static int size(Panel panel) {
        Rect body = panel.content();
        return Math.min(body.height(), body.width() - UiSkin.get().gap() - BESIDE);
    }

    static TerrainMapWidget map(Panel panel, LandingArea area, Supplier<List<MapOverlays.Marker>> markers) {
        Rect body = panel.content();
        int size = size(panel);
        TerrainMapWidget map = new TerrainMapWidget(body.x(), body.y(), size, size, area.surface())
                .grid(RegionPos.sizeBlocks())
                .addOverlay(MapOverlays.outline(area.minX(), area.minZ(), area.maxX(), area.maxZ(), OUTLINE))
                .addOverlay(MapOverlays.markers(markers));
        // A little of the ground round the area shows, so its outline stands inside the map, not on its edge.
        int margin = Math.max(16, area.radius() / 8);
        map.viewport().fit(area.minX() - margin, area.minZ() - margin, area.maxX() + 1 + margin, area.maxZ() + 1 + margin);
        map.viewport().bound(area.minX(), area.minZ(), area.maxX(), area.maxZ());
        return map;
    }

    /** The room beside the map in {@code panel}. */
    static Rect beside(Panel panel) {
        return panel.content().withoutLeft(size(panel) + UiSkin.get().gap());
    }

    /** The camp, and the safehouses by these generators, numbered in this order. */
    static List<MapOverlays.Marker> places(LandingArea area, List<BlockPos> safehouses) {
        List<MapOverlays.Marker> all = new ArrayList<>();
        all.add(new MapOverlays.Marker(area.centerX() + 0.5, area.centerZ() + 0.5, CAMP, camp()));
        for (int i = 0; i < safehouses.size(); i++) {
            BlockPos generator = safehouses.get(i);
            all.add(new MapOverlays.Marker(generator.getX() + 0.5, generator.getZ() + 0.5, SAFEHOUSE, safehouse(i)));
        }
        return all;
    }

    static Component camp() {
        return Component.translatable("apoc_ark.pod_screen.camp_marker");
    }

    /** What the {@code index}th safehouse is called. */
    static Component safehouse(int index) {
        return Component.translatable("apoc_ark.pod_screen.safehouse", index + 1);
    }
}
