package dev.apoc.gear.client;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.gear.ground.GroundBackpackMenu;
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
 * Dual-pane apoc-ui screen for {@link GroundBackpackMenu}: ground backpack slots + worn chest rig on the left, player
 * open inventory + worn backpack + hotbar on the right.
 */
public final class GroundBackpackScreen extends AbstractContainerScreen<GroundBackpackMenu> implements UiHost {
    private static final int SLOT = GroundBackpackMenu.SLOT;
    private final UiLayer ui = new UiLayer();
    private final Panel panel;

    public GroundBackpackScreen(GroundBackpackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = GroundBackpackMenu.WIDTH;
        imageHeight = GroundBackpackMenu.HEIGHT;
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
                UiDraw.sprite(g, slot == hoveredSlot ? UiSprites.SLOT_HOVER : UiSprites.SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, SLOT, SLOT);
            }
        }
    }

    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        int header = skin.colour(UiSkin.HEADER), muted = skin.colour(UiSkin.MUTED);
        Gear gear = Gear.of(menu.owner());
        UiDraw.text(g, Component.translatable("apoc_gear.ground_backpack").getVisualOrderText(), GroundBackpackMenu.LEFT_X, 1, header);
        UiDraw.text(g, Component.translatable("apoc_gear.loadout.rig").getVisualOrderText(), GroundBackpackMenu.LEFT_X, GroundBackpackMenu.RIG_LABEL_Y + 1, header);
        if (gear.slots(Carrier.Kind.RIG) == 0) {
            UiDraw.text(g, Component.translatable("apoc_gear.loadout.no_rig").getVisualOrderText(), GroundBackpackMenu.LEFT_X, GroundBackpackMenu.RIG_Y + 4, muted);
        }
        UiDraw.text(g, Component.translatable("apoc_gear.loadout.backpack").getVisualOrderText(), GroundBackpackMenu.RIGHT_X, 1, header);
        if (gear.slots(Carrier.Kind.BACKPACK) == 0) {
            UiDraw.text(g, Component.translatable("apoc_gear.loadout.no_backpack").getVisualOrderText(),
                    GroundBackpackMenu.RIGHT_X, GroundBackpackMenu.TOP + menu.openRows * SLOT + 4, muted);
        }
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
