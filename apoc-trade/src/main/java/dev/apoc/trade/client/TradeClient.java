package dev.apoc.trade.client;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.CommissionPoint;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.point.TradeMenus;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** The trade screens on the client: which screen opens for which menu, and what the server sends them. */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class TradeClient {
    private TradeClient() {}

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(TradeMenus.SHELF.get(), ShelfScreen::new);
        event.register(TradeMenus.RECYCLER.get(), RecyclerScreen::new);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Merchant.TYPE.get(), MerchantRenderer::new);
        event.registerEntityRenderer(CommissionPoint.TYPE.get(), context -> new ThrownItemRenderer<>(context, 0.7F, true));
    }

    /** A new view for the menu that is open, if it is that menu. */
    public static void receive(TradePayloads.View p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.player.containerMenu instanceof PointMenu<?> menu && menu.containerId == p.containerId()) apply(mc, menu, p);
    }

    private static <V> void apply(Minecraft mc, PointMenu<V> menu, TradePayloads.View p) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(p.data()), mc.level.registryAccess());
        try {
            menu.receive(menu.codec().decode(buf), p.serverTime());
        } finally {
            buf.release();
        }
    }

    /** How the last action went, for the screen of that menu. */
    public static void receive(TradePayloads.Notice p) {
        if (Minecraft.getInstance().screen instanceof TradeScreen<?, ?> screen && screen.getMenu().containerId == p.containerId()) {
            screen.notice(p.success(), p.text());
        }
    }
}
