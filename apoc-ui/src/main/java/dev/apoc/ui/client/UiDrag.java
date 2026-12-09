package dev.apoc.ui.client;

import net.minecraft.world.item.ItemStack;

/**
 * Something being dragged: a picture of an item and where it came from. Dragging moves nothing; the item stays where
 * it is until the mod acts on the drop (usually by sending the server "do X with slot N"), so a drag can never lose an
 * item.
 *
 * @param stack  what is drawn under the cursor (a copy)
 * @param slot   the source's number for where it came from: for {@link ItemGrid#playerInventory} the slot of the
 *               player's {@code Inventory} (0–8 hotbar, 9–35 the rest); {@code -1} if the source has none
 * @param source the widget it came from, so a target can tell sources apart
 */
public record UiDrag(ItemStack stack, int slot, Object source) {}
