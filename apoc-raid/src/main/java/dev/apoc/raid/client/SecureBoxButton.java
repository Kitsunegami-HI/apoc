package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.secure.OpenSecureBox;
import dev.apoc.raid.secure.SecureBoxMenu;
import dev.apoc.ui.client.UiButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The button in the inventory that opens the secure box: right of the recipe book's, of its size. */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SecureBoxButton extends UiButton {
    private static final ItemStack ICON = new ItemStack(Items.ENDER_CHEST);
    private final InventoryScreen screen;

    private SecureBoxButton(InventoryScreen screen) {
        super(0, 0, 20, 18, Component.empty(), b -> PacketDistributor.sendToServer(OpenSecureBox.INSTANCE));
        this.screen = screen;
        icon((g, x, y) -> g.renderFakeItem(ICON, getX() + 2, getY() + 1));
        setTooltip(Tooltip.create(SecureBoxMenu.TITLE));
        place();
    }

    /** Beside the recipe book's button, which moves with the inventory as the book opens. */
    private void place() {
        setPosition(screen.getGuiLeft() + 126, screen.height / 2 - 22);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        place();
        super.renderWidget(g, mouseX, mouseY, partialTick);
    }

    @SubscribeEvent
    static void addTo(ScreenEvent.Init.Post event) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (event.getScreen() instanceof InventoryScreen inventory && connection != null && connection.hasChannel(OpenSecureBox.TYPE)
                && RaidConfig.secureSlots() > 0) {
            event.addListener(new SecureBoxButton(inventory));
        }
    }
}
