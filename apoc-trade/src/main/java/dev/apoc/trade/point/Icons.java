package dev.apoc.trade.point;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ItemLike;

/**
 * Building the stacks trade point screens show: apoc-trade's {@link TradeIcon}s for buttons and gaps, the goods' own
 * items for offers. They live only in the screen; none ever reaches an inventory.
 */
public final class Icons {
    private Icons() {}

    /** {@code item}, named {@code name}, with {@code lore} under it. */
    public static ItemStack named(ItemLike item, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.ITEM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    /** A copy of {@code stack} with {@code lore} added under its own tooltip lines. */
    public static ItemStack withLore(ItemStack stack, List<Component> lore) {
        ItemStack copy = stack.copy();
        ItemLore own = copy.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        ItemLore all = own;
        for (Component line : lore) all = all.withLineAdded(line);
        copy.set(DataComponents.LORE, all);
        return copy;
    }

    /** The tile that fills the gaps between buttons, with no tooltip. */
    public static ItemStack filler() {
        ItemStack stack = new ItemStack(TradeIcon.FILLER);
        stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        return stack;
    }

    /** A tooltip line in {@code color}, upright (lore is italic unless told otherwise). */
    public static Component line(Component text, ChatFormatting color) {
        return text.copy().withStyle(s -> s.withItalic(false).withColor(color));
    }
}
