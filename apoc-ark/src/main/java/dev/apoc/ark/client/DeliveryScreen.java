package dev.apoc.ark.client;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.warehouse.Delivery;
import dev.apoc.ark.warehouse.DeliveryMenu;
import dev.apoc.ark.warehouse.StorageMenu;
import dev.apoc.ark.warehouse.WarehouseMenu;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** The delivery machine: under its slots, what sending what is in them costs, or what came of it, and the button. */
public final class DeliveryScreen extends StorageScreen<DeliveryMenu> {
    private static final int BUTTON_WIDTH = 50;

    private UiButton send;

    public DeliveryScreen(DeliveryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        send = addRenderableWidget(new UiButton(leftPos + StorageMenu.WIDTH - BUTTON_WIDTH, topPos + DeliveryMenu.BAR_Y, BUTTON_WIDTH, DeliveryMenu.BAR_HEIGHT,
                Component.translatable("apoc_ark.delivery.send"),
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, DeliveryMenu.SEND)));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        send.active = menu.stacks() > 0;
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        Delivery.Outcome outcome = menu.outcome();
        String colour = outcome == Delivery.Outcome.NONE ? UiSkin.BODY : outcome == Delivery.Outcome.SENT ? UiSkin.POSITIVE : UiSkin.NEGATIVE;
        UiDraw.textIn(g, outcome == Delivery.Outcome.NONE ? price() : Component.translatable("apoc_ark.delivery." + outcome.name().toLowerCase(Locale.ROOT)),
                new Rect(0, DeliveryMenu.BAR_Y, StorageMenu.WIDTH - BUTTON_WIDTH - 4, DeliveryMenu.BAR_HEIGHT), UiSkin.get().colour(colour));
    }

    private Component price() {
        int stacks = menu.stacks();
        if (stacks == 0) return Component.translatable("apoc_ark.delivery.empty");
        long price = Delivery.price(stacks);
        return price == 0 ? Component.translatable("apoc_ark.delivery.free", stacks)
                : Component.translatable("apoc_ark.delivery.price", stacks, Component.translatable("apoc.cost.money", price));
    }

    /** Both storage screens, for their menus. */
    @EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Register {
        @SubscribeEvent
        static void screens(RegisterMenuScreensEvent event) {
            event.<WarehouseMenu, StorageScreen<WarehouseMenu>>register(StorageMenu.WAREHOUSE.get(), StorageScreen::new);
            event.register(StorageMenu.DELIVERY.get(), DeliveryScreen::new);
        }
    }
}
