package dev.apoc.companion.client;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Reserves;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.companion.recruit.Recruiting;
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
    private int selection;
    private boolean light;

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

    private static Component label(String key) {
        return Component.translatable("apoc_companion.reserve." + key);
    }

    private void select(int index) {
        selection = index;
        if (minecraft.level == null) return;
        // This figure belongs to this one screen. Never mutate the shared desk entity or add a preview to the world.
        preview = ApocCompanion.COMPANION.get().create(minecraft.level);
        if (preview != null) {
            preview.setCharacter(Reserves.id(Reserves.ROLES.get(selection)));
            preview.setOutfit(light ? Outfit.FIELD : Outfit.SHOP);
        }
    }

    private void desk(UiSkin skin) {
        Panel panel = addPanel(new Panel(Rect.centred(width, height, Math.min(width, 316), Math.min(height, 206)), label("desk")));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Rect area = panel.content();
        int bh = skin.buttonHeight(), gap = skin.gap(), step = area.height() / Reserves.ROLES.size();
        Rect roles = area.left(72);
        Rect card = area.withoutLeft(roles.width() + gap);
        Rect body = card.withoutBottom(bh + gap);
        Rect fig = body.left(80);
        text = body.withoutLeft(fig.width() + gap);
        for (int i = 0; i < Reserves.ROLES.size(); i++) {
            int index = i;
            String key = Reserves.id(Reserves.ROLES.get(i)).getPath();
            addRenderableWidget(new UiButton(roles.withoutTop(i * step).top(step - 2), label("role." + key),
                    b -> select(index)));
        }
        select(selection);
        Rect buttons = card.bottom(bh);
        addRenderableWidget(new UiButton(buttons.left(fig.width()), label("swap"), b -> {
            light = !light;
            if (preview != null) preview.setOutfit(light ? Outfit.FIELD : Outfit.SHOP);
        }));
        UiButton hire = addRenderableWidget(new UiButton(buttons.withoutLeft(fig.width() + gap), label("sign"),
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecruitMenu.CONTRACT + selection)));
        if (menu.balance() < menu.price()) hire.disable(Component.translatable("apoc_companion.recruit.poor", menu.price() - menu.balance()));
        addDrawn((g, mx, my, pt) -> {
            UiDraw.inset(g, fig);
            int top = roles.y() + selection * step;
            g.fill(roles.x(), top + 1, roles.x() + 2, top + step - 3, skin.colour(UiSkin.PRICE));
            if (preview == null) return;
            String actor = preview.character().getPath();
            int line = UiDraw.font().lineHeight + 1;
            Rect model = fig.inset(2).withoutBottom(line + 2);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, model.x(), model.y(), model.right(), model.bottom(),
                    Math.min(63, (model.height() - 6) / 2), .0625F,
                    Math.clamp(mx, model.centreX() - 28, model.centreX() + 28),
                    Math.clamp(my, model.centreY() - 16, model.centreY() + 16), preview);
            UiDraw.textIn(g, preview.outfit().label(actor), fig.inset(3).bottom(line), skin.colour(UiSkin.BODY));
            int y = row(g, Component.translatable("apoc_companion." + actor), text.y(), skin.colour(UiSkin.TITLE));
            boolean guns = net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(
                    net.minecraft.resources.ResourceLocation.parse("tacz:modern_kinetic_gun"));
            y = row(g, label(guns ? "kit." + actor : "fallback"), y + 2, skin.colour(UiSkin.BODY));
            for (var seq : UiDraw.wrap(label("note." + actor), text.width())) {
                UiDraw.text(g, seq, text.x(), y + 3, skin.colour(UiSkin.BODY));
                y += line;
            }
            y = row(g, Component.translatable("apoc_companion.reserve.fee", menu.price()), y + 8, skin.colour(UiSkin.PRICE));
            y = row(g, Component.translatable("apoc_companion.recruit.balance", menu.balance()), y,
                    skin.colour(menu.balance() < menu.price() ? UiSkin.NEGATIVE : UiSkin.POSITIVE));
            for (var seq : UiDraw.wrap(label("rule"), text.width())) {
                UiDraw.text(g, seq, text.x(), y + 4, skin.colour(UiSkin.WARNING));
                y += line;
            }
            var result = menu.outcome();
            if (result != null && !result.ok()) {
                UiDraw.textIn(g, result == Recruiting.Outcome.HAS_ONE ? label("duplicate")
                        : result == Recruiting.Outcome.POOR ? label("funds") : Component.translatable(result.key()), text.bottom(line), skin.colour(UiSkin.NEGATIVE));
            }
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
