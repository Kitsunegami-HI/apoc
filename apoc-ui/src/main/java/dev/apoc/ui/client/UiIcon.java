package dev.apoc.ui.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** A 16 × 16 picture in a button, tab, list cell or line of text: an item, a sprite, or nothing. */
@FunctionalInterface
public interface UiIcon {
    UiIcon NONE = (g, x, y) -> {};

    int SIZE = 16;

    /** Draws the icon with its top left at x,y. */
    void render(GuiGraphics g, int x, int y);

    default boolean isNone() {
        return this == NONE;
    }

    static UiIcon item(ItemStack stack) {
        if (stack.isEmpty()) return NONE;
        return (g, x, y) -> g.renderFakeItem(stack, x, y);
    }

    /** A sprite of the GUI atlas, drawn 16 × 16. */
    static UiIcon sprite(ResourceLocation sprite) {
        return (g, x, y) -> UiDraw.sprite(g, sprite, x, y, SIZE, SIZE);
    }
}
