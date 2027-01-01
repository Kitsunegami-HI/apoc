package dev.apoc.companion.client;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.reserve.Desk;
import dev.apoc.companion.reserve.Kit;
import dev.apoc.companion.reserve.Rank;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiMenuScreen;
import dev.apoc.ui.client.UiSkin;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Her screen when talked to ({@link RecruitMenu}), in apoc-ui's look: her figure on the left. Waiting aboard to be asked
 * along: what she says beside it, and two buttons, to ask her along and to leave it for now. A try she turns down says
 * why under what she says.
 *
 * <p>Keeping shop, 千两's at her stall: her greeting, her price and
 * the player's balance beside it; two buttons, one for her shop (trade's shelf screen takes this one's place) and one that
 * pays her price and takes her on. A try she turns down says why under the balance. Without apoc-trade there is no shop,
 * and its button says so.
 */
public final class RecruitScreen extends UiMenuScreen<RecruitMenu> {
    static final int WIDTH = 252, HEIGHT = 150, FIGURE = 66;

    private @Nullable Rect figure, text;
    private @Nullable CompanionEntity preview;
    /** What is chosen at the reserve's desk: a trade, a kit, a rank, by their places there. */
    private int role, kit, rank;
    private boolean light;
    /** The room a thing of hers takes. */
    private static final int CELL = 17;

