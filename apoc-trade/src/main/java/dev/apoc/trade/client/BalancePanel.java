package dev.apoc.trade.client;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.wallet.BalanceShown;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiIcon;
import dev.apoc.ui.client.UiSkin;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The player's account on the integrated screen's status tab (lib 1.25.0 {@link StatusPanel}). The balance is not on
 * the client otherwise, so while the panel is up it asks the server about once a second ({@link BalanceShown}). Where
 * the pack keeps the account to some places ({@code [account] usableIn}) and he stands elsewhere, the money shows with a
 * line that he cannot spend it here, and what he owes with one of its own. Nothing until the server has answered (none without apoc-trade).
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class BalancePanel implements StatusPanel {
    /** After the body (medical's), before the surge (raid's). */
    static final int ORDER = 200;
    /** Ticks between two asks. */
    static final int ASK_TICKS = 20;
    private static final int LINE = 10;

    private static @Nullable BalanceShown last;
    private int ticks;

    @SubscribeEvent
    static void add(StatusPanelsEvent event) {
        event.add(new BalancePanel());
    }

    /** The server's answer. */
    public static void shown(BalanceShown answer) {
        last = answer;
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        last = null;
    }

    @Override
    public int order() {
        return ORDER;
    }

    @Override
    public Component title() {
        return Component.translatable("apoc_trade.panel.title");
    }

    @Override
    public void tick() {
        if (ticks++ % ASK_TICKS != 0) return;
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(BalanceShown.Ask.TYPE)) PacketDistributor.sendToServer(new BalanceShown.Ask());
    }

    @Override
    public int height(int width) {
        BalanceShown shown = last;
        return shown == null ? 0 : Math.max(UiIcon.SIZE, LINE) + (shown.usableHere() ? 0 : LINE + 2) + (shown.debt() == 0 ? 0 : LINE + 2);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {
        BalanceShown shown = last;
        if (shown == null) return;
        UiSkin skin = UiSkin.get();
        UiIcon.item(new ItemStack(TradeIcon.BALANCE)).render(g, x, y);
        int tx = x + UiIcon.SIZE + skin.metric(UiSkin.ICON_GAP);
        UiDraw.textIn(g, Mailbox.money(shown.balance()), new Rect(tx, y, x + width - tx, UiIcon.SIZE),
                skin.colour(shown.usableHere() ? UiSkin.PRICE : UiSkin.MUTED));
        if (!shown.usableHere()) {
            UiDraw.textIn(g, Component.translatable("apoc_trade.panel.not_here"), new Rect(x, y + UiIcon.SIZE + 2, width, LINE), skin.colour(UiSkin.WARNING));
            y += LINE + 2;
        }
        if (shown.debt() > 0) {
            UiDraw.textIn(g, Component.translatable("apoc_trade.panel.debt", Mailbox.money(shown.debt())), new Rect(x, y + UiIcon.SIZE + 2, width, LINE), skin.colour(UiSkin.NEGATIVE));
        }
    }
}
