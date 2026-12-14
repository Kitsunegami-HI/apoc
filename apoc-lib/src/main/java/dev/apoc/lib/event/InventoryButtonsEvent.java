package dev.apoc.lib.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/**
 * Posted on the game bus, on the client, as an inventory screen other than vanilla's opens (apoc-gear's, which takes
 * its place): the buttons other mods put beside vanilla's recipe book they add here instead, and it draws them in a row.
 * Lib 1.17.0.
 */
public final class InventoryButtonsEvent extends Event {
    /** One button: its icon, its tooltip, and what pressing it does (on the client). */
    public record Button(ItemStack icon, Component tooltip, Runnable press) {}

    private final List<Button> buttons = new ArrayList<>();

    public void add(ItemStack icon, Component tooltip, Runnable press) {
        buttons.add(new Button(icon, tooltip, press));
    }

    public List<Button> buttons() {
        return Collections.unmodifiableList(buttons);
    }
}
