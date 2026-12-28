package dev.apoc.instance.client;

import dev.apoc.instance.Doors;
import dev.apoc.instance.Doors.Way;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The screen at a way into an instance ({@link Doors}): on the left where to come in, the gate and the deploy points, those
 * that are not on dimmed; on the right who is in it, and the button that closes it for good.
 */
public final class DoorScreen extends UiScreen {
    private static final int WIDTH = 320, HEIGHT = 190;

    private final Doors.Screen door;
    private Way chosen;
    private UiButton go;

    private DoorScreen(Doors.Screen door) {
        super(door.name());
        this.door = door;
        chosen = door.ways().getFirst();
    }

    /** Opens the screen the server asked for. */
    public static void open(Doors.Screen door) {
        Minecraft.getInstance().setScreen(new DoorScreen(door));
    }

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        Rect ways = body.left((body.width() - skin.gap()) * 3 / 5), about = body.withoutLeft(ways.width() + skin.gap());

        go = addRenderableWidget(new UiButton(ways.bottom(skin.buttonHeight()), Component.translatable("apoc_instance.door.go"), b -> choose(Optional.of(chosen.at()))));
        select(chosen);
        addRenderableWidget(new ScrollList<Way>(ways.withoutBottom(skin.buttonHeight() + skin.gap()))
                .columns(List.of(
                        ScrollList.Column.text(Component.empty(), 3, Way::name),
                        ScrollList.Column.text(Component.empty(), 2, UiDraw.Align.RIGHT, Way::state)))
                .header(false)
                .dimmed(way -> !way.open())
                .rows(door.ways())
                .select(chosen)
                .onSelect(this::select)
                .onActivate(way -> {
                    if (way.open()) choose(Optional.of(way.at()));
                }));

        addRenderableWidget(new UiButton(about.bottom(skin.buttonHeight()), Component.translatable("apoc_instance.door.close"), b -> choose(Optional.empty())));
        addRenderableWidget(new TextBlock(about.withoutBottom(skin.buttonHeight() + skin.gap()))).lines(about());
    }

    private List<TextBlock.Line> about() {
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_instance.door.inside", door.inside().size(), door.most()), UiSkin.HEADER));
        if (door.inside().isEmpty()) lines.add(TextBlock.Line.of(Component.translatable("apoc_instance.door.empty", door.left())));
        door.inside().forEach(who -> lines.add(TextBlock.Line.of(who)));
        lines.add(TextBlock.Line.gap());
        lines.add(TextBlock.Line.of(Component.translatable("apoc_instance.door.close_hint"), UiSkin.MUTED));
        return lines;
    }

    private void select(Way way) {
        chosen = way;
        go.enabledUnless(way.open() ? null : Component.translatable("apoc_instance.door.off_hint"));
    }

    private void choose(Optional<String> at) {
        PacketDistributor.sendToServer(new Doors.Choice(door.instance(), at));
        onClose();
    }
}
