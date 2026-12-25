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
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/** A merchant's commissions: the list, the selected one's details, a button that takes it on or hands it in, and one that gives it up. */
final class CommissionPane extends ShelfPane {
    @Nullable
    private ResourceLocation selected;

    private ScrollList<CommissionView> list;
    private TextBlock details;
    private UiButton act, giveUp;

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
        Rect buttons = inner.bottom(skin.buttonHeight());
        int narrow = (buttons.width() - skin.gap()) / 3;
        // As wide with one of them as with both: what gives up is never where what takes on was.
        act = add(new UiButton(buttons.withoutRight(narrow + skin.gap()), Component.translatable("apoc_trade.commission.accept"), b -> send(false)));
        giveUp = add(new UiButton(buttons.right(narrow), Component.translatable("apoc_trade.commission.give_up"), b -> send(true)));
        Rect text = inner.withoutBottom(skin.buttonHeight() + skin.gap());
        details = add(new TextBlock(text.withoutBottom(12)));
        screen.draw((g, mx, my, pt) -> screen.drawNotice(g, text.bottom(10)));
    }

    private void send(boolean giveUp) {
        if (selected != null) PacketDistributor.sendToServer(new TradePayloads.Commission(screen.getMenu().containerId, selected, giveUp));
    }

    /** Where the player stands with it: not taken on, how far (of its one goal, or how many of its goals), or ready to hand in. */
    private static Component stateText(CommissionView c) {
        if (!c.accepted()) return Component.translatable("apoc_trade.commission.state.new");
        if (c.ready()) return Component.translatable("apoc_trade.commission.state.ready").withColor(UiSkin.get().colour(UiSkin.POSITIVE));
        List<CommissionView.Step> steps = c.steps();
        if (steps.size() > 1) return Component.literal(steps.stream().filter(CommissionView.Step::given).count() + " / " + steps.size());
        return steps.getFirst().count() > 1 ? Component.literal(steps.getFirst().done() + " / " + steps.getFirst().count())
                : Component.translatable("apoc_trade.commission.state.active");
    }

    /** {@code text} in one colour, its line's: TaCZ colours the names of some of its guns. */
    private static Component plain(Component text) {
        return Component.literal(String.valueOf(ChatFormatting.stripFormatting(text.getString())));
    }

    /** One thing to do, and how far it is; ticked once it is settled, not while it is still on them. */
    static Component stepText(CommissionView.Step step) {
        Component text = plain(step.text());
        if (step.count() > 1 && !step.given()) text = Component.translatable("apoc_trade.commission.step.far", text, step.done(), step.count());
        return Component.translatable(step.given() ? "apoc_trade.commission.step.done" : "apoc_trade.commission.step.open", text);
    }

    static String stepColour(CommissionView.Step step) {
        return step.finished() ? UiSkin.POSITIVE : step.now() ? UiSkin.BODY : UiSkin.MUTED;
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
            c.where().ifPresent(where -> lines.add(TextBlock.Line.of(where, UiSkin.BODY)));
            for (CommissionView.Step step : c.steps()) {
                // Of one not taken on, how far it is is nobody's business yet.
                lines.add(c.accepted() ? TextBlock.Line.of(stepText(step), stepColour(step))
                        : TextBlock.Line.of(Component.translatable("apoc_trade.commission.step.open", plain(step.text())), UiSkin.BODY));
            }
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.commission.pays"), UiSkin.HEADER));
            for (ShelfView.RewardLine r : c.rewards()) lines.add(TextBlock.Line.of(UiIcon.item(r.icon()), r.text()));
        }
        details.lines(lines);
        act.setMessage(Component.translatable(c != null && c.accepted() ? "apoc_trade.commission.hand_in" : "apoc_trade.commission.accept"));
        act.enabledUnless(c == null ? Component.translatable("apoc_trade.commission.empty") : c.accepted() ? c.wanting().orElse(null) : null);
        giveUp.visible = c != null && c.accepted();
    }
}
