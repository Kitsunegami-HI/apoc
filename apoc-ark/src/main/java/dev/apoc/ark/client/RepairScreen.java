package dev.apoc.ark.client;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.ship.HullPayloads.Contributor;
import dev.apoc.ark.ship.HullPayloads.RepairAction;
import dev.apoc.ark.ship.HullPayloads.RepairView;
import dev.apoc.ark.ship.HullPayloads.Row;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.ProgressBar;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The repair station's screen (apoc-ui). Left, the ark's modules: each one's condition as a bar, whether it is whole,
 * damaged or out of action and what that takes away, and a button to repair it once for its price. Right, the board of
 * who has repaired most, and what the player has. Every button asks the server, which checks again and answers with how
 * things stand.
 */
public final class RepairScreen extends UiScreen {
    private static final int WIDTH = 420, HEIGHT = 250;
    private static final int GREEN = 0xFF5FB86A, AMBER = 0xFFE0A030, RED = 0xFFD9443A;

    private RepairView view;

    private RepairScreen(RepairView view) {
        super(Component.translatable("block.apoc_ark.repair_station"));
        this.view = view;
    }

    /** Opens the screen the server sent, or brings the open one up to date. */
    public static void open(RepairView view) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RepairScreen open && open.view.station().equals(view.station())) {
            open.view = view;
            open.rebuildWidgets();
        } else if (!view.reply()) {
            mc.setScreen(new RepairScreen(view));
        }
    }

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width - 16, WIDTH), Math.min(height - 16, HEIGHT)), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect body = panel.content();
        int gap = skin.gap(), button = skin.buttonHeight();
        Rect left = body.left(body.width() * 3 / 5);
        Rect right = body.withoutLeft(left.width() + gap);

        // ---- The modules, one block each.
        List<Row> rows = view.rows();
        int each = rows.isEmpty() ? 0 : (left.height() + gap) / rows.size() - gap;
        for (int i = 0; i < rows.size(); i++) module(new Rect(left.x(), left.y() + i * (each + gap), left.width(), each), rows.get(i), gap, button);

        // ---- The board.
        int line = font.lineHeight + 1;
        Rect mine = right.bottom(line);
        addRenderableWidget(new TextBlock(right.top(line))).lines(List.of(TextBlock.Line.of(Component.translatable("apoc_ark.repair_screen.board"),
                UiSkin.HEADER)));
        List<ScrollList.Column<Contributor>> columns = new ArrayList<>();
        columns.add(ScrollList.Column.text(Component.empty(), 3, c -> Component.literal(c.name())));
        columns.add(ScrollList.Column.fixed(Component.empty(), 36, UiDraw.Align.RIGHT, c -> Component.literal(Integer.toString(c.points()))));
        addRenderableWidget(new ScrollList<Contributor>(right.withoutTop(line + gap).withoutBottom(line + gap)).columns(columns).header(false)
                .emptyText(Component.translatable("apoc_ark.repair_screen.board_empty")).rows(view.board()));
        addRenderableWidget(new TextBlock(mine)).lines(List.of(TextBlock.Line.of(Component.translatable("apoc_ark.repair_screen.mine", view.mine()),
                UiSkin.MUTED)));
    }

    private void module(Rect where, Row row, int gap, int button) {
        HullModule module = HullModule.byName(row.module()).orElse(null);
        Component name = module == null ? Component.literal(row.module()) : module.displayName();
        HullModules.State state = HullModules.state(row.condition(), new ArkConfig.Modules(view.damagedBelow(), view.disabledBelow()));
        String colour = switch (state) {
            case INTACT -> UiSkin.POSITIVE;
            case DAMAGED -> UiSkin.WARNING;
            case DOWN -> UiSkin.NEGATIVE;
        };
        int line = font.lineHeight + 1;
        List<TextBlock.Line> lines = new ArrayList<>();
        lines.add(TextBlock.Line.of(Component.translatable("apoc_ark.repair_screen.module", name, state.describe()), colour));
        if (module != null) {
            lines.add(TextBlock.Line.of(state == HullModules.State.DOWN
                    ? Component.translatable("apoc_ark.repair_screen.down", module.whenDown())
                    : Component.translatable("apoc_ark.repair_screen.if_down", view.disabledBelow(), module.whenDown()), UiSkin.MUTED));
        }
        // The bar and the button at the bottom of the block, the words above them in whatever room is left.
        Rect controls = where.bottom(Math.min(where.height(), button));
        addRenderableWidget(new TextBlock(where.withoutBottom(controls.height() + 2))).lines(lines);
        int barWidth = Math.min(100, controls.width() / 3);
        addRenderableWidget(new ProgressBar(controls.left(barWidth).middle(Math.min(controls.height(), line + 1))))
                .value(row.condition() / (double) HullModules.FULL)
                .colour(state == HullModules.State.INTACT ? GREEN : state == HullModules.State.DAMAGED ? AMBER : RED)
                .label(Component.literal(row.condition() + "%"));
        Rect press = controls.withoutLeft(barWidth + gap);
        Component label = row.condition() >= HullModules.FULL ? Component.translatable("apoc_ark.repair_screen.whole")
                : row.step() > 0 ? Component.translatable("apoc_ark.repair_screen.repair", row.step(), row.cost())
                : Component.translatable("apoc_ark.repair_screen.repair_none");
        addRenderableWidget(new UiButton(press, label, b -> PacketDistributor.sendToServer(new RepairAction(view.station(), row.module()))))
                .enabledUnless(refusal(row, name));
    }

    private static @Nullable Component refusal(Row row, Component name) {
        if (row.condition() >= HullModules.FULL) return Component.translatable("apoc_ark.repair.whole", name);
        if (row.step() <= 0) return Component.translatable("apoc_ark.repair.cannot", name);
        if (!row.canPay()) return Component.translatable("apoc_ark.repair.cannot_pay", row.cost());
        return null;
    }
}
