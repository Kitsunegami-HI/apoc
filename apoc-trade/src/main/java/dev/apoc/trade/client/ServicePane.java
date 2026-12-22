package dev.apoc.trade.client;

import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.service.ServiceView;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.wallet.Mailbox;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What a merchant could do to the player's things, or for him and his companions (a treatment): the list, the selected
 * one's details, and a button that has it done.
 */
final class ServicePane extends ShelfPane {
    @Nullable
    private ServiceView selected;

    private ScrollList<ServiceView> list;
    private TextBlock details;
    private UiButton act;

    ServicePane(ShelfScreen screen) {
        super(screen);
    }

    @Override
    void layout(Rect rest) {
        UiSkin skin = UiSkin.get();
        Halves halves = halves(rest);
        list = add(new ScrollList<ServiceView>(halves.list()))
                .columns(List.of(
                        ScrollList.Column.icon(this::icon),
                        ScrollList.Column.text(Component.translatable("apoc_trade.service.column.service"), 1, ServicePane::name),
                        ScrollList.Column.fixed(Component.translatable("apoc_trade.shelf.column.price"), 44, UiDraw.Align.RIGHT, s -> Component.literal(String.valueOf(s.price())))))
                .emptyText(Component.translatable("apoc_trade.service.empty"))
                .onSelect(s -> {
                    selected = s;
                    updateDetails();
                });
        Rect inner = halves.details();
        act = add(new UiButton(inner.bottom(skin.buttonHeight()), Component.empty(), b -> {
            if (selected != null) PacketDistributor.sendToServer(new TradePayloads.Serve(screen.getMenu().containerId, selected.service(), selected.slot(), selected.price()));
        }));
        Rect text = inner.withoutBottom(skin.buttonHeight() + skin.gap());
        details = add(new TextBlock(text.withoutBottom(12)));
        screen.draw((g, mx, my, pt) -> screen.drawNotice(g, text.bottom(10)));
    }

    @Override
    void update(ShelfView view) {
        List<ServiceView> rows = view.services().orElse(List.of());
        list.rows(rows);
        ServiceView chosen = null;
        for (ServiceView s : rows) {
            if (chosen == null || selected != null && s.service().equals(selected.service()) && s.slot() == selected.slot()) chosen = s;
        }
        selected = chosen;
        list.select(chosen);
        updateDetails();
    }

    /** The thing itself, which the client has too, but for what is worn in apoc-gear's slots. */
    private ItemStack item(ServiceView s) {
        return !s.worn().isEmpty() ? s.worn() : screen.inventory().getItem(s.slot());
    }

    /** The thing, or whom it is done to as the client sees them: from the chest up, facing out. */
    private UiIcon icon(ServiceView s) {
        if (s.who().isEmpty()) return UiIcon.item(item(s));
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(s.slot()) instanceof LivingEntity patient)) return UiIcon.NONE;
        return (g, x, y) -> InventoryScreen.renderEntityInInventoryFollowsMouse(g, x, y, x + UiIcon.SIZE, y + UiIcon.SIZE, 12,
                patient.getBbHeight() * 0.35f / Math.max(0.01f, patient.getScale()), x + UiIcon.SIZE / 2f, y + UiIcon.SIZE / 2f, patient);
    }

    /** The service, and whom it is done to. */
    private static Component name(ServiceView s) {
        Component title = MerchantService.title(s.service());
        return s.who().<Component>map(who -> Component.translatable("apoc_trade.service.for", title, who)).orElse(title);
    }

    private void updateDetails() {
        ServiceView s = selected;
        List<TextBlock.Line> lines = new ArrayList<>();
        if (s != null) {
            lines.add(TextBlock.Line.of(s.who().orElseGet(() -> item(s).getHoverName()), UiSkin.TITLE));
            s.wanting().ifPresent(w -> lines.add(TextBlock.Line.of(w, UiSkin.NEGATIVE)));
            // What is wrong with someone first, then what the service does; for a thing, the other way round.
            Component text = Component.translatable("apoc_trade.service." + s.service() + ".text");
            if (s.who().isEmpty()) lines.add(TextBlock.Line.of(text, UiSkin.BODY));
            for (Component c : s.outcome()) lines.add(TextBlock.Line.of(c, UiSkin.BODY));
            if (s.who().isPresent()) lines.add(TextBlock.Line.of(text, UiSkin.BODY));
            lines.add(TextBlock.Line.gap());
            lines.add(TextBlock.Line.of(Component.translatable("apoc_trade.shelf.costs"), UiSkin.HEADER));
            for (ShelfView.CostLine c : s.costs()) lines.add(costLine(c, 1));
        }
        details.lines(lines);
        act.setMessage(s == null ? Component.translatable("apoc_trade.service.tab") : Component.translatable("apoc_trade.service.act", MerchantService.title(s.service()), Mailbox.money(s.price())));
        act.enabledUnless(s == null ? Component.translatable("apoc_trade.service.empty") : s.wanting().orElse(null));
    }
}
