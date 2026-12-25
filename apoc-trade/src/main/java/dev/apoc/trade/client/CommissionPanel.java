package dev.apoc.trade.client;

import dev.apoc.lib.client.StatusPanel;
import dev.apoc.lib.event.StatusPanelsEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.CommissionView;
import dev.apoc.trade.commission.CommissionsShown;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The commissions the player has taken on, on the integrated screen's status tab (lib 1.25.0 {@link StatusPanel}): where
 * they were sent, and each thing to do with how far it is, so it can be read down there with no merchant near. Asked of
 * the server while the panel is up ({@link CommissionsShown}); nothing with none taken on.
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class CommissionPanel implements StatusPanel {
    /** After the balance, before the surge (raid's). */
    static final int ORDER = 250;
    private static final int LINE = 10, GAP = 4;

    private static @Nullable CommissionsShown last;
    private int ticks;

    private record Line(FormattedCharSequence text, String colour, int below) {}

    @SubscribeEvent
    static void add(StatusPanelsEvent event) {
        event.add(new CommissionPanel());
    }

    /** The server's answer. */
    public static void shown(CommissionsShown answer) {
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
        return Component.translatable("apoc_trade.commission.tab");
    }

    @Override
    public void tick() {
        if (ticks++ % BalancePanel.ASK_TICKS != 0) return;
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(CommissionsShown.Ask.TYPE)) PacketDistributor.sendToServer(new CommissionsShown.Ask());
    }

    private static List<Line> lines(int width) {
        CommissionsShown shown = last;
        if (shown == null) return List.of();
        List<Line> lines = new ArrayList<>();
        for (CommissionView c : shown.taken()) {
            add(lines, c.title(), c.ready() ? UiSkin.POSITIVE : UiSkin.TITLE, width);
            add(lines, Component.translatable("apoc_trade.commission.giver", c.giver()), UiSkin.MUTED, width);
            c.where().ifPresent(where -> add(lines, where, UiSkin.BODY, width));
            for (CommissionView.Step step : c.steps()) add(lines, CommissionPane.stepText(step), CommissionPane.stepColour(step), width);
            Line end = lines.removeLast();
            lines.add(new Line(end.text, end.colour, GAP));
        }
        return lines;
    }

    private static void add(List<Line> lines, Component text, String colour, int width) {
        for (FormattedCharSequence part : UiDraw.wrap(text, width)) lines.add(new Line(part, colour, 0));
    }

    @Override
    public int height(int width) {
        return lines(width).stream().mapToInt(l -> LINE + l.below).sum() - (last == null || last.taken().isEmpty() ? 0 : GAP);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int width, int height, int mouseX, int mouseY, float partialTick) {
        UiSkin skin = UiSkin.get();
        for (Line line : lines(width)) {
            UiDraw.text(g, line.text, x, y, skin.colour(line.colour));
            y += LINE + line.below;
        }
    }
}
