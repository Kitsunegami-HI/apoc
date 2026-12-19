package dev.apoc.raid.client;

import dev.apoc.raid.secure.SecureBoxMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** The secure box over the inventory. */
public final class SecureBoxScreen extends SlotScreen<SecureBoxMenu> {
    public SecureBoxScreen(SecureBoxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, SecureBoxMenu.WIDTH, SecureBoxMenu.HEIGHT, SecureBoxMenu.LABEL_Y, menu.carried());
    }
}
