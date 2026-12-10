package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.MapPick;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pod screen: the map of the surface round the ark's anchor ({@link LandingMap}), and a button to drop to the point
 * picked by clicking inside the outline on surveyed ground, for one drop pod, so with none nothing can be picked. While
 * the area is still being generated and surveyed, the top of the map says how far that has got. The server checks the
 * choice again; what the client knows is only a guide.
 */
public final class PodScreen extends Screen {
    private static final int SITE = 0xFFFF5040, SURVEYING = 0xFFFFD040;
    private static final int BUTTON_WIDTH = 110, BUTTON_HEIGHT = 20, GAP = 6;
    /** The buttons under the map: the point picked, and cancel. */
    private static final int BUTTONS = 2;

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
        addRenderableWidget(LandingMap.widget(open.area(), width, height, this::markers).onPick(this::pick));
        int row = LandingMap.TOP + LandingMap.size(width, height) + 22;
        standard = button(0, row, Component.translatable("apoc_ark.pod_screen.standard"), this::drop);
        button(1, row, Component.translatable("gui.cancel"), this::onClose);
        updateStandard();
    }

    /** Adds the {@code index}th of the {@value #BUTTONS} buttons under the map. */
    private Button button(int index, int y, Component label, Runnable onPress) {
        int left = (width - BUTTONS * BUTTON_WIDTH - (BUTTONS - 1) * GAP) / 2;
        return addRenderableWidget(Button.builder(label, b -> onPress.run())
                .bounds(left + index * (BUTTON_WIDTH + GAP), y, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private List<MapOverlays.Marker> markers() {
        List<MapOverlays.Marker> all = LandingMap.places(open.area(), open.safehouses());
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

    private void drop() {
        if (picked == null) return;
        PacketDistributor.sendToServer(new PodPayloads.PodChoice(open.pod(), PodLaunches.STANDARD, new BlockPos(picked.blockX(), 0, picked.blockZ())));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int size = LandingMap.size(width, height);
        if (open.surveying() >= 0) {
            Component surveying = Component.translatable("apoc_ark.pod_screen.surveying", open.surveying());
            g.drawString(font, surveying, (width + size) / 2 - font.width(surveying), 13, SURVEYING);
        }
        g.drawCenteredString(font, status, width / 2, LandingMap.TOP + size + 7, 0xC0C0C0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
