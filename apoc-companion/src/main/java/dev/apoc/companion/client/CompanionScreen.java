package dev.apoc.companion.client;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.gear.loadout.LoadoutMenu;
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
 * Her equipment screen ({@link CompanionMenu}), in apoc-ui's look and laid out like the player's own (apoc-gear's
 * {@code LoadoutScreen}): what she wears down the left, her figure beside it and under it the button that lists her
 * outfits to pick one from ({@link OutfitList}), her rig, backpack and hands to its right; her rig's slots, then her backpack's, each named as on his own screen;
 * and under her backpack the player's inventory.
 */
public final class CompanionScreen extends AbstractContainerScreen<CompanionMenu> implements UiHost {
    private static final int SLOT = LoadoutMenu.SLOT;
    private final UiLayer ui = new UiLayer();
    private final Panel panel;
    private final OutfitList outfits = new OutfitList();

    public CompanionScreen(CompanionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CompanionMenu.WIDTH;
        imageHeight = CompanionMenu.HEIGHT;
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
        outfits.shut();
        if (menu.companion() != null && (menu.companion().limp() || menu.companion().downed())) return;
        Rect outfit = new Rect(leftPos + CompanionMenu.BODY_X, topPos + CompanionMenu.BUTTON_Y, CompanionMenu.BODY_W, SLOT);
        addRenderableWidget(new UiButton(outfit, Component.translatable("apoc_companion.outfit"), b -> {
            CompanionEntity her = menu.companion();
            if (her != null) outfits.toggle(outfit, outfit.x(), her.character(), her::outfit,
                    o -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CompanionMenu.outfitButton(o)));
        }).tooltip(Component.translatable("apoc_companion.outfit.tooltip")));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return outfits.mouseClicked(x, y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return outfits.mouseReleased() || super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return outfits.keyPressed(key) || super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        // No slot is under the mouse where the list is over it.
        if (outfits.isOver(mouseX, mouseY)) hoveredSlot = null;
        outfits.render(g, mouseX, mouseY);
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
            int x0 = leftPos + CompanionMenu.BODY_X, y0 = topPos + LoadoutMenu.TOP;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x0 + CompanionMenu.BODY_W, y0 + 6 * SLOT, 40, 0.0625F, mouseX, mouseY, companion);
        }
    }

    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    /** The panel's title names her; over her rig's and her backpack's slots their names (or that she has none), as on his own screen; over his, his inventory's. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        int header = skin.colour(UiSkin.HEADER), muted = skin.colour(UiSkin.MUTED);
        CompanionEntity companion = menu.companion();
        Gear gear = companion == null ? null : Gear.of(companion);
        label(g, Component.translatable("apoc_gear.loadout.rig"), LoadoutMenu.RIG_X, 1, header);
        if (gear == null || gear.slots(Carrier.Kind.RIG) == 0) label(g, Component.translatable("apoc_gear.loadout.no_rig"), LoadoutMenu.RIG_X, LoadoutMenu.TOP + 4, muted);
        label(g, Component.translatable("apoc_gear.loadout.backpack"), LoadoutMenu.PACK_X, 1, header);
        if (gear == null || gear.slots(Carrier.Kind.BACKPACK) == 0) {
            label(g, Component.translatable("apoc_gear.loadout.no_backpack"), LoadoutMenu.PACK_X, LoadoutMenu.TOP + 4, muted);
        }
        label(g, playerInventoryTitle, LoadoutMenu.PACK_X, CompanionMenu.MINE_LABEL_Y, header);
    }

    private void label(GuiGraphics g, Component text, int x, int y, int colour) {
        UiDraw.text(g, text.getVisualOrderText(), x, y, colour);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