    public RecruitScreen(RecruitMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
        if (menu.desk()) {
            desk(skin);
            return;
        }
        Panel panel = addPanel(new Panel(Rect.centred(width, height, WIDTH, HEIGHT), title));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect content = panel.content();
        figure = content.left(FIGURE);
        Rect right = content.withoutLeft(FIGURE + skin.gap());
        Rect buttons = right.bottom(skin.buttonHeight());
        text = right.withoutBottom(skin.buttonHeight() + skin.gap());
        int half = (buttons.width() - skin.gap()) / 2;
        if (menu.ask()) {
            addRenderableWidget(new UiButton(buttons.left(half), Component.translatable("apoc_companion.recruit.later"), b -> onClose()));
            addRenderableWidget(new UiButton(buttons.right(half), Component.translatable("apoc_companion.recruit.join"),
                    b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.JOIN)));
            addDrawn((g, mouseX, mouseY, partialTick) -> draw(g, mouseX, mouseY));
            return;
        }
        UiButton trade = addRenderableWidget(new UiButton(buttons.left(half), Component.translatable("apoc_companion.recruit.trade"),
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.TRADE)));
        if (!menu.trades()) trade.disable(Component.translatable("apoc_companion.recruit.no_shop"));
        UiButton hire = addRenderableWidget(new UiButton(buttons.right(half), Component.translatable("apoc_companion.recruit.hire"),
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.HIRE)));
        if (menu.balance() < menu.price()) hire.disable(Component.translatable("apoc_companion.recruit.poor", menu.price() - menu.balance()));
        addDrawn((g, mouseX, mouseY, partialTick) -> draw(g, mouseX, mouseY));
    }

    private static Component label(String key, Object... with) {
        return Component.translatable("apoc_companion.reserve." + key, with);
    }

    /** Of another trade, or other clothes: the figure. */
    private void dress() {
        if (minecraft.level == null) return;
        // This figure belongs to this one screen. Never mutate the shared desk entity or add a preview to the world.
        preview = ApocCompanion.COMPANION.get().create(minecraft.level);
        if (preview != null) {
            preview.setCharacter(Reserves.id(Reserves.ROLES.get(role)));
            preview.setOutfit(light ? Outfit.FIELD : Outfit.SHOP);
        }
    }

    /** The reserve's desk: a trade, a kit and a rank, and what they come to together. */
    private void desk(UiSkin skin) {
        Desk offers = menu.offers();
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width, 372), Math.min(height, 226)), label("desk")));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect area = panel.content();
        int bh = skin.buttonHeight(), gap = skin.gap(), line = UiDraw.font().lineHeight + 1, step = area.height() / Reserves.ROLES.size();
        Rect roles = area.left(58), card = area.withoutLeft(roles.width() + gap), body = card.withoutBottom(bh + gap), fig = body.left(76);
        Rect side = body.withoutLeft(fig.width() + gap);
        text = side;
        for (int i = 0; i < Reserves.ROLES.size(); i++) {
            int index = i;
            pick(roles.withoutTop(i * step).top(step - 2), label("role." + Reserves.id(Reserves.ROLES.get(i)).getPath()), role == i, 0, null, () -> role = index);
        }
        dress();
        Rect buttons = card.bottom(bh);
        addRenderableWidget(new UiButton(buttons.left(fig.width()), label("swap"), b -> {
            light = !light;
            if (preview != null) preview.setOutfit(light ? Outfit.FIELD : Outfit.SHOP);
        }));
        Rect rest = buttons.withoutLeft(fig.width() + gap);
        if (menu.trades()) {
            addRenderableWidget(new UiButton(rest.left(rest.width() / 2 - gap / 2), label("errands"),
                    b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.TRADE)));
            rest = rest.withoutLeft(rest.width() / 2 + gap - gap / 2);
        }
        if (offers.choices() == 0) return;
        kit = Math.min(kit, offers.kits().size() - 1);
        rank = Math.min(rank, offers.ranks().size() - 1);
        // From the top: who, a word of her, what she brings, as what; at the foot what it comes to.
        int kitsAt = 3 * line + 2, thingsAt = kitsAt + line + bh + 2, ranksAt = thingsAt + 2 * CELL + 3;
        for (int i = 0; i < offers.kits().size(); i++) {
            int index = i;
            Desk.Kits k = offers.kits().get(i);
            pick(slice(side, kitsAt + line, bh, i, offers.kits().size()), Kit.name(k.id()), kit == i, k.trust() > offers.trust() ? k.trust() : 0,
                    label("kit.price", k.offers().get(role).price()), () -> kit = index);
        }
        for (int i = 0; i < offers.ranks().size(); i++) {
            int index = i;
            Desk.Ranks r = offers.ranks().get(i);
            pick(slice(side, ranksAt + line, bh, i, offers.ranks().size()), Rank.name(r.id()), rank == i, r.trust() > offers.trust() ? r.trust() : 0,
                    label("rank.skill", r.start(), r.most(), r.fee()), () -> rank = index);
        }
        int choice = offers.choice(role, kit, rank);
        long total = offers.total(role, kit, rank), full = offers.full(role, kit, rank);
        UiButton sign = addRenderableWidget(new UiButton(rest, label("sign"),
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.CONTRACT + choice)));
        sign.tooltip(label("rule"));
        if (offers.wanting(choice) > 0) sign.disable(label("untrusted", offers.wanting(choice)));
        else if (menu.balance() < total) sign.disable(Component.translatable("apoc_companion.recruit.poor", total - menu.balance()));
        List<ItemStack> things = offers.kits().get(kit).offers().get(role).things();
        int across = Math.max(1, side.width() / CELL);
        addDrawn((g, mx, my, pt) -> {
            UiDraw.inset(g, fig);
            if (preview == null) return;
            String actor = preview.character().getPath();
            Rect model = fig.inset(2).withoutBottom(line + 2);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, model.x(), model.y(), model.right(), model.bottom(),
                    Math.min(63, (model.height() - 6) / 2), .0625F,
                    Math.clamp(mx, model.centreX() - 28, model.centreX() + 28),
                    Math.clamp(my, model.centreY() - 16, model.centreY() + 16), preview);
            UiDraw.textIn(g, preview.outfit().label(actor), fig.inset(3).bottom(line), skin.colour(UiSkin.BODY));
            row(g, Component.translatable("apoc_companion." + actor), side.y(), skin.colour(UiSkin.TITLE));
            int y = side.y() + line;
            for (var seq : UiDraw.wrap(label("note." + actor), side.width()).stream().limit(2).toList()) {
                UiDraw.text(g, seq, side.x(), y, skin.colour(UiSkin.BODY));
                y += line;
            }
            row(g, label("kits"), side.y() + kitsAt, skin.colour(UiSkin.MUTED));
            ItemStack over = ItemStack.EMPTY;
            for (int i = 0; i < Math.min(things.size(), 2 * across); i++) {
                int x = side.x() + i % across * CELL, top = side.y() + thingsAt + i / across * CELL;
                ItemStack thing = things.get(i);
                g.renderItem(thing, x, top);
                g.renderItemDecorations(UiDraw.font(), thing, x, top);
                if (mx >= x && mx < x + CELL && my >= top && my < top + CELL) over = thing;
            }
            row(g, label("ranks"), side.y() + ranksAt, skin.colour(UiSkin.MUTED));
            Component fee = total < full ? label("fee.off", total, full) : label("fee", total);
            offers.line().ifPresent(trust -> row(g, trust, side.bottom() - 3 * line - 2, skin.colour(UiSkin.MUTED)));
            row(g, fee, side.bottom() - 2 * line, skin.colour(UiSkin.PRICE));
            var result = menu.outcome();
            if (result != null && !result.ok()) {
                UiDraw.textIn(g, result == Recruiting.Outcome.HAS_ONE ? label("duplicate") : result == Recruiting.Outcome.POOR ? label("funds")
                        : result == Recruiting.Outcome.NOT_TRUSTED ? label("untrusted", offers.wanting(choice)) : Component.translatable(result.key()),
                        side.bottom(line), skin.colour(UiSkin.NEGATIVE));
            } else {
                row(g, Component.translatable("apoc_companion.recruit.balance", menu.balance()), side.bottom() - line, skin.colour(menu.balance() < total ? UiSkin.NEGATIVE : UiSkin.POSITIVE));
            }
            if (!over.isEmpty()) g.renderTooltip(UiDraw.font(), over, mx, my);
        });
    }

    /** One of {@code n} side by side across {@code r}, {@code top} down it. */
    private static Rect slice(Rect r, int top, int high, int i, int n) {
        int wide = (r.width() - (n - 1) * 2) / n;
        return new Rect(r.x() + i * (wide + 2), r.y() + top, wide, high);
    }

    /** A button that is one of several to choose from: a line under the one chosen, and why one may not be had ({@code wanting} trust). */
    private void pick(Rect r, Component name, boolean chosen, int wanting, @Nullable Component what, Runnable choose) {
        UiButton b = addRenderableWidget(new UiButton(r, name, x -> {
            choose.run();
            rebuildWidgets();
        }));
        if (wanting > 0) b.tooltip(what, label("untrusted", wanting));
        else if (what != null) b.tooltip(what);
        addDrawn((g, mx, my, pt) -> {
            if (wanting > 0) g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, 0x90101010);
            if (chosen) g.fill(r.x() + 2, r.bottom() - 2, r.right() - 2, r.bottom() - 1, UiSkin.get().colour(UiSkin.PRICE));
        });
    }

    private void draw(GuiGraphics g, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        if (figure != null) {
            UiDraw.inset(g, figure);
            CompanionEntity her = menu.her();
            if (her != null) {
                Rect f = figure.inset(2);
                InventoryScreen.renderEntityInInventoryFollowsMouse(g, f.x(), f.y(), f.right(), f.bottom(), 40, 0.0625F, mouseX, mouseY, her);
            }
        }
        if (text == null) return;
        int y = text.y();
        int line = UiDraw.font().lineHeight + 1;
        for (FormattedCharSequence part : UiDraw.wrap(Component.translatable(menu.greeting()), text.width())) {
            UiDraw.text(g, part, text.x(), y, skin.colour(UiSkin.BODY));
            y += line;
        }
        y += line / 2;
        if (menu.ask()) {
            refused(g, y, line, skin);
            return;
        }
        y = row(g, Component.translatable("apoc_companion.recruit.price", menu.price()), y, skin.colour(UiSkin.PRICE));
        int balance = skin.colour(menu.balance() >= menu.price() ? UiSkin.POSITIVE : UiSkin.NEGATIVE);
        y = row(g, Component.translatable("apoc_companion.recruit.balance", menu.balance()), y, balance);
        refused(g, y, line, skin);
    }

    /** Why the last try was turned down, if it was, at the bottom of the text below {@code y}. */
    private void refused(GuiGraphics g, int y, int line, UiSkin skin) {
        Recruiting.Outcome outcome = menu.outcome();
        if (outcome != null && !outcome.ok()) {
            Component why = outcome == Recruiting.Outcome.POOR
                    ? Component.translatable(outcome.key(), Math.max(0, menu.price() - menu.balance()))
                    : Component.translatable(outcome.key());
            List<FormattedCharSequence> lines = UiDraw.wrap(why, text.width());
            int at = Math.max(y + line / 2, text.bottom() - lines.size() * line);
            for (FormattedCharSequence part : lines) {
                UiDraw.text(g, part, text.x(), at, skin.colour(UiSkin.NEGATIVE));
                at += line;
            }
        }
    }

    /** One line of {@code text}'s box at {@code y}, cut to fit; the next line's y. */
    private int row(GuiGraphics g, Component line, int y, int colour) {
        UiDraw.textIn(g, line, new Rect(text.x(), y, text.width(), UiDraw.font().lineHeight), colour);
        return y + UiDraw.font().lineHeight + 1;
    }
}
