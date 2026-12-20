package dev.apoc.ark.client;

import dev.apoc.ark.warehouse.StorageMenu;
import dev.apoc.lib.service.CarriedSlots;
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
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * Slots over the inventory: the warehouse, and the delivery machine ({@link DeliveryScreen}). A container screen, so
 * items move as in any chest, in apoc-ui's look: its panel, slots, close button and tooltips. Right of them, the rig's
 * and the backpack's slots, if the player wears either ({@link CarriedSlots}), each under its name.
 */
public class StorageScreen<M extends StorageMenu> extends AbstractContainerScreen<M> implements UiHost {
    private final UiLayer ui = new UiLayer();
    private final Panel panel;

    public StorageScreen(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = menu.carried().menuWidth(StorageMenu.WIDTH);
        imageHeight = Math.max(menu.height(), menu.carried().height);
        panel = new Panel(new Rect(0, 0, 0, 0), title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    @Override
    protected void init() {
        super.init();
        // The slots lie where the menu has them; the panel goes around them, its borders as wide as the skin's.
        Rect any = new Rect(0, 0, 1000, 1000);
        Rect content = panel.bounds(any).content();
        int right = any.right() - content.right(), bottom = any.bottom() - content.bottom();
        topPos += (content.y() - bottom) / 2;
        panel.bounds(new Rect(leftPos - content.x(), topPos - content.y(), content.x() + imageWidth + right, content.y() + imageHeight + bottom));
        addRenderableWidget(UiButton.close(panel, this::onClose));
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
            if (slot.isActive()) {
                UiDraw.sprite(g, slot == hoveredSlot ? UiSprites.SLOT_HOVER : UiSprites.SLOT, leftPos + slot.x - 1, topPos + slot.y - 1,
                        StorageMenu.SLOT, StorageMenu.SLOT);
            }
        }
    }

    /** The slot's own sprite shows it. */
    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int header = UiSkin.get().colour(UiSkin.HEADER);
        UiDraw.text(g, playerInventoryTitle.getVisualOrderText(), 0, menu.labelY(), header);
        CarriedSlots carried = menu.carried();
        if (carried.rigLabelY >= 0) UiDraw.text(g, CarriedSlots.RIG_NAME.getVisualOrderText(), carried.x, carried.rigLabelY, header);
        if (carried.packLabelY >= 0) UiDraw.text(g, CarriedSlots.BACKPACK_NAME.getVisualOrderText(), carried.x, carried.packLabelY, header);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
