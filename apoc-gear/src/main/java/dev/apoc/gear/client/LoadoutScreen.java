package dev.apoc.gear.client;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.gear.loadout.LoadoutMenu;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.lib.event.InventoryButtonsEvent;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The inventory screen ({@link LoadoutMenu}), in apoc-ui's look: its panel round the menu's slots, its slots, close
 * button and tooltips. A container screen, so items move as in any chest, and mods that work on container screens' slots
 * (sorting mods, recipe viewers) find ordinary slots here. Under the rig, the sort button and the buttons other mods put
 * beside vanilla's recipe book ({@link InventoryButtonsEvent}).
 */
public final class LoadoutScreen extends AbstractContainerScreen<LoadoutMenu> implements UiHost {
    private static final int SLOT = LoadoutMenu.SLOT;
    private final UiLayer ui = new UiLayer();
    private final Panel panel;

    public LoadoutScreen(LoadoutMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = LoadoutMenu.WIDTH;
        imageHeight = LoadoutMenu.HEIGHT;
        panel = new Panel(new Rect(0, 0, 0, 0), title);
    }

    @Override
    public UiLayer ui() {
        return ui;
    }

    @Override
    protected void init() {
        super.init();
        // The slots lie where the menu has them; the panel goes round them, its borders as wide as the skin's.
        Rect any = new Rect(0, 0, 1000, 1000);
        Rect content = panel.bounds(any).content();
        int right = any.right() - content.right(), bottom = any.bottom() - content.bottom();
        topPos += (content.y() - bottom) / 2;
        panel.bounds(new Rect(leftPos - content.x(), topPos - content.y(), content.x() + imageWidth + right, content.y() + imageHeight + bottom));
        addRenderableWidget(UiButton.close(panel, this::onClose));
        int x = leftPos + LoadoutMenu.BUTTONS_X, y = topPos + LoadoutMenu.BUTTONS_Y;
        Component sort = Component.translatable("apoc_gear.sort");
        int sortWidth = font.width(sort) + 10;
        addRenderableWidget(new UiButton(x, y, sortWidth, SLOT, sort, b -> PacketDistributor.sendToServer(LoadoutPackets.Sort.INSTANCE))
                .tooltip(Component.translatable("apoc_gear.sort.tooltip")));
        x += sortWidth + 2;
        for (InventoryButtonsEvent.Button button : NeoForge.EVENT_BUS.post(new InventoryButtonsEvent()).buttons()) {
            int bx = x, by = y;
            addRenderableWidget(new UiButton(bx, by, 20, SLOT, Component.empty(), b -> button.press().run())
                    .icon((g, ix, iy) -> g.renderFakeItem(button.icon(), bx + 2, by + 1)).tooltip(button.tooltip()));
            x += 22;
        }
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
        int x0 = leftPos + LoadoutMenu.BODY_X, y0 = topPos + LoadoutMenu.TOP;
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x0 + LoadoutMenu.BODY_W, y0 + 6 * SLOT, 40, 0.0625F, mouseX, mouseY, minecraft.player);
    }

    /** The slot's own sprite shows it. */
    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        UiSkin skin = UiSkin.get();
        int header = skin.colour(UiSkin.HEADER), muted = skin.colour(UiSkin.MUTED);
        Gear gear = Gear.of(menu.owner());
        label(g, "apoc_gear.loadout.rig", LoadoutMenu.RIG_X, 1, header);
        if (gear.slots(Carrier.Kind.RIG) == 0) label(g, "apoc_gear.loadout.no_rig", LoadoutMenu.RIG_X, LoadoutMenu.TOP + 4, muted);
        if (menu.secureOpen()) label(g, "apoc_gear.loadout.secure", LoadoutMenu.RIG_X, LoadoutMenu.SECURE_LABEL_Y + 1, header);
        label(g, "apoc_gear.loadout.backpack", LoadoutMenu.PACK_X, 1, header);
        if (gear.slots(Carrier.Kind.BACKPACK) == 0) {
            label(g, "apoc_gear.loadout.no_backpack", LoadoutMenu.PACK_X, LoadoutMenu.TOP + menu.openRows * SLOT + 4, muted);
        }
        UiDraw.text(g, Component.literal("→").getVisualOrderText(), LoadoutMenu.CRAFT_X + 2 * SLOT + 5, LoadoutMenu.RESULT_Y + 5, muted);
    }

    private void label(GuiGraphics g, String key, int x, int y, int colour) {
        UiDraw.text(g, Component.translatable(key).getVisualOrderText(), x, y, colour);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        return !panel.bounds().contains(mouseX, mouseY);
    }
}
