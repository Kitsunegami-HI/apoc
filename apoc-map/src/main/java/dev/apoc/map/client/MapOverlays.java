package dev.apoc.map.client;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** The common {@link MapOverlay}s: tinted grid cells, markers, an outlined area, the player. */
public final class MapOverlays {
    private MapOverlays() {}

    /** A colour for one cell of a square grid: ARGB, or 0 to leave it alone. */
    @FunctionalInterface
    public interface CellColour {
        int argb(int cellX, int cellZ);
    }

    /**
     * Tints the cells of a grid of {@code cellBlocks} blocks counted from 0,0, such as regions by tier or miasma. The
     * function is asked only for visible cells, every frame; cache in it if it is slow.
     */
    public static MapOverlay cells(int cellBlocks, CellColour colour) {
        if (cellBlocks <= 0) throw new IllegalArgumentException("cell size " + cellBlocks);
        return (g, view, mouseX, mouseY, partialTick) -> {
            int fromX = Math.floorDiv((int) Math.floor(view.minVisibleX()), cellBlocks), toX = Math.floorDiv((int) Math.floor(view.maxVisibleX()), cellBlocks);
            int fromZ = Math.floorDiv((int) Math.floor(view.minVisibleZ()), cellBlocks), toZ = Math.floorDiv((int) Math.floor(view.maxVisibleZ()), cellBlocks);
            if ((long) (toX - fromX + 1) * (toZ - fromZ + 1) > 4096) return;
            for (int cz = fromZ; cz <= toZ; cz++) {
                for (int cx = fromX; cx <= toX; cx++) {
                    int argb = colour.argb(cx, cz);
                    if (argb == 0) continue;
                    g.fill((int) Math.round(view.toScreenX((double) cx * cellBlocks)), (int) Math.round(view.toScreenY((double) cz * cellBlocks)),
                            (int) Math.round(view.toScreenX((double) (cx + 1) * cellBlocks)), (int) Math.round(view.toScreenY((double) (cz + 1) * cellBlocks)), argb);
                }
            }
        };
    }

    /** One point of interest; the label shows beside it and in the tooltip. */
    public record Marker(double x, double z, int argb, @Nullable Component label) {}

    public static MapOverlay marker(double x, double z, int argb, @Nullable Component label) {
        Marker m = new Marker(x, z, argb, label);
        return markers(() -> List.of(m));
    }

    /** Markers that may change: the supplier is asked every frame. */
    public static MapOverlay markers(Supplier<? extends Collection<Marker>> markers) {
        return new MapOverlay() {
            @Override
            public void render(GuiGraphics g, MapView view, int mouseX, int mouseY, float partialTick) {
                Font font = Minecraft.getInstance().font;
                for (Marker m : markers.get()) {
                    int sx = (int) Math.round(view.toScreenX(m.x())), sy = (int) Math.round(view.toScreenY(m.z()));
                    diamond(g, sx, sy, 3, 0xFF000000);
                    diamond(g, sx, sy, 2, m.argb() | 0xFF000000);
                    if (m.label() != null && view.blocksPerPixel() <= 4) g.drawString(font, m.label(), sx + 5, sy - 4, 0xFFFFFFFF, true);
                }
            }

            @Override
            public List<Component> tooltip(MapView view, int mouseX, int mouseY) {
                for (Marker m : markers.get()) {
                    if (m.label() != null && Math.abs(view.toScreenX(m.x()) - mouseX) <= 3 && Math.abs(view.toScreenY(m.z()) - mouseY) <= 3) {
                        return List.of(m.label());
                    }
                }
                return List.of();
            }
        };
    }

    /** The outline of an area of blocks (corners included), such as the region a landing must stay in. */
    public static MapOverlay outline(double minX, double minZ, double maxX, double maxZ, int argb) {
        return (g, view, mouseX, mouseY, partialTick) -> {
            int x0 = (int) Math.round(view.toScreenX(Math.min(minX, maxX))), x1 = (int) Math.round(view.toScreenX(Math.max(minX, maxX) + 1));
            int y0 = (int) Math.round(view.toScreenY(Math.min(minZ, maxZ))), y1 = (int) Math.round(view.toScreenY(Math.max(minZ, maxZ) + 1));
            g.renderOutline(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0), argb);
        };
    }

    /** This client's player, when in the map's dimension: a dot and the way they face. */
    public static MapOverlay localPlayer() {
        return (g, view, mouseX, mouseY, partialTick) -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null || !player.level().dimension().equals(view.dimension())) return;
            double x = Mth.lerp(partialTick, player.xo, player.getX()), z = Mth.lerp(partialTick, player.zo, player.getZ());
            int sx = (int) Math.round(view.toScreenX(x)), sy = (int) Math.round(view.toScreenY(z));
            float yaw = player.getViewYRot(partialTick) * Mth.DEG_TO_RAD;
            // Minecraft's yaw 0 faces south (+z), 90 faces west (−x).
            double fx = -Math.sin(yaw), fz = Math.cos(yaw);
            for (int i = 3; i <= 7; i++) {
                int px = sx + (int) Math.round(fx * i), py = sy + (int) Math.round(fz * i);
                g.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFFFFF);
            }
            g.fill(sx - 3, sy - 3, sx + 3, sy + 3, 0xFF000000);
            g.fill(sx - 2, sy - 2, sx + 2, sy + 2, 0xFFFFFFFF);
        };
    }

    private static void diamond(GuiGraphics g, int x, int y, int r, int argb) {
        for (int i = -r; i <= r; i++) {
            int w = r - Math.abs(i);
            g.fill(x - w, y + i, x + w + 1, y + i + 1, argb);
        }
    }
}
