package dev.apoc.trade.client;

import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * A shelf's screen, or a merchant's: the offers, all and by category ({@link OfferPane}), and a merchant's
 * {@linkplain CommissionPane commissions}, {@linkplain ResearchPane research} and {@linkplain BuybackPane what it buys}
 * and {@linkplain ServicePane what it does for money}, each in a tab. The balance counts at the top.
 */
public final class ShelfScreen extends TradeScreen<ShelfMenu, ShelfView> {
    /** @param category of the offers, for {@link #offers}; null for all */
    private record Tab(Component name, ShelfPane pane, @Nullable String category) {}

    private final OfferPane offers = new OfferPane(this);
    private final CommissionPane commissions = new CommissionPane(this);
    private final ResearchPane research = new ResearchPane(this);
    private final BuybackPane buyback = new BuybackPane(this);
    private final ServicePane services = new ServicePane(this);
    private ShelfPane pane = offers;
    /** What the current layout shows. */
    private List<Tab> tabs = List.of();
    @Nullable
    private ShelfPane laidOut;

    public ShelfScreen(ShelfMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public UiSkin skin() {
        return UiSkin.of(menu.view().style().orElse(null));
    }

    @Override
    protected long balanceOf(ShelfView view) {
        return view.balance();
    }

    @Override
    protected Component titleOf(ShelfView view) {
        return view.title();
    }

    @Override
    protected Rect panelRect() {
        return Rect.centred(width, height, Math.min(width - 16, 420), Math.min(height - 16, 300));
    }

    static Component categoryName(String key) {
        return Component.translatableWithFallback("apoc_trade.category." + key, key);
    }

    private List<Tab> tabs(ShelfView view) {
        List<Tab> out = new ArrayList<>();
        out.add(new Tab(Component.translatable("apoc_trade.shelf.all"), offers, null));
        view.offers().stream().flatMap(o -> o.category().stream()).distinct().forEach(c -> out.add(new Tab(categoryName(c), offers, c)));
        if (view.trust().isPresent()) out.add(new Tab(Component.translatable("apoc_trade.commission.tab"), commissions, null));
        if (!view.research().isEmpty()) out.add(new Tab(Component.translatable("apoc_trade.research.tab"), research, null));
        if (view.buyback().isPresent()) out.add(new Tab(Component.translatable("apoc_trade.buyback.tab"), buyback, null));
        if (view.services().isPresent()) out.add(new Tab(Component.translatable("apoc_trade.service.tab"), services, null));
        return out;
    }

    private boolean isUp(Tab tab) {
        return tab.pane() == pane && (pane != offers || Objects.equals(tab.category(), offers.category));
    }

    @Override
    protected void layout(Rect content) {
        int tabHeight = UiSkin.get().metric(UiSkin.TAB_HEIGHT);
        tabs = tabs(menu.view());
        if (tabs.stream().noneMatch(this::isUp)) {
            pane = offers;
            offers.category = null;
        }
        laidOut = pane;
        if (tabs.size() == 1) {
            pane.layout(content);
            return;
        }
        int up = 0;
        while (!isUp(tabs.get(up))) up++;
        TabBar bar = addRenderableWidget(new TabBar(content.top(tabHeight)));
        bar.tabs(tabs.stream().map(Tab::name).toList()).select(up).onSelect(i -> {
            Tab tab = tabs.get(i);
            pane = tab.pane();
            if (pane == offers) offers.category = tab.category();
            // A new pane is laid out next frame, not now, while the tab bar takes the click.
            if (pane != laidOut) minecraft.tell(this::rebuildWidgets);
            else pane.update(menu.view());
        });
        pane.layout(content.withoutTop(tabHeight));
    }

    @Override
    protected void viewChanged(ShelfView view) {
        // A tab was just picked, and the layout for it is on its way.
        if (pane != laidOut) return;
        if (tabs(view).equals(tabs)) pane.update(view);
        else rebuildWidgets();
    }

    @Override
    public void tick() {
        super.tick();
        if (pane == laidOut) pane.tick();
    }

    // For the panes.

    <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return addRenderableWidget(widget);
    }

    void draw(Renderable drawn) {
        addDrawn(drawn);
    }

    Inventory inventory() {
        return playerInventory;
    }
}
