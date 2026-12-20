package dev.apoc.companion.client;

import dev.apoc.companion.CompanionEntity;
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

    public RecruitScreen(RecruitMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        UiSkin skin = UiSkin.get();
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
