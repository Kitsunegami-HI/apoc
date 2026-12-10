package dev.apoc.ark.client;

import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.landing.PodPayloads;
import dev.apoc.map.client.MapOverlays;
import dev.apoc.map.client.MapPick;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.ProgressBar;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pod screen: the map of the surface round the ark's anchor ({@link LandingMap}), and a button to drop to the point
 * picked by clicking inside the outline on surveyed ground, for one drop pod, so with none nothing can be picked. While
 * the area is still being generated and surveyed, it says how far that has got. The server checks the choice again;
 * what the client knows is only a guide.
 */
public final class PodScreen extends UiScreen {
    private static final int SITE = 0xFFFF5040;

    private final PodPayloads.OpenPodScreen open;
    private @Nullable MapPick picked;
    private Component status;
    private @Nullable TextBlock text;
    private @Nullable UiButton drop;

    private PodScreen(PodPayloads.OpenPodScreen open) {
        super(Component.translatable("apoc_ark.pod_screen.title"));
        this.open = open;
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
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(LandingMap.panel(width, height, title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        addRenderableWidget(LandingMap.map(panel, open.area(), this::markers).onPick(this::pick));

        Rect beside = LandingMap.beside(panel);
        Rect button = beside.bottom(skin.buttonHeight());
        drop = addRenderableWidget(new UiButton(button, Component.translatable("apoc_ark.pod_screen.standard"), b -> drop()));
        Rect rest = beside.withoutBottom(button.height() + skin.gap());
        if (open.surveying() >= 0) {
            Rect bar = rest.top(skin.metric(UiSkin.PROGRESS_HEIGHT));
            addRenderableWidget(new ProgressBar(bar).value(open.surveying() / 100.0));
            rest = rest.withoutTop(bar.height() + skin.gap());
        }
        text = addRenderableWidget(new TextBlock(rest));
        show();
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
        LandingArea area = open.area();
        picked = null;
        if (!area.contains(pick.blockX(), pick.blockZ())) status = Component.translatable("apoc_ark.pod_screen.outside");
        else if (!pick.surveyed()) status = Component.translatable("apoc_ark.pod_screen.not_surveyed");
        else {
            picked = pick;
            status = Component.translatable("apoc_ark.pod_screen.picked", pick.blockX(), pick.blockZ(), dropPods());
        }
        show();
    }

    /** Shows how things stand beside the map, and on the button. */
    private void show() {
        List<TextBlock.Line> lines = new ArrayList<>();
        if (open.surveying() >= 0) {
            lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.pod_screen.surveying", open.surveying()), UiSkin.WARNING));
            lines.add(TextBlock.Line.gap());
        }
        lines.add(TextBlock.Line.of(status));
        if (text != null) text.lines(lines);
        if (drop != null) drop.enabledUnless(picked != null ? null : status);
    }

    private void drop() {
        if (picked == null) return;
        PacketDistributor.sendToServer(new PodPayloads.PodChoice(open.pod(), PodLaunches.STANDARD, new BlockPos(picked.blockX(), 0, picked.blockZ())));
        onClose();
    }
}
