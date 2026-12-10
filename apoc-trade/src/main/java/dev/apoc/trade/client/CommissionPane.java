package dev.apoc.trade.client;

import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TextBlock;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/** A merchant's commissions: the list, the selected one's details, and a button that takes it on or hands it in. */
final class CommissionPane extends ShelfPane {
    @Nullable
    private ResourceLocation selected;

    private ScrollList<CommissionView> list;
    private TextBlock details;
    private UiButton act;

    CommissionPane(ShelfScreen screen) {
        super(screen);
    }

    @Override
    void layout(Rect rest) {
        UiSkin skin = UiSkin.get();
        Halves halves = halves(rest);
        list = add(new ScrollList<CommissionView>(halves.list()))
                .columns(List.of(
                        ScrollList.Column.text(Component.translatable("apoc_trade.commission.column.title"), 1, CommissionView::title),
                        ScrollList.Column.fixed(Component.translatable("apoc_trade.commission.column.state"), 48, UiDraw.Align.RIGHT, CommissionPane::stateText)))
                .emptyText(Component.translatable("apoc_trade.commission.empty"))
                .onSelect(c -> {
                    selected = c.id();
                    updateDetails(c);
                });
        Rect inner = halves.details();
        act = add(new UiButton(inner.bottom(skin.buttonHeight()), Component.translatable("apoc_trade.commission.accept"), b -> {
            if (selected != null) PacketDistributor.sendToServer(new TradePayloads.Commission(screen.getMenu().containerId, selected));
        }));
        Rect text = inner.withoutBottom(skin.buttonHeight() + skin.gap());
        details = add(new TextBlock(text.withoutBottom(12)));
        screen.draw((g, mx, my, pt) -> screen.drawNotice(g, text.bottom(10)));
    }

    /** Where the player stands with it: not taken on, under way, or ready to hand in. */
    private static Component stateText(CommissionView c) {
        if (!c.accepted()) return Component.translatable("apoc_trade.commission.state.new");
        if (c.wanting().isEmpty()) return Component.translatable("apoc_trade.commission.state.ready").withColor(UiSkin.get().colour(UiSkin.POSITIVE));
        return c.goal() > 1 ? Component.literal(c.progress() + " / " + c.goal()) : Component.translatable("apoc_trade.commission.state.active");
    }

    @Override
    void update(ShelfView view) {
        list.rows(view.commissions());
        CommissionView chosen = null;
        for (CommissionView c : view.commissions()) if (chosen == null || c.id().equals(selected)) chosen = c;
        selected = chosen == null ? null : chosen.id();
        list.select(chosen);
        updateDetails(chosen);
    }

    private void updateDetails(@Nullable CommissionView c) {
        List<TextBlock.Line> lines = new ArrayList<>();
        if (c != null) {
            lines.add(TextBlock.Line.of(c.title(), UiSkin.TITLE));
            c.kind().ifPresent(kind -> lines.add(TextBlock.Line.of(kind, UiSkin.MUTED)));
            c.text().ifPresent(text -> lines.add(TextBlock.Line.of(text, UiSkin.BODY)));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.commission.task"), UiSkin.HEADER));
            lines.add(TextBlock.Line.of(c.task(), UiSkin.BODY));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.commission.pays"), UiSkin.HEADER));
            for (ShelfView.RewardLine r : c.rewards()) lines.add(TextBlock.Line.of(UiIcon.item(r.icon()), r.text()));
        }
        details.lines(lines);
        act.setMessage(Component.translatable(c != null && c.accepted() ? "apoc_trade.commission.hand_in" : "apoc_trade.commission.accept"));
        act.enabledUnless(c == null ? Component.translatable("apoc_trade.commission.empty") : c.accepted() ? c.wanting().orElse(null) : null);
    }
}
