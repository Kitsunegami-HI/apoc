package dev.apoc.ui.client;

import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * A {@link UiScreen} for a server menu: register it for the menu type ({@code RegisterMenuScreensEvent}) and the server
 * opens it with {@code player.openMenu}. Closing it closes the menu on both sides (as a container screen does); the
 * server closing the menu closes it.
 *
 * <p>It draws none of the menu's slots: put the widgets where the screen wants them. A menu whose screen shows the
 * player's inventory should still add the inventory's slots, so the server keeps the client's copy of the inventory up
 * to date while the menu is open.
 */
public abstract class UiMenuScreen<M extends AbstractContainerMenu> extends UiScreen implements MenuAccess<M> {
    protected final M menu;
    protected final Inventory playerInventory;

    protected UiMenuScreen(M menu, Inventory playerInventory, Component title) {
        super(title);
        this.menu = menu;
        this.playerInventory = playerInventory;
    }

    @Override
    public M getMenu() {
        return menu;
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft != null && minecraft.player != null && (!minecraft.player.isAlive() || minecraft.player.isRemoved())) {
            minecraft.player.closeContainer();
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null && minecraft.player != null) minecraft.player.closeContainer();
        super.onClose();
    }

    @Override
    public void removed() {
        if (minecraft != null && minecraft.player != null) menu.removed(minecraft.player);
        super.removed();
    }
}
