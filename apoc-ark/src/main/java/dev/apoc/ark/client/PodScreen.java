package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.MapPick;
import dev.apoc.map.client.TerrainMapWidget;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pod screen: the map of the surface round the ark's anchor (apoc-map's widget), centred on it, with the landing
 * area outlined, the camp marked and region borders as a grid. Below it is a button for each destination: the camp,
 * free; and the point picked by clicking inside the outline on surveyed ground, for one drop pod, so with none nothing
 * can be picked. Beside it is one for each safehouse under the ark, free, marked on the map by the same number. While the area is still being generated and surveyed, the top
 * of the map says how far that has got. The server checks the choice again; what the client knows is only a guide.
 */
public final class PodScreen extends Screen {
    private static final int OUTLINE = 0xFFE8F4FF, CAMP = 0xFF60D060, SAFEHOUSE = 0xFF60B0FF, SITE = 0xFFFF5040, SURVEYING = 0xFFFFD040;
    private static final int BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, GAP = 6;
    /** The buttons under the map: the camp, the point picked, and cancel. */
    private static final int BUTTONS = 3;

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
        this.status = !open.standard() ? Component.translatable("apoc_ark.pod_screen.bay_down")
                : dropPods() > 0 ? Component.translatable("apoc_ark.pod_screen.pick", dropPods())
                : Component.translatable("apoc_ark.pod_screen.no_drop_pod");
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
                .addOverlay(MapOverlays.markers(this::markers))
                .onPick(this::pick);
        // A little of the ground round the area shows, so its outline stands inside the map, not on its edge.
        int margin = Math.max(16, open.area().radius() / 8);
        map.viewport().fit(minX - margin, minZ - margin, maxX + 1 + margin, maxZ + 1 + margin);
        map.viewport().bound(minX, minZ, maxX, maxZ);
        addRenderableWidget(map);

        int row = top + size + 22;
        button(0, row, Component.translatable("apoc_ark.pod_screen.camp"), () -> choose(PodLaunches.CAMP, BlockPos.ZERO));
        standard = button(1, row, Component.translatable("apoc_ark.pod_screen.standard"),
                () -> { if (picked != null) choose(PodLaunches.STANDARD, new BlockPos(picked.blockX(), 0, picked.blockZ())); });
        button(2, row, Component.translatable("gui.cancel"), this::onClose);
        updateStandard();

        // Beside the map, as many as there is room for: the nearest the camp come first.
        int beside = Math.min(BUTTON_WIDTH, left - 2 * GAP);
        for (int i = 0; i < Math.min(open.safehouses().size(), size / (BUTTON_HEIGHT + GAP)); i++) {
            BlockPos generator = open.safehouses().get(i);
            addRenderableWidget(Button.builder(Component.translatable("apoc_ark.pod_screen.safehouse", i + 1), b -> choose(PodLaunches.SAFEHOUSE, generator))
                    .bounds(left - GAP - beside, top + i * (BUTTON_HEIGHT + GAP), beside, BUTTON_HEIGHT).build());
        }
    }

    /** Adds the {@code index}th of the {@value #BUTTONS} buttons under the map. */
    private Button button(int index, int y, Component label, Runnable onPress) {
        int left = (width - BUTTONS * BUTTON_WIDTH - (BUTTONS - 1) * GAP) / 2;
        return addRenderableWidget(Button.builder(label, b -> onPress.run())
                .bounds(left + index * (BUTTON_WIDTH + GAP), y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private List<MapOverlays.Marker> markers() {
        List<MapOverlays.Marker> all = new ArrayList<>();
        all.add(new MapOverlays.Marker(open.area().centerX() + 0.5, open.area().centerZ() + 0.5, CAMP, Component.translatable("apoc_ark.pod_screen.camp_marker")));
        for (int i = 0; i < open.safehouses().size(); i++) {
            BlockPos generator = open.safehouses().get(i);
            all.add(new MapOverlays.Marker(generator.getX() + 0.5, generator.getZ() + 0.5, SAFEHOUSE,
                    Component.translatable("apoc_ark.pod_screen.safehouse", i + 1)));
        }
        if (picked != null) all.add(new MapOverlays.Marker(picked.blockX() + 0.5, picked.blockZ() + 0.5, SITE, Component.translatable("apoc_ark.pod_screen.site")));
        return all;
    }

    /** How many drop pods the player carries. */
    private static int dropPods() {
        return PodLaunches.dropPods(Minecraft.getInstance().player);
    }

    private void pick(MapPick pick) {
        if (!open.standard() || dropPods() == 0) return;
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
            status = Component.translatable("apoc_ark.pod_screen.picked", pick.blockX(), pick.blockZ(), dropPods());
        }
        updateStandard();
    }

    private void updateStandard() {
        if (standard != null) standard.active = picked != null;
    }

    private void choose(ResourceLocation kind, BlockPos target) {
        PacketDistributor.sendToServer(new PodPayloads.PodChoice(open.pod(), kind, target));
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
