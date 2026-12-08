package dev.apoc.map.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Something drawn over the terrain of a {@link TerrainMapWidget}: extraction points, region tiers and miasma, players,
 * a chosen landing point. Overlays draw in the order they were added, clipped to the map, after the terrain and the
 * grid; the first that takes a click keeps it from the map and the overlays after it. {@link MapOverlays} has the
 * common ones.
 */
public interface MapOverlay {
    void render(GuiGraphics g, MapView view, int mouseX, int mouseY, float partialTick);

    /** A click on the map; return true to take it (the map then does not pan or pick). */
    default boolean mouseClicked(MapView view, double mouseX, double mouseY, int button) {
        return false;
    }

    /** Lines to add to the map's tooltip at a screen position, or an empty list. */
    default List<Component> tooltip(MapView view, int mouseX, int mouseY) {
        return List.of();
    }
}
