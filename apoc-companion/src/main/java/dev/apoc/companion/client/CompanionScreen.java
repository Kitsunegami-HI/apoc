package dev.apoc.companion.client;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.ui.client.Panel;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiHost;
import dev.apoc.ui.client.UiLayer;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Her equipment screen ({@link CompanionMenu}), in apoc-ui's look like the player's own: her armour down the left, her
 * figure beside it, her gear and hands to its right, a button that changes her outfit, and the player's inventory below.
 */
public final class CompanionScreen extends AbstractContainerScreen<CompanionMenu> implements UiHost {
    private static final int SLOT = 18;
    private final UiLayer ui = new UiLayer();
    private final Panel panel;

    public CompanionScreen(CompanionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 166;
        panel = new Panel(new Rect(0, 0, 0, 0), title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    @Override
    protected void init() {
        super.init();
        Rect any = new Rect(0, 0, 1000, 1000);
        Rect content = panel.bounds(any).content();
        int right = any.right() - content.right(), bottom = any.bottom() - content.bottom();
        topPos += (content.y() - bottom) / 2;
        panel.bounds(new Rect(leftPos - content.x(), topPos - content.y(), content.x() + imageWidth + right, content.y() + imageHeight + bottom));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        Component outfit = Component.translatable("apoc_companion.outfit");
        addRenderableWidget(new UiButton(leftPos + 117, topPos + 8, 52, SLOT, outfit,
                b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CompanionMenu.CHANGE_OUTFIT))
                .tooltip(Component.translatable("apoc_companion.outfit.tooltip")));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (menu.getCarried().isEmpty() && hoveredSlot != null && hoveredSlot.hasItem()) ui.itemTooltip(hoveredSlot.getItem(), List.of());
        ui.render(g, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, UiSkin.get().colour(UiSkin.BACKDROP));
        renderBg(g, partialTick, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel.render(g, mouseX, mouseY, partialTick);
        for (Slot slot : menu.slots) {
            if (slot.isActive()) UiDraw.sprite(g, slot == hoveredSlot ? UiSprites.SLOT_HOVER : UiSprites.SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, SLOT, SLOT);
        }
        CompanionEntity companion = menu.companion();
        if (companion != null) {
            int x0 = leftPos + 26, y0 = topPos + 8;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x0 + 49, y0 + 70, 38, 0.0625F, mouseX, mouseY, companion);
        }
    }

    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    /** No labels: the panel's title names her, and the inventory below is plainly the player's (as vanilla's screen has it). */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
