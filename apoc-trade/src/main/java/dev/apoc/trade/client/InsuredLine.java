package dev.apoc.trade.client;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.insurance.Insured;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** The line on a thing the player's own policy covers now ({@link Insured}): that it is insured, and how likely it comes back. */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class InsuredLine {
    private static int period = 1;

    private InsuredLine() {}

    /** The server says which policy the player has now. */
    public static void period(int now) {
        period = now;
    }

    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        period = 1;
    }

    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        Insured insured = event.getItemStack().get(Insured.TYPE);
        if (insured == null || event.getEntity() == null || !insured.covers(event.getEntity().getUUID(), period)) return;
        event.getToolTip().add(Component.translatable("apoc_trade.insurance.insured", Math.round(insured.chance() * 100) + "%").withStyle(ChatFormatting.AQUA));
    }
}
