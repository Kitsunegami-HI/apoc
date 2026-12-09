package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.MapPick;
import dev.apoc.map.client.TerrainMapWidget;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pod screen: the map of the surface round the ark's anchor (apoc-map's widget), centred on it, with the landing
 * area outlined and region borders as a grid. Click a point inside the outline on surveyed ground and launch a standard
 * pod there, or drop by emergency pod anywhere in the area. While the area is still being generated and surveyed, the
 * top of the map says how far that has got. The server checks the choice again; what the client knows is only a guide.
 */
public final class PodScreen extends Screen {
    private static final int OUTLINE = 0xFFE8F4FF, SITE = 0xFFFF5040, SURVEYING = 0xFFFFD040;
    private static final int BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, GAP = 6;

    private final PodPayloads.OpenPodScreen open;
    private final int minX, minZ, maxX, maxZ;
    private @Nullable MapPick picked;
    private Component status;
    private @Nullable Button standard;

    private PodScreen(PodPayloads.OpenPodScreen open) {
        super(Component.translatable("apoc_ark.pod_screen.title"));
        this.open = open;
        LandingArea area = open.area();
        this.minX = area.minX();
        this.minZ = area.minZ();
        this.maxX = area.maxX();
        this.maxZ = area.maxZ();
        this.status = open.standard() ? Component.translatable("apoc_ark.pod_screen.pick") : Component.translatable("apoc_ark.pod_screen.bay_down");
    }

    /** Opens the screen the server asked for. */
    public static void open(PodPayloads.OpenPodScreen open) {
        Minecraft.getInstance().setScreen(new PodScreen(open));
    }

    @Override
    protected void init() {
        int size = Math.max(64, Math.min(width - 32, height - 80));
        int left = (width - size) / 2, top = 24;
        TerrainMapWidget map = new TerrainMapWidget(left, top, size, size, open.area().surface())
                .grid(RegionPos.sizeBlocks())
                .addOverlay(MapOverlays.outline(minX, minZ, maxX, maxZ, OUTLINE))
                .addOverlay(MapOverlays.markers(() -> picked == null ? List.of()
                        : List.of(new MapOverlays.Marker(picked.blockX() + 0.5, picked.blockZ() + 0.5, SITE, Component.translatable("apoc_ark.pod_screen.site")))))
                .onPick(this::pick);
        // A little of the ground round the area shows, so its outline stands inside the map, not on its edge.
        int margin = Math.max(16, open.area().radius() / 8);
        map.viewport().fit(minX - margin, minZ - margin, maxX + 1 + margin, maxZ + 1 + margin);
        map.viewport().bound(minX, minZ, maxX, maxZ);
        addRenderableWidget(map);

        int row = top + size + 22;
        int buttonsLeft = (width - 3 * BUTTON_WIDTH - 2 * GAP) / 2;
        addRenderableWidget(Button.builder(Component.translatable("apoc_ark.pod_screen.emergency"), b -> choose(PodLaunches.EMERGENCY, 0, 0))
                .bounds(buttonsLeft, row, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        standard = addRenderableWidget(Button.builder(Component.translatable("apoc_ark.pod_screen.standard"),
                        b -> { if (picked != null) choose(PodLaunches.STANDARD, picked.blockX(), picked.blockZ()); })
                .bounds(buttonsLeft + BUTTON_WIDTH + GAP, row, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(buttonsLeft + 2 * (BUTTON_WIDTH + GAP), row, BUTTON_WIDTH, BUTTON_HEIGHT).build());
        updateStandard();
    }

    private void pick(MapPick pick) {
        if (!open.standard()) return;
        if (pick.blockX() < minX || pick.blockX() > maxX || pick.blockZ() < minZ || pick.blockZ() > maxZ) {
            picked = null;
            status = Component.translatable("apoc_ark.pod_screen.outside");
            updateStandard();
            return;
        }
        if (!pick.surveyed()) {
            picked = null;
            status = Component.translatable("apoc_ark.pod_screen.not_surveyed");
        } else {
            picked = pick;
            status = Component.translatable("apoc_ark.pod_screen.picked", pick.blockX(), pick.blockZ());
        }
        updateStandard();
    }

    private void updateStandard() {
        if (standard != null) standard.active = open.standard() && picked != null;
    }

    private void choose(ResourceLocation kind, int x, int z) {
        PacketDistributor.sendToServer(new PodPayloads.PodChoice(open.pod(), kind, x, z));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int size = Math.max(64, Math.min(width - 32, height - 80));
        if (open.surveying() >= 0) {
            Component surveying = Component.translatable("apoc_ark.pod_screen.surveying", open.surveying());
            g.drawString(font, surveying, (width + size) / 2 - font.width(surveying), 13, SURVEYING);
        }
        g.drawCenteredString(font, status, width / 2, 24 + size + 7, 0xC0C0C0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
