package dev.apoc.trade.client;

import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.research.ResearchView;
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

/** What a merchant's faction researches: the list, the selected one's details, and a button that begins it. */
final class ResearchPane extends ShelfPane {
    @Nullable
    private ResourceLocation selected;

    private ScrollList<ResearchView> list;
    private TextBlock details;
    private UiButton begin;
    /** The time to go that the details say. */
    @Nullable
    private Component shownLeft;

    ResearchPane(ShelfScreen screen) {
        super(screen);
    }

    @Override
    void layout(Rect rest) {
        UiSkin skin = UiSkin.get();
        Halves halves = halves(rest);
        list = add(new ScrollList<ResearchView>(halves.list()))
                .columns(List.of(
                        ScrollList.Column.text(Component.translatable("apoc_trade.research.column.title"), 1, ResearchView::title),
                        ScrollList.Column.fixed(Component.translatable("apoc_trade.research.column.state"), 64, UiDraw.Align.RIGHT, this::stateText)))
                .dimmed(ResearchView::done)
                .onSelect(r -> {
                    selected = r.id();
                    updateDetails(r);
                });
        Rect inner = halves.details();
        begin = add(new UiButton(inner.bottom(skin.buttonHeight()), Component.translatable("apoc_trade.research.begin"), b -> {
            if (selected != null) PacketDistributor.sendToServer(new TradePayloads.Research(screen.getMenu().containerId, selected));
        }));
        Rect text = inner.withoutBottom(skin.buttonHeight() + skin.gap());
        details = add(new TextBlock(text.withoutBottom(12)));
        screen.draw((g, mx, my, pt) -> screen.drawNotice(g, text.bottom(10)));
    }

    /** Where it stands: how long to go, done, or open to begin. */
    private Component stateText(ResearchView r) {
        if (r.done()) return Component.translatable("apoc_trade.research.state.done");
        if (r.doneAt().isPresent()) return left(r.doneAt().get());
        return r.wanting().isPresent() ? Component.empty()
                : Component.translatable("apoc_trade.research.state.open").withColor(UiSkin.get().colour(UiSkin.POSITIVE));
    }

    private Component left(long doneAt) {
        return TradeScreen.duration(doneAt - screen.getMenu().serverNow());
    }

    @Override
    void update(ShelfView view) {
        list.rows(view.research());
        ResearchView chosen = null;
        for (ResearchView r : view.research()) if (chosen == null || r.id().equals(selected)) chosen = r;
        selected = chosen == null ? null : chosen.id();
        list.select(chosen);
        updateDetails(chosen);
    }

    @Override
    void tick() {
        // The time to go, when it reads differently: new details start from the top.
        ResearchView r = list.selected();
        if (r != null && r.doneAt().isPresent() && !left(r.doneAt().get()).equals(shownLeft)) updateDetails(r);
    }

    private void updateDetails(@Nullable ResearchView r) {
        List<TextBlock.Line> lines = new ArrayList<>();
        begin.active = false;
        shownLeft = r == null ? null : r.doneAt().map(this::left).orElse(null);
        if (r != null) {
            lines.add(TextBlock.Line.of(r.title(), UiSkin.TITLE));
            boolean idle = !r.done() && r.doneAt().isEmpty();
            Component state = r.done() ? Component.translatable("apoc_trade.research.state.done")
                    : shownLeft != null ? Component.translatable("apoc_trade.research.left", shownLeft) : null;
            if (state != null) lines.add(TextBlock.Line.of(state, UiSkin.POSITIVE));
            else r.wanting().ifPresent(w -> lines.add(TextBlock.Line.of(w, UiSkin.NEGATIVE)));
            r.text().ifPresent(text -> lines.add(TextBlock.Line.of(text, UiSkin.BODY)));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.research.gives"), UiSkin.HEADER));
            for (ShelfView.RewardLine g : r.gives()) lines.add(TextBlock.Line.of(UiIcon.item(g.icon()), g.text()));
            if (idle) {
                lines.add(TextBlock.Line.gap());
                lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.shelf.costs"), UiSkin.HEADER));
                for (ShelfView.CostLine c : r.costs()) lines.add(costLine(c, 1));
                lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.research.takes", TradeScreen.duration(r.minutes() * 60_000L)), UiSkin.BODY));
            }
            begin.enabledUnless(idle ? r.wanting().orElse(null) : state);
        }
        details.lines(lines);
    }
}
